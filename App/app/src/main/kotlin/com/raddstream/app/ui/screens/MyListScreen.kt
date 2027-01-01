package com.raddstream.app.ui.screens
import com.raddstream.app.viewmodel.HomeFilter

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.WorkType
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.network.models.seasonsCountLabel
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.ChipRowSkeleton
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.components.ImageFallbackCard
import com.raddstream.app.ui.components.LocalCardAudioPreference
import com.raddstream.app.ui.components.PanelAdCard
import com.raddstream.app.ui.components.PosterCard
import com.raddstream.app.ui.components.PosterGridSkeleton
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.TileAudioBadges
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.components.cleanQualityBadge
import com.raddstream.app.ui.components.posterCandidateUrls
import com.raddstream.app.ui.components.pressPrefetch
import com.raddstream.app.ui.components.progressLabelForFontScale
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.components.sharedPosterModifier
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddPlaceholderLow
import com.raddstream.app.ui.theme.RaddSignalGold
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.ui.theme.rememberArtworkAccent
import com.raddstream.app.viewmodel.ListSort
import com.raddstream.app.viewmodel.MyListFilter
import com.raddstream.app.viewmodel.MyListUiState
import com.raddstream.app.viewmodel.MyListViewModel
import com.raddstream.app.viewmodel.filterMyList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun MyListScreen(
    onPostClick: (Post) -> Unit,
    onOpenWatchHistory: () -> Unit = {},
    /** The empty list's way out: the catalog, not a sentence telling the user to go find it. */
    onBrowseClick: () -> Unit = {},
    // No-way-back (Nov 2026): My List is a route, not a tab — the same
    // trap Live TV shipped with. NV-8 (Dec 2026): the old comment here
    // claimed nothing navigates to My List; Dashboard and Profile both
    // do (NavGraph wires onOpenMyList to this route), and Home's My List
    // strip "See all" does too (NV-1). The top bar carries the way back
    // now, before anything can open it. Null outside navigation: no
    // icon, so the goldens do not move.
    onBackClick: (() -> Unit)? = null,
    onHeaderSearch: () -> Unit = {},
    onHeaderTab: (HomeFilter) -> Unit = {},
    onHeaderLive: () -> Unit = {},
    onPremiumClick: () -> Unit = {},
    viewModel: MyListViewModel = hiltViewModel(),
    /**
     * Round 6 motion infra: the shared-transition scopes the NavHost
     * passes in from its SharedTransitionLayout. Null outside navigation
     * (Paparazzi previews, tests) — sharedElement() calls no-op and the
     * screen renders exactly as before. Every PosterCard on this screen
     * carries sharedElement(key = "poster-<workId>").
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val state by viewModel.uiState.collectAsState()
    val popularSettled by viewModel.popularSettled.collectAsState()
    val saveFailed by viewModel.saveFailed.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val saveFailedMessage = stringResource(R.string.mylist_save_failed)

    // L3 (round 2): every tap answers — the save toggle ticks the
    // haptic, the same TextHandleMove tick Settings and the Player
    // sheets use for their toggles. The tile's own press already ticks
    // through PressHaptics; this is the control the tile does not own.
    val haptics = LocalHapticFeedback.current
    val onToggleFavoriteWithTick: (Post) -> Unit = { post ->
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        viewModel.toggleFavorite(post)
    }

    // My List review (Nov 2026): the starter rail's saved state — a v1 id
    // match, or a work_ref match for a v2 rail row whose id is the negative
    // work-id sentinel (see MyListViewModel.toggleFavorite). The filled
    // heart on a rail card reads this; the rail keeps a just-saved title
    // instead of filtering it out.
    val isFavorite: (Post) -> Boolean = { post ->
        state.favorites.any { (post.id != 0 && it.id == post.id) || (!post.workRef.isNullOrBlank() && it.workRef == post.workRef) }
    }

    // One tap removes the row; the way back is the snackbar, not a dialog
    // the viewer had to answer first. Dismissing the snackbar without
    // tapping Undo lets the removal stand.
    // Keyed on the removal id, not the title: two same-titled removals
    // share a title string, and the second Undo must still surface.
    LaunchedEffect(state.removedNoticeId) {
        val title = state.removedTitle ?: return@LaunchedEffect
        val result = snackbarHostState.showRaddSnackbar(
            message = "Removed $title from My List",
            actionLabel = "Undo",
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoRemoval()
        } else {
            viewModel.clearRemovedNotice()
        }
    }

    // My List review (Nov 2026): the rail heart's save failed to resolve
    // — a tap that silently does nothing reads as broken, so the screen
    // says so. One message for every failure here; Detail is the place
    // that can say why a particular work will not resolve.
    LaunchedEffect(saveFailed) {
        if (!saveFailed) return@LaunchedEffect
        snackbarHostState.showRaddSnackbar(saveFailedMessage)
        viewModel.clearSaveFailed()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding(),
            ) {
                MyListTopBar(
                    onBackClick = onBackClick,
                    onOpenWatchHistory = onOpenWatchHistory,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)),
                )
            }
        },
    ) { contentPadding ->
        // L3 (round 2): pull-to-refresh — the Box drives the indicator
        // from the ViewModel's isRefreshing and fires onRefresh on the
        // pull gesture, the same shape Home's feed uses. The pull
        // revalidates the saved rows and reloads the rails; the list
        // itself is local Room data, so the refresh is a re-check, not a
        // re-fetch of the list.
        // Round 6 (§4): the pull-to-refresh spring — the list follows the
        // pull with the expressive spatial spring (visible overshoot +
        // settle) instead of staying rigid while the indicator spins. The
        // translation tracks the pull distance through the spring; on
        // release it springs back to rest (the spring overshoots
        // slightly, damping < 1) while the indicator spins. During
        // refresh the content is back at rest. In Paparazzi there is no
        // pull and no refresh, so the translation is 0 and the golden is
        // the settled list.
        val pullState = rememberPullToRefreshState()
        val pullDistancePx = with(LocalDensity.current) { 96.dp.toPx() }
        val pullTranslation by animateFloatAsState(
            targetValue = if (state.isRefreshing) 0f else pullState.distanceFraction * pullDistancePx,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "myListPullTranslation",
        )
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { viewModel.refresh() },
            state = pullState,
            modifier = Modifier.fillMaxSize().padding(contentPadding),
        ) {
            // The spring translation lives on this Box, not on the
            // PullToRefreshBox — the indicator stays pinned at the top
            // while the list below it follows the pull.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = pullTranslation },
            ) {
            when {
            // Ghost fix: skeleton only when nothing saved is known yet.
            state.isLoading && state.favorites.isEmpty() && state.hiddenCount == 0 -> Column(Modifier.fillMaxSize()) {
                // The sort chips row sits above the grid when the list lands
                // (48dp + 4dp vertical padding) — the bare grid let it appear
                // late and push every row down.
                ChipRowSkeleton(widths = listOf(128, 80, 112))
                PosterGridSkeleton(modifier = Modifier.weight(1f))
            }
            state.favorites.isEmpty() && state.hiddenCount > 0 -> MyListHiddenContent(
                hiddenNotice = state.hiddenNotice,
                popular = state.popular,
                recent = state.recent,
                popularLoading = !popularSettled,
                onPostClick = onPostClick,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavoriteWithTick,
                onBrowseClick = onBrowseClick,
                railsLoadFailed = state.railsLoadFailed,
                onRetryRails = { viewModel.retryRails() },
                downloadedPostIds = state.downloadedPostIds,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize(),
            )
            state.favorites.isEmpty() -> MyListEmptyContent(
                popular = state.popular,
                recent = state.recent,
                popularLoading = !popularSettled,
                onPostClick = onPostClick,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavoriteWithTick,
                onBrowseClick = onBrowseClick,
                railsLoadFailed = state.railsLoadFailed,
                onRetryRails = { viewModel.retryRails() },
                downloadedPostIds = state.downloadedPostIds,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize(),
            )
            else -> MyListLoadedContent(
                state = state,
                onPostClick = onPostClick,
                onRemove = { viewModel.remove(it) },
                onSort = { viewModel.setSort(it) },
                onFilter = { viewModel.setFilter(it) },
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavoriteWithTick,
                onRetryRails = { viewModel.retryRails() },
                onBrowseClick = onBrowseClick,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize(),
            )
            }
            } // the pull-to-refresh spring Box
        }
    }
}

/**
 * The My List top bar, split from the screen so tests can render it
 * without the Hilt ViewModel (the LiveTvContent pattern): the title,
 * the overflow menu that carries History, and — since Nov 2026 — the
 * back arrow. My List is a route, not a tab, so the bottom bar never
 * renders here; the top bar carries the way back. The arrow renders
 * only when a back action is wired (null outside navigation): no icon,
 * so the goldens do not move.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MyListTopBar(
    onBackClick: (() -> Unit)?,
    onOpenWatchHistory: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        onBackClick?.let { back ->
            IconButton(onClick = back, modifier = Modifier.size(RaddTokens.Touch.MinTarget)) {
                Icon(
                    painterResource(R.drawable.ic_action_arrow_left),
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(RaddTokens.Icon.Lg),
                )
            }
        }
        Text(
            "My List",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (onBackClick == null) RaddTokens.Space.Md else RaddTokens.Space.Xs)
                .clearAndSetSemantics { },
        )
        IconButton(
            onClick = onOpenWatchHistory,
            modifier = Modifier
                .testTag(MyListHistoryMenuItemTag)
                .size(RaddTokens.Touch.MinTarget),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        RaddTokens.Border.Hairline,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_history),
                    contentDescription = "History",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(RaddTokens.Icon.Md),
                )
            }
        }
    }
}

/**
 * My List review (Nov 2026): the hidden list — every saved row is one
 * this build may not draw — gets the same shape as the truly-empty state
 * instead of the barest screen in the app: the notice, the way out, and
 * the trending rail underneath it when the load produced titles. The
 * viewer who lost their whole list is the one who most needs a way back
 * into the catalog, and the rail was already loaded and held in state —
 * this branch just never read it. Internal so the mockup test can pin
 * the rail and the 48dp Browse button without the Hilt ViewModel.
 */
internal const val MyListBrowseButtonTag = "myListBrowseCatalog"
internal const val MyListGridTag = "myListGrid"

/** P2-7 (B-36): the top-bar overflow that carries History now. */
internal const val MyListOverflowButtonTag = "myListOverflowButton"
internal const val MyListHistoryMenuItemTag = "myListHistoryMenuItem"

@Composable
internal fun MyListHiddenContent(
    hiddenNotice: String?,
    popular: List<Post>,
    onPostClick: (Post) -> Unit,
    onBrowseClick: () -> Unit,
    modifier: Modifier = Modifier,
    popularLoading: Boolean = false,
    isFavorite: (Post) -> Boolean = { false },
    onToggleFavorite: ((Post) -> Unit)? = null,
    /** A4-F5: the second discovery rail — same titles as the empty state's, below Trending. */
    recent: List<Post> = emptyList(),
    /** L4 (round 2): the rail load failed — show the inline retry. */
    railsLoadFailed: Boolean = false,
    /** L4 (round 2): the inline retry tap. */
    onRetryRails: () -> Unit = {},
    /** L2 (round 2): the downloaded-copy ids, for the rail badges. */
    downloadedPostIds: Set<Int> = emptySet(),
    /**
     * Round 6 (§4): the shared-element scopes — passed to the rails'
     * PosterCards so a rail poster can fly to the Detail hero. Null
     * until the infra wires the SharedTransitionLayout.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    // A4-F5 fixup: the empty state grew past one screen — message + Browse
    // button + two rails is ~800dp against ~700dp of usable height on a
    // Pixel 5, so the second rail's cards were cut off at the bottom with
    // no way to reach them. The Column scrolls; a screen that fits renders
    // identically, and a tall one scrolls to the rail instead of clipping it.
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        EmptyState(
            // Nothing here is "empty" — the rows exist and this build may not show them.
            // Saying "your list is empty" would be a second loss on top of the first one.
            title = "Nothing to show from your list",
            message = hiddenNotice
                ?: stringResource(R.string.mylist_empty_message),
            icon = { MyListEmptyHeartIcon() },
            fillScreen = false,
            modifier = Modifier.fillMaxWidth(),
            action = {
                OutlinedButton(
                    onClick = onBrowseClick,
                    // The empty state's only way out is the one button a
                    // new viewer is most likely to tap — it gets the 48dp
                    // floor every other control on this screen already has.
                    modifier = Modifier.testTag(MyListBrowseButtonTag).heightIn(min = 48.dp),
                ) { Text("Browse") }
            },
        )
        if (popular.isNotEmpty()) {
            PopularRow(
                popular = popular,
                onPostClick = onPostClick,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                downloadedPostIds = downloadedPostIds,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        } else if (popularLoading) {
            // No ghost rail while discovery loads — empty state stays clean.
        } else if (railsLoadFailed) {
            // L4 (round 2): the rails failed and there is nothing to show
            // — the retry card stands where the rail would have been.
            MyListRailsErrorCard(
                onRetry = onRetryRails,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
        // A4-F5: the second rail, below Trending — the hidden list gets the
        // same discovery as the truly-empty one, so it never ends in a void either.
        if (recent.isNotEmpty()) {
            PopularRow(
                popular = recent,
                onPostClick = onPostClick,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                downloadedPostIds = downloadedPostIds,
                titleRes = R.string.mylist_recent_title,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

/** Round 6 (§4): the remove-item exit duration — the ViewModel removal
 * follows the exit by this long, so the row is seen leaving (fade +
 * scale on the expressive effects spec) instead of vanishing instantly.
 * It covers the effects spring's settle; the snackbar (with Undo)
 * follows the removal, as before. */
private const val MyListRemoveExitDelayMs = 300L

/**
 * The loaded list: the saved count, the sort chips, and the grid.
 * Internal so the mockup test can pin the count and the progress words
 * without the Hilt ViewModel.
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MyListLoadedContent(
    state: MyListUiState,
    onPostClick: (Post) -> Unit,
    onRemove: (Int) -> Unit,
    onSort: (ListSort) -> Unit,
    isFavorite: (Post) -> Boolean,
    onToggleFavorite: (Post) -> Unit,
    onFilter: (MyListFilter) -> Unit = {},
    onRetryRails: () -> Unit = {},
    onBrowseClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val inPreview = LocalInspectionMode.current
    var enteredIds by remember(state.filter) { mutableStateOf(setOf<Int>()) }
    var removingIds by remember { mutableStateOf(setOf<Int>()) }
    val removalScope = rememberCoroutineScope()
    val onRemoveWithExit: (Int) -> Unit = { id ->
        if (id !in removingIds) {
            removingIds = removingIds + id
            removalScope.launch {
                delay(MyListRemoveExitDelayMs)
                onRemove(id)
                removingIds = removingIds - id
            }
        }
    }
    val totalSaved = state.favorites.size + state.hiddenCount
    val gutter = maxOf(
        16.dp,
        com.raddstream.app.ui.layout.ResponsiveLayout.gutterDp(
            androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp,
        ).dp,
    )
    val movieCount = remember(state.favorites) {
        state.favorites.count { WorkType.fromContentType(it.contentType, it.isAnimated) == WorkType.MOVIE }
    }
    val seriesCount = remember(state.favorites) {
        state.favorites.count { WorkType.fromContentType(it.contentType, it.isAnimated).isSeriesFamily }
    }
    val downloadedCount = remember(state.favorites, state.downloadedPostIds) {
        state.favorites.count { it.id != 0 && it.id in state.downloadedPostIds }
    }

    Column(modifier = modifier) {
        state.hiddenNotice?.let { notice ->
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = gutter, vertical = 6.dp),
            )
        }
        // Summary bar: count + honest breakdown pills (Movies / Series / Offline).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = gutter, vertical = RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            Row(
                modifier = Modifier
                    .clip(RaddTokens.Shape.Pill)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        RaddTokens.Border.Hairline,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        RaddTokens.Shape.Pill,
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Text(
                    text = if (totalSaved == 1) {
                        stringResource(R.string.mylist_count_one)
                    } else {
                        stringResource(R.string.mylist_count_many, totalSaved)
                    },
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            val breakdown = remember(movieCount, seriesCount) {
                buildList {
                    if (movieCount > 0) add(if (movieCount == 1) "1 Movie" else "$movieCount Movies")
                    if (seriesCount > 0) add(if (seriesCount == 1) "1 Series" else "$seriesCount Series")
                }.joinToString(" · ")
            }
            if (breakdown.isNotBlank()) {
                Text(
                    text = breakdown,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (downloadedCount > 0) {
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RaddTokens.Shape.Pill)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                        .border(
                            RaddTokens.Border.Hairline,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            RaddTokens.Shape.Pill,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = "$downloadedCount Offline",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }

        MyListFilterRow(
            filter = state.filter,
            sort = state.sort,
            onFilter = onFilter,
            onSort = onSort,
            horizontalPadding = gutter,
            modifier = Modifier.padding(bottom = RaddTokens.Space.Xs),
        )

        AnimatedContent(
            targetState = state.filter,
            label = "myListFilter",
            modifier = Modifier.weight(1f),
        ) { filter ->
            val visible = remember(state.favorites, filter) {
                filterMyList(state.favorites, filter)
            }
            val adDesign = LocalAppDesign.current
            val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columnsCount = if (maxWidth >= 660.dp) 2 else 1
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columnsCount),
                    modifier = Modifier.fillMaxSize().testTag(MyListGridTag),
                    contentPadding = PaddingValues(
                        top = RaddTokens.Space.Sm,
                        bottom = RaddTokens.Space.BottomClearance,
                        start = gutter,
                        end = gutter,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                ) {
                    itemsIndexed(visible.distinctBy { myListTileKey(it) }, key = { _, post -> myListTileKey(post) }) { index, post ->
                        val isEntered = post.id in enteredIds
                        LaunchedEffect(filter) {
                            if (inPreview) return@LaunchedEffect
                            if (post.id in enteredIds) return@LaunchedEffect
                            delay(minOf(index * 40, 400).toLong())
                            enteredIds = enteredIds + post.id
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = (isEntered || inPreview) && post.id !in removingIds,
                            enter = fadeIn(
                                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            ) + scaleIn(
                                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                initialScale = 0.97f,
                            ),
                            exit = fadeOut(
                                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            ) + scaleOut(
                                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                targetScale = 0.94f,
                            ),
                            modifier = Modifier.animateItem(
                                fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            ),
                        ) {
                            MyListMediaCard(
                                post = post,
                                onClick = { onPostClick(post) },
                                onRemove = { onRemoveWithExit(post.id) },
                                isDownloaded = post.id != 0 && state.downloadedPostIds.contains(post.id),
                                progressFraction = if (post.id != 0) state.progressByPostId[post.id] else null,
                                progressLabel = if (post.id != 0) state.progressLabelByPostId[post.id] else null,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                            )
                        }
                    }

                    if (visible.isEmpty() && state.favorites.isNotEmpty()) {
                        item(
                            key = "my_list_filter_empty",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            var emptyVisible by remember(filter) { mutableStateOf(inPreview) }
                            LaunchedEffect(filter) {
                                if (inPreview) return@LaunchedEffect
                                emptyVisible = true
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = emptyVisible,
                                enter = fadeIn(
                                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                ) + scaleIn(
                                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                    initialScale = 0.96f,
                                ),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = RaddTokens.Space.Xl),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = stringResource(
                                            when (filter) {
                                                MyListFilter.MOVIES -> R.string.mylist_filter_empty_movies
                                                MyListFilter.SERIES -> R.string.mylist_filter_empty_series
                                                MyListFilter.ALL -> R.string.mylist_filter_empty_movies
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(RaddTokens.Space.Md))
                                    OutlinedButton(
                                        onClick = onBrowseClick,
                                        shape = RaddTokens.Shape.Pill,
                                        modifier = Modifier
                                            .testTag(MyListBrowseButtonTag)
                                            .heightIn(min = 48.dp),
                                    ) { Text("Browse") }
                                }
                            }
                        }
                    }

                    if (adDesign.adPlacementVisible(AdPlacements.MY_LIST, adViewer)) {
                        item(
                            key = "my_list_ad",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            PanelAdCard(AdPlacements.MY_LIST, adViewer)
                        }
                    }
                    if (state.railsLoadFailed && state.popular.isEmpty()) {
                        item(
                            key = "my_list_rails_error",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            MyListRailsErrorCard(onRetry = onRetryRails)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 2027 Editorial Saved Media Card: showcases full artwork unmarred by remove badges,
 * pairs it with an artwork-tinted obsidian surface, full 2-line title, rating pill,
 * quality & audio chips, genres/year/seasons line, watch progress bar, and a dedicated
 * 48dp accessible remove button.
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MyListMediaCard(
    post: Post,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    isDownloaded: Boolean,
    progressFraction: Float?,
    progressLabel: String?,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier,
) {
    val cardAudioPreference = LocalCardAudioPreference.current
    val design = LocalAppDesign.current
    val reduceMotion = rememberReduceMotion()
    val pressSource = remember { MutableInteractionSource() }

    val title = UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = WireText.listOf(post.language),
    )
    val rating = post.displayRatingOrNull
    val quality = post.qualityMax?.let { cleanQualityBadge(it) }
    val languageLabel = if (design.featureShown("language_badge") && TileAudioBadges.hasLanguageTruth(post)) {
        TileAudioBadges.labelOrNull(post, cardAudioPreference)
    } else null

    val seasonOrCountText = post.seasonsCountLabel ?: post.seasons
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.let { raw -> if (raw.all(Char::isDigit)) if (raw == "1") "1 Season" else "$raw Seasons" else raw }

    val genresText = post.genreList.take(3).joinToString(" · ").takeIf { it.isNotBlank() }
    val primarySpecsLine = listOfNotNull(
        post.yearLabel,
        post.typeLabel,
        seasonOrCountText,
        if (post.subtitled == true && languageLabel?.contains("sub", ignoreCase = true) != true) "Subtitled" else null,
    ).joinToString(" · ")

    val posterCandidates = remember(post) { posterCandidateUrls(post) }
    var posterIndex by remember(post.id, post.workId, posterCandidates) { mutableStateOf(0) }
    val posterUrl = posterCandidates.getOrNull(posterIndex.coerceAtMost(posterCandidates.lastIndex.coerceAtLeast(0)))
    var posterBitmap by remember(post.id, post.workId, posterCandidates) { mutableStateOf<Bitmap?>(null) }
    val artworkAccent = rememberArtworkAccent(
        bitmap = posterBitmap,
        surface = MaterialTheme.colorScheme.surfaceContainer,
        fallback = MaterialTheme.colorScheme.primary,
    )
    val animatedAccent by animateColorAsState(
        targetValue = artworkAccent,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 360),
        label = "myListCardAccent",
    )

    val a11y = buildString {
        append(title)
        rating?.let { append(", rating ").append(it).append(" out of 10") }
        quality?.let { append(", ").append(it) }
        languageLabel?.let { append(", ").append(it) }
        if (primarySpecsLine.isNotBlank()) append(", ").append(primarySpecsLine)
        if (!genresText.isNullOrBlank()) append(", ").append(genresText)
        if (isDownloaded) append(", downloaded")
        if (!progressLabel.isNullOrBlank()) append(", ").append(progressLabel)
    }

    val shape = RaddTokens.Shape.Group
    val cardBg = MaterialTheme.colorScheme.surfaceContainer
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pressPrefetch(post)
            .pressScale(pressSource, pressedScale = 0.985f)
            .clip(shape)
            .clickable(
                interactionSource = pressSource,
                onClick = onClick,
            )
            .semantics {
                contentDescription = a11y
                role = Role.Button
            },
        shape = shape,
        color = cardBg,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animatedAccent.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.14f, size.height * 0.30f),
                            radius = size.width * 0.72f,
                        ),
                    )
                }
                .border(
                    width = RaddTokens.Border.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                    shape = shape,
                )
                .padding(RaddTokens.Space.Md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                verticalAlignment = Alignment.Top,
            ) {
                // Clean 2:3 artwork thumbnail (zero remove badges covering poster art)
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(RaddPlaceholderLow)
                        .border(
                            RaddTokens.Border.Glass,
                            Color.White.copy(alpha = 0.12f),
                            RoundedCornerShape(10.dp),
                        ),
                ) {
                    if (posterUrl == null) {
                        ImageFallbackCard(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(sharedPosterModifier(post, sharedTransitionScope, animatedVisibilityScope)),
                            label = null,
                        )
                    } else {
                        CatalogImage(
                            url = posterUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(sharedPosterModifier(post, sharedTransitionScope, animatedVisibilityScope)),
                            contentScale = ContentScale.Crop,
                            surface = ImageSurface.Rail,
                            fallbackLabel = null,
                            onBitmap = { posterBitmap = it },
                            accentTint = if (posterBitmap != null) animatedAccent else null,
                            maxAutoRetries = if (posterIndex < posterCandidates.lastIndex) 1 else 2,
                            delayedRetryEnabled = posterIndex >= posterCandidates.lastIndex,
                            onLoadFailed = { if (posterIndex < posterCandidates.lastIndex) posterIndex++ },
                        )
                    }
                    progressFraction?.let { frac ->
                        val animatedFrac by animateFloatAsState(
                            targetValue = frac.coerceIn(0f, 1f),
                            animationSpec = if (reduceMotion) snap() else RaddMotion.defaultSpatial(),
                            label = "myListPosterBar",
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(RaddTokens.ProgressBar.Poster)
                                .background(Color.Black.copy(alpha = 0.60f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedFrac)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }

                // Editorial details column
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 2.dp, end = 4.dp)
                                .clearAndSetSemantics { },
                        )
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.size(RaddTokens.Touch.MinTarget),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(
                                        RaddTokens.Border.Hairline,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                                        RoundedCornerShape(10.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_close),
                                    contentDescription = "Remove $title from My List",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }

                    // Key badges row: Rating, Quality, Language, Downloaded
                    if (rating != null || quality != null || !languageLabel.isNullOrBlank() || isDownloaded) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clearAndSetSemantics { },
                        ) {
                            rating?.let { r ->
                                Row(
                                    modifier = Modifier
                                        .clip(RaddTokens.Shape.Xs)
                                        .background(RaddSignalGold.copy(alpha = 0.14f))
                                        .border(
                                            RaddTokens.Border.Glass,
                                            RaddSignalGold.copy(alpha = 0.40f),
                                            RaddTokens.Shape.Xs,
                                        )
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "\u2605 $r",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = brandSp(11),
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = RaddSignalGold,
                                        maxLines = 1,
                                    )
                                }
                            }
                            quality?.let { q ->
                                Text(
                                    text = q,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = brandSp(11),
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RaddTokens.Shape.Xs)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(
                                            RaddTokens.Border.Glass,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                            RaddTokens.Shape.Xs,
                                        )
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                            languageLabel?.takeIf { it.isNotBlank() }?.let { lang ->
                                Text(
                                    text = lang,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = brandSp(11),
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RaddTokens.Shape.Xs)
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
                                        .border(
                                            RaddTokens.Border.Glass,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                            RaddTokens.Shape.Xs,
                                        )
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                            if (isDownloaded) {
                                Row(
                                    modifier = Modifier
                                        .clip(RaddTokens.Shape.Xs)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                        .border(
                                            RaddTokens.Border.Glass,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                            RaddTokens.Shape.Xs,
                                        )
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_action_check),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.poster_downloaded),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = brandSp(11),
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // Year, Type, Seasons, Subtitles & Genres
                    if (primarySpecsLine.isNotBlank()) {
                        Text(
                            text = primarySpecsLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                    }
                    if (!genresText.isNullOrBlank()) {
                        Text(
                            text = genresText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                    }

                    // Watch progress bar + episode/time remaining footer
                    if (progressFraction != null || !progressLabel.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clearAndSetSemantics { },
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            progressFraction?.let { frac ->
                                val barFrac by animateFloatAsState(
                                    targetValue = frac.coerceIn(0f, 1f),
                                    animationSpec = if (reduceMotion) snap() else RaddMotion.defaultSpatial(),
                                    label = "myListCardProgress",
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(RaddTokens.ProgressBar.Standard)
                                        .clip(RaddTokens.Shape.Pill)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(barFrac)
                                            .fillMaxHeight()
                                            .clip(RaddTokens.Shape.Pill)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                            }
                            progressLabel?.let { label ->
                                val displayLabel = progressLabelForFontScale(
                                    label,
                                    LocalDensity.current.fontScale,
                                )
                                Text(
                                    text = displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal const val MyListFilterRowTag = "myListFilterRow"
internal const val MyListSortButtonTag = "myListSortButton"

@Composable
internal fun MyListFilterRow(
    filter: MyListFilter,
    sort: ListSort,
    onFilter: (MyListFilter) -> Unit,
    onSort: (ListSort) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        // Connected segmented pill track for All / Movies / Series
        Row(
            modifier = Modifier
                .weight(1f)
                .testTag(MyListFilterRowTag)
                .clip(RaddTokens.Shape.Input)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(
                    RaddTokens.Border.Hairline,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                    RaddTokens.Shape.Input,
                )
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MyListFilter.entries.forEach { entry ->
                val selected = entry == filter
                val bgColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = tween(durationMillis = 180),
                    label = "myListSegmentBg",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 180),
                    label = "myListSegmentFg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = RaddTokens.Touch.MinTarget)
                        .clip(RoundedCornerShape(9.dp))
                        .background(bgColor)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onFilter(entry) },
                        )
                        .testTag("myListFilterChip_${entry.name}")
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = if (fontScale > 1.2f) brandSp(12) else brandSp(13),
                        ),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Sleek tonal Sort pill button (48dp touch height)
        Box(
            modifier = Modifier
                .heightIn(min = RaddTokens.Touch.MinTarget)
                .clip(RaddTokens.Shape.Input)
                .testTag(MyListSortButtonTag)
                .clickable(role = Role.Button) {
                    onSort(nextSort(sort))
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = "Sort by ${sort.label}, tap to change"
                },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RaddTokens.Shape.Input)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
                    .border(
                        RaddTokens.Border.Hairline,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RaddTokens.Shape.Input,
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_sort),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = sort.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** L1 (round 2): the sort button cycles the order — one tap, no sheet. */
fun nextSort(sort: ListSort): ListSort = when (sort) {
    ListSort.RECENT -> ListSort.TITLE
    ListSort.TITLE -> ListSort.UNWATCHED
    ListSort.UNWATCHED -> ListSort.RECENT
}

/**
 * L4 (round 2): the inline rails-retry card — a failed trending/recent
 * load never strands the viewer with a silently missing rail. The card
 * says what failed and offers the retry, on the same tonal surface the
 * designed empty states use. Internal so the mockup test can pin the
 * retry without the Hilt ViewModel.
 */
internal const val MyListRailsRetryTag = "myListRailsRetry"

@Composable
internal fun MyListRailsErrorCard(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = RaddTokens.Space.Gutter,
                vertical = RaddTokens.Space.Sm,
            )
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(RaddTokens.Space.Lg),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Text(
            text = stringResource(R.string.mylist_rails_failed_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.mylist_rails_failed_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = onRetry,
            modifier = Modifier.testTag(MyListRailsRetryTag).heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.mylist_rails_retry)) }
    }
}

