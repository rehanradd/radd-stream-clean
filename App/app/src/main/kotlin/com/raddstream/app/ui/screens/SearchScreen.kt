package com.raddstream.app.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.currentCalendarYear
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.player.PastedText
import com.raddstream.app.player.classifyPastedText
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.continueSpokenLabel
import com.raddstream.app.ui.components.PanelAdCard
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
import com.raddstream.app.viewmodel.LocalSearchResult
import com.raddstream.app.viewmodel.MaxSavedFilters
import com.raddstream.app.viewmodel.QualityFilter
import com.raddstream.app.viewmodel.SavedSearchFilter
import com.raddstream.app.viewmodel.SearchFilters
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
import com.raddstream.app.viewmodel.normalizeTypeLabel
import com.raddstream.app.viewmodel.TypeGroup

private val typeChips = listOf(
    "All" to null,
    "Movies" to "movie",
    "Series" to "series",
    // Not a `content_type`: the server answers `type=anime` from the `is_animated` flag.
    "Anime" to "anime",
    // Audit Search #9 (Nov 2026): "Complete series" is a type value
    // (`complete_season`), not a fifth chip — it wrapped alone onto a
    // second row inside this grid. It lives below as a switch that
    // refines Series, not here.
)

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

private val railTypeChips = listOf(
    "All" to null,
    "Movies" to "movie",
    "Series" to "series",
    "Anime" to "anime",
    "K-Pop" to "kpop",
)

/** Test tags on the discovery "See all" actions, so a test taps the button itself. */
internal const val SeeAllTrendingTag = "see-all-trending"
internal const val SeeAllRecommendedTag = "see-all-recommended"

/** Test tag on the filter rail's right-edge fade mask. */
internal const val FilterRailFadeTag = "filter-rail-fade"
internal const val FilterRailRowTag = "filter-rail-row"

/** Test tag on the quick-chips row's right-edge fade mask (S3, round 5). */
internal const val QuickChipsFadeTag = "quick-chips-fade"

/** Test tags for the single fuzzy banner (P1-11) and its inline exact-only link. */
internal const val FuzzyBannerTag = "searchFuzzyBanner"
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
            .clip(RoundedCornerShape(12.dp))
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

