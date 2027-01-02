package com.raddstream.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.PanelBroadcast
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.listKey
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.currentCalendarYear
import com.raddstream.app.network.models.isFutureRelease
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.CenteredMockupDialog
import com.raddstream.app.ui.components.ContinueWatchingCard
import com.raddstream.app.ui.components.continueCardWidthDp
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.components.ErrorState
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.HeroCarousel
import com.raddstream.app.ui.components.PanelAdCard
import com.raddstream.app.ui.components.HeroSkeleton
import com.raddstream.app.ui.components.OfflineBanner
import com.raddstream.app.ui.components.InlineLoadFailure
import com.raddstream.app.ui.components.MediaRail
import com.raddstream.app.ui.components.PosterCard
import com.raddstream.app.ui.components.PosterRailSkeleton
import com.raddstream.app.ui.components.RaddChip
import com.raddstream.app.ui.components.RaddChipStyle
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.SectionHeader
import com.raddstream.app.ui.components.SeeAllButton
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.components.heroRankedSlides
import com.raddstream.app.ui.components.heroSlidesWithUsableArt
import com.raddstream.app.ui.components.homeRailPrefetchUrls
import com.raddstream.app.ui.components.prefetchHeroArt
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsEvent
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.ui.components.prefetchPosterArt
import com.raddstream.app.ui.components.LocalTabSwipeGuard
import com.raddstream.app.ui.components.TabSwipeGuard
import com.raddstream.app.ui.components.blockParentTabSwipe
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.viewmodel.GenreFilter
import com.raddstream.app.viewmodel.IndustryFilter
import com.raddstream.app.viewmodel.LanguageFilter
import com.raddstream.app.ui.theme.RaddHomeCategoryPalettes
import com.raddstream.app.ui.theme.RaddMockupCrownGold
import com.raddstream.app.ui.theme.RaddMockupMuted
import com.raddstream.app.ui.theme.RaddMockupRankInk
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddStreamMark
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.update.InAppUpdate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import com.raddstream.app.viewmodel.HomeFilter
import com.raddstream.app.viewmodel.HomeTabFilters
import com.raddstream.app.viewmodel.nextHomeTab
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.HomeUiState
import com.raddstream.app.viewmodel.LiveTvViewModel
import com.raddstream.app.viewmodel.ResumeTile
import com.raddstream.app.viewmodel.HomeViewModel
import com.raddstream.app.viewmodel.continueWatchingMatchFor
import com.raddstream.app.viewmodel.filteredHomeSections
import com.raddstream.app.viewmodel.homeFilterMatchesPost
import com.raddstream.app.viewmodel.homeSyncLine
import com.raddstream.app.viewmodel.selectHeroSection
import com.raddstream.app.viewmodel.dropEmptyHomeRails
import com.raddstream.app.viewmodel.visibleHomeRows

/** Slides in the hero banner. Six is enough to feel like a rail, few enough that the
 *  auto-advance cycle does not outlast attention. */
private const val HERO_LIMIT = 5 // b3753 exact-copy: 5 dots

/**
 * UI/UX audit #1 (Nov 2026): the hero is for discovery, not resume — a
 * title already in Continue Watching never headlines the hero, so the top
 * slot stops repeating the card directly above it. The exclusion is by
 * work identity (one film filed twice has two row ids), and it happens
 * BEFORE the take, so the rail backfills from its own later rows instead
 * of showing a shorter hero. Pure, so the exclusion is testable without
 * a composition.
 */
internal fun heroItemsExcludingContinueWatching(
    heroSection: HomeSection?,
    continueWatching: List<ResumeTile>,
    heroMax: Int,
    currentYear: Int = currentCalendarYear(),
    todayMonth: Int = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1,
    todayDay: Int = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH),
): List<Post> {
    if (heroSection == null || heroMax <= 0) return emptyList()
    // Revyl 3407 (11 Dec 2026): the same twin-blindness as the rail
    // dedupe — one film filed under two different work refs never
    // matched on the ref key alone. Both keys seed the exclusion, so a
    // hero twin of a Continue Watching title is dropped on title + year
    // even when its ref differs.
    val cwKeys = continueWatching.flatMapTo(HashSet()) {
        listOf(
            UserWords.workKey(it.post.workRef, it.post.displayTitle, it.post.year),
            UserWords.titleYearKey(it.post.displayTitle, it.post.year),
        )
    }
    // 3487 (Blue Box blank hero): only rows with real art headline -
    // missing/placeholder/logo-only art (and bundled-seed-only rows
    // when remote art exists) are excluded BEFORE the cap, so the
    // rail backfills with sharp slides instead of a blank placeholder
    // rotating forever. See heroSlidesWithUsableArt.
    // b3729: rank before the cap — Hindi/proven/complete slides lead,
    // blank/raw-metadata slides never headline (heroRankedSlides).
    return heroRankedSlides(
        heroSlidesWithUsableArt(
            heroSection.items.filterNot {
                // APK4761: future-dated titles never headline —
                // announced is not released. They keep their
                // ordinary rails; the hero backfills behind them.
                isFutureRelease(
                    it.year, it.seasonYear, it.releaseDate,
                    currentYear, todayMonth, todayDay,
                ) ||
                    UserWords.workKey(it.workRef, it.displayTitle, it.year) in cwKeys ||
                    UserWords.titleYearKey(it.displayTitle, it.year) in cwKeys
            },
        ),
    ).distinctBy { UserWords.titleYearKey(it.displayTitle, it.year) + "|" + (it.openSeason ?: it.seasonNumber ?: 0) }.take(heroMax)
}

/**
 * Header language tab tapped on another screen: NavGraph's headerTab
 * writes the choice to the `home_filter` prefs and returns to the
 * retained Home, whose rememberSaveable filterName restores the OLD
 * chip (its initializer never re-runs), so the tap was silently
 * ignored. On each entry to Home the stored choice wins over the
 * retained one; a missing/invalid stored value keeps the retained
 * chip (nothing was chosen elsewhere). Pure.
 */
internal fun homeFilterNameOnReturn(retainedName: String, storedName: String?): String =
    storedName?.takeIf { name -> HomeFilter.entries.any { it.name == name } } ?: retainedName

/**
 * APK4634 Urdu truth: a named-language chip (Hindi/Urdu/Punjabi) must
 * headline that language's own server pool, never generic-rail titles
 * that merely match the predicate (the Urdu hero stayed Dual/EN-Sub
 * while the Urdu row below was right). Pool still loading / empty =
 * no hero section at all (skeleton, then the row), never a stale hero
 * from another language. Other chips keep the shown-rows pool. Pure.
 */
internal fun heroSectionForFilter(
    filter: HomeFilter,
    heroSection: HomeSection?,
    shownRows: List<HomeSection>,
    languagePoolSection: HomeSection?,
): HomeSection? = when {
    filter == HomeFilter.All -> heroSection
    com.raddstream.app.viewmodel.homeLanguageWireValue(filter) != null -> {
        val items = languagePoolSection?.items.orEmpty()
            .filter { homeFilterMatchesPost(it, filter) }
        if (items.isEmpty()) null
        else (heroSection ?: languagePoolSection)?.copy(items = items)
    }
    else -> {
        // Lane6 Series blank: heroSection can be null (no curated hero
        // rail) while rails hold plenty of Series titles — synthesize
        // the featured pool from every rail instead of 1/0 featured.
        val items = shownRows.flatMap { it.items }
            .filter { homeFilterMatchesPost(it, filter) }
            .distinctBy { UserWords.titleYearKey(it.displayTitle, it.year) }
        val base = heroSection ?: shownRows.firstOrNull()
        if (items.isEmpty() || base == null) null else base.copy(items = items)
    }
}

/**
 * APK4634: "No active shows" is an All-feed line only. Under a filter
 * the Continue Watching list is narrowed by that filter, so its
 * emptiness says nothing about active shows — painting the line above
 * a live Urdu row read as an error over real content. Pure.
 */
internal fun startWatchingPlaceholderVisible(
    filter: HomeFilter,
    isFatal: Boolean,
    continueWatchingEmpty: Boolean,
    anyVisible: Boolean,
    hasWatchHistory: Boolean,
    kidsMode: Boolean,
): Boolean = filter == HomeFilter.All && !isFatal && continueWatchingEmpty &&
    anyVisible && hasWatchHistory && !kidsMode

/** APK4757: first load with no sections yet must paint rail
 * skeletons (New Releases above the fold), never a blank page
 * under the hero. Settled empty keeps its empty state. Pure. */
internal fun homeRailSkeletonVisible(
    rowsEmpty: Boolean,
    isFatal: Boolean,
    anySectionLoading: Boolean,
    hasLoadedHome: Boolean,
    isRefreshing: Boolean,
): Boolean = rowsEmpty && !isFatal &&
    (anySectionLoading || isRefreshing || !hasLoadedHome)

/** APK4634: Browse header with zero chips is an empty black row. Pure. */
internal fun browseSectionVisible(chipCount: Int): Boolean = chipCount > 0

/**
 * Lane6 first paint: hero skeleton whenever featured art has not
 * landed and Home is still loading / refreshing / has no sections
 * yet — never a bare black page. A settled empty catalog (loaded,
 * no loading) shows its empty/fatal state instead of skeleton
 * forever. Pure.
 */
internal fun homeHeroSkeletonVisible(
    heroEmpty: Boolean,
    isFatal: Boolean,
    anySectionLoading: Boolean,
    languagePoolLoading: Boolean,
    hasLoadedHome: Boolean,
    isRefreshing: Boolean,
): Boolean = heroEmpty && !isFatal &&
    (anySectionLoading || languagePoolLoading || isRefreshing ||
        !hasLoadedHome)

/**
 * Lane6 MovieBox swipe: swipe LEFT = next tab, RIGHT = previous,
 * one consistent rule. A hero/rail row that can still scroll wins
 * the gesture (its consumed drag suppresses the tab change); only
 * overscroll past the row edge, or a clear swipe on non-row area,
 * changes tab. Vertical-dominant drags never change tab. Pure.
 */
internal fun homeTabSwipeTarget(
    selected: HomeFilter,
    totalDx: Float,
    totalDy: Float,
    childConsumedX: Float,
    edgeOverscrollX: Float,
): HomeFilter {
    // Nested horizontal scrollers (hero, poster rails, categories, networks,
    // continue watching, live TV) always win: any consumed drag or overscroll
    // suppresses tab switching so scrolling a rail never changes tabs.
    if (abs(childConsumedX) > 8f || abs(edgeOverscrollX) > 8f) return selected
    // Require a deliberate, strongly horizontal swipe (never vertical scroll).
    if (abs(totalDx) < 140f || abs(totalDx) <= abs(totalDy) * 1.6f) return selected
    val idx = HomeV4Tabs.indexOf(selected)
    if (idx < 0) return selected
    return when {
        totalDx < 0f -> HomeV4Tabs[(idx + 1).coerceAtMost(HomeV4Tabs.lastIndex)]
        totalDx > 0f -> HomeV4Tabs[(idx - 1).coerceAtLeast(0)]
        else -> selected
    }
}


/**
 * Home v4 exact mockup tabs, in mockup order: Trending / Movies /
 * Series / Asian / Anime / Live TV. Trending is the All feed under
 * its mockup name; Live TV is a destination door, not a filter, so
 * the swipe cycle runs over the five content tabs and a tap on
 * Live TV opens Live TV. Pure.
 */
internal val HomeV4Tabs: List<HomeFilter> = listOf(
    HomeFilter.All, HomeFilter.Movies, HomeFilter.Series,
    HomeFilter.Asian, HomeFilter.Anime,
)

internal fun homeV4TabLabel(filter: HomeFilter): String =
    if (filter == HomeFilter.All) "Trending" else filter.label

/** All six mockup tabs, Live TV door last. Pure. */
internal val HomeV4TabLabels: List<String> =
    HomeV4Tabs.map { homeV4TabLabel(it) } // approved tabs end Anime; Live TV bottom nav

/**
 * Tab slot share by label length. The old fixed 18dp gap + 14sp
 * labels needed ~394dp, so Live TV clipped at the right edge of a
 * 360dp phone (golden flaw, 25 Dec 2026). Sharing the full width by
 * label length gives every tab a slot wider than its word at 14sp
 * (Trending ~73dp, Live TV ~64dp of the 336dp inside 12dp margins),
 * so all six paint whole with no scrolling. Pure.
 */
internal fun homeV4TabWeight(label: String): Float =
    label.length.coerceAtLeast(5).toFloat()

/** APK4757: at large font the six weighted slots collide (14sp at
 * 1.3x+ in a fixed 34dp row, softWrap off). Past this scale the
 * tab row scrolls with intrinsic tab widths instead. Pure. */
internal fun homeTabsScroll(fontScale: Float): Boolean = fontScale > 1.15f

/** One tab's slot width inside the 12dp side margins. Pure. */
internal fun homeV4TabSlotWidthDp(screenWidthDp: Int, label: String): Float {
    val totalWeight = HomeV4TabLabels.sumOf { homeV4TabWeight(it).toDouble() }.toFloat()
    return (screenWidthDp - 24).coerceAtLeast(0) * homeV4TabWeight(label) / totalWeight
}

/** Swipe LEFT = next mockup tab, RIGHT = previous, clamped. Pure. */
internal fun nextHomeV4Tab(selected: HomeFilter, dragX: Float): HomeFilter {
    val idx = HomeV4Tabs.indexOf(selected).coerceAtLeast(0)
    return when {
        dragX < -64f -> HomeV4Tabs[(idx + 1).coerceAtMost(HomeV4Tabs.lastIndex)]
        dragX > 64f -> HomeV4Tabs[(idx - 1).coerceAtLeast(0)]
        else -> selected
    }
}

/**
 * Best-target poster width: 124dp on a 360dp phone
 * (visible overlay measure, 25 Dec 2026), scaled by width on phones, the
 * existing medium/tablet steps above. Pure.
 */
internal fun homeV4PosterWidthDp(screenWidthDp: Int): Int = when {
    // Best target 4aa75d76 + smaller/smart: 124x186dp tall 2/3 at
    // 360dp, 2 full + peek; tablet grows a little, more posters.
    screenWidthDp >= 840 -> 140
    screenWidthDp >= 600 -> 124
    // APK4776 overlay: approved card ~98x147dp at 360 (2 full +
    // ~28dp peek); the 104dp card painted tall/narrow and clipped
    // the meta line against the next heading.
    else -> (screenWidthDp * 98 / 360).coerceIn(88, 112) // approved card 98dp at 360
}

/**
 * Home v4 exact mockup section slot. Lower paints first:
 * New Releases, Trending Now, [Continue Watching + Live Channels
 * ride between], Movies, Popular Series, Asian Dramas, Anime,
 * Top 10 Today, Because You Watched, extra real rails, Networks.
 * Classification reads the section's own key/type/sort/title --
 * never invented content: a slot with no real section simply
 * does not paint. Pure.
 */
internal fun homeV4SectionSlot(section: HomeSection): Int {
    // APK4740: panel rails arrive as "panel:<key>"; classify on the bare
    // key so a panel Series rail is Series, not an extra rail.
    val key = section.key.lowercase().removePrefix("panel:")
    val title = section.title.lowercase().trim()
    val type = section.type?.lowercase()?.trim()
    return when {
        key.startsWith("language:") -> 5
        // Top 10 before the trending-sort rule: the real top10 rail
        // carries sort="trending", so it painted as a second
        // "Trending Now" and Top 10 never showed (duplicate section).
        key.contains("top10") || key.contains("top_10") ||
            title.contains("top 10") -> 70
        key.contains("new_release") || title == "new releases" ||
            section.sort == "released" -> 10
        key.contains("trending") || key == "most_sources" ||
            key == "most-copies" || section.sort == "trending" ||
            title.contains("trending") || title == "most copies" -> 20
        key == "recent" || title == "recently added" -> 15
        section.relatedWorkId != null || section.forYou ||
            key.contains("because") || title.contains("because you") -> 80
        key.contains("anime") || type == "anime" || title == "anime" -> 60
        key.contains("asian") || key.contains("korean") ||
            key.contains("chinese") || key.contains("japanese") ||
            key.contains("kdrama") || key.contains("k-drama") ||
            title.contains("asian") -> 50
        // Complete/ongoing seasons are Series content, never a second
        // Series-category rail beside Popular Series.
        type in setOf("series", "complete_season", "ongoing_season", "miniseries", "tv") ||
            key in setOf("series", "season", "complete_series") ||
            title in setOf("series", "complete series", "popular series") -> 40
        type == "movie" || type == "film" || key == "movie" || title == "movies" -> 30
        key.contains("network") || title == "networks" -> 95
        else -> 85
    }
}

/** Mockup display title for a real section; other titles unchanged. Pure. */
internal fun homeV4DisplayTitle(section: HomeSection): String {
    val title = section.title.lowercase()
    return when (homeV4SectionSlot(section)) {
        10, 15 -> "New Releases"
        20 -> "Trending Now"
        30 -> "Movies"
        40 -> "Popular Series"
        50 -> "Asian Dramas"
        60 -> "Anime"
        70 -> "Top 10 Today"
        80 -> if (title.contains("because")) {
            // Mockup suffix kept: "Because You Watched Action" — suffix
            // from the real title after watched/watch, else real genre.
            val rawSuffix = section.title
                .substringAfter("Watched", "")
                .ifBlank { section.title.substringAfter("watched", "") }
                .ifBlank { section.title.substringAfter("Watch", "") }
                .ifBlank { section.title.substringAfter("watch", "") }
                .trim().trim(':', '-', '·', '|').trim()
            val suffix = rawSuffix.ifBlank {
                section.genre?.trim()?.replaceFirstChar { it.uppercase() }.orEmpty()
            }
            if (suffix.isBlank()) "Because You Watched"
            else "Because You Watched $suffix"
        } else section.title
        95 -> "Networks"
        else -> section.title
    }
}

/**
 * Mockup order, stable for equal slots. When both a released-sort
 * rail and a recently-added rail exist, recently-added keeps its
 * own name below Trending instead of painting a second
 * "New Releases" (no duplicate section titles). Pure.
 */
internal fun homeV4OrderedSections(
    rows: List<HomeSection>,
    panelOrder: List<String> = emptyList(),
): List<HomeSection> {
    // APK4740 duplicate sections: one rail per approved slot
    // (New Releases / Trending / Movies / Series / Asian / Anime /
    // Top 10 / Networks). Built-in + panel twins, most-copies +
    // top10 (both sort=trending), series + complete-season and
    // new-releases + recently-added each painted twice. The exact
    // canonical key wins, then a rail with real items, then first.
    // Distinct extra rails (regional, Because suffixes) keep their
    // place after Because, before Networks; exact display-title
    // twins still collapse.
    val canonicalKeys = mapOf(
        10 to listOf("new_releases", "new_release"),
        20 to listOf("trending", "most_sources", "most-copies"),
        30 to listOf("movie", "movies"),
        40 to listOf("series"),
        50 to listOf("asian"),
        60 to listOf("anime"),
        70 to listOf("top10", "top_10"),
        95 to listOf("networks", "network"),
    )
    fun rank(section: HomeSection, slot: Int): Int {
        val bare = section.key.lowercase().removePrefix("panel:")
        val exact = canonicalKeys[slot]?.indexOf(bare)?.takeIf { it >= 0 }
        // Real items beat an empty exact twin; exact key breaks ties.
        return (if (section.items.isEmpty()) 20 else 0) +
            (exact ?: 10) + (if (section.loading) 1 else 0)
    }
    val hasNewReleases = rows.any { homeV4SectionSlot(it) == 10 }
    val kept = mutableListOf<Triple<Int, Int, HomeSection>>()
    val slotWinner = mutableMapOf<Int, Int>() // slot -> index in kept
    val seenTitles = mutableSetOf<String>()
    rows.forEachIndexed { index, section ->
        var slot = homeV4SectionSlot(section)
        // Recently-added is the same shelf as New Releases; with no
        // released rail it takes that slot/name, never a second one.
        if (slot == 15) {
            if (hasNewReleases) return@forEachIndexed
            slot = 10
        }
        // Admin rename wins: a panel rail whose title is not the
        // backend default for its key keeps the operator's words;
        // default titles keep the mockup display title.
        val bareKey = section.key.lowercase().removePrefix("panel:")
        val defaultTitle = mapOf(
            "new_releases" to "New Releases", "trending" to "Trending",
            "movie" to "Movies", "series" to "Series",
            "anime" to "Anime", "hindi" to "Hindi",
            "asian" to "Asian Dramas", "top10" to "Top 10 Today",
        )[bareKey]
        val renamed = if (section.key.startsWith("panel:") &&
            defaultTitle != null &&
            !section.title.equals(defaultTitle, ignoreCase = true)
        ) section else section.copy(title = homeV4DisplayTitle(section))
        if (slot in canonicalKeys) {
            val existing = slotWinner[slot]
            if (existing == null) {
                slotWinner[slot] = kept.size
                kept += Triple(slot, index, renamed)
            } else if (rank(section, slot) < rank(kept[existing].third, slot)) {
                kept[existing] = Triple(slot, kept[existing].second, renamed)
            }
        } else {
            val titleKey = renamed.title.lowercase().trim()
            if (titleKey.isNotEmpty() && !seenTitles.add(titleKey)) return@forEachIndexed
            kept += Triple(slot, index, renamed)
        }
    }
    // Canonical slot winner above + approved mockup rule: no
    // duplicate section titles anywhere on one Home.
    // Admin order wins (Team4): panel rails paint in panel order
    // (explicit sectionOrderOverride first, else config input order),
    // built-in rails fill behind in mockup slot order. Dedupe above
    // still guarantees one rail per canonical slot.
    fun panelRank(section: HomeSection, index: Int): Int {
        if (!section.key.startsWith("panel:")) return Int.MAX_VALUE
        val bare = section.key.lowercase().removePrefix("panel:")
        val explicit = panelOrder.indexOfFirst {
            it.lowercase().removePrefix("panel:") == bare
        }
        return if (explicit >= 0) explicit else 1000 + index
    }
    return kept.sortedWith(
        compareBy(
            { panelRank(it.third, it.second) },
            { it.first },
            { it.second },
        ),
    ).map { it.third }
        .distinctBy { it.title.lowercase().trim() }
        // LazyColumn keys are rail:<key>; duplicate keys crash Home.
        .distinctBy { it.key }
}

