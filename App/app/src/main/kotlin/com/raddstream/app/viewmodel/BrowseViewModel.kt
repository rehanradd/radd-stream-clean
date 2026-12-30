package com.raddstream.app.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.listKey
import com.raddstream.app.player.AdCadenceGovernor
import com.raddstream.app.player.AdSurface
import com.raddstream.app.repository.CatalogPagingSource
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.FavoritesRepository
import com.raddstream.app.repository.catalogPagingConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Paging guard for every grid/rail keyed on `post.id`. The server orders `id DESC`, so a
 * scrape landing between page fetches shifts the window and hands the same row back twice;
 * a duplicate key in `LazyVerticalGrid` (or a keyed `MediaRail`) throws. De-duplicating at
 * the paging source keeps one id exactly once per list, first occurrence winning.
 */
internal fun List<Post>.distinctById(): List<Post> = distinctBy { post -> post.listKey }

/** A paged, single-content-type grid — the destination behind Home's rails and
 *  type jump-off tiles. Feel-instant S6: the list is a Pager, not a hand-rolled
 *  page loop. The screen collects it with `collectAsLazyPagingItems()` and
 *  pages it with the S5 skeletons as placeholders; the ViewModel only owns
 *  the title and the ad-cadence reporting. Phase 7 (M1): the v2 list first,
 *  the v1 list as the fallback — but only on the FIRST page, so a v2 page
 *  and a v1 page can never mix in one list (one row per work vs one row
 *  per site-post would show the same title twice). A later v2 page that
 *  fails keeps the load error instead of silently switching sources
 *  mid-scroll — that rule lives in [CatalogPagingSource] now. */
data class BrowseUiState(
    val title: String = "Browse",
    /** The sort the grid is ordered by, as a wire value — the screen's sort chips read this. */
    val sort: String = "trending",
)

/**
 * BR-1 (Dec 2026): the trending untyped list's viewer-facing title.
 * APK4625: the panel rail reads "Trending" but View-all opened as
 * "Popular" — one rail, two names. Browse says the rail's word.
 * Pure, so a test can pin it without a ViewModel.
 */
internal fun browseTitleFor(type: String?, sort: String?): String = when {
    sort == "trending" && type == null -> "Trending"
    else -> when (type) {
        null -> "Recently added"
        "movie" -> "Movies"
        "series" -> "Series"
        // `anime` is a filter, not a stored `content_type`: animation is a flag on
        // the post, and the server answers the chip from that flag.
        "anime" -> "Anime"
        "complete_season" -> "Complete seasons"
        "ongoing_season" -> "Ongoing seasons"
        else -> "Browse"
    }
}

/**
 * BR-3 (Dec 2026): the sort the grid actually runs under. Null means no
 * sort on the route (the old behaviour) — and the Pager already ran that
 * as "trending" for v2, so the effective sort is "trending", not null.
 * Pure, so a test can pin it without a ViewModel.
 */
internal fun effectiveBrowseSort(sort: String?): String = sort?.takeIf { it.isNotBlank() } ?: "trending"

/**
 * APK4625 trending duplicates: the View-all grid painted franchise
 * pairs ("Solo Leveling -ReAwakening" + "Solo Leveling",
 * "Dhurandhar" + "Dhurandhar: The Revenge") as duplicates. The
 * trending grid keeps one card per franchise stem — title before
 * ':' or ' -', folded. Sequels stay in Search and typed Browse;
 * only the untyped trending grid dedupes. Mirrors the backend
 * home rail stem rule. Pure.
 */
internal fun franchiseStem(title: String?): String {
    val head = (title ?: "").split(Regex("\\s*(?::|\\s[-–]\\s*)"), limit = 2)[0]
    val stem = head.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    return stem.ifBlank { (title ?: "").lowercase().trim() }
}

/**
 * Lane 8 (23 Dec 2026): one Browse tile's right to paint. History, My
 * List and Search's Continue Watching already drop refusal-ledger ids
 * (a title the server stopped serving — proven-only catalog, unproven
 * answers 404); Browse was the catalog surface that did not, so a
 * refused title kept painting from the Pager's cached pages and its
 * tap dead-ended on Detail. V2 rows carry the negative work sentinel
 * as [Post.id], never a v1 post id, so they can never match the
 * ledger and pass untouched. Pure.
 */
internal fun browseTileVisible(post: Post, kids: Boolean, refused: Set<Int>): Boolean =
    post.id !in refused && (!kids || KidsLock.isKidAppropriate(post))

