package com.raddstream.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.raddstream.app.brand.Brand
import com.raddstream.app.http.HeaderAwareHttpDataSourceFactory
import com.raddstream.app.http.MediaHeaderResolver
import com.raddstream.app.http.MediaHttpDataSource
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.player.AudioTrackMatcher
import com.raddstream.app.player.PlaybackErrorClass
import com.raddstream.app.player.PlaybackCache
import com.raddstream.app.player.PlaybackMediaItemFactory
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.surfaceRebindNeeded
import com.raddstream.app.player.preloadLoadControl
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.ImageLoader
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.isFutureDated
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.isUsableArtUrl
import com.raddstream.app.network.models.parseCastNames
import com.raddstream.app.ui.components.NotificationPermissionAsk
import com.raddstream.app.ui.components.shinyJadeBackground
import com.raddstream.app.ui.components.shouldAskNotificationPermission
import com.raddstream.app.ui.components.CapabilityChip
import com.raddstream.app.ui.components.cleanQualityBadge
import com.raddstream.app.ui.components.castPhotoUrl
import com.raddstream.app.ui.components.mergeCastAndDirectors
import com.raddstream.app.ui.components.mergeCastPhotos
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.DownloadQualitySelectorCard
import com.raddstream.app.ui.components.FallbackTone
import com.raddstream.app.ui.components.DetailBodySkeleton
import com.raddstream.app.ui.components.DetailSkeleton
import com.raddstream.app.ui.components.ErrorState
import com.raddstream.app.ui.components.ImageFallbackCard
import com.raddstream.app.ui.components.InlineLoadFailure
import com.raddstream.app.ui.components.PosterRailSkeleton
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.detailPrefetchUrls
import com.raddstream.app.ui.components.raddChipTextStyle
import com.raddstream.app.ui.components.IMAGE_LOADING_DEADLINE_MS
import com.raddstream.app.ui.components.MAX_IMAGE_AUTO_RETRIES
import com.raddstream.app.ui.components.MAX_POSTER_CANDIDATES
import com.raddstream.app.ui.components.isKnownLanguage
import com.raddstream.app.ui.components.posterCandidateUrls
import com.raddstream.app.ui.components.Pill
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.PanelAdCard
import com.raddstream.app.ui.components.PosterCard
import com.raddstream.app.ui.components.PremiumLockBadge
import com.raddstream.app.ui.components.PremiumLockSheet
import com.raddstream.app.ui.components.premiumRules
import com.raddstream.app.ui.components.premiumViewerIsVip
import com.raddstream.app.ui.components.TrailerHeroSurface
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.components.RatingBadge
import com.raddstream.app.ui.components.SectionHeader
import com.raddstream.app.ui.components.prefetchPosterArt
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.theme.RaddMockupPremiumGold
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.PressHaptics
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.ui.theme.rememberArtworkAccent
import com.raddstream.app.ui.components.isWhiteLogoArt
import com.raddstream.app.ui.components.isPlaceholderHeroArt
import com.raddstream.app.ui.components.isHeroPlaceholderArtUrl
import com.raddstream.app.ui.components.RaddTextSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.viewmodel.DetailDownloadProgress
import com.raddstream.app.viewmodel.DetailNavigationEvent
import com.raddstream.app.viewmodel.BatchEpisodeTarget
import com.raddstream.app.viewmodel.DetailInlinePreview
import com.raddstream.app.viewmodel.DetailViewModel
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.PremiumLockSheetState
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.EpisodeProgress
import com.raddstream.app.viewmodel.QualitySheetMode
import com.raddstream.app.viewmodel.QualitySheetRow
import com.raddstream.app.viewmodel.PlayerViewModel
import com.raddstream.app.viewmodel.QualitySheetState
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.detailWarmAudio
import com.raddstream.app.viewmodel.detailDownloadStateLabel
import com.raddstream.app.viewmodel.downloadMorphDescriptionFor
import com.raddstream.app.viewmodel.downloadMorphTextFor
import com.raddstream.app.network.models.Resolution
import com.raddstream.app.viewmodel.ResumePoint
import com.raddstream.app.viewmodel.SHEET_BAND_ORDER
import com.raddstream.app.viewmodel.SeasonGroup
import com.raddstream.app.viewmodel.SeriesDownloadKind
import com.raddstream.app.viewmodel.SeriesDownloadRow
import com.raddstream.app.viewmodel.bandDisplayName
import com.raddstream.app.viewmodel.copyAudioSubtitleLine
import com.raddstream.app.viewmodel.selectedCopyOption
import com.raddstream.app.viewmodel.formatRuntimeMinutes
import com.raddstream.app.viewmodel.detailClockMatchesSelection
import com.raddstream.app.viewmodel.FullscreenIntent
import com.raddstream.app.viewmodel.detailPosterDurationMs
import com.raddstream.app.viewmodel.fullscreenIntentClearsOnResolveEnd
import com.raddstream.app.viewmodel.fullscreenIntentMatchesResolve
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun DetailScreen(
    onBackClick: () -> Unit,
    onPlayStream: (streamId: String, title: String, audioLanguage: String?) -> Unit,
    /** A link the server calls a page: show the provider's own page rather than fail quietly. */
    onOpenProviderPage: (streamId: String, title: String) -> Unit = { _, _ -> },
    onOpenDownloads: () -> Unit = {},
    /** 2-button detail (Nov 2026): play a file already on this device ("✓ Downloaded"). */
    onPlayLocal: (uri: String, title: String, startMs: Long) -> Unit = { _, _, _ -> },
    /**
     * DT-2 (Dec 2026): the season sub-page's entry point, restored —
     * the Detail season header's "See all" opens [SeasonScreen] for
     * the selected season (the tile grid + batch episode download).
     * The inline dropdown + episode list stay the page's own way to
     * browse episodes; the sub-page is the compact way through a
     * 100+ episode season.
     */
    onOpenSeason: (Int) -> Unit = {},
    /** An actor in the cast row: open that actor's page. */
    onActorClick: (String) -> Unit = {},
    /** 3902: a genre chip tap opens Search filtered to that genre. */
    onGenreClick: (String) -> Unit = {},
    /** F18: tap on a tile in the Similar titles rail. */
    onPostClick: (Post) -> Unit = {},
    /** Detail review (Nov 2026, P1): the audio line opens Languages. */
    onOpenLanguages: () -> Unit = {},
    /** Premium lock sheet buy/restore door (existing VIP route). */
    onOpenVipUpgrade: () -> Unit = {},
    // Home fix (Nov 2026): direct play — the rail tile's play button opens
    // Detail with autoplay, so the tap starts the title instead of landing
    // on the two buttons. False everywhere else: the hero's Watch Now and
    // the shuffle still land on the two buttons, and the viewer presses
    // Play, once. An explicit play tap is the only route that sets this.
    autoplay: Boolean = false,
    // 2-button detail (Nov 2026): autoplay on detail open is OFF — the
    // viewer presses Play, once, and the player starts. (The hero's
    // Watch Now and the shuffle Play Something land here too, on the
    // two buttons, instead of starting playback on arrival.)
    viewModel: DetailViewModel = hiltViewModel(),
    /**
     * Round 6 motion infra: the shared-transition scopes the NavHost
     * passes in from its SharedTransitionLayout. Null outside navigation
     * (Paparazzi previews, tests) — sharedElement() calls no-op and the
     * hero renders exactly as before, with no shared element.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    playerViewModel: PlayerViewModel? = null,
    /**
     * Deferred player (stacked-Detail fix): non-null when the caller
     * will create [playerViewModel] on demand. Browsing a Detail must
     * not create a live PlayerViewModel (controller bind, ticker,
     * collectors) — only a Play event asks for one, via this callback,
     * and the event is held until the ViewModel lands. Null keeps the
     * old behaviour: no ViewModel means play routes to the player
     * screen (previews/tests).
     */
    onPlayerViewModelNeeded: (() -> Unit)? = null,
    onPlayerNextEpisode: (String?, Int?, Int, Int) -> Unit = { _, _, _, _ -> },
    onPlayerOpenPost: (Int) -> Unit = {},
    onPlayerActorClick: (String) -> Unit = {},
    onPlayerHomeClick: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsState()
    // Perf (29 Dec 2026): download progress ticks on its own flow.
    // Collected as a State whose value is deliberately NOT read in
    // this body — only the provider lambdas below read it, inside
    // the actions item, the progress-row item and the quality sheet,
    // so a percent tick recomposes those small scopes, never the
    // whole Detail page.
    val downloadProgressState = viewModel.downloadProgressState.collectAsState()
    // 27 Dec shared-position: one-player surface belongs to THIS
    // title only; a new Detail must not inherit started/expanded
    // (and the shared player position) from the previous title.
    val detailPostKey = detailPlayerIdentityKey(state.post?.id, state.optimisticDetail?.id, state.isLoading)
    var playerStarted by rememberSaveable(detailPostKey) { mutableStateOf(false) }
    var playerExpanded by rememberSaveable(detailPostKey) { mutableStateOf(false) }
    var playerIntentExpanded by rememberSaveable(detailPostKey) { mutableStateOf(false) }
    // Lane P6: fullscreen intent bound to ONE resolve identity
    // (post + selected episode + generation). A failed resolve
    // clears it; the next Play never expands by surprise, and
    // acceptance latches landscape orientation + fullscreen
    // (checker 5085: fullscreen stayed portrait).
    // P1-4: saveable like playerExpanded/playerIntentExpanded —
    // a plain remember lost the intent on recreation while the
    // saveable flags survived, so consume read a dead intent.
    var fullscreenIntent by rememberSaveable(
        detailPostKey,
        stateSaver = listSaver<FullscreenIntent?, Any>(
            save = { intent ->
                intent?.let {
                    listOf(it.postKey, it.season ?: -1, it.episode ?: -1, it.generation)
                } ?: emptyList()
            },
            restore = { saved ->
                if (saved.size < 4) null else FullscreenIntent(
                    postKey = saved[0] as Int,
                    season = (saved[1] as Int).takeIf { it >= 0 },
                    episode = (saved[2] as Int).takeIf { it >= 0 },
                    generation = saved[3] as Long,
                )
            },
        ),
    ) { mutableStateOf<FullscreenIntent?>(null) }
    var fullscreenIntentGeneration by rememberSaveable(detailPostKey) { mutableLongStateOf(0L) }
    fun bindFullscreenIntent(expanded: Boolean, season: Int?, episode: Int?) {
        fullscreenIntentGeneration += 1
        playerIntentExpanded = expanded
        fullscreenIntent = if (expanded) {
            FullscreenIntent(detailPostKey, season, episode, fullscreenIntentGeneration)
        } else {
            null
        }
    }
    fun consumeFullscreenIntent(): Boolean {
        val intent = fullscreenIntent
        val expand = playerIntentExpanded && fullscreenIntentMatchesResolve(
            intent, detailPostKey, intent?.season, intent?.episode,
            fullscreenIntentGeneration,
        )
        fullscreenIntent = null
        playerIntentExpanded = false
        // No orientation/fullscreen write here: playerExpanded
        // (the shape) drives both in PlayerScreenContent.
        return expand
    }
    var wasPlayResolving by remember(detailPostKey) { mutableStateOf(false) }
    val latestPlayerStarted by rememberUpdatedState(playerStarted)
    val latestPlayResolving by rememberUpdatedState(state.playStarting || state.playPending)
    LaunchedEffect(state.playStarting, state.playPending, playerStarted) {
        val resolving = state.playStarting || state.playPending
        if (fullscreenIntentClearsOnResolveEnd(
                fullscreenIntent, wasPlayResolving, resolving, playerStarted,
            )
        ) {
            // P1-4 race: resolving can fall a beat before the
            // PlayStream event flips playerStarted — clearing
            // instantly killed the intent the rescue below was
            // about to honour. Defer, then clear only if the
            // player still has not started, nothing is resolving
            // again, and this same intent generation is pending
            // (a newer tap's intent is never cleared here).
            val generationAtResolveEnd = fullscreenIntent?.generation
            delay(4_000L)
            if (!latestPlayerStarted && !latestPlayResolving &&
                fullscreenIntent?.generation == generationAtResolveEnd
            ) {
                fullscreenIntent = null
                playerIntentExpanded = false
            }
        }
        wasPlayResolving = resolving
    }
    var suppressRotateExpand by rememberSaveable(detailPostKey) { mutableStateOf(false) }
    // Fullscreen rescue: intent tapped while a resolve was already
    // in flight (some titles) must expand when that player lands,
    // not die in the resolve-end clear race.
    LaunchedEffect(playerStarted, playerIntentExpanded) {
        if (playerStarted && playerIntentExpanded) {
            // P1-4: rescue only ever expands. Assigning the
            // consume result collapsed an already-expanded
            // player whenever the intent read dead (mismatch /
            // lost intent) — a false here means "no rescue",
            // never "collapse".
            if (consumeFullscreenIntent()) playerExpanded = true
        }
    }
    // Perf root-cause fix (29 Dec 2026): do NOT read .value here.
    // Reading it subscribed the whole 10k-line Detail root to the
    // 200ms player ticker, so fullscreen play redrew Detail under
    // the player 5x/s. Only small slot composables read the holder.
    val playerStateHolder = playerViewModel?.uiState?.collectAsState()
    // Stacked Detail: playerStarted is this entry's own memory, but
    // the shared player's surface holds whichever title loaded last.
    // Returning here after the Detail above played bound that other
    // title's video under this title's chrome until Play. Show the
    // player surface only while this ViewModel owns the loaded
    // media; otherwise the existing poster + centre Play paints
    // (same look as before first Play) and Play reloads this title.
    val ownsSharedMediaHolder = playerViewModel?.ownsSharedMedia?.collectAsState()
    // Play was requested from THIS Detail entry. The surface gate
    // below must self-heal: playerStarted is keyed on detailPostKey
    // and can reset on an identity flip after the nav event was
    // consumed, leaving audio playing behind the poster forever
    // (Limrun/Revyl 31 Dec 2026, firstFrameMs=-1).
    // NOT keyed on detailPostKey: the identity flip this heal
    // exists for reset the flag with the same key, so the heal
    // could never fire (earnvids 31 Dec 2026). One Detail entry
    // is one title; stacked entries keep separate saved state.
    // Explicit saveable key: the deferred-ViewModel insertion in
    // NavGraph shifts position-based saveable keys, which reset
    // this flag (and the held event below) on the first Play tap
    // (filesunny be1440b, 31 Dec 2026).
    var playRequestedHere by rememberSaveable(key = "detailPlayRequestedHere") {
        mutableStateOf(false)
    }
    LaunchedEffect(ownsSharedMediaHolder?.value, playRequestedHere, playerStarted) {
        if (ownsSharedMediaHolder?.value == true && !playerStarted) {
            playerStarted = true
        }
    }
    // Ownership alone is truth: claimMedia fires only from
    // startStreamHandle/startLocalUri through THIS entry's
    // ViewModel, so a stacked bystander (different or null
    // ViewModel) reads owns=false and keeps its poster. Any
    // composition flag in this gate can reset on identity flip /
    // slot shift while media loads behind the poster — that was
    // be1440b: playerStarted=false ownsMedia=true show=false,
    // decoder running, no surface, no first frame.
    val showPlayerSurface = ownsSharedMediaHolder?.value == true
    LaunchedEffect(showPlayerSurface, playerStarted, ownsSharedMediaHolder?.value) {
        android.util.Log.i(
            "RaddSurface",
            "playerStarted=$playerStarted ownsMedia=${ownsSharedMediaHolder?.value} show=$showPlayerSurface",
        )
    }
    val latestShowPlayerSurface by rememberUpdatedState(showPlayerSurface)
    DisposableEffect(playerViewModel) { onDispose { if (latestShowPlayerSurface) playerViewModel?.pauseForPipClose() } }
    // Deferred player: the nav-event collector below is keyed on the
    // event flow only, so it must read the CURRENT ViewModel, not the
    // null it was first composed with.
    val latestPlayerViewModel by rememberUpdatedState(playerViewModel)
    val latestPlayerViewModelNeeded by rememberUpdatedState(onPlayerViewModelNeeded)
    // Saveable and NOT keyed on detailPostKey: a crowned Play
    // event held here while the deferred ViewModel is created
    // must survive an identity flip / composition recreation.
    // Plain remember(detailPostKey) dropped it silently —
    // winner crowned, ViewModel created, player never started,
    // centre Play back with no error (earnvids 31 Dec 2026).
    var pendingPlayerEvent by rememberSaveable(
        key = "detailPendingPlayerEvent",
        stateSaver = listSaver<DetailNavigationEvent?, Any>(
            save = { event ->
                when (event) {
                    is DetailNavigationEvent.PlayStream -> listOf(
                        "stream", event.streamId, event.title,
                        event.audioLanguage ?: "", event.startMs,
                    )
                    is DetailNavigationEvent.PlayLocal -> listOf(
                        "local", event.uri, event.title, "", event.startMs,
                    )
                    else -> emptyList()
                }
            },
            restore = { saved ->
                if (saved.size < 5) null else when (saved[0] as String) {
                    "stream" -> DetailNavigationEvent.PlayStream(
                        saved[1] as String, saved[2] as String,
                        (saved[3] as String).takeIf { it.isNotBlank() },
                        saved[4] as Long,
                    )
                    "local" -> DetailNavigationEvent.PlayLocal(
                        saved[1] as String, saved[2] as String,
                        saved[4] as Long,
                    )
                    else -> null
                }
            },
        ),
    ) { mutableStateOf<DetailNavigationEvent?>(null) }
    // Top screen owns the shared player: returning to this Detail
    // (its ViewModel may have been a stacked bystander) claims it.
    LaunchedEffect(playerViewModel) { playerViewModel?.claimPlayerOwnership() }
    fun executePlayerEvent(event: DetailNavigationEvent, vm: PlayerViewModel) {
        when (event) {
            is DetailNavigationEvent.PlayStream -> {
                // Mount the surface BEFORE media loads so PlayerView
                // attaches and the first frame has somewhere to go.
                playRequestedHere = true
                playerStarted = true
                vm.applyDetailAudioPick(event.audioLanguage)
                vm.startStreamHandle(
                    event.streamId, event.title,
                    startOverrideMs = event.startMs.takeIf { it > 0L },
                )
                playerExpanded = consumeFullscreenIntent()
            }
            is DetailNavigationEvent.PlayLocal -> {
                playRequestedHere = true
                playerStarted = true
                vm.startLocalUri(event.uri, event.title, event.startMs)
                playerExpanded = consumeFullscreenIntent()
            }
            else -> Unit
        }
    }
    // The held Play event runs the moment the deferred ViewModel
    // lands; latest tap wins if Play was pressed again meanwhile.
    LaunchedEffect(playerViewModel, pendingPlayerEvent) {
        val vm = playerViewModel
        val event = pendingPlayerEvent
        if (vm != null && event != null) {
            pendingPlayerEvent = null
            executePlayerEvent(event, vm)
        }
    }
    // One player, shape only (27 Dec 2026, YouTube rule): the SAME
    // PlayerScreenContent — same PlayerView surface, controller,
    // clock, seekbar and locked chrome — moves between the Detail
    // hero slot (horizontal look) and the landscape overlay via
    // movableContentOf. Expanding/collapsing never remounts the
    // surface, reloads, seeks, pauses or starts a second player.
    val latestDetailBack by rememberUpdatedState(onBackClick)
    val latestPlayerNext by rememberUpdatedState(onPlayerNextEpisode)
    val latestPlayerOpenPost by rememberUpdatedState(onPlayerOpenPost)
    val latestPlayerActor by rememberUpdatedState(onPlayerActorClick)
    val latestPlayerHome by rememberUpdatedState(onPlayerHomeClick)
    val detailPlayerContent = remember(playerViewModel, detailPostKey) {
        movableContentOf<com.raddstream.app.player.PlayerUiState, Boolean> { pState, expanded ->
            val vm = playerViewModel ?: return@movableContentOf
            PlayerScreenContent(
                state = pState,
                vm = vm,
                onBackClick = { latestDetailBack() },
                onPlayNextEpisode = { a, b, c, d -> latestPlayerNext(a, b, c, d) },
                onActorClick = { latestPlayerActor(it) },
                onHomeClick = latestPlayerHome,
                onOpenPost = { latestPlayerOpenPost(it) },
                startHorizontal = true,
                externalHorizontal = !expanded,
                embeddedHorizontal = !expanded,
                onHorizontalChange = { horizontal ->
                    playerExpanded = !horizontal
                    playerIntentExpanded = false
                    fullscreenIntent = null
                    if (horizontal) suppressRotateExpand = true
                },
            )
        }
    }
    val design = com.raddstream.app.ui.theme.LocalAppDesign.current
    // Premium locks (24 Dec): master OFF = no badge/sheet, all
    // free. ON: locked taps answer with the sheet (free options
    // first); the server gate is the real entitlement check.
    val premiumIsVip = premiumViewerIsVip()
    val premiumRules = design.premiumRules()
    val premiumTitleId = ((state.post ?: state.optimisticDetail)
        ?.let { it.id.toLong() } ?: 0L).toInt()
    // Admin content door truth rides the detail itself
    // (access=premium): it locks even when the panel rule list
    // in design tokens has not caught up, so a play tap answers
    // with the sheet instead of spinning against the 403 gate.
    val premiumAccessLocked = !premiumIsVip && !design.premiumForAll &&
        (state.post ?: state.optimisticDetail)?.isPremiumTitleAccess == true
    val premiumTitleLocked = premiumAccessLocked ||
        PremiumLockPolicy.titleLocked(
            design.premiumEnabled, premiumIsVip, design.premiumForAll,
            premiumRules, premiumTitleId)
    val premiumLockedBands = state.qualityOptions.map { it.band }
        .filter { band ->
            PremiumLockPolicy.qualityLocked(
                design.premiumEnabled, premiumIsVip,
                design.premiumForAll, premiumRules, band)
        }.toSet()
    val premiumFreeBands = state.qualityOptions.map { it.band }
        .filter { it !in premiumLockedBands &&
            it !in state.lockedQualityBands }
        .distinct()
    // Free-episode wording is series-only: a movie lock sheet must
    // never promise "Season 1 Episodes 1-N free" (same isSeriesLike
    // truth the Detail body paints with; layout not yet loaded =
    // no episode promise, free quality bands still ride along).
    val premiumFreeEpisodes = (if (design.premiumFreeEpisodeLimit > 0 &&
        state.layout?.isSeriesLike == true)
        listOf("Season 1 Episodes 1-${design.premiumFreeEpisodeLimit} free")
        else emptyList()) + premiumRules.freeEpisodes
        .filter { it.startsWith("$premiumTitleId:") }
        .map { key ->
            val parts = key.split(":")
            "Season ${parts.getOrNull(1)} Episode ${parts.getOrNull(2)} free"
        }
    var premiumSheet by remember {
        mutableStateOf<PremiumLockSheetState?>(null)
    }
    fun showPremiumSheet(what: String, free: List<String>) {
        premiumSheet = PremiumLockSheetState.forLock(
            // An admin-door premium title is locked server-side
            // even if the design master switch lags: sheet shows.
            masterEnabled = design.premiumEnabled || premiumAccessLocked,
            isVip = premiumIsVip,
            premiumForAll = design.premiumForAll,
            locked = true, what = what, freeOptions = free)
    }
    // Primary Play (Team5 lane12): judge the EXACT target the tap
    // plays — the resume episode, else the next episode, else the
    // whole work. The old rule ("any free episode/season anywhere
    // unlocks") let a locked next episode play, missed locked
    // season/episode rules on a free title, and a bare title lock
    // blocked nothing here while the sheet blocked a free episode.
    // A downloaded file is the viewer's own: local play is never
    // premium-gated. Locked answers with the sheet, never a dead tap.
    fun premiumPrimaryTarget(): Pair<Int?, Int?> {
        val resume = state.resume?.takeIf { state.resumePlayable && it.season > 0 }
        if (resume != null) return resume.season to resume.episode.takeIf { it > 0 }
        val next = state.nextEpisode
        return next?.first to next?.second
    }
    fun guardPremiumPrimary(
        localPlay: Boolean = true,
        targetSeason: Int? = null, targetEpisode: Int? = null,
        action: () -> Unit,
    ) {
        if (localPlay && state.downloadedUri != null) {
            action()
        } else if (premiumAccessLocked) {
            showPremiumSheet("This title", emptyList())
        } else if (PremiumLockPolicy.qualityLocked(
                design.premiumEnabled, premiumIsVip, design.premiumForAll,
                premiumRules, state.selectedBand)
        ) {
            showPremiumSheet(
                "This quality",
                premiumFreeBands.map { "$it quality" })
        } else if ((targetSeason to targetEpisode)
                .takeIf { it.first != null }
                ?.let { (season, episode) ->
                    PremiumLockPolicy.targetLocked(
                        design.premiumEnabled, premiumIsVip, design.premiumForAll,
                        premiumRules, premiumTitleId, season, episode)
                } ?: premiumPrimaryTarget().let { (season, episode) ->
                    PremiumLockPolicy.targetLocked(
                        design.premiumEnabled, premiumIsVip, design.premiumForAll,
                        premiumRules, premiumTitleId, season, episode)
                }
        ) {
            showPremiumSheet(
                "This title",
                premiumFreeEpisodes + premiumFreeBands.map { "$it quality" })
        } else {
            action()
        }
    }
    // Download entry: the same exact target (the next episode the
    // pill means). A locked selected band still opens the download
    // sheet, where free quality chips stay usable and the locked
    // chip itself answers with the premium sheet. Controlling an
    // existing download (pause/resume/retry) or playing the landed
    // file is never gated — only starting a new save is.
    fun guardPremiumDownload(
        controllingExistingAllowed: Boolean = true,
        targetSeason: Int? = null,
        action: () -> Unit,
    ) {
        val controllingExisting = controllingExistingAllowed &&
            (state.downloadedUri != null ||
                downloadProgressState.value.progress != null)
        // Admin-door premium title: a NEW download answers with the
        // sheet like primary Play does (controlling an existing
        // download stays ungated, as above).
        if (!controllingExisting && premiumAccessLocked) {
            showPremiumSheet("This title", emptyList())
        } else if (!controllingExisting &&
            (targetSeason?.let { season ->
                PremiumLockPolicy.targetLocked(
                    design.premiumEnabled, premiumIsVip, design.premiumForAll,
                    premiumRules, premiumTitleId, season, null)
            } ?: premiumPrimaryTarget().let { (season, episode) ->
                PremiumLockPolicy.targetLocked(
                    design.premiumEnabled, premiumIsVip, design.premiumForAll,
                    premiumRules, premiumTitleId, season, episode)
            })
        ) {
            showPremiumSheet(
                "This title",
                premiumFreeEpisodes + premiumFreeBands.map { "$it quality" })
        } else {
            action()
        }
    }
    fun guardPremiumEpisode(
        season: Int, episode: Int, action: () -> Unit,
    ) {
        if (premiumAccessLocked) {
            showPremiumSheet("This title", emptyList())
        } else if (PremiumLockPolicy.episodeLocked(
                design.premiumEnabled, premiumIsVip,
                design.premiumForAll, premiumRules,
                premiumTitleId, season, episode)
        ) {
            showPremiumSheet(
                "Season $season Episode $episode",
                premiumFreeEpisodes +
                    premiumFreeBands.map { "$it quality" })
        } else {
            action()
        }
    }
    fun premiumDownloadLimitReached(extra: Int = 1): Boolean =
        PremiumLockPolicy.limitReached(
            design.premiumEnabled, premiumIsVip, design.premiumForAll,
            state.savedDownloadCount + extra - 1,
            design.premiumFreeDownloadLimit)
    fun showDownloadLimitSheet() {
        showPremiumSheet(
            "Free downloads full (${design.premiumFreeDownloadLimit})",
            listOf("${design.premiumFreeDownloadLimit} free downloads"))
    }
    LaunchedEffect(Unit) { viewModel.onDetailVisible() }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // Leaving DetailScreen while the movable player was expanded in
    // landscape skips PlayerScreen's own onDispose portrait reset
    // (guarded for horizontal->landscape remount). Restore portrait
    // (or UNSPECIFIED on tablets) on true Detail exit unless in PiP.
    DisposableEffect(context) {
        onDispose {
            val activity = context.findActivity() ?: return@onDispose
            val inPip = com.raddstream.app.player.PipModeState.inPip.value ||
                (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                    activity.isInPictureInPictureMode)
            if (!inPip && !activity.isChangingConfigurations) {
                activity.requestedOrientation =
                    if (activity.resources.configuration.smallestScreenWidthDp >= 600) {
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    } else {
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
            }
        }
    }
    // Home fix (Nov 2026): the direct-play trigger — one shot, when the
    // layout has loaded and Play is enabled. The layout is the gate: firing
    // before it loads would read as "no working link". Play disabled means
    // nothing playable was found, so there is nothing to fire — the viewer
    // just sees the detail, with no spurious message. The latch keeps it
    // to one fire: a recomposition, or a later layout refresh, must never
    // start playback a second time.
    //
    // Screenshot pass 3 (30 Nov 2026): the latch is rememberSaveable,
    // not remember. `autoplay` is a navigation argument — it survives
    // the trip to the player and back — but a plain remember does not:
    // popping back from the player recomposes Detail fresh, the latch
    // resets to false, and the effect fires again, re-pushing the
    // player. That is exactly what "Back to details does nothing" read
    // as on the pass: the pop ran, Detail re-pushed the player at once.
    // rememberSaveable rides the back-stack entry's saved state, so the
    // latch survives the return — and a genuinely new Detail entry (a
    // fresh navigation) still gets a fresh latch, as it should.
    var autoplayFired by rememberSaveable { mutableStateOf(false) }
    // Team A: autoplay queues through playPrimary at once (instant
    // header or landed post); the ViewModel fires it when ready.
    LaunchedEffect(autoplay, state.optimisticDetail, state.post, state.playEnabled) {
        // Owner 22:29/22:35: no auto-play on Detail open ever, even if a
        // deep link/saved nav arg says autoplay. Poster + tap Play only;
        // silent warm keeps running behind the poster.
        if (false && autoplay && !autoplayFired &&
            (state.optimisticDetail != null || (state.post != null && state.playEnabled)) && !state.kidsBlocked
        ) {
            autoplayFired = true
            viewModel.playPrimary()
        }
    }
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        val action = pendingPermissionAction
        pendingPermissionAction = null
        // A denied notification still lets the download run; only the progress card is silent.
        action?.invoke()
    }

    fun requestNotificationsThen(action: () -> Unit) {
        val needsGrant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        // b3729: ask once ever — a denial is an answer, downloads
        // still run silently instead of re-asking on every title.
        if (shouldAskNotificationPermission(
                needsGrant,
                NotificationPermissionAsk.hasAsked(context),
            )
        ) {
            NotificationPermissionAsk.markAsked(context)
            // 3956: ask BEFORE the download starts — launching the
            // dialog after action() popped it mid-download over the
            // progress row. The launcher callback runs the action on
            // either answer (denied still downloads, silently).
            pendingPermissionAction = action
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    fun downloadWithStoragePermission(action: () -> Unit) {
        // In-app private storage needs no storage permission.
        requestNotificationsThen(action)
    }

    LaunchedEffect(viewModel.navEvents) {
        viewModel.navEvents.collect { event ->
            when (event) {
                is DetailNavigationEvent.PlayStream -> {
                    // 2-button detail (Nov 2026): playback is under way, so
                    // the "Starting…" guard ends here — coming back from a
                    // failed player must never leave Play stuck on it.
                    viewModel.clearPlayStarting()
                    val vm = latestPlayerViewModel
                    val requestPlayer = latestPlayerViewModelNeeded
                    when {
                        vm != null -> executePlayerEvent(event, vm)
                        requestPlayer != null -> {
                            playRequestedHere = true
                            pendingPlayerEvent = event
                            android.util.Log.i("RaddSurface", "pending play event held for deferred player")
                            requestPlayer()
                        }
                        else -> onPlayStream(event.streamId, event.title, event.audioLanguage)
                    }
                }
                is DetailNavigationEvent.OpenProviderPage -> {
                    viewModel.clearPlayStarting()
                    onOpenProviderPage(event.streamId, event.title)
                }
                is DetailNavigationEvent.OpenExternal -> openInExternalPlayer(context, event.playUrl)
                is DetailNavigationEvent.PlayLocal -> {
                    val vm = latestPlayerViewModel
                    val requestPlayer = latestPlayerViewModelNeeded
                    when {
                        vm != null -> executePlayerEvent(event, vm)
                        requestPlayer != null -> {
                            playRequestedHere = true
                            pendingPlayerEvent = event
                            android.util.Log.i("RaddSurface", "pending play event held for deferred player")
                            requestPlayer()
                        }
                        else -> onPlayLocal(event.uri, event.title, event.startMs)
                    }
                }
                is DetailNavigationEvent.OpenDownloads -> onOpenDownloads()
                is DetailNavigationEvent.DownloadNeedsPermission ->
                    downloadWithStoragePermission { viewModel.retryLastDownload() }
            }
        }
    }

    // Toast fix (2 Jan 2027): the action shows only when it was set
    // with this exact message (snackbarMessage pairing in the
    // ViewModel) — an info toast must never inherit a previous
    // download toast's "See downloads". Keyed on both so an action
    // that lands just after its message still joins that toast.
    val pairedSnackbarLabel = state.snackbarActionLabel
        ?.takeIf { state.snackbarMessage == state.actionMessage }
    LaunchedEffect(state.actionMessage, pairedSnackbarLabel) {
        // Playable proof clears a stale nothing-playable message in
        // the ViewModel; dismiss the visible toast with it instead
        // of letting it sit over a playing copy until timeout.
        if (state.actionMessage == null) {
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        state.actionMessage?.let { msg ->
            // 2-button detail (Nov 2026): the snackbar carries the action
            // the ViewModel named ("See downloads" / "Free space") — a tap
            // opens Downloads, and nothing ever navigates away on its own.
            val result = snackbarHostState.showRaddSnackbar(
                message = msg,
                actionLabel = pairedSnackbarLabel,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.onSnackbarAction()
            }
            viewModel.clearActionMessage(msg)
        }
    }

    // Feel-instant S2: warm the backdrop + similar-rail posters when the
    // title lands, so the header and the rail below paint art, not shimmer.
    // Capped; the helper dedupes, and never runs on metered data the
    // viewer never granted. Keyed on the title and the rail, so a similar
    // load that lands after the title warms its own rows.
    LaunchedEffect(state.post?.id, state.similarTitles) {
        val urls = detailPrefetchUrls(state.post, state.similarTitles)
        if (urls.isNotEmpty()) {
            // Speed audit S-7 (Dec 2026): each URL warms at the size its
            // own tile requests — the first URL is the backdrop (hero
            // size) when the title has one, else the header poster
            // (detail-poster size); the rest are similar-rail posters.
            // One call at one size would warm the wrong copy for two of
            // the three.
            val first = urls.first()
            val firstSurface = if (state.post?.let { detailBackdropCandidates(it).firstOrNull() } == first) {
                ImageSurface.Hero
            } else {
                ImageSurface.DetailPoster
            }
            prefetchPosterArt(context, listOf(first), surface = firstSurface)
            prefetchPosterArt(context, urls.drop(1))
        }
    }

    var showReportDialog by remember { mutableStateOf(false) }
    // Spacious pass (Dec 2026): the Similar scroll-to-rail used to live
    // in the utility row's More overflow; the row is gone, so the top-bar
    // More menu carries it now. The rail's bringIntoView requester still
    // lives in [DetailContent] — this counter is the signal that asks it
    // to scroll (0 = never asked).
    var similarScrollSignal by remember { mutableStateOf(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                // Audit #25: the bar carries only the back arrow (and
                // actions). The title appears ONCE, next to the poster
                // below — the bar used to repeat it, so the screen read
                // its own name twice.
                // Detail review (Nov 2026, P1): the bar is transparent
                // and floats over the full-bleed hero — the content runs
                // edge-to-edge underneath it (detailContentPadding top
                // is 0), so the back and More targets are 40dp
                // translucent circles that read over any artwork, not an
                // opaque bar. The insets are explicit here (windowInsets
                // = 0): the status bar via statusBarsPadding, the camera
                // cutout horizontally — the bar's own defaults must not
                // double them.
                title = {},
                // Samsung RTL (v1.1.2, Issue 9): in landscape the camera
                // cutout sits on one side, and the Scaffold's insets do not
                // carry it — the back arrow must clear the hole, not sit
                // under it. The cutout inset is zero in portrait, so this
                // changes nothing there.
                modifier = Modifier
                    .statusBarsPadding()
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                    ),
                windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                navigationIcon = {
                    // Landscape player owns its back arrow; Detail's
                    // arrow over it painted a duplicate. Portrait keeps it.
                    if (!playerExpanded) DetailTopBarTarget(onClick = onBackClick) {
                        Icon(painterResource(R.drawable.ic_player_back), contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    if (premiumTitleLocked ||
                        premiumLockedBands.isNotEmpty() ||
                        state.lockedQualityBands.isNotEmpty()
                    ) {
                        PremiumLockBadge(onClick = {
                            showPremiumSheet(
                                if (premiumTitleLocked) "This title"
                                else "This quality",
                                if (premiumTitleLocked) emptyList()
                                else premiumFreeEpisodes +
                                    premiumFreeBands.map {
                                        "$it quality"
                                    })
                        })
                    }
                },
                // Mockup Detail: no Save/Follow/More circles over the video.
                // Those actions live below Top Cast (DetailFooterActions).
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
            )
        },
    ) { paddingValues ->
        // Issue 9: the safe-drawing insets (system bars + display cutout)
        // are what keep the content off the camera hole and the system
        // navigation in landscape; the Scaffold's padding alone does not
        // carry the cutout. Every state of this screen goes through the
        // same padding, so the skeleton and the error state cannot sit
        // under the cutout either.
        val safeDrawingPadding = WindowInsets.safeDrawing.asPaddingValues()
        val layoutDirection = LocalLayoutDirection.current
        val detailPadding = detailContentPadding(paddingValues, safeDrawingPadding, layoutDirection)
        val post = state.post
        // Feel-instant S4, read once: `state` is a delegated property, so
        // the branch below cannot smart-cast `state.optimisticDetail` —
        // this local is what the hero actually receives.
        val optimistic = state.optimisticDetail
        when {
            // Feel-instant S4: the tap already knows the title — paint the
            // real hero from the row, and skeleton only the body the fetch
            // still owes. The warm + fetch run underneath; the header never
            // waits for them.
            state.isLoading && post == null && optimistic != null -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(detailPadding),
            ) {
                DetailHeroSection(
                    post = optimistic,
                    seasonIdentity = state.seasonIdentity,
                    seasonCount = 0,
                    includedPill = null,
                    // mockup gutter 12dp on phone; centred readable
                    // column on foldable/tablet, matching DetailContent.
                    pageSides = Modifier.padding(
                        horizontal = ResponsiveLayout.readableSidePaddingDp(
                            LocalConfiguration.current.screenWidthDp,
                        ).dp,
                    ),
                    matchPercent = state.matchPercent,
                    // Owner tap-to-play: the loading hero tap queues
                    // through playPrimary exactly like the Play button
                    // below (Team A) instead of dying until the layout
                    // lands. Kids-blocked / panel-off stay dead.
                    onPlayPrimary = { guardPremiumPrimary(action = viewModel::playPrimary) },
                    // P0 future gate also on optimistic header:
                    // Coming soon never queues Play while loading.
                    playEnabled = detailHeroTapEnabled(
                        playEnabled = state.playEnabled,
                        optimisticLoading = true,
                        kidsBlocked = state.kidsBlocked,
                        playFeatureShown = design.featureShown("play"),
                    ) && !optimistic.isFutureDated,
                    playLoading = state.playPending && !optimistic.isFutureDated,
                    sharedElementKey = viewModel.sharedElementKey,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    playerViewModel = playerViewModel,
                    playerAvailable = playerViewModel != null || onPlayerViewModelNeeded != null,
                    playerStarted = showPlayerSurface,
                    playerExpanded = playerExpanded,
                    playerStateHolder = playerStateHolder,
                    playerContent = detailPlayerContent,
                    onPlayIntent = { expanded, season, episode -> bindFullscreenIntent(expanded, season, episode) },
                    onHeroBack = onBackClick,
                )
                Spacer(Modifier.height(RaddTokens.Space.Lg))
                // Team A (APK4430 Naruto >12s skeleton, no Play): Play
                // paints with the cached poster/title, above the fold.
                // Tap queues in the ViewModel and fires when layout+
                // resume land; skeleton stays below the fold only.
                if (com.raddstream.app.viewmodel.detailInstantPlayVisible(
                        hasOptimistic = true, hasPost = false,
                        kidsBlocked = state.kidsBlocked,
                    )
                ) {
                  if (optimistic.isFutureDated) {
                    ComingSoonBanner(
                        post = optimistic,
                        modifier = Modifier.padding(horizontal = RaddTokens.Space.Gutter),
                        isFavorite = state.isFavorite,
                        onToggleFavorite = viewModel::toggleFavorite,
                    )
                  } else {
                    PrimaryActions(
                        showPlayAction = false,
                        actionKey = optimistic.id,
                        modifier = Modifier.padding(horizontal = RaddTokens.Space.Gutter),
                        playLabel = "Play",
                        playEnabled = true,
                        playStarting = state.playPending,
                        onPlayPrimary = { guardPremiumPrimary(action = viewModel::playPrimary) },
                        downloadLabel = "Download",
                        // Instant header: Download answers the same
                        // frame like Play — the tap queues in the
                        // ViewModel (Preparing paint) and fires when
                        // the layout lands. Never a grey dead tap.
                        downloadEnabled = design.featureShown("download"),
                        downloadPending = state.downloadPending,
                        onDownloadPrimary = {
                            guardPremiumDownload { viewModel.onDownloadPrimary() }
                        },
                        isFavorite = state.isFavorite,
                        onToggleFavorite = viewModel::toggleFavorite,
                    )
                  }
                    Spacer(Modifier.height(RaddTokens.Space.Lg))
                }
                DetailBodySkeleton()
            }
            state.isLoading && post == null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { DetailSkeleton(Modifier.padding(detailPadding)) }
            // MX #7 — Kids Lock: the refused title. No title, no poster, no
            // Play, no retry — only the words and the way back. A retry
            // would only block again, so there is none.
            state.kidsBlocked -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(detailPadding),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_lock),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(RaddTokens.Icon.Hero),
                        )
                        Spacer(Modifier.height(RaddTokens.Space.Lg))
                        Text(
                            text = "Not available in Kids Mode",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        Text(
                            text = "This title isn't in the kids' collection. Ask a parent to turn Kids Mode off to watch it.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(RaddTokens.Space.Xl))
                        OutlinedButton(onClick = onBackClick) {
                            Text("Back to browse")
                        }
                    }
                }
            }
            state.error != null && post == null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(detailPadding),
            ) {
                // F9 (Batch B): the failure names the title when the list row
                // is still in this process — a poster + title above the error,
                // instead of a bare "Couldn't load this title" for a title the
                // viewer was just looking at.
                state.fallbackPost?.let { fallback ->
                    DetailErrorHeader(post = fallback)
                    Spacer(Modifier.height(RaddTokens.Space.Lg))
                }
                // D6 (screenshot-fix 2026-11-16): the error block centres in
                // the space below the header instead of hugging the top and
                // leaving a black void under the actions. The block scrolls
                // inside its own box, so a small screen or large font never
                // clips it.
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ErrorState(
                            title = "Couldn't load this title",
                            message = state.error ?: "Unable to load title.",
                            onRetry = viewModel::loadDetail,
                            // F9 (Batch A): a failed title needs a way out that is not
                            // "retry forever" — back to browse. The message itself is
                            // already specific by error type (see friendlyNetworkError in
                            // the ViewModel: offline, timeout, 429, 404 and 5xx each get
                            // their own words); this branch only adds the exit.
                            secondaryLabel = "Back to browse",
                            onSecondary = onBackClick,
                            fillScreen = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(RaddTokens.Space.Xs))
                        TextButton(
                            onClick = { showReportDialog = true },
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .heightIn(min = 48.dp)
                                .testTag("detail_report_broken_button"),
                        ) {
                            Text("Report a problem")
                        }
                        // D6: one honest line about the usual cause — a big
                        // title on a slow connection — so the screen answers
                        // the "why" instead of only offering Retry.
                        Text(
                            text = "Titles are large files — a weak signal is the usual cause. Retry when your connection is steadier.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = RaddTokens.Space.Md, start = RaddTokens.Space.Xl, end = RaddTokens.Space.Xl),
                        )
                    }
                }
            }
            // UI-2027 lane 2: loaded content fades in over 175 ms instead
            // of snapping — the skeleton already matches the layout, so
            // the fade is the only change of state. Reduced motion gets a
            // 30 ms crossfade, never the full fade.
            post != null -> AnimatedVisibility(
                visible = true,
                enter = if (rememberReduceMotion()) fadeIn(tween(30)) else fadeIn(tween(175)),
                exit = fadeOut(tween(150)),
            ) {
                DetailContent(
                post = post,
                seasons = state.layout?.seasons ?: emptyList(),
                workPrints = state.layout?.workPrints ?: emptyList(),
                isSeries = state.layout?.isSeriesLike ?: false,
                resume = state.resume.takeIf { state.resumePlayable },
                includedPill = state.includedPill,
                deadEndReason = state.deadEndReason,
                // 2-button detail (Nov 2026): exactly two buttons — Play
                // and Download — and the labels, the enabled state and the
                // hints all come from the ViewModel, computed from the same
                // state the tap decision reads. The quality cards and the
                // print cards are gone from this page.
                playLabel = if (post.isFutureDated) "Coming soon" else state.playLabel,
                playEnabled = state.playEnabled && !post.isFutureDated && design.featureShown("play"),
                playStarting = state.playStarting || state.playPending,
                // DT-1: the determinate arc + stage label while a Play
                // tap resolves — published by the ViewModel, cleared on
                // navigation or failure.
                playProgress = state.playProgress,
                playStage = state.playStage,
                onPlayPrimary = { guardPremiumPrimary(action = viewModel::playPrimary) },
                downloadLabel = state.downloadLabel,
                downloadEnabled = state.downloadEnabled && !post.isFutureDated && design.featureShown("download"),
                downloadPending = state.downloadPending,
                onDownloadPrimary = { guardPremiumDownload { viewModel.onDownloadPrimary() } },
                // Spacious progress lane: the inline progress row rides
                // under the actions; a tap opens Downloads, the row's
                // action button pauses / resumes in place.
                downloadProgressProvider = { downloadProgressState.value.progress },
                onPauseDownload = viewModel::pauseActiveDownload,
                onResumeDownload = viewModel::resumeActiveDownload,
                onOpenDownloads = onOpenDownloads,
                playHint = state.playHint,
                downloadHint = state.downloadHint,
                onTryAgain = viewModel::tryAgainPlay,
                videoQualityText = state.videoQualityText,
                // DT-2 (Dec 2026): restored — the season header's
                // "See all" opens the sub-page for the selected
                // season; the inline list stays the page's own way
                // to browse episodes.
                onOpenSeason = onOpenSeason,
                // P1-8 (Nov 2026): the season the dropdown shows — the
                // ViewModel publishes the next unwatched season first,
                // then the resume season, then Season 1; a tap in the
                // dropdown re-publishes it. The episode row plays at
                // the episode's own band (its pick, the Video-row pick,
                // then Auto); the download icon opens that episode's
                // quality sheet instead of saving the recommended band
                // silently. The sheet's own row taps go through the
                // storage-permission wrapper (see the sheet wiring
                // below), so opening the sheet needs none here.
                episodeProgress = state.episodeProgress,
                episodeRowSeason = state.episodeRowSeason,
                seasonIdentity = state.seasonIdentity,
                nextEpisode = state.nextEpisode,
                onPlayEpisode = { season, episode ->
                    guardPremiumEpisode(season, episode) {
                        viewModel.playEpisodeAtPreferredBand(season, episode)
                    }
                },
                onDownloadEpisode = { season, episode ->
                    guardPremiumEpisode(season, episode) {
                        viewModel.openEpisodeDownloadSheet(season, episode)
                    }
                },
                episodeQualityLabel = viewModel::episodePlayBandLabel,
                onEpisodeQualityClick = viewModel::openEpisodePlaySheet,
                episodeHasDownload = viewModel::episodeHasDownloadCopy,
                // P1-8 (Nov 2026): a whole-season file is one video, not
                // episodes — the inline pack row plays / keeps it through
                // the same print calls the season sub-page used.
                onPlayPack = { print ->
                    // The pack holds every episode: Season 1's free
                    // episodes never unlock the whole file.
                    if (premiumAccessLocked || PremiumLockPolicy.packLocked(
                            design.premiumEnabled, premiumIsVip,
                            design.premiumForAll, premiumRules,
                            premiumTitleId, print.season ?: 0,
                            print.episodeFrom, print.episodeTo)
                    ) {
                        showPremiumSheet(
                            "This season pack",
                            premiumFreeEpisodes +
                                premiumFreeBands.map { "$it quality" })
                    } else {
                        viewModel.playPrint(print)
                    }
                },
                onDownloadPack = { print ->
                    if (premiumAccessLocked || PremiumLockPolicy.packLocked(
                            design.premiumEnabled, premiumIsVip,
                            design.premiumForAll, premiumRules,
                            premiumTitleId, print.season ?: 0,
                            print.episodeFrom, print.episodeTo)
                    ) {
                        showPremiumSheet(
                            "This season pack",
                            premiumFreeEpisodes +
                                premiumFreeBands.map { "$it quality" })
                    } else if (premiumDownloadLimitReached()) {
                        showDownloadLimitSheet()
                    } else {
                        downloadWithStoragePermission { viewModel.keepPrint(print) }
                    }
                },
                onSelectEpisodeRowSeason = viewModel::selectEpisodeRowSeason,
                castPhotos = state.castPhotos,
                onActorClick = onActorClick,
                onGenreClick = onGenreClick,
                similarTitles = state.similarTitles,
                similarLoading = state.similarLoading,
                similarLoadCause = state.similarLoadCause,
                onRetrySimilar = viewModel::retrySimilarTitles,
                onPostClick = onPostClick,
                reloadError = state.error,
                onRetryReload = viewModel::loadDetail,
                isFavorite = state.isFavorite,
                onToggleFavorite = viewModel::toggleFavorite,
                matchPercent = state.matchPercent,
                onReport = { showReportDialog = true },
                browseSimilarSignal = similarScrollSignal,
                onOpenLanguages = onOpenLanguages,
                // P1-6 (Nov 2026): the quality selector — the "Video:"
                // row names the pick and opens the browse sheet; a locked
                // band answers with the one upgrade affordance, never a
                // chip. Play and Download act on the pick.
                qualityOptions = state.qualityOptions,
                lockedQualityBands = state.lockedQualityBands +
                    premiumLockedBands,
                selectedBand = state.selectedBand,
                onOpenQualitySheet = viewModel::openQualityBrowseSheet,
                onLockedQualityBand = {
                    if (premiumLockedBands.isNotEmpty() ||
                        premiumTitleLocked
                    ) {
                        showPremiumSheet(
                            "This quality",
                            premiumFreeBands.map { "$it quality" })
                    } else {
                        viewModel.onLockedQualityRow()
                    }
                },
                contentPadding = detailPadding,
                sharedElementKey = viewModel.sharedElementKey,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                inlinePreview = state.inlinePreview,
                inlineAspect = state.inlineAspect,
                selectedAudio = state.openAudioLanguage ?: post.openAudio
                    ?: detailWarmAudio(state.region) ?: post.cardLanguage,
                selectedAudioExplicit = state.openAudioLanguage != null,
                onSelectAudio = viewModel::selectAudioLanguage,
                isFollowed = state.isFollowed,
                onToggleFollow = viewModel::toggleFollow,
                onRestart = viewModel::removeProgress,
                showRestart = state.resume != null && state.resumePlayable,
                onFullscreenInline = { positionMs, durationMs ->
                    bindFullscreenIntent(true, state.inlinePreview?.season, state.inlinePreview?.episode)
                    if (showPlayerSurface && playerViewModel != null) {
                        // Shape only; orientation/fullscreen follow.
                        fullscreenIntent = null
                        playerIntentExpanded = false
                        playerExpanded = true
                    }
                    else guardPremiumPrimary {
                        viewModel.playPrimaryFromInline(positionMs, durationMs)
                    }
                },
                onInlineStalled = { viewModel.onInlinePreviewStalled() },
                onInlineLearnedDuration = viewModel::onInlineLearnedDuration,
                playerViewModel = playerViewModel,
                playerAvailable = playerViewModel != null || onPlayerViewModelNeeded != null,
                playerStarted = showPlayerSurface,
                playerExpanded = playerExpanded,
                playerStateHolder = playerStateHolder,
                playerContent = detailPlayerContent,
                onExpandPlayer = {
                    bindFullscreenIntent(true, state.inlinePreview?.season, state.inlinePreview?.episode)
                    if (showPlayerSurface && playerViewModel != null) {
                        // Shape only; orientation/fullscreen follow.
                        fullscreenIntent = null
                        playerIntentExpanded = false
                        playerExpanded = true
                    } else guardPremiumPrimary(action = viewModel::playPrimary)
                },
                onPlayIntent = { expanded, season, episode -> bindFullscreenIntent(expanded, season, episode) },
                onHeroBack = onBackClick,
                onResolveInline = { season, episode ->
                    if (season != null && episode != null) {
                        guardPremiumEpisode(season, episode) {
                            viewModel.resolveInlineSelection(season, episode)
                        }
                    } else {
                        guardPremiumPrimary {
                            viewModel.resolveInlineSelection(null, null)
                        }
                    }
                },
                )
            }
            // 3941 flaw 8: never blank. post==null && !loading &&
            // error==null && !kidsBlocked (init/cancel race) used to
            // render only the top bar. Same honest exit as the error
            // branch: Retry + Back.
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(detailPadding),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    ErrorState(
                        title = "Couldn't load this title",
                        message = "This title did not load. Try again, or go back to browse.",
                        onRetry = viewModel::loadDetail,
                        secondaryLabel = "Back to browse",
                        onSecondary = onBackClick,
                        fillScreen = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    // Inline Play stays horizontal (28 Dec 2026): device rotation
    // alone never expands — only fullscreen tap / double-tap does.
    // Auto-expand bounced landscape -> portrait and stopped play.
    val detailOrientation = LocalConfiguration.current.orientation
    LaunchedEffect(detailOrientation) {
        if (detailOrientation == android.content.res.Configuration.ORIENTATION_PORTRAIT) {
            suppressRotateExpand = false
        }
    }
    if (playerExpanded && showPlayerSurface && playerViewModel != null && playerStateHolder != null) {
        // Same movable player as the hero slot, landscape shape.
        // Read inside the slot only (see holder note above).
        DetailPlayerSlot(playerStateHolder, detailPlayerContent, expanded = true)
    }

    if (showReportDialog) {
        var reportSubmitted by remember { mutableStateOf(false) }
        var sawSubmitting by remember { mutableStateOf(false) }
        // Close only after the send settles (success or failure snackbar
        // follows); a tap alone is not proof the report landed. The
        // sawSubmitting latch stops the effect closing in the gap between
        // the tap and the ViewModel publishing isSubmitting=true.
        LaunchedEffect(state.isReportingIssue, reportSubmitted) {
            if (state.isReportingIssue) sawSubmitting = true
            else if (reportSubmitted && sawSubmitting) showReportDialog = false
        }
        ReportBrokenStreamDialog(
            isSubmitting = state.isReportingIssue,
            onSubmit = { reason ->
                reportSubmitted = true
                viewModel.reportBrokenStream(reason)
            },
            onDismiss = { showReportDialog = false },
        )
    }

    // 2-button detail (Nov 2026): the quality sheet. One component,
    // three modes: DOWNLOAD still opens one from this page (choosing a
    // file to save needs a choice), BROWSE only picks a band, and PLAY
    // is no longer opened here — the first tap plays at once (APP-01,
    // Phase 4). The sheet closes the moment a row is tapped, and the
    // action starts at once — except BROWSE, which only selects.
    premiumSheet?.let { sheetState ->
        PremiumLockSheet(
            state = sheetState,
            onDismiss = { premiumSheet = null },
            onOpenPremium = onOpenVipUpgrade,
        )
    }
    state.qualitySheet?.let { sheet ->
        DetailQualitySheet(
            sheet = sheet,
            onPlayOption = { option ->
                // Exact sheet target: a free episode of a locked
                // title plays; a locked episode of a free title
                // answers with the sheet (Team5 lane12).
                if (premiumAccessLocked ||
                    PremiumLockPolicy.qualityLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules, option.band) ||
                    PremiumLockPolicy.targetLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules,
                        premiumTitleId, sheet.season, sheet.episode)
                ) {
                    showPremiumSheet(
                        "This quality",
                        premiumFreeBands.map { "$it quality" })
                } else {
                    viewModel.playSheetOption(option)
                }
            },
            onDownloadOption = { option ->
                if (premiumAccessLocked ||
                    PremiumLockPolicy.qualityLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules, option.band) ||
                    PremiumLockPolicy.targetLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules,
                        premiumTitleId,
                        sheet.wholeSeasonNumber ?: sheet.season,
                        sheet.episode) ||
                    (sheet.wholeSeasonNumber != null && sheet.episode == null &&
                        PremiumLockPolicy.packLocked(
                            design.premiumEnabled, premiumIsVip,
                            design.premiumForAll, premiumRules,
                            premiumTitleId, sheet.wholeSeasonNumber))
                ) {
                    showPremiumSheet(
                        "This quality",
                        premiumFreeBands.map { "$it quality" })
                } else if (premiumDownloadLimitReached()) {
                    showDownloadLimitSheet()
                } else {
                    downloadWithStoragePermission {
                        viewModel.downloadSheetOption(option)
                    }
                }
            },
            onSeriesRow = { kind ->
                // Opens the next choice sheet; the notification
                // prompt rides the actual start inside it. The
                // next-episode row can also keep directly (one
                // band), so the free limit answers here too; the
                // whole-season row's batch start checks its total.
                guardPremiumDownload(controllingExistingAllowed = false) {
                    if (kind == SeriesDownloadKind.NEXT_EPISODE &&
                        premiumDownloadLimitReached()
                    ) {
                        showDownloadLimitSheet()
                    } else {
                        viewModel.downloadSeriesRow(kind)
                    }
                }
            },
            onLockedRow = {
                if (premiumLockedBands.isNotEmpty() ||
                    premiumTitleLocked
                ) {
                    showPremiumSheet(
                        "This quality",
                        premiumFreeBands.map { "$it quality" })
                } else {
                    viewModel.onLockedQualityRow()
                }
            },
            onDismiss = viewModel::dismissQualitySheet,
            onSelectOption = { option -> viewModel.selectQualityBand(option.band) },
            onSelectAuto = { viewModel.selectQualityBand(LadderForScope.AUTO) },
            // Spacious progress lane: the sheet's per-rung rows show
            // their own rung's progress from the same ledger. Provider,
            // read inside the sheet, so a tick never recomposes the
            // page behind it.
            downloadProgressByHandleProvider = { downloadProgressState.value.byHandle },
            seasonEpisodes = state.layout?.seasons
                ?.firstOrNull {
                    it.number == (sheet.wholeSeasonNumber ?: sheet.season)
                }?.episodes.orEmpty(),
            seasonMissingNote = state.layout?.seasons
                ?.firstOrNull {
                    it.number == (sheet.wholeSeasonNumber ?: sheet.season)
                }?.missingEpisodesNote,
            episodeDownloadable = viewModel::episodeHasDownloadCopy,
            onSelectEpisodes = viewModel::openBatchDownloadSheet,
            onStartBatch = { band, targets, audio ->
                if (premiumAccessLocked ||
                    PremiumLockPolicy.qualityLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules, band) ||
                    PremiumLockPolicy.batchLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules, premiumTitleId,
                        targets.map { it.season to it.episode })
                ) {
                    showPremiumSheet(
                        "This quality",
                        premiumFreeBands.map { "$it quality" })
                } else if (premiumDownloadLimitReached(targets.size)) {
                    showDownloadLimitSheet()
                } else downloadWithStoragePermission {
                    viewModel.startBatchDownload(band, targets, audioOverride = audio)
                }
            },
            posterUrl = state.post?.posterUrl,
            posterTitle = sheet.title ?: state.post?.title,
            originalLanguage = state.post?.originalLanguage,
            selectedAudio = state.openAudioLanguage ?: state.post?.openAudio
                ?: detailWarmAudio(state.region) ?: state.post?.cardLanguage,
            movieMetaLine = listOfNotNull(
                state.post?.yearLabel?.takeIf { it.isNotBlank() },
                // One total everywhere: a movie preview that has
                // learned the print's real duration outranks the
                // catalog runtime (2 h 51 m, not 2 h 44 m, once
                // the player behind this sheet shows 2:51:12).
                state.inlinePreview
                    ?.takeIf { it.season == null && it.episode == null }
                    ?.durationMs?.takeIf { it > 0L }
                    ?.let { formatRuntimeMinutes((it / 60_000L).toInt()) }
                    ?: state.post?.runtimeMinutes?.let { formatRuntimeMinutes(it) },
            ).joinToString(" \u00b7 ").takeIf { it.isNotBlank() },
            premiumLockedBands = premiumLockedBands,
            lockedEpisodeNumbers = state.layout?.seasons
                ?.firstOrNull {
                    it.number == (sheet.wholeSeasonNumber ?: sheet.season)
                }?.episodes.orEmpty()
                .map { it.numberWithinSeason }
                .filter { episode ->
                    PremiumLockPolicy.episodeLocked(
                        design.premiumEnabled, premiumIsVip,
                        design.premiumForAll, premiumRules,
                        premiumTitleId,
                        sheet.wholeSeasonNumber ?: sheet.season ?: 0,
                        episode,
                    )
                }.toSet(),
            onLockedEpisode = { episode ->
                showPremiumSheet(
                    "Season ${sheet.wholeSeasonNumber ?: sheet.season ?: 0} Episode $episode",
                    premiumFreeEpisodes +
                        premiumFreeBands.map { "$it quality" })
            },
        )
    }

}

/**
 * The report sheet: four reasons, one tap each. Tapping a reason submits
 * that reason as the report — the same [onSubmit] contract the free-text
 * dialog had, so the view-model call is unchanged — and the caller closes
 * the sheet. No free-text field: the mockup is categories only, and the
 * reason itself is the report.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportBrokenStreamDialog(
    isSubmitting: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        ReportBrokenStreamSheetBody(
            isSubmitting = isSubmitting,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
        )
    }
}

/**
 * The sheet's content on its own, so the reasons are pinned by a test
 * without opening a sheet (the check-in sheet does the same).
 */
@Composable
internal fun ReportBrokenStreamSheetBody(
    isSubmitting: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val reasons = listOf("Video won't play", "Wrong title", "Bad quality", "Something else")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = RaddTokens.Space.Gutter)
            .padding(bottom = RaddTokens.Space.Lg),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Text(
            text = "Report a problem",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        // Context: while sending, say so and keep the sheet up — closing
        // at tap-time made a slow/failed report look like it worked.
        if (isSubmitting) {
            Text(
                text = "Sending…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (reason in reasons) {
            Surface(
                onClick = { if (!isSubmitting) onSubmit(reason) },
                enabled = !isSubmitting,
                shape = RaddTokens.Shape.Card,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = RaddTokens.Space.Lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        reason,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Icon(
                        painterResource(R.drawable.ic_action_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        TextButton(
            onClick = onDismiss,
            enabled = !isSubmitting,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text("Cancel")
        }
    }
}

/**
 * The title this screen paints for a detail row: the server's display
 * title first, then the clean title, then the raw title — each stripped
 * of the year/language/type suffix the meta line already states (see
 * [UserWords.detailTitle]). One place, so the hero, the error header
 * and the report dialog can never disagree about the title's name.
 */
internal fun detailDisplayTitle(post: PostDetail): String =
    UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = WireText.listOf(post.language),
    )

/** The same, for a list row used as the error header's fallback. */
internal fun detailDisplayTitle(post: Post): String =
    UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = WireText.listOf(post.language),
    )

/**
 * The detail page's content padding, safe for landscape (Samsung RTL
 * v1.1.2, Issue 9). The page is a single portrait column, and in
 * landscape its full-width Play button ran off the right edge while the
 * system navigation overlapped it: the Scaffold's padding covers the
 * status and navigation bars, but not the display cutout — on a phone
 * whose camera hole sits mid-height on one side in landscape, the
 * content ran to the physical edge and under the hole.
 *
 * Every side takes the larger of the Scaffold's ask and the safe-drawing
 * inset (system bars + cutout), so the two are never double-counted: in
 * portrait the safe-drawing sides are zero and nothing changes; in
 * landscape the cutout side wins and the content clears it. The 40 dp of
 * breathing room stays on top of the bottom (Session 121, P-22: the
 * bottom VIP card sat half-hidden behind the system nav bar when this
 * was a fixed 40 dp while the Scaffold's own bottom padding was
 * ignored). Pure so the max-per-side rule is testable without a device.
 *
 * Detail review (Nov 2026, P1): the top is 0 — the page is edge-to-edge
 * now, and the transparent top bar floats over the full-bleed hero. The
 * bar carries its own status-bar inset (statusBarsPadding), so the
 * content needs no top offset at all.
 */
internal fun detailContentPadding(
    scaffoldPadding: PaddingValues,
    safeDrawingPadding: PaddingValues,
    layoutDirection: LayoutDirection,
    baseHorizontal: Dp = RaddTokens.Space.Gutter,
    bottomBreathing: Dp = RaddTokens.Space.Xl,
): PaddingValues {
    // This Compose version (BOM 2024.06.00 / foundation-layout 1.7) has no
    // calculateStartPadding/calculateEndPadding on PaddingValues, so
    // start/end resolve through the left/right members: in LTR the start
    // side is the physical left, in RTL it is the physical right.
    val safeStart = if (layoutDirection == LayoutDirection.Ltr) {
        safeDrawingPadding.calculateLeftPadding(layoutDirection)
    } else {
        safeDrawingPadding.calculateRightPadding(layoutDirection)
    }
    val safeEnd = if (layoutDirection == LayoutDirection.Ltr) {
        safeDrawingPadding.calculateRightPadding(layoutDirection)
    } else {
        safeDrawingPadding.calculateLeftPadding(layoutDirection)
    }
    return PaddingValues(
        start = maxOf(baseHorizontal, safeStart),
        // Detail review (Nov 2026, P1): edge-to-edge — the transparent
        // top bar floats over the hero, so the content takes no top
        // offset. The sides and bottom keep the max-per-side rule above.
        top = 0.dp,
        end = maxOf(baseHorizontal, safeEnd),
        bottom = maxOf(
            scaffoldPadding.calculateBottomPadding(),
            safeDrawingPadding.calculateBottomPadding(),
        ) + bottomBreathing,
    )
}

/**
 * 3496: the sticky Play/Download bar's top clearance. In flow (under
 * the hero) it needs none; once stuck to the top it must clear the
 * status bar / camera cutout AND the floating back/save row,
 * which sits in the status-bar inset at 48dp tall - so the stuck bar
 * pads 56dp below the status-bar inset (applied by the caller via
 * statusBarsPadding). Pure, so the rule is testable.
 */
internal fun detailStickyActionsTopPadding(isStuck: Boolean): Dp =
    if (isStuck) RaddTokens.Component.DetailStickyActionsStuckTopPadding else 0.dp

/** APK4757: download-sheet sticky footer reserve must cover the
 * real footer — 44dp pill + vertical padding + system nav inset,
 * growing with large font — or the last row hides under it.
 * Pure. */
internal fun detailDownloadFooterReserveDp(
    navBottomDp: Float,
    fontScale: Float,
): Float {
    val grown = 76f * fontScale.coerceIn(1f, 1.6f)
    return maxOf(grown, 60f + navBottomDp.coerceAtLeast(0f) + 16f)
}

/**
 * F9 (Batch B): the failed title, named. The poster + title + year from the
 * list row the viewer tapped, so the error screen is about *this* title
 * instead of a bare failure. No Play, no prints, no promises — the row is
 * the server's own but minutes old, and only the retry below can say what
 * the title actually holds now.
 */
/**
 * Metadata summary shown when Detail fails from a cached list row, built strictly
 * from already-known catalog fields without inventing absent values.
 */
internal fun detailErrorMetadataLine(post: Post): String? {
    val langs = WireText.listOf(post.language)
        .map { it.trim() }
        .filter(::isKnownLanguage)
        .take(2)
        .joinToString(", ")
        .takeIf { it.isNotBlank() }
    val parts = listOfNotNull(
        // 3834 Lane C: a proven ISO release/first-air date replaces
        // the bare year ("12 Nov 2026"); absent/invalid keeps year.
        // Season card: yearLabel is already season-true; the
        // date-first family rule would repaint S1's date on S2.
        if ((post.openSeason ?: post.seasonNumber ?: 0) > 1 &&
            post.seasonYear == null
        ) {
            null
        } else {
            detailYearOrDateLabel(
                post.title, post.seasonYear ?: post.year,
                post.releaseDate?.takeIf { date ->
                    val own = post.seasonYear ?: post.year
                    own == null || date.trim().startsWith(own.toString())
                },
                post.yearLabel,
            )
        },
        post.typeLabel,
        langs,
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun DetailErrorHeader(post: Post, modifier: Modifier = Modifier) {
    val title = detailDisplayTitle(post)
    val metaLine = remember(post) { detailErrorMetadataLine(post) }
    val rating = remember(post.imdbRating) { post.displayRatingOrNull }
    val genres = remember(post.genreList) { detailGenreChips(post.genreList).take(3) }
    // Poster parity (b3718 regression): candidate chain like
    // PosterCard/Search — a dead/logo poster falls through to the
    // backdrop instead of stranding this header on the placeholder.
    // Keyed on identity + candidates (id-0 sentinel rows included).
    val posterCandidates = posterCandidateUrls(post)
    var posterIndex by remember(post.id, post.workId, posterCandidates) {
        mutableIntStateOf(0)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Group)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(RaddTokens.Space.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        CatalogImage(
            url = posterCandidates.getOrNull(posterIndex),
            contentDescription = null, // the title beside it says which title this is
            modifier = Modifier
                .width(RaddTokens.Component.DetailErrorRowPosterWidth)
                .aspectRatio(CardGeometry.POSTER_ASPECT)
                .clip(RaddTokens.Shape.Poster), // Lane9 tier rule: 72dp poster, 16dp radius
            // Speed audit S-7 (Dec 2026): a 72 dp row thumb, not a rail tile.
            surface = ImageSurface.Thumb,
            fallbackLabel = null, // mark-only: the title beside it already says which title this is
            slotAspect = CardGeometry.POSTER_ASPECT,
            fitWideArt = false, // no blurred second copy
            onBitmap = { bitmap ->
                val bad = bitmap?.let { isWhiteLogoArt(it) || isPlaceholderHeroArt(it) } ?: false
                if (bad && posterIndex < posterCandidates.lastIndex) posterIndex++
            },
            maxAutoRetries = if (posterIndex < posterCandidates.lastIndex) 1 else MAX_IMAGE_AUTO_RETRIES,
            delayedRetryEnabled = posterIndex >= posterCandidates.lastIndex,
            loadingDeadlineMs = if (posterIndex < posterCandidates.lastIndex) 4_000 else IMAGE_LOADING_DEADLINE_MS,
            onLoadFailed = { if (posterIndex < posterCandidates.lastIndex) posterIndex++ },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            metaLine?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (rating != null || genres.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rating?.let { RatingBadge(rating = "$it IMDb") }
                    genres.take(2).forEach { genre -> CapabilityChip(genre) }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
internal fun DetailContent(
    post: PostDetail,
    seasons: List<SeasonGroup>,
    /** Retained for API compatibility (tests + previews pass it); the
     * dead allPrints flatMap that read it is gone (29 Dec 2026). */
    workPrints: List<RankedPrint>,
    isSeries: Boolean,
    /** The latest scope this device stopped in, if it has a print to play — else null.
     * Retained for API compatibility (tests + previews pass it): Play itself reads
     * "Resume…" while one exists, and Restart lives in the top-bar overflow now. */
    resume: ResumePoint?,
    /** What this viewer can watch of this title, as a pill — null when it has no prints. */
    includedPill: String?,
    /** Why this title cannot be played, in the viewer's words — null when it can. */
    deadEndReason: String? = null,
    /**
     * 2-button detail (Nov 2026): the two buttons, computed by the
     * ViewModel from the same state the tap decision reads — the label
     * is plain Play / Resume (the quality lives in the Video row
     * below, not baked into the button), the hint says why a greyed
     * button is greyed, and [onTryAgain] reloads the title from the
     * dead end. [playStarting] is the press-in-flight guard: while
     * true the Play button reads "Starting…" and a second tap is
     * ignored.
     */
    playLabel: String = "Play",
    playEnabled: Boolean = false,
    playStarting: Boolean = false,
    /**
     * DT-1 (Dec 2026): the determinate resolve progress
     * (0.20/0.55/0.85) — the Play button no longer renders a determinate
     * arc, it morphs into an indeterminate spinner reading "Finding the
     * best copy…". Retained for API compatibility (the ViewModel still
     * publishes it, tests + previews still pass it); the UI ignores it.
     */
    playProgress: Float? = null,
    /**
     * DT-1, retired by P0-8: the resolve stage's plain-words label
     * ("Finding the best copy…") — retired with the arc. Retained,
     * ignored, same as above.
     */
    playStage: String? = null,
    onPlayPrimary: () -> Unit = {},
    downloadLabel: String = "Download",
    downloadEnabled: Boolean = false,
    /** Queued instant-header Download tap: pill reads Preparing. */
    downloadPending: Boolean = false,
    onDownloadPrimary: () -> Unit = {},
    /**
     * Minimal download pill (29 Dec 2026): the active download for
     * this title, from the same ledger the Downloads screen reads —
     * null when nothing for this title is moving. The one Download
     * pill morphs on it (download icon + % + pause/resume seat); there is no
     * second progress card, detail lives on the Downloads page.
     * [onPauseDownload] / [onResumeDownload] stay for callers; the
     * pill tap itself routes through onDownloadPrimary.
     *
     * Perf (29 Dec 2026): a provider, not a value — it is read only
     * inside the actions item scope (and as a derived presence
     * boolean for the hero), so a percent tick never recomposes
     * this whole content body.
     */
    downloadProgressProvider: () -> DetailDownloadProgress? = { null },
    onPauseDownload: () -> Unit = {},
    onResumeDownload: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    playHint: String? = null,
    downloadHint: String? = null,
    onTryAgain: () -> Unit = {},
    /**
     * Audit Detail #1 (Nov 2026): the Video row's value — the picked
     * band, or what Auto reaches. Null when this title has no playable
     * qualities to choose from, so the row hides. [onOpenQualitySheet]
     * opens the quality sheet in browse mode (pick, don't play).
     */
    videoQualityText: String? = null,
    /**
     * DT-2 (Dec 2026): the season sub-page's entry point — the season
     * header's "See all" opens [SeasonScreen] for the selected
     * season. The inline dropdown + episode list stay the page's
     * own way to browse episodes.
     */
    onOpenSeason: (Int) -> Unit,
    /**
     * P1-8 (Nov 2026): the season the dropdown shows — [episodeRowSeason]
     * is the season the list shows (a dropdown pick changes it via
     * [onSelectEpisodeRowSeason]); [episodeProgress] is keyed by
     * (season, episode); [nextEpisode] marks the next unwatched one.
     * A season whose episodes live only in a pack shows its pack row
     * instead of an episode list.
     */
    episodeProgress: Map<Pair<Int, Int>, EpisodeProgress> = emptyMap(),
    episodeRowSeason: Int? = null,
    /** Season-search: the season the header names ("— Season 2"), or null for the plain title. */
    seasonIdentity: Int? = null,
    nextEpisode: Pair<Int, Int>? = null,
    onPlayEpisode: (Int, Int) -> Unit = { _, _ -> },
    onDownloadEpisode: (Int, Int) -> Unit = { _, _ -> },
    /**
     * Season quality switch (Dec 2026): the band one episode row
     * will play ("720p", or "Auto · 720p"), or null when it has no
     * playable copy — the row then shows "No copy". Null (the
     * default) means the caller provides no quality info at all, and
     * the row shows neither a chip nor "No copy" — so tests and
     * previews that pass nothing keep their existing screenshots.
     * The chip tap opens that episode's quality sheet;
     * [episodeHasDownload] veils the download icon when the episode
     * has no copy to save.
     */
    episodeQualityLabel: ((Int, Int) -> String?)? = null,
    onEpisodeQualityClick: (Int, Int) -> Unit = { _, _ -> },
    episodeHasDownload: (Int, Int) -> Boolean = { _, _ -> true },
    /**
     * P1-8 (Nov 2026): a whole-season file's own Play / Download —
     * the pack row's taps. A season with episodes never calls these;
     * a pack-only season never calls the episode taps above.
     */
    onPlayPack: (RankedPrint) -> Unit = {},
    onDownloadPack: (RankedPrint) -> Unit = {},
    onSelectEpisodeRowSeason: (Int) -> Unit = {},
    /**
     * P2 cast (Nov 2026): the cast row's photos, name → TMDb w185 photo
     * URL (from DetailUiState.castPhotos). A name mapped to null, or
     * absent, renders an initials circle. Defaults to empty — the
     * Paparazzi callers pass nothing and pin the initials state.
     */
    castPhotos: Map<String, String?> = emptyMap(),
    /** An actor in the cast row: open that actor's page. */
    onActorClick: (String) -> Unit = {},
    /** 3902: genre chip tap -> Search filtered to that genre. */
    onGenreClick: (String) -> Unit = {},
    similarTitles: List<Post> = emptyList(),
    /**
     * P1-9 (Nov 2026): the similar rail loads after the page — while
     * it does, a fixed-height rail skeleton stands in its place
     * (below), so the page does not end in a bare gap that reads as
     * "no similar titles", and nothing below the fold reflows when
     * the titles land. True from the moment the detail paints (the
     * ViewModel raises it with the detail itself, before the fetch
     * starts — the flag is never false-then-true), false once the
     * rail answers, titles or none. A finished load with no titles
     * shows no rail at all, never a standing skeleton.
     */
    similarLoading: Boolean = false,
    /**
     * Diagnostics overhaul (2026-11-29): why the similar rail finished
     * empty — the short human cause from the failed /api/v1/related
     * call, or null when the rail loaded (titles or genuinely none).
     * DT-4 (Dec 2026): the cause is kept for diagnostics only and is
     * never rendered — it can carry a raw timing or HTTP code. A
     * failed rail shows plain words and a retry below; a genuinely
     * empty rail still shows nothing at all.
     */
    similarLoadCause: String? = null,
    /** Re-ask the similar rail after its load failed. */
    onRetrySimilar: () -> Unit = {},
    onPostClick: (Post) -> Unit = {},
    /**
     * A reload of a title that is already on screen. Null in the normal case. It arrives here
     * rather than through the full-screen error because the viewer can already read the
     * synopsis, the prints and the play button — what failed is the refresh underneath them,
     * and silently keeping a stale list looks exactly like a successful one.
     */
    reloadError: String?,
    onRetryReload: () -> Unit,
    /**
     * Spacious pass (Dec 2026): kept for API compatibility — the
     * actions themselves live in the top bar now (Save corner
     * cluster, Report in the More overflow), so [DetailContent] no
     * longer reads these. Tests still pass them.
     */
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    /** REA #2: the "97% Match" for this title, or null when no row scored it. */
    matchPercent: Int? = null,
    /** Open the broken-stream report — the top-bar More menu's Report action. */
    onReport: () -> Unit = {},
    /**
     * Spacious pass (Dec 2026): the top-bar More menu's Similar action —
     * a counter the top bar bumps once per tap; [DetailContent] scrolls
     * the "More Like This" rail into view whenever it rises above 0.
     * 0 is the never-asked state.
     */
    browseSimilarSignal: Int = 0,
    /** Open the Languages screen — the audio line's tap target. */
    onOpenLanguages: () -> Unit = {},
    contentPadding: PaddingValues,
    /**
     * P1-6 (Nov 2026): the quality selector — the playable bands, in
     * ladder order. Only the entitled bands are ever shown on this page
     * (in the "Video:" row's pick and the browse sheet it opens); a
     * locked band appears only as the one upgrade affordance. Empty
     * hides the selector entirely, so the detail goldens that pass
     * nothing keep rendering exactly as before.
     */
    qualityOptions: List<QualityOption> = emptyList(),
    /** P1-6: the bands among [qualityOptions] this viewer may not take — the top one names the upgrade affordance, never a chip. */
    lockedQualityBands: Set<String> = emptySet(),
    /** APP-02: the picked band, or null / "auto" for Auto. */
    selectedBand: String? = null,
    /** APP-02: the "Video:" row tapped — open the browse sheet. */
    onOpenQualitySheet: () -> Unit = {},
    /** P1-6: the upgrade affordance tapped — the ViewModel answers with the upsell line, same as a locked sheet row. */
    onLockedQualityBand: () -> Unit = {},
    /**
     * Round-6 motion (Nov 2026): the shared-element key + scopes for
     * the hero — the destination for the Library / Search / Home
     * posters. Null (the default) in tests and previews: the hero
     * then renders exactly as before, with no shared element.
     */
    sharedElementKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    /** Detail inline player: prewarm winner copy, or null = poster/trailer surface. */
    inlinePreview: DetailInlinePreview? = null,
    inlineAspect: com.raddstream.app.player.AspectMode = com.raddstream.app.player.AspectMode.FIT,
    /** Language dropdown: selected audio + tap locks that track. */
    selectedAudio: String? = null,
    /** True only for a viewer/card pick, never region/card guess. */
    selectedAudioExplicit: Boolean = false,
    onSelectAudio: (String) -> Unit = {},
    /** Mockup footer actions below Top Cast. */
    isFollowed: Boolean = false,
    onToggleFollow: () -> Unit = {},
    onRestart: () -> Unit = {},
    showRestart: Boolean = false,
    /** Fullscreen from inline, carrying position/duration. */
    onFullscreenInline: (Long, Long) -> Unit = { _, _ -> },
    onInlineStalled: () -> Unit = {},
    onInlineLearnedDuration: (Int, Int?, Int?, Long) -> Unit = { _, _, _, _ -> },
    onResolveInline: (Int?, Int?) -> Unit = { _, _ -> },
    playerViewModel: PlayerViewModel? = null,
    /** True when a player exists OR will be created on Play (deferred). */
    playerAvailable: Boolean = playerViewModel != null,
    playerStarted: Boolean = false,
    playerExpanded: Boolean = false,
    playerStateHolder: androidx.compose.runtime.State<com.raddstream.app.player.PlayerUiState>? = null,
    playerContent: (@Composable (com.raddstream.app.player.PlayerUiState, Boolean) -> Unit)? = null,
    onExpandPlayer: () -> Unit = {},
    onPlayIntent: (Boolean, Int?, Int?) -> Unit = { _, _, _ -> },
    onHeroBack: () -> Unit = {},
) {
    // Only season/episode identity is read here, as a derived pair:
    // clock ticks do not invalidate this subtree.
    val playingSeasonEpisode by remember(playerStateHolder) {
        androidx.compose.runtime.derivedStateOf {
            playerStateHolder?.value?.let { it.currentSeason to it.currentEpisode }
        }
    }
    // Actual player tracks for THIS Detail (video-first truth):
    // derived tuple only, so clock ticks never redraw Detail;
    // null until Media3 reports tracks (tracksKnown).
    val playerTrackTruth by remember(playerStateHolder) {
        androidx.compose.runtime.derivedStateOf {
            val playerState = playerStateHolder?.value
            if (playerState == null || !playerState.tracksKnown) {
                null
            } else {
                val selectedIndex = playerState.audioTracks.indexOfFirst { it.selected }
                val audioLabel = playerState.audioTracks.getOrNull(selectedIndex)?.let { track ->
                    com.raddstream.app.player.AudioTrackLabelPolicy.label(
                        ordinal = selectedIndex + 1,
                        trackLanguage = track.language,
                        trackLabel = track.label,
                        serverAudioLanguages = playerState.serverAudioLanguages,
                        audioTrackCount = playerState.audioTracks.size,
                    )
                }
                Triple(
                    playerState.playingVideoHeight,
                    audioLabel,
                    playerState.currentSeason to playerState.currentEpisode,
                )
            }
        }
    }
    val design = com.raddstream.app.ui.theme.LocalAppDesign.current
    // Captured here (composable scope): LazyListScope and tap lambdas
    // below cannot call premiumViewerIsVip() themselves.
    val premiumIsVip = premiumViewerIsVip()
    val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
    val directorLabel = stringResource(R.string.detail_director_title)
    // Perf (29 Dec 2026): download-progress presence as a derived
    // boolean — the hero's inlinePaused flips only when a download
    // starts/stops, so percent ticks in between invalidate neither
    // this body nor the hero. The full progress value is read
    // inside the actions item (the one download pill) below.
    val currentDownloadProgressProvider by rememberUpdatedState(downloadProgressProvider)
    val hasDownloadProgress by remember {
        derivedStateOf { currentDownloadProgressProvider() != null }
    }
    // The dead end's way out: the similar rail is the last item on the
    // page, and the requester is what scrolls it into view from the
    // actions above. Owned here, so the button and the rail agree.
    val similarBringIntoView = remember { BringIntoViewRequester() }
    // Spacious pass (Dec 2026): the top-bar More menu's Similar action
    // asks for this scroll by bumping [browseSimilarSignal]; the
    // requester itself stays owned here, so the button and the rail
    // still agree. 0 is never-asked — no scroll on first composition.
    // 3864: handled below once detailListState exists — the similar
    // item is lazy and usually uncomposed, so bringIntoView on it was
    // a silent no-op (overflow Similar did nothing).
    // P2-12 (audit B-43): the sections' entered set — the My List pattern
    // (MyListScreen, round 6 §4), copied exactly: the set lives here,
    // above the LazyColumn, keyed on the section's fixed slot index, so a
    // section that scrolls out and back finds its index already in the
    // set and renders settled instead of replaying its stagger. The page
    // is one title's, so the set is session-scoped — a new title rebuilds
    // this content with a fresh set.
    var enteredSectionIndices by remember { mutableStateOf(setOf<Int>()) }

    // Detail review (Nov 2026, P1): the hero bleeds full-width, so the
    // list itself carries no side padding — every item below pads itself
    // the mockup 12dp gutter, and the hero item does not. The top stays 0 (edge-to-edge
    // under the transparent bar) and the bottom keeps the page's
    // breathing room, both from the caller's [detailContentPadding].
    // mockup gutter 12dp on phone; foldable/tablet centre a readable
    // column (ResponsiveLayout) so actions/cards/grids do not stretch
    // across the full tablet width. Hero above stays full-bleed.
    val detailScreenWidthDp = LocalConfiguration.current.screenWidthDp
    val pageSides = Modifier.padding(
        horizontal = ResponsiveLayout.readableSidePaddingDp(detailScreenWidthDp).dp,
    )
    val listPadding = PaddingValues(
        start = 0.dp,
        top = contentPadding.calculateTopPadding(),
        end = 0.dp,
        bottom = contentPadding.calculateBottomPadding(),
    )
    // 3496: Play/Download stick under the top bar once the hero
    // scrolls away, instead of scrolling under the status bar/camera.
    // 3834 Lane C: key by work identity, not post.id — an optimistic
    // id-0 header resolving to the real id (or a sibling post of the
    // same work) must not reset scroll mid-page; a new title still
    // starts at the top.
    val detailListState = remember(detailListStateKey(post)) { LazyListState() }
    var previousDetailId by remember { mutableStateOf(0) }
    LaunchedEffect(post.id) {
        if (shouldResetDetailScroll(previousDetailId, post.id)) {
            detailListState.scrollToItem(0, 0)
        }
        if (post.id > 0) previousDetailId = post.id
    }
    val reduceMotion = rememberReduceMotion()
    // APK4510: a retained signal is not a new tap. Returning from the
    // player (or toggling reduce-motion) recomposed this effect and
    // auto-scrolled to More Like This with no tap; only a signal newer
    // than the one first seen here, with a rail to show, scrolls.
    var handledSimilarSignal by rememberSaveable { mutableIntStateOf(browseSimilarSignal) }
    LaunchedEffect(browseSimilarSignal) {
        if (shouldAutoScrollSimilar(handledSimilarSignal, browseSimilarSignal, similarTitles.isNotEmpty())) {
            handledSimilarSignal = browseSimilarSignal
            val last = detailListState.layoutInfo.totalItemsCount - 1
            if (last > 0) {
                if (reduceMotion) detailListState.scrollToItem(last)
                else detailListState.animateScrollToItem(last)
            }
        } else if (browseSimilarSignal > handledSimilarSignal) {
            handledSimilarSignal = browseSimilarSignal
        }
    }
    val actionsItemIndex = if (reloadError != null) 2 else 1
    val actionsStuck by remember(actionsItemIndex) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > actionsItemIndex ||
                (detailListState.firstVisibleItemIndex == actionsItemIndex &&
                    detailListState.firstVisibleItemScrollOffset > 0)
        }
    }
    // Confirmed order: Video, Title, Download, Language, Season,
    // Quality, Episodes, Storyline, Cast. The season pick is computed
    // once here so its header can sit before Quality while the episode
    // boxes stay after Quality. Movies get null: no season boxes.
    // The ViewModel publishes the next unwatched season first, then the
    // resume season, then Season 1; until it does, the first season
    // stands in — a series never shows an empty Seasons section.
    val detailSelectedSeason = if (isSeries) {
        seasons.firstOrNull { it.number == episodeRowSeason }
            ?: seasons.minByOrNull { it.number }
    } else {
        null
    }
    // Detail v8 exact copy: one compact page. Language truth, cast
    // and synopsis are derived once here so the dropdown row, the
    // one-line Starring row and the More sheet can never disagree
    // (no duplicate sections painting the same fact twice).
    // Language chips are computed below, after the selected
    // episode is known: a series dropdown reads that episode's
    // own proof, never the title-level catalog fallback.
    val synopsis = post.synopsis?.takeIf { it.isNotBlank() }
        ?.let { UserWords.cleanSynopsis(UserWords.stripSectionMarkers(it)) }
    val castPeople = post.castPeople.orEmpty().filter { it.name.isNotBlank() }
    val directors = post.directorPeople.orEmpty().filter { it.name.isNotBlank() }
    // APK4740: merge both sources — cast_people may carry only the
    // photographed few while cast_names carries the full billing;
    // either alone made movie cast look missing/short. Top 2 paint
    // on the Starring line, the full list lives in More.
    // Billing order truth: cast_names carries billing order; cast_people
    // (photographed few) only adds names billing missed, never reorders top-2.
    val cast = (parseCastNames(post.castNames) + castPeople.map { it.name })
        .map { it.trim() }.filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
    val (people, peopleRoles) = mergeCastAndDirectors(
        cast = cast,
        characters = castPeople.associate { it.name to it.character },
        directors = directors.map { it.name },
        directorLabel = directorLabel,
    )
    val peoplePhotos = mergeCastPhotos(
        resolved = castPhotos,
        credited = (castPeople + directors).associate { it.name to it.photoUrl },
    )
    var showMoreSheet by rememberSaveable(post.id, post.workRef) {
        mutableStateOf(false)
    }
    // Episode boxes play directly; Play Now / hero Play play the
    // selection. No explicit tap keeps the existing
    // resume/next primary (warm link untouched behind the poster).
    // Owner 27 Dec: while an episode is already in the player,
    // tapping a different episode (E3/E4, any season) changes the
    // player to that episode at once — selection alone left the
    // old episode playing under the new pick. Poster tap plays directly.
    var selectedEpisodeState by rememberSaveable(
        post.id, post.workRef, detailSelectedSeason?.number,
    ) { mutableStateOf<Int?>(null) }
    // Latest episode tap made while a Play resolve is still in
    // flight: the ViewModel guard drops a second resolve, so the
    // tap queues here and fires the moment the guard clears —
    // rapid E3 then E4 lands E4, never the dropped tap's E3.
    var pendingEpisodeSwitch by remember(post.id, post.workRef) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    // Episode a switch resolve is already fetching: tapping it
    // again while it loads must not queue a restart of itself.
    var episodeSwitchInFlight by remember(post.id, post.workRef) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    // Selector sync: the playing episode changing inside the
    // player (auto-next / playlist / cross-season next) moves
    // the season dropdown + episode boxes to it. The episode
    // half waits in pendingSelectorSync until the shown season
    // matches, because selectedEpisodeState is keyed by season
    // and a same-frame write would land in the old season's
    // holder and be discarded on the swap.
    var lastPlayingSeasonEpisode by remember(post.id, post.workRef) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    var pendingSelectorSync by remember(post.id, post.workRef) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    LaunchedEffect(
        playingSeasonEpisode?.first, playingSeasonEpisode?.second,
        playerStarted, isSeries, seasons.sumOf { it.episodes.size },
    ) {
        val playing = playingSeasonEpisode
        val seasonEpisodes = seasons.associate { season ->
            season.number to season.episodes.map { it.numberWithinSeason }
        }
        val target = if (isSeries) {
            detailSelectorSyncTarget(
                previousPlaying = lastPlayingSeasonEpisode,
                playing = playing,
                playerStarted = playerStarted,
                seasonEpisodes = seasonEpisodes,
            )
        } else {
            null
        }
        // Guide not landed yet for a valid playing episode: keep
        // the previous marker so the sync retries when it does,
        // instead of marking this episode already-synced.
        val guideMissing = playerStarted && playing != null &&
            playing.first > 0 && playing.second > 0 &&
            seasonEpisodes[playing.first].let { numbers ->
                numbers == null ||
                    (numbers.isNotEmpty() && playing.second !in numbers)
            }
        if (!guideMissing) lastPlayingSeasonEpisode = playing
        if (target != null) {
            pendingSelectorSync = target
            if (detailSelectedSeason?.number != target.first) {
                onSelectEpisodeRowSeason(target.first)
            }
        }
    }
    LaunchedEffect(detailSelectedSeason?.number, pendingSelectorSync) {
        val target = pendingSelectorSync
        if (target != null && detailSelectedSeason?.number == target.first) {
            selectedEpisodeState = target.second
            pendingSelectorSync = null
        }
    }
    val detailScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(
        playStarting, playerStarted,
        playingSeasonEpisode?.first, playingSeasonEpisode?.second,
        pendingEpisodeSwitch,
    ) {
        val target = pendingEpisodeSwitch
        if (!playStarting && target != null) {
            pendingEpisodeSwitch = null
            val alreadyPlaying = playerStarted &&
                playingSeasonEpisode?.first == target.first &&
                playingSeasonEpisode?.second == target.second
            if (!alreadyPlaying) {
                episodeSwitchInFlight = target
                onPlayEpisode(target.first, target.second)
            }
        }
    }
    LaunchedEffect(playStarting) {
        if (!playStarting) episodeSwitchInFlight = null
    }
    val seasonEpisodeNumbers =
        detailSelectedSeason?.episodes.orEmpty().map { it.numberWithinSeason }
    val selectedEpisode = detailSelectedEpisode(
        explicit = selectedEpisodeState,
        episodeNumbers = seasonEpisodeNumbers,
        nextEpisode = nextEpisode?.takeIf {
            it.first == detailSelectedSeason?.number
        }?.second,
    )
    // Next episode crosses season boundary: last episode of S1
    // goes to first playable episode of S2, never dead-ends.
    val nextEpisodeTarget = if (isSeries && detailSelectedSeason != null && selectedEpisode != null) {
        nextDetailEpisodeTarget(seasons, detailSelectedSeason.number, selectedEpisode)
    } else {
        null
    }
    val playSelected: () -> Unit = {
        val season = detailSelectedSeason
        val episode = selectedEpisode
        if (isSeries && season != null && episode != null &&
            selectedEpisodeState != null
        ) {
            onPlayEpisode(season.number, episode)
        } else {
            onPlayPrimary()
        }
    }
    // Download follows the same explicit episode pick as Play:
    // E2 selected must open E2's sheet, never primary S1E1
    // (checker 27 Dec: E2 selected, sheet said S1E1 stopped).
    val downloadSelected: () -> Unit = {
        val target = detailDownloadTarget(
            isSeries = isSeries,
            season = detailSelectedSeason?.number,
            explicitEpisode = selectedEpisodeState,
        )
        if (target != null) onDownloadEpisode(target.first, target.second)
        else onDownloadPrimary()
    }
    // Episode proof, not title fallback: for a series the
    // dropdown names only audio proven for the selected episode
    // (its guide primary copy, else its best print). The
    // title-level post.language/languages catalog words used to
    // paint a Hindi chip on episodes carrying no Hindi at all.
    // Movies keep the stored-metadata fallback while the copy's
    // inside tracks are still unknown. No episode proof reads
    // the original language by name, else Original — never None.
    val detailEpisodeGroup = detailSelectedSeason?.episodes
        ?.firstOrNull { it.numberWithinSeason == selectedEpisode }
    val detailChips = if (isSeries) {
        detailLanguageChips(
            emptyList(), post.originalLanguage,
            fallbackAudioLanguages = episodeProvenAudioLanguages(detailEpisodeGroup),
        )
    } else {
        detailLanguageChips(
            qualityOptions, post.originalLanguage,
            // Catalog badge is not proven audio: proven tracks or Original only.
        )
    }
    // Video-first truth (31 Dec 2026): real quality/audio come only
    // from minted copy or actual player tracks and replace the
    // unknown labels Auto/Original when known; no guessed named
    // language. Explicit viewer pick paints at once (pick feedback).
    val playerTruth = playerTrackTruth?.takeIf { truth ->
        playerStarted && (!isSeries ||
            (truth.third.first == detailSelectedSeason?.number &&
                truth.third.second == selectedEpisode))
    }
    val realQualityLabel = detailRealQualityLabel(
        playerHeight = playerTruth?.first,
        mintedBand = inlinePreview?.band,
    )
    val realAudioLabel = playerTruth?.second ?: detailMintedAudioLabel(
        selectedAudio, inlinePreview?.provenAudioLanguages.orEmpty(),
    )
    // Pill truth: a remembered/settings pick this title cannot
    // play (band absent, dead, or premium-locked for this viewer)
    // must not paint as the selected quality — Play would fall
    // back, so the pill falls back first (minted band, else Auto)
    // and the play tap names the fallback. While options are
    // still loading the pick paints (pick feedback). The minted
    // band is scoped to the selected episode, like playerTruth:
    // another episode's mint never names this episode's quality.
    val pillSelectedBand = selectedBand?.takeIf { pick ->
        pick == LadderForScope.AUTO || qualityOptions.isEmpty() ||
            qualityOptions.any { option ->
                option.winnerHandlePlayable &&
                    com.raddstream.app.data.QualityCategory
                        .sameCategory(option.band, pick) &&
                    lockedQualityBands.none { locked ->
                        com.raddstream.app.data.QualityCategory
                            .sameCategory(locked, option.band)
                    }
            }
    } ?: LadderForScope.AUTO
    val pillMintedBand = inlinePreview?.takeIf { preview ->
        !isSeries ||
            (preview.season == detailSelectedSeason?.number &&
                preview.episode == selectedEpisode)
    }?.band
    val qualityPillLabel = detailQualityPillLabel(
        selectedBand = pillSelectedBand,
        mintedBand = pillMintedBand,
        playerHeight = playerTruth?.first,
    )
    val audioPillLabel = detailAudioPillLabel(
        chips = detailChips,
        selectedAudio = selectedAudio,
        explicitPick = selectedAudioExplicit,
        mintedProvenLanguages = inlinePreview?.provenAudioLanguages.orEmpty(),
        playerAudioLabel = playerTruth?.second,
    )
    // UI Lane B: once real audio/quality truth lands, never flip
    // back to Original/Auto on a transient re-mint; label only
    // moves unknown -> real once per title/episode.
    var stableAudioPill by remember(post.id, detailSelectedSeason?.number, selectedEpisode) { mutableStateOf(audioPillLabel) }
    if (audioPillLabel != DETAIL_UNKNOWN_AUDIO_LABEL) stableAudioPill = audioPillLabel
    var stableQualityPill by remember(post.id, detailSelectedSeason?.number, selectedEpisode) { mutableStateOf(qualityPillLabel) }
    if (!qualityPillLabel.equals("Auto", ignoreCase = true)) stableQualityPill = qualityPillLabel
    val shareContext = androidx.compose.ui.platform.LocalContext.current
    LazyColumn(
        state = detailListState,
        modifier = Modifier.fillMaxSize().testTag(DetailContentListTag),
        contentPadding = listPadding,
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm), // owner reject 23:47: 8dp mobile rhythm (MovieBox dimens 8/12/16), was 12+inner padding website stack
    ) {
        reloadError?.let { failure ->
            // InlineLoadFailure insets itself 16dp horizontally, so it
            // needs no pageSides of its own. Audit Detail #5: the stale
            // note says what survived — this banner only renders over
            // cached content, so "saved details" is always true here.
            // DT-5: the banner is a polite live region — a TalkBack
            // user hears the failed refresh, instead of silently
            // reading saved details as fresh ones.
            item(key = "detail-reload-failure", contentType = "reload-failure") {
                Box(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    InlineLoadFailure(
                        message = failure,
                        onRetry = onRetryReload,
                        staleNote = stringResource(R.string.detail_showing_saved),
                    )
                }
            }
        }

        item(key = "detail-hero", contentType = "detail-hero") {
            DetailEntrance(
                index = 0,
                enteredIds = enteredSectionIndices,
                onEntered = { enteredSectionIndices = enteredSectionIndices + it },
            ) {
                DetailHeroSection(
                    post = post,
                    // Date/title follow the season on screen, so
                    // switching to Season 2 never keeps S1's date.
                    seasonIdentity = detailSelectedSeason?.number ?: seasonIdentity,
                    seasonCount = if (isSeries) seasons.map { it.number }.distinct().size else 0,
                    seasonLabel = if (isSeries) detailSeasonMetaLabel(seasons.map { it.number }) else null,
                    includedPill = includedPill,
                    pageSides = pageSides,
                    matchPercent = matchPercent,
                    quality = videoQualityText,
                    onPlayPrimary = playSelected,
                    playEnabled = playEnabled,
                    playLoading = playStarting,
                    sharedElementKey = sharedElementKey,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    inlinePreview = inlinePreview,
                    inlineAspect = inlineAspect,
                    // Never steal Play/Download bandwidth: preview
                    // pauses while a Play resolve or download moves.
                    inlinePaused = playStarting || hasDownloadProgress,
                    onFullscreenInline = onFullscreenInline,
                    onInlineStalled = onInlineStalled,
                    onInlineLearnedDuration = onInlineLearnedDuration,
                    playerViewModel = playerViewModel,
                    playerAvailable = playerAvailable,
                    playerStarted = playerStarted,
                    playerExpanded = playerExpanded,
                    playerStateHolder = playerStateHolder,
                    playerContent = playerContent,
                    onExpandPlayer = onExpandPlayer,
                    onPlayIntent = onPlayIntent,
                    onHeroBack = onHeroBack,
                    inlineStartPositionMs = resume?.takeIf {
                        (it.season == 0 && it.episode == 0 && inlinePreview?.season == null && inlinePreview?.episode == null) ||
                            (it.season == inlinePreview?.season && it.episode == inlinePreview?.episode)
                    }?.positionMs ?: 0L,
                    // Lane P1: poster clock is SELECTED-episode
                    // identity, not preview identity. Banked
                    // duration rides raw with its own S/E so the
                    // hero can refuse another episode's total;
                    // poster start is the resume only when it
                    // names the selected episode (movie 0/0).
                    inlineBankedDurationMs = resume?.durationMs ?: 0L,
                    bankedSeasonNumber = resume?.season,
                    bankedEpisodeNumber = resume?.episode,
                    posterStartPositionMs = resume?.takeIf {
                        detailClockMatchesSelection(
                            it.season, it.episode,
                            detailSelectedSeason?.number, selectedEpisode,
                        )
                    }?.positionMs ?: 0L,
                    selectedSeasonNumber = detailSelectedSeason?.number,
                    // Derived pick (resume/next/first), not only an
                    // explicit tap: with no tap the explicit state
                    // is null and the poster guide lookup missed,
                    // painting --:-- for a known episode runtime.
                    selectedEpisodeNumber = selectedEpisode,
                    inlineMatchesSelection = selectedEpisodeState == null ||
                        (inlinePreview?.season == detailSelectedSeason?.number &&
                            inlinePreview?.episode == selectedEpisodeState),
                    onResolveInlineSelection = {
                        // Derived selected episode, not only an
                        // explicit tap: autoplay/resolve must name
                        // the episode on screen.
                        if (isSeries && detailSelectedSeason != null &&
                            selectedEpisode != null
                        ) {
                            onResolveInline(detailSelectedSeason.number, selectedEpisode)
                        } else {
                            onResolveInline(null, null)
                        }
                    },
                    deadEndReason = deadEndReason,
                    onTryAgain = onTryAgain,
                    onShare = {
                        shareTitle(shareContext, post.displayTitle, post.id.toLong())
                    },
                    onMore = { showMoreSheet = true },
                    onOpenPlayerSettings = onOpenQualitySheet,
                    onNextEpisode = if (playEnabled) {
                        nextEpisodeTarget?.let { target ->
                            {
                                // onPlayEpisode caller guards Premium
                                // episode lock (guardPremiumEpisode).
                                onSelectEpisodeRowSeason(target.first)
                                selectedEpisodeState = target.second
                                onPlayEpisode(target.first, target.second)
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }

        // Mockup Detail: one full-width Download, in flow, never sticky.
        item(key = "detail-actions", contentType = "detail-actions") {
            DetailEntrance(
                index = 1,
                enteredIds = enteredSectionIndices,
                onEntered = { enteredSectionIndices = enteredSectionIndices + it },
            ) {
              if (post.isFutureDated) {
                ComingSoonBanner(
                    post = post,
                    modifier = pageSides,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                )
              } else {
                PrimaryActions(
                    showPlayAction = false,
                    actionKey = post.id,
                    modifier = pageSides,
                    playLabel = if (isSeries && selectedEpisodeState != null) {
                        "Play Now"
                    } else {
                        playLabel
                    },
                    playEnabled = playEnabled,
                    playStarting = playStarting,
                    playProgress = playProgress,
                    playStage = playStage,
                    onPlayPrimary = playSelected,
                    downloadLabel = downloadLabel,
                    downloadEnabled = downloadEnabled,
                    downloadPending = downloadPending,
                    // Perf: read here, inside the actions item, so a
                    // percent tick recomposes only this item.
                    downloadProgress = downloadProgressProvider(),
                    onDownloadPrimary = downloadSelected,
                    playHint = playHint,
                    downloadHint = downloadHint,
                    onTryAgain = onTryAgain,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    showAddAction = true, // v8: Save rides the actions row
                    deadEndReason = deadEndReason,
                )
              }
            }
        }

        // Minimal download feedback (29 Dec 2026): no second
        // progress card under the actions. The one Download pill
        // above carries download icon + % + pause/resume; bytes, speed and
        // ETA detail live on the Downloads page only. Removing
        // the card also locks the page seat: dropdowns below
        // never jump when a download starts or lands.

        // Owner 25 Dec: ONE dropdown row on every Detail —
        // audio language + quality with icons, plus season on a
        // series (a movie hides season). Language always names
        // an audio (unknown = Original, never None) and quality
        // always names the pick (unknown copy = Auto, it still
        // plays), so movie and series read as one pattern. The
        // row never wraps to two lines: pills share the width
        // by label need (language longest, quality shortest)
        // and labels wrap inside their pill at large font.
        if (!post.isFutureDated) item(key = "detail-dropdowns", contentType = "detail-dropdowns") {
            Row(
                modifier = pageSides.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DetailLanguageDropdown(
                    chips = detailChips,
                    selectedAudio = selectedAudio,
                    labelOverride = stableAudioPill,
                    playerAudioLabel = playerTruth?.second,
                    onSelectAudio = onSelectAudio,
                    modifier = Modifier.weight(1.35f),
                )
                DetailQualitySelector(
                    modifier = Modifier.weight(0.9f),
                    qualityOptions = qualityOptions,
                    lockedBands = lockedQualityBands,
                    selectedBand = selectedBand,
                    labelOverride = stableQualityPill,
                    onOpenQualitySheet = onOpenQualitySheet,
                    onLockedQualityBand = onLockedQualityBand,
                )
                detailSelectedSeason?.let { season ->
                    SeasonDropdown(
                        seasons = seasons,
                        selectedSeason = season.number,
                        onSelectSeason = onSelectEpisodeRowSeason,
                        compact = true,
                        modifier = Modifier.weight(0.9f),
                    )
                    // No episode dropdown: episode chips below own it.
                }
            }
        }

        // Episodes up, directly under the dropdowns: 56x44 number
        // boxes, gap 8dp, selected box clear, crown on a premium
        // locked episode. Tapping a box selects it; Play Now plays
        // the selection. No duplicate episode rows below.
        if (isSeries && !post.isFutureDated) {
            // Admin-door premium title crowns every episode chip,
            // and lock paint fails closed while entitlement is
            // unknown — same truth as the tap guards above.
            val premiumAccessLockedForChips = !premiumIsVip &&
                !design.premiumForAll && post.isPremiumTitleAccess
            val selectedSeason = detailSelectedSeason
            if (selectedSeason != null) {
                if (selectedSeason.episodes.isEmpty()) {
                    selectedSeason.packedPrints.maxByOrNull { it.rankKey }?.let { packPrint ->
                        item(key = "detail-season-pack", contentType = "season-pack") {
                            Box(pageSides) {
                                SeasonPackRow(
                                    season = selectedSeason,
                                    // Future gate: pack doors obey
                                    // the same Coming-soon lock.
                                    onPlay = { if (playEnabled) onPlayPack(packPrint) },
                                    onKeep = { if (downloadEnabled) onDownloadPack(packPrint) },
                                )
                            }
                        }
                    }
                } else {
                    item(key = "detail-episodes", contentType = "detail-episodes") {
                        Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                            EpisodeQuickChips(
                                episodes = seasonEpisodeNumbers,
                                // Tablet/foldable: chips sit in the
                                // same centred readable column as the
                                // rest of the Detail body (pageSides);
                                // phone value is the shipped 12dp
                                // gutter, so phone portrait is
                                // unchanged.
                                sidePadding = detailEpisodeChipsSidePaddingDp(
                                    detailScreenWidthDp,
                                ).dp,
                                nextEpisode = selectedEpisode,
                                onPlayEpisode = { episode ->
                                    val tappedTarget = selectedSeason.number to episode
                                    // Already on its way: this exact
                                    // episode is resolving (switch tap
                                    // or Play Now on the selection).
                                    // Re-tapping it only cancels a
                                    // queued different episode; it
                                    // never queues its own restart.
                                    val alreadyOnItsWay = playStarting &&
                                        pendingEpisodeSwitch != tappedTarget &&
                                        (episodeSwitchInFlight == tappedTarget ||
                                            (selectedEpisode == episode &&
                                                detailSelectedSeason?.number ==
                                                selectedSeason.number))
                                    selectedEpisodeState = episode
                                    if (alreadyOnItsWay) {
                                        pendingEpisodeSwitch = null
                                    } else {
                                    val tappedLocked = premiumAccessLockedForChips ||
                                        PremiumLockPolicy.episodeLocked(
                                        design.premiumEnabled,
                                        premiumIsVip,
                                        design.premiumForAll,
                                        design.premiumRules(),
                                        post.id,
                                        selectedSeason.number,
                                        episode,
                                    )
                                    when (detailEpisodeTapAction(
                                        playerStarted = playerStarted,
                                        playingSeason = playingSeasonEpisode?.first ?: 0,
                                        playingEpisode = playingSeasonEpisode?.second ?: 0,
                                        tappedSeason = selectedSeason.number,
                                        tappedEpisode = episode,
                                        playStarting = playStarting,
                                        playEnabled = playEnabled,
                                    )) {
                                        DetailEpisodeTapAction.SELECT_ONLY ->
                                            pendingEpisodeSwitch = null
                                        DetailEpisodeTapAction.SWITCH_PLAYER_NOW -> {
                                            pendingEpisodeSwitch = null
                                            episodeSwitchInFlight = tappedTarget
                                            onPlayEpisode(selectedSeason.number, episode)
                                            if (!tappedLocked) {
                                                // Show the change: hero
                                                // player back in view.
                                                val heroIndex =
                                                    if (reloadError != null) 1 else 0
                                                detailScope.launch {
                                                    detailListState.scrollToItem(heroIndex, 0)
                                                }
                                            }
                                        }
                                        DetailEpisodeTapAction.QUEUE_SWITCH -> {
                                            pendingEpisodeSwitch =
                                                selectedSeason.number to episode
                                            if (!tappedLocked) {
                                                val heroIndex =
                                                    if (reloadError != null) 1 else 0
                                                detailScope.launch {
                                                    detailListState.scrollToItem(heroIndex, 0)
                                                }
                                            }
                                        }
                                    }
                                    }
                                },
                                showHeader = false,
                                seasonNumber = selectedSeason.number,
                                episodeTitles = selectedSeason.episodes
                                    .mapNotNull { ep ->
                                        detailSelectedEpisodeTitleLine(ep)
                                            ?.let { ep.numberWithinSeason to it }
                                    }.toMap(),
                                lockedEpisodes = seasonEpisodeNumbers.filter { episode ->
                                    premiumAccessLockedForChips ||
                                    PremiumLockPolicy.episodeLocked(
                                        design.premiumEnabled,
                                        premiumIsVip,
                                        design.premiumForAll,
                                        design.premiumRules(),
                                        post.id,
                                        selectedSeason.number,
                                        episode,
                                    )
                                }.toSet(),
                            )
                            // APK4740: boxes alone read bare 01-08.
                            // The selected episode's clean title
                            // sits under the boxes (one line,
                            // minimum text); no proven title, no
                            // invented line.
                            detailSelectedEpisodeTitleLine(
                                detailEpisodeGroup,
                            )?.let { episodeTitle ->
                                Text(
                                    text = episodeTitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = brandSp(13),
                                        lineHeight = brandSp(18),
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = pageSides,
                                )
                            }
                            // Team14: episode overview/runtime/air-date were
                            // parsed into EpisodeGroup but painted only in
                            // dead EpisodeListRow (no call site) — the live
                            // chips UI never showed them. Paint the selected
                            // episode's real meta + overview here; absent
                            // data paints nothing invented.
                            detailEpisodeGroup?.let { ep ->
                                episodeMetaLine(ep)?.let { meta ->
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        modifier = pageSides,
                                    )
                                }
                                ep.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                                    Text(
                                        text = overview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = pageSides,
                                    )
                                }
                            }
                            selectedSeason.missingEpisodesNote?.let { note ->
                                Text(
                                    text = note,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = brandSp(12), lineHeight = brandSp(16),
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = pageSides,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Storyline, compact: section head + More, two lines only.
        // The full story and every detail live in the More sheet.
        // Top padding + the list gap = the 20dp section gap.
        if (synopsis != null) {
            item(
                key = detailStorylineItemKey(post.id, post.workRef),
                contentType = "detail-synopsis",
            ) {
                Column(
                    modifier = pageSides.padding(top = RaddTokens.Space.Md),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Storyline",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        Text(
                            text = "More \u203a",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .heightIn(min = 44.dp) // token-exempt: v8 More tap row
                                .clickable(role = Role.Button) { showMoreSheet = true }
                                .semantics { contentDescription = "More details" }
                                .padding(
                                    start = RaddTokens.Space.Md,
                                    top = RaddTokens.Space.Md,
                                    bottom = RaddTokens.Space.Md,
                                ),
                        )
                    }
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14), lineHeight = brandSp(20),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Starring: ONE line on the main page. Cast cards live
        // only inside the More sheet (v8); tapping this line, or
        // Storyline More, opens that sheet.
        if (people.isNotEmpty()) {
            item(key = "detail-starring", contentType = "detail-starring") {
                Row(
                    modifier = pageSides
                        .fillMaxWidth()
                        .then(
                            if (synopsis == null) {
                                Modifier.padding(top = RaddTokens.Space.Md)
                            } else {
                                Modifier
                            },
                        )
                        .heightIn(min = 44.dp) // token-exempt: v8 Starring tap row
                        .clickable(role = Role.Button) { showMoreSheet = true }
                        .semantics {
                            contentDescription =
                                "Starring ${people.take(2).joinToString(", ")}. More details"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Cast faces on the main page too (movie cast
                    // was text-only, APK4740/4753): top-3 circular
                    // faces, top-anchored crop, initials when a
                    // face photo is not proven. Paint only — the
                    // row tap still opens More with every card.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clearAndSetSemantics { },
                    ) {
                        detailStarringFaceNames(people).forEach { actor ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp) // token-exempt: Starring face circle
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                val photo = castPhotoUrl(peoplePhotos[actor])
                                if (photo != null) {
                                    CatalogImage(
                                        url = photo,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        surface = ImageSurface.DetailPoster,
                                        fallbackLabel = null,
                                        loadingContent = { DetailCastInitials(actor, small = true) },
                                        errorContent = { DetailCastInitials(actor, small = true) },
                                    )
                                } else {
                                    DetailCastInitials(actor, small = true)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Text(
                        text = detailStarringLine(people),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14), lineHeight = brandSp(20),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Text(
                        text = "More \u203a",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14), lineHeight = brandSp(20),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }

        // No synopsis and no cast: the More sheet (Details,
        // Trailer, quality) still needs a door — without this
        // row it was unreachable on exactly the thin titles.
        if (synopsis == null && people.isEmpty()) {
            item(key = "detail-more-door", contentType = "detail-more-door") {
                Row(
                    modifier = pageSides
                        .fillMaxWidth()
                        .padding(top = RaddTokens.Space.Md)
                        .heightIn(min = 44.dp) // token-exempt: v8 More tap row
                        .clickable(role = Role.Button) { showMoreSheet = true }
                        .semantics { contentDescription = "More details" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "More \u203a",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14), lineHeight = brandSp(20),
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }

        // P1-9 (Nov 2026): the similar rail's reserved height. While the
        // rail loads, a fixed-height skeleton stands in its place — the
        // real header (a section name, not data) over PosterRailSkeleton,
        // the same shape the real rail fills in with, so nothing below
        // the fold reflows when the titles land. The skeleton is the
        // rail's own height: the header plus one rail of poster cells,
        // the same geometry the loaded rail paints. Only while the rail
        // is empty AND still loading: a finished load with no titles
        // shows no rail at all, never a standing skeleton.
        if (false && similarLoading && similarTitles.isEmpty()) { // UI Lane B: no empty placeholder boxes; rail appears when posters ready
            item(key = "detail-similar", contentType = "similar-loading") {
                Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs)) {
                    SectionHeader(title = "More Like This", modifier = pageSides.padding(top = RaddTokens.Space.Md), titleStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                    PosterRailSkeleton()
                }
            }
        }

        // Diagnostics overhaul (2026-11-29): a finished rail load that
        // failed says so instead of silently showing no rail — the
        // /api/v1/related failure the retest caught (no response in
        // 8579ms) used to vanish here. A genuinely empty page still
        // shows nothing: only a failure gets the line and the retry.
        // DT-4 (Dec 2026): the line is plain words only — the cause
        // stays in state for diagnostics, never on screen: apiFailureCause
        // can carry a raw timing ("slow — took 8579ms"), an HTTP code
        // ("(HTTP 404)") or an exception class name, and none of those
        // is anything the viewer can act on. The retry below is the
        // action; the sentence is the news.
        if (design.featureShown("more_like_this") && !similarLoading && similarTitles.isEmpty() && similarLoadCause != null) {
            item(key = "detail-similar", contentType = "similar-failed") {
                Column(
                    modifier = pageSides,
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    SectionHeader(title = "More Like This", titleStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text = "Couldn't load.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = onRetrySimilar,
                        modifier = Modifier.heightIn(min = 48.dp) // token-exempt: touch-target floor literal pinned by DetailTouchTargetTest,
                    ) {
                        Text(stringResource(R.string.detail_try_again))
                    }
                }
            }
        }

        if (design.adPlacementVisible(AdPlacements.DETAIL_RELATED, adViewer)) {
            item(key = "detail-related-ad", contentType = "panel-ad") {
                PanelAdCard(AdPlacements.DETAIL_RELATED, adViewer, modifier = pageSides)
            }
        }

        if (design.featureShown("more_like_this") && similarTitles.isNotEmpty()) {
            item(key = "detail-similar", contentType = "similar-titles") {
                // P1-9 (Nov 2026): the rail staggers in — the My List
                // entered-ids pattern, one card at a time (index × 40ms,
                // capped at 400ms), settled in inspection mode so a
                // golden pins the finished rail. The header stays
                // outside the animation: it is the anchor the dead end
                // scrolls to and the tests swipe to, so it is always in
                // the semantics tree. Two earlier entrances failed here
                // and are NOT revived: DetailEntrance hid the header
                // until its delay elapsed (Android 45538692963), and a
                // graphicsLayer spring was captured mid-flight by
                // Paparazzi, vanishing the rail from all 7 Detail
                // goldens (records 199 + 205).
                Column(
                    modifier = Modifier
                        .bringIntoViewRequester(similarBringIntoView)
                        .then(pageSides)
                        .padding(top = RaddTokens.Space.Md),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                ) {
                    SectionHeader(title = "More Like This", titleStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                    // v8: 3-column poster grid up, gap 10dp; at 16dp
                    // sides each poster is about 31% of the width.
                    // grid (same gridStyle card as Search/Browse), not a
                    // side-scrolling rail the viewer must hunt through.
                    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Component.DetailQualityCardGap)) {
                        // Phone 3 columns (shipped); wider windows add
                        // columns + rows so posters stay poster-sized.
                        val moreLikeColumns = ResponsiveLayout.posterColumns(
                            ResponsiveLayout.readableContentWidthDp(detailScreenWidthDp),
                        )
                        moreLikeGridRows(
                            similarTitles,
                            columns = moreLikeColumns,
                            maxItems = moreLikeColumns * 4,
                        ).forEach { rowTitles ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Component.DetailQualityCardGap),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                rowTitles.forEach { similar ->
                                    PosterCard(
                                        post = similar,
                                        onClick = { onPostClick(similar) },
                                        modifier = Modifier.weight(1f),
                                        titleMaxLines = 2,
                                        showLanguageBadge = true,
                                        gridStyle = true,
                                    )
                                }
                                repeat(moreLikeColumns - rowTitles.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Panel ad (OFF by default) and the utility actions sit
        // below More Like This, never pushing it down the page.
        // Save is not repeated here: it rides the actions row.
        if (design.adPlacementVisible(AdPlacements.DETAIL, adViewer)) {
            item(key = "detail-ad", contentType = "detail-ad") {
                PanelAdCard(AdPlacements.DETAIL, adViewer, modifier = pageSides)
            }
        }
        item(key = "detail-footer-actions", contentType = "detail-footer-actions") {
            val shareContext = androidx.compose.ui.platform.LocalContext.current
            DetailFooterActions(
                // Extra bottom clearance: Report/Follow must
                // scroll fully clear of the bottom nav, never
                // sit half-cut under it at the list end.
                modifier = pageSides.padding(bottom = 144.dp), // token-exempt: Share/Report clear nav+gesture
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                isSeries = isSeries,
                isFollowed = isFollowed,
                onToggleFollow = onToggleFollow,
                onReport = onReport,
                onShare = { shareTitle(shareContext, post.displayTitle, post.id.toLong()) },
                showRestart = showRestart,
                onRestart = onRestart,
                onOpenSeason = if (isSeries) {
                    { detailSelectedSeason?.let { onOpenSeason(it.number) } }
                } else null,
            )
        }
    }
    if (showMoreSheet) {
        DetailMoreSheet(
            post = post,
            synopsis = synopsis,
            people = people,
            peopleRoles = peopleRoles,
            peoplePhotos = peoplePhotos,
            directors = directors.map { it.name },
            languageLabels = detailChips.map { it.label },
            realAudioLabel = realAudioLabel,
            realQualityLabel = realQualityLabel,
            qualityOptions = qualityOptions,
            selectedBand = selectedBand,
            downloadLabel = downloadLabel,
            isSeries = isSeries,
            seasonCount = seasons.map { it.number }.distinct().size,
            episodeCount = seasons.sumOf { it.episodes.size },
            selectedSeason = detailSelectedSeason?.number,
            selectedEpisode = selectedEpisode,
            playEnabled = playEnabled,
            onPlaySelected = {
                showMoreSheet = false
                playSelected()
            },
            onActorClick = { actor ->
                showMoreSheet = false
                onActorClick(actor)
            },
            onGenreClick = { genre ->
                showMoreSheet = false
                onGenreClick(genre)
            },
            matchPercent = matchPercent,
            onDismiss = { showMoreSheet = false },
        )
    }
}

/**
 * Detail More sheet (v8 exact copy): poster + title + meta,
 * Trailer (its only door; Save rides the actions row, never
 * repeated here), full Storyline, Details rows (director,
 * country, language, subtitles, quality, download — only facts
 * the title actually carries, never invented), Starring cast
 * CARDS (photo top 64dp, actor name, character in jade; tap
 * opens that actor's titles through the existing actor door),
 * then Play the selected episode / Play Now. Cast cards live
 * only here; the main page keeps one Starring line.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailMoreSheet(
    post: PostDetail,
    synopsis: String?,
    people: List<String>,
    peopleRoles: Map<String, String?>,
    peoplePhotos: Map<String, String?>,
    directors: List<String>,
    languageLabels: List<String>,
    qualityOptions: List<QualityOption>,
    selectedBand: String?,
    downloadLabel: String,
    isSeries: Boolean,
    seasonCount: Int,
    episodeCount: Int,
    selectedSeason: Int?,
    selectedEpisode: Int?,
    playEnabled: Boolean,
    onPlaySelected: () -> Unit,
    onActorClick: (String) -> Unit,
    onGenreClick: (String) -> Unit,
    matchPercent: Int?,
    /** Minted/player-track truth only; null = unknown (Original/Auto). */
    realAudioLabel: String? = null,
    /** Minted/player-track truth only; null = unknown (Original/Auto). */
    realQualityLabel: String? = null,
    onDismiss: () -> Unit,
) {
    var showTrailer by remember(post.id, post.trailerUrl) {
        mutableStateOf(false)
    }
    var selectedCast by remember(post.id) { mutableStateOf<String?>(null) }
    val playableBands = qualityOptions
        .filter { it.winnerHandlePlayable }
        .map { upgradeBandShortName(it.band) }
        .distinct()
    val downloadFact = downloadLabel
        .removePrefix("Download")
        .trim()
        .removePrefix("\u00b7")
        .trim()
        .takeIf { it.isNotBlank() && !it.startsWith("Preparing") }
        ?: listOfNotNull(
            selectedBand?.takeIf { it != LadderForScope.AUTO }
                ?.let { upgradeBandShortName(it) } ?: realQualityLabel
                ?: DETAIL_UNKNOWN_QUALITY_LABEL,
            // Size only for the selected band itself; Auto names
            // no band, so it names no size either.
            qualityOptions.firstOrNull {
                selectedBand != null && it.band == selectedBand
            }?.honestPerBandSizeBytes?.let { formatMiB(it) },
        ).joinToString(" \u00b7 ")
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        ),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        // Bottom Play stays pinned above the system nav while
        // the sheet body scrolls — it used to scroll away /
        // sit half-cut under the nav on first open.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = RaddTokens.Space.Lg),
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RaddTokens.Space.Gutter)
                .padding(bottom = RaddTokens.Space.Md),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step20),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(44.dp), // token-exempt: v8 sheet close
                ) {
                    Icon(
                        painterResource(R.drawable.ic_action_close),
                        contentDescription = "Close more details",
                        modifier = Modifier.size(RaddTokens.Icon.Lg),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                    modifier = Modifier.padding(end = RaddTokens.Space.Step48),
                ) {
                    Box(
                        modifier = Modifier
                            .width(75.dp) // token-exempt: More sheet mockup poster
                            .aspectRatio(CardGeometry.POSTER_ASPECT)
                            .clip(RaddTokens.Shape.Poster)
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        val poster = detailPosterCandidates(post).firstOrNull()
                        if (poster != null) {
                            CatalogImage(
                                url = poster,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                surface = ImageSurface.DetailPoster,
                                fallbackLabel = null,
                                loadingContent = {
                                    DetailHeroPosterPlaceholder(post)
                                },
                                errorContent = {
                                    DetailHeroPosterPlaceholder(post)
                                },
                            )
                        } else {
                            DetailHeroPosterPlaceholder(post)
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = detailDisplayTitle(post),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = detailV6MetaLine(
                            yearLabel = detailSeasonYearOrDateLabel(post, selectedSeason),
                            genre = detailGenreChips(post.genreList).firstOrNull()
                                ?: post.genreList.firstOrNull(),
                            rating = post.displayRatingOrNull,
                        )
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = brandSp(13), lineHeight = brandSp(18),
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val scopeLine = if (isSeries) {
                            listOfNotNull(
                                seasonCount.takeIf { it > 0 }?.let {
                                    "$it ${if (it == 1) "Season" else "Seasons"}"
                                },
                                episodeCount.takeIf { it > 0 }?.let {
                                    "$it ${if (it == 1) "Episode" else "Episodes"}"
                                },
                            ).joinToString(" \u00b7 ")
                        } else {
                            formatRuntimeMinutes(post.runtimeMinutes).orEmpty()
                        }
                        if (scopeLine.isNotBlank()) {
                            Text(
                                text = scopeLine,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = brandSp(13), lineHeight = brandSp(18),
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        val languageLine = realAudioLabel
                            ?.let { "$it audio" }.orEmpty()
                        if (languageLine.isNotBlank()) {
                            Text(
                                text = languageLine,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = brandSp(13), lineHeight = brandSp(18),
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isSeries) {
                            formatRuntimeMinutes(post.runtimeMinutes)?.let { runtime ->
                                Text(
                                    text = "$runtime/episode",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = brandSp(13), lineHeight = brandSp(18),
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (!post.trailerUrl.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                            modifier = Modifier.padding(top = RaddTokens.Space.Sm),
                        ) {
                                OutlinedButton(
                                    onClick = { showTrailer = !showTrailer },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp), // token-exempt: v8 button height
                                    shape = CircleShape,
                                    border = androidx.compose.foundation.BorderStroke(
                                        RaddTokens.Border.Hairline,
                                        MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    contentPadding = PaddingValues(
                                        horizontal = RaddTokens.Space.Sm,
                                    ),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_player_play_filled),
                                        contentDescription = null,
                                        modifier = Modifier.size(RaddTokens.Icon.Lg),
                                    )
                                    Spacer(Modifier.width(RaddTokens.Space.Xxs))
                                    Text(if (showTrailer) "Hide trailer" else "Trailer", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            if (showTrailer && !post.trailerUrl.isNullOrBlank()) {
                TrailerHeroSurface(
                    trailerUrl = post.trailerUrl,
                    posterUrl = post.posterUrl,
                    title = detailDisplayTitle(post),
                    autoplay = true,
                    muted = false,
                    showChrome = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(CardGeometry.WIDE_ART_ASPECT)
                        .clip(RaddTokens.Shape.Input),
                    fallback = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(CardGeometry.WIDE_ART_ASPECT)
                                .background(MaterialTheme.colorScheme.surfaceContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Trailer not available",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = brandSp(14), lineHeight = brandSp(20),
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            }
            if (synopsis != null) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    Text(
                        text = "Storyline",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14), lineHeight = brandSp(20),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Text(
                    text = "Details",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val detailRows = listOfNotNull(
                    directors.takeIf { it.isNotEmpty() }?.let {
                        "Director" to it.joinToString(", ")
                    },
                    post.country?.takeIf { it.isNotBlank() }?.let {
                        "Country" to it
                    },
                    "Audio" to if (realAudioLabel == null) {
                        DETAIL_UNKNOWN_AUDIO_LABEL
                    } else {
                        languageLabels.joinToString(", ").ifBlank { realAudioLabel }
                    },
                    // Subtitles row always present (mockup): proven
                    // subtitle languages, else None — audio above is
                    // never None, subtitles are the None case.
                    "Subtitles" to if (realAudioLabel == null && realQualityLabel == null) {
                        DETAIL_TRACK_LOADING_LABEL
                    } else {
                        detailMoreSheetSubtitles(qualityOptions)
                    },
                    "Quality" to if (realQualityLabel == null) {
                        DETAIL_UNKNOWN_QUALITY_LABEL
                    } else {
                        playableBands.joinToString(", ").ifBlank { realQualityLabel }
                    },
                    "Download" to downloadFact,
                    matchPercent?.let { "Match" to "$it% Match" },
                )
                detailRows.forEach { (label, value) ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 96.dp, max = 144.dp), // token-exempt: v8 details label column, grows at large font
                            maxLines = 2,
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val genres = detailGenreChips(post.genreList)
                if (genres.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                    ) {
                        genres.forEach { genre ->
                            CapabilityChip(
                                genre,
                                modifier = Modifier
                                    .heightIn(min = 44.dp) // token-exempt: v8 chip height
                                    .clickable(role = Role.Button) {
                                        onGenreClick(genre)
                                    }
                                    .semantics {
                                        contentDescription = "More $genre titles"
                                    },
                            )
                        }
                    }
                }
            }
            if (people.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                ) {
                    Text(
                        text = "Starring",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val peopleColumns = ResponsiveLayout.peopleColumns(
                        ResponsiveLayout.readableContentWidthDp(
                            LocalConfiguration.current.screenWidthDp,
                        ),
                    )
                    people.chunked(peopleColumns).forEach { rowPeople ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                RaddTokens.Component.DetailQualityCardGap,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            rowPeople.forEach { actor ->
                                DetailCastCard(
                                    actor = actor,
                                    character = peopleRoles[actor],
                                    photoUrl = castPhotoUrl(peoplePhotos[actor]),
                                    onClick = { selectedCast = actor },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(peopleColumns - rowPeople.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        FilledTonalButton(
            onClick = onPlaySelected,
            enabled = playEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RaddTokens.Space.Gutter)
                .padding(top = RaddTokens.Space.Sm)
                .heightIn(min = 44.dp), // token-exempt: v8 button height
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            Icon(
                painterResource(R.drawable.ic_player_play_filled),
                contentDescription = null,
                modifier = Modifier.size(RaddTokens.Icon.Lg),
            )
            Spacer(Modifier.width(RaddTokens.Space.Sm))
            Text(
                text = if (isSeries && selectedSeason != null &&
                    selectedEpisode != null
                ) {
                    "Play Season $selectedSeason Episode $selectedEpisode"
                } else {
                    "Play"
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        }
    }
    // Cast tap sheet (mockup): role in this title + Watch titles door.
    selectedCast?.let { actor ->
        ModalBottomSheet(
            onDismissRequest = { selectedCast = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = RaddTokens.Space.Gutter)
                    .padding(bottom = RaddTokens.Space.Lg),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
                    Box(
                        modifier = Modifier.width(75.dp) // token-exempt: cast sheet photo
                            .aspectRatio(CardGeometry.CAST_SHEET_PHOTO_ASPECT)
                            .clip(RaddTokens.Shape.Poster)
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        val photo = castPhotoUrl(peoplePhotos[actor])
                        if (photo != null) {
                            CatalogImage(
                                url = photo, contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                surface = ImageSurface.DetailPoster,
                                fallbackLabel = null,
                                loadingContent = { DetailCastInitials(actor) },
                                errorContent = { DetailCastInitials(actor) },
                            )
                        } else {
                            DetailCastInitials(actor)
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs)) {
                        Text(actor, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        peopleRoles[actor]?.takeIf { it.isNotBlank() }?.let { role ->
                            Text(
                                "$role in ${detailDisplayTitle(post)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = { selectedCast = null; onActorClick(actor) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), // token-exempt: v8 button height
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(painterResource(R.drawable.ic_player_play_filled), contentDescription = null, modifier = Modifier.size(RaddTokens.Icon.Lg))
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Text("Watch titles", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

/** More-sheet cast face aspect: ~104 wide x 124 tall, face not cropped. */
internal const val DETAIL_CAST_FACE_ASPECT: Float = 104f / 124f

/** Cast card, More sheet only: photo top, name, character in jade. */
@Composable
private fun DetailCastCard(
    actor: String,
    character: String?,
    photoUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)) // token-exempt: cast card radius
            .background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = actor +
                    (character?.takeIf { it.isNotBlank() }
                        ?.let { ", $it" } ?: "") +
                    ". View titles"
            },
    ) {
        // Face fills the card width (~104x124dp in the
        // 3-across More grid), top-anchored so heads are
        // never cropped. The old 56dp centred photo read
        // as a thumbnail, not a cast face (APK4753).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DETAIL_CAST_FACE_ASPECT)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (photoUrl != null) {
                CatalogImage(
                    url = photoUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    surface = ImageSurface.DetailPoster,
                    fallbackLabel = null,
                    loadingContent = { DetailCastInitials(actor) },
                    errorContent = { DetailCastInitials(actor) },
                )
            } else {
                DetailCastInitials(actor)
            }
        }
        Column(
            modifier = Modifier.padding(
                horizontal = RaddTokens.Space.Sm,
                vertical = RaddTokens.Space.Sm,
            ),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro),
        ) {
            Text(
                text = actor,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = brandSp(13), lineHeight = brandSp(18),
                ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                // Name wraps whole (APK4740); ellipsis only
                // past three lines so one long name cannot
                // stretch the whole cast row.
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            character?.takeIf { it.isNotBlank() }?.let { role ->
                Text(
                    text = role,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = brandSp(12), lineHeight = brandSp(16),
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DetailCastInitials(actor: String, small: Boolean = false) {
    val initials = actor.split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
    Text(
        text = initials.ifBlank { "?" },
        style = if (small) {
            MaterialTheme.typography.titleSmall
        } else {
            MaterialTheme.typography.titleLarge
        },
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics { },
    )
}

/**
 * Round-6 motion (Nov 2026): the hero's shared-element modifier —
 * the destination half of the "poster-<workId>" transition. It is
 * [Modifier] (a no-op) whenever the key or either scope is missing,
 * so the hero renders exactly as before until the infra's
 * SharedTransitionLayout hands the screen its scopes. Both
 * rememberSharedContentState and sharedElement are members of the
 * SharedTransitionScope (not top-level imports) — the state is
 * created on the scope, and sharedElement takes it as
 * sharedContentState. The remember call lives inside the guard, so
 * no shared-content state is created while the transition is dormant.
 */
@Composable
private fun heroSharedElementModifier(
    key: String?,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
): Modifier {
    if (key == null || sharedTransitionScope == null || animatedVisibilityScope == null) {
        return Modifier
    }
    return with(sharedTransitionScope) {
        Modifier.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedVisibilityScope,
        )
    }
}

/** v8 episode box label: 01, 02, ... 12, 100. */
internal fun episodeChipLabel(episode: Int): String =
    episode.toString().padStart(2, '0')

/**
 * Selected-episode title line under the number boxes:
 * "Episode N \u00b7 Title" only when a clean title is proven
 * (same junk guard as the episode row), else null — the boxes
 * never wear a filename and no line is invented. Pure.
 */
internal fun detailSelectedEpisodeTitleLine(episode: EpisodeGroup?): String? {
    episode ?: return null
    return episodeRowTitle(episode).takeIf { it.contains(" \u00b7 ") }
}

/**
 * Which episode the boxes paint selected. An explicit tap in this
 * season wins; otherwise the next unwatched episode of this
 * season; otherwise the first episode. Null only with no
 * episodes. Pure.
 */
internal fun detailSelectedEpisode(
    explicit: Int?,
    episodeNumbers: List<Int>,
    nextEpisode: Int?,
): Int? {
    val numbers = episodeChipNumbers(episodeNumbers)
    return explicit?.takeIf { it in numbers }
        ?: nextEpisode?.takeIf { it in numbers }
        ?: numbers.firstOrNull()
}

/**
 * Selector follows the player (30 Dec 2026): when the playing
 * episode CHANGES inside the player (auto-next, playlist tap,
 * next-episode across a season), the Detail season dropdown +
 * episode boxes must name that episode — returning to portrait
 * showed the old pick while the new episode played. Only a
 * change syncs: a chip tap while the old episode still plays
 * is the viewer's newer intent and is never reverted by the
 * still-playing episode. Unknown identity (0/0, movie) and an
 * episode the guide does not list never move the selector.
 * Pure.
 */
internal fun detailSelectorSyncTarget(
    previousPlaying: Pair<Int, Int>?,
    playing: Pair<Int, Int>?,
    playerStarted: Boolean,
    seasonEpisodes: Map<Int, List<Int>>,
): Pair<Int, Int>? {
    if (!playerStarted) return null
    val target = playing ?: return null
    if (target == previousPlaying) return null
    if (target.first <= 0 || target.second <= 0) return null
    val numbers = seasonEpisodes[target.first] ?: return null
    if (numbers.isNotEmpty() && target.second !in numbers) return null
    return target
}

/**
 * What an episode-box tap does. Pure.
 *
 * Poster state (nothing in the player, no Play resolve running):
 * tap plays that episode directly (owner locked rule). Player already
 * open on a different episode: switch the player to the tapped
 * episode at once (owner 27 Dec, E3/E4 while E1 plays). Tapping
 * the episode already in the player never restarts it. A tap made
 * while a Play resolve is in flight queues as the latest intent,
 * because the ViewModel guard drops a second resolve outright.
 * Unknown playing identity (0/0) with the player open still
 * switches: the explicit tap outranks a missing label.
 */
/** Explicit episode pick owns Download identity; no pick = primary. Pure. */
internal fun detailDownloadTarget(
    isSeries: Boolean,
    season: Int?,
    explicitEpisode: Int?,
): Pair<Int, Int>? =
    if (isSeries && season != null && explicitEpisode != null) {
        season to explicitEpisode
    } else {
        null
    }

internal enum class DetailEpisodeTapAction {
    SELECT_ONLY, SWITCH_PLAYER_NOW, QUEUE_SWITCH,
}

internal fun detailEpisodeTapAction(
    playerStarted: Boolean,
    playingSeason: Int,
    playingEpisode: Int,
    tappedSeason: Int,
    tappedEpisode: Int,
    playStarting: Boolean,
    playEnabled: Boolean,
): DetailEpisodeTapAction {
    if (!playEnabled) return DetailEpisodeTapAction.SELECT_ONLY
    if (playerStarted && playingSeason == tappedSeason &&
        playingEpisode == tappedEpisode
    ) {
        return DetailEpisodeTapAction.SELECT_ONLY
    }
    if (playStarting) return DetailEpisodeTapAction.QUEUE_SWITCH
    return DetailEpisodeTapAction.SWITCH_PLAYER_NOW
}

/**
 * Next playable episode after (season, episode): same season
 * first, then later seasons in order. Episodes with no copy
 * (empty prints + no guide bands) are skipped, so Next never
 * lands on a dead episode. Null at the true end. Pure.
 */
internal fun nextDetailEpisodeTarget(
    seasons: List<SeasonGroup>,
    season: Int,
    episode: Int,
): Pair<Int, Int>? {
    fun playable(ep: EpisodeGroup) =
        ep.prints.isNotEmpty() || ep.guideBands.isNotEmpty() || ep.guideUnitId != null
    seasons.firstOrNull { it.number == season }
        ?.episodes
        ?.filter { it.numberWithinSeason > episode && playable(it) }
        ?.minByOrNull { it.numberWithinSeason }
        ?.let { return season to it.numberWithinSeason }
    seasons.filter { it.number > season }
        .sortedBy { it.number }
        .forEach { later ->
            later.episodes.filter { playable(it) }
                .minByOrNull { it.numberWithinSeason }
                ?.let { return later.number to it.numberWithinSeason }
        }
    return null
}

/** Main-page Starring line: first two billed names, one line. Pure. */
/** Starring face circles: the top-billed three, in billing order. Pure. */
internal fun detailStarringFaceNames(people: List<String>): List<String> =
    people.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(3)

internal fun detailStarringLine(people: List<String>): String =
    "Starring " + people.filter { it.isNotBlank() }.take(2).joinToString(", ")

/** v8 meta line: year, genre, rating — one line, nothing else. Pure. */
internal fun detailV6MetaLine(
    yearLabel: String?,
    genre: String?,
    rating: String?,
): String = listOfNotNull(
    yearLabel?.takeIf { it.isNotBlank() },
    genre?.takeIf { it.isNotBlank() },
    rating?.takeIf { it.isNotBlank() }?.let { "\u2605 $it" },
).distinct().joinToString(" \u00b7 ")

/** Chips actually painted: positive, unique, in episode order —
 *  a duplicated or out-of-order guide row can never paint two
 *  boxes for one episode or crash the LazyRow on a duplicate key. */
internal fun episodeChipNumbers(episodes: List<Int>): List<Int> =
    episodes.filter { it > 0 }.distinct().sorted()

/** Jade chip = next unwatched episode of the shown season, only. */
internal fun episodeChipSelected(episode: Int, nextEpisode: Int?): Boolean =
    nextEpisode != null && episode == nextEpisode

/** Storyline slot identity: one title's story, never the last
 *  title's expanded state or collapsed cut carried over. */
internal fun detailStorylineItemKey(postId: Int, workRef: String?): String =
    "detail-synopsis-$postId-${workRef.orEmpty()}"

/**
 * MovieBox benchmark (24 Dec 2026): horizontal episode number chips.
 * Dark glass pill, jade border + fill for the next episode, white bold
 * text — readable on any backdrop. Tap plays that episode directly.
 */
/** APK4634: cue only while more chips wait off the right edge. Pure. */
internal fun episodeChipsScrollCueVisible(episodeCount: Int, canScrollForward: Boolean): Boolean =
    episodeCount > 1 && canScrollForward

/** APK4634: first chip index so the next episode (08/09) is on screen
 * with one chip of context before it, never hidden past 01-07. Pure. */
internal fun episodeChipInitialIndex(episodes: List<Int>, nextEpisode: Int?): Int {
    val index = episodes.indexOf(nextEpisode)
    return if (index <= 0) 0 else (index - 1).coerceAtMost(episodes.lastIndex)
}

/** Side padding for the episode chip row: the Detail body's centred
 *  readable column. Phone (<600dp) returns the shipped 12dp gutter,
 *  so phone portrait is unchanged; tablet landscape 1280dp returns
 *  260dp, aligning the first chip with title/Download/Storyline
 *  instead of the screen edge (Limrun tablet t05, 31 Dec 2026). Pure. */
internal fun detailEpisodeChipsSidePaddingDp(screenWidthDp: Int): Int =
    ResponsiveLayout.readableSidePaddingDp(screenWidthDp)

@Composable
internal fun EpisodeQuickChips(
    episodes: List<Int>,
    nextEpisode: Int?,
    onPlayEpisode: (Int) -> Unit,
    /** Mockup Detail: number boxes only, no Episodes header. */
    showHeader: Boolean = true,
    /** Season these boxes belong to: a season switch resets the
     *  scroll even when both seasons number their episodes alike. */
    seasonNumber: Int = 0,
    /** Premium locked episodes: crown on the box, tap still selects. */
    lockedEpisodes: Set<Int> = emptySet(),
    /** Clean "Episode N \u00b7 Title" per episode, for the spoken name:
     *  the box paints the number, TalkBack hears the title too. */
    episodeTitles: Map<Int, String> = emptyMap(),
    /** Horizontal inset of the chip row (and its header): Detail
     *  passes its centred readable-column padding; the default is
     *  the shipped phone gutter. */
    sidePadding: Dp = RaddTokens.Space.Gutter,
) {
    // APK4634: Season 2 (9 eps) / Season 3 (8 eps) showed 01-07 with
    // no sign 08-09 existed. Header names the count, the next chip
    // starts in view, and a fade + "More" pill rides the right edge
    // while chips remain off-screen; tapping it pages forward.
    val chipEpisodes = episodeChipNumbers(episodes)
    val listState = remember(seasonNumber, chipEpisodes, nextEpisode) {
        LazyListState(
            firstVisibleItemIndex = episodeChipInitialIndex(chipEpisodes, nextEpisode),
        )
    }
    val canScrollForward by remember(listState) {
        derivedStateOf { listState.canScrollForward }
    }
    val cueVisible = episodeChipsScrollCueVisible(chipEpisodes.size, canScrollForward)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column {
        if (showHeader) Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = sidePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Episodes \u00b7 ${chipEpisodes.size}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            if (cueVisible) {
                Text(
                    text = "More \u203a",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) {
                            scope.launch {
                                val visible = listState.layoutInfo.visibleItemsInfo.size
                                val target = (listState.firstVisibleItemIndex + visible.coerceAtLeast(1))
                                    .coerceAtMost(chipEpisodes.lastIndex)
                                listState.animateScrollToItem(target)
                            }
                        }
                        .semantics { contentDescription = "Scroll to more episodes" }
                        .padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Md),
                )
            }
        }
        Box {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = sidePadding),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                itemsIndexed(chipEpisodes, key = { i, e -> "$i|ep-chip-$seasonNumber-$e" }) { _, ep ->
                    val selected = episodeChipSelected(ep, nextEpisode)
                    val locked = ep in lockedEpisodes
                    Box(
                        modifier = Modifier
                            // Design lock 25 Dec: episode box 52x44dp
                            // exact (min, so large font grows, never clips).
                            .widthIn(min = 52.dp).heightIn(min = 44.dp) // token-exempt: episode box 52x44
                            .clip(RaddTokens.Shape.Input)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .border(
                                width = RaddTokens.Border.Hairline,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                },
                                shape = RaddTokens.Shape.Input,
                            )
                            .clickable(role = Role.Button) { onPlayEpisode(ep) }
                            .semantics {
                                contentDescription =
                                    (episodeTitles[ep] ?: "Episode $ep") +
                                        (if (selected) ", selected" else "") +
                                        (if (locked) ", premium locked" else "")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = episodeChipLabel(ep),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.Black
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        if (locked) {
                            Text(
                                text = "\u265b",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = brandSp(11), lineHeight = brandSp(13),
                                ),
                                color = RaddMockupPremiumGold,
                                maxLines = 1,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = RaddTokens.Space.Xxs, top = RaddTokens.Space.Micro)
                                    .clearAndSetSemantics { },
                            )
                        }
                    }
                }
            }
            if (cueVisible) {
                // Right-edge fade: the last visible chip dissolves
                // into the page instead of hard-clipping, so the row
                // reads as scrollable at a glance.
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(
                            width = RaddTokens.Space.Step20 * 2,
                            height = 44.dp, // token-exempt: v8 episode box
                        )
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                ),
                            ),
                        )
                        // Detail hides the header, so the fade itself
                        // is the "more episodes" tap — never a dead
                        // overlay sitting on the last visible chip.
                        .clickable(role = Role.Button) {
                            scope.launch {
                                val visible = listState.layoutInfo.visibleItemsInfo.size
                                val target = (listState.firstVisibleItemIndex +
                                    visible.coerceAtLeast(1))
                                    .coerceAtMost(chipEpisodes.lastIndex)
                                listState.animateScrollToItem(target)
                            }
                        }
                        .semantics { contentDescription = "Scroll to more episodes" },
                )
            }
        }
    }
}

/**
 * Detail inline player (owner, 24 Dec 2026): Detail opens with a
 * visible horizontal 16:9 player at the top, like YouTube/MovieBox —
 * title, Download, season/episode boxes and language below it.
 * Opening Detail NEVER auto-navigates fullscreen: the prewarm mint
 * winner previews inline, muted, and only the Fullscreen button (or
 * the Play button below) enters the existing landscape player.
 * Tapping the video starts/pauses the inline copy only. While the
 * mint is still running, or when it fails, the same 16:9 surface
 * paints the trailer (panel permitting) or backdrop/poster art with
 * a Fullscreen button — never a blank or a surprise navigation.
 * Panel hero_mode=2 (poster header) is an explicit panel choice and
 * still renders the poster header.
 */
/** Future date words: proven ISO date (future allowed here), else future year. Pure. */
internal fun comingSoonDateLabel(post: PostDetail): String? {
    val parts = post.releaseDate?.trim()?.split("-").orEmpty()
    if (parts.size == 3) {
        val year = parts[0].toIntOrNull(); val month = parts[1].toIntOrNull(); val day = parts[2].toIntOrNull()
        if (year != null && month != null && day != null && year in 1900..2100 && month in 1..12 && day in 1..31) {
            val months = listOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec")
            val maxDay = when (month) {
                2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
                4, 6, 9, 11 -> 30
                else -> 31
            }
            if (day <= maxDay) return "$day ${months[month - 1]} $year"
        }
    }
    val year = post.seasonYear ?: post.year
    val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    return year?.takeIf { it > currentYear }?.toString()
}

/**
 * Future paint: visible Coming soon + date in jade, Save stays.
 * No grey Play, no grey Download, no fake player chrome.
 */
@Composable
private fun ComingSoonBanner(
    post: PostDetail,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), RaddTokens.Shape.Card)
            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm)
            .testTag("detail-coming-soon"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Coming soon",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            comingSoonDateLabel(post)?.let { date ->
                Text(
                    text = date,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
        if (onToggleFavorite != null) {
            TextButton(
                onClick = onToggleFavorite,
                modifier = Modifier.heightIn(min = 48.dp) // token-exempt: touch-target floor literal pinned by DetailTouchTargetTest
                    .semantics { contentDescription = if (isFavorite) "Saved" else "Save" },
            ) {
                Text(if (isFavorite) "Saved" else "Save", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun DetailHeroSection(
    post: PostDetail,
    seasonIdentity: Int? = null,
    seasonCount: Int,
    seasonLabel: String? = null,
    includedPill: String?,
    /** The page's side padding — the title below pads itself with it; the player does not. */
    pageSides: Modifier,
    /** REA #2: the "97% Match" for this title, or null when no row scored it. */
    matchPercent: Int? = null,
    /** S2 (round 2): the picked quality band for the meta line, null when the title has no quality options. */
    quality: String? = null,
    onPlayPrimary: (() -> Unit)? = null,
    playEnabled: Boolean = false,
    /** Play/Next resolve in flight: instant jade Loading, taps off. */
    playLoading: Boolean = false,
    /** Round-6 motion: the shared-element key + scopes for the hero image. Null until the infra lands. */
    sharedElementKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    /** Prewarm winner copy for the inline preview; null = trailer/poster surface. */
    inlinePreview: DetailInlinePreview? = null,
    inlineAspect: com.raddstream.app.player.AspectMode = com.raddstream.app.player.AspectMode.FIT,
    /** Pause the preview (Play resolving / download moving). */
    inlinePaused: Boolean = false,
    /** Fullscreen carrying inline position/duration. */
    onFullscreenInline: (Long, Long) -> Unit = { _, _ -> },
    /** False when viewer picked a non-primary episode: hero Play
     *  must play that pick, never the primary inline copy. */
    inlineMatchesSelection: Boolean = true,
    onResolveInlineSelection: () -> Unit = {},
    /** Inline winner stalled after Play: mint the next recipe. */
    onInlineStalled: () -> Unit = {},
    onInlineLearnedDuration: (Int, Int?, Int?, Long) -> Unit = { _, _, _, _ -> },
    deadEndReason: String? = null,
    onTryAgain: () -> Unit = {},
    // Exact player layout (screenshot 26 Dec): top-right CC/settings/
    // share/dots, centre -10/play/+10/next, bottom time/seek/fullscreen.
    onShare: () -> Unit = {},
    onMore: () -> Unit = {},
    onOpenPlayerSettings: () -> Unit = {},
    onNextEpisode: (() -> Unit)? = null,
    inlineStartPositionMs: Long = 0L,
    inlineBankedDurationMs: Long = 0L,
    bankedSeasonNumber: Int? = null,
    bankedEpisodeNumber: Int? = null,
    posterStartPositionMs: Long? = null,
    selectedSeasonNumber: Int? = null,
    selectedEpisodeNumber: Int? = null,
    playerViewModel: PlayerViewModel? = null,
    /** True when a player exists OR will be created on Play (deferred). */
    playerAvailable: Boolean = playerViewModel != null,
    playerStarted: Boolean = false,
    playerExpanded: Boolean = false,
    playerStateHolder: androidx.compose.runtime.State<com.raddstream.app.player.PlayerUiState>? = null,
    playerContent: (@Composable (com.raddstream.app.player.PlayerUiState, Boolean) -> Unit)? = null,
    onExpandPlayer: () -> Unit = {},
    onPlayIntent: (Boolean, Int?, Int?) -> Unit = { _, _, _ -> },
    onHeroBack: () -> Unit = {},
) {
    val heroSharedElement = heroSharedElementModifier(
        key = sharedElementKey,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
    val design = com.raddstream.app.ui.theme.LocalAppDesign.current
    var showTrailer by remember(post.id, post.trailerUrl) { mutableStateOf(false) }
    // Panel feature_show_detail_inline OFF: poster hero + Play
    // (fullscreen) instead of the inline player. Missing = inline.
    if (!design.featureShown("detail_inline") ||
        (design.trailerEnabled && design.detailHeroMode == 2)
    ) {
        Box(pageSides.statusBarsPadding().padding(top = RaddTokens.Component.DetailPosterHeaderTopClearance)) {
            PosterHeader(
                post = post,
                seasonIdentity = seasonIdentity,
                seasonCount = seasonCount,
                seasonLabel = seasonLabel,
                includedPill = includedPill,
                matchPercent = matchPercent,
                quality = quality,
                sharedElementKey = sharedElementKey,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                onPlayPrimary = onPlayPrimary,
                playEnabled = playEnabled && !post.isFutureDated,
                playLoading = playLoading && !post.isFutureDated,
            )
        }
        return
    }
    val backdropCandidates = remember(post.backdropList, post.posterUrl) {
        detailBackdropCandidates(post)
    }
    var failedBackdrops by remember(post.id, backdropCandidates) {
        mutableStateOf<Set<String>>(emptySet())
    }
    val heroPlan = detailHeroArtPlan(post, failedBackdrops)
    val backdropUrl = heroPlan.backdropUrl
    val posterUrl = backdropUrl ?: post.posterUrl
    // The inline copy only previews a title Play itself may start:
    // a known-unplayable / panel-off title keeps the poster surface.
    val inline = inlinePreview?.takeIf { playEnabled && !post.isFutureDated }
    var inlineFailed by remember(post.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf(false) }
    // Owner 24 Dec: Detail opens poster, no auto-play. Owner 25 Dec:
    // horizontal play must work — the smaller player-look Play on
    // the poster starts THIS copy inline (16:9, unmuted, no cap);
    // fullscreen/rotate then transfers the same copy. While the
    // mint is still running (no inline copy yet) Play falls back
    // silently to the landscape player, exactly as before.
    // Keyed by title/episode only: a mint refresh changing the URL
    // must not un-start horizontal play (fullscreen kept playing).
    var inlineStarted by remember(post.id, selectedSeasonNumber, selectedEpisodeNumber) { mutableStateOf(false) }
    // Instant loader: tap paints jade spinner + Loading in the
    // same frame, before ViewModel resolve state lands. Double
    // tap off while loading; future titles never load/play.
    var tapLoading by remember(post.id, post.workRef) { mutableStateOf(false) }
    var pendingInlineStart by remember(post.id, post.workRef) { mutableStateOf(false) }
    var nextTapLoading by remember(post.id, post.workRef) { mutableStateOf(false) }
    val futureLocked = post.isFutureDated
    val heroPlayEnabled = playEnabled && !futureLocked
    val heroLoading = !futureLocked && (playLoading || tapLoading || nextTapLoading)
    var sawPlayLoading by remember(post.id, post.workRef) { mutableStateOf(false) }
    LaunchedEffect(playLoading, deadEndReason, inlineFailed) {
        // Fail/dead-end stops the loader; Retry shows instead.
        if (playLoading) {
            sawPlayLoading = true
        } else if (sawPlayLoading || deadEndReason != null || inlineFailed) {
            sawPlayLoading = false
            tapLoading = false
            nextTapLoading = false
        }
    }
    LaunchedEffect(inline, pendingInlineStart, inlineMatchesSelection) {
        if (pendingInlineStart && inline != null && inlineMatchesSelection) {
            pendingInlineStart = false
            inlineFailed = false
            inlineStarted = true
        }
    }
    LaunchedEffect(pendingInlineStart) {
        if (pendingInlineStart) {
            delay(30_000L)
            if (pendingInlineStart && !inlineStarted) {
                pendingInlineStart = false
                tapLoading = false
                inlineFailed = true
            }
        }
    }
    LaunchedEffect(tapLoading, nextTapLoading, playLoading, inlineStarted) {
        // Premium sheet / guard can stop a tap before resolve
        // starts: never leave a stuck spinner behind it.
        if ((tapLoading || nextTapLoading) && !playLoading && !inlineStarted &&
            !pendingInlineStart
        ) {
            delay(1_500L)
            if (!playLoading && !inlineStarted && !pendingInlineStart) {
                tapLoading = false
                nextTapLoading = false
            }
        }
    }
    // Selecting another episode stops the wrong inline copy at
    // once. Checker 5085 episode-no-autoplay: if the inline
    // player was already playing, the new pick must autoplay
    // inline once its copy resolves — returning to a dead
    // poster read as "episode does not play". Poster state
    // (never started) stays select-only, no autoplay on open.
    var inlineWasStarted by remember(post.id, post.workRef) { mutableStateOf(false) }
    LaunchedEffect(inlineStarted) {
        if (inlineStarted) inlineWasStarted = true
    }
    var lastInlineSelection by remember(post.id, post.workRef) {
        mutableStateOf(selectedSeasonNumber to selectedEpisodeNumber)
    }
    LaunchedEffect(selectedSeasonNumber, selectedEpisodeNumber) {
        val selection = selectedSeasonNumber to selectedEpisodeNumber
        if (selection != lastInlineSelection) {
            lastInlineSelection = selection
            if (inlineWasStarted && heroPlayEnabled) {
                pendingInlineStart = true
                tapLoading = true
                onResolveInlineSelection()
            }
        }
    }
    LaunchedEffect(inlineMatchesSelection) {
        if (!inlineMatchesSelection) inlineStarted = false
    }
    val showInline = detailInlineShowsPlayer(
        hasPreview = inline != null,
        inlineFailed = inlineFailed,
        playEnabled = heroPlayEnabled,
        userStarted = inlineStarted && inlineMatchesSelection,
    )
    val prepareInline = detailInlinePrepareAllowed(
        hasPreview = inline != null,
        inlineFailed = inlineFailed,
        playEnabled = heroPlayEnabled,
        matchesSelection = inlineMatchesSelection,
        playerAvailable = playerAvailable,
        playerStarted = playerStarted,
    )
    val trailerHero = false
    val heroLandscape = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    Column(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .then(
                    if (heroLandscape) Modifier.height(
                        (LocalConfiguration.current.screenHeightDp * 0.62f).dp,
                    ) else Modifier.aspectRatio(CardGeometry.DETAIL_PLAYER_ASPECT),
                )
                .background(MaterialTheme.colorScheme.surfaceContainer) // Lane6: never black blank
                .testTag("detail-inline-player"),
            contentAlignment = Alignment.Center,
        ) {
            when {
                // One player: horizontal shape of the same movable
                // PlayerScreenContent that expands to landscape.
                playerStarted && playerViewModel != null && playerContent != null && playerStateHolder != null ->
                    if (!playerExpanded) {
                        DetailPlayerSlot(playerStateHolder, playerContent, expanded = false)
                    } else {
                        // Landscape overlay owns the player now; keep
                        // the hero slot's exact box so layout/scroll
                        // do not jump under it.
                        Box(Modifier.fillMaxSize().background(Color.Black).testTag("detail-player-expanded-slot"))
                    }
                playerStarted && playerViewModel != null && !playerExpanded -> DetailOnePlayerSurface(
                    playerViewModel = playerViewModel,
                    posterUrl = posterUrl,
                    title = detailDisplayTitle(post),
                    onBack = onHeroBack,
                    onExpand = onExpandPlayer,
                    onChangeQuality = onOpenPlayerSettings,
                )
                (showInline || prepareInline) && inline != null -> Box(Modifier.fillMaxSize()) {
                    // Pre-prepare player is invisible + silent: no
                    // semantics/controls behind the poster pre-tap.
                    Box(
                        Modifier.fillMaxSize().then(
                            if (!showInline) Modifier.clearAndSetSemantics { }
                            else Modifier,
                        ),
                    ) { DetailInlineTitlePlayer(
                    identityKey = detailPlayerIdentityKey(post.id, null, false).toString() +
                        ":" + (post.workRef ?: "") + ":" + (selectedSeasonNumber ?: inline.season ?: 0) +
                        ":" + (selectedEpisodeNumber ?: inline.episode ?: 0),
                    preview = inline,
                    posterUrl = posterUrl,
                    title = detailDisplayTitle(post),
                    onFailed = { inlineFailed = true },
                    onStalled = {
                        // Winner stalled: keep Play intent, show the
                        // loader, and let the ViewModel mint the next
                        // recipe; pendingInlineStart re-starts inline
                        // the moment the new copy publishes.
                        tapLoading = true
                        pendingInlineStart = true
                        inlineStarted = false
                        onInlineStalled()
                    },
                    onFullscreen = { pos, dur -> onFullscreenInline(pos, dur) },
                    onLearnedDuration = onInlineLearnedDuration,
                    // Fullscreen transfers even while loading:
                    // heroLoading must not disable the door.
                    fullscreenEnabled = onPlayPrimary != null && heroPlayEnabled,
                    playLoading = heroLoading,
                    nextLoading = nextTapLoading,
                    onFirstFrame = {
                        tapLoading = false
                        nextTapLoading = false
                    },
                    paused = inlinePaused,
                    userStarted = showInline,
                    startPositionMs = inlineStartPositionMs,
                    aspectMode = inlineAspect,
                    rotateToFullscreen = false,
                    onShare = onShare,
                    onMore = onMore,
                    onOpenPlayerSettings = onOpenPlayerSettings,
                    onNextEpisode = if (heroPlayEnabled) {
                        onNextEpisode?.let { next ->
                            {
                                if (!heroLoading) {
                                    nextTapLoading = true
                                    next()
                                }
                            }
                        }
                    } else {
                        null
                    },
                    ) }
                // Pre-prepare only: poster stays exactly as before
                // over the paused player; tap reveals same player.
                if (!showInline) {
                    DetailInlinePosterArt(
                        post = post,
                        backdropUrl = backdropUrl,
                        sharedElement = heroSharedElement,
                        onBackdropFailed = { failed ->
                            failedBackdrops = failedBackdrops + failed
                        },
                    )
                }
                }
                trailerHero -> TrailerHeroSurface(
                    trailerUrl = post.trailerUrl,
                    posterUrl = posterUrl,
                    title = detailDisplayTitle(post),
                    autoplay = design.trailerAutoplay || showTrailer,
                    muted = design.trailerMuted,
                    showChrome = false,
                    modifier = Modifier.fillMaxSize(),
                    fallback = {
                        DetailInlinePosterArt(
                            post = post,
                            backdropUrl = backdropUrl,
                            sharedElement = heroSharedElement,
                            onBackdropFailed = { failed ->
                                failedBackdrops = failedBackdrops + failed
                            },
                        )
                    },
                )
                else -> DetailInlinePosterArt(
                    post = post,
                    backdropUrl = backdropUrl,
                    sharedElement = heroSharedElement,
                    onBackdropFailed = { failed ->
                        failedBackdrops = failedBackdrops + failed
                    },
                )
            }
            // Top scrim: the floating back/save bar stays readable
            // over bright video/art. Painted above the surface,
            // below every control.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(RaddTokens.Component.DetailHeroTopScrimHeight)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            // Design lock 25 Dec: ONE Play in first viewport —
            // centre 52dp jade glass disc on poster. No Play pill,
            // no Play Now button below, no autoplay. Tap starts
            // inline copy when warmed, else landscape player
            // (silent fallback). Centre clears once playing.
            if (!showInline && futureLocked) {
                // Future: Coming soon + date on the art, nothing else.
                Row(
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(start = RaddTokens.Space.Gutter, bottom = RaddTokens.Space.Md)
                        .clip(RaddTokens.Shape.Pill)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                        .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RaddTokens.Shape.Pill)
                        .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm)
                        .testTag("detail-hero-coming-soon"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    Text("Coming soon", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    comingSoonDateLabel(post)?.let { date ->
                        Text(date, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
            if (!showInline && !playerStarted && !futureLocked && onPlayPrimary != null) {
                // Poster state: settings door is real (quality sheet).
                // CC/-10/+10 paint DISABLED (dim, no tap) so the
                // layout does not jump when play starts — never fake
                // enabled controls before there is a position/track.
                Box(
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth()
                        .testTag("detail-player-centre-row"),
                    contentAlignment = Alignment.Center,
                ) {
                IconButton(
                    onClick = {
                        if (!heroLoading && heroPlayEnabled) {
                            tapLoading = true
                            if (playerAvailable) {
                                onPlayIntent(false, selectedSeasonNumber, selectedEpisodeNumber)
                                onPlayPrimary()
                            } else if (inline != null && !inlineFailed && inlineMatchesSelection) {
                                inlineStarted = true
                            } else {
                                pendingInlineStart = true
                                onResolveInlineSelection()
                            }
                        }
                    },
                    enabled = heroPlayEnabled && !heroLoading,
                    modifier = Modifier
                        .size(64.dp).border(RaddTokens.Border.Emphasis, Color.White, CircleShape) // token-exempt: mockup white outline
                        .testTag("detail-inline-playpause")
                        .semantics {
                            contentDescription = if (heroLoading) "Loading" else "Play"
                        },
                ) {
                    // One disc, one part: tap crossfades play into
                    // the loader in the same ring; no Loading word
                    // stacked inside it. Auto-play follows on ready.
                    AnimatedContent(
                        targetState = heroLoading && !nextTapLoading,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) },
                        label = "detail-poster-play-loader",
                    ) { loading ->
                        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { // token-exempt: centre disc seat
                            if (loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(RaddTokens.Spinner.Page)
                                        .testTag("detail-play-loading"),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = RaddTokens.Spinner.StrokeLarge,
                                )
                            } else {
                                Icon(
                                    painterResource(R.drawable.ic_player_play_filled),
                                    contentDescription = null,
                                    tint = if (heroPlayEnabled) Color.White else Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(32.dp), // token-exempt: mockup play glyph
                                )
                            }
                        }
                    }
                }
                }
                // Inline copy failed after tap: loader stops, Retry
                // restarts the same inline copy. One Retry only.
                if (inlineFailed && heroPlayEnabled && !heroLoading) {
                    TextButton(
                        onClick = {
                            tapLoading = true
                            inlineFailed = false
                            if (inline != null && inlineMatchesSelection) {
                                inlineStarted = true
                            } else {
                                pendingInlineStart = true
                                onResolveInlineSelection()
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 62.dp) // token-exempt: retry above bottom row
                            .heightIn(min = 48.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f), CircleShape)
                            .testTag("detail-inline-retry")
                            .semantics { contentDescription = "Retry" },
                    ) {
                        Text(
                            text = stringResource(R.string.detail_try_again),
                            color = Color.White,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        )
                    }
                }
                // Before play: ONE bottom row, one centre line —
                // time / seek / fullscreen same baseline (26 Dec).
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f)
                        .fillMaxWidth()
                        .height(54.dp) // token-exempt: 48dp row + 6dp bottom
                        .padding(start = 12.dp, end = 4.dp, bottom = 6.dp) // token-exempt: one-line bottom baseline
                        .testTag("detail-before-play-bar"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Lane P1: one poster clock, selected-episode
                    // identity for start + banked + preview.
                    val posterClockStartMs = posterStartPositionMs ?: inlineStartPositionMs
                    val posterClockDurationMs = detailPosterDurationMs(
                        inlineBankedDurationMs,
                        inlinePreview?.durationMs,
                        post.episodeGuide.firstOrNull {
                            it.season == (selectedSeasonNumber ?: inlinePreview?.season) &&
                                it.episode == (selectedEpisodeNumber ?: inlinePreview?.episode)
                        }?.runtimeMinutes,
                        post.runtimeMinutes,
                        selectedSeason = selectedSeasonNumber,
                        selectedEpisode = selectedEpisodeNumber,
                        bankedSeason = bankedSeasonNumber,
                        bankedEpisode = bankedEpisodeNumber,
                        previewSeason = inlinePreview?.season,
                        previewEpisode = inlinePreview?.episode,
                    )
                    Text(
                        text = detailDurationLabel(
                            posterClockStartMs,
                            posterClockDurationMs,
                        ),
                        color = Color.White,
                        fontSize = brandSp(11),
                        lineHeight = brandSp(12),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(playerTimeSeatWidth(posterClockDurationMs)).testTag("detail-before-play-time"),
                    )
                    BoxWithConstraints(
                        Modifier.weight(1f).height(48.dp)
                            .padding(horizontal = 4.dp) // token-exempt: seek fits, no dead gap
                            .testTag("detail-before-play-seek"),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            Modifier.offset(x = 12.dp / 2) // token-exempt: knob inset
                                .width(scrubberFillWidth(maxWidth, 1f, 12.dp)) // token-exempt: knob inset
                                .height(RaddTokens.ProgressBar.Poster)
                                .background(Color.White.copy(alpha = 0.35f)),
                        )
                        val posterFraction = if (posterClockDurationMs > 0) {
                            (posterClockStartMs.toFloat() / posterClockDurationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        if (posterFraction > 0f) {
                            Box(
                                Modifier.offset(x = 12.dp / 2) // token-exempt: knob inset
                                    .width(scrubberFillWidth(maxWidth, posterFraction, 12.dp)) // token-exempt: knob inset
                                    .height(RaddTokens.ProgressBar.Poster)
                                    .background(Color.White),
                            )
                        }
                        // Knob centre = fraction point, same clamped
                        // helper as landscape (was half-knob left).
                        Box(
                            Modifier.offset(x = scrubberThumbOffset(maxWidth, posterFraction, 12.dp)) // token-exempt: seek thumb mockup
                                .size(12.dp) // token-exempt: seek thumb mockup
                                .background(Color.White, CircleShape),
                        )
                    }
                    if (!heroPlayEnabled && deadEndReason != null && !futureLocked) {
                        TextButton(
                            onClick = onOpenPlayerSettings,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("detail-poster-change-quality")
                                .semantics { contentDescription = "Change quality" },
                        ) { Text("Change quality", color = Color.White, maxLines = 1) }
                        TextButton(
                            onClick = onTryAgain,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f), CircleShape)
                                .testTag("detail-poster-retry")
                                .semantics { contentDescription = "Retry" },
                        ) { Text(stringResource(R.string.detail_try_again), color = Color.White) }
                    }
                    IconButton(
                        onClick = {
                            // Fullscreen tap transfers even while
                            // loading; the intent expands when the
                            // in-flight resolve lands.
                            if (heroPlayEnabled) {
                                tapLoading = true
                                onPlayIntent(true, selectedSeasonNumber, selectedEpisodeNumber)
                                onPlayPrimary()
                            }
                        },
                        modifier = Modifier.size(48.dp)
                            .testTag("detail-inline-fullscreen")
                            .semantics { contentDescription = "Fullscreen" },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_player_fullscreen),
                            contentDescription = null,
                            tint = if (heroPlayEnabled) {
                                Color.White
                            } else {
                                Color.White.copy(alpha = 0.35f)
                            },
                        )
                    }
                }
            }
        }
        DetailTitleBlock(
            post = post,
            seasonIdentity = seasonIdentity,
            seasonCount = seasonCount,
            seasonLabel = seasonLabel,
            includedPill = includedPill,
            matchPercent = matchPercent,
            quality = quality,
            onArtwork = false,
            titleMaxLines = 2,
            modifier = pageSides.padding(
                top = RaddTokens.Space.Md,
                bottom = RaddTokens.Space.Sm,
            ),
        )
    }
}

/** Backdrop/poster art filling the 16:9 inline surface while no copy previews. */
@Composable
private fun DetailInlinePosterArt(
    post: PostDetail,
    backdropUrl: String?,
    sharedElement: Modifier,
    onBackdropFailed: (String) -> Unit,
) {
    // Lane6 poster black blank: the old code painted ONE url and
    // only placeholder-checked backdrops — a black/placeholder
    // poster (or a failed backdrop with no next try in this
    // composable) stranded a black surface. Cycle backdrop ->
    // poster candidates; every failure/placeholder advances, and
    // the end of the list is the titled branded placeholder.
    val candidates = remember(post.id, post.workRef, backdropUrl, post.posterUrl, post.backdropList) {
        (listOfNotNull(backdropUrl) + detailPosterCandidates(post) +
            detailBackdropCandidates(post)).distinct()
    }
    var artIndex by remember(post.id, post.workRef, candidates) { mutableIntStateOf(0) }
    val artUrl = candidates.getOrNull(artIndex)
    if (artUrl == null) {
        // Hero slot: clear the before-play time/seek row below.
        DetailHeroPosterPlaceholder(post, clearBottomRow = true)
        return
    }
    CatalogImage(
        url = artUrl,
        contentDescription = null,
        modifier = Modifier.fillMaxSize().then(sharedElement),
        contentScale = ContentScale.Crop,
        // A landscape backdrop centres; a portrait poster
        // crop-filled into 16:9 anchors to the top so faces
        // at the poster's head are never cut by the crop.
        alignment = if (detailHeroArtTopAnchored(artUrl, backdropUrl)) {
            Alignment.TopCenter
        } else {
            Alignment.Center
        },
        surface = ImageSurface.Hero,
        slotAspect = CardGeometry.WIDE_ART_ASPECT,
        fitWideArt = false,
        fallbackLabel = null,
        fallbackTone = FallbackTone.Hero,
        loadingDeadlineMs = 8_000L,
        onBitmap = { bitmap ->
            if (bitmap != null && isPlaceholderHeroArt(bitmap)) {
                if (artUrl == backdropUrl) onBackdropFailed(artUrl)
                artIndex += 1
            }
        },
        onLoadFailed = {
            if (artUrl == backdropUrl) onBackdropFailed(artUrl)
            artIndex += 1
        },
        loadingContent = { DetailHeroPosterPlaceholder(post, clearBottomRow = true) },
        errorContent = { DetailHeroPosterPlaceholder(post, clearBottomRow = true) },
    )
}

/** Hero art crop anchor, pure: only the chosen backdrop centres; poster/fallback art top-anchors so faces survive the 16:9 crop. */
internal fun detailHeroArtTopAnchored(artUrl: String?, backdropUrl: String?): Boolean =
    artUrl != null && artUrl != backdropUrl

/** Inline preview audio tag: the Detail pick as a BCP-47 tag, null = copy default. Pure. */
internal fun detailInlineAudioTag(audioLanguage: String?): String? =
    AudioTrackMatcher.preferredAudioLanguageTag(audioLanguage)

/**
 * Inline preview audio tags, ordered: the Detail pick, then its
 * Hindi/Urdu pair — the same ordered list fullscreen hands
 * Media3. Pick-only left inline on the copy default (often a
 * third language) when only the pair track existed. Empty =
 * clear any stale preference, copy default. Pure.
 */
internal fun detailInlineAudioTags(audioLanguage: String?): List<String> =
    listOfNotNull(
        detailInlineAudioTag(audioLanguage),
        detailInlineAudioTag(
            com.raddstream.app.player.LanguageDefaults.fallbackFor(audioLanguage),
        ),
    ).distinct()

/** Inline surface decision, pure: preview copy + Play allowed + not failed. */
internal fun detailInlineShowsPlayer(
    hasPreview: Boolean,
    inlineFailed: Boolean,
    playEnabled: Boolean,
    userStarted: Boolean = false,
): Boolean = hasPreview && !inlineFailed && playEnabled && userStarted

/**
 * Paused pre-prepare behind the poster (P0-2, 31 Dec 2026): only
 * when the inline player IS the hero surface Play will use. When
 * the one-player surface is available, hero Play goes there, so
 * preparing inline too would hold a second decoder for nothing.
 * Poster/Play disc unchanged; tap only flips playWhenReady. Pure.
 */
internal fun detailInlinePrepareAllowed(
    hasPreview: Boolean,
    inlineFailed: Boolean,
    playEnabled: Boolean,
    matchesSelection: Boolean,
    playerAvailable: Boolean,
    playerStarted: Boolean,
): Boolean = hasPreview && !inlineFailed && playEnabled &&
    matchesSelection && !playerAvailable && !playerStarted

/** What a tap on the inline video does — never fullscreen. Pure. */
internal enum class DetailInlineTapAction { START_INLINE, PAUSE, RESUME }

internal fun detailInlineTapAction(started: Boolean, playing: Boolean): DetailInlineTapAction =
    when {
        !started -> DetailInlineTapAction.START_INLINE
        playing -> DetailInlineTapAction.PAUSE
        else -> DetailInlineTapAction.RESUME
    }

/**
 * Inline winner-stall skip (31 Dec 2026, Avengers: Doomsday): the
 * Detail inline player is its own ExoPlayer, outside the service
 * player's start/mid-play watchdogs, so a minted winner that renders
 * a frame and then never advances sat at 0:00 forever with no error
 * and no next-recipe hop. After the viewer's Play tap, eight seconds
 * with no playhead advance while playing intent is on abandons this
 * copy for the next recipe. Paused/capped/error/pre-tap never fire:
 * those are viewer intent or already-handled states. Pure.
 */
internal const val DETAIL_INLINE_STALL_SKIP_MS: Long = 8_000L

internal fun detailInlineStallShouldSkip(
    userStarted: Boolean,
    playing: Boolean,
    paused: Boolean,
    capped: Boolean,
    inlineError: Boolean,
    msSinceProgress: Long,
): Boolean = userStarted && playing && !paused && !capped && !inlineError &&
    msSinceProgress >= DETAIL_INLINE_STALL_SKIP_MS

/** Muted preview cap: reading the page must not download the whole title. */
internal const val DETAIL_INLINE_PREVIEW_CAP_MS: Long = 90_000L

internal fun detailInlineClockPositionMs(
    currentPositionMs: Long,
    firstFrameRendered: Boolean,
    previousPositionMs: Long,
): Long =
    if (firstFrameRendered) currentPositionMs.coerceAtLeast(0L)
    else previousPositionMs.coerceAtLeast(0L)

/**
 * Player identity for one Detail title: while a new title loads,
 * its optimistic header is the identity, never the previous post
 * still in state — otherwise started/expanded and the shared
 * clock survive onto the fresh title (27 Dec 2026).
 */
internal fun detailPlayerIdentityKey(postId: Int?, optimisticId: Int?, isLoading: Boolean): Int =
    if (isLoading && optimisticId != null && optimisticId != 0) optimisticId
    else postId ?: optimisticId ?: 0

/** Inline duration truth: player duration only after its first frame; before that the preview/catalog duration, never a previous item total. */
internal fun detailInlineClockDurationMs(
    playerDurationMs: Long,
    previewDurationMs: Long,
    firstFrameRendered: Boolean,
): Long =
    if (firstFrameRendered && playerDurationMs > 0L) playerDurationMs
    else previewDurationMs.coerceAtLeast(0L)

internal fun detailInlineCapReached(positionMs: Long): Boolean =
    positionMs >= DETAIL_INLINE_PREVIEW_CAP_MS

/** Rotate door, pure: landscape + inline started + playing transfers once. */
internal fun detailInlineRotateTransfers(
    landscape: Boolean,
    started: Boolean,
    playing: Boolean,
): Boolean = landscape && started && playing

/**
 * Fullscreen transfer door (28 Dec 2026): tap/double-tap always
 * transfers to landscape, even while loading with no frame yet
 * or on an inline error — the loading state carries into the
 * landscape player at the same own-start time. Only a truly
 * disabled door (unplayable/kids/panel-off, folded into
 * [fullscreenEnabled] by the caller) or an already-fired
 * transfer blocks it. Pure.
 */
@Suppress("UNUSED_PARAMETER")
internal fun detailFullscreenTransferAllowed(
    fullscreenEnabled: Boolean,
    alreadyTransferred: Boolean,
    firstFrameRendered: Boolean,
    centreLoading: Boolean,
    inlineError: Boolean,
): Boolean = fullscreenEnabled && !alreadyTransferred

/** Mockup inline time: 1:24:36 or 24:36. Pure. */
internal fun detailInlineTimeLabel(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

/** Unknown duration is --:--, never a fake 00:00 total. Pure. */
internal fun detailDurationLabel(positionMs: Long, durationMs: Long): String =
    detailInlineTimeLabel(positionMs) + " / " +
        if (durationMs > 0L) detailInlineTimeLabel(durationMs) else "--:--"

/** Silent-failure truth for the horizontal one-player. Pure. */
internal fun detailPlayerErrorMessage(
    state: com.raddstream.app.player.PlayerUiState,
    stalled: Boolean = false,
): String? = when {
    state.isOffline -> "No connection. Check your internet and try again."
    state.connectionError != null -> state.connectionError
    state.giveUp != null || state.deadlineGiveUp ->
        "Couldn't play this copy. Try again or change quality."
    stalled -> "Couldn't play this copy. Try again or change quality."
    else -> null
}

/**
 * Frozen-start truth (27 Dec 2026): play intent, no frame and a
 * position that has not moved for the watchdog window is a stall
 * even while buffering / in a start phase — those flags hid the
 * card and series sat frozen on poster/Loading with no Retry.
 * Position movement re-arms the watchdog in the caller, so a
 * slow-but-advancing copy never trips it.
 */
internal fun detailPlayerStallEligible(
    playWhenReady: Boolean,
    isPlaying: Boolean,
    isEnded: Boolean,
    firstFrameRendered: Boolean = true,
): Boolean = playWhenReady && !isEnded && (!isPlaying || !firstFrameRendered)

/** Horizontal play visual truth: black READY/isPlaying is not video. Pure. */
internal enum class DetailHorizontalPlayVisual { POSTER_LOADING, POSTER_PAUSED, VIDEO, ERROR }

internal fun detailHorizontalPlayVisual(
    firstFrameRendered: Boolean,
    playWhenReady: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    startPhaseActive: Boolean,
    hasError: Boolean,
): DetailHorizontalPlayVisual = when {
    hasError && (!firstFrameRendered || !isPlaying) -> DetailHorizontalPlayVisual.ERROR
    !firstFrameRendered && (playWhenReady || isBuffering || startPhaseActive) ->
        DetailHorizontalPlayVisual.POSTER_LOADING
    !firstFrameRendered -> DetailHorizontalPlayVisual.POSTER_PAUSED
    else -> DetailHorizontalPlayVisual.VIDEO
}

/** One player: horizontal surface binds the same controller as landscape overlay. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DetailOnePlayerSurface(
    playerViewModel: PlayerViewModel,
    posterUrl: String?,
    title: String,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onChangeQuality: () -> Unit = {},
) {
    val state by playerViewModel.uiState.collectAsState()
    val controller by playerViewModel.player.collectAsState()
    // Decoder-rescue rebuild swaps the ExoPlayer under the same
    // controller; the epoch move is what rebinds this surface.
    val playerRebuildEpoch by PlayerSessionStore.Instance.playerRebuildEpoch.collectAsState()
    val boundRebuildEpoch = remember { longArrayOf(-1L) }
    // Watchdog: play intent with no frame, no buffering and no
    // start phase for 15s is a silent failure, never a frozen poster.
    var stalled by remember(state.positionMs, state.playWhenReady) { mutableStateOf(false) }
    LaunchedEffect(state.playWhenReady, state.isPlaying, state.isBuffering, state.positionMs, state.loaderBytes) {
        stalled = false
        if (detailPlayerStallEligible(state.playWhenReady, state.isPlaying, state.isEnded, state.firstFrameRendered)) {
            delay(15_000L)
            stalled = true
        }
    }
    val errorMessage = detailPlayerErrorMessage(state, stalled)
    val visual = detailHorizontalPlayVisual(
        firstFrameRendered = state.firstFrameRendered,
        playWhenReady = state.playWhenReady,
        isPlaying = state.isPlaying,
        isBuffering = state.isBuffering,
        startPhaseActive = state.startPhase != com.raddstream.app.player.StartPhase.NONE,
        hasError = errorMessage != null,
    )
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer).testTag("detail-one-player")) {
        CatalogImage(url = posterUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, surface = ImageSurface.Hero, fallbackLabel = null, fallbackTone = FallbackTone.Hero)
        if (controller != null) {
            AndroidView(
                factory = { ctx -> boundRebuildEpoch[0] = playerRebuildEpoch; PlayerView(ctx).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; setKeepContentOnPlayerReset(false); setShutterBackgroundColor(android.graphics.Color.TRANSPARENT); setBackgroundColor(android.graphics.Color.TRANSPARENT); player = controller } },
                update = {
                    if (surfaceRebindNeeded(it.player === controller, boundRebuildEpoch[0], playerRebuildEpoch)) {
                        it.player = null
                        it.player = controller
                        boundRebuildEpoch[0] = playerRebuildEpoch
                    }
                    // Portrait hero seat: forced-dimension modes
                    // that would overflow/tile it fit whole here;
                    // the fullscreen choice returns on expand.
                    val seatMode = com.raddstream.app.player.PlayerAuditPolicy
                        .portraitSurfaceAspectMode(state.aspect, state.videoAspectRatio)
                        .resizeMode
                    if (it.resizeMode != seatMode) {
                        it.resizeMode = seatMode
                        it.requestLayout()
                    }
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        HorizontalPlayerControls(
            state = state,
            onBack = onBack,
            // Detail Scaffold top bar already owns the one back
            // seat over this corner — never a second arrow.
            showBack = false,
            onTogglePlayPause = { if (state.isEnded) playerViewModel.playFrom(0) else playerViewModel.togglePlayPause() },
            onSeekTo = { playerViewModel.seekTo(it, immediate = true) },
            onFullscreen = onExpand,
            onDoubleTapSideSeek = { deltaMs, zone ->
                if (playerViewModel.seekBy(deltaMs)) playerViewModel.showRipple(zone, deltaMs)
            },
        )
        DoubleTapRipple(state)
        if (errorMessage != null && visual == DetailHorizontalPlayVisual.ERROR) {
            Column(
                Modifier.align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.55f), RaddTokens.Shape.Card)
                    .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Md)
                    .testTag("detail-player-error"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(errorMessage, color = Color.White, fontSize = brandSp(14), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                    TextButton(
                        onClick = onChangeQuality,
                        modifier = Modifier.heightIn(min = 48.dp) // token-exempt: touch-target floor literal pinned by DetailTouchTargetTest
                            .testTag("detail-player-change-quality")
                            .semantics { contentDescription = "Change quality" },
                    ) { Text("Change quality", color = Color.White, fontWeight = FontWeight.SemiBold) }
                    TextButton(
                        onClick = { stalled = false; playerViewModel.retryCurrentCandidates() },
                        modifier = Modifier.heightIn(min = 48.dp) // token-exempt: touch-target floor literal pinned by DetailTouchTargetTest
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f), CircleShape)
                            .testTag("detail-player-retry")
                            .semantics { contentDescription = "Retry" },
                    ) { Text(stringResource(R.string.detail_try_again), color = Color.White, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        // POSTER_LOADING paints nothing extra: HorizontalPlayerControls'
        // centre seat is already the one loader for this wait.
    }
}

/**
 * The true title, inline: the prewarm winner copy in a muted
 * ExoPlayer (Live TV inline pattern — same header-aware transport,
 * FIT aspect, loading overlay, error falls back to poster/trailer
 * in the caller). Subtitles: the copy's proven external tracks ride
 * natively and the viewer's language in force is preferred, so an
 * exact Urdu track wins over a native English default; explicit
 * Off disables text. Tap starts/pauses inline only; the
 * Fullscreen button alone calls [onFullscreen] (existing
 * playPrimary into the landscape player). Pauses at the preview
 * cap, on lifecycle pause, and releases on dispose (scroll away /
 * leave Detail) so it never steals Play/Download bandwidth.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DetailInlineTitlePlayer(
    identityKey: String = "",
    preview: DetailInlinePreview,
    posterUrl: String?,
    title: String,
    onFailed: () -> Unit,
    onStalled: () -> Unit = onFailed,
    onFullscreen: (Long, Long) -> Unit,
    fullscreenEnabled: Boolean,
    paused: Boolean = false,
    // False = paused pre-prepare behind poster (P0-2): prepare +
    // buffer only, playWhenReady stays false until tap flips this.
    userStarted: Boolean = true,
    rotateToFullscreen: Boolean = false,
    onShare: () -> Unit = {},
    onMore: () -> Unit = {},
    onOpenPlayerSettings: () -> Unit = {},
    onNextEpisode: (() -> Unit)? = null,
    playLoading: Boolean = false,
    nextLoading: Boolean = false,
    onFirstFrame: () -> Unit = {},
    onLearnedDuration: (Int, Int?, Int?, Long) -> Unit = { _, _, _, _ -> },
    startPositionMs: Long = 0L,
    aspectMode: com.raddstream.app.player.AspectMode = com.raddstream.app.player.AspectMode.FIT,
) {
    val context = LocalContext.current
    // Same rebuild-epoch rebind as the other PlayerViews: a service
    // decoder-rescue rebuild must not leave a frozen frame here.
    val playerRebuildEpoch by PlayerSessionStore.Instance.playerRebuildEpoch.collectAsState()
    val boundRebuildEpoch = remember { longArrayOf(-1L) }
    // Rendered only after the viewer's Play tap: start at once,
    // unmuted, and never preview-capped (userStarted).
    var started by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(true) }
    var muted by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(!userStarted) }
    var subtitlesOn by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(true) }
    var playing by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(userStarted) }
    var capped by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(false) }
    var userStartedState by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(userStarted) }
    var transferred by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(false) }
    // startPositionMs is a seed, not identity: a late resume lookup
    // landing must not reset a playing clock to the seed.
    var positionMs by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableLongStateOf(startPositionMs) }
    var durationMs by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(preview.durationMs.coerceAtLeast(0L)) }
    // Seekbar own truth (27 Dec 2026): buffered edge + drag target
    // belong to this title/episode only, reset on identity change.
    var bufferedMs by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableLongStateOf(0L) }
    var draggingTargetMs by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf<Long?>(null) }
    var playbackState by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(Player.STATE_IDLE) }
    // Loader stops on first rendered frame, not STATE_READY.
    var firstFrameRendered by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(false) }
    var inlineError by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(false) }
    // Source shape for the portrait-seat aspect policy: a saved
    // forced-dimension mode must not overflow/tile this seat.
    var inlineVideoAspect by remember(identityKey, preview.releaseId, preview.season, preview.episode) {
        mutableStateOf<Float?>(null)
    }
    var retryTick by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableIntStateOf(0) }
    val lastInlineFrameAtMs = remember(identityKey, preview.releaseId) { longArrayOf(0L) }
    // Seek hold: ticker must not paint the pre-seek clock back
    // over the target while the decoder lands (seek read as no-seek).
    val inlineSeekHold = remember(identityKey, preview.releaseId) { longArrayOf(-1L, 0L) }
    // Double-tap seek feedback (30 Dec 2026): same semicircle ripple
    // as fullscreen; left rewinds, right forwards, centre fullscreen.
    var inlineRipple by remember(identityKey, preview.releaseId) {
        mutableStateOf<com.raddstream.app.player.RippleState?>(null)
    }
    var inlinePaneWidthPx by remember(identityKey, preview.releaseId) { mutableStateOf(0) }
    LaunchedEffect(inlineRipple?.nonce) {
        if (inlineRipple != null) {
            delay(900L)
            inlineRipple = null
        }
    }
    val inlineFreezeRetries = remember(identityKey, preview.releaseId) { intArrayOf(0) }
    // Winner-stall clock: last advancing playhead + when it moved.
    val inlineStallClock = remember(identityKey, preview.releaseId, preview.recipeId) {
        longArrayOf(-1L, 0L, 0L) // lastPos, lastProgressAt, fired
    }
    var currentHeaders by remember { mutableStateOf(preview.headers) }
    val currentPlayUrl by rememberUpdatedState(preview.url)
    val currentProtocol by rememberUpdatedState(preview.protocol)
    LaunchedEffect(preview.url, preview.headers) { currentHeaders = preview.headers }
    val player = remember(identityKey, preview.releaseId, preview.season, preview.episode, started) {
        if (!started) {
            null
        } else {
            ExoPlayer.Builder(context)
                .setLoadControl(preloadLoadControl(context, onWifi = false))
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(
                        DefaultDataSource.Factory(
                            context,
                            // P0-3: inline reads the seeded playback
                            // cache (head bytes) like the service
                            // player, instead of refetching them.
                            PlaybackCache.cachingFactory(
                                context,
                                HeaderAwareHttpDataSourceFactory(
                                    delegate = MediaHttpDataSource.factory(Brand.userAgent),
                                    resolver = { uri ->
                                        MediaHeaderResolver.resolve(
                                            uri = uri.toString(),
                                            activePlayUrl = currentPlayUrl,
                                            activeProtocol = currentProtocol,
                                            activeHeaders = currentHeaders,
                                            registry = UrlHeaderRegistry.shared,
                                        )
                                    },
                                ),
                            ),
                        ),
                    ),
                )
                .build()
        }
    }
    val playingNow by rememberUpdatedState(playing)
    val cappedNow by rememberUpdatedState(capped)
    val pausedNow by rememberUpdatedState(paused)
    val onFullscreenNow by rememberUpdatedState(onFullscreen)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(player, lifecycleOwner) {
        if (player == null) return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                com.raddstream.app.player.PlayerAuditPolicy.pipAspectRatio(
                    videoSize.width, videoSize.height,
                    videoSize.pixelWidthHeightRatio,
                    videoSize.unappliedRotationDegrees,
                )?.let { inlineVideoAspect = it }
            }

            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                com.raddstream.app.diagnostics.DiagnosticsBus.recordAction(
                    com.raddstream.app.diagnostics.DiagnosticsType.PLAYBACK,
                    "inline state=$state",
                    "positionMs=${player.currentPosition} durationMs=${player.duration} playWhenReady=${player.playWhenReady} firstFrame=$firstFrameRendered",
                    title = title,
                    host = preview.host,
                )
            }

            override fun onRenderedFirstFrame() {
                com.raddstream.app.diagnostics.DiagnosticsBus.recordAction(
                    com.raddstream.app.diagnostics.DiagnosticsType.PLAYBACK,
                    "inline first-frame",
                    "positionMs=${player.currentPosition} durationMs=${player.duration}",
                    title = title,
                    host = preview.host,
                )
                firstFrameRendered = true
                inlineError = false
                onFirstFrame()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Fail stops loader; Retry in place, then poster
                // fallback only if viewer leaves it. Never marks
                // a host dead from one inline error. Log-safe class
                // line only: this inline player is a real Play path,
                // its silent black start must be classifiable.
                runCatching {
                    android.util.Log.w(
                        "RaddPlayer",
                        "detail inline error " + PlaybackErrorClass.diagnosticLine(error),
                    )
                }
                com.raddstream.app.diagnostics.DiagnosticsBus.recordAction(
                    com.raddstream.app.diagnostics.DiagnosticsType.PLAYBACK,
                    "inline error",
                    "code=${error.errorCode} positionMs=${player.currentPosition} durationMs=${player.duration}",
                    title = title,
                    severity = com.raddstream.app.diagnostics.DiagnosticsSeverity.ERROR,
                    host = preview.host,
                )
                // Pre-prepare error before tap: silent poster
                // fallback, never an error card over the poster.
                if (!userStartedState) {
                    onFailed()
                } else {
                    inlineError = true
                }
                playbackState = Player.STATE_IDLE
            }
        }
        player.setVideoFrameMetadataListener { _, _, _, _ -> lastInlineFrameAtMs[0] = android.os.SystemClock.elapsedRealtime() }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    player.playWhenReady = false
                    playing = false
                }
                // Return never autoplays: the viewer's next tap is
                // Play, not a surprise Pause (Build 4977 flaw).
                Lifecycle.Event.ON_RESUME -> Unit
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, preview.url, preview.audioLanguage, retryTick) {
        if (player != null) {
            player.volume = if (muted) 0f else 1f
            val subtitleOff = preview.subtitleLanguage?.trim()
                ?.equals("Off", ignoreCase = true) == true
            val textTag = AudioTrackMatcher
                .preferredTextLanguageTag(preview.subtitleLanguage)
            // Preferred audio, same pick Play carries: without
            // this the preview unmuted on the copy's default
            // track while the dropdown named another language.
            val audioTags = detailInlineAudioTags(preview.audioLanguage)
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitleOff)
                .apply {
                    if (textTag != null) setPreferredTextLanguage(textTag)
                    // Always write, empty included: a pick cleared
                    // to Original must not keep the old language.
                    setPreferredAudioLanguages(*audioTags.toTypedArray())
                }
                .build()
            player.setMediaItem(
                PlaybackMediaItemFactory.detailInlineItem(
                    url = preview.url,
                    protocol = preview.protocol,
                    subtitles = preview.subtitles,
                    preferredSubtitleLanguage = preview.subtitleLanguage,
                ),
            )
            // Banked clock wins over the seed on a re-mint/retry:
            // seeking back to the resume seed was the seek offset.
            if (positionMs > 0L) player.seekTo(positionMs)
            player.prepare()
            player.playWhenReady = playing && userStartedState
        }
    }
    LaunchedEffect(player, muted) {
        player?.volume = if (muted) 0f else 1f
    }
    LaunchedEffect(player, paused, playing, capped, userStartedState) {
        player?.playWhenReady = playing && !paused && !capped && userStartedState
    }
    // First tap on a pre-prepared player: same instance, no
    // re-prepare — flip intent only. Also heals a lifecycle
    // ON_PAUSE that landed before the tap (playing=false).
    LaunchedEffect(userStarted, player) {
        if (userStarted) {
            userStartedState = true
            started = true
            muted = false
            capped = false
            playing = true
            player?.playWhenReady = true
        }
    }
    // Probe may publish duration after the player starts; the
    // ticker must read the latest preview, not its first capture.
    val previewNow by rememberUpdatedState(preview)
    LaunchedEffect(player) {
        if (player == null) return@LaunchedEffect
        while (true) {
            delay(500L) // FPS/RAM: 200ms writes recomposed Detail 5x/s
            val nextPos = detailInlineClockPositionMs(
                currentPositionMs = player.currentPosition,
                firstFrameRendered = firstFrameRendered,
                previousPositionMs = positionMs,
            )
            val seekHeld = inlineSeekHold[0] >= 0L &&
                android.os.SystemClock.elapsedRealtime() - inlineSeekHold[1] < 2_500L &&
                kotlin.math.abs(nextPos - inlineSeekHold[0]) > 2_000L
            if (!seekHeld && kotlin.math.abs(nextPos - positionMs) >= 250L) positionMs = nextPos
            if (inlineSeekHold[0] >= 0L && kotlin.math.abs(nextPos - inlineSeekHold[0]) <= 2_000L) {
                inlineSeekHold[0] = -1L
            }
            val nextDur = detailInlineClockDurationMs(player.duration, previewNow.durationMs, firstFrameRendered)
            if (nextDur != durationMs) {
                durationMs = nextDur
                // First-frame player total is this print's real
                // duration: hand it back so the poster clock and
                // download sheet stop painting catalog runtime.
                if (firstFrameRendered && player.duration > 0L) {
                    onLearnedDuration(
                        previewNow.releaseId, previewNow.season,
                        previewNow.episode, nextDur,
                    )
                }
            }
            val nextBuf = if (firstFrameRendered) player.bufferedPosition.coerceAtLeast(0L) else 0L
            if (kotlin.math.abs(nextBuf - bufferedMs) >= 1000L) bufferedMs = nextBuf
            // Winner stall: Play intent on, playhead not advancing
            // (buffering at 0:00, frozen frame, silent hang) for the
            // full budget -> skip to the next recipe once. A seek in
            // flight and any pause reset the clock, never fire.
            run {
                val nowMs = android.os.SystemClock.elapsedRealtime()
                val posNow = player.currentPosition.coerceAtLeast(0L)
                val seekInFlight = inlineSeekHold[0] >= 0L &&
                    nowMs - inlineSeekHold[1] < 2_500L
                if (!userStartedState || !playing || paused || capped ||
                    inlineError || seekInFlight
                ) {
                    inlineStallClock[0] = posNow
                    inlineStallClock[1] = nowMs
                } else if (inlineStallClock[0] < 0L ||
                    kotlin.math.abs(posNow - inlineStallClock[0]) >= 500L
                ) {
                    inlineStallClock[0] = posNow
                    inlineStallClock[1] = nowMs
                } else if (inlineStallClock[2] == 0L &&
                    detailInlineStallShouldSkip(
                        userStarted = userStartedState,
                        playing = playing,
                        paused = paused,
                        capped = capped,
                        inlineError = inlineError,
                        msSinceProgress = nowMs - inlineStallClock[1],
                    )
                ) {
                    inlineStallClock[2] = 1L
                    android.util.Log.w(
                        "RaddPlayer",
                        "detail inline winner stalled pos=" + posNow +
                            " skipping to next copy",
                    )
                    playing = false
                    player.playWhenReady = false
                    onStalled()
                }
            }
            // GoT freeze: voice/clock runs, no video frame 4s -> one
            // in-place reload at live position, then honest error.
            if (com.raddstream.app.player.voiceWithoutVideoFreeze(
                    firstFrameRendered, player.isPlaying, lastInlineFrameAtMs[0],
                    android.os.SystemClock.elapsedRealtime(),
                )
            ) {
                lastInlineFrameAtMs[0] = android.os.SystemClock.elapsedRealtime()
                if (inlineFreezeRetries[0] < 1) {
                    inlineFreezeRetries[0]++
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                    firstFrameRendered = false
                    retryTick++
                } else {
                    inlineError = true
                    playing = false
                    player.playWhenReady = false
                }
            }
            if (!userStartedState && detailInlineCapReached(player.currentPosition)) {
                player.playWhenReady = false
                playing = false
                capped = true
                break
            }
        }
    }
    // One transfer door for fullscreen button AND device rotate:
    // pause inline, hand over the LIVE position once. Returning
    // from landscape leaves playing=false, so rotate never loops.
    val transferToFullscreen: () -> Unit = {
        if (detailFullscreenTransferAllowed(
                fullscreenEnabled = fullscreenEnabled,
                alreadyTransferred = transferred,
                firstFrameRendered = firstFrameRendered,
                centreLoading = started && playing && !firstFrameRendered,
                inlineError = inlineError,
            )
        ) {
            transferred = true
            playing = false
            player?.playWhenReady = false
            // Read position/duration BEFORE stop: stop resets both.
            // Live clock wins whenever it has moved, frame flag or
            // not: the state clock only ticks after first frame, so
            // a transfer during buffering banked the stale seed (0).
            val livePos = maxOf(
                player?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                positionMs.coerceAtLeast(0L),
            )
            val liveDur = detailInlineClockDurationMs(player?.duration ?: 0L, previewNow.durationMs, firstFrameRendered)
            // Native safety: stop the inline decoder before the
            // fullscreen service player starts its own. Two live
            // decoder sets on one stream is a native-crash risk.
            player?.stop()
            player?.clearMediaItems()
            positionMs = livePos
            onFullscreenNow(livePos, liveDur)
        }
    }
    LaunchedEffect(playing) { if (playing) transferred = false }
    LaunchedEffect(rotateToFullscreen, playing, started) {
        if (detailInlineRotateTransfers(rotateToFullscreen, started, playing)) {
            transferToFullscreen()
        }
    }
    val centreLoading = !inlineError && (
            playLoading || (started && playing && !firstFrameRendered)
        )
    // Centre/bottom controls clear while playing; tap shows them
    // first instead of pausing (Build 4977 overlay flaw).
    var controlsRequested by remember(identityKey, preview.releaseId, preview.season, preview.episode) { mutableStateOf(true) }
    LaunchedEffect(playing, firstFrameRendered, controlsRequested) {
        if (playing && firstFrameRendered && controlsRequested) {
            delay(HORIZONTAL_CONTROLS_AUTO_HIDE_MS)
            controlsRequested = false
        }
    }
    val inlineControlsVisible = !playing || centreLoading || inlineError || controlsRequested
    // Buffering shows through the one centre loader above.
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { inlinePaneWidthPx = it.width }
            .testTag("detail-inline-title-player")
            .semantics { contentDescription = "$title preview playing inline" },
        contentAlignment = Alignment.Center,
    ) {
        if (player != null) {
            AndroidView(
                factory = { ctx ->
                    boundRebuildEpoch[0] = playerRebuildEpoch
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = com.raddstream.app.player.PlayerAuditPolicy
                            .portraitSurfaceAspectMode(aspectMode, inlineVideoAspect)
                            .resizeMode
                        setKeepContentOnPlayerReset(false) // previous title frame never leaks
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        this.player = player
                    }
                },
                update = {
                    if (surfaceRebindNeeded(it.player === player, boundRebuildEpoch[0], playerRebuildEpoch)) {
                        it.player = null
                        it.player = player
                        boundRebuildEpoch[0] = playerRebuildEpoch
                    }
                    // Saved aspect persists inline, live on change —
                    // through the portrait-seat policy, so a forced
                    // dimension never overflows/tiles this seat.
                    val seatMode = com.raddstream.app.player.PlayerAuditPolicy
                        .portraitSurfaceAspectMode(aspectMode, inlineVideoAspect)
                        .resizeMode
                    if (it.resizeMode != seatMode) {
                        it.resizeMode = seatMode
                        it.requestLayout()
                    }
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // UI Lane B: poster OVER the opaque player surface until
        // first frame, so paused/buffering never paints pure black.
        if (!started || !firstFrameRendered) {
            CatalogImage(
                url = posterUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                surface = ImageSurface.Hero,
                fallbackLabel = null,
                fallbackTone = FallbackTone.Hero,
            )
        }
        // Surface tap: start/pause INLINE only, never fullscreen.
        Box(
            modifier = Modifier.fillMaxSize()
                .pointerInput(identityKey) { // stable: key flips restarted detector mid-tap, controls never showed
                    detectTapGestures(
                        // Double-tap: left rewind / right forward
                        // with ripple feedback, centre transfers to
                        // fullscreen (30 Dec 2026; before, every
                        // double-tap transferred and side taps read
                        // as forward-only with no feedback).
                        onDoubleTap = { offset ->
                            val width = inlinePaneWidthPx.toFloat().coerceAtLeast(1f)
                            val zone = com.raddstream.app.player.tapZone(offset.x, width)
                            if (zone == com.raddstream.app.player.ScreenZone.CENTER || !firstFrameRendered) {
                                transferToFullscreen()
                            } else {
                                val step = if (zone == com.raddstream.app.player.ScreenZone.LEFT) {
                                    -10_000L
                                } else {
                                    10_000L
                                }
                                val honest = com.raddstream.app.player.honestSeekDeltaMs(
                                    positionMs, durationMs, step,
                                )
                                val target = (positionMs + honest).coerceAtLeast(0L)
                                if (honest != 0L) {
                                    player?.seekTo(target)
                                    inlineSeekHold[0] = target
                                    inlineSeekHold[1] = android.os.SystemClock.elapsedRealtime()
                                    positionMs = target
                                }
                                val previous = inlineRipple
                                val accumulated = if (previous != null && previous.zone == zone &&
                                    System.nanoTime() - previous.nonce < 900_000_000L
                                ) {
                                    accumulateRippleDelta(previous.deltaMs, honest)
                                } else {
                                    honest
                                }
                                inlineRipple = com.raddstream.app.player.RippleState(
                                    zone, accumulated, System.nanoTime(),
                                )
                                controlsRequested = true
                            }
                        },
                        onTap = { if (playing && !inlineControlsVisible) {
                            controlsRequested = true
                        } else if (firstFrameRendered && !centreLoading && !inlineError) {
                    when (detailInlineTapAction(started, playing)) {
                        DetailInlineTapAction.START_INLINE -> {
                            started = true
                            userStartedState = true
                            muted = false
                            playing = true
                        }
                        DetailInlineTapAction.PAUSE -> {
                            playing = false
                            player?.playWhenReady = false
                        }
                        DetailInlineTapAction.RESUME -> {
                            if (transferred) retryTick++
                            userStartedState = true
                            muted = false
                            if (capped) {
                                player?.seekTo(0L)
                                capped = false
                            }
                            playing = true
                            player?.playWhenReady = true
                        }
                    } } }
                    )
                }
                .testTag("detail-inline-tap")
                .semantics {
                    role = Role.Button
                    contentDescription = if (started && playing) {
                        "Pause preview"
                    } else {
                        "Play preview inline"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Centre stays clear: buffering rides beside the title.
        }
        DoubleTapRipple(
            com.raddstream.app.player.PlayerUiState(ripple = inlineRipple),
        )
        // Subtle top + bottom gradient scrims so back arrow, play ring,
        // timestamps, scrubber, and fullscreen stay legible on bright frames.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(64.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                    ),
                ),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(84.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                ),
        )
        // One loader only: the centre Loading. No second pill.
        // Exact player layout (screenshot 26 Dec): top-right
        // CC/settings/share/dots, centre -10/play/+10/next,
        // bottom time/seek/fullscreen. Back stays top-left.
        if (inlineControlsVisible) Box(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth()
                .testTag("detail-player-centre-row"),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(
                enabled = !centreLoading && !inlineError,
                onClick = {
                    if (!started) {
                        started = true; userStartedState = true; muted = false; playing = true
                    } else if (playing) {
                        playing = false; player?.playWhenReady = false
                    } else {
                        userStartedState = true; muted = false
                        if (capped) { player?.seekTo(0L); capped = false }
                        playing = true; player?.playWhenReady = true
                    }
                },
                modifier = Modifier.size(64.dp).border(RaddTokens.Border.Emphasis, Color.White, CircleShape) // token-exempt: mockup white outline
                    .testTag("detail-inline-playpause")
                    .semantics {
                        contentDescription = when {
                            centreLoading -> "Loading"
                            started && playing -> "Pause"
                            else -> "Play"
                        }
                    },
            ) {
                AnimatedContent(
                    targetState = centreLoading,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) },
                    label = "detail-inline-play-loader",
                ) { loading ->
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { // token-exempt: centre disc seat
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(RaddTokens.Spinner.Append)
                                    .testTag(if (nextLoading) "detail-next-loading" else "detail-play-loading"),
                                color = Color.White,
                                strokeWidth = RaddTokens.Spinner.StrokeLarge,
                            )
                        } else {
                            Icon(
                                painterResource(
                                    if (started && playing) R.drawable.ic_player_pause
                                    else R.drawable.ic_player_play_filled,
                                ),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp), // token-exempt: mockup play glyph
                            )
                        }
                    }
                }
            }
        }
        if (inlineError) {
          Text(
            text = "Couldn't play this copy. Try again or change quality.",
            color = Color.White,
            fontSize = brandSp(14),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 116.dp) // token-exempt: above retry row
                .background(Color.Black.copy(alpha = 0.55f), RaddTokens.Shape.Card)
                .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm)
                .testTag("detail-inline-error"),
          )
          Row(
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 62.dp), // token-exempt: coming-soon above bottom row
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(
                onClick = onOpenPlayerSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .testTag("detail-inline-change-quality")
                    .semantics { contentDescription = "Change quality" },
            ) {
                Text("Change quality", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            TextButton(
                onClick = {
                    inlineError = false
                    firstFrameRendered = false
                    // Retry same copy at the place it failed, not seed.
                    positionMs = positionMs.coerceAtLeast(0L)
                    durationMs = previewNow.durationMs.coerceAtLeast(0L)
                    bufferedMs = 0L
                    draggingTargetMs = null
                    playing = true
                    retryTick++
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f), CircleShape)
                    .testTag("detail-inline-retry")
                    .semantics { contentDescription = "Retry" },
            ) {
                Text(
                    text = stringResource(R.string.detail_try_again),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            }
          }
        }
        Row( // portrait: bottom controls always show, only centre hides
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f).fillMaxWidth()
                .height(54.dp).padding(start = 12.dp, end = 4.dp, bottom = 6.dp) // token-exempt: 48dp row + 6dp bottom, one baseline
                .testTag("detail-player-bottom-row"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = detailDurationLabel(
                    seekbarDisplayPositionMs(draggingTargetMs ?: positionMs, durationMs),
                    durationMs,
                ),
                color = Color.White, fontSize = brandSp(11), lineHeight = brandSp(12),
                fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(playerTimeSeatWidth(durationMs)).testTag("detail-inline-time"),
            )
            val seekPlayerNow by rememberUpdatedState(player)
            val seekDurationNow by rememberUpdatedState(durationMs)
            BoxWithConstraints(
                modifier = Modifier.weight(1f).height(48.dp).padding(horizontal = 4.dp) // token-exempt: seek fits, no dead gap
                    // Drag exact (27 Dec 2026): tap AND drag map x to
                    // this title's own duration, preview while
                    // dragging, commit the exact target on release.
                    // Stable pointerInput: duration/player read via
                    // rememberUpdatedState, never restart mid-drag.
                    .pointerInput(identityKey) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val dur = seekDurationNow
                            if (dur <= 0L || size.width <= 0) return@awaitEachGesture
                            down.consume()
                            fun targetFor(x: Float): Long = scrubberDragTargetMs(
                                xPx = x,
                                downXPx = down.position.x,
                                trackWidthPx = size.width.toFloat(),
                                durationMs = seekDurationNow,
                                startPositionMs = positionMs,
                                thumbInsetPx = 5.5.dp.toPx(), // token-exempt: knob inset
                            )
                            var latestTarget = targetFor(down.position.x)
                            draggingTargetMs = latestTarget
                            var released = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    latestTarget = targetFor(change.position.x)
                                    change.consume()
                                    if (!change.pressed) { released = true; break }
                                    draggingTargetMs = latestTarget
                                }
                            } finally {
                                draggingTargetMs = null
                                if (released) {
                                    seekPlayerNow?.seekTo(latestTarget)
                                    inlineSeekHold[0] = latestTarget
                                    inlineSeekHold[1] = android.os.SystemClock.elapsedRealtime()
                                    positionMs = latestTarget
                                    userStartedState = true
                                }
                            }
                        }
                    }
                    .testTag("detail-inline-seek"),
                contentAlignment = Alignment.CenterStart,
            ) {
                val ownPositionMs = seekbarDisplayPositionMs(draggingTargetMs ?: positionMs, durationMs)
                val fraction = scrubberFraction(ownPositionMs, durationMs)
                val bufferedFraction = scrubberFraction(
                    seekbarDisplayBufferedMs(bufferedMs, ownPositionMs, durationMs),
                    durationMs,
                )
                Box(Modifier.offset(x = 12.dp / 2).width(scrubberFillWidth(maxWidth, 1f, 12.dp)).height(RaddTokens.ProgressBar.Poster).background(Color.White.copy(alpha = 0.35f))) // token-exempt: seek line knob inset
                Box(Modifier.offset(x = 12.dp / 2).width(scrubberFillWidth(maxWidth, bufferedFraction, 12.dp)).height(RaddTokens.ProgressBar.Poster).background(Color.White.copy(alpha = 0.65f))) // token-exempt: buffered line knob inset
                Box(Modifier.offset(x = 12.dp / 2).width(scrubberFillWidth(maxWidth, fraction, 12.dp)).height(3.dp).background(Color.White)) // token-exempt: jade seek knob inset
                // Knob sibling, centre on the fraction point via the
                // same clamped helper landscape uses — as a child of
                // the fill it sat half a knob left of the fill end.
                Box(Modifier.offset(x = scrubberThumbOffset(maxWidth, fraction, 12.dp)).size(12.dp).background(Color.White, CircleShape).testTag("detail-inline-seek-knob")) // token-exempt: knob
            }
            IconButton(onClick = { transferToFullscreen() }, modifier = Modifier.size(48.dp).testTag("detail-inline-fullscreen").semantics { contentDescription = "Fullscreen" }) {
                Icon(painterResource(R.drawable.ic_player_fullscreen), contentDescription = null, tint = Color.White)
            }
        }
    }
}


/**
 * Fullscreen-button gate (24 Dec 2026): only the Fullscreen/Play
 * BUTTONS enter the landscape player — opening Detail and tapping
 * the inline video never navigate fullscreen. While the optimistic
 * header is still loading the button queues in the ViewModel and
 * fires when the layout lands; a known-unplayable title, a
 * kids-blocked title, or panel play-off stays honestly dead. Pure.
 */
internal fun detailHeroTapEnabled(
    playEnabled: Boolean,
    optimisticLoading: Boolean,
    kidsBlocked: Boolean,
    playFeatureShown: Boolean,
): Boolean = playFeatureShown && !kidsBlocked && (playEnabled || optimisticLoading)

/**
 * b3729 One Piece truth: the season words the meta line may claim,
 * from the seasons actually on this page (the dropdown's own list) —
 * never the highest season number. A lone Season 21 slice reads
 * "Season 21", not "21 seasons" (only one season is here) and not
 * "1 season" (which hides which one); sparse seasons read
 * "N seasons here"; a complete run reads "N seasons". Pure.
 */
internal fun detailSeasonMetaLabel(seasonNumbers: List<Int>): String? {
    val numbers = seasonNumbers.distinct().sorted()
    if (numbers.isEmpty()) return null
    if (numbers.size == 1) {
        return if (numbers.first() > 1) "Season ${numbers.first()}" else "1 season"
    }
    val complete = numbers.first() == 1 &&
        numbers.size.toLong() == numbers.last().toLong() - numbers.first().toLong() + 1L
    return if (complete) "${numbers.size} seasons" else "${numbers.size} seasons here"
}

/**
 * P1-8 (Nov 2026): the hero's meta line, built once and shared by the
 * full-bleed overlay and the no-backdrop poster header — the two must
 * never drift apart. Pure so the meta rules are testable without a
 * device. A series is "Series · N Seasons": no runtime (a series has
 * no single runtime) and no resolution (resolution belongs in the
 * quality row only — the old line duplicated the QualitySelector two
 * modules down). A movie keeps its runtime. [quality] is retained
 * for API compatibility (callers still pass it) and ignored: the
 * picked band lives in the Video row, never in this line.
 */
/**
 * 3834 Lane C: "12 Nov 2026" from a proven ISO date, else null.
 * Invalid/free-text/future-impossible values never print — the meta
 * line falls back to the guarded year. Pure.
 */
internal fun releaseDateLabel(releaseDate: String?): String? {
    val parts = releaseDate?.trim()?.split("-") ?: return null
    if (parts.size != 3) return null
    val year = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val day = parts[2].toIntOrNull() ?: return null
    val cal = java.util.Calendar.getInstance()
    val currentYear = cal.get(java.util.Calendar.YEAR)
    if (year !in 1900..currentYear || month !in 1..12 || day !in 1..31) return null
    // 3849: a future date this year is not a release date yet.
    val thisMonth = cal.get(java.util.Calendar.MONTH) + 1
    val todayDay = cal.get(java.util.Calendar.DAY_OF_MONTH)
    if (year == currentYear && (month > thisMonth || (month == thisMonth && day > todayDay))) return null
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    // Reject impossible days (31 Feb) without a calendar dependency.
    val maxDay = when (month) {
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
    if (day > maxDay) return null
    return "$day ${months[month - 1]} $year"
}

/** Scroll identity for Detail: same work, same scroll (see call site). */
internal fun detailListStateKey(post: PostDetail): String =
    post.workRef?.takeIf { it.isNotBlank() }
        ?: "${post.displayTitle.trim().lowercase()}|${post.year ?: ""}"

/**
 * 3864: Detail opened scrolled past a blank hero when a sibling post
 * of the same work (same scroll key) replaced the page. Reset only
 * on a real-id -> different-real-id change; optimistic id-0 -> real
 * id is the same page resolving and must not jump.
 */
internal fun shouldResetDetailScroll(previousId: Int, newId: Int): Boolean =
    newId > 0 && previousId != newId

/** APK4510: Similar scrolls once per new tap, never on recomposition/return. */
internal fun shouldAutoScrollSimilar(handledSignal: Int, signal: Int, hasSimilar: Boolean): Boolean =
    hasSimilar && signal > 0 && signal > handledSignal

/**
 * 3872: the year the site itself filed in the title — "Signal (2016)
 * Korean Series" — when it is a plausible release year. Scrape-default
 * rows carry year=current year (2026 shown everywhere) while the title
 * suffix still names the real year; that suffix is proven metadata in
 * hand, never a guess. Pure.
 */
internal fun titleYearLabel(title: String?, currentYear: Int): String? =
    Regex("""\(((?:19|20)\d{2})\)""")
        .findAll(title.orEmpty()).lastOrNull()
        ?.groupValues?.get(1)?.toIntOrNull()
        ?.takeIf { it in 1900..currentYear }?.toString()

/**
 * 3872: meta year/date with the scrape-default guard — when the year
 * field (or release date) claims the CURRENT year but the title suffix
 * names an older year, the title year paints. A real current-year
 * release (title year == current, or no title year) is untouched.
 */
internal fun detailYearOrDateLabel(
    title: String?, year: Int?, releaseDate: String?, yearLabel: String?,
    currentYear: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
): String? {
    val titleYear = titleYearLabel(title, currentYear)
    val dateLabel = releaseDateLabel(releaseDate)
    val claimsCurrent = year == currentYear ||
        dateLabel?.endsWith(currentYear.toString()) == true
    if (titleYear != null && claimsCurrent && titleYear != currentYear.toString()) {
        return titleYear
    }
    return dateLabel ?: yearLabel
}

/**
 * APK4740: the date/year for the season on screen, never season
 * 1's. Season option own air_date/year first, then guide episode
 * air dates for that season, then the row season_year when it
 * names this season. A later season with no proven own date
 * shows NO date rather than the family (season 1) date; season 1
 * and movies keep the family date rule.
 */
internal fun detailSeasonYearOrDateLabel(
    post: PostDetail,
    seasonNumber: Int?,
    currentYear: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
): String? {
    val season = seasonNumber?.takeIf { it > 0 }
        ?: post.openSeason?.takeIf { it > 0 }
        ?: post.seasonNumber?.takeIf { it > 0 }
    if (season == null) {
        return detailYearOrDateLabel(post.title, post.year, post.releaseDate, post.yearLabel, currentYear)
    }
    val option = post.seasonOptions.orEmpty()
        .firstOrNull { it.seasonNumber == season }
    val guideDate = post.episodeGuide
        .filter { it.season == season }
        .mapNotNull { it.airDate?.trim()?.takeIf { d -> d.isNotBlank() } }
        .minOrNull()
    val ownDate = option?.airDate?.takeIf { it.isNotBlank() } ?: guideDate
    val ownYear = option?.year
        ?: ownDate?.take(4)?.toIntOrNull()
        ?: post.seasonYear?.takeIf {
            post.openSeason == season || post.seasonNumber == season
        }
    if (ownDate != null || ownYear != null) {
        return detailYearOrDateLabel(
            post.title, ownYear, ownDate,
            // Lane A: never next year's season. The guarded label
            // hides a future own date instead of painting it.
            com.raddstream.app.network.models.displayYearLabel(
                ownYear, currentYear, ownDate,
            ),
            currentYear,
        )
    }
    // No own proof: only season 1 may wear the family date.
    return if (season == 1) {
        detailYearOrDateLabel(post.title, post.year, post.releaseDate, post.yearLabel, currentYear)
    } else {
        null
    }
}

internal fun detailMetaParts(post: PostDetail, seasonCount: Int, matchPercent: Int? = null, quality: String? = null, seasonLabel: String? = null, seasonNumber: Int? = null): List<String> =
    listOfNotNull(
        // REA #2 (Netflix, Nov 2026): the Match % leads the line — "97%
        // Match · 2023 · Series" — and only when a row scored this title.
        // Null means no score: the line is exactly as before. What the
        // % means lives in the Details block ("How we compute Match %").
        matchPercent?.let { "$it% Match" },
        // Spacious pass (Dec 2026): the ★ rating folds into this line —
        // "★7.4 · 2026 · 1h 42m" — so the title block keeps one row
        // instead of two and the pill stands alone below it. No rating
        // recorded means no star, never "★ 0.0".
        post.displayRatingOrNull?.let { "★$it" },
        // M3 (home review, Nov 2026): the year comes from [Post.yearLabel],
        // the guarded choke point — the old inline `takeIf { it > 0 }`
        // let an impossible year straight onto the header.
        detailSeasonYearOrDateLabel(post, seasonNumber),
        // Detail review (Nov 2026, P1): "Movie" adds nothing — the page
        // IS a movie. Any other type word stays: a series is named by
        // its type here and counted by its seasons below.
        post.typeLabel?.takeIf { it != "Movie" } ?: if (post.isAnimated == true) "Animation" else null,
        // P1-8: a runtime next to a season count is wrong — a series
        // has no single runtime — so only a movie (no seasons) paints
        // one. Language is NOT in this line: it lives in the Details
        // block's Languages row, where a viewer goes to change it.
        if (seasonCount == 0) formatRuntimeMinutes(post.runtimeMinutes) else null,
        if (seasonCount > 0) seasonLabel ?: "$seasonCount ${if (seasonCount == 1) "season" else "seasons"}" else null,
        // User words only: "1080p", never server truth jargon
        // ("1080p proven" — Limrun). Strip it even if embedded.
        post.qualityMax?.let { cleanQualityBadge(it) },
    )

/** Poster art for the hero loading slot; null when the title has none. Pure. */
internal fun detailHeroPlaceholderUrl(post: PostDetail): String? =
    // APK4809 blank hero: raw posterUrl could be blank/placeholder
    // while a real backdrop sat unused. Same filtered candidates
    // the hero art cycles, so placeholder and hero agree.
    detailPosterCandidates(post).firstOrNull()

/**
 * Hero placeholder: the tapped poster, crop-filled and dimmed, so the
 * first Detail frame is artwork over gradient — never the black
 * 00:00-style void. No poster means the branded fallback card.
 * With art, the placeholder paints no title (DetailTitleBlock
 * below is the one title). With NO art at all the fallback
 * names the title over the branded gradient — a bare mark on
 * a dark void read as a broken empty hero (APK4753 golden);
 * the Play disc now sits bottom-left, clear of the centre.
 */
/**
 * Bottom clearance for the hero placeholder title/spinner. In the
 * hero slot the before-play row (54dp: time, seek, fullscreen)
 * paints over the placeholder, so bottom = Md put the title
 * straight over the time label and the spinner over fullscreen.
 * 62dp is the same above-the-bottom-row line the inline Retry
 * uses. The More sheet's small poster has no such row and keeps
 * the Md inset. Pure, so the clearance is pinned in a test.
 */
internal fun detailHeroPlaceholderBottomPaddingDp(clearBottomRow: Boolean): Int =
    if (clearBottomRow) 62 else 12

@Composable
private fun DetailHeroPosterPlaceholder(
    post: PostDetail,
    clearBottomRow: Boolean = false,
) {
    // APK4886 black hero: the old placeholder retried the same
    // poster image inside itself, so a slow/dead backdrop sat as a
    // black void for seconds. Branded jade gradient + R + title
    // paints in the first frame; real art replaces it on load.
    Box(
        Modifier.fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ),
            )
            .clearAndSetSemantics { }
            .testTag("detail-hero-placeholder"),
    ) {
        Text(
            text = "R",
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            fontSize = com.raddstream.app.ui.theme.brandSp(64),
            fontWeight = FontWeight.ExtraBold,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            modifier = Modifier.align(Alignment.Center),
        )
        Text(
            text = detailDisplayTitle(post),
            color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart)
                .padding(
                    start = RaddTokens.Space.Gutter,
                    end = 96.dp, // token-exempt: clear of seek/fullscreen row
                    bottom = detailHeroPlaceholderBottomPaddingDp(clearBottomRow).dp,
                ),
        )
        CircularProgressIndicator(
            modifier = Modifier.align(Alignment.BottomEnd)
                .padding(
                    end = RaddTokens.Space.Md,
                    bottom = detailHeroPlaceholderBottomPaddingDp(clearBottomRow).dp,
                )
                .size(RaddTokens.Spinner.Inline),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = RaddTokens.Spinner.StrokeInline,
        )
    }
}

/**
 * Clean meta chips for the hero: language truth first (same words as
 * the card badge the viewer tapped), then the existing meta parts
 * (rating, year, type, runtime/season, quality). One fact per chip,
 * never a joined sentence, never language/season baked into the title.
 * Pure.
 */
internal fun detailMetaChips(
    post: PostDetail,
    seasonCount: Int,
    matchPercent: Int? = null,
    quality: String? = null,
    seasonLabel: String? = null,
): List<String> {
    val language = WireText.cardBadgeLabel(
        audioLanguages = listOf(post.language),
        englishSubtitled = post.englishSubtitled,
        originalLanguages = listOf(post.originalLanguage),
    )
    return (listOfNotNull(language) +
        detailMetaParts(post, seasonCount, matchPercent, quality, seasonLabel))
        .distinct()
}

/** More Like grid rows: 3 poster columns, capped at 4 rows. Pure. */
internal fun <T> moreLikeGridRows(items: List<T>, columns: Int = 3, maxItems: Int = 12): List<List<T>> =
    items.take(maxItems).chunked(columns.coerceAtLeast(1))

/**
 * Detail review (Nov 2026, P1): the title + meta + included pill +
 * rating + genre chips, shared by the full-bleed hero overlay and the
 * no-backdrop poster header — one block, two placements, so a fix to
 * the meta or the chips lands in both.
 */
@Composable
private fun DetailTitleBlock(
    post: PostDetail,
    seasonIdentity: Int? = null,
    seasonCount: Int,
    seasonLabel: String? = null,
    includedPill: String?,
    modifier: Modifier = Modifier,
    /** Screenshot-fix D1 (2026-11-16): the hero caps at two lines — see [DetailHeroSection]. */
    titleMaxLines: Int = 3,
    /** REA #2: the "97% Match" for this title, or null when no row scored it. */
    matchPercent: Int? = null,
    /** S2 (round 2): the picked quality band for the meta line ("1080p" / "Auto · up to 4K"), null when the title has no quality options. */
    quality: String? = null,
    /** True over hero art: title/meta carry a soft shadow over bright backdrops. */
    onArtwork: Boolean = false,
) {
    val textShadow = if (onArtwork) RaddTokens.Elevation.TextShadow.HeroTitle else null
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
        // Robo run 3: this title text is identical to the bar title above
        // it, so the big title carries its own spoken name.
        // Detail redesign (Nov 2026): the painted title is the cleaned
        // one — the server's display title when it sent one, else the
        // clean title with its year/language/type suffix stripped, so
        // "No Hard Feelings (2023) English Movie" paints as
        // "No Hard Feelings" above a meta line that already states them.
        // Season-search identity: opened from a Season 2 card (or
        // switched in the family rail), the header says so —
        // "Breaking Bad — Season 2", never a bare title that could
        // be any season.
        val titleText = detailDisplayTitle(post) // season lives in dropdown/meta, title never mutates
        // Audit Q11 (Dec 2026): a long hero title shrinks 1–2 steps when it
        // does not fit the 2-line cap, so it keeps its ending ("…Castle of
        // the Undersea Devil") instead of truncating to "…". The floor is two
        // 0.85 steps below the design size, so the shrink can move at most
        // twice; the ellipsis stays as the last resort below it. The house
        // pattern (NavGraph's bottom-nav label): a guarded state change that
        // can only move one way, so it can never loop — and the state is
        // keyed on the title, the line cap and the font scale, so a new title
        // or a font-scale change restores the design size instead of keeping
        // a stale shrink.
        // Lane4: over backdrop headlineMedium (28sp) not displaySmall
        // (36sp) — smaller Detail font, backdrop stays visible.
        // Screens batch: one hero title size on art or not — 36sp
        // displaySmall shouted over the poster-first page.
        val titleStyle = MaterialTheme.typography.headlineMedium.copy(fontSize = brandSp(18), lineHeight = brandSp(22))
        val titleMinFontSize = titleStyle.fontSize * 0.85f * 0.85f
        val fontScale = LocalDensity.current.fontScale
        var titleFontSize by remember(titleText, titleMaxLines, fontScale) {
            mutableStateOf(titleStyle.fontSize)
        }
        Text(
            text = UserWords.breakableTitle(titleText),
            style = titleStyle.copy(shadow = textShadow),
            fontSize = titleFontSize,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = titleMaxLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (result.hasVisualOverflow && titleFontSize > titleMinFontSize) {
                    val shrunk = titleFontSize * 0.85f
                    titleFontSize = if (shrunk < titleMinFontSize) titleMinFontSize else shrunk
                }
            },
            // 3849: start inset — bold display glyphs clipped first letter
            // (Poison -> OISON) at the column edge.
            modifier = Modifier.fillMaxWidth().padding(start = RaddTokens.Space.Micro, end = RaddTokens.Space.Sm)
                .semantics { contentDescription = "Title: $titleText" },
        )
        // Mockup Detail meta: year \u00b7 \u2605rating \u00b7 duration \u00b7 genres.
        // No age field exists in the wire, so none is invented.
        // Language/quality/season/Match/VIP have their own places below.
        val metaLine = detailV6MetaLine(
            yearLabel = detailSeasonYearOrDateLabel(post, seasonIdentity),
            genre = detailGenreChips(post.genreList).firstOrNull()
                ?: post.genreList.firstOrNull(),
            rating = post.displayRatingOrNull,
        )
        if (metaLine.isNotEmpty()) {
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = brandSp(12), lineHeight = brandSp(16),
                    shadow = textShadow,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth().padding(end = RaddTokens.Space.Sm),
            )
        }
        // P1-8 (Nov 2026): the genre chips are gone from the hero —
        // chips on a backdrop read as a filter affordance, and the
        // hero already says what the title is. Genres live in the
        // Details block now, with the Languages row.
    }
}

// P1-8 (Nov 2026): GenreChipsRow is gone with the hero chips —
// genres live in the Details block now, as wrapping chips with no
// scroll and no fade. Its 22dp fade tag goes with it.
@Composable
private fun PosterHeader(
    post: PostDetail,
    seasonIdentity: Int? = null,
    /** Seasons, for a series — 0 for a movie, which has none to count. */
    seasonCount: Int = 0,
    seasonLabel: String? = null,
    /** What this viewer can watch of this title, as a pill — null when it has no prints. */
    includedPill: String? = null,
    /** REA #2: the "97% Match" for this title, or null when no row scored it. */
    matchPercent: Int? = null,
    /** S2 (round 2): the picked quality band for the meta line, null when the title has no quality options. */
    quality: String? = null,
    /** Round-6 motion: the shared-element key + scopes for the poster. Null until the infra lands. */
    sharedElementKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    /** Owner tap-to-play: poster tap starts the title (fullscreen landscape player), same door as Play. */
    onPlayPrimary: (() -> Unit)? = null,
    playEnabled: Boolean = false,
    playLoading: Boolean = false,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
        // The poster's own colour, sampled once it loads: a 1dp border in the
        // artwork accent frames the poster in its own palette. No bitmap yet
        // (still loading, gated, or failed) means no accent sample — but the
        // frame is still there, in the neutral outlineVariant, so the poster
        // always reads as a defined card against the dark background instead
        // of a flat rectangle that blends into it (Robo run 6: the unloaded
        // poster's image contrast, 1.33). A neutral frame is not a fake
        // accent sample: it claims no colour from the artwork.
        // Poster parity (b3718 regression): the same candidate chain
        // as PosterCard (poster -> backdrops), keyed on identity +
        // candidates. Before, this header tried the poster alone —
        // and keyed its bitmap/logo state on post.id alone, so an
        // id-0 sentinel title inherited the previous title's
        // exhausted/white-logo state and never retried its own art.
        val posterCandidates = detailPosterCandidates(post)
        var posterIndex by remember(post.id, post.workRef, posterCandidates) {
            mutableIntStateOf(0)
        }
        var posterBitmap by remember(post.id, post.workRef, posterCandidates) {
            mutableStateOf<android.graphics.Bitmap?>(null)
        }
        // Frame-audit H2 (29 Nov 2026): white-background logo art never
        // renders as a poster — sampled on arrival, advances to the
        // next candidate, and only the last one falls back to the
        // dark branded placeholder instead of a blank white tile.
        var whiteLogoArt by remember(post.id, post.workRef, posterCandidates) {
            mutableStateOf(false)
        }
        val posterAccent = rememberArtworkAccent(posterBitmap)
        // Round-6 motion: the no-backdrop poster's shared element —
        // the same key as the backdrop, so whichever hero image is
        // shown is the transition's destination. A no-op until the
        // infra lands.
        val posterSharedElement = heroSharedElementModifier(
            key = sharedElementKey,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
        Box(
            modifier = Modifier
                .width(CardGeometry.DETAIL_POSTER_WIDTH_DP.dp)
                .aspectRatio(CardGeometry.POSTER_ASPECT)
                .clip(RaddTokens.Shape.Poster)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = RaddTokens.Border.Hairline,
                    color = if (posterBitmap != null) posterAccent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
                    shape = RaddTokens.Shape.Poster,
                )
                .then(posterSharedElement)
                .then(
                    if (onPlayPrimary != null) {
                        Modifier
                            .clickable(
                                enabled = playEnabled && !playLoading && !post.isFutureDated,
                                onClick = onPlayPrimary,
                            )
                            .semantics {
                                role = Role.Button
                                contentDescription = when {
                                    post.isFutureDated -> "Coming soon"
                                    playLoading -> "Loading"
                                    else -> "Play"
                                }
                            }
                            .testTag("detail-poster-tap-play")
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            val usablePoster = posterCandidates.getOrNull(posterIndex)
            if (usablePoster != null && !whiteLogoArt) {
                CatalogImage(
                    url = usablePoster,
                    contentDescription = "${detailDisplayTitle(post)} poster",
                    modifier = Modifier.fillMaxSize(),
                    // Light cache: slot is ~100dp; Rail 360px is the exact
                    // tapped-tile bitmap — instant reuse, no re-download/decode.
                    surface = ImageSurface.Rail,
                    // Video-audit #32 class (Nov 2026, same fix as
                    // SearchResultRow): no monogram — the title block
                    // beside the poster already carries the title, so
                    // the fallback paints the mark only.
                    // Video audit issue 27 reconciled with frame-audit
                    // H1: a backdrop filed as this poster fits over its
                    // blurred fill, never centre-cropped to a fragment.
                    slotAspect = CardGeometry.POSTER_ASPECT,
                    fitWideArt = false, // no blurred second copy
                    fallbackLabel = null,
                    onBitmap = { bitmap ->
                        val bad = bitmap?.let { isWhiteLogoArt(it) || isPlaceholderHeroArt(it) } ?: false
                        if (bad && posterIndex < posterCandidates.lastIndex) {
                            posterBitmap = null
                            posterIndex++
                        } else {
                            posterBitmap = bitmap
                            whiteLogoArt = bad
                        }
                    },
                    // Fast advance like PosterCard while a next
                    // candidate waits; full silent budget on the last.
                    maxAutoRetries = if (posterIndex < posterCandidates.lastIndex) 1 else MAX_IMAGE_AUTO_RETRIES,
                    delayedRetryEnabled = posterIndex >= posterCandidates.lastIndex,
                    loadingDeadlineMs = if (posterIndex < posterCandidates.lastIndex) 4_000 else IMAGE_LOADING_DEADLINE_MS,
                    onLoadFailed = { if (posterIndex < posterCandidates.lastIndex) posterIndex++ },
                    // Frame-audit H1 (29 Nov 2026): a backdrop filed
                    // as a poster centre-crops to fill this 2:3 slot —
                    // the old fitted strip read as a broken 16:9 strip.

                    // S5: the loading slot paints in the poster's own
                    // accent, like the rail tiles — the accent is already
                    // sampled here for the border. Revyl 3395 (f6): only
                    // once a bitmap has actually landed. Before that the
                    // accent is just the brand floor, and passing the floor
                    // as the tint paints a bare flat block with no mark
                    // whenever the fetch stalls — the same blank-green
                    // tile the rails showed. No bitmap yet means no tint:
                    // the slot shows the branded mark instead, the same
                    // no-bitmap-no-accent rule the border above follows.
                    accentTint = if (posterBitmap != null) posterAccent else null,
                )
            } else {
                ImageFallbackCard(
                    modifier = Modifier.fillMaxSize(),
                    // Video-audit #32 class (Nov 2026, same fix as
                    // SearchResultRow): no monogram — the title block
                    // beside the poster already carries the title, so
                    // the fallback paints the mark only.
                    label = null,
                )
            }
            if (post.isFutureDated) {
                Row(
                    modifier = Modifier.clip(RaddTokens.Shape.Pill)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                        .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RaddTokens.Shape.Pill)
                        .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm)
                        .testTag("detail-poster-header-coming-soon"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    Text("Coming soon", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    comingSoonDateLabel(post)?.let { date ->
                        Text(date, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            } else if (onPlayPrimary != null) {
                // Same big Play disc as the main poster surface — the
                // panel poster-header branch must not shrink Play.
                // Lane C2: visible Play word under the disc too.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    Box(
                        modifier = Modifier.size(52.dp) // token-exempt: mockup big centre Play disc
                            .clip(CircleShape)
                            .background(
                                if (playEnabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            )
                            .testTag("detail-poster-header-play"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(RaddTokens.Spinner.Standard)
                                    .testTag("detail-play-loading"),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = RaddTokens.Spinner.StrokeInline,
                            )
                        } else {
                            Icon(
                                painterResource(R.drawable.ic_player_play_filled),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(36.dp), // token-exempt: mockup big Play glyph
                            )
                        }
                    }
                    // Paint-only caption, same rule as the hero
                    // label: the poster Box above is this branch's
                    // one Play semantics node, so this visible
                    // "Play" word must not add a second one.
                    Box(
                        modifier = Modifier
                            .testTag("detail-poster-header-play-label")
                            .clearAndSetSemantics { }
                            .clip(RaddTokens.Shape.Pill)
                            .background(com.raddstream.app.ui.theme.RaddDownloadPill.copy(alpha = 0.78f))
                            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xs),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Play",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Detail review (Nov 2026, P1): the title block is shared with
        // the full-bleed hero overlay — one block, two placements.
        DetailTitleBlock(
            post = post,
            seasonIdentity = seasonIdentity,
            seasonCount = seasonCount,
            seasonLabel = seasonLabel,
            includedPill = includedPill,
            matchPercent = matchPercent,
            quality = quality,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Detail review (Nov 2026, P1): one 40dp translucent circular target
 * for the transparent top bar — the same scrim-circle pattern the
 * season header's download button uses, so the back and More icons
 * read over any hero artwork.
 */
@Composable
private fun DetailTopBarTarget(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Detail review (Nov 2026, P1): the 48dp touch-target floor — the
    // back and More targets were 40dp circles. The floating bar over
    // the hero has room for the full floor, so there is no exception
    // to record here.
    // MM UI/UX top-10 #4 (Dec 2026): the glass circle — a 44dp disc in
    // white 10% with a 1dp white 12% rim, the reference site's glass
    // action button, inside the 48dp touch target (the Pick 3 pattern:
    // the disc reads smaller than the target it sits in). The old
    // scrim-60% disc is gone: glass reads as glass over artwork, scrim
    // reads as a hole. Back, More, Save, Follow and Dislike all ride this
    // one target, so the bar stays one treatment.
    Box(
        modifier = Modifier.size(RaddTokens.Touch.MinTarget),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(RaddTokens.Component.DetailTopBarGlassDiscSize)
                .clip(CircleShape)
                .background(Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(onClick = onClick, modifier = Modifier.size(RaddTokens.Touch.MinTarget)) {
                content()
            }
        }
    }
}

/**
 * P2 (Nov 2026): the hero Download pill's spoken name is the full cost
 * label ("Download · 720p · 1.3 GB") while its visible verb is the short
 * "Download" — so tests scope to it by tag instead of by what it says.
 * The utility row's Download mirror is gone (Dec 2026): one Download
 * action on the page, the pill.
 */
internal const val PrimaryDownloadPillTag = "primary-download-pill"
internal const val PrimaryPlayPillTag = "primary-play-pill"

/**
 * Test tag for [DetailContent]'s LazyColumn. P1-8 resume (Nov 2026):
 * the genres test used to scroll by index on onRoot() — but the root
 * is a 320×470 wrapper with 1 child, not the list, so
 * performScrollToIndex could never reach the Details item (Android
 * 45810913696, 45814176899, 45822497145: "Failed to scroll to index 6,
 * the node is missing"). The repo's own deterministic pattern
 * (PickThreeVisitTest, SearchPagingTest, LiveTvMockupTest) scrolls the
 * list itself by tag, so the tag lives here.
 */
internal const val DetailContentListTag = "detailContentList"

/**
 * P0-8 (Nov 2026): exactly ONE primary CTA. Play takes the wider share
 * of the row (filled jade) and Download sits beside it as a tonal pill
 * (Disney+ shape) — the old two stacked full-width buttons made
 * two "primaries" and pushed the synopsis below the fold. Play morphs
 * while it resolves: Play → indeterminate spinner reading "Finding
 * the best stream…" → playback (Netflix-style). The fake determinate
 * arc (0.20/0.55/0.85 stages) and its stage-label row are gone — the
 * numbers were stages, not progress — and there is no separate label
 * row: the label lives inside the morphing button. The helper hints
 * under the buttons are gone too; only the reason a greyed button is
 * greyed still shows, as one line under that button (the dead-end
 * reason under Play is the F-12 handling, kept). The quality choice
 * lives in the selector above, never here — both buttons act on the
 * picked band. A dead end greys Play, says why in plain words, and
 * offers [Try again] — the viewer is never left at a wall with no way
 * out. Play reads "Resume…" while a resume exists; Restart lives in
 * the top-bar overflow. The name stays `PrimaryActions` and both
 * buttons keep `heightIn(min = 48.dp)`: SkeletonParityTest reads the
 * source for both.
 *
 * P2 (Nov 2026): the Download pill is the narrow share of the row, so
 * the full cost label ("Download · 1080p · 1.3 GB") never fits it — it
 * wrapped mid-word ("Down / load…"). The pill shows the short verb
 * only ("Download", or "Downloaded" once the file is on the device);
 * the band and size already ride the Video row above, and the full
 * label stays the button's spoken name, so TalkBack still hears the
 * cost. The pill is widened a little (Play 1.75f / Download 1.25f)
 * and its content padding tightened so the short label fits on one
 * line at PIXEL_5 width and at 1.3x font scale.
 */
/** Proven audio languages only: full track objects from the ladder copies. Pure. */
internal fun detailProvenAudioLanguages(options: List<QualityOption>): List<String> {
    // Lane6 chips missing root cause: server tracks=[] means
    // UNKNOWN, not none — reading audioTracks alone hid every chip
    // on unknown-track copies. The print's stored audioLanguages
    // are the same copy's language truth and ride as fallback.
    // Dual/Multi marker words are never a chip language.
    val found = WireText.normalizedLanguages(
        options.flatMap { option ->
            option.audioTracks.map { it.language } + option.audioLanguages
        },
    ).filter { it !in setOf("dual", "multi", "dual audio") }
    val rank = listOf("hindi", "urdu", "punjabi")
    return found.sortedWith(compareBy({ rank.indexOf(it).takeIf { i -> i >= 0 } ?: rank.size }, { it }))
}

/**
 * Audio proven for THIS episode only, pure: the guide primary
 * copy's track truth first (the same source [episodeSubLine]
 * reads, so the episode row and the dropdown agree), else the
 * best playable print's structured languages. Empty when the
 * episode carries no proof — the caller then names the
 * original, never a title-level catalog claim. Dual/Multi
 * marker words are not a language.
 */
internal fun episodeProvenAudioLanguages(episode: EpisodeGroup?): List<String> {
    episode ?: return emptyList()
    // Union of THIS episode's proof: guide primary copy first,
    // then every print of the episode (best first). Reading only
    // the guide (or only the best print) hid a language another
    // copy of the same episode truly carries, so it could never
    // be picked. Still episode proof only — never title level.
    val guide = WireText.normalizedLanguages(episode.guideAudioLanguages)
    val fromPrints = episode.prints
        .sortedByDescending { it.rankKey }
        .flatMap { print ->
            WireText.normalizedLanguages(
                print.languages.filter { isKnownLanguage(it.trim()) },
            )
        }
    return (guide + fromPrints).distinct()
        .filter { it !in setOf("dual", "multi", "dual audio") }
}

/** One Detail language option. [audio] is the track language a tap locks; blank = unknown Original. */
internal data class DetailLanguageChip(val label: String, val audio: String)

/**
 * Detail dropdown = audio only (owner 25 Dec 02:00-02:02 PKT).
 * Proven inside-video audio wins: a Hindi/Urdu/Punjabi dub when
 * the copy carries it, then the original language by name
 * (Chinese/Japanese/Thai/English/Russian/Italian/German/…),
 * then any other carried audio. No proven audio yet: catalog
 * audio metadata, else the original-language metadata by name,
 * else one "Original" option — audio is never None. Subtitles
 * never appear here; they live in the player CC sheet only.
 */
internal fun detailLanguageChips(
    options: List<QualityOption>,
    originalLanguage: String?,
    fallbackAudioLanguages: List<String> = emptyList(),
): List<DetailLanguageChip> {
    val proven = detailProvenAudioLanguages(options)
    val original = WireText.normalizeLanguage(originalLanguage)
    val fallback = WireText.normalizedLanguages(fallbackAudioLanguages)
        .filter { it !in setOf("dual", "multi", "dual audio") }
    val audio = (if (proven.isNotEmpty()) proven else fallback).plus(listOfNotNull(original)).distinct()
        .ifEmpty { listOfNotNull(original) }
    if (audio.isEmpty()) return listOf(DetailLanguageChip("Original", ""))
    val dubRank = listOf("hindi", "urdu", "punjabi")
    val ordered = audio.sortedWith(
        compareBy(
            { dubRank.indexOf(it).takeIf { i -> i >= 0 } ?: dubRank.size },
            { if (it == original) 0 else 1 },
            { it },
        ),
    )
    return ordered.map { DetailLanguageChip(WireText.languageDisplayName(it) ?: it, it) }
}

/**
 * Which language option paints selected. Pure. The picked audio
 * when it is an option; otherwise the first option (the dub
 * first, else the original) — the dropdown label and the sheet
 * tick always name the same audio, never None.
 */
internal fun detailLanguageChipSelected(
    chip: DetailLanguageChip,
    chips: List<DetailLanguageChip>,
    selectedAudio: String?,
): Boolean {
    val selected = WireText.normalizeLanguage(selectedAudio)
        ?.takeIf { audio -> chips.any { it.audio == audio } }
    val effective = selected ?: chips.firstOrNull()?.audio ?: return false
    return chip.audio == effective
}

/**
 * More-sheet Subtitles row value: subtitle languages the playable
 * copies actually carry (track objects first, stored subtitle
 * languages as the same copy's fallback), English first. No proven
 * subtitle language reads "None" (owner 25 Dec: None is the
 * subtitle case; audio is never None). Pure.
 */
internal fun detailMoreSheetSubtitles(options: List<QualityOption>): String {
    val playable = options.filter {
        it.winnerHandlePlayable
    }
    val found = WireText.normalizedLanguages(
        playable.flatMap { option ->
            option.subtitleTracks.map { it.language } + option.subtitleLanguages
        },
    )
    if (found.isEmpty()) return "None"
    val rank = listOf("english", "hindi", "urdu", "punjabi")
    return found
        .sortedWith(compareBy({ rank.indexOf(it).takeIf { i -> i >= 0 } ?: rank.size }, { it }))
        .joinToString(", ") { WireText.languageDisplayName(it) ?: it }
}

/**
 * Dropdown row layout. Owner 25 Dec: language + quality
 * (+ season on a series) stay in ONE row at every width and
 * font scale — the old two-then-one wrap below 420dp made
 * every normal phone read stacked, against the one-row rule.
 * Fit comes from the pill itself (small icon/chevron, label
 * wraps inside the pill, never ellipsizes) and from width
 * shared by label need, not from a second row. Pure; the
 * width/count/scale inputs stay so callers and tests keep
 * naming the case they mean.
 */
internal enum class DetailDropdownLayout { ONE_ROW, TWO_THEN_ONE }

internal fun detailDropdownLayout(
    availableWidthDp: Float,
    pillCount: Int,
    fontScale: Float,
): DetailDropdownLayout = DetailDropdownLayout.ONE_ROW

/**
 * v8 dropdown pill: icon 20dp + label + chevron, 44dp minimum
 * (heightIn, so large fonts grow it instead of clipping), dark
 * surface. One shape for Language / Quality / Season so the row
 * reads as one control family. [trailing] replaces the chevron
 * (locked-quality crown/lock door).
 */
@Composable
private fun DetailDropdownPill(
    iconRes: Int,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp) // token-exempt: v8 dropdown height
            .clip(RaddTokens.Shape.Input)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = RaddTokens.Border.Hairline,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                shape = RaddTokens.Shape.Input,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(18.dp), // token-exempt: selector fit
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = brandSp(13), lineHeight = brandSp(18),
            ),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            // Wrap, never ellipsize a control label (APK4740).
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                painterResource(R.drawable.ic_action_keyboard_arrow_down),
                contentDescription = null,
                modifier = Modifier.size(RaddTokens.Icon.Sm),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Language pill label: the selected audio, else the first option. Pure. */
internal fun detailLanguageDropdownLabel(
    chips: List<DetailLanguageChip>,
    selectedAudio: String?,
): String = chips.firstOrNull { chip ->
    detailLanguageChipSelected(chip, chips, selectedAudio)
}?.label ?: "Original"

/** Subtitles label while no minted/player track truth exists. */
internal const val DETAIL_TRACK_LOADING_LABEL = "Loading…"

/**
 * Owner 31 Dec 2026: unknown quality reads Auto and unknown audio
 * reads Original (cleaner than Loading…/not named yet); the real
 * minted/player value replaces it the moment it is known.
 */
internal const val DETAIL_UNKNOWN_QUALITY_LABEL = "Auto"
internal const val DETAIL_UNKNOWN_AUDIO_LABEL = "Original"

/**
 * Real quality only: actual playing variant height (player tracks)
 * first, then the minted/bundle copy's band. Auto/unspecified/
 * title-shaped jargon is not a quality — null reads Loading….
 * Pure.
 */
internal fun detailRealQualityLabel(playerHeight: Int?, mintedBand: String?): String? {
    // Category names, never raw heights: a 692p variant IS the
    // 720p pick and a 1040p variant IS 1080p — painting the raw
    // height read as a different quality from the one selected.
    playerHeight?.takeIf { it > 0 }?.let { height ->
        com.raddstream.app.data.QualityCategory.labelForHeight(height)
            ?.let { return upgradeBandShortName(it) }
    }
    val band = mintedBand?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    if (!Regex("""(\d{3,4}p|4k|uhd|fhd|fullhd|hd|sd)""").matches(band)) return null
    val category = com.raddstream.app.data.QualityCategory.labelOf(band) ?: band
    return upgradeBandShortName(category)
}

/**
 * Quality pill: explicit manual pick first (v97 label fix — a
 * lower inline variant / stale height painted 360/480 over a 720
 * pick), then actual height, then minted band, else Auto (owner
 * unknown label); under Auto, real height/band replaces Auto
 * when known. Pure.
 */
internal fun detailQualityPillLabel(
    selectedBand: String?,
    mintedBand: String?,
    playerHeight: Int?,
): String = selectedBand?.takeIf { it != LadderForScope.AUTO }
        ?.let { upgradeBandShortName(it) }
    ?: detailRealQualityLabel(playerHeight, null)
    ?: detailRealQualityLabel(null, mintedBand)
    ?: DETAIL_UNKNOWN_QUALITY_LABEL

/**
 * Minted copy's audio label: the pick when the minted copy proves
 * it, else its first proven language. No proven language = null
 * (Loading…), never region/card/original guess. Pure.
 */
internal fun detailMintedAudioLabel(
    selectedAudio: String?,
    mintedProvenLanguages: List<String>,
): String? {
    val proven = WireText.normalizedLanguages(mintedProvenLanguages)
        .filter { it !in setOf("dual", "multi", "dual audio") }
    if (proven.isEmpty()) return null
    val chosen = WireText.normalizeLanguage(selectedAudio)
        ?.takeIf { it in proven } ?: proven.first()
    return WireText.languageDisplayName(chosen) ?: chosen
}

/**
 * Audio pill: actual selected player track, then explicit pick,
 * then minted proven audio, else Original (owner unknown label,
 * never a guessed named language); real track replaces it. Pure.
 */
internal fun detailAudioPillLabel(
    chips: List<DetailLanguageChip>,
    selectedAudio: String?,
    explicitPick: Boolean,
    mintedProvenLanguages: List<String>,
    playerAudioLabel: String?,
): String = playerAudioLabel?.takeIf { it.isNotBlank() }
    ?: if (explicitPick) {
        WireText.languageDisplayName(selectedAudio)
            ?: detailLanguageDropdownLabel(chips, selectedAudio)
    } else {
        detailMintedAudioLabel(selectedAudio, mintedProvenLanguages)
    }
    ?: DETAIL_UNKNOWN_AUDIO_LABEL

/**
 * Language dropdown (v8): globe pill naming the selected audio;
 * tap opens a bottom sheet with every available audio language
 * as a row, selected ticked. A tap locks that audio track for
 * Play and Download (same copy, same track). Subtitles are not
 * here — player CC only. Same mockup pill/sheet geometry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailLanguageDropdown(
    chips: List<DetailLanguageChip>,
    selectedAudio: String?,
    labelOverride: String? = null,
    playerAudioLabel: String? = null,
    onSelectAudio: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSheet by remember { mutableStateOf(false) }
    // Video-first: caller passes minted/player truth or Loading…;
    // the chip guess below is only the no-override fallback.
    val label = labelOverride ?: detailLanguageDropdownLabel(chips, selectedAudio)
    val liveTrackTrimmed = playerAudioLabel?.trim()?.takeIf { it.isNotBlank() }
    val liveTrackMatchesChip = liveTrackTrimmed != null && chips.any { chip ->
        liveTrackTrimmed.equals(chip.label, ignoreCase = true) ||
            liveTrackTrimmed.startsWith("${chip.label} ", ignoreCase = true) ||
            liveTrackTrimmed.startsWith("${chip.label}(", ignoreCase = true)
    }
    // Pill/sheet truth: pill may read Original (track not confirmed)
    // while catalog chips name Hindi. Sheet must tick what pill
    // says, never a different language (screenshot 009).
    val pillMatchesChip = chips.any { chip ->
        label.equals(chip.label, ignoreCase = true) ||
            label.startsWith("${chip.label} ", ignoreCase = true) ||
            label.startsWith("${chip.label}(", ignoreCase = true)
    }
    val sheetCurrentLabel = if (liveTrackTrimmed != null) {
        liveTrackTrimmed.takeIf { !liveTrackMatchesChip }
    } else {
        label.takeIf { !pillMatchesChip }
    }
    val showLiveTrackRow = sheetCurrentLabel != null
    val selectedFill = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.primary,
        0.16f,
    )
    DetailDropdownPill(
        iconRes = R.drawable.ic_player_audiotrack,
        label = label,
        contentDescription = "Language, $label",
        onClick = { showSheet = true },
        modifier = modifier,
    )
    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
            ),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = RaddTokens.Space.Gutter)
                    .padding(bottom = RaddTokens.Space.Lg),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Text(
                    text = "Language",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (showLiveTrackRow && sheetCurrentLabel != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RaddTokens.Shape.Input)
                            .background(selectedFill)
                            .border(
                                RaddTokens.Border.Hairline,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                RaddTokens.Shape.Input,
                            )
                            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sheetCurrentLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = brandSp(14), lineHeight = brandSp(20),
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (liveTrackTrimmed != null) "Current video track"
                                    else "Not confirmed yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp), // token-exempt: waveform geometry
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier
                                .testTag("detail-audio-waveform")
                                .clearAndSetSemantics { },
                        ) {
                            listOf(8.dp, 14.dp, 10.dp).forEach { barHeight -> // token-exempt: waveform geometry
                                Box(
                                    Modifier.width(3.dp).height(barHeight) // token-exempt: waveform geometry
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                        Spacer(Modifier.width(RaddTokens.Space.Sm))
                        Icon(
                            painterResource(R.drawable.ic_action_check),
                            contentDescription = null,
                            modifier = Modifier.size(RaddTokens.Icon.Lg),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (chips.isNotEmpty()) {
                        Text(
                            text = "Audio languages",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = RaddTokens.Space.Xs),
                        )
                    }
                }
                chips.forEach { chip ->
                    val isSelected = when {
                        liveTrackMatchesChip -> liveTrackTrimmed != null && (
                            liveTrackTrimmed.equals(chip.label, true) ||
                            liveTrackTrimmed.startsWith("${chip.label} ", true) ||
                            liveTrackTrimmed.startsWith("${chip.label}(", true))
                        showLiveTrackRow -> false
                        else -> detailLanguageChipSelected(chip, chips, selectedAudio)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RaddTokens.Shape.Input)
                            .background(
                                if (isSelected) selectedFill
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                            )
                            .border(
                                RaddTokens.Border.Hairline,
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                RaddTokens.Shape.Input,
                            )
                            .clickable(role = Role.Button) {
                                onSelectAudio(chip.audio)
                                showSheet = false
                            }
                            .semantics {
                                contentDescription = "Audio language ${chip.label}" +
                                    if (isSelected) ", selected" else ""
                            }
                            .padding(horizontal = RaddTokens.Space.Md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = chip.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        if (isSelected) {
                            // Waveform bars: this audio is the one
                            // that will play (Hindi default included),
                            // beside the tick — paint only.
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp), // token-exempt: waveform geometry
                                verticalAlignment = Alignment.Bottom,
                                modifier = Modifier
                                    .testTag("detail-audio-waveform")
                                    .clearAndSetSemantics { },
                            ) {
                                listOf(8.dp, 14.dp, 10.dp).forEach { barHeight -> // token-exempt: waveform geometry
                                    Box(
                                        Modifier.width(3.dp).height(barHeight) // token-exempt: waveform geometry
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                            }
                            Spacer(Modifier.width(RaddTokens.Space.Sm))
                            Icon(
                                painterResource(R.drawable.ic_action_check),
                                contentDescription = null,
                                modifier = Modifier.size(RaddTokens.Icon.Lg),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** v8 footer below More Like This: Follow/All episodes/Restart/Report. Save rides the actions row, never repeated here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailFooterActions(
    modifier: Modifier = Modifier,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    isSeries: Boolean,
    isFollowed: Boolean,
    onToggleFollow: () -> Unit,
    onReport: () -> Unit,
    onShare: () -> Unit = {},
    showRestart: Boolean,
    onRestart: () -> Unit,
    onOpenSeason: (() -> Unit)? = null,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        if (isSeries) {
            OutlinedButton(
                onClick = onToggleFollow,
                modifier = Modifier.heightIn(min = 44.dp), // token-exempt: v8 button height
                contentPadding = PaddingValues(
                    horizontal = RaddTokens.Space.Md,
                    vertical = RaddTokens.Space.Sm,
                ),
            ) {
                Text(if (isFollowed) "Following" else "Follow")
            }
            onOpenSeason?.let { open ->
                OutlinedButton(
                onClick = open,
                modifier = Modifier.heightIn(min = 44.dp), // token-exempt: v8 button height
                contentPadding = PaddingValues(
                    horizontal = RaddTokens.Space.Md,
                    vertical = RaddTokens.Space.Sm,
                ),
            ) {
                    Text("All episodes")
                }
            }
        }
        if (showRestart) {
            OutlinedButton(
                onClick = onRestart,
                modifier = Modifier.heightIn(min = 44.dp), // token-exempt: v8 button height
                contentPadding = PaddingValues(
                    horizontal = RaddTokens.Space.Md,
                    vertical = RaddTokens.Space.Sm,
                ),
            ) {
                Text("Restart")
            }
        }
        OutlinedButton(
                onClick = onShare,
                modifier = Modifier.heightIn(min = 44.dp), // token-exempt: v8 button height
                contentPadding = PaddingValues(
                    horizontal = RaddTokens.Space.Md,
                    vertical = RaddTokens.Space.Sm,
                ),
            ) {
            Text("Share")
        }
        OutlinedButton(
                onClick = onReport,
                modifier = Modifier.heightIn(min = 44.dp), // token-exempt: v8 button height
                contentPadding = PaddingValues(
                    horizontal = RaddTokens.Space.Md,
                    vertical = RaddTokens.Space.Sm,
                ),
            ) {
            Text("Report a problem")
        }
    }
}

/**
 * Lane C2: Download morph (Preparing spinner/%/Paused) paints only
 * for a real moving/landed/stopped download, or a preparing row the
 * viewer just created by tapping Download here. A stale preparing
 * row / silent verify on open keeps the idle "Download" pill.
 */
internal fun detailDownloadMorphVisible(
    progress: DetailDownloadProgress?,
    tappedThisSession: Boolean,
): Boolean = when {
    progress == null -> false
    progress.state == DeviceDownloadState.PAUSED &&
        progress.pauseKind == DeviceDownloadPauseKind.PREPARING -> tappedThisSession
    else -> true
}

/** Trailing control painted at the pill's right seat. Pure. */
internal enum class DetailDownloadPillTrailing { NONE, PAUSE, RESUME, RETRY, PLAY }

/**
 * Minimal pill truth (29 Dec 2026): one pill, locked seat.
 * Preparing while queued/preparing, % while downloading,
 * Paused with its % kept, Retry when stopped, Downloaded
 * with a play seat (tap plays the saved file offline).
 * Bytes/speed/ETA never paint here — Downloads page owns detail.
 */
internal fun detailDownloadPillText(progress: DetailDownloadProgress): String = when (progress.state) {
    DeviceDownloadState.QUEUED -> "Preparing\u2026"
    DeviceDownloadState.PAUSED ->
        if (progress.pauseKind == DeviceDownloadPauseKind.PREPARING) "Preparing\u2026"
        else progress.percent?.let { "Paused \u00B7 $it%" } ?: "Paused"
    else -> downloadMorphTextFor(progress)
}

internal fun detailDownloadPillTrailing(
    progress: DetailDownloadProgress?,
    morphVisible: Boolean,
): DetailDownloadPillTrailing {
    if (!morphVisible || progress == null) return DetailDownloadPillTrailing.NONE
    return when (progress.state) {
        DeviceDownloadState.DOWNLOADING, DeviceDownloadState.QUEUED ->
            DetailDownloadPillTrailing.PAUSE
        DeviceDownloadState.PAUSED ->
            if (progress.pauseKind == DeviceDownloadPauseKind.PREPARING) {
                DetailDownloadPillTrailing.NONE
            } else {
                DetailDownloadPillTrailing.RESUME
            }
        DeviceDownloadState.FAILED, DeviceDownloadState.PARTIAL ->
            DetailDownloadPillTrailing.RETRY
        DeviceDownloadState.READY -> DetailDownloadPillTrailing.PLAY
    }
}

/** Soft-fill share of the pill, 0..1; unknown total fills nothing. Pure. */
internal fun detailDownloadPillFill(
    progress: DetailDownloadProgress?,
    morphVisible: Boolean,
): Float {
    if (!morphVisible || progress == null) return 0f
    if (progress.state == DeviceDownloadState.READY) return 1f
    return (progress.progress ?: 0f).coerceIn(0f, 1f)
}

@Composable
private fun PrimaryActions(
    modifier: Modifier = Modifier,
    /** Title identity: the download-tapped latch is per title, never carried to the next Detail. */
    actionKey: Any? = null,
    /** Design lock 25 Dec: hero centre disc is the one Play;
     *  main Detail passes false so no Play Now pill duplicates it.
     *  Row then = Download flexible + Save icon-only 44dp. */
    showPlayAction: Boolean = true,
    /** The Play label from the ViewModel: "Play", "Resume S1:E3 · 23 min left". */
    playLabel: String,
    playEnabled: Boolean,
    /** The press-in-flight guard: while true Play morphs into its spinner and a second tap is ignored. */
    playStarting: Boolean,
    /** DT-1, retired by P0-8: the determinate resolve progress — kept for API compatibility, ignored (see DetailContent). */
    playProgress: Float? = null,
    /** DT-1, retired by P0-8: the stage label ("Finding the best copy…") — kept for API compatibility, ignored (see DetailContent). */
    playStage: String? = null,
    onPlayPrimary: () -> Unit,
    /** The Download label: "Download", or "✓ Downloaded" when the file is already on this device. */
    downloadLabel: String,
    downloadEnabled: Boolean,
    /** Queued instant-header tap: Preparing text + pulsing icon, same frame. */
    downloadPending: Boolean = false,
    /**
     * Minimal download pill (29 Dec 2026): the active download for
     * this title, or null when nothing for it is moving. The one
     * Download pill morphs on it in its locked seat — download icon + % +
     * soft fill while downloading, pause/resume icon at the right
     * seat, "Retry" while stopped, check + "Downloaded" + play seat
     * once it lands — and the tap pauses / resumes / retries /
     * plays offline instead of opening the sheet. Null keeps the
     * idle button in the same seat.
     */
    downloadProgress: DetailDownloadProgress? = null,
    onDownloadPrimary: () -> Unit,
    /**
     * P0-8: only the reason a greyed Play is greyed still shows, as one
     * line under the button — the "where it will play" helper is gone.
     */
    playHint: String? = null,
    /**
     * P0-8: only the reason a greyed Download is greyed still shows, as
     * one line under the button — the "what it will save" helper is gone.
     */
    downloadHint: String? = null,
    /** The dead end's way out: reload this title. */
    onTryAgain: () -> Unit = {},
    /** Why this title cannot be played, in the viewer's words — null when it can. */
    deadEndReason: String? = null,
    /** MovieBox benchmark: Add to list rides the sticky row, not only the top bar. */
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    showAddAction: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        // UI-fix P1-X1: press scale + haptic on the primary action.
        val playSource = remember { MutableInteractionSource() }
        PressHaptics(playSource)
        // Spacious progress lane: the Download button's own press
        // source, and the start confirmation — a brief spring scale
        // the moment a download for this title starts moving. The
        // pulse is a reaction to the real ledger state (QUEUED /
        // DOWNLOADING), never a timer on its own: it fires once per
        // transition into a moving state, rides the M3 Expressive
        // spatial spring, and settles in ~450 ms. Calm, no confetti,
        // no banner.
        val downloadSource = remember { MutableInteractionSource() }
        PressHaptics(downloadSource)
        val addSource = remember { MutableInteractionSource() }
        PressHaptics(addSource)
        var downloadStartPulse by remember { mutableStateOf(false) }
        var prevDownloadState by remember { mutableStateOf<DeviceDownloadState?>(null) }
        LaunchedEffect(downloadProgress?.id, downloadProgress?.state) {
            val moving = downloadProgress?.state == DeviceDownloadState.DOWNLOADING ||
                downloadProgress?.state == DeviceDownloadState.QUEUED
            if (moving && prevDownloadState != downloadProgress?.state) {
                downloadStartPulse = true
                try {
                    delay(300)
                } finally {
                    downloadStartPulse = false
                }
            }
            prevDownloadState = downloadProgress?.state
        }
        val downloadPulseScale by animateFloatAsState(
            targetValue = if (downloadStartPulse) 1.04f else 1f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "downloadStartPulse",
        )
        // P2 (Nov 2026): the pill shows the short verb only — the full
        // cost label ("Download · 1080p · 1.3 GB", "Download S1:E2 · …")
        // never fits the narrow pill and wrapped mid-word ("Down /
        // load…"). The band and size already ride the Video row above;
        // the full label stays the button's spoken name (below), so
        // TalkBack still hears the cost.
        // Lane C2: silent verify must never paint Preparing/spinner.
        // Idle is always plain Download; Preparing morph shows only
        // after a tap in this Detail session creates the row.
        var downloadTapped by remember(actionKey) { mutableStateOf(false) }
        val showDownloadMorph = detailDownloadMorphVisible(downloadProgress, downloadTapped)
        val downloadDisplayLabel =
            if (downloadLabel.startsWith("✓")) "Downloaded" else "Download"
        val playDisplayLabel = detailPlayDisplayLabel(playLabel)
        // v8 exact copy, responsive: Play Now / Download / Save,
        // 44dp pills, gap 8dp, icon 20dp, full labels, never
        // truncated. The old fixed weights (1.45/1.05/0.78) starved
        // Download ("Downlo…") and Resume on a normal phone and
        // at large font. Each pill now carries a label-derived
        // minimum width (icon 20 + spacer 6 + side padding 16 +
        // estimated full-label text at the live font scale): one
        // row only when every minimum fits, with widths shared in
        // proportion to those minimums; otherwise Play takes its
        // own full-width 44dp row and Download/Save share the next
        // (all three stack only when even that pair cannot fit).
        // Hero disc stays (poster + big Play mockup), same
        // selected-episode play door.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val playText = playDisplayLabel.ifBlank { "Play Now" }
            val downloadText = when {
                downloadPending -> "Preparing…"
                showDownloadMorph && downloadProgress != null ->
                    detailDownloadPillText(downloadProgress)
                else -> downloadDisplayLabel
            }
            val saveText = if (isFavorite) "Saved" else "Save"
            val playMinWidth = detailActionMinWidthDp(playText, 15f, fontScale, 0.64f)
            val downloadMinWidth = detailActionMinWidthDp(downloadText, 13f, fontScale, 0.66f) + 28f // trailing pause/resume seat, always reserved
            val saveMinWidth = if (showAddAction) {
                detailActionMinWidthDp(saveText, 13f, fontScale, 0.66f)
            } else {
                null
            }
            val actionsLayout = detailPrimaryActionsLayout(
                availableWidthDp = maxWidth.value,
                playMinWidthDp = playMinWidth,
                downloadMinWidthDp = downloadMinWidth,
                saveMinWidthDp = saveMinWidth,
            )
            val playButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                FilledTonalButton(
                    onClick = onPlayPrimary,
                    enabled = playEnabled && !playStarting,
                    interactionSource = playSource,
                    modifier = buttonModifier
                        .heightIn(min = 44.dp) // token-exempt: v8 button height
                        .shinyJadeBackground(RaddTokens.Shape.Pill, enabled = playEnabled)
                        .pressScale(playSource)
                        .testTag(PrimaryPlayPillTag)
                        .semantics {
                            // Spoken name keeps the resume episode/time
                            // the short visible "Play Now" leaves out.
                            // Plain Play reads as the visible "Play Now"
                            // so it never duplicates the hero disc's
                            // spoken "Play" (two same-named controls).
                            contentDescription =
                                if (playLabel == "Play") "Play Now" else playLabel
                        },
                    shape = RaddTokens.Shape.Pill,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = Color.Transparent,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    contentPadding = PaddingValues(horizontal = RaddTokens.Space.Sm, vertical = 0.dp),
                ) {
                    if (playStarting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(RaddTokens.Spinner.Inline),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = RaddTokens.Spinner.StrokeInline,
                        )
                    } else {
                        Icon(painterResource(R.drawable.ic_player_play_filled), contentDescription = null, modifier = Modifier.size(RaddTokens.Icon.Lg))
                    }
                    Spacer(Modifier.width(RaddTokens.Space.Xxs))
                    Text(
                        text = if (playStarting) "Loading" else playDisplayLabel.ifBlank { "Play Now" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Minimal download pill (29 Dec 2026): ONE pill in a
            // locked 44dp seat — download icon + % left, pause/resume
            // icon at the fixed right seat, soft jade fill behind
            // (never the full-bright bar). No duplicate progress
            // card below; bytes/speed/ETA live on Downloads page.
            // Tap: pause a moving download, resume/retry a stopped
            // one, play the saved file offline once Downloaded
            // (DetailViewModel.onDownloadPrimary owns that truth).
            val pillBaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
            val pillFillColor = MaterialTheme.colorScheme.primary
            val pillFill by animateFloatAsState(
                targetValue = detailDownloadPillFill(downloadProgress, showDownloadMorph),
                label = "downloadPillSoftFill",
            )
            val pillTrailing = detailDownloadPillTrailing(downloadProgress, showDownloadMorph)
            // No circle/ring (user, 29 Dec 2026): preparing /
            // unknown-total feedback is the download icon gently
            // pulsing beside its text; known % stays still.
            val pillIconPulse by rememberInfiniteTransition(label = "downloadPillIconPulse")
                .animateFloat(
                    initialValue = 0.45f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(650),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "downloadPillIconAlpha",
                )
            val downloadButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                FilledTonalButton(
                    onClick = { downloadTapped = true; onDownloadPrimary() },
                    enabled = downloadEnabled,
                    interactionSource = downloadSource,
                    modifier = buttonModifier
                        // Locked 44dp seat at normal font; a minimum,
                        // not fixed, so large font grows instead of
                        // clipping (LaneResponsive2 contract).
                        .heightIn(min = 44.dp) // token-exempt: locked pill seat
                        .graphicsLayer {
                            scaleX = downloadPulseScale
                            scaleY = downloadPulseScale
                        }
                        .clip(CircleShape)
                        .border(
                            RaddTokens.Border.Hairline,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            CircleShape,
                        )
                        .drawBehind {
                            drawRect(pillBaseColor)
                            if (pillFill > 0f) {
                                drawRect(
                                    color = pillFillColor.copy(alpha = 0.20f),
                                    size = Size(size.width * pillFill, size.height),
                                )
                            }
                        }
                        .pressScale(downloadSource)
                        .testTag(PrimaryDownloadPillTag)
                        .semantics {
                            contentDescription = if (downloadPending) {
                                "Preparing download"
                            } else if (showDownloadMorph) {
                                downloadProgress?.let { downloadMorphDescriptionFor(it) } ?: "Download"
                            } else if (downloadLabel.startsWith("Preparing")) {
                                "Download"
                            } else {
                                downloadLabel
                            }
                        },
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        disabledContainerColor = Color.Transparent,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    contentPadding = PaddingValues(horizontal = RaddTokens.Space.Md, vertical = 0.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Leading seat: fixed 24dp in every state.
                        Box(
                            modifier = Modifier.size(24.dp), // token-exempt: locked leading seat
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                showDownloadMorph && downloadProgress != null &&
                                    downloadProgress.state == DeviceDownloadState.READY ->
                                    Icon(
                                        painterResource(R.drawable.ic_action_check),
                                        contentDescription = null,
                                        modifier = Modifier.size(RaddTokens.Icon.Md),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                showDownloadMorph && downloadProgress != null &&
                                    (downloadProgress.state == DeviceDownloadState.FAILED ||
                                        downloadProgress.state == DeviceDownloadState.PARTIAL) ->
                                    Icon(
                                        painterResource(R.drawable.ic_action_refresh),
                                        contentDescription = null,
                                        modifier = Modifier.size(RaddTokens.Icon.Md),
                                    )
                                showDownloadMorph && downloadProgress != null ->
                                    // Download icon only, never a
                                    // circle/ring: still beside a
                                    // known %, pulsing while
                                    // preparing / total unknown.
                                    Icon(
                                        painterResource(R.drawable.ic_action_download_filled),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(RaddTokens.Icon.Md)
                                            .graphicsLayer {
                                                alpha = if (downloadProgress.progress == null) {
                                                    pillIconPulse
                                                } else {
                                                    1f
                                                }
                                            },
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                else ->
                                    Icon(
                                        painterResource(R.drawable.ic_action_download_filled),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(RaddTokens.Icon.Md)
                                            .graphicsLayer {
                                                // Queued tap: icon pulses
                                                // (no circle/ring) until
                                                // the layout lands.
                                                alpha = if (downloadPending) {
                                                    pillIconPulse
                                                } else {
                                                    1f
                                                }
                                            },
                                    )
                            }
                        }
                        Spacer(Modifier.width(RaddTokens.Space.Xxs))
                        Text(
                            text = downloadText,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.weight(1f))
                        // Trailing seat: fixed 24dp, reserved even
                        // when empty, so % text never shifts.
                        Box(
                            modifier = Modifier.size(24.dp), // token-exempt: locked trailing seat
                            contentAlignment = Alignment.Center,
                        ) {
                            when (pillTrailing) {
                                DetailDownloadPillTrailing.PAUSE -> Icon(
                                    painterResource(R.drawable.ic_player_pause),
                                    contentDescription = null,
                                    modifier = Modifier.size(RaddTokens.Icon.Md),
                                )
                                DetailDownloadPillTrailing.RESUME,
                                DetailDownloadPillTrailing.PLAY -> Icon(
                                    painterResource(R.drawable.ic_player_play_filled),
                                    contentDescription = null,
                                    modifier = Modifier.size(RaddTokens.Icon.Md),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                DetailDownloadPillTrailing.RETRY -> Unit
                                DetailDownloadPillTrailing.NONE -> Unit
                            }
                        }
                    }
                }
            }
            val saveButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                FilledTonalButton(
                    onClick = onToggleFavorite,
                    interactionSource = addSource,
                    modifier = buttonModifier
                        .heightIn(min = 44.dp) // token-exempt: v8 button height
                        .pressScale(addSource)
                        .testTag("detail-save-action")
                        .semantics {
                            contentDescription =
                                if (isFavorite) "Saved" else "Save"
                        },
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(
                        horizontal = RaddTokens.Space.Sm,
                        vertical = 0.dp,
                    ),
                ) {
                    Icon(
                        painterResource(
                            if (isFavorite) {
                                R.drawable.ic_action_favorite_filled
                            } else {
                                R.drawable.ic_action_favorite_border
                            },
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(RaddTokens.Icon.Lg),
                        tint = if (isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (showPlayAction) {
                        Spacer(Modifier.width(RaddTokens.Space.Xxs))
                        Text(
                            text = if (isFavorite) "Saved" else "Save",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (!showPlayAction) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    downloadButton(Modifier.weight(1f))
                    if (showAddAction) {
                        saveButton(Modifier.width(44.dp)) // token-exempt: Save icon-only 44dp
                    }
                }
            } else when (actionsLayout) {
                DetailPrimaryActionsLayout.ONE_ROW -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    playButton(Modifier.weight(playMinWidth))
                    downloadButton(Modifier.weight(downloadMinWidth))
                    if (showAddAction && saveMinWidth != null) {
                        saveButton(Modifier.weight(saveMinWidth))
                    }
                }
                DetailPrimaryActionsLayout.PLAY_THEN_ROW -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    playButton(Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        downloadButton(Modifier.weight(downloadMinWidth))
                        if (showAddAction && saveMinWidth != null) {
                            saveButton(Modifier.weight(saveMinWidth))
                        }
                    }
                }
                DetailPrimaryActionsLayout.STACKED -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    playButton(Modifier.fillMaxWidth())
                    downloadButton(Modifier.fillMaxWidth())
                    if (showAddAction) {
                        saveButton(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        // P0-8: the only line left under Play — why it is greyed. The
        // dead-end reason leads (F-12: the reason in the viewer's words);
        // the hint is the fallback when the page has no reason. An
        // enabled Play carries no helper: "Plays instantly…" and the
        // provider-page line are gone (the button label already says the
        // latter).
        // Design lock 25 Dec: Play is the hero disc, so this row
        // has no Play pill — the greyed-Play reason must still
        // paint here, under Download/Save, or a dead end shows
        // a grey disc and Retry with no words why (CI773).
        LaunchedEffect(playEnabled, downloadEnabled, deadEndReason, playHint, downloadHint) {
            if (!playEnabled) {
                com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction(
                    "detail", "grey-play",
                    "reason=${(deadEndReason ?: playHint ?: "unknown").take(120)}",
                )
            }
            if (!downloadEnabled) {
                com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction(
                    "detail", "grey-download",
                    "reason=${(downloadHint ?: "unknown").take(120)}",
                )
            }
        }
        if (!playEnabled) {
            (deadEndReason ?: playHint)?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Dead-end Retry lives on the poster hero only (one Retry).
        // P0-8: the only line left under Download — why it is greyed
        // ("Nothing to save for this title.", "Downloads are off in Kids
        // Mode."). An enabled Download carries no helper.
        if (!downloadEnabled) {
            downloadHint?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // 31 Dec 2026: a stopped download names why under the
        // same minimal pill (Retry alone was silent about the
        // reason Downloads already knew). One plain line, no
        // circle/ring, no new card.
        if (showDownloadMorph) {
            downloadProgress?.takeIf {
                it.state == DeviceDownloadState.FAILED ||
                    it.state == DeviceDownloadState.PARTIAL ||
                    it.state == DeviceDownloadState.PAUSED
            }?.failureReason?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * P1-6 (Nov 2026): the visible quality control — a "Video:" row naming
 * the current pick, and nothing else on the page. The chip rail is gone:
 * locked bands rendered as greyed chips with a lock were a ransom row —
 * greyed chips advertising unavailability — and the rail duplicated the
 * browse sheet the "Video:" row already opens. Only entitled bands are
 * ever shown here (as the pick, and as rows in that sheet); a locked
 * band appears only as ONE upgrade affordance naming the top locked band
 * (the trailing "🔒 4K" chip on the Video row), which answers with the upsell the same way a locked
 * sheet row does. Hidden entirely when the title has no playable
 * qualities. The row and the affordance are at least 48dp, like every
 * other tap target on this page.
 */
@Composable
internal fun DetailQualitySelector(
    modifier: Modifier = Modifier,
    qualityOptions: List<QualityOption>,
    lockedBands: Set<String>,
    selectedBand: String?,
    labelOverride: String? = null,
    onOpenQualitySheet: () -> Unit,
    onLockedQualityBand: () -> Unit = {},
) {
    // A band must never offer a copy that cannot play — the publisher
    // filters the same way, and the row re-checks, so a stale list can
    // never paint a dead band or a provider page.
    val playable = qualityOptions.filter { it.winnerHandlePlayable }
    val isAuto = selectedBand == null || selectedBand == LadderForScope.AUTO
    // The one upgrade affordance: the highest locked band among the
    // playable ones, best-first by the sheet's own band order. A locked
    // band that cannot play (dead, provider page) names nothing — it is
    // not an upgrade, it is a dead copy.
    val bandRank: (String) -> Int = { band ->
        SHEET_BAND_ORDER.indexOf(band.trim().lowercase()).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE
    }
    val bestBand = playable.minByOrNull { bandRank(it.band) }?.band
    val topLockedBand = playable
        .filter { it.band in lockedBands }
        .minByOrNull { bandRank(it.band) }
        ?.band
    // Owner 25 Dec: the quality pill always paints in the
    // one dropdown row. Owner 31 Dec: unknown quality reads
    // Auto until real band/height replaces it; the tap still
    // opens the same browse sheet. Hiding the pill left a
    // movie with only a language dropdown (APK4753 golden)
    // and a blank weighted slot when options existed but
    // none could play here.
    val pillLabel = labelOverride ?: if (isAuto) {
        DETAIL_UNKNOWN_QUALITY_LABEL
    } else {
        upgradeBandShortName(selectedBand.orEmpty())
    }
    DetailDropdownPill(
        iconRes = R.drawable.ic_action_sliders,
        label = pillLabel,
        contentDescription = "Quality, $pillLabel",
        onClick = onOpenQualitySheet,
        modifier = modifier,
        trailing = topLockedBand?.let { band ->
            {
                Box(
                    modifier = Modifier
                        .size(44.dp) // token-exempt: v8 dropdown height
                        .clickable(role = Role.Button) {
                            onLockedQualityBand()
                        }
                        .semantics {
                            contentDescription =
                                "Upgrade to unlock ${upgradeBandShortName(band)}"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "\u265b ${upgradeBandShortName(band)}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14), lineHeight = brandSp(20),
                        ),
                        color = RaddMockupPremiumGold,
                        maxLines = 1,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
        },
    )
}

/** P1-6: the short band name the upgrade affordance carries — "4K", never "4K Ultra HD". */
internal fun upgradeBandShortName(band: String): String = when (band.trim().lowercase()) {
    "2160p", "4k", "uhd" -> "4K"
    "fullhd", "fhd" -> "1080p"
    // 27 Dec: selector pill never paints wire jargon.
    "unspecified", "unknown", "standard", "" -> "Standard"
    else -> band.trim()
}

// P0-9 (Nov 2026): CamWarningCard deleted outright — see the
// call-site note in DetailContent. No badge replacement: the cam
// signal is per print, not per quality band.

/**
 * 2-button detail (Nov 2026): the quality sheet — one component, three
 * modes, in the shared [PlayerSheet] container. One row per quality
 * band, best first, with the Auto row on top in PLAY and BROWSE modes. Each
 * row names its quality in plain words, shows the size when the server
 * named one (never invented), the data per hour in PLAY mode, and a
 * "Best for" line. Exactly one row carries the Recommended badge — the
 * Auto row in PLAY, 720p in DOWNLOAD. Locked rows show greyed with a
 * lock and "Premium only" and answer with the upsell when tapped; dead
 * rows show "No working link" and cannot be tapped. 3856: each row
 * names its copy's host + honest size (unknown named, never faked) —
 * the same copy Detail/Download/Play use; URLs, codec and HLS/m3u8
 * words never appear. A series
 * Download sheet shows its two rows at the top instead of quality
 * rows; a batch sheet shows the bands every ticked episode shares.
 * APP-02 (Phase 4): BROWSE mode only picks a band — a row tap selects
 * it and closes the sheet, nothing starts. The sheet closes the moment
 * a row is tapped — the row IS the confirmation — and the action starts
 * at once. (Named DetailQualitySheet because the player's own in-player
 * sheet already owns the name QualitySheet in this package.)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailQualitySheet(
    sheet: QualitySheetState,
    onPlayOption: (QualityOption) -> Unit,
    onDownloadOption: (QualityOption) -> Unit,
    onSeriesRow: (SeriesDownloadKind) -> Unit,
    onLockedRow: () -> Unit,
    onDismiss: () -> Unit,
    /** Audit Detail #1: BROWSE mode only — a row tap picks the band. */
    onSelectOption: (QualityOption) -> Unit = {},
    /** Audit Detail #1: BROWSE mode only — the Auto row picks Auto. */
    onSelectAuto: () -> Unit = {},
    /**
     * Spacious progress lane (7 Dec 2026): the ledger rows for this
     * title keyed by handle, so a DOWNLOAD row can show its own rung's
     * progress from the same source as the inline row.
     */
    downloadProgressByHandle: Map<String, DetailDownloadProgress> = emptyMap(),
    /**
     * Perf (29 Dec 2026): live alternative to [downloadProgressByHandle]
     * — read inside this sheet only, so a percent tick recomposes the
     * open sheet, never the page behind it. Wins when non-null.
     */
    downloadProgressByHandleProvider: (() -> Map<String, DetailDownloadProgress>)? = null,
    /** 3902: season episodes for Select-episodes / skipped counts. */
    seasonEpisodes: List<EpisodeGroup> = emptyList(),
    seasonMissingNote: String? = null,
    episodeDownloadable: (Int, Int) -> Boolean = { _, _ -> true },
    onSelectEpisodes: (List<BatchEpisodeTarget>) -> Unit = {},
    /** MovieBox chips: CTA starts the batch at the chip band directly. */
    onStartBatch: (String, List<BatchEpisodeTarget>, String?) -> Unit = { _, _, _ -> },
    /** Lane A: poster + title for the DOWNLOAD selector header. */
    posterUrl: String? = null,
    posterTitle: String? = null,
    originalLanguage: String? = null,
    /** Detail dropdown pick: the download card starts on this audio. */
    selectedAudio: String? = null,
    movieMetaLine: String? = null,
    premiumLockedBands: Set<String> = emptySet(),
    lockedEpisodeNumbers: Set<Int> = emptySet(),
    onLockedEpisode: (Int) -> Unit = {},
) {
    // Perf: progress read in this sheet's scope only (see provider doc).
    val resolvedDownloadProgressByHandle =
        downloadProgressByHandleProvider?.invoke() ?: downloadProgressByHandle
    // 3856: Detail's OWN sheet, fully expanded — not the player's
    // PlayerSheet (landscape side panel / partial-expansion fold clipped
    // Bandaa/Signal/Poison to Auto+720 in view while 1080/720/480 were
    // served and the player showed them; Grey happened to fit).
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 2.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant
                            .copy(alpha = 0.45f),
                    ),
            )
        },
    ) {
        // 3872: a fresh composition per sheet scope — the sheet must
        // open at the top (Auto first), never scrolled to where a
        // previous sheet/scope left its scroll state.
        key(sheet.mode, sheet.season, sheet.episode, sheet.batchBands != null) {
        DetailQualitySheetContent(
            sheet = sheet,
            onDismiss = onDismiss,
            onPlayOption = onPlayOption,
            onDownloadOption = onDownloadOption,
            onSeriesRow = onSeriesRow,
            onLockedRow = onLockedRow,
            onSelectOption = onSelectOption,
            onSelectAuto = onSelectAuto,
            downloadProgressByHandle = resolvedDownloadProgressByHandle,
            seasonEpisodes = seasonEpisodes,
            seasonMissingNote = seasonMissingNote,
            episodeDownloadable = episodeDownloadable,
            onSelectEpisodes = onSelectEpisodes,
            onStartBatch = onStartBatch,
            posterUrl = posterUrl,
            posterTitle = posterTitle,
            originalLanguage = originalLanguage,
            selectedAudio = selectedAudio,
            movieMetaLine = movieMetaLine,
            premiumLockedBands = premiumLockedBands,
            lockedEpisodeNumbers = lockedEpisodeNumbers,
            onLockedEpisode = onLockedEpisode,
        )
        }
    }
}

/**
 * Audit Detail #1 (Nov 2026): the sheet's rows without their container —
 * the title, the series/batch rows, and one [DetailQualityRowView] per
 * quality band, with the tap dispatch (PLAY plays, DOWNLOAD saves,
 * BROWSE picks). Extracted from [DetailQualitySheet] so the row taps
 * are testable without the [PlayerSheet] dialog window: Robolectric
 * clicks land in the activity window, and a tap inside a
 * ModalBottomSheet never reaches its row (the node is found and
 * displayed, the click silently does nothing). The sheet itself is
 * still only ever shown through [DetailQualitySheet].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailQualitySheetContent(
    sheet: QualitySheetState,
    onDismiss: () -> Unit = {},
    onPlayOption: (QualityOption) -> Unit,
    onDownloadOption: (QualityOption) -> Unit,
    onSeriesRow: (SeriesDownloadKind) -> Unit,
    onLockedRow: () -> Unit,
    /** Audit Detail #1: BROWSE mode only — a row tap picks the band. */
    onSelectOption: (QualityOption) -> Unit = {},
    /** Audit Detail #1: BROWSE mode only — the Auto row picks Auto. */
    onSelectAuto: () -> Unit = {},
    /** Spacious progress lane: the ledger rows for this title, keyed by handle. */
    downloadProgressByHandle: Map<String, DetailDownloadProgress> = emptyMap(),
    seasonEpisodes: List<EpisodeGroup> = emptyList(),
    seasonMissingNote: String? = null,
    episodeDownloadable: (Int, Int) -> Boolean = { _, _ -> true },
    onSelectEpisodes: (List<BatchEpisodeTarget>) -> Unit = {},
    onStartBatch: (String, List<BatchEpisodeTarget>, String?) -> Unit = { _, _, _ -> },
    posterUrl: String? = null,
    posterTitle: String? = null,
    originalLanguage: String? = null,
    /** Detail dropdown pick: the download card starts on this audio. */
    selectedAudio: String? = null,
    movieMetaLine: String? = null,
    premiumLockedBands: Set<String> = emptySet(),
    lockedEpisodeNumbers: Set<Int> = emptySet(),
    onLockedEpisode: (Int) -> Unit = {},
) {
    // 3856: cap at 88% of the screen and scroll inside it — every band
    // (Auto + 1080/720/480 + …) is visible or one scroll away, never
    // clipped below a fold the sheet drag fights. Compact rows mean the
    // usual 4 rows fit without scrolling at all.
    // Leave room for drag handle + insets so the last rung (480p)
    // is never cut below the sheet edge in landscape/portrait.
    val screenH = LocalConfiguration.current.screenHeightDp
    val maxSheetHeight = minOf(screenH * 0.88f, (screenH - 56).toFloat()).dp
    val sheetScrollState = rememberScrollState()
    // 3872: opens at the top even if rows land after first composition.
    LaunchedEffect(sheet.mode, sheet.season, sheet.episode) {
        sheetScrollState.scrollTo(0)
    }
    var seriesTab by remember { mutableStateOf("whole") }
    var selectedEpisodes by remember(
        sheet.season, sheet.wholeSeasonNumber, seasonEpisodes,
        lockedEpisodeNumbers,
    ) {
        // Season download card: downloadable episodes start checked;
        // the viewer unticks what they do not want.
        mutableStateOf(
            seasonEpisodes.filter { episode ->
                !episode.onlyPacked &&
                    episode.numberWithinSeason !in lockedEpisodeNumbers &&
                    episodeDownloadable(
                        sheet.wholeSeasonNumber ?: sheet.season ?: 0,
                        episode.numberWithinSeason,
                    )
            }.map { it.numberWithinSeason }.toSet(),
        )
    }
    // MovieBox chips (24 Dec): null pick = Auto (the VM's recommended
    // band). Effective band reprices every episode row + footer total
    // from the VM's proven per-episode band sizes, and the CTA starts
    // the batch at that band — no second quality sheet.
    val seasonAutoBand = seasonDownloadAutoBand(
        sheet.seasonQualityBands, sheet.seasonRecommendedBand,
        premiumLockedBands,
    )
    var pickedBand by remember(
        sheet.season, sheet.wholeSeasonNumber, premiumLockedBands,
    ) {
        mutableStateOf<String?>(seasonAutoBand)
    }
    val effectiveBand = pickedBand ?: seasonAutoBand
        ?: sheet.seasonQualityBands.firstOrNull()
    fun episodeChipSizeBytes(episode: EpisodeGroup): Long? =
        seasonEpisodeChipSizeBytes(
            bandSizes = sheet.seasonEpisodeBandSizes[
                episode.numberWithinSeason].orEmpty(),
            effectiveBand = effectiveBand,
            hasSeasonBands = sheet.seasonQualityBands.isNotEmpty(),
            fallbackBytes = episodeSelectSizeBytes(episode),
        )
    val seasonNumber = sheet.wholeSeasonNumber ?: sheet.season ?: 0
    val downloadableEpisodes = seasonEpisodes.filter {
        episodeDownloadable(seasonNumber, it.numberWithinSeason)
    }
    val skippedCount = seasonEpisodes.size - downloadableEpisodes.size
    // MovieBox chips (24 Dec): the Whole season card prices and
    // starts exactly what ticking every downloadable episode in
    // Choose would — same targets (pack-only episodes never count
    // as one episode), same chip band, same proven sizes. No bands
    // (guide-only / pack-only season) keeps the old row + path.
    val wholeSeasonTargets = downloadableEpisodes.filter { !it.onlyPacked }
    val wholeSelectableTargets = wholeSeasonTargets.filter {
        it.numberWithinSeason !in lockedEpisodeNumbers
    }
    // Lane B: partial total named as partial; only the complete
    // total may price the free-space strip below.
    val wholeSeasonChipTotal =
        if (sheet.seasonQualityBands.isNotEmpty() &&
            effectiveBand != null && wholeSelectableTargets.isNotEmpty()
        ) {
            com.raddstream.app.viewmodel.wholeSeasonChipPartialTotal(
                wholeSelectableTargets.map {
                    sheet.seasonEpisodeBandSizes[it.numberWithinSeason].orEmpty()
                },
                effectiveBand,
            )
        } else {
            null
        }
    val wholeSeasonChipTotalBytes = wholeSeasonChipTotal?.knownBytes
    val wholeSeasonChipsWired = sheet.seasonQualityBands.isNotEmpty() &&
        effectiveBand != null && wholeSelectableTargets.isNotEmpty()
    // Exact movie download card state, hoisted so header, chips and
    // sticky footer all name the SAME selected copy. Language chips
    // reuse Detail truth: audio only — dub, else original by name,
    // else Original; the card starts on the Detail dropdown pick.
    val liveMovieRows = sheet.rows.filter { !it.isDead && !it.isAuto && it.option != null }
    // Batch rows are synthetic band carriers with no audio truth:
    // no language chips, never a fake Original pick for episodes.
    val movieLanguageChips = if (sheet.batchBands != null) {
        emptyList()
    } else {
        movieDownloadLanguageChips(liveMovieRows, originalLanguage)
    }
    var pickedMovieBand by remember(
        sheet.title, sheet.season, sheet.episode, premiumLockedBands,
        sheet.selectedBand, sheet.recommendedBand,
        liveMovieRows.map { it.band },
    ) {
        mutableStateOf<String?>(
            // Shown = real: a concrete Quality-sheet pick (480p)
            // opens this sheet on 480p, an Auto pick opens on the
            // Auto chip (footer names the real band Auto saves),
            // batch keeps its recommended cap band.
            movieDownloadSheetInitialPick(
                liveMovieRows, premiumLockedBands,
                selectedBand = sheet.selectedBand,
                recommendedBand = sheet.recommendedBand,
                isBatch = sheet.batchBands != null,
            ),
        )
    }
    var pickedMovieLanguageLabel by remember(
        sheet.title, sheet.season, sheet.episode, selectedAudio,
        movieLanguageChips.map { it.label },
    ) {
        mutableStateOf(
            movieLanguageChips.firstOrNull {
                it.audio == WireText.normalizeLanguage(selectedAudio)
            }?.label ?: WireText.languageDisplayName(selectedAudio),
        )
    }
    // A Detail pick this sheet cannot honour stays named as
    // the pick (synthetic chip) so the no-match band below can
    // say so — it never silently becomes the first chip.
    val selectedMovieChip = if (sheet.batchBands != null) null
    else movieLanguageChips.firstOrNull {
        it.label == pickedMovieLanguageLabel
    } ?: pickedMovieLanguageLabel?.let { label ->
        DetailLanguageChip(label, WireText.normalizeLanguage(selectedAudio) ?: "")
    } ?: movieLanguageChips.firstOrNull()
    val selectedMovieRow = movieDownloadSelectedRow(
        liveMovieRows, pickedMovieBand, selectedMovieChip,
        premiumLockedBands, autoBand = sheet.recommendedBand,
    )
    // The chip that paints selected is the language the selected
    // copy will really save (unknown audio = Original), never the
    // raw pick when this copy cannot honour it.
    val effectiveMovieChip = movieDownloadEffectiveChip(
        movieLanguageChips, selectedMovieChip, selectedMovieRow,
        originalLanguage,
    )
    val movieLanguageNote = movieDownloadLanguageNote(
        liveMovieRows, pickedMovieBand, selectedMovieChip,
        selectedMovieRow, effectiveMovieChip,
    )
    // Exact download design: real free space lives inside the
    // header card (right side), same StatFs source Downloads uses.
    val sheetContext = LocalContext.current
    val freeBytes = remember(sheet.mode, sheet.season, sheet.episode) {
        runCatching {
            StatFs(sheetContext.filesDir.absolutePath).availableBytes
        }.getOrNull()
    }
    val neededBytes = if (wholeSeasonChipsWired) {
        wholeSeasonChipTotalBytes
    } else {
        sheet.wholeSeasonRow?.totalSizeBytes
            ?: selectedMovieRow?.option?.honestPerBandSizeBytes
    }
    // Season Audio pills: proven episode audio + Original, starting
    // on the Detail pick; the pick rides the batch start itself.
    val seasonAudioChips = seasonDownloadAudioChips(
        seasonEpisodes, originalLanguage,
    )
    var pickedSeasonAudioLabel by remember(
        sheet.season, sheet.wholeSeasonNumber, selectedAudio,
        seasonAudioChips.map { it.label },
    ) {
        mutableStateOf(
            seasonAudioChips.firstOrNull {
                it.audio == WireText.normalizeLanguage(selectedAudio)
            }?.label ?: seasonAudioChips.firstOrNull()?.label,
        )
    }
    val pickedSeasonAudio = seasonAudioChips.firstOrNull {
        it.label == pickedSeasonAudioLabel
    }
    Box(modifier = Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .verticalScroll(sheetScrollState)
            .navigationBarsPadding()
            .padding(horizontal = RaddTokens.Space.Gutter)
            .padding(bottom = RaddTokens.Space.Lg),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Component.DetailQualityCardGap),
    ) {
        // Exact download design (owner screenshots 2 Jan 2027):
        // title + close, then one bordered poster card carrying
        // title, meta and real free space on the right. No extra
        // language/quality lines inside the card.
        if (sheet.mode == QualitySheetMode.DOWNLOAD) {
            DownloadSheetTitleRow(
                title = when {
                    sheet.nextEpisodeRow != null ||
                        sheet.wholeSeasonRow != null ||
                        (sheet.batchBands != null && seasonNumber > 0) ->
                        "Download Season $seasonNumber"
                    sheet.episode != null -> "Download Episode"
                    else -> "Download"
                },
                onDismiss = onDismiss,
            )
            DownloadSheetHeaderCard(
                posterUrl = posterUrl,
                title = posterTitle ?: sheet.title,
                metaLine = when {
                    sheet.nextEpisodeRow != null ||
                        sheet.wholeSeasonRow != null ->
                        "Season $seasonNumber \u00b7 " +
                            "${seasonEpisodes.size} Episodes"
                    sheet.batchBands != null -> {
                        val count = sheet.batchEpisodes?.size ?: 0
                        val total = sheet.batchSeasonTotal
                        if (total != null && total > count) {
                            "$count of $total episodes"
                        } else {
                            "$count episode" +
                                if (count == 1) "" else "s"
                        }
                    }
                    else -> movieMetaLine
                },
                freeText = freeBytes?.takeIf { it >= 0 }
                    ?.let { "${formatMiB(it)} free" },
            )
            // Only a real shortfall adds a line; the normal sheet
            // paints nothing between card and Quality/scope.
            if (freeBytes != null && neededBytes != null &&
                neededBytes > freeBytes
            ) {
                Text(
                    text = "Not enough space for \u2248 " +
                        "${formatMiB(neededBytes)} \u00b7 " +
                        "${formatMiB(freeBytes)} free",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            Text(
                text = when {
                    sheet.batchBands != null -> stringResource(R.string.detail_sheet_choose_save)
                    sheet.nextEpisodeRow != null || sheet.wholeSeasonRow != null -> stringResource(R.string.detail_sheet_choose_what_save)
                    sheet.mode == QualitySheetMode.PLAY -> stringResource(R.string.detail_sheet_choose_play)
                    sheet.mode == QualitySheetMode.BROWSE -> stringResource(R.string.detail_sheet_choose_quality)
                    else -> stringResource(R.string.detail_sheet_choose_save)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        // Season scope is the only question: This / Select / Whole.
        // Then download starts in-app at remembered quality.
        if (sheet.nextEpisodeRow != null || sheet.wholeSeasonRow != null) {
            // Exact design: one segmented control, selected half
            // solid jade, no detail sublines.
            if (seasonEpisodes.isNotEmpty()) {
                val thisSelectable = sheet.episode != null &&
                    wholeSelectableTargets.any {
                        it.numberWithinSeason == sheet.episode
                    }
                val scopePairs = if (seasonEpisodes.size <= 1) {
                    listOf(
                        "this" to "Episode " +
                            "${seasonEpisodes.firstOrNull()?.numberWithinSeason ?: 1}",
                    )
                } else {
                    listOf(
                        "this" to "This Episode",
                        "whole" to "Whole Season",
                    )
                }
                Surface(
                    shape = RaddTokens.Shape.Input,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        RaddTokens.Border.Hairline,
                        MaterialTheme.colorScheme.outlineVariant
                            .copy(alpha = 0.55f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for ((scope, title) in scopePairs) {
                            val scopeSelected = seriesTab == scope
                            Surface(
                                onClick = {
                                    if (scope == "this" && !thisSelectable) {
                                        sheet.episode
                                            ?.takeIf {
                                                it in lockedEpisodeNumbers
                                            }
                                            ?.let { onLockedEpisode(it) }
                                    } else {
                                        seriesTab = scope
                                        selectedEpisodes =
                                            if (scope == "this") {
                                                setOfNotNull(sheet.episode)
                                            } else {
                                                wholeSelectableTargets
                                                    .map {
                                                        it.numberWithinSeason
                                                    }
                                                    .toSet()
                                            }
                                    }
                                },
                                shape = RoundedCornerShape(9.dp),
                                color = if (scopeSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier.weight(1f)
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = title + if (
                                            scope == "this" &&
                                            sheet.episode in
                                                lockedEpisodeNumbers
                                        ) {
                                            " \u265b"
                                        } else {
                                            ""
                                        },
                                        style = MaterialTheme.typography
                                            .bodyMedium.copy(
                                                fontSize = brandSp(15),
                                                lineHeight = brandSp(20),
                                            ),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (scopeSelected) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                        },
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Exact design: Quality label, then a 3-column grid
            // (Auto first, real bands after); only the selected
            // cell carries its honest per-episode size. A tap
            // reprices episode rows + footer at once.
            val chipBands = com.raddstream.app.viewmodel
                .seasonChipBands(sheet.seasonQualityBands)
            if (chipBands.isNotEmpty()) {
                Spacer(Modifier.height(RaddTokens.Space.Sm))
                DownloadSheetSectionLabel("Quality")
                fun seasonBandPerEpisodeText(band: String?): String? {
                    band ?: return null
                    val known = seasonEpisodes.mapNotNull { episode ->
                        com.raddstream.app.viewmodel.episodeBandSizeBytes(
                            sheet.seasonEpisodeBandSizes[
                                episode.numberWithinSeason].orEmpty(),
                            band,
                        )?.takeIf { it >= 1_000_000 }
                    }
                    if (known.isEmpty()) return null
                    return "\u2248 ${formatMiB(known.sum() / known.size)}/ep"
                }
                val qualityCells = listOf<Triple<String?, String, Boolean>>(
                    Triple(null, "Auto", false),
                ) + chipBands.distinct().map { band ->
                    Triple(
                        band,
                        com.raddstream.app.viewmodel.shortBandLabel(band),
                        band in premiumLockedBands,
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(
                        RaddTokens.Space.Sm,
                    ),
                ) {
                    for (rowCells in qualityCells.chunked(3)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                RaddTokens.Space.Sm,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for ((band, label, locked) in rowCells) {
                                val cellSelected = pickedBand == band
                                DownloadSheetQualityCell(
                                    label = label,
                                    subline = if (cellSelected) {
                                        seasonBandPerEpisodeText(
                                            band ?: seasonAutoBand,
                                        )
                                    } else {
                                        null
                                    },
                                    selected = cellSelected,
                                    locked = locked,
                                    onClick = {
                                        if (locked) onLockedRow()
                                        else pickedBand = band
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(3 - rowCells.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            // Exact design: Audio pills under Quality. The pick
            // rides the batch start (blank = Original).
            if (seasonAudioChips.isNotEmpty()) {
                Spacer(Modifier.height(RaddTokens.Space.Sm))
                DownloadSheetSectionLabel("Audio")
                DownloadSheetAudioPills(
                    chips = seasonAudioChips,
                    selectedLabel = pickedSeasonAudioLabel,
                    onPick = { pickedSeasonAudioLabel = it.label },
                )
            }
            run {
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Episodes (${selectedEpisodes.size} selected)",
                            style = MaterialTheme.typography.titleMedium
                                .copy(
                                    fontSize = brandSp(17),
                                    lineHeight = brandSp(22),
                                ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.bodyMedium
                                .copy(
                                    fontSize = brandSp(14),
                                    lineHeight = brandSp(20),
                                ),
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) {
                                    selectedEpisodes = emptySet()
                                    seriesTab = "custom"
                                }
                                .padding(
                                    start = RaddTokens.Space.Md,
                                    top = RaddTokens.Space.Md,
                                    bottom = RaddTokens.Space.Md,
                                ),
                        )
                    }
                    seasonMissingNote?.let { note ->
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (skippedCount > 0) {
                        Text(
                            "$skippedCount episode${if (skippedCount == 1) "" else "s"} not available will be skipped.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column {
                    for (episode in seasonEpisodes.sortedBy { it.numberWithinSeason }) {
                        val episodeLocked =
                            episode.numberWithinSeason in lockedEpisodeNumbers
                        val downloadable = !episodeLocked &&
                            !episode.onlyPacked &&
                            episodeDownloadable(
                                seasonNumber, episode.numberWithinSeason,
                            )
                        val checked = episode.numberWithinSeason in selectedEpisodes
                        Surface(
                            onClick = {
                                if (episodeLocked) {
                                    onLockedEpisode(episode.numberWithinSeason)
                                } else if (downloadable) {
                                    val next = if (checked) {
                                        selectedEpisodes - episode.numberWithinSeason
                                    } else {
                                        selectedEpisodes + episode.numberWithinSeason
                                    }
                                    selectedEpisodes = next
                                    seriesTab = seasonScopeForSelection(
                                        next,
                                        sheet.episode,
                                        wholeSeasonTargets
                                            .filter {
                                                it.numberWithinSeason !in
                                                    lockedEpisodeNumbers
                                            }
                                            .map { it.numberWithinSeason }
                                            .toSet(),
                                    )
                                }
                            },
                            enabled = downloadable || episodeLocked,
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                role = Role.Checkbox
                                selected = checked
                                contentDescription = "Season $seasonNumber E${episode.numberWithinSeason}" +
                                    if (episodeLocked) ", Premium" else if (!downloadable) ", not available" else ""
                            },
                            shape = RoundedCornerShape(0.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = null,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .padding(vertical = RaddTokens.Space.Xxs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp) // token-exempt: download select box
                                        .clip(RaddTokens.Shape.Chip)
                                        .background(
                                            if (checked) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .border(
                                            RaddTokens.Border.Hairline,
                                            if (checked) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme
                                                    .outlineVariant
                                            },
                                            RaddTokens.Shape.Chip,
                                        )
                                        .clearAndSetSemantics { },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (checked) {
                                        Icon(
                                            painterResource(R.drawable.ic_action_check),
                                            contentDescription = null,
                                            modifier = Modifier.size(RaddTokens.Icon.Sm),
                                            tint = Color.White,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(RaddTokens.Space.Md))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "S$seasonNumber E${episode.numberWithinSeason}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(RaddTokens.Space.Md))
                                Text(
                                    text = if (episodeLocked) {
                                        "\u265b Premium"
                                    } else {
                                        seasonEpisodeSizeText(
                                            episodeChipSizeBytes(episode),
                                        )
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = brandSp(13), lineHeight = brandSp(18),
                                    ),
                                    fontWeight = if (episodeLocked) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = if (episodeLocked) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .height(1.dp)
                                .background(
                                    MaterialTheme.colorScheme.outlineVariant
                                        .copy(alpha = 0.35f),
                                ),
                        )
                    }
                    }
                    Spacer(
                        Modifier.height(
                            detailDownloadFooterReserveDp(
                                navBottomDp = with(LocalDensity.current) {
                                    WindowInsets.safeDrawing
                                        .getBottom(this).toDp().value
                                },
                                fontScale = LocalDensity.current.fontScale,
                            ).dp,
                        ),
                    )
                }
        }
        if (sheet.nextEpisodeRow == null && sheet.wholeSeasonRow == null) {
            if (sheet.rows.isEmpty()) {
                EmptyState(
                    title = "No quality options",
                    message = "This title isn't available yet.",
                    fillScreen = false,
                )
            }
            if (sheet.mode == QualitySheetMode.DOWNLOAD) {
                // Exact design: Quality 3-column grid + Audio
                // pills select first; sticky footer starts the
                // SAME copy. Only the selected cell shows size.
                if (liveMovieRows.isNotEmpty()) {
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                    DownloadSheetSectionLabel("Quality")
                    // One cell per quality category, crown only
                    // when the whole category is locked (see
                    // movieDownloadQualityChips).
                    val movieQualityChips = movieDownloadQualityChips(
                        liveMovieRows, premiumLockedBands,
                    )
                    fun movieBandSizeText(band: String?): String? {
                        val row = if (band == null) {
                            selectedMovieRow
                        } else {
                            movieDownloadSelectedRow(
                                liveMovieRows, band, selectedMovieChip,
                                premiumLockedBands,
                                autoBand = sheet.recommendedBand,
                            )
                        }
                        return row?.option?.honestPerBandSizeBytes
                            ?.takeIf { it >= 1_000_000 }
                            ?.let { formatMiB(it) }
                    }
                    val qualityCells =
                        listOf<Triple<String?, String, Boolean>>(
                            Triple(null, "Auto", false),
                        ) + movieQualityChips.map { chip ->
                            Triple(
                                chip.band,
                                com.raddstream.app.viewmodel
                                    .shortBandLabel(chip.band),
                                chip.isLocked,
                            )
                        }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(
                            RaddTokens.Space.Sm,
                        ),
                    ) {
                        for (rowCells in qualityCells.chunked(3)) {
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(
                                        RaddTokens.Space.Sm,
                                    ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                for ((band, label, locked) in rowCells) {
                                    val cellSelected = if (band == null) {
                                        pickedMovieBand == null
                                    } else {
                                        pickedMovieBand != null &&
                                            com.raddstream.app.viewmodel
                                                .sameBand(
                                                    pickedMovieBand, band,
                                                )
                                    }
                                    DownloadSheetQualityCell(
                                        label = label,
                                        subline = if (cellSelected) {
                                            movieBandSizeText(band)
                                        } else {
                                            null
                                        },
                                        selected = cellSelected,
                                        locked = locked,
                                        onClick = {
                                            if (locked) {
                                                onLockedRow()
                                            } else {
                                                // Picks never move
                                                // each other: a band
                                                // with no copy in
                                                // the picked audio
                                                // shows the note,
                                                // audio stays picked.
                                                pickedMovieBand = band
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(3 - rowCells.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (movieLanguageChips.isNotEmpty()) {
                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        DownloadSheetSectionLabel("Audio")
                        DownloadSheetAudioPills(
                            chips = movieLanguageChips
                                .distinctBy { it.label },
                            selectedLabel = effectiveMovieChip?.label,
                            onPick = { chip ->
                                // No silent fallback: quality
                                // stays exactly where put; an
                                // audio with no copy at that
                                // band shows the note instead.
                                pickedMovieLanguageLabel = chip.label
                            },
                        )
                    }
                    movieLanguageNote?.let { note ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(
                                RaddTokens.Space.Sm,
                            ),
                            modifier = Modifier.fillMaxWidth()
                                .testTag("movie-dl-language-no-match"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_action_info),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodyMedium
                                    .copy(
                                        fontSize = brandSp(14),
                                        lineHeight = brandSp(20),
                                    ),
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                    }
                    // Sticky footer reserve: last chip row never
                    // hides under the Start pill.
                    Spacer(
                        Modifier.height(
                            detailDownloadFooterReserveDp(
                                navBottomDp = with(LocalDensity.current) {
                                    WindowInsets.safeDrawing
                                        .getBottom(this).toDp().value
                                },
                                fontScale = LocalDensity.current.fontScale,
                            ).dp,
                        ),
                    )
                }
            }
            for (displayRow in if (sheet.mode == QualitySheetMode.DOWNLOAD) {
                emptyList()
            } else {
                sheet.rows
            }) {
                val row = qualityRowTapTarget(sheet.rows, displayRow)
                DetailQualityRowView(
                    row = displayRow,
                    tapRow = row,
                    // Spacious progress lane: a DOWNLOAD row shows its
                    // own rung's progress from the same ledger the
                    // inline row reads — same state, never a second
                    // source. Other modes keep their rows bare.
                    downloadProgress = if (sheet.mode == QualitySheetMode.DOWNLOAD) {
                        row.option?.streamId?.let { downloadProgressByHandle[it] }
                    } else {
                        null
                    },
                    onClick = {
                        val option = row.option
                        if (row.isAuto || option == null) {
                            // APK4643: Auto row carries the auto
                            // copy for its claim line, but a tap is
                            // still Auto: browse picks Auto, play
                            // plays the auto copy.
                            when (sheet.mode) {
                                QualitySheetMode.BROWSE -> onSelectAuto()
                                QualitySheetMode.PLAY ->
                                    option?.let { onPlayOption(it) }
                                QualitySheetMode.DOWNLOAD -> Unit
                            }
                            return@DetailQualityRowView
                        }
                        when (sheet.mode) {
                            QualitySheetMode.PLAY -> onPlayOption(option)
                            QualitySheetMode.DOWNLOAD -> onDownloadOption(option)
                            QualitySheetMode.BROWSE -> onSelectOption(option)
                        }
                    },
                    onLocked = onLockedRow,
                )
            }
        }
    }
    if (sheet.mode == QualitySheetMode.DOWNLOAD &&
        sheet.nextEpisodeRow == null && sheet.wholeSeasonRow == null &&
        selectedMovieRow != null
    ) {
        val row = selectedMovieRow
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Button(
                onClick = {
                    if (row.isLocked) {
                        onLockedRow()
                    } else {
                        row.option?.let { onDownloadOption(it) }
                    }
                },
                shape = RaddTokens.Shape.Input,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(
                        horizontal = RaddTokens.Space.Gutter,
                        vertical = RaddTokens.Space.Md,
                    )
                    .heightIn(min = 56.dp), // token-exempt: exact CTA
            ) {
                Text(
                    text = if (sheet.batchBands != null) {
                        batchDownloadFooterText(
                            count = sheet.batchEpisodes?.size ?: 0,
                            bandLabel = com.raddstream.app.viewmodel
                                .shortBandLabel(row.band),
                            sizeBytes = row.option?.honestPerBandSizeBytes,
                        )
                    } else {
                        movieDownloadFooterText(
                            languageLabel = effectiveMovieChip?.label
                                ?: movieDownloadFooterLanguageLabel(
                                    row.option, selectedMovieChip,
                                ),
                            bandLabel = com.raddstream.app.viewmodel
                                .shortBandLabel(row.band),
                            sizeBytes = row.option?.honestPerBandSizeBytes,
                        )
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = brandSp(16), lineHeight = brandSp(22),
                    ),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (sheet.nextEpisodeRow != null || sheet.wholeSeasonRow != null) {
        val allSelected = downloadableEpisodes.isNotEmpty() &&
            selectedEpisodes.size == downloadableEpisodes.size
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(
                        horizontal = RaddTokens.Space.Gutter,
                        vertical = RaddTokens.Space.Md,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                Button(
                    onClick = {
                        // Locked episodes never ride the CTA, even if
                        // the lock rules landed after the ticks were
                        // seeded (Team5 lane12).
                        val targets = selectedEpisodes
                            .filter { it !in lockedEpisodeNumbers }
                            .sorted().map {
                                BatchEpisodeTarget(seasonNumber, it)
                            }
                        // Chips wired: start at the chip band now.
                        // No bands (guide-only season) keeps the old
                        // batch sheet path — never a dead CTA.
                        val band = effectiveBand
                        if (band != null && sheet.seasonQualityBands.isNotEmpty()) {
                            onStartBatch(band, targets, pickedSeasonAudio?.audio)
                        } else {
                            onSelectEpisodes(targets)
                        }
                    },
                    enabled = selectedEpisodes.isNotEmpty(),
                    shape = RaddTokens.Shape.Input,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp), // token-exempt: exact CTA
                ) {
                    Text(
                        text = seasonSelectButtonText(
                            selectedEpisodes.size,
                            seasonEpisodes
                                .filter { it.numberWithinSeason in selectedEpisodes }
                                .map { episodeChipSizeBytes(it) },
                        ),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = brandSp(16),
                            lineHeight = brandSp(22),
                        ),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    }
}

/**
 * Exact download-sheet design (owner screenshots, 2 Jan 2027):
 * title + close, bordered poster card with free space right,
 * Quality 3-column grid, Audio pills, episode rows, 56dp CTA.
 * One component set for movie + season so both paint identically.
 */
@Composable
private fun DownloadSheetTitleRow(title: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = brandSp(20), lineHeight = brandSp(26),
            ),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(RaddTokens.Touch.MinTarget),
        ) {
            Icon(
                painterResource(R.drawable.ic_action_close),
                contentDescription = "Close download sheet",
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DownloadSheetHeaderCard(
    posterUrl: String?,
    title: String?,
    metaLine: String?,
    freeText: String?,
) {
    Surface(
        shape = RaddTokens.Shape.Input,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            RaddTokens.Border.Hairline,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(RaddTokens.Space.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                RaddTokens.Space.Md,
            ),
        ) {
            CatalogImage(
                url = posterUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(width = 48.dp, height = 64.dp)
                    .clip(RaddTokens.Shape.Poster),
                surface = ImageSurface.Thumb,
                alignment = Alignment.TopCenter,
                fallbackLabel = null,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title?.takeIf { it.isNotBlank() } ?: "Download",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = brandSp(17), lineHeight = brandSp(22),
                    ),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                metaLine?.takeIf { it.isNotBlank() }?.let { meta ->
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(13),
                            lineHeight = brandSp(18),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            freeText?.let { free ->
                Text(
                    text = free,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = brandSp(13), lineHeight = brandSp(18),
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DownloadSheetSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = brandSp(16), lineHeight = brandSp(21),
        ),
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun DownloadSheetQualityCell(
    label: String,
    subline: String?,
    selected: Boolean,
    locked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedFill = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surface,
        MaterialTheme.colorScheme.primary,
        0.20f,
    )
    Surface(
        onClick = onClick,
        shape = RaddTokens.Shape.Logo,
        color = if (selected) {
            selectedFill
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            RaddTokens.Border.Hairline,
            if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
        ),
        modifier = modifier.height(56.dp)
            .semantics { this.selected = selected },
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(horizontal = RaddTokens.Space.Sm),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label + if (locked) " ♛" else "",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = brandSp(15), lineHeight = brandSp(20),
                ),
                fontWeight = if (selected) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            subline?.let { sub ->
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = brandSp(12), lineHeight = brandSp(16),
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadSheetAudioPills(
    chips: List<DetailLanguageChip>,
    selectedLabel: String?,
    onPick: (DetailLanguageChip) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        for (chip in chips) {
            val pillSelected = chip.label == selectedLabel
            val selectedFill = androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.primary,
                0.20f,
            )
            Surface(
                onClick = { onPick(chip) },
                shape = CircleShape,
                color = if (pillSelected) {
                    selectedFill
                } else {
                    Color.Transparent
                },
                border = BorderStroke(
                    RaddTokens.Border.Hairline,
                    if (pillSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                            .copy(alpha = 0.55f)
                    },
                ),
                modifier = Modifier.height(40.dp)
                    .semantics { selected = pillSelected },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(
                        horizontal = 18.dp,
                    ),
                ) {
                    Text(
                        text = chip.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14),
                            lineHeight = brandSp(19),
                        ),
                        fontWeight = if (pillSelected) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Medium
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Season Audio pills: proven guide audio across the season
 * (dub first, then original by name, then alpha) + Original
 * last; no proven audio = Original only. Pure.
 */
internal fun seasonDownloadAudioChips(
    episodes: List<EpisodeGroup>,
    originalLanguage: String?,
): List<DetailLanguageChip> {
    val proven = WireText.normalizedLanguages(
        episodes.flatMap { it.guideAudioLanguages },
    ).filter { it !in setOf("dual", "multi", "dual audio") }
    if (proven.isEmpty()) return listOf(DetailLanguageChip("Original", ""))
    val original = WireText.normalizeLanguage(originalLanguage)
    val dubRank = listOf("hindi", "urdu", "punjabi")
    val ordered = proven.sortedWith(
        compareBy(
            { dubRank.indexOf(it).takeIf { i -> i >= 0 } ?: dubRank.size },
            { if (it == original) 0 else 1 },
            { it },
        ),
    )
    return ordered.map {
        DetailLanguageChip(WireText.languageDisplayName(it) ?: it, it)
    } + DetailLanguageChip("Original", "")
}

/**
 * Cards redesign (24 Dec 2026): plain data note for a quality card,
 * derived from the band only — never a size/time number (those come
 * from the row's measured sizeLine or stay unsaid). Pure.
 */
internal fun qualityCardDataNote(band: String, isAuto: Boolean): String {
    if (isAuto) return "Changes with your net"
    val height = com.raddstream.app.player.bandHeight(band)
    val lower = band.trim().lowercase()
    return when {
        height >= 2000 || lower.contains("2160") || lower.contains("4k") ->
            "Best picture · uses the most data"
        height >= 960 || lower.contains("1080") || lower.contains("fhd") ->
            "Sharpest picture · uses more data"
        height in 601..959 || lower.contains("720") ->
            "Balanced quality · good for most phones"
        height in 1..600 || lower.contains("540") || lower.contains("480") ||
            lower.contains("460") || lower.contains("360") || lower == "sd" ->
            "Smaller file · uses less data"
        else -> "Good for most phones"
    }
}

/** Small pill on a quality/season card: RECOMMENDED / DATA SAVER. */
@Composable
private fun QualityCardBadge(text: String) {
    Surface(
        shape = RaddTokens.Shape.Pill,
        color = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = RaddTokens.Space.Sm,
                vertical = RaddTokens.Component.DetailQualityBadgePaddingVertical,
            ),
        )
    }
}

/** Radio + check for the selected card; dot springs in (140-160ms). */
@Composable
private fun QualityCardRadio(selected: Boolean) {
    val reduceMotion = rememberReduceMotion()
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "qualityCardRadio",
    )
    Box(
        modifier = Modifier
            .size(RaddTokens.Component.DetailQualityRadioSize)
            .border(
                width = RaddTokens.Border.Emphasis,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                shape = CircleShape,
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        if (dotScale > 0f) {
            Box(
                modifier = Modifier
                    .size(RaddTokens.Component.DetailQualityRadioDotSize)
                    .graphicsLayer { scaleX = dotScale; scaleY = dotScale }
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}

/**
 * Quality row tap target: a dead/unavailable band never eats the
 * tap — it steps to the highest lower playable row, else Auto.
 * Pure. (Device flaw 30 Dec 2026: dead row was disabled, tap did
 * nothing, website-feel dead element.)
 */
internal fun qualityRowTapTarget(
    rows: List<QualitySheetRow>,
    tapped: QualitySheetRow,
): QualitySheetRow {
    if (!tapped.isDead) return tapped
    val tappedHeight = com.raddstream.app.player.bandHeight(tapped.band)
    return rows.filter { !it.isDead && !it.isAuto && !it.isLocked &&
            com.raddstream.app.player.bandHeight(it.band) in 1 until maxOf(tappedHeight, 1) }
        .maxByOrNull { com.raddstream.app.player.bandHeight(it.band) }
        ?: rows.firstOrNull { it.isAuto && !it.isDead }
        ?: tapped
}

/** One quality row of the detail sheet: plain words, real numbers only. */
@Composable
private fun DetailQualityRowView(
    row: QualitySheetRow,
    tapRow: QualitySheetRow = row,
    onClick: () -> Unit,
    onLocked: () -> Unit,
    /**
     * Spacious progress lane (7 Dec 2026): this rung's own download,
     * when one is moving or stopped — the same ledger row the inline
     * progress row paints. Null when the rung has no download (the
     * usual state) or when the sheet is not in DOWNLOAD mode.
     */
    downloadProgress: DetailDownloadProgress? = null,
) {
    // MM UI/UX top-10 #5: the server chip's active state, on the row that
    // IS the choice. The reference chip is 13px/700 with an 8px radius, a
    // red-tinted bg + #ff2a44 border + glow when active, and a green
    // #00e676 live dot. This app's accent is jade, never red (brand rule),
    // so the active row wears a jade border + jade glow over the
    // recommended container, and the live dot is the same green. The
    // Recommended marker is the current selection (BROWSE: the picked
    // band; PLAY: Auto; DOWNLOAD: the recommended band) — the dot marks
    // the copy that will actually play, and a tap on any other row moves
    // it. The radius drops 16dp → 8dp to match the chip.
    // UI-2027 lane 2: the row presses — scale 0.98 on press (the shared
    // pressScale with the row's own source, so the scale tracks the real
    // press), so a tap answers at once instead of reading dead.
    val rowPressSource = remember { MutableInteractionSource() }
    // Cards redesign (24 Dec 2026): 62dp card, 16dp radius, selected =
    // 1.5dp jade border + jade-tint fill, colour eases in 140ms.
    val selectedFill = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.primary,
        0.14f,
    )
    val cardColor by animateColorAsState(
        targetValue = if (row.isRecommended) {
            selectedFill
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(140),
        label = "qualityCardColor",
    )
    Surface(
        onClick = { if (tapRow.isLocked) onLocked() else onClick() },
        enabled = true,
        modifier = Modifier.pressScale(rowPressSource, pressedScale = 0.98f),
        interactionSource = rowPressSource,
        shape = RaddTokens.Shape.Group,
        color = cardColor,
        border = if (row.isRecommended) {
            BorderStroke(RaddTokens.Border.Selected, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
        shadowElevation = if (row.isRecommended) RaddTokens.Elevation.Card else RaddTokens.Elevation.None,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = RaddTokens.Component.DetailQualityCardMinHeight)
                .padding(
                    horizontal = RaddTokens.Component.DetailQualityRowPaddingHorizontal,
                    vertical = RaddTokens.Component.DetailQualityCardPaddingVertical,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QualityCardRadio(selected = row.isRecommended)
            Spacer(Modifier.width(RaddTokens.Space.Md))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (row.isLocked) {
                        Spacer(Modifier.width(RaddTokens.Space.Sm))
                        Icon(
                            painterResource(R.drawable.ic_action_lock),
                            contentDescription = null,
                            modifier = Modifier.size(RaddTokens.Icon.Sm),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // Badge names the pick in plain words; skipped when
                    // the title already says Recommended (no repeat).
                    val rowHeight = com.raddstream.app.player.bandHeight(row.band)
                    val badge = when {
                        row.isRecommended &&
                            !row.title.contains("Recommended", ignoreCase = true) ->
                            "RECOMMENDED"
                        !row.isRecommended && !row.isAuto && !row.isDead && !row.isLocked &&
                            (rowHeight in 1..600 || row.band.contains("480") ||
                                row.band.contains("540") || row.band.contains("360") ||
                                row.band.equals("sd", ignoreCase = true)) ->
                            "DATA SAVER"
                        else -> null
                    }
                    badge?.let {
                        Spacer(Modifier.width(RaddTokens.Space.Sm))
                        QualityCardBadge(it)
                    }
                }
                // Spacious pass (Dec 2026): the four bodySmall lines
                // (size/data, Best for, copies, download note) — plus
                // the dead-row line when it applies — join into ONE
                // " · " line, max 2 lines. Same words, one row.
                // 3856: host + honest size on every row (unknown named,
                // never faked); dead rows keep their no-link line.
                val details = if (row.isDead) {
                    // Vidraft preflight reason (unsaveable copy) is
                    // the dead row's own truth; only a copy-less
                    // dead band reads the generic no-link line.
                    row.downloadNote?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.detail_sheet_no_working_link)
                } else {
                    // Measured size/audio first (unchanged words), then
                    // the plain data note. Unknown size stays unsaid —
                    // never invented, row stays tappable.
                    listOf(row.detailLine, qualityCardDataNote(row.band, row.isAuto))
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" · ")
                }
                details?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        // 3872: host · size wraps to a second line —
                        // one ellipsised line clipped the size away.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Spacious progress lane: the rung's own progress, under
                // the details line — a slim jade bar (flat, not wavy:
                // the wave lives on the inline row only) plus the state
                // in plain words. Paused dims the bar; a failed rung
                // names its cause instead of a bar; a landed rung shows
                // its check. Same ledger row as the inline row, so the
                // sheet and the page can never disagree.
                downloadProgress?.let { DetailQualityProgressView(it) }
            }
            if (row.isRecommended) {
                Spacer(Modifier.width(RaddTokens.Component.DetailQualityCardGap))
                Icon(
                    painterResource(R.drawable.ic_action_check),
                    contentDescription = null,
                    modifier = Modifier.size(RaddTokens.Icon.Lg),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Lane A: one rung's download progress, shared by the quality
 * row and the download selector card — same ledger, same words. */
@Composable
private fun DetailQualityProgressView(progress: DetailDownloadProgress) {
    val rung = progress
    Spacer(Modifier.height(RaddTokens.Space.Xs))
    when (rung.state) {
        DeviceDownloadState.READY -> {
            Text(
                text = "✓",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        DeviceDownloadState.FAILED, DeviceDownloadState.PARTIAL -> {
            Text(
                text = rung.failureReason ?: detailDownloadStateLabel(rung),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        else -> {
            LinearProgressIndicator(
                drawStopIndicator = {},
                progress = { rung.progress ?: Float.NaN },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(RaddTokens.ProgressBar.Download)
                    .alpha(if (rung.state == DeviceDownloadState.PAUSED) 0.45f else 1f),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round,
            )
            Spacer(Modifier.height(RaddTokens.Space.Xs))
            Text(
                text = if (rung.finishing) {
                    detailDownloadStateLabel(rung)
                } else {
                    "${rung.percent?.let { "$it% · " }.orEmpty()}${detailDownloadStateLabel(rung)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (rung.state == DeviceDownloadState.PAUSED) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        }
    }
}

/** One of the two top rows of a series Download sheet. */
@Composable
private fun DetailQualitySeriesRow(
    row: SeriesDownloadRow,
    onClick: () -> Unit,
    /** Whole-season card: the default choice, jade-tinted + badge. */
    emphasized: Boolean = false,
) {
    // Cards redesign (24 Dec 2026): season choice cards — whole season
    // (total size in row.detail, from the same VM line as before) vs
    // pick-episodes vs this-episode. Callbacks/logic unchanged.
    val pressSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = Modifier.pressScale(pressSource, pressedScale = 0.98f),
        interactionSource = pressSource,
        shape = RaddTokens.Shape.Group,
        color = if (emphasized) {
            androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.primary,
                0.14f,
            )
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (emphasized) {
            BorderStroke(RaddTokens.Border.Selected, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = RaddTokens.Component.DetailQualityCardMinHeight)
                .padding(
                    horizontal = RaddTokens.Component.DetailQualityRowPaddingHorizontal,
                    vertical = RaddTokens.Component.DetailQualityCardPaddingVertical,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(RaddTokens.Component.DetailSeasonCardDiscSize)
                    .background(
                        if (emphasized) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        CircleShape,
                    )
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_action_download),
                    contentDescription = null,
                    modifier = Modifier.size(RaddTokens.Component.DetailSeasonCardIconSize),
                    tint = if (emphasized) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.width(RaddTokens.Space.Md))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (emphasized) {
                        Spacer(Modifier.width(RaddTokens.Space.Sm))
                        QualityCardBadge("RECOMMENDED")
                    }
                }
                Text(
                    text = row.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(RaddTokens.Space.Sm))
            Icon(
                painterResource(R.drawable.ic_action_chevron_right),
                contentDescription = null,
                modifier = Modifier.size(RaddTokens.Icon.Lg),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


/** 3902: one batch quality row — Auto/1080/720/480 (+2160 offered). */
internal data class BatchQualityOption(
    val label: String,
    val band: String,
    val sizeBytes: Long?,
    val isRecommended: Boolean,
)

/**
 * 3902 batch quality rows: Auto first (the recommended band, named),
 * then 1080/720/480 caps that at least one offered band can fill
 * without exceeding the pick, plus 2160 when offered. Size = the
 * proven per-episode sum at the highest offered band at/below the
 * pick; null = size unknown, never invented. Hosts never shown. Pure.
 */
internal fun batchQualityOptions(
    bands: List<String>,
    sizes: Map<String, Long?>,
    recommendedBand: String?,
): List<BatchQualityOption> {
    fun height(band: String): Int? {
        val key = band.trim().lowercase()
        if (key == "4k" || key == "uhd") return 2160
        return key.removeSuffix("p").toIntOrNull()?.takeIf { it in 100..4320 }
    }
    if (bands.isEmpty()) return emptyList()
    val recommended = recommendedBand?.takeIf { rec ->
        bands.any { it.equals(rec, ignoreCase = true) }
    } ?: bands.first()
    val options = ArrayList<BatchQualityOption>()
    options += BatchQualityOption(
        label = "Auto · up to ${com.raddstream.app.viewmodel.shortBandLabel(recommended)}",
        band = recommended,
        sizeBytes = sizes[recommended]
            ?: sizes.entries.firstOrNull { it.key.equals(recommended, true) }?.value,
        isRecommended = true,
    )
    // Exact bands only: a 480p-only title must never offer a
    // labelled 720p/1080p row backed by the 480p copy.
    for (pick in listOf(2160, 1080, 720, 480)) {
        val sizeBand = bands.firstOrNull { height(it) == pick } ?: continue
        options += BatchQualityOption(
            label = com.raddstream.app.viewmodel.shortBandLabel(sizeBand),
            band = sizeBand,
            sizeBytes = sizes[sizeBand]
                ?: sizes.entries.firstOrNull { it.key.equals(sizeBand, true) }?.value,
            isRecommended = false,
        )
    }
    return options
}

/** Honest free-space strip words. Pure; null free = checking, never guessed. */
internal fun freeSpaceStripText(freeBytes: Long?, neededBytes: Long?): String {
    val free = freeBytes?.takeIf { it >= 0 } ?: return "Phone space checking…"
    val base = "${formatMiB(free)} free on phone"
    val needed = neededBytes?.takeIf { it >= 1_000_000 } ?: return base
    return if (needed > free) {
        "$base · not enough for ≈ ${formatMiB(needed)}"
    } else {
        base
    }
}

/**
 * Per-episode size for the choose list: best single-episode copy only.
 * A season pack/range file is never one episode's size. Pure.
 */
internal fun episodeSelectSizeBytes(episode: EpisodeGroup): Long? =
    episode.prints
        .filter {
            !it.isPacked &&
                !((it.episodeFrom ?: 0) > 0 && (it.episodeTo ?: 0) > (it.episodeFrom ?: 0))
        }
        .maxByOrNull { it.rankKey }
        ?.sizeBytes
        ?.takeIf { it >= 1_000_000 }

/**
 * Whole season card line at the picked chip: count, band, repriced
 * total. Lane B: a partial total is named as partial (known bytes +
 * size for N of M episodes) and no known size says size shows while
 * saving — sizes are static data, nothing is checking. The viewer's
 * Wi-Fi-only note rides along. Pure.
 */
internal fun wholeSeasonChipDetail(
    downloadable: Int,
    total: Int,
    bandLabel: String,
    totalSizeBytes: Long?,
    wifiOnly: Boolean,
    knownSizeBytes: Long? = null,
    knownSizeCount: Int = 0,
): String {
    val count = if (total > downloadable) {
        "$downloadable of $total episodes"
    } else {
        "$downloadable episode${if (downloadable == 1) "" else "s"}"
    }
    val sizePart = when {
        totalSizeBytes != null && totalSizeBytes >= 1_000_000 ->
            "≈ ${formatMiB(totalSizeBytes)}"
        knownSizeBytes != null && knownSizeBytes >= 1_000_000 && knownSizeCount > 0 ->
            "≈ ${formatMiB(knownSizeBytes)} known · " +
                "size for $knownSizeCount of $downloadable episodes"
        else -> null
    }
    val parts = listOfNotNull(
        count,
        bandLabel.takeIf { it.isNotBlank() },
        sizePart,
        if (wifiOnly) "Wi-Fi only" else null,
    )
    return parts.joinToString(" · ")
}

internal fun seasonEpisodeSizeText(sizeBytes: Long?): String =
    sizeBytes?.takeIf { it >= 1_000_000 }?.let { "≈ ${formatMiB(it)}" }
        ?: "\u2014"

/** Choose-episodes button: count + live total, unknown named. Pure. */
/**
 * Exact movie download card: does THIS copy carry the picked
 * audio track? A copy whose inside audio is known must carry
 * the picked language — a different-language copy never
 * downloads silently. Unknown inside audio (tracks=[]) cannot
 * disprove the pick, so the same copy proceeds. Pure.
 */
internal fun movieDownloadChipMatches(
    option: QualityOption?,
    chip: DetailLanguageChip,
): Boolean {
    option ?: return false
    if (chip.audio.isBlank()) return true
    val audio = WireText.normalizedLanguages(
        option.audioTracks.map { it.language } + option.audioLanguages,
    )
    // Hindi/Urdu pair copy matches the pick, same rule as the
    // player; the footer names the actual pair language, so the
    // download is never a silent substitution.
    val pair = WireText.audioFallbackLanguage(chip.audio)
    return audio.isEmpty() || chip.audio in audio ||
        (pair != null && pair in audio)
}

/** One download-sheet quality chip: a quality category, its pick band, its lock. */
internal data class MovieDownloadQualityChip(
    val band: String,
    val isLocked: Boolean,
)

/**
 * Download-sheet quality chips: ONE chip per quality category
 * (Revyl v99 painted `720p\u265b | 720p | 480p | 480p` — rows
 * group by category+audio and carry raw band spellings like
 * 800p/540p/HD, while the old chip row deduped by exact band
 * string and every spelling painted its category label). The
 * crown is per category too: locked only when EVERY copy in
 * the category is locked, so a locked 800p twin never crowns
 * a 720p chip that has a free 720p copy under a 720p cap. The
 * chip's pick band is a free copy's band (exact category
 * spelling first), so tapping the chip stages a free copy of
 * exactly that category. Pure.
 */
internal fun movieDownloadQualityChips(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    lockedBands: Set<String> = emptySet(),
): List<MovieDownloadQualityChip> {
    val live = rows.filter { !it.isDead && !it.isAuto && it.option != null }
    fun locked(row: com.raddstream.app.viewmodel.QualitySheetRow): Boolean =
        row.isLocked || row.band in lockedBands
    return live
        .groupBy {
            com.raddstream.app.data.QualityCategory.canonicalBandKey(it.band)
        }
        .map { (category, group) ->
            val pick = group.firstOrNull { !locked(it) && it.band == category }
                ?: group.firstOrNull { !locked(it) }
                ?: group.firstOrNull { it.band == category }
                ?: group.first()
            MovieDownloadQualityChip(
                band = pick.band,
                isLocked = group.all { locked(it) },
            )
        }
}

/**
 * Exact movie download card row: picked band + picked language must
 * name the same copy. Auto (null band) takes the recommended row in
 * that language, else the first row in that language. No exact copy
 * = null, never a silent different language/quality download. Pure.
 */
internal fun movieDownloadSelectedRow(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    pickedBand: String?,
    chip: DetailLanguageChip?,
    lockedBands: Set<String> = emptySet(),
    autoBand: String? = null,
): com.raddstream.app.viewmodel.QualitySheetRow? {
    val live = rows.filter { !it.isDead && it.option != null }
    fun matches(row: com.raddstream.app.viewmodel.QualitySheetRow): Boolean =
        chip == null || movieDownloadChipMatches(row.option, chip)
    fun free(row: com.raddstream.app.viewmodel.QualitySheetRow): Boolean =
        !row.isLocked && row.band !in lockedBands
    // Proven-language match only: an unknown-audio copy matches
    // [matches] but must never beat a copy that truly carries the
    // picked language, or Auto silently saves Original.
    fun provenMatch(row: com.raddstream.app.viewmodel.QualitySheetRow): Boolean {
        if (chip == null || chip.audio.isBlank()) return false
        val proven = detailProvenAudioLanguages(listOfNotNull(row.option))
        val pair = WireText.audioFallbackLanguage(chip.audio)
        return chip.audio in proven || (pair != null && pair in proven)
    }
    fun atAutoBand(row: com.raddstream.app.viewmodel.QualitySheetRow): Boolean =
        autoBand != null && row.band == autoBand
    return if (pickedBand != null) {
        // Exact band first (the pick is honoured exactly), then
        // the same quality CATEGORY under another spelling/height
        // (picked "720p", copies at 800p/692p): the chip the
        // viewer tapped names the category, so a same-category
        // free copy is the same quality — never a different
        // category, and never the locked twin while a free
        // same-category copy exists.
        live.firstOrNull { it.band == pickedBand && matches(it) && free(it) }
            ?: live.firstOrNull {
                com.raddstream.app.viewmodel.sameBand(it.band, pickedBand) &&
                    matches(it) && free(it)
            }
            ?: live.firstOrNull { it.band == pickedBand && matches(it) }
            ?: live.firstOrNull {
                com.raddstream.app.viewmodel.sameBand(it.band, pickedBand) &&
                    matches(it)
            }
    } else {
        // Auto: the recommended band's copy first when it carries
        // the picked language, else any copy that truly carries
        // it (language pick wins over the Auto band), else the
        // recommended band's unknown-audio copy — which then
        // shows and saves as Original, never as the pick.
        live.firstOrNull { !it.isAuto && atAutoBand(it) && provenMatch(it) && free(it) }
            ?: live.firstOrNull { !it.isAuto && provenMatch(it) && free(it) }
            ?: live.firstOrNull { !it.isAuto && atAutoBand(it) && matches(it) && free(it) }
            ?: live.firstOrNull {
                it.isRecommended && !it.isAuto && matches(it) && free(it)
            } ?: live.firstOrNull { !it.isAuto && matches(it) && free(it) }
            ?: live.firstOrNull { !it.isAuto && provenMatch(it) }
            ?: live.firstOrNull { !it.isAuto && matches(it) }
            ?: live.firstOrNull { matches(it) }
    }
}

/**
 * Band pick the download sheet opens on (null = the Auto chip):
 * the viewer's concrete Quality-sheet pick honoured exactly
 * (cap-fitted by [movieDownloadInitialBand] when that band has no
 * copy), an Auto pick stays Auto so the footer names the real
 * band Auto will save, and no carried pick (batch/season) keeps
 * the recommended band. Pure.
 */
internal fun movieDownloadSheetInitialPick(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    lockedBands: Set<String> = emptySet(),
    selectedBand: String? = null,
    recommendedBand: String? = null,
    isBatch: Boolean = false,
): String? {
    if (isBatch) {
        return movieDownloadInitialBand(
            rows, lockedBands, preferredBand = recommendedBand,
        )
    }
    val pick = selectedBand?.takeIf { it.isNotBlank() }
    if (pick == LadderForScope.AUTO) return null
    return movieDownloadInitialBand(
        rows, lockedBands, preferredBand = pick ?: recommendedBand,
    )
}

/**
 * Download-sheet language chips: every proven language across the
 * live copies, plus one Original chip when any live copy's audio
 * is unknown — that copy saves as Original, so Original must be a
 * paintable, pickable truth instead of a footer surprise. Pure.
 */
internal fun movieDownloadLanguageChips(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    originalLanguage: String?,
): List<DetailLanguageChip> {
    val base = detailLanguageChips(
        rows.mapNotNull { it.option }, originalLanguage,
    )
    val anyUnknownAudio = rows.any { row ->
        row.option != null &&
            detailProvenAudioLanguages(listOf(row.option)).isEmpty()
    }
    return if (anyUnknownAudio && base.none { it.label == "Original" }) {
        base + DetailLanguageChip("Original", "")
    } else {
        base
    }
}

/**
 * The language chip that paints selected for the selected copy:
 * the pick when this copy's proven audio carries it (Hindi/Urdu
 * pair names the actual pair language), Original when this
 * copy's audio is unknown, else this copy's original/first
 * proven language. Chip, footer and saved identity read this
 * one answer, so shown always equals real. Pure.
 */
internal fun movieDownloadEffectiveChip(
    chips: List<DetailLanguageChip>,
    picked: DetailLanguageChip?,
    row: com.raddstream.app.viewmodel.QualitySheetRow?,
    originalLanguage: String? = null,
): DetailLanguageChip? {
    val option = row?.option ?: return picked ?: chips.firstOrNull()
    val proven = detailProvenAudioLanguages(listOf(option))
    if (proven.isEmpty()) {
        return chips.firstOrNull { it.label == "Original" }
            ?: DetailLanguageChip("Original", "")
    }
    if (picked != null && picked.audio.isNotBlank()) {
        if (picked.audio in proven) return picked
        val pair = WireText.audioFallbackLanguage(picked.audio)
        if (pair != null && pair in proven) {
            return chips.firstOrNull { it.audio == pair }
                ?: DetailLanguageChip(
                    WireText.languageDisplayName(pair) ?: pair, pair,
                )
        }
    }
    val original = WireText.normalizeLanguage(originalLanguage)
    val effective = original?.takeIf { it in proven } ?: proven.first()
    return chips.firstOrNull { it.audio == effective }
        ?: DetailLanguageChip(
            WireText.languageDisplayName(effective) ?: effective, effective,
        )
}

/**
 * Plain-words note when the picked language cannot be honoured
 * by the selected copy: proven-different audio keeps the
 * no-match words (no Start), unknown audio says the copy will
 * save as its effective language and names the band that truly
 * carries the pick when one exists. Null when pick = effective.
 * Pure.
 */
internal fun movieDownloadLanguageNote(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    pickedBand: String?,
    chip: DetailLanguageChip?,
    selectedRow: com.raddstream.app.viewmodel.QualitySheetRow?,
    effectiveChip: DetailLanguageChip?,
): String? {
    if (chip == null || chip.audio.isBlank()) return null
    if (selectedRow == null) {
        return movieDownloadNoMatchNote(rows, pickedBand, chip)
    }
    if (effectiveChip?.label == chip.label) return null
    val effectiveLabel = effectiveChip?.label ?: "Original"
    val bandLabel =
        com.raddstream.app.viewmodel.shortBandLabel(selectedRow.band)
    // Exact design words: "Hindi unavailable in 720p; saves as
    // Original." — one plain line, no second instruction.
    return "${chip.label} unavailable in $bandLabel; " +
        "saves as $effectiveLabel."
}

/**
 * Band the movie/batch sheet opens on: the preferred (remembered
 * batch) band's cap row, else the recommended row, else the first
 * row — always stepping to a free band when one exists, so a free
 * viewer never opens on a locked CTA. Pure.
 */
internal fun movieDownloadInitialBand(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    lockedBands: Set<String> = emptySet(),
    preferredBand: String? = null,
): String? {
    val live = rows.filter { !it.isDead && !it.isAuto && it.option != null }
    if (live.isEmpty()) return null
    fun free(band: String): Boolean = band !in lockedBands &&
        live.filter { it.band == band }.any { !it.isLocked }
    val preferred = preferredBand?.let { pref ->
        val prefHeight = com.raddstream.app.player.bandHeight(pref)
        live.map { it.band }.distinct()
            .filter {
                com.raddstream.app.player.bandHeight(it) in 1..prefHeight
            }
            .maxByOrNull { com.raddstream.app.player.bandHeight(it) }
            ?: live.minByOrNull {
                com.raddstream.app.player.bandHeight(it.band)
            }?.band
    }
    val ordered = listOfNotNull(
        preferred,
        live.firstOrNull { it.isRecommended }?.band,
    ) + live.map { it.band }
    return ordered.firstOrNull { free(it) } ?: ordered.firstOrNull()
}

/** Season Auto band: recommended, stepping to best free chip. Pure. */
internal fun seasonDownloadAutoBand(
    bands: List<String>,
    recommendedBand: String?,
    lockedBands: Set<String> = emptySet(),
): String? {
    val ordered = listOfNotNull(recommendedBand) + bands
    return ordered.firstOrNull { it !in lockedBands }
        ?: ordered.firstOrNull()
}

/**
 * One episode's size at the picked chip. While season quality
 * chips price the sheet, only that band's proven size counts —
 * the best-print fallback (often a higher band) made 480p rows
 * read ~900 MB against a smaller total. No chips: fallback stands.
 * Pure.
 */
internal fun seasonEpisodeChipSizeBytes(
    bandSizes: Map<String, Long?>,
    effectiveBand: String?,
    hasSeasonBands: Boolean,
    fallbackBytes: Long?,
): Long? = if (hasSeasonBands) {
    effectiveBand?.let { band ->
        com.raddstream.app.viewmodel.episodeBandSizeBytes(bandSizes, band)
    }
} else {
    fallbackBytes
}

/** Header total: complete named Total, partial named partial. Pure. */
internal fun seasonDownloadTotalText(
    knownBytes: Long?,
    knownCount: Int,
    totalCount: Int,
): String? {
    val known = knownBytes?.takeIf { it >= 1_000_000 } ?: return null
    return when {
        totalCount > 0 && knownCount >= totalCount ->
            "Total \u2248 ${formatMiB(known)}"
        knownCount > 0 ->
            "\u2248 ${formatMiB(known)} known \u00b7 " +
                "size for $knownCount of $totalCount episodes"
        else -> null
    }
}

/** Scope-card total, compact form of [seasonDownloadTotalText]. Pure. */
internal fun seasonDownloadScopeTotalText(
    knownBytes: Long?,
    knownCount: Int,
    totalCount: Int,
): String? {
    val known = knownBytes?.takeIf { it >= 1_000_000 } ?: return null
    return when {
        totalCount > 0 && knownCount >= totalCount ->
            "\u2248 ${formatMiB(known)}"
        knownCount > 0 ->
            "\u2248 ${formatMiB(known)} known ($knownCount/$totalCount sizes)"
        else -> null
    }
}

/** Batch CTA: count + quality + honest total/unknown. Pure. */
internal fun batchDownloadFooterText(
    count: Int,
    bandLabel: String,
    sizeBytes: Long?,
): String = listOfNotNull(
    "Download $count episode" + if (count == 1) "" else "s",
    sizeBytes?.takeIf { it >= 1_000_000 }
        ?.let { "\u2248 ${formatMiB(it)}" },
).joinToString(" \u00b7 ")

/**
 * No-match band words, pure: the picked language has no copy
 * at the picked band (or at any band on Auto) — say so in
 * plain words instead of silently moving the band or the
 * language chip. Null when an exact copy exists (an
 * unknown-audio copy counts as downloadable, see
 * [movieDownloadChipMatches]) or nothing is picked.
 */
internal fun movieDownloadNoMatchNote(
    rows: List<com.raddstream.app.viewmodel.QualitySheetRow>,
    pickedBand: String?,
    chip: DetailLanguageChip?,
): String? {
    if (chip == null || chip.audio.isBlank()) return null
    if (movieDownloadSelectedRow(rows, pickedBand, chip) != null) return null
    return if (pickedBand != null) {
        "${chip.label} is not available in " +
            com.raddstream.app.viewmodel.shortBandLabel(pickedBand) +
            ". Pick another quality or language."
    } else {
        "${chip.label} is not available for this download. " +
            "Pick another language."
    }
}

/**
 * Footer language, honest: the picked language only when this
 * copy's proven inside audio carries it. Unknown inside audio
 * (tracks=[]) may still download — it cannot disprove the
 * pick — but the footer must not claim the same track: it
 * reads "Original". Proven audio the pick did not name reads
 * its own first proven language. Pure.
 */
internal fun movieDownloadFooterLanguageLabel(
    option: QualityOption?,
    chip: DetailLanguageChip?,
): String {
    option ?: return chip?.label ?: "Original"
    val proven = detailProvenAudioLanguages(listOf(option))
    if (chip != null && chip.audio.isNotBlank() && chip.audio in proven) {
        return chip.label
    }
    val pair = chip?.let { WireText.audioFallbackLanguage(it.audio) }
    if (pair != null && pair in proven) {
        return WireText.languageDisplayName(pair) ?: "Original"
    }
    val first = proven.firstOrNull() ?: return "Original"
    return WireText.languageDisplayName(first) ?: "Original"
}

/** Exact movie footer: Start Download, language, quality, honest size. Pure. */
internal fun movieDownloadFooterText(
    languageLabel: String?,
    bandLabel: String,
    sizeBytes: Long?,
): String = listOfNotNull(
    "Download",
    sizeBytes?.takeIf { it >= 1_000_000 }?.let { formatMiB(it) },
).joinToString(" \u00b7 ")

/**
 * Season scope card state from the ticked set: exact This set,
 * exact Whole set, else custom (neither card paints selected). Pure.
 */
internal fun seasonScopeForSelection(
    selected: Set<Int>,
    thisEpisode: Int?,
    wholeEpisodes: Set<Int>,
): String = when {
    selected.isNotEmpty() && selected == wholeEpisodes -> "whole"
    thisEpisode != null && selected == setOf(thisEpisode) -> "this"
    else -> "custom"
}

/**
 * Season download card language line: audio only (subtitles live
 * in player CC), one shared audio truth, Mixed when episodes
 * differ, "Original audio" when metadata is unknown — audio is
 * never None and never left checking. Pure.
 */
internal fun downloadSheetLanguageSummary(episodes: List<EpisodeGroup>): String {
    val lines = episodes.mapNotNull { episodeSubLine(it) }
        .mapNotNull { line ->
            line.split(" \u00b7 ").firstOrNull { it.endsWith(" audio") }
        }
        .distinct()
    return when {
        lines.isEmpty() -> "Original audio"
        lines.size == 1 -> lines.single()
        else -> "Mixed audio"
    }
}

internal fun seasonSelectButtonText(count: Int, sizes: List<Long?>): String {
    if (count <= 0) return "Select episodes to continue"
    val episodes = "Download $count episode" + if (count == 1) "" else "s"
    val known = sizes.mapNotNull { it?.takeIf { size -> size >= 1_000_000 } }
    // Exact design: partial sizes estimate the whole from the
    // known per-episode average (410 MB x 8 = ≈ 3.3 GB),
    // still marked ≈, never a measured total.
    return when {
        known.size == count -> "$episodes · ≈ ${formatMiB(known.sum())}"
        known.isNotEmpty() -> "$episodes · ≈ " +
            formatMiB(known.sum() / known.size * count)
        else -> episodes
    }
}

/** 3902: batch confirm line — exact count, quality, total or unknown. Pure. */
internal fun batchConfirmLine(count: Int, qualityLabel: String, sizeBytes: Long?): String {
    val episodes = "$count episode${if (count == 1) "" else "s"}"
    val total = sizeBytes?.takeIf { it > 0 }?.let { "≈ ${formatMiB(it)} total" }
    return listOfNotNull(episodes, qualityLabel, total).joinToString(" · ")
}

/** 3902: whole-season summary with skipped count named. Pure. */
internal fun seasonDownloadSummary(
    downloadable: Int,
    skipped: Int,
    detail: String?,
): String {
    val counts = "$downloadable episode${if (downloadable == 1) "" else "s"} available" +
        if (skipped > 0) " · $skipped not available will be skipped" else ""
    return listOfNotNull(counts, detail?.takeIf { it.isNotBlank() }).joinToString(" · ")
}

/** One band row of a batch sheet: the band every ticked episode shares. */
@Composable
private fun DetailQualityBatchRow(
    band: String,
    isRecommended: Boolean,
    detail: String? = null,
    onClick: () -> Unit,
    label: String? = null,
) {
    Surface(
        onClick = onClick,
        shape = RaddTokens.Shape.Card,
        color = if (isRecommended) {
            androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.primary,
                0.14f,
            )
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (isRecommended) {
            BorderStroke(RaddTokens.Border.Selected, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = RaddTokens.Component.DetailQualityRowPaddingHorizontal, vertical = RaddTokens.Space.Xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label ?: com.raddstream.app.viewmodel.shortBandLabel(band),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (isRecommended) {
                        Spacer(Modifier.width(RaddTokens.Space.Sm))
                        Text(
                            text = "★",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                detail?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Minimum width (dp) for one 44dp Detail action pill to show its
 * FULL label: 20dp icon + 6dp spacer + 8dp side padding each side
 * (42dp fixed) plus the label text estimated at [charWidthFactor]
 * of the font size per character, scaled by the live font scale.
 * Conservative on purpose — underestimating is what truncated
 * "Download" to "Downlo…" and cut Resume. Pure.
 */
internal fun detailActionMinWidthDp(
    label: String,
    fontSizeSp: Float,
    fontScale: Float,
    charWidthFactor: Float,
): Float = 42f + label.length * fontSizeSp * fontScale.coerceAtLeast(0.5f) * charWidthFactor

/** How the Play Now / Download / Save pills arrange at a width. Pure. */
internal enum class DetailPrimaryActionsLayout { ONE_ROW, PLAY_THEN_ROW, STACKED }

/**
 * One v8 row only when every pill's full-label minimum plus the
 * 8dp gaps fits the available width; else Play full-width first
 * with Download/Save sharing a row; all three stack only when
 * even Download + Save cannot share. Pure.
 */
internal fun detailPrimaryActionsLayout(
    availableWidthDp: Float,
    playMinWidthDp: Float,
    downloadMinWidthDp: Float,
    saveMinWidthDp: Float?,
): DetailPrimaryActionsLayout {
    val gapDp = 8f
    val oneRowDp = playMinWidthDp + downloadMinWidthDp + gapDp +
        (saveMinWidthDp?.plus(gapDp) ?: 0f)
    if (availableWidthDp >= oneRowDp) return DetailPrimaryActionsLayout.ONE_ROW
    val pairDp = downloadMinWidthDp + (saveMinWidthDp?.plus(gapDp) ?: 0f)
    return if (availableWidthDp >= pairDp) {
        DetailPrimaryActionsLayout.PLAY_THEN_ROW
    } else {
        DetailPrimaryActionsLayout.STACKED
    }
}

/**
 * Visible Play label, one pattern movie+series: "Play Now"
 * beside Download/Save in one row. A long "Resume S1:E3"
 * pill forced the series actions onto two rows while a
 * movie read one row (APK4753); the resume episode/time
 * stays the button's spoken name and in the episode boxes.
 * A non-Play door ("Watch on the provider's page") keeps
 * its own honest words. Pure.
 */
internal fun detailPlayDisplayLabel(playLabel: String): String {
    val short = playLabel.substringBefore(" · ").trim().ifBlank { playLabel }
    return if (short == "Play" || short.startsWith("Play ") ||
        short == "Resume" || short.startsWith("Resume ")
    ) {
        "Play Now"
    } else {
        short
    }
}

/** Action label for the My List toggle button under Play. */
internal fun favoriteActionLabel(isFavorite: Boolean): String =
    if (isFavorite) "Saved" else "My List"

/** Revyl 3424: collapsed synopsis cut at a word boundary, never mid-word. */
internal fun wordBoundaryEllipsis(text: String, visibleEnd: Int): String {
    val cut = text.take(visibleEnd.coerceIn(0, text.length))
    val lastSpace = cut.lastIndexOf(' ')
    return (if (lastSpace > 0) cut.take(lastSpace) else cut).trimEnd() + "\u2026"
}

/**
 * Detail redesign (Nov 2026): one season, one row — "Season 1 — 12
 * episodes ›". The episodes live on the season's own sub-page, so this
 * row only says how many there are (the B2 guide total when the server
 * named one, "Full season" for a whole-season file) and where the tap
 * goes. A whole row, 48dp tall, so the target is a thumb, not a word.
 */
// P1-8 (Nov 2026): SeasonRow is gone with the sub-page link — the
// dropdown below is the one season control now. Its 48dp surface
// row (title + count + chevron) lives on in [SeasonDropdown].

/**
 * DT-4 (round 2, partial — no BOM): Detail's entrance motion, the Home
 * rail pattern: one staggered entrance per section (index × 60ms),
 * fade + short rise on the RaddMotion springs; reduced-motion users get
 * a plain fade. Paparazzi renders with a frozen clock, so in inspection
 * mode the entrance is already over and the golden shows what the phone
 * shows after it settles. The reload-failure banner is NOT wrapped — a
 * failure notice must be visible the moment it arrives, never after a
 * delay.
 * P2-12 (audit B-43): the visibility now reads the parent's entered set
 * ([enteredIds], the My List pattern, owned by [DetailContent] above the
 * LazyColumn) instead of the wrapper's own local state — which died with
 * the recycled slot, so a section that scrolled out and back replayed
 * its entrance. Once a section's index is in the set, the section
 * renders settled.
 */
@Composable
private fun DetailEntrance(
    index: Int,
    enteredIds: Set<Int>,
    onEntered: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val inInspectionMode = LocalInspectionMode.current
    val reduceMotion = rememberReduceMotion()
    val isEntered = index in enteredIds
    LaunchedEffect(index) {
        if (inInspectionMode) return@LaunchedEffect
        if (index in enteredIds) return@LaunchedEffect
        if (!reduceMotion) delay(minOf(index, 4) * 60L)
        onEntered(index)
    }
    // APK4625 lane D: the entrance must NEVER collapse layout.
    // A visibility-animated entrance (visible=false) measured hero/actions at zero
    // height on open, so the LazyColumn anchored its first visible
    // item on overview/cast; when the hero then expanded above the
    // viewport the page read scrolled-open (Play offscreen, overview
    // under the status bar). Same fade+slide, painted with
    // graphicsLayer over the section's real height from frame one —
    // the list anchor stays item 0 and Play is above the fold.
    // Specs ride RaddMotion (M3 Expressive token values, Theme.kt S7).
    val entered = isEntered || inInspectionMode
    val entranceAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else RaddMotion.defaultEffects(),
        label = "detail-entrance-alpha",
    )
    val entranceSlide by animateFloatAsState(
        targetValue = if (entered) 0f else 1f,
        animationSpec = if (reduceMotion) snap() else RaddMotion.defaultSpatial(),
        label = "detail-entrance-slide",
    )
    Box(
        modifier.then(
            Modifier.graphicsLayer {
                alpha = entranceAlpha
                translationY = if (reduceMotion) 0f else entranceSlide * size.height / 4f
            },
        ),
    ) {
        content()
    }
}

/**
 * The one season control. Compact (Detail v8 dropdown row):
 * layers pill "Season 5", tap opens a bottom sheet with every
 * season, current ticked, episode count beside each. A
 * single-season title still shows the pill; its sheet names the
 * one season (nothing to switch, no dead tap). Non-compact keeps
 * the counted label + fast season rail for previews/sub-pages.
 */
/** Episode dropdown box (design lock: Language|Quality|Season|Episode
 *  one row). Label "E 12"; sheet lists episodes, tap selects only —
 *  hero Play plays the pick. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailEpisodeDropdown(
    episodes: List<Int>,
    selectedEpisode: Int?,
    onSelectEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = selectedEpisode?.let { "E $it" } ?: "Episode"
    DetailDropdownPill(
        iconRes = R.drawable.ic_tab_my_list,
        label = label,
        contentDescription = "Choose episode, $label",
        onClick = { expanded = true },
        modifier = modifier,
    )
    if (expanded) {
        ModalBottomSheet(
            onDismissRequest = { expanded = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = RaddTokens.Space.Gutter)
                    .padding(bottom = RaddTokens.Space.Lg),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Text(
                    text = "Episode",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                episodes.forEach { episode ->
                    val isSelected = episode == selectedEpisode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RaddTokens.Shape.Input)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .clickable(role = Role.Button) {
                                expanded = false
                                onSelectEpisode(episode)
                            }
                            .semantics {
                                contentDescription = "Episode $episode" +
                                    if (isSelected) ", selected" else ""
                            }
                            .padding(horizontal = RaddTokens.Space.Md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Episode $episode",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        if (isSelected) {
                            Icon(
                                painterResource(R.drawable.ic_action_check),
                                contentDescription = null,
                                modifier = Modifier.size(RaddTokens.Icon.Lg),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeasonDropdown(
    seasons: List<SeasonGroup>,
    selectedSeason: Int,
    onSelectSeason: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** v8 dropdown row: layers pill, no rail/count. */
    compact: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = seasons.firstOrNull { it.number == selectedSeason } ?: return
    Column(
        modifier = if (compact) modifier else modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        DetailDropdownPill(
            iconRes = R.drawable.ic_player_quality,
            label = if (compact) {
                "S ${selected.number}"
            } else {
                "Season ${selected.number} \u00b7 ${selected.episodeCountLabel}"
            },
            contentDescription = "Choose season, Season ${selected.number}",
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        )
        if (!compact && seasons.size > 1) {
            val ordered = seasons.distinctBy { it.number }.sortedBy { it.number }
            val railState = rememberLazyListState()
            LaunchedEffect(selectedSeason) {
                val index = ordered.indexOfFirst { it.number == selectedSeason }
                if (index > 0) railState.animateScrollToItem(index)
            }
            LazyRow(
                state = railState,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(ordered, key = { i, s -> "$i|season-chip-${s.number}" }) { _, season ->
                    val isSelected = season.number == selectedSeason
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RaddTokens.Shape.Pill)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .clickable(role = Role.Button) {
                                onSelectSeason(season.number)
                            }
                            .semantics {
                                contentDescription =
                                    "Open Season ${season.number}" +
                                        if (isSelected) ", selected" else ""
                            }
                            .padding(
                                horizontal = RaddTokens.Space.Md,
                                vertical = RaddTokens.Space.Sm,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Season ${season.number}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
    if (expanded) {
        ModalBottomSheet(
            onDismissRequest = { expanded = false },
            sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
            ),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = RaddTokens.Space.Gutter)
                    .padding(bottom = RaddTokens.Space.Lg),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Text(
                    text = "Season",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                seasons.sortedBy { it.number }.forEach { season ->
                    val isSelected = season.number == selectedSeason
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RaddTokens.Shape.Input)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .clickable(role = Role.Button) {
                                expanded = false
                                onSelectSeason(season.number)
                            }
                            .semantics {
                                contentDescription =
                                    "Season ${season.number}, ${season.episodeCountLabel}" +
                                        if (isSelected) ", selected" else ""
                            }
                            .padding(horizontal = RaddTokens.Space.Md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Season ${season.number} \u00b7 ${season.episodeCountLabel}",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = brandSp(14), lineHeight = brandSp(20),
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isSelected) {
                            Icon(
                                painterResource(R.drawable.ic_action_check),
                                contentDescription = null,
                                modifier = Modifier.size(RaddTokens.Icon.Lg),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * P1-8 (Nov 2026): one episode as a row in the inline list — the
 * still (or the episode-number fallback), "Episode N" + title, the
 * watched tick and the jade "Next" mark, and a 48dp download button.
 * The whole row plays the episode; only the download icon downloads
 * it. The spoken name is the SeasonScreen wording ("Episode 3, next
 * to watch"), so a TalkBack user hears the same sentence on both
 * pages. The still is 80dp wide (spacious pass, Dec 2026, down from
 * 96dp): big enough to read, small enough that the list stays a list.
 */
/**
 * Frame-audit T6 (29 Nov 2026): one stable plain-words sub-line per
 * episode — "720p · Hindi audio · English subtitles". The row used to
 * print the episode's raw release title ("1080p WEB-DL · H264 · Hindi
 * + …", or a bare filename fragment like "Episode 1 [Hindi Sub]"), and
 * the winning title changed between visits because the prints arrive in
 * no stable order. The sub-line now derives only from the prints'
 * structured fields — the best resolution, the known audio languages,
 * the known subtitle languages — so the same episode reads the same on
 * every visit, and a filename or codec string never renders. Null when
 * the prints carry none of the three (the row then shows the title
 * alone, never the raw title).
 */
internal fun episodeSubLine(episode: EpisodeGroup): String? {
    // APK4634 subtitle truth: guide primary-copy truth first; else
    // the ONE best playable print — aggregating every print claimed
    // subtitle languages the copy Play mints may not carry.
    val guideAudio = WireText.normalizedLanguages(episode.guideAudioLanguages)
        .map { it.replaceFirstChar { c -> c.uppercase() } }
    val guideSubs = if (episode.guideSubtitleTruth == "manifest_proven") {
        WireText.normalizedLanguages(episode.guideSubtitleLanguages)
            .map { it.replaceFirstChar { c -> c.uppercase() } }
    } else {
        emptyList()
    }
    if (guideAudio.isNotEmpty() || guideSubs.isNotEmpty() ||
        episode.guideSubtitleTruth == "manifest_proven_none"
    ) {
        val parts = mutableListOf<String>()
        val audio = guideAudio.sortedWith(compareBy { lang ->
            listOf("Hindi", "Urdu", "Punjabi", "English").indexOf(lang)
                .takeIf { it >= 0 } ?: 4
        })
        if (audio.isNotEmpty()) {
            val shown = audio.take(4)
            val more = audio.size - shown.size
            parts.add(shown.joinToString(", ") + (if (more > 0) " +$more more" else "") + " audio")
        }
        when {
            guideSubs.isNotEmpty() -> {
                val subs = guideSubs.sortedWith(compareBy { lang ->
                    listOf("Hindi", "Urdu", "English").indexOf(lang) // Hindi subtitle default, English user-select
                        .takeIf { it >= 0 } ?: 3
                })
                val shown = subs.take(4)
                val rawCount = episode.guideSubtitleLanguages
                    .map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().size
                val more = (rawCount - shown.size).coerceAtLeast(0)
                parts.add(shown.joinToString(", ") + (if (more > 0) " +$more more" else "") + " subtitles")
            }
            episode.guideSubtitleTruth == "manifest_proven_none" ->
                parts.add("no subtitles")
        }
        return parts.joinToString(" \u00b7 ").ifBlank { null }
    }
    val print = episode.prints.filter { it.playableHere }
        .maxByOrNull { it.rankKey } ?: episode.bestPrint ?: return null
    val parts = mutableListOf<String>()
    // Lane6 episode audio inconsistent: guide path normalized/
    // sorted/capped, print path printed raw casing/order/count
    // ("hindi, English, hindi audio" vs "Hindi audio"). One format.
    fun episodeLangLine(languages: List<String>, rank: List<String>): List<String> =
        WireText.normalizedLanguages(languages)
            .map { it.replaceFirstChar { c -> c.uppercase() } }
            .sortedWith(compareBy { lang ->
                rank.indexOf(lang).takeIf { it >= 0 } ?: rank.size
            })
    fun capped(languages: List<String>): String {
        val shown = languages.take(4)
        val more = languages.size - shown.size
        return shown.joinToString(", ") + (if (more > 0) " +$more more" else "")
    }
    val audio = episodeLangLine(
        print.languages.filter { isKnownLanguage(it.trim()) },
        listOf("Hindi", "Urdu", "Punjabi", "English"),
    )
    if (audio.isNotEmpty()) parts.add(capped(audio) + " audio")
    val subRank = listOf("Hindi", "Urdu", "English")
    val trackSubs = if (print.subtitlesAvailable && !print.subtitlesHardcoded) {
        episodeLangLine(print.subtitleLangs.filter { isKnownLanguage(it.trim()) }, subRank)
    } else {
        emptyList()
    }
    val burnedSubs = if (print.subtitlesAvailable && print.subtitlesHardcoded) {
        episodeLangLine(print.subtitleLangs.filter { isKnownLanguage(it.trim()) }, subRank)
            .filter { it !in trackSubs }
    } else {
        emptyList()
    }
    if (trackSubs.isNotEmpty()) parts.add(capped(trackSubs) + " subtitles")
    if (burnedSubs.isNotEmpty()) {
        parts.add(capped(burnedSubs) + " subtitles (burned-in)")
    }
    return parts.joinToString(" \u00b7 ").ifBlank { null }
}

/**
 * APK4740: "Episode N · Title" when a clean episode title is
 * proven, honest bare "Episode N" otherwise. Raw release titles
 * (codec/quality/filename/bracket junk) are never painted.
 */
internal fun episodeRowTitle(episode: EpisodeGroup): String {
    val base = "Episode ${episode.numberWithinSeason}"
    var title = episode.title?.trim().orEmpty()
    if (title.isBlank()) return base
    val junk = Regex(
        "(?i)(\\b(1080p|720p|480p|360p|2160p|4k|web[- ]?dl|webrip|bluray|hdtv|x264|x265|h264|h265|hevc|aac|ddp?5\\.1|esubs?|subs?|dubbed|dual audio)\\b|\\[|\\]|\\.(mkv|mp4|avi)\\b|s\\d{1,2}e\\d{1,3})",
    )
    if (junk.containsMatchIn(title)) return base
    title = title
        .replace(Regex("(?i)^episode\\s*\\d+\\s*[-–—:·.]?\\s*"), "")
        .replace(Regex("(?i)^e\\d+\\s*[-–—:·.]?\\s*"), "")
        .trim(' ', '-', '–', '—', ':', '·', '.')
    if (title.isBlank() || title.equals(base, true) ||
        title.equals("Episode", true) || title.all { it.isDigit() }
    ) {
        return base
    }
    return "$base \u00b7 $title"
}

/** Team2: "45 min · 12 Jan 2026" from real guide data only. */
internal fun episodeMetaLine(episode: EpisodeGroup): String? {
    val parts = mutableListOf<String>()
    episode.runtimeMinutes?.takeIf { it in 3..600 }?.let { mins ->
        parts.add(if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "$mins min")
    }
    val raw = episode.airDate?.trim().orEmpty()
    val seg = raw.split("-")
    val months = listOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec")
    val y = seg.getOrNull(0)?.toIntOrNull()
    val m = seg.getOrNull(1)?.toIntOrNull()
    val d = seg.getOrNull(2)?.take(2)?.toIntOrNull()
    if (y != null && m != null && d != null && m in 1..12 && d in 1..31) {
        parts.add("$d ${months[m - 1]} $y")
    }
    return parts.joinToString(" \u00b7 ").ifBlank { null }
}

@Composable
internal fun EpisodeListRow(
    episode: EpisodeGroup,
    isWatched: Boolean,
    isNext: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    // Audit Q9 (Dec 2026): the work's poster art, for the episode thumb when
    // the episode carries no still — the poster reads as the episode, where
    // the solid glyph tile read as a missing image. Null when the work has
    // no poster; the row then keeps the glyph tile.
    posterUrl: String? = null,
    /** Test-only seams, like [CatalogImage]'s own: a test hands its loader here. */
    imageLoader: ImageLoader? = null,
    /** Test-only seam, like [CatalogImage]'s own: force past the metered-data gate. */
    forceLoad: Boolean = false,
    /**
     * Season quality switch (Dec 2026): the band this episode will
     * play ("720p", or "Auto · 720p" when Auto chose it), or the
     * plain text "No copy" when it has no playable copy. Null (the
     * default) means the caller provides no quality info at all, and
     * the row shows nothing here — so tests and previews that pass
     * nothing keep their existing screenshots.
     */
    qualityLabel: String? = null,
    /**
     * Season quality switch (Dec 2026): tap the chip to open this
     * episode's quality sheet. Null when there is no copy to choose
     * from — the chip is then plain text, not a button.
     */
    onQualityClick: (() -> Unit)? = null,
    /**
     * Season quality switch (Dec 2026): false when the episode has
     * no copy that can be saved — the download icon is veiled
     * instead of opening a sheet with nothing in it.
     */
    downloadEnabled: Boolean = true,
) {
    // P1-8: EpisodeGroup carries no playable flag of its own — the
    // same derivation SeasonScreen's seasonTiles uses: any print that
    // plays here or opens a provider page.
    val playable = episode.guideUnitId != null ||
        episode.prints.any { it.playableHere || it.opensProviderPage }
    val rowTitle = episodeRowTitle(episode)
    val description = when {
        !playable -> "$rowTitle, not available"
        isNext -> "$rowTitle, next to watch"
        isWatched -> "$rowTitle, watched"
        else -> rowTitle
    }
    val episodeSource = remember { MutableInteractionSource() }
    // Audit Q19 (Dec 2026): set when the still's CatalogImage reports a
    // definitive failure — the row then falls through to the poster
    // instead of sitting on the still's error slot. Keyed on the still
    // URL, so a new episode starts unfailed.
    var stillFailed by remember(episode.numberWithinSeason, episode.stillUrl, posterUrl) {
        mutableStateOf(false)
    }
    PressHaptics(episodeSource)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Input)
            .background(MaterialTheme.colorScheme.surface)
            .alpha(if (playable) 1f else 0.55f)
            .clickable(enabled = playable, onClick = onPlay, role = Role.Button, interactionSource = episodeSource)
            .pressScale(episodeSource)
            .semantics { contentDescription = description }
            .padding(start = RaddTokens.Space.Sm, top = RaddTokens.Space.Xxs, bottom = RaddTokens.Space.Xxs, end = RaddTokens.Space.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Box(
            modifier = Modifier
                .width(CardGeometry.EPISODE_STILL_WIDTH_DP.dp)
                .aspectRatio(CardGeometry.WIDE_ART_ASPECT),
            contentAlignment = Alignment.Center,
        ) {
            if (!episode.stillUrl.isNullOrBlank() && !stillFailed) {
                CatalogImage(
                    url = episode.stillUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    // Speed audit S-7 (Dec 2026): an 80 dp 16:9 still.
                    surface = ImageSurface.Still,
                    fallbackLabel = "E${episode.numberWithinSeason}",
                    // Screenshot pass 3 (30 Nov 2026): episode stills
                    // are focal art like the hero — an 8 s loading
                    // deadline, not 30 s, so a stalled still falls back
                    // to the "E1" tile while the viewer is still looking.
                    loadingDeadlineMs = 8_000L,
                    // Audit Q19 (Dec 2026): a non-blank still that fails
                    // to load used to strand the row on the error slot
                    // while the live poster was never tried — the chain
                    // branched on blankness, not on load outcome. When
                    // the still has definitively failed, fall through to
                    // the poster below instead.
                    onLoadFailed = { stillFailed = true },
                    imageLoader = imageLoader,
                    forceLoad = forceLoad,
                )
            } else if (!posterUrl.isNullOrBlank()) {
                // Audit Q9 (Dec 2026): no still — the work's poster art is
                // the episode thumb instead of the solid glyph tile. Same
                // 8 s deadline and the same "E1" fallback, so a dead poster
                // still lands on the tile.
                CatalogImage(
                    url = posterUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    // Speed audit S-7 (Dec 2026): the poster in the 80 dp
                    // 16:9 still slot, same size as the still it replaces.
                    surface = ImageSurface.Still,
                    fallbackLabel = "E${episode.numberWithinSeason}",
                    loadingDeadlineMs = 8_000L,
                    // Lane9: poster fallback anchors top — title/faces
                    // live at the top; centre crop cut both.
                    alignment = Alignment.TopCenter,
                    slotAspect = CardGeometry.WIDE_ART_ASPECT,
                    fitWideArt = false, // no blurred second copy
                    imageLoader = imageLoader,
                    forceLoad = forceLoad,
                )
            } else {
                ImageFallbackCard(
                    modifier = Modifier.fillMaxSize(),
                    label = "E${episode.numberWithinSeason}",
                )
            }
            if (isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(RaddTokens.Space.Xxs)
                        .size(RaddTokens.Space.Xl)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_action_check_filled),
                        contentDescription = null,
                        modifier = Modifier.size(RaddTokens.Icon.Micro),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            if (isNext) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(RaddTokens.Space.Xxs)
                        .clip(RaddTokens.Shape.Xs)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Next",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = RaddTokens.Space.Xxs, vertical = RaddTokens.Space.Micro),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rowTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
            )
            // Frame-audit T6: the second line is the stable
            // plain-words sub-line ([episodeSubLine]), never the raw
            // release title — the title field carries filenames and
            // codec jargon ("1080p WEB-DL · H264"), and it changed
            // between visits.
            episodeSubLine(episode)?.let { subLine ->
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            // Team2: runtime + air date, then real episode overview
            // (was DB/API 100%, app 0% shown). Absent = no line.
            episodeMetaLine(episode)?.let { meta ->
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            episode.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                Text(
                    text = overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Season quality switch (Dec 2026): the band this episode
        // will play, as a small chip — tap it to pick a different
        // one for this episode. "No copy" (passed as the label) is
        // plain text, not a button. Null means the caller provides
        // no quality info, and the row shows nothing here.
        if (qualityLabel != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RaddTokens.Shape.Chip)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .then(
                        if (onQualityClick != null && playable) {
                            Modifier.clickable(
                                onClick = onQualityClick,
                                role = Role.Button,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = qualityLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        // Design lock 25 Dec: no per-episode download icon.
        // The one Download action + download sheet own episode
        // download choice. onDownload/downloadEnabled stay in the
        // signature for existing callers/tests, unused here.
    }
}

/**
 * P1-8 (Nov 2026): the Details block — what the hero used to carry
 * as decoration, as information. Genres ride as wrapping chips (no
 * scroll, no fade: they are facts here, not a filter). Languages is
 * the old "Audio & Subtitles" line, renamed to match the screen it
 * opens, with its value beside it. Match % carries its own
 * disclosure: the % is an on-device estimate, and the row says how
 * it is computed instead of leaving the number unexplained. The
 * "Details" header itself lives with the caller, outside the
 * entrance — see the details item above.
 */
@OptIn(ExperimentalLayoutApi::class)
/**
 * Launch fix (13 Dec 2026): genre chips for the Details block. "Anime" /
 * "Animation" never ride as a genre chip: on a real anime the meta line
 * already says Anime (the chip only duplicates it), and on a live-action
 * title a scraped Anime genre is simply wrong — it painted an irrelevant
 * Anime tag on titles that are not anime at all. Pure, so a test pins it.
 */
internal fun detailGenreChips(genres: List<String>): List<String> {
    // Scraped tags (hollywood-eng, unofficial-dubbed, bengali…) are not genres.
    val junk = setOf("anime","animation","hollywood","bollywood","hollywood-eng","other-language","unofficial-dubbed","bengali","hindi","english","dual-audio","dubbed","subbed")
    val cleaned = genres.map { it.trim() }
        .filter { it.isNotEmpty() && it.lowercase() !in junk && ('-' !in it || it.lowercase() in setOf("sci-fi","film-noir","k-drama")) }
        .distinctBy { it.lowercase() }
        // 3714: one casing for every chip — the server mixes
        // "Action" with "fantasy"/"Sci-fi" on the same title
        // (Endgame), and the row read as two different systems.
        .map { genre ->
            when (genre.lowercase()) {
                "sci-fi" -> "Sci-Fi"
                "film-noir" -> "Film-Noir"
                "k-drama" -> "K-Drama"
                else -> genre.split(" ").joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { it.uppercase() }
                }
            }
        }
        .take(6)
    return cleaned.ifEmpty {
        if (genres.any { it.trim().equals("Animation", true) }) listOf("Animation") else emptyList()
    }
}

internal fun printSpokenLabel(print: RankedPrint, copyIndex: Int, copyTotal: Int): String =
    buildString {
        append(print.bestOptionLabel.orEmpty())
        if (print.detailLine.isNotBlank()) append(" · ").append(print.detailLine)
        if (copyTotal > 1) append(", version $copyIndex of $copyTotal")
    }

/**
 * One consolidated "Audio & Subtitles" line for the detail page, built
 * from the prints' own data: the audio languages across every print
 * (in first-seen order, de-duplicated), and the subtitle languages where
 * any print carries them. Null when neither exists — a title with no
 * language data shows no line at all, never an empty "Audio:" label.
 * Pure, so DetailAudioLineTest pins it.
 */
internal fun audioSubtitleLine(
    prints: List<RankedPrint>,
    /**
     * Audit Detail #4 (Nov 2026): the work's own languages, from its
     * language column. An audio language outside that set is a dubbed
     * track, and the row says so — otherwise the row contradicts the
     * header ("English" work, "Audio: Hindi"). Empty means the work's
     * languages are unknown, so nothing is marked.
     */
    originalLanguages: List<String> = emptyList(),
): String? {
    // The server's language lists carry the literal words "Unknown" and
    // "N/A" where a print's language was never recorded — a missing value,
    // not a language — so drop those the same way the detail meta line
    // already does, instead of printing "Audio: Unknown".
    // 3669: only prints the player can actually play may claim audio —
    // a dead/download-only Bengali print claimed Bengali in Detail while
    // the player had no such track.
    val playable = prints.filter { it.playableHere }.ifEmpty { prints }
    val audio = WireText.normalizedLanguages(playable.flatMap { it.languages })
        .map { it.replaceFirstChar { c -> c.uppercase() } }
    // 3505 honesty: burned-in subtitles are not a selectable track —
    // detail claimed "Subtitles: English" while the player honestly
    // said "No subtitles yet". Name burned-in as burned-in.
    val trackSubs = WireText.normalizedLanguages(
        playable.filter { it.subtitlesAvailable && !it.subtitlesHardcoded }
            .flatMap { it.subtitleLangs },
    ).map { it.replaceFirstChar { c -> c.uppercase() } }
    val burnedSubs = WireText.normalizedLanguages(
        playable.filter { it.subtitlesAvailable && it.subtitlesHardcoded }
            .flatMap { it.subtitleLangs },
    ).map { it.replaceFirstChar { c -> c.uppercase() } }
        .filter { it !in trackSubs }
    val subtitles = trackSubs + burnedSubs
    // Detail review (Nov 2026, P1): the first real surround layout
    // across the prints — "5.1" or "7.1" only, never "unknown". Prints
    // arrive best-first, so this is the best print's layout when it
    // has one.
    val layout = playable.firstNotNullOfOrNull { it.channelLayout }
    if (audio.isEmpty() && subtitles.isEmpty()) return null
    val originals = WireText.normalizedLanguages(originalLanguages).toSet()
    return buildString {
        WireText.detailDubSubLabel(audio, subtitles.isNotEmpty(), originals)
            ?.takeIf { it != "Subtitles available" }
            ?.let { append(it) }
        if (audio.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append("Audio: ").append(audio.joinToString(", ") { lang ->
                if (originals.isNotEmpty() && lang.lowercase() !in originals) "$lang (dubbed)" else lang
            })
            layout?.let { append(" · ").append(it) }
        }
        if (trackSubs.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append("Subtitles: ").append(trackSubs.joinToString(", "))
        }
        if (burnedSubs.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append("Subtitles: ").append(burnedSubs.joinToString(", "))
                .append(" (burned-in)")
        }
    }
}

/**
 * Poster candidates Detail may paint, best first, capped — the
 * PosterCard chain (poster, then backdrops) for the detail header:
 * usable, non-placeholder/logo, distinct. Pure.
 */
internal fun detailPosterCandidates(post: PostDetail): List<String> =
    (listOfNotNull(post.posterUrl?.trim()?.takeIf { it.isNotEmpty() }) +
        post.backdropList.map { it.trim() })
        .filter { isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it) }
        .distinct()
        .take(MAX_POSTER_CANDIDATES)

/**
 * Backdrops Detail may paint, in order: usable, non-placeholder/logo,
 * not the poster itself. Context: first-blank-check-only let an
 * "Unknown"/logo first backdrop strand the hero blank/wrong while a
 * real backdrop (or the poster header) sat behind it.
 * 3902 hero art plan below: backdrop first, poster beneath it, title always.
 */
internal data class DetailHeroArtPlan(
    val backdropUrl: String?,
    val posterUnderlayUrl: String?,
    val title: String,
)

internal fun detailHeroArtPlan(
    post: PostDetail,
    failedBackdrops: Set<String> = emptySet(),
): DetailHeroArtPlan {
    val backdrop = detailBackdropCandidates(post).firstOrNull { it !in failedBackdrops }
    val poster = detailPosterCandidates(post).firstOrNull { it != backdrop }
    return DetailHeroArtPlan(backdrop, poster, detailDisplayTitle(post))
}

internal fun detailBackdropCandidates(post: PostDetail): List<String> =
    post.backdropList.map { it.trim() }
        .filter {
            it.isNotEmpty() && it != post.posterUrl?.trim() &&
                isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it)
        }
        .distinct()

// ── Platform helpers ───────────────────────────────────────────────────────
internal fun openInExternalPlayer(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(com.raddstream.app.network.stripBearerParams(url)), "video/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Play with…"))
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.raddstream.app.network.stripBearerParams(url))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "No player or browser installed", Toast.LENGTH_SHORT).show()
        }
    }
}


/**
 * Small read-scope for the player state holder: the 200ms ticker
 * invalidates only this slot (the player itself), never Detail.
 */
@Composable
private fun DetailPlayerSlot(
    holder: androidx.compose.runtime.State<com.raddstream.app.player.PlayerUiState>,
    content: @Composable (com.raddstream.app.player.PlayerUiState, Boolean) -> Unit,
    expanded: Boolean,
) {
    content(holder.value, expanded)
}
