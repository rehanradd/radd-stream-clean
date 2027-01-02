package com.raddstream.app.ui.screens

import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.viewmodel.HomeFilter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import android.graphics.Bitmap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.runtime.rememberUpdatedState
import com.raddstream.app.brand.Brand
import com.raddstream.app.http.HeaderAwareHttpDataSourceFactory
import com.raddstream.app.http.MediaHeaderResolver
import com.raddstream.app.http.MediaHttpDataSource
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.player.RedirectorLoadErrorPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.WireText
import com.raddstream.app.player.MidPlayStallWatchdog
import com.raddstream.app.player.PlaybackErrorClass
import com.raddstream.app.player.PlaybackMediaItemFactory
import com.raddstream.app.player.voiceWithoutVideoFreeze
import com.raddstream.app.player.preloadLoadControl
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.PanelAdCard
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.components.ErrorState
import com.raddstream.app.ui.components.LiveTvLoadingSkeleton
import com.raddstream.app.ui.components.RaddChip
import com.raddstream.app.ui.components.PremiumLockSheet
import com.raddstream.app.ui.components.premiumViewerIsVip
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.PremiumLockSheetState
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.ScrollingChipRow
import com.raddstream.app.ui.components.LogoPlateTone
import com.raddstream.app.ui.components.channelMonogram
import com.raddstream.app.ui.components.liveLogoUrl
import com.raddstream.app.ui.components.logoPlateTone
import com.raddstream.app.ui.components.isKnownLanguage
import com.raddstream.app.ui.components.liveTvLogoPrefetchUrls
import com.raddstream.app.ui.components.prefetchPosterArt
import com.raddstream.app.ui.components.raddFilterChipColors
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.components.ShinyArt
import com.raddstream.app.ui.components.ShinyArtKind
import com.raddstream.app.ui.components.shinyJadeBackground
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.rememberArtworkAccent
import com.raddstream.app.viewmodel.LiveTvViewModel
import com.raddstream.app.viewmodel.formatCacheAge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Live TV tab: a category-first channel grid, in the same shape as the
 * catalog grids (category chips on top, a logo grid below, search inside the
 * tab). There is no EPG time-grid in v1 — no EPG data source is wired for
 * these channels, and a grid of invented times would be a lie. My List
 * are the channels-side kind: a star on the card, a "My List" chip at
 * the head of the row, and a tiny Room table keyed by the registry id —
 * not the posts system, because a channel is not a post and has no handle
 * to sync.
 *
 * A tap plays the channel through the EXISTING player, addressed by the
 * server's opaque `stream_id` handle — the same route a movie uses. No raw
 * URL and no host name is ever shown, stored or routed here. A channel the
 * server reports dead answers the player's own unavailable state; nothing
 * on this screen ever fakes a play.
 *
 * Stitch mockup (Nov 2026): the search field is the app's shared filled
 * pill, the chips are the shared jade-selected filter chips, and the cards
 * are 16dp. The mockup's invented channel names
 * and ALL-CAPS nav labels were never copied — the data is the server's,
 * and the nav stays title case.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTvScreen(
    onPlayChannel: (streamId: String, title: String) -> Unit,
    /** APK4634: channel preselected by a Home/Search tap — plays inline on arrival. */
    initialStreamId: String? = null,
    viewModel: LiveTvViewModel = hiltViewModel(),
    // Live TV is a bottom-bar tab route again (23 Dec 2026); the back
    // arrow only returns when entered from Home/Search
    // instead (see LiveTvContent). Null outside navigation (Paparazzi
    // previews, tests that do not wire back): no icon, so the goldens
    // do not move.
    onBackClick: (() -> Unit)? = null,
    onPremiumClick: () -> Unit = {},
    onHeaderTab: (HomeFilter) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    // Perf (Scope A): the channel load starts when this surface is
    // actually visible, not when Home/Search obtain the ViewModel.
    LaunchedEffect(viewModel) { viewModel.ensureLoaded() }
    val design = com.raddstream.app.ui.theme.LocalAppDesign.current
    // Inline Live TV (owner, 24 Dec 2026): tap a channel and it plays
    // in the horizontal player at the top, other channels stay below
    // for one-click switching; fullscreen opens the existing
    // landscape player unchanged.
    var inlineChannel by remember { mutableStateOf<LiveTvChannel?>(null) }
    var inlineUrl by remember { mutableStateOf<String?>(null) }
    var inlineMuted by remember { mutableStateOf(false) }
    val liveContext = androidx.compose.ui.platform.LocalContext.current
    val livePrefs = remember {
        liveContext.getSharedPreferences("live_tv", android.content.Context.MODE_PRIVATE)
    }
    // APK4673: a null resolve used to look exactly like "still
    // resolving", so the inline spinner ran forever with no error
    // and a dead Retry. Failure is its own state now.
    var inlineResolveFailed by remember { mutableStateOf(false) }
    var premiumSheet by remember { mutableStateOf<PremiumLockSheetState?>(null) }
    val premiumIsVip = premiumViewerIsVip()
    fun selectInline(channel: LiveTvChannel, muted: Boolean = false) {
        DiagnosticsBus.recordScreenAction("live", "inline-play", "muted=$muted")
        inlineMuted = muted
        livePrefs.edit().putString("last_stream_id", channel.streamId).apply()
        inlineChannel = channel
        inlineUrl = null
        inlineResolveFailed = false
        viewModel.warmChannel(channel)
        viewModel.stageLiveChannel(channel.streamId, channel.httpHeaders.orEmpty())
        viewModel.inlinePlayUrl(channel) { url ->
            if (inlineChannel?.id == channel.id) {
                inlineUrl = url?.takeIf { it.isNotBlank() }
                inlineResolveFailed = inlineUrl == null
                if (inlineResolveFailed) {
                    DiagnosticsBus.recordScreenAction("live", "inline-error", "reason=resolve-empty")
                }
            }
        }
    }
    fun openChannel(channel: LiveTvChannel) {
        DiagnosticsBus.recordScreenAction("live", "channel-tap", "dead=${channel.id in state.deadChannelIds}")
        val channelIndex = state.channels
            .distinctBy { "${it.id}|${it.streamId}" }
            .indexOfFirst { it.id == channel.id && it.streamId == channel.streamId }
        // Fallback/deep-link channel not in the list: index -1
        // must fail closed, never read as first/free channel.
        // Limit 0 means zero free channels (every index locks), the
        // same semantics as My List/downloads/episodes — never
        // "unlimited". The sheet then offers no free option at all
        // instead of a meaningless "First 0 channels".
        if ((channelIndex < 0 && PremiumLockPolicy.locksVisible(
                design.premiumEnabled, premiumIsVip, design.premiumForAll)) ||
            PremiumLockPolicy.liveChannelLocked(
                design.premiumEnabled, premiumIsVip, design.premiumForAll,
                channelIndex, design.premiumFreeLiveTvLimit)) {
            premiumSheet = PremiumLockSheetState.forLock(
                masterEnabled = design.premiumEnabled,
                isVip = premiumIsVip,
                premiumForAll = design.premiumForAll,
                locked = true,
                what = "This channel",
                freeOptions = if (design.premiumFreeLiveTvLimit > 0) {
                    listOf("First ${design.premiumFreeLiveTvLimit} channels")
                } else {
                    emptyList()
                })
            return
        }
        // Panel mirror: live-inline OFF = tap opens the player
        // directly (the old behaviour); ON = same-screen play.
        fun open(resolved: LiveTvChannel) {
            if (design.featureShown("live_inline")) {
                selectInline(resolved)
            } else {
                viewModel.stageLiveChannel(
                    resolved.streamId, resolved.httpHeaders.orEmpty())
                onPlayChannel(resolved.streamId, resolved.name)
            }
        }
        // NV-3: a dead-marked channel re-checks first; only a
        // server answer earns play (fallback channel too).
        if (channel.id in state.deadChannelIds) {
            viewModel.recheckDeadChannel(channel) { streamId, _ ->
                val resolved = state.channels.firstOrNull { it.streamId == streamId } ?: channel
                // Re-judge the RESOLVED channel: a recheck that
                // lands on a different (locked) channel must not
                // inherit the tapped channel's free verdict.
                val resolvedIndex = state.channels
                    .distinctBy { "${it.id}|${it.streamId}" }
                    .indexOfFirst { it.id == resolved.id && it.streamId == resolved.streamId }
                if ((resolvedIndex < 0 && PremiumLockPolicy.locksVisible(
                        design.premiumEnabled, premiumIsVip, design.premiumForAll)) ||
                    PremiumLockPolicy.liveChannelLocked(
                        design.premiumEnabled, premiumIsVip, design.premiumForAll,
                        resolvedIndex, design.premiumFreeLiveTvLimit)) {
                    premiumSheet = PremiumLockSheetState.forLock(
                        masterEnabled = design.premiumEnabled,
                        isVip = premiumIsVip,
                        premiumForAll = design.premiumForAll,
                        locked = true, what = "This channel",
                        freeOptions = if (design.premiumFreeLiveTvLimit > 0) {
                            listOf("First ${design.premiumFreeLiveTvLimit} channels")
                        } else emptyList())
                } else {
                    open(resolved)
                }
            }
        } else {
            open(channel)
        }
    }
    // APK4634: Home/Search tap arrives with a channel — start it inline
    // once, as soon as the list knows it. Keyed on the handle only, so
    // later list refreshes never restart or hijack the playing channel.
    var initialConsumed by remember { mutableStateOf<String?>(null) }
    // Owner: Live opens on the channel list with posters, nothing
    // auto-plays. Warm the first channel silently (resolve only)
    // so the first tap still starts clean and fast.
    var firstWarmConsumed by remember { mutableStateOf(false) }
    LaunchedEffect(state.channels) {
        if (firstWarmConsumed || inlineChannel != null) return@LaunchedEffect
        if (!initialStreamId.isNullOrBlank()) return@LaunchedEffect
        if (state.channels.isEmpty()) return@LaunchedEffect
        firstWarmConsumed = true
        // Tamasha inline exact: 16:9 player on tap only, NO
        // autostart and NO warm resolve before tap. Preview +
        // slider stay until the viewer taps a channel.
    }
    LaunchedEffect(
        initialStreamId, state.channels, premiumIsVip,
        design.premiumEnabled, design.premiumForAll,
        design.premiumFreeLiveTvLimit,
    ) {
        val wanted = initialStreamId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        // Re-judge when entitlement/design lands after arrival
        // (Home/Search tap before config): a lock sheet shown
        // under unknown facts retries once facts are known.
        if (initialConsumed == wanted && premiumSheet == null) return@LaunchedEffect
        val channel = state.channels.firstOrNull { it.streamId == wanted }
            ?: return@LaunchedEffect
        initialConsumed = wanted
        openChannel(channel)
    }
    premiumSheet?.let { sheetState ->
        PremiumLockSheet(
            state = sheetState,
            onDismiss = { premiumSheet = null },
            onOpenPremium = onPremiumClick,
        )
    }
    LiveTvContent(
        state = state,
        onRefresh = { DiagnosticsBus.recordScreenAction("live", "refresh"); viewModel.refresh() },
        onQueryChanged = viewModel::onQueryChanged,
        onCategorySelected = { DiagnosticsBus.recordScreenAction("live", "category", "hasCategory=${it != null}"); viewModel.onCategorySelected(it) },
        onFavouritesSelected = { DiagnosticsBus.recordScreenAction("live", "favourites", "on=$it"); viewModel.onFavouritesSelected(it) },
        onToggleFavorite = { channel -> DiagnosticsBus.recordScreenAction("live", "favourite-toggle"); viewModel.toggleFavorite(channel.id) },
        onChannelClick = { channel -> openChannel(channel) },
        inlineChannel = inlineChannel,
        inlineUrl = inlineUrl,
        inlineResolveFailed = inlineResolveFailed,
        // Retry re-enters through openChannel so the premium lock is
        // re-judged (entitlement may have lapsed since the first tap),
        // never straight back into the inline player.
        onInlineRetry = { DiagnosticsBus.recordScreenAction("live", "inline-retry"); inlineChannel?.let { openChannel(it) } },
        // Same inline player expands fullscreen; no second player.
        onFullscreenChannel = {},
        onBackClick = onBackClick,
        onPremiumClick = onPremiumClick,
        inlineMuted = inlineMuted,
        onToggleMute = { DiagnosticsBus.recordScreenAction("live", "mute-toggle", "muted=${!inlineMuted}"); inlineMuted = !inlineMuted },
        onDeadNoticeShown = { viewModel.clearDeadNotice() },
        onHeaderTab = onHeaderTab,
    )
}

