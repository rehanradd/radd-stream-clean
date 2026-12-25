package com.raddstream.app.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.raddstream.app.ui.components.ImageFallbackCard
import com.raddstream.app.ui.components.RaddTextSelection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.friendlyNetworkError
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.ui.components.TileAudioBadges
import com.raddstream.app.network.models.WorkTypeLabel
import com.raddstream.app.network.models.listKey
import com.raddstream.app.network.models.currentCalendarYear
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.network.models.seasonCardLabel
import com.raddstream.app.network.models.seasonFamilyKey
import com.raddstream.app.player.PastedText
import com.raddstream.app.player.classifyPastedText
import com.raddstream.app.ui.components.CatalogGridColumns
import com.raddstream.app.ui.components.LocalCardAudioPreference
import com.raddstream.app.ui.components.posterCastLine
import com.raddstream.app.ui.components.posterLanguageBadge
import com.raddstream.app.ui.components.CastRow
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.components.InlineLoadFailure
import com.raddstream.app.ui.components.ErrorState
import com.raddstream.app.ui.components.MediaRail
import com.raddstream.app.ui.components.OfflineBanner
import com.raddstream.app.ui.components.PosterCard
import com.raddstream.app.ui.components.PosterCellSkeleton
import com.raddstream.app.ui.components.SearchResultsSkeleton
import com.raddstream.app.ui.components.SectionHeader
import com.raddstream.app.ui.components.SkeletonBox
import com.raddstream.app.ui.components.prefetchPosterArt
import com.raddstream.app.ui.components.rememberDelayedVisible
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.components.searchNextPrefetchUrls
import com.raddstream.app.ui.components.raddFilterChipColors
import com.raddstream.app.ui.components.RaddChip
import com.raddstream.app.ui.components.raddChipTextStyle
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.components.ScrollingChipRow
import com.raddstream.app.ui.components.SelectedCheckIcon
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.GenreFilter
import com.raddstream.app.viewmodel.KidsSafeGenreFilters
import com.raddstream.app.viewmodel.quickGenreFilters
import com.raddstream.app.viewmodel.LanguageFilter
import com.raddstream.app.viewmodel.ResumeTile
import com.raddstream.app.viewmodel.IndustryFilter
import com.raddstream.app.viewmodel.NetworkFilter
import com.raddstream.app.viewmodel.LocalSearchResult
import com.raddstream.app.viewmodel.MaxSavedFilters
import com.raddstream.app.viewmodel.QualityFilter
import com.raddstream.app.viewmodel.SavedSearchFilter
import com.raddstream.app.viewmodel.SearchSort
import com.raddstream.app.viewmodel.SearchUiState
import com.raddstream.app.viewmodel.LiveTvViewModel
import com.raddstream.app.viewmodel.SearchViewModel
import com.raddstream.app.viewmodel.activeFilterSummary
import com.raddstream.app.viewmodel.displayLanguageName
import com.raddstream.app.viewmodel.effectiveTypeChip
import com.raddstream.app.viewmodel.filterByYearRange
import com.raddstream.app.viewmodel.filterSearchFilters
import com.raddstream.app.viewmodel.groupSearchResults
import com.raddstream.app.viewmodel.TypeGroup


/**
 * Mockup (Nov 2026): the rail's own chips — All / Movies / Series / Anime /
 * K-Pop, Title Case like the sheet's Type group (the old ALL-CAPS read as
 * shouting next to the pill search bar — Gemini review, Nov 2026). "Complete
 * series" lives in the sheet as a switch refining Series, not here: the rail
 * is the five most-reached-for choices, and the sheet owns the rest. KPOP is
 * a query preset, not a content_type — see [SearchViewModel.selectType].
 */
/**
 * Limrun 3472: chip rows sat inside the 16dp gutter, so the partial
 * chip at the row's end hard-clipped mid-label inside the screen
 * ("chips clipped") instead of running to the edge like every
 * scrolling strip. Bleed the row one gutter past its end edge: the
 * partial chip + fade now meet the screen edge, and the row's own
 * end padding still lets the last chip scroll fully into view.
 */
internal fun Modifier.bleedEndByGutter(): Modifier = layout { measurable, constraints ->
    if (constraints.maxWidth == androidx.compose.ui.unit.Constraints.Infinity) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val bleedPx = RaddTokens.Space.Gutter.roundToPx()
        val placeable = measurable.measure(
            constraints.copy(maxWidth = constraints.maxWidth + bleedPx),
        )
        layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
    }
}

// Owner 24 Dec swipe tabs: Movies/Series/Anime, then Asian/Chinese/
// Japanese (industry metadata), Netflix/Amazon (network metadata).
// Swipe on the rail moves one tab; presets map in selectType.
private val railTypeChips = listOf(
    "All" to null,
    "Movies" to "movie",
    "Series" to "series",
    "Anime" to "anime",
    "Asian" to "asian",
    "Chinese" to "chinese",
    "Japanese" to "japanese",
    "Netflix" to "netflix",
    "Amazon" to "amazon",
    "K-Pop" to "kpop",
)

/** Test tags on the discovery "See all" actions, so a test taps the button itself. */
internal const val SeeAllTrendingTag = "see-all-trending"
internal const val SeeAllRecommendedTag = "see-all-recommended"

/** Test tag on the filter rail's right-edge fade mask. */
internal const val FilterRailFadeTag = "filter-rail-fade"
internal const val FilterRailRowTag = "filter-rail-row"
internal const val FilterRailTypeRowTag = "filter-rail-type-row"

/**
 * Lane3 simplify (24 Dec 2026): a facet chip opens the one filter
 * sheet AT that facet, not at the sheet top. The rail is two rows
 * max before results — types, then Language/Genre/Industry/
 * Network/Year value chips + the Filters door.
 */
internal enum class SearchFilterFacet { LANGUAGE, GENRE, INDUSTRY, NETWORK, YEAR }

/** Test-tag prefix for one filter-sheet section (`filterFacet:year`, …). */
internal const val FilterFacetSectionTagPrefix = "filterFacet:"

/** Test tags for the single fuzzy banner (P1-11) and its inline exact-only link. */
internal const val FuzzyBannerTag = "searchFuzzyBanner"

/** Test tag on the cast/person cards row in Search. */
internal const val SearchPeopleRowTag = "searchPeopleRow"

/**
 * APK4684 person search sat on the skeleton ~25 s (30 s read
 * timeout + retry behind it). The skeleton gets this long;
 * after it the screen says so plainly with a Retry door while
 * the load finishes underneath — results replace it the moment
 * they land. Pure bound, pinned by test.
 */
internal const val SEARCH_SKELETON_TIMEOUT_MS = 8_000L

internal fun searchSkeletonTimedOut(elapsedMs: Long): Boolean =
    elapsedMs >= SEARCH_SKELETON_TIMEOUT_MS
internal const val FuzzyBannerExactLinkTag = "searchFuzzyBannerExactLink"

/**
 * P1-11 (Nov 2026): the one fuzzy-recovery banner. The server found
 * nothing exact and answered one edit away instead — the banner names the
 * query, so the viewer knows why "Avengers" is what came back for
 * "Avngers", and the exact-only view is a proper 48dp TextButton inside
 * the banner ("search exact?"), the same control the no-results state's
 * "Did you mean X?" uses — a bare clickable Text was too small a target
 * (SR-2, Dec 2026). A FlowRow carries the sentence and the button, so the
 * action flows with the text and wraps instead of sitting on its own row.
 * The banner is a polite live region: it is the announcement of what
 * happened when the page lands, without the focus being stolen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FuzzyBanner(
    query: String,
    onShowExactOnly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Input) // grouped banner family
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Md)
            .testTag(FuzzyBannerTag)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        FlowRow {
            Text(
                text = "No exact match. Close titles — ",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // SR-2: a proper 48dp TextButton, like the no-results state's
            // "Did you mean X?" — the bare clickable Text it replaces had
            // no minimum touch height.
            TextButton(
                onClick = onShowExactOnly,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(FuzzyBannerExactLinkTag)
                    .semantics {
                        contentDescription = "Search exact matches only"
                        onClick(label = "Search exact matches only") { onShowExactOnly(); true }
                    },
                contentPadding = PaddingValues(horizontal = RaddTokens.Space.Sm, vertical = 0.dp),
            ) {
                Text(
                    text = "search exact?",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Test tag on the results grid, so a test can scroll it to the append footer. */
internal const val SearchResultsListTag = "searchResultsList"

/** Test tag on one search-result poster card, so a test can count results. */
internal const val SearchResultRowTag = "search-result-row"

/** Test tag on the append spinner footer, so a test can tell the spinner from the rows above it. */
internal const val SearchAppendSpinnerTag = "searchAppendSpinner"

/** Test tag on the "N results" count line, so a test can pin it without counting rows. */
internal const val SearchResultCountTag = "searchResultCount"

/**
 * SR-3 (Dec 2026): the count line's words, as a pure function so a test
 * can pin it without composition. The total is the first page's total —
 * never the loaded rows, never an appended page. A capped total (the
 * server's 1000 cap) says so out loud instead of pretending 1000 is the
 * whole answer; a single result reads as one, not "1 results".
 */
internal fun resultCountText(total: Int, capped: Boolean): String = when {
    capped -> "1,000+ results"
    total == 1 -> "1 result"
    else -> "$total results"
}

/**
 * The Browse route's type for a "See all" tap: the rail's type values are
 * the Browse route's, except "kpop" — the server has no kpop content_type
 * (SearchViewModel: content_type='kpop' answers zero rows), so K-pop
 * expands to the whole trending catalog rather than an empty one. That
 * expansion is only ever the no-results "Browse trending" fallback now:
 * the discovery sections hide their "See all" for kpop instead
 * (SR-4, [SearchContent]), because a section labelled by its scope must
 * not open a different one. Browse serves sort=trending, so the expanded
 * "For you" grid is the same scope in trending order, not newest order —
 * a sort argument on the Browse route is a later slice, not this one.
 */
internal fun browseTypeForSeeAll(type: String?): String? = when (type) {
    "movie", "series", "anime" -> type
    else -> null
}

/**
 * Revyl 3413: leaving Search dismisses the keyboard and frees the
 * search field's focus, so the IME cannot come back over the bottom
 * nav when the viewer returns from Detail/Browse. `freeFocus()` on
 * the field's own requester is the direct release; the force-clear
 * and hide cover any other focused field and the IME window itself.
 * Internal so SearchExitKeyboardTest pins the same call the screen
 * makes, with the real field.
 */
