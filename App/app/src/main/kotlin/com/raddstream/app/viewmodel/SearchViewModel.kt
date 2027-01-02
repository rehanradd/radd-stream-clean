package com.raddstream.app.viewmodel

import com.raddstream.app.data.entitledNow
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.local.CatalogFtsDao
import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.data.local.WatchHistoryMerge
import com.raddstream.app.data.local.buildFtsPrefixQuery
import com.raddstream.app.data.normalizeSearchRecents
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.network.models.SuggestItem
import com.raddstream.app.network.models.SuggestPerson
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.WorkType
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.network.models.expandSearchSeasonCards
import com.raddstream.app.network.models.isSeasonResult
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.network.models.orderSeasonFamilies
import com.raddstream.app.network.models.seasonCardKey
import com.raddstream.app.player.PastedText
import com.raddstream.app.player.classifyPastedText
import com.raddstream.app.repository.CatalogPageMeta
import com.raddstream.app.repository.CatalogPagingSource
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.catalogPagingConfig
import com.raddstream.app.repository.FavoritesRepository
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.ui.components.UserWords
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.random.Random

/**
 * Rich search built on what `GET /api/v1/posts` can do today.
 *
 *  - **Server-driven:** free-text `q` (debounced), `type`, and the industry /
 *    genre / quality / sort facets. The backend composes them into SQL before
 *    paging, so a chip narrows the whole catalog rather than only the rows this
 *    device has already loaded. The sort is sent with every page fetch — it
 *    orders the page the server returns.
 *  - **Client-driven over the accumulated page(s):** the year range and the
 *    final per-group ordering. Grouping by content type is presentation only,
 *    and the order you SEE inside each group is this file's re-sort, not the
 *    server's page order: the server sort decides which rows arrive, the
 *    client sort decides how they line up on screen.
 *
 * Quality facets are an existence test over `releases.quality` on the server
 * (`4K` also matches 2160p/UHD). That is why the chip works even though the v1
 * list row itself carries no quality column.
 *
 * The default sort is [SearchSort.NEWEST], which the server answers from its own
 * index (`p.id DESC`). The alternatives are all measured on the live catalog as
 * several seconds per page — `trending`/`rating`/`title` each force a scan over the
 * whole result set before paging — so they stay opt-in and the default never pays
 * for them.
 *
 * "Most versions" names what the sort actually measures: how many prints and mirrors
 * the catalog holds for a work. The ledger has no play-count column, so no label here
 * may promise popularity — never "Trending", never "Most watched".
 */
enum class SearchSort(val label: String, val wireValue: String) {
    NEWEST("Recently added", "newest"),
    MOST_SOURCES("Most copies", "trending"),
    HIGHEST_IMDB("Highest rating", "rating"),
    TITLE("Title A–Z", "title");

    companion object {
        val DEFAULT = NEWEST
    }
}

/**
 * The v1 `industry=` value ([wireValue]) and the v2 `industry=` values
 * ([wireValues]). They differ for South Indian: v1 answers "south_indian"
 * from its own broad OR clause (`viewer.py` `INDUSTRY_FILTER_SQL`), but v2
 * exact-matches the industry column, which carries no such value — the
 * catalog's southern industries are Tollywood, Kollywood, Mollywood and
 * Sandalwood (measured live 2026-11-15: `industry=south_indian` answers 0
 * on v2, the four values answer 878 works). Every other filter's v2 values
 * are just its v1 value.
 */
enum class IndustryFilter(
    val label: String,
    val wireValue: String?,
    val wireValues: List<String> = listOfNotNull(wireValue),
) {
    ALL("All", null),
    BOLLYWOOD("Bollywood", "bollywood"),
    HOLLYWOOD("Hollywood", "hollywood"),
    PAKISTANI("Pakistani", "pakistani"),
    SOUTH_INDIAN(
        "South Indian",
        "south_indian",
        listOf("Tollywood", "Kollywood", "Mollywood", "Sandalwood"),
    ),
    // 3834 Lane C: the facets endpoint serves these three industry
    // keys too (viewer INDUSTRY_KEYS) — without entries their Home
    // chips landed on Search and silently applied nothing.
    CHINESE("Chinese", "chinese"),
    KOREAN("Korean", "korean"),
    TURKISH("Turkish", "turkish"),
    // Owner 24 Dec swipe tabs: Asian/Japanese tabs ride industry;
    // server answers from original_language + origin country.
    ASIAN("Asian", "asian"),
    JAPANESE("Japanese", "japanese"),
    // F10 (Batch B): NO Anime here. The server answers `type=anime` and
    // `industry=anime` with the identical fragment — `(is_animated = 1 OR
    // industry LIKE '%anime%')` (Fast_Fetch/viewer.py
    // `_facet_filter_clauses`) — so the two doors selected the same rows
    // and the sheet showed the same choice twice. Anime lives under Type,
    // where it belongs: it is a format, not an industry.
}

enum class GenreFilter(val label: String, val wireValue: String?) {
    ALL("All", null),
    ACTION("Action", "action"),
    ADVENTURE("Adventure", "adventure"),
    ANIMATION("Animation", "animation"),
    COMEDY("Comedy", "comedy"),
    CRIME("Crime", "crime"),
    DRAMA("Drama", "drama"),
    // 3677: server genre=family is the kid-safe predicate (strong kids
    // genre, no deny genre — viewer.py GENRE_FILTER_SQL), so this chip's
    // rows survive the Kids filter instead of promising an empty page.
    FAMILY("Family", "family"),
    HORROR("Horror", "horror"),
    ROMANCE("Romance", "romance"),
    SCI_FI("Sci-Fi", "sci-fi"),
    THRILLER("Thriller", "thriller"),
    // 3834 Lane C: facets serves a kpop genre chip and both servers
    // answer genre=kpop; without this entry the chip was a dead tap.
    KPOP("K-Pop", "kpop"),
    // Live facets (24 Dec): these genres exist server-side with real
    // counts but had no chip, so the metadata was unreachable.
    MYSTERY("Mystery", "mystery"),
    FANTASY("Fantasy", "fantasy"),
    K_DRAMA("K-Drama", "k-drama"),
    HISTORY("History", "history"),
    DOCUMENTARY("Documentary", "documentary"),
    MUSIC("Music", "music"),
    BIOGRAPHY("Biography", "biography"),
    WAR("War", "war"),
    SPORTS("Sports", "sports"),
    WESTERN("Western", "western"),
    REALITY("Reality", "reality"),
}

/**
 * Owner 24 Dec: network tabs/chips (Netflix, Amazon) from the real
 * `network` metadata column; facets count Netflix/Amazon Prime live.
 * Wire value is the server LIKE term, so "amazon" matches
 * "Amazon Prime" without inventing a platform claim.
 */
enum class NetworkFilter(val label: String, val wireValue: String?) {
    ALL("All", null),
    NETFLIX("Netflix", "netflix"),
    AMAZON("Amazon", "amazon"),
    JIO_HOTSTAR("Jio Hotstar", "jio hotstar"),
    MX_PLAYER("MX Player", "mx player"),
    SONY_LIV("Sony Liv", "sony liv"),
}

/** Genres a kid may pick: no deny genre (KidsLock) is ever offered. */
val KidsSafeGenreFilters: List<GenreFilter> = listOf(
    GenreFilter.ALL, GenreFilter.FAMILY, GenreFilter.ANIMATION,
    GenreFilter.ADVENTURE, GenreFilter.COMEDY,
)

/** Quick chips: adult set unchanged; Kids gets only safe genres. */
fun quickGenreFilters(kidsMode: Boolean): List<GenreFilter> =
    if (kidsMode) listOf(
        GenreFilter.FAMILY, GenreFilter.ANIMATION,
        GenreFilter.ADVENTURE, GenreFilter.COMEDY,
    ) else listOf(
        GenreFilter.ACTION, GenreFilter.COMEDY, GenreFilter.DRAMA,
        GenreFilter.HORROR, GenreFilter.THRILLER,
    )

enum class QualityFilter(val label: String, val wireValue: String?) {
    ALL("All", null),
    UHD_4K("4K", "4k"),
    FULL_HD("1080p", "1080p"),
    HD("720p", "720p"),
}

/**
 * UI-fix P1-H5/P1-S2: the language filter the server already answers
 * (`language=hindi` → 7 of 9 Salaar) but the app never exposed. Desi-first
 * first: Hindi, Urdu, Punjabi, Tamil, Telugu, Bengali, Marathi, Malayalam,
 * Kannada, Gujarati, then English. The v2 search route takes no language,
 * so a language search stays on the v1 route — like the free-only filter.
 */
enum class LanguageFilter(val label: String, val wireValue: String?) {
    ALL("All", null),
    HINDI("Hindi", "hindi"),
    URDU("Urdu", "urdu"),
    PUNJABI("Punjabi", "punjabi"),
    // MovieBox filter lane (24 Dec 2026): the badge words a desi viewer
    // picks by. No server wire value exists for these three facts, so
    // wireValue stays null (nothing unproven is sent) and
    // filterSearchFilters applies the same client truth the Home chips
    // and the card badge read (isDualPost/isEngSubPost/isOriginalPost).
    // Saved filters persist them by enum name, like every other facet.
    DUAL("Dual", null),
    ENG_SUB("Eng Sub", null),
    ORIGINAL("Original", null),
    TAMIL("Tamil", "tamil"),
    TELUGU("Telugu", "telugu"),
    BENGALI("Bengali", "bengali"),
    MARATHI("Marathi", "marathi"),
    MALAYALAM("Malayalam", "malayalam"),
    KANNADA("Kannada", "kannada"),
    GUJARATI("Gujarati", "gujarati"),
    ENGLISH("English", "english"),
    // 3834 Lane C: top-12 facet languages — Korean/Japanese/Chinese
    // chips were dead taps without entries here.
    KOREAN("Korean", "korean"),
    JAPANESE("Japanese", "japanese"),
    CHINESE("Chinese", "chinese"),
}

data class SearchFilters(
    val type: String? = null,
    val industry: IndustryFilter = IndustryFilter.ALL,
    val network: NetworkFilter = NetworkFilter.ALL,
    val genre: GenreFilter = GenreFilter.ALL,
    val quality: QualityFilter = QualityFilter.ALL,
    val language: LanguageFilter = LanguageFilter.ALL,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    /**
     * "Included in my plan": only works with at least one free print. A
     * server filter, so it narrows the whole catalog — and a VIP viewer
     * never sees the chip at all, because for them everything is included.
     */
    val includedOnly: Boolean = false,
) {
    val anyServerFilterActive: Boolean
        // Type alone is discovery, not a search (blank-query Movies
        // shows movie discovery); Revyl stale-Movies was the unkeyed
        // results hold in SearchScreen, fixed there.
        get() = industry != IndustryFilter.ALL ||
            network != NetworkFilter.ALL ||
            genre != GenreFilter.ALL ||
            quality != QualityFilter.ALL ||
            language != LanguageFilter.ALL ||
            includedOnly

    val anyClientFilterActive: Boolean
        get() = yearFrom != null || yearTo != null
}

data class TypeGroup(val label: String, val typeKey: String?, val items: List<Post>)

/**
 * SE-2 (round 2): how many filter combinations the viewer may keep. The
 * screen disables "Save this filter" at this cap, and [SearchViewModel.saveCurrentFilters]
 * drops the oldest when a new save would exceed it. The repository stores
 * only what it is given, so this is the single cap — nothing else enforces one.
 */
const val MaxSavedFilters = 8

/** The field separator inside one encoded saved filter (U+001E, record separator). */
private const val SAVED_FILTER_FIELD_SEPARATOR = "\u001E"

/**
 * SE-2 (round 2): one kept filter combination — the filters plus the sort,
 * so applying it restores the whole search, not just the facets. Stored as
 * one string (see [encoded]): nine fields in fixed order, joined by
 * U+001E; the repository joins whole filters with U+001F. Enum values
 * travel by NAME, not wire value — a server rename must never silently
 * change what a saved filter means — and an unknown name decodes to null
 * (the entry is dropped, never guessed at).
 */
data class SavedSearchFilter(
    val filters: SearchFilters,
    val sort: SearchSort = SearchSort.DEFAULT,
) {
    /** The chip's label: the active facets, years and sort, in sheet order. */
    val label: String
        get() = buildList {
            addAll(activeFilterSummary(filters))
            if (sort != SearchSort.DEFAULT) add(sort.label)
        }.joinToString(" · ").ifEmpty { "All titles" }

    /** The stored form: ten fields, fixed order, U+001E-separated. */
    val encoded: String
        get() = listOf(
            filters.type ?: "",
            filters.industry.name,
            filters.genre.name,
            filters.quality.name,
            filters.language.name,
            filters.yearFrom?.toString() ?: "",
            filters.yearTo?.toString() ?: "",
            if (filters.includedOnly) "1" else "0",
            sort.name,
            filters.network.name,
        ).joinToString(SAVED_FILTER_FIELD_SEPARATOR)

    companion object {
        fun from(filters: SearchFilters, sort: SearchSort) = SavedSearchFilter(filters, sort)
    }
}

/**
 * SE-2: decode one stored saved filter, or null when the string is not a
 * filter this build recognises — a corrupt or future-version entry is
 * dropped, never applied as a guess. Pure, so a test can pin the
 * round-trip without a ViewModel (see SavedSearchFilterTest).
 */
internal fun decodeSavedSearchFilter(encoded: String): SavedSearchFilter? {
    val parts = encoded.split(SAVED_FILTER_FIELD_SEPARATOR)
    if (parts.size != 9 && parts.size != 10) return null
    val industry = runCatching { IndustryFilter.valueOf(parts[1]) }.getOrNull() ?: return null
    val genre = runCatching { GenreFilter.valueOf(parts[2]) }.getOrNull() ?: return null
    val quality = runCatching { QualityFilter.valueOf(parts[3]) }.getOrNull() ?: return null
    val language = runCatching { LanguageFilter.valueOf(parts[4]) }.getOrNull() ?: return null
    val sort = runCatching { SearchSort.valueOf(parts[8]) }.getOrNull() ?: return null
    val network = if (parts.size == 10) {
        runCatching { NetworkFilter.valueOf(parts[9]) }.getOrNull() ?: return null
    } else NetworkFilter.ALL
    return SavedSearchFilter(
        filters = SearchFilters(
            type = parts[0].ifEmpty { null },
            industry = industry,
            network = network,
            genre = genre,
            quality = quality,
            language = language,
            yearFrom = parts[5].toIntOrNull(),
            yearTo = parts[6].toIntOrNull(),
            includedOnly = parts[7] == "1",
        ),
        sort = sort,
    )
}

/**
 * How many results to claim, in words the viewer can trust.
 *
 * [loaded] is what this device has paged in and passed the client-side filters;
 * [serverTotal] is what the server says the query matches. They differ whenever the
 * viewer has not scrolled to the end OR has set a year range, which the ledger has no
 * column for, so it is narrowed here. Saying "37 results" while the server holds 4,000
 * of them is the difference between a filtered catalog and a broken-looking one.
 */
/**
 * F5c (Batch A): what the "Filtered" pill actually names. The pill used to read the
 * bare word "Filtered" while its comment claimed it named the facets — a viewer
 * could not tell which filter was on. The summary lists the active filters in the
 * order the sheet shows them, so "Filtered: Movies · Hindi" is always true and
 * always checkable against the sheet.
 */