/**
 * APK4740 category routing: a rail's See-all opens its own category.
 * Panel rails carry type=null and the season rail carries
 * complete_season, so passing section.type raw opened All/movies
 * from Popular Series. Pure: (browseType, sort, industry).
 */
internal fun homeRailBrowseRoute(section: HomeSection): Triple<String?, String?, String?> {
    val type = when (section.type) {
        "complete_season", "ongoing", "miniseries", "tv" -> "series"
        else -> section.type
    }
    return when {
        section.industry != null -> Triple(null, null, section.industry)
        else -> when (homeV4SectionSlot(section)) {
            10 -> Triple(type, section.sort ?: "released", null)
            20, 70 -> Triple(type, section.sort ?: "trending", null)
            30 -> Triple(type ?: "movie", section.sort, null)
            40 -> Triple(type ?: "series", section.sort, null)
            50 -> Triple(type, section.sort, "asian")
            60 -> Triple(type ?: "anime", section.sort, null)
            else -> Triple(type, section.sort, null)
        }
    }
}

internal fun homeV4IsTop10(section: HomeSection): Boolean =
    homeV4SectionSlot(section) == 70

/** Where a rail's See-all lands. Pure. */
internal data class HomeRailSeeAllDoor(
    val facet: Boolean,
    val genre: String? = null,
    val industry: String? = null,
    val language: String? = null,
)

/**
 * APK4740: a rail that was fetched by a server facet must See-all
 * into Search with that same facet — south_indian by industry=,
 * the Punjabi pool by language=punjabi (never industry=punjabi,
 * which Search cannot apply, and never Browse-all, which loses
 * the filter the viewer just picked). Ordinary rails keep Browse.
 */
internal fun homeRailSeeAllDoor(section: HomeSection): HomeRailSeeAllDoor = when {
    section.industry != null -> HomeRailSeeAllDoor(facet = true, industry = section.industry)
    section.language != null -> HomeRailSeeAllDoor(facet = true, language = section.language)
    section.genre != null -> HomeRailSeeAllDoor(facet = true, genre = section.genre)
    else -> HomeRailSeeAllDoor(facet = false)
}

/** One mockup Categories card and the door it opens. */
internal data class HomeCategory(
    val label: String,
    val filter: HomeFilter?,
    val genre: String? = null,
    val industry: String? = null,
)

/** Mockup Categories, exact order: All/Punjabi/Hindi/Urdu/Pakistan/Action. */
internal val HomeV4Categories: List<HomeCategory> = listOf(
    HomeCategory("All", HomeFilter.All),
    HomeCategory("Punjabi", HomeFilter.Punjabi),
    HomeCategory("Hindi", HomeFilter.HindiDubbed),
    HomeCategory("Urdu", HomeFilter.Urdu),
    HomeCategory("Pakistan", null, industry = "pakistani"),
    HomeCategory("Action", null, genre = "action"),
)

/**
 * Real poster art for a category card: first pool title that
 * actually matches the category, else null (the card then paints
 * its mockup gradient). Lane A: the old any-title fallback put
 * the same wrong poster on every category; a backdrop cropped
 * into the tall card was wrong art too — poster only. Pure.
 */
internal fun homeCategoryArtPost(
    pool: List<Post>,
    category: HomeCategory,
    excludeKeys: Set<String> = emptySet(),
): Post? {
    val withPoster = pool.filter {
        it.posterUrl?.isNotBlank() == true && it.listKey !in excludeKeys
    }
    return when {
        category.filter != null && category.filter != HomeFilter.All ->
            withPoster.firstOrNull { homeFilterMatchesPost(it, category.filter) }
        category.industry != null -> withPoster.firstOrNull {
            // List rows may carry country=PK with no industry wire;
            // that is still real Pakistan art, never a gradient.
            it.industry?.lowercase()?.contains(category.industry) == true ||
                it.industry?.lowercase()?.contains("pakistan") == true ||
                it.country?.trim()?.uppercase() in setOf("PK", "PAKISTAN")
        }
        category.genre != null -> withPoster.firstOrNull { post ->
            // Genre token, not substring: "Action" in "Action, Drama"
            // matches; a word merely containing the letters does not.
            post.genres?.lowercase()
                ?.split(',', '/', '|', '·')
                ?.any { it.trim() == category.genre } == true
        }
        else -> null
    }
}

/** APK4757: one poster must not wear every category card. Assign
 * distinct matching posters in card order; a category with no
 * distinct match keeps its gradient fallback. Pure. */
internal fun homeCategoryArtPosts(
    pool: List<Post>,
    categories: List<HomeCategory>,
): Map<String, Post?> {
    val used = mutableSetOf<String>()
    val usedArt = mutableSetOf<String>()
    return categories.associate { category ->
        // Distinct by work AND by poster URL: two rows sharing one
        // poster file must not wear two category cards.
        val distinctPool = pool.filter {
            it.posterUrl?.trim()?.lowercase() !in usedArt
        }
        val post = homeCategoryArtPost(distinctPool, category, used)
        post?.let {
            used += it.listKey
            it.posterUrl?.trim()?.lowercase()?.let { url -> usedArt += url }
        }
        category.label to post
    }
}

/** Category label size: long labels (Pakistan) shrink, never clip. Pure. */
internal fun homeCategoryLabelSp(label: String): Int =
    if (label.length > 6) 8 else 10

/**
 * Category label at large font: six weight-shared cards at 320dp are
 * ~43dp wide, so a 2.0x "Pakistan" at 9sp ellipsised. The painted
 * size shrinks as fontScale grows (effective size capped near the
 * 1.0x look); the spoken label is unchanged. Pure.
 */
internal fun homeCategoryLabelSp(label: String, fontScale: Float): Float {
    val base = homeCategoryLabelSp(label).toFloat()
    val scale = fontScale.coerceIn(1f, 2f)
    return base / (1f + (scale - 1f) * 0.72f)
}

/** Category card height grows a little at large font so the foot
 * label never rides the card edge. Pure, dp. */
internal fun homeCategoryCardHeightDp(fontScale: Float): Int =
    if (fontScale > 1.3f) 104 else 92

/**
 * Top-10 rank numeral size: "10" at the old 75sp hid behind its own
 * poster (39dp offset) and read as rank 1; large font blew it over
 * the rail. Single digits keep the giant look, 10 fits its slot,
 * fontScale is capped. Pure.
 */
internal fun homeTop10RankSp(rank: Int, fontScale: Float): Float {
    val base = if (rank >= 10) 38f else 64f
    return base / fontScale.coerceIn(1f, 1.6f)
}

/** Continue Watching paints only with a real thumb (backdrop or
 * poster); an art-less tile hid the whole rail instead of painting
 * a black empty card above the fold. Pure. */