internal fun dismissSearchKeyboard(
    focusManager: FocusManager,
    keyboardController: SoftwareKeyboardController?,
    focusRequester: FocusRequester?,
) {
    focusRequester?.freeFocus()
    focusManager.clearFocus(force = true)
    keyboardController?.hide()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
// Session 121 (P-30): Search is a bottom-nav tab root — there is nowhere to go back
// to from it, so the top bar carries no back arrow and takes no callback. (The Home
// search bar navigates to this same tab, not to a pushed copy.)
fun SearchScreen(
    onPostClick: (Post) -> Unit = {},
    onPlayDirectUrl: (url: String, title: String) -> Unit = { _, _ -> },
    /** A "See all" tap expands a discovery section in Browse, with the active type filter. */
    onBrowse: (String?) -> Unit = {},
    /** Audit Search #3 (Nov 2026): the error state offers "Open Settings" — the copy sends the viewer there, so the screen carries the door. NavGraph navigates to the Settings tab. */
    onOpenSettings: () -> Unit = {},
    /** b3718: "live" search door to Live TV (channels are not catalog rows). */
    onOpenLiveTv: () -> Unit = {},
    onPlayLiveChannel: (streamId: String, title: String) -> Unit = { _, _ -> },
    /** A cast/person card tap opens that person's page (Actor). */
    onPersonClick: (String) -> Unit = {},
    /** A query to run at once — an actor tap on a detail card lands here with the name filled in. */
    initialQuery: String? = null,
    /** A genre filter to apply at once — a facet chip on Home lands here with the genre filled in. */
    initialGenre: String? = null,
    /** An industry filter to apply at once — a facet chip on Home lands here with the industry filled in. */
    initialIndustry: String? = null,
    /** A language filter to apply at once — a language chip on Home lands here with the language filled in. */
    initialLanguage: String? = null,
    /** A network filter to apply at once — a Networks card on Home lands here. */
    initialNetwork: String? = null,
    /**
     * P1-2 (audit C-2): the Home header glyph's deep link — focus the
     * search field and raise the keyboard on entry, so the viewer types
     * at once instead of tapping the field first. False everywhere else:
     * the tab tap, an actor tap and a facet chip all land unfocused.
     */
    focusOnEntry: Boolean = false,
    /** 3694 Kids hard wall: graph-known mode, OR-ed into state below. */
    kidsMode: Boolean = false,
    viewModel: SearchViewModel = hiltViewModel(),
    // Null = create lazily, only once a query can match channels (see
    // rememberLiveChannels): injecting it here fetched the full channel
    // list on every Search entry, blank query included.
    liveTvViewModel: LiveTvViewModel? = null,
    /**
     * Round 6 motion infra: the shared-transition scopes the NavHost
     * passes in. Null outside navigation (Paparazzi previews, tests) —
     * sharedElement() calls no-op and the screen renders exactly as
     * before. Screen branches thread these into their poster/hero
     * sharedElement() calls; this branch only carries them.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val rawState by viewModel.uiState.collectAsState()
    val liveChannels = rememberLiveChannels(
        enabled = !kidsMode && rawState.query.trim().length >= 2,
        provided = liveTvViewModel,
    )
    // 3694 Kids hard wall: VM flag starts false until DataStore emits;
    // the graph-known flag filters the first frame too (fail closed).
    val state = if (kidsMode && !rawState.kidsMode) rawState.copy(kidsMode = true) else rawState
    // Feel-instant S6: the results list is a Pager — the screen collects
    // it, and the groups are derived from its loaded snapshot (see
    // [rememberSearchGroups]). The ViewModel owns the search and the
    // totals; the list itself lives here.
    val pagingItems = viewModel.pagingData.collectAsLazyPagingItems()
    val groups = rememberSearchGroups(pagingItems, state)
    var showSheet by remember { mutableStateOf(false) }
    var sheetFacet by remember { mutableStateOf<SearchFilterFacet?>(null) }
    // P2-12 (audit B-43): the suggestion chips' entered set — the My List
    // pattern (MyListScreen, round 6 §4). The chips are one focus's
    // transient list and their stagger key is null (entry-only), so the
    // set is session-scoped, not reset per query: a reset would strand a
    // chip retained across keystrokes invisible (its effect never re-runs
    // on a null key). A chip seen once never re-staggers, in this list or
    // the next — entrances run once per item per session.
    var enteredSuggestionIds by remember { mutableStateOf(setOf<String>()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Session 121 (P-12): submitting a search, or scrolling the results, dismisses
    // the keyboard — an open keyboard over the results was the whole complaint.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // P1-2: the focused entry — the field takes focus once the screen has
    // composed, and the keyboard is raised with it. Keyed on the argument,
    // so a rotation never re-fires it (the field already holds focus) and
    // a tab-tap entry (focusOnEntry false) never steals focus.
    val searchFocusRequester = remember { FocusRequester() }
    // Revyl 3413: every exit from this screen dismisses first (see
    // dismissSearchKeyboard). SearchContent's wrappers cover its own
    // exits; these cover the ones only this screen owns — the
    // local-row event, direct-video play, and the callbacks handed
    // down, so the field's requester is freed whichever door is used.
    val dismissKeyboard: () -> Unit = {
        dismissSearchKeyboard(focusManager, keyboardController, searchFocusRequester)
    }
    // 3834: leaving Search by ANY door (bottom-nav tab, back, pushed
    // route) dismisses the IME — it lingered over Home's catalog-trouble
    // state when only explicit exits dismissed it.
    DisposableEffect(Unit) {
        onDispose { dismissKeyboard() }
    }
    // 3843: nav args are one-shot. rememberSaveable survives Detail/tab
    // round-trips on this back-stack entry, so focus/query/facets apply
    // once and never override later user edits or re-raise the IME.
    var appliedNavArgs by rememberSaveable { mutableStateOf<String?>(null) }
    val navArgsKey = listOf(initialQuery, initialGenre, initialIndustry, initialLanguage, initialNetwork, focusOnEntry.toString()).joinToString("|")
    LaunchedEffect(navArgsKey) {
        if (appliedNavArgs == navArgsKey) return@LaunchedEffect
        appliedNavArgs = navArgsKey
        if (focusOnEntry) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
        // One state write + one search for all nav args together —
        // separate calls each scheduled their own server search.
        viewModel.applyInitialSearch(
            query = initialQuery,
            genre = initialGenre?.let { wire -> GenreFilter.entries.firstOrNull { it.wireValue == wire } },
            industry = initialIndustry?.let { wire -> IndustryFilter.entries.firstOrNull { it.wireValue == wire } },
            language = initialLanguage?.let { wire -> LanguageFilter.entries.firstOrNull { it.wireValue == wire } },
            network = initialNetwork?.let { wire -> NetworkFilter.entries.firstOrNull { it.wireValue == wire } },
        )
    }

    // SR-1: a local row the ViewModel resolved to a page opens Detail
    // through the same door every server row uses.
    LaunchedEffect(viewModel) {
        // Revyl 3413: a local row resolves, then opens Detail through
        // this event — dismiss first, like every other Search exit
        // (see SearchContent's wrappers), or the IME returns over the
        // bottom nav when the viewer comes back.
        viewModel.openPostEvents.collect { post ->
            dismissKeyboard()
            onPostClick(post)
        }
    }

    // SE-3 (round 2): voice entry. The mic opens the platform speech
    // recognizer and the first heard phrase runs as a search at once
    // (submit, not debounce — a spoken phrase is a complete query, and it
    // joins recents like a typed submit). A device with no recognizer
    // never sees the mic: [isVoiceSearchAvailable] answers once per
    // composition, and the field hides the button on false instead of
    // offering a dead control.
    val voiceContext = LocalContext.current
    val voiceSearchAvailable = remember { isVoiceSearchAvailable(voiceContext.packageManager) }
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val heard = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()?.trim().orEmpty()
        if (heard.isNotBlank()) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            viewModel.runRecent(heard)
        }
    }
    val onVoiceSearch: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search titles or people")
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    // Feel-instant S2, extended (Nov 2026): warm the posters of the pages
    // as they land, not just the first page. The selector takes the next
    // page in load order that this query has not warmed yet, so a second
    // page arriving warms its own posters instead of re-warming the first
    // page's — the warm keeps pace with the data, one page per landing.
    // The set resets with the query: a new search warms its own first
    // page. Capped; the helper dedupes, and never runs on metered data the
    // viewer never granted.
    val prefetchContext = LocalContext.current
    val prefetchedUrls = remember(state.query) { mutableSetOf<String>() }
    LaunchedEffect(groups) {
        val urls = searchNextPrefetchUrls(groups, prefetchedUrls)
        if (urls.isNotEmpty()) {
            prefetchedUrls += urls
            prefetchPosterArt(prefetchContext, urls)
        }
        // Predictive prewarm: top visible results get detail +
        // mint race while the viewer is still typing/reading.
        viewModel.prewarmSearchResults(
            groups.flatMap { it.items }, state.query,
        )
    }
    // Discovery (blank query): trending/recommended top titles
    // warm the same way, so the first tap is already ready.
    LaunchedEffect(state.trending, state.recommended, state.query) {
        if (state.query.isBlank()) {
            viewModel.prewarmSearchResults(
                state.trending + state.recommended, "",
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Video audit #19 (Nov 2026): the search field is the top bar — a
        // custom Row, not a TopAppBar — so nothing applied the status-bar
        // inset to it and the field drew half under the clock. The bar
        // carries its own statusBarsPadding() (see SearchTopBar), so the
        // Scaffold adds no insets of its own — the Home pattern: the
        // default contentWindowInsets would add the status bar to
        // contentPadding.top a second time.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        // P1-10 (Nov 2026): the field is the top bar — sticky while the
        // results scroll (the Scaffold bar never scrolls away), and the
        // in-content "Search" headline is gone: the bar + pill already say
        // what this surface is. The bar carries the one leading back
        // affordance; the field, mic and crossfade clear are unchanged.
        topBar = {
            SearchTopBar(
                query = state.query,
                queryEpoch = state.queryEpoch,
                onQueryChanged = viewModel::onQueryChanged,
                // APK4510: field X clears the query only — filters/sort
                // the viewer set stay. Back arrow + pinned All below
                // are the reset-everything doors.
                onClear = viewModel::clearQuery,
                onSubmit = {
                    // Limrun 3472: Enter opened the Genre tab instead of
                    // searching. clearFocus() here handed focus to the
                    // next focusable below the field — the Genre category
                    // tab — and the same Enter key-up activated it. Submit
                    // and hide the keyboard, but keep focus on the field:
                    // leaving Search still dismisses via dismissKeyboard.
                    viewModel.submitCurrentQuery(it)
                    keyboardController?.hide()
                },
                // SE-3 (round 2): voice entry — the mic shows only where a
                // recognizer exists, and speaks the query at once.
                onVoiceSearch = if (voiceSearchAvailable) onVoiceSearch else null,
                voiceSearchAvailable = voiceSearchAvailable,
                // Back is the one way out of a search: it only exists while
                // there is a search to leave (a query, or a filter that
                // makes a blank query a search). On bare discovery the
                // field takes the whole row.
                showBack = state.query.isNotBlank() || state.hasSearchIntent,
                onBack = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    // One clear = one search; clearQuery + resetFilters
                    // each fired an immediate search back to back.
                    viewModel.clearSearchAndFilters()
                },
                focusRequester = searchFocusRequester,
            )
        },
    ) { contentPadding ->
        // Session 120: the open keyboard covered the top row of results and the
        // empty-state hint hid behind its clipboard bar — the content never
        // accounted for the IME. imePadding lifts the whole column above the
        // keyboard (with adjustResize in the manifest) so results stay
        // reachable while typing.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .imePadding()
                .padding(horizontal = RaddTokens.Space.Gutter),
        ) {
            Spacer(Modifier.height(RaddTokens.Space.Sm)) // mobile rhythm 8, was 12 website gap
            val pasted = classifyPastedText(state.query)
            when (pasted) {
                is PastedText.DirectVideo -> {
                    DirectVideoRow(
                        url = pasted.url,
                        title = pasted.title,
                        onPlay = {
                            // Revyl 3413: leaving for the player
                            // dismisses the keyboard too.
                            dismissKeyboard()
                            onPlayDirectUrl(pasted.url, pasted.title)
                        },
                    )
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                }
                PastedText.YouTube -> {
                    Text(
                        text = "That can't play here — search for a title instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = RaddTokens.Space.Xs),
                    )
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                }
                is PastedText.PageLink -> {
                    // A web page is not a title and not a video: this app
                    // plays catalog titles and direct video files, it opens
                    // no web page and hands nothing to a browser. Say so
                    // plainly instead of offering an Open button.
                    Text(
                        text = "That can't play here — search for a title instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = RaddTokens.Space.Xs),
                    )
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                }
                PastedText.NotAUrl -> {
                    // A plain title: no hint here. The search bar searches
                    // the catalog only — no address behaviour is advertised.
                }
            }
            // The rail stays up whatever is pasted: a link replaces the
            // results, never the whole search UI.
            // Lane3 simplify (24 Dec 2026): ONE filter system, two
            // rows max before results — type chips, then Language/
            // Genre/Industry/Network/Year value chips and the Filters
            // door. A facet chip opens the one sheet at that facet;
            // the door opens it at the top. Saved combinations live
            // inside the sheet, and a live facet reads on its chip.
            FilterRail(
                state = state,
                groups = groups,
                onSelectType = viewModel::selectType,
                onResetFilters = viewModel::clearSearchAndFilters,
                onOpenFilters = { sheetFacet = null; showSheet = true },
                onOpenFacet = { facet -> sheetFacet = facet; showSheet = true },
            )

            if (pasted is PastedText.NotAUrl) {
                // Type-ahead titles for what is being typed. A tap searches for
                // that title — it never opens a page, because a suggestion names
                // a work, not a post.
                if (state.visibleSuggestions.isNotEmpty()) {
                    // A4-F3: rides ScrollingChipRow now — the fade and the
                    // row are the shared component, not a hand-rolled copy.
                    ScrollingChipRow(
                        modifier = Modifier.padding(top = RaddTokens.Space.Xs).bleedEndByGutter(),
                        // Session 121 (P-14): the last suggestion chip was clipped at the
                        // right edge — the row needs the same end padding the rail gets.
                        contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs),
                    ) {
                        itemsIndexed(state.visibleSuggestions, key = { _, it -> it.id.toString() + ":" + it.searchQuery }) { index, suggestion ->
                            // Round 6 (motion): the suggestion chips stagger
                            // in on focus, on the expressive spatial spec —
                            // they animate in when the field gains focus and
                            // the suggestions populate. Under inspection mode
                            // (Paparazzi) they render settled, so goldens
                            // are unchanged; reduce-motion renders directly.
                            SearchStaggeredFade(
                                delayMillis = searchEntranceDelayMs(index),
                                // P2-12 (audit B-43): the entered-ids set —
                                // the My List pattern. A chip that scrolls
                                // out of the row and back finds its work id
                                // already in the set and renders settled
                                // instead of replaying its stagger.
                                enterId = "suggestion-${suggestion.id}-${suggestion.searchQuery}",
                                enteredIds = enteredSuggestionIds,
                                onEntered = { enteredSuggestionIds = enteredSuggestionIds + it },
                            ) {
                                RaddChip(
                                    colors = raddFilterChipColors(),
                                    selected = false,
                                    onClick = { viewModel.runSuggestion(suggestion.searchQuery) },
                                    label = {
                                        Text(
                                            // M3 (home review, Nov 2026): the year
                                            // comes from the guarded yearLabel, so
                                            // an impossible year never prints here.
                                            suggestion.yearLabel?.let {
                                                "${suggestion.displayLabel} ($it)"
                                            } ?: suggestion.displayLabel,
                                            // Design direction (Nov 2026): chip
                                            // labels read one step smaller.
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 240.dp), // token-exempt: chip label clip guard
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                // Audit #34: when the suggest call fails, the chips simply
                // stay empty until results arrive — the screen never
                // apologises for a missing feature inside the feature.
                // Cast/person cards (APK4684): suggest's people[] now
                // paints the shared CastRow above the results — while
                // typing and after submit — and a tap opens the
                // person's page. No people, no row, no apology.
                if (state.visiblePeople.isNotEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = RaddTokens.Space.Sm)
                            .testTag(SearchPeopleRowTag),
                    ) {
                        CastRow(
                            cast = state.visiblePeople.map { it.name },
                            photos = state.visiblePeople.associate { it.name to it.photoUrl },
                            characters = state.visiblePeople.associate {
                                it.name to personRoleLabel(it.type)
                            },
                            onActorClick = { name ->
                                dismissKeyboard()
                                onPersonClick(name)
                            },
                            title = "Cast",
                            showMoreDetailsAction = false,
                            compact = true, // Search: 14sp head, 8dp rhythm
                            edgeInset = false, // already inside the 12dp page gutter
                        )
                    }
                }

                if (state.isOffline) {
                    OfflineBanner(onRetry = { pagingItems.retry() })
                    Spacer(Modifier.height(RaddTokens.Space.Sm))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                SearchContent(
                    state = state,
                    pagingItems = pagingItems,
                    groups = groups,
                    onRunQuery = viewModel::runRecent,
                    onRemoveRecent = viewModel::removeRecent,
                    onClearRecents = viewModel::clearRecents,
                    onResetFilters = viewModel::resetFilters,
                    onQueryChanged = viewModel::onQueryChanged,
                    onClearQuery = viewModel::clearQuery,
                    onShowCloseMatches = viewModel::showCloseMatches,
                    onShowExactOnly = viewModel::showExactOnly,
                    onRunSuggestion = viewModel::runSuggestion,
                    // SR-1: a local row opens its title, it does not
                    // re-run the search for it.
                    onOpenLocalResult = viewModel::openLocalResult,
                    onPostClick = { post -> dismissKeyboard(); onPostClick(post) },
                    onOpenSettings = { dismissKeyboard(); onOpenSettings() },
                    onOpenLiveTv = { dismissKeyboard(); onOpenLiveTv() },
                    // b3765: Dunya root cause — channels collected but never passed.
                    liveChannels = liveChannels,
                    onPlayLiveChannel = { id, title -> dismissKeyboard(); onPlayLiveChannel(id, title) },
                    onSeeAllTrending = { dismissKeyboard(); onBrowse(browseTypeForSeeAll(state.filters.type)) },
                    onSeeAllRecommended = { dismissKeyboard(); onBrowse(browseTypeForSeeAll(state.filters.type)) },
                    onSelectGenre = viewModel::selectGenre,
                    // MM top-10 #7: Surprise me — a random pick from the
                    // discovery pool, opened straight on Detail.
                    onSurpriseMe = { viewModel.surprisePick()?.let { post -> dismissKeyboard(); onPostClick(post) } },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
                }
            } else if (state.visibleRecents.isNotEmpty()) {
                // A pasted link replaces the results, not the history: the
                // recents stay reachable so the viewer is never stranded on
                // a link row with nowhere to go.
                RecentsSection(state = state, onRunRecent = viewModel::runRecent, onRemoveRecent = viewModel::removeRecent)
            }
        }

        if (showSheet) {
            ModalBottomSheet(
                onDismissRequest = { showSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                // F10 (Batch B): the sheet's grab handle, drawn instead of
                // assumed — the re-review called the sheet hard to dismiss
                // because nothing on screen said where to grab it.
                dragHandle = {
                    Box(
                        Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Md),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(width = RaddTokens.Component.DragHandleWidth, height = RaddTokens.Component.DragHandleHeight)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    RaddTokens.Shape.Pill, // drag handle: round ends
                                ),
                        )
                    }
                },
            ) {
                FilterSheetContent(
                    state = state,
                    viewModel = viewModel,
                    initialFacet = sheetFacet,
                    onDone = { showSheet = false },
                    // SE-2 (round 2): the sheet is where a filter combination
                    // gets saved — the Save action reads the live state.
                    savedFilters = state.visibleSavedFilters,
                    onSaveFilter = viewModel::saveCurrentFilters,
                    onApplySavedFilter = viewModel::applySavedFilter,
                    onRemoveSavedFilter = viewModel::removeSavedFilter,
                )
            }
        }
    }
}

/**
 * P1-10 (Nov 2026): the search field as the top bar — a 52 dp pill that
 * never scrolls away, with a single leading back affordance. The back only
 * exists while there is a search to leave; on bare discovery the field
 * takes the whole row. The field itself is the unchanged [SearchField]:
 * pill, voice mic, crossfade clear.
 */
@Composable
private fun SearchTopBar(
    query: String,
    queryEpoch: Long = 0L,
    onQueryChanged: (String) -> Unit,
    onClear: () -> Unit = { onQueryChanged("") },
    onSubmit: (String) -> Unit,
    onVoiceSearch: (() -> Unit)?,
    voiceSearchAvailable: Boolean,
    showBack: Boolean,
    onBack: () -> Unit,
    /**
     * P1-2: the focused entry's handle — [SearchScreen] requests focus on
     * it once, on entry. Null (the default) leaves the field unfocused.
     */
    focusRequester: FocusRequester? = null,
) {
    Row(
        // Video audit #19 (Nov 2026): the field is the top bar, so it
        // must clear the status bar itself — a custom Row gets no inset
        // from the Scaffold (only TopAppBar does). Without this the field
        // sat half under the clock on edge-to-edge devices.
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = RaddTokens.Space.Gutter, vertical = RaddTokens.Space.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        // 3856: the back slot is ALWAYS reserved (48dp), icon or not.
        // Inserting it on the first keystroke shifted/remounted the
        // focused field mid-burst and fast typing collapsed to a prefix
        // (Signal→Si). Constant geometry = focus and text survive.
        Box(Modifier.size(RaddTokens.Touch.MinTarget), contentAlignment = Alignment.Center) {
            if (showBack) {
                IconButton(onClick = onBack, modifier = Modifier.size(RaddTokens.Touch.MinTarget).focusProperties { canFocus = false }) {
                    Icon(
                        // S8 (round 2): the house back glyph, not the Material default ArrowBack icon.
                        painterResource(R.drawable.ic_action_arrow_left),
                        contentDescription = "Back",
                    )
                }
            }
        }
        // 3849: key() keeps field identity/focus when back inserts before it
        // on first keystroke; unkeyed, it remounted and fast typing collapsed.
        key("search-field") {
        SearchField(
            query = query,
            queryEpoch = queryEpoch,
            onQueryChanged = onQueryChanged,
            onClear = onClear,
            onSubmit = onSubmit,
            focusRequester = focusRequester,
            onVoiceSearch = onVoiceSearch,
            voiceSearchAvailable = voiceSearchAvailable,
            modifier = Modifier.weight(1f),
        )
        }
    }
}

/** 3864: the ONE query debounce — text is instant, VM hears it after this pause and searches at once (no second VM delay). */
internal const val SEARCH_FIELD_DEBOUNCE_MS = 150L

/**
 * The search field, extracted so its hint behaviour is unit-testable
 * (see SearchFieldHintTest): a filled rounded pill whose prompt is a
 * PLACEHOLDER only. A label with the same text used to float above the
 * typed text (audit #33) — the placeholder vanishes the moment the first
 * character is typed, and the accessible name rides on semantics instead.
 * The field searches titles and people; only the prompt is unified
 * with Home's bar, not the capability.
 * Mockup (Nov 2026): one rounded field, 52dp tall, prompt
 * "Search titles or people" (screenshot-fix D2, 2026-11-16: the old
 * "Search titles, genres, or cast" truncated mid-word — "Search titles,
 * genres, or" — on a narrow phone, because the field is too narrow for
 * 30 characters next to the search icon. The shorter prompt names what
 * the field takes and fits). P1-12 (Nov 2026): "cast" is dated and
 * ambiguous — "people" names what the field takes.
 * SE-3 (round 2): the field is a full pill now (Shape.Pill), with a mic
 * beside the clear action — voice entry, TalkBack "Voice search". The mic
 * only exists when [voiceSearchAvailable] is true; a device with no
 * speech recognizer never sees it. The trailing actions crossfade
 * (AnimatedContent) instead of swapping, so the field never jumps.
 */
@Composable
internal fun SearchField(
    query: String,
    queryEpoch: Long = 0L,
    onQueryChanged: (String) -> Unit,
    onClear: () -> Unit = { onQueryChanged("") },
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * P1-2: the focused entry's handle — [SearchScreen] requests focus on
     * it once, on entry. Null (the default) leaves the field unfocused:
     * every other caller renders the field without taking focus.
     */
    focusRequester: FocusRequester? = null,
    // Audit #17: the Home search bar names what it takes — titles and
    // shows — while Search keeps the shorter hint. The review's prompt
    // names all three: titles, genres, or cast.
    label: String = "Search titles or people",
    /** SE-3: voice entry — null means no mic (no recognizer on this device). */
    onVoiceSearch: (() -> Unit)? = null,
    voiceSearchAvailable: Boolean = false,
) {
    // 3856: the field OWNS its text (SearchFieldController). Typing —
    // physical or on-screen, same path — writes only local state; the
    // ViewModel is notified one-way debounced, never synchronously
    // inside onValueChange, and its lagging echoes/results can never
    // reseed the field. Only an explicit external set with a NEW epoch
    // (recent/suggestion/voice/clear/preset) replaces the text.
    val controller = remember { SearchFieldController(query, queryEpoch) }
    // 3864: only external events reseed (new epoch); user typing never
    // bumps epoch and results/echoes never write the field.
    LaunchedEffect(queryEpoch) {
        controller.applyExternal(queryEpoch, query)
    }
    val currentOnQueryChanged by rememberUpdatedState(onQueryChanged)
    // 3864: debounce the QUERY, never the text. Per-keystroke VM
    // round-trips recomposed the whole screen + local/server search
    // mid-burst and fast typing collapsed to a prefix (Grey->Gr).
    // Field text updates instantly; the VM hears it after a pause.
    // Reading state.text in composition subscribes to every edit;
    // LaunchedEffect(currentText) restarts the debounce per keystroke.
    // 3884: snapshotFlow, not a composition read — reading the text
    // here recomposed the whole field per keystroke and fast
    // physical typing dropped letters (Grey->Gre, Bandaa->Ban).
    LaunchedEffect(controller) {
        snapshotFlow { controller.text }
            .collectLatest { text ->
                if (text == controller.lastSent) return@collectLatest
                delay(SEARCH_FIELD_DEBOUNCE_MS)
                controller.pendingNotification()?.let(currentOnQueryChanged)
            }
    }
    var lastSubmitAt by remember { mutableLongStateOf(0L) }
    var lastSubmitText by remember { mutableStateOf<String?>(null) }
    fun submitFlushed() {
        // Enter submits the FIELD's full text at once (flush bypasses
        // debounce) — recents record exactly what was typed.
        // Hardware Enter fires preview-key AND IME action: dedupe.
        val now = System.currentTimeMillis()
        if (controller.text == lastSubmitText && now - lastSubmitAt < 800L) return
        lastSubmitAt = now; lastSubmitText = controller.text
        controller.flush()?.let(onQueryChanged)
        onSubmit(controller.text)
    }
    RaddTextSelection {
    // 3872: state-based field — the IME writes TextFieldState directly,
    // no value/onValueChange round-trip to drop letters under fast typing.
    TextField(
        value = controller.value,
        onValueChange = { next -> controller.onUserEdit(next) },
        modifier = modifier.fillMaxWidth().heightIn(min = RaddTokens.Component.SearchFieldHeight).border(RaddTokens.Border.Hairline, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp)) // token-exempt: Home search smoke radius
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            // Limrun 3472: a hardware/emulator Enter never reached
            // onSearch — it fell through to focus traversal and landed
            // on the Genre tab. Consume Enter here and submit.
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                    // 3864: consume BOTH down and up — the unconsumed
                    // key-up fell through to focus traversal and
                    // activated the Genre chip, collapsing the search
                    // and losing the submitted recent.
                    if (event.type == KeyEventType.KeyDown) submitFlushed()
                    true
                } else {
                    false
                }
            }
            .semantics { contentDescription = label },
        singleLine = true,
        // Rehan 17:56: exactly Home search look — white 14sp,
        // white hint, light smoke plate (48dp touch floor kept).
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
        placeholder = {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                painterResource(R.drawable.ic_action_search),
                contentDescription = "Search",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp), // token-exempt: Home search glyph
            )
        },
        trailingIcon = {
            // 3856: stable trailing geometry — the clear button's slot is
            // always reserved (invisible + disabled while empty) instead
            // of an AnimatedContent swap on the first keystroke, another
            // structural change around the focused field mid-burst.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (voiceSearchAvailable && onVoiceSearch != null) {
                    IconButton(onClick = onVoiceSearch, modifier = Modifier.focusProperties { canFocus = false }) {
                        Icon(
                            painterResource(R.drawable.ic_action_mic),
                            contentDescription = "Voice search",
                        )
                    }
                }
                // 3889: no controller.text read in composition
                // (per-keystroke recompose dropped fast letters);
                // clear always present, non-focusable so Enter
                // can never activate it and wipe the query.
                // 3892: X invisible while empty (slot reserved, no
                // layout shift); boolean-only read, no per-keystroke
                // whole-field recompose beyond empty<->non-empty.
                val hasText by androidx.compose.runtime.remember {
                    androidx.compose.runtime.derivedStateOf { controller.text.isNotEmpty() }
                }
                IconButton(
                    onClick = {
                        controller.clearLocal()
                        onClear()
                    },
                    enabled = hasText,
                    modifier = Modifier.focusProperties { canFocus = false }
                        .then(if (hasText) Modifier else Modifier.alpha(0f)),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_action_close),
                        contentDescription = "Clear search",
                    )
                }
            }
        },
        // 3892: autocorrect ate the space in fast multi-word typing
        // (Bandaa SinghChaudhary) — search text is literal.
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Search,
            autoCorrectEnabled = false,
            capitalization = KeyboardCapitalization.None,
        ),
        // Session 121 (P-12): searching dismisses the keyboard so the
        // results are visible instead of sitting under it.
        // Every IME action submits: keyboards that ignore ImeAction.Search
        // send Done/Go/Send/Next, and the default Next action moved focus
        // to the Genre tab (Limrun 3472).
        // Every IME action submits (Search/Done/Go/Send/Next alike):
        // keyboards that ignore ImeAction.Search still land here, and
        // the default Next focus-traversal to the Genre tab never runs.
        keyboardActions = KeyboardActions(
            onSearch = { submitFlushed() }, onDone = { submitFlushed() },
            onGo = { submitFlushed() }, onSend = { submitFlushed() },
            onNext = { submitFlushed() },
        ),
        shape = RoundedCornerShape(12.dp), // token-exempt: Home search smoke radius
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Black.copy(alpha = 0.16f),
            unfocusedContainerColor = Color.Black.copy(alpha = 0.16f),
            disabledContainerColor = Color.Black.copy(alpha = 0.16f),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
    )
    }
}