internal fun activeFilterSummary(filters: SearchFilters): List<String> = buildList {
    filters.type?.let { type ->
        add(
            when (type) {
                "movie" -> "Movies"
                "series" -> "Series"
                "anime" -> "Anime"
                "complete_season" -> "Complete series"
                "kpop" -> "K-pop"
                "asian" -> "Asian"
                "chinese" -> "Chinese"
                "japanese" -> "Japanese"
                "netflix" -> "Netflix"
                "amazon" -> "Amazon"
                else -> type
            },
        )
    }
    // A preset tab already named its industry/network above; the
    // sheet value would say the same fact twice.
    if (filters.industry != IndustryFilter.ALL &&
        filters.type !in setOf("asian", "chinese", "japanese")
    ) add(filters.industry.label)
    if (filters.network != NetworkFilter.ALL &&
        filters.type !in setOf("netflix", "amazon")
    ) add(filters.network.label)
    if (filters.genre != GenreFilter.ALL) add(filters.genre.label)
    if (filters.quality != QualityFilter.ALL) add(filters.quality.label)
    if (filters.language != LanguageFilter.ALL) add(filters.language.label)
    val year = when {
        filters.yearFrom != null && filters.yearFrom == filters.yearTo -> "${filters.yearFrom}"
        filters.yearFrom != null && filters.yearTo != null -> "${filters.yearFrom}–${filters.yearTo}"
        filters.yearFrom != null -> "From ${filters.yearFrom}"
        filters.yearTo != null -> "To ${filters.yearTo}"
        else -> null
    }
    year?.let { add(it) }
    if (filters.includedOnly) add("Included in my plan")
}

/** The "Filtered" pill's label: the active filters, named, first two in full. */
internal fun filteredPillLabel(filters: SearchFilters): String {
    val parts = activeFilterSummary(filters)
    return when {
        parts.isEmpty() -> "Filtered"
        parts.size <= 2 -> "Filtered: " + parts.joinToString(" · ")
        else -> "Filtered: " + parts.take(2).joinToString(" · ") + " +${parts.size - 2} more"
    }
}

/**
 * A4-F4: the type chip the rail shows as active. The filter itself is the
 * authority whenever the viewer set one — but with no type filter, a search
 * that answers with a single section (one group) is that section's type, not
 * "All": "All" active over a lone Series rail claims a breadth the list
 * does not have (Robo OR-05: "All" filled while only Movies showed, next
 * to "Showing 34 of 52 results"). Display only — the filter stays unset
 * until the viewer taps the chip, so clearing the query never leaves a
 * stale type behind. A group with no rail chip (Seasons, Other) aligns to
 * nothing, so "All" stays the honest answer there. (P1-11 deletes the
 * result count line the old Robo OR-05 note cited next to this.)
 */
internal fun effectiveTypeChip(selectedType: String?, groups: List<TypeGroup>): String? {
    // Audit Search #9 (Nov 2026): "Complete series" is a switch refining
    // Series in the sheet, and complete series are series — so the rail
    // reads Series as the active chip while the switch is on, instead of
    // showing no selection at all. Display only: the server still gets
    // `complete_season` via [effectiveSearchType].
    if (selectedType != null) return if (selectedType == "complete_season") "series" else selectedType
    // Batch8 (3621): a lone result section fake-selected Movies, so
    // tapping All reset an already-clear filter and nothing changed
    // on screen — All looked dead and collapsed off-rail. The chip
    // shows the filter the viewer chose, never the result shape.
    return null
}

/**
 * Mockup (Nov 2026): the type the server actually receives. "kpop" is a
 * query preset, not a content_type — no post carries it, so sending it
 * would answer zero rows on both routes. The query ("kpop") carries the
 * pill; the type stays null. Every other type passes through untouched.
 * Pure so a test can pin it without a ViewModel.
 */
internal fun effectiveSearchType(type: String?): String? =
    if (type in setOf("kpop", "asian", "chinese", "japanese", "netflix", "amazon")) null else type

/** Swipe-tab presets: tab value -> (industry, network) it selects. */
internal fun tabPresetFilters(type: String?): Pair<IndustryFilter, NetworkFilter>? = when (type) {
    "asian" -> IndustryFilter.ASIAN to NetworkFilter.ALL
    "chinese" -> IndustryFilter.CHINESE to NetworkFilter.ALL
    "japanese" -> IndustryFilter.JAPANESE to NetworkFilter.ALL
    "netflix" -> IndustryFilter.ALL to NetworkFilter.NETFLIX
    "amazon" -> IndustryFilter.ALL to NetworkFilter.AMAZON
    else -> null
}

/**
 * Whether scheduleSearch must hit the server. A blank query with a real
 * type chip (Series/Movies/Anime) IS a search; blank + no type / kpop
 * preset is discovery. Pure for the Limrun Series-void regression test.
 */
internal const val SEARCH_LOAD_TIMEOUT_MS = 8_000L

/**
 * Lane A one-door parity: first page shares one 9s budget — v2 gets
 * 6s, v1 fallback only the remainder. Warm server median is 5-9ms,
 * but the public proxy path measured ~3.1s on 29 Dec 2026 even when
 * Frankfurt localhost answered in ~10ms; the old 3.5s/4.5s caps turned
 * that slow-but-honest answer into a stuck timeout (v1 got only ~1s
 * remainder and could never land). 6s/9s lets the answer land; the
 * screen shows its slow state with Retry after 2.5s while this
 * finishes underneath.
 */
internal const val SEARCH_FIRST_PAGE_V2_TIMEOUT_MS = 6_000L
internal const val SEARCH_FIRST_PAGE_TOTAL_TIMEOUT_MS = 9_000L

internal fun searchShouldRun(query: String, filters: SearchFilters): Boolean =
    query.isNotBlank() || filters.anyServerFilterActive ||
        (filters.type != null && filters.type != "kpop")