internal fun homeContinueHasRealThumb(post: Post): Boolean =
    post.heroArtUrl != null || post.posterUrl?.isNotBlank() == true

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    onSearchClick: () -> Unit,
    /** The search bar's submit: a query goes straight to Search with it applied. */
    onSearchQuery: (String) -> Unit = { onSearchClick() },
    onPostClick: (Post) -> Unit = {},
    /** Session 121 (P-26): the hero's Watch Now — opens the title and starts it. */
    onWatchNowClick: (Post) -> Unit = onPostClick,
    /**
     * Home fix (Nov 2026): direct play — the rail tile's play button.
     * Opens Detail with autoplay, so the tap starts the title instead of
     * landing on the two buttons. The graph wires it to
     * [NavHostController.navigateToPost] with autoplay.
     */
    onPlayClick: (Post) -> Unit = {},
    /**
     * REA #4 (Netflix, Nov 2026): the "Play Something" shuffle — a weighted
     * random pick from the "For you" pool, opened and started at once. The
     * screen picks through the ViewModel; a null pick (no row yet) means
     * the button is never offered, so this callback never fires with
     * nothing behind it.
     */
    onPlaySomethingClick: (Post) -> Unit = {},
    onBrowseType: (String?, String?) -> Unit = { _, _ -> },
    /**
     * A facet chip's jump-off: the genre, industry and/or language to land
     * on Search with already applied. Null means "no filter of that kind".
     */
    onFacetSelected: (genre: String?, industry: String?, language: String?, network: String?) -> Unit = { _, _, _, _ -> },
    onSetupServerClick: () -> Unit = {},
    /**
     * S4(c) (2027 Home fix): the fatal error's tertiary action — the
     * Settings screen, where the server address and everything else about
     * the catalog lives. The graph wires it to the Settings route.
     */
    onOpenSettingsClick: () -> Unit = {},
    /**
     * P0-4 (2027 Home fix): the header avatar — Settings today, where the
     * account lives; the Profile hub (P0-1) takes this over. Defaults to
     * the Settings door, so the header needs no new NavGraph wiring.
     */
    onProfileClick: () -> Unit = onOpenSettingsClick,
    /**
     * Home v4 mockup premium crown. Integrator wires this to the
     * Premium/VipUpgrade route; until then it opens Profile, where
     * premium already lives -- never a dead tap.
     */
    onPremiumClick: () -> Unit = onProfileClick,
    /**
     * P0-2 (2027 Home fix): the Live TV rail's destination. NavGraph wires
     * this to Screen.LiveTv; until then it is a no-op and the rail still
     * renders its channels.
     */
    onLiveTvClick: () -> Unit = {},
    /** Rail tap plays the channel directly (NavGraph wires the player). */
    onPlayLiveChannel: (String, String) -> Unit = { _, _ -> },
    /**
     * Multimovies nav (13 Dec 2026): Downloads left the bottom bar
     * (Home/Movies/Series/My List/Search now) — the header download
     * icon is its door, so the feature is never lost.
     */
    onDownloadsClick: () -> Unit = {},
    onRankingClick: () -> Unit = {},
    onCollectionsClick: () -> Unit = {},
    /**
     * NV-1 (Dec 2026): the My List strip's "See all" — NavGraph wires
     * this to Screen.MyList. Null outside navigation (Paparazzi
     * previews, tests that do not wire it): no "See all", so the
     * goldens do not move.
     */
    onMyListClick: (() -> Unit)? = null,
    /** P0-2: the Live TV rail reads the existing Live TV data, cache-first. */
    liveTvViewModel: LiveTvViewModel = hiltViewModel(),
    /** The operator's hero knobs from the panel theme: 0 hides the hero slot. */
    heroMax: Int = HERO_LIMIT,
    /** Hero auto-slides every interval; touch/drag pauses and releases resume. */
    heroAutoplay: Boolean = true,
    /** 3797: 7 s floor (3 s rotated away before a tap landed). */
    heroIntervalMs: Long = 5_000L,
    /** MX #7 — Kids Lock: when on, Home shows only kid-appropriate rows
     *  (the state carries the filtered view) and wears the exit banner. */
    kidsMode: Boolean = false,
    /** MX #7: the banner's Exit — the graph raises the PIN dialog. */
    onExitKidsMode: () -> Unit = {},
    /** Bottom-tab re-tap counter: each bump scrolls Home to the top. */
    scrollToTopTick: Int = 0,
    viewModel: HomeViewModel = hiltViewModel(),
    /**
     * Round 6 motion infra: the shared-transition scopes the NavHost
     * passes in from its SharedTransitionLayout. Null outside navigation
     * (Paparazzi previews, tests) — sharedElement() calls no-op and the
     * screen renders exactly as before.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.onHomeVisible() }
    // P0-2: the Live TV rail's channels, from the existing Live TV data.
    val liveTvState by liveTvViewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Phase 7 (D1): one tap removes a Continue Watching tile; the way back is
    // the snackbar, not a dialog the viewer had to answer first. Dismissing
    // the snackbar without tapping Undo lets the removal stand.
    LaunchedEffect(state.removedResumeTitle) {
        val title = state.removedResumeTitle ?: return@LaunchedEffect
        val result = snackbarHostState.showRaddSnackbar(
            message = "Removed $title from Continue Watching",
            actionLabel = "Undo",
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoRemoveFromContinueWatching()
        } else {
            viewModel.clearRemovedResumeNotice()
        }
    }

    // Owner 28 Dec 2026: Play app-update removed; update dialog
    // opens the download page directly (direct APK app).

    // Mockup (Nov 2026): no top bar any more — the header (the centred
    // logo on its own; the check-in and Coin Wallet pills were removed
    // 2026-11-17 with coins and daily check-in) lives in HomeContent,
    // pinned above the scroll, so the Scaffold keeps only the snackbar. The refresh icon went
    // with the bar: it read as operator chrome, and a refresh control with
    // no label next to it is not a viewer control.
    // Home review (Nov 2026): the Scaffold adds NO window insets of its
    // own — its default contentWindowInsets would add the status bar to
    // contentPadding.top, and HomeContent already carries its own
    // statusBarsPadding(), so the bar was applied twice (measured on a
    // Pixel 5: logo top 106dp against ~30dp for one inset). The outer
    // NavGraph Scaffold already owns the bottom inset (nav bar).
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        val forcedUpdate = state.updateNotice?.takeIf { it.required }
        if (forcedUpdate != null) {
            // Forced update: blocking screen, no catalog behind it.
            // Only reachable on a sane https config (AppUpdate.from
            // fail-safe); bad config never lands here.
            ForcedUpdateScreen(
                message = forcedUpdate.message,
                sizeBytes = forcedUpdate.sizeBytes,
                modifier = Modifier.padding(contentPadding),
                onUpdateNow = {
                    InAppUpdate.startUpdate(
                        context = context,
                        downloadUrl = forcedUpdate.url,
                        onDownloadOpened = {},
                    )
                },
            )
            return@Scaffold
        }
        HomeContent(
            // 3694 Kids hard wall: the graph already knows Kids Mode
            // (MainActivity gates on it) while this ViewModel's flag
            // starts false until DataStore emits — that first frame
            // painted adult rails/hero in Kids. OR the known flag in;
            // exiting stays fail-closed until the VM catches up.
            state = if (kidsMode && !state.kidsMode) state.copy(kidsMode = true) else state,
            modifier = Modifier.padding(contentPadding),
            heroMax = heroMax,
            heroAutoplay = heroAutoplay,
            heroIntervalMs = heroIntervalMs,
            onPostClick = { post -> DiagnosticsBus.recordScreenAction("home", "card-tap", "type=${post.contentType}"); onPostClick(post) },
            onWatchNowClick = { post -> DiagnosticsBus.recordScreenAction("home", "hero-watch-tap"); onWatchNowClick(post) },
            onPlayClick = { post -> DiagnosticsBus.recordScreenAction("home", "rail-play-tap"); onPlayClick(post) },
            // REA #4: the shuffle lives on the "For you" row header — the
            // pool it draws from — and only while the row exists. A null
            // pick hides the button; the callback fires only with a title.
            onPlaySomething = { viewModel.playSomething()?.let(onPlaySomethingClick) },
            onBrowseType = { a, b -> DiagnosticsBus.recordScreenAction("home", "browse-tap", "hasType=${a != null} hasFacet=${b != null}"); onBrowseType(a, b) },
            onFacetSelected = { g, i, l, n -> DiagnosticsBus.recordScreenAction("home", "facet-tap", "genre=${g != null} industry=${i != null} language=${l != null} network=${n != null}"); onFacetSelected(g, i, l, n) },
            onSetupServerClick = onSetupServerClick,
            onOpenSettingsClick = onOpenSettingsClick,
            onSearchClick = { DiagnosticsBus.recordScreenAction("home", "search-tap"); onSearchClick() },
            onProfileClick = { DiagnosticsBus.recordScreenAction("home", "profile-tap"); onProfileClick() },
            onPremiumClick = onPremiumClick,
            onLiveTvClick = { DiagnosticsBus.recordScreenAction("home", "live-tap"); onLiveTvClick() },
            onPlayLiveChannel = { streamId, title ->
                // Same tap contract as the Live TV grid: dead channels
                // re-check first, alive ones warm + stage HLS, then play.
                val channel = liveTvState.channels.firstOrNull { it.streamId == streamId }
                if (channel != null && channel.id in liveTvState.deadChannelIds) {
                    liveTvViewModel.recheckDeadChannel(channel) { id, name ->
                        liveTvViewModel.stageLiveChannel(id, channel.httpHeaders.orEmpty())
                        onPlayLiveChannel(id, name)
                    }
                } else {
                    channel?.let { liveTvViewModel.warmChannel(it) }
                    liveTvViewModel.stageLiveChannel(streamId, channel?.httpHeaders.orEmpty())
                    onPlayLiveChannel(streamId, title)
                }
            },
            onDownloadsClick = { DiagnosticsBus.recordScreenAction("home", "downloads-tap"); onDownloadsClick() },
            onRankingClick = onRankingClick,
            onCollectionsClick = onCollectionsClick,
            onMyListClick = onMyListClick,
            liveTvChannels = liveTvState.channels,
            liveTvFavoriteIds = liveTvState.favoriteChannelIds,
            liveTvDeadChannelIds = liveTvState.deadChannelIds,
            onToggleLiveTvFavorite = { liveTvViewModel.toggleFavorite(it) },
            onLiveTvRailVisible = { liveTvViewModel.ensureLoaded() },
            kidsMode = kidsMode,
            onExitKidsMode = onExitKidsMode,
            scrollToTopTick = scrollToTopTick,
            initialScrollIndex = viewModel.homeScrollIndex,
            initialScrollOffset = viewModel.homeScrollOffset,
            onScrollPositionChanged = viewModel::rememberHomeScroll,
            initialEnteredRailKeys = viewModel.enteredRailKeysSnapshot(),
            onEnteredRailKey = viewModel::rememberEnteredRailKey,
            onRefresh = { DiagnosticsBus.recordScreenAction("home", "refresh"); viewModel.refresh() },
            onRetrySection = viewModel::retrySection,
            onDismissBroadcast = { viewModel.dismissBroadcast(it) },
            onToggleFavorite = { DiagnosticsBus.recordScreenAction("home", "my-list-toggle"); viewModel.toggleFavorite(it) },
            onRemoveFromContinueWatching = { DiagnosticsBus.recordScreenAction("home", "continue-remove"); viewModel.removeFromContinueWatching(it) },
            onDismissTrialNote = viewModel::dismissTrialNote,
            onVisibleRows = viewModel::prewarmHomeVisibleRows,
            onLanguageFilter = viewModel::ensureLanguagePool,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )

        state.updateNotice?.let { update ->
            AppUpdateDialog(
                required = update.required,
                message = update.message,
                sizeBytes = update.sizeBytes,
                onUpdateNow = {
                    InAppUpdate.startUpdate(
                        context = context,
                        downloadUrl = update.url,
                        onDownloadOpened = { viewModel.dismissUpdate() },
                    )
                },
                onDismiss = viewModel::dismissUpdate,
            )
        }
    }
}

/**
 * The Home page content, stateless: everything the scrollable column shows,
 * driven by [HomeUiState] plus callbacks. HomeScreen owns the ViewModel, the
 * Scaffold, the snackbar and the update dialog; this owns the layout, so it
 * can be rendered in Paparazzi from fake state with no ViewModel, no
 * navigation and no network. Behaviour is unchanged — this is a pure move
 * of the Column body out of HomeScreen (2026-11-15).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    state: HomeUiState,
    modifier: Modifier = Modifier,
    heroMax: Int = HERO_LIMIT,
    /** Hero auto-slides every interval; touch/drag pauses and releases resume. */
    heroAutoplay: Boolean = true,
    /** 3797: 7 s floor — see [HomeScreen] above. */
    heroIntervalMs: Long = 5_000L,
    onPostClick: (Post) -> Unit = {},
    onWatchNowClick: (Post) -> Unit = onPostClick,
    /**
     * Home fix (Nov 2026): direct play — the rail tile's play button.
     * Opens Detail with autoplay, so the tap starts the title instead of
     * landing on the two buttons. Only the rail tiles pass it (via
     * [HomeRailSection]); everywhere else the tile stays a doorway.
     */
    onPlayClick: (Post) -> Unit = {},
    /**
     * REA #4: the "Play Something" shuffle, offered only on the "For you"
     * row header — the pool it draws from. Null everywhere else, so no
     * other rail grows a button that plays a title it did not pick.
     */
    onPlaySomething: (() -> Unit)? = null,
    onBrowseType: (String?, String?) -> Unit = { _, _ -> },
    onFacetSelected: (genre: String?, industry: String?, language: String?, network: String?) -> Unit = { _, _, _, _ -> },
    onSetupServerClick: () -> Unit = {},
    /**
     * S4(c) (2027 Home fix): the fatal error's tertiary action — the
     * Settings screen. Passed through from [HomeScreen].
     */
    onOpenSettingsClick: () -> Unit = {},
    /**
     * P0-4: the header's search glyph — the Search tab (HomeScreen's
     * onSearchClick, wired by NavGraph). P1-2: the glyph deep-links into
     * a focused search field (keyboard up on entry); the tab tap keeps
     * the plain, unfocused route.
     */
    onSearchClick: () -> Unit = {},
    /** P0-4: the header avatar — see [HomeScreen.onProfileClick]. */
    onProfileClick: () -> Unit = {},
    /** Home v4 premium crown — see [HomeScreen.onPremiumClick]. */
    onPremiumClick: () -> Unit = onProfileClick,
    /** P0-2: the Live TV rail's destination — see [HomeScreen.onLiveTvClick]. */
    onLiveTvClick: () -> Unit = {},
    /** Rail tap: play the channel (streamId, title) without the list. */
    onPlayLiveChannel: (String, String) -> Unit = { _, _ -> },
    /** Header Downloads door — see [HomeScreen.onDownloadsClick]. */
    onDownloadsClick: () -> Unit = {},
    onRankingClick: () -> Unit = {},
    onCollectionsClick: () -> Unit = {},
    /**
     * NV-1 (Dec 2026): the My List strip's "See all" — see
     * [HomeScreen.onMyListClick]. Null outside navigation: no "See
     * all", so the goldens do not move.
     */
    onMyListClick: (() -> Unit)? = null,
    /** P0-2: the Live TV rail's channels, from [LiveTvViewModel]. */
    liveTvChannels: List<LiveTvChannel> = emptyList(),
    /** P0-2: the starred channel ids, so the rail's stars read live. */
    liveTvFavoriteIds: Set<Int> = emptySet(),
    /** NV-3 (Dec 2026): the learned-dead channel ids, so the rail's cards mark dead channels. */
    liveTvDeadChannelIds: Set<Int> = emptySet(),
    /** P0-2: the rail star's tap. */
    onToggleLiveTvFavorite: (Int) -> Unit = {},
    /**
     * Perf (Scope A): the Live TV rail item entered composition
     * (scrolled into/near view) — the first moment its channels are
     * actually needed, so the channel fetch waits for this instead
     * of running at Home entry. No-op in previews/tests.
     */
    onLiveTvRailVisible: () -> Unit = {},
    /** MX #7 — Kids Lock: the banner and the filtered view ride this flag. */
    kidsMode: Boolean = false,
    /** MX #7: the banner's Exit — the graph raises the PIN dialog. */
    onExitKidsMode: () -> Unit = {},
    scrollToTopTick: Int = 0,
    /** Retained scroll/entrance from the ViewModel (tab return). */
    initialScrollIndex: Int = 0,
    initialScrollOffset: Int = 0,
    onScrollPositionChanged: (Int, Int) -> Unit = { _, _ -> },
    initialEnteredRailKeys: Set<String> = emptySet(),
    onEnteredRailKey: (String) -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetrySection: (String) -> Unit = {},
    onDismissBroadcast: (Int) -> Unit = {},
    onToggleFavorite: (Post) -> Unit = {},
    onRemoveFromContinueWatching: (ResumeTile) -> Unit = {},
    onDismissTrialNote: () -> Unit = {},
    /** Predictive queue: visible rail + neighbours warm. */
    onVisibleRows: (List<HomeSection>, Int) -> Unit = { _, _ -> },
    /** Named-language chip: fetch that language's real titles (Urdu pool). */
    onLanguageFilter: (HomeFilter) -> Unit = {},
    /**
     * Round 6 (motion): the shared-element scopes — see [HomeScreen].
     * Both null by default; dormant until infra wires them.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    // Mockup (Nov 2026): the header replaces the M12 banner — one compact
    // row pinned above the scroll (the centred logo on its own, since the
    // check-in and Coin Wallet pills were removed 2026-11-17), and the
    // scroll starts under it. The body below keeps its indentation (it was
    // one Column deep); only the nesting changed. The Scaffold no longer
    // has a top bar, so the outer Column carries the status-bar inset
    // itself — without it the header would draw under the status bar.
    // The filter chips are UI-local state: they filter the rails already on
    // screen, so no ViewModel round-trip and no reload on a tap.
    // Panel design tokens: banner, section hide/order, feature gates.
    val design = com.raddstream.app.ui.theme.LocalAppDesign.current
    val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
    // Owner 24 Dec: language preference remembered across app opens.
    val filterContext = LocalContext.current
    val filterPrefs = remember(filterContext) {
        filterContext.getSharedPreferences("home_filter", android.content.Context.MODE_PRIVATE)
    }
    var filterName by rememberSaveable {
        mutableStateOf(filterPrefs.getString("language_filter", HomeFilter.All.name) ?: HomeFilter.All.name)
    }
    // Header tab from another screen writes the pref then returns to
    // this retained Home; the saveable above restores the old chip, so
    // re-read the pref on entry and honour the new choice. Runs once
    // per entry — chip taps on Home itself write both, so they agree.
    LaunchedEffect(Unit) {
        filterName = homeFilterNameOnReturn(
            retainedName = filterName,
            storedName = filterPrefs.getString("language_filter", null),
        )
    }
    val filter = HomeFilter.entries.firstOrNull { it.name == filterName } ?: HomeFilter.All
    // P2-12 (audit B-43): the rails' entered set — the My List pattern
    // (MyListScreen, round 6 §4), copied exactly: the set lives here,
    // above the LazyColumn, so a rail that scrolls out and back finds its
    // key already in the set and renders settled instead of replaying its
    // stagger. The set is session-scoped, NOT keyed on the filter: Home's
    // filter hides rails in place, so a filter-keyed reset would
    // re-stagger every visible rail on each chip tap. A rail that has
    // never entered (new feed data, a rail the filter just revealed)
    // still staggers in on its index × 60 ms. The My List strip shares
    // the set under its lazy item key ("myListStrip") — it is a rail, so
    // it enters like one.
    // Build 5092/5103 Limrun: plain remember forgot entered rails when
    // Home left composition (tab switch / scroll return), so head rails
    // reserved full LazyColumn height while AnimatedVisibility was
    // still invisible = large black gap Categories -> Live Channels.
    // Saveable set: return paints settled rails at once, no gap.
    // Stored as a List: rememberSaveable saves Lists directly, a Set
    // needs a custom state saver (the listSaver form does not compile
    // as a MutableState delegate — CI 52327050506 proved it).
    var enteredRailKeyList by rememberSaveable {
        mutableStateOf(initialEnteredRailKeys.toList())
    }
    val enteredRailKeys = enteredRailKeyList.toSet()
    // P0-5: the mood row is gone as a filter (one taxonomy: the sticky
    // category chips). The [HomeMood] enum and [moodMatchesPost] stay in
    // the ViewModel — the taxonomy still exists as data — but the row
    // itself was deleted with the sweep (7 Dec 2026): unwired dead code.
    // P0-5: the status strip's sync row dismisses for this visit only — a
    // fresh sync brings the line back on its own.
    var syncDismissed by remember { mutableStateOf(false) }
    // Screens sprint (23 Dec 2026): the panel banner's dismiss lives
    // above the feed — the one-banner selector below may hold it back
    // behind an urgent/trial banner, and a dismiss remembered inside
    // a lazy item would be forgotten while it waits its turn.
    val panelBannerText = design.bannerText.ifBlank { design.welcomeText }
    var panelBannerDismissed by rememberSaveable(panelBannerText) {
        mutableStateOf(false)
    }
    // Home fix (Nov 2026): the feed is a LazyColumn now — the old scrolling
    // Column composed every rail at once, so first paint waited on the whole
    // catalog and a low-end phone held all of it in memory. The lazy list
    // composes only the rows on screen and recycles the rest, which is the
    // main scroll/perf fix. The header reads the lazy list's offset for its
    // scrolled plate, where the scroll state used to live.
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset,
    )
    // Retain scroll in the ViewModel on every move: composition
    // disposal on tab switch must not lose the place, even when
    // the saveable registry has nothing to restore.
    val scrollPositionChanged by rememberUpdatedState(onScrollPositionChanged)
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to
                listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            scrollPositionChanged(index, offset)
        }
    }
    // Any finger on the feed pauses hero auto-scroll (not only a
    // finger on the hero itself); release restarts its full dwell.
    var homeTouched by remember { mutableStateOf(false) }
    // Perf (Scope A): the floating chrome only needs "scrolled past
    // the hero threshold", a Boolean. Reading firstVisibleItemIndex/
    // ScrollOffset directly in composition subscribed the whole
    // HomeContent scope to every scroll-offset tick, recomposing
    // the feed chrome on each pixel. derivedStateOf collapses the
    // offset stream to the Boolean, so readers invalidate only
    // when the plate actually flips.
    val chromeScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > 24
        }
    }
    // Tab re-tap = scroll to top (the tap used to be a silent no-op).
    val reduceMotion = rememberReduceMotion()
    // Only a tick that CHANGES while Home is composed is a
    // re-tap. The old effect re-ran on every return with the
    // retained tick > 0, scrolling Home to the top each time.
    var lastScrollToTopTick by remember { mutableStateOf(scrollToTopTick) }
    LaunchedEffect(scrollToTopTick, reduceMotion) {
        if (scrollToTopTick != lastScrollToTopTick) {
            lastScrollToTopTick = scrollToTopTick
            if (scrollToTopTick > 0) {
                if (reduceMotion) {
                    listState.scrollToItem(0)
                } else {
                    listState.animateScrollToItem(0)
                }
            }
        }
    }
    // 3963: chip change changes item count above viewport; retained
    // index landed mid-rail with half-clipped cards. Reset to top.
    var filterSeen by remember { mutableStateOf<HomeFilter?>(null) }
    LaunchedEffect(filter) {
        // APK4625: Hindi/Urdu/Punjabi chips ask the server for that
        // language; loaded rails alone held zero Urdu titles.
        onLanguageFilter(filter)
        if (filterSeen != null && filterSeen != filter) listState.scrollToItem(0)
        filterSeen = filter
    }
    // Launch polish (13 Dec 2026): Home cards size by window width in
    // one place (CardGeometry.homeRailCardWidthDp) — larger, calmer
    // posters on phones, no 100→180dp jump on tablets.
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val railCardWidthDp = homeV4PosterWidthDp(screenWidthDp)

    // The feed's shared facts, computed once per state/filter — not per
    // item, and not inside the lazy list (a LaunchedEffect inside a lazy
    // item would restart every time the item scrolled in and out of view).
    val anyVisible = state.visibleSections.any { it.visible }
    // Fatal error only when *every* rail failed and none has data to show —
    // the strip and Continue Watching stay off that screen (below).
    val isFatal = state.fatal != null && !anyVisible
    // S-2 (Dec 2026): the lazy items below capture THESE values, never
    // the whole [state] — a lazy item whose lambda captures the state
    // object recomposes on every rail arrival, because each arrival
    // emits a new state instance. Each value here keeps its identity
    // while its own data is unchanged (the ViewModel's copy preserves
    // the untouched fields' references), so an item recomposes only
    // when its own data actually changed.
    // Chip scope: Continue/My List narrow by the same predicate as
    // the rails — a Series chip over a movie Continue tile was the
    // mismatch the audit named. All = untouched.
    // Perf: remembered so a filtered list keeps one identity
    // across unrelated recompositions (it keys the derivations
    // below); All already passed the state's own list through.
    val visibleContinueWatching = remember(state.visibleContinueWatching, filter) {
        if (filter == HomeFilter.All) {
            state.visibleContinueWatching
        } else {
            state.visibleContinueWatching.filter { homeFilterMatchesPost(it.post, filter) }
        }
    }
    val visibleSavedPosts = remember(state.visibleSavedPosts, filter) {
        if (filter == HomeFilter.All) {
            state.visibleSavedPosts
        } else {
            state.visibleSavedPosts.filter { homeFilterMatchesPost(it, filter) }
        }
    }
    val favoriteIds = state.favoriteIds
    val favoriteWorkRefs = state.favoriteWorkRefs
    val facets = state.facets
    // Perf (31 Dec 2026): the derivation chain below (panel
    // hide/order, language pool, row cap, hero pick, cross-rail
    // dedupe with per-title string keys) used to re-run on EVERY
    // HomeContent recomposition — including unrelated ones
    // (Live TV rail tick, favourite toggle, chrome flip), because
    // HomeScreen's lambdas make this scope unskippable. Each step
    // is now remembered on its real inputs; the ViewModel's copy
    // preserves untouched fields' identity, so an unchanged input
    // compares equal fast and the chain is skipped whole. Output
    // lists are identical to the unremembered computation.
    val panelRows = remember(
        state.visibleSections, design.hiddenSections,
        design.sectionOrderOverride,
    ) {
        com.raddstream.app.data.applyPanelSections(
            state.visibleSections, design.hiddenSections,
            design.sectionOrderOverride,
        ) { com.raddstream.app.data.panelSectionId(it.key, it.type) }
    }
    // Language pool rail rides first while its chip is on: hero and
    // rails then both speak that language, and its loading state
    // keeps "No Urdu here yet" from painting over a live fetch.
    val languageWire = com.raddstream.app.viewmodel.homeLanguageWireValue(filter)
    val languagePoolSection = remember(
        languageWire, state.visibleLanguagePools,
        state.languagePoolLoading, filter,
    ) {
        languageWire?.let { wire ->
            val pool = state.visibleLanguagePools[wire]
            val loading = wire in state.languagePoolLoading
            if (pool == null && !loading) null else HomeSection(
                key = "language:$wire",
                title = filter.label,
                type = null,
                items = pool.orEmpty(),
                loading = loading && pool.isNullOrEmpty(),
                language = wire,
            )
        }
    }
    val shownRows = remember(
        languagePoolSection, panelRows,
        visibleContinueWatching.isNotEmpty(),
    ) {
        visibleHomeRows(
            listOfNotNull(languagePoolSection) + panelRows,
            visibleContinueWatching.isNotEmpty(),
        )
    }
    // The banner rides the first rail that actually has rows, so it is real
    // catalog data and not a hand-picked fake "featured" set — except a
    // stale panel hero loses the slot to "Recently added" ([selectHeroSection]):
    // the operator's curated list once showed 1963 films while the newest
    // feed walked 2027s. heroMax 0 hides the slot entirely — no carousel,
    // no skeleton — because the operator asked for no hero, not for a hero
    // that never loads.
    // HO-1: the hero IS that rail's presentation, so its posters are
    // de-duplicated out of the rail below — the same six titles must
    // not appear twice on one screen.
    // Date is a remember key, not captured stale: selectHeroSection
    // gates future releases on year/month/day, so a Home left open
    // over midnight re-picks the hero on its next recomposition,
    // exactly as the unremembered call did. One Calendar read
    // replaces the three the old path made per recomposition
    // (year here, month + day inside selectHeroSection).
    val heroCalendar = java.util.Calendar.getInstance()
    val heroYear = heroCalendar.get(java.util.Calendar.YEAR)
    val heroMonth = heroCalendar.get(java.util.Calendar.MONTH) + 1
    val heroDay = heroCalendar.get(java.util.Calendar.DAY_OF_MONTH)
    val heroSection = remember(
        heroMax, design.hiddenSections, panelRows,
        heroYear, heroMonth, heroDay,
    ) {
        if (heroMax > 0 && "hero" !in design.hiddenSections)
            selectHeroSection(panelRows, heroYear, heroMonth, heroDay) else null
    }
    // Audit #1: the hero never repeats a Continue Watching title — the
    // exclusion happens before the take, so the rail backfills.
    // S-2 (Dec 2026): remembered on the hero rail + Continue Watching,
    // not rebuilt per state emission — the exclusion builds a fresh
    // list on every recomposition otherwise, and a new list instance
    // recomposes the hero (and restarts its art prefetch) on every
    // rail arrival. The hero rail keeps its identity across other
    // rails' arrivals (markSection replaces only the changed rail), so
    // this remembers until the hero rail itself or Continue Watching
    // actually changes.
    val heroItems = remember(
        heroSection, shownRows, visibleContinueWatching, heroMax, filter, languagePoolSection,
    ) {
        // 3963: filter BEFORE rank/take and backfill across rails —
        // filtering the top-5 after the take made Anime hero vanish.
        // APK4634: named-language chips headline their own pool only.
        val pool = heroSectionForFilter(filter, heroSection, panelRows, languagePoolSection)
        heroItemsExcludingContinueWatching(pool, visibleContinueWatching, com.raddstream.app.data.PanelControlPolicy.heroLimit(heroMax))
    }
    // At most 10 rows total, CW included: a panel that publishes 12
    // sections does not get 12 rails on a phone, and the first rails win.
    // Audit #18: the same title never appears twice on Home. The seen
    // set is seeded with Continue Watching and the hero, so a rail
    // never repeats a tile or a hero poster; HO-1 (hero out of its
    // own rail) is now a special case of the same rule, by work
    // identity — not by row id, because one film filed twice has
    // two row ids.
    // Revyl 3407 (11 Dec 2026): the seed carries BOTH keys — a rail
    // twin of a Continue Watching or hero title drops on title + year
    // even when the server filed it under a different work ref.
    // Lane6 Series blank area: hero dedupe emptied every rail when
    // the filtered pool was small (1 featured + blank page). A
    // repeat in a rail beats a blank page: seed hero exclusion
    // only when rails hold more than the hero itself.
    // Perf: cross-rail dedupe + nearby keys remembered as one
    // derivation (see panelRows note) — same inputs, same rows.
    val (renderedRows, nearbyKeys) = remember(
        shownRows, filter, visibleContinueWatching, heroItems,
    ) {
        val preFilteredRows = filteredHomeSections(shownRows, filter)
        val heroSeedItems = if (preFilteredRows.sumOf { it.items.size } > heroItems.size) {
            heroItems
        } else {
            emptyList()
        }
        // Nearby keys: hero + Continue Watching, for surfaces painted
        // directly beside them (category art) — not the whole feed.
        val nearbyKeys = (visibleContinueWatching.map { it.post } + heroItems)
            .flatMap { post ->
                listOf(
                    UserWords.workKey(post.workRef, post.displayTitle, post.year),
                    UserWords.titleYearKey(post.displayTitle, post.year),
                )
            }.toSet()
        var seenWorks = (visibleContinueWatching.map { it.post } + heroSeedItems) // no MyList strip: saved titles stay in rails
            .flatMap { post ->
                listOf(
                    UserWords.workKey(post.workRef, post.displayTitle, post.year),
                    UserWords.titleYearKey(post.displayTitle, post.year),
                )
            }.toSet()
        // Mockup (Nov 2026): the filter chips hide non-matching rails in
        // place — the hero, Continue Watching and the library
        // above are not rails and are never filtered, only these rows.
        // Video audit #31 (Nov 2026): Anime/K-pop narrow a rail to its
        // matching titles instead of hiding every rail — anime is a
        // post-level flag, not a rail type, so no rail matches it by type.
        val renderedRows = preFilteredRows
            .filter { it.visible || it.loading || it.error != null }
            .map { section ->
                val (kept, next) = UserWords.dedupeAcrossRails(
                    section.items,
                    seenWorks,
                    keyOf = { post -> UserWords.workKey(post.workRef, post.displayTitle, post.year) },
                    // Video audit issue 39: of two rows for one work, the
                    // metadata-complete row wins the slot — a tile never reads
                    // "2026" with no star while its twin carries a rating.
                    prefer = UserWords::preferCompletePost,
                    // Revyl 3407 (11 Dec 2026): second key, title + year —
                    // twins filed under different work refs collapse on it.
                    keyOf2 = { post -> UserWords.titleYearKey(post.displayTitle, post.year) },
                )
                seenWorks = next
                // S-2 (Dec 2026): keep the section's own instance when the
                // dedupe removes nothing — markSection already preserves
                // the untouched rails' identity, but the unconditional
                // copy() here destroyed it, so every rail got a new section
                // object on every arrival and recomposed. A rail recomposes
                // only when its own rows actually change now (a removal,
                // or the twin swap in preferCompletePost, still copies).
                if (kept == section.items) section else section.copy(items = kept)
            }
            // 3941 flaw 7: no empty shelf after cross-rail dedupe
            // (loading/error rails keep their row).
            .let { dropEmptyHomeRails(it) }
        renderedRows to nearbyKeys
    }

    // 3677 wrong-poster guard: one poster URL on two distinct works
    // (hero + rails together) is wrong on at least one — drop it from
    // both, so each tile/hero falls back to its own backdrop instead
    // of painting another work's art. No shared poster = same lists.
    // Lane5: Continue Watching + My List strip paint posters too — a
    // shared wrong poster there headlined the wrong art while hero/rails
    // were guarded. One shared set across every Home surface.
    val sharedPosterKeys = remember(heroItems, renderedRows, visibleContinueWatching, visibleSavedPosts) {
        UserWords.sharedPosterUrls(
            heroItems + renderedRows.flatMap { it.items } +
                visibleContinueWatching.map { it.post } + visibleSavedPosts,
        ).keys
    }
    val displayHeroItems = remember(heroItems, sharedPosterKeys) {
        if (sharedPosterKeys.isEmpty()) heroItems
        else heroItems.map { if (it.posterUrl?.trim() in sharedPosterKeys) it.copy(posterUrl = null) else it }
    }
    val displayRows = remember(renderedRows, sharedPosterKeys) {
        if (sharedPosterKeys.isEmpty()) renderedRows
        else renderedRows.map { section ->
            val items = section.items.map {
                if (it.posterUrl?.trim() in sharedPosterKeys) it.copy(posterUrl = null) else it
            }
            if (items == section.items) section else section.copy(items = items)
        }
    }
    val displayContinueWatching = remember(visibleContinueWatching, sharedPosterKeys) {
        if (sharedPosterKeys.isEmpty()) visibleContinueWatching
        else visibleContinueWatching.map { tile ->
            if (tile.post.posterUrl?.trim() in sharedPosterKeys) {
                tile.copy(post = tile.post.copy(posterUrl = null))
            } else tile
        }
    }
    val displaySavedPosts = remember(visibleSavedPosts, sharedPosterKeys) {
        if (sharedPosterKeys.isEmpty()) visibleSavedPosts
        else visibleSavedPosts.map {
            if (it.posterUrl?.trim() in sharedPosterKeys) it.copy(posterUrl = null) else it
        }
    }

    // Hero (Nov 2026): warm the hero art the moment the hero items are
    // known, so first paint has art, not placeholders. The helper is a
    // no-op for art-less items and never throws.
    val prefetchContext = LocalContext.current
    LaunchedEffect(displayHeroItems) {
        if (displayHeroItems.isNotEmpty()) prefetchHeroArt(prefetchContext, displayHeroItems)
    }
    // Feel-instant S2: warm the rails' art the moment rows are known,
    // so scrolling into a rail finds posters, not shimmer — first two
    // posters per visible rail, capped. The helper dedupes, and never
    // runs on metered data the viewer never granted.
    // Lane5: warm what will paint (displayRows) — raw sections warmed
    // deduped/filtered/shared-wrong posters nobody sees.
    LaunchedEffect(displayRows) {
        // Hero priority first install: rails wait a beat so hero
        // slider art wins bandwidth/decoder on first paint.
        kotlinx.coroutines.delay(800L)
        val urls = homeRailPrefetchUrls(displayRows)
        if (urls.isNotEmpty()) prefetchPosterArt(prefetchContext, urls)
    }

    // Frame-audit T5 (29 Nov 2026): poster re-attach guard — the same
    // poster URL on two different works (MASTERPLAN on "My Penguin
    // Friend" and "Toy Story 5") is backend data to re-attach, but the
    // app flags it the moment it renders: one diagnostics WARNING per
    // poster URL, once per process, so it lands in Settings >
    // Diagnostics > Problems for the operator instead of passing
    // silently. The event names the titles, never the URL (a signed
    // URL must never reach an event). The re-attach itself is backend
    // work, not an app fix.
    var reportedPosterReuse by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(heroItems, renderedRows, visibleContinueWatching, visibleSavedPosts) {
        val posts = heroItems + renderedRows.flatMap { it.items } +
            visibleContinueWatching.map { it.post } + visibleSavedPosts
        val shared = UserWords.sharedPosterUrls(posts)
        val fresh = shared.keys - reportedPosterReuse
        if (fresh.isNotEmpty()) {
            reportedPosterReuse = reportedPosterReuse + fresh
            fresh.forEach { url ->
                val titles = shared.getValue(url)
                DiagnosticsBus.record(
                    DiagnosticsEvent(
                        id = 0L, // Stamped by the recorder.
                        timestampMs = System.currentTimeMillis(),
                        type = DiagnosticsType.APP,
                        severity = DiagnosticsSeverity.WARNING,
                        summary = "Same poster on ${titles.size} different titles",
                        detail = titles.joinToString(" · "),
                        screen = "home",
                    ),
                )
            }
        }
    }

    // Frame-audit H5 (29 Nov 2026): scroll-ahead prefetch — the
    // landing prefetch warms the first rails, but a rail below the fold
    // still painted empty for ~17 s after scrolling into view. As the
    // viewer scrolls, warm the next two rails' art, so the rail after
    // next is painted by the time it arrives. The helper dedupes, so
    // re-warming a rail already warmed at landing costs nothing.
    // b3745: displayRows changes after first composition (cache -> live);
    // capturing it in LaunchedEffect(listState) warmed stale rows forever.
    val currentDisplayRows by rememberUpdatedState(displayRows)
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect {
            val visibleKeys = listState.layoutInfo.visibleItemsInfo
                .mapNotNull { item -> item.key as? String }
            val currentRailKey = visibleKeys
                .firstOrNull { key -> key.startsWith("rail:") }
                ?.removePrefix("rail:") ?: return@collect
            val currentRailIndex = currentDisplayRows
                .indexOfFirst { section -> section.key == currentRailKey }
            if (currentRailIndex < 0) return@collect
            val ahead = currentDisplayRows.drop(currentRailIndex + 1).take(2)
            val urls = homeRailPrefetchUrls(ahead)
            if (urls.isNotEmpty()) prefetchPosterArt(prefetchContext, urls)
            // Predictive queue: visible rail + neighbours get
            // detail/recipes/mint, not posters only. Scrolling
            // on supersedes and cancels offscreen races.
            onVisibleRows(currentDisplayRows, currentRailIndex)
        }
    }

    // Freshness (home fix, Nov 2026): "Updated X ago" — shown only when the
    // cache is stale (older than 30 minutes) or the phone is offline, so a
    // fresh Home carries no chrome and a stale one says so plainly. The
    // line is [homeSyncLine]: offline names the age of the saved rows, so
    // a stale cache never passes as fresh.
    val nowMs = System.currentTimeMillis()
    val syncLine = homeSyncLine(state.lastHomeSyncMs, state.isOffline, nowMs)
    val isStale = state.lastHomeSyncMs?.let { nowMs - it > 30 * 60 * 1000L } ?: false
    val showSyncLine = syncLine != null && (isStale || state.isOffline)

    // Pull-to-refresh (home fix, Nov 2026; migrated to PullToRefreshBox
    // with the library bump): the refresh icon went with the top bar, so a
    // stale Home had no user-initiated recovery — only Retry on a failed
    // rail. A pull now calls the same refresh the ViewModel already had.
    // The Box drives the indicator from the ViewModel's isRefreshing and
    // fires onRefresh on the pull gesture — no pull state to observe and
    // nothing to dismiss by hand. The pull indicator replaces the top
    // progress bar.

    // Home v4 exact mockup order: head rails (New Releases +
    // Trending Now) paint before Continue Watching / Live
    // Channels; every other real rail keeps mockup slot order
    // after them. No section is invented or dropped here.
    val orderedRows = remember(displayRows, design.sectionOrderOverride) {
        // Sparse rails (<3 painted tiles) collapse instead of leaving a
        // tall header + one poster over huge empty black; order of the
        // remaining rails is the mockup order above, unchanged.
        homeRailsWithoutSparse(
            homeV4OrderedSections(displayRows, design.sectionOrderOverride),
        )
    }
    // First two rails head (Continue Watching/Live ride after them,
    // as shipped); panel order decides which two those are.
    val headRows = orderedRows.take(2)
    val tailRows = orderedRows.drop(2)
    val homeRailItem: @Composable (HomeSection, Int) -> Unit = { section, index ->
        HomeRailSection(
            section = section,
            railCards = state.railCards,
            index = index,
            onPostClick = onPostClick,
            onPlayClick = onPlayClick,
            itemWidthDp = railCardWidthDp,
            enteredIds = enteredRailKeys,
            onEntered = {
                if (it !in enteredRailKeyList) {
                    enteredRailKeyList = enteredRailKeyList + it
                }
                onEnteredRailKey(it)
            },
            onSeeAll = {
                // Both APK4740 doors: a facet-fetched rail (Punjabi
                // language=, south_indian industry=, genre=) keeps
                // that exact facet; ordinary rails use the category
                // browse route (Popular Series -> series, Movies ->
                // movie, Asian -> industry facet), never Browse-all.
                val door = homeRailSeeAllDoor(section)
                if (door.facet) {
                    onFacetSelected(door.genre, door.industry, door.language, null)
                } else {
                    val (browseType, browseSort, industry) = homeRailBrowseRoute(section)
                    if (industry != null) {
                        onFacetSelected(null, industry, null, null)
                    } else {
                        onBrowseType(browseType, browseSort)
                    }
                }
            },
            showSeeAll = true, // Mockup: See all on every rail
            onRetry = { onRetrySection(section.key) },
            onPlaySomething = if (section.forYou) onPlaySomething else null,
            isInMyList = { post ->
                post.id in favoriteIds ||
                    (post.workRef != null && post.workRef in favoriteWorkRefs)
            },
            onToggleMyList = { post -> onToggleFavorite(post) },
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
    }

    // Approved mockup: glass header + tabs MERGED over the hero art.
    // The feed (hero first, full-bleed) fills the screen; chrome floats
    // on top — transparent over the hero's top scrim at rest, a glass
    // plate once scrolled so poster text never collides behind it.
    // Lane A crown/status: the hero art bleeds under the status
    // bar (100% width, top edge), and only the floating chrome
    // carries statusBarsPadding — the crown can never sit under
    // the clock/camera, and no background strip caps the hero.
    // Owner 2 Jan: header is white water-glass over a neutral scrim —
    // no artwork-sampled / jade tint, gradient or dots in the header.

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(modifier),
    ) {
        // Pull-to-refresh: PullToRefreshBox (material3 1.3.0+, here via the
        // bumped Compose BOM 2025.11.01). The Box owns the nested scroll
        // and the spinner; isRefreshing comes from the ViewModel and
        // onRefresh is the pull gesture's refresh signal.
        // Video-audit #16 (Nov 2026): ONE loading state, not two. The
        // ViewModel sets isRefreshing for the initial load too, so the
        // Box's centre spinner painted over the hero + rail skeletons on
        // first paint (video 0:06–0:07). The spinner shows only once some
        // content has arrived — a refresh of loaded rows — while the
        // first load is skeletons alone.
        PullToRefreshBox(
            isRefreshing = state.isRefreshing && state.visibleSections.any { it.items.isNotEmpty() },
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
        // Lane6 MovieBox swipe, one rule: swipe LEFT = next tab.
        // The old page drag detector raced hero/rail LazyRows, so the
        // same swipe scrolled a row, changed tab, or both depending
        // where the finger landed (inverted/inconsistent feel).
        // Now: nested scroll records what a row consumed and the
        // overscroll past its edge; a passive observer (never
        // consumes) decides on release via homeTabSwipeTarget.
        val swipeChildX = remember { mutableStateOf(0f) }
        val swipeEdgeX = remember { mutableStateOf(0f) }
        val tabSwipeGuard = remember { TabSwipeGuard() }
        val latestFilter by rememberUpdatedState(filter)
        val homeHaptics = LocalHapticFeedback.current
        val reduceTabMotion = rememberReduceMotion()
        val tabSlidePx = remember { Animatable(0f) }
        val tabFadeAlpha = remember { Animatable(1f) }
        val previousTabIndex = remember { mutableStateOf(HomeV4Tabs.indexOf(filter).coerceAtLeast(0)) }
        LaunchedEffect(filter) {
            val newIdx = HomeV4Tabs.indexOf(filter).coerceAtLeast(0)
            val oldIdx = previousTabIndex.value
            if (newIdx != oldIdx) {
                previousTabIndex.value = newIdx
                if (!reduceTabMotion) {
                    val direction = if (newIdx > oldIdx) 1f else -1f
                    tabSlidePx.snapTo(direction * 42f)
                    tabFadeAlpha.snapTo(0.75f)
                    kotlinx.coroutines.coroutineScope {
                        launch { tabSlidePx.animateTo(0f, tween(durationMillis = 220, easing = FastOutSlowInEasing)) }
                        launch { tabFadeAlpha.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing)) }
                    }
                }
            }
        }
        val tabSwipeConnection = remember {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.Drag) {
                        swipeChildX.value += consumed.x
                        swipeEdgeX.value += available.x
                    }
                    return Offset.Zero
                }
                override suspend fun onPreFling(available: Velocity): Velocity =
                    Velocity.Zero
            }
        }
        CompositionLocalProvider(LocalTabSwipeGuard provides tabSwipeGuard) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 72.dp), // token-exempt: nav 56 + 16, no double gap
            modifier = Modifier
                .fillMaxSize()
                .testTag(HomeFeedTag)
                .graphicsLayer {
                    translationX = tabSlidePx.value
                    alpha = tabFadeAlpha.value
                }
                .nestedScroll(tabSwipeConnection)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.pressed } ?: continue
                            homeTouched = true
                            tabSwipeGuard.blocked = false
                            swipeChildX.value = 0f
                            swipeEdgeX.value = 0f
                            val start = down.position
                            var last = start
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes
                                    .firstOrNull { it.id == down.id }
                                if (change == null) { homeTouched = false; break }
                                last = change.position
                                if (!change.pressed) {
                                    homeTouched = false
                                    if (!tabSwipeGuard.blocked) {
                                        val next = homeTabSwipeTarget(
                                            selected = latestFilter,
                                            totalDx = last.x - start.x,
                                            totalDy = last.y - start.y,
                                            childConsumedX = swipeChildX.value,
                                            edgeOverscrollX = swipeEdgeX.value,
                                        )
                                        if (next != latestFilter) {
                                            homeHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            filterName = next.name
                                            filterPrefs.edit()
                                                .putString("language_filter", next.name)
                                                .apply()
                                        }
                                    }
                                    break
                                }
                            }
                        }
                    }
                },
        ) {
        // P0-5 (2027 Home fix): the feed order is status strip → Continue
        // Watching → hero → chips → My List → Rail 1 → Live TV →
        // rails 2+ → Browse. Nothing non-content sits above Rail 1.
        // The strip and Continue Watching stay off the fatal screen: the
        // error owns that page, with the operator's broadcast above it.
        // Screens sprint (23 Dec 2026): ONE dismissible banner at a
        // time above the hero — urgent broadcast > trial > panel /
        // Live TV broadcast > sync — so two stacked cards never eat
        // the top of Home before the first poster. Dismissing the
        // shown banner reveals the next in line (broadcast/trial
        // dismissals clear their state in the ViewModel; panel/sync
        // dismiss for this visit). The offline banner is live state,
        // not a dismissible banner: it always shows while offline
        // and is never hidden behind the winner. The sync line is
        // suppressed while offline — the offline banner already
        // says it, and its text would only repeat the same fact.
        // Context (kids): operator broadcasts, panel text and
        // trial/commerce notes are adult surfaces — offline/sync
        // facts still show.
        if (!isFatal) {
            val trialDays = if (kidsMode) null else state.trialDaysRemaining
            // Mockup flow: no dismissible banners above hero (offline live-state above stays).
        }
        // P0-5: the hero is second content now, after Continue Watching —
        // the plan's old §0.2 order (hero first) put discovery ahead of the
        // resume row a returning viewer actually wants. The hero renders
        // only when it has items, or while it holds its footprint for
        // loading — on a fatal screen it renders nothing, so the fatal
        // branch below is unaffected.
        // The carousel is 240/280dp (home fix, Nov 2026) — down from
        // 320/400dp — so the first rail peeks over the fold.
        // 3777 (owner rule: Home chips sharp, NON-sticky): the sticky
        // header pinned over scrolling hero/poster titles (Queen hero
        // title under the chips). Chips scroll away with the feed; they
        // never overlay content.
        // Offline banner lives in the fixed header column below the tabs
        // (see below), never as a feed item: inserting it above the hero
        // while the feed is scrolled anchors the hero and leaves the
        // banner off-screen above the viewport (Build 4933 airplane proof).
        if (heroMax > 0 && "hero" !in design.hiddenSections) {
            // Landscape only: a short PORTRAIT window (split-screen,
            // small phone) keeps the shipped full-bleed hero under the
            // floating chrome — the spacer there pushed the first rail
            // off-screen (HomeAuditFixes Trending Now node lost).
            if (screenWidthDp > screenHeightDp && screenHeightDp < 480) {
                item(key = "chromeSpacerLandscape") {
                    val statusTop = with(androidx.compose.ui.platform.LocalDensity.current) {
                        WindowInsets.statusBars.getTop(this).toDp()
                    }
                    Spacer(Modifier.height(RaddTokens.Component.HomeChromeSpacerHeight + statusTop))
                }
            }
            if (displayHeroItems.isNotEmpty()) {
                item(key = "hero") {
                    HeroCarousel(
                        posts = displayHeroItems,
                        onPostClick = onPostClick,
                        // Launch fix (13 Dec 2026): the big card's Play
                        // disc starts the title (autoplay door); the
                        // slide tap around it still opens Detail.
                        onPlayClick = onPlayClick,
                        autoplay = heroAutoplay,
                        autoplayPaused = homeTouched || listState.isScrollInProgress,
                        intervalMs = heroIntervalMs,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
                // Screenshot-fix D7 (2026-11-16): 6dp, not 12dp — the
                // gap between the dots and the next row was the second
                // dead gap in the hero stack.
                item(key = "heroSpacer") {
                    Spacer(Modifier.height(12.dp)) // token-exempt: approved mockup hero-to-categories gap
                }
            } else if (homeHeroSkeletonVisible(
                    heroEmpty = displayHeroItems.isEmpty(),
                    isFatal = isFatal,
                    anySectionLoading = state.visibleSections.any { it.loading },
                    languagePoolLoading = state.languagePoolLoading.isNotEmpty(),
                    hasLoadedHome = state.hasLoadedHome,
                    isRefreshing = state.isRefreshing,
                )
            ) {
                item(key = "heroSkeleton") {
                    // Hold the hero's footprint while the first rail lands, so the page
                    // never flashes a bare background and then jumps when it fills in.
                    HeroSkeleton()
                }
                // D7: same 6dp as the loaded hero — the skeleton must
                // hold the same footprint, not a taller one.
                item(key = "heroSkeletonSpacer") {
                    Spacer(Modifier.height(12.dp)) // token-exempt: approved mockup hero-to-categories gap
                }
            }
        }
        // No hero (fatal/hidden/empty): hold the chrome's footprint so
        // content never slides under the floating glass header + tabs.
        val heroPainted = heroMax > 0 && "hero" !in design.hiddenSections &&
            (displayHeroItems.isNotEmpty() || homeHeroSkeletonVisible(
                heroEmpty = displayHeroItems.isEmpty(),
                isFatal = isFatal,
                anySectionLoading = state.visibleSections.any { it.loading },
                languagePoolLoading = state.languagePoolLoading.isNotEmpty(),
                hasLoadedHome = state.hasLoadedHome,
                isRefreshing = state.isRefreshing,
            ))
        if (!heroPainted) {
            item(key = "chromeSpacer") {
                val statusTop = with(androidx.compose.ui.platform.LocalDensity.current) {
                    WindowInsets.statusBars.getTop(this).toDp()
                }
                Spacer(Modifier.height(RaddTokens.Component.HomeChromeSpacerHeight + statusTop)) // header 60 + tabs 48 + 4 gap + status; 88 overlapped Categories on Trending (4941)
            }
        }
        item(key = "categories") {
            HomeCategoriesRow(
                selected = filter,
                // Art pool is wider than the painted rails: dedupe /
                // shared-poster stripping must not starve a category
                // card of its one matching poster.
                // Nearby dedupe: categories sit directly under the
                // hero, so their art pool excludes hero + Continue
                // Watching works (displayRows is already deduped
                // against both); language pools are filtered the
                // same way. Hero art is only a last-resort tail so a
                // tiny catalog still paints a card.
                pool = displayRows.flatMap { it.items } +
                    state.visibleLanguagePools.values.flatten().filterNot { post ->
                        UserWords.workKey(post.workRef, post.displayTitle, post.year) in nearbyKeys ||
                            UserWords.titleYearKey(post.displayTitle, post.year) in nearbyKeys
                    } + displayHeroItems,
                artLoading = homeRailSkeletonVisible(
                    rowsEmpty = displayRows.isEmpty(),
                    isFatal = isFatal,
                    anySectionLoading = state.visibleSections.any { it.loading },
                    hasLoadedHome = state.hasLoadedHome,
                    isRefreshing = state.isRefreshing,
                ),
                onSelect = { chosen ->
                    filterName = chosen.name
                    filterPrefs.edit().putString("language_filter", chosen.name).apply()
                },
                onFacetSelected = onFacetSelected,
            )
            Spacer(Modifier.height(12.dp)) // token-exempt: best-target chips-to-New-Releases gap
        }
        if (design.adPlacementVisible(
                com.raddstream.app.ui.components.AdPlacements.HOME_SLIDER_BELOW,
                adViewer)) {
            item(key = "home-slider-ad") {
                PanelAdCard(
                    com.raddstream.app.ui.components.AdPlacements.HOME_SLIDER_BELOW,
                    adViewer)
            }
        }
        // Head rails first content after Categories (mockup order).
        if (!isFatal) {
            headRows.forEachIndexed { index, section ->
                item(key = "rail:${section.key}") { homeRailItem(section, index) }
            }
            if (!kidsMode && design.adPlacementVisible(
                    com.raddstream.app.ui.components.AdPlacements.HOME_RAILS,
                    adViewer)) {
                item(key = "home-rails-ad") {
                    PanelAdCard(
                        com.raddstream.app.ui.components.AdPlacements.HOME_RAILS,
                        adViewer)
                }
            }
            if (homeRailSkeletonVisible(
                    rowsEmpty = displayRows.isEmpty(),
                    isFatal = isFatal,
                    anySectionLoading = state.visibleSections.any { it.loading },
                    hasLoadedHome = state.hasLoadedHome,
                    isRefreshing = state.isRefreshing,
                )
            ) {
                item(key = "railSkeletonNew") {
                    HomeV4SectionHeader(title = "New Releases", onSeeAll = { onBrowseType(null, "released") }, seeAllDescription = "View all New Releases")
                    PosterRailSkeleton(
                        showRatingPill = true,
                        itemWidthDp = railCardWidthDp,
                        showMetaLine = true, // title + year/type skeleton
                        titleLines = 2,
                        titleLineHeight = brandSp(17),
                        metaLineHeight = brandSp(14),
                    )
                    Spacer(Modifier.height(16.dp)) // token-exempt: mockup section gap
                }
                item(key = "railSkeletonTrending") {
                    HomeV4SectionHeader(title = "Trending Now", onSeeAll = { onBrowseType(null, "trending") }, seeAllDescription = "View all Trending Now")
                    PosterRailSkeleton(
                        showRatingPill = true,
                        itemWidthDp = railCardWidthDp,
                        showMetaLine = true, // title + year/type skeleton
                        titleLines = 2,
                        titleLineHeight = brandSp(17),
                        metaLineHeight = brandSp(14),
                    )
                    Spacer(Modifier.height(16.dp)) // token-exempt: mockup section gap
                }
            }
        }
        // H3 (2027 Home fix, round 2): the filter chips are sticky now —
        // they sit directly under the hero and stay pinned under the
        // header while the feed scrolls, so the navigation is always in
        // reach (plan §0.2: "sticky category chips"). They used to scroll
        // away with the feed. ALL / MOVIES / SERIES / ANIME / KPOP filter
        // the rails in place; tapping the active chip restores ALL.
        // Gemini Home (owner selected 15 Dec 2026): Continue watching
        // BELOW hero — compact horizontal cards, next peeking, View all.
        // Fresh install (no Continue): no section, no empty gap.
        if (!isFatal && displayContinueWatching.any { homeContinueHasRealThumb(it.post) } &&
            "continue_watching" !in design.hiddenSections &&
            design.featureShown("continue_watching")) {
            item(key = "continueWatching") {
                Column {
                    HomeV4SectionHeader(
                        title = "Continue Watching",
                        onSeeAll = {
                            if (onMyListClick != null && !kidsMode) onMyListClick.invoke()
                            else onBrowseType(null, null)
                        },
                        seeAllDescription = "View all Continue watching",
                    )
                    LazyRow(
                        modifier = Modifier.blockParentTabSwipe(),
                        contentPadding = PaddingValues(horizontal = 12.dp), // token-exempt: Home v4 mockup CW geometry
                        horizontalArrangement = Arrangement.spacedBy(8.dp), // token-exempt: Home v4 mockup CW gap
                    ) {
                        items(
                            displayContinueWatching
                                .filter { homeContinueHasRealThumb(it.post) }
                                .distinctBy { continueWatchingKey(it) },
                            key = { continueWatchingKey(it) },
                        ) { tile ->
                            ContinueWatchingCard(
                                // Home v4 exact mockup: 166dp card at 360dp,
                                // capped on tablet/foldable (ResponsiveLayout).
                                cardWidth = ResponsiveLayout.continueWatchingCardWidthDp(screenWidthDp).dp,
                                tile = tile,
                                onClick = { onPostClick(tile.post) },
                                onRemove = { onRemoveFromContinueWatching(tile) },
                                homeV4Style = true,
                            )
                        }
                    }
                    Spacer(Modifier.height(19.dp)) // token-exempt: Home v4 mockup CW-to-Live gap
                }
            }
        }
        if (!kidsMode && design.adPlacementVisible(
                com.raddstream.app.ui.components.AdPlacements
                    .CONTINUE_WATCHING, adViewer)) {
            item(key = "continue-watching-ad") {
                PanelAdCard(
                    com.raddstream.app.ui.components.AdPlacements
                        .CONTINUE_WATCHING, adViewer)
            }
        }
        if (startWatchingPlaceholderVisible(
                filter = filter,
                isFatal = isFatal,
                continueWatchingEmpty = visibleContinueWatching.isEmpty(),
                anyVisible = anyVisible,
                hasWatchHistory = state.hasWatchHistory,
                kidsMode = state.kidsMode,
            )
        ) {
            item(key = "startWatching") {
                StartWatchingPlaceholder(onBrowse = { onBrowseType(null, null) })
                Spacer(Modifier.height(RaddTokens.Space.Sm))
            }
        }
        // M6 (home review, Nov 2026): the home search bar is gone. It was
        // a third door to the same place — the Search tab is the empty-query
        // door and the bar only carried a typed query into it — and Netflix
        // 2026 ships no bar on Home. The first content is the hero (or the
        // filter chips when Home has loaded before). SearchField itself stays:
        // the Search screen still uses it.

        // Fatal error only when *every* rail failed and none has data to show.
        if (isFatal) {
            // H1: the operator's channel stays above the error — a broadcast
            // is exactly what the operator has to say when the catalog is
            // down, and there is no Continue Watching here to displace.
            // One banner at a time here too, urgent first; dismissing
            // it reveals the next broadcast above the error.
            if (!kidsMode) listOfNotNull(
                homeBannerChoice(
                    broadcasts = state.broadcasts,
                    trialDays = null,
                    panelText = "",
                    panelDismissed = true,
                    syncText = null,
                    syncDismissed = true,
                ) as? HomeBannerChoice.Broadcast,
            ).forEach { choice ->
                val broadcast = choice.broadcast
                item(key = "broadcast:${broadcast.id}") {
                    BroadcastBanner(
                        broadcast = broadcast,
                        onDismiss = { onDismissBroadcast(broadcast.id) },
                    )
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                }
            }
            item(key = "fatal") {
                ErrorState(
                    message = "Home did not load. Check your internet, then try again.",
                    onRetry = onRefresh,
                    // Audit #6: the block is centred in the viewport, not
                    // stranded at the top — a lazy item's fillMaxSize is a
                    // no-op against infinite constraints, so the item
                    // itself takes the viewport height.
                    // H5: the error announces itself (polite live region,
                    // no merge — the Retry button keeps its own node).
                    modifier = Modifier.fillParentMaxHeight().semantics { liveRegion = LiveRegionMode.Polite },
                    // Dev-cleanup (Nov 2026): Home's fatal error names its own
                    // screen instead of the shared "Something went wrong".
                    title = stringResource(R.string.home_fatal_title),
                    // Audit #5: "Try a different address" is backend
                    // jargon — the button says what it does, and the
                    // line under it says what an address is. The address
                    // is the one thing a person can fix themselves, and
                    // Settings is four taps away. Offer it where the failure is seen.
                    // Kids: Retry only — server/Settings doors are parent
                    // surfaces (Settings itself is PIN-gated, Setup is not).
                    tertiaryLabel = if (kidsMode) null else "Open Settings",
                    onTertiary = if (kidsMode) null else onOpenSettingsClick,
                )
            }
        } else {
            // P0-5: the offline banner, the broadcasts, the sync line and
            // the trial note live in the status strip above the hero now —
            // nothing non-content sits in this branch above Rail 1.
            // H11 (2027 Home fix, round 2): the My List strip — the viewer's
            // saved titles as a rail just above rail 1, so the saved titles
            // are one tap away instead of a tab away. Only when the viewer
            // has saved something; an empty My List is no strip, not an
            // empty rail. No dedupe against the rails below: the same title
            // legitimate, like Netflix.
            // b3718: Live rail after rail 1 (feed indices for
            // skeleton stay pinned); discoverability is the
            // labelled header pill + search entry, and this rail/entry
            // no longer vanishes while channels load or after a failed
            // fetch — tapping it opens Live TV, which owns retry.
            if (!kidsMode && filter == HomeFilter.All &&
                design.featureShown("live_tv")) {
                item(key = "liveTvRail") {
                    // Lazy item composition = rail at/near the
                    // viewport: start the channel load now, not at
                    // Home entry (see onLiveTvRailVisible).
                    LaunchedEffect(Unit) { onLiveTvRailVisible() }
                    LiveTvRail(
                        channels = liveTvChannels,
                        favoriteChannelIds = liveTvFavoriteIds,
                        deadChannelIds = liveTvDeadChannelIds,
                        onLiveTvClick = onLiveTvClick,
                        onPlayChannel = { channel -> onPlayLiveChannel(channel.streamId, channel.name) },
                        onToggleFavorite = onToggleLiveTvFavorite,
                    )
                }
            }
            // Mockup flow: no My List strip on Home (My List tab owns it).
            // Tail rails in mockup slot order: Movies, Popular
            // Series, Asian Dramas, Anime, Top 10 Today, Because
            // You Watched, extra real rails, then Networks below.
            tailRows.forEachIndexed { tailIndex, section ->
                item(key = "rail:${section.key}", contentType = "rail") {
                    homeRailItem(section, headRows.size + tailIndex)
                }
            }
            // P0-5: the Browse row is the LAST row — the facets are the way
            // out of the feed, not a row in the middle of it. A5 (user
            // decision 04:42 PKT 20 Nov): it carries only the server's facet
            // chips — its type jump-offs (All / Movies / Series / Anime)
            // duplicated the filter row above, so they are gone; one filter
            // row only.
            // 3677 Kids: facet chips carry UNFILTERED adult counts
            // (Horror · 12k) whose taps deliver a kid-vetted page that
            // cannot match the number — the whole row hides in Kids
            // instead of promising counts it cannot deliver.
            // APK4740: a panel Networks rail + facet Networks cards
            // painted the section twice; the rail wins when present.
            if (!kidsMode && orderedRows.none { homeV4SectionSlot(it) == 95 }) item(key = "browse") {
                BrowseSection(
                    facets = facets,
                    pool = displayHeroItems + panelRows.flatMap { it.items } +
                        state.visibleLanguagePools.values.flatten(),
                    onRankingClick = onRankingClick,
                    onCollectionsClick = onCollectionsClick,
                    onFacetSelected = onFacetSelected,
                )
                Spacer(Modifier.height(RaddTokens.Space.Sm))
            }
            // A filter that hides every rail is not a broken catalog — say
            // which filter came up empty, and offer the way back to everything.
            // This never fires while a rail is still loading: an empty filter
            // on a half-loaded feed would blame the filter for the network.
            if (filter != HomeFilter.All && displayRows.isEmpty() &&
                state.visibleSections.none { it.loading } && state.fatal == null
            ) {
                item(key = "emptyFilter") {
                    EmptyState(
                        // H5: the empty-filter result announces itself.
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        title = design.emptyText.ifBlank { filter.emptyMessage },
                        message = "Try another filter.",
                        action = {
                            OutlinedButton(onClick = {
                                filterName = HomeFilter.All.name
                                filterPrefs.edit().putString("language_filter", HomeFilter.All.name).apply()
                            }) {
                                Text("Show all")
                            }
                        },
                    )
                }
            }
            // A successful empty load is a blank page today: no rails, no
            // error, nothing to tap. Say so, and point at the content:
            // the primary action seeks titles (Audit #4 — the old sole
            // action was backend jargon with no path to anything to
            // watch), and the address stays as the secondary fix, named
            // for what it does (Audit #5). Only when no filter is
            // active: a filtered empty feed has its own message above.
            if (filter == HomeFilter.All && displayRows.isEmpty() && visibleContinueWatching.isEmpty() &&
                state.visibleSections.none { it.loading } && state.fatal == null
            ) {
                item(key = "empty") {
                    // H6: the art is an illustration — the mark at 64dp
                    // inside a jade hairline ring, not a bare 56dp icon.
                    // (The viewport-centring wrapper is dropped: a Box
                    // around this state breaks the empty-state click test
                    // under Robolectric — the Button stops receiving its
                    // click — in both the fillParentMaxHeight and the
                    // screen-fraction forms. The art + the Browse CTA
                    // carry H6; centring waits for a mechanism the test
                    // can click through.)
                    EmptyState(
                        title = "Nothing here yet",
                        message = "No titles right now.",
                        icon = {
                            Box(
                                modifier = Modifier
                                    .size(120.dp) // token-exempt: empty-state art size, fixed illustration geometry
                                    .background(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = CircleShape,
                                    )
                                    .border(
                                        width = RaddTokens.Border.Hairline,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                RaddStreamMark(
                                    diameter = 64.dp, // token-exempt: empty-state art size
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        action = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Button(
                                    shape = RaddTokens.Shape.Pill,
                                    onClick = { onBrowseType(null, null) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Browse titles")
                                }
                                Spacer(Modifier.height(RaddTokens.Space.Sm))
                                // Empty catalog is usually a failed
                                // load that answered empty: Browse
                                // loops back here, Retry is the exit.
                                OutlinedButton(
                                    shape = RaddTokens.Shape.Pill,
                                    onClick = onRefresh,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Retry")
                                }
                            }
                        },
                    )
                }
            }
            // Home fix (Nov 2026): the Library strip is gone. Its two doors
            // — On this phone, Downloads — are reachable from Settings (a
            // persistent tab), and Downloads links to Local Files too; the
            // strip sat below all the rails, where almost no one scrolled,
            // and its original reason (the paste-a-link door) is gone.
            item(key = "bottomSpacer") {
                // APK4776 overlay: 56dp bottom nav + breathing room,
                // so the last posters never clip behind the nav.
                Spacer(Modifier.height(16.dp)) // token-exempt: contentPadding already clears nav, no black gap
            }
        }
        }
        }
        }
        val headerSurfaceBg = MaterialTheme.colorScheme.background
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .drawBehind {
                    if (chromeScrolled) {
                        drawRect(color = headerSurfaceBg) // opaque: scrolled poster text must not ghost through header
                        // White water-glass sheen only — no tint/gradient colour.
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.04f),
                                ),
                            ),
                        )
                    } else {
                        // Neutral scrim over hero art so white header text
                        // reads; no artwork tint, blooms or dots.
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.48f),
                                0.55f to Color.Black.copy(alpha = 0.18f),
                                1f to Color.Transparent,
                            ),
                        )
                    }
                }
                .statusBarsPadding()
        ) {
            HomeHeader(
                scrolled = chromeScrolled,
                onSearchClick = onSearchClick,
                onProfileClick = onProfileClick,
                onPremiumClick = onPremiumClick,
                onDownloadsClick = onDownloadsClick,
                kidsMode = kidsMode,
            )
            if (kidsMode) {
                KidsModeBanner(onExitKidsMode = onExitKidsMode)
            }
            HomeFilterRow(
                selected = filter,
                onSelect = { chosen ->
                    val next = chosen // tap selected tab stays, no toggle to All
                    filterName = next.name
                    filterPrefs.edit().putString("language_filter", next.name).apply()
                },
                onLiveTvClick = onLiveTvClick,
            )
            if (!isFatal && state.isOffline) {
                OfflineBanner(
                    onRetry = onRefresh,
                    modifier = Modifier.padding(start = RaddTokens.Space.Md, end = RaddTokens.Space.Md, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Sm),
                )
            }
            if (chromeScrolled) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp) // token-exempt: white water-glass edge hairline
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.35f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }
        }
    }
}


/** Painted tiles in a rail: art rule, one cell per listKey. Pure. */
internal fun homeRailPaintedCount(section: HomeSection): Int =
    homeRailItemsWithArt(section.items).distinctBy { it.listKey }.size