@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val catalogRepository: CatalogRepository,
    private val adCadence: AdCadenceGovernor,
    private val adFreeReader: AdFreeReader,
    private val settingsRepository: ServerSettingsRepository,
    private val favoritesRepository: FavoritesRepository,
) : ViewModel() {

    private val type: String? = (savedStateHandle.get<String>(ARG_TYPE))?.takeIf { it.isNotBlank() && it != "all" }
    /** H10: the sort the rail was ordered by — null means no sort (the old behaviour). */
    private val initialSort: String? = (savedStateHandle.get<String>(ARG_SORT))?.takeIf { it.isNotBlank() }

    /**
     * BR-3: the sort the grid runs under, as a StateFlow — the screen's
     * sort chips write it, the Pager below rebuilds from it. It starts at
     * the route's sort (or "trending", the effective order when the route
     * carries none), and a change is written back to the SavedStateHandle
     * so a rotation or process death keeps the viewer's sort.
     */
    private val _sort = MutableStateFlow(effectiveBrowseSort(initialSort))
    val sort: StateFlow<String> = _sort.asStateFlow()

    /**
     * BR-3: the sort choices the grid offers — the rail's own sorts
     * (Newest, Most available) plus the other two the list routes
     * already answer (Highest IMDb, Title A–Z), in the same words the
     * Search filter sheet uses for them. The rail's sort is the default
     * selection, never a hidden one.
     */
    val availableSorts: List<SearchSort> = SearchSort.entries

    private val _uiState = MutableStateFlow(
        BrowseUiState(title = browseTitleFor(type, _sort.value), sort = _sort.value),
    )
    val uiState = _uiState.asStateFlow()

    /**
     * BR-3: re-sort the grid in place. The Pager rebuilds from page 1
     * under the new sort — the viewer never has to go back to Home or
     * Search to change the order — and the title follows the sort, so a
     * re-sorted "Trending" list reads "Recently added" when it is
     * newest-first, exactly as the rail it came from would.
     */
    fun setSort(sort: SearchSort) {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("browse", "sort")
        if (sort.wireValue == _sort.value) return
        _sort.value = sort.wireValue
        savedStateHandle[ARG_SORT] = sort.wireValue
        _uiState.update { it.copy(title = browseTitleFor(type, sort.wireValue), sort = sort.wireValue) }
    }

    /**
     * Feel-instant S6: the category grid as a Pager. The type never changes
     * for one Browse screen, so one Pager built at construction serves the
     * whole visit (the chain is cachedIn this scope below, so rotation
     * and returning from Detail resume the loaded pages). The screen retries through the
     * PagingData (`retry()` / `refresh()`); there is no `load()` to call.
     * MX #7 — Kids Lock: the mode rides the Pager — flipping it rebuilds
     * the grid from page 1 with the filter on, exactly as Search does.
     * BR-3: the sort rides the Pager too — a re-sort rebuilds the grid
     * from page 1 under the new order, the same way a Kids Lock flip does.
     */
    val pagingData: Flow<PagingData<Post>> = combine(
        combine(
            settingsRepository.kidsModeActive,
            _sort,
            settingsRepository.panelControl,
        ) { kids, sort, panel -> Triple(kids, sort, panel.catalogPageSize) },
        // Lane 8: the refusal ledger rides the Pager like Kids Lock —
        // a title refused while browsing leaves the grid on rebuild.
        favoritesRepository.observeRefusedIds(),
    ) { triple, refused -> triple to refused }
        // panelControl re-emits on any DataStore write and the refused
        // ledger re-emits an equal Set on any table write; an unchanged
        // pair must not rebuild the Pager from page 1 mid-scroll
        // (same guard Search already carries).
        .distinctUntilChanged()
        .flatMapLatest { (triple, refused) ->
            val (kids, sort, pageSize) = triple
            Pager(
                config = catalogPagingConfig(pageSize),
                pagingSourceFactory = {
                    CatalogPagingSource(
                        // APK4625: untyped trending grid = one card
                        // per franchise stem (see franchiseStem).
                        dedupeKey = if (sort == "trending" && type == null) {
                            { post -> "stem:" + franchiseStem(post.title) }
                        } else {
                            null
                        },
                        loadV2 = { cursor, limit ->
                            // H10: the sort rides through — "trending" is
                            // the same order the rail showed.
                            catalogRepository.browseWorksV2(type = type, sort = sort, limit = limit, cursor = cursor)
                        },
                        loadV1 = { page, limit ->
                            // H10: the v1 fallback gets the sort too — a
                            // trending Browse must not silently re-sort to
                            // freshest-first when the server answers v1.
                            // BR-3: the fallback gets the effective sort,
                            // not the route's nullable one — a route with
                            // no sort already presents itself as the
                            // trending list, so v1 must answer that order
                            // instead of its own default.
                            catalogRepository.getPosts(type = type, sort = sort, page = page, limit = limit)
                        },
                    )
                },
            ).flow
                .map { data -> data.filter { browseTileVisible(it, kids, refused) } }
        }
        // cachedIn OUTSIDE flatMapLatest (same fix as Search): inside,
        // returning from Detail re-collected a cold combine, built a
        // brand-new Pager and the grid rebuilt from page 1. Outside,
        // the last PagingData replays with its loaded pages, while a
        // sort/kids/refused change still switches to a fresh Pager.
        .cachedIn(viewModelScope)

    /**
     * How many posters the viewer has passed since last time. The grid's scroll index is the only
     * honest measure of that, and it is reported rather than sampled because the cap is one card
     * per twelve posters: the count has to survive the grid recomposing, paging, and the process
     * being killed with the viewer mid-scroll, so it lands in Room and not in a composable.
     *
     * Crossing the cap asks the governor for the card itself. There is no `loading` state and no
     * slot reserved for an answer: a surface nothing can fill shows nothing, and the viewer scrolls
     * through the space where a card would have been exactly as if there had never been one.
     */
    fun onPostersScrolled(count: Int) {
        if (count <= 0) return
        viewModelScope.launch {
            val adFree = adFreeReader.isAdFree()
            adCadence.onPostersScrolled(count, adFree = adFree)
            adCadence.offer(AdSurface.FEED_CARD, adFree = adFree)
        }
    }

    private companion object {
        const val ARG_TYPE = "type"
        const val ARG_SORT = "sort"
    }
}
