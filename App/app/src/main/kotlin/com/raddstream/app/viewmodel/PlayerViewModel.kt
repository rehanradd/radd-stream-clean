package com.raddstream.app.viewmodel

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.text.CueGroup
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.compose.ui.geometry.Offset
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.ResumeIdentityPurge
import com.raddstream.app.player.AbRepeat
import com.raddstream.app.player.seekResetForNewEpisode
import com.raddstream.app.player.trackModesResetForNewEpisode
import com.raddstream.app.player.ResumeIdentity
import com.raddstream.app.player.SeekArm
import com.raddstream.app.player.SeekPath
import com.raddstream.app.player.bufferAheadMs
import com.raddstream.app.player.firstFrameLine
import com.raddstream.app.player.firstFrameNowMs
import com.raddstream.app.player.isSeekTimeout
import com.raddstream.app.player.newSeekArm
import com.raddstream.app.player.seekBufferedEdgeMs
import com.raddstream.app.player.seekLanded
import com.raddstream.app.player.seekLandedLine
import com.raddstream.app.player.seekRequestLine
import com.raddstream.app.player.seekSupersededLine
import com.raddstream.app.player.seekTimeoutLine
import com.raddstream.app.player.startAtRequestLine
import com.raddstream.app.player.AspectMode
import com.raddstream.app.player.NoRangeSeekPolicy
import com.raddstream.app.player.AudioBoostUi
import com.raddstream.app.player.brightnessAfterDelta
import com.raddstream.app.player.audio.AudioEnhancementSettings
import com.raddstream.app.player.audio.EqPresets
import com.raddstream.app.player.audio.EqState
import com.raddstream.app.player.activeSegment
import com.raddstream.app.player.skipTargetMs
import com.raddstream.app.player.AudioTrackMatcher
import com.raddstream.app.player.AudioTrackPolicy
import com.raddstream.app.player.AudioTrackRow
import com.raddstream.app.player.reconcileSelectedTrackId
import com.raddstream.app.player.AutoDefaultQuality
import com.raddstream.app.player.bandHeight
import com.raddstream.app.player.autoArmStartBand
import com.raddstream.app.player.AutoplayCountdown
import com.raddstream.app.player.BingePrefetchPlanner
import com.raddstream.app.player.BingePreloadDecision
import com.raddstream.app.player.BundleSubtitleFiles
import com.raddstream.app.player.BundleSubtitleOption
import com.raddstream.app.player.SubtitleHeaderProvider
import com.raddstream.app.player.bundleSubtitleOptions
import com.raddstream.app.player.recipeSubtitleTracks
import com.raddstream.app.player.bundleLadderRungs
import com.raddstream.app.player.retargetedToRung
import com.raddstream.app.player.isLocalPlaybackUri
import com.raddstream.app.player.OfflineSidecarKind
import com.raddstream.app.player.classifyOfflineSidecars
import com.raddstream.app.player.localPlaybackProtocolMime
import com.raddstream.app.player.CacheAffordance
import com.raddstream.app.player.CacheSessionKey
import com.raddstream.app.player.PreviewRequest
import com.raddstream.app.player.CacheEngineHolder
import com.raddstream.app.player.CacheSnapshot
import com.raddstream.app.player.CalibrationState
import com.raddstream.app.player.DataSaver
import com.raddstream.app.player.DecoderMode
import com.raddstream.app.player.DeferredOffsetReporter
import com.raddstream.app.player.directVideoProtocol
import com.raddstream.app.player.directVideoMime
import com.raddstream.app.player.directVideoTitle
import com.raddstream.app.player.EpisodeOffsets
import com.raddstream.app.player.EpisodeLinkCache
import com.raddstream.app.player.EpisodeGuideNextPolicy
import com.raddstream.app.player.EpisodeProgression
import com.raddstream.app.player.ExternalSubtitle
import com.raddstream.app.player.HandoffWhy
import com.raddstream.app.player.KeepUiState
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.InManifestVariant
import com.raddstream.app.player.LadderRung
import com.raddstream.app.player.ManualQualityFallbackPolicy
import com.raddstream.app.player.QualityMode
import com.raddstream.app.player.exactQualityFailMessage
import com.raddstream.app.player.smoothMintWithinCap
import com.raddstream.app.player.ladderBandForHandle
import com.raddstream.app.player.LanguageDefaults
import com.raddstream.app.player.NextEpisodeAction
import com.raddstream.app.player.PlaybackBundle
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackMediaItemFactory
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PlayTarget
import com.raddstream.app.player.PlayerOrientation
import com.raddstream.app.player.PlaybackCache
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.RedirectorLoadErrorPolicy
import com.raddstream.app.player.StagedSwitchPolicy
import com.raddstream.app.player.buildSchemeAwarePlayerExtractorsFactory
import com.raddstream.app.player.recipe.RecipeReporter
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.allRecipesStale
import com.raddstream.app.player.recipe.shouldRaceRecipePlan
import com.raddstream.app.player.recipe.shouldMintBeforeStream
import com.raddstream.app.player.recipe.shouldLoadStreamDoorAfterMintFail
import com.raddstream.app.player.recipe.noPlanRecipeStreamDoorAllowed
import com.raddstream.app.player.recipe.mintedBand
import com.raddstream.app.player.recipe.RecipeWavePolicy
import com.raddstream.app.player.recipe.RecipeWaveOutcome
import com.raddstream.app.player.recipe.raceRecipeWaves
import com.raddstream.app.player.CoverageCodec
import com.raddstream.app.player.PrintInfo
import com.raddstream.app.player.SessionInfo
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.ResumeGuard
import com.raddstream.app.player.RippleState
import com.raddstream.app.player.ScreenZone
import com.raddstream.app.player.SleepMode
import com.raddstream.app.player.SleepTick
import com.raddstream.app.player.SleepTimer
import com.raddstream.app.player.StartDeadline
import com.raddstream.app.player.StartPhase
import com.raddstream.app.player.SubtitleTrackDecision
import com.raddstream.app.player.SubtitleTrackPolicy
import com.raddstream.app.player.SubtitleUiSettings
import com.raddstream.app.player.TrackUiOption
import com.raddstream.app.player.AudioTrackInfo
import com.raddstream.app.player.SubtitleTrackInfo
import com.raddstream.app.player.TracksInfo
import com.raddstream.app.player.ViewMode
import com.raddstream.app.player.abRepeatWithA
import com.raddstream.app.player.abRepeatWithB
import com.raddstream.app.player.abrConstraint
import com.raddstream.app.player.categoryCeilingHeightForBand
import com.raddstream.app.player.clampVideoPan
import com.raddstream.app.player.isStuckBuffering
import com.raddstream.app.player.lockedVideoConstraint
import com.raddstream.app.player.loopTargetMs
import com.raddstream.app.player.mergePostPlayPreviews
import com.raddstream.app.player.maxVideoHeightForBand
import com.raddstream.app.player.resolveStartBand
import com.raddstream.app.player.resolveStartBandDetailed
import com.raddstream.app.player.resolveStagedStart
import com.raddstream.app.player.ramTier
import com.raddstream.app.player.ramTierAutoDefaultBand
import com.raddstream.app.player.shouldAutoAdvance
import com.raddstream.app.player.trackSwitchConfirmed
import com.raddstream.app.player.trackSwitchStillCurrent
import com.raddstream.app.player.showInPlaybackNext
import com.raddstream.app.player.subtitle.OverlayCue
import com.raddstream.app.data.cache.MediaDownloadCache
import com.raddstream.app.http.CookieSessionStore
import com.raddstream.app.http.HeaderAwareHttpDataSourceFactory
import com.raddstream.app.http.MediaHeaderResolver
import com.raddstream.app.http.MediaHttpDataSource
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.http.applyPerItemHeaders
import com.raddstream.app.http.harvestFrom
import com.raddstream.app.player.subtitle.OverlaySubtitleFile
import com.raddstream.app.player.subtitle.SubtitleFormat
import com.raddstream.app.player.subtitle.SubtitleLineJump
import com.raddstream.app.player.subtitle.SubtitleParser
import com.raddstream.app.player.subtitles.AudioOffset
import com.raddstream.app.player.subtitles.SubtitleOffset
import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.DeviceIdentity
import com.raddstream.app.data.LocalResumeRepository
import com.raddstream.app.data.isLocalResumeUri
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.downloads.DeviceDownloadResult
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DeviceDownloadsRepository
import com.raddstream.app.data.downloads.DownloadMetadataSnapshot
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DownloadedLocalPolicy
import com.raddstream.app.data.downloads.DownloadedLocalQuery
import com.raddstream.app.data.downloads.DownloadedLocalResolver
import com.raddstream.app.data.downloads.PreloadDownloadCover
import com.raddstream.app.data.downloads.SmartDownloadsRunner
import com.raddstream.app.data.downloads.preloadDownloadCover
import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.TitleSyncPrefs
import com.raddstream.app.data.local.TitleSyncPrefsDao
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.diagnosticsTimingInterceptor
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.parseCastNames
import com.raddstream.app.network.streamRedirectUrl
import com.raddstream.app.network.withVipPass
import com.raddstream.app.network.stripBearerParams
import com.raddstream.app.repository.CacheRepository
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.FavoritesRepository
import com.raddstream.app.repository.KeepOutcome
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.ui.navigation.DeepLinks
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.sign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

/**
 * Dev-cleanup (Nov 2026, E1): the service-bind failure shows this one fixed sentence.
 * A literal, not a player_* resource — the ChromeCopy ratchet requires every player_*
 * string to be painted from PlayerScreen.kt, and this card is set here, in the ViewModel,
 * before the screen ever sees it. The ViewModel's other viewer copy is literals too.
 */
internal const val PLAYER_SERVICE_UNAVAILABLE_MESSAGE = "Couldn't open the player. Try again."

/**
 * UI brain of the player. It does NOT own an ExoPlayer — [com.raddstream.app.player.PlaybackService]
 * does. This ViewModel drives that player through a Media3 [MediaController] (the same object
 * that backs notifications / lock screen / headsets) and keeps every MX-style control surface
 * state in one immutable [PlayerUiState].
 *
 * Created with `hiltViewModel()` from `PlayerScreen`.
 */
@HiltViewModel
@OptIn(UnstableApi::class)
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val apiProvider: ApiProvider,
    private val settingsRepository: ServerSettingsRepository,
    private val catalogRepository: CatalogRepository,
    private val favoritesRepository: FavoritesRepository,
    private val syncAccountRepository: SyncAccountRepository,
    private val watchHistoryDao: WatchHistoryDao,
    // Defect C (8 Dec 2026): the Room side of "Start over" needs the
    // synced-progress row cleared too — see [resolveResume].
    private val syncedProgressDao: SyncedProgressDao,
    private val titleSyncPrefsDao: TitleSyncPrefsDao,
    private val localResumeRepository: LocalResumeRepository,
    private val connectivityProbe: ConnectivityProbe,
    private val smartDownloads: SmartDownloadsRunner,
    private val cacheRepository: CacheRepository,
    private val deviceDownloads: DeviceDownloadsRepository,
    // Null in hand-built tests; Hilt supplies the real purge.
    private val resumeIdentityPurge: ResumeIdentityPurge? = null,
    // Natural-break ad asks (next_episode/player_pause); null in
    // hand-built tests, Hilt supplies the real triggers.
    private val naturalBreakAds:
        com.raddstream.app.player.DownloadAdTriggers? = null,
) : ViewModel() {

    private val store: PlayerSessionStore = PlayerSessionStore.Instance

    /**
     * Stacked-Detail ownership (see [PlayerOwnership]): this
     * ViewModel may drive the one shared player only while it is the
     * claimed owner. A stacked Detail's ViewModel stays alive under
     * the top screen; without this gate its ticker, sleep timer,
     * collectors and listener kept fighting the title on screen.
     */
    private val ownerId: Int = PlayerOwnership.newOwnerId()

    private fun isActiveOwner(): Boolean = PlayerOwnership.isActive(ownerId)

    /**
     * This ViewModel's screen is the top screen again (returning to a
     * stacked Detail, or the standalone player over a Detail): it
     * owns the shared player from here. Idempotent.
     */
    fun claimPlayerOwnership() {
        PlayerOwnership.claim(ownerId)
    }

    /**
     * True while the shared player's loaded media is the title this
     * ViewModel started (see [PlayerOwnership.mediaOwnerId]).
     * Detail binds its video surface only then: a stacked Detail
     * returned to after the entry above it played would otherwise
     * paint that other title's frames under this title's chrome
     * until Play. Eagerly, so the value is already true/false on
     * the first frame back, never a poster flash either way.
     */
    val ownsSharedMedia: StateFlow<Boolean> = PlayerOwnership.mediaOwnerId
        .map { it == ownerId }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerOwnership.isMediaOwner(ownerId))

    /**
     * G7 — SEAM: the headers subtitle fetches send. Default: the active
     * rendition's PlaybackInfo.httpHeaders — the same source #1 uses, and
     * the ONLY source (see [SubtitleHeaderProvider]). #1 has merged, so
     * the default is live; a caller may still swap in a different
     * provider with one line:
     * `subtitleHeaderProvider = <the provider #1 built>`.
     * `internal` (not private) so a test can swap in a fake provider.
     */
    internal var subtitleHeaderProvider: SubtitleHeaderProvider =
        SubtitleHeaderProvider { subtitleUrl ->
            val active = store.activeRendition()?.playback
            MediaHeaderResolver.resolve(
                uri = subtitleUrl,
                activePlayUrl = active?.playUrl,
                activeProtocol = active?.protocol,
                activeHeaders = active?.httpHeaders.orEmpty(),
                registry = UrlHeaderRegistry.shared,
            )
        }

    /**
     * G7: one parsed overlay file per bundle subtitle URL, for the life of
     * this ViewModel — switching languages reuses the loaded file instead
     * of re-fetching, and never touches the MediaItem. Cleared when a new
     * bundle retires the old files (see [applyBundleCustomSubtitle]).
     */
    private val bundleSubtitleFiles = BundleSubtitleFiles { option ->
        val text = fetchSubtitleText(option.url) ?: return@BundleSubtitleFiles null
        runCatching {
            SubtitleParser.parseOverlay(text, SubtitleFormat.fromFileNameOrMime(option.formatHint))
        }.getOrNull()
    }

    /** Downloaded-local truth from flag or active rendition. */
    private fun isDownloadedLocalNow(): Boolean =
        _ui.value.isDownloadedLocal ||
            store.activeRendition()?.playback?.let {
                it.streamId == "local" || isLocalPlaybackUri(it.playUrl)
            } == true

    private var controller: MediaController? = null
    private var tickerJob: Job? = null

    /**
     * Staged quality switch / double-buffer seek (13 Dec 2026, see
     * [StagedSwitchPolicy]): at most ONE staging at a time — a muted
     * audio-only loader player proving the target bytes into the
     * shared playback cache while the old picture keeps playing,
     * then the real switch/seek commits onto the cache. The
     * generation is the stale-commit guard: cancelling bumps it, so
     * a loader that finishes after the viewer moved on (new title,
     * retry, exit, a newer tap) can never commit over the new intent.
     */
    private enum class StagedKind { QUALITY, SEEK }
    private var stagedKind: StagedKind? = null
    /** The seek target still staging, so a repeated +10 accumulates from it, not the old playhead. */
    private var stagedSeekTargetMs: Long? = null
    private var stagedJob: Job? = null
    private var manualQualityStepDownJob: Job? = null
    private var manualQualityStepDownBand: String? = null
    /** Exactly-once step-down toast, shared by timer + refused-band path. */
    private val manualStepDownToasts = ManualQualityFallbackPolicy.StepDownToastGate()
    /** First-frame flag as it stood when the step-down timer armed. */
    private var manualStepDownFrameAtArm: Boolean = false
    private var stagedGeneration: Int = 0
    private var preloadPlayer: ExoPlayer? = null

    /**
     * Monotonic instant the current load's start clock armed
     * (`elapsedRealtime`, so a sleeping phone does not gift the deadline
     * free seconds). Salaar (2026-11-13): this is NOT stamped at Play press
     * — it arms in the ticker, on the first tick where the player is no
     * longer IDLE, i.e. the moment Media3 holds a URL and is loading an
     * address. The seconds between the tap and the load are not the load's:
     * a slow server resolve (measured 5.7–10.4 s cold) must not spend the
     * give-up budget before the player has anything to play. Null once a
     * first frame has rendered, so no stale attempt can fire.
     */
    private var startAttemptAtMs: Long? = null

    /**
     * Monotonic instant the current load was requested, for the one case
     * the start clock never arms: a load that never reaches Media3 at all.
     * The ticker backdates [startAttemptAtMs] to this instant once thirty
     * seconds have passed without the player leaving IDLE, so the give-up
     * still fires on the normal path instead of waiting forever.
     */
    private var loadRequestedAtMs: Long? = null
    private var loaderPrevBytes = 0L
    private var loaderPrevAtMs = 0L

    /** True while the start clock is still waiting for Media3 to hold a URL. */
    private var startClockPending: Boolean = false

    /**
     * P0-2: a frame actually RENDERED for this attempt (controller
     * callback), reset wherever the start clock re-arms. READY alone
     * no longer disarms the deadline / reports "played".
     */
    private var renderedFirstFrameThisAttempt: Boolean = false

    /** Monotonic instant that frame rendered; reset with the flag. */
    private var renderedFirstFrameAtMs: Long? = null

    /**
     * Link-report bookkeeping (Session 123): the handle a `played` report was
     * already sent for, and the attempt a `failed` report was already sent for.
     * One report per handle / per attempt — the ticker visits every 200 ms and
     * must never turn one playback into dozens of rows. Both reset naturally:
     * a new bundle carries a new handle, a new attempt a new timestamp.
     */
    private var playedReportHandle: String? = null
    private var failedReportAttemptAtMs: Long? = null

    /**
     * P12 (round 2): the monotonic instant the current mid-playback
     * rebuffer began (null when not stalled). The ticker stamps it on
     * the first stalled tick and clears it the moment buffering ends or
     * playback resumes — a stall that clears and returns is a new stall,
     * not the old one continuing.
     */
    private var bufferingSinceMs: Long? = null

    private var keepJob: Job? = null
    private var settingsJob: Job? = null
    private var bingeResolveJob: Job? = null
    private var bingePrefetchJob: Job? = null

    /**
     * The operator's `feature_flags.downloads`, on until the board says otherwise. It decides
     * whether this player offers a download at all — see [refreshKeepState] and [downloadCurrentCopy].
     */
    private var downloadsAllowed: Boolean = true

    /**
     * The viewer's own player defaults (plan §5 step 10, P36): autoplay-next, on until
     * the viewer turns it off (plan D4), and the standing default quality band ("auto"
     * = no default). [defaultQualitySet] tells a picked "Auto" apart from a never
     * picked one: only the second starts playback at 480p. Collected, not sampled,
     * so a change in Settings reaches a player that is already running before the
     * next episode ends.
     */
    private var autoplayNext: Boolean = true
    private var defaultQualityBand: String = LadderForScope.AUTO
    private var defaultQualitySet: Boolean = false
    /** Exact/Smooth mode mirror; Smooth default, persisted, store-shared. */
    private var qualityMode: QualityMode = QualityMode.SMOOTH

    private val sleepTimer = SleepTimer()

    /**
     * The binge policy plus the fire-once set it makes its caller own. Lives here because
     * the ViewModel is the only place that knows both the progress tick and the session
     * lifecycle; the planner itself never touches the player.
     */
    private val bingePlanner = BingePrefetchPlanner()
    private var lastPreloadNetClass: NetworkClass? = null
    private var lastPreloadNetAtMs: Long = 0L

    /** The next episode's handle, once looked up; null means "not addressable yet". */
    private var nextEpisodeHandle: String? = null

    /**
     * Everything needed to open the successor without touching the catalog again: its
     * handle, rungs and the scope it belongs to. [resolved] flips when the 85% pass has
     * asked our redirector about the handle, which is what makes the open instant.
     */
    private data class PreparedNextEpisode(
        val season: Int,
        val episode: Int,
        val handle: String,
        val title: String,
        val backupHandles: List<String>,
        val rungs: List<LadderRung>,
        val startBand: String?,
        val auto: Boolean,
        val resolved: Boolean = false,
        /** PL-12: the successor's still, year and cast — the end card's "Up next" preview. */
        val posterUrl: String? = null,
        val year: Int? = null,
        val castNames: List<String> = emptyList(),
        val runtimeMinutes: Int? = null,
        /** Successor print/unit id for recipe-first play API; null = handle path. */
        val releaseId: Int? = null,
        val legacyReleaseId: Boolean = true,
        /**
         * Exact recipe identity of this episode's copy (band, language,
         * minted recipe). Prev/Next reuses it instead of re-finding a
         * possibly different copy; null until a play bundle names it.
         */
        val recipePlan: RecipePlan? = null,
        /** This copy's known audio languages; empty = unknown.
         *  A prepared/cached neighbour in a known other language
         *  must never open under the playing language (Ep1 Hindi
         *  -> Ep2 Japanese, 30 Dec 2026). */
        val audioLanguages: List<String> = emptyList(),
        /** Minted URL kept in memory only, reused inside mint TTL for instant back-play. */
        val minted: com.raddstream.app.player.recipe.MintedRecipe? = null,
        /**
         * Host-isolation generation captured at fetch start (P0,
         * 27 Dec 2026). A prepared neighbour from before a flip
         * carries a pre-flip play identity and must never arm,
         * open, or race its cached plan under the new generation.
         */
        val generation: String? = CacheGeneration.current,
    )

    private var preparedNextEpisode: PreparedNextEpisode? = null

    // Episode lookup truth: Missing means the server answered
    // and this episode has nothing playable, so Next may probe
    // past it. Transient means no trustworthy answer (detail
    // or play fetch failed/timed out), so Next must stop:
    // probing past a network blip silently skips episodes the
    // viewer never chose to skip.
    private sealed interface EpisodeLookup {
        data class Found(val prepared: PreparedNextEpisode) : EpisodeLookup
        data object Missing : EpisodeLookup
        data object Transient : EpisodeLookup
    }

    private fun EpisodeLookup.preparedOrNull(): PreparedNextEpisode? =
        (this as? EpisodeLookup.Found)?.prepared

    private fun EpisodeLookup.kind(): EpisodeLookupKind = when (this) {
        is EpisodeLookup.Found -> EpisodeLookupKind.FOUND
        EpisodeLookup.Missing -> EpisodeLookupKind.MISSING
        EpisodeLookup.Transient -> EpisodeLookupKind.TRANSIENT
    }

    /**
     * Bounded resolved-link cache: current + neighbours. Prev/Next
     * to a cached episode opens the same link/quality/print with
     * no re-find; expiry validation runs in background only.
     */
    private val episodeLinkCache = EpisodeLinkCache<PreparedNextEpisode>()
    private var episodeCachePostId: Int = 0

    /**
     * Generation captured when the currently-playing bundle was
     * installed (reset whenever the binge bundle key changes).
     * The current episode cached for Prev keeps this stamp, not
     * put-time current: a flip mid-play makes the Prev entry
     * old-generation so it evicts on read and refetches, while
     * the currently-playing copy itself stays untouched.
     */
    private var playingGeneration: String? = null

    /**
     * PL-12: publish the prepared successor's title, number and still into the state —
     * the end card's "Up next" preview and the countdown card read it from here — or
     * clear all four when nothing is prepared. Called wherever `preparedNextEpisode`
     * is assigned or cleared, so the state can never name a successor that is gone.
     */
    private fun publishNextEpisode() {
        // 3902 stale guard: a prepared episode that is not a successor
        // of the episode now published (same/earlier episode after a
        // reload or Prev) is stale — never name it as Next.
        val currentSeason = _ui.value.currentSeason
        val currentEpisode = _ui.value.currentEpisode
        if (preparedNextEpisode != null && currentEpisode > 0 &&
            !isPreparedSuccessor(
                currentSeason, currentEpisode,
                preparedNextEpisode!!.season, preparedNextEpisode!!.episode,
            )
        ) {
            preparedNextEpisode = null
            nextEpisodeHandle = null
            store.stageNextPreload(null)
            _ui.update { it.copy(hasNextEpisode = null) }
        }
        val prepared = preparedNextEpisode
        _ui.update {
            it.copy(
                nextEpisodeTitle = prepared?.title,
                nextEpisodeSeason = prepared?.season,
                nextEpisodeEpisode = prepared?.episode,
                nextEpisodePosterUrl = prepared?.posterUrl,
                hasNextEpisode = if (prepared != null) true else it.hasNextEpisode,
            )
        }
    }

    /**
     * The autoplay-next countdown (Session 123, PL-1): the job ticking the ten
     * seconds between an episode's end and the advance, and the action it will
     * fire when it reaches zero. Cancelling the job is cancelling the advance —
     * the viewer chose to stay — so every path that opens something else
     * (a manual Next, a new bundle) clears both without firing.
     */
    private var autoplayCountdownJob: Job? = null
    private var pendingAutoplayAction: NextEpisodeAction.NextBundleRequest? = null

    /** In-run resume memory; cross-launch persistence is a data-agent request (handoff). */
    private val resumeByTarget = HashMap<String, Long>()
    /** 3685: Media3-learned duration per scope, reused on retry/reopen of same scope. */
    private val learnedDurationByScope = HashMap<String, Long>()
    private var prevBoundaryLookupInFlight = false

    /**
     * 5059 episode resolve identity token: every Next/Prev/Retry
     * tap bumps it; a lookup/mint finishing for an older token is
     * stale and dropped at the crown door, never opened briefly
     * before the latest tap's episode. Latest tap only.
     */
    private var episodeResolveToken: Long = 0L

    /** Identity (postId to season) the published seasonEpisodes
     *  list belongs to; a different title/season clears it first. */
    private var seasonPlaylistKey: Pair<Int, Int>? = null

    private fun dropStaleEpisodeResolve(token: Long, season: Int, episode: Int, door: String): Boolean {
        if (token == episodeResolveToken) return false
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK,
            "action episode-resolve-stale-dropped",
            "door=$door staleSeason=$season staleEpisode=$episode " +
                "token=$token latestToken=$episodeResolveToken",
            title = _ui.value.pendingTitle,
        )
        return true
    }

    /**
     * The key the current bundle was opened under — the stream-id handle (or the local file
     * address for an on-device print). Every read of [resumeByTarget] uses it, and
     * [seedResumeFromStoredPositions] resolves the work scope through it (`peekWorkRef` maps
     * handle → scope), so positions measured during playback must be written under it too.
     * Sweep #10: `rememberResume` used to key by `target.workKey` instead, orphaning every
     * pause/destroy position under a key no reader consults while the stale handle-keyed
     * seed kept offering "Resume from X".
     */
    private var activeResumeKey: String? = null

    /** Scope-aware key into [resumeByTarget]; [activeResumeKey] stays the handle/URI for staging lookups. */
    private var activeResumeMapKey: String? = null
    private var activeResumeIdentity: String? = null

    // 27 Dec 2026 history separation: the opened episode wins over a
    // stale staged scope, and a scoped key is identity-only so a
    // re-mint keeps its own resume (see ResumeIdentity + tests).
    private fun resumeIdentity(scope: PlayerSessionStore.SyncScope?, season: Int, episode: Int): String =
        ResumeIdentity.identity(
            scope?.workRef, scope?.postId ?: 0, scope?.workId ?: 0L,
            scope?.season ?: 0, scope?.episode ?: 0, season, episode,
        )

    private fun resumeMapKey(key: String, scope: PlayerSessionStore.SyncScope?, season: Int, episode: Int): String =
        ResumeIdentity.mapKey(key, resumeIdentity(scope, season, episode))

    /**
     * Scope for [key] without borrowing the previous title's: the staged
     * scope for this handle, or — only when the handle belongs to the
     * bundle now playing (failover hop / quality rung never staged) —
     * the current playback scope. An unstaged new title gets no scope,
     * so its clock starts at its own zero, never the last title's.
     */
    private fun scopeForKey(key: String?): PlayerSessionStore.SyncScope? {
        store.peekWorkRef(key)?.let { return it }
        val clean = key?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val inCurrentBundle = store.bundle.value?.renditions?.any { rendition ->
            rendition.playback.streamId == clean || clean in rendition.playback.backupStreamIds
        } == true
        return if (inCurrentBundle) store.currentSyncScope() else null
    }

    private fun currentResumeMapKey(key: String): String {
        val scope = scopeForKey(key)
        val target = store.bundle.value?.target
        return resumeMapKey(key, scope, target?.season ?: 0, target?.episode ?: 0)
    }

    private fun rememberedResumeMs(): Long? =
        activeResumeMapKey?.let { resumeByTarget[it] }
            ?: activeResumeKey?.let { resumeByTarget[currentResumeMapKey(it)] }

    /**
     * The resume key THIS ViewModel actually began (see [shouldSkipBeginBundle]).
     * The session store outlives the screen, so on reopen the old bundle is
     * still installed while this is null — that open must re-begin, or the
     * title stays generic, the surface stays black and Play restarts at 0.
     */
    private var begunResumeKey: String? = null
    // Fresh VM starts gated (27 Dec 2026 audit F1): the singleton
    // store still holds the previous title's bundle/item, and an
    // ungated ticker painted its advancing clock on the new Detail
    // before any Play tap armed the gate. A legitimate start
    // clears this via beginBundle or the reopen-skip path.
    private var awaitingNewItem: Boolean = true
    // First-tap-paused root (31 Dec 2026, Avengers device proof):
    // explicit Play intent is owned here, never re-read from the
    // controller at mint completion. armTickerGate/handleLoad pause
    // the outgoing item, so controller.playWhenReady reads false
    // while this load's intent is true; a minted load inheriting
    // that false sat paused at 0:00 until a second tap. Toggle /
    // PiP-close / exit write it; quality switch preserves it.
    private var explicitPlayIntent: Boolean = true
    private var tickerGateArmedForLoad: Boolean = false
    private var tickerGateBlockedSinceMs: Long = 0L
    private var tickerGateAcceptedMediaId: String? = null
    // Identity of the controller item before the current load was
    // requested. The ticker's id-drift escape may accept a mismatched
    // item only when it differs from this baseline; otherwise it is
    // the previous title and its clock must never paint here.
    private var tickerGateBaselineKnown: Boolean = false
    private var tickerGateBaselineMediaId: String? = null
    // False from arm until beginBundle installs the new bundle:
    // matches against the still-installed previous bundle prove
    // nothing about the new title.
    private var tickerGateBundleFresh: Boolean = false
    private var tickerGateBlockedLogged: Boolean = false

    private fun armTickerGateForNewItem() {
        // Bank the outgoing title under ITS scope first, then pause
        // its item: a new title load must never leave the previous
        // title playing (clock moving, audio leaking) behind the
        // new Detail while its own copy mints or fails.
        // Always bank: rememberResume is identity-gated, and a
        // fresh VM starts awaiting, so the old conditional skipped
        // banking the outgoing title on the first arm.
        rememberResume()
        awaitingNewItem = true
        tickerGateArmedForLoad = true
        renderedFirstFrameThisAttempt = false
        _ui.update { it.copy(firstFrameRendered = false) }
        tickerGateBlockedSinceMs = 0L
        tickerGateAcceptedMediaId = null
        tickerGateBundleFresh = false
        tickerGateBlockedLogged = false
        val c = controller
        tickerGateBaselineKnown = c != null
        tickerGateBaselineMediaId = c?.currentMediaItem?.mediaId
        if (c != null && (c.isPlaying || c.playWhenReady)) {
            runCatching { c.pause() }
        }
    }

    private fun bundleMediaIds(): Set<String> {
        val bundle = _ui.value.bundle ?: store.bundle.value
        return bundle?.renditions.orEmpty().flatMap { r ->
            (listOf(r.playback.streamId) + r.playback.backupStreamIds).map { h ->
                PlaybackMediaItemFactory.mediaItemId(
                    bundle!!.target,
                    r.copy(playback = r.playback.copy(streamId = h)),
                )
            }
        }.toSet()
    }

    /** True only when the controller item is provably this bundle's. */
    private fun controllerItemIsCurrent(c: MediaController): Boolean =
        controllerItemMatchesBundle(
            c.currentMediaItem?.mediaId,
            bundleMediaIds(),
            tickerGateAcceptedMediaId,
        )

    /**
     * Whether the bundle now playing is a staged live channel. Set in
     * [beginBundle] from the store's per-handle flag — the Live TV tap
     * staged it — and cleared for every other bundle, so a movie opened
     * after a channel in the same session is VOD again. The ticker ORs
     * it with Media3's `isCurrentMediaItemLive`, which reads false for a
     * channel whose HLS playlist carries an end tag (Discover Pakistan's
     * 2:00:12 DVR window). A quality switch re-begins the bundle with the
     * same handle, so the flag survives it.
     */
    private var stagedLiveChannel = false

    /**
     * Whether this device has a sync key, mirrored so a twice-a-second tick can read a boolean
     * instead of suspending on a Flow. False is the ordinary case, and then every account call
     * below returns before it builds a request — the player is exactly what it was before the
     * optional account existed.
     */
    private var syncSignedIn: Boolean = false

    /**
     * Whether the server has confirmed paid VIP for this account. Mirrored rather than
     * sampled for the same reason as [syncSignedIn]: a break decision is made on a tap, not
     * in a suspending context. It is the ledger's answer and nothing else — a rewarded
     * device pass is a separate fact and is read where it is stored.
     */
    // Entitlement facts evaluated at read time (leak fix): the
    // old boolean was stamped at collect time, so a trial that
    // expired mid-playback stayed entitled for quality and for
    // Next until the next entitlement emit, and a live trial
    // whose entitlement had not landed yet entitled nothing.
    // A live trial countdown entitles exactly like premium.
    private var entitlementVip: Boolean = false
    private var entitlementVipUntilSec: Double = 0.0
    private var trialStoredSeconds: Double = 0.0
    private var trialRecordedAtMs: Long = 0L
    private val syncEntitled: Boolean
        get() = VipQualityGate.viewerEntitled(
            entitlementVip, entitlementVipUntilSec,
            trialStoredSeconds, trialRecordedAtMs,
            System.currentTimeMillis(),
        )

    /** Stage the episode guard for the service's pack auto-seek. */
    private fun stagePremiumEpisodeGuard() {
        val design = premiumDesign
        store.stagePremiumEpisodeGuard(
            masterEnabled = design?.premiumEnabled ?: true,
            entitled = syncEntitled,
            premiumForAll = design?.premiumForAll ?: false,
            freeEpisodeLimit = design?.premiumFreeEpisodeLimit ?: 3,
        )
    }

    /**
     * Premium episode lock, fail-closed (leak fix): a design that
     * has not been collected yet (`premiumDesign == null`) used
     * to skip the lock entirely, so Next/Prev/playlist opened
     * S1E4+ / S2 free in that window. Null now reads as the
     * shipped plan — master on, first 3 episodes free — until
     * the panel answer lands and says otherwise. A loaded design
     * with the master off still unlocks everything.
     */
    private fun premiumEpisodeLocked(postId: Int, season: Int, episode: Int): Boolean {
        val design = premiumDesign
        return PremiumLockPolicy.episodeLocked(
            design?.premiumEnabled ?: true,
            syncEntitled,
            design?.premiumForAll ?: false,
            PremiumLockPolicy.Rules(
                freeEpisodeLimit = design?.premiumFreeEpisodeLimit ?: 3),
            postId, season, episode,
        )
    }

    private fun premiumEpisodeMessage(season: Int, episode: Int): String {
        val limit = premiumDesign?.premiumFreeEpisodeLimit ?: 3
        return "Season $season Episode $episode is Premium. " +
            "Free: Season 1 Episodes 1-$limit."
    }

    /**
     * The operator's 1080p/4K switch, mirrored from remote config. OFF is the shipped
     * default (feature_quality_gate=0 live): until remote config positively says on,
     * no rung is hidden. [premiumAccess] is what the gate is handed at every site.
     */
    private var qualityGateEnabled: Boolean = true
    private var freeQualityCap: String = "720p"
    /** Data Saver — on by default, so mobile-data titles start at 480p. */
    private var dataSaver: Boolean = true
    /** MX idea #3: the decoder mode in force, mirrored from the store so a tap reads the live value, not a stale echo. */
    private var decoderMode: DecoderMode = DecoderMode.HARDWARE
    /** Wi-Fi-only downloads — on by default; the Keep button honours it (Session 123). */
    private var wifiOnlyDownloads: Boolean = true
    // Lane10 dead knobs, live from panelControl collect below.
    private var panelRaceHosts: Int = RecipeWavePolicy.BATCH_LIMIT
    private var premiumDesign: com.raddstream.app.data.AppDesignTokens? = null
    // Dead-control wiring (2 Jan 2027): premium_access_pure_cinema was
    // decoded into premiumAccessModes but never consumed, so the admin
    // mode changed nothing. Ghost is allowed only when BOTH the
    // feature_flags.pure_cinema switch and the premium-access mode
    // admit this viewer (mode 0 free = shipped behaviour, live today).
    private var pureCinemaFeature: Boolean = true
    private fun refreshPureCinemaAllowed() {
        val allowed = pureCinemaFeature &&
            (premiumDesign?.premiumAllowed("pure_cinema", syncEntitled) ?: true)
        _ui.update { it.copy(pureCinemaAllowed = allowed) }
    }
    private var premiumNextBlocked: Boolean = false
    private var panelSpeedMax: Float = 4f
    private var panelPrewarmNext: Boolean = true
    private var panelAudioBoostMaxPct: Int = 200
    /** Delete a watched download to free the space — off by default (user decision 04:42 PKT 20 Nov; Session 123: series episodes too). */
    private var autoDeleteWatched: Boolean = false
    /**
     * MX #7 — Kids Lock: the mode in force, mirrored from DataStore.
     * [kidsUnlockGranted] is the PIN's grant for THIS title only — a new
     * episode re-locks, and turning the mode off clears it.
     */
    private var kidsMode: Boolean = false
    private var kidsUnlockGranted: Boolean = false

    /** A confirmed member, or everyone while the operator has not turned gating on. */
    private val premiumAccess: Boolean get() = VipQualityGate.premiumAccess(qualityGateEnabled, syncEntitled)

    private val _ui = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _ui.asStateFlow()

    /**
     * The overlay subtitle clock (30 Dec 2026): the ticker's display
     * position UNfloored, on its own flow. uiState.positionMs floors
     * to 500 ms steps for the chrome (see chromeClockMs); cues read
     * from it landed ~700 ms late. Only the overlay collects this,
     * so the 200 ms tick recomposes the cue pill, never the chrome.
     * Published only while an overlay file is loaded.
     */
    private val _subtitleClockMs = MutableStateFlow(0L)
    val subtitleClockMs: StateFlow<Long> = _subtitleClockMs.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    /** The service-side player, exposed read-only so `PlayerView` can attach to it. */
    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    /** Externally parsed subtitle (custom-render path). Null → native rendering only. */
    private var customSubtitleFile: OverlaySubtitleFile? = null
    /** True when the loaded overlay file came from the bundle (Gap A3), not from the viewer. */
    private var customSubtitleFromBundle: Boolean = false

    init {
        // Created because its screen is on top / a play is starting:
        // it owns the shared player until another screen claims it.
        claimPlayerOwnership()
        // Drop pre-identity-gate resume clocks before any seed read.
        viewModelScope.launch { resumeIdentityPurge?.ensure() }
        connectController()
        observeStore()
        observeSettings()
        observeSyncAccount()
    }

    /**
     * The two account facts this player cares about, plus the one device fact: is there a key,
     * what does the ledger say about it, and is a rewarded pass still running. Collected rather
     * than sampled, so signing in or out mid-session is felt by a player that is already
     * running, and so the tick loop never has to suspend to ask.
     */
    private fun observeSyncAccount() {
        viewModelScope.launch {
            syncAccountRepository.signedIn.collect { signIn -> syncSignedIn = signIn }
        }
        viewModelScope.launch {
            syncAccountRepository.entitlement.collect { earned ->
                entitlementVip = earned?.vip == true
                entitlementVipUntilSec = earned?.vipUntil ?: 0.0
                stagePremiumEpisodeGuard()
                refreshPureCinemaAllowed()
                // A membership approved mid-playback should make its rungs selectable now,
                // not after the next episode.
                armQualityChoices()
            }
        }
        viewModelScope.launch {
            settingsRepository.trialSecondsRemaining.collect { seconds ->
                trialStoredSeconds = seconds
                stagePremiumEpisodeGuard()
                refreshPureCinemaAllowed()
                armQualityChoices()
            }
        }
        viewModelScope.launch {
            settingsRepository.trialRecordedAtMs.collect { recordedAt ->
                trialRecordedAtMs = recordedAt
                stagePremiumEpisodeGuard()
                refreshPureCinemaAllowed()
                armQualityChoices()
            }
        }
        viewModelScope.launch {
            settingsRepository.qualityGateEnabled.collect { enabled ->
                qualityGateEnabled = enabled
                armQualityChoices()
            }
        }
        viewModelScope.launch {
            settingsRepository.freeQualityCap.collect { cap ->
                freeQualityCap = cap
                armQualityChoices()
            }
        }
        viewModelScope.launch {
            settingsRepository.dataSaver.collect { enabled ->
                dataSaver = enabled
                if (isActiveOwner()) {
                    com.raddstream.app.player.PlayerSessionStore.Instance.stageDataSaver(enabled)
                }
                _ui.update { it.copy(dataSaver = enabled) }
                armQualityChoices()
            }
        }
        viewModelScope.launch {
            settingsRepository.autoPip.collect { enabled ->
                _ui.update { it.copy(autoPip = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.wifiOnlyDownloads.collect { enabled ->
                wifiOnlyDownloads = enabled
            }
        }
        viewModelScope.launch {
            settingsRepository.panelControl.collect { panel ->
                premiumDesign = panel.design
                refreshPureCinemaAllowed()
                stagePremiumEpisodeGuard()
                panelRaceHosts = panel.raceHosts
                panelSpeedMax = panel.speedMax
                panelPrewarmNext = panel.prewarmNextEnabled
                store.frameFreezeDecoderFallbackEnabled =
                    panel.frameFreezeDecoderFallbackEnabled
                panelAudioBoostMaxPct = panel.audioBoostMaxPct
                com.raddstream.app.player.StartDeadline.applyPanelBudgets(
                    panel.stallSwitchSeconds, panel.firstFrameTimeoutSeconds)
                _ui.update {
                    it.copy(
                        seekStepMs = panel.seekMs,
                        audioBoostLevel = it.audioBoostLevel
                            .coerceAtMost(panel.audioBoostMaxPct.coerceIn(100, 200) / 100f),
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.autoDeleteWatched.collect { enabled ->
                autoDeleteWatched = enabled
            }
        }
    }

    /**
     * The preferences the policy classes read. Collected, not sampled, so the settings
     * screen changing a value is felt by a player that is already running.
     */
    private fun observeSettings() {
        settingsJob?.cancel()
        settingsJob = viewModelScope.launch {
            settingsRepository.audioBoostLevel.collect { level ->
                _ui.update {
                    it.copy(audioBoostLevel = AudioBoostUi.offeredLevel(level)
                        .coerceAtMost(panelAudioBoostMaxPct.coerceIn(100, 200) / 100f))
                }
                applyPlayerVolume()
            }
        }
        // MX idea #8: the persisted equalizer state lands in the UI state
        // and is pushed to the store, so a mix made in an earlier session
        // is the mix the next episode starts with.
        viewModelScope.launch {
            settingsRepository.eqState.collect { eq ->
                _ui.update { it.copy(eqState = eq) }
                pushAudioEnhancement(AudioBoostUi.splitGain(_ui.value.audioBoostLevel, _ui.value.userVolume).dspGain)
            }
        }
        viewModelScope.launch {
            combine(
                settingsRepository.userRegion,
                settingsRepository.preferredAudioLanguage,
                settingsRepository.preferredSubtitleLanguage,
            ) { region, audio, subtitle ->
                Triple(
                    LanguageDefaults.effectiveAudioLanguage(audio, region),
                    LanguageDefaults.effectiveAudioFallback(audio, region),
                    LanguageDefaults.effectiveSubtitleLanguage(subtitle, region),
                )
            }.collect { (audio, fallback, subtitle) ->
                // PL-15: the settings flow has caught up with the viewer's
                // own pick — the stored value now IS the pick, so the
                // in-memory guard can retire. Until then the guard is what
                // keeps the stale stored value from re-applying over it.
                // 3849: compare canonically — pick saves "jpn"/"ja",
                // settings may echo "Japanese"; literal equality never
                // retired the guard (or retired it against a stale
                // spelling), so compare language identity, not text.
                if (manualAudioLanguage != null &&
                    AudioTrackMatcher.canonicalLanguageCode(audio) ==
                    AudioTrackMatcher.canonicalLanguageCode(manualAudioLanguage)
                ) manualAudioLanguage = null
                if (manualSubtitleLanguage != null &&
                    AudioTrackMatcher.canonicalLanguageCode(subtitle) ==
                    AudioTrackMatcher.canonicalLanguageCode(manualSubtitleLanguage)
                ) manualSubtitleLanguage = null
                _ui.update {
                    it.copy(
                        preferredAudioLanguage = audio,
                        preferredAudioFallback = fallback,
                        preferredSubtitleLanguage = subtitle,
                    )
                }
                publishTrackIntent()
                applyPreferredAudioTrack()
                applyPreferredSubtitleTrack()
                applyBundleCustomSubtitle() // batch4b: settings seed race
            }
        }
        // …plus the one display preference the player owns: Ghost mode or the full chrome.
        viewModelScope.launch {
            settingsRepository.viewModeChoice.collect { name ->
                _ui.update { it.copy(viewMode = ViewMode.fromName(name)) }
            }
        }
        // MX idea #3 + 30 Dec 2026: the persisted decoder mode lands
        // ONCE, at player open, and software never restores (a
        // per-title rescue, not a standing preference). Later
        // DataStore emissions are echoes of our own writes — saving
        // SW stores HARDWARE, so applying the echo would flip the
        // live SW pick straight back. The store is the truth after
        // the first landing; the service resets SW on a new title.
        viewModelScope.launch {
            var persistedDecoderApplied = false
            settingsRepository.decoderMode.collect { name ->
                if (persistedDecoderApplied) return@collect
                persistedDecoderApplied = true
                if (isActiveOwner()) {
                    store.setDecoderMode(DecoderMode.fromPersistedName(name))
                }
            }
        }
        // The stored subtitle look. Nothing is written back: the sync offset belongs to this
        // viewing, so the live value rides through `withDelay` and a store answer — including
        // the echo of the viewer's own write — can never reset a delay they dialled in.
        viewModelScope.launch {
            settingsRepository.subtitleStyle.collect { style ->
                _ui.update { it.copy(subtitle = style.withDelay(it.subtitle.delayMs)) }
            }
        }
        // …and the operator's answer for that same preference. Nothing is written back: the
        // viewer's stored choice survives, and PlayerUiState.pureCinema is the one place that
        // refuses to honour it while `pure_cinema` is off, so the frame returns on its own.
        viewModelScope.launch {
            settingsRepository.pureCinemaFeatureEnabled.collect { allowed ->
                pureCinemaFeature = allowed
                refreshPureCinemaAllowed()
            }
        }
        // The board's downloads switch, which decides whether the keep chip is offered at all.
        // Re-asking the keep state is what makes a refresh take the chip away mid-play instead
        // of leaving a button that can no longer write a file.
        viewModelScope.launch {
            settingsRepository.downloadsFeatureEnabled.collect { allowed ->
                downloadsAllowed = allowed
                refreshKeepState()
            }
        }
        // The viewer's own player defaults (plan §5 step 10): the autoplay-next switch
        // gates the auto-advance, and the default band is the rung a new title starts
        // on when Play was Auto. Collected, not sampled, so a change in Settings reaches
        // a player that is already running.
        viewModelScope.launch {
            settingsRepository.autoplayNext.collect { enabled -> autoplayNext = enabled }
        }
        viewModelScope.launch {
            settingsRepository.defaultQuality.collect { band -> defaultQualityBand = band }
        }
        viewModelScope.launch {
            settingsRepository.defaultQualitySet.collect { set -> defaultQualitySet = set }
        }
        viewModelScope.launch {
            settingsRepository.qualityMode.collect { raw ->
                val mode = QualityMode.parse(raw)
                if (mode != qualityMode) {
                    qualityMode = mode
                    store.setQualityMode(mode)
                    _ui.update { it.copy(qualityMode = mode) }
                    applyManualVideoConstraint()
                }
            }
        }
        // 3892 remembered choices across restart/next title.
        viewModelScope.launch {
            settingsRepository.playbackSpeed.collect { speed ->
                if (isActiveOwner()) store.setPlaybackSpeed(speed)
                _ui.update { it.copy(speed = speed) }
                if (isActiveOwner()) controller?.let { c ->
                    if (c.playbackParameters.speed != speed) {
                        c.playbackParameters = PlaybackParameters(speed)
                    }
                }
            }
        }
        viewModelScope.launch {
            // APK4740 pillarbox: saved aspect applies ONCE, before a
            // bundle exists. Every later DataStore emission (any
            // preference write re-emits) must not stomp the new-title
            // FIT reset or a pinch back to FIT.
            var savedAspectApplied = false
            settingsRepository.aspectMode.distinctUntilChanged().collect { name ->
                val mode = name?.let { runCatching { AspectMode.valueOf(it) }.getOrNull() }
                    ?: return@collect
                if (!PlayerAuditPolicy.shouldApplySavedAspect(
                        hasBundle = store.bundle.value != null,
                        alreadyApplied = savedAspectApplied,
                    )
                ) return@collect
                savedAspectApplied = true
                _ui.update { it.copy(aspect = PlayerAuditPolicy.restoredAspect(mode)) }
            }
        }
        // MX #7 — Kids Lock: the mode, collected not sampled, so a parent
        // turning it on reaches a player that is already running — the next
        // episode locks, and the state flag tells the screen the unlock
        // needs the PIN. Turning it off clears the grant with the mode.
        // Turning it on also locks a bundle already playing: the DataStore
        // read can land after the first bundle, and a player opened in
        // kids mode must never start unlocked on that race.
        viewModelScope.launch {
            settingsRepository.kidsModeActive.collect { active ->
                kidsMode = active
                if (!active) kidsUnlockGranted = false
                _ui.update { it.copy(kidsMode = active) }
                if (active && store.bundle.value != null) {
                    kidsUnlockGranted = false
                    _ui.update { it.copy(locked = true) }
                }
            }
        }
    }

    // ── Service connection ───────────────────────────────────────────────────────

    private fun connectController() {
        val token = SessionToken(appContext, ComponentName(appContext, com.raddstream.app.player.PlaybackService::class.java))
        // MediaController.Builder in 1.3.1 has only buildAsync() (verified in source).
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            try {
                val c = future.get()
                controller = c
                _player.value = c
                if (awaitingNewItem && !tickerGateBaselineKnown) {
                    tickerGateBaselineKnown = true
                    tickerGateBaselineMediaId = c.currentMediaItem?.mediaId
                }
                // Audit F2: arm-before-connect missed the outgoing
                // pause; apply it now, before publishing isPlaying.
                if (isActiveOwner() && shouldPauseOutgoingOnConnect(
                        awaitingNewItem, tickerGateArmedForLoad,
                        c.currentMediaItem?.mediaId, tickerGateBundleFresh,
                        bundleMediaIds(),
                    ) && (c.isPlaying || c.playWhenReady)
                ) {
                    runCatching { c.pause() }
                }
                // The service is a process singleton and may still hold a previous screen's
                // sync; a fresh ViewModel starts at 0, so publish that before playback starts.
                if (isActiveOwner()) store.subtitleOffsetMs = _ui.value.subtitle.delayMs
                c.addListener(playerListener)
                // Batch3: seed tracks on re-entry; service singleton may not re-report.
                runCatching { playerListener.onTracksChanged(c.currentTracks) }
                // Video-audit #23: ground the buffering derivation from the
                // controller's own halves — a listener added mid-stall must
                // not read the IDLE/true defaults as a fact.
                lastPlaybackState = c.playbackState
                lastPlayWhenReady = c.playWhenReady
                updateBufferingFlag()
                // 3718: ground isPlaying too — reopening a title the
                // service never stopped (local reopen-skip) fires no
                // onIsPlayingChanged, so auto-PiP never armed and the
                // chrome read paused over playing video.
                val mayPublishHeldItem = tickerMayPublish(
                    awaitingNewItem, c.currentMediaItem?.mediaId,
                    bundleMediaIds(), tickerGateBundleFresh,
                )
                _ui.update {
                    it.copy(
                        isPlaying = mayPublishHeldItem && c.isPlaying,
                        playWhenReady = mayPublishHeldItem && c.playWhenReady,
                    )
                }
                // P-1: the service is a process singleton and never resets
                // speed, so a fresh ViewModel can inherit a previous
                // screen's 2x from the service player. A new player session
                // always starts at 1.0 (the ui default too) — the speed
                // sheet never shows a speed the player is not using.
                val savedSpeed = store.playbackSpeed.value
                _ui.update { it.copy(speed = savedSpeed) }
                if (isActiveOwner() && c.playbackParameters.speed != savedSpeed) {
                    c.playbackParameters = PlaybackParameters(savedSpeed)
                }
                _ui.update { it.copy(connected = true) }
                startTicker()
            } catch (t: Throwable) {
                // Dev-cleanup (Nov 2026, E1): the card shows one fixed sentence — the
                // exception's own words are logcat-only, never viewer copy.
                Log.e("PlayerViewModel", "MediaController bind failed", t)
                _ui.update {
                    it.copy(
                        // 3902: terminal error — tracks unavailable,
                        // never Checking forever.
                        tracksKnown = true,
                        connectionError = PLAYER_SERVICE_UNAVAILABLE_MESSAGE,
                        // PL-3: a bind failure with no network is the offline card, not the
                        // generic service error — the viewer can act on the first, not the second.
                        isOffline = connectivityProbe.current() == NetworkClass.NONE,
                    )
                }
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    // Video-audit #23 (27 Nov 2026): the raw halves behind isBuffering.
    // A pause fires only onPlayWhenReadyChanged and a stall only
    // onPlaybackStateChanged, so neither callback alone can derive the
    // flag — both keep their half here and [updateBufferingFlag] derives
    // it. Grounded from the controller at bind time (see connectController)
    // so the first state callback never reads a stale default.
    private var lastPlaybackState: Int = Player.STATE_IDLE

    /**
     * Black-then-Next guard (14 Dec 2026, Ramparts S1E1): an ENDED
     * that arrives before any READY on this load is a broken copy
     * (black screen, instant end), not a finished episode — the
     * finished-episode side effects (auto-delete, smart downloads,
     * post-play, next-episode offer) must not run for it. The
     * service failovers it as a failed start instead.
     */
    private var sawReadyThisLoad: Boolean = false
    private var lastPlayWhenReady: Boolean = true

    /**
     * Video-audit #23: buffering is "trying to play but stalled". A paused
     * player is not trying — its BUFFERING state is a leftover from the
     * stall it was paused in, not a wait the viewer is in. Clearing the
     * flag on pause stands down the centre spinner, the buffering plate
     * and the stuck card together, and the status word falls through to
     * PAUSED, so no two indicators ever contradict each other again.
     */
    private fun updateBufferingFlag() {
        val buffering = lastPlaybackState == Player.STATE_BUFFERING && lastPlayWhenReady
        val bufferingPaused = lastPlaybackState == Player.STATE_BUFFERING && !lastPlayWhenReady
        _ui.update { if (it.isBuffering == buffering && it.isBufferingPaused == bufferingPaused) it else it.copy(isBuffering = buffering, isBufferingPaused = bufferingPaused) }
    }

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            DiagnosticsBus.recordAction(
                DiagnosticsType.PLAYBACK, "player first-frame",
                "positionMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L} bufferedMs=${controller?.bufferedPosition ?: -1L} " +
                    com.raddstream.app.diagnostics.playerChromeFacts(
                        isPlaying = controller?.isPlaying == true,
                        isBuffering = controller?.playbackState == Player.STATE_BUFFERING,
                        positionMs = controller?.currentPosition ?: -1L,
                        durationMs = controller?.duration ?: -1L,
                        bufferedMs = controller?.bufferedPosition ?: -1L,
                    ) +
                    " season=${_ui.value.currentSeason} episode=${_ui.value.currentEpisode}",
                title = _ui.value.pendingTitle,
                host = _ui.value.hostName,
            )
            // Audit F5: a previous/preload item's frame must never
            // clear this load's deadline or report this copy played.
            val held = controller
            if (held != null && !controllerItemIsCurrent(held)) return
            renderedFirstFrameThisAttempt = true
            _ui.update { it.copy(firstFrameRendered = true) }
            renderedFirstFrameAtMs = SystemClock.elapsedRealtime()
            // Start-jump rule: a shown picture is the scene. A
            // guard still pending at the first frame is spent
            // here, never enforced by a post-frame seek/hop.
            if (ResumeGuard.isPending(controller?.currentPosition ?: 0L, resumeGuardMs)) {
                lastPlayingPositionMs = (controller?.currentPosition ?: 0L).coerceAtLeast(0L)
            }
            resumeGuardMs = ResumeGuard.guardAfterFirstFrame(
                resumeGuardMs, controller?.currentPosition ?: 0L,
            )
            noFrameAdvancingSinceMs = 0L
            noFrameWatchdogFires = 0
            // The frame is the proof: only now may the staged recipe
            // `played` report leave the phone (mint alone never does).
            if (isActiveOwner()) reportRecipePlayedAfterFrame()
            manualQualityStepDownJob?.cancel(); manualQualityStepDownJob = null; manualQualityStepDownBand = null
            // A rendered frame is the only honest "this copy works":
            // the auto-wave round budget re-arms here, never on
            // READY — a READY-but-black copy used to reset it and
            // the give-up wave loop never reached its cap.
            moreRecipeRounds = 0
            if (_ui.value.autoWavePending) _ui.update { it.copy(autoWavePending = false) }
            // Lane4b: every start-success arm/clear lives here, on
            // the rendered frame — never on STATE_READY. A black
            // READY copy used to re-arm the rate-limit retry (loop)
            // and clear the give-up/deadline/connection notices
            // while the picture never landed. Audio-only
            // READY is handled in the ticker via
            // StartDeadline.provenStart.
            rateLimitAutoRetryUsed = false
            if (_ui.value.giveUp != null) dismissGiveUp()
            _ui.update { it.copy(deadlineGiveUp = false, connectionError = null) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val bundleIds = bundleMediaIds()
            if (tickerMayPublish(
                    awaitingNewItem, mediaItem?.mediaId, bundleIds,
                    tickerGateBundleFresh,
                ) && mediaItem?.mediaId != null
            ) {
                awaitingNewItem = false
                tickerGateArmedForLoad = false
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            DiagnosticsBus.recordAction(
                DiagnosticsType.PLAYBACK, "player isPlaying=$isPlaying",
                "positionMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L} bufferedMs=${controller?.bufferedPosition ?: -1L} state=${controller?.playbackState ?: -1} " +
                    com.raddstream.app.diagnostics.playerChromeFacts(
                        isPlaying = isPlaying,
                        isBuffering = controller?.playbackState == Player.STATE_BUFFERING,
                        positionMs = controller?.currentPosition ?: -1L,
                        durationMs = controller?.duration ?: -1L,
                        bufferedMs = controller?.bufferedPosition ?: -1L,
                    ),
                title = _ui.value.pendingTitle,
            )
            val held = controller
            if (held != null && !tickerMayPublish(
                    awaitingNewItem, held.currentMediaItem?.mediaId,
                    bundleMediaIds(), tickerGateBundleFresh,
                )
            ) return
            // PL-3: a first frame playing is the proof the network is back — the
            // offline card clears itself, no retry tap needed.
            _ui.update { it.copy(isPlaying = isPlaying, isOffline = if (isPlaying) false else it.isOffline) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            // PL-10: the video's own aspect ratio, for the PiP params. A zero height
            // is a size that says nothing — keep the previous ratio, never a NaN.
            // 3694: display aspect (pixel ratio + rotation), not raw
            // coded w/h — wrong shape clipped the PiP window.
            PlayerAuditPolicy.pipAspectRatio(
                videoSize.width, videoSize.height,
                videoSize.pixelWidthHeightRatio,
                videoSize.unappliedRotationDegrees,
            )?.let { ratio ->
                _ui.update { it.copy(videoAspectRatio = ratio) }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            DiagnosticsBus.recordAction(
                DiagnosticsType.PLAYBACK, "player state=$playbackState",
                "positionMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L} bufferedMs=${controller?.bufferedPosition ?: -1L} playWhenReady=${controller?.playWhenReady} " +
                    com.raddstream.app.diagnostics.playerChromeFacts(
                        isPlaying = controller?.isPlaying == true,
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        positionMs = controller?.currentPosition ?: -1L,
                        durationMs = controller?.duration ?: -1L,
                        bufferedMs = controller?.bufferedPosition ?: -1L,
                    ),
                title = _ui.value.pendingTitle,
                host = _ui.value.hostName,
            )
            // Video-audit #23 (27 Nov 2026): isBuffering means "trying to
            // play but stalled", not "the pipeline is loading while
            // paused". ExoPlayer keeps playbackState BUFFERING after a
            // pause mid-stall, so the old one-line derivation showed the
            // "Buffering…" chip over a PAUSED picture (frame 1:02: frame
            // + PAUSED + Buffering at once). The raw halves are kept and
            // the flag is derived from both; [updateBufferingFlag] is the
            // one writer, called from here and from onPlayWhenReadyChanged,
            // because a stall fires only the first and a pause only the
            // second.
            lastPlaybackState = playbackState
            _ui.update {
                it.copy(
                    isEnded = playbackState == Player.STATE_ENDED,
                    // The ended successor offer dies the moment playback leaves the ended
                    // state — a replay or a new title must not inherit the last episode's
                    // Next Episode button.
                    endedHasNextEpisode = if (playbackState == Player.STATE_ENDED) it.endedHasNextEpisode else false,
                )
            }
            updateBufferingFlag()
            // Lane4b: READY arms/clears nothing. It only marks the
            // load as having reached READY for the ENDED guard
            // below; start-success arms and notice clears wait for
            // the rendered first frame (onRenderedFirstFrame) or
            // the ticker's provenStart audio-only exception.
            if (playbackState == Player.STATE_READY && isActiveOwner()) {
                sawReadyThisLoad = true
                // 5059: banked pre-frame seek applies at READY,
                // before the picture settles at the wrong place.
                controller?.let { applyPendingSeekOnReady(it) }
                controller?.let { checkSeekLanding(it, "ready") }
            }
            if (playbackState == Player.STATE_ENDED) {
                seekTimingArm = null
            }
            if (playbackState == Player.STATE_ENDED && sawReadyThisLoad && isActiveOwner()) {
                rememberResume()
                handleSleepEndOfVideo()
                maybeAutoDeleteWatchedEpisode()
                onEpisodeEndedSmartDownloads()
                loadPostPlayPreviews()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // A seek discontinuity alone is not landing (it reports
            // the target before buffering completes); the landing
            // check still requires READY inside the target window.
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                controller?.let { checkSeekLanding(it, "discontinuity") }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val diagClass = com.raddstream.app.player.PlaybackErrorClass.diagnosticLine(error)
            DiagnosticsBus.recordAction(
                DiagnosticsType.PLAYBACK, "player error code=${error.errorCode}",
                "positionMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L} $diagClass",
                title = _ui.value.pendingTitle,
                severity = DiagnosticsSeverity.ERROR,
                host = _ui.value.hostName,
            )
            // Observation only: a failed load ends any seek timing;
            // failover and recovery own what happens next. Log the
            // closed class under the RaddPlayer tag like every other
            // surface — the main player was the one silent surface
            // in a Radd* logcat read (service logs its own tag).
            runCatching {
                Log.e("RaddPlayer", "main error $diagClass")
            }
            seekTimingArm = null
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Play intent is state the moment it flips — auto-PiP
            // eligibility reads it (see PlayerUiState.playWhenReady).
            _ui.update { it.copy(playWhenReady = playWhenReady) }
            // Video-audit #23: the other half of the derivation — pausing
            // mid-stall clears the buffering flag at once (no waiting for a
            // state change that never comes), resuming re-arms it when the
            // pipeline is still stalled.
            lastPlayWhenReady = playWhenReady
            updateBufferingFlag()
        }

        override fun onTracksChanged(tracks: Tracks) {
            lastTracks = tracks
            val audio = TrackMapper.options(tracks, C.TRACK_TYPE_AUDIO)
            // A1: the variant actually playing — the rung names the source,
            // the selected video Format names the variant inside its master.
            val videoFormat = TrackMapper.selectedVideoFormat(tracks)
            _ui.update { state ->
                // PL-15: one source for the checkmark. Media3's own
                // selection is adopted only when the VM has none yet, or
                // its id no longer exists (new file) — never over a live
                // pick, whose override Media3 has not reported back yet.
                // The sheet reads selectedAudioId alone, so the VM intent
                // and the Media3 report can no longer check two rows.
                // B3634: Media3's report is truth (see reconcileSelectedTrackId).
                // Intent-only checkmarks lied when an override was unsupported
                // or Off had disabled the text renderer.
                val adoptedAudioId = reconcileSelectedTrackId(
                    state.selectedAudioId,
                    audio.map { AudioTrackRow(it.id, it.language, it.label, it.selected, it.supported) },
                )
                val subs = TrackMapper.options(
                    tracks, C.TRACK_TYPE_TEXT,
                    typeDisabled = controller?.trackSelectionParameters
                        ?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) == true,
                )
                val adoptedSubId = reconcileSelectedTrackId(
                    state.selectedSubtitleId,
                    subs.map { AudioTrackRow(it.id, it.language, it.label, it.selected, it.supported) },
                    customOverlayLoaded = state.customSubtitleLoaded != null,
                )
                state.copy(
                    // Empty report before load = unknown, not "no tracks".
                    // 3902: a terminal give-up/error/timeout already
                    // settled inventory as unavailable — an empty report
                    // must not flip the sheets back to Checking forever.
                    tracksKnown = tracks.groups.isNotEmpty() ||
                        state.giveUp != null || state.deadlineGiveUp ||
                        state.connectionError != null,
                    audioTracks = audio,
                    subtitleTracks = subs,
                    selectedSubtitleId = adoptedSubId,
                    selectedAudioId = adoptedAudioId,
                    frameRate = TrackMapper.selectedVideoFrameRate(tracks) ?: state.frameRate,
                    // A1: keep the last known variant when this report
                    // names none, same as frameRate above — a report with
                    // no selected video track must not blank the sheet.
                    playingVideoHeight = videoFormat?.height?.takeIf { it > 0 } ?: state.playingVideoHeight,
                    playingVideoBitrate = videoFormat?.bitrate?.takeIf { it > 0 } ?: state.playingVideoBitrate,
                )
            }
            // A1: same re-application path as the audio preference — a
            // failover hop rebuilds the item, and a player rebuild resets
            // the parameters, so the pin is re-asserted on every report.
            applyManualVideoConstraint()
            expandQualityRungsFromTracks(tracks)
            // Tracks only become decidable now: the media item is prepared, so the audio
            // language the user set in Settings can be applied to the list the player just
            // reported. Also the first chance a fresh playback gets — a preference set before
            // the stream existed could not be honoured anywhere else. The subtitle row applies
            // at the same moment, for the same reason, through its own fire-once gate.
            applyPreferredAudioTrack()
            applyPreferredSubtitleTrack()
            applyBundleCustomSubtitle()
        }

        override fun onCues(cueGroup: CueGroup) {
            val present = cueGroup.cues.isNotEmpty()
            // 3729 frosted pill: plain unpositioned text renders in
            // our pill (mockup); bitmap/positioned/embedded-styled
            // cues keep Media3's SubtitleView and its placement.
            val texts = cueGroup.cues.mapNotNull { cue ->
                cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }
            val usePill = com.raddstream.app.player.PlayerAuditPolicy.nativeCuePillEligible(
                hasText = texts.isNotEmpty(),
                hasBitmap = cueGroup.cues.any { it.bitmap != null },
                hasPositioned = cueGroup.cues.any {
                    com.raddstream.app.player.PlayerAuditPolicy.nativeCuePositioned(
                        it.line, it.lineType, it.position,
                    )
                },
            )
            _ui.update {
                if (it.nativeCuesPresent == present && it.nativeCueTexts == texts &&
                    it.nativeCuesUsePill == usePill
                ) {
                    it
                } else {
                    it.copy(
                        nativeCuesPresent = present,
                        nativeCueTexts = if (usePill) texts else emptyList(),
                        nativeCuesUsePill = usePill,
                    )
                }
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _ui.update {
                // 3502 field bug: mirroring the boost speed into
                // ui.speed made endBoost restore 2.0x (it restores
                // ui.speed) — long-press boost stuck forever. While
                // boosting, ui.speed stays the viewer's own speed.
                if (it.boosting) it else it.copy(
                    speed = playbackParameters.speed,
                    // The pick is confirmed once Media3 reports it.
                    pendingSpeed = it.pendingSpeed
                        ?.takeUnless { pending -> pending == playbackParameters.speed },
                )
            }
        }
    }

    private fun observeStore() {
        var lastBundleIdentity: String? = null
        viewModelScope.launch {
            store.bundle.collect { b ->
                val bundleIdentity = b?.let {
                    "${it.session.id}|${it.target.workKey}|${it.target.id}|" +
                        it.renditions.joinToString(",") { r -> r.playback.streamId.orEmpty() }
                }
                val sameFileRetarget = bundleIdentity != null && bundleIdentity == lastBundleIdentity
                lastBundleIdentity = bundleIdentity
                // A new bundle is a new episode: any countdown belonging to the
                // ended one is dropped, never carried across.
                clearAutoplayCountdown()
                _ui.update {
                    it.copy(
                        bundle = b,
                        activeRendition = store.activeRendition(),
                        // v97 label fix: previous title/copy height
                        // must not paint over this bundle pick.
                        playingVideoHeight = null,
                        playingVideoBitrate = null,
                        endedHasNextEpisode = false,
                        // 3714: a new title must not inherit the last
                        // title's PiP aspect (portrait clip -> landscape
                        // film got a portrait PiP window). Same-file
                        // retarget keeps it; unknown defaults 16:9.
                        videoAspectRatio = if (sameFileRetarget) it.videoAspectRatio else null,
                        activeSkipSegment = null,
                        postPlayPreviews = emptyList(),
                        // 3902: preserved here; the binge-identity block
                        // below decides — same episode (quality reload)
                        // keeps its Next, a new episode resets to
                        // checking. The old same-file null dropped a
                        // proven Next on every 480p reload.
                        hasNextEpisode = it.hasNextEpisode,
                    )
                }
                // REA #3: a new bundle is a new title — its saved sync
                // offsets land here, before the first frame the viewer
                // judges. A rung switch is the same bundle, so the guard
                // inside applySavedSyncPrefs keeps it from re-reading.
                if (isActiveOwner()) {
                    applySavedSyncPrefs(b?.target?.workKey?.takeIf { it.isNotBlank() })
                }
                // A1: a new bundle is a new title — a manual pin from the
                // last one must not leak into it. A pack retarget is the
                // same file/renditions with a new episode: manual quality
                // carries across it. armQualityChoices re-derives otherwise.
                if (!sameFileRetarget) manualVideoBand = null else preserveManualBandOnNextArm = manualVideoBand != null
                // 3677 Prev: route bundles can carry 0/0; scope knows S/E.
                val scopeForEpisode = store.currentSyncScope()
                _ui.update {
                    it.copy(
                        currentSeason = b?.target?.season?.takeIf { s -> s > 0 } ?: scopeForEpisode?.season ?: 0,
                        currentEpisode = b?.target?.episode?.takeIf { e -> e > 0 } ?: scopeForEpisode?.episode ?: 0,
                    )
                }
                armQualityChoices()
                // A rung Auto moved to is the SAME episode in a different address, so the
                // binge policy must not be re-armed by it; only a new file or a new episode
                // is a new lifecycle. The cache session does change with the address.
                refreshKeepState()
                val key = bingeBundleKey(b)
                if (key != watchedBingeKey) {
                    watchedBingeKey = key
                    playingGeneration = CacheGeneration.current
                    // A sheet open across an episode change lists the old
                    // episode's tracks over the new picture and eats the
                    // first tap; a new title/episode starts sheet-free.
                    if (b != null) hideAllSheets()
                    bingePlanner.reset()
                    nextEpisodeHandle = null
                    if (isActiveOwner()) store.stageNextPreload(null)
                    preparedNextEpisode = null
                    _ui.update { it.copy(hasNextEpisode = null) }
                    publishNextEpisode()
                    bingeResolveJob?.cancel()
                    bingePrefetchJob?.cancel()
                    if (b != null) prepareBingePrefetch(b)
                    // MX #7 — Kids Lock: a new episode starts locked — the
                    // kid watches, the controls stay put until a parent
                    // unlocks them with the PIN. A rung switch is not a new
                    // episode (same key), so it never re-locks mid-play.
                    if (b != null && kidsMode) {
                        kidsUnlockGranted = false
                        _ui.update { it.copy(locked = true) }
                        }
                    // Audio-only/stereo-only never ride into a new
                    // episode (voice without video). beginBundle
                    // resets them before install; this covers a
                    // bundle installed by any other door, where the
                    // service may already have applied the old
                    // intent — so the controller is re-enabled too,
                    // not just the flags. Same-episode reloads keep
                    // the key and never reach here.
                    if (b != null && (_ui.value.audioOnly || _ui.value.stereoOnly)) {
                        _ui.update { trackModesResetForNewEpisode(it) }
                        publishTrackIntent()
                        if (isActiveOwner()) controller?.let { c ->
                            c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                                .setMaxAudioChannelCount(Integer.MAX_VALUE)
                                .build()
                        }
                    }
                } else if (b != null) {
                    // 3902: same episode, new address (Poison 480p
                    // reload) — the prepared Next survives untouched.
                    // Only re-plan when nothing is prepared and the
                    // answer is still unknown, so a lookup cancelled
                    // by the reload cannot leave Next checking forever.
                    if (preparedNextEpisode != null) {
                        publishNextEpisode()
                    } else if (_ui.value.hasNextEpisode == null) {
                        prepareBingePrefetch(b)
                    }
                }
            }
        }
        viewModelScope.launch {
            var lastRenditionIndex = -1
            store.activeRenditionIndex.collect { index ->
                // 3729: a failover hop is a new file — its tracks are
                // unknown until Media3 reports them; the old file's
                // rows (same g0-t0 ids) must not be pickable meanwhile.
                val hop = lastRenditionIndex >= 0 && index >= 0 && index != lastRenditionIndex
                lastRenditionIndex = index
                _ui.update {
                    if (hop) {
                        it.copy(
                            activeRendition = store.activeRendition(),
                            // v97 label fix: hop copy height unknown
                            // until its own tracks report.
                            playingVideoHeight = null,
                            playingVideoBitrate = null,
                            tracksKnown = false,
                            audioTracks = emptyList(),
                            subtitleTracks = emptyList(),
                            bundleSubtitleTracks = emptyList(),
                            selectedAudioId = null,
                            selectedSubtitleId = it.selectedSubtitleId
                                ?.takeIf { _ -> it.customSubtitleLoaded != null },
                            nativeCuesPresent = false,
                            nativeCueTexts = emptyList(),
                            nativeCuesUsePill = false,
                        )
                    } else {
                        it.copy(activeRendition = store.activeRendition())
                    }
                }
                armQualityChoices()
                refreshKeepState()
            }
        }
        viewModelScope.launch {
            store.autoBand.collect { band -> _ui.update { it.copy(autoQualityBand = band) } }
        }
        viewModelScope.launch {
            // 3856: refused-band step-down — adopt the lower band as
            // the pin/label so tracks reports cannot re-pin refused.
            store.refusedBandFallback.collect { pair ->
                val (handle, band) = pair ?: return@collect
                if (_ui.value.activeRendition?.playback?.streamId != handle) return@collect
                val previousBand = _ui.value.qualityBand
                val manual = !_ui.value.qualityAuto
                // Smooth: a lower walk is ABR truth, not a new
                // pick — the selected cap and label stay, the
                // playing height names the actual band. Adopting
                // the lower band here would shrink the cap for
                // good and ABR could never climb back.
                if (manual && qualityMode == QualityMode.SMOOTH) {
                    applyManualVideoConstraint()
                    return@collect
                }
                if (manual) manualVideoBand = band
                ladderPlan = ladderPlan?.copy(startBand = band)
                _ui.update { it.copy(qualityBand = band) }
                // Lane C1: the label must never step silently. The
                // service stepped (6 s rung stall / 9 s watchdog)
                // before the 8 s timer: say so once, manual only
                // (Auto fallback stays silent), and arm the next
                // step for the band now actually loading.
                if (manual && previousBand != null &&
                    !previousBand.equals(band, ignoreCase = true)
                ) {
                    if (manualStepDownToasts.tryShow(previousBand, band)) {
                        _events.emit(PlayerEvent.Message(
                            ManualQualityFallbackPolicy.slowMessage(previousBand, band)))
                    }
                    if (isActiveOwner()) armManualQualityStepDown(band)
                }
            }
        }
        viewModelScope.launch {
            // MX idea #3: the store is the in-process truth for the decoder
            // mode — a tap, a persisted load, or a failover all land here —
            // so the chip reads it, never a second copy.
            store.decoderMode.collect { mode ->
                decoderMode = mode
                _ui.update { it.copy(decoderMode = mode) }
            }
        }
        // APP-13: each NEW failover record joins the diagnostics timeline
        // as a WARNING (label + reason + action). The log clears on a new
        // bundle, so a shrink resets the watermark instead of replaying
        // the whole log as new.
        var seenFailoverCount = 0
        viewModelScope.launch {
            store.failoverLog.collect { log ->
                if (log.size < seenFailoverCount) seenFailoverCount = 0
                val fresh = log.drop(seenFailoverCount)
                seenFailoverCount = log.size
                for (record in fresh) {
                    DiagnosticsBus.recordPlayback(
                        severity = DiagnosticsSeverity.WARNING,
                        summary = "Failover: ${record.label}",
                        detail = "${record.reason} — ${record.action}",
                        error = record.reason,
                    )
                }
                _ui.update { it.copy(failoverLog = log) }
            }
        }
        viewModelScope.launch {
            store.settledBanner.collect { banner -> _ui.update { it.copy(settledBanner = banner) } }
        }
        viewModelScope.launch {
            store.giveUp.collect { pair ->
                // Give-up is not proof the new item arrived: clearing
                // the gate here repainted the previous title's clock
                // over the error card. Retry re-begins the bundle,
                // which is the proof that reopens the gate.
                // 3902: give-up settles track inventory as unavailable
                // (known-empty), so audio/CC sheets stop Checking.
                val willAutoWave = isActiveOwner() && pair != null &&
                    DownloadedLocalPolicy.autoWaveAllowed(isDownloadedLocalNow()) &&
                    // Same postId truth Retry itself resolves
                    // (carry scope, then bundle target): the old
                    // active-handle-only gate never waved when a
                    // failover hop landed on a handle with no
                    // staged scope (rank/backup hop, evicted
                    // staging), so the first exhausted batch went
                    // straight to the Retry/Next/Change row even
                    // though more copies existed server-side.
                    autoWavePostId(
                        currentScopeForCarry()?.postId,
                        store.bundle.value?.target?.id
                            ?: _ui.value.bundle?.target?.id,
                    ) != null &&
                    autoWaveJob?.isActive != true &&
                    shouldAutoWaveFetch()
                _ui.update {
                    it.copy(
                        giveUp = pair,
                        autoWavePending = willAutoWave,
                        tracksKnown = if (pair != null) true else it.tracksKnown,
                    )
                }
                // Exact exhausted: clear fail words once, pick kept.
                // Only when no auto-wave will fetch more same-band
                // copies; Smooth/Auto keep the honest card only.
                val exactBand = manualVideoBand
                if (pair != null && !willAutoWave &&
                    qualityMode == QualityMode.EXACT &&
                    !_ui.value.qualityAuto && exactBand != null
                ) {
                    // Scoped per title: the unscoped key spoke
                    // once per process, so the next title's Exact
                    // exhaustion at the same band was silent.
                    qualityNoticeOnce(
                        "exact-fail:$exactBand:" +
                            (store.bundle.value?.target?.id ?: 0),
                        exactQualityFailMessage(exactBand),
                    )
                }
                // Wave recipes: first-frame failover exhausted ->
                // silently request the NEXT ranked batch (tried ids
                // excluded) same title/episode/quality/language,
                // race it, position preserved, no new card. Stop
                // only when has_more_recipes is false / total is
                // reached — then the honest Can't play card stays.
                // Unknown has_more (older plan) probes once; the
                // exclude list + fresh-id check stops a repeat batch.
                if (willAutoWave) {
                    moreRecipeRounds++
                    // Stored + cancellable: a manual Retry / dismiss
                    // cancels this job, so no double-fire over the
                    // viewer's own tap. Team B: wave-2 starts at
                    // once — the old 600 ms delay was pure black
                    // time on Stranger-class give-ups.
                    autoWaveJob = viewModelScope.launch {
                        retryCurrentCandidates(autoWave = true)
                    }
                }
                // PL-14 (7 Dec 2026): a rate-limit refusal on first tap
                // must not end in a dead end. One automatic retry, 5 s
                // later, per failed start — the card stays up with its
                // manual Retry meanwhile, and a manual Retry, a dismiss,
                // or a new load cancels the pending one (see
                // [retryCurrentCandidates] and [dismissGiveUp]). The flag
                // re-arms only when a frame renders (below),
                // so a retry that fails again cannot loop.
                if (pair?.second == HandoffWhy.RATE_LIMITED) {
                    // Build3641: ONE rate-limit retry layer only. The
                    // service already did its silent 12s RetrySame;
                    // a second VM auto-reload reset that budget and
                    // stacked 12+5+12s of black waiting. Honest card
                    // + manual Retry now.
                    rateLimitRetryJob?.cancel()
                    rateLimitRetryJob = null
                } else {
                    rateLimitRetryJob?.cancel()
                    rateLimitRetryJob = null
                }
            }
        }
        viewModelScope.launch {
            store.nextEpisode.collect { action ->
                if (action != null && isActiveOwner()) handleCrossEpisodeAction(action)
            }
        }
        // Hybrid recipe engine (10 Dec 2026): the service asks for a
        // mid-play re-mint when a recipe-minted URL expires. The service
        // holds no API client, so the re-mint runs here — the same recipe
        // re-runs, the fresh URL swaps into the rendition in place, and
        // the load re-fires at the saved position. A failed re-mint hands
        // off honestly instead of looping on a dead address.
        viewModelScope.launch {
            store.recipeRemintRequests.collect { request ->
                if (isActiveOwner()) handleRecipeRemint(request)
            }
        }
    }

    private var watchedBingeKey: String? = null

    /** The last A-B loop-back, on the monotonic clock: the re-arm guard in the policy. */
    private var lastAbLoopAtMs: Long? = null

    /** Which file the staged A-B segment belongs to (target + title); a new file clears it. */
    private var abRepeatScopeKey: String? = null

    /**
     * PL-16 (7 Dec 2026): the last position the ticker actually saw the
     * playhead at (> 0 only — a stalled load's 0s never overwrite it).
     * [switchPositionMs] falls back to it when the controller, the
     * remembered resume point and the state all read 0, so a quality
     * switch mid-scene keeps the position instead of restarting at
     * 0:00. Reset only when the bundle scope changes (see [beginBundle]);
     * a quality switch keeps the scope, so it keeps the position.
     */
    private var lastPlayingPositionMs: Long = 0L

    /**
     * Resume guard (3487), the ViewModel mirror of the service's: the
     * start position of the current load, preserved until the ticker
     * sees the playhead at >= guard - 2 s ([ResumeGuard]). While it is
     * pending the small measured position (the start seek has not
     * landed; the file is playing from 0:05) must not overwrite the
     * ticker's last-played, the remembered resume, or the durable
     * stores — that overwrite is how 1:00 became 0:14 for good.
     * Cleared by reaching it, an explicit seek below it, Start over,
     * or a new bundle scope.
     */
    private var resumeGuardMs: Long = 0L
    private var lastGuardSeekAtMs: Long = 0L

    // 28 Dec 2026 start jump / clock-no-frame: the previous
    // load's title/episode/copy identity (guard resets on a
    // change), the title/episode scope identity (watchdog fire
    // budget resets only on a scope change, never on a copy hop
    // inside the same title), and the no-frame-advancing
    // watchdog baseline (first READY tick with play intent and
    // no frame, plus the raw position then).
    private var lastLoadIdentityKey: String? = null
    private var lastScopeIdentityKey: String? = null
    private var noFrameAdvancingSinceMs: Long = 0L
    private var noFrameAdvancingStartPositionMs: Long = 0L
    private var noFrameWatchdogFires: Int = 0
    // Armed only while a load/reload is actually in flight.
    // A host mint race (beginHostAttempt) has no new load yet
    // and the old copy may still be picturing; the watchdog
    // must not fire a competing retry wave into that race.
    private var noFrameWatchdogArmed: Boolean = false

    // 3505: seek-not-landing detection. guardPendingSinceMs arms when
    // the ticker first sees the guard pending on a READY player;
    // pendingSeek* is the same proof for an explicit scrub/tap seek.
    // Either expiring far from target hops to the next print (guard
    // preserved) — an unseekable print must not eat resume/scrub.
    private var guardPendingSinceMs: Long = 0L
    private var pendingSeekTargetMs: Long = 0L
    private var pendingSeekSinceMs: Long = 0L

    // P0 seek (30 Dec 2026): when a DIRECT seek was issued on a
    // direct progressive print (the Range-hang shape), this is its
    // issue time and the ticker's short recovery deadline runs from
    // it ([directSeekRecoveryDue], ~1.5 s) instead of the 12 s
    // buffering window. Zero for manifest/proxy/local seeks and for
    // banked pre-frame/resume seeks, which keep their longer clocks.
    private var pendingSeekDirectHangSinceMs: Long = 0L

    /**
     * 5059 seek-before-frame: a seek tapped while minting/loading
     * (no controller, no frame, unseekable-yet item) banks here
     * with its identity, paints on the seekbar at once
     * (PlayerUiState.pendingSeekMs), and applies at READY.
     * Identity change (new title/episode) clears it; the load it
     * was tapped on keeps it across bundle install.
     */
    private var preFrameSeekMs: Long? = null
    private var preFrameSeekSeason: Int = 0
    private var preFrameSeekEpisode: Int = 0
    private var preFrameSeekTitle: String? = null
    private var preFrameSeekWorkKey: String? = null
    private var preFrameSeekLoadToken: Long = 0L
    private var preFrameSeekAppliedAtMs: Long = 0L

    // Lane P2/P3: latest load intent wins. Every startStreamHandle
    // / startLocalUri / beginBundle bumps this; a seed await that
    // lands for an older token is dropped, never begun over the
    // newer title/episode/quality. The pending identity names
    // the load in flight so a seek tapped while minting binds to
    // THAT work/episode, not the previous bundle still installed.
    private var latestLoadToken: Long = 0L
    private var pendingLoadWorkKey: String? = null
    private var pendingLoadSeason: Int = 0
    private var pendingLoadEpisode: Int = 0
    private var pendingLoadTitle: String? = null

    private fun nextLoadToken(): Long = ++latestLoadToken

    private fun bankPreFrameSeek(targetMs: Long) {
        preFrameSeekMs = targetMs
        preFrameSeekAppliedAtMs = 0L
        // Pending load identity first: while a new episode mints,
        // the installed bundle/UI still name the previous one.
        val bundleTarget = store.bundle.value?.target
        preFrameSeekWorkKey = pendingLoadWorkKey ?: bundleTarget?.workKey
        preFrameSeekSeason = if (pendingLoadEpisode > 0) pendingLoadSeason
            else bundleTarget?.season?.takeIf { it > 0 } ?: _ui.value.currentSeason
        preFrameSeekEpisode = if (pendingLoadEpisode > 0) pendingLoadEpisode
            else bundleTarget?.episode?.takeIf { it > 0 } ?: _ui.value.currentEpisode
        preFrameSeekTitle = pendingLoadTitle ?: _ui.value.pendingTitle
        preFrameSeekLoadToken = if (latestLoadToken > 0L) latestLoadToken else nextLoadToken()
        pendingSeekTargetMs = targetMs
        pendingSeekSinceMs = System.currentTimeMillis()
        pendingSeekDirectHangSinceMs = 0L
        if (targetMs > 0L) resumeGuardMs = targetMs
        lastPlayingPositionMs = targetMs
        _ui.update {
            it.copy(
                positionMs = targetMs,
                ownStartPositionMs = targetMs,
                pendingSeekMs = targetMs,
            )
        }
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK,
            "action seek-pending-banked",
            "targetMs=$targetMs season=$preFrameSeekSeason episode=$preFrameSeekEpisode",
            title = _ui.value.pendingTitle,
        )
    }

    private fun clearPreFrameSeek() {
        if (preFrameSeekMs == null && _ui.value.pendingSeekMs == null) return
        preFrameSeekMs = null
        preFrameSeekWorkKey = null
        preFrameSeekLoadToken = 0L
        preFrameSeekAppliedAtMs = 0L
        _ui.update { it.copy(pendingSeekMs = null) }
    }

    private fun preFrameSeekIdentity(): PreFrameSeekIdentity? =
        preFrameSeekMs?.let {
            PreFrameSeekIdentity(
                workKey = preFrameSeekWorkKey,
                title = preFrameSeekTitle,
                season = preFrameSeekSeason,
                episode = preFrameSeekEpisode,
                loadToken = preFrameSeekLoadToken,
            )
        }

    /** Bank retry/dismiss position BEFORE firstFrameRendered clears (Lane P4). */
    private fun bankRetryPosition(positionMs: Long) {
        val banked = positionMs.coerceAtLeast(0L)
        if (banked > 0L) {
            resumeGuardMs = maxOf(resumeGuardMs, banked)
            lastPlayingPositionMs = banked
        }
        _ui.update {
            it.copy(positionMs = banked, ownStartPositionMs = banked)
        }
    }

    /** Apply the banked seek at READY; clear once landed. */
    private fun applyPendingSeekOnReady(c: Player) {
        // Lane P2 generation gate: a seek from a superseded load
        // never applies on the newer title/episode.
        if (preFrameSeekMs != null &&
            !preFrameSeekGenerationCurrent(preFrameSeekLoadToken, latestLoadToken)
        ) {
            clearPreFrameSeek()
            return
        }
        when (ResumeGuard.pendingSeekAction(
            preFrameSeekMs,
            c.playbackState == Player.STATE_READY,
            c.currentPosition,
        )) {
            ResumeGuard.PendingSeekAction.WAIT -> Unit
            ResumeGuard.PendingSeekAction.CLEAR -> clearPreFrameSeek()
            ResumeGuard.PendingSeekAction.APPLY -> {
                val target = preFrameSeekMs ?: return
                // Throttle re-apply: READY listener + ticker both
                // visit, and an unseekable item must reach the
                // recovery hop — refreshing the pending clock on
                // every visit would starve it forever.
                val now = System.currentTimeMillis()
                if (now - preFrameSeekAppliedAtMs < 2_500L) return
                preFrameSeekAppliedAtMs = now
                DiagnosticsBus.recordAction(
                    DiagnosticsType.PLAYBACK,
                    "action seek-pending-applied-ready",
                    "targetMs=$target fromMs=${c.currentPosition}",
                    title = _ui.value.pendingTitle,
                )
                pendingSeekTargetMs = target
                if (pendingSeekSinceMs <= 0L) pendingSeekSinceMs = now
                c.seekTo(target)
            }
        }
    }

    // Seek timing (27 Dec 2026, observation only): one armed user
    // seek at a time on the monotonic clock, superseded by the next
    // tap, landed by READY/discontinuity/ticker, timed out at 30 s.
    // pendingSeek* above keeps its recovery job untouched.
    private var seekTimingArm: SeekArm? = null
    private var seekTimingSeq: Int = 0
    private var seekHopCount: Int = 0
    private var guardSatisfiedSinceMs: Long = 0L

    /**
     * PL-14 (7 Dec 2026): a rate-limit refusal gets one automatic retry
     * per failed start — the first tap must never end in a dead end. The
     * flag arms the retry and the job is the pending 5 s wait; both are
     * cancelled by a manual Retry, a dismiss, or a new load, and the flag
     * re-arms only when a frame renders, so a retry that
     * fails again cannot loop.
     */
    private var rateLimitAutoRetryUsed: Boolean = false
    private var rateLimitRetryJob: Job? = null
    private var moreRecipeRounds: Int = 0
    private var autoWaveJob: Job? = null

    /**
     * PL-2 (7 Dec 2026): the sheets pause playback while open and resume
     * on close — but only when the sheet caused the pause. A manual
     * pause/play while a sheet is open takes over, so the close must not
     * resume over the viewer's own choice.
     */
    private var sheetPausedPlayback: Boolean = false

    private fun startTicker() {
        tickerJob?.cancel()
        var lastSleepTick = System.currentTimeMillis()
        tickerJob = viewModelScope.launch {
            while (true) {
                // Stacked-Detail bystander: another screen owns the
                // shared player. No clock publish, sleep countdown,
                // stall recovery, autoplay or resume write from here
                // until this screen claims ownership again. The sleep
                // baseline resets so the countdown does not jump by
                // the whole time spent stacked.
                if (!isActiveOwner()) {
                    lastSleepTick = System.currentTimeMillis()
                    delay(500)
                    continue
                }
                val c = controller
                if (c != null && c.isConnected) {
                    val now = System.currentTimeMillis()
                    val bundleForGate = _ui.value.bundle
                    // 3710 backup hop: item carries backup handle.
                    val bundleMediaIds = bundleMediaIds()
                    val currentMediaId = c.currentMediaItem?.mediaId
                    if (!tickerMayPublish(
                            awaitingNewItem, currentMediaId, bundleMediaIds,
                            tickerGateBundleFresh,
                        ) &&
                        currentMediaId != tickerGateAcceptedMediaId &&
                        !tickerGateMayExpire(
                            tickerGateBlockedSinceMs, now,
                            tickerGateBaselineKnown, tickerGateBaselineMediaId,
                            currentMediaId, bundleMediaIds,
                        )
                    ) {
                        if (tickerGateBlockedSinceMs == 0L) tickerGateBlockedSinceMs = now
                        if (!tickerGateBlockedLogged) {
                            tickerGateBlockedLogged = true
                            runCatching {
                                Log.i("RaddPlayer", tickerGateDiagnosticLine("blocked_stale_item"))
                            }
                        }
                        // A load whose item never arrives (mint/load
                        // failure keeps the old item in the service)
                        // must still reach the give-up card: the
                        // deadline below sits after this gate, so a
                        // blocked ticker froze on Loading forever.
                        val requestedAt = loadRequestedAtMs
                        if (tickerGateDeadlineDue(
                                requestedAt, SystemClock.elapsedRealtime(),
                                StartDeadline.GIVE_UP_AFTER_MS,
                            ) && !_ui.value.deadlineGiveUp
                        ) {
                            runCatching {
                                Log.i("RaddPlayer", tickerGateDiagnosticLine("deadline_no_item"))
                            }
                            _ui.update {
                                it.copy(
                                    deadlineGiveUp = true,
                                    tracksKnown = true,
                                    startRequestElapsedMs =
                                        (SystemClock.elapsedRealtime() - (requestedAt ?: 0L))
                                            .coerceAtLeast(0L),
                                )
                            }
                        }
                        if (_ui.value.sleep.mode == SleepMode.COUNTDOWN) applySleep(sleepTimer.onTick(now - lastSleepTick))
                        lastSleepTick = now
                        delay(200)
                        continue
                    }
                    if (tickerGateMayExpire(
                            tickerGateBlockedSinceMs, now,
                            tickerGateBaselineKnown, tickerGateBaselineMediaId,
                            currentMediaId, bundleMediaIds,
                        )
                    ) {
                        tickerGateAcceptedMediaId = currentMediaId
                        runCatching {
                            Log.i("RaddPlayer", tickerGateDiagnosticLine("accepted_new_item"))
                        }
                    }
                    tickerGateBlockedSinceMs = 0L
                    awaitingNewItem = false
                    tickerGateArmedForLoad = false
                    lastPlaybackState = c.playbackState
                    lastPlayWhenReady = c.playWhenReady
                    val wasStarting = _ui.value.startPhase != StartPhase.NONE
                    // The live flag is the staged channel flag OR Media3's
                    // own read: a channel whose playlist carries an end tag
                    // reports false to Media3 and a DVR window as its
                    // duration (Discover Pakistan: 2:00:12). Live never
                    // adopts that window as a duration — the UI gates the
                    // seek bar and the time row on isLive, and a stale VOD
                    // duration must not ride along if the flag flips.
                    // 3677: bundle VOD HLS w/o ENDLIST reports live in
                    // Media3 — staged flag is truth (see policy).
                    val live = PlayerAuditPolicy.isLivePlayback(
                        stagedLiveChannel, c.isCurrentMediaItemLive, bundleForGate != null,
                    )
                    // PL-13 (7 Dec 2026): Media3's own seekability rides
                    // the same tick. A tail-cued MKV reports unseekable
                    // (FLAG_DISABLE_SEEK_FOR_CUES, PlayerExtractors) and
                    // every seekTo on it is a silent no-op — so the seek
                    // surfaces must dim instead of offering dead controls.
                    // PL-16 (same day): the last played position is kept
                    // here, never overwritten by the 0s a stalled load
                    // reports — switchPositionMs falls back to it when the
                    // controller, the resume point and the state all read 0.
                    val position = c.currentPosition
                    // 3487: while the resume guard is pending, the
                    // measured position is the lost one — banking it
                    // here overwrote last-played (and, via the report
                    // below, the stored resume) with 0:05.
                    // 3507: currentPosition reports the REQUESTED seek
                    // target while buffering (2:51 shown, then adjustment
                    // to 0:12). Clearing the guard on that first tick
                    // destroyed it before hop could fire. Only a READY
                    // player holding the guard for 1s proves landing.
                    if (resumeGuardMs > 0L && ResumeGuard.isSatisfied(position, resumeGuardMs)
                        && c.playbackState == Player.STATE_READY
                        && position >= resumeGuardMs) {
                        if (guardSatisfiedSinceMs == 0L) guardSatisfiedSinceMs = now
                        if (now - guardSatisfiedSinceMs >= 1_000L) {
                            if (position > 0) lastPlayingPositionMs = position
                            resumeGuardMs = 0L
                            guardSatisfiedSinceMs = 0L
                        }
                    } else {
                        guardSatisfiedSinceMs = 0L
                        if (resumeGuardMs <= 0L && position > 0) {
                            // Batch8 (3621): a reload that landed near
                            // the start (0:14 under a banked 7:50) must
                            // not overwrite the bank — re-arm the guard
                            // at the bank so enforcement seeks back.
                            // An explicit seek re-banks at its target
                            // (seekTo), so a collapse this far is a
                            // loss, never a viewer decision.
                            if (lastPlayingPositionMs > position + 30_000L && !live) {
                                resumeGuardMs = lastPlayingPositionMs
                            } else {
                                lastPlayingPositionMs = position
                            }
                        }
                    }
                    // 7 Dec 2026 (build 2817): latch seekability (see
                    // seekableLatch) — once this item has reported seekable,
                    // a seek issued while it buffers still goes through.
                    if (c.isCurrentMediaItemSeekable) seekableLatch = true
                    applyPendingSeekOnReady(c)
                    // 3502 field bug (resume FAIL 4th): the one-shot
                    // READY seek in the service can fire while the
                    // item still reports unseekable (or before the
                    // start seek lands) and is then never retried —
                    // playback ran from 0:00 with the guard pending
                    // forever. Enforce the guard here, throttled,
                    // until the playhead actually reaches it.
                    if (ResumeGuard.isPending(position, resumeGuardMs) && !live &&
                        // Guard seek before the first frame or never:
                        // a shown picture must not visibly jump.
                        !_ui.value.firstFrameRendered &&
                        (c.isCurrentMediaItemSeekable || seekableLatch) &&
                        // READY only: re-seeking every second while
                        // a paused far-scrub reload buffers interrupts
                        // the load and resets to black 0:00 (3647).
                        c.playbackState == Player.STATE_READY &&
                        now - lastGuardSeekAtMs >= 1_000L
                    ) {
                        lastGuardSeekAtMs = now
                        c.seekTo(resumeGuardMs)
                    }
                    // 3505: seek-not-landing -> hop print, guard kept.
                    // 3694: recovery also runs while BUFFERING — a hung
                    // seek never reaches READY, so READY-only trapped it.
                    // Landing proof and guard arming stay READY-only
                    // (buffering position is the requested target).
                    if (!live && (c.playbackState == Player.STATE_READY ||
                            c.playbackState == Player.STATE_BUFFERING)
                    ) {
                        val readyNow = c.playbackState == Player.STATE_READY
                        val seekableNow = c.isCurrentMediaItemSeekable || seekableLatch
                        if (readyNow && ResumeGuard.isPending(position, resumeGuardMs)) {
                            if (guardPendingSinceMs == 0L) guardPendingSinceMs = now
                        } else if (readyNow) {
                            guardPendingSinceMs = 0L
                        }
                        if (readyNow && pendingSeekSinceMs > 0L &&
                            kotlin.math.abs(position - pendingSeekTargetMs) <= 5_000L
                        ) {
                            // Observed landing: an explicit seek below
                            // the guard now clears it (not on request).
                            if (pendingSeekTargetMs < resumeGuardMs) resumeGuardMs = 0L
                            pendingSeekTargetMs = 0L
                            pendingSeekSinceMs = 0L
                            pendingSeekDirectHangSinceMs = 0L
                            // A landed seek refunds the hop budget:
                            // successful far seeks must not spend the
                            // recovery allowance for the rest of the
                            // title (device flaw 29 Dec 2026).
                            seekHopCount = 0
                            directSeekReloadUsed = false
                        }
                        // No-Range skip: a resume/seekReload prefix
                        // download is not a failed landing. Arm on
                        // first sight (initial resume never passed
                        // through seekReload), then suppress recovery
                        // while bytes advance inside the deadline.
                        if (noRangeSkipDeadlineAtMs <= 0L &&
                            resumeGuardMs > 0L && !live
                        ) {
                            armNoRangeSkip(
                                targetMs = resumeGuardMs,
                                active = _ui.value.activeRendition,
                                durationMs = c.duration.takeIf { it > 0L }
                                    ?: _ui.value.durationMs,
                                measuredBytesPerSec = _ui.value.loaderSpeedBps,
                            )
                        }
                        val skipProgressing = noRangeSkipProgressing(
                            SystemClock.elapsedRealtime(),
                        )
                        val guardHop = !skipProgressing && resumeGuardMs > 0L &&
                            !_ui.value.firstFrameRendered &&
                            ResumeGuard.seekRecoveryDue(
                            resumeGuardMs, position, guardPendingSinceMs, now,
                            seekableNow, buffering = !readyNow,
                        )
                        val scrubHop = !skipProgressing && !guardHop &&
                            pendingSeekSinceMs > 0L &&
                            (directSeekRecoveryDue(
                                pendingSeekTargetMs, position,
                                pendingSeekSinceMs, pendingSeekDirectHangSinceMs,
                                now, buffering = !readyNow,
                            ) || ResumeGuard.seekRecoveryDue(
                                pendingSeekTargetMs, position, pendingSeekSinceMs, now,
                                seekableNow, buffering = !readyNow,
                            ))
                        if ((guardHop || scrubHop) && !seekProxyActive &&
                            seekReload(if (scrubHop) pendingSeekTargetMs else resumeGuardMs)
                        ) {
                            clearPreFrameSeek()
                            guardPendingSinceMs = 0L
                            pendingSeekTargetMs = 0L
                            pendingSeekSinceMs = 0L
                            pendingSeekDirectHangSinceMs = 0L
                        } else if ((guardHop || scrubHop) &&
                            _ui.value.nextPrintHandle != null &&
                            seekHopCount < ResumeGuard.MAX_SEEK_HOPS
                        ) {
                            if (scrubHop) resumeGuardMs = pendingSeekTargetMs
                            seekHopCount++
                            guardPendingSinceMs = 0L
                            pendingSeekTargetMs = 0L
                            pendingSeekSinceMs = 0L
                            pendingSeekDirectHangSinceMs = 0L
                            lastGuardSeekAtMs = 0L
                            seekableLatch = false
                            clearPreFrameSeek()
                            tryNextPrint()
                        } else if (guardHop || scrubHop) {
                            // No remedy left (proxy already active, no
                            // next print / hops spent): stop re-firing;
                            // watchdog/give-up owns a truly dead load.
                            clearPreFrameSeek()
                            pendingSeekTargetMs = 0L
                            pendingSeekSinceMs = 0L
                            pendingSeekDirectHangSinceMs = 0L
                            guardPendingSinceMs = 0L
                        }
                    }
                    // Seek timing fallback: the READY and
                    // discontinuity callbacks land first; this visit
                    // catches what they missed and expires a stale arm.
                    checkSeekLanding(c, "ticker")
                    checkSeekTimeout()
                    // Known audio-only never renders a
                    // local frame: READY is their honest start
                    // (same exception as StartDeadline.provenStart),
                    // so their clock unfreezes here instead of
                    // sitting at own start forever after a load
                    // reset firstFrameRendered.
                    val tickerTrackGroups = c.currentTracks.groups
                    // Video group present but none selected =
                    // unsupported/failed video, not audio-only.
                    val knownAudioOnlyNow = StartDeadline.knownAudioOnly(
                        trackGroupCount = tickerTrackGroups.size,
                        hasVideoGroup = tickerTrackGroups.any { group ->
                            group.type ==
                                androidx.media3.common.C.TRACK_TYPE_VIDEO
                        },
                        videoDisabledByUser = _ui.value.audioOnly ||
                            c.trackSelectionParameters.disabledTrackTypes
                                .contains(
                                    androidx.media3.common.C.TRACK_TYPE_VIDEO,
                                ),
                    )
                    val provenNoFrameStart =
                        c.playbackState == Player.STATE_READY &&
                            knownAudioOnlyNow
                    // The one display position this tick: chrome gets
                    // it floored to 500 ms steps (positionMs below),
                    // the subtitle overlay gets it raw on its own
                    // flow — cues read from the floored clock landed
                    // ~700 ms late (floor remainder + ticker visit).
                    val displayClockMs = tickerClockMs(
                        _ui.value.firstFrameRendered || provenNoFrameStart,
                        _ui.value.ownStartPositionMs,
                        ResumeGuard.displayPositionMs(
                            position, pendingSeekTargetMs,
                            pendingSeekSinceMs, now,
                            resumeGuardMs,
                            c.playbackState == Player.STATE_READY,
                        ),
                    )
                    if (customSubtitleFile != null) {
                        _subtitleClockMs.value = subtitleClockMs(displayClockMs)
                    }
                    _ui.update {
                        // 3669: some prints report duration unset while
                        // contentDuration knows it — take either before
                        // keeping the stale/zero value that froze the
                        // seekbar at 0:00 / -0:00.
                        val duration = PlayerAuditPolicy.resolveDurationMs(
                            live, c.duration, c.contentDuration, it.durationMs,
                        )
                        if (duration > 0L && !live) {
                            activeResumeMapKey?.let { key -> learnedDurationByScope[key] = duration }
                        }
                        // MX #4: the Skip button follows the playhead — the
                        // segment whose window holds this position (see the
                        // copy below).
                        val skipCandidate = activeSegment(
                            it.bundle?.segments.orEmpty(), position,
                        )?.takeIf { skipTargetMs(it, duration) != null }
                        it.copy(
                            // 3718: ticker is the isPlaying truth — a missed
                            // callback (reopen-skip) must not leave auto-PiP
                            // disarmed over playing video.
                            isPlaying = c.isPlaying,
                            playWhenReady = c.playWhenReady,
                            // 3856: buffering truth from the controller
                            // every tick, not only listener callbacks —
                            // a missed READY left "Buffering..." over
                            // playing, advancing video.
                            isBuffering = c.playbackState == Player.STATE_BUFFERING &&
                                c.playWhenReady && !c.isPlaying,
                            isBufferingPaused = c.playbackState == Player.STATE_BUFFERING &&
                                !c.playWhenReady,
                            startElapsedMs = if (c.isPlaying) 0 else it.startElapsedMs,
                            // Quantized: raw byte count changed every
                            // 200ms tick and recomposed whole chrome.
                            loaderBytes = store.loaderBytesTransferred.get() / 1_048_576L * 1_048_576L,
                            loaderSpeedBps = com.raddstream.app.player.loaderSpeedBps(
                                loaderPrevBytes, loaderPrevAtMs,
                                store.loaderBytesTransferred.get(), now,
                            ).also {
                                if (now - loaderPrevAtMs >= 1_000L) {
                                    loaderPrevBytes = store.loaderBytesTransferred.get()
                                    loaderPrevAtMs = now
                                }
                            }?.let { bps -> bps / 131_072L * 131_072L }
                                ?: it.loaderSpeedBps.takeIf { now - loaderPrevAtMs < 3_000L },
                            deadlineGiveUp = if (c.isPlaying) false else it.deadlineGiveUp,
                            firstFrameRendered = it.firstFrameRendered ||
                                provenNoFrameStart,
                            // Clock-no-frame rule: before this load's
                            // first frame the published clock stays
                            // frozen at own start; the raw controller
                            // position is debug-row truth only (the
                            // watchdog row below carries it).
                            // Glitch fix: publish clock at 500ms
                            // steps; seekbar interpolates between.
                            // Raw 200ms position recomposed whole
                            // chrome 5x/s (CPU/FPS jank). The
                            // subtitle overlay reads the unfloored
                            // displayClockMs on its own flow instead.
                            positionMs = chromeClockMs(displayClockMs),
                            bufferedMs = tickerClockMs(
                                it.firstFrameRendered || provenNoFrameStart,
                                it.ownStartPositionMs,
                                bufferedOf(c) / 1_000L * 1_000L,
                            ),
                            durationMs = duration,
                            // F29 (Batch B): the live flag rides the same tick
                            // as the position — a live window stays live for
                            // the whole stream, and a VOD never flips to it.
                            isLive = live,
                            mediaSeekable = c.isCurrentMediaItemSeekable,
                            // P-3: the notice card's elapsed line counts from
                            // the request (Play press), so the resolve wait is
                            // counted too — published on every tick, whatever
                            // the start clock (which arms only once Media3
                            // holds a URL) says. Zero until a load is
                            // requested, and zero again after a first frame.
                            startRequestElapsedMs = loadRequestedAtMs?.let { requestedAt ->
                                quantizedStartElapsedMs(
                                    SystemClock.elapsedRealtime() - requestedAt,
                                )
                            } ?: 0,
                            // MX #4: the Skip button follows the playhead —
                            // the segment whose window holds this position,
                            // and only when a jump target is known (an
                            // open-ended window in a file of unknown
                            // duration has nowhere to jump to, so the
                            // button stays hidden instead of seeking
                            // nowhere). The ticker visits every 200 ms,
                            // and every window is seconds long, so no
                            // window is ever missed between ticks.
                            // PL-3 (player polish): a dismissed Skip pill stays
                            // dismissed while its window is still the active
                            // one; a new window (or none) clears the
                            // dismissal, so the next episode's intro still
                            // offers its skip. Same rule for the Next-episode
                            // pill: the dismissal clears when the last-30s
                            // window closes, so seeking back into it offers
                            // the pill again.
                            activeSkipSegment =
                                if (skipCandidate == it.dismissedSkipSegment) null else skipCandidate,
                            dismissedSkipSegment =
                                if (skipCandidate != it.dismissedSkipSegment) null else it.dismissedSkipSegment,
                            nextEpisodePillDismissed =
                                if (!showInPlaybackNext(position, duration, it.nextEpisodeTitle != null, it.isEnded, it.locked)) {
                                    false
                                } else {
                                    it.nextEpisodePillDismissed
                                },
                        )
                    }
                    // No-frame-advancing watchdog (28 Dec 2026):
                    // play intent + READY clock really advancing +
                    // no rendered frame for >4 s is audio/clock
                    // over poster/black (Dalimb). Error/retry wave
                    // plus a debug row, never a silent moving
                    // clock. Two waves per title/episode scope,
                    // then the honest give-up card; a frame or a
                    // scope change re-arms the budget. Live,
                    // known audio-only has no local
                    // frame to wait for and never trip it.
                    val watchdogEligible = noFrameWatchdogArmed &&
                        DownloadedLocalPolicy.watchdogEligible(isDownloadedLocalNow()) &&
                        c.playWhenReady && !live &&
                        !_ui.value.firstFrameRendered &&
                        !knownAudioOnlyNow &&
                        c.playbackState == Player.STATE_READY &&
                        !_ui.value.isEnded && _ui.value.giveUp == null &&
                        !_ui.value.deadlineGiveUp && !_ui.value.autoWavePending
                    if (!watchdogEligible) {
                        noFrameAdvancingSinceMs = 0L
                    } else if (noFrameAdvancingSinceMs == 0L ||
                        position < noFrameAdvancingStartPositionMs
                    ) {
                        noFrameAdvancingSinceMs = now
                        noFrameAdvancingStartPositionMs = position
                    } else if (noFrameAdvancingDue(
                            playWhenReady = c.playWhenReady,
                            firstFrameRendered = _ui.value.firstFrameRendered,
                            sinceMs = noFrameAdvancingSinceMs,
                            startPositionMs = noFrameAdvancingStartPositionMs,
                            nowMs = now,
                            positionMs = position,
                        )
                    ) {
                        val advancingMs = now - noFrameAdvancingSinceMs
                        noFrameAdvancingSinceMs = 0L
                        noFrameWatchdogFires++
                        DiagnosticsBus.recordPlayback(
                            severity = DiagnosticsSeverity.ERROR,
                            summary = "no-frame-advancing",
                            title = _ui.value.pendingTitle,
                            detail = "rawPositionMs=$position " +
                                "ownStartMs=${_ui.value.ownStartPositionMs} " +
                                "advancingMs=$advancingMs " +
                                "fire=$noFrameWatchdogFires",
                            error = "no-frame-advancing",
                        )
                        if (noFrameWatchdogFires <= 2) {
                            retryCurrentCandidates(autoWave = true)
                        } else {
                            _ui.update {
                                it.copy(deadlineGiveUp = true, tracksKnown = true)
                            }
                        }
                    } else if (now - noFrameAdvancingSinceMs >
                        NO_FRAME_ADVANCING_AFTER_MS
                    ) {
                        // Window passed without real advance: a
                        // slow start, not a black running copy.
                        // Re-baseline so a later advance is judged
                        // inside its own window.
                        noFrameAdvancingSinceMs = now
                        noFrameAdvancingStartPositionMs = position
                    }
                    // A-B repeat (§5 P14): the ticker already visits every 200 ms, so
                    // it is the clock — when the playhead reaches B, seek back to A.
                    // The re-arm window inside the policy keeps a seek still in flight
                    // from being re-issued on every visit.
                    val loopTo = loopTargetMs(
                        _ui.value.positionMs, _ui.value.abRepeat, lastAbLoopAtMs,
                        SystemClock.elapsedRealtime(),
                    )
                    if (loopTo != null) {
                        lastAbLoopAtMs = SystemClock.elapsedRealtime()
                        seekTo(loopTo, bankDurable = false, timingUser = false)
                    }
                    // The start deadline (§5 P5): the ticker already visits every 200 ms, so
                    // it is the clock — no second thread. A first frame disarms the attempt
                    // and records how long the start took, but only when the player really
                    // was starting: a quality switch mid-scene must not overwrite the
                    // route-open measurement with a near-zero one. The frame test is
                    // READY only, never a known duration: a stalled copy can know its
                    // duration from the playlist or file header while the picture is
                    // still black, and the old `isPlaying || duration > 0` test disarmed
                    // the deadline on that alone — the Pushpa 2 retest buffered forever
                    // with no error and no give-up card.
                    // Salaar (2026-11-13): the start clock arms here, when
                    // Media3 has a URL — not at Play press. The first
                    // connected tick where the player is no longer IDLE is
                    // the first moment it is loading an address; before
                    // that the service is still starting and the redirector
                    // has not been handed a media item, so the seconds
                    // between the tap and the load are not the load's. A
                    // slow server resolve (measured 5.7–10.4 s cold,
                    // ceiling ~20 s) must not spend the give-up budget
                    // before the player has anything to play. If the load
                    // never reaches Media3 at all, the clock backdates to
                    // the request once thirty seconds have passed, so the
                    // give-up still fires on the normal path instead of
                    // waiting forever.
                    if (startClockPending) {
                        if (c.playbackState != Player.STATE_IDLE) {
                            startAttemptAtMs = SystemClock.elapsedRealtime()
                            startClockPending = false
                        } else {
                            // A mutable property cannot be smart-cast, so
                            // the request instant is read once, locally.
                            val requestedAt = loadRequestedAtMs
                            if (requestedAt != null &&
                                SystemClock.elapsedRealtime() - requestedAt >=
                                StartDeadline.GIVE_UP_AFTER_MS
                            ) {
                                startAttemptAtMs = requestedAt
                                startClockPending = false
                            }
                        }
                    }
                    val attemptAt = startAttemptAtMs
                    if (attemptAt != null) {
                        val elapsed = SystemClock.elapsedRealtime() - attemptAt
                        // Lane4b/P0-2: rendered frame, not READY —
                        // READY+isPlaying included. A black copy can
                        // sit READY with audio advancing; that arm
                        // disarmed the deadline and reported the
                        // link played. Only known audio-only (tracks
                        // known, no selected video) keeps
                        // the READY exception: no local frame will
                        // ever render for them.
                        val trackGroups = c.currentTracks.groups
                        // Video group present but none selected =
                        // unsupported/failed video, not audio-only.
                        val knownAudioOnly = StartDeadline.knownAudioOnly(
                            trackGroupCount = trackGroups.size,
                            hasVideoGroup = trackGroups.any { group ->
                                group.type ==
                                    androidx.media3.common.C
                                        .TRACK_TYPE_VIDEO
                            },
                            videoDisabledByUser = _ui.value.audioOnly ||
                                c.trackSelectionParameters
                                    .disabledTrackTypes.contains(
                                        androidx.media3.common.C
                                            .TRACK_TYPE_VIDEO,
                                    ),
                        )
                        val firstFrame = StartDeadline.provenStart(
                            renderedFirstFrame =
                                renderedFirstFrameThisAttempt,
                            playbackState = c.playbackState,
                            knownAudioOnly = knownAudioOnly,
                        )
                        if (firstFrame) {
                            // Lane4b: proven start arms/clears here
                            // too — the audio-only READY path
                            // never fires onRenderedFirstFrame.
                            rateLimitAutoRetryUsed = false
                            if (_ui.value.giveUp != null) dismissGiveUp()
                            if (_ui.value.connectionError != null) {
                                _ui.update {
                                    it.copy(connectionError = null)
                                }
                            }
                            // Render-exact: the frame callback's own
                            // instant wins over this 200 ms visit; the
                            // audio-only READY exception keeps
                            // the ticker instant (no frame renders).
                            val frameNowMs = firstFrameNowMs(
                                renderedFirstFrame = renderedFirstFrameThisAttempt,
                                renderedAtMs = renderedFirstFrameAtMs,
                                tickerNowMs = SystemClock.elapsedRealtime(),
                            )
                            val tapFrameMs = com.raddstream.app.player.tapToFirstFrameMs(
                                loadRequestedAtMs,
                                frameNowMs,
                                (frameNowMs - attemptAt).coerceAtLeast(0L),
                            )
                            runCatching {
                                Log.i(
                                    "RaddTiming",
                                    firstFrameLine(
                                        tapFrameMs = tapFrameMs,
                                        cold = wasStarting,
                                        bufferAheadMs = bufferAheadMs(
                                            seekBufferedEdgeMs(c.bufferedPosition),
                                            c.currentPosition,
                                        ),
                                    ),
                                )
                            }
                            startAttemptAtMs = null
                            // P-3: the request instant is spent — a stale one
                            // would keep the notice's elapsed line growing
                            // after playback starts, and the backdate fallback
                            // only reads it while the clock is still pending.
                            loadRequestedAtMs = null
                            _ui.update {
                                it.copy(
                                    startElapsedMs = 0,
                                    startRequestElapsedMs = 0,
                                    lastFirstFrameMs = if (wasStarting) tapFrameMs else it.lastFirstFrameMs,
                                    firstFrameWindowMs = if (wasStarting) {
                                        com.raddstream.app.player.recordFirstFrame(
                                            it.firstFrameWindowMs, tapFrameMs,
                                        )
                                    } else {
                                        it.firstFrameWindowMs
                                    },
                                    deadlineGiveUp = false,
                                    firstFrameRendered = true,
                                )
                            }
                            // The link played: one `played` report per handle (Session
                            // 123). The first frame is the proof — a stalled copy can
                            // know its duration from the header while the picture is
                            // still black, so duration alone never counts. Best-effort
                            // and silent; a failed report is dropped, never shown.
                            reportLinkPlayedOnce(tapFrameMs)
                            reportRecipePlayedAfterFrame()
                        } else {
                            // No-Range resume skip still downloading
                            // its prefix: the give-up waits for the
                            // scaled deadline instead of declaring a
                            // progressing start dead at 90 s.
                            val giveUpAfterMs = if (
                                noRangeSkipProgressing(
                                    SystemClock.elapsedRealtime(),
                                )
                            ) {
                                maxOf(
                                    StartDeadline.GIVE_UP_AFTER_MS,
                                    noRangeSkipDeadlineAtMs - attemptAt,
                                )
                            } else {
                                StartDeadline.GIVE_UP_AFTER_MS
                            }
                            _ui.update {
                                it.copy(
                                    // Quantized to 1 s: raw ms changed
                                    // every 200 ms tick and recomposed
                                    // the whole chrome while starting.
                                    // Give-up below still reads raw.
                                    startElapsedMs = quantizedStartElapsedMs(elapsed),
                                    deadlineGiveUp = elapsed >= giveUpAfterMs && it.activeRendition?.playback?.streamId != "local" && !isLocalPlaybackUri(it.activeRendition?.playback?.playUrl.orEmpty()),
                                    // 3902: timeout settles tracks as
                                    // unavailable, not Checking forever.
                                    tracksKnown = it.tracksKnown ||
                                        elapsed >= giveUpAfterMs,
                                )
                            }
                            // The link never produced a first frame before the
                            // deadline: one `failed` report per attempt (Session 123).
                            // This is the dead-link signal the server's link-health
                            // axis is built on — the give-up card the viewer sees is
                            // the same event, reported once, at the same moment.
                            if (elapsed >= giveUpAfterMs &&
                                failedReportAttemptAtMs != attemptAt
                            ) {
                                failedReportAttemptAtMs = attemptAt
                                reportLinkFailedOnce(elapsed)
                            }
                        }
                    }
                    // H4 R7: a rendition abandoned mid-playback (after the first frame). The
                    // service recorded it in the store slot when the failover machine hopped
                    // or handed off; consume it once here and report it — best-effort and
                    // silent, like every other link report — so the server banks the dead
                    // winner and the next press does not re-serve it. This sits outside the
                    // start-attempt block above on purpose: after the first frame lands,
                    // `startAttemptAtMs` is null and that block never runs again.
                    store.midPlaybackFailure.value?.let { failure ->
                        store.clearMidPlaybackFailure()
                        viewModelScope.launch {
                            catalogRepository.reportLink(
                                handle = failure.handle,
                                event = "failed",
                                error = failure.summary,
                                failureClass = failure.failureClass,
                            )
                        }
                    }
                    // Sleep timer advance + fade (player volume = user volume × fade factor)
                    if (_ui.value.sleep.mode == SleepMode.COUNTDOWN) {
                        val tick = sleepTimer.onTick(now - lastSleepTick)
                        applySleep(tick)
                    }
                    tickBingePreload(
                        _ui.value.positionMs,
                        _ui.value.durationMs,
                        isPlaying = _ui.value.isPlaying,
                        isReady = !_ui.value.isBuffering,
                        bufferedAheadMs = (_ui.value.bufferedMs - _ui.value.positionMs)
                            .coerceAtLeast(0L),
                    )
                    // The playhead is NOT reported from here. This ticker only runs while the player
                    // screen is composed, so pumping the cache from it stops the moment the viewer
                    // backgrounds the app — and at this clock it would ask the engine for a task
                    // lookup five times a second. PlaybackService owns the feed: it lives as long as
                    // the audio does, and it ticks the cache on the cache's own cadence.
                    // The account's own heartbeat: one report per fifteen seconds at most, and
                    // the gate is a boolean read, so this tick costs nothing when it is not due.
                    if (c.isPlaying && !live) {
                        // 3487: bank the guard while it is pending,
                        // never the lost measured position.
                        val bankedMs = ResumeGuard.bankedPositionMs(
                            resumeGuardMs, c.currentPosition,
                        ) ?: c.currentPosition
                        reportResume(c, bankedMs, forced = false)
                        // A local file has no sync scope, so reportResume
                        // returns early for it — but the durable local store
                        // still has to track playback, or a force-stop
                        // mid-playback leaves the last pause's value standing
                        // (2829 Test 4: paused at 2:00, offered 4:30).
                        rememberLocalPosition(c, bankedMs, forced = false)
                    }
                    lastSleepTick = now
                    // P12 (round 2): the stuck-rebuffer clock. The ticker
                    // already visits every 200 ms, so it is the clock — no
                    // second thread. A stall is buffering with no playback
                    // outside the start phase (the start path has its own
                    // deadline card); past 5 s the state flips and the
                    // stuck card replaces the bare plate. The clock stamps
                    // on the first stalled tick and clears the moment the
                    // stall ends, so a stall that clears and returns is a
                    // new stall.
                    val s = _ui.value
                    val stalled = s.isBuffering && !s.isPlaying && s.startPhase == StartPhase.NONE
                    if (stalled) {
                        val since = bufferingSinceMs ?: SystemClock.elapsedRealtime().also { bufferingSinceMs = it }
                        // Video-audit #6 (27 Nov 2026): a live stall gets
                        // the longer clock — a live start legitimately
                        // buffers 6–12 s while the resolve mints, so the
                        // 5 s VOD clock cried "slow connection" on a start
                        // that was succeeding.
                        if (!s.stuckBuffering && isStuckBuffering(SystemClock.elapsedRealtime() - since, s.isLive)) {
                            _ui.update { it.copy(stuckBuffering = true) }
                        }
                    } else if (s.stuckBuffering || bufferingSinceMs != null) {
                        bufferingSinceMs = null
                        _ui.update { it.copy(stuckBuffering = false) }
                    }
                }
                delay(200)
            }
        }
    }

    private fun bufferedOf(c: MediaController): Long =
        if (c.bufferedPosition > 0) c.bufferedPosition else c.currentPosition

    // Seek timing helpers (observation only): arm, stamp, land,
    // time out, clear. None of them seeks, reloads, or touches
    // playback state; a logging failure can never break a seek.
    private fun armSeekTiming(c: MediaController, targetMs: Long): SeekArm {
        val seq = ++seekTimingSeq
        seekTimingArm?.let { old ->
            runCatching { Log.i("RaddTiming", seekSupersededLine(old.seq, seq)) }
        }
        val arm = newSeekArm(
            seq = seq,
            requestElapsedMs = SystemClock.elapsedRealtime(),
            fromMs = c.currentPosition,
            targetMs = targetMs,
            rawBufferedPositionMs = c.bufferedPosition,
            playWhenReady = c.playWhenReady,
        )
        seekTimingArm = arm
        runCatching { Log.i("RaddTiming", seekRequestLine(arm)) }
        return arm
    }

    /** Stamp the serving path; only the arm for that target moves. */
    private fun stampSeekTimingPath(path: SeekPath, targetMs: Long) {
        val arm = seekTimingArm ?: return
        if (arm.targetMs == targetMs) seekTimingArm = arm.copy(path = path)
    }

    private fun checkSeekLanding(c: MediaController, via: String): Boolean {
        val arm = seekTimingArm ?: return false
        val positionMs = c.currentPosition
        if (!seekLanded(arm, positionMs, c.playbackState == Player.STATE_READY)) {
            return false
        }
        seekTimingArm = null
        runCatching {
            Log.i(
                "RaddTiming",
                seekLandedLine(
                    arm = arm,
                    landedElapsedMs = SystemClock.elapsedRealtime(),
                    positionMs = positionMs,
                    bufferedEdgeMs = seekBufferedEdgeMs(c.bufferedPosition),
                    via = via,
                ),
            )
        }
        return true
    }

    private fun checkSeekTimeout() {
        val arm = seekTimingArm ?: return
        val nowMs = SystemClock.elapsedRealtime()
        if (!isSeekTimeout(arm, nowMs)) return
        seekTimingArm = null
        runCatching {
            Log.i("RaddTiming", seekTimeoutLine(arm, nowMs - arm.requestElapsedMs))
        }
    }

    /**
     * A new load supersedes a pending seek timing, silently — except
     * the print hop's own load, which is that seek's landing path:
     * clearing it there would leave the hop with no outcome at all.
     */
    private fun clearSeekTimingForLoad(overrideMs: Long?) {
        val arm = seekTimingArm ?: return
        if (arm.path == SeekPath.PRINT_HOP && overrideMs != null &&
            overrideMs == arm.targetMs
        ) {
            return
        }
        seekTimingArm = null
    }

    // ── Link reports (Session 123) ────────────────────────────────────────────

    /**
     * The handle this playback is streaming through, or null for local files.
     * A local file's rendition carries the literal streamId "local"
     * ([startLocalUri]) — that is not a server handle, so it never reaches
     * the link-report endpoint (3 Dec 2026, inventory 1-21: reporting it
     * answered 400).
     */
    private fun currentReportHandle(): String? =
        store.activeRendition()?.playback?.streamId
            ?.takeIf { it.isNotBlank() && it != "local" }

    /**
     * One `played` report per handle: the first frame is the proof the link
     * works. Runs in the background and never touches the UI — a failed report
     * is dropped by the repository, never shown and never retried.
     */
    private fun reportLinkPlayedOnce(firstFrameMs: Long) {
        val handle = currentReportHandle() ?: return
        if (playedReportHandle == handle) return
        playedReportHandle = handle
        viewModelScope.launch {
            catalogRepository.reportLink(
                handle = handle,
                event = "played",
                latencyMs = firstFrameMs.toInt().coerceAtLeast(0),
            )
        }
    }

    /**
     * One `failed` report per attempt: the give-up deadline passed with no
     * first frame. Same best-effort rule as [reportLinkPlayedOnce].
     */
    private fun reportLinkFailedOnce(elapsedMs: Long) {
        val handle = currentReportHandle() ?: return
        // No frame came: the staged recipe vote for this handle dies
        // here, it must never land on a later re-open.
        store.clearPendingPlayedReport(handle)
        // Session 155 (S2): the give-up report carries the exact Media3
        // start error when the service recorded one, so the server names
        // why the file never produced a frame. Without it the report only
        // says the start timed out, which is the symptom, not the cause.
        val startError = store.lastStartError.value?.takeIf { it.isNotBlank() }
        // The closed beacon class rides failureClass — ranking strikes
        // on the class. No recorded player error means the load simply
        // hung past the deadline: that class is timeout, honestly.
        val failureClass = store.lastStartErrorClass.value
            ?.takeIf { it.isNotBlank() } ?: "timeout"
        viewModelScope.launch {
            catalogRepository.reportLink(
                handle = handle,
                event = "failed",
                latencyMs = elapsedMs.toInt().coerceAtLeast(0),
                error = startError ?: "Playback did not start",
                failureClass = failureClass,
            )
        }
    }

    /**
     * Send the staged recipe `played` report — called ONLY from a
     * rendered first frame or the audio-only proven start.
     * Consume-once per handle in the store, so the ticker and the
     * frame callback can both call it and exactly one report (or
     * none, when the frame belongs to another copy) ever leaves.
     * The report names the minted band, not the wished rung.
     */
    private fun reportRecipePlayedAfterFrame() {
        val handle = currentReportHandle() ?: return
        val pending = store.consumePendingPlayedReport(handle) ?: return
        viewModelScope.launch {
            recipeRunner().reportPlayed(
                pending.plan.copy(band = pending.mintedBand ?: pending.plan.band),
                pending.recipe,
            )
        }
    }

    /**
     * One quality toast naming the ACTUAL band that loaded (minted
     * band when a mint happened, rung band on the handle path) —
     * never the wish. A step-down / not-offered step speaks exactly
     * once per requested->actual step; a plain pick names its band.
     */
    private fun emitQualityToast(
        auto: Boolean,
        actualBand: String,
        stepDownFromBand: String?,
        unavailableFromBand: String?,
        fromStepDown: Boolean,
    ) {
        val requested = unavailableFromBand ?: stepDownFromBand
        if (requested != null) {
            if (manualStepDownToasts.tryShow(requested, actualBand)) {
                val text = ManualQualityFallbackPolicy.stepDownMessage(
                    requested, actualBand, actualBand,
                    slow = stepDownFromBand != null,
                )
                viewModelScope.launch { _events.emit(PlayerEvent.Message(text)) }
            }
            return
        }
        if (!fromStepDown) {
            val label = if (auto) "Auto"
                else PlayerAuditPolicy.qualityBandLabel(actualBand) ?: "current version"
            viewModelScope.launch { _events.emit(PlayerEvent.Message("Quality: $label")) }
        }
    }

    // ── Play entry points ────────────────────────────────────────────────────────

    /**
     * Route path `player/{streamId}/{title}`: one opaque handle of ours. The address the
     * player loads is our own redirector for that handle, built here — never a URL that
     * came from a scraper, and never one that names where the file lives.
     */
    fun startStreamHandle(streamId: String, title: String, startOverrideMs: Long? = null, isQualitySwitch: Boolean = false) {
        claimPlayerOwnership()
        PlayerOwnership.claimMedia(ownerId)
        // Lane P3: latest-wins load token + own-start seed BEFORE
        // any await. A slower seed for an older tap must never
        // begin over this one; the clock paints this load's own
        // start (override, else known scope resume) at once.
        val loadToken = nextLoadToken()
        val stagedScope = store.peekWorkRef(streamId)
        pendingLoadWorkKey = stagedScope?.workRef
        pendingLoadSeason = stagedScope?.season ?: 0
        pendingLoadEpisode = stagedScope?.episode ?: 0
        pendingLoadTitle = title.takeIf { it.isNotBlank() }
        val knownResumeMs = resumeByTarget[
            resumeMapKey(streamId, stagedScope, stagedScope?.season ?: 0, stagedScope?.episode ?: 0)
        ]
        val ownStartSeedMs = streamHandleOwnStartSeedMs(startOverrideMs, knownResumeMs)
        if (!isQualitySwitch) {
            explicitPlayIntent = true
            armTickerGateForNewItem()
        } else { awaitingNewItem = true; tickerGateArmedForLoad = true }
        // 27 Dec shared-position: a new title must not paint the
        // previous title's position/duration while its bundle
        // loads (or fails). Quality switch keeps the scene.
        if (!isQualitySwitch) {
            // Same handle, different title/episode is still a new
            // title: its clock starts at its own resume (seeded in
            // beginBundle), never the previous title's position.
            resumeGuardMs = ownStartSeedMs
            lastPlayingPositionMs = ownStartSeedMs
            loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
            _ui.update {
                it.copy(
                    positionMs = ownStartSeedMs, ownStartPositionMs = ownStartSeedMs,
                    durationMs = 0L, catalogDurationMs = 0L,
                    bufferedMs = ownStartSeedMs, isPlaying = false, playWhenReady = true,
                    firstFrameRendered = false,
                    deadlineGiveUp = false, lastFirstFrameMs = null,
                )
            }
        } else if (startOverrideMs != null) {
            // Quality switch: seed own-start at the switch place
            // synchronously, before the seed await / first frame.
            bankRetryPosition(ownStartSeedMs)
        }
        // Resume memory is scope-keyed: another episode/work reusing this
        // handle reads its own entry and cannot inherit this one's position.
        // The title is known at the tap: publish it before the seed await,
        // so the top bar never falls back to the generic brand name while
        // the resume lookup runs (3472: reopen showed the generic app title).
        if (title.isNotBlank()) _ui.update { it.copy(pendingTitle = title) }
        viewModelScope.launch {
            // Session 126 (audit bug d): re-seed BEFORE the early-return guard — the
            // position may have moved on another device since this handle was opened,
            // and the old code returned without ever asking. The seed only writes
            // when the fresh row is strictly later (see ResumeSeed.newerSeed).
            // A hung resume lookup must never hold back Play: the seed is a
            // nicety, and five seconds without an answer means playing from
            // the start instead of waiting on a row.
            seedResumeFromStoredPositions(streamId, startOverrideMs, syncTimeoutMs = 5_000)
            if (!loadTokenIsLatest(loadToken, latestLoadToken)) {
                // Never silent: a crowned winner dropped here
                // looked exactly like a host no-start on device.
                Log.i("RaddPlayer", "startStreamHandle dropped stale load token")
                return@launch
            }
            val scope = store.peekWorkRef(streamId)
            val currentBundle = _ui.value.bundle
            // A failed attempt never skips: Play again on the same
            // handle after give-up/error must reload, not sit on
            // the dead item (checker 5085 play-fail class).
            val attemptFailed = _ui.value.giveUp != null || _ui.value.deadlineGiveUp ||
                _ui.value.connectionError != null || _ui.value.isOffline
            // Filesunny 409: Detail preload already began the staged
            // stream bundle, so Play skipped beginBundle and never
            // reached mint-before-stream; the staged URL then 409s.
            // No first frame + a mintable staged plan = do not skip.
            val mintableStagedPlan = store.peekRecipePlan(streamId)
            Log.i("RaddPlayer", "startStreamHandle plan=" + (mintableStagedPlan != null) +
                " direct=" + (store.peekDirectUrl(streamId) != null) +
                " firstFrame=" + _ui.value.firstFrameRendered +
                " tried=" + (mintableStagedPlan?.triedRecipeIds?.size ?: -1))
            val needsMintBeforeStream = !_ui.value.firstFrameRendered &&
                shouldMintBeforeStream(
                    mintableStagedPlan, hasDirectUrl = false,
                    isLiveManifest = store.peekManifestMime(streamId) != null ||
                        store.isLiveChannel(streamId),
                )
            if (!attemptFailed && !needsMintBeforeStream && shouldSkipBeginBundle(
                    begunResumeKey,
                    begunIdentity(streamId, scope?.season ?: currentBundle?.target?.season ?: 0, scope?.episode ?: currentBundle?.target?.episode ?: 0),
                    store.activeRendition()?.playback?.streamId == streamId &&
                        (scope == null || (currentBundle?.target?.season == scope.season && currentBundle?.target?.episode == scope.episode)),
                )
            ) {
                // Explicit Play on the already-begun item must
                // actually play: armTickerGate paused it above and
                // skipping beginBundle used to leave it paused at
                // 0:00 until a second tap (first-tap flaw).
                awaitingNewItem = false; tickerGateArmedForLoad = false; tickerGateBundleFresh = true
                explicitPlayIntent = true
                _ui.update { it.copy(playWhenReady = true) }
                controller?.let { c ->
                    if (c.playbackState == Player.STATE_IDLE) c.prepare()
                    if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
                    c.play()
                }
                return@launch
            }
            // A pasted direct link, staged under its opaque key by the search
            // screen: no redirector, no server round-trip, no resume history —
            // the address itself is the whole ladder, one rung.
            store.peekDirectUrl(streamId)?.let { directUrl ->
                beginBundle(
                    directPlaybackBundle(streamId, directUrl),
                    title,
                    resumeKey = streamId,
                    overrideMs = startOverrideMs,
                    isQualitySwitch = isQualitySwitch,
                )
                return@launch
            }
            // Filesunny 403 hardening: a staged recipe plan mints
            // on THIS device before any legacy /api/v1/stream load
            // (server-minted, IP-bound — filesunny answers it 403
            // while the device-minted winner plays). Skip-409:
            // mint all-fail on a non-empty plan gives up honestly
            // here — the stream door below is only for no-plan /
            // direct / live handles, never a recipe copy (the
            // backend 409s it). Staged plan stays staged, so
            // Retry / auto-wave re-races recipes, not the dead door.
            val stagedPlan = store.peekRecipePlan(streamId)
            val isLiveManifest = store.peekManifestMime(streamId) != null ||
                store.isLiveChannel(streamId)
            if (shouldMintBeforeStream(
                    stagedPlan, hasDirectUrl = false,
                    isLiveManifest = isLiveManifest,
                )
            ) {
                if (mintStagedPlanBeforeStream(
                        streamId, stagedPlan!!, title,
                        startOverrideMs, isQualitySwitch, loadToken,
                    )
                ) return@launch
                // Superseded while minting: the newer load owns
                // the screen; never give up over it.
                if (!loadTokenIsLatest(loadToken, latestLoadToken)) return@launch
                if (!shouldLoadStreamDoorAfterMintFail(
                        stagedPlan, hasDirectUrl = false,
                        isLiveManifest = isLiveManifest,
                    )
                ) {
                    Log.i(
                        "RaddPlayer",
                        "mintAllFail giveUp recipes=" + stagedPlan!!.recipes.size +
                            " tried=" + (stagedPlan.triedRecipeIds?.size ?: 0),
                    )
                    store.markGaveUp(
                        "Couldn't play this. Please try again.",
                        HandoffWhy.NO_CANDIDATE_LEFT,
                    )
                    return@launch
                }
            }
            if (!loadTokenIsLatest(loadToken, latestLoadToken)) return@launch
            // No-plan recipe honest fail (todayfiles/gd 409):
            // Detail marked this handle a recipe copy but no
            // plan is staged (printMiss / generation drop), so
            // the legacy stream door below is a guaranteed 409
            // recipe_mint_required. Give up honestly at once —
            // Retry goes back through Detail's print path and
            // mints — instead of burning the start watchdog on
            // a dead load. Direct/live/legacy handles unchanged.
            if (!noPlanRecipeStreamDoorAllowed(
                    isRecipeHandle = store.isRecipeHandle(streamId),
                    plan = store.peekRecipePlan(streamId),
                    hasDirectUrl = false,
                    isLiveManifest = isLiveManifest,
                )
            ) {
                Log.i(
                    "RaddPlayer",
                    "noPlanRecipe giveUp plan=false recipeHandle=true",
                )
                store.markGaveUp(
                    "Couldn't play this. Please try again.",
                    HandoffWhy.NO_CANDIDATE_LEFT,
                )
                return@launch
            }
            val vipPass = syncAccountRepository.currentVipPass()
            val baseUrl = apiProvider.currentBaseUrl()
            // Initial-play truth (Auto locks once): name the resolved
            // start band (Auto default 480p category, or the manual
            // pick) in &quality= — a bare handle let the server serve
            // its best rung under an Auto/480p label, then ABR ramped.
            val autoPlan = store.peekAutoLadder(streamId)
            val initialBand = autoPlan?.startBand
                ?: autoPlan?.rungs?.firstOrNull { it.streamId == streamId }?.band
            val playUrl = withVipPass(
                streamRedirectUrl(baseUrl, streamId, initialBand),
                // Session 123: the VIP pass rides the URL because the player
                // follows the 302 outside this process — a header cannot ride
                // along, and the sync key must never be handed to a file host
                // on a redirect. A guest or free account sends no pass.
                vipPass,
            )
            // Ladder failover (3 Dec 2026, Doraemon; widened 13 Dec 2026,
            // Road of Naruto): when the detail screen staged the whole
            // ladder, the bundle carries every rung — tapped rung first,
            // the rest in staged order — so the failover machine can walk
            // every quality/copy before the honest give-up, instead of
            // handing off after the one rung's runner-ups run out. An
            // explicit band tap stages auto=false: that still pins the
            // START rung and keeps the throughput director from moving
            // the decision (armQualityChoices/armAutoQuality read the
            // staged auto flag), but a copy that cannot play at all is
            // not a decision worth dying on — error failover walks the
            // other rungs. A manifest-mime handle (Live TV) keeps the
            // single rung: its ladder is a channel, not a quality ladder.
            val manifestMime = store.peekManifestMime(streamId)
            val bundle = if (autoPlan != null && manifestMime == null &&
                autoPlan.rungs.size > 1 && autoPlan.rungs.any { it.streamId == streamId } &&
                // 3831 audit: expanded in-manifest rungs share one
                // handle — a bundle of duplicate renditions of it is
                // not a failover ladder.
                autoPlan.rungs.distinctBy { it.streamId }.size > 1
            ) {
                val orderedRungs = autoPlan.rungs.sortedWith(
                    compareBy { it.streamId != streamId },
                )
                PlaybackBundle.forAutoLadder(title, orderedRungs) { handle ->
                    val rungBand = orderedRungs.firstOrNull { it.streamId == handle }?.band
                    withVipPass(streamRedirectUrl(baseUrl, handle, rungBand), vipPass)
                }
            } else {
                // Runner-ups of this rung, staged by the detail screen: handles only, so a
                // 403 mid-play costs one silent hop instead of a dialog and a quality drop.
                // The manifest MIME, staged by the Live TV screen for a channel: without
                // it a bare handle classifies as progressive and an HLS playlist meets
                // the progressive reader (Robo #4). A handle with no entry — a movie,
                // a deep link — passes null and builds exactly as before.
                // The staged rung for this handle carries the
                // ladder's protocol/MIME truth (single-rung and
                // same-handle ladders land here): pass both, or
                // a staged DASH copy classified progressive.
                val stagedRung = autoPlan?.rungs
                    ?.firstOrNull { it.streamId == streamId }
                PlaybackBundle.forStreamHandle(streamId = streamId, playUrl = playUrl,
                                               title = title,
                                               mimeType = manifestMime
                                                   ?: stagedRung?.resolvedMimeType,
                                               backupHandles = store.peekFailover(streamId),
                                               protocol = stagedRung?.resolvedProtocol)
            }
                .withStagedTarget(streamId)
                .withStagedCoverage(streamId)
                .withStagedTracks(streamId)
                .withStagedSegments(streamId)
                .withStagedHeaders(streamId)
                // 3864 ROOT CAUSE: staged recipe plan was never attached
                // to a handle bundle (only direct bundles carried it), so
                // in-player host fallback had no recipes to fall to.
                .copy(recipePlan = store.peekRecipePlan(streamId))
            beginBundle(bundle, title, resumeKey = streamId, overrideMs = startOverrideMs, isQualitySwitch = isQualitySwitch)
        }
    }

    /**
     * The route carries one opaque handle, but the detail screen staged which work and which
     * episode that handle is. Stamping that onto the bundle is what lets the service decide
     * that an END has a successor at all, and what gives binge pre-caching a post id to look
     * the successor's ladder up by. A handle with no staged scope (a deep link) keeps the
     * route bundle's empty target, so it behaves exactly as before.
     */
    private fun PlaybackBundle.withStagedTarget(streamId: String): PlaybackBundle {
        val scope = store.peekWorkRef(streamId) ?: return this
        return copy(
            target = PlayTarget(
                kind = if (scope.episode > 0) "episode" else "work",
                id = scope.postId,
                workKey = scope.workRef.takeIf { it.isNotBlank() },
                workType = scope.workType,
                season = scope.season,
                episode = scope.episode,
            ),
        )
    }

    /**
     * The coverage the detail screen staged for this handle (plan §5 step 13): the
     * print's episode boundaries and chapter titles, from the v2 bundle. A handle
     * launched the old way has none staged, so the rendition keeps the default empty
     * coverage — the scrubber draws no ticks, exactly as before.
     */
    private fun PlaybackBundle.withStagedCoverage(streamId: String): PlaybackBundle {
        val coverage = store.peekCoverage(streamId) ?: return this
        val first = renditions.firstOrNull() ?: return this
        return copy(renditions = listOf(first.copy(coverage = coverage)) + renditions.drop(1))
    }

    /**
     * The subtitle tracks the detail screen staged for this handle (Gap A3).
     * A handle launched the old way has none staged, so the rendition keeps
     * the default empty tracks — the subtitle sheet simply offers nothing
     * extra, exactly as before.
     */
    private fun PlaybackBundle.withStagedTracks(streamId: String): PlaybackBundle {
        val tracks = store.peekTracks(streamId)
        if (tracks.isEmpty()) return this
        val first = renditions.firstOrNull() ?: return this
        return copy(renditions = listOf(first.copy(tracks = TracksInfo(subtitles = tracks))) + renditions.drop(1))
    }

    /**
     * The Skip Intro / Skip Recap windows (MX #4) the detail screen staged
     * for this handle, stamped onto the bundle the same way its coverage
     * is. A handle launched the old way has none staged, so the bundle
     * keeps the default empty list — no button, exactly as before.
     */
    private fun PlaybackBundle.withStagedSegments(streamId: String): PlaybackBundle {
        val segments = store.peekSegments(streamId)
        if (segments.isEmpty()) return this
        return copy(segments = segments)
    }

    /**
     * G1 (9 Dec 2026): the per-URL headers the detail screen staged for
     * this handle (from the v2 bundle's own rendition), stamped onto the
     * rendition that plays it. The staged headers are the fresher fact —
     * fetched at Play-press time — so they win over headers the ladder
     * rung already carried. A handle launched the old way has none
     * staged, so the bundle keeps whatever the ladder gave it (usually
     * nothing), exactly as before. Only the launched rung is stamped:
     * the other rungs keep their own ladder headers.
     */
    private fun PlaybackBundle.withStagedHeaders(streamId: String): PlaybackBundle {
        val staged = store.peekHeaders(streamId)
        if (staged.isEmpty()) return this
        return copy(
            renditions = renditions.map { rendition ->
                if (rendition.playback.streamId == streamId) {
                    rendition.copy(playback = rendition.playback.copy(httpHeaders = staged))
                } else {
                    rendition
                }
            },
        )
    }

    /**
     * Route path `player_local/{uri}/{title}`: a finished public download. The bytes are on
     * this device, so no redirector and no upstream origin is involved — the bundle carries
     * the local content/file URI and every other control surface behaves exactly as usual.
     */
    fun startLocalUri(
        uri: String,
        title: String,
        startMs: Long? = null,
        explicitStartOver: Boolean = false,
    ) {
        claimPlayerOwnership()
        PlayerOwnership.claimMedia(ownerId)
        val clean = uri.trim()
        if (clean.isEmpty()) return
        _ui.update { it.copy(isDownloadedLocal = true) }
        val loadToken = nextLoadToken()
        // Batch D: the ledger row is this file's identity. Its
        // scope/band/copy/tracks ride the bundle below, its
        // sidecars stage here (not only on screens that remember),
        // and its scope keys the stored resume — Next into a
        // downloaded episode no longer seeds under season/episode
        // 0 when no caller staged a scope first.
        val localRow = runCatching {
            deviceDownloads.downloadForLocalUri(clean)
        }.getOrNull()
        val earlyScope = localScopeForDownloadRow(
            localRow?.scope, store.peekWorkRef(clean),
        )
        earlyScope?.let { store.stageWorkRef(clean, it) }
        if (localRow != null && localRow.sidecarUris.isNotEmpty()) {
            store.stageOfflineSidecars(
                clean,
                classifyOfflineSidecars(
                    localRow.sidecarLabels, localRow.sidecarUris,
                ),
            )
        }
        if (localRow != null && store.peekTitleMeta(clean) == null) {
            store.stageTitleMeta(
                clean,
                PlayerSessionStore.TitleMeta(
                    posterUrl = localRow.posterUrl,
                    year = localRow.metadata?.year,
                    castNames = localRow.metadata?.castNames.orEmpty(),
                    runtimeMinutes = localRow.metadata?.runtimeMinutes,
                    qualityBand = localRow.band
                        ?: localRow.metadata?.qualityBand,
                ),
            )
        }
        pendingLoadWorkKey = earlyScope?.workRef
        pendingLoadSeason = earlyScope?.season ?: 0
        pendingLoadEpisode = earlyScope?.episode ?: 0
        pendingLoadTitle = title.takeIf { it.isNotBlank() }
        val ownStartSeedMs = if (explicitStartOver) 0L else
            streamHandleOwnStartSeedMs(
            startMs?.takeIf { it > 0L },
            resumeByTarget[resumeMapKey(clean, earlyScope, earlyScope?.season ?: 0, earlyScope?.episode ?: 0)],
        )
        explicitPlayIntent = true
        armTickerGateForNewItem()
        resumeGuardMs = ownStartSeedMs
        lastPlayingPositionMs = ownStartSeedMs
        loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
        _ui.update {
            it.copy(
                positionMs = ownStartSeedMs, ownStartPositionMs = ownStartSeedMs,
                durationMs = 0L, catalogDurationMs = 0L,
                    bufferedMs = ownStartSeedMs, isPlaying = false,
                deadlineGiveUp = false, lastFirstFrameMs = null,
            )
        }
        if (title.isNotBlank()) _ui.update { it.copy(pendingTitle = title) }
        // Same reopen rule as streams: a downloaded file reopened after
        // exit still has its bundle installed, but this ViewModel never
        // began it — skipping left it black/paused and Play restarted at 0
        // instead of the stored local resume.
        val localScope = earlyScope
        if (shouldSkipBeginBundle(
                begunResumeKey,
                begunIdentity(clean, localScope?.season ?: 0, localScope?.episode ?: 0),
                store.activeRendition()?.playback?.playUrl == clean &&
                    (_ui.value.bundle?.target?.season ?: 0) == (localScope?.season ?: 0) &&
                    (_ui.value.bundle?.target?.episode ?: 0) == (localScope?.episode ?: 0),
            )
        ) {
            awaitingNewItem = false; tickerGateArmedForLoad = false; tickerGateBundleFresh = true
            explicitPlayIntent = true
            _ui.update { it.copy(playWhenReady = true) }
            controller?.let { c ->
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
                c.play()
            }
            return
        }
        // 3926: classify the copy (HLS keep manifest / .ts save / file),
        // never blanket-progressive — see localPlaybackProtocolMime.
        val (localProtocol, mime) = localPlaybackProtocolMime(clean, localRow?.fileName, localRow?.mimeType)
        val localSidecars = if (localRow == null) {
            store.peekOfflineSidecars(clean)
        } else {
            classifyOfflineSidecars(
                localRow.sidecarLabels, localRow.sidecarUris,
            )
        }
        val bundle = PlaybackBundle(
            session = SessionInfo(
                id = localRow?.let { row ->
                    "local-${row.id}-${row.copyId ?: 0L}"
                } ?: "local-${clean.hashCode().toString(16)}",
            ),
            target = PlayTarget(
                kind = "local",
                id = localScope?.postId ?: 0,
                workKey = localScope?.workRef?.takeIf { it.isNotBlank() },
                workType = localScope?.workType,
                season = localScope?.season ?: 0,
                episode = localScope?.episode ?: 0,
            ),
            renditions = listOf(
                PlaybackRendition(
                    rank = 1,
                    print = PrintInfo(
                        // Row print label is the learned-offset
                        // key; "Saved" only when the row has none.
                        label = localRow?.printLabel
                            ?.takeIf { it.isNotBlank() } ?: "Saved",
                        resolution = localRow?.band
                            ?: localRow?.metadata?.qualityBand,
                        sizeBytes = localRow?.exactTotalBytes
                            ?.takeIf { it > 0L }
                            ?: localRow?.bytesTotal?.takeIf { it > 0L }
                            ?: 0L,
                    ),
                    coverage = CoverageCodec.decode(localRow?.coverageJson)
                        ?: com.raddstream.app.player.Coverage(),
                    playback = PlaybackInfo(
                        playUrl = clean,
                        streamId = "local",
                        label = "Saved on phone",
                        protocol = localProtocol,
                        // Classified mime only: the raw row MIME
                        // may be a manifest word from enqueue and
                        // must never relabel the saved file.
                        mimeType = mime,
                        resumable = true,
                        kind = "direct",
                        playabilityWire = "stream",
                        host = localRow?.hostName,
                    ),
                    // Row track truth, language only: subtitle
                    // sidecar URIs ride the offline-sidecar path
                    // in the service, never duplicated here as
                    // bundle externals.
                    tracks = TracksInfo(
                        audio = downloadSnapshotLanguages(
                            null,
                            localRow?.metadata?.audioLanguages.orEmpty(),
                            localSidecars
                                .filter { it.kind == OfflineSidecarKind.AUDIO }
                                .mapNotNull { it.language },
                        ).map { AudioTrackInfo(language = it) },
                        subtitles = downloadSnapshotLanguages(
                            null,
                            localRow?.metadata?.subtitleLanguages.orEmpty(),
                            localSidecars
                                .filter {
                                    it.kind == OfflineSidecarKind.SUBTITLE
                                }
                                .mapNotNull { it.language },
                        ).map { SubtitleTrackInfo(language = it) },
                    ),
                ),
            ),
        )
        // 7 Dec 2026 (build 2817): a paused local file lost its position
        // after a force-stop — rememberResume banks it in the local store,
        // but this entry point never seeded it back, so a fresh process
        // always started at 0:00. Seed it first, as the stream path does;
        // a hung lookup never holds back Play (five seconds, then start).
        // Reverse reuse (8 Dec 2026): the caller may carry a newer
        // work-scoped position (a stream resume) than this file's own
        // local seed — take the newer of the two, never move backwards.
        // The merged seed rides the normal offer/loadNow flow, so a
        // resume over the threshold still asks, exactly like a stream.
        viewModelScope.launch {
            val seedStartedAt = SystemClock.elapsedRealtime()
            // Batch D: no explicit start (Next, reopen) seeds the
            // stored resume; an explicit start-over (Prev) does
            // not, and lands at 0 through the override below.
            if (!explicitStartOver) {
                seedResumeFromStoredPositions(clean, null, syncTimeoutMs = PlayerAuditPolicy.LOCAL_SEED_TIMEOUT_MS)
            }
            if (!loadTokenIsLatest(loadToken, latestLoadToken)) return@launch
            // Local-start timing pin: seed vs load split for the next
            // device run (airplane mode separates network from local).
            Log.d("PlayerViewModel", "local-start seedMs=${SystemClock.elapsedRealtime() - seedStartedAt} scheme=${clean.substringBefore(':')}")
            val mapKey = resumeMapKey(clean, localScope, localScope?.season ?: 0, localScope?.episode ?: 0)
            if (!explicitStartOver) {
                ResumeSeed.newerSeed(
                    resumeByTarget[mapKey], null,
                    startMs?.takeIf { it > 0 },
                )?.let { resumeByTarget[mapKey] = it }
            }
            beginBundle(
                bundle, title, resumeKey = clean,
                overrideMs = if (explicitStartOver) 0L else null,
            )
        }
    }

    /**
     * 3872: a new host attempt owns the screen alone — sheets and any
     * give-up/deadline card stand down and the start clock restarts, so
     * the 10 s card never stacks over cineverse/vidrift still trying.
     */
    private fun beginHostAttempt() {
        // New host attempt, new ENDED truth: the previous copy
        // reaching READY must not let this copy's instant black
        // ENDED run finished-episode side effects.
        sawReadyThisLoad = false
        store.clearGaveUp()
        loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
        startAttemptAtMs = null
        startClockPending = true
        renderedFirstFrameThisAttempt = false
        _ui.update { it.copy(firstFrameRendered = false) }
        renderedFirstFrameAtMs = null
        noFrameWatchdogArmed = false
        noFrameAdvancingSinceMs = 0L
        // Each host attempt gets its own full no-frame window: the
        // old arm returned while a same-band job was active, so the
        // timer fired 8 s after the FIRST copy however many same-
        // band hops had already replaced it.
        armManualQualityStepDown(manualVideoBand, restart = true)
        failedReportAttemptAtMs = null
        _ui.update {
            it.withAllSheetsHidden().copy(
                giveUp = null, deadlineGiveUp = false, connectionError = null,
                startElapsedMs = 0, startRequestElapsedMs = 0,
            )
        }
    }

    /**
     * Hybrid recipe engine (10 Dec 2026): the mid-play re-mint the
     * service requested when a recipe-minted URL expired. Re-runs the
     * SAME recipe that minted the playing URL (never a different one
     * mid-title), swaps the fresh URL + headers into the rendition in
     * place, and re-loads at the saved position. The failover machine's
     * cap bounds how often the service asks; a re-mint that fails hands
     * off as EXPIRED_LINK with the `expired` report sent, so the server
     * learns the recipe's mint went stale.
     */
    private fun handleRecipeRemint(request: PlayerSessionStore.RecipeRemintRequest) {
        // Host shown changes to the host being tried, at once.
        store.updateRecipePlan(request.plan)
        beginHostAttempt()
        viewModelScope.launch {
            val runner = recipeRunner()
            // 3864: start at the requested recipe, then EVERY other
            // recipe in rank order on refuse/timeout/403. The old
            // single-recipe re-mint gave up with hosts untried.
            val attempt = runner.mintFrom(
                request.plan,
                request.plan.remintRecipe()?.recipeId,
                triedIds = request.triedRecipeIds,
                // Expiry re-mint: the cached minted URL is the
                // dead one, never reuse it (mint-storm guard).
                forceFreshMint = true,
            )
            var minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
            // Manual pin hold: the mint race's wrong-band tier can
            // crown a 360p/480p-only copy when same-band copies fail
            // mint. Loading it silently moved the selector off the
            // picked 720p on device. Reject it here: give-up then
            // auto-waves the next SAME-band batch, or the honest
            // card stays. Auto keeps its any-band fallback.
            val manualBand = manualVideoBand
            if (minted != null && manualBand != null && !_ui.value.qualityAuto &&
                minted.band != null &&
                // Exact: same category only. Smooth: lower copy hop
                // plays under the cap; only above-cap is rejected.
                (if (qualityMode == QualityMode.SMOOTH) {
                    !smoothMintWithinCap(minted.band, manualBand)
                } else {
                    !ManualQualityFallbackPolicy.sameCategory(minted.band, manualBand)
                })
            ) {
                minted = null
            }
            if (minted == null) {
                request.plan.remintRecipe()?.let { runner.reportExpired(request.plan, it) }
                val hosts = request.plan.allHostNames().joinToString(", ")
                store.markGaveUp(
                    if (hosts.isNotEmpty()) {
                        "Couldn't play this. Please try again."
                    } else {
                        "This copy is too old. Tap Retry"
                    },
                    HandoffWhy.EXPIRED_LINK,
                )
                return@launch
            }
            applyMintedRecipe(request.plan, minted, request.index, request.positionMs)
        }
    }

    /**
     * Filesunny 403: mint the staged plan on-device and begin the
     * minted copy directly. The winner recipe (mintedRecipeId)
     * goes first at its minted band; otherwise the recommended
     * recipe heads the race. False = all-failed (caller gives
     * up honestly; the legacy stream door 409s recipe copies).
     * True also covers superseded-after-mint, so the caller
     * never loads or gives up over a newer load.
     * Staged scope/ladder/coverage/tracks/segments/failover carry
     * to the direct key so identity survives the swap.
     */
    private suspend fun mintStagedPlanBeforeStream(
        streamId: String,
        plan: RecipePlan,
        title: String,
        startOverrideMs: Long?,
        isQualitySwitch: Boolean,
        loadToken: Long,
    ): Boolean {
        beginHostAttempt()
        val generation = CacheGeneration.current
        val runner = recipeRunner()
        // Tried set covering every recipe (candidate fallback
        // after an all-failed race): mint fresh. Excluding all
        // would mint nothing and fall through to the legacy
        // stream door, which backend 409s for recipe copies.
        val orderedIds = plan.ordered().mapNotNull { it.recipeId }.toSet()
        val triedIds = plan.triedRecipeIds.orEmpty().toSet()
            .takeUnless { it.containsAll(orderedIds) && orderedIds.isNotEmpty() }
            .orEmpty()
        val attempt = try {
            runner.mintFrom(
                plan,
                plan.mintedRecipeId?.takeIf { it.isNotBlank() }
                    ?: plan.recommendedRecipeId,
                triedIds = triedIds,
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        }
        val minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
            ?: return false
        // Manual pin hold: a wrong-band mint winner (360p tier
        // crowning a manual 720p plan) must not become the start
        // band/label. False = honest give-up, auto-wave fetches
        // the next same-band batch. Auto plans keep any-band.
        val stagedLadder = store.peekAutoLadder(streamId)
        if (stagedLadder?.auto == false && plan.band != null &&
            minted.band != null &&
            (if (qualityMode == QualityMode.SMOOTH) {
                !smoothMintWithinCap(minted.band, plan.band)
            } else {
                !ManualQualityFallbackPolicy.sameCategory(minted.band, plan.band)
            })
        ) return false
        if (!loadTokenIsLatest(loadToken, latestLoadToken)) return true
        val mintedPlan = plan.copy(
            band = minted.band ?: plan.mintedBand(),
            mintedRecipeId = minted.recipe.recipeId,
        )
        val key = store.stageDirectUrl(minted.fileUrl)
        store.stageHeaders(key, minted.headers)
        store.stageRangeSupported(key, minted.rangeSupported)
        store.stageTracks(key, recipeSubtitleTracks(minted.recipe))
        store.peekCoverage(streamId)?.let { store.stageCoverage(key, it) }
        store.peekSegments(streamId).takeIf { it.isNotEmpty() }
            ?.let { store.stageSegments(key, it) }
        store.stageFailover(
            key, store.peekFailover(streamId), generation = generation,
        )
        store.peekWorkRef(streamId)?.let { store.stageWorkRef(key, it) }
        store.peekTitleMeta(streamId)?.let { store.stageTitleMeta(key, it) }
        store.peekAutoLadder(streamId)?.takeIf { it.rungs.isNotEmpty() }
            ?.let { ladder ->
                store.stageAutoLadder(
                    key,
                    remapRungsToDirectKey(ladder.rungs, streamId, key),
                    // Smooth: selected cap stays the start/label
                    // truth; minted lower is playing truth only.
                    startBand = if (!ladder.auto &&
                        qualityMode == QualityMode.SMOOTH
                    ) {
                        ladder.startBand
                    } else {
                        minted.band ?: ladder.startBand
                    },
                    auto = ladder.auto,
                    explicitStart = ladder.explicitStart,
                    resolvedStart = true,
                    autoBand = if (ladder.auto) {
                        minted.band ?: ladder.autoBand
                    } else {
                        null
                    },
                    lockedWinner = ladder.auto && minted.band != null,
                    generation = generation,
                )
            }
        store.stageRecipePlan(key, mintedPlan, generation = generation)
        store.stagePendingPlayedReport(
            key, mintedPlan, minted.recipe, mintedBand = minted.band,
            generation = generation,
        )
        // Probe head under the raw minted URL: direct copies keep
        // Media3's URL cache key, so this span serves at load.
        if (minted.probeHeadCacheSafe) {
            PlaybackCache.writeHeadBytes(
                appContext, minted.fileUrl,
                minted.probeHeadBytes, minted.probeTotalBytes,
            )
        }
        Log.i(
            "RaddPlayer",
            "mintBeforeStream host=" + (minted.recipe.host ?: "?") +
                " band=" + (minted.band ?: mintedPlan.band ?: "?"),
        )
        beginBundle(
            directPlaybackBundle(key, minted.fileUrl),
            title,
            resumeKey = key,
            overrideMs = startOverrideMs,
            isQualitySwitch = isQualitySwitch,
        )
        return true
    }

    /**
     * 3864: swap a freshly minted recipe URL into the active rendition:
     * URL + headers (Media3 reads PlaybackInfo.httpHeaders) + host +
     * band, plan re-pointed at the minted recipe, sheets closed (never
     * stacked over the error/quality card), position preserved.
     */
    private fun applyMintedRecipe(
        plan: com.raddstream.app.player.recipe.RecipePlan,
        minted: com.raddstream.app.player.recipe.MintedRecipe,
        index: Int,
        positionMs: Long,
        manual: Boolean = false,
    ) {
        val current = store.renditions().getOrNull(index) ?: return
        val updatedPlan = plan.copy(
            mintedRecipeId = minted.recipe.recipeId,
            // Minted band truth (720p), never the print res (1080p).
            band = minted.band ?: plan.mintedBand(),
        )
        // Lane3 one-copy subtitles: the minted copy's own proven
        // external tracks replace the previous copy's — keeping the
        // old copy's SRT over a fallback print is wrong timing/
        // language, and an empty list honestly means this copy has
        // no external subtitles (embedded still report via Media3).
        val mintedSubtitles = recipeSubtitleTracks(minted.recipe).let { tracks ->
            val extracted = minted.subtitleUrl
            if (extracted.isNullOrBlank() || tracks.any { it.url == extracted }) tracks
            else tracks + SubtitleTrackInfo(
                url = extracted,
                format = extracted.substringBefore('?').substringAfterLast('.', "")
                    .lowercase().takeIf { it in setOf("srt", "vtt", "ass", "ssa", "ttml") },
            )
        }
        val fresh = current.copy(
            tracks = TracksInfo(subtitles = mintedSubtitles),
            print = current.print.copy(
                resolution = minted.band ?: plan.band ?: minted.recipe.band ?: current.print.resolution,
                // Size is copy identity (download same-copy pin
                // reads it): the minted copy's own proven size,
                // never the previous copy's. Unknown stays 0.
                sizeBytes = minted.recipe.sizeBytes?.takeIf { it > 0L }
                    ?: minted.probeTotalBytes?.takeIf { it > 0L }
                    ?: 0L,
            ),
            // Mint identity reset: expiry, container, seekable,
            // DRM and backups describe the copy that minted,
            // not the copy it replaced. See mintedPlaybackInfo.
            playback = mintedPlaybackInfo(
                current = current.playback,
                minted = minted,
                declaredProtocol = minted.recipe.protocol ?: plan.protocol,
            ),
        )
        store.replaceRendition(index, fresh)
        // Probe head under the player's stable cache key for this
        // rendition (raw fileUrl is never the key it reads), so
        // the seeded span serves instead of refetching.
        if (minted.probeHeadCacheSafe) {
            PlaybackCache.writeHeadBytes(
                appContext, minted.fileUrl,
                minted.probeHeadBytes, minted.probeTotalBytes,
                cacheKey = com.raddstream.app.player
                    .PlaybackMediaItemFactory.stableCacheKey(fresh),
            )
        }
        // Filesunny stale gate: this minted winner is THIS load's
        // own item — the ticker gate must not discard it as a
        // stale previous-title item (blocked_stale_item).
        tickerGateBundleFresh = true
        tickerGateBlockedSinceMs = 0L
        // 3872: the minted rendition IS the active copy. Without this
        // the reload selected rank 1 again (vidout) and the manual /
        // fallback host never played.
        store.setActiveIndex(index)
        store.updateRecipePlan(updatedPlan)
        current.playback.streamId?.takeIf { it.isNotBlank() }?.let { handle ->
            store.stageRecipePlan(handle, updatedPlan)
            store.stageHeaders(handle, minted.headers)
            store.stageTracks(handle, mintedSubtitles)
            // Range truth is this mint's probe result, staged
            // under the same handle every other mint path uses,
            // so a later direct bundle for this handle does not
            // inherit the previous copy's seekable claim. A
            // null probe stages nothing (store keeps unknown
            // as no-write); the rendition field above is null.
            store.stageRangeSupported(handle, minted.rangeSupported)
            // Mint is not play: stage the vote, frame sends it.
            store.stagePendingPlayedReport(
                handle, updatedPlan, minted.recipe, mintedBand = minted.band,
                // Generation P1: the vote names the playing copy's
                // generation — a flip before the frame drops it.
                generation = playingGeneration,
            )
        }
        // New copy = new subtitle truth: re-arm the English-default
        // and bundle-overlay policies instead of letting the old
        // copy's honoured gate (same bundle, same track ids) skip
        // the pick on this copy.
        subtitleHonouredFor = null
        bundleCustomSubtitleHonouredFor = null
        beginHostAttempt()
        // Manual pin hold: a minted band outside the picked
        // category never relabels the selector (360p/480p drift);
        // the pick stays checked and the notice names the copy.
        val heldBand = manualVideoBand?.takeIf {
            !manual && !_ui.value.qualityAuto && minted.band != null &&
                !ManualQualityFallbackPolicy.sameCategory(minted.band, it)
        }
        // Smooth lower mint: honest selected/playing label speaks;
        // the "is slow" toast is Exact pin wording only.
        if (heldBand != null && qualityMode == QualityMode.EXACT) {
            qualityNoticeOnce(
                "mint-band:$heldBand:${minted.band}",
                ManualQualityFallbackPolicy.slowMessage(heldBand, minted.band!!),
            )
        }
        // Smooth manual mint (lower or same): selected cap stays
        // qualityBand so label/sheet checkmark never shrink to the
        // minted lower band; playing height names the actual.
        val smoothSelectedBand = manualVideoBand?.takeIf {
            qualityMode == QualityMode.SMOOTH && !_ui.value.qualityAuto
        }
        _ui.update { it.copy(
            qualityBand = smoothSelectedBand ?: heldBand ?: minted.band ?: plan.band ?: minted.recipe.band ?: it.qualityBand,
            // Manual host = manual quality: Data Saver never re-caps it.
            qualityAuto = if (manual) false else it.qualityAuto,
            dataSaverCappedStart = if (manual) false else it.dataSaverCappedStart,
        ) }
        val title = _ui.value.pendingTitle ?: _ui.value.activeRendition?.viewerLabel() ?: Brand.name
        if (positionMs > 0L) resumeGuardMs = maxOf(resumeGuardMs, positionMs)
        store.requestLoad(
            title = title,
            resumePositionMs = positionMs,
            playWhenReady = mintedLoadPlayWhenReady(explicitPlayIntent, controller?.playWhenReady),
            // Exact minted copy: no rank-1 reselect, no Auto rung swap,
            // no kept-copy swap in the service (3872 root cause).
            retryActive = true,
        )
    }

    /**
     * 3864: manual host pick from the quality sheet. That host mints
     * first; refusal/timeout falls through to the other hosts in rank
     * order automatically. Sheet closes first — no dialog stacking.
     */
    fun selectRecipeHost(recipeId: String) {
        val plan = _ui.value.bundle?.recipePlan ?: store.peekRecipePlan(
            _ui.value.activeRendition?.playback?.streamId.orEmpty(),
        ) ?: run {
            hideQualitySheet()
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Quality choices are not available for this title"))
            }
            return
        }
        val index = store.activeRenditionIndex.value.coerceAtLeast(0)
        val positionMs = switchPositionMs()
        // Manual pick is exact and visible at once: host shown changes
        // to the picked host while it mints; refusal then falls
        // through the remaining hosts automatically.
        store.updateRecipePlan(plan.copy(recommendedRecipeId = recipeId, mintedRecipeId = recipeId))
        beginHostAttempt()
        _ui.update { it.copy(qualityAuto = false, dataSaverCappedStart = false) }
        viewModelScope.launch {
            val runner = recipeRunner()
            val attempt = runner.mintFrom(plan, recipeId)
            val minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
            if (minted == null) {
                // 3902: every host failed — tracks unavailable, not
                // Checking forever (a known inventory stays known).
                if (_ui.value.audioTracks.isEmpty() &&
                    _ui.value.subtitleTracks.isEmpty()
                ) {
                    _ui.update { it.copy(tracksKnown = true) }
                }
                val hosts = plan.allHostNames().joinToString(", ")
                _events.emit(PlayerEvent.Message(
                    if (hosts.isNotEmpty()) "Couldn't play this. Please try again."
                    else "Couldn't play this. Please try again.",
                ))
                return@launch
            }
            // Manual band follows the MINTED band, never the
            // recipe's top band: recipe.band is the copy's top
            // tier (1080p master), so pinning it lifted a
            // selected/free-capped 720p pick to a 1080p pin and
            // the effective variant/label drifted up with it.
            (minted.band ?: plan.band)?.let { band ->
                manualVideoBand = band
                // Category ceiling+floor, not the exact-height cap
                // that excluded a 768 variant and cleared the floor.
                applyVideoSizeConstraint(lockedVideoConstraint(false, band))
                applyManualVideoConstraint()
                _ui.update { it.copy(qualityAuto = false, dataSaverCappedStart = false) }
            }
            applyMintedRecipe(plan, minted, index, positionMs, manual = true)
        }
    }

    /**
     * Hybrid recipe engine (10 Dec 2026): the runner for one re-mint.
     * Built per request because the report call needs the live API
     * client (`apiProvider.current()` is suspend); the runner holds no
     * state between plays, so a fresh one is the honest shape.
     */
    /** Auto first-frame ceiling for in-player mints: 720p, Data
     *  Saver on mobile / free gate 600p. Manual bands never read it. */
    private fun autoRaceMaxHeight(): Int {
        var cap = 720
        if (dataSaver && connectivityProbe.current() != NetworkClass.WIFI) {
            cap = minOf(cap, 600)
        }
        if (!premiumAccess) {
            cap = minOf(cap, VipQualityGate.autoRaceCapHeight(freeQualityCap))
        }
        return cap
    }

    private suspend fun recipeRunner(): RecipeRunner {
        val reporter = RecipeReporter(
            api = apiProvider.current(),
            scope = viewModelScope,
            deviceId = DeviceIdentity.recipeReportDeviceId(appContext),
            appVersion = Brand.versionCode.toString(),
            deviceToken = { DeviceIdentity.recipeReportToken(appContext) },
        )
        return RecipeRunner(reporter = reporter)
    }

    /**
     * One rung, no server: a pasted .mp4/.m3u8 address staged under its opaque
     * key. The shape mirrors [startLocalUri] — the player already knows how to
     * play a bundle whose only rendition is a direct file — with two honest
     * differences: `resumable` is false, because the address is unprobed and
     * the player must not claim a Range resume it never measured; and the
     * protocol and mime come from the address itself, so Media3 picks the
     * right reader for a playlist versus a single file.
     *
     * The staged data rides the same key: headers (a pasted link's, or a
     * recipe's per-URL headers), coverage, tracks and segments.
     *
     * Hybrid recipe engine (10 Dec 2026): the staged recipe plan rides it
     * too — the plan is what lets a mid-play expiry re-mint the SAME recipe
     * instead of re-pressing a URL whose window already closed. A
     * non-recipe key simply has no plan, exactly as before.
     */
    private fun directPlaybackBundle(key: String, url: String): PlaybackBundle {
        val plan = store.peekRecipePlan(key)
        val declared = plan?.remintRecipe()?.protocol ?: plan?.protocol
        val protocol = directVideoProtocol(url, declared)
        return PlaybackBundle(
            session = SessionInfo(id = key),
            target = PlayTarget(kind = "direct", id = 0),
            renditions = listOf(
                PlaybackRendition(
                    rank = 1,
                    print = PrintInfo(
                        label = "Video",
                        resolution = plan?.remintRecipe()?.band ?: plan?.band,
                    ),
                    playback = PlaybackInfo(
                        playUrl = url,
                        streamId = key,
                        label = directVideoTitle(url),
                        protocol = protocol,
                        mimeType = directVideoMime(url, declared),
                        seekable = store.peekRangeSupported(key),
                        acceptsRanges = store.peekRangeSupported(key),
                        resumable = store.peekRangeSupported(key) == true,
                        kind = "direct",
                        playabilityWire = "stream",
                        host = plan?.hostName(),
                    ),
                ),
            ),
        ).withStagedHeaders(key)
            .withStagedCoverage(key)
            .withStagedTracks(key)
            .withStagedSegments(key)
            // Poison E1/E2: recipe direct bundle must keep staged
            // work/season/episode identity, not kind=direct id=0.
            .withStagedTarget(key)
            .copy(recipePlan = plan)
    }

    /**
     * The stored position for the scope this handle is about to play, in the one place this
     * player already looks. [ResumeSeed] owns the precedence; what lives here is the two reads
     * and the write into [resumeByTarget] — the same map a position on THIS device writes.
     *
     * Nothing is re-ordered and nothing blocks the play button on it: both lookups are local
     * Room reads that only run when this process has no live position to offer, so a slow
     * account row cannot hold back playback, and a playback the detail screen could not name
     * has nothing to look up at all.
     */
    private suspend fun seedResumeFromStoredPositions(resumeKey: String, explicitStartMs: Long?, syncTimeoutMs: Long = 5_000) {
        // Filesunny first-tap no-start (31 Dec 2026): only the sync
        // reads inside were capped; the purge/Room reads before
        // them could hold Play indefinitely (139 s on device).
        // The whole lookup is capped now — past the cap Play
        // starts from whatever seed already applied, or 0.
        withTimeoutOrNull(ResumeSeed.totalCapMs(syncTimeoutMs)) {
            seedResumeFromStoredPositionsInner(resumeKey, explicitStartMs, syncTimeoutMs)
        }
    }

    private suspend fun seedResumeFromStoredPositionsInner(resumeKey: String, explicitStartMs: Long?, syncTimeoutMs: Long = 5_000) {
        if (explicitStartMs != null) return
        // A poisoned pre-fix clock must never seed this load.
        resumeIdentityPurge?.ensure()
        val stagedScope = store.peekWorkRef(resumeKey)
        // Bundle target is episode truth only when this bundle owns the
        // handle being seeded; before install the bundle may still be
        // the previous title, whose episode must never seed this one.
        val bundle = store.bundle.value
        val bundleOwnsKey = bundle?.renditions?.any { rendition ->
            rendition.playback.streamId == resumeKey ||
                resumeKey in rendition.playback.backupStreamIds
        } == true
        val (seedSeason, seedEpisode) = ResumeIdentity.resolveSeasonEpisode(
            stagedScope?.season ?: 0, stagedScope?.episode ?: 0,
            if (bundleOwnsKey) bundle?.target?.season ?: 0 else 0,
            if (bundleOwnsKey) bundle?.target?.episode ?: 0 else 0,
        )
        val scope = stagedScope?.let {
            if (it.season == seedSeason && it.episode == seedEpisode) it
            else it.copy(season = seedSeason, episode = seedEpisode)
                .also { corrected -> store.stageWorkRef(resumeKey, corrected) }
        }
        val mapKey = resumeMapKey(resumeKey, scope, seedSeason, seedEpisode)
        val identity = resumeIdentity(scope, seedSeason, seedEpisode)
        val existing = resumeByTarget[mapKey]
        if (scope == null) {
            // A local file has no work ref for Room or the sync account to hang a
            // position on — its resume lives in the local store instead, and only
            // a device address may read it (a staged direct-URL key never does).
            if (!isLocalResumeUri(resumeKey)) return
            // Latest-event: stored write time decides, not max
            // position -- a deliberate rewind is a smaller, later
            // position and must win over an older further seed.
            val localEvent = localResumeRepository.eventFor(resumeKey, identity)
            val localMs = localEvent?.positionMs
                ?: localResumeRepository.positionFor(resumeKey, identity) ?: return
            val seed = (if (existing == null) {
                ResumeSeed.seedFor(explicitStartMs, existing, null, localMs)
            } else if (localEvent != null) {
                localEvent.positionMs.takeIf { it != existing }
            } else {
                ResumeSeed.newerSeed(existing, null, localMs)
            }) ?: return
            // Re-checked: write only while the map still holds the value this decision
            // was based on — a position measured while this lookup was running outranks it.
            if (resumeByTarget[mapKey] == existing) resumeByTarget[mapKey] = seed
            return
        }
        // Local reads first and APPLY first (below); only the sync
        // account read is capped. A downloaded file staged with a
        // scope has BOTH records: take the later fact (max).
        val history = watchHistoryDao.findScope(scope.workRef, seedSeason, seedEpisode)
        val historyMs = history?.let { ResumeGuard.resumablePositionMs(it.positionMs, it.durationMs) }
        val localFileEvent = if (isLocalResumeUri(resumeKey)) {
            localResumeRepository.eventFor(resumeKey, identity)
        } else {
            null
        }
        val localFileMs = localFileEvent?.positionMs
            ?: if (isLocalResumeUri(resumeKey)) {
                localResumeRepository.positionFor(resumeKey, identity)
            } else {
                null
            }
        // Latest-event local choice: history row and local-file
        // row compare by write time, never max position.
        // Not resumable (restart or finished) is still an
        // event: tombstone 0 at its write time.
        val historyEvent = if (history != null) {
            ResumeSeed.ResumeEvent(historyMs ?: 0L, history.updatedAt ?: 0L)
        } else {
            null
        }
        val localEvent = ResumeSeed.latestEvent(
            localFileEvent?.let { ResumeSeed.ResumeEvent(it.positionMs, it.updatedAtMs) },
            historyEvent,
        )
        val localMs = localEvent?.positionMs
            ?: listOfNotNull(historyMs, localFileMs).maxOrNull()
        // Local/history seed applies FIRST and unconditionally — before
        // the sync read is even started. The old shape computed localMs
        // then awaited sync under one caller timeout; a sync hang
        // cancelled the whole seed and the on-device resume was dropped
        // unwritten. Sync now only enriches, under its own timeout.
        var applied = existing
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "player history-restore",
            "season=$seedSeason episode=$seedEpisode historyMs=${historyMs ?: -1L} " +
                "localMs=${localMs ?: -1L} existingMs=${existing ?: -1L}",
        )
        ResumeSeed.localFirstSeed(existing, localMs)?.let { seed ->
            if (resumeByTarget[mapKey] == existing) {
                resumeByTarget[mapKey] = seed
                applied = seed
            }
        }
        if (!syncSignedIn || scope.localOnly) return
        val syncedEvent = withTimeoutOrNull(syncTimeoutMs) {
            syncAccountRepository.resumeEvent(scope.workRef, seedSeason, seedEpisode)
        }
        // Enrich only if the map still holds what we applied — a
        // position measured while sync ran outranks the synced row.
        if (resumeByTarget[mapKey] != applied) return
        if (syncedEvent != null) {
            // Latest-event: synced row wins only when its write
            // time is later than the local event applied, even
            // when its position is smaller (rewind elsewhere).
            ResumeSeed.latestEventSeed(
                existing = localEvent,
                synced = ResumeSeed.ResumeEvent(
                    syncedEvent.positionMs, syncedEvent.updatedAtMs,
                ),
                local = null,
            )?.let { resumeByTarget[mapKey] = it }
            return
        }
        // No synced timestamp: position-only fallback as before.
        val syncedMs = withTimeoutOrNull(syncTimeoutMs) {
            syncAccountRepository.resumePositionMs(scope.workRef, seedSeason, seedEpisode)
        } ?: return
        if (resumeByTarget[mapKey] != applied) return
        ResumeSeed.enrichedSeed(applied, syncedMs)?.let { resumeByTarget[mapKey] = it }
    }

    // ── The visible quality switch (Auto + one row per rung of this scope) ─────────

    /**
     * The ladder of the scope being watched. Held here rather than re-read from the store on
     * every tap because Auto moves playback onto a rung whose handle the detail screen never
     * staged a ladder under — the plan belongs to the scope, not to the launched address.
     */
    private var ladderPlan: PlayerSessionStore.AutoLadderPlan? = null
    /** b3745 stale-plan poison guard: handle [ladderPlan] belongs to. */
    private var ladderPlanHandle: String? = null

    /** The rung the server called best-and-playable, remembered so "Auto" can return to it. */
    private var autoRungHandle: String? = null

    /**
     * The device/network-aware start band for Auto (8 Dec 2026): phone 720p,
     * tablet 1080p, slow link 480p — fitted to this ladder, null when the
     * ladder is empty. The reads are the platform's own: smallest screen
     * width for the tablet bucket (the sw600dp cutoff, not the width the
     * screen happens to be showing now) and the estimated downstream
     * bandwidth for slowness (unknown is not slow). The viewer's own
     * default, when set, outranks this inside [resolveStartBandDetailed]; this only
     * names the default Auto starts from.
     */
    private fun autoDefaultBandFor(rungBands: List<String>): String? {
        val smallestWidthDp = appContext.resources.configuration.smallestScreenWidthDp
        val downstreamKbps = connectivityProbe.downstreamBandwidthKbps()
        // RAM tier caps the Auto start too (LOW -> 480p): screen and
        // link alone started a low-RAM phone at 720p it cannot hold.
        val baseBand = ramTierAutoDefaultBand(
            AutoDefaultQuality.autoDefaultBand(
                isTablet = AutoDefaultQuality.isTablet(smallestWidthDp),
                isSlowNetwork = AutoDefaultQuality.isSlowNetwork(downstreamKbps),
            ),
            appContext.ramTier(),
        )
        return AutoDefaultQuality.clampToLadder(baseBand, rungBands)
    }

    /** Read the staged ladder for the address now playing, if this scope has one. */
    /**
     * 3819 quality change: server ladder may name one rung (720p)
     * while the HLS master really carries 480/720/1080. Expand the
     * sheet from the player's own track report — same streamId, so
     * picking 480/1080 only pins the in-manifest variant: no stream
     * restart, position and audio track are preserved by Media3.
     */
    private fun expandQualityRungsFromTracks(tracks: Tracks) {
        if (!isActiveOwner()) return
        val plan = ladderPlan ?: return
        val activeId = _ui.value.activeRendition?.playback?.streamId ?: return
        if (activeId == "local") return
        // 3831 audit: short-side heights, supported variants only.
        val heights = InManifestVariant.supportedHeights(tracks)
        if (heights.size <= 1) return
        val activeRung = plan.rungs.firstOrNull { it.streamId == activeId }
        // Same copy, same shape: expanded in-manifest bands
        // inherit the active copy's protocol/MIME (a DASH
        // manifest's bands are DASH, never relabelled HLS).
        val activeProtocol = activeRung?.resolvedProtocol
            ?: _ui.value.activeRendition?.playback?.resolvedProtocol()
        val activeMime = activeRung?.resolvedMimeType
            ?: _ui.value.activeRendition?.playback?.resolvedMimeType()
        // Merge, never replace: distinct-handle prints keep their own
        // rungs/headers/size; in-manifest bands missing from the plan
        // are added on the active handle.
        val expanded = heights
            .map { h ->
                plan.rungs.firstOrNull { it.band == "${h}p" && it.streamId == activeId }
                    ?: LadderRung(
                        band = "${h}p", streamId = activeId,
                        backupHandles = activeRung?.backupHandles.orEmpty(),
                        label = "${h}p",
                        // Unknown shape keeps the legacy manifest
                        // assumption; proven DASH/progressive
                        // never reads as HLS.
                        isHls = activeProtocol?.let { it == "hls" },
                        headers = activeRung?.headers.orEmpty(),
                        hostName = activeRung?.hostName ?: _ui.value.hostName,
                        // APK4643: in-manifest expansion is the SAME
                        // copy — its subtitle truth rides along, or
                        // proven-none/proven reads Checking/none.
                        subtitleTruth = activeRung?.subtitleTruth,
                        protocol = activeProtocol,
                        mimeType = activeMime,
                    )
            }
            .filter { VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap) }
        if (expanded.size <= 1) return
        val otherPrints = plan.rungs.filter { it.streamId != activeId }
        val rungs = (expanded + otherPrints).distinctBy { it.band }
        if (rungs.map { it.band } == plan.rungs.map { it.band }) return
        val currentBand = _ui.value.qualityBand ?: plan.startBand
        ladderPlan = plan.copy(rungs = rungs)
        // 3831 audit root cause: expansion was ephemeral — the next
        // armQualityChoices re-read the staged single-720 plan and
        // clobbered the sheet back to Auto·720 + 720. Stage it, and
        // re-configure the director on the same band/auto truth.
        store.stageAutoLadder(
            activeId, rungs, plan.startBand, plan.auto,
            explicitStart = plan.explicitStart, resolvedStart = true,
            autoBand = plan.autoBand, lockedWinner = plan.lockedWinner,
        )
        store.autoQuality.configure(rungs, currentBand, plan.auto)
        store.autoQuality.lock()
        // 3834: share proven in-manifest bands back to Detail (same
        // scope key) so its selector matches this sheet.
        val scope = store.peekWorkRef(activeId) ?: store.currentSyncScope()
        PlayerSessionStore.expandedBandsKey(scope?.workRef, scope?.season, scope?.episode)
            ?.let { key ->
                store.stageExpandedBands(
                    key,
                    rungs.filter { it.streamId == activeId }.map { it.band },
                )
                store.stagePickedBand(key, currentBand, plan.auto)
            }
        _ui.update { it.copy(qualityRungs = rungs) }
        // Quality lock: expansion re-configured the director after
        // applyManualVideoConstraint already ran for this tracks
        // report — re-assert the pin on the expanded truth now, not
        // on some later report that may never come.
        applyManualVideoConstraint()
    }

    /**
     * 3831 audit: stage a quality pick as plan truth. The same-handle
     * pick used to update only UI + pin; the staged plan still said
     * Auto/start-720, so the next re-arm (settings collect, bundle
     * collect, seek recovery, retry) reverted the pick to Auto·720.
     */
    private fun stageQualityPick(plan: PlayerSessionStore.AutoLadderPlan, rung: LadderRung, auto: Boolean) {
        ladderPlan = PlayerSessionStore.AutoLadderPlan(
            plan.rungs, rung.band, auto, resolvedStart = true,
            autoBand = if (auto) rung.band else null,
            explicitStart = !auto,
        )
        ladderPlanHandle = rung.streamId
        store.stageAutoLadder(
            rung.streamId, plan.rungs, rung.band, auto,
            explicitStart = !auto, resolvedStart = true,
            autoBand = if (auto) rung.band else null,
        )
        store.autoQuality.configure(plan.rungs, rung.band, auto)
        store.autoQuality.lock()
        store.setAutoBand(if (auto) store.autoQuality.currentBand else null)
        // Auto-quality-lock: pin now, not only on the next tracks report —
        // re-selecting Auto on the rung already playing fires no new report.
        applyManualVideoConstraint()
        val scope = store.peekWorkRef(rung.streamId) ?: store.currentSyncScope()
        PlayerSessionStore.expandedBandsKey(scope?.workRef, scope?.season, scope?.episode)
            ?.let { store.stagePickedBand(it, rung.band, auto) }
        cacheCurrentEpisodeFromPlan(preferredStreamId = rung.streamId)
    }

    /** Bank a switch position under old+new handles (quality/print). */
    private fun bankSwitchPosition(newHandle: String?, positionMs: Long) {
        if (positionMs <= 0L) return
        resumeGuardMs = positionMs
        newHandle?.let { resumeByTarget[currentResumeMapKey(it)] = positionMs }
        activeResumeMapKey?.let { resumeByTarget[it] = positionMs }
        _ui.value.activeRendition?.playback?.streamId?.let {
            resumeByTarget[currentResumeMapKey(it)] = positionMs
        }
        bankSeekDurable(positionMs)
    }

    private fun armQualityChoices() {
        if (!isActiveOwner()) return
        // A quality switch is staging toward another rung: re-arming
        // from the still-active rung would overwrite the optimistic
        // sheet state and the manual pin mid-stage. The commit (or a
        // cancel via a new bundle) re-arms from the real rung.
        if (stagedKind == StagedKind.QUALITY) return
        val handle = _ui.value.activeRendition?.playback?.streamId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return
        if (handle == "local") {
            armLocalQualityChoices()
            return
        }
        // b3745: a plan from a previous title/episode must never serve this
        // handle — clear before any early return below.
        if (ladderPlanHandle != handle) {
            // 3777: do not drop the plan yet — a failover handle in the
            // same bundle reuses it below; the bundle check there is the
            // stale-title guard. Only the auto-rung pointer resets.
            autoRungHandle = null
        }
        val staged = store.peekAutoLadder(handle) ?: run {
            // 3777: failover can land on a bundle print/backup that was
            // never staged (next-print outside the ladder). If this
            // handle belongs to the CURRENT bundle, the scope's plan is
            // still the truth — reuse + restage it under the new handle
            // so AUTO and Change quality survive the hop. A handle from
            // another title (not in this bundle) gets nothing.
            val bundleHandles = _ui.value.bundle?.renditions?.flatMap { rendition ->
                listOfNotNull(rendition.playback.streamId) + rendition.playback.backupStreamIds
            }.orEmpty().toSet()
            val carried = ladderPlan?.takeIf {
                // Same-bundle proof: BOTH the handle we came from and the
                // handle we landed on are in this bundle. A new title's
                // bundle never contains the old title's handle.
                handle in bundleHandles && ladderPlanHandle in bundleHandles
            }
            if (carried == null) {
                // 3797: no staged plan (bundle/deep-link/next-print path
                // Detail never staged) must still arm Auto once, locked
                // — the service director already arms from the bundle
                // ladder; the UI stayed qualityAuto=false, so the pill
                // read bare band / nothing. Synthesise the same plan
                // here through the one resolver: no hand-pick means
                // Auto (single rung included, AUTO·720P); a preserved
                // manual band or a Settings default stays bare.
                val bundle = _ui.value.bundle
                val bundleRungs = bundle?.let { bundleLadderRungs(it) }.orEmpty()
                    .filter { VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap) }
                if (bundle == null || bundleRungs.isEmpty() || handle !in bundleHandles) {
                    _ui.update { it.copy(qualityRungs = emptyList(), qualityAuto = false, qualityBand = null) }
                    return
                }
                val landedBand = ladderBandForHandle(bundleRungs, handle)
                val manual = if (preserveManualBandOnNextArm) {
                    PlayerAuditPolicy.manualBandCarry(manualVideoBand, bundleRungs.map { it.band })
                } else null
                val resolved = if (manual != null) null else resolveStagedStart(
                    stagedStartBand = landedBand,
                    stagedAuto = true,
                    stagedExplicit = false,
                    defaultBand = defaultQualityBand,
                    defaultBandSet = defaultQualitySet,
                    autoDefaultBand = autoDefaultBandFor(bundleRungs.map { it.band }),
                    rungBands = bundleRungs.map { it.band },
                    dataSaver = dataSaver,
                    onWifi = connectivityProbe.current() == NetworkClass.WIFI,
                )
                val startBand = manual ?: resolved?.band ?: landedBand ?: bundleRungs.first().band
                val auto = manual == null && (resolved?.auto ?: true)
                val plan = PlayerSessionStore.AutoLadderPlan(
                    rungs = bundleRungs,
                    startBand = startBand,
                    auto = auto,
                    autoBand = if (auto) startBand else null,
                    explicitStart = manual != null,
                    resolvedStart = true,
                )
                store.stageAutoLadder(
                    handle, plan.rungs, plan.startBand, plan.auto,
                    explicitStart = plan.explicitStart,
                    resolvedStart = true, autoBand = plan.autoBand,
                )
                plan
            } else {
            val landed = ladderBandForHandle(carried.rungs, handle)
            // APK4423: carried restage painted the landed 1080 band
            // locally even though the store capped its copy.
            val restagedStart = autoArmStartBand(
                landedBand = landed,
                planStartBand = carried.startBand,
                auto = carried.auto,
                explicitStart = carried.explicitStart || carried.lockedWinner,
                rungBands = carried.rungs.map { it.band },
            )
            val restaged = carried.copy(
                startBand = restagedStart,
                autoBand = if (carried.auto) {
                    autoArmStartBand(
                        landedBand = carried.autoBand,
                        planStartBand = restagedStart,
                        auto = true,
                        explicitStart = carried.explicitStart || carried.lockedWinner,
                        rungBands = carried.rungs.map { it.band },
                    )
                } else {
                    carried.autoBand
                },
                resolvedStart = true,
            )
            store.stageAutoLadder(
                handle, restaged.rungs, restaged.startBand, restaged.auto,
                explicitStart = restaged.explicitStart,
                resolvedStart = true, autoBand = restaged.autoBand,
                lockedWinner = restaged.lockedWinner,
            )
            restaged
            }
        }
        // The detail screen already gates what it stages, but a deep link or a membership
        // that lapsed mid-session could still hand us a premium rung. The player applies the
        // same rule at the point the switch is built, so no premium choice is ever offered.
        val rungs = staged.rungs.filter { VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap) }
        // Explicit start filtered out here (membership/trial
        // lapsed between Detail and player): the re-resolve below
        // would silently start another quality. Name the premium
        // cap once; the actual start band paints in the pill.
        if (staged.explicitStart && staged.startBand != null &&
            rungs.none { sameBand(it.band, staged.startBand) } &&
            staged.rungs.any { sameBand(it.band, staged.startBand) }
        ) {
            qualityNoticeOnce(
                "premium-cap:${staged.startBand}",
                "Selected ${staged.startBand} is premium - " +
                    "playing the best free quality instead.",
            )
        }
        if (rungs.isEmpty()) {
            ladderPlan = null
            ladderPlanHandle = null
            _ui.update { it.copy(qualityRungs = emptyList()) }
            return
        }
        // The standing default band (plan §5 step 10): an explicit tap outranks it, it
        // outranks Auto's pick, and a band missing from this ladder is ignored. The
        // auto default (8 Dec 2026) replaces the flat 480p start when the viewer
        // never picked a default: phone 720p, tablet 1080p, slow link 480p — the
        // viewer's own default, when set, still wins inside resolveStartBandDetailed.
        // G5 (9 Dec 2026): the detailed resolver names which path chose the
        // start rung, and the staged band only wins when the staging says
        // it was an explicit tap — a Play-button winner's 1080p no longer
        // outranks the auto default. The log line below is the one the
        // next Revyl-style report reads to name the path that fired.
        val autoDefault = autoDefaultBandFor(rungs.map { it.band })
        // b3745 single resolver: a resolved staged plan is the truth the
        // service already opened on — re-resolving here diverged UI/cache
        // from the active print. Only unresolved (legacy/deep-link) plans
        // resolve here, through the same helper Detail uses.
        if (staged.resolvedStart && staged.startBand != null &&
            // Category match: a resolved 720p start on an "HD"
            // rung is resolved, not a cue to re-resolve into a
            // different (settings/Auto) quality.
            rungs.any { sameBand(it.band, staged.startBand) }
        ) {
            val wasPreservingManual = preserveManualBandOnNextArm
            val preservedManual = if (wasPreservingManual) {
                PlayerAuditPolicy.manualBandCarry(manualVideoBand, rungs.map { it.band })
            } else null
            preserveManualBandOnNextArm = false
            // APK4423 paint defence: a resolved Auto plan naming
            // >720 beside a <=720 rung never paints AUTO 1080P.
            val cappedStagedStart = if (preservedManual != null) {
                staged.startBand
            } else {
                autoArmStartBand(
                    landedBand = staged.startBand,
                    planStartBand = null,
                    auto = staged.auto,
                    explicitStart = staged.explicitStart || staged.lockedWinner,
                    rungBands = rungs.map { it.band },
                )
            }
            val plan = staged.copy(
                rungs = rungs,
                startBand = preservedManual ?: cappedStagedStart,
                auto = if (preservedManual != null) false else staged.auto,
                autoBand = staged.autoBand?.takeIf { band -> rungs.any { it.band == band } }
                    ?.let { band ->
                        if (preservedManual != null) band else autoArmStartBand(
                            landedBand = band,
                            planStartBand = cappedStagedStart,
                            auto = staged.auto,
                            explicitStart = staged.explicitStart || staged.lockedWinner,
                            rungBands = rungs.map { it.band },
                        )
                    }
                    ?: if (staged.auto) cappedStagedStart else null,
                explicitStart = staged.explicitStart || preservedManual != null,
            )
            ladderPlan = plan
            ladderPlanHandle = handle
            // 3892: carried fallback never overwrites original manual
            // category — later episode returns to it when available.
            manualVideoBand = when {
                wasPreservingManual && manualVideoBand != null -> manualVideoBand
                plan.auto -> null
                else -> plan.startBand
            }
            applyVideoSizeConstraint(lockedVideoConstraint(plan.auto, plan.startBand))
            applyManualVideoConstraint()
            // Initial manual start arms step-down too, not only a
            // mid-play quality switch.
            if (!plan.auto) armManualQualityStepDown(manualVideoBand)
            if (plan.auto) {
                autoRungHandle = plan.rungs.firstOrNull { it.band == plan.startBand }?.streamId ?: handle
            }
            _ui.update {
                it.copy(
                    qualityRungs = plan.rungs,
                    qualityBand = plan.startBand ?: it.qualityBand,
                    qualityAuto = plan.auto,
                    dataSaverCappedStart = false,
                )
            }
            return
        }
        val decision = resolveStartBandDetailed(
            stagedStartBand = staged.startBand,
            stagedAuto = staged.auto,
            defaultBand = defaultQualityBand,
            rungBands = rungs.map { it.band },
            defaultBandSet = defaultQualitySet,
            autoDefaultBand = autoDefault,
            stagedExplicit = staged.explicitStart,
        )
        val (startBand, auto) = decision.band to decision.auto
        // Data Saver caps the start on mobile data — 480p when the ladder has it —
        // and the auto pointer with it, so Auto cannot quietly start above the cap.
        // The rungs themselves are untouched: the viewer can still switch up.
        // Frame-audit P2 (29 Nov 2026): the cap NEVER applies to an explicit
        // start — a band the viewer tapped is a decision, and a decision
        // outranks the saver. The cap is Auto's own pick only.
        val onWifi = connectivityProbe.current() == NetworkClass.WIFI
        val cappedStartBand = if (staged.explicitStart) {
            startBand
        } else {
            DataSaver.capBand(startBand, rungs.map { it.band }, dataSaver, onWifi)
        }
        val cappedAutoBand = staged.autoBand
            ?.takeIf { band -> rungs.any { it.band == band } }
            ?.let {
                // 3872: explicit/manual start is never Data-Saver capped.
                if (staged.explicitStart) it
                else DataSaver.capBand(it, rungs.map { it.band }, dataSaver, onWifi)
            }
        // G5 (9 Dec 2026): one line per arm, naming the path that chose the
        // start rung — the next Revyl-style report reads this, not the rung.
        Log.d(
            "PlayerViewModel",
            "auto-start: $cappedStartBand auto=$auto source=${decision.source.label} " +
                "staged=${staged.startBand} autoDefault=$autoDefault" +
                if (cappedStartBand != startBand) " (Save data started in low quality)" else "",
        )
        val wasPreservingManual = preserveManualBandOnNextArm
        val preservedManual = if (wasPreservingManual) {
            PlayerAuditPolicy.manualBandCarry(manualVideoBand, rungs.map { it.band })
        } else null
        preserveManualBandOnNextArm = false
        val plan = staged.copy(
            rungs = rungs,
            startBand = preservedManual ?: cappedStartBand,
            auto = if (preservedManual != null) false else auto,
            autoBand = cappedAutoBand,
            explicitStart = staged.explicitStart || preservedManual != null,
        )
        ladderPlan = plan
        ladderPlanHandle = handle
        // A1: a non-Auto start band is a decision (explicit tap or standing
        // default), so it pins the variant too; an Auto start clears any
        // stale pin. Re-applied on every re-arm, so a failover hop onto a
        // backup handle keeps the pin — the staged plan for the new handle
        // carries the same auto flag selectQualityBand staged it with.
        // 3892: carried fallback never overwrites original manual
            // category — later episode returns to it when available.
            manualVideoBand = when {
                wasPreservingManual && manualVideoBand != null -> manualVideoBand
                plan.auto -> null
                else -> plan.startBand
            }
        applyVideoSizeConstraint(lockedVideoConstraint(plan.auto, plan.startBand))
        applyManualVideoConstraint()
        if (plan.auto) autoRungHandle = staged.startBand?.let { band ->
            // The same cap as the start band above: Auto's first rung is the
            // capped one on mobile data, not the staged one above it.
            val capped = if (staged.explicitStart) band
                else DataSaver.capBand(band, rungs.map { it.band }, dataSaver, onWifi)
            plan.rungs.firstOrNull { it.band == capped }?.streamId
        } ?: handle
        _ui.update {
            it.copy(
                qualityRungs = plan.rungs,
                qualityBand = plan.startBand ?: it.qualityBand,
                qualityAuto = plan.auto,
                // Frame-audit P2: the player says so when Data Saver capped
                // the start — the Quality sheet names the capped start, so
                // the viewer knows why Auto began at 480p instead of
                // guessing. An explicit start is never capped, so never set.
                dataSaverCappedStart = !staged.explicitStart && cappedStartBand != startBand,
            )
        }
        if (!plan.auto) armManualQualityStepDown(manualVideoBand)
    }

    /**
     * Device-proof quality failure (7 Dec 2026, Revyl build 2811): the
     * in-player options menu's "Quality: Auto" row closed without ever
     * opening a quality list on a downloaded file — tapped four times.
     * showQualitySheet returns silently when qualityRungs is empty, and
     * the rungs are empty for a local file because nothing is ever staged
     * for it (peekAutoLadder("local") is null, so armQualityChoices
     * returned before arming anything). A downloaded file has one
     * quality — the file itself — so arm it as a single rung: the sheet
     * then opens with Auto selected, the one rung, and the note the More
     * sheet already promises ("the sheet itself explains a single-rung
     * title"). Tapping the rung is a no-op (selectQualityBand returns
     * early on the same streamId) and tapping Auto keeps Auto. No cap
     * applies: a file on the device is not a download, so Data Saver
     * has nothing to cap.
     */
    private fun armLocalQualityChoices() {
        val rendition = _ui.value.activeRendition ?: return
        // 3726: never arm a fake local rung for live/no-ladder titles.
        if (rendition.playback.streamId != "local") return
        // 3718: print.label is the TITLE (PlayBundle Session 121) —
        // using it as the band made the sheet read "Auto · ONE PIECE".
        // The rung names the real resolution, or honestly what it is.
        val band = PlayerAuditPolicy.localQualityBand(
            rendition.print.resolution,
            isLocal = rendition.playback.streamId == "local",
        )
        val rung = LadderRung(
            band = band,
            streamId = "local",
            label = rendition.playback.label?.takeIf { it.isNotBlank() } ?: "Current version",
            // A kept manifest is still a manifest locally:
            // preserve its shape instead of forcing progressive.
            isHls = rendition.playback.resolvedProtocol()
                ?.let { it == "hls" },
            protocol = rendition.playback.resolvedProtocol(),
            mimeType = rendition.playback.resolvedMimeType(),
        )
        // Team B (APK4480): a downloaded file has ONE fixed
        // quality — it is not Auto. Marking it Auto capped its
        // paint at 720, so a 1080p / 952 MB file played
        // labelled AUTO 720P. Fixed band paints honestly.
        val plan = PlayerSessionStore.AutoLadderPlan(
            rungs = listOf(rung),
            startBand = band,
            auto = false,
            autoBand = null,
            explicitStart = true,
        )
        ladderPlan = plan
        ladderPlanHandle = "local"
        autoRungHandle = "local"
        // A1: a local file is one variant under Auto — no pin, and any
        // stale pin from the previous title is cleared.
        manualVideoBand = null
        applyVideoSizeConstraint(null, clearFloor = true)
        // G5 (9 Dec 2026): the local file is its own start rung — one line,
        // same shape as the staged path, so the report can name it too.
        Log.d("PlayerViewModel", "auto-start: $band auto=false source=local file")
        _ui.update {
            it.copy(
                qualityRungs = plan.rungs,
                qualityBand = plan.startBand,
                qualityAuto = false, // saved file: fixed actual band, never Auto-capped
                dataSaverCappedStart = false,
            )
        }
    }

    /**
     * Screenshot pass 4 (1 Dec 2026): the position a switch or a retry resumes from.
     *
     * The old code read only the MediaController's current position — which is 0 while a
     * load has not started yet. On a stalled resume load (the viewer stopped at 1:43,
     * the re-entry load never reached READY, the stuck card offers "Play at 480p"),
     * the 480p switch therefore restarted at 0:00 instead of 1:43. The remembered
     * resume point for the active key is the truth then: rememberResume wrote it on
     * exit and the entry seed refreshed it from the history row / sync account. A live
     * position still wins whenever the controller has one, so a mid-scene switch is
     * exact; the remembered point only covers the never-started load. Edge, accepted:
     * a deliberate seek back to 0:00 followed by a stalled switch resumes at the
     * remembered point instead of 0 — the viewer can seek back, and the alternative
     * is losing the resume point entirely.
     */
    private fun switchPositionMs(): Long =
        // 3487: the live position only wins once the resume guard is
        // satisfied — before that it is the lost position (0:05 for a
        // 1:00 resume) and returning it restarted the switch there.
        // PL-16 fallback order below the guard is unchanged.
        ResumeGuard.switchPositionMs(
            guardMs = resumeGuardMs,
            currentMs = controller?.takeIf { it.isConnected }?.currentPosition,
            lastPlayingMs = lastPlayingPositionMs,
            rememberedMs = rememberedResumeMs(),
            uiPositionMs = _ui.value.positionMs,
        )

    /**
     * Choose a rung, or give the choice back to Auto ([band] = `auto`).
     *
     * The position is carried over, which is the whole point of a quality switch: a viewer
     * who asks for Full HD mid-scene must not be sent back to the beginning. Switching to a
     * rung means starting playback on that rung's own handle — the address is still only ever
     * ours, and the ladder plus that rung's runner-ups are re-staged under it first so a CDN
     * that refuses still hops silently instead of showing an error.
     */
    fun selectQualityBand(
        band: String?,
        fromStepDown: Boolean = false,
        stepDownFromBand: String? = null,
        unavailableFromBand: String? = null,
    ) {
        if (!fromStepDown) _ui.update { it.copy(pendingQualityBand = band) }
        val plan = ladderPlan
        if (plan == null) {
            _ui.update { it.copy(pendingQualityBand = null) }
            // Never a silent dead tap: close the sheet so the message
            // is visible (a snackbar under the sheet dialog is not).
            hideQualitySheet()
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Quality choices are not available for this title"))
            }
            return
        }
        // A fresh viewer pick may speak again; a step-down chain
        // keeps the gate so each step toasts exactly once.
        if (!fromStepDown) manualStepDownToasts.reset()
        val wantedAuto = band.isNullOrBlank() || band.equals(LadderForScope.AUTO, ignoreCase = true)
        val targetBand = if (wantedAuto) {
            // 3831 audit: band-keyed, never handle lookup — expanded
            // in-manifest rungs share one handle, so first-match by
            // handle named the lowest band, not Auto's start band.
            // APK4414 defence: an uncapped staged autoBand 1080
            // must never re-target Auto above 720 while a <=720
            // rung exists (stageAutoLadder caps it too).
            val rawAuto = plan.autoBand ?: plan.startBand
                ?: autoRungHandle?.let { handle -> plan.rungs.firstOrNull { it.streamId == handle }?.band }
            if ((bandHeight(rawAuto.orEmpty())) >
                LadderForScope.AUTO_FIRST_FRAME_CEILING
            ) {
                plan.rungs.filter {
                    bandHeight(it.band) in 1..LadderForScope.AUTO_FIRST_FRAME_CEILING
                }.maxByOrNull { bandHeight(it.band) }?.band ?: rawAuto
            } else rawAuto
        } else {
            band
        }
        var rung = plan.rungs.firstOrNull { it.band.equals(targetBand, ignoreCase = true) }
            ?: plan.rungs.firstOrNull { sameBand(it.band, targetBand) }
        var unavailableFrom = unavailableFromBand
        if (rung == null && !wantedAuto && targetBand != null) {
            // Wish vs need: chosen quality not offered -> highest lower
            // available plays at once with a small message, never stuck.
            // The message waits for the actual loaded band (mint truth)
            // at commit — naming the planned lower here lied whenever
            // the mint landed a different variant.
            val lower = ManualQualityFallbackPolicy.nextLower(targetBand, plan.rungs.map { it.band })
            if (lower != null) {
                rung = plan.rungs.firstOrNull { it.band.equals(lower, ignoreCase = true) }
                if (rung != null) unavailableFrom = targetBand
            }
        }
        if (rung == null) {
            _ui.update { it.copy(pendingQualityBand = null) }
            // Audit bug (b): the old code returned silently, so a tap on a band the
            // scope does not offer did nothing at all — no switch, no message. The
            // viewer is told, in the same snackbar every other player message uses.
            // The sheet closes first or the message renders under it.
            hideQualitySheet()
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("That quality is not offered for this title"))
            }
            return
        }
        // Team B: a local file's quality is fixed. Tapping Auto
        // or its rung only closes the sheet — it must not flip
        // the label back to Auto-capped 720, pin a variant, or
        // overwrite the remembered default quality.
        if (rung.streamId == "local") {
            _ui.update {
                it.copy(
                    qualitySheetVisible = false,
                    qualityBand = rung.band,
                    qualityAuto = false,
                    pendingQualityBand = null,
                )
            }
            return
        }
        if (!VipQualityGate.allowsBand(rung.band, premiumAccess, freeQualityCap)) {
            _ui.update { it.copy(pendingQualityBand = null) }
            hideQualitySheet()
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message(VipQualityGate.lockedMessage(freeQualityCap)))
            }
            return
        }
        val active = _ui.value.activeRendition
        val previousBand = _ui.value.qualityBand
        val previousAuto = _ui.value.qualityAuto
        val auto = wantedAuto
        // Frame-audit P2: a manual rung tap is an explicit choice — it
        // clears any "Data Saver capped the start" note, since the viewer
        // has now chosen the rung themselves.
        // v97 label fix: pick committed — old copy actual height
        // is stale for the new pick until its tracks report.
        _ui.update { it.copy(qualitySheetVisible = false, qualityBand = rung.band, qualityAuto = auto, dataSaverCappedStart = false, playingVideoHeight = null, playingVideoBitrate = null) }
        // A1 + quality lock: a manual pick pins the in-manifest variant
        // at this band's height; re-selecting Auto pins its locked band
        // at the category ceiling — Auto chooses once and locks, it
        // never hands the manifest back to Media3 ABR. Applied before
        // the same-rung early return below: picking
        // the rung already playing still pins it — the old code returned
        // silently there, which would have left the variant unpinned.
        // The pin cannot fight Auto: a manual pick configures Auto off
        // at commit ([commitQualitySwitch]), and Auto re-arms only when
        // the pin is cleared here.
        manualVideoBand = if (auto) null else rung.band
        // 3892: quality choice becomes remembered default. A
        // step-down is not a choice: it must not overwrite the
        // viewer's remembered band with the lower fallback.
        if (!fromStepDown) viewModelScope.launch {
            settingsRepository.saveDefaultQuality(if (auto) "auto" else rung.band)
        }
        // Viewer pick supersedes any refused-band pin.
        store.clearRefusedBandFallback()
        applyVideoSizeConstraint(lockedVideoConstraint(auto, rung.band))
        applyManualVideoConstraint()
        if (rung.streamId == active?.playback?.streamId) {
            // Black start, same handle, different band: expanded
            // rungs share one handle, so pinning alone never
            // replaces the black progressive file already loading
            // (Stranger manual 720p Loading 50s; the 8s step-down
            // chain 720->540->480 hit this same branch every time
            // and never re-minted). No first frame + a real band
            // change commits: re-mint at the picked band.
            if (ManualQualityFallbackPolicy.shouldRemintSameHandle(
                    renderedFirstFrameThisAttempt, previousBand, previousAuto, rung.band, auto,
                )
            ) {
                cancelStagedSwitch()
                val title = _ui.value.pendingTitle ?: active?.viewerLabel() ?: Brand.name
                commitQualitySwitch(plan, rung, auto, title, fromStepDown, stepDownFromBand, unavailableFrom)
                return
            }
            // Picking the rung already playing also abandons any switch
            // still staging toward another rung — the viewer changed
            // their mind back, so the old picture simply stays.
            cancelStagedSwitch()
            // Same-rung manual tap on a black screen still needs the
            // 8s step-down armed (APK4397 manual 720 Loading 50s).
            if (!auto) armManualQualityStepDown(rung.band)
            stageQualityPick(plan, rung, auto)
            // Visible feedback for the already-playing pick too — a
            // sheet that just closes reads as a tap that did nothing.
            // The rung band IS the actual band here (already loading).
            emitQualityToast(auto, rung.band, stepDownFromBand, unavailableFrom, fromStepDown)
            return
        }

        val title = _ui.value.pendingTitle ?: active?.viewerLabel() ?: Brand.name
        // Staged switch (13 Dec 2026, [StagedSwitchPolicy]): while a
        // real picture is up with a healthy cushion, the old rendition
        // KEEPS PLAYING while a muted loader proves the new rung's
        // bytes at the switch position into the shared cache; only
        // then does the switch commit, onto cached bytes. The
        // director/staging writes move to commit time on purpose:
        // configuring Auto at tap time would let the service's Auto
        // ticker re-sync to the old rung and fight the staging, and
        // staging the ladder early would let a re-arm overwrite the
        // optimistic sheet state. When staging is not safe (live,
        // offline, thin cushion, no picture yet) the commit is
        // immediate, exactly as before.
        val c = controller
        val stage = active != null && active.playback.drm == null && c != null && c.isConnected &&
            StagedSwitchPolicy.shouldStageQuality(
                playbackReady = c.playbackState == Player.STATE_READY,
                isLive = _ui.value.isLive,
                hasNetwork = connectivityProbe.current() != NetworkClass.NONE,
                oldBufferedAheadMs = bufferedOf(c) - c.currentPosition,
                targetIsActive = false,
            )
        if (!stage) {
            cancelStagedSwitch()
            commitQualitySwitch(plan, rung, auto, title, fromStepDown, stepDownFromBand, unavailableFrom)
            return
        }
        stageQualitySwitch(plan, rung, auto, title, active!!, fromStepDown, stepDownFromBand, unavailableFrom)
    }

    /**
     * 3902: the scope a same-episode reload must carry. The active
     * handle alone is not enough — a failover hop / recipe mint can
     * move playback onto a handle the scope was never staged under,
     * and a 480p quality reload then lost postId/S/E, so Next was
     * never re-planned (Poison). Fall back through every rendition
     * handle, then rebuild from the bundle target + published S/E.
     */
    private fun currentScopeForCarry(): PlayerSessionStore.SyncScope? {
        // A scope naming neither post nor episode cannot plan Next or
        // refresh a movie — keep looking for one that can.
        val activeScope = store.currentSyncScope()
        if (activeScope != null && (activeScope.postId > 0 || activeScope.episode > 0)) {
            return activeScope
        }
        val bundle = store.bundle.value ?: _ui.value.bundle
        if (bundle != null) {
            for (rendition in bundle.renditions) {
                val handles = listOfNotNull(rendition.playback.streamId) +
                    rendition.playback.backupStreamIds
                for (handle in handles) {
                    store.peekWorkRef(handle)
                        ?.takeIf { it.postId > 0 || it.episode > 0 }
                        ?.let { return it }
                }
            }
            val target = bundle.target
            val workRef = target.workKey?.takeIf { it.isNotBlank() }
            if (workRef != null && (target.id > 0 || target.episode > 0 ||
                    _ui.value.currentEpisode > 0)
            ) {
                return PlayerSessionStore.SyncScope(
                    workRef = workRef,
                    season = target.season.takeIf { it > 0 } ?: _ui.value.currentSeason,
                    episode = target.episode.takeIf { it > 0 } ?: _ui.value.currentEpisode,
                    postId = target.id.takeIf { it > 0 } ?: 0,
                    workType = target.workType,
                )
            }
        }
        return activeScope
    }

    /** Stage [scope] (or the carried current scope) under [handles]. */
    private fun carryScopeTo(
        handles: List<String>,
        scope: PlayerSessionStore.SyncScope? = currentScopeForCarry(),
    ): PlayerSessionStore.SyncScope? {
        if (scope == null) return null
        handles.distinct().forEach { store.stageWorkRef(it, scope) }
        return scope
    }

    /**
     * Manual band, no first frame in 8s -> next lower band.
     * Lane C1: never trust _ui.qualityAuto at arm time — callers
     * arm before the UI state flips to manual (initial manual
     * start, minted recipe), and the stale Auto flag silently
     * disarmed the timer, leaving the ~30 s deadline. Callers
     * gate Auto (plan.auto / manualVideoBand == null); the
     * fire-time decision re-checks Auto, frame, playing, pause.
     * Position is kept by commitQualitySwitch/switchPositionMs;
     * the label moves with selectQualityBand at once.
     */
    private fun armManualQualityStepDown(band: String?, restart: Boolean = false) {
        // Smooth: no pin, so no same-band copy-hop fight — ABR
        // drops/climbs inside the manifest and the service lower
        // walk owns a dead copy. Exact keeps the hop below.
        if (qualityMode == QualityMode.SMOOTH) {
            manualQualityStepDownJob?.cancel()
            manualQualityStepDownBand = null
            return
        }
        if (!isActiveOwner()) return
        if (band.isNullOrBlank()) return
        if (!restart && manualQualityStepDownJob?.isActive == true && manualQualityStepDownBand == band) return
        manualQualityStepDownJob?.cancel()
        manualQualityStepDownBand = band
        manualStepDownFrameAtArm = renderedFirstFrameThisAttempt
        manualQualityStepDownJob = viewModelScope.launch {
            kotlinx.coroutines.delay(ManualQualityFallbackPolicy.STEP_DOWN_AFTER_MS)
            // A deliberate pause is not slowness: wait it out, then
            // judge the resumed load on the same terms.
            while (controller?.playWhenReady == false &&
                manualVideoBand == band && !_ui.value.qualityAuto &&
                !(renderedFirstFrameThisAttempt && !manualStepDownFrameAtArm)
            ) {
                kotlinx.coroutines.delay(1_000L)
            }
            val c = controller
            if (!ManualQualityFallbackPolicy.shouldStepDown(
                    auto = _ui.value.qualityAuto,
                    bandStillCurrent = manualVideoBand == band,
                    renderedFrameSinceArm =
                        renderedFirstFrameThisAttempt && !manualStepDownFrameAtArm,
                    isPlaying = c?.isPlaying == true || _ui.value.isPlaying,
                    playWhenReady = c?.playWhenReady ?: true,
                    hasLower = true,
                )
            ) return@launch
            if (!isActiveOwner()) return@launch
            manualQualityStepDownBand = null
            // Manual pin hold (2 Jan 2027): no frame in the window
            // hops another copy of the SAME band (next wave, tried
            // winner excluded, audio/subtitle picks ride the plan),
            // never a silent step to a lower band. Waves spent =
            // clear words once; the service/give-up card owns the
            // end, and Change quality stays the viewer's choice.
            if (shouldAutoWaveFetch()) {
                moreRecipeRounds++
                retryCurrentCandidates(autoWave = true)
            } else {
                // Same scoped key as the give-up door: whichever
                // door exhausts first speaks once for this title,
                // the next title at the same band speaks again.
                qualityNoticeOnce(
                    "exact-fail:$band:" +
                        (store.bundle.value?.target?.id ?: 0),
                    exactQualityFailMessage(band),
                )
            }
        }
    }

    /**
     * The commit half of a quality switch: everything the tap used to
     * do at once, now done when the staged loader has proven the new
     * rung's bytes (or immediately, when staging was not safe). The
     * position is read HERE, at commit, so the seconds the old
     * rendition kept playing during staging are not replayed.
     */
    private fun commitQualitySwitch(
        plan: PlayerSessionStore.AutoLadderPlan,
        rung: LadderRung,
        auto: Boolean,
        title: String,
        fromStepDown: Boolean = false,
        stepDownFromBand: String? = null,
        unavailableFromBand: String? = null,
    ) {
        // Staged under a screen that has since been stacked under
        // another title: never commit over the owner's playback.
        if (!isActiveOwner()) return
        if (_ui.value.pendingQualityBand != null) {
            _ui.update { it.copy(pendingQualityBand = null) }
        }
        // Lane C1: the new band has shown no frame yet. The old
        // attempt's rendered frame kept this true across a quality
        // switch (startStreamHandle skips the reset for switches),
        // so the 8 s step-down always stood down and the viewer
        // sat black until the ~30 s deadline. Mid-play the start
        // clock is already spent (startAttemptAtMs == null), so
        // this only re-arms frame truth for the new band.
        // Bank the switch place BEFORE the frame clear (P4 class).
        val positionMs = switchPositionMs()
        bankRetryPosition(positionMs)
        renderedFirstFrameThisAttempt = false
        // v97 label fix: switch committed — clear stale actual.
        _ui.update { it.copy(firstFrameRendered = false, playingVideoHeight = null, playingVideoBitrate = null) }
        renderedFirstFrameAtMs = null
        val active = _ui.value.activeRendition
        stageQualityPick(plan, rung, auto)
        store.stageFailover(rung.streamId, rung.backupHandles)
        // 3872: manual quality switch keeps its recipe hosts — the
        // new rung handle had no staged plan, so its refusal had no
        // next host and the host name vanished.
        // 3902: carried, never dropped — even when no recipe covers
        // the new band, the plan rides along re-pointed at it, so
        // switching back recovers the hosts (see RecipeTypes).
        (_ui.value.bundle?.recipePlan ?: store.peekRecipePlan(
            active?.playback?.streamId.orEmpty(),
        ))?.carriedAcrossQualitySwitch(rung.band)?.let { bandPlan ->
            store.stageRecipePlan(rung.streamId, bandPlan)
            rung.backupHandles.forEach { store.stageRecipePlan(it, bandPlan) }
        }
        // The rung's own headers ride the commit too, so the real load
        // sends exactly what the staged loader proved with.
        // Rung headers only on rung handle: backups are other
        // hosts, cross-staging sends wrong Cookie/Referer.
        if (rung.headers.isNotEmpty()) store.stageHeaders(rung.streamId, rung.headers)
        // The work did not change, only its address: carry the scope
        // over (3902: through every handle / the bundle target, not
        // only the active handle), so a quality switch keeps resume
        // points AND the Next-episode plan against the same episode.
        carryScopeTo(listOf(rung.streamId) + rung.backupHandles)
        // D-35: carry the display metadata with the scope, so the loading state after a
        // quality switch still shows the poster instead of a black void.
        store.peekTitleMeta(active?.playback?.streamId)?.let { meta ->
            store.stageTitleMeta(rung.streamId, meta)
            rung.backupHandles.forEach { store.stageTitleMeta(it, meta) }
        }
        // PL-4 (player polish): a quality pick used to switch with no word —
        // the viewer could not tell whether the tap had landed. The toast
        // names the rung (or Auto) and fires only on a real switch: the
        // same-rung early return above stays silent, and the not-offered /
        // locked returns above already speak for themselves.
        // Batch4: bank the switch position under the NEW handle too —
        // a 429/retry on the new rung reads resumeByTarget[newKey],
        // which was empty, so Retry restarted at 0:10 losing 24:30.
        // Exact, not max: switchPositionMs already judged the
        // guard/loss cases; keeping an older further point here
        // sent a seek-back-then-switch retry forward again.
        bankSwitchPosition(rung.streamId, positionMs)
        if (!auto) armManualQualityStepDown(rung.band) else { manualQualityStepDownJob?.cancel(); manualQualityStepDownBand = null }
        // Recipe rung: startStreamHandle would reload the SAME
        // minted URL (old band, direct key) under the new label —
        // Stranger Things manual 720p kept loading the black 1080p
        // file while the 720p download played — or, for a catalog
        // rung handle, load the legacy stream door, which backend
        // 409s for recipe copies (filesunny). Either way re-mint
        // the carried plan at the rung band; only a mint failure
        // falls back to the handle path.
        val bandPlan = store.peekRecipePlan(rung.streamId)
            ?.let { it.forBand(rung.band) ?: it.carriedAcrossQualitySwitch(rung.band) }
        // Toast truth: with no mint, the rung band is what loads and
        // the toast may name it now. With a mint, the toast waits
        // for the minted band below — naming the rung here claimed
        // a quality that had not loaded yet (and sometimes never did).
        if (bandPlan == null) {
            emitQualityToast(auto, rung.band, stepDownFromBand, unavailableFromBand, fromStepDown)
        }
        // APK4414: forBand null (no recipe truth-covers the tapped
        // band) used to reload the SAME direct 1080 URL under the
        // new label — every quality tap black. Carried plan mints
        // tier-2 hosts at the tapped band instead.
        if (bandPlan != null) {
            val index = store.activeRenditionIndex.value.coerceAtLeast(0)
            viewModelScope.launch {
                val runner = recipeRunner()
                // Team A APK4480: step-down re-mint raced wave1 only
                // (Naruto vidara/vstream/vsembed at 1080, 720, 480),
                // never wave2 hosts (filesunny/todayfiles). Race
                // waves here exactly like Detail/give-up do.
                suspend fun fetchSwitchWave(excludeIds: List<String>, quality: String?) =
                    bandPlan.releaseId?.toInt()?.takeIf { it > 0 }?.let { releaseId ->
                        runCatching {
                            withTimeoutOrNull(15_000L) {
                                catalogRepository.playV2(
                                    releaseId,
                                    legacyReleaseId = true,
                                    quality = quality,
                                    excludeRecipeIds = excludeIds,
                                    batchLimit = RecipeWavePolicy.batchLimit(panelRaceHosts),
                                )
                            }
                        }.getOrNull()?.recipePlan()
                    }
                val attempt = raceRecipeWaves(
                    initialPlan = bandPlan,
                    runner = runner,
                    autoRace = auto,
                    autoMaxHeight = if (auto) autoRaceMaxHeight() else null,
                    fetchNextWave = { excludeIds ->
                        fetchSwitchWave(excludeIds, rung.band)
                    },
                ).attempt
                val minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
                // Manual pin hold: a wrong-category mint (480 seed
                // for a 720 pick) must not relabel the pin/label
                // silently (only a "Quality: 480p" toast) — reject
                // it like handleRecipeRemint /
                // mintStagedPlanBeforeStream do; the lower loop
                // below then speaks the unavailable message.
                // Smooth: a lower-category mint still plays under
                // the cap (label names actual); Exact rejects it
                // so the pin is never silently dropped.
                val mintedBandOk = auto || minted?.band == null ||
                    (qualityMode == QualityMode.SMOOTH &&
                        smoothMintWithinCap(minted.band, rung.band)) ||
                    ManualQualityFallbackPolicy.sameCategory(
                        minted.band, rung.band,
                    )
                if (minted != null && mintedBandOk &&
                    (auto || manualVideoBand == rung.band)
                ) {
                    val actualBand = ManualQualityFallbackPolicy.actualBand(minted.band, rung.band)
                    if (!auto && actualBand != rung.band &&
                        qualityMode == QualityMode.EXACT
                    ) {
                        manualVideoBand = actualBand
                        armManualQualityStepDown(actualBand)
                    }
                    applyMintedRecipe(bandPlan, minted, index, positionMs, manual = !auto)
                    // Smooth lower mint: toast names selected ->
                    // actual, never a bare lower "Quality:" that
                    // reads as the pick changing.
                    val toastUnavailable = unavailableFromBand ?: rung.band.takeIf {
                        !auto && qualityMode == QualityMode.SMOOTH &&
                            !ManualQualityFallbackPolicy.sameCategory(actualBand, rung.band)
                    }
                    emitQualityToast(auto, actualBand, stepDownFromBand, toastUnavailable, fromStepDown)
                } else if (!auto && qualityMode == QualityMode.EXACT) {
                    // Exact: no lower-band drop at pick time. Do NOT
                    // speak "could not start on any copy" yet — the
                    // rung handle path below still gets its same-band
                    // copy hops; exhausted give-up speaks it once.
                    startStreamHandle(rung.streamId, title, startOverrideMs = positionMs.takeIf { it > 0 }, isQualitySwitch = true)
                } else if (!auto) {
                    // Smooth cap, no mint at the cap: try each lower
                    // band now, small message on the one that plays;
                    // the selected cap/label stay (see lower loop).
                    var playedLower = false
                    for (lower in ManualQualityFallbackPolicy.lowerBandsDescending(rung.band, ladderPlan?.rungs.orEmpty().map { it.band })) {
                        val lowerPlan = bandPlan.forBand(lower) ?: continue
                        val lowerMinted = (raceRecipeWaves(
                            initialPlan = lowerPlan,
                            runner = runner,
                            fetchNextWave = { excludeIds ->
                                fetchSwitchWave(excludeIds, lower)
                            },
                        ).attempt as? RecipeRunner.MintAttempt.Minted)?.minted ?: continue
                        if (!smoothMintWithinCap(lowerMinted.band, rung.band)) continue
                        // Actual minted band owns label, pin, next step
                        // and toast — the planned lower is only a wish
                        // until the mint answers.
                        val actualBand = ManualQualityFallbackPolicy.actualBand(lowerMinted.band, lower)
                        // Smooth: cap stays the pick; only the
                        // toast/playing height name the actual.
                        manualVideoBand = rung.band
                        _ui.update { it.copy(qualityBand = rung.band, qualityAuto = false) }
                        applyMintedRecipe(lowerPlan, lowerMinted, index, positionMs, manual = true)
                        emitQualityToast(
                            auto = false,
                            actualBand = actualBand,
                            stepDownFromBand = stepDownFromBand,
                            unavailableFromBand = unavailableFromBand ?: rung.band,
                            fromStepDown = fromStepDown,
                        )
                        playedLower = true
                        break
                    }
                    if (!playedLower) {
                        // Step-down spoke zero times when every mint
                        // failed and the handle path loaded silently
                        // (Naruto 30s Loading, no toast). Gate keeps
                        // it exactly once per requested->actual step.
                        emitQualityToast(auto, rung.band, stepDownFromBand, unavailableFromBand, fromStepDown)
                        startStreamHandle(rung.streamId, title, startOverrideMs = positionMs.takeIf { it > 0 }, isQualitySwitch = true)
                    }
                } else {
                    emitQualityToast(auto, rung.band, stepDownFromBand, unavailableFromBand, fromStepDown)
                    startStreamHandle(rung.streamId, title, startOverrideMs = positionMs.takeIf { it > 0 }, isQualitySwitch = true)
                }
            }
            return
        }
        startStreamHandle(rung.streamId, title, startOverrideMs = positionMs.takeIf { it > 0 }, isQualitySwitch = true)
    }

    /**
     * Stage one quality switch: loader-prove the target rung at the
     * switch position while the old rendition keeps playing, then
     * commit. A newer tap replaces the staging; [cancelStagedSwitch]
     * (new bundle, retry, exit) abandons it without committing.
     */
    private fun stageQualitySwitch(
        plan: PlayerSessionStore.AutoLadderPlan,
        rung: LadderRung,
        auto: Boolean,
        title: String,
        active: PlaybackRendition,
        fromStepDown: Boolean = false,
        stepDownFromBand: String? = null,
        unavailableFromBand: String? = null,
    ) {
        cancelStagedSwitch()
        // Pending pick stays checked while staging proves the rung.
        if (!fromStepDown) {
            _ui.update {
                it.copy(pendingQualityBand = if (auto) "auto" else rung.band)
            }
        }
        val generation = ++stagedGeneration
        stagedKind = StagedKind.QUALITY
        stagedJob = viewModelScope.launch {
            try {
                // Recipe rung with no direct URL: the staged loader
                // would probe the legacy stream door, which backend
                // 409s for recipe copies — staging can only fail
                // slow. Commit at once; commit mints on-device.
                val carriedPlan = _ui.value.bundle?.recipePlan
                    ?: store.peekRecipePlan(active.playback.streamId.orEmpty())
                    ?: store.peekRecipePlan(rung.streamId)
                if (carriedPlan != null &&
                    carriedPlan.recipes.isNotEmpty() &&
                    store.peekDirectUrl(rung.streamId) == null
                ) {
                    clearStagedSwitch()
                    if (controller?.playbackState != Player.STATE_ENDED) {
                        commitQualitySwitch(plan, rung, auto, title, fromStepDown, stepDownFromBand, unavailableFromBand)
                    }
                    return@launch
                }
                val playUrl = withVipPass(
                    streamRedirectUrl(apiProvider.currentBaseUrl(), rung.streamId, rung.band),
                    syncAccountRepository.currentVipPass(),
                )
                if (generation != stagedGeneration) return@launch
                val headers = store.peekHeaders(rung.streamId).ifEmpty { rung.headers }
                // Retarget install-or-clear: unknown rung
                // shape stays unknown, never the active
                // copy's shape; expiry/DRM/tracks/container
                // of the old copy do not ride the preload.
                val target = active.retargetedToRung(
                    rung, playUrl, headers,
                )
                val outcome = preloadUntilReady(
                    rendition = target,
                    startMs = StagedSwitchPolicy.qualityPreloadStartMs(switchPositionMs()),
                    livePositionMs = { switchPositionMs() },
                    timeoutMs = StagedSwitchPolicy.timeoutMs(
                        isQuality = true,
                        onWifi = connectivityProbe.current() == NetworkClass.WIFI,
                    ),
                )
                if (generation != stagedGeneration) return@launch
                // Every outcome commits (see StagedSwitchPolicy): a dead
                // target is the failover machine's job, not staging's.
                if (StagedSwitchPolicy.shouldCommit(outcome)) {
                    Log.d("PlayerViewModel", "staged quality switch commit: $outcome")
                    clearStagedSwitch()
                    // The old file ended while staging: the next-episode
                    // flow owns this moment, not a quality reload of the
                    // finished file at its end position.
                    if (controller?.playbackState != Player.STATE_ENDED) {
                        commitQualitySwitch(plan, rung, auto, title, fromStepDown, stepDownFromBand, unavailableFromBand)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                // Staging must never swallow the tap: any loader failure
                // commits the switch the unstaged way.
                if (generation == stagedGeneration) {
                    Log.d("PlayerViewModel", "staged quality switch fell back: ${t.javaClass.simpleName}")
                    clearStagedSwitch()
                    commitQualitySwitch(plan, rung, auto, title, fromStepDown, stepDownFromBand, unavailableFromBand)
                }
            }
        }
    }

    /**
     * Abandon any staging without committing: the viewer moved on
     * (new bundle/title, retry, manual print, exit, a newer tap).
     * Bumping the generation makes a loader finishing late a no-op.
     */
    private fun cancelStagedSwitch() {
        stagedGeneration++
        stagedJob?.cancel()
        stagedJob = null
        stagedKind = null
        stagedSeekTargetMs = null
        // A pending quality pick lives only while its switch is
        // staging/committing; abandoning staging settles the sheet
        // back to the actual band instead of checking a dead pick
        // forever. stageQualitySwitch re-arms it after cancelling.
        if (_ui.value.pendingQualityBand != null) {
            _ui.update { it.copy(pendingQualityBand = null) }
        }
        releasePreloadPlayer()
    }

    /** Clear staging state at commit, without cancelling the committing job. */
    private fun clearStagedSwitch() {
        stagedJob = null
        stagedKind = null
        stagedSeekTargetMs = null
        if (_ui.value.pendingQualityBand != null) {
            _ui.update { it.copy(pendingQualityBand = null) }
        }
        releasePreloadPlayer()
    }

    private fun releasePreloadPlayer() {
        val player = preloadPlayer ?: return
        preloadPlayer = null
        runCatching { player.stop() }
        runCatching { player.release() }
    }

    /**
     * The loader half of staging: a muted, audio-only ExoPlayer that
     * prepares [rendition] at [startMs] through the same stack the
     * service player uses (same redirector address, per-rung headers,
     * download-cache read layer over the shared [PlaybackCache]), so
     * every byte it proves is a byte the commit then reads from cache.
     *
     * Safety, by construction:
     * - video + text tracks disabled: no second hardware video
     *   decoder beside the playing one, no subtitle renderer;
     * - volume 0 and NO audio focus: it can never duck, steal or be
     *   heard over the real sound (a second audio decoder is the one
     *   resource every phone has to spare, and a silent/video-only
     *   file reports UNSUPPORTED at once instead of waiting);
     * - playWhenReady stays false: it buffers, it never plays;
     * - bounded load control + the caller's timeout: it cannot run
     *   away downloading beside the old picture.
     *
     * For a progressive file the audio track's load pulls the whole
     * interleaved file window into cache. For HLS with separate
     * audio/video renditions only the audio segments are proven —
     * the manifest resolve and segment path are still warmed, and
     * the commit's video segments fetch live; that limit is honest
     * in [StagedSwitchPolicy]'s terms, not hidden.
     */
    private suspend fun preloadUntilReady(
        rendition: PlaybackRendition,
        startMs: Long,
        livePositionMs: () -> Long,
        timeoutMs: Long,
    ): StagedSwitchPolicy.Outcome {
        var loaderError = false
        var tracksKnown = false
        var hasAudioTrack = false
        val player = buildPreloadPlayer(
            playUrl = rendition.playback.playUrl,
            protocol = rendition.playback.protocol,
            headers = rendition.playback.httpHeaders,
        )
        preloadPlayer = player
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // No throwable: its cause chain can carry the stream URL into logcat.
                Log.e("RaddPlayer", "preload error local=" + isLocalPlaybackUri(_ui.value.activeRendition?.playback?.playUrl.orEmpty()) + " " + com.raddstream.app.player.PlaybackErrorClass.diagnosticLine(error))
                loaderError = true
            }

            override fun onTracksChanged(tracks: Tracks) {
                tracksKnown = true
                hasAudioTrack = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
            }
        }
        player.addListener(listener)
        try {
            val bundle = store.bundle.value
            val item = PlaybackMediaItemFactory.build(
                rendition,
                bundle?.target ?: PlayTarget(kind = "work", id = 0),
                _ui.value.pendingTitle ?: Brand.name,
            )
            player.setMediaItem(item, startMs.coerceAtLeast(0L))
            player.prepare()
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            while (true) {
                if (loaderError) return StagedSwitchPolicy.Outcome.ERROR
                if (tracksKnown && !hasAudioTrack) return StagedSwitchPolicy.Outcome.UNSUPPORTED
                if (StagedSwitchPolicy.isPreloadReady(
                        loaderBufferedMs = player.bufferedPosition,
                        livePositionMs = livePositionMs(),
                        loaderEnded = player.playbackState == Player.STATE_ENDED,
                    )
                ) {
                    return StagedSwitchPolicy.Outcome.READY
                }
                if (SystemClock.elapsedRealtime() >= deadline) {
                    return StagedSwitchPolicy.Outcome.TIMEOUT
                }
                delay(StagedSwitchPolicy.POLL_MS)
            }
        } finally {
            player.removeListener(listener)
            if (preloadPlayer === player) releasePreloadPlayer()
            else runCatching { player.release() }
        }
    }

    /** One loader build — the service player's data stack, minus everything audible/visible. */
    private fun buildPreloadPlayer(
        playUrl: String?,
        protocol: String?,
        headers: Map<String, String>,
    ): ExoPlayer {
        // Lane B (24 Dec 2026): same OkHttp transport as the service
        // player — a preload that proves a rung must present the same
        // request the player will (see MediaHttpDataSource).
        val httpFactory = MediaHttpDataSource.factory(Brand.userAgent)
        // The TARGET rung's headers, resolved for every request this
        // loader makes (manifest + segments) — never the active
        // rendition's, which is what the service factory reads and
        // would be the old rung's headers here.
        val headerAwareHttpFactory = HeaderAwareHttpDataSourceFactory(
            delegate = httpFactory,
            resolver = { uri ->
                MediaHeaderResolver.resolve(
                    uri = uri.toString(),
                    activePlayUrl = playUrl,
                    activeProtocol = protocol,
                    activeHeaders = headers,
                    registry = UrlHeaderRegistry.shared,
                )
            },
        )
        val dataFactory = DefaultDataSource.Factory(
            appContext,
            MediaDownloadCache.playbackFactory(
                appContext,
                PlaybackCache.cachingFactory(appContext, headerAwareHttpFactory),
            ),
        )
        val onWifi = connectivityProbe.current() == NetworkClass.WIFI
        // Same audio reach as the service player (FFmpeg extension
        // preferred when present), so an AC-3/DTS rung preloads
        // instead of erroring into the immediate-commit fallback.
        // No enhancement/delay processors: those are service-owned
        // singletons and must never be shared with a second sink.
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(
                DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF,
            )
        val player = ExoPlayer.Builder(appContext)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataFactory, buildSchemeAwarePlayerExtractorsFactory())
                    .setLoadErrorHandlingPolicy(RedirectorLoadErrorPolicy()),
            )
            .setLoadControl(com.raddstream.app.player.preloadLoadControl(appContext, onWifi))
            // No audio focus, ever: the loader must not duck or steal
            // the real playback's sound.
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus= */ false)
            .build()
        player.volume = 0f
        player.playWhenReady = false
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        return player
    }

    /** Audit 2026-12-13: rung handles already warmed this session. */
    private val warmedQualityHandles = mutableSetOf<String>()

    fun showQualitySheet() {
        // 3710: dead tap when ladder never staged (backup/next ep).
        if (_ui.value.qualityRungs.isEmpty()) {
            armQualityChoices()
            if (_ui.value.qualityRungs.isEmpty()) armLocalQualityChoices()
            if (_ui.value.qualityRungs.isEmpty()) {
                // 3791: tap must never be dead while playing — open the
                // sheet with the current copy as its one honest rung
                // (AUTO·band label + single-rung note), never silence.
                val band = _ui.value.qualityBand?.takeIf { it.isNotBlank() } ?: "Auto"
                val handle = _ui.value.activeRendition?.playback?.streamId ?: "current"
                // Current copy's own shape: forcing isHls=false
                // relabelled a playing DASH/HLS copy progressive.
                val activePlayback = _ui.value.activeRendition?.playback
                val existingRung = _ui.value.qualityRungs
                    .firstOrNull { rung -> rung.streamId == handle }
                _ui.update { it.copy(qualityRungs = listOf(LadderRung(
                    band = band, streamId = handle, label = "Current version",
                    isHls = activePlayback?.resolvedProtocol()
                        ?.let { it == "hls" } ?: existingRung?.isHls,
                    subtitleTruth = existingRung?.subtitleTruth,
                    protocol = activePlayback?.resolvedProtocol()
                        ?: existingRung?.resolvedProtocol,
                    mimeType = activePlayback?.resolvedMimeType()
                        ?: existingRung?.resolvedMimeType,
                ))) }
            }
        }
        _ui.update { it.copy(moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, qualitySheetVisible = true, onWifi = connectivityProbe.current() == NetworkClass.WIFI) }
        // Audit 2026-12-13: warm every rung handle while the viewer
        // reads the sheet, so a quality/copy switch lands on a banked
        // resolve instead of a cold reload. The current copy keeps
        // playing untouched until the tap; warming is metadata-only
        // (resolveStream banks server-side) and silent on failure.
        val activeHandle = _ui.value.activeRendition?.playback?.streamId
        for (rung in _ui.value.qualityRungs) {
            val handle = rung.streamId.trim()
            if (handle.isEmpty() || handle == "local" || handle == activeHandle) continue
            if (!warmedQualityHandles.add(handle)) continue
            viewModelScope.launch {
                runCatching { catalogRepository.resolveStream(handle) }
                    .onFailure { warmedQualityHandles.remove(handle) }
            }
        }
    }

    fun hideQualitySheet() {
        _ui.update { it.copy(qualitySheetVisible = false) }
    }

    /**
     * The Quality sheet's Data Saver switch: the switch's own value is
     * applied synchronously (private mirror + UI) and then persisted.
     * The old toggle ignored the switch value and flipped only when
     * the DataStore collect echoed back — the switch snapped back on
     * tap, and a rapid second tap read the stale mirror and saved the
     * same value again, losing the tap.
     */
    fun setDataSaver(enabled: Boolean) {
        if (dataSaver == enabled && _ui.value.dataSaver == enabled) return
        dataSaver = enabled
        _ui.update { it.copy(dataSaver = enabled) }
        viewModelScope.launch { settingsRepository.saveDataSaver(enabled) }
    }

    fun toggleDataSaver() = setDataSaver(!dataSaver)

    /**
     * Quality sheet Exact/Smooth toggle: applied synchronously
     * (mirror + store + UI + constraint), then persisted. Smooth
     * releases the pin to a cap at once (ABR may drop/climb);
     * Exact re-pins the selected category and re-arms the
     * same-band stall hop. Auto is untouched either way.
     */
    fun setQualityMode(mode: QualityMode) {
        if (qualityMode == mode && _ui.value.qualityMode == mode) return
        qualityMode = mode
        store.setQualityMode(mode)
        _ui.update { it.copy(qualityMode = mode) }
        lastQualityNoticeKey = null
        applyManualVideoConstraint()
        if (mode == QualityMode.EXACT && !_ui.value.qualityAuto) {
            armManualQualityStepDown(manualVideoBand, restart = true)
        } else {
            manualQualityStepDownJob?.cancel()
            manualQualityStepDownBand = null
        }
        viewModelScope.launch { settingsRepository.saveQualityMode(mode.persisted) }
    }

    /**
     * MX idea #3: one tap on the top-bar HW/SW chip. The store is the
     * in-process truth — the service rebuilds the player in the new mode
     * at once, keeping the position — and the choice is persisted for the
     * next play. The mirror is written synchronously so a double-tap
     * reads the live value, not the collection's echo.
     */
    fun toggleDecoderMode() = setDecoderMode(decoderMode.other())

    /** MX decoder dialog pick: HW / HW+ / SW radio. */
    fun setDecoderMode(mode: DecoderMode) {
        cancelStagedSwitch()
        armQualityChoices()
        decoderMode = mode
        _ui.update { it.copy(decoderMode = mode) }
        store.setDecoderMode(mode)
        // SW is never persisted (per-title rescue); HW/HW+ are.
        viewModelScope.launch {
            settingsRepository.saveDecoderMode(DecoderMode.persistedName(mode))
        }
        // The SW 720p cap (or its removal) rides the one ABR
        // constraint now, not only the next tracks report.
        applyManualVideoConstraint()
        hideDecoderSheet()
    }

    fun showDecoderSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, queueSheetVisible = false, decoderSheetVisible = true) }
    }

    fun hideDecoderSheet() {
        _ui.update { it.copy(decoderSheetVisible = false) }
    }

    fun showQueueSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = true) }
    }

    fun hideQueueSheet() {
        _ui.update { it.copy(queueSheetVisible = false) }
    }

    /** Playlist: load every episode of the current season from guide. */
    fun loadSeasonPlaylist() {
        val season = _ui.value.currentSeason.takeIf { it > 0 }
            ?: store.bundle.value?.target?.season?.takeIf { it > 0 }
            ?: store.currentSyncScope()?.season?.takeIf { it > 0 }
        val postId = store.bundle.value?.target?.id?.takeIf { it > 0 }
            ?: store.currentSyncScope()?.postId?.takeIf { it > 0 }
            ?: episodeCachePostId.takeIf { it > 0 }
        if (season == null || postId == null) {
            // No series identity (movie/live/unknown): a previous
            // title's episode list must never show in this queue.
            seasonPlaylistKey = null
            if (_ui.value.seasonEpisodes.isNotEmpty()) {
                _ui.update { it.copy(seasonEpisodes = emptyList()) }
            }
            return
        }
        val key = postId to season
        if (seasonPlaylistKey != key) {
            // Title/season changed: clear the old list at once —
            // it stayed published (and tappable, requesting this
            // title's episodes by the old title's numbers) until
            // the new load landed, and forever if it failed.
            seasonPlaylistKey = key
            if (_ui.value.seasonEpisodes.isNotEmpty()) {
                _ui.update { it.copy(seasonEpisodes = emptyList()) }
            }
        }
        viewModelScope.launch {
            val detail = runCatching { catalogRepository.getPostDetail(postId) }.getOrNull() ?: return@launch
            val episodes = seasonEpisodesFrom(detail, season)
            // Stale guard: a slow load for a left title/season never
            // paints its list over the playing one. Season alone
            // was not enough — a same-season title switch passed it.
            if (seasonPlaylistKey == key && _ui.value.currentSeason == season) {
                _ui.update { it.copy(seasonEpisodes = episodes) }
            }
        }
    }

    fun requestEpisode(episode: Int) {
        val season = _ui.value.currentSeason
        if (season <= 0 || episode <= 0 || episode == _ui.value.currentEpisode) return
        val token = ++episodeResolveToken
        val postId = store.bundle.value?.target?.id?.takeIf { it > 0 }
            ?: store.currentSyncScope()?.postId?.takeIf { it > 0 }
        viewModelScope.launch {
            if (!openNextEpisode(season, episode, postId, startOverrideMs = 0L, exactOnly = true, resolveToken = token)) {
                _events.emit(PlayerEvent.Message("Episode $episode unavailable"))
            }
        }
    }

    private fun beginBundle(
        bundle: PlaybackBundle,
        title: String,
        resumeKey: String,
        overrideMs: Long? = null,
        // PL-10 (player polish): a mid-play quality switch is a new address
        // for the same scene, not a new start — the load must not re-arm
        // the start phase or the deadline clock (see [loadNow]).
        isQualitySwitch: Boolean = false,
    ) {
        // Lane P3: installing a bundle is the newest intent; any
        // startStreamHandle seed still awaiting for an older tap
        // is stale from here and must not begin over this bundle.
        nextLoadToken()
        clearSeekTimingForLoad(overrideMs)
        // A new bundle is a newer intent than any staging in flight
        // (the staged commit clears its own staging before it gets
        // here, so this only ever abandons a superseded stage).
        cancelStagedSwitch()
        sawReadyThisLoad = false
        // 7 Dec 2026 (build 2817): a new address is a new item — its
        // seekability is unknown until it reports, so the latch resets here.
        seekableLatch = false
        // Batch7: resume/quality loads (override>0) proxy in service —
        // but only when the address really is our stream route. A
        // direct recipe print resumed at >0 was marked proxied, which
        // blocked both the proactive far-seek reload and ticker
        // recovery, so a midpoint tap issued a direct Range seek the
        // host hung on (device flaw 29 Dec 2026).
        seekProxyActive = (overrideMs ?: 0L) > 0L && bundle.renditions.any {
            it.playback.streamId != "local" &&
                !it.playback.isHls() && !it.playback.isDash() &&
                it.playback.playUrl?.contains("/api/v1/stream") == true
        }
        directSeekReloadUsed = false
        // B5: starting any playback is the first play — the first-run Pick 3
        // card waits for it, so a first play from Live TV or a detail page
        // unlocks it too. Fire-and-forget; the write is idempotent.
        viewModelScope.launch {
            runCatching { settingsRepository.setFirstBrowseDone(true) }
        }
        // A new file starts with no segment: the old A-B points are positions in a
        // different file. A quality switch keeps the same work, season, episode and
        // title, so the segment survives it — the range is in the file, not the
        // address. The scope key is the target plus the title, because a deep link
        // carries the empty target and only its title tells it apart.
        val scopeKey = "${bundle.target.kind}:${bundle.target.id}:${bundle.target.workKey}:${bundle.target.season}:${bundle.target.episode}:$title"
        // 3902: a quality switch is the same episode even when the new
        // address's target identity degraded (0/0) — it must not reset
        // Next/position identity as if a new file had started.
        // Lane P2: banked pre-frame seek identity+generation.
        // Effective bundle identity falls back to the pending
        // load identity only where the bundle target degraded
        // (no work key / 0 episode); a known different work or
        // episode kills the seek, UI pendingSeekMs included.
        val effectiveWorkKey = bundle.target.workKey?.takeIf { it.isNotBlank() }
            ?: pendingLoadWorkKey
        val effectiveSeason = bundle.target.season.takeIf { it > 0 } ?: pendingLoadSeason
        val effectiveEpisode = bundle.target.episode.takeIf { it > 0 } ?: pendingLoadEpisode
        val bankedSeek = preFrameSeekMs
        val bankedIdentity = preFrameSeekIdentity()
        val bankedSeekForBundle = bankedSeek?.takeIf {
            bankedIdentity != null && preFrameSeekMatchesBundle(
                bankedIdentity, effectiveWorkKey, title,
                effectiveSeason, effectiveEpisode,
            )
        }
        if (bankedSeek != null && bankedSeekForBundle == null) {
            clearPreFrameSeek()
        } else if (bankedSeekForBundle != null) {
            // Re-bind to this bundle's generation: READY applies
            // it on this load, a newer tap supersedes it.
            preFrameSeekLoadToken = latestLoadToken
        }
        pendingLoadWorkKey = effectiveWorkKey
        pendingLoadSeason = effectiveSeason
        pendingLoadEpisode = effectiveEpisode
        pendingLoadTitle = title.takeIf { it.isNotBlank() }
        if (!isQualitySwitch) {
            // E1 130s -> E4: knob/line/clock reset to E4 own start
            // even when bundle identity degraded to same scopeKey.
            _ui.update { seekResetForNewEpisode(it, bankedSeekForBundle ?: 0L) }
            resumeGuardMs = bankedSeekForBundle ?: 0L
            lastPlayingPositionMs = bankedSeekForBundle ?: 0L
            if (bankedSeekForBundle != null) {
                _ui.update { it.copy(pendingSeekMs = bankedSeekForBundle) }
            }
        }
        if (abRepeatScopeKey != scopeKey && !isQualitySwitch) {
            armTickerGateForNewItem()
            // Saved global aspect preference is honoured across
            // titles/episodes; only pan resets per scope.
            // Audio-only/stereo-only are this-episode picks: carried
            // into the next episode they disable its video before it
            // starts (voice without video). Reset here, before
            // installBundle, and re-publish the track intent so the
            // service installs video-enabled on the new item.
            _subtitleClockMs.value = bankedSeekForBundle ?: 0L
            _ui.update {
                trackModesResetForNewEpisode(it).copy(
                    abRepeat = AbRepeat(),
                    videoPan = Offset.Zero, hasNextEpisode = null,
                    // Shared-position flaw: a new title/episode must
                    // never paint the previous scope's clock/duration.
                    positionMs = bankedSeekForBundle ?: 0L,
                    ownStartPositionMs = bankedSeekForBundle ?: 0L,
                    durationMs = 0L, catalogDurationMs = 0L,
                    bufferedMs = bankedSeekForBundle ?: 0L,
                    isPlaying = false, playWhenReady = false,
                    isBuffering = false, isEnded = false,
                    // Pending picks belong to the old title: a check
                    // left pending there must never paint this one.
                    pendingAudioId = null, pendingSubtitleId = null,
                    pendingSubtitleOff = false, pendingQualityBand = null,
                    pendingSpeed = null,
                )
            }
            publishTrackIntent()
            lastAbLoopAtMs = null
            abRepeatScopeKey = scopeKey
            // PL-16: a new file starts at 0 — the old file's last played
            // position must not ride into a switch or a retry on it.
            // A seek banked on THIS bundle is its own start, kept.
            lastPlayingPositionMs = bankedSeekForBundle ?: 0L
            resumeGuardMs = bankedSeekForBundle ?: 0L
            guardPendingSinceMs = 0L
            pendingSeekTargetMs = bankedSeekForBundle ?: 0L
            pendingSeekSinceMs = if (bankedSeekForBundle != null) {
                System.currentTimeMillis()
            } else {
                0L
            }
            seekHopCount = 0
        }
        // Host stamp (28 Dec 2026): this load is a play attempt on
        // the bundle rendition's host, so the host-test report can
        // count it tested even before a winner row lands.
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "player load",
            "renditions=${bundle.renditions.size}",
            title = title,
            host = bundle.recipePlan?.hostName()
                ?: bundle.renditions.firstNotNullOfOrNull {
                    com.raddstream.app.player.recipe.RecipePlan
                        .cleanHostName(it.playback.host)
                },
        )
        store.installBundle(bundle)
        // The installed bundle is now this load's own: matches
        // against it are proof the awaited item arrived.
        tickerGateBundleFresh = true
        activeResumeKey = resumeKey
        val stagedScope = store.peekWorkRef(resumeKey)
        activeResumeIdentity = resumeIdentity(stagedScope, bundle.target.season, bundle.target.episode)
        activeResumeMapKey = resumeMapKey(resumeKey, stagedScope, bundle.target.season, bundle.target.episode)
        begunResumeKey = begunIdentity(resumeKey, bundle.target.season, bundle.target.episode)
        // The live flag for this bundle: the Live TV tap staged the handle,
        // every other launch path staged nothing. Read here, once per
        // bundle, not in the ticker — the store is in-memory and keyed by
        // handle, and the ticker must not re-decide it 5 times a second.
        // 3677: staged handle may be any rendition/backup, not only first.
        stagedLiveChannel = bundle.renditions.any { rendition ->
            (listOfNotNull(rendition.playback.streamId) + rendition.playback.backupStreamIds)
                .any { store.isLiveChannel(it) }
        }
        if (stagedLiveChannel) {
            _ui.update { it.copy(videoPan = Offset.Zero, isLive = true) }
        }
        // Gap A3: the bundle's own SRT/VTT subtitle loads into the overlay
        // here (and again when the tracks report, below) — the preference
        // may not be in state yet at install time, and the fire-once gate
        // makes the second call a no-op when the first already ran.
        applyBundleCustomSubtitle()
        // D-35 / PL-11: publish the title's display metadata and the series scope for
        // this bundle — the loading state shows the staged poster, the More sheet
        // shows its series rows only for a series scope. A deep link or a local file
        // has nothing staged, so the poster clears and the rows hide, honestly.
        val meta = store.peekTitleMeta(resumeKey)
        val packed = bundle.renditions.any { it.coverage.isPacked() }
        _ui.update {
            it.copy(
                posterUrl = meta?.posterUrl,
                titleYear = meta?.year,
                castNames = meta?.castNames.orEmpty(),
                catalogDurationMs = if (stagedLiveChannel) 0L else
                    activeResumeMapKey?.let { key -> learnedDurationByScope[key] }?.takeIf { d -> d > 0L }
                        ?: meta?.durationMs?.takeIf { d -> d > 0L && !packed }
                        ?: PlayerAuditPolicy.catalogDurationMs(meta?.runtimeMinutes, packed),
                isSeriesScope = EpisodeProgression.seriesLikeWorkType(bundle.target.workType) ||
                    bundle.target.episode > 0,
            )
        }
        val resume = if (stagedLiveChannel) 0L else activeResumeMapKey?.let { resumeByTarget[it] } ?: 0L
        // Pack initial start: a season-pack file holding this
        // episode at a known in-file offset must open there
        // (plus the episode-relative resume), not at pack zero
        // or at the bare resume inside an earlier episode.
        // resolveStart had no production caller; beginBundle is
        // the initial door, so it resolves here once. A quality
        // switch keeps its absolute scene position, live keeps
        // zero, and an unknown offset invents nothing.
        val packResolution = if (stagedLiveChannel || isQualitySwitch) {
            null
        } else {
            bundle.renditions.firstOrNull()?.let { rendition ->
                EpisodeOffsets.resolveStart(
                    rendition = rendition,
                    target = bundle.target,
                    learned = store.learnedOffsets,
                    episodeRelativeResumeMs =
                        if (overrideMs == null) resume.takeIf { it > 0L }
                        else null,
                )
            }
        }
        // Unknown pack offset: load at resume/0 (never block the
        // load) and ask where the episode starts. A known start
        // clears any stale calibration from the previous file.
        if (!isQualitySwitch && !stagedLiveChannel) {
            val rendition = bundle.renditions.firstOrNull()
            if (packResolution is
                com.raddstream.app.player.StartResolution.NeedsCalibration
            ) {
                val ep = effectiveEpisode.takeIf { it > 0 }
                    ?: rendition?.coverage?.ordinal ?: 0
                _ui.update {
                    it.copy(calibration = CalibrationState(
                        targetEpisode = ep,
                        warning = rendition?.coverage?.packWarning
                            ?: "Packed file — where does Episode $ep start?",
                    ))
                }
            } else if (rendition?.coverage?.isPacked() == true) {
                _ui.update { it.copy(calibration = null) }
            }
        }
        val packStartMs = packResolution?.let { resolution ->
            EpisodeOffsets.initialStartMs(
                resolution = resolution,
                resumeMs = if (overrideMs == null) resume else null,
                overrideMs = overrideMs,
            )
        }
        val effectiveResume = packStartMs ?: resume
        when {
            // A quality switch lands on a new address mid-scene: the position is the one
            // thing it must not lose, so it is an override, never a "resume from?" prompt.
            overrideMs != null -> loadNow(
                title, resumeKey, resumePosition = 0,
                override = if (stagedLiveChannel) 0L else packStartMs ?: overrideMs,
                isQualitySwitch = isQualitySwitch,
            )

            effectiveResume > RESUME_PROMPT_THRESHOLD_MS -> {
                // Auto-resume (14 Dec 2026): the prompt blocked
                // buffering behind a tap — black screen, no bytes
                // moving, until Resume was pressed. A saved position
                // is the viewer's own place; load straight at it.
                // Start-over stays one seek/scrub away, and the
                // guard arms at the resume point exactly as the
                // prompt path armed it.
                resumeGuardMs = effectiveResume
                loadNow(title, resumeKey, resumePosition = effectiveResume, override = null)
            }

            // Below the ask threshold the position is still real — a 4 s stop
            // resumes silently at 4 s instead of being thrown away. The
            // threshold only decides whether to ASK, never whether to keep.
            else -> loadNow(title, resumeKey, resumePosition = effectiveResume, override = null)
        }
    }

    private fun loadNow(
        title: String,
        resumeKey: String,
        resumePosition: Long,
        override: Long?,
        // PL-10 (player polish): a mid-play quality switch is a new address
        // for the same scene, not a new start — see the clock-arming guard
        // below.
        isQualitySwitch: Boolean = false,
    ) {
        clearSeekTimingForLoad(override)
        // P-1 (emulator audit): speed is per-title, not per-session. The
        // controller outlives the title, so a 2x choice on one title rode
        // into the next with no indication. A new title resets to 1.0; a
        // retry or a quality switch (same title) keeps the viewer's choice.
        // onPlaybackParametersChanged mirrors the reset into ui.speed.
        // Speed is persistent (MX): re-apply viewer speed on every load.
        controller?.let { c ->
            val savedSpeed = store.playbackSpeed.value
            if (c.playbackParameters.speed != savedSpeed) c.playbackParameters = PlaybackParameters(savedSpeed)
        }
        // 3487 + 28 Dec 2026 start jump: arm the guard from the
        // exact start this load names. Override 0 (Start over /
        // Play-from-0) clears it; a named resume/override
        // replaces it; an identity change (title/episode/copy)
        // resets it to this identity's own resume or 0, never
        // the previous title's guard; an unnamed load keeps it
        // only for a same-identity retry/quality switch.
        val loadTarget = store.bundle.value?.target
        val identityKey = loadIdentityKey(
            resumeKey = resumeKey,
            kind = loadTarget?.kind,
            id = loadTarget?.id ?: 0,
            workKey = loadTarget?.workKey,
            season = loadTarget?.season ?: 0,
            episode = loadTarget?.episode ?: 0,
        )
        val identityChanged = loadIdentityChanged(
            lastLoadIdentityKey, identityKey, isQualitySwitch,
        )
        val sameIdentity = isQualitySwitch ||
            (lastLoadIdentityKey != null && lastLoadIdentityKey == identityKey)
        lastLoadIdentityKey = identityKey
        // Watchdog budget is per title/episode scope: a copy hop
        // or quality switch inside the scope keeps the count, a
        // new title/episode re-arms it.
        val scopeIdentityKey = listOf(
            loadTarget?.kind.orEmpty(), (loadTarget?.id ?: 0).toString(),
            loadTarget?.workKey.orEmpty(),
            (loadTarget?.season ?: 0).toString(),
            (loadTarget?.episode ?: 0).toString(), title,
        ).joinToString("|")
        val subtitleScopeChanged = lastScopeIdentityKey != null &&
            scopeIdentityKey != lastScopeIdentityKey
        if (scopeIdentityKey != lastScopeIdentityKey) {
            lastScopeIdentityKey = scopeIdentityKey
            noFrameWatchdogFires = 0
        }
        noFrameAdvancingSinceMs = 0L
        noFrameWatchdogArmed = true
        resumeGuardMs = resumeGuardForLoad(
            override, resumePosition, resumeGuardMs, isQualitySwitch,
            identityChanged = identityChanged,
            sameIdentity = sameIdentity,
        )
        if (identityChanged) {
            // The old scene's bank/pending seek must not re-arm
            // the guard the identity reset just cleared (ticker
            // collapse rule) or hop this title to an old target.
            // A seek banked on THIS bundle (validated in
            // beginBundle, generation re-bound) survives.
            val bankedIdentity = preFrameSeekIdentity()
            val bankedForThisLoad = bankedIdentity != null &&
                preFrameSeekMatchesBundle(
                    bankedIdentity,
                    loadTarget?.workKey?.takeIf { it.isNotBlank() } ?: pendingLoadWorkKey,
                    title,
                    loadTarget?.season?.takeIf { it > 0 } ?: pendingLoadSeason,
                    loadTarget?.episode?.takeIf { it > 0 } ?: pendingLoadEpisode,
                )
            if (!bankedForThisLoad) clearPreFrameSeek()
            if (resumeGuardMs <= 0L) lastPlayingPositionMs = 0L
            guardPendingSinceMs = 0L
            if (!bankedForThisLoad) {
                pendingSeekTargetMs = 0L
                pendingSeekSinceMs = 0L
            }
        }
        // Start over is a decision: a banked seek never revives it.
        if (override == 0L) clearPreFrameSeek()
        if (resumeGuardMs > 0L) lastPlayingPositionMs = resumeGuardMs
        // Batch8: Start over (override 0) clears the bank too, or the
        // ticker collapse guard would seek back to the old resume.
        if (override == 0L) lastPlayingPositionMs = 0L
        store.requestLoad(
            title = title,
            resumePositionMs = resumePosition,
            startOverrideMs = override,
            // Batch6: quality switch while paused stays paused.
            // An explicit episode/title switch always plays: it
            // must never inherit the previous episode's pause.
            playWhenReady = loadPlayWhenReady(isQualitySwitch, explicitPlayIntent),
        )
        _ui.update {
            it.copy(playWhenReady = loadPlayWhenReady(isQualitySwitch, explicitPlayIntent))
        }
        // PL-10 (player polish): a mid-play quality switch is a new address
        // for the same scene, not a new start — the start phase and the
        // deadline clock stay where they were (the ticker already keeps
        // lastFirstFrameMs across the switch, so the phase stays NONE and
        // the give-up deadline does not re-arm). A fresh load re-arms
        // everything, as before.
        if (!isQualitySwitch) {
            // Salaar (2026-11-13): the start clock arms in the ticker when
            // Media3 holds a URL, not here — the tap is not the load. Record
            // the request time only, so a load that never reaches Media3 still
            // gives up at thirty seconds (see the ticker's fallback).
            loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
            startAttemptAtMs = null
            startClockPending = true
        }
        // 28 Dec 2026: EVERY load, quality switch included, starts
        // with no frame of its own — the previous load's frame is
        // not proof this copy rendered. Clock/icon stay frozen/
        // loading at own start until this load's frame (or the
        // audio-only READY exception in the ticker). The
        // start deadline above still does not re-arm on a quality
        // switch, and lastFirstFrameMs still rides across it for
        // the start phase / print sheet.
        renderedFirstFrameThisAttempt = false
        // Every load (quality switch, resume, play-from included)
        // earns its own READY: beginBundle is not the only door
        // here, and a prior load's READY must not bless this
        // load's black instant ENDED as a finished episode.
        sawReadyThisLoad = false
        _ui.update { it.copy(firstFrameRendered = false) }
        renderedFirstFrameAtMs = null
        playedReportHandle = null // a new attempt may play a handle that already failed
        // Session 155: a new attempt starts with no start error — a stale
        // one from the last attempt must not ride into its give-up report.
        store.clearStartError()
        // PL-3: ask the probe at the moment of the load — offline at start shows the
        // offline card with Retry at once, not the 30-second deadline card. A retry
        // re-asks, so the card clears the moment the network is back.
        // 3729 + leak truth: a fresh title/episode must not render
        // the last title's subtitle — bundle OR viewer-picked file —
        // and an overlay fetch still in flight for the old title
        // must never land on this one. Same-scope retry/quality
        // switch keeps the viewer's file; a fresh same-scope load
        // still retires the bundle overlay for re-pick.
        if (subtitleScopeChanged) invalidateSubtitleLoads()
        if (subtitleScopeChanged || (!isQualitySwitch && customSubtitleFromBundle)) {
            customSubtitleFile = null
            customSubtitleFromBundle = false
            manualBundleSubtitleFor = null
            _ui.update { it.copy(customSubtitleLoaded = null, selectedSubtitleId = null) }
            publishTrackIntent()
        }
        // 3926: a downloaded/kept copy needs no network — the offline
        // card must never cover it in airplane mode.
        // (active index is -1 until the service loads; read the bundle)
        val localCopy = isLocalPlaybackUri(resumeKey) ||
            store.bundle.value?.renditions.orEmpty().any {
                it.playback.streamId == "local" || isLocalPlaybackUri(it.playback.playUrl.orEmpty())
            }
        val offlineNow = !localCopy &&
            connectivityProbe.current() == NetworkClass.NONE
        _ui.update {
            it.copy(
                resumeOfferMs = null,
                // 3677: quality switch keeps known duration until the
                // new rendition reports its own (was unknown/--:--).
                durationMs = if (isQualitySwitch) it.durationMs else 0L,
                positionMs = resumeGuardMs,
                ownStartPositionMs = resumeGuardMs,
                pendingResumeKey = null,
                giveUp = null,
                pendingTitle = title,
                startElapsedMs = if (isQualitySwitch) it.startElapsedMs else 0,
                // P-3: same reset as the stage clock — the notice's elapsed
                // line counts from the new request, not the last attempt.
                startRequestElapsedMs = if (isQualitySwitch) it.startRequestElapsedMs else 0,
                deadlineGiveUp = false,
                lastFirstFrameMs = if (isQualitySwitch) it.lastFirstFrameMs else null,
                isOffline = offlineNow,
                isDownloadedLocal = localCopy,
                // PL-3 (player polish): a fresh load is a new title or a new
                // attempt — a pill dismissed for the old scene must not stay
                // dismissed. A quality switch keeps the scene, so it keeps
                // the dismissals.
                dismissedSkipSegment = if (isQualitySwitch) it.dismissedSkipSegment else null,
                nextEpisodePillDismissed = if (isQualitySwitch) it.nextEpisodePillDismissed else false,
                // 3729: every load (quality switch included) is a new
                // file to Media3 — inventory unknown, old rows gone,
                // intent ids cleared (language intent lives in
                // manual*/preferred and re-applies on the report).
                // A loaded overlay subtitle (bundle on a quality
                // switch, viewer's own file) keeps its checkmark.
                tracksKnown = false,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                bundleSubtitleTracks = emptyList(),
                selectedAudioId = null,
                selectedSubtitleId = it.selectedSubtitleId
                    ?.takeIf { _ -> it.customSubtitleLoaded != null },
                nativeCuesPresent = false,
                nativeCueTexts = emptyList(),
                nativeCuesUsePill = false,
                // Native-external rows belong to the title they
                // were added on; never list them on the next one.
                nativeExternals = if (subtitleScopeChanged) {
                    emptyList()
                } else {
                    it.nativeExternals
                },
            )
        }
        activeResumeKey = resumeKey
        val mapKey = currentResumeMapKey(resumeKey)
        activeResumeMapKey = mapKey
        activeResumeIdentity = resumeIdentity(
            scopeForKey(resumeKey),
            store.bundle.value?.target?.season ?: 0,
            store.bundle.value?.target?.episode ?: 0,
        )
        // Quality-switch position exactness (14 Dec 2026): an
        // override is the exact place this load starts — a seek
        // back then a switch must not keep the older, further
        // remembered point for the next retry to jump to.
        resumeByTarget[mapKey] = when {
            override != null -> override.coerceAtLeast(0L)
            else -> maxOf(resumePosition, resumeGuardMs, resumeByTarget[mapKey] ?: 0L)
        }
    }

    /** Answer to the "Resume from 12:34?" dialog (MX "resume playback" prompt). */
    fun resolveResume(resume: Boolean) {
        // APK4740 duplicate Resume: claim the offer atomically FIRST.
        // Card tap + button tap (or a double tap) in one frame used
        // to both read the offer and both load; the second claim now
        // finds nothing and returns. One dialog, one load, same
        // copy/time the offer named.
        var claimed: Triple<Long, String, String?>? = null
        _ui.update { state ->
            val ms = state.resumeOfferMs
            val key = state.pendingResumeKey
            if (ms == null || key == null) {
                state
            } else {
                claimed = Triple(ms, key, state.pendingTitle)
                state.copy(resumeOfferMs = null, pendingResumeKey = null)
            }
        }
        val (ms, key, claimedTitle) = claimed ?: return
        val title = claimedTitle ?: Brand.name
        if (resume) {
            loadNow(title, key, resumePosition = ms, override = null)
        } else {
            resumeByTarget.remove(currentResumeMapKey(key))
            activeResumeMapKey?.let { resumeByTarget.remove(it) }
            // "Start over" must also clear the durable store: the seed reads
            // the store, not the map, so leaving the entry means the next
            // Play offers the old position again — the stale 4:30 in 2829
            // Test 4 survived exactly this way once the pause write was lost.
            if (isLocalResumeUri(key)) {
                viewModelScope.launch(NonCancellable) {
                    localResumeRepository.removePosition(key, activeResumeIdentity)
                }
            } else {
                // Defect C (8 Dec 2026): the Room side of "Start over".
                // A server title's resume is seeded from the durable
                // stores — the Room synced_progress row, the Room
                // watch_history row, and the server progress — not from
                // the in-memory map, so clearing the map alone left the
                // next Detail open offering "Resume" at the old position.
                // Clear all three, mirroring
                // DetailViewModel.removeProgress(): the server first,
                // then the local rows, each best-effort, and the player
                // starts over either way. A title with no staged scope
                // (no workRef) has nothing durable to clear.
                val scope = store.currentSyncScope() ?: store.peekWorkRef(key)
                val workRef = scope?.workRef?.takeIf { it.isNotBlank() }
                if (workRef != null && scope != null) {
                    viewModelScope.launch(NonCancellable) {
                        if (!scope.localOnly) runCatching { syncAccountRepository.removeProgress(workRef = workRef, season = scope.season, episode = scope.episode) }
                        runCatching { watchHistoryDao.remove(workRef, scope.season, scope.episode) }
                        runCatching { syncedProgressDao.remove(workRef, scope.season, scope.episode) }
                    }
                }
            }
            // Override 0, not null: the explicit Start-over signal
            // that clears the resume guard in both layers (3487).
            loadNow(title, key, resumePosition = 0, override = 0L)
        }
    }

    /** "Play again from" — MX dialog to start at an arbitrary position. */
    fun playFrom(positionMs: Long) {
        if (!PlayerAuditPolicy.canSeek(_ui.value.isLive, stagedLiveChannel, _ui.value.locked)) return
        cancelStagedSwitch()
        val title = _ui.value.pendingTitle?.takeIf { it.isNotBlank() } ?: _ui.value.activeRendition?.viewerLabel() ?: Brand.name
        val key = activeResumeKey ?: store.bundle.value?.target?.workKey ?: title
        // A reload, not a seek: name it so its first frame reads as
        // a reload, and end any pending seek timing silently.
        seekTimingArm = null
        runCatching {
            Log.i("RaddTiming", startAtRequestLine(positionMs.coerceAtLeast(0)))
        }
        loadNow(title, key, resumePosition = 0, override = positionMs.coerceAtLeast(0))
    }

    /**
     * Seek bank durable (14 Dec 2026): an explicit seek/scrub is a
     * decision the moment it is made — write it to the durable
     * stores now (forced), not at the next 15 s ticker write or
     * whenever the seek happens to land. A kill, crash or exit
     * during a long rebuffer used to resume from the pre-seek
     * point. The guard moves to the target first, so the banked
     * value is the target itself in both directions (a seek back
     * banks the earlier point, never the guard it left).
     */
    private fun bankSeekDurable(targetMs: Long) {
        if (stagedLiveChannel || _ui.value.isLive) return
        val c = controller ?: return
        val target = targetMs.coerceAtLeast(0L)
        lastPlayingPositionMs = target
        resumeGuardMs = target
        val duration = c.duration.takeIf { it > 0 } ?: _ui.value.durationMs
        val finished = ResumeGuard.isFinishedForResume(target, duration)
        activeResumeMapKey?.let { mapKey ->
            if (target > 0L && !finished) resumeByTarget[mapKey] = target else resumeByTarget.remove(mapKey)
        }
        if (target <= 0L || finished) return
        reportResume(c, target, forced = true)
        // Local store only with a known duration past the target:
        // its save rule treats unknown duration as finished and
        // would clear the point instead of banking it.
        if (duration > target) rememberLocalPosition(c, target, forced = true)
    }

    private fun rememberResume(forced: Boolean = true) {
        if (stagedLiveChannel || _ui.value.isLive) return // Live: no bank
        val c = controller ?: return
        // Identity gate: never bank the previous title's clock
        // under this bundle's scope (pause/exit/ended while the
        // new copy is still minting or already failed).
        if (!controllerItemIsCurrent(c)) return
        val bundle = store.bundle.value ?: return
        // Write under the key every reader consults — the opened handle, not the work key.
        val key = activeResumeKey ?: bundle.target.workKey ?: c.currentMediaItem?.mediaId ?: return
        // 3487: exiting before the resume seek landed banked 0:05
        // over the stored 1:00. Bank the guard while it is pending.
        // 3669: exiting during a buffering reload reads position 0
        // with the guard already spent — banking that removed the
        // resume. The ticker's last-played bank is the honest point
        // then (an explicit seek-to-0 / start-over zeroes it first).
        val pos = ResumeGuard.bankedPositionMs(resumeGuardMs, c.currentPosition)
            ?: lastPlayingPositionMs.takeIf { it > 0L }
            ?: c.currentPosition
        // Resume is exact: any position past 0 is kept (the old 5 s floor threw
        // away a real stop 4 s in). A finished file still clears it. An
        // UNKNOWN duration (C.TIME_UNSET is negative) is not "finished":
        // pos < duration was false for every pos then, so exit wiped the
        // resume point it was meant to bank.
        val knownDuration = c.duration.takeIf { it > 0 } ?: _ui.value.durationMs
        val finished = ResumeGuard.isFinishedForResume(pos, knownDuration)
        val mapKey = activeResumeMapKey ?: currentResumeMapKey(key)
        if (pos > 0 && !finished) {
            resumeByTarget[mapKey] = pos
        } else {
            resumeByTarget.remove(mapKey)
            if (finished) {
                resumeGuardMs = 0L
                lastPlayingPositionMs = 0L
                pendingSeekTargetMs = 0L
                pendingSeekSinceMs = 0L
            }
        }
        // A local file's position must survive the process: the in-memory map dies
        // with it, so a device address is also written to the local resume store
        // under the same guards (a finished file clears it).
        if (isLocalResumeUri(key)) {
            // 2829 Test 4 (paused at 2:00, offered 4:30): this write is the
            // only durable record of where the viewer stopped, and it was a
            // fire-and-forget launch — a Back press right after pausing clears
            // the ViewModel and cancels it, and the store keeps the previous
            // (later) value. Two guards: the duration is read here, before the
            // launch, so a controller reset cannot turn the save into a silent
            // no-op; and the launch is NonCancellable, so the edit runs to
            // completion even if the ViewModel is cleared under it.
            val duration = c.duration.takeIf { it > 0 } ?: knownDuration
            viewModelScope.launch(NonCancellable) {
                localResumeRepository.savePosition(key, pos, duration, activeResumeIdentity)
            }
        }
        reportResume(c, pos, forced)
    }

    /**
     * Tell the optional sync account where viewing is, at the same moment this class already
     * remembers it for itself. Three rules decide everything here, and all three live in
     * [SyncAccountRepository] rather than in this player:
     *  - the work is named by the handle the detail screen staged, never by a title, a row id
     *    or a work key. Nothing staged means nothing reported: a deep-linked playback has no
     *    provenable identity on the account surface, and guessing is not an option;
     *  - [forced] is a stop, a pause or a teardown — positions worth a request. Anything else
     *    goes through the fifteen-second gate, which is checked WITHOUT suspending so a
     *    twice-a-second tick costs one boolean and no coroutine at all;
     *  - a refusal is silent and cannot touch playback. Every failure path in the sync layer
     *    returns a value this function throws away, because a viewer mid-scene must never lose
     *    their picture to a resume-point upload.
     */
    private fun reportResume(c: MediaController, positionMs: Long, forced: Boolean) {
        if (stagedLiveChannel || _ui.value.isLive) return
        if (!controllerItemIsCurrent(c)) return
        // A downloaded file's rendition streamId is the literal "local";
        // its scope is staged under the file URI (the resume key) instead.
        val stagedScope = store.peekWorkRef(activeResumeKey) ?: store.currentSyncScope() ?: return
        // History write names the episode actually playing: bundle
        // target wins over a stale staged scope (E1 scope, E3 playing
        // must bank under E3, never overwrite E1's row).
        val target = store.bundle.value?.target
        val (writeSeason, writeEpisode) = ResumeIdentity.resolveSeasonEpisode(
            stagedScope.season, stagedScope.episode,
            target?.season ?: 0, target?.episode ?: 0,
        )
        val scope = if (stagedScope.season == writeSeason && stagedScope.episode == writeEpisode) {
            stagedScope
        } else {
            stagedScope.copy(season = writeSeason, episode = writeEpisode)
        }
        // 3487: never report the lost position over the stored resume.
        val bankedMs = ResumeGuard.bankedPositionMs(resumeGuardMs, positionMs) ?: return
        if (bankedMs <= 0L) return
        val durationMs = if (c.duration > 0) c.duration else _ui.value.durationMs
        rememberLocally(scope, bankedMs, durationMs, forced)
        if (!syncSignedIn || scope.localOnly) return
        if (!forced && !syncAccountRepository.progressReportDue()) return
        viewModelScope.launch {
            // The progress report still rides to the server (resume depends
            // on it), but the finish-watch coin grant is gone with coins:
            // the server answers coins_earned 0 and no toast is shown.
            // 1-22 (precaution, not a proven fix): reportProgress can throw
            // outside its network try/catch — the Room mirror write after
            // the attempt is unguarded — and this launch runs on onCleared,
            // so a throw here is a hard kill at player exit, the event that
            // most likely tore the settings file. A failed report is already
            // silent by design; a thrown one must be too.
            runCatching {
                syncAccountRepository.reportProgress(
                    workRef = scope.workRef,
                    season = scope.season,
                    episode = scope.episode,
                    positionMs = bankedMs,
                    durationMs = durationMs,
                    forced = forced,
                )
            }
        }
    }

    /**
     * Continue watching is a local fact, not an account feature: a guest who never signed in
     * still gets a rail. Writes ride the same forced-or-fifteen-seconds gate as the account
     * report (the tick calls this five times a second, so an ungated write would be a database
     * hammer), and a scope with no history row — a deep link this app never opened — updates
     * nothing rather than inventing a title.
     */
    private fun rememberLocally(
        scope: PlayerSessionStore.SyncScope,
        positionMs: Long,
        durationMs: Long,
        forced: Boolean,
    ) {
        val now = System.currentTimeMillis()
        if (!forced && now - lastHistoryWriteAt < HISTORY_WRITE_INTERVAL_MS) return
        lastHistoryWriteAt = now
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "player history-save",
            "season=${scope.season} episode=${scope.episode} " +
                "positionMs=$positionMs durationMs=$durationMs forced=$forced",
        )
        // Capture display facts before the launch: on exit this runs from
        // onCleared, where viewModelScope is already cancelled — a plain
        // launch never ran, so the exact exit position (0:45) was lost and
        // only the last 15 s tick survived, if a row existed at all.
        // NonCancellable + insert-if-absent: the position write creates
        // its row (title/poster from this playback) instead of updating a
        // row some other screen was trusted to have written first. That
        // trust is what left Continue Watching / history empty whenever
        // Detail's write was skipped (no workRef, local reuse, hero play).
        val title = _ui.value.pendingTitle?.takeIf { it.isNotBlank() } ?: "Video"
        val posterUrl = _ui.value.posterUrl?.takeIf { it.isNotBlank() }
        val rowPostId = when {
            scope.postId != 0 -> scope.postId
            scope.workId > 0L && scope.workId <= Int.MAX_VALUE -> -scope.workId.toInt()
            else -> 0
        }
        viewModelScope.launch(NonCancellable) {
            runCatching {
                watchHistoryDao.insertIfAbsent(
                    com.raddstream.app.data.local.WatchHistoryEntity(
                        workRef = scope.workRef,
                        postId = rowPostId,
                        title = title,
                        posterUrl = posterUrl,
                        seasonNumber = scope.season,
                        episodeNumber = scope.episode,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        updatedAt = now,
                    ),
                )
                watchHistoryDao.recordPosition(
                    workRef = scope.workRef,
                    season = scope.season,
                    episode = scope.episode,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    updatedAt = now,
                )
            }
        }
    }

    /** Epoch millis of the last local history write; see [rememberLocally]. */
    private var lastHistoryWriteAt: Long = 0L

    /**
     * Bank a local file's position in the durable store while it plays.
     * [reportResume] returns early for local files (no sync scope), so until
     * now the store was only written on pause / sheet / end / teardown — a
     * force-stop mid-playback left whatever the last pause wrote standing,
     * however long ago that was (2829 Test 4: paused at 2:00, offered 4:30).
     * The ticker calls this five times a second, so the write rides the same
     * 15 s gate as [rememberLocally]; a pause still banks the exact point
     * through [rememberResume] and wins, because the gate is bypassed there
     * and the ticker stops the moment playback pauses. Streams never reach
     * here — the key must be a device address.
     */
    private fun rememberLocalPosition(c: MediaController, positionMs: Long, forced: Boolean) {
        if (!controllerItemIsCurrent(c)) return
        val key = activeResumeKey ?: store.bundle.value?.target?.workKey
            ?: c.currentMediaItem?.mediaId ?: return
        if (!isLocalResumeUri(key)) return
        val now = System.currentTimeMillis()
        if (!forced && now - lastLocalResumeWriteAt < HISTORY_WRITE_INTERVAL_MS) return
        lastLocalResumeWriteAt = now
        val pos = ResumeGuard.bankedPositionMs(resumeGuardMs, positionMs) ?: positionMs
        val duration = c.duration
        val mapKey = activeResumeMapKey ?: currentResumeMapKey(key)
        if (pos > 0 && !ResumeGuard.isFinishedForResume(pos, duration)) {
            resumeByTarget[mapKey] = pos
        } else {
            resumeByTarget.remove(mapKey)
        }
        viewModelScope.launch(NonCancellable) {
            localResumeRepository.savePosition(key, pos, duration, activeResumeIdentity)
        }
    }

    /** Epoch millis of the last local resume-store write; see [rememberLocalPosition]. */
    private var lastLocalResumeWriteAt: Long = 0L

    // ── Transport & value controls ───────────────────────────────────────────────

    /** Fire-and-forget natural-break ad ask; never gates playback. */
    private fun askNaturalBreakAd(nextEpisode: Boolean) {
        val triggers = naturalBreakAds ?: return
        viewModelScope.launch {
            runCatching {
                if (nextEpisode) triggers.onNextEpisode()
                else triggers.onPlayerPause()
            }
        }
    }

    fun togglePlayPause() {
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "action toggle-play-pause",
            "playWhenReady=${controller?.playWhenReady} state=${controller?.playbackState} positionMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L}",
            title = _ui.value.pendingTitle,
        )
        val c = controller ?: return
        // PL-2: a manual pause/play while a sheet is open takes over —
        // the sheet's close must not resume over the viewer's own choice.
        sheetPausedPlayback = false
        // 3669: isPlaying is false while BUFFERING (playWhenReady true,
        // state not READY), so the old test read a buffering player as
        // paused and play()ed it — pause during a >40 s stall did
        // nothing. Intent (playWhenReady) is the toggle's truth.
        if (c.playWhenReady && c.playbackState != Player.STATE_ENDED) {
            // Feedback first (29 Dec 2026): flip intent same frame so
            // the icon answers the tap; player/disk work after.
            explicitPlayIntent = false
            _ui.update { it.copy(playWhenReady = false) }
            c.pause()
            rememberResume()
            // Manual pause = natural break; ask beside it, resume
            // never waits on the answer.
            askNaturalBreakAd(nextEpisode = false)
        } else {
            if (c.playbackState == Player.STATE_IDLE) {
                c.prepare()
                // A stopped item prepares at 0: seek back to the remembered
                // point so Play after exit/reopen resumes instead of
                // restarting (3472: tap at paused 0:45 reset to 0:00).
                idleResumeSeekMs(
                    maxOf(resumeGuardMs, rememberedResumeMs() ?: 0L)
                        .takeIf { it > 0L },
                )?.let { c.seekTo(it) }
            }
            // Launch fix (13 Dec 2026): play() at STATE_ENDED is a
            // no-op, so a centre double-tap on a finished title did
            // nothing at all — the centre/bottom buttons already
            // restart from the beginning there, and this shared path
            // (double-tap, Ghost edge, media session) now agrees.
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            // Feedback first: intent flips before play() so icon and
            // auto-PiP answer this frame, not after callback/ticker.
            explicitPlayIntent = true
            _ui.update { it.copy(playWhenReady = true) }
            c.play()
        }
    }

    /**
     * 7 Dec 2026 (build 2817): seekability is a property of the media, not
     * of the moment. A tail-cued local file reports unseekable while Media3
     * resolves a seek (buffering while it reads the Cues at the file's
     * tail), and a +10 pressed in that window was dropped by the guard in
     * [seekBy]/[seekTo]. Once this item has reported seekable, the latch
     * holds it — Media3 queues a seek issued while buffering. Reset in
     * [beginBundle]: a new address is a new item, unknown until it reports.
     */
    private var seekableLatch = false

    /** Batch7: current load already rides seek proxy (Range guaranteed). */
    private var seekProxyActive = false

    /**
     * No-Range reopen-at-offset skip (NoRangeSeekPolicy): deadline
     * (elapsedRealtime) for a seekReload/resume on a direct copy
     * measured seekable=false, scaled by skip bytes/throughput.
     * While it runs and transfer bytes advance, the ticker's
     * guard/scrub recovery and the start give-up must not hop or
     * give up mid-skip — the prefix download is progress. A
     * byte-stall or deadline expiry restores today's recovery.
     */
    private var noRangeSkipDeadlineAtMs: Long = 0L
    private var noRangeSkipStartedAtMs: Long = 0L
    private var noRangeSkipDeadlineMs: Long = 0L
    private var noRangeSkipLastAdvanceBytes: Long = 0L
    private var noRangeSkipLastAdvanceAtMs: Long = 0L

    private fun armNoRangeSkip(
        targetMs: Long,
        active: PlaybackRendition?,
        durationMs: Long,
        measuredBytesPerSec: Long?,
    ) {
        val rendition = active
        if (rendition == null || rendition.playback.seekable != false ||
            !isDirectProgressive(rendition) || targetMs <= 0L
        ) {
            noRangeSkipDeadlineAtMs = 0L
            noRangeSkipDeadlineMs = 0L
            return
        }
        val deadlineMs = NoRangeSeekPolicy.skipDeadlineMs(
            sizeBytes = rendition.print.sizeBytes,
            targetMs = targetMs,
            durationMs = durationMs,
            measuredBytesPerSec = measuredBytesPerSec ?: 0L,
        )
        val nowMs = SystemClock.elapsedRealtime()
        // Never shrink a running skip's deadline on a re-arm.
        if (nowMs + deadlineMs > noRangeSkipDeadlineAtMs) {
            noRangeSkipStartedAtMs = nowMs
            noRangeSkipDeadlineMs = deadlineMs
            noRangeSkipDeadlineAtMs = nowMs + deadlineMs
        }
        noRangeSkipLastAdvanceBytes = store.loaderBytesTransferred.get()
        noRangeSkipLastAdvanceAtMs = nowMs
    }

    /** True while the armed skip is inside its deadline and flowing. */
    private fun noRangeSkipProgressing(nowMs: Long): Boolean {
        if (noRangeSkipDeadlineAtMs <= 0L) return false
        val bytesNow = store.loaderBytesTransferred.get()
        if (bytesNow - noRangeSkipLastAdvanceBytes >=
            NoRangeSeekPolicy.MIN_ADVANCE_BYTES
        ) {
            noRangeSkipLastAdvanceBytes = bytesNow
            noRangeSkipLastAdvanceAtMs = nowMs
        }
        return NoRangeSeekPolicy.skipStillProgressing(
            deadlineMs = noRangeSkipDeadlineMs,
            elapsedMs = nowMs - noRangeSkipStartedAtMs,
            msSinceByteAdvance = nowMs - noRangeSkipLastAdvanceAtMs,
        )
    }

    /** 3849: one proactive direct-copy seek reload per bundle (Bandaa). */
    private var directSeekReloadUsed = false

    /** Direct progressive print: the Range-hang shape (not manifest/proxy/local). */
    private fun isDirectProgressive(active: PlaybackRendition?): Boolean =
        active?.playback?.let {
            it.streamId != "local" && !it.isHls() && !it.isDash() &&
                it.playUrl?.contains("/api/v1/stream") != true
        } == true

    /**
     * PL-13 (7 Dec 2026): the gate is Media3's own seekability, read
     * fresh from the controller — not the 200 ms-stale state. A seek on
     * unseekable media (tail-cued MKV, FLAG_DISABLE_SEEK_FOR_CUES) is a
     * silent no-op in Media3, so the functions report whether the seek
     * was actually applied and the gesture ripple only shows then.
     * Returns false when there is no controller, the media is
     * unseekable, or the lock is on.
     */
    fun seekBy(deltaMs: Long): Boolean {
        // Locked and live still refuse; seekability itself uses the latch.
        val s = _ui.value
        if (!PlayerAuditPolicy.canSeek(s.isLive, stagedLiveChannel, s.locked)) return false
        val c = controller ?: run {
            // 5059: no controller yet (minting) — bank the seek
            // from the pending/own-start base, apply at READY.
            val base = preFrameSeekMs ?: s.pendingSeekMs ?: s.displayPositionMs
            return seekTo((base + deltaMs).coerceAtLeast(0L))
        }
        // 3505: no seekable gate here — seekTo hops print when this
        // one cannot seek, instead of the tap dying silently.
        // Media3 1.3.1's Player has no seekBy(); an absolute relative-position seek is equivalent.
        // A seek still staging is the base: repeated +10 taps accumulate
        // from the staged target, not from the playhead that kept playing.
        // 3487: while the resume guard is pending the base is the guard —
        // +10 from a 1:00 resume is 1:10, not 0:15 off the lost playhead.
        val base = stagedSeekTargetMs
            ?: if (ResumeGuard.isPending(c.currentPosition, resumeGuardMs)) {
                resumeGuardMs
            } else {
                c.currentPosition
            }
        val targetMs = (base + deltaMs).coerceAtLeast(0L)
        // P0 seek (30 Dec 2026): an in-buffer double-tap seeks
        // DIRECT, same frame — it used to reload the whole print
        // (immediate was resume-guard-only). Past the buffered edge
        // the reload path still owns the jump, and a direct seek
        // that hangs on a Range host recovers on the short
        // deadline in the ticker, not after 12 s of buffering.
        return seekTo(
            targetMs,
            immediate = ResumeGuard.isPending(c.currentPosition, resumeGuardMs) ||
                seekTargetInBuffer(targetMs, bufferedOf(c)),
        )
    }

    /**
     * Batch6 FF fix: reload the same print at [targetMs] through the
     * seek proxy instead of a direct seek / print hop. Returns false
     * when the active rendition is not a progressive stream print
     * (HLS/DASH/local keep their own seek paths).
     */
    private fun seekReload(targetMs: Long, bankDurable: Boolean = true, proactive: Boolean = false): Boolean {
        val c = controller ?: return false
        val s = _ui.value
        val active = s.activeRendition ?: return false
        if (s.isLive || stagedLiveChannel) return false
        if (active.playback.drm != null) return false
        val streamId = active.playback.streamId?.takeIf { it.isNotBlank() && it != "local" }
            ?: return false
        // 3831 audit: HLS/DASH stuck seek reloads the SAME handle at
        // the target first (service reloads same index; seek proxy
        // already excluded for HLS) instead of hopping print. Recipe
        // playUrls are minted direct links, not /api/v1/stream.
        val manifest = active.playback.isHls() || active.playback.isDash()
        val proxy = active.playback.playUrl?.contains("/api/v1/stream") == true
        // 3849 Bandaa 1080p seek 57:14 stall >30s: recipe-minted direct
        // copies were excluded here, so a far seek issued an in-place
        // Range request the host hung on, recovery could not reload,
        // and with no next print the pending seek was simply dropped.
        // A same-copy reload at the target (setMediaItem(item, target)
        // in the service) forces a fresh request at that byte offset.
        // Bounded by the hop cap like manifests; proactive use once
        // per bundle, recovery may re-use the remaining hops.
        val direct = !manifest && !proxy
        // Honest no-seek route: extractor proven unseekable after a
        // frame, Range=false direct copy, no next print — a reload
        // lands at 0 by construction, so recovery must not loop it.
        // seekTo owns the viewer message/repaint; here just refuse.
        if (direct && NoRangeSeekPolicy.honestNoSeekRoute(
                rangeSupported = active.playback.seekable,
                extractorSeekable = c.isCurrentMediaItemSeekable || seekableLatch,
                firstFrameRendered = s.firstFrameRendered,
                directProgressive = true,
                hasNextPrint = s.nextPrintHandle != null,
            )
        ) return false
        // Every far direct seek may reload: the once-only gate sent
        // the second midpoint tap to a direct Range seek past the
        // buffered edge, which hosts hang on. The hop cap bounds a
        // single seek's attempts and landing refunds it (ticker).
        if ((manifest || direct) && seekHopCount >= ResumeGuard.MAX_SEEK_HOPS) return false
        if (stagedKind == StagedKind.SEEK) cancelStagedSwitch()
        resumeGuardMs = targetMs
        // 3710: arm recovery clock; buffering reload never READY-arms.
        guardPendingSinceMs = System.currentTimeMillis()
        pendingSeekTargetMs = 0L
        pendingSeekSinceMs = 0L
        pendingSeekDirectHangSinceMs = 0L
        seekableLatch = false
        // Only progressive reloads ride the seek proxy; a manifest
        // reload must leave recovery able to hop print if it fails,
        // bounded by the hop count.
        seekProxyActive = proxy
        if (manifest || direct) seekHopCount++
        if (direct) directSeekReloadUsed = true
        if (bankDurable) bankSeekDurable(targetMs)
        // Scale the recovery/give-up deadlines to the prefix this
        // reopen must skip-read on a Range=false copy (no-op else).
        armNoRangeSkip(
            targetMs = targetMs,
            active = active,
            durationMs = c.duration.takeIf { it > 0L } ?: s.durationMs,
            measuredBytesPerSec = s.loaderSpeedBps,
        )
        stampSeekTimingPath(SeekPath.SEEK_RELOAD, targetMs)
        store.requestSeekReload(targetMs, playWhenReady = c.playWhenReady)
        return true
    }

    /**
     * 3729 PiP close: pause and bank the position — never stop
     * (stop resets to 0 on reopen) and never seek. Expand does
     * not call this; lifecycle decides (PlayerAuditPolicy).
     */
    fun pauseForPipClose() {
        explicitPlayIntent = false
        rememberResume()
        runCatching { controller?.pause() }
        _ui.update { it.copy(playWhenReady = false) }
    }

    /**
     * Viewer closed the video for good (PiP close, player exit —
     * 31 Dec 2026): bank the position, then ask the service
     * through the store to stop, clear its media items and drop
     * the media notification. Pause alone left a READY item in
     * the session and the notification kept showing a
     * ready/running video with nothing on screen. The store
     * door (same process) cannot lose the race a MediaController
     * stop loses against the controller release in onCleared.
     * Only the active/media owner may close the shared player —
     * a stacked bystander must never silence the title on screen.
     */
    fun closePlaybackForExit() {
        explicitPlayIntent = false
        rememberResume()
        if (isActiveOwner() || PlayerOwnership.isMediaOwner(ownerId)) {
            store.requestClose()
            runCatching { controller?.pause() }
            runCatching { controller?.stop() }
            runCatching { controller?.clearMediaItems() }
        }
        _ui.update { it.copy(playWhenReady = false, isPlaying = false) }
    }

    fun seekTo(
        positionMs: Long,
        immediate: Boolean = false,
        bankDurable: Boolean = true,
        internalPackSeek: Boolean = false,
        timingUser: Boolean = true,
    ): Boolean {
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "action seek-to",
            "targetMs=$positionMs fromMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L} bufferedMs=${controller?.bufferedPosition ?: -1L}",
            title = _ui.value.pendingTitle,
        )
        val s = _ui.value
        // Live guard before ANY resume/seek state mutates. Pack seeks are
        // internal episode navigation in a VOD file, never a live scrub.
        if (s.locked) return false
        if (!internalPackSeek && (s.isLive || stagedLiveChannel)) return false
        // Crash safety: never seek past a known end. A far scrub, a
        // stale resume or a pack offset beyond duration sends the
        // decoder hunting past the last frame; clamp to the end.
        val knownDurationMs = controller?.duration?.takeIf { it > 0L }
            ?: s.durationMs.takeIf { it > 0L }
        val targetMs = positionMs.coerceAtLeast(0).let { raw ->
            if (knownDurationMs != null) raw.coerceAtMost(knownDurationMs) else raw
        }
        val c = controller ?: run {
            // 5059: seek before the player exists (mint/load) is
            // banked, painted on the seekbar, applied at READY —
            // never dropped.
            bankPreFrameSeek(targetMs)
            if (bankDurable) bankSeekDurable(targetMs)
            return true
        }
        // 5059: seek before this load's first frame banks as
        // pendingSeekMs (seekbar paints target now, READY applies
        // it) even when a direct seek is also issued below.
        if (!s.firstFrameRendered && !internalPackSeek) {
            bankPreFrameSeek(targetMs)
        }
        // Observation only, after every guard and before the paths
        // diverge: one arm per user seek, raw buffered edge (the
        // masked bufferedOf fallback would fake a zero buffer).
        // Pack navigation and the A-B loop never arm.
        val timingArm = if (timingUser && !internalPackSeek) {
            armSeekTiming(c, targetMs)
        } else {
            null
        }
        // Batch8: an explicit seek is the new bank, either direction —
        // a deliberate seek back must not be "recovered" by the
        // ticker collapse guard, and a scrub target survives a
        // failed landing for the next quality/retry switch.
        lastPlayingPositionMs = targetMs
        // b3765 seek reset: optimistic position, thumb never falls back stale.
        _ui.update {
            it.copy(
                positionMs = targetMs,
                ownStartPositionMs = targetMs,
                pendingSeekMs = if (s.firstFrameRendered) it.pendingSeekMs else targetMs,
            )
        }
        if (!c.isCurrentMediaItemSeekable && !seekableLatch) {
            if (s.isLive) { // live unseekable: no print hop
                if (seekTimingArm?.seq == timingArm?.seq) seekTimingArm = null
                return false
            }
            // Batch6: same print via seek proxy first (it becomes
            // seekable there); print hop only if that is impossible.
            if (targetMs <= bufferedOf(c)) {
                pendingSeekTargetMs = targetMs
                pendingSeekSinceMs = System.currentTimeMillis()
                pendingSeekDirectHangSinceMs =
                    if (s.firstFrameRendered && isDirectProgressive(s.activeRendition)) {
                        pendingSeekSinceMs
                    } else 0L
                if (bankDurable) bankSeekDurable(targetMs)
                stampSeekTimingPath(SeekPath.UNSEEKABLE_INBUFFER, targetMs)
                c.seekTo(targetMs)
                return true
            }
            // Honest no-seek route (sole proven-unseekable copy):
            // no reload/hop loop to 0 — keep playing, bank the
            // target durably, repaint the real position, say so.
            if (NoRangeSeekPolicy.honestNoSeekRoute(
                    rangeSupported = s.activeRendition?.playback?.seekable,
                    extractorSeekable = false,
                    firstFrameRendered = s.firstFrameRendered,
                    directProgressive = isDirectProgressive(s.activeRendition),
                    hasNextPrint = s.nextPrintHandle != null,
                )
            ) {
                if (bankDurable) bankSeekDurable(targetMs)
                pendingSeekTargetMs = 0L
                pendingSeekSinceMs = 0L
                pendingSeekDirectHangSinceMs = 0L
                clearPreFrameSeek()
                _ui.update {
                    it.copy(
                        positionMs = c.currentPosition.coerceAtLeast(0L),
                        ownStartPositionMs = c.currentPosition.coerceAtLeast(0L),
                        pendingSeekMs = 0L,
                    )
                }
                viewModelScope.launch {
                    _events.emit(
                        PlayerEvent.Message(
                            "This copy can't seek — playing from here",
                        ),
                    )
                }
                return true
            }
            if (seekReload(targetMs, bankDurable)) {
                clearPreFrameSeek()
                return true
            }
            if (s.nextPrintHandle == null || seekHopCount >= ResumeGuard.MAX_SEEK_HOPS) {
                // 5059: no remedy yet is not a dropped seek — bank
                // it as pendingSeekMs; READY applies it when the
                // item reports seekable, recovery hops if it cannot
                // land. Seekbar already paints the target.
                bankPreFrameSeek(targetMs)
                if (bankDurable) bankSeekDurable(targetMs)
                return true
            }
            resumeGuardMs = targetMs
            if (bankDurable) bankSeekDurable(targetMs)
            seekHopCount++
            guardPendingSinceMs = 0L
            pendingSeekTargetMs = 0L
            pendingSeekSinceMs = 0L
            seekableLatch = false
            stampSeekTimingPath(SeekPath.PRINT_HOP, targetMs)
            clearPreFrameSeek()
            tryNextPrint()
            return true
        }
        // 3505 (second diagnosis): an explicit seek below the guard
        // used to clear it on REQUEST, before landing — if that seek
        // never landed (unseekable print) the guard was gone for
        // good. Now the guard clears only when the ticker observes
        // the landing; until then pendingSeek* drives the hop.
        if (targetMs >= resumeGuardMs) {
            resumeGuardMs = ResumeGuard.guardAfterDiscontinuity(
                resumeGuardMs, targetMs, explicitSeek = true,
            )
        }
        // Double-buffer seek (13 Dec 2026, [StagedSwitchPolicy]): a far
        // jump ahead past the buffered edge used to freeze on a spinner
        // while the same player re-buffered. Now the old picture keeps
        // playing while the loader proves the target window into the
        // shared cache, then the seek commits onto cached bytes. Every
        // other seek — small, backward, paused, A-B loop, frame step,
        // live, offline, thin cushion, or while a quality
        // switch is staging — commits at once exactly as before.
        // Batch7 FF root (proven 14 Dec): direct Range on Endgame
        // 1080 print hangs 30s+ no headers; seek=1 proxy answers
        // 206 exact. Batch6 only reloaded past buffered edge, but
        // in-buffer MKV seek still issues upstream Range for cues.
        // First >5s seek on a direct progressive print reloads via
        // proxy once; later seeks are direct on proxy (instant).
        // 3694: in-buffer too — the condition used to require
        // target > buffered, contradicting the Batch7 note above:
        // an in-buffer MKV scrub still issues the upstream Range
        // for cues and froze/restarted on Endgame.
        // Seek immediate (30 Dec 2026): scrub/double-tap commits pass
        // immediate=true and seek DIRECT first — reloading the whole
        // print for every far seek was the seek lag + frame tear.
        // Ticker pending-seek recovery still reloads/hops if the
        // direct seek does not land. Non-immediate far seeks reload.
        // P0 seek (30 Dec 2026) supersedes the 29 Dec in-buffer
        // reload: reloading the whole print for an in-buffer jump
        // was the double-tap lag/tear. In-buffer seeks go direct;
        // if that direct seek hangs on a Range host, the ticker's
        // short deadline reloads/hops within ~1.5 s (see
        // [directSeekRecoveryDue]). Only a far jump PAST the
        // buffered edge still reloads up front.
        val directProgressive = isDirectProgressive(s.activeRendition)
        if (!immediate && !seekProxyActive &&
            kotlin.math.abs(targetMs - c.currentPosition) > 5_000L &&
            targetMs > bufferedOf(c) + 1_000L &&
            seekReload(targetMs, bankDurable, proactive = true)
        ) {
            clearPreFrameSeek()
            return true
        }
        val active = s.activeRendition
        // Owner decision 15 Dec: seek jumps point-to-point and
        // plays from the target (small buffering dot after title,
        // centre clear) — never stage behind the old picture.
        val stage = false && !immediate && stagedKind != StagedKind.QUALITY &&
            active != null && active.playback.drm == null &&
            active.playback.streamId?.takeIf { it.isNotBlank() && it != "local" } != null &&
            active.playback.playUrl?.contains("/api/v1/stream") == true &&
            StagedSwitchPolicy.shouldStageSeek(
                isPlaying = c.isPlaying,
                isLive = s.isLive,
                hasNetwork = connectivityProbe.current() != NetworkClass.NONE,
                positionMs = c.currentPosition,
                bufferedMs = bufferedOf(c),
                targetMs = targetMs,
                durationMs = s.durationMs,
            )
        if (!stage) {
            // Batch6: a seek landing past the buffered edge on a
            // progressive print forces an upstream Range request —
            // the exact request hosts refuse, killing playback on a
            // +10 tap (3615 Endgame). Reload the same print at the
            // target through the seek proxy instead. In-buffer seeks
            // stay instant direct seeks.
            if (!immediate && targetMs > bufferedOf(c) + 1_000L &&
                kotlin.math.abs(targetMs - c.currentPosition) > 5_000L &&
                seekReload(targetMs, bankDurable, proactive = true)
            ) {
                return true
            }
            // An immediate seek is a newer intent than a staged one.
            if (stagedKind == StagedKind.SEEK) cancelStagedSwitch()
            // Record for seek-not-landing detection in the ticker
            // (staged seeks record at commit, not at stage start).
            pendingSeekTargetMs = targetMs
            pendingSeekSinceMs = System.currentTimeMillis()
            pendingSeekDirectHangSinceMs =
                if (s.firstFrameRendered && directProgressive && !seekProxyActive) {
                    pendingSeekSinceMs
                } else 0L
            if (bankDurable) bankSeekDurable(targetMs)
            stampSeekTimingPath(SeekPath.DIRECT, targetMs)
            c.seekTo(targetMs)
            return true
        }
        // Staged seek: the intent banks now, not at commit — an
        // exit during staging resumes at the scrub target.
        if (bankDurable) bankSeekDurable(targetMs)
        stampSeekTimingPath(SeekPath.STAGED, targetMs)
        stageSeek(active!!, targetMs)
        return true
    }

    /**
     * Stage one far-ahead seek: loader-prove the target window of the
     * SAME rendition while the old picture keeps playing, then seek.
     * A newer seek replaces the staging; any outcome commits the seek
     * (error/timeout seek the unstaged way), so a tap is never lost.
     */
    private fun stageSeek(active: PlaybackRendition, targetMs: Long) {
        cancelStagedSwitch()
        val generation = ++stagedGeneration
        stagedKind = StagedKind.SEEK
        stagedSeekTargetMs = targetMs
        stagedJob = viewModelScope.launch {
            try {
                val outcome = preloadUntilReady(
                    rendition = active,
                    startMs = targetMs,
                    livePositionMs = { targetMs },
                    timeoutMs = StagedSwitchPolicy.timeoutMs(
                        isQuality = false,
                        onWifi = connectivityProbe.current() == NetworkClass.WIFI,
                    ),
                )
                if (generation != stagedGeneration) return@launch
                if (StagedSwitchPolicy.shouldCommit(outcome)) {
                    Log.d("PlayerViewModel", "staged seek commit: $outcome")
                    clearStagedSwitch()
                    commitSeek(targetMs)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                if (generation == stagedGeneration) {
                    Log.d("PlayerViewModel", "staged seek fell back: ${t.javaClass.simpleName}")
                    clearStagedSwitch()
                    commitSeek(targetMs)
                }
            }
        }
    }

    /** Commit a staged seek, re-checking the gates that may have moved while staging. */
    private fun commitSeek(targetMs: Long) {
        if (!isActiveOwner()) return
        val c = controller ?: return
        val s = _ui.value
        if (s.locked || s.isLive || stagedLiveChannel || c.playbackState == Player.STATE_ENDED) return
        // 3502: seekable flag lags; a staged seek must never be
        // swallowed by it — Media3 no-ops truly unseekable media.
        // Direct commit (proxy/in-buffer/cache); ticker reloads only on fail.
        pendingSeekTargetMs = targetMs
        pendingSeekSinceMs = System.currentTimeMillis()
        pendingSeekDirectHangSinceMs = 0L
        bankSeekDurable(targetMs)
        // Path only, never a re-arm: latency runs from the tap.
        stampSeekTimingPath(SeekPath.STAGED, targetMs)
        c.seekTo(targetMs)
    }

    /**
     * MX #4: jump past the segment the Skip button is offering — to the
     * window's end, or to the end of the file for an open-ended credits
     * window. A tap with no active segment, or no known target, is a
     * no-op: the button is only ever shown when both exist, so this is
     * defence, not a path the UI takes. The seek itself is the same
     * [seekTo] the scrubber uses, so it honours the same enabled gate.
     */
    fun skipActiveSegment() {
        val segment = _ui.value.activeSkipSegment ?: return
        val target = skipTargetMs(segment, _ui.value.durationMs) ?: return
        seekTo(target)
    }

    /**
     * Double-tap ripple feedback for the screen (side + seconds, animated by nonce).
     *
     * P2-3 (road to 100/100, audit B-20): double-tap accumulation. A second
     * double-tap on the same side while the pill is still up adds to the
     * seconds it shows (+10s, then +20s, then +30s …) instead of restarting
     * it at +10s — the position already accumulated (each tap seeks), the
     * readout now says so too. There is no triple-tap path to drop: no
     * code ever handled a triple tap specially (grep: no onTripleTap /
     * triple-tap branch anywhere in the player) — a third tap is just
     * another double-tap through detectTapGestures, so it accumulates
     * through this same branch. A tap on the other side, or one after the
     * pill has cleared, replaces the pill. The 900 ms window matches the
     * ripple lifetime PlayerScreen clears on.
     */
    fun showRipple(zone: ScreenZone, deltaMs: Long) {
        _ui.update { current ->
            val previous = current.ripple
            val accumulated = if (previous != null && previous.zone == zone &&
                System.nanoTime() - previous.nonce < RIPPLE_ACCUMULATION_WINDOW_NS
            ) {
                com.raddstream.app.ui.screens.accumulateRippleDelta(previous.deltaMs, deltaMs)
            } else {
                deltaMs
            }
            current.copy(ripple = RippleState(zone, accumulated, System.nanoTime()))
        }
    }

    fun clearRipple() {
        _ui.update { it.copy(ripple = null) }
    }

    /** Frame-step: 1/fps seek (Media3 1.3.1 has no frame API — PLAYER_SPEC §2.3). */
    fun stepFrame(direction: Int) {
        val fps = _ui.value.frameRate?.takeIf { it > 0f } ?: 24f
        val delta = (1000f / fps) * direction.sign
        val base = if (ResumeGuard.isPending(_ui.value.positionMs, resumeGuardMs)) {
            resumeGuardMs
        } else {
            _ui.value.positionMs
        }
        seekTo(base + delta.toLong())
    }

    /** A-B repeat (§5 P14): set point A at the current playhead. */
    fun setAbPointA() {
        _ui.update { it.copy(abRepeat = abRepeatWithA(it.abRepeat, it.positionMs)) }
    }

    /** A-B repeat (§5 P14): set point B at the current playhead. */
    fun setAbPointB() {
        _ui.update { it.copy(abRepeat = abRepeatWithB(it.abRepeat, it.positionMs)) }
    }

    /** A-B repeat (§5 P14): clear the segment; playback continues normally. */
    fun clearAbRepeat() {
        _ui.update { it.copy(abRepeat = AbRepeat()) }
    }

    fun setSpeed(speed: Float) {
        val speedCap = panelSpeedMax.takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 4f
        val clamped = if (speed.isFinite()) speed.coerceIn(0.25f, speedCap) else 1f
        // Feedback first, controller or not: the pick shows
        // selected same-frame and rides the store, so a pick made
        // before the controller connects still lands on connect
        // (loadNow re-applies store.playbackSpeed). Before this a
        // controller-less tap closed the sheet and did nothing.
        store.setPlaybackSpeed(clamped)
        viewModelScope.launch { settingsRepository.savePlaybackSpeed(clamped) }
        _ui.update { it.copy(boosting = false, speed = clamped, pendingSpeed = clamped) }
        val c = controller
        if (c != null) {
            c.playbackParameters = PlaybackParameters(clamped)
            if (c.playbackParameters.speed == clamped) {
                _ui.update {
                    if (it.pendingSpeed == clamped) it.copy(pendingSpeed = null) else it
                }
            }
        }
        // PL-4 (player polish): a speed pick used to apply with no word —
        // the viewer could not tell whether the tap had landed. The toast
        // names the speed ("1×", never "1.0×").
        // Only caller is the Speed sheet (PlayerSheets.kt), which is always
        // a user pick, so this is never an auto-apply.
        val label = if (clamped == clamped.toInt().toFloat()) "${clamped.toInt()}" else "$clamped"
        viewModelScope.launch { _events.emit(PlayerEvent.Message("Speed: ${label}×")) }
    }

    /** Long-press boost; true only when boost actually started. */
    fun beginBoost(boostSpeed: Float = 2f): Boolean {
        val c = controller ?: return false
        if (_ui.value.boosting) return false
        // Launch fix (13 Dec 2026): boost is a playing-speed, so a long
        // press while paused / ended / live / still starting must not
        // raise the 2x badge over a picture that is not moving (and a
        // live stream has no faster to go). The release path still
        // restores whatever speed a real boost set.
        val s = _ui.value
        if (!s.isPlaying || s.isEnded || s.startPhase != StartPhase.NONE) return false
        _ui.update { it.copy(boosting = true) }
        // Boost never slows: at 3x a 2x boost would be a brake.
        val target = maxOf(s.speed, boostSpeed).coerceIn(0.25f, 4f)
        c.playbackParameters = PlaybackParameters(target)
        return true
    }

    fun endBoost() {
        val c = controller ?: return
        if (!_ui.value.boosting) return
        val restore = _ui.value.speed.coerceIn(0.25f, 4f)
        _ui.update { it.copy(boosting = false) }
        c.playbackParameters = PlaybackParameters(restore)
    }

    /**
     * One right-half brightness-drag step, accumulated on the live VM
     * value exactly like [adjustUserVolume] (B3634): rapid drag events
     * must never add their deltas to a stale composition snapshot.
     * [seed] is where the screen already is (window, then system —
     * see initialBrightnessBase) and is used only for the first drag,
     * while the held level is still -1 (follow system). Returns the
     * level now in force, for the HUD.
     */
    fun adjustBrightness(delta: Float, seed: Float): Float {
        val next = brightnessAfterDelta(_ui.value.brightness, seed, delta)
        _ui.update { it.copy(brightness = next) }
        return next
    }

    /**
     * The user's own volume 0..1, as the left-half gesture sets it. The value handed to
     * the player is this times the persisted boost, clamped into the 0..1 contract by
     * [AudioBoostUi.effectivePlayerGain] — see [applyPlayerVolume].
     */
    /** B3634: gesture deltas accumulate on the live VM value, never a
     *  composition snapshot — rapid drag events lost most of the swipe. */
    fun adjustUserVolume(delta: Float): Float {
        setUserVolume(_ui.value.userVolume + delta)
        return _ui.value.userVolume
    }

    fun setUserVolume(volume: Float) {
        val clamped = if (volume.isFinite()) volume.coerceIn(0f, 2f) else 1f
        if (clamped > 0f) lastAudibleVolume = clamped
        _ui.update { it.copy(userVolume = clamped) }
        applyPlayerVolume()
    }

    /** The last audible level, so un-muting restores what the viewer had, not full blast. */
    private var lastAudibleVolume: Float = 1f

    /**
     * Mute / un-mute from the Volume button. Muting keeps the last audible level aside;
     * un-muting restores it. A gesture drag to silence is the same act, so [setUserVolume]
     * is what records the restore point, not this function.
     */
    fun toggleMute() {
        if (_ui.value.userVolume > 0f) setUserVolume(0f)
        else setUserVolume(lastAudibleVolume)
    }

    /** Fullscreen (immersive, system bars hidden) ↔ normal (system bars shown). */
    fun toggleFullscreen() {
        _ui.update { it.copy(fullscreen = !it.fullscreen) }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _ui.update { it.copy(fullscreen = fullscreen) }
    }

    /** APK4915: shape change must never restart. Bank position on
     * expand; if playhead collapses, seek back to banked point. */
    fun guardExpandPosition() {
        val banked = controller?.currentPosition?.takeIf { it > 0L } ?: _ui.value.positionMs
        android.util.Log.d("PlayerExpand", "expand bankedMs=$banked title=${_ui.value.pendingTitle}")
        if (banked <= 2_000L) return
        viewModelScope.launch {
            kotlinx.coroutines.delay(1_500L)
            val now = controller?.currentPosition ?: return@launch
            android.util.Log.d("PlayerExpand", "expand check bankedMs=$banked nowMs=$now")
            if (now < banked - 2_000L) {
                controller?.seekTo(banked)
                _ui.update { it.copy(positionMs = banked) }
            }
        }
    }

    // P1-15 (audit B-18): the player no longer writes the audio boost —
    // the 0–200% slider lives in Settings → Audio only, and the player only
    // reads the stored level (collected at line ~484) and applies it in
    // [applyPlayerVolume]. The setter and its debounced save went with the
    // two player sliders that called it.

    /**
     * The one place that writes `Player.setVolume` — and the one place that
     * writes the processor's gain. Three inputs multiply into one requested
     * total: the persisted boost and the user's own volume ([AudioBoostUi.splitGain]);
     * the sleep fade multiplies only the player half. The boost can push the
     * total past 1.0, and the excess is real now: it is the processor's gain,
     * pushed to the store for the service to apply live. The caption comes
     * from [AudioBoostUi.honestSummary] and not from the requested number.
     */
    private fun applyPlayerVolume() {
        if (!isActiveOwner()) return
        val state = _ui.value
        val fade = if (state.sleep.mode == SleepMode.COUNTDOWN) {
            SleepTimer.volumeFactorFor(state.sleep.remainingMs, state.sleep.fadeMs)
        } else {
            1f
        }
        val safeFade = if (fade.isFinite()) fade.coerceIn(0f, 1f) else 1f
        val split = AudioBoostUi.splitGain(state.audioBoostLevel, state.userVolume)
        controller?.volume = split.playerGain * safeFade
        pushAudioEnhancement(split.dspGain)
    }

    /**
     * Pushes the current processor mix to the store: the boost excess from
     * [applyPlayerVolume] (or the caller-supplied [dspGain]) plus the
     * equalizer state. The service collects this and applies it live.
     */
    private fun pushAudioEnhancement(dspGain: Float) {
        if (!isActiveOwner()) return
        store.setAudioEnhancement(AudioEnhancementSettings(dspGain, _ui.value.eqState))
    }

    /** Equalizer on/off, from the EQ sheet. Persisted, applied live. */
    fun setEqEnabled(enabled: Boolean) {
        updateEqState(_ui.value.eqState.copy(enabled = enabled))
    }

    /** One of the named presets, from the EQ sheet. Enables the EQ. */
    fun setEqPreset(presetId: String) {
        val preset = EqPresets.byId(presetId) ?: return
        updateEqState(_ui.value.eqState.withPreset(preset))
    }

    /** One band slider, from the EQ sheet. Moves the state to Custom unless the gains match a preset. */
    fun setEqBandGain(index: Int, gainDb: Float) {
        updateEqState(_ui.value.eqState.withBandGain(index, gainDb))
    }

    private fun updateEqState(next: EqState) {
        _ui.update { it.copy(eqState = next) }
        pushAudioEnhancement(AudioBoostUi.splitGain(_ui.value.audioBoostLevel, _ui.value.userVolume).dspGain)
        // F-03: the EQ band sliders fire per tick — same debounce as the
        // boost level above; the live mix applies immediately in
        // pushAudioEnhancement, only the DataStore write waits.
        scheduleEqStateSave()
    }

    /** Debounced persistence for [updateEqState]; reads the live state at fire time. */
    private var eqStateSaveJob: Job? = null

    private fun scheduleEqStateSave() {
        eqStateSaveJob?.cancel()
        eqStateSaveJob = viewModelScope.launch {
            delay(SYNC_PREFS_SAVE_DEBOUNCE_MS)
            val state = _ui.value.eqState
            settingsRepository.saveEqState(state)
        }
    }

    /** The EQ sheet, opened from the More sheet's Audio row. */
    fun showEqSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = true) }
    }

    fun hideEqSheet() {
        _ui.update { it.copy(eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false) }
    }

    /**
     * 3926: Download from the player (More sheet) — saves the copy
     * actually playing (same handle/band/recipe plan), so watched
     * bytes adopt and Play/Download stay one copy. A local copy is
     * already downloaded; live has nothing to save.
     */
    fun downloadCurrentCopy() {
        val rendition = store.activeRendition() ?: _ui.value.activeRendition
        val handle = rendition?.playback?.streamId?.trim().orEmpty()
        if (rendition == null || handle.isBlank() || handle == "local" ||
            isLocalPlaybackUri(rendition.playback.playUrl)
        ) {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Already saved — plays without internet"))
            }
            return
        }
        if (_ui.value.isLive || stagedLiveChannel) {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Live channels cannot be downloaded"))
            }
            return
        }
        // One download control in More: the gates the removed
        // save-for-offline row carried live here, so unifying the
        // rows loses no safety check. Already-saved and live above
        // return first — neither starts a transfer to gate.
        if (!downloadsAllowed) {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Downloads are switched off right now"))
            }
            return
        }
        // Session 123: the same Wi-Fi-only gate the detail screen's
        // download honours. A hundreds-of-megabytes download starting
        // on mobile data because the viewer tapped Download
        // mid-playback is the expensive mistake the switch exists to
        // prevent — the message says where the switch lives, so the
        // tap is never left guessing.
        if (DataSaver.wifiOnlyBlocks(wifiOnlyDownloads, connectivityProbe.current() == NetworkClass.WIFI)) {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Wi-Fi only is on — connect to Wi-Fi to download this title. You can change it in Settings."))
            }
            return
        }
        // Batch D: pin the copy actually playing. A redirector
        // address (primary or backup hop) is that handle's copy;
        // the bundle/staged recipe plan is only a fallback pool
        // for it and its minted copy must not be pinned instead.
        // A minted/direct address is the plan's own copy, so the
        // staged plan for this handle wins there.
        val plan = downloadPlanForPlayingCopy(
            rendition.playback.playUrl,
            store.peekRecipePlan(handle),
            store.bundle.value?.recipePlan,
        )
        val band = rendition.print.resolution?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() && it != "unknown" }
            ?: plan?.band
        val selectedAudio = manualAudioLanguage
            ?: _ui.value.preferredAudioLanguage
        val selectedSubtitle = (manualSubtitleLanguage
            ?: _ui.value.preferredSubtitleLanguage)
            ?.takeUnless {
                it.equals(ServerSettingsRepository.SUBTITLE_OFF, true)
            }
        val scope = currentScopeForCarry()
        val title = _ui.value.pendingTitle?.takeIf { it.isNotBlank() } ?: Brand.name
        // F1 player door: a pasted address playing with no recipe plan
        // downloads through the direct door — its in-memory key is not
        // a catalog handle and must never reach the server resolve.
        // A recipe-staged direct copy (plan present) keeps the catalog
        // same-copy path below.
        val directUrl = if (plan == null) store.peekDirectUrl(handle) else null
        viewModelScope.launch {
            val outcome = runCatching {
                if (directUrl != null) {
                    deviceDownloads.enqueueDirectUrl(
                        directUrl,
                        directVideoTitle(directUrl),
                    )
                } else deviceDownloads.enqueue(
                    handle = handle,
                    title = title,
                    printLabel = rendition.print.qualityLine()
                        .ifBlank { rendition.viewerLabel() },
                    posterUrl = _ui.value.posterUrl,
                    backupHandles = if (plan != null) emptyList()
                        else rendition.playback.backupStreamIds,
                    band = band,
                    scope = scope?.let {
                        DownloadScope(
                            season = it.season, episode = it.episode,
                            postId = it.postId, workId = it.workId,
                            workRef = it.workRef, workType = it.workType,
                            localOnly = it.localOnly,
                        )
                    },
                    recipePlan = plan,
                    // Resolved shape: a playing DASH copy proven
                    // only by MIME/kind must refuse at the gate,
                    // not enqueue as a shapeless saveable copy.
                    protocol = rendition.playback.resolvedProtocol()
                        ?: plan?.protocol,
                    // F2 same-copy pin: the copy actually playing —
                    // minted recipe identity, its size, and the
                    // staged title metadata ride the row. Nothing
                    // staged = null, never invented.
                    copyId = plan?.remintRecipe()?.copyId,
                    recipeId = plan?.pinnedRecipeId(),
                    sizeBytes = rendition.print.sizeBytes.takeIf { it > 0L }
                        ?: plan?.remintRecipe()?.sizeBytes?.takeIf { it > 0L },
                    // Batch D snapshot: work metadata plus this
                    // copy's band and audio/subtitle truth, with
                    // the viewer's selected languages first.
                    metadata = DownloadMetadataSnapshot(
                        year = store.peekTitleMeta(handle)?.year,
                        runtimeMinutes = store.peekTitleMeta(handle)
                            ?.runtimeMinutes,
                        castNames = store.peekTitleMeta(handle)
                            ?.castNames.orEmpty(),
                        audioLanguages = downloadSnapshotLanguages(
                            selectedAudio,
                            rendition.tracks.audio.mapNotNull {
                                it.language ?: it.name
                            },
                            plan?.audioLanguages.orEmpty(),
                        ),
                        subtitleLanguages = downloadSnapshotLanguages(
                            selectedSubtitle,
                            rendition.tracks.subtitles.mapNotNull {
                                it.language
                            },
                            listOfNotNull(plan?.subtitleLanguage),
                        ),
                        qualityBand = band,
                    ).sanitized(),
                    selectedAudioLanguage = selectedAudio,
                    selectedSubtitleLanguage = selectedSubtitle,
                    // Full coverage the player door knows, so the
                    // saved pack opens at the right episode offline.
                    coverageJson = CoverageCodec.encode(rendition.coverage),
                )
            }.getOrNull()
            _events.emit(PlayerEvent.Message(when (outcome) {
                is DeviceDownloadResult.Enqueued ->
                    if (outcome.download.state == DeviceDownloadState.READY) {
                        "Already saved — plays without internet"
                    } else if (com.raddstream.app.data.downloads
                            .downloadProtocolVerdict(
                                rendition.playback.resolvedProtocol()
                                    ?: plan?.protocol,
                                plan,
                            ).conditional
                    ) {
                        "Downloading unverified copy — see Downloads"
                    } else {
                        "Downloading — see Downloads"
                    }
                is DeviceDownloadResult.NeedsPermission ->
                    "Allow phone space to save this download."
                is DeviceDownloadResult.Refused -> outcome.message
                null -> "Couldn't start this download — try again."
            }))
        }
    }

    /** Current play's recipe plan, wherever it was staged. */
    private fun currentRecipePlan(): RecipePlan? {
        val activeHandle = _ui.value.activeRendition?.playback?.streamId
        return _ui.value.bundle?.recipePlan
            ?: activeHandle?.let { store.peekRecipePlan(it) }
            ?: _ui.value.bundle?.renditions.orEmpty()
                .firstNotNullOfOrNull { rendition ->
                    rendition.playback.streamId?.let { store.peekRecipePlan(it) }
                }
    }

    /** Exclude list for next wave: earlier dead ids carried on
     *  the plan plus the failed winner only. Ready runner-ups
     *  stay eligible. */
    private fun currentWaveTriedIds(plan: RecipePlan? = currentRecipePlan()): List<String> =
        if (plan == null) emptyList()
        else RecipeWavePolicy.accumulateTried(
            plan.triedRecipeIds,
            // Only the failed winner is burned here. Ready
            // runner-ups in the batch never failed: excluding
            // the whole batch threw away playable copies.
            listOf(plan.mintedRecipeId),
        )

    /** Auto wave on give-up? No plan staged = unknown truth, probe
     *  (the old more-recipes refresh); a plan saying has_more=false
     *  or total reached = truly no more, card stays, no fetch. */
    private fun shouldAutoWaveFetch(): Boolean {
        val plan = currentRecipePlan()
            ?: return moreRecipeRounds < RecipeWavePolicy.MAX_WAVE_FETCHES
        return RecipeWavePolicy.shouldAutoWave(
            plan.hasMoreRecipes, plan.totalRecipes,
            currentWaveTriedIds(plan), moreRecipeRounds,
        )
    }

    fun retryCurrentCandidates(autoWave: Boolean = false) {
        // Disarm until the retry reload actually lands: the
        // recipe refresh race below is not a load, and the old
        // copy advancing through it must not fire a competing
        // watchdog wave. Fallback requestLoad paths re-arm.
        noFrameWatchdogArmed = false
        noFrameAdvancingSinceMs = 0L
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "action retry autoWave=$autoWave",
            "positionMs=${controller?.currentPosition ?: -1L} durationMs=${controller?.duration ?: -1L}",
            title = _ui.value.pendingTitle,
        )
        // 3926: Retry on a downloaded copy reloads THAT copy. The
        // recipe-refresh below replaced it with a network stream, so
        // airplane-mode Retry could only fail ("Can't play this copy").
        // Lane P4: bank the retry position BEFORE
        // firstFrameRendered clears anywhere below — after the
        // clear the display clock freezes at own-start and the
        // live place (seek offset / restart) is lost.
        val seekIntentMs = stagedSeekTargetMs
            ?: pendingSeekTargetMs.takeIf { it > 0L }
            ?: preFrameSeekMs
        val retryPositionMs = retryBankPositionMs(seekIntentMs, switchPositionMs())
        bankRetryPosition(retryPositionMs)
        if (isDownloadedLocalNow()) {
            if (autoWave) {
                // Local error: one honest card, no wave, no reload loop.
                autoWaveJob?.cancel(); autoWaveJob = null
                _ui.update {
                    it.copy(
                        deadlineGiveUp = true, autoWavePending = false,
                        isOffline = false, tracksKnown = true,
                    )
                }
                return
            }
            store.clearGaveUp()
            _ui.update { it.copy(deadlineGiveUp = false, autoWavePending = false, isOffline = false, connectionError = null) }
            noFrameWatchdogArmed = true
            sawReadyThisLoad = false
            store.requestLoad(
                title = _ui.value.pendingTitle ?: Brand.name,
                resumePositionMs = retryPositionMs,
                retryActive = true,
                freshAttempt = true,
            )
            return
        }
        cancelStagedSwitch()
        armQualityChoices()
        // PL-14: a manual Retry takes over from the pending automatic
        // one — the two must never double-fire the same load. Same
        // for a pending auto-wave: only its own fire keeps it.
        rateLimitRetryJob?.cancel()
        rateLimitRetryJob = null
        if (!autoWave) {
            autoWaveJob?.cancel()
            autoWaveJob = null
        }
        val title = _ui.value.activeRendition?.viewerLabel() ?: Brand.name
        store.clearGaveUp()
        // Salaar (2026-11-13): same clock rule as [loadNow] — the retry's
        // clock arms when Media3 holds the retried URL, not at the tap.
        loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
        startAttemptAtMs = null
        startClockPending = true
        renderedFirstFrameThisAttempt = false
        _ui.update { it.copy(firstFrameRendered = false) }
        renderedFirstFrameAtMs = null
        playedReportHandle = null // a new attempt may play a handle that already failed
        // Session 155: a retry is a new attempt — the old start error must
        // not ride into this attempt's give-up report.
        store.clearStartError()
        // P-3: same reset as the stage clock — the notice's elapsed line
        // counts from the new request, not the attempt being retried.
        _ui.update { it.copy(deadlineGiveUp = false, autoWavePending = false, startElapsedMs = 0, startRequestElapsedMs = 0) }
        // retryPositionMs banked above, before the frame clear.
        // 3892 server-side fix: Retry refreshes recipe plan from
        // server (unlimited ranked future hosts, no APK update),
        // bypassing episode cache. Fallback old retry if no scope.
        // 3902: postId alone is enough — a movie has no S/E, and the
        // old season/episode gate sent every movie retry back to the
        // same dead candidates with no more-recipes refresh at all.
        val scope = currentScopeForCarry()
        val postId = scope?.postId?.takeIf { it > 0 }
            ?: store.bundle.value?.target?.id?.takeIf { it > 0 }
            ?: _ui.value.bundle?.target?.id?.takeIf { it > 0 }
        // Published S/E only counts for a series scope — a movie
        // after a series in this VM must not inherit its episode.
        val season = scope?.season?.takeIf { it > 0 }
            ?: _ui.value.currentSeason.takeIf { _ui.value.isSeriesScope } ?: 0
        val episode = scope?.episode?.takeIf { it > 0 }
            ?: _ui.value.currentEpisode.takeIf { _ui.value.isSeriesScope } ?: 0
        // Wave exclude: auto wave always excludes every tried id.
        // Manual Retry does too while more copies exist; when the
        // server already said has_more=false a manual tap re-asks
        // fresh (same batch may have recovered) instead of asking
        // for a next batch that does not exist.
        val wavePlan = currentRecipePlan()
        val waveTried = currentWaveTriedIds(wavePlan)
        val waveExcludeIds = if (autoWave || wavePlan == null ||
            RecipeWavePolicy.shouldFetchNextWave(
                wavePlan.hasMoreRecipes, wavePlan.totalRecipes, waveTried, 0,
            )
        ) waveTried else emptyList()
        if (postId != null && season > 0 && episode > 0) {
            episodeLinkCache.remove(EpisodeLinkCache.key(postId, season, episode))
            if (preparedNextEpisode?.season == season &&
                preparedNextEpisode?.episode == episode
            ) preparedNextEpisode = null
            val resolveToken = ++episodeResolveToken
            viewModelScope.launch {
                // Retry already cleared the give-up row: a throw
                // here left black with no error and no Retry.
                // Fall back to reloading current candidates.
                val opened = try {
                    openNextEpisode(
                        season, episode, postId,
                        startOverrideMs = retryPositionMs,
                        exactOnly = true,
                        waveExcludeIds = waveExcludeIds,
                        resolveToken = resolveToken,
                    )
                } catch (ex: kotlinx.coroutines.CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    false
                }
                if (!opened) {
                    noFrameWatchdogArmed = true; sawReadyThisLoad = false; store.requestLoad(title = title, resumePositionMs = retryPositionMs, retryActive = true, freshAttempt = true)
                }
            }
        } else if (postId != null) {
            viewModelScope.launch {
                val refreshed = try {
                    refreshMovieRecipes(postId, retryPositionMs, title, waveExcludeIds)
                } catch (ex: kotlinx.coroutines.CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    false
                }
                if (!refreshed) {
                    noFrameWatchdogArmed = true; sawReadyThisLoad = false; store.requestLoad(title = title, resumePositionMs = retryPositionMs, retryActive = true, freshAttempt = true)
                }
            }
        } else {
            noFrameWatchdogArmed = true; sawReadyThisLoad = false; store.requestLoad(title = title, resumePositionMs = retryPositionMs, retryActive = true, freshAttempt = true)
        }
    }

    /**
     * 3902: movie more-recipes refresh from postId alone. Re-asks the
     * server for this movie's play answer (fresh ranked recipes),
     * races a non-empty plan, and only then falls back to the
     * candidate winner. False = nothing fresh could play; the caller
     * reloads the current candidates exactly as before. Position,
     * scope, ladder and manual band all carry.
     */
    private suspend fun refreshMovieRecipes(
        postId: Int,
        positionMs: Long,
        title: String,
        waveExcludeIds: List<String> = emptyList(),
    ): Boolean {
        // Generation P1: refresh staging stamps fetch start.
        val generationAtStart = CacheGeneration.current
        val scope = currentScopeForCarry()
        val activeHandle = _ui.value.activeRendition?.playback?.streamId
        val currentPlan = _ui.value.bundle?.recipePlan
            ?: activeHandle?.let { store.peekRecipePlan(it) }
        val detail = runCatching { catalogRepository.getPostDetail(postId) }.getOrNull()
        val releaseId = pickMovieRefreshReleaseId(
            currentReleaseId = currentPlan?.releaseId,
            activeHandle = activeHandle,
            qualityBand = _ui.value.qualityBand,
            candidates = detail?.releases.orEmpty().map { release ->
                MovieReleaseCandidate(
                    id = release.id,
                    season = release.seasonNumber,
                    episode = release.episodeNumber,
                    resolution = release.resolution,
                    handles = release.sources.mapNotNull { it.streamId },
                )
            },
        ) ?: return false
        // Wave fetch: excluding every tried id makes this answer the
        // NEXT ranked batch, not wave 1 again. Empty exclude = manual
        // fresh re-ask after has_more=false.
        suspend fun fetchWave(excludeIds: List<String>) = runCatching {
            withTimeoutOrNull(15_000L) {
                catalogRepository.playV2(
                    releaseId,
                    legacyReleaseId = (scope?.workId ?: 0L) <= 0L,
                    // Locked band truth: refresh asks for the band
                    // actually playing, never the server default.
                    quality = manualVideoBand ?: _ui.value.qualityBand,
                    excludeRecipeIds = excludeIds,
                    batchLimit = RecipeWavePolicy.batchLimit(panelRaceHosts),
                )
            }
        }.getOrNull()
        val result = fetchWave(waveExcludeIds) ?: return false
        val manualBand = manualVideoBand
            ?: _ui.value.qualityBand.takeIf { !_ui.value.qualityAuto }
        val plan = result.recipePlan()?.let { fetched ->
            val based = fetched.copy(
                triedRecipeIds = waveExcludeIds,
                subtitleLanguage = manualSubtitleLanguage
                    ?: _ui.value.preferredSubtitleLanguage,
                // Selected audio (e.g. Hindi) rides every same-band
                // wave hop: a wave copy in another language is not
                // a rescue, however fast it mints.
                audioLanguages = manualAudioLanguage
                    ?.let { listOf(it) }
                    ?: fetched.audioLanguages.orEmpty(),
            )
            if (manualBand != null) based.copy(band = manualBand) else based
        }
        if (shouldRaceRecipePlan(plan)) {
            val racePlan = plan!!
            val runner = recipeRunner()
            // Mint all-failed on this wave -> next wave at once,
            // silently, until a mint wins or truly no more.
            val outcome = raceRecipeWaves(
                initialPlan = racePlan,
                runner = runner,
                autoRace = manualBand == null && _ui.value.qualityAuto,
                autoMaxHeight = autoRaceMaxHeight(),
                fetchNextWave = { excludeIds ->
                    fetchWave(excludeIds)?.recipePlan()?.let { next ->
                        val stamped = next.copy(
                            subtitleLanguage = manualSubtitleLanguage
                                ?: _ui.value.preferredSubtitleLanguage,
                            audioLanguages = manualAudioLanguage
                                ?.let { listOf(it) }
                                ?: next.audioLanguages.orEmpty(),
                        )
                        if (manualBand != null) stamped.copy(band = manualBand) else stamped
                    }
                },
            )
            val attempt = outcome.attempt
            val finalPlan = outcome.plan
            if (attempt is RecipeRunner.MintAttempt.Minted) {
                val minted = attempt.minted
                // Exact wave hop: same category only, never silent
                // lower. Smooth: lower plays under cap, above-cap
                // rejected. Reject = fall through to give-up/next.
                if (manualBand != null && minted.band != null &&
                    (if (qualityMode == QualityMode.SMOOTH) {
                        !smoothMintWithinCap(minted.band, manualBand)
                    } else {
                        !ManualQualityFallbackPolicy.sameCategory(minted.band, manualBand)
                    })
                ) return false
                val key = store.stageDirectUrl(minted.fileUrl)
                store.stageHeaders(key, minted.headers)
                store.stageRangeSupported(key, minted.rangeSupported)
                store.stageCoverage(key, result.coverage)
                store.stageSegments(key, result.segments)
                store.stageRecipePlan(
                    key,
                    finalPlan.copy(mintedRecipeId = minted.recipe.recipeId),
                    generation = generationAtStart,
                )
                carryScopeTo(listOf(key), scope)
                store.peekTitleMeta(activeHandle)?.let { store.stageTitleMeta(key, it) }
                ladderPlan?.takeIf { it.rungs.isNotEmpty() }?.let { ladder ->
                    store.stageAutoLadder(
                        key,
                        remapRungsToDirectKey(
                            ladder.rungs,
                            activeHandle.orEmpty(),
                            key,
                        ),
                        startBand = if (manualBand != null &&
                            qualityMode == QualityMode.SMOOTH
                        ) {
                            manualBand
                        } else {
                            minted.band ?: ladder.startBand
                        },
                        auto = ladder.auto,
                        explicitStart = manualBand != null,
                        resolvedStart = true,
                        autoBand = if (ladder.auto) minted.band ?: ladder.autoBand else null,
                        lockedWinner = ladder.auto && manualBand == null && minted.band != null,
                        generation = generationAtStart,
                    )
                }
                store.stagePendingPlayedReport(
                    key, finalPlan, minted.recipe, mintedBand = minted.band,
                    generation = generationAtStart,
                )
                startStreamHandle(
                    key,
                    _ui.value.pendingTitle ?: title,
                    startOverrideMs = positionMs.takeIf { it > 0 },
                )
                return true
            }
            // Every wave all-failed / truly no more: final plan
            // (tried ids + has_more) stages so give-up knows the
            // truth and does not re-ask for a dead batch.
            activeHandle?.let { store.stageRecipePlan(it, finalPlan, generation = generationAtStart) }
            return false
        }
        // No plan: fresh candidate winner is the refresh.
        val winner = result.bundle.renditions.firstOrNull() ?: return false
        val winnerHandle = winner.streamId?.takeIf { it.isNotBlank() } ?: return false
        if (winnerHandle == activeHandle) return false
        val backups = result.bundle.renditions.drop(1).mapNotNull { it.streamId }
        store.stageFailover(winnerHandle, backups, generation = generationAtStart)
        // Winner + backups keep their own identity headers; this
        // path previously staged none and loads went raw.
        result.bundle.renditions.forEach { rendition ->
            val handle = rendition.streamId?.takeIf { it.isNotBlank() }
            val headers = rendition.headers
            if (handle != null && headers.isNotEmpty()) {
                store.stageHeaders(handle, headers)
            }
        }
        carryScopeTo(listOf(winnerHandle) + backups, scope)
        store.peekTitleMeta(activeHandle)?.let { meta ->
            store.stageTitleMeta(winnerHandle, meta)
            backups.forEach { store.stageTitleMeta(it, meta) }
        }
        bankSwitchPosition(winnerHandle, positionMs)
        startStreamHandle(
            winnerHandle,
            _ui.value.pendingTitle ?: title,
            startOverrideMs = positionMs.takeIf { it > 0 },
        )
        return true
    }

    /**
     * Manual failover (§5 P5, the 8 s action): jump to the next print now instead of
     * waiting for the staged failover to exhaust the one being tried. The next print's own
     * runner-ups are staged under it first, and its work scope is carried over, exactly
     * as a quality switch does — so resume points and binge context survive the hop.
     * A no-op when [PlayerUiState.canTryAnotherPrint] is false; the button is never
     * offered then, so this is a guard, not a path the viewer can reach.
     */
    fun tryNextPrint() {
        val seekIntentMs = stagedSeekTargetMs
            ?: pendingSeekTargetMs.takeIf { it > 0L }
        cancelStagedSwitch()
        val handle = _ui.value.nextPrintHandle ?: return
        val active = _ui.value.activeRendition
        val title = _ui.value.pendingTitle ?: active?.viewerLabel() ?: Brand.name
        // Screenshot pass 4 (1 Dec 2026): see switchPositionMs — the
        // controller alone reports 0 on a stalled load.
        val positionMs = seekIntentMs ?: switchPositionMs()
        val next = _ui.value.bundle?.renditions?.firstOrNull { it.playback.streamId == handle }
        val backups = (next?.playback?.backupStreamIds
            ?: active?.playback?.backupStreamIds.orEmpty())
            .filter { it != handle }
        store.stageFailover(handle, backups, generation = playingGeneration)
        store.peekWorkRef(active?.playback?.streamId)?.let { scope ->
            store.stageWorkRef(handle, scope)
            backups.forEach { store.stageWorkRef(it, scope) }
        }
        store.peekTitleMeta(active?.playback?.streamId)?.let { meta ->
            store.stageTitleMeta(handle, meta)
            backups.forEach { store.stageTitleMeta(it, meta) }
        }
        bankSwitchPosition(handle, positionMs)
        stampSeekTimingPath(SeekPath.PRINT_HOP, positionMs)
        startStreamHandle(handle, title, startOverrideMs = positionMs.takeIf { it > 0 })
    }

    /**
     * Hate-audit H12: manual source switch. The print sheet's rows are
     * tappable now — tapping a rendition loads it now, at the current
     * position, instead of waiting for the staged failover. The same
     * staging as [tryNextPrint]: the new print's runner-ups and the work
     * scope carry over, so resume points and binge context survive the
     * hop. A tap on the print already playing just closes the sheet.
     */
    fun switchRendition(rendition: PlaybackRendition) {
        cancelStagedSwitch()
        val active = _ui.value.activeRendition
        // The handle is nullable by design (PlayBundle: a rank can carry
        // no address of ours at all) — a tap on such a rendition loads
        // nothing, so it is a no-op and the sheet stays open for another
        // pick, instead of crashing the compile's non-null contract.
        val handle = rendition.playback.streamId ?: return
        if (handle == active?.playback?.streamId) {
            hidePrintSheet()
            return
        }
        val title = _ui.value.pendingTitle ?: active?.viewerLabel() ?: Brand.name
        // Screenshot pass 4 (1 Dec 2026): see switchPositionMs — the
        // controller alone reports 0 on a stalled load.
        val positionMs = switchPositionMs()
        val backups = rendition.playback.backupStreamIds.filter { it != handle }
        store.stageFailover(handle, backups, generation = playingGeneration)
        store.peekWorkRef(active?.playback?.streamId)?.let { scope ->
            store.stageWorkRef(handle, scope)
            backups.forEach { store.stageWorkRef(it, scope) }
        }
        store.peekTitleMeta(active?.playback?.streamId)?.let { meta ->
            store.stageTitleMeta(handle, meta)
            backups.forEach { store.stageTitleMeta(it, meta) }
        }
        bankSwitchPosition(handle, positionMs)
        hidePrintSheet()
        startStreamHandle(handle, title, startOverrideMs = positionMs.takeIf { it > 0 })
    }

    /**
     * The viewer dismissed the 30 s give-up card: keep waiting, with a fresh thirty
     * seconds. A dismiss is not a fix — if the copy is truly dead the card comes back —
     * but a viewer who is still willing to wait should not be nagged every tick.
     */
    fun dismissDeadlineGiveUp() {
        // Lane P4: bank the place BEFORE clearing the frame flag,
        // or the frozen clock falls back to own-start.
        bankRetryPosition(
            retryBankPositionMs(
                stagedSeekTargetMs ?: pendingSeekTargetMs.takeIf { it > 0L } ?: preFrameSeekMs,
                switchPositionMs(),
            ),
        )
        // Salaar (2026-11-13): same clock rule as [loadNow] — the fresh
        // thirty seconds arm when Media3 holds a URL, not at the dismiss.
        loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
        startAttemptAtMs = null
        startClockPending = true
        renderedFirstFrameThisAttempt = false
        _ui.update { it.copy(firstFrameRendered = false) }
        renderedFirstFrameAtMs = null
        playedReportHandle = null // a new attempt may play a handle that already failed
        // P-3: same reset as the stage clock — the notice's elapsed line
        // counts from the new request, not the attempt being dismissed.
        _ui.update { it.copy(deadlineGiveUp = false, startElapsedMs = 0, startRequestElapsedMs = 0) }
    }

    /** Same-file pack navigation: retarget identity, preserve rendition/manual quality. */
    private fun openPackEpisode(season: Int, episode: Int, positionMs: Long) {
        // Pack seek is an episode open (leak fix): it bypassed
        // openNextEpisode's premium lock, so a free viewer in a
        // season pack crossed E3 -> E4 inside one file. A
        // downloaded pack is the viewer's own file and stays open.
        val isCurrent = season == _ui.value.currentSeason &&
            episode == _ui.value.currentEpisode
        if (!isCurrent && !isDownloadedLocalNow()) {
            val postId = store.bundle.value?.target?.id?.takeIf { it > 0 }
                ?: store.currentSyncScope()?.postId ?: 0
            if (premiumEpisodeLocked(postId, season, episode)) {
                premiumNextBlocked = true
                viewModelScope.launch {
                    _events.emit(PlayerEvent.Message(
                        premiumEpisodeMessage(season, episode)))
                }
                return
            }
        }
        rememberResume()
        if (!store.retargetBundleEpisode(season, episode)) return
        val scope = store.currentSyncScope()
        activeResumeIdentity = resumeIdentity(scope, season, episode)
        activeResumeMapKey = activeResumeKey?.let { resumeMapKey(it, scope, season, episode) }
        resumeGuardMs = positionMs.coerceAtLeast(0L)
        lastPlayingPositionMs = positionMs.coerceAtLeast(0L)
        pendingSeekTargetMs = 0L
        pendingSeekSinceMs = 0L
        _ui.update {
            it.copy(
                currentSeason = season,
                currentEpisode = episode,
                isSeriesScope = true,
                hasNextEpisode = null,
                endedHasNextEpisode = false,
            )
        }
        seekTo(positionMs, immediate = true, internalPackSeek = true)
        controller?.play()
        store.bundle.value?.let { prepareBingePrefetch(it) }
    }

    fun requestPreviousEpisode() {
        val resolveToken = ++episodeResolveToken
        // Lane C2: panel prewarm_next_enabled gates prewarming only,
        // never a manual Prev tap (that was a silent dead button).
        if (_ui.value.isLive || stagedLiveChannel) return
        clearAutoplayCountdown()
        val bundle = store.bundle.value ?: run {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Previous episode is not ready yet. Try again in a moment."))
            }
            return
        }
        val target = bundle.target
        val scope = store.currentSyncScope()
        val inSeason = PlayerAuditPolicy.previousEpisodeTarget(
            target.season, target.episode,
            _ui.value.currentSeason, _ui.value.currentEpisode,
            scope?.season ?: 0, scope?.episode ?: 0,
        )
        if (inSeason == null) {
            // 3685 season boundary: S2E1 Prev is S1's last episode, which
            // only the detail knows (guide total / option scopes).
            val curSeason = listOf(target.season, _ui.value.currentSeason, scope?.season ?: 0)
                .firstOrNull { it > 1 }
            val curEpisode = listOf(target.episode, _ui.value.currentEpisode, scope?.episode ?: 0)
                .firstOrNull { it > 0 }
            val postId = target.id.takeIf { it > 0 } ?: scope?.postId?.takeIf { it > 0 }
            if (curSeason == null || curEpisode != 1 || postId == null) {
                viewModelScope.launch { _events.emit(PlayerEvent.Message("No previous episode")) }
                return
            }
            if (prevBoundaryLookupInFlight) return
            prevBoundaryLookupInFlight = true
            viewModelScope.launch {
              try {
                val detail = runCatching { catalogRepository.getPostDetail(postId) }.getOrNull()
                val last = detail?.let {
                    PlayerAuditPolicy.lastEpisodeOfSeason(
                        curSeason - 1,
                        it.episodeGuide.map { g -> g.season to g.episodeCount },
                        it.optionGroups.map { g ->
                            g.season?.filter { ch -> ch.isDigit() }?.toIntOrNull() to
                                g.episode?.filter { ch -> ch.isDigit() }?.toIntOrNull()
                        },
                    )
                }
                if (last == null ||
                    !openNextEpisode(curSeason - 1, last, postId, startOverrideMs = 0L, exactOnly = true, resolveToken = resolveToken)
                ) {
                    _events.emit(PlayerEvent.Message("No previous episode"))
                }
              } finally {
                prevBoundaryLookupInFlight = false
              }
            }
            return
        }
        val (season, prev) = inSeason
        val packAction = EpisodeProgression.computePreviousInFile(
            bundle, store.activeRendition(), store.learnedOffsets,
            seasonOverride = season, currentEpisodeOverride = prev + 1,
        )
        if (packAction != null) {
            openPackEpisode(season, prev, packAction.positionMs)
            return
        }
        viewModelScope.launch {
            // 3669 Prev E2->E1 "Can't play": an explicit Prev is a
            // request to watch that episode, not to resume wherever it
            // was abandoned — its stale resume (near-end / unseekable
            // print) armed a guard seek the E1 print could not land
            // and the load hopped to give-up. Prev starts at 0, which
            // also clears the guard in both layers.
            val fallbackPostId = target.id.takeIf { it > 0 } ?: scope?.postId?.takeIf { it > 0 }
            // 3892 Prev gap: E7 -> E6 missing -> E5, label skipped.
            for (candidate in PlayerAuditPolicy.prevProbeEpisodes(prev + 1)) {
                if (openNextEpisode(season, candidate, fallbackPostId, startOverrideMs = 0L, exactOnly = true, resolveToken = resolveToken)) {
                    if (candidate < prev) {
                        _events.emit(PlayerEvent.Message("E${prev} unavailable — playing E$candidate"))
                    }
                    return@launch
                }
            }
            _events.emit(PlayerEvent.PlayNextEpisode(workKey = target.workKey, postId = fallbackPostId, season = season, episode = prev))
        }
    }

    /** Manual "next episode" button — same event path as auto-advance at media end. */
    fun requestNextEpisode() {
        // Natural break ask beside the transition; the next
        // episode never waits on it (no pre-roll delay).
        askNaturalBreakAd(nextEpisode = true)
        val resolveToken = ++episodeResolveToken
        if (_ui.value.isLive || stagedLiveChannel) return
        // A manual Next while the countdown is running replaces it: the viewer
        // already chose, so the held advance is dropped, never fired twice.
        clearAutoplayCountdown()
        _ui.update { it.copy(endedHasNextEpisode = false) }
        if (_ui.value.hasNextEpisode == false) {
            viewModelScope.launch { _events.emit(PlayerEvent.Message("No next episode")) }
            return
        }
        val bundle = store.bundle.value
        val target = bundle?.target
        // Route launches can carry 0/0 on the bundle while UI/scope
        // know S:E (same truth Prev already uses).
        val scopeForNext = store.currentSyncScope()
        val knownSeason = listOf(target?.season ?: 0, _ui.value.currentSeason, scopeForNext?.season ?: 0)
            .firstOrNull { it > 0 } ?: 0
        val knownEpisode = listOf(target?.episode ?: 0, _ui.value.currentEpisode, scopeForNext?.episode ?: 0)
            .firstOrNull { it > 0 } ?: 0
        if (target == null || (knownEpisode <= 0 && knownSeason <= 0)) {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Next episode is not ready yet. Try again in a moment."))
            }
            return
        }
        // 3685: prepared successor may cross the season boundary
        // (last ep -> next season E1); it is the truth when present.
        val preparedTarget = preparedNextEpisode
        // Episode known, season not yet: season 1 is the honest
        // default (same as Prev), never a season-0 lookup.
        val season = preparedTarget?.season ?: knownSeason.takeIf { it > 0 } ?: 1
        val nextEpisode = preparedTarget?.episode ?: (knownEpisode.coerceAtLeast(1)) + 1
        // Pack: known in-file offset seeks here, never online re-resolve.
        val packAction = if (preparedTarget != null && preparedTarget.season != knownSeason) {
            null // season-boundary successor is another file, never an in-file seek
        } else {
            bundle?.let {
                EpisodeProgression.computeNext(it, store.activeRendition(), store.learnedOffsets, _ui.value.positionMs, _ui.value.durationMs)
            }
        }
        if (packAction is NextEpisodeAction.InFileSeek &&
            (packAction.fromLearned || store.activeRendition()?.coverage?.episodes?.any { it.number == nextEpisode && it.offsetSeconds != null } == true)
        ) {
            val nextResume = activeResumeKey?.let { key ->
                resumeByTarget[resumeMapKey(key, scopeForNext, season, nextEpisode)]
            } ?: 0L
            openPackEpisode(
                season, nextEpisode,
                EpisodeProgression.packNextStartMs(
                    packAction.positionMs, nextResume,
                ),
            )
            return
        }
        viewModelScope.launch {
            val fallbackPostId = target.id.takeIf { it > 0 } ?: scopeForNext?.postId?.takeIf { it > 0 }
            // Skip notice fires in openNextEpisode once the real
            // successor is known — never before, never twice.
            premiumNextBlocked = false
            if (openNextEpisode(season, nextEpisode, fallbackPostId, allowSeasonBoundary = true, resolveToken = resolveToken)) return@launch
            if (premiumNextBlocked) return@launch
            _events.emit(
                PlayerEvent.PlayNextEpisode(
                    workKey = target.workKey,
                    postId = fallbackPostId,
                    season = season,
                    episode = nextEpisode,
                ),
            )
        }
    }

    /**
     * Whether the END that just happened leads anywhere. A packed file's in-file successor
     * counts, so the advance is never offered before a dead end.
     */
    private fun hasSuccessorAtEnd(state: PlayerUiState): Boolean {
        val bundle = store.bundle.value ?: return false
        return when (
            EpisodeProgression.computeNext(
                bundle = bundle,
                rendition = store.activeRendition(),
                learned = store.learnedOffsets,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
            )
        ) {
            is NextEpisodeAction.InFileSeek,
            is NextEpisodeAction.NextBundleRequest,
            is NextEpisodeAction.CalibrationNeeded,
            -> true
            else -> false
        }
    }

    // ── Smart binge pre-caching ──────────────────────────────────────────────────

    /**
     * Start looking up the next episode's handle while the current one is still playing, so
     * the policy has something to ask for at the threshold instead of discovering at 85% that
     * nobody ever resolved the successor.
     *
     * The episode context comes from the bundle when the server supplied one, and from the
     * scope the detail screen staged otherwise — a route launch carries one opaque handle,
     * so without that stamp there would be no post id to look a successor's ladder up by.
     *
     * Skipped when the next episode lives in THIS file (a packed season whose offset the
     * server or the learned ledger already knows): there is no second address to warm, and
     * the in-file advance the service performs on END is the whole feature there.
     */
    /**
     * b3745: cache the episode now playing under its ACTIVE streamId/band
     * (pack and manual-switch paths included) so Prev back is instant and
     * opens the same copy. No-op without scope/plan.
     */
    private fun cacheCurrentEpisodeFromPlan(preferredStreamId: String? = null) {
        val plan = ladderPlan?.takeIf { it.rungs.isNotEmpty() } ?: return
        val bundle = store.bundle.value ?: return
        val scope = store.currentSyncScope()
        val season = bundle.target.season.takeIf { it > 0 } ?: scope?.season ?: 0
        val episode = bundle.target.episode.takeIf { it > 0 } ?: scope?.episode ?: 0
        val postId = bundle.target.id.takeIf { it > 0 } ?: scope?.postId ?: 0
        if (postId <= 0 || episode <= 0) return
        val activeId = preferredStreamId ?: _ui.value.activeRendition?.playback?.streamId
        val rung = plan.rungs.firstOrNull { it.streamId == activeId }
            ?: plan.rungs.firstOrNull { it.band == plan.startBand }
            ?: plan.rungs.first()
        episodeCachePostId = postId
        // Prev identity: cache the exact recipe plan now playing, not
        // only its handle/rungs, so going back reopens the same copy.
        val activeRecipePlan = bundle.recipePlan
            ?: activeId?.let { store.peekRecipePlan(it) }
            ?: store.peekRecipePlan(rung.streamId)
        episodeLinkCache.put(
            EpisodeLinkCache.key(postId, season, episode),
            PreparedNextEpisode(
                season = season, episode = episode,
                handle = rung.streamId,
                title = _ui.value.pendingTitle ?: "",
                backupHandles = rung.backupHandles,
                rungs = plan.rungs, startBand = rung.band,
                auto = plan.auto, resolved = true,
                releaseId = activeRecipePlan?.releaseId?.toInt(),
                recipePlan = activeRecipePlan,
                generation = playingGeneration,
            ),
            SystemClock.elapsedRealtime(),
            generation = playingGeneration,
        )
    }

    private fun prepareBingePrefetch(bundle: PlaybackBundle) {
        if (!isActiveOwner()) return
        // Lane C2: panel prewarm_next_enabled gates this prewarming
        // (its name), never a manual Prev/Next tap. With prewarm
        // off, hasNext stays unknown and Next still shows tappable;
        // the tap resolves on demand.
        if (!panelPrewarmNext) return
        val target = bundle.target
        val rendition = store.activeRendition() ?: bundle.renditions.firstOrNull()
        // 3902: scope through any handle / bundle target, not only the
        // active handle — a quality reload must still plan Next.
        val scope = currentScopeForCarry()
        val episode = target.episode.takeIf { it > 0 } ?: scope?.episode?.takeIf { it > 0 }
            ?: _ui.value.currentEpisode.takeIf { _ui.value.isSeriesScope } ?: 0
        val season = target.season.takeIf { it > 0 } ?: scope?.season?.takeIf { it > 0 }
            ?: _ui.value.currentSeason.takeIf { _ui.value.isSeriesScope } ?: 0
        val postId = target.id.takeIf { it > 0 } ?: scope?.postId ?: 0
        val isSeries = EpisodeProgression.seriesLikeWorkType(target.workType ?: scope?.workType) ||
            episode > 0
        if (!isSeries || postId <= 0 || episode <= 0 || rendition == null) {
            // 3902: unplannable is a truthful no-next, never checking
            // forever in the queue — unless a Next is already proven.
            if (preparedNextEpisode == null) {
                _ui.update {
                    it.copy(
                        hasNextEpisode = false,
                        nextEpisodeTitle = null,
                        nextEpisodeSeason = null,
                        nextEpisodeEpisode = null,
                        nextEpisodePosterUrl = null,
                    )
                }
            }
            return
        }
        // Locked successor: name it so the Next button answers
        // with the premium message, but never look it up or
        // prefetch its bytes for a free viewer.
        if (!isDownloadedLocalNow() &&
            premiumEpisodeLocked(postId, season, episode + 1)) {
            _ui.update {
                it.copy(
                    nextEpisodeTitle = it.pendingTitle,
                    nextEpisodeSeason = season,
                    nextEpisodeEpisode = episode + 1,
                    hasNextEpisode = true,
                )
            }
            return
        }
        if (nextEpisodeIsInThisFile(bundle, rendition)) {
            // b3745 pack cache: Prev back into the pack must hit cache too.
            cacheCurrentEpisodeFromPlan()
            _ui.update {
                it.copy(
                    nextEpisodeTitle = it.pendingTitle,
                    nextEpisodeSeason = season,
                    nextEpisodeEpisode = episode + 1,
                    hasNextEpisode = true,
                )
            }
            return
        }
        // b3745 local/live preload guard: a downloaded file / live channel
        // has no next-episode network preload to warm. (In-file pack
        // above still names its Next.) 3902: truthful no-next, not
        // checking forever, when nothing is already prepared.
        if (rendition.playback.streamId == "local" || _ui.value.isLive || stagedLiveChannel) {
            if (preparedNextEpisode == null) {
                _ui.update { it.copy(hasNextEpisode = false) }
            }
            return
        }
        val nextEpisode = episode + 1
        // Cache the episode now playing (its locked link/quality)
        // so Prev back to it is instant, and background-validate
        // stale neighbour entries without blocking anything.
        episodeCachePostId = postId
        cacheCurrentEpisodeFromPlan()
        validateCachedNeighbours(postId, season, episode)
        // b3745 season-boundary Prev cache: S2E1 Prev (S1 last) warmed in
        // background so the tap is instant, not a detail lookup.
        if (episode == 1 && season > 1) {
            viewModelScope.launch {
                val detail = runCatching { catalogRepository.getPostDetail(postId) }.getOrNull()
                    ?: return@launch
                val last = PlayerAuditPolicy.lastEpisodeOfSeason(
                    season - 1,
                    detail.episodeGuide.map { it.season to it.episodeCount },
                    detail.optionGroups.map { g ->
                        g.season?.filter { it.isDigit() }?.toIntOrNull() to
                            g.episode?.filter { it.isDigit() }?.toIntOrNull()
                    },
                ) ?: return@launch
                val key = EpisodeLinkCache.key(postId, season - 1, last)
                if (episodeLinkCache.get(key) != null) return@launch
                lookupEpisodeExact(postId, season - 1, last).preparedOrNull()?.let { prev ->
                    episodeLinkCache.put(
                        key, prev, SystemClock.elapsedRealtime(),
                        generation = prev.generation,
                    )
                }
            }
        }
        val expectedKey = bingeBundleKey(bundle)
        bingeResolveJob?.cancel()
        bingeResolveJob = viewModelScope.launch {
            // Current first: neighbour race waits for healthy buffer.
            var waitedMs = 0L
            while (waitedMs < 120_000L && bingeBundleKey(store.bundle.value) == expectedKey) {
                val ui = _ui.value
                if (ui.isPlaying && ui.bufferedMs - ui.positionMs >= 15_000L) break
                delay(1_000L); waitedMs += 1_000L
            }
            if (bingeBundleKey(store.bundle.value) != expectedKey) return@launch
            val prepared = lookupNextEpisode(postId, season, nextEpisode)
            // A bundle switch while the lookup ran means this successor belongs to a
            // viewing the viewer already left; never arm it against the new episode.
            // 3902: a same-episode quality reload keeps the same key, so
            // its in-flight lookup still lands; the successor check is
            // the second stale guard (never arm same/earlier episode).
            if (bingeBundleKey(store.bundle.value) != expectedKey) return@launch
            if (prepared != null && !isPreparedSuccessor(
                    season, episode, prepared.season, prepared.episode,
                )
            ) {
                _ui.update { it.copy(hasNextEpisode = false, endedHasNextEpisode = false) }
                return@launch
            }
            if (prepared == null) {
                _ui.update { it.copy(hasNextEpisode = false, endedHasNextEpisode = false) }
                return@launch
            }
            // P0 arm guard: a lookup that started pre-flip and
            // lands after it arms nothing. hasNext stays unknown
            // (publish keeps it), so a Next tap resolves fresh
            // under the new generation instead of crowning the
            // pre-flip copy.
            if (prepared.generation != CacheGeneration.current ||
                CacheGeneration.purging.get()
            ) {
                publishNextEpisode()
                return@launch
            }
            nextEpisodeHandle = prepared.handle
            // Already-downloaded successor (30 Dec 2026): staging
            // it would make the service re-seed ~8 MiB the phone
            // already holds. An in-flight download still stages —
            // the service guard defers while it moves and seeds
            // only if it fails.
            if (preloadDownloadCover(
                    deviceDownloads.downloads.value, prepared.handle,
                ) != PreloadDownloadCover.READY
            ) {
                store.stageNextPreload(
                    prepared.handle, prepared.title, generation = prepared.generation,
                )
            }
            preparedNextEpisode = prepared
            episodeCachePostId = postId
            // Never downgrade: a rich played entry (plan+minted) beats a poor lookup.
            val bingeKey = EpisodeLinkCache.key(postId, prepared.season, prepared.episode)
            val existingRich = episodeLinkCache.get(bingeKey)
            if (existingRich?.minted == null && existingRich?.recipePlan == null) {
                episodeLinkCache.put(
                    bingeKey, prepared, SystemClock.elapsedRealtime(),
                    generation = prepared.generation,
                )
            } else if (existingRich != null) {
                preparedNextEpisode = existingRich
            }
            publishNextEpisode()
            // Neighbour left after right: previous instant too.
            if (episode > 1) {
                val prevKey = EpisodeLinkCache.key(postId, season, episode - 1)
                if (episodeLinkCache.get(prevKey) == null) {
                    lookupEpisodeExact(postId, season, episode - 1).preparedOrNull()?.let { prev ->
                        episodeLinkCache.put(
                            prevKey, prev, SystemClock.elapsedRealtime(),
                            generation = prev.generation,
                        )
                    }
                }
            }
        }
    }

    /** The successor's own ladder, reduced to what a hand-off needs. */
    private suspend fun lookupNextEpisode(
        postId: Int, season: Int, episode: Int, allowSeasonBoundary: Boolean = true,
    ): PreparedNextEpisode? {
        // 3892 + Lane C final: episode is first wanted (E6).
        // Missing/dead E6 -> probe on, Next lands first available.
        // Season boundary probes E1..E5 of the next season and one
        // season past it: a missing E1 or a whole missing season
        // never dead-ends. Bounded by nextProbeTargets.
        val targets = if (allowSeasonBoundary) {
            PlayerAuditPolicy.nextProbeTargets(season, episode)
        } else {
            PlayerAuditPolicy.nextProbeEpisodes(episode - 1).map { season to it }
        }
        for ((targetSeason, candidate) in targets) {
            val lookup = lookupEpisodeExact(postId, targetSeason, candidate)
            lookup.preparedOrNull()?.let { return it }
            // Probe past only a proven Missing. A Transient
            // answer stops here: the wanted episode may exist,
            // and landing on a later one skips it silently.
            if (!episodeProbeMayContinue(lookup.kind())) return null
        }
        // Team A: absolute numbering (Naruto S2 = E53..) defeats the
        // E1 boundary probe. The guide's first row of the wanted
        // season is the server-proved successor.
        if (allowSeasonBoundary) {
            val detail = runCatching { catalogRepository.getPostDetail(postId) }.getOrNull()
            val boundary = detail?.let {
                EpisodeGuideNextPolicy.boundaryNext(it.episodeGuide, season + 1)
            }
            if (boundary != null && boundary != (season to episode)) {
                lookupEpisodeExact(postId, boundary.first, boundary.second)
                    .preparedOrNull()?.let { return it }
            }
        }
        return null
    }

    private suspend fun lookupEpisodeExact(postId: Int, season: Int, episode: Int): EpisodeLookup {
        // Fetch-start stamp (P0): captured before the detail /
        // play fetch, so a flip mid-lookup makes the landed
        // identity stale-stamped and every arm/cache guard drops it.
        val generationAtStart = CacheGeneration.current
        // No detail answer is Transient, never Missing: the
        // episode was not proven absent, the fetch just failed.
        val detailResult = runCatching { catalogRepository.getPostDetail(postId) }
        detailResult.exceptionOrNull()?.let {
            if (it is CancellationException) throw it
        }
        val detail = detailResult.getOrNull() ?: return EpisodeLookup.Transient
        val gated = VipQualityGate.gate(
            QualityLadder.forNumberedScope(
                detail.optionGroups,
                season.takeIf { it > 0 },
                episode,
            ),
            premiumAccess,
            freeQualityCap,
        )
        // Episode language (30 Dec 2026): the successor copy must
        // carry the playing/preferred audio (or unknown), never a
        // known other language — AUTO resolved the highest rung
        // regardless, so Ep2 opened Japanese under a Hindi pick.
        val wantedAudio = manualAudioLanguage ?: _ui.value.preferredAudioLanguage
        val audioOptions = gated.options.filter { option ->
            episodeAudioMatches(
                wantedAudio,
                option.audioLanguages + option.audioTracks.mapNotNull { it.language ?: it.name },
            )
        }
        val ladder = gated.copy(options = audioOptions)
        val option = ladder.resolvedFor(LadderForScope.AUTO)
            ?: return lookupEpisodeByGuideUnit(detail, season, episode, generationAtStart)
        // Server answered, rung names no handle: dead/missing copy.
        val handle = option.streamId.takeIf { it.isNotBlank() } ?: return EpisodeLookup.Missing
        val rungs = ladder.options
            .filter { it.winnerHandlePlayable && it.band.isNotBlank() }
            .map {
                LadderRung(
                    band = it.band,
                    streamId = it.streamId,
                    backupHandles = it.backupHandles,
                    label = it.title,
                    // 2-button detail (Nov 2026): the in-player quality
                    // sheet shows the size when the server named one, and
                    // the format in plain words — the binge handoff's
                    // rungs carry them too, or a series episode reached
                    // through "Next" would show neither.
                    sizeBytes = it.sizeBytes,
                    isHls = optionProtocol(it)?.let { p -> p == "hls" },
                    subtitleTruth = it.subtitleTruth,
                    protocol = optionProtocol(it),
                    mimeType = optionMimeType(it),
                )
            }
        val title = detail.cleanTitle?.takeIf { it.isNotBlank() } ?: detail.title
        val releaseId = detail.releases
            .filter { it.seasonNumber == season && it.episodeNumber == episode }
            .firstOrNull { rel -> rel.sources.any { it.streamId == handle } }?.id
            ?: detail.releases.firstOrNull {
                it.seasonNumber == season && it.episodeNumber == episode
            }?.id
        return EpisodeLookup.Found(PreparedNextEpisode(
            season = season,
            episode = episode,
            handle = handle,
            title = title,
            backupHandles = option.backupHandles,
            rungs = rungs,
            startBand = option.band,
            auto = ladder.autoBand != null && option.band == ladder.autoBand,
            posterUrl = detail.posterUrl,
            year = detail.year,
            castNames = parseCastNames(detail.castNames),
            runtimeMinutes = detail.runtimeMinutes,
            releaseId = releaseId,
            legacyReleaseId = (store.currentSyncScope()?.workId ?: 0L) <= 0L,
            generation = generationAtStart,
            audioLanguages = option.audioLanguages +
                option.audioTracks.mapNotNull { it.language ?: it.name },
        ))
    }

    /**
     * Team A APK4480: option_groups missed this scope (live detail
     * S1E1 only) but episode_guide names its unit and /play serves
     * its recipes (Stranger E2 unit34532, Naruto E2 unit62000).
     * Build the successor from guide + play so Next, Prev, retry
     * and the More/Videos up-next card all see real data.
     */
    private suspend fun lookupEpisodeByGuideUnit(
        detail: com.raddstream.app.network.models.PostDetail,
        season: Int,
        episode: Int,
        generationAtStart: String?,
    ): EpisodeLookup {
        // Detail answered and names no unit for this episode:
        // proven Missing, Next may probe past it.
        val unitId = EpisodeGuideNextPolicy.unitFor(detail.episodeGuide, season, episode)
            ?: return EpisodeLookup.Missing
        val row = EpisodeGuideNextPolicy.rowFor(detail.episodeGuide, season, episode)
        if (!episodeAudioMatches(
                manualAudioLanguage ?: _ui.value.preferredAudioLanguage,
                row?.audioLanguages.orEmpty(),
            )
        ) return EpisodeLookup.Missing
        // Play fetch failed or timed out: no trustworthy
        // answer about this episode, so Transient, not Missing.
        val playResult = runCatching {
            withTimeoutOrNull(15_000L) {
                catalogRepository.playV2(unitId, legacyReleaseId = true)
            }
        }
        playResult.exceptionOrNull()?.let {
            if (it is CancellationException) throw it
        }
        val result = playResult.getOrNull() ?: return EpisodeLookup.Transient
        val plan = result.recipePlan()?.copy(
            subtitleLanguage = manualSubtitleLanguage
                ?: _ui.value.preferredSubtitleLanguage,
        )
        val recipes = plan?.ordered().orEmpty()
        val handle = result.bundle.renditions.firstOrNull()?.streamId
            ?.takeIf { it.isNotBlank() }
            ?: recipes.firstOrNull()?.copyId?.toString()
            // Play answered with nothing playable: Missing/dead.
            ?: return EpisodeLookup.Missing
        val backups = (result.bundle.renditions.drop(1).mapNotNull { it.streamId } +
            recipes.drop(1).mapNotNull { it.copyId?.toString() })
            .distinct().filter { it != handle }
        val bands = (row?.qualityOptions.orEmpty().filterNotNull() +
            listOfNotNull(result.band) +
            recipes.mapNotNull { it.band })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        // Guide/play shape truth rides every rung: bundle
        // rendition first, then plan/recipe word. Shapeless
        // rungs classified progressive at the bundle door.
        val guideRendition = result.bundle.renditions.firstOrNull()
        val guideProtocol = guideRendition?.protocol?.wire
            ?.takeIf { it != "unknown" }
            ?: plan?.protocol
            ?: recipes.firstOrNull()?.protocol
        val guideMime = guideRendition?.mimeType
        val rungs = bands.map { band ->
            LadderRung(
                band = band,
                streamId = handle,
                backupHandles = backups,
                label = band,
                isHls = guideProtocol?.let {
                        com.raddstream.app.network.models.WireRecipe
                            .normalizeProtocol(it) == "hls"
                    },
                // APK4643: guide/play copy truth, never dropped.
                subtitleTruth = row?.subtitleTruth
                    ?: recipes.firstOrNull()?.subtitleTruth,
                protocol = guideProtocol,
                mimeType = guideMime,
            )
        }
        val title = detail.cleanTitle?.takeIf { it.isNotBlank() } ?: detail.title
        return EpisodeLookup.Found(PreparedNextEpisode(
            season = season,
            episode = episode,
            handle = handle,
            title = title,
            backupHandles = backups,
            rungs = rungs,
            startBand = result.band ?: bands.firstOrNull(),
            auto = true,
            posterUrl = row?.stillUrl ?: detail.posterUrl,
            year = detail.year,
            castNames = parseCastNames(detail.castNames),
            runtimeMinutes = row?.runtimeMinutes ?: detail.runtimeMinutes,
            releaseId = unitId,
            legacyReleaseId = true,
            recipePlan = plan,
            generation = generationAtStart,
            audioLanguages = row?.audioLanguages.orEmpty(),
        ))
    }

    /** True when the successor's start position in this same file is already known. */
    private fun nextEpisodeIsInThisFile(bundle: PlaybackBundle, rendition: PlaybackRendition): Boolean {
        val coverage = rendition.coverage
        if (!coverage.isPacked()) return false
        val target = bundle.target
        val next = target.episode.coerceAtLeast(1) + 1
        val season = coverage.season.takeIf { it > 0 } ?: target.season
        val known = coverage.episodes.any { it.number == next } ||
            store.learnedOffsets.lookup(target.workKey, season, next, rendition.print.label) != null
        // A pack that simply runs on (no chapter row) still needs no second address, so it
        // counts as in-file: the service seeks at END and there is nothing to pre-fetch.
        return known || coverage.lastEpisode == 0 || next <= coverage.lastEpisode
    }

    /**
     * One binge tick: ask the policy, and act on a real request exactly once.
     *
     * Session 123: the act used to be only a probe — the redirector was asked
     * about the handle and the successor marked resolved, but zero bytes were
     * fetched, so the advance still waited on the first bytes. The head-pull
     * entry point the old comment said did not exist is the engine's own
     * `seedPreview` (the same bounded ahead-window the player seeds while
     * watching), so the tick now pulls the next episode's head through it
     * after a usable probe. The budget (`mayPreview`) and the Wi-Fi-only
     * switch still apply: on mobile data with Wi-Fi-only on, the link stays
     * warm and the bytes wait for Wi-Fi.
     */
    private fun tickBingePreload(
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        isReady: Boolean,
        bufferedAheadMs: Long,
    ) {
        // b3745 local/live guard + reconnect retry release.
        if (_ui.value.isLive || stagedLiveChannel) return
        if (_ui.value.activeRendition?.playback?.streamId == "local") return
        // Perf (31 Dec 2026): this tick runs every 200 ms for the
        // whole playback, and current() is a Settings read plus
        // ConnectivityManager binder calls on the main thread.
        // The answer only feeds reconnect detection for an
        // opportunistic preload, so re-probe at most every 5 s;
        // a reconnect is noticed within that window, and the
        // planner's own cooldowns are longer. The byte-time
        // Wi-Fi check in prefetchNextEpisodeHead stays live.
        val netNowMs = SystemClock.elapsedRealtime()
        if (preloadNetRefreshDue(lastPreloadNetClass, lastPreloadNetAtMs, netNowMs)) {
            val net = connectivityProbe.current()
            if (lastPreloadNetClass == NetworkClass.NONE && net != NetworkClass.NONE) {
                bingePlanner.onReconnect()
            }
            lastPreloadNetClass = net
            lastPreloadNetAtMs = netNowMs
        }
        val bundle = store.bundle.value ?: return
        val target = bundle.target
        val episode = target.episode.takeIf { it > 0 } ?: store.currentSyncScope()?.episode ?: 0
        val isSeries = EpisodeProgression.seriesLikeWorkType(target.workType) || episode > 0
        val decision = bingePlanner.tick(
            positionMs, durationMs, isSeries, nextEpisodeHandle,
            isPlaying = isPlaying, isReady = isReady,
            bufferedAheadMs = bufferedAheadMs,
            nowMs = SystemClock.elapsedRealtime(),
        )
        if (decision is BingePreloadDecision.PrefetchNextHead) prefetchNextEpisodeHead(decision.handle)
    }

    /**
     * Ask the redirector about one handle and report what the answer *was*, as primitives —
     * same reasoning as `CatalogRepository.probePost`: the refusal/silence distinction is what
     * decides whether a viewer's saved row gets hidden, and a `runCatching` that flattens a 404
     * and a dead socket into `null` is exactly the bug that rule exists to avoid.
     */
    private suspend fun probeHandle(handle: String): HandleProbe = try {
        HandleProbe(catalogRepository.resolveStream(handle), null, null, noAnswer = false)
    } catch (e: HttpException) {
        HandleProbe(null, e.code(), null, noAnswer = false)
    } catch (e: Exception) {
        HandleProbe(null, null, null, noAnswer = true)
    }

    private fun prefetchNextEpisodeHead(handle: String) {
        bingePrefetchJob?.cancel()
        // Already-downloaded / downloading successor (30 Dec
        // 2026): no probe, no seed — the bytes are already here
        // or already moving. READY is done for good; in-flight
        // defers with cooldown so a failed download still gets
        // its seed on the retry tick.
        when (preloadDownloadCover(deviceDownloads.downloads.value, handle)) {
            PreloadDownloadCover.READY -> {
                bingePlanner.markSuccess(handle)
                return
            }
            PreloadDownloadCover.IN_FLIGHT -> {
                bingePlanner.release(handle, SystemClock.elapsedRealtime())
                return
            }
            PreloadDownloadCover.NONE -> Unit
        }
        bingePrefetchJob = viewModelScope.launch {
            val probe = probeHandle(handle)
            // A redirector that refuses this handle by name is not a hiccup: the successor is
            // gone, and a saved row pointing at it must stop looking playable. Silence, by
            // contrast, says nothing and is left as one.
            if (probe.answer == AdultPolicy.ServerAnswer.GONE) {
                bingePlanner.markFailure(handle, _ui.value.positionMs, _ui.value.durationMs)
                store.currentSyncScope()?.postId
                    // 0 is the scope's "no post" default, never a row to mark.
                    ?.takeIf { it > 0 }
                    ?.let { savedId -> favoritesRepository.recordStreamRefusal(savedId) }
                _events.emit(PlayerEvent.Message(NEXT_UNAVAILABLE))
                return@launch
            }
            val answer = probe.response
            // `streamId` is the model's own "this answer is usable" test: a successful lookup
            // that produced no handle of ours is a false success and says nothing to the user.
            if (answer?.streamId == null) {
                bingePlanner.markFailure(handle, _ui.value.positionMs, _ui.value.durationMs)
                return@launch
            }
            // Lane 8: probe success is only a warm link, not a landed
            // seed. Marking success here made the thin-buffer deferral
            // below un-retryable and "ready" fired with zero bytes.
            val prepared = preparedNextEpisode
            if (prepared != null && prepared.handle == handle) {
                preparedNextEpisode = prepared.copy(resolved = true)
            }
            // Session 123: the probe alone never fetched a byte. Pull the next
            // episode's head through the engine's preview pass now — the same
            // bounded ahead-window the player seeds while watching — so the
            // advance starts on bytes already on disk. The engine's own budget
            // (`mayPreview`) decides whether the bytes are affordable, and the
            // Wi-Fi-only switch decides whether mobile data may buy them: with
            // Wi-Fi-only on and no Wi-Fi, the link stays warm and the bytes
            // wait. A preview that fails is silent — the advance still works,
            // it just waits on the first bytes again.
            val engine = CacheEngineHolder.engine
            val onWifi = connectivityProbe.current() == NetworkClass.WIFI
            if (engine == null || DataSaver.wifiOnlyBlocks(wifiOnlyDownloads, onWifi)) {
                // Bytes must wait (no engine / Wi-Fi-only): defer with
                // cooldown, claim nothing, claim no "ready".
                bingePlanner.release(handle, SystemClock.elapsedRealtime())
                return@launch
            }
            run {
                // Re-check at byte time: the probe may have taken seconds
                // and the current episode may now be paused/buffering or
                // thinly buffered. Defer the seed; never steal bandwidth.
                val now = _ui.value
                val bufferedAheadMs = (now.bufferedMs - now.positionMs).coerceAtLeast(0L)
                val remainingMs = (now.durationMs - now.positionMs).coerceAtLeast(0L)
                if (!now.isPlaying || now.isBuffering ||
                    bufferedAheadMs < minOf(
                        com.raddstream.app.player.BingePreloader.MIN_BUFFER_AHEAD_MS,
                        remainingMs,
                    )
                ) {
                    bingePlanner.release(handle, SystemClock.elapsedRealtime())
                    return@launch
                }
                // Re-check cover at byte time: a download of this
                // handle may have started (or landed) while the
                // probe ran — seeding now would duplicate it.
                when (preloadDownloadCover(deviceDownloads.downloads.value, handle)) {
                    PreloadDownloadCover.READY -> {
                        bingePlanner.markSuccess(handle)
                        return@launch
                    }
                    PreloadDownloadCover.IN_FLIGHT -> {
                        bingePlanner.release(handle, SystemClock.elapsedRealtime())
                        return@launch
                    }
                    PreloadDownloadCover.NONE -> Unit
                }
                // Lane 8: service may already be seeding this head.
                if (!store.claimNextPreload(handle)) {
                    bingePlanner.markSuccess(handle)
                    return@launch
                }
                val url = withVipPass(
                    streamRedirectUrl(
                        apiProvider.currentBaseUrl(), handle,
                        prepared?.takeIf { it.handle == handle }?.startBand,
                    ),
                    // Session 123: the preview fetches bytes through the same
                    // redirector the player uses, so the same pass rides it —
                    // a VIP next episode prefetches instead of 402ing.
                    syncAccountRepository.currentVipPass(),
                )
                val label = prepared
                    ?.takeIf { it.handle == handle }
                    ?.let { "Episode ${it.episode}" }
                    ?: "Next episode"
                val seeded = runCatching {
                    engine.seedPreview(
                        PreviewRequest(
                            key = CacheSessionKey(renditionKey = handle, url = url),
                            url = url,
                            expectedTotalBytes = answer.fileSizeBytes?.takeIf { it > 0L },
                            resumable = answer.resumable ?: false,
                            // Lane 9: small seed only (8 MiB first-seed
                            // window), not the full 40 MiB ahead window
                            // while the current episode still plays.
                            firstSeed = true,
                            // Metered / Data Saver: 256 KiB small seed,
                            // same cap the service lane enforces — this
                            // lane used to pass no cap, so a metered
                            // phone spent the full window whenever the
                            // ViewModel won the shared preload claim.
                            seedBytesCap =
                                com.raddstream.app.player.nextEpisodeSeedBytesCap(
                                    metered = connectivityProbe.isMetered(),
                                    dataSaver = dataSaver,
                                ),
                            printLabel = label,
                            // DL-4 (7 Dec 2026): the successor's title rides
                            // along — the prepared title when this probe is
                            // for the prepared episode, else the title now
                            // playing. The seed used to carry no title, so
                            // its row read "Untitled download".
                            title = prepared
                                ?.takeIf { it.handle == handle }
                                ?.title?.takeIf { it.isNotBlank() }
                                ?: _ui.value.pendingTitle?.takeIf { it.isNotBlank() }
                                .orEmpty(),
                        ),
                    )
                }
                if (seeded.exceptionOrNull() is kotlinx.coroutines.CancellationException) {
                    store.releaseNextPreloadClaim(handle)
                    bingePlanner.release(handle, SystemClock.elapsedRealtime())
                    throw seeded.exceptionOrNull() as kotlinx.coroutines.CancellationException
                }
                if (seeded.isFailure) {
                    // Seed failed: release the shared claim and let the
                    // planner retry (50% -> 85%); never say "ready".
                    store.releaseNextPreloadClaim(handle)
                    bingePlanner.markFailure(
                        handle, _ui.value.positionMs, _ui.value.durationMs,
                    )
                    return@launch
                }
            }
            bingePlanner.markSuccess(handle)
            _events.emit(
                PlayerEvent.Message("Next episode ready"),
            )
        }
    }

    /** Background-only expiry check for cached neighbours; a hit never waits. */
    private fun validateCachedNeighbours(postId: Int, season: Int, episode: Int) {
        val now = SystemClock.elapsedRealtime()
        for (ep in listOf(episode - 1, episode + 1)) {
            if (ep <= 0) continue
            val key = EpisodeLinkCache.key(postId, season, ep)
            if (!episodeLinkCache.needsBackgroundValidation(key, now)) continue
            val handle = episodeLinkCache.get(key)?.handle ?: continue
            viewModelScope.launch {
                val probe = probeHandle(handle)
                if (probe.answer == AdultPolicy.ServerAnswer.GONE) {
                    episodeLinkCache.evict(key)
                } else if (probe.response?.streamId != null) {
                    episodeLinkCache.markValidated(key, SystemClock.elapsedRealtime())
                }
            }
        }
    }

    /**
     * Open the successor requested by the END signal or the manual next button.
     *
     * [preparedNextEpisode] is the fast path: the ladder was already resolved and the
     * redirector was already asked at 85%, so this is an install and a load. When nothing
     * was prepared (a very short episode, a seek past the threshold, a just-opened link)
     * the ladder is looked up now, which is still the same hand-off minus the warming.
     * False means no playable rung exists, and the caller falls back to the app's event
     * route rather than pretending the episode advanced.
     */
    private suspend fun openNextEpisode(season: Int, episode: Int, postId: Int?, startOverrideMs: Long? = null, allowSeasonBoundary: Boolean = false, exactOnly: Boolean = false, waveExcludeIds: List<String> = emptyList(), resolveToken: Long = episodeResolveToken): Boolean {
        // Downloaded exact episode first, before any online lookup.
        // Wave retry (local already failed) never loops back to file.
        if (waveExcludeIds.isEmpty()) {
            val scope = store.currentSyncScope()
            val local = DownloadedLocalResolver.resolve(
                deviceDownloads.downloads.value,
                DownloadedLocalQuery(
                    postId = postId?.takeIf { it > 0 } ?: scope?.postId ?: 0,
                    workId = scope?.workId ?: 0L,
                    workRef = scope?.workRef?.takeUnless { scope.localOnly },
                    title = _ui.value.pendingTitle,
                    season = season,
                    episode = episode,
                    band = manualVideoBand
                        ?: _ui.value.qualityBand.takeIf { !_ui.value.qualityAuto },
                    audio = manualAudioLanguage ?: _ui.value.preferredAudioLanguage,
                ),
            )
            val localUri = local?.localUri?.takeIf { it.isNotBlank() }
            val alreadyThisFile = isDownloadedLocalNow() &&
                store.activeRendition()?.playback?.playUrl == localUri &&
                _ui.value.currentSeason == season &&
                _ui.value.currentEpisode == episode
            // Deleted-outside-app file: correct the READY row and
            // fall through to online instead of opening a dead
            // local file with no auto-wave fallback (Detail tap
            // already guards this; next-episode did not).
            if (local != null && localUri != null && !alreadyThisFile &&
                !deviceDownloads.localPlayLockedByUri(localUri) &&
                !runCatching { deviceDownloads.reconcileReadyLocalUri(localUri) }
                    .getOrDefault(false)
            ) {
                if (dropStaleEpisodeResolve(resolveToken, season, episode, "openNextEpisode-local")) {
                    return true
                }
                rememberResume()
                scope?.let {
                    store.stageWorkRef(
                        localUri,
                        it.copy(season = season, episode = episode),
                    )
                }
                if (local.sidecarUris.isNotEmpty()) {
                    store.stageOfflineSidecars(
                        localUri,
                        classifyOfflineSidecars(local.sidecarLabels, local.sidecarUris),
                    )
                }
                _ui.update {
                    it.copy(
                        currentSeason = season,
                        currentEpisode = episode,
                        isSeriesScope = true,
                        hasNextEpisode = null,
                        endedHasNextEpisode = false,
                    )
                }
                // Batch D: Next (no override) uses the stored
                // resume for this downloaded episode; Prev's
                // explicit 0 is a start-over, not a missing seed.
                startLocalUri(
                    localUri,
                    _ui.value.pendingTitle ?: local.title,
                    startOverrideMs,
                    explicitStartOver = startOverrideMs == 0L,
                )
                return true
            }
        }
        // Premium next/prev lock (online only; downloaded local
        // above is the viewer's own file). Retry of the episode
        // already playing is not a new unlock.
        val isCurrent = season == _ui.value.currentSeason &&
            episode == _ui.value.currentEpisode
        if (!isCurrent && premiumEpisodeLocked(
                postId?.takeIf { it > 0 }
                    ?: store.currentSyncScope()?.postId ?: 0,
                season, episode)) {
            premiumNextBlocked = true
            _events.emit(PlayerEvent.Message(
                premiumEpisodeMessage(season, episode)))
            return false
        }
        val cachePostId = postId?.takeIf { it > 0 } ?: store.currentSyncScope()?.postId ?: episodeCachePostId
        // Lane C final: Prev/Retry are exact — the probe-up lookup
        // reopened the episode already playing (Prev E7->E6 missing
        // probed E6..E10 and landed back on E7; Retry could skip
        // silently to the next episode). Only Next probes up.
        val wantedAudio = manualAudioLanguage ?: _ui.value.preferredAudioLanguage
        val prepared = preparedNextEpisode
            ?.takeIf {
                it.season == season && it.episode == episode &&
                    it.generation == CacheGeneration.current &&
                    episodeAudioMatches(wantedAudio, it.audioLanguages)
            }
            ?: episodeLinkCache.get(EpisodeLinkCache.key(cachePostId, season, episode))
                ?.takeIf { episodeAudioMatches(wantedAudio, it.audioLanguages) }
            ?: if (exactOnly) {
                lookupEpisodeExact(
                    postId = postId?.takeIf { it > 0 } ?: store.currentSyncScope()?.postId ?: return false,
                    season = season,
                    episode = episode,
                ).preparedOrNull()
            } else {
                lookupNextEpisode(
                    postId = postId?.takeIf { it > 0 } ?: store.currentSyncScope()?.postId ?: return false,
                    season = season,
                    episode = episode,
                    allowSeasonBoundary = allowSeasonBoundary,
                )
            }
            ?: return false
        // Lookup finished after a newer tap: stale identity dropped.
        if (dropStaleEpisodeResolve(resolveToken, prepared.season, prepared.episode, "openNextEpisode")) {
            return true
        }
        if ((prepared.season != season || prepared.episode != episode) &&
            premiumEpisodeLocked(cachePostId, prepared.season, prepared.episode)) {
            premiumNextBlocked = true
            _events.emit(PlayerEvent.Message(
                premiumEpisodeMessage(prepared.season, prepared.episode)))
            return false
        }
        if (!exactOnly) {
            PlayerAuditPolicy.episodeSkipNotice(season, episode, prepared.season, prepared.episode)
                ?.let { _events.emit(PlayerEvent.Message(it)) }
        }
        episodeCachePostId = cachePostId
        episodeLinkCache.put(
            EpisodeLinkCache.key(cachePostId, prepared.season, prepared.episode),
            prepared, SystemClock.elapsedRealtime(),
            generation = prepared.generation,
        )
        openPrepared(prepared, startOverrideMs, waveExcludeIds, resolveToken)
        return true
    }

    private suspend fun openPrepared(prepared: PreparedNextEpisode, startOverrideMs: Long? = null, waveExcludeIds: List<String> = emptyList(), resolveToken: Long = episodeResolveToken) {
        rememberResume()
        // Manual quality carries at OPEN time (prepared may predate the pick):
        // exact band, else highest at/below it, never silently above it. If
        // every rung is above, start the lowest rung but keep the manual cap
        // as the staged start band/pin.
        val manualBand = manualVideoBand ?: _ui.value.qualityBand.takeIf { !_ui.value.qualityAuto }
        val carriedBand = PlayerAuditPolicy.manualBandCarry(manualBand, prepared.rungs.map { it.band })
        val chosenRung = carriedBand?.let { band -> prepared.rungs.firstOrNull { it.band == band } }
            ?: if (manualBand != null) {
                prepared.rungs.minByOrNull { PlayerAuditPolicy.bandHeight(it.band) ?: Int.MAX_VALUE }
            } else null
        val openHandle = chosenRung?.streamId ?: prepared.handle
        val openBackups = chosenRung?.backupHandles ?: prepared.backupHandles
        // Carry the work's scope onto every address of the successor, exactly as the detail
        // screen does when it launches a rung: a resume point belongs to the episode, not to
        // whichever handle happens to serve it. Carry-scope truth (any bundle
        // handle / target), not active-handle only — the minted path below
        // already carries this way, and an active handle with no staged
        // scope left the candidate-fallback successor scope-less, which
        // also disarmed the silent give-up wave for it.
        currentScopeForCarry()?.let { current ->
            val scope = current.copy(season = prepared.season, episode = prepared.episode)
            (listOf(prepared.handle) + prepared.backupHandles +
                prepared.rungs.flatMap { listOf(it.streamId) + it.backupHandles })
                .distinct()
                .forEach { store.stageWorkRef(it, scope) }
        }
        // D-35: carry the successor's display metadata with its scope, so the loading
        // state of the next episode shows its poster instead of a black void.
        val nextMeta = PlayerSessionStore.TitleMeta(
            posterUrl = prepared.posterUrl,
            year = prepared.year,
            castNames = prepared.castNames,
            runtimeMinutes = prepared.runtimeMinutes,
        )
        (listOf(prepared.handle) + prepared.backupHandles +
            prepared.rungs.flatMap { listOf(it.streamId) + it.backupHandles })
            .distinct()
            .forEach { store.stageTitleMeta(it, nextMeta) }
        store.stageFailover(
            openHandle, openBackups, generation = prepared.generation,
        )
        var nextInitialBand: String? = carriedBand ?: manualBand ?: prepared.startBand
        if (prepared.rungs.isNotEmpty()) {
            // b3745 single resolver for the successor too: manual carry is
            // explicit; otherwise resolve prepared band like Detail does.
            val resolved = if (manualBand != null) null else resolveStagedStart(
                stagedStartBand = prepared.startBand,
                stagedAuto = prepared.auto,
                stagedExplicit = false,
                defaultBand = defaultQualityBand,
                defaultBandSet = defaultQualitySet,
                autoDefaultBand = autoDefaultBandFor(prepared.rungs.map { it.band }),
                rungBands = prepared.rungs.map { it.band },
                dataSaver = dataSaver,
                onWifi = connectivityProbe.current() == NetworkClass.WIFI,
            )
            store.stageAutoLadder(
                openHandle,
                prepared.rungs,
                generation = prepared.generation,
                startBand = carriedBand ?: manualBand ?: resolved?.band ?: prepared.startBand,
                auto = if (manualBand != null) false else (resolved?.auto ?: prepared.auto),
                explicitStart = manualBand != null,
                resolvedStart = true,
                autoBand = resolved?.takeIf { it.auto }?.band,
            )
            nextInitialBand = carriedBand ?: manualBand ?: resolved?.band ?: prepared.startBand
        }
        preparedNextEpisode = null
        nextEpisodeHandle = null
        _ui.update { it.copy(hasNextEpisode = null) }
        publishNextEpisode()
        // Recipe-first successor: ask play API for this episode and
        // phone-mint. Never open successor through server redirector
        // when server sends recipes with no renditions (Poison E2).
        // Prev/Next cache identity: a cached plan with a live recipe is
        // the same copy the viewer already played — reuse it with no
        // re-find. Only a missing/stale cached plan asks play API again.
        val nowSeconds = System.currentTimeMillis() / 1000L
        // Wave retry of THIS episode: the cached plan is the dead
        // batch — never reuse it, fetch the next batch instead.
        val cachedPlan = prepared.recipePlan
            ?.takeIf { prepared.generation == CacheGeneration.current }
            ?.takeIf { waveExcludeIds.isEmpty() }
        // Batch B: an all-stale cached plan revalidates first,
        // but stale alone never blocks a playable online copy:
        // a failed or impossible refresh falls back to it below.
        val cachedAllStale = cachedPlan?.allRecipesStale(nowSeconds) == true
        val releaseId = prepared.releaseId
        if (cachedPlan != null || (releaseId != null && releaseId > 0)) {
            suspend fun fetchWave(excludeIds: List<String>) =
                if (releaseId == null || releaseId <= 0) null else runCatching {
                    withTimeoutOrNull(15_000L) {
                        catalogRepository.playV2(
                            releaseId,
                            legacyReleaseId = prepared.legacyReleaseId,
                            // Next episode starts on the carried/resolved
                            // band (Auto re-evaluates to 480p default).
                            quality = nextInitialBand,
                            excludeRecipeIds = excludeIds,
                            batchLimit = RecipeWavePolicy.batchLimit(panelRaceHosts),
                        )
                    }
                }.getOrNull()
            val result = if (cachedPlan != null && !cachedAllStale) {
                null
            } else {
                fetchWave(waveExcludeIds)
            }
            val fetchedPlan = result?.recipePlan()?.copy(
                triedRecipeIds = waveExcludeIds,
                subtitleLanguage = manualSubtitleLanguage
                    ?: _ui.value.preferredSubtitleLanguage,
            )
            // 3892: manual category races any host next episode;
            // Auto re-evaluates at episode start (resolved above).
            val plan = (if (cachedAllStale) {
                fetchedPlan ?: cachedPlan
            } else {
                cachedPlan ?: fetchedPlan
            })?.let {
                if (manualBand != null) it.copy(band = carriedBand ?: manualBand) else it
            }
            // 3902: Auto/manual successor races a non-empty plan
            // whenever one arrives — candidates are only the no-plan /
            // race-all-failed fallback (staged below), never a
            // short-circuit past the other hosts.
            if (shouldRaceRecipePlan(plan)) {
                val racePlan = plan!!
                val runner = recipeRunner()
                // Per-recipe budget in the runner; no whole-walk timeout.
                // Lane 8 Prev identity: a cached plan knows the exact
                // recipe that played — that copy gets the head start,
                // the rest stay silent fallback. Fresh plans race rank.
                // Mint all-failed -> wave 2/3 silently (next ranked
                // batch, tried excluded) before candidate fallback.
                val autoNext = manualBand == null && _ui.value.qualityAuto
                // Episode cache: minted URL still inside TTL = instant back-play,
                // no /play, no re-mint. Expired/manual-band mismatch re-races.
                val reusableMint = prepared.minted?.takeIf {
                    waveExcludeIds.isEmpty() &&
                        !it.requiresRefresh(System.currentTimeMillis() + 15_000L) &&
                        (manualBand == null || it.band == null ||
                            it.band.equals(carriedBand ?: manualBand, ignoreCase = true))
                }
                val outcome = if (reusableMint != null) {
                    RecipeWaveOutcome(
                        RecipeRunner.MintAttempt.Minted(reusableMint), racePlan, 0,
                    )
                } else raceRecipeWaves(
                    initialPlan = racePlan,
                    runner = runner,
                    autoRace = autoNext,
                    autoMaxHeight = autoRaceMaxHeight(),
                    firstAttempt = {
                        if (autoNext) {
                            runner.mintForPlay(
                                racePlan, autoRace = true,
                                autoMaxHeight = autoRaceMaxHeight(),
                            )
                        } else if (cachedPlan?.mintedRecipeId.isNullOrBlank()) {
                            runner.mintForPlay(racePlan)
                        } else {
                            runner.mintFrom(racePlan, cachedPlan!!.mintedRecipeId)
                        }
                    },
                    fetchNextWave = { excludeIds ->
                        fetchWave(excludeIds)?.recipePlan()?.let { next ->
                            val stamped = next.copy(
                                subtitleLanguage = manualSubtitleLanguage
                                    ?: _ui.value.preferredSubtitleLanguage,
                            )
                            if (manualBand != null) {
                                stamped.copy(band = carriedBand ?: manualBand)
                            } else stamped
                        }
                    },
                )
                val attempt = outcome.attempt
                val finalPlan = outcome.plan
                if (attempt is RecipeRunner.MintAttempt.Minted) {
                    val minted = attempt.minted
                    // Cache the exact winning identity for Prev back.
                    if (episodeCachePostId > 0) {
                        episodeLinkCache.put(
                            EpisodeLinkCache.key(
                                episodeCachePostId, prepared.season, prepared.episode,
                            ),
                            prepared.copy(
                                releaseId = prepared.releaseId
                                    ?: finalPlan.releaseId?.toInt(),
                                recipePlan = finalPlan.copy(
                                    mintedRecipeId = minted.recipe.recipeId,
                                ),
                                minted = minted,
                                resolved = true,
                            ),
                            SystemClock.elapsedRealtime(),
                            generation = prepared.generation,
                        )
                    }
                    val key = store.stageDirectUrl(minted.fileUrl)
                    store.stageHeaders(key, minted.headers)
                store.stageRangeSupported(key, minted.rangeSupported)
                    result?.let {
                        store.stageCoverage(key, it.coverage)
                        store.stageSegments(key, it.segments)
                    }
                    store.stageRecipePlan(
                        key,
                        finalPlan.copy(mintedRecipeId = minted.recipe.recipeId),
                        generation = prepared.generation,
                    )
                    // 3902: scope carries to the direct key through
                    // any handle, re-pointed at the successor episode.
                    carryScopeTo(
                        listOf(key),
                        currentScopeForCarry()?.copy(
                            season = prepared.season, episode = prepared.episode,
                        ),
                    )
                    store.stageTitleMeta(key, nextMeta)
                    // 3834: recipe successor rungs name the direct key,
                    // never the refused catalog handle.
                    if (prepared.rungs.isNotEmpty()) {
                        store.stageAutoLadder(
                            key,
                            remapRungsToDirectKey(prepared.rungs, openHandle, key),
                            generation = prepared.generation,
                            // APK4414: minted/resolved band, never the
                            // prepared server pointer (1080) re-staged
                            // over a 720 race winner on Next.
                            startBand = carriedBand ?: manualBand ?: minted.band
                                ?: nextInitialBand,
                            auto = manualBand == null && prepared.auto,
                            explicitStart = manualBand != null,
                            resolvedStart = true,
                            autoBand = if (manualBand == null && prepared.auto) {
                                minted.band ?: nextInitialBand
                            } else {
                                null
                            },
                            lockedWinner = manualBand == null && prepared.auto &&
                                minted.band != null,
                        )
                    }
                    store.stagePendingPlayedReport(
                        key, finalPlan, minted.recipe, mintedBand = minted.band,
                        generation = prepared.generation,
                    )
                    if (dropStaleEpisodeResolve(
                            resolveToken, prepared.season, prepared.episode, "openPrepared-mint",
                        )
                    ) return
                    startStreamHandle(key, prepared.title, startOverrideMs = startOverrideMs)
                    return
                }
                // Every wave all-failed / truly no more: candidate
                // fallback carries the final plan (tried + has_more)
                // so first-frame give-up continues/stops correctly.
                store.stageRecipePlan(
                    openHandle, finalPlan, generation = prepared.generation,
                )
                if (episodeCachePostId > 0) {
                    episodeLinkCache.put(
                        EpisodeLinkCache.key(
                            episodeCachePostId, prepared.season, prepared.episode,
                        ),
                        prepared.copy(
                            releaseId = prepared.releaseId
                                ?: finalPlan.releaseId?.toInt(),
                            recipePlan = finalPlan,
                        ),
                        SystemClock.elapsedRealtime(),
                        generation = prepared.generation,
                    )
                }
            }
        }
        if (dropStaleEpisodeResolve(
                resolveToken, prepared.season, prepared.episode, "openPrepared",
            )
        ) return
        startStreamHandle(openHandle, prepared.title, startOverrideMs = startOverrideMs)
    }

    /**
     * 3902: binge identity is the EPISODE, never the session/address.
     * The old key carried session.id, so a same-episode quality
     * reload (Poison to 480p) read as a new lifecycle, cleared the
     * prepared Next, and a scope-less reload never re-planned it.
     * S/E/post fall back target → staged scope (any rendition
     * handle) → published state, in that order.
     */
    private fun bingeBundleKey(bundle: PlaybackBundle?): String? {
        bundle ?: return null
        val target = bundle.target
        var scope = store.currentSyncScope()
        if (scope == null || scope.episode <= 0) {
            for (rendition in bundle.renditions) {
                val handles = listOfNotNull(rendition.playback.streamId) +
                    rendition.playback.backupStreamIds
                scope = handles.firstNotNullOfOrNull { store.peekWorkRef(it) }
                    ?.takeIf { it.episode > 0 } ?: scope
                if (scope != null && scope.episode > 0) break
            }
        }
        return bingeEpisodeKey(
            workKey = target.workKey ?: scope?.workRef,
            postId = target.id.takeIf { it > 0 } ?: scope?.postId ?: 0,
            season = target.season.takeIf { it > 0 } ?: scope?.season
                ?: _ui.value.currentSeason,
            episode = target.episode.takeIf { it > 0 } ?: scope?.episode
                ?: _ui.value.currentEpisode,
        ) ?: "bundle:${target.kind}:${target.id}:${target.workKey}"
    }

    // ── Sheet visibility ─────────────────────────────────────────────────────────

    /** PL-2: resume only when a sheet caused the pause and no sheet is still open. */
    private fun resumeAfterSheet() {
        val state = _ui.value
        if (!PlayerAuditPolicy.sheetCloseShouldResume(sheetPausedPlayback, state.anySheetVisible)) return
        sheetPausedPlayback = false
        controller?.takeIf { !it.isPlaying }?.play()
    }

    fun showSpeedSheet() {
        // MX exact: panels never pause playback.
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, speedSheetVisible = true) }
    }

    fun hideSpeedSheet() {
        _ui.update { it.copy(speedSheetVisible = false) }
        resumeAfterSheet()
    }

    fun showTracksSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, tracksSheetVisible = true) }
    }

    fun hideTracksSheet() {
        _ui.update { it.copy(tracksSheetVisible = false) }
        resumeAfterSheet()
    }

    fun showSubtitleSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, subtitleSheetVisible = true) }
    }

    fun hideSubtitleSheet() {
        _ui.update { it.copy(subtitleSheetVisible = false) }
        resumeAfterSheet()
    }

    /** Opens the sync sheet alone: the subtitle list and the offset control never stack. */
    fun showSubtitleOffsetSheet() {
        _ui.update { it.copy(subtitleSheetVisible = false, subtitleOffsetSheetVisible = true) }
    }

    fun hideSubtitleOffsetSheet() {
        _ui.update { it.copy(subtitleOffsetSheetVisible = false) }
        // PL-2: the offset sheet shares the subtitle sheet's pause — a
        // close here is the last sheet closing, so playback resumes.
        resumeAfterSheet()
    }

    /**
     * Live subtitle sync. Called on every slider frame and on each quick button, so the
     * custom SRT/VTT overlay re-renders on the next frame AND the service's decoder wrapper
     * retimes the native track from the same number while playback continues.
     *
     * A positive value shows the text later, matching both render paths. The value is
     * remembered for this title (see [scheduleSyncPrefsSave]) — the sheet is where a
     * per-file correction is made, so the next episode of the same work opens with it.
     */
    fun setSubtitleOffset(delayMs: Long) {
        // 3834 Lane C: a user edit wins over the async saved-prefs
        // load still in flight for this title (it used to land after
        // the edit and silently reset the offset the viewer just set).
        syncPrefsUserEditedWorkRef = lastSyncPrefsWorkRef
        val clamped = SubtitleOffset.clamp(delayMs)
        _ui.update { it.copy(subtitle = it.subtitle.copy(delayMs = clamped)) }
        store.subtitleOffsetMs = clamped
        scheduleSyncPrefsSave()
    }

    /**
     * Live audio sync. Called on every slider frame and on each quick button; the delay
     * processor in the service's audio sink retimes the sound from the same number while
     * playback continues, with no rebuild and no seek.
     *
     * A positive value plays the sound later, matching the subtitle convention. The
     * value is remembered for this title (see [scheduleSyncPrefsSave]).
     */
    fun setAudioDelay(delayMs: Long) {
        syncPrefsUserEditedWorkRef = lastSyncPrefsWorkRef
        val clamped = AudioOffset.clamp(delayMs)
        _ui.update { it.copy(audioDelayMs = clamped) }
        store.setAudioDelayMs(clamped)
        scheduleSyncPrefsSave()
    }

    /**
     * REA #3: the sync offsets for the work now playing, loaded once per title and
     * applied to the UI, the subtitle paths and the audio sink. A work with no saved
     * row opens in sync (both offsets 0) — the correction belongs to the file that
     * needed it, never to the next title. Called from the bundle collector, which
     * is where a new episode's identity first lands.
     */
    private var lastSyncPrefsWorkRef: String? = null
    private var syncPrefsUserEditedWorkRef: String? = null
    private var syncPrefsSaveJob: Job? = null

    private fun applySavedSyncPrefs(workRef: String?) {
        if (workRef == lastSyncPrefsWorkRef) return
        lastSyncPrefsWorkRef = workRef
        // New load generation: only edits after this point block it.
        syncPrefsUserEditedWorkRef = null
        syncPrefsSaveJob?.cancel()
        if (workRef.isNullOrBlank()) {
            applySyncOffsets(audioDelayMs = 0L, subtitleDelayMs = 0L)
            return
        }
        viewModelScope.launch {
            val saved = runCatching { titleSyncPrefsDao.findByWorkRef(workRef) }.getOrNull()
            // Stale load (title changed) or user already edited this
            // title's offsets: never overwrite the live values.
            if (workRef != lastSyncPrefsWorkRef) return@launch
            if (syncPrefsUserEditedWorkRef == workRef) return@launch
            applySyncOffsets(
                audioDelayMs = saved?.audioDelayMs ?: 0L,
                subtitleDelayMs = saved?.subtitleDelayMs ?: 0L,
            )
        }
    }

    /** One place that puts both offsets into the UI and the two live paths. */
    private fun applySyncOffsets(audioDelayMs: Long, subtitleDelayMs: Long) {
        val audio = AudioOffset.clamp(audioDelayMs)
        val subtitle = SubtitleOffset.clamp(subtitleDelayMs)
        _ui.update { it.copy(audioDelayMs = audio, subtitle = it.subtitle.copy(delayMs = subtitle)) }
        store.setAudioDelayMs(audio)
        store.subtitleOffsetMs = subtitle
    }

    /**
     * Persists the live offsets for the work now playing, debounced so a slider drag
     * writes once instead of once per frame. A row with both offsets 0 is deleted —
     * "in sync" and "never asked" are the same absence, exactly like a cleared thumb.
     * A Room write never touches playback: a failure here is swallowed, because a
     * viewer mid-scene must never lose their picture to a preference save.
     */
    private fun scheduleSyncPrefsSave() {
        syncPrefsSaveJob?.cancel()
        syncPrefsSaveJob = viewModelScope.launch {
            delay(SYNC_PREFS_SAVE_DEBOUNCE_MS)
            val workRef = lastSyncPrefsWorkRef?.takeIf { it.isNotBlank() } ?: return@launch
            val audio = _ui.value.audioDelayMs
            val subtitle = _ui.value.subtitle.delayMs
            runCatching {
                if (audio == 0L && subtitle == 0L) {
                    titleSyncPrefsDao.deleteByWorkRef(workRef)
                } else {
                    titleSyncPrefsDao.insert(
                        TitleSyncPrefs(
                            workRef = workRef,
                            audioDelayMs = audio,
                            subtitleDelayMs = subtitle,
                        ),
                    )
                }
            }
        }
    }

    fun showPrintSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, printSheetVisible = true) }
    }

    fun hidePrintSheet() {
        _ui.update { it.copy(printSheetVisible = false) }
    }

    fun showMoreSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, sleepSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, moreSheetVisible = true) }
    }

    fun hideMoreSheet() {
        _ui.update { it.copy(moreSheetVisible = false) }
    }

    /**
     * 3714 PiP / blocking-card: no sheet flag survives (see
     * withAllSheetsHidden — a surviving flag resurrects on expand and
     * eats the first tap). Prior play state is preserved: sheets do
     * not pause (MX panels), and if a sheet ever caused the pause,
     * clearing every sheet resumes exactly that pause — never a
     * viewer-paused title.
     */
    fun hideAllSheets() {
        _ui.update { if (it.anySheetVisible) it.withAllSheetsHidden() else it }
        resumeAfterSheet()
    }

    /**
     * Lane C2: blocking card landing clears only the sheets that
     * would sit under it; explicit-tap sheets (More/audio/CC) stay,
     * so the three-dots/audio/CC icons are never dead taps.
     */
    fun hideSheetsForBlockingCard() {
        _ui.update { if (it.anySheetVisible) it.withBlockingCardSheetsHidden() else it }
        resumeAfterSheet()
    }

    fun showSleepSheet() {
        _ui.update { it.copy(qualitySheetVisible = false, moreSheetVisible = false, speedSheetVisible = false, tracksSheetVisible = false, subtitleSheetVisible = false, subtitleOffsetSheetVisible = false, printSheetVisible = false, eqSheetVisible = false, decoderSheetVisible = false, queueSheetVisible = false, sleepSheetVisible = true) }
    }

    fun hideSleepSheet() {
        _ui.update { it.copy(sleepSheetVisible = false) }
        resumeAfterSheet()
    }

    fun showPlayFromDialog() {
        _ui.update { it.copy(playFromDialogVisible = true) }
    }

    fun hidePlayFromDialog() {
        _ui.update { it.copy(playFromDialogVisible = false) }
    }

    // ── Aspect / rotation / lock / audio-only ────────────────────────────────────

    fun cycleAspect() {
        // One narrator: the AspectToast pill in BottomControls.
        // No VM snackbar duplicate.
        setAspect(AspectMode.nextOf(_ui.value.aspect))
    }

    fun setAspect(mode: AspectMode) {
        val current = _ui.value
        if (current.aspect == mode) return
        _ui.update {
            it.copy(
                aspect = mode,
                // Pan survives staying in ZOOM; leaving ZOOM resets.
                videoPan = if (mode == AspectMode.ZOOM) it.videoPan else Offset.Zero,
            )
        }
        viewModelScope.launch { settingsRepository.saveAspectMode(mode.name) }
    }

    /**
     * PL-4 (player polish): the pinch zoom path — the same mode change as
     * [setAspect], but it says so. A pinch is easy to do by accident, and
     * the old path flipped FIT ↔ ZOOM with zero on-screen acknowledgment,
     * leaving the viewer with a cropped picture and no hint how to undo
     * it. The toast names the undo ("tap Fit to reset") on the way in and
     * confirms the reset on the way out. The zoom chip and the More sheet
     * keep calling [setAspect] — they are visible controls, not gestures,
     * so they need no toast.
     */
    fun setAspectFromPinch(mode: AspectMode) {
        if (_ui.value.aspect == mode) return
        _ui.update {
            it.copy(
                aspect = mode,
                videoPan = if (mode == AspectMode.ZOOM) it.videoPan else Offset.Zero,
            )
        }
        viewModelScope.launch { settingsRepository.saveAspectMode(mode.name) }
        val message = if (mode == AspectMode.ZOOM) {
            "Zoomed in — tap Fit to reset"
        } else {
            "Fit to screen"
        }
        viewModelScope.launch { _events.emit(PlayerEvent.Message(message)) }
    }

    /**
     * PL-3 (player polish): the Skip pill's X — a refusal, not a seek.
     * The pill stays down while this window is still the active one (the
     * ticker clears the dismissal when a different window, or none, is
     * active, so the next episode's intro still offers its skip).
     */
    fun dismissSkipSegment() {
        _ui.update { state ->
            state.copy(dismissedSkipSegment = state.activeSkipSegment)
        }
    }

    /**
     * PL-3 (player polish): the Next-episode pill's X — a refusal, not an
     * advance. The dismissal clears when the last-30s window closes (see
     * the ticker), so seeking back into the window offers it again.
     */
    fun dismissNextEpisodePill() {
        _ui.update { it.copy(nextEpisodePillDismissed = true) }
    }

    /**
     * P10 (round 2): the two-finger pan while zoomed — a fraction of the
     * surface, clamped to ±0.25 so the picture can be dragged but never
     * lost off-screen. Leaving ZOOM resets it (see [setAspect]).
     */
    fun setVideoPan(pan: Offset) {
        _ui.update { it.copy(videoPan = clampVideoPan(pan)) }
    }

    /** Rotate control: the ONLY manual orientation flip. Marks the
     *  value manual so PlayerOrientationPolicy honours it over the
     *  shape until the next shape change re-aligns. */
    fun toggleOrientation() {
        _ui.update {
            it.copy(orientation = it.orientation.toggled(), orientationManual = true)
        }
    }

    /**
     * Programmatic alignment (entry, shape change, expand/collapse):
     * sets the value AND clears the manual flag, so the shape stays
     * the source of truth and a stale value never flips the player.
     */
    fun setOrientation(orientation: PlayerOrientation) {
        _ui.update { it.copy(orientation = orientation, orientationManual = false) }
    }

    /**
     * REA #4 (Netflix, Nov 2026): the "Play Something" shuffle for the
     * give-up card — a weighted random pick from the "For you" pool
     * ([ForYouPoolStore]), so a title that will not play still ends in
     * something playing. [canPlaySomething] is false when the ranker has
     * no row (yet), so the card never offers a shuffle with nothing
     * behind it; the pick itself is taken at tap time, never at
     * composition, so two taps draw two titles.
     */
    val canPlaySomething: Boolean get() = ForYouPoolStore.hasPicks()

    fun playSomething(): Post? = ForYouPoolStore.pick()

    fun setLocked(locked: Boolean) {
        // MX #7 — Kids Lock: unlocking in kids mode asks for the PIN first.
        // The screen raises the pad on the event this emits, and the PIN's
        // success calls [unlockWithKidsPin] instead of coming back here —
        // so a kid hammering the unlock button only ever gets the pad.
        // Locking always works: a kid may lock, never unlock.
        if (!locked && kidsMode && !kidsUnlockGranted) {
            viewModelScope.launch { _events.emit(PlayerEvent.RequestKidsPin) }
            return
        }
        // B3634 lock freeze: locking from More left other sheet flags up;
        // their modal windows sat over the locked player and ate taps.
        _ui.update {
            if (locked) it.withAllSheetsHidden().copy(
                locked = true, playFromDialogVisible = false,
            ) else it.copy(locked = false)
        }
        if (locked) resumeAfterSheet()
    }

    /**
     * MX #7 — Kids Lock: the PIN's success path — unlocks the player and
     * records the grant for this title only. A new episode re-locks (the
     * bundle collector below), and turning the mode off clears the grant.
     */
    fun unlockWithKidsPin() {
        kidsUnlockGranted = true
        _ui.update { it.copy(locked = false) }
    }

    /**
     * Full chrome ↔ Ghost mode. Persisted through the same DataStore the settings screen
     * writes, so the next episode opens in the frame the viewer last asked for, and so the
     * two entry points (this button and the settings row) can never disagree.
     *
     * The operator's `pure_cinema` switch is the one thing that can refuse this: the screen
     * already hides both buttons while it is off, and this guard is what stops any other caller
     * from smuggling chrome away behind that switch. The stored choice is not rewritten, so the
     * viewer gets the mode back the moment the board allows it again.
     */
    fun toggleViewMode() {
        val to = ViewMode.nextOf(_ui.value.viewMode)
        if (to == ViewMode.PURE_CINEMA && !_ui.value.pureCinemaAllowed) return
        _ui.update { it.copy(viewMode = to) }
        viewModelScope.launch { settingsRepository.saveViewModeChoice(to.name) }
    }

    fun toggleAudioOnly() {
        val c = controller ?: return
        val to = !_ui.value.audioOnly
        // Background/audio-only playback: video renderer off, audio keeps running via session.
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, to)
            .build()
        _ui.update { it.copy(audioOnly = to) }
        publishTrackIntent()
    }

    /**
     * MX "downmix to stereo" analogue: 1.3.1 cannot downmix, but can restrict SELECTION to
     * stereo tracks (setMaxAudioChannelCount verified). Documented in PLAYER_SPEC §2.3.
     */
    fun toggleStereoOnly() {
        val c = controller ?: return
        val to = !_ui.value.stereoOnly
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setMaxAudioChannelCount(if (to) 2 else Integer.MAX_VALUE)
            .build()
        _ui.update { it.copy(stereoOnly = to) }
        publishTrackIntent()
    }

    // ── Tracks: audio & subtitle selection ───────────────────────────────────────

    /**
     * PL-4 (player polish): the Audio sheet's pick. [announce] is true only
     * from the sheet, so a viewer pick says its name out loud ("Audio:
     * Hindi") while the load-time auto-apply ([applyPreferredAudioTrack])
     * stays silent. [cycleAudioTrack] keeps its own toast and passes the
     * default, so it never announces twice.
     */
    fun selectAudioTrack(option: TrackUiOption?, persist: Boolean = true, announce: Boolean = false) =
        selectTrack(C.TRACK_TYPE_AUDIO, option, persist, announce)

    /**
     * PL-4 (player polish): the Subtitles sheet's pick — same announce
     * discipline as [selectAudioTrack]; a sheet pick says "Subtitles:
     * English" (or "Subtitles off") while the load-time honoring
     * ([applyPreferredSubtitleTrack]) stays silent. null → subtitles off.
     *
     * G7: an explicit pick (persist = true — the sheet, never the
     * load-time policy re-application) also retires the overlay file: one
     * subtitle at a time, so a native pick never renders on top of a
     * bundle/SAF subtitle. The policy path (persist = false) never clears
     * — it runs before the overlay loads, and a failover re-report must
     * not silence a bundle subtitle the viewer hand-picked.
     */
    fun selectSubtitleTrack(option: TrackUiOption?, persist: Boolean = true, announce: Boolean = false) {
        // Snapshot BEFORE the overlay/manual state is cleared, so a
        // native switch that never lands can revert to exactly this.
        val previous = if (persist) trackSwitchSnapshot(C.TRACK_TYPE_TEXT) else null
        if (persist) {
            // The viewer's native/Off pick outranks any overlay
            // fetch still in flight for the previous choice.
            invalidateSubtitleLoads()
            customSubtitleFile = null
            customSubtitleFromBundle = false
            manualBundleSubtitleFor = null
            if (option == null) manualSubtitleLanguage = ServerSettingsRepository.SUBTITLE_OFF
            _ui.update { it.copy(customSubtitleLoaded = null) }
        }
        selectTrack(C.TRACK_TYPE_TEXT, option, persist, announce, previous)
    }

    /**
     * PL-15 (7 Dec 2026): the language of the viewer's latest hand pick
     * (sheet row, cycle, or the Settings row), set synchronously in
     * [selectTrack] and cleared only when the settings flow has caught
     * up with it. The settings write is async, and
     * [applyPreferredAudioTrack] runs on every tracks report — without
     * this guard it re-applies the STALE stored preference (Hindi) over
     * the pick (English) before the save lands, and the revert then
     * saves Hindi back over the pick, making it permanent. A manual
     * pick is the effective preference from the tap, not from the save.
     */
    private var manualAudioLanguage: String? = null
    private var manualSubtitleLanguage: String? = null

    /**
     * A1 (9 Dec 2026): the band the viewer picked by hand — the pin
     * [applyManualVideoConstraint] re-asserts on every tracks report.
     * Null while Auto owns the choice: the locked Auto band is then
     * pinned instead (see [abrConstraint]) so Media3 ABR cannot
     * ramp quality up/down inside the manifest mid-video. Set in
     * [selectQualityBand] and [armQualityChoices], cleared on a new bundle
     * and for a local file — a pin from one title never leaks into the next.
     */
    private var manualVideoBand: String? = null
    /** Last quality-change notice key: each forced change speaks once. */
    private var lastQualityNoticeKey: String? = null

    private fun qualityNoticeOnce(key: String, message: String) {
        if (lastQualityNoticeKey == key) return
        lastQualityNoticeKey = key
        viewModelScope.launch { _events.emit(PlayerEvent.Message(message)) }
    }
    /** Last tracks report, for exact in-manifest variant pinning. */
    private var lastTracks: Tracks? = null
    private var preserveManualBandOnNextArm: Boolean = false

    /**
     * A1: write a (maxWidth, maxHeight) cap into the controller's track
     * selection parameters, or clear it (null). The write is skipped when
     * the controller already carries exactly this cap, so the tracks
     * report's re-application is a no-op instead of a re-selection.
     * `buildUpon` preserves everything else on the parameters — the audio
     * override, the audio-only toggle, the stereo cap — so the pin never
     * fights those, and they never clear it.
     */
    /**
     * Free-viewer ABR ceiling (leak fix): an unknown-band or
     * unlocked-Auto manifest pinned nothing, so Media3 could
     * climb to 1080/4K inside one file under a free label. The
     * ceiling is the free cap's category top (720 cap -> 900, so
     * a 768/800 variant in the 720 class still plays; 480 cap
     * -> 600). Premium/trial and a downloaded local file (the
     * viewer's own) have no ceiling here.
     */
    private fun freeAbrCeilingHeight(): Int? =
        if (premiumAccess || isDownloadedLocalNow()) null
        else when (VipQualityGate.freeCapHeight(freeQualityCap)) {
            // Perf team5 (2 Jan 2027): the comment above always said
            // category top (720 cap -> 900) but the code returned the
            // exact label height, so a Free 720 pick whose variant is
            // 768 was excluded by its own ceiling and ABR silently
            // played 480/360. Category top is still inside the free
            // band; the next category (1080) stays locked.
            480 -> 600
            1080 -> 1260
            else -> 900
        }

    private fun applyVideoSizeConstraint(
        size: Pair<Int, Int>?,
        minHeight: Int? = null,
        clearFloor: Boolean = false,
    ) {
        val c = controller ?: return
        val params = c.trackSelectionParameters
        // One ABR owner: every VM cap write passes the SW ceiling,
        // so no caller can install a taller cap in software mode.
        val freeCeiling = freeAbrCeilingHeight()
        val freeCapped = if (freeCeiling == null) size else {
            val height = minOf(size?.second ?: freeCeiling, freeCeiling)
            (size?.first ?: Int.MAX_VALUE) to height
        }
        val capped = DecoderMode.cappedConstraint(decoderMode, freeCapped)
        val wantWidth = capped?.first ?: Format.NO_VALUE
        val wantHeight = capped?.second ?: Format.NO_VALUE
        // Floor withheld only when KNOWN tracks prove no variant
        // at/above it inside the ceiling (selector could pick
        // nothing = black; the no-variant notice speaks instead).
        // Unknown/stale tracks (tap/arm before the new copy reports,
        // progressive seed copy with no height truth) install the
        // floor: the v92 guard read lastTracks of the PREVIOUS copy
        // and silently left manual 720p ceiling-only, so ABR fell
        // to 360p/480p. A later report proving absence clears it.
        // No floor argument = preserve the installed floor: re-arm
        // writers (locked constraint) used to clear it every collect.
        val heights = lastTracks?.let { InManifestVariant.supportedHeights(it) }.orEmpty()
        val wantMin = when {
            clearFloor -> Format.NO_VALUE
            minHeight == null -> params.minVideoHeight
            heights.isEmpty() -> minHeight
            heights.any { it >= minHeight && (wantHeight == Format.NO_VALUE || it <= wantHeight) } -> minHeight
            else -> Format.NO_VALUE
        }
        if (params.maxVideoWidth == wantWidth && params.maxVideoHeight == wantHeight &&
            params.minVideoHeight == wantMin) return
        c.trackSelectionParameters = params.buildUpon()
            .setMaxVideoSize(wantWidth, wantHeight)
            .setMinVideoSize(Format.NO_VALUE, wantMin)
            .build()
    }

    /**
     * A1: re-assert the manual band's pin from [manualVideoBand]. The
     * controller's parameters are player-level, so a failover hop's
     * setMediaItem keeps them — but a player rebuild (decoder-mode
     * change) resets them, so this runs on every tracks report, the same
     * re-application path as [applyPreferredAudioTrack]. No-op when Auto
     * owns the choice: a null band clears any stale pin.
     */
    private fun applyManualVideoConstraint() {
        if (!isActiveOwner()) return
        val c = controller ?: return
        // 3856: a refused-band step-down pin must survive tracks
        // reports even under Auto — clearing it re-pinned refused.
        val refused = store.refusedBandFallback.value?.takeIf {
            it.first == _ui.value.activeRendition?.playback?.streamId
        }?.second
        // Auto-quality-lock: a locked Auto choice pins its band inside
        // the manifest too — clearing the pin under Auto let Media3 ABR
        // start low and ramp up/down while the label read one band.
        // One ABR owner: band + ceiling + SW cap resolve in
        // abrConstraint, the same constraint every writer installs.
        val director = store.autoQuality
        val constraint = abrConstraint(
            manualBand = manualVideoBand,
            refusedBand = refused,
            qualityAuto = _ui.value.qualityAuto,
            directorAuto = director.isAuto(),
            directorLocked = director.isLocked,
            directorBand = director.currentBand,
            decoderMode = decoderMode,
            qualityMode = qualityMode,
        )
        val band = constraint.band
        val height = band?.let {
            maxVideoHeightForBand(it)
        }
        val categoryExact = if (band != null && height != null) {
            lastTracks?.let { InManifestVariant.categoryOverrideForHeight(it, height) }
        } else null
        // SW cap over the exact pin: a category variant above the
        // ceiling (1080 band, or an 800p variant in the 720
        // category) must not pin in software mode — pin the best
        // variant at/under the cap instead, or fall to the cap.
        val exact = if (
            decoderMode == DecoderMode.SOFTWARE &&
            (height == null || height > DecoderMode.SOFTWARE_MAX_HEIGHT ||
                band?.let { categoryCeilingHeightForBand(it) }
                    ?.let { it > DecoderMode.SOFTWARE_MAX_HEIGHT } == true)
        ) {
            lastTracks?.let {
                InManifestVariant.overrideForHeight(
                    it, DecoderMode.SOFTWARE_MAX_HEIGHT,
                )
            }
        } else {
            categoryExact
        }
        // Forced-change words, once per band+cause: software
        // decoding caps a manual >720p pick at 720p, and a copy
        // with no variant in the picked category can only play
        // below it under the cap. Both used to change the picture
        // silently under the picked label.
        if (band != null && height != null) {
            if (decoderMode == DecoderMode.SOFTWARE &&
                height > DecoderMode.SOFTWARE_MAX_HEIGHT
            ) {
                qualityNoticeOnce(
                    "sw-cap:$band",
                    "Software decoding plays up to 720p - " +
                        "selected $band is capped.",
                )
            } else if (exact == null && lastTracks != null) {
                val heights = InManifestVariant.supportedHeights(lastTracks!!)
                val category = com.raddstream.app.data.QualityCategory
                    .labelForHeight(height)
                val below = heights.filter {
                    com.raddstream.app.data.QualityCategory
                        .labelForHeight(it) != category && it < height
                }.maxOrNull()
                if (heights.isNotEmpty() && below != null &&
                    heights.none {
                        com.raddstream.app.data.QualityCategory
                            .labelForHeight(it) == category
                    }
                ) {
                    val actual = com.raddstream.app.data.QualityCategory
                        .labelForHeight(below) ?: "${below}p"
                    qualityNoticeOnce(
                        "no-variant:$band:$actual",
                        "Selected $band is not available in this copy - " +
                            "playing $actual instead.",
                    )
                }
            }
        }
        val freeCeiling = freeAbrCeilingHeight()
        val exactAllowed = exact != null &&
            (freeCeiling == null ||
                (height != null &&
                    (categoryCeilingHeightForBand(band) ?: height) <= freeCeiling))
        if (exact != null && exactAllowed) {
            // 3831 audit: manual pick pins the exact variant, not a
            // max cap Media3 can adapt below. No-op when already set.
            val params = c.trackSelectionParameters
            val current = params.overrides.entries.firstOrNull {
                it.key.type == C.TRACK_TYPE_VIDEO
            }?.value
            // Floor+ceiling ride WITH the exact override: a hop
            // clears the old master's override before the new
            // copy's tracks report, and that gap used to hand the
            // new manifest to free ABR (start low, ramp 360->480).
            val wantMax = constraint.maxHeight ?: Format.NO_VALUE
            val wantMin = constraint.minHeight ?: Format.NO_VALUE
            if (current != exact || params.maxVideoHeight != wantMax || params.minVideoHeight != wantMin) {
                c.trackSelectionParameters = params.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setOverrideForType(exact)
                    .setMaxVideoSize(
                        if (wantMax == Format.NO_VALUE) Format.NO_VALUE else Int.MAX_VALUE,
                        wantMax,
                    )
                    .setMinVideoSize(Format.NO_VALUE, wantMin)
                    .build()
            }
            return
        }
        if (band == null) {
            // No hand pick and no locked Auto band: clear any stale pin.
            val params = c.trackSelectionParameters
            if (params.overrides.keys.any { it.type == C.TRACK_TYPE_VIDEO }) {
                c.trackSelectionParameters = params.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .build()
            }
        }
        // No exact variant to pin: install the one constraint's
        // ceiling (category ceiling for locked Auto, exact height
        // for a hand pick, SW cap over both, SW-only ceiling when
        // no band owns the choice).
        applyVideoSizeConstraint(
            constraint.maxHeight?.let { Int.MAX_VALUE to it },
            minHeight = constraint.minHeight,
            // No band / SW-capped band owns no floor: clear a stale
            // one instead of preserving it past its pick.
            clearFloor = constraint.minHeight == null,
        )
    }

    /**
     * Apply the user's audio language to the tracks the player just reported.
     *
     * [AudioTrackPolicy.pickPreferred] returns null in the two cases where forcing a
     * selection would make things worse — the stream has nothing in that language, and the
     * language is already playing — so a null answer is honoured as "change nothing" rather
     * than second-guessed here. Media3's own locale heuristic is left in charge exactly when
     * neither the viewer nor their region expressed a preference (East Asian audio); a
     * viewer who never chose still gets their region's default, Hindi for Desi.
     *
     * PL-15: the preference applied here is the manual pick when one is
     * pending ([manualAudioLanguage]), and the application never writes
     * back to Settings — a policy re-application is not a choice, so it
     * must not overwrite the stored preference (that is what baked the
     * revert into the next episode).
     */
    /**
     * Detail dropdown pick (owner 25 Dec): the language chosen on
     * Detail is the track this copy must play, outranking the
     * stored/region preference for this viewing — changing the
     * dropdown really changes the player audio track, same copy.
     * It rides the manual-pick guard, so a settings echo cannot
     * re-apply the old language over it, and it is not written
     * back as the global preference.
     */
    fun applyDetailAudioPick(language: String?) {
        val pick = language?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (manualAudioLanguage == pick) return
        manualAudioLanguage = pick
        // Publish before any load/prepare, controller or not: the
        // service installs it atomically at setMediaItem.
        publishTrackIntent()
        applyPreferredAudioTrack()
    }

    /**
     * Publish the standing track intent to the store so the service
     * can install it before prepare. Reads manual picks first, then
     * preferences; Off subtitle = text disabled; a loaded custom
     * overlay also silences native text. Safe with no controller.
     */
    private fun publishTrackIntent() {
        if (!isActiveOwner()) return
        val state = _ui.value
        val preferred = (manualAudioLanguage ?: state.preferredAudioLanguage)
            ?.takeIf { it.isNotBlank() }
        val fallback = if (manualAudioLanguage != null) {
            LanguageDefaults.fallbackFor(preferred)
        } else {
            state.preferredAudioFallback
        }
        val subtitle = manualSubtitleLanguage ?: state.preferredSubtitleLanguage
        val subtitleOff = subtitle?.trim().equals(
            ServerSettingsRepository.SUBTITLE_OFF, ignoreCase = true,
        ) || subtitle?.trim().equals("Off", ignoreCase = true)
        store.setTrackIntent(
            com.raddstream.app.player.PlayerSessionStore.TrackIntent(
                audioTags = AudioTrackPolicy.preferredAudioLanguageTags(
                    preferred, fallback.takeIf { preferred != null },
                ),
                textTag = if (subtitleOff) null else
                    AudioTrackMatcher.preferredTextLanguageTag(subtitle),
                // Any loaded overlay silences native text on the
                // next prepare, whatever the checked id says — a
                // stale id must not let two subtitles render.
                textDisabled = subtitleOff || state.customSubtitleLoaded != null,
                stereoOnly = state.stereoOnly,
                audioOnly = state.audioOnly,
            ),
        )
    }

    private fun applyPreferredAudioTrack() {
        if (!isActiveOwner()) return
        val state = _ui.value
        // B2 (player-universality): hand the standing preference to
        // Media3 itself, so a rebuilt item starts on the right track
        // without waiting for the tracks report. The write runs before the
        // early returns below, so "Player default" (or no preference)
        // clears a stale selector value instead of leaving it set.
        // Lane4 audio proof: the manual pick is the language in force
        // from the tap, before its Settings save lands. The selector
        // tag and the Hindi/Urdu fallback both derive from it — using
        // the stale stored values restarted a rebuilt item in the old
        // language and let a manual English pick fall back to Urdu.
        val preferred = (manualAudioLanguage ?: state.preferredAudioLanguage)
            ?.takeIf { it.isNotBlank() }
        val fallback = if (manualAudioLanguage != null) {
            LanguageDefaults.fallbackFor(preferred)
        } else {
            state.preferredAudioFallback
        }
        applyPreferredAudioLanguageToSelector(preferred, fallback)
        if (preferred == null) return
        if (controller == null) return
        val picked = AudioTrackPolicy.pickPreferredForced(
            state.audioTrackRows(),
            preferred,
            fallback,
        ) ?: return
        // 3856: actual Media3 selection is the comparison, never UI
        // intent — intent==Hindi with Korean/Japanese actually playing
        // must still install the Hindi override.
        if (picked == state.actualSelectedAudioId) {
            if (state.selectedAudioId != picked) {
                _ui.update { it.copy(selectedAudioId = picked) }
            }
            return
        }
        val option = state.audioTracks.firstOrNull { it.id == picked } ?: return
        selectAudioTrack(option, persist = false)
    }

    /**
     * B2: the one write of the standing audio-language preference into
     * the controller's track-selection parameters. Skipped when the
     * selector already holds the tag, so a tracks report never
     * re-selects for nothing — and the live parameters are read, not a
     * cached value, so the write re-arms itself when the service
     * rebuilds its player underneath (the rebuilt player starts with
     * the default parameters, and the next tracks report re-applies).
     * Media3 holds the preference as a language LIST
     * ([TrackSelectionParameters.preferredAudioLanguages] — no singular
     * getter exists), so a null tag is an empty list and a tag is a
     * one-element list; the setter stays the singular
     * `setPreferredAudioLanguage`. The override a manual pick installed
     * is untouched: the builder copies it, and an override outranks a
     * preference on the item it was set for.
     */
    private fun applyPreferredAudioLanguageToSelector(
        preference: String?,
        fallback: String? = null,
    ) {
        val c = controller ?: return
        // Tracks lane: the ORDERED list (Hindi > Urdu, Urdu > Hindi)
        // reaches Media3, so a separate-audio HLS master whose only
        // Desi rendition is the pair language starts on that leg —
        // the singular tag started the wrong audio leg (often another
        // host) and only corrected after the tracks report.
        val tags = AudioTrackPolicy.preferredAudioLanguageTags(
            preference,
            // No standing preference = no pair fallback either.
            fallback.takeIf { preference != null },
        )
        if (c.trackSelectionParameters.preferredAudioLanguages == tags) return
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguages(*tags.toTypedArray())
            .build()
    }

    /**
     * The (playback, preference) pair the subtitle row has already honoured.
     *
     * WHY TEXT NEEDS A GATE AUDIO DOES NOT: audio can only ever be asked to select a track or
     * to say nothing, and a hand-picked track simply re-reports itself. The subtitle row also
     * says "turn off", and `onTracksChanged` fires after every selection made from the
     * Subtitles sheet — re-running an Off on that report would silence what the viewer just
     * chose, mid-episode. The pair is keyed on the binge lifecycle rather than the media item,
     * for the same reason the planner is: a silent failover or an Auto move is a new address
     * for the same viewing, and dropping the subtitles under either would be a second bug.
     * A new file, a new episode, or a new preference value changes the pair and re-arms it.
     */
    private var subtitleHonouredFor: String? = null

    /**
     * The (playback, preference) pair the bundle's own custom subtitle
     * already honoured — the same fire-once discipline as
     * [subtitleHonouredFor], on its own gate, so loading the overlay file
     * never spends the native row's gate and a sheet selection never
     * re-fetches under the viewer.
     */
    private var bundleCustomSubtitleHonouredFor: String? = null

    /** b3745: bundle key the viewer hand-picked a bundle subtitle on. */
    private var manualBundleSubtitleFor: String? = null
    private var bundleSubtitleBundleKey: String? = null

    // Subtitle async identity: every overlay fetch (bundle
    // auto-pick, bundle hand pick, external file) captures a
    // generation plus the bundle key it was asked for. A newer
    // subtitle act bumps the generation, so a slow fetch can
    // never paint over a newer pick, an Off, a native pick, a
    // removal, or the next episode. A hand pick also holds
    // the manual slot while it fetches: the auto-pick stands
    // down instead of bumping the viewer's own fetch stale.
    private var subtitleLoadGeneration: Long = 0L
    private var manualSubtitleLoadGeneration: Long? = null

    private fun beginSubtitleLoad(manual: Boolean): Long {
        val generation = ++subtitleLoadGeneration
        if (manual) manualSubtitleLoadGeneration = generation
        return generation
    }

    private fun invalidateSubtitleLoads() {
        subtitleLoadGeneration++
        manualSubtitleLoadGeneration = null
    }

    private fun finishManualSubtitleLoad(generation: Long) {
        if (manualSubtitleLoadGeneration == generation) {
            manualSubtitleLoadGeneration = null
        }
    }

    private fun subtitleLoadStillCurrent(
        generation: Long,
        bundleKey: String,
    ): Boolean = subtitleLoadIsCurrent(
        capturedGeneration = generation,
        currentGeneration = subtitleLoadGeneration,
        capturedBundleKey = bundleKey,
        currentBundleKey = bingeBundleKey(store.bundle.value).orEmpty(),
    )

    /**
     * Apply the Settings subtitle language to the text tracks the player just reported.
     *
     * [SubtitleTrackPolicy.decide] makes the three-way call and goes through the same
     * matcher the audio row uses, so a preference typed as "Hindi" finds a track tagged "hi"
     * here exactly as it does for audio, and an unmatched preference leaves the player's own
     * default alone instead of guessing. Off is the same act as the sheet's "Turn subtitles
     * off": it disables the text renderer, which also quietens a native external file.
     */
    private fun applyPreferredSubtitleTrack() {
        if (!isActiveOwner()) return
        val c = controller ?: return
        val state = _ui.value
        // D4 (player universality): the stored subtitle language never reached Media3 —
        // no setPreferredTextLanguage anywhere — so native tracks started on the
        // device-locale default until the policy below corrected them after the tracks
        // reported. The same stored spelling the policy reads is converted to a BCP-47
        // tag and written into the controller here, before the empty-tracks return, so
        // the preference is in force for the next item too, not only for a file that
        // happens to carry text tracks. The write is change-gated: rebuilding the
        // parameters re-runs selection, so an unchanged tag must not be rewritten on
        // every tracks report. A null tag (Off / Player default / never set) clears a
        // tag an earlier preference wrote.
        val effectiveSubtitle = manualSubtitleLanguage ?: state.preferredSubtitleLanguage
        val textLanguage = AudioTrackMatcher.preferredTextLanguageTag(effectiveSubtitle)
        if (c.trackSelectionParameters.preferredTextLanguages != listOfNotNull(textLanguage)) {
            c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                .setPreferredTextLanguage(textLanguage)
                .build()
        }
        // Off outranks every overlay even when this file carries
        // no native text track to turn off.
        if (effectiveSubtitle.equals(
                ServerSettingsRepository.SUBTITLE_OFF, ignoreCase = true,
            ) && (customSubtitleFile != null || state.customSubtitleLoaded != null)
        ) {
            customSubtitleFile = null
            customSubtitleFromBundle = false
            manualBundleSubtitleFor = null
            _ui.update { it.copy(customSubtitleLoaded = null, selectedSubtitleId = null) }
            publishTrackIntent()
        }
        // Before the gate: a file with no text tracks has nothing to pick and nothing to
        // silence, and it must not spend the pair a file that has tracks will need.
        if (state.subtitleTracks.isEmpty()) return
        // APK4647: the gate key carries the ACTUAL selection and the
        // renderer flag, not only bundle+preference+ids. A quality
        // switch / failover rebuild can reset Media3 to English or
        // Off on the same bundle with the same track ids; the old
        // key read "already honoured" and never corrected it, so
        // Detail Urdu played English/Off. An actual change re-runs
        // decide once; the override-already guard in selectTrack
        // keeps a settled pick from rebuffering.
        val key = bingeBundleKey(store.bundle.value).orEmpty() + "|" +
            effectiveSubtitle + "|" +
            state.subtitleTracks.joinToString(",") { it.id } + "|" +
            state.subtitleTracks.firstOrNull { it.selected }?.id + "|" +
            c.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        if (key == subtitleHonouredFor) return
        subtitleHonouredFor = key
        val decision = SubtitleTrackPolicy.decide(state.subtitleTrackRows(), effectiveSubtitle)
        // APK4647: a bundle overlay already LOADED in a better chain
        // language (Urdu external loaded at install, before native
        // tracks reported) must not be cleared by the native chain
        // fallback (English) crowning over it on the tracks report.
        // Only a loaded overlay is protected — an unloaded bundle row
        // may still fail its fetch, and the native fallback is the
        // honest safety net until the exact file is in hand.
        if (decision is SubtitleTrackDecision.Select && customSubtitleFromBundle) {
            val nativePick = state.subtitleTracks.firstOrNull { it.id == decision.id }
            val loadedBundle = state.bundleSubtitleTracks
                .firstOrNull { it.id == state.selectedSubtitleId }
            if (nativePick != null && loadedBundle != null &&
                SubtitleTrackPolicy.bundleBeatsNative(
                    listOf(
                        AudioTrackRow(
                            nativePick.id, nativePick.language,
                            nativePick.label, nativePick.selected,
                            nativePick.supported,
                        ),
                    ),
                    listOf(
                        AudioTrackRow(
                            loadedBundle.id, loadedBundle.language,
                            loadedBundle.label,
                        ),
                    ),
                    effectiveSubtitle,
                )
            ) return
        }
        // A viewer-picked overlay owns the subtitle seat: the
        // preference auto-apply must not crown a native track over
        // it (double subtitles) — native stays silenced. Off is
        // the one preference that outranks it, handled below.
        if (customSubtitleFile != null && !customSubtitleFromBundle &&
            decision !is SubtitleTrackDecision.TurnOff
        ) {
            if (!c.trackSelectionParameters.disabledTrackTypes
                    .contains(C.TRACK_TYPE_TEXT)
            ) {
                c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            return
        }
        when (decision) {
            SubtitleTrackDecision.TurnOff -> {
                // Off truth: no overlay of any source keeps
                // rendering under a checked Off.
                if (customSubtitleFile != null || state.customSubtitleLoaded != null) {
                    customSubtitleFile = null
                    customSubtitleFromBundle = false
                    manualBundleSubtitleFor = null
                    _ui.update { it.copy(customSubtitleLoaded = null) }
                }
                selectSubtitleTrack(null, persist = false)
                publishTrackIntent()
            }
            SubtitleTrackDecision.LeaveAlone -> Unit
            is SubtitleTrackDecision.Select -> {
                val option = state.subtitleTracks.firstOrNull { it.id == decision.id } ?: return
                if (customSubtitleFile != null) {
                    customSubtitleFile = null
                    customSubtitleFromBundle = false
                    manualBundleSubtitleFor = null
                    _ui.update { it.copy(customSubtitleLoaded = null) }
                }
                selectSubtitleTrack(option, persist = false)
                publishTrackIntent()
            }
        }
    }

    /**
     * Load the bundle's own custom-rendered (SRT/VTT) subtitle tracks into
     * the overlay (Gap A3 / G7). Native tracks reach the Media3 picker
     * through the factory; SRT/VTT are filtered out there by design — the
     * overlay renders them — so without this the bundle's most common
     * subtitle format would arrive and then never display.
     *
     * G7: ALL of the bundle's overlay tracks are published as picker rows
     * ([bundleSubtitleOptions]) — the viewer switches languages from the
     * Captions menu ([selectBundleSubtitle]), and a switch is an overlay
     * file swap, never a media-item rebuild. The auto-pick below only
     * chooses the FIRST language: it follows the same policy as the
     * native row ([SubtitleTrackPolicy.decide]) — the viewer's language,
     * and nothing when it matches none — never a guess, and Off loads
     * nothing. Fire-once per bundle + preference on its own gate, so a
     * failover hop or a sheet selection never re-fetches under the viewer.
     * A new bundle retires the previous bundle's file and its cache; a
     * viewer-picked SAF file is theirs and stays.
     */
    private fun applyBundleCustomSubtitle() {
        val bundle = store.bundle.value ?: return
        val rendition = store.activeRendition() ?: bundle.renditions.firstOrNull() ?: return
        // Publish every language first, before the fire-once gate: the
        // rows are what the sheet lists, and a hop that re-reports tracks
        // must not un-publish them by returning early below.
        val previousOptions = _ui.value.bundleSubtitleTracks
        val options = bundleSubtitleOptions(rendition.tracks)
        _ui.update { it.copy(bundleSubtitleTracks = options) }
        if (!isActiveOwner()) return
        val state = _ui.value
        val bundleKey = bingeBundleKey(bundle).orEmpty()
        val effectiveSubtitle = manualSubtitleLanguage ?: state.preferredSubtitleLanguage
        // Lane3 one-copy: a copy swap inside the same bundle (silent
        // fallback / manual host) keeps the bundle key, so the loaded
        // overlay file can belong to the PREVIOUS copy. If its URL is
        // not among this copy's options it retires here — the picked
        // LANGUAGE preference stays, so the re-pick below loads this
        // copy's file in that language instead of the old print's.
        if (customSubtitleFromBundle) {
            val loadedUrl = previousOptions
                .firstOrNull { it.id == state.selectedSubtitleId }?.url
            if (loadedUrl != null && options.none { it.url == loadedUrl }) {
                customSubtitleFile = null
                customSubtitleFromBundle = false
                manualBundleSubtitleFor = null
                _ui.update {
                    it.copy(
                        customSubtitleLoaded = null,
                        selectedSubtitleId = it.selectedSubtitleId
                            ?.takeUnless { id -> id.startsWith("bundle-sub-") },
                    )
                }
            }
        }
        // b3745 manual guard: a hand-picked bundle subtitle on THIS bundle
        // is never torn down/re-picked by a tracks re-report.
        if (manualBundleSubtitleFor == bundleKey && customSubtitleFromBundle) return
        // b3745 Off guard: Off means no overlay auto-load, ever.
        if (effectiveSubtitle.equals(ServerSettingsRepository.SUBTITLE_OFF, ignoreCase = true)) {
            // Off also retires an auto fetch already in flight;
            // a hand pick in flight is the viewer's newer act
            // and keeps its generation.
            if (manualSubtitleLoadGeneration == null) invalidateSubtitleLoads()
            // Off truth: every overlay source retires and its
            // checked id goes with it — Off and a bundle row must
            // never both read checked.
            if (customSubtitleFile != null || state.customSubtitleLoaded != null) {
                customSubtitleFile = null
                customSubtitleFromBundle = false
                manualBundleSubtitleFor = null
                _ui.update {
                    it.copy(
                        customSubtitleLoaded = null,
                        selectedSubtitleId = it.selectedSubtitleId
                            ?.takeUnless { id ->
                                id.startsWith("bundle-sub-") || id == "custom-external"
                            },
                    )
                }
                publishTrackIntent()
            }
            return
        }
        // A viewer-picked file owns the seat: the bundle auto-pick
        // must not silently replace it on a tracks re-report.
        // (After Off above: Off outranks every overlay source.)
        if (customSubtitleFile != null && !customSubtitleFromBundle) return
        // URLs in the key, not only row ids: bundle-sub-0 on a
        // fallback copy is a different file than bundle-sub-0 on
        // the copy before it, and the gate must not skip its load.
        val key = bundleKey + "|" +
            effectiveSubtitle + "|" +
            options.joinToString(",") { it.id + "@" + it.url } + "|" +
            state.subtitleTracks.joinToString(",") { it.id }
        if (key == bundleCustomSubtitleHonouredFor) return
        bundleCustomSubtitleHonouredFor = key
        // b3745 no teardown blank: only a NEW bundle retires the old file;
        // same-bundle re-report keeps cues up while any re-pick loads.
        if (customSubtitleFromBundle && bundleSubtitleBundleKey != bundleKey) {
            customSubtitleFile = null
            customSubtitleFromBundle = false
            bundleSubtitleFiles.clear()
            // The checkmark belongs to the old bundle's rows: bundle ids
            // repeat per bundle ("bundle-sub-0"), so a stale one would
            // checkmark a row of the new bundle that never loaded.
            _ui.update { state ->
                state.copy(
                    customSubtitleLoaded = null,
                    selectedSubtitleId = state.selectedSubtitleId
                        ?.takeUnless { it.startsWith("bundle-sub-") },
                )
            }
        }
        if (options.isEmpty()) return
        // One subtitle at a time: when the preferred language already has
        // a native track, the native row owns it and the overlay does not
        // also load one — decided from the same policy over the same rows
        // the native apply just ran, not from a selected id that could be
        // stale from the previous bundle. The viewer can still switch to
        // any bundle language from the sheet.
        // APK4647: a native Select is not enough to stand down — for an
        // Urdu preference the native chain falls through to English, and
        // that fallback crowned over the exact Urdu external file Detail
        // listed. Chain rank decides across sources: bundle exact/pair
        // beats native fallback; native wins a tie.
        val nativeDecision = SubtitleTrackPolicy.decide(state.subtitleTrackRows(), effectiveSubtitle)
        val rows = options.map { option ->
            AudioTrackRow(
                id = option.id,
                language = option.language,
                label = option.label,
                selected = false,
                supported = true,
            )
        }
        if (nativeDecision is SubtitleTrackDecision.Select &&
            !SubtitleTrackPolicy.bundleBeatsNative(
                state.subtitleTrackRows(), rows, effectiveSubtitle,
            )
        ) return
        val picked = when (val decision = SubtitleTrackPolicy.decide(rows, effectiveSubtitle)) {
            is SubtitleTrackDecision.Select -> options.firstOrNull { it.id == decision.id }
            else -> null
        } ?: return
        // A hand pick fetching right now owns the overlay: the
        // auto-pick must not bump it stale or paint over it.
        if (manualSubtitleLoadGeneration != null) return
        val loadGeneration = beginSubtitleLoad(manual = false)
        viewModelScope.launch {
            val file = bundleSubtitleFiles.fileFor(picked) ?: return@launch
            // Identity at landing, not at asking: a newer
            // subtitle act, the next episode, or a copy swap
            // while fetching retires this file. The URL check
            // alone missed same-URL and viewer-act races.
            if (!subtitleLoadStillCurrent(loadGeneration, bundleKey)) return@launch
            val stillCurrent = store.activeRendition()?.tracks?.subtitles
                ?.any { it.url == picked.url } == true
            if (!stillCurrent) return@launch
            // The preferred language is the overlay now, so a native track
            // Media3 default-selected in another language goes quiet —
            // otherwise two languages would render on top of each other.
            selectTrack(C.TRACK_TYPE_TEXT, null, persist = false)
            customSubtitleFile = file
            customSubtitleFromBundle = true
            bundleSubtitleBundleKey = bundleKey
            val label = AudioTrackPolicy.nameFor(picked.language)
                ?: AudioTrackMatcher.displayableLanguageTag(picked.language) ?: "Subtitles"
            _ui.update { it.copy(customSubtitleLoaded = label, selectedSubtitleId = picked.id) }
            publishTrackIntent()
        }
    }

    /**
     * G7: the Captions menu's pick among the bundle's overlay languages.
     * A switch is a cache lookup + overlay swap ([bundleSubtitleFiles]) —
     * the file for a language is fetched at most once per viewing, and no
     * pick ever rebuilds the media item, so playback never restarts and
     * the position never moves. The native text track goes quiet once the
     * new file is in hand, so the overlay is the only subtitle on screen;
     * the old overlay file stays up until then, so a slow fetch never
     * blanks the subtitles mid-line. A failed fetch says so out loud and
     * leaves the previous subtitle playing. The pick is remembered like
     * any other subtitle pick: the next episode auto-applies this language.
     */
    fun selectBundleSubtitle(option: BundleSubtitleOption, announce: Boolean = false) {
        // Capture identity at the tap: the bundle this pick
        // belongs to and a generation no older fetch can
        // outlive. Two picks landing out of order, or a pick
        // landing on the next episode, must not paint, must
        // not claim the new bundle's manual guard, and must
        // not save its language as the standing preference.
        val bundleKey = bingeBundleKey(store.bundle.value).orEmpty()
        _ui.update { it.copy(pendingSubtitleId = option.id, pendingSubtitleOff = false) }
        val loadGeneration = beginSubtitleLoad(manual = true)
        viewModelScope.launch {
            val file = bundleSubtitleFiles.fileFor(option)
            if (!subtitleLoadStillCurrent(loadGeneration, bundleKey)) {
                finishManualSubtitleLoad(loadGeneration)
                // Stale pick: clear only our own pending check — a
                // newer pick's pending row is not ours to clear.
                _ui.update {
                    if (it.pendingSubtitleId == option.id) {
                        it.copy(pendingSubtitleId = null)
                    } else it
                }
                return@launch
            }
            finishManualSubtitleLoad(loadGeneration)
            if (file == null || file.cueBoundaries().isEmpty()) {
                _ui.update {
                    if (it.pendingSubtitleId == option.id) {
                        it.copy(pendingSubtitleId = null)
                    } else it
                }
                _events.emit(PlayerEvent.Message("Could not load subtitle file: ${option.label}"))
                return@launch
            }
            // The picked row must still belong to the active
            // copy: a mint/failover swap mid-fetch retired it.
            val stillCurrent = (store.activeRendition()
                ?: store.bundle.value?.renditions?.firstOrNull())
                ?.tracks?.subtitles?.any { it.url == option.url } == true
            if (!stillCurrent) {
                _ui.update {
                    if (it.pendingSubtitleId == option.id) {
                        it.copy(pendingSubtitleId = null)
                    } else it
                }
                return@launch
            }
            // Only now — after the new file is in hand — does the native
            // text track go quiet: a failed fetch leaves the previous
            // subtitle playing instead of silence.
            selectTrack(C.TRACK_TYPE_TEXT, null, persist = false)
            customSubtitleFile = file
            customSubtitleFromBundle = true
            // b3745: manual guard names the tapped bundle, not
            // whatever bundle happens to be installed at landing.
            manualBundleSubtitleFor = bundleKey
            bundleSubtitleBundleKey = bundleKey
            option.language?.trim()?.takeIf { it.isNotEmpty() }?.let {
                manualSubtitleLanguage = it
            }
            val label = AudioTrackPolicy.nameFor(option.language)
                ?: AudioTrackMatcher.displayableLanguageTag(option.language) ?: option.label
            _ui.update {
                it.copy(
                    customSubtitleLoaded = label,
                    selectedSubtitleId = option.id,
                    pendingSubtitleId = null,
                    pendingSubtitleOff = false,
                )
            }
            publishTrackIntent()
            if (announce) {
                _events.emit(PlayerEvent.Message("Subtitles: $label"))
            }
            val language = option.language?.trim()?.takeIf { it.isNotEmpty() }
            if (language != null) {
                settingsRepository.savePreferredSubtitleLanguage(language)
            }
        }
    }

    /**
     * The audio-track cycle affordance: the next playable track, wrapping. Refused out loud
     * when there is nothing to cycle between, because a button that silently does nothing
     * reads as a broken button.
     */
    fun cycleAudioTrack() {
        val state = _ui.value
        val next = AudioTrackPolicy.nextInCycle(state.audioTrackRows(), state.selectedAudioId)
        if (next == null) {
            viewModelScope.launch {
                _events.emit(
                    PlayerEvent.Message(
                        when (state.audioTrackInventory) {
                            com.raddstream.app.player.PlayerAuditPolicy.TrackInventory.UNKNOWN ->
                                "Checking sound…"
                            com.raddstream.app.player.PlayerAuditPolicy.TrackInventory.NONE ->
                                "No sound available"
                            else -> "Only one sound — nothing to change"
                        },
                    ),
                )
            }
            return
        }
        val option = state.audioTracks.firstOrNull { it.id == next } ?: return
        // Announce rides the confirm path: toast names actual.
        selectAudioTrack(option, announce = true)
    }

    /** What was playing before a viewer track pick, for revert. */
    private data class TrackSwitchSnapshot(
        val selectedId: String?,
        val manualLanguage: String?,
        val label: String?,
        val customFile: OverlaySubtitleFile?,
        val customFromBundle: Boolean,
        val manualBundleFor: String?,
        val customLoadedLabel: String?,
    )

    private fun trackSwitchSnapshot(trackType: Int): TrackSwitchSnapshot {
        val state = _ui.value
        return if (trackType == C.TRACK_TYPE_AUDIO) {
            TrackSwitchSnapshot(
                selectedId = state.selectedAudioId,
                manualLanguage = manualAudioLanguage,
                label = state.audioTracks.firstOrNull { it.selected }?.label,
                customFile = null,
                customFromBundle = false,
                manualBundleFor = null,
                customLoadedLabel = null,
            )
        } else {
            TrackSwitchSnapshot(
                selectedId = state.selectedSubtitleId,
                manualLanguage = manualSubtitleLanguage,
                label = state.customSubtitleLoaded
                    ?: state.subtitleTracks.firstOrNull { it.selected }?.label
                    ?: "off",
                customFile = customSubtitleFile,
                customFromBundle = customSubtitleFromBundle,
                manualBundleFor = manualBundleSubtitleFor,
                customLoadedLabel = state.customSubtitleLoaded,
            )
        }
    }

    /** Put a snapshot back without touching the controller. */
    private fun restoreTrackSwitchSnapshot(trackType: Int, previous: TrackSwitchSnapshot) {
        if (trackType == C.TRACK_TYPE_AUDIO) {
            manualAudioLanguage = previous.manualLanguage
        } else {
            manualSubtitleLanguage = previous.manualLanguage
            customSubtitleFile = previous.customFile
            customSubtitleFromBundle = previous.customFromBundle
            manualBundleSubtitleFor = previous.manualBundleFor
            _ui.update {
                it.copy(
                    customSubtitleLoaded = previous.customLoadedLabel,
                    selectedSubtitleId = previous.selectedId,
                )
            }
        }
    }

    // One confirm job PER track type: a subtitle pick must not cancel
    // an audio pick's confirm (or the reverse) — the cancelled pick
    // would never save on success and never revert on failure.
    private var pendingAudioTrackSwitchJob: Job? = null
    private var pendingSubtitleTrackSwitchJob: Job? = null

    /**
     * Identity of the file a track pick was made on: episode key,
     * title/season/episode and the active rendition's stream. Any
     * episode/title switch, quality switch or failover hop changes
     * it, which is exactly when the pick's positional row seat
     * ("g<group>-t<index>") stops naming the same track.
     */
    private fun trackSwitchIdentity(): String {
        val state = _ui.value
        return listOf(
            bingeBundleKey(store.bundle.value).orEmpty(),
            state.pendingTitle.orEmpty(),
            state.currentSeason.toString(),
            state.currentEpisode.toString(),
            state.activeRendition?.playback?.streamId.orEmpty(),
        ).joinToString("|")
    }

    private fun isTrackSwitchConfirmed(
        trackType: Int,
        option: TrackUiOption?,
        language: String?,
        pickIdentity: String,
    ): Boolean {
        val state = _ui.value
        val tracks = if (trackType == C.TRACK_TYPE_AUDIO) state.audioTracks else state.subtitleTracks
        val actual = tracks.firstOrNull { it.selected }
        return trackSwitchConfirmed(
            requestedId = option?.id,
            requestedLanguage = language,
            actualId = actual?.id,
            actualLanguage = actual?.language,
            requestedStillListed = option != null && tracks.any { it.id == option.id },
            customOverlayLoaded = state.customSubtitleLoaded != null,
            samePlaybackIdentity = trackSwitchIdentity() == pickIdentity,
        )
    }

    /**
     * A viewer track pick is optimistic only until Media3 confirms
     * it: the checkmark already moved in [selectTrack], the switch
     * runs behind it, and the pick is saved to Settings ONLY once
     * the requested track is actually selected. If it never lands,
     * nothing was saved, the previous track/intent is restored, and
     * the viewer is told — a saved preference for a track that never
     * played used to poison every next episode. A newer pick of the
     * SAME type cancels this job, so a superseded switch neither
     * saves nor reverts; a pick of the other type runs beside it.
     * An episode/title/file change under the window confirms by
     * language only and never reverts (see [trackSwitchConfirmed] /
     * [trackSwitchStillCurrent]): the manual language stays in force
     * for the next episode that carries it, unsaved until a switch
     * is actually confirmed playing.
     */
    private fun confirmTrackSwitch(
        trackType: Int,
        option: TrackUiOption?,
        language: String?,
        previous: TrackSwitchSnapshot,
        announce: Boolean,
    ) {
        val pickIdentity = trackSwitchIdentity()
        if (trackType == C.TRACK_TYPE_AUDIO) {
            pendingAudioTrackSwitchJob?.cancel()
        } else {
            pendingSubtitleTrackSwitchJob?.cancel()
        }
        val job = viewModelScope.launch {
            repeat(12) {
                if (isTrackSwitchConfirmed(trackType, option, language, pickIdentity)) {
                    clearPendingTrackPick(trackType, option)
                    persistTrackPick(trackType, language)
                    if (announce) _events.emit(PlayerEvent.Message(trackPickMessage(trackType, option)))
                    return@launch
                }
                delay(250L)
            }
            if (isTrackSwitchConfirmed(trackType, option, language, pickIdentity)) {
                clearPendingTrackPick(trackType, option)
                persistTrackPick(trackType, language)
                if (announce) _events.emit(PlayerEvent.Message(trackPickMessage(trackType, option)))
                return@launch
            }
            revertFailedTrackSwitch(trackType, option, language, previous, pickIdentity)
        }
        if (trackType == C.TRACK_TYPE_AUDIO) {
            pendingAudioTrackSwitchJob = job
        } else {
            pendingSubtitleTrackSwitchJob = job
        }
    }

    /** Clear a viewer pick's pending check once it confirms or
     *  reverts — only if that pick still owns the pending seat, so
     *  a newer pick's instant feedback is never wiped by an older
     *  confirm landing late. */
    private fun clearPendingTrackPick(trackType: Int, option: TrackUiOption?) {
        _ui.update {
            if (trackType == C.TRACK_TYPE_AUDIO) {
                if (it.pendingAudioId == option?.id) it.copy(pendingAudioId = null) else it
            } else if (option == null) {
                if (it.pendingSubtitleOff) it.copy(pendingSubtitleOff = false) else it
            } else {
                if (it.pendingSubtitleId == option.id) it.copy(pendingSubtitleId = null) else it
            }
        }
    }

    private fun trackPickMessage(trackType: Int, option: TrackUiOption?): String = when {
        trackType == C.TRACK_TYPE_AUDIO -> "Sound: ${option?.label ?: "Unknown"}"
        option == null -> "Subtitles off"
        else -> "Subtitles: ${option.label}"
    }

    /**
     * Remember a CONFIRMED pick: the next episode (and the next
     * visit) auto-applies this language. Turning subtitles off saves
     * the literal Off, because saving nothing would let the region
     * default come back and undo the viewer. An untagged pick
     * (language null) saves nothing.
     */
    private fun persistTrackPick(trackType: Int, language: String?) {
        if (language == null) return
        viewModelScope.launch {
            if (trackType == C.TRACK_TYPE_AUDIO) {
                settingsRepository.savePreferredAudioLanguage(language)
            } else {
                settingsRepository.savePreferredSubtitleLanguage(language)
            }
        }
    }

    /**
     * The switch never landed: restore the previous manual language
     * first (so the next tracks report enforces the previous pick,
     * not the failed one), reinstall the previous track/overlay/Off,
     * republish intent, and say so. Skipped entirely when a newer
     * choice has superseded the failed pick.
     */
    private suspend fun revertFailedTrackSwitch(
        trackType: Int,
        option: TrackUiOption?,
        language: String?,
        previous: TrackSwitchSnapshot,
        pickIdentity: String,
    ) {
        val state = _ui.value
        val stillCurrent = trackSwitchStillCurrent(
            currentSelectedId = if (trackType == C.TRACK_TYPE_AUDIO) {
                state.selectedAudioId
            } else {
                state.selectedSubtitleId
            },
            currentManualLanguage = if (trackType == C.TRACK_TYPE_AUDIO) {
                manualAudioLanguage
            } else {
                manualSubtitleLanguage
            },
            requestedId = option?.id,
            requestedLanguage = language,
            samePlaybackIdentity = trackSwitchIdentity() == pickIdentity,
        )
        // Revert on failure: the pending check returns to the
        // previous track with the selection itself. Cleared even
        // when superseded (match-guarded, so a newer pick's own
        // pending seat is untouched) — never left stuck checked.
        clearPendingTrackPick(trackType, option)
        if (!stillCurrent) return
        if (trackType == C.TRACK_TYPE_AUDIO) {
            manualAudioLanguage = previous.manualLanguage
        } else {
            manualSubtitleLanguage = previous.manualLanguage
        }
        when {
            trackType == C.TRACK_TYPE_TEXT && previous.customFile != null -> {
                customSubtitleFile = previous.customFile
                customSubtitleFromBundle = previous.customFromBundle
                manualBundleSubtitleFor = previous.manualBundleFor
                // Silence native text again, then re-check the overlay row.
                selectTrack(C.TRACK_TYPE_TEXT, null, persist = false)
                _ui.update {
                    it.copy(
                        customSubtitleLoaded = previous.customLoadedLabel,
                        selectedSubtitleId = previous.selectedId,
                    )
                }
            }
            previous.selectedId != null -> {
                val tracks = if (trackType == C.TRACK_TYPE_AUDIO) {
                    state.audioTracks
                } else {
                    state.subtitleTracks
                }
                val previousOption = tracks.firstOrNull { it.id == previous.selectedId }
                if (previousOption != null) {
                    selectTrack(trackType, previousOption, persist = false)
                } else {
                    controller?.let { c ->
                        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                            .clearOverridesOfType(trackType)
                            .build()
                    }
                    _ui.update {
                        if (trackType == C.TRACK_TYPE_AUDIO) {
                            it.copy(selectedAudioId = it.actualSelectedAudioId)
                        } else {
                            it.copy(selectedSubtitleId = it.actualSelectedSubtitleId)
                        }
                    }
                }
            }
            trackType == C.TRACK_TYPE_TEXT -> selectTrack(C.TRACK_TYPE_TEXT, null, persist = false)
            else -> {
                controller?.let { c ->
                    c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .build()
                }
                _ui.update { it.copy(selectedAudioId = it.actualSelectedAudioId) }
            }
        }
        publishTrackIntent()
        val backTo = previous.label ?: "the previous track"
        _events.emit(
            PlayerEvent.Message(
                if (trackType == C.TRACK_TYPE_AUDIO) {
                    "Couldn't switch sound — back to $backTo"
                } else {
                    "Couldn't switch subtitles — back to $backTo"
                },
            ),
        )
    }

    private fun selectTrack(
        trackType: Int,
        option: TrackUiOption?,
        persist: Boolean = true,
        announce: Boolean = false,
        previous: TrackSwitchSnapshot? = null,
    ) {
        // The state to revert to if this viewer pick never lands.
        // Subtitle picks pass a snapshot taken before the overlay
        // was cleared; other viewer picks snapshot here, before any
        // optimistic change below.
        val previousSnapshot = previous ?: if (persist) trackSwitchSnapshot(trackType) else null
        // Feedback first: checked row moves this frame; work follows.
        // An Off pick carries its own flag — null id alone reads as
        // "nothing pending" and the Off row never checked.
        if (announce) _ui.update {
            if (trackType == C.TRACK_TYPE_AUDIO) it.copy(pendingAudioId = option?.id)
            else it.copy(
                pendingSubtitleId = option?.id,
                pendingSubtitleOff = option == null,
            )
        }
        val c = controller ?: run {
            // No player to confirm against: the pending check must
            // not outlive the tap that could not land, and a viewer
            // pick reverts to the snapshot instead of half-applying
            // (cleared overlay / Off intent with nothing playing it).
            if (announce) _ui.update {
                if (trackType == C.TRACK_TYPE_AUDIO) it.copy(pendingAudioId = null)
                else it.copy(pendingSubtitleId = null, pendingSubtitleOff = false)
            }
            if (previousSnapshot != null) restoreTrackSwitchSnapshot(trackType, previousSnapshot)
            return
        }
        // B3634: never install an override Media3 cannot decode — it froze
        // playback / went silent while the sheet checked the language.
        // Sheets disable these rows; this is the VM door behind them.
        if (option != null && !option.supported && trackType != C.TRACK_TYPE_TEXT) {
            if (announce) _ui.update {
                if (trackType == C.TRACK_TYPE_AUDIO) it.copy(pendingAudioId = null)
                else it.copy(pendingSubtitleId = null, pendingSubtitleOff = false)
            }
            if (announce) {
                val name = AudioTrackMatcher.displayAudioName(option.language, option.label) ?: option.label
                viewModelScope.launch { _events.emit(PlayerEvent.Message("$name does not work on this phone")) }
            }
            return
        }
        // 3831 audit: picking the track already playing must not
        // clear+re-install the override (forced re-selection/rebuffer,
        // position reset on device). Announce/persist below still run.
        val selectedId = if (trackType == C.TRACK_TYPE_AUDIO) {
            _ui.value.selectedAudioId
        } else {
            _ui.value.selectedSubtitleId
        }
        val sameTrack = option != null && option.selected && option.id == selectedId
        // 3856: an override already installed for this exact group/index
        // is not re-installed on every tracks report (no rebuffer loop);
        // a different/absent override is installed even when intent
        // already named this row.
        val overrideAlready = option != null &&
            c.trackSelectionParameters.overrides.values.any { ov ->
                ov.mediaTrackGroup == option.group && ov.trackIndices == listOf(option.trackIndex)
            }
        // APK4647: an installed override under a DISABLED text
        // renderer is Off, not playing — the shortcut must not skip
        // the write that re-enables it (and the mirror: Off pick
        // while enabled must write the disable).
        val rendererMismatch = trackType == C.TRACK_TYPE_TEXT &&
            SubtitleTrackPolicy.textRendererMismatch(
                textDisabled = c.trackSelectionParameters.disabledTrackTypes
                    .contains(C.TRACK_TYPE_TEXT),
                selectingTrack = option != null,
            )
        if (rendererMismatch || (!sameTrack && !overrideAlready)) {
            var builder = c.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(trackType)
            if (trackType == C.TRACK_TYPE_TEXT) {
                builder = builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, option == null)
            }
            if (option != null) {
                builder = builder.setOverrideForType(
                    TrackSelectionOverride(option.group, listOf(option.trackIndex)),
                )
            }
            c.trackSelectionParameters = builder.build()
        }
        _ui.update {
            // Instant feedback: an announced viewer pick keeps its
            // pending check until confirmTrackSwitch confirms or
            // reverts it. Clearing it here, in the same call that
            // set it, left checkedAudioId/checkedSubtitleId reading
            // the ACTUAL (old) track, so reopening the sheet during
            // the confirm window showed the previous track checked.
            val keepPending = announce && persist
            if (trackType == C.TRACK_TYPE_AUDIO) it.copy(
                selectedAudioId = option?.id,
                pendingAudioId = if (keepPending) option?.id else null,
            ) else it.copy(
                selectedSubtitleId = option?.id,
                pendingSubtitleId = if (keepPending) option?.id else null,
                pendingSubtitleOff = keepPending && option == null,
            )
        }
        // PL-15: a policy re-application (persist = false) must never
        // write back to Settings — only the viewer's own pick may. A
        // hand pick becomes the manual intent synchronously here, so
        // the next tracks report enforces the pick while the switch
        // is still landing (see [manualAudioLanguage]) — but it is
        // NOT saved yet: [confirmTrackSwitch] saves only once Media3
        // confirms the track, and reverts intent + selection with a
        // message if the switch never lands.
        if (!persist) return
        val language = persistedLanguageFor(option)
            ?: ServerSettingsRepository.SUBTITLE_OFF.takeIf {
                trackType == C.TRACK_TYPE_TEXT && option == null
            }
        if (trackType == C.TRACK_TYPE_AUDIO && language != null) manualAudioLanguage = language
        if (trackType == C.TRACK_TYPE_TEXT && language != null) manualSubtitleLanguage = language
        publishTrackIntent()
        // previousSnapshot is non-null on every persist path (passed
        // in for subtitles, captured above otherwise).
        confirmTrackSwitch(
            trackType = trackType,
            option = option,
            language = language,
            previous = previousSnapshot ?: trackSwitchSnapshot(trackType),
            announce = announce,
        )
    }

    // ── Subtitles: settings + external files ─────────────────────────────────────

    /**
     * Change how subtitles look, and remember it. Size, seat, weight, plate and colour are the
     * viewer's own style and survive a restart, a process kill and the next title; the sync
     * offset is the one field this store is never told, because it belongs to one title's
     * file — it is remembered per work in [TitleSyncPrefs] instead, and applied when that
     * title opens.
     */
    fun setSubtitleSettings(settings: SubtitleUiSettings) {
        val style = settings.clamped()
        _ui.update { it.copy(subtitle = style) }
        // F-03: the subtitle-seat drag fires per pointer event and the
        // size/position sliders per tick — the persisted write is debounced
        // (same 500 ms pattern as scheduleSyncPrefsSave) so a drag writes
        // once, with the last value, instead of once per event. The UI
        // updates immediately above; only the DataStore write waits.
        scheduleSubtitleStyleSave()
    }

    /** Debounced persistence for [setSubtitleSettings]; reads the live state at fire time. */
    private var subtitleStyleSaveJob: Job? = null

    private fun scheduleSubtitleStyleSave() {
        subtitleStyleSaveJob?.cancel()
        subtitleStyleSaveJob = viewModelScope.launch {
            delay(SYNC_PREFS_SAVE_DEBOUNCE_MS)
            val style = _ui.value.subtitle
            settingsRepository.saveSubtitleStyle(style)
        }
    }

    /** Bundle-provided or SAF-picked external subtitle. SRT/VTT/ASS → our overlay (delay read
     *  directly, styles kept for ASS); exotic formats → Media3 SubtitleConfiguration (delay via the decoder wrapper). */
    fun addExternalSubtitle(url: String, label: String, formatHint: String) {
        val ext = ExternalSubtitle(
            url = url,
            label = label,
            formatHint = formatHint,
            customRendered = PlaybackMediaItemFactory.isCustomRenderable(formatHint),
        )
        // Identity at the pick: title for the remembered
        // choice, generation against older overlay fetches.
        // No bundle-key guard here: a viewer file is theirs
        // and legitimately survives a bundle change, but a
        // newer subtitle act still outranks this fetch.
        val pickedTitle = _ui.value.pendingTitle.orEmpty()
        // Feedback first: the pick is pending same-frame, like
        // every other subtitle door; exits below settle/clear it.
        _ui.update {
            it.copy(pendingSubtitleId = "custom-external", pendingSubtitleOff = false)
        }
        val loadGeneration = if (ext.customRendered) {
            beginSubtitleLoad(manual = true)
        } else {
            invalidateSubtitleLoads()
            subtitleLoadGeneration
        }
        viewModelScope.launch {
            if (ext.customRendered) {
                val text = fetchSubtitleText(url)
                if (loadGeneration != subtitleLoadGeneration) {
                    finishManualSubtitleLoad(loadGeneration)
                    _ui.update {
                        if (it.pendingSubtitleId == "custom-external") {
                            it.copy(pendingSubtitleId = null)
                        } else it
                    }
                    return@launch
                }
                if (text == null) {
                    finishManualSubtitleLoad(loadGeneration)
                    _ui.update { it.copy(pendingSubtitleId = null) }
                    _events.emit(PlayerEvent.Message("Could not load subtitle file: $label"))
                    return@launch
                }
                // APP-10 open item, resolved: the SRT/VTT/ASS parsers are
                // all defensive (malformed lines return null, numbers parse
                // with *OrNull), so parseOverlay cannot throw on a malformed
                // file — but this is the one unguarded launch in the file,
                // and a parser throw here would crash the app from a
                // viewModelScope coroutine. Guard it anyway and say so out
                // loud with the same message the fetch failure uses.
                val file = runCatching {
                    SubtitleParser.parseOverlay(text, SubtitleFormat.fromFileNameOrMime(formatHint))
                }.getOrNull()
                finishManualSubtitleLoad(loadGeneration)
                if (file == null || file.cueBoundaries().isEmpty()) {
                    // Empty/invalid file rejected; previous
                    // subtitle (native or overlay) stays playing.
                    _ui.update { it.copy(pendingSubtitleId = null) }
                    _events.emit(PlayerEvent.Message("Could not load subtitle file: $label"))
                    return@launch
                }
                // SAF pick silences native text like a bundle pick.
                selectTrack(C.TRACK_TYPE_TEXT, null, persist = false)
                customSubtitleFile = file
                customSubtitleFromBundle = false
                _ui.update {
                    it.copy(
                        customSubtitleLoaded = label,
                        selectedSubtitleId = "custom-external",
                        pendingSubtitleId = null,
                    )
                }
                publishTrackIntent()
                // 3892 remember device subtitle choice for the
                // title it was picked on, not the title at landing.
                settingsRepository.saveExternalSubtitle(
                    listOf(pickedTitle, url, label, formatHint)
                        .joinToString("|"),
                )
            } else {
                val bundle = store.bundle.value
                val index = store.activeRenditionIndex.value
                val rendition = bundle?.renditions?.getOrNull(index)
                val c = controller
                if (bundle == null || rendition == null || c == null || c.mediaItemCount == 0) {
                    _ui.update { it.copy(pendingSubtitleId = null) }
                    _events.emit(PlayerEvent.Message("Could not load subtitle file: $label"))
                    return@launch
                }
                val natives = _ui.value.nativeExternals + ext
                val item = PlaybackMediaItemFactory.build(
                    rendition = rendition,
                    target = bundle.target,
                    title = _ui.value.pendingTitle ?: rendition.viewerLabel(),
                    externalSubtitles = natives,
                )
                // One subtitle at a time: a native external replaces
                // any overlay, and the text renderer a custom file
                // silenced is re-enabled BEFORE prepare or the new
                // track can never show.
                customSubtitleFile = null
                customSubtitleFromBundle = false
                manualBundleSubtitleFor = null
                if (c.trackSelectionParameters.disabledTrackTypes
                        .contains(C.TRACK_TYPE_TEXT)
                ) {
                    c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .build()
                }
                // 3487: replace the CURRENT item (the rendition index
                // is not a media-item index) and restore the guarded
                // switch position, not the raw UI position that may
                // still read the lost 0:05.
                c.replaceMediaItem(c.currentMediaItemIndex, item)
                c.seekTo(switchPositionMs())
                c.prepare()
                _ui.update {
                    it.copy(
                        nativeExternals = natives,
                        customSubtitleLoaded = null,
                        pendingSubtitleId = null,
                    )
                }
                publishTrackIntent()
            }
        }
    }

    fun removeCustomSubtitle() {
        invalidateSubtitleLoads()
        viewModelScope.launch { settingsRepository.saveExternalSubtitle(null) }
        customSubtitleFile = null
        customSubtitleFromBundle = false
        // G7: removing a bundle subtitle also drops its checkmark — the
        // id belongs to this bundle's rows, and a stale one would checkmark
        // a row that is no longer playing. A SAF file never sets the id,
        // so it is untouched here.
        _ui.update { state ->
            state.copy(
                customSubtitleLoaded = null,
                pendingSubtitleId = null,
                pendingSubtitleOff = false,
                selectedSubtitleId = state.selectedSubtitleId
                    ?.takeUnless { it.startsWith("bundle-sub-") || it == "custom-external" },
            )
        }
        publishTrackIntent()
    }

    /**
     * Chunk 2 (2026-11-29, D-GAP-3): the subtitle fetch's own client —
     * the same debug-only timing interceptor as the catalog client, so
     * a failed subtitle fetch is visible in diagnostics instead of
     * invisible. One client for the ViewModel's lifetime, not one per
     * fetch: the interceptor is stateless, and a fresh client per call
     * would churn connection pools. Null (release) adds nothing.
     */
    private val subtitleClient: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .cookieJar(com.raddstream.app.http.SessionCookieJar.shared)
            // Same redirect/marker guard as every media client:
            // without it an explicit subtitle Cookie was
            // overwritten by the jar and rode cross-host on 302.
            .addNetworkInterceptor(
                com.raddstream.app.http.SensitiveRedirectGuard(),
            )
            .apply { diagnosticsTimingInterceptor("subtitle")?.let { addInterceptor(it) } }
            .build()
    }

    /**
     * G1 (9 Dec 2026): the subtitle fetch goes through the same
     * per-item header mechanism as playback — the active rendition's
     * own headers ride the request, so a header-gated subtitle host
     * answers instead of 403ing. A bundle track and a user-picked file
     * both resolve against the rendition now playing: a subtitle URL
     * belongs to the link it came with, and no other rendition's
     * headers would be right for it. A rendition with no headers
     * fetches exactly as before, and any session cookie the host sets
     * is harvested for later requests to it.
     */
    /** Read at most [cap] bytes; null past the cap. Never loads an
     * unbounded body to check its size afterwards (OOM). */
    private fun readCappedText(stream: java.io.InputStream, cap: Int): String? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            if (out.size() + n > cap) return null
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private suspend fun fetchSubtitleText(url: String): String? = withContext(Dispatchers.IO) {
        try {
            when {
                url.startsWith("content://") ->
                    appContext.contentResolver.openInputStream(Uri.parse(url))?.use { stream ->
                        readCappedText(stream, MAX_SUBTITLE_BYTES)
                    }
                url.startsWith("http://") || url.startsWith("https://") -> {
                    // G7 + #1: headers come from the subtitleHeaderProvider
                    // seam (default: the active rendition's
                    // PlaybackInfo.httpHeaders, the same source #1 uses) and
                    // are applied via #1's applyPerItemHeaders (sanitised,
                    // session-cookie aware) — a header-gated subtitle host
                    // fails without them.
                    val headers = subtitleHeaderProvider.headersFor(url)
                    val request = okhttp3.Request.Builder().url(url)
                        .applyPerItemHeaders(headers, url)
                        .build()
                    subtitleClient.newCall(request).execute().use { response ->
                        CookieSessionStore.shared.harvestFrom(url, response)
                        if (!response.isSuccessful) null
                        else response.body?.byteStream()?.use {
                            readCappedText(it, MAX_SUBTITLE_BYTES)
                        }
                    }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Active subtitle lines for the custom overlay (delay applied here — MX subtitle sync). */
    fun overlayCues(positionMs: Long): List<OverlayCue> {
        val file = customSubtitleFile ?: return emptyList()
        return file.activeOverlayCues(positionMs, _ui.value.subtitle.delayMs)
    }

    /**
     * Move the subtitle seat (the strip-drag gesture). Persisted like the other style
     * fields — a viewer who watches with the text higher expects it higher next time too.
     */
    fun setSubtitleBottomFraction(fraction: Float) {
        setSubtitleSettings(_ui.value.subtitle.copy(bottomFraction = fraction))
    }

    /**
     * Jump to the previous/next subtitle line — the strip flick. Overlay files only: the
     * native path has no cue list (`Player.Listener.onCues` gives the current cues, never
     * the neighbours), so a native track says so out loud instead of pretending to jump.
     * The seek honours `seekEnabled`, like every other seek path.
     */
    fun jumpSubtitleLine(next: Boolean) {
        val file = customSubtitleFile
        if (file == null) {
            // Video-audit #34 (27 Nov 2026): the old message — "Line jump
            // needs an external subtitle file" — is developer-speak the
            // viewer cannot act on, and it fired on a local file with no
            // subtitles at all, where the flick has nothing to jump
            // between. It stays silent there now: no subtitles, no toast.
            // When subtitles DO exist (a native track, whose cue list the
            // player cannot walk), the jump is still impossible — but the
            // message says so in plain words.
            val hasSubtitles = _ui.value.subtitleTracks.isNotEmpty() ||
                _ui.value.customSubtitleLoaded != null
            if (hasSubtitles) {
                viewModelScope.launch {
                    _events.emit(
                        PlayerEvent.Message("Can't jump between subtitle lines for this video"),
                    )
                }
            }
            return
        }
        // The unfloored overlay clock, not the 500 ms chrome clock:
        // a jump judged from the floored position can re-land on the
        // line already showing.
        val virtual = overlayClockMs(_subtitleClockMs.value, _ui.value.positionMs) -
            _ui.value.subtitle.delayMs
        val target = if (next) SubtitleLineJump.nextStart(file.cueBoundaries(), virtual)
        else SubtitleLineJump.prevStart(file.cueBoundaries(), virtual)
        if (target == null) {
            viewModelScope.launch {
                _events.emit(
                    PlayerEvent.Message(if (next) "No next subtitle line" else "No previous subtitle line"),
                )
            }
            return
        }
        seekTo(target)
    }

    // ── Sleep timer (fade-out per MX behavior) ───────────────────────────────────

    fun startSleepCountdown(ms: Long) {
        sleepTimer.start(ms)
        _ui.update { it.copy(sleep = sleepTimer.snapshot()) }
    }

    fun sleepAtVideoEnd() {
        sleepTimer.armEndOfVideo()
        _ui.update { it.copy(sleep = sleepTimer.snapshot()) }
    }

    fun cancelSleep() {
        sleepTimer.cancel()
        _ui.update { it.copy(sleep = sleepTimer.snapshot()) }
        applyPlayerVolume() // restore the full mix immediately
    }

    private fun applySleep(tick: SleepTick) {
        _ui.update { it.copy(sleep = tick.state) }
        // The fade multiplies the SAME product as the boost (see [applyPlayerVolume]); two
        // writers of `volume` would each overwrite the other's factors.
        applyPlayerVolume()
        if (tick.shouldPause) {
            controller?.pause()
            viewModelScope.launch { _events.emit(PlayerEvent.Message("Stop timer — video paused")) }
            cancelSleep()
        }
    }

    /** END_OF_VIDEO sleep is enforced on the ended signal. */
    private fun handleSleepEndOfVideo() {
        if (_ui.value.sleep.mode == SleepMode.END_OF_VIDEO) {
            cancelSleep()
            viewModelScope.launch { _events.emit(PlayerEvent.Message("Sleep timer — video finished")) }
        }
    }

    /**
     * Series auto-delete (Session 123): a series episode the viewer just
     * finished, whose keep is complete, deletes itself — the same promise the
     * Downloads sweep already keeps for movies, extended to the one case the
     * sweep cannot identify. The sweep matches by title against movie rows
     * only, because one watched episode must never delete the whole season;
     * here the identity is exact instead — this player holds the episode's
     * own cache key, and only a complete keep (`KeepUiState.Stored`) is
     * touched, so a keep still fetching is left alone. Movies keep their
     * sweep and are never touched here; the message names what went, so the
     * deletion is never silent.
     */
    /**
     * What the player just auto-deleted, held so Undo can re-queue it:
     * the handle is the only way back, and the bytes are gone — Undo
     * downloads the episode again from scratch, it does not restore it.
     */
    private data class AutoDeletedEpisode(
        val handle: String,
        val title: String,
        val printLabel: String,
        val resumable: Boolean,
        val postId: Int,
        val episode: Int,
        val scope: DownloadScope = DownloadScope(),
    )

    private var lastAutoDeletedEpisode: AutoDeletedEpisode? = null

    private fun maybeAutoDeleteWatchedEpisode() {
        if (!autoDeleteWatched) return
        val bundle = store.bundle.value ?: return
        val target = bundle.target
        val episode = target.episode.takeIf { it > 0 } ?: store.currentSyncScope()?.episode ?: 0
        if (episode <= 0) return
        if (_ui.value.keep !is KeepUiState.Stored) return
        val engine = CacheEngineHolder.engine ?: return
        val key = store.cacheKey() ?: return
        // Capture the re-keep data BEFORE the delete: the rendition is
        // the episode's own handle, print label and resumable flag, and
        // the title is the title the player is showing for it.
        val rendition = store.activeRendition()
        val handle = rendition?.playback?.streamId?.takeIf { it.isNotBlank() }
        val deleted = handle?.let {
            AutoDeletedEpisode(
                handle = it,
                title = _ui.value.pendingTitle ?: "Episode $episode",
                printLabel = rendition.viewerLabel(),
                resumable = rendition.playback.resumable,
                postId = target.id,
                episode = episode,
                scope = currentDownloadScope(),
            )
        }
        viewModelScope.launch {
            runCatching { engine.cancelKeep(key) }
            if (deleted != null) {
                lastAutoDeletedEpisode = deleted
                _events.emit(PlayerEvent.MessageWithUndo("Deleted Episode $episode — you finished watching it."))
            } else {
                _events.emit(PlayerEvent.Message("Deleted Episode $episode — you finished watching it."))
            }
        }
    }

    /**
     * Undo the player's auto-delete of a finished episode: re-queue it
     * from the held handle, so it downloads again from scratch. The
     * notice says what happened; a keep whose handle is gone cannot come
     * back, and there is nothing to undo twice.
     */
    fun undoAutoDeletedEpisode() {
        val deleted = lastAutoDeletedEpisode ?: return
        lastAutoDeletedEpisode = null
        viewModelScope.launch {
            val outcome = runCatching {
                cacheRepository.keep(
                    handle = deleted.handle,
                    title = deleted.title,
                    sizeBytes = null,
                    resumable = deleted.resumable,
                    printLabel = deleted.printLabel,
                    postId = deleted.postId,
                    scope = deleted.scope,
                )
            }.getOrNull()
            val message = when (outcome) {
                is KeepOutcome.Enqueued, is KeepOutcome.AlreadyKept ->
                    "Downloading Episode ${deleted.episode} again."
                is KeepOutcome.NoSpace ->
                    "Not enough free space to download Episode ${deleted.episode} again."
                KeepOutcome.PremiumLimit ->
                    "Free downloads are full — delete a download to save Episode ${deleted.episode} again."
                KeepOutcome.Offline ->
                    "You're offline — reconnect to save Episode ${deleted.episode} again."
                else -> "Could not start Episode ${deleted.episode} again — its copy is gone."
            }
            _events.emit(PlayerEvent.Message(message))
        }
    }

    /**
     * Smart Downloads (plan E2): an episode just ended, so the next
     * unwatched episode of the same series can download itself on Wi-Fi.
     * Fire-and-forget and silent on failure — the end card is not the
     * place to report a download that did not start, and the Downloads
     * screen's catch-up pass is the visible one.
     */
    private fun onEpisodeEndedSmartDownloads() {
        val target = store.bundle.value?.target ?: return
        if (target.episode <= 0 || target.id <= 0) return
        viewModelScope.launch {
            runCatching {
                smartDownloads.onEpisodeFinished(
                    postId = target.id,
                    season = target.season,
                    episode = target.episode,
                    workRef = target.workKey,
                )
            }
        }
    }

    // ── Episode progression + offsets ────────────────────────────────────────────

    private fun handleCrossEpisodeAction(action: NextEpisodeAction) {
        store.clearNextEpisode()
        when (action) {
            is NextEpisodeAction.NextBundleRequest -> viewModelScope.launch {
                // Progression only knows this is a series; it does not know
                // whether a successor exists. Verify before countdown or an
                // Ended Next button: last episode gets neither.
                if (_ui.value.hasNextEpisode == false) {
                    _ui.update { it.copy(endedHasNextEpisode = false, autoplayCountdownSeconds = null) }
                    return@launch
                }
                if (_ui.value.hasNextEpisode != true) {
                    val postId = action.postId?.takeIf { it > 0 }
                        ?: store.currentSyncScope()?.postId?.takeIf { it > 0 }
                    val prepared = postId?.let { lookupNextEpisode(it, action.season, action.nextEpisode) }
                    if (prepared == null) {
                        _ui.update {
                            it.copy(hasNextEpisode = false, endedHasNextEpisode = false, autoplayCountdownSeconds = null)
                        }
                        return@launch
                    }
                    // P0 arm guard, same as the binge landing: a
                    // pre-flip lookup landing after the flip arms
                    // nothing; hasNext stays unknown and the
                    // countdown tap resolves fresh.
                    if (prepared.generation == CacheGeneration.current &&
                        !CacheGeneration.purging.get()
                    ) {
                        preparedNextEpisode = prepared
                        nextEpisodeHandle = prepared.handle
                    }
                    publishNextEpisode()
                }
                // The autoplay-next switch (plan §5 step 10, P36) is the promise: with it
                // off, the episode ends on the Next Episode button instead of advancing.
                // The action is already consumed above, so the button re-derives the next
                // episode through requestNextEpisode — nothing here fires twice.
                // Data Saver mode (Dec 2026): the next episode is a video the
                // viewer never asked for — on mobile data with Data Saver on
                // it does not start itself. The viewer can still tap Next
                // Episode; only the automatic advance is held back.
                val onWifi = connectivityProbe.current() == NetworkClass.WIFI
                if (!shouldAutoAdvance(DataSaver.autoplayAllowed(autoplayNext, dataSaver, onWifi), action)) {
                    _ui.update { it.copy(endedHasNextEpisode = true) }
                    return@launch
                }
                // Session 123 (PL-1): the episode no longer advances the instant it
                // ends. The viewer gets ten seconds and a Cancel first — and PL-8
                // (player polish): the countdown never advances on its own. At
                // zero it yields to the EndedButtons, so the next episode starts
                // only on an explicit tap (Play now during the countdown, or
                // Next Episode after it).
                startAutoplayCountdown(action)
            }

            is NextEpisodeAction.CalibrationNeeded -> _ui.update {
                it.copy(
                    calibration = CalibrationState(
                        targetEpisode = action.nextEpisode,
                        warning = action.packWarning
                            ?: "Packed file — where does Episode ${action.nextEpisode} start?",
                    ),
                )
            }

            else -> Unit
        }
    }

    /**
     * REA #1: the post-play previews for the title that just ended — the
     * server's related titles (GET /api/v1/related, the same answer Home's
     * "Because you watch" rail reads), merged and capped by
     * [mergePostPlayPreviews]. A failed fetch is an empty row, never a
     * placeholder: the load is best-effort, the end card is not. Cancelled
     * and re-run on every end, so a replay never wears the last title's tiles.
     */
    private var postPlayPreviewsJob: Job? = null

    private fun loadPostPlayPreviews() {
        postPlayPreviewsJob?.cancel()
        postPlayPreviewsJob = viewModelScope.launch {
            val seedPostId = store.bundle.value?.target?.id?.takeIf { it > 0 }
                ?: store.currentSyncScope()?.postId?.takeIf { it > 0 }
            val similar = if (seedPostId != null) {
                runCatching {
                    catalogRepository.getRelated(workId = seedPostId, page = 1, limit = 6)
                }.getOrNull()?.results.orEmpty()
            } else {
                emptyList()
            }
            _ui.update { it.copy(postPlayPreviews = mergePostPlayPreviews(similar)) }
        }
    }

    /** REA #1: a post-play preview tile was tapped — open that title's Detail. */
    fun openPost(postId: Int) {
        viewModelScope.launch { _events.emit(PlayerEvent.OpenPost(postId)) }
    }

    /**
     * The autoplay-next countdown (Session 123, PL-1; PL-8 player polish).
     *
     * The state is the pure [AutoplayCountdown] ticking once a second. The
     * countdown is a heads-up, not a fuse: at zero it yields to the
     * EndedButtons, exactly as Cancel does — the next episode starts only
     * on an explicit tap (Play now during the countdown, or Next Episode
     * after it). Cancelling the job (the viewer's Cancel, a manual Next, a
     * new bundle, or the ViewModel dying) drops the held action without
     * firing it: a countdown that never reaches zero advances nothing,
     * and neither does one that does.
     */
    private fun startAutoplayCountdown(action: NextEpisodeAction.NextBundleRequest) {
        clearAutoplayCountdown()
        pendingAutoplayAction = action
        autoplayCountdownJob = viewModelScope.launch {
            var countdown = AutoplayCountdown.start()
            while (true) {
                _ui.update { it.copy(autoplayCountdownSeconds = countdown.secondsLeft) }
                delay(1_000L)
                countdown = countdown.tick() ?: break
            }
            // PL-8 (player polish): "do nothing and something happens" ends
            // here. The old code advanced the episode at zero (Session 126's
            // sponsor-seam removal kept the advance, just unblocked it);
            // now zero yields to the buttons and the held action is dropped.
            pendingAutoplayAction = null
            _ui.update { it.copy(autoplayCountdownSeconds = null, endedHasNextEpisode = it.hasNextEpisode == true) }
        }
    }

    /** The countdown's Cancel: stay on the ended episode and offer the buttons instead. */
    fun cancelAutoplayCountdown() {
        clearAutoplayCountdown()
        _ui.update { it.copy(autoplayCountdownSeconds = null, endedHasNextEpisode = it.hasNextEpisode == true) }
    }

    /** Drops the countdown and its held action without firing either. */
    private fun clearAutoplayCountdown() {
        autoplayCountdownJob?.cancel()
        autoplayCountdownJob = null
        pendingAutoplayAction = null
        _ui.update { it.copy(autoplayCountdownSeconds = null) }
    }

    /** "Mark current position as Episode N start" — calibrates the pack offset. */
    fun calibrateEpisodeStart(episodeNumber: Int) {
        val bundle = store.bundle.value ?: return
        val rendition = store.activeRendition() ?: return
        val position = controller?.currentPosition ?: _ui.value.positionMs
        val report = EpisodeOffsets.buildReport(
            target = bundle.target,
            rendition = rendition,
            episodeNumber = episodeNumber,
            offsetMs = position,
            chapterTitle = null,
        )
        if (report == null) {
            viewModelScope.launch {
                _events.emit(PlayerEvent.Message("Couldn't mark this episode here."))
            }
            return
        }
        store.learnedOffsets.learn(report, store.offsetReporter)
        _ui.update { it.copy(calibration = null) }
        // The server post (Session 123): the catalog's own episode id rides on
        // the coverage's enumerated episodes. When it resolves, the offset is
        // shared with every later viewer at once; when it does not (an older
        // bundle without episode ids), the local learned offset still stands
        // and the deferred reporter keeps the report queued for the server.
        val episodeId = rendition.coverage.episodes
            .firstOrNull { it.number == episodeNumber }
            ?.episodeId
        viewModelScope.launch {
            val shared = episodeId?.let {
                catalogRepository.reportEpisodeOffset(
                    episodeId = it,
                    offsetSeconds = report.offsetSeconds,
                    chapterTitle = report.chapterTitle,
                    releaseLabel = report.releaseLabel,
                )
            } == true
            val queued = !shared && store.offsetReporter is DeferredOffsetReporter
            _events.emit(
                PlayerEvent.Message(
                    "Episode $episodeNumber marked at ${(position / 1000L).formatTime()}" +
                        (if (shared) " (sent)" else if (queued) " (will send later)" else ""),
                ),
            )
        }
    }

    /** Open the calibration dialog manually (menu path) for the current target episode. */
    fun openCalibration() {
        val bundle = store.bundle.value
        val current = bundle?.target?.episode?.takeIf { it > 0 } ?: 1
        _ui.update {
            it.copy(
                calibration = CalibrationState(
                    targetEpisode = current,
                    warning = "Scrub/pause exactly where this episode starts in the packed " +
                        "file, then mark it. This helps the next viewer start in the right place.",
                ),
            )
        }
    }

    fun dismissCalibration() {
        _ui.update { it.copy(calibration = null) }
    }

    // ── Signature feature: watching → keeping ────────────────────────────────────

    /**
     * Re-attaches the cache observer to the CURRENT rendition (called on every switch).
     *
     * With the operator's downloads switch off the chip is removed rather than left clickable:
     * [KeepUiState.Unavailable] is the state this screen already renders as "no keep here".
     */
    fun refreshKeepState() {
        if (!isActiveOwner()) return
        keepJob?.cancel()
        latestSnapshot = null
        // Player review D3: keepRequested is the user-tap flag the old time-row
        // status gated on (P1-16: the gate moved with the status into the
        // time row; removal candidate 14 removed the row — it duplicated
        // the Downloads tab — and the flag now only marks whose tap the
        // keep was).
        // A new title, episode or rendition has had no tap yet — a stale
        // true from the previous title would un-silence its automatic
        // ahead-window keep. (A rendition Auto switches to mid-keep returns
        // to today's behaviour for that rendition: the adopt continues
        // engine-side and Downloads shows it.)
        _ui.update { it.copy(keepRequested = false) }
        val engine = CacheEngineHolder.engine
        val key = store.cacheKey()
        if (engine == null || key == null || !downloadsAllowed ||
            store.bundle.value?.target?.kind == "local"
        ) {
            _ui.update { it.copy(keep = KeepUiState.Unavailable, keepRequested = false) }
            return
        }
        keepJob = viewModelScope.launch {
            engine.observe(key).collect { snapshot ->
                latestSnapshot = snapshot
                _ui.update { it.copy(keep = CacheAffordance.uiStateFor(snapshot, it.keepRequested)) }
            }
        }
    }

    private var latestSnapshot: CacheSnapshot? = null

    /** The *Keep this* button. Hands engine position + already-fetched bytes, never restarts. */
    private fun currentDownloadScope(): DownloadScope {
        val sync = store.currentSyncScope()
        val target = store.bundle.value?.target
        return DownloadScope(
            season = sync?.season ?: target?.season ?: 0,
            episode = sync?.episode ?: target?.episode ?: 0,
            postId = sync?.postId ?: target?.id ?: 0,
            workId = sync?.workId ?: 0L,
            workRef = sync?.workRef ?: target?.workKey,
            workType = sync?.workType ?: target?.workType,
            localOnly = sync?.localOnly ?: false,
        ).normalized()
    }

    // ── GiveUp / external handoff helpers for the screen ────────────────────────

    fun openWithExternalPlayer() {
        val url = store.activeRendition()?.playback?.playUrl ?: return
        viewModelScope.launch { _events.emit(PlayerEvent.OpenExternalPlayer(url)) }
    }

    /**
     * 3718: "Keep waiting" on the handoff card. Clearing the card alone
     * returned to indefinite buffering — the handoff had disarmed the
     * service watchdog + rung-stall timers and cancelled every hop, so
     * nothing would ever recover or re-ask. Keep waiting now acts:
     * next print when one exists, else a fresh candidate reload (new
     * stall/watchdog/deadline clocks) — for every why, gate/rate/
     * download-only included.
     * Never a silent hang. (Back-to-details still uses dismissGiveUp:
     * leaving must not start a load behind the viewer.)
     */
    fun keepWaitingAfterGiveUp() {
        val why = _ui.value.giveUp?.second ?: return
        // Order is the fix: start the recovery load FIRST, dismiss
        // after. dismissGiveUp cancels any pending rate-limit retry —
        // dismissing first could cancel the very retry Keep waiting
        // meant to start, and the old REARM_CLOCK arm loaded nothing
        // at all (gate/rate/download-only buffered to the deadline
        // card and looped). Every arm now loads a candidate with
        // fresh stall/watchdog/deadline clocks.
        when (PlayerAuditPolicy.keepWaitingAction(why, _ui.value.canTryAnotherPrint)) {
            PlayerAuditPolicy.KeepWaitingAction.TRY_NEXT -> tryNextPrint()
            PlayerAuditPolicy.KeepWaitingAction.RETRY -> retryCurrentCandidates()
        }
        // The load paths clear the give-up themselves; this only
        // guarantees no stale card rides over the new attempt. It runs
        // after the load started, so it cannot cancel it (the retry
        // job it cancels is the pre-card pending one, already spent).
        if (_ui.value.giveUp != null) store.clearGaveUp()
    }

    /** User dismissed the giveUp card (leaving, or a stale card on READY). */
    fun dismissGiveUp() {
        // PL-14: a dismiss cancels the pending automatic retry too —
        // the viewer said no, the app must not retry behind their back.
        rateLimitRetryJob?.cancel()
        rateLimitRetryJob = null
        autoWaveJob?.cancel()
        autoWaveJob = null
        store.clearGaveUp()
        // 3856: clear UI in the same frame — store collect is async and
        // the card dialog stayed over the quality sheet meanwhile.
        _ui.update { it.copy(giveUp = null, autoWavePending = false) }
    }

    /**
     * 3856 one-dialog rule: Change quality from ANY error card clears
     * every blocking source atomically (give-up + deadline + connection)
     * before opening the sheet. Dismissing only the visible card let
     * the second card ("Taking too long") appear over/behind the panel.
     * Retry same copy stays on the card itself, position preserved by
     * the existing retry/switch paths.
     */
    fun changeQualityFromError() {
        rateLimitRetryJob?.cancel()
        rateLimitRetryJob = null
        store.clearGaveUp()
        loadRequestedAtMs = SystemClock.elapsedRealtime(); store.resetLoaderBytes(); loaderPrevBytes = 0L; loaderPrevAtMs = 0L
        startAttemptAtMs = null
        startClockPending = true
        renderedFirstFrameThisAttempt = false
        _ui.update { it.copy(firstFrameRendered = false) }
        renderedFirstFrameAtMs = null
        _ui.update {
            it.copy(giveUp = null, deadlineGiveUp = false, connectionError = null,
                startElapsedMs = 0, startRequestElapsedMs = 0)
        }
        showQualitySheet()
    }

    /** 3849: viewer chose Change quality from the connection-error card. */
    fun dismissConnectionError() {
        _ui.update { it.copy(connectionError = null) }
    }

    fun dismissSettledBanner() {
        store.clearSettledBanner()
        _ui.update { it.copy(settledBanner = null) }
    }

    override fun onCleared() {
        // Flush debounced subtitle style: exit <500ms after a
        // change must not lose it.
        if (subtitleStyleSaveJob?.isActive == true) {
            val style = _ui.value.subtitle
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO + com.raddstream.app.data.CrashRecorder.coroutineExceptionHandler("player-cleared")).launch {
                runCatching { settingsRepository.saveSubtitleStyle(style) }
            }
        }
        // The loader dies with the screen: no staged commit may land after exit.
        cancelStagedSwitch()
        rememberResume()
        tickerJob?.cancel()
        keepJob?.cancel()
        settingsJob?.cancel()
        bingeResolveJob?.cancel()
        bingePrefetchJob?.cancel()
        // Video-audit #2 (27 Nov 2026): releasing the controller alone
        // does NOT stop playback — the player lives in the
        // MediaSessionService, and a released controller leaves its
        // ExoPlayer playing with no UI, which is how the Madani audio kept
        // playing after Back to the Live TV grid. Stop the session player
        // first (after rememberResume, so the position is banked before
        // the stop resets it), then release the controller.
        // 31 Dec 2026: stop alone left a READY item + media
        // notification showing a ready/running video after exit,
        // and the async controller stop raced the release below.
        // Close through the store (service stops, clears items,
        // drops the notification, stops itself); gate on media
        // ownership too, so a stacked Detail claiming control
        // without loading media cannot strand this title playing.
        if (isActiveOwner() || PlayerOwnership.isMediaOwner(ownerId)) {
            store.requestClose()
            runCatching { controller?.pause() }
            runCatching { controller?.stop() }
            runCatching { controller?.clearMediaItems() }
        }
        PlayerOwnership.release(ownerId)
        _player.value = null
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        super.onCleared()
    }

    companion object {
        const val RESUME_PROMPT_THRESHOLD_MS = 10_000L
        const val MAX_SUBTITLE_BYTES = 4_000_000

        /** At most one local history write per this interval; a forced stop always writes. */
        const val HISTORY_WRITE_INTERVAL_MS = 5_000L

        /** REA #3: a slider drag saves its sync offsets once, not once per frame. */
        const val SYNC_PREFS_SAVE_DEBOUNCE_MS = 500L

        /** PL-14 (7 Dec 2026): the wait before the one automatic retry after a rate-limit refusal. */
        const val RATE_LIMIT_AUTO_RETRY_MS = 5_000L
    }
}

/** Long → "h:mm:ss" / "m:ss" — top-level so both ViewModel and UI can reuse it. */
fun Long.formatTime(): String {
    val totalSeconds = coerceAtLeast(0L) / 1000
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) "%d:%02d:%02d".format(java.util.Locale.US, hours, minutes, seconds)
    else "%d:%02d".format(java.util.Locale.US, minutes, seconds)
}

/** What the screen must route elsewhere (next-episode bundle, external hand-off). */
sealed class PlayerEvent {
    data class Message(val text: String) : PlayerEvent()
    /**
     * Like [Message], but the screen offers Undo: the viewer just lost a
     * download they may still want. Smart Downloads' auto-delete of a
     * finished episode is the only sender today.
     */
    data class MessageWithUndo(val text: String) : PlayerEvent()
    data class PlayNextEpisode(val workKey: String?, val postId: Int?, val season: Int, val episode: Int) : PlayerEvent()
    data class OpenExternalPlayer(val url: String) : PlayerEvent()
    /**
     * REA #1: a post-play preview tile was tapped — open that title's
     * Detail. The screen owns the navigation; the VM only names the post.
     */
    data class OpenPost(val postId: Int) : PlayerEvent()
    /**
     * MX #7 — Kids Lock: the unlock FAB was tapped while kids mode is on.
     * The screen raises the PIN pad on this; the PIN's success unlocks
     * through [PlayerViewModel.unlockWithKidsPin].
     */
    data object RequestKidsPin : PlayerEvent()
}

@OptIn(UnstableApi::class)
internal object TrackMapper {

    /** Rows for the audio/text selection sheets, rebuilt from the controller's [Tracks]. */
    fun options(tracks: Tracks, trackType: Int, typeDisabled: Boolean = false): List<TrackUiOption> {
        val out = ArrayList<TrackUiOption>()
        // 3849: fallback numbering is GLOBAL across groups. Per-group
        // i+1 made every single-track group "Audio 1"; dedupeTrackRows
        // then merged them by label and kept the selected (English)
        // row — the untagged Japanese row vanished and selection
        // "stayed English" (Dragon Ball).
        var ordinal = 0
        // Shared-tag context: every dub stamped "en" with Hindi /
        // English labels — label language is the row truth.
        val tagCounts = tracks.groups.filter { it.type == trackType }
            .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it).language } }
            .groupingBy { AudioTrackMatcher.canonicalLanguageCode(it) }.eachCount()
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != trackType) return@forEachIndexed
            for (i in 0 until group.length) {
                ordinal++
                val format = group.getTrackFormat(i)
                val fallback = if (trackType == C.TRACK_TYPE_AUDIO) "Sound $ordinal" else "Subtitle $ordinal"
                out.add(
                    TrackUiOption(
                        id = "g$groupIndex-t$i",
                        group = group.mediaTrackGroup,
                        trackIndex = i,
                        // A track's own label, else its language, else the
                        // numbered fallback — but never a placeholder: a muxer
                        // writes "und" for an unrecorded language, and a bare
                        // "und" as the row's label is the same leak as the
                        // catalog's "Unknown". Video-audit #17 (27 Nov 2026):
                        // a muxer-generated id ("audio_0") is the same leak —
                        // it falls through to the language's real name
                        // ("Urdu") before the numbered fallback, so no sheet
                        // or status line ever prints an internal id.
                        // 3677 truth: declared language wins over a
                        // contradictory muxer label (eng labelled
                        // "Hindi" must not claim Hindi, or vice versa).
                        label = ((if (
                            (tagCounts[AudioTrackMatcher.canonicalLanguageCode(format.language)] ?: 0) > 1
                        ) {
                            AudioTrackMatcher.languageCodeFromLabel(format.label?.toString())
                                ?.takeIf {
                                    it != AudioTrackMatcher.canonicalLanguageCode(format.language)
                                }?.let { AudioTrackMatcher.displayName(it) }
                        } else {
                            null
                        }) ?: AudioTrackMatcher.displayAudioName(
                            format.language, format.label?.toString(),
                        ) ?: AudioTrackMatcher.displayableLanguageTag(format.language)
                            ?: fallback) + com.raddstream.app.player.trackLabelSuffix(
                            TrackUiOption(
                                id = "", group = group.mediaTrackGroup, trackIndex = i,
                                label = "", language = format.language,
                                supported = true, selected = false,
                                rawLabel = format.label?.toString(),
                                roleFlags = format.roleFlags,
                                channelCount = format.channelCount,
                            ),
                        ),
                        language = format.language,
                        rawLabel = format.label?.toString(),
                        roleFlags = format.roleFlags,
                        channelCount = format.channelCount,
                        codecs = format.codecs,
                        // allowExceedsCapabilities: a 5.1 Hindi track on a stereo
                        // device is playable (downmixed), not "unsupported".
                        // A disabled text type reports unsupported for every
                        // row — that must not trap the viewer in Off; picking
                        // a row re-enables the renderer.
                        supported = typeDisabled || group.isTrackSupported(i, true),
                        selected = group.isTrackSelected(i),
                    ),
                )
            }
        }
        return out
    }

    /** A1: the selected video track's Format — height/bitrate of the variant actually playing; null when no video track is selected. */
    fun selectedVideoFormat(tracks: Tracks): Format? {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) return group.getTrackFormat(i)
            }
        }
        return null
    }

    /** Selected video fps for frame-stepping math; null when unknown (Format.frameRate field). */
    fun selectedVideoFrameRate(tracks: Tracks): Float? {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) {
                    val rate = group.getTrackFormat(i).frameRate
                    if (rate > 0f) return rate
                }
            }
        }
        return null
    }
}

/**
 * The language a live track pick writes back to Settings, or null when the pick
 * says nothing about the standing preference. A picked track's language is the
 * viewer's choice for this show and the next visit; turning subtitles off is
 * viewing-scoped — it must not delete the stored language, or the next episode
 * would start silent for a viewer who wants Hindi. A track with no language tag
 * has nothing to persist either.
 *
 * Top-level (not a ViewModel member) so the unit test can call it directly — the
 * ViewModel's eight injected deps have no fakes anywhere in the repo.
 */
internal fun persistedLanguageFor(option: TrackUiOption?): String? {
    if (option == null) return null
    // Lane4: placeholders are not a language. Persisting "unknown"
    // made it the standing preference and reverted the manual pick.
    val tagged = option.language?.trim()?.takeIf {
        it.isNotEmpty() && it.lowercase() !in setOf("und", "unknown", "n/a", "off", "player default")
    }
    if (tagged != null) return tagged
    // 3831 + Lane4: label-only track ("[EN]", "Multi Audio
    // (Japanese)", "Audio - Hindi") — persist the one canonical code
    // the label unambiguously names, never the raw label, and
    // nothing when it names none or two languages.
    return AudioTrackMatcher.languageCodeFromLabel(option.label)
}

/**
 * Perf: the binge-preload tick's network re-probe cadence. First
 * tick always probes; after that at most once per
 * [PRELOAD_NET_REFRESH_MS]. A clock that went backwards (never
 * for elapsedRealtime, cheap to guard) re-probes.
 */
internal const val PRELOAD_NET_REFRESH_MS: Long = 5_000L

internal fun preloadNetRefreshDue(
    lastNetClass: NetworkClass?,
    lastProbeAtMs: Long,
    nowMs: Long,
): Boolean = lastNetClass == null || nowMs < lastProbeAtMs ||
    nowMs - lastProbeAtMs >= PRELOAD_NET_REFRESH_MS

/**
 * 3902: identity of the episode being watched for Next planning —
 * work + post + S/E only, never session/address/quality, so a
 * same-episode reload keeps its prepared Next. Null when no episode
 * is named (movie/deep link); callers fall back to a bundle key.
 */
internal fun bingeEpisodeKey(
    workKey: String?,
    postId: Int,
    season: Int,
    episode: Int,
): String? {
    if (episode <= 0) return null
    if (workKey.isNullOrBlank() && postId <= 0) return null
    return "ep:${workKey.orEmpty()}:$postId:$season:$episode"
}

/**
 * 3902 stale guard: [preparedSeason]/[preparedEpisode] is a real
 * successor of the current episode — later in the same season
 * (skipped/missing episodes allowed), or any episode of a later
 * season. Same/earlier is stale and must never publish as Next.
 */
internal fun isPreparedSuccessor(
    currentSeason: Int,
    currentEpisode: Int,
    preparedSeason: Int,
    preparedEpisode: Int,
): Boolean {
    if (currentEpisode <= 0 || preparedEpisode <= 0) return false
    val curSeason = currentSeason.coerceAtLeast(0)
    val prepSeason = preparedSeason.coerceAtLeast(0)
    return prepSeason > curSeason ||
        (prepSeason == curSeason && preparedEpisode > currentEpisode)
}

/** One release row reduced to what the movie refresh pick needs. */
internal data class MovieReleaseCandidate(
    val id: Int,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val handles: List<String>,
)

/**
 * 3902: which release a movie more-recipes refresh re-asks for, from
 * postId alone. The playing plan's own release wins; else the print
 * carrying the active handle; else a same-band movie print; else the
 * first movie print (no S/E). Episode prints never qualify, and a
 * known current release is honoured even when detail fetch failed
 * (empty candidates). Null = nothing honest to refresh.
 */
internal fun pickMovieRefreshReleaseId(
    currentReleaseId: Long?,
    activeHandle: String?,
    qualityBand: String?,
    candidates: List<MovieReleaseCandidate>,
): Int? {
    val moviePrints = candidates.filter {
        it.id > 0 && (it.season == null || it.season <= 0) &&
            (it.episode == null || it.episode <= 0)
    }
    currentReleaseId?.takeIf { it > 0 && it <= Int.MAX_VALUE }?.toInt()?.let { current ->
        if (moviePrints.isEmpty() || moviePrints.any { it.id == current }) return current
    }
    if (!activeHandle.isNullOrBlank()) {
        moviePrints.firstOrNull { activeHandle in it.handles }?.let { return it.id }
    }
    if (!qualityBand.isNullOrBlank()) {
        moviePrints.firstOrNull {
            com.raddstream.app.player.recipe.RecipePlan.sameBandHeight(
                it.resolution, qualityBand,
            )
        }?.let { return it.id }
    }
    return moviePrints.firstOrNull()?.id
}

/**
 * What one `/api/v1/stream` lookup established: the body if there was one, the status if the
 * transport answered, and [noAnswer] when nothing came back at all. See
 * `viewmodel/AdultPolicy.serverAnswerFor` for what each combination is allowed to conclude.
 */
data class HandleProbe(
    val response: com.raddstream.app.network.models.StreamResponse?,
    val httpStatus: Int?,
    val bodyClaimsSuccess: Boolean?,
    val noAnswer: Boolean,
) {
    val answer: AdultPolicy.ServerAnswer
        get() = AdultPolicy.serverAnswerFor(httpStatus, response?.success ?: bodyClaimsSuccess, noAnswer)
}

/** The only wording a refused successor may get. No title, no handle, no upstream address. */
private const val NEXT_UNAVAILABLE = "The next episode isn't available."

/**
 * P2-3 (audit B-20): how long a double-tap ripple stays accumulable — a
 * second double-tap on the same side inside this window adds its seconds
 * to the pill instead of replacing it. Matches the 900 ms lifetime
 * PlayerScreen clears the ripple on.
 */
internal const val RIPPLE_ACCUMULATION_WINDOW_NS = 900_000_000L

/**
 * P0 seek (30 Dec 2026): a target at/inside the buffered edge
 * (1 s tolerance, the same edge the reload paths use) is already
 * in hand — seeking there must be a direct Media3 seek, never a
 * whole-print reload. Backward targets satisfy this by
 * construction (buffered edge is ahead of the playhead). Pure.
 */
internal fun seekTargetInBuffer(targetMs: Long, bufferedMs: Long): Boolean =
    targetMs <= bufferedMs + 1_000L

/** Short recovery deadline for a direct seek on a Range-hang host. */
internal const val DIRECT_SEEK_RECOVERY_DEADLINE_MS: Long = 1_500L

/**
 * True when a direct seek on a direct progressive print has had
 * its short chance and not landed: still buffering past
 * [DIRECT_SEEK_RECOVERY_DEADLINE_MS] (the Range request hung —
 * position reports the requested target while buffering, so
 * distance proves nothing), or READY but still far from the
 * target past the deadline (seek adjustment dropped it).
 * [hangSinceMs] is zero unless the seek was direct on that shape,
 * and must belong to the current pending seek — a stale clock
 * from an earlier seek never shortens a later resume/scrub.
 * Manifest/proxy/local and banked seeks keep the longer
 * [ResumeGuard.seekRecoveryDue] windows. Pure.
 */
internal fun directSeekRecoveryDue(
    targetMs: Long,
    positionMs: Long,
    pendingSinceMs: Long,
    hangSinceMs: Long,
    nowMs: Long,
    buffering: Boolean,
): Boolean {
    if (hangSinceMs <= 0L || pendingSinceMs <= 0L) return false
    if (hangSinceMs < pendingSinceMs || nowMs < hangSinceMs) return false
    if (nowMs - hangSinceMs < DIRECT_SEEK_RECOVERY_DEADLINE_MS) return false
    if (buffering) return true
    return kotlin.math.abs(positionMs - targetMs) > 5_000L
}

/**
 * Load play intent (28 Dec 2026): only a same-episode quality
 * switch keeps the viewer's paused state. Every explicit new
 * title/episode load plays, even if the previous episode was
 * paused or still loading. Pure.
 */
internal fun loadPlayWhenReady(isQualitySwitch: Boolean, controllerPlayWhenReady: Boolean?): Boolean =
    if (isQualitySwitch) controllerPlayWhenReady ?: true else true

/**
 * Minted-copy load intent (31 Dec 2026 first-tap-paused flaw): the
 * explicit Play/pause intent owns the load. The controller's
 * playWhenReady at mint completion is NOT intent — arm/handleLoad
 * paused the outgoing item, so it reads false during an explicit
 * start and the minted copy sat paused at 0:00 until a second tap.
 * A viewer who paused (intent false) stays paused. Pure.
 */
internal fun mintedLoadPlayWhenReady(
    explicitPlayIntent: Boolean,
    controllerPlayWhenReady: Boolean?,
): Boolean = explicitPlayIntent

// Mint identity reset (29 Dec 2026): a freshly minted copy
// replaces the playback identity wholesale. Only the handle
// (streamId, the staging identity every store map keys on)
// and the viewer label survive from the previous copy.
// Expiry comes from this mint's own TTL, container from
// this recipe, seekable/range from this mint's probe, and
// DRM, backups, score, kind and playability start unknown:
// inheriting any of them described a copy that is no longer
// playing and contradicted the minted URL beside them.
// Pure: no player, no network, JVM-testable.
internal fun mintedPlaybackInfo(
    current: PlaybackInfo,
    minted: com.raddstream.app.player.recipe.MintedRecipe,
    declaredProtocol: String?,
): PlaybackInfo = PlaybackInfo(
    playUrl = minted.fileUrl,
    streamId = current.streamId,
    label = current.label,
    requiresHttps = false,
    protocol = directVideoProtocol(minted.fileUrl, declaredProtocol),
    container = minted.recipe.container,
    mimeType = directVideoMime(minted.fileUrl, declaredProtocol),
    httpHeaders = minted.headers,
    seekable = minted.rangeSupported,
    acceptsRanges = minted.rangeSupported,
    resumable = minted.rangeSupported == true,
    corsOpen = false,
    // Always stamped from the effective TTL: unknown TTL
    // used to stamp null, which reads as durable forever.
    expiresAt = minted.expiresAtEpochSeconds(),
    ephemeral = true,
    score = 0,
    kind = null,
    playabilityWire = null,
    drm = null,
    backupStreamIds = emptyList(),
    host = minted.recipe.host,
    separateAudioUrl = minted.audioUrl,
)

// Subtitle async identity (29 Dec 2026): a fetch may land
// only while its generation is still the latest subtitle
// act and the bundle it was asked for is still installed.
// Generation 0 was never issued, so it never lands. Pure.
internal fun subtitleLoadIsCurrent(
    capturedGeneration: Long,
    currentGeneration: Long,
    capturedBundleKey: String,
    currentBundleKey: String,
): Boolean =
    capturedGeneration > 0L &&
        capturedGeneration == currentGeneration &&
        capturedBundleKey == currentBundleKey

// Episode lookup kind (29 Dec 2026): Next probes past a
// proven Missing episode only. Found ends the probe with
// the successor; Transient ends it with no successor, so a
// failed fetch never silently skips the wanted episode.
internal enum class EpisodeLookupKind { FOUND, MISSING, TRANSIENT }

internal fun episodeProbeMayContinue(kind: EpisodeLookupKind): Boolean =
    kind == EpisodeLookupKind.MISSING

// Give-up auto-wave identity (30 Dec 2026, episode E2 load
// failure): the silent next-batch wave may fire whenever Retry
// itself could resolve a post — carry scope first, then the
// bundle target. The old gate read only the ACTIVE handle's
// staged scope, so a failover hop onto a scope-less handle
// (rank/backup hop, evicted staging) disarmed the wave and the
// first exhausted batch showed Retry/Next/Change while more
// copies existed. 0/null is "no post", never a wave. Pure.
internal fun autoWavePostId(carryScopePostId: Int?, bundleTargetId: Int?): Int? =
    carryScopePostId?.takeIf { it > 0 } ?: bundleTargetId?.takeIf { it > 0 }

// Batch D download-current pin (29 Dec 2026): a redirector
// address names the handle copy actually playing (primary or
// backup); a recipe plan beside it is a fallback pool, never
// the playing copy. A minted/direct address is the plan copy.
// Pure.
internal fun downloadPlanForPlayingCopy(
    playUrl: String?,
    stagedPlan: com.raddstream.app.player.recipe.RecipePlan?,
    bundlePlan: com.raddstream.app.player.recipe.RecipePlan?,
): com.raddstream.app.player.recipe.RecipePlan? =
    if (playUrl?.contains("/api/v1/stream") == true) {
        null
    } else {
        stagedPlan ?: bundlePlan
    }

// Batch D snapshot languages: selected first, then this copy's
// proven tracks, then plan languages; canonical de-dupe so
// Hindi/hi never list twice. Pure.
internal fun downloadSnapshotLanguages(
    selected: String?,
    trackLanguages: List<String>,
    planLanguages: List<String>,
): List<String> {
    val seen = HashSet<String>()
    return (listOfNotNull(selected) + trackLanguages + planLanguages)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .filter { language ->
            val key = com.raddstream.app.player.AudioTrackMatcher
                .canonicalLanguageCode(language) ?: language.lowercase()
            seen.add(key)
        }
}

// Batch D local scope: the download row's persisted scope is
// the file identity truth; the STAGED target episode wins
// season/episode (a pack row saved for E1 must open E3 when E3
// was asked for). Pure.
internal fun localScopeForDownloadRow(
    rowScope: DownloadScope?,
    staged: PlayerSessionStore.SyncScope?,
): PlayerSessionStore.SyncScope? {
    val row = rowScope?.normalized()
    if (row == null || !row.isKnown) return staged
    val workRef = row.workRef ?: staged?.workRef
        ?: row.postId.takeIf { it > 0 }?.let { "local-post:$it" }
        ?: row.workId.takeIf { it > 0L }?.let { "local-work:$it" }
        ?: return staged
    return PlayerSessionStore.SyncScope(
        workRef = workRef,
        season = staged?.season?.takeIf { it > 0 } ?: row.season,
        episode = staged?.episode?.takeIf { it > 0 } ?: row.episode,
        postId = row.postId.takeIf { it > 0 } ?: staged?.postId ?: 0,
        workType = row.workType ?: staged?.workType,
        workId = row.workId.takeIf { it > 0L } ?: staged?.workId ?: 0L,
        localOnly = row.localOnly || staged?.localOnly == true ||
            row.workRef == null,
    )
}

// Playlist derivation (30 Dec 2026): v1 detail guide is per-episode
// rows (episodeCount stays 0), v2 guide is season totals. Union every
// enumerated source — guide rows, option groups, releases — so the
// fullscreen list shows ALL season episodes incl. absolute numbering
// (S2 = E53..); totals only fill 1..count when nothing enumerates. Pure.
internal fun seasonEpisodesFrom(
    detail: com.raddstream.app.network.models.PostDetail,
    season: Int,
): List<Int> {
    if (season <= 0) return emptyList()
    val enumerated = sortedSetOf<Int>()
    detail.episodeGuide.filter { it.season == season && it.episode > 0 }
        .forEach { enumerated += it.episode }
    detail.optionGroups.forEach { group ->
        val groupSeason = group.season?.filter { it.isDigit() }?.toIntOrNull()
        val groupEpisode = group.episode?.filter { it.isDigit() }?.toIntOrNull()
        if (groupSeason == season && groupEpisode != null && groupEpisode > 0) {
            enumerated += groupEpisode
        }
    }
    detail.releases.forEach { release ->
        val ep = release.episodeNumber
        if (release.seasonNumber == season && ep != null && ep > 0) enumerated += ep
    }
    if (enumerated.isNotEmpty()) return enumerated.toList()
    val total = detail.episodeGuide.filter { it.season == season }
        .maxOfOrNull { maxOf(it.episodeCount, it.enumeratedEpisodeCount) } ?: 0
    return if (total > 0) (1..total).toList() else emptyList()
}


/** Episode-switch language gate (30 Dec 2026): a copy matches when
 *  no language is wanted, its languages are unknown, or it carries
 *  the wanted language (Hindi/Urdu pair included). Known-other
 *  never matches. Pure. */
internal fun episodeAudioMatches(wanted: String?, languages: List<String>): Boolean {
    val wire = com.raddstream.app.network.models.WireText
    val audio = wire.normalizeLanguage(wanted) ?: return true
    val known = wire.normalizedLanguages(languages)
        .filter { it !in setOf("dual", "multi", "dual audio") }
    if (known.isEmpty()) return true
    val accepted = setOfNotNull(audio, wire.audioFallbackLanguage(audio))
    return known.any { it in accepted }
}