/**
 * Sparse-rail gate (owner 2 Jan): a settled rail painting fewer than
 * 3 tiles is a tall header + a poster or two over huge empty black,
 * so it collapses. Loading/error rails keep their skeleton row (the
 * reserved height the loaded rail lands in). If collapsing would
 * leave no content rail at all, the first sparse rail is filled to
 * 6 from the trending rail (then any fuller rail) instead of leaving
 * a blank page; with no donor it stays as the sole content. Order of
 * every kept rail is unchanged. Pure.
 */
internal fun homeRailsWithoutSparse(rows: List<HomeSection>): List<HomeSection> {
    fun sparse(section: HomeSection): Boolean =
        !section.loading && section.error == null &&
            homeRailPaintedCount(section) < 3
    val kept = rows.filterNot(::sparse)
    if (kept.any { it.items.isNotEmpty() } || rows.none(::sparse)) return kept
    // Nothing but sparse rails: fill the first from trending/fullest.
    val first = rows.first(::sparse)
    val donors = rows.filter { it !== first }
        .sortedWith(
            compareBy(
                { if (homeV4SectionSlot(it) == 20) 0 else 1 },
                { -homeRailPaintedCount(it) },
            ),
        )
        .flatMap { homeRailItemsWithArt(it.items) }
        .distinctBy { it.listKey }
        .filterNot { donor ->
            first.items.any { it.listKey == donor.listKey }
        }
    val filled = (first.items + donors).distinctBy { it.listKey }.take(6)
    val head = if (filled.size > first.items.size) first.copy(items = filled) else first
    return rows.mapNotNull { section ->
        when {
            section === first -> head
            sparse(section) -> null
            else -> section
        }
    }
}