/**
 * SE-3 (round 2): whether this device can answer a voice search — a speech
 * recognizer must be installed. Pure over the [PackageManager] so a test can
 * pin it without an activity. A missing recognizer hides the mic entirely
 * (never a dead button), per the SE-3 decision.
 */
internal fun isVoiceSearchAvailable(packageManager: PackageManager): Boolean {
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.queryIntentActivities(
            intent,
            PackageManager.ResolveInfoFlags.of(0),
        ).isNotEmpty()
    } else {
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(intent, 0).isNotEmpty()
    }
}

/**
 * Motion (round 2): the entrance delay for one result row, in ms — 40ms per
 * row, capped at 300ms so a long list never waits on the animation. Pure
 * over the row's position, so it is stable across recompositions and
 * unit-testable without a composition (see SearchMotionTest).
 */
internal fun searchEntranceDelayMs(index: Int): Int = (index * 40).coerceIn(0, 300)

/**
 * Motion (round 2): one result row's entrance — a fade on the effects
 * spring plus a 24dp rise on the spatial spring, behind its delay. The
 * delay is a coroutine delay before the flip, so the springs themselves
 * stay the RaddMotion tokens. Reduce-motion renders the content directly:
 * no movement, no wait.
 * P2-12 (audit B-43): the visibility now reads the caller's entered set
 * ([enteredIds], the My List pattern) instead of this wrapper's own local
 * state — which died with the recycled lazy slot, so a result row that
 * scrolled out and back replayed its entrance. [enterId] is the row's
 * stable identity (the result trio's content key, or a suggestion's work
 * id); [onEntered] records it once the delay has elapsed. The set lives
 * above the lazy list and is reset on [staggerKey] — a new query
 * re-staggers, a scroll-back does not.
 */
@Composable
internal fun SearchStaggeredFade(
    delayMillis: Int,
    enterId: String,
    enteredIds: Set<String>,
    onEntered: (String) -> Unit,
    modifier: Modifier = Modifier,
    // Round 6 (motion): the stagger re-runs on every new query, not just on
    // entry. The key identifies the search whose results are on screen — the
    // first result's id. It changes when a new query lands with different
    // results (every row re-staggers), and stays put on appends and while
    // typing (settled rows are never re-animated by a keystroke or a page).
    // Null keeps the old entry-only behaviour (a single entrance).
    staggerKey: Any? = null,
    content: @Composable () -> Unit,
) {
    if (rememberReduceMotion()) {
        Box(modifier) { content() }
        return
    }
    // Home's rail pattern, copied exactly: under inspection mode
    // (Paparazzi) the content starts visible, so the golden shows what the
    // phone shows after the entrance, not the pre-entrance empty list.
    // Paparazzi does not set inspection mode itself — the snapshot test
    // provides it (shotSearch wraps in LocalInspectionMode provides true).
    val inInspectionMode = LocalInspectionMode.current
    val isEntered = enterId in enteredIds
    LaunchedEffect(staggerKey) {
        if (inInspectionMode) return@LaunchedEffect
        if (enterId in enteredIds) return@LaunchedEffect
        if (delayMillis > 0) delay(delayMillis.toLong())
        onEntered(enterId)
    }
    // 3710: stagger reset blanked existing rows; paint at once.
    Box(modifier) { content() }
}

/** The three scopes the category tabs offer above the results (SE-1). */
internal enum class SearchCategoryTab { GENRE, LANGUAGE, YEAR }

/** Swipe tabs (owner, 24 Dec 2026): left swipe Genre->Language->Year, right swipe back. Pure for tests. */
internal fun nextCategoryTab(tab: SearchCategoryTab, dragX: Float): SearchCategoryTab = when {
    dragX < -64f -> SearchCategoryTab.entries.getOrElse(tab.ordinal + 1) { tab }
    dragX > 64f -> SearchCategoryTab.entries.getOrElse(tab.ordinal - 1) { tab }
    else -> tab
}

/** Test tags for the category tabs and their quick chips (SE-1). */
internal const val CategoryTabGenreTag = "searchCategoryTabGenre"
internal const val CategoryTabLanguageTag = "searchCategoryTabLanguage"
internal const val CategoryTabYearTag = "searchCategoryTabYear"

/**
 * SE-1 (round 2): the category tabs above the results — a tab strip
 * (Genre / Language / Year) with quick chips under it, so the viewer
 * scopes the list without opening the sheet. The chips are the most-picked
 * values in each facet; the sheet still holds the full list. A tap applies
 * at once (the ViewModel re-runs the search), and the selected chip is the
 * live filter value — tapping the selected chip again clears it back to All.
 */
/**
 * 2027 Search fix: Surprise me with press feedback — the button scales
 * to 0.96 and gains a jade ring plus a jade wash while pressed, on the
 * expressive effects spring, and springs back on release. A tap with no
 * answer reads as a dead button; this one answers in the same frame.
 * Reduce-motion holds the scale at 1 (the ring and wash still confirm
 * the press). Shared by the discovery page and the no-results state,
 * so the same action feels the same in both places.
 */
@Composable
private fun SurpriseMeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = rememberReduceMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.96f else 1f,
        animationSpec = RaddMotion.defaultEffects(),
        label = "surpriseMePressScale",
    )
    OutlinedButton(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RaddTokens.Shape.Pill,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (pressed) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            } else {
                Color.Transparent
            },
        ),
        contentPadding = PaddingValues(horizontal = RaddTokens.Component.SurprisePaddingHorizontal, vertical = RaddTokens.Space.Sm),
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(
                if (pressed) {
                    Modifier.border(
                        width = RaddTokens.Border.Selected,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RaddTokens.Shape.Pill,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(
            painterResource(R.drawable.ic_action_shuffle),
            contentDescription = "Shuffle",
            modifier = Modifier.size(RaddTokens.Icon.Sm),
        )
        Spacer(Modifier.width(RaddTokens.Space.Xxs))
        Text("Surprise me", style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * SE-2 (round 2): the saved-filter row above the rail — one chip per kept
 * combination, newest last. A tap re-applies the combination (the ViewModel
 * re-runs the search); the X removes it. The row only exists while at
 * least one filter is saved — the caller hides it otherwise.
 */
@Composable
internal fun SavedFilterRow(
    savedFilters: List<SavedSearchFilter>,
    onApply: (SavedSearchFilter) -> Unit,
    onRemove: (SavedSearchFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Polish 12 Dec 2026: rides ScrollingChipRow so the last saved
    // filter fades at the edge (filter-fade) instead of hard-clipping.
    ScrollingChipRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 0.dp),
        horizontalSpacing = RaddTokens.Space.Sm,
        fadeHeight = 48.dp,
    ) {
        savedFilters.distinctBy { it.label.trim().lowercase() }
            .forEach { saved -> item(key = "saved-filter:" + saved.label.trim().lowercase()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RaddTokens.Shape.Group) // grouped row family
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    // Spacious pass (Dec 2026): no vertical padding here —
                    // the × is a 48dp hit area now, and the chip's height
                    // is the button's 48dp; the old 4dp top/bottom padding
                    // would have ballooned the chip to 56dp. The label box
                    // below still carries its own 4dp vertical padding.
                    .heightIn(min = RaddTokens.Component.ChipMinHeight),
            ) {
                // The label is the apply control: its spoken name and its
                // click live on the same node, so a TalkBack double-tap on
                // the announced name applies the filter. The X is a sibling
                // of this box, not a child of the clickable — as a child,
                // the X's remove action answered the chip's own tap instead
                // of the apply action (SavedFilterRowTest, round 2).
                // No weight here: the row sits in a horizontally scrolling
                // row, whose width is unbounded, so weight(1f) measures
                // this box at zero width and the label vanishes.
                Box(
                    modifier = Modifier
                        // Lane2b: label apply box meets the 48dp touch
                        // floor itself (was ~24dp text height); the row
                        // already renders 48dp tall via the X button, so
                        // the visual chip does not grow.
                        .heightIn(min = RaddTokens.Touch.MinTarget)
                        .clickable { onApply(saved) }
                        .semantics {
                            contentDescription = "Apply saved filter ${saved.label}"
                            onClick(label = "Apply saved filter ${saved.label}") { onApply(saved); true }
                        }
                        .padding(start = RaddTokens.Space.Md, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = saved.label,
                        modifier = Modifier.widthIn(max = 240.dp), // token-exempt: chip label clip guard
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onRemove(saved) },
                    modifier = Modifier.size(RaddTokens.Touch.MinTarget),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_action_close),
                        contentDescription = "Remove saved filter ${saved.label}",
                        modifier = Modifier.size(RaddTokens.Icon.Md),
                    )
                }
            }
            }
        }
    }
}

/**
 * One pasted address, one play button: the row says what will play — the file
 * name, with the pasted address underneath — and nothing about where it came
 * from beyond the address itself. The viewer typed it, so showing it back is
 * showing their own text, not a catalog link. One Play control, not two:
 * the icon button and the text button used to do the same thing.
 */