/**
 * My List review (Nov 2026): the empty state no longer claims the whole
 * screen. Robo run 8's shape — [EmptyState] with `weight(1f)` — centred
 * the heart and message in a tall void and pushed the rail to the bottom
 * edge; the empty state now wraps its own content (`fillScreen = false`,
 * no weight), so the rail pulls up directly underneath it. The remaining
 * space below the rail is the end of the content, not a void in the
 * middle of it. Internal so MyListEmptyContentTest can pin it without the
 * Hilt ViewModel.
 */
@Composable
internal fun MyListEmptyContent(
    popular: List<Post>,
    onPostClick: (Post) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The trending load is still in flight: the rail skeleton stands in
     * for the three tiles, so the empty message never names a heart that
     * is not on screen yet — and a failed load settles to no rail at all
     * instead of holding the skeleton forever.
     */
    popularLoading: Boolean = false,
    isFavorite: (Post) -> Boolean = { false },
    onToggleFavorite: ((Post) -> Unit)? = null,
    /**
     * A4-F5: the empty state's primary way out — the filled "Browse
     * Titles" button under the copy, to Home (wired in NavGraph, round 2:
     * the brief's "Browse" goes to Home, not Search). The copy alone
     * ("tap the heart…") sent the viewer hunting for a title to save
     * with no way to reach one.
     */
    onBrowseClick: () -> Unit = {},
    /** A4-F5: the second discovery rail — freshest titles, below Trending. */
    recent: List<Post> = emptyList(),
    /** L4 (round 2): the rail load failed — show the inline retry. */
    railsLoadFailed: Boolean = false,
    /** L4 (round 2): the inline retry tap. */
    onRetryRails: () -> Unit = {},
    /** L2 (round 2): the downloaded-copy ids, for the rail badges. */
    downloadedPostIds: Set<Int> = emptySet(),
    /**
     * Round 6 (§4): the shared-element scopes — passed to the rails'
     * PosterCards so a rail poster can fly to the Detail hero. Null
     * until the infra wires the SharedTransitionLayout.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    // A4-F5 fixup: same scroll as the hidden branch — the message, the
    // Browse button and two rails no longer fit one phone screen, and the
    // second rail is the point of the slice, so it must be reachable.
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        EmptyState(
            title = "Your list is empty",
            message = stringResource(R.string.mylist_empty_message),
            icon = { MyListEmptyHeartIcon() },
            fillScreen = false,
            modifier = Modifier.fillMaxWidth(),
            action = {
                Button(
                    shape = RaddTokens.Shape.Pill,
                    onClick = onBrowseClick,
                    // The primary way out gets the 48dp floor every other
                    // control on this screen already has, and the shared
                    // browse tag the hidden state's button already carries
                    // — the two branches never render together.
                    modifier = Modifier.testTag(MyListBrowseButtonTag).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.mylist_browse_titles)) }
            },
        )
        if (popular.isNotEmpty()) {
            PopularRow(
                popular = popular,
                onPostClick = onPostClick,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                downloadedPostIds = downloadedPostIds,
                // The loaded grid's contentPadding already leaves 34dp
                // below its last row; the empty state's Column has no such
                // padding, so the rail carries its own — the cards sit
                // clear of the bottom nav instead of tight against it.
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        } else if (popularLoading) {
            // No ghost rail while discovery loads — empty state stays clean.
        } else if (railsLoadFailed) {
            // L4 (round 2): the rails failed and there is nothing to show
            // — the retry card stands where the rail would have been.
            MyListRailsErrorCard(
                onRetry = onRetryRails,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
        // A4-F5: the second discovery rail, below Trending. The choice over
        // vertically centring the empty-state block: the Nov 2026 review
        // deliberately un-centred it (a weight(1f) EmptyState pushed the
        // rail to the bottom edge), and centring would only split the same
        // void top and bottom on a tall phone. A second rail fills the
        // space with something worth tapping instead, in the screen's own
        // rail pattern. It renders only when the load produced titles; a
        // failed load settles to no second rail, like the first.
        if (recent.isNotEmpty()) {
            PopularRow(
                popular = recent,
                onPostClick = onPostClick,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                downloadedPostIds = downloadedPostIds,
                titleRes = R.string.mylist_recent_title,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

/**
 * My List review (Nov 2026): the empty-state heart, jade in a jade-tinted
 * rounded-square container (Stitch). The old heart was coral
 * (`colorScheme.secondary`) — an error colour next to the jade My List
 * tab, and the opposite of what "tap the heart to save" should look like.
 * Shared by both empty states (the hidden-notice variant and the empty
 * content) so the two never drift apart again.
 */
@Composable
private fun MyListEmptyHeartIcon() {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        // S8 (round 2): the last Material default icon on this screen — the
        // heart outline is the house tab glyph (ic_tab_my_list), the
        // same stroke style as the tab icons. The tint recolors the
        // stroke; the shape is the Material heart path.
        Icon(
            painter = painterResource(R.drawable.ic_tab_my_list),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp),
        )
    }
}