/**
 * Rail cells actually painted: art rule, one cell per listKey AND
 * one cell per title+year+season, capped. Pure. The second dedupe
 * (UI Lane C) stops featured repetition inside one rail: twins
 * filed under different work refs / card languages share no
 * listKey, so the same title painted twice side by side. Season
 * stays in the key, so season cards of one series never collapse;
 * first (best-ranked) copy wins, before the cap so a twin never
 * eats a slot.
 */
internal fun homeRailDisplayItems(items: List<Post>, limit: Int): List<Post> =
    homeRailItemsWithArt(items)
        .distinctBy { it.listKey }
        .distinctBy {
            UserWords.titleYearKey(it.displayTitle, it.year) +
                "|" + (it.openSeason ?: it.seasonNumber ?: 0)
        }
        .take(limit)

/** Continue Watching lazy identity: listKey, never the raw post id
 *  (v2 rows share the 0/negative sentinel, so id+label collides). Pure. */
internal fun continueWatchingKey(tile: ResumeTile): String =
    tile.post.listKey + ":" + tile.workRef + ":" + tile.season + ":" + tile.episode

/** Home 100 (13 Dec): no blank placeholder cards — when a rail has real
 *  art, art-less rows drop out; if none has art (offline/tests) keep all. */
internal fun homeRailItemsWithArt(items: List<Post>): List<Post> {
    val withArt = items.filter { it.heroArtUrl != null }
    return if (withArt.isEmpty()) items else withArt
}

