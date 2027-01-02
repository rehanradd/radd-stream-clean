@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.raddstream.app.player

import com.raddstream.app.data.CrashRecorder

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.PlaybackBeacons
import com.raddstream.app.data.Telemetry
import com.raddstream.app.data.downloads.DeviceDownloadsRepository
import com.raddstream.app.data.downloads.PlaybackBufferingGate
import com.raddstream.app.data.downloads.PreloadDownloadCover
import com.raddstream.app.data.downloads.SharedDownloadGate
import com.raddstream.app.data.downloads.preloadDownloadCover
import com.raddstream.app.data.probe.ProbePlaybackGate
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.MediaDownloadCache
import com.raddstream.app.http.HeaderAwareHttpDataSourceFactory
import com.raddstream.app.http.MediaHttpDataSource
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.PostHealthOutcome
import com.raddstream.app.player.audio.DelayAudioProcessor
import com.raddstream.app.player.audio.EnhancementAudioProcessor
import com.raddstream.app.player.recipe.GiantsPreloadPolicy
import com.raddstream.app.player.recipe.mintedBand
import com.raddstream.app.player.recipe.shouldRemintSameRecipeOn403or409
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Media3 `MediaSessionService` owning the single app-wide [ExoPlayer].
 *
 * Responsibilities (mirrors API_V2.md §5 "App behaviour the contract mandates" + MX parity):
 *  - **Failover**: on a player error, consult [FailoverStateMachine] (retry once → next rank,
 *    max_ranks cap) while preserving the playback position across the switch, and record
 *    *which print settled and why each previous candidate died* in [PlayerSessionStore] so
 *    the overlay can tell the user.
 *  - **In-file episode advance**: when a packed print (season_pack / episode_range) ends and
 *    the next episode's offset is known (learned `cat_offsets` semantics or server chapter
 *    row), seek instead of stopping; otherwise hand a [NextEpisodeAction] to the UI.
 *  - **Media session**: notifications, lock screen, headset buttons and `PlaybackService`
 *    background survival come free from `MediaSession` — the screen controls it via
 *    `MediaController` (PlayerViewModel), never a second player.
 *  - **Auto quality**: when the viewer left the ladder on Auto, Media3's own load
 *    statistics (bytes and wall time per finished load) feed
 *    [AdaptiveQualitySwitcher] through the shared [PlayerSessionStore.autoQuality]
 *    director, and a rung change is applied as a same-position handle swap on our own
 *    redirector — see [evaluateAutoQuality].
 *
 * The UI-side commands arrive through the shared [PlayerSessionStore] (same process) — no
 * Intent serialization. Which container a link is gets declared per item by
 * [PlaybackMediaItemFactory] (our play addresses carry no file extension, so Media3 cannot
 * infer one); everything below that stays Media3's own — the default media source factory picks
 * the HLS, DASH and progressive readers from the declared type, and `media3-exoplayer-hls` plus
 * `media3-exoplayer-dash` are already dependencies.
 */
@OptIn(UnstableApi::class)
/**
 * Loader load-control for staged switch/seek + Detail/Live preview
 * (built here: one builder owner). Capped on every tier — byte cap
 * honoured (prioritizeTime=false) — so a preload/preview beside the
 * real player never holds a second full cushion (P0 RAM).
 * Callers that know the device pass [Context]; the legacy Boolean
 * shape defaults to the MID cap, never the old uncapped HIGH shape
 * (no caller ever passed lowTier, so MID/HIGH preload was uncapped).
 */
fun preloadLoadControl(onWifi: Boolean, tier: RamTier): DefaultLoadControl =
    DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            PlayerBuffering.preloadMinBufferMs(tier),
            PlayerBuffering.preloadMaxBufferMs(tier),
            250, 1_000,
        )
        .setTargetBufferBytes(PlayerBuffering.preloadTargetBufferBytes(tier))
        .setPrioritizeTimeOverSizeThresholds(PlayerBuffering.preloadPrioritizeTime(tier))
        .build()

fun preloadLoadControl(context: Context, onWifi: Boolean): DefaultLoadControl =
    preloadLoadControl(onWifi, context.ramTier())

fun preloadLoadControl(onWifi: Boolean, lowTier: Boolean = false): DefaultLoadControl =
    preloadLoadControl(onWifi, if (lowTier) RamTier.LOW else RamTier.MID)

internal fun Context.ramTier(): RamTier {
    val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ?: return RamTier.MID
    val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    // Process bitness, not device ABIs: a v7a split installed on a
    // 64-bit phone still runs as a 32-bit process (DeviceTier cap).
    return DeviceTier.tier(
        info.totalMem, am.isLowRamDevice, Build.VERSION.SDK_INT,
        is64BitProcess = android.os.Process.is64Bit(),
    )
}

internal fun Context.isLowTierDevice(): Boolean = ramTier() == RamTier.LOW

/**
 * RAM cap on the Auto default start (30 Dec 2026): screen + network
 * alone started a low-RAM device at 720p, heavy enough to freeze
 * before the first frame. The ceiling is the existing tier policy
 * ([DeviceTier.defaults] `autoQualityCeiling`: LOW 480p, MID/HIGH
 * 720p), fitted to this ladder as the highest rung at or below it.
 * The ceiling is hard, unlike the slow-network 480p soft target: a
 * LOW ladder of 360p + 720p starts at 360p, never the heavy 720p
 * the 3745 step-up seed would pick. When no rung sits at or below
 * the ceiling the band stands — the only copy there is plays
 * honestly labelled rather than naming a rung that does not exist.
 * An unknown-height band also stands; nothing is guessed. Pure so a
 * test can pin every branch.
 */
internal fun capAutoDefaultBandForRamTier(
    band: String?,
    tier: RamTier,
    rungBands: List<String>,
): String? {
    if (band == null) return null
    val ceiling = DeviceTier.defaults(tier).autoQualityCeiling
    if (bandHeight(band) <= ceiling) return band
    return rungBands
        .filter { bandHeight(it) in 1..ceiling }
        .maxByOrNull { bandHeight(it) }
        ?: band
}

/**
 * [capAutoDefaultBandForRamTier] with the arm gates: only Auto's own
 * default seed is capped. A remembered/manual quality (`auto` false
 * or an explicit/locked start) and a retryActive exact-copy reload
 * stand exactly as chosen — the cap never overrules the viewer.
 */
internal fun autoArmSeedBandForRamTier(
    band: String?,
    auto: Boolean,
    explicitOrLockedStart: Boolean,
    retryActive: Boolean,
    tier: RamTier,
    rungBands: List<String>,
): String? =
    if (auto && !explicitOrLockedStart && !retryActive) {
        capAutoDefaultBandForRamTier(band, tier, rungBands)
    } else {
        band
    }

/**
 * The screen/network Auto default fitted to [rungBands], then held
 * to the RAM-tier ceiling. Pure: the platform reads (smallest screen
 * width, downstream estimate, [Context.ramTier]) live in the caller.
 */
internal fun bundleAutoDefaultBandFor(
    rungBands: List<String>,
    isTablet: Boolean,
    isSlowNetwork: Boolean,
    tier: RamTier,
): String? {
    if (rungBands.isEmpty()) return null
    val fitted = AutoDefaultQuality.clampToLadder(
        AutoDefaultQuality.autoDefaultBand(
            isTablet = isTablet,
            isSlowNetwork = isSlowNetwork,
        ),
        rungBands,
    )
    return capAutoDefaultBandForRamTier(fitted, tier, rungBands)
}

// Perf: the opportunistic preview seed must not compete with the
// start it is seeding ahead of. It waits for a rendered first frame
// plus a healthy buffer ahead, the same 15 s the next-episode
// preload already requires, so a slow start spends every byte on
// the picture. Near the end the whole remainder is the buffer, so
// a short title seeds once it is buffered to its end instead of
// never reaching 15 s ahead. Pure so a test can pin every branch.
internal const val SEED_PREVIEW_BUFFERED_AHEAD_MS = 15_000L
internal const val SEED_PREVIEW_NEAR_END_MS = 20_000L