/**
 * Three titles for an empty list — the server's own trending order (most
 * prints and mirrors first), not this viewer's history and not a popularity
 * claim: the ledger has no play counts. A tap opens the title; the heart
 * on the poster saves it without leaving the screen (the same toggle
 * Detail and Home use — [PosterCard]'s TopStart heart, filled jade once
 * saved). The heart is the toggle the empty-state message names ("tap the
 * heart"), so the rail finally has the control its own copy promises.
 * The rail title is viewer copy, not ledger jargon: "Most copies" read
 * like warehouse inventory.
 */
@Composable
internal fun PopularRow(
    popular: List<Post>,
    onPostClick: (Post) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    isFavorite: (Post) -> Boolean = { false },
    onToggleFavorite: ((Post) -> Unit)? = null,
    /** L2 (round 2): the downloaded-copy ids, for the rail badges. */
    downloadedPostIds: Set<Int> = emptySet(),
    modifier: Modifier = Modifier,
    // A4-F5: the rail's heading is a parameter now — the Trending rail
    // keeps its title, the second rail says "Recently Added". The default
    // is the Trending copy, so the loaded grid's starter shelf is unchanged.
    // Screen audit #5 (Nov 2026): neither rail carries a subtitle any
    // more — the Trending one was already dropped in dev-cleanup, and
    // "New titles in the catalog" restated "Recently Added" the same way.
    // A rail heading names the rail; a second line under it says nothing
    // the title does not.
    titleRes: Int = R.string.mylist_popular_title,
    /**
     * Round 6 (§4): the shared-element scopes — passed to each rail
     * PosterCard so a rail poster can fly to the Detail hero. Null
     * until the infra wires the SharedTransitionLayout.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            popular.take(3).forEach { post ->
                PosterCard(
                    post = post,
                    onClick = { onPostClick(post) },
                    isInMyList = isFavorite(post),
                    onToggleMyList = onToggleFavorite?.let { toggle -> { toggle(post) } },
                    // L2 (round 2): a downloaded rail title wears the
                    // badge too — the rail is where the viewer saves
                    // from, so a copy already on the device says so here.
                    isDownloaded = downloadedPostIds.contains(post.id),
                    // P1-3 (B-10): same reservation as the grid above —
                    // a badge may land on any tile in this rail.
                    reserveBadgeSlot = true,
                    // The 3-up cells are too narrow for a three-segment
                    // line — it truncated to "S..." on every card. The
                    // meta line is year · rating only now, so it fits.
                    // UI/UX audit Library #2 (Nov 2026): the caption is
                    // one line, so "Salaar: Part 1 – Ceasefire" truncated
                    // mid-word to "Salaar: Part 1 – …" while the in-card
                    // title already ran to two lines. The search grid
                    // already passes 2 for the same reason (PosterCard
                    // titleMaxLines) — the 3-up rail does the same, so
                    // the caption reads whole and every rail card stays
                    // the same height as its neighbours.
                    // Poster-first: the poster leads, the small secondary
                    // title under it wraps to two lines for real (never
                    // mid-word ellipsis on line one), and the reserved
                    // two-line slot keeps every rail card uniform.
                    titleMaxLines = 2,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}


/**
 * 3797 Lane D: grid identity is the work, not the row id — v2 saved
 * rows can share id 0 / negative sentinels, and duplicate LazyGrid
 * keys crash/reuse the wrong tile (poster of another title).
 */
internal fun myListTileKey(post: Post): String =
    post.workRef?.takeIf { it.isNotBlank() }
        ?: "post:${post.id}:${post.displayTitle.lowercase()}:${post.year ?: 0}"