/** The header's tap targets for the header test. */
internal const val HomeLogoTag = "homeLogo"
internal const val HomeFilterRowTag = "homeFilterRow"
internal const val HomeLanguageRowTag = "homeLanguageRow"
internal const val HomeCategoriesTag = "homeCategories"
/** The feed itself, so tests can scroll it deterministically by index. */
internal const val HomeFeedTag = "homeFeed"

/**
 * The Home header (P0-4, 2027 Home fix): a single-line logo left — the
 * mark at 24dp cap height plus the wordmark on one line — with the escape
 * hatches on the right: search glyph (the Search tab), profile
 * avatar. The centred two-line wordmark is gone: users know what app
 * they opened, and the top bar's job is escape hatches, not brand
 * vanity. The solid background plate once scrolled stays — a transparent
 * header lets bright poster text collide behind the logo.
 */
@Composable
internal fun HomeHeader(
    scrolled: Boolean = false,
    onSearchClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    /** Approved mockup premium crown door. */
    onPremiumClick: () -> Unit = onProfileClick,
    /** Downloads door — kids only; normal Home uses the bottom bar. */
    onDownloadsClick: () -> Unit = {},
    /** Kids: Live TV channels are unfiltered — no door, no rail (below). */
    kidsMode: Boolean = false,
    /** Exact Home-family reuse (Live/Search): editable field in the
     * same R + smoke-search + crown geometry, never a copied header. */
    searchContent: (@Composable RowScope.() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onLogoClick: (() -> Unit)? = null,
) {
    val design = com.raddstream.app.ui.theme.LocalAppDesign.current
    // White water-glass header over hero art: white R, wide white
    // glass search pill, gold crown. No green tint/gradient/dots, no
    // wordmark, no extra icons.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), // token-exempt: exact 12dp header margin
        horizontalArrangement = Arrangement.spacedBy(10.dp), // token-exempt: approved mockup header geometry
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp) // token-exempt: 48dp touch, 36dp visual plate inside
                .then(if (onLogoClick != null) Modifier.clickable(onClick = onLogoClick) else Modifier)
                .testTag(HomeLogoTag)
                .semantics {
                    contentDescription =
                        design.headerTitle.ifBlank { design.appName.ifBlank { Brand.name } }
                },
            contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier = Modifier
                .size(36.dp) // token-exempt: approved layout R plate
                .clip(RoundedCornerShape(10.dp)) // token-exempt: approved layout R plate
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.06f),
                        ),
                    ),
                )
                .border(
                    RaddTokens.Border.Hairline,
                    Color.White.copy(alpha = 0.14f),
                    RoundedCornerShape(10.dp), // token-exempt: approved layout R plate
                ),
            contentAlignment = Alignment.Center,
          ) {
            if (design.headerLogoUrl.isNotBlank()) {
                // Team5 lightness: 36dp plate -> 144px request with
                // stable keys, not the server's full-size logo file.
                val logoContext = androidx.compose.ui.platform.LocalContext.current
                val logoRequest = remember(design.headerLogoUrl) {
                    coil3.request.ImageRequest.Builder(logoContext)
                        .data(design.headerLogoUrl)
                        .size(144, 144)
                        .memoryCacheKey("${design.headerLogoUrl}@144")
                        .placeholderMemoryCacheKey("${design.headerLogoUrl}@144")
                        .diskCacheKey(design.headerLogoUrl)
                        .build()
                }
                coil3.compose.AsyncImage(
                    model = logoRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = "R",
                    style = TextStyle(
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White,
                                Color.White.copy(alpha = 0.72f),
                            ),
                        ),
                        fontSize = brandSp(20),
                        lineHeight = brandSp(22),
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                    ),
                    maxLines = 1,
                )
            }
          }
        }
        if (searchContent != null) {
            searchContent()
        } else Box(
            modifier = Modifier.weight(1f).height(48.dp) // token-exempt: 48dp touch, 38dp visual inside
                .clickable(onClick = onSearchClick)
                .testTag("homeSearchPill")
                .semantics { contentDescription = "Search movies, series…" },
            contentAlignment = Alignment.Center,
        ) { Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp) // token-exempt: exact search 38dp glass
                .clip(RaddTokens.Shape.SearchGlass)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                    ),
                )
                .border(
                    RaddTokens.Border.Hairline,
                    Color.White.copy(alpha = 0.35f),
                    RaddTokens.Shape.SearchGlass,
                )
                .padding(start = 12.dp, end = 12.dp), // token-exempt: best-target search geometry
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp), // token-exempt: approved mockup search geometry
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_action_search),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp), // token-exempt: best-target search glyph
            )
            // Static, clear placeholder — never a rotating hero title.
            Text(
                text = "Search movies, series…",
                color = Color.White.copy(alpha = 0.90f),
                fontSize = brandSp(14),
                lineHeight = brandSp(17),
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } }
        if (trailingContent != null) {
            trailingContent()
        } else if (kidsMode) {
            IconButton(
                onClick = onDownloadsClick,
                modifier = Modifier.size(RaddTokens.Touch.MinTarget).testTag("homeDownloadsButton"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_download),
                    contentDescription = "Downloads",
                    tint = Color.White,
                    modifier = Modifier.size(RaddTokens.Icon.Lg),
                )
            }
            IconButton(
                onClick = onProfileClick,
                modifier = Modifier.size(RaddTokens.Touch.MinTarget).testTag("homeProfileButton"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_user),
                    contentDescription = "Profile",
                    tint = Color.White,
                    modifier = Modifier.size(RaddTokens.Icon.Lg),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 48.dp) // token-exempt: crown 48dp touch
                    .clickable(onClick = onPremiumClick)
                    .testTag("homePremiumCrown")
                    .semantics {
                        contentDescription = "Premium"
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center,
            ) {
                PremiumCrownGlyph()
            }
        }
    }
}

/** Same header background as a Modifier, for pages whose header
 * is a Column (Home/Live/Search) instead of a Box. */
internal fun Modifier.headerDotBackground(primary: androidx.compose.ui.graphics.Color, bg: androidx.compose.ui.graphics.Color): Modifier =
    // Owner 2 Jan: white water-glass, no green tint/gradient/dots.
    // [primary] is kept in the signature for existing callers and is
    // deliberately not painted.
    this.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f), bg)))

/** Main-page header background: white water-glass sheen over the
 * page background, shared by Home/Live/Search/Downloads/MyList.
 * No green tint, coloured gradient or dot pattern. */
@Composable
internal fun HeaderBackgroundBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier.fillMaxWidth()
            .background(bg)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f), bg),
                ),
            )
    ) {
        content()
    }
}

/** Rehan 26 Dec: same own header search + tabs on every main page,
 * so search/switch works anywhere. Own header design kept. */
@Composable
internal fun MainPageHeader(
    onSearchClick: () -> Unit = {},
    onTabClick: (HomeFilter) -> Unit = {},
    onLiveTvClick: () -> Unit = {},
    onPremiumClick: () -> Unit = {},
) {
    HeaderBackgroundBox {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            HomeHeader(onSearchClick = onSearchClick, onPremiumClick = onPremiumClick)
            HomeFilterRow(selected = null, onSelect = onTabClick, onLiveTvClick = onLiveTvClick)
        }
    }
}

/** Gold premium crown, drawn (no crown drawable in the app yet). */
@Composable
internal fun PremiumCrownGlyph() {
    Canvas(modifier = Modifier.size(26.dp).testTag("homePremiumCrownGlyph")) { // token-exempt: crown reads beside 36dp R plate
        val w = size.width
        val h = size.height
        // Lane A: glyph inset inside its canvas — tips at the very
        // edge read as clipped beside the status bar.
        val crown = Path().apply {
            moveTo(w * 0.14f, h * 0.76f)
            lineTo(w * 0.10f, h * 0.34f)
            lineTo(w * 0.36f, h * 0.54f)
            lineTo(w * 0.50f, h * 0.24f)
            lineTo(w * 0.64f, h * 0.54f)
            lineTo(w * 0.90f, h * 0.34f)
            lineTo(w * 0.86f, h * 0.76f)
            close()
        }
        drawPath(crown, color = RaddMockupCrownGold)
        drawRect(
            color = RaddMockupCrownGold,
            topLeft = Offset(w * 0.16f, h * 0.80f),
            size = androidx.compose.ui.geometry.Size(w * 0.68f, h * 0.10f),
        )
    }
}

// Cast removed (owner, 28 Dec 2026; route-picker already gone since
// 13 Dec after a device tap-exit). Do not re-add a cast entry point.

/**
 * Screens sprint (23 Dec 2026): the one dismissible Home banner.
 * Priority urgent/critical broadcast > trial > panel text / other
 * broadcast (the Live TV announcement) > sync line. Pure, so the
 * order is pinned by a test; dismissing the winner removes its
 * input (ViewModel state or a local dismissed flag) and the next
 * choice falls out of the same call. Offline is not a choice here:
 * it is live state and always paints beside the winner.
 */
internal sealed interface HomeBannerChoice {
    data class Broadcast(val broadcast: PanelBroadcast) : HomeBannerChoice
    data class Trial(val daysRemaining: Int) : HomeBannerChoice
    data class Panel(val text: String) : HomeBannerChoice
    data class Sync(val text: String) : HomeBannerChoice
}

internal fun homeBannerChoice(
    broadcasts: List<PanelBroadcast>,
    trialDays: Int?,
    panelText: String,
    panelDismissed: Boolean,
    syncText: String?,
    syncDismissed: Boolean,
): HomeBannerChoice? {
    val urgent = broadcasts.firstOrNull {
        it.severity.lowercase() in setOf("urgent", "critical")
    }
    if (urgent != null) return HomeBannerChoice.Broadcast(urgent)
    if (trialDays != null) return HomeBannerChoice.Trial(trialDays)
    if (panelText.isNotBlank() && !panelDismissed) {
        return HomeBannerChoice.Panel(panelText)
    }
    broadcasts.firstOrNull()?.let { return HomeBannerChoice.Broadcast(it) }
    if (!syncText.isNullOrBlank() && !syncDismissed) {
        return HomeBannerChoice.Sync(syncText)
    }
    return null
}

/**
 * P0-5: one status-strip row — a compact one-line message on the tonal
 * surface with an explicit 48dp dismiss (the pinned touch floor; the
 * audit's 32dp visual ideal yields to it, see the strip comment in
 * [HomeContent]). [HomeContent] renders one dismissible banner max
 * ([homeBannerChoice]); the offline live-state banner rides beside it.
 * The strip shows each row only when its message matters: a broadcast,
 * a stale/offline sync line, the trial note (which rides the existing
 * [TrialNoteLine] instead), the offline banner (live state, no
 * dismiss — it clears when the phone is back online).
 */
@Composable
private fun HomeStatusRow(
    text: String,
    onDismiss: () -> Unit,
    dismissDescription: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = RaddTokens.Space.Gutter),
        shape = RaddTokens.Shape.Input,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = RaddTokens.Space.Md, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs, end = RaddTokens.Space.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                // Status/broadcast text is critical: wrap in full.
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(RaddTokens.Touch.MinTarget),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_close),
                    contentDescription = dismissDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The Live TV rail, so tests can find it without the title. */
internal const val LiveTvRailTag = "homeLiveTvRail"

/** P0-2: how many channels the Home rail shows — a rail, not the grid. */
private const val LIVE_TV_RAIL_LIMIT = 10

/** P0-2: the rail's channel-card width — a 16:9 logo plate + name + meta. */
private const val LIVE_TV_RAIL_CARD_WIDTH_DP = 108 // Home Live rail card width for clean logo + name

/**
 * P0-2 (2027 Home fix): the Live TV rail — the replacement destination
 * for the Live TV tab. A contextual rail after Rail 1, interleaved with
 * the other contextual rails: favourites first (the channels the viewer
 * starred), then the rest. A tap opens the Live TV destination
 * ([onLiveTvClick]); the star toggles in place. The tiles are the
 * Live TV screen's own [LiveTvChannelCard], so the LIVE badge, the logo
 * plate and the meta line are the same card in both places. No rail while
 * the channels have not loaded — an empty Live TV is no rail, not an
 * empty rail.
 */
/**
 * Owner (13 Dec): Home Live TV rail order — logo-bearing channels only
 * (logo-less drop out while any logo exists, the 13 Dec placeholder
 * rule), favourites first in registry order, the rest shuffled by
 * [seed] so each Home open shows a fresh mix. Pure, so the
 * favourites-first + deterministic-per-seed contract is unit-pinned.
 */
internal fun liveTvRailOrder(
    channels: List<LiveTvChannel>,
    favoriteChannelIds: Set<Int>,
    seed: Long,
    limit: Int,
    deadChannelIds: Set<Int> = emptySet(),
): List<LiveTvChannel> {
    // One card per channel id: the rail key is the id, so a twin
    // filing painted duplicate cards and collided lazy keys.
    val unique = channels.distinctBy { it.id }
    val withLogo = unique.filter { !it.logoUrl.isNullOrBlank() }
    val pool = if (withLogo.isEmpty()) unique else withLogo
    // Alive favourites first, alive shuffled, dead only fill leftover
    // slots — a dead favourite must not headline the rail.
    val (alive, dead) = pool.partition { it.id !in deadChannelIds }
    val (favourites, rest) = alive.partition { it.id in favoriteChannelIds }
    val (deadFavourites, deadRest) = dead.partition { it.id in favoriteChannelIds }
    return (favourites + rest.shuffled(Random(seed)) + deadFavourites + deadRest).take(limit)
}

@Composable
internal fun LiveTvRail(
    channels: List<LiveTvChannel>,
    favoriteChannelIds: Set<Int>,
    onLiveTvClick: () -> Unit,
    /** Tap plays this channel at once; See all opens the full list. */
    onPlayChannel: (LiveTvChannel) -> Unit = {},
    onToggleFavorite: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** NV-3 (Dec 2026): learned-dead channel ids — a rail card marks itself unavailable. */
    deadChannelIds: Set<Int> = emptySet(),
) {
    if (channels.isEmpty()) {
        // b3718: never vanish — a compact door while channels load or
        // after a failed fetch (Live TV screen owns retry).
        Column(modifier = modifier.testTag(LiveTvRailTag)) {
            // One door only: the Watch row below (header See All duplicated it).
            HomeV4SectionHeader(title = "Live Channels")
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = CardGeometry.HOME_RAIL_MARGIN_DP.dp)
                    .clip(RaddTokens.Shape.Card)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(onClick = onLiveTvClick)
                    .padding(RaddTokens.Space.Md)
                    .testTag("homeLiveTvEntry"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Box(
                    Modifier.size(RaddTokens.Space.Sm).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Text(
                    "Watch live channels",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(16.dp)) // token-exempt: Home v4 mockup Live-to-next gap
        }
        return
    }
    // Owner (13 Dec): a fresh shuffle every Home open so the rail feels
    // alive, favourites still first. The seed is remembered for this
    // composition only — recompositions (scroll, state ticks) never
    // reshuffle under the viewer's finger; leaving and returning to
    // Home composes a new rail and a new order.
    val shuffleSeed = remember { Random.nextLong() }
    val railChannels = remember(channels, favoriteChannelIds, shuffleSeed, deadChannelIds) {
        liveTvRailOrder(channels, favoriteChannelIds, shuffleSeed, LIVE_TV_RAIL_LIMIT, deadChannelIds)
    }
    Column(modifier = modifier.testTag(LiveTvRailTag)) {
        HomeV4SectionHeader(
            title = "Live Channels",
            onSeeAll = onLiveTvClick,
            seeAllDescription = "View all Live TV",
        )
        MediaRail(
            items = railChannels,
            key = { channel -> channel.id },
            itemWidthDp = LIVE_TV_RAIL_CARD_WIDTH_DP,
            edgeFade = true,
            itemGapDp = 6, // Home v4 mockup Live gap
        ) { channel ->
            LiveTvChannelCard(
                channel = channel,
                onClick = { onPlayChannel(channel) },
                isFavorite = channel.id in favoriteChannelIds,
                isDead = channel.id in deadChannelIds,
                onFavoriteClick = { onToggleFavorite(channel.id) },
                homeRail = true,
                isSelected = channel.id == railChannels.firstOrNull()?.id,
            )
        }
        Spacer(Modifier.height(16.dp)) // token-exempt: Home v4 mockup Live-to-next gap
    }
}

/**
 * Approved mockup tabs under search, over hero art: Trending /
 * Movies / Series / Asian / Anime / Live TV. Selected = bold white 15sp, no underline; others grey. No pills.
 * All six share the full width by label length ([homeV4TabWeight])
 * so Live TV never clips at 360dp; the Home swipe gesture still
 * moves between the five content tabs.
 */
@Composable
internal fun HomeFilterRow(
    // Null on non-Home main pages: no tab is falsely shown selected
    // (APK4835 tester: tabs persist confusingly on Live/Downloads).
    selected: HomeFilter?,
    onSelect: (HomeFilter) -> Unit,
    modifier: Modifier = Modifier,
    onLiveTvClick: () -> Unit = {},
) {
    val tabsScroll = homeTabsScroll(
        androidx.compose.ui.platform.LocalDensity.current.fontScale,
    )
    // Tablet/foldable: the five tabs share width by weight, so on a
    // 1280dp window they spread edge to edge with phone-sized labels
    // lost in ~200dp seats (Limrun tablet, 31 Dec 2026). Cap and
    // centre the row at the shared wide-row width, same as the
    // bottom nav; phone widths are below the cap and unchanged.
    val tabHaptics = LocalHapticFeedback.current
    var tabDragX by remember { mutableStateOf(0f) }
    val latestSelected by rememberUpdatedState(selected)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (selected != null && !tabsScroll) {
                    Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { tabDragX = 0f },
                            onHorizontalDrag = { _, dragAmount -> tabDragX += dragAmount },
                            onDragCancel = { tabDragX = 0f },
                            onDragEnd = {
                                val cur = latestSelected ?: return@detectHorizontalDragGestures
                                val next = nextHomeV4Tab(cur, tabDragX)
                                tabDragX = 0f
                                if (next != cur) {
                                    tabHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(next)
                                }
                            },
                        )
                    }
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
    Row(
        modifier = Modifier
            .widthIn(max = ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP.dp)
            .fillMaxWidth()
            .then(
                if (tabsScroll) Modifier.horizontalScroll(rememberScrollState())
                else Modifier,
            )
            .padding(start = 12.dp, end = 12.dp) // token-exempt: approved mockup tab geometry
            .testTag(HomeFilterRowTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (tabsScroll) {
            Arrangement.spacedBy(18.dp) // token-exempt: large-font tab gap
        } else {
            Arrangement.Start
        },
    ) {
        HomeV4Tabs.forEach { filter ->
            val isSelected = filter == selected
            val label = homeV4TabLabel(filter)
            val indicatorWidth by animateDpAsState(
                targetValue = if (isSelected) 32.dp else 0.dp,
                animationSpec = RaddMotion.fastSpatial(),
                label = "homeTabIndicatorWidth",
            )
            val indicatorAlpha by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (isSelected) 1f else 0f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                label = "homeTabIndicatorAlpha",
            )
            Column(
                modifier = Modifier
                    .then(
                        if (tabsScroll) Modifier.padding(horizontal = 4.dp) // token-exempt: large-font tab inset
                        else Modifier.weight(homeV4TabWeight(label)),
                    )
                    .heightIn(min = 48.dp) // token-exempt: tab 48dp touch, one baseline
                    .selectable(selected = isSelected, role = Role.Tab) { onSelect(filter) }
                    .testTag("filterChip_${filter.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    label,
                    // Same size both states: selected size jump moved baseline.
                    fontSize = brandSp(14),
                    lineHeight = brandSp(20),
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.80f),
                    style = TextStyle(shadow = RaddTokens.Elevation.TextShadow.HeroTitle),
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                )
                // White tapered underline with a soft white glow halo.
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp) // token-exempt: underline gap
                        .width(indicatorWidth)
                        .height(5.dp), // token-exempt: luminous indicator glow bounds
                    contentAlignment = Alignment.Center,
                ) {
                    if (indicatorAlpha > 0.01f) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.28f * indicatorAlpha)),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(2.5.dp) // token-exempt: crisp luminous indicator core
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.18f * indicatorAlpha),
                                            Color.White.copy(alpha = indicatorAlpha),
                                            Color.White.copy(alpha = 0.18f * indicatorAlpha),
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            }
        }
        // Approved layout tabs end at Anime; Live TV is bottom nav.
    }
    }
}

