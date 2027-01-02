package com.raddstream.app.player

import android.util.Log

import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.player.audio.AudioEnhancementSettings
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * One playhead reading in TIME, published by the player for the cache engine to convert into a byte
 * offset. Deliberately tiny: it carries our redirector address (the same [CacheSessionKey.url] the
 * affordance already keys on) plus the position/duration the engine needs — no provenance, no byte
 * math here. The wiring layer owns turning this into [com.raddstream.app.data.cache.CoverageMapping]
 * bytes.
 */
data class PlayheadTick(val url: String, val positionMs: Long, val durationMs: Long)

/**
 * True when a PlayerView must (re)bind its player: either the player
 * identity changed, or the service rebuilt the ExoPlayer under the
 * SAME MediaController (decoder rescue) since this surface last
 * bound. In the rebuild case the controller identity is unchanged,
 * so an identity-only check never rebinds and the surface keeps
 * showing the released player's last (frozen) frame while the clock
 * advances. Pure, so the decision is JVM-testable.
 */
internal fun surfaceRebindNeeded(
    samePlayer: Boolean,
    boundEpoch: Long,
    currentEpoch: Long,
): Boolean = !samePlayer || boundEpoch != currentEpoch

/**
 * In-process junction between [PlaybackService] (owns the ExoPlayer) and PlayerViewModel
 * (owns the UI state). The service and the UI live in the SAME process (no `android:process`
 * on the service in AndroidManifest.xml), so a plain observable store is the simplest
 * Media3-idiomatic way to share the PlayBundle and the failover narration without
 * serializing it through Intent extras.
 *
 * The ViewModel is created by Hilt; this store is deliberately a process singleton exposed
 * via [Companion.Instance] so the service can read it WITHOUT any new Hilt module
 * (the di package belongs to another agent — see HANDOFF_appplayer.md if a real binding is wanted).
 * Tests construct their own instance.
 */