@Composable
private fun DirectVideoRow(url: String, title: String, onPlay: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(onClick = onPlay, shape = RaddTokens.Shape.Pill) {
            Text("Play", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * MovieBox filter lane (24 Dec 2026): ONE filter system, two clean
 * rows. Row one is the type — All / Movies / Series / Anime / K-Pop,
 * All pinned, the rest scrolling with the shared edge fade and the
 * reveal-scroll that brings a selected chip fully into view. Row two
 * is the facets a viewer scopes by — Genre, Industry, Year, Language —
 * each chip wearing its live value in jade tint when set ("Action",
 * "Hindi", "2024") and its facet name when not, plus the Filters door
 * for quality/plan/sort/saved combinations. Every facet chip opens
 * the one filter sheet; there is no second active-chips row and no
 * saved-filter row stacked on the screen any more.
 *
 * Industry is the honest name for the country facet the server
 * answers (Bollywood/Hollywood/Pakistani/Korean…): no country wire
 * parameter exists, so the chip is never labelled with a fact the
 * catalog cannot honour.
 */
/** Test-tag prefix for the facet value chips (`activeFilter:genre`, …). */
internal const val ActiveFilterChipTagPrefix = "activeFilter:"

/** The year facet as one short label: a single year, or a range. */
private fun yearRangeLabel(from: Int?, to: Int?): String? = when {
    from == null && to == null -> null
    from != null && from == to -> "$from"
    from != null && to != null -> "$from–$to"
    from != null -> "From $from"
    else -> "To $to"
}

/** One facet door: facet name when unset, live value in jade when set. */
@Composable
private fun FilterFacetChip(
    facet: String,
    value: String?,
    tag: String,
    onClick: () -> Unit,
) {
    RaddChip(
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            labelColor = MaterialTheme.colorScheme.onSurface,
        ),
        selected = value != null,
        onClick = onClick,
        label = {
            Text(
                value ?: facet,
                fontWeight = if (value != null) FontWeight.Bold else FontWeight.Normal,
                style = raddChipTextStyle(), // chip 12sp mobile scale
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp), // token-exempt: facet chip clip guard
            )
        },
        trailingIcon = {
            Icon(
                painterResource(R.drawable.ic_action_chevron_right),
                contentDescription = null,
                modifier = Modifier
                    .size(RaddTokens.Icon.Md)
                    .graphicsLayer { rotationZ = 90f },
            )
        },
        showSelectedCheck = false,
        modifier = Modifier
            .testTag(tag)
            .semantics {
                contentDescription = if (value != null) "$facet: $value" else facet
            },
    )
}

@Composable
internal fun FilterRail(
    state: SearchUiState,
    groups: List<TypeGroup> = emptyList(),
    onSelectType: (String?) -> Unit,
    onOpenFilters: () -> Unit,
    // A facet chip opens the sheet at its own section. The default
    // keeps older callers (door-only) opening the sheet at the top.
    onOpenFacet: (SearchFilterFacet) -> Unit = { onOpenFilters() },
    // Batch6: rail "All" means reset everything, not type-only.
    onResetFilters: () -> Unit = {},
) {
    val effectiveType = effectiveTypeChip(state.filters.type, groups)
    val listState = rememberLazyListState()
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(effectiveType, reduceMotion) {
        // All is pinned outside the scrolling row; indices shift by one.
        val selectedIndex = railTypeChips.indexOfFirst { it.second == effectiveType } - 1
        if (selectedIndex < 0) return@LaunchedEffect
        // The effect launches before the row's first layout pass, so wait a frame:
        // layoutInfo is empty until the row is measured.
        withFrameNanos { }
        val info = listState.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) return@LaunchedEffect
        val item = visible.firstOrNull { it.index == selectedIndex }
        if (item == null) {
            // Not composed yet (far off-screen) — bring it to the start.
            if (reduceMotion) listState.scrollToItem(selectedIndex) else listState.animateScrollToItem(selectedIndex)
            return@LaunchedEffect
        }
        val start = info.viewportStartOffset
        val end = info.viewportEndOffset
        val itemStart = item.offset
        val itemEnd = item.offset + item.size
        when {
            itemStart < start -> if (reduceMotion) listState.scrollBy((itemStart - start).toFloat()) else listState.animateScrollBy((itemStart - start).toFloat())
            itemEnd > end -> if (reduceMotion) listState.scrollBy((itemEnd - end).toFloat()) else listState.animateScrollBy((itemEnd - end).toFloat())
        }
        // Video audit #33 (Nov 2026): the reveal scroll is programmatic,
        // so the snap fling behaviour never runs for it — it can leave
        // the row resting with the leading chip as a one-letter sliver
        // ("s" of Series). Settle the leading edge on a chip start: if
        // the first visible chip is cut at the start, scroll just past
        // it so the next chip sits flush. The selected chip stays fully
        // visible — it sits at or after the second chip's start, which
        // is at least the scrolled distance from the edge.
        withFrameNanos { }
        val settled = listState.layoutInfo
        val first = settled.visibleItemsInfo.firstOrNull()
        if (first != null && first.offset < settled.viewportStartOffset) {
            val cut = settled.viewportStartOffset - first.offset
            if (reduceMotion) listState.scrollBy((first.size - cut).toFloat()) else listState.animateScrollBy((first.size - cut).toFloat())
        }
    }
    // The Filters door counts only what its own sheet sections own
    // beyond the four facet chips (quality, plan, sort) — a live
    // genre/language/year/industry already reads on its chip, so
    // counting it again on the door would say the same fact twice.
    val doorFilterCount = listOf(
        state.filters.quality != QualityFilter.ALL,
        state.filters.includedOnly,
        state.sort != SearchSort.DEFAULT,
    ).count { it }
    val filtersLabel = if (doorFilterCount > 0) "Filters ($doorFilterCount)" else "Filters"
    val filtersA11y = if (doorFilterCount > 0) "Filters, $doorFilterCount active" else "Filters"
    val haptics = LocalHapticFeedback.current
    val chipTick: () -> Unit = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    // LaneB 25 Dec: no drag detector on the rail. It raced the chip
    // rows own horizontal scroll, so one swipe scrolled chips,
    // changed type, or both depending where the finger landed
    // (inverted/inconsistent, APK4684) — the same flaw Home fixed
    // in f913. Chips scroll and tap; type changes only by tap.
    Column(modifier = Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Pinned All: always visible (never scrolls away); tap resets
        // query + filters + sort.
        RaddChip(
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.primary,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                labelColor = MaterialTheme.colorScheme.onSurface,
            ),
            selected = effectiveType == null,
            onClick = { chipTick(); onResetFilters() },
            label = {
                Text(
                    "All",
                    fontWeight = if (effectiveType == null) FontWeight.Bold else FontWeight.Normal,
                    style = raddChipTextStyle(),
                )
            },
            shape = RaddTokens.Shape.Chip,
            modifier = Modifier.testTag("searchChipAllPinned")
                .semantics { contentDescription = "All types" },
        )
        ScrollingChipRow(
            modifier = Modifier.weight(1f).bleedEndByGutter(),
            state = listState,
            rowTestTag = FilterRailTypeRowTag,
            contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Batch 0.1 crash guard: dedupe + stable key.
            items(
                railTypeChips.drop(1).distinctBy { it.second },
                key = { "search-type-" + it.second },
            ) { (label, value) ->
                val selected = effectiveType == value
                RaddChip(
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    selected = selected,
                    onClick = { chipTick(); onSelectType(value) },
                    label = {
                        Text(
                            label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            style = raddChipTextStyle(),
                        )
                    },
                    modifier = Modifier,
                )
            }
        }
    }
    // Row 2 of 2: Language first (the facet a desi viewer reaches
    // for most), then Genre / Industry / Network / Year value chips
    // and the Filters door. One scrolling row, shared fade, same
    // chip family as the type row above it. Language choices live
    // in the sheet's Language section — no third direct-chip row.
    ScrollingChipRow(
        modifier = Modifier.bleedEndByGutter(),
        contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        rowTestTag = FilterRailRowTag,
        fadeTestTag = FilterRailFadeTag,
    ) {
        item {
            FilterFacetChip(
                facet = "Language",
                value = state.filters.language.takeIf { it != LanguageFilter.ALL }?.label,
                tag = "${ActiveFilterChipTagPrefix}language",
                onClick = { chipTick(); onOpenFacet(SearchFilterFacet.LANGUAGE) },
            )
        }
        item {
            FilterFacetChip(
                facet = "Genre",
                value = state.filters.genre.takeIf { it != GenreFilter.ALL }?.label,
                tag = "${ActiveFilterChipTagPrefix}genre",
                onClick = { chipTick(); onOpenFacet(SearchFilterFacet.GENRE) },
            )
        }
        item {
            FilterFacetChip(
                facet = "Industry",
                value = state.filters.industry.takeIf { it != IndustryFilter.ALL }?.label,
                tag = "${ActiveFilterChipTagPrefix}industry",
                onClick = { chipTick(); onOpenFacet(SearchFilterFacet.INDUSTRY) },
            )
        }
        item {
            FilterFacetChip(
                facet = "Network",
                value = state.filters.network.takeIf { it != NetworkFilter.ALL }?.label,
                tag = "${ActiveFilterChipTagPrefix}network",
                onClick = { chipTick(); onOpenFacet(SearchFilterFacet.NETWORK) },
            )
        }
        item {
            FilterFacetChip(
                facet = "Year",
                value = yearRangeLabel(state.filters.yearFrom, state.filters.yearTo),
                tag = "${ActiveFilterChipTagPrefix}year",
                onClick = { chipTick(); onOpenFacet(SearchFilterFacet.YEAR) },
            )
        }
        item {
            // The Filters door: an action, not a selection — tonal fill
            // + outline, count in the label is the only active signal.
            FilterChip(
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    iconColor = MaterialTheme.colorScheme.onSurface,
                ),
                selected = false,
                onClick = { chipTick(); onOpenFilters() },
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
                    ) {
                        Icon(painterResource(R.drawable.ic_action_sliders), contentDescription = "Sliders", modifier = Modifier.size(RaddTokens.Icon.Md))
                        Text(filtersLabel, style = raddChipTextStyle())
                    }
                },
                shape = RaddTokens.Shape.Chip,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = false,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                    selectedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    borderWidth = RaddTokens.Border.Hairline,
                    selectedBorderWidth = RaddTokens.Border.Hairline,
                ),
                modifier = Modifier
                    .heightIn(min = RaddTokens.Component.ChipMinHeight)
                    .semantics { contentDescription = filtersA11y },
            )
        }
    }
    }
}

/**
 * Mockup (Nov 2026): recent searches as a list, not a chip rail — one row
 * per search, clock icon, tap to run it, × to drop that row. Used on the
 * discovery page and under a pasted link, where it is the way back.
 *
 * The tags let a test tap the clickable owners themselves — the row and
 * its × — instead of a child Text/Icon whose tap has to resolve upward
 * (see SearchDiscoveryTest: the row sits below the fold in the short
 * Robolectric window, so the test scrolls first, then taps the tag).
 */
internal const val RecentRowTagPrefix = "recent:"
internal const val RemoveRecentTagPrefix = "remove-recent:"

@Composable
internal fun RecentsSection(state: SearchUiState, onRunRecent: (String) -> Unit, onRemoveRecent: (String) -> Unit) {
    RecentsList(
        recents = state.visibleRecents,
        onRunRecent = onRunRecent,
        onRemoveRecent = onRemoveRecent,
    )
}

@Composable
internal fun RecentsList(
    recents: List<String>,
    onRunRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit = {},
) {
    // MovieBox exact (24 Dec 2026, clip 3/4 ~39s): "Recent" bold left,
    // trash + Clear right, dark rounded chips wrapping below (29dp tall,
    // 8dp gaps, 14sp). Per-chip x kept so one search can still be dropped.
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Recent",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .heightIn(min = RaddTokens.Touch.MinTarget)
                    .testTag("clear-recents")
                    .clickable { onClearRecents() }
                    .padding(horizontal = RaddTokens.Space.Sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Clear",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            modifier = Modifier.padding(top = RaddTokens.Space.Sm),
        ) {
            recents.distinctBy { it.trim().lowercase() }.forEach { recent ->
                // Two sibling targets, never nested clickables: the
                // label runs the search, the x removes it. Nested
                // clickables merged into one semantics node and the
                // chip tap resolved to neither action (CI 51505198838
                // and 51507758848: query stayed null, x tap worked).
                // Same chip geometry: Md ends, Xs gap, Sm vertical.
                Row(
                    modifier = Modifier
                        .heightIn(min = RaddTokens.Component.ChipMinHeight)
                        .clip(RaddTokens.Shape.Chip)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        recent,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 240.dp) // token-exempt: long recent ellipsises, never pushes chip off-screen
                            .testTag("$RecentRowTagPrefix$recent")
                            .clickable { onRunRecent(recent) }
                            .padding(
                                start = RaddTokens.Space.Md,
                                end = RaddTokens.Space.Xs,
                                top = RaddTokens.Space.Sm,
                                bottom = RaddTokens.Space.Sm,
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .testTag("$RemoveRecentTagPrefix$recent")
                            .clickable { onRemoveRecent(recent) }
                            .padding(
                                end = RaddTokens.Space.Md,
                                top = RaddTokens.Space.Sm,
                                bottom = RaddTokens.Space.Sm,
                            ),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_action_close),
                            contentDescription = "Remove $recent",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(RaddTokens.Icon.Micro),
                        )
                    }
                }
            }
        }
    }
}

/** Test tag prefix for one instant local row, so a test can tap the row itself. */
internal const val LocalResultRowTagPrefix = "local-result:"

/**
 * Feel-instant S3a/S3c: the instant local answer — titles this device
 * already knows, painted while the server search is still out (or after
 * it failed). One row per title: a small poster, the title, and the year
 * + type line the rail already paints. SR-1: a tap opens the title — the
 * row is a page, not a question restated. The ViewModel resolves the
 * title through the server search and opens Detail; the index itself
 * still carries no id.
 */
@Composable
internal fun LocalSearchResults(
    results: List<LocalSearchResult>,
    onResultClick: (LocalSearchResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Instant answers use the same row shape as server results —
    // poster left, title + year/type, no per-row play button
    // (row tap opens Detail; Play lives there) — never a poster grid
    // that reflows into rows when the server answer lands.
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = RaddTokens.Space.Sm, bottom = 96.dp), // token-exempt: last row clears nav/keyboard
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
    ) {
        items(results, key = { "${it.title.lowercase()}|${it.type}|${it.year}" }) { result ->
            // Row label, not the rail group label: the server row
            // that replaces this instant row paints "2023 \u00b7 Movie",
            // never the group header's "Movies".
            val meta = listOfNotNull(
                displayYearLabel(result.year, currentCalendarYear()),
                WorkTypeLabel.of(result.type, null),
            ).joinToString(" \u00b7 ")
            val spoken = listOf(result.title, meta)
                .filter { it.isNotBlank() }.joinToString(", ")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 76.dp) // token-exempt: MovieBox row 68-76dp
                    .clip(RaddTokens.Shape.Card)
                    .testTag("$LocalResultRowTagPrefix${result.title}")
                    .semantics { contentDescription = spoken }
                    .clickable { onResultClick(result) }
                    .padding(vertical = RaddTokens.Space.Micro),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                CatalogImage(
                    url = result.posterUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(width = 48.dp, height = 72.dp) // token-exempt: 2:3 row poster
                        .clip(RaddTokens.Shape.Poster),
                    surface = ImageSurface.Thumb,
                    fallbackLabel = result.title,
                    slotAspect = CardGeometry.POSTER_ASPECT,
                    fitWideArt = true,
                )
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { },
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro),
                ) {
                    Text(
                        result.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Reserved meta + cast lines, same geometry as
                    // the server row that replaces this instant row
                    // (the local index carries no cast truth, so the
                    // cast line stays blank until the server answer
                    // paints top-2 cast in the same slot).
                    Text(
                        meta.ifBlank { " " },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        " ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * MovieBox search row meta (25 Dec 2026, item 14): season first when
 * this row IS one season (seasons stay separate rows, each with its
 * OWN year from [Post.yearLabel]), else year + type; honest rating
 * last. No genre/language repeat — language is the top-right badge,
 * cast is its own line. Pure, so a test pins season years.
 */
internal fun searchResultMetaLine(post: Post): String = listOfNotNull(
    post.seasonCardLabel,
    post.yearLabel,
    post.typeLabel?.takeIf { post.seasonCardLabel == null },
    post.displayRatingOrNull?.let { "\u2605 $it" },
).distinct().joinToString(" \u00b7 ")

/**
 * MovieBox list row (25 Dec 2026, item 14): typed results are rows,
 * not the poster grid — 76dp, poster left (48x72, radius 8, branded
 * title fallback, never blank), title/meta/top-2 cast, language
 * badge top-right, no per-row play button. One tap opens Detail (same
 * copy/season/language the row names). Large font grows the row
 * (heightIn min, title 2 lines, meta/cast 1 line ellipsis) — no
 * overlap. Discovery/browse keep the poster grid; only typed
 * search answers read as a list, like MovieBox.
 */
@Composable
internal fun SearchResultListRow(
    post: Post,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = com.raddstream.app.network.models.WireText.listOf(post.language),
    )
    // APK4776: empty language = no badge, never fake "Original".
    val badgeShown = com.raddstream.app.ui.theme.LocalAppDesign.current
        .featureShown("language_badge") &&
        TileAudioBadges.hasLanguageTruth(post)
    val badge = posterLanguageBadge(post, LocalCardAudioPreference.current)
    val meta = searchResultMetaLine(post)
    val cast = posterCastLine(post)
    val a11y = listOfNotNull(
        title,
        meta.takeIf { it.isNotBlank() },
        cast?.let { "starring $it" },
        badge.takeIf { badgeShown }?.let { "$it audio" },
    ).joinToString(", ")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp) // token-exempt: MovieBox row 68-76dp
            .clip(RaddTokens.Shape.Card)
            .semantics { contentDescription = a11y }
            .clickable { onClick() }
            .padding(vertical = RaddTokens.Space.Micro),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        CatalogImage(
            url = post.posterUrl,
            contentDescription = null,
            modifier = Modifier
                .size(width = 48.dp, height = 72.dp) // token-exempt: 2:3 row poster
                .clip(RaddTokens.Shape.Poster),
            surface = ImageSurface.Thumb,
            fallbackLabel = title,
            slotAspect = CardGeometry.POSTER_ASPECT,
            fitWideArt = true,
        )
        Column(
            Modifier.weight(1f).clearAndSetSemantics { },
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // APK4761: meta and cast lines are always reserved
            // (blank when unknown) so a row with no cast truth has
            // the same text geometry as one with top-2 cast — no
            // jump between rows, and none when instant rows are
            // replaced by server rows. Unknown stays unpainted,
            // never invented.
            Text(
                meta.ifBlank { " " },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                cast ?: " ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            Modifier.height(72.dp).clearAndSetSemantics { }, // token-exempt: badge top, poster height
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (badgeShown) {
                Text(
                    text = badge,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = brandSp(10), lineHeight = brandSp(12),
                    ),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RaddTokens.Shape.Pill)
                        .background(Color.Black.copy(alpha = 0.82f))
                        .border(
                            RaddTokens.Border.Hairline,
                            MaterialTheme.colorScheme.primary,
                            RaddTokens.Shape.Pill,
                        )
                        .padding(
                            horizontal = RaddTokens.Space.Sm,
                            vertical = RaddTokens.Space.Micro,
                        ),
                )
            } else {
                Spacer(Modifier.height(RaddTokens.Space.Md))
            }
        }
    }
}