/**
 * Home v4 exact mockup section header: 15sp bold title at 12dp,
 * green "See all ›" 10sp at the right edge, 24dp to the rail.
 */
@Composable
internal fun HomeV4SectionHeader(
    title: String,
    onSeeAll: (() -> Unit)? = null,
    seeAllDescription: String = "See all $title",
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp), // token-exempt: Home v4 mockup section geometry
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = brandSp(16),
            lineHeight = brandSp(20),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            // Section title wraps instead of truncating.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
        if (onSeeAll != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RaddTokens.Shape.Pill)
                    .clickable { onSeeAll() }
                    .padding(horizontal = 8.dp)
                    .semantics {
                        contentDescription = seeAllDescription
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "See All ›",
                    fontSize = brandSp(12),
                    lineHeight = brandSp(16),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp)) // token-exempt: best-target header-to-rail gap
}

/** Mockup category gradient palettes, in card order. */

/**
 * Home v4 exact mockup Categories: title, then 75x32dp image
 * cards All/Punjabi/Hindi/Urdu/Pakistan/Action. Real poster art
 * (darkened) replaces the placeholder gradient when a matching
 * title exists; the gradient is the honest fallback, never blank.
 */
@Composable
internal fun HomeCategoriesRow(
    selected: HomeFilter,
    pool: List<Post>,
    onSelect: (HomeFilter) -> Unit,
    onFacetSelected: (genre: String?, industry: String?, language: String?, network: String?) -> Unit,
    modifier: Modifier = Modifier,
    artLoading: Boolean = false,
) {
    // Best target: dark charcoal glass chips (tall image cards
    // superseded 14:09/14:11), only selected jade fill + white bold.
    Column(modifier = modifier.testTag(HomeCategoriesTag)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp), // token-exempt: best-target margin
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Categories",
                fontSize = brandSp(16),
                lineHeight = brandSp(20),
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
        val categoriesScrollState = rememberScrollState()
        val canScrollForward by remember { derivedStateOf { categoriesScrollState.canScrollForward } }
        val canScrollBackward by remember { derivedStateOf { categoriesScrollState.canScrollBackward } }
        val bg = MaterialTheme.colorScheme.background
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .blockParentTabSwipe()
                    .horizontalScroll(categoriesScrollState)
                    .padding(horizontal = 12.dp), // token-exempt: rail margin
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                HomeV4Categories.forEach { category ->
                    val isSelected = category.filter != null && category.filter == selected
                    Box(
                        modifier = Modifier
                            .heightIn(min = RaddTokens.Touch.MinTarget)
                            .clickable {
                                val filter = category.filter
                                if (filter != null) onSelect(filter)
                                else onFacetSelected(category.genre, category.industry, null, null)
                            }
                            .testTag("homeCategory_${category.label}")
                            .semantics {
                                contentDescription = "${category.label} category"
                                role = Role.Button
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .height(34.dp) // token-exempt: tonal pill visual inside 48dp touch seat
                                .clip(RaddTokens.Shape.Pill)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                .border(
                                    RaddTokens.Border.Hairline,
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    RaddTokens.Shape.Pill,
                                )
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = category.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
            // Categories edge fades (verified UI Lane C): right
            // fade while more chips sit off-edge, left fade once
            // scrolled — a hard-cut chip at either edge reads as
            // broken, not scrollable. Paint-only, taps pass through.
            if (canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(36.dp)
                        .height(RaddTokens.Touch.MinTarget)
                        .background(
                            Brush.horizontalGradient(
                                0f to Color.Transparent,
                                0.65f to bg.copy(alpha = 0.6f),
                                1f to bg,
                            ),
                        ),
                )
            }
            if (canScrollBackward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(24.dp)
                        .height(RaddTokens.Touch.MinTarget)
                        .background(
                            Brush.horizontalGradient(
                                0f to bg,
                                0.35f to bg.copy(alpha = 0.6f),
                                1f to Color.Transparent,
                            ),
                        ),
                )
            }
        }
    }
}


/**
 * H11 (2027 Home fix, round 2): the My List strip — the viewer's saved
 * titles as a rail just above rail 1, so the saved titles are one tap away
 * instead of a tab away. A doorway, not a second My List: the tiles open
 * Detail, the play button starts the work at once (APP-06 one-tap play,
 * is no remove × on the tiles — a × on a horizontal rail is a
 * slipping-thumb trap, and the My List screen already owns removal. No
 * dedupe against the rails below: the same title in "My List" and a
 * genre rail is legitimate, like Netflix. Progress comes only from a
 * real Continue Watching row ([continueWatchingMatchFor]) — never
 * invented. NV-1 (Dec 2026): the header carries a "See all" ([onSeeAll])
 * to the full My List — the strip used to have none, on the claim the
 * full list lived in a Library tab, but there is no Library tab (the
 * bottom bar is Home / Search / Downloads / Profile) and the only doors
 * were Dashboard and Profile. Null outside navigation: no "See all", so
 * the goldens do not move. The strip renders only when `savedPosts` is non-empty;
 * an empty My List is no strip, not an empty rail. The entrance matches
 * the rails (S7 spring, inspection-mode immediate, reduced-motion
 * fade-only) — the strip is a rail, so it enters like one.
 */
@Composable
internal fun MyListStrip(
    savedPosts: List<Post>,
    continueWatching: List<ResumeTile>,
    onPostClick: (Post) -> Unit,
    onPlayClick: (Post) -> Unit = {},
    /** NV-1 (Dec 2026): the header's "See all" to the full My List. */
    onSeeAll: (() -> Unit)? = null,
    /** Toggle for each tile's check button (removes from My List). */
    onToggleMyList: (Post) -> Unit = {},
    /** Home card width — the strip is a home rail, so it sizes like one. */
    itemWidthDp: Int = CardGeometry.RAIL_CARD_WIDTH_DP,
    modifier: Modifier = Modifier,
    /**
     * P2-12 (audit B-43): the entered-ids set, copied from My List
     * (MyListScreen, round 6 §4) — the set lives in [HomeContent], above
     * the LazyColumn, under the strip's lazy item key ([MyListStripEnterId]).
     * The strip is a rail, so it enters like one: once per visit, never
     * replayed on scroll-back. Defaults keep standalone callers
     * (Paparazzi goldens, which render under inspection mode) compiling.
     */
    enteredIds: Set<String> = emptySet(),
    onEntered: (String) -> Unit = {},
    /**
     * Round 6 (motion): the shared-element scopes — see [HomeScreen].
     * Both null by default; dormant until infra wires them.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val inInspectionMode = LocalInspectionMode.current
    val reduceMotion = rememberReduceMotion()
    // P2-12 (audit B-43): the strip carries no stagger delay — it fades
    // in at once — but the fade still replayed on scroll-back, because
    // the old local `visible` state died with the recycled slot. The
    // parent set outlives the slot: once entered, the strip renders
    // settled.
    val isEntered = MyListStripEnterId in enteredIds
    LaunchedEffect(Unit) {
        if (inInspectionMode) return@LaunchedEffect
        if (MyListStripEnterId in enteredIds) return@LaunchedEffect
        onEntered(MyListStripEnterId)
    }
    // Reserve the strip's full height from the first frame: fade via
    // alpha only, never AnimatedVisibility/slide, so rails below do
    // not jump when the strip enters on scroll.
    val stripAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isEntered || inInspectionMode) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 180),
        label = "myListStripAlpha",
    )
    Box(Modifier.clipToBounds().graphicsLayer { alpha = stripAlpha }) {
        Column(modifier = modifier.testTag(MyListStripTag)) {
            HomeV4SectionHeader(
                title = "My List",
                onSeeAll = onSeeAll,
                seeAllDescription = "View all My List",
            )
            MediaRail(
                items = homeRailItemsWithArt(savedPosts).distinctBy { it.listKey },
                key = { post -> post.listKey },
                contentPadding = PaddingValues(horizontal = CardGeometry.HOME_RAIL_MARGIN_DP.dp),
                itemWidthDp = itemWidthDp,
                edgeFade = true,
                itemGapDp = CardGeometry.HOME_RAIL_GAP_DP,
            ) { post ->
                // H11: the progress of the real Continue Watching row for
                // this title, if one exists — the "S1:E3 · 20 min left"
                // label and the bar. A title not being watched shows the
                // poster with no progress, never an invented one.
                val match = continueWatchingMatchFor(post, continueWatching)
                PosterCard(
                    post = post,
                    onClick = { onPostClick(post) },
                    // APP-06 one-tap play, same as the My List screen.
                    onPlayClick = { onPlayClick(post) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    // Refined direction (21:51 PKT 27 Nov 2026): the meta
                    // line is the LANGUAGE only (year and rating live on
                    // Detail), so it fits the 100dp rail card; the type
                    // stays in the tile's spoken sentence and on Detail.
                    // Two title lines, like the rails, so
                    // long titles do not truncate mid-word.
                    titleMaxLines = 2,
                    homeRailStyle = true,
                    isInMyList = true,
                    progressFraction = match?.progressFraction,
                    progressLabel = match?.resumeLabel,
                )
            }
            Spacer(Modifier.height(16.dp)) // token-exempt: approved mockup section gap
        }
    }
}

/** H11: the My List strip, so tests can find it without the title. */
internal const val MyListStripTag = "homeMyListStrip"

/** P2-12 (audit B-43): the My List strip's identity in Home's entered set — the same string as its lazy item key in [HomeContent]. */
internal const val MyListStripEnterId = "myListStrip"

/**
 * The operator's published APK is opened by the system browser/download manager via
 * ACTION_VIEW. Installing stays the platform's job — this app never asks for
 * REQUEST_INSTALL_PACKAGES and never starts an install itself.
 */
private fun openDownload(context: Context, url: String): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
} catch (_: ActivityNotFoundException) {
    Toast.makeText(context, "No browser to open this.", Toast.LENGTH_LONG).show()
    false
}

/**
 * One announcement from the admin panel. The severity picks the container: the
 * operator's urgent note reads urgent on the phone too, and an info note stays
 * quiet. A broadcast is plain text from the panel — never a link, never a button —
 * so there is nothing to tap except the dismiss.
 */
/** Offline strip: shared OfflineBanner in CommonUi (text + Retry). */

/**
 * B3 (home review, Nov 2026): the empty Continue Watching rail — one
 * quiet line, never a big card. A new viewer has no history; the old
 * placeholder card hijacked the fold for a feature with nothing to show.
 * The clock icon says what the row is, the text says what to do, and
 * Browse opens Browse with no type. There is no "Continue watching"
 * heading above it — the heading belongs to the real rail, with rows
 * under it. A4-F2: the caller gates this on [HomeUiState.hasWatchHistory],
 * so it never shows on a first run — there it read as an error on a
 * populated Home, and 
 */
@Composable
private fun StartWatchingPlaceholder(onBrowse: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Screenshot-fix D7 (2026-11-16): 8dp vertical, not 12dp —
            // the third dead gap in the hero stack, above this row.
            .padding(horizontal = RaddTokens.Space.Gutter, vertical = RaddTokens.Space.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_history),
            contentDescription = "History",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(RaddTokens.Icon.Lg),
        )
        Text(
            text = "No active shows",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onBrowse) {
            Text(
                text = "Browse",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * UI-fix P0-3: the trial note as one dismissible line, not a card. The free
 * trial is granted silently; without this line the viewer loses VIP features
 * after 3 days with no prior explanation. A dismissed note never returns.
 * The line names no quality: with the quality gate off, free playback is
 * uncapped (4K proven free 2026-11-17), so a 720p claim would be false —
 * the Settings account card follows the same rule (AccountCardCopy).
 *
 * Audit #13: the bare line read as stray small print sitting in the
 * content flow — it rides a tonal surface now, the same treatment as the
 * Live TV banner and the offline strip. Audit #12: the dismiss is an
 * explicit 48dp button in the line's end corner, like the other two
 * dismissals on this screen.
 */
@Composable
private fun TrialNoteLine(daysRemaining: Int, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = RaddTokens.Space.Gutter),
        shape = RaddTokens.Shape.Input,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            // Compact one-line strip: the 48dp dismiss sets the height;
            // extra vertical padding made a tall empty card that pushed
            // the hero down (golden homeLoaded, 24 Dec 2026).
            modifier = Modifier.fillMaxWidth().padding(start = RaddTokens.Space.Md, end = RaddTokens.Space.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_action_star_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(RaddTokens.Icon.Standard),
            )
            Text(
                text = if (daysRemaining == 1) {
                    "Free Premium: 1 day left"
                } else {
                    "Free Premium: $daysRemaining days left"
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(RaddTokens.Touch.MinTarget),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_close),
                    contentDescription = "Dismiss trial note",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BroadcastBanner(broadcast: PanelBroadcast, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (container, onContainer) = when (broadcast.severity.lowercase()) {
        "urgent", "critical" -> scheme.surfaceVariant to scheme.onSurfaceVariant
        "warning" -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.primaryContainer to scheme.onPrimaryContainer
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth().padding(horizontal = RaddTokens.Space.Gutter),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = RaddTokens.Space.Gutter, top = RaddTokens.Space.Md, bottom = RaddTokens.Space.Md, end = RaddTokens.Space.Xs),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    broadcast.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = onContainer,
                )
                if (broadcast.body.isNotBlank()) {
                    Spacer(Modifier.height(RaddTokens.Space.Micro))
                    Text(
                        broadcast.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = onContainer,
                    )
                }
            }
            // Audit #12: the dismiss is an explicit 48dp button in the
            // banner's top-end corner — the same size and corner as the
            // Continue Watching remove and the trial-note dismiss.
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(RaddTokens.Touch.MinTarget),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_close),
                    contentDescription = "Dismiss announcement",
                    tint = onContainer,
                )
            }
        }
    }
}

@Composable
/**
 * The update dialog. A required update — this build is below the operator's
 * minimum — offers no "Later" and cannot be dismissed: the viewer cannot
 * keep using a build the operator has withdrawn.
 */