data class SearchUiState(
    val query: String = "",
    /** 3856: explicit external-set id — bumped ONLY by recent/suggestion/voice/clear/preset, never by typing or results landing. The field owns its text and ignores same-id echoes. */
    val queryEpoch: Long = 0L,
    val filters: SearchFilters = SearchFilters(),
    val sort: SearchSort = SearchSort.DEFAULT,
    /** What the server says the query matches, not merely what this page holds. */
    val serverTotal: Int = 0,
    /** True when serverTotal is the server's cap (1000), not the real total. */
    val totalCapped: Boolean = false,
    /**
     * SR-3 (Dec 2026): the total the FIRST page reported — the count line
     * reads this, never the appended rows. [serverTotal] keeps moving as
     * pages land (it falls back to the loaded count when the server sends
     * no estimate), so a line built on it would change under the viewer's
     * scroll; the first page's total is the answer's size, and it never
     * moves. Zero until the first page lands, so no count shows before
     * there is an answer to count.
     */
    val firstPageTotal: Int = 0,
    val recents: List<String> = emptyList(),
    val hasSearched: Boolean = false,
    /**
     * The search whose first page last SETTLED — rows landed, or the
     * first page failed — as the params that page actually answered,
     * written only by the generation-gated page callbacks. The
     * screen paints the pager's snapshot (and warms its posters)
     * only while this equals the current hold key
     * ([searchHoldKey]): between a keystroke/filter tap and the new
     * page settling, the snapshot still holds the PREVIOUS query's
     * rows, and nothing may display or relabel them under the new
     * query. Null until the first page settles, and after Kids
     * wipes the adult search.
     */
    val settledSearchKey: SearchLoadedKey? = null,
    /** A VIP viewer has everything included, so the chip never shows for them. */
    val isVip: Boolean = false,
    /**
     * App-design audit #37: the server's "did you mean" spelling for the
     * current query, or null when none was offered. The screen renders it
     * as one tappable line; a tap searches for the suggested spelling.
     */
    val didYouMean: String? = null,
    /** Type-ahead titles for the current query; empty when the route is blocked or the server is old. */
    val suggestions: List<SuggestItem> = emptyList(),
    /**
     * Cast/person cards for [peopleQuery] (APK4684: suggest sent
     * `people[]` and the app dropped it — a cast search showed
     * titles only, no person). Kept across submit so the cards
     * stay above the results; [visiblePeople] hides them the
     * moment the query moves on.
     */
    val peopleResults: List<SuggestPerson> = emptyList(),
    /** The query [peopleResults] answers. */
    val peopleQuery: String = "",
    /**
     * Feel-instant S3a/S3c: the titles this device already knows, matching
     * the current query from the local FTS index — painted the moment a
     * keystroke lands, while the server search is still debounced. A tap
     * opens the title on Detail ([SearchViewModel.openLocalResult]
     * resolves it through the server search); only when the server cannot
     * resolve it does the tap fall back to re-running the search. Cleared
     * the moment a server search for the query answers: the server list is
     * the complete answer, and the local rows are its instant preview, not
     * a second list. Kept when the server search fails, so a dead
     * connection still answers from the device.
     */
    val localResults: List<LocalSearchResult> = emptyList(),
    /** The query [localResults] answers — the screen only shows them while it still matches. */
    val localResultsQuery: String = "",
    /**
     * F14 (Batch B): the trending row for the empty state — the server's own
     * "Most versions" order, loaded once per screen. Empty when the route is
     * blocked or the server is old; the empty state simply shows no row
     * then, never an error for a suggestion that failed to load.
     */
    val trending: List<Post> = emptyList(),
    /**
     * Mockup (Nov 2026): the "For you" grid on the discovery
     * page — the catalog's freshest titles, newest first (the same feed as
     * Home's "Recently added" rail). There is no personalised recommendation
     * endpoint, so the label names the freshest rows, not a per-viewer pick;
     * empty when the route fails, and the section simply hides then.
     */
    val recommended: List<Post> = emptyList(),
    /**
     * P1-12 (Nov 2026): the Continue Watching rows for the discovery page
     * — the same resumable titles Home's rail shows, first in the order.
     * Empty for a viewer who never pressed play (or finished everything);
     * the section hides then, exactly like the other discovery sections.
     */
    val continueWatching: List<ResumeTile> = emptyList(),
    /**
     * Search review (Nov 2026), fix 4: true until the first trending +
     * recommended loads settle (success or failure). The discovery page
     * shows section skeletons while this is true and no section has data
     * yet; the empty-state hint waits for it, so the hint only ever means
     * "the catalog really has nothing to show".
     */
    val discoveryLoading: Boolean = true,
    /** True when this page is the server's one-edit-away fallback, not an exact match. */
    val isFuzzy: Boolean = false,
    /**
     * True when the viewer asked to see exact matches only on a fuzzy page.
     * Every row on a fuzzy page is one-edit-away, so exact-only is the empty
     * state — not a second server call.
     */
    val showExactOnly: Boolean = false,
    /**
     * SE-2 (round 2): the filter combinations this install kept, oldest
     * first, capped at [MaxSavedFilters]. The screen renders them as the
     * saved-filter row above the rail; an empty list hides the row.
     */
    val savedFilters: List<SavedSearchFilter> = emptyList(),
    /**
     * MX #7 — Kids Lock: when on, the screen reads through the `visible*`
     * getters below instead of the raw lists. The raw lists stay whole
     * underneath, so turning the mode off restores the full Search with no
     * re-fetch — only the Pager (the filtered results list itself) rebuilds
     * when the flag flips.
     */
    val kidsMode: Boolean = false,
    /** Live offline flag for the cached-screen banner + Retry. */
    val isOffline: Boolean = false,
) {
    /**
     * MX #7 — Kids Lock: recents, suggestions, local rows, trending and
     * recommended are all unvetted for a kid — a recent can name an adult
     * title, a suggestion chip can carry one, a local FTS row has no genre
     * to judge by, and the discovery rails are the raw catalog feed. In
     * kids mode every one of them reads empty, so the screen shows the
     * search box and the filtered results only. The typed results list is
     * filtered separately, in the Pager.
     */
    val visibleRecents: List<String> get() = if (!kidsMode) recents else emptyList()
    /** Saved-filter labels can name adult genres — hidden in Kids. */
    val visibleSavedFilters: List<SavedSearchFilter>
        get() = if (!kidsMode) savedFilters else emptyList()
    /**
     * 3677: firstPageTotal is the UNFILTERED server total. In Kids it
     * promised e.g. "45 results" over an empty vetted page (Gundam) —
     * the count line hides instead of lying; vetted rows speak for
     * themselves.
     */
    val visibleFirstPageTotal: Int get() =
        if (!kidsMode && !filters.anyClientFilterActive) firstPageTotal else 0

    /**
     * 3677 Kids leak: entering Kids wipes the adult search whole — the
     * typed query, its filters/sort, suggestions, local rows and totals.
     * Filtering results alone left the adult query sitting in the field
     * (and a Horror chip selected) over the vetted page. Discovery raw
     * lists stay (visible* already hides them); recents stay stored.
     */
    fun kidsCleared(): SearchUiState = copy(
        kidsMode = true,
        query = "",
        filters = SearchFilters(),
        sort = SearchSort.DEFAULT,
        serverTotal = 0,
        totalCapped = false,
        firstPageTotal = 0,
        hasSearched = false,
        settledSearchKey = null,
        didYouMean = null,
        suggestions = emptyList(),
        peopleResults = emptyList(),
        peopleQuery = "",
        localResults = emptyList(),
        localResultsQuery = "",
        isFuzzy = false,
        showExactOnly = false,
    )
    // Season chips share title+id, differ by season query.
    val visibleSuggestions: List<SuggestItem> get() = if (!kidsMode) suggestions.distinctBy { it.searchQuery.trim().lowercase() } else emptyList()
    /** Person cards only for the query on screen, never in Kids. */
    val visiblePeople: List<SuggestPerson>
        get() = if (!kidsMode && peopleQuery.equals(query.trim(), ignoreCase = true)) {
            peopleResults.distinctBy { it.personKey }
        } else {
            emptyList()
        }
    val visibleLocalResults: List<LocalSearchResult> get() = if (!kidsMode) localResults else emptyList()
    // Revyl 3395 (f6): the newest feed files one film twice ("Bodycam"
    // 2026 twice, "Mcoca" 3x, "Speed Demon" 4x) — twin posts for one
    // work, different row ids — and the sections rendered them raw, so
    // "For you" showed the same poster twice in a row. Both sections
    // read through the dedupe, Trending first, so a title never repeats
    // inside a section or across the two. The raw lists stay whole
    // underneath (kids mode still reads empty, no re-fetch).
    val visibleTrending: List<Post> get() = if (!kidsMode) dedupeDiscoveryRails(trending, recommended).first else emptyList()
    val visibleRecommended: List<Post> get() = if (!kidsMode) dedupeDiscoveryRails(trending, recommended).second else emptyList()
    /**
     * P1-12 + Kids Lock: Continue Watching is the viewer's own history,
     * but in Kids Mode it is filtered exactly like Home's rail — an
     * adult title watched before Kids Mode must not resurface here
     * (this getter used to read straight through, unfiltered).
     * History rows carry no genres, so a bare tile borrows them from
     * the same title in the discovery rails; unknown stays hidden
     * (fail closed), a known kid title shows.
     */
    val visibleContinueWatching: List<ResumeTile>
        get() = if (!kidsMode) continueWatching
        else kidsVisibleContinueTiles(continueWatching, trending + recommended)
    /** A blank query is still a search when a server facet is selected. */
    val hasSearchIntent: Boolean
        // 3849/3956: Anime/Movies/Series chip alone must filter (blank
        // query); only "anime" was counted, so Series/Movies fell back
        // to unfiltered discovery (Movies/Anime rails under Series).
        // kpop is a query preset (it sets the query), not a type.
        get() = query.isNotBlank() || filters.anyServerFilterActive ||
            (filters.type != null && filters.type != "kpop")

    /**
     * Feel-instant S3a/S3c: the local rows are on screen only while they
     * still answer the query in the field — a keystroke cancels the job
     * that wrote them, and the query guard below is the second line, so a
     * stale list can never sit under a newer query.
     */
    val hasLocalResults: Boolean
        get() = visibleLocalResults.isNotEmpty() && localResultsQuery == query.trim()

    val hasActiveFilters: Boolean
        get() = filters.type != null || filters.anyServerFilterActive ||
            filters.anyClientFilterActive || sort != SearchSort.DEFAULT

    /**
     * The filters the "Filtered" pill names: facets and years, never the
     * sort — a different sort order is not a filter, and the pill must not
     * claim the catalog is narrowed when only the ordering changed.
     */
    val hasFacetFilters: Boolean
        get() = filters.type != null || filters.anyServerFilterActive ||
            filters.anyClientFilterActive
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val settingsRepository: ServerSettingsRepository,
    private val syncAccountRepository: SyncAccountRepository,
    /**
     * Feel-instant S3c: the on-device search index. Null in the tests that
     * build this ViewModel by hand — then search stays server-only, exactly
     * as before this slice.
     */
    private val catalogFtsDao: CatalogFtsDao? = null,
    /**
     * P1-12: the Continue Watching sources, same three Home's rail reads.
     * Null in the tests that build this ViewModel by hand — then discovery
     * shows no Continue Watching section, exactly as before this slice.
     */
    private val watchHistoryDao: WatchHistoryDao? = null,
    private val syncedProgressDao: SyncedProgressDao? = null,
    private val favoritesRepository: FavoritesRepository? = null,
    /** Live connectivity; null in hand-built tests (banner stays off). */
    private val connectivityProbe: ConnectivityProbe? = null,
    /** Predictive prewarm mint starter; null in hand-built tests. */
    private val mintWarmStarter: MintWarmStarter? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState = _uiState.asStateFlow()

    /**
     * SR-1 (Dec 2026): a local row the resolve turned into a page. The
     * screen collects this and opens Detail through its own onPostClick —
     * the same door every server row uses — so a local tap lands on the
     * title, not on a second search.
     */
    private val _openPostEvents = MutableSharedFlow<Post>(extraBufferCapacity = 1)
    val openPostEvents: SharedFlow<Post> = _openPostEvents.asSharedFlow()

    private var searchJob: Job? = null
    /** Predictive prewarm pass for the current query/discovery. */
    private var prewarmJob: Job? = null
    private var prewarmKey: String = ""
    /** Giants lane: local-results top-title detail seed pass. */
    private var localPrewarmJob: Job? = null
    private var localPrewarmKey: String = ""

    /**
     * Giants instant lane: a stale speculation pass dies the
     * moment its reason does — query edited, Kids flipped on, or
     * the network dropped — not only when the next results land.
     * In-flight Search mint races are swept with it (offscreen
     * cancel); a completed warm stays on the shelf for its TTL.
     */
    private fun cancelSearchPrewarm(reason: String) {
        prewarmJob?.cancel()
        prewarmJob = null
        prewarmKey = ""
        localPrewarmJob?.cancel()
        localPrewarmJob = null
        localPrewarmKey = ""
        com.raddstream.app.player.recipe.MintWarmStore.cancelSource(
            com.raddstream.app.player.recipe.MintWarmSource.SEARCH,
            reason = reason,
        )
        mintWarmStarter?.cancelQueue(
            com.raddstream.app.player.recipe.MintWarmSource.SEARCH,
        )
    }

    /**
     * Predictive prewarm (24 Dec): while the viewer types / reads
     * results, warm detail + best+2 mint for the top-ranked
     * visible titles so the tap opens Detail with Play ready.
     * Giants lane shape: the pass is capped and parallel by
     * [com.raddstream.app.player.recipe.GiantsPreloadPolicy]
     * (Wi-Fi 12 titles / 3 parallel, mobile 6 / 2 small seed,
     * detail-only 4 / 2) instead of warming every detail-budget
     * title serially and minting past the mint budget. Exact-title
     * and popularity signals rank inside the pass; the gate inside
     * the starter (busy/Data Saver/Battery Saver/panel/metered/
     * offline) still decides whether anything is spent.
     */
    fun prewarmSearchResults(posts: List<Post>, queryKey: String) {
        val starter = mintWarmStarter ?: return
        if (posts.isEmpty() || _uiState.value.kidsMode || _uiState.value.isOffline) return
        val key = queryKey + "|" + posts.take(18).joinToString(",") { prewarmKeyOf(it) }
        if (key == prewarmKey) return
        prewarmKey = key
        prewarmJob?.cancel()
        // No cancelSource here: an append page must keep the
        // visible races; the queue supersede cancels only
        // titles that left the set. A query edit already ran
        // cancelSearchPrewarm at the edit site.
        prewarmJob = viewModelScope.launch {
          // Speculative warm only: a mint/detail throw for the top
          // title (Poison-class) must never kill Search itself.
          try {
            val startedAtMs = System.currentTimeMillis()
            val level = starter.gate()
            val plan = com.raddstream.app.player.recipe.GiantsPreloadPolicy
                .searchPassPlan(starter.onWifi(), level)
            if (plan.titles <= 0 || plan.concurrency <= 0) return@launch
            val candidates = posts.mapIndexed { index, post ->
                com.raddstream.app.player.recipe.PrewarmCandidate(
                    key = prewarmKeyOf(post),
                    surface = com.raddstream.app.player.recipe
                        .PrewarmSurface.SEARCH,
                    rowIndex = index / 3, colIndex = index % 3,
                    posterSizeClass = if (index < 3) 2 else 1,
                    exactMatch = com.raddstream.app.player.recipe
                        .GiantsPreloadPolicy.exactTitleMatch(
                            queryKey, post.title, post.displayTitle,
                        ),
                    popularity = (post.sourceCount ?: 0) +
                        (post.releaseCount ?: 0),
                )
            }
            val byKey = posts.associateBy { prewarmKeyOf(it) }
            val ranked = com.raddstream.app.player.recipe
                .rankPrewarmCandidates(candidates, plan.titles)
                .mapNotNull { byKey[it.key] }
            // Predictive queue (24 Dec follow-up): batch-shelf
            // ranked+surrounding, then bounded detail+mint
            // (Wi-Fi 12/3, mobile 6/2 small seed, saver 2/2,
            // probe-budget admitted). Query edit / append
            // supersedes: offscreen races cancel, visible
            // races and 60 s warmed titles spend nothing twice.
            starter.queueWarmPosts(
                posts = ranked,
                source = com.raddstream.app.player.recipe
                    .MintWarmSource.SEARCH,
                totalTitles = plan.titles,
                mintTitles = plan.titles,
                batchPosts = (ranked + posts)
                    .distinctBy { prewarmKeyOf(it) },
            ) { warmed, mintWarmed ->
                Log.i(
                    "GiantsPrewarm",
                    "surface=search titles=" + ranked.size +
                        " warmed=" + warmed +
                        " mintWarmed=" + mintWarmed +
                        " concurrency=" + plan.concurrency +
                        " seedBudgetBytes=" + plan.seedBudgetBytes +
                        " ms=" + (System.currentTimeMillis() -
                            startedAtMs),
                )
            }
          } catch (ex: CancellationException) {
            throw ex
          } catch (_: Exception) {
            // Warm failed; the tap path resolves for real.
          }
        }
    }

    /**
     * Giants instant lane, local half: the instant FTS rows land
     * before the server page, but a local row carries no id, so
     * only the top row is resolved (the same cached resolve a tap
     * makes) and its detail seeded — one small JSON, no mint race
     * to duplicate when the server pass lands and mints with the
     * detail already cached. Kids/offline/busy spend nothing: the
     * starter gate is read before the resolve call, and a query
     * edit cancels the pass.
     */
    private fun prewarmLocalTop(results: List<LocalSearchResult>, query: String) {
        val starter = mintWarmStarter ?: return
        val top = results.firstOrNull() ?: return
        if (_uiState.value.kidsMode || _uiState.value.isOffline) return
        val key = query + "|" + top.title + "|" + (top.year ?: 0)
        if (key == localPrewarmKey) return
        localPrewarmKey = key
        localPrewarmJob?.cancel()
        localPrewarmJob = viewModelScope.launch {
          try {
            val startedAtMs = System.currentTimeMillis()
            if (starter.gate() ==
                com.raddstream.app.player.recipe.PrewarmLevel.NONE
            ) return@launch
            if (query != _uiState.value.query.trim()) return@launch
            val post = resolveLocalTitle(top) ?: return@launch
            if (!isActive || query != _uiState.value.query.trim() ||
                _uiState.value.kidsMode
            ) return@launch
            catalogRepository.rememberPost(post)
            val region = runCatching {
                settingsRepository.userRegion.first()
            }.getOrDefault(com.raddstream.app.data.UserRegion.DEFAULT)
            catalogRepository.prefetchDetailFor(
                post,
                audio = detailWarmAudio(region),
                warm = true,
            )
            Log.i(
                "GiantsPrewarm",
                "surface=search-local titles=1 concurrency=1" +
                    " seedBudgetBytes=" +
                    com.raddstream.app.player.recipe.GiantsPreloadPolicy
                        .DETAIL_SEED_BYTES_PER_TITLE +
                    " ms=" + (System.currentTimeMillis() - startedAtMs),
            )
          } catch (ex: CancellationException) {
            throw ex
          } catch (_: Exception) {
            // Instant-row seed failed; search itself continues.
          }
        }
    }

    private var suggestJob: Job? = null
    private var localSearchJob: Job? = null

    /** Latest local-row resolve only: a second tap supersedes the first. */
    private var localResolveJob: Job? = null

    /** 1531: identity of the in-flight local resolve, for same-row dedupe. */
    private var localResolveKey: String? = null

    /**
     * Feel-instant S6: the search the Pager is built for. A new value means
     * a new PagingSource — and `flatMapLatest` cancels the old source's
     * in-flight loads, so a superseded search can never append its rows
     * onto the new search's list (Issue 6, the class the old `loadMore`
     * guarded by hand). Null is "no search": a blank query, or a pasted
     * address the catalog has nothing to say about.
     */
    private val searchParams = MutableStateFlow<SearchParams?>(null)

    /**
     * Feel-instant S6: the results list is a Pager, not a hand-rolled page
     * loop. The screen collects this with `collectAsLazyPagingItems()` and
     * pages it with the S5 skeletons as placeholders; the ViewModel only
     * owns the search that built it and the totals the first page reports.
     * Each params value builds its own Pager; the whole chain is
     * cachedIn this scope (below), so rotation and returning from
     * Detail resume the loaded pages instead of re-fetching page 1.
     */
    val pagingData: Flow<PagingData<Post>> = combine(
        searchParams.filterNotNull(),
        // MX #7 — Kids Lock: the mode rides the Pager, so flipping it
        // rebuilds the results from page 1 with the filter on — a search
        // in progress never keeps serving unfiltered rows.
        settingsRepository.kidsModeActive,
        settingsRepository.panelControl,
    ) { params, kids, panel -> Triple(params, kids, panel.searchResultLimit) }
        // panelControl re-emits on any DataStore write; an unchanged
        // triple must not rebuild the Pager and repeat the search call.
        .distinctUntilChanged()
        .flatMapLatest { (params, kids, pageSize) ->
            Pager(
                config = catalogPagingConfig(pageSize),
                pagingSourceFactory = {
                    // The generation this source belongs to: a fresh search
                    // scheduled while its first page is in flight supersedes
                    // it, and the meta callback below refuses a superseded
                    // source's write (Issue 6, same stale-write class as the
                    // old scheduleSearch/loadMore guards).
                    val generation = searchGeneration
                    CatalogPagingSource(
                        // Lane A one-door parity (26 Dec 2026): v2 search
                        // matches cast + industry exactly like v1
                        // (live-proved same ids/total), so industry no
                        // longer forces v1 and an answered empty v2 page
                        // is final (DYM included). Only includedOnly
                        // stays v1: v2 has no free-only filter, and a
                        // locked title must never ride the v2 door.
                        v2AuthoritativeEmpty = true,
                        firstPageV2TimeoutMs = SEARCH_FIRST_PAGE_V2_TIMEOUT_MS,
                        firstPageTotalTimeoutMs = SEARCH_FIRST_PAGE_TOTAL_TIMEOUT_MS,
                        loadV2 = if (params.filters.includedOnly) {
                            null
                        } else {
                            { cursor, limit ->
                                withTimeoutOrNull(SEARCH_LOAD_TIMEOUT_MS) { catalogRepository.searchWorksV2(
                                    query = params.query,
                                    sort = effectiveSearchWireSort(params.query, params.sort),
                                    limit = limit,
                                    cursor = cursor,
                                    type = effectiveSearchType(params.filters.type),
                                    genres = params.filters.genre.wireValue?.let { listOf(it) },
                                    industries = params.filters.industry.wireValues.takeIf { it.isNotEmpty() },
                                    network = params.filters.network.wireValue,
                                    qualities = params.filters.quality.wireValue?.let { listOf(it) },
                                    languages = params.filters.language.wireValue?.let { listOf(it) },
                                ).also { page ->
                                    // First page only: an append page
                                    // warming itself would cancel the
                                    // first page's races (offscreen
                                    // sweep) for titles nobody sees yet.
                                    if (cursor == null) {
                                        page?.posts?.let {
                                            prewarmSearchResults(it, params.query)
                                        }
                                    }
                                } }
                            }
                        },
                        loadV1 = { page, limit ->
                            withTimeoutOrNull(SEARCH_LOAD_TIMEOUT_MS) { catalogRepository.getPosts(
                                query = params.query,
                                type = effectiveSearchType(params.filters.type),
                                industry = params.filters.industry.wireValue,
                                network = params.filters.network.wireValue,
                                genre = params.filters.genre.wireValue,
                                language = params.filters.language.wireValue,
                                quality = params.filters.quality.wireValue,
                                sort = effectiveSearchWireSort(params.query, params.sort),
                                freeOnly = params.filters.includedOnly.takeIf { it },
                                page = page,
                                limit = limit,
                            ).also { response ->
                                if (page == 1) {
                                    prewarmSearchResults(response.results, params.query)
                                } } } ?: throw IllegalStateException("search timeout")
                        },
                        onPageMeta = { meta -> onPageMeta(params, generation, meta) },
                        onFirstPageError = { onFirstPageError(params, generation) },
                    )
                },
            ).flow
                // MX #7 — Kids Lock: the page filter. The source still pages
                // the server's list; only kid-appropriate rows reach the
                // screen. The server already hides flagged rows on fresh
                // reads, so this is the second layer — the genre rule.
                .map { data -> if (kids) data.filter { KidsLock.isKidAppropriate(it) } else data }
        }
        // cachedIn OUTSIDE flatMapLatest: inside, returning from Detail
        // re-collected a cold combine, built a brand-new Pager and the
        // list rebuilt from page 1. Outside, the last PagingData (with
        // its loaded pages) replays to the returning screen, while a
        // query/filter/kids change still switches to a fresh Pager via
        // flatMapLatest above.
        .cachedIn(viewModelScope)

    /**
     * Session 158 (S5): what the identical-search skip reads — whether the
     * current search's first page landed with rows, and whether it failed.
     * The meta/error callbacks maintain both; a failed search leaves
     * nothing to dedupe against, so a retry after an error always re-asks.
     */
    private var hasFirstPageResults: Boolean = false
    private var firstPageFailed: Boolean = false

    /**
     * Feel-instant S3b: the last server suggestions, kept so the local job
     * can merge them under the instant ones — and the query they answer,
     * so a stale server batch never rides under a newer query's locals.
     */
    private var lastServerSuggestions: List<SuggestItem> = emptyList()
    private var lastServerSuggestionsQuery: String = ""

    /** F14 (Batch B): the trending load runs once per ViewModel, not per recomposition. */
    private var trendingRequested = false

    /** Mockup (Nov 2026): the recommended load runs once per ViewModel, like trending. */
    private var recommendedRequested = false

    /** Search review (Nov 2026), fix 4: the two discovery loads, settled or not. */
    private var trendingSettled = false
    private var recommendedSettled = false

    /**
     * Search review (Nov 2026), fix 4: one discovery section has answered
     * (success or failure — a dead route settles too). The page stops
     * loading when both have answered.
     */
    private fun markDiscoverySettled(trending: Boolean) {
        if (trending) trendingSettled = true else recommendedSettled = true
        _uiState.update { it.copy(discoveryLoading = discoveryLoading(trendingSettled, recommendedSettled)) }
    }

    @Volatile private var panelPersonsEnabled: Boolean = true
    init {
        viewModelScope.launch {
            settingsRepository.panelControl.collect { panel ->
                panelPersonsEnabled = panel.searchPersonsEnabled
                if (!panelPersonsEnabled) {
                    _uiState.update {
                        it.copy(peopleResults = emptyList(), peopleQuery = "")
                    }
                }
            }
        }
        connectivityProbe?.let { probe ->
            viewModelScope.launch {
                probe.observe().collect { networkClass ->
                    if (networkClass == NetworkClass.NONE) {
                        cancelSearchPrewarm("offline")
                    }
                    _uiState.update { it.copy(isOffline = networkClass == NetworkClass.NONE) }
                }
            }
        }
        // The rail is a history, not a session scratch pad: hydrate from the persisted list
        // and keep following it, so a second device state (e.g. a reset) cannot leave the
        // screen showing queries the store no longer holds.
        viewModelScope.launch {
            settingsRepository.searchRecents.collect { stored ->
                _uiState.update { it.copy(recents = stored) }
            }
        }
        // SE-2 (round 2): the kept filter combinations, same pattern as
        // recents — hydrate from the persisted encoded list and keep
        // following it. An entry that no longer decodes is dropped here,
        // never applied as a guess.
        viewModelScope.launch {
            settingsRepository.savedSearchFilters.collect { encoded ->
                _uiState.update { it.copy(savedFilters = encoded.mapNotNull(::decodeSavedSearchFilter)) }
            }
        }
        // MX #7 — Kids Lock: one flag from DataStore. Flipping it only
        // flips the flag — the raw lists stay whole underneath, so the
        // screen re-reads through the `visible*` getters with no re-fetch,
        // while the Pager above rebuilds with the filter on.
        viewModelScope.launch {
            settingsRepository.kidsModeActive.collect { active ->
                if (active && !_uiState.value.kidsMode) {
                    // 3677: adult query/results must not leak into Kids.
                    searchJob?.cancel()
                    suggestJob?.cancel()
                    localSearchJob?.cancel()
                    cancelSearchPrewarm("kids")
                    searchParams.value = null
                    lastCompletedSearch = null
                    hasFirstPageResults = false
                    firstPageFailed = false
                    _uiState.update { it.kidsCleared() }
                } else {
                    _uiState.update { it.copy(kidsMode = active) }
                }
            }
        }
        viewModelScope.launch {
            // Null entitlement is "not loaded yet", not "free": the chip
            // shows until the account answers, because hiding it for a
            // free viewer would cost them the filter, while a VIP viewer
            // sees it vanish the moment their tier loads.
            syncAccountRepository.entitlement.collect { entitlement ->
                _uiState.update { it.copy(isVip = entitlement.entitledNow()) }
            }
        }
        // F14 (Batch B): the empty state's trending row, loaded once. A
        // failure leaves the row empty — a suggestion that failed to load
        // is not a search that failed, and the screen must not say so.
        viewModelScope.launch {
            if (trendingRequested) return@launch
            trendingRequested = true
            // Frame-audit S2 (29 Nov 2026): the trending load times out
            // after 8 s — the skeleton used to hang on OkHttp's 15 s read
            // timeout. A timeout settles like a failure: the section hides
            // instead of spinning forever.
            runCatching { withTimeoutOrNull(8_000) { catalogRepository.getTrending(limit = 10) } }
                .onSuccess { page -> page?.let { _uiState.update { it.copy(trending = page.results) } } }
            markDiscoverySettled(trending = true)
        }
        // Mockup (Nov 2026): the "For you" grid, loaded once.
        // The freshest titles, newest first — the same feed as Home's
        // "Recently added" rail. A failure leaves the grid empty and the
        // section hides; a recommendation that failed to load is not a
        // search that failed.
        viewModelScope.launch {
            if (recommendedRequested) return@launch
            recommendedRequested = true
            // Frame-audit S2: same 8 s bound as trending — a timed-out
            // "For you" settles and the section hides, never spins.
            runCatching {
                withTimeoutOrNull(8_000) {
                    catalogRepository.getPosts(sort = SearchSort.NEWEST.wireValue, page = 1, limit = 18)
                }
            }.onSuccess { page -> page?.let { _uiState.update { it.copy(recommended = page.results) } } }
            markDiscoverySettled(trending = false)
        }
        // P1-12: Continue Watching for the discovery page — the same merge
        // Home's rail reads (local history + synced progress, minus refused
        // rows), so the section shows the same titles Home resumes. The
        // screen never removes from here: removal (with Undo) lives on
        // Home's rail, and this section is a way back into a title, not a
        // second ledger. Null DAOs mean a hand-built ViewModel (tests) —
        // then the section simply stays empty.
        observeContinueWatching()
    }

    /**
     * P1-12: the Continue Watching merge, copied from HomeViewModel's
     * observeContinueWatching — the two rails must agree on what is
     * resumable, so they read the same three flows through the same merge
     * and the same adult-policy filter. The only difference is the tail:
     * Home also kicks "Because you watched" and "For you" refreshes off
     * the first tile; Search has no such dependents, so it only stores
     * the rows.
     */
    private fun observeContinueWatching() {
        val historyDao = watchHistoryDao ?: return
        val progressDao = syncedProgressDao ?: return
        val favorites = favoritesRepository ?: return
        viewModelScope.launch {
            combine(
                historyDao.observeRecent(WatchHistoryMerge.DEFAULT_LIMIT * 2),
                progressDao.observeRecent(WatchHistoryMerge.DEFAULT_LIMIT * 2),
                favorites.observeRefusedIds(),
            ) { local, synced, refused ->
                AdultPolicy.listableRows(
                    rows = WatchHistoryMerge.merge(local, synced),
                    flagOf = { null },
                    refusedOf = { it.postId in refused },
                )
            }
                // 1-23: a corrupt Room DB throws on the first query — a
                // torn file must empty the rail, never crash the launch.
                .catch { emit(emptyList()) }
                .collect { rows ->
                    val items = rows.mapNotNull { ResumeTile.of(it) }
                    _uiState.update { it.copy(continueWatching = items) }
                }
        }
    }

    fun onQueryChanged(query: String) {
        // Mockup (Nov 2026): editing the query releases the KPOP preset —
        // the pill names a search for "kpop", not a filter that follows
        // the text. The preset only holds while the query still is "kpop".
        val type = if (!query.trim().equals("kpop", ignoreCase = true) &&
            _uiState.value.filters.type == "kpop"
        ) {
            null
        } else {
            _uiState.value.filters.type
        }
        if (query != _uiState.value.query) cancelSearchPrewarm("query-change")
        _uiState.update { it.copy(query = query, filters = it.filters.copy(type = type), hasSearched = false, firstPageTotal = 0, serverTotal = 0, isFuzzy = false, didYouMean = null, suggestions = emptyList(), peopleResults = emptyList(), peopleQuery = "") }
        // Single debounce: the field already waited out its pause before
        // notifying (SEARCH_FIELD_DEBOUNCE_MS), so search + suggest fire
        // now — a second VM delay only stacked 150 ms of dead time on
        // every query (250 + 150). Filter/sort taps still debounce in
        // scheduleSearch to coalesce rapid chip toggles.
        scheduleSearch(immediate = true)
        scheduleSuggest(immediate = true)
        // Feel-instant S3a/S3c: the local index answers at once, no
        // debounce — the server call above still waits out its own.
        scheduleLocalSearch()
    }

    /**
     * Records the submitted query and forces an immediate search.
     * 3864: [submitted] is the FIELD's text at Enter — with the query
     * debounced, the VM copy may still be a prefix (Gr), and reading
     * it recorded/collapsed to that prefix with no recent for Grey.
     * Recents record submitted searches only, never typed prefixes.
     */
    fun submitCurrentQuery(submitted: String? = null) {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("search", "submit")
        // 3872: an explicit blank submit is blank — never fall back to
        // the VM's lagging prefix and record it as a recent.
        val text = if (submitted != null) submitted.trim() else _uiState.value.query
        // A suggest still in flight must not repaint chips after Enter.
        // Person cards for this exact query stay above the results;
        // a submitted person name with no cards yet fetches them now
        // (bounded + cached in the repository, never a 25 s hang).
        val peopleReady = _uiState.value.peopleQuery == text.trim()
        suggestJob?.cancel()
        _uiState.update { it.copy(query = text, suggestions = emptyList()) }
        if (!peopleReady) scheduleSuggest(immediate = true, peopleOnly = true)
        // A pasted address is not a title: it never joins the recents rail.
        if (classifyPastedText(text) == PastedText.NotAUrl) {
            recordRecent(text)
        }
        scheduleSearch(immediate = true)
    }

    fun runRecent(query: String) {
        val peopleReady = _uiState.value.peopleQuery == query.trim()
        suggestJob?.cancel()
        _uiState.update { it.copy(query = query, queryEpoch = it.queryEpoch + 1, suggestions = emptyList()) }
        recordRecent(query)
        scheduleSearch(immediate = true)
        if (!peopleReady) scheduleSuggest(immediate = true, peopleOnly = true)
    }

    /** A suggestion is a title to search for, not a page to open: the id it carries is a work id. */
    fun runSuggestion(title: String) {
        suggestJob?.cancel()
        // 3856: recents are SUBMITTED searches only — a suggestion tap
        // must not pollute Recent searches with a title the viewer never
        // submitted (same for did-you-mean / local-row fallback).
        _uiState.update { it.copy(query = title, queryEpoch = it.queryEpoch + 1, suggestions = emptyList()) }
        scheduleSearch(immediate = true)
    }

    /**
     * 3856: an external query that is not a submitted search (actor tap
     * landing on Search). Explicit epoch set so the field adopts it;
     * never recorded in recents.
     */
    fun runExternalQuery(query: String) {
        val peopleReady = _uiState.value.peopleQuery == query.trim()
        suggestJob?.cancel()
        _uiState.update { it.copy(query = query, queryEpoch = it.queryEpoch + 1, suggestions = emptyList()) }
        scheduleSearch(immediate = true)
        if (!peopleReady) scheduleSuggest(immediate = true, peopleOnly = true)
    }

    /**
     * 3856: explicit clear (back / "Search another title") — epoch set
     * so the field empties. Typing deletes to empty through
     * [onQueryChanged] and never bumps the epoch, so backspacing can
     * never reseed/strand the field mid-edit.
     */
    fun clearQuery() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("search", "clear")
        suggestJob?.cancel()
        localSearchJob?.cancel()
        searchJob?.cancel()
        // Checker 5085 search-query-clear: clearing must drop the
        // completed-search dedupe too — retyping the same query
        // after a clear was skipped as "identical" over a blank
        // list. Totals/verdicts clear with the query, same frame.
        lastCompletedSearch = null
        firstPageFailed = false
        hasFirstPageResults = false
        _uiState.update {
            it.copy(
                query = "",
                queryEpoch = it.queryEpoch + 1,
                suggestions = emptyList(),
                peopleResults = emptyList(),
                peopleQuery = "",
                localResults = emptyList(),
                localResultsQuery = "",
                hasSearched = false,
                serverTotal = 0,
                firstPageTotal = 0,
                totalCapped = false,
                isFuzzy = false,
                showExactOnly = false,
                didYouMean = null,
            )
        }
        scheduleSearch(immediate = true)
    }

    /**
     * MM UI/UX top-10 #7 — Surprise me: a random pick from the discovery
     * pool (Trending now + For you), opened straight on Detail. The
     * reference site picks server-side (`POST /api/discover`, surprise
     * mode, one item); this app has no discover endpoint, so the pick
     * comes from the lists the screen already loaded — same delight, no
     * new route. Null when the pool is empty, so the button hides then
     * instead of promising a pick it cannot make. The [random] parameter
     * exists so a test can seed the pick; callers pass nothing.
     */
    fun surprisePick(random: Random = Random.Default): Post? =
        surprisePickFrom(
            // Revyl 3395 (f6): the pool is the deduped discovery the
            // screen shows — the raw lists hold twin rows for one film,
            // so a distinctBy-id pool could still pick the same title
            // twice in a row. The visible lists are also kids-gated,
            // so the pick never draws from a list the screen hides.
            (_uiState.value.visibleTrending + _uiState.value.visibleRecommended),
            random,
        )

    /**
     * SR-1 (Dec 2026): an "On this device" row IS a page to open. The
     * local index carries no id — by design, it is only ever a title to
     * search for — so the tap resolves the title through the same lookup
     * the server search uses ([CatalogRepository.searchWorksV2], v1 as the
     * fallback, exactly the order the PagingSource tries them) and opens
     * the exact-title match on Detail. The resolve is query-only, not
     * filtered: the viewer tapped a title they already saw, and a filter
     * that excludes it must not strand the tap. When the server cannot
     * resolve it — offline, or the index outlived the title — the tap
     * falls back to the old behaviour and re-runs the search for it, so a
     * local row never goes dead.
     */
    fun openLocalResult(result: LocalSearchResult) {
        // Double-tap / two rows tapped in flight used to launch two
        // resolves and emit two Detail opens (duplicate Detail stack),
        // and a resolve landing after the viewer edited or cleared the
        // query opened Detail over the new search. Latest tap wins,
        // and the answer is dropped if the query moved on meanwhile.
        val queryAtTap = _uiState.value.query
        // 1531: re-tapping the SAME row while its resolve is in
        // flight used to cancel and restart the resolve, so under
        // background load repeated taps could keep it from ever
        // landing — the row looked inert. Same row + same query
        // joins the running resolve; a different row still wins.
        val resolveKey = localResolveKey(result, queryAtTap)
        if (localResolveJob?.isActive == true && localResolveKey == resolveKey) return
        localResolveKey = resolveKey
        localResolveJob?.cancel()
        localResolveJob = viewModelScope.launch {
            val match = try {
                resolveLocalTitle(result)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                null
            }
            if (!isActive || _uiState.value.query != queryAtTap) return@launch
            if (match != null) {
                _openPostEvents.emit(match)
            } else {
                runSuggestion(result.title)
            }
        }
    }

    private suspend fun resolveLocalTitle(result: LocalSearchResult): Post? {
        val posts = catalogRepository.searchWorksV2(query = result.title, limit = LOCAL_SEARCH_LIMIT)
            ?.posts
            ?: runCatching {
                catalogRepository.getPosts(query = result.title, page = 1, limit = LOCAL_SEARCH_LIMIT)
            }.getOrNull()?.results
            ?: return null
        return resolveLocalMatch(posts, result.title, result.year)
    }

    /** Show only exact matches on a fuzzy page (the empty state — every fuzzy row is one-edit-away). */
    fun showExactOnly() {
        _uiState.update { it.copy(showExactOnly = true) }
    }

    /** Back to the close matches on a fuzzy page. */
    fun showCloseMatches() {
        _uiState.update { it.copy(showExactOnly = false) }
    }

    /**
     * Mockup (Nov 2026): one recent's × — drop that row from the history
     * and persist the shorter list; the store's flow echoes it back.
     */
    /** MovieBox Recent header Clear: drop every recent at once. */
    fun clearRecents() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("search", "recents-clear")
        if (_uiState.value.recents.isEmpty()) return
        _uiState.update { it.copy(recents = emptyList()) }
        viewModelScope.launch {
            runCatching { settingsRepository.saveSearchRecents(emptyList()) }
        }
    }

    fun removeRecent(query: String) {
        val next = _uiState.value.recents.filterNot { it == query }
        if (next == _uiState.value.recents) return
        _uiState.update { it.copy(recents = next) }
        viewModelScope.launch {
            // Search-crash fix (2026-11-28): a DataStore write failure must
            // never escape this launch uncaught — it kills the process
            // ("Radd keeps stopping"). The rail is already updated; a failed
            // persist is a silent retry-next-time, never a crash.
            runCatching { settingsRepository.saveSearchRecents(next) }
        }
    }

    /**
     * Nav-arg entry (Home chip / actor tap): query + genre + industry +
     * language land in ONE state write and ONE immediate search. Calling
     * runExternalQuery + selectGenre + selectIndustry + selectLanguage
     * in sequence fired an immediate search for the bare query, then a
     * second debounced search once the facets landed — two server
     * searches (and a wrong-results flash) for one tap.
     */
    fun applyInitialSearch(
        query: String?,
        genre: GenreFilter?,
        industry: IndustryFilter?,
        language: LanguageFilter?,
        network: NetworkFilter? = null,
    ) {
        if (query.isNullOrBlank() && genre == null && industry == null && language == null && network == null) return
        suggestJob?.cancel()
        _uiState.update {
            it.copy(
                query = query?.takeIf { q -> q.isNotBlank() } ?: it.query,
                queryEpoch = if (!query.isNullOrBlank()) it.queryEpoch + 1 else it.queryEpoch,
                suggestions = emptyList(),
                filters = it.filters.copy(
                    genre = genre ?: it.filters.genre,
                    industry = industry ?: it.filters.industry,
                    language = language ?: it.filters.language,
                    network = network ?: it.filters.network,
                ),
            )
        }
        scheduleSearch(immediate = true)
    }

    fun selectType(type: String?) {
        if (_uiState.value.filters.type == type) return
        // Mockup (Nov 2026): "kpop" is a query preset, not a content_type —
        // the server has no K-pop facet (no genre/music key, and an unknown
        // genre is silently ignored — proven live 2026-11-15: genre=music
        // answered 207,919 rows, the unfiltered total). The pill runs a real
        // title search for "kpop" (2 titles live), so the query becomes
        // "kpop" with the tap; the fetch sites send type=null for it via
        // [effectiveSearchType], because content_type='kpop' would answer
        // zero rows. Editing the query releases the preset ([onQueryChanged]).
        val query = if (type == "kpop") "kpop" else _uiState.value.query
        // Owner 24 Dec swipe tabs: Asian/Chinese/Japanese/Netflix/
        // Amazon are tab presets over industry/network metadata, not
        // content types. Selecting one sets that facet; leaving a
        // preset for Movies/Series/Anime clears only the preset facet,
        // never a sheet choice made outside a preset.
        val preset = tabPresetFilters(type)
        val wasPreset = tabPresetFilters(_uiState.value.filters.type) != null
        _uiState.update {
            it.copy(
                filters = it.filters.copy(
                    type = type,
                    industry = preset?.first ?: if (wasPreset) IndustryFilter.ALL else it.filters.industry,
                    network = preset?.second ?: if (wasPreset) NetworkFilter.ALL else it.filters.network,
                ),
                query = query,
                queryEpoch = if (type == "kpop") it.queryEpoch + 1 else it.queryEpoch,
            )
        }
        scheduleSearch()
    }

    fun selectNetwork(network: NetworkFilter) {
        if (_uiState.value.filters.network == network) return
        _uiState.update { it.copy(filters = it.filters.copy(network = network)) }
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun selectIndustry(industry: IndustryFilter) {
        if (_uiState.value.filters.industry == industry) return
        _uiState.update { it.copy(filters = it.filters.copy(industry = industry)) }
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun selectGenre(genre: GenreFilter) {
        // Kids: a deny genre is never selectable, however it was reached
        // (saved filter, facet door, stale chip).
        if (_uiState.value.kidsMode && genre !in KidsSafeGenreFilters) return
        if (_uiState.value.filters.genre == genre) return
        _uiState.update { it.copy(filters = it.filters.copy(genre = genre)) }
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun selectQuality(quality: QualityFilter) {
        if (_uiState.value.filters.quality == quality) return
        _uiState.update { it.copy(filters = it.filters.copy(quality = quality)) }
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun selectLanguage(language: LanguageFilter) {
        if (_uiState.value.filters.language == language) return
        _uiState.update { it.copy(filters = it.filters.copy(language = language)) }
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun setIncludedOnly(includedOnly: Boolean) {
        if (_uiState.value.filters.includedOnly == includedOnly) return
        _uiState.update { it.copy(filters = it.filters.copy(includedOnly = includedOnly)) }
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun setSort(sort: SearchSort) {
        if (_uiState.value.sort == sort) return
        _uiState.update { it.copy(sort = sort) }
        // Sort is a server ordering, so re-fetch instead of reordering only the
        // rows this device happens to hold.
        scheduleSearch(immediate = true) // APK4625: a pill tap answers at once, no debounce wait
    }

    fun setYearRange(from: Int?, to: Int?) {
        // The year range is a client-side filter over the rows the Pager
        // already holds: the screen re-groups the loaded snapshot when the
        // range moves, so this is a state write only — no refetch, no
        // re-group here (the old `recompute()` did the grouping in the
        // ViewModel; S6 moved it to the screen, next to the snapshot).
        val (lo, hi) = normalizeYearRange(from, to)
        _uiState.update { it.copy(filters = it.filters.copy(yearFrom = lo, yearTo = hi)) }
    }

    /**
     * Clear every filter, including the Type chip: the empty state's "Clear
     * filters" button and the sheet's "Reset" both call this, and a reset
     * that keeps the type re-runs the same filtered search — the button
     * looks dead (Samsung RTL retest, Issue 6: Series stayed on, so the
     * list stayed at "No matches"). The sort resets too, for the same
     * reason: a "clear" that keeps a non-default sort is not a clear.
     */
    fun resetFilters() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("search", "filters-reset")
        _uiState.update {
            it.copy(
                filters = SearchFilters(),
                sort = SearchSort.DEFAULT,
            )
        }
        scheduleSearch(immediate = true)
    }

    /** Clear (field × / pinned All) resets everything: query (incl. the
     *  K-Pop preset word), suggestions, local rows, filters and sort. */
    fun clearSearchAndFilters() {
        suggestJob?.cancel()
        localSearchJob?.cancel()
        searchJob?.cancel()
        lastCompletedSearch = null
        firstPageFailed = false
        hasFirstPageResults = false
        _uiState.update {
            it.copy(
                query = "",
                queryEpoch = it.queryEpoch + 1,
                suggestions = emptyList(),
                peopleResults = emptyList(),
                peopleQuery = "",
                localResults = emptyList(),
                localResultsQuery = "",
                hasSearched = false,
                serverTotal = 0,
                firstPageTotal = 0,
                totalCapped = false,
                isFuzzy = false,
                showExactOnly = false,
                didYouMean = null,
                filters = SearchFilters(),
                sort = SearchSort.DEFAULT,
            )
        }
        scheduleSearch(immediate = true)
    }

    /**
     * SE-2 (round 2): keep the current combination as a one-tap row above
     * the results. No-op while nothing is active (there is nothing to
     * keep) and when this exact combination is already saved. At the cap
     * the oldest goes, so the newest save always lands. The store's flow
     * echoes the list back; the init collect decodes it into state.
     */
    fun saveCurrentFilters() {
        val current = _uiState.value
        if (!current.hasActiveFilters) return
        val saved = SavedSearchFilter.from(current.filters, current.sort)
        val existing = current.savedFilters
        if (existing.any { it.encoded == saved.encoded }) return
        val next = (existing + saved).takeLast(MaxSavedFilters)
        _uiState.update { it.copy(savedFilters = next) }
        viewModelScope.launch {
            // Search-crash fix (2026-11-28): a DataStore write failure must
            // never escape this launch uncaught — it kills the process.
            // The chip row is already updated; a failed persist is a silent
            // retry-next-time, never a crash.
            runCatching { settingsRepository.saveSavedSearchFilters(next.map { it.encoded }) }
        }
    }

    /**
     * SE-2: re-apply a kept combination — the filters, the sort, and a
     * fresh search for them. The query is untouched: a saved filter scopes
     * the search, it does not restate it.
     */
    fun applySavedFilter(saved: SavedSearchFilter) {
        if (_uiState.value.kidsMode) return
        _uiState.update { it.copy(filters = saved.filters, sort = saved.sort) }
        scheduleSearch()
    }

    /** SE-2: one saved filter's × — drop it and persist the shorter list. */
    fun removeSavedFilter(saved: SavedSearchFilter) {
        val next = _uiState.value.savedFilters.filterNot { it == saved }
        if (next == _uiState.value.savedFilters) return
        _uiState.update { it.copy(savedFilters = next) }
        viewModelScope.launch {
            // Search-crash fix (2026-11-28): same guard as saveCurrentFilters
            // — a failed DataStore write must never kill the process.
            runCatching { settingsRepository.saveSavedSearchFilters(next.map { it.encoded }) }
        }
    }

    /**
     * Monotonic id of the latest scheduled search. A search job that is no
     * longer the latest must never write results: `Job.cancel()` only takes
     * effect at the next suspension point, so a job whose network call
     * already returned keeps running through its (non-suspending) write —
     * and a slow earlier search then overwrites the newer one's list.
     * That is the Samsung RTL retest's Issue 6 flip: the same query with
     * the Series filter answered 1 result once and "No matches" on
     * repeats, and a tap on the result card was followed by the stale
     * job landing and the list going empty — the order the two in-flight
     * searches finished in decided what the viewer saw. Every write
     * below is gated on still being the latest generation — and so is
     * every write a PagingSource reports back ([onPageMeta],
     * [onFirstPageError]): a superseded source's first page must never
     * write totals over the newer search's list, the same stale-write
     * class as the old search job.
     */
    private var searchGeneration = 0

    /**
     * Session 158 (S5): the last search whose results are on screen, if
     * any — the dedupe key [scheduleSearch] compares a re-submit against,
     * so an identical search is never fetched twice. Cleared when a search
     * fails, so a retry after an error always re-asks.
     */
    private var lastCompletedSearch: CompletedSearchKey? = null

    /**
     * Feel-instant S6: what a loaded page reports back. The PagingSource
     * calls this on every page it serves; the first page also completes
     * the search (recent, dedupe key, local-rows clear). Generation-gated
     * (Issue 6): a superseded search's source must never write totals over
     * the newer search's list — `flatMapLatest` cancels its loads, but a
     * page whose network call already returned still runs its callback, so
     * the gate is the second line, same as the old search job's writes.
     *
     * The list error itself is NOT written here: the screen reads it from
     * the PagingData's `loadState` (refresh Error → the full error state,
     * append Error → the inline retry row), so there is no ViewModel error
     * flag to strand. This callback only maintains the totals and the
     * identical-search skip's inputs.
     */
    private fun onPageMeta(params: SearchParams, generation: Int, meta: CatalogPageMeta) {
        if (generation != searchGeneration) return
        if (meta.isFirstPage) {
            // The server answered: the local rows were its instant preview,
            // not a second list — and the search is the one on screen now.
            lastCompletedSearch = CompletedSearchKey(params.query, params.filters, params.sort)
            firstPageFailed = false
            hasFirstPageResults = meta.loadedCount > 0
            // 3849: no recordRecent here — debounced prefixes (B/Ba/Ban…)
            // polluted recents. Recents record on submit/suggestion/recent tap.
        }
        _uiState.update {
            it.copy(
                // v2's totalEstimate can be null; then the total is however
                // many rows have loaded so far, which the meta reports on
                // every page — without the per-page report the count line
                // would freeze at the first page's size while the list kept
                // growing past it.
                serverTotal = meta.totalEstimate ?: meta.loadedCount,
                totalCapped = meta.totalCapped,
                // SR-3: the count line's total is pinned to the first page
                // only — an append must never move it.
                firstPageTotal = if (meta.isFirstPage) {
                    meta.totalEstimate ?: meta.loadedCount
                } else {
                    it.firstPageTotal
                },
                // The fuzzy flag and the suggestion ride only on the first
                // page: an append's v1 page carries the same values, but the
                // first page is the one that defines the answer.
                isFuzzy = if (meta.isFirstPage) meta.isFuzzy else it.isFuzzy,
                showExactOnly = if (meta.isFirstPage) false else it.showExactOnly,
                didYouMean = if (meta.isFirstPage) {
                    // A suggestion that only repeats the query is no
                    // suggestion at all.
                    meta.suggestion?.trim()?.takeIf { suggestion ->
                        suggestion.isNotBlank() && !suggestion.equals(params.query, ignoreCase = true)
                    }
                } else {
                    it.didYouMean
                },
                hasSearched = true,
                // The snapshot now answers THESE params — the one
                // write that may name the loaded key. An append
                // re-names the same key; a superseded source never
                // reaches here (generation gate above).
                settledSearchKey = SearchLoadedKey(
                    query = params.query,
                    filters = params.filters,
                    sort = params.sort,
                    kidsMode = it.kidsMode,
                ),
                localResults = if (meta.isFirstPage) emptyList() else it.localResults,
                localResultsQuery = if (meta.isFirstPage) "" else it.localResultsQuery,
            )
        }
    }

    /**
     * Feel-instant S6: the first page failed. The screen shows the failure
     * from the PagingData's `loadState`; this only clears the dedupe key
     * and arms the identical-search skip's failure input, so a retry after
     * an error always re-asks (Session 158, S5). Generation-gated like
     * [onPageMeta]: a superseded search's failure must not clear the newer
     * search's completed key.
     */
    private fun onFirstPageError(params: SearchParams, generation: Int) {
        if (generation != searchGeneration) return
        lastCompletedSearch = null
        firstPageFailed = true
        hasFirstPageResults = false
        // Settled, with no rows: naming the key is what lets the
        // screen show THIS search's error state instead of holding
        // the skeleton (or the previous query's error) forever.
        // The snapshot it gates is empty, so no stale row paints.
        _uiState.update {
            it.copy(
                settledSearchKey = SearchLoadedKey(
                    query = params.query,
                    filters = params.filters,
                    sort = params.sort,
                    kidsMode = it.kidsMode,
                ),
            )
        }
    }

    private fun scheduleSearch(immediate: Boolean = false) {
        // Session 158 (S5): an identical search whose results are already
        // on screen is a no-op, not a re-fetch. Typing fires a debounced
        // search and pressing Search (IME) fires an immediate one for the
        // SAME query — the S5 log shows "Tarzan" submitted twice 2 s apart
        // and "Tarzan's Revenge" twice the same way — and the second fetch
        // re-emits the whole list (fresh Post instances, regrouped) in
        // exactly the window the viewer taps a result in. A re-submit that
        // changes nothing must not cancel jobs, reset the page, or flash
        // loading, so the check runs before any of that happens. A new
        // query, new filters, a new sort, an error on screen, or no
        // results yet all still search.
        val current = _uiState.value
        if (shouldSkipIdenticalSearch(
                lastCompletedSearch,
                current.query.trim(),
                current.filters,
                current.sort,
                current.hasSearched && hasFirstPageResults,
                firstPageFailed,
            )
        ) return
        searchJob?.cancel()
        // This schedule is the latest search from here on; an older job
        // still in flight must not write anything when it lands.
        val generation = ++searchGeneration
        val state = _uiState.value
        val query = state.query.trim()
        val filters = state.filters
        // Limrun 20 Dec: Series/Movies chip on a blank query fell into the
        // no-search branch, left a stale firstPageTotal, and painted
        // "1 result" over a black void. Any real type chip is a search.
        if (!searchShouldRun(query, filters)) {
            searchParams.value = null
            lastCompletedSearch = null
            firstPageFailed = false
            hasFirstPageResults = false
            _uiState.update {
                it.copy(
                    serverTotal = 0, totalCapped = false, firstPageTotal = 0, hasSearched = false,
                    isFuzzy = false, showExactOnly = false, didYouMean = null,
                    localResults = emptyList(), localResultsQuery = "",
                )
            }
            return
        }
        // A pasted address is not a title: the catalog has nothing to say
        // about it, and the screen already shows the play row (or the
        // YouTube note) for it — so no server call, no suggest, no recent.
        if (classifyPastedText(query) != PastedText.NotAUrl) {
            searchParams.value = null
            firstPageFailed = false
            hasFirstPageResults = false
            _uiState.update {
                it.copy(
                    serverTotal = 0, totalCapped = false, firstPageTotal = 0, hasSearched = false,
                    isFuzzy = false, showExactOnly = false, suggestions = emptyList(),
                    didYouMean = null, localResults = emptyList(), localResultsQuery = "",
                )
            }
            return
        }
        searchJob = viewModelScope.launch {
            if (!immediate) delay(DEBOUNCE_MS)
            if (generation != searchGeneration) return@launch
            // Feel-instant S6: the search is a set of params, not a fetch.
            // Setting them builds a new Pager (and its PagingSource); a
            // newer search replaces them, `flatMapLatest` cancels the old
            // source's in-flight loads, and the meta callback is
            // generation-gated, so a superseded source can never write over
            // this search (Issue 6, the same stale-write class the old
            // scheduleSearch guarded with four generation checks around its
            // two network calls). There is no isLoading flag to strand
            // here: the screen reads the PagingData's `loadState`, and
            // Paging owns that state — a cancelled search leaves no
            // skeleton behind (Batch C, same class as the old `finally`).
            searchParams.value = SearchParams(query = query, filters = filters, sort = state.sort)
        }
    }

    /**
     * Type-ahead on the same debounce as the search, on its own job so a
     * slow suggest never delays the results. Two characters minimum — the
     * server answers nothing shorter — and a blank query clears the chips.
     * A blocked route or an old server just leaves the list empty.
     *
     * Feel-instant S3b: the chips are local first. The instant rows from
     * [scheduleLocalSearch] already sit above; the server batch merges
     * underneath them, deduped by title, so a title the device knows never
     * waits on the network to appear as a chip.
     */
    private fun scheduleSuggest(
        immediate: Boolean = false,
        // After Enter/recents the chips stay gone; only the
        // person cards are fetched for the submitted query.
        peopleOnly: Boolean = false,
    ) {
        suggestJob?.cancel()
        val query = _uiState.value.query.trim()
        if (query.length < 2) {
            _uiState.update {
                it.copy(suggestions = emptyList(), peopleResults = emptyList(), peopleQuery = "")
            }
            return
        }
        if (classifyPastedText(query) != PastedText.NotAUrl) {
            _uiState.update {
                it.copy(suggestions = emptyList(), peopleResults = emptyList(), peopleQuery = "")
            }
            return
        }
        suggestJob = viewModelScope.launch {
            if (!immediate) delay(DEBOUNCE_MS)
            // Null is "the suggest call itself failed" (blocked route, old
            // server, dead socket) — and the chips simply stay empty, per
            // Audit #34: the screen never apologises for a missing feature
            // inside the feature. The old `suggestionsUnavailable` flag
            // claimed the screen said so; nothing ever read it, so it is
            // gone and this comment says what the screen actually does.
            val result = try {
                withTimeoutOrNull(2_500) { catalogRepository.suggestWithPeople(query) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                null
            }
            val items = result?.items
            // Same stale-write class as the search job (Issue 6): a
            // cancelled suggest whose call already returned must not paint
            // chips for a query the viewer has already edited past.
            if (query != _uiState.value.query.trim()) return@launch
            lastServerSuggestions = items ?: emptyList()
            lastServerSuggestionsQuery = query
            _uiState.update {
                it.copy(
                    suggestions = if (peopleOnly) {
                        it.suggestions
                    } else {
                        mergeSuggestions(
                            localSuggestionsFor(it, query),
                            lastServerSuggestions,
                        )
                    },
                    // A failed/timed-out suggest keeps no stale
                    // person: cards answer this query or none.
                    peopleResults = if (panelPersonsEnabled) result?.people ?: emptyList() else emptyList(),
                    peopleQuery = query,
                )
            }
        }
    }

    /**
     * Feel-instant S3a/S3c: the local index answers a keystroke at once —
     * no debounce, no network. The query runs on the FTS table Room
     * already holds, and the rows paint as the instant preview while the
     * debounced server search is still out. A cancelled job whose query
     * already returned must not paint rows for a query the viewer has
     * already edited past (Issue 6, same stale-write class as the
     * search job) — and a null DAO means no index, so search stays
     * server-only instead of failing.
     */
    private fun scheduleLocalSearch() {
        localSearchJob?.cancel()
        val query = _uiState.value.query.trim()
        val matchQuery = buildFtsPrefixQuery(query)
        if (matchQuery == null) {
            _uiState.update { it.copy(localResults = emptyList(), localResultsQuery = "") }
            return
        }
        val dao = catalogFtsDao ?: return
        localSearchJob = viewModelScope.launch {
            val rows = runCatching { dao.search(matchQuery, LOCAL_SEARCH_LIMIT) }.getOrNull()
                ?: emptyList()
            if (query != _uiState.value.query.trim()) return@launch
            val results = dedupeLocalSearchResults(rows.map {
                LocalSearchResult(
                    title = it.title, year = it.year, type = it.type,
                    posterUrl = it.posterUrl, popularity = it.popularity,
                )
            })
            _uiState.update {
                it.copy(
                    localResults = results,
                    localResultsQuery = query,
                    suggestions = mergeSuggestions(
                        results.take(LOCAL_SUGGEST_LIMIT).map { result -> result.toSuggestItem() },
                        serverSuggestionsFor(query),
                    ),
                )
            }
            // Giants lane: instant rows landed — seed the top
            // title's detail before the server page arrives.
            prewarmLocalTop(results, query)
        }
    }

    /**
     * Feel-instant S3b: the local rows for this query as suggestion chips,
     * or none when the rows in state answer an older query — the guard is
     * the same one [SearchUiState.hasLocalResults] carries.
     */
    private fun localSuggestionsFor(state: SearchUiState, query: String): List<SuggestItem> =
        if (state.localResultsQuery == query) {
            state.localResults.take(LOCAL_SUGGEST_LIMIT).map { it.toSuggestItem() }
        } else {
            emptyList()
        }

    /** Feel-instant S3b: the last server batch, only when it answers this query. */
    private fun serverSuggestionsFor(query: String): List<SuggestItem> =
        if (lastServerSuggestionsQuery == query) lastServerSuggestions else emptyList()

    private fun recordRecent(query: String) {
        // MX #7 — Kids Lock: a kid's searches never join the shared recents
        // rail — they would name titles for the next adult to read.
        if (_uiState.value.kidsMode) return
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val next = normalizeSearchRecents(listOf(trimmed) + _uiState.value.recents)
        if (next == _uiState.value.recents) return
        // Show the new rail immediately, then persist the same list; the store's flow will
        // echo it back and settle the state.
        _uiState.update { it.copy(recents = next) }
        viewModelScope.launch {
            // Search-crash fix (2026-11-28): this launch fires ~0.5s after
            // the first keystrokes, while the viewer is still typing. A
            // DataStore write failure used to escape the launch uncaught and
            // kill the process ("Radd keeps stopping"); the rail is already
            // shown, so a failed persist is a silent retry-next-time, never
            // a crash.
            runCatching { settingsRepository.saveSearchRecents(next) }
        }
    }

    private companion object {
        /**
         * Feel-instant S3a: 150 ms, down from 300 ms — the network call no
         * longer carries the whole experience, because the local index
         * answers each keystroke at once ([scheduleLocalSearch] runs with
         * no debounce at all). 300 ms was the right wait while every
         * keystroke was a round trip; with instant locals it is just lag.
         * The suggest call rides the same debounce.
         */
        const val DEBOUNCE_MS = 150L
        /**
         * Feel-instant S3a/S3c: how many local rows a keystroke paints —
         * an instant preview, not a second results page.
         */
        const val LOCAL_SEARCH_LIMIT = 20
        /** Feel-instant S3b: how many local rows may lead the chip row. */
        const val LOCAL_SUGGEST_LIMIT = 5
    }
}

/** Feel-instant S3b: the merged chip row never runs longer than this. */
internal const val MAX_SUGGESTIONS = 8

/**
 * Feel-instant S3a/S3c: one row of the instant local answer — a title this
 * device already knows, with the year, type and poster the row paints.
 * There is deliberately no id: the index carries none, and a tap resolves
 * the title through the server search instead of opening a stored page
 * ([SearchViewModel.openLocalResult]).
 */
data class LocalSearchResult(
    val title: String,
    val year: Int?,
    val type: String?,
    val posterUrl: String?,
    /** Index popularity (releases + sources); orders/dedupes instant rows. */
    val popularity: Int = 0,
)

/**
 * Limrun 3472: the instant list showed one title twice with conflicting
 * years ("Naruto" 2023 beside 2002, "Road to Ninja" 2014 beside 2012).
 * Root cause: the FTS index dedupes by title + year + type, so a print
 * filed with a wrong year is a second index row, and the instant list
 * painted every row it was handed. The instant list is a preview (the
 * server results underneath still show genuinely distinct same-title
 * works), so it collapses by normalized title + type — the same rule
 * [mergeSuggestions] already applies to chips. The kept row is the
 * most popular print, upgraded to a twin's poster when the kept row
 * has none (the blank instant posters). First-seen position is kept,
 * so the popularity order the DAO returned survives.
 */
internal fun dedupeLocalSearchResults(results: List<LocalSearchResult>): List<LocalSearchResult> {
    val kept = mutableListOf<LocalSearchResult>()
    val indexByKey = mutableMapOf<String, Int>()
    for (result in results) {
        val key = normalizeDedupTitle(result.title) + "|" +
            result.type?.lowercase()?.trim().orEmpty()
        val existingIndex = indexByKey[key]
        if (existingIndex == null) {
            indexByKey[key] = kept.size
            kept += result
        } else {
            val existing = kept[existingIndex]
            val better = when {
                existing.posterUrl.isNullOrBlank() && !result.posterUrl.isNullOrBlank() ->
                    result.copy(popularity = maxOf(existing.popularity, result.popularity))
                result.popularity > existing.popularity && !result.posterUrl.isNullOrBlank() -> result
                else -> existing
            }
            kept[existingIndex] = better
        }
    }
    return kept
}

/**
 * SR-1 (Dec 2026): the exact-title match for a local row, as a pure
 * function so a test can pin it without a ViewModel. The match is on the
 * display title, case-insensitive — the title the viewer read on the row.
 * Two different works can share one title ("SpongeBob SquarePants" 1999
 * and 2024), so when the row carries a year it breaks the tie; a row
 * without one takes the server's first exact match. Null when no row
 * matches exactly — the caller then re-runs the search instead of
 * opening a near-miss.
 */
internal fun resolveLocalMatch(posts: List<Post>, title: String, year: Int?): Post? {
    val exact = posts.filter { it.displayTitle.equals(title, ignoreCase = true) }
    if (exact.isEmpty()) return null
    if (year != null) {
        exact.firstOrNull { it.year == year }?.let { return it }
    }
    return exact.first()
}

/**
 * 1531: identity of one local-row resolve — same title/year under
 * the same query is the same tap, however often it is pressed.
 * Pure.
 */
internal fun localResolveKey(result: LocalSearchResult, queryAtTap: String): String =
    result.title.trim().lowercase() + "|" + (result.year?.toString() ?: "") +
        "|" + queryAtTap

/**
 * Feel-instant S3b: a local row as a suggestion chip. The id is a negative
 * hash of the title — the chips are keyed by id, and a server id is a
 * positive post id, so a local chip can never collide with a server one.
 * Two different works CAN share one title ("SpongeBob SquarePants" 1999
 * and 2024), so they share one chip id — [mergeSuggestions] dedupes by
 * title, so the chips row never sees the duplicate key.
 */
internal fun LocalSearchResult.toSuggestItem(): SuggestItem =
    SuggestItem(id = -title.hashCode(), title = title, year = year)

/**
 * Feel-instant S3b: one chip row from the two halves — the instant local
 * rows first, then the server batch underneath, deduped by title
 * (case-insensitive: the same title from either side is one chip — including
 * two different works that share one title on the same side, e.g.
 * "SpongeBob SquarePants" 1999 and 2024), capped so the row never runs
 * long. Pure so a test can pin it without a ViewModel.
 *
 * Search-crash fix (2026-11-28): the dedupe MUST cover the local half too.
 * It used to seed `seen` from the local titles and add the local list
 * wholesale, so two same-title local rows both became chips with the same
 * title-derived id — and the chips LazyRow throws IllegalArgumentException
 * on duplicate keys, killing the process the moment the word completed.
 */
internal fun mergeSuggestions(local: List<SuggestItem>, server: List<SuggestItem>): List<SuggestItem> {
    val seen = mutableSetOf<String>()
    val merged = mutableListOf<SuggestItem>()
    for (item in local) {
        if (merged.size >= MAX_SUGGESTIONS) break
        if (seen.add(item.title.lowercase())) merged.add(item)
    }
    for (item in server) {
        if (merged.size >= MAX_SUGGESTIONS) break
        if (seen.add(item.title.lowercase())) merged.add(item)
    }
    return merged.take(MAX_SUGGESTIONS)
}

/**
 * Feel-instant S6: the search a Pager is built for — the trimmed query
 * plus the filters and sort that shaped the list. A new value builds a new
 * PagingSource; two searches with the same value answer the same list.
 * Private: the screen never names it, it only collects the Pager the
 * ViewModel builds from it.
 */
private data class SearchParams(
    val query: String,
    val filters: SearchFilters,
    val sort: SearchSort,
)

/**
 * Feel-instant S6: the year range is a client-side filter over the rows
 * the Pager already holds (the old `recompute()` did this filtering plus
 * the grouping in the ViewModel, over the accumulated rows). The screen
 * calls this on the loaded snapshot before grouping, so moving the range
 * re-groups what is on screen without a refetch. Pure so the screen —
 * and a test — can call it without a ViewModel.
 */
internal fun filterByYearRange(posts: List<Post>, filters: SearchFilters): List<Post> =
    posts.filter { post ->
        // Post.year arrives as a JSON number (Int?), so no string parsing is needed.
        val year = post.year
        when {
            filters.yearFrom != null && (year == null || year < filters.yearFrom) -> false
            filters.yearTo != null && (year == null || year > filters.yearTo) -> false
            else -> true
        }
    }

/**
 * Session 158 (S5): the search whose results are on screen, as the
 * dedupe key — the trimmed query plus the filters and sort that shaped
 * the list. Two searches with the same key answer the same list, so the
 * second one is a re-submit, not a new question.
 */
internal data class CompletedSearchKey(
    val query: String,
    val filters: SearchFilters,
    val sort: SearchSort,
)

/**
 * The identity of one server search: trimmed query, the filters and
 * sort that shaped the page, and the Kids mode it was vetted under.
 * The year range is deliberately NOT part of it — it is a
 * client-side regroup over rows already loaded (setYearRange never
 * refetches), so moving it must neither strand the loaded rows nor
 * count as a new search. [normalized] is the only comparison form.
 */
data class SearchLoadedKey(
    val query: String,
    val filters: SearchFilters,
    val sort: SearchSort,
    val kidsMode: Boolean,
) {
    fun normalized(): SearchLoadedKey = copy(
        query = query.trim(),
        filters = filters.copy(yearFrom = null, yearTo = null),
    )
}

/** The search the screen is currently asking for — the hold key. */
internal fun searchHoldKey(state: SearchUiState): SearchLoadedKey = SearchLoadedKey(
    query = state.query,
    filters = state.filters,
    sort = state.sort,
    kidsMode = state.kidsMode,
).normalized()

/** The search the pager's snapshot actually answers, if one settled. */
internal fun searchLastLoadedKey(state: SearchUiState): SearchLoadedKey? =
    state.settledSearchKey?.normalized()

/**
 * True only while the loaded snapshot answers the current hold
 * key. False is the pending window — a keystroke, filter, sort or
 * Kids flip whose page has not settled — where the snapshot is
 * still the previous search's rows and must not paint or prewarm.
 */
internal fun searchResultsAreCurrent(state: SearchUiState): Boolean =
    searchLastLoadedKey(state) == searchHoldKey(state)

/**
 * Search review (Nov 2026), fix 4: the discovery page is loading until
 * BOTH first loads have settled — a success and a failure both settle, so
 * a dead route shows the hint instead of spinning forever.
 */
internal fun discoveryLoading(trendingSettled: Boolean, recommendedSettled: Boolean): Boolean =
    !(trendingSettled && recommendedSettled)

/**
 * Revyl 3395 (f6): dedupe the discovery rails before the screen reads
 * them. The newest feed files one film under several row ids ("Bodycam"
 * 2026 twice, "Mcoca" 3x, "Speed Demon" 4x), so "For you" showed the
 * same poster twice in a row — and a title can sit in both Trending
 * and "For you". Trending wins its slots first; "For you" drops
 * anything Trending already shows. Within a rail the metadata-complete
 * row wins the slot (the Home pattern, [UserWords.dedupeAcrossRails]).
 * Pure, so the getters and Surprise me share it.
 */
internal fun dedupeDiscoveryRails(
    trending: List<Post>,
    recommended: List<Post>,
): Pair<List<Post>, List<Post>> {
    // Language posters share one work: id + cardLanguage is the
    // identity, so a Hindi poster and a Tamil poster both show.
    val keyOf: (Post) -> String = { post ->
        UserWords.workKey(post.workRef, post.displayTitle, post.year) +
            ":lang:" + (post.cardLanguageEffective ?: "")
    }
    // Revyl 3407 (11 Dec 2026): the live twins carry DIFFERENT work
    // refs, so the ref key alone never matched them and "For you" showed
    // the same poster twice. The title + year key is the second lock —
    // same title + year collapses whatever the refs say.
    val keyOf2: (Post) -> String = { post ->
        UserWords.titleYearKey(post.displayTitle, post.year) +
            ":lang:" + (post.cardLanguageEffective ?: "")
    }
    val (keptTrending, seen) = UserWords.dedupeAcrossRails(
        trending, emptySet(), keyOf = keyOf, prefer = UserWords::preferCompletePost,
        keyOf2 = keyOf2,
    )
    val (keptRecommended, _) = UserWords.dedupeAcrossRails(
        recommended, seen, keyOf = keyOf, prefer = UserWords::preferCompletePost,
        keyOf2 = keyOf2,
    )
    return keptTrending to keptRecommended
}

/**
 * MM UI/UX top-10 #7 — Surprise me: one uniform pick from the discovery
 * pool, or null when the pool is empty. Pure so the pick is pinned by a
 * test without a ViewModel; the [random] parameter is the seam the test
 * seeds.
 */
internal fun surprisePickFrom(pool: List<Post>, random: Random = Random.Default): Post? =
    pool.takeIf { it.isNotEmpty() }?.get(random.nextInt(pool.size))

/**
 * Session 158 (S5): may this search be skipped because its answer is
 * already on screen? Only when the key matches the last completed
 * search exactly, results are showing, and no error is on screen — a
 * different query, filter or sort, an empty list, or a failed search
 * all still fetch.
 */
internal fun shouldSkipIdenticalSearch(
    lastCompleted: CompletedSearchKey?,
    query: String,
    filters: SearchFilters,
    sort: SearchSort,
    hasResults: Boolean,
    hasError: Boolean,
): Boolean =
    lastCompleted != null &&
        lastCompleted.query == query &&
        lastCompleted.filters == filters &&
        lastCompleted.sort == sort &&
        hasResults &&
        !hasError

internal fun parseYear(year: String?): Int? {
    if (year.isNullOrBlank()) return null
    Regex("""(19|20)\d{2}""").find(year)?.value?.toIntOrNull()?.let { return it }
    return null
}

/**
 * Rail order, by the LABEL the rail is headed with — Movies, Series, Seasons,
 * Anime, then anything else. Session 120: this used to live behind a
 * `compareBy { typeOrder(it) }` fed the raw wire keys ("movie"), which it never
 * matched, so every key ordered equal (see [groupSearchResults]).
 */
internal fun typeOrder(label: String): Int = when (label) {
    "Movies" -> 0
    "Series" -> 1
    "Seasons" -> 2
    "Anime" -> 3
    else -> 4
}

/**
 * Exact-first rank for one row against the typed query: 0 exact title,
 * 1 title starts with the query, 2 a title word starts with it,
 * 3 title contains it, 4 no title match (genre/language hit etc.).
 * Blank query ranks everything equal, so facet-only browsing keeps
 * its sort untouched. Pure, so the order is unit-pinned.
 */
internal fun searchExactRank(post: Post, query: String): Int {
    // APK4625 Season-2 relevance: "Money Heist Season 2" ranked
    // every Money Heist card 4 (title != full query), so the
    // Newest sort floated unrelated newer shows above the asked
    // season. Rank against the title part of a season query; a
    // bare "Season 2" keeps its literal meaning (Open Season 2).
    val season = com.raddstream.app.network.models.querySeasonNumber(query)
    val titleQuery = if (season != null) {
        query.replace(Regex("(?i)\\bseason\\s*0*\\d{1,2}\\b"), " ")
            .replace(Regex("(?i)(?<![a-z])s0*\\d{1,2}(?![0-9])"), " ")
            .trim()
    } else {
        query
    }
    val needle = normalizeDedupTitle(titleQuery.ifBlank { query })
    if (needle.isEmpty()) return 4
    // 3685: dirty titles ("Jawan (2023) Hindi Movie") never exact-
    // matched the raw displayTitle. Rank the cleaned painted title
    // and every wire variant; best rank wins.
    val cleaned = UserWords.detailTitle(
        post.displayTitleWire, post.cleanTitle, post.title,
        post.year, post.contentType, WireText.listOf(post.language),
    )
    val variants = listOf(cleaned, post.displayTitleWire, post.cleanTitle, post.title)
        .filterNotNull().map { normalizeDedupTitle(it) }.filter { it.isNotEmpty() }
    return variants.minOfOrNull { title ->
        when {
            title == needle -> 0
            title.startsWith("$needle ") -> 1
            title.split(' ').zip(needle.split(' '))
                .all { (w, n) -> w.startsWith(n) } &&
                title.split(' ').size >= needle.split(' ').size -> 2
            needle in title -> 3
            else -> 4
        }
    } ?: 4
}

/**
 * Coverage tie-break for EXACT title matches only: among rows whose
 * title is exactly the query, the most-versioned work is the canonical
 * one ("One Piece" 1999 anime over a newer same-name remake). Non-exact
 * rows score 0 here so the chosen sort still orders them. Pure.
 */
internal fun searchExactCoverage(post: Post, query: String): Int =
    if (searchExactRank(post, query) == 0) {
        (post.releaseCount ?: 0) + (post.sourceCount ?: 0)
    } else 0

/** 3685: typed query + default sort = relevance on v2, exact first page. */
internal fun effectiveSearchWireSort(query: String, sort: SearchSort): String =
    if (query.isNotBlank() && sort == SearchSort.DEFAULT) "relevance" else sort.wireValue

/**
 * 3685: filters actually apply on screen even if a server route
 * ignores one (v2 industry, sci-fi spelling). Type/genre/industry
 * are checkable from the row; a named language/quality are not
 * (dual-audio rows, no quality column) so they stay server-only.
 * Dual/Eng Sub/Original have no wire value at all, so their badge
 * truth is checked here from the row, exactly as Home checks it.
 * Unknown genre data keeps the row — never empty a page on missing
 * metadata.
 */
internal fun filterSearchFilters(posts: List<Post>, filters: SearchFilters): List<Post> =
    posts.filter { post ->
        val typeOk = when (val t = effectiveSearchType(filters.type)) {
            null -> true
            // 3960: one anime definition with Home (isAnimePost) —
            // animation alone (US cartoon film) is not anime.
            "anime" -> isAnimePost(post)
            // Anime is its own chip; a non-anime animated series/movie
            // still belongs under Series/Movies.
            "series" -> post.contentType?.lowercase() in
                listOf("series", "complete_season", "ongoing_season", "miniseries") &&
                !isAnimePost(post)
            "movie" -> post.contentType.equals(t, true) && !isAnimePost(post)
            else -> post.contentType.equals(t, true)
        }
        if (!typeOk) return@filter false
        val genre = filters.genre
        if (genre != GenreFilter.ALL && post.genreList.isNotEmpty()) {
            val have = post.genreList.map { it.lowercase() }
            val genreOk = when (genre) {
                GenreFilter.SCI_FI -> have.any { it in listOf("sci-fi", "sci fi", "scifi", "science fiction") }
                GenreFilter.ANIMATION -> post.isAnimated == true ||
                    have.any { it in listOf("animation", "anime") }
                GenreFilter.FAMILY -> KidsLock.isKidAppropriate(post)
                // K-pop is filed by title, not genre (server rule):
                // a genre list without the token must not drop it.
                GenreFilter.KPOP -> have.any { it in listOf("k-pop", "kpop") } ||
                    post.displayTitle.contains("kpop", true) ||
                    post.displayTitle.contains("k-pop", true)
                else -> have.any { it == genre.label.lowercase() }
            }
            if (!genreOk) return@filter false
        }
        val industry = filters.industry
        if (industry != IndustryFilter.ALL && !post.industry.isNullOrBlank()) {
            val have = post.industry.orEmpty().lowercase()
            val ok = industry.wireValues.any { have.contains(it.lowercase()) } ||
                (industry == IndustryFilter.SOUTH_INDIAN &&
                    have in listOf("south indian", "south_indian"))
            if (!ok) return@filter false
        }
        when (filters.language) {
            LanguageFilter.DUAL -> if (!isDualPost(post)) return@filter false
            LanguageFilter.ENG_SUB -> if (!isEngSubPost(post)) return@filter false
            LanguageFilter.ORIGINAL -> if (!isOriginalPost(post)) return@filter false
            else -> Unit
        }
        true
    }

/**
 * 3864 Desi relevance: within the same exact-title rank, a Hindi/Urdu
 * copy leads for the Desi-default audience (region changes ranking,
 * never hides content). Pure over the row's own language/industry.
 */
internal fun desiRelevanceRank(post: Post): Int {
    val lang = post.language?.lowercase().orEmpty()
    val industry = post.industry?.lowercase().orEmpty()
    return when {
        "hindi" in lang || "urdu" in lang -> 0
        industry in listOf("bollywood", "pakistani", "lollywood") ||
            "bollywood" in industry || "pakistan" in industry -> 1
        else -> 2
    }
}

internal fun groupSearchResults(
    posts: List<Post>,
    sort: SearchSort,
    query: String = "",
    desiFirst: Boolean = true,
    // APK4740: language posters of one work/season are duplicates
    // (Saiyaara showed once per card language). Always collapse to
    // one card per work/season, keeping the viewer's preferred
    // truthful-audio card; seasons stay separate. The panel flag
    // stays in the signature for callers but no longer splits cards.
    languageCards: Boolean = true,
    preferredCardLanguages: List<String> = emptyList(),
): List<TypeGroup> =
    // Season-search (24 Dec 2026): one card per season, expanded
    // before grouping so every season is its own result — the old
    // single card read as "Season 1 only" and Season 2 could not
    // be opened from Search at all.
    // Collapse language posters BEFORE grouping too: the same
    // title id filed under two type words (or with a different
    // family/work handle per language) landed in two rails and
    // the per-rail collapse never saw its twin (Saiyaara id 2623
    // Hindi/Arabic/French x3 live, 25 Dec 2026). One global
    // collapse keeps the region-preferred card; the per-rail
    // collapse below stays as the sorted-order guard.
    collapseLanguagePosters(
        expandSearchSeasonCards(posts), preferredCardLanguages,
    )
        .groupBy { typeGroupKey(it) }
        .map { (key, grouped) ->
            TypeGroup(
                label = normalizeTypeLabel(key),
                typeKey = key,
                // Session 93: one entry per work per rail — the same title
                // filed twice (two prints, two mirrors) shows once, keeping
                // the highest-sources copy the sort put first.
                items = when (sort) {
                    SearchSort.TITLE -> grouped.sortedWith(
                        compareBy<Post> { searchExactRank(it, query) }
                            .thenByDescending { searchExactCoverage(it, query) }
                            .thenBy { if (desiFirst && query.isNotBlank()) desiRelevanceRank(it) else 0 }
                            .thenBy { (it.cleanTitle ?: it.title).lowercase() }
                            .thenByDescending { (it.releaseCount ?: 0) + (it.sourceCount ?: 0) }
                            .thenByDescending { it.id },
                    )
                    SearchSort.HIGHEST_IMDB -> grouped.sortedWith(
                        compareBy<Post> { searchExactRank(it, query) }
                            .thenByDescending { searchExactCoverage(it, query) }
                            .thenBy { if (desiFirst && query.isNotBlank()) desiRelevanceRank(it) else 0 }
                            .thenByDescending { it.displayRatingOrNull?.toDoubleOrNull() ?: -1.0 }
                            .thenByDescending { (it.releaseCount ?: 0) + (it.sourceCount ?: 0) }
                            .thenByDescending { it.id },
                    )
                    SearchSort.NEWEST -> grouped.sortedWith(
                        compareBy<Post> { searchExactRank(it, query) }
                            .thenByDescending { searchExactCoverage(it, query) }
                            .thenBy { if (desiFirst && query.isNotBlank()) desiRelevanceRank(it) else 0 }
                            .thenByDescending { it.year ?: 0 }
                            .thenByDescending { (it.releaseCount ?: 0) + (it.sourceCount ?: 0) }
                            .thenByDescending { it.id },
                    )
                    // Mirrors the server's coverage ranking: no play counts exist.
                    SearchSort.MOST_SOURCES -> grouped.sortedWith(
                        compareBy<Post> { searchExactRank(it, query) }
                            .thenByDescending { searchExactCoverage(it, query) }
                            .thenBy { if (desiFirst && query.isNotBlank()) desiRelevanceRank(it) else 0 }
                            .thenByDescending { (it.releaseCount ?: 0) + (it.sourceCount ?: 0) }
                            .thenByDescending { it.id },
                    )
                }.let {
                    // Collapse BEFORE dedupe so the preferred truthful
                    // card wins the slot, not whichever language the
                    // sort happened to put first.
                    orderSeasonFamilies(
                        dedupeSearchGroupItems(
                            collapseLanguagePosters(it, preferredCardLanguages),
                        ),
                        query,
                    )
                },
            )
        }
        // Exact-first across rails too: the rail holding the exact
        // title leads, whatever its type — a Series exact match must
        // not sit under a Movies rail of near-misses. Blank query:
        // every rank is 4 and rail order is exactly as before.
        // Exact ties across rails ("One Piece" anime vs the live-
        // action series vs a film of the same name) break by the
        // exact row's coverage, not by type order — type order put
        // Movies/Series above Anime, so the canonical, most-versioned
        // exact match was never the top result.
        .sortedWith(
            compareBy<TypeGroup> { group ->
                group.items.minOfOrNull { searchExactRank(it, query) } ?: 4
            }.thenByDescending { group ->
                val bestRank = group.items.minOfOrNull { searchExactRank(it, query) } ?: 4
                if (bestRank == 0) {
                    group.items.maxOfOrNull { searchExactCoverage(it, query) } ?: 0
                } else 0
            }.thenBy { typeOrder(it.label) },
        )
        // Launch fix (13 Dec 2026): one work, one row on the whole
        // results page. The same workRef filed as both a movie and a
        // series showed in two rails; the first rail (in rail order)
        // keeps it. Title+year alone does NOT cross rails — a film and
        // a series of one name/year can be genuinely different works.
        .let { groups ->
            val seenWorkRefs = mutableSetOf<String>()
            // Duplicate grouping (APK4766 Naruto): the same episodic
            // work filed as both Series and Anime (different refs)
            // showed in two rails. Episodic rails share one
            // normalized title+season identity across rails; a
            // movie and a series of one name stay separate works,
            // and seasons stay separate cards.
            val seenEpisodicTitles = mutableSetOf<String>()
            groups.map { group ->
                group.copy(items = group.items.filter { post ->
                    // Season cards share the family workRef by design;
                    // the season is part of the identity, so Season 2
                    // is never dropped as a twin of Season 1.
                    val ref = post.workRef?.trim()?.lowercase()
                    val episodic = post.contentType?.lowercase()?.trim() in
                        setOf("series", "anime", "miniseries", "complete_season", "ongoing_season") ||
                        typeGroupKey(post) == WorkType.ANIME.wire
                    val episodicKey = if (episodic) {
                        normalizeDedupTitle(
                            UserWords.detailTitle(
                                displayTitle = post.displayTitleWire,
                                cleanTitle = post.cleanTitle,
                                title = post.title,
                                year = post.year,
                                contentType = post.contentType,
                                languages = WireText.listOf(post.language),
                            ),
                        ) + if (post.isSeasonResult) {
                            ":" + post.seasonCardKey.substringBefore(":lang:")
                        } else {
                            // Same title, different year is a remake /
                            // live-action namesake, not the duplicate
                            // episodic filing (Naruto Series+Anime,
                            // same year) this dedupe exists for.
                            ":" + (post.year?.toString() ?: "unknown")
                        }
                    } else {
                        null
                    }
                    val episodicFresh = episodicKey == null ||
                        seenEpisodicTitles.add(episodicKey)
                    episodicFresh && (ref.isNullOrBlank() || seenWorkRefs.add(
                        // One work/season across rails too: card
                        // language is not identity (APK4740).
                        if (post.isSeasonResult) {
                            post.seasonCardKey.substringBefore(":lang:")
                        } else {
                            ref
                        },
                    ))
                })
            }.filter { it.items.isNotEmpty() }
        }

/**
 * APK4740: one card per title/season, always. Language posters of
 * one title share family + season and differ only by card
 * language, so that pair is the identity; the kept card is the
 * viewer's region/explicit language when present, else the
 * original-language card, else the plain card, else the first.
 * A card naming an audio the row does not carry (card language
 * outside its proven languages/original, and no Hindi-dub claim
 * for Hindi) ranks last — truthful audio only. Position stays
 * where the title first appeared; seasons never collapse into
 * each other.
 *
 * Identity is a union of keys, not one key: live Saiyaara
 * (id 2623, Hindi/Arabic/French cards, 25 Dec 2026) repeated
 * because each language card carried a different family/work
 * handle, so the family key alone never matched its twins.
 * Same positive title id or work id + same season is the same
 * title whatever the handles say; sentinel ids (0/negative,
 * shared by v2 rows) never merge anything.
 */
internal fun collapseLanguagePosters(
    posts: List<Post>,
    preferredCardLanguages: List<String> = emptyList(),
): List<Post> {
    val preferred = preferredCardLanguages.mapNotNull {
        WireText.normalizeLanguage(it)
    }
    fun rank(post: Post): Int {
        val lang = post.cardLanguageEffective
            ?: return preferred.size + 1
        val index = preferred.indexOf(lang)
        val base = when {
            index >= 0 -> index
            // Original audio leads every non-region language card
            // (Hindi/Urdu/Punjabi/Original first for the Desi
            // region order the caller passes).
            lang == WireText.normalizeLanguage(post.originalLanguage) ->
                preferred.size
            else -> preferred.size + 2
        }
        val carried = WireText.normalizedLanguages(
            WireText.listOf(post.language) + post.languages.orEmpty() +
                listOf(post.originalLanguage),
        ).toSet() + if (post.hindiDubbed == true) setOf("hindi") else emptySet()
        val untruthful = carried.isNotEmpty() && lang !in carried
        return if (untruthful) base + 100 else base
    }
    fun identityKeys(post: Post): Set<String> {
        val seasonPart = post.openSeasonEffective?.toString() ?: "title"
        return setOf(post.seasonCardKey.substringBefore(":lang:")) +
            listOfNotNull(
                post.workId?.takeIf { it > 0 }
                    ?.let { "work-id:$it:season:$seasonPart" },
                post.id.takeIf { it > 0 }
                    ?.let { "post-id:$it:season:$seasonPart" },
            )
    }
    class Group(var best: Post, val keys: MutableSet<String>, val firstIndex: Int)
    val groups = mutableListOf<Group>()
    for ((index, post) in posts.withIndex()) {
        val keys = identityKeys(post)
        val matching = groups.filter { group -> group.keys.any { it in keys } }
        if (matching.isEmpty()) {
            groups += Group(post, keys.toMutableSet(), index)
        } else {
            // A card can bridge two earlier groups (one matched by
            // family, one by id): merge them all into the earliest
            // slot, keeping the best-ranked card of the union.
            val target = matching.minByOrNull { it.firstIndex }!!
            val candidates = matching.map { it.best } + post
            target.best = candidates.minByOrNull { rank(it) }!!
            matching.forEach { target.keys += it.keys }
            target.keys += keys
            groups.removeAll(matching - target)
        }
    }
    return groups.sortedBy { it.firstIndex }.map { it.best }
}

internal fun normalizeTypeLabel(contentType: String?): String = when (contentType?.lowercase()?.trim()) {
    "movie" -> "Movies"
    "series" -> "Series"
    "complete_season", "ongoing_season" -> "Seasons"
    "anime" -> "Anime"
    // Session 120: these used to fall into "Other" while the tile painted the
    // capitalised wire word ("Documentary", "Sport_event"), so the header
    // described no card under it. A rail is headed with the word its cards
    // paint — see WorkTypeLabel.of, which answers the same word per row.
    "documentary" -> "Documentary"
    "sport_event" -> "Sport event"
    "music_video" -> "Music video"
    "tv_special" -> "TV special"
    "miniseries" -> "Miniseries"
    null, "" -> "Other"
    else -> "Other"
}

/**
 * Which rail a row belongs to. Animation is a flag on the post, never a `content_type`, so a
 * row the ledger flags as animated keys as the server's own `anime` filter word instead of
 * sitting in the Series rail — the same [WorkType] answer the tile paints through
 * [com.raddstream.app.network.models.WorkTypeLabel]. A row from a server that sends no flag
 * keeps its plain `content_type`: unknown is never read as "not animated".
 */
internal fun typeGroupKey(post: Post): String =
    if (WorkType.fromContentType(post.contentType, post.isAnimated) == WorkType.ANIME) {
        WorkType.ANIME.wire
    } else {
        // Wire case/space variants are one type: un-normalized they
        // split into two same-label rails (exact title in both).
        post.contentType.orEmpty().trim().lowercase()
    }

/**
 * Normalizes title string for search rail deduplication: lowercases and strips punctuation.
 */
internal fun normalizeDedupTitle(title: String): String =
    title.lowercase()
        // Launch fix (13 Dec 2026): Unicode letters/digits survive —
        // [^a-z0-9] erased Hindi/Urdu-script titles to one shared key.
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

/**
 * Launch fix (13 Dec 2026): an inverted year range (From 2025, To
 * 2020) matched nothing and read as "no results". Swap it into the
 * range the viewer plainly meant. Pure, so the rule is pinned.
 */
internal fun normalizeYearRange(from: Int?, to: Int?): Pair<Int?, Int?> =
    if (from != null && to != null && from > to) to to from else from to to

/**
 * Launch fix (13 Dec 2026): grouped-results dedupe with BOTH identity
 * keys, the discovery-rails rule ([dedupeDiscoveryRails]) the grouped
 * list never got. Twins under different workRefs, and suffix variants
 * ("Bodycam (2026) English" vs "Bodycam"), collapse to the first row
 * in the already-sorted group — the highest-sources copy the sort put
 * first. Input order is preserved.
 */
internal fun dedupeSearchGroupItems(posts: List<Post>): List<Post> {
    val seen = mutableSetOf<String>()
    // One card per season: a server season row and the same season
    // expanded from the family row are one result, whichever came
    // first (the server's own season card leads a season query).
    val seenSeasonCards = mutableSetOf<String>()
    // Limrun 3472: the same film filed with a year a couple of years off
    // ("Road to Ninja" 2012 and 2014) is one work with a wrong year, not
    // two works — title + year keys never matched, so both rows showed.
    // Same normalized title within [NEAR_YEAR_DUPLICATE_WINDOW] years
    // collapses to the first (highest-sources) row; a remake decades
    // apart (Dune 1984 / 2021) still shows both.
    val seenTitleYears = mutableListOf<Triple<String, Int?, String>>()
    return posts.filter { post ->
        val title = UserWords.detailTitle(
            displayTitle = post.displayTitleWire,
            cleanTitle = post.cleanTitle,
            title = post.title,
            year = post.year,
            contentType = post.contentType,
            languages = WireText.listOf(post.language),
        )
        // Season-search: same title + same family, different season
        // = different results. The season rides both identity keys,
        // or Season 2..5 collapse into Season 1 here — the exact
        // flaw the owner reported.
        // APK4740: season is identity, card language is not — the
        // same work/season in Hindi and Tamil posters is ONE card.
        val seasonSuffix = if (post.isSeasonResult) {
            ":" + post.seasonCardKey.substringBefore(":lang:")
        } else ""
        val workKey = UserWords.workKey(post.workRef, title, post.year) +
            seasonSuffix
        val titleKey = UserWords.titleYearKey(title, post.year) +
            seasonSuffix
        // Freshness before adding (Revyl 3407 lesson): when the two
        // keys coincide (ref-less row) the second add must not read as
        // a duplicate of itself.
        val normalizedTitle = normalizeDedupTitle(title)
        // Season years sit 1-2 years apart by nature (S1 2008,
        // S2 2009) — the near-year twin rule must never eat them.
        val nearYearTwin = !post.isSeasonResult &&
            seenTitleYears.any { (seenTitle, seenYear, _) ->
                seenTitle == normalizedTitle && seenYear != null && post.year != null &&
                    kotlin.math.abs(seenYear - post.year) <= NEAR_YEAR_DUPLICATE_WINDOW
            }
        val seasonKey = post.seasonCardKey.substringBefore(":lang:")
        val fresh = workKey !in seen && titleKey !in seen && !nearYearTwin &&
            (!post.isSeasonResult || seasonKey !in seenSeasonCards)
        if (fresh) {
            seen += workKey
            seen += titleKey
            if (!post.isSeasonResult) {
                seenTitleYears += Triple(
                    normalizedTitle, post.year, post.cardLanguageEffective ?: "",
                )
            } else {
                seenSeasonCards += seasonKey
            }
        }
        fresh
    }
}

/** Years apart two same-title rows may be and still read as one misfiled work. */
internal const val NEAR_YEAR_DUPLICATE_WINDOW = 2

/**
 * Deduplication key for search results: collapses duplicate releases or scraper rows
 * of the exact same work title within a category rail.
 */
internal fun postTitleDedupKey(post: Post): String {
    // APK4740: one work, one card — card language is not identity.
    // Season still is, so Season 1 and Season 2 never merge.
    val season = if (post.isSeasonResult) {
        ":season:" + (post.openSeasonEffective?.toString() ?: "")
    } else ""
    val work = post.workRef?.trim()?.lowercase()
    if (!work.isNullOrBlank()) {
        return "work:$work$season"
    }
    val raw = post.cleanTitle?.takeIf { it.isNotBlank() } ?: post.title
    val norm = normalizeDedupTitle(raw)
    val yr = post.year?.toString().orEmpty()
    return "title:$norm:$yr$season"
}