/** Test tag on the discovery page's loading skeleton, so a test can tell loading from the settled hint. */
internal const val SearchDiscoverySkeletonTag = "search-discovery-skeleton"

/**
 * Design direction (Nov 2026): one poster-card size on the Search screen —
 * the rail and the 3-up grids share a width, so a card never changes size
 * between rows. The width is the 3-up grid's cell: the screen minus the
 * outer 16dp gutters and the two 12dp gaps, in three. The Trending rail
 * used to be the 120dp rail width while the grids were this cell — the same
 * poster at two sizes on one screen. Pure, so a test can pin it without a
 * composition.
 */
// Mobile scale (owner, 23 Dec 2026): 3 posters per row, Netflix size.
internal fun searchPosterCardWidthDp(screenWidthDp: Int): Int = (screenWidthDp - 40) / 3

/**
 * Search review (Nov 2026), fix 4: the discovery page's loading stand-in —
 * a Continue Watching row skeleton, a "Trending now" rail skeleton and a
 * "For you" grid skeleton in the same slots the real sections take, so
 * nothing reflows when the data lands. Hand-built rows, not
 * PosterRailSkeleton/PosterGridSkeleton: those are lazy layouts and this
 * column scrolls — a lazy child inside it measures with infinite height
 * (Robo #6, the same crash the sheet's heightIn(max = 1200.dp) cap fixed).
 * The cells themselves are the shared [PosterCellSkeleton], so a discovery
 * cell and a rail cell are the same height by construction, not by a second
 * set of numbers.
 */
@Composable
internal fun SearchDiscoverySkeleton(modifier: Modifier = Modifier) {
    // Design direction (Nov 2026): the skeleton cells are the settled
    // cards' width, so nothing reflows when the data lands.
    val cardWidthDp = searchPosterCardWidthDp(LocalConfiguration.current.screenWidthDp)
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag(SearchDiscoverySkeletonTag),
    ) {
        // P1-12: the Continue Watching slot sits first — a header bar and
        // one thumb row — so the skeleton keeps the section order the
        // settled page shows.
        Box(Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Lg).padding(vertical = RaddTokens.Space.Sm)) {
            SkeletonBox(
                Modifier.width(RaddTokens.Skeleton.HeadingWidth).height(RaddTokens.Skeleton.LineLarge),
                shape = RaddTokens.Shape.Thumb, // skeleton bar corner family
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
            SkeletonBox(
                Modifier.width(RaddTokens.Skeleton.PosterWidth).height(RaddTokens.Skeleton.PosterHeight),
                shape = RaddTokens.Shape.Poster, // skeleton poster tier, same as the real card
            )
            Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                Spacer(Modifier.height(RaddTokens.Space.Sm))
                SkeletonBox(
                    Modifier.fillMaxWidth(0.6f).height(RaddTokens.Skeleton.LineSmall),
                    shape = RaddTokens.Shape.Thumb,
                )
                SkeletonBox(
                    Modifier.fillMaxWidth(0.4f).height(RaddTokens.Skeleton.MetaLineHeight),
                    shape = RaddTokens.Shape.Thumb,
                )
                SkeletonBox(
                    Modifier.fillMaxWidth(0.8f).height(RaddTokens.Skeleton.ThinLineHeight),
                    shape = RaddTokens.Shape.Pill, // skeleton progress line, round ends
                )
            }
        }
        // Header slots: shimmer bars where "Trending now" and
        // "For you" will sit. A SectionHeader is its 24dp
        // title with 8dp top and bottom padding, under the section's own
        // top padding — the old 20dp bars left each header 12dp short.
        // The bar carries the header's own padding, then the 8dp gap to
        // the section below it.
        Box(Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Lg).padding(vertical = RaddTokens.Space.Sm)) {
            SkeletonBox(
                Modifier.width(RaddTokens.Skeleton.HeadingWidthShort).height(RaddTokens.Skeleton.LineLarge),
                shape = RaddTokens.Shape.Thumb,
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
            repeat(3) {
                PosterCellSkeleton(Modifier.width(cardWidthDp.dp))
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Step20).padding(vertical = RaddTokens.Space.Sm)) {
            SkeletonBox(
                Modifier.width(RaddTokens.Skeleton.HeadingWidthLong).height(RaddTokens.Skeleton.LineLarge),
                shape = RaddTokens.Shape.Thumb,
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                repeat(3) {
                    PosterCellSkeleton(Modifier.width(cardWidthDp.dp))
                }
            }
            Spacer(Modifier.height(RaddTokens.Space.Lg))
        }
        Spacer(Modifier.height(RaddTokens.Space.Xl))
    }
}

/** Test-tag prefix for one hot/trending row (`hotSearch:<id>`). */
internal const val HotSearchRowTagPrefix = "hotSearch:"

/**
 * MovieBox hot list, cleaned (24 Dec 2026): one ranked row per hot
 * title — jade rank, small poster, title, one honest meta line
 * (rating · year · genre, season named when the card is a season).
 * No ad card, no pink/orange rank badges, no language word baked
 * into the title. The whole row is the tap target.
 */