internal fun AppUpdateDialog(
    required: Boolean,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
    sizeBytes: Long = 0,
    message: String = "",
) {
    CenteredMockupDialog(
        onDismissRequest = if (required) ({}) else onDismiss,
        icon = ImageVector.vectorResource(R.drawable.ic_action_update),
        title = Brand.copy(
            if (required) "update_required_title" else "update_title",
            if (required) "Update required" else "A new ${Brand.name} is ready",
        ),
        primaryLabel = Brand.copy("update_now", "Update now"),
        onPrimary = onUpdateNow,
        secondaryLabel = if (required) null else "Later",
        onSecondary = onDismiss,
    ) {
        Text(
            message.ifBlank {
            Brand.copy(
                if (required) "update_required_message" else "update_message",
                if (required) {
                    "Update ${Brand.name} to keep watching."
                } else {
                    "Update now for the latest titles, live TV and fixes."
                },
                "name" to Brand.name,
            )
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // A viewer on mobile data wants to know what the tap costs
        // before tapping it. No size published, no line — an absent
        // number is not a zero-byte download.
        if (sizeBytes > 0) {
            Text(
                text = "Download size: ${Formatter.formatShortFileSize(LocalContext.current, sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Forced-update blocking screen: no dismiss, no catalog. Shown
 * only when AppUpdate.from proved a sane https update config with
 * min/latest above this build; the one action opens the update.
 */
@Composable
internal fun ForcedUpdateScreen(
    message: String,
    sizeBytes: Long,
    modifier: Modifier = Modifier,
    onUpdateNow: () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxSize()
            .padding(RaddTokens.Space.Lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            Brand.copy("update_required_title", "Update required"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(RaddTokens.Space.Md))
        Text(
            message.ifBlank {
                "Update ${Brand.name} to keep watching."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (sizeBytes > 0) {
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            Text(
                "Download size: " + Formatter.formatShortFileSize(
                    LocalContext.current, sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Lg))
        Button(onClick = onUpdateNow) {
            Text(Brand.copy("update_now", "Update now"))
        }
    }
}

/**
 * MX #7 — Kids Lock: the slim banner that says Kids Mode is on and offers
 * the way out. One row, pinned above the feed: a lock, the words, and an
 * Exit button that raises the PIN dialog — the mode never ends on a tap
 * alone. The jade accent is the same one the player uses for its own
 * locked state, so a locked screen reads locked everywhere.
 */
@Composable
private fun KidsModeBanner(
    onExitKidsMode: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = RaddTokens.Space.Gutter)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
            )
            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_lock),
            contentDescription = "Lock",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(RaddTokens.Icon.Md),
        )
        Text(
            text = "Kids Mode is on",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onExitKidsMode) {
            Text("Exit")
        }
    }
}

/**
 * Home fix (Nov 2026): the Library strip is gone (item 8). Its two doors —
 * On this phone, Downloads — are reachable from Settings (a persistent
 * tab), and Downloads links to Local Files too; the strip sat below all
 * the rails, where almost no one scrolled, and its original reason (the
 * paste-a-link door) is gone. The LibraryStrip and LibraryTile
 * composables were removed with it — nothing else referenced them.
 */

/**
 * UI-fix P1-H3/H4/H5: one "Browse" row of the catalog's own facet chips —
 * genres, industries, and languages (the server already serves
 * `language=`; the chips waited for a Search language filter to land on,
 * and it has now). A5 (user decision 04:42 PKT 20 Nov): the type
 * jump-offs (All / Movies / Series / Anime) are gone — they duplicated
 * the filter row above, and Home has one filter row only. Internal so
 * HomeSectionMarginsTest can pin the 16dp margin.
 */
@Composable
internal fun BrowseSection(
    facets: FacetsResponse?,
    pool: List<Post> = emptyList(),
    onRankingClick: () -> Unit = {},
    onCollectionsClick: () -> Unit = {},
    onFacetSelected: (genre: String?, industry: String?, language: String?, network: String?) -> Unit,
) {
    val chips = remember(facets) { browseFacetChips(facets) }
    // No chips = no section; never an empty black header (APK4634).
    if (!browseSectionVisible(chips.size)) return
    // Home v4 exact mockup Networks at the bottom: 82x52dp cards.
    // Real facet names replace the mockup network placeholders;
    // a tap lands on Search with that facet applied.
    Column {
        // Ranking/Collections doors (APK4779 flaw: routes, no door).
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), // token-exempt: door row margin
            horizontalArrangement = Arrangement.spacedBy(8.dp), // token-exempt: door gap
        ) {
            listOf("Ranking" to onRankingClick, "Collections" to onCollectionsClick).forEach { (label, click) ->
                Box(
                    modifier = Modifier.weight(1f).height(44.dp) // token-exempt: door height
                        .clip(RoundedCornerShape(10.dp)) // token-exempt: door radius
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { click() }
                        .semantics { contentDescription = label; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontSize = brandSp(13), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(12.dp)) // token-exempt: door-to-networks gap
        HomeV4SectionHeader(title = "Networks")
        LazyRow(
            modifier = Modifier.blockParentTabSwipe(),
            contentPadding = PaddingValues(horizontal = 12.dp), // token-exempt: Home v4 mockup Networks geometry
            horizontalArrangement = Arrangement.spacedBy(6.dp), // token-exempt: Home v4 mockup Networks gap
        ) {
            items(chips.distinctBy { facetChipKey(it) }, key = { facetChipKey(it) }) { chip ->
                val palette = RaddHomeCategoryPalettes[
                    (chip.label.hashCode() and Int.MAX_VALUE) % RaddHomeCategoryPalettes.size
                ]
                Box(
                    modifier = Modifier
                        .width(104.dp) // token-exempt: unified network card width
                        .height(58.dp) // token-exempt: unified network card height
                        .clip(RaddTokens.Shape.Card)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(palette.first, palette.second),
                            ),
                        )
                        .border(
                            RaddTokens.Border.Hairline,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            RaddTokens.Shape.Card,
                        )
                        .clickable { onFacetSelected(chip.genre, chip.industry, chip.language, chip.network) }
                        .semantics {
                            contentDescription = chip.label.substringBefore(" \u00b7")
                            role = Role.Button
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val art = remember(pool, chip) { networkArtUrl(pool, chip) }
                    if (art != null) {
                        CatalogImage(
                            url = art,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            surface = com.raddstream.app.images.ImageSurface.Still,
                            modifier = Modifier.fillMaxSize(),
                            fallbackLabel = null,
                        )
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.64f)))
                    }
                    Text(
                        text = chip.label.substringBefore(" \u00b7"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp)) // token-exempt: approved mockup section gap
    }
}

/** Representative network picture: first pool title from that network. Pure. */
internal fun networkArtUrl(pool: List<Post>, chip: FacetChip): String? {
    val wire = chip.network?.trim()?.lowercase()?.replace('_', ' ') ?: return null
    if (wire.isBlank()) return null
    return pool.firstOrNull { post ->
        val net = post.network?.trim()?.lowercase() ?: return@firstOrNull false
        net.contains(wire) || wire.contains(net)
    }?.heroArtUrl
}

/** Lazy identity of a facet chip: every facet field, network included.
 *  APK4740: network chips (Netflix/Amazon/...) carry genre=industry=
 *  language=null, so the old key was "[null, null, null]" for every
 *  network card — a duplicate-key crash when the row composed. Pure. */
internal fun facetChipKey(chip: FacetChip): String =
    listOf(chip.genre, chip.industry, chip.language, chip.network)
        .map { it?.trim()?.lowercase() }.toString()

/** One facet chip. Internal (not private) so BrowseFacetChipsTest can read the labels. */
internal data class FacetChip(val label: String, val genre: String?, val industry: String?, val language: String?, val network: String? = null)

/**
 * The Browse row's facet chips from `GET /api/v1/facets`, pure so the
 * placeholder rule is testable without a composition: genres, industries,
 * and languages, each with a live count. A facet whose key or label is a
 * placeholder — the server serves a language facet literally labelled
 * "Unknown" with 60,226 posts behind it — is dropped, not drawn: a chip
 * that promises "Unknown · 60226" is a broken promise to browse for a
 * language nobody recorded.
 */
/**
 * Frame-audit genre counts (29 Nov 2026): a facet count rounds to one
 * decimal in thousands — 37879 reads "37.9k", not "37879". A raw
 * five-digit count made the chip wide enough to run off the screen
 * edge mid-number; the row already fades at the edge ([ScrollingChipRow]),
 * and the rounding keeps the chips short enough to read. Pure, so the
 * unit test pins the rounding.
 */
internal fun compactCount(count: Int): String = when {
    count < 1_000 -> count.toString()
    count < 1_000_000 -> {
        val value = count / 1_000.0
        val rounded = (value * 10).roundToInt() / 10.0
        if (rounded == rounded.toLong().toDouble()) "${rounded.toLong()}k"
        else "${String.format(Locale.US, "%.1f", rounded)}k"
    }
    else -> {
        val value = count / 1_000_000.0
        val rounded = (value * 10).roundToInt() / 10.0
        if (rounded == rounded.toLong().toDouble()) "${rounded.toLong()}M"
        else "${String.format(Locale.US, "%.1f", rounded)}M"
    }
}

internal fun browseFacetChips(facets: FacetsResponse?): List<FacetChip> {
    // 3834 Lane C: a chip is only drawn when Search can actually apply
    // it. The facets feed serves keys the filter enums never had
    // (kpop, chinese/korean/turkish industries, top-12 languages) and
    // those chips landed on Search applying nothing — a dead tap with
    // a count on it. Keys are normalised (case/space) before matching,
    // the industry "anime" chip maps to the Animation genre (Anime is
    // a format, not an industry — see IndustryFilter), and duplicates
    // after mapping collapse to one chip.
    fun known(entry: com.raddstream.app.network.models.FacetEntry) =
        entry.count > 0 && WireText.isKnownValue(entry.key) && WireText.isKnownValue(entry.label)
    fun norm(key: String) = key.trim().lowercase().replace(' ', '_')
    val genreWires = GenreFilter.entries.mapNotNull { it.wireValue }.toSet()
    val industryWires = IndustryFilter.entries.mapNotNull { it.wireValue }.toSet()
    val languageWires = LanguageFilter.entries.mapNotNull { it.wireValue }.toSet()
    val genreChips = facets?.genres.orEmpty()
        .filter { known(it) && norm(it.key) in genreWires }
        .map { FacetChip(label = "${it.label} · ${compactCount(it.count)}", genre = norm(it.key), industry = null, language = null) }
    val industryChips = facets?.industries.orEmpty()
        .filter { known(it) }
        .mapNotNull { entry ->
            when (val key = norm(entry.key)) {
                "anime" -> FacetChip(
                    label = "${entry.label} · ${compactCount(entry.count)}",
                    genre = GenreFilter.ANIMATION.wireValue, industry = null, language = null,
                )
                in industryWires -> FacetChip(
                    label = "${entry.label} · ${compactCount(entry.count)}",
                    genre = null, industry = key, language = null,
                )
                else -> null
            }
        }
    val languageChips = facets?.languages.orEmpty()
        .filter { known(it) && norm(it.key) in languageWires }
        .map { FacetChip(label = "${it.label} · ${compactCount(it.count)}", genre = null, industry = null, language = norm(it.key)) }
    // Home v4 Networks: real origin-network facets first (Netflix,
    // Amazon Prime, Jio Hotstar...) mapped to the NetworkFilter wires
    // Search actually applies; unknown networks are dropped, never a
    // dead tap. Only when the server sends no usable network facet
    // do the genre/industry/language chips fill the row.
    val networkWires = com.raddstream.app.viewmodel.NetworkFilter.entries
        .mapNotNull { it.wireValue }.toSet()
    // APK4776 guard behind the server facet merge: network keys
    // differing only by case ("Tokyo MX" / "tokyo mx") merge into
    // one chip with summed counts, first display name kept.
    val mergedNetworks = facets?.networks.orEmpty()
        .filter { it.count > 0 && WireText.isKnownValue(it.name) }
        .groupBy { norm(it.name.orEmpty()) }
        .values.map { group ->
            com.raddstream.app.network.models.NetworkFacetEntry(
                name = group.first().name,
                count = group.sumOf { it.count },
            )
        }
    val networkChips = mergedNetworks
        .mapNotNull { entry ->
            val wire = networkWires.firstOrNull { w ->
                norm(entry.name.orEmpty()).contains(norm(w)) ||
                    norm(w).contains(norm(entry.name.orEmpty()))
            } ?: return@mapNotNull null
            FacetChip(
                label = "${entry.name} · ${compactCount(entry.count)}",
                genre = null, industry = null, language = null, network = wire,
            )
        }
        .distinctBy { it.network }
    if (networkChips.isNotEmpty()) return networkChips
    return (genreChips + industryChips + languageChips)
        .distinctBy { facetChipKey(it) }
}

/**
 * REA #4 (Netflix, Nov 2026): the "Play Something" shuffle on the "For
 * you" header — one tap, one title, no decision tax.
 *
 * Spacious pass (Dec 2026): icon-only now — a 48dp icon button in jade,
 * directly left of "See all" in the header's action corner. The painted
 * label is gone so the header reads as one row of actions; the tap, the
 * pool it draws from, and the spoken name ("Play Something") are unchanged.
 * The shuffle glyph is the house stroke icon (ic_action_shuffle, Feather
 * style) — there is no filled shuffle drawable; it reads filled by its
 * jade tint, the same primary the text form used.
 */
@Composable
private fun PlaySomethingButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(RaddTokens.Touch.MinTarget),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_shuffle),
            contentDescription = stringResource(R.string.home_play_something),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(RaddTokens.Icon.Standard),
        )
    }
}

/**
 * HM-4 (sweep, 7 Dec 2026): the line under a rail header that has no
 * "See all". A rail Browse can reproduce ([HomeSection.browseEquivalent])
 * needs no explanation — it carries the button. A rail it cannot
 * reproduce gets this note instead of a bare header: the order lives
 * only on this page, and the full catalog is one tab away in Search.
 * Rails with their own reason line ("For you") keep that line instead.
 */
private fun shortListNote(section: HomeSection): String? =
    if (section.browseEquivalent) null
    else "This page only — see Search"

@Composable
private fun HomeRailSection(
    section: HomeSection,
    railCards: Int = 20,
    index: Int = 0,
    onPostClick: (Post) -> Unit,
    /** Home fix (Nov 2026): direct play — the tile's play button. */
    onPlayClick: (Post) -> Unit = {},
    /** Adaptive (Nov 2026): the rail's cell width — wider on a tablet. */
    itemWidthDp: Int = CardGeometry.RAIL_CARD_WIDTH_DP,
    onSeeAll: () -> Unit,
    showSeeAll: Boolean = true,
    onRetry: () -> Unit,
    /**
     * P2-12 (audit B-43): the entered-ids set, copied from My List
     * (MyListScreen, round 6 §4) — the set lives in [HomeContent], above
     * the LazyColumn, and [onEntered] records a rail's key once its
     * stagger delay has elapsed. A rail that scrolls out and back finds
     * its key already in the set and renders settled, so the entrance
     * runs once per visit instead of replaying. Defaults keep standalone
     * callers (Paparazzi goldens, which render under inspection mode)
     * compiling.
     */
    enteredIds: Set<String> = emptySet(),
    onEntered: (String) -> Unit = {},
    /** REA #4: the "Play Something" shuffle for the "For you" row only. */
    onPlaySomething: (() -> Unit)? = null,
    /** Saved state for each tile's +/check My List button. */
    isInMyList: (Post) -> Boolean = { false },
    /** Toggle for each tile's +/check My List button. */
    onToggleMyList: (Post) -> Unit = {},
    /**
     * Round 6 (motion): the shared-element scopes — see [HomeScreen].
     * Both null by default; dormant until infra wires them.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    // UI-fix P1-X1: rails arrive staggered (index * 60 ms, fade + a short
    // rise — the Region screen's index * 90 pattern, extended to rails).
    // Reduced-motion users get a plain fade, never the rise.
    // Home fix (Nov 2026): the entrance is spring-based now (M3 Expressive
    // springs — [RaddMotion.defaultSpatial] for the rise,
    // [RaddMotion.defaultEffects] for the fade), not a tween: the old
    // tween + EmphasizedDecelerate easing was the only non-spring motion
    // on Home. The stagger stays — a short delay before the rail becomes
    // visible, since a spring carries no delay of its own.
    // P2-12 (audit B-43): the delay runs only for a rail that has never
    // entered — the key is checked against the parent's entered set
    // first, so a lazy item that scrolls out and back does NOT replay its
    // entrance (the list recycles the slot, but the set outlives the
    // slot). Visibility is the set, not local state: a recomposed rail
    // reads its key and renders settled at once.
    // Audit #3: the stagger is a real-time delay, and a snapshot renders
    // with a frozen clock — Paparazzi never advances it — so in a golden
    // every rail stays invisible, skeletons included, and the loading
    // state reads as half a dead black page. On a phone the delays are
    // 0–540 ms and the skeletons paint at once; the gap is the preview,
    // not the app. In inspection mode the entrance is already over: the
    // rail renders immediately, so the golden shows what the phone shows.
    // Paparazzi does not set inspection mode itself, so the snapshot test
    // provides it (CompositionLocalProvider, per the Paparazzi docs).
    // Runtime behaviour is unchanged.
    val inInspectionMode = LocalInspectionMode.current
    val reduceMotion = rememberReduceMotion()
    val isEntered = section.key in enteredIds
    LaunchedEffect(section.key) {
        if (inInspectionMode) return@LaunchedEffect
        if (section.key in enteredIds) return@LaunchedEffect
        if (!reduceMotion) delay(minOf(index, 3) * 60L)
        onEntered(section.key)
    }
    // Reserve the rail's full height from the first frame: fade via
    // alpha only, never AnimatedVisibility/slide. A collapsed-then-
    // expanding rail pushed every rail below it on scroll (the rail
    // jump), and the slide painted titles over the rail below.
    val railAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isEntered || inInspectionMode) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 180),
        label = "homeRailAlpha",
    )
    val railSubtitle: @Composable () -> Unit = {
        section.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
            Text(
                text = subtitle,
                fontSize = brandSp(10),
                lineHeight = brandSp(12),
                color = RaddMockupMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp), // token-exempt: Home v4 rail subtitle geometry
            )
        }
    }
    // Skeleton cell = loaded cell: Top 10 cells are wider, and the
    // loaded card reserves 2 title lines (17sp) + meta (14sp).
    val skeletonItemWidthDp = if (homeV4IsTop10(section)) itemWidthDp + 16 else itemWidthDp
    Box(Modifier.clipToBounds().graphicsLayer { alpha = railAlpha }) {
    when {
        section.error != null && section.items.isEmpty() -> {
            // Owner: no retry button; auto-retry in ViewModel, skeleton paints.
            Column {
                HomeV4SectionHeader(title = section.title, onSeeAll = onSeeAll, seeAllDescription = "View all ${section.title}")
                railSubtitle()
                PosterRailSkeleton(
                    showRatingPill = true,
                    itemWidthDp = skeletonItemWidthDp,
                    showMetaLine = true,
                    titleLines = 2,
                    titleLineHeight = brandSp(17),
                    metaLineHeight = brandSp(14),
                )
                Spacer(Modifier.height(16.dp)) // token-exempt: approved mockup section gap
            }
        }
        section.loading && section.items.isEmpty() -> {
            Column {
                HomeV4SectionHeader(title = section.title, onSeeAll = onSeeAll, seeAllDescription = "View all ${section.title}")
                railSubtitle()
                PosterRailSkeleton(
                    showRatingPill = true,
                    itemWidthDp = skeletonItemWidthDp,
                    showMetaLine = true,
                    titleLines = 2,
                    titleLineHeight = brandSp(17),
                    metaLineHeight = brandSp(14),
                )
                // Same trailing gap as the loaded rail, so the page
                // does not grow/shrink at this rail when rows arrive.
                Spacer(Modifier.height(16.dp)) // token-exempt: approved mockup section gap
            }
        }
        section.items.isNotEmpty() -> {
            Column {
                HomeV4SectionHeader(
                    title = section.title,
                    onSeeAll = if (showSeeAll) onSeeAll else null,
                    seeAllDescription = "View all ${section.title}",
                    action = if (section.forYou && onPlaySomething != null) {
                        { PlaySomethingButton(onClick = onPlaySomething) }
                    } else {
                        null
                    },
                )
                railSubtitle()
                // APK4740 Punjabi crash again: the pool fetch deduped
                // by listKey, but every other rail (south_indian,
                // pakistani, panel) could still carry the same work
                // twice; under the Punjabi filter both twins match
                // and MediaRail's listKey lazy key collides = crash.
                // Dedupe at the render gate, before the take, so a
                // twin never eats a slot either.
                val railItems = homeRailDisplayItems(
                    section.items,
                    // Tablet/foldable: the panel rail count is a
                    // phone-sized floor — a wide window fills its
                    // rail plus a peek instead of ending mid-screen
                    // (ResponsiveLayout.homeRailLimit). Phone limit
                    // is unchanged.
                    if (homeV4IsTop10(section)) 10 else ResponsiveLayout.homeRailLimit(
                        panelLimit = railCards,
                        screenWidthDp = LocalConfiguration.current.screenWidthDp,
                        cardWidthDp = itemWidthDp,
                    ),
                )
                MediaRail(
                    items = railItems,
                    key = { post -> post.listKey },
                    contentPadding = PaddingValues(horizontal = 12.dp), // token-exempt: Home v4 mockup rail margin
                    // Top 10 mockup cell: 39dp number + 75dp poster on a
                    // phone (98+16); scales with the rail poster on
                    // tablet/foldable instead of staying phone-sized.
                    itemWidthDp = if (homeV4IsTop10(section)) itemWidthDp + 16 else itemWidthDp,
                    edgeFade = true,
                    itemGapDp = CardGeometry.HOME_RAIL_GAP_DP,
                    autoAdvance = false,
                ) { post ->
                    if (homeV4IsTop10(section)) {
                        val rank = railItems.indexOf(post) + 1
                        Box(modifier = Modifier.width((itemWidthDp + 16).dp)) { // Top 10 cell = rail poster + rank space
                            Text(
                                text = "$rank",
                                fontSize = brandSp(
                                    homeTop10RankSp(
                                        rank,
                                        androidx.compose.ui.platform.LocalDensity.current.fontScale,
                                    ),
                                ),
                                lineHeight = brandSp(
                                    homeTop10RankSp(
                                        rank,
                                        androidx.compose.ui.platform.LocalDensity.current.fontScale,
                                    ),
                                ),
                                softWrap = false,
                                fontWeight = FontWeight.ExtraBold,
                                color = RaddMockupRankInk,
                                maxLines = 1,
                                modifier = Modifier.align(Alignment.BottomStart)
                                    .padding(bottom = 34.dp) // token-exempt: Home v4 Top 10 number geometry
                                    .semantics { contentDescription = "Rank $rank" },
                            )
                            Box(modifier = Modifier.padding(start = 39.dp)) { // token-exempt: Home v4 Top 10 poster offset
                    PosterCard(
                        post = post,
                        onClick = { onPostClick(post) },
                        // Home fix (Nov 2026): direct play — the tile's
                        // play button opens Detail with autoplay.
                        onPlayClick = { onPlayClick(post) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        // HM-1 (sweep, 7 Dec 2026): NO rank numerals.
                        // The trending-sorted rail used to paint 1–10
                        // over its tiles, but the sort is copy-count,
                        // not plays — the numerals read as a popularity
                        // chart that does not exist. The rail keeps its
                        // order and its "Most available" title; only the
                        // chart implication is gone. (PosterCard still
                        // carries the rank slot for its standalone
                        // goldens; Home simply never passes one now.)
                        // Audit #8, refined direction (21:51 PKT 27 Nov
                        // 2026): the old full "2023 · ★ 7.0 · Movie" line
                        // truncated the type word mid-word ("Mo…") on a
                        // 100dp rail card — the meta line is the LANGUAGE
                        // only now (year and rating live on Detail), so it
                        // fits. The type stays in the tile's spoken
                        // sentence and on Detail. Two title lines
                        // for the same reason: one line truncates long
                        // titles mid-word, and the slot stays uniform
                        // because every tile in the rail gets two.
                        titleMaxLines = 2,
                        homeRailStyle = true,
                        isInMyList = isInMyList(post),
                            // REA #2: the "For you" row's Match % rides its
                        // tiles; every other rail carries no scores, so
                        // this reads null there and paints nothing.
                        matchPercent = section.matchScores[post.id],
                        // MM top-10 #3: poster-first rails — the poster IS
                        // the card, no title under it, the rating as the
                        // only overlay. The My List strip keeps its text
                        // rows (the resume line lives there), and the
                        // search grids keep theirs.
                        posterOnly = false, // visual overhaul: title + year/genre under every poster
                        modifier = if (homeV4IsTop10(section)) Modifier.width(75.dp) else Modifier, // token-exempt: Home v4 Top 10 poster width
                    )
                            }
                        }
                    } else {
                    PosterCard(
                        post = post,
                        onClick = { onPostClick(post) },
                        onPlayClick = { onPlayClick(post) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        titleMaxLines = 2,
                        homeRailStyle = true,
                        isInMyList = isInMyList(post),
                        matchPercent = section.matchScores[post.id],
                        posterOnly = false,
                    )
                    }
                }
                // The rows here are real and from this page; the refresh that failed is a
                // separate fact and has to be said, or the screen claims a freshness it
                // does not have.
                // refresh failure auto-retries; stale rows stay, no retry UI.
                Spacer(Modifier.height(16.dp)) // token-exempt: approved mockup section gap
            }
        }
    }
    }
}