internal fun seedPreviewGateOpen(
    firstFrameSeen: Boolean,
    isPlaying: Boolean,
    playbackReady: Boolean,
    positionMs: Long,
    bufferedPositionMs: Long,
    durationMs: Long,
): Boolean {
    if (!firstFrameSeen || !isPlaying || !playbackReady) return false
    val bufferedAheadMs = bufferedPositionMs - positionMs
    if (bufferedAheadMs < 0L) return false
    if (bufferedAheadMs >= SEED_PREVIEW_BUFFERED_AHEAD_MS) return true
    if (durationMs <= 0L) return false
    val remainingMs = durationMs - positionMs
    return remainingMs in 1..SEED_PREVIEW_NEAR_END_MS &&
        bufferedPositionMs >= durationMs - 1_000L
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    /**
     * The session player: always the local [ExoPlayer] (Cast removed
     * 28 Dec 2026 — no receiver ever carries playback). Every position,
     * seek and state read goes through here.
     */
    private var player: Player? = null
    /** The same local ExoPlayer, typed for ExoPlayer-only APIs. */
    private var localPlayer: ExoPlayer? = null
    private val store: PlayerSessionStore = PlayerSessionStore.Instance

    /**
     * Offline sidecars by local URI from the download ledger
     * itself — every local play path (Home, Search, Library, next
     * episode, notification) gets audio/CC, not only the screens
     * that remembered to stage them. Staged sidecars still win
     * when a screen provided fresher ones.
     */
    private fun offlineSidecarsFor(uri: String?): List<OfflineSidecar> {
        val staged = store.peekOfflineSidecars(uri)
        if (staged.isNotEmpty() || uri.isNullOrBlank() ||
            !(uri.startsWith("file://") || uri.startsWith("content://"))
        ) return staged
        return runCatching {
            val repo = EntryPointAccessors.fromApplication(
                applicationContext,
                DeviceDownloadsEntryPoint::class.java,
            ).deviceDownloadsRepository()
            val (labels, uris) = repo.sidecarsForLocalUri(uri)
            classifyOfflineSidecars(labels, uris)
        }.getOrDefault(emptyList())
    }

    /**
     * Whether a device download already covers the next-episode
     * preload [handle] (READY / in-flight), from the ledger
     * itself. A failed lookup answers NONE — the seed proceeds
     * exactly as it did before this guard existed.
     */
    private fun nextPreloadDownloadCover(handle: String): PreloadDownloadCover =
        runCatching {
            val repo = EntryPointAccessors.fromApplication(
                applicationContext,
                DeviceDownloadsEntryPoint::class.java,
            ).deviceDownloadsRepository()
            preloadDownloadCover(repo.downloads.value, handle)
        }.getOrDefault(PreloadDownloadCover.NONE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CrashRecorder.coroutineExceptionHandler("playback-service"))
    private var failover: FailoverStateMachine? = null

    /**
     * MX idea #3: the decoder mode the current player was built with. The
     * store is the truth the ViewModel and the failover machine write; this
     * is the mirror the service reads so a rebuild only ever happens when
     * the requested mode differs from the running player.
     */
    private var currentDecoderMode: DecoderMode = DecoderMode.HARDWARE

    /** Native safety: FFmpeg-first only for the bounded decode rescue. */
    private var preferFfmpegAudio: Boolean = false

    /**
     * MX idea #8: the one enhancement processor for the life of the
     * service. It is injected into every player build (see the
     * `buildAudioSink` override in [buildPlayer]), so a live rebuild for
     * a decoder switch reuses the same instance — the mix survives the
     * rebuild, and a slider move applies live through the store
     * collection in [onCreate] with no rebuild at all.
     */
    private var enhancementProcessor = EnhancementAudioProcessor()

    /**
     * REA #3 (VLC, Nov 2026): the one delay processor for the life of
     * the service, same lifetime as the enhancement processor above.
     * It sits behind the enhancement processor in the sink chain, so it
     * always sees the enhanced PCM — a delay move applies live through
     * the store collection in [onCreate], and a rebuild reuses the same
     * instance, so the offset survives a decoder switch.
     */
    private var delayProcessor = DelayAudioProcessor()

    /** The beacon recorder: one finished session's measurements, per load. */
    private val beaconRecorder = PlaybackBeaconRecorder()

    /**
     * The stall watchdog (2026-11-12 rework, audit #1): one job per load,
     * armed by [loadRenditionOf], disarmed by the first frame. The
     * generation stops a stale watchdog from failing a load that already
     * replaced it.
     */
    private var watchdogJob: Job? = null
    private var watchdogGeneration = 0

    /**
     * The per-rung stall timer (3 Dec 2026, Doraemon): one job per load
     * beside the watchdog, armed and disarmed with it. Ten seconds with
     * no first frame and nothing buffered, and the rung is abandoned for
     * the next one — the same failover the watchdog performs, only
     * sooner. Same generation discipline as the watchdog: a stale timer
     * must never fail a load that already replaced it.
     */
    private var rungStallJob: Job? = null
    private var rungStallGeneration = 0

    /**
     * Bytes the player's data sources have transferred (network
     * and cache). The start timers read the delta in their window
     * as the progressing signal for loads whose buffered duration
     * is still 0 — a progressive MP4 fetching its moov box
     * buffers no samples until the box lands, so buffered alone
     * read a healthy Stranger Things load as stalled and killed
     * every copy at 6-9 s. See [StartDeadline.isProgressing].
     */
    private val mediaBytesTransferred = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * No-Range reopen-at-offset skip in flight (NoRangeSeekPolicy):
     * a direct progressive copy measured seekable=false loading at a
     * start position > 0 must skip-read the whole prefix, so the
     * start/rung/mid-play deadlines scale by skip bytes/throughput
     * instead of hopping mid-skip. Deadline is elapsedRealtime;
     * 0 = no skip. Extra time is spent only while bytes advance.
     */
    private var noRangeSkipDeadlineAtMs: Long = 0L
    private var noRangeSkipStartedAtMs: Long = 0L
    private var noRangeSkipDeadlineMs: Long = 0L
    private var noRangeSkipLastAdvanceBytes: Long = 0L
    private var noRangeSkipLastAdvanceAtMs: Long = 0L
    private val lastBytesDebugMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val lastBytesDebugTotal = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * A delayed failover hop (3 Dec 2026, inventory 1-5): hops wait — the
     * backoff grows per hop — so the job that will load the next copy is
     * held here until its delay elapses. One at a time: scheduling a new hop
     * cancels the old one, and a fresh load, a handoff or the service dying
     * cancels it too, so a hop can never land after the viewer moved on.
     */
    private var pendingHopJob: Job? = null

    /** Resume target for the rendition currently being loaded (seek once READY). */
    private var pendingResumeMs: Long? = null

    /** Batch6: play/pause intent for the next load (paused quality switch stays paused). */
    private var pendingPlayWhenReady: Boolean = true
    private var lastSeekReloadNonce: Long = -1L
    private var lastKnownPositionMs: Long = 0

    /**
     * Resume guard (3487): the start position of the current load,
     * preserved until the playhead is seen at >= guard - 2 s
     * ([ResumeGuard]). Unlike [pendingResumeMs] it is NOT spent by
     * [loadRenditionOf] — a quality fallback, retry, decoder rebuild
     * or hop that lands before the start seek does must reload
     * at the guard, not at the raw playhead that lost it. Cleared by
     * reaching it, an explicit viewer seek below it, Start over
     * (override 0), or a new title.
     */
    private var resumeGuardMs: Long = 0

    /**
     * Stall step-down (auto default, 8 Dec 2026): whether the current load
     * has shown its first frame. Buffering before the first frame is the
     * start, not a stall — the stall tracker only hears buffering after
     * this is true, exactly like the beacon recorder's own first-frame
     * gate. Reset on every load, so a rung switch's own re-buffering and a
     * new title's start never count as stalls.
     */
    private var firstFrameSeen: Boolean = false
    private var lastVideoFrameAtMs: Long = 0L

    // Perf: the rendition whose preview seed is waiting for the
    // first-frame plus buffered-ahead gate (seedPreviewGateOpen).
    // One at a time, replaced or cleared by every new load, so a
    // seed can only ever name the copy actually playing.
    private var pendingSeedRendition: PlaybackRendition? = null

    /**
     * The mid-play stall watchdog (9 Dec 2026, AirFlix §3 parity): thirty
     * seconds with no playhead advance after the first frame, and the
     * source is failed over through the same machine a player error uses.
     * The start watchdog above watches only the start and is disarmed by
     * the first frame; this one watches only after it. Fed by the
     * 2 s ticker ([evaluateMidPlayStall]), reset on every load, and reset
     * for the session on every new title — so a stall chain never crosses
     * titles and a hop onto a copy that stalls at once stays one chain.
     */
    private val midPlayWatchdog = MidPlayStallWatchdog()

    /** Slow-copy stall-cycle tracker (Chor): rides the same 2 s
     *  tick as [evaluateMidPlayStall]; see [SlowCopyStallTracker]. */
    private val slowCopyTracker = SlowCopyStallTracker()

    /**
     * Chor frozen frame: frame-progress watchdog NOT gated on the
     * first frame. READY+playing+clock advancing+no rendered frame
     * 4 s -> surface rebind once -> software/extension decoder
     * rebuild (panel flag) -> same-band copy hop. Reset per load,
     * except the decoder rebuild's own reload keeps spent stages.
     */
    private val frameFreezeWatchdog = FrameFreezeWatchdog()
    private var frameFreezePreserveStageOnNextLoad: Boolean = false
    private var frameFreezeHopSpent: Boolean = false
    private var localStallReloadUsedFor: String? = null

    /** The media-source factory of the current player build, for
     *  local stall recovery dropping merged sidecar legs. */
    private var offlineSidecarFactory: OfflineSidecarMediaSourceFactory? = null

    /** Local start-stall recovery stage per file URI: 1 = merged
     *  legs dropped, 2 = also restarted at 0. Bounded, per file. */
    private val localStartRecoveryStage = HashMap<String, Int>()

    /** Sole-copy network start recovery already spent, per URI. */
    private val soleCopyRecoveryUsedFor = HashSet<String>()

    /**
     * A2 (9 Dec 2026): the band an in-manifest Auto move pinned, and the video track
     * group it pinned. The rendition still names the old rung after such a move — no
     * handle was swapped — so [evaluateAutoQuality]'s re-sync reads this, not the
     * print, until a new item loads. Both are cleared by [loadRenditionOf]: a new
     * item supersedes the pin, and the pinned group belongs to the old master.
     */
    private var inManifestBand: String? = null
    private var inManifestPinnedGroup: TrackGroup? = null

    /**
     * PL-16 (7 Dec 2026): which title [lastKnownPositionMs] belongs to
     * (target + title, the same scope key the VM uses). A load of the
     * same title keeps the preserved position; a new title resets it —
     * otherwise a failover hop on a fresh title would seek to the old
     * title's position.
     */
    private var lastKnownPositionTarget: String? = null
    private var titleHint: String = Brand.name

    /**
     * APP-13: when the current playback attempt started, for the failed-play
     * timing on the error event. 0 means "no attempt started yet" (an error
     * before any load leaves the duration off the event, not wrong).
     */
    @Volatile
    private var lastAttemptStartedMs: Long = 0L

    /**
     * Session 159 (S5): whether the load now in the player is the loopback
     * kept copy rather than the rendition's own redirector address. Set by
     * [loadRenditionOf] from its [isLocalCopy] argument — [handleLoad] is the
     * only caller that ever passes true — and read by the two failover
     * entries ([onPlayerError], the start watchdog) so the failover machine
     * knows the failed attempt was the kept copy, not the live link. Every
     * load rewrites it, so a hop or a retry can never inherit a stale true.
     */
    private var lastLoadedWasLocalCopy = false

    /**
     * Tracks lane (24 Dec 2026): native subtitle URLs staged on the
     * current load, and whether that leg was already dropped once.
     * A player error naming one of these URLs is a subtitle-leg
     * failure, not a copy failure — reload the same copy without
     * the leg (see LegFailurePolicy) instead of hopping away from
     * a proven video. Reset by every fresh (non-drop) load.
     */
    private var lastNativeSubtitleUrls: Set<String> = emptySet()
    private var nativeSubtitleLegDropped = false

    /** Thermal listener (API 29+), removed in onDestroy; null on older phones. */
    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null

    override fun onCreate() {
        super.onCreate()
        // MX idea #3: the player starts in the mode the store holds — the
        // viewer's persisted choice when the ViewModel already loaded it, or
        // hardware when the service starts cold. The ViewModel's load lands a
        // moment later and the collection below rebuilds before the first
        // play, which is cheap: the player holds no media yet.
        currentDecoderMode = store.decoderMode.value
        val exo = buildPlayer(currentDecoderMode)
        localPlayer = exo
        exo.addAnalyticsListener(autoQualityListener)
        // Cast removed 28 Dec 2026: the local player IS the session
        // player; listener and MediaSession attach to it directly.
        exo.addListener(playerListener)
        exo.setVideoFrameMetadataListener { _, _, _, _ -> lastVideoFrameAtMs = SystemClock.elapsedRealtime() }
        player = exo

        // 3669 PiP movie Prev/Next: no PiP actions are set anywhere, so
        // the system PiP/notification Prev/Next came from the media
        // session's default player commands — on a single-item timeline
        // they only restart/end the file, and episode navigation is
        // the ViewModel's, never the session's. Refuse those four
        // commands to every controller (docs' media-notification
        // recipe, applied uniformly so PiP, notification and lock
        // screen agree); play/pause/seek stay.
        mediaSession = MediaSession.Builder(this, exo)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    // Minimal commands for every controller: an
                    // external app must not set/replace media,
                    // change speed/shuffle/repeat, or skip items.
                    // Play/pause/stop/seek-in-current + getters
                    // only (notification/PiP/lock-screen needs).
                    val playerCommands =
                        androidx.media3.common.Player.Commands.Builder()
                            .add(Player.COMMAND_PLAY_PAUSE)
                            .add(Player.COMMAND_PREPARE)
                            .add(Player.COMMAND_STOP)
                            .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                            .add(Player.COMMAND_GET_TIMELINE)
                            .add(Player.COMMAND_GET_METADATA)
                            .add(Player.COMMAND_GET_TRACKS)
                            .add(Player.COMMAND_GET_AUDIO_ATTRIBUTES)
                            .add(Player.COMMAND_GET_VOLUME)
                            .add(Player.COMMAND_GET_DEVICE_VOLUME)
                            .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailablePlayerCommands(playerCommands)
                        .build()
                }
            })
            .build()

        scope.launch {
            store.decoderMode.collect { mode -> rebuildPlayer(mode) }
        }
        // MX idea #8: the mix, applied live. The processor reads these
        // volatiles on its next queued buffer — a slider move, a preset
        // tap or a persisted level landing needs no rebuild.
        scope.launch {
            store.audioEnhancement.collect { settings ->
                enhancementProcessor.setSettings(settings)
            }
        }
        // REA #3: the audio sync offset, applied live the same way. The
        // delay processor sits behind the enhancement processor in the
        // sink chain, so it always sees the enhanced PCM.
        scope.launch {
            store.audioDelayMs.collect { delayMs ->
                delayProcessor.setDelayMs(delayMs)
            }
        }
        scope.launch {
            store.loadRequest.collect { request ->
                if (request != null && request.nonce != lastHandledNonce) {
                    lastHandledNonce = request.nonce
                    handleLoad(request)
                }
            }
        }
        scope.launch {
            store.seekReloadRequest.collect { request ->
                if (request != null && request.nonce != lastSeekReloadNonce) {
                    lastSeekReloadNonce = request.nonce
                    // Batch6 FF: same print, same quality, at the seek
                    // target — pendingResume > 0 routes it through the
                    // Range-guaranteed seek proxy in loadRenditionOf.
                    val bundle = store.bundle.value ?: return@collect
                    // Identity: a seek made on the previous title
                    // must never reload this bundle at its target.
                    if (request.bundleIdentity != null &&
                        request.bundleIdentity != bundleIdentity(bundle)
                    ) return@collect
                    val index = store.activeRenditionIndex.value
                    if (request.streamId != null &&
                        bundle.renditions.getOrNull(index)?.playback?.streamId != request.streamId
                    ) return@collect
                    if (index !in bundle.renditions.indices) return@collect
                    pendingResumeMs = request.targetMs.takeIf { it > 0 }
                    resumeGuardMs = request.targetMs.coerceAtLeast(0L)
                    lastKnownPositionMs = request.targetMs.coerceAtLeast(0L)
                    pendingPlayWhenReady = request.playWhenReady
                    store.clearGaveUp()
                    loadRendition(bundle, index, isSeekReload = true)
                }
            }
        }
        scope.launch {
            // Baseline at the close already in the store: a
            // service restarted by the next Play must not replay
            // the previous title's close and kill itself before
            // the load lands.
            var lastCloseNonce = store.closeRequest.value?.nonce ?: 0L
            store.closeRequest.collect { request ->
                if (request != null && request.nonce != lastCloseNonce) {
                    lastCloseNonce = request.nonce
                    // Identity: a close posted for the previous
                    // title must never stop the title that
                    // replaced it.
                    val current = bundleIdentity(store.bundle.value)
                    if (request.bundleIdentity == null ||
                        request.bundleIdentity == current
                    ) {
                        closePlayback()
                    }
                }
            }
        }
        startAutoQualityTicker()
        startFrameFreezeTicker()
        startPlayheadPump()
        startThermalListener()
    }

    /**
     * One player build, in the given decoder mode — the initial build and
     * every live rebuild ([rebuildPlayer]) come through here, so the two
     * players can never drift apart in factories, timeouts, or policies.
     * The factories are cheap to recreate per build: the HTTP and data
     * factories hold config only, and the playback cache behind them is
     * the shared singleton ([MediaDownloadCache.playbackFactory]).
     */
    private fun buildPlayer(mode: DecoderMode): ExoPlayer {
        // Cross-protocol redirects ON: resolver 302s are the normal path on this backend.
        // Cleartext: debug builds allow http (app/src/debug/AndroidManifest.xml); the release
        // HTTP-only gap is documented in PLAYER_SPEC.md §3.4 + HANDOFF_appplayer.md.
        // Explicit timeouts on the fallback 302 path (2026-11-12 rework, raised
        // Session 153, raised again in screenshot pass 3, 30 Nov 2026): the client-ladder fallback plays through the same slow
        // resolve, so the HTTP layer itself must bound the wait — 15 s to
        // connect, 60 s between bytes — instead of leaving it to Media3's
        // defaults and the 60 s start card. The redirector's live resolve is
        // 47 s cold measured (One Piece S1E1, 47.16 s), so a 25 s read timeout fired while the 302 was
        // still being minted. The 50 s stall watchdog fires first on a
        // silent stall; these timeouts are the backstop that turns a hung
        // socket into a player error the failover machine can act on.
        // Lane B (24 Dec 2026): OkHttp transport, the same stack mint /
        // probe / download prove copies on — see MediaHttpDataSource.
        // Cross-protocol redirects and the 15 s / 60 s budgets ride the
        // shared client there.
        val httpFactory = MediaHttpDataSource.factory(Brand.userAgent)
        // G1 (9 Dec 2026): the per-URL headers the server served for the
        // rendition now playing ride every request this factory makes —
        // manifest, segments, and the follow-up request after our
        // redirector's 302 (a 302 cannot inject headers itself, so the
        // client must carry them). The resolver reads the live active
        // rendition at request time, so a quality switch or a silent
        // failover hop changes the headers with the rendition — no
        // factory rebuild, no stale copy. A rendition the server sent no
        // headers for resolves to empty, exactly as before.
        val headerAwareHttpFactory = HeaderAwareHttpDataSourceFactory(
            delegate = httpFactory,
            resolver = { uri ->
                // Header lane (24 Dec 2026): registry copy first (a
                // next-episode/Live leg registered under its own URL
                // must never wear the stale active copy's Referer),
                // then the active rendition gated by shape — HLS/DASH
                // legs on any host, progressive range reopens on its
                // own host, subtitle legs anywhere. Headers ride
                // EVERY segment/file/range request, never only first.
                val active = store.activeRendition()?.playback
                com.raddstream.app.http.MediaHeaderResolver.resolve(
                    uri = uri.toString(),
                    activePlayUrl = active?.playUrl,
                    activeProtocol = active?.protocol,
                    activeHeaders = active?.httpHeaders.orEmpty(),
                    registry = UrlHeaderRegistry.shared,
                )
            },
        )
        // Local playback: a finished download is a `content://` (MediaStore) or
        // `file://` URI, not an HTTP address. Handing DefaultHttpDataSource a
        // content URI makes ExoPlayer fail before the first frame, so all reads
        // go through DefaultDataSource — it opens local schemes directly (no
        // network, no connectivity check) and delegates http(s) to the factory
        // above. This is what makes a saved file play in airplane mode.
        // Data Saver mode (Dec 2026): count the bytes the network actually
        // delivers while a title plays. The listener only counts network
        // transfers — a segment served from the playback cache cost no
        // internet — and the tracker is the app-wide singleton, so a rebuild
        // (a new listener per build) never double-counts. If the tracker
        // cannot be reached, playback proceeds exactly as before, uncounted.
        val dataUsageListener = runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                DataUsageEntryPoint::class.java,
            ).dataUsageTracker().let { DataUsageTransferListener(it) }
        }.getOrNull()
        // R3/R5: the http(s) leg runs through the shared Media3 cache
        // (read-only — playback never writes to the download store), so a
        // completed HLS keep plays offline from the same bytes its download
        // wrote, with no second fetch of the same segments.
        // C-6 (8 Dec 2026): UNDER that read-only layer sits the
        // persistent playback cache ([PlaybackCache]) — a separate,
        // LRU-bounded SimpleCache the player DOES write, so a re-watch, a
        // seek back or a rung hop reuses bytes instead of re-streaming
        // from byte 0. The nesting order matters: a kept segment is
        // served by the download cache first and never duplicated into
        // the playback cache, and playback still never writes to the
        // download store (its factory still has no write sink).
        val dataFactory = DefaultDataSource.Factory(
            this,
            MediaDownloadCache.playbackFactory(
                this,
                PlaybackCache.cachingFactory(this, headerAwareHttpFactory),
            ),
        )
        // One listener slot, two jobs: count transferred bytes for
        // the start timers' progress signal, and keep the Data
        // Saver network counting exactly as before.
        val transferListener = object : TransferListener {
            override fun onTransferInitializing(
                source: DataSource, dataSpec: DataSpec, isNetwork: Boolean,
            ) {
                dataUsageListener?.onTransferInitializing(source, dataSpec, isNetwork)
            }

            override fun onTransferStart(
                source: DataSource, dataSpec: DataSpec, isNetwork: Boolean,
            ) {
                dataUsageListener?.onTransferStart(source, dataSpec, isNetwork)
            }

            override fun onBytesTransferred(
                source: DataSource, dataSpec: DataSpec,
                isNetwork: Boolean, bytesTransferred: Int,
            ) {
                if (bytesTransferred > 0) {
                    val totalBytes = mediaBytesTransferred.addAndGet(bytesTransferred.toLong())
                    store.loaderBytesTransferred.addAndGet(bytesTransferred.toLong())
                    // Bytes truth in Timeline, throttled 5s: proves the
                    // link really mints/loads, cache vs network named.
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    val lastMs = lastBytesDebugMs.get()
                    if (nowMs - lastMs >= 5_000L &&
                        lastBytesDebugMs.compareAndSet(lastMs, nowMs)
                    ) {
                        val ext = dataSpec.uri.pathSegments.lastOrNull()
                            ?.substringAfterLast('.', "")?.take(8) ?: "none"
                        val prevTotal = lastBytesDebugTotal.getAndSet(totalBytes)
                        val windowMs = (nowMs - lastMs).coerceAtLeast(1L)
                        val speedBps = if (prevTotal in 1..totalBytes) {
                            (totalBytes - prevTotal) * 1000L / windowMs
                        } else {
                            0L
                        }
                        DiagnosticsBus.recordAction(
                            com.raddstream.app.diagnostics.DiagnosticsType.PLAYBACK,
                            "player bytes",
                            "bytesTotal=$totalBytes speedBps=$speedBps network=$isNetwork ext=$ext " +
                                "positionMs=${runCatching { player?.currentPosition }.getOrNull() ?: -1} " +
                                "bufferedMs=${runCatching { player?.bufferedPosition }.getOrNull() ?: -1} " +
                                "durationMs=${runCatching { player?.duration }.getOrNull() ?: -1}",
                            host = store.bundle.value?.recipePlan?.hostName()
                                ?: store.activeRendition()?.playback?.host,
                        )
                    }
                }
                dataUsageListener?.onBytesTransferred(
                    source, dataSpec, isNetwork, bytesTransferred,
                )
            }

            override fun onTransferEnd(
                source: DataSource, dataSpec: DataSpec, isNetwork: Boolean,
            ) {
                dataUsageListener?.onTransferEnd(source, dataSpec, isNetwork)
            }
        }
        dataFactory.setTransferListener(transferListener)
        // Local reads count too: the start watchdog's byte-progress
        // extension read only the network factory, so a downloaded
        // file preparing (moov/cues/duration scan) looked byte-dead
        // and the rung stall abandoned it at ten seconds.
        val localDataFactory = DefaultDataSource.Factory(this)
            .setTransferListener(transferListener)

        // TextRenderer is the one renderer we replace: it is final and knows no
        // subtitle offset, so its decoder gets a wrapper that holds each cue block back by
        // the live sync value (see OffsetSubtitleDecoderFactory). Every other renderer stays
        // exactly as the factory builds it. The factory itself lives in
        // RaddRenderersFactory, a NAMED subclass of NextLib's NextRenderersFactory:
        // the anonymous `object :` form does not compile under kotlinc 2.2.21 —
        // it resolves the supertype's `this` argument to the factory's Companion
        // (CI 45090384520) — while the class-header supertype call does.
        // Codec pack: load pack .so before NextLib factory probes
        // FfmpegLibrary (no-op when bundled or no pack installed).
        runCatching {
            com.raddstream.app.work.CodecPackWorker
                .ensureLoaded(applicationContext)
        }
        // Native safety: fresh processors per build. Old player
        // teardown is async on its playback thread; sharing one
        // processor instance across old/new sinks races queueInput.
        enhancementProcessor = EnhancementAudioProcessor().also {
            it.setSettings(store.audioEnhancement.value)
        }
        delayProcessor = DelayAudioProcessor().also {
            it.setDelayMs(store.audioDelayMs.value)
        }
        val renderersFactory = RaddRenderersFactory(
            context = this,
            subtitleOffsetMs = { store.subtitleOffsetMs },
            enhancementProcessor = enhancementProcessor,
            delayProcessor = delayProcessor,
        )
        // MX idea #1 (2026-11-18): the FFmpeg software audio decoder. Native safety
        // (29 Dec 2026): platform MediaCodec first by default; FFmpeg-first
        // only for the bounded decode rescue (NativePlaybackSafety). The
        // NextLib FFmpeg build claims MORE than the exotic formats — AAC,
        // MP3, FLAC, Opus included (Robo v11, Discover Pakistan, 2026-11-20:
        // it decoded the AAC stream) — so most audio goes through FFmpeg
        // and comes out as float PCM. That is safe ONLY because the sink
        // chain stays 16-bit end to end: ToInt16PcmAudioProcessor converts
        // the float before EnhancementAudioProcessor, which preserves its
        // input encoding (see that class — it used to force float output,
        // which made the 16-bit-only SilenceSkippingAudioProcessor throw
        // and broke every audio-bearing title). Without the AAR the factory
        // loads nothing extra (the extension is reflection-loaded and
        // silently skipped when absent), so a build without FFmpeg plays
        // exactly as today.
        renderersFactory.setExtensionRendererMode(
            NativePlaybackSafety.extensionRendererMode(preferFfmpegAudio),
        )
        // MX idea #3: the decoder mode is a factory choice. Hardware is
        // Media3's own default selector; software only offers the platform
        // software decoders (see SoftwareMediaCodecSelector). The FFmpeg
        // audio extension stays platform-first in both modes (see the comment
        // above): this selector moves the VIDEO decoder path only.
        renderersFactory.setMediaCodecSelector(mediaCodecSelectorFor(mode))
        renderersFactory.setEnableDecoderFallback(mode == DecoderMode.HARDWARE_PLUS)

        val exo = ExoPlayer.Builder(this)
            .setRenderersFactory(renderersFactory)
            // Session 156: the extractors factory carries FLAG_DISABLE_SEEK_FOR_CUES
            // (see PlayerExtractors.kt) — without it a tail-cued MKV makes the
            // extractor seek ~973 MB in while preparing, which a Range-ignoring
            // host answers by making the player download the whole file first.
            // Device-proof (7 Dec 2026, Revyl build 2811): the flag is
            // scheme-aware now — a downloaded tail-cued MKV played from this
            // device was unseekable under it, so local URIs get a plain
            // factory and keep their cues; network addresses keep the flag.
            // Session 158 (S5): the factory also carries a load-error policy
            // that never retries a final answer from our own redirector (see
            // RedirectorLoadErrorPolicy) — Media3's default retries the media
            // item, which IS the redirector URL, on 404/429, and the S5 log
            // shows those retries pressing ~1/sec until the server's
            // per-minute bucket 429'd the session. A dead handle is the
            // failover machine's job, not a loader retry's.
            .setMediaSourceFactory(
                // 3941 flaw 1: a downloaded separate-audio copy merges
                // its audio sidecar file into the local video source
                // on every load; stream loads pass through untouched.
                OfflineSidecarMediaSourceFactory(
                    DefaultMediaSourceFactory(dataFactory, buildSchemeAwarePlayerExtractorsFactory())
                        .setLoadErrorHandlingPolicy(
                            RedirectorLoadErrorPolicy { firstFrameSeen },
                        ),
                    sidecarsForUri = { uri -> offlineSidecarsFor(uri) },
                    localDelegate = DefaultMediaSourceFactory(
                        localDataFactory, buildSchemeAwarePlayerExtractorsFactory(),
                    ),
                ).also { offlineSidecarFactory = it },
            )
            .setLoadControl(loadControl())
            // 3819 seek stall: in-manifest ABR was uncapped/default.
            // Auto labelled 720p could climb to 1080, then a far seek
            // cold-fetches 1080 segments from a slow host.
            // Perf team5 (2 Jan 2027): 0.55 bandwidth fraction + 20s
            // increase gate was over-conservative -- unlocked Auto
            // needed ~2x the 720 variant bitrate measured before it
            // would hold 720, so it sat at 360 on links that carry
            // 720 (Chor2 buffering/quality-drop report). 0.75 is
            // Media3's own default fraction and the 45-60s buffer
            // cushion absorbs the variance; decrease gate stays 25s
            // so a real drop still steps down before a stall.
            // Manual/locked picks pin exact variants and never ride
            // this ABR at all.
            .setTrackSelector(
                DefaultTrackSelector(
                    this,
                    AdaptiveTrackSelection.Factory(
                        10_000,
                        25_000,
                        25_000,
                        0.75f,
                    ),
                ),
            )
            .setBandwidthMeter(
                DefaultBandwidthMeter.Builder(this)
                    .setInitialBitrateEstimate(1_200_000L)
                    .setResetOnNetworkTypeChange(true)
                    .build(),
            )
            .setSeekBackIncrementMs(MX_SKIP_MS)
            .setSeekForwardIncrementMs(MX_SKIP_MS)
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus= */ true)
            // Headphone/BT unplug must pause, not blast the speaker
            // (Media3 default is false; no noisy handling existed).
            .setHandleAudioBecomingNoisy(true)
            .build()
        // Giants instant lane: Media3 playlist-next preload, five
        // seconds of the next item, started only when nothing is
        // loading for the current item — it never steals current
        // playback bandwidth, and with today's single item it is a
        // no-op until a playlist (next episode) exists.
        exo.setPreloadConfiguration(
            ExoPlayer.PreloadConfiguration(
                GiantsPreloadPolicy.PRELOAD_NEXT_DURATION_US,
            ),
        )
        // Screen-off playback (MX "keep playing with screen off") — no sensor needed.
        exo.setWakeMode(C.WAKE_MODE_NETWORK)
        // Seeking snaps to the nearest sync frame instead of decoding forward from the previous
        // one, which is what makes dragging the scrub bar feel immediate. Costs frame-exact
        // landing; nobody scrubs for that. A `val` reassignment would not compile here — ExoPlayer
        // exposes this as a setter whose getter returns a different type.
        exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        return exo
    }

    /**
     * MX idea #3: swap the player for one built in [mode], keeping the
     * position and the play/pause state — this is what a tap on the top-bar
     * chip does mid-playback, and what the decode failover does when the
     * other decoder gets its one shot. Media3 has no API to swap a
     * RenderersFactory on a live player, so the player is rebuilt; the
     * MediaSession is re-pointed at the new player ([MediaSession.setPlayer]
     * — the new player must use the same application looper, and both builds
     * happen here on the main thread), so the MediaController the screen
     * holds keeps working through the session. Its identity does not
     * change, so each PlayerView rebinds that same controller when
     * [PlayerSessionStore.playerRebuildEpoch] bumps — without that the
     * surface stays on the released player and paints a frozen frame
     * while the clock advances.
     *
     * The new player is built (unprepared, no codec yet) before the old
     * is released, so a build failure never strands the session on a
     * released player and only one decoder set is ever prepared. The reload is the active rendition from
     * the bundle, with isLocalCopy carried from its playUrl so a kept
     * local copy reloads as local, not as a network stream.
     * Nothing is reloaded before the first load: a rebuild with no bundle
     * just swaps the idle player.
     */
    private fun rebuildPlayer(
        mode: DecoderMode,
        resumeOverrideMs: Long? = null,
        force: Boolean = false,
        reloadActive: Boolean = true,
    ) {
        if (mode == currentDecoderMode && !force) return
        val old = player ?: return
        // An ended player reports the duration as its position; reloading
        // there would end again at once, so a toggle at the end restarts.
        // 3487: a rebuild before the resume seek landed read the raw
        // playhead (0:05) and reloaded there, discarding the 1:00
        // resume. The guard floors every rebuild until it is reached.
        val resumeMs = if (old.playbackState == Player.STATE_ENDED && resumeOverrideMs == null) {
            0L
        } else {
            ResumeGuard.reloadStartMs(
                resumeGuardMs,
                lastKnownPositionMs,
                resumeOverrideMs
                    ?: runCatching { old.currentPosition }.getOrDefault(0L),
            )
        }
        val wasPlaying = old.playWhenReady
        val oldLocal = localPlayer ?: (old as? ExoPlayer) ?: return
        // Rebuild order safety: build the replacement FIRST, while the
        // old player is still intact and wired. The new player is
        // unprepared (no media, no codec allocated), so two decoder
        // sets never run together; but if building throws, the old
        // player, its listener, the watchdog and the MediaSession
        // all stay exactly as they were instead of pointing at a
        // released player. Only after the swap is the old released.
        val exo = runCatching { buildPlayer(mode) }.getOrNull() ?: return
        disarmStartWatchdog()
        old.removeListener(playerListener)
        // The analytics listener is an ExoPlayer-only API.
        oldLocal.removeAnalyticsListener(autoQualityListener)
        localPlayer = exo
        currentDecoderMode = mode
        exo.addListener(playerListener)
        exo.setVideoFrameMetadataListener { _, _, _, _ -> lastVideoFrameAtMs = SystemClock.elapsedRealtime() }
        exo.addAnalyticsListener(autoQualityListener)
        player = exo
        // Rebuilt player starts from default parameters: re-install
        // track intent even when no reload follows.
        applyTrackIntent(exo)
        // The session survives the rebuild: the controller keeps its
        // identity, so surfaces would never rebind on identity alone
        // and would keep painting the released player's frozen frame.
        // Bump the epoch after re-pointing the session so every
        // PlayerView rebinds the same controller onto the new player.
        mediaSession?.setPlayer(exo)
        store.notePlayerRebuilt()
        // Old player released last, after nothing points at it.
        runCatching { oldLocal.release() }
        if (!reloadActive) return
        val bundle = store.bundle.value
        val index = store.activeRenditionIndex.value
        val rendition = bundle?.renditions?.getOrNull(index) ?: return
        lastKnownPositionMs = resumeMs
        pendingResumeMs = resumeMs.takeIf { it > 0 }
        // An ended-toggle rebuild restarts at 0: clear the guard so
        // loadRenditionOf does not resurrect the old start.
        resumeGuardMs = resumeMs
        loadRenditionOf(
            bundle,
            rendition,
            countAsAttempt = false,
            isLocalCopy = isLocalPlaybackUri(rendition.playback.playUrl),
        )
        // loadRenditionOf always starts playing; a paused viewer stays paused.
        exo.playWhenReady = wasPlaying
    }

    /** The player carrying playback: always the local session player. */
    private fun activePlayer(): Player? = player

    /**
     * Thermal-aware ABR (Session 126, research item 15): the phone's own thermal
     * state caps the director's climbs (MODERATE → 720p, SEVERE/CRITICAL → 480p)
     * and lifts again when it cools. API 29+ only — older phones simply never cap.
     * The listener only writes the director's thermal status; the cap itself is
     * pure policy in [ThermalCap], applied in `targetBand`.
     */
    private fun startThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val powerManager = getSystemService(PowerManager::class.java) ?: return
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            store.autoQuality.thermalStatus = when (status) {
                PowerManager.THERMAL_STATUS_CRITICAL -> ThermalStatus.CRITICAL
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalStatus.SEVERE
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalStatus.MODERATE
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalStatus.LIGHT
                else -> ThermalStatus.NONE
            }
        }
        thermalListener = listener
        powerManager.addThermalStatusListener(mainExecutor, listener)
    }

    private var lastHandledNonce: Long = -1L

    /**
     * The buffering policy, in one call. [PlayerBuffering] owns the four numbers and the reason
     * for each; this is the only place they are handed to Media3, in the order
     * `setBufferDurationsMs` takes them — minimum, maximum, to start, to start again after a
     * stall — because the method is positional and a swap of two of them compiles happily.
     */
    private fun loadControl(): DefaultLoadControl {
        // Adaptive prebuffer: network class + metered verdict at
        // player build (detail prewarm builds it on the detail page,
        // so this read is current for the title about to play).
        // Strong buffer Wi-Fi and mobile both (26 Dec owner); only the
        // user's Data Saver setting shrinks it.
        val dataSaver = store.dataSaverUserSetting
        // Real 3-tier policy (P0 RAM): MID must not inherit HIGH.
        val tier = ramTier()
        return DefaultLoadControl.Builder()
            .setPrioritizeTimeOverSizeThresholds(
                PlayerBuffering.prioritizeTime(dataSaver, tier),
            )
            .setTargetBufferBytes(
                PlayerBuffering.targetBufferBytes(dataSaver, tier),
            )
            .setBackBuffer(PlayerBuffering.backBufferMs(tier), false)
            .setBufferDurationsMs(
                PlayerBuffering.minBufferMs(tier),
                PlayerBuffering.maxBufferMs(tier),
                PlayerBuffering.BUFFER_FOR_PLAYBACK_MS,
                PlayerBuffering.BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    private suspend fun handleLoad(request: PlayerSessionStore.LoadRequest) {
        val bundle = store.bundle.value ?: return
        if (request.bundleIdentity != null &&
            request.bundleIdentity != bundleIdentity(bundle)
        ) return // stale request for a previous title; its successor load follows
        // Native safety: a fresh title starts platform-decoder-first.
        // The FFmpeg-first rescue never carries across titles.
        if (preferFfmpegAudio) {
            preferFfmpegAudio = false
            rebuildPlayer(currentDecoderMode, force = true, reloadActive = false)
        }
        // Software decoder is a per-title rescue, never carried
        // across titles (30 Dec 2026): a new title/episode starts
        // on hardware; the decode failover re-earns SW on this
        // title only if this title needs it. Same-title loads
        // (quality switch, retry, seek reload) keep the mode.
        // Rebuild BEFORE the store write so the decoderMode
        // collector sees mode == current and never reloads the
        // old title under the new mode.
        val decoderTargetKey =
            "${bundle.target.kind}:${bundle.target.id}:${bundle.target.season}:${bundle.target.episode}:${request.title}"
        if (currentDecoderMode == DecoderMode.SOFTWARE &&
            decoderTargetKey != lastKnownPositionTarget
        ) {
            rebuildPlayer(DecoderMode.HARDWARE, reloadActive = false)
            store.setDecoderMode(DecoderMode.HARDWARE)
        }
        val exo = player ?: return
        exo.pause()
        // Batch B: session age alone never blocks a playable
        // online copy. A stale bundle still tries its renditions;
        // an actually expired rendition re-mints or fails over
        // below, and only a real failure hands off as expired.
        titleHint = request.title
        pendingPlayWhenReady = request.playWhenReady
        store.clearGaveUp()
        store.resetFailoverLog()
        // P0-3: a fresh press / quality switch / viewer Retry walks the
        // fallback hosts from the top again; only a fallback continuation
        // (retryActive re-mint landing) keeps the tried set, else the
        // same-title Retry found every recipe already tried forever.
        if (shouldResetFallbackWalk(request.retryActive, request.freshAttempt)) {
            refusedBandsByHandle.clear()
            triedRecipeIdsByHandle.clear()
            sameRecipeRemintUsed.clear()
        }
        // A new title is a new stall session: the consecutive-watchdog
        // count must not carry over from the title before it.
        midPlayWatchdog.resetSession()
        slowCopyTracker.reset()
        localStallReloadUsedFor = null
        val machine = FailoverStateMachine(bundle.renditions, bundle.failurePolicy)
        failover = machine
        // 3745 bounded Retry: same active copy (locked), not rank-1 restart
        // that re-failed the same way and read as Retry stuck.
        val activeIndex = store.activeRenditionIndex.value
        val start = if (request.retryActive && activeIndex in bundle.renditions.indices) {
            activeIndex
        } else {
            machine.selectInitial()
        }
        store.appendFailover(machine.log) // why any lower-ranked candidate was skipped
        if (start == null) {
            // Nothing our player can present. Say so plainly, and offer the keep-only link when
            // one exists. A page link is never in this bundle — `DetailViewModel` opens the
            // provider-page screen for it before playback is launched — so these two exits are
            // the whole answer here, and there is no in-player escape hatch to fall back to.
            val keepOnly = machine.keepOnlyFallback()
            disarmStartWatchdog()
            store.markGaveUp(
                if (keepOnly != null) {
                    "$NOT_PLAYABLE_HERE — this rank can only be kept on the device"
                } else {
                    "No directly playable link in this bundle"
                },
                if (keepOnly != null) HandoffWhy.DOWNLOAD_ONLY else HandoffWhy.NO_CANDIDATE_LEFT,
            )
            return
        }
        // 3487: override 0 is an explicit Start over / Play-from-0 —
        // the one request shape that clears the guard for the same
        // title. A request with no position at all (a retry or quality
        // switch that read the lost playhead) inherits the guard.
        val explicitStartOver = request.startOverrideMs == 0L
        pendingResumeMs = request.startOverrideMs?.takeIf { it > 0 }
            ?: request.resumePositionMs.takeIf { it > 0 }
        // PL-16 (7 Dec 2026): a load without a pending resume used to zero
        // the preserved position — a quality switch mid-scene, whose
        // failover then hopped from 0:00. Keep the previous value for the
        // same title; a genuinely new title still resets to 0.
        val positionTargetKey =
            "${bundle.target.kind}:${bundle.target.id}:${bundle.target.season}:${bundle.target.episode}:${request.title}"
        if (positionTargetKey != lastKnownPositionTarget) {
            // 3856: new title/episode — refused-band walk starts fresh.
            refusedBandsByHandle.clear()
            triedRecipeIdsByHandle.clear()
            sameRecipeRemintUsed.clear()
            lastKnownPositionMs = pendingResumeMs ?: 0L
            resumeGuardMs = pendingResumeMs ?: 0L
            lastKnownPositionTarget = positionTargetKey
        } else if (explicitStartOver) {
            lastKnownPositionMs = 0L
            resumeGuardMs = 0L
        } else {
            pendingResumeMs?.let {
                lastKnownPositionMs = it
                resumeGuardMs = it
            } ?: run {
                // No position named: preserve the guard as the start.
                pendingResumeMs = resumeGuardMs.takeIf { it > 0L }
            }
        }
        store.setActiveIndex(start)
        armAutoQuality(bundle, start, request.retryActive)
        // A kept copy is always the better source, offline or not: no CDN, no redirect, and the
        // bytes are already on this device. Ask before touching the network, and never let a
        // local read failure block the remote one — the failover machine still holds the bundle's
        // own rung and will advance to it if the local copy turns out to be unusable.
        val rendition = bundle.renditions.getOrNull(start)
        // 3872 ROOT CAUSE (manual cineverse ignored / auto fallback never
        // landed): a minted-host swap reloads via retryActive, but this
        // load then swapped it away — autoStartBundle rewrote the
        // rendition onto Auto's catalog rung (vidout) and a kept copy
        // could replace it too. retryActive means THIS copy, exact host.
        val localUrl = if (request.retryActive) null else localCopyUrlFor(rendition)
        if (rendition != null && localUrl != null) {
            store.appendFailover(
                listOf(
                    FailoverRecord(
                        rendition.rank, rendition.releaseId, rendition.displayLabel(),
                        "saved on this device", "playing the kept copy",
                    ),
                ),
            )
            loadRenditionOf(
                bundle,
                rendition.copy(
                    // Kept-copy retarget: install the local
                    // shape, clear remote-copy facts (headers,
                    // DRM, container, expiry, host). Backups
                    // stay: they are this rung's runner-ups if
                    // the kept bytes fail.
                    playback = rendition.playback.copy(
                        playUrl = localUrl,
                        protocol = localPlaybackProtocolMime(localUrl).first,
                        container = null,
                        mimeType = localPlaybackProtocolMime(localUrl).second,
                        httpHeaders = emptyMap(),
                        expiresAt = null,
                        ephemeral = false,
                        drm = null,
                        host = null,
                    ),
                    tracks = TracksInfo(),
                ),
                // Session 159 (S5): this load is the kept copy, not the
                // rendition's own address — a pre-frame failure of it must
                // fall back to the live link (see the failover machine),
                // not hand off as if the live link had been tried.
                isLocalCopy = true,
            )
        } else {
            // Auto default (8 Dec 2026), part 3 of 3: the director already armed on the
            // device/network/RAM-aware default, but the bundle still points at the rung the
            // server called best — open the default one instead, so playback starts at
            // the rung Auto chose and the step-up climbs from evidence. A local copy
            // above keeps precedence.
            val autoStart = if (request.retryActive) null else autoStartBundle(bundle, start)
            loadRendition(autoStart ?: bundle, start)
        }
    }

    /**
     * Auto default, part 3 of 3 (8 Dec 2026): rewrite the initial rendition onto the
     * rung the director armed on, mirroring [switchRungTo] exactly — same
     * handle swap on our own redirector, same failover-plan rebuild with the same
     * `selectInitial == index` guard, same store writes — but at load time, before
     * the first byte is requested. Null when there is nothing to swap: Auto off,
     * no ladder, already on the armed rung, or no address of ours on it.
     *
     * Parts 1 and 2 are the policy: `AutoQualityDirector.configure` arms Auto on
     * the requested start band (the device/network/RAM-aware default), and
     * `AdaptiveQualitySwitcher.pickBand` holds that rung until samples prove
     * otherwise. This part is needed because `evaluateAutoQuality` re-syncs the
     * director to the rung actually playing (`markPlaying`) first — a
     * director-only change would be overwritten by the top rung the bundle
     * still points at. (Session 126 start-low was the same shape, arming on the
     * cheapest rung; the auto default supersedes the arming, the swap is unchanged.)
     *
     * G5 (9 Dec 2026): the gate is Auto owning the start ([isAuto]), not the
     * ladder being movable ([isEnabled]). A single-rung ladder can never
     * move, but its one rung is still Auto's choice — a gated 720p ladder
     * must swap the bundle off its server-best 1080p rendition onto it.
     * A manual choice still never swaps: Auto off means the viewer picked
     * the rung, and the bundle already points at it.
     */
    private fun autoStartBundle(bundle: PlaybackBundle, index: Int): PlaybackBundle? {
        val director = store.autoQuality
        if (!director.isAuto()) return null
        val active = bundle.renditions.getOrNull(index) ?: return null
        val lowest = director.currentBand ?: return null
        val fromBand = bandOfRendition(active)
        if (lowest == fromBand) return null
        val rung = director.rungFor(lowest) ?: return null
        if (rung.streamId == active.playback.streamId) return null
        val newUrl = streamUrlForHandle(active.playback.playUrl, rung.streamId, qualityBand = lowest, replaceQuality = true) ?: return null
        // Retarget install-or-clear: the armed rung's facts
        // replace the server-best copy's, never inherit them.
        val swapped = active.retargetedToRung(rung, newUrl)
        val updated = bundle.copy(renditions = bundle.renditions.toMutableList().also { it[index] = swapped })
        val machine = FailoverStateMachine(updated.renditions, updated.failurePolicy)
        if (machine.selectInitial() != index) return null
        failover = machine
        store.replaceRendition(index, swapped)
        store.setAutoBand(lowest)
        store.appendFailover(
            listOf(
                FailoverRecord(
                    swapped.rank, swapped.releaseId, swapped.displayLabel(),
                    "auto default (no measurement yet)",
                    "auto opened on $lowest",
                ),
            ),
        )
        // G5 (9 Dec 2026): one line naming the swap — the next Revyl-style
        // report reads this to confirm the auto default actually fired.
        Log.d(
            "PlaybackService",
            "auto-start: opened on $lowest instead of $fromBand (auto default)",
        )
        return updated
    }

    /**
     * The loopback address of a complete kept copy of this rendition, or null when there is none.
     *
     * The cache identifies a file by the opaque handle embedded in OUR OWN redirector address, so
     * only such an address can name one. A `content://`/`file://` download and a deep link have no
     * such handle and are played exactly as handed over. An engine failure is silence, not an
     * error: the caller then streams from the server as it always did.
     */
    private suspend fun localCopyUrlFor(rendition: PlaybackRendition?): String? {
        val playback = rendition?.playback ?: return null
        val url = playback.playUrl?.takeIf { it.isNotBlank() } ?: return null
        val handle = playback.streamId?.takeIf { it.isNotBlank() } ?: return null
        val engine = CacheEngineHolder.engine ?: return null
        return try {
            engine.playableUri(CacheSessionKey(renditionKey = handle, url = url))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    /** Install the store track intent atomically on [exo]. */
    private fun applyTrackIntent(exo: Player) {
        val intent = store.trackIntent.value
        runCatching {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setPreferredAudioLanguages(*intent.audioTags.toTypedArray())
                .setPreferredTextLanguage(intent.textTag)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, intent.textDisabled)
                .setMaxAudioChannelCount(if (intent.stereoOnly) 2 else Int.MAX_VALUE)
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, intent.audioOnly)
                .build()
        }
    }

    private fun loadRendition(bundle: PlaybackBundle, index: Int, isSeekReload: Boolean = false) =
        loadRenditionOf(bundle, bundle.renditions.getOrNull(index), isSeekReload = isSeekReload)

    /**
     * Start one rendition exactly as given. Taking the rendition rather than an index is what
     * lets a silent hop play a *different handle of the same rung*: the copy the caller hands
     * here is the active rendition with our own redirector's `id=` swapped, so nothing about
     * the quality, the print or the origin changes.
     */
    private fun loadRenditionOf(
        bundle: PlaybackBundle,
        rendition: PlaybackRendition?,
        countAsAttempt: Boolean = true,
        isLocalCopy: Boolean = false,
        isSeekReload: Boolean = false,
        dropNativeSubtitles: Boolean = false,
    ) {
        // A fresh load supersedes any hop still waiting out its backoff —
        // the hop's copy is no longer the next load. (A hop's own load is
        // safe: scheduleHop cleared the job before calling here.)
        runCatching { cancelPendingHop() }
        pendingSeedRendition = null
        disarmStartWatchdog()
        // A new load starts buffering again: until its first frame lands,
        // that buffering is the start, not a stall.
        if (!isSeekReload) firstFrameSeen = false
        frameFreezeHopSpent = false
        if (frameFreezePreserveStageOnNextLoad) {
            frameFreezePreserveStageOnNextLoad = false
            frameFreezeWatchdog.noteSeek()
        } else if (!isSeekReload) {
            frameFreezeWatchdog.reset()
        }
        // The mid-play stall clock restarts with the load; the consecutive
        // count survives, so a hop onto a copy that stalls at once stays
        // one chain toward the three-failover cap.
        midPlayWatchdog.resetProgress()
        slowCopyTracker.reset()
        val exo = player ?: return
        rendition ?: return
        // A2: a new item supersedes any in-manifest pin — the pinned group belongs
        // to the old master, and the band it named is no longer playing. Only the
        // recorded group is cleared, so an audio/subtitle pick — or a manual pin
        // (lane A1) — survives the load.
        inManifestPinnedGroup?.let { group ->
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .clearOverride(group)
                .build()
        }
        inManifestPinnedGroup = null
        inManifestBand = null
        if (rendition.playback.isExpired(System.currentTimeMillis())) {
            // Never play a rotted URL silently — §5: re-request instead.
            // 9 Dec 2026 (re-mint, G2): the machine re-presses the SAME
            // handle first (the redirector mints fresh per request); once
            // the re-mints are spent it advances to the next rank, handing
            // off as EXPIRED_LINK (NAV-4) only when no candidate remains.
            failover?.let { machine ->
                val decision = machine.onFailure("link expired before load", isExpiry = true)
                applyDecision(bundle, decision, preservePositionMs = lastKnownPositionMs)
            }
            return
        }
        // Tracking A: one load that actually proceeds is one playback
        // attempt. A failover hop counts — it is a new try at a different
        // copy — and an auto-quality swap of the same title does not (its
        // caller passes false). An expired link counts nothing, because the
        // early return above already left before any play was attempted.
        if (countAsAttempt) Telemetry.recordPlaybackAttempt()
        // APP-13: the attempt joins the diagnostics timeline with the
        // rendition that was actually chosen (quality + rank + release) —
        // this is the client-visible resolver decision. A failover hop
        // counts as a new attempt, so the hop sequence is visible too.
        if (countAsAttempt) {
            lastAttemptStartedMs = System.currentTimeMillis()
            DiagnosticsBus.recordPlayback(
                severity = DiagnosticsSeverity.INFO,
                summary = "Playback started: ${rendition.displayLabel()}",
                title = titleHint,
                quality = rendition.displayLabel(),
                detail = "rank ${rendition.rank} · release ${rendition.releaseId}" +
                    if (isLocalCopy) " · local copy" else "",
                host = bundle.recipePlan?.hostName() ?: rendition.playback.host,
            )
        }
        // Gap A3: the bundle's subtitle tracks ride the rendition, so a
        // failover hop rebuilds with the same tracks — they are not
        // ViewModel state, which a hop would lose.
        // Seek-proxy (13 Dec 2026): a resume load, or a copy measured
        // unseekable, plays through our Range-guaranteed proxy so the
        // start position and later scrubs land. Fresh play of a
        // seekable/unknown copy stays direct (fast start, no proxy
        // bandwidth). HLS/DASH seek by segment; local copies seek free.
        val wantSeekProxy = !isLocalCopy && !rendition.playback.isHls() &&
            !rendition.playback.isDash() &&
            ((pendingResumeMs ?: 0L) > 0L || resumeGuardMs > 0L ||
                rendition.playback.seekable == false) // batch4b: unknown fresh play direct, proxy only resume/measured-unseekable
        val effectiveRendition = if (wantSeekProxy) {
            seekProxyUrl(rendition.playback.playUrl)?.let { proxyUrl ->
                rendition.copy(playback = rendition.playback.copy(playUrl = proxyUrl))
            } ?: rendition
        } else {
            rendition
        }
        // No-Range reopen-at-offset: wantSeekProxy was true but the
        // proxy rewrite refused this foreign minted URL, so the load
        // below reopens direct at the start position and Media3
        // skip-reads the prefix. Arm the scaled deadline now (the
        // start position itself is resolved below from the same
        // pending/guard values); every other load clears it.
        val noRangeStartMs = maxOf(pendingResumeMs ?: 0L, resumeGuardMs)
        val noRangeSkipDeadlineMs = if (
            wantSeekProxy && effectiveRendition === rendition &&
            rendition.playback.seekable == false && noRangeStartMs > 0L
        ) {
            NoRangeSeekPolicy.skipDeadlineMs(
                sizeBytes = rendition.print.sizeBytes,
                targetMs = noRangeStartMs,
                // Same title still loaded on a seek reload: its
                // duration is the honest denominator. A fresh resume
                // has none yet — policy returns the ceiling, spent
                // only while bytes advance.
                durationMs = exo.duration.takeIf { it > 0L } ?: 0L,
                measuredBytesPerSec = lastMeterEstimateBps / 8L,
            )
        } else {
            0L
        }
        if (noRangeSkipDeadlineMs > 0L) {
            noRangeSkipStartedAtMs = SystemClock.elapsedRealtime()
            this.noRangeSkipDeadlineMs = noRangeSkipDeadlineMs
            noRangeSkipDeadlineAtMs =
                noRangeSkipStartedAtMs + noRangeSkipDeadlineMs
            noRangeSkipLastAdvanceBytes = mediaBytesTransferred.get()
            noRangeSkipLastAdvanceAtMs = SystemClock.elapsedRealtime()
            Log.d(
                "PlaybackService",
                "no-range reopen startMs=$noRangeStartMs " +
                    "deadlineMs=$noRangeSkipDeadlineMs",
            )
        } else {
            noRangeSkipDeadlineAtMs = 0L
            this.noRangeSkipDeadlineMs = 0L
        }
        val stagedExternals =
            PlaybackMediaItemFactory.externalsFromTracks(rendition.tracks) +
                // 3941 flaw 1: downloaded subtitle sidecars ride the
                // item as native SubtitleConfigurations, so offline
                // CC is selectable; audio sidecars merge in the
                // media-source factory. Staged under the local URI.
                offlineSubtitleExternals(
                    offlineSidecarsFor(effectiveRendition.playback.playUrl),
                )
        // Tracks lane: remember the native leg's URLs so its failure
        // can be told from a video/audio failure; a drop reload
        // stages no native leg and keeps the once-only latch set.
        if (dropNativeSubtitles) {
            lastNativeSubtitleUrls = emptySet()
        } else {
            lastNativeSubtitleUrls = stagedExternals
                .filterNot { it.customRendered }
                .map { it.url }
                .toSet()
            nativeSubtitleLegDropped = false
        }
        val item = PlaybackMediaItemFactory.build(
            effectiveRendition, bundle.target, titleHint,
            externalSubtitles = if (dropNativeSubtitles) {
                stagedExternals.filter { it.customRendered }
            } else {
                stagedExternals
            },
        )
        // Session 159 (S5): remember what this load actually is — the
        // failover entries below need to know whether the attempt that
        // failed was the kept copy or the live link. Set here, after the
        // early returns, so a load that never reached Media3 leaves the
        // previous load's answer untouched.
        lastLoadedWasLocalCopy = isLocalCopy
        // Resume seek (13 Dec 2026 field report): start position rides
        // setMediaItem itself. Seeking only on STATE_READY lost the
        // point on progressive files (seek before seekable = no-op,
        // pending cleared) and playback restarted at 0.
        // 3487: pending is spent here, the guard is not — it survives
        // this load until the playhead reaches it, so any reload in
        // between (failover, rung switch, rebuild) starts here again.
        val startMs = pendingResumeMs ?: resumeGuardMs
        pendingResumeMs = null
        resumeGuardMs = startMs.coerceAtLeast(0L)
        if (startMs > 0L) lastKnownPositionMs = startMs
        // Local-start timing pin: scheme + start position at load, so a
        // slow downloaded start can be split into seed / cue-seek /
        // decode on the next device run instead of guessed at.
        if (isLocalCopy || isLocalMediaUri(android.net.Uri.parse(effectiveRendition.playback.playUrl.orEmpty()))) {
            Log.d(
                "PlaybackService",
                "local-load scheme=${effectiveRendition.playback.playUrl?.substringBefore(':')} startMs=$startMs",
            )
        }
        // Track intent before prepare: one atomic parameters write
        // (clear stale audio/text overrides, preferred languages,
        // text Off, stereo cap, audio-only) so selection is right
        // from the first buffered sample.
        applyTrackIntent(exo)
        exo.setMediaItem(item, startMs.coerceAtLeast(0L))
        // Batch6+8: honour play/pause intent across reloads, set
        // BEFORE prepare so a paused quality switch never flashes
        // playing (research: playWhenReady before prepare).
        exo.playWhenReady = pendingPlayWhenReady
        exo.prepare()
        beginBeaconFor(rendition, isLocalCopy)
        // Every load of a real address is a title being watched, which is the whole trigger a
        // preview has. A hop to a backup of the same print seeds again through the same line, and
        // the engine's own idempotence turns that second ask into no second row. A kept copy played
        // from disk is not: its address is our loopback proxy, which names no handle of the
        // redirector's, so the ask falls through to nothing.
        seedPreviewFor(rendition)
        // The stall watchdog: a load that never errors and never renders
        // must fail over on its own at fifty seconds, not sit on the
        // "Warming the link" notice until the sixty-second card.
        armStartWatchdog(bundle, rendition, noRangeSkipDeadlineMs)
    }

    /**
     * The stall watchdog (2026-11-12 rework, audit #1): a load that never
     * errors and never renders — a hung resolve, a stalled CDN, a playlist
     * that never arrives — used to sit on the "Warming the link" notice
     * until the sixty-second card, and nothing ever advanced it. After
     * [StartDeadline.START_WATCHDOG_MS] with no first frame, the attempt
     * is failed over exactly as a player error before the first frame
     * would be: a silent hop to a backup, then the next rank, then the
     * honest give-up — never a retry of the same address (see
     * [FailoverStateMachine.onFailure]'s S2 rule). A first frame disarms
     * it; a new load re-arms it.
     *
     * Batch C (2026-11-14, Robo APK 499): the watchdog used to leave
     * `beforeFirstFrame` at its false default, so its first failover was
     * RetrySame — re-pressing the same stalled address (and re-seeding a
     * preview press-pair) while the 30 s clock ran out. That is how a
     * stalled McLintock! play showed the timeout card instead of the
     * honest rate-limited handoff: the re-press re-paid the refused
     * bucket, and no 429 ever surfaced as a player error for the
     * 429-as-pause path to catch.
     */
    /**
     * Downloaded-file start recovery, two bounded stages, before
     * the failover machine gives up on the only copy there is:
     * stage 1 drops the merged legs (audio sidecar + native
     * subtitles) — one unprepared leg holds a MergingMediaSource
     * at Loading with duration --:-- while the video file itself
     * is fine; stage 2 also restarts at 0 — a resume seek into an
     * unseekable merged TS/fMP4 (unknown duration) can pin the
     * loader discarding toward a target it cannot jump to.
     * Position stays banked in history either way. True when a
     * recovery load started; false when both stages are spent or
     * this is not a local file. Pure stage choice:
     * [localStartRecoveryNextStage].
     */
    private fun tryLocalStartRecovery(
        bundle: PlaybackBundle,
        rendition: PlaybackRendition,
    ): Boolean {
        val active = store.activeRendition() ?: rendition
        val uri = active.playback.playUrl?.takeIf { it.isNotBlank() } ?: return false
        if (!isLocalPlaybackUri(uri)) return false
        val stage = localStartRecoveryNextStage(localStartRecoveryStage[uri] ?: 0)
            ?: return false
        localStartRecoveryStage[uri] = stage
        offlineSidecarFactory?.dropSidecarsFor(uri)
        if (stage >= 2) {
            pendingResumeMs = null
            resumeGuardMs = 0L
            lastKnownPositionMs = 0L
        } else {
            pendingResumeMs = lastKnownPositionMs.takeIf { it > 0L }
        }
        store.appendFailover(
            listOf(
                FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    "downloaded copy stuck loading",
                    if (stage >= 2) {
                        "reloading the file alone from the start"
                    } else {
                        "reloading the file without merged tracks"
                    },
                ),
            ),
        )
        loadRenditionOf(
            bundle, active,
            countAsAttempt = false,
            isLocalCopy = lastLoadedWasLocalCopy,
            dropNativeSubtitles = true,
        )
        return true
    }

    /**
     * Sole-copy network start recovery: the only recipe/rung is
     * stuck before the first frame and every failover door has
     * nothing to hop to. Evict the playback-cache entry for the
     * address (a short/poisoned probe head seed can pin the
     * extractor at Loading while the file itself is fine — the
     * same address downloads and plays offline) and reload the
     * same copy once on a fresh connection. Bounded per URI;
     * position stays banked. True when a recovery load started.
     */
    private fun trySoleCopyStartRecovery(
        bundle: PlaybackBundle,
        rendition: PlaybackRendition,
    ): Boolean {
        if (firstFrameSeen || lastLoadedWasLocalCopy) return false
        val active = store.activeRendition() ?: rendition
        val uri = active.playback.playUrl?.takeIf { it.isNotBlank() }
            ?: return false
        val plan = bundle.recipePlan
            ?: active.playback.streamId?.let { store.peekRecipePlan(it) }
        if (!soleCopyStartRecoveryEligible(
                isLocal = isLocalPlaybackUri(uri),
                isHls = active.playback.isHls(),
                recipeCount = plan?.recipes?.size ?: 0,
                renditionCount = bundle.renditions.size,
                alreadyUsed = uri in soleCopyRecoveryUsedFor,
            )
        ) return false
        soleCopyRecoveryUsedFor += uri
        runCatching {
            PlaybackCache.evictUri(
                applicationContext, android.net.Uri.parse(uri),
            )
        }
        pendingResumeMs = lastKnownPositionMs.takeIf { it > 0L }
        store.appendFailover(
            listOf(
                FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    "only copy stuck loading",
                    "reloading the same copy without cached head bytes",
                ),
            ),
        )
        loadRenditionOf(bundle, active, countAsAttempt = false)
        return true
    }

    private fun armStartWatchdog(
        bundle: PlaybackBundle,
        rendition: PlaybackRendition,
        noRangeSkipDeadlineMs: Long = 0L,
    ) {
        watchdogJob?.cancel()
        val generation = ++watchdogGeneration
        watchdogJob = scope.launch {
            // Paused time does not spend the start budget: only slices with
            // playWhenReady count, so resuming after a long pause gets the
            // remaining playing time instead of an instant failover.
            var budget = PlayingTimeBudget(StartDeadline.panelFirstFrameMs)
            var extensionsUsed = 0
            var elapsedBudgetMs = 0L
            var bytesAtWindowStart = mediaBytesTransferred.get()
            var bufferedAtWindowStartMs = -1L
            while (true) {
                while (generation == watchdogGeneration && budget.remainingMs > 0L) {
                    delay(250L)
                    budget.tick(250L, player?.playWhenReady == true)
                }
                if (generation != watchdogGeneration) return@launch
                val exoNow = player ?: return@launch
                if (!StartDeadline.shouldFailStartWatchdog(exoNow.playWhenReady, firstFrameSeen)) return@launch
                // Progressing load (media buffered, or bytes still
                // flowing through the moov/manifest phase where
                // buffered duration is 0): extend instead of
                // killing a copy that is arriving.
                val bytesNow = mediaBytesTransferred.get()
                // Downloaded file: local byte flow is extractor
                // scanning, not arrival — no extension while a
                // recovery stage remains, so dropping merged
                // legs / restarting at 0 happens in seconds,
                // not after ~60 s of extensions per stage.
                val localUri = rendition.playback.playUrl
                elapsedBudgetMs += StartDeadline.panelFirstFrameMs
                var extension = StartDeadline.localWatchdogExtensionMs(
                    isLocal = isLocalPlaybackUri(localUri),
                    recoveryStage = localStartRecoveryStage[localUri] ?: 0,
                    bufferedMs = exoNow.totalBufferedDuration,
                    extensionsUsed = extensionsUsed,
                    bytesTransferredInWindow = bytesNow - bytesAtWindowStart,
                    // READY + playing, still no rendered frame
                    // (firstFrameSeen is false here — the watchdog
                    // check above returned otherwise): audio is
                    // flowing, picture never landed. No extension;
                    // fail over to a copy that can render.
                    readyPlayingWithoutFrame =
                        exoNow.playbackState == Player.STATE_READY &&
                            exoNow.isPlaying,
                    bufferedAtWindowStartMs = bufferedAtWindowStartMs,
                )
                // No-Range skip: the ordinary extension cap is spent
                // but the prefix is still downloading inside its
                // scaled deadline — grant another window. A
                // byte-stalled skip gets nothing and hops as before.
                if (extension <= 0L && noRangeSkipDeadlineMs > 0L &&
                    !(exoNow.playbackState == Player.STATE_READY &&
                        exoNow.isPlaying) &&
                    NoRangeSeekPolicy.skipStillProgressing(
                        deadlineMs = noRangeSkipDeadlineMs,
                        elapsedMs = elapsedBudgetMs,
                        msSinceByteAdvance = if (
                            bytesNow - bytesAtWindowStart >=
                            NoRangeSeekPolicy.MIN_ADVANCE_BYTES
                        ) 0L else NoRangeSeekPolicy.BYTE_STALL_MS,
                    )
                ) {
                    extension = StartDeadline.panelFirstFrameMs
                }
                if (extension <= 0L) break
                extensionsUsed++
                bytesAtWindowStart = bytesNow
                bufferedAtWindowStartMs = exoNow.totalBufferedDuration
                budget = PlayingTimeBudget(extension)
            }
            val exo = player ?: return@launch
            if (tryLocalStartRecovery(bundle, rendition)) return@launch
            // Beacon truth first: a fallback load finalises this
            // session synchronously, so noting the timeout after it
            // left the hung copy "abandoned" and poisoned the next
            // copy's session with a timeout it never had.
            beaconRecorder.noteWatchdogTimeout()
            // 3864: start timeout = try next host/band, not only machine hops.
            if (!lastLoadedWasLocalCopy &&
                tryRefusedBandFallback(bundle, "start timed out", preferNextRecipe = true)
            ) return@launch
            if (trySoleCopyStartRecovery(bundle, rendition)) return@launch
            val machine = failover ?: return@launch
            val decision = machine.onFailure(
                "start timed out after ${StartDeadline.START_WATCHDOG_MS / 1_000} s with no first frame",
                // Batch C (2026-11-14): a stalled start IS a start failure —
                // the machine must hop to a different file, never retry the
                // same address (S2). The one exception stays: a stalled
                // kept copy falls back to the live link through
                // isLocalCopyAttempt, exactly as a failed one does.
                beforeFirstFrame = true,
                isLocalCopyAttempt = lastLoadedWasLocalCopy,
            )
            applyDecision(bundle, decision, preservePositionMs = lastKnownPositionMs)
        }
        // The per-rung stall timer (3 Dec 2026, Doraemon): the same
        // failover as the watchdog, only sooner and only for a rung that
        // produced no first frame after the rung budget. Perf lane B:
        // a static buffered number no longer exempts it — bytes must
        // still be arriving (StartDeadline.isProgressing) or it hops.
        // Armed beside the
        // watchdog on every load, so each rung of an Auto ladder gets its
        // own ten-second budget and the ladder is walked rung by rung
        // instead of burning the whole watchdog on the first rung.
        rungStallJob?.cancel()
        val stallGeneration = ++rungStallGeneration
        rungStallJob = scope.launch {
            var budget = PlayingTimeBudget(StartDeadline.panelStallMs)
            var extensionsUsed = 0
            var elapsedBudgetMs = 0L
            var bytesAtWindowStart = mediaBytesTransferred.get()
            var bufferedAtWindowStartMs = -1L
            while (true) {
                while (stallGeneration == rungStallGeneration && budget.remainingMs > 0L) {
                    delay(250L)
                    budget.tick(250L, player?.playWhenReady == true)
                }
                if (stallGeneration != rungStallGeneration) return@launch
                val exoNow = player ?: return@launch
                if (!StartDeadline.shouldAbandonRung(
                        StartDeadline.panelStallMs,
                        firstFrameSeen,
                        exoNow.totalBufferedDuration,
                        exoNow.playWhenReady,
                    )
                ) return@launch
                // Bytes still flowing (moov/manifest phase, or a
                // buffered start still fetching its cushion):
                // the rung is arriving, not stalled. Extend,
                // bounded; a trickle/static buffer hops.
                val bytesNow = mediaBytesTransferred.get()
                val localUri = rendition.playback.playUrl
                elapsedBudgetMs += StartDeadline.panelStallMs
                var extension = StartDeadline.localRungExtensionMs(
                    isLocal = isLocalPlaybackUri(localUri),
                    recoveryStage = localStartRecoveryStage[localUri] ?: 0,
                    bufferedMs = exoNow.totalBufferedDuration,
                    bytesTransferredInWindow = bytesNow - bytesAtWindowStart,
                    extensionsUsed = extensionsUsed,
                    bufferedAtWindowStartMs = bufferedAtWindowStartMs,
                )
                // No-Range skip twin of the watchdog grant above.
                if (extension <= 0L && noRangeSkipDeadlineMs > 0L &&
                    NoRangeSeekPolicy.skipStillProgressing(
                        deadlineMs = noRangeSkipDeadlineMs,
                        elapsedMs = elapsedBudgetMs,
                        msSinceByteAdvance = if (
                            bytesNow - bytesAtWindowStart >=
                            NoRangeSeekPolicy.MIN_ADVANCE_BYTES
                        ) 0L else NoRangeSeekPolicy.BYTE_STALL_MS,
                    )
                ) {
                    extension = StartDeadline.panelStallMs
                }
                if (extension <= 0L) break
                extensionsUsed++
                bytesAtWindowStart = bytesNow
                bufferedAtWindowStartMs = exoNow.totalBufferedDuration
                budget = PlayingTimeBudget(extension)
            }
            player ?: return@launch
            if (tryLocalStartRecovery(bundle, rendition)) return@launch
            // Same beacon truth as the watchdog: a rung abandoned
            // silent at 6 s is a failed start, not "abandoned" --
            // this path noted nothing, so ranking never learned
            // the copy hung. Note before any fallback load.
            beaconRecorder.noteWatchdogTimeout()
            // 3864: rung stall = try next host/band first.
            if (!lastLoadedWasLocalCopy &&
                tryRefusedBandFallback(bundle, "rung stalled", preferNextRecipe = true)
            ) return@launch
            if (trySoleCopyStartRecovery(bundle, rendition)) return@launch
            val machine = failover ?: return@launch
            val decision = machine.onFailure(
                "rung stalled after ${StartDeadline.PER_RUNG_STALL_MS / 1_000} s with no first frame",
                beforeFirstFrame = true,
                isLocalCopyAttempt = lastLoadedWasLocalCopy,
            )
            applyDecision(bundle, decision, preservePositionMs = lastKnownPositionMs)
        }
    }

    private fun disarmStartWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
        rungStallJob?.cancel()
        rungStallJob = null
    }

    /**
     * Run [load] after [delayMs], as the one pending hop. A new hop cancels
     * the old one; [cancelPendingHop] kills it when the viewer moves on.
     * The job clears itself before loading, so the load it performs is never
     * cancelled by its own entry (see [loadRenditionOf]).
     */
    private fun scheduleHop(delayMs: Long, load: () -> Unit) {
        pendingHopJob?.cancel()
        if (delayMs <= 0L) {
            load()
            return
        }
        pendingHopJob = scope.launch {
            delay(delayMs)
            pendingHopJob = null
            load()
        }
    }

    /** A hop must never land after the viewer moved on: kill it, if any. */
    private fun cancelPendingHop() {
        pendingHopJob?.cancel()
        pendingHopJob = null
    }

    private var lockedRetryUsedFor: String? = null

    /** 3856: bands already refused per handle — never retried (no loop). */
    private val refusedBandsByHandle = HashMap<String, MutableSet<String>>()
    /** 3864: recipe ids already tried, PER HANDLE — a global set leaked
     *  across titles (sample recipe ids repeat) and blocked fallback. */
    private val triedRecipeIdsByHandle = HashMap<String, MutableSet<String>>()
    /** Filesunny 403: handle+recipe already same-recipe re-minted once. */
    private val sameRecipeRemintUsed = HashSet<String>()

    /** Band the viewer picked by hand, or null under Auto. The
     *  director is configured auto=false with the manual start band
     *  (armAutoQuality / stageQualityPick), so it is the service's
     *  manual-pin truth. */
    private fun manualHoldBand(): String? =
        // Smooth: the pick is a cap, so a stall/refusal may walk
        // to a lower variant/copy (ABR climbs back under the cap)
        // instead of the Exact same-band-only hop. Exact unchanged.
        if (store.qualityMode.value == QualityMode.SMOOTH) null
        else store.autoQuality.takeIf { !it.isAuto() }?.currentBand
            ?.takeIf { it.isNotBlank() }

    /**
     * 3856 refused-band fallback. Returns true when a lower proven
     * band (same copy in-manifest pin, or lower rung handle) or the
     * next recipe was started — caller must not show an error card.
     * Tried bands/recipes are remembered per handle/session: the
     * walk 1080->720->540->next-recipe always terminates.
     * Manual pin: same-band next recipe only (see manualHoldBand).
     */
    private fun tryRefusedBandFallback(
        bundle: PlaybackBundle,
        rawSummary: String,
        preferNextRecipe: Boolean = false,
        allowLowerBand: Boolean = false,
    ): Boolean {
        val exo = player ?: return false
        val index = store.activeRenditionIndex.value
        val active = bundle.renditions.getOrNull(index) ?: return false
        val handle = active.playback.streamId?.takeIf { it.isNotBlank() } ?: return false
        // 3926: a downloaded copy has no host/band to fall back to —
        // recipe re-mint on it only fails offline. Honest handoff.
        if (handle == "local" || isLocalPlaybackUri(active.playback.playUrl)) return false
        // 3864: unknown band must not block recipe fallback.
        val fromBand = inManifestBand ?: bandOfRendition(active)
            ?: store.autoQuality.currentBand
        val tried = refusedBandsByHandle.getOrPut(handle) { mutableSetOf() }
        fromBand?.let { tried += it.lowercase() }
        // Manual pin hold (2 Jan 2027): a hand-picked band never
        // steps down on a stall/refusal — hop another copy of the
        // SAME band, or return false so the caller hands off and
        // the VM auto-wave fetches the next same-band batch (then
        // the honest card). Only a gate refusal (402 premium band,
        // free band below) may walk lower, via allowLowerBand.
        val manualBand = if (allowLowerBand) null else manualHoldBand()
        if (manualBand != null) {
            return tryNextRecipe(
                bundle, active, index, handle, manualBand, rawSummary,
                sameBandOnly = true,
            )
        }
        // 3864: host refusal/timeout (403/dead/timeout) goes to the NEXT
        // HOST first — pinning a lower variant of the same refused URL
        // just refuses again at every band (Grey). Gate 402 keeps the
        // lower-band-first walk (premium band, free band below).
        if (preferNextRecipe && tryNextRecipe(bundle, active, index, handle, fromBand, rawSummary)) {
            return true
        }
        if (fromBand == null) {
            return tryNextRecipe(bundle, active, index, handle, null, rawSummary)
        }
        val proven = (store.autoQuality.rungBands() +
            InManifestVariant.supportedHeights(exo.currentTracks).map { "${it}p" })
            .distinctBy { it.lowercase() }
        val lowerBand = BandFallbackPolicy.nextLowerBand(fromBand, proven, tried)
        if (lowerBand != null) {
            val rung = store.autoQuality.rungFor(lowerBand)
            if (rung == null || rung.streamId == handle) {
                // Same copy: pin the lower in-manifest variant and
                // re-prepare at the preserved position. No reload of
                // a different link, no error card.
                val height = BandFallbackPolicy.heightOf(lowerBand) ?: return false
                val override = InManifestVariant.exactOverrideForHeight(exo.currentTracks, height)
                    ?: InManifestVariant.overrideForHeight(exo.currentTracks, height)
                // P0-3: a non-HLS copy with no in-manifest variant has no
                // lower variant to pin — re-preparing the same dead URL
                // only burned the fallback budget band by band. Go to
                // the next recipe (incl. lower-band rescue) instead.
                // HLS keeps the max-size pin: ABR honours it for real.
                // One shape truth (Build 5000): alias protocol/container/
                // mime and master.txt count, a ".m3u8" query token on a
                // progressive copy does not.
                val isHlsCopy = active.playback.isHls()
                if (override == null && !isHlsCopy) {
                    return tryNextRecipe(bundle, active, index, handle, fromBand, rawSummary)
                }
                val builder = exo.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    // One ABR owner: the SW cap rides this pin too,
                    // not only the VM's tracks-report re-assertion.
                    .setMaxVideoSize(
                        Int.MAX_VALUE,
                        DecoderMode.cappedHeight(currentDecoderMode, height) ?: height,
                    )
                    .setMinVideoSize(Format.NO_VALUE, Format.NO_VALUE)
                if (override != null) builder.setOverrideForType(override)
                exo.trackSelectionParameters = builder.build()
                inManifestBand = lowerBand
                inManifestPinnedGroup = override?.mediaTrackGroup
                store.autoQuality.markPlaying(lowerBand)
                if (store.autoQuality.isAuto()) store.setAutoBand(lowerBand)
                store.announceRefusedBandFallback(handle, lowerBand)
                store.clearSettledBanner() // silent fallback: lower band not proven yet
                store.appendFailover(listOf(FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    rawSummary, "refused $fromBand — trying $lowerBand same copy",
                )))
                disarmStartWatchdog()
                if (lastKnownPositionMs > 0L) {
                    pendingResumeMs = lastKnownPositionMs
                    resumeGuardMs = maxOf(resumeGuardMs, lastKnownPositionMs)
                    runCatching { exo.seekTo(lastKnownPositionMs) }
                }
                // Re-prepare is a prepare: track intent and play
                // intent land before it (video pin above survives —
                // applyTrackIntent clears only audio/text).
                applyTrackIntent(exo)
                exo.playWhenReady = pendingPlayWhenReady
                exo.prepare()
                armStartWatchdog(bundle, active)
                return true
            }
            // Lower rung is a different handle of the same ladder.
            switchRungTo(bundle, index, active, lowerBand, fromBand,
                reason = "refused $fromBand")
            // switchRungTo refuses silently when no redirector address
            // (recipe direct URL): then fall through to next recipe.
            if (store.activeRendition()?.playback?.streamId == rung.streamId ||
                store.autoQuality.currentBand == lowerBand) {
                store.announceRefusedBandFallback(rung.streamId, lowerBand)
                return true
            }
        }
        // Bands exhausted: next recipe, once each.
        return tryNextRecipe(bundle, active, index, handle, fromBand, rawSummary)
    }

    /** 3864: hop to the next untried recipe host, rank order. */
    private fun tryNextRecipe(
        bundle: PlaybackBundle,
        active: PlaybackRendition,
        index: Int,
        handle: String,
        fromBand: String?,
        rawSummary: String,
        sameBandOnly: Boolean = false,
    ): Boolean {
        // Prefer the latest staged plan over the original bundle plan so a
        // lower-band rescue (e.g. 720p -> 360p) is never overwritten by the
        // initial 720p plan on the next failure.
        val plan = store.peekRecipePlan(handle) ?: bundle.recipePlan ?: return false
        val triedBands = refusedBandsByHandle.getOrPut(handle) { mutableSetOf() }
        fromBand?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { triedBands += it }
        plan.band?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { triedBands += it }
        val triedRecipeIds = triedRecipeIdsByHandle.getOrPut(handle) { mutableSetOf() }
        val currentRecipeId = plan.remintRecipe()?.recipeId
        currentRecipeId?.let { triedRecipeIds += it }
        // Manual hold: nextRecipeAfter falls to a lower-band recipe
        // when no same-band copy is left in this batch — that lower
        // copy must not load under the manual pin. No same-band
        // recipe here = false, so give-up auto-wave fetches the
        // next same-band batch instead of a silent 480p/360p.
        val next = plan.nextRecipeAfter(currentRecipeId, triedRecipeIds, band = fromBand)
            ?.takeIf { !sameBandOnly || plan.coversBand(it, fromBand) }
        if (next == null) {
            if (sameBandOnly) return false
            // Every same-band host failed: re-mint the same recipes
            // at their next lower proven tier before any error card.
            // Guard against rescue loops (e.g. vidraft 720p <-> 360p):
            // each lower band may be rescued at most once per handle.
            val rescue = plan.lowerBandRescue(fromBand ?: plan.band) ?: return false
            val rescueBand = rescue.band?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                ?: return false
            if (triedBands.size >= 8 || !triedBands.add(rescueBand)) return false
            val rescueId = rescue.remintRecipe()?.recipeId ?: return false
            store.appendFailover(listOf(FailoverRecord(
                active.rank, active.releaseId, active.displayLabel(),
                rawSummary,
                "refused ${fromBand ?: "copy"} — trying ${rescue.band} same copies",
            )))
            disarmStartWatchdog()
            val rescuePlan = rescue.copy(
                mintedRecipeId = rescueId, recommendedRecipeId = rescueId,
            )
            store.stageRecipePlan(handle, rescuePlan)
            store.updateRecipePlan(rescuePlan)
            store.clearGaveUp()
            store.requestRecipeRemint(rescuePlan, index, lastKnownPositionMs)
            return true
        }
        val nextId = next.recipeId ?: return false
        triedRecipeIds += nextId
        store.appendFailover(listOf(FailoverRecord(
            active.rank, active.releaseId, active.displayLabel(),
            rawSummary,
            "refused ${fromBand ?: "copy"} — trying next host ${next.host ?: ""}".trim(),
        )))
        disarmStartWatchdog()
        // 3872: host shown CHANGES now (trying cineverse), not only after
        // its mint lands; any give-up card stands down — fallback is
        // automatic, no tap, no dialog over the next attempt.
        // P0-3: a lower-band rescue re-points the plan band at the
        // rescue copy's own top band (same-band hop keeps the rung).
        val nextPlan = plan.copy(
            mintedRecipeId = nextId, recommendedRecipeId = nextId,
            // Manual hold keeps the picked band as mint truth; a
            // covering copy mints at the pin, never its own top.
            band = if (sameBandOnly) fromBand
                else plan.effectiveBandFor(next, fromBand),
        )
        store.updateRecipePlan(nextPlan)
        store.clearGaveUp()
        store.requestRecipeRemint(
            nextPlan,
            index, lastKnownPositionMs,
            triedRecipeIds = triedRecipeIds - nextId,
        )
        return true
    }

    private fun applyDecision(
        bundle: PlaybackBundle,
        rawDecision: FailoverDecision,
        preservePositionMs: Long,
    ) {
        // b3745: every failover path funnels here — gate hops centrally so
        // pre-first-frame, watchdog, seek-reload and stall hops cannot
        // bypass the Auto/manual lock (only onPlayerError gated before).
        val activeForLock = store.activeRendition()
        val lockKey = activeForLock?.playback?.streamId ?: bundle.target.workKey
        // Same shape truth as every other door: an alias-HLS copy keeps
        // its native-ABR lock exemption, a progressive copy whose query
        // token merely contains ".m3u8" never gains one.
        val isHls = activeForLock?.playback?.isHls() ?: false
        val decision = lockedCopyDecision(
            rawDecision,
            locked = store.autoQuality.isLocked,
            isHls = isHls,
            sameCopyRetryUsed = lockedRetryUsedFor == lockKey,
            currentIndex = store.activeRenditionIndex.value,
            // P0-1: lock steadies a playing copy; it never blocks
            // bundle fallback before the first rendered frame.
            beforeFirstFrame = !firstFrameSeen,
        )
        if (decision is FailoverDecision.RetrySame && rawDecision !is FailoverDecision.RetrySame) {
            lockedRetryUsedFor = lockKey
        }
        // 3487: a failover hop preserves the guard, not just a pending
        // value the next load spends — hops can chain before any of
        // them reaches the start position.
        // Handoff too: the error card's Retry/Next must resume at
        // the preserved position, never restart.
        if (preservePositionMs > 0L) {
            resumeGuardMs = maxOf(resumeGuardMs, preservePositionMs)
            pendingResumeMs = preservePositionMs
        }
        when (decision) {
            is FailoverDecision.RetrySame -> {
                store.appendFailover(listOf(decision.record))
                // PL-16: the retry keeps the preserved position, like every
                // sibling branch — without this the same-rendition retry
                // restarts at 0:00.
                pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                // The failed load's timers are moot — the load already
                // errored — and must not double-fire during the wait.
                disarmStartWatchdog()
                scheduleHop(decision.backoffMs) { loadRendition(bundle, decision.index) }
            }
            is FailoverDecision.ReMint -> {
                // Hybrid recipe engine (10 Dec 2026): a recipe-minted URL
                // cannot be healed by re-pressing it — the mint window
                // already closed, so the same address fails again. The
                // service owns the failover machine but holds no API
                // client, so the re-mint is the ViewModel's job: the plan
                // crosses the store as a one-shot request, the ViewModel
                // re-runs the SAME recipe and swaps the fresh URL into
                // the rendition at the saved position. The machine's cap
                // (MAX_REMINT_ATTEMPTS) still bounds how often this is
                // asked; a failed re-mint hands off from the ViewModel.
                val plan = bundle.recipePlan ?: store.peekRecipePlan(
                    store.activeRendition()?.playback?.streamId.orEmpty(),
                )
                if (plan != null) {
                    store.appendFailover(listOf(decision.record))
                    pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                    disarmStartWatchdog()
                    store.requestRecipeRemint(plan, decision.index, preservePositionMs)
                    return
                }
                // 9 Dec 2026 (re-mint, G2): the mint expired — re-press the
                // SAME rendition at the same position after the backoff, so
                // the redirector mints a fresh upstream URL for the handle.
                // Same mechanics as RetrySame (the load is the same address,
                // the position is preserved, the watchdog is disarmed for the
                // wait); the cap lives in the machine, which advances to
                // the next rank once the re-mints are spent (EXPIRED_LINK
                // handoff only when no candidate remains).
                store.appendFailover(listOf(decision.record))
                pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                disarmStartWatchdog()
                scheduleHop(decision.backoffMs) { loadRendition(bundle, decision.index) }
            }
            is FailoverDecision.RetryWithSoftwareDecoder -> {
                // MX idea #1: same rendition, same position, fresh prepare —
                // no backoff, the decoder is the problem, not the network.
                // The rescue rebuilds FFmpeg-first (NativePlaybackSafety),
                // so the fresh prepare re-runs renderer selection with the
                // FFmpeg audio renderer first. (It claims AAC and the other
                // common formats too, not only AC-3/DTS — see the MX #1
                // comment at buildPlayer.)
                store.appendFailover(listOf(decision.record))
                pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                if (!preferFfmpegAudio) {
                    // Bounded rescue: rebuild FFmpeg-first once. The
                    // next title load resets to platform-first.
                    preferFfmpegAudio = true
                    rebuildPlayer(
                        currentDecoderMode,
                        resumeOverrideMs = preservePositionMs,
                        force = true,
                    )
                } else {
                    loadRendition(bundle, decision.index)
                }
            }
            is FailoverDecision.RetryWithOtherDecoderMode -> {
                // MX idea #3: same rendition, same position, rebuilt player —
                // no backoff, the decoder is the problem, not the network.
                // The mode is set in the store and the decoderMode collection
                // rebuilds the player in it and reloads this rendition at the
                // saved position. The persisted preference is NOT overwritten:
                // the next title starts in the mode the viewer chose.
                store.appendFailover(listOf(decision.record))
                // 3487: this branch alone never named the preserved
                // position — the rebuild then read the raw playhead.
                pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                if (preservePositionMs > 0L) resumeGuardMs = preservePositionMs
                store.setDecoderMode(decision.targetMode)
                store.clearSettledBanner() // silent fallback: no failed/switched banner
            }

            is FailoverDecision.AdvanceBackup -> {
                // Silent by design: no banner, no "settled on" chip, same rung. Only the
                // auditable trail records the hop, for the diagnostics sheet.
                store.appendFailover(listOf(decision.record))
                val active = bundle.renditions.getOrNull(decision.index) ?: return
                val hopped = active.retargetedToBackup(
                    decision.playUrl, decision.streamId,
                    headers = store.peekHeaders(decision.streamId),
                )
                // Batch D: the backup is the copy actually
                // playing now — install it, or download-current,
                // scope, tracks and retry keep naming the primary
                // that already failed.
                store.replaceRendition(decision.index, hopped)
                pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                // 3 Dec 2026 (inventory 1-5): the hop waits out its growing
                // backoff instead of re-pressing at once, and the failed load's
                // timers are moot — they must not double-fire during the wait.
                disarmStartWatchdog()
                scheduleHop(decision.backoffMs) { loadRenditionOf(bundle, hopped) }
            }

            is FailoverDecision.Advance -> {
                // Silent by design, same as AdvanceBackup: no banner, no
                // host/step text, position preserved. The next copy is
                // not playing yet, so nothing may claim it is.
                store.appendFailover(listOf(decision.record))
                pendingResumeMs = preservePositionMs.takeIf { it > 0 }
                store.setActiveIndex(decision.index)
                // Same growing wait as a backup hop (inventory 1-5), and the
                // same disarm: the failed load's timers must not double-fire.
                disarmStartWatchdog()
                scheduleHop(decision.backoffMs) { loadRendition(bundle, decision.index) }
            }

            is FailoverDecision.Handoff -> {
                decision.record?.let { store.appendFailover(listOf(it)) }
                // No hop may land after the give-up card, and the failed
                // load's watchdog must not re-fire under it either: a handoff
                // ends this press's loads, so both are disarmed here.
                cancelPendingHop()
                disarmStartWatchdog()
                store.markGaveUp(decision.detail ?: "Playback stopped", decision.why)
            }
        }
    }

    /**
     * Band the loaded rung plays at, in the switcher's vocabulary. The print's own
     * resolution string is used when the ladder knows that band, so a hand-picked rung and
     * an Auto rung are described the same way; otherwise the staged start band.
     */
    private fun bandOfRendition(rendition: PlaybackRendition?): String? {
        // Filesunny 403: the minted band (720p) is the truth for
        // beacon + failover, never the print resolution (1080p)
        // when a recipe plan minted this copy — reading the print
        // labelled the beacon 1080 and failover minted wrong band.
        val handle = rendition?.playback?.streamId?.takeIf { it.isNotBlank() }
        val minted = handle?.let { store.peekRecipePlan(it) }?.mintedBand()
        if (!minted.isNullOrBlank()) return minted.lowercase()
        val resolution = rendition?.print?.resolution?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return if (resolution != null && store.autoQuality.rungFor(resolution) != null) {
            resolution
        } else {
            store.autoQuality.currentBand
        }
    }

    /**
     * Begin measuring this load for the beacon — or finalise the previous
     * load and measure nothing, when there is no host to rank.
     *
     * A kept copy played from disk names no handle of the redirector's, and
     * a deep-linked load with no handle staged is the same: neither starts
     * a session. The previous session finalises here either way, so a
     * failover hop or a rung change records the load it replaces instead of
     * dropping it.
     */
    private fun beginBeaconFor(rendition: PlaybackRendition, isLocalCopy: Boolean) {
        val streamId = if (isLocalCopy) null
            else rendition.playback.streamId?.takeIf { it.isNotBlank() }
        // Unknown band is still a rankable load: beaconBandFor
        // maps it to "unspecified" (bitrate 0) instead of dropping
        // the session, so unknown-quality play/fail is learned.
        val band = beaconBandFor(bandOfRendition(rendition))
        val finished = if (streamId != null) {
            beaconRecorder.start(
                streamId,
                band,
                beaconBitrateFor(band),
                beaconNetFor(ConnectivityProbe.current(applicationContext)),
            )
        } else {
            beaconRecorder.finishCurrent()
        }
        finished?.let { recordBeacon(it) }
    }

    private var earlyBeaconJob: Job? = null

    /**
     * Early played proof for ranking: first frame alone can be one
     * frozen frame, so wait until the playhead has really advanced
     * (~3 s of media), then send the played snapshot at once -- the
     * next viewer should rank this copy high within seconds, not
     * when this session eventually ends. Two checks (6 s, +12 s)
     * cover a slow first buffer; a paused viewer simply never
     * triggers it and the final beacon still reports at the end.
     * A hop to another copy re-arms via its own first frame; the
     * recorder's once-per-session latch keeps it to one snapshot.
     */
    private fun scheduleEarlyPlayedBeacon() {
        earlyBeaconJob?.cancel()
        val startPositionMs = runCatching { player?.currentPosition ?: 0L }
            .getOrDefault(0L)
        earlyBeaconJob = scope.launch {
            for (waitMs in longArrayOf(6_000L, 12_000L)) {
                delay(waitMs)
                val exo = player ?: return@launch
                if (!firstFrameSeen) return@launch
                val advancedMs = runCatching { exo.currentPosition }
                    .getOrDefault(0L) - startPositionMs
                if (advancedMs >= 3_000L) {
                    beaconRecorder.earlyPlayedBeacon()
                        ?.let { recordBeacon(it) }
                    return@launch
                }
            }
        }
    }

    /** Record one finished beacon + its log-safe diagnostic line. */
    private fun recordBeacon(beacon: com.raddstream.app.data.PlaybackBeacon) {
        runCatching { Log.i("RaddBeacon", beacon.diagnosticSummary()) }
        PlaybackBeacons.record(beacon)
    }

    /**
     * The beacon's closed error class for a player failure (Lane B,
     * 24 Dec 2026): http_status/parse/decode/drm now name themselves
     * instead of collapsing to "unknown" — an upstream 403 on a segment
     * was invisible to ranking. Class only, never URL/host/title; the
     * HTTP status rides the start-error summary for the link report.
     */
    private fun beaconErrorCode(error: PlaybackException): String =
        PlaybackErrorClass.of(error.errorCode, httpStatusOf(error))

    /** Request URI buried in the cause chain, null when none arrived. */
    private fun errorUriOf(error: PlaybackException): String? {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is androidx.media3.datasource.HttpDataSource.HttpDataSourceException) {
                return cause.dataSpec.uri.toString()
            }
            cause = cause.cause
        }
        return null
    }

    /** HTTP status buried in the cause chain, 0 when none arrived. */
    private fun httpStatusOf(error: PlaybackException): Int =
        PlaybackErrorClass.httpStatusOf(error)

    // ── Auto quality: measured throughput → the next rung of the staged ladder ────

    /**
     * Arm the shared director for one playback. Called on every load, so a deep-linked
     * title (no ladder staged) gets an unarmed director instead of inheriting the previous
     * title's rung list — Auto then has nowhere to move and says nothing.
     *
     * G5 (9 Dec 2026): "unarmed" no longer means "plays the server's best
     * rung unmodified". A deep link or an un-staged bundle has no staged
     * ladder, so the director arms on the ladder the bundle itself
     * carries ([bundleLadderRungs]) and the device/network/RAM-aware
     * auto default for it (720p, slow link 480p, low-RAM capped at
     * 480p) — the same default the ViewModel arms on when staging
     * exists. A staged plan still wins exactly as before, except its
     * Auto default seed is held to the same RAM ceiling below; this
     * only fills the gap where there was no plan at all. The Data
     * Saver cap is not applied here:
     * the service cannot read that setting (no DI — see
     * [ConnectivityProbe]), so a deep-linked play on mobile data starts
     * at the auto default, not the capped 480p; the staged path still
     * caps. A local file keeps its own path (its play URL is not our
     * redirector, so the start swap below refuses it).
     */
    private fun armAutoQuality(bundle: PlaybackBundle, index: Int, retryActive: Boolean) {
        val activeHandle = bundle.renditions.getOrNull(index)?.playback?.streamId
        val plan = store.peekAutoLadder(activeHandle)
        val rungs = plan?.rungs.orEmpty().ifEmpty { bundleLadderRungs(bundle) }
        val rungBands = rungs.map { it.band }
        // 3777: a failover hop lands on a backup/other rung — AUTO must
        // survive with the LANDED band, not reset to the original start
        // band (label lied, director believed the wrong rung).
        val landedBand = ladderBandForHandle(rungs, activeHandle)
        val auto = plan?.auto ?: rungs.isNotEmpty()
        val explicitOrLockedStart =
            (plan?.explicitStart ?: false) || (plan?.lockedWinner ?: false)
        // RAM cap (30 Dec 2026): the Auto default seed — staged plan
        // start, bundle default, and the landed handle it would
        // otherwise outrank it with (a staged 720p winner handle on a
        // low-RAM device) — is held to the tier ceiling, so
        // autoStartBundle swaps down before the first byte instead
        // of freezing at 720p. Remembered/manual quality (auto off
        // or explicit), a locked race winner, and a retryActive
        // exact-copy reload are never capped.
        val tier = ramTier()
        val planStartBand = plan?.startBand
            ?: bundleAutoDefaultBand(rungBands)
            ?: bundle.renditions.getOrNull(index)?.print?.resolution?.trim()?.lowercase()
        // APK4423 root cause: landedBand (server 1080 winner handle)
        // outranked the capped plan, so the director armed 1080,
        // autoStartBundle never swapped, first tap painted/loaded
        // AUTO 1080P black. Auto arm truth caps the landed seed;
        // failover <=720 and manual bands stand exact, subject to
        // the RAM ceiling above on a fresh Auto load.
        val startBand = autoArmStartBand(
            landedBand = autoArmSeedBandForRamTier(
                landedBand, auto, explicitOrLockedStart, retryActive, tier, rungBands,
            ),
            planStartBand = autoArmSeedBandForRamTier(
                planStartBand, auto, explicitOrLockedStart, retryActive, tier, rungBands,
            ),
            auto = auto,
            explicitStart = explicitOrLockedStart,
            rungBands = rungBands,
        )
        lockedRetryUsedFor = null
        store.autoQuality.configure(rungs, startBand, auto)
        // Owner lock: this start choice is final for the whole video.
        // evaluateAutoQuality/stall step-down/samples all gate on
        // isEnabled(), so nothing auto-switches quality or link on a
        // network drop; inside one HLS manifest the locked band is
        // pinned by PlayerViewModel.applyManualVideoConstraint, so
        // Media3 ABR cannot ramp either. A manual pick re-configures.
        store.autoQuality.lock()
        // A4: the meter estimate belongs to the title that produced it — a
        // stale number from the previous title must not feed the new
        // title's director as a fallback sample before its own loads land.
        lastMeterEstimateBps = 0L
        store.setAutoBand(if (store.autoQuality.isAuto()) store.autoQuality.currentBand else null)
        if (plan == null && rungs.isNotEmpty()) {
            Log.d(
                "PlaybackService",
                "auto-start: ${store.autoQuality.currentBand} auto=true source=bundle ladder " +
                    "(no staged plan, ${rungs.size} rungs)",
            )
        }
    }

    /**
     * The device/network/RAM-aware auto default for these rungs, or
     * null when there are none. The same policy the ViewModel arms on
     * ([AutoDefaultQuality]) — 720p, slow link 480p — fitted to this
     * ladder and held to the RAM-tier ceiling ([bundleAutoDefaultBandFor]:
     * low-RAM 480p, MID/HIGH 720p), so a ladder with only 1080p still
     * starts there (the only rung it has). The reads are the
     * platform's own, through the same static doors the service
     * already uses for the network class.
     */
    private fun bundleAutoDefaultBand(rungBands: List<String>): String? {
        if (rungBands.isEmpty()) return null
        val smallestWidthDp = applicationContext.resources.configuration.smallestScreenWidthDp
        val downstreamKbps = ConnectivityProbe.downstreamBandwidthKbps(applicationContext)
        return bundleAutoDefaultBandFor(
            rungBands = rungBands,
            isTablet = AutoDefaultQuality.isTablet(smallestWidthDp),
            isSlowNetwork = AutoDefaultQuality.isSlowNetwork(downstreamKbps),
            tier = ramTier(),
        )
    }

    /**
     * The bandwidth meter's latest estimate, in bits per second, as Media3
     * reported it on the analytics listener's own path (see
     * [autoQualityListener.onBandwidthEstimate]). Written on the playback
     * thread, read on the Auto ticker — hence volatile. Zero until the
     * meter has reported for the current title; [armAutoQuality] clears it
     * on every load so a previous title's number never feeds as a fallback.
     */
    @Volatile
    private var lastMeterEstimateBps: Long = 0L

    /**
     * Media3's own load statistics are the sample source: every finished load reports the
     * bytes it moved and the wall time it took. No hand-rolled counting data source is
     * needed (and 1.3.1 ships no `CounterDataSource` to wrap with), which also means the
     * numbers are exactly what the player's bandwidth meter saw.
     */
    private val autoQualityListener = object : AnalyticsListener {
        override fun onBandwidthEstimate(
            eventTime: AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesLoaded: Long,
            bitrateEstimate: Long,
        ) {
            // A4: the meter's own estimate, on the listener path Media3
            // already drives — no new measurement path is invented. Only
            // recorded, never fed here: evaluateAutoQuality decides, once
            // per tick, whether the director has gone quiet enough to want
            // it as a fallback sample.
            if (bitrateEstimate > 0L) lastMeterEstimateBps = bitrateEstimate
        }

        // Decoder proof (29 Dec 2026): without this log, HW vs SW
        // decode was unprovable and every hang argument circled.
        // "c2.*.sw" / "OMX.google.*" = CPU software decode = heavy.
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializationDurationMs: Long,
        ) {
            Log.i("RaddDecoder", "video decoder=$decoderName initMs=$initializationDurationMs")
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long,
        ) {
            if (droppedFrames > 0) {
                Log.i("RaddDecoder", "droppedFrames=$droppedFrames elapsedMs=$elapsedMs")
            }
        }

        override fun onLoadCompleted(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
        ) {
            feedSample(loadEventInfo, mediaLoadData)
        }

        override fun onLoadCanceled(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
        ) {
            // A cancelled load moved real bytes in real time (a seek, a rung change); the
            // sample is valid. Load ERRORS are not fed — a stalled connection reports a
            // tiny duration and would look like a spectacular speed.
            feedSample(loadEventInfo, mediaLoadData)
        }

        private fun feedSample(loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
            if (mediaLoadData.trackType !in MEASURABLE_TRACK_TYPES) return
            store.autoQuality.push(
                loadEventInfo.bytesLoaded,
                loadEventInfo.loadDurationMs,
                SystemClock.elapsedRealtime(),
            )
            beaconRecorder.noteLoadSample(loadEventInfo.bytesLoaded, loadEventInfo.loadDurationMs)
        }
    }

    private fun startAutoQualityTicker() {
        scope.launch {
            while (true) {
                delay(AUTO_QUALITY_TICK_MS)
                // Buffering yield: re-publish from the live player
                // (catches any missed listener edge) and wake
                // queued downloads once a stall outlives the cap.
                publishBufferingYield()
                if (PlaybackBufferingGate.consumeCapExpiryWake()) {
                    SharedDownloadGate.wakeAll()
                }
                evaluateAutoQuality()
                // The mid-play stall watchdog rides the same 2 s tick: a
                // thirty-second threshold does not need a faster clock.
                evaluateMidPlayStall()
                // b3745: next-episode head preload on the service tick —
                // background audio keeps preloading after the screen/VM go.
                evaluateNextPreload()
                evaluatePendingSeed()
            }
        }
    }

    /**
     * Feed the offline cache the playhead, from the one place that is alive for the whole of
     * playback.
     *
     * This is the pump the brief's `onPlayheadAdvanced` hook runs on. The engine's entry point looks
     * a task up by the key of the address being watched and returns when nothing answers, so a
     * progressing playhead only extends retention if SOMETHING is publishing it — and until now the
     * only publisher was the player screen's 200 ms UI ticker, which stops the moment the viewer
     * leaves the screen. Backgrounding a title to keep listening is the normal way this app is used,
     * so the cache was being fed while the poster was on screen and never again. The service owns the
     * player, so the service owns the position.
     *
     * Five seconds, and only on a move: [CacheCoordinator.onPlayheadAdvanced] answers a single
     * bounded pass and then parks until the byte it is shown advances further, so a faster feed
     * buys nothing but [com.raddstream.app.data.cache.CacheTaskDao] lookups — five a second at the
     * old cadence, for a window measured in tens of megabytes.
     */
    private fun startPlayheadPump() {
        scope.launch {
            var lastReportedMs = -1L
            while (true) {
                delay(PLAYHEAD_PUMP_MS)
                val exo = player ?: continue
                // A paused player has no forward edge to anticipate; a seek still moves the
                // position, and that is reported on the next tick exactly like playback does.
                if (!exo.isPlaying) continue
                val duration = if (exo.duration > 0L) exo.duration else exo.contentDuration
                if (duration <= 0L) continue
                val position = exo.currentPosition.coerceAtLeast(0L)
                if (position == lastReportedMs) continue
                lastReportedMs = position
                store.reportPlayhead(store.activeRendition()?.playback?.playUrl, position, duration)
            }
        }
    }

    /**
     * Watching is not keeping, and this says nothing either way. It creates the one opportunistic
     * row the playhead pump above needs in order to have anything to extend: the engine's playhead
     * entry point resolves a task by the watched address and no-ops when there is none, so a
     * preview that is never seeded leaves the whole ahead-of-playback path dead on arrival.
     *
     * Silent by contract. A preview nobody asked for must not be able to produce a gate, a spinner,
     * a toast, a Downloads row it cannot fill, or an evicted copy it did not want — [CacheEngineHolder]
     * gives the engine every one of those refusals, and none of them belongs on screen.
     */
    private fun seedPreviewFor(rendition: PlaybackRendition?) {
        val playback = rendition?.playback ?: return
        if (playback.playUrl.isNullOrBlank()) return
        if (playback.streamId.isNullOrBlank()) return
        if (CacheEngineHolder.engine == null) return
        // Perf: park it until the gate opens instead of seeding
        // beside the first-frame fetch. A seek reload keeps its
        // first frame, so it only waits for buffer ahead again.
        pendingSeedRendition = rendition
        evaluatePendingSeed()
    }

    // Fires the parked seed once, when the gate opens. Called on
    // the first frame and on the 2 s ticker; every other state
    // (buffering, paused, a load that replaced this one)
    // simply leaves it parked or already cleared.
    private fun evaluatePendingSeed() {
        val rendition = pendingSeedRendition ?: return
        val exo = player ?: return
        val positionMs = runCatching { exo.currentPosition }.getOrDefault(0L)
            .coerceAtLeast(0L)
        val bufferedMs = runCatching { exo.bufferedPosition }.getOrDefault(0L)
        val durationMs = runCatching { exo.duration }.getOrDefault(0L)
        if (!seedPreviewGateOpen(
                firstFrameSeen = firstFrameSeen,
                isPlaying = exo.isPlaying,
                playbackReady = exo.playbackState == Player.STATE_READY,
                positionMs = positionMs,
                bufferedPositionMs = bufferedMs,
                durationMs = durationMs,
            )
        ) return
        pendingSeedRendition = null
        val playback = rendition.playback
        val url = playback.playUrl?.takeIf { it.isNotBlank() } ?: return
        val handle = playback.streamId?.takeIf { it.isNotBlank() } ?: return
        val engine = CacheEngineHolder.engine ?: return
        scope.launch {
            try {
                engine.seedPreview(
                    PreviewRequest(
                        key = CacheSessionKey(renditionKey = handle, url = url),
                        url = url,
                        expectedTotalBytes = rendition.print.sizeBytes.takeIf { it > 0L },
                        resumable = playback.resumable || playback.acceptsRanges == true,
                        printLabel = rendition.displayLabel(),
                        // DL-4 (7 Dec 2026): the playing title rides
                        // along. titleHint is set in handleLoad
                        // before any load reaches this line; its
                        // Brand.name default is the app name, never
                        // a title, so it stays blank and the row
                        // falls back honestly.
                        title = titleHint.takeIf { it.isNotBlank() && it != Brand.name }.orEmpty(),
                        // Seed ahead of where playback actually is
                        // when the gate opens, never behind the
                        // resume guard this load still owes.
                        startPositionMs = maxOf(resumeGuardMs, positionMs),
                        durationMs = durationMs.takeIf { it > 0L } ?: 0L,
                    ),
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The stream plays exactly as it would have. A
                // preview is the only kind of cache work that can
                // fail without the viewer ever having a right to
                // know.
            }
        }
    }

    /**
     * One Auto decision per [AUTO_QUALITY_TICK_MS]. Only ever while the viewer is actually
     * watching: while paused or buffering nothing is being fed, so nothing is known, and a
     * switch would be a guess.
     */
    private val servicePreloadedHandles = mutableSetOf<String>()
    private val servicePreloadFailedEarly = mutableSetOf<String>()

    private fun evaluateNextPreload() {
        val handle = store.nextPreloadHandle ?: return
        if (handle in servicePreloadedHandles) return
        val exo = player ?: return
        // Lane 9: never steal current bandwidth — no seed while the
        // playing episode buffers or sits paused.
        if (exo.playbackState != Player.STATE_READY || !exo.isPlaying) return
        val active = store.activeRendition() ?: return
        // Local/live guard: nothing to preload for a file or a channel.
        if (active.playback.streamId == "local") return
        // Owner 04:20 PKT: mobile net preloads the next head too —
        // firstSeed small window only, and the healthy-buffer guard
        // below still means it never steals current playback.
        val duration = exo.duration
        if (duration <= 0L) return
        val position = exo.currentPosition.coerceAtLeast(0L)
        val threshold = if (handle in servicePreloadFailedEarly) 85L else 50L
        if (position * 100L < duration * threshold) return
        // Never steal current bandwidth: seed only while actually
        // playing with a healthy buffer ahead (near the end the whole
        // remainder is the buffer, so a short tail still seeds).
        if (!exo.isPlaying || exo.playbackState != Player.STATE_READY) return
        val bufferedAheadMs = exo.bufferedPosition - position
        if (bufferedAheadMs < 15_000L && duration - position > 20_000L) return
        val url = streamUrlForHandle(active.playback.playUrl, handle, replaceQuality = true) ?: return
        val engine = CacheEngineHolder.engine ?: return
        // Already-downloaded / downloading successor (30 Dec
        // 2026): never re-seed bytes the phone holds or is
        // fetching. READY latches done; in-flight just waits —
        // a later tick seeds only if that download failed.
        when (nextPreloadDownloadCover(handle)) {
            PreloadDownloadCover.READY -> {
                servicePreloadedHandles.add(handle)
                return
            }
            PreloadDownloadCover.IN_FLIGHT -> return
            PreloadDownloadCover.NONE -> Unit
        }
        // Lane 8: VM may already be seeding this head — never twice.
        if (!store.claimNextPreload(handle)) return
        servicePreloadedHandles.add(handle)
        val startedAtMs = System.currentTimeMillis()
        Log.i(
            "NextPreload",
            "start pct=" + (position * 100L / duration) +
                " bufferedAheadMs=" + bufferedAheadMs,
        )
        scope.launch {
            try {
                engine.seedPreview(
                    PreviewRequest(
                        key = CacheSessionKey(renditionKey = handle, url = url),
                        url = url,
                        expectedTotalBytes = null,
                        resumable = true,
                        // Lane 9: small seed only (8 MiB Wi-Fi, not
                        // 40 MiB); mobile cap enforced at 256 KiB.
                        firstSeed = true,
                        seedBytesCap = if (ConnectivityProbe
                                .isMetered(applicationContext))
                            256L * 1024 else null,
                        printLabel = "Next episode",
                        title = store.nextPreloadTitle,
                    ),
                )
                Log.i(
                    "NextPreload",
                    "done ms=" + (System.currentTimeMillis() - startedAtMs),
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Log.i(
                    "NextPreload",
                    "failed ms=" + (System.currentTimeMillis() - startedAtMs),
                )
                // Retry at 85% if this was the 50% attempt; the shared
                // claim is released either way so the VM can retry too.
                store.releaseNextPreloadClaim(handle)
                if (threshold == 50L) {
                    servicePreloadedHandles.remove(handle)
                    servicePreloadFailedEarly.add(handle)
                }
            }
        }
    }

    private fun evaluateAutoQuality() {
        val director = store.autoQuality
        if (!director.isEnabled()) return
        val exo = player ?: return
        if (exo.playbackState != Player.STATE_READY || !exo.isPlaying) return
        val bundle = store.bundle.value ?: return
        val index = store.activeRenditionIndex.value
        val active = bundle.renditions.getOrNull(index) ?: return
        lastKnownPositionMs = runCatching { exo.currentPosition }
            .getOrDefault(lastKnownPositionMs).coerceAtLeast(0L)
        // Re-sync with reality first: a silent hop or a rank failover may have moved the rung.
        // A2: after an in-manifest Auto move the rendition still names the old rung — the
        // pin, not the print, says what is playing — so the pin wins the re-sync.
        director.markPlaying(inManifestBand ?: bandOfRendition(active))
        val from = director.currentBand
        // Stall step-down (auto default, 8 Dec 2026): repeated stalls drop
        // one rung and set a session ceiling, so Auto never climbs back
        // above it this title. The stall is fresher evidence than the
        // throughput estimate, so it is checked before the switcher's pick.
        val stallTarget = director.stallStepDownTarget()
        if (stallTarget != null && stallTarget != from) {
            switchRungTo(bundle, index, active, stallTarget, from, reason = "repeated stalls")
            return
        }
        // A4 — fallback sample: a fully-buffered progressive file loads
        // nothing, so no load sample arrived in the last tick and the
        // director's picture freezes. Feed the bandwidth meter's own
        // estimate as a FALLBACK sample. The director refuses it while a
        // real load sample arrived recently, so a real sample always takes
        // precedence; and the switcher's own thresholds still govern any
        // move — a healthy estimate holds the rung, only an estimate below
        // the current rung's needs steps it down. The stall watchdog owns
        // no-progress failover; this feeds the Auto director only.
        val meterEstimate = lastMeterEstimateBps
        if (meterEstimate > 0L) {
            director.pushFallbackEstimate(
                meterEstimate,
                SystemClock.elapsedRealtime(),
                AUTO_QUALITY_TICK_MS,
            )
        }
        val target = director.targetBand() ?: return
        if (target == from) return
        switchRungTo(bundle, index, active, target, from)
    }

    /** 1 s frame-freeze tick: the 4 s threshold must be real, not 2 s-ticker rounded. */
    private fun startFrameFreezeTicker() {
        scope.launch {
            while (true) {
                delay(1_000L)
                evaluateFrameFreeze()
            }
        }
    }

    /**
     * Chor frozen frame ladder. NOT gated on firstFrameSeen: a copy
     * whose audio/clock advances while no frame ever renders is the
     * exact escape the old voice-without-video gate allowed.
     * Decoded-frame metadata never clears a pre-first-frame freeze
     * (it fires into a stale surface); only onRenderedFirstFrame
     * does. Steps, once each per load, same copy/position until the
     * hop: surface rebind -> software/extension decoder rebuild
     * (panel flag, absent = ON) -> copy hop (same band next recipe
     * first — manual Exact keeps its band; lower rescue only after
     * same-band copies are spent, the Smooth/Auto walk).
     */
    private fun evaluateFrameFreeze() {
        if (frameFreezeHopSpent) return
        if (pendingHopJob?.isActive == true) return
        val exo = player ?: return
        val bundle = store.bundle.value ?: return
        val active = store.activeRendition() ?: return
        val nowMs = SystemClock.elapsedRealtime()
        val positionMs = runCatching { exo.currentPosition }
            .getOrDefault(lastKnownPositionMs).coerceAtLeast(0L)
        val trackGroups = exo.currentTracks.groups
        val videoExpected = !StartDeadline.knownAudioOnly(
            trackGroupCount = trackGroups.size,
            hasVideoGroup = trackGroups.any { it.type == C.TRACK_TYPE_VIDEO },
            videoDisabledByUser = exo.trackSelectionParameters
                .disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
        )
        val screenOn = getSystemService(PowerManager::class.java)
            ?.isInteractive ?: true
        val surfaceVisible = PipModeState.inPip.value ||
            AppForegroundState.foreground.value
        if (!videoExpected || !screenOn || !surfaceVisible) {
            lastVideoFrameAtMs = nowMs
        }
        val action = frameFreezeWatchdog.evaluate(
            playbackReady = exo.playbackState == Player.STATE_READY,
            playing = exo.isPlaying,
            positionMs = positionMs,
            firstFrameSeen = firstFrameSeen,
            lastFrameMetadataAtMs = lastVideoFrameAtMs,
            nowMs = nowMs,
            videoExpected = videoExpected,
            appForeground = surfaceVisible,
            screenOn = screenOn,
            videoSurfaceExpected = surfaceVisible,
            decoderFallbackEnabled = store.frameFreezeDecoderFallbackEnabled,
        )
        if (action == FrameFreezeAction.NONE) return
        lastKnownPositionMs = positionMs
        resumeGuardMs = maxOf(resumeGuardMs, positionMs)
        val summary = "Voice playing, video frame frozen"
        when (action) {
            FrameFreezeAction.REBIND_SURFACE -> {
                store.appendFailover(listOf(FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    summary, "rebinding video surface once, same copy/position",
                )))
                store.requestSurfaceRebind()
            }
            FrameFreezeAction.REBUILD_DECODER -> {
                store.appendFailover(listOf(FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    summary,
                    "rebuilding with software/extension decoder, same copy/position",
                )))
                // Extension (FFmpeg) renderer preference + software
                // MediaCodec selector; same rendition/position via
                // rebuildPlayer's guard. Preserve spent ladder stages
                // across the rebuild's reload so it cannot loop.
                preferFfmpegAudio = true
                frameFreezePreserveStageOnNextLoad = true
                pendingResumeMs = positionMs.takeIf { it > 0L }
                if (currentDecoderMode == DecoderMode.SOFTWARE) {
                    rebuildPlayer(
                        DecoderMode.SOFTWARE,
                        resumeOverrideMs = positionMs,
                        force = true,
                    )
                } else {
                    store.setDecoderMode(DecoderMode.SOFTWARE)
                }
                store.clearSettledBanner()
            }
            FrameFreezeAction.HOP_COPY -> {
                frameFreezeHopSpent = true
                // Beacon note: this copy failed to render; ranking
                // must learn it, not count a played/abandoned start.
                beaconRecorder.noteWatchdogTimeout()
                store.appendFailover(listOf(FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    summary,
                    "frame-freeze ladder spent — hopping copy, same band first",
                )))
                val isDownloadedLocal = active.playback.streamId == "local" ||
                    isLocalPlaybackUri(active.playback.playUrl)
                if (!isDownloadedLocal && !lastLoadedWasLocalCopy &&
                    tryRefusedBandFallback(bundle, summary, preferNextRecipe = true)
                ) return
                if (isDownloadedLocal &&
                    localStallReloadUsedFor != active.playback.playUrl
                ) {
                    localStallReloadUsedFor = active.playback.playUrl
                    val index = store.activeRenditionIndex.value
                    if (index in bundle.renditions.indices) {
                        pendingResumeMs = positionMs.takeIf { it > 0L }
                        pendingPlayWhenReady = exo.playWhenReady
                        loadRendition(bundle, index, isSeekReload = true)
                        return
                    }
                }
                val handoff = FailoverDecision.Handoff(
                    HandoffWhy.STALLED,
                    "Video frame frozen on this copy — audio playing, no picture",
                    FailoverRecord(
                        active.rank, active.releaseId, active.displayLabel(),
                        summary, "waiting for viewer choice",
                    ),
                )
                reportMidPlaybackStall(handoff, summary)
                applyDecision(bundle, handoff, preservePositionMs = positionMs)
            }
            FrameFreezeAction.NONE -> Unit
        }
    }

    /**
     * The mid-play stall watchdog (9 Dec 2026, AirFlix §3 parity): after
     * the first frame, thirty seconds with no playhead advance while the
     * player is playing or buffering, and the source is failed over
     * through the same machine a player error uses — a silent hop to a
     * backup, then the next rank — at the preserved position. It never
     * fires during the start (the start watchdog owns that), during a
     * user pause ([playWhenReady] is false), during a seek (the playhead
     * jump restarts the clock, and the watchdog's own grace covers a seek
     * still in flight), or while a hop is already waiting out its
     * backoff. Three consecutive watchdog failovers with no progress
     * between them hand off as [HandoffWhy.STALLED] instead of a fourth
     * hop — the give-up card says playback stalled, plainly.
     *
     * The check rides the 2 s auto-quality ticker, not its own job: a
     * thirty-second threshold does not need a faster clock, and one ticker
     * is one fewer coroutine to leak. It runs whether or not Auto is
     * enabled — a stall is not an Auto decision.
     */
    private fun evaluateMidPlayStall() {
        // Before the first frame the start watchdog owns the wait, and a
        // hop already waiting out its backoff owns the next load.
        if (!firstFrameSeen) return
        if (pendingHopJob?.isActive == true) return
        val exo = player ?: return
        // A paused player is the viewer waiting, not a stall. IDLE and
        // ENDED are not playback at all. Paused wall-clock must not spend
        // the stall budget, so the watchdog is told both edges.
        if (!exo.playWhenReady) {
            midPlayWatchdog.notePaused(SystemClock.elapsedRealtime())
            return
        }
        midPlayWatchdog.noteResumed(SystemClock.elapsedRealtime())
        if (exo.playbackState != Player.STATE_READY && exo.playbackState != Player.STATE_BUFFERING) return
        val bundle = store.bundle.value ?: return
        val machine = failover ?: return
        val nowMs = SystemClock.elapsedRealtime()
        // Batch D: preserve the actual playhead, never the
        // historical maximum — a deliberate rewind then a stall
        // must resume where the viewer is, not where they were.
        val positionMs = runCatching { exo.currentPosition }
            .getOrDefault(lastKnownPositionMs).coerceAtLeast(0L)
        lastKnownPositionMs = positionMs
        midPlayWatchdog.noteProgress(positionMs, nowMs)
        if (midPlayWatchdog.consecutiveFailoverCount() == 0) {
            localStallReloadUsedFor = null
        }
        // Audio-only (viewer disabled video, or the copy has no
        // video group): no frame will ever render, so the stale
        // frame clock must not read as voice-without-video and
        // kill healthy audio ~4 s in. Same knownAudioOnly truth
        // the READY start exception uses; a video group with no
        // selected track still expects video and still freezes.
        // Refreshing the clock while audio-only also gives a
        // viewer who re-enables video the full freeze window to
        // land a frame instead of an instant failover.
        val trackGroups = exo.currentTracks.groups
        val videoExpected = !StartDeadline.knownAudioOnly(
            trackGroupCount = trackGroups.size,
            hasVideoGroup = trackGroups.any { group ->
                group.type == C.TRACK_TYPE_VIDEO
            },
            videoDisabledByUser = exo.trackSelectionParameters
                .disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO),
        )
        if (!videoExpected) lastVideoFrameAtMs = nowMs
        // Background gate: background / screen-off listening renders
        // no frames by design, so the stale frame clock there is
        // healthy audio, not a freeze. Feed the check the real
        // truth — screen on from PowerManager (no manager = assume
        // on, never silently disable the watchdog), and a surface
        // on screen while an activity is started (PiP included —
        // paused, not stopped) or PiP is active. Refreshing the
        // clock while gated off, same as audio-only above, gives
        // returning to the foreground the full freeze window to
        // land a frame instead of an instant failover. Only the
        // frame clock is gated: the playhead stall watchdog below
        // stays ungated, so a playhead that truly stops in the
        // background still fails over.
        val screenOn = getSystemService(PowerManager::class.java)
            ?.isInteractive ?: true
        val surfaceVisible = PipModeState.inPip.value ||
            AppForegroundState.foreground.value
        if (!screenOn || !surfaceVisible) lastVideoFrameAtMs = nowMs
        // No-Range skip in flight: the playhead reports the seek
        // target and does not move while the prefix downloads, which
        // the 12 s stall clock reads as a freeze. While bytes advance
        // inside the scaled deadline this is progress, not a stall;
        // a byte-stall or deadline expiry falls through to the
        // ordinary failover below.
        if (noRangeSkipDeadlineAtMs > 0L) {
            val bytesNow = mediaBytesTransferred.get()
            if (bytesNow - noRangeSkipLastAdvanceBytes >=
                NoRangeSeekPolicy.MIN_ADVANCE_BYTES
            ) {
                noRangeSkipLastAdvanceBytes = bytesNow
                noRangeSkipLastAdvanceAtMs = nowMs
            }
            if (NoRangeSeekPolicy.skipStillProgressing(
                    deadlineMs = noRangeSkipDeadlineMs,
                    elapsedMs = nowMs - noRangeSkipStartedAtMs,
                    msSinceByteAdvance = nowMs - noRangeSkipLastAdvanceAtMs,
                )
            ) {
                return
            }
            if (nowMs >= noRangeSkipDeadlineAtMs) {
                noRangeSkipDeadlineAtMs = 0L
                noRangeSkipDeadlineMs = 0L
            }
        }
        // Slow copy (Chor): stall-cycling with brief advances in
        // between never trips the no-progress watchdog above, and
        // manual Smooth/Exact never feeds the Auto stall counter.
        // Count buffering time itself; due = hop the next copy
        // through the same fallback below (Exact same-band only
        // via manualHoldBand, Smooth next copy then lower). Local
        // files keep their one-reload path, never a copy hop.
        // Frame freeze is the frame-freeze ladder's case now
        // (rebind -> decoder -> hop), never an instant hop here.
        val slowCopyDue = !lastLoadedWasLocalCopy && slowCopyTracker.noteTick(
            nowMs = nowMs,
            buffering = exo.playbackState == Player.STATE_BUFFERING,
            bufferedAheadMs = (exo.bufferedPosition - positionMs)
                .coerceAtLeast(0L),
        )
        if (!slowCopyDue && !midPlayWatchdog.isStalled(nowMs)) return
        resumeGuardMs = maxOf(resumeGuardMs, positionMs)
        // The clock restarts now, so the ticks between here and the hop's
        // load — up to 6.4 s of backoff — cannot fire a second failover
        // for the same stall.
        midPlayWatchdog.resetProgress()
        // Beacon truth: this copy froze mid-play. Without a note it
        // finalised as clean "played" (first frame seen, no error),
        // so ranking kept promoting a copy that stalls. Note before
        // the fallback load finalises the session. An early played
        // beacon may already have ridden -- played-then-froze is
        // both truths, same sid.
        beaconRecorder.noteError(
            com.raddstream.app.data.PlaybackBeaconErrors.TIMEOUT,
        )
        val active = store.activeRendition()
        val stallSummary = if (slowCopyDue) {
            "Copy too slow to sustain playback (repeated buffering)"
        } else {
            "No playback progress for ${MidPlayStallWatchdog.STALL_TIMEOUT_MS / 1_000} seconds"
        }
        if (!midPlayWatchdog.noteWatchdogFailover()) {
            // Three consecutive watchdog failovers with no progress
            // between them: stop hopping and hand the viewer the choice.
            val record = active?.let {
                FailoverRecord(
                    it.rank, it.releaseId, it.displayLabel(),
                    stallSummary, "stalled on every copy tried",
                )
            }
            val handoff = FailoverDecision.Handoff(
                HandoffWhy.STALLED,
                "Playback stalled — no progress for ${MidPlayStallWatchdog.STALL_TIMEOUT_MS / 1_000} s on every copy tried",
                record,
            )
            reportMidPlaybackStall(handoff, stallSummary)
            applyDecision(bundle, handoff, preservePositionMs = positionMs)
            return
        }
        // Batch D: a downloaded local file gets one same-file
        // reload at the actual position before the honest card.
        // No host/band/recipe fallback exists for it, and a
        // second stall in the same chain hands off below.
        val localUri = active?.playback?.playUrl
        val isDownloadedLocal = active?.playback?.streamId == "local" ||
            isLocalPlaybackUri(localUri)
        if (isDownloadedLocal && !localUri.isNullOrBlank() &&
            localStallReloadUsedFor != localUri
        ) {
            localStallReloadUsedFor = localUri
            val index = store.activeRenditionIndex.value
            if (index in bundle.renditions.indices) {
                pendingResumeMs = positionMs.takeIf { it > 0L }
                pendingPlayWhenReady = exo.playWhenReady
                store.appendFailover(listOf(FailoverRecord(
                    active.rank, active.releaseId, active.displayLabel(),
                    stallSummary, "local stall — reloading the same file once",
                )))
                loadRendition(bundle, index, isSeekReload = true)
                return
            }
        }
        // 3872: a stalled host hops to the next ranked recipe host at
        // the same quality/position automatically (owner order); only
        // when no host is left does the card offer the choice.
        if (!lastLoadedWasLocalCopy &&
            tryRefusedBandFallback(bundle, stallSummary, preferNextRecipe = true)
        ) return
        // No recipe host left: the error card offers Retry same copy /
        // manual quality / Next print at the preserved position.
        val handoff = FailoverDecision.Handoff(
            HandoffWhy.STALLED,
            "Playback stalled — no progress for ${MidPlayStallWatchdog.STALL_TIMEOUT_MS / 1_000} s on this copy",
            active?.let {
                FailoverRecord(it.rank, it.releaseId, it.displayLabel(), stallSummary, "waiting for viewer choice")
            },
        )
        reportMidPlaybackStall(handoff, stallSummary)
        applyDecision(bundle, handoff, preservePositionMs = positionMs)
    }

    /**
     * H4 R7, same rule as the player-error path: a rendition abandoned
     * AFTER the first frame died mid-play, and this record is the only way
     * the server learns the link is dead — it can never see a segment
     * fetch. A stall is unclassified, so it reports as "network": the
     * transport, never a strike.
     */
    private fun reportMidPlaybackStall(decision: FailoverDecision, summary: String) {
        val reportClass = midPlaybackReportClass(decision) ?: return
        store.activeRendition()?.playback?.streamId
            ?.takeIf { it.isNotBlank() }
            ?.let { handle ->
                store.recordMidPlaybackFailure(handle, reportClass, summary)
            }
    }

    /**
     * Move playback to another rung of the SAME staged ladder, keeping the position. This is
     * the rung-level sibling of [FailoverDecision.AdvanceBackup]: one handle of ours is
     * swapped for another on our own redirector by [streamUrlForHandle], so the address the
     * player gets is still ours, only now addressed to the band Auto chose.
     *
     * The failover plan is rebuilt from the updated rung list because its runner-ups belong
     * to the rung, not to the slot in the list — leaving the old plan in place would hop a
     * later error back to the rung we just left. If that rebuild does not land on the index
     * we are playing (a multi-rank bundle), the switch is refused rather than guessed.
     */
    private fun switchRungTo(
        bundle: PlaybackBundle,
        index: Int,
        active: PlaybackRendition,
        targetBand: String,
        fromBand: String?,
        reason: String? = null,
    ) {
        val director = store.autoQuality
        val rung = director.rungFor(targetBand) ?: return
        if (rung.streamId == active.playback.streamId) return
        // A2 (9 Dec 2026): the target band may already be inside the master now
        // playing — swapping handles then would pay a reload for a variant Media3
        // can switch to for free. Only Auto may take this path: the director is
        // disabled while a manual pick is active, so a hand-picked band always
        // keeps its handle swap below.
        // A master that does not carry the band falls through to the swap.
        if (director.isEnabled()) {
            val exo = player
            val targetHeight = InManifestVariant.heightForBand(targetBand)
            val override = if (exo != null && targetHeight != null) {
                InManifestVariant.overrideForHeight(exo.currentTracks, targetHeight)
            } else {
                null
            }
            if (override != null && exo != null) {
                applyInManifestVariant(exo, override, active, targetBand, fromBand, reason)
                return
            }
        }
        val newUrl = streamUrlForHandle(active.playback.playUrl, rung.streamId, qualityBand = targetBand, replaceQuality = true)
        if (newUrl == null) {
            director.markPlaying(fromBand)
            store.appendFailover(
                listOf(
                    FailoverRecord(
                        active.rank, active.releaseId, active.displayLabel(),
                        "auto wanted $targetBand", "skipped (no address of ours on that rung)",
                    ),
                ),
            )
            return
        }
        val swapped = active.retargetedToRung(rung, newUrl)
        val updated = bundle.copy(renditions = bundle.renditions.toMutableList().also { it[index] = swapped })
        val machine = FailoverStateMachine(updated.renditions, updated.failurePolicy)
        if (machine.selectInitial() != index) {
            director.markPlaying(fromBand)
            store.appendFailover(
                listOf(
                    FailoverRecord(
                        active.rank, active.releaseId, active.displayLabel(),
                        "auto wanted $targetBand", "skipped (failover plan is multi-rank)",
                    ),
                ),
            )
            return
        }
        failover = machine
        store.replaceRendition(index, swapped)
        store.setAutoBand(targetBand)
        // Hate-audit H9: Auto moved the band mid-title — say so once, briefly,
        // in the settled banner's own 5s transient. A hand-picked switch never
        // comes through here, so this only ever fires for Auto's own moves.
        store.announceQualityChange(targetBand)
        store.appendFailover(
            listOf(
                FailoverRecord(
                    swapped.rank, swapped.releaseId, swapped.displayLabel(),
                    reason ?: "measured ${formatBitrate(director.estimateBps)}",
                    reason?.let { "stepped down to $targetBand" }
                        ?: "auto moved ${fromBand ?: "the current rung"} → $targetBand",
                ),
            ),
        )
        // 3487: Auto / data-saver / gate-refusal downgrade before the
        // resume seek landed reloaded at the raw playhead (0:05) and
        // discarded the preserved 1:00 sitting in lastKnownPositionMs.
        pendingResumeMs = ResumeGuard.reloadStartMs(
            resumeGuardMs,
            lastKnownPositionMs,
            activePlayer()?.let {
                runCatching { it.currentPosition }.getOrDefault(0L)
            } ?: 0L,
        ).takeIf { it > 0 }
        loadRenditionOf(updated, swapped, countAsAttempt = false)
    }

    /**
     * A2 (9 Dec 2026): the in-manifest half of [switchRungTo] — pin the variant at the
     * target band inside the master already playing, with no reload. No handle is
     * swapped, so the rendition and the failover plan are left exactly as they are:
     * the plan's runner-ups still belong to the rung now playing, and a later error
     * hops from the same rung, not from a rung the move never left. The director and
     * the store are told the new band — [inManifestBand] is what keeps the next
     * tick's re-sync from reading the old rung off the untouched print.
     */
    private fun applyInManifestVariant(
        exo: Player,
        override: TrackSelectionOverride,
        active: PlaybackRendition,
        targetBand: String,
        fromBand: String?,
        reason: String?,
    ) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .addOverride(override)
            .build()
        inManifestPinnedGroup = override.mediaTrackGroup
        inManifestBand = targetBand
        val director = store.autoQuality
        director.markPlaying(targetBand)
        store.setAutoBand(targetBand)
        // The audit record names the band now playing, like the swap path's
        // swapped rendition does — the untouched print still names the old one.
        val moved = active.copy(print = active.print.copy(resolution = targetBand))
        // Hate-audit H9, same as the swap path: Auto moved the band mid-title.
        store.announceQualityChange(targetBand)
        store.appendFailover(
            listOf(
                FailoverRecord(
                    moved.rank, moved.releaseId, moved.displayLabel(),
                    reason ?: "measured ${formatBitrate(director.estimateBps)}",
                    reason?.let { "stepped down to $targetBand (same master, no reload)" }
                        ?: "auto moved ${fromBand ?: "the current rung"} → $targetBand (same master, no reload)",
                ),
            ),
        )
    }

    private fun formatBitrate(bps: Long): String = when {
        bps >= 1_000_000 -> "%.1f Mbps".format(bps / 1_000_000.0)
        bps >= 1_000 -> "%d kbps".format(bps / 1_000)
        else -> "$bps bps"
    }

    /**
     * P0-2: the first RENDERED frame — the only honest "started".
     * Disarms the start deadlines, closes the beacon start, and spends
     * any start error. READY alone does none of this any more.
     */
    private fun markFirstFrameRendered() {
        if (firstFrameSeen) return
        firstFrameSeen = true
        frameFreezeWatchdog.noteFrameProgress()
        lastVideoFrameAtMs = SystemClock.elapsedRealtime()
        // A rendered frame spends the recovery need, not the
        // stages: a later fresh play of the same file gets its
        // bounded stages back.
        store.activeRendition()?.playback?.playUrl?.let {
            localStartRecoveryStage.remove(it)
            soleCopyRecoveryUsedFor.remove(it)
            offlineSidecarFactory?.restoreSidecarsFor(it)
        }
        disarmStartWatchdog()
        beaconRecorder.noteFirstFrame()
        scheduleEarlyPlayedBeacon()
        beaconRecorder.noteBufferingEnded()
        store.autoQuality.noteBufferingEnded(SystemClock.elapsedRealtime())
        // Session 155: the start error (if any) is spent — a later
        // give-up must not report a stale start failure.
        store.clearStartError()
        // A fast start may already hold the buffer the seed gate
        // wants; do not make it wait for the next ticker tick.
        evaluatePendingSeed()
    }

    /**
     * Downloads/seed yield truth, from the live player: buffering
     * with play intent, on this phone (a stall fetches on the
     * TV — phone downloads owe it nothing). PlaybackService is the
     * gate's only writer; engines read it between chunks.
     */
    private fun publishBufferingYield() {
        val exo = player
        PlaybackBufferingGate.setBuffering(
            exo != null &&
                exo.playbackState == Player.STATE_BUFFERING && exo.playWhenReady,
        )
    }

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            markFirstFrameRendered()
        }

        // Device prober yield (design §5: "never compete with playback"):
        // the prober reads ProbePlaybackGate between probes and stops the
        // moment this is true. `isPlaying` is false while buffering, so
        // BUFFERING sets it too — a stall is exactly when the network is
        // busiest. IDLE / ENDED clear it; onDestroy clears it last.
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            ProbePlaybackGate.isPlaybackActive = isPlaying
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val now = SystemClock.elapsedRealtime()
            if (playWhenReady) midPlayWatchdog.noteResumed(now) else midPlayWatchdog.notePaused(now)
            publishBufferingYield()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            publishBufferingYield()
            when (playbackState) {
                Player.STATE_READY -> {
                    // P0-2: READY is NOT a rendered frame. A copy can sit
                    // READY on a black picture; the start watchdog stays
                    // armed until onRenderedFirstFrame. READY only closes
                    // an open rebuffer stall for beacon/director counts.
                    beaconRecorder.noteBufferingEnded()
                    store.autoQuality.noteBufferingEnded(SystemClock.elapsedRealtime())
                    // Audio-only (no video group, or viewer disabled
                    // video): no frame will ever render, so READY is
                    // honestly "started" here. A video group with no
                    // selected track is unsupported/failed video —
                    // audio playing over a frozen/black picture —
                    // never audio-only; faking a rendered frame for
                    // it disarmed the watchdog and hung forever.
                    // Empty track list proves nothing either.
                    val groups = activePlayer()?.currentTracks?.groups.orEmpty()
                    val knownAudioOnly = StartDeadline.knownAudioOnly(
                        trackGroupCount = groups.size,
                        hasVideoGroup = groups.any { group ->
                            group.type == C.TRACK_TYPE_VIDEO
                        },
                        videoDisabledByUser = activePlayer()
                            ?.trackSelectionParameters
                            ?.disabledTrackTypes
                            ?.contains(C.TRACK_TYPE_VIDEO) == true,
                    )
                    if (knownAudioOnly) {
                        markFirstFrameRendered()
                    }
                    // 3487: READY below the guard means the start seek
                    // did not land (progressive file playing from 0).
                    // Seek back to the guard when the media can seek;
                    // when it cannot, keep the guard for the next
                    // reload instead of spending it on a no-op. The
                    // guard clears only when the playhead reaches it.
                    val readyPlayer = activePlayer()
                    val readyPosition = readyPlayer?.let {
                        runCatching { it.currentPosition }.getOrDefault(0L)
                    } ?: 0L
                    var seekTarget = pendingResumeMs ?: resumeGuardMs.takeIf { it > 0L }
                    // Guard past the file end (inherited/wrong-title
                    // position, 3647 Ramparts at 2:35:34): restart
                    // this title at 0, never sit black at -0:00.
                    val readyDuration = readyPlayer?.let {
                        runCatching { it.duration }.getOrDefault(0L)
                    } ?: 0L
                    if (seekTarget != null && readyDuration > 0L &&
                        seekTarget >= readyDuration - 10_000L
                    ) { // end/shared seed: restart own title at 0 even if end seek landed
                        resumeGuardMs = 0L
                        lastKnownPositionMs = 0L
                        seekTarget = null
                        readyPlayer?.seekTo(0L)
                    }
                    if (seekTarget != null && readyPlayer != null &&
                        ResumeGuard.shouldSeekOnReady(
                            readyPosition, seekTarget,
                            // 3502: seekable flag lags on HLS;
                            // a seek on truly unseekable media is a
                            // no-op and the guard survives for the
                            // ViewModel ticker retry.
                            true,
                            // 28 Dec 2026: guard seek before the
                            // first frame or not at all — a READY
                            // after a shown picture never jumps it.
                            firstFrameRendered = firstFrameSeen,
                        )
                    ) {
                        readyPlayer.seekTo(seekTarget)
                    }
                    if (ResumeGuard.isSatisfied(readyPosition, resumeGuardMs)) {
                        resumeGuardMs = 0L
                    }
                    pendingResumeMs = null
                }

                Player.STATE_BUFFERING -> {
                    // Buffering after the first frame is a stall; buffering
                    // before it is the start, and the recorder ignores that.
                    beaconRecorder.noteBufferingStarted()
                    // Stall step-down: the director hears the same stall, so
                    // repeated stalls drop a rung. Before the first frame the
                    // gate above keeps it silent — a start is not a stall.
                    if (firstFrameSeen) {
                        store.autoQuality.noteBufferingStarted(SystemClock.elapsedRealtime())
                    }
                    ProbePlaybackGate.isPlaybackActive = true
                }

                Player.STATE_ENDED -> handleEnded()

                Player.STATE_IDLE -> {
                    ProbePlaybackGate.isPlaybackActive = false
                }

                else -> Unit
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                // 3487: a seek ADJUSTMENT is the player snapping our
                // start seek to a sync frame — or to 0 on an unseekable
                // print. It must not overwrite the preserved resume
                // (the next hop then preserved 0). An explicit SEEK is
                // the viewer's own hand and always wins.
                val explicitSeek = reason == Player.DISCONTINUITY_REASON_SEEK
                resumeGuardMs = ResumeGuard.guardAfterDiscontinuity(
                    resumeGuardMs, newPosition.positionMs, explicitSeek,
                )
                lastKnownPositionMs = if (resumeGuardMs > 0L) {
                    maxOf(lastKnownPositionMs, resumeGuardMs)
                } else {
                    newPosition.positionMs
                }
                // The mid-play stall watchdog: a seek in flight is not a
                // stall, and the landing restarts its clock.
                if (explicitSeek) {
                    midPlayWatchdog.noteSeek(SystemClock.elapsedRealtime())
                    slowCopyTracker.noteSeek(SystemClock.elapsedRealtime())
                }
                frameFreezeWatchdog.noteSeek()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // The beacon records the failure class now; the session itself
            // finalises as "failed" when the next load replaces it, or when
            // the service is destroyed — the failover machine may still hop,
            // and a hop is a new session, not the end of this one.
            beaconRecorder.noteError(beaconErrorCode(error), httpStatusOf(error))
            // Log before every early return (subtitle/no-bundle):
            // the raw Media3 code is logcat-only diagnosis and a
            // silent black start must never lose it.
            Log.d("PlaybackService", "player error: ${summarize(error)}")
            // Tracking A: a network failure while buffering is a buffer
            // failure; anything else (decode, renderer) is a playback error.
            // The split is the one the server's per-class report reads, and
            // the error itself — code, message, title — is never sent, only
            // the count. Counted before the early return below, because an
            // error with no bundle left is still an error the viewer saw.
            if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            ) {
                Telemetry.recordPlaybackBufferFailure()
            } else {
                Telemetry.recordPlaybackError()
            }
            // APP-13: the failed play joins the diagnostics timeline with
            // its timing (press-to-error via lastAttemptStartedMs) and the
            // same log-safe summary the Log.d below prints. Recorded before
            // the early returns below, for the same reason the counters are:
            // an error with no bundle left is still an error the viewer saw.
            val attemptDurationMs = lastAttemptStartedMs.takeIf { it > 0L }?.let {
                System.currentTimeMillis() - it
            }
            DiagnosticsBus.recordPlayback(
                severity = DiagnosticsSeverity.ERROR,
                summary = "Playback failed: ${summarize(error)}",
                title = titleHint,
                quality = store.activeRendition()?.displayLabel(),
                // Crash capture (28 Dec 2026): closed facts only —
                // error code/class, HTTP status, position — so the
                // Script runner `player` command can group every
                // player failure without a URL or raw message.
                detail = "player-error code=${error.errorCode} " +
                    "codeName=${error.errorCodeName} " +
                    "class=${PlaybackErrorClass.of(error.errorCode, httpStatusOf(error))} " +
                    "httpStatus=${httpStatusOf(error)} " +
                    "positionMs=${runCatching { activePlayer()?.currentPosition ?: 0L }.getOrDefault(0L)}",
                error = summarize(error),
                durationMs = attemptDurationMs,
                host = store.bundle.value?.recipePlan?.hostName()
                    ?: store.activeRendition()?.playback?.host,
            )
            // Chunk 2 (2026-11-29, D-GAP-1): the failed play also
            // aggregates by post, so the Problems view can rank the
            // posts that keep failing instead of only counting attempts.
            // The bundle's target id IS the staged post id
            // (PlayerViewModel.withStagedTarget stages it, kind
            // work/episode) — a play with no bundle left, or a zero id,
            // has no post to blame and records nothing here; the
            // per-attempt event above already captured it. A failover
            // hop that fails is its own hit: three dead hops for one
            // post are three failures for that post.
            // A `?.` chain stays nullable all the way down: the bundle
            // itself may be null, so the target id is nullable too even
            // though `PlayTarget.id` is a plain Int — the safe calls
            // below are required, not style.
            store.bundle.value?.target?.id?.takeIf { it > 0 }?.let { postId ->
                DiagnosticsBus.recordPostHealth(
                    postId = postId.toString(),
                    title = titleHint,
                    outcome = PostHealthOutcome.PLAYBACK_FAILED,
                    cause = summarize(error),
                )
            }
            val bundle = store.bundle.value ?: return
            lastKnownPositionMs = maxOf(lastKnownPositionMs, errorGetMs())
            // Tracks lane: a native subtitle leg failure must not
            // black-block or abandon the proven video — drop the leg
            // and reload the SAME copy once at the same position.
            // Only an error naming a staged subtitle URL qualifies;
            // video/audio failures fall through to failover below.
            if (LegFailurePolicy.shouldDropNativeSubtitles(
                    errorUriOf(error),
                    lastNativeSubtitleUrls,
                    nativeSubtitleLegDropped,
                )
            ) {
                nativeSubtitleLegDropped = true
                // The noted error was the subtitle leg's; the video
                // copy must not finalise as failed for it.
                beaconRecorder.clearError()
                val active = store.activeRendition()
                if (active != null) {
                    pendingResumeMs = lastKnownPositionMs
                    loadRenditionOf(
                        bundle, active,
                        countAsAttempt = false,
                        isLocalCopy = lastLoadedWasLocalCopy,
                        dropNativeSubtitles = true,
                    )
                    return
                }
            }
            // Downloaded file erroring before its first frame:
            // the bounded local recovery (drop merged legs,
            // then restart at 0) owns this, exactly as the
            // start watchdog's stuck-Loading path does. Only
            // the watchdog/rung timers called it before, so an
            // erroring local copy went straight to the
            // failover machine — one local rung, no host to
            // hop to — and gave up without ever trying the
            // file alone or from the start.
            if (!firstFrameSeen) {
                val active = store.activeRendition()
                if (active != null &&
                    tryLocalStartRecovery(bundle, active)
                ) return
            }
            val machine = failover ?: return
            // Session 121 (P-6): the raw ExoPlayer code is written to logcat here and
            // nowhere else — the failover machine translates it to human words before
            // any user-visible surface shows it, so diagnosis loses nothing.
            val rawSummary = summarize(error)
            // Session 155 (S2): whether a first frame has landed decides
            // the failover shape (see FailoverStateMachine.onFailure) and
            // whether this error is a start error. The exact Media3 error
            // is kept for the give-up report, because the device test
            // returns no logcat — without it the report only says the
            // start timed out, which is the symptom, not the cause.
            // P0-2: phase from the rendered flag — after an error the
            // state is IDLE, which used to read mid-play deaths as
            // start failures (and READY-black starts as mid-play).
            val beforeFirstFrame = StartDeadline.beforeFirstFrame(
                firstFrameSeen, player?.playbackState ?: Player.STATE_IDLE,
            )
            if (beforeFirstFrame) store.recordStartError(
                rawSummary, beaconErrorCode(error), httpStatusOf(error),
            )
            // Fallback lane: parse failure before first frame may
            // be poisoned cached bytes. Evict this URI from the
            // playback cache so silent fallback/retry reads
            // network, never the same poison again. Keeps in the
            // download store are never touched.
            if (PlaybackCache.shouldEvictPoison(
                    beaconErrorCode(error), beforeFirstFrame,
                    lastLoadedWasLocalCopy,
                )
            ) {
                player?.currentMediaItem?.localConfiguration?.uri?.let { uri ->
                    PlaybackCache.evictUri(applicationContext, uri)
                }
            }
            val gateRefusal = isGateRefusalError(error)
            // Session 158 (S5): a dead handle (404/403/410 from our own
            // redirector) is not a blip — the failover machine must hop,
            // never retry the same address. An upstream 429 joins it
            // (Inception, 11 Dec 2026, build 3395): a 429 with no
            // Retry-After is the file's own host refusing after our 302,
            // not our play bucket, so the move is a hop to another copy,
            // never a pause — and the mid-playback report then files it
            // as a dead handle, so the server demotes the link.
            val deadHandle = isDeadHandleError(error) || isUpstreamRateLimitedError(error)
            // 9 Dec 2026 (re-mint, G2): a 403/410 on a handle that already
            // played is an expired mint, not a dead handle — the mint's
            // window closed under playback, and the machine re-presses the
            // SAME handle for a fresh mint. A 403/410 before the first
            // frame stays a dead handle (hop, above): it never played, so
            // there is no mint to have expired. A kept copy cannot expire —
            // its bytes are already on this device — so it never re-mints.
            // 404 is not expiry: "no playable source for that handle" is
            // dead, whenever it answers.
            val expiredMidPlay = !beforeFirstFrame && isExpiredHandleError(error) &&
                !lastLoadedWasLocalCopy
            // Batch C (2026-11-14, 429-storm audit), refined 11 Dec 2026
            // (Inception): a 429 from our own redirector — Retry-After
            // present, see isRateLimitedError — means the per-IP play
            // bucket is full, and the machine must pause, never hop or
            // retry into the same refused bucket. A 429 without
            // Retry-After is upstream and never reaches this flag.
            val rateLimited = isRateLimitedError(error)
            // 3856: server/host refused this band (gate 402, dead
            // 403/404/410 — Mr and Mrs Grey 1080 vidout): automatically
            // retry next lower PROVEN band of same copy, then next
            // recipe, before any error card. Expired-mid-play keeps
            // its re-mint path (same copy, fresh mint) first.
            // 3864: timeout/network start failures also fall through
            // hosts/bands automatically, not only gate/dead-handle.
            // 3872: ANY host refusal (IO/parse/timeout, before OR after
            // the first frame) hops to the next ranked recipe host at
            // the same quality/position automatically — vidout ->
            // cineverse -> vidrift, no tap. Gate 402 keeps lower-band
            // first; expired-mid-play keeps same-recipe re-mint first
            // (its walk then falls through the other hosts); our own
            // 429 bucket and decode failures keep their own paths.
            val hostRefusal = shouldTryNextRecipeHost(
                error.errorCode, rateLimited, lastLoadedWasLocalCopy,
            )
            // Filesunny 403 hardening: a pre-first-frame 403 on a
            // server-minted/IP-bound stream URL re-mints the SAME
            // recipe at the minted band on-device, once, and loads
            // it immediately (applyMintedRecipe) — never discard
            // the winner into the next-host/band walk first.
            if (!gateRefusal && !rateLimited) {
                val active403 = store.activeRendition()
                val handle403 = active403?.playback?.streamId
                    ?.takeIf { it.isNotBlank() }
                val plan403 = handle403?.let { store.peekRecipePlan(it) }
                    ?: bundle.recipePlan
                val recipe403 = plan403?.remintRecipe()?.recipeId
                val remintKey = handle403 + "|" + recipe403
                if (handle403 != null && shouldRemintSameRecipeOn403or409(
                        httpStatusOf(error), beforeFirstFrame,
                        lastLoadedWasLocalCopy,
                        remintKey in sameRecipeRemintUsed, plan403,
                    )
                ) {
                    sameRecipeRemintUsed += remintKey
                    val remintPlan = plan403!!.copy(
                        band = plan403.mintedBand() ?: plan403.band,
                        mintedRecipeId = recipe403,
                        recommendedRecipeId = recipe403,
                    )
                    store.appendFailover(listOf(FailoverRecord(
                        active403.rank, active403.releaseId,
                        active403.displayLabel(), rawSummary,
                        "403/409 before first frame — re-minting same recipe " +
                            (remintPlan.band ?: ""),
                    )))
                    disarmStartWatchdog()
                    store.clearGaveUp()
                    store.requestRecipeRemint(
                        remintPlan, store.activeRenditionIndex.value,
                        lastKnownPositionMs,
                    )
                    return
                }
            }
            if ((gateRefusal || hostRefusal) && !expiredMidPlay && !lastLoadedWasLocalCopy) {
                if (tryRefusedBandFallback(
                        bundle, rawSummary,
                        preferNextRecipe = hostRefusal && !gateRefusal,
                        // Gate 402 only: premium band refused, the
                        // free band below is the honest walk (Grey).
                        allowLowerBand = gateRefusal,
                    )) return
            }
            // Session 159 (S5): the attempt that just failed may have been
            // the kept copy, not the live link — the machine's RetrySame
            // then loads the redirector, not the failed copy.
            // MX idea #1 (2026-11-18): a decode failure is a decoder problem,
            // not a dead copy. The machine retries the same rendition once
            // with the software decoder before hopping — but only when the
            // FFmpeg library is actually there (FfmpegSupport answers false
            // on a build without the AAR and on an ABI it did not ship).
            // Lane8b: HEVC-unsupported / init / exceeds-capability
            // codes are decoder failures too (see isDecoderFailure).
            val isDecodingFailed = isDecoderFailure(error.errorCode)
            if (isDecodingFailed) {
                // Unsupported format: light codec-pack check, setup in
                // background if missing/old/corrupt. App stays usable;
                // failover below still hops to another copy.
                // Scope B: the check is file I/O (panel config,
                // markers, library stats) and its answer was never
                // read here, so it runs on the codec IO dispatcher
                // instead of this player-error (main) thread.
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        com.raddstream.app.work.CodecPackWorker
                            .checkBeforeUnsupportedOn(
                                applicationContext,
                                FfmpegSupport.isSoftwareAudioAvailable)
                    }
                }
            }
            val decision = machine.onFailure(
                rawSummary,
                isExpiry = expiredMidPlay,
                isGateRefusal = gateRefusal,
                beforeFirstFrame = beforeFirstFrame,
                isDeadHandle = deadHandle,
                isRateLimited = rateLimited,
                isLocalCopyAttempt = lastLoadedWasLocalCopy,
                isDecodingFailed = isDecodingFailed,
                isSoftwareDecoderAvailable = FfmpegSupport.isSoftwareAudioAvailable,
                currentDecoderMode = currentDecoderMode,
            )
            // H4 R7: a rendition abandoned AFTER the first frame died mid-play — the server
            // can never see a segment fetch (the 302 hands the player straight to the host),
            // so this record is the only way it learns the link is dead. The ViewModel
            // reports it once (best-effort) from the store slot; the hop itself still
            // proceeds below. Before the first frame this is a start failure, which the
            // ViewModel's deadline path already reports — never report the same death twice.
            if (!beforeFirstFrame) {
                val reportClass = midPlaybackReportClass(
                    decision,
                    isDeadHandle = deadHandle,
                    // An expired mint's 403/410 also reads as a dead
                    // handle; the expiry flag keeps a spent-re-mint
                    // advance from striking a live source.
                    isExpiry = expiredMidPlay,
                    isGateRefusal = gateRefusal,
                    isRateLimited = rateLimited,
                    isDecodingFailed = isDecodingFailed,
                )
                if (reportClass != null) {
                    store.activeRendition()?.playback?.streamId
                        ?.takeIf { it.isNotBlank() }
                        ?.let { handle ->
                            store.recordMidPlaybackFailure(handle, reportClass, rawSummary)
                        }
                }
            }
            // Owner lock: after the first frame, a hop to another
            // copy/print is the viewer's choice on the error card,
            // never automatic. Same-copy retry/re-mint/decoder
            // recovery keeps the locked copy and still runs.
            val lockedDecision = if (
                !beforeFirstFrame &&
                (decision is FailoverDecision.Advance || decision is FailoverDecision.AdvanceBackup)
            ) {
                FailoverDecision.Handoff(
                    HandoffWhy.STALLED,
                    "Playback paused. Please try again, or choose another quality.",
                    null,
                )
            } else {
                decision
            }
            applyDecision(bundle, lockedDecision, preservePositionMs = lastKnownPositionMs)
        }

        private fun errorGetMs(): Long = runCatching { activePlayer()?.currentPosition ?: 0L }.getOrDefault(0L)

        private fun summarize(e: PlaybackException): String {
            val causeName = e.errorCodeName
            // Lane 6 (23 Dec 2026): scrub the minted address out of the
            // message BEFORE truncating — this summary goes to logcat,
            // diagnostics and the give-up report, and a 90-char cut of a
            // signed URL still leaked its host.
            val detail = scrubPlayerErrorDetail(
                e.message?.substringBefore('\n').orEmpty(),
            ).take(90)
            // Lane B: closed class + HTTP status lead the summary, so
            // diagnostics (version tap) and the server link report name
            // the failure shape without any URL/host/title.
            val diagnostic = PlaybackErrorClass.diagnosticLine(
                PlaybackErrorClass.of(e.errorCode, httpStatusOf(e)),
                httpStatusOf(e),
            )
            return "$diagnostic $causeName $detail".trim()
        }
    }

    /** MX-style auto-advance across coverage types (in-file part 1; cross-file via store). */
    /** Deep-audit 26 Dec: flush sub-threshold streamed bytes at session end,
     * as DataUsageTracker documents. Best-effort: never blocks playback. */
    private fun flushDataUsage() {
        runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                DataUsageEntryPoint::class.java,
            ).dataUsageTracker().flush()
        }
    }

    private fun handleEnded() {
        pendingSeedRendition = null
        runCatching { flushDataUsage() }
        val bundle = store.bundle.value ?: return
        val active = store.activeRendition() ?: return
        // Black-then-Next guard (14 Dec 2026, Ramparts S1E1): ENDED
        // before a first frame is a broken copy, not a finished
        // episode. Failover it as a failed start (guard preserved)
        // instead of offering the next episode over a black screen.
        if (!firstFrameSeen) {
            // Beacon truth: ended with no frame = failed start
            // (truncated/empty copy), not "abandoned". Note before
            // any fallback load finalises the session.
            beaconRecorder.noteError(
                com.raddstream.app.data.PlaybackBeaconErrors.PARSE,
            )
            // 3872: ended-before-frame is a refused copy — next host first.
            if (!lastLoadedWasLocalCopy &&
                tryRefusedBandFallback(bundle, "ended before first frame", preferNextRecipe = true)
            ) return
            val machine = failover ?: return
            val decision = machine.onFailure(
                "ended before first frame",
                beforeFirstFrame = true,
            )
            applyDecision(
                bundle, decision,
                preservePositionMs = ResumeGuard.reloadStartMs(
                    resumeGuardMs, lastKnownPositionMs, pendingResumeMs ?: 0L,
                ),
            )
            return
        }
        // An in-file seek belongs to the local player carrying
        // playback; a next-episode load lands through [loadRenditionOf].
        val exo = activePlayer() ?: return
        val action = EpisodeProgression.computeNext(
            bundle = bundle,
            rendition = active,
            learned = store.learnedOffsets,
            positionMs = exo.currentPosition,
            durationMs = maxOf(exo.duration, 0L),
        )
        when (action) {
            is NextEpisodeAction.InFileSeek -> {
                // Premium pack guard: episode end must not auto-seek
                // a free viewer into a locked episode inside the
                // same file. Hand it to the VM as a next-bundle
                // request instead — the Next button then answers
                // with the premium message. A downloaded pack is
                // the viewer's own file and stays open.
                val packSeason = active.coverage.season.takeIf { it > 0 }
                    ?: bundle.target.season
                val isLocalPack = active.playback.streamId == "local"
                if (!isLocalPack &&
                    store.premiumEpisodeLocked(packSeason, action.nextEpisode)) {
                    runCatching { beaconRecorder.finishCurrent()?.let { recordBeacon(it) } }
                    store.awaitNextEpisode(
                        NextEpisodeAction.NextBundleRequest(
                            workKey = bundle.target.workKey,
                            postId = bundle.target.id.takeIf { it > 0 },
                            season = packSeason,
                            nextEpisode = action.nextEpisode,
                            episodeId = null,
                        ),
                    )
                    return
                }
                // Same file, new episode identity: retarget bundle + staged
                // scopes while preserving the active rendition. Without this
                // title/resume/Next stayed scoped to the episode that ended.
                val season = active.coverage.season.takeIf { it > 0 } ?: bundle.target.season
                store.retargetBundleEpisode(season, action.nextEpisode)
                pendingResumeMs = action.positionMs
                resumeGuardMs = action.positionMs.coerceAtLeast(0L)
                lastKnownPositionMs = action.positionMs.coerceAtLeast(0L)
                val seekDur = exo.duration.takeIf { it > 0L }
                exo.seekTo(
                    action.positionMs.coerceAtLeast(0L).let { raw ->
                        if (seekDur != null) raw.coerceAtMost(seekDur) else raw
                    },
                )
                exo.playWhenReady = true
            }

            is NextEpisodeAction.NextBundleRequest,
            is NextEpisodeAction.CalibrationNeeded,
            -> {
                // The bundle ends here; the next episode is a new load with
                // a new beacon. This session played: a first frame landed.
                runCatching { beaconRecorder.finishCurrent()?.let { recordBeacon(it) } }
                store.awaitNextEpisode(action)
            }

            NextEpisodeAction.StopHere, NextEpisodeAction.Unknown -> {
                // Finished: the end position is not a resume point. Clear
                // guard/pending so reopening this title cannot seek to END.
                resumeGuardMs = 0L
                pendingResumeMs = null
                lastKnownPositionMs = 0L
                beaconRecorder.finishCurrent()?.let { recordBeacon(it) }
            }
        }
    }

    /**
     * Viewer closed the video (31 Dec 2026): stop AND clear the
     * media items, drop the foreground media notification, and
     * stop the service. Pause/stop alone left a READY item in the
     * session, so the notification kept showing a ready/running
     * video after the player was gone. Position was banked by
     * the ViewModel before posting the close, so clearing here
     * loses no resume point. A later Play rebinds a fresh
     * controller and the service restarts on demand.
     */
    private fun closePlayback() {
        disarmStartWatchdog()
        cancelPendingHop()
        runCatching { beaconRecorder.finishCurrent()?.let { recordBeacon(it) } }
        val exo = player
        runCatching { exo?.pause() }
        runCatching { exo?.stop() }
        runCatching { exo?.clearMediaItems() }
        ProbePlaybackGate.isPlaybackActive = false
        PlaybackBufferingGate.setBuffering(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            // Task swiped away while paused/empty: same close —
            // no ready/running notification may outlive the app.
            closePlayback()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        pendingSeedRendition = null
        flushDataUsage()
        // The session ends with the service: played if a frame landed,
        // failed if an error was recorded, abandoned otherwise. Anything
        // still pending rides the next progress write from the store.
        beaconRecorder.finishCurrent()?.let { recordBeacon(it) }
        cancelPendingHop()
        scope.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { listener ->
                getSystemService(PowerManager::class.java)?.removeThermalStatusListener(listener)
            }
            thermalListener = null
        }
        // The session player is the local player itself.
        runCatching { localPlayer?.release() }
        runCatching { mediaSession?.release() }
        mediaSession = null
        player = null
        localPlayer = null
        // The prober's yield gate dies with the service: a dead player
        // must never keep the prober parked.
        ProbePlaybackGate.isPlaybackActive = false
        // Same for the downloads buffering-yield gate.
        PlaybackBufferingGate.setBuffering(false)
        super.onDestroy()
    }

    companion object {
        /** MX default double-tap / seek button increment. */
        const val MX_SKIP_MS = 10_000L

        /**
         * How often Auto is allowed to move a rung. Comfortably longer than the switcher's
         * own smoothing window matters (a step down still needs five confirmed samples), and
         * short enough that a viewer on a dying link is off the too-high rung within a
         * re-buffer rather than within a scene.
         */
        const val AUTO_QUALITY_TICK_MS = 2_000L

        /**
         * How often the service offers the playhead to the offline cache. Longer than the UI's own
         * 200 ms clock on purpose: the engine answers one bounded pass per advance and then parks,
         * so anything faster is a database lookup per frame for a window that is tens of megabytes
         * wide. Five seconds is short enough that a viewer who seeks onto unbuffered ground has an
         * ahead-pass running before the player has re-buffered twice.
         */
        const val PLAYHEAD_PUMP_MS = 5_000L

        /** Loads worth measuring: media bytes. Subtitles and metadata would dilute the rate. */
        val MEASURABLE_TRACK_TYPES = setOf(C.TRACK_TYPE_DEFAULT, C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO)
    }
}

/** Hilt entry point: PlaybackService resolves download sidecars by local URI. */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface DeviceDownloadsEntryPoint {
    fun deviceDownloadsRepository(): DeviceDownloadsRepository
}