/**
 * The Live TV body, split from the screen so tests can render it with a
 * fake state (the Home pattern: HomeScreen + HomeContent). No behaviour
 * change here — the ViewModel calls live in [LiveTvScreen]'s delegation
 * above, so this function is pure state in, taps out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveTvContent(
    state: LiveTvViewModel.UiState,
    onRefresh: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onCategorySelected: (String?) -> Unit,
    onFavouritesSelected: (Boolean) -> Unit,
    onToggleFavorite: (LiveTvChannel) -> Unit,
    onChannelClick: (LiveTvChannel) -> Unit,
    // Live TV is a bottom-bar tab route again (23 Dec 2026); the back
    // arrow only returns when entered from Home/Search. Null outside
    // navigation (Paparazzi previews, tests that do not wire back):
    // no icon, so the goldens do not move.
    onBackClick: (() -> Unit)? = null,
    /** NV-3 (Dec 2026): the dead re-check notice was shown — clear it once. */
    onDeadNoticeShown: () -> Unit = {},
    /** Inline-playing channel at the top; null = grid only. */
    inlineChannel: LiveTvChannel? = null,
    inlineUrl: String? = null,
    inlineResolveFailed: Boolean = false,
    onInlineRetry: () -> Unit = {},
    onFullscreenChannel: () -> Unit = {},
    onPremiumClick: () -> Unit = {},
    inlineMuted: Boolean = false,
    onToggleMute: () -> Unit = {},
    onHeaderTab: (HomeFilter) -> Unit = {},
) {
    var liveQueryEpoch by remember { mutableStateOf(0L) }
    var isListView by rememberSaveable { mutableStateOf(false) }

    // NV-3 (Dec 2026): the dead re-check's one-shot notice — shown once,
    // then cleared so it never replays on recomposition.
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.deadNotice) {
        val notice = state.deadNotice ?: return@LaunchedEffect
        snackbarHostState.showRaddSnackbar(notice)
        onDeadNoticeShown()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
        topBar = {
            // Fullscreen landscape: player only, no header/tabs.
            if (inlineChannel != null && androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE) return@Scaffold
            // Header stays while a channel plays inline: search/switch
            // from anywhere, same family on every main page.
            Column(
                Modifier.fillMaxWidth()
                    .headerDotBackground(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.background)
                    .statusBarsPadding(),
            ) {
                // Exact Home header family: R + smoke filter field +
                // crown. No extra reload button (owner, 26 Dec 2026:
                // it broke the header layout) — pull-to-refresh on
                // the channel list below does that job. No plain
                // Live TV TopAppBar, no language/subtitle options.
                HomeHeader(
                    onPremiumClick = onPremiumClick,
                    // One back only: the visible trailing arrow.
                    // Logo tap was a second, hidden back door.
                    searchContent = {
                        SearchField(
                            query = state.query,
                            queryEpoch = liveQueryEpoch,
                            onQueryChanged = onQueryChanged,
                            onSubmit = {},
                            label = "Filter channels",
                            modifier = Modifier.weight(1f),
                        )
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            onBackClick?.let { back ->
                                IconButton(onClick = back, modifier = Modifier.size(48.dp /* token-exempt: touch floor */)) {
                                    Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
                                }
                            }
                            Box(
                                modifier = Modifier.size(48.dp) // crown touch, family 48
                                    .clickable(onClick = onPremiumClick)
                                    .testTag("homePremiumCrown")
                                    .semantics { contentDescription = "Premium" },
                                contentAlignment = Alignment.Center,
                            ) { PremiumCrownGlyph() }
                        }
                    },
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                )
            }
        },
    ) { contentPadding ->
        when {
            state.isLoading && state.channels.isEmpty() -> LiveTvLoadingSkeleton(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
            )
            // Audit #13: a down server with a saved list still shows the
            // list (with a notice, below) — the error owns the screen only
            // when there is nothing at all to show.
            state.error != null && state.channels.isEmpty() -> ErrorState(
                title = "Live TV isn't available",
                message = state.error ?: "Couldn't load channels.",
                onRetry = { onRefresh() },
                modifier = Modifier.fillMaxSize().padding(contentPadding),
            )
            state.channels.isEmpty() -> EmptyState(
                title = "No live channels",
                message = "Channels appear here when live.",
                // Screenshot-fix D3 (2026-11-16): the empty tab photographed
                // as a bare black void — no message, no illustration. The
                // state gets a TV mark and a Retry, so an empty list reads
                // as a state, never as a broken screen.
                // Owner AI-asset order 24 Dec: shiny live broadcast orb
                // instead of the flat grey TV glyph.
                icon = {
                    ShinyArt(ShinyArtKind.Live, Modifier.size(RaddTokens.Component.ShinyArtLiveSize))
                },
                action = {
                    // Live TV review D6: the empty state's only way out
                    // sits on the 48dp floor with every other control.
                    Button(
                        shape = RaddTokens.Shape.Pill,
                        onClick = { onRefresh() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .shinyJadeBackground(RaddTokens.Shape.Pill),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) { Text("Retry") }
                },
                modifier = Modifier.fillMaxSize().padding(contentPadding),
            )
            // Pull-to-refresh replaces the removed header reload
            // button: pull the channel list down to reload. Error
            // and empty Retry buttons above stay for those states.
            else -> PullToRefreshBox(
                isRefreshing = state.isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize().padding(contentPadding),
            ) {
            Column(Modifier.fillMaxSize().imePadding()) {
                // Find next channel for smooth zapping
                val nextChannel = remember(inlineChannel, state.visibleChannels) {
                    if (inlineChannel == null || state.visibleChannels.isEmpty()) null
                    else {
                        val distinct = state.visibleChannels.distinctBy { "${it.id}|${it.streamId}" }
                        val currentIndex = distinct.indexOfFirst { it.id == inlineChannel.id }
                        if (currentIndex in distinct.indices) {
                            distinct[(currentIndex + 1) % distinct.size]
                        } else distinct.firstOrNull()
                    }
                }

                // Inline player first, channels below: switching is
                // one tap on any card under the playing channel.
                inlineChannel?.let { channel ->
                    LiveTvInlinePlayer(
                        channel = channel,
                        url = inlineUrl,
                        resolveFailed = inlineResolveFailed,
                        onRetry = onInlineRetry,
                        isFavorite = channel.id in state.favoriteChannelIds,
                        onFavoriteClick = { onToggleFavorite(channel) },
                        onFullscreen = onFullscreenChannel,
                        muted = inlineMuted,
                        onToggleMute = onToggleMute,
                        onNextChannel = nextChannel?.let { next -> { onChannelClick(next) } },
                    )
                }
                // Fullscreen landscape: player only. Siblings hide,
                // inline player call site stays put (same ExoPlayer).
                if (inlineChannel == null || androidx.compose.ui.platform.LocalConfiguration.current.orientation !=
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                // Audit #13/#14: the cached list says so, in plain words,
                // with one tap to retry — never a raw code, never a dead tab.
                if (state.error != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                    ) {
                        Text(
                            text = if (state.showingCached) {
                                // Live TV review D5: the notice says how
                                // old the saved list is — "Saved 3 hours
                                // ago" — instead of warning without
                                // informing. A cache written before the
                                // timestamp existed falls back to the
                                // wording it always had.
                                val age = state.cachedAtMillis?.let {
                                    formatCacheAge(it, System.currentTimeMillis())
                                }
                                if (age != null) {
                                    "Saved $age — may be outdated. ${state.error}"
                                } else {
                                    "Saved list — may be outdated. ${state.error}"
                                }
                            } else {
                                state.error ?: "Couldn't load channels."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        // Live TV review D6: the cached-notice Retry sits
                        // on the 48dp floor with every other control.
                        TextButton(
                            onClick = { onRefresh() },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Retry") }
                    }
                }
                // The search field is the app's shared filled pill (SearchScreen):
                // Live TV reuses it so the two search fields can never drift
                // apart. The prompt is a PLACEHOLDER only (audit #33) and the
                // accessible name rides on semantics. Live TV has no submit
                // action — the list filters as you type — so the search key
                // only dismisses the keyboard.
                // Design lane 25 Dec: duplicate rows removed once, count truthful.
                val visibleChannels = state.visibleChannels.distinctBy { "${it.id}|${it.streamId}" }
                // APK4740 Live filter flaw: search + categories were
                // hidden behind "See All", and tapping it cleared the
                // filter it was meant to reveal; a swipe could change
                // category with no visible selected chip. The filter
                // row is always visible now (compact, text minimum).
                // Slider only on the plain All list: in search/category/
                // My List it repeated the same channels above the grid.
                val showLiveSlider = inlineChannel == null &&
                    visibleChannels.isNotEmpty() && state.query.isBlank() &&
                    state.selectedCategory == null && !state.showFavoritesOnly
                val sliderIds = if (showLiveSlider) {
                    visibleChannels.take(8).map { "${it.id}|${it.streamId}" }.toSet()
                } else emptySet()
                val gridChannels = visibleChannels.filterNot {
                    "${it.id}|${it.streamId}" in sliderIds
                }
                if (showLiveSlider) {
                    LivePopularSlider(
                        channels = visibleChannels,
                        onClick = onChannelClick,
                        favoriteChannelIds = state.favoriteChannelIds,
                        onToggleFavorite = onToggleFavorite,
                    )
                }
                LiveTvCategoryRow(
                    categories = state.categories,
                    selectedCategory = state.selectedCategory,
                    onCategorySelected = onCategorySelected,
                    // E2 slice 1: the My List chip owns the grid while
                    // selected — only starred channels show, in starred order.
                    showFavoritesOnly = state.showFavoritesOnly,
                    onFavouritesSelected = onFavouritesSelected,
                    // A4-F2: the row owns the "All"-while-searching state —
                    // the query rides here as a removable pill, and "All"
                    // dims while it is up (see LiveTvCategoryRow).
                    query = state.query,
                    onQueryCleared = { liveQueryEpoch++; onQueryChanged("") },
                )
                // Live TV review D7: the biggest list in the app says how
                // big it is — "759 channels" unfiltered, "12 of 759
                // channels" once a filter cuts it. A4-F2: a section
                // subheading, not floating grey body text — the count is
                // the section's own header, so it reads at the same weight
                // as the category row above it.
                if (visibleChannels.isNotEmpty()) {
                    // Approved mockup (owner, 24 Dec 2026): "All Channels"
                    // left, jade "See All" right — See All clears every
                    // filter back to the full list.
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            liveTvHeadingText(
                                selectedCategory = state.selectedCategory,
                                showFavoritesOnly = state.showFavoritesOnly,
                                query = state.query,
                                visible = visibleChannels.size,
                                total = state.channels.distinctBy { "${it.id}|${it.streamId}" }.size,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                                .testTag("liveTv_channelCount")
                                .semantics { heading() },
                        )
                        // Clear only while a filter is actually on;
                        // unfiltered, the heading + count say it all.
                        if (state.selectedCategory != null || state.showFavoritesOnly ||
                            state.query.isNotBlank()
                        ) {
                            TextButton(
                                onClick = {
                                    liveQueryEpoch++; onQueryChanged("")
                                    onCategorySelected(null); onFavouritesSelected(false)
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(
                                    "Clear",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        // View mode toggle: Grid vs List
                        IconButton(
                            onClick = { isListView = !isListView },
                            modifier = Modifier.size(48.dp).testTag("liveTv_viewModeToggle"),
                        ) {
                            Icon(
                                painter = painterResource(if (isListView) R.drawable.ic_action_grid else R.drawable.ic_action_view_list),
                                contentDescription = if (isListView) "Switch to Grid View" else "Switch to List View",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                // MovieBox swipe tabs (owner, 24 Dec 2026): a left/right
                // swipe across the channel area moves one chip — My List,
                // All, then the categories in chip order — the same
                // gesture and 64px threshold Search's swipe tabs use.
                // Vertical grid scroll and card taps are untouched: the
                // detector only claims a horizontal drag past slop.
                val liveHaptics = LocalHapticFeedback.current
                var liveSwipeDragX by remember { mutableStateOf(0f) }
                val swipeTabs = com.raddstream.app.ui.theme
                    .LocalAppDesign.current.featureShown("swipe_tabs")
                Box(
                    // APK4757: weight, not fillMaxSize — inside the
                    // Column the grid must take only the space left
                    // under inline player/search/chips, never paint
                    // over them or under the bottom nav.
                    Modifier.weight(1f).fillMaxWidth().pointerInput(
                        state.categories, state.selectedCategory,
                        state.showFavoritesOnly, swipeTabs,
                    ) {
                        // Panel mirror: swipe OFF = tap-only chips.
                        if (!swipeTabs) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { liveSwipeDragX = 0f },
                            onDragEnd = {
                                val target = liveTvSwipeTarget(
                                    categories = state.categories,
                                    selectedCategory = state.selectedCategory,
                                    showFavoritesOnly = state.showFavoritesOnly,
                                    dragX = liveSwipeDragX,
                                )
                                val current = liveTvCurrentTab(
                                    state.selectedCategory, state.showFavoritesOnly,
                                )
                                if (target != current) {
                                    liveHaptics.performHapticFeedback(
                                        HapticFeedbackType.TextHandleMove,
                                    )
                                    if (target == LIVE_TV_FAVOURITES_TAB) {
                                        onFavouritesSelected(true)
                                    } else {
                                        onCategorySelected(target)
                                    }
                                }
                            },
                            onHorizontalDrag = { _, amount -> liveSwipeDragX += amount },
                        )
                    },
                ) {
                if (visibleChannels.isEmpty()) {
                    // E2 slice 1: "No favourites yet" is only the
                    // nothing-starred case — a starred list narrowed by a
                    // query that matches nothing is still "No channels
                    // match", with the search to clear.
                    val noFavouritesYet = state.showFavoritesOnly &&
                        state.favoriteChannelIds.isEmpty()
                    EmptyState(
                        title = if (noFavouritesYet) {
                            "No favourites yet"
                        } else {
                            "No channels match"
                        },
                        message = if (noFavouritesYet) {
                            "Star a channel to keep it here."
                        } else if (state.query.isNotBlank()) {
                            "No live match for \"${state.query}\"."
                        } else if (state.showFavoritesOnly) {
                            // Starred ids exist but none is in today's list —
                            // the registry dropped them, not the viewer.
                            "Starred channels aren't live now."
                        } else {
                            "Nothing live in this category."
                        },
                        // Live TV review D4: a dead end one tap away from
                        // the full list gets the tap — "Clear search" when
                        // a query is set, "Show all channels" when a
                        // category is set.
                        action = {
                            if (noFavouritesYet) {
                                Button(
                                    shape = RaddTokens.Shape.Pill,
                                    onClick = { onFavouritesSelected(false) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Show all channels") }
                            } else if (state.query.isNotBlank()) {
                                Button(
                                    shape = RaddTokens.Shape.Pill,
                                    onClick = { liveQueryEpoch++; onQueryChanged("") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Clear search") }
                            } else if (state.showFavoritesOnly) {
                                Button(
                                    shape = RaddTokens.Shape.Pill,
                                    onClick = { onFavouritesSelected(false) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Show all channels") }
                            } else if (state.selectedCategory != null) {
                                Button(
                                    shape = RaddTokens.Shape.Pill,
                                    onClick = { onCategorySelected(null) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Show all channels") }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LiveTvChannelGrid(
                        // Grid never repeats slider channels (duplicate fix).
                        channels = gridChannels,
                        selectedChannelId = inlineChannel?.id,
                        // E2 slice 1: the star state rides with the card,
                        // and the tap writes Room through the ViewModel.
                        favoriteChannelIds = state.favoriteChannelIds,
                        // NV-3 (Dec 2026): the learned-dead marks ride
                        // with the card too.
                        deadChannelIds = state.deadChannelIds,
                        onFavoriteClick = { channel -> onToggleFavorite(channel) },
                        onChannelClick = onChannelClick,
                        isListView = isListView,
                        premiumLockedKeys = run {
                            val design = com.raddstream.app.ui.theme.LocalAppDesign.current
                            val isVip = premiumViewerIsVip()
                            state.channels.distinctBy { "${it.id}|${it.streamId}" }
                                .mapIndexedNotNull { index, ch ->
                                    if (PremiumLockPolicy.liveChannelLocked(
                                            design.premiumEnabled, isVip,
                                            design.premiumForAll, index,
                                            design.premiumFreeLiveTvLimit)
                                    ) "${ch.id}|${ch.streamId}" else null
                                }.toSet()
                        },
                    )
                }
                }
                } // landscape siblings hidden
            }
            }
        }
    }
}

/** "759 channels" unfiltered, "12 of 759 channels" once a filter cuts the list. */
internal fun liveTvChannelCountText(visible: Int, total: Int, filtered: Boolean): String {
    val totalText = if (total == 1) "1 channel" else "$total channels"
    if (!filtered) return totalText
    return "${if (visible == 1) "1" else "$visible"} of $totalText"
}

/**
 * A4-F2: the channel count as the grid's section subheading — titleSmall,
 * semibold, on-surface — not floating grey body text. It carries the
 * heading role so a screen reader lands on it as the section's header.
 * Extracted so the style is pinned without the Hilt screen around it.
 */
@Composable
internal fun LiveTvChannelCountHeading(
    visible: Int,
    total: Int,
    filtered: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = liveTvChannelCountText(visible, total, filtered),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs)
            .testTag("liveTv_channelCount")
            .semantics { heading() },
    )
}

/**
 * The channel grid with its back-to-top affordance, extracted so the
 * scroll behaviour is unit-testable without the Hilt screen around it
 * (see LiveTvMockupTest). Live TV review D8: once the first row has
 * scrolled off, a "Back to top" button appears bottom-end; tapping it
 * animates back to the first row. The grid itself is lazy with stable
 * keys — 759 rows do not all compose — the button only shortens the
 * drag home.
 *
 * P2-9 (B-40): there is no end-of-results footer — the old A4-F5 footer
 * ("End of results · 1 of 759 channels") duplicated the count heading
 * above the grid, so it is gone and the list just ends. The way back to
 * the full list is the chip row (query pill ×, "All", My List
 * toggle), not a footer button.
 */
@Composable
internal fun LiveTvChannelGrid(
    channels: List<LiveTvChannel>,
    onChannelClick: (LiveTvChannel) -> Unit,
    modifier: Modifier = Modifier,
    /** Starred channel ids — a row draws its star filled when its id is in here. */
    favoriteChannelIds: Set<Int> = emptySet(),
    /** NV-3 (Dec 2026): learned-dead channel ids — a row marks itself unavailable. */
    deadChannelIds: Set<Int> = emptySet(),
    /** The star tap — never the row tap: starring must not play the channel. */
    onFavoriteClick: (LiveTvChannel) -> Unit = {},
    /** Approved mockup (owner, 24 Dec 2026): the playing channel's row is
     *  the jade-tinted selected row with equalizer + LIVE pill. */
    selectedChannelId: Int? = null,
    isListView: Boolean = false,
    /** Team13: "id|streamId" keys past the free limit — crown before tap, not only sheet after tap. */
    premiumLockedKeys: Set<String> = emptySet(),
) {
    val listState = rememberLazyGridState()
    val columnState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Video audit issue 10 (Nov 2026): warm the logos the moment the
    // channel list is known. The prefetch bypasses the proxy, like the
    // tile itself.
    val prefetchContext = LocalContext.current
    LaunchedEffect(channels) {
        val urls = liveTvLogoPrefetchUrls(channels)
        if (urls.isNotEmpty()) prefetchPosterArt(prefetchContext, urls, bypassResizeProxy = true, surface = ImageSurface.Still)
    }
    val showBackToTop by remember(isListView) {
        derivedStateOf {
            if (isListView) columnState.firstVisibleItemIndex > 10
            else listState.firstVisibleItemIndex > 10
        }
    }
    Box(modifier = modifier.fillMaxSize()) {
        val adDesign = com.raddstream.app.ui.theme.LocalAppDesign.current
        val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
        val screenGutter = maxOf(
            RaddTokens.Space.Md,
            ResponsiveLayout.gutterDp(LocalConfiguration.current.screenWidthDp).dp,
        )

        if (isListView) {
            LazyColumn(
                state = columnState,
                modifier = Modifier.fillMaxSize().testTag("liveTv_list"),
                contentPadding = PaddingValues(
                    top = RaddTokens.Space.Sm,
                    bottom = RaddTokens.Space.Xl,
                    start = screenGutter,
                    end = screenGutter,
                ),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
            ) {
                if (adDesign.adPlacementVisible(AdPlacements.LIVE_TV, adViewer)) {
                    item(key = "liveTvAd", contentType = "panel-ad") {
                        PanelAdCard(AdPlacements.LIVE_TV, adViewer)
                    }
                }
                items(channels.distinctBy { "${it.id}|${it.streamId}|${it.name}" }, key = { "${it.id}|${it.streamId}|${it.name}" }, contentType = { "channel" }) { channel ->
                    LiveTvChannelRow(
                        channel = channel,
                        onClick = { onChannelClick(channel) },
                        selected = channel.id == selectedChannelId,
                        isFavorite = channel.id in favoriteChannelIds,
                        isDead = channel.id in deadChannelIds,
                        isPremiumLocked = "${channel.id}|${channel.streamId}" in premiumLockedKeys,
                        onFavoriteClick = { onFavoriteClick(channel) },
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = com.raddstream.app.ui.components.LiveWideGridColumns,
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("liveTv_grid"),
                contentPadding = PaddingValues(
                    top = RaddTokens.Space.Sm,
                    bottom = RaddTokens.Space.Xl,
                    start = screenGutter,
                    end = screenGutter,
                ),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                if (adDesign.adPlacementVisible(AdPlacements.LIVE_TV, adViewer)) {
                    item(key = "liveTvAd", span = { GridItemSpan(maxLineSpan) }, contentType = "panel-ad") {
                        PanelAdCard(AdPlacements.LIVE_TV, adViewer)
                    }
                }
                gridItems(channels.distinctBy { "${it.id}|${it.streamId}|${it.name}" }, key = { "${it.id}|${it.streamId}|${it.name}" }, contentType = { "channel" }) { channel ->
                    LiveTvChannelCard(
                        channel = channel,
                        isSelected = channel.id == selectedChannelId,
                        isFavorite = channel.id in favoriteChannelIds,
                        isDead = channel.id in deadChannelIds,
                        isPremiumLocked = "${channel.id}|${channel.streamId}" in premiumLockedKeys,
                        onFavoriteClick = { onFavoriteClick(channel) },
                        onClick = { onChannelClick(channel) },
                    )
                }
            }
        }

        if (showBackToTop) {
            val reduceMotion = rememberReduceMotion()
            IconButton(
                onClick = { scope.launch {
                    if (isListView) {
                        if (reduceMotion) columnState.scrollToItem(0) else columnState.animateScrollToItem(0)
                    } else {
                        if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                    }
                } },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = RaddTokens.Space.Lg, bottom = 24.dp) // token-exempt: FAB seat above bottom nav
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .testTag("liveTv_backToTop")
                    .semantics { contentDescription = "Back to top" },
            ) {
                Icon(painterResource(R.drawable.ic_action_keyboard_arrow_up), contentDescription = "Keyboard arrow up")
            }
        }
    }
}

/**
 * The ONE channel logo plate (Limrun APK4761): every surface — Live
 * list row, Home rail, channel grid, Search channel row, inline
 * player — paints the logo through here, so a channel never reads as
 * a white box on one screen and a dark monogram on another. A real
 * logo paints on the plate tone its own artwork needs
 * ([logoPlateTone]: white ink stays visible on dark, dark ink on
 * light, an opaque logo keeps its own background); missing, broken
 * or still-loading art is the same dark branded monogram plate,
 * never blank white. [CatalogImage] owns the silent retry + disk
 * cache, and the prefetch warms this exact normalised URL.
 * [overlay] paints inside the plate (LIVE pill, Home name).
 */
@Composable
internal fun LiveTvLogoPlate(
    channel: LiveTvChannel,
    modifier: Modifier = Modifier,
    shape: Shape = RaddTokens.Shape.Input,
    onBitmap: ((Bitmap?) -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    var bitmap by remember(channel.id, channel.logoUrl) { mutableStateOf<Bitmap?>(null) }
    val tone = remember(bitmap) { bitmap?.let { logoPlateTone(it) } }
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (tone == LogoPlateTone.Light) Brush.verticalGradient(
                    listOf(Color.White, Color.White),
                ) else Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ),
            )
            .border(
                RaddTokens.Border.Hairline,
                if (tone == LogoPlateTone.Light) Color.Black.copy(alpha = 0.08f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CatalogImage(
            url = liveLogoUrl(channel.logoUrl),
            contentDescription = channel.name,
            surface = ImageSurface.Still,
            fallbackLabel = null, // monogram only; full name is beside the plate
            allowAnyHost = true,
            bypassResizeProxy = true,
            contentScale = ContentScale.Fit,
            fallbackLarge = true,
            monogram = channelMonogram(channel.name),
            loadingContent = {
                com.raddstream.app.ui.components.ImageFallbackCard(
                    label = null,
                    monogram = channelMonogram(channel.name),
                    large = true,
                    modifier = Modifier.fillMaxSize(),
                )
            },
            onBitmap = { bitmap = it; onBitmap?.invoke(it) },
            // Loaded art gets breathing room on its plate; the
            // monogram fallback fills the plate edge to edge, so a
            // missing logo is one consistent plate, not a card
            // floating inside a second box.
            modifier = Modifier.fillMaxSize()
                .then(if (bitmap != null) Modifier.padding(RaddTokens.Space.Xxs) else Modifier),
        )
        overlay()
    }
}

/** Jade LIVE pill (brand rule: jade, never the mockup's red). Dead = OFF. */
@Composable
internal fun LiveTvLivePill(isDead: Boolean = false) {
    Box(
        modifier = Modifier
            .then(
                if (isDead) Modifier.background(
                    MaterialTheme.colorScheme.surfaceVariant, RaddTokens.Shape.Pill,
                ) else Modifier.shinyJadeBackground(RaddTokens.Shape.Pill),
            )
            .padding(horizontal = RaddTokens.Component.LiveBadgePaddingHorizontal, vertical = RaddTokens.Component.LiveBadgePaddingVertical)
            .clearAndSetSemantics { },
    ) {
        Text(
            text = if (isDead) "OFF" else "● LIVE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.ExtraBold,
            color = if (isDead) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
    }
}

/** Mockup selected-row equalizer: three jade bars, paint only. */
@Composable
internal fun LiveTvEqualizer() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp), // token-exempt: equalizer geometry
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.clearAndSetSemantics { },
    ) {
        listOf(8.dp, 14.dp, 10.dp).forEach { barHeight -> // token-exempt: equalizer geometry
            Box(
                Modifier.width(3.dp).height(barHeight) // token-exempt: equalizer geometry
                    .clip(RaddTokens.Shape.Pill)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * Approved-mockup channel row (owner, 24 Dec 2026): logo plate, name,
 * "Category • Language", star (existing favourite door), chevron; the
 * playing row adds equalizer + LIVE pill on a jade tint
 * with a left jade bar. One spoken sentence per row, as the card had.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveTvChannelRow(
    channel: LiveTvChannel,
    onClick: () -> Unit,
    selected: Boolean = false,
    isFavorite: Boolean = false,
    isDead: Boolean = false,
    isPremiumLocked: Boolean = false,
    onFavoriteClick: () -> Unit = {},
) {
    val metaLine = channelMetaLine(channel)
    val a11y = listOfNotNull(
        "${channel.name}, ${if (isDead) "unavailable" else "live"}",
        "Premium".takeIf { isPremiumLocked },
        "starred".takeIf { isFavorite },
        "now playing".takeIf { selected },
        metaLine.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth()
            .alpha(if (isDead) 0.6f else 1f)
            .clip(RaddTokens.Shape.Card)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else Color.Transparent,
            )
            .border(
                RaddTokens.Border.Hairline,
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else Color.Transparent,
                RaddTokens.Shape.Card,
            )
            .semantics { contentDescription = a11y }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
                onLongClick = onFavoriteClick,
            )
            .padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        // Bar space is always reserved (transparent when unselected)
        // so every row's logo starts at the same x, as the mockup draws.
        Box(
            Modifier.width(3.dp).height(36.dp) // token-exempt: selected bar geometry
                .clip(RaddTokens.Shape.Pill)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else Color.Transparent,
                )
                .clearAndSetSemantics { },
        )
        LiveTvLogoPlate(channel, Modifier.size(width = 52.dp, height = 36.dp)) // token-exempt: mockup logo plate
        Column(Modifier.weight(1f)) {
            Text(
                text = if (isPremiumLocked) "\u265B " + channel.name else channel.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                // UI Lane C: long channel names get a second line
                // instead of truncating to a stub in the list row.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics { },
            )
            val sub = when {
                isDead -> stringResource(R.string.live_tv_channel_unavailable)
                selected -> listOf(categoryLabel(channel.category), "Live Now")
                    .filter { it.isNotBlank() }.joinToString(" • ")
                else -> channelShortMetaLine(channel).replace(" · ", " • ")
            }
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("liveTv_channelMeta"),
                )
            }
        }
        IconButton(
            onClick = onFavoriteClick,
            modifier = Modifier.size(48.dp)
                .testTag("liveTv_favorite_${channel.id}")
                .semantics { contentDescription = if (isFavorite) "Unstar ${channel.name}" else "Star ${channel.name}" },
        ) {
            Icon(
                painter = painterResource(if (isFavorite) R.drawable.ic_action_star_filled else R.drawable.ic_action_star),
                contentDescription = null,
                tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(RaddTokens.Icon.Sm),
            )
        }
        // One LIVE badge only, beside the name area — never over the logo.
        if (selected) LiveTvLivePill(isDead)
    }
}

/**
 * The category chips, extracted so their order and selected state are
 * unit-testable (see LiveTvMockupTest): "My List" first, then "All",
 * then the server's categories in the order they arrived. The row scrolls
 * when the list is long — the mockup's five chips happen to fit, but the
 * registry can hold more, and a clipped chip is worse than a scrollable
 * row. The selected chip is the shared jade fill ([raddFilterChipColors]);
 * the unselected chips keep the default thin border, as the mockup draws
 * them. The row shares the [ScrollingChipRow] right-edge fade so the last
 * chip fades out instead of hard-clipping mid-word.
 *
 * A4-F2: while a text search is active the query is the filter, not "All"
 * — "All" loses its selected fill and dims to half alpha, and the query
 * itself rides first as a removable jade pill ("Discover Pakistan ×").
 * Tapping the pill clears the query; tapping "All" still clears only the
 * category, exactly as before.
 *
 * E2 slice 1: "My List" is its own view, not a category — it sits at
 * the head of the row, and while it is selected "All" and the categories
 * lose their fill (a category tap leaves the favourites view, see
 * [LiveTvViewModel.onCategorySelected]).
 */
@Composable
internal fun LiveTvCategoryRow(
    categories: List<String>,
    selectedCategory: String?,
    onCategorySelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
    onQueryCleared: () -> Unit = {},
    showFavoritesOnly: Boolean = false,
    onFavouritesSelected: (Boolean) -> Unit = {},
) {
    val searchActive = query.isNotBlank()
    // A4-F3: rides ScrollingChipRow now — the fade and the row are the
    // shared component, not a hand-rolled copy. The row is full-width
    // with the default horizontal-Gutter content padding, so the first
    // chip still starts 16dp in (the same start the old outer padding
    // gave it) — but the clip and the fade now sit at the screen edge.
    // Re-rate 10 residual defect: the old outer horizontal padding
    // clipped the row 16dp early, so the next chip's glyph landed
    // exactly on the clip edge and only its container showed through
    // the fade (+4, invisible to the eye). With the clip at the edge
    // the glyph peeks through like Home's KPOP (+13). RowEndFade
    // itself is untouched — the 92% cap and the pinned 48dp stay.
    ScrollingChipRow(
        modifier = modifier.padding(vertical = RaddTokens.Space.Xs),
        fadeHeight = 48.dp, // chip touch row is 48; fade matches (Search family)
    ) {
        if (searchActive) {
            item {
                RaddChip(
                    colors = raddFilterChipColors(),
                    selected = true,
                    onClick = onQueryCleared,
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
                        ) {
                            Text(
                                text = query.trim(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                painterResource(R.drawable.ic_action_close),
                                contentDescription = "Close",
                                modifier = Modifier.size(RaddTokens.Icon.Sm),
                            )
                        }
                    },
                    // P2-chip2027: no selected check here — this chip is a
                    // clear action wearing the selected fill, not a filter
                    // selection; a check beside its × would fight it.
                    showSelectedCheck = false,
                    // The chip itself is 48dp tall, like "All" below.
                    modifier = Modifier
                        // Launch fix (13 Dec 2026): a long search query
                        // pill pushed over the neighbouring chips.
                        .widthIn(max = RaddTokens.Component.LiveQueryPillMaxWidth)
                        .testTag("liveTv_queryPill")
                        .semantics { contentDescription = "Clear search for ${query.trim()}" },
                )
            }
        }
        item {
            RaddChip(
                colors = raddFilterChipColors(),
                selected = showFavoritesOnly,
                onClick = { onFavouritesSelected(!showFavoritesOnly) },
                label = { Text("My List", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                // Live TV review (Nov 2026): the chip itself is 48dp
                // tall, like "All" below.
                modifier = Modifier.testTag("liveTv_chip_favourites"),
            )
        }
        item {
            RaddChip(
                colors = raddFilterChipColors(),
                selected = selectedCategory == null && !searchActive && !showFavoritesOnly,
                onClick = { onCategorySelected(null) },
                label = { Text("All", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                // Live TV review (Nov 2026): the chip itself is 48dp
                // tall, not just its touch target — the 32dp visible
                // chip read as shallow next to the search pill, and
                // Home's filter row is 48dp. A4-F2: half alpha while
                // a text search is active, so the jade fill never
                // claims a filter the query already owns.
                modifier = Modifier
                    .alpha(if (searchActive) 0.5f else 1f)
                    .testTag("liveTv_chip_all"),
            )
        }
        // Batch 0.1 crash guard: stable key (order fn already dedupes).
        items(
            liveTvCategoryOrder(categories).distinctBy { it.lowercase() },
            key = { "live-cat-" + it.lowercase() },
        ) { category ->
            RaddChip(
                colors = raddFilterChipColors(),
                selected = selectedCategory == category,
                onClick = { onCategorySelected(category) },
                label = {
                    Text(
                        categoryLabel(category),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp), // token-exempt: Live category chip cap
                    )
                },
                // Live TV review (Nov 2026): same 48dp visible height
                // as the "All" chip above.
                modifier = Modifier.testTag("liveTv_chip_$category"),
            )
        }
    }
}

/** User-first category order; unknown categories keep server order after.
 *  APK4740: trim + case-dedupe so "News"/"news " never paint two chips. */
internal fun liveTvCategoryOrder(categories: List<String>): List<String> {
    val rank = listOf("news","sports","entertainment","movies","kids","music","religious","education","travel")
    return categories.map { it.trim() }.filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .sortedBy { rank.indexOf(it.lowercase()).let { i -> if (i < 0) rank.size else i } }
}

/** APK4740: heading names the active filter + honest count, never a
 *  blanket "All Channels" over a filtered list. Pure. */
internal fun liveTvHeadingText(
    selectedCategory: String?,
    showFavoritesOnly: Boolean,
    query: String,
    visible: Int,
    total: Int,
): String {
    val base = when {
        showFavoritesOnly -> "My List"
        selectedCategory != null -> categoryLabel(selectedCategory)
        query.isNotBlank() -> "Results"
        else -> "All Channels"
    }
    val filtered = showFavoritesOnly || selectedCategory != null || query.isNotBlank()
    return "$base · ${liveTvChannelCountText(visible, total, filtered)}"
}

/** Swipe-tab key for the My List view — not a server category id. */
internal const val LIVE_TV_FAVOURITES_TAB = "__favourites__"

/** The chip row as swipe tabs: My List, All (null), then categories in chip order. */
internal fun liveTvSwipeTabs(categories: List<String>): List<String?> =
    listOf(LIVE_TV_FAVOURITES_TAB, null) + liveTvCategoryOrder(categories)

/** The tab key the grid is on now: My List, All (null), or the category. */
internal fun liveTvCurrentTab(selectedCategory: String?, showFavoritesOnly: Boolean): String? =
    if (showFavoritesOnly) LIVE_TV_FAVOURITES_TAB else selectedCategory

/**
 * Swipe tabs (owner, 24 Dec 2026): left swipe moves one chip right,
 * right swipe one chip left, clamped at both ends — the Search swipe
 * tabs' 64px threshold, pure for tests. A short drag returns the
 * current tab, so the caller can tell "no move" from "moved to All".
 */
internal fun liveTvSwipeTarget(
    categories: List<String>,
    selectedCategory: String?,
    showFavoritesOnly: Boolean,
    dragX: Float,
): String? {
    val tabs = liveTvSwipeTabs(categories)
    val current = liveTvCurrentTab(selectedCategory, showFavoritesOnly)
    val idx = tabs.indexOf(current).coerceAtLeast(0)
    val next = when {
        dragX < -64f -> (idx + 1).coerceAtMost(tabs.lastIndex)
        dragX > 64f -> (idx - 1).coerceAtLeast(0)
        else -> idx
    }
    return tabs[next]
}

/** The server's category id ("live_sports") as a chip label ("Live Sports"). */
internal fun categoryLabel(category: String): String =
    category.trim().replace('_', ' ').replace('-', ' ')
        .split(Regex("\\s+")).filter { it.isNotEmpty() }
        .joinToString(" ") { word ->
            // Keep short all-caps ids (HD, TV) as written.
            if (word.length <= 3 && word.all { it.isUpperCase() }) word
            else word.lowercase().replaceFirstChar { it.uppercase() }
        }

/**
 * The server's country code as a readable name. The registry writes ISO
 * codes ("PK", "IN") and "INTL" for the international set — two-letter
 * codes on a card are alphabet soup, and a viewer should not need a
 * geography lesson to know which country's channel this is. Unknown codes
 * pass through untouched, never guessed at — except the literal words
 * "Unknown" / "N/A", which mean the country was never recorded: those
 * return null so the meta line drops the segment instead of printing
 * "· Unknown" on the card.
 */
internal fun countryLabel(code: String?): String? {
    if (code.isNullOrBlank()) return null
    if (WireText.isPlaceholder(code)) return null
    return when (code.trim().uppercase()) {
        "PK" -> "Pakistan"
        "IN" -> "India"
        "INTL" -> "International"
        "US" -> "USA"
        "GB", "UK" -> "UK"
        "AE" -> "UAE"
        "SA" -> "Saudi Arabia"
        "BD" -> "Bangladesh"
        "LK" -> "Sri Lanka"
        "NP" -> "Nepal"
        "AF" -> "Afghanistan"
        "TR" -> "Turkey"
        "IR" -> "Iran"
        "EG" -> "Egypt"
        else -> code.trim()
    }
}

/**
 * The server's language code as a readable name. The registry writes ISO
 * 639 codes ("ur", "hi") and sometimes the full word ("urdu") — two-letter
 * codes on a card are alphabet soup, and a viewer should not need a
 * language lesson to know which language a channel speaks. Mirrors
 * [countryLabel]: known codes map to names, unknown codes pass through
 * untouched, never guessed at.
 */
internal fun languageLabel(code: String?): String? {
    if (code.isNullOrBlank()) return null
    return when (code.trim().lowercase()) {
        "ur", "urdu" -> "Urdu"
        "hi", "hindi" -> "Hindi"
        "en", "english" -> "English"
        "pa", "punjabi" -> "Punjabi"
        "ta", "tamil" -> "Tamil"
        "te", "telugu" -> "Telugu"
        "bn", "bengali", "bangla" -> "Bengali"
        "ml", "malayalam" -> "Malayalam"
        "kn", "kannada" -> "Kannada"
        "mr", "marathi" -> "Marathi"
        "gu", "gujarati" -> "Gujarati"
        "as", "assamese" -> "Assamese"
        "or", "odia", "oriya" -> "Odia"
        "ar", "arabic" -> "Arabic"
        "zh", "chinese", "mandarin" -> "Chinese"
        "ne", "nepali" -> "Nepali"
        "it", "italian" -> "Italian"
        "pt", "portuguese" -> "Portuguese"
        "ru", "russian" -> "Russian"
        "es", "spanish" -> "Spanish"
        "fr", "french" -> "French"
        "tl", "tagalog" -> "Tagalog"
        "sd", "sindhi" -> "Sindhi"
        else -> code.trim()
    }
}

/**
 * Video-audit #36 (Nov 2026): the tile's ONE displayed meta line — category
 * + language only ("News · Urdu"). The full triple (category · country ·
 * language) is what [channelMetaLine] builds for the card's spoken
 * sentence, but on the tile it wrapped to 2–3 lines and the language — the
 * segment that tells two same-name channels apart — was the part that
 * vanished under the ellipsis. The tile shows the short line; the spoken
 * sentence keeps the full one. Pure, so the shapes are pinned in a unit test.
 *
 * A language that names the country ("pakistan" in the language field)
 * adds nothing the triple does not already say — the triple drops it by
 * dedup against the country, and the short line drops it the same way,
 * so the tile never reads "News · pakistan".
 */
internal fun channelShortMetaLine(channel: LiveTvChannel): String =
    categoryLabel(channel.category)

internal fun channelMetaLine(channel: LiveTvChannel): String =
    listOfNotNull(categoryLabel(channel.category).takeIf { it.isNotBlank() }, countryLabel(channel.country)).distinctBy { it.lowercase() }.joinToString(" · ")

/**
 * Audit 3-14/3-19 (Dec 2026): the share of the logo plate the logo may
 * fill. 60% (was 50%): small wordmarks were drowning in the tall 16:9
 * plate. See the comment at the use site for the clearance math — the
 * zone stays bottom-anchored so the logo's top edge clears the LIVE
 * badge, and the plate stays 16:9.
 */
internal const val LiveTvLogoSafeZone: Float = 0.6f

/** Owner (13 Dec): home-rail logo glow strength — 20%, decrease if too much. */
internal const val LIVE_TV_GLOW_ALPHA: Float = 0.20f

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveTvChannelCard(
    channel: LiveTvChannel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** True when this channel is starred — the star draws filled. */
    isFavorite: Boolean = false,
    /**
     * NV-3 (Dec 2026): true when this device has learned the channel is
     * dead — the card dims and wears "Unavailable" instead of "LIVE", so
     * the viewer knows before tapping. The tap itself still fires
     * [onClick]: the screen re-checks a dead channel with the cheap
     * metadata call instead of opening the player.
     */
    isDead: Boolean = false,
    /** The star tap — a nested click, so starring never plays the channel. */
    onFavoriteClick: () -> Unit = {},
    /** Home rail (13 Dec, owner+Gemini): big logo + name up to 2 lines, no star/meta. */
    homeRail: Boolean = false,
    isSelected: Boolean = false,
    /** Team13: past free LiveTV limit — crown badge, tap still opens Premium sheet. */
    isPremiumLocked: Boolean = false,
) {
    val metaLine = channelMetaLine(channel)
    // Robo run 2: every card announced its name three times (logo description,
    // name text, and the "LIVE" badge on every card) — the same words on all
    // ~18 channels. One sentence per card; the logo, badge and texts are paint.
    // E2 slice 1: a starred card says so in its sentence, so a screen-reader
    // viewer hears the star without hunting for it.
    // NV-3: a dead card says "unavailable" in its sentence, not "live".
    val a11y = listOfNotNull(
        "${channel.name}, ${if (isDead) "unavailable" else "live"}",
        "Premium".takeIf { isPremiumLocked },
        "starred".takeIf { isFavorite },
        metaLine.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    val cardShape = if (homeRail) RaddTokens.Shape.Thumb else RaddTokens.Shape.Card
    Card(
        shape = cardShape, // channel card family, exact radii kept
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = RaddTokens.Elevation.None),
        modifier = modifier
            // 92dp: 54dp plate + gap + two 13dp name lines, so a
            // long channel name reads whole on the Home rail too.
            .then(if (homeRail) Modifier.size(width = 108.dp, height = 92.dp) else Modifier) // token-exempt: Home Live card fits logo + 2-line name
            .alpha(if (isDead) 0.6f else 1f)
            .shadow(
                elevation = if (homeRail) RaddTokens.Elevation.None else RaddTokens.Elevation.Raised,
                shape = cardShape,
                ambientColor = Color.Black,
                spotColor = Color.Black,
            )
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ),
                cardShape,
            )
            .border(
                if (isSelected) 1.5.dp else RaddTokens.Border.Hairline,
                when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    isDead -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                },
                cardShape,
            )
            .semantics {
                contentDescription = a11y
                if (homeRail) {
                    customActions = listOf(
                        CustomAccessibilityAction(
                            if (isFavorite) "Unstar ${channel.name}" else "Star ${channel.name}",
                        ) { onFavoriteClick(); true },
                    )
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
                // Home rail: no star (owner) — long-press favourites.
                onLongClick = if (homeRail) onFavoriteClick else null,
            ),
    ) {
        if (homeRail) {
            // Owner (13 Dec): soft logo-colour glow — Madani green,
            // Dunya blue — sampled from the loaded logo itself, kept at
            // 20% so it reads as a backdrop wash, never a colour block.
            // No bitmap yet = no glow (the neutral plate), so a slow
            // logo never flashes brand green. Decrease
            // LIVE_TV_GLOW_ALPHA if it ever reads too strong on device.
            var logoBitmap by remember(channel.id, channel.logoUrl) { mutableStateOf<Bitmap?>(null) }
            val logoAccent = rememberArtworkAccent(logoBitmap)
            val glow = if (logoBitmap != null) logoAccent else Color.Transparent
            Column(
                modifier = Modifier.fillMaxSize().padding(bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LiveTvLogoPlate(
                    channel = channel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .shadow(
                            elevation = RaddTokens.Elevation.Glow,
                            shape = RaddTokens.Shape.Thumb,
                            ambientColor = glow.copy(alpha = LIVE_TV_GLOW_ALPHA),
                            spotColor = glow.copy(alpha = LIVE_TV_GLOW_ALPHA),
                        ),
                    shape = RaddTokens.Shape.Thumb,
                    onBitmap = { logoBitmap = it },
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.TopStart)
                            .padding(4.dp) // token-exempt: LIVE pill inset
                            .clip(RaddTokens.Shape.Pill)
                            .background(
                                if (isDead) MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f)
                                else MaterialTheme.colorScheme.error,
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp) // token-exempt: LIVE pill
                            .clearAndSetSemantics { },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box(
                            Modifier.size(5.dp) // token-exempt: LIVE dot
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(if (isDead) MaterialTheme.colorScheme.onSurfaceVariant else Color.White),
                        )
                        Text(
                            text = if (isDead) "OFF" else if (isPremiumLocked) "\u265B LIVE" else "LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = com.raddstream.app.ui.theme.brandSp(9), lineHeight = com.raddstream.app.ui.theme.brandSp(11)),
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDead) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = com.raddstream.app.ui.theme.brandSp(11), lineHeight = com.raddstream.app.ui.theme.brandSp(13)),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    minLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .testTag("liveChannelNameInsidePlate")
                        .clearAndSetSemantics { },
                )
            }
            return@Card
        }
        // APK4761: the shared logo plate, same as every other
        // surface — no white-flip copy of its own.
        Column(
            modifier = Modifier.fillMaxWidth().padding(RaddTokens.Space.Sm),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // UI Lane C compact plate: capped at 64dp tall instead
            // of the 16:9 aspect height (~81dp on a phone grid
            // cell), which was mostly empty white plate around a
            // small logo. The logo still Fits inside, uncropped.
            LiveTvLogoPlate(
                channel = channel,
                modifier = Modifier
                    .fillMaxWidth().heightIn(max = 64.dp).aspectRatio(CardGeometry.LIVE_WIDE_ASPECT),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (isPremiumLocked) "\u265B " + channel.name else channel.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        // UI Lane C: two readable lines, no stub
                        // truncation; minLines stays 1 so a short
                        // name leaves no reserved empty line.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(6.dp) // token-exempt: LIVE dot
                                .background(
                                    if (isDead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    CircleShape,
                                ),
                        )
                        Text(
                            text = when {
                                isDead -> stringResource(R.string.live_tv_channel_unavailable)
                                isSelected -> listOf(categoryLabel(channel.category), "Live Now").filter { it.isNotBlank() }.joinToString(" • ")
                                else -> channelShortMetaLine(channel)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = RaddTokens.Space.Xs).testTag("liveTv_channelMeta"),
                        )
                    }
                }
                IconButton(
                    onClick = onFavoriteClick,
                    modifier = Modifier.size(48.dp)
                        .testTag("liveTv_favorite_${channel.id}")
                        .semantics { contentDescription = if (isFavorite) "Unstar ${channel.name}" else "Star ${channel.name}" },
                ) {
                    Icon(
                        painter = painterResource(if (isFavorite) R.drawable.ic_action_star_filled else R.drawable.ic_action_star),
                        contentDescription = null,
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(RaddTokens.Icon.Sm),
                    )
                }
            }
        }
    }
}

/**
 * Horizontal inline Live TV player (owner, 24 Dec 2026): 16:9 video
 * at the top of the Live TV screen, channel metadata under it, the
 * channel grid below for one-click switching. Only the Fullscreen
 * button/pill opens the existing landscape player (APK4634: tapping
 * the video itself used to jump fullscreen) — its logic is untouched.
 * Same transport/headers stack as the main player
 * (MediaHttpDataSource + header-aware factory), HLS declared up
 * front, our own redirector address only. One player is reused
 * across channel switches with the fast-start load control
 * (500 ms to first frame, not the 2.5 s default), and a loading
 * overlay covers every black-buffering moment until frames land.
 * Aspect is FIT: a 4:3 SD channel (Grace) pillarboxes truthfully
 * inside the 16:9 frame, never stretched.
 */

/**
 * APK4634 pin, first-frame truth: the loading overlay shows
 * until a frame has actually RENDERED
 * (`onRenderedFirstFrame`), never on error. STATE_READY alone
 * must not clear it — a channel can sit READY on a black
 * picture (audio advancing, video stuck) and the old
 * READY-clears-loader rule hid that behind no spinner and no
 * timeout. After the first frame, a rebuffer (BUFFERING/IDLE)
 * spins over the picture again. The one READY exception is a
 * known audio-only channel (no video group): no frame will
 * ever render, so the caller marks the flag on READY there —
 * see [liveInlineKnownAudioOnly]. Pure.
 */
internal fun liveInlineShowsLoading(
    hasUrl: Boolean,
    playbackState: Int,
    hasError: Boolean,
    firstFrameRendered: Boolean,
): Boolean = !hasError && (
    !hasUrl ||
        playbackState == Player.STATE_BUFFERING ||
        playbackState == Player.STATE_IDLE ||
        (!firstFrameRendered && playbackState == Player.STATE_READY)
    )

/**
 * Known audio-only, honestly — the main player's rule
 * ([com.raddstream.app.player.StartDeadline.knownAudioOnly]):
 * tracks are known and there is no video group at all. A
 * video group with no selected track is unsupported/failed
 * video, never audio-only; an empty track list proves
 * nothing. Only then may STATE_READY stand in for a rendered
 * frame. Pure.
 */
internal fun liveInlineKnownAudioOnly(
    trackGroupCount: Int,
    hasVideoGroup: Boolean,
): Boolean = com.raddstream.app.player.StartDeadline.knownAudioOnly(
    trackGroupCount = trackGroupCount,
    hasVideoGroup = hasVideoGroup,
    videoDisabledByUser = false,
)

/**
 * APK4673: inline loading is bounded. A channel that has not
 * RENDERED its first frame inside this window stops spinning
 * and shows Retry (channels below stay one tap away) instead
 * of loading forever — a tapped channel included. READY
 * without a rendered frame does not disarm this clock.
 */
internal const val LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS: Long = 7_000L

internal fun liveInlineLoadTimedOut(
    elapsedMs: Long,
    firstFrameRendered: Boolean,
    hasError: Boolean,
): Boolean = !firstFrameRendered && !hasError &&
    elapsedMs >= LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS

/** What the inline player does when a mid-play stall is proven. */
internal enum class LiveInlineStallAction { NONE, RELOAD, ERROR }

/** Stall checks ride a 1 s tick; thresholds are the main player's. */
internal const val LIVE_INLINE_STALL_TICK_MS: Long = 1_000L

/**
 * Mid-play stall exit for the inline Live TV player. The
 * first-frame timeout above only bounds the start: a channel that
 * rendered once and then froze — playhead stuck behind the
 * rebuffer spinner, or voice playing over a frozen frame — spun
 * forever with no error and no Retry. This reuses the main
 * player's stall policy ([MidPlayStallWatchdog]: no playhead
 * advance for its timeout while playing/buffering, plus
 * [voiceWithoutVideoFreeze] when video is expected) with a live
 * exit: the first proven stall reloads the same channel once
 * (a live manifest reload is the usual recovery), a second stall
 * without a sustained healthy stretch between them is the honest
 * error + Retry the start timeout already shows. Paused time
 * never spends the budget, audio-only channels never voice-freeze,
 * and nothing fires before the first frame or over an error.
 * Pure: the caller feeds the clock and player truth each tick.
 */
internal class LiveInlineStallPolicy {
    private val watchdog = MidPlayStallWatchdog()
    private var reloadUsed: Boolean = false
    private var healthySinceMs: Long = -1L
    private var lastPositionMs: Long = -1L

    /** New channel or a viewer Retry: a fresh stall episode. */
    fun reset() {
        watchdog.resetSession()
        reloadUsed = false
        healthySinceMs = -1L
        lastPositionMs = -1L
    }

    fun onTick(
        nowMs: Long,
        positionMs: Long,
        playWhenReady: Boolean,
        isPlaying: Boolean,
        firstFrameRendered: Boolean,
        hasError: Boolean,
        videoExpected: Boolean,
        lastFrameAtMs: Long,
    ): LiveInlineStallAction {
        if (!firstFrameRendered || hasError) {
            healthySinceMs = -1L
            return LiveInlineStallAction.NONE
        }
        if (!playWhenReady) {
            // The viewer paused: not a stall, and paused wall-clock
            // must not spend the budget on resume.
            watchdog.notePaused(nowMs)
            healthySinceMs = -1L
            lastPositionMs = positionMs
            return LiveInlineStallAction.NONE
        }
        watchdog.noteResumed(nowMs)
        val advanced = lastPositionMs >= 0L && positionMs > lastPositionMs
        watchdog.noteProgress(positionMs, nowMs)
        lastPositionMs = positionMs
        val voiceFreeze = voiceWithoutVideoFreeze(
            firstFrameRendered, isPlaying, lastFrameAtMs, nowMs,
            videoExpected = videoExpected,
        )
        if (voiceFreeze || watchdog.isStalled(nowMs)) {
            // Restart the clock so the reload's own start (bounded
            // by the first-frame timeout) cannot re-fire this stall.
            watchdog.resetProgress()
            healthySinceMs = -1L
            lastPositionMs = -1L
            return if (!reloadUsed) {
                reloadUsed = true
                LiveInlineStallAction.RELOAD
            } else {
                LiveInlineStallAction.ERROR
            }
        }
        // Sustained healthy playback — playhead advancing with a
        // fresh frame (or no video expected) for a full stall
        // window — proves the reload recovered, so a later,
        // separate stall earns its own reload. A brief recovery
        // then the same freeze is still the same episode.
        val frameFresh = !videoExpected ||
            (lastFrameAtMs > 0L && nowMs - lastFrameAtMs < 4_000L)
        if (isPlaying && advanced && frameFresh) {
            if (healthySinceMs < 0L) {
                healthySinceMs = nowMs
            } else if (
                nowMs - healthySinceMs >= MidPlayStallWatchdog.STALL_TIMEOUT_MS
            ) {
                reloadUsed = false
            }
        } else {
            healthySinceMs = -1L
        }
        return LiveInlineStallAction.NONE
    }
}

/**
 * APK4673 crop fix: the surface itself is sized to the video's own
 * aspect inside the mockup 16:9 frame — 4:3 pillarboxes, wider than
 * 16:9 letterboxes, nothing is ever zoom-cropped to fill. Returns
 * (widthFraction, heightFraction) of the frame; unknown aspect
 * fills the frame until the first video size lands.
 */
/**
 * Lane B Live overlap: in landscape / on a short screen a full-width
 * 16:9 inline player ate the whole height and the search, chips and
 * channel rows were squeezed under it. The video box is capped to
 * 42% of the screen height (centred, same 16:9 shape), so channels
 * below stay visible and tappable. Portrait phones keep full width.
 * Pure.
 */
internal fun liveInlineVideoWidthDp(
    screenWidthDp: Int,
    screenHeightDp: Int,
): Int {
    if (screenWidthDp <= 0 || screenHeightDp <= 0) return screenWidthDp
    val capped = (screenHeightDp * 0.42f * 16f / 9f).toInt()
    return minOf(screenWidthDp, capped).coerceAtLeast(1)
}

internal fun liveInlineFitFraction(
    videoAspect: Float?,
    boxAspect: Float = CardGeometry.WIDE_ART_ASPECT,
): Pair<Float, Float> {
    if (videoAspect == null || !videoAspect.isFinite() || videoAspect <= 0f ||
        !boxAspect.isFinite() || boxAspect <= 0f
    ) return 1f to 1f
    return if (videoAspect >= boxAspect) {
        1f to (boxAspect / videoAspect).coerceIn(0f, 1f)
    } else {
        (videoAspect / boxAspect).coerceIn(0f, 1f) to 1f
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun LiveTvInlinePlayer(
    channel: LiveTvChannel,
    url: String?,
    resolveFailed: Boolean = false,
    onRetry: () -> Unit = {},
    isFavorite: Boolean = false,
    onFavoriteClick: () -> Unit = {},
    onFullscreen: () -> Unit = {},
    muted: Boolean = false,
    onToggleMute: () -> Unit = {},
    onNextChannel: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    // Headers follow the current channel; the player itself is built
    // once and reused on every switch. APK4673: the old
    // remember(url != null) released and rebuilt ExoPlayer on every
    // tap (url goes null while the next channel resolves), which
    // was most of the slow black loading on switch.
    var currentHeaders by remember { mutableStateOf(channel.httpHeaders.orEmpty()) }
    var playbackState by remember { mutableStateOf(Player.STATE_IDLE) }
    var hasError by remember { mutableStateOf(false) }
    // First RENDERED frame for the current channel/load — the
    // only signal that clears the loader and disarms the
    // first-frame timeout. Reset on every channel switch and
    // every (re)load; STATE_READY alone never sets it (known
    // audio-only READY is the one exception, in the listener).
    var firstFrameRendered by remember { mutableStateOf(false) }
    var videoAspect by remember { mutableStateOf<Float?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    var livePlaying by remember { mutableStateOf(true) }
    // Mid-play stall exit: policy + last rendered-frame clock.
    // The clock is a plain array, not state — frames land many
    // times a second and must never recompose the screen.
    val stallPolicy = remember { LiveInlineStallPolicy() }
    val lastInlineFrameAtMs = remember { longArrayOf(0L) }
    val playerState = remember { mutableStateOf<ExoPlayer?>(null) }
    val playerViewState = remember { mutableStateOf<PlayerView?>(null) }
    var player by playerState
    // Built on the first real URL (never in previews/tests with a
    // null url), then kept across switches until the screen leaves.
    val currentPlayUrl by rememberUpdatedState(url)
    LaunchedEffect(url) {
        if (url != null && player == null) {
            player = ExoPlayer.Builder(context)
                .setLoadControl(preloadLoadControl(context, onWifi = false))
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(
                        DefaultDataSource.Factory(
                            context,
                            HeaderAwareHttpDataSourceFactory(
                                delegate = MediaHttpDataSource.factory(Brand.userAgent),
                                resolver = { uri ->
                                    MediaHeaderResolver.resolve(
                                        uri = uri.toString(),
                                        activePlayUrl = currentPlayUrl,
                                        activeProtocol = "hls",
                                        activeHeaders = currentHeaders,
                                        registry = UrlHeaderRegistry.shared,
                                    )
                                },
                            ),
                        ),
                    ).setLoadErrorHandlingPolicy(RedirectorLoadErrorPolicy()),
                )
                .build()
                .apply {
                    // FIT truth at the decoder too: scale to fit,
                    // never the cropping default.
                    setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                }
        }
    }
    LaunchedEffect(player, muted) {
        player?.volume = if (muted) 0f else 1f
    }
    DisposableEffect(Unit) {
        onDispose {
            // Detach the surface before release, whichever dispose
            // order Compose picks: releasing with the PlayerView
            // still bound is the native-crash class.
            runCatching { playerViewState.value?.player = null }
            playerViewState.value = null
            playerState.value?.release()
            playerState.value = null
        }
    }
    DisposableEffect(player) {
        val current = player ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                // The honest "started": loader clears and the
                // first-frame timeout disarms here, not on READY.
                firstFrameRendered = true
            }
            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                // READY is NOT a rendered frame: a channel can
                // sit READY on a black picture. Only a known
                // audio-only channel (tracks known, no video
                // group — no frame will ever render) may treat
                // READY as started.
                if (state == Player.STATE_READY && !firstFrameRendered) {
                    val groups = current.currentTracks.groups
                    if (liveInlineKnownAudioOnly(
                            trackGroupCount = groups.size,
                            hasVideoGroup = groups.any { group ->
                                group.type == C.TRACK_TYPE_VIDEO
                            },
                        )
                    ) {
                        firstFrameRendered = true
                    }
                }
            }
            override fun onTracksChanged(
                tracks: androidx.media3.common.Tracks,
            ) {
                // Tracks can land after READY: re-judge the
                // audio-only exception then, still never on
                // READY alone with a video group present.
                if (!firstFrameRendered &&
                    current.playbackState == Player.STATE_READY &&
                    liveInlineKnownAudioOnly(
                        trackGroupCount = tracks.groups.size,
                        hasVideoGroup = tracks.groups.any { group ->
                            group.type == C.TRACK_TYPE_VIDEO
                        },
                    )
                ) {
                    firstFrameRendered = true
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Log-safe class line only (no channel URL/name):
                // a dead inline channel must be classifiable.
                runCatching {
                    android.util.Log.w(
                        "RaddPlayer",
                        "live inline error " + PlaybackErrorClass.diagnosticLine(error),
                    )
                }
                hasError = true
            }
            override fun onVideoSizeChanged(
                videoSize: androidx.media3.common.VideoSize,
            ) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspect = videoSize.width *
                        videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        }
        current.addListener(listener)
        // Rendered-frame clock for the stall policy's
        // voice-without-video check (same listener the main
        // player and Detail inline use).
        current.setVideoFrameMetadataListener { _, _, _, _ ->
            lastInlineFrameAtMs[0] = android.os.SystemClock.elapsedRealtime()
        }
        onDispose { current.removeListener(listener) }
    }
    // Channel switch: stop the old channel at once (its audio/frame
    // must not play behind the new channel's loading state) and
    // clear the old channel's error/aspect, so a dead previous
    // channel never paints its error on the new one.
    LaunchedEffect(channel.id) {
        currentHeaders = channel.httpHeaders.orEmpty()
        hasError = false
        firstFrameRendered = false
        playbackState = Player.STATE_IDLE
        videoAspect = null
        // A new channel is a fresh stall episode: it earns its
        // own one reload, and the old channel's frame clock and
        // stall budget never carry over.
        stallPolicy.reset()
        lastInlineFrameAtMs[0] = 0L
        player?.stop()
    }
    LaunchedEffect(player, url, retryTick) {
        if (player != null && url != null) {
            hasError = false
            // Every load (switch, retry, new url) re-arms the
            // loader + timeout until THIS load renders a frame.
            firstFrameRendered = false
            // No frame of THIS load has rendered yet: a stale
            // clock from the previous load must not voice-freeze
            // the new one the moment its first frame lands.
            lastInlineFrameAtMs[0] = 0L
            playbackState = Player.STATE_BUFFERING
            player?.setMediaItem(
                PlaybackMediaItemFactory.liveHlsItem(url),
            )
            player?.prepare()
            player?.playWhenReady = true
        }
    }
    // Bounded loading: no first frame in time = error + Retry,
    // never an endless spinner. Rebuffering after a real first
    // frame keeps the plain spinner over the picture.
    LaunchedEffect(channel.id, url, retryTick, resolveFailed) {
        // Resolve failure is its own error state above; the clock
        // here bounds the stream start once a real url exists.
        if (resolveFailed || url == null) return@LaunchedEffect
        delay(LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS)
        if (liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS, firstFrameRendered, hasError,
            )
        ) {
            hasError = true
            player?.stop()
        }
    }
    // Mid-play stall exit: after the first frame, a frozen
    // playhead or voice over a frozen frame reloads the channel
    // once, then shows error + Retry — never an endless spinner.
    // Not keyed on retryTick: the reload it triggers must not
    // restart (or reset) the policy that ordered it.
    LaunchedEffect(player, channel.id, url, resolveFailed) {
        if (player == null || url == null || resolveFailed) {
            return@LaunchedEffect
        }
        while (true) {
            delay(LIVE_INLINE_STALL_TICK_MS)
            val current = player ?: break
            if (current.playbackState != Player.STATE_READY &&
                current.playbackState != Player.STATE_BUFFERING
            ) continue
            val groups = current.currentTracks.groups
            val videoExpected = !liveInlineKnownAudioOnly(
                trackGroupCount = groups.size,
                hasVideoGroup = groups.any { group ->
                    group.type == C.TRACK_TYPE_VIDEO
                },
            )
            val nowMs = android.os.SystemClock.elapsedRealtime()
            // Audio-only: no frame will render, so keep the clock
            // fresh instead of reading it as a freeze.
            if (!videoExpected) lastInlineFrameAtMs[0] = nowMs
            when (
                stallPolicy.onTick(
                    nowMs = nowMs,
                    positionMs = current.currentPosition.coerceAtLeast(0L),
                    playWhenReady = current.playWhenReady,
                    isPlaying = current.isPlaying,
                    firstFrameRendered = firstFrameRendered,
                    hasError = hasError,
                    videoExpected = videoExpected,
                    lastFrameAtMs = lastInlineFrameAtMs[0],
                )
            ) {
                LiveInlineStallAction.RELOAD -> {
                    // Log-safe line only (no channel URL/name).
                    runCatching {
                        android.util.Log.w(
                            "RaddPlayer", "live inline stall reload",
                        )
                    }
                    retryTick++
                }
                LiveInlineStallAction.ERROR -> {
                    runCatching {
                        android.util.Log.w(
                            "RaddPlayer", "live inline stall error",
                        )
                    }
                    hasError = true
                    current.stop()
                }
                LiveInlineStallAction.NONE -> Unit
            }
        }
    }
    val showError = hasError || resolveFailed
    val liveConfig = LocalConfiguration.current
    // Fullscreen = SAME inline player expanded landscape, same
    // ExoPlayer/copy/position; never a second player resolve.
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val activity = remember(context) { context.findActivity() }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    LaunchedEffect(fullscreen) {
        val inPip = com.raddstream.app.player.PipModeState.inPip.value ||
            (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                activity?.isInPictureInPictureMode == true)
        if (!inPip) {
            activity?.requestedOrientation = if (fullscreen) {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            } else {
                if ((activity?.resources?.configuration?.smallestScreenWidthDp ?: 0) >= 600) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        // Immersive fullscreen: system bars hide, swipe brings
        // them back for a moment; exit/Back restores them.
        if (!inPip) {
            activity?.window?.let { window ->
                val controller = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
                if (fullscreen) {
                    controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    controller.systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    val latestLiveFullscreen by androidx.compose.runtime.rememberUpdatedState(fullscreen)
    DisposableEffect(activity) {
        val decor = activity?.window?.decorView
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            val inPip = com.raddstream.app.player.PipModeState.inPip.value ||
                (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                    activity?.isInPictureInPictureMode == true)
            if (hasFocus && latestLiveFullscreen && !inPip) {
                val window = activity?.window ?: return@OnWindowFocusChangeListener
                val controller = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
                controller.systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        decor?.viewTreeObserver?.addOnWindowFocusChangeListener(listener)
        onDispose {
            decor?.viewTreeObserver?.removeOnWindowFocusChangeListener(listener)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val inPip = com.raddstream.app.player.PipModeState.inPip.value ||
                (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                    activity?.isInPictureInPictureMode == true)
            if (!inPip) {
                activity?.requestedOrientation =
                    if ((activity?.resources?.configuration?.smallestScreenWidthDp ?: 0) >= 600) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                activity?.window?.let { window ->
                    androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
                        .show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().testTag("liveTv_inlinePlayer")) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .then(
                    if (fullscreen) Modifier.fillMaxSize()
                    else Modifier.width(
                        liveInlineVideoWidthDp(
                            liveConfig.screenWidthDp,
                            liveConfig.screenHeightDp,
                        ).dp,
                    ).aspectRatio(CardGeometry.WIDE_ART_ASPECT),
                )
                .background(Color.Black)
                .semantics { contentDescription = "${channel.name} playing inline" },
            contentAlignment = Alignment.Center,
        ) {
            if (player != null) {
                val (fitWidth, fitHeight) = liveInlineFitFraction(videoAspect)
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            // FIT truth: 4:3 SD pillarboxes, never
                            // stretched or zoom-cropped.
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            setBackgroundColor(android.graphics.Color.BLACK)
                            setKeepContentOnPlayerReset(false) // previous channel frame never leaks
                            this.player = player
                            playerViewState.value = this
                        }
                    },
                    update = { view ->
                        if (view.player !== player) view.player = player
                        if (view.resizeMode !=
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        ) {
                            view.resizeMode =
                                AspectRatioFrameLayout.RESIZE_MODE_FIT
                            view.requestLayout()
                        }
                        view.setShutterBackgroundColor(
                            android.graphics.Color.BLACK,
                        )
                        view.setBackgroundColor(android.graphics.Color.BLACK)
                    },
                    onRelease = { it.player = null; if (playerViewState.value === it) playerViewState.value = null },
                    modifier = Modifier
                        .fillMaxWidth(fitWidth)
                        .fillMaxHeight(fitHeight),
                )
            }
            // APK4915: tap layer ABOVE PlayerView (it ate video
            // double-taps) and BELOW centre disc/bottom row, so one
            // double-tap toggles fullscreen exactly once.
            Box(Modifier.fillMaxSize().pointerInput(fullscreen) {
                detectTapGestures(onDoubleTap = {
                    fullscreen = !fullscreen; onFullscreen()
                })
            })
            if (liveInlineShowsLoading(
                    url != null, playbackState, showError, firstFrameRendered,
                )
            ) {
                Box(
                    Modifier.fillMaxSize()
                        // Before the first frame the cover is solid
                        // black: no stale previous-channel frame
                        // behind the spinner. A later rebuffer keeps
                        // the picture and only spins over it.
                        .background(
                            if (firstFrameRendered) Color.Transparent else MaterialTheme.colorScheme.background,
                        )
                        .testTag("liveTv_inlineLoading"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!firstFrameRendered) {
                            LiveTvLogoPlate(
                                channel = channel,
                                modifier = Modifier
                                    .size(width = 96.dp, height = 64.dp) // token-exempt: loading logo plate
                                    .padding(bottom = RaddTokens.Space.Md),
                            )
                        }
                        CircularProgressIndicator(
                            modifier = Modifier.size(RaddTokens.Spinner.Page),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = RaddTokens.Spinner.StrokeLarge,
                        )
                    }
                }
            }
            if (showError) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black)
                        .testTag("liveTv_inlineError"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Couldn't start ${channel.name}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                        TextButton(
                            onClick = {
                                // Retry re-resolves the channel,
                                // not just the same dead url; with
                                // no url at all it is the only door.
                                // A viewer Retry is a fresh stall
                                // episode with its own one reload.
                                stallPolicy.reset()
                                retryTick++
                                onRetry()
                            },
                            modifier = Modifier.testTag("liveTv_inlineRetry"),
                        ) { Text("Retry") }
                    }
                }
            }
            // Subtle top gradient scrim matching the VOD player chrome
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                        ),
                    ),
            )
            if (!showError) Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp) // token-exempt: mockup 64dp play disc
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(RaddTokens.Border.Emphasis, Color.White.copy(alpha = 0.92f), CircleShape)
                    .testTag("liveTv_inlinePlayPause")
                    .pointerInput(fullscreen) {
                        detectTapGestures(
                            onDoubleTap = { fullscreen = !fullscreen; onFullscreen() },
                            onTap = { livePlaying = !livePlaying; player?.playWhenReady = livePlaying },
                        )
                    }
                    .semantics {
                        contentDescription = if (livePlaying) "Pause live" else "Play live"
                        role = androidx.compose.ui.semantics.Role.Button
                        onClick(label = if (livePlaying) "Pause live" else "Play live") {
                            livePlaying = !livePlaying
                            player?.playWhenReady = livePlaying
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (livePlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play_filled),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                        ),
                    )
                    .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Text(
                    "LIVE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier.clearAndSetSemantics { },
                )
                Box(
                    Modifier.size(7.dp) // token-exempt: LIVE dot
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clearAndSetSemantics { },
                )
                Box(
                    Modifier.weight(1f).height(2.dp) // token-exempt: live line
                        .clip(RaddTokens.Shape.Pill)
                        .background(Color.White.copy(alpha = 0.45f))
                        .clearAndSetSemantics { },
                )
                IconButton(
                    onClick = { DiagnosticsBus.recordScreenAction("live", "fullscreen-toggle", "fullscreen=${!fullscreen}"); fullscreen = !fullscreen; onFullscreen() },
                    modifier = Modifier.size(48.dp)
                        .testTag("liveTv_inlineFullscreen")
                        .semantics { contentDescription = if (fullscreen) "Exit fullscreen" else "Watch ${channel.name} fullscreen" },
                ) {
                    Icon(painterResource(R.drawable.ic_player_fullscreen), contentDescription = null, tint = Color.White)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            LiveTvLogoPlate(channel, Modifier.size(width = 72.dp, height = 48.dp)) // token-exempt: mockup info logo
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs)) {
                Text(
                    channel.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("liveTv_inlineName"),
                )
                val meta = channelMetaLine(channel)
                Text(
                    if (meta.isBlank()) "Live" else "Live • ${meta.replace(" · ", " • ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("liveTv_inlineMeta"),
                )
            }
            if (onNextChannel != null) {
                Surface(
                    onClick = onNextChannel,
                    shape = RaddTokens.Shape.Pill,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.height(36.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "Next",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            painterResource(R.drawable.ic_action_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            IconButton(
                onClick = onFavoriteClick,
                modifier = Modifier.size(48.dp)
                    .semantics { contentDescription = if (isFavorite) "Unstar ${channel.name}" else "Star ${channel.name}" },
            ) {
                Icon(
                    painterResource(if (isFavorite) R.drawable.ic_action_star_filled else R.drawable.ic_action_star),
                    contentDescription = null,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Editorial Broadcast Hub (Concept 2 + approved plan):
 * Prominent Featured Live broadcast hero card + Quick Switch station avatars rail.
 * Spotlight top channel with a cinematic card, glowing LIVE pill, logo plate, station meta,
 * and electric jade Watch Live pill button.
 * Followed by circular station avatars for instant zapping.
 */
@Composable
internal fun LivePopularSlider(
    channels: List<LiveTvChannel>,
    onClick: (LiveTvChannel) -> Unit,
    favoriteChannelIds: Set<Int> = emptySet(),
    onToggleFavorite: (LiveTvChannel) -> Unit = {},
) {
    val popular = channels.distinctBy { "${it.id}|${it.streamId}" }
    val featured = popular.firstOrNull() ?: return
    val quickChannels = popular.drop(1).take(12)

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = RaddTokens.Space.Xs)
    ) {
        // --- 1. FEATURED LIVE BROADCAST HERO CARD ---
        val heroShape = RaddTokens.Shape.Card
        Card(
            shape = heroShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = RaddTokens.Elevation.Raised),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(heroShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ),
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        radius = 600f,
                    ),
                )
                .border(
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    heroShape,
                )
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onClick(featured) }
                .semantics { contentDescription = "Watch ${featured.name} Live" },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Top row: LIVE pill + category + favorite
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RaddTokens.Shape.Pill,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onPrimary),
                                )
                                Text(
                                    text = "LIVE NOW",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    letterSpacing = 0.5.sp,
                                )
                            }
                        }
                        Text(
                            text = categoryLabel(featured.category).ifBlank { "Featured Station" },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    val isFav = featured.id in favoriteChannelIds
                    IconButton(
                        onClick = { onToggleFavorite(featured) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(if (isFav) R.drawable.ic_action_star_filled else R.drawable.ic_action_star),
                            contentDescription = if (isFav) "Unstar" else "Star",
                            tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Middle: Station identity & Watch Live CTA
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LiveTvLogoPlate(
                        channel = featured,
                        modifier = Modifier
                            .size(width = 68.dp, height = 46.dp)
                            .shadow(2.dp, RaddTokens.Shape.Input),
                        shape = RaddTokens.Shape.Input,
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = featured.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = channelShortMetaLine(featured)
                        Text(
                            text = if (meta.isNotBlank()) meta else "Broadcast Stream · High Definition",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Electric Jade Watch Live Pill
                    Surface(
                        onClick = { onClick(featured) },
                        shape = RaddTokens.Shape.Pill,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.height(38.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_player_play_filled),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Watch",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }

        // --- 2. QUICK SWITCH CIRCULAR CHANNEL RAIL ---
        if (quickChannels.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "QUICK SWITCH",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.8.sp,
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(quickChannels, key = { i, c -> "$i|${c.id}|${c.streamId}" }) { _, ch ->
                        Column(
                            modifier = Modifier
                                .width(56.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 28.dp),
                                    onClick = { onClick(ch) },
                                )
                                .semantics { contentDescription = "Switch to ${ch.name}" },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LiveTvLogoPlate(
                                channel = ch,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .border(
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                        CircleShape,
                                    ),
                                shape = CircleShape,
                            )
                            Text(
                                text = ch.name,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = com.raddstream.app.ui.theme.brandSp(10),
                                    lineHeight = com.raddstream.app.ui.theme.brandSp(12),
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
