package com.raddstream.app.viewmodel

import android.content.ComponentName
import android.content.Context
import android.os.StatFs
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.DeviceIdentity
import com.raddstream.app.data.PreferredPrintStore
import com.raddstream.app.data.ResumeIdentityPurge
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import com.raddstream.app.data.cache.CacheCoordinator
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.KeepIdentity
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.cache.ReuseDecision
import com.raddstream.app.data.cache.SmartDownloadAdoption
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadResult
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DeviceDownloadsRepository
import com.raddstream.app.data.downloads.DeviceResumeOutcome
import com.raddstream.app.data.downloads.DownloadMetadataSnapshot
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DownloadedLocalQuery
import com.raddstream.app.data.downloads.DownloadedLocalResolver
import com.raddstream.app.data.downloads.DownloadSpeed
import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.di.CacheScope
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.diagnostics.PostHealthOutcome
import com.raddstream.app.images.ImageSizingPolicy
import com.raddstream.app.network.ApiOutcome
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.apiFailureCause
import com.raddstream.app.network.classifyApiCall
import com.raddstream.app.network.friendlyNetworkError
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.network.models.isFutureDated
import com.raddstream.app.network.models.parseCastNames
import com.raddstream.app.network.streamRedirectUrl
import com.raddstream.app.network.withVipPass
import com.raddstream.app.player.AdoptRequest
import com.raddstream.app.player.CacheAffordance
import com.raddstream.app.player.CacheEngineHolder
import com.raddstream.app.player.CacheSessionKey
import com.raddstream.app.player.AutoDefaultQuality
import com.raddstream.app.player.DataSaver
import com.raddstream.app.player.DownloadAdTriggers
import com.raddstream.app.player.bandHeight
import com.raddstream.app.player.classifyOfflineSidecars
import com.raddstream.app.player.resolveStagedStart
import com.raddstream.app.player.KeepResult
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.LanguageDefaults
import com.raddstream.app.player.LadderRung
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackService
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.PlaybackCache
import com.raddstream.app.player.PreviewRequest
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.SubtitleTrackInfo
import com.raddstream.app.player.recipeSubtitleTracks
import com.raddstream.app.player.recipe.MintedRecipe
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipeReporter
import com.raddstream.app.player.recipe.MintWarmSource
import com.raddstream.app.player.recipe.MintWarmStore
import com.raddstream.app.player.recipe.OkHttpRecipeTransport
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.prewarmQueuePlan
import com.raddstream.app.player.recipe.PrewarmLevel
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.player.recipe.mintWarmJoinReusable
import com.raddstream.app.player.recipe.mintWarmScopeKey
import com.raddstream.app.player.recipe.mintWarmWinnerAudioLanguages
import com.raddstream.app.player.recipe.mintWarmWinnerSubtitleLanguages
import com.raddstream.app.player.recipe.ladderPlayUsesPrintPath
import com.raddstream.app.player.recipe.isPlanLessRecipeCopy
import com.raddstream.app.player.recipe.candidateFallbackAllowed
import com.raddstream.app.player.recipe.shouldRaceRecipePlan
import com.raddstream.app.player.recipe.RecipeWavePolicy
import com.raddstream.app.player.recipe.raceRecipeWaves
import com.raddstream.app.repository.CacheRepository
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.FavoritesRepository
import com.raddstream.app.repository.FollowedSeriesRepository
import com.raddstream.app.repository.TitleFeedbackRepository
import com.raddstream.app.repository.V2DetailResult
import com.raddstream.app.repository.V2PlayResult
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

data class DetailUiState(
    val post: PostDetail? = null,
    /**
     * F9 (Batch B): the list row this detail was opened from, when the
     * detail call itself failed. The error screen names the title and shows
     * its poster from this row instead of a bare "Couldn't load this
     * title" — the row is the server's own, minutes old, and it is never a
     * substitute for the detail: no Play, no prints, only the name and the
     * way back. Null when the row was never in this process's cache (a
     * deep link, or a cold start straight to detail).
     */
    val fallbackPost: Post? = null,
    /**
     * Feel-instant S4: the title this screen was opened from, as a detail
     * — painted the moment the tap lands, before any network call. The
     * header (title, poster, year, type) is real content from the list
     * row the viewer just saw; only the body (links, prints, episodes)
     * skeletons until the fetch lands. Cleared when the real detail
     * arrives; kept when the fetch fails, so the error branch still has
     * its header through [fallbackPost].
     */
    val optimisticDetail: PostDetail? = null,
    val layout: ReleaseLayout? = null,
    /**
     * P2 cast (Nov 2026): the cast row's photos, name → TMDb w185 photo
     * URL. A name mapped to null has no photo (no TMDb match, or no
     * profile photo) and renders an initials circle; a name absent from
     * the map has not resolved yet and renders initials too. Empty until
     * [loadCastPhotos] runs after a detail load — a 503 while resolving
     * leaves entries absent, never an error state on this page.
     */
    val castPhotos: Map<String, String?> = emptyMap(),
    val isLoading: Boolean = true,
    val isFavorite: Boolean = false,
    /**
     * E2 slice 2: the "Notify me" bell. True when this work's handle is on
     * the follow list — the daily worker then watches it for a newer
     * season/episode. False for a title with no handle: the bell is hidden
     * there, because a follow with nothing to name the work by could never
     * be checked.
     */
    val isFollowed: Boolean = false,
    /**
     * REA #2 (Netflix, Nov 2026): this title's thumbs vote, 1 (liked),
     * -1 (disliked), 0 (no opinion) — the Detail row's Like/Dislike
     * state, observed from [TitleFeedbackRepository]. A vote feeds the
     * "For you" ranker on the next Home load; it never changes this page.
     */
    val titleThumb: Int = 0,
    /**
     * REA #2: the "97% Match" for this title from the "For you" row on
     * screen ([MatchScoreStore]), or null when no row scored it — a
     * Detail opened from Search, or a cold start straight here, paints
     * no %. Read once when the detail lands; a Home recompute while
     * this page is open does not rewrite it.
     */
    val matchPercent: Int? = null,
    val error: String? = null,
    /**
     * MX #7 — Kids Lock: when on, this detail shows only kid-appropriate
     * titles — the ViewModel refuses the rest (see [DetailViewModel]) and
     * the screen renders the blocked branch instead of the title.
     */
    val kidsMode: Boolean = false,
    /**
     * MX #7 — Kids Lock: true when the loaded title is not kid-appropriate.
     * The screen shows "Not available in Kids Mode" with a way back — no
     * title, no poster, no Play, no retry.
     */
    val kidsBlocked: Boolean = false,
    val actionMessage: String? = null,
    // Perf (29 Dec 2026): the live download banner + progress used to
    // ride here, so every percent/bytes tick copied the whole state
    // and recomposed the whole Detail page. They now live in
    // [DetailDownloadProgressState] on their own flow, read only by
    // the button morph, the progress row and the quality sheet.
    /** One row per quality band, as the server collapsed them. Empty until it has any. */
    val ladder: LadderForScope = LadderForScope.EMPTY,
    /**
     * The viewer's regional-dub preference ([UserRegion]), mirrored so the
     * quality card can lead with the viewer's own audio (audit #32).
     * [UserRegion.DEFAULT] until DataStore answers.
     */
    val region: String = UserRegion.DEFAULT,
    /**
     * Language poster session audio ("tamil"), from the route
     * arg the tapped card carried. Null on an ordinary open.
     * Session-only — it steers this Detail's warm/detail audio
     * and is never written over the stored preference.
     */
    val openAudioLanguage: String? = null,
    /**
     * Effective subtitle pick (player CC default seed). Detail
     * itself shows audio only; subtitles live in player CC.
     */
    val openSubtitleLanguage: String? = null,
    /** The ladder is always the whole work's now: the per-episode quality
     * cards left with the episode rows (detail redesign, Nov 2026), and a
     * series picks its picture in the player. The per-episode ladder for
     * in-player switching is resolved on demand instead — see
     * [DetailViewModel.ladderForEpisode] (2-button detail, P1 fix). */
    /** null / [LadderForScope.AUTO] = let the ladder's own pointer choose the rung. */
    val selectedBand: String? = LadderForScope.AUTO,
    /**
     * Season quality switch (Dec 2026): the band this viewer picked
     * for ONE episode (from its row chip or its play sheet), keyed by
     * (season, episode). An episode's own pick outranks the
     * whole-work [selectedBand]; Auto clears it (back to the work
     * pick). Only the pick is stored — the ladder decides whether it
     * still names a playable rung on that episode.
     */
    val episodeBandPrefs: Map<Pair<Int, Int>, String> = emptyMap(),
    /**
     * APP-02 (Phase 4): the selector's chips, as playable options in
     * ladder order — one per verified-active band (locked bands included;
     * dead bands and provider pages omitted). Empty until the ladder
     * lands, and empty when the title has no playable qualities — then
     * the selector hides itself. Published by
     * [DetailViewModel.publishPrimaryActions] from the same scope Play
     * uses, so the chips and the tap can never disagree.
     */
    val qualityOptions: List<QualityOption> = emptyList(),
    /** APP-02: the bands among [qualityOptions] this viewer may not take — greyed with a lock, never hidden. */
    val lockedQualityBands: Set<String> = emptySet(),
    /** The ledger's answer, mirrored so the quality gate and its upsell read one fact. */
    val vip: Boolean = false,
    /** True when this title has 4K/1080p sources that the current viewer cannot play. */
    val premiumSourcesLocked: Boolean = false,
    /**
     * Why this title cannot be played, in the viewer's own words — null
     * when it can. The detail page paints this instead of a bare "not
     * available": no sources at all, only VIP copies, or no working
     * source. Computed in [DetailViewModel.publishViewerContent] from
     * the ungated layout and the gated one, so it follows entitlement
     * changes without a reload.
     */
    val deadEndReason: String? = null,
    /**
     * Detail review (Nov 2026, P1): the dead end's Download target — the
     * best-ranked print this viewer may actually keep (see
     * [deadEndKeepPrint]). Null when no print qualifies, so the button
     * disables instead of offering a download that cannot start.
     * Computed in [DetailViewModel.publishViewerContent] beside
     * [deadEndReason], so the two can never disagree.
     */
    val deadEndKeepPrint: RankedPrint? = null,
    /**
     * Handles of downloads already on this device (READY rows only),
     * so an episode row can say it is downloaded without asking the
     * store on every frame. A handle is the stream id a print or rung
     * keeps by — the same string [DeviceDownload.handle] carries.
     */
    val downloadedHandles: Set<String> = emptySet(),
    /**
     * Detail review (Nov 2026, P1): handles of downloads moving on this
     * device right now (QUEUED or DOWNLOADING rows), so an episode row
     * can say "Downloading" while its keep runs — a PAUSED row is not
     * moving, so it stays unmarked. Same handle shape as
     * [downloadedHandles], collected in the same pass.
     */
    val downloadingHandles: Set<String> = emptySet(),
    /** Saved/active downloads on this device (Premium free-limit count). */
    val savedDownloadCount: Int = 0,
    /** The latest scope this device stopped in, if any — the Resume button. */
    val resume: ResumePoint? = null,
    /** True when the Resume button has a print to play; false shows plain Play. */
    val resumePlayable: Boolean = false,
    /**
     * True once the resume lookup has answered — including "never watched".
     * Session 123 (DE-1): `resume` being null is ambiguous (not loaded yet,
     * or never watched), and autoplay must not decide until it knows which.
     * False until [loadResume] settles, on every path out of it.
     */
    val resumeLoaded: Boolean = false,
    /** Per-episode progress, keyed by (season, episode) — the marks on episode rows. */
    val episodeProgress: Map<Pair<Int, Int>, EpisodeProgress> = emptyMap(),
    /**
     * What this viewer can actually watch of this title, as a pill.
     * "VIP" for a VIP viewer or a title whose better copies need VIP,
     * "Free · up to X" for a free viewer with nothing locked, null when
     * the title has no prints at all — then "no playable releases" says
     * it instead — and null when the gate is off, because everything is
     * included and there is nothing to flag.
     */
    val includedPill: String? = null,
    /**
     * 2-button detail (Nov 2026): the open quality sheet, or null when
     * closed. DOWNLOAD still opens one (choosing a file to save needs a
     * choice); APP-02 (Phase 4) added the selector chips above the
     * buttons and a BROWSE sheet that only picks a band, so the PLAY
     * sheet is no longer opened from this page. The two buttons never
     * ask twice.
     */
    val qualitySheet: QualitySheetState? = null,
    /**
     * 2-button detail (Nov 2026): true between a Play tap and the player
     * opening (or a plain failure message). The second tap is ignored
     * while it is true, and the button reads "Starting…".
     */
    val playStarting: Boolean = false,
    /**
     * Team A (24 Dec 2026): a Play tap on the instant (cached-row) header
     * while the full detail is still loading. The tap is remembered, the
     * button reads Preparing, and [DetailViewModel] fires it the moment
     * layout + resume + playability land — Play never waits for the body
     * (cast/similar/synopsis) and never dies as a no-op tap.
     */
    val playPending: Boolean = false,
    /**
     * A Download tap on the instant (cached-row) header while the full
     * detail is still loading — the Play queue's twin. The tap is
     * remembered, the pill reads Preparing the same frame, and
     * [DetailViewModel] fires it the moment the layout lands; it never
     * dies as a grey no-op tap.
     */
    val downloadPending: Boolean = false,
    /**
     * DT-1 (round 2): determinate resolve progress for the Play button —
     * the fraction [PlayResolveStage] published (0.20 preparing, 0.55
     * finding the best copy, 0.85 starting playback), or null when no
     * Play tap is in flight. Stage fractions only — never a timer, never
     * faked: a stage publishes only after it actually completed.
     */
    val playProgress: Float? = null,
    /** DT-1: the stage's plain-words label, painted on the Play button while it resolves. */
    val playStage: String? = null,
    /**
     * DT-3 (round 2): the season the Detail page's episode row shows.
     * Defaults to the next episode's season (see [defaultEpisodeRowSeason]);
     * a chip tap overrides it until the title reloads.
     */
    val episodeRowSeason: Int? = null,
    /**
     * Season-search (24 Dec 2026): the season this Detail IS, in
     * the header — "Breaking Bad — Season 2". Set when a Search
     * season card opened the page, and follows every family-rail
     * pick after that. Null when opened as the family (Home card):
     * the header stays the plain title until a season is picked.
     */
    val seasonIdentity: Int? = null,
    /** DT-3: the next episode to watch, for the episode row's "next" mark. */
    val nextEpisode: Pair<Int, Int>? = null,
    /**
     * 2-button detail (Nov 2026): the local file for each downloaded
     * handle (READY rows with a localUri), so a "✓ Downloaded" button
     * can play the saved file instead of starting a new download.
     */
    val downloadedLocalUris: Map<String, String> = emptyMap(),
    /**
     * 2-button detail (Nov 2026): the two buttons, computed in
     * [DetailViewModel.publishPrimaryActions] from the same state the
     * decision tree reads — so the label, the enabled state and what
     * the tap does can never disagree.
     */
    val playLabel: String = "Play",
    val playEnabled: Boolean = false,
    /** The plain line under Play: why it is greyed, or where it will play. */
    val playHint: String? = null,
    /**
     * Audit Detail #1 (Nov 2026): the Video row's value — the picked
     * band, or what Auto reaches. Null when this title has no playable
     * qualities to choose from, so the row hides. Computed in
     * [DetailViewModel.publishPrimaryActions] from the same scope Play
     * reads, so the row and the tap can never disagree.
     */
    val videoQualityText: String? = null,
    val downloadLabel: String = "Download",
    val downloadEnabled: Boolean = false,
    /** The plain line under Download: why it is greyed, or what it will save. */
    val downloadHint: String? = null,
    /**
     * Verified-only downloads (Dec 2026): the prepare verdict for this
     * title — [DownloadPrepareState.NotStarted] until the detail load
     * fires it, Loading while it is in flight, Ready with the verified
     * qualities, None when nothing verified. The Download button's
     * label/enabled state are computed from this in
     * [DetailViewModel.publishPrimaryActions]; the picker builds its
     * rows from the Ready qualities only.
     */
    val downloadPrepare: DownloadPrepareState = DownloadPrepareState.NotStarted,
    /**
     * 2-button detail (Nov 2026): the local file the Download button
     * plays when it reads "✓ Downloaded" — null when nothing for this
     * title is on the device yet.
     */
    val downloadedUri: String? = null,
    /**
     * 2-button detail (Nov 2026): the snackbar's action button — the
     * label on it, and what it does. Null = no action. The download
     * snackbar's "See downloads" / "Free space" both land on the
     * Downloads screen; nothing ever auto-navigates away from detail.
     */
    val snackbarActionLabel: String? = null,
    val snackbarAction: SnackbarAction? = null,
    /**
     * Toast fix (2 Jan 2027): the exact [actionMessage] the label/action
     * above were set with, in the same update. Most message setters set
     * [actionMessage] alone, so without this pairing a later info toast
     * ("Added to My List") inherited the previous download toast's
     * "See downloads" action while it was still on screen. The screens
     * show the action only when this equals the current [actionMessage],
     * so message and action can never come from different events.
     */
    val snackbarMessage: String? = null,
    /**
     * The viewer's own Wi-Fi-only downloads switch, mirrored so the keep
     * confirm can say "Wi-Fi only" only when it is actually on. On by
     * default, like the switch itself — a viewer who turned it off must
     * never read a line that claims the download waits for Wi-Fi.
     */
    val wifiOnlyDownloads: Boolean = true,
    val isReportingIssue: Boolean = false,
    /** F18: related titles from GET /api/v1/related, excluding the active work. */
    val similarTitles: List<Post> = emptyList(),
    val similarLoading: Boolean = false,
    /**
     * Diagnostics overhaul (2026-11-29): why the similar rail is empty
     * AFTER its load finished — the short human cause ("timed out",
     * "connection broke"), or null when the rail loaded (titles or
     * genuinely none). A failed rail must never read as "no similar
     * titles": the cause is the difference, and the screen offers a
     * retry for it. Set only from [loadSimilarTitles]'s failure path.
     */
    val similarLoadCause: String? = null,
    /**
     * Detail inline player (owner, 24 Dec 2026): the true title copy
     * already minted/resolved by the Detail-open prewarm (best+2 mint
     * winner, or the bundle rendition when no recipe exists), ready
     * for the muted 16:9 inline preview at the top of Detail. Null
     * while minting, on mint failure, for a kids-blocked title, or
     * when no playable copy warmed — the hero then paints the
     * trailer/poster surface and Play still races fresh. The URL is
     * memory-only: never logged, never persisted.
     */
    val inlinePreview: DetailInlinePreview? = null,
    /** Saved aspect for the inline preview surface (30 Dec 2026):
     *  fullscreen aspect choice persists inline instead of the
     *  inline PlayerView hardcoding FIT. Restored-aspect policy
     *  applies (Crop/Stretch never distort a new title). */
    val inlineAspect: com.raddstream.app.player.AspectMode =
        com.raddstream.app.player.AspectMode.FIT,
)

/**
 * One inline-preview copy: the prewarm winner's own URL + headers +
 * protocol, exactly as Play would join it. [autoplayAllowed] is the
 * Data Saver verdict at publish time — false paints the poster with
 * a play disc and only an explicit tap starts the inline copy.
 */
data class DetailInlinePreview(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** hls | progressive | dash | null (unknown: reader sniffs). */
    val protocol: String? = null,
    val releaseId: Int = 0,
    val autoplayAllowed: Boolean = true,
    /** External subtitle tracks proven for this copy (Urdu included
     *  when the copy carries it) — inline renders them natively. */
    val subtitles: List<SubtitleTrackInfo> = emptyList(),
    /** Effective subtitle language in force (stored pick, else
     *  region/English default; "Off" stays Off). */
    val subtitleLanguage: String? = null,
    /** Detail dropdown / preferred audio in force: the inline
     *  player must pick this track, never the copy's default
     *  track, so unmuting the preview sounds like Play will. */
    val audioLanguage: String? = null,
    /** Proven audio languages of THIS minted/bundle copy (manifest
     *  track truth only, never the pick above). Empty = unknown:
     *  the Detail audio pill reads Loading… until player tracks. */
    val provenAudioLanguages: List<String> = emptyList(),
    /** APK4673: exact copy playing inline; fullscreen joins it. */
    val recipeId: String? = null,
    val band: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val durationMs: Long = 0L,
    /** Copy host name when known (28 Dec 2026): inline play rows
     *  stamp it so the host-test report counts this host tested. */
    val host: String? = null,
)

/**
 * Minted copy's proven audio: manifest track objects / manifest-
 * proven languages only. A registry/seed claim (audioLanguages
 * with no track objects and no manifest proof) is not truth the
 * Detail pill may wear — empty reads Loading… until the player
 * reports its actual tracks. Pure.
 */
internal fun mintedProvenAudioLanguages(
    recipe: com.raddstream.app.network.models.WireRecipe,
): List<String> {
    val manifestProven = recipe.audioTruth?.trim()?.lowercase() == "manifest_proven"
    if (!manifestProven && recipe.audioTracks.isEmpty()) return emptyList()
    return WireText.normalizedLanguages(
        recipe.audioTracks.map { it.language } + recipe.audioLanguages,
    ).filter { it !in setOf("dual", "multi", "dual audio") }
}

/**
 * Inline poster total, seeded from known truth before any probe:
 * recipe measured duration (never a wrong-tier copy), recipe
 * expected runtime, exact episode-guide runtime, title runtime.
 * 0 = unknown, only then may the network probe run.
 */
internal fun detailInlineDurationMs(
    recipeDurationS: Long?,
    recipeExpectedRuntimeS: Long?,
    recipeDurationTier: Int,
    guideRuntimeMinutes: Int?,
    postRuntimeMinutes: Int?,
): Long {
    if (recipeDurationTier != 2) {
        recipeDurationS?.takeIf { it > 0 }?.let { return it * 1000L }
    }
    recipeExpectedRuntimeS?.takeIf { it in 180..36_000 }?.let { return it * 1000L }
    // Guide/title runtime is catalog metadata: absurd values
    // (1 min, 9999 min) are unknown, never a painted total.
    guideRuntimeMinutes?.takeIf { it in 3..600 }?.let { return it * 60_000L }
    postRuntimeMinutes?.takeIf { it in 3..600 }?.let { return it * 60_000L }
    return 0L
}

/**
 * Before-play poster total: banked duration, then inline copy,
 * then exact selected-episode guide runtime, then title runtime.
 * The guide lookup must name the SELECTED episode — keying it by
 * the inline preview alone painted --:-- for every series whose
 * preview had not resolved (or had failed) yet.
 */
/**
 * A resume lookup may paint only on the title it was started for.
 * Detail reuses its state across a title/season swap, so a slow
 * answer for the previous title would otherwise seed the new
 * title's poster/inline clock (shared position, 27 Dec 2026).
 */
internal fun resumeLookupStillCurrent(capturedPostId: Int?, currentPostId: Int?): Boolean =
    capturedPostId != null && capturedPostId == currentPostId

/**
 * New-title start point (27 Dec 2026): a load for a different title
 * must clear the previous title clock at load START, not only when
 * the new detail lands. The optimistic header paints the new title
 * while state still held the previous resume/inline preview, so the
 * fresh title opened at the old shared position/duration/frame.
 * Same-title reload (return from player) keeps its clock.
 */
internal fun detailClockIdentityChanged(currentPostId: Int?, requestedPostId: Int): Boolean =
    currentPostId != null && currentPostId != 0 && requestedPostId != 0 &&
        currentPostId != requestedPostId

/**
 * Selected-episode identity (Lane P1): a banked/preview/resume
 * clock paints on the poster only when it belongs to the
 * SELECTED episode. A preview still holding the previous
 * episode (or a resume for another episode) must not outrank
 * the selected episode's guide runtime. Movie identity is
 * null/0 on both sides; an unknown selection (no guide yet)
 * lets the primary resume define the clock.
 */
internal fun detailClockMatchesSelection(
    candidateSeason: Int?,
    candidateEpisode: Int?,
    selectedSeason: Int?,
    selectedEpisode: Int?,
): Boolean {
    val candEp = candidateEpisode?.takeIf { it > 0 }
    val selEp = selectedEpisode?.takeIf { it > 0 }
    if (selEp == null) return true
    if (candEp != selEp) return false
    val candSeason = candidateSeason?.takeIf { it > 0 }
    val selSeason = selectedSeason?.takeIf { it > 0 }
    return selSeason == null || candSeason == selSeason
}

internal fun detailPosterDurationMs(
    bankedDurationMs: Long,
    previewDurationMs: Long?,
    guideRuntimeMinutes: Int?,
    postRuntimeMinutes: Int?,
    selectedSeason: Int? = null,
    selectedEpisode: Int? = null,
    bankedSeason: Int? = null,
    bankedEpisode: Int? = null,
    previewSeason: Int? = null,
    previewEpisode: Int? = null,
): Long {
    if (detailClockMatchesSelection(bankedSeason, bankedEpisode, selectedSeason, selectedEpisode)) {
        bankedDurationMs.takeIf { it > 0L }?.let { return it }
    }
    if (detailClockMatchesSelection(previewSeason, previewEpisode, selectedSeason, selectedEpisode)) {
        previewDurationMs?.takeIf { it > 0L }?.let { return it }
    }
    return detailInlineDurationMs(null, null, 1, guideRuntimeMinutes, postRuntimeMinutes)
}

/**
 * Inline preview gate, pure: a kids-blocked title never previews,
 * a page/embed/DRM copy never previews (the inline player carries
 * no DRM config and no provider page), and a blank URL is no copy.
 * Data Saver does not hide the surface — it only holds autoplay.
 */
/*
 * A learned player duration may replace the seeded preview total
 * only when it is sane and actually differs. For an episode the
 * learned total must also sit near the seeded episode runtime:
 * a season-pack file reports the whole pack, and that total must
 * never paint as one episode. A movie has no pack, so its real
 * print duration wins over catalog runtime however far apart
 * they are. Pure.
 */
internal fun learnedInlineDurationAccepted(
    seedMs: Long,
    learnedMs: Long,
    isEpisode: Boolean,
): Boolean {
    if (learnedMs !in 60_000L..43_200_000L) return false
    if (seedMs > 0L && kotlin.math.abs(learnedMs - seedMs) <= 1_000L) return false
    if (isEpisode && seedMs > 0L) {
        if (learnedMs * 4L < seedMs * 3L || learnedMs * 4L > seedMs * 5L) return false
    }
    return true
}

internal fun detailInlinePreviewAllowed(
    kidsBlocked: Boolean,
    url: String?,
    protocol: String?,
    hasDrm: Boolean,
): Boolean =
    !kidsBlocked && !hasDrm && !url.isNullOrBlank() &&
        protocol?.lowercase() !in setOf("html", "embed", "page")

// Perf: once a Play tap halts Detail prewarm, a background job that
// completes late must not restart it beside playback. The one
// exception is the exact print Play may still join: its mint race
// may start, because Play joins that race instead of paying a
// second mint. A byte seed never starts after the tap, not even
// for the joined print: it would compete with the first frame.
// Pure so a test can pin the identity rule.
internal fun detailPrewarmStartAllowed(
    haltedForPlay: Boolean,
    exceptReleaseId: Int?,
    warmReleaseId: Int,
    seed: Boolean,
): Boolean = when {
    !haltedForPlay -> true
    seed -> false
    else -> exceptReleaseId != null && exceptReleaseId == warmReleaseId
}

// Perf: predictive similar-title warming only queues while the
// viewer is actually browsing Detail. A similar rail that lands
// after a Play tap must not queue a fresh warm behind playback;
// the rail itself still publishes, only the speculation waits.
internal fun detailPredictiveWarmAllowed(
    playStarting: Boolean,
    playbackActive: Boolean,
    currentVideoSettled: Boolean = true,
): Boolean = !playStarting && !playbackActive && currentVideoSettled

// Instant-play P0-1 (31 Dec 2026): similar-title speculation queues
// only after THIS title's bundle+mint+seed settled, or the cap
// elapsed (a hung mint never starves the rail forever) — and never
// while Play is starting / playback is active. Pure.
internal const val DETAIL_SIMILAR_OWN_READY_CAP_MS: Long = 9_000L

internal fun detailSimilarQueueAllowed(
    ownReady: Boolean,
    capElapsed: Boolean,
    playStarting: Boolean,
    playbackActive: Boolean,
): Boolean = (ownReady || capElapsed) &&
    detailPredictiveWarmAllowed(playStarting, playbackActive)

/**
 * A download about to start. The size comes from the one metadata ask
 * that also decides which download system owns the copy, so the start
 * never guesses it; null means the server did not name a size, and the
 * download proceeds without one. 2-button detail (Nov 2026): the sheet
 * row is the confirmation, so nothing waits on this any more — keep()
 * hands it straight to the starter.
 *
 * Public because it is part of the public [DetailUiState] shape: a
 * public state class cannot expose an internal type, and neither can
 * its own `target` — so [KeepTarget] is public too.
 */

data class PendingKeep(
    val handle: String,
    val printLabel: String,
    val title: String,
    val sizeBytes: Long?,
    val resumable: Boolean,
    val target: KeepTarget,
    /**
     * D10: the detail post's own poster URL, so a device-file download
     * carries real art to its Downloads row instead of the initials tile.
     * Null when the detail never loaded one — the tile stands in, never
     * a fetched or invented poster.
     */
    val posterUrl: String? = null,
    /**
     * 3 Dec 2026 (inventory 1-21): the rung's runner-up handles that were
     * not yet tried, for the device-file path's retry failover — a retry
     * after a transport stall fails over to the next copy for this quality
     * instead of re-trying the same stalled one. Empty when the primary
     * handle is the only copy, or when the keep went to the engine (which
     * has no backup failover).
     */
    val backupHandles: List<String> = emptyList(),
    /**
     * Verified-only downloads (Dec 2026): the server's own sanitized
     * filename for this copy, from POST /api/v2/download/prepare — the
     * device-file path uses it verbatim, never rebuilt from the title +
     * label. Null for every keep that did not come from a prepare
     * answer, which keeps the old derived name.
     */
    val fileName: String? = null,
    /**
     * 7 Dec 2026 (flaky failed-load retry, Defect C): the picked band
     * ("720p") this keep was chosen for — the enqueue's same-quality
     * substitution check reads it. Null when the keep never named one.
     */
    val scope: DownloadScope = DownloadScope(),
    val band: String? = null,
    /**
     * Reuse-proven-play-link (Dec 2026): the resolved descriptor of
     * this keep's handle — fetched by the keep's own metadata ask, or
     * built from the player's own values for the handle it streams
     * now. The enqueue reuses it instead of asking again: one tap
     * costs one ask. Null when no descriptor was fetched, which keeps
     * the old ask inside the enqueue.
     */
    val meta: StreamResponse? = null,
    /**
     * HLS-to-file (9 Dec 2026): the per-stream headers for this keep's fetches — the
     * playing rung's own `PlaybackInfo.httpHeaders`, when this keep came from the
     * playing fast path (the fix #1 seam: the same source #1 wires into playback).
     * Empty for a keep that resolved fresh: its descriptor carries no headers until
     * #1 lands, and the fetches send User-Agent only, exactly like the single path.
     * Never logged, never shown.
     */
    val httpHeaders: Map<String, String> = emptyMap(),
    /**
     * 3714: the tap-time preparing row in Downloads (see
     * DeviceDownloadsRepository.beginPreparingDownload) — adopted by
     * the device enqueue, removed by an engine keep, failed by any
     * refusal. Null when a duplicate row already covered the tap.
     */
    val preparingId: String? = null,
    /** Recipe-first same copy: phone mints at download start/resume. */
    val recipePlan: RecipePlan? = null,
    val protocol: String? = null,
    /** Same copy Detail=Play=Download: prepare copy_id/recipe_id, never re-derived. */
    val copyId: Long? = null,
    val recipeId: String? = null,
    /** 27 Dec: display metadata rides to enqueue, not only preparing row. */
    val metadata: DownloadMetadataSnapshot? = null,
    /** Partial packed identity JSON; null = single/unknown print. */
    val coverageJson: String? = null,
)

/**
 * Frame-audit D1 (29 Nov 2026): one live download banner — the text the
 * Detail screen renders under the action buttons, the progress share
 * (null while the total is unknown), and whether the file has landed.
 * [handle] is the download it tracks, so the auto-dismiss only clears
 * the banner for the download that completed.
 */
data class DownloadBannerState(
    val text: String,
    val progress: Float?,
    val isComplete: Boolean,
    val handle: String,
)

/**
 * Perf (29 Dec 2026): everything on Detail that ticks while a download
 * moves, on its own flow instead of inside [DetailUiState] — a percent
 * tick then recomposes only the small readers (Download-button morph,
 * inline progress row, quality-sheet rungs), never the whole page.
 *
 * [progress] is the active download for THIS title, from the same
 * ledger the Downloads screen reads — bytes, percent, state
 * (downloading / queued / paused / failed / partial), never a fake
 * animation. Null when nothing for this title is moving: a landed
 * file is the button's own "✓ Downloaded" state, not a progress row.
 * Published by [DetailViewModel.publishDownloadProgress], throttled
 * to ~100 ms between percent updates (see
 * [shouldPublishDownloadProgress]).
 *
 * [byHandle] is the same ledger rows keyed by handle, so the quality
 * sheet's per-rung rows show their own rung's progress from the same
 * source. A READY row rides along here (a rung already on the device
 * shows its check); [progress] never carries one.
 *
 * [banner] is the live banner for a download this Detail started —
 * real bytes / percent / ETA while it moves, "Downloaded ✓" when it
 * lands, gone 4 s later. It is not rendered on Detail (the snackbar
 * and the progress row carry that news), but its text changed on
 * every ledger tick, so keeping it in [DetailUiState] alone forced a
 * full-page recomposition per tick.
 */
data class DetailDownloadProgressState(
    val progress: DetailDownloadProgress? = null,
    val byHandle: Map<String, DetailDownloadProgress> = emptyMap(),
    val banner: DownloadBannerState? = null,
)

/** One episode inside a season download: its best keepable copy. */
data class SeasonKeepItem(
    val handle: String,
    val printLabel: String,
    val title: String,
    val sizeBytes: Long?,
    /**
     * Defect C (8 Dec 2026): the best print's other copies — the same
     * rung's runner-ups — so a season episode fails over and switches
     * to a resumable copy exactly like a single download does. Before
     * this field a season episode enqueued with no backups at all, so a
     * transport stall re-tried the same stalled copy and a
     * non-resumable copy restarted from zero forever.
     */
    val backupHandles: List<String> = emptyList(),
    /**
     * Defect C (8 Dec 2026): the quality band the episode was planned
     * for — the best print's resolution — so a resume can tell a
     * same-quality substitution from a quality change. It is stored on
     * the download row as its band (see DeviceDownloadEntity.band).
     */
    val band: String? = null,
    /** Resolved protocol of the planned copy (`dash` has no
     * saver and must refuse at the enqueue gate, not enqueue
     * shapeless). Null = unproven. */
    val protocol: String? = null,
    /** Pack-fallback item only: partial packed identity JSON. */
    val coverageJson: String? = null,
)

/**
 * A whole season waiting for the viewer's Confirm. The size is the sum
 * of the episode sizes the server actually named — null when none of
 * them named one, so the dialog says "Size unknown" instead of
 * inventing a total. [lockedCount] is how many episodes of the season
 * this viewer may not keep (VIP-only copies); the dialog names them so
 * a season that downloads 8 of 10 episodes never reads as 10 of 10.
 */
data class PendingSeasonKeep(
    val seasonNumber: Int,
    val items: List<SeasonKeepItem>,
    val lockedCount: Int,
    val totalSizeBytes: Long?,
    val totalEpisodes: Int = items.size,
    /** The one item is the whole-season pack file, not an episode. */
    val packFallback: Boolean = false,
)

/**
 * Why a title cannot be played, in the viewer's own words — null when
 * it can. The answers, in order: the catalog holds nothing for
 * this title at all; it holds only VIP versions; it holds versions but none
 * this viewer may take; or it holds versions that cannot play, with a
 * download still on the table when at least one of them is keepable.
 * Pure so a test can pin every branch without a ViewModel.
 *
 * Diagnostics overhaul (2026-11-29, Revyl retest build 2329): [loadFailure]
 * is the transient failure this load already survived (a timed-out or
 * broken detail attempt that a retry then answered with zero releases).
 * A detail that loaded cleanly with zero releases is genuinely empty —
 * "No versions for this title yet.", unchanged. A detail whose load
 * fought the network to get here says so instead, and the screen's
 * existing Try again is the recovery: the zero-release answer arrived
 * over a degraded load and is worth re-asking for. A NO_DATA load
 * failure is not transient — it IS the genuine-empty answer — so it
 * keeps the plain sentence.
 */
/** APK4634 quality truth: an Auto play that locked to 480p must not
 * rename the pick to 480p on return — bare 480p reads as a manual
 * pick the viewer never made, and Resume then looks locked to it.
 * Only an explicit pick writes the band; Auto stays Auto (the row
 * already says "Auto \u00b7 up to X"). Pure. */
internal fun detailSelectedBandAfterPlay(
    current: String?,
    effectiveBand: String,
    explicitPick: Boolean,
): String = if (explicitPick) effectiveBand else current ?: LadderForScope.AUTO

/** APK4634: the player's own last pick wins on return — including a
 * deliberate switch back to Auto in the player, which the old guard
 * silently dropped behind a Detail explicit band. Pure. */
internal fun detailSelectedBandAfterPlayerReturn(
    current: String?,
    picked: String?,
): String = when {
    picked == null -> current ?: LadderForScope.AUTO
    picked.equals(LadderForScope.AUTO, ignoreCase = true) -> LadderForScope.AUTO
    else -> picked
}

internal fun deadEndReasonFor(
    hasReleases: Boolean,
    gatedHasPrints: Boolean,
    gatedPlayable: Boolean,
    gatedKeepable: Boolean,
    premiumLocked: Boolean,
    loadFailure: ApiOutcome? = null,
): String? = when {
    !hasReleases && loadFailure != null && loadFailure != ApiOutcome.NO_DATA -> when (loadFailure) {
        ApiOutcome.TIMEOUT -> "Couldn't load this title. Try again."
        ApiOutcome.NETWORK_ERROR -> "Couldn't load this title. Check your connection and try again."
        ApiOutcome.SERVER_ERROR -> "Couldn't load this title right now. Try again."
        ApiOutcome.SLOW -> "This title is taking too long to load. Try again."
        else -> "No versions for this title yet."
    }
    !hasReleases -> "No versions for this title yet."
    !gatedHasPrints && premiumLocked -> "Only VIP versions exist for this title."
    !gatedHasPrints -> "No versions available for this title right now."
    !gatedPlayable && gatedKeepable -> "No working versions right now — download is available."
    !gatedPlayable -> "No working versions right now."
    else -> null
}

/**
 * Chunk 2 (2026-11-29, D-GAP-1 + D-GAP-4): the dedupe key for one
 * post-health record — the post id plus the cause that was recorded.
 * A dead end (or a rail failure) is a STATE, not an event: the ViewModel
 * re-publishes it on every refresh, every rotation, every re-open, and
 * without this the same dead end would count once per publish. Returns
 * the key to record (and to remember as the last recorded key), or null
 * when there is nothing to record — no cause, no post id, or the exact
 * same key as last time. A CHANGED cause re-records: a post that first
 * timed out and then came back with no versions is two different
 * failures, not one. Pure so DetailDeadEndReasonTest pins it.
 */
internal fun postHealthRecordKey(
    postId: Int,
    cause: String?,
    lastRecordedKey: String?,
): String? {
    if (postId <= 0 || cause.isNullOrBlank()) return null
    val key = "$postId|$cause"
    return if (key == lastRecordedKey) null else key
}

/**
 * Detail review (Nov 2026, P1): the dead end's Download target — the
 * best-ranked print this viewer may actually keep. The gate must allow
 * its resolution (the same 3-arg check [seasonKeepPlan] applies) and it
 * must carry a keepable link (a real file, not a provider page — the
 * same [RankedLink.keepable] the dead-end reason counts). The
 * best-ranked print is not the answer: on a gated title it can be a 4K
 * copy this viewer may not keep, while a 720p copy below it keeps fine.
 * Null when no print qualifies, so the button disables. Pure so
 * DetailDeadEndReasonTest pins it.
 */
internal fun deadEndKeepPrint(
    prints: List<RankedPrint>,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? = prints
    .filter { VipQualityGate.allowsPrint(it, premiumAccess, freeQualityCap) }
    .filter { print -> print.links.any { it.keepable } }
    .maxByOrNull { it.rankKey }

/** The season-download plan: what a season keep would take, before Confirm. */
data class SeasonKeepPlan(
    val items: List<SeasonKeepItem>,
    val lockedCount: Int,
    val totalSizeBytes: Long?,
    val totalEpisodes: Int = items.size,
    /** No per-episode copy exists; the one item is the season pack. */
    val packFallback: Boolean = false,
)

/**
 * Plan a whole-season download: one best keepable copy per episode.
 * An episode whose best copy is VIP-locked for this viewer counts as
 * locked, never as downloadable; a packed-only episode is skipped (its
 * file is the season pack, kept from its own banner); an episode with
 * no keepable copy at all is skipped silently — the dialog's count is
 * the episodes that will actually download. Pure so a test can pin the
 * selection without a repository.
 */
internal fun seasonKeepPlan(
    season: SeasonGroup,
    premiumAccess: Boolean,
    freeQualityCap: String,
): SeasonKeepPlan {
    var locked = 0
    val items = season.episodes.mapNotNull { episode ->
        if (episode.onlyPacked) return@mapNotNull null
        // 3710: filter gate+keepable BEFORE best — locked 1080p best
        // dropped episode despite keepable 720p (14 of 16 planned).
        val eligible = episode.prints.filter { print ->
            // b3718 1208 GB estimate: ReleaseLayoutBuilder attaches
            // the season pack to EVERY episode's prints, and this
            // plan summed the best print per episode — an 18 GB pack
            // counted 66 times. A pack/range file is one file for
            // many episodes, never one episode's copy: exclude
            // packed and multi-episode-range prints here (the pack
            // keeps from its own banner, as onlyPacked already said).
            !print.isPacked &&
                !((print.episodeFrom ?: 0) > 0 && (print.episodeTo ?: 0) > (print.episodeFrom ?: 0)) &&
                VipQualityGate.allowsPrint(print, premiumAccess, freeQualityCap) &&
                print.links.any { it.streamId.isNotBlank() && !it.isPageLink }
        }
        val best = eligible.maxByOrNull { it.rankKey } ?: run {
            if (episode.prints.isNotEmpty() && episode.prints.all {
                    !VipQualityGate.allowsPrint(it, premiumAccess, freeQualityCap)
                }
            ) locked++
            return@mapNotNull null
        }
        val link = best.links.first { it.streamId.isNotBlank() && !it.isPageLink }
        SeasonKeepItem(
            handle = link.streamId,
            printLabel = best.qualityLabel.orEmpty(),
            title = episode.title ?: "Episode ${episode.numberWithinSeason}",
            sizeBytes = best.sizeBytes,
            // Defect C (8 Dec 2026): the rung's other copies ride along,
            // so the episode fails over and switches to a resumable copy
            // like a single download does — same selection, same band.
            // A page link is not a copy: it is filtered out, exactly as
            // the chosen link is.
            backupHandles = best.links
                .filter { !it.isPageLink }
                .map { it.streamId }
                .filter { it.isNotBlank() && it != link.streamId },
            band = best.resolution.wire,
            protocol = link.protocol,
        )
    }
    if (items.isEmpty()) {
        // Stop-ship (b3718 regression): a pack-only season planned
        // ZERO episodes after the pack exclusion above — the whole-
        // season row vanished and Download-season dead-ended, even
        // though the pack file is right there. Fall back to ONE pack
        // item (best gate-allowed keepable pack/range print, deduped
        // across the episodes it rides on, size counted once).
        val pack = seasonPackKeepPrint(season, premiumAccess, freeQualityCap)
        if (pack != null) {
            val link = pack.links.first { it.streamId.isNotBlank() && !it.isPageLink }
            return SeasonKeepPlan(
                items = listOf(
                    SeasonKeepItem(
                        handle = link.streamId,
                        printLabel = pack.qualityLabel.orEmpty(),
                        title = "Season ${season.number} pack",
                        sizeBytes = pack.sizeBytes,
                        backupHandles = pack.links
                            .filter { !it.isPageLink }
                            .map { it.streamId }
                            .filter { it.isNotBlank() && it != link.streamId },
                        band = pack.resolution.wire,
                        protocol = link.protocol,
                        coverageJson = partialPackedCoverageJson(
                            pack, season.number, pack.episodeFrom ?: 0,
                        ),
                    ),
                ),
                lockedCount = locked,
                totalSizeBytes = pack.sizeBytes?.takeIf { it > 0 },
                totalEpisodes = season.episodes.size,
                packFallback = true,
            )
        }
    }
    val sizes = items.mapNotNull { it.sizeBytes?.takeIf { size -> size > 0 } }
    return SeasonKeepPlan(
        items = items,
        lockedCount = locked,
        // Honest total only when every episode named a size; a
        // partial sum presented as the total understates the keep.
        totalSizeBytes = sizes.sum().takeIf { items.isNotEmpty() && sizes.size == items.size },
        totalEpisodes = season.episodes.size,
    )
}

/**
 * The best whole-season pack print this viewer may keep: packed or
 * multi-episode-range, gate-allowed, with a keepable link. The same
 * pack rides every episode's prints, so candidates dedupe by release.
 * Null when the season has no keepable pack. Pure.
 */
internal fun seasonPackKeepPrint(
    season: SeasonGroup,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? =
    (season.packedPrints + season.episodes.flatMap { it.prints })
        .filter { print ->
            print.isPacked ||
                ((print.episodeFrom ?: 0) > 0 && (print.episodeTo ?: 0) > (print.episodeFrom ?: 0))
        }
        .distinctBy { it.releaseId }
        .filter { print ->
            VipQualityGate.allowsPrint(print, premiumAccess, freeQualityCap) &&
                print.links.any { it.streamId.isNotBlank() && !it.isPageLink }
        }
        .maxByOrNull { it.rankKey }

/** The size line of the keep-confirm dialog: a real size, or an honest unknown. */
fun keepSizeLabel(sizeBytes: Long?): String =
    sizeBytes?.takeIf { it > 0 }?.let { CacheAffordance.formatBytes(it) } ?: ""

/**
 * Lane9b season-flow audit: one honest summary for a season/batch
 * download. [total] is the whole season when known, so episodes with
 * no copy count as not started instead of vanishing from the count;
 * already-downloaded episodes are named, never folded into "started".
 * Null when nothing started and nothing was already there (the caller
 * then shows the space/refused reason). Pure.
 */
fun seasonBatchSummary(
    started: Int,
    alreadyDownloaded: Int,
    total: Int,
    deferring: Boolean,
): String? {
    if (total <= 0) return null
    val notStarted = (total - started - alreadyDownloaded).coerceAtLeast(0)
    return when {
        started > 0 && deferring && notStarted == 0 && alreadyDownloaded == 0 ->
            "$total episode${if (total == 1) "" else "s"} waiting — will save on Wi-Fi."
        started > 0 && deferring ->
            "$started of $total episodes waiting — will save on Wi-Fi."
        started > 0 && notStarted == 0 && alreadyDownloaded == 0 ->
            "Saving $total episode${if (total == 1) "" else "s"} — progress in Downloads."
        started > 0 && alreadyDownloaded > 0 && notStarted == 0 ->
            "$started started, $alreadyDownloaded already downloaded."
        started > 0 ->
            "$started of $total episodes saving — progress in Downloads."
        alreadyDownloaded == total ->
            "Already downloaded — find them in Downloads."
        alreadyDownloaded > 0 ->
            "$alreadyDownloaded of $total episodes already downloaded."
        else -> null
    }
}

/**
 * The season-download confirm's one line: how many episodes, their total
 * size, and the Wi-Fi-only note only when the viewer's own switch is on.
 * "12 episodes · 4.20 GB · Wi-Fi only"; a total no episode named says so
 * instead of inventing one. 2-button detail (Nov 2026): the dialog is
 * gone, but this line still names the whole-season row in the Download
 * sheet — same words, same honesty.
 */
fun seasonKeepConfirmLine(pending: PendingSeasonKeep, wifiOnly: Boolean): String {
    val count = if (pending.packFallback) {
        // One pack file for the whole season — never "1 episode".
        "Full season pack"
    } else if (pending.totalEpisodes > pending.items.size) {
        "${pending.items.size} of ${pending.totalEpisodes} episodes"
    } else {
        "${pending.items.size} episode${if (pending.items.size == 1) "" else "s"}"
    }
    // 3892: unknown total reads as next step, not a dead label.
    val parts = listOfNotNull(count, pending.totalSizeBytes?.let { keepSizeLabel(it) }?.takeIf { it.isNotBlank() }) +
        if (wifiOnly) listOf("Wi-Fi only") else emptyList()
    return parts.joinToString(" · ")
}

/**
 * What a keep request needs is a file. A page is not one: DownloadManager would fetch HTML and
 * the Downloads row would then claim a film had been kept. The screen offers the page instead,
 * and says why it is not in the kept list.
 */
private const val PAGE_NOT_A_FILE =
    "This source is a page on the provider's site, not a file — open it instead of keeping it."

/** 2-button detail (Nov 2026): what the snackbar's action button does. */
enum class SnackbarAction {
    /** Open the Downloads screen — for "See downloads" and "Free space" alike. */
    SEE_DOWNLOADS,
}

sealed class DetailNavigationEvent {
    /**
     * Navigate by OPAQUE HANDLE only — a URL in a route would live
     * in the back stack. [audioLanguage] is the Detail dropdown
     * pick (canonical, e.g. "korean"): the player switches to
     * that audio track inside the same copy.
     */
    data class PlayStream(
        val streamId: String,
        val title: String,
        val audioLanguage: String? = null,
        /** Inline->fullscreen transfer position, explicit (30 Dec 2026):
         *  0 = no explicit start, resume lookup owns it. */
        val startMs: Long = 0L,
    ) : DetailNavigationEvent()

    /** The one hand-off this app makes, and it carries OUR OWN address. */
    data class OpenExternal(val streamId: String, val playUrl: String) : DetailNavigationEvent()

    /**
     * The server says this link is a page, not a file (`ProviderPageLinks`), so our player has
     * nothing to load. The provider's own page is shown, in the foreground, with its own controls
     * and its own conditions. It carries the OPAQUE HANDLE for the reason [PlayStream] does: the
     * screen rebuilds our redirector from the server the viewer connected to, and no upstream
     * address ever enters a back stack.
     */
    data class OpenProviderPage(val streamId: String, val title: String) : DetailNavigationEvent()

    /**
     * 2-button detail (Nov 2026): play a file already on this device
     * ("✓ Downloaded" on the Download button). The local Uri travels
     * the route — it is our own file, never an upstream address.
     * Reverse reuse (8 Dec 2026): [startMs] is the position a Play tap
     * must resume from — the work-scoped resume the stream path would
     * have honoured. 0 means "start at the beginning"; the player still
     * seeds from the file's own stored position when one exists.
     */
    data class PlayLocal(val uri: String, val title: String, val startMs: Long = 0L) : DetailNavigationEvent()

    /**
     * 2-button detail (Nov 2026): open the Downloads screen from a
     * snackbar action ("See downloads" / "Free space"). Downloads
     * never auto-navigate away from detail — only this tap does.
     */
    data object OpenDownloads : DetailNavigationEvent()

    /** A legacy device must grant storage before a public download can start. */
    data object DownloadNeedsPermission : DetailNavigationEvent()
}

/**
 * Feel-instant S4: one list row as the detail it will become — the header
 * fields only (title, poster, year, type, and the artwork, genres, rating
 * and handle the header paints). Everything the fetch still owes stays
 * absent: no releases, no synopsis, no cast, no runtime. Nothing here is
 * invented — every field is the row's own, and an empty release list is
 * the honest "not loaded yet", never "nothing to play". Pure so a test
 * can pin it without a ViewModel.
 */
internal fun optimisticDetailFromPost(post: Post): PostDetail = PostDetail(
    id = post.id,
    title = post.title,
    cleanTitle = post.cleanTitle,
    displayTitleWire = post.displayTitleWire,
    year = post.year,
    contentType = post.contentType,
    seasons = post.seasons, qualityMax = post.qualityMax, qualityMaxTruth = post.qualityMaxTruth,
    posterUrl = post.posterUrl,
    backdropUrls = post.backdropUrls,
    imdbRating = post.imdbRating,
    imdbId = post.imdbId,
    tmdbId = post.tmdbId,
    genres = post.genres,
    // APK4740: tapped card already carries top cast + season
    // truth; dropping them made movie cast missing on Detail.
    castNames = post.castNames,
    releaseDate = post.releaseDate,
    seasonOptions = post.seasonOptions,
    seasonYear = post.seasonYear,
    resultKind = post.resultKind,
    seasonNumber = post.seasonNumber,
    openSeason = post.openSeason,
    isAnimated = post.isAnimated,
    industry = post.industry,
    country = post.country,
    language = post.language,
    languages = post.languages,
    originalLanguage = post.originalLanguage,
    hindiDubbed = post.hindiDubbed,
    cardLanguage = post.cardLanguage,
    openAudio = post.openAudio,
    englishSubtitled = post.englishSubtitled,
    subtitled = post.subtitled,
    workRef = post.workRef,
    trailerUrl = post.trailerUrl,
    access = post.access,
    isPremiumAccess = post.isPremiumAccess,
    freeEpisodesAccess = post.freeEpisodesAccess,
)

/** Team A: what a Play tap means right now. Pure, pinned by DetailInstantPlayTest. */
internal enum class DetailPlayIntent { FIRE_NOW, QUEUE_UNTIL_READY, DEAD_END }

/**
 * P1-7 quality fallback: the lowest playable band at/above an
 * unplayable [pick] (360p pick, playable 720p+1080p -> 720p, not
 * the 1080p max). Null when no playable band reaches the pick or
 * the pick names no height — the caller then plays Auto. Pure.
 */
internal fun lowestPlayableBandAtOrAbove(pick: String?, playableBands: List<String>): String? {
    val pickHeight = pick?.let { bandHeight(it) }?.takeIf { it > 0 } ?: return null
    return playableBands
        .map { it to bandHeight(it) }
        .filter { it.second >= pickHeight }
        .minByOrNull { it.second }
        ?.first
}

internal fun detailPlayIntent(
    isLoading: Boolean,
    hasLayout: Boolean,
    playEnabled: Boolean,
    kidsBlocked: Boolean,
    hasError: Boolean,
    resumeLoaded: Boolean = true,
): DetailPlayIntent = when {
    kidsBlocked || hasError -> DetailPlayIntent.DEAD_END
    // Team C (APK4480 first tap dead, second +10s): a tap with a
    // layout but resume still unanswered fired at once (S1E1 over a
    // resume) or, with playEnabled not yet published, fell through
    // DEAD_END and played anyway. Queue once until layout+resume+
    // playability all answer; publishPrimaryActions fires it once.
    hasLayout && playEnabled && resumeLoaded -> DetailPlayIntent.FIRE_NOW
    isLoading || !resumeLoaded -> DetailPlayIntent.QUEUE_UNTIL_READY
    else -> DetailPlayIntent.DEAD_END
}

/** Pending tap fires only once resume answered too — never S1E1 over a resume. */
internal fun pendingPlayShouldFire(
    playPending: Boolean,
    hasLayout: Boolean,
    resumeLoaded: Boolean,
    playEnabled: Boolean,
): Boolean = playPending && hasLayout && resumeLoaded && playEnabled

internal fun pendingDownloadShouldFire(
    downloadPending: Boolean,
    hasLayout: Boolean,
): Boolean = downloadPending && hasLayout

internal fun pendingPlayShouldGiveUp(
    playPending: Boolean,
    isLoading: Boolean,
    hasLayout: Boolean,
    resumeLoaded: Boolean,
    playEnabled: Boolean,
): Boolean = playPending && !isLoading && hasLayout && resumeLoaded && !playEnabled

/**
 * Screenshot flaw (17 Dec 2026, Ramayana/Avengers): the toast
 * "Nothing playable on this print yet." painted OVER a copy that
 * was already playing (0:09 / 0:00). Two doors raced: the inline
 * copy (prewarm mint/bundle winner) was playable proof, while a
 * parallel playPrint re-resolve failed and toasted; and a toast
 * set by an earlier failed tap was never cleared when playback
 * later started. These helpers are the one gate both doors use.
 */
internal fun isNothingPlayableActionMessage(message: String?): Boolean =
    message != null && (
        message.startsWith("Nothing playable") ||
            message.startsWith("Nothing to save") ||
            message.contains("isn't available right now")
        )

/** A playable proof (inline copy published / play launched) kills a stale nothing-playable toast. */
internal fun actionMessageAfterPlayableProof(message: String?, playableProof: Boolean): String? =
    if (playableProof && isNothingPlayableActionMessage(message)) null else message

/**
 * The inline copy is playable proof for THIS print only: same
 * release, or (release unknown on either side) same episode scope.
 * A different episode's inline copy never proves this print.
 */
internal fun inlinePreviewProvesPrintPlayable(
    preview: DetailInlinePreview?,
    releaseId: Int,
    season: Int?,
    episode: Int?,
): Boolean {
    if (preview == null || preview.url.isBlank()) return false
    if (preview.releaseId > 0 && releaseId > 0) return preview.releaseId == releaseId
    return preview.season == season && preview.episode == episode
}

/**
 * Continue Watching on a true nothing-playable verdict: a
 * placeholder row (never really watched: under the 10 s label
 * floor, or already finished) is stale and removed. Real progress
 * (>= 10 s, room left) is the viewer's own history and survives a
 * transient host/bundle failure — deleting it would lose their
 * place for a server hiccup.
 */
internal fun shouldRemoveContinueWatchingOnNothingPlayable(
    positionMs: Long,
    durationMs: Long,
): Boolean =
    positionMs < 10_000L ||
        (durationMs > 0L && positionMs >= durationMs - 10_000L)

/** Instant Play paints from the cached row (or the landed post), never kids-blocked. */
internal fun detailInstantPlayVisible(
    hasOptimistic: Boolean,
    hasPost: Boolean,
    kidsBlocked: Boolean,
): Boolean = (hasOptimistic || hasPost) && !kidsBlocked

/**
 * Perf (30 Dec 2026): every input the Detail full rebuild
 * (publishViewerContent — layout build, gating, ladder, primary
 * actions, resume reload) actually reads, as one comparable
 * snapshot. DataStore re-emits its whole map on ANY edit, so one
 * unrelated settings write used to re-run that rebuild ~5x (one
 * per settings collector) with identical inputs. The rebuild now
 * runs only when the detail instance or one of these inputs
 * really changed; a same-value tick is a no-op. Data Saver and
 * the panel download default are NOT here: they only move the
 * primary-action labels, so their collectors republish just
 * those instead of rebuilding the page.
 */
internal data class ViewerContentInputs(
    val serverVip: Boolean,
    val qualityGateEnabled: Boolean,
    val freeQualityCap: String,
    val premiumAccess: Boolean,
    val userRegion: String,
    val loadFailure: ApiOutcome?,
    val expandedBands: List<String>,
)

internal fun viewerContentRebuildNeeded(
    lastDetail: Any?,
    lastInputs: ViewerContentInputs?,
    detail: Any,
    inputs: ViewerContentInputs,
): Boolean = lastDetail !== detail || lastInputs != inputs

/**
 * Perf (30 Dec 2026): the parts of a download-ledger tick the
 * Detail page state actually paints — downloaded/downloading
 * handles, local URIs, READY sidecars. A progress-only tick
 * (bytes/percent moving, handles unchanged) must not copy
 * uiState or recompute the primary actions; the live numbers
 * already ride the separate progress flow. Only a snapshot
 * change republishes.
 */
internal data class DownloadHandleSnapshot(
    val downloadedHandles: Set<String>,
    val downloadingHandles: Set<String>,
    val downloadedLocalUris: Map<String, String>,
    val readySidecars: Set<List<String>>,
)

internal fun downloadTickNeedsRepublish(
    last: DownloadHandleSnapshot?,
    next: DownloadHandleSnapshot,
): Boolean = last != next

@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val appContext: Context,
    private val catalogRepository: CatalogRepository,
    private val favoritesRepository: FavoritesRepository,
    private val followedSeriesRepository: FollowedSeriesRepository,
    private val titleFeedbackRepository: TitleFeedbackRepository,
    private val deviceDownloads: DeviceDownloadsRepository,
    private val apiProvider: ApiProvider,
    private val syncAccountRepository: SyncAccountRepository,
    private val settingsRepository: ServerSettingsRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val syncedProgressDao: SyncedProgressDao,
    private val connectivityProbe: ConnectivityProbe,
    /** Smart downloader (8 Dec 2026): only for the honest reuse message — the service adopts. */
    private val adoption: SmartDownloadAdoption,
    /**
     * Multimovies UI/UX top-10 #6 (Dec 2026): the remembered server — the
     * print that actually played last visit. Nullable with a null default
     * so the ViewModel stays constructible without the store (tests, and
     * any caller that ranks fresh); a null store means "no memory", never
     * an error.
     */
    private val preferredPrintStore: PreferredPrintStore? = null,
    /**
     * 3714: application-lifetime scope for the download pipeline.
     * The resolve/enqueue work used to run in viewModelScope, so
     * leaving Detail to check Downloads cancelled it before any row
     * existed — "Preparing download…" then an empty Downloads tab.
     * A download the viewer asked for must survive leaving the page;
     * only its messages are page-scoped. Null in tests/manual
     * construction, where viewModelScope stands in.
     */
    @CacheScope private val appKeepScope: CoroutineScope? = null,
    /** Predictive prewarm mint starter; null in hand-built tests. */
    private val mintWarmStarter: MintWarmStarter? = null,
    /** Download ad triggers; null in hand-built tests. Fire-and-forget only. */
    private val downloadAdTriggers: DownloadAdTriggers? = null,
    // Null in hand-built tests; Hilt supplies the real purge.
    private val resumeIdentityPurge: ResumeIdentityPurge? = null,
    /**
     * 31 Dec 2026: the cache-keep ledger Downloads reads. Detail
     * observed only device-file rows, so a failed keep was silent
     * here. Null in hand-built tests = device rows only, as before.
     */
    private val cacheRepository: CacheRepository? = null,
    /** Free-plan download gate; null in hand-built tests. */
    private val premiumGate: com.raddstream.app.data.downloads.PremiumDownloadGate? = null,
) : ViewModel() {

    /**
     * Download ad ask beside the download, never in front of it: the
     * tap/start path launches this and moves on, so a slow or broken
     * ad path cannot delay the sheet, the enqueue or a first frame.
     * Panel OFF / no provider answers None inside the triggers.
     */
    private fun downloadAd(ask: suspend DownloadAdTriggers.() -> Unit) {
        val triggers = downloadAdTriggers ?: return
        keepScope.launch { runCatching { triggers.ask() } }
    }

    /** The scope download work runs in — see [appKeepScope]. */
    private val keepScope: CoroutineScope
        get() = appKeepScope ?: viewModelScope

    private val postId: Int = (savedStateHandle[Screen.Detail.ARG_POST_ID] as? String)?.toIntOrNull()
        ?: (savedStateHandle[Screen.Detail.ARG_POST_ID] as? Int)
        ?: -1

    /**
     * Phase 7 (M1): the v2 work id, when this screen was opened from a v2 list.
     * -1 means "not a v2 row" — the v1 path below. A nav argument arrives as a
     * Long from the typed argument, or as a String from a deep link; both read.
     */
    private val workId: Long = (savedStateHandle[Screen.Detail.ARG_WORK_ID] as? Long)
        ?: (savedStateHandle[Screen.Detail.ARG_WORK_ID] as? String)?.toLongOrNull()
        ?: (savedStateHandle[Screen.Detail.ARG_WORK_ID] as? Int)?.toLong()
        ?: -1L

    /**
     * Round-6 motion (Nov 2026): the shared-element key for this
     * title's hero — "poster-<workId>" for a v2 row, "poster-<postId>"
     * for a v1 row. The same id the navigation route carried, so it
     * matches the key the source poster (Library / Search / Home)
     * registered. The hero carries sharedElement(key) only once the
     * infra's SharedTransitionLayout hands the screen its scopes;
     * until then this is just the key, and the hero renders exactly
     * as before.
     */
    /**
     * Season-search: the season the opening card named (a Search
     * Season 2 card), 0/null for a family open. Read like the other
     * nav arguments — Int from the typed route, String from a link.
     */
    private val requestedOpenSeason: Int? =
        ((savedStateHandle[Screen.Detail.ARG_OPEN_SEASON] as? Int)
            ?: (savedStateHandle[Screen.Detail.ARG_OPEN_SEASON] as? String)?.toIntOrNull())
            ?.takeIf { it > 0 }

    /**
     * Language poster: the audio the tapped card promised,
     * canonical ("tamil"), or null for an ordinary open. Read
     * like the other nav arguments; an unreadable word is no
     * forced audio, never a guess.
     */
    private var requestedOpenAudio: String? =
        com.raddstream.app.network.models.WireText.normalizeLanguage(
            savedStateHandle[Screen.Detail.ARG_OPEN_AUDIO] as? String,
        )

    val sharedElementKey: String
        // Must spell the source card key exactly (sharedPosterKey):
        // season and card language included, or a Season 2 / Malayalam
        // poster has no element to morph from -- and duplicate keys
        // on the source side blanked the Malayalam poster (APK4673).
        get() = (if (workId >= 0) "poster-$workId" else "poster-$postId") +
            (requestedOpenSeason?.let { "-season-$it" } ?: "") +
            (requestedOpenAudio?.let { "-lang-$it" } ?: "")

    /** The v1 post id the favorite/resume/adoption calls may use — 0 until the v2 bridge resolves. */
    private var resolvedPostId: Int = postId

    /**
     * Chunk 2 (2026-11-29, D-GAP-1 + D-GAP-4): the last post-health
     * keys this screen recorded — one for the dead end, one for the
     * similar-rail failure. A dead end is a state the ViewModel
     * re-publishes on every refresh, so the record fires only on a
     * transition (see [postHealthRecordKey]): a repeat publish of the
     * same reason is not a new failure.
     */
    private var lastRecordedDeadEndKey: String? = null
    private var lastRecordedRailKey: String? = null

    private val _uiState = MutableStateFlow(
        DetailUiState(
            selectedBand = DetailManualBandMemory.recall(
                DetailManualBandMemory.key(postId, workId),
            ) ?: LadderForScope.AUTO,
            episodeRowSeason = requestedOpenSeason,
            seasonIdentity = requestedOpenSeason,
            openAudioLanguage = requestedOpenAudio,
        ),
    )
    val uiState = _uiState.asStateFlow()

    // Perf (29 Dec 2026): download progress on its own flow, so a
    // percent tick never copies/recomposes the whole Detail page (see
    // DetailDownloadProgressState). Declared above init like _uiState:
    // the downloads collector's first emit can land during init.
    private val _downloadProgressState = MutableStateFlow(DetailDownloadProgressState())
    val downloadProgressState = _downloadProgressState.asStateFlow()

    /** DT-3: true once the viewer picked the episode row's season by hand — the default then stops overriding it. */
    private var episodeRowSeasonUserPicked: Boolean = requestedOpenSeason != null
    /**
     * Every face in the one cast row: credited cast, directors, and
     * the scraped cast string. Resolving only the scraped string left
     * credited-only people (and every director) on initials forever
     * when the detail wire carried people but no cast text.
     */
    private fun detailPeopleNames(detail: PostDetail): List<String> =
        (detail.castPeople.orEmpty().map { it.name } +
            detail.directorPeople.orEmpty().map { it.name } +
            parseCastNames(detail.castNames))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    /**
     * P2 cast (Nov 2026): the cast row's photos, resolved once per
     * detail load. Names fetch concurrently but capped
     * ([CAST_PHOTO_CONCURRENCY] at a time, billing order first — the
     * repository caches per process, so a re-open costs nothing); a
     * per-name failure — 503, network — swallows to null, so one dead
     * lookup never fails the row. Names already in
     * [DetailUiState.castPhotos] are not re-fetched.
     */
    private fun loadCastPhotos(names: List<String>) {
        val missing = names.filter { it !in _uiState.value.castPhotos }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            // Launch fix (13 Dec 2026): publish each photo as it lands.
            // awaitAll held every face hostage to the slowest lookup, so
            // the row sat on initials long after most photos had arrived.
            // Each lookup is capped at 5 s and a failed one retries once;
            // a lookup that ANSWERED (person or honest miss) is
            // remembered, a failed one is not cached as null.
            // Perf (29 Dec 2026): at most CAST_PHOTO_CONCURRENCY lookups
            // in flight — a full cast + directors used to fire every
            // person request at once, competing with the detail/play
            // traffic for connections. The retry delay holds its slot,
            // so a failing name briefly throttles the queue behind it
            // rather than bursting a second wave.
            missing.mapWithConcurrencyCap(CAST_PHOTO_CONCURRENCY) { name ->
                var attempt = 0
                var answered = false
                var photo: String? = null
                while (!answered && attempt < 2) {
                    attempt++
                    try {
                        photo = withTimeout(5_000L) {
                            catalogRepository.getPerson(name)?.photoUrl
                                ?.takeIf { it.isNotBlank() }
                        }
                        answered = true
                    } catch (ex: TimeoutCancellationException) {
                        if (attempt < 2) delay(1_500L)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        if (attempt < 2) delay(1_500L)
                    }
                }
                if (answered || photo != null) {
                    _uiState.update {
                        it.copy(castPhotos = it.castPhotos + (name to photo))
                    }
                }
            }
        }
    }

    // Buffer 1: a Play event emitted before the Detail collector
    // is active must not park forever (winner crowned, no player,
    // earnvids 31 Dec 2026). Latest event wins in the collector.
    // Latest tap wins: oldest buffered event drops instead of
    // parking emit forever and bricking playStarting.
    private val _navEvents = MutableSharedFlow<DetailNavigationEvent>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val navEvents: SharedFlow<DetailNavigationEvent> = _navEvents.asSharedFlow()

    // Detail-crash NPE (2026-11-28, Revyl trace): Kotlin runs property
    // initializers and init blocks in TEXTUAL order, and init launches
    // collectors on Dispatchers.Main.immediate whose first StateFlow emit
    // lands SYNCHRONOUSLY, during init itself — the trace proves it (the
    // <init> frame sits under the emit). These fields are read on that
    // first emit (publishPrimaryActions, via observeDownloads), so they
    // MUST be declared above init: before this move, freeQualityCap sat
    // below init and was still JVM-default null when qualityChipsFor read
    // it, which killed the process on the first Detail open of a cold
    // process. NEVER declare a field read on the init path below init.
    // Entitlement facts, evaluated at read time (leak fix): a
    // cached vip=true whose vip_until passed (stale trial), or a
    // trial countdown that has decayed to zero, entitles nothing
    // — the old `serverVip = earned?.vip == true` kept both live
    // until the next poll happened to land. A live trial entitles
    // exactly like premium, even before the entitlement refresh
    // that would also say vip=true.
    private var entitlementVip: Boolean = false
    private var entitlementVipUntilSec: Double = 0.0
    private var trialStoredSeconds: Double = 0.0
    private var trialRecordedAtMs: Long = 0L
    private var vipPassWarmInFlight: Boolean = false
    private val serverVip: Boolean
        get() = VipQualityGate.viewerEntitled(
            entitlementVip, entitlementVipUntilSec,
            trialStoredSeconds, trialRecordedAtMs,
            com.raddstream.app.data.TrustedClock.nowMs(),
        )

    /**
     * The operator's switch, not this screen's opinion. OFF is the shipped default
     * (feature_quality_gate=0 live): until remote config positively says on, no rung
     * is hidden from a free viewer. [premiumAccess] is what every gate call passes.
     */
    private var qualityGateEnabled: Boolean = true
    private var premiumForAll: Boolean = false
    private var freeQualityCap: String = "720p" // Free plan cap; Player/settings shipped 720, Detail alone seeded 480 (auto cap mismatch)
    /** Data Saver and Wi-Fi-only downloads — both on by default, both the viewer's own choice. */
    private var dataSaver: Boolean = true
    private var wifiOnlyDownloads: Boolean = true
    private var deferredDownloadIds: Set<String> = emptySet()
    // b3745 single resolver inputs, mirrored like PlayerViewModel.
    private var defaultQualityBand: String = LadderForScope.AUTO
    private var defaultQualitySet: Boolean = false
    private var panelDownloadDefaultQuality: String? = null

    /** True while the network is Wi-Fi; anything else is mobile data for these two switches. */
    private val onWifi: Boolean get() = connectivityProbe.current() == NetworkClass.WIFI

    /**
     * Diagnostics overhaul (2026-11-29): the transient failure this
     * detail load already survived — a timed-out or broken detail
     * attempt that a retry then answered. Read by
     * [publishViewerContent] when the answer turns out to hold zero
     * releases, so the dead end can say the load fought the network
     * instead of silently claiming the title has no versions. Null on
     * a clean load, and reset at the top of every [loadDetail]. A
     * field read on the init path lives ABOVE init — see the
     * Detail-crash note on [serverVip].
     */
    private var lastLoadFailure: ApiOutcome? = null

    /**
     * The viewer's regional-dub preference; [UserRegion.DEFAULT] until DataStore answers,
     * which already is the shipped default. It only reorders the release selector.
     */
    private var userRegion: String = UserRegion.DEFAULT
    /** Stored subtitle pick for the inline preview; null = never set. */
    private var storedSubtitleLanguage: String? = null

    /**
     * The operator's `feature_flags.downloads`, on until the board says otherwise. Obeyed at
     * [keep], the one choke point every keep affordance on this screen funnels through, so
     * switching the feature off stops bytes reaching the device rather than merely hiding a row.
     */
    private var downloadsEnabled: Boolean = true

    /** Who may see the top rungs: a confirmed member holding a live VIP pass, or everyone while the switch is off. */
    private val premiumAccess: Boolean get() =
        VipQualityGate.premiumAccess(
            qualityGateEnabled,
            // Session 153: the entitlement flag alone does not open them —
            // the stream serves a gated band only to a caller carrying the
            // pass, so a `vip=true` without one is a free viewer for quality
            // purposes. Every gate call below reads this one property, so the
            // ladder, the card, the player Auto and the preresolve all agree.
            qualityVipAccess(serverVip, syncAccountRepository.hasLiveVipPass()),
        )

    // Frame-audit D1 (29 Nov 2026): handles of device downloads this
    // Detail started, so the live banner only ever tracks this title's
    // download — never another screen's.
    // Device-proof crash (7 Dec 2026, Revyl build 2811): these two MUST
    // live above init, like freeQualityCap above (2026-11-28 NPE). The
    // init block launches observeDownloads, whose first StateFlow emit
    // lands synchronously during init and runs updateDownloadBanner —
    // whose rows.filter reads bannerHandles. Below init the field was
    // still JVM-default null, and the filter predicate only runs when
    // rows is non-empty, so a clean open never touched it and the crash
    // waited for the first finished download (Search → detail after a
    // download died twice with "Radd keeps stopping").
    private val bannerHandles = mutableSetOf<String>()
    private var bannerClearJob: Job? = null

    // 31 Dec 2026 (Detail button reset at completion, every
    // device run since 0544): handles of downloads THIS Detail
    // session started, kept for the whole session. The banner
    // handle is deleted 4 s after completion, and when the
    // landed row's handle is substituted (in neither layout nor
    // the reset prepare verdict) that deletion orphaned the
    // READY row — the next keep-ledger tick republished
    // progress without it and the pill fell back to plain
    // "Download" over a file Downloads calls Ready offline.
    // The banner still dismisses; only the title tie survives.
    // Above init like bannerHandles (collector first emit).
    private val sessionDownloadHandles = mutableSetOf<String>()

    // Spacious progress lane (7 Dec 2026): the ledger rows the
    // collector last saw, and the last published per-title progress
    // with its publish time — the ~100 ms throttle's memory. Above
    // init like bannerHandles (2026-11-28 NPE): the collector's first
    // emit runs publishDownloadProgress, which reads these.
    private var latestDownloadRows: List<DeviceDownload> = emptyList()
    private var latestKeepTasks: List<CacheTaskEntity> = emptyList()
    private var lastDownloadProgress: DetailDownloadProgress? = null
    private var lastDownloadProgressPublishMs: Long = 0L

    // Perf (30 Dec 2026): dedupe memory for the two rebuild paths
    // above — the last detail instance + inputs the full rebuild
    // published, and the last download-handle snapshot the ledger
    // collector republished. Above init like bannerHandles: the
    // collectors' first emits land during init and read these.
    private var lastPublishedViewerDetail: PostDetail? = null
    private var lastPublishedViewerInputs: ViewerContentInputs? = null
    private var lastDownloadHandleSnapshot: DownloadHandleSnapshot? = null

    init {
        // B5: opening any title is the first browse — the first-run Pick 3
        // card waits for it, so a viewer who came from Search or Similar
        // unlocks it too, not only a Home tap. Fire-and-forget, same as the
        // other one-time flags; the write is idempotent.
        viewModelScope.launch {
            runCatching { settingsRepository.setFirstBrowseDone(true) }
        }
        loadDetail()
        observeFavorite()
        observeEntitlement()
        observeDownloads()
        observeKeeps()
        // Deleted-file truth (30 Dec 2026): reconcile READY rows
        // on Detail open, not only when the Downloads tab opens —
        // a file deleted outside the app kept painting
        // "Downloaded" here with a dead local tap. Off the main
        // thread; corrections land through observeDownloads.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { deviceDownloads.reconcileReadyFiles() }
        }
    }

    /**
     * Local-play tap guard: true when [uri]'s saved file is
     * provably gone (its row is corrected to FAILED), so the tap
     * falls through to the online/download path instead of
     * opening a dead file. Covers a deletion after this page
     * opened, which the open-time reconcile cannot see.
     */
    private fun downloadedFileMissing(uri: String): Boolean =
        runCatching { deviceDownloads.reconcileReadyLocalUri(uri) }
            .getOrDefault(false)

    /**
     * Which episodes are already on this device: READY downloads only,
     * by their handle. A row still downloading is not downloaded yet —
     * the check appears the moment the bytes land, not while they move.
     * The moving ones ride along as [DetailUiState.downloadingHandles],
     * so the row can say "Downloading" while the keep runs (Detail
     * review, Nov 2026, P1).
     */
    private fun observeDownloads() {
        viewModelScope.launch {
            deviceDownloads.downloads.collect { rows ->
                // Spacious progress lane: the ledger snapshot the
                // per-title progress publishes from.
                latestDownloadRows = rows
                // Perf (30 Dec 2026): a progress-only tick (bytes
                // moving, handles unchanged) republishes nothing —
                // no uiState copy, no primary-action recompute, no
                // sidecar re-stage. The banner/progress below still
                // tick on their own flow. Only a real handle/local-
                // URI/sidecar change takes the full path.
                val snapshot = DownloadHandleSnapshot(
                    downloadedHandles = rows
                        .filter { row -> row.state == DeviceDownloadState.READY && row.handle.isNotBlank() }
                        .map { it.handle }
                        .toSet(),
                    downloadingHandles = rows
                        .filter { row ->
                            (row.state == DeviceDownloadState.QUEUED ||
                                row.state == DeviceDownloadState.DOWNLOADING) &&
                                row.handle.isNotBlank()
                        }
                        .map { it.handle }
                        .toSet(),
                    // 2-button detail (Nov 2026): the local file per
                    // downloaded handle, so "✓ Downloaded" plays it.
                    downloadedLocalUris = rows
                        .filter { row ->
                            row.state == DeviceDownloadState.READY &&
                                row.handle.isNotBlank() &&
                                !row.localUri.isNullOrBlank()
                        }
                        .associate { it.handle to it.localUri!! },
                    readySidecars = rows
                        .filter { row ->
                            row.state == DeviceDownloadState.READY &&
                                !row.localUri.isNullOrBlank() && row.sidecarUris.isNotEmpty()
                        }
                        .map { row ->
                            listOf(row.handle, row.localUri!!) +
                                row.sidecarLabels + row.sidecarUris
                        }
                        .toSet(),
                )
                // Count must never go stale behind the handle gate.
                // Both ledgers: HLS keeps count toward the free
                // download limit exactly like device files (they
                // were invisible here, so the UI limit never saw them).
                val liveCount = countedDownloadKeys(rows).size
                if (liveCount != _uiState.value.savedDownloadCount) {
                    _uiState.update { it.copy(savedDownloadCount = liveCount) }
                }
                if (downloadTickNeedsRepublish(lastDownloadHandleSnapshot, snapshot)) {
                    lastDownloadHandleSnapshot = snapshot
                    // 3941 flaw 1: stage each READY row's audio/subtitle
                    // sidecars under its local URI, so every Detail local
                    // play path (Download button, rung, print) merges
                    // them instead of playing the video-only file mute.
                    rows.filter { row ->
                        row.state == DeviceDownloadState.READY &&
                            !row.localUri.isNullOrBlank() && row.sidecarUris.isNotEmpty()
                    }.forEach { row ->
                        PlayerSessionStore.Instance.stageOfflineSidecars(
                            row.localUri!!,
                            classifyOfflineSidecars(row.sidecarLabels, row.sidecarUris),
                        )
                    }
                    _uiState.update {
                        it.copy(
                            savedDownloadCount = countedDownloadKeys(rows).size,
                            downloadedHandles = snapshot.downloadedHandles,
                            downloadingHandles = snapshot.downloadingHandles,
                            downloadedLocalUris = snapshot.downloadedLocalUris,
                        )
                    }
                    // The Download button flips to "✓ Downloaded" the moment
                    // the file lands — its label is computed, not stored.
                    publishPrimaryActions()
                }
                // Frame-audit D1: the live banner rides the same
                // collector — real bytes / percent / ETA while the
                // download moves, "Downloaded ✓" when it lands.
                updateDownloadBanner(rows)
                // Spacious progress lane: the inline progress row and
                // the sheet rungs ride the same collector, from the
                // same rows — one ledger, three paintings of it.
                publishDownloadProgress()
            }
        }
    }

    /**
     * 31 Dec 2026: keep-ledger ticks republish the same pill —
     * Downloaded / % / Failed+reason for a keep, not only for a
     * device-file row. Read-only here; taps route in
     * [pauseActiveDownload]/[resumeActiveDownload].
     */
    private fun observeKeeps() {
        val repo = cacheRepository ?: return
        viewModelScope.launch {
            repo.tasksFlow().collect { tasks ->
                latestKeepTasks = tasks
                // Keep ticks move the free-download count too.
                val liveCount = countedDownloadKeys(latestDownloadRows).size
                if (liveCount != _uiState.value.savedDownloadCount) {
                    _uiState.update { it.copy(savedDownloadCount = liveCount) }
                }
                publishDownloadProgress()
            }
        }
    }

    /**
     * Counted download identities across both ledgers, deduped by
     * handle: device rows not FAILED + viewer-asked keeps not
     * FAILED/EXPIRED/DELETED. The same rule PremiumDownloadGate
     * enforces at the enqueue doors, so UI and gate never disagree.
     */
    private fun countedDownloadKeys(rows: List<DeviceDownload>): Set<String> {
        val device = rows
            .filter { it.state != DeviceDownloadState.FAILED }
            .map {
                com.raddstream.app.data.downloads.PremiumDownloadGate
                    .identityKey(it.handle)
            }
        val keeps = latestKeepTasks
            .filter { task ->
                task.priorityEnum ==
                    com.raddstream.app.data.cache.CachePriority.USER_REQUESTED &&
                    task.stateEnum !=
                    com.raddstream.app.data.cache.CacheTaskState.FAILED &&
                    task.stateEnum !=
                    com.raddstream.app.data.cache.CacheTaskState.EXPIRED &&
                    task.stateEnum !=
                    com.raddstream.app.data.cache.CacheTaskState.DELETED
            }
            .map { task ->
                task.resourceId?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let {
                        com.raddstream.app.data.downloads.PremiumDownloadGate
                            .identityKey(it)
                    } ?: "keep:${task.id}"
            }
        return (device + keeps).toSet()
    }

    /**
     * Season-pack premium guard for every play/keep door below the
     * UI (pack row, pack-only season sheet, fallback print): the
     * pack holds every episode, so Season 1's free episodes never
     * unlock it. A pack already downloaded is the viewer's own
     * file and is never gated.
     */
    private fun packPremiumLocked(print: RankedPrint): Boolean {
        if (!print.isPacked) return false
        val gate = premiumGate ?: return false
        val downloaded = _uiState.value.downloadedHandles
        if (print.links.any { it.streamId.isNotBlank() && it.streamId in downloaded }) {
            return false
        }
        val titleId = _uiState.value.post?.id?.takeIf { it > 0 }
            ?: resolvedPostId.takeIf { it > 0 } ?: 0
        val season = print.season
            ?: if (_uiState.value.layout?.isSeriesLike == true) 0 else null
        return gate.packLocked(titleId, season, print.episodeFrom, print.episodeTo)
    }

    /**
     * Frame-audit D1 (29 Nov 2026): arm the live banner for a download
     * this Detail just started. The banner shows at once ("Downloading
     * …") and the collector takes over with live numbers on the next
     * progress tick — the viewer never waits for the first tick to know
     * the download started.
     */
    private fun armDownloadBanner(handle: String, printLabel: String) {
        if (handle.isBlank()) return
        bannerHandles += handle
        sessionDownloadHandles += handle
        bannerClearJob?.cancel()
        // Perf (29 Dec 2026): the banner rides the progress flow, not
        // uiState — its text ticks with the ledger and must not
        // recompose the whole page (see DetailDownloadProgressState).
        _downloadProgressState.update {
            it.copy(
                banner = DownloadBannerState(
                    text = "Preparing $printLabel…",
                    progress = null,
                    isComplete = false,
                    handle = handle,
                ),
            )
        }
        _uiState.update {
            // Launch fix (13 Dec 2026): the banner state was never
            // rendered on Detail, so starting a download gave no
            // toast and (on a substituted handle) no progress row.
            // Say it in the snackbar and publish the row at once.
            // A reuse message set just before arming is richer
            // feedback; only fill the snackbar when it is empty.
            val message = it.actionMessage
                ?.takeUnless { msg -> msg == "Preparing download…" }
                ?: "Preparing download — tap View to track progress."
            it.copy(
                actionMessage = message,
                snackbarMessage = message,
                snackbarActionLabel = it.snackbarActionLabel ?: "See downloads",
                snackbarAction = it.snackbarAction ?: SnackbarAction.SEE_DOWNLOADS,
            )
        }
        publishDownloadProgress()
    }

    /** Frame-audit D1: the banner from the live device-download rows. */
    private fun updateDownloadBanner(rows: List<DeviceDownload>) {
        val active = rows.filter { it.handle in bannerHandles }
        if (active.isEmpty()) {
            // A completed banner survives until its 4 s auto-dismiss,
            // even if the row leaves the list first.
            val banner = _downloadProgressState.value.banner
            if (banner != null && !banner.isComplete) {
                _downloadProgressState.update { it.copy(banner = null) }
            }
            return
        }
        val row = active.firstOrNull {
            it.state == DeviceDownloadState.DOWNLOADING || it.state == DeviceDownloadState.QUEUED
        } ?: active.firstOrNull {
            it.state == DeviceDownloadState.PAUSED ||
                it.state == DeviceDownloadState.PARTIAL ||
                it.state == DeviceDownloadState.FAILED
        } ?: active.firstOrNull { it.state == DeviceDownloadState.READY }
            ?: return
        val banner = downloadBannerText(row)
        val current = _downloadProgressState.value.banner
        if (current?.handle == banner.handle && current.text == banner.text &&
            current.isComplete == banner.isComplete
        ) return
        _downloadProgressState.update { it.copy(banner = banner) }
        if (banner.isComplete) {
            bannerClearJob?.cancel()
            bannerClearJob = viewModelScope.launch {
                delay(4_000)
                if (_downloadProgressState.value.banner?.handle == banner.handle) {
                    bannerHandles.remove(banner.handle)
                    _downloadProgressState.update { it.copy(banner = null) }
                }
            }
        } else {
            bannerClearJob?.cancel()
        }
    }

    /**
     * Frame-audit D1: the banner's words, from the row's real numbers —
     * the same bytes / percent / speed / ETA language the Downloads row
     * speaks, so the banner and the row never disagree. A size the
     * server never named shows bytes-so-far alone, never a guessed total.
     */
    private fun downloadBannerText(row: DeviceDownload): DownloadBannerState {
        val label = row.printLabel.ifBlank { row.title }
        val progress = row.progress.takeIf { row.bytesTotal > 0 }
        return when (row.state) {
            DeviceDownloadState.QUEUED ->
                DownloadBannerState("Waiting — $label", progress, isComplete = false, handle = row.handle)
            DeviceDownloadState.DOWNLOADING -> {
                // APK4673: finalization named, never stuck 99%/Stopped.
                if (com.raddstream.app.data.downloads.isFinishingDownload(
                        row.state, row.bytesDownloaded, row.bytesTotal,
                    )
                ) {
                    return DownloadBannerState(
                        "Finishing $label · " +
                            "${QualityOption.formatBytes(row.bytesDownloaded)} saved",
                        progress, isComplete = false, handle = row.handle,
                    )
                }
                val percent = row.percent?.let { " · $it%" } ?: ""
                val bytes = if (row.bytesTotal > 0) {
                    "${QualityOption.formatBytes(row.bytesDownloaded)} / ${QualityOption.formatBytes(row.bytesTotal)}"
                } else {
                    QualityOption.formatBytes(row.bytesDownloaded)
                }
                val speed = if (row.stalled) {
                    "Stopped — check internet"
                } else if (row.bytesPerSec > 0) {
                    DownloadSpeed.formatSpeed(row.bytesPerSec) +
                        (DownloadSpeed.formatEta(row.etaSeconds)?.let { " · ${it.removePrefix("about ")}" } ?: "")
                } else {
                    "checking…"
                }
                DownloadBannerState(
                    "Downloading $label$percent · $bytes · $speed",
                    progress, isComplete = false, handle = row.handle,
                )
            }
            DeviceDownloadState.PAUSED -> DownloadBannerState(
                "Paused — ${QualityOption.formatBytes(row.bytesDownloaded)} of " +
                    "${QualityOption.formatBytes(row.bytesTotal)} saved",
                progress, isComplete = false, handle = row.handle,
            )
            DeviceDownloadState.PARTIAL -> DownloadBannerState(
                "Half saved — tap Retry to finish",
                progress, isComplete = false, handle = row.handle,
            )
            DeviceDownloadState.READY -> DownloadBannerState(
                "Downloaded ✓", progress = 1f, isComplete = true, handle = row.handle,
            )
            DeviceDownloadState.FAILED -> DownloadBannerState(
                "Download stopped — continue from Downloads",
                progress, isComplete = false, handle = row.handle,
            )
        }
    }

    /**
     * Spacious progress lane (7 Dec 2026): every handle that can name
     * a download of THIS title — every print's stream id across the
     * whole work (all seasons and episodes, not only the next one: a
     * season batch downloads episodes beyond the next) plus the
     * prepare answer's own stream ids. The same handle shape
     * [DeviceDownload.handle] carries, so the ledger match is exact —
     * never a title guess, never another title's row.
     */
    private fun titleDownloadHandles(): Set<String> {
        val state = _uiState.value
        val handles = mutableSetOf<String>()
        state.layout?.let { layout ->
            val prints = layout.workPrints +
                layout.seasons.flatMap { season ->
                    season.episodes.flatMap { episode -> episode.prints } + season.packedPrints
                }
            handles += prints.flatMap { it.links }.map { it.streamId }
        }
        (state.downloadPrepare as? DownloadPrepareState.Ready)?.qualities
            ?.mapNotNull { it.streamId }
            ?.let { handles += it }
        // Launch fix (13 Dec 2026): a download this page started may
        // carry a substituted/backup handle that is in neither the
        // layout nor the prepare answer — the progress row then never
        // appeared. The banner's armed handles are this title's too,
        // and the session handles keep that tie after the banner
        // dismisses at completion (31 Dec 2026).
        handles += bannerHandles
        handles += sessionDownloadHandles
        return handles.filter { it.isNotBlank() }.toSet()
    }

    /**
     * Spacious progress lane: publish this title's active download
     * (and the per-handle map for the sheet rungs) from the latest
     * ledger rows. The throttle lives in
     * [shouldPublishDownloadProgress]: presence, row and state changes
     * publish at once, a percent-only change waits out the ~100 ms
     * gap. Called from the ledger collector and from
     * [publishPrimaryActions] — the handles change when the layout
     * lands, and a download that already existed must appear then,
     * not only on the next ledger tick.
     */
    private fun publishDownloadProgress() {
        val state = _uiState.value
        val picked = pickedSeason(state.layout, state)
        // Picked-season scope: another season's active download must
        // not own this season's Download button (pause/resume tap).
        val handles = if (picked == null) {
            titleDownloadHandles()
        } else {
            state.layout?.seasons?.firstOrNull { it.number == picked }
                ?.let { season ->
                    (season.episodes.flatMap { it.prints } + season.packedPrints)
                        .flatMap { it.links }.map { it.streamId }
                }?.filter { it.isNotBlank() }?.toSet().orEmpty()
        }
        val rows = if (picked == null) {
            latestDownloadRows
        } else {
            latestDownloadRows.filter { row ->
                row.scope.season == picked || row.handle in handles
            }
        }
        val deviceCandidate = activeDownloadForTitle(
            rows,
            handles,
            allRows = latestDownloadRows,
            deferredIds = deferredDownloadIds,
            // Episode-exact scope: a READY row only paints
            // Downloaded for the episode the button means (the
            // next one), never for another episode of the season.
            scope = state.layout?.takeIf { it.isSeriesLike }
                ?.let { primaryScope(it, state) }
                ?.let { downloadScope(season = it.first, episode = it.second) }
                ?: downloadScope(season = picked),
            title = if (picked == null) {
                state.post?.let { it.cleanTitle ?: it.title }
            } else {
                null
            },
        )
        val keepCandidate = activeKeepForTitle(
            latestKeepTasks,
            handles,
            scope = state.layout?.takeIf { it.isSeriesLike }
                ?.let { primaryScope(it, state) }
                ?.let { downloadScope(season = it.first, episode = it.second) }
                ?: downloadScope(season = picked),
            title = if (picked == null) {
                state.post?.let { it.cleanTitle ?: it.title }
            } else {
                null
            },
        )
        val candidate = monotonicDetailPercent(
            lastDownloadProgress,
            mergeDetailDownloadCandidates(deviceCandidate, keepCandidate),
        )
        val nowMs = System.currentTimeMillis()
        if (!shouldPublishDownloadProgress(
                lastDownloadProgress,
                candidate,
                lastDownloadProgressPublishMs,
                nowMs,
            )
        ) {
            return
        }
        lastDownloadProgress = candidate
        lastDownloadProgressPublishMs = nowMs
        val byHandle = downloadProgressByHandleFor(latestDownloadRows, handles)
        // Perf (29 Dec 2026): progress flow only — a percent tick must
        // not copy uiState and recompose the whole Detail page.
        _downloadProgressState.update {
            it.copy(progress = candidate, byHandle = byHandle)
        }
    }

    /**
     * Trial/premium quality needs the live VIP pass in hand
     * (qualityVipAccess), and a cold start holds none: the pass
     * is in-memory only, so an entitled trial viewer saw the
     * free ladder until some other door fetched it. Fetch it
     * here and republish; a failed fetch leaves the free ladder
     * (the stream would refuse the gated band anyway), never a
     * painted-but-unplayable premium rung.
     */
    private fun warmVipPassIfEntitled() {
        if (!serverVip || syncAccountRepository.hasLiveVipPass()) return
        if (vipPassWarmInFlight) return
        vipPassWarmInFlight = true
        viewModelScope.launch {
            try {
                runCatching { syncAccountRepository.currentVipPass() }
                publishViewerContent()
            } finally {
                vipPassWarmInFlight = false
            }
        }
    }

    private fun observeEntitlement() {
        viewModelScope.launch {
            syncAccountRepository.entitlement.collect { earned ->
                entitlementVip = earned?.vip == true
                entitlementVipUntilSec = earned?.vipUntil ?: 0.0
                publishViewerContent()
                warmVipPassIfEntitled()
            }
        }
        viewModelScope.launch {
            settingsRepository.trialSecondsRemaining.collect { seconds ->
                trialStoredSeconds = seconds
                publishViewerContent()
                warmVipPassIfEntitled()
            }
        }
        viewModelScope.launch {
            settingsRepository.trialRecordedAtMs.collect { recordedAt ->
                trialRecordedAtMs = recordedAt
                publishViewerContent()
                warmVipPassIfEntitled()
            }
        }
        // N-05 (APP-03): no rewarded-pass collector here — the pass gates nothing on
        // Detail (the quality gate reads server VIP only, and "direct downloads" are not
        // gated by the pass), so collecting its expiry was dead state. AdFreeReader is
        // the one reader that needs the stored expiry, for the ad surfaces.
        viewModelScope.launch {
            settingsRepository.qualityGateEnabled.collect { enabled ->
                qualityGateEnabled = enabled
                publishViewerContent()
            }
        }
        viewModelScope.launch {
            settingsRepository.freeQualityCap.collect { cap ->
                freeQualityCap = cap
                publishViewerContent()
            }
        }
        viewModelScope.launch {
            settingsRepository.dataSaver.collect { enabled ->
                dataSaver = enabled
                com.raddstream.app.player.PlayerSessionStore.Instance.stageDataSaver(enabled)
                // Perf (30 Dec 2026): Data Saver moves only the
                // primary-action labels (Auto band cap), never the
                // layout/ladder — republish those, no full rebuild.
                if (rawDetail != null) publishPrimaryActions()
            }
        }
        viewModelScope.launch {
            settingsRepository.defaultQuality.collect { band ->
                defaultQualityBand = band
                // 3906: saved quality is global default next title.
                if (band.isNotBlank()) _uiState.update {
                    if (it.selectedBand == null || it.selectedBand == LadderForScope.AUTO)
                        it.copy(selectedBand = band) else it
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.defaultQualitySet.collect { set -> defaultQualitySet = set }
        }
        viewModelScope.launch {
            settingsRepository.panelControl.collect { panel ->
                premiumForAll = panel.design.premiumForAll
                panelDownloadDefaultQuality = panel.downloadDefaultQuality
                // Perf (30 Dec 2026): the panel download default
                // moves only the primary-action labels, never the
                // layout/ladder — republish those, no full rebuild.
                // (A panel region change still rebuilds via the
                // userRegion collector below.)
                if (rawDetail != null) publishPrimaryActions()
            }
        }
        viewModelScope.launch {
            settingsRepository.deferredDownloads.collect { ids ->
                deferredDownloadIds = ids
                publishDownloadProgress()
            }
        }
        viewModelScope.launch {
            settingsRepository.aspectMode.collect { name ->
                val mode = com.raddstream.app.player.AspectMode.entries
                    .firstOrNull { it.name == name }
                    ?: com.raddstream.app.player.AspectMode.FIT
                _uiState.update {
                    it.copy(inlineAspect = com.raddstream.app.player.PlayerAuditPolicy.restoredAspect(mode))
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.wifiOnlyDownloads.collect { enabled ->
                wifiOnlyDownloads = enabled
                _uiState.update { it.copy(wifiOnlyDownloads = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.preferredSubtitleLanguage.collect { language ->
                storedSubtitleLanguage = language
                _uiState.update {
                    it.copy(
                        openSubtitleLanguage = LanguageDefaults.effectiveSubtitleLanguage(
                            language, userRegion,
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.userRegion.collect { region ->
                userRegion = region
                _uiState.update {
                    it.copy(
                        region = region,
                        openSubtitleLanguage = LanguageDefaults.effectiveSubtitleLanguage(
                            storedSubtitleLanguage, region,
                        ),
                    )
                }
                publishViewerContent()
            }
        }
        viewModelScope.launch {
            settingsRepository.downloadsFeatureEnabled.collect { enabled ->
                downloadsEnabled = enabled
            }
        }
        // MX #7 — Kids Lock: the live flag. Turning it on while a detail
        // is open re-checks the title on screen — a non-appropriate one
        // blocks at once instead of waiting for a reload. Turning it off
        // while blocked reloads the title the mode had hidden.
        viewModelScope.launch {
            settingsRepository.kidsModeActive.collect { active ->
                val wasBlocked = _uiState.value.kidsBlocked
                _uiState.update { it.copy(kidsMode = active) }
                if (active) {
                    // Re-read against whatever is on screen NOW — the
                    // loaded detail, or the optimistic/fallback header
                    // while the fetch is still in flight (rawDetail is
                    // null then, and the old check let the fetch land
                    // unvetted under the stale kidsOn=false).
                    val state = _uiState.value
                    val shownGenres = rawDetail?.genreList
                        ?: state.post?.genreList
                        ?: state.optimisticDetail?.genreList
                        ?: state.fallbackPost?.genreList
                    if (shownGenres != null && !KidsLock.isKidAppropriateGenres(shownGenres)) {
                        blockDetail()
                    }
                } else if (wasBlocked) {
                    loadDetail()
                }
            }
        }
    }

    /** The ungated catalog answer; every gated view is derived from it on entitlement change. */
    private var rawDetail: PostDetail? = null

    /**
     * Rebuild the presentation from the raw detail and the current viewer. Both the print list
     * and the quality ladder go through [VipQualityGate]; a VIP viewer gets the original objects
     * back unchanged, so this costs nothing on the ordinary paid path.
     */
    private fun publishViewerContent() {
        val detail = rawDetail
        if (detail == null) {
            return
        }
        // Perf (30 Dec 2026): same detail instance + same inputs
        // as the last publish = the page already shows exactly
        // this. Settings/entitlement ticks that changed nothing
        // this rebuild reads must not re-run the layout build,
        // gating, ladder, primary actions and resume reload.
        val inputs = ViewerContentInputs(
            serverVip = serverVip,
            qualityGateEnabled = qualityGateEnabled,
            freeQualityCap = freeQualityCap,
            premiumAccess = premiumAccess,
            userRegion = userRegion,
            loadFailure = lastLoadFailure,
            expandedBands = PlayerSessionStore.Instance
                .peekExpandedBands(expandedScopeKey(null, null)),
        )
        if (!viewerContentRebuildNeeded(
                lastPublishedViewerDetail, lastPublishedViewerInputs, detail, inputs,
            )
        ) {
            return
        }
        lastPublishedViewerDetail = detail
        lastPublishedViewerInputs = inputs
        val artwork = detail.backdropList.ifEmpty {
            listOfNotNull(detail.posterUrl?.takeIf(String::isNotBlank))
        }
        val full = ReleaseLayoutBuilder.build(
            detail.contentType,
            detail.releases,
            artwork,
            detail.seasonArtwork,
            region = userRegion,
            episodeGuide = detail.episodeGuide,
        )
        val state = _uiState.value
        // Detail redesign (Nov 2026): the ladder is the whole work's —
        // the per-episode quality cards left with the episode rows, and a
        // series picks its picture in the player.
        val scope = QualityLadder.forNumberedScope(
            detail.optionGroups,
            null,
            null,
        )
        val premiumLocked = qualityGateEnabled && !serverVip && (
            VipQualityGate.hasPlayablePremiumPrints(full, freeQualityCap) ||
                scope.options.any {
                    (VipQualityGate.isPremiumBand(it.band, freeQualityCap) || VipQualityGate.isPremiumLabel(it.title, freeQualityCap)) &&
                        it.band !in scope.downloadOnlyBands
                }
            )
        // Detail review (Nov 2026, P1): what this viewer can watch, as
        // a pill, not a sentence — VIP reads as one word, a free viewer
        // reads the cap. The free cap is the operator's, so the pill
        // names it rather than a hardcoded 720p.
        val hasPrints = full.workPrints.isNotEmpty() ||
            full.seasons.any { it.hasAnyPrint }
        val includedPill = includedPillFor(
            hasPrints = hasPrints,
            qualityGateEnabled = qualityGateEnabled,
            serverVip = serverVip,
            freeQualityCap = freeQualityCap,
        )
        // The gated layout is computed once and shared: the state update
        // below and the dead-end reason both read it, so the page and its
        // reason can never disagree about what this viewer may take.
        val gatedLayout = VipQualityGate.gate(full, premiumAccess, freeQualityCap)
        val gatedPrints = gatedLayout.workPrints +
            gatedLayout.seasons.flatMap { season -> season.episodes.flatMap { it.prints } + season.packedPrints }
        val deadEndReason = deadEndReasonFor(
            hasReleases = full.totalPrints > 0,
            gatedHasPrints = gatedPrints.isNotEmpty(),
            // RankedPrint.canStart lives in DetailScreen; here it is the
            // same two facts spelled out (a file that plays, or a page).
            gatedPlayable = gatedPrints.any { it.playableHere || it.opensProviderPage },
            gatedKeepable = gatedPrints.any { print -> print.links.any { it.keepable } },
            premiumLocked = premiumLocked,
            // Diagnostics overhaul (2026-11-29): a zero-release answer
            // that arrived over a degraded load says so — see
            // [deadEndReasonFor].
            loadFailure = lastLoadFailure,
        )
        _uiState.update {
            it.copy(
                layout = gatedLayout,
                ladder = VipQualityGate.gate(withExpandedBands(scope, null, null), premiumAccess, freeQualityCap),
                vip = serverVip,
                premiumSourcesLocked = premiumLocked,
                includedPill = includedPill,
                deadEndReason = deadEndReason,
                deadEndKeepPrint = deadEndKeepPrint(gatedPrints, premiumAccess, freeQualityCap),
            )
        }
        // Chunk 2 (2026-11-29, D-GAP-1 + D-GAP-4): the dead end is no
        // longer UI-only — the same sentence the screen shows is
        // recorded per post, so the Problems view can rank unhealthy
        // posts. Only on a transition (see [postHealthRecordKey]): a
        // re-publish of the same reason is the same dead end, not a
        // new one. A healthy publish clears the key, so a LATER dead
        // end with the same reason is a new transition and records
        // again. In release the bus is the no-op, so this is free.
        if (deadEndReason == null) lastRecordedDeadEndKey = null
        postHealthRecordKey(detail.id, deadEndReason, lastRecordedDeadEndKey)?.let { key ->
            lastRecordedDeadEndKey = key
            DiagnosticsBus.recordPostHealth(
                postId = detail.id.toString(),
                title = detail.title,
                outcome = PostHealthOutcome.DEAD_END,
                cause = deadEndReason,
            )
        }
        // 2-button detail (Nov 2026): the two buttons are computed from
        // the same gated layout — labels, enabled state and the tap
        // decision can never disagree about what this viewer may take.
        publishPrimaryActions()
        loadResume()
    }

    /**
     * The resume point and episode marks for this title, from the history
     * this device wrote. A title never watched has neither, and the screen
     * shows a plain Play button instead of a Resume one.
     */
    private fun loadResume() {
        val post = _uiState.value.post
        // Identity of the title this lookup belongs to: a slow
        // answer for title A must never paint its clock on title B
        // (shared 3:19 on a fresh series, 27 Dec 2026).
        val resumePostId = post?.id
        val workRef = post?.workRef?.takeIf { it.isNotBlank() }
            ?: localOnlyWorkRef(post?.id ?: 0, workId)
        if (workRef == null) {
            // No work identity, so no history to look up — the lookup is
            // settled with "never watched", not left hanging.
            _uiState.update { it.copy(resumeLoaded = true) }
            publishPrimaryActions()
            return
        }
        viewModelScope.launch {
            // Poisoned pre-fix clocks never paint as this title's resume.
            // Bounded: a hung purge must not leave resumeLoaded false
            // forever — Play queues on that flag, so an uncapped wait
            // here is a dead first Play tap (filesunny, 31 Dec 2026).
            withTimeoutOrNull(5_000L) { resumeIdentityPurge?.ensure() }
            val rows = runCatching { watchHistoryDao.findWork(workRef) }.getOrNull()
            if (!resumeLookupStillCurrent(resumePostId, _uiState.value.post?.id)) {
                // Stale lookup must not leave a queued Play tap dead:
                // resumeLoaded stays the gate, so open it for the
                // current title (play without resume beats no play).
                if (_uiState.value.post != null && !_uiState.value.resumeLoaded) {
                    _uiState.update { it.copy(resumeLoaded = true) }
                    publishPrimaryActions()
                }
                return@launch
            }
            if (rows == null) {
                _uiState.update { it.copy(resumeLoaded = true) }
                publishPrimaryActions()
                return@launch
            }
            val resume = resumePointFor(rows)
            // The button only shows when its print is still on the page:
            // a resume whose episode lost every print is a dead button.
            val playable = _uiState.value.layout?.let { layout ->
                resumePrintFor(layout, resume) != null ||
                    (resume != null && resume.season > 0 && resume.episode > 0 &&
                        guideEpisode(resume.season, resume.episode)?.guideUnitId != null)
            } ?: false
            _uiState.update {
                it.copy(
                    resume = resume,
                    resumePlayable = playable,
                    resumeLoaded = true,
                    episodeProgress = episodeProgressFor(rows),
                )
            }
            // 2-button detail (Nov 2026): the Play label flips to Resume
            // the moment history answers — it is computed, not stored.
            publishPrimaryActions()
            // Verified-only downloads (Dec 2026): the progress that just
            // landed can advance the next episode past the one prepare
            // verified at load — re-verify for the new target when it did.
            maybeReprepareDownload()
            // S-11: the same landing can advance the next episode past
            // the one the load-time rung pass covered — pre-resolve the
            // new target's print when it moved.
            maybePreresolveNextEpisode()
        }
    }

    /** Play the Resume button's episode: its best print, not the work's. */
    fun playResume() {
        if (futurePlayBlocked()) return
        val layout = _uiState.value.layout
        val resume = _uiState.value.resume
        val print = layout?.let {
            resumePrintFor(it, resume)
                ?: resume?.takeIf { r -> r.season > 0 && r.episode > 0 }
                    ?.let { r -> episodePlayPrint(it, r.season, r.episode) }
        }
        if (print == null) {
            val inline = _uiState.value.inlinePreview?.takeIf { it.url.isNotBlank() }
            val inlinePrint = inline?.let {
                layout?.let { l -> inlineTransferPrint(l, it.releaseId) }
            }
            if (inline != null && inlinePrint != null) {
                playPrint(inlinePrint)
                return
            }
            pruneStaleContinueWatching(resume?.season, resume?.episode)
            // Terminal no-play must end the resolve guard (caller
            // began it): a stuck playStarting queues every later
            // episode tap forever, silent and dead. Message first,
            // then end (end drains a queued episode tap = retry).
            _uiState.update {
                it.copy(actionMessage = "Nothing playable on this title yet. Try again.")
            }
            endPlayResolve()
            return
        }
        playPrint(print)
    }

    // ------------------------------------------------------------------
    // 2-button detail (Nov 2026)
    //
    // The detail page has exactly two buttons — Play and Download.
    // Quality is chosen on the page itself now (APP-02, Phase 4: the
    // selector chips above the buttons, or the browse sheet they open) —
    // the pre-play sheet is gone, so the first tap plays at once
    // (APP-01). The helpers these entry points share live in
    // TwoButtonDetail.kt.
    // ------------------------------------------------------------------

    /**
     * P1 fix: the ladder for one episode, resolved from the detail's own
     * option groups and gated the same way the whole-work ladder is.
     * The detail ladder is built whole-work scope, so for a
     * multi-episode series it is EMPTY and nothing staged from it arms
     * the in-player switch — this is the ladder a series episode
     * actually plays from, and the one [playV2Bundle] stages.
     */
    fun ladderForEpisode(season: Int, episode: Int): LadderForScope {
        val groups = rawDetail?.optionGroups.orEmpty()
        val gated = ladderForEpisodeScope(groups, season, episode, premiumAccess, freeQualityCap)
        // 3834: proven in-manifest bands join, premium still gated out.
        val expanded = withExpandedBands(gated, season, episode)
        // APK4503: guide bands for E4+ (option_groups cap) join here so
        // Play label, episode row, download sheet all see same choice.
        val guide = guideEpisode(season, episode)
        val merged = mergeGuideBands(
            expanded, guide?.guideUnitId, guide?.guideBands.orEmpty(),
            guide?.guideAudioLanguages.orEmpty(), guide?.guideSubtitleLanguages.orEmpty(),
            guide?.guideAudioTruth, guide?.guideSubtitleTruth,
        )
        return merged.copy(options = merged.options.filter {
            VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap)
        })
    }

    /**
     * Lane B (24 Dec): the ONE ladder season/batch download reads for
     * an episode — [ladderForEpisode] (selector bands + guide bands +
     * proven in-copy tiers) unified with the prepare-verified bands
     * when the verdict verified THIS episode, exactly as Detail/Play
     * read it. Before, season chips priced from the episode ladder
     * alone, so a proven 2160p Detail showed could max the download
     * sheet at 1080p/Standard. A fallback verdict's qualities belong
     * to the episode that verified, never to its target episode.
     * Locked bands are not offered as chips (no locked chip exists);
     * the batch start reads this same ladder, so an offered band is
     * the band that saves.
     */
    private fun downloadLadderForEpisode(season: Int, episode: Int): LadderForScope {
        val base = ladderForEpisode(season, episode)
        val ready = _uiState.value.downloadPrepare as? DownloadPrepareState.Ready
            ?: return base
        val scope = season to episode
        val verifiedHere = ready.verifiedEpisode == scope ||
            (ready.verifiedEpisode == null && ready.targetEpisode == scope)
        if (!verifiedHere) return base
        val verified = verifiedDownloadLadder(
            ready.qualities,
            backupsByBand = base.options.associate { it.band to it.backupHandles },
            categoryByBand = base.options.associate { it.band to it.streamCategory },
            sizeByBand = base.options.associate { it.band to it.sizeBytes },
        )
        val unified = expandProvenTierBands(unifyProvenLadder(base, verified))
        return unified.copy(options = unified.options.filter { !isLocked(it) })
    }

    private fun guideEpisode(season: Int, episode: Int): EpisodeGroup? =
        _uiState.value.layout?.seasons?.firstOrNull { it.number == season }
            ?.episodes?.firstOrNull { it.numberWithinSeason == episode }

    /** 3834 Lane A: merge player-proven in-manifest bands for this scope. */
    private fun expandedScopeKey(season: Int?, episode: Int?): String? {
        val post = _uiState.value.post
        val workRef = post?.workRef?.takeIf { it.isNotBlank() } ?: rawDetail?.workRef?.takeIf { it.isNotBlank() }
            ?: localOnlyWorkRef(post?.id ?: 0, workId)
        return PlayerSessionStore.expandedBandsKey(workRef, season, episode)
    }

    /** 3843: return from Player — adopt proven bands + picked band, republish chips. */
    fun onDetailVisible() {
        val state = _uiState.value
        val layout = state.layout
        val scope = if (layout?.isSeriesLike == true) {
            primaryScope(layout, state)
        } else null
        val picked = PlayerSessionStore.Instance.peekPickedBand(expandedScopeKey(scope?.first, scope?.second))
        // APK4634: adopt the player's pick truthfully, Auto included.
        val band = detailSelectedBandAfterPlayerReturn(state.selectedBand, picked)
        if (band != state.selectedBand) {
            _uiState.update { it.copy(selectedBand = band) }
        }
        // 3889: returning from player must re-read history —
        // Bandaa/Poison showed Play again while Grey showed Resume.
        loadResume()
        publishPrimaryActions()
    }

    private fun withExpandedBands(ladder: LadderForScope, season: Int?, episode: Int?): LadderForScope {
        val workRef = _uiState.value.post?.workRef ?: rawDetail?.workRef
        val key = expandedScopeKey(season, episode)
        val bands = PlayerSessionStore.Instance.peekExpandedBands(key)
        // Revyl v79: server quality_options are the adaptive rungs
        // inside a 1080p-labelled print; without them a free viewer
        // saw only a locked 1080p chip and no 720p choice pre-play.
        val detailBands = rawDetail?.releases.orEmpty()
            .filter { release ->
                season == null || (release.seasonNumber == season &&
                    (release.episodeNumber == null ||
                        release.episodeNumber == episode))
            }
            .flatMap { it.qualityOptions.orEmpty() }
            .filterNotNull().map { it.trim().lowercase() }
            .filter { it.isNotBlank() }.distinct()
        val allBands = (detailBands + bands).distinct()
        val merged = if (allBands.isEmpty()) ladder
            else mergeExpandedQualityBands(ladder, allBands)
        // Team B (APK4480): proven tiers inside the copy join
        // before first play too, so Detail/Play/Download offer
        // the same 480/720/1080 choice for the same copy.
        return expandProvenTierBands(merged)
    }

    /**
     * Audit Detail #1 (Nov 2026): the ladder the Video row chooses
     * from — the next episode's for a series (the same scope Play
     * uses), the whole work's otherwise. A series episode with no
     * ladder falls back to the whole-work ladder, which is EMPTY for a
     * multi-episode series by design — so the row hides there instead
     * of offering another episode's qualities.
     */
    private fun videoScopeLadder(state: DetailUiState = _uiState.value): LadderForScope {
        val layout = state.layout ?: return state.ladder
        if (!layout.isSeriesLike) return state.ladder
        val next = primaryScope(layout, state) ?: return state.ladder
        val episodeLadder = ladderForEpisode(next.first, next.second)
        return if (episodeLadder.isEmpty) state.ladder else episodeLadder
    }

    /**
     * Picked season, or null (no pick). APK4625: the pick is identity,
     * not a layout guess — a layout that does not carry it yet (not
     * loaded, or partial) must not demote Play/Download to Season 1.
     * Scope helpers answer null for a season with no playable row,
     * which is the honest state until the full layout lands.
     */
    private fun pickedSeason(layout: ReleaseLayout?, state: DetailUiState): Int? {
        if (!episodeRowSeasonUserPicked) return null
        return state.episodeRowSeason?.takeIf { it > 0 }
    }

    /** Resume allowed to drive primary buttons under the picked-season scope. */
    private fun primaryResume(layout: ReleaseLayout?, state: DetailUiState): ResumePoint? =
        state.resume.takeIf { state.resumePlayable }
            ?.takeIf { resumeInPickedScope(pickedSeason(layout, state), it.season) }

    /**
     * THE primary scope: Detail label, Play tap, quality selector,
     * Download sheet/prepare and downloaded URI all read this one
     * episode. Picked season wins over other-season resume.
     */
    private fun primaryScope(layout: ReleaseLayout?, state: DetailUiState): Pair<Int, Int>? {
        if (layout?.isSeriesLike != true) return null
        val resumeScope = primaryResume(layout, state)
            ?.takeIf { it.season > 0 && it.episode > 0 }
            ?.let { it.season to it.episode }
            ?.takeIf { scope ->
                layout.seasons.any { season ->
                    season.number == scope.first &&
                        season.episodes.any { it.numberWithinSeason == scope.second }
                }
            }
        return pickedPrimaryScope(
            pickedSeason(layout, state), resumeScope, primaryNextEpisode(layout, state),
        )
    }

    /**
     * The two buttons, computed from the same state the decision tree
     * reads — labels, enabled state and hints can never disagree with
     * what the tap does. Called whenever the inputs change: detail
     * load, entitlement change, resume landing, download landing.
     */
    private fun publishPrimaryActions() {
        val state = _uiState.value
        val layout = state.layout
        val picked = pickedSeason(layout, state)
        val resume = primaryResume(layout, state)
        val bestPrint = if (layout != null && picked != null) {
            layout.seasons.firstOrNull { it.number == picked }
                ?.let { season ->
                    (season.episodes.flatMap { it.prints } + season.packedPrints)
                        .filter { it.playableHere }.maxByOrNull { it.rankKey }
                }
        } else {
            layout?.let { bestPlayablePrintOf(it, premiumAccess, freeQualityCap) }
        }
        // APP-02: the selector's chips, from the same scope Play uses —
        // and the selection re-validated against them, so a stale or
        // newly-locked band falls back to Auto instead of labelling a
        // button with a quality the tap cannot play.
        val chips = qualityChipsFor(selectorLadder(), premiumAccess, freeQualityCap)
        // 27 Dec: chips empty while ladder/prepare reloads must not
        // erase a manual pick back to Auto (Sacred 1080p -> Auto).
        val resolvedBand = if (chips.isEmpty()) {
            state.selectedBand ?: LadderForScope.AUTO
        } else {
            resolveSelectedBand(chips, state.selectedBand)
        }
        // Perf (29 Dec 2026): only the provider-page question is asked
        // of the print list, and only when nothing plays here — answer
        // it with a short-circuiting any() instead of flatMapping every
        // episode's prints into a throwaway list on every publish
        // (this runs on each download-ledger tick too).
        val providerOnly = bestPrint == null && layout != null && run {
            val seasons = if (picked != null) {
                layout.seasons.filter { season -> season.number == picked }
            } else {
                layout.seasons
            }
            (picked == null && layout.workPrints.any { it.opensProviderPage }) ||
                seasons.any { season ->
                    season.packedPrints.any { it.opensProviderPage } ||
                        season.episodes.any { episode ->
                            episode.prints.any { it.opensProviderPage }
                        }
                }
        }
        // b3729 truth consistency: ONE next-episode value feeds the
        // Play label, the episode row's Next mark, the download target
        // and the default row season. Before, Play followed the picked
        // season / resume while the Next mark read the overall first
        // unwatched — button and list named different episodes
        // (One Piece slice). Resume wins when its episode is on the
        // page; else the primary (picked-season) next.
        val primaryNext = if (layout?.isSeriesLike == true) {
            primaryNextEpisode(layout, state)
        } else {
            null
        }
        val resumeScope = resume?.takeIf { it.season > 0 && it.episode > 0 }
            ?.let { it.season to it.episode }
            ?.takeIf { scope ->
                layout?.seasons?.any { season ->
                    season.number == scope.first &&
                        season.episodes.any { it.numberWithinSeason == scope.second }
                } == true
            }
        val publishedNext = pickedPrimaryScope(picked, resumeScope, primaryNext)
        val canPlay = resume != null || bestPrint != null || primaryNext != null

        // --- Play -------------------------------------------------------
        // Audit Detail #1 (Nov 2026): the button no longer bakes a
        // quality into its label — the Video row below it carries the
        // quality now ("Video: 720p" / "Video: Auto · up to 1080p").
        // Resume keeps its episode + time left: that is resume info,
        // not a quality claim.
        var playLabel: String
        var playHint: String? = null
        when {
            resume != null -> {
                playLabel = resume.label
            }
            layout?.isSeriesLike == true -> {
                val next = primaryNext
                if (next == null) {
                    playLabel = "Play"
                    playHint = state.deadEndReason ?: "This title isn't available right now. Try again later."
                } else {
                    val (season, episode) = next
                    val episodeLadder = ladderForEpisode(season, episode)
                    // Screenshot pass 4 (1 Dec 2026): only an EXPLICIT
                    // pick names the button. The old fallback named the
                    // ladder's Auto pointer ("Play S1 E3 · 1080p") while
                    // the tap plays Auto, which starts at the 480p
                    // default — the footer then honestly reads 480P and
                    // the button looks like a lie. An Auto tap reads
                    // without a band, like the HLS branch below it.
                    // Explicit pick only: selectedRungFor(AUTO) is
                    // the first-tap rung, and naming it promised a
                    // band the Auto resolver/race may not start
                    // (slow link, Data Saver, mint fallback).
                    val band = resolvedBand.takeIf { it != LadderForScope.AUTO }
                        ?.let { selectedRungFor(episodeLadder, it)?.band }
                    playLabel = if (band != null) "Play S$season E$episode · ${shortBandLabel(band)}" else "Play S$season E$episode"
                }
            }
            state.ladder.options.any { isManifestOption(it) && it.hasPlayableCopy } -> {
                // Manifest (HLS or DASH) available: the tap starts
                // Auto — the quality changes in-player.
                playLabel = "Play"
                playHint = "Plays instantly, quality changes while playing."
            }
            else -> {
                // Screenshot pass 4 (1 Dec 2026): only an EXPLICIT pick
                // names the button — the same over-promise as the series
                // branch above. The old fallback named the ladder's Auto
                // pointer ("Play · 1080p") while the tap plays Auto from
                // the 480p default, so the player footer honestly read
                // 480P against a 1080p promise. An Auto tap reads plain
                // "Play", like the HLS branch above it.
                val band = resolvedBand.takeIf { it != LadderForScope.AUTO }
                    ?.let { selectedRungFor(state.ladder, it)?.band }
                playLabel = if (band != null) "Play · ${shortBandLabel(band)}" else "Play"
            }
        }
        if (providerOnly) {
            playLabel = "Watch on the provider's page"
            playHint = "This title plays on the provider's own page, with its own player and ads."
        }
        val playEnabled = canPlay || providerOnly
        if (!playEnabled) {
            playHint = state.deadEndReason ?: "This title isn't available right now. Try again later."
        }

        // --- Download ---------------------------------------------------
        // Audit Detail #2 (Nov 2026): the button names its cost before
        // the tap — the band and the size the server named, never
        // invented. A series names its episode too. The band is the
        // viewer's Video-row pick when one is set, else the sheet's
        // recommended band.
        val downloadedUri = downloadedUriForTitle()
        val videoLadder = videoScopeLadder(state)
        // Frame-audit P2 (29 Nov 2026): the Video row shows what actually
        // plays — when Auto's pick is capped to 480p by Data Saver on
        // mobile data, the row says "Auto · starts at 480p" instead of
        // promising the ceiling while the first frame plays at 480p.
        val videoQualityText = videoQualityTextFor(
            videoLadder,
            state.selectedBand,
            dataSaverCapped = resolvedBand == LadderForScope.AUTO && run {
                val best = videoLadder.effectiveAutoBand
                    ?: videoLadder.options.firstOrNull { it.hasPlayableCopy }?.band
                best != null &&
                    DataSaver.capBand(best, videoLadder.options.map { it.band }, dataSaver, onWifi) != best
            },
            // Auto names the resolver's locked start band, the
            // same answer staging/initialPlayBand send to Play.
            autoStartBand = if (resolvedBand == LadderForScope.AUTO) {
                autoStartBandForLadder(videoLadder)
            } else {
                null
            },
        )
        // APP-02: the Download button names the picked band — and its
        // size when the server named one, never invented (audit Detail
        // #2: the blind download). Auto keeps the bare "Download".
        // These are the LEGACY rules — the prepare verdict below
        // overrides them whenever a prepare ran for this title, so the
        // button is the verified answer, never the ladder's guess.
        val legacyDownloadLabel = if (downloadedUri != null) {
            "✓ Downloaded"
        } else if (resolvedBand != LadderForScope.AUTO) {
            val picked = chips.firstOrNull { it.band == resolvedBand }
            // Frame-audit D1: the size is the plausible one only.
            val size = picked?.option?.sizeBytes
                ?.let { QualityOption.plausibleSizeLine(it)?.let { line -> " · $line" } }.orEmpty()
            "Download · ${shortBandLabel(resolvedBand)}$size"
        } else {
            // Auto download names its actual band: Detail may show
            // 1080p max while Auto/Data-Saver saves 480p (APK4397
            // Dhurandhar). The button must say what will save.
            val direct = directDownloadOption(
                videoLadder, state.selectedBand, premiumAccess, freeQualityCap,
                dataSaver, onWifi, panelDownloadDefaultQuality,
            )
            if (direct != null) "Download · ${shortBandLabel(direct.band)}" else "Download"
        }
        val legacyDownloadEnabled = when {
            state.kidsMode -> false
            layout == null -> false
            layout.isSeriesLike -> {
                val next = publishedNext
                next != null && (
                    ladderForEpisode(next.first, next.second).options
                        .any { it.hasDownloadCopy } ||
                        guideEpisode(next.first, next.second)?.guideUnitId != null ||
                        episodeHasKeepable(layout, next.first, next.second)
                    )
            }
            else -> state.ladder.options.any { it.hasDownloadCopy } || bestPrint != null ||
                state.deadEndKeepPrint != null
        }
        val legacyDownloadHint = when {
            state.kidsMode -> "Downloads are off in Kids Mode."
            downloadedUri != null -> "Saved on this device — tap to play it."
            layout?.isSeriesLike == true -> "Save the next episode or the whole season."
            !legacyDownloadEnabled -> "Nothing to save for this title."
            else -> null
        }
        // Verified-only downloads (Dec 2026): the prepare verdict owns
        // the button. While it is in flight the button reads "Preparing
        // download..." and is disabled; with verified qualities it reads
        // plain "Download" and is enabled; with none it reads "No
        // download available" and is disabled — no toast, no popup, and
        // no tap that can end in "could not verify". A title already on
        // this device, Kids Mode, and a title with no prepare at all keep
        // the legacy rules above, unchanged.
        // Team D3: Ready label from the verified qualities via the
        // same direct option the tap saves (movie: selected band;
        // series: the next episode's band pref, as downloadSeriesRow
        // reads). A season-fallback verdict (verified only on a
        // later episode) keeps the bare label — naming that band
        // would promise it for the next episode.
        val effectivePrepare = (state.downloadPrepare as? DownloadPrepareState.Ready)
            ?.takeIf { !prepareVerdictStaleForScope(it, publishedNext) }
            ?: if (state.downloadPrepare is DownloadPrepareState.Ready) {
                DownloadPrepareState.Loading
            } else {
                state.downloadPrepare
            }
        val readyLabel = (effectivePrepare as? DownloadPrepareState.Ready)?.let { ready ->
            when {
                layout?.isSeriesLike != true -> readyDownloadLabel(
                    ready.qualities, state.selectedBand, premiumAccess,
                    freeQualityCap, dataSaver, onWifi, panelDownloadDefaultQuality,
                )
                ready.verifiedEpisode == null || ready.verifiedEpisode == publishedNext ->
                    readyDownloadLabel(
                        ready.qualities,
                        publishedNext?.let { state.episodeBandPrefs[it] } ?: state.selectedBand,
                        premiumAccess, freeQualityCap, dataSaver, onWifi,
                        panelDownloadDefaultQuality,
                    )
                else -> "Download"
            }
        }
        val (downloadLabel, downloadEnabled, downloadHint) = downloadButtonState(
            downloadedUri = downloadedUri,
            kidsMode = state.kidsMode,
            prepare = effectivePrepare,
            legacyLabel = legacyDownloadLabel,
            legacyEnabled = legacyDownloadEnabled,
            legacyHint = legacyDownloadHint,
            isSeriesLike = layout?.isSeriesLike == true,
            readyLabel = readyLabel,
            // Season-scope prepare: the hint names what the tap can
            // actually save — the next episode, or the whole season
            // alone when only a later episode verified.
            nextEpisode = publishedNext,
        )

        _uiState.update {
            it.copy(
                playLabel = playLabel,
                playEnabled = playEnabled,
                playHint = playHint,
                videoQualityText = videoQualityText,
                downloadLabel = downloadLabel,
                downloadEnabled = downloadEnabled,
                downloadHint = downloadHint,
                downloadedUri = downloadedUri,
                // DT-3: the next episode and the episode row's season,
                // from the same inputs Play reads — the row and the
                // button can never disagree about what is next. The
                // season default only applies until the viewer picks a
                // season by hand (selectEpisodeRowSeason); a hand-picked
                // season the layout no longer carries falls back to the
                // default instead of stranding the row.
                nextEpisode = publishedNext,
                // APK4625: identity follows the pick, never the
                // layout's current contents — dropping it here made
                // a Season 3 open paint as Season 1.
                seasonIdentity = state.seasonIdentity,
                episodeRowSeason = resolveEpisodeRowSeason(
                    userPicked = episodeRowSeasonUserPicked,
                    pickedSeason = state.episodeRowSeason,
                    publishedNextSeason = publishedNext?.first,
                    defaultSeason = defaultEpisodeRowSeason(
                        layout, state.episodeProgress, resume,
                    ),
                ),
                // APP-02: the selector's chips and the re-validated
                // selection — published beside the labels, from the same
                // inputs, so the chips and the buttons can never disagree.
                qualityOptions = chips.map { chip -> chip.option },
                lockedQualityBands = chips.filter { chip -> chip.isLocked }.map { chip -> chip.band }.toSet(),
                selectedBand = detailSelectedBandAfterPublish(state.selectedBand, resolvedBand),
            )
        }
        // Spacious progress lane: the handles change when the layout
        // lands — a download that already existed must appear then,
        // not only on the next ledger tick.
        publishDownloadProgress()
        // Team A: a queued instant-Play tap fires from here — every
        // landing that can complete it (layout, resume, entitlement)
        // republishes through this function. Cleared BEFORE firing so
        // the re-entrant publish cannot double-fire.
        val now = _uiState.value
        when {
            pendingPlayShouldFire(
                playPending = now.playPending,
                hasLayout = now.layout != null,
                resumeLoaded = now.resumeLoaded,
                playEnabled = now.playEnabled,
            ) -> {
                _uiState.update { it.copy(playPending = false) }
                playPrimary()
            }
            pendingPlayShouldGiveUp(
                playPending = now.playPending,
                isLoading = now.isLoading,
                hasLayout = now.layout != null,
                resumeLoaded = now.resumeLoaded,
                playEnabled = now.playEnabled,
            ) -> _uiState.update {
                it.copy(
                    playPending = false,
                    actionMessage = now.deadEndReason
                        ?: "This title isn't available right now. Try again later.",
                )
            }
        }
        // Queued instant-Download tap: layout landed is the whole gate
        // (the sheet/prepare truth owns the rest, exactly as a loaded
        // tap). Cleared BEFORE firing so re-entrant publish cannot
        // double-fire.
        val afterPlay = _uiState.value
        if (pendingDownloadShouldFire(
                downloadPending = afterPlay.downloadPending,
                hasLayout = afterPlay.layout != null,
            )
        ) {
            _uiState.update { it.copy(downloadPending = false) }
            onDownloadPrimary()
        }
    }

    /** True when one episode has a copy this viewer may keep. */
    private fun episodeHasKeepable(layout: ReleaseLayout, season: Int, episode: Int): Boolean =
        layout.seasons.firstOrNull { it.number == season }
            ?.episodes?.firstOrNull { it.numberWithinSeason == episode }
            ?.prints?.any { print -> print.links.any { it.keepable } } ?: false

    /**
     * The local file the Download button plays when it reads "✓
     * Downloaded": a copy of this title already on this device. For a
     * series it is the next episode's copy only — an earlier episode's
     * file must never answer a tap that means "the next one".
     */
    fun downloadedUriForTitle(): String? {
        val state = _uiState.value
        val layout = state.layout ?: return null
        val handles = if (layout.isSeriesLike) {
            val next = primaryScope(layout, state) ?: return null
            val episodePrints = layout.seasons.firstOrNull { it.number == next.first }
                ?.episodes?.firstOrNull { it.numberWithinSeason == next.second }
                ?.prints.orEmpty()
            episodePrints.flatMap { it.links }.map { it.streamId } +
                bannerHandles.toList() + sessionDownloadHandles.toList()
        } else {
            // Same handle set as progress: layout + prepare +
            // substituted/banner handles, so READY never hides.
            titleDownloadHandles().toList()
        }
        val next = if (layout.isSeriesLike) primaryScope(layout, state) else null
        return downloadedLocalForScope(next?.first, next?.second, handles)?.localUri
    }

    /**
     * Local file for one exact scope (movie, or season+episode), by
     * READY download row title/episode label. Handle identity alone
     * missed substituted/recipe download handles and sent a complete
     * download back online; scope identity is the same fallback
     * [downloadedUriForTitle] already trusts for the Download button.
     */
    private fun downloadedUriForScope(
        season: Int?,
        episode: Int?,
        handles: List<String> = emptyList(),
        band: String? = null,
    ): String? = downloadedLocalForScope(season, episode, handles, band)?.localUri

    /**
     * Exact-scope READY resolver: work/post identity + exact
     * season/episode + band/audio compat. Title-only answers only
     * when work identity is unknown and one candidate survives;
     * title-only ambiguity is a miss (online), never the wrong
     * file, while known-identity copies differing only in
     * band/audio (Auto) pick one deterministically, so two
     * downloaded copies still play offline.
     */
    private fun downloadedLocalForScope(
        season: Int?,
        episode: Int?,
        handles: List<String> = emptyList(),
        band: String? = null,
    ): DeviceDownload? {
        val scope = downloadScope(season, episode)
        val state = _uiState.value
        return DownloadedLocalResolver.resolveForDetail(
            latestDownloadRows,
            DownloadedLocalQuery(
                postId = scope.postId,
                workId = scope.workId,
                workRef = scope.workRef?.takeUnless { scope.localOnly },
                title = state.post?.let { it.cleanTitle ?: it.title },
                season = season,
                episode = episode,
                band = band ?: state.selectedBand?.takeIf { it != LadderForScope.AUTO },
                audio = requestedOpenAudio,
                handles = handles,
            ),
        )
    }

    /** Local tap owns the device: cancel background warm/mint. */
    private fun cancelWarmForLocalPlay() {
        preresolveJob?.cancel()
        warmHandleInFlight.values.forEach { it.cancel() }
        warmHandleInFlight.clear()
        cancelDetailBackgroundWork(exceptReleaseId = -1)
    }

    /**
     * The Play button's one entry point. The decision tree (§6.2):
     * resume first, then the next unwatched episode for a series, then
     * the ladder for a movie — HLS plays at once on Auto, and any direct
     * file plays at once now (APP-01, Phase 4): the picked rung when the
     * viewer chose one, else the ladder's first-tap rung. The pre-play
     * sheet is gone from this path. Nothing playable leaves the button
     * greyed; this function is only reached while it is enabled.
     */
    /**
     * Detail language dropdown: lock this audio track. The detail
     * reload scopes prints to copies carrying it, Play carries it
     * to the player (same-copy track switch), and the download
     * card starts on it — one pick, same track everywhere.
     */
    fun selectAudioLanguage(language: String) {
        DiagnosticsBus.recordScreenAction(
            "detail", "language-pick",
            "language=${language.ifBlank { "original" }}",
        )
        // The unknown-audio "Original" option carries blank audio:
        // tapping it clears the locked pick back to the copy's own
        // track. Returning here left the old language locked while
        // the dropdown painted Original selected.
        if (language.isBlank()) {
            if (requestedOpenAudio == null) return
            requestedOpenAudio = null
            _uiState.update { it.copy(openAudioLanguage = null, inlinePreview = null) }
            loadDetail()
            return
        }
        val normalized = com.raddstream.app.network.models.WireText.normalizeLanguage(language) ?: return
        if (normalized == requestedOpenAudio) return
        requestedOpenAudio = normalized
        // Old-audio inline must not keep playing under the new chip.
        _uiState.update { it.copy(openAudioLanguage = normalized, inlinePreview = null) }
        loadDetail()
    }

    /**
     * The audio the dropdown names right now: the explicit pick,
     * else the card's open audio, else the region warm word, else
     * the card language — but only a language the proven copies
     * actually carry; otherwise the first proven audio (dub
     * first). Play carries this to the player so the dropdown
     * word and the playing track can never disagree.
     */
    private fun effectiveDetailAudioPick(): String? {
        val state = _uiState.value
        val proven = com.raddstream.app.network.models.WireText.normalizedLanguages(
            state.qualityOptions.flatMap { option ->
                option.audioTracks.map { it.language } + option.audioLanguages
            },
        ).filter { it !in setOf("dual", "multi", "dual audio") }
        return effectiveAudioPick(
            candidates = listOf(
                requestedOpenAudio,
                state.post?.openAudio,
                detailWarmAudio(userRegion, requestedOpenAudio),
                state.post?.cardLanguage,
            ),
            provenLanguages = proven,
            originalLanguage = state.post?.originalLanguage,
            explicitPick = requestedOpenAudio,
        )
    }

    /**
     * Admin content door: whole title Premium-only and this viewer
     * is not entitled. Play answers with a clear lock message
     * (DetailScreen shows the upsell sheet on the same truth),
     * never an endless resolve spinner against a 403 gate.
     * A downloaded file bypasses only while it is still this
     * viewer's to play: a Premium/trial download is not permanent
     * free playback after entitlement ends (same truth Downloads
     * paints; the file itself is never deleted by this).
     */
    private fun premiumTitlePlayBlocked(): Boolean {
        val state = _uiState.value
        if (state.downloadedUri != null &&
            !deviceDownloads.localPlayLockedByUri(state.downloadedUri)) return false
        val access = (state.post ?: state.optimisticDetail)?.access
            ?.trim()?.lowercase()
        if (access != "premium" || serverVip || premiumForAll) return false
        _uiState.update {
            it.copy(
                playPending = false,
                playStarting = false,
                playProgress = null,
                playStage = null,
                qualitySheet = null,
                actionMessage = "This title is Premium only. Get Premium to watch it.",
            )
        }
        return true
    }

    /**
     * Future gate in ViewModel too: Coming soon never plays,
     * whichever door (Play, Next, fullscreen, episode, season)
     * is tapped. Loader/pending clear so no stuck spinner.
     */
    private fun futurePlayBlocked(): Boolean {
        val state = _uiState.value
        val future = (state.post ?: state.optimisticDetail)?.isFutureDated == true
        if (future) {
            _uiState.update {
                it.copy(
                    playPending = false,
                    playStarting = false,
                    playProgress = null,
                    playStage = null,
                    qualitySheet = null,
                    actionMessage = "Coming soon",
                )
            }
        }
        return future
    }

    /**
     * Fullscreen/rotate transfer: continue the EXACT inline copy
     * (same print, recipe, band, episode) at the live position —
     * never playPrimary's resume/picked/next-episode re-pick, which
     * could land on a different print. No inline copy = plain Play.
     */
    fun playPrimaryFromInline(positionMs: Long, durationMs: Long) {
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK,
            "action fullscreen-transfer",
            "positionMs=$positionMs durationMs=$durationMs valid=${inlineResumeProgressValid(positionMs, durationMs)}",
            title = _uiState.value.post?.title,
            host = _uiState.value.inlinePreview?.host ?: diagnosticsSelectedHost(),
        )
        if (_uiState.value.playStarting || futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val state = _uiState.value
        val preview = state.inlinePreview
        val post = state.post
        val ref = post?.workRef?.takeIf { it.isNotBlank() }
        if (post == null || ref == null || preview == null) { playPrimary(); return }
        val layout = state.layout
        val print = layout?.let { inlineTransferPrint(it, preview.releaseId) }
        pendingInlineTransfer = InlineTransferPin(
            releaseId = preview.releaseId,
            recipeId = preview.recipeId,
            band = preview.band,
        )
        val scope = print?.let {
            (it.season ?: 0) to (it.episodeFrom ?: 0)
        } ?: primaryScope(layout, state) ?: (0 to 0)
        val hasConfirmedProgress = inlineResumeProgressValid(positionMs, durationMs)
        // Explicit carry: fullscreen starts HERE, not at whatever a
        // resume re-read finds (scope/duration gates reset it to 0).
        pendingTransferStartMs = positionMs.coerceAtLeast(0L)
        // Invalid (end/shared) transfer position must not overwrite
        // this title's own resume in UI state either.
        if (hasConfirmedProgress) {
            _uiState.update {
                it.copy(
                    resume = ResumePoint(scope.first, scope.second, positionMs, durationMs),
                    resumePlayable = true,
                )
            }
        }
        viewModelScope.launch {
            // Continue Watching only for truly played titles: a few
            // seconds of inline preview (screenshot: 0:09) must not
            // bank a card before fullscreen even starts — the player
            // banks the real position once it plays. Real inline
            // progress still banks here, so a failed transfer never
            // loses a place the viewer actually watched to.
            if (hasConfirmedProgress &&
                !shouldRemoveContinueWatchingOnNothingPlayable(positionMs, durationMs)
            ) runCatching {
                watchHistoryDao.insertIfAbsent(
                    WatchHistoryEntity(
                        workRef = ref,
                        postId = post.id,
                        title = post.cleanTitle?.takeIf { it.isNotBlank() } ?: post.title,
                        posterUrl = post.posterUrl?.takeIf { it.isNotBlank() },
                        seasonNumber = scope.first,
                        episodeNumber = scope.second,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        updatedAt = System.currentTimeMillis(),
                        imdbRating = post.imdbRating,
                    ),
                )
                watchHistoryDao.recordPosition(
                    workRef = ref, season = scope.first, episode = scope.second,
                    positionMs = positionMs, durationMs = durationMs,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            // Exact print door; layout miss falls back to Play.
            if (print != null) {
                beginPlayResolve()
                playPrint(print)
            } else {
                pendingInlineTransfer = null
                playPrimary()
            }
        }
    }

    /**
     * Host of the copy this page would play/download now, for the
     * diagnostics stamp only (28 Dec 2026): inline winner first,
     * then the selected ladder rung. Null = not known yet; the
     * host-test report then honestly leaves the host untested
     * until a stamped mint/play/download row lands.
     */
    private fun diagnosticsSelectedHost(): String? {
        val state = _uiState.value
        state.inlinePreview?.host?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching {
            val ladder = selectorLadder()
            (selectedRungFor(ladder, state.selectedBand) ?: firstTapOption(ladder))?.hostName
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun playPrimary() {
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK, "action play-tap",
            "playStarting=${_uiState.value.playStarting} resumeMs=${_uiState.value.resume?.positionMs ?: 0L}",
            title = _uiState.value.post?.title,
            host = diagnosticsSelectedHost(),
        )
        if (_uiState.value.playStarting || futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val state = _uiState.value
        // Team A: instant-header Play while the detail fetch is still in
        // flight queues instead of dying on a null layout. The body
        // (cast/similar) is never waited on; layout+resume+playable is.
        when (detailPlayIntent(
            isLoading = state.isLoading,
            hasLayout = state.layout != null,
            playEnabled = state.playEnabled,
            kidsBlocked = state.kidsBlocked,
            hasError = state.error != null && state.post == null,
            resumeLoaded = state.resumeLoaded,
        )) {
            DetailPlayIntent.QUEUE_UNTIL_READY -> {
                _uiState.update { it.copy(playPending = true) }
                return
            }
            DetailPlayIntent.DEAD_END -> {
                if (state.layout == null) {
                    _uiState.update {
                        it.copy(
                            playPending = false,
                            actionMessage = state.deadEndReason
                                ?: "This title isn't available right now. Try again later.",
                        )
                    }
                    return
                }
            }
            DetailPlayIntent.FIRE_NOW -> Unit
        }
        // Downloaded means local, always: a complete download plays
        // its file offline before any resume/ladder/online resolve.
        // downloadedUri already scopes series to the next episode.
        // A provably deleted file is not downloaded any more: the
        // tap falls through to the online paths below.
        state.downloadedUri?.takeUnless {
            downloadedFileMissing(it) ||
                deviceDownloads.localPlayLockedByUri(it)
        }?.let { uri ->
            cancelWarmForLocalPlay()
            val next = state.layout?.takeIf { it.isSeriesLike }
                ?.let { primaryScope(it, state) }
            val startMs = localPlayStartMs(state.resume, next?.first, next?.second)
            stageLocalPlay(uri, next?.first, next?.second)
            viewModelScope.launch {
                _navEvents.emit(
                    DetailNavigationEvent.PlayLocal(
                        uri,
                        state.post?.let { it.cleanTitle ?: it.title } ?: "Stream",
                        startMs,
                    ),
                )
            }
            return
        }
        // Review RISK-g: resume outranks the band pick on purpose —
        // continue-watching resumes the copy in progress, it does not
        // start a fresh play. The pick steers fresh plays only. The
        // label names the requested band; Data Saver may still cap the
        // actual start rung player-side, where the quality pill shows
        // the real band (PlayerViewModel.armQualityChoices).
        val primaryResume = primaryResume(state.layout, state)
        if (primaryResume != null) {
            // Audit Detail #1: an explicit Video-row pick plays the
            // resume episode at that quality — the position belongs to
            // the episode, not the print, so resuming at a picked band
            // keeps the same place. No pick (or a pick this episode
            // cannot play) resumes the print as before.
            val resumeLadder = ladderForEpisode(primaryResume.season, primaryResume.episode)
            val wantedBand = state.selectedBand?.takeIf { it != LadderForScope.AUTO }
            // Category match (720p pick, "HD" rung): exact spelling
            // missed and silently resumed at another quality.
            val picked = wantedBand?.let { band ->
                exactBandOption(
                    resumeLadder.options.filter { it.hasPlayableCopy }, band,
                )
            }
            beginPlayResolve()
            if (picked != null) {
                playLadder(picked, ladder = resumeLadder, season = primaryResume.season, episode = primaryResume.episode, explicitPick = true)
            } else if (wantedBand != null) {
                // Pick cannot play on this episode (absent, dead or
                // premium-gated): nearest playable band, pinned,
                // with clear words — never a silent resume quality.
                val playable = resumeLadder.options.filter { it.hasPlayableCopy }
                val fallbackBand = lowestPlayableBandAtOrAbove(
                    wantedBand, playable.map { it.band },
                ) ?: playable.maxByOrNull { bandHeight(it.band) }?.band
                val fallback = fallbackBand?.let { exactBandOption(playable, it) }
                if (fallback != null) {
                    _uiState.update {
                        it.copy(actionMessage = qualityFallbackMessage(wantedBand, fallback.band))
                    }
                    playLadder(fallback, ladder = resumeLadder, season = primaryResume.season, episode = primaryResume.episode, explicitPick = true)
                } else {
                    _uiState.update {
                        it.copy(
                            actionMessage = "Selected ${bandDisplayName(wantedBand)} " +
                                "is not available for this episode.",
                        )
                    }
                    playResume()
                }
            } else {
                playResume()
            }
            return
        }
        val layout = state.layout ?: run {
            _uiState.update { it.copy(actionMessage = "This title isn't available right now. Try again later.") }
            return
        }
        if (layout.isSeriesLike) {
            val next = primaryNextEpisode(layout, state)
            if (next != null) {
                playEpisodeAtPreferredBand(next.first, next.second)
                return
            }
            // 3856: top Play must play — a pack-only season (the only
            // copy) plays through its pack print, never a dead tap
            // while "Play season" below works.
            val picked = pickedSeason(layout, state)
            val pack = layout.seasons
                .filter { picked == null || it.number == picked }
                .firstNotNullOfOrNull { it.packedPrints.firstOrNull() }
                ?: layout.workPrints.firstOrNull().takeIf { picked == null }
            if (pack != null) {
                beginPlayResolve()
                playPrint(pack)
                return
            }
            _uiState.update { it.copy(actionMessage = "This title isn't available right now. Try again later.") }
            return
        }
        val ladder = state.ladder
        val playable = ladder.options.filter { it.hasPlayableCopy }
        if (playable.isNotEmpty()) {
            // Audit Detail #1: an explicit Video-row pick plays at
            // once — the pick outranks Auto, the same precedence the
            // player gives an explicit tap. Without a pick, the HLS
            // branch below still starts Auto, and the sheet still asks
            // when two or more direct files compete.
            val picked = state.selectedBand?.takeIf { it != LadderForScope.AUTO }
                ?.let { band -> exactBandOption(playable, band) }
            if (picked != null) {
                beginPlayResolve()
                playLadder(picked, explicitPick = true)
                return
            }
            // Missing-quality fallback (30 Dec 2026, Ramayana-class
            // no-play): a remembered pick this title cannot play
            // steps to the LOWEST playable band at/above the pick
            // and PLAYS — dead-ending Play read as "title does not
            // play", and the old highest-lower-else-max shape jumped
            // a lowest-band pick straight to 1080p (P1-7).
            // ANY explicit pick that cannot play here — absent
            // from this title, dead, or premium-gated out of the
            // ladder (trial expired, remembered 1080p): nearest
            // playable band (lowest at/above, else highest below),
            // pinned as the explicit start so ABR cannot move it
            // again, and named in clear words. The old shape only
            // fell back when the dead band was still listed, and
            // did so silently as Auto.
            val unplayablePick = state.selectedBand?.takeIf { it != LadderForScope.AUTO }
            if (unplayablePick != null) {
                val fallbackBand = lowestPlayableBandAtOrAbove(
                    unplayablePick, playable.map { it.band },
                ) ?: playable.maxByOrNull { bandHeight(it.band) }?.band
                val fallback = fallbackBand?.let { exactBandOption(playable, it) }
                if (fallback != null) {
                    _uiState.update {
                        it.copy(actionMessage = qualityFallbackMessage(unplayablePick, fallback.band))
                    }
                    beginPlayResolve()
                    playLadder(fallback, explicitPick = true)
                    return
                }
            }
            if (playable.any { isManifestOption(it) }) {
                // Manifest (HLS or DASH) available: play directly
                // on Auto, 1 tap; quality switches in the player.
                beginPlayResolve()
                playBest()
                return
            }
            // APP-01: the first tap plays at once — the rung the viewer
            // picked, else the ladder's own first-tap rung. playLadder
            // steps a locked rung down and refuses a blank handle, so no
            // new gate logic is needed here.
            // Invariant (review RISK-c): firstTapOption uses the same
            // playsHere / non-provider / non-blank-handle predicate as
            // `playable` above, so when `playable` is non-empty `first`
            // is non-null. If the predicates ever diverge, the null
            // case falls through to the provider / playBest fallback
            // below instead of playing nothing.
            val first = selectedRungFor(ladder, state.selectedBand) ?: firstTapOption(ladder)
            if (first != null) {
                beginPlayResolve()
                playLadder(first)
                return
            }
        }
        // Nothing on the ladder plays here: a provider page still opens,
        // a ladder-less title falls back to its best print, and a title
        // with nothing at all says so.
        val provider = ladder.options.firstOrNull { it.isProviderPage }
        if (provider != null) {
            playLadder(provider)
            return
        }
        beginPlayResolve()
        playBest()
    }

    /**
     * Season quality switch (Dec 2026): play one episode at the band
     * it will play — its own pick, the whole-work pick, then Auto
     * (see [episodePlayBand]). One tap, instant, and the in-player
     * switch is armed with that episode's own rungs (the ladder
     * handed to [playLadder] is the episode's, not the work's).
     * When the episode has no ladder or an HLS stream, the print
     * path plays instead, exactly as before. A series episode with
     * no per-episode ladder at all still plays (the player picks the
     * picture); the in-player switch is armed from the episode ladder
     * inside [playV2Bundle] when one exists, and stays unarmed when
     * it does not — that gap is a known limitation, recorded in the
     * Phase 1 checkpoint.
     */
    fun playEpisodeAtPreferredBand(season: Int, episode: Int) {
        // 5059: latest episode tap only may crown — this tap
        // supersedes any resolve still minting/loading, queued or not.
        episodeResolveGate.tap(season, episode)
        // Double tap off + future no play, every episode door.
        // A different-episode tap during a resolve supersedes:
        // queue latest, re-fire when the guard clears — never
        // silently drop the tap (Sacred E3 sat loading).
        if (_uiState.value.playStarting) {
            pendingEpisodePlay = season to episode
            DiagnosticsBus.recordAction(
                DiagnosticsType.PLAYBACK,
                "action episode-switch-queued season=$season episode=$episode",
            )
            return
        }
        if (futurePlayBlocked() || premiumTitlePlayBlocked()) return
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK,
            "action episode-switch-applied season=$season episode=$episode",
        )
        val ladder = ladderForEpisode(season, episode)
        val playable = ladder.options.filter { it.hasPlayableCopy }
        // Stream exact: an explicit episode/work pick plays that
        // rung even when another rung is HLS — the HLS shortcut to
        // the print path (Auto) used to swallow the pick whole.
        val explicitBand = listOf(
            _uiState.value.episodeBandPrefs[season to episode],
            _uiState.value.selectedBand,
        ).firstOrNull { it != null && it != LadderForScope.AUTO }
        val picked = explicitBand?.let { exactBandOption(playable, it) }
        if (picked != null) {
            beginPlayResolve()
            playLadder(picked, ladder = ladder, season = season, episode = episode, explicitPick = true)
            return
        }
        // Explicit pick this episode cannot play, and no manifest
        // copy that could carry it as a variant: nearest playable
        // band, pinned, named — never silent Auto/print quality.
        // (Manifest scope keeps the print path: initialPlayBand
        // sends the pick and stageBundleLadder names any winner
        // that lands on a different band.)
        if (explicitBand != null && playable.isNotEmpty() &&
            playable.none { isManifestOption(it) }
        ) {
            val fallbackBand = lowestPlayableBandAtOrAbove(
                explicitBand, playable.map { it.band },
            ) ?: playable.maxByOrNull { bandHeight(it.band) }?.band
            val fallback = fallbackBand?.let { exactBandOption(playable, it) }
            if (fallback != null) {
                _uiState.update {
                    it.copy(actionMessage = qualityFallbackMessage(explicitBand, fallback.band))
                }
                beginPlayResolve()
                playLadder(fallback, ladder = ladder, season = season, episode = episode, explicitPick = true)
                return
            }
        }
        // Manifest bypass only when a print actually exists for
        // this episode/language; otherwise the ladder below is
        // the honest path (Cells E2 false "nothing playable").
        val manifestPrint = if (playable.any { isManifestOption(it) }) {
            episodePlayPrint(
                _uiState.value.layout, season, episode,
                effectiveDetailAudioPick(),
            )
        } else {
            null
        }
        if (playable.isEmpty() || manifestPrint != null) {
            beginPlayResolve()
            playEpisode(season, episode)
            return
        }
        // Same invariant as playPrimary (review RISK-c): `first` is
        // non-null whenever `playable` is non-empty; the null case falls
        // through to playEpisode below.
        val band = episodePlayBand(season, episode)
        val first = band?.let { selectedRungFor(ladder, it) } ?: firstTapOption(ladder)
        if (first != null) {
            beginPlayResolve()
            playLadder(first, ladder = ladder, season = season, episode = episode)
            return
        }
        beginPlayResolve()
        playEpisode(season, episode)
    }

    /**
     * Season quality switch (Dec 2026): the band one episode row
     * will play — its own pick, the whole-work pick, then Auto.
     * Null when the episode has no playable rung at all.
     */
    fun episodePlayBand(season: Int, episode: Int): String? {
        val ladder = ladderForEpisode(season, episode)
        return resolveEpisodePlayBand(
            ladder,
            _uiState.value.episodeBandPrefs[season to episode],
            _uiState.value.selectedBand,
            dataSaver,
            onWifi,
        )
    }

    /**
     * Season quality switch (Dec 2026): the short label the episode
     * row's quality chip shows — "720p", or "Auto · 720p" when Auto
     * chose it. Null when the episode has no playable rung: the row
     * shows "No copy" instead.
     */
    fun episodePlayBandLabel(season: Int, episode: Int): String? {
        val ladder = ladderForEpisode(season, episode)
        return episodePlayBandChipLabel(
            ladder,
            _uiState.value.episodeBandPrefs[season to episode],
            _uiState.value.selectedBand,
            dataSaver,
            onWifi,
        )
    }

    /**
     * Season quality switch (Dec 2026): whether the episode has a
     * copy that can be saved — the download icon is veiled when it
     * has none, instead of opening a sheet with nothing in it.
     */
    fun episodeHasDownloadCopy(season: Int, episode: Int): Boolean {
        if (guideEpisode(season, episode)?.guideUnitId != null) return true
        val ladder = ladderForEpisode(season, episode)
        return ladder.options.any { it.hasDownloadCopy }
    }

    /**
     * Season quality switch (Dec 2026): open the quality sheet for
     * ONE episode — every band that episode has a working link in.
     * A tap on a band plays it and remembers it for that episode
     * (see [playSheetOption]); the row chip then shows the pick.
     * An episode with no playable copy says so and names the next
     * episode that does have one, instead of opening an empty sheet.
     */
    /**
     * 3872: the ladder an episode sheet paints — the SAME proven ladder
     * browse/download read. The old path used the gated play ladder:
     * premium bands vanished instead of showing locked, and verified
     * host/size proof never merged, so rows read Auto/720p with
     * Host/Size unknown while Download named 1080/720/480 + host.
     * Ungated base (locked rows are sheetRowsFor's job) + player-proven
     * in-manifest bands + prepare-verified bands when the verdict is
     * for THIS episode. Nothing invented: proof only.
     */
    private fun episodeSheetLadder(season: Int, episode: Int): LadderForScope {
        val groups = rawDetail?.optionGroups.orEmpty()
        val guide = guideEpisode(season, episode)
        val base = mergeGuideBands(
            withExpandedBands(
                QualityLadder.forNumberedScope(groups, season, episode), season, episode,
            ),
            guide?.guideUnitId, guide?.guideBands.orEmpty(),
            guide?.guideAudioLanguages.orEmpty(), guide?.guideSubtitleLanguages.orEmpty(),
            guide?.guideAudioTruth, guide?.guideSubtitleTruth,
        )
        val ready = _uiState.value.downloadPrepare as? DownloadPrepareState.Ready
            ?: return base
        if (ready.verifiedEpisode != (season to episode)) return base
        return expandProvenTierBands(
            unifyProvenLadder(base, verifiedDownloadLadder(ready.qualities)),
        )
    }

    fun openEpisodePlaySheet(season: Int, episode: Int) {
        if (futurePlayBlocked()) return
        val ladder = episodeSheetLadder(season, episode)
        if (ladder.options.none { it.hasPlayableCopy }) {
            _uiState.update { it.copy(actionMessage = noCopyMessage(season, episode, forDownload = false)) }
            return
        }
        openSheet(QualitySheetMode.PLAY, ladder, season, episode)
    }

    /**
     * Season quality switch (Dec 2026): the same sheet, for saving
     * instead of playing — every band that episode has a file in.
     * A tap on a band saves it at that band.
     */
    /**
     * 3956: episode download icon offers the quality CHOICE (its name
     * always promised a sheet; the direct-download change silently
     * saved the remembered/Auto band instead). 31 Dec 2026: even one
     * keepable band opens the sheet — it is the size/quality
     * confirmation before anything starts.
     */
    fun openEpisodeDownloadSheet(season: Int, episode: Int) {
        if (futurePlayBlocked()) return
        downloadAd { onDownloadClick() }
        val ladder = episodeSheetLadder(season, episode)
        if (downloadSheetShouldOpen(ladder)) {
            openSheet(QualitySheetMode.DOWNLOAD, ladder, season, episode,
                selectedBand = _uiState.value.episodeBandPrefs[season to episode]
                    ?: _uiState.value.selectedBand)
            return
        }
        val option = directDownloadOption(
            ladder,
            _uiState.value.episodeBandPrefs[season to episode]
                ?: _uiState.value.selectedBand,
            premiumAccess, freeQualityCap, dataSaver, onWifi,
        )
        if (option == null) {
            _uiState.update { it.copy(actionMessage = noCopyMessage(season, episode, forDownload = true)) }
            return
        }
        keepRung(option, season, episode)
    }

    /**
     * Season quality switch (Dec 2026): the message when an episode
     * has no copy — it names the next episode that does, so the
     * viewer is never left at a dead end.
     */
    private fun noCopyMessage(season: Int, episode: Int, forDownload: Boolean): String {
        val next = nextEpisodeWithCopy(_uiState.value.layout, season, episode) { s, e ->
            ladderForEpisode(s, e).options.any {
                if (forDownload) it.hasDownloadCopy
                else it.hasPlayableCopy
            }
        }
        val verb = if (forDownload) "Nothing to save for" else "Nothing playable on"
        return if (next != null) {
            "$verb S${season} E$episode yet — S${next.first} E${next.second} has a copy."
        } else {
            "$verb S${season} E$episode yet."
        }
    }

    /** Open the quality sheet in one mode, for one ladder and scope. */
    private fun openSheet(
        mode: QualitySheetMode,
        ladder: LadderForScope,
        season: Int?,
        episode: Int?,
        selectedBand: String? = null,
    ) {
        _uiState.update {
            it.copy(
                qualitySheet = QualitySheetState(
                    mode = mode,
                    ladder = ladder,
                    // Review RISK-a: a DOWNLOAD sheet recommends the
                    // viewer's own pick when it is a playable, unlocked
                    // rung on this ladder — the download label already
                    // names the pick, so the sheet must agree with it.
                    // BROWSE keeps the ladder's own recommendation.
                    recommendedBand = if (mode == QualitySheetMode.DOWNLOAD) {
                        downloadRecommendedBand(
                            ladder,
                            selectedBand ?: _uiState.value.selectedBand,
                            premiumAccess,
                            freeQualityCap,
                        )
                    } else {
                        recommendedBandFor(ladder, mode, premiumAccess, freeQualityCap, selectedBand ?: _uiState.value.selectedBand)
                    },
                    selectedBand = selectedBand ?: _uiState.value.selectedBand,
                    season = season,
                    episode = episode,
                    rows = sheetRowsFor(
                        ladder, mode, premiumAccess, freeQualityCap,
                        selectedBand ?: _uiState.value.selectedBand,
                        selectedAudio = effectiveDetailAudioPick(),
                        autoStartBand = if (mode == QualitySheetMode.DOWNLOAD) {
                            null
                        } else {
                            autoStartBandForLadder(ladder)
                        },
                    ),
                    title = _uiState.value.post?.let { post -> post.cleanTitle ?: post.title },
                ),
            )
        }
    }

    /**
     * Audit Detail #1 (Nov 2026) + APP-02 (Phase 4): the browse sheet's
     * pick, and a selector chip tapped. AUTO (or a band this scope no
     * longer offers) clears the pick; a locked band answers with the
     * upsell instead of changing the selection — the sheet's own rows
     * already intercept locked taps, so this is the safety net, not the
     * path. The pick is validated against the selector's chips, never
     * trusted blind: a locked or stale band never becomes the selection.
     * The labels republish, so the Video row, the Download button and
     * the next Play tap all read the new pick.
     */
    fun selectQualityBand(band: String) {
        DiagnosticsBus.recordScreenAction("detail", "quality-pick", "band=$band")
        if (futurePlayBlocked()) return
        val chips = qualityChipsFor(selectorLadder(), premiumAccess, freeQualityCap)
        _uiState.update { it.copy(qualitySheet = null) }
        if (band == LadderForScope.AUTO) {
            if (_uiState.value.selectedBand == LadderForScope.AUTO) return // no-op, warm stays
            _uiState.update {
                it.copy(selectedBand = LadderForScope.AUTO, inlinePreview = null)
            }
            DetailManualBandMemory.remember(
                DetailManualBandMemory.key(postId, workId), LadderForScope.AUTO,
            )
            viewModelScope.launch {
                runCatching { settingsRepository.saveDefaultQuality("auto") }
            }
            publishPrimaryActions()
            // Owner 22:35: selection change races/warms the new
            // choice at once behind the poster, no speed loss.
            preresolveTopLink()
            prepareDownloadForDetail()
            return
        }
        // 3906: sheet row band may be exact height (540p) while chip
        // is category twin — match by category, persist category.
        val chip = chips.firstOrNull { sameBand(it.band, band) }
        if (chip == null) {
            // 27 Dec: a sheet row the selector cannot honour must
            // say so and keep the current pick, never silently
            // reset the selector to Auto.
            _uiState.update {
                it.copy(actionMessage = "That quality isn't available right now.")
            }
            return
        }
        if (chip.isLocked) {
            _uiState.update { it.copy(actionMessage = VipQualityGate.lockedMessage(freeQualityCap)) }
            return
        }
        val category = com.raddstream.app.data.QualityCategory.labelOf(band) ?: band
        if (sameBand(_uiState.value.selectedBand, category)) return // no-op, warm stays
        // The inline mint was raced for the old pick: clear it so
        // its band/audio never paints over the new selection while
        // the re-resolve for this band is in flight.
        _uiState.update { it.copy(selectedBand = category, inlinePreview = null) }
        DetailManualBandMemory.remember(
            DetailManualBandMemory.key(postId, workId), category,
        )
        // 3892 remembered choice default next title/episode.
        viewModelScope.launch {
            runCatching { settingsRepository.saveDefaultQuality(category) }
        }
        publishPrimaryActions()
        // The band moved, so the download target moved: re-verify for the
        // picked band's print. The in-flight prepare (if any) is
        // cancelled by prepareDownloadForDetail; the button shows
        // "Preparing..." until the new verdict lands.
        preresolveTopLink()
        prepareDownloadForDetail()
    }

    /** A sheet row tapped in PLAY mode: close the sheet, start the copy. */
    fun playSheetOption(option: QualityOption) {
        if (futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val sheet = _uiState.value.qualitySheet ?: return
        _uiState.update { it.copy(qualitySheet = null) }
        // Season quality switch (Dec 2026): a band picked from an
        // episode's own sheet is that episode's pick from now on —
        // the row chip shows it, and the next row tap plays it. The
        // PLAY sheet is only ever opened for one episode (see
        // [openEpisodePlaySheet]), so the sheet always carries that
        // episode's scope; a movie never opens a PLAY sheet.
        val season = sheet.season
        val episode = sheet.episode
        if (season != null && episode != null) {
            episodeResolveGate.tap(season, episode)
            _uiState.update { state ->
                state.copy(episodeBandPrefs = state.episodeBandPrefs + ((season to episode) to option.band))
            }
        }
        if (option.isProviderPage) {
            playLadder(option, ladder = sheet.ladder, season = sheet.season, episode = sheet.episode, explicitPick = true)
            return
        }
        beginPlayResolve()
        playLadder(option, ladder = sheet.ladder, season = sheet.season, episode = sheet.episode, explicitPick = true)
    }

    /** A sheet row tapped in DOWNLOAD mode: close the sheet, start the keep. */
    fun downloadSheetOption(option: QualityOption) {
        if (futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val sheet = _uiState.value.qualitySheet
        // Preflight before Start (28 Dec): unsaveable copy answers
        // on the sheet, sheet stays open for another quality —
        // never close + "started" + stopped card.
        if (sheet?.batchEpisodes == null) {
            downloadPreflight(option).reason?.let { reason ->
                _uiState.update { it.copy(actionMessage = reason) }
                return
            }
        }
        _uiState.update { it.copy(qualitySheet = null) }
        // Team B: a batch sheet row is a band choice for every
        // ticked episode, never a single-episode keep.
        val batch = sheet?.batchEpisodes
        if (batch != null) {
            startBatchDownload(option.band, batch, sheet.batchSeasonTotal)
            return
        }
        keepRung(option, season = sheet?.season, episode = sheet?.episode)
    }

    /** The sheet dismissed without choosing: nothing started. */
    fun dismissQualitySheet() {
        _uiState.update { it.copy(qualitySheet = null) }
    }

    /**
     * APP-02 (Phase 4): the scope the quality selector (and its browse
     * sheet) describe — the next unwatched episode's ladder for a series,
     * the whole work's for a movie. UNGATED on purpose: [VipQualityGate.gate]
     * removes premium bands, and a locked band must stay visible (greyed,
     * never hidden) in the selector, so the chips are built from the ladder
     * before the gate. When the episode ladder is empty, the whole-work
     * ladder — empty for a multi-episode series by design, never another
     * episode's links.
     */
    private fun selectorLadder(): LadderForScope {
        val groups = rawDetail?.optionGroups ?: return LadderForScope.EMPTY
        val layout = _uiState.value.layout
        var scope: Pair<Int, Int>? = null
        val base = if (layout?.isSeriesLike == true) {
            val next = _uiState.value.inlinePreview?.let { preview ->
                val s = preview.season; val e = preview.episode
                if (s != null && e != null) s to e else null
            } ?: primaryScope(layout, _uiState.value)
            val episode = next?.let { ladderForEpisode(it.first, it.second) }
            if (next != null && episode != null && !episode.isEmpty) {
                scope = next
                episode
            } else {
                withExpandedBands(QualityLadder.forNumberedScope(groups, null, null), null, null)
            }
        } else {
            withExpandedBands(QualityLadder.forNumberedScope(groups, null, null), null, null)
        }
        // 3864: browse/Video-row read the SAME proven ladder Download
        // reads. Once prepare verifies bands/host/size for this scope,
        // merge them in — before that the raw ladder stands (nothing
        // faked while proof is still loading).
        val ready = _uiState.value.downloadPrepare as? DownloadPrepareState.Ready
            ?: return base
        val scopeMatches = layout?.isSeriesLike != true ||
            (scope != null && !prepareVerdictStaleForScope(ready, scope) &&
                (ready.verifiedEpisode == scope || ready.targetEpisode == scope ||
                    ready.verifiedEpisode?.first == scope.first))
        if (!scopeMatches) return base
        return expandProvenTierBands(
            unifyProvenLadder(base, verifiedDownloadLadder(ready.qualities)),
        )
    }

    /**
     * APP-02: a selector chip (or browse-sheet row) tapped. A locked band
     * answers with the upsell line and changes nothing — the tap never
     * silently steps down to a free copy the viewer did not choose. Any
     * other band becomes the selection: Play and Download act on it from
     * now on. Nothing starts here.
     */

    /** APP-02: a browse-sheet row tapped — pick the band, close the sheet, start nothing. */
    fun selectSheetQuality(option: QualityOption) {
        if (futurePlayBlocked()) return
        _uiState.update { it.copy(qualitySheet = null) }
        selectQualityBand(option.band)
    }

    /** APP-02: open the browse sheet — the same scope as the chips, for picking only. */
    fun openQualityBrowseSheet() {
        if (futurePlayBlocked()) return
        val state = _uiState.value
        val layout = state.layout
        var season: Int? = null
        var episode: Int? = null
        if (layout?.isSeriesLike == true) {
            (state.inlinePreview?.let { preview ->
                val s = preview.season; val e = preview.episode
                if (s != null && e != null) s to e else null
            } ?: primaryScope(layout, state))?.let { (s, e) ->
                season = s
                episode = e
            }
        }
        openSheet(QualitySheetMode.BROWSE, selectorLadder(), season, episode)
    }

    /**
     * A locked (VIP) row tapped in the quality sheet. There is no
     * dedicated VIP upgrade sheet in the app yet, so the tap closes
     * the sheet and the existing upsell line answers instead — the
     * locked row is never hidden, and the tap never silently steps
     * down to a free copy the viewer did not choose.
     */
    fun onLockedQualityRow() {
        _uiState.update {
            it.copy(
                qualitySheet = null,
                actionMessage = VipQualityGate.lockedMessage(freeQualityCap),
            )
        }
    }

    /**
     * The Download button's one entry point. A title already on this
     * device plays its saved file, never a new download. An active
     * download for this title owns the tap instead — pause a moving
     * one, resume or retry a stopped one — so the morphing button is
     * the control, not a second sheet. Otherwise the Download sheet
     * decides (§6.3), with the 2829 guard intact: a failed load
     * retries, a missing verdict re-fires the prepare, a no-copy
     * verdict says so — none of those paths ever shows a progress
     * state, because there is no download to show.
     */
    fun onDownloadPrimary() {
        DiagnosticsBus.recordAction(
            DiagnosticsType.DOWNLOAD, "action download-tap",
            "prepare=${_uiState.value.downloadPrepare::class.simpleName} enabled=${_uiState.value.downloadEnabled} hint=${_uiState.value.downloadHint}",
            title = _uiState.value.post?.title,
            host = diagnosticsSelectedHost(),
        )
        if (futurePlayBlocked()) return
        val state = _uiState.value
        if (state.kidsMode) {
            _uiState.update { it.copy(actionMessage = "Downloads are locked in Kids Mode.") }
            return
        }
        // Instant header: no layout yet — queue like Play instead of
        // opening a sheet over nothing. Same-frame Preparing paint via
        // downloadPending; publishPrimaryActions fires it on landing.
        if (state.isLoading && state.layout == null) {
            _uiState.update { it.copy(downloadPending = true) }
            return
        }
        // A provably deleted file falls through to the download
        // sheet below — re-download, never a dead local tap.
        // 31 Dec 2026: the pill can paint Downloaded from the
        // READY progress row even when the label resolver missed
        // (substituted handle/band) — its tap must play that same
        // local file, never reopen the sheet for a re-download.
        val uri = (state.downloadedUri ?: _downloadProgressState.value.progress
            ?.takeIf { it.state == DeviceDownloadState.READY }
            ?.localUri)
            ?.takeUnless { downloadedFileMissing(it) }
        if (uri != null && deviceDownloads.localPlayLockedByUri(uri)) {
            _uiState.update { it.copy(actionMessage =
                "This download is part of Premium now. " +
                "It stays saved on this phone.") }
            return
        }
        if (uri != null) {
            cancelWarmForLocalPlay()
            // Reverse reuse (8 Dec 2026): the Download button's local play carries
            // the resume too — the file is the next episode's (series) or the
            // whole work's (movie), and the resume names that same episode, so
            // the position applies. Before this the tap always started at 0:00
            // even while a stream resume existed.
            val layout = state.layout
            val next = layout?.takeIf { it.isSeriesLike }
                ?.let { primaryScope(it, state) }
            val startMs = localPlayStartMs(state.resume, next?.first, next?.second)
            stageLocalPlay(uri, next?.first, next?.second)
            viewModelScope.launch {
                _navEvents.emit(
                    DetailNavigationEvent.PlayLocal(
                        uri,
                        state.post?.let { it.cleanTitle ?: it.title } ?: "Stream",
                        startMs,
                    ),
                )
            }
            return
        }
        // 31 Dec 2026: a Downloaded keep has no device file for
        // Detail to play — say where it lives instead of reopening
        // the sheet for a second download of the same title.
        val progressNow = _downloadProgressState.value.progress
        if (progressNow?.isKeep == true &&
            progressNow.state == DeviceDownloadState.READY
        ) {
            _uiState.update {
                it.copy(
                    actionMessage = "Downloaded — open it from Downloads.",
                    snackbarMessage = "Downloaded — open it from Downloads.",
                    snackbarActionLabel = "See downloads",
                    snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                )
            }
            return
        }
        // Spacious progress lane: the active download owns the tap.
        // PLAY_LOCAL cannot happen here (a landed file with a URI
        // returned above); NONE falls through to the sheet.
        when (detailDownloadActionFor(_downloadProgressState.value.progress, hasLocalUri = false)) {
            DetailDownloadAction.PAUSE -> {
                pauseActiveDownload()
                return
            }
            DetailDownloadAction.RESUME, DetailDownloadAction.RETRY -> {
                resumeActiveDownload()
                return
            }
            DetailDownloadAction.PLAY_LOCAL, DetailDownloadAction.NONE -> Unit
        }
        downloadAd { onDownloadClick() }
        openDownloadSheet()
    }

    /**
     * Spacious progress lane: pause the active download for this
     * title, in place. Observe-only: the repository and the service
     * own the pause, this only asks for it — the ledger's next emit
     * paints the paused state.
     */
    fun pauseActiveDownload() {
        val progress = _downloadProgressState.value.progress ?: return
        if (progress.isKeep) {
            val taskId = progress.id.removePrefix("keep:").toLongOrNull() ?: return
            viewModelScope.launch {
                runCatching { cacheRepository?.pause(taskId) }
            }
            return
        }
        deviceDownloads.requestPause(progress.id)
    }

    /**
     * Spacious progress lane: resume (or retry) the stopped download
     * for this title. The outcome answers mirror the Downloads
     * screen's (DL-7): a tap that starts nothing must say why — an
     * exhausted row and a failed re-resolve both get a plain-words
     * message instead of a row sitting unchanged. Offline is answered
     * before the call, by the probe.
     */
    fun resumeActiveDownload() {
        val progress = _downloadProgressState.value.progress ?: return
        if (progress.isKeep) {
            val taskId = progress.id.removePrefix("keep:").toLongOrNull() ?: return
            viewModelScope.launch {
                if (connectivityProbe.current() == NetworkClass.NONE) {
                    _uiState.update {
                        it.copy(actionMessage = "No connection — check Wi-Fi/mobile data and retry.")
                    }
                    return@launch
                }
                runCatching { cacheRepository?.resume(taskId) }
                    .onSuccess { started ->
                        if (started == false) {
                            _uiState.update {
                                it.copy(actionMessage =
                                    com.raddstream.app.data.downloads
                                        .PremiumDownloadGate.LIMIT_MESSAGE)
                            }
                        }
                    }
                    .onFailure {
                        _uiState.update {
                            it.copy(actionMessage = "Couldn't connect just now — try again.")
                        }
                    }
            }
            return
        }
        viewModelScope.launch {
            if (connectivityProbe.current() == NetworkClass.NONE) {
                _uiState.update {
                    it.copy(actionMessage = "No connection — check Wi-Fi/mobile data and retry.")
                }
                return@launch
            }
            when (deviceDownloads.requestResume(progress.id, manualRetry = true)) {
                DeviceResumeOutcome.Exhausted ->
                    _uiState.update {
                        it.copy(actionMessage = "No tries left — remove this download and try again.")
                    }
                DeviceResumeOutcome.ResolveFailed ->
                    _uiState.update {
                        it.copy(actionMessage = "Couldn't connect just now — try again.")
                    }
                DeviceResumeOutcome.PremiumLimit ->
                    _uiState.update {
                        it.copy(actionMessage =
                            com.raddstream.app.data.downloads
                                .PremiumDownloadGate.LIMIT_MESSAGE)
                    }
                DeviceResumeOutcome.Offline ->
                    _uiState.update {
                        it.copy(actionMessage =
                            com.raddstream.app.data.downloads
                                .PremiumDownloadGate.OFFLINE_MESSAGE)
                    }
                DeviceResumeOutcome.Started, DeviceResumeOutcome.NotResumable -> Unit
            }
        }
    }

    /**
     * The Download sheet. A movie: the quality sheet always opens
     * first (31 Dec 2026 — one keepable band used to start at once,
     * a 720p / 2.0 GB file with no choice asked). A series:
     * the next episode and the whole season instead of quality rows —
     * the rows name their own quality, so no second choice is needed.
     *
     * Verified-only downloads (Dec 2026): the sheet only ever opens
     * from a prepare verdict, and its quality rows are the prepare's
     * own qualities — never the ladder's unverified options. The button
     * is disabled in every other state, except one: a failed reload
     * keeps the last good layout, so the legacy rules still enable the
     * button while the verdict is NotStarted — the guard below is the
     * recovery for that state (retry the load, re-fire the prepare, or
     * say there is no copy), never a silent return. The sheet must
     * never fall back to the old unverified path, not even when the
     * verified list is somehow empty. The whole-season row is the one deliberate
     * exception: a season spans many releases, and a single-release
     * prepare cannot verify it, so it still downloads episode by
     * episode through the existing keep routing. Season-scope prepare
     * (Dec 2026) now verifies the season: when the next episode has no
     * verified copy but a later episode does, the verdict is Ready for
     * the season, the sheet offers the whole season, and the
     * next-episode row is withheld — a fallback episode's qualities
     * must never be offered as the next episode's.
     */
    fun openDownloadSheet() {
        if (futurePlayBlocked()) return
        val state = _uiState.value
        val layout = state.layout ?: run {
            _uiState.update { it.copy(actionMessage = "Nothing to save for this title.") }
            return
        }
        // Detail-load follow-up (7 Dec 2026): the guard here used to be
        // a bare `as? Ready ?: return` — a Download tap on a page whose
        // reload had failed died there with no feedback at all, because
        // the reload reset the verdict to NotStarted while the kept
        // layout left the button enabled (three dead taps on the
        // build-2826 device proof, on a page showing "Showing saved
        // details"). A tap never silently dies now: it retries the
        // failed load, re-fires a missing prepare, or says there is no
        // verified copy. The comment above the old guard claimed the
        // button is disabled in every other state — that is false for a
        // failed reload, which is exactly the state this fixes.
        when (downloadTapAction(state.downloadPrepare, state.error != null)) {
            DownloadTapAction.OPEN_SHEET -> Unit
            DownloadTapAction.RETRY_LOAD -> {
                _uiState.update { it.copy(actionMessage = DOWNLOAD_TAP_RETRY_LOAD_MESSAGE) }
                loadDetail()
                return
            }
            DownloadTapAction.SHOW_NO_COPY -> {
                _uiState.update { it.copy(actionMessage = DOWNLOAD_TAP_NO_COPY_MESSAGE) }
                prepareDownloadForDetail()
                return
            }
            DownloadTapAction.REPREPARE -> {
                _uiState.update { it.copy(actionMessage = DOWNLOAD_TAP_REPREPARE_MESSAGE) }
                // Loading tap must not cancel/restart in-flight prepare
                // (repeated taps starved it forever); NotStarted fires it.
                if (state.downloadPrepare !is DownloadPrepareState.Loading) {
                    prepareDownloadForDetail()
                }
                return
            }
        }
        // The when above returned for every non-Ready verdict, so the
        // verdict here is Ready.
        val ready = state.downloadPrepare as DownloadPrepareState.Ready
        // Picked-season scope: a verdict verified for another season
        // must never open this season's sheet. Re-prepare instead.
        if (layout.isSeriesLike &&
            prepareVerdictStaleForScope(ready, primaryScope(layout, state))
        ) {
            _uiState.update { it.copy(actionMessage = DOWNLOAD_PREPARING_LABEL) }
            prepareDownloadForDetail()
            return
        }
        // Lane 3 (7 Dec 2026): the verified ladder also carries the v2
        // ladder rung's runner-ups per band (same scope the Video row
        // uses — the next episode for a series, the whole work otherwise),
        // so the tap-time keep can prefer a resumable copy. Without them
        // the choice had no candidate and every resume restarted.
        val selectorScopeMatches = !layout.isSeriesLike ||
            (primaryScope(layout, state)?.let { scope ->
                ready.verifiedEpisode == scope || ready.targetEpisode == scope ||
                    ready.verifiedEpisode?.first == scope.first
            } == true)
        val verifiedLadder = verifiedDownloadLadder(
            ready.qualities,
            backupsByBand = if (selectorScopeMatches) {
                selectorLadder().options.associate { it.band to it.backupHandles }
            } else emptyMap(),
            // HLS honesty: the ladder rung of the same band knows
            // whether this verified copy is a playlist or a file.
            categoryByBand = if (selectorScopeMatches) {
                selectorLadder().options.associate { it.band to it.streamCategory }
            } else emptyMap(),
            // Same copy, same size: selector band size fills a
            // prepare answer that named none (title 1 live), so the
            // one-tap enqueue carries Detail/Play size into ETA.
            sizeByBand = if (selectorScopeMatches) {
                selectorLadder().options.associate { it.band to it.sizeBytes }
            } else emptyMap(),
        )
        if (layout.isSeriesLike) {
            val next = primaryScope(layout, state) ?: run {
                _uiState.update { it.copy(actionMessage = "Nothing to save for this title.") }
                return
            }
            val season = layout.seasons.firstOrNull { it.number == next.first } ?: run {
                _uiState.update { it.copy(actionMessage = "Nothing to save for this title.") }
                return
            }
            // The next-episode row saves a VERIFIED quality: the ladder
            // it reads from is the prepare answer, not the episode's
            // unverified ladder. Season-scope prepare: the row is only
            // offered when the next episode itself verified — a
            // fallback episode's qualities must never be offered as
            // the next episode's. (A verdict with no episode predates
            // the season scope and keeps the old behaviour.)
            // Team B (APK4480): the sheet ladder is the SAME
            // proven ladder Detail/Play read (selector bands +
            // prepare-verified bands + proven in-copy tiers),
            // never the prepare answer alone — a remembered
            // 1080p pick used to narrow it to a lone 1080p row
            // and "This episode" started it with no 480 choice.
            val ladder = expandProvenTierBands(
                if (selectorScopeMatches) {
                    unifyProvenLadder(selectorLadder(), verifiedLadder)
                } else {
                    verifiedLadder
                },
            )
            val plan = seasonKeepPlan(season, premiumAccess, freeQualityCap)
            // Team D3: the row detail names the exact option the
            // next-episode tap saves (downloadSeriesRow's direct
            // option: episode band pref, panel default, Data-Saver
            // cap) — downloadRecommendedBand had no panel band, so
            // the row could say 480p while the tap saved 720p.
            val option = directDownloadOption(
                ladder,
                _uiState.value.episodeBandPrefs[next.first to next.second]
                    ?: _uiState.value.selectedBand,
                premiumAccess, freeQualityCap, dataSaver, onWifi,
                panelDownloadDefaultQuality,
            )
            val band = option?.band
            // 3710: always offer single episode; fallback-verified
            // case routes to its own check, never fallback qualities.
            val nextVerified = ready.verifiedEpisode == null || ready.verifiedEpisode == next
            val nextRow = if (!nextVerified) {
                SeriesDownloadRow(
                    kind = SeriesDownloadKind.NEXT_EPISODE,
                    label = "Next episode",
                    detail = "S${next.first} E${next.second} · tap to check quality",
                )
            } else {
                option?.let {
                    SeriesDownloadRow(
                        kind = SeriesDownloadKind.NEXT_EPISODE,
                        label = "Next episode",
                        // 3892: size falls back to selector ladder same
                        // band (proven there); still unknown = say what
                        // tap does, never bare "Size unknown".
                        // Team B: with a real choice the row says
                        // so and names the bands on offer; the
                        // tap opens the quality sheet, it does
                        // not start the named band at once.
                        detail = if (downloadNeedsQualityChoice(ladder)) {
                            "S${next.first} E${next.second} · tap to choose quality · " +
                                keepableDownloadCategories(ladder)
                                    .sortedBy { band -> bandHeight(band) }
                                    .joinToString("/") { band -> shortBandLabel(band) }
                        } else {
                            "S${next.first} E${next.second} · ${bandDisplayName(it.band)}" +
                                " · ${QualityOption.plausibleSizeLine(it.sizeBytes ?: selectorLadder().options.firstOrNull { o -> sameBand(o.band, it.band) }?.sizeBytes)?.let { line -> "≈ $line" } ?: "tap to choose quality"}"
                        },
                        totalSizeBytes = it.sizeBytes
                            ?: selectorLadder().options.firstOrNull { o -> sameBand(o.band, it.band) }?.sizeBytes,
                        sizeNamedInDetail = true,
                    )
                }
            }
            val wholeRow = if (plan.items.isEmpty()) {
                null
            } else {
                SeriesDownloadRow(
                    kind = SeriesDownloadKind.WHOLE_SEASON,
                    label = "Whole season",
                    detail = seasonKeepConfirmLine(
                        PendingSeasonKeep(season.number, plan.items, plan.lockedCount, plan.totalSizeBytes, plan.totalEpisodes, plan.packFallback),
                        wifiOnlyDownloads,
                    ),
                    totalSizeBytes = plan.totalSizeBytes,
                    sizeNamedInDetail = plan.totalSizeBytes != null,
                )
            }
            if (nextRow == null && wholeRow == null) {
                _uiState.update { it.copy(actionMessage = "Nothing to save for this title.") }
                return
            }
            // MovieBox chips (24 Dec): quality chips live INSIDE the
            // choose-episodes sheet, so the VM hands the sheet the
            // same proven per-episode band sizes the batch sheet
            // priced from — chip tap reprices rows + footer from
            // these, and the CTA starts the batch at the chip band
            // directly (no second sheet). Same filter as
            // openBatchDownloadSheet: keepable copies only.
            val seasonEpisodeBandSizes = season.episodes.associate { episode ->
                // Lane B: unified Detail/Play ladder, not episode-only.
                val options = downloadLadderForEpisode(season.number, episode.numberWithinSeason)
                    .options.filter { it.hasDownloadCopy }
                episode.numberWithinSeason to options.map { it.band }.distinct()
                    .associateWith { band -> exactBandOption(options, band)?.honestPerBandSizeBytes }
            }
            val seasonQualityBands = batchOfferedBands(
                seasonEpisodeBandSizes.values
                    .filter { it.isNotEmpty() }.map { it.keys },
            ).first
            val seasonRecommendedBand = directBatchBand(
                seasonQualityBands, state.selectedBand, dataSaver, onWifi,
                panelDownloadDefaultQuality,
            )
            _uiState.update {
                it.copy(
                    qualitySheet = QualitySheetState(
                        mode = QualitySheetMode.DOWNLOAD,
                        ladder = ladder,
                        recommendedBand = band,
                        season = next.first,
                        episode = next.second,
                        nextEpisodeRow = nextRow,
                        nextEpisodeVerified = nextVerified,
                        wholeSeasonRow = wholeRow,
                        wholeSeasonNumber = next.first,
                        seasonQualityBands = seasonQualityBands,
                        seasonRecommendedBand = seasonRecommendedBand,
                        seasonEpisodeBandSizes = seasonEpisodeBandSizes,
                        title = state.post?.let { post -> post.cleanTitle ?: post.title },
                    ),
                )
            }
            return
        }
        // Team B (APK4480): same proven ladder as Detail/Play
        // (selector + verified + in-copy tiers), so 480p is
        // selectable before start whenever Play offers it.
        val ladder = expandProvenTierBands(
            unifyProvenLadder(selectorLadder(), verifiedLadder),
        )
        val keepable = ladder.options.filter { it.hasDownloadCopy }
        if (keepable.isEmpty()) {
            // Unreachable by construction — Ready always carries at least
            // one verified quality, and every verified option is
            // keepable — but a sheet with nothing to offer must never
            // fall back to the old unverified path (no dead-end print,
            // no ladder), so it closes silently instead.
            return
        }
        // Team B (APK4480): quality choice before anything
        // starts. Remembered quality is the sheet's
        // recommended/Auto row, never a silent start that hides
        // 480p. 31 Dec 2026 (Dhurandhar 720p / 2.0 GB): one
        // keepable band opens the same sheet too — Start
        // Download there names the band and size first.
        if (!downloadSheetShouldOpen(ladder)) {
            _uiState.update { it.copy(actionMessage = "Nothing to save for this title.") }
            return
        }
        openSheet(
            QualitySheetMode.DOWNLOAD, ladder, null, null,
            selectedBand = state.selectedBand,
        )
    }

    /**
     * Season quality switch (Dec 2026): a series row tapped in the
     * Download sheet. Neither row downloads at once any more — each
     * opens the band choice, so the viewer picks the quality instead
     * of the app forcing one. "Next episode" opens the episode
     * DOWNLOAD sheet on the sheet's own verified ladder (the prepare
     * answer, not the episode's unverified ladder); "Whole season"
     * opens the batch sheet for the season (one band for every
     * episode, see [openDownloadSeasonSheet]).
     */
    fun downloadSeriesRow(kind: SeriesDownloadKind) {
        if (futurePlayBlocked()) return
        val sheet = _uiState.value.qualitySheet ?: return
        _uiState.update { it.copy(qualitySheet = null) }
        when (kind) {
            SeriesDownloadKind.NEXT_EPISODE -> {
                val season = sheet.season ?: return
                val episode = sheet.episode ?: return
                if (!sheet.nextEpisodeVerified) {
                    openEpisodeDownloadSheet(season, episode)
                    return
                }
                // Team B (APK4480): "This episode" opens the
                // quality choice before saving — it used to
                // start the remembered/recommended 1080p at
                // once (952 MB, no 480p choice). Remembered
                // quality pre-selects the Auto/Recommended
                // row; 31 Dec 2026 one band asks too.
                if (downloadSheetShouldOpen(sheet.ladder)) {
                    openSheet(QualitySheetMode.DOWNLOAD, sheet.ladder, season, episode,
                        selectedBand =
                            _uiState.value.episodeBandPrefs[season to episode]
                                ?: _uiState.value.selectedBand,
                    )
                    return
                }
                val option = directDownloadOption(
                    sheet.ladder,
                    _uiState.value.episodeBandPrefs[season to episode]
                        ?: _uiState.value.selectedBand,
                    premiumAccess, freeQualityCap, dataSaver, onWifi,
                    panelDownloadDefaultQuality,
                )
                if (option == null) {
                    _uiState.update { it.copy(actionMessage = "Nothing to save for this episode.") }
                    return
                }
                keepRung(option, season, episode)
            }
            SeriesDownloadKind.WHOLE_SEASON -> {
                val number = sheet.wholeSeasonNumber ?: return
                val season = _uiState.value.layout?.seasons?.firstOrNull { it.number == number } ?: return
                openDownloadSeasonSheet(season)
            }
        }
    }

    /**
     * Batch download (Phase 1): the episodes the viewer ticked in the
     * episode sheet, at one quality. The sheet offers only the bands
     * every ticked episode has a copy in — a band missing from one
     * episode is not offered, so the batch never starts half a season.
     */
    fun openBatchDownloadSheet(rawTargets: List<BatchEpisodeTarget>, seasonTotal: Int? = null) {
        if (futurePlayBlocked()) return
        // 3834: season queue is E1->E2->E3 whatever order ticks came in.
        val targets = rawTargets.distinct()
            .sortedWith(compareBy({ it.season }, { it.episode }))
        if (targets.isEmpty()) return
        // Lane B: batch bands/sizes from the unified ladder Detail shows.
        val ladders = targets.map { downloadLadderForEpisode(it.season, it.episode) }
        val (bands, bandIsCap) = batchOfferedBands(ladders.map { ladder ->
            ladder.options
                .filter { it.hasDownloadCopy }
                .map { it.band.trim().lowercase() }.toSet()
        })
        if (bands.isEmpty()) {
            _uiState.update { it.copy(actionMessage = "Nothing to save for these episodes yet.") }
            return
        }
        val band = directBatchBand(
            bands, _uiState.value.selectedBand, dataSaver, onWifi,
            panelDownloadDefaultQuality,
        ) ?: return
        // Team B (APK4480): whole-season / ticked-episodes also
        // ask quality before starting — remembered quality is
        // the Auto/Recommended row, sizes are the proven
        // per-band season totals (unknown when any episode
        // size is unknown), and the sheet's free-space strip
        // reads the recommended total. 31 Dec 2026: one band
        // asks too, same as the movie tap.
        if (bands.isNotEmpty()) {
            val sizes = bands.associateWith { pick ->
                var total = 0L
                var known = true
                for (ladder in ladders) {
                    val episodeBand = batchBandAtOrBelow(
                        ladder.options.filter { !it.isProviderPage }
                            .map { it.band },
                        pick,
                    )
                    val size = episodeBand?.let {
                        exactBandOption(ladder.options, it)?.sizeBytes
                    }?.takeIf { it >= 1_000_000 }
                    if (size == null) {
                        known = false
                        break
                    }
                    total += size
                }
                if (known) total else null
            }
            val rows = batchDownloadSheetRows(bands, sizes, band)
            _uiState.update {
                it.copy(
                    qualitySheet = QualitySheetState(
                        mode = QualitySheetMode.DOWNLOAD,
                        ladder = LadderForScope(
                            options = rows.mapNotNull { row -> row.option },
                            autoBand = band,
                            downloadOnlyBands = emptyList(),
                        ),
                        recommendedBand = band,
                        season = targets.first().season,
                        batchEpisodes = targets,
                        batchBands = bands,
                        batchBandIsCap = bandIsCap,
                        batchBandSizes = sizes,
                        batchSeasonTotal = seasonTotal,
                        rows = rows,
                        title = _uiState.value.post?.let { post ->
                            post.cleanTitle ?: post.title
                        },
                    ),
                )
            }
            return
        }
        startBatchDownload(band, targets, seasonTotal)
    }

    /** Start ticked episodes in-app at the remembered/default quality. */
    fun startBatchDownload(
        band: String,
        rawTargets: List<BatchEpisodeTarget>,
        seasonTotal: Int? = null,
        // Download-sheet Audio pick: null = Detail dropdown pick,
        // blank = Original (the copy's own track, no forced dub).
        audioOverride: String? = null,
    ) {
        val batchAudioLanguage = if (audioOverride == null) {
            effectiveDetailAudioPick()
        } else {
            audioOverride.takeIf { it.isNotBlank() }
        }
        if (futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val targets = rawTargets.distinct()
            .sortedWith(compareBy({ it.season }, { it.episode }))
        if (targets.isEmpty()) return
        _uiState.update { it.copy(qualitySheet = null) }
        if (_uiState.value.kidsMode) {
            _uiState.update { it.copy(actionMessage = "Downloads are locked in Kids Mode.") }
            return
        }
        // Batch premium gate below the sheet: a batch containing
        // any locked episode/quality refuses whole, never saves
        // the locked part under the free episodes' cover. The
        // repository doors re-judge every episode regardless.
        val batchGate = premiumGate
        if (batchGate != null) {
            val titleId = _uiState.value.post?.id?.takeIf { it > 0 }
                ?: resolvedPostId.takeIf { it > 0 } ?: 0
            if (targets.any { target ->
                    batchGate.downloadLocked(
                        band = band, titleId = titleId,
                        season = target.season, episode = target.episode,
                    )
                }
            ) {
                _uiState.update {
                    it.copy(actionMessage =
                        "Some episodes in this batch are part of Premium.")
                }
                return
            }
        }
        // Optional rewarded gate, fail-open and never awaited.
        downloadAd { rewardedDownloadGate() }
        // Data Saver mode (Dec 2026): Wi-Fi preference — the batch no
        // longer refuses outright. The target (HLS engine vs device file)
        // is only known per episode, after the metadata ask, and the two
        // targets differ: an HLS episode still refuses on mobile data
        // (the engine has no deferral), while a device-file episode is
        // enqueued and the download service defers it to Wi-Fi. The
        // per-episode gate lives in the loop below, after routing.
        val deferring = DataSaver.wifiOnlyBlocks(wifiOnlyDownloads, onWifi)
        // 3714: app scope + per-episode preparing rows, as in keep() —
        // leaving Detail mid-batch must not cancel the batch, and a
        // refused episode leaves a visible FAILED row, not a count in
        // a summary on a screen the viewer already left.
        var currentPreparingId: String? = null
        var batchUpfrontIds: Map<BatchEpisodeTarget, String?> = emptyMap()
        var batchCurrentTarget: BatchEpisodeTarget? = null
        keepScope.launch(
            CoroutineExceptionHandler { _, error ->
                if (error !is CancellationException) {
                    deviceDownloads.markPreparingFailed(
                        currentPreparingId,
                        "Couldn't start this download — try again.",
                    )
                    // Flow-never-stop: one episode throwing must
                    // not strand later rows in PREPARING forever.
                    val idx = batchCurrentTarget?.let { targets.indexOf(it) } ?: -1
                    targets.drop(idx + 1).forEach { later ->
                        deviceDownloads.markPreparingFailed(
                            batchUpfrontIds[later],
                            "Couldn't start this download — try again.",
                        )
                    }
                    _uiState.update {
                        it.copy(actionMessage = "These episodes could not start downloading.")
                    }
                }
            },
        ) {
            var started = 0
            var startedAdOffered = false
            fun offerStartedAdOnce() {
                if (!startedAdOffered) {
                    startedAdOffered = true
                    downloadAd { onDownloadStarted() }
                }
            }
            var alreadyDownloaded = 0
            var refused = 0
            var spaceBlocked: FreeSpaceVerdict.NotEnough? = null
            // Frame-audit D1: the first download this batch started, so
            // the live banner can track it.
            var firstStarted: Pair<String, String>? = null
            // 3864 (Signal season: only E1 row): write EVERY episode's
            // row up front, in E1,E2,E3 order, before any per-episode
            // prepare. The old loop created E2's row only after E1's
            // prepare+enqueue finished, so Downloads showed one row
            // for most of the batch and queue order depended on
            // resolve timing. Upfront rows carry the FIFO enqueue
            // stamps; the loop adopts each in place.
            val upfrontPreparingIds = HashMap<BatchEpisodeTarget, String?>()
            for (target in targets) {
                val ladder = downloadLadderForEpisode(target.season, target.episode)
                // 3892: per-episode category carry every time.
                val episodeBand = batchBandAtOrBelow(
                    ladder.options.filter { !it.isProviderPage }.map { it.band }, band,
                )
                val option = episodeBand?.let { exactBandOption(ladder.options, it) }
                if (option == null || isLocked(option) || option.isProviderPage) continue
                upfrontPreparingIds[target] = runCatching {
                    deviceDownloads.beginPreparingDownload(
                        handle = option.effectiveHandle,
                        title = downloadWorkTitle(_uiState.value.post),
                        printLabel = option.title,
                        posterUrl = _uiState.value.post?.posterUrl,
                        backupHandles = option.backupHandles,
                        fileName = option.fileName,
                        band = option.band,
                        sizeBytes = option.sizeBytes,
                        scope = downloadScope(target.season, target.episode),
                        hostName = option.hostName,
                        copyId = option.copyId,
                        recipeId = option.recipeId,
                        recipePlan = option.recipePlan,
                        // Resolved shape: DASH proven by MIME/
                        // category must reach the enqueue gate.
                        protocol = optionProtocol(option),
                        metadata = downloadMetadataSnapshot(_uiState.value.post, option, target.season, target.episode),
                        selectedAudioLanguage = batchAudioLanguage,
                        selectedSubtitleLanguage = selectedSubtitlePick(),
                    )
                }.getOrNull()
            }
            // Lane9b: a permission exit must not strand later episodes'
            // upfront rows in PREPARING forever — fail them visibly.
            batchUpfrontIds = upfrontPreparingIds
            fun failRemainingPreparing(after: BatchEpisodeTarget) {
                val idx = targets.indexOf(after)
                targets.drop(idx + 1).forEach { later ->
                    deviceDownloads.markPreparingFailed(
                        upfrontPreparingIds[later],
                        "Storage permission is needed to save this download.",
                    )
                }
            }
            for (target in targets) {
                batchCurrentTarget = target
                val ladder = downloadLadderForEpisode(target.season, target.episode)
                // Exact batch (14 Dec 2026): the sheet offered this
                // band for every episode; an episode that lost it
                // since is refused, never silently saved at Auto's
                // (best) band instead. 3834 cap mode (no common band):
                // best copy AT/BELOW the pick, never above it.
                // 3892: per-episode category carry every time.
                val episodeBand = batchBandAtOrBelow(
                    ladder.options.filter { !it.isProviderPage }.map { it.band }, band,
                )
                var option = episodeBand?.let { exactBandOption(ladder.options, it) }
                if (option == null || episodeBand == null || isLocked(option) || option.isProviderPage) {
                    // Lane9b: a refused episode leaves a visible row,
                    // never a silent count (3714 rule, this branch too).
                    deviceDownloads.markPreparingFailed(
                        upfrontPreparingIds[target],
                        "This episode isn't available yet — try again later.",
                    )
                    refused++
                    continue
                }
                val opt = option
                val title = downloadWorkTitle(_uiState.value.post)
                // 3864: adopt the upfront row (all episodes visible
                // from the tap); create here only as a fallback.
                val preparingId = upfrontPreparingIds[target] ?: runCatching {
                    deviceDownloads.beginPreparingDownload(
                        handle = opt.streamId,
                        title = title,
                        printLabel = opt.title,
                        posterUrl = _uiState.value.post?.posterUrl,
                        backupHandles = opt.backupHandles,
                        fileName = opt.fileName,
                        band = opt.band,
                        sizeBytes = opt.sizeBytes,
                        scope = downloadScope(target.season, target.episode),
                        hostName = opt.hostName,
                        copyId = opt.copyId,
                        recipeId = opt.recipeId,
                        recipePlan = opt.recipePlan,
                        protocol = optionProtocol(opt),
                        metadata = downloadMetadataSnapshot(_uiState.value.post, opt, target.season, target.episode),
                        selectedAudioLanguage = batchAudioLanguage,
                        selectedSubtitleLanguage = selectedSubtitlePick(),
                    )
                }.getOrNull()
                currentPreparingId = preparingId
                // 3831 audit (Poison whole-season tiny-fail): batch used
                // the unverified play ladder, whose options cannot carry
                // a recipe, so every episode fell to the redirector and
                // its tiny manifest. Prepare THIS episode at the exact
                // band (single/smart path) and route by recipe/protocol.
                // Prepare failure refuses the episode — falling back to
                // the ladder option is exactly the tiny-fail.
                val episodeGroup = _uiState.value.layout?.seasons
                    ?.firstOrNull { it.number == target.season }
                    ?.episodes?.firstOrNull { it.numberWithinSeason == target.episode }
                val preparePrint = episodeGroup?.let {
                    batchEpisodePreparePrint(it, premiumAccess, freeQualityCap, episodeBand)
                }
                val verified = if (preparePrint == null) null else {
                    val qualities = withTimeoutOrNull(DOWNLOAD_PREPARE_TIMEOUT_MS) {
                        catalogRepository.prepareDownload(
                            preparePrint.releaseId,
                            legacyReleaseId = releaseIdUsesLegacyNamespace(workId, preparePrint.guideUnitId),
                            quality = episodeBand,
                            // Same copy Detail/Play show for this episode.
                            copyId = opt.copyId,
                        )?.takeIf { it.ok }?.qualities.orEmpty()
                    }.orEmpty()
                    exactBandOption(
                        verifiedDownloadOptions(
                            filterPreparedQualitiesForBand(qualities, episodeBand),
                            backupsByBand = mapOf(episodeBand to opt.backupHandles),
                            categoryByBand = mapOf(episodeBand to opt.streamCategory),
                            // Recipe-HLS prepare names no size: ladder size carries.
                            sizeByBand = mapOf(episodeBand to opt.sizeBytes),
                        ),
                        episodeBand,
                    )?.let { v ->
                        // Recipe copy: ladder backups are unverified
                        // redirector handles — failover to them breaks
                        // same-copy. Strip them.
                        if (v.recipePlan != null) v.copy(backupHandles = emptyList()) else v
                    }
                }
                if (verified == null || isLocked(verified) || verified.isProviderPage) {
                    deviceDownloads.markPreparingFailed(
                        preparingId,
                        "This episode isn't available yet — try again later.",
                    )
                    refused++
                    continue
                }
                if (verified.recipePlan != null && com.raddstream.app.network.models.WireRecipe.normalizeProtocol(verified.protocol) == "hls") {
                    // Same copy, same landing as a single tap: HLS
                    // segment-merge device file with copy identity,
                    // size/ETA and checkpoint resume. Wi-Fi-only
                    // defers in the service, never refuses here.
                    when (val outcome = deviceDownloads.enqueueHlsFile(verified.streamId, title, verified.title, _uiState.value.post?.posterUrl, fileName = verified.fileName, band = verified.band, headers = verified.headers, scope = downloadScope(target.season, target.episode), preparingId = preparingId, recipePlan = verified.recipePlan.withSubtitlePreference(), copyId = verified.copyId, recipeId = verified.recipeId, sizeBytes = verified.sizeBytes, selectedAudioLanguage = batchAudioLanguage, selectedSubtitleLanguage = selectedSubtitlePick(), coverageJson = packedCoverageJsonFor(verified.streamId, downloadScope(target.season, target.episode)))) {
                        is DeviceDownloadResult.Enqueued -> {
                            if (outcome.download.state == DeviceDownloadState.READY) {
                                alreadyDownloaded++
                            } else {
                                started++; offerStartedAdOnce()
                                if (firstStarted == null) {
                                    firstStarted = outcome.download.handle.ifBlank { verified.streamId } to verified.title
                                }
                            }
                        }
                        is DeviceDownloadResult.NeedsPermission -> {
                            deviceDownloads.markPreparingFailed(preparingId, "Storage permission is needed to save this download.")
                            failRemainingPreparing(target)
                            _navEvents.tryEmit(DetailNavigationEvent.DownloadNeedsPermission)
                            return@launch
                        }
                        is DeviceDownloadResult.Refused -> {
                            deviceDownloads.markPreparingFailed(preparingId, outcome.message)
                            refused++
                        }
                    }
                    continue
                }
                if (verified.recipePlan != null) {
                    // Progressive recipe: phone-mints per drive/resume
                    // in the repository; never the redirector.
                    when (val room = deviceFileRoom(verified.sizeBytes, sizeExact = false)) {
                        is FreeSpaceVerdict.NotEnough -> {
                            if (spaceBlocked == null) spaceBlocked = room
                            deviceDownloads.markPreparingFailed(
                                preparingId,
                                notEnoughSpaceMessage(room.neededBytes, room.freeBytes),
                            )
                            refused++
                            continue
                        }
                        is FreeSpaceVerdict.Ok -> Unit
                    }
                    when (val outcome = deviceDownloads.enqueue(verified.streamId, title, verified.title, _uiState.value.post?.posterUrl, emptyList(), fileName = verified.fileName, band = verified.band, resolvedMeta = null, scope = downloadScope(target.season, target.episode), preparingId = preparingId, recipePlan = verified.recipePlan.withSubtitlePreference(), protocol = optionProtocol(verified), copyId = verified.copyId, recipeId = verified.recipeId, sizeBytes = verified.sizeBytes, selectedAudioLanguage = batchAudioLanguage, selectedSubtitleLanguage = selectedSubtitlePick(), coverageJson = packedCoverageJsonFor(verified.streamId, downloadScope(target.season, target.episode)))) {
                        is DeviceDownloadResult.Enqueued -> {
                            if (outcome.download.state == DeviceDownloadState.READY) {
                                alreadyDownloaded++
                            } else {
                                started++; offerStartedAdOnce()
                                if (firstStarted == null) {
                                    firstStarted = outcome.download.handle.ifBlank { verified.streamId } to verified.title
                                }
                            }
                        }
                        is DeviceDownloadResult.NeedsPermission -> {
                            deviceDownloads.markPreparingFailed(
                                preparingId,
                                "Storage permission is needed to save this download.",
                            )
                            failRemainingPreparing(target)
                            _navEvents.tryEmit(DetailNavigationEvent.DownloadNeedsPermission)
                            return@launch
                        }
                        is DeviceDownloadResult.Refused -> {
                            deviceDownloads.markPreparingFailed(preparingId, outcome.message)
                            refused++
                        }
                    }
                    continue
                }
                // Legacy verified copy (no recipe): existing resolve
                // path, now on the verified handle instead of ladder's.
                option = verified
                // 1-21: the same one-ask decision keep() makes per copy —
                // a playlist primary is substituted with the first runner-up
                // that resolves to a file, so the episode lands in
                // MediaStore instead of the keep engine.
                val choice = resolveKeepChoice(option.streamId, option.backupHandles, band = option.band)
                if (choice.exactBandRefused) {
                    deviceDownloads.markPreparingFailed(
                        preparingId,
                        "That quality isn't available anymore — pick a quality and try again.",
                    )
                    refused++
                    continue
                }
                // 3872: batch Keep/Save choice honoured on legacy too
                // (was: Save HLS -> Keep, Keep file -> Save).
                if (choice.target == KeepTarget.EngineHls) {
                    // Data Saver mode (Dec 2026): an HLS episode still
                    // refuses on mobile data — the engine has no deferral.
                    if (deferring) {
                        deviceDownloads.markPreparingFailed(
                            preparingId,
                            "Wi-Fi only is on — connect to Wi-Fi and retry.",
                        )
                        refused++
                        continue
                    }
                    if (keepViaEngine(choice.handle, option.title, title, choice.sizeBytes, choice.resumable, quiet = true, scope = downloadScope(target.season, target.episode), recipePlan = option.recipePlan.withSubtitlePreference(), band = option.band, copyId = option.copyId?.takeIf { choice.handle == option.streamId }, recipeId = option.recipeId?.takeIf { choice.handle == option.streamId })) {
                        deviceDownloads.removePreparingDownload(preparingId)
                        started++; offerStartedAdOnce()
                    } else {
                        deviceDownloads.markPreparingFailed(
                            preparingId,
                            "Couldn't start this download — try again.",
                        )
                        refused++
                    }
                    continue
                }
                when (val room = deviceFileRoom(choice.sizeBytes)) {
                    is FreeSpaceVerdict.NotEnough -> {
                        if (spaceBlocked == null) spaceBlocked = room
                        deviceDownloads.markPreparingFailed(
                            preparingId,
                            notEnoughSpaceMessage(room.neededBytes, room.freeBytes),
                        )
                        refused++
                        continue
                    }
                    is FreeSpaceVerdict.Ok -> Unit
                }
                // D10: the detail post's own poster rides along, so the
                // device-file row paints real art. The rung's own
                // runner-ups ride along too (3 Dec 2026): a retry after a
                // transport stall fails over to the next copy for this
                // quality instead of re-trying the same stalled one.
                // Reuse-proven-play-link (Dec 2026): the descriptor the
                // resolve above already fetched rides along, so the tap
                // costs one metadata ask instead of two.
                when (val outcome = deviceDownloads.enqueue(choice.handle, title, option.title, _uiState.value.post?.posterUrl, choice.remainingBackups, band = option.band, resolvedMeta = choice.meta, scope = downloadScope(target.season, target.episode), preparingId = preparingId, recipePlan = option.recipePlan.withSubtitlePreference(), protocol = optionProtocol(option), copyId = option.copyId?.takeIf { choice.handle == option.streamId }, recipeId = option.recipeId?.takeIf { choice.handle == option.streamId }, sizeBytes = choice.sizeBytes ?: option.sizeBytes, selectedAudioLanguage = batchAudioLanguage, selectedSubtitleLanguage = selectedSubtitlePick(), coverageJson = packedCoverageJsonFor(choice.handle, downloadScope(target.season, target.episode)))) {
                    is DeviceDownloadResult.Enqueued -> {
                        if (outcome.download.state == DeviceDownloadState.READY) {
                            alreadyDownloaded++
                        } else {
                            started++; offerStartedAdOnce()
                            if (firstStarted == null) {
                                firstStarted = outcome.download.handle.ifBlank { choice.handle } to option.title
                            }
                        }
                    }
                    is DeviceDownloadResult.NeedsPermission -> {
                        deviceDownloads.markPreparingFailed(
                            preparingId,
                            "Storage permission is needed to save this download.",
                        )
                        failRemainingPreparing(target)
                        _navEvents.tryEmit(DetailNavigationEvent.DownloadNeedsPermission)
                        return@launch
                    }
                    is DeviceDownloadResult.Refused -> {
                        deviceDownloads.markPreparingFailed(preparingId, outcome.message)
                        refused++
                    }
                }
            }
            val blocked = spaceBlocked
            val summary = seasonBatchSummary(
                started = started,
                alreadyDownloaded = alreadyDownloaded,
                total = seasonTotal?.takeIf { it >= targets.size } ?: targets.size,
                deferring = deferring,
            )
            when {
                summary != null -> {
                    _uiState.update {
                        it.copy(
                            actionMessage = summary,
                            snackbarMessage = summary,
                            snackbarActionLabel = "See downloads",
                            snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                        )
                    }
                    firstStarted?.let { (handle, label) -> armDownloadBanner(handle, label) }
                }
                blocked != null -> {
                    _uiState.update {
                        it.copy(
                            actionMessage = notEnoughSpaceMessage(blocked.neededBytes, blocked.freeBytes),
                            snackbarMessage = notEnoughSpaceMessage(blocked.neededBytes, blocked.freeBytes),
                            snackbarActionLabel = "Free space",
                            snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                        )
                    }
                }
                refused > 0 -> {
                    _uiState.update { it.copy(actionMessage = "These episodes could not start downloading.") }
                }
            }
        }
    }

    /** The season screen's Play Season: the next unwatched episode, 1 tap. */
    fun playSeason(seasonNumber: Int) {
        if (_uiState.value.playStarting || futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val layout = _uiState.value.layout ?: return
        val next = nextUnwatchedEpisode(layout, _uiState.value.episodeProgress, seasonNumber) ?: run {
            _uiState.update { it.copy(actionMessage = "This title isn't available right now. Try again later.") }
            return
        }
        playEpisodeAtPreferredBand(next.first, next.second)
    }

    /** The season screen's Play Season label: the next episode's quality, when one is named. */
    fun seasonPlayLabel(seasonNumber: Int): String {
        val layout = _uiState.value.layout ?: return "Play Season"
        val next = nextUnwatchedEpisode(layout, _uiState.value.episodeProgress, seasonNumber)
        val band = next?.let {
            ladderForEpisode(it.first, it.second)
                .let { ladder -> ladder.effectiveAutoBand ?: ladder.autoBand }
                ?: episodePlayPrint(layout, it.first, it.second)?.resolution?.wire
        }
        return seasonPlayLabelFor(next, band)
    }

    /**
     * The season screen's "Download an episode" sheet rows: one per
     * episode that has a file, with the size the server named (never
     * invented) and whether the episode is already on this device.
     */
    fun episodeDownloadRows(seasonNumber: Int): List<EpisodeDownloadRow> {
        val state = _uiState.value
        val layout = state.layout ?: return emptyList()
        val season = layout.seasons.firstOrNull { it.number == seasonNumber } ?: return emptyList()
        return season.episodes.mapNotNull { episode ->
            val number = episode.numberWithinSeason
            if (episode.prints.isEmpty()) return@mapNotNull null
            val print = episodePlayPrint(layout, seasonNumber, number)
            val ladder = ladderForEpisode(seasonNumber, number)
            val size = ladder.autoOption?.sizeBytes?.takeIf { it > 0 }
                ?: print?.sizeBytes?.takeIf { it > 0 }
            val downloaded = print?.links?.any { link ->
                state.downloadedHandles.contains(link.streamId)
            } ?: false
            EpisodeDownloadRow(seasonNumber, number, size, downloaded)
        }
    }

    /** A dimmed tile tapped: say so in plain words, instead of doing nothing. */
    /**
     * Season quality switch (Dec 2026): a dimmed tile tap — the
     * episode has no working copy. When the season is known, the
     * message names the next episode that does have one, so the
     * viewer is never left at a dead end.
     */
    fun onUnplayableEpisodeTapped(episode: Int, season: Int? = null) {
        val message = if (season != null) {
            noCopyMessage(season, episode, forDownload = false)
        } else {
            "Episode $episode isn't available yet."
        }
        _uiState.update { it.copy(actionMessage = message) }
    }

    /** [Try again] on the dead end: reload this title. */
    fun tryAgainPlay() = loadDetail()

    /** The snackbar's action button: open the Downloads screen. */
    fun onSnackbarAction() {
        val state = _uiState.value
        // Toast fix: a stale action left by an earlier toast must not
        // fire for a different message now on screen.
        if (state.snackbarAction == SnackbarAction.SEE_DOWNLOADS &&
            state.snackbarMessage != null &&
            state.snackbarMessage == state.actionMessage
        ) {
            viewModelScope.launch { _navEvents.emit(DetailNavigationEvent.OpenDownloads) }
        }
    }

    /**
     * The Play guard ends when the detail comes back — a failed
     * playback must never leave the button reading "Starting…". The
     * screen calls this on resume.
     */
    fun clearPlayStarting() {
        endPlayResolve()
    }

    /**
     * DT-1: a Play tap was accepted — the button reads the stage, and
     * the arc fills to the first real stage (local staging done).
     */
    private fun beginPlayResolve() {
        _uiState.update {
            it.copy(
                playStarting = true,
                playProgress = playResolveProgress(PlayResolveStage.PREPARING),
                playStage = playResolveStageLabel(PlayResolveStage.PREPARING),
            )
        }
    }

    /**
     * DT-1: publish a later stage — only while a Play tap is in flight,
     * so a stray call can never paint progress on an idle button.
     */
    private fun advancePlayResolve(stage: PlayResolveStage) {
        if (!_uiState.value.playStarting) return
        _uiState.update {
            it.copy(
                playProgress = playResolveProgress(stage),
                playStage = playResolveStageLabel(stage),
            )
        }
    }

    /**
     * DT-1: the Play tap is over — played, refused, or failed. The
     * progress and the stage clear with the guard, so the button can
     * never sit on a stale arc.
     */
    private fun endPlayResolve() {
        _uiState.update { it.copy(playStarting = false, playProgress = null, playStage = null) }
        val queued = pendingEpisodePlay
        pendingEpisodePlay = null
        if (queued != null) {
            playEpisodeAtPreferredBand(queued.first, queued.second)
        } else {
            episodeResolveGate.clear()
        }
    }

    /** Latest episode tap made while a Play resolve was in flight. */
    private var pendingEpisodePlay: Pair<Int, Int>? = null

    /** 5059: identity token — only the latest episode tap may crown. */
    private val episodeResolveGate = EpisodeResolveGate()

    /**
     * Crown-door guard: a resolve finishing for an episode a later
     * tap superseded is dropped here (debug row), never played
     * briefly. The queued latest tap fires at once; when it already
     * fired, the stale result drops without touching its resolve.
     * Returns true when the caller must abort its crown.
     */
    private fun dropStaleEpisodeResolve(
        token: Long,
        season: Int?,
        episode: Int?,
        door: String,
    ): Boolean {
        val queued = pendingEpisodePlay
        // Fresh door after the last resolve ended (e.g. Play
        // primary after a local-file crown that never cleared):
        // new intent, not a stale resolve — reset and allow.
        if (queued == null && !_uiState.value.playStarting &&
            token == episodeResolveGate.latestToken &&
            episodeResolveGate.latestTarget != null &&
            episodeResolveGate.latestTarget != (season to episode)
        ) {
            episodeResolveGate.clear()
            return false
        }
        val stale = (queued != null && queued != (season to episode) &&
            !(episode == null && season == queued.first)) ||
            episodeResolveGate.isStale(token, season, episode)
        if (!stale) {
            if (pendingEpisodePlay != null &&
                pendingEpisodePlay == (season to episode)
            ) {
                // Same identity queued again: crown once, no restart.
                pendingEpisodePlay = null
            }
            return false
        }
        DiagnosticsBus.recordAction(
            DiagnosticsType.PLAYBACK,
            "action episode-resolve-stale-dropped",
            "door=$door staleSeason=${season ?: 0} staleEpisode=${episode ?: 0} " +
                "latestSeason=${episodeResolveGate.latestTarget?.first ?: 0} " +
                "latestEpisode=${episodeResolveGate.latestTarget?.second ?: 0} " +
                "token=$token latestToken=${episodeResolveGate.latestToken}",
            title = _uiState.value.post?.title,
        )
        if (pendingEpisodePlay != null) endPlayResolve()
        return true
    }

    /**
     * DT-3: the episode row's season — a chip tap overrides the default
     * (next episode's season) until the title reloads.
     */
    fun selectEpisodeRowSeason(season: Int) {
        DiagnosticsBus.recordScreenAction("detail", "season-pick", "season=$season")
        if (season == _uiState.value.episodeRowSeason && episodeRowSeasonUserPicked) return
        episodeRowSeasonUserPicked = true
        // The header identity follows the pick: switching to
        // Season 3 in the family rail makes this Season 3's page.
        // Lane B: the old season's verdict (Ready or None) must not
        // paint for the new scope even one frame — Preparing lands
        // in the same update, before publishPrimaryActions reads it.
        _uiState.update {
            it.copy(
                episodeRowSeason = season, seasonIdentity = season, qualitySheet = null,
                downloadPrepare = DownloadPrepareState.Loading,
            )
        }
        // 3694: picking Season 2 left Play reading S1E1 — the label
        // (and tap, via primaryNextEpisode) follow the picked season.
        publishPrimaryActions()
        // Owner 22:35: season change warms the new scope at once.
        preresolveTopLink()
        prepareDownloadForDetail()
    }

    /**
     * The episode the primary Play button names and plays: the
     * hand-picked season's first unwatched episode when the viewer
     * picked a season (3694 — S2 selected, Play still S1E1), else the
     * overall next unwatched. Resume outranks both in the callers.
     */
    private fun primaryNextEpisode(
        layout: ReleaseLayout?,
        state: DetailUiState,
    ): Pair<Int, Int>? {
        val picked = pickedSeason(layout, state)
        if (picked != null) {
            // Picked scope only: no playable episode in this season
            // means no primary episode, never another season's.
            return nextUnwatchedEpisode(layout, state.episodeProgress, season = picked)
        }
        return nextUnwatchedEpisode(layout, state.episodeProgress)
    }

    /**
     * The device-file free-space check. The file needs its own size
     * plus a 500 MB floor; when the server named no size, only the
     * floor is checked. A storage read that fails assumes room — the
     * download's own failure is the honest answer then, not a false
     * "not enough space".
     */
    private fun deviceFileRoom(sizeBytes: Long?, sizeExact: Boolean = true): FreeSpaceVerdict =
        freeSpaceVerdictFor(externalFreeBytes(), sizeBytes, sizeExact)

    private fun externalFreeBytes(): Long = runCatching {
        val dir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        StatFs(dir.path).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    private fun observeFavorite() {
        if (resolvedPostId <= 0) return
        viewModelScope.launch {
            favoritesRepository.isFavorite(resolvedPostId).collect { fav ->
                _uiState.update { it.copy(isFavorite = fav) }
            }
        }
    }

    /** E2 slice 2: the bell's state, from the follow list, keyed by the work's handle. */
    private fun observeFollowed(workRef: String?) {
        val ref = workRef?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            followedSeriesRepository.isFollowed(ref).collect { followed ->
                _uiState.update { it.copy(isFollowed = followed) }
            }
        }
    }

    /**
     * E2 slice 2: the "Notify me" bell. Following seeds the last-seen
     * scope from this detail (see [FollowedSeriesRepository.follow]), so
     * the episodes already on the page are never announced as new; the
     * daily worker then watches for anything strictly newer. A title
     * with no handle cannot be followed — the bell is hidden there, so
     * this guard is the second line, not the first.
     */
    fun toggleFollow() {
        val detail = _uiState.value.post ?: return
        if (detail.workRef.isNullOrBlank()) {
            _uiState.update { it.copy(actionMessage = "Could not follow this title right now.") }
            return
        }
        viewModelScope.launch {
            val isNowFollowed = followedSeriesRepository.toggleFollow(detail)
            _uiState.update {
                it.copy(
                    isFollowed = isNowFollowed,
                    actionMessage = if (isNowFollowed) {
                        "You'll be notified about new episodes"
                    } else {
                        "Notifications off for this series"
                    },
                )
            }
        }
    }

    private var titleThumbJob: Job? = null

    /** REA #2: the thumbs vote for this work's handle, like [observeFollowed]. */
    private fun observeTitleFeedback(workRef: String?) {
        // APK4510: cancel the previous title's collector and clear the
        // painted vote first — a stale Liked/Disliked from the last
        // title (or its late Flow echo) must never paint this one.
        titleThumbJob?.cancel()
        _uiState.update { it.copy(titleThumb = 0) }
        val ref = workRef?.takeIf { it.isNotBlank() } ?: return
        titleThumbJob = viewModelScope.launch {
            titleFeedbackRepository.thumbFor(ref).collect { thumb ->
                if (_uiState.value.post?.workRef == ref) {
                    _uiState.update { it.copy(titleThumb = thumb ?: 0) }
                }
            }
        }
    }

    /**
     * REA #2: tap a thumb to vote; tap the same thumb again to clear it.
     * The state paints the returned vote at once, and the Flow above
     * keeps it in sync afterwards. A title with no handle cannot be
     * voted on — the row is hidden there, so this guard is the second
     * line, not the first.
     */
    fun setTitleThumb(thumb: Int) {
        val ref = _uiState.value.post?.workRef?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            val next = titleFeedbackRepository.toggleThumb(ref, thumb)
            if (_uiState.value.post?.workRef == ref) {
                _uiState.update { it.copy(titleThumb = next) }
            }
        }
    }

    /**
     * Appetize FAILED 2 (2026-11-12) — the detail fetch, retried.
     *
     * The first load failed and a manual Retry always loaded fully, so the
     * load retries itself: up to [DETAIL_LOAD_MAX_ATTEMPTS] attempts for a
     * transient error ([isTransientDetailError]), and one retry of a null
     * detail ([DETAIL_LOAD_NULL_RETRIES]) — the v2 path swallows HTTP/IO
     * failures into null inside the repository, and the v1 path answers
     * null when the server sends no detail or the call could not be
     * asked, so a null is the only shape those failures take there. A
     * 429/503 on the v1 path throws instead (DT-8, Dec 2026) and
     * retries through the transient branch. A cancelled load is not a
     * failed load: the [CancellationException] is rethrown so the
     * coroutine ends cancelled instead of painting an error over a
     * screen the viewer already left.
     */
    private suspend fun fetchDetailWithRetry(): PostDetail? {
        var nullRetries = 0
        var attempt = 0
        while (true) {
            attempt++
            try {
                // Phase 7 (M1): a v2 row opens through the v2 detail route —
                // the work id is the only key it has. The repository bridges
                // the work_ref back to a v1 post for cast + season art, and
                // the returned detail carries that post id (0 when the bridge
                // found no post: the title still loads, but nothing may write
                // a Room row under id 0).
                val detail = if (workId >= 0) {
                    // Gap A2 follow-up: the bridge warm below used to carry no
                    // audio word, so the warmed auto tier could be a different
                    // audio than the ladder Play presses. Name the preferred
                    // audio here too, exactly as the v1 path does.
                    when (val res = catalogRepository.fetchWorkDetailV2(workId, audio = detailWarmAudio(userRegion, requestedOpenAudio))) {
                        is V2DetailResult.Found -> res.detail
                        V2DetailResult.Unavailable -> null
                        is V2DetailResult.TransientFailure -> throw res.error
                    }
                } else {
                    // Audit #1: warm the auto tier on detail open and name
                    // the preferred audio, so the Play press answers from
                    // the resolved cache and the ladder leads with the
                    // viewer's language.
                    catalogRepository.getPostDetail(
                        postId,
                        warm = true,
                        audio = detailWarmAudio(userRegion, requestedOpenAudio),
                    )
                }
                if (detail != null) return detail
                if (nullRetries < DETAIL_LOAD_NULL_RETRIES) {
                    nullRetries++
                    delay(detailLoadBackoffMs(attempt))
                    continue
                }
                return null
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // Diagnostics overhaul (2026-11-29): remember what this
                // attempt died of, so a retry that then answers with zero
                // releases can say the load fought the network instead of
                // silently claiming the title has no versions. A
                // non-transient error still throws below, with the
                // failure remembered for the same reason.
                lastLoadFailure = classifyApiCall(null, ex, 0L)
                if (attempt >= DETAIL_LOAD_MAX_ATTEMPTS || !isTransientDetailError(ex)) throw ex
                delay(detailLoadBackoffMs(attempt))
            }
        }
    }

    /**
     * MX #7 — Kids Lock: refuse a title. Everything that names it leaves
     * the state — post, optimistic header, fallback row, similar titles,
     * layout — so the screen's blocked branch has nothing to leak through.
     * The error stays null: a blocked title is not a failed load, and the
     * screen must not offer a retry that can only block again.
     */
    private fun blockDetail() {
        rawDetail = null
        // The page no longer shows the last publish, so the
        // rebuild dedupe must not skip the next real publish.
        lastPublishedViewerDetail = null
        lastPublishedViewerInputs = null
        _uiState.update {
            it.copy(
                post = null,
                optimisticDetail = null,
                fallbackPost = null,
                similarTitles = emptyList(),
                layout = null,
                isLoading = false,
                error = null,
                kidsBlocked = true,
                playPending = false,
                downloadPending = false,
            )
        }
    }

    fun loadDetail() {
        com.raddstream.app.player.recipe.DetailApiCount.logSnapshot("detail-open")
        // 2-button detail (Nov 2026): a new title (or a [Try again]) ends
        // any in-flight Play guard and closes the sheet — a stale
        // "Starting…" or a sheet for the old title must never survive
        // the reload.
        // Review RISK-f: selectedBand is intentionally NOT reset here.
        // A reload is the same title, so the pick stands; a new title
        // gets a new ViewModel (hiltViewModel per destination), and
        // publishPrimaryActions re-validates the band against the new
        // ladder on every publish anyway.
        // b3745 first-frame skeleton fix: when Kids is KNOWN off (or known
        // on + kid-appropriate), paint the optimistic header synchronously
        // before any suspend read — the async kids read below previously
        // left frame one skeleton-only even with the row in cache.
        val knownKids = settingsRepository.knownKidsMode
        // Team C: kids mode not yet known must not blank frame one
        // for a kid-appropriate row — it is safe to paint whether
        // kids mode turns out on or off. A non-appropriate row with
        // unknown kids state still waits for the async read (no leak).
        val syncOptimistic = catalogRepository.cachedPost(postId, workId)
            ?.let(::optimisticDetailFromPost)
            ?.takeIf { knownKids == false || KidsLock.isKidAppropriate(it) }
        _uiState.update {
            val clockChanged = detailClockIdentityChanged(it.post?.id, postId) ||
                detailClockIdentityChanged(it.optimisticDetail?.id, postId)
            it.copy(
                playStarting = false, playProgress = null, playStage = null, qualitySheet = null,
                downloadPending = false,
                optimisticDetail = syncOptimistic
                    ?: it.optimisticDetail?.takeUnless { clockChanged },
                resume = if (clockChanged) null else it.resume,
                resumePlayable = if (clockChanged) false else it.resumePlayable,
                resumeLoaded = if (clockChanged) false else it.resumeLoaded,
                episodeProgress = if (clockChanged) emptyMap() else it.episodeProgress,
                inlinePreview = if (clockChanged) null else it.inlinePreview,
                isLoading = true,
            )
        }
        if (postId < 0 && workId < 0) {
            _uiState.update { it.copy(isLoading = false, downloadPending = false, error = "This title could not be opened.") }
            return
        }
        viewModelScope.launch {
            // MX #7 — Kids Lock: read the mode up front, from the store, not
            // the state — the collector above may not have delivered yet, and
            // the optimistic header below must not flash a title the mode
            // forbids while the fetch is in flight.
            // Detail-crash hardening (2026-11-28): this read used to sit
            // bare before the try below — the only unguarded suspend call on
            // the Detail-open path. A DataStore read throws only on a
            // corrupt/unreadable file, but a throw here escaped the launch
            // uncaught and killed the process with no error state and no
            // Retry. A failed read is "kids mode off" now; the fetch below
            // still runs inside its own try.
            val kidsOn = runCatching { settingsRepository.kidsModeActive.first() }
                .getOrDefault(false)
            _uiState.update { it.copy(kidsMode = kidsOn) }
            // Diagnostics overhaul (2026-11-29): a new load starts with
            // no remembered failure — a stale one would blame the
            // network for a title this load never struggled with.
            lastLoadFailure = null
            // Feel-instant S4: paint the header at once, from the list row
            // this process already holds — the tap answers within a frame,
            // and the warm + fetch below only ever fill the body. A row the
            // cache never held (a deep link, a cold start straight to
            // detail) paints the skeleton exactly as before.
            val optimistic = catalogRepository.cachedPost(postId, workId)
                ?.let(::optimisticDetailFromPost)
                ?.takeIf { !kidsOn || KidsLock.isKidAppropriate(it) }
            _uiState.update {
                it.copy(
                    isLoading = true, error = null, fallbackPost = null,
                    // Never erase a painted header with a cache miss.
                    optimisticDetail = optimistic ?: it.optimisticDetail?.takeUnless {
                        detailClockIdentityChanged(it.id, postId)
                    },
                    // MX #7: a reload after the mode turned off clears the
                    // block — the title is loading again, not still refused.
                    kidsBlocked = false,
                    // Verified-only downloads (Dec 2026): a reload starts
                    // with no verdict — a stale Ready from the previous
                    // title must never enable the button (or its picker)
                    // for this title before its own prepare answers.
                    downloadPrepare = DownloadPrepareState.NotStarted,
                )
            }
            // The covered release goes with the verdict: the reload's own
            // prepare names it again, and a stale id must never satisfy
            // the re-prepare check for the new title.
            downloadPreparedReleaseId = null
            downloadPreparedScope = null
            try {
                // Session 153: warm the connection once before the first detail
                // call — a cold pool can fail the first tap before any byte
                // leaves the device. Bounded and silent: a slow warm must never
                // hold the detail back, it only ever helps it. Session 155:
                // the warm sits inside the try now, so a warm that ever throws
                // (it is runCatching-guarded and should not) lands on the same
                // error path as the detail call instead of escaping the
                // coroutine and leaving the screen loading with no error.
                // Recipe/detail parallel (24 Dec follow-up):
                // connection warm used to sit serially before
                // the detail fetch, up to 3 s on a cold pool.
                // It now races the fetch; the fetch itself
                // warms the same pool either way.
                viewModelScope.launch {
                    withTimeoutOrNull(3_000) {
                        catalogRepository.warmConnectionIfNeeded()
                    }
                }
                val generationAtStart = CacheGeneration.current
                val detail = fetchDetailWithRetry()
                if (detail != null) {
                    // MX #7 — Kids Lock: the fetch is the backstop — a title
                    // that fails the rule never reaches the screen, however
                    // it was opened (deep link, stale row, cold start).
                    // Re-read the live flag at land time: Kids Mode
                    // may have turned on during the fetch, after the
                    // up-front read — the collector has since updated
                    // state, and its word outranks the stale read.
                    val kidsNow = kidsOn || _uiState.value.kidsMode
                    if (kidsNow && !KidsLock.isKidAppropriate(detail)) {
                        blockDetail()
                        return@launch
                    }
                    // Wide art only: a portrait poster cropped into a 16:9 still looks broken,
                    // so it is used just when the catalog has no backdrop at all.
                    val artwork = detail.backdropList.ifEmpty {
                        listOfNotNull(detail.posterUrl?.takeIf(String::isNotBlank))
                    }
                    val layout = ReleaseLayoutBuilder.build(
                        detail.contentType,
                        detail.releases,
                        artwork,
                        detail.seasonArtwork,
                        region = userRegion,
                        episodeGuide = detail.episodeGuide,
                    )
                    rawDetail = detail
                    detailGeneration = generationAtStart
                    val titleChanged = _uiState.value.post?.id != detail.id
                    _uiState.update {
                        it.copy(
                            post = detail,
                            // A new title/season starts with no clock:
                            // the previous title's resume, episode
                            // marks and inline preview must never
                            // paint here while this title's own
                            // lookup is still in flight.
                            resume = if (titleChanged) null else it.resume,
                            resumePlayable = if (titleChanged) false else it.resumePlayable,
                            resumeLoaded = if (titleChanged) false else it.resumeLoaded,
                            episodeProgress = if (titleChanged) emptyMap() else it.episodeProgress,
                            inlinePreview = if (titleChanged) null else it.inlinePreview,
                            isLoading = false,
                            // The real detail is on screen now; the
                            // optimistic header has done its job.
                            optimisticDetail = null,
                            // REA #2: the Match % for this title from the
                            // "For you" row on screen, or null when no row
                            // scored it.
                            matchPercent = MatchScoreStore.get(detail.id),
                            // P1-9 (Nov 2026): the similar rail is pending
                            // from the moment the detail paints — the
                            // fetch starts below, after the pre-resolve
                            // and the live fill, so without this the page
                            // would end at Cast with no placeholder
                            // until the fetch raised the flag. The old
                            // titles are cleared with it: a reload never
                            // shows the previous title's rail.
                            similarTitles = emptyList(),
                            similarLoading = true,
                            similarLoadCause = null,
                        )
                    }
                    // Lane B: bind/warm the player FIRST, in
                    // parallel with cast/publish/remembered reads
                    // below — it sat serially after them, so a
                    // fast Play tap still paid service bind.
                    prewarmPlayer()
                    // Remembered-print read races cast/publish
                    // below instead of sitting serially before
                    // the recipe pre-resolve.
                    val rememberedDeferred = viewModelScope.async {
                        runCatching {
                            detail.workRef?.takeIf { it.isNotBlank() }
                                ?.let { ref ->
                                    preferredPrintStore
                                        ?.rememberedPrintFor(ref)
                                }
                        }.getOrNull()
                    }
                    // The catalog answer is ungated; what the viewer may SEE is decided here,
                    // from the entitlement the repository already holds.
                    // Publish first: it builds the layout preresolve reads.
                    publishViewerContent()
                    // Instant-play P1-4 (31 Dec 2026): bundle+mint start
                    // right after paint/publish, before cast/follow/
                    // feedback work. Remembered print is a preference,
                    // never a gate: race it for 300 ms, else rank-fresh;
                    // a late answer still lands for the Play tap itself.
                    rememberedPrint = withTimeoutOrNull(300L) {
                        rememberedDeferred.await()
                    }
                    if (!rememberedDeferred.isCompleted) {
                        val refAtLoad = detail.workRef
                        viewModelScope.launch {
                            rememberedDeferred.await()?.let { late ->
                                if (_uiState.value.post?.workRef == refAtLoad) {
                                    rememberedPrint = late
                                }
                            }
                        }
                    }
                    preresolveTopLink()
                    observeFollowed(detail.workRef)
                    observeTitleFeedback(detail.workRef)
                    prewarmPlayer()
                    preresolveOtherRungs()
                    if (detail.id > 0 && workId >= 0) {
                        resolvedPostId = detail.id
                        observeFavorite()
                    }
                    // Video first (31 Dec 2026): cast photos, auto
                    // download-prepare, live fill and similar are
                    // metadata. They fired at t=0 beside the top
                    // bundle+mint race and competed with the video
                    // the viewer opened. Now they wait for that race
                    // to settle, capped 3s so a dead/slow host never
                    // holds metadata forever. Download tap inside
                    // gate prepares on demand; auto prepare then
                    // sees non-NotStarted and never restarts it.
                    metadataJob?.cancel()
                    val topJob = preresolveJob
                    metadataJob = viewModelScope.launch {
                        withTimeoutOrNull(DETAIL_METADATA_VIDEO_GATE_MS) {
                            topJob?.join()
                            prewarmMint?.deferred?.join()
                        }
                        if (rawDetail !== detail) return@launch
                        loadCastPhotos(detailPeopleNames(detail))
                        if (_uiState.value.downloadPrepare ==
                            DownloadPrepareState.NotStarted
                        ) {
                            prepareDownloadForDetail()
                        }
                        maybeLiveFill(detail)
                        if (detail.id > 0) {
                            syncAccountRepository.adoptWorkRef(detail.id, detail.workRef)
                            loadSimilarTitles(detail.id, detail)
                        } else if (postId > 0) {
                            loadSimilarTitles(postId, detail)
                        } else {
                            similarJob?.cancel()
                            _uiState.update {
                                it.copy(
                                    similarTitles = emptyList(),
                                    similarLoading = false,
                                    similarLoadCause = null,
                                )
                            }
                        }
                    }
                } else {
                    // Server answered "no such title" (hidden/private
                    // by admin, or removed): evict every cached copy
                    // so search/detail stop painting it, and say so
                    // plainly. No spinner, no stale fallback row.
                    catalogRepository.evictTitleCaches(postId, workId)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = "This title is no longer available.",
                            fallbackPost = null,
                            optimisticDetail = null,
                            post = null,
                            layout = null,
                            playPending = false,
                            playStarting = false,
                            downloadPending = false,
                        )
                    }
                }
            } catch (ex: CancellationException) {
                // A cancelled load is not a failed load: rethrow so the
                // coroutine ends cancelled instead of painting an error
                // over a screen the viewer already left.
                throw ex
            } catch (ex: Exception) {
                // 404 = hidden/private/removed by admin: evict cached
                // copies and name it plainly. Other failures keep the
                // list-row fallback (network error is not a removal).
                val gone = (ex as? retrofit2.HttpException)?.code() == 404
                if (gone) catalogRepository.evictTitleCaches(postId, workId)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = if (gone) {
                            "This title is no longer available."
                        } else {
                            friendlyNetworkError(
                                ex,
                                "We couldn't load this title right now. Please check your connection and try again.",
                            )
                        },
                        fallbackPost = if (gone) null
                            else catalogRepository.cachedPost(postId, workId),
                        optimisticDetail = if (gone) null else it.optimisticDetail,
                        post = if (gone) null else it.post,
                        layout = if (gone) null else it.layout,
                        playPending = false,
                        playStarting = false,
                        downloadPending = false,
                    )
                }
            }
        }
    }

    private var similarJob: Job? = null

    /** Video-first metadata gate (see loadDetail); cancelled on reload/play/clear. */
    private var metadataJob: Job? = null

    private fun loadSimilarTitles(seedPostId: Int, current: PostDetail) {
        if (seedPostId <= 0) return
        similarJob?.cancel()
        similarJob = viewModelScope.launch {
            _uiState.update { it.copy(similarLoading = true, similarLoadCause = null) }
            // Diagnostics overhaul (2026-11-29): a failed rail used to
            // swallow its exception into an empty list, so the page
            // silently showed no rail — the exact silent-empty the
            // retest caught on /api/v1/related. The cause is kept now:
            // a genuinely empty page still shows no rail, but a failed
            // one says why and offers a retry.
            var loadCause: String? = null
            val items = try {
                // Frame-audit S1 (29 Nov 2026): the rail times out after
                // 8 s — the skeleton used to hang on OkHttp's 15 s read
                // timeout, and a hung rail reads as a broken page. A
                // timeout lands on the error + Retry path, never a
                // forever-skeleton. (TimeoutCancellationException must be
                // caught before CancellationException: it IS one.)
                val resp = withTimeout(25_000) { // Revyl 3424: above server 10s deadline
                    catalogRepository.getRelated(workId = seedPostId, page = 1, limit = 12)
                }
                // MX #7 — Kids Lock: similar titles pass the same rule —
                // a related row is still a row on the screen.
                val filtered = filterSimilarTitles(resp.results, current)
                if (_uiState.value.kidsMode) filtered.filter { KidsLock.isKidAppropriate(it) } else filtered
            } catch (ex: TimeoutCancellationException) {
                loadCause = "Similar titles took too long — try again"
                emptyList()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                loadCause = apiFailureCause(ex, null, 0L)
                    ?: "couldn't load similar titles"
                emptyList()
            }
            Log.w("DetailSimilar", "seed=" + seedPostId + " cause=" + loadCause + " items=" + items.size)
            _uiState.update {                it.copy(                    similarTitles = items,
                    similarLoading = false,
                    similarLoadCause = loadCause,
                )
            }
            // Chunk 2 (2026-11-29, D-GAP-1 + D-GAP-4): the rail failure
            // is recorded per post with its cause — a failed rail used
            // to be UI-only, so a post whose rail never loads was
            // invisible in diagnostics. The cause lives in diagnostics
            // only now (DT-4, Dec 2026): the screen shows plain words,
            // never the raw cause. Only on a transition (see
            // [postHealthRecordKey]): a retry that fails the same way
            // is the same failure, not a new one. A successful load
            // clears the key, so a LATER failure with the same cause
            // records again. The post itself is fine — its supporting
            // load is what failed — so this is a rail failure, not a
            // dead end.
            if (loadCause == null) lastRecordedRailKey = null
            postHealthRecordKey(seedPostId, loadCause, lastRecordedRailKey)?.let { key ->
                lastRecordedRailKey = key
                DiagnosticsBus.recordPostHealth(
                    postId = seedPostId.toString(),
                    title = current.title,
                    outcome = PostHealthOutcome.RAIL_FAILED,
                    cause = loadCause,
                )
            }
            // App-speed (Nov 2026): warm the first similar titles'
            // details into the repository's memory cache, so tapping one
            // opens instantly. Gated on the same metered rule as poster
            // prefetch — no prefetch on a metered connection the viewer
            // never granted. Fire-and-forget on its own job: a slow or
            // failed prefetch must never hold the screen or the list, and
            // prefetchDetailFor never throws, so this cannot fail the load.
            // Instant-play P0-1: own bundle+mint+seed first. The
            // fixed 1.5 s delay let 6 details/3 mints compete with
            // this title's mint/seed while the viewer decided to
            // tap Play. Cap keeps a hung mint from starving the rail.
            var ownReady = false
            var capElapsed = false
            if (items.isNotEmpty()) {
                val settled = withTimeoutOrNull(DETAIL_SIMILAR_OWN_READY_CAP_MS) {
                    preresolveJob?.join()
                    try {
                        prewarmMint?.deferred?.await()
                    } catch (cancelled: CancellationException) {
                        if (!currentCoroutineContext().isActive) throw cancelled
                    } catch (_: Exception) {
                        // All-failed mint is settled, not a rail error.
                    }
                    previewSeedGate.join()
                    true
                }
                ownReady = settled == true
                capElapsed = settled == null
            }
            if (items.isNotEmpty() && detailSimilarQueueAllowed(
                    ownReady = ownReady,
                    capElapsed = capElapsed,
                    playStarting = _uiState.value.playStarting,
                    playbackActive = com.raddstream.app.data.probe
                        .ProbePlaybackGate.isPlaybackActive,
                )
            ) {
                // Predictive queue (24 Dec follow-up): More-Like
                // visible+neighbours queue detail+mint bounded
                // (queue plan caps by network; mobile small
                // seed, saver narrower), batch-shelf first.
                // Old path: serial detail for 2, mint for top 1
                // only, and a metered gate that blocked the
                // default mobile viewer. Own-readiness gate above
                // replaced the fixed delay; busy play/download
                // gates inside the starter.
                mintWarmStarter?.queueWarmPosts(
                    // Owner 22:35: guess the next tap — a Part 2 /
                    // sequel in the similar rail warms first.
                    posts = items.sortedByDescending { item ->
                        val name = (item.cleanTitle ?: item.title).lowercase()
                        if (Regex("(?i)\\b(part|chapter)\\s*(2|ii)\\b|\\b2\\s*$").containsMatchIn(name)) 1 else 0
                    },
                    source = MintWarmSource.SIMILAR,
                    totalTitles = 6,
                    mintTitles = 3,
                    initialDelayMs = 0L,
                    batchPosts = items,
                )
            }
        }
    }

    /**
     * Diagnostics overhaul (2026-11-29): re-ask the similar rail after
     * its load failed — the rail's own retry, not a whole-page reload.
     * A no-op when no detail is on screen: there is nothing to ask
     * about, and a reload would have no seed id.
     */
    fun retrySimilarTitles() {
        val current = _uiState.value.post ?: return
        val seed = current.id.takeIf { it > 0 } ?: postId.takeIf { it > 0 } ?: return
        loadSimilarTitles(seed, current)
    }

    fun toggleFavorite() {
        DiagnosticsBus.recordScreenAction(
            "detail", "my-list-toggle",
            "wasFavorite=${_uiState.value.isFavorite}",
        )
        val currentPost = _uiState.value.post ?: return
        // Phase 7 (M1): a v2 detail whose work_ref bridge found no v1 post
        // carries id 0 — toggling it would write a junk Room row under 0.
        // The title is still viewable; only saving is refused, honestly.
        if (currentPost.id <= 0) {
            _uiState.update { it.copy(actionMessage = "Could not save this title right now.") }
            return
        }
        val wasFavorite = _uiState.value.isFavorite
        viewModelScope.launch {
            val isNowFav = favoritesRepository.toggleFavorite(currentPost)
            _uiState.update {
                it.copy(
                    isFavorite = isNowFav,
                    actionMessage = when {
                        isNowFav -> "Added to My List"
                        wasFavorite -> "Removed from My List"
                        else -> "Free My List is full. Premium removes the limit."
                    },
                )
            }
        }
    }

    /**
     * Phase 7 (D1): "Start over" — forget where viewing stopped for the scope
     * the Resume button would play. The server row goes first (the
     * `removeProgress` endpoint the app defined but never called), then the
     * local rows; the resume state clears either way, so a refused server
     * delete can only bring the row back on the next sync, never by keeping
     * a button the viewer just removed.
     */
    fun removeProgress() {
        val detail = _uiState.value.post ?: return
        val ref = detail.workRef?.takeIf { it.isNotBlank() } ?: return
        val resume = _uiState.value.resume
        val season = resume?.season ?: 0
        val episode = resume?.episode ?: 0
        viewModelScope.launch {
            runCatching { syncAccountRepository.removeProgress(workRef = ref, season = season, episode = episode) }
            runCatching { watchHistoryDao.remove(ref, season, episode) }
            runCatching { syncedProgressDao.remove(ref, season, episode) }
            _uiState.update {
                it.copy(
                    resume = null,
                    resumePlayable = false,
                    actionMessage = "Removed from Continue Watching",
                )
            }
        }
    }

    fun clearActionMessage(expectedMessage: String? = null) {
        // Toast fix: the toast that just finished may only clear its own
        // message — if a newer message replaced it meanwhile, that newer
        // toast owns the state and must not be wiped by the old one.
        if (expectedMessage != null && _uiState.value.actionMessage != expectedMessage) return
        // 2-button detail (Nov 2026): the snackbar going away also ends
        // the "Starting…" guard and drops its action — a new Play tap
        // after a failure must work, and a stale action must not linger.
        _uiState.update {
            it.copy(
                actionMessage = null,
                playStarting = false,
                playProgress = null,
                playStage = null,
                snackbarActionLabel = null,
                snackbarAction = null,
                snackbarMessage = null,
            )
        }
    }

    /** A rung this app cannot present is downloaded, and the row says so — no hidden failure. */
    fun keepRung(option: QualityOption, season: Int? = null, episode: Int? = null) {
        if (futurePlayBlocked()) return
        // MX #7 — Kids Lock: downloads are a locked surface — a kid taps
        // nothing that starts a file landing on the device.
        if (_uiState.value.kidsMode) {
            _uiState.update { it.copy(actionMessage = "Downloads are locked in Kids Mode.") }
            return
        }
        if (isLocked(option)) {
            _uiState.update { it.copy(actionMessage = VipQualityGate.lockedMessage(freeQualityCap)) }
            return
        }
        if (option.isProviderPage) {
            _uiState.update { it.copy(actionMessage = PAGE_NOT_A_FILE) }
            return
        }
        downloadPreflight(option).reason?.let { reason ->
            _uiState.update { it.copy(actionMessage = reason) }
            return
        }
        // Vidrock_dl 31 Dec: a plan-less download option must
        // recover the staged play plan for this handle (band +
        // protocol too) before enqueue — a plan-less keep row
        // fetches our stream door and 409s forever (see
        // withRecoveredDownloadPlan).
        val rung = option.withRecoveredDownloadPlan(
            PlayerSessionStore.Instance.peekRecipePlan(option.streamId)
                ?: option.backupHandles.firstNotNullOfOrNull {
                    PlayerSessionStore.Instance.peekRecipePlan(it)
                },
        )
        // Launch fix (13 Dec 2026): a DOWNLOAD quality pick must not
        // write the shared selectedBand — it renamed the Play button
        // ("Play · 720p") and re-pointed the next Play tap at the
        // download's band. The keep carries its own band below.
        keep(
            handle = rung.effectiveHandle,
            printLabel = rung.title,
            // 1-21: the rung's runner-ups, so a playlist winner can be
            // substituted with the first runner-up that resolves to a file.
            backupHandles = rung.backupHandles,
            // Verified-only downloads (Dec 2026): the prepare answer's
            // own filename rides along, so the file lands under the name
            // the server verified instead of a rebuilt one.
            fileName = rung.fileName,
            // 7 Dec 2026 (flaky failed-load retry, Defect C): the picked
            // band — a same-quality failover substitution is acceptable
            // against it.
            band = rung.band,
            // Reuse-proven-play-link (Dec 2026): the rung's known facts
            // from prepare, so a tap on the rung the viewer is already
            // streaming skips both metadata asks.
            playingFacts = PlayingRungFacts(
                sizeBytes = rung.sizeBytes,
                decrypt = rung.decrypt,
            ),
            scope = downloadScope(season, episode),
            sizeBytes = rung.sizeBytes,
            recipePlan = rung.recipePlan,
            protocol = optionProtocol(rung),
            httpHeaders = rung.headers,
            copyId = rung.copyId,
            recipeId = rung.recipeId,
            metadataOption = rung,
        )
    }

    /**
     * The tier a rung requires: VIP when the operator's gate reserves its band,
     * Standard otherwise. A property of the stream and the operator's policy,
     * never of the viewer — a VIP viewer reads "VIP" on the 1080p row they can
     * play, and a free viewer never sees that row at all (the gate removed it
     * and the hero's included pill says where it went). With the gate off, every rung is
     * Standard because nothing requires VIP.
     */
    fun tierLabelFor(option: QualityOption): String =
        if (qualityGateEnabled &&
            (VipQualityGate.isPremiumBand(option.band, freeQualityCap) ||
                VipQualityGate.isPremiumLabel(option.title, freeQualityCap))
        ) "VIP" else "Standard"

    /** A premium rung the current viewer may not take, decided from the same gate the UI uses. */
    internal fun isLocked(option: QualityOption): Boolean =
        !VipQualityGate.allowsBand(option.band, premiumAccess, freeQualityCap) ||
            (!premiumAccess && VipQualityGate.isPremiumLabel(option.title, freeQualityCap))

    /**
     * Keep one rung for offline playback, by OUR opaque handle.
     *
     * Which system owns the copy depends on what it is: a single file goes to the
     * device download (a public file in Movies/RaddStream); a segmented playlist
     * goes to the keep engine, which fetches the segments and plays them back
     * offline in-app. A page is neither and is refused before either is asked.
     *
     * 3 Dec 2026 (inventory 1-21): when the primary descriptor is a playlist
     * but the rung has runner-ups ([backupHandles]), the first runner-up that
     * resolves to a real file is substituted — the download then lands in
     * MediaStore as a device file instead of app-private HLS segments the
     * Local library never sees and the player cannot open. When no runner-up
     * names a file, the keep engine is the unchanged fallback (genuine
     * HLS-only). The substitution decision is the pure [chooseKeepDownload];
     * this function only resolves the handles for it.
     *
     * Every branch answers out loud: an accepted download routes to the Downloads
     * screen where its row is already moving; a legacy device learns it must grant
     * storage first, because a button that quietly does nothing is worse than one
     * that says no. The address handed to either system is our own redirector —
     * the server verified the handle, and the upstream location never enters this app.
     */
    private fun keep(
        handle: String,
        printLabel: String,
        backupHandles: List<String> = emptyList(),
        // Verified-only downloads (Dec 2026): the prepare answer's own
        // filename for this copy — verbatim, never rebuilt. Null for a
        // keep that did not come from a prepare answer.
        fileName: String? = null,
        // 7 Dec 2026 (flaky failed-load retry, Defect C): the picked
        // band ("720p") — a same-quality failover substitution is only
        // acceptable against it. Null when the caller never named one
        // (season/series keeps, the last-download retry): the strict
        // 1-2 rule stands there.
        band: String? = null,
        // Reuse-proven-play-link (Dec 2026): the rung's known facts
        // from prepare (size + decrypt). Only a caller that knows them
        // may take the playing-handle fast path below; every other
        // caller passes null and pays the metadata ask as before.
        playingFacts: PlayingRungFacts? = null,
        scope: DownloadScope = downloadScope(),
        // 3714: the rung's known size, for the tap-time preparing row.
        sizeBytes: Long? = null,
        recipePlan: RecipePlan? = null,
        protocol: String? = null,
        httpHeaders: Map<String, String> = emptyMap(),
        copyId: Long? = null,
        recipeId: String? = null,
        // 27 Dec: rung track truth for the metadata snapshot;
        // single keep used to pass option=null and lose it.
        metadataOption: QualityOption? = null,
        coverageJson: String? = null,
    ) {
        // Unknown band truth: unknown/standard is no band, never a
        // wanted height 0 that refuses every substituted copy.
        val band = com.raddstream.app.data.QualityCategory.wireQualityOrNull(band)
        val handle = run { handle.ifBlank {
            if (recipePlan?.recipes?.isNotEmpty() == true) {
                "recipe-" + (copyId?.toString() ?: recipeId ?: band ?: "copy")
            } else {
                ""
            }
        } }
        lastDownload = handle to printLabel
        // A download owns the bandwidth: stop mint-warm speculation.
        MintWarmStore.cancelInFlight(reason = "download")
        previewSeedGate.cancel()
        mintWarmStarter?.cancelAllQueues()
        if (!downloadsEnabled) {
            lastDownload = null
            _uiState.update { it.copy(actionMessage = "Downloads are switched off right now.") }
            return
        }
        if (handle.isBlank()) {
            _uiState.update { it.copy(actionMessage = "Nothing to download on this rung yet.") }
            return
        }
        // Optional rewarded gate, fail-open and never awaited.
        downloadAd { rewardedDownloadGate() }
        // Session 123: the Wi-Fi-only gate, at the tap — the same gate
        // `keepPrint` already honours. The dialog must not offer a download
        // the switch forbids, and the viewer must hear why now, not after
        // confirming a size for a file that will never start.
        // Data Saver mode (Dec 2026): Wi-Fi preference — this gate no
        // longer refuses here. The target (HLS engine vs device file) is
        // only known after the metadata ask below, and the two targets
        // differ: a device-file keep proceeds and the download service
        // defers it to Wi-Fi, while an HLS keep still refuses. So the
        // gate lives in startKeep, target-aware, and this tap proceeds
        // to the ask.
        val workTitle = downloadWorkTitle(_uiState.value.post)
        // 3714: the visible row FIRST, before any resolve — Downloads
        // shows this attempt from the tap, and every exit below
        // adopts, removes, or fails this same row. A duplicate row
        // already covering the tap answers null (it is the visible
        // one); a ledger failure must never crash the tap.
        val metadataSnapshot = downloadMetadataSnapshot(
            _uiState.value.post, metadataOption,
            scope.season.takeIf { it > 0 }, scope.episode.takeIf { it > 0 },
        )
        // Partial packed identity Detail knows (type/season/range,
        // calibration needed, NO invented offsets). Caller truth
        // wins; else the layout print carrying this handle, only
        // when unambiguous.
        val coverageJson = coverageJson ?: packedCoverageJsonFor(handle, scope)
        val preparingId = runCatching {
            deviceDownloads.beginPreparingDownload(
                handle = handle,
                title = workTitle,
                printLabel = printLabel,
                posterUrl = _uiState.value.post?.posterUrl,
                backupHandles = backupHandles,
                fileName = fileName,
                band = band,
                sizeBytes = sizeBytes ?: playingFacts?.sizeBytes,
                scope = scope,
                copyId = copyId,
                recipeId = recipeId,
                recipePlan = recipePlan,
                protocol = protocol,
                metadata = metadataSnapshot,
                selectedAudioLanguage = effectiveDetailAudioPick(),
                selectedSubtitleLanguage = selectedSubtitlePick(),
                coverageJson = coverageJson,
            )
        }.getOrNull()
        // 3669: the sheet closes on tap; say something at once while
        // the metadata ask runs, never a silent gap that reads dead.
        _uiState.update {
            it.copy(
                actionMessage = "Preparing download…",
                snackbarMessage = null,
                snackbarActionLabel = null,
                snackbarAction = null,
            )
        }
        // 3714: app scope, not viewModelScope — leaving Detail to
        // check Downloads must not cancel the download being checked.
        keepScope.launch {
          try {
            // One metadata ask decides which download system owns this copy. A failed
            // ask falls through to the device path, which refuses with the same words it
            // always used — no new failure shape for a server that cannot answer.
            // 2-button detail (Nov 2026): the sheet row IS the confirmation —
            // there is no second dialog, so the download starts here.
            // 1-21: a failed ask is never silent — the viewer hears it now, even if
            // the device-file path's own refusal is lost on the way.
            // Reuse-proven-play-link (Dec 2026): the viewer is already
            // streaming this rung — the player IS the proof. Zero
            // metadata asks: the choice rides the player's own
            // descriptor into startKeep, and the server still verifies
            // at download-press time, so verified-only holds. A null
            // choice falls through to the resolve below, as before.
            // Recipe-first HLS: server protocol is truth. Do NOT resolve the
            // handle through the server redirector (sample has no such
            // download route; minted URLs are phone-IP-bound). Route by
            // protocol to EngineHls/HlsFile and phone-mint at start/resume.
            val recipeProtocol = protocol?.trim()?.lowercase()
                ?: recipePlan?.protocol?.trim()?.lowercase()
                ?: recipePlan?.recommendedRecipe()?.protocol?.trim()?.lowercase()
            if (recipePlan != null && recipeProtocol == "progressive") {
                // Stranger Things S1E1: server protocol is truth.
                // A progressive recipe must never resolve through
                // the server descriptor (kind=playlist + mp4 mime
                // routed it to HLS and first download refused).
                startKeep(
                    PendingKeep(
                        handle = handle,
                        printLabel = printLabel,
                        title = workTitle,
                        sizeBytes = sizeBytes ?: playingFacts?.sizeBytes,
                        resumable = true,
                        target = KeepTarget.DeviceFile,
                        posterUrl = _uiState.value.post?.posterUrl,
                        backupHandles = emptyList(),
                        fileName = fileName,
                        band = band,
                        scope = scope,
                        meta = null,
                        httpHeaders = httpHeaders.ifEmpty {
                            recipePlan.recommendedRecipe()?.headers.orEmpty()
                        },
                        preparingId = preparingId,
                        recipePlan = recipePlan,
                        protocol = recipeProtocol,
                        copyId = copyId,
                        recipeId = recipeId,
                        metadata = metadataSnapshot,
                        coverageJson = coverageJson,
                    ),
                )
                return@launch
            }
            if (recipePlan != null && com.raddstream.app.network.models.WireRecipe.normalizeProtocol(recipeProtocol) == "hls") {
                startKeep(
                    PendingKeep(
                        handle = handle,
                        printLabel = printLabel,
                        title = workTitle,
                        // One-tap same copy: carry the rung size the
                        // viewer saw (batch keep already does). Null
                        // here made every recipe-HLS row total=0, so
                        // Downloads showed no honest size and no ETA
                        // even when prepare/ladder knew the size.
                        sizeBytes = sizeBytes ?: playingFacts?.sizeBytes,
                        resumable = true,
                        // Same copy Play=Download lands as a real
                        // device file (segment merge), exactly like
                        // enqueue()/batch — not the in-app engine
                        // whose mint raced a different copy and
                        // dropped copyId/recipeId/size on the floor.
                        target = KeepTarget.HlsFile,
                        posterUrl = _uiState.value.post?.posterUrl,
                        backupHandles = emptyList(),
                        fileName = fileName,
                        band = band,
                        scope = scope,
                        meta = null,
                        httpHeaders = httpHeaders.ifEmpty {
                            recipePlan.recommendedRecipe()?.headers.orEmpty()
                        },
                        preparingId = preparingId,
                        recipePlan = recipePlan,
                        protocol = recipeProtocol,
                        copyId = copyId,
                        recipeId = recipeId,
                        metadata = metadataSnapshot,
                        coverageJson = coverageJson,
                    ),
                )
                return@launch
            }
            val playingPlayback = PlayerSessionStore.Instance.activeRendition()?.playback
            val playingChoice = playingKeepChoice(
                handle,
                playingPlayback,
                playingFacts,
                backupHandles,
            )
            if (playingChoice != null) {
                startKeep(
                    PendingKeep(
                        handle = playingChoice.handle,
                        printLabel = printLabel,
                        title = workTitle,
                        sizeBytes = playingChoice.sizeBytes,
                        resumable = playingChoice.resumable,
                        target = playingChoice.target,
                        posterUrl = _uiState.value.post?.posterUrl,
                        backupHandles = playingChoice.remainingBackups,
                        fileName = fileName,
                        band = band,
                        scope = scope,
                        meta = playingChoice.meta,
                        // HLS-to-file (9 Dec 2026): the playing rung's own per-stream
                        // headers ride into the file download — the fix #1 seam, fed
                        // from PlaybackInfo.httpHeaders, the same source #1 wires.
                        httpHeaders = playingPlayback?.httpHeaders ?: emptyMap(),
                        preparingId = preparingId,
                        recipePlan = recipePlan?.takeIf { playingChoice.handle == handle },
                        protocol = protocol?.takeIf { playingChoice.handle == handle },
                        copyId = copyId?.takeIf { playingChoice.handle == handle },
                        recipeId = recipeId?.takeIf { playingChoice.handle == handle },
                        metadata = metadataSnapshot,
                        coverageJson = coverageJson
                            ?.takeIf { playingChoice.handle == handle },
                    ),
                )
                return@launch
            }
            val choice = resolveKeepChoice(handle, backupHandles, band = band)
            if (choice.exactBandRefused) {
                // Exact download: say it plainly, start nothing. The
                // viewer picked one quality; a different one is not
                // a download they asked for, however verified it is.
                lastDownload = null
                deviceDownloads.markPreparingFailed(
                    preparingId,
                    "That quality isn't available anymore — pick a quality and try again.",
                )
                _uiState.update {
                    it.copy(
                        actionMessage = "That quality isn't available anymore — " +
                            "not downloading a different quality. Pick a quality and try again.",
                    )
                }
                return@launch
            }
            if (choice.primaryResolveFailed) {
                _uiState.update { it.copy(actionMessage = "Couldn't connect just now — try again.") }
            }
            if (choice.handle != handle) {
                // A file runner-up was substituted for the playlist primary:
                // the retry and the banner track the handle that actually lands.
                lastDownload = choice.handle to printLabel
            }
            startKeep(
                PendingKeep(
                    handle = choice.handle,
                    printLabel = printLabel,
                    title = workTitle,
                    sizeBytes = choice.sizeBytes
                        ?: sizeBytes?.takeIf { choice.handle == handle },
                    resumable = choice.resumable,
                    target = choice.target,
                    // D10: the detail post's own poster rides along, so the
                    // device-file row paints real art.
                    posterUrl = _uiState.value.post?.posterUrl,
                    backupHandles = choice.remainingBackups,
                    // Verified-only downloads (Dec 2026): the name belongs
                    // to the handle prepare verified. A substituted file
                    // (a playlist primary swapped for a file runner-up)
                    // is a different file, so it must not wear the
                    // primary's name — it falls back to the derived one.
                    fileName = if (choice.handle == handle) fileName else null,
                    band = band,
                    scope = scope,
                    // Reuse-proven-play-link (Dec 2026): the descriptor
                    // the resolve above already fetched rides into the
                    // enqueue, so the tap costs one metadata ask total
                    // instead of two.
                    meta = choice.meta,
                    preparingId = preparingId,
                    recipePlan = recipePlan?.takeIf { choice.handle == handle },
                    protocol = protocol?.takeIf { choice.handle == handle },
                    // Substituted runner-up is a different copy: drop identity.
                    copyId = copyId?.takeIf { choice.handle == handle },
                    recipeId = recipeId?.takeIf { choice.handle == handle },
                    metadata = metadataSnapshot,
                    // Substituted runner-up: coverage clears unless
                    // it is the same handle/copy.
                    coverageJson = coverageJson
                        ?.takeIf { choice.handle == handle },
                ),
            )
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Exception) {
            deviceDownloads.markPreparingFailed(
                preparingId,
                "Couldn't start this download — try again.",
            )
            _uiState.update {
                it.copy(actionMessage = "Couldn't start this download — try again.")
            }
          }
        }
    }

    /**
     * Resolve the download choice for one tap: the primary descriptor, plus
     * the runner-ups when the primary is a playlist. Backups resolve one at
     * a time and stop at the first file — a playlist primary never pays for
     * resolves it will not use. The decision itself is the pure
     * [chooseKeepDownload]; this function only fetches the descriptors.
     */
    private suspend fun resolveKeepChoice(
        handle: String,
        backupHandles: List<String>,
        /** The picked band ("720p"), or null when the caller never named one — null keeps the strict 1-2 rule. */
        band: String? = null,
    ): KeepDownloadChoice {
        // 3714: ceilings on every ask. The shared client's read
        // timeout is 15 s, but connect+read per handle and up to six
        // sequential runner-ups could hold "Preparing download…"
        // for minutes with no row (the Ramparts flaw). The primary
        // gets 30 s; a runner-up is only an optimisation (resumable/
        // file preference), so 10 s and it is skipped.
        val primaryMeta = withTimeoutOrNull(KEEP_PRIMARY_RESOLVE_TIMEOUT_MS) {
            runCatching { catalogRepository.resolveStream(handle) }.getOrNull()
        }
        val primaryTarget = if (primaryMeta != null && primaryMeta.success) {
            keepTargetFor(primaryMeta.mimeType, primaryMeta.kind, primaryMeta.fileSizeBytes)
        } else {
            KeepTarget.DeviceFile
        }
        // b3753: runner-ups resolve in PARALLEL (ordered results), so
        // Preparing is bounded by one 10s ceiling, not six in series.
        suspend fun resolveBackupsParallel(handles: List<String>): List<Pair<String, StreamResponse?>> =
            coroutineScope {
                handles.map { backup ->
                    async {
                        backup to withTimeoutOrNull(KEEP_BACKUP_RESOLVE_TIMEOUT_MS) {
                            runCatching { catalogRepository.resolveStream(backup) }.getOrNull()
                        }
                    }
                }.awaitAll()
            }
        // Exact download: a primary that substituted another quality
        // never stands, resumable or not — resolve the runner-ups
        // for one at the picked quality before refusing.
        if (primaryMeta != null && primaryMeta.success &&
            !primaryMeta.substitutionAcceptableFor(handle, band)
        ) {
            val tried = resolveBackupsParallel(backupHandles.take(MAX_KEEP_RESUMABLE_RESOLVES))
            val choice = chooseKeepDownload(handle, primaryMeta, tried, band = band)
            val winnerIndex = backupHandles.indexOf(choice.handle)
            return if (winnerIndex >= 0) choice.copy(remainingBackups = backupHandles.drop(winnerIndex + 1)) else choice
        }
        if (primaryTarget != KeepTarget.EngineHls) {
            // A resumable file primary stands: every runner-up rides along,
            // untried, for the device-file path's retry failover (the batch
            // path passed them to enqueue before 1-21, and still does).
            if (primaryMeta?.resumable == true || backupHandles.isEmpty()) {
                return chooseKeepDownload(handle, primaryMeta, backupHandles.map { it to null }, band = band)
            }
            // 7 Dec 2026 (build 2817): a non-resumable file primary does not
            // stand unchallenged — resolve the runner-ups (bounded, as the
            // playlist branch does) so a resumable one can win the download.
            // The first resumable runner-up wins; the runner-ups after it
            // ride along, then the non-resumable primary as the last resort.
            // Lane 3: the bound here is MAX_KEEP_RESUMABLE_RESOLVES (6),
            // not the playlist bound (3) — the first resumable 720p
            // runner-up for Toy Story 5 sits at backup index 5.
            val tried = resolveBackupsParallel(backupHandles.take(MAX_KEEP_RESUMABLE_RESOLVES))
            val choice = chooseKeepDownload(handle, primaryMeta, tried, band = band)
            if (choice.target == KeepTarget.DeviceFile && choice.handle != handle) {
                val winnerIndex = backupHandles.indexOf(choice.handle)
                return choice.copy(remainingBackups = backupHandles.drop(winnerIndex + 1) + handle)
            }
            return chooseKeepDownload(handle, primaryMeta, backupHandles.map { it to null }, band = band)
        }
        if (backupHandles.isEmpty()) {
            return chooseKeepDownload(handle, primaryMeta, emptyList(), band = band)
        }
        val tried = resolveBackupsParallel(backupHandles.take(MAX_KEEP_BACKUP_RESOLVES))
        val choice = chooseKeepDownload(handle, primaryMeta, tried, band = band)
        if (choice.target == KeepTarget.DeviceFile) {
            val winnerIndex = backupHandles.indexOf(choice.handle)
            if (winnerIndex >= 0) return choice.copy(remainingBackups = backupHandles.drop(winnerIndex + 1))
        }
        return choice
    }

    /**
     * 2-button detail (Nov 2026): start the download a sheet row chose.
     * The device-file path checks free space first (the engine path
     * already checks its own storage): the size plus a 500 MB floor must
     * fit, or the viewer hears the real numbers and gets a "Free space"
     * button to the Downloads screen instead of a download that dies
     * halfway. Nothing auto-navigates away from detail — the snackbar
     * offers "See downloads" instead.
     */
    private fun startKeep(pending: PendingKeep) {
        // Session tie for the landed row (see
        // sessionDownloadHandles): the engine-keep path never
        // arms the banner, so record the handle here for both.
        if (pending.handle.isNotBlank()) sessionDownloadHandles += pending.handle
        // Session 123: the gate again, at start time — the Wi-Fi state can
        // change while the metadata ask is in flight, and the start is the
        // moment the bytes would actually begin.
        // Data Saver mode (Dec 2026): Wi-Fi preference — the gate is now
        // target-aware. An HLS keep (engine) still refuses on mobile data
        // (the engine has no deferral — it would fetch the bytes now). A
        // device-file keep proceeds: the download service defers it to
        // Wi-Fi, so the viewer hears "will download on Wi-Fi" and the
        // row waits in Downloads instead of refusing.
        if (DataSaver.wifiOnlyBlocks(wifiOnlyDownloads, onWifi)) {
            if (pending.target == KeepTarget.EngineHls) {
                deviceDownloads.markPreparingFailed(
                    pending.preparingId,
                    "Wi-Fi only is on — connect to Wi-Fi and retry.",
                )
                _uiState.update {
                    it.copy(actionMessage = "Wi-Fi only is on — connect to Wi-Fi to download this title. You can change it in Settings.")
                }
                return
            }
            _uiState.update {
                it.copy(actionMessage = "Will download when you're on Wi-Fi. Tap it in Downloads to download now.")
            }
        }
        // 3714: app scope (leaving Detail must not cancel the
        // enqueue) and a handler — this launch had no try/catch, so
        // an enqueue throw was an uncaught crash with no row at all.
        keepScope.launch(
            CoroutineExceptionHandler { _, error ->
                if (error !is CancellationException) {
                    deviceDownloads.markPreparingFailed(
                        pending.preparingId,
                        "Couldn't start this download — try again.",
                    )
                    _uiState.update {
                        it.copy(actionMessage = "Couldn't start this download — try again.")
                    }
                }
            },
        ) {
            if (pending.target == KeepTarget.EngineHls) {
                val started = keepViaEngine(pending.handle, pending.printLabel, pending.title, pending.sizeBytes, pending.resumable, scope = pending.scope, recipePlan = pending.recipePlan, band = pending.band, copyId = pending.copyId, recipeId = pending.recipeId)
                // 3714: the engine's own keep row is the visible row
                // now; on failure the preparing row becomes the
                // visible FAILED row instead of vanishing.
                if (started) {
                    downloadAd { onDownloadStarted() }
                    deviceDownloads.removePreparingDownload(pending.preparingId)
                } else {
                    deviceDownloads.markPreparingFailed(
                        pending.preparingId,
                        "Couldn't start this download — try again.",
                    )
                }
                return@launch
            }
            // HLS-to-file (9 Dec 2026): a playlist names no size — the ~1 KB manifest size
            // would misname the "needs" figure — so the floor-only check runs (null size),
            // the same rule the repository's own enqueue applies.
            when (val room = deviceFileRoom(if (pending.target == KeepTarget.HlsFile) null else pending.sizeBytes, sizeExact = false)) {
                is FreeSpaceVerdict.NotEnough -> {
                    lastDownload = null
                    deviceDownloads.markPreparingFailed(
                        pending.preparingId,
                        notEnoughSpaceMessage(room.neededBytes, room.freeBytes),
                    )
                    _uiState.update {
                        it.copy(
                            actionMessage = notEnoughSpaceMessage(room.neededBytes, room.freeBytes),
                            snackbarMessage = notEnoughSpaceMessage(room.neededBytes, room.freeBytes),
                            snackbarActionLabel = "Free space",
                            snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                        )
                    }
                    return@launch
                }
                is FreeSpaceVerdict.Ok -> Unit
            }
            // Smart downloader (8 Dec 2026): say honestly what this download
            // will reuse — the service adopts the bytes itself, this query
            // is only for the message. A mismatch is not a refusal: the
            // download still runs, from zero, and the viewer hears why.
            // A failed ask says nothing (the download proceeds as before).
            val reuseDecision = runCatching {
                adoption.decide(pending.handle, pending.printLabel)
            }.getOrNull()
            // D10: the pending keep carries the detail post's poster, so
            // the device-file row paints real art. The runner-ups ride
            // along too (1-21): a retry after a transport stall fails over
            // to the next copy for this quality instead of re-trying the
            // same stalled one.
            // HLS-to-file (9 Dec 2026): the same keep, on the HLS-file path — a real
            // public file instead of an engine keep. The outcome handling below is
            // shared: the banner, the reuse message, the permission and refusal
            // answers are the same for both device-file paths.
            val outcome = if (pending.target == KeepTarget.HlsFile) {
                deviceDownloads.enqueueHlsFile(
                    pending.handle,
                    pending.title,
                    pending.printLabel,
                    pending.posterUrl,
                    // Verified-only downloads (Dec 2026): the prepare
                    // answer's own filename, verbatim.
                    fileName = pending.fileName,
                    // 7 Dec 2026 (flaky failed-load retry, Defect C): the
                    // picked band — a same-quality failover substitution is
                    // acceptable against it.
                    band = pending.band,
                    // HLS-to-file (9 Dec 2026): the playing rung's own per-stream
                    // headers — the fix #1 seam, fed from PlaybackInfo.httpHeaders.
                    headers = pending.httpHeaders,
                    // Reuse-proven-play-link (Dec 2026): the descriptor the
                    // keep already fetched (or the player's own, for the
                    // handle it streams now) — the enqueue reuses it instead
                    // of asking again.
                    resolvedMeta = pending.meta,
                    scope = pending.scope,
                    preparingId = pending.preparingId,
                    recipePlan = pending.recipePlan,
                    copyId = pending.copyId,
                    recipeId = pending.recipeId,
                    sizeBytes = pending.sizeBytes,
                    metadata = pending.metadata,
                    selectedAudioLanguage = effectiveDetailAudioPick(),
                    selectedSubtitleLanguage = selectedSubtitlePick(),
                    coverageJson = pending.coverageJson,
                )
            } else {
                deviceDownloads.enqueue(
                    pending.handle,
                    pending.title,
                    pending.printLabel,
                    pending.posterUrl,
                    pending.backupHandles,
                    // Verified-only downloads (Dec 2026): the prepare
                    // answer's own filename, verbatim.
                    fileName = pending.fileName,
                    // 7 Dec 2026 (flaky failed-load retry, Defect C): the
                    // picked band — a same-quality failover substitution is
                    // acceptable against it.
                    band = pending.band,
                    resolvedMeta = pending.meta,
                    scope = pending.scope,
                    preparingId = pending.preparingId,
                    // 3849: recipe Save must carry recipe+protocol (batch
                    // already did) — without it Save re-minted via
                    // redirector, different handle, Keep bytes unreusable.
                    recipePlan = pending.recipePlan,
                    protocol = pending.protocol,
                    copyId = pending.copyId,
                    recipeId = pending.recipeId,
                    sizeBytes = pending.sizeBytes,
                    metadata = pending.metadata,
                    selectedAudioLanguage = effectiveDetailAudioPick(),
                    selectedSubtitleLanguage = selectedSubtitlePick(),
                    coverageJson = pending.coverageJson,
                )
            }
            when (outcome) {
                is DeviceDownloadResult.Enqueued -> {
                    lastDownload = null
                    when (val decision = reuseDecision) {
                        is ReuseDecision.Reuse -> {
                            val total = decision.totalBytes
                            if (total > 0) {
                                val percent = ((decision.prefixBytes * 100) / total).toInt().coerceIn(0, 100)
                                _uiState.update {
                                    it.copy(
                                        actionMessage = "$percent% already saved on this phone — " +
                                            "the download will only fetch the remaining ${100 - percent}%.",
                                    )
                                }
                            }
                        }
                        is ReuseDecision.QualityMismatch -> {
                            _uiState.update {
                                it.copy(
                                    actionMessage = "You watched this in ${decision.watchedPrintLabel} — " +
                                        "downloading in ${pending.printLabel} fetches the full file.",
                                )
                            }
                        }
                        else -> Unit
                    }
                    // A tap that found the file already downloaded must
                    // say so — arming the banner would paint
                    // "Downloading…" over a finished file forever, since
                    // no further ledger tick arrives to correct it. The
                    // banner also tracks the row that actually exists
                    // (a duplicate tap's row may carry another handle).
                    if (outcome.download.state == DeviceDownloadState.READY) {
                        _uiState.update {
                            it.copy(
                                actionMessage = "Already downloaded — find it in Downloads.",
                                snackbarMessage = "Already downloaded — find it in Downloads.",
                                snackbarActionLabel = "See downloads",
                                snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                            )
                        }
                    } else {
                        downloadAd { onDownloadStarted() }
                        // Frame-audit D1: the live banner owns the progress
                        // now — no static snackbar, no stale size.
                        armDownloadBanner(
                            outcome.download.handle.ifBlank { pending.handle },
                            outcome.download.printLabel.ifBlank { pending.printLabel },
                        )
                    }
                }
                is DeviceDownloadResult.NeedsPermission -> {
                    // 3714: visible failed row + tryEmit — emit() on a
                    // bufferless SharedFlow suspends forever once
                    // Detail (the only collector) is gone.
                    deviceDownloads.markPreparingFailed(
                        pending.preparingId,
                        "Storage permission is needed to save this download.",
                    )
                    _navEvents.tryEmit(DetailNavigationEvent.DownloadNeedsPermission)
                }
                is DeviceDownloadResult.Refused -> {
                    lastDownload = null
                    deviceDownloads.markPreparingFailed(pending.preparingId, outcome.message)
                    _uiState.update { it.copy(actionMessage = outcome.message) }
                }
            }
        }
    }

    /**
     * Season quality switch (Dec 2026): open the Download sheet for
     * one season — as a batch, so the viewer picks ONE quality for
     * the whole season (not the highest copy per episode, as the old
     * plan did). The sheet offers only the bands every episode has
     * a copy in, pre-selected on the Data Saver-aware default (see
     * [openBatchDownloadSheet]); each episode then downloads at that
     * band, with per-episode progress in Downloads. Packed episodes
     * are skipped here: their file is the season pack, kept from its
     * own banner, and downloading it once per episode would fetch
     * the same file many times.
     */
    fun openDownloadSeasonSheet(season: SeasonGroup) {
        if (futurePlayBlocked()) return
        // MX #7 — Kids Lock: downloads are a locked surface.
        if (_uiState.value.kidsMode) {
            _uiState.update { it.copy(actionMessage = "Downloads are locked in Kids Mode.") }
            return
        }
        downloadAd { onDownloadClick() }
        val targets = season.episodes
            .filter { !it.onlyPacked }
            .filter { episode ->
                ladderForEpisode(season.number, episode.numberWithinSeason).options.any {
                    it.hasPlayableCopy
                }
            }
            .map { BatchEpisodeTarget(season.number, it.numberWithinSeason) }
        if (targets.isEmpty()) {
            // Pack-only season: no per-episode target exists, but the
            // season pack does — keep it through the pack banner's own
            // path instead of dead-ending (b3718 regression).
            val pack = seasonPackKeepPrint(season, premiumAccess, freeQualityCap)
            if (pack != null) {
                keepPrint(pack)
                return
            }
            _uiState.update { it.copy(actionMessage = "Nothing to download in this season yet.") }
            return
        }
        openBatchDownloadSheet(targets, season.episodes.size)
    }

    /**
     * Keep one HLS title through the in-app keep engine: it fetches the playlist's
     * segments from our redirector and plays them back offline. Adopt pins the row,
     * so the sweeper never ages out a file the Downloads list calls kept.
     *
     * 2-button detail (Nov 2026): returns true when a download actually
     * started (the old caller counted a failed engine keep as started).
     * [quiet] is for the season/batch loops, which report one total at
     * the end instead of one message per episode. The engine path
     * already checks its own storage; the device-file path's free-space
     * check lives in [startKeep] / [startBatchDownload].
     */
    private suspend fun keepViaEngine(
        handle: String,
        printLabel: String,
        title: String,
        sizeBytes: Long?,
        resumable: Boolean,
        quiet: Boolean = false,
        scope: DownloadScope = downloadScope(),
        recipePlan: RecipePlan? = null,
        band: String? = null,
        copyId: Long? = null,
        recipeId: String? = null,
    ): Boolean {
        val engine = CacheEngineHolder.engine
        if (engine == null) {
            lastDownload = null
            if (!quiet) _uiState.update { it.copy(actionMessage = "Downloads are not available right now.") }
            return false
        }
        val baseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull()
        if (baseUrl == null) {
            lastDownload = null
            if (!quiet) _uiState.update { it.copy(actionMessage = "Connect to the internet before downloading.") }
            return false
        }
        // Recipe keep: identity is the handle + persisted recipe plan.
        // The URL is a non-fetchable placeholder — never a server
        // redirector and never a minted URL. Coordinator re-mints.
        val url = if (recipePlan != null) {
            "recipe://$handle"
        } else withVipPass(
            streamRedirectUrl(baseUrl, handle, band),
            // Session 123: the keep fetches bytes through the same redirector
            // the player uses, so the same pass rides it — a VIP keep of a
            // premium print downloads instead of 402ing.
            syncAccountRepository.currentVipPass(),
        )
        val request = AdoptRequest(
            key = CacheSessionKey(renditionKey = handle, url = url),
            url = url,
            fetchedBytesSoFar = 0L,
            isByteCursorKnown = false,
            positionMs = 0L,
            bufferedMs = 0L,
            durationMs = 0L,
            // 3 Dec 2026 (inventory 1-20): never carry a playlist-sized
            // file_size as the keep's total — it is the manifest's size (the
            // Doraemon 720p playlist was 1,157 bytes), and the row would read
            // "1 KB" on a 1.2 GB keep. Leave it unknown; the drive stamps the
            // real total at completion (see driveMedia3Hls).
            expectedTotalBytes = sizeBytes?.takeIf { it > 0 && !KeepIdentity.isPlaylistSized(it) },
            resumable = resumable,
            printLabel = printLabel,
            // Frame-audit D3 (29 Nov 2026): never store the quality label
            // as the title — a keep titled "Standard quality" is the D3/D5
            // bug. The display guard still covers older rows; this stops
            // new ones at the door.
            title = if (title.trim().equals(printLabel.trim(), ignoreCase = true)) "Untitled download" else title,
            sharesCacheStorage = false,
            // The post id rides into the task row so the Downloads
            // auto-delete sweep can match this keep by identity, never by
            // title string. The loaded post's id first, the detail's own
            // id as fallback; 0 means unknown, and an unknown keep is
            // never auto-deleted.
            postId = scope.postId.takeIf { it > 0 }
                ?: _uiState.value.post?.id?.takeIf { it > 0 }
                ?: resolvedPostId.takeIf { it > 0 } ?: 0,
            scope = scope,
            // Pin the exact download copy in the persisted plan:
            // coordinator mints this recipe/copy first on resume,
            // never a race winner from another copy.
            recipePlan = recipePlan?.let { plan ->
                val pinned = recipeId?.takeIf { it.isNotBlank() }
                    ?: plan.recipes.firstOrNull { it.copyId == copyId }?.recipeId
                if (pinned == null) plan else plan.copy(
                    recommendedRecipeId = pinned,
                    mintedRecipeId = pinned,
                )
            },
            band = band,
            handle = handle,
            // Callers reach here only on an EngineHls verdict:
            // the descriptor or option proved HLS, even when the
            // recipe plan itself names no protocol.
            protocol = "hls",
        )
        val result = try {
            engine.adopt(request)
        } catch (t: Throwable) {
            KeepResult.Failed("Couldn't save this — try again.")
        }
        when (result) {
            is KeepResult.Stored, is KeepResult.OnlyPlayableInApp -> {
                lastDownload = null
                if (!quiet) {
                    // Frame-audit D1: the size is the plausible one only — a
                    // 513-byte resolve answer never renders as a size.
                    val size = QualityOption.plausibleSizeLine(sizeBytes)?.let { " · $it" } ?: ""
                    _uiState.update {
                        it.copy(
                            // Stored is not bytes yet: Preparing,
                            // never a Downloading toast before bytes.
                            actionMessage = "Preparing $printLabel$size — progress shows under the buttons.",
                            snackbarMessage = "Preparing $printLabel$size — progress shows under the buttons.",
                            snackbarActionLabel = "See downloads",
                            snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                        )
                    }
                }
                return true
            }
            is KeepResult.StorageFull -> {
                lastDownload = null
                if (!quiet) {
                    _uiState.update {
                        it.copy(
                            actionMessage = "Not enough space to keep this title — needs " +
                                CacheAffordance.formatBytes(result.requiredBytes) + ", " +
                                CacheAffordance.formatBytes(result.availableBytes) + " free.",
                            snackbarMessage = "Not enough space to keep this title — needs " +
                                CacheAffordance.formatBytes(result.requiredBytes) + ", " +
                                CacheAffordance.formatBytes(result.availableBytes) + " free.",
                            snackbarActionLabel = "Free space",
                            snackbarAction = SnackbarAction.SEE_DOWNLOADS,
                        )
                    }
                }
                return false
            }
            is KeepResult.Failed -> {
                lastDownload = null
                if (!quiet) _uiState.update { it.copy(actionMessage = result.message) }
                return false
            }
            is KeepResult.Interrupted -> {
                lastDownload = null
                if (!quiet) _uiState.update { it.copy(actionMessage = "Download paused — it will resume on its own.") }
                return false
            }
            KeepResult.EngineNotWired -> {
                lastDownload = null
                if (!quiet) _uiState.update { it.copy(actionMessage = "Downloads are not available right now.") }
                return false
            }
        }
    }

    /** Re-run the request that stopped for a storage grant, once the viewer allows it. */
    fun retryLastDownload() {
        if (futurePlayBlocked()) return
        lastDownload?.let { (handle, label) -> keep(handle, label) }
    }

    private var lastDownload: Pair<String, String>? = null

    /**
     * Gap A2 — the pre-resolved top link: the `playV2` bundle for the best
     * print, resolved when the detail opened, so Play reuses it instead of
     * calling the server again. A failed pre-resolve leaves all three null
     * and Play falls back to its own call — a warm-up that fails is silent,
     * never an error the viewer sees.
     */
    private var preresolvedReleaseId: Int? = null
    private var preresolvedResult: V2PlayResult? = null
    private var preresolvedAtMs: Long? = null
    /** Host-isolation generation the top bundle was fetched under. */
    private var preresolvedGeneration: String? = null
    /**
     * Generation P1: generation the loaded layout/ladder was
     * fetched under (capture at loadDetail fetch start). Ladder
     * staging passes it explicitly — a tap on an already-open
     * pre-flip Detail stages nothing the player can crown after
     * the flip, instead of stamping pre-flip plans as new.
     */
    private var detailGeneration: String? = null
    private var preresolveJob: Job? = null
    /**
     * S-11 (8 Dec 2026) — the pre-resolved bundles for the OTHER rungs: one
     * `playV2` result per print release id, same freshness rule as the top
     * link ([isPreresolveFresh]). The top link keeps its own three fields
     * above — its path is untouched — and [freshPreresolved] reads the top
     * slot first, then this map, so a Play reuses whichever bundle is fresh
     * for the print it presses. Cleared with the top slot on every reload,
     * so a new title never serves the old title's bundles.
     */
    private data class PreresolvedRung(
        val result: V2PlayResult,
        val atMs: Long,
        val generation: String? = CacheGeneration.current,
    )
    private val preresolvedRungs = mutableMapOf<Int, PreresolvedRung>()
    private var preresolveRungsJob: Job? = null
    private var preresolveRefreshCount: Int = 0
    private val preresolvingReleaseIds = mutableSetOf<Int>()
    /**
     * Audit 2026-12-13: one in-flight playV2 per release, shared by the
     * detail-open pre-resolve and the Play tap. Before, a tap during the
     * pre-resolve fired a second identical call and discarded whichever
     * lost; now the tap joins the call already on the wire.
     */
    private val playV2InFlight = mutableMapOf<String, Deferred<V2PlayResult?>>()
    /** Completed bundle dedupe: canonical key -> (answer, storedAtMs).
     *  In-flight join alone missed sequential duplicate asks after
     *  the first answer landed (APK4918 release 351 twice). */
    private val playV2Cache = mutableMapOf<String, Pair<V2PlayResult, Long>>()
    /** Top-link warm identity currently running; a repeat trigger
     *  for the same print/band/audio joins it instead of cancelling
     *  and re-asking. */
    private var preresolveTopKey: String? = null
    /**
     * Detail mint race: best+2 recipes mint in parallel as soon as the
     * Detail-open bundle lands, so Play joins a finished/in-flight mint
     * instead of starting the race at the tap. Keyed by print+band+recipes;
     * a minted URL is reused only inside [PREWARM_MINT_FRESH_MS].
     */
    private class PrewarmMint(
        val key: String,
        val releaseId: Int,
        val band: String?,
        val startedAtMs: Long,
        val runner: RecipeRunner,
        val deferred: Deferred<RecipeRunner.MintAttempt>,
        @Volatile var mintedAtMs: Long? = null,
        val source: MintWarmSource = MintWarmSource.DETAIL,
        /** Host-isolation generation this race started under. */
        val generation: String? = CacheGeneration.current,
        /** Batch C scope identity (work or post, season, episode). */
        val scopeKey: String? = null,
    )
    private var prewarmMint: PrewarmMint? = null
    /** Inline copies that stalled after Play, per print scope:
     *  never re-mint the same winner in this Detail session. */
    private val inlineStalledRecipeIds = mutableSetOf<String>()
    private var inlineStallJob: Job? = null
    private val warmedRungHandles = mutableSetOf<String>()
    /** Instant gaps: one in-flight handle warm per handle, shared by rung pass and playLadder. */
    private val warmHandleInFlight = mutableMapOf<String, Deferred<Boolean>>()
    /**
     * MM top-10 #6: the remembered server for this title — the print that
     * actually played last visit, read once per detail load. Null means
     * "rank fresh". Read in [loadDetail] before the pre-resolve, used by
     * [preresolveTopLink] and [playBest], and refreshed by
     * [rememberPlayedPrint] whenever a Play actually launches.
     */
    private var rememberedPrint: RememberedPrint? = null

    /**
     * 3834 Lane A: explicit band from an HLS ladder pick, carried into
     * the print/recipe play it routes to (see playLadder). Consumed by
     * the staging in playRecipeMint/playV2Bundle; null = Auto play.
     */
    private var pendingExplicitPlayBand: String? = null

    /** 3864: manual host pick (band+host row) carried into the recipe
     *  play it routes to; that host mints first, the rest fall back. */
    private var pendingManualRecipePlan: RecipePlan? = null

    /** 3902: Auto launch plan carried into the print play it routes
     *  to, so a bundle answer with no recipes of its own still races
     *  the ladder's hosts instead of dropping them for the candidate.
     *  Unlike a manual pick it earns no head start — plain race. */
    private var pendingAutoRecipePlan: RecipePlan? = null

    /**
     * APK4673 Steps fullscreen transfer: inline copy is already
     * playing (Urdu vidrift); fullscreen must join that exact
     * mint, never re-race onto a proven-none copy and restart.
     * Consumed by the playPrint join below.
     */
    private var pendingInlineTransfer: InlineTransferPin? = null

    /** Explicit inline transfer position for the next PlayStream emit. */
    private var pendingTransferStartMs: Long = 0L

    private fun consumeTransferStartMs(): Long {
        val start = pendingTransferStartMs
        pendingTransferStartMs = 0L
        return start
    }

    /** Subtitle language in force at download tap, for HLS sidecars. */
    private fun selectedSubtitlePick(): String? =
        LanguageDefaults.effectiveSubtitleLanguage(storedSubtitleLanguage, userRegion)

    /** Stamp subtitle preference in force onto a mint plan. */
    private fun RecipePlan?.withSubtitlePreference(): RecipePlan? =
        this?.copy(
            subtitleLanguage = LanguageDefaults.effectiveSubtitleLanguage(
                storedSubtitleLanguage, userRegion,
            ),
        )

    /**
     * MM top-10 #6 — remember the print that actually launched, so the
     * next visit pre-resolves it first. Called on every path that starts
     * playback (bundle, local file, fallback link); a failed start never
     * records. Silent throughout: a store failure must never break
     * playback, and the in-memory [rememberedPrint] updates at once so a
     * second Play on this page already prefers the copy that just worked.
     */
    private fun rememberPlayedPrint(print: RankedPrint, link: RankedLink) {
        val remembered = RememberedPrint(
            releaseId = print.releaseId,
            streamId = link.streamId,
            band = print.resolution.wire,
        )
        rememberedPrint = remembered
        val ref = _uiState.value.post?.workRef?.takeIf { it.isNotBlank() } ?: return
        val store = preferredPrintStore ?: return
        viewModelScope.launch {
            runCatching { store.rememberPrint(ref, remembered) }
        }
    }
    /**
     * S-11 — the pre-warmed player: the MediaController this detail holds
     * so the PlaybackService (and its ExoPlayer) is built while the viewer
     * reads the page, not after they tap Play. The controller never plays
     * anything — it only holds the service binding — and it is released in
     * [onCleared]. No `startService`: the Detail destination stays on the
     * back stack under Player, so this binding alone keeps the warm
     * service alive across the navigation, and it dies with the last
     * controller exactly as it does today — no started service to leak.
     */
    private var prewarmController: MediaController? = null
    private var prewarmStarted: Boolean = false
    private var prewarmReleased: Boolean = false
    private var liveFillJob: Job? = null
    /** Verified-only downloads (Dec 2026): the in-flight prepare call, if any. */
    private var downloadPrepareJob: Job? = null
    /**
     * Verified-only downloads (Dec 2026): the release the current prepare
     * verdict covers, or null when no verdict is live. Resume landing
     * after load can advance the next episode, so the prepare that fired
     * at load may cover an episode the button no longer saves —
     * [maybeReprepareDownload] re-fires when this no longer names the
     * current target. Season-scope prepare: this names the TARGET print
     * (the next episode's), and the verdict may have been won by a
     * fallback episode instead — the re-prepare check is about whether
     * the target moved, not which episode verified, so a fallback
     * verdict never re-fires spuriously.
     */
    private var downloadPreparedReleaseId: Int? = null
    private var downloadPreparedScope: String? = null
    private var downloadNoneAutoRetryScope: String? = null

    private fun downloadPrepareScopeKey(
        state: DetailUiState,
        printReleaseId: Int?,
    ): String = listOf(
        state.post?.id ?: resolvedPostId,
        workId,
        state.nextEpisode?.first ?: 0,
        state.nextEpisode?.second ?: 0,
        pickedSeason(state.layout, state) ?: 0,
        state.selectedBand.orEmpty(),
        printReleaseId ?: 0,
    ).joinToString("|")

    /**
     * Live fill (detail open): ask the server to fill just this title's
     * missing metadata, in the background, and patch the fields in place
     * when it answers. Fires once per load, only when the detail shows a
     * blank displayable field, and only after the Kids Lock gate — the
     * call site sits past it. A v2 row names its work id; a v1 row its
     * post id (a v2 detail whose bridge found no v1 post still has its
     * work id). The staleness guard drops an answer for a detail the
     * viewer already left: only the exact instance this load showed may
     * be patched, by reference. A failure is silent — the repository
     * answers null and the detail keeps the blanks it already shows.
     */
    private fun maybeLiveFill(detail: PostDetail) {
        if (!detail.hasMissingDisplayFields()) return
        // The v2 path names the work; the v1 path names the post. A v2
        // detail whose bridge found no v1 post still has its work id.
        // Exactly one id is sent — the server refuses a body with both.
        val work = workId.takeIf { it >= 0 }
        val post = if (work == null) {
            postId.takeIf { it > 0 } ?: detail.id.takeIf { it > 0 }
        } else {
            null
        }
        if (work == null && post == null) return
        liveFillJob?.cancel()
        liveFillJob = viewModelScope.launch {
            val filled = catalogRepository.enrichWorkDetail(workId = work, postId = post)
                ?: return@launch
            if (filled.isEmpty()) return@launch
            val current = _uiState.value.post ?: return@launch
            if (current !== detail) return@launch
            val patched = current.withLiveFill(filled)
            if (patched == current) return@launch
            rawDetail = patched
            _uiState.update { it.copy(post = patched) }
            // 3669: next entry must show this same filled truth.
            runCatching {
                catalogRepository.updateCachedDetail(
                    patched,
                    workId = workId.takeIf { it >= 0 },
                    audio = detailWarmAudio(userRegion, requestedOpenAudio),
                )
            }
            // Launch fix (13 Dec 2026): cast that only arrived via the
            // live fill never got its photos loaded — initials forever.
            loadCastPhotos(detailPeopleNames(patched))
        }
    }

    /**
     * Pre-resolve better (2026-11-13) — the byte seed's linger gate and the
     * key of the seed this detail started. The gate waits out
     * [PREVIEW_SEED_LINGER_MS] after the bundle lands before the seed may
     * run, so a viewer who leaves at once never starts a download; the key
     * is what [onCleared] cancels in the engine when the viewer does leave
     * after the seed started — the download lives in the engine's scope,
     * not this ViewModel's, so cancelling the ViewModel's jobs alone would
     * never stop it.
     */
    private val previewSeedGate = PreviewSeedGate(viewModelScope)
    // Perf: set by cancelDetailBackgroundWork at a Play tap, with
    // the exact print Play may join. Late background completions
    // read it through detailPrewarmStartAllowed. Cleared when a
    // fresh warm is explicitly started on Detail again
    // (preresolveTopLink: load, quality or season pick, inline
    // selection), never by the PlayStream emit that starts playback.
    private var prewarmHaltedForPlay: Boolean = false
    private var prewarmExceptReleaseId: Int? = null
    private var seededPreviewKey: CacheSessionKey? = null

    /**
     * Pre-resolve better (2026-11-13) — leaving the detail stops everything
     * this detail started: the in-flight pre-resolve, a seed still waiting
     * out its linger, and — through the engine — a seed already downloading
     * for a title the viewer abandoned. The engine cancels only an
     * opportunistic auto-preview row; a row the viewer promoted to a keep
     * is never touched. `viewModelScope` is cancelled on clear anyway; the
     * explicit cancels here are the record that the seed's engine side is
     * owned by this screen too.
     */
    override fun onCleared() {
        // The mint race lives in MintWarmStore (shared with Home):
        // leaving Detail must not kill a winner Play can still join
        // on a quick return — freshness ends it, not this screen.
        prewarmMint = null
        preresolveJob?.cancel()
        preresolveRungsJob?.cancel()
        metadataJob?.cancel()
        downloadPrepareJob?.cancel()
        previewSeedGate.cancel()
        // S-11: the pre-warm controller is this screen's — release it, and
        // remember the release so a bind landing after the clear frees its
        // controller at once instead of holding the service for a dead
        // screen. The Player's own controller is unaffected: it binds the
        // same session separately.
        prewarmReleased = true
        prewarmController?.release()
        prewarmController = null
        seededPreviewKey?.let { key ->
            seededPreviewKey = null
            CacheEngineHolder.engine?.cancelPreview(key)
        }
        super.onCleared()
    }

    /**
     * S-11 — the one `playV2` call every pre-resolve path shares: the top
     * link, the other rungs, the next episode, the refresh. Same ceiling
     * ([PRERESOLVE_TIMEOUT_MS]), same quality preference, same universe as
     * the Play-press call — extracted, not changed — so the three paths
     * can never drift apart on what they ask the server for. Null (never a
     * throw) on any failure: a warm-up that fails is silent.
     */
    /** The print's own band, or null when the wire named none. */
    private fun printBand(print: RankedPrint): String? =
        print.resolution.wire.takeIf { it != "unknown" }
            ?.replace("480p_or_lower", "480p")

    /**
     * The band an Auto Play on [ladder] starts and locks: the one
     * resolver (settings default, phone/tablet/slow auto default,
     * Data Saver cap) over this ladder's playable bands — the same
     * inputs [initialPlayBand] and stageAutoLadder resolve with, so
     * pill/sheet/Video row and the player cannot name different
     * Auto qualities. Null when nothing playable is on the ladder.
     * A mint race that then fails at this band falls back honestly
     * (stageBundleLadder names the actual winner); this is the
     * start the viewer is promised before the tap.
     */
    private fun autoStartBandForLadder(ladder: LadderForScope): String? {
        val rungBands = ladder.options.filter { it.hasPlayableCopy }
            .map { it.band }.filter { it.isNotBlank() }
        if (rungBands.isEmpty()) return null
        val autoDefault = AutoDefaultQuality.clampToLadder(
            AutoDefaultQuality.autoDefaultBand(
                isTablet = AutoDefaultQuality.isTablet(
                    appContext.resources.configuration.smallestScreenWidthDp,
                ),
                isSlowNetwork = AutoDefaultQuality.isSlowNetwork(
                    connectivityProbe.downstreamBandwidthKbps(),
                ),
            ),
            rungBands,
        )
        return resolveStagedStart(
            stagedStartBand = ladder.effectiveAutoBand,
            stagedAuto = true,
            stagedExplicit = false,
            defaultBand = defaultQualityBand,
            defaultBandSet = defaultQualitySet,
            autoDefaultBand = autoDefault,
            rungBands = rungBands,
            dataSaver = dataSaver,
            onWifi = onWifi,
        ).band
    }

    /** Clear words for the one allowed quality change: unavailable/premium. */
    private fun qualityFallbackMessage(wanted: String, actual: String): String =
        if (!premiumAccess &&
            VipQualityGate.isPremiumBand(wanted, freeQualityCap)
        ) {
            "Selected ${bandDisplayName(wanted)} is premium - " +
                "playing ${bandDisplayName(actual)} instead."
        } else {
            "Selected ${bandDisplayName(wanted)} is not available - " +
                "playing ${bandDisplayName(actual)} instead."
        }

    /**
     * The band initial Play will actually start on (Auto locks once):
     * an explicit pick, else the same single resolver staging uses.
     * The play call must send THIS as quality; sending nothing (or the
     * best print's band) minted/served the top rung under an
     * Auto/480p label.
     */
    private fun initialPlayBand(print: RankedPrint): String? {
        val scopeLadder = if (print.season != null && print.episodeFrom != null && !print.isPacked) {
            ladderForEpisode(print.season, print.episodeFrom)
        } else {
            _uiState.value.ladder
        }
        val rungBands = scopeLadder.options.map { it.band }.filter { it.isNotBlank() }
        // Expired-trial/Free cap (Chor Nikal v83): every start
        // source below (explicit/selected/remembered/print band)
        // can name 1080p after entitlement ends; sending it made
        // /play 403 premium_locked_quality and Play buffered.
        // Step down to the best free rung before the call.
        fun capped(band: String?): String? = VipQualityGate.freeCappedStartBand(
            band, rungBands, premiumAccess, freeQualityCap,
        )
        pendingExplicitPlayBand?.let { return capped(it) }
        if (rungBands.isEmpty()) return capped(printBand(print))
        // Manual quality pick warms/plays that exact band.
        _uiState.value.selectedBand
            ?.takeIf { it != LadderForScope.AUTO }
            ?.let { picked -> rungBands.firstOrNull { sameBand(it, picked) } }
            ?.let { return capped(it) }
        val autoDefault = AutoDefaultQuality.clampToLadder(
            AutoDefaultQuality.autoDefaultBand(
                isTablet = AutoDefaultQuality.isTablet(
                    appContext.resources.configuration.smallestScreenWidthDp,
                ),
                isSlowNetwork = AutoDefaultQuality.isSlowNetwork(
                    connectivityProbe.downstreamBandwidthKbps(),
                ),
            ),
            rungBands,
        )
        return capped(
            resolveStagedStart(
                stagedStartBand = printBand(print),
                stagedAuto = true,
                stagedExplicit = false,
                defaultBand = defaultQualityBand,
                defaultBandSet = defaultQualitySet,
                autoDefaultBand = autoDefault,
                rungBands = rungBands,
                dataSaver = dataSaver,
                onWifi = onWifi,
            ).band,
        )
    }

    /**
     * Auto race ceiling: Auto may race only bands it may play.
     * 720p on every device: Auto locks once on the first frame, and
     * a >720p progressive first-frames slowest (APK4406 Stranger
     * AUTO-1080P black/Retry while a 720p copy existed). Manual
     * 1080p/2160p picks never read this and stay exact. Slow link
     * 720p, Data Saver on mobile 480-category (540p exact allowed),
     * free-quality gate cap when premium is locked.
     */
    private fun autoRaceMaxHeight(): Int {
        var cap = 720
        if (AutoDefaultQuality.isSlowNetwork(connectivityProbe.downstreamBandwidthKbps())) {
            cap = minOf(cap, 720)
        }
        if (dataSaver && !onWifi) cap = minOf(cap, 600)
        if (!premiumAccess) {
            cap = minOf(cap, VipQualityGate.autoRaceCapHeight(freeQualityCap))
        }
        return cap
    }

    /** True when this Play is Auto-owned: no manual host, no
     *  explicit band tap, no standing Settings default band. */
    private fun isAutoPlay(manualStartId: String?): Boolean =
        manualStartId == null && pendingExplicitPlayBand == null &&
            !(defaultQualitySet &&
                !defaultQualityBand.equals(LadderForScope.AUTO, ignoreCase = true))

    private suspend fun fetchPlayV2Bundle(
        print: RankedPrint,
        qualityBand: String? = null,
    ): V2PlayResult? {
        // Default: this print's own band (rung pre-resolve). Initial
        // Play/top-link callers pass initialPlayBand(print) instead.
        val quality = qualityBand ?: printBand(print)
        val prefer = DataSaver.playPrefer(dataSaver, onWifi)
        // Salaar (2026-11-12): a v2 detail's best print is a cat id —
        // warming the wrong title's bundle would cache it for Play to
        // reuse, so the universe rides along exactly as at Play time.
        val legacyReleaseId = releaseIdUsesLegacyNamespace(workId, print.guideUnitId)
        val generationAtStart = CacheGeneration.current
        val inFlightKey = detailBundleKey(
            releaseId = print.releaseId,
            prefer = prefer,
            legacyReleaseId = legacyReleaseId,
            quality = quality,
            generation = generationAtStart,
        )
        val counts = com.raddstream.app.player.recipe.DetailApiCount
        val logicalNo = counts.bundleLogicalCalls.incrementAndGet()
        val nowMs = System.currentTimeMillis()
        playV2Cache[inFlightKey]?.let { (cached, storedAtMs) ->
            if (detailBundleCacheFresh(storedAtMs, nowMs)) {
                val hitNo = counts.bundleCacheHits.incrementAndGet()
                Log.d(
                    "DetailApiCount",
                    "bundleCacheHit=$hitNo logical=$logicalNo releaseId=${print.releaseId} " +
                        "quality=${quality ?: "auto"} wire=${counts.bundleApiCalls.get()}",
                )
                return cached
            }
            playV2Cache.remove(inFlightKey)
        }
        // Join-or-start. The Deferred lives on viewModelScope, not
        // the caller's job, so cancelling the rung pass at Play time
        // never kills the call Play is joining. Wire counting lives
        // in the repository: this log is logical/join truth only.
        val joined = playV2InFlight.containsKey(inFlightKey)
        if (joined) {
            val joinNo = counts.bundleJoins.incrementAndGet()
            Log.d(
                "DetailApiCount",
                "bundleJoin=$joinNo logical=$logicalNo releaseId=${print.releaseId} " +
                    "quality=${quality ?: "auto"} wire=${counts.bundleApiCalls.get()}",
            )
        } else {
            Log.d(
                "DetailApiCount",
                "bundleLogical=$logicalNo releaseId=${print.releaseId} " +
                    "quality=${quality ?: "auto"} wire=${counts.bundleApiCalls.get()}",
            )
        }
        val deferred = playV2InFlight.getOrPut(inFlightKey) {
            viewModelScope.async {
                runCatching {
                    withTimeout(PRERESOLVE_TIMEOUT_MS) {
                        catalogRepository.playV2(
                            print.releaseId,
                            prefer = prefer,
                            legacyReleaseId = legacyReleaseId,
                            quality = quality,
                        )
                    }
                }.getOrNull()
            }.also { d ->
                d.invokeOnCompletion {
                    if (playV2InFlight[inFlightKey] === d) {
                        playV2InFlight.remove(inFlightKey)
                    }
                }
            }
        }
        val result = deferred.await()
        // Repository playV2 already discards+refetches on a flip;
        // this guard stops re-poisoning the shelf under the new
        // key with a value fetched pre-flip if that ever changes.
        if (result != null && generationAtStart == CacheGeneration.current &&
            (result.bundle.renditions.isNotEmpty() || result.recipes.isNotEmpty())
        ) {
            // Cap the shelf: Detail opens episode after episode.
            if (playV2Cache.size >= 32) {
                val cutoff = System.currentTimeMillis()
                playV2Cache.entries.removeIf {
                    !detailBundleCacheFresh(it.value.second, cutoff)
                }
                while (playV2Cache.size >= 32) {
                    val oldest = playV2Cache.entries.minByOrNull { it.value.second }
                        ?: break
                    playV2Cache.remove(oldest.key)
                }
            }
            playV2Cache[inFlightKey] = result to System.currentTimeMillis()
        }
        return result
    }

    /**
     * Audit 2026-12-13: Play stops detail background work that would
     * compete with the stream for bandwidth — the rung pass/refresh
     * and the live metadata fill. The in-flight playV2 Deferred and
     * the download prepare are deliberately kept: Play joins the
     * first, and cancelling the second would disable Download for a
     * viewer who comes back from the player.
     */
    private fun cancelDetailBackgroundWork(
        exceptReleaseId: Int? = preresolvedReleaseId,
        keepWarmHandle: String? = null,
    ) {
        prewarmHaltedForPlay = true
        prewarmExceptReleaseId = exceptReleaseId
        // Instant-play P0-1: a similar fetch/queue landing after
        // the Play tap must not spend beside the first frame.
        // Rail already painted stays; only fetch/queue dies and
        // its skeleton stops (retry re-arms it).
        if (similarJob?.isActive == true) {
            similarJob?.cancel()
            _uiState.update { it.copy(similarLoading = false) }
        }
        preresolveRungsJob?.cancel()
        metadataJob?.cancel()
        liveFillJob?.cancel()
        previewSeedGate.cancel()
        // A preview seed already downloading in the engine keeps
        // spending bandwidth beside the first frame unless it is
        // cancelled by key. The engine only cancels an
        // opportunistic preview row, never a promoted keep, so
        // the download identity is untouched.
        seededPreviewKey?.let { key ->
            seededPreviewKey = null
            CacheEngineHolder.engine?.cancelPreview(key)
        }
        // Rung handle warms live on viewModelScope, so cancelling
        // the rung pass never stopped them. Cancel every warm
        // except the exact handle Play is about to join.
        warmHandleInFlight.entries
            .filter { entry -> entry.key != keepWarmHandle }
            .forEach { entry ->
                entry.value.cancel()
                if (warmHandleInFlight[entry.key] === entry.value) {
                    warmHandleInFlight.remove(entry.key)
                }
            }
        // Playback owns the bandwidth now: cancel every other title's
        // in-flight mint warm, keep only the print Play may join.
        MintWarmStore.cancelInFlight(exceptReleaseId = exceptReleaseId, reason = "playback")
        mintWarmStarter?.cancelAllQueues(exceptReleaseId = exceptReleaseId)
    }

    /**
     * Gap A2: resolve the best print's `playV2` bundle while the viewer is
     * still on the detail page. Same ceiling ([PRERESOLVE_TIMEOUT_MS]) and
     * same quality preference as the Play-press call, same print Play would
     * pick, and a locked print is never warmed — warming a rung the viewer
     * may not play would spend the server's answer on nothing.
     *
     * On Wi-Fi the winner's first bytes are also pre-buffered through the
     * engine's preview seed (the same bounded, silent seed the player uses
     * for the next episode): the budget there decides whether the bytes are
     * affordable, and a preview that fails is silent — Play still works, it
     * just waits on the first bytes again. Mobile data never pre-buffers.
     */
    /**
     * Play tap (movie or season): resolve the selected copy for
     * INLINE horizontal play. Never navigates landscape; only the
     * fullscreen button does that.
     */
    fun resolveInlineSelection(season: Int?, episode: Int?) {
        if (futurePlayBlocked()) return
        val print = if (season != null && episode != null) {
            episodePlayPrint(
                _uiState.value.layout, season, episode,
                requestedOpenAudio ?: effectiveDetailAudioPick(),
            )
        } else {
            null
        }
        cancelDetailBackgroundWork()
        preresolveTopLink(print)
    }

    private fun preresolveTopLink(printOverride: RankedPrint? = null) {
        // A fresh warm started on Detail again (load, pick, inline
        // selection): the Play-tap halt no longer applies to it.
        prewarmHaltedForPlay = false
        prewarmExceptReleaseId = null
        // Downloaded exact scope: no online warm/mint at all.
        val localScope = if (printOverride != null) {
            printOverride.season to printOverride.episodeFrom
        } else {
            primaryScope(_uiState.value.layout, _uiState.value)
        }
        val seriesUnknownScope = printOverride == null &&
            _uiState.value.layout?.isSeriesLike == true && localScope == null
        if (!seriesUnknownScope &&
            downloadedUriForScope(localScope?.first, localScope?.second) != null) return
        // MM top-10 #6: the remembered server first — the print that
        // actually played last visit, when it is still in this layout
        // and can play now. Otherwise the best print the caller may
        // actually play, as before.
        // Episode switch: scope is the tapped episode, not the
        // primary/resume episode — otherwise Ep2 warmed Ep1's
        // scope and a known different-language print played under
        // the Hindi chip (Revyl: Ep1 Hindi -> Ep2 Japanese).
        val scope = printOverride?.let { print ->
            val s = print.season; val e = print.episodeFrom
            if (s != null && e != null) s to e else null
        } ?: primaryScope(_uiState.value.layout, _uiState.value)
        // Scope by the audio the dropdown actually names, not only
        // an explicit/card pick: with no pick the label still names
        // the effective audio (region/card/proven-first), and an
        // unscoped warm could inline a known different-language
        // copy under that label.
        val warmAudio = requestedOpenAudio ?: effectiveDetailAudioPick()
        val scopedIds = scopedDetailPrints(_uiState.value.layout, scope, warmAudio)
            .map { it.releaseId }.toSet()
        val best = printOverride?.takeIf { it.releaseId in scopedIds }
            ?: preferredPrintOf(_uiState.value.layout, rememberedPrint, premiumAccess, freeQualityCap)
            ?.takeIf { it.releaseId in scopedIds }
            ?: bestScopedPlayablePrintOf(
                _uiState.value.layout, scope, warmAudio, premiumAccess, freeQualityCap,
            ) ?: return
        // Salaar (2026-11-13): the warm is chosen VIP-aware — the best print
        // the caller may actually play (Salaar: 720p for a free viewer, never
        // the 2160p print the server refuses to bundle). The step-down below
        // stays as defence in depth: the warm print is already free, so it
        // passes through unchanged.
        val warm = playStartPrint(_uiState.value.layout, best, premiumAccess, freeQualityCap) ?: return
        val topKey = listOf(
            warm.releaseId.toString(),
            initialPlayBand(warm).orEmpty().lowercase(),
            warmAudio.orEmpty().lowercase(),
            scope?.first?.toString().orEmpty(),
            scope?.second?.toString().orEmpty(),
        ).joinToString("|")
        if (preresolveJob?.isActive == true && preresolveTopKey == topKey) {
            Log.d(
                "DetailApiCount",
                "topLinkJoin releaseId=${warm.releaseId} key=$topKey",
            )
            return
        }
        preresolveTopKey = topKey
        // Shared store race: adopt-or-start in startDetailMintRace,
        // never cancel a Home warm this title is about to join.
        prewarmMint = null
        // A new warm means the old inline copy may name another
        // title/episode: drop it until this warm publishes its own.
        if (_uiState.value.inlinePreview != null) {
            _uiState.update { it.copy(inlinePreview = null) }
        }
        preresolveJob?.cancel()
        previewSeedGate.cancel()
        preresolvedReleaseId = null
        preresolvedResult = null
        preresolvedAtMs = null
        preresolvedGeneration = null
        preresolveJob = viewModelScope.launch {
            val generationAtStart = CacheGeneration.current
            val result = fetchPlayV2Bundle(warm, initialPlayBand(warm)) ?: return@launch
            if (result.bundle.renditions.isEmpty() && result.recipes.isEmpty()) return@launch
            preresolvedReleaseId = warm.releaseId
            preresolvedResult = result
            preresolvedAtMs = System.currentTimeMillis()
            preresolvedGeneration = generationAtStart
            if (detailPrewarmStartAllowed(
                    prewarmHaltedForPlay, prewarmExceptReleaseId,
                    warm.releaseId, seed = false,
                )
            ) {
                startDetailMintRace(warm, result)
            }
            // No recipes = no mint race: the bundle rendition itself
            // is the inline copy (our redirector handle, same copy
            // Play starts). Recipe titles publish from the mint
            // winner in startDetailMintRace instead.
            if (result.recipes.isEmpty() && detailPrewarmStartAllowed(
                    prewarmHaltedForPlay, prewarmExceptReleaseId,
                    warm.releaseId, seed = false,
                )
            ) {
                publishBundleInlinePreview(warm, result)
            }
            // Pre-resolve better (2026-11-13): the bundle itself is ready
            // immediately — Play reuses it at once. The byte seed is not
            // immediate any more: the gate waits out the linger and
            // re-checks this bundle is still current and the device is
            // still on Wi-Fi before a single byte moves.
            // Owner 04:20 PKT: mobile seeds too, small first-seed
            // window only; Wi-Fi takes the same bounded seed.
            if (connectivityProbe.current() != NetworkClass.NONE &&
                detailPrewarmStartAllowed(
                    prewarmHaltedForPlay, prewarmExceptReleaseId,
                    warm.releaseId, seed = true,
                )
            ) {
                previewSeedGate.schedule(
                    stillWanted = {
                        shouldSeedAfterLinger(
                            preresolvedReleaseId,
                            preresolvedAtMs,
                            warm.releaseId,
                            connectivityProbe.current() != NetworkClass.NONE,
                            System.currentTimeMillis(),
                            cachedGeneration = preresolvedGeneration,
                            currentGeneration = CacheGeneration.current,
                        )
                    },
                    seed = { seedPreviewTopLink(warm, result) },
                )
            }
        }
    }

    /**
     * Detail mint race: start minting best+2 as soon as the bundle lands.
     * Silent on failure — Play then races fresh exactly as before. No URL
     * is ever logged; host + timing only, for debug proof.
     */
    private fun detailMintScopeKey(print: RankedPrint): String? {
        val post = _uiState.value.post
        return mintWarmScopeKey(
            workId, post?.id, print.season, print.episodeFrom)
    }

    private suspend fun startDetailMintRace(print: RankedPrint, result: V2PlayResult) {
        val plan = result.recipePlan().withSubtitlePreference() ?: return
        val racePlan = plan.copy(recipes = plan.ordered().take(PREWARM_MINT_MAX_RECIPES))
        if (racePlan.recipes.isEmpty()) return
        val scopeKey = detailMintScopeKey(print)
        val key = prewarmMintKey(
            print.releaseId, racePlan.band,
            racePlan.recipes.map { it.recipeId }, CacheGeneration.current,
            scopeKey = scopeKey,
            audioKey = racePlan.wantedAudioLanguages()
                .sorted().joinToString(",").takeIf { it.isNotEmpty() },
            subtitleKey = racePlan.subtitleLanguage,
            protocolCopyKey = racePlan.protocol)
        if (prewarmMint?.key == key) return
        // Home top-titles warm: if Home already raced this print at a
        // compatible band, adopt that race — Play joins the winner
        // instead of paying a second mint. Otherwise register this
        // Detail race in the shared store so a return visit joins it.
        val entry = MintWarmStore.startOrJoin(
            releaseId = print.releaseId,
            plan = racePlan,
            source = MintWarmSource.DETAIL,
            runner = recipeRunner(
                com.raddstream.app.player.recipe
                    .prewarmProbeSeedBytes(
                        onWifi = onWifi,
                        metered = connectivityProbe.isMetered(),
                        dataSaver = dataSaver,
                    ),
            ),
            // Owner 04:20 PKT: all-band warm races on mobile
            // too (probe seed is head bytes only, metered seed
            // gate stays on the byte-seed path below).
            autoRace = isAutoPlay(null),
            autoMaxHeight = autoRaceMaxHeight(),
            scopeKey = scopeKey,
        ) ?: return
        prewarmMint = PrewarmMint(
            key = entry.key,
            releaseId = entry.releaseId,
            band = entry.band,
            startedAtMs = entry.startedAtMs,
            runner = entry.runner,
            deferred = entry.deferred,
            mintedAtMs = entry.mintedAtMs,
            source = entry.source,
            generation = entry.generation,
            scopeKey = entry.scopeKey,
        )
        Log.i("DetailMintRace", "adoptOrStart source=" + entry.source +
            " release=" + print.releaseId +
            " band=" + (entry.band ?: "auto") + " recipes=" + entry.recipeIds.size)
        // Detail inline player: observe the SAME race Play joins —
        // no second mint, no extra host load. The winner publishes
        // as the muted inline preview; an all-failed race publishes
        // nothing and Play still races fresh exactly as before.
        val raceKey = entry.key
        viewModelScope.launch {
            val attempt = try {
                entry.deferred.await()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            val minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
                ?: return@launch
            // Still this title's current race, still fresh, not
            // kids-blocked: a stale winner never previews.
            if (prewarmMint?.key != raceKey) return@launch
            if (minted.requiresRefresh(System.currentTimeMillis())) return@launch
            val protocol = minted.recipe.protocol ?: result.protocol
            if (!detailInlinePreviewAllowed(
                    kidsBlocked = _uiState.value.kidsBlocked,
                    url = minted.fileUrl,
                    protocol = protocol,
                    hasDrm = false,
                )
            ) return@launch
            _uiState.update {
                it.copy(
                    actionMessage = actionMessageAfterPlayableProof(it.actionMessage, playableProof = true),
                    inlinePreview = DetailInlinePreview(
                        url = minted.fileUrl,
                        headers = minted.headers,
                        protocol = protocol,
                        releaseId = print.releaseId,
                        autoplayAllowed = DataSaver.autoplayAllowed(
                            autoplayOn = false, // Rehan: Detail never autoplays, silent warm only
                            dataSaver = dataSaver,
                            onWifi = onWifi,
                        ),
                        subtitles = recipeSubtitleTracks(minted.recipe),
                        subtitleLanguage = LanguageDefaults.effectiveSubtitleLanguage(
                            storedSubtitleLanguage, userRegion,
                        ),
                        audioLanguage = effectiveDetailAudioPick(),
                        provenAudioLanguages = mintedProvenAudioLanguages(minted.recipe),
                        recipeId = minted.recipe.recipeId,
                        host = minted.recipe.host,
                        band = minted.band,
                        season = print.season,
                        episode = print.episodeFrom,
                        durationMs = detailInlineDurationMs(
                            minted.recipe.durationS,
                            minted.recipe.expectedRuntimeS,
                            minted.recipe.durationTier(),
                            _uiState.value.post?.episodeGuide?.firstOrNull {
                                it.season == print.season &&
                                    it.episode == print.episodeFrom
                            }?.runtimeMinutes,
                            _uiState.value.post?.runtimeMinutes,
                        ),
                    ),
                )
            }
            if (_uiState.value.inlinePreview?.durationMs == 0L) {
                probeInlineDuration(
                    minted.fileUrl, minted.headers,
                    print.season, print.episodeFrom, minted.recipe.recipeId,
                )
            }
        }
    }


    /** Poster total probe: fallback only when no known duration. */
    private fun probeInlineDuration(
        url: String,
        headers: Map<String, String>,
        season: Int?,
        episode: Int?,
        recipeId: String?,
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val probeStartMs = android.os.SystemClock.elapsedRealtime()
            var dur = runCatching {
                val r = android.media.MediaMetadataRetriever()
                try {
                        r.setDataSource(
                            url,
                            com.raddstream.app.http.HttpHeaders
                                .sanitize(headers),
                        )
                    r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } finally { runCatching { r.release() } }
            }.getOrDefault(0L)
            if (dur <= 0L && url.contains(".m3u8")) {
                // HLS: retriever returns 0; sum EXTINF of media playlist.
                dur = runCatching {
                    fun fetch(u: String): String {
                        val startedMs = android.os.SystemClock.elapsedRealtime()
                        val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                        com.raddstream.app.http.HttpHeaders
                            .sanitize(headers)
                            .forEach { (k, v) ->
                                c.setRequestProperty(k, v)
                            }
                        if ("user-agent" in com.raddstream.app.http
                                .HttpHeaders.removedNames(headers)
                        ) {
                            c.setRequestProperty("User-Agent", "")
                        }
                        c.connectTimeout = 5000; c.readTimeout = 5000
                        try {
                            val code = c.responseCode
                            DiagnosticsBus.recordRawHttp(
                                door = "trailer", method = "GET", status = code,
                                durationMs = android.os.SystemClock.elapsedRealtime() - startedMs,
                                requestHeaderNames = headers.keys,
                                responseHeaderNames = c.headerFields.keys.filterNotNull(),
                            )
                            return c.inputStream.use { stream ->
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                while (true) {
                                    val n = stream.read(buf)
                                    if (n < 0) break
                                    if (out.size() + n > 1_000_000) {
                                        throw java.io.IOException("playlist too large")
                                    }
                                    out.write(buf, 0, n)
                                }
                                out.toString(Charsets.UTF_8.name())
                            }
                        } catch (e: Exception) {
                            DiagnosticsBus.recordRawHttp(
                                door = "trailer", method = "GET", status = null,
                                durationMs = android.os.SystemClock.elapsedRealtime() - startedMs,
                                requestHeaderNames = headers.keys,
                                failureClass = e::class.java.simpleName,
                            )
                            throw e
                        }
                    }
                    var body = fetch(url)
                    if (body.contains("#EXT-X-STREAM-INF")) {
                        val variant = body.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                        if (variant != null) body = fetch(java.net.URL(java.net.URL(url), variant.trim()).toString())
                    }
                    val totalS = Regex("#EXTINF:([0-9.]+)").findAll(body).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }
                    (totalS * 1000).toLong()
                }.getOrDefault(0L)
            }
            Log.d(
                "DetailApiCount",
                "contentDurationMs=$dur probeElapsedMs=" +
                    (android.os.SystemClock.elapsedRealtime() - probeStartMs) +
                    " source=probe",
            )
            if (dur > 0L) _uiState.update { st ->
                val prev = st.inlinePreview
                if (prev != null && prev.url == url &&
                    prev.durationMs == 0L &&
                    prev.season == season && prev.episode == episode &&
                    prev.recipeId == recipeId
                ) {
                    st.copy(inlinePreview = prev.copy(durationMs = dur))
                } else st
            }
        }
    }

    /**
     * Inline winner stall (31 Dec 2026, Avengers: Doomsday): the
     * minted winner rendered a frame then never advanced, and the
     * inline player has no service watchdog to hop copies. Abandon
     * that recipe and mint the NEXT recipe in the same plan
     * (stalled ids excluded), publishing it as the new inline copy;
     * the hero's pending-start then plays it under the same Play
     * tap. No next recipe / all fail: clear the preview so the hero
     * falls back to its Play/Retry doors instead of a frozen frame.
     * Synchronous clear first: the hero must not re-start the
     * stalled copy while the next mint runs.
     */
    /*
     * Learned inline duration write-back (2 Jan 2027, 3 Idiots):
     * the poster/download sheet painted catalog runtime 2 h 44 m
     * while the inline player, after its first frame, showed the
     * print's real 2:51:12 in the same frame. The player already
     * knows the truth; publish it into the preview so every
     * Detail surface converges on one total. Identity-guarded:
     * only the exact preview copy on screen may be corrected.
     */
    fun onInlineLearnedDuration(
        releaseId: Int,
        season: Int?,
        episode: Int?,
        durationMs: Long,
    ) {
        _uiState.update { st ->
            val prev = st.inlinePreview ?: return@update st
            if (prev.releaseId != releaseId || prev.season != season ||
                prev.episode != episode
            ) return@update st
            if (!learnedInlineDurationAccepted(
                    prev.durationMs, durationMs, episode != null,
                )
            ) return@update st
            st.copy(inlinePreview = prev.copy(durationMs = durationMs))
        }
    }

    fun onInlinePreviewStalled() {
        val stalled = _uiState.value.inlinePreview ?: return
        stalled.recipeId?.takeIf { it.isNotBlank() }?.let {
            inlineStalledRecipeIds += it
        }
        _uiState.update { it.copy(inlinePreview = null) }
        inlineStallJob?.cancel()
        inlineStallJob = viewModelScope.launch {
            try {
                val print = _uiState.value.layout?.let { layout ->
                    inlineTransferPrint(layout, stalled.releaseId)
                }
                val cached = preresolvedResult?.takeIf {
                    preresolvedReleaseId == stalled.releaseId
                }
                val result = cached ?: print?.let {
                    fetchPlayV2Bundle(it, initialPlayBand(it))
                }
                val plan = result?.recipePlan()?.withSubtitlePreference()
                if (print == null || result == null || plan == null ||
                    plan.recipes.isEmpty()
                ) {
                    Log.w("DetailMintRace", "inline stall: no next recipe plan")
                    return@launch
                }
                val attempt = recipeRunner().mintFrom(
                    plan,
                    startRecipeId = null,
                    triedIds = inlineStalledRecipeIds.toSet(),
                )
                val minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
                if (minted == null) {
                    Log.w("DetailMintRace", "inline stall: next recipes all failed")
                    return@launch
                }
                // Title/scope may have moved while minting: never
                // publish a copy for a print no longer on screen.
                val current = _uiState.value
                if (current.post == null || current.inlinePreview != null) {
                    return@launch
                }
                val protocol = minted.recipe.protocol ?: result.protocol
                if (!detailInlinePreviewAllowed(
                        kidsBlocked = current.kidsBlocked,
                        url = minted.fileUrl,
                        protocol = protocol,
                        hasDrm = false,
                    )
                ) return@launch
                Log.i(
                    "DetailMintRace",
                    "inline stall skip host=" + (stalled.host ?: "?") +
                        " -> host=" + (minted.recipe.host ?: "?"),
                )
                _uiState.update {
                    it.copy(
                        inlinePreview = DetailInlinePreview(
                            url = minted.fileUrl,
                            headers = minted.headers,
                            protocol = protocol,
                            releaseId = print.releaseId,
                            autoplayAllowed = false,
                            subtitles = recipeSubtitleTracks(minted.recipe),
                            subtitleLanguage = LanguageDefaults
                                .effectiveSubtitleLanguage(
                                    storedSubtitleLanguage, userRegion,
                                ),
                            audioLanguage = effectiveDetailAudioPick(),
                            provenAudioLanguages =
                                mintedProvenAudioLanguages(minted.recipe),
                            recipeId = minted.recipe.recipeId,
                            host = minted.recipe.host,
                            band = minted.band,
                            season = print.season,
                            episode = print.episodeFrom,
                            durationMs = stalled.durationMs.takeIf { d -> d > 0L }
                                ?: detailInlineDurationMs(
                                    minted.recipe.durationS,
                                    minted.recipe.expectedRuntimeS,
                                    minted.recipe.durationTier(),
                                    null,
                                    current.post?.runtimeMinutes,
                                ),
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w("DetailMintRace", "inline stall skip failed: " +
                    e::class.java.simpleName)
            }
        }
    }

    /**
     * Bundle-copy inline preview for no-recipe titles: first
     * rendition with a real address, same entitlement-gated print
     * the warm chose. DRM/page copies are refused by the gate.
     */
    private fun publishBundleInlinePreview(print: RankedPrint, result: V2PlayResult) {
        val rendition = result.bundle.renditions.firstOrNull {
            detailInlinePreviewAllowed(
                kidsBlocked = _uiState.value.kidsBlocked,
                url = it.playUrl,
                protocol = it.protocol.wire.takeIf { wire -> wire != "unknown" }
                    ?: result.protocol,
                hasDrm = !it.decrypt.isNullOrBlank(),
            )
        } ?: return
        _uiState.update {
            it.copy(
                actionMessage = actionMessageAfterPlayableProof(it.actionMessage, playableProof = true),
                inlinePreview = DetailInlinePreview(
                    url = rendition.playUrl.orEmpty(),
                    headers = rendition.headers,
                    protocol = rendition.protocol.wire.takeIf { it != "unknown" }
                        ?: result.protocol,
                    releaseId = print.releaseId,
                    autoplayAllowed = DataSaver.autoplayAllowed(
                        autoplayOn = false, // Rehan: Detail never autoplays, silent warm only
                        dataSaver = dataSaver,
                        onWifi = onWifi,
                    ),
                    subtitles = rendition.tracks.mapNotNull { track ->
                        val url = track.url?.trim()?.takeIf { it.isNotEmpty() }
                            ?: return@mapNotNull null
                        SubtitleTrackInfo(
                            language = track.language,
                            url = url,
                            format = track.format,
                            isDefault = track.isDefault,
                            forced = track.forced,
                        )
                    },
                    subtitleLanguage = LanguageDefaults.effectiveSubtitleLanguage(
                        storedSubtitleLanguage, userRegion,
                    ),
                    audioLanguage = effectiveDetailAudioPick(),
                    // Bundle rendition carries no audio track truth:
                    // provenAudioLanguages stays empty (Loading…).
                    band = result.band ?: rendition.qualityLabel.takeIf { it.isNotBlank() },
                    season = print.season,
                    episode = print.episodeFrom,
                    host = rendition.host,
                    durationMs = detailInlineDurationMs(
                        null, null, 1,
                        _uiState.value.post?.episodeGuide?.firstOrNull {
                            it.season == print.season &&
                                it.episode == print.episodeFrom
                        }?.runtimeMinutes,
                        _uiState.value.post?.runtimeMinutes,
                    ),
                ),
            )
        }
        if (_uiState.value.inlinePreview?.durationMs == 0L) {
            probeInlineDuration(
                rendition.playUrl.orEmpty(), rendition.headers,
                print.season, print.episodeFrom, null,
            )
        }
    }

    /**
     * Play join: reuse the Detail-open mint when it is the same print,
     * band and best+2 set. In-flight mints are awaited (join, never a
     * duplicate race); a finished mint is reused only while fresh.
     * Returns null on any mismatch/staleness so Play races fresh.
     */
    private suspend fun joinDetailMintRace(
        print: RankedPrint,
        plan: RecipePlan,
        inlineTransfer: Boolean = false,
        exactRecipeId: String? = null,
        explicitBand: String? = null,
    ): Pair<RecipeRunner.MintAttempt, RecipeRunner>? {
        val wantedScopeKey = detailMintScopeKey(print)
        val holder = prewarmMint ?: MintWarmStore.peek(
            print.releaseId, adopt = true, scopeKey = wantedScopeKey,
        )?.let { entry ->
            PrewarmMint(
                key = entry.key,
                releaseId = entry.releaseId,
                band = entry.band,
                startedAtMs = entry.startedAtMs,
                runner = entry.runner,
                deferred = entry.deferred,
                mintedAtMs = entry.mintedAtMs,
                source = entry.source,
            generation = entry.generation,
            scopeKey = entry.scopeKey,
            ).also { prewarmMint = it }
        } ?: return null
        // Detail lane: Play's plan is the bundle plan MERGED with the
        // ladder/manual plan, so its best+2 set rarely equals the
        // Detail-open set — exact-key join almost never hit. Join on
        // same print + compatible band; the minted recipe itself is
        // checked against Play's plan below before any reuse.
        if (holder.releaseId != print.releaseId) return null
        // Pre-flip mint never joins Play; race fresh instead.
        // (In-flight Detail mint is VM-private and cannot be
        // cancelled by the repository purge — key/generation
        // miss means Play never joins it; it dies by freshness.)
        if (holder.generation != CacheGeneration.current) return null
        if (exactRecipeId == null && holder.band != null && plan.band != null &&
            holder.band != MintWarmStore.AUTO_RACE_BAND &&
            !sameBand(holder.band, plan.band)) return null
        // Explicit pick joins only a matching/unnamed band: a
        // named non-auto holder at another band never joins, and
        // an auto holder's winner is same-category gated in
        // mintWarmJoinReusable below (explicitBand).
        if (exactRecipeId == null && explicitBand != null &&
            holder.band != null &&
            holder.band != MintWarmStore.AUTO_RACE_BAND &&
            !sameBand(holder.band, explicitBand)) return null
        // No pre-await freshness read: an adopted in-flight race has
        // no mintedAt yet, and the holder snapshot never updates.
        // The post-await policy below reads the mint's own timestamp.
        // Cancellation of Play itself is not a join miss: swallowing
        // it raced fresh (and fetched waves) for a left screen.
        val attempt = try {
            // Bounded join: a hung pre-flip race must not hold Play
            // forever; on timeout race fresh (device flaw 29 Dec 2026).
            withTimeoutOrNull(20_000L) { holder.deferred.await() }
                ?: return null
        } catch (cancelled: CancellationException) {
            // External cancellation (the warm itself was pruned /
            // purged / superseded) is a join miss, not Play dying:
            // only rethrow when THIS caller is cancelled. MintWarm
            // queue await already follows this rule; Play did not.
            if (currentCoroutineContext().isActive) {
                MintWarmStore.recordJoin(hit = false)
                Log.i("DetailMintRace", "join miss warmCancelled freshRace=1")
                return null
            }
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        // Generation recheck: a flip landing while Play awaited
        // must not crown the pre-flip mint (pre-await check alone
        // raced the purge).
        if (holder.generation != CacheGeneration.current) {
            MintWarmStore.recordJoin(hit = false)
            Log.i("DetailMintRace", "join miss generationFlip freshRace=1")
            return null
        }
        // All-failed best+2 / TTL-expired mint: return null so Play
        // races fresh over the full plan (recipes past best+2 included),
        // exactly as the start comment promises. Never a dead end that
        // only exists because Play tapped while the prewarm ran.
        val minted = (attempt as? RecipeRunner.MintAttempt.Minted)?.minted
        if (minted == null || !mintWarmJoinReusable(
                entryReleaseId = holder.releaseId,
                entryBand = holder.band,
                printReleaseId = print.releaseId,
                planBand = plan.band,
                winnerRecipeId = minted.recipe.recipeId,
                planRecipeIds = plan.recipes.map { it.recipeId },
                mintedAtMs = minted.mintedAtMs,
                mintTtlSeconds = minted.recipe.mintTtlSeconds,
                refreshAfterSeconds = minted.recipe.refreshAfterSeconds
                    ?: minted.recipe.expiryRefreshHint?.refreshAfterSeconds,
                refreshBeforeExpirySeconds = minted.recipe.expiryRefreshHint
                    ?.refreshBeforeExpirySeconds,
                nowMs = System.currentTimeMillis(),
                // Auto Play never joins an above-ceiling warm
                // winner; a manual/explicit pick joins as before.
                winnerBand = minted.band,
                autoMaxHeight = if (isAutoPlay(null)) autoRaceMaxHeight() else null,
                inlineTransfer = inlineTransfer,
                exactRecipeId = exactRecipeId,
                entryScopeKey = holder.scopeKey,
                wantedScopeKey = wantedScopeKey,
                winnerAudioLanguages =
                    mintWarmWinnerAudioLanguages(minted.recipe),
                winnerAudioTruth = minted.recipe.audioTruth,
                wantedAudioLanguages = plan.wantedAudioLanguages(),
                winnerSubtitleLanguages =
                    mintWarmWinnerSubtitleLanguages(minted.recipe),
                winnerSubtitleTruth = minted.recipe.subtitleTruth,
                wantedSubtitleLanguage = plan.subtitleLanguage,
                winnerProtocol = minted.recipe.protocol,
                planProtocol = plan.protocol,
                winnerCopyId = minted.recipe.copyId,
                planCopyIds = plan.recipes.map { it.copyId },
                explicitBand = explicitBand,
            )) {
            MintWarmStore.recordJoin(hit = false)
            Log.i("DetailMintRace", "join miss allFailedOrExpired freshRace=1")
            return null
        }
        MintWarmStore.recordJoin(hit = true)
        // Probe head span on disk before the player opens the
        // winner URL — no moov/head refetch.
        if (minted.probeHeadCacheSafe) {
            PlaybackCache.writeHeadBytes(
                appContext, minted.fileUrl,
                minted.probeHeadBytes, minted.probeTotalBytes,
            )
        }
        Log.i("DetailMintRace", "join hit source=" + holder.source +
            " host=" + (minted.recipe.host ?: "?") + " minted=true")
        // A Home warm ran on a reporter-less runner; the played
        // report must still reach ranking, so Detail joins with its
        // own runner. A Detail race keeps the runner that minted.
        val joinRunner = if (holder.source == MintWarmSource.HOME) recipeRunner() else holder.runner
        return attempt to joinRunner
    }

    /**
     * S-11 — bind the player while the viewer is still on the detail page.
     * Building a [MediaController] starts the [PlaybackService] and builds
     * its ExoPlayer in `onCreate`, so the Play tap no longer pays the cold
     * service-bind + player-build wait (~0.3–0.8 s). Same token and builder
     * [PlayerViewModel.connectController] uses; this controller never plays
     * anything, never attaches a listener, and never touches playback
     * state — it only holds the binding until [onCleared] releases it, so
     * the Player's own controller takes over a service that is already
     * warm. Once per ViewModel: a reload of the same title reuses the
     * binding it already holds. Silent on any failure — a warm-up that
     * fails leaves Play exactly as it was.
     */
    @OptIn(UnstableApi::class)
    private fun prewarmPlayer() {
        if (prewarmStarted || prewarmReleased) return
        prewarmStarted = true
        runCatching {
            val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
            val future = MediaController.Builder(appContext, token).buildAsync()
            future.addListener({
                try {
                    val controller = future.get()
                    if (prewarmReleased) {
                        controller.release()
                    } else {
                        prewarmController = controller
                    }
                } catch (t: Throwable) {
                    Log.e("DetailViewModel", "Player pre-warm bind failed", t)
                }
            }, ContextCompat.getMainExecutor(appContext))
        }
    }

    /**
     * S-11 — the fresh pre-resolved bundle for this print, top slot first
     * then the rung map: the one lookup [playPrint] makes, so a tap on any
     * pre-resolved print reuses its bundle. The freshness rule is the
     * top link's own ([isPreresolveFresh]) in both slots — a rung bundle
     * is never reused past its window, it just falls back to a fresh call.
     */
    private fun freshPreresolved(releaseId: Int, nowMs: Long = System.currentTimeMillis()): V2PlayResult? {
        preresolvedResult.takeIf {
            isPreresolveFresh(
                preresolvedReleaseId, preresolvedAtMs, releaseId, nowMs,
                cachedGeneration = preresolvedGeneration,
                currentGeneration = CacheGeneration.current,
            )
        }?.let { return it }
        return preresolvedRungs[releaseId]
            ?.takeIf {
                isPreresolveFresh(
                    releaseId, it.atMs, releaseId, nowMs,
                    cachedGeneration = it.generation,
                    currentGeneration = CacheGeneration.current,
                )
            }
            ?.result
    }

    /**
     * S-11 — pre-resolve every ladder rung besides the top one, plus the
     * next episode's ladder, and keep the 120 s window fresh while the
     * page is open. One sequential job, so the server never sees a burst:
     * each print's bundle lands in the map as it arrives, and a Play tap
     * mid-pass already reuses the rungs that landed. A reload cancels the
     * old pass and clears the map — a new title never serves the old
     * title's bundles. Silent throughout: any failure just leaves that
     * rung to resolve at Play time, exactly as today.
     */
    private fun preresolveOtherRungs() {
        preresolveRungsJob?.cancel()
        preresolvedRungs.clear()
        warmedRungHandles.clear()
        preresolveRefreshCount = 0
        preresolveRungsJob = viewModelScope.launch {
            preresolveJob?.join()
            preresolveRungPass()
            // The window refresh: re-run the pass while the page is open,
            // at most [PRERESOLVE_MAX_REFRESHES] times. A pass only
            // re-resolves a print whose bundle aged past the refresh
            // point — a fresh one is skipped, never re-asked.
            repeat(PRERESOLVE_MAX_REFRESHES) {
                delay(PRERESOLVE_REFRESH_AFTER_MS)
                if (!preresolveNeedsRefresh()) return@repeat
                preresolveRefreshCount++
                refreshTopPreresolve()
                preresolveRungPass()
            }
        }
    }

    /** S-11 — the refresh fires when any bundle this page holds aged out. */
    private fun preresolveNeedsRefresh(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (preresolvedAtMs != null &&
            preresolvedGeneration != CacheGeneration.current) return true
        if (shouldRefreshPreresolve(preresolvedAtMs, nowMs)) return true
        return preresolvedRungs.values.any {
            it.generation != CacheGeneration.current ||
                shouldRefreshPreresolve(it.atMs, nowMs)
        }
    }

    /**
     * S-11 — one rung pass: the other bands' prints, the next episode's
     * print when it is known, and the ladder handles the rung taps
     * themselves navigate on. Sequential and skipping anything already
     * fresh — a refresh pass re-asks only what aged out.
     */
    private suspend fun preresolveRungPass() {
        val layout = _uiState.value.layout ?: return
        val topId = preresolvedReleaseId
            ?: bestPlayablePrintOf(layout, premiumAccess, freeQualityCap)?.releaseId
        // Rehan race: season open warms E1..E7 in order; if E6 is
        // current, neighbours E7 then E5 jump first. Sequential,
        // fresh prints skipped, current top already resolved first.
        val raceScope = primaryScope(layout, _uiState.value)
        val raceOrder = raceScope?.let { (season, episode) ->
            val total = layout.seasons.firstOrNull { it.number == season }?.episodes?.size ?: 0
            episodeRaceOrder(episode, total)
        } ?: emptyList()
        val raceStartMs = SystemClock.elapsedRealtime()
        if (raceScope != null) {
            Log.i("EpisodeRace", "start season=${raceScope.first} current=${raceScope.second} order=$raceOrder")
        }
        suspend fun raceEpisodes(eps: List<Int>) {
            val (season, _) = raceScope ?: return
            for (ep in eps) {
                val print = episodePlayPrint(layout, season, ep)
                if (print == null) { Log.i("EpisodeRace", "ep=$ep skip=no-print"); continue }
                if (print.releaseId == topId) {
                    Log.i("EpisodeRace", "ep=$ep skip=current")
                    continue
                }
                val t0 = SystemClock.elapsedRealtime()
                val ok = preresolveRungPrint(print)
                Log.i(
                    "EpisodeRace",
                    "ep=$ep release=${print.releaseId} offsetMs=${t0 - raceStartMs} " +
                        "durationMs=${SystemClock.elapsedRealtime() - t0} ok=$ok",
                )
            }
        }
        // Neighbours first, then far E1..E7, then lazy rung/next
        // warms: second quality never starves episodes or current.
        raceEpisodes(raceOrder.filter { raceScope != null && kotlin.math.abs(it - raceScope.second) == 1 })
        raceEpisodes(raceOrder.filter { raceScope == null || kotlin.math.abs(it - raceScope.second) != 1 })
        for (print in rungPrintsToPreresolve(layout, premiumAccess, freeQualityCap, excludeReleaseId = topId)) {
            preresolveRungPrint(print)
        }
        // Next episode is the +1 neighbour when a race scope
        // exists; asking it again was a second bundle for nothing.
        if (raceScope == null) {
            nextEpisodePrintToPreresolve(layout, _uiState.value.nextEpisode, premiumAccess, freeQualityCap)?.let {
                preresolveRungPrint(it)
            }
        }
        if (raceScope != null) {
            Log.i("EpisodeRace", "done totalMs=${SystemClock.elapsedRealtime() - raceStartMs}")
        }
        for (handle in rungWarmHandles(videoScopeLadder(), premiumAccess, freeQualityCap)) {
            warmRungHandle(handle)
        }
    }

    /**
     * S-11 — pre-resolve one rung print: same call and ceiling as the top
     * link, stored in the rung map only on a non-empty answer, so a failed
     * or empty resolve leaves nothing stale behind. The winner's handle is
     * warmed too — the player's redirector then 302s from the banked
     * answer instead of live-resolving at load. A print already fresh (or
     * already in flight from a concurrent pass) is skipped, never re-asked.
     */
    private suspend fun preresolveRungPrint(print: RankedPrint): Boolean {
        if (!preresolvingReleaseIds.add(print.releaseId)) return false
        try {
            if (freshPreresolved(print.releaseId) != null) return true
            // One bundle per release: rung/episode asks use the
            // same initial band as the top link, so they join/
            // cache-hit instead of a second quality wire call.
            val generationAtStart = CacheGeneration.current
            val result = fetchPlayV2Bundle(print, initialPlayBand(print)) ?: return false
            if (result.bundle.renditions.isEmpty() && result.recipes.isEmpty()) return false
            preresolvedRungs[print.releaseId] = PreresolvedRung(
                result, System.currentTimeMillis(), generationAtStart)
            result.bundle.renditions.firstOrNull()?.streamId
                ?.takeIf { it.isNotBlank() }
                ?.let { warmRungHandle(it) }
            return true
        } finally {
            preresolvingReleaseIds.remove(print.releaseId)
        }
    }

    /**
     * S-11 — renew the top link's bundle without touching its byte seed:
     * the load-time seed already ran for this print, so a refresh only
     * rewrites the three top-slot fields Play reads. A still-fresh top
     * bundle is left alone; a failed refresh leaves the old bundle in
     * place until it ages out, exactly as a failed first resolve does.
     */
    private suspend fun refreshTopPreresolve() {
        val layout = _uiState.value.layout ?: return
        val warm = bestPlayablePrintOf(layout, premiumAccess, freeQualityCap)
            ?.let { playStartPrint(layout, it, premiumAccess, freeQualityCap) } ?: return
        if (freshPreresolved(warm.releaseId) != null) return
        val generationAtStart = CacheGeneration.current
        val result = fetchPlayV2Bundle(warm, initialPlayBand(warm)) ?: return
        if (result.bundle.renditions.isEmpty() && result.recipes.isEmpty()) return
        preresolvedReleaseId = warm.releaseId
        preresolvedResult = result
        preresolvedAtMs = System.currentTimeMillis()
        preresolvedGeneration = generationAtStart
        startDetailMintRace(warm, result)
    }

    /**
     * S-11 — warm one redirector handle the way the Live TV and Downloads
     * warms do: a metadata-only `resolveStream` that makes the server
     * live-resolve and bank the answer, so the player's 302 comes from
     * cache. Deduped and capped ([PRERESOLVE_MAX_WARM_HANDLES]); a failed
     * warm marks nothing, so the refresh may retry it. Silent — Play
     * still works, it just waits on the first bytes again.
     */
    private suspend fun warmRungHandle(handle: String) {
        joinWarmRungHandle(handle)
    }

    /**
     * Join-or-start the handle warm. The Deferred lives on viewModelScope,
     * so cancelling the rung pass at Play time never kills a warm Play is
     * joining, and a second caller never fires a duplicate resolve.
     */
    private fun joinWarmRungHandle(handle: String): Deferred<Boolean>? {
        if (handle.isBlank() || handle in warmedRungHandles) return null
        warmHandleInFlight[handle]?.let { return it }
        if (warmedRungHandles.size + warmHandleInFlight.size >= PRERESOLVE_MAX_WARM_HANDLES) return null
        return viewModelScope.async {
            val warmed = runCatching {
                withTimeout(PRERESOLVE_HANDLE_WARM_TIMEOUT_MS) { catalogRepository.resolveStream(handle) }
            }.isSuccess
            if (warmed) warmedRungHandles += handle
            warmed
        }.also { d ->
            warmHandleInFlight[handle] = d
            d.invokeOnCompletion {
                if (warmHandleInFlight[handle] === d) warmHandleInFlight.remove(handle)
            }
        }
    }

    /**
     * S-11 — pre-resolve the next episode's print once it is known. The
     * load-time rung pass runs before resume lands, so the next episode is
     * usually still unknown then; resume landing is the moment it becomes
     * known, and this is the same hook the download re-prepare uses. A
     * target that did not move, or is already fresh, costs no call.
     */
    private fun maybePreresolveNextEpisode() {
        // Resume landing after a Play tap must not start a fresh
        // next-episode warm beside playback.
        if (prewarmHaltedForPlay) return
        val layout = _uiState.value.layout ?: return
        val print = nextEpisodePrintToPreresolve(layout, _uiState.value.nextEpisode, premiumAccess, freeQualityCap)
            ?: return
        if (freshPreresolved(print.releaseId) != null) return
        viewModelScope.launch { preresolveRungPrint(print) }
    }

    /**
     * Verified-only downloads (Dec 2026): pre-verify this title's download
     * link in the background, as soon as the detail loads. The print is the
     * one the Download button would save ([downloadPreparePrint]); the call
     * is bounded by [DOWNLOAD_PREPARE_TIMEOUT_MS] (12 s — "Preparing…"
     * must never sit past 12 s), and ANY failure — error, timeout, empty answer —
     * lands as [DownloadPrepareState.None]: a calm disabled "No download
     * available", never a toast, a popup, or a post-tap error. A reload or
     * a new title cancels the in-flight call; Kids Mode never fires one
     * (downloads are locked there, and the legacy rules already disable
     * the button). Play is untouched — this only ever gates Download.
     *
     * Season-scope prepare (Dec 2026): a series' prepare is the season's,
     * not just the next episode's. When the next episode has no verified
     * copy, the prepare probes the season's other episodes in order
     * ([seasonFallbackPrints], at most [SEASON_PREPARE_MAX_PROBES] extra
     * calls in parallel, inside the same ceiling) until one verifies — the
     * season then reads Ready with that episode's qualities, and the
     * sheet offers the whole season. When no episode verifies, the
     * verdict is honestly None: a season with no verified copy still
     * says "No verified copy to save right now."
     */
    private fun prepareDownloadForDetail(autoRetry: Boolean = false) {
        if (!autoRetry) downloadNoneAutoRetryScope = null
        downloadPrepareJob?.cancel()
        val state = _uiState.value
        if (state.kidsMode) {
            downloadPreparedReleaseId = null
            downloadPreparedScope = null
            _uiState.update { it.copy(downloadPrepare = DownloadPrepareState.NotStarted) }
            publishPrimaryActions()
            return
        }
        val layout = state.layout ?: run {
            downloadPreparedReleaseId = null
            downloadPreparedScope = null
            _uiState.update { it.copy(downloadPrepare = DownloadPrepareState.NotStarted) }
            publishPrimaryActions()
            return
        }
        // The prepare follows the picked band: a 720p pick verifies the
        // 720p print, not the top print (6 Dec 2026 — the fixed print
        // queued the 4K copy for a 720p pick). Auto / no pick keeps the
        // old behaviour (best print).
        val print = downloadPreparePrint(
            layout,
            state.nextEpisode,
            premiumAccess,
            freeQualityCap,
            band = state.selectedBand,
        )
        if (print == null && !(layout.isSeriesLike && state.nextEpisode != null)) {
            downloadPreparedReleaseId = null
            downloadPreparedScope = null
            _uiState.update { it.copy(downloadPrepare = DownloadPrepareState.NotStarted) }
            publishPrimaryActions()
            return
        }
        downloadPreparedReleaseId = print?.releaseId
        val capturedPrepareScope = downloadPrepareScopeKey(state, print?.releaseId)
        downloadPreparedScope = capturedPrepareScope
        _uiState.update { it.copy(downloadPrepare = DownloadPrepareState.Loading) }
        publishPrimaryActions()
        downloadPrepareJob = viewModelScope.launch {
            // Exact pick: server hunts one band (6 s). Auto can take
            // 15 s; bound every request separately so a slow pinned
            // copy cannot consume the retry/fallback budget.
            // Same copy Detail=Play=Download: ask prepare for the
            // exact copy the selector/Play would take at the
            // remembered quality (title 1: copy_id 1), not any
            // same-band copy the server ranks first.
            val selectedCopyId = directDownloadOption(
                selectorLadder(), state.selectedBand, premiumAccess,
                freeQualityCap, dataSaver, onWifi,
            )?.copyId
            val pickedBand = state.selectedBand?.takeIf {
                it != LadderForScope.AUTO && it.isNotBlank() &&
                    it.lowercase() !in setOf("unspecified", "unknown", "standard")
            }
            // Team B (APK4480): prepare verifies EVERY band. Keep the
            // all-bands search so the sheet can offer every verified
            // quality; one request gets 16 s and the full bounded
            // pinned/unpinned/season-or-movie chain gets 20 s total
            // (27 Dec: 52 s silent grey rejected; visible None after cap).
            val verdict = withTimeoutOrNull(20_000L) {
                suspend fun prepare(releaseId: Int, guideUnitId: Int?, copyId: Long? = null) =
                    withTimeoutOrNull(16_000L) {
                        catalogRepository.prepareDownload(
                            releaseId,
                            // Guide unit IDs belong to the legacy namespace
                            // even when the enclosing work has a catalog ID.
                            legacyReleaseId = releaseIdUsesLegacyNamespace(workId, guideUnitId),
                            quality = null,
                            copyId = copyId,
                        )?.takeIf { it.ok }?.qualities.orEmpty()
                    }.also {
                        if (it == null) {
                            android.util.Log.w(
                                "DetailDownload",
                                "prepare request timed out releaseId=$releaseId",
                            )
                        }
                    }.orEmpty()

                val first = if (print == null) emptyList() else {
                    prepare(print.releaseId, print.guideUnitId, selectedCopyId)
                }
                val firstFiltered = filterPreparedQualitiesForBand(first, null)
                if (firstFiltered.isNotEmpty()) {
                    return@withTimeoutOrNull DownloadPrepareState.Ready(
                        qualities = firstFiltered,
                        verifiedEpisode = state.nextEpisode,
                        seasonVerified = layout.isSeriesLike,
                        releaseId = print?.releaseId ?: 0,
                        requestedBand = pickedBand,
                        targetEpisode = state.nextEpisode,
                    )
                }
                // Play-only Play copy (27 Dec 2026): the pinned
                // probe asked for the exact Play copy; when that
                // copy is can_download=false the answer filters
                // empty, and the fallbacks below skip this print
                // entirely — Download greyed forever while a
                // downloadable copy of the same print/episode was
                // never asked about. Retry the SAME print once
                // unpinned before falling back.
                if (print != null && selectedCopyId != null) {
                    val unpinned = filterPreparedQualitiesForBand(
                        prepare(print.releaseId, print.guideUnitId),
                        null,
                    )
                    if (unpinned.isNotEmpty()) {
                        return@withTimeoutOrNull DownloadPrepareState.Ready(
                            qualities = unpinned,
                            verifiedEpisode = state.nextEpisode,
                            seasonVerified = layout.isSeriesLike,
                            releaseId = print.releaseId,
                            requestedBand = pickedBand,
                            targetEpisode = state.nextEpisode,
                        )
                    }
                }
                // Season-scope prepare: the next episode has no verified
                // copy, so probe the season's other episodes in order
                // until one verifies. The first hit ends the probe —
                // the verdict is the season's, not a census of it.
                val next = state.nextEpisode
                if (layout.isSeriesLike && next != null) {
                    val season = layout.seasons.firstOrNull { it.number == next.first }
                    if (season != null) {
                        // Launch fix (13 Dec 2026): probe in parallel —
                        // sequential probes multiplied the wait and held
                        // "Preparing…" past 10 s. First verified episode
                        // in season order still wins the verdict.
                        val probes = seasonFallbackPrints(
                            season,
                            next,
                            premiumAccess,
                            freeQualityCap,
                            band = state.selectedBand,
                        ).map { (episode, probePrint) ->
                            async {
                                Triple(
                                    episode,
                                    probePrint.releaseId,
                                    filterPreparedQualitiesForBand(
                                        prepare(probePrint.releaseId, probePrint.guideUnitId),
                                        null,
                                    ),
                                )
                            }
                        }.awaitAll()
                        for ((episode, probeReleaseId, qualities) in probes) {
                            if (qualities.isNotEmpty()) {
                                return@withTimeoutOrNull DownloadPrepareState.Ready(
                                    qualities = qualities,
                                    verifiedEpisode = episode,
                                    seasonVerified = true,
                                    releaseId = probeReleaseId,
                                    requestedBand = pickedBand,
                                    targetEpisode = next,
                                )
                            }
                        }
                    }
                }
                // Movie-scope prepare (13 Dec 2026, Road of Naruto): a
                // movie probed one print only, so one dead copy disabled
                // Download while other qualities could verify. Probe the
                // other whole-work prints in parallel (same ceiling);
                // first verified in rank order wins. Only when every
                // print fails is "No verified copy" the honest verdict.
                if (!layout.isSeriesLike) {
                    val probes = movieFallbackPrints(
                        layout, print?.releaseId ?: 0, premiumAccess, freeQualityCap,
                        band = state.selectedBand,
                    ).map { probePrint ->
                        async {
                            probePrint.releaseId to filterPreparedQualitiesForBand(
                                prepare(probePrint.releaseId, probePrint.guideUnitId),
                                null,
                            )
                        }
                    }.awaitAll()
                    for ((probeReleaseId, qualities) in probes) {
                        if (qualities.isNotEmpty()) {
                            return@withTimeoutOrNull DownloadPrepareState.Ready(
                                qualities = qualities,
                                verifiedEpisode = null,
                                seasonVerified = false,
                                releaseId = probeReleaseId,
                                requestedBand = pickedBand,
                                targetEpisode = null,
                            )
                        }
                    }
                }
                DownloadPrepareState.None
            } ?: run {
                android.util.Log.w("DetailDownload", "prepare chain timed out")
                DownloadPrepareState.None
            }
            val currentState = _uiState.value
            val currentPrint = currentState.layout?.let {
                downloadPreparePrint(it, currentState.nextEpisode, premiumAccess, freeQualityCap, band = currentState.selectedBand)
            }
            if (downloadPreparedScope != capturedPrepareScope ||
                downloadPrepareScopeKey(currentState, currentPrint?.releaseId) != capturedPrepareScope
            ) {
                prepareDownloadForDetail()
                return@launch
            }
            _uiState.update { it.copy(downloadPrepare = verdict) }
            publishPrimaryActions()
            // Revyl 3424: None is not terminal — the detail warm may
            // bank a copy seconds later (Play then works while Download
            // stayed disabled). One delayed re-prepare, same target only.
            if (verdict == DownloadPrepareState.None &&
                downloadNoneAutoRetryScope != capturedPrepareScope
            ) {
                delay(8_000)
                if (downloadPreparedScope == capturedPrepareScope &&
                    _uiState.value.downloadPrepare == DownloadPrepareState.None
                ) {
                    downloadNoneAutoRetryScope = capturedPrepareScope
                    downloadPreparedReleaseId = null
                    downloadPreparedScope = null
                    prepareDownloadForDetail(autoRetry = true)
                }
            }
        }
    }

    /**
     * Verified-only downloads (Dec 2026): re-verify when the download
     * target moved under the verdict. Resume landing after load can
     * advance the next episode — the prepare that fired at load then
     * covers an episode the button no longer saves, so a verdict for
     * the old target must not stand. A verdict for the current target
     * stands; anything else re-fires once for the new one. Called from
     * [loadResume], the only in-page change to the next episode.
     */
    private fun maybeReprepareDownload() {
        val state = _uiState.value
        val layout = state.layout ?: return
        val print = downloadPreparePrint(
            layout,
            state.nextEpisode,
            premiumAccess,
            freeQualityCap,
            band = state.selectedBand,
        )
        if (downloadPrepareScopeKey(state, print?.releaseId) == downloadPreparedScope) return
        prepareDownloadForDetail()
    }

    private suspend fun seedMintWinnerHead(
        best: RankedPrint,
        result: V2PlayResult,
    ): Boolean {
        val holder = prewarmMint ?: return false
        if (holder.releaseId != best.releaseId) return false
        if (holder.generation != CacheGeneration.current) return false
        val attempt = try {
            withTimeoutOrNull(20_000L) { holder.deferred.await() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        } ?: return false
        val minted = (attempt as?
            RecipeRunner.MintAttempt.Minted)?.minted ?: return false
        // Same-copy / same-band truth as Play join: never seed
        // a winner Play would refuse.
        val plan = result.recipePlan().withSubtitlePreference() ?: return false
        if (!mintWarmJoinReusable(
                entryReleaseId = holder.releaseId,
                entryBand = holder.band,
                printReleaseId = best.releaseId,
                planBand = plan.band,
                winnerRecipeId = minted.recipe.recipeId,
                planRecipeIds = plan.recipes.map { it.recipeId },
                mintedAtMs = minted.mintedAtMs,
                mintTtlSeconds = minted.recipe.mintTtlSeconds,
                refreshAfterSeconds = minted.recipe.refreshAfterSeconds
                    ?: minted.recipe.expiryRefreshHint?.refreshAfterSeconds,
                refreshBeforeExpirySeconds = minted.recipe.expiryRefreshHint
                    ?.refreshBeforeExpirySeconds,
                nowMs = System.currentTimeMillis(),
                winnerBand = minted.band,
                autoMaxHeight = if (isAutoPlay(null)) {
                    autoRaceMaxHeight()
                } else {
                    null
                },
                entryScopeKey = holder.scopeKey,
                wantedScopeKey = detailMintScopeKey(best),
                winnerAudioLanguages =
                    mintWarmWinnerAudioLanguages(minted.recipe),
                winnerAudioTruth = minted.recipe.audioTruth,
                wantedAudioLanguages = plan.wantedAudioLanguages(),
                winnerSubtitleLanguages =
                    mintWarmWinnerSubtitleLanguages(minted.recipe),
                winnerSubtitleTruth = minted.recipe.subtitleTruth,
                wantedSubtitleLanguage = plan.subtitleLanguage,
                winnerProtocol = minted.recipe.protocol,
                planProtocol = plan.protocol,
                winnerCopyId = minted.recipe.copyId,
                planCopyIds = plan.recipes.map { it.copyId },
                explicitBand = pendingExplicitPlayBand,
            )
        ) return false
        if (preresolvedReleaseId != best.releaseId) return false
        if (_uiState.value.playStarting ||
            com.raddstream.app.data.probe.ProbePlaybackGate
                .isPlaybackActive
        ) return false
        // Probe head first (already fetched, zero network).
        if (minted.probeHeadCacheSafe) {
            val probeWrote = PlaybackCache.writeHeadBytes(
                appContext, minted.fileUrl,
                minted.probeHeadBytes, minted.probeTotalBytes,
            )
            Log.i(
                "DetailSeed",
                "probeSeed host=" + (minted.recipe.host ?: "?") +
                    " bytes=" + minted.probeHeadBytes.size +
                    " wrote=" + probeWrote,
            )
        } else {
            // HLS manifest / cross-host redirect / no raw head:
            // a bigger fetch cannot be cached safely under the
            // winner URL. Honest no-seed, Play races as before.
            return false
        }
        // 10-20s seed at winner band, Wi-Fi and mobile both —
        // capped to what PlaybackCache accepts: the uncapped 720p
        // budget (5,625,000 B) exceeded MAX_HEAD_SEED_BYTES and
        // the fetched head was thrown away (filesunny seed bug).
        val cap = minOf(
            com.raddstream.app.player.recipe
                .seedBytesForBand(minted.band, dataSaver),
            PlaybackCache.MAX_HEAD_SEED_BYTES,
        )
        if (cap <= minted.probeHeadBytes.size) return true
        UrlHeaderRegistry.shared.register(minted.fileUrl, minted.headers)
        minted.audioUrl?.let { UrlHeaderRegistry.shared.register(it, minted.headers) }
        minted.subtitleUrl?.let { UrlHeaderRegistry.shared.register(it, minted.headers) }
        val transport = OkHttpRecipeTransport()
        var url = minted.fileUrl
        repeat(5) {
            val response = try {
                transport.fetch(
                    RecipeHttpRequest(
                        url = url,
                        headers = minted.headers +
                            ("Range" to "bytes=0-${cap - 1}"),
                        maxBodyBytes = cap,
                        diagnosticsHost = minted.recipe.host,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return true // probe head already seeded
            }
            when {
                response.status in 300..399 -> {
                    val location = response.header("Location")
                        ?: return true
                    val next = com.raddstream.app.player.recipe
                        .resolveProbeUrl(url, location) ?: return true
                    // Cross-host hop may rotate copies: keep
                    // only the probe head already written.
                    val host = { u: String ->
                        u.substringAfter("://", u)
                            .substringBefore('/').lowercase()
                    }
                    if (host(next) != host(url)) return true
                    url = next
                }
                response.status == 200 || response.status == 206 -> {
                    val contentRange = response.header("Content-Range")
                    val fromZero = contentRange == null ||
                        contentRange.trim().startsWith("bytes 0-")
                    val isManifest = response.body.trimStart()
                        .startsWith("#EXTM3U") ||
                        response.body.contains("<MPD", ignoreCase = true)
                    if (fromZero && !isManifest &&
                        response.bodyBytes.isNotEmpty() &&
                        preresolvedReleaseId == best.releaseId &&
                        !_uiState.value.playStarting
                    ) {
                        val total = contentRange
                            ?.substringAfter('/', "")?.trim()
                            ?.toLongOrNull()?.takeIf { it > 0 }
                            ?: minted.probeTotalBytes
                            ?: best.sizeBytes?.takeIf { it > 0L }
                        val wrote = PlaybackCache.writeHeadBytes(
                            appContext, minted.fileUrl,
                            response.bodyBytes, total,
                        )
                        Log.i(
                            "DetailSeed",
                            "winnerSeed host=" +
                                (minted.recipe.host ?: "?") +
                                " bytes=" + response.bodyBytes.size +
                                " cap=" + cap + " wrote=" + wrote,
                        )
                    }
                    return true
                }
                else -> return true
            }
        }
        return true
    }

    /**
     * Detail seed (24 Dec follow-up): seed the MINT RACE
     * WINNER, not bundle rendition[0]. Old flaw: recipe-only
     * titles seeded nothing (no renditions; the engine also
     * drops non-redirector URLs), and candidate titles seeded
     * a copy Play might never open. Now: await the race,
     * fetch the winner head once (Wi-Fi 2 MiB, mobile
     * 512 KiB, Data Saver 256 KiB) into the player cache
     * under the winner URL. No-recipe titles keep the old
     * bundle seed below. Silent by contract; Play/download
     * cancel this gate, so it never steals their bandwidth.
     */
    private suspend fun seedPreviewTopLink(best: RankedPrint, result: V2PlayResult) {
        if (result.recipes.isNotEmpty()) {
            if (seedMintWinnerHead(best, result)) return
            // Race all-failed / HLS / unsafe head: fall through
            // to the bundle seed when a rendition exists.
            if (result.bundle.renditions.isEmpty()) return
        }
        val winner = result.bundle.renditions.firstOrNull() ?: return
        val playUrl = winner.playUrl?.takeIf { it.isNotBlank() } ?: return
        val handle = winner.streamId?.takeIf { it.isNotBlank() } ?: return
        val engine = CacheEngineHolder.engine ?: return
        val url = withVipPass(playUrl, runCatching { syncAccountRepository.currentVipPass() }.getOrNull())
        // Pre-resolve better (2026-11-13): remember the seed's key BEFORE
        // the engine call, so onCleared can cancel this exact preview even
        // if the seed is still in flight. The seed is a first seed — the
        // engine caps its first fill at the small window, and the player
        // extends it to the full ahead window when Play starts.
        val key = CacheSessionKey(renditionKey = handle, url = url)
        seededPreviewKey = key
        runCatching {
            engine.seedPreview(
                PreviewRequest(
                    key = key,
                    url = url,
                    expectedTotalBytes = best.sizeBytes?.takeIf { it > 0L },
                    resumable = winner.resumable,
                    printLabel = winner.label ?: best.rawTitle ?: "Best quality",
                    firstSeed = true,
                    // Mobile small seed enforced, not just budgeted:
                    // 256 KiB Data Saver / 512 KiB off, Wi-Fi full.
                    seedBytesCap = com.raddstream.app.player.recipe
                        .prewarmPreviewSeedBytes(
                            onWifi = onWifi,
                            metered = connectivityProbe.isMetered(),
                            dataSaver = dataSaver,
                        ),
                    // DL-4 (7 Dec 2026): the work's title rides along — the
                    // first seed used to carry no title, so its row read
                    // "Untitled download" in the Downloads list.
                    title = downloadWorkTitle(_uiState.value.post),
                    // Resume seed point: a title with a saved place
                    // seeds ahead of that place, not byte 0.
                    startPositionMs = _uiState.value.resume?.positionMs ?: 0L,
                    durationMs = _uiState.value.resume?.durationMs ?: 0L,
                ),
            )
        }
    }

    // Review RISK-h: last external provider-page open, uptime millis —
    // the debounce for the double-open race (see playLadder).
    private var lastProviderOpenMs: Long = 0

    /**
     * Play one rung of the ladder. The rung's runner-ups and the ladder itself are staged
     * for the player first, so a CDN that refuses mid-play costs a silent hop instead of a
     * dialog, and a viewer who chose Auto can be moved along these same rungs by the
     * measured throughput — while the navigation route still carries one opaque handle only.
     */
    /**
     * Play one rung of a ladder. [ladder] is the ladder the rung came
     * from — the whole-work ladder for a movie, the episode's own ladder
     * for a series (2-button detail, P1 fix) — and [season]/[episode]
     * are the scope the rung belongs to, so the resume point and the
     * in-player switch are armed for the episode actually playing, not
     * for the whole work.
     */
    fun playLadder(
        option: QualityOption,
        external: Boolean = false,
        ladder: LadderForScope = _uiState.value.ladder,
        season: Int? = null,
        episode: Int? = null,
        // Stream exact (14 Dec 2026): true when a viewer pick chose
        // this rung. An explicit 720p pick that happens to equal
        // Auto's band was staged as Auto, and the director then
        // climbed away from the pick mid-play.
        explicitPick: Boolean = false,
    ) {
        val resolveToken = episodeResolveGate.capture()
        if (dropStaleEpisodeResolve(resolveToken, season, episode, "playLadder")) return
        // Salaar (2026-11-12): a locked rung steps down to the best free rung
        // before any lock is shown — the lock is only the answer when no free
        // rung can play. A tap on 4K that would 402 at press time starts the
        // best free picture instead of burning the player's whole start
        // budget on copies that cannot play.
        val gated = if (isLocked(option)) {
            // Review RISK-d: the step-down still plays the best free
            // rung instead of blocking (Salaar, 2026-11-12), but it is
            // no longer silent — the viewer is told which rung actually
            // plays, so a premium tap never quietly becomes a lower
            // picture. Only the no-free-rung case shows the lock line.
            val stepped = stepDownRung(ladder, option, premiumAccess, freeQualityCap)
                ?: run {
                    _uiState.update { it.copy(actionMessage = VipQualityGate.lockedMessage(freeQualityCap)) }
                    endPlayResolve()
                    return
                }
            _uiState.update {
                it.copy(actionMessage = "Selected quality is premium - playing ${bandDisplayName(stepped.band)} instead.")
            }
            stepped
        } else {
            option
        }
        val title = _uiState.value.post?.let { it.cleanTitle ?: it.title } ?: "Stream"
        // Recipe-only rung: no winner handle, real copy. Stage it
        // under its local recipe handle; the plan mints on phone.
        val effective = if (gated.streamId.isBlank() && gated.hasRecipeCopy) {
            gated.copy(streamId = gated.effectiveHandle)
        } else {
            gated
        }
        if (effective.streamId.isBlank()) {
            _uiState.update { it.copy(actionMessage = "Nothing playable on this rung yet.") }
            endPlayResolve()
            return
        }
        // A rung that is a page is not staged and not played: nothing starts, so there is no
        // resume point to write and no position for Auto to hop to. Staging it would put an HTML
        // page in the failover list the player walks when a CDN refuses.
        // Review RISK-h: the provider page opens externally, and this
        // path clears playStarting (Detail stays usable), so the tap
        // guard cannot debounce it — the open itself is debounced
        // instead: a second open within 2 s of the first is the same
        // tap, not intent.
        if (effective.isProviderPage) {
            val now = SystemClock.uptimeMillis()
            _uiState.update {
                it.copy(
                    selectedBand = detailSelectedBandAfterPlay(it.selectedBand, effective.band, explicitPick),
                    playStarting = false, playProgress = null, playStage = null,
                )
            }
            if (now - lastProviderOpenMs < 2_000) return
            lastProviderOpenMs = now
            viewModelScope.launch {
                _navEvents.emit(DetailNavigationEvent.OpenProviderPage(effective.streamId, title))
            }
            return
        }
        // Reverse reuse (8 Dec 2026): this rung is already on the device — play the
        // file, no network, no resolve, instant. The winner's handle first, then
        // its same-band runner-ups: any same-quality copy on the device is the
        // quality the tap asked for. The resume position rides along when the
        // resume names this same scope; any other scope starts at 0 and the
        // player still seeds from the file's own stored position.
        val localUri = downloadedUriForScope(
            season, episode,
            handles = listOf(effective.streamId) + effective.backupHandles,
            band = effective.band,
        )
        if (localUri != null && !downloadedFileMissing(localUri) &&
            !deviceDownloads.localPlayLockedByUri(localUri)
        ) {
            if (dropStaleEpisodeResolve(resolveToken, season, episode, "playLadder-local")) return
            cancelWarmForLocalPlay()
            endPlayResolve()
            stageLocalPlay(localUri, season, episode)
            viewModelScope.launch {
                if (dropStaleEpisodeResolve(resolveToken, season, episode, "playLadder-local-emit")) {
                    return@launch
                }
                _navEvents.emit(
                    DetailNavigationEvent.PlayLocal(
                        localUri, title,
                        maxOf(consumeTransferStartMs(), localPlayStartMs(_uiState.value.resume, season, episode)),
                    ),
                )
            }
            return
        }
        // 3834 Lane A (Bandaa): an HLS ladder rung's handle may be
        // recipe-only — the redirector refuses it (404) at every band,
        // while Download (prepare/recipe) works. Route HLS picks
        // through the print path, whose v2 bundle phone-mints the
        // recipe; the explicit band rides along as the staged start.
        // 3872: an explicit pick carrying recipes (manual host row,
        // any protocol) mints THAT host first via the print path —
        // the candidate path loaded the rank-1 handle (vidout) and
        // the cineverse pick was ignored until an error, then skipped.
        // 3902: Auto is the same — a non-empty recipe plan always
        // races (parallel mint+probe, first ready plays) via the
        // print path; the candidate handle is only the no-plan /
        // race-all-failed fallback, never a short-circuit that leaves
        // the other hosts untried behind a refusing rank-1.
        // Filesunny 409 (31 Dec 2026): a v2 ladder rung carries NO
        // recipe plan at all (recipes live only in the play bundle),
        // so the manifest/plan gate above sent explicit-band and
        // first-tap plays to the legacy stream door plan-less,
        // which the backend 409s for recipe copies. A rung whose
        // handle belongs to a known print always takes the print
        // path now; only a print-less handle (recipe-only local
        // handle / deep link) keeps the direct staged path below.
        // Todayfiles/gd 409 (31 Dec 2026): printForHandle alone
        // missed explicit picks whose recipe link no print
        // carried, so playLadder emitted PlayStream plan=false
        // and the legacy door 409'd. Resolve wider (backup
        // handles, then scope+band print), log every printMiss,
        // and never emit a plan-less recipe PlayStream: a
        // still-unresolved recipe rung routes playBest (bundle
        // recipes mint there) with the picked band stamped.
        val (ladderPrint, printResolve) =
            printForLadderRung(effective, season, episode)
        val planLessRecipe = isPlanLessRecipeCopy(
            effective.streamId, effective.recipeId,
            effective.winnerPlayable, effective.playsHere,
            effective.recipePlan,
        )
        if (ladderPrint == null) {
            Log.i(
                "DetailPlay",
                "playLadder printMiss explicit=" + explicitPick +
                    " band=" + effective.band +
                    " host=" + (effective.hostLabel ?: effective.effectiveHostName ?: "unknown") +
                    " recipeId=" + (effective.recipeId != null) +
                    " plan=" + (effective.recipePlan != null) +
                    " planLessRecipe=" + planLessRecipe +
                    " playsHere=" + effective.playsHere,
            )
        }
        if (ladderPlayUsesPrintPath(ladderPrint != null, effective.playsHere)) {
            val print = ladderPrint
            if (print != null) {
                if (printResolve != "handle") {
                    Log.i(
                        "DetailPlay",
                        "playLadder printResolve=" + printResolve +
                            " band=" + effective.band,
                    )
                }
                pendingExplicitPlayBand = if (explicitPick) effective.band else null
                pendingManualRecipePlan = if (explicitPick) effective.recipePlan.withSubtitlePreference() else null
                pendingAutoRecipePlan = if (explicitPick) null else effective.recipePlan.withSubtitlePreference()
                _uiState.update {
                    it.copy(selectedBand = detailSelectedBandAfterPlay(it.selectedBand, effective.band, explicitPick))
                }
                playPrint(print, external)
                return
            }
        }
        if (planLessRecipe && !external) {
            // No print resolved for a recipe rung: playBest's
            // print bundle carries the recipes and mints on
            // device. Emitting PlayStream here is the 409 door.
            Log.i(
                "DetailPlay",
                "playLadder planLessRecipe route=" +
                    (if (season != null && episode != null) "playEpisode" else "playBest") +
                    " band=" + effective.band + " explicit=" + explicitPick,
            )
            pendingExplicitPlayBand = if (explicitPick) effective.band else null
            pendingManualRecipePlan = null
            pendingAutoRecipePlan = null
            _uiState.update {
                it.copy(selectedBand = detailSelectedBandAfterPlay(it.selectedBand, effective.band, explicitPick))
            }
            // Episode scope stays in its episode; playBest is
            // the whole-work (movie) door only.
            if (season != null && episode != null) {
                playEpisode(season, episode)
            } else {
                playBest()
            }
            return
        }
        // Instant gaps: ladder Play gets the same treatment as playPrint —
        // stop competing detail background work, but join (never duplicate
        // or cancel) the warm for the exact handle about to play.
        cancelDetailBackgroundWork(
            exceptReleaseId = printForHandle(effective.streamId, season, episode)
                ?.releaseId ?: preresolvedReleaseId,
            keepWarmHandle = effective.streamId,
        )
        joinWarmRungHandle(effective.streamId)
        // Recipe marker: if the staged plan is lost (generation
        // flip) the player must fail honestly, never 409-load.
        if (effective.recipePlan != null || planLessRecipe ||
            effective.recipeId != null
        ) {
            (listOf(effective.streamId) + effective.backupHandles)
                .forEach {
                    PlayerSessionStore.Instance.stageRecipeHandle(
                        it, generation = detailGeneration,
                    )
                }
        }
        PlayerSessionStore.Instance.stageFailover(
            effective.streamId, effective.backupHandles, generation = detailGeneration,
        )
        // 3864: the rung's recipe plan + headers ride the handle, so a
        // refused candidate can fall through to the other hosts in the
        // player instead of dying on the first host.
        effective.recipePlan?.let { plan ->
            PlayerSessionStore.Instance.stageRecipePlan(
                effective.streamId, plan.withSubtitlePreference() ?: plan,
                generation = detailGeneration,
            )
            effective.backupHandles.forEach {
                PlayerSessionStore.Instance.stageRecipePlan(
                    it, plan.withSubtitlePreference() ?: plan,
                    generation = detailGeneration,
                )
            }
        }
        // Every rung keeps its own hosts: a quality switch / Auto hop
        // onto another handle must still fall through its recipes.
        ladder.options.forEach { option ->
            // Never overwrite the effective (manual-host) plan staged above.
            if (option.streamId == effective.streamId) return@forEach
            option.recipePlan?.let { plan ->
                PlayerSessionStore.Instance.stageRecipePlan(
                    option.streamId, plan, generation = detailGeneration,
                )
                option.backupHandles.forEach {
                    PlayerSessionStore.Instance.stageRecipePlan(
                        it, plan, generation = detailGeneration,
                    )
                }
            }
        }
        if (effective.headers.isNotEmpty()) {
            PlayerSessionStore.Instance.stageHeaders(effective.streamId, effective.headers)
        }
        // 3797: Play with no hand-pick is Auto, always — including a
        // single-rung ladder (AUTO·720P) and a winner that is not the
        // ladder's auto pointer. Passing null here made stageAutoLadder
        // derive explicit = !isAutoRung, so Queen/One Piece armed
        // qualityAuto=false and the pill read bare "720P" while
        // Ramparts (winner == auto rung) read Auto. Only a real
        // hand-pick that survived the gate step-down is explicit; a
        // Settings default still resolves bare inside the resolver.
        stageAutoLadder(
            effective, ladder,
            // Explicit means explicit: a recipe-only rung staged
            // under its local handle is a copy() of the option, and
            // a premium step-down is a different rung — both used
            // to fail `effective == option`, stage as Auto, and let
            // the director/ABR move away from the band the viewer
            // was told is playing.
            explicitStart = explicitPick,
        )
        // Screenshot pass 4 (1 Dec 2026): this is the one play path that
        // never wrote a watch-history row. The v2-bundle path writes it
        // in playLink, but this ladder path only staged the scope — so
        // every normal Play tap (the 2523 pass played Doraemon this way)
        // left Watch history empty, and the player's own position
        // updates had no row to move. The scope is the same one the
        // player reports resume points against, so write the row here.
        val scope = stageSyncScope(
            streamId = effective.streamId,
            // 2-button detail (Nov 2026, P1 fix): the scope is the
            // episode the rung belongs to — a series episode's resume
            // point belongs to the episode, not the whole work.
            season = season,
            episode = episode,
            // Every rung of this scope's ladder plus each rung's runner-ups: Auto moves
            // playback onto another address without coming back through this screen, and a
            // resume point belongs to the episode, not to whichever address served it.
            backupHandles = ladder.options.flatMap { listOf(it.streamId) + it.backupHandles },
        )
        rememberWatchStart(scope)
        _uiState.update {
            it.copy(
                selectedBand = detailSelectedBandAfterPlay(it.selectedBand, effective.band, explicitPick),
                actionMessage = actionMessageAfterPlayableProof(it.actionMessage, playableProof = true),
            )
        }
        // DT-1: everything is staged — the player handoff is next, so
        // the arc fills to its last stage before the nav event fires.
        advancePlayResolve(PlayResolveStage.STARTING_PLAYBACK)
        viewModelScope.launch {
            if (dropStaleEpisodeResolve(resolveToken, season, episode, "playLadder-emit")) {
                return@launch
            }
            if (external && effective.playUrl != null) {
                _navEvents.emit(DetailNavigationEvent.OpenExternal(effective.streamId, effective.playUrl))
            } else if (effective.playsHere) {
                _navEvents.emit(DetailNavigationEvent.PlayStream(effective.streamId, title, effectiveDetailAudioPick(), consumeTransferStartMs()))
            } else {
                // Not a failure and not a silent no-op: the rung can be downloaded, and
                // saying so is the honest answer to a tap on a picture we cannot stream here.
                // Nothing plays, so the Play tap ends here.
                endPlayResolve()
                // 1-21: the rung's runner-ups ride along, so a playlist
                // winner can be substituted with a file copy. The
                // rung's protocol/plan ride too: a DASH-only rung
                // must refuse at the gate, not enqueue shapeless.
                keep(
                    effective.streamId, effective.title, effective.backupHandles,
                    band = effective.band,
                    recipePlan = effective.recipePlan,
                    protocol = optionProtocol(effective),
                    copyId = effective.copyId,
                    recipeId = effective.recipeId,
                    metadataOption = effective,
                )
            }
        }
    }

    /**
     * Hand the player the rungs Auto may move along, in the CURRENT scope only: a ladder is
     * per season/episode, and offering another episode's copies would be a lie about what
     * the viewer is watching. Bands and handles only — no addresses, nothing displayable.
     *
     * Auto is armed exactly when the tapped row IS the ladder's own auto pointer. A
     * hand-picked band is a decision, and a decision outranks any throughput estimate: the
     * director then reports the rung and never moves it.
     */
    /** Partial packed identity for [handle], unambiguous only. */
    private fun packedCoverageJsonFor(
        handle: String, scope: DownloadScope,
    ): String? {
        val layout = _uiState.value.layout ?: return null
        val all = layout.workPrints +
            layout.seasons.flatMap { s ->
                s.episodes.flatMap { it.prints } + s.packedPrints
            }
        val packed = all.filter { print ->
            print.links.any { it.streamId == handle } &&
                partialPackedCoverageJson(
                    print, scope.season, scope.episode,
                ) != null
        }
        val identities = packed.map {
            listOf(it.coverage, it.season, it.episodeFrom, it.episodeTo)
        }.distinct()
        if (identities.size != 1) return null
        return partialPackedCoverageJson(
            packed.first(), scope.season, scope.episode,
        )
    }

    /**
     * Print for a ladder rung, wider than [printForHandle]:
     * the rung handle, then its backup handles, then the
     * scope+band print (a v2 recipe rung's link may be carried
     * by no print at all — todayfiles/gd printMiss — while its
     * scope and band still name exactly one print whose bundle
     * carries the recipes). Returns the print and how it
     * resolved, for the printMiss log. Scope is never crossed:
     * an episode rung only resolves inside its episode (packed
     * prints covering it count), a movie rung in work prints.
     */
    private fun printForLadderRung(
        option: QualityOption, season: Int?, episode: Int?,
    ): Pair<RankedPrint?, String> {
        printForHandle(option.streamId, season, episode)
            ?.let { return it to "handle" }
        option.backupHandles.firstNotNullOfOrNull {
            printForHandle(it, season, episode)
        }?.let { return it to "backupHandle" }
        val layout = _uiState.value.layout ?: return null to "miss"
        val scoped = if (season != null && episode != null) {
            layout.seasons.flatMap { s ->
                s.episodes.flatMap { it.prints } + s.packedPrints
            }.filter { print ->
                print.season == season &&
                    episode >= (print.episodeFrom ?: Int.MAX_VALUE) &&
                    episode <= (print.episodeTo ?: print.episodeFrom ?: Int.MIN_VALUE)
            }
        } else {
            layout.workPrints
        }
        val bandPrints = scoped.filter {
            sameBand(it.resolution.wire, option.band)
        }
        val resolved = bandPrints.firstOrNull { print ->
            print.links.any { it.playableHere } &&
                (option.audioLanguages.isEmpty() ||
                    print.languages.any { lang ->
                        option.audioLanguages.any {
                            it.equals(lang, ignoreCase = true)
                        }
                    })
        } ?: bandPrints.firstOrNull { print ->
            print.links.any { it.playableHere }
        } ?: bandPrints.firstOrNull()
        return if (resolved != null) resolved to "scopeBand"
        else null to "miss"
    }

    /** The layout print carrying [handle], preferring the named scope. */
    private fun printForHandle(handle: String, season: Int?, episode: Int?): RankedPrint? {
        val layout = _uiState.value.layout ?: return null
        val all = layout.workPrints +
            layout.seasons.flatMap { s -> s.episodes.flatMap { it.prints } + s.packedPrints }
        val carrying = all.filter { print -> print.links.any { it.streamId == handle } }
        return carrying.firstOrNull { it.season == season && it.episodeFrom == episode }
            ?: carrying.firstOrNull()
    }

    private fun stageAutoLadder(
        option: QualityOption,
        ladder: LadderForScope = _uiState.value.ladder,
        // G5 (9 Dec 2026): null means "a tap chose this rung" — an explicit
        // start exactly when the tapped row is not the Auto row. The
        // Play-button path stages the WINNER's print band, not a tap, so it
        // passes false: the staged band must not outrank the auto default
        // in the player just because the winner happens to be 1080p.
        explicitStart: Boolean? = null,
        // 3834: recipe-minted copy plays under this direct key; its
        // rungs must name it, not the refused catalog handle.
        directKey: String? = null,
        // Auto race winner band: Auto chose once at race time;
        // stage it locked, never re-resolve to the 480p default.
        lockedAutoBand: String? = null,
        extraBackupHandles: List<String> = emptyList(),
    ) {
        // Stream exact: an explicit pick is never Auto, even when
        // the picked band is the band Auto would have chosen.
        val auto = explicitStart != true && isAutoRung(ladder, option)
        val ladderOptions = if (ladder.options.any { sameBand(it.band, option.band) }) {
            ladder.options
        } else {
            ladder.options + option
        }
        val builtRungs = ladderOptions
            .filter { it.hasPlayableCopy && it.band.isNotBlank() }
            .map {
                LadderRung(
                    band = it.band,
                    streamId = it.effectiveHandle,
                    backupHandles = it.backupHandles +
                        if (sameBand(it.band, option.band)) extraBackupHandles else emptyList(),
                    label = it.title,
                    // 2-button detail (Nov 2026): the in-player quality
                    // sheet shows the size when the server named one, and
                    // the format in plain words — never invented, never
                    // guessed. Null size means the row omits it.
                    sizeBytes = it.sizeBytes,
                    isHls = optionProtocol(it)?.let { p -> p == "hls" },
                    // G1: the rung's own per-URL headers ride the ladder
                    // into the player.
                    headers = it.headers,
                    hostName = it.hostNames.takeIf { hosts -> hosts.isNotEmpty() }
                        ?.joinToString(" + ") ?: it.effectiveHostName,
                    subtitleTruth = it.subtitleTruth,
                    // Protocol + MIME ride the rung: isHls alone
                    // staged a DASH copy as HLS into the bundle.
                    protocol = optionProtocol(it),
                    mimeType = optionMimeType(it),
                )
            }
        val rungs = if (directKey != null) {
            remapRungsToDirectKey(builtRungs, option.streamId, directKey)
        } else {
            builtRungs
        }
        // b3745: resolve ONCE here (single resolver) and stage the resolved
        // band — service plays it, player UI trusts it, cache keys it.
        val explicit = explicitStart ?: !auto
        val rungBands = rungs.map { it.band }
        val autoDefault = AutoDefaultQuality.clampToLadder(
            AutoDefaultQuality.autoDefaultBand(
                isTablet = AutoDefaultQuality.isTablet(
                    appContext.resources.configuration.smallestScreenWidthDp,
                ),
                isSlowNetwork = AutoDefaultQuality.isSlowNetwork(
                    connectivityProbe.downstreamBandwidthKbps(),
                ),
            ),
            rungBands,
        )
        val resolved = if (lockedAutoBand != null) {
            com.raddstream.app.player.ResolvedStart(lockedAutoBand, auto = true, capped = false)
        } else resolveStagedStart(
            stagedStartBand = option.band,
            stagedAuto = auto,
            stagedExplicit = explicit,
            defaultBand = defaultQualityBand,
            defaultBandSet = defaultQualitySet,
            autoDefaultBand = autoDefault,
            rungBands = rungBands,
            dataSaver = dataSaver,
            onWifi = onWifi,
        )
        PlayerSessionStore.Instance.stageAutoLadder(
            streamId = directKey ?: option.streamId,
            rungs = rungs,
            startBand = resolved.band,
            auto = resolved.auto,
            resolvedStart = true,
            autoBand = if (resolved.auto) resolved.band else null,
            // Frame-audit P2 (29 Nov 2026): a hand-picked band is an explicit
            // decision — the player must honour it, not silently cap it to
            // 480p under Data Saver. Only Auto's own pick may be capped.
            // G5 (9 Dec 2026): the caller says when the start is NOT a tap
            // (the Play-button winner path passes false); null keeps the
            // tap-path rule, explicit exactly when the row is not Auto.
            explicitStart = explicitStart ?: !auto,
            // Race winner band is actual, never relabelled by cap.
            lockedWinner = lockedAutoBand != null,
            // Generation P1: rungs are layout handles — stamp the
            // layout's fetch generation, not the tap's.
            generation = detailGeneration,
        )
    }

    /**
     * Which work a launched rung is, in the only form the sync account accepts: the handle the
     * server minted for this post. Nothing is staged when the catalog named no handle, so a
     * deep-linked or un-named playback simply syncs nothing instead of guessing at an
     * identifier — the player reads these back from [PlayerSessionStore].
     *
     * A rung's silent runner-ups are staged under the same scope, because a CDN that refuses
     * moves playback onto one of them without anybody choosing a new work: the resume point
     * belongs to the episode, not to the address that happened to serve it.
     */
    /**
     * A downloaded file plays through the local route, whose rendition
     * streamId is the literal "local" — stage this title's scope (and
     * history row) under the file URI so the player's position writes,
     * Continue Watching and the resume seed all name the same scope a
     * stream of this title would. Without it downloaded playback updated
     * only the file's own resume store and never appeared in history.
     */
    private fun stageLocalPlay(uri: String, season: Int?, episode: Int?) {
        val scope = stageSyncScope(streamId = uri, season = season, episode = episode)
        rememberWatchStart(scope)
    }

    /** Persisted download identity for this title/episode. */
    private fun downloadScope(season: Int? = null, episode: Int? = null): DownloadScope {
        val post = _uiState.value.post
        val serverRef = post?.workRef?.takeIf { it.isNotBlank() }
        val postId = post?.id?.takeIf { it > 0 } ?: resolvedPostId.takeIf { it > 0 } ?: 0
        return DownloadScope(
            season = season ?: 0,
            episode = episode ?: 0,
            postId = postId,
            workId = workId.takeIf { it > 0 } ?: 0L,
            workRef = serverRef ?: localOnlyWorkRef(postId, workId),
            workType = post?.contentType,
            localOnly = serverRef == null,
        ).normalized()
    }

    /** Best + 2 fallback prints, same scope/language, for silent hop. */
    private fun fallbackPrintHandles(print: RankedPrint): List<String> {
        if (print.isPacked) return emptyList()
        val layout = _uiState.value.layout ?: return emptyList()
        val pool = if (print.season != null && print.episodeFrom != null) {
            layout.seasons.firstOrNull { it.number == print.season }
                ?.episodes?.firstOrNull { it.numberWithinSeason == print.episodeFrom }
                ?.prints.orEmpty()
        } else layout.workPrints
        val audio = effectiveDetailAudioPick()
        return pool.asSequence()
            .filter { it.releaseId != print.releaseId && it.playableHere }
            .filter {
                audio.isNullOrBlank() ||
                    it.languages.any { l -> l.equals(audio, true) } ||
                    it.languages.any { l -> print.languages.any { p -> p.equals(l, true) } }
            }
            .sortedWith(
                compareByDescending<RankedPrint> { it.resolution.wire == print.resolution.wire }
                    .thenByDescending { it.rankKey },
            )
            .take(2)
            .mapNotNull { it.bestLink?.takeIf { l -> l.playableHere }?.streamId }
            .distinct().toList()
    }

    private fun stageSyncScope(
        streamId: String,
        season: Int?,
        episode: Int?,
        backupHandles: List<String> = emptyList(),
    ): PlayerSessionStore.SyncScope? {
        val post = _uiState.value.post
        // 3472: a row with no server workRef used to stage NOTHING — no
        // history row, no position writes, no Continue Watching, no resume
        // seed, however long the viewer watched. Local history does not
        // need the server's handle: fall back to a device-local key
        // (localOnly, never sent to sync) so resume works on this phone.
        val serverRef = post?.workRef?.takeIf { it.isNotBlank() }
        val effectiveWorkId = workId.takeIf { it > 0L }
            ?: (post?.id?.takeIf { it < 0 }?.let { -it.toLong() })
            ?: 0L
        val workRef = serverRef
            ?: localOnlyWorkRef(post?.id ?: 0, effectiveWorkId) ?: return null
        val scope = PlayerSessionStore.SyncScope(
            workRef = workRef,
            season = season ?: 0,
            episode = episode ?: 0,
            postId = post?.id ?: 0,
            workType = post?.contentType,
            workId = effectiveWorkId,
            localOnly = serverRef == null,
        )
        PlayerSessionStore.Instance.stageWorkRef(streamId = streamId, scope = scope)
        backupHandles.forEach { PlayerSessionStore.Instance.stageWorkRef(it, scope) }
        // D-35: stage the display metadata beside the scope, so the player can show
        // the poster behind its loading state instead of a black void. The poster is
        // the detail's own posterUrl; the cast is parsed the same way the detail
        // screen parses it (parseCastNames, cap 12).
        val guide = post?.episodeGuide?.firstOrNull {
            it.season == (season ?: 0) && it.episode == (episode ?: 0)
        }
        val inline = _uiState.value.inlinePreview?.takeIf {
            it.season == season && it.episode == episode
        }
        val meta = PlayerSessionStore.TitleMeta(
            posterUrl = post?.posterUrl,
            year = post?.year,
            castNames = parseCastNames(post?.castNames),
            // Korean/series truth: exact episode runtime first,
            // title runtime only as fallback (00:00 flaw).
            runtimeMinutes = guide?.runtimeMinutes?.takeIf { it in 3..600 }
                ?: post?.runtimeMinutes,
            durationMs = inline?.durationMs?.takeIf { it > 0L } ?: 0L,
            qualityBand = inline?.band?.takeIf { it.isNotBlank() }
                ?: _uiState.value.selectedBand?.takeIf {
                    it.isNotBlank() && it != LadderForScope.AUTO
                },
        )
        PlayerSessionStore.Instance.stageTitleMeta(streamId = streamId, meta = meta)
        backupHandles.forEach { PlayerSessionStore.Instance.stageTitleMeta(it, meta) }
        return scope
    }

    /** Play the best link this print offers. The server already ranked them. */
    fun playPrint(print: RankedPrint, external: Boolean = false) {
        if (futurePlayBlocked()) return
        if (packPremiumLocked(print)) {
            _uiState.update {
                it.copy(actionMessage = "This season pack is part of Premium.")
            }
            return
        }
        val resolveToken = episodeResolveGate.capture()
        if (dropStaleEpisodeResolve(
                resolveToken, print.season, print.episodeFrom, "playPrint",
            )
        ) return
        // Salaar (2026-11-12): a locked best print steps down to the best free
        // print BEFORE any lock is shown — the lock is only the answer when no
        // free print can play. The old shape returned the lock here even while a
        // 720p copy of the same title sat playable.
        val start = playStartPrint(_uiState.value.layout, print, premiumAccess, freeQualityCap)
        if (start == null) {
            _uiState.update { it.copy(actionMessage = VipQualityGate.lockedMessage(freeQualityCap)) }
            endPlayResolve()
            return
        }
        if (start.releaseId != print.releaseId) {
            playPrint(start, external)
            return
        }
        // 31 Dec 2026 (Dhurandhar/Ramayana/Doomsday): a print whose
        // client links are all unusable (empty, page-dead, blank
        // handle/address) is NOT proof nothing can play. Download
        // verifies server-side by releaseId (prepareDownload) and
        // started on these titles; the play bundle below is the
        // same server-side-by-releaseId answer (fetchPlayV2Bundle).
        // The old gate dead-ended here BEFORE that call, so Play
        // said "Nothing playable on this print yet" while Download
        // worked. Keep link nullable: bundle first, and only a
        // failed/empty bundle earns the message (fallback below).
        val link = print.links.firstOrNull { it.playableHere } ?:
            print.links.firstOrNull { it.isProviderPage } ?:
            print.links.firstOrNull { it.keepable }
        // Reverse reuse (8 Dec 2026): a copy of this print is already on the device —
        // play the file instead of paying for the bundle call. Any link of the print
        // counts: every copy of a print is the same quality, so the first downloaded
        // handle is the quality the tap asked for. Same resume rule as playLadder.
        val localUri = downloadedUriForScope(
            print.season, print.episodeFrom,
            handles = print.links.map { it.streamId },
            band = print.resolution.wire,
        )
        if (localUri != null && !downloadedFileMissing(localUri) &&
            !deviceDownloads.localPlayLockedByUri(localUri)
        ) {
            if (dropStaleEpisodeResolve(
                    resolveToken, print.season, print.episodeFrom, "playPrint-local",
                )
            ) return
            cancelWarmForLocalPlay()
            endPlayResolve()
            // MM top-10 #6: this print launched — remember it for the next visit.
            link?.let { rememberPlayedPrint(print, it) }
            stageLocalPlay(localUri, print.season, print.episodeFrom)
            val title = _uiState.value.post?.let { it.cleanTitle ?: it.title } ?: "Stream"
            viewModelScope.launch {
                if (dropStaleEpisodeResolve(
                        resolveToken, print.season, print.episodeFrom, "playPrint-local-emit",
                    )
                ) return@launch
                _navEvents.emit(
                    DetailNavigationEvent.PlayLocal(
                        localUri, title,
                        maxOf(consumeTransferStartMs(), localPlayStartMs(_uiState.value.resume, print.season, print.episodeFrom)),
                    ),
                )
            }
            return
        }
        // The server's own bundle first (plan §5 step 13): its winner is ranked from
        // the server's probes, and only it carries the print's coverage. Any failure
        // — a 403 while nginx still blocks the route, a timeout, a dead socket — falls
        // back to the client-side link above, so Play never gets slower or stricter
        // than it was. The ceiling is [PLAY_V2_TIMEOUT_MS]: the old 2 s timed out
        // a healthy call under load (the server alone pays 0.25-0.37 s of CPU per
        // request before the bundle reads), and the fallback is a cold single link
        // — strictly worse than the ranked bundle with its runner-ups.
        cancelDetailBackgroundWork(exceptReleaseId = print.releaseId)
        viewModelScope.launch {
          // A bundle/mint/staging throw must answer + free the
          // guard, never crash or leave Play stuck on Loading
          // with every later episode tap queued silent.
          var crowned = false
          try {
            // Generation P1: bundle staging stamps the generation
            // this launch started under — a flip mid-fetch drops
            // the staging instead of crowning a pre-flip plan.
            val generationAtStart = CacheGeneration.current
            // Gap A2: the detail-open pre-resolve, when it is fresh and for
            // this very print — Play then starts on the bundle that is
            // already here instead of paying for the same call again.
            // S-11: the lookup now covers every pre-resolved rung, not
            // just the top link — the freshness rule is unchanged.
            val cached = freshPreresolved(print.releaseId)
            if (cached != null && playV2Bundle(cached, print, external, generationAtStart)) {
                crowned = true
                // MM top-10 #6: this print launched — remember it for the next visit.
                link?.let { rememberPlayedPrint(print, it) }
                return@launch
            }
            // DT-1: the bundle call is the one slow stage — publish it
            // before the call starts, never after; the cached path above
            // never reaches this line, so no arc is shown for a call
            // that never happened.
            advancePlayResolve(PlayResolveStage.FINDING_COPY)
            // Audit 2026-12-13: join the in-flight pre-resolve for this
            // print when one is on the wire instead of firing a second
            // identical call; the shared ceiling is PRERESOLVE's, so a
            // joined call is never discarded at a shorter press timeout.
            var v2 = fetchPlayV2Bundle(print, initialPlayBand(print))
            // Ramayana/Doomsday 31 Dec 2026: bundle intermittently
            // came back empty on a title with proven links, so Play
            // said "Nothing playable" and only a later manual tap
            // worked. One automatic retry after a short pause --
            // same print, same band -- before any fallback/message.
            if (v2 == null || (v2.bundle.renditions.isEmpty() && v2.recipes.isEmpty())) {
                delay(700L)
                v2 = fetchPlayV2Bundle(print, initialPlayBand(print)) ?: v2
            }
            if (dropStaleEpisodeResolve(
                    resolveToken, print.season, print.episodeFrom, "playPrint-fetch",
                )
            ) return@launch
            // Hybrid recipe engine (10 Dec 2026): a recipe-only answer
            // has no renditions — the file URL is minted at Play time —
            // so the gate accepts it on its recipes, not its renditions.
            // 3902: a pending launch plan races even when the bundle
            // answer itself carries neither renditions nor recipes.
            val playedV2 = v2 != null && (v2.bundle.renditions.isNotEmpty() || v2.recipes.isNotEmpty() ||
                shouldRaceRecipePlan(pendingManualRecipePlan) ||
                shouldRaceRecipePlan(pendingAutoRecipePlan)) &&
                playV2Bundle(v2, print, external, generationAtStart)
            if (playedV2) {
                crowned = true
                // MM top-10 #6: this print launched — remember it for the next visit.
                link?.let { rememberPlayedPrint(print, it) }
            }
            if (!playedV2) {
                // Salaar (2026-11-12): a premium print the server would not
                // bundle (the mint refuses it for a free caller) must step
                // down to the best free print instead of pressing this
                // print's own link — that link 402s at press time, and the
                // player then burns its whole watchdog budget on copies that
                // cannot play. The trigger is server truth, not the local
                // gate flag: the bundle came back empty for a premium print,
                // and the mint exempts a confirmed VIP, so an empty bundle
                // for a caller without confirmed VIP IS the gate refusing it
                // — whatever the flag said when this detail loaded. A VIP's
                // empty bundle is a transient or dead print, and the
                // fallback link is the right second chance for them.
                if (!serverVip &&
                    VipQualityGate.isPremiumPrint(print, freeQualityCap)
                ) {
                    val lower = stepDownPrint(
                        _uiState.value.layout, print, premiumAccess, freeQualityCap,
                    )
                    if (lower != null) {
                        playPrint(lower, external)
                        return@launch
                    }
                }
                // Gap A2 follow-up: the fallback used to launch with no
                // runner-ups, so a stall on this print could only retry the
                // same address. The print's own sibling copies ride along
                // now, and the player hops between them on a stall.
                // 3902: a launch plan the bundle path never consumed
                // (no bundle answer at all) stages under the fallback
                // handle instead of leaking into the next title's play.
                val fallbackPlan = pendingManualRecipePlan ?: pendingAutoRecipePlan
                if (link != null) fallbackPlan?.let { plan ->
                    // Pending launch plan came from the ladder:
                    // stamp the layout generation (Generation P1).
                    PlayerSessionStore.Instance.stageRecipePlan(
                        link.streamId, plan, generation = detailGeneration,
                    )
                    PlayerSessionStore.Instance.stageRecipeHandle(
                        link.streamId, generation = detailGeneration,
                    )
                    siblingBackupHandles(print, link).forEach {
                        PlayerSessionStore.Instance.stageRecipePlan(
                            it, plan, generation = detailGeneration,
                        )
                        PlayerSessionStore.Instance.stageRecipeHandle(
                            it, generation = detailGeneration,
                        )
                    }
                }
                pendingManualRecipePlan = null
                pendingAutoRecipePlan = null
                // Candidate-fallback guard, second door: a launch
                // plan existed but staging dropped it (generation
                // flip) — the fallback link is then a plan-less
                // recipe handle and playLink emits the 409 door.
                // Honest message instead; Retry re-races fresh.
                if (link != null && shouldRaceRecipePlan(fallbackPlan) &&
                    PlayerSessionStore.Instance.peekRecipePlan(link.streamId) == null
                ) {
                    Log.i(
                        "DetailPlay",
                        "playPrint fallback blocked planLessRecipe",
                    )
                    _uiState.update {
                        it.copy(actionMessage = "Couldn't play this copy. Please try again.")
                    }
                    endPlayResolve()
                    return@launch
                }
                // MM top-10 #6: this print launched — remember it for the next visit.
                if (link == null) {
                    // Screenshot flaw: bundle re-resolve failed but the
                    // inline copy of this very print is already
                    // playable (it may be playing on Detail right
                    // now). Play that exact copy fullscreen instead
                    // of toasting "Nothing playable" over it.
                    val inline = _uiState.value.inlinePreview?.takeIf {
                        inlinePreviewProvesPrintPlayable(
                            it, print.releaseId, print.season, print.episodeFrom,
                        )
                    }
                    if (inline != null && playInlineCopy(print, inline, external)) {
                        crowned = true
                        return@launch
                    }
                    // Another print of this title may still play
                    // (intermittent empty bundle on one print must
                    // not dead-end a title with proven copies).
                    val other = bestPlayablePrintOf(_uiState.value.layout, premiumAccess, freeQualityCap)
                        ?.takeIf { it.releaseId != print.releaseId }
                    if (other != null) {
                        playPrint(other, external)
                        return@launch
                    }
                    // Bundle, client link, inline copy and other
                    // prints all absent: now the message is true.
                    // A placeholder Continue Watching row for this
                    // scope is stale -- remove it so Home never
                    // offers a title that cannot play.
                    pruneStaleContinueWatching(print.season, print.episodeFrom)
                    _uiState.update {
                        it.copy(actionMessage = "Nothing playable on this print yet.")
                    }
                    endPlayResolve()
                    return@launch
                }
                rememberPlayedPrint(print, link)
                crowned = true
                playLink(link, external, print.season, print.episodeFrom, siblingBackupHandles(print, link))
            }
          } catch (ex: CancellationException) {
            throw ex
          } catch (_: Exception) {
            if (!crowned) {
                _uiState.update {
                    it.copy(actionMessage = "Couldn't start this episode. Try again.")
                }
                endPlayResolve()
            }
          }
        }
    }

    /**
     * Session 121 (P-26): play the best print of the loaded title — the hero's Watch
     * Now. The "best" is the same print the screen's own Play button offers
     * (highest `rankKey` across every print of the title), so the hero and the
     * details page never disagree about what plays. A title with no print, a
     * locked print, or a print with nothing playable degrades gracefully: the
     * viewer stays on the details page with the reason in front of them, because
     * `playPrint` says so instead of navigating anywhere.
     */
    fun playBest() {
        if (futurePlayBlocked()) return
        // Salaar (2026-11-13): Auto is the best print the caller may play —
        // a free viewer gets the best free print (720p on Salaar), never the
        // 2160p tier the server refuses to bundle. `playPrint` still steps
        // down as defence in depth.
        // MM top-10 #6: the remembered server first — the print that
        // actually played last visit, when it can still play now.
        val best = preferredPrintOf(_uiState.value.layout, rememberedPrint, premiumAccess, freeQualityCap)
            ?: bestPlayablePrintOf(_uiState.value.layout, premiumAccess, freeQualityCap)
        if (best == null) {
            // Inline copy already proved a print of this title
            // playable: play that print, never toast over it.
            val inline = _uiState.value.inlinePreview?.takeIf { it.url.isNotBlank() }
            val inlinePrint = inline?.let {
                _uiState.value.layout?.let { layout -> inlineTransferPrint(layout, it.releaseId) }
            }
            if (inline != null && inlinePrint != null) {
                playPrint(inlinePrint)
                return
            }
            pruneStaleContinueWatching(null, null)
            _uiState.update { it.copy(actionMessage = "Nothing playable on this title yet.") }
            endPlayResolve()
            return
        }
        playPrint(best)
    }

    /**
     * Detail redesign (Nov 2026): a number tile on the season sub-page.
     * Plays the episode's best print that can actually start here — the
     * same rule the hero's Play button applies to the whole work. The
     * print's own season / episode ride along, so the resume point
     * belongs to the episode, not the address that served it. A tile with
     * nothing playable is dimmed and never calls this; a call that still
     * finds nothing says so instead of navigating anywhere.
     */
    fun playEpisode(season: Int, episode: Int) {
        if (futurePlayBlocked() || premiumTitlePlayBlocked()) return
        val print = episodePlayPrint(
            _uiState.value.layout, season, episode,
            requestedOpenAudio ?: effectiveDetailAudioPick(),
        )
        if (print == null) {
            // Season quality switch (Dec 2026): name the next episode
            // that does have a copy, so the viewer is never left at a
            // dead end. End the guard too: playEpisodeAtPreferredBand
            // began it before calling here, and a stuck guard queued
            // the retry tap forever (Ep2 no-play, then dead taps).
            _uiState.update { it.copy(actionMessage = noCopyMessage(season, episode, forDownload = false)) }
            endPlayResolve()
            return
        }
        playPrint(print)
    }

    /**
     * Play the server's own bundle for this print (plan §5 step 13). The winner is
     * the server's best copy — ranked from its probes, not our formula — so it is
     * the handle that plays. Its runner-ups stage as the silent failover and its
     * coverage stages as the print's chapters, both under the winner's handle, so
     * the player reads them back without the route carrying anything new.
     * Returns false when the bundle cannot be played after all, so the caller falls
     * back to the client-side link instead of leaving the viewer with nothing.
     */
    /**
     * Hybrid recipe engine (10 Dec 2026): the runner for one play. Built
     * per play because the report call needs the live API client
     * (`apiProvider.current()` is suspend) — the runner itself holds no
     * state between plays, so a fresh one is the honest shape.
     */
    private suspend fun recipeRunner(
        probeSeedBytesCap: Int =
            com.raddstream.app.player.recipe.PROBE_MAX_BODY_BYTES,
    ): RecipeRunner {
        val reporter = RecipeReporter(
            api = apiProvider.current(),
            scope = viewModelScope,
            deviceId = DeviceIdentity.recipeReportDeviceId(appContext),
            appVersion = Brand.versionCode.toString(),
            deviceToken = { DeviceIdentity.recipeReportToken(appContext) },
        )
        return RecipeRunner(
            reporter = reporter,
            probeSeedBytesCap = probeSeedBytesCap)
    }

    /**
     * Hybrid recipe engine (10 Dec 2026): launch a recipe-minted URL.
     * The minted URL is staged as a direct URL under a fresh key
     * (`direct-<uuid>`) — the same in-memory-only staging a pasted link
     * uses, so the address never enters the back stack, a deep link, or
     * a log — and the recipe's headers, coverage, segments and plan are
     * staged under the same key for the player to read when it opens it.
     * The `played` report goes out once the launch is issued (the mint
     * worked and play started); a player that then fails to load reports
     * through the service's own failover path.
     */
    /**
     * Stage the scope ladder for a bundle/recipe launch, honouring a
     * pending explicit HLS pick (3834) and remapping a recipe copy's
     * rungs onto its direct key.
     */
    private fun stageBundleLadder(scopeLadder: LadderForScope, print: RankedPrint, directKey: String? = null, winnerBand: String? = null) {
        val pending = pendingExplicitPlayBand
        pendingExplicitPlayBand = null
        // Winner truth beats the wish: when the mint/inline winner
        // landed on a different band than the explicit pick (pick
        // tier absent/dead on every copy, alt-tier mint), stage
        // and pin the ACTUAL band and say so in clear words. The
        // old shape staged a fabricated rung relabelled with the
        // pick, so the player claimed 720p over a 480p file.
        val wantedBand = pending ?: _uiState.value.selectedBand
            ?.takeIf { it != LadderForScope.AUTO }
        if (winnerBand != null && wantedBand != null &&
            !sameBand(winnerBand, wantedBand)
        ) {
            _uiState.update {
                it.copy(actionMessage = qualityFallbackMessage(wantedBand, winnerBand))
            }
            val actualOption = exactBandOption(scopeLadder.options, winnerBand)
                ?: (rungForBand(scopeLadder, print.resolution.wire) ?: scopeLadder.autoOption)
                    ?.let { it.copy(band = winnerBand, title = bandDisplayName(winnerBand), sizeBytes = null, backupHandles = emptyList(), recipePlan = it.recipePlan?.copy(band = winnerBand)) }
            if (actualOption != null) {
                stageAutoLadder(actualOption, scopeLadder, explicitStart = true, directKey = directKey, extraBackupHandles = fallbackPrintHandles(print))
                return
            }
        }
        // Auto winner truth: the race crowned a band other than
        // the resolver start the pill/sheet promised (that band
        // failed on every copy). Name the actual band; the locked
        // winner staging below already pins it.
        if (winnerBand != null && wantedBand == null) {
            val promised = autoStartBandForLadder(scopeLadder)
            if (promised != null && !sameBand(winnerBand, promised)) {
                _uiState.update {
                    it.copy(
                        actionMessage = "Auto: ${bandDisplayName(promised)} " +
                            "is not available - playing " +
                            "${bandDisplayName(winnerBand)} instead.",
                    )
                }
            }
        }
        val explicitOption = pending?.let { band ->
            exactBandOption(scopeLadder.options, band)
                ?: (rungForBand(scopeLadder, print.resolution.wire) ?: scopeLadder.autoOption)
                    ?.let { it.copy(band = band, title = bandDisplayName(band), sizeBytes = null, backupHandles = emptyList(), recipePlan = it.recipePlan?.copy(band = band)) }
        }
        if (explicitOption != null) {
            stageAutoLadder(explicitOption, scopeLadder, explicitStart = true, directKey = directKey, extraBackupHandles = fallbackPrintHandles(print))
            return
        }
        // Bandaa: print resolution is UNKNOWN (tier only said HD) —
        // rungForBand misses and nothing staged, so the player had no
        // ladder to expand. The ladder's Auto rung is the same copy.
        val baseOption = rungForBand(scopeLadder, print.resolution.wire)
            ?: scopeLadder.autoOption
        if (winnerBand != null && baseOption != null) {
            // Auto race winner: lock THIS band once. Staging the
            // print/auto-default band here relabelled the winner
            // and let the player constraint fight the minted file.
            val winnerOption = exactBandOption(scopeLadder.options, winnerBand)
                ?: baseOption.copy(
                    band = winnerBand, title = bandDisplayName(winnerBand),
                    sizeBytes = null, backupHandles = emptyList(),
                    recipePlan = baseOption.recipePlan?.copy(band = winnerBand),
                )
            stageAutoLadder(
                winnerOption, scopeLadder, explicitStart = false,
                directKey = directKey, lockedAutoBand = winnerBand, extraBackupHandles = fallbackPrintHandles(print),
            )
        } else {
            baseOption?.let {
                stageAutoLadder(it, scopeLadder, explicitStart = false, directKey = directKey, extraBackupHandles = fallbackPrintHandles(print))
            }
        }
    }

    private fun playRecipeMint(
        minted: MintedRecipe,
        plan: RecipePlan,
        runner: RecipeRunner,
        result: V2PlayResult,
        print: RankedPrint,
        external: Boolean,
        generation: String? = CacheGeneration.current,
    ): Boolean {
        // Stale mint result: dropped, caller must not fall back.
        if (dropStaleEpisodeResolve(
                episodeResolveGate.capture(), print.season, print.episodeFrom, "playRecipeMint",
            )
        ) return true
        val title = _uiState.value.post?.let { it.cleanTitle ?: it.title } ?: "Stream"
        val key = PlayerSessionStore.Instance.stageDirectUrl(minted.fileUrl)
        PlayerSessionStore.Instance.stageHeaders(key, minted.headers)
                PlayerSessionStore.Instance.stageRangeSupported(key, minted.rangeSupported)
        // Lane3: this copy's proven external subtitles ride the key
        // exactly like the candidate path's winner tracks — without
        // this the recipe path (the proven-copy path) opened with no
        // external subtitle rows and no English-default pick.
        PlayerSessionStore.Instance.stageTracks(key, recipeSubtitleTracks(minted.recipe))
        PlayerSessionStore.Instance.stageCoverage(key, result.coverage)
        PlayerSessionStore.Instance.stageSegments(key, result.segments)
        PlayerSessionStore.Instance.stageRecipePlan(
            key,
            plan.copy(
                band = minted.band ?: plan.band,
                mintedRecipeId = minted.recipe.recipeId,
            ),
            generation = generation,
        )
        val fallbacks = fallbackPrintHandles(print)
        PlayerSessionStore.Instance.stageFailover(key, fallbacks, generation = generation)
        val scope = stageSyncScope(key, print.season, print.episodeFrom, backupHandles = fallbacks)
        rememberWatchStart(scope)
        // G5 (9 Dec 2026): the winner's band is the print the server
        // ranked first — stage it as a non-explicit start, so the
        // player's auto default outranks it when Auto is on, exactly as
        // the candidate path does above.
        val scopeLadder = if (print.season != null && print.episodeFrom != null && !print.isPacked) {
            ladderForEpisode(print.season, print.episodeFrom)
        } else {
            _uiState.value.ladder
        }
        stageBundleLadder(scopeLadder, print, directKey = key, winnerBand = minted.band)
        // Filesunny 409: plan staged only under the direct key left
        // every other ladder rung handle plan-less; a quality hop
        // onto one loaded the legacy stream door, which backend
        // refuses for recipe copies. Stage each rung's own plan
        // (else the winner plan carried to that band) under its
        // handle + backups, never overwriting a staged plan.
        val winnerPlan = plan.copy(
            band = minted.band ?: plan.band,
            mintedRecipeId = minted.recipe.recipeId,
        )
        scopeLadder.options.forEach { option ->
            val rungPlan = option.recipePlan ?: winnerPlan.carriedAcrossQualitySwitch(option.band)
            if (rungPlan != null) {
                (listOf(option.streamId) + option.backupHandles)
                    .filter { it.isNotBlank() && it != key }
                    .forEach { handle ->
                        if (PlayerSessionStore.Instance.peekRecipePlan(handle) == null) {
                            PlayerSessionStore.Instance.stageRecipePlan(
                                handle, rungPlan, generation = generation,
                            )
                        }
                    }
            }
        }
        _uiState.update {
            it.copy(actionMessage = actionMessageAfterPlayableProof(it.actionMessage, playableProof = true))
        }
        advancePlayResolve(PlayResolveStage.STARTING_PLAYBACK)
        // First-frame truth: the mint stages the `played` report
        // under the direct key; the player sends it only when a
        // frame actually renders. An external player shows no
        // frame here, so its pending report simply expires —
        // never a played vote for a picture nobody saw.
        PlayerSessionStore.Instance.stagePendingPlayedReport(
            key, plan, minted.recipe, mintedBand = minted.band,
            generation = generation,
        )
        viewModelScope.launch {
            if (external) _navEvents.emit(DetailNavigationEvent.OpenExternal(key, minted.fileUrl))
            else _navEvents.emit(DetailNavigationEvent.PlayStream(key, title, effectiveDetailAudioPick(), consumeTransferStartMs()))
        }
        return true
    }

    /**
     * Play the inline copy itself fullscreen: the exact URL/headers
     * already proven playable on Detail, staged as a direct key
     * exactly like a recipe mint winner ([playRecipeMint]). Used
     * when a parallel bundle re-resolve fails — the viewer must
     * never read "Nothing playable" over a playing copy. The
     * pre-resolved recipe plan rides along when it names this
     * copy, so protocol truth and mid-play re-mint survive.
     */
    private fun playInlineCopy(
        print: RankedPrint,
        preview: DetailInlinePreview,
        external: Boolean,
    ): Boolean {
        if (preview.url.isBlank()) return false
        val title = _uiState.value.post?.let { it.cleanTitle ?: it.title } ?: "Stream"
        val key = PlayerSessionStore.Instance.stageDirectUrl(preview.url)
        PlayerSessionStore.Instance.stageHeaders(key, preview.headers)
        if (preview.subtitles.isNotEmpty()) {
            PlayerSessionStore.Instance.stageTracks(key, preview.subtitles)
        }
        freshPreresolved(print.releaseId)?.recipePlan()
            ?.takeIf { plan ->
                preview.recipeId == null ||
                    plan.recipes.any { it.recipeId == preview.recipeId }
            }
            ?.let { plan ->
                PlayerSessionStore.Instance.stageRecipePlan(
                    key,
                    plan.copy(
                        band = preview.band ?: plan.band,
                        mintedRecipeId = preview.recipeId ?: plan.mintedRecipeId,
                        protocol = preview.protocol ?: plan.protocol,
                    ),
                    generation = detailGeneration,
                )
            }
        val fallbacks = fallbackPrintHandles(print)
        PlayerSessionStore.Instance.stageFailover(key, fallbacks, generation = detailGeneration)
        val scope = stageSyncScope(key, print.season, print.episodeFrom, backupHandles = fallbacks)
        rememberWatchStart(scope)
        val scopeLadder = if (print.season != null && print.episodeFrom != null && !print.isPacked) {
            ladderForEpisode(print.season, print.episodeFrom)
        } else {
            _uiState.value.ladder
        }
        stageBundleLadder(scopeLadder, print, directKey = key, winnerBand = preview.band)
        _uiState.update {
            it.copy(actionMessage = actionMessageAfterPlayableProof(it.actionMessage, playableProof = true))
        }
        advancePlayResolve(PlayResolveStage.STARTING_PLAYBACK)
        viewModelScope.launch {
            if (external) _navEvents.emit(DetailNavigationEvent.OpenExternal(key, preview.url))
            else _navEvents.emit(
                DetailNavigationEvent.PlayStream(
                    key, title, effectiveDetailAudioPick(), consumeTransferStartMs(),
                ),
            )
        }
        return true
    }

    /**
     * True nothing-playable verdict: drop this scope's placeholder
     * Continue Watching row (see
     * [shouldRemoveContinueWatchingOnNothingPlayable]) so Home
     * never offers a title that cannot play. Real progress stays.
     */
    private fun pruneStaleContinueWatching(season: Int?, episode: Int?) {
        val post = _uiState.value.post ?: return
        val ref = post.workRef?.takeIf { it.isNotBlank() }
            ?: localOnlyWorkRef(post.id, workId) ?: return
        val scopeSeason = season ?: 0
        val scopeEpisode = episode ?: 0
        viewModelScope.launch {
            runCatching {
                val row = watchHistoryDao.findScope(ref, scopeSeason, scopeEpisode)
                if (row != null &&
                    shouldRemoveContinueWatchingOnNothingPlayable(row.positionMs, row.durationMs)
                ) {
                    watchHistoryDao.remove(ref, scopeSeason, scopeEpisode)
                }
            }
        }
    }

    private suspend fun playV2Bundle(
        result: V2PlayResult,
        print: RankedPrint,
        external: Boolean,
        generation: String? = CacheGeneration.current,
    ): Boolean {
        val resolveToken = episodeResolveGate.capture()
        if (dropStaleEpisodeResolve(
                resolveToken, print.season, print.episodeFrom, "playV2Bundle",
            )
        ) return true
        // Hybrid recipe engine (10 Dec 2026): a recipe answer mints at
        // Play time, never at pre-resolve time — the mint TTL is short
        // (minutes for some hosts), so a mint from the detail-open
        // pre-resolve would be dead by the tap. The mint runs here, in
        // the Play-press launch, before the candidate path below; a
        // recipe-only answer has no renditions at all, so the candidate
        // path would return false without ever trying.
        // 3864 ROOT CAUSE: recipes were minted only when renditions were
        // EMPTY, and otherwise discarded — a bundle carrying a vidout
        // candidate PLUS cineverse/vidrift recipes exposed vidout alone,
        // and its refusal had no fallback.
        // 3902: staging the plan behind an instantly-playing candidate
        // still left Auto on the refusing rank-1 until an error walk.
        // Now a non-empty plan ALWAYS races first (manual pick with its
        // head start, Auto as a plain parallel race); candidates below
        // are only the no-plan / race-all-failed fallback, and they
        // still stage the full plan for in-player host fallback.
        val manualPlan = pendingManualRecipePlan
        pendingManualRecipePlan = null
        val autoPlan = pendingAutoRecipePlan
        pendingAutoRecipePlan = null
        // Explicit-band stamp: capture the pick BEFORE
        // stageBundleLadder consumes it for ladder labelling
        // (not cleared here — staging still owns that), and stamp
        // it on the merged plan before any join/race. mergedWith
        // keeps the bundle's metadata, so an explicit 720p pick
        // otherwise raced the bundle's top-tier 1080p band and
        // could join/crown the Auto warm winner under 720p.
        val explicitBand = pendingExplicitPlayBand
        // 3872: mergedWith keeps first metadata — re-point at the
        // manual pick so it, not rank 1, is the recommended host.
        val plan = (result.recipePlan()?.mergedWith(manualPlan)?.mergedWith(autoPlan)
            ?: manualPlan?.mergedWith(autoPlan) ?: autoPlan).withSubtitlePreference()
            ?.let { merged ->
                if (explicitBand != null) merged.copy(band = explicitBand)
                else merged
            }
            ?.let { merged ->
                manualPlan?.recommendedRecipeId
                    ?.takeIf { id -> merged.recipeById(id) != null }
                    ?.let { merged.startingAt(it) } ?: merged
            }
        // Generation P1: a merged plan containing the pending
        // ladder plan is only as fresh as the layout it came from;
        // stamp staging with the older source, not the bundle's.
        val stagingGeneration =
            if (manualPlan != null || autoPlan != null) detailGeneration else generation
        val manualStartId = manualPlan?.recommendedRecipeId
            ?.takeIf { id -> plan?.recipeById(id) != null }
        // Wave recipes: the plan that survives the mint race (final
        // wave, tried ids, has_more) is what candidate fallback stages
        // for Player first-frame failover — never the dead wave 1.
        var effectivePlan = plan
        if (shouldRaceRecipePlan(plan)) {
            val racePlan = plan!!
            val runner = recipeRunner()
            // Per-recipe budget inside the runner (3864): a hanging or
            // refusing host costs its own budget, then the next host is
            // tried. No whole-walk timeout cancelling untried hosts.
            // Detail mint race join: Auto Play reuses the mint started
            // at Detail open (same print/band/best+2); a manual pick
            // always races from its own host.
            val autoPlay = isAutoPlay(manualStartId)
            // Auto joins the Detail/Home warm on Wi-Fi and mobile
            // alike: the warm already raced Auto bands under the
            // same ceiling, and joinDetailMintRace re-checks band,
            // winner ceiling, plan membership and freshness. The
            // old mobile refusal re-minted the same copies at Play.
            val pin = pendingInlineTransfer?.takeIf { it.releaseId == print.releaseId }
            pendingInlineTransfer = null
            val inlineTransfer = pin != null
            val exactRecipeId = pin?.recipeId?.takeIf { id ->
                racePlan.recipes.any { it.recipeId == id }
            }
            val joined = if (manualStartId == null) {
                joinDetailMintRace(
                    print, racePlan, inlineTransfer, exactRecipeId,
                    explicitBand = explicitBand,
                )
            } else null
            val attemptRunner = joined?.second ?: runner
            // Wave recipes: wave 1 all-failed mint is NOT the end —
            // silently fetch wave 2/3/… (next ranked batch, tried ids
            // excluded, same print/band) and race each, until one
            // mints or has_more_recipes says truly no more. No card.
            // Only then does the candidate path below run.
            val outcome = raceRecipeWaves(
                initialPlan = racePlan,
                runner = runner,
                firstAttempt = {
                    joined?.first ?: if (exactRecipeId != null) {
                        // Join missed (expired/evicted mint): re-mint
                        // the SAME recipe, never race a different copy.
                        runner.mintFrom(racePlan, exactRecipeId)
                    } else if (manualStartId != null) {
                        runner.mintFrom(racePlan, manualStartId)
                    } else {
                        runner.mintForPlay(
                            racePlan, autoRace = autoPlay,
                            autoMaxHeight = autoRaceMaxHeight(),
                        )
                    }
                },
                autoRace = autoPlay,
                autoMaxHeight = autoRaceMaxHeight(),
                fetchNextWave = { excludeIds ->
                    com.raddstream.app.player.recipe.DetailApiCount
                        .logSnapshot("wave-fetch")
                    val next = runCatching {
                        withTimeout(PRERESOLVE_TIMEOUT_MS) {
                            catalogRepository.playV2(
                                print.releaseId,
                                prefer = DataSaver.playPrefer(dataSaver, onWifi),
                                legacyReleaseId = releaseIdUsesLegacyNamespace(workId, print.guideUnitId),
                                quality = racePlan.band ?: initialPlayBand(print),
                                excludeRecipeIds = excludeIds,
                                batchLimit = RecipeWavePolicy.BATCH_LIMIT,
                            )
                        }
                    }.getOrNull()
                    Log.i("DetailMintRace", "waveFetch exclude=" + excludeIds.size +
                        " recipes=" + (next?.recipes?.size ?: -1) +
                        " hasMore=" + next?.hasMoreRecipes +
                        " total=" + next?.totalRecipes)
                    next?.recipePlan()?.copy(
                        subtitleLanguage = racePlan.subtitleLanguage,
                    )
                },
            )
            effectivePlan = outcome.plan
            // Mint race finished after a newer episode tap: the
            // minted copy is stale identity — drop, never crown.
            if (dropStaleEpisodeResolve(
                    resolveToken, print.season, print.episodeFrom, "playV2Bundle-mint",
                )
            ) return true
            when (val attempt = outcome.attempt) {
                is RecipeRunner.MintAttempt.Minted -> {
                    if (playRecipeMint(attempt.minted, outcome.plan, attemptRunner, result, print, external, stagingGeneration)) {
                        return true
                    }
                }
                is RecipeRunner.MintAttempt.AllFailed -> {
                    // Every wave failed / truly no more: fall through
                    // to the candidate path when the server also sent
                    // candidates; a recipe-only answer lands on the
                    // "No verified copy" exit below.
                }
            }
        }
        if (dropStaleEpisodeResolve(
                resolveToken, print.season, print.episodeFrom, "playV2Bundle-candidate",
            )
        ) return true
        val winner = result.bundle.renditions.firstOrNull() ?: return false
        val streamId = winner.streamId?.takeIf { it.isNotBlank() } ?: return false
        val playUrl = winner.playUrl?.takeIf { it.isNotBlank() } ?: return false
        PlayerSessionStore.Instance.stageFailover(
            streamId,
            result.bundle.renditions.drop(1).mapNotNull { it.streamId } +
                fallbackPrintHandles(print),
            generation = generation,
        )
        PlayerSessionStore.Instance.stageCoverage(streamId, result.coverage)
        // Gap A3: the winner's subtitle tracks ride the handle the same way
        // its coverage does — the player stamps them onto the rendition
        // when it opens the handle. A track with no URL can never be
        // fetched, so it is dropped here rather than staged to fail on.
        PlayerSessionStore.Instance.stageTracks(
            streamId,
            winner.tracks.mapNotNull { track ->
                val url = track.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SubtitleTrackInfo(
                    language = track.language,
                    kind = track.kind,
                    url = url,
                    format = track.format,
                    isDefault = track.isDefault,
                    forced = track.forced,
                )
            },
        )
        // MX #4: the winner's Skip Intro / Skip Recap windows ride the
        // handle the same way its coverage does — the player stamps them
        // onto the bundle when it opens the handle. An empty list stages
        // nothing: no segments, no button.
        PlayerSessionStore.Instance.stageSegments(streamId, result.segments)
        // G1 (9 Dec 2026): the v2 bundle's own per-URL headers ride the
        // handle the same way its coverage and tracks do — the player
        // stamps them onto the rendition when it opens the handle. Every
        // rendition stages its own, so a backup hop that re-opens a
        // runner-up still finds that copy's headers. Empty stages
        // nothing: a link the server sent no headers for plays exactly
        // as before.
        result.bundle.renditions.forEach { rendition ->
            val id = rendition.streamId?.takeIf { it.isNotBlank() } ?: return@forEach
            PlayerSessionStore.Instance.stageHeaders(id, rendition.headers)
        }
        // 3864: stage the FULL recipe plan under the winner handle. The
        // current copy is the recipe whose host matches the winner (else
        // the recommended one), so refusal falls to the NEXT rank.
        if (effectivePlan != null) {
            val plan = effectivePlan
            val currentRecipe = plan.ordered().firstOrNull { recipe ->
                recipe.host != null && winner.host != null &&
                    recipe.host.equals(winner.host, ignoreCase = true)
            } ?: plan.recommendedRecipe()
            val stagedPlan = plan.copy(mintedRecipeId = currentRecipe?.recipeId)
            PlayerSessionStore.Instance.stageRecipePlan(
                streamId, stagedPlan, generation = stagingGeneration,
            )
            result.bundle.renditions.drop(1).forEach { runnerUp ->
                runnerUp.streamId?.takeIf { it.isNotBlank() }?.let {
                    PlayerSessionStore.Instance.stageRecipePlan(
                        it, stagedPlan, generation = stagingGeneration,
                    )
                }
            }
            // Host-bound headers: candidate headers win, recipe headers
            // fill the gaps (Referer/Origin the candidate omitted) —
            // except a header output_headers removed with an empty
            // value: that removal wins over the page identity, or
            // the staged identity re-invents it (31 Dec vidbolt).
            val mergedHeaders = com.raddstream.app.http.HttpHeaders.merge(
                currentRecipe?.headers.orEmpty(),
                winner.headers,
                // Recipe-level removal wins over the candidate
                // identity too, not only output removal.
                currentRecipe?.headers.orEmpty()
                    .filterValues { it.isBlank() },
                currentRecipe?.outputHeaders.orEmpty()
                    .filterValues { it.isBlank() },
            )
            if (mergedHeaders.isNotEmpty()) {
                PlayerSessionStore.Instance.stageHeaders(streamId, mergedHeaders)
            }
        }
        // Candidate-fallback guard (todayfiles/gd 409): a
        // winner whose host is in the raced plan is a recipe
        // copy. If staging its plan was dropped (generation
        // flip), playLink would emit PlayStream plan=false and
        // the legacy door 409s — say so honestly instead, and
        // return handled so playPrint's fallback link cannot
        // emit the same dead handle. A staged plan (player
        // mints first) or a winner outside the plan loads.
        val winnerHostInPlan = effectivePlan?.ordered().orEmpty().any {
            it.host != null && winner.host != null &&
                it.host.equals(winner.host, ignoreCase = true)
        }
        if (effectivePlan != null && winnerHostInPlan) {
            PlayerSessionStore.Instance.stageRecipeHandle(
                streamId, generation = stagingGeneration,
            )
        }
        if (!candidateFallbackAllowed(
                hasRecipePlan = shouldRaceRecipePlan(effectivePlan),
                stagedPlanPresent =
                    PlayerSessionStore.Instance.peekRecipePlan(streamId) != null,
                winnerHostInPlan = winnerHostInPlan,
            )
        ) {
            Log.i(
                "DetailPlay",
                "candidateFallback blocked planLessRecipe host=" +
                    (winner.host ?: "unknown"),
            )
            _uiState.update {
                it.copy(actionMessage = "Couldn't play this copy. Please try again.")
            }
            endPlayResolve()
            return true
        }
        val link = RankedLink(
            streamId = streamId,
            linkId = winner.linkId?.toInt(),
            // A stream candidate is, by the server's own verdict, playable and not
            // dead — the dead ones never reach this list. Anything else would be
            // the client re-judging the server's ranking.
            health = LinkState.ACTIVE,
            ephemeral = winner.ephemeral,
            resumable = winner.resumable,
            playUrl = playUrl,
            label = winner.label,
            // kind is not served on a rendition: the playability alone decides
            // whether this is a page, and a stream candidate never is one.
            kind = null,
            playability = winner.playability,
            score = winner.linkScore,
            protocol = winner.protocol.wire.takeIf { it != "unknown" },
            mimeType = winner.mimeType,
        )
        // Session 153: stage the gated ladder's rungs for the winner's band
        // before playing, so a 402 on this print steps down to the next rung
        // instead of giving up. Only `playLadder` staged one before, so the
        // Play-button path had no step-down plan at all — a gated handle
        // that reached the player burned the whole start budget. The winner's
        // band is the print's resolution band; a rung with no band match
        // stages nothing, and the player falls back to its own failover.
        // 2-button detail (Nov 2026, P1 fix): the whole-work ladder is
        // EMPTY for a multi-episode series, so staging from it armed no
        // switch at all. Resolve the ladder for this print's own episode
        // instead — a pack (one file for the whole season) keeps the old
        // behaviour, because another episode's copies would be the wrong
        // content at a different quality.
        val scopeLadder = if (print.season != null && print.episodeFrom != null && !print.isPacked) {
            ladderForEpisode(print.season, print.episodeFrom)
        } else {
            _uiState.value.ladder
        }
        // G5 (9 Dec 2026): the winner's band is the print the server
        // ranked first, not a rung the viewer tapped — stage it as a
        // non-explicit start, so the player's auto default (phone 720p)
        // outranks it when Auto is on instead of starting at 1080p.
        stageBundleLadder(scopeLadder, print)
        playLink(link, external, print.season, print.episodeFrom)
        return true
    }

    /**
     * Nothing is resolved here: the server hands us an opaque handle plus OUR OWN redirector
     * for it, and the 302 happens at playback time. A link without either is not a link.
     *
     * [season] / [episode] are the scope this row belongs to, when the caller knows it. They
     * decide which resume point the player looks up, so an unknown scope is passed on as the
     * card's own rather than as a guess of 0/0.
     */
    fun playLink(link: RankedLink, external: Boolean = false, season: Int? = null, episode: Int? = null, backupHandles: List<String> = emptyList()) {
        if (futurePlayBlocked()) return
        val resolveToken = episodeResolveGate.capture()
        if (dropStaleEpisodeResolve(resolveToken, season, episode, "playLink")) return
        val title = _uiState.value.post?.let { it.cleanTitle ?: it.title } ?: "Stream"
        val playUrl = link.playUrl
        if (link.streamId.isBlank() || playUrl.isNullOrBlank()) {
            _uiState.update { it.copy(actionMessage = "This option is download-only.") }
            endPlayResolve()
            return
        }
        // Nothing plays here, so nothing is staged: no resume scope, no Continue-watching row,
        // no position lookup waiting on bytes that will never arrive. The provider's page opens
        // instead, and the viewer leaves this screen having watched nothing on our side.
        if (link.isProviderPage) {
            viewModelScope.launch {
                _navEvents.emit(DetailNavigationEvent.OpenProviderPage(link.streamId, title))
            }
            return
        }
        // Gap A2 follow-up: this is the fallback path (the server bundle failed
        // or timed out), and it used to launch a bare single-rendition bundle —
        // the 20 s watchdog could only retry the same slow address and then give
        // up, while sibling copies of the print sat unused. Stage the
        // caller-supplied runner-ups so a stall hops within the rung instead.
        // Only staged when non-empty: the v2-bundle caller already staged its
        // own runner-ups before reaching here, and an empty list would wipe
        // them (`stageFailover` replaces).
        if (backupHandles.isNotEmpty()) {
            PlayerSessionStore.Instance.stageFailover(
                link.streamId, backupHandles, generation = detailGeneration,
            )
        }
        val scope = stageSyncScope(
            link.streamId,
            season,
            episode,
            backupHandles = backupHandles,
        )
        rememberWatchStart(scope)
        _uiState.update {
            it.copy(actionMessage = actionMessageAfterPlayableProof(it.actionMessage, playableProof = true))
        }
        // DT-1: the handoff is next — the arc fills to its last stage
        // before the nav event fires (a no-op when no Play tap is in
        // flight, e.g. a sheet row played directly).
        advancePlayResolve(PlayResolveStage.STARTING_PLAYBACK)
        viewModelScope.launch {
            if (dropStaleEpisodeResolve(resolveToken, season, episode, "playLink-emit")) {
                return@launch
            }
            if (external) _navEvents.emit(DetailNavigationEvent.OpenExternal(link.streamId, playUrl))
            else _navEvents.emit(DetailNavigationEvent.PlayStream(link.streamId, title, effectiveDetailAudioPick(), consumeTransferStartMs()))
        }
    }

    /**
     * Put this scope at the top of Continue watching the moment playback is launched. The row
     * carries the catalog title and art so the rail never has to guess what a handle means;
     * [PlayerViewModel] owns the position from here on. A work the server could not name has
     * no handle, so there is no row to write — the player's own in-memory resume still works.
     */
    private fun rememberWatchStart(scope: PlayerSessionStore.SyncScope?) {
        val bound = scope ?: return
        val post = _uiState.value.post ?: return
        val title = post.cleanTitle?.takeIf { it.isNotBlank() } ?: post.title
        val now = System.currentTimeMillis()
        // A work-opened detail may carry post.id 0 (no v1 bridge): store
        // the negative work sentinel the v2 list rows use, so the CW tile
        // can route back by work id instead of being dropped as unroutable.
        val rowPostId = when {
            post.id > 0 -> post.id
            bound.workId > 0L && bound.workId <= Int.MAX_VALUE -> -bound.workId.toInt()
            else -> post.id
        }
        viewModelScope.launch {
            watchHistoryDao.insertIfAbsent(
                WatchHistoryEntity(
                    workRef = bound.workRef,
                    postId = rowPostId,
                    title = title,
                    posterUrl = post.posterUrl?.takeIf { it.isNotBlank() },
                    seasonNumber = bound.season,
                    episodeNumber = bound.episode,
                    positionMs = 0L,
                    durationMs = 0L,
                    updatedAt = now,
                    imdbRating = post.imdbRating,
                ),
            )
            // A row that already existed keeps its position but still moves to the top and
            // picks up art the detail screen may have learned since it was first written.
            watchHistoryDao.touch(
                workRef = bound.workRef,
                season = bound.season,
                episode = bound.episode,
                postId = rowPostId,
                title = title,
                posterUrl = post.posterUrl?.takeIf { it.isNotBlank() },
                imdbRating = post.imdbRating,
            )
        }
    }

    fun keepPrint(print: RankedPrint) {
        if (futurePlayBlocked()) return
        if (packPremiumLocked(print)) {
            _uiState.update {
                it.copy(actionMessage = "This season pack is part of Premium.")
            }
            return
        }
        // MX #7 — Kids Lock: downloads are a locked surface.
        if (_uiState.value.kidsMode) {
            _uiState.update { it.copy(actionMessage = "Downloads are locked in Kids Mode.") }
            return
        }
        // The viewer's real free cap, not the 480p default: the pack
        // plan/banner offered this print under freeQualityCap.
        if (!VipQualityGate.allowsPrint(print, premiumAccess, freeQualityCap)) {
            _uiState.update { it.copy(actionMessage = VipQualityGate.lockedMessage(freeQualityCap)) }
            return
        }
        // Wi-Fi-only is a gate, not a suggestion: starting a hundreds-of-megabytes
        // download on mobile data by accident is the expensive mistake it exists
        // to prevent. The message says where the switch lives, so the viewer is
        // never left guessing why the tap did nothing.
        // Data Saver mode (Dec 2026): Wi-Fi preference — this gate no
        // longer refuses here. The target (HLS engine vs device file) is
        // only known after the metadata ask in keep(), and the two targets
        // differ: a device-file keep proceeds and the download service
        // defers it to Wi-Fi, while an HLS keep still refuses. So the
        // gate lives in startKeep, target-aware, and this tap proceeds
        // to keep().
        val link = print.links.firstOrNull { !it.streamId.isBlank() && !it.isPageLink }
        if (link == null) {
            _uiState.update {
                it.copy(
                    actionMessage = if (print.links.any { row -> row.isPageLink }) PAGE_NOT_A_FILE
                    else "Nothing to download on this print yet.",
                )
            }
            return
        }
        // Same plan-less recovery as keepRung: a print keep
        // must not enqueue a recipe copy without its plan.
        val stagedPlan = PlayerSessionStore.Instance
            .peekRecipePlan(link.streamId)
        keep(
            handle = link.streamId,
            printLabel = print.qualityLabel.orEmpty(),
            // 1-21: the print's other copies, so a playlist first link can
            // be substituted with the first other copy that resolves to a file.
            backupHandles = print.links
                .filter { it.streamId.isNotBlank() && !it.isPageLink && it.streamId != link.streamId }
                .map { it.streamId },
            // Shape truth rides into keep(): a DASH print copy
            // substitutes to a file runner-up or refuses at the
            // gate — never enqueues as a shapeless file.
            protocol = link.protocol ?: stagedPlan?.protocol
                ?: stagedPlan?.recommendedRecipe()?.protocol,
            band = stagedPlan?.band,
            recipePlan = stagedPlan,
            coverageJson = partialPackedCoverageJson(
                print, print.season ?: 0, print.episodeFrom ?: 0,
            ),
        )
    }

    /**
     * Submits a genuine broken-stream or load failure report to the server
     * (never exposes raw upstream URLs or host names). Uses `reportLink`
     * when a stream handle is loaded and `submitContact` with valid server
     * categories (`"bug"` on detail load failure, `"content"` on stream issue).
     */
    fun reportBrokenStream(note: String = "") {
        val current = _uiState.value
        if (current.isReportingIssue) return
        _uiState.update { it.copy(isReportingIssue = true) }
        viewModelScope.launch {
            val title = current.post?.cleanTitle?.takeIf(String::isNotBlank)
                ?: current.post?.title
                ?: current.fallbackPost?.cleanTitle?.takeIf(String::isNotBlank)
                ?: current.fallbackPost?.title
                ?: "Title"
            val idTag = when {
                workId > 0L -> "work=$workId"
                resolvedPostId > 0 -> "post=$resolvedPostId"
                else -> "unknown"
            }
            val layout = current.layout
            // Report the ATTEMPTED scope, not S1E1's first link: the
            // episode Play would start (resume/next) at the viewer's
            // picked band (episode pick first, then work pick, else
            // the instant-start rung). Marking an unrelated link dead
            // punished a copy nobody tried. Only when no ladder
            // answers does the old first-link sample stand.
            val scopeEpisode = primaryScope(layout, current) ?: current.nextEpisode
            val scopeLadder = if (layout?.isSeriesLike == true && scopeEpisode != null) {
                ladderForEpisode(scopeEpisode.first, scopeEpisode.second)
            } else {
                current.ladder
            }
            val attemptedBand = scopeEpisode?.let { current.episodeBandPrefs[it] }
                ?: current.selectedBand
            val sampleHandle = reportHandleFor(scopeLadder, attemptedBand)
                ?: layout?.workPrints?.firstOrNull()?.links?.firstOrNull()?.streamId
                ?: layout?.seasons?.firstOrNull()?.episodes?.firstOrNull()?.prints?.firstOrNull()?.links?.firstOrNull()?.streamId
            val cleanNote = note.trim()
            val linkReported = if (!sampleHandle.isNullOrBlank()) {
                catalogRepository.reportLink(
                    handle = sampleHandle,
                    event = "dead_manual",
                    error = cleanNote.ifBlank { "user_reported_broken" },
                )
            } else {
                false
            }
            val bodyParts = buildList {
                add("Title: $title ($idTag)")
                if (layout?.isSeriesLike == true && scopeEpisode != null) {
                    add("Scope: S${scopeEpisode.first}E${scopeEpisode.second}")
                }
                attemptedBand?.takeIf { it != LadderForScope.AUTO }?.let { add("Quality: $it") }
                current.error?.let { add("Load error: $it") }
                if (cleanNote.isNotBlank()) add("Viewer note: $cleanNote")
                else add("Reported a problem from detail screen.")
            }
            val contactSaved = catalogRepository.submitContact(
                category = if (current.error != null) "bug" else "content",
                subject = "Broken stream report: $title",
                body = bodyParts.joinToString("\n"),
                accountHint = null,
            )
            _uiState.update {
                it.copy(
                    isReportingIssue = false,
                    actionMessage = if (contactSaved || linkReported) {
                        "Thanks — we've sent your report."
                    } else {
                        "Couldn't send the report right now. Please try again."
                    },
                )
            }
        }
    }
}

/** How many runner-ups a playlist primary may resolve while looking for a file (1-21). */
internal const val MAX_KEEP_BACKUP_RESOLVES = 3

/** 3714: ceiling for the primary download resolve — "Preparing" must end. */
internal const val KEEP_PRIMARY_RESOLVE_TIMEOUT_MS = 30_000L

/** 3714: ceiling per runner-up resolve — a preference, never a hostage. */
internal const val KEEP_BACKUP_RESOLVE_TIMEOUT_MS = 10_000L

/**
 * Lane 3 (7 Dec 2026): how many runner-ups a non-resumable FILE primary
 * may resolve while looking for a resumable one. Six, not three: the
 * first resumable 720p runner-up for Toy Story 5 (print 4730) sits at
 * backup index 5 of the rung — live-measured 7 Dec — and the old bound
 * of three only ever tried the two non-resumable 4710 copies and one
 * dead 4733 link, so the preference never fired. The loop still stops
 * at the first resumable winner, so the bound is only paid when no
 * runner-up in the window resumes.
 */
internal const val MAX_KEEP_RESUMABLE_RESOLVES = 6

/**
 * Which handle a download tap actually downloads, and on which system.
 * [handle] is the primary handle, or the first runner-up that resolved to
 * a real file; [remainingBackups] are the runner-ups not yet tried, for the
 * device-file path's retry failover. [primaryResolveFailed] is true when
 * the primary metadata ask itself failed, so the caller can say so out
 * loud instead of leaving a dead first tap silent.
 */
internal data class KeepDownloadChoice(
    val handle: String,
    val target: KeepTarget,
    val sizeBytes: Long?,
    val resumable: Boolean,
    val remainingBackups: List<String>,
    val primaryResolveFailed: Boolean,
    /**
     * Reuse-proven-play-link (Dec 2026): the resolved descriptor of the
     * handle this choice names — the primary's, or the winning
     * runner-up's — so the download path reuses the metadata ask
     * already paid instead of asking again. Null when the choice was
     * made without a descriptor (a failed primary ask). The pairing is
     * the caller's contract: the descriptor names the chosen handle,
     * never another copy's (the server mints fresh handles per resolve,
     * so the descriptor carries no field that names the asked handle).
     */
    val meta: StreamResponse? = null,
    /**
     * Exact download (14 Dec 2026): the primary resolved to a
     * DIFFERENT quality than the picked band and no runner-up named
     * the picked quality either. Nothing may start from this choice —
     * the caller says so instead of downloading the wrong quality.
     */
    val exactBandRefused: Boolean = false,
)

/**
 * The backup-substitution decision (1-21), pure so a unit test pins every
 * branch without a ViewModel. A user download must land in MediaStore —
 * the keep engine is the wrong engine for a user tap — so when the primary
 * descriptor is a playlist and a runner-up resolves to a real file, the
 * file runner-up wins: the download is that handle, on the device-file
 * path, with its own size and resumable flag, and the runner-ups after it
 * ride along for retry failover. A runner-up only counts when its
 * descriptor routes to DeviceFile AND its substitution, if any, is
 * acceptable for the picked [band] (see [StreamResponse.substitutionAcceptableFor] —
 * the 1-2 rule: never fetch a different file than the viewer picked, with
 * a same-quality substitution the one exception the server itself names).
 * When no runner-up names a file, the playlist primary stands and the
 * keep engine is the unchanged fallback; when the primary is already a
 * file, it stands and every runner-up rides along for retry failover; a
 * failed primary ask falls through to the device path exactly as before.
 */
internal fun chooseKeepDownload(
    primaryHandle: String,
    primaryMeta: StreamResponse?,
    backups: List<Pair<String, StreamResponse?>>,
    /** The picked band ("720p"), or null when the caller never named one — null keeps the strict 1-2 rule. */
    band: String? = null,
): KeepDownloadChoice {
    val primaryTarget = if (primaryMeta != null && primaryMeta.success) {
        keepTargetFor(primaryMeta.mimeType, primaryMeta.kind, primaryMeta.fileSizeBytes)
    } else {
        KeepTarget.DeviceFile
    }
    val primaryFailed = primaryMeta == null
    // Exact download (14 Dec 2026): the PRIMARY was never judged —
    // only runner-up substitutions were. A 720p handle whose resolve
    // substituted the 4K file stood as the choice and downloaded
    // 24.9 GB. A primary substitution to another quality is refused
    // exactly like a runner-up's: the first runner-up that resolves
    // to the picked quality (file or playlist) wins; none means
    // refuse out loud, never download the wrong quality. The
    // substituted primary never rides along as a retry backup either.
    if (primaryMeta != null && primaryMeta.success &&
        !primaryMeta.substitutionAcceptableFor(primaryHandle, band)
    ) {
        for ((index, backup) in backups.withIndex()) {
            val (backupHandle, backupMeta) = backup
            if (backupMeta == null || !backupMeta.success || backupMeta.streamId == null) continue
            if (!backupMeta.substitutionAcceptableFor(backupHandle, band)) continue
            return KeepDownloadChoice(
                handle = backupHandle,
                target = keepTargetFor(backupMeta.mimeType, backupMeta.kind, backupMeta.fileSizeBytes),
                sizeBytes = backupMeta.fileSizeBytes?.takeIf { it > 0 },
                resumable = backupMeta.resumable ?: false,
                remainingBackups = backups.drop(index + 1).map { it.first },
                primaryResolveFailed = false,
                meta = backupMeta,
            )
        }
        return KeepDownloadChoice(
            handle = primaryHandle,
            target = primaryTarget,
            sizeBytes = null,
            resumable = false,
            remainingBackups = emptyList(),
            primaryResolveFailed = false,
            meta = primaryMeta,
            exactBandRefused = true,
        )
    }
    if (primaryTarget != KeepTarget.EngineHls) {
        // 7 Dec 2026 (build 2817): a file primary that cannot resume yields
        // to a resumable runner-up. The 720p copy's upstream ignores Range,
        // so a pause restarts the whole download from zero; a resumable
        // runner-up is a download the viewer can actually pause and resume.
        // The non-resumable primary rides along last — a download that
        // completes beats none — after every runner-up that was not tried.
        if (primaryMeta?.resumable != true) {
            for ((index, backup) in backups.withIndex()) {
                val (backupHandle, backupMeta) = backup
                if (backupMeta == null || !backupMeta.success || backupMeta.streamId == null) continue
                if (keepTargetFor(backupMeta.mimeType, backupMeta.kind, backupMeta.fileSizeBytes) != KeepTarget.DeviceFile) continue
                if (!backupMeta.substitutionAcceptableFor(backupHandle, band)) continue
                if (backupMeta.resumable != true) continue
                return KeepDownloadChoice(
                    handle = backupHandle,
                    target = KeepTarget.DeviceFile,
                    sizeBytes = backupMeta.fileSizeBytes?.takeIf { it > 0 },
                    resumable = true,
                    remainingBackups = backups.drop(index + 1).map { it.first } + primaryHandle,
                    primaryResolveFailed = primaryFailed,
                    meta = backupMeta,
                )
            }
        }
        return KeepDownloadChoice(
            handle = primaryHandle,
            target = KeepTarget.DeviceFile,
            sizeBytes = primaryMeta?.fileSizeBytes?.takeIf { it > 0 },
            resumable = primaryMeta?.resumable ?: false,
            remainingBackups = backups.map { it.first },
            primaryResolveFailed = primaryFailed,
            meta = primaryMeta,
        )
    }
    for ((index, backup) in backups.withIndex()) {
        val (backupHandle, backupMeta) = backup
        if (backupMeta == null || !backupMeta.success || backupMeta.streamId == null) continue
        if (keepTargetFor(backupMeta.mimeType, backupMeta.kind, backupMeta.fileSizeBytes) != KeepTarget.DeviceFile) continue
        if (!backupMeta.substitutionAcceptableFor(backupHandle, band)) continue
        return KeepDownloadChoice(
            handle = backupHandle,
            target = KeepTarget.DeviceFile,
            sizeBytes = backupMeta.fileSizeBytes?.takeIf { it > 0 },
            resumable = backupMeta.resumable ?: false,
            remainingBackups = backups.drop(index + 1).map { it.first },
            primaryResolveFailed = primaryFailed,
            meta = backupMeta,
        )
    }
    return KeepDownloadChoice(
        handle = primaryHandle,
        target = KeepTarget.EngineHls,
        sizeBytes = primaryMeta?.fileSizeBytes?.takeIf { it > 0 },
        resumable = primaryMeta?.resumable ?: false,
        remainingBackups = emptyList(),
        primaryResolveFailed = primaryFailed,
        meta = primaryMeta,
    )
}

/** Which download system owns a copy. */
enum class KeepTarget {
    DeviceFile,
    EngineHls,
    /**
     * HLS-to-file (9 Dec 2026): a segmented playlist the viewer chose to "Save as file" —
     * a real `.mp4`/`.ts` file in Movies/RaddStream, fetched by [HlsFileDownloader].
     * Explicit only: nothing routes here without the viewer's own choice, and the mime
     * gate that refuses playlists as files still stands for every other path.
     */
    HlsFile,
}

/**
 * Reuse-proven-play-link (Dec 2026): the rung facts a Download tap
 * already knows from the prepare answer — the rung's size, and whether
 * its bytes are ciphertext. A tap that cannot say whether its copy is
 * ciphertext must not skip the resolve that would have said so, so a
 * caller without these facts passes null and the fast path stands down.
 */
internal data class PlayingRungFacts(
    /** The rung's known total from prepare. Null when prepare named none. */
    val sizeBytes: Long?,
    /** The rung's decrypt scheme ("aes-ctr") when its bytes are ciphertext. Null = plain bytes. */
    val decrypt: String?,
)

/**
 * Reuse-proven-play-link (Dec 2026): the Download tap for the rung the
 * viewer is already streaming. The player IS the proof — its handle,
 * kind, mime, protocol and resumable flag are the descriptor a resolve
 * would have fetched — so the tap costs zero metadata asks: the choice
 * carries a descriptor built from the player's own values into the
 * download path, and the server still verifies at download-press time,
 * so verified-only holds.
 *
 * Null when the tap is not on the playing handle (no playback, a
 * different handle), when the caller cannot name the rung's facts, or
 * when the copy is ciphertext: a ciphertext download needs the decrypt
 * node + key the resolve answer carries, and the player never holds
 * them, so the fast path stands down and the normal resolve fetches
 * them. Pure, so a unit test pins every branch without a ViewModel.
 */
internal fun playingKeepChoice(
    handle: String,
    playback: PlaybackInfo?,
    facts: PlayingRungFacts?,
    backupHandles: List<String> = emptyList(),
): KeepDownloadChoice? {
    val playing = playback ?: return null
    // The caller must know the rung's facts: a tap that cannot say
    // whether its copy is ciphertext must not skip the resolve that
    // would have said so.
    val known = facts ?: return null
    if (playing.streamId != handle) return null
    // A ciphertext copy's download needs the decrypt node + key the
    // resolve answer carries — the player never holds them — so the
    // fast path stands down and the normal resolve fetches them.
    if (!known.decrypt.isNullOrBlank()) return null
    // Batch B: only proven HLS is EngineHls. DASH has no saver
    // and must not be crowned as an HLS keep; unknown stays
    // unknown and falls to the descriptor rule below.
    val target = if (playing.resolvedProtocol() == "hls") {
        KeepTarget.EngineHls
    } else {
        keepTargetFor(playing.mimeType, playing.kind, known.sizeBytes)
    }
    val meta = StreamResponse(
        success = true,
        streamHandle = handle,
        kind = playing.kind,
        mimeType = playing.mimeType,
        fileSizeBytes = known.sizeBytes?.takeIf { it > 0 },
        resumable = playing.resumable,
        // G1: the playing link's own headers ride the download — a
        // header-gated copy downloads with the same headers it played with.
        headers = playing.httpHeaders,
    )
    return KeepDownloadChoice(
        handle = handle,
        target = target,
        sizeBytes = known.sizeBytes?.takeIf { it > 0 },
        resumable = playing.resumable,
        remainingBackups = if (target == KeepTarget.EngineHls) emptyList() else backupHandles,
        primaryResolveFailed = false,
        meta = meta,
    )
}

/**
 * HLS-to-file (9 Dec 2026): whether a download tap offers the viewer the choice between
 * the engine keep and "Save as file". Only a genuine playlist (EngineHls) has anything
 * to choose — a file keep has one path, and the choice is the explicit gate that keeps
 * the mime gate honest: HLS never becomes a public file without the viewer asking for
 * it. Pure, so a unit test pins it without a ViewModel.
 */
/**
 * Which download system owns a copy, from its resolved descriptor — not its mime alone.
 * (1-20: a mime-only rule routed a file link with an mpegurl mime to the keep engine.)
 * A segmented playlist goes to the keep engine, which fetches segments; everything else stays
 * a device file. The rule is the engine's own [KeepIdentity.linkKindFor], so the
 * detail screen and the engine can never disagree about what HLS is.
 */
internal fun keepTargetFor(
    mimeType: String?,
    kind: String? = null,
    fileSizeBytes: Long? = null,
): KeepTarget =
    if (KeepIdentity.linkKindFor(mimeType, null, kind, fileSizeBytes) == CacheCoordinator.KIND_HLS) {
        KeepTarget.EngineHls
    } else {
        KeepTarget.DeviceFile
    }

/**
 * Screenshot pass 3 (30 Nov 2026): the work title a download row is
 * filed under. The Detail keep paths wrote `post.cleanTitle ?: post.title`
 * inline — a blank `cleanTitle` (an empty string, not null) passed
 * through as `""`, and the repository then normalised a blank title to
 * the literal "Video", which the row paints as "Untitled download" (the
 * four untitled rows on build 2484). Blank-safe here: the cleaned title
 * when it has content, else the raw title, else the "Stream" fallback the
 * null-post path always used. Pure, so a unit test pins the blank case
 * without a ViewModel. Two overloads because Detail's state holds a
 * [PostDetail] while the tests (and any list caller) hold a [Post] —
 * both carry the same two title fields, and both go through the one
 * core below. Used by both Detail keep call sites
 * ([DetailViewModel.keep] and the batch keep).
 */
internal fun downloadMetadataSnapshot(
    post: PostDetail?,
    option: com.raddstream.app.player.QualityOption?,
    season: Int? = null,
    episode: Int? = null,
): DownloadMetadataSnapshot? = DownloadMetadataSnapshot(
    year = post?.year,
    runtimeMinutes = post?.episodeGuide?.firstOrNull {
        it.season == (season ?: 0) && it.episode == (episode ?: 0)
    }?.runtimeMinutes?.takeIf { it in 3..600 } ?: post?.runtimeMinutes,
    genre = post?.genres?.split(",")?.firstOrNull()?.trim(),
    rating = post?.imdbRating,
    typeLabel = post?.contentType,
    originalLanguage = post?.originalLanguage ?: post?.language,
    audioLanguages = option?.audioLanguages.orEmpty(),
    subtitleLanguages = option?.subtitleLanguages.orEmpty(),
    castNames = post?.castNames?.split(",")?.map { it.trim() }.orEmpty(),
    synopsis = post?.synopsis,
    qualityBand = option?.band?.takeIf { it.isNotBlank() },
).sanitized()

internal fun downloadWorkTitle(post: Post?): String =
    downloadWorkTitle(post?.cleanTitle, post?.title)

internal fun downloadWorkTitle(detail: PostDetail?): String =
    downloadWorkTitle(detail?.cleanTitle, detail?.title)

private fun downloadWorkTitle(cleanTitle: String?, title: String?): String =
    cleanTitle?.takeIf { it.isNotBlank() }
        ?: title?.takeIf { it.isNotBlank() }
        ?: "Stream"

/**
 * One scope's progress, as an episode row shows it. `fraction` is null when
 * the file never reported a duration — the row paints no bar rather than
 * inventing one. `watched` is true only when the viewer ran to the end, not
 * when they merely opened it.
 */
data class EpisodeProgress(
    val fraction: Float?,
    val watched: Boolean,
    val remainingLabel: String?,
)

/** Exact inline copy pinned for fullscreen/rotate transfer. */
internal data class InlineTransferPin(
    val releaseId: Int,
    val recipeId: String? = null,
    val band: String? = null,
)

/** The exact print an inline copy came from, any season/episode. Pure. */
internal fun inlineTransferPrint(layout: ReleaseLayout, releaseId: Int): RankedPrint? =
    (layout.workPrints +
        layout.seasons.flatMap { season ->
            season.episodes.flatMap { it.prints } + season.packedPrints
        }).firstOrNull { it.releaseId == releaseId }

/** The Resume button's target: the latest scope this device stopped in. */
data class ResumePoint(
    val season: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
) {
    /** "Resume S1:E3 · 23 min left", or "Resume · 23 min left" for a whole work. */
    val label: String
        get() = "Resume" +
            (ContinueWatchingTile.scopeLabel(season, episode)?.let { " $it" } ?: "") +
            (ContinueWatchingTile.progressLabel(positionMs, durationMs)?.let { " · $it" } ?: "")
}

/**
 * The Resume button's target is the LATEST history event only,
 * judged by its write time — never the first resumable row in
 * list order and never an older resumable episode behind a
 * newer event. A latest event that finished, restarted at
 * zero, or stopped before the resume floor is a tombstone:
 * no resume is offered, exactly as the player's latest-event
 * seed treats it. Falling through to an older episode would
 * resurrect a place the viewer already left.
 */
fun resumePointFor(rows: List<WatchHistoryEntity>): ResumePoint? {
    val row = rows.maxByOrNull { it.updatedAt } ?: return null
    if (!row.resumable) return null
    return ResumePoint(row.seasonNumber, row.episodeNumber, row.positionMs, row.durationMs)
}

/**
 * Reverse reuse (8 Dec 2026): the local file for a play tap, or null.
 * A rung whose handle is already on this device plays the file — no
 * network, no resolve, instant. A rung with no local file streams as
 * before. The map is handle-keyed, so a 720p file never answers a
 * 1080p tap: the tap streams the quality it asked for. A blank stored
 * URI is not a file.
 */
fun localUriForHandle(downloadedLocalUris: Map<String, String>, streamId: String): String? =
    downloadedLocalUris[streamId]?.takeUnless { it.isBlank() }

/**
 * Reverse reuse (8 Dec 2026): the resume position a local play must
 * start from, or 0. The position belongs to the episode, not the file:
 * it applies only when the resume names the same scope the tap is
 * about to play (same season/episode, or a whole-work resume for a
 * tap that names no episode). A resume for another episode never moves
 * a local play — that tap starts at 0 and the resume stays where it
 * belongs. The caller still merges with the file's own stored position
 * (the player takes the newer of the two), so this is a candidate,
 * never an override.
 */
fun localPlayStartMs(resume: ResumePoint?, season: Int?, episode: Int?): Long {
    if (resume == null) return 0L
    if (season == null && episode == null) {
        // A tap that names no episode (a movie): only a whole-work
        // resume (season 0, episode 0) applies.
        return if (resume.season == 0 && resume.episode == 0) resume.positionMs else 0L
    }
    return if (resume.season == season && resume.episode == episode) resume.positionMs else 0L
}

/** One entry per watched scope, keyed by (season, episode). */
fun episodeProgressFor(rows: List<WatchHistoryEntity>): Map<Pair<Int, Int>, EpisodeProgress> =
    // Latest event per scope only: a duplicate scope row can
    // never let an older write overwrite the newest mark,
    // whatever order the caller listed them in.
    rows.groupBy { it.seasonNumber to it.episodeNumber }
        .values.map { scoped -> scoped.maxByOrNull { it.updatedAt }!! }
        .associate { row ->
            val watched = row.durationMs > 0L &&
                row.positionMs >= row.durationMs - WatchHistoryEntity.END_GUARD_MS
            (row.seasonNumber to row.episodeNumber) to EpisodeProgress(
                fraction = ContinueWatchingTile.progressFraction(row.positionMs, row.durationMs),
                watched = watched,
                // A watched episode has nothing left to promise: "Less than a minute left"
                // under a full bar is a lie about a finished episode.
                remainingLabel = if (watched) null
                    else ContinueWatchingTile.progressLabel(row.positionMs, row.durationMs),
            )
        }

/** The print the Resume button would play, or null when it has none. */
fun resumePrintFor(layout: ReleaseLayout, resume: ResumePoint?): RankedPrint? {
    if (resume == null) return null
    return if (resume.season > 0 && resume.episode > 0) {
        layout.seasons
            .firstOrNull { it.number == resume.season }
            ?.episodes?.firstOrNull { it.numberWithinSeason == resume.episode }
            ?.bestPrint
    } else {
        layout.workPrints.maxByOrNull { it.rankKey }
    }
}

/** Perf (29 Dec 2026): cast-photo lookups in flight at once — see loadCastPhotos. */
internal const val CAST_PHOTO_CONCURRENCY: Int = 4

/** Video first: max metadata wait for bundle/mint race. */
internal const val DETAIL_METADATA_VIDEO_GATE_MS: Long = 3_000L

/**
 * [map] with at most [concurrency] transforms running at once (a
 * [Semaphore] permit per item, taken in list order, so earlier items
 * start first). Results keep list order; a transform may still
 * publish its own side effect the moment it lands instead of waiting
 * for the whole batch. Pure coroutine plumbing, so the cap pins in a
 * unit test without a ViewModel.
 */
internal suspend fun <T, R> List<T>.mapWithConcurrencyCap(
    concurrency: Int,
    transform: suspend (T) -> R,
): List<R> = coroutineScope {
    val semaphore = Semaphore(concurrency)
    map { item -> async { semaphore.withPermit { transform(item) } } }.awaitAll()
}

/**
 * Detail redesign (Nov 2026): the print a season-page tile plays — the
 * episode's best print that can actually start here (plays on this
 * device, or opens the provider's own page), highest rank first. The
 * layout is already the gated one, so a VIP-locked copy never wins for
 * a free viewer. Null when the episode has no such print: the tile
 * shows dimmed and never calls play. Pure so a test can pin it without
 * a ViewModel.
 */
internal fun episodePlayPrint(
    layout: ReleaseLayout?,
    season: Int,
    episode: Int,
    audioLanguage: String? = null,
): RankedPrint? {
    val prints = layout?.seasons
        ?.firstOrNull { it.number == season }
        ?.episodes?.firstOrNull { it.numberWithinSeason == episode }
        ?.prints?.filter { it.playableHere || it.opensProviderPage }
        .orEmpty()
    // Hindi pick must never silently play a higher-ranked known
    // Japanese copy (Revyl Ep1 Hindi -> Ep2 Japanese): matching
    // audio first, unknown-language next, known-other never.
    val wire = com.raddstream.app.network.models.WireText
    val audio = wire.normalizeLanguage(audioLanguage)
        ?: return prints.maxByOrNull { it.rankKey }
    val wanted = setOfNotNull(audio, wire.audioFallbackLanguage(audio))
    return prints.filter { wire.normalizedLanguages(it.languages).any { l -> l in wanted } }
        .maxByOrNull { it.rankKey }
        ?: prints.filter { wire.normalizedLanguages(it.languages).isEmpty() }
            .maxByOrNull { it.rankKey }
}

/** "2 h 10 m", "1 h 40 m", "96 min" — null when the server sent no runtime. */
fun formatRuntimeMinutes(minutes: Int?): String? {
    if (minutes == null || minutes <= 0) return null
    return if (minutes < 60) "$minutes min"
    else {
        val hours = minutes / 60
        val rest = minutes % 60
        if (rest == 0) "$hours h" else "$hours h $rest m"
    }
}

/**
 * Filters related titles so the currently viewed work (matched by id, workRef,
 * or normalized title+year) and duplicate works never repeat in the Similar rail.
 *
 * Revyl 3395 (f8): the server files one TMDB poster path on several
 * unrelated works (Inception, The Marvels, Captain Marvel, Monster Island
 * and America Is Sinking all carry
 * .../t/p/original/7ULXMNvmZSi13zN3EZjz8wbER9B.jpg), so a rail of
 * different titles can still paint the same poster three times — which
 * reads as a duplicate bug. A rail keeps one card per poster image too:
 * a candidate whose poster was already kept is dropped, whatever its
 * title. A blank poster URL tracks nothing (a missing poster is not a
 * duplicate).
 */
/**
 * APK4510 pill truth: "VIP" only for a VIP viewer. A free viewer with
 * premium prints locked still watches free up to the cap — the old
 * pill said VIP and read as included. Gate off = no pill (F4).
 */
internal fun includedPillFor(
    hasPrints: Boolean,
    qualityGateEnabled: Boolean,
    serverVip: Boolean,
    freeQualityCap: String,
): String? = when {
    !hasPrints || !qualityGateEnabled -> null
    serverVip -> "VIP"
    else -> "Free · up to $freeQualityCap"
}

internal fun filterSimilarTitles(candidates: List<Post>, current: PostDetail): List<Post> {
    val selfTitle = current.cleanTitle?.takeIf { it.isNotBlank() } ?: current.title
    // workKey prefers the work ref, so a candidate without one never matches
    // a current title that has one — the title+year key must be tracked too,
    // or "Jawan!" would show as similar to "Jawan". Both keys go in the seen
    // set, for the current title and for every kept candidate.
    val selfKey = UserWords.workKey(current.workRef, selfTitle, current.year)
    val selfTitleKey = UserWords.workKey(null, selfTitle, current.year)
    val seen = mutableSetOf(selfKey, selfTitleKey)
    val seenPosters = mutableSetOf<String>()
    // APK4510: same work under twin post ids (same work/imdb/tmdb id,
    // different title spelling/year) painted twice in More Like This.
    val seenWorkIds = mutableSetOf<Long>()
    val seenImdbIds = mutableSetOf<String>()
    val seenTmdbIds = mutableSetOf<Int>()
    val out = ArrayList<Post>(candidates.size)
    for (post in candidates) {
        // 3685: blank/junk-only titles painted empty cards; same
        // imdb/tmdb is the same work under another post id.
        val clean = UserWords.detailTitle(
            post.displayTitleWire, post.cleanTitle, post.title,
            post.year, post.contentType, WireText.listOf(post.language),
        )
        if (clean.isBlank() || clean.equals("Untitled", true)) continue
        if (!current.imdbId.isNullOrBlank() && post.imdbId == current.imdbId) continue
        if (current.tmdbId != null && post.tmdbId == current.tmdbId) continue
        if (current.id > 0 && post.id == current.id) continue
        if (!current.workRef.isNullOrBlank() && post.workRef == current.workRef) continue
        val key = UserWords.workKey(post.workRef, post.displayTitle, post.year)
        val titleKey = UserWords.workKey(null, post.displayTitle, post.year)
        if (key in seen || titleKey in seen) continue
        // Register identity only for a KEPT card: a candidate dropped
        // for a duplicate poster used to register its work/imdb/tmdb
        // ids anyway, so its twin with its own poster was dropped too
        // and the title vanished from the rail entirely.
        if (post.workId != null && post.workId > 0L && post.workId in seenWorkIds) continue
        val imdbKey = post.imdbId?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        if (imdbKey != null && imdbKey in seenImdbIds) continue
        if (post.tmdbId != null && post.tmdbId > 0 && post.tmdbId in seenTmdbIds) continue
        val posterKey = posterIdentity(post.posterUrl)
        if (posterKey != null && posterKey in seenPosters) continue
        if (post.workId != null && post.workId > 0L) seenWorkIds.add(post.workId)
        if (imdbKey != null) seenImdbIds.add(imdbKey)
        if (post.tmdbId != null && post.tmdbId > 0) seenTmdbIds.add(post.tmdbId)
        if (posterKey != null) seenPosters.add(posterKey)
        seen.add(key)
        seen.add(titleKey)
        out.add(post)
    }
    // 3685 wrong rail: server order is weak (self first, genre-only
    // neighbours). Re-rank by shared known genres, same type, usable
    // poster, rating; server order breaks ties (stable sort).
    val mine = current.genreList.map { it.lowercase() }.toSet()
    // 3834 Lane C: language/industry/country/animation are relevance
    // too — a Hindi title's rail ranked same-genre English titles
    // level with Hindi ones, so server order (copy count) filled it.
    fun tokens(raw: String?): Set<String> =
        WireText.listOf(raw).map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    val myLanguages = tokens(current.language)
    val myIndustry = tokens(current.industry)
    val myCountry = tokens(current.country)
    fun score(post: Post): Int {
        val shared = post.genreList.count { it.lowercase() in mine }
        var s = shared * 10
        if (tokens(post.language).any { it in myLanguages }) s += 12
        if (tokens(post.industry).any { it in myIndustry }) s += 6
        if (tokens(post.country).any { it in myCountry }) s += 2
        if (current.isAnimated == true && post.isAnimated == true) s += 4
        if (!current.contentType.isNullOrBlank() &&
            post.contentType.equals(current.contentType, true)) s += 3
        if (com.raddstream.app.network.models.isUsableArtUrl(post.posterUrl)) s += 2
        if ((post.imdbRating?.toDoubleOrNull() ?: 0.0) >= 7.0) s += 1
        return s
    }
    return out.sortedByDescending { score(it) }.take(18)
}

/**
 * The visual identity of a poster URL for rail dedupe: the URL lowercased
 * with a TMDB size segment collapsed, so one image filed at two sizes
 * (`/t/p/w342/x.jpg` vs `/t/p/original/x.jpg`) still reads as one
 * poster. Other hosts keep their full URL — only the TMDB size segment
 * is normalized, so two different images never share a key. Null for a
 * blank URL (a missing poster is not a duplicate).
 */
internal fun posterIdentity(url: String?): String? {
    val trimmed = url?.trim()?.takeIf { it.isNotBlank() }?.lowercase() ?: return null
    return trimmed.replace(Regex("/t/p/[^/]+/"), "/t/p/")
}


/** E1..E7 order; current neighbours first (+1, -1), rest in order. */
internal fun episodeRaceOrder(current: Int, total: Int): List<Int> {
    val firstSeven = (1..minOf(7, total)).toList()
    val neighbours = listOf(current + 1, current - 1).filter { it in 1..total }
    return (neighbours + firstSeven).distinct().filter { it != current }
}

/**
 * Partial packed identity Detail knows for a print: type, season
 * and episode range, calibration needed, NO invented offsets.
 * Null for a single-episode/unknown print. Pure.
 */
internal fun partialPackedCoverageJson(
    print: RankedPrint, scopeSeason: Int, scopeEpisode: Int,
): String? {
    val from = print.episodeFrom ?: 0
    val to = print.episodeTo ?: 0
    val range = to > from && from > 0
    val packed = print.coverage.isPacked ||
        print.coverage == com.raddstream.app.network.models.CoverageType.EPISODE_RANGE ||
        range
    if (!packed) return null
    val typeWire = when {
        print.coverage.isPacked ||
            print.coverage ==
            com.raddstream.app.network.models.CoverageType.EPISODE_RANGE ->
            print.coverage.wire
        else -> "episode_range"
    }
    return com.raddstream.app.player.CoverageCodec.encode(
        com.raddstream.app.player.Coverage(
            typeWire = typeWire,
            season = print.season ?: scopeSeason,
            ordinal = scopeEpisode,
            offsetSeconds = null,
            needsOffsetCalibration = true,
            packWarning = null,
            firstEpisode = from,
            lastEpisode = to,
            episodes = emptyList(),
        ),
    )
}