/** Test tag on the results LazyColumn, so a test can scroll it to the append footer. */
internal const val SearchResultsListTag = "searchResultsList"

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
    /** A query to run at once — an actor tap on a detail card lands here with the name filled in. */
    initialQuery: String? = null,
    /** A genre filter to apply at once — a facet chip on Home lands here with the genre filled in. */
    initialGenre: String? = null,
    /** An industry filter to apply at once — a facet chip on Home lands here with the industry filled in. */
    initialIndustry: String? = null,
    /** A language filter to apply at once — a language chip on Home lands here with the language filled in. */
    initialLanguage: String? = null,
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
    val navArgsKey = listOf(initialQuery, initialGenre, initialIndustry, initialLanguage, focusOnEntry.toString()).joinToString("|")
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
                onClear = viewModel::clearSearchAndFilters,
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
            Spacer(Modifier.height(RaddTokens.Space.Md))
            // SE-2 (round 2): the saved-filter row — one tap re-applies a
            // filter combination this viewer kept. It sits above the rail,
            // and only while at least one filter is saved.
            if (state.visibleSavedFilters.isNotEmpty()) {
                SavedFilterRow(
                    savedFilters = state.visibleSavedFilters,
                    onApply = viewModel::applySavedFilter,
                    onRemove = viewModel::removeSavedFilter,
                    modifier = Modifier.padding(bottom = RaddTokens.Space.Sm),
                )
            }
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
            FilterRail(
                state = state,
                groups = groups,
                onSelectType = viewModel::selectType,
                onResetFilters = viewModel::clearSearchAndFilters,
                onOpenFilters = { showSheet = true },
                // P2-chip2027: the removable active-filter chips clear
                // one facet each through the same ViewModel calls the
                // sheet and the quick chips use.
                onSelectIndustry = viewModel::selectIndustry,
                onSelectGenre = viewModel::selectGenre,
                onSelectQuality = viewModel::selectQuality,
                onSelectLanguage = viewModel::selectLanguage,
                onSetYearRange = viewModel::setYearRange,
                onSetIncludedOnly = viewModel::setIncludedOnly,
                onSetSort = viewModel::setSort,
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
                        itemsIndexed(state.visibleSuggestions, key = { _, it -> it.id }) { index, suggestion ->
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
                                enterId = "suggestion-${suggestion.id}",
                                enteredIds = enteredSuggestionIds,
                                onEntered = { enteredSuggestionIds = enteredSuggestionIds + it },
                            ) {
                                RaddChip(
                                    colors = raddFilterChipColors(),
                                    selected = false,
                                    onClick = { viewModel.runSuggestion(suggestion.title) },
                                    label = {
                                        Text(
                                            // M3 (home review, Nov 2026): the year
                                            // comes from the guarded yearLabel, so
                                            // an impossible year never prints here.
                                            suggestion.yearLabel?.let {
                                                "${suggestion.title} ($it)"
                                            } ?: suggestion.title,
                                            // Design direction (Nov 2026): chip
                                            // labels read one step smaller.
                                            style = MaterialTheme.typography.labelMedium,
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
                    // SE-1 (round 2): the category tabs scope the results —
                    // genre, language and year, one tap each.
                    onSelectGenre = viewModel::selectGenre,
                    onSelectLanguage = viewModel::selectLanguage,
                    onSetYearRange = viewModel::setYearRange,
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
                                .size(width = 32.dp, height = 4.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                    }
                },
            ) {
                FilterSheetContent(
                    state = state,
                    viewModel = viewModel,
                    onDone = { showSheet = false },
                    // SE-2 (round 2): the sheet is where a filter combination
                    // gets saved — the Save action reads the live state.
                    savedFilters = state.visibleSavedFilters,
                    onSaveFilter = viewModel::saveCurrentFilters,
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
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (showBack) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp).focusProperties { canFocus = false }) {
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
        modifier = modifier.fillMaxWidth().height(60.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RaddTokens.Shape.Pill)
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
        // Launch polish (13 Dec 2026): the field is the screen's hero
        // control — 56dp tall, 16sp text, a jade glyph. The old 52dp /
        // bodyMedium pill read as a website form field, not an app.
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingIcon = {
            Icon(
                painterResource(R.drawable.ic_tab_search),
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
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
        shape = RaddTokens.Shape.Pill,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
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
 * Round 6 (motion): the quick chip — an M3 FilterChip that scales to 0.96
 * while pressed, on the expressive effects spring, and springs back on
 * release. The press comes from the chip's own interactionSource, so a
 * scroll swipe never triggers it. Reduce-motion holds the scale at 1 (the
 * haptic tick still confirms the press). Scope: the quick chips only — the
 * RaddChip-based chips (filter rail, suggestions) get press scale from the
 * Home branch's RaddChip change, which the mega-merge takes once.
 */
@Composable
private fun QuickFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = rememberReduceMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.96f else 1f,
        animationSpec = RaddMotion.defaultEffects(),
        label = "quickChipPressScale",
    )
    FilterChip(
        colors = raddFilterChipColors(),
        selected = selected,
        onClick = onClick,
        // Video-audit #38: the label is labelMedium (12sp), like RaddChip
        // — a bare Text inherits FilterChip's labelLarge.
        label = {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelMedium) {
                label()
            }
        },
        // P2-chip2027: the selected check — the M3 Expressive mark, the
        // same one RaddChip shows (this chip keeps its own 0.96 press
        // scale instead of RaddChip's 0.97, so it takes the shared icon
        // rather than the shared chip).
        leadingIcon = if (selected) ({ SelectedCheckIcon() }) else null,
        shape = RaddTokens.Shape.Pill,
        interactionSource = interactionSource,
        // 48dp floor (23 Dec 2026), same easy-tap direction as
        // RaddChip; the pill shape, jade fill and label stay.
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale },
    )
}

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
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = RaddTokens.Space.Sm),
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(
                if (pressed) {
                    Modifier.border(
                        width = 1.5.dp,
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
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(RaddTokens.Space.Xxs))
        Text("Surprise me", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun CategoryTabs(
    state: SearchUiState,
    onSelectGenre: (GenreFilter) -> Unit,
    onSelectLanguage: (LanguageFilter) -> Unit,
    onSetYearRange: (Int?, Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableStateOf(SearchCategoryTab.GENRE) }
    Column(modifier = modifier.fillMaxWidth()) {
        TabRow(selectedTabIndex = selectedTab.ordinal) {
            Tab(
                selected = selectedTab == SearchCategoryTab.GENRE,
                onClick = { selectedTab = SearchCategoryTab.GENRE },
                text = { Text("Genre", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag(CategoryTabGenreTag),
            )
            Tab(
                selected = selectedTab == SearchCategoryTab.LANGUAGE,
                onClick = { selectedTab = SearchCategoryTab.LANGUAGE },
                text = { Text("Language", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag(CategoryTabLanguageTag),
            )
            Tab(
                selected = selectedTab == SearchCategoryTab.YEAR,
                onClick = { selectedTab = SearchCategoryTab.YEAR },
                text = { Text("Year", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag(CategoryTabYearTag),
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        // S3 (round 5): the last quick chip hard-clipped at the right edge
        // ("Thrill…") — the row rides ScrollingChipRow now, so the shared
        // RowEndFade replaces the hard clip. Start stays 0 because the
        // outer column already pads 16dp (same as the filter rail); end is
        // 16dp so the last chip never rests flush against the edge.
        // Round 6 (motion): switching tabs animates the rail — the chip row
        // cross-fades and rises on the expressive specs instead of swapping
        // instantly. AnimatedContent wraps the whole row; each tab's chips
        // stay individual Lazy items inside their own ScrollingChipRow.
        // Under inspection mode (Paparazzi) the target state shows settled,
        // so goldens are unchanged; reduce-motion cross-fades with no rise.
        val reduceMotion = rememberReduceMotion()
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(RaddMotion.FadeWhenReduced)) togetherWith
                        fadeOut(tween(RaddMotion.FadeWhenReduced))
                } else {
                    (fadeIn(animationSpec = RaddMotion.defaultEffects()) +
                        slideInVertically(
                            animationSpec = RaddMotion.defaultSpatial(),
                        ) { it / 4 }) togetherWith
                        fadeOut(animationSpec = RaddMotion.defaultEffects())
                }
            },
            label = "categoryTabChips",
        ) { tab ->
            ScrollingChipRow(
                modifier = Modifier.bleedEndByGutter(),
                contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs),
                fadeTestTag = QuickChipsFadeTag,
            ) {
                when (tab) {
                    SearchCategoryTab.GENRE -> {
                        quickGenreFilters(state.kidsMode).forEach { genre ->
                            item {
                                QuickFilterChip(
                                    selected = state.filters.genre == genre,
                                    onClick = {
                                        onSelectGenre(if (state.filters.genre == genre) GenreFilter.ALL else genre)
                                    },
                                    label = { Text(genre.label, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                    SearchCategoryTab.LANGUAGE -> {
                        listOf(
                            LanguageFilter.HINDI, LanguageFilter.URDU, LanguageFilter.PUNJABI,
                            LanguageFilter.TAMIL, LanguageFilter.TELUGU, LanguageFilter.ENGLISH,
                        ).forEach { language ->
                            item {
                                QuickFilterChip(
                                    selected = state.filters.language == language,
                                    onClick = {
                                        onSelectLanguage(if (state.filters.language == language) LanguageFilter.ALL else language)
                                    },
                                    label = { Text(displayLanguageName(language.label), style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                    SearchCategoryTab.YEAR -> {
                        listOf(
                            "2025" to (2025 to 2025),
                            "2024" to (2024 to 2024),
                            "2023" to (2023 to 2023),
                            "2020s" to (2020 to 2029),
                        ).forEach { (label, range) ->
                            val selected = state.filters.yearFrom == range.first &&
                                state.filters.yearTo == range.second
                            item {
                                QuickFilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (selected) onSetYearRange(null, null)
                                        else onSetYearRange(range.first, range.second)
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                }
            }
        }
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
        horizontalSpacing = 8.dp,
        fadeHeight = 48.dp,
    ) {
        savedFilters.forEach { saved -> item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    // Spacious pass (Dec 2026): no vertical padding here —
                    // the × is a 48dp hit area now, and the chip's height
                    // is the button's 48dp; the old 4dp top/bottom padding
                    // would have ballooned the chip to 56dp. The label box
                    // below still carries its own 4dp vertical padding.
                    .heightIn(min = 36.dp),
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onRemove(saved) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_action_close),
                        contentDescription = "Remove saved filter ${saved.label}",
                        modifier = Modifier.size(18.dp),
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
 * The rail in one line: the Filters button first, then the Type chips the
 * viewer reaches for most (industry, genre, quality, plan, sort, years
 * live in the sheet the Filters button opens). One ungrouped ~30-chip
 * scroll buried the type choice behind captions; the sheet owns the rest.
 * Mockup (Nov 2026): All / Movies / Series / Anime / K-Pop — 48dp tall,
 * pill-shaped, Title Case like the sheet's Type group. The selected chip
 * wears the nav pill's tokens (bright-teal text on a dark-teal pill)
 * instead of the old jade fill with black text, so the active state
 * reads the same as the selected tab below it (Gemini review, Nov 2026).
 * The selected-chip scroll (merged 3bcd64de) stays: the rail scrolls just
 * enough to bring its own selection fully into view.
 * Search review (Nov 2026): the Filters button used to be the 6th item
 * in the scrolling row — fully off-screen on a 360dp phone, so the sheet
 * was undiscoverable without a swipe. It is fixed at the row's left edge
 * now, so it can never clip; the type chips scroll in the space that is
 * left, under the shared [ScrollingChipRow] fade.
 */
/**
 * P2-chip2027: one live filter as one removable input chip (Netflix
 * pattern) — the kind keys the row, the label is what the viewer reads,
 * and [onClear] drops just that facet back to All. The chip itself is
 * a selected RaddChip with a trailing × and no check: it is a remove
 * control wearing the active fill, not a filter selection.
 */
private data class ActiveFilterChip(
    val kind: String,
    val label: String,
    val onClear: () -> Unit,
)

/** Test-tag prefix for the removable active-filter chips (`activeFilter:genre`, …). */
internal const val ActiveFilterChipTagPrefix = "activeFilter:"

/** The year facet as one short label: a single year, or a range. */
private fun yearRangeLabel(from: Int?, to: Int?): String? = when {
    from == null && to == null -> null
    from != null && from == to -> "$from"
    from != null && to != null -> "$from–$to"
    from != null -> "From $from"
    else -> "To $to"
}

@Composable
internal fun FilterRail(
    state: SearchUiState,
    groups: List<TypeGroup> = emptyList(),
    onSelectType: (String?) -> Unit,
    onOpenFilters: () -> Unit,
    // P2-chip2027: the per-facet clears behind the removable active-filter
    // chips below. Defaulted so the rail's unit tests keep compiling with
    // the old four-arg call — the real screen wires the ViewModel.
    onSelectIndustry: (IndustryFilter) -> Unit = {},
    onSelectGenre: (GenreFilter) -> Unit = {},
    onSelectQuality: (QualityFilter) -> Unit = {},
    onSelectLanguage: (LanguageFilter) -> Unit = {},
    onSetYearRange: (Int?, Int?) -> Unit = { _, _ -> },
    onSetIncludedOnly: (Boolean) -> Unit = {},
    onSetSort: (SearchSort) -> Unit = {},
    // Batch6: rail "All" means reset everything, not type-only.
    onResetFilters: () -> Unit = {},
) {
    // Robo #7: the last chip ("Complete series") was cut off at the right edge — and when it
    // was the SELECTED chip it stayed cut off ("Comp…"), because nothing ever scrolled the
    // rail to it. The rail already scrolls (LazyRow) with end padding (Session 121 P-29);
    // what it never did was reveal its own selection. When the selected type changes, scroll
    // just enough to bring that chip fully into view — nothing when it is already visible,
    // so tapping a visible chip never moves the row.
    // A4-F4: the rail shows the section that is actually on screen. With no
    // type filter set, a search that answers with a single section is that
    // section's type — "All" stays selected only while more than one section
    // (or none yet) is showing. The reveal scroll follows the same chip, so
    // an aligned selection is never itself clipped off-screen. The groups
    // arrive as a parameter now (S6): the ViewModel no longer owns the list,
    // so the screen derives them from the PagingData's snapshot and hands
    // them down.
    val effectiveType = effectiveTypeChip(state.filters.type, groups)
    val listState = rememberLazyListState()
    LaunchedEffect(effectiveType) {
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
            listState.animateScrollToItem(selectedIndex)
            return@LaunchedEffect
        }
        val start = info.viewportStartOffset
        val end = info.viewportEndOffset
        val itemStart = item.offset
        val itemEnd = item.offset + item.size
        when {
            itemStart < start -> listState.animateScrollBy((itemStart - start).toFloat())
            itemEnd > end -> listState.animateScrollBy((itemEnd - end).toFloat())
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
            listState.animateScrollBy((first.size - cut).toFloat())
        }
    }
    val activeFilterCount = listOf(
        state.filters.industry != IndustryFilter.ALL,
        state.filters.genre != GenreFilter.ALL,
        state.filters.quality != QualityFilter.ALL,
        state.filters.language != LanguageFilter.ALL,
        state.filters.yearFrom != null || state.filters.yearTo != null,
        state.filters.includedOnly,
        state.sort != SearchSort.DEFAULT,
    ).count { it }
    // P2-chip2027: the same live facets as removable chips — one per
    // active filter, in the same order the count above tallies them, so
    // the count and the chips can never disagree about what is active.
    // Type is not here: it already has its own selected chip in the rail.
    val activeFilters = listOfNotNull(
        if (state.filters.industry != IndustryFilter.ALL) {
            ActiveFilterChip("industry", state.filters.industry.label) { onSelectIndustry(IndustryFilter.ALL) }
        } else null,
        if (state.filters.genre != GenreFilter.ALL) {
            ActiveFilterChip("genre", state.filters.genre.label) { onSelectGenre(GenreFilter.ALL) }
        } else null,
        if (state.filters.quality != QualityFilter.ALL) {
            ActiveFilterChip("quality", state.filters.quality.label) { onSelectQuality(QualityFilter.ALL) }
        } else null,
        if (state.filters.language != LanguageFilter.ALL) {
            ActiveFilterChip("language", displayLanguageName(state.filters.language.label)) { onSelectLanguage(LanguageFilter.ALL) }
        } else null,
        yearRangeLabel(state.filters.yearFrom, state.filters.yearTo)?.let { yearLabel ->
            ActiveFilterChip("year", yearLabel) { onSetYearRange(null, null) }
        },
        if (state.filters.includedOnly) {
            ActiveFilterChip("includedOnly", "Included in my plan") { onSetIncludedOnly(false) }
        } else null,
        if (state.sort != SearchSort.DEFAULT) {
            ActiveFilterChip("sort", state.sort.label) { onSetSort(SearchSort.DEFAULT) }
        } else null,
    )
    val filtersLabel = if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters"
    val filtersA11y = if (activeFilterCount > 0) "Filters, $activeFilterCount active" else "Filters"
    // Motion (round 2): the rail's taps tick — the same light haptic the
    // press system uses (PressHaptics), so a chip tap feels answered.
    val haptics = LocalHapticFeedback.current
    val chipTick: () -> Unit = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    // P2-chip2027: the rail is a column now — the Filters + type row,
    // then the removable active-filter chips underneath when any filter
    // is live. No active filters, no second row: the rail is exactly
    // what it was.
    Column(modifier = Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Audit Search #7 (Nov 2026): this chip opens the filter sheet —
        // it is an action, not a selection — so it never wears the filled
        // selected style the "Movies" chip wears. Tonal fill + outline,
        // and the count in the label is the only active signal. The
        // spoken name still carries the count ("Filters, 3 active").
        FilterChip(
            colors = FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                labelColor = MaterialTheme.colorScheme.onSurface,
                // This Compose version names the unselected icon colour
                // `iconColor`, not `leadingIconColor` — the latter does
                // not exist and fails compileDebugKotlin (CI 43738577241).
                iconColor = MaterialTheme.colorScheme.onSurface,
            ),
            selected = false,
            onClick = { chipTick(); onOpenFilters() },
            label = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
                ) {
                    // S8 (round 2): the house sliders glyph, not the Material default Tune icon.
                    Icon(painterResource(R.drawable.ic_action_sliders), contentDescription = "Sliders", modifier = Modifier.size(18.dp))
                    // Video-audit #38: labelMedium, like every other chip.
                    Text(filtersLabel, style = MaterialTheme.typography.labelMedium)
                }
            },
            // P2-chip2027: the 24dp pill stays — this chip is an action
            // (it opens the sheet), not a filter selection, and action
            // chips keep the pill while filter chips go 8dp.
            shape = RoundedCornerShape(8.dp), // sharp, like filter chips
            border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = false,
                borderColor = MaterialTheme.colorScheme.outlineVariant,
                selectedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                borderWidth = 1.dp,
                selectedBorderWidth = 1.dp,
            ),
            // Audit #54: a FilterChip is 32 dp tall on its own, so the
            // chip itself carries the 48dp tap floor (23 Dec 2026).
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics { contentDescription = filtersA11y },
        )
        // Pinned All: always visible (never scrolls away), sharp 4dp
        // like Home chips; tap resets query + filters + sort.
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
                    style = MaterialTheme.typography.labelMedium,
                )
            },
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.testTag("searchChipAllPinned")
                .semantics { contentDescription = "All types" },
        )
        // A4-F3: the scrolling row is ScrollingChipRow now — Home's
        // pattern, shared: the row is fillMaxWidth inside the Box and the
        // fade is an overlay aligned to its end — the LazyRow's own height
        // is its content, so the Box is the 48dp chip plus its padding.
        ScrollingChipRow(
            modifier = Modifier.weight(1f).bleedEndByGutter(),
            state = listState,
            // Session 121 (P-29): the last chip ("Anime") was clipped at the right edge —
            // the row needs end padding; start stays 0 because the outer column already
            // pads 16 dp.
            contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg, top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Xs),
            verticalAlignment = Alignment.CenterVertically,
            rowTestTag = FilterRailRowTag,
            fadeTestTag = FilterRailFadeTag,
        ) {
            items(railTypeChips.drop(1)) { (label, value) ->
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
                            // Design direction (Nov 2026): chip labels
                            // read one step smaller.
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    // P2-chip2027: no explicit shape — these are filter
                    // chips, so they follow RaddChip's 8dp default (the
                    // 24dp pill they carried was the P2-2 shape).
                    // CL-3, same as the sheet: the rail's "All" chip is the Type
                    // group's "All", and it must SAY so — the spoken name is
                    // "All types", not the bare label.
                    modifier = Modifier,
                )
            }
        }
    }
    if (activeFilters.isNotEmpty()) {
        // P2-chip2027: the active filters as removable input chips —
        // one chip per live filter, trailing × clears just that one
        // (the whole chip is the clear control; the × is the sign).
        // No check: a remove control is not a selection. The row
        // scrolls like the rail above it and carries no fade tag of
        // its own — FilterRailFadeTag belongs to the type row.
        ScrollingChipRow(
            modifier = Modifier.bleedEndByGutter(),
            contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg, top = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(activeFilters, key = { it.kind }) { active ->
                RaddChip(
                    selected = true,
                    onClick = { chipTick(); active.onClear() },
                    label = { Text(active.label, style = MaterialTheme.typography.labelMedium) },
                    trailingIcon = {
                        Icon(
                            painterResource(R.drawable.ic_action_close),
                            contentDescription = "Close",
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    showSelectedCheck = false,
                    modifier = Modifier
                        .testTag("$ActiveFilterChipTagPrefix${active.kind}")
                        .semantics { contentDescription = "Remove ${active.label} filter" },
                )
            }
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
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Recent searches",
            modifier = Modifier.padding(top = RaddTokens.Space.Sm),
            titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
        recents.forEach { recent ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("$RecentRowTagPrefix$recent")
                    .clickable { onRunRecent(recent) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                Icon(
                    // S8 (round 2): the house history glyph, not the Material default History icon.
                    painterResource(R.drawable.ic_action_history),
                    contentDescription = "History",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    recent,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onRemoveRecent(recent) },
                    modifier = Modifier.testTag("$RemoveRecentTagPrefix$recent"),
                ) {
                    Icon(
                        // S8 (round 2): the house close glyph — and SE-7: the
                        // TalkBack label says what removing removes.
                        painterResource(R.drawable.ic_action_close),
                        contentDescription = "Remove $recent",
                    )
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
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        SectionHeader(
            title = "Instant results",
            modifier = Modifier.padding(top = RaddTokens.Space.Sm),
            titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        results.forEach { result ->
            val metaLine = remember(result) {
                listOfNotNull(
                    displayYearLabel(result.year, currentCalendarYear()),
                    normalizeTypeLabel(result.type).takeIf { it != "Other" },
                ).takeIf { it.isNotEmpty() }?.joinToString(" · ")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .testTag("$LocalResultRowTagPrefix${result.title}")
                    .clickable { onResultClick(result) }
                    // Lane9: rows breathe — posters were stacked 0dp apart.
                    .padding(vertical = RaddTokens.Space.Xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                CatalogImage(
                    url = result.posterUrl,
                    contentDescription = "Search", // the title beside it says which title this is
                    modifier = Modifier
                        .width(CardGeometry.SEARCH_INSTANT_THUMB_WIDTH_DP.dp)
                        .aspectRatio(CardGeometry.POSTER_ASPECT)
                        .clip(RaddTokens.Shape.Thumb),
                    // Speed audit S-7 (Dec 2026): a 48 dp row thumb, not a rail tile.
                    surface = ImageSurface.Thumb,
                    fallbackLabel = null, // title beside thumb; shared placeholder
                    slotAspect = CardGeometry.POSTER_ASPECT,
                    fitWideArt = true,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro)) {
                    Text(
                        result.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    metaLine?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(RaddTokens.Space.Xl))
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
// Poster-first (23 Dec 2026): 2 big posters per row, not 3 small ones.
internal fun searchPosterCardWidthDp(screenWidthDp: Int): Int = (screenWidthDp - 44) / 2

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
                Modifier.width(160.dp).height(24.dp),
                shape = RoundedCornerShape(4.dp),
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
            SkeletonBox(
                Modifier.width(96.dp).height(144.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                Spacer(Modifier.height(RaddTokens.Space.Sm))
                SkeletonBox(
                    Modifier.fillMaxWidth(0.6f).height(16.dp),
                    shape = RoundedCornerShape(4.dp),
                )
                SkeletonBox(
                    Modifier.fillMaxWidth(0.4f).height(12.dp),
                    shape = RoundedCornerShape(4.dp),
                )
                SkeletonBox(
                    Modifier.fillMaxWidth(0.8f).height(4.dp),
                    shape = RoundedCornerShape(2.dp),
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
                Modifier.width(120.dp).height(24.dp),
                shape = RoundedCornerShape(4.dp),
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
            repeat(4) {
                PosterCellSkeleton(Modifier.width(cardWidthDp.dp))
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Step20).padding(vertical = RaddTokens.Space.Sm)) {
            SkeletonBox(
                Modifier.width(170.dp).height(24.dp),
                shape = RoundedCornerShape(4.dp),
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                repeat(2) {
                    PosterCellSkeleton(Modifier.width(cardWidthDp.dp))
                }
            }
            Spacer(Modifier.height(RaddTokens.Space.Md))
        }
        Spacer(Modifier.height(RaddTokens.Space.Xl))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchDiscoveryContent(
    state: SearchUiState,
    onRunQuery: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onPostClick: (Post) -> Unit,
    // SR-4: null hides the section's "See all" — the scope Browse cannot
    // carry (K-pop). A null here never hides the no-results "Browse
    // trending" fallback; that one lives on [SearchNoResultsContent] and
    // keeps its own non-null callback.
    onSeeAllTrending: (() -> Unit)? = null,
    onSeeAllRecommended: (() -> Unit)? = null,
    // P1-12: the empty state's action chips apply a genre at once — the
    // same callback the results list's category tabs already take.
    onSelectGenre: (GenreFilter) -> Unit = {},
    // MM top-10 #7: Surprise me — a random pick from the discovery pool,
    // straight to Detail. Null hides the button (see below).
    onSurpriseMe: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // Search review (Nov 2026), fix 4: trending + recommended load once in
    // init and fail silent — on a slow or failed load the page used to show
    // the bare hint at once, as if the catalog were empty. Until the first
    // load settles (success or failure) the page shows section skeletons
    // instead; the hint waits for the settle, so it only ever means "the
    // catalog really has nothing to show". A section that already has data
    // (recents are local and land first) shows its data, never the skeleton.
    // Design direction (Nov 2026): one poster-card size on this screen —
    // the rail and the grids share [searchPosterCardWidthDp].
    val cardWidthDp = searchPosterCardWidthDp(LocalConfiguration.current.screenWidthDp)
    if (state.discoveryLoading && state.visibleContinueWatching.isEmpty() && state.visibleTrending.isEmpty() && state.visibleRecents.isEmpty() && state.visibleRecommended.isEmpty()) {
        SearchDiscoverySkeleton(modifier)
        return
    }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        // MM top-10 #7: Surprise me — a random pick from Trending + For
        // you, straight to Detail. Only when the pool has something to
        // pick from; a dead route hides the button instead of promising
        // a pick it cannot make.
        if (onSurpriseMe != null && (state.visibleTrending.isNotEmpty() || state.visibleRecommended.isNotEmpty())) {
            SurpriseMeButton(
                onClick = onSurpriseMe,
                modifier = Modifier.padding(top = RaddTokens.Space.Xs),
            )
            Spacer(Modifier.height(RaddTokens.Space.Sm))
        }
        // P1-12 (Nov 2026): the discovery page is four sections, top to
        // bottom — "Continue watching", "Trending now" rail, "For you"
        // 3-column grid, "Recent searches" list. Continue Watching is the
        // highest-CTR module in streaming, so it leads; Recent searches is
        // a utility, not merchandising, so it sits last. The old "Trending
        // searches" chips and "Browse by genre" are gone: the mockup has
        // neither, and the genre filter still lives in the sheet. Each
        // section hides when its data is empty, so a fresh install shows
        // the hint only.
        // 3856: Recent searches lead discovery — the viewer's own
        // submitted searches are the fastest way back, not a footer
        // below Trending/For you that sat under the fold.
        if (state.visibleRecents.isNotEmpty()) {
            RecentsList(
                recents = state.visibleRecents,
                onRunRecent = onRunQuery,
                onRemoveRecent = onRemoveRecent,
            )
        }
        if (state.visibleContinueWatching.isNotEmpty()) {
            SearchContinueWatchingSection(
                tiles = state.visibleContinueWatching,
                onPostClick = onPostClick,
            )
        }
        if (state.visibleTrending.isNotEmpty()) {
            SectionHeader(
                title = "Trending now",
                modifier = Modifier.padding(top = RaddTokens.Space.Xl),
                action = onSeeAllTrending?.let { seeAll ->
                    {
                        SeeAllButton(
                            onClick = seeAll,
                            tag = SeeAllTrendingTag,
                            // Plain once: the "Trending now" heading
                            // is the stop just before this button,
                            // so it says only "See all".
                            contentDescription = searchSeeAllSpokenLabel(
                                "Trending now",
                                headingImmediatelyBefore = true,
                            ),
                        )
                    }
                },
                titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            // The outer column already pads 16dp: the rail starts at 0 and
            // keeps 16dp at the end, so the last card never sits flush
            // against the screen edge when fully scrolled.
            MediaRail(items = state.visibleTrending, key = { it.id }, contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg), itemWidthDp = cardWidthDp, edgeFade = true) { post ->
                // Design direction (Nov 2026): a card shows poster + title
                // + language only — the rating lives in the rich result
                // rows and on Detail, not on cards.
                PosterCard(post = post, onClick = { onPostClick(post) })
            }
        }
        if (state.visibleRecommended.isNotEmpty()) {
            SectionHeader(
                title = "For you",
                modifier = Modifier.padding(top = RaddTokens.Space.Xl),
                action = onSeeAllRecommended?.let { seeAll ->
                    {
                        SeeAllButton(
                            onClick = seeAll,
                            tag = SeeAllRecommendedTag,
                            // Plain once: the "For you" heading is
                            // the stop just before this button, so
                            // it says only "See all".
                            contentDescription = searchSeeAllSpokenLabel(
                                "For you",
                                headingImmediatelyBefore = true,
                            ),
                        )
                    }
                },
                titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            state.visibleRecommended.chunked(2).forEach { trio ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                ) {
                    trio.forEach { post ->
                        PosterCard(post = post, onClick = { onPostClick(post) }, modifier = Modifier.width(cardWidthDp.dp))
                    }
                    // An incomplete last row keeps the grid's columns —
                    // spacers hold the width the missing cards would take.
                    repeat(2 - trio.size) { Spacer(Modifier.width(cardWidthDp.dp)) }
                }
                Spacer(Modifier.height(RaddTokens.Space.Md))
            }
        }
        if (state.visibleContinueWatching.isEmpty() && state.visibleTrending.isEmpty() && state.visibleRecents.isEmpty() && state.visibleRecommended.isEmpty()) {
            Spacer(Modifier.height(28.dp))
            // P1-12: the empty discovery state carries an action, not a
            // decorative mark — the jade ring + 64dp search glyph is gone.
            // The four most-picked genres are chips: a tap applies the
            // genre and runs the search, so the page never dead-ends on a
            // bare hint.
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
                quickGenreFilters(state.kidsMode).forEach { genre ->
                    RaddChip(
                        colors = raddFilterChipColors(),
                        selected = false,
                        onClick = { onSelectGenre(genre) },
                        label = { Text(genre.label, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }
        Spacer(Modifier.height(RaddTokens.Space.Xl))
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
    // Plain once (23 Dec 2026), same line as Home's Continue row:
    // title once, season/episode and time left in full words from
    // the tile's own true data. The poster, painted title, rating,
    // resume line and progress bar are silent below, so nothing
    // repeats and no percent is heard; the tap says only "Resume".
    // There is no remove here (removal lives on Home), so no
    // second control speaks at all.
    val spoken = continueSpokenLabel(
        title = tile.post.displayTitle,
        season = tile.season,
        episode = tile.episode,
        progressLabel = tile.progressLabel,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics { contentDescription = spoken }
            .clickable(onClickLabel = "Resume", role = Role.Button, onClick = onClick)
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
                // Poster paints only: the row's one spoken line
                // already said the title once.
                contentDescription = null,
                fallbackLabel = null,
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
            ImageFallbackCard(label = null, modifier = thumbModifier)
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
                // Painted words are silent: the row's one spoken
                // line already said the title once.
                modifier = Modifier.clearAndSetSemantics { },
            )
            // E2 Ratings (Nov 2026): the rating rides one small line under
            // the title — and only when the row actually carries one.
            UserWords.displayRating(tile.post.imdbRating)?.let { rating ->
                Text(
                    text = "★ $rating",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Paint only: rating stays a painted fact here
                    // (Detail speaks it), like Home's Continue row.
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
            tile.resumeLabel?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Paint only: season/episode and time left are
                    // already in the row's one spoken line, in
                    // full words.
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
            tile.progressFraction?.let { fraction ->
                LinearProgressIndicator(
                    drawStopIndicator = {},
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        // The bar paints only: time left is spoken
                        // once in the row's line, no percent.
                        .clearAndSetSemantics { },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
            }
        }
    }
}

/**
 * Search See-all speech, pure so the form is assertable without a
 * layout. Plain once (23 Dec 2026), the Search twin of the rail
 * View-all line: [SectionHeader] speaks its heading once and the
 * action is the very next stop — no eyebrow or subtitle speaks
 * between them on Search — so the button then says only
 * "See all", never the heading a second time ("Trending now,
 * See all Trending now") and never the painted chevron. Sections
 * stay apart by that order: each heading names its own See all.
 * Only where another stop sits between heading and button does
 * the button keep the minimal distinct form naming that
 * heading, so it can still be told apart. A blank heading
 * invents no name.
 */
internal fun searchSeeAllSpokenLabel(
    heading: String,
    headingImmediatelyBefore: Boolean,
): String {
    val cleanHeading = heading.trim()
    return if (headingImmediatelyBefore || cleanHeading.isEmpty()) {
        "See all"
    } else {
        "See all $cleanHeading"
    }
}

/**
 * Search review (Nov 2026): "See all" on a discovery section header —
 * muted text + chevron, the Stitch redesign's treatment. A TextButton
 * with the 48dp touch floor; the tap expands the section in Browse.
 * The button carries the one spoken name from
 * [searchSeeAllSpokenLabel]; the painted words and the painted
 * chevron are silent, so neither repeats nor clutters the heading
 * just spoken. Painting is unchanged.
 */
@Composable
private fun SeeAllButton(
    onClick: () -> Unit,
    tag: String,
    contentDescription: String,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag).heightIn(min = 48.dp)
            .semantics { this.contentDescription = contentDescription },
        contentPadding = PaddingValues(start = RaddTokens.Space.Sm, end = 0.dp, top = 0.dp, bottom = 0.dp),
    ) {
        Text(
            text = "See all",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics { },
        )
        Icon(
            // S8 (round 2): the house chevron glyph, not the Material default ChevronRight icon.
            // Paint only: the chevron never speaks.
            painterResource(R.drawable.ic_action_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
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
    return remember(vetted, state.sort, state.filters, state.query) {
        groupSearchResults(filterByYearRange(filterSearchFilters(vetted, state.filters), state.filters), state.sort, state.query)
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
        Spacer(Modifier.height(28.dp))
        // APP-07 (round 2): the no-results state is illustrated, not a bare
        // icon — the H6 pattern: a 120dp jade-ringed circle holding a 64dp
        // house search mark. The same art as the discovery empty state,
        // so the two empty states read as one family.
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(118.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_tab_search),
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp),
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
                action = {
                    SeeAllButton(
                        onClick = onSeeAllTrending,
                        tag = SeeAllTrendingTag,
                        contentDescription = searchSeeAllSpokenLabel(
                            "Trending now",
                            headingImmediatelyBefore = true,
                        ),
                    )
                },
                titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            MediaRail(items = state.visibleTrending, key = { it.id }, contentPadding = PaddingValues(start = 0.dp, end = RaddTokens.Space.Lg), itemWidthDp = cardWidthDp, edgeFade = true) { post ->
                PosterCard(post = post, onClick = { onPostClick(post) })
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
    // SE-1 (round 2): the category tabs scope the results — genre,
    // language and year, one tap each, from the results list itself.
    onSelectGenre: (GenreFilter) -> Unit = {},
    onSelectLanguage: (LanguageFilter) -> Unit = {},
    onSetYearRange: (Int?, Int?) -> Unit = { _, _ -> },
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
    val listState = rememberLazyListState()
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
    LaunchedEffect(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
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
    // B-42 (P2-11): the append spinner is the same delay-then-minimum state
    // machine as every other spinner ([rememberDelayedVisible]): it mounts
    // only once the next page has been out ~200 ms, and once shown stays up
    // at least 300 ms, so a page that lands just after the delay does not
    // flash it on and off in the same beat. Hoisted out of the LazyColumn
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
    // here, above the LazyColumn, keyed on the stagger key like My List's
    // filter key, so a new query resets it (every row re-staggers) while
    // appends, typing and scroll-back leave settled rows settled.
    var enteredResultRowIds by remember(staggerKey) { mutableStateOf(setOf<String>()) }
    when {
        !state.hasSearchIntent -> {
            SearchDiscoveryContent(
                state = state,
                onRunQuery = onRunQuery,
                onRemoveRecent = onRemoveRecent,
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
            icon = { Icon(painterResource(R.drawable.ic_tab_search), contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp)) },
            action = {
                OutlinedButton(onClick = onShowCloseMatches) { Text("Show close matches", style = MaterialTheme.typography.labelMedium) }
            },
        )
        else -> {
            val adDesign = com.raddstream.app.ui.theme.LocalAppDesign.current
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag(SearchResultsListTag),
            ) {
                if (adDesign.adPlacementVisible(AdPlacements.SEARCH_RESULTS)) {
                item(key = "searchResultsAd") {
                    PanelAdCard(
                        AdPlacements.SEARCH_RESULTS,
                        modifier = Modifier.padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs),
                    )
                }
                }
                // SE-1 (round 2): the category tabs sit above the results — a
                // tab strip (Genre / Language / Year) with quick chips under it,
                // so the viewer scopes the list without opening the sheet.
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
                // 3791 Queen: no CategoryTabs inside results — Genre/
                // Language/Year chips duplicated the FilterRail above
                // and pushed results under the keyboard, so the first
                // screen read blank and taps hit filters. Filters live
                // in the rail + Filters sheet; results start here.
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
                            shape = RoundedCornerShape(8.dp),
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
                    item {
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
                    // Design direction REFINED (Nov 2026): search results
                    // are rich rows, not poster cards — a YouTube-style row
                    // with a bigger thumb, the title, the rating and more
                    // info. Search shows MORE than Home, because the viewer
                    // is comparing; the discovery rails above keep the
                    // poster card. One row per result, not a 3-up grid.
                    // Session 158 (S5): a row is keyed by what it holds, not
                    // where it sits — a re-emitted list (the same search
                    // landing twice, a second identical submit) rebuilds the
                    // groups, and an index key lets the rows shift under a
                    // press in flight. A content key keeps the row — and the
                    // press on it — alive across the re-emission.
                    // Motion (round 2): the rows stagger in — each row fades
                    // and rises 24dp behind the one above it, on the emphasized
                    // spring, capped at 300ms so a long list never waits on the
                    // animation. The delay is pure over the row's position, so
                    // it is stable across recompositions.
                    group.items.forEachIndexed { itemIndex, post ->
                        // P2-12 (audit B-43): the row key is hoisted so the
                        // lazy item key and the entrance set track the same
                        // identity — the key and the set can never drift.
                        val rowKey = "${group.typeKey}-${post.id}"
                        item(key = rowKey) {
                            SearchStaggeredFade(
                                delayMillis = searchEntranceDelayMs(groupIndex * 10 + itemIndex),
                                // P2-12 (audit B-43): the entered-ids set —
                                // the My List pattern. A row that scrolls
                                // out and back finds its key already in the
                                // set and renders settled instead of
                                // replaying its stagger.
                                enterId = rowKey,
                                enteredIds = enteredResultRowIds,
                                onEntered = { enteredResultRowIds = enteredResultRowIds + it },
                                // Round 6 (motion): re-staggers on every
                                // new query — see the staggerKey above.
                                staggerKey = staggerKey,
                            ) {
                                // Round 6 (motion): the row's thumb carries
                                // the shared element to the Detail hero —
                                // key "poster-<workId>", one key per work,
                                // shared by source and destination. The
                                // scopes come from the NavHost (via
                                // SearchContent params); the infra helper
                                // no-ops when either is null.
                                SearchResultRow(
                                    post = post,
                                    onClick = { openPost(post) },
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                )
                            }
                            Spacer(Modifier.height(RaddTokens.Space.Md))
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
                                        modifier = Modifier.size(32.dp).testTag(SearchAppendSpinnerTag),
                                        strokeWidth = 3.dp,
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
    // SE-2 (round 2): the saved-filter state the footer Save action reads.
    savedFilters: List<SavedSearchFilter> = emptyList(),
    onSaveFilter: () -> Unit = {},
) {
    FilterSheetBody(
        state = state,
        onSelectType = viewModel::selectType,
        onSelectIndustry = viewModel::selectIndustry,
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
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FilterSheetBody(
    state: SearchUiState,
    onSelectType: (String?) -> Unit,
    onSelectIndustry: (IndustryFilter) -> Unit,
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
) {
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
                .heightIn(max = 1200.dp)
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(top = RaddTokens.Space.Xs),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            // Type moved here from the rail: the rail now carries only the Type
            // chips and the Filters button, so the sheet is the one place where
            // every facet lives together.
            FacetChips(
                title = "Type",
                options = typeChips,
                label = { it.first },
                isSelected = { option ->
                    // Audit Search #9: "Complete series" is a switch below
                    // now, and complete series are series — the Series chip
                    // reads selected while the switch is on, so the sheet
                    // never shows no Type active with a type filter applied.
                    if (option.second == "series") {
                        state.filters.type == "series" || state.filters.type == "complete_season"
                    } else {
                        state.filters.type == option.second
                    }
                },
                onSelect = { onSelectType(it.second) },
                allDescription = "All types",
                icon = R.drawable.ic_action_grid,
            )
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
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else null,
                    modifier = Modifier.semantics { contentDescription = "Complete series only" },
                )
            }
            HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), color = MaterialTheme.colorScheme.outlineVariant)
            FacetChips(
                title = "Industry",
                options = IndustryFilter.entries,
                label = { it.label },
                isSelected = { state.filters.industry == it },
                onSelect = onSelectIndustry,
                allDescription = "All industries",
                icon = R.drawable.ic_action_film,
            )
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
            // Audit Search #10 (Nov 2026): Language was a collapsed "All ⌄"
            // dropdown while every other section shows chips. The chips are
            // visible now, like the rest — eleven chips in a FlowRow, the
            // longest group in the sheet, but the sheet scrolls and the fold
            // hid the section whose value the viewer picks most.
            FacetChips(
                title = "Language",
                options = LanguageFilter.entries,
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
                        // Plain once (23 Dec 2026): the painted words are
                        // silent, the chip speaks the same words once
                        // below, and the tap says only "Choose". The
                        // "Plan" heading above speaks once for the group.
                        label = {
                            Text(
                                "Included in my plan",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.clearAndSetSemantics { },
                            )
                        },
                        // P2-chip2027: the selected check, as on every
                        // other selected filter chip.
                        leadingIcon = if (state.filters.includedOnly) ({ SelectedCheckIcon() }) else null,
                        // Audit #54: a FilterChip is 32 dp tall on its own, so the
                        // chip itself carries the 48dp tap floor (23 Dec 2026).
                        // Selected state stays on the chip itself, so it
                        // is still announced with the name.
                        modifier = Modifier.heightIn(min = 48.dp).semantics {
                            contentDescription = "Included in my plan"
                            onClick(label = "Choose") {
                                onSetIncludedOnly(!state.filters.includedOnly)
                                true
                            }
                        },
                    )
                }
                HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), color = MaterialTheme.colorScheme.outlineVariant)
            }

            FacetHeader(title = "Sort results", icon = R.drawable.ic_action_sort)
            SearchSort.entries.forEach { sort ->
                SortOptionRow(
                    sort = sort,
                    selected = state.sort == sort,
                    onSelect = onSelectSort,
                )
            }
            HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), color = MaterialTheme.colorScheme.outlineVariant)

            FacetHeader(title = "Year range", icon = R.drawable.ic_action_calendar)
            Text(
                stringResource(R.string.search_filters_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
            Spacer(Modifier.height(RaddTokens.Space.Sm))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        // SE-2 (round 2): "Save this filter" — keeps the current combination
        // as a one-tap row above the results. Disabled while nothing is
        // active (there is nothing to keep) and at the cap of 8 saved.
        // Video audit issue 37 (Nov 2026): a greyed button with no reason
        // reads as broken — the line under it always says why it is off,
        // in plain words, so the viewer knows what to do next.
        OutlinedButton(
            onClick = onSaveFilter,
            enabled = state.hasActiveFilters && savedFilters.size < MaxSavedFilters,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = RaddTokens.Space.Sm),
        ) {
            Text("Save this filter")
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
                modifier = Modifier.fillMaxWidth().padding(top = RaddTokens.Space.Xs),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Audit Search #11 (Nov 2026): Reset was tiny plain text next
            // to the large filled Apply pill. It is a real button now —
            // outlined, 48dp, the same footer weight as Apply.
            OutlinedButton(
                onClick = onResetFilters,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Reset")
            }
            Button(
                shape = RaddTokens.Shape.Pill,
                onClick = onDone,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Apply")
            }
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

/**
 * Search sheet chip speech, pure so the form is assertable without a
 * layout. Plain once (23 Dec 2026): the chip name comes first and
 * stands alone — "Action", never group-first "Genre: Action" on
 * every chip. The group name is the heading above the chips, spoken
 * once there. A painted label that carries the same name twice in
 * two scripts ("Hindi · हिन्दी") speaks the name once, with no dot.
 * The one painted word that means nothing alone, "All", speaks its
 * plain full form from the caller ("All types", "All genres"), so
 * the five "All" chips still read apart. No name is invented: a
 * blank painted label speaks nothing.
 */
internal fun searchSheetChipSpokenLabel(
    paintedLabel: String,
    allDescription: String,
): String {
    val name = paintedLabel.substringBefore(" · ").trim()
    return if (name.equals("All", ignoreCase = true)) allDescription else name
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FacetChips(
    title: String,
    options: List<T>,
    label: (T) -> String,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    // CL-3: the spoken name for the "All" option in this group, so the
    // rows of "All" do not all announce identically ("All types" vs
    // "All genres"). The visible label stays "All". Every other chip
    // speaks its own name only; the group heading above speaks the
    // group name once (23 Dec 2026, plain once).
    allDescription: String,
    // F10 (Batch B): the section's icon, painted beside the title so the
    // groups read apart at a glance instead of five bare headings in a
    // row. S8 (round 2): a house drawable resource, not a Material
    // default vector — the sheet is part of the icon system now.
    @DrawableRes icon: Int? = null,
) {
    FacetHeader(title = title, icon = icon)
    // F10 (Batch B): 8dp gaps read as five separate rows of buttons; 6dp
    // reads as one group. The chip floor is 48dp (23 Dec 2026) and the
    // FlowRow wraps, so a taller chip only adds a line, never clips.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        options.forEach { option ->
            val paintedLabel = label(option)
            val selected = isSelected(option)
            FilterChip(
                colors = raddFilterChipColors(),
                selected = selected,
                onClick = { onSelect(option) },
                // Video-audit #38: labelMedium, like every other chip.
                // Plain once (23 Dec 2026): the painted words are
                // silent, because the chip's one spoken line below
                // already says the name once.
                label = {
                    Text(
                        paintedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                },
                // P2-chip2027: the selected check — the M3 Expressive
                // mark, the same one RaddChip shows. It paints only;
                // selected state is announced from the chip itself.
                leadingIcon = if (selected) ({ SelectedCheckIcon() }) else null,
                // Audit #54: a FilterChip is 32 dp tall on its own, so the
                // chip itself carries the 48dp tap floor (23 Dec 2026).
                // One spoken line, chip name first, no group repeat;
                // the tap says only "Choose". Selected state stays
                // on the chip, so it is announced with the name.
                modifier = Modifier.heightIn(min = 48.dp).semantics {
                    contentDescription =
                        searchSheetChipSpokenLabel(paintedLabel, allDescription)
                    onClick(label = "Choose") { onSelect(option); true }
                },
            )
        }
    }
    // F10 (Batch B): a hairline under each group, so the sheet reads as
    // sections instead of one long run of chips.
    HorizontalDivider(Modifier.padding(top = RaddTokens.Space.Xs), color = MaterialTheme.colorScheme.outlineVariant)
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
                // Paint only (23 Dec 2026): the icon said "Search"
                // at every group. The heading words beside it say
                // the group name once, as a heading.
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(RaddTokens.Space.Sm))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = RaddTokens.Space.Lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (channel.logoUrl.isNotBlank()) {
                CatalogImage(url = channel.logoUrl, contentDescription = channel.name, modifier = Modifier.fillMaxSize())
            } else {
                Text(channel.name.take(1), style = MaterialTheme.typography.titleMedium)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text("Live TV · ${channel.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(RaddTokens.Space.Lg)
            .testTag("searchLiveTvEntry")
            .semantics { contentDescription = "Live TV, watch live channels" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Box(
            Modifier.size(10.dp).clip(CircleShape)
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