@Composable
internal fun HotSearchRow(rank: Int, post: Post, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RaddTokens.Touch.MinTarget)
            .testTag("$HotSearchRowTagPrefix${post.id}")
            .clickable(onClick = onClick)
            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(RaddTokens.Space.Xl),
        )
        CatalogImage(
            url = post.posterUrl,
            contentDescription = null,
            modifier = Modifier
                .width(RaddTokens.Component.HotThumbWidth)
                .aspectRatio(CardGeometry.POSTER_ASPECT)
                .clip(RaddTokens.Shape.Poster),
            surface = ImageSurface.Thumb,
            // Never a black blank: missing/failed art paints the
            // branded title fallback, same as result rows.
            fallbackLabel = post.displayTitle,
            slotAspect = CardGeometry.POSTER_ASPECT,
            fitWideArt = true,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs)) {
            Text(
                text = post.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // Season and language lead the meta: separate season
            // cards of one show, and Hindi/Tamil/Eng Sub copies,
            // must tell apart at a glance. The language words are
            // the poster badge's own truth (same preference, same
            // panel switch), never a second guess here.
            val languageBadgeShown = com.raddstream.app.ui.theme.LocalAppDesign.current
                .featureShown("language_badge") &&
                TileAudioBadges.hasLanguageTruth(post)
            val meta = listOfNotNull(
                post.seasonCardLabel,
                if (languageBadgeShown) {
                    posterLanguageBadge(post, LocalCardAudioPreference.current)
                } else {
                    null
                },
                post.displayRatingOrNull?.let { "★ $it" },
                displayYearLabel(post.year, currentCalendarYear()),
                post.genreList.firstOrNull(),
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Hot-list tab selection, shared by header + rows in one composition. */
internal fun hotListPosts(trending: List<Post>, seriesTab: Boolean): List<Post> {
    val movies = trending.filter { it.contentType == "movie" }
    val series = trending.filter { it.contentType != "movie" }
    val picked = if (seriesTab) series else movies
    return (picked.ifEmpty { trending }).take(5)
}

/**
 * Lane3 simplify: a discovery title already in Continue Watching
 * does not repeat in the hot list or For you. Same family and
 * same season (a family card with no season covers the continue
 * season; a different season card stays — seasons stay separate).
 * Pure, so a test pins it without a composition.
 */
internal fun discoveryDuplicatesContinue(post: Post, tiles: List<ResumeTile>): Boolean =
    tiles.any { tile ->
        val sameFamily = post.seasonFamilyKey == tile.post.seasonFamilyKey ||
            (post.id != 0 && post.id == tile.post.id) ||
            (post.workId != null && post.workId == tile.post.workId)
        if (!sameFamily) return@any false
        val postSeason = post.openSeasonEffective
        val tileSeason = tile.season.takeIf { it > 0 } ?: tile.post.openSeasonEffective
        postSeason == null || tileSeason == null || postSeason == tileSeason
    }

@Composable
internal fun HotListTabs(series: Boolean, onSelect: (Boolean) -> Unit, onSeeAllTrending: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Lg),
    ) {
        listOf(false to "Movie", true to "Series").forEach { (isSeries, label) ->
            Column(
                modifier = Modifier
                    .testTag("hot-tab-$label")
                    .clickable { onSelect(isSeries) }
                    .padding(vertical = RaddTokens.Space.Sm),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (series == isSeries) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (series == isSeries) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    Modifier
                        .padding(top = RaddTokens.Space.Xs)
                        .width(RaddTokens.Component.HotTabUnderlineWidth)
                        .height(RaddTokens.Component.HotTabUnderlineHeight)
                        .background(
                            if (series == isSeries) MaterialTheme.colorScheme.onSurface
                            else Color.Transparent,
                        ),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        onSeeAllTrending?.let { SeeAllButton(onClick = it, tag = SeeAllTrendingTag) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchDiscoveryContent(
    state: SearchUiState,
    onRunQuery: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onPostClick: (Post) -> Unit,
    onClearRecents: () -> Unit = {},
    onSeeAllTrending: (() -> Unit)? = null,
    onSeeAllRecommended: (() -> Unit)? = null,
    onSelectGenre: (GenreFilter) -> Unit = {},
    onSurpriseMe: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // MovieBox lane (24 Dec 2026): discovery is one lazy 3-column
    // poster grid — recents, continue watching and the hot list ride
    // as full-width rows inside it, "For you" is real grid cells.
    // No hand-chunked rows, no nested scroll column.
    var hotSeriesTab by remember { mutableStateOf(false) }
    // One title, one place on discovery: Continue Watching wins,
    // the hot list and For you drop its twins (trending/recommended
    // already dedupe against each other in the ViewModel).
    val continueTiles = state.visibleContinueWatching.take(3)
    val trending = state.visibleTrending.filterNot { discoveryDuplicatesContinue(it, continueTiles) }
    val recommended = state.visibleRecommended.filterNot { discoveryDuplicatesContinue(it, continueTiles) }
    if (state.discoveryLoading && state.visibleContinueWatching.isEmpty() && state.visibleTrending.isEmpty() && state.visibleRecents.isEmpty() && state.visibleRecommended.isEmpty()) {
        SearchDiscoverySkeleton(modifier)
        return
    }
    LazyVerticalGrid(
        columns = CatalogGridColumns,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp), // token-exempt: suggestions clear bottom nav
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md), // owner reject 23:47: 12dp grid rhythm, was 16 website
    ) {
        if (onSurpriseMe != null && (trending.isNotEmpty() || recommended.isNotEmpty())) {
            item(key = "surprise", span = { GridItemSpan(maxLineSpan) }) {
                SurpriseMeButton(
                    onClick = onSurpriseMe,
                    modifier = Modifier.padding(top = RaddTokens.Space.Xs),
                )
            }
        }
        // Recent searches lead discovery — the viewer's own submitted
        // searches are the fastest way back, clean rows, one tap each.
        if (state.visibleRecents.isNotEmpty()) {
            item(key = "recents", span = { GridItemSpan(maxLineSpan) }) {
                RecentsList(
                    recents = state.visibleRecents,
                    onRunRecent = onRunQuery,
                    onRemoveRecent = onRemoveRecent,
                    onClearRecents = onClearRecents,
                )
            }
        }
        if (state.visibleContinueWatching.isNotEmpty()) {
            item(key = "continueWatching", span = { GridItemSpan(maxLineSpan) }) {
                SearchContinueWatchingSection(
                    tiles = state.visibleContinueWatching,
                    onPostClick = onPostClick,
                )
            }
        }
        if (trending.isNotEmpty()) {
            // Lane3 simplify: flame + "Everyone is searching" heads
            // the ONE ranked hot list. The title chips that repeated
            // the same five titles above their own rows are gone.
            // Hot-list tabs Movie | Series (selected white bold +
            // short underline) over ranked rows. Short/Sports/Music
            // tabs are not copied: Radd has no such catalog, a dead
            // tab would lie.
            item(key = "everyoneSearching", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "\uD83D\uDD25 Everyone is searching",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = RaddTokens.Space.Sm),
                )
            }
            item(key = "trendingHeader", span = { GridItemSpan(maxLineSpan) }) {
                HotListTabs(
                    series = hotSeriesTab,
                    onSelect = { hotSeriesTab = it },
                    onSeeAllTrending = onSeeAllTrending,
                )
            }
            gridItems(
                hotListPosts(trending, hotSeriesTab),
                key = { "hot-${it.listKey}" },
                span = { GridItemSpan(maxLineSpan) },
            ) { post ->
                HotSearchRow(
                    rank = hotListPosts(trending, hotSeriesTab).indexOf(post) + 1,
                    post = post,
                    onClick = { onPostClick(post) },
                )
            }
        }
        if (recommended.isNotEmpty()) {
            item(key = "forYouHeader", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(
                    title = "For you",
                    modifier = Modifier.padding(top = RaddTokens.Space.Sm),
                    action = onSeeAllRecommended?.let { seeAll ->
                        { SeeAllButton(onClick = seeAll, tag = SeeAllRecommendedTag) }
                    },
                    titleStyle = MaterialTheme.typography.titleSmall.copy(fontSize = brandSp(14), lineHeight = brandSp(20), fontWeight = FontWeight.Bold), // tab scale 14
                )
            }
            gridItems(recommended, key = { it.listKey }) { post ->
                PosterCard(
                    post = post,
                    onClick = { onPostClick(post) },
                    titleMaxLines = 2,
                    showLanguageBadge = true,
                    gridStyle = true,
                )
            }
        }
        if (state.visibleContinueWatching.isEmpty() && trending.isEmpty() && state.visibleRecents.isEmpty() && recommended.isEmpty()) {
            item(key = "emptyDiscovery", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(RaddTokens.Component.EmptyStateTopGap))
                    Text(
                        text = "Search titles, people or genres",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(RaddTokens.Space.Lg))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                    ) {
                        quickGenreFilters(state.kidsMode).distinctBy { it.label.trim().lowercase() }.forEach { genre ->
                            RaddChip(
                                colors = raddFilterChipColors(),
                                selected = false,
                                onClick = { onSelectGenre(genre) },
                                label = { Text(genre.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * P1-12 (Nov 2026): Continue Watching leads the discovery page — the same
 * resumable titles Home's rail shows, in the same order, capped at the
 * same three rows. A tap opens the title; there is no remove × here —
 * removal (with Undo) lives on Home's rail, and this section is a way back
 * into a title, not a second ledger.
 */
@Composable
internal fun SearchContinueWatchingSection(
    tiles: List<ResumeTile>,
    onPostClick: (Post) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SectionHeader(
            title = "Continue watching",
            modifier = Modifier.padding(top = RaddTokens.Space.Lg),
            titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        tiles.take(3).forEach { tile ->
            SearchContinueWatchingRow(
                tile = tile,
                onClick = { onPostClick(tile.post) },
            )
            Spacer(Modifier.height(RaddTokens.Space.Sm))
        }
    }
}

/**
 * P1-12: one Continue Watching row — Home's row without the remove ×:
 * thumb, title, rating, resume label, jade progress bar. A row the app
 * cannot route to a work never reaches here ([ResumeTile.of] drops it),
 * so the tap always has somewhere to go.
 */
@Composable
internal fun SearchContinueWatchingRow(
    tile: ResumeTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(RaddTokens.Space.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumbModifier = Modifier
            .width(CardGeometry.CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP.dp)
            .aspectRatio(CardGeometry.POSTER_ASPECT)
            .clip(RaddTokens.Shape.Poster) // Lane9 tier rule: 72dp poster, 16dp radius
        // b3718: candidate chain (poster -> backdrop), not poster-only —
        // a dead poster stranded this thumb on the placeholder while
        // the work's backdrop was already on the row.
        val thumbCandidates = com.raddstream.app.ui.components.posterCandidateUrls(tile.post)
        var thumbIndex by remember(tile.post.id, tile.post.workId, thumbCandidates) {
            mutableIntStateOf(0)
        }
        val thumbUrl = thumbCandidates.getOrNull(thumbIndex)
        if (thumbUrl != null) {
            CatalogImage(
                url = thumbUrl,
                contentDescription = "Search", // the title beside it says which title this is
                fallbackLabel = tile.post.displayTitle,
                slotAspect = CardGeometry.POSTER_ASPECT,
                fitWideArt = true,
                modifier = thumbModifier,
                maxAutoRetries = if (thumbIndex < thumbCandidates.lastIndex) 1
                    else com.raddstream.app.ui.components.MAX_IMAGE_AUTO_RETRIES,
                delayedRetryEnabled = thumbIndex >= thumbCandidates.lastIndex,
                loadingDeadlineMs = if (thumbIndex < thumbCandidates.lastIndex) 4_000
                    else com.raddstream.app.ui.components.IMAGE_LOADING_DEADLINE_MS,
                onLoadFailed = { if (thumbIndex < thumbCandidates.lastIndex) thumbIndex++ },
            )
        } else {
            // No art: the shared placeholder, never a lone initial.
            ImageFallbackCard(label = tile.post.displayTitle, modifier = thumbModifier)
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = RaddTokens.Space.Md),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
        ) {
            Text(
                text = tile.post.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // E2 Ratings (Nov 2026): the rating rides one small line under
            // the title — and only when the row actually carries one.
            tile.post.displayRatingOrNull?.let { rating ->
                Text(
                    text = "★ $rating",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            tile.resumeLabel?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            tile.progressFraction?.let { fraction ->
                LinearProgressIndicator(
                    drawStopIndicator = {},
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RaddTokens.ProgressBar.Standard)
                        .clip(RaddTokens.Shape.Pill) // resume percent line, round ends
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                fraction,
                                0f..1f,
                            )
                            contentDescription = tile.resumeLabel
                                ?: "Continue watching progress"
                        },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
            }
        }
    }
}

/**
 * Search review (Nov 2026): "See all" on a discovery section header —
 * muted text + chevron, the Stitch redesign's treatment. A TextButton
 * with the 48dp touch floor; the tap expands the section in Browse.
 */
@Composable
private fun SeeAllButton(onClick: () -> Unit, tag: String) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag).heightIn(min = 48.dp),
        contentPadding = PaddingValues(start = RaddTokens.Space.Sm, end = 0.dp, top = 0.dp, bottom = 0.dp),
    ) {
        Text(
            text = "See all",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            // S8 (round 2): the house chevron glyph, not the Material default ChevronRight icon.
            painterResource(R.drawable.ic_action_chevron_right),
            contentDescription = "Chevron right",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(RaddTokens.Icon.Md),
        )
    }
}

/**
 * Feel-instant S6: the results groups, derived from the PagingData's loaded
 * snapshot. The ViewModel no longer owns the list, so the grouping lives
 * here, next to the snapshot: the year range filters the loaded rows, then
 * [groupSearchResults] files them into type rails — the same two steps the
 * old `recompute()` ran over the accumulated rows. Moving the range
 * re-groups what is on screen without a refetch, exactly as before.
 *
 * The last loaded rows stay on screen while a fresh search refreshes
 * (S3a): a new PagingData starts empty, and without the hold the previous
 * results would vanish into the full skeleton on every keystroke and
 * filter tap. The hold releases the moment the refresh lands — with rows,
 * or with none (then the empty state shows, not the stale list).
 */
@Composable
private fun rememberSearchGroups(
    pagingItems: LazyPagingItems<Post>,
    state: SearchUiState,
): List<TypeGroup> {
    val snapshotItems = pagingItems.itemSnapshotList.items.filterNotNull()
    // Revyl 3424: hold only for the SAME query+filters+sort. A new
    // keystroke must not keep the previous query's posters on screen
    // (stale Dhurandhar under Wednesday); empty lets local/skeleton paint.
    // 3669 Kids leak: kidsMode is part of the hold identity — a
    // Ramparts search held from adult mode must never paint in Kids
    // while the filtered pager refreshes (same query/filters/sort).
    val holdKey = listOf(state.query, state.filters, state.sort, state.kidsMode)
    var lastLoaded by remember { mutableStateOf<List<Post>>(emptyList()) }
    var lastLoadedKey by remember { mutableStateOf<List<Any>?>(null) }
    val isRefreshing = pagingItems.loadState.refresh is LoadState.Loading
    // Batch4: never relabel a stale snapshot with the new query key.
    if (snapshotItems.isNotEmpty() && !isRefreshing) {
        lastLoaded = snapshotItems
        lastLoadedKey = holdKey
    }
    val displayItems = when {
        snapshotItems.isNotEmpty() && (!isRefreshing || lastLoadedKey == holdKey) -> snapshotItems
        isRefreshing && lastLoadedKey == holdKey -> lastLoaded
        else -> emptyList()
    }
    // Belt to the hold-key braces: in Kids Mode paint only vetted
    // rows, whatever snapshot the pager is still holding.
    val vetted = if (state.kidsMode) {
        displayItems.filter { com.raddstream.app.viewmodel.KidsLock.isKidAppropriate(it) }
    } else {
        displayItems
    }
    // state.query is a key: groupSearchResults ranks exact matches by
    // it, so the same rows under a new query must regroup, not reuse
    // the previous query's exact-first order.
    // Panel feature_show_language_cards (missing = ON): OFF
    // collapses language posters to one card per title/season,
    // keeping the region/explicit-language card.
    val languageCards = com.raddstream.app.ui.theme.LocalAppDesign.current
        .featureShown("language_cards")
    val cardAudioPreference =
        com.raddstream.app.ui.components.LocalCardAudioPreference.current
    val preferredCardLanguages = remember(cardAudioPreference) {
        com.raddstream.app.network.models.WireText.orderedCardAudioLanguages(
            regionId = cardAudioPreference.regionId,
            explicitAudioLanguage = cardAudioPreference.explicitAudioLanguage,
        )
    }
    return remember(
        vetted, state.sort, state.filters, state.query,
        languageCards, preferredCardLanguages,
    ) {
        groupSearchResults(
            filterByYearRange(filterSearchFilters(vetted, state.filters), state.filters),
            state.sort, state.query,
            languageCards = languageCards,
            preferredCardLanguages = preferredCardLanguages,
        )
    }
}

/**
 * APP-07 (Phase 4): the no-results state is a way forward, not a dead end.
 * A completed search that finds nothing offers, in order: a spelling tip
 * plus the server's did-you-mean as a real action (painted primary, so it
 * reads as a tap, not a label — the results list's plain-text did-you-mean
 * is audit Search #4 and stays as it is); a fresh start ("Search another
 * title") and, when filters are on, "Clear filters"; and the catalog itself
 * — the "Trending now" rail the viewer already knows from discovery, or a
 * "Browse trending" button when the discovery load came back empty (Browse
 * is a fresh load, so it still works). The message names the active filters
 * (audit Search #6) instead of "with the current filters".
 *
 * Deliberately absent: "Request this title". There is no reachable request
 * flow to wire it to — the app has no request API method, screen, or
 * navigation for one, and the server route (`POST .../coins/request-movie`,
 * `accounts_api.py`) costs 300 coins and answers coins-off with no request
 * queued, while coins were removed from the app 2026-11-17. A button with
 * nowhere to go would be a second dead end. Wiring a request action needs
 * an owner decision first: a coin-free request route server-side plus an
 * app flow for it (DB-02 baseline note: 0 movie requests recorded).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchNoResultsContent(
    state: SearchUiState,
    onQueryChanged: (String) -> Unit,
    onResetFilters: () -> Unit,
    onRunSuggestion: (String) -> Unit,
    onPostClick: (Post) -> Unit,
    onSeeAllTrending: () -> Unit = {},
    // 2027 Search fix: a miss is not a dead end — Surprise me offers a
    // random pick from the discovery pool, so a viewer who mistyped still
    // lands on a title in one tap. Null hides it (callers without a pool).
    onSurpriseMe: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // Design direction (Nov 2026): one poster-card size on this screen —
    // the no-results rail shares [searchPosterCardWidthDp] with the
    // discovery rail and the 3-up grids.
    val cardWidthDp = searchPosterCardWidthDp(LocalConfiguration.current.screenWidthDp)
    val filterNames = activeFilterSummary(state.filters)
    Column(
        // SE-5 (round 2): the no-results root is a polite live region — a
        // TalkBack viewer hears "No matches" + the explanation when the
        // search lands empty, without the focus being stolen.
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .testTag(NoResultsTag)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(RaddTokens.Component.EmptyStateTopGap))
        // APP-07 (round 2): the no-results state is illustrated, not a bare
        // icon — the H6 pattern: a 120dp jade-ringed circle holding a 64dp
        // house search mark. The same art as the discovery empty state,
        // so the two empty states read as one family.
        Box(
            modifier = Modifier
                .size(RaddTokens.Component.EmptyRingOuter)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(RaddTokens.Component.EmptyRingInner)
                    .clip(CircleShape)
                    .border(
                        width = RaddTokens.Border.Selected,
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_tab_search),
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp), // token-exempt: no-matches ring art, fixed illustration geometry
                )
            }
        }
        Spacer(Modifier.height(RaddTokens.Space.Lg))
        Text(
            text = "No matches",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(RaddTokens.Space.Xxs))
        Text(
            text = when {
                state.query.isNotBlank() && filterNames.isNotEmpty() ->
                    "No match for \"${state.query}\" with ${filterNames.joinToString(" · ")}."
                state.query.isNotBlank() -> "No match for \"${state.query}\"."
                filterNames.isNotEmpty() ->
                    "No match for ${filterNames.joinToString(" · ")}."
                else -> "No match for these filters."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.query.isNotBlank()) {
            Spacer(Modifier.height(RaddTokens.Space.Xxs))
            Text(
                text = "Try fewer words.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.didYouMean?.let { suggestion ->
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            TextButton(
                onClick = { onRunSuggestion(suggestion) },
                modifier = Modifier.heightIn(min = 48.dp).testTag(NoResultsDidYouMeanTag),
            ) {
                Text(
                    text = "Did you mean $suggestion?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(RaddTokens.Space.Lg))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            OutlinedButton(
                onClick = { onQueryChanged("") },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Search another title", style = MaterialTheme.typography.labelMedium)
            }
            if (state.hasActiveFilters) {
                OutlinedButton(
                    onClick = onResetFilters,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Clear filters", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        // 2027 Search fix: a miss is not a dead end — Surprise me offers
        // a random pick from the discovery pool, so a viewer who mistyped
        // still lands on a title in one tap.
        if (onSurpriseMe != null) {
            Spacer(Modifier.height(RaddTokens.Space.Lg))
            SurpriseMeButton(onClick = onSurpriseMe)
        }
        if (state.visibleTrending.isNotEmpty()) {
            SectionHeader(
                title = "Trending now",
                modifier = Modifier.padding(top = RaddTokens.Space.Xl),
                action = { SeeAllButton(onClick = onSeeAllTrending, tag = SeeAllTrendingTag) },
                titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            MediaRail(items = state.visibleTrending, key = { it.listKey }, contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg), itemWidthDp = cardWidthDp, edgeFade = true) { post ->
                PosterCard(post = post, onClick = { onPostClick(post) }, showLanguageBadge = true)
            }
        } else {
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            OutlinedButton(
                onClick = onSeeAllTrending,
                modifier = Modifier.heightIn(min = 48.dp).testTag(NoResultsBrowseTrendingTag),
            ) {
                Text("Browse trending", style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.height(RaddTokens.Space.Xl))
    }
}

/** Test tags for the no-results state (APP-07). */
internal const val NoResultsTag = "searchNoResults"
internal const val NoResultsDidYouMeanTag = "searchNoResultsDidYouMean"
internal const val NoResultsBrowseTrendingTag = "searchNoResultsBrowseTrending"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchContent(
    state: SearchUiState,
    pagingItems: LazyPagingItems<Post>,
    groups: List<TypeGroup>,
    onRunQuery: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit = {},
    onResetFilters: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onClearQuery: () -> Unit = { onQueryChanged("") },
    onShowCloseMatches: () -> Unit,
    onShowExactOnly: () -> Unit,
    onRunSuggestion: (String) -> Unit,
    // SR-1: a local row opens its title — the default re-runs the search
    // for it, which is what every test caller that never passes this gets.
    onOpenLocalResult: (LocalSearchResult) -> Unit = { onRunSuggestion(it.title) },
    onPostClick: (Post) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenLiveTv: () -> Unit = {},
    liveChannels: List<LiveTvChannel> = emptyList(),
    onPlayLiveChannel: (streamId: String, title: String) -> Unit = { _, _ -> },
    onSeeAllTrending: () -> Unit = {},
    onSeeAllRecommended: () -> Unit = {},
    // Empty-discovery genre chips apply a genre at once (discovery only;
    // results scoping lives in the one filter bar + sheet).
    onSelectGenre: (GenreFilter) -> Unit = {},
    // MM top-10 #7: Surprise me — passed through to the discovery page.
    onSurpriseMe: (() -> Unit)? = null,
    // Round 6 motion infra: the shared-transition scopes the NavHost
    // passes in (via SearchScreen). Null outside navigation (Paparazzi
    // previews, tests) — the poster shared element no-ops then.
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    // Session 121 (P-12): scrolling the results dismisses the keyboard — the open
    // keyboard covering the top row was the other half of the complaint (the first
    // half was submit, handled at the field). Hoisted here so the list state is
    // remembered unconditionally, not inside the branch that renders the list.
    val gridState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    // Revyl 3413: leaving Search dismisses the keyboard AND clears the
    // field's focus. Opening a title used to do neither, so the field
    // kept focus under Detail and the IME (or its white inset bar)
    // came back over the bottom nav on return — Home taps landed on
    // the keyboard window and navigation looked dead, while taps
    // above the bar still worked. Every exit from this content —
    // a title, a See-all, Surprise me, Open Settings — goes through
    // these wrappers; staying on Search (chips, suggestions, recents)
    // deliberately does not, so typing is never interrupted.
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        // force: plain clearFocus() leaves a captured focus (text
        // field + IME) in place — CI 48734989644 proved the field
        // stayed focused after the tap that opened a title.
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val openPost: (Post) -> Unit = { post ->
        dismissKeyboard()
        onPostClick(post)
    }
    val openSettings: () -> Unit = {
        dismissKeyboard()
        onOpenSettings()
    }
    val seeAllTrending: () -> Unit = {
        dismissKeyboard()
        onSeeAllTrending()
    }
    val seeAllRecommended: () -> Unit = {
        dismissKeyboard()
        onSeeAllRecommended()
    }
    val surpriseMe: (() -> Unit)? = onSurpriseMe?.let { surprise ->
        {
            dismissKeyboard()
            surprise()
        }
    }
    LaunchedEffect(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) {
        if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
            focusManager.clearFocus()
        }
    }
    // Feel-instant S6: the list states come from the PagingData's loadState
    // now, not a ViewModel list. The "Load more" / "Show all" footer is
    // gone — the list pages itself as the viewer scrolls, and the tail of
    // the list is a delayed spinner while the next page loads (B-42), with
    // an inline retry when a page fails.
    val refreshState = pagingItems.loadState.refresh
    val appendState = pagingItems.loadState.append
    val isRefreshing = refreshState is LoadState.Loading
    // APK4684: the first-page skeleton never hangs ~25 s. After
    // SEARCH_SKELETON_TIMEOUT_MS with no rows and no local answer
    // it swaps to a plain slow state with Retry; the load keeps
    // running and real results replace it on arrival. Keyed on
    // the query so a new search gets its own full window.
    var skeletonTimedOut by remember(state.query) { mutableStateOf(false) }
    LaunchedEffect(state.query, isRefreshing) {
        if (!isRefreshing) {
            skeletonTimedOut = false
            return@LaunchedEffect
        }
        delay(SEARCH_SKELETON_TIMEOUT_MS)
        skeletonTimedOut = searchSkeletonTimedOut(SEARCH_SKELETON_TIMEOUT_MS)
    }
    // B-42 (P2-11): the append spinner is the same delay-then-minimum state
    // machine as every other spinner ([rememberDelayedVisible]): it mounts
    // only once the next page has been out ~200 ms, and once shown stays up
    // at least 300 ms, so a page that lands just after the delay does not
    // flash it on and off in the same beat. Hoisted out of the grid
    // footer — the footer item is unmounted the moment the page lands, so
    // it could never honour the minimum itself; the state lives here and
    // the footer only renders while it says so.
    val showAppendSpinner = rememberDelayedVisible(
        appendState is LoadState.Loading,
        delayMs = SEARCH_APPEND_SPINNER_DELAY_MS,
        minVisibleMs = SEARCH_APPEND_SPINNER_MIN_VISIBLE_MS,
    )
    // Round 6 (motion): the stagger key — the first result's id. It changes
    // when a new query lands with different results (re-staggering every
    // row) and stays put on appends and while typing (settled rows stay
    // settled). See SearchStaggeredFade.
    val staggerKey = groups.firstOrNull()?.items?.firstOrNull()?.id
    // P2-12 (audit B-43): the result rows' entered set — the My List
    // pattern (MyListScreen, round 6 §4), copied exactly: the set lives
    // here, above the grid, keyed on the stagger key like My List's
    // filter key, so a new query resets it (every row re-staggers) while
    // appends, typing and scroll-back leave settled rows settled.
    var enteredResultRowIds by remember(staggerKey) { mutableStateOf(setOf<String>()) }
    when {
        !state.hasSearchIntent -> {
            SearchDiscoveryContent(
                state = state,
                onRunQuery = onRunQuery,
                onRemoveRecent = onRemoveRecent,
                onClearRecents = onClearRecents,
                onPostClick = openPost,
                // SR-4: K-pop is a query preset, not a content_type the
                // Browse route can carry — a "See all" here would open the
                // whole trending catalog, not K-pop. The section keeps its
                // rows and loses only the action that would lie about its
                // scope. Every other type passes its own See-all through.
                onSeeAllTrending = seeAllTrending.takeIf { state.filters.type != "kpop" },
                onSeeAllRecommended = seeAllRecommended.takeIf { state.filters.type != "kpop" },
                onSelectGenre = onSelectGenre,
                onSurpriseMe = surpriseMe,
            )
        }
        isRefreshing && groups.isEmpty() && !state.hasLocalResults && skeletonTimedOut -> ErrorState(
            title = "Still searching",
            message = "This is taking longer than usual. Check connection, or try again.",
            onRetry = { pagingItems.refresh() },
            secondaryLabel = "Open Settings",
            onSecondary = openSettings,
        )
        isRefreshing && groups.isEmpty() && !state.hasLocalResults -> SearchResultsSkeleton(
            // The results arrive as a summary line, a group header and a
            // 2-wide grid — the bare grid skeleton let the summary and the
            // header appear out of nowhere and push every row down.
            // Feel-instant S3a/S3c: when the device already knows titles
            // for this query, those rows are the loading state — a skeleton
            // over them would hide the instant answer.
        )
        refreshState is LoadState.Error && groups.isEmpty() && !state.hasLocalResults -> ErrorState(
            title = "Couldn't search",
            message = friendlyNetworkError(refreshState.error, "Search failed. Check connection."),
            onRetry = { pagingItems.retry() },
            // Audit Search #3: the message sends the viewer to Settings —
            // the screen offers the door, not just the direction.
            secondaryLabel = "Open Settings",
            onSecondary = openSettings,
        )
        // Feel-instant S3a/S3c: the instant local answer — titles this
        // device already knows, painted while the server search is still
        // out (or after it failed: a dead connection still answers from
        // the device). SR-1: a tap opens the title on Detail; the index
        // carries no id, so the ViewModel resolves it through the server
        // search first.
        // Proven-only: local rows are a preview while the server search
        // is out (or the offline answer when it failed) — once it lands
        // with zero rows the title is not proven/playable, so the honest
        // "No matches" state owns the screen, not a stale index row.
        state.hasLocalResults && groups.isEmpty() &&
            (isRefreshing || !state.hasSearched || refreshState is LoadState.Error) -> LocalSearchResults(
            results = state.visibleLocalResults,
            onResultClick = onOpenLocalResult,
        )
        // Audit #36: "No matches" only after a completed search returns zero
        // rows — never while a search is still in flight (the skeleton owns
        // that window), and never before the first search.
        // Flow-never-stop: client filters emptied the loaded rows but
        // more pages may match — keep paging, never false
        // "No matches" before end of pagination. Only when rows are
        // actually loaded, though: zero rows after a completed search
        // is a true empty answer, and there is no last row to touch to
        // trigger an append, so a skeleton there strands forever and
        // hides No matches / did-you-mean / trending (1cb4bd7: 4
        // SearchNoResults tests + 3 search goldens red). Append
        // Loading counts too — the next page is already out, so the
        // empty groups are not yet a verdict.
        groups.isEmpty() && state.hasSearched && !isRefreshing &&
            pagingItems.itemCount > 0 &&
            (appendState is LoadState.Loading ||
                (appendState is LoadState.NotLoading &&
                    !appendState.endOfPaginationReached)) -> {
            LaunchedEffect(pagingItems.itemCount) {
                runCatching { pagingItems[pagingItems.itemCount - 1] }
            }
            SearchResultsSkeleton()
        }
        groups.isEmpty() && state.hasSearched && !isRefreshing -> Column {
            if (!state.kidsMode && isLiveTvSearchQuery(state.query)) {
                LiveTvSearchEntry(onClick = { dismissKeyboard(); onOpenLiveTv() })
            }
            if (!state.kidsMode) {
                liveChannelMatches(state.query, liveChannels).forEach { channel ->
                    LiveChannelSearchRow(channel) { dismissKeyboard(); onPlayLiveChannel(channel.streamId, channel.name) }
                }
            }
            SearchNoResultsContent(
            state = state,
            onQueryChanged = { onClearQuery() },
            onResetFilters = onResetFilters,
            onRunSuggestion = onRunSuggestion,
            onPostClick = openPost,
            onSeeAllTrending = seeAllTrending,
            onSurpriseMe = surpriseMe,
            )
        }
        // APK4757: typed intent in the debounce/pending window
        // (not yet refreshing, not yet searched) is loading, not
        // an empty verdict — skeleton, never a blank/empty page.
        groups.isEmpty() && !state.hasSearched && !isRefreshing &&
            state.query.isNotBlank() -> SearchResultsSkeleton()
        groups.isEmpty() && !state.hasSearched && !isRefreshing -> EmptyState(
            title = "No titles to show",
            message = "Pick a filter or search a title.",
            action = {
                OutlinedButton(onClick = onResetFilters, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Clear filters", style = MaterialTheme.typography.labelMedium)
                }
            },
        )
        state.isFuzzy && state.showExactOnly -> EmptyState(
            // Exact-only on a fuzzy page is the empty state: every row the
            // server sent is one-edit-away, so there is nothing exact to
            // list — and the way back is right here.
            title = "No exact matches",
            message = "No exact match for \"${state.query}\".",
            // S8 (round 2): the house search glyph, not the Material default Search icon.
            icon = { Icon(painterResource(R.drawable.ic_tab_search), contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(RaddTokens.Icon.Empty)) },
            action = {
                OutlinedButton(onClick = onShowCloseMatches) { Text("Show close matches", style = MaterialTheme.typography.labelMedium) }
            },
        )
        else -> {
            // MovieBox list rows (25 Dec 2026, item 14): typed
            // results are 76dp rows (poster left, title/meta/cast,
            // badge top-right, play circle right); discovery/browse
            // keep the poster grid. No ad card ever sits in results.
            // Bottom 96dp: last row clears bottom nav + keyboard.
            LazyColumn(
                state = gridState,
                modifier = Modifier.fillMaxSize().testTag(SearchResultsListTag),
                contentPadding = PaddingValues(bottom = 96.dp), // token-exempt: nav/keyboard clearance
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
            ) {
                if (!state.kidsMode && isLiveTvSearchQuery(state.query)) {
                    item(key = "liveTvEntry") {
                        LiveTvSearchEntry(onClick = { dismissKeyboard(); onOpenLiveTv() })
                    }
                }
                if (!state.kidsMode) {
                    items(liveChannelMatches(state.query, liveChannels), key = { "liveChannel_${it.streamId}" }) { channel ->
                        LiveChannelSearchRow(channel) { dismissKeyboard(); onPlayLiveChannel(channel.streamId, channel.name) }
                    }
                }
                // Filters live in the one filter bar + sheet above;
                // results start here, nothing stacked over them.
                // SR-3 (Dec 2026): the count is back — "N results", read
                // from the first page's total only ([SearchUiState.firstPageTotal]),
                // so appending pages never moves it. Hidden while a fresh
                // search is still out (the total on screen would be the old
                // search's) and before the first page lands.
                // 3831 audit: server total counts raw works; rows are
                // collapsed client-side ("15 results" over 1 row). Once
                // paging is exhausted the visible collapsed count is
                // the truth; while more pages exist keep server total.
                val exhausted = appendState is LoadState.NotLoading &&
                    appendState.endOfPaginationReached && refreshState is LoadState.NotLoading
                val visibleCount = groups.sumOf { it.items.size }
                // 3889: never flip 2->1 — while paging, server total
                // and collapsed visible count disagree; show count
                // only when settled or both already agree.
                // Small totals fit the first page, so collapsed
                // visible rows are already final: show them at once
                // (no 2->1 flip when paging settles). Large totals
                // keep the server total while paging.
                val countTotal = when {
                    exhausted && visibleCount > 0 -> visibleCount
                    visibleCount > 0 && state.visibleFirstPageTotal in 1..20 &&
                        visibleCount < state.visibleFirstPageTotal -> visibleCount
                    else -> state.visibleFirstPageTotal
                }
                if (!isRefreshing && countTotal > 0) {
                    item {
                        Text(
                            text = resultCountText(
                                countTotal,
                                state.totalCapped && !(exhausted && visibleCount > 0),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = RaddTokens.Space.Xs).testTag(SearchResultCountTag),
                        )
                    }
                }
                // Feel-instant S3a: the previous results stay on screen while a
                // fresh search runs — and this one skeleton row on top is the
                // signal that they are refreshing, so the stale list below it
                // is never mistaken for the new answer.
                if (isRefreshing) {
                    item {
                        SkeletonBox(
                            Modifier.fillMaxWidth(0.55f).height(RaddTokens.Space.Step20).padding(vertical = RaddTokens.Space.Sm)
                                .testTag("searchRefreshingRow"),
                            shape = RaddTokens.Shape.Thumb,
                        )
                    }
                }

                // P1-11 (Nov 2026): one inline fuzzy banner — the single
                // recovery path for a one-edit-away answer. It replaces all
                // three old paths at once: the fuzzy notice, the
                // did-you-mean chip and the "Show exact matches only"
                // OutlinedButton (an outlined button is high visual weight
                // for a rare toggle). The exact-only action is a 48dp
                // TextButton inside the banner (SR-2). The result count
                // ("N results") sits above, read from the first page's
                // total so pagination never moves it (SR-3) — the old
                // "Showing X of Y" line is still gone: it counted the
                // loaded rows against the total and broke the moment
                // pagination appended. The banner is the page's polite
                // live region now: a TalkBack viewer hears what happened
                // when the page lands, without the focus being stolen. A
                // did-you-mean spelling with no fuzzy answer has no banner
                // — the results themselves are the answer then — and the
                // no-results state's own "Did you mean …?" action is
                // untouched.
                val suggestion = state.didYouMean?.takeIf { it.isNotBlank() && !it.equals(state.query, ignoreCase = true) }
                if (suggestion != null) {
                    item(key = "did-you-mean") {
                        TextButton(onClick = { onQueryChanged(suggestion) }) {
                            Text(text = "Did you mean $suggestion?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (state.isFuzzy) {
                    item {
                        FuzzyBanner(
                            query = state.query,
                            onShowExactOnly = onShowExactOnly,
                            modifier = Modifier.padding(bottom = RaddTokens.Space.Sm),
                        )
                    }
                }

                groups.forEachIndexed { groupIndex, group ->
                    item(key = "group-${group.typeKey}") {
                        // A4-F4: the header names the section, nothing more.
                        // The old "N titles" subtitle counted a third
                        // population (loaded works in this section) and read
                        // as a competing total next to the result count —
                        // both are gone now (P1-11 deletes the count line),
                        // so the header is the only label a section carries.
                        SectionHeader(
                            title = group.label,
                            modifier = Modifier.padding(horizontal = 0.dp),
                            titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    // One card per season stays: season cards share one
                    // id, so the season is part of the cell key or lazy
                    // keys collide — and opening Season 2 opens Season 2.
                    items(
                        group.items,
                        key = { post ->
                            group.typeKey + "-" + post.id +
                                (post.openSeasonEffective?.let { season -> "s$season" } ?: "") +
                                "-lang-" + (post.cardLanguageEffective ?: "")
                        },
                    ) { post ->
                        val cellKey = group.typeKey + "-" + post.id +
                            (post.openSeasonEffective?.let { season -> "s$season" } ?: "") +
                            "-lang-" + (post.cardLanguageEffective ?: "")
                        SearchStaggeredFade(
                            delayMillis = searchEntranceDelayMs(group.items.indexOf(post)),
                            enterId = cellKey,
                            enteredIds = enteredResultRowIds,
                            onEntered = { enteredResultRowIds = enteredResultRowIds + it },
                            staggerKey = staggerKey,
                        ) {
                            Column {
                                SearchResultListRow(
                                    post = post,
                                    onClick = { openPost(post) },
                                    modifier = Modifier.testTag(SearchResultRowTag),
                                )
                                HorizontalDivider(
                                    thickness = RaddTokens.Divider.Hairline,
                                    modifier = Modifier.padding(start = 60.dp), // token-exempt: divider starts under text, past 48dp poster + 12dp gap
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                )
                            }
                        }
                    }
                }

                // B-42 (P2-11): the next page arrives as the viewer scrolls,
                // and while it is out the tail of the list is a delayed
                // spinner, not skeleton rows — the page count is unknown, so
                // a fixed 2 rows of 2 cells lied about the layout (the
                // skeleton-vs-spinner matrix: unknown counts get a spinner).
                // A failed page used to be invisible: the retry path was
                // reachable only when every group was empty, so a search
                // that died on page 3 looked like a catalog that simply had
                // three pages. The retry is inline now.
                when (appendState) {
                    is LoadState.Loading -> {
                        if (showAppendSpinner) {
                            item(key = "search-append-spinner") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = RaddTokens.Space.Lg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(RaddTokens.Spinner.Append).testTag(SearchAppendSpinnerTag),
                                        strokeWidth = RaddTokens.Spinner.StrokeLarge,
                                    )
                                }
                            }
                        }
                    }
                    is LoadState.Error -> {
                        item {
                            InlineLoadFailure(
                                message = friendlyNetworkError(appendState.error, "Could not load more."),
                                onRetry = { pagingItems.retry() },
                            )
                        }
                    }
                    else -> {}
                }
            }
        }
    }
}

/**
 * B-42 (P2-11): the append spinner's delay-then-minimum window. The spinner
 * mounts only once the next page has been out [SEARCH_APPEND_SPINNER_DELAY_MS],
 * and once shown stays up at least [SEARCH_APPEND_SPINNER_MIN_VISIBLE_MS] — a
 * page that lands fast never flashes a spinner, and one that lands just after
 * the delay never flickers it off in the same beat.
 */
private const val SEARCH_APPEND_SPINNER_DELAY_MS = 200L
private const val SEARCH_APPEND_SPINNER_MIN_VISIBLE_MS = 300L

@Composable
private fun FilterSheetContent(
    state: SearchUiState,
    viewModel: SearchViewModel,
    onDone: () -> Unit,
    initialFacet: SearchFilterFacet? = null,
    // SE-2 (round 2): the saved-filter state the footer Save action reads.
    savedFilters: List<SavedSearchFilter> = emptyList(),
    onSaveFilter: () -> Unit = {},
    onApplySavedFilter: (SavedSearchFilter) -> Unit = {},
    onRemoveSavedFilter: (SavedSearchFilter) -> Unit = {},
) {
    FilterSheetBody(
        state = state,
        initialFacet = initialFacet,
        onSelectType = viewModel::selectType,
        onSelectIndustry = viewModel::selectIndustry,
        onSelectNetwork = viewModel::selectNetwork,
        onSelectGenre = viewModel::selectGenre,
        onSelectLanguage = viewModel::selectLanguage,
        onSelectQuality = viewModel::selectQuality,
        onSetIncludedOnly = viewModel::setIncludedOnly,
        onSelectSort = viewModel::setSort,
        onSetYearRange = viewModel::setYearRange,
        onResetFilters = viewModel::resetFilters,
        onDone = onDone,
        savedFilters = savedFilters,
        onSaveFilter = onSaveFilter,
        onApplySavedFilter = onApplySavedFilter,
        onRemoveSavedFilter = onRemoveSavedFilter,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FilterSheetBody(
    state: SearchUiState,
    // The facet chip that opened the sheet: its section scrolls
    // into view first. Null (the Filters door) opens at the top.
    initialFacet: SearchFilterFacet? = null,
    onSelectType: (String?) -> Unit,
    onSelectIndustry: (IndustryFilter) -> Unit,
    onSelectNetwork: (NetworkFilter) -> Unit = {},
    onSelectGenre: (GenreFilter) -> Unit,
    onSelectLanguage: (LanguageFilter) -> Unit,
    onSelectQuality: (QualityFilter) -> Unit,
    onSetIncludedOnly: (Boolean) -> Unit,
    onSelectSort: (SearchSort) -> Unit,
    onSetYearRange: (Int?, Int?) -> Unit,
    onResetFilters: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    // SE-2 (round 2): the saved-filter state the footer Save action reads.
    savedFilters: List<SavedSearchFilter> = emptyList(),
    onSaveFilter: () -> Unit = {},
    onApplySavedFilter: (SavedSearchFilter) -> Unit = {},
    onRemoveSavedFilter: (SavedSearchFilter) -> Unit = {},
) {
    val sheetScrollState = rememberScrollState()
    val facetOffsets = remember { mutableStateMapOf<SearchFilterFacet, Int>() }
    LaunchedEffect(initialFacet) {
        val facet = initialFacet ?: return@LaunchedEffect
        // Sections report their offset as they lay out; wait a few
        // frames for the tapped one, then scroll straight to it.
        repeat(4) {
            withFrameNanos { }
            facetOffsets[facet]?.let { offset ->
                sheetScrollState.animateScrollTo(offset)
                return@LaunchedEffect
            }
        }
    }
    // F10 (Batch B): the sheet is two parts — a scrolling list of sections
    // and a footer that never scrolls away. The old sheet scrolled the
    // Apply button off the bottom on a small phone, so the only way to
    // leave was the swipe-down the re-review called out as hard to find.
    // The footer sits under a hairline, always in reach.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = RaddTokens.Space.Step20),
    ) {
        Column(
            modifier = Modifier
                // Robo #6 (APK 571): opening the filter sheet crashed with
                // "Vertically scrollable component was measured with an
                // infinity maximum height constraints". The scrolling middle
                // is weight(1f) inside a wrap-content Column, so when the
                // sheet hands it unbounded height the scrollable is measured
                // with infinite constraints and Compose throws. The cap sits
                // above any phone screen, so it only binds on that unbounded
                // path — the bounded path (and the goldens) are untouched.
                .heightIn(max = RaddTokens.Component.FilterSheetMaxHeight)
                .weight(1f, fill = false)
                .verticalScroll(sheetScrollState)
                .padding(top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Md),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            // MovieBox lane (24 Dec 2026): saved combinations live
            // here inside the one sheet — one tap re-applies, the X
            // removes — instead of a row stacked over the results.
            if (savedFilters.isNotEmpty()) {
                FacetHeader(title = "Saved filters", icon = R.drawable.ic_action_grid)
                SavedFilterRow(
                    savedFilters = savedFilters,
                    onApply = { saved -> onApplySavedFilter(saved); onDone() },
                    onRemove = onRemoveSavedFilter,
                )
                HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), thickness = RaddTokens.Divider.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
            }
            // Type lives on the filter bar (All/Movies/Series/Anime);
            // the sheet owns the facets. Only the Complete-series
            // refinement of Series stays here.
            FilterFacetSection(SearchFilterFacet.GENRE, { facetOffsets[SearchFilterFacet.GENRE] = it }) {
                FacetChips(
                    title = "Genre",
                    // Kids: deny genres are not offered at all.
                    options = if (state.kidsMode) KidsSafeGenreFilters else GenreFilter.entries,
                    label = { it.label },
                    isSelected = { state.filters.genre == it },
                    onSelect = onSelectGenre,
                    allDescription = "All genres",
                    icon = R.drawable.ic_action_tv,
                )
            }
            FilterFacetSection(SearchFilterFacet.INDUSTRY, { facetOffsets[SearchFilterFacet.INDUSTRY] = it }) {
                FacetChips(
                    title = "Industry",
                    options = IndustryFilter.entries,
                    label = { it.label },
                    isSelected = { state.filters.industry == it },
                    onSelect = onSelectIndustry,
                    allDescription = "All industries",
                    icon = R.drawable.ic_action_film,
                )
            }
            FilterFacetSection(SearchFilterFacet.NETWORK, { facetOffsets[SearchFilterFacet.NETWORK] = it }) {
                FacetChips(
                    title = "Network",
                    options = NetworkFilter.entries,
                    label = { it.label },
                    isSelected = { state.filters.network == it },
                    onSelect = onSelectNetwork,
                    allDescription = "All networks",
                    icon = R.drawable.ic_action_tv,
                )
            }
            FilterFacetSection(SearchFilterFacet.YEAR, { facetOffsets[SearchFilterFacet.YEAR] = it }) {
                FacetHeader(title = "Year range", icon = R.drawable.ic_action_calendar)
                Text(
                    stringResource(R.string.search_filters_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Owner 24 Dec: year quick chips (real facet years first),
                // then the exact From/To fields below.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                ) {
                    val nowYear = currentCalendarYear()
                    val yearChips = listOf(
                        "All years" to (null to null),
                        "$nowYear" to (nowYear to nowYear),
                        "${nowYear - 1}" to (nowYear - 1 to nowYear - 1),
                        "${nowYear - 2}" to (nowYear - 2 to nowYear - 2),
                        "2020s" to (2020 to nowYear),
                        "2010s" to (2010 to 2019),
                        "2000s" to (2000 to 2009),
                        "Before 2000" to (null to 1999),
                    )
                    yearChips.forEach { (label, range) ->
                        val selected = state.filters.yearFrom == range.first &&
                            state.filters.yearTo == range.second &&
                            !(range.first == null && range.second == null &&
                                state.filters.yearFrom == null && state.filters.yearTo == null && label != "All years")
                        FilterChip(
                            colors = raddFilterChipColors(),
                            selected = selected,
                            onClick = { onSetYearRange(range.first, range.second) },
                            label = { Text(label, style = raddChipTextStyle()) },
                            leadingIcon = if (selected) ({ SelectedCheckIcon() }) else null,
                            modifier = Modifier.heightIn(min = RaddTokens.Component.ChipMinHeight)
                                .semantics { contentDescription = "Year $label" },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YearField(
                        label = "From",
                        value = state.filters.yearFrom?.toString() ?: "",
                        onSet = { it?.let { n -> onSetYearRange(n, state.filters.yearTo) } ?: onSetYearRange(null, state.filters.yearTo) },
                        modifier = Modifier.weight(1f),
                    )
                    YearField(
                        label = "To",
                        value = state.filters.yearTo?.toString() ?: "",
                        onSet = { it?.let { n -> onSetYearRange(state.filters.yearFrom, n) } ?: onSetYearRange(state.filters.yearFrom, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            FilterFacetSection(SearchFilterFacet.LANGUAGE, { facetOffsets[SearchFilterFacet.LANGUAGE] = it }) {
                // Audit Search #10 (Nov 2026): Language was a collapsed "All ⌄"
                // dropdown while every other section shows chips. The chips are
                // visible now, like the rest — eleven chips in a FlowRow, the
                // longest group in the sheet, but the sheet scrolls and the fold
                // hid the section whose value the viewer picks most.
                FacetChips(
                    title = "Language",
                    options = LanguageFilter.entries.filter { it != LanguageFilter.DUAL }, // Owner 15:33: Dual confuses, direct language chips only; enum kept for saved-filter compat
                    // F23 (Batch B): the chip paints both scripts —
                    // "Hindi · हिन्दी" — so the language is findable by
                    // a reader of either. The stored value stays the
                    // English name; only the paint carries both.
                    label = { displayLanguageName(it.label) },
                    isSelected = { state.filters.language == it },
                    onSelect = onSelectLanguage,
                    allDescription = "All languages",
                    icon = R.drawable.ic_action_globe,
                )
            }
            // Audit Search #9: "Complete series" is a type value
            // (content_type complete_season), not a boolean — but it sat
            // as a lone wrapped row inside the Type chip grid. It is a
            // switch now, refining Series: on selects complete_season,
            // off returns to plain Series. The Switch itself carries the
            // toggle (Settings' SwitchRow pattern: the painted labels are
            // paint-only, the control announces label + state).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Complete series only",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                Switch(
                    checked = state.filters.type == "complete_season",
                    onCheckedChange = { checked ->
                        onSelectType(if (checked) "complete_season" else "series")
                    },
                    // P2-elementhunt: the M3 Expressive thumb — a check in the
                    // thumb when on, matching the other 5 switches.
                    thumbContent = if (state.filters.type == "complete_season") {
                        {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_check),
                                contentDescription = "Check",
                                modifier = Modifier.size(RaddTokens.Icon.Sm),
                            )
                        }
                    } else null,
                    modifier = Modifier.semantics { contentDescription = "Complete series only" },
                )
            }
            HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), thickness = RaddTokens.Divider.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
            FacetChips(
                title = "Quality",
                options = QualityFilter.entries,
                label = { it.label },
                isSelected = { state.filters.quality == it },
                onSelect = onSelectQuality,
                allDescription = "All qualities",
                icon = R.drawable.ic_action_award,
            )
            if (!state.isVip) {
                FacetHeader(title = "Plan", icon = R.drawable.ic_action_credit_card)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
                ) {
                    FilterChip(
                        colors = raddFilterChipColors(),
                        selected = state.filters.includedOnly,
                        onClick = { onSetIncludedOnly(!state.filters.includedOnly) },
                        // Video-audit #38: labelMedium, like every other chip.
                        label = { Text("Included in my plan", style = raddChipTextStyle()) },
                        // P2-chip2027: the selected check, as on every
                        // other selected filter chip.
                        leadingIcon = if (state.filters.includedOnly) ({ SelectedCheckIcon() }) else null,
                        // Audit #54: a FilterChip is 32 dp tall — the floor was 48 dp, so the
                        // chip itself carried it. Video-audit #38: 36 dp now.
                        modifier = Modifier.heightIn(min = RaddTokens.Component.ChipMinHeight),
                    )
                }
                HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), thickness = RaddTokens.Divider.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
            }

            FacetHeader(title = "Sort results", icon = R.drawable.ic_action_sort)
            SearchSort.entries.forEach { sort ->
                SortOptionRow(
                    sort = sort,
                    selected = state.sort == sort,
                    onSelect = onSelectSort,
                )
            }
            HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), thickness = RaddTokens.Divider.Hairline, color = MaterialTheme.colorScheme.outlineVariant)

            Spacer(Modifier.height(RaddTokens.Space.Sm))
        }
        HorizontalDivider(thickness = RaddTokens.Divider.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
        // SE-2 (round 2): "Save this filter" — keeps the current combination
        // as a one-tap saved filter at the top of this sheet. Disabled while nothing is
        // active (there is nothing to keep) and at the cap of 8 saved.
        // Video audit issue 37 (Nov 2026): a greyed button with no reason
        // reads as broken — the line under it always says why it is off,
        // in plain words, so the viewer knows what to do next.
        // One footer row (golden flaw: the stacked Save row pushed
        // the scroll viewport up and cut Language chips mid-row).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Md),
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onResetFilters,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Reset", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            OutlinedButton(
                onClick = onSaveFilter,
                enabled = state.hasActiveFilters && savedFilters.size < MaxSavedFilters,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text("Save this filter", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Button(
                shape = RaddTokens.Shape.Pill,
                onClick = onDone,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Apply", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        val saveDisabledReason = when {
            !state.hasActiveFilters -> stringResource(R.string.search_save_filter_hint_none)
            savedFilters.size >= MaxSavedFilters -> stringResource(R.string.search_save_filter_hint_cap)
            else -> null
        }
        saveDisabledReason?.let { reason ->
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = RaddTokens.Space.Md),
            )
        }
    }
}

/**
 * One sort option: the row, its radio and its label read as a single option.
 * The spoken name is the label only — "Sort by Newest" — and the row carries
 * its selected state itself, which is what a screen reader announces as
 * selected or not selected. Robo run 3 embedded the state in the description
 * ("Sort by Newest, selected"); Robo run 4 flagged that as an item-type
 * label, because a description must not carry state words. The RadioButton's
 * own `selected` does not merge into the row (proven by the run-4 test), so
 * the row sets `selected` explicitly — the RadioButton is paint-only. Internal
 * so the a11y test can pin the spoken name and the selected state directly.
 */
@Composable
internal fun SortOptionRow(
    sort: SearchSort,
    selected: Boolean,
    onSelect: (SearchSort) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onSelect(sort) }
            .semantics(mergeDescendants = true) {
                contentDescription = "Sort by ${sort.label}"
                // The RadioButton's own `selected` state does not merge into
                // this row (proven by the run-4 test: the merged node carried
                // the description and the text but no Selected property), so
                // the row — which is the option, and whose tap is the control
                // — carries its selected state itself. That is what a screen
                // reader announces as selected / not selected. `this.selected`
                // is the semantics property; the bare `selected` on the right
                // is the row's parameter — the two share a name, so the
                // receiver must be named or the compiler reads it as
                // reassigning the parameter.
                this.selected = selected
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(RaddTokens.Space.Sm))
        Text(sort.label)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FacetChips(
    title: String,
    options: List<T>,
    label: (T) -> String,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    // CL-3: the spoken name for the "All" option in this group, so four rows
    // of "All" do not all announce identically. The visible label stays "All".
    // Robo run 3: the same label repeats across groups too — "Anime" under
    // Type and under Industry announced identically — so every chip carries
    // its group in its spoken name ("Type: Anime" vs "Industry: Anime").
    allDescription: String,
    // F10 (Batch B): the section's icon, painted beside the title so the
    // groups read apart at a glance instead of five bare headings in a
    // row. S8 (round 2): a house drawable resource, not a Material
    // default vector — the sheet is part of the icon system now.
    @DrawableRes icon: Int? = null,
) {
    FacetHeader(title = title, icon = icon)
    // F10 (Batch B): 8dp gaps read as five separate rows of buttons; 6dp
    // reads as one group. The 36dp chip floor stays (video-audit #38) —
    // density is the gaps, never the targets.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        options.forEach { option ->
            FilterChip(
                colors = raddFilterChipColors(),
                selected = isSelected(option),
                onClick = { onSelect(option) },
                // Video-audit #38: labelMedium, like every other chip.
                label = { Text(label(option), style = raddChipTextStyle()) },
                // P2-chip2027: the selected check — the M3 Expressive
                // mark, the same one RaddChip shows.
                leadingIcon = if (isSelected(option)) ({ SelectedCheckIcon() }) else null,
                // Audit #54: a FilterChip is 32 dp tall — the floor was 48 dp, so the
                // chip itself carried it. Video-audit #38: 36 dp now.
                modifier = if (label(option) == "All") {
                    Modifier.heightIn(min = RaddTokens.Component.ChipMinHeight).semantics { contentDescription = allDescription }
                } else {
                    Modifier.heightIn(min = RaddTokens.Component.ChipMinHeight).semantics { contentDescription = "$title: ${label(option)}" }
                },
            )
        }
    }
    // F10 (Batch B): a hairline under each group, so the sheet reads as
    // sections instead of one long run of chips.
    HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), thickness = RaddTokens.Divider.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * One filter-sheet section that reports where it sits in the
 * scrolling column, so a facet chip can open the sheet at its own
 * section ([FilterSheetBody] scrolls to the reported offset).
 * Spacing matches the sheet column, so the sheet looks unchanged.
 */
@Composable
private fun FilterFacetSection(
    facet: SearchFilterFacet,
    onPositioned: (Int) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("$FilterFacetSectionTagPrefix${facet.name.lowercase()}")
            .onGloballyPositioned { onPositioned(it.positionInParent().y.toInt()) },
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        content = content,
    )
}

/**
 * F10 (Batch B): one section heading for the filter sheet — an icon and a
 * title on one row, shared by the chip groups and by the Plan, Sort and
 * Year blocks so every section opens the same way.
 */
@Composable
private fun FacetHeader(title: String, @DrawableRes icon: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(RaddTokens.Icon.Lg),
            )
            Spacer(Modifier.width(RaddTokens.Space.Sm))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Launch fix (13 Dec 2026): what a year-field edit commits. A partial
 * year ("2", "202") commits NOTHING — it used to apply at once as
 * year 2 / 202, emptying the results behind the sheet while the
 * viewer was still typing. Blank clears, four digits set. Pure, so
 * the rule is pinned without a composition.
 */
internal sealed interface YearFieldCommit {
    data object Keep : YearFieldCommit
    data object Clear : YearFieldCommit
    data class Set(val year: Int) : YearFieldCommit
}

internal fun yearFieldCommit(raw: String): YearFieldCommit {
    val digits = raw.filter(Char::isDigit).take(4)
    return when {
        digits.isEmpty() -> YearFieldCommit.Clear
        digits.length < 4 -> YearFieldCommit.Keep
        else -> digits.toIntOrNull()?.let { YearFieldCommit.Set(it) } ?: YearFieldCommit.Keep
    }
}

@Composable
private fun YearField(
    label: String,
    value: String,
    onSet: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    // Local text so partial typing shows without applying (see
    // [yearFieldCommit]); keyed on the committed value, so Reset and
    // the quick year chips still repaint the field.
    var text by remember(value) { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw.filter(Char::isDigit).take(4)
            when (val commit = yearFieldCommit(raw)) {
                YearFieldCommit.Keep -> Unit
                YearFieldCommit.Clear -> onSet(null)
                is YearFieldCommit.Set -> onSet(commit.year)
            }
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier,
    )
}

/**
 * Person-search role line from the suggest wire's `type`: "actor" /
 * "director" paint title-cased under the face; a generic or absent
 * type paints nothing (the reserved role slot stays blank, no jump).
 * Pure.
 */
internal fun personRoleLabel(type: String?): String? {
    val clean = type?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    if (clean in setOf("person", "cast", "people", "unknown")) return null
    return clean.replaceFirstChar { it.uppercase() }
}

/** b3718: a query asking for live TV ("live", "live tv", "channels", "tv"). Pure. */
/** b3753: channel-name search ("Dunya") finds Live TV in global search. */
internal fun liveChannelMatches(query: String, channels: List<LiveTvChannel>): List<LiveTvChannel> {
    val q = query.trim().lowercase()
    if (q.length < 2 || isLiveTvSearchQuery(q)) return emptyList()
    return channels.filter { channel ->
        channel.name.lowercase().contains(q) || channel.category.lowercase().contains(q)
    }.take(5)
}

@Composable
private fun LiveChannelSearchRow(channel: LiveTvChannel, onClick: () -> Unit) {
    Row(
        // No extra horizontal padding: the results column already
        // carries the 12dp page gutter, like every result row.
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = RaddTokens.Component.LiveRowPaddingVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        // APK4761: the shared logo plate. This row's bare
        // CatalogImage had no logo-host opt-in, no monogram and no
        // plate tone, so real logos were refused and missing ones
        // showed a lone initial in a grey box.
        LiveTvLogoPlate(
            channel = channel,
            modifier = Modifier.size(width = 56.dp, height = 40.dp), // token-exempt: mockup logo plate, same as Live list row
        )
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Live TV · ${channel.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("LIVE", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

internal fun isLiveTvSearchQuery(query: String): Boolean {
    val words = query.trim().lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return false
    // 3726: exact intent only — "Live Free or Die Hard" is a movie.
    return words == listOf("live") || words == listOf("live", "tv") ||
        words == listOf("tv", "channels") || words == listOf("live", "channels") || words == listOf("channels") ||
        words == listOf("tv")
}

/** b3718: the Live TV door inside search results — channels are not
 *  catalog rows, so a "live" search returned only movies. Jade/charcoal. */
@Composable
internal fun LiveTvSearchEntry(onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Sm)
            .clip(RaddTokens.Shape.Card) // grouped entry row family
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(RaddTokens.Space.Lg)
            .testTag("searchLiveTvEntry")
            .semantics { contentDescription = "Live TV, watch live channels" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Box(
            Modifier.size(RaddTokens.Component.LiveDotSize).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Column(Modifier.weight(1f)) {
            Text(
                "Live TV",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Watch live channels",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            "Open",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Live-channel matches need the channel list, but Search entry does not:
 * [LiveTvViewModel] refreshes the full list in init, so obtaining it
 * unconditionally cost a channels fetch on every Search visit. It is
 * created only once the query is long enough to match a channel name
 * (liveChannelMatches needs 2+ chars); the ViewModelStore then keeps it,
 * so later queries reuse it with no refetch.
 */
@Composable
private fun rememberLiveChannels(
    enabled: Boolean,
    provided: LiveTvViewModel?,
): List<LiveTvChannel> {
    if (!enabled) return emptyList()
    val viewModel = provided ?: hiltViewModel<LiveTvViewModel>()
    val liveState by viewModel.uiState.collectAsState()
    return liveState.channels
}