class PlayerSessionStore(
    val offsetReporter: OffsetReporter = DeferredOffsetReporter(),
    val learnedOffsets: LearnedOffsetStore = LearnedOffsetStore(),
) {

    /** Measured transferred bytes for the truthful loader line. */
    val loaderBytesTransferred = java.util.concurrent.atomic.AtomicLong(0L)
    fun resetLoaderBytes() { loaderBytesTransferred.set(0L) }

    /** Viewer speed survives title/quality/VM changes in this session. */
    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()
    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = if (speed.isFinite()) speed.coerceIn(0.25f, 4f) else 1f
    }

    /**
     * Bumped on every service-side ExoPlayer rebuild (decoder rescue).
     * The MediaController the screens hold keeps its identity across a
     * rebuild, so PlayerViews collect this epoch and rebind the same
     * controller when it moves — otherwise the surface stays attached
     * to the released player and paints its frozen last frame.
     */
    private val _playerRebuildEpoch = MutableStateFlow(0L)
    val playerRebuildEpoch: StateFlow<Long> = _playerRebuildEpoch.asStateFlow()
    fun notePlayerRebuilt() {
        _playerRebuildEpoch.update { it + 1 }
    }

    private val _bundle = MutableStateFlow<PlaybackBundle?>(null)
    val bundle: StateFlow<PlaybackBundle?> = _bundle.asStateFlow()

    /**
     * Generation P1 (27 Dec 2026): host-bearing staging carries the
     * host-isolation generation captured at fetch start. A plan /
     * failover / ladder staged pre-flip is a pre-flip play identity:
     * after a flip it must never remint, fail over, or switch quality
     * onto another host, and a staged `played` vote must never credit
     * a pre-flip mint. Stale-stamped or during-purge writes drop;
     * peek/consume evict + reject on mismatch (logical invalidation,
     * same shape as EpisodeLinkCache). One exemption: peekRecipePlan /
     * peekFailover for a handle of the installed bundle — the
     * currently-playing copy stays untouched across a flip.
     *
     * Deliberately NOT stamped: stagedDirectUrls (user-pasted/owned
     * route), stagedOfflineSidecars (downloads), and the metadata /
     * preference staging (manifest, live, coverage, tracks, headers,
     * segments, titleMeta, workRef, expandedBands, pickedBand) —
     * overwritten on restage; residual: stale headers/tracks under a
     * re-opened same handle pair with that same copy (accepted).
     */
    private data class Staged<T>(val value: T, val generation: String?)

    private fun stageAllowed(generation: String?): Boolean =
        generation == CacheGeneration.current && !CacheGeneration.purging.get()

    /**
     * Generation-drop log (31 Dec 2026, todayfiles/gd 409): a
     * plan/failover/ladder staging dropped by a generation flip
     * was silent, so the player loaded plan=false and the
     * legacy door 409'd with no trace of why. Name WHAT dropped
     * and the purge state only — never the generation value or
     * a handle. Pure log, no behaviour change.
     */
    private fun logGenerationDrop(what: String) {
        // runCatching: Log.i throws UnsatisfiedLinkError under
        // Robolectric/unit tests (no native log) — a pure log
        // must never break staging (same guard as MintWarmStore).
        runCatching {
            Log.i(
                "PlayerSessionStore",
                "generationDrop what=" + what +
                    " purging=" + CacheGeneration.purging.get(),
            )
        }
    }

    /** True when [key] names a rendition/backup of the installed bundle. */
    private fun isBundleHandle(key: String): Boolean =
        _bundle.value?.renditions?.any { rendition ->
            rendition.playback.streamId == key ||
                key in rendition.playback.backupStreamIds
        } == true

    private val _activeRenditionIndex = MutableStateFlow(-1)
    val activeRenditionIndex: StateFlow<Int> = _activeRenditionIndex.asStateFlow()

    private val _failoverLog = MutableStateFlow<List<FailoverRecord>>(emptyList())
    val failoverLog: StateFlow<List<FailoverRecord>> = _failoverLog.asStateFlow()

    /** "Settled on ..." banner content; null = silent start. */
    private val _settledBanner = MutableStateFlow<String?>(null)
    val settledBanner: StateFlow<String?> = _settledBanner.asStateFlow()

    /** Set by the service when playback fully died; UI shows retry / keep-on-device actions. */
    private val _giveUp = MutableStateFlow<Pair<String, HandoffWhy>?>(null)
    val giveUp: StateFlow<Pair<String, HandoffWhy>?> = _giveUp.asStateFlow()

    /**
     * Session 155 (S2): the last Media3 error recorded before a first frame
     * landed, if any — the exact code + first line the service's
     * `summarize` produced (e.g. "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
     * ..."). Null once playback starts or a new load begins, so a give-up
     * never reports a stale failure. The player ViewModel reads this when
     * its start deadline gives up, so the server's `failed` report names
     * the cause instead of only the timeout — the device test returns no
     * logcat, so this is the only copy of the error that leaves the phone.
     */
    private val _lastStartError = MutableStateFlow<String?>(null)
    val lastStartError: StateFlow<String?> = _lastStartError.asStateFlow()

    /**
     * The closed beacon class of that start error (http_status /
     * parse / decode / drm / network / timeout / unknown) plus its
     * HTTP status when one arrived. The give-up link report carries
     * the class in its failureClass field: ranking strikes on the
     * class, and a free-text summary alone left every black start
     * outside the host column. Class + status only, never a URL.
     */
    private val _lastStartErrorClass = MutableStateFlow<String?>(null)
    val lastStartErrorClass: StateFlow<String?> = _lastStartErrorClass.asStateFlow()
    private val _lastStartHttpStatus = MutableStateFlow(0)
    val lastStartHttpStatus: StateFlow<Int> = _lastStartHttpStatus.asStateFlow()

    /** Keep one start error for the give-up report; blank clears. */
    fun recordStartError(summary: String?, errorClass: String? = null, httpStatus: Int = 0) {
        val clean = summary?.takeIf { it.isNotBlank() }
        _lastStartError.value = clean
        _lastStartErrorClass.value = clean?.let {
            errorClass?.trim()?.takeIf { c -> c.isNotEmpty() }
        }
        _lastStartHttpStatus.value =
            if (clean != null && httpStatus in 100..599) httpStatus else 0
    }

    fun clearStartError() {
        _lastStartError.value = null
        _lastStartErrorClass.value = null
        _lastStartHttpStatus.value = 0
    }

    /**
     * H4 R7: a mid-playback failure the player ViewModel has not reported yet — the handle that
     * died AFTER the first frame, the failure class the server strikes on, and the human summary
     * for the report's error field. One-shot: the ViewModel consumes and clears it once, so a
     * report is sent exactly once per abandoned rendition. A hop that later succeeds does not
     * retract it, because the abandoned copy really did die; the next press must not re-serve it.
     * The service writes it (it owns the player error); the ViewModel reads it (it owns the
     * report call) — the same split as `lastStartError`.
     */
    data class MidPlaybackFailure(
        val handle: String,
        val failureClass: String,
        val summary: String,
    )

    private val _midPlaybackFailure = MutableStateFlow<MidPlaybackFailure?>(null)
    val midPlaybackFailure: StateFlow<MidPlaybackFailure?> = _midPlaybackFailure.asStateFlow()

    fun recordMidPlaybackFailure(handle: String, failureClass: String, summary: String) {
        val cleanHandle = handle.trim().takeIf { it.isNotEmpty() } ?: return
        val cleanClass = failureClass.trim().takeIf { it.isNotEmpty() } ?: return
        _midPlaybackFailure.value = MidPlaybackFailure(cleanHandle, cleanClass, summary)
    }

    fun clearMidPlaybackFailure() {
        _midPlaybackFailure.value = null
    }

    /** The active file ended and continuing needs UI/app involvement (next episode flow). */
    private val _nextEpisode = MutableStateFlow<NextEpisodeAction?>(null)
    val nextEpisode: StateFlow<NextEpisodeAction?> = _nextEpisode.asStateFlow()

    /**
     * The playhead tap the offline cache engine reads to buffer ahead of playback. Drop-oldest with
     * a one-slot buffer: a fast player never needs to queue history, and a slow engine consumer must
     * not be fed stale positions. [reportPlayhead] is the minimal public hook the player calls.
     */
    private val _playhead = MutableSharedFlow<PlayheadTick>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val playhead: SharedFlow<PlayheadTick> = _playhead.asSharedFlow()

    fun reportPlayhead(url: String?, positionMs: Long, durationMs: Long) {
        val clean = url?.trim()?.takeIf { it.isNotEmpty() } ?: return
        _playhead.tryEmit(PlayheadTick(clean, positionMs.coerceAtLeast(0L), durationMs.coerceAtLeast(0L)))
    }

    /**
     * The rung Auto is currently playing, mirrored for the UI. Null when Auto is not armed
     * (a hand-picked band, or a deep-linked title with no staged ladder), which is exactly
     * when the top bar must NOT show an Auto label.
     */
    private val _autoBand = MutableStateFlow<String?>(null)
    val autoBand: StateFlow<String?> = _autoBand.asStateFlow()

    fun setAutoBand(band: String?) {
        _autoBand.value = band?.takeIf { it.isNotBlank() }
    }

    /**
     * 3856: service stepped down after a refused band (handle to band).
     * The VM adopts it so its manual pin / quality label cannot
     * re-pin the refused band on the next tracks report.
     */
    private val _refusedBandFallback = MutableStateFlow<Pair<String, String>?>(null)
    val refusedBandFallback: StateFlow<Pair<String, String>?> = _refusedBandFallback.asStateFlow()

    fun announceRefusedBandFallback(handle: String, band: String) {
        _refusedBandFallback.value = handle to band
    }

    fun clearRefusedBandFallback() {
        _refusedBandFallback.value = null
    }

    /**
     * Exact/Smooth quality mode, shared VM -> service: the VM owns
     * the sheet toggle + persistence, the service reads it at
     * stall/refusal time to decide same-band-only (Exact) versus
     * the lower-band walk (Smooth). Smooth is the default.
     */
    private val _qualityMode = MutableStateFlow(QualityMode.SMOOTH)
    val qualityMode: StateFlow<QualityMode> = _qualityMode.asStateFlow()

    fun setQualityMode(mode: QualityMode) { _qualityMode.value = mode }

    /**
     * b3745: next episode's handle+title staged by the player VM so the
     * SERVICE ticker can preload its head in background (VM ticker dies
     * with the screen; service lives with playback).
     */
    @Volatile
    private var nextPreloadHandleBacking: String? = null

    @Volatile
    private var nextPreloadTitleBacking: String = ""

    /** Generation the staged next-preload seed was fetched under. */
    @Volatile
    private var nextPreloadGeneration: String? = null

    /**
     * Generation P1: a seed staged pre-flip reads as absent after
     * the flip — the service ticker must not preload another host's
     * head bytes. Callers unchanged; the gate lives in the getter.
     */
    val nextPreloadHandle: String?
        get() = nextPreloadHandleBacking
            ?.takeIf { nextPreloadGeneration == CacheGeneration.current }

    val nextPreloadTitle: String
        get() = if (nextPreloadHandle != null) nextPreloadTitleBacking else ""

    /** User's Data Saver setting, staged by VMs so the service load
     *  control can shrink the buffer only when the user asked. */
    @Volatile
    var dataSaverUserSetting: Boolean = false
        private set

    fun stageDataSaver(enabled: Boolean) {
        dataSaverUserSetting = enabled
    }

    /**
     * Premium episode guard staged by the player VM (design +
     * entitlement truth) so the SERVICE pack auto-seek at episode
     * end obeys the same lock as a Next tap. Defaults are the
     * shipped plan — master on, first 3 episodes free, not
     * entitled — so a service that starts before any VM collect
     * fails closed, never open.
     */
    @Volatile
    var premiumGuardMasterEnabled: Boolean = true
        private set

    @Volatile
    var premiumGuardEntitled: Boolean = false
        private set

    @Volatile
    var premiumGuardForAll: Boolean = false
        private set

    @Volatile
    var premiumGuardFreeEpisodeLimit: Int = 3
        private set

    fun stagePremiumEpisodeGuard(
        masterEnabled: Boolean,
        entitled: Boolean,
        premiumForAll: Boolean,
        freeEpisodeLimit: Int,
    ) {
        premiumGuardMasterEnabled = masterEnabled
        premiumGuardEntitled = entitled
        premiumGuardForAll = premiumForAll
        premiumGuardFreeEpisodeLimit = freeEpisodeLimit
    }

    /** True when [season]/[episode] is premium-locked for this viewer. */
    fun premiumEpisodeLocked(season: Int, episode: Int): Boolean {
        if (!premiumGuardMasterEnabled || premiumGuardEntitled || premiumGuardForAll) {
            return false
        }
        val limit = premiumGuardFreeEpisodeLimit
        return limit >= 0 && !(season == 1 && episode in 1..limit)
    }

    fun stageNextPreload(
        handle: String?,
        title: String = "",
        generation: String? = CacheGeneration.current,
    ) {
        val clean = handle?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            // Clearing always lands, purge or not.
            nextPreloadHandleBacking = null
            nextPreloadTitleBacking = ""
            nextPreloadGeneration = null
            return
        }
        if (!stageAllowed(generation)) return
        nextPreloadHandleBacking = clean
        nextPreloadTitleBacking = title
        nextPreloadGeneration = generation
    }

    /**
     * Lane 8: ONE next-episode seed claim shared by the player VM
     * (foreground) and PlaybackService (background). Both tick at the
     * same threshold; without this they pulled the same head twice
     * and stole current-episode bandwidth. First claim wins; the
     * claim stays after a landed seed (fire-once) and is released
     * only on failure/deferral so the other owner can retry.
     */
    private val nextPreloadClaims = LinkedHashSet<String>()

    @Synchronized
    fun claimNextPreload(handle: String): Boolean {
        val key = handle.trim()
        if (key.isEmpty() || key in nextPreloadClaims) return false
        nextPreloadClaims.add(key)
        while (nextPreloadClaims.size > 32) {
            nextPreloadClaims.remove(nextPreloadClaims.first())
        }
        return true
    }

    @Synchronized
    fun releaseNextPreloadClaim(handle: String) {
        nextPreloadClaims.remove(handle.trim())
    }

    /**
     * MX idea #3: the video decoder mode the player is built with. The
     * viewer's persisted choice lands here (the ViewModel loads it), a tap
     * on the top-bar chip writes here, and a decode failover writes here —
     * the service builds and rebuilds its player from this one value, so
     * there is never a second opinion about which decoder is in use.
     * Hardware is the default: nothing has opted into software yet.
     */
    private val _decoderMode = MutableStateFlow(DecoderMode.HARDWARE)
    val decoderMode: StateFlow<DecoderMode> = _decoderMode.asStateFlow()

    fun setDecoderMode(mode: DecoderMode) {
        _decoderMode.value = mode
    }

    /**
     * Frame-freeze ladder step 1: the service asks the screen (the
     * only surface owner) to rebind player null->player once, same
     * position. Nonce so repeat requests are distinct events.
     */
    private val _surfaceRebindNonce = MutableStateFlow(0L)
    val surfaceRebindNonce: StateFlow<Long> = _surfaceRebindNonce.asStateFlow()
    fun requestSurfaceRebind() {
        _surfaceRebindNonce.value += 1L
    }

    /**
     * Panel flag `frame_freeze_decoder_fallback_enabled`: ladder
     * step 2 (software/extension decoder rebuild). Absent config =
     * ON (safe rescue default); panel 0 kills only that step, the
     * rebind and copy hop still run.
     */
    @Volatile
    var frameFreezeDecoderFallbackEnabled: Boolean = true

    /**
     * MX idea #8: the audio enhancement the processor is applying right
     * now — the boost excess (the part of the level above unity, 1..2) and
     * the equalizer state. The ViewModel writes it whenever the level, the
     * user's volume or the EQ moves; the service collects it and pushes it
     * into the processor live, so a slider move needs no rebuild and a
     * rebuild never loses the mix. The decoder-mode pattern exactly: one
     * value, one flow, no second opinion.
     */
    private val _audioEnhancement = MutableStateFlow(AudioEnhancementSettings.DEFAULT)
    val audioEnhancement: StateFlow<AudioEnhancementSettings> = _audioEnhancement.asStateFlow()

    fun setAudioEnhancement(settings: AudioEnhancementSettings) {
        _audioEnhancement.value = settings
    }

    /**
     * REA #3 (VLC, Nov 2026): the audio sync offset in milliseconds;
     * positive = sound later than the picture, matching the subtitle
     * convention. The ViewModel writes it whenever the viewer moves the
     * sync sheet; the service collects it and pushes it into the delay
     * processor live, so a slider move needs no rebuild and a rebuild
     * never loses the offset. The decoder-mode pattern exactly: one
     * value, one flow, no second opinion.
     */
    private val _audioDelayMs = MutableStateFlow(0L)
    val audioDelayMs: StateFlow<Long> = _audioDelayMs.asStateFlow()

    fun setAudioDelayMs(delayMs: Long) {
        _audioDelayMs.value = delayMs
    }

    // Silent fallback (mockup): a decoder-mode hop announces nothing.
    // The failover log keeps the record for diagnostics only.

    /**
     * The viewer's live subtitle sync in milliseconds; positive = text later. Written by the
     * screen on every slider step and read on the playback thread by the decoder wrapper the
     * service installs ([com.raddstream.app.player.subtitles.OffsetSubtitleDecoderFactory]),
     * so it is deliberately volatile rather than flow-shaped: the renderer needs the value,
     * not a notification. The custom SRT/VTT overlay reads the same number from the UI state.
     */
    @Volatile
    var subtitleOffsetMs: Long = 0L

    /**
     * Track intent in force BEFORE prepare: preferred audio tags
     * (preference + fallback), subtitle tag or Off, stereo cap and
     * audio-only. The ViewModel publishes it the moment a
     * preference/Detail pick exists (controller or not); the
     * service installs it atomically before setMediaItem and on
     * every player rebuild, so the first buffered audio is already
     * the right language instead of a post-prepare override that
     * discards the buffered default into black silence.
     */
    data class TrackIntent(
        val audioTags: List<String> = emptyList(),
        val textTag: String? = null,
        val textDisabled: Boolean = false,
        val stereoOnly: Boolean = false,
        val audioOnly: Boolean = false,
    )

    private val _trackIntent = MutableStateFlow(TrackIntent())
    val trackIntent: StateFlow<TrackIntent> = _trackIntent.asStateFlow()
    fun setTrackIntent(intent: TrackIntent) { _trackIntent.value = intent }

    /** Load requests posted by the ViewModel, consumed by the service via [currentRequest]. */
    private val _loadRequest = MutableStateFlow<LoadRequest?>(null)
    val loadRequest: StateFlow<LoadRequest?> = _loadRequest.asStateFlow()

    /**
     * The one Auto-quality picture, shared on purpose: the service feeds it measured
     * transfers and asks it which rung to play, the ViewModel only reads [currentBand] and
     * [estimateBps] to label the top bar. Two players would mean two estimates and two
     * opinions about the same network, which is how a quality switch oscillates.
     */
    val autoQuality = AutoQualityDirector()

    data class LoadRequest(
        val nonce: Long,
        val resumePositionMs: Long,
        val startOverrideMs: Long?,
        val title: String,
        // Identity binding (14 Dec 2026): snapshot of the bundle
        // this request was made for. A collector that runs after
        // the NEXT title installed its bundle must drop this
        // request, not load the new title at the old position
        // (Endgame 2:35:34 inherited by Ramparts S1E1).
        val bundleIdentity: String? = null,
        // Batch6: a quality switch / retry while paused must stay
        // paused — the load used to force playWhenReady=true.
        val playWhenReady: Boolean = true,
        /** 3745: manual Retry reloads the ACTIVE copy, not rank-1 again. */
        val retryActive: Boolean = false,
        /** P0-3: viewer Retry is a fresh press — reset the fallback walk. */
        val freshAttempt: Boolean = false,
    )

    fun requestLoad(
        title: String,
        resumePositionMs: Long = 0,
        startOverrideMs: Long? = null,
        playWhenReady: Boolean = true,
        retryActive: Boolean = false,
        freshAttempt: Boolean = false,
    ) {
        // A fresh load supersedes any close still in flight.
        _closeRequest.value = null
        _loadRequest.value = LoadRequest(
            nonce = System.nanoTime(),
            resumePositionMs = resumePositionMs,
            startOverrideMs = startOverrideMs,
            title = title,
            bundleIdentity = bundleIdentity(_bundle.value),
            playWhenReady = playWhenReady,
            retryActive = retryActive,
            freshAttempt = freshAttempt,
        )
    }

    /**
     * Batch6 FF fix: reload the SAME active rendition at a seek target.
     * A direct seek past the buffered edge on a progressive print makes
     * Media3 issue a Range request the upstream often refuses (403/429/
     * no-Range) — playback died with "Can't play this" on a +10 tap
     * (3615). A reload at the target goes through the seek proxy
     * (resume > 0), which guarantees Range, and keeps the same print
     * and quality instead of hopping prints.
     */
    data class SeekReloadRequest(
        val nonce: Long,
        val targetMs: Long,
        val playWhenReady: Boolean,
        val bundleIdentity: String? = null,
        val streamId: String? = null,
    )

    private val _seekReloadRequest = MutableStateFlow<SeekReloadRequest?>(null)
    val seekReloadRequest: StateFlow<SeekReloadRequest?> = _seekReloadRequest.asStateFlow()

    fun requestSeekReload(targetMs: Long, playWhenReady: Boolean) {
        _seekReloadRequest.value = SeekReloadRequest(
            nonce = System.nanoTime(),
            targetMs = targetMs,
            playWhenReady = playWhenReady,
            bundleIdentity = bundleIdentity(_bundle.value),
            streamId = activeRendition()?.playback?.streamId,
        )
    }

    /**
     * Viewer closed the video (player exit / PiP close, 31 Dec
     * 2026): the service must stop, clear its media items and drop
     * the media notification — a paused READY item left behind
     * kept the notification showing a ready/running video with
     * nothing on screen. Posted through the store (same process)
     * because a MediaController stop issued in onCleared races the
     * controller release right after it and can be lost. Identity
     * bound like load/seek: a close for the previous title must
     * never kill the title that replaced it.
     */
    data class CloseRequest(
        val nonce: Long,
        val bundleIdentity: String? = null,
    )

    private val _closeRequest = MutableStateFlow<CloseRequest?>(null)
    val closeRequest: StateFlow<CloseRequest?> = _closeRequest.asStateFlow()

    fun requestClose() {
        _closeRequest.value = CloseRequest(
            nonce = System.nanoTime(),
            bundleIdentity = bundleIdentity(_bundle.value),
        )
    }

    fun awaitNextEpisode(action: NextEpisodeAction) {
        _nextEpisode.value = action
    }

    fun clearNextEpisode() {
        _nextEpisode.value = null
    }

    fun installBundle(newBundle: PlaybackBundle) {
        // A pending seek-reload belongs to the old title; never
        // let it land on this bundle. Same for a pending close.
        _seekReloadRequest.value = null
        _closeRequest.value = null
        _bundle.value = newBundle
        _failoverLog.value = emptyList()
        _giveUp.value = null
        _nextEpisode.value = null
        _activeRenditionIndex.value = -1
        _settledBanner.value = null
        _refusedBandFallback.value = null
        // A new bundle is a new network picture and a new ladder; carry neither over.
        _autoBand.value = null
    }

    fun renditions(): List<PlaybackRendition> = _bundle.value?.renditions.orEmpty()

    /**
     * Pack Next/Prev/END: same file and same active rendition, new episode
     * identity. Unlike [installBundle], this must not reset the active index,
     * auto band, failover log, give-up state or settled banner. Staged sync
     * scopes for every rendition/backup are restaged to the new episode so
     * title, resume and history cannot keep writing under the old S:E.
     */
    fun retargetBundleEpisode(season: Int, episode: Int): Boolean {
        val bundle = _bundle.value ?: return false
        if (episode <= 0) return false
        val newSeason = season.takeIf { it > 0 } ?: bundle.target.season
        _bundle.value = bundle.copy(
            target = bundle.target.copy(
                kind = "episode",
                season = newSeason,
                episode = episode,
                episodeId = null,
            ),
        )
        val handles = bundle.renditions.flatMap { rendition ->
            listOfNotNull(rendition.playback.streamId?.takeIf { it.isNotBlank() }) +
                rendition.playback.backupStreamIds.filter { it.isNotBlank() }
        }.distinct()
        val currentScope = handles.firstNotNullOfOrNull { peekWorkRef(it) }
        if (currentScope != null) {
            val scope = currentScope.copy(season = newSeason, episode = episode)
            handles.forEach { stageWorkRef(it, scope) }
        }
        return true
    }

    fun activeRendition(): PlaybackRendition? = renditions().getOrNull(_activeRenditionIndex.value)

    /** 3864: keep the bundle's plan pointing at the recipe now playing,
     *  so the next refusal falls to the following rank, not rank 1 again. */
    fun updateRecipePlan(plan: RecipePlan) {
        val b = _bundle.value ?: return
        _bundle.value = b.copy(recipePlan = plan)
    }

    /**
     * Swap one rendition in place after Auto moved the playback to another rung of the SAME
     * ladder. Index-preserving on purpose: the failover plan, the cache session and the
     * resume position all key off the position in the list, and a rung change must not look
     * like a candidate change to any of them.
     */
    fun replaceRendition(index: Int, rendition: PlaybackRendition) {
        val b = _bundle.value ?: return
        val list = b.renditions
        if (index !in list.indices) return
        _bundle.value = b.copy(renditions = list.toMutableList().also { it[index] = rendition })
    }

    fun setActiveIndex(index: Int) {
        _activeRenditionIndex.value = index
        // Silent fallback (mockup): a new candidate is not yet playing,
        // so never announce it (the old banner said "Playing: <quality
        // · host>" before the hop even loaded, leaking the host and
        // lying when that copy then failed). Clear any stale banner;
        // buffering beside the title is the only wait signal, and the
        // error card appears only after every copy fails.
        _settledBanner.value = null
    }

    fun appendFailover(records: List<FailoverRecord>) {
        _failoverLog.value = _failoverLog.value + records
    }

    fun resetFailoverLog() {
        _failoverLog.value = emptyList()
    }

    fun markGaveUp(reason: String, why: HandoffWhy) {
        _giveUp.value = reason to why
    }

    /**
     * Hybrid recipe engine (10 Dec 2026): the service asks the player
     * screen's ViewModel for a mid-play re-mint. The service owns the
     * failover machine and knows the URL expired, but it holds no API
     * client (no Hilt in the service) — the ViewModel does, so the
     * request crosses the store as a one-shot signal and the ViewModel
     * re-runs the recipe, swaps the fresh URL into the rendition, and
     * re-loads at the saved position. One-shot, not state: a replayed
     * signal would re-mint a URL that already plays.
     */
    data class RecipeRemintRequest(
        val plan: RecipePlan,
        val index: Int,
        val positionMs: Long,
        /** 3864: hosts already refused this session — never re-mint them. */
        val triedRecipeIds: Set<String> = emptySet(),
    )

    private val _recipeRemintRequests =
        MutableSharedFlow<RecipeRemintRequest>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val recipeRemintRequests: SharedFlow<RecipeRemintRequest> = _recipeRemintRequests.asSharedFlow()

    fun requestRecipeRemint(
        plan: RecipePlan,
        index: Int,
        positionMs: Long,
        triedRecipeIds: Set<String> = emptySet(),
    ) {
        _recipeRemintRequests.tryEmit(
            RecipeRemintRequest(plan, index, positionMs, triedRecipeIds),
        )
    }

    fun clearGaveUp() {
        _giveUp.value = null
    }

    fun clearSettledBanner() {
        _settledBanner.value = null
    }

    /**
     * Hate-audit H9: Auto moved the band mid-title — say so once, briefly.
     * The settled banner is the screen's own 5s transient; a hand-picked
     * switch never calls this, so it only ever fires for Auto's own moves.
     */
    fun announceQualityChange(band: String) {
        _settledBanner.value = "Quality changed to $band"
    }

    /** Cache boundary identity for the current rendition (see CacheContract.kt). */
    fun cacheKey(): CacheSessionKey? {
        val b = _bundle.value ?: return null
        val r = activeRendition() ?: return null
        val url = r.playback.playUrl ?: return null
        if (url.isBlank()) return null
        return CacheSessionKey(
            renditionKey = "${b.session.id ?: "s"}-${r.releaseId}-${r.rank}",
            url = url,
        )
    }

    companion object {
        /** Process-wide instance used by the service and the screen's ViewModel. */
        val Instance: PlayerSessionStore by lazy { PlayerSessionStore() }

        /** A handful of open titles is all the staging a back-navigation ever needs. */
        // 24 self-evicted active identity on many-rung titles.
        const val MAX_STAGED_FAILOVERS = 192

        /** A minted copy that shows no frame inside this window never played. */
        const val PENDING_PLAYED_TTL_MS: Long = 10 * 60 * 1000L
        const val MAX_STAGED_LADDER_HANDLES = 192

        /**
         * How many launched addresses remember which work they are. Bigger than the failover
         * cap on purpose: one whole quality ladder is a dozen handles, and an eviction here
         * only costs the resume point of a title the viewer stopped opening.
         */
        const val MAX_STAGED_SCOPES = 96

        /** Shared scope key for expanded-band truth (3834 Lane A). */
        fun expandedBandsKey(workRef: String?, season: Int?, episode: Int?): String? =
            workRef?.trim()?.takeIf { it.isNotBlank() }
                ?.let { "$it|${season ?: 0}|${episode ?: 0}" }
    }

    /**
     * The silent runner-ups of the rung a playback is about to start from, staged by
     * the detail screen and read by the player.
     *
     * WHY HERE AND NOT IN THE NAVIGATION ROUTE: the route stays one opaque handle
     * (`player/{streamId}/{title}`), so a ladder of handles never enters the back
     * stack, saved state, a `radd://` deep link or a log. Handles only, in memory
     * only, on the main thread only — nothing here survives a process death, and a
     * deep-linked playback simply starts with no runner-ups, exactly as before.
     */
    private val stagedFailovers = LinkedHashMap<String, Staged<List<String>>>()

    fun stageFailover(
        streamId: String,
        handles: List<String>,
        generation: String? = CacheGeneration.current,
    ) {
        if (streamId.isBlank()) return
        if (!stageAllowed(generation)) {
            logGenerationDrop("stageFailover"); return
        }
        val clean = handles.filter { it.isNotBlank() && it != streamId }
        stagedFailovers.remove(streamId)
        if (clean.isNotEmpty()) stagedFailovers[streamId] = Staged(clean, generation)
        while (stagedFailovers.size > MAX_STAGED_FAILOVERS) {
            stagedFailovers.remove(stagedFailovers.keys.first())
        }
    }

    /**
     * Read without consuming: re-opening the same rung still gets
     * its runner-ups. Generation P1: a pre-flip entry evicts +
     * reads empty, unless the handle is the installed bundle's own
     * (currently-playing failover stays untouched).
     */
    fun peekFailover(streamId: String): List<String> {
        val staged = stagedFailovers[streamId] ?: return emptyList()
        if (staged.generation != CacheGeneration.current &&
            !isBundleHandle(streamId)
        ) {
            stagedFailovers.remove(streamId)
            logGenerationDrop("peekFailover")
            return emptyList()
        }
        return staged.value
    }

    /**
     * The manifest MIME a launched handle's bytes are, staged by the Live TV
     * screen next to the runner-ups of the launched rung and read by the
     * player when it opens the handle.
     *
     * WHY: every address this app plays is our own extensionless redirector,
     * and the reader is picked before the 302 is followed — so a Live TV
     * channel, which is always an HLS playlist (759/759 in the registry),
     * arrives at the player with nothing on it that says HLS, and the
     * progressive reader meets `#EXTM3U` where an MP4 box should be
     * (`UnrecognizedInputFormatException`, Robo #4). The MIME travels with
     * the handle instead of being guessed from an address that cannot
     * carry it; [PlaybackMediaItemFactory.manifestMimeType] normalises it
     * to the Media3 constant on the way out.
     *
     * Same discipline as [stageFailover]: in memory only, nothing survives a
     * process death. A playback launched any other way simply has no entry,
     * so it builds exactly as before — a bare movie handle stays progressive.
     */
    private val stagedManifestMimes = LinkedHashMap<String, String>()

    fun stageManifestMime(streamId: String, mimeType: String) {
        if (streamId.isBlank() || mimeType.isBlank()) return
        stagedManifestMimes.remove(streamId)
        stagedManifestMimes[streamId] = mimeType.trim()
        while (stagedManifestMimes.size > MAX_STAGED_FAILOVERS) {
            stagedManifestMimes.remove(stagedManifestMimes.keys.first())
        }
    }

    /** Read without consuming: re-opening the same channel still declares HLS. */
    fun peekManifestMime(streamId: String): String? = stagedManifestMimes[streamId]

    /**
     * The handles the Live TV screen staged as live channels. A channel's
     * HLS playlist can carry an end tag (a closed DVR window), so Media3's
     * `isCurrentMediaItemLive` reads false and the player shows the window
     * length (Discover Pakistan: 2:00:12) as a VOD duration with a seek bar.
     * The tap knows it is a channel before the first frame, so the flag
     * travels with the handle the same way the manifest MIME does — the
     * ticker ORs it with the Media3 value, and the duration/seek UI gates
     * on the result. Same discipline as [stageManifestMime]: in memory
     * only, nothing survives a process death. A handle with no entry — a
     * movie, a deep link — is not live, so it builds exactly as before.
     */
    private val stagedLiveChannels = LinkedHashSet<String>()

    fun stageLiveChannel(streamId: String) {
        if (streamId.isBlank()) return
        stagedLiveChannels.remove(streamId)
        stagedLiveChannels.add(streamId)
        while (stagedLiveChannels.size > MAX_STAGED_FAILOVERS) {
            stagedLiveChannels.remove(stagedLiveChannels.first())
        }
    }

    /** Read without consuming: re-opening the same channel is still live. */
    fun isLiveChannel(streamId: String): Boolean = stagedLiveChannels.contains(streamId)

    /**
     * The print's coverage — the episode boundaries and chapter titles — staged by the
     * detail screen next to the runner-ups of the launched rung and read by the player
     * when it opens the handle.
     *
     * Same discipline as [stageFailover]: in memory only, nothing survives a process
     * death. Only the v2 bundle carries this data (the v1 detail never serves the
     * offsets), so a playback launched the old way simply has no coverage, exactly as
     * before — the scrubber draws no ticks and the packed-file logic falls back to
     * the learned offsets it already keeps.
     */
    private val stagedCoverages = LinkedHashMap<String, Coverage>()

    fun stageCoverage(streamId: String, coverage: Coverage) {
        if (streamId.isBlank()) return
        stagedCoverages.remove(streamId)
        if (coverage.isPacked() || coverage.needsOffsetCalibration ||
            coverage.episodes.isNotEmpty() || coverage.offsetSeconds != null) {
            stagedCoverages[streamId] = coverage
        }
        while (stagedCoverages.size > MAX_STAGED_FAILOVERS) {
            stagedCoverages.remove(stagedCoverages.keys.first())
        }
    }

    /** Read without consuming: re-opening the same rung still gets its chapters. */
    fun peekCoverage(streamId: String): Coverage? = stagedCoverages[streamId]

    /**
     * The subtitle tracks the server harvested for a rendition (Gap A3),
     * staged by the detail screen next to the coverage of the launched
     * rung and read by the player when it opens the handle.
     *
     * Same discipline as [stageCoverage]: in memory only, nothing survives
     * a process death. Only the v2 bundle carries this data, so a playback
     * launched the old way simply has no tracks, exactly as before.
     */
    private val stagedTracks = LinkedHashMap<String, List<SubtitleTrackInfo>>()

    fun stageTracks(streamId: String, tracks: List<SubtitleTrackInfo>) {
        if (streamId.isBlank()) return
        stagedTracks.remove(streamId)
        if (tracks.isNotEmpty()) stagedTracks[streamId] = tracks
        while (stagedTracks.size > MAX_STAGED_FAILOVERS) {
            stagedTracks.remove(stagedTracks.keys.first())
        }
    }

    /** Read without consuming: re-opening the same rung still gets its tracks. */
    fun peekTracks(streamId: String): List<SubtitleTrackInfo> = stagedTracks[streamId].orEmpty()

    /**
     * G1 (9 Dec 2026): the per-URL request headers the server served for
     * a rendition, staged by the detail screen next to the coverage and
     * tracks of the launched rung and read by the player when it opens
     * the handle.
     *
     * Same discipline as [stageTracks]: in memory only, nothing survives
     * a process death. Only the v2 bundle carries this data, so a playback
     * launched the old way simply has no headers, exactly as before.
     * A backup hop keeps its own rendition's headers (it only rewrites
     * the address), so only the launched handle needs staging.
     */
    private val stagedHeaders = LinkedHashMap<String, Map<String, String>>()

    fun stageHeaders(streamId: String, headers: Map<String, String>) {
        // Empty staging must never wipe a staged identity.
        if (streamId.isBlank() || headers.isEmpty()) return
        stagedHeaders.remove(streamId)
        stagedHeaders[streamId] = headers
        while (stagedHeaders.size > MAX_STAGED_FAILOVERS) {
            stagedHeaders.remove(stagedHeaders.keys.first())
        }
    }

    /** Read without consuming: re-opening the same rung still gets its headers. */
    fun peekHeaders(streamId: String): Map<String, String> = stagedHeaders[streamId].orEmpty()

    /**
     * The Skip Intro / Skip Recap windows (MX #4) the server served for this
     * print, staged by the detail screen next to the coverage of the
     * launched rung and read by the player when it opens the handle.
     *
     * Same discipline as [stageCoverage]: in memory only, nothing survives
     * a process death. Only the v2 bundle carries this data, so a playback
     * launched the old way simply has no segments, exactly as before — no
     * button, never a guessed jump.
     */
    private val stagedSegments = LinkedHashMap<String, List<MediaSegment>>()

    fun stageSegments(streamId: String, segments: List<MediaSegment>) {
        if (streamId.isBlank()) return
        stagedSegments.remove(streamId)
        if (segments.isNotEmpty()) stagedSegments[streamId] = segments
        while (stagedSegments.size > MAX_STAGED_FAILOVERS) {
            stagedSegments.remove(stagedSegments.keys.first())
        }
    }

    /** Read without consuming: re-opening the same rung still gets its windows. */
    fun peekSegments(streamId: String): List<MediaSegment> = stagedSegments[streamId].orEmpty()

    /**
     * Hybrid recipe engine (10 Dec 2026): the ranked recipe plan for a
     * recipe-minted playback, staged by the detail screen next to the
     * coverage of the launched rung and read by the player when it opens
     * the key — so a mid-play expiry re-mints the SAME recipe instead of
     * re-pressing a URL whose window already closed.
     *
     * Same discipline as [stageCoverage]: in memory only, nothing survives
     * a process death. Only a recipe playback stages a plan, so every
     * other path simply has none, exactly as before.
     */
    private val stagedRecipePlans = LinkedHashMap<String, Staged<RecipePlan>>()

    fun stageRecipePlan(
        key: String,
        plan: RecipePlan,
        generation: String? = CacheGeneration.current,
    ) {
        if (key.isBlank()) return
        if (!stageAllowed(generation)) {
            logGenerationDrop("stageRecipePlan"); return
        }
        stagedRecipePlans.remove(key)
        stagedRecipePlans[key] = Staged(plan, generation)
        while (stagedRecipePlans.size > MAX_STAGED_FAILOVERS) {
            stagedRecipePlans.remove(stagedRecipePlans.keys.first())
        }
    }

    /**
     * Read without consuming: re-opening the same key still gets
     * its plan. Generation P1: a pre-flip plan evicts + reads null
     * (never remints another host), unless the key is the installed
     * bundle's own handle (currently-playing remint untouched).
     */
    fun peekRecipePlan(key: String): RecipePlan? {
        val staged = stagedRecipePlans[key] ?: return null
        if (staged.generation != CacheGeneration.current &&
            !isBundleHandle(key)
        ) {
            stagedRecipePlans.remove(key)
            logGenerationDrop("peekRecipePlan")
            return null
        }
        return staged.value
    }

    /**
     * Recipe-handle marker (31 Dec 2026, todayfiles/gd 409):
     * Detail marks a handle whose copy mints from a recipe, so
     * the player can tell "recipe copy, plan lost" (honest
     * fail, never the 409 legacy door) from a true legacy
     * handle (stream door as before) when plan=false. A local
     * recipe- handle is a recipe copy by construction. The
     * marker is generation-exempt on purpose: it carries no
     * host/plan identity, only "mint required" truth, and the
     * generation flip that drops the plan is exactly when the
     * player still needs it to refuse the 409 door.
     */
    private val stagedRecipeHandles = LinkedHashMap<String, Staged<Boolean>>()

    fun stageRecipeHandle(
        key: String,
        @Suppress("UNUSED_PARAMETER")
        generation: String? = CacheGeneration.current,
    ) {
        if (key.isBlank()) return
        stagedRecipeHandles.remove(key)
        stagedRecipeHandles[key] = Staged(true, generation)
        while (stagedRecipeHandles.size > MAX_STAGED_FAILOVERS) {
            stagedRecipeHandles.remove(stagedRecipeHandles.keys.first())
        }
    }

    fun isRecipeHandle(key: String?): Boolean {
        val handle = key?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (handle.startsWith("recipe-")) return true
        return stagedRecipeHandles[handle]?.value == true
    }

    /**
     * A recipe `played` report waiting for its first frame.
     *
     * FLAW (24 Dec 2026): every mint site reported `played` at mint
     * time, before Media3 had shown one frame. A copy that minted
     * and then sat black (Stranger Things: mint ok, picture never
     * landed) banked a played vote and ranking kept serving it
     * first — the report poisoned the very ranking it feeds.
     *
     * Now the mint only STAGES the report under the handle that
     * will load it; the player consumes it on the rendered first
     * frame (or the audio-only proven start) and only then
     * sends `played`. No frame, no report: a failure clears it, a
     * hop to another handle leaves it keyed to the dead handle,
     * and [PENDING_PLAYED_TTL_MS] expires it so a later re-open
     * can never inherit a stale vote. Same discipline as
     * [stageRecipePlan]: in memory only, capped, newest per handle.
     */
    data class PendingPlayedReport(
        val plan: RecipePlan,
        val recipe: WireRecipe,
        /** Band the mint actually asked for; the report names this band. */
        val mintedBand: String?,
        val stagedAtMs: Long,
        /** Generation P1: generation the mint was fetched under. */
        val generation: String? = CacheGeneration.current,
    )

    private val stagedPendingPlayed = LinkedHashMap<String, PendingPlayedReport>()

    fun stagePendingPlayedReport(
        handle: String,
        plan: RecipePlan,
        recipe: WireRecipe,
        mintedBand: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        generation: String? = CacheGeneration.current,
    ) {
        if (handle.isBlank() || !stageAllowed(generation)) return
        stagedPendingPlayed.remove(handle)
        stagedPendingPlayed[handle] =
            PendingPlayedReport(plan, recipe, mintedBand, nowMs, generation)
        while (stagedPendingPlayed.size > MAX_STAGED_FAILOVERS) {
            stagedPendingPlayed.remove(stagedPendingPlayed.keys.first())
        }
    }

    /**
     * Take the pending report for [handle] exactly once, or null
     * when none was staged, another handle is playing, or the mint
     * is too old to be the frame that just landed.
     */
    fun consumePendingPlayedReport(
        handle: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): PendingPlayedReport? {
        val key = handle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val pending = stagedPendingPlayed.remove(key) ?: return null
        if (nowMs - pending.stagedAtMs > PENDING_PLAYED_TTL_MS) return null
        // Generation P1: no bundle exemption for the vote — a frame
        // landing post-flip must not credit a pre-flip mint.
        if (pending.generation != CacheGeneration.current) return null
        return pending
    }

    /** No frame will come for this handle: its vote must never land. */
    fun clearPendingPlayedReport(handle: String?) {
        val key = handle?.trim()?.takeIf { it.isNotEmpty() } ?: return
        stagedPendingPlayed.remove(key)
    }

    /**
     * 3941 flaw 1: a downloaded file's separate audio/subtitle
     * sidecars, staged under the file's local URI by Downloads /
     * Detail before local play and read by PlaybackService on every
     * load of that URI (audio merged, subtitles as configurations).
     * Same discipline as [stageRecipePlan]: in memory only; a stream
     * URI simply has none.
     */
    private val stagedOfflineSidecars = LinkedHashMap<String, List<OfflineSidecar>>()

    fun stageOfflineSidecars(localUri: String, sidecars: List<OfflineSidecar>) {
        if (localUri.isBlank()) return
        stagedOfflineSidecars.remove(localUri)
        if (sidecars.isNotEmpty()) stagedOfflineSidecars[localUri] = sidecars
        while (stagedOfflineSidecars.size > MAX_STAGED_FAILOVERS) {
            stagedOfflineSidecars.remove(stagedOfflineSidecars.keys.first())
        }
    }

    /** Read without consuming: reloads/rebuilds keep the sidecars. */
    fun peekOfflineSidecars(localUri: String?): List<OfflineSidecar> =
        localUri?.let { stagedOfflineSidecars[it] }.orEmpty()

    /**
     * The rung list Auto may move along, staged by the detail screen next to the runner-ups
     * of the launched rung and read by the service when it arms [autoQuality].
     *
     * Same discipline as [stageFailover]: bands and handles only, in memory only, nothing
     * survives a process death. A deep-linked playback simply has no ladder, so Auto has
     * nowhere to move and stays silent rather than inventing a rung.
     */
    private val stagedAutoLadders = LinkedHashMap<String, Staged<AutoLadderPlan>>()

    fun stageAutoLadder(
        streamId: String,
        rungs: List<LadderRung>,
        startBand: String?,
        auto: Boolean,
        explicitStart: Boolean = false,
        resolvedStart: Boolean = false,
        autoBand: String? = null,
        // APK4423: a proven race winner (<=720 candidates failed or
        // absent) keeps its honest band; the cap below is for pointer
        // seeds, and relabelling a 1080 winner as 720 lies about the
        // file actually loading.
        lockedWinner: Boolean = false,
        generation: String? = CacheGeneration.current,
    ) {
        if (streamId.isBlank()) return
        if (!stageAllowed(generation)) {
            logGenerationDrop("stageAutoLadder"); return
        }
        val usable = rungs.filter { it.usable }.distinctBy { it.band }
        // 3769: index the plan under EVERY handle that can become active
        // (resolved start rung, failover backup, next-episode hop), not
        // only the tapped winner. Playback moves to another rung/backup
        // without returning to Detail; a plan keyed only to the winner
        // vanished there — AUTO label lost and the error card had no
        // Change quality (One Piece Hindi / Dunya, 3769).
        val handles = (listOf(streamId) + usable.flatMap { listOf(it.streamId) + it.backupHandles })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        handles.forEach { stagedAutoLadders.remove(it) }
        if (usable.isNotEmpty()) {
            // APK4411: even if a caller stages the server 1080 pointer as
            // Auto start, first frame caps at <=720 when such a rung is
            // usable. Explicit manual taps are never retargeted.
            // v90 drift: lockedWinner must not exempt the cap
            // when a <=ceiling rung is usable -- a mint that
            // seeded above the pick staged its 1080p band as a
            // locked winner and every later arm/watchdog hop
            // believed 1080p. A sole above-ceiling ladder still
            // keeps its honest band (no <=ceiling rung below).
            val cappedStart = if (auto && !explicitStart &&
                bandHeight(startBand.orEmpty()) > LadderForScope.AUTO_FIRST_FRAME_CEILING
            ) usable.filter { bandHeight(it.band) in 1..LadderForScope.AUTO_FIRST_FRAME_CEILING }
                .maxByOrNull { bandHeight(it.band) }?.band ?: startBand else startBand
            // APK4414 hole: startBand was capped but autoBand kept
            // the server 1080 pointer, so in-player "Auto" tap
            // re-targeted 1080 (AUTO1080 black) even after a 720
            // start. Cap the Auto pointer the same way; explicit
            // manual starts keep their band untouched.
            val cappedAutoBand = if (auto && !explicitStart &&
                bandHeight(autoBand.orEmpty()) > LadderForScope.AUTO_FIRST_FRAME_CEILING
            ) usable.filter { bandHeight(it.band) in 1..LadderForScope.AUTO_FIRST_FRAME_CEILING }
                .maxByOrNull { bandHeight(it.band) }?.band ?: autoBand else autoBand
            val plan = AutoLadderPlan(
                usable, cappedStart?.takeIf { it.isNotBlank() }, auto,
                autoBand = cappedAutoBand, explicitStart = explicitStart,
                resolvedStart = resolvedStart, lockedWinner = lockedWinner,
            )
            handles.forEach { stagedAutoLadders[it] = Staged(plan, generation) }
        }
        // 3777: one plan is indexed under every rung+backup handle, so a
        // 24-handle cap evicted the plan's OWN start handle (AUTO label +
        // Change quality vanished after failover). Cap handles generously
        // and evict whole oldest plans, never single handles of a live plan.
        while (stagedAutoLadders.size > MAX_STAGED_LADDER_HANDLES) {
            val oldestPlan = stagedAutoLadders.values.first().value
            stagedAutoLadders.entries.removeAll { it.value.value === oldestPlan }
        }
    }

    /**
     * Generation P1: a pre-flip ladder evicts whole (every handle
     * of the plan) + reads null — a quality switch onto a pre-flip
     * rung is a new copy choice, so no bundle exemption here; the
     * UI loses Change-quality until re-Detail (accepted P1 trade).
     */
    fun peekAutoLadder(streamId: String?): AutoLadderPlan? {
        val key = streamId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val staged = stagedAutoLadders[key] ?: return null
        if (staged.generation != CacheGeneration.current) {
            stagedAutoLadders.entries.removeAll { it.value.value === staged.value }
            logGenerationDrop("peekAutoLadder")
            return null
        }
        return staged.value
    }

    /**
     * 3834 Lane A: in-manifest bands proven by the player for one scope
     * (workRef|season|episode), shared back to Detail so its quality
     * selector stops saying only Auto·720p after the master proved
     * 480/720/1080. In-memory only, like every staging here.
     */
    private val expandedBandsByScope = LinkedHashMap<String, List<String>>()

    fun stageExpandedBands(scopeKey: String, bands: List<String>) {
        val key = scopeKey.trim()
        val usable = bands.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct()
        if (key.isEmpty() || usable.size <= 1) return
        expandedBandsByScope.remove(key)
        expandedBandsByScope[key] = usable
        while (expandedBandsByScope.size > 32) {
            expandedBandsByScope.remove(expandedBandsByScope.keys.first())
        }
    }

    fun peekExpandedBands(scopeKey: String?): List<String> =
        scopeKey?.trim()?.takeIf { it.isNotEmpty() }?.let { expandedBandsByScope[it] }.orEmpty()

    /** 3843: player's picked band per scope ("auto" or band), shared back to Detail. */
    private val pickedBandByScope = LinkedHashMap<String, String>()
    fun stagePickedBand(scopeKey: String, band: String?, auto: Boolean) {
        val key = scopeKey.trim(); if (key.isEmpty()) return
        pickedBandByScope.remove(key)
        pickedBandByScope[key] = if (auto) "auto" else band?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return
        while (pickedBandByScope.size > 32) pickedBandByScope.remove(pickedBandByScope.keys.first())
    }
    fun peekPickedBand(scopeKey: String?): String? =
        scopeKey?.trim()?.takeIf { it.isNotEmpty() }?.let { pickedBandByScope[it] }


    /** One scope's rung list, the rung playback starts on, and whether Auto owns the choice. */
    data class AutoLadderPlan(
        val rungs: List<LadderRung>,
        val startBand: String?,
        val auto: Boolean,
        /** The rung the server called best-and-playable — what choosing "Auto" means here. */
        val autoBand: String? = null,
        /**
         * Frame-audit P2 (29 Nov 2026): true when the start band came from an
         * explicit tap — a Detail quality chip or an in-player rung tap — so
         * Data Saver must NOT silently cap it down to 480p. An explicit
         * choice outranks the saver; only Auto's own pick may be capped.
         */
        val explicitStart: Boolean = false,
        /** b3745: startBand already went through the single resolver; UI/service trust it as-is. */
        val resolvedStart: Boolean = false,
        /** APK4423: startBand is a proven race winner, honest even above ceiling. */
        val lockedWinner: Boolean = false,
    )

    /**
     * Which work a launched rung actually is, in the ONLY form the sync account accepts: the
     * handle the server minted, plus the scope the viewer asked for. Staged by the detail
     * screen beside [stageFailover], read by the player when it reports a position or looks
     * up a resume point from another device.
     *
     * Same discipline as the ladder staging, on purpose: handles only, in memory only, nothing
     * here survives a process death, and a playback that was deep-linked simply has no entry —
     * so it syncs nothing rather than guessing which work a bare stream handle belongs to.
     * A raw work key is NOT staged here: it can name a source site, and this map's values are
     * the only legal way to point at a work on the account surface.
     */
    private val stagedWorkRefs = LinkedHashMap<String, SyncScope>()

    fun stageWorkRef(streamId: String, scope: SyncScope?) {
        if (streamId.isBlank() || scope == null) return
        stagedWorkRefs.remove(streamId)
        stagedWorkRefs[streamId] = scope
        while (stagedWorkRefs.size > MAX_STAGED_SCOPES) {
            stagedWorkRefs.remove(stagedWorkRefs.keys.first())
        }
    }

    fun peekWorkRef(streamId: String?): SyncScope? =
        streamId?.trim()?.takeIf { it.isNotEmpty() }?.let { stagedWorkRefs[it] }

    /**
     * D-35: the title's display metadata, staged by the detail screen beside the
     * sync scope and read by the player when it opens the handle — the loading
     * state shows the poster, never a black void; the TopBar subtitle prints the
     * year; the pause strip shows the cast. Same discipline as the scope staging:
     * handles only, in memory only, nothing survives a process death, and a
     * deep-linked playback simply has no entry, so it shows no poster rather than
     * guessing one. Cast names arrive already parsed (`parseCastNames`, cap 12).
     */
    private val stagedTitleMeta = LinkedHashMap<String, TitleMeta>()

    fun stageTitleMeta(streamId: String, meta: TitleMeta?) {
        if (streamId.isBlank() || meta == null) return
        stagedTitleMeta.remove(streamId)
        stagedTitleMeta[streamId] = meta
        while (stagedTitleMeta.size > MAX_STAGED_SCOPES) {
            stagedTitleMeta.remove(stagedTitleMeta.keys.first())
        }
    }

    fun peekTitleMeta(streamId: String?): TitleMeta? =
        streamId?.trim()?.takeIf { it.isNotEmpty() }?.let { stagedTitleMeta[it] }

    /** The title metadata for what is currently playing, or null when nothing was staged. */
    fun currentTitleMeta(): TitleMeta? = peekTitleMeta(activeRendition()?.playback?.streamId)

    /** Display metadata for one title: poster, year, cast — nothing that identifies a host. */
    data class TitleMeta(
        val posterUrl: String?,
        val year: Int?,
        val castNames: List<String>,
        /** Catalog runtime minutes for the duration fallback; null = unknown. */
        val runtimeMinutes: Int? = null,
        /** Exact known duration (recipe/guide/inline), ms; 0 = unknown. */
        val durationMs: Long = 0L,
        /** Quality band chosen for this scope; null = Auto/unknown. */
        val qualityBand: String? = null,
    )

    /**
     * A pasted direct video link, staged by the search screen under a one-time
     * opaque key and read by the player when it opens that key.
     *
     * WHY HERE AND NOT IN THE NAVIGATION ROUTE: the route stays one opaque
     * handle (`player/{streamId}/{title}`), so a viewer's pasted address never
     * enters the back stack, saved state, a `radd://` deep link or a log — see
     * [Screen.Player] for the rule. The key is `direct-<uuid>`; the address
     * lives in memory only, under the same cap as the failover staging, and a
     * playback that was deep-linked simply has no entry, so it resolves the
     * key against the redirector exactly as an unknown handle would.
     */
    private val stagedDirectUrls = LinkedHashMap<String, String>()

    fun stageDirectUrl(url: String): String {
        val clean = url.trim()
        require(clean.isNotBlank()) { "stageDirectUrl needs a non-blank url" }
        val key = "direct-" + java.util.UUID.randomUUID().toString()
        stagedDirectUrls[key] = clean
        while (stagedDirectUrls.size > MAX_STAGED_FAILOVERS) {
            stagedDirectUrls.remove(stagedDirectUrls.keys.first())
        }
        return key
    }

    /** Probe-measured Range truth per staged direct key (Team B
     *  no-range progressive): false stages seekable=false so the
     *  seek proxy carries resume/scrub/moov-tail seeks. */
    private val stagedRangeSupported = LinkedHashMap<String, Boolean>()

    fun stageRangeSupported(key: String, rangeSupported: Boolean?) {
        if (rangeSupported == null) return
        stagedRangeSupported[key] = rangeSupported
        while (stagedRangeSupported.size > MAX_STAGED_FAILOVERS) {
            stagedRangeSupported.remove(stagedRangeSupported.keys.first())
        }
    }

    fun peekRangeSupported(key: String?): Boolean? =
        key?.trim()?.takeIf { it.isNotBlank() }?.let { stagedRangeSupported[it] }

    /** Read without consuming: re-opening the same key still gets its address. */
    fun peekDirectUrl(key: String?): String? =
        key?.trim()?.takeIf { it.isNotBlank() }?.let { stagedDirectUrls[it] }

    /** The scope the viewer is currently watching, or null when nothing was staged. */
    fun currentSyncScope(): SyncScope? = peekWorkRef(activeRendition()?.playback?.streamId)

    /** One work, one scope: what a resume point is actually about. */
    data class SyncScope(
        val workRef: String,
        val season: Int,
        val episode: Int,
        /**
         * The catalog row this scope names. Staged beside [workRef] so the player can plan
         * the NEXT episode (its ladder lives behind this id) without re-deriving a work from
         * a title. 0 = the caller could not name one; the player then plans nothing.
         */
        val postId: Int = 0,
        /** `posts.content_type`; series-like values arm auto-advance and binge pre-caching. */
        val workType: String? = null,
        /** The v2 work id when the detail was opened by work (postId may be 0 then). */
        val workId: Long = 0L,
        /**
         * True when [workRef] is a device-local stand-in (`local-post:` /
         * `local-work:`) minted because the catalog row carried no server
         * handle. Local history/resume use it exactly like a real handle;
         * nothing may ever send it to the sync account.
         */
        val localOnly: Boolean = false,
    )
}


/** Stable identity of one installed bundle for request binding. */
fun bundleIdentity(bundle: PlaybackBundle?): String? {
    bundle ?: return null
    val t = bundle.target
    val first = bundle.renditions.firstOrNull()?.playback?.streamId.orEmpty()
    return "${t.kind}:${t.id}:${t.season}:${t.episode}:${t.workKey}:$first"
}
