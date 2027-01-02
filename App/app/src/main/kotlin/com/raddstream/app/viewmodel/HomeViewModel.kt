package com.raddstream.app.viewmodel

import com.raddstream.app.data.entitledNow
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.HomePacketEligibility
import com.raddstream.app.data.HomePacketRepository
import com.raddstream.app.data.RemoteConfigWatcher
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.local.DownloadsForYouDao
import com.raddstream.app.data.local.DownloadsForYouEntry
import com.raddstream.app.data.local.FavoritePost
import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.data.local.WatchHistoryMerge
import com.raddstream.app.network.PanelKnobs
import com.raddstream.app.network.friendlyNetworkError
import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PanelBroadcast
import com.raddstream.app.network.models.PanelSection
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.network.models.currentCalendarYear
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.network.models.isFutureRelease
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.network.models.stripScrapeTitleJunk
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.player.AdCadenceGovernor
import com.raddstream.app.player.recipe.MintWarmSource
import com.raddstream.app.player.recipe.MintWarmStore
import com.raddstream.app.player.recipe.homeMintWarmCooldownElapsed
import com.raddstream.app.player.recipe.RaceNetwork
import com.raddstream.app.player.recipe.homeWarmBusy
import com.raddstream.app.player.recipe.raceAllowed
import com.raddstream.app.player.recipe.raceBudget
import com.raddstream.app.player.AdSurface
import com.raddstream.app.network.models.listKey
import com.raddstream.app.repository.CacheRepository
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.FavoritesRepository
import com.raddstream.app.repository.FollowedSeriesRepository
import com.raddstream.app.repository.TitleFeedbackRepository
import com.raddstream.app.sync.DeviceTrial
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.ui.navigation.BroadcastTargeting
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * One horizontal rail on Home. Every rail is loaded independently and reports its
 * own loading/error so one slow facet cannot blank the whole page.
 *
 * HONESTY RULE (owner brief + AGENTS.md policy): a rail is only *rendered* when it
 * has a real backing source. `HomeViewModel` therefore only builds rails the v1 API
 * can actually serve. Continue Watching renders from the device's own watch
 * history (no server needed), and the panel's sections render from the feed.
 * "Because you watch" renders from GET /api/v1/related, seeded from the
 * first Continue Watching post, and the genre/language jump-off renders
 * from GET /api/v1/facets — both are real server answers now, so neither
 * is reserved any more. "Most copies" used to sit in that list; it does
 * not any more, because the sort it needs already exists on the live route
 * (`/api/v1/posts?sort=trending`) — see [initialHomeSections].
 */
/**
 * The rails Home actually renders, in order. Continue Watching counts as a
 * row: the rule is at most 10 rows total, CW pinned under the hero, so the
 * content rails behind it are 9 when CW is showing and 10 when it is not.
 * A panel that publishes 12 sections does not get 12 rails on a phone —
 * the cap is the phone's, and the first rails win.
 */
/** 3834: retry an empty/failed rail — catalog connections drop
 * mid-body; a single failure must not paint catalog-trouble.
 * 29 Dec Revyl first load: New Releases failed twice inside the
 * cold-start burst (snapshot/config/browse competing) and painted
 * "Could not load this row" while a manual Retry seconds later
 * recovered. Two silent retries with growing backoff ride out
 * that burst; a third failure is honest trouble. */
internal fun homeRailShouldRetry(attempt: Int, hasItems: Boolean): Boolean =
    attempt < 2 && !hasItems

/**
 * Rows that count as a live answer for the retry gate: seeded
 * (bundled) or restored (disk cache) rows are a first-paint bridge,
 * not the server's answer — counting them suppressed the silent
 * retry, so one transient failure painted an error over the bridge
 * rows and hid the rail. Pure.
 */
internal fun homeRailHasLiveItems(section: HomeSection): Boolean =
    section.items.isNotEmpty() && !section.seeded && !section.restored

/** Backoff before rail retry [attempt] + 1. Slow-SIM fix: the old
 *  0.7s/1.8s gaps re-fired a 30s-timeout catalog chain almost at
 *  once, so 12 rails retrying together kept a weak SIM saturated
 *  and the last rail (Top 10) starved into "Could not load".
 *  1.5s/5s lets the burst drain; the rail keeps its rows (or its
 *  skeleton) meanwhile, never a blank. */
internal fun homeRailRetryDelayMs(attempt: Int): Long =
    if (attempt <= 0) 1_500L else 5_000L

/** Home data is fresh for 10 min — the browse TTL the repository
 *  cache already uses (BROWSE_TTL_MS). Inside it, returning to
 *  Home (or a ViewModel recreation over a fresh packet/cache)
 *  must not refetch rails that already paint. */
internal const val HOME_FRESH_TTL_MS: Long = 10L * 60L * 1000L

/** Rails loading at once. 12 concurrent catalog chains (each
 *  v2 -> v1 fallback, each with its own retry) saturate a slow
 *  SIM; 4 in flight, head rails first, lands Top 10 sooner. */
internal const val HOME_RAIL_CONCURRENCY: Int = 4

/** True while [freshUntilMs] is still ahead of [nowMs]. Pure. */
internal fun homeIsFresh(freshUntilMs: Long, nowMs: Long): Boolean =
    freshUntilMs > nowMs

/** Return-to-Home error retry backoff: 10s, 20s, 40s, 80s cap.
 *  A failing rail on a slow SIM must not re-fire its whole
 *  timeout chain on every tab return. Pure. */
internal fun homeVisibleRetryDelayMs(consecutiveRetries: Int): Long =
    10_000L shl consecutiveRetries.coerceIn(0, 3)

/** Load order inside one loadAll: head rails and Top 10 first,
 *  deep regional/mockup rails last. Pure. */
internal fun homeLoadPriority(key: String): Int = when (key.removePrefix("panel:")) {
    NEW_RELEASES_SECTION_KEY -> 0
    RECENT_SECTION_KEY -> 1
    "top10", "top_10" -> 2
    "most_sources" -> 3
    "movie" -> 4
    "series" -> 5
    "season" -> 6
    "pakistani", "bollywood", "south_indian" -> 7
    "asian", "anime" -> 8
    else -> 9
}

/**
 * Top 10 / Most copies are the same server order (sort=trending).
 * When one twin fails or answers empty on a slow SIM while the
 * other already paints, borrow its real rows instead of painting
 * "Could not load this row" over a blank rail. The borrowed rows
 * are marked restored by the caller, so they are never cached as
 * this rail's live answer, and the inline failure + Retry stay.
 * Pure.
 */
internal fun homeTrendingTwinItems(
    section: HomeSection,
    sections: List<HomeSection>,
): List<Post>? {
    val key = section.key.removePrefix("panel:")
    val trending = section.sort == "trending" ||
        key in setOf("top10", "top_10", "most_sources")
    if (!trending) return null
    return sections.firstOrNull { other ->
        other.key != section.key && other.items.isNotEmpty() &&
            (other.sort == "trending" ||
                other.key.removePrefix("panel:") in
                setOf("top10", "top_10", "most_sources"))
    }?.items
}

/**
 * Small-flaws lane: New Releases answering empty (server empty, or
 * every row future-filtered) used to vanish with no Retry — the
 * settled empty rail is filtered out of visibleSections and
 * HomeRailSection has no empty branch. The head rail instead gets
 * one silent auto-retry (same bound as a failed fetch), then an
 * error line, so the existing error row paints header + Retry.
 * Panel/For-you rails never load through loadSection, so their
 * empty state keeps dropping as before (3941 empty-shelf rule);
 * ordinary empty rails also keep dropping. Pure.
 */
internal fun homeNewReleasesEmptyError(section: HomeSection, hasItems: Boolean): String? =
    if (!hasItems && !section.panelManaged && !section.forYou &&
        isNewReleasesSectionKey(section.key, section.title)
    ) {
        "No new releases yet. Tap Retry to check again."
    } else {
        null
    }

internal fun homeNewReleasesShouldAutoRetryEmpty(
    section: HomeSection,
    attempt: Int,
    hasItems: Boolean,
): Boolean = attempt < 2 && homeNewReleasesEmptyError(section, hasItems) != null

/**
 * A generation/server flip mid-load makes the token stale while it is
 * still the rail's latest load. That is not a failure: re-begin under
 * the new generation and reload once. A superseded load (not latest),
 * a second flip, a vanished rail, or a panel-managed rail must not
 * reload — the newer load / panel owns it, and one bound stops loops.
 */
internal fun homeStaleReloadShouldRun(
    isLatest: Boolean,
    staleReloads: Int,
    sectionExists: Boolean,
    panelManaged: Boolean,
): Boolean = isLatest && staleReloads == 0 && sectionExists && !panelManaged

fun visibleHomeRows(sections: List<HomeSection>, hasContinueWatching: Boolean): List<HomeSection> {
    val contentRows = if (hasContinueWatching) MAX_HOME_ROWS - 1 else MAX_HOME_ROWS
    // 3941 flaw 7: the cap counts CONTENT rails only. Loading/error
    // rails used to eat slots in the take(10), cutting later real
    // rails and leaving Home sparse. They still render (skeleton /
    // error row) but never consume a content slot; once the content
    // cap is filled, later sections stop — order is preserved.
    val shown = mutableListOf<HomeSection>()
    var content = 0
    var nonContent = 0
    // APK4740 Punjabi crash: two sections can carry one key (a panel
    // rail re-publishing a built-in/language-pool key). The feed keys
    // every rail item "rail:<key>", so a duplicate key is a Compose
    // duplicate-key crash, not a cosmetic repeat. First rail wins —
    // the language pool is prepended, so it keeps its slot.
    for (section in sections.distinctBy { it.key }) {
        if (content >= contentRows) break
        if (section.visible) {
            shown += section
            content++
        } else if (nonContent < contentRows) {
            // Bounded too: an all-loading/all-error panel still
            // renders at most one screen of skeletons/errors.
            shown += section
            nonContent++
        }
    }
    return shown
}

/**
 * 3941 flaw 7 (post-dedupe): a rail deduped to zero items must not
 * render as an empty shelf. Loading and error rails keep their
 * skeleton/error row — only a settled, empty, error-free rail drops.
 */
fun dropEmptyHomeRails(sections: List<HomeSection>): List<HomeSection> =
    sections.filter { it.items.isNotEmpty() || it.loading || it.error != null }

/** At most 10 rows on Home, Continue Watching included. */
const val MAX_HOME_ROWS = 14 // Home v4 mockup sections + Continue Watching

/**
 * The Home filter chips (mockup, Nov 2026): one row under the header that
 * filters the content rails in place — no navigation, no new screen. The
 * match is the rail's own identity: its [HomeSection.type] first, then its
 * key, so a panel rail (whose type is null — the panel owns the rows, not
 * the type) still matches by key. A mixed rail ("Recently added",
 * "Most copies", the regional rails) has no single type, so it shows only
 * under ALL — the filter never invents a type for a rail that has none.
 * "Complete series" is series content, so it rides SERIES. The hero,
 * Continue Watching and the library are not rails and are never
 * filtered — only the content rails below them.
 * Anime and K-pop are the exception (video audit #31, Nov 2026): neither
 * has a rail of its own — anime is a post-level flag, not a rail type —
 * so those two chips narrow a rail to its matching titles instead (see
 * [filteredHomeSections]); a rail with no matching title hides.
 */
enum class HomeFilter(val label: String) {
    All("All"),
    Movies("Movies"),
    Series("Series"),
    Anime("Anime"),
    // Owner 24 Dec swipe tabs: metadata tabs after Anime.
    Asian("Asian"),
    Chinese("Chinese"),
    Japanese("Japanese"),
    Netflix("Netflix"),
    Amazon("Amazon"),
    // Owner 24 Dec desi user POV: language chips read like the card
    // badge, so a Pakistani/Indian user picks by audio/subtitle fact.
    HindiDubbed("Hindi"),
    Urdu("Urdu"),
    Punjabi("Punjabi"),
    Dual("Dual"),
    EngSub("Eng Sub"),
    Original("Original"),
    ;

    /** The empty-filter line when this chip hides every rail. */
    val emptyMessage: String
        get() = when (this) {
            All -> "Nothing here yet."
            Movies -> "No movies here yet."
            Series -> "No series here yet."
            Anime -> "No anime here yet."
            Asian -> "No Asian here yet."
            Chinese -> "No Chinese here yet."
            Japanese -> "No Japanese here yet."
            Netflix -> "No Netflix here yet."
            Amazon -> "No Amazon here yet."
            HindiDubbed -> "No Hindi here yet."
            Urdu -> "No Urdu here yet."
            Punjabi -> "No Punjabi here yet."
            Dual -> "No Dual audio here yet."
            EngSub -> "No Eng Sub here yet."
            Original -> "No Original audio here yet."
        }
}

/** Whether this rail survives the active filter chip. Pure, so the chip filter is testable. */
internal fun homeFilterMatches(section: HomeSection, filter: HomeFilter): Boolean {
    if (filter == HomeFilter.All) return true
    val key = section.key
    return when (filter) {
        HomeFilter.Movies -> section.type in setOf("movie", "film") ||
            key in setOf("movie", "panel:movie", "movies", "panel:movies")
        HomeFilter.Series -> section.type in
            setOf("series", "complete_season", "ongoing_season", "miniseries", "tv") ||
            key in setOf("series", "panel:series", "season", "panel:season")
        HomeFilter.Anime -> section.type == "anime" || key == "anime" || key == "panel:anime"
        HomeFilter.Asian -> key.contains("asian") || key.contains("korean") || key.contains("chinese") || key.contains("japanese")
        HomeFilter.Chinese -> key.contains("chinese")
        HomeFilter.Japanese -> key.contains("japanese") || key.contains("anime")
        HomeFilter.Netflix -> key.contains("netflix")
        HomeFilter.Amazon -> key.contains("amazon")
        HomeFilter.HindiDubbed -> key.contains("hindi")
        HomeFilter.Urdu -> key.contains("urdu")
        HomeFilter.Punjabi -> key.contains("punjabi")
        HomeFilter.Dual -> key.contains("dual")
        HomeFilter.EngSub -> key.contains("eng") || key.contains("subtitle")
        HomeFilter.Original -> key.contains("original")
        // Unreachable: ALL returns true above. It stays so the `when` is
        // exhaustive without an `else` that would silently swallow a new chip.
        HomeFilter.All -> true
    }
}

/**
 * Video audit #31 (Nov 2026): whether this post is anime, on the
 * server's own definition. Animation is not a `content_type` (the values
 * are only movie/series/complete_season/ongoing_season) — it is the
 * [Post.isAnimated] flag, and the server's `type=anime` answers from
 * `(is_animated = 1 OR industry LIKE '%anime%')` (verified live:
 * 10,739 rows). This is the same fragment, over the fields the list row
 * carries — so the chip and the server can never disagree about what
 * anime is again. A null flag reads as "we do not know", never as
 * animated: only a set flag or an anime industry claims the title.
 */
internal fun isAnimePost(post: Post): Boolean {
    if (post.industry?.contains("anime", ignoreCase = true) == true) return true
    if (post.genreList.any { it.equals("anime", ignoreCase = true) }) return true
    if (post.isAnimated != true) return false
    // 3960: animation alone is not anime — a US animated film
    // (Wreck-It Ralph) sat under the Anime chip. Known non-Japanese
    // origin/language excludes it; unknown origin keeps the row
    // (missing metadata must not hide real anime).
    val country = post.country?.trim()?.lowercase().orEmpty()
    val language = post.language?.trim()?.lowercase().orEmpty()
    if (country.contains("japan") || language.contains("japanese")) return true
    return country.isBlank() && language.isBlank()
}

/**
 * Video audit #31: whether this post is K-pop. K-pop has no server
 * taxonomy at all (`type=kpop` answers zero rows, verified live) — the
 * only K-pop in the catalog is what a title search for "kpop" finds (2
 * titles live: "KPop Demon Hunters" and one more). The predicate mirrors
 * that search over the loaded rows: the title or a genre naming K-pop,
 * hyphen- and space-blind, so "K-pop", "KPop" and "K Pop" all match.
 */
internal fun isKpopPost(post: Post): Boolean {
    fun key(text: String?) = text?.lowercase()?.replace("-", "")?.replace(" ", "") ?: ""
    return "kpop" in key(post.displayTitle) || "kpop" in key(post.genres)
}

/** Hindi Dubbed chip: language/title says Hindi (dubbed titles carry it). */
internal fun isHindiDubbedPost(post: Post): Boolean =
    post.language?.contains("hindi", ignoreCase = true) == true ||
        post.displayTitle.contains("hindi", ignoreCase = true)

/** Language chip predicates read the same truth as the card badge. */
internal fun audioLanguagesOf(post: Post): List<String> {
    val langs = com.raddstream.app.network.models.WireText
        .normalizedLanguages(
            com.raddstream.app.network.models.WireText.listOf(post.language) +
                post.languages.orEmpty(),
        )
    val knownHindiDub = post.hindiDubbed == true || listOf(post.title, post.displayTitle)
        .any { it?.contains("hindi dubbed", ignoreCase = true) == true }
    val withDub = if (knownHindiDub && "hindi" !in langs) langs + "hindi" else langs
    // APK4625 Urdu flaw: the server language filter answers from
    // original_language too (language=urdu -> 11 proven titles), but
    // those rows carry language=null / languages=[] — reading only
    // the audio list made every Urdu original invisible to the Urdu
    // chip ("No titles") and badgeless. When no audio list is known,
    // the original language is the one audio fact the row proves
    // (never Dual: one language, not two).
    if (withDub.isNotEmpty()) return withDub
    val original = com.raddstream.app.network.models.WireText
        .normalizeLanguage(post.originalLanguage)
    return listOfNotNull(original)
}

/** Server `language=` value for a named-language Home chip, else null. */
internal fun homeLanguageWireValue(filter: HomeFilter): String? = when (filter) {
    HomeFilter.HindiDubbed -> "hindi"
    HomeFilter.Urdu -> "urdu"
    HomeFilter.Punjabi -> "punjabi"
    else -> null
}

/**
 * Batch 0.1 cached category paint: rows already on this device
 * (loaded rails) that truly carry [wire] audio, deduped, capped
 * at the pool size. Painted the same frame as the chip tap while
 * the server pool loads behind it — cached paint first, never a
 * skeleton-only wait when real matching rows are already here.
 * Pure.
 */
internal fun languagePoolSeed(
    sections: List<HomeSection>,
    wire: String,
): List<Post> = sections
    .flatMap { it.items }
    .filter { isLanguagePost(it, wire) }
    .distinctBy { it.listKey }
    .take(24)

/** Batch 0.1: idle prefetch order for named-language pools. Pure. */
internal val LANGUAGE_POOL_PREFETCH_ORDER: List<HomeFilter> = listOf(
    HomeFilter.Urdu, HomeFilter.Punjabi, HomeFilter.HindiDubbed,
)

/**
 * APK4625 preference ranking: the first-run region card promised
 * International = Hollywood/world, East Asian = K-Drama/C-Drama/
 * Anime, Desi = Bollywood/Hindi — but Home ignored the choice, so
 * International landed on a Desi-heavy feed with an Indian hero.
 * Region changes ranking only, never hides a title: preferred
 * origin first, neutral next, the other region's origin last.
 * Pure over the row's own original language / industry / country /
 * known audio; unknown metadata is neutral, never demoted.
 */
internal fun homeRegionRank(post: Post, regionId: String): Int {
    val original = WireText.normalizeLanguage(post.originalLanguage)
    val industry = post.industry?.lowercase().orEmpty()
    val country = post.country?.lowercase().orEmpty()
    val audio = audioLanguagesOf(post)
    val desi = original in setOf("hindi", "urdu", "punjabi", "tamil", "telugu", "malayalam", "kannada", "bengali", "marathi") ||
        listOf("bollywood", "pakistani", "lollywood", "pollywood", "south indian", "tollywood", "kollywood", "mollywood", "sandalwood", "indian").any { it in industry } ||
        country in setOf("in", "india", "pk", "pakistan")
    val eastAsian = original in setOf("korean", "japanese", "chinese", "cantonese", "thai", "indonesian", "malay", "vietnamese", "filipino", "tagalog") ||
        listOf("k-drama", "c-drama", "anime", "korean", "japanese", "chinese").any { it in industry } ||
        post.isAnimated == true && (original == "japanese" || "japan" in country) ||
        listOf("japan", "korea", "china", "taiwan", "hong kong", "thailand").any { it in country }
    val international = original == "english" ||
        listOf("hollywood", "wwe", "american").any { it in industry } ||
        country in setOf("us", "usa", "united states", "gb", "uk", "united kingdom", "ca", "canada", "au", "australia")
    return when (UserRegion.normalize(regionId)) {
        UserRegion.INTERNATIONAL -> when {
            international -> 0
            desi -> 2
            else -> 1
        }
        UserRegion.EAST_ASIAN -> when {
            eastAsian -> 0
            desi -> 2
            else -> 1
        }
        else -> when {
            desi || "hindi" in audio || "urdu" in audio -> 0
            else -> 1
        }
    }
}

/**
 * Apply [homeRegionRank] to Home rails: generic/panel rails re-rank
 * their titles (hero rides the first rail, so the hero follows the
 * choice); dedicated Desi regional rails keep their own order but
 * move behind the generic rails for International/East Asian —
 * present, never hidden. Desi keeps today's exact order.
 */
internal fun regionRankedHomeSections(
    sections: List<HomeSection>,
    regionId: String,
): List<HomeSection> {
    val region = UserRegion.normalize(regionId)
    if (region == UserRegion.DESI_DUBS) return sections
    val regionalKeys = setOf("pakistani", "bollywood", "south_indian")
    val ranked = sections.map { section ->
        if (section.key in regionalKeys || section.items.size < 2) {
            section
        } else {
            val sorted = section.items.sortedBy { homeRegionRank(it, region) }
            if (sorted == section.items) section else section.copy(items = sorted)
        }
    }
    return ranked.filterNot { it.key in regionalKeys } +
        ranked.filter { it.key in regionalKeys }
}

internal fun isLanguagePost(post: Post, language: String): Boolean =
    language in audioLanguagesOf(post)

internal fun isDualPost(post: Post): Boolean = audioLanguagesOf(post).size >= 2

internal fun isEngSubPost(post: Post): Boolean = post.englishSubtitled == true

/** Metadata tab predicates: original language / origin country / network truth only. */
internal fun isAsianPost(post: Post): Boolean {
    val lang = post.originalLanguage?.trim()?.lowercase().orEmpty()
    val country = post.country?.lowercase().orEmpty()
    return lang in setOf("ja", "japanese", "zh", "chinese", "mandarin", "cantonese", "ko", "korean", "th", "thai", "id", "indonesian", "ms", "malay", "vi", "vietnamese") ||
        listOf("japan", "china", "korea", "thailand", "indonesia", "malaysia", "vietnam", "taiwan", "hong kong", "philippines", "cambodia").any { it in country } ||
        post.genreList.any { it.equals("k-drama", true) || it.equals("anime", true) }
}

internal fun isChinesePost(post: Post): Boolean {
    val lang = post.originalLanguage?.trim()?.lowercase().orEmpty()
    val country = post.country?.lowercase().orEmpty()
    return lang in setOf("zh", "chinese", "mandarin", "cantonese") ||
        listOf("china", "taiwan", "hong kong").any { it in country }
}

internal fun isJapanesePost(post: Post): Boolean {
    val lang = post.originalLanguage?.trim()?.lowercase().orEmpty()
    return lang in setOf("ja", "japanese") || "japan" in post.country?.lowercase().orEmpty()
}

internal fun isNetworkPost(post: Post, network: String): Boolean =
    post.network?.contains(network, ignoreCase = true) == true

/** Swipe-tab order on Home (owner 24 Dec). Pure for tests. */
internal val HomeTabFilters: List<HomeFilter> = listOf(
    HomeFilter.All, HomeFilter.Movies, HomeFilter.Series, HomeFilter.Anime,
    HomeFilter.Asian, HomeFilter.Chinese, HomeFilter.Japanese,
    HomeFilter.Netflix, HomeFilter.Amazon,
)

/** Left swipe moves one tab right, right swipe one left, clamped. */
internal fun nextHomeTab(selected: HomeFilter, dragX: Float): HomeFilter {
    val idx = HomeTabFilters.indexOf(selected).coerceAtLeast(0)
    return when {
        dragX < -64f -> HomeTabFilters[(idx + 1).coerceAtMost(HomeTabFilters.lastIndex)]
        dragX > 64f -> HomeTabFilters[(idx - 1).coerceAtLeast(0)]
        else -> selected
    }
}

internal fun isOriginalPost(post: Post): Boolean {
    val audio = audioLanguagesOf(post)
    if (audio.size != 1) return false
    val original = com.raddstream.app.network.models.WireText
        .normalizeLanguage(post.originalLanguage)
    return original == null || audio.first() == original
}

/**
 * Whether one post belongs under a chip. Movies/Series read the
 * post's own content type (a mixed "Recently added" rail holds both,
 * so rail-level matching hid its movies under the Movies chip);
 * Anime/Hindi/English keep their post predicates. Pure.
 */
internal fun homeFilterMatchesPost(post: Post, filter: HomeFilter): Boolean =
    when (filter) {
        HomeFilter.All -> true
        HomeFilter.Movies -> post.contentType?.lowercase()?.trim() in setOf("movie", "film")
        // APK4740: Series tab dropped tv/show/season-typed rows, so the
        // category looked wrong/empty beside Movies.
        HomeFilter.Series -> post.contentType?.lowercase()?.trim() in
            setOf(
                "series", "complete_season", "ongoing_season", "miniseries",
                "tv", "show", "season", "tv_series", "tv-series",
            )
        HomeFilter.Anime -> isAnimePost(post)
        HomeFilter.Asian -> isAsianPost(post)
        HomeFilter.Chinese -> isChinesePost(post)
        HomeFilter.Japanese -> isJapanesePost(post)
        HomeFilter.Netflix -> isNetworkPost(post, "netflix")
        HomeFilter.Amazon -> isNetworkPost(post, "amazon")
        HomeFilter.HindiDubbed -> isLanguagePost(post, "hindi") || isHindiDubbedPost(post)
        HomeFilter.Urdu -> isLanguagePost(post, "urdu")
        HomeFilter.Punjabi -> isLanguagePost(post, "punjabi")
        HomeFilter.Dual -> isDualPost(post)
        HomeFilter.EngSub -> isEngSubPost(post)
        HomeFilter.Original -> isOriginalPost(post)
    }

/**
 * Chip scope, narrowed: EVERY chip narrows every rail to its matching
 * titles (a rail already matching by type is narrowed too — a Hindi
 * rail can carry non-Hindi rows). A rail left empty hides; loading /
 * error rails stay so their state still reads. The hero, Continue
 * Watching and My List narrow by the same predicate in HomeScreen,
 * so no surface above the rails contradicts the chip. Pure.
 */
internal fun filteredHomeSections(sections: List<HomeSection>, filter: HomeFilter): List<HomeSection> {
    if (filter == HomeFilter.All) return sections
    return sections.mapNotNull { section ->
        if (section.loading || section.error != null) return@mapNotNull section
        val kept = section.items.filter { homeFilterMatchesPost(it, filter) }
        when {
            kept.isEmpty() -> null
            kept == section.items -> section
            else -> section.copy(items = kept)
        }
    }
}

/**
 * H9 (2027 Home fix, round 2): mood filters — "Something short", "Feel
 * good", "Mind-bending", "Dark & gritty". A discovery prompt, not a
 * category: the moods filter the rails below the mood row (which sits
 * after the Top 10 chart), where the sticky category row under the hero
 * is the navigation. Null means no mood — every rail shows.
 */
enum class HomeMood(val label: String) {
    Short("Something short"),
    FeelGood("Feel good"),
    MindBending("Mind-bending"),
    DarkGritty("Dark & gritty"),
    ;
}

/**
 * Whether this post matches the mood. Pure, so the chip filter is
 * testable. The predicates are honest heuristics over fields the list
 * row actually carries — genres, animation flag, content type — never a
 * claim about data the row does not have:
 *
 * - Short: a film is one sitting; a series is a commitment. No duration
 *   field exists on the list wire ([Post] carries none — duration lives
 *   only on Detail's `PostDetail.runtimeMinutes`), so "short" is the
 *   type, not a runtime claim, and the tiles paint no duration.
 * - Feel good: Comedy / Family / Romance / Animation — or any animated
 *   title (animation reads as feel-good even when the genre list does
 *   not say so).
 * - Mind-bending: Sci-Fi / Thriller / Mystery.
 * - Dark & gritty: Crime / Horror / Thriller. (Thriller matches both
 *   moods — a title can be mind-bending AND dark; the filter narrows,
 *   it does not sort into one box.)
 *
 * Genre matching is case-insensitive on the post's [Post.genreList]
 * (already placeholder-filtered), with the "Sci-Fi" / "Science Fiction"
 * spellings unified.
 */
internal fun moodMatchesPost(post: Post, mood: HomeMood?): Boolean {
    if (mood == null) return true
    return when (mood) {
        HomeMood.Short -> post.contentType == "movie"
        HomeMood.FeelGood -> post.isAnimated == true ||
            post.genreList.any { it.lowercase() in FeelGoodGenres }
        HomeMood.MindBending -> post.genreList.any { it.lowercase() in MindBendingGenres }
        HomeMood.DarkGritty -> post.genreList.any { it.lowercase() in DarkGrittyGenres }
    }
}

private val FeelGoodGenres = setOf("comedy", "family", "romance", "animation", "musical")
private val MindBendingGenres = setOf("sci-fi", "science fiction", "scifi", "thriller", "mystery", "psychological")
private val DarkGrittyGenres = setOf("crime", "horror", "thriller")

/**
 * H11 (2027 Home fix, round 2): the Continue Watching row a saved post
 * is already in — by server handle first (the v2 rows' `id` is a
 * negative sentinel, never a post id, so the id alone cannot match),
 * falling back to the title when the handle is absent. Pure, so the
 * match is testable. Returns null when the saved title is not being
 * watched — the strip then shows the poster with no progress bar, never
 * an invented one.
 *
 * The fallback is year-blind on purpose: the tile's [Post] carries no
 * year ([ResumeTile.of] builds it from a local row), so a year-strict
 * key would never match a saved post that has one. The same-title
 * remake caveat follows: with no handle, a title match is the best the
 * wire can say — the progress shown is the real row's, never invented.
 */
internal fun continueWatchingMatchFor(
    post: Post,
    continueWatching: List<ResumeTile>,
): ResumeTile? {
    val ref = post.workRef?.trim()?.takeIf { it.isNotBlank() }
    if (ref != null) {
        continueWatching.firstOrNull { it.workRef == ref }?.let { return it }
    }
    val titleKey = UserWords.workKey(null, post.displayTitle, null)
    return continueWatching.firstOrNull { tile ->
        UserWords.workKey(null, tile.post.displayTitle, null) == titleKey
    }
}

data class HomeSection(
    val key: String,
    val title: String,
    val type: String?,
    val items: List<Post> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /**
     * The server sort this rail asks for (`/api/v1/posts?sort=`), or null for
     * the server default: newest release year first — v1 orders by
     * `_NEWEST_YEAR_SQL DESC, p.id DESC` (dirty years sort last, `p.id DESC`
     * is only the tiebreak), v2 by year desc. Two rails set one today:
     * `sort=released` ("New releases": the release_date, today first, then
     * this week, then the most recent — v1 only, v2 carries no release_date
     * to sort by) and `sort=trending` ("Most copies": by how many prints
     * and mirrors the catalog holds for a work — the ledger has no
     * play-count column, so the rail is labelled for the viewer, never
     * "Trending", which would promise popularity data that does not exist).
     */
    val sort: String? = null,
    /**
     * The v1 post id this rail is related to (`/api/v1/related?work_id=`),
     * or null for an ordinary list rail. Only "Because you watch" sets
     * one: it is seeded from the first Continue Watching post, and it
     * hides when there is no seed or the server answers an empty page.
     */
    val relatedWorkId: Int? = null,
    /**
     * True when the operator's feed, not a posts call, owns this rail. A
     * panel rail already has its rows — it is never loaded, retried, or
     * refreshed through [HomeViewModel.loadSection]; the next remote-config
     * fetch rebuilds it.
     */
    val panelManaged: Boolean = false,
    /** Server `industry=` filter (`bollywood`, `south_indian`, etc.), or null when unfiltered. */
    val industry: String? = null,
    /**
     * E2 "For you" (Nov 2026): the reason line under the rail title
     * ("Because you watched One Piece"), or null for an ordinary rail.
     * Only the "For you" row sets one: it names the single anchor the
     * row's picks were scored against, so the reason is true of every
     * pick in the row, not a summary of a blended profile.
     */
    val subtitle: String? = null,
    /**
     * E2 "For you" (Nov 2026): true for the on-device personalised row.
     * It is computed from this device's history, never loaded through
     * [HomeViewModel.loadSection] and never cached — a restored copy
     * would be loaded through the posts route as if it were a built-in
     * rail, the exact hazard [cachedSectionsOf] guards against.
     */
    val forYou: Boolean = false,
    /**
     * Bundled seed (Nov 2026): true while this rail's rows are the ones
     * shipped inside the APK (`bundled_home.json`), not rows the server
     * answered. A seeded rail renders exactly like a live one, but it is
     * a first-open bridge, never a fact: [cachedSectionsOf] drops it, so
     * a seed row can never be written to the disk cache as if it were
     * live data, and a successful [HomeViewModel.loadSection] clears it
     * when the server's rows replace the seed's.
     */
    val seeded: Boolean = false,
    /**
     * REA #2 (Netflix, Nov 2026): the "97% Match" per pick, keyed by post
     * id — the [matchPercentage] of each pick's ranker score. Only the
     * "For you" row sets one: every other rail has no ranker score to
     * present, and a % with no score behind it would be invented. Empty
     * for every other rail. Excluded from the Home cache with the row
     * itself ([cachedSectionsOf] drops `forYou` sections), so no codec
     * change is owed.
     */
    val matchScores: Map<Int, Int> = emptyMap(),
    /**
     * Sweep (7 Dec 2026): true when the rail feeds another rail but never
     * renders itself. Only "Because you watch" sets it (see
     * [HomeViewModel.syncBecauseYouWatch]): the /related rows are the
     * personalised row's pool, not a second personalised rail — two
     * adjacent personalised rows ("Because you watch" + "For you") read
     * as the same shelf twice. The hidden rail still loads, still seeds
     * the "For you" ranker through [sections], and still counts in
     * [forYouInsertIndex]; [HomeUiState.visibleSections] is the only
     * gate that drops it, so nothing else has to know it is hidden.
     */
    val hidden: Boolean = false,
    /**
     * 3669 Kids Home: server `genre=` filter for the dedicated Kids
     * rail ("family"), or null for ordinary rails. The general rails'
     * first pages rarely hold a strong-genre title, so filtering them
     * alone left Kids Home empty; this rail asks the catalog for
     * family titles directly and the kids filter still vets each row.
     */
    val genre: String? = null,
    /**
     * Proven-only Home (23 Dec 2026): true while this rail's rows came
     * from the disk cache ([restoreHomeSections]) and the server has
     * not re-answered this rail in this session. The rail renders for
     * first paint exactly like a live one, but [cachedSectionsOf]
     * drops it, so a partial refresh (one rail answers, this one
     * fails and keeps its restored rows) can never re-stamp stale
     * rows as fresh proven with a new timestamp — a title that lost
     * proven status would otherwise persist on Home forever. Only a
     * successful [HomeViewModel.loadSection] clears it, with the
     * server's rows; copies that merely filter or re-order rows
     * (panel merge, kids filter) keep it, because they are not a
     * server answer for this rail.
     */
    val restored: Boolean = false,
    /**
     * Server `language=` filter (`punjabi`, etc.), or null. Only the
     * synthetic named-language pool rail sets one; its See-all must
     * land on Search with language= applied, never Browse-all and
     * never industry= (Punjabi is a language, not an industry).
     */
    val language: String? = null,
) {
    val visible: Boolean get() = items.isNotEmpty() && error == null

    /**
     * True when Browse can reproduce this rail's order. Browse takes a type
     * and a sort — the trending sort is the one Browse reproduces (its v2
     * path already sorted by trending), so a trending rail has a "See all".
     * Any other server sort still has none: Browse would silently re-sort
     * it to freshest-first. A released rail has none either: Browse cannot
     * sort by release_date — v2 carries only a year — so its "See all"
     * would silently re-sort the new releases to freshest-first. A related
     * rail has no Browse equivalent either — Browse cannot reproduce a
     * seed's neighbours. A "For you" rail has
     * none either: Browse cannot reproduce a taste-ranked order, so its
     * "See all" would silently re-sort the picks to freshest-first.
     */
    val browseEquivalent: Boolean get() = genre == null && language == null && (sort == null || sort == "trending") && relatedWorkId == null && !forYou

    /**
     * A rail that already has rows and whose newest refresh came back empty-handed. Without
     * this the old rows stayed on screen and the failure went nowhere — `visible` was false, so
     * the section rendered no branch at all and the rail simply vanished from the page.
     */
    val refreshFailure: String? get() = error?.takeIf { items.isNotEmpty() }
}

data class HomeUiState(
    val sections: List<HomeSection> = emptyList(),
    /** Panel rail_cards: max cards per Home rail. */
    val railCards: Int = 20,
    val isRefreshing: Boolean = false,
    val hasLoadedHome: Boolean = false,
    val fatal: String? = null,
    /** Real local rows only — see [WatchHistoryMerge] for why an unnameable pull is dropped. */
    val continueWatching: List<ResumeTile> = emptyList(),
    /**
     * A4-F2: this device has watch-history rows at all — finished titles
     * included. The rail only shows resumable rows, so [continueWatching]
     * is empty both for a viewer who finished everything and for a viewer
     * who never pressed play; only the second one is a first run. The
     * "No active shows" placeholder shows for the first, never the second
     * — on a fresh install it read as an error on a populated Home (Robo
     * matrix-12l8h97dvq326), while 
     */
    val hasWatchHistory: Boolean = false,
    /** Set when the operator has published a downloadable build; null means "no news". */
    val updateNotice: AppUpdate? = null,
    /** Live broadcasts from the admin panel; a dismissed one stays dismissed for this session. */
    val broadcasts: List<PanelBroadcast> = emptyList(),
    /**
     * Whole days of free VIP trial left, live from the ledger — null when there is
     * no trial to explain (no grant recorded, trial over, viewer is VIP, or the
     * note was dismissed). The screen renders the number, never a hardcoded "3".
     */
    val trialDaysRemaining: Int? = null,
    /**
     * True when the device had no network at the last load. The banner that
     * reads this only shows when something saved is on screen — an offline
     * phone with nothing saved gets the error state, not a banner over a
     * blank page.
     */
    val isOffline: Boolean = false,
    /** Session 121 (P-26): the ids on this device's My List, so the hero's toggle reads live. */
    val favoriteIds: Set<Int> = emptySet(),
    /**
     * Phase 7 (M1): the same membership by server handle. A v2 row's `id` is
     * the negative work-id sentinel, never a v1 post id, so the id set alone
     * cannot say whether a v2 tile is saved — the handle set can.
     */
    val favoriteWorkRefs: Set<String> = emptySet(),
    /** Phase 7 (D1): the title of the Continue Watching tile just removed, until Undo or dismiss. */
    val removedResumeTitle: String? = null,
    /**
     * Gap A5: when the cached Home on screen was last refreshed from the
     * server (null until Home has ever loaded). The screen dates the rows
     * from this, never from a hardcoded "just now".
     */
    val lastHomeSyncMs: Long? = null,
    /**
     * The browse jump-off chips from GET /api/v1/facets (genres, languages,
     * industries, types, each with the count its tap delivers). Null until
     * the call answers, and null again when it fails — no chips, never a
     * failed Home, and the screen must not pretend the silence means "no
     * genres exist". Language chips are not rendered yet: Search has no
     * language filter to land on, so the group waits for one.
     */
    val facets: FacetsResponse? = null,
    /**
     * MX #7 — Kids Lock: when on, the screen reads through [visibleSections]
     * and [visibleContinueWatching] instead of the raw lists — the raw
     * lists stay whole underneath, so turning the mode off restores the
     * full Home with no re-fetch. The ViewModel flips this one flag from
     * the DataStore flow; the filtering itself is a pure function of it.
     */
    val kidsMode: Boolean = false,
    /**
     * H11 (2027 Home fix, round 2): the viewer's saved titles as display
     * posts — the My List strip between the broadcasts/sync line and rail
     * 1. Populated from `latestFavorites` via [myListDisplayPost] in
     * [observeFavorites]; empty means no My List, and the strip simply
     * does not render. Appended last so no positional construction breaks.
     */
    val savedPosts: List<Post> = emptyList(),
    /** First-run region choice; ranks Home, never hides (APK4625). */
    val regionId: String = UserRegion.DEFAULT,
    /**
     * Named-language chip pools fetched from the server
     * (`language=urdu` etc.), keyed by wire value. The loaded rails
     * alone held zero Urdu titles, so the chip read "No titles"
     * while the catalog proves 11 — the pool is the chip's truth.
     */
    val languagePools: Map<String, List<Post>> = emptyMap(),
    val languagePoolLoading: Set<String> = emptySet(),
) {
    /**
     * MX #7 — Kids Lock: the rails a kid sees. Each rail keeps only
     * kid-appropriate rows; a rail left empty by the filter drops out,
     * exactly as an empty rail does in adult mode. A rail still loading or
     * carrying an error stays — the loading skeletons and the error row
     * are the same in kids mode, only the rows inside are filtered.
     */
    val visibleSections: List<HomeSection>
        get() = (if (!kidsMode) sections.filterNot { it.key == KIDS_FAMILY_SECTION_KEY } else sections
            .map { section ->
                // S-2 (Dec 2026): keep the section's own instance when
                // the kid filter removes nothing — the unconditional
                // copy() gave every rail a new object on every state
                // emission, so every rail recomposed on every arrival.
                val kidItems = section.items.filter { KidsLock.isKidAppropriate(it) }
                if (kidItems == section.items) section else section.copy(items = kidItems)
            })
            .filter { !it.hidden && (it.visible || it.loading || it.error != null) }
            .let { regionRankedHomeSections(it, regionId) }

    /** MX #7 — Kids Lock: Continue Watching with only the rows a kid may see. */
    val visibleContinueWatching: List<ResumeTile>
        get() = if (!kidsMode) continueWatching
        else kidsVisibleContinueTiles(continueWatching, sections.flatMap { it.items })

    /**
     * H11: the My List strip in kids mode — the viewer's own saved titles,
     * kid-appropriate only. A saved adult title is still an adult title,
     * even though the viewer chose it.
     */
    val visibleSavedPosts: List<Post>
        get() = if (!kidsMode) savedPosts else savedPosts.filter { KidsLock.isKidAppropriate(it) }

    /**
     * MX #7 — Kids Lock: the named-language chip pools (Hindi/Urdu/
     * Punjabi) a kid may see. The raw [languagePools] are fetched
     * unfiltered (and prefetched in normal mode), so painting them
     * directly leaked non-kid titles into the pool rail, its hero and
     * the category art in Kids Mode. Filter at paint, like
     * [visibleSections]: the raw pool stays whole underneath, so
     * leaving Kids Mode restores it with no re-fetch. Keys are kept
     * (even when every title filters out) so "fetched, none kid-safe"
     * still reads as an empty pool, not as never-fetched. A pool the
     * filter does not touch keeps its own instance (S-2).
     */
    val visibleLanguagePools: Map<String, List<Post>>
        get() = if (!kidsMode) languagePools else languagePools.mapValues { (_, pool) ->
            val kidItems = pool.filter { KidsLock.isKidAppropriate(it) }
            if (kidItems == pool) pool else kidItems
        }
}

/**
 * A build the operator published through remote config.
 *
 * The published body carries the APK's version code when the operator set
 * one, so this can compare versions instead of guessing: a published code
 * at or below this build means this build already has it, and no notice
 * shows. A body with no code (0) falls back to the old rule — a published,
 * http(s) URL is the whole signal. `required` is true only when the
 * operator set a minimum this build falls below: that update is not
 * optional, and the dialog offers no "Later".
 *
 * @param required true when this build is below the operator's minimum version.
 * @param sizeBytes the published APK's size in bytes, 0 when unpublished;
 * the dialog shows it so a viewer on mobile data knows what the tap costs.
 */
data class AppUpdate(
    val url: String,
    val publishedAt: Long,
    val required: Boolean = false,
    val sizeBytes: Long = 0,
    val latestVersionCode: Int = 0,
    val message: String = "",
) {
    companion object {
        /**
         * The panel publishes ONE update URL/size, and the generic
         * publish (`/download`, `radd-stream.apk`) is the arm64-v8a
         * split only. A 32-bit-only phone (armeabi-v7a, no arm64)
         * offered that file can only fail with
         * INSTALL_FAILED_NO_MATCHING_ABIS, so a known publish shape
         * is rewritten to the matching split the publisher already
         * places beside it (`-latest-armeabi-v7a.apk` /
         * `-armeabi-v7a.apk`, and symmetrically back to arm64).
         * Unknown URL shapes are never guessed at. When the URL is
         * rewritten the published size is the other split's size,
         * so it is dropped to 0 (unpublished) instead of lying.
         * Pure and unit-tested; [supportedAbis] is injectable
         * because Build.SUPPORTED_ABIS is null on the JVM stub.
         */
        internal fun abiMatchedUrl(url: String, supportedAbis: List<String>): String {
            val suffixAt = url.indexOfFirst { it == '?' || it == '#' }
            val path = if (suffixAt >= 0) url.substring(0, suffixAt) else url
            val suffix = if (suffixAt >= 0) url.substring(suffixAt) else ""
            val wantsV7a = "armeabi-v7a" in supportedAbis && "arm64-v8a" !in supportedAbis
            val wantsArm64 = "arm64-v8a" in supportedAbis
            // Published file stem is the brand name slugged
            // (BrandDrift: never hardcode the brand here).
            val stem = Brand.name.lowercase().replace(' ', '-')
            val rewritten = when {
                wantsV7a && path.endsWith("/$stem.apk") ->
                    path.removeSuffix("/$stem.apk") + "/$stem-latest-armeabi-v7a.apk"
                wantsV7a && path.endsWith("-arm64.apk") ->
                    path.removeSuffix("-arm64.apk") + "-armeabi-v7a.apk"
                wantsV7a && (path.endsWith("/download") || path.endsWith("/download/")) ->
                    path.removeSuffix("/") + "/$stem-latest-armeabi-v7a.apk"
                wantsArm64 && path.endsWith("/$stem-latest-armeabi-v7a.apk") ->
                    path.removeSuffix("/$stem-latest-armeabi-v7a.apk") + "/$stem.apk"
                wantsArm64 && path.endsWith("-armeabi-v7a.apk") ->
                    path.removeSuffix("-armeabi-v7a.apk") + "-arm64.apk"
                else -> path
            }
            return rewritten + suffix
        }

        /** Null unless the operator actually published a usable download link. */
        fun from(
            config: VipRemoteConfig?,
            currentVersionCode: Int = 0,
            supportedAbis: List<String> =
                runCatching { Build.SUPPORTED_ABIS?.toList() }.getOrNull() ?: emptyList(),
        ): AppUpdate? {
            val publishedUrl = config?.apkUpdateUrl?.trim().orEmpty()
            if (!WireText.isHttpUrl(publishedUrl)) return null
            val url = abiMatchedUrl(publishedUrl, supportedAbis)
            // A published code is the operator's own verdict on whether this
            // build is behind: at or below it, this build already has the
            // update. A code of 0 means "no code published", and the link
            // alone is the signal, as before.
            // force_update block is the panel's published shape; top-level
            // keys are the older spelling. Either must work.
            val publishedCode = config?.apkUpdateVersionCode?.takeIf { it > 0 }
                ?: config?.forceUpdate?.latestVersionCode ?: 0
            if (publishedCode > 0 && currentVersionCode > 0 &&
                publishedCode <= currentVersionCode
            ) {
                return null
            }
            val minCode = maxOf(
                config?.minVersionCode ?: 0,
                config?.forceUpdate?.minVersionCode ?: 0,
            )
            // Forced only on a sane, satisfiable config: https URL,
            // known current version, and a published latest that
            // actually reaches the minimum. Bad/missing/inconsistent
            // config never locks the viewer out — it degrades to a
            // dismissible soft prompt or nothing.
            val forcedWanted = currentVersionCode > 0 && (
                (minCode > 0 && currentVersionCode < minCode) ||
                    (config?.forceUpdate?.forceUpdate == true &&
                        publishedCode > currentVersionCode)
                )
            val required = forcedWanted &&
                url.startsWith("https://") &&
                publishedCode > currentVersionCode &&
                (minCode <= 0 || publishedCode >= minCode)
            return AppUpdate(
                url = url,
                publishedAt = config?.updatedAt ?: 0L,
                required = required,
                latestVersionCode = publishedCode,
                message = (if (required) {
                    config?.forceUpdate?.forceUpdateMessage
                } else {
                    config?.forceUpdate?.updateMessage
                        ?.takeIf { it.isNotBlank() }
                        ?: config?.forceUpdate?.forceUpdateMessage
                })?.trim()?.take(300).orEmpty(),
                // A rewritten URL is the other ABI split: the panel
                // size belongs to the published (arm64) file.
                sizeBytes = if (url == publishedUrl) config?.apkUpdateSizeBytes ?: 0 else 0,
            )
        }
    }
}

private const val RESERVE_NOTE = """
    Reserved rails awaiting server support (see docs/HANDOFF_appui.md):
      - (none — "Because you watch" shipped with GET /api/v1/related and
        the genre / language jump-off with GET /api/v1/facets.)
    None of these render until the backend returns real rows; they are NOT faked.
    "Most copies" left this list in D2.2: its order already exists as
    sort=trending on /api/v1/posts (most prints and mirrors — no play counts
    exist, so it is not popularity), and the app already calls that sort.
"""

/** The key of the "Because you watch" rail, inserted after "Recently added". */
internal const val BECAUSE_YOU_WATCH_KEY = "because_you_watch"

/**
 * The rails Home actually renders, in order. Pure, so the test can pin the
 * questions that matter without a repository: six rails, "New releases"
 * first and "Most copies" last, and only those two rails ask the server
 * for a sort.
 *
 * Only rails v1 can honestly serve today. `type = null` == recently added
 * (the API default order is newest release year first — v1
 * `_NEWEST_YEAR_SQL DESC, p.id DESC`, v2 year desc — not bare `p.id DESC`;
 * live-verified: the newest rail walks 2027, then 2026). "New releases"
 * is `sort=released` on the same live route — the server ranks by the
 * release_date, today first, then this week, then the most recent, and
 * only a parseable YYYY-MM-DD date counts. "Most copies" is
 * `sort=trending` on the same live route — the server ranks by how many
 * prints and mirrors the catalog holds for a work, because the ledger has
 * no play-count column. The raw name stays here as the order's name; the
 * viewer reads "Popular" ([viewerTitleForPanelSection] maps it at
 * merge, home fix Nov 2026). "Trending" stays unused because it
 * would promise popularity data that does not exist (the same naming rule
 * SearchViewModel's [SearchSort] follows).
 */
internal fun initialHomeSections(): List<HomeSection> = listOf(
    HomeSection(key = NEW_RELEASES_SECTION_KEY, title = "New releases", type = null, sort = "released", loading = true),
    HomeSection(key = "recent", title = "Recently added", type = null, loading = true),
    HomeSection(key = "movie", title = "Movies", type = "movie", loading = true),
    HomeSection(key = "series", title = "Series", type = "series", loading = true),
    HomeSection(key = "season", title = "Complete series", type = "complete_season", loading = true),
    HomeSection(key = "most_sources", title = "Most copies", type = null, sort = "trending", loading = true),
)

/**
 * Regional cinema rails backed directly by `GET /api/v2/browse?industry=` and
 * `GET /api/v1/posts?industry=`. Kept separate from [initialHomeSections] so
 * [initialHomeSections] preserves its pinned 5-rail contract, while live Home
 * exposes Bollywood and South Indian rails right behind them.
 */
internal fun regionalHomeSections(): List<HomeSection> = listOf(
    // 3834 Lane C: Pakistani was missing entirely for the default
    // Desi audience, and the regional rails sat behind every generic
    // rail. Order: Pakistani, Bollywood, South Indian.
    HomeSection(key = "pakistani", title = "Pakistani", type = null, industry = "pakistani", loading = true),
    HomeSection(key = "bollywood", title = "Bollywood", type = null, industry = "bollywood", loading = true),
    HomeSection(key = "south_indian", title = "South Indian", type = null, industry = "south_indian", loading = true),
)

/**
 * 3834 Lane C: Desi regional rails ride right behind New releases +
 * Recently added, not at the very bottom of Home. Existing regional
 * sections (cache restore) keep their rows; missing ones are added.
 * Pure, so the placement is pinned without a ViewModel.
 */
/**
 * Home v4 mockup rails the panel may not supply: Asian Dramas
 * (industry=asian, server answers from original_language/country),
 * Anime (type=anime) and Top 10 Today (sort=trending, the server
 * copy-count/home-rank order; the rail paints 10 numbered cells).
 * Built-in so the mockup slots paint from real server rows even
 * when no panel section owns them; a panel section with the same
 * key wins at merge (mergePanelFeed drops built-ins it owns).
 */
internal fun mockupHomeSections(): List<HomeSection> = listOf(
    HomeSection(key = "asian", title = "Asian Dramas", type = null, industry = "asian", loading = true),
    HomeSection(key = "anime", title = "Anime", type = "anime", loading = true),
    HomeSection(key = "top10", title = "Top 10 Today", type = null, sort = "trending", loading = true),
)

/** Mockup rails appended when missing; existing rows keep their items. Pure. */
internal fun withMockupSections(sections: List<HomeSection>): List<HomeSection> {
    val keys = sections.map { it.key.removePrefix("panel:") }.toSet()
    val missing = mockupHomeSections().filter { it.key !in keys }
    return if (missing.isEmpty()) sections else sections + missing
}

/**
 * Cache/seed restore backfill: a rail missing from the saved payload
 * (panel-owned last session, so never cached; or a rail this build
 * added after the cache was written) must still exist, or loadAll —
 * which only loads sections present — never loads it and the rail is
 * gone for the whole session. Missing initial rails slot back at
 * their initial index; restored rows keep their order and items.
 * A panel twin (panel:<key>) counts as present. Pure.
 */
internal fun withInitialSections(sections: List<HomeSection>): List<HomeSection> {
    val present = sections.map { it.key.removePrefix("panel:") }.toSet()
    val missing = initialHomeSections().withIndex()
        .filter { it.value.key !in present }
    if (missing.isEmpty()) return sections
    val out = sections.toMutableList()
    for ((index, section) in missing) {
        out.add(index.coerceAtMost(out.size), section)
    }
    return out
}

internal fun withRegionalSections(sections: List<HomeSection>): List<HomeSection> {
    val regionalKeys = regionalHomeSections().map { it.key }.toSet()
    val existingRegional = sections.filter { it.key in regionalKeys }
    val rest = sections.filter { it.key !in regionalKeys }
    val regional = regionalHomeSections().map { fresh ->
        existingRegional.firstOrNull { it.key == fresh.key } ?: fresh
    }
    val anchor = rest.indexOfLast {
        it.key == NEW_RELEASES_SECTION_KEY || it.key == RECENT_SECTION_KEY
    }
    if (anchor < 0) return regional + rest
    return rest.take(anchor + 1) + regional + rest.drop(anchor + 1)
}

/**
 * The v2 `industry=` values a Home rail's [HomeSection.industry] key
 * actually filters on. "south_indian" is not a catalog value — the catalog
 * carries the four southern industries — so it expands through
 * [IndustryFilter]; every other key passes through as its single server
 * value, and null stays unfiltered. The v1 fallback keeps the raw key:
 * v1 answers "south_indian" from its own broad clause.
 */
internal fun industryWireValues(industry: String?): List<String>? =
    industry?.let {
        IndustryFilter.entries.firstOrNull { filter -> filter.wireValue == it }
            ?.wireValues?.takeIf { values -> values.isNotEmpty() }
            ?: listOf(it)
    }

/**
 * D2.7: the Home trial note, as a pure decision. The note shows only while the
 * trial is genuinely running (seconds left above zero), the viewer is not already
 * VIP (a VIP has nothing to be warned about), and the viewer has not dismissed it
 * (dismissal is persisted — the note never returns). Days round up, the way
 * [DeviceTrial.daysRemaining] rounds them everywhere else: 20 hours left is
 * "1 day remaining", never "0 days" on a trial that is still live.
 */
internal fun trialNoteDaysRemaining(
    trialSecondsLeft: Double?,
    isVip: Boolean,
    dismissed: Boolean,
): Int? {
    if (isVip || dismissed) return null
    val seconds = trialSecondsLeft ?: return null
    return DeviceTrial.daysRemaining(seconds).takeIf { it > 0 }
}

/**
 * The viewer's word for a panel section's title. The operator's hero slot is
 * titled "Hero" in the panel — a slot name, not a shelf a viewer understands
 * (the Nov 2026 home review flagged the rail under the carousel reading
 * "Hero") — so that rail reads "Featured". "Most copies" reads the same way
 * (Gemini home review, Nov 2026: an internal mirror-count metric that makes
 * the app sound like a torrent index), so that rail reads "Popular":
 * the order underneath is still the server's copy-count sort — the ledger
 * has no play counts — so "Top 10 Today" (the old mapping) promised a
 * measured daily chart that does not exist; "Popular" says what the
 * sort actually is. Making the ranking real (by plays) is a server
 * follow-up. Every other title passes through untouched: the operator owns
 * the names. Pure, so the mapping is assertable without a repository.
 */
internal fun viewerTitleForPanelSection(title: String): String =
    when (title) {
        "Hero" -> "Featured"
        "Most copies" -> "Trending"
        else -> PanelKnobs.brandCleanPanelText(title, 80)
    }

/**
 * The operator's feed, merged over the built-in rails. Pure, so the test can pin
 * the questions that matter without a repository: panel sections first, in the
 * panel's order, then the built-in rails that no panel section owns by key —
 * re-sorted by the panel's `home_section_order` when it published one
 * ([applyPanelRailOrder]); every row the operator hid is dropped from both,
 * because the server hides it too but a phone must never trust one layer
 * alone; a dismissed broadcast never returns until the next app start. A
 * panel section with no rows renders nothing — an empty operator rail is not
 * a loading state.
 */
internal fun mergePanelFeed(
    current: List<HomeSection>,
    config: VipRemoteConfig,
    dismissedBroadcastIds: Set<Int>,
    regionId: String = UserRegion.DEFAULT,
    isVip: Boolean? = null,
    appVersion: String = "",
    currentYear: Int = currentCalendarYear(),
    todayMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    todayDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH),
): Pair<List<HomeSection>, List<PanelBroadcast>> {
    val hidden = config.hiddenWorkIds.toSet()
    // Identity retention: a remote-config poll / packet resolve
    // that re-delivers the same rails must hand back the SAME
    // section instances, or every return/poll rebuilds the feed
    // and posters flash through their loading slot again.
    val currentPanelByKey = current.filter { it.panelManaged }
        .associateBy { it.key }
    val panelSections = config.sections.map { panel ->
        val next = HomeSection(
            key = "panel:${panel.key}",
            title = viewerTitleForPanelSection(panel.title),
            type = null,
            // APK4761: a panel "New releases" rail is still a
            // released claim — future-dated rows never ride it.
            items = panel.items.filter { it.id !in hidden }.let { rows ->
                if (isNewReleasesSectionKey("panel:${panel.key}", panel.title)) {
                    newReleasesOnlyReleased(rows, currentYear, todayMonth, todayDay)
                } else rows
            },
            panelManaged = true,
        )
        currentPanelByKey[next.key]?.takeIf { it == next } ?: next
    }.filter { it.items.isNotEmpty() }
    // Only a panel rail that actually paints owns its built-in
    // twin: an empty (or all-future-filtered / all-hidden) panel
    // section used to delete the built-in rail too, leaving no
    // rail at all for that key.
    val panelKeys = panelSections.map { it.key.removePrefix("panel:") }.toSet()
    // Backfill built-ins a prior merge dropped while the panel
    // owned them: panel now empty must not leave the rail gone
    // for the session. Only keys the current feed carried as a
    // panel rail and the new panel no longer paints backfill;
    // painting panel keys stay owned.
    val currentBuiltIn = current.filter { !it.panelManaged }
    val presentKeys = currentBuiltIn.map { it.key }.toSet()
    val droppedPanelKeys = current.filter { it.panelManaged }
        .map { it.key.removePrefix("panel:") }.toSet() - panelKeys
    val backfill = (initialHomeSections() + regionalHomeSections() +
        mockupHomeSections()).filter {
        it.key in droppedPanelKeys && it.key !in presentKeys
    }
    val builtIn = (currentBuiltIn.filter { it.key !in panelKeys } +
        backfill)
        // The built-ins carry their raw order names ("Most copies"); the
        // viewer reads the mapped word, same as a panel section.
        .map {
            val mappedTitle = viewerTitleForPanelSection(it.title)
            val mappedItems = it.items.filter { post -> post.id !in hidden }.let { rows ->
                if (isNewReleasesSectionKey(it.key, it.title)) {
                    newReleasesOnlyReleased(rows, currentYear, todayMonth, todayDay)
                } else rows
            }
            if (mappedTitle == it.title && mappedItems == it.items) {
                it
            } else {
                it.copy(title = mappedTitle, items = mappedItems)
            }
        }
    val broadcasts = config.broadcasts.filter {
        it.id !in dismissedBroadcastIds && it.title.isNotBlank() &&
            BroadcastTargeting.visible(it, regionId, isVip, appVersion)
    }.map {
        // Panel-served announcement: brand-clean before paint.
        it.copy(
            title = PanelKnobs.brandCleanPanelText(it.title, 120),
            body = PanelKnobs.brandCleanPanelText(it.body, 500),
        )
    }
    // Home fix (Nov 2026): the panel's rail order, applied to the built-in
    // rails — the panel sections above already ride in the panel's own
    // order. An empty order keeps the app's order.
    return dedupeFirstScreenRails(
        panelSections + applyPanelRailOrder(builtIn, config.homeSectionOrder),
    ) to broadcasts
}

/**
 * APK4776 first-screen dedupe: the hero source (first rail) wins —
 * a title already shown on the first screen never repeats in the
 * next rails (Dune/Chosen painted in New Releases and again below).
 * Identity is id/work first, then title+year+season; season and
 * card language stay part of identity, so Season 1/2 and Hindi/
 * Tamil posters are distinct cards, never collapsed. Top 10 is
 * exempt by design (it repeats trending on purpose): it is neither
 * filtered nor seeds the seen set. Only the first
 * [FIRST_SCREEN_RAILS] rails take part; deeper rails may legitimately
 * repeat a title (Movies vs a genre rail). Pure.
 */
internal const val FIRST_SCREEN_RAILS = 4

internal fun dedupeFirstScreenRails(sections: List<HomeSection>): List<HomeSection> {
    fun isTop10(section: HomeSection): Boolean {
        val key = section.key.lowercase().removePrefix("panel:")
        return key.contains("top10") || key.contains("top_10") ||
            section.title.trim().lowercase().contains("top 10")
    }
    fun identityKeys(post: Post): List<String> {
        val season = post.openSeasonEffective?.toString() ?: "title"
        val lang = post.cardLanguageEffective ?: ""
        val keys = mutableListOf<String>()
        if (post.id != 0) keys += "id:${post.id}:$season:$lang"
        post.workId?.takeIf { it > 0 }?.let { keys += "work:$it:$season:$lang" }
        val title = stripScrapeTitleJunk(post.displayTitle).trim().lowercase()
        if (title.isNotBlank()) {
            keys += "title:$title:${post.seasonYear ?: post.year ?: 0}:$season:$lang"
        }
        return keys
    }
    val seen = mutableSetOf<String>()
    return sections.mapIndexed { index, section ->
        if (index >= FIRST_SCREEN_RAILS || isTop10(section)) {
            section
        } else {
            val kept = section.items.filter { post ->
                val keys = identityKeys(post)
                if (keys.any { it in seen }) {
                    false
                } else {
                    seen += keys
                    true
                }
            }
            if (kept.size == section.items.size) section else section.copy(items = kept)
        }
    }
}

/**
 * Home fix (Nov 2026): the panel's rail order, as a pure function so the
 * rule is pinned in a test without a repository. The keys the operator
 * listed move to the front in exactly that order; keys the list does not
 * name keep their relative order behind them; a key the list names that
 * no rail carries is ignored. The order can never drop a rail — a
 * half-written list only re-sorts the rails it names.
 */
internal fun applyPanelRailOrder(
    builtIn: List<HomeSection>,
    order: List<String>,
): List<HomeSection> {
    if (order.isEmpty()) return builtIn
    val byKey = builtIn.associateBy { it.key }
    val ordered = order.mapNotNull { byKey[it] }
    val orderedKeys = ordered.map { it.key }.toSet()
    return ordered + builtIn.filter { it.key !in orderedKeys }
}

/** The built-in rail the hero falls back to when the panel's hero is stale. */
internal const val RECENT_SECTION_KEY = "recent"

/** 3669: the dedicated Kids Mode rail, fetched by genre only while Kids is on. */
internal const val KIDS_FAMILY_SECTION_KEY = "kids_family"

/** The first rail: the latest RELEASED films (`sort=released` on v1). */
internal const val NEW_RELEASES_SECTION_KEY = "new_releases"

/** APK4761: is this section claiming "new releases" (built-in or panel)? */
internal fun isNewReleasesSectionKey(key: String, title: String): Boolean =
    key == NEW_RELEASES_SECTION_KEY || key == "panel:$NEW_RELEASES_SECTION_KEY" ||
        title.trim().equals("New releases", ignoreCase = true)

/**
 * APK4761 future metadata: "New releases" means released. A title
 * whose own year/date is still future (2027 in 2026, or a date
 * later this month) drops out of that rail; it keeps every
 * ordinary rail and its year label stays hidden. Order kept.
 * Pure: today is a parameter.
 */
internal fun newReleasesOnlyReleased(
    items: List<Post>,
    currentYear: Int,
    todayMonth: Int,
    todayDay: Int,
): List<Post> = items.filterNot {
    isFutureRelease(it.year, it.seasonYear, it.releaseDate, currentYear, todayMonth, todayDay)
}

/**
 * Hero (Nov 2026): which rail the banner rides. The panel's sections come
 * first by [mergePanelFeed], so the banner's default is the operator's hero
 * list — but that list is curation, and curation goes stale: the panel once
 * published McLintock! (1963), Tarzan's Revenge, The Stranger (1946) as the
 * six-slide hero while the newest feed walked 2027s. A stale hero shows old
 * films on the first screen, which is exactly the bug the newest sort was
 * built to fix — so a stale panel hero loses the slot to "Recently added".
 *
 * Stale means [isStaleHero]: no title from this year or last. Fresh panel
 * curation is used as-is — the operator may feature a title on purpose, and
 * this never second-guesses a fresh list. A built-in first rail is newest
 * by construction, so it is never stale-checked.
 *
 * Returns null only while the fallback is still in flight: a stale panel
 * hero plus a loading Recent rail means hold the skeleton, never flash the
 * old hero for one frame and then swap it. A Recent rail that failed or came
 * back empty is different — then the stale hero is still better than no
 * hero at all, and it shows.
 */
internal fun selectHeroSection(
    sections: List<HomeSection>,
    currentYear: Int,
    todayMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    todayDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH),
): HomeSection? {
    val first = sections.firstOrNull { it.visible } ?: return null
    // P0 future gate: whichever rail wins, future / null-date
    // current-year rows never headline the hero.
    fun HomeSection.releasedOnly() = copy(
        items = newReleasesOnlyReleased(items, currentYear, todayMonth, todayDay),
    )
    // 4944: a chosen rail whose rows are ALL future/null-date
    // current-year releases to empty - never paint no hero while
    // another visible rail holds released titles (Trending).
    fun firstReleasedOrNull(section: HomeSection?): HomeSection? =
        section?.releasedOnly()?.takeIf { it.items.isNotEmpty() }
    fun anyReleased(): HomeSection? = sections.firstNotNullOfOrNull {
        // Never the stale first rail itself: stale beats nothing
        // only after every other rail failed (pinned tests).
        if (it.visible && it.key != first.key) firstReleasedOrNull(it) else null
    }
    if (!first.panelManaged) return firstReleasedOrNull(first) ?: anyReleased() ?: first.releasedOnly()
    if (!isStaleHero(first.items, currentYear, todayMonth, todayDay)) {
        return firstReleasedOrNull(first) ?: anyReleased() ?: first.releasedOnly()
    }
    // A stale panel hero loses to the freshest built-in rail — "New
    // releases" before "Recently added": the hero rides the latest
    // released films, not the latest scraped ones.
    val newReleases = sections.firstOrNull { it.key == NEW_RELEASES_SECTION_KEY }
    if (newReleases?.visible == true) {
        firstReleasedOrNull(newReleases)?.let { return it }
    }
    if (newReleases?.loading == true) return null
    val recent = sections.firstOrNull {
        it.key == RECENT_SECTION_KEY || it.key == "panel:$RECENT_SECTION_KEY"
    }
    return when {
        recent?.visible == true ->
            firstReleasedOrNull(recent) ?: anyReleased() ?: recent.releasedOnly()
        recent?.loading == true -> null
        else -> anyReleased() ?: first.releasedOnly()
    }
}

/**
 * True when a hero list carries no recent RELEASED title. A year
 * outside 1900..currentYear is not a released year at all (a site
 * mis-parse, never a film), so it cannot make the list fresh — an
 * all-null-year list is stale by the same rule. Fresh means at
 * least one released title from this year or last: a 2025 title
 * in 2026 is fresh, a 1963 list is not. APK4761: a future title
 * (2027 in 2026, or dated later this year) never makes the hero
 * fresh and never headlines it — announced is not released.
 */
internal fun isStaleHero(
    items: List<Post>,
    currentYear: Int,
    todayMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    todayDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH),
): Boolean {
    val newest = items
        .filterNot {
            isFutureRelease(it.year, it.seasonYear, it.releaseDate, currentYear, todayMonth, todayDay)
        }
        .mapNotNull { (it.seasonYear ?: it.year)?.takeIf { y -> y in 1900..currentYear } }
        .maxOrNull() ?: return true
    return newest < currentYear - 1
}

/**
 * FIX 9 (Home network calls, audit S-3): the per-session cache of the
 * v2-vs-v1 route decision, one entry per rail.
 *
 * A rail that falls back to v1 once — because v2 answered empty (a type
 * the v2 side cannot serve) or because v2 did not answer at all (null:
 * HTTP, IO or parse failure, see [CatalogRepository.browseWorksV2]) —
 * goes straight to v1 on every later load in this Home session, instead
 * of paying the v2 probe again and then the v1 call. A rail v2 serves
 * keeps using v2. The cache lives in the ViewModel, so a new Home open
 * re-probes v2 from scratch — a transient outage never strands a rail
 * on v1 past the session. Rails load in parallel ([HomeViewModel.loadAll]
 * uses `async`/`awaitAll`), so the map is a [ConcurrentHashMap]: several
 * rails may record their decision at once.
 *
 * Deliberately per-rail, not session-wide: a v2 failure for one rail
 * (a type v2 cannot serve, or a bad parameter) says nothing about the
 * other rails, so a global "v2 is down" flag would wrongly push healthy
 * rails onto v1. Each rail earns its own decision from its own answer.
 */
internal class HomeRouteDecisions {
    private val v2ByRail = ConcurrentHashMap<String, Boolean>()

    /** True when the rail may try v2 first; false goes straight to the v1 fallback. */
    fun useV2(key: String): Boolean = v2ByRail[key] != false

    /** v2 answered this rail with a non-empty page — v2 serves it. */
    fun recordV2Served(key: String) {
        v2ByRail[key] = true
    }

    /** v2 answered this rail with nothing, or did not answer at all — use v1 next time. */
    fun recordV2NotServed(key: String) {
        v2ByRail[key] = false
    }

    fun clear() = v2ByRail.clear()
}

/**
 * One Home rail load's identity: the section it may write, the load
 * generation ([epoch], allocated when the load was *requested*, so a
 * delayed coroutine cannot mint itself newer than a later request),
 * a per-begin [sequence] distinguishing two begins inside one epoch,
 * and the host-isolation [cacheGeneration] + catalog [server] the
 * load started under (server null = not known yet when it began).
 */
internal data class HomeSectionLoadToken(
    val sectionKey: String,
    val epoch: Long,
    val sequence: Long,
    val cacheGeneration: String?,
    val server: String?,
)

/**
 * Per-section load-token guard for Home rails.
 *
 * Rails load in parallel and re-load independently (refresh, retry,
 * server switch, a new "Because you watch" seed, the Kids rail), so
 * an older load for one rail can finish after a newer load for the
 * same rail — and used to overwrite the newer rows/loading/error
 * wholesale. Every section load now carries a [HomeSectionLoadToken]
 * and may write its section only while [isCurrent]: it is still the
 * latest load begun for *that* section, and the cache generation /
 * server it started under are still the current ones.
 *
 * Deliberately per-section, not a global load lock: superseding one
 * rail never blocks or invalidates another rail's load. The shared
 * epoch counter only orders *requests* — a load begun for an older
 * epoch (a `loadAll` requested before a retry, whose coroutine only
 * got to this rail afterwards) can never become the section's
 * latest, while its sibling rails still load normally.
 *
 * [invalidateAll] is the server-switch barrier: every token begun
 * up to now stops being current, and a pre-switch epoch that only
 * reaches [begin] after the switch is born stale — even if the
 * viewer switches back to the same server (A -> B -> A), the old
 * load cannot resurrect. Loads requested after the switch carry a
 * higher epoch and proceed.
 *
 * Pure and synchronized, so the policy is pinned in a unit test
 * without a ViewModel; rail loads read it from parallel coroutines.
 */
internal class HomeSectionLoadTokens {
    private var epochCounter: Long = 0L
    private var sequenceCounter: Long = 0L
    private var invalidatedThroughEpoch: Long = 0L
    private var latestLoadAllEpoch: Long = 0L
    private val latestBySection = mutableMapOf<String, HomeSectionLoadToken>()

    /** A new request generation for a single-section load. */
    @Synchronized
    fun nextEpoch(): Long = ++epochCounter

    /**
     * A new request generation for a whole-Home load. Remembered so
     * an older `loadAll` finishing late cannot overwrite the newer
     * one's summary state (refreshing/fatal/cache save); a
     * single-section load in between does not supersede it.
     */
    @Synchronized
    fun nextLoadAllEpoch(): Long {
        val epoch = ++epochCounter
        latestLoadAllEpoch = epoch
        return epoch
    }

    @Synchronized
    fun isLatestLoadAllEpoch(epoch: Long): Boolean = epoch == latestLoadAllEpoch

    /**
     * Begin the load of [sectionKey] requested at [epoch]. The
     * returned token is the section's latest — and may write —
     * unless a newer-epoch load for the same section already began
     * or [epoch] predates an [invalidateAll] barrier, in which case
     * the token is born stale and [isCurrent] is false from the
     * start (the caller skips the fetch and touches no state).
     */
    @Synchronized
    fun begin(
        sectionKey: String,
        epoch: Long,
        cacheGeneration: String?,
        server: String?,
    ): HomeSectionLoadToken {
        val token = HomeSectionLoadToken(
            sectionKey = sectionKey,
            epoch = epoch,
            sequence = ++sequenceCounter,
            cacheGeneration = cacheGeneration,
            server = server,
        )
        if (epoch <= invalidatedThroughEpoch) return token
        val latest = latestBySection[sectionKey]
        if (latest != null && latest.epoch > epoch) return token
        latestBySection[sectionKey] = token
        return token
    }

    /** True while [token] is still the latest load begun for its section. */
    @Synchronized
    fun isLatest(token: HomeSectionLoadToken): Boolean =
        latestBySection[token.sectionKey] == token

    /**
     * True while [token] may still write its section: latest for
     * the section, same cache generation it began under, and same
     * server (a null on either side is "not known yet", not a
     * different server — the server-switch barrier is what drops a
     * load that began before the server was known).
     */
    @Synchronized
    fun isCurrent(
        token: HomeSectionLoadToken,
        cacheGeneration: String?,
        server: String?,
    ): Boolean =
        isLatest(token) &&
            token.cacheGeneration == cacheGeneration &&
            (token.server == null || server == null || token.server == server)

    /** Server-switch barrier: no load requested up to now may write again. */
    @Synchronized
    fun invalidateAll() {
        invalidatedThroughEpoch = epochCounter
        latestBySection.clear()
    }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val syncedProgressDao: SyncedProgressDao,
    private val favoritesRepository: FavoritesRepository,
    private val followedSeriesRepository: FollowedSeriesRepository,
    private val titleFeedbackRepository: TitleFeedbackRepository,
    private val adCadence: AdCadenceGovernor,
    private val adFreeReader: AdFreeReader,
    private val settingsRepository: ServerSettingsRepository,
    private val syncAccountRepository: SyncAccountRepository,
    private val connectivityProbe: ConnectivityProbe,
    /** FIX 9: the watcher already polls `/remote-config` — Home reads its body, never fetches it. */
    private val remoteConfigWatcher: RemoteConfigWatcher,
    /** REA #5: the "Downloads For You" ledger — what Smart Downloads fetched. */
    private val downloadsForYouDao: DownloadsForYouDao,
    /** REA #5: the keeps list, so the row shows only episodes still on the device. */
    private val cacheRepository: CacheRepository,
    /**
     * Bundled Home seed (Nov 2026): the first-open rows shipped in the APK.
     * Nullable with a null default so call sites that do not carry it keep
     * compiling — Hilt provides the real source.
     */
    private val bundledSeedSource: BundledHomeSeedSource? = null,
    /**
     * Lane4b busy truth for Home warm (download in flight).
     * Nullable with a null default, same pattern as
     * [bundledSeedSource]: Hilt provides the real environment,
     * direct test construction stays unchanged, and no field
     * injection is relied on inside a @HiltViewModel.
     */
    private val probeEnvironment:
        com.raddstream.app.data.probe.ProbeEnvironment? = null,
    /** Predictive prewarm shared starter; null in hand-built tests. */
    private val mintWarmStarter: MintWarmStarter? = null,
    /** Signed home packet; null in hand-built tests. */
    private val homePacketRepository: HomePacketRepository? = null,
) : ViewModel() {

    /**
     * Lane C: Continue Watching in history order, before the
     * offline-first reorder — kept so coming back online restores
     * the viewer's real order instead of the offline one.
     */
    @Volatile private var continueWatchingBase: List<ResumeTile> = emptyList()

    /** Lane4b: last Home mint-warm pass, for the cooldown gate. */
    @Volatile private var lastHomeMintWarmPassAtMs: Long? = null

    private fun homeWarmBusyNow(): Boolean = homeWarmBusy(
        inPip = com.raddstream.app.player.PipModeState.inPip.value,
        playbackActive =
            com.raddstream.app.data.probe.ProbePlaybackGate
                .isPlaybackActive,
        downloadActive =
            runCatching { probeEnvironment?.isDownloadActive() ?: false }
                .getOrDefault(false),
    )

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState = _uiState.asStateFlow()

    /** A URL the viewer already declined stays declined for this app session. */
    private var dismissedUpdateUrl: String? = null

    /** Persisted soft-update dismissal (version code); loaded lazily. */
    @Volatile private var dismissedUpdateVersion: Int = 0

    /** A broadcast the viewer dismissed stays dismissed for this app session. */
    private val dismissedBroadcastIds = mutableSetOf<Int>()

    /** FIX 9: the per-session v2-vs-v1 route decision, one entry per rail. */
    private val routeDecisions = HomeRouteDecisions()

    /** Per-section load tokens: a stale rail load never overwrites a newer one. */
    private val sectionLoadTokens = HomeSectionLoadTokens()

    /**
     * The catalog server this Home is loading from, as last seen by
     * [observeServerChange] (null until its first emission). Carried
     * in every section load token so a completion from the previous
     * server cannot write over the new server's rails.
     */
    @Volatile private var homeServerUrl: String? = null

    /** One packet sync at a time; server switch/kill cancels it. */
    private var homePacketJob: Job? = null

    /**
     * Retain-across-tabs: Home composition is disposed when another
     * tab/detail is on top, and nav restoreState for Home stays
     * false on purpose (APK4510 ghost segment). The ViewModel is
     * the retained owner (Home is the popUpTo anchor), so scroll
     * position and entered rails live here and HomeScreen seeds
     * its list/entrance from them on return — no jump to top, no
     * re-stagger, no image flash from a rebuilt feed.
     */
    @Volatile var homeScrollIndex: Int = 0
        private set
    @Volatile var homeScrollOffset: Int = 0
        private set
    private val enteredRailKeysRetained = mutableSetOf<String>()

    fun rememberHomeScroll(index: Int, offset: Int) {
        homeScrollIndex = index.coerceAtLeast(0)
        homeScrollOffset = offset.coerceAtLeast(0)
    }

    fun enteredRailKeysSnapshot(): Set<String> =
        synchronized(enteredRailKeysRetained) { enteredRailKeysRetained.toSet() }

    fun rememberEnteredRailKey(key: String) {
        synchronized(enteredRailKeysRetained) { enteredRailKeysRetained += key }
    }

    /** Epoch ms until painted Home data counts fresh (packet TTL
     *  or last successful load + HOME_FRESH_TTL_MS); 0 = stale. */
    @Volatile private var homeFreshUntilMs: Long = 0L

    /** Begin a single-section load requested right now, under the current generation/server. */
    private fun beginSectionLoad(sectionKey: String): HomeSectionLoadToken =
        sectionLoadTokens.begin(
            sectionKey = sectionKey,
            epoch = sectionLoadTokens.nextEpoch(),
            cacheGeneration = CacheGeneration.current,
            server = homeServerUrl,
        )

    private fun isCurrentSectionLoad(token: HomeSectionLoadToken): Boolean =
        sectionLoadTokens.isCurrent(token, CacheGeneration.current, homeServerUrl)

    init {
        observeConnectivity()
        observeContinueWatching()
        observeFavorites()
        observeDownloadsForYou()
        observeTrialNote()
        observeKidsMode()
        observeRegion()
        observePanelControl()
        _uiState.update { it.copy(sections = withMockupSections(withRegionalSections(initialHomeSections()))) }
        // Feel-instant S8: warm the connection at Home first paint, once
        // per process — the first search or detail tap then never pays TLS
        // + cold connection. The repository's own guard makes this a no-op
        // after the first call, and it never blocks the paint: the call
        // runs on a background scope and swallows its own failures.
        // Detail keeps its own call as the deep-link backstop.
        viewModelScope.launch { catalogRepository.warmConnectionIfNeeded() }
        // Gap A5: cache-first — the saved Home renders before the network
        // answers, and the refresh runs behind it. The restore is awaited
        // first so a fresh load can never be overwritten by stale rows.
        viewModelScope.launch {
            // Packet/cache paint first (restoreCachedHome), then:
            // fresh paint = no refetch (only missing/empty/error
            // rails load); stale paint = stale-while-revalidate
            // behind the painted rows, no spinner over them;
            // no paint = the ordinary foreground load.
            val freshUntilMs = restoreCachedHome()
            homeFreshUntilMs = freshUntilMs
            val nowMs = System.currentTimeMillis()
            when {
                homeIsFresh(freshUntilMs, nowMs) ->
                    loadAll(force = false)
                _uiState.value.sections.any { it.items.isNotEmpty() } ->
                    loadAll(force = true, background = true)
                else -> loadAll(force = true)
            }
        }
        loadFacets()
        // FIX 9: no duplicate `/remote-config` fetch — the watcher already
        // polls it; Home observes the watcher's body instead.
        observeRemoteConfig()
        observeServerChange()
        askAppOpenAd()
    }

    /** The seed post id the "Because you watch" rail is loaded for, or null when no rail is loaded. */
    private var relatedSeedId: Int? = null

    /**
     * E2 "For you": the favourites the row's anchor can be drawn from.
     * The state only keeps the ids ([HomeUiState.favoriteIds]), so the
     * full rows live here — updated by [observeFavorites], read by
     * [refreshForYou]. Never leaves this ViewModel.
     */
    private var latestFavorites: List<FavoritePost> = emptyList()

    /**
     * The app-open surface, asked once per Home entry and capped at one impression per four hours
     * of wall clock.
     *
     * Nothing is awaited and nothing is rendered from the answer, and that is the whole design: an
     * app-open ad that the first frame had to wait for *is* the 10-second timer redirect the owner
     * ruled out, in a different costume. The governor records the impression when a network can fill
     * the slot and answers `None` when it cannot, and a `None` costs this screen exactly the work of
     * one suspended call — no placeholder, no spinner, no held catalog.
     */
    /** Live offline flag: airplane mode flips the banner without a reload. */
    private fun observeConnectivity() {
        viewModelScope.launch {
            var wasOffline = false
            connectivityProbe.observe().collect { networkClass ->
                val offlineNow = networkClass == NetworkClass.NONE
                _uiState.update { it.copy(isOffline = offlineNow) }
                // Reconnect is not a manual refresh: a flapping
                // slow SIM used to force every rail + packet +
                // facets on each reconnect. Fresh Home does
                // nothing; stale/error Home revalidates behind
                // its painted rows.
                if (wasOffline && !offlineNow) {
                    val state = _uiState.value
                    val stale = !homeIsFresh(
                        homeFreshUntilMs, System.currentTimeMillis(),
                    )
                    if (state.sections.any { it.error != null } || stale) {
                        if (state.sections.any { it.items.isNotEmpty() }) {
                            loadAll(
                                force = true, background = true,
                                allowPrewarm = false,
                            )
                        } else {
                            refresh()
                        }
                    }
                }
                wasOffline = offlineNow
                // Lane C: offline flips the Continue rail to saved-first
                // (and back online restores history order) live.
                publishContinueWatching()
                // Mint warm is Wi-Fi/unmetered speculation only: the
                // network turning metered (or dropping) cancels every
                // in-flight warm race at once.
                // Owner 04:20 PKT: mobile net races too (small seed);
                // only a dropped network cancels in-flight warms.
                if (networkClass == NetworkClass.NONE) {
                    MintWarmStore.cancelInFlight(reason = "offline")
                }
            }
        }
    }

    private fun askAppOpenAd() {
        viewModelScope.launch {
            val adFree = adFreeReader.isAdFree()
            adCadence.offer(AdSurface.APP_OPEN, adFree = adFree)
        }
    }

    /**
     * Continue watching, from rows this device wrote while playing and, when a sync pass
     * pulled a newer position for the same scope, the server's timestamp. The merge is pure
     * ([WatchHistoryMerge]) and drops any handle this device cannot name — a card must never
     * be a guess at what a server row was.
     *
     * A row leaves here as a [ResumeTile], not a bare [Post]: where viewing stopped is the
     * only reason this rail exists, and a tile that hides it is indistinguishable from any
     * other poster on the page.
     */
    /**
     * Lane C: paint Continue Watching from [continueWatchingBase] —
     * offline, episodes Smart Downloads saved on this device lead;
     * online, plain history order. Returns what was painted.
     */
    private suspend fun publishContinueWatching(): List<ResumeTile> {
        val offline = _uiState.value.isOffline
        val offlineKeys = if (!offline) {
            emptySet()
        } else {
            runCatching { downloadsForYouDao.listAll() }
                .getOrDefault(emptyList())
                .map { Triple(it.postId, it.season, it.episode) }
                .toSet()
        }
        val items = continueWatchingOfflineFirst(
            continueWatchingBase, offlineKeys, offline,
        )
        _uiState.update { it.copy(continueWatching = items) }
        return items
    }

    private fun observeContinueWatching() {
        viewModelScope.launch {
            combine(
                watchHistoryDao.observeRecent(WatchHistoryMerge.DEFAULT_LIMIT * 2),
                syncedProgressDao.observeRecent(WatchHistoryMerge.DEFAULT_LIMIT * 2),
                favoritesRepository.observeRefusedIds(),
            ) { local, synced, refused ->
                // A resume row is a cached surface like any other: it names a work this device
                // watched, and the ledger may have been refused an answer about it since.
                // `flagOf` is a constant null because `watch_history` keeps no adult column — the
                // table is written by playback, and no payload ever told us a flag. Null is "not
                // told", which [AdultPolicy] reads as no evidence either way, so the refusal is
                // what removes a card here and a 200 later puts it back.
                //
                // A4-F2: the second half of the pair is whether this device has
                // ANY history rows — finished titles included. The merge above
                // drops finished rows from the rail, so `continueWatching` is
                // empty both for a viewer who finished everything and for a
                // viewer who never pressed play; only the raw local list tells
                // the two apart, and only the first one earns the "No active
                // shows" line (see HomeUiState.hasWatchHistory).
                AdultPolicy.listableRows(
                    rows = WatchHistoryMerge.merge(local, synced),
                    flagOf = { null },
                    refusedOf = { it.postId in refused },
                ) to local.isNotEmpty()
            }
                // 1-23: a corrupt Room DB throws on the first query — a
                // torn file must empty the rail, never crash the launch.
                .catch { emit(emptyList<WatchHistoryEntity>() to false) }
                .collect { (rows, hasHistory) ->
                    // Lane C: only truly resumable tiles paint, and
                    // offline the saved episodes lead (see
                    // [publishContinueWatching]).
                    continueWatchingBase = rows.mapNotNull { ResumeTile.of(it) }
                        .filter { isResumableTile(it) }
                    val items = publishContinueWatching()
                    _uiState.update { it.copy(hasWatchHistory = hasHistory) }
                    syncBecauseYouWatch(items.firstOrNull()?.post?.id)
                    refreshForYou()
                }
        }
    }

    /**
     * GET /api/v1/facets — the browse jump-off chips. One call per Home
     * load; a failed call means no chips, never a failed Home, and the
     * last good facets stay on screen rather than being wiped by a
     * failed refresh.
     */
    private fun loadFacets() {
        viewModelScope.launch {
            val facets = try {
                catalogRepository.getFacets()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (facets != null) {
                _uiState.update { it.copy(facets = facets) }
            }
        }
    }

    /**
     * The "Because you watch" rail, seeded from the first Continue Watching
     * post. Sweep (7 Dec 2026): it no longer renders as its own rail —
     * it loads as a HIDDEN source ([HomeSection.hidden]) whose rows feed
     * the single personalised row, "For you" (see [refreshForYou]):
     * two adjacent personalised rails read as the same shelf twice, and
     * the /related rows are worth more as ranker input than as a second
     * shelf. It is inserted after "Recently added" and loaded once; a
     * later refresh reloads it like any other rail through [loadSection].
     * A new seed replaces the rail and reloads it; no seed removes it.
     * A seed that is already loaded is a no-op, so a re-emitted watch
     * history does not reload the rail for nothing.
     */
    private fun syncBecauseYouWatch(seedPostId: Int?) {
        if (seedPostId == relatedSeedId) return
        relatedSeedId = seedPostId
        val current = _uiState.value.sections
        if (seedPostId == null) {
            if (current.any { it.key == BECAUSE_YOU_WATCH_KEY }) {
                _uiState.update { state ->
                    state.copy(sections = state.sections.filterNot { it.key == BECAUSE_YOU_WATCH_KEY })
                }
            }
            return
        }
        val existing = current.firstOrNull { it.key == BECAUSE_YOU_WATCH_KEY }
        val section = (existing ?: HomeSection(
            key = BECAUSE_YOU_WATCH_KEY,
            title = "Because you watch",
            type = null,
            loading = true,
            hidden = true,
        )).copy(relatedWorkId = seedPostId, loading = true, error = null, hidden = true)
        val sections = if (existing != null) {
            current.map { if (it.key == BECAUSE_YOU_WATCH_KEY) section else it }
        } else {
            val index = current.indexOfFirst { it.key == "recent" }
                .takeIf { it >= 0 }?.plus(1) ?: 1
            current.toMutableList().apply { add(index.coerceIn(0, size), section) }
        }
        _uiState.update { it.copy(sections = sections) }
        // Token minted at request time: a load for the previous seed
        // finishing after this one can never overwrite the new seed's rail.
        val token = beginSectionLoad(section.key)
        viewModelScope.launch { loadSection(section, token) }
    }

    /**
     * E2 "For you": re-pick the personalised row from this device's own
     * history. The pool is every rail's items; the exclusions are
     * everything the viewer already has (watched, saved, followed) plus
     * the hero and every rail above the row's slot, so the row never
     * repeats a title and render-time dedupe never eats it. The followed
     * list is a one-shot Room read (there is no Flow for it) — a failure
     * reads as "nothing followed", never a failed Home. A recompute that
     * lands on the row already on screen is a no-op: the observers that
     * call this fire on every position write while a title plays, and a
     * no-op update must not recompose the page for nothing. There is no
     * loop here: nothing that reads `sections` calls this back.
     */
    private fun refreshForYou() {
        viewModelScope.launch {
            // The "For you" row is personalisation, never a launch blocker.
            // Run 15 proved it: Home crashed twice with an NPE inside this
            // computation on a fresh install ("Radd keeps stopping"), so the
            // Search tab could never be reached. Any failure here skips the
            // row and Home still loads.
            try {
                // A repository that RETURNS null (instead of throwing)
                // defeats getOrDefault, so coerce null to empty as well.
                val followed = runCatching { followedSeriesRepository.getAllFollowed() }
                    .getOrDefault(emptyList()) ?: emptyList()
                // REA #2: the viewer's thumbs, read once per refresh like the
                // followed list — a failure reads as "no votes", never a
                // failed Home. The repository already guards its own read.
                val feedback = titleFeedbackRepository.allFeedback() ?: emptyMap()
                val state = _uiState.value
                val sections = state.sections
                val index = forYouInsertIndex(sections)
                val excluded = buildList {
                    // Sweep (7 Dec 2026): the hidden "Because you watch"
                    // source rail sits above the row's slot, but its rows are
                    // the row's pool, not its competition — excluding them
                    // here would make the merge a no-op (the ranker could
                    // never pick a related title). Every other rail above
                    // the slot still excludes its titles, as before.
                    sections.take(index).filterNot { it.hidden }.forEach { section ->
                        section.items.forEach { post ->
                            add(ForYouWork(post.workRef, post.displayTitle, post.year, post.id))
                        }
                    }
                    selectHeroSection(sections, currentCalendarYear())?.items.orEmpty()
                        .forEach { post ->
                            add(ForYouWork(post.workRef, post.displayTitle, post.year, post.id))
                        }
                    state.continueWatching.forEach { tile ->
                        add(ForYouWork(tile.workRef, tile.post.displayTitle, tile.post.year, tile.post.id))
                    }
                    latestFavorites.forEach { favorite ->
                        add(
                            ForYouWork(
                                favorite.workRef,
                                favorite.cleanTitle?.takeIf { it.isNotBlank() } ?: favorite.title,
                                favorite.year?.toIntOrNull(),
                                favorite.id,
                            ),
                        )
                    }
                    followed.forEach { series ->
                        add(
                            ForYouWork(
                                series.workRef,
                                series.cleanTitle?.takeIf { it.isNotBlank() } ?: series.title,
                                null,
                            ),
                        )
                    }
                }
                val fresh = selectForYou(
                    watched = state.continueWatching,
                    favorites = latestFavorites,
                    followed = followed,
                    pool = sections.flatMap { it.items },
                    excluded = excluded,
                    kidsMode = state.kidsMode,
                    feedback = feedback,
                )
                // REA #2: publish the row's percentages for Detail — and
                // clear them when the row drops, so a stale % never outlives
                // the row that minted it. REA #4: publish the row itself for
                // the shuffle — the player give-up card draws from the same
                // pool, so it clears with the row too.
                MatchScoreStore.set(fresh?.matchScores.orEmpty())
                ForYouPoolStore.set(fresh)
                _uiState.update { current ->
                    val existing = current.sections.firstOrNull { it.key == FOR_YOU_KEY }
                    if (existing == fresh) {
                        current
                    } else {
                        current.copy(sections = insertForYouSection(current.sections, fresh))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Skip the row — Home still loads.
            }
            // REA #5: the Home load is the moment the rails exist to
            // resolve the row's tiles from — rebuild it here as well as
            // on ledger changes, so a fetch that landed while Home was
            // open appears without a reload.
            rebuildDownloadsForYouRow()
        }
    }

    /**
     * REA #5: the "Downloads For You" row — rebuilt whenever the ledger
     * changes and whenever the "For you" row is recomputed (the Home
     * load). The keeps list is read fresh on every rebuild, so an
     * episode the player auto-deleted never lingers in the row past the
     * next rebuild.
     */
    private fun observeDownloadsForYou() {
        viewModelScope.launch {
            // 1-23: a corrupt Room DB throws on the first query — degrade
            // to an empty rail, never crash the launch.
            downloadsForYouDao.observeAll()
                .catch { emit(emptyList()) }
                .collect {
                    rebuildDownloadsForYouRow()
                }
        }
    }

    private fun rebuildDownloadsForYouRow() {
        viewModelScope.launch {
            val entries = runCatching { downloadsForYouDao.listAll() }.getOrDefault(emptyList())
            val liveHandles = runCatching { cacheRepository.list() }
                .getOrDefault(emptyList())
                .mapNotNull { it.resourceId }
                .toSet()
            val pool = _uiState.value.sections.flatMap { it.items }
            val row = buildDownloadsForYouSection(entries, pool, liveHandles)
            _uiState.update { current ->
                current.copy(sections = insertDownloadsForYouSection(current.sections, row))
            }
        }
    }

    /**
     * Session 121 (P-26): the hero's My List toggle reads live — a favorite added
     * on the details page flips the hero's button without a reload, and vice versa.
     */
    private fun observeFavorites() {
        viewModelScope.launch {
            // 1-23: a corrupt Room DB throws on the first query — degrade
            // to an empty My List, never crash the launch.
            favoritesRepository.getAllFavorites()
                .catch { emit(emptyList()) }
                .collect { favorites ->
                    latestFavorites = favorites
                    _uiState.update {
                        it.copy(
                            favoriteIds = favorites.map { fav -> fav.id }.toSet(),
                            favoriteWorkRefs = favorites.mapNotNull { fav -> fav.workRef }.toSet(),
                            // H11: the My List strip reads the same saved rows
                            // the My List screen shows, through the same
                            // title-suffix stripping.
                            savedPosts = favorites.map { myListDisplayPost(it) },
                        )
                    }
                    refreshForYou()
                }
        }
    }

    /**
     * MX #7 — Kids Lock: one flag from DataStore. Flipping it only flips
     * the flag — the raw lists stay whole underneath, so the screen
     * re-filters in place and turning the mode off restores the full Home
     * with no re-fetch.
     */
    private fun observePanelControl() {
        viewModelScope.launch {
            settingsRepository.panelControl.collect { panel ->
                _uiState.update { it.copy(railCards = panel.railCards) }
            }
        }
    }

    /** Region choice ranks Home live; a Settings change re-ranks at once. */
    private fun observeRegion() {
        viewModelScope.launch {
            settingsRepository.userRegion.collect { region ->
                val clean = UserRegion.normalize(region)
                if (_uiState.value.regionId != clean) {
                    _uiState.update { it.copy(regionId = clean) }
                }
            }
        }
    }

    /**
     * Named-language chip (Hindi/Urdu/Punjabi): fetch that language
     * from the server once, so the chip shows the catalog's real
     * titles instead of only what the generic rails happened to
     * load. Dual/Eng Sub/Original are badge truth over loaded rows
     * and need no pool. A failed fetch leaves the local filter as
     * the honest fallback; the next tap retries.
     */
    /** Wires whose server pool already landed this process. A
     *  seeded (local-rows) pool is not in here, so its server
     *  fetch still runs and replaces the seed. */
    private val languagePoolFetched = mutableSetOf<String>()

    fun ensureLanguagePool(filter: HomeFilter) {
        viewModelScope.launch { loadLanguagePool(filter) }
    }

    /**
     * Batch 0.1: idle prefetch of every named-language pool,
     * sequential, after Home rails land — first Urdu/Punjabi/
     * Hindi tap then paints from pool/cache (<300ms re-tap
     * budget) instead of waiting network every process. The
     * repository Room cache persists each pool across processes
     * (SWR), so a later cold open answers stale at once too.
     */
    private fun prefetchLanguagePools() {
        if (_uiState.value.kidsMode) return
        viewModelScope.launch {
            for (filter in LANGUAGE_POOL_PREFETCH_ORDER) {
                loadLanguagePool(filter)
            }
        }
    }

    private suspend fun loadLanguagePool(filter: HomeFilter) {
        val wire = homeLanguageWireValue(filter) ?: return
        val state = _uiState.value
        if (wire in languagePoolFetched || wire in state.languagePoolLoading) return
        // Cached paint first: real matching rows already loaded
        // paint this frame; the server pool replaces them.
        val seed = if (wire in state.languagePools) emptyList()
            else languagePoolSeed(state.sections, wire)
        _uiState.update {
            it.copy(
                languagePoolLoading = it.languagePoolLoading + wire,
                languagePools = if (seed.isNotEmpty()) {
                    it.languagePools + (wire to seed)
                } else {
                    it.languagePools
                },
            )
        }
        val posts = runCatching {
            catalogRepository.getPosts(language = wire, page = 1, limit = 24).results.distinctBy { it.listKey }
        }.getOrNull()
        if (posts != null) languagePoolFetched += wire
        _uiState.update { current ->
            current.copy(
                languagePoolLoading = current.languagePoolLoading - wire,
                languagePools = if (posts != null) {
                    current.languagePools + (wire to posts)
                } else {
                    // Failed fetch keeps the seeded local rows as
                    // the honest fallback; next tap retries.
                    current.languagePools
                },
            )
        }
    }

    private fun observeKidsMode() {
        viewModelScope.launch {
            settingsRepository.kidsModeActive.collect { active ->
                _uiState.update { it.copy(kidsMode = active) }
                if (active) ensureKidsRail()
                refreshForYou()
            }
        }
    }

    /**
     * 3669 Kids Home empty: insert (once) and load the Family rail at
     * the front, so Kids Home has real kid titles even when the
     * general rails' first pages hold none. Adult mode hides it in
     * [HomeUiState.visibleSections]; it is never cached (HomeCache
     * drops genre rails) and a refresh reloads it only in Kids Mode.
     */
    private fun ensureKidsRail() {
        val existing = _uiState.value.sections.firstOrNull { it.key == KIDS_FAMILY_SECTION_KEY }
        if (existing == null) {
            val rail = HomeSection(
                key = KIDS_FAMILY_SECTION_KEY,
                title = "Family picks",
                type = null,
                genre = "family",
                loading = true,
            )
            _uiState.update { it.copy(sections = listOf(rail) + it.sections) }
            val token = beginSectionLoad(rail.key)
            viewModelScope.launch { loadSection(rail, token) }
        } else if (existing.items.isEmpty() && !existing.loading) {
            val token = beginSectionLoad(existing.key)
            viewModelScope.launch { loadSection(existing, token) }
        }
    }

    /**
     * Gap A5: show the last good Home instantly. A corrupt or empty cache
     * is a no-op — the network load below proceeds exactly as before.
     * With no usable cache at all (a fresh install, or a corrupt one),
     * the bundled seed renders real rows instead of skeletons, and the
     * live load behind it replaces each rail as it answers. lastHomeSyncMs
     * stays null for the seed: it is not a sync, and stamping it as one
     * would print a "synced X ago" line a fresh install never earned.
     * Returns epoch ms until the painted rows count fresh
     *  (packet fresh-until, or cache stamp + HOME_FRESH_TTL_MS);
     *  0 when seed/nothing painted, so the caller revalidates. */
    private suspend fun restoreCachedHome(): Long {
        // Home packet first paint: verified public rails from disk,
        // before cache/seed/network. Server+generation bound in the
        // repository; a mismatch paints nothing and falls through.
        val packet = runCatching { homePacketRepository?.stored() }
            .getOrNull()
        if (packet != null && packet.sections.isNotEmpty()) {
            val merged = withContext(Dispatchers.Default) {
                mergePanelFeed(
                    _uiState.value.sections,
                    VipRemoteConfig(sections = packet.sections),
                    dismissedBroadcastIds,
                ).first
            }
            _uiState.update {
                it.copy(
                    sections = merged,
                    lastHomeSyncMs = packet.generatedAt * 1000L,
                )
            }
            return packet.freshUntilMs()
        }
        val json = runCatching { settingsRepository.homeCacheJson.first() }.getOrNull()
        // Perf (Scope A): Gson decode off Main — this runs in
        // viewModelScope (Main) in front of first paint, and the
        // payload is every rail's rows. The generation/server gate
        // below is still read AFTER the decode, so a flip that
        // lands while decoding still keeps pre-flip rails off
        // screen; only the finished snapshot publishes, on Main.
        val payload = json?.let { decodeHomeCacheOffMain(it) }
        // Generation P1: pre-flip (or other-server) rails never
        // paint — during a failed purge, or before cold reconcile
        // finishes, the stamp is the only thing between the purge
        // log and a stale Home. Skip = network load, as no cache.
        val paintable = payload?.takeIf {
            homeCachePaintable(
                payload = it,
                generation = CacheGeneration.current,
                server = runCatching { settingsRepository.serverUrl.first() }.getOrNull(),
                purging = CacheGeneration.purging.get(),
            )
        }
        if (paintable != null) {
            // Restore + merge off Main too; toList() publishes an
            // immutable snapshot even when a merge step returns its
            // input list unchanged.
            val merged = withContext(Dispatchers.Default) {
                withMockupSections(withRegionalSections(withInitialSections(restoreHomeSections(paintable)))).toList()
            }
            _uiState.update {
                it.copy(sections = merged, lastHomeSyncMs = paintable.updatedAtMs)
            }
            return paintable.updatedAtMs + HOME_FRESH_TTL_MS
        }
        // Asset read + seed Gson decode on IO, never Main.
        val seed = BundledHomeSeed.loadOffMain(readJson = { bundledSeedSource?.readJson() }) ?: return 0L
        val merged = withContext(Dispatchers.Default) {
            withMockupSections(withRegionalSections(withInitialSections(restoreSeedSections(seed)))).toList()
        }
        _uiState.update { it.copy(sections = merged) }
        return 0L
    }

    /**
     * Gap A5: keep the cache behind the screen — only a load that
     * actually returned rows. Generation P1: [generationAtStart] is
     * captured at load entry; a load that started pre-flip and
     * lands post-purge drops its save instead of re-saving pre-flip
     * rails as fresh cache under the new generation.
     */
    private suspend fun saveHomeCacheIfWorthwhile(generationAtStart: String?) {
        if (generationAtStart != CacheGeneration.current ||
            CacheGeneration.purging.get()
        ) return
        // Only cacheable rows count: a state that is all seed has nothing
        // the server answered, and saving it would stamp the seed as the
        // last good Home. cachedSectionsOf drops seeded (and panel/for-you)
        // rails, so an all-seed state saves nothing at all.
        // One snapshot for both the worthiness check and the
        // encode: reading the state twice could check one publish
        // and cache the next.
        val sections = _uiState.value.sections.toList()
        val cacheable = cachedSectionsOf(sections)
        if (cacheable.none { it.items.isNotEmpty() }) return
        val nowMs = System.currentTimeMillis()
        val server = runCatching { settingsRepository.serverUrl.first() }.getOrNull()
        // Perf (Scope A): Gson encode off Main. The generation is
        // re-checked after the encode as well as before it — a
        // flip/purge that lands while encoding must drop this
        // save, not resurrect pre-flip rails as fresh cache.
        val json = encodeHomeCacheOffMain(sections, nowMs, generationAtStart, server)
        if (generationAtStart != CacheGeneration.current ||
            CacheGeneration.purging.get()
        ) return
        runCatching { settingsRepository.saveHomeCacheJson(json) }
        _uiState.update { it.copy(lastHomeSyncMs = nowMs) }
    }

    /**
     * Session 121 (P-26): the hero's My List toggle — the same add/remove the details page uses.
     *
     * A v2 row has no v1 post id (its `id` is the negative work-id sentinel),
     * so Room cannot key it: the toggle first resolves the work to its v1 post
     * through the `work_ref` bridge and toggles THAT row. An unresolvable work
     * is a no-op here — the detail screen runs the same resolution and is the
     * place that can say why.
     */
    fun toggleFavorite(post: Post) {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("home", "favorite-toggle")
        viewModelScope.launch {
            val target = resolveV1Post(post) ?: return@launch
            if (favoritesRepository.isFavorite(target.id).first()) {
                favoritesRepository.removeFavorite(target.id)
            } else {
                favoritesRepository.addFavorite(target)
            }
        }
    }

    /** The v1 post for a row, or the row itself when it already is one. Null when unresolvable. */
    private suspend fun resolveV1Post(post: Post): Post? {
        if (post.workId == null) return post
        val ref = post.workRef?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            catalogRepository.getPosts(workRef = ref, page = 1, limit = 1).results.firstOrNull()
        }.getOrNull()
    }

    /**
     * Phase 7 (D1): remove one title from Continue Watching. The server row goes
     * first (the `removeProgress` endpoint the app defined but never called),
     * then the local rows — the tile disappears either way, because a row the
     * server kept while the device forgot it would come back on the next sync.
     * The tile is kept in memory for Undo: the position it held is the one
     * thing a re-watch cannot give back.
     */
    private var lastRemovedTile: ResumeTile? = null

    fun removeFromContinueWatching(tile: ResumeTile) {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("home", "continue-remove")
        lastRemovedTile = tile
        _uiState.update { it.copy(removedResumeTitle = tile.post.title) }
        viewModelScope.launch {
            runCatching {
                syncAccountRepository.removeProgress(
                    workRef = tile.workRef,
                    season = tile.season,
                    episode = tile.episode,
                )
            }
            runCatching { watchHistoryDao.remove(tile.workRef, tile.season, tile.episode) }
            runCatching { syncedProgressDao.remove(tile.workRef, tile.season, tile.episode) }
        }
    }

    /** Put the removed tile back: the local row first, then a forced progress report. */
    fun undoRemoveFromContinueWatching() {
        val tile = lastRemovedTile ?: return
        lastRemovedTile = null
        _uiState.update { it.copy(removedResumeTitle = null) }
        viewModelScope.launch {
            runCatching {
                watchHistoryDao.insertIfAbsent(
                    WatchHistoryEntity(
                        workRef = tile.workRef,
                        postId = tile.post.id,
                        title = tile.post.title,
                        posterUrl = tile.post.posterUrl,
                        seasonNumber = tile.season,
                        episodeNumber = tile.episode,
                        positionMs = tile.positionMs,
                        durationMs = tile.durationMs,
                        updatedAt = System.currentTimeMillis(),
                        imdbRating = tile.post.imdbRating,
                    ),
                )
            }
            runCatching {
                syncAccountRepository.reportProgress(
                    workRef = tile.workRef,
                    season = tile.season,
                    episode = tile.episode,
                    positionMs = tile.positionMs,
                    durationMs = tile.durationMs,
                    forced = true,
                )
            }
        }
    }

    fun clearRemovedResumeNotice() {
        lastRemovedTile = null
        _uiState.update { it.copy(removedResumeTitle = null) }
    }

    /**
     * 3819: server switch must reload Home by itself. Before, retained
     * Home kept old-server rails + catalog-trouble until manual Retry.
     */
    private fun observeServerChange() {
        viewModelScope.launch {
            var firstEmission = true
            settingsRepository.serverUrl
                .distinctUntilChanged()
                .collect { server ->
                    // Record the identity on every emission (the
                    // first included) so section load tokens carry
                    // the server they started under; only a change
                    // after the first reloads Home, as drop(1) did.
                    homeServerUrl = server
                    if (firstEmission) {
                        firstEmission = false
                        return@collect
                    }
                    routeDecisions.clear()
                    homePacketJob?.cancel()
                    // Barrier before the reset/reload: no load
                    // requested under the old server may write a
                    // rail again, even one that only reaches its
                    // section after the switch (or after switching
                    // back). The reload below requests fresh tokens.
                    sectionLoadTokens.invalidateAll()
                    _uiState.update {
                        it.copy(
                            sections = withMockupSections(withRegionalSections(initialHomeSections())),
                            fatal = null,
                        )
                    }
                    loadAll(force = true)
                    loadFacets()
                }
        }
    }

    fun refresh() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("home", "refresh")
        // Pull-to-refresh bypasses packet freshness: re-check the
        // signed manifest now, paint the new packet if it landed.
        val packetConfig = remoteConfigWatcher.lastConfig.value?.packet
        if (homePacketRepository != null && packetConfig != null) {
            homePacketJob?.cancel()
            homePacketJob = viewModelScope.launch {
                val packet = runCatching {
                    homePacketRepository.resolve(packetConfig, force = true)
                }.getOrNull()
                val config = remoteConfigWatcher.lastConfig.value
                if (packet != null && config != null) {
                    mergeRemoteConfig(config, packet.sections)
                }
            }
        }
        loadAll(force = true)
        loadFacets()
        // FIX 9: a manual refresh asks the watcher to re-read
        // `/remote-config`; the new body flows back through
        // [observeRemoteConfig] instead of a second fetch here.
        remoteConfigWatcher.refreshNow()
    }

    /**
     * REA #4 (Netflix, Nov 2026): one tap, one title — a weighted random
     * pick from the "For you" pool ([ForYouPoolStore]), so the viewer who
     * cannot choose still gets instant play. Null when the ranker has no
     * row (yet), so the button that calls this is never offered then.
     * The last pick lives in the store, so a shuffle here and a shuffle
     * on the player give-up card never repeat each other.
     */
    fun playSomething(): Post? = ForYouPoolStore.pick()

    fun dismissUpdate() {
        val notice = _uiState.value.updateNotice
        dismissedUpdateUrl = notice?.url
        // Soft prompt: remember the dismissed version across
        // launches. Forced updates are never dismissible, so a
        // required notice reaching here (download opened) must not
        // record a dismissal that could hide a later force.
        if (notice != null && !notice.required &&
            notice.latestVersionCode > 0
        ) {
            dismissedUpdateVersion = notice.latestVersionCode
            viewModelScope.launch {
                runCatching {
                    settingsRepository.setDismissedUpdateVersion(
                        notice.latestVersionCode)
                }
            }
        }
        _uiState.update { it.copy(updateNotice = null) }
    }

    fun dismissBroadcast(id: Int) {
        dismissedBroadcastIds.add(id)
        _uiState.update { it.copy(broadcasts = it.broadcasts.filter { broadcast -> broadcast.id != id }) }
    }

    /**
     * The trial note, read the way Settings reads the same countdown: collected,
     * not sampled, so a grant that landed while Home was closed shows up on the
     * next open. Mirrors SettingsViewModel.observeTrial — the seconds the server
     * said were left, minus the time since this device heard the answer. The
     * entitlement is only a veto for a *known* VIP: a null entitlement (no key,
     * or not loaded yet) does not hide the note, because the trial is granted
     * to the install itself and most trial viewers hold no key at all.
     */
    private fun observeTrialNote() {
        viewModelScope.launch {
            combine(
                settingsRepository.trialRecordedAtMs,
                settingsRepository.trialNoteDismissed,
                syncAccountRepository.entitlement,
            ) { recordedAtMs, dismissed, entitlement ->
                val seconds = if (recordedAtMs <= 0L) {
                    null
                } else {
                    DeviceTrial.secondsRemaining(
                        storedSecondsRemaining = settingsRepository.trialSecondsRemaining.first(),
                        storedAtMs = recordedAtMs,
                        nowMs = com.raddstream.app.data.TrustedClock.nowMs(),
                    )
                }
                trialNoteDaysRemaining(seconds, isVip = entitlement.entitledNow(), dismissed = dismissed)
            }.collect { days ->
                _uiState.update { it.copy(trialDaysRemaining = days) }
            }
        }
    }

    /** The trial note is dismissed once, for good — the dismissal is persisted. */
    fun dismissTrialNote() {
        _uiState.update { it.copy(trialDaysRemaining = null) }
        viewModelScope.launch {
            settingsRepository.setTrialNoteDismissed(true)
        }
    }

    /**
     * FIX 9 (Home network calls, audit S-3): Home no longer fetches
     * `/remote-config` itself. The watcher (started in
     * `Application.onCreate`) already polls it every 5 minutes; this
     * observes the watcher's last good body and applies the same update
     * notice + panel feed whenever a new body arrives. A manual refresh
     * asks the watcher to re-read ([RemoteConfigWatcher.refreshNow])
     * instead of fetching here, so Home never pays the duplicate call.
     * The body arrives when the watcher's poll completes — on a warm
     * start it is already there, so the panel feed lands with the rails.
     * Remote config is decoration on Home: an unreachable endpoint or a
     * malformed body must never turn into an error banner over a catalog
     * that loaded fine. One fetch serves three things — the update
     * notice, the panel's sections and broadcasts, and the hide list —
     * so a phone that got the body has all of them or none.
     */
    private fun observeRemoteConfig() {
        viewModelScope.launch {
            remoteConfigWatcher.lastConfig
                .filterNotNull()
                .collect { config -> applyRemoteConfig(config) }
        }
    }

    /**
     * The update notice + panel/packet feed for one remote-config
     * body. Eligible packet users paint packet sections (config may
     * be slim=1 with no sections); kill/disabled/rollout-out clears
     * the packet and rebuilds live rails at once, in memory too.
     */
    private suspend fun applyRemoteConfig(config: VipRemoteConfig) {
        if (config.settingsUnavailable) return
        val repo = homePacketRepository
        val eligibility = repo?.let {
            runCatching { it.eligibility(config.packet) }.getOrNull()
        } ?: HomePacketEligibility.ABSENT
        when (eligibility) {
            HomePacketEligibility.ELIGIBLE -> {
                val stored = runCatching { repo?.stored() }.getOrNull()
                mergeRemoteConfig(config, stored?.sections)
                // Fresh packet already paints: resolve() would
                // only return it again and merge a second time
                // (feed rebuild + poster flash on every poll).
                // Stale packet paints above and revalidates
                // behind it below — stale-while-revalidate.
                if (stored != null &&
                    stored.isFresh(System.currentTimeMillis()) &&
                    stored.epoch == config.packet?.epoch
                ) {
                    homeFreshUntilMs = maxOf(
                        homeFreshUntilMs, stored.freshUntilMs(),
                    )
                    return
                }
                homePacketJob?.cancel()
                homePacketJob = viewModelScope.launch {
                    val packet = runCatching {
                        repo?.resolve(config.packet)
                    }.getOrNull()
                    if (packet != null) {
                        mergeRemoteConfig(config, packet.sections)
                    } else if (config.sections.isEmpty()) {
                        // Slim config + no packet: ask watcher for
                        // full sections (packet no longer fresh, so
                        // it will choose slim=3) and load built-ins.
                        remoteConfigWatcher.refreshNow()
                        loadAll(force = false)
                    }
                }
            }
            HomePacketEligibility.DISABLED -> {
                homePacketJob?.cancel()
                // Merge live sections first: packet rails leave the
                // screen now, not after file deletion.
                mergeRemoteConfig(config, null)
                viewModelScope.launch {
                    runCatching { repo?.clear() }
                    if (config.sections.isEmpty()) {
                        remoteConfigWatcher.refreshNow()
                    }
                    loadAll(force = false)
                }
            }
            HomePacketEligibility.ABSENT -> mergeRemoteConfig(config, null)
        }
    }

    private suspend fun mergeRemoteConfig(
        config: VipRemoteConfig,
        packetSections: List<PanelSection>?,
    ) {
        if (config.settingsUnavailable) return
        val effective = if (packetSections != null) {
            config.copy(sections = packetSections, items = emptyMap())
                .also { it.packet = config.packet }
        } else config
        if (dismissedUpdateVersion == 0) {
            dismissedUpdateVersion = runCatching {
                settingsRepository.dismissedUpdateVersion.first()
            }.getOrDefault(0)
        }
        val notice = AppUpdate.from(config, Brand.versionCode)
            ?.takeUnless { it.url == dismissedUpdateUrl }
            ?.takeUnless {
                !it.required && it.latestVersionCode > 0 &&
                    dismissedUpdateVersion >= it.latestVersionCode
            }
        val regionId = try {
            settingsRepository.userRegion.first()
        } catch (_: Exception) {
            UserRegion.DEFAULT
        }
        val isVip = syncAccountRepository.entitlement.value
            ?.let { it.entitledNow() }
        val keysBefore = _uiState.value.sections.map { it.key }.toSet()
        _uiState.update { state ->
            val (sections, broadcasts) = mergePanelFeed(
                state.sections, effective, dismissedBroadcastIds,
                regionId = regionId, isVip = isVip,
                appVersion = Brand.versionName,
            )
            state.copy(
                sections = sections, broadcasts = broadcasts,
                updateNotice = notice,
            )
        }
        val newEmptyBuiltIn = _uiState.value.sections.any {
            it.key !in keysBefore && !it.panelManaged && !it.forYou &&
                it.items.isEmpty() && it.error == null
        }
        if (newEmptyBuiltIn) loadAll(force = false)
        refreshForYou()
    }

    fun retrySection(key: String) {
        val section = _uiState.value.sections.firstOrNull { it.key == key } ?: return
        // A panel rail has nothing to retry: its rows come with the config, and the
        // next refresh re-fetches them. Retrying through the posts route would
        // overwrite the operator's rail with a generic list. A "For you" rail
        // has nothing to retry either: its rows are computed, not loaded, and
        // the next history change re-picks them.
        if (section.panelManaged || section.forYou) return
        // Token minted at request time, so this retry supersedes any
        // older in-flight load of the same rail (and only that rail).
        val token = beginSectionLoad(section.key)
        // loadSection is suspend (it hits the repository); run it on the ViewModel's scope.
        viewModelScope.launch { loadSection(section, token) }
    }

    private var lastVisibleRetryAt = 0L
    private var visibleRetryStreak = 0
    /** One Home top-20 warm at a time: a reload cancels the stale pass. */
    private var homeWarmJob: Job? = null

    /**
     * Returning to Home: fresh data = nothing (the retained feed
     * just paints). Stale data = one background revalidation
     * behind the painted rows, no spinner, no prewarm burst.
     * Failed rails retry with growing backoff (10s/20s/40s/80s)
     * instead of re-firing on every tab return; manual Retry on
     * the row itself stays immediate.
     */
    fun onHomeVisible(nowMillis: Long = System.currentTimeMillis()) {
        val state = _uiState.value
        if (state.isRefreshing || state.sections.any { it.loading }) return
        if (state.sections.none { it.error != null }) {
            visibleRetryStreak = 0
            if (!homeIsFresh(homeFreshUntilMs, nowMillis) &&
                state.sections.any { it.items.isNotEmpty() }
            ) {
                // Claim the window before loading so a quick
                // tab bounce cannot stack revalidations; a
                // failed pass leaves rows painted and the next
                // stale return after the TTL tries again.
                homeFreshUntilMs = nowMillis + HOME_FRESH_TTL_MS
                loadAll(force = true, background = true, allowPrewarm = false)
            }
            return
        }
        if (nowMillis - lastVisibleRetryAt <
            homeVisibleRetryDelayMs(visibleRetryStreak)
        ) return
        lastVisibleRetryAt = nowMillis
        visibleRetryStreak++
        loadAll(force = false)
    }

    private fun loadAll(
        force: Boolean,
        background: Boolean = false,
        allowPrewarm: Boolean = true,
    ) {
        // Generation P1: fetch-start stamp for the cache save below.
        val generationAtStart = CacheGeneration.current
        // Request generation allocated now, not when the coroutine
        // runs: a loadAll requested later supersedes this one even
        // if this body is scheduled after it.
        val loadEpoch = sectionLoadTokens.nextLoadAllEpoch()
        viewModelScope.launch {
            // A newer loadAll was already requested: it owns the
            // rails and the summary state, so this stale pass
            // touches nothing. (A single-section retry does not
            // supersede a loadAll — only its own rail's token.)
            if (!sectionLoadTokens.isLatestLoadAllEpoch(loadEpoch)) return@launch
            // Read once per load, not per rail: the banner that reads this
            // says "offline" about the load that just happened, and four
            // rails asking the same question would answer four times.
            val offline = connectivityProbe.current() == NetworkClass.NONE
            // Background revalidation paints over retained rows:
            // no pull spinner, no fatal clear over a good feed.
            val paintBehindRows = background &&
                _uiState.value.sections.any { it.items.isNotEmpty() }
            _uiState.update {
                it.copy(
                    isRefreshing = !paintBehindRows,
                    fatal = if (paintBehindRows) it.fatal else null,
                    isOffline = offline,
                )
            }
            // The rows before this load, so the cache is only re-stamped when
            // the network actually returned new rows: re-saving the restored
            // rows with a fresh timestamp after a failed refresh would claim
            // a freshness the load never earned.
            val beforeItems = _uiState.value.sections.associate { it.key to it.items }
            try {
                coroutineScope {
                    // Head rails + Top 10 first, bounded in
                    // flight: 12 unbounded v2->v1 chains on a
                    // slow SIM starved the last rail into
                    // "Could not load". Tokens are still begun
                    // upfront, so a queued rail a newer request
                    // claimed is born stale and skipped.
                    val gate = Semaphore(HOME_RAIL_CONCURRENCY)
                    _uiState.value.sections
                        .filter { !it.panelManaged && !it.forYou && (it.genre == null || _uiState.value.kidsMode) && (it.items.isEmpty() || it.error != null || force) }
                        .sortedBy { homeLoadPriority(it.key) }
                        .map { section ->
                            val token = sectionLoadTokens.begin(
                                sectionKey = section.key,
                                epoch = loadEpoch,
                                cacheGeneration = CacheGeneration.current,
                                server = homeServerUrl,
                            )
                            async {
                                gate.withPermit { loadSection(section, token) }
                            }
                        }
                        .awaitAll()
                }
                // A newer loadAll began while these rails loaded:
                // it owns isRefreshing/fatal and the post-load work
                // (For-you re-pick, prewarm, cache save), so this
                // stale completion writes none of it.
                if (!sectionLoadTokens.isLatestLoadAllEpoch(loadEpoch)) return@launch
                _uiState.update { state ->
                    val loadable = state.sections.filter { !it.panelManaged && !it.forYou }
                    val allFailed = loadable.isNotEmpty() && loadable.all { it.error != null && it.items.isEmpty() }
                    state.copy(
                        isRefreshing = false,
                        hasLoadedHome = true,
                        fatal = if (allFailed) "Couldn't load right now. Try again in a moment." else state.fatal,
                    )
                }
                if (_uiState.value.sections.none { it.error != null }) {
                    visibleRetryStreak = 0
                    homeFreshUntilMs = maxOf(
                        homeFreshUntilMs,
                        System.currentTimeMillis() + HOME_FRESH_TTL_MS,
                    )
                }
                // The rails just re-dealt the candidate pool, so the
                // personalised row is re-picked from the fresh rows.
                refreshForYou()
                // 3892 prewarm newest/top20: detail+recipes+quality/
                // audio/subtitle plans cached sequential, NO mint/
                // video preload (data/battery). Play then races
                // cached plan instantly.
                // Same audio word Detail itself sends, or the warm keys a
                // different coalesce/cache entry and Detail duplicates the
                // request anyway (the poster-press fix). Offline warms
                // nothing; a reload cancels the stale pass instead of
                // stacking a second 20-title pass on the same bandwidth.
                homeWarmJob?.cancel()
                if (!offline && allowPrewarm) homeWarmJob = viewModelScope.launch {
                    val startedAtMs = System.currentTimeMillis()
                    // Owner 24 Dec: same predictive race on mobile
                    // net — metered/Data Saver shrink budgets and
                    // seed caps below, they do not stop the pass.
                    // Busy play/download still wins every byte.
                    val dataSaver = runCatching {
                        settingsRepository.dataSaver.first()
                    }.getOrDefault(true)
                    val audio = detailWarmAudio(
                        runCatching { settingsRepository.userRegion.first() }
                            .getOrDefault(UserRegion.DEFAULT),
                    )
                    // Predictive prewarm (24 Dec): rank by tap
                    // probability — Continue first, then visible
                    // row/position, hero-size art, trending rail,
                    // language match — instead of raw section
                    // order, which warmed deep rails before the
                    // titles actually painted first.
                    val stateNow = _uiState.value
                    val continueKeys = stateNow.visibleContinueWatching
                        .map { prewarmKeyOf(it.post) }.toSet()
                    val candidates = mutableListOf<
                        com.raddstream.app.player.recipe.PrewarmCandidate>()
                    val postByKey = LinkedHashMap<String, Post>()
                    stateNow.visibleContinueWatching.forEachIndexed { col, tile ->
                        val key = prewarmKeyOf(tile.post)
                        postByKey.putIfAbsent(key, tile.post)
                        candidates += com.raddstream.app.player.recipe
                            .PrewarmCandidate(
                                key = key,
                                surface = com.raddstream.app.player.recipe
                                    .PrewarmSurface.HOME,
                                rowIndex = 0, colIndex = col,
                                posterSizeClass = 3,
                                isContinueWatching = true,
                            )
                    }
                    stateNow.visibleSections.forEachIndexed { row, section ->
                        section.items.forEachIndexed { col, post ->
                            val key = prewarmKeyOf(post)
                            postByKey.putIfAbsent(key, post)
                            candidates += com.raddstream.app.player.recipe
                                .PrewarmCandidate(
                                    key = key,
                                    surface = com.raddstream.app.player.recipe
                                        .PrewarmSurface.HOME,
                                    rowIndex = row + 1, colIndex = col,
                                    posterSizeClass = if (row == 0) 3 else 1,
                                    isContinueWatching = key in continueKeys,
                                    isTrending = section.sort == "trending",
                                    languageMatch = audio != null &&
                                        post.language?.contains(
                                            audio, ignoreCase = true,
                                        ) == true,
                                )
                        }
                    }
                    val warmLevel = mintWarmStarter?.gate()
                        ?: com.raddstream.app.player.recipe.PrewarmLevel.DETAIL_ONLY
                    // No starter (hand-built tests): old detail-only
                    // top-20 warm, no mint.
                    val detailBudget = if (mintWarmStarter == null) 20 else
                        com.raddstream.app.player.recipe.prewarmDetailBudget(
                            mintWarmStarter.onWifi(), warmLevel,
                            dataSaver = dataSaver,
                            metered = connectivityProbe.isMetered(),
                        )
                    val panelPrewarmCount = runCatching {
                        settingsRepository.panelControl.first().prewarmCount
                    }.getOrDefault(12)
                    val raceNetwork = when (connectivityProbe.current()) {
                        NetworkClass.WIFI -> RaceNetwork.WIFI
                        NetworkClass.NONE -> RaceNetwork.OFF
                        else -> RaceNetwork.MOBILE
                    }
                    val budget = raceBudget(raceNetwork, panelPrewarmCount)
                    val mintBudget = com.raddstream.app.player.recipe
                        .prewarmMintBudget(
                            mintWarmStarter?.onWifi() == true, warmLevel,
                            panelPrewarmCount,
                            dataSaver = dataSaver,
                            metered = connectivityProbe.isMetered(),
                        )
                    val warm = com.raddstream.app.player.recipe
                        .rankPrewarmCandidates(candidates, detailBudget)
                        .mapNotNull { postByKey[it.key] }
                    // Predictive queue (24 Dec follow-up): the
                    // old pass fetched detail serially, title by
                    // title, so title 12's race started seconds
                    // after title 1's. One bounded queue now:
                    // batch-shelf recipes for ranked
                    // visible+surrounding 24, detail in parallel
                    // for the detail budget, mint races for the
                    // mint budget (Wi-Fi 12/3-parallel, mobile
                    // 6/2 small seed, saver 2/2), probe-budget
                    // admitted, scroll supersedes offscreen.
                    val mintCooldownElapsed =
                        homeMintWarmCooldownElapsed(
                            lastHomeMintWarmPassAtMs,
                            System.currentTimeMillis(),
                        )
                    val batchWarm = com.raddstream.app.player.recipe
                        .rankPrewarmCandidates(candidates, 24)
                        .mapNotNull { postByKey[it.key] }
                    val starter = mintWarmStarter
                    if (starter != null && !homeWarmBusyNow()) {
                        if (mintCooldownElapsed && mintBudget > 0) {
                            lastHomeMintWarmPassAtMs =
                                System.currentTimeMillis()
                        }
                        starter.queueWarmPosts(
                            posts = warm,
                            source = MintWarmSource.HOME,
                            totalTitles = detailBudget,
                            mintTitles = if (mintCooldownElapsed) {
                                mintBudget
                            } else {
                                0
                            },
                            batchPosts = batchWarm,
                        ) { warmed, mintWarmed ->
                            Log.i(
                                "HomePrewarm",
                                "warmed=" + warmed +
                                    " mintWarmed=" + mintWarmed +
                                    " net=" + raceNetwork +
                                    " budgetTitles=" + budget.titles +
                                    " parallel=" + budget.parallelTitles +
                                    " seedBytes=" + budget.seedBytes +
                                    " audio=" + (audio ?: "none") +
                                    " ms=" + (System.currentTimeMillis() -
                                        startedAtMs),
                            )
                        }
                    } else if (starter == null) {
                        // Hand-built tests: detail-only serial warm.
                        for (post in warm) {
                            if (connectivityProbe.current() ==
                                NetworkClass.NONE) break
                            catalogRepository.prefetchDetailFor(
                                post, audio = audio, warm = true,
                            )
                        }
                    }
                }
                val changed = _uiState.value.sections.any { it.items != beforeItems[it.key] }
                if (changed) saveHomeCacheIfWorthwhile(generationAtStart)
                // Batch 0.1: rails painted — idle-prefetch language
                // pools behind them (never gates first paint).
                if (!offline && allowPrewarm) prefetchLanguagePools()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A stale loadAll's failure must not paint fatal
                // over the newer load that superseded it.
                if (sectionLoadTokens.isLatestLoadAllEpoch(loadEpoch)) {
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            hasLoadedHome = true,
                            fatal = friendlyNetworkError(error, "Couldn't load right now. Try again in a moment."),
                        )
                    }
                }
            }
        }
    }

    private var lastScrollPrewarmRailKey: String = ""

    /**
     * Scroll predictive queue (24 Dec follow-up): as rails
     * paint, the visible rail plus its neighbours queue for
     * detail+mint — poster-only scroll-ahead left the titles
     * the viewer actually reached recipe-cold. Same rail
     * re-reported spends nothing; a new rail supersedes the
     * old queue and cancels offscreen races in the starter.
     * Busy playback/download/offline queue nothing.
     */
    fun prewarmHomeVisibleRows(
        rows: List<HomeSection>,
        firstVisibleRail: Int,
    ) {
        val starter = mintWarmStarter ?: return
        if (rows.isEmpty() || homeWarmBusyNow()) return
        if (connectivityProbe.current() == NetworkClass.NONE) return
        val railOrder = com.raddstream.app.player.recipe
            .visibleNeighbourOrder(
                total = rows.size,
                firstVisible = firstVisibleRail,
                visibleCount = 1,
                neighbourRadius = 2,
                cap = 3,
            )
        if (railOrder.isEmpty()) return
        val railKey = railOrder.joinToString(",") { rows[it].key }
        if (railKey == lastScrollPrewarmRailKey) return
        lastScrollPrewarmRailKey = railKey
        // Visible rail titles first, then neighbour rails;
        // first 6 per rail (painted + next posters).
        val posts = railOrder.flatMap { rail ->
            rows[rail].items.take(6)
        }.distinctBy { prewarmKeyOf(it) }
        if (posts.isEmpty()) return
        starter.queueWarmPosts(
            posts = posts,
            source = MintWarmSource.HOME,
            totalTitles = 12,
            mintTitles = 12,
            batchPosts = posts,
        )
    }

    /**
     * Home mint warm for one top title: same print Detail's top-link
     * pre-resolve would pick (best playable, VIP-aware, stepped down
     * to a free print), same starting band Play locks (the viewer's
     * set default, else the 480p Auto start), best+2 race registered
     * in [MintWarmStore] for Detail to join. Silent on any failure —
     * Detail then races at open exactly as before. The runner carries
     * no reporter; Detail reports `played` with its own runner when it
     * joins a Home winner. Returns true when a race is registered.
     */
    private suspend fun mintWarmTopTitle(
        post: Post,
        detail: com.raddstream.app.network.models.PostDetail,
    ): MintWarmStore.Entry? =
        mintWarmStarter?.warmPost(
            post, detail, MintWarmSource.HOME, intent = false,
        )

    private suspend fun loadSection(
        section: HomeSection,
        token: HomeSectionLoadToken,
        attempt: Int = 0,
        staleReloads: Int = 0,
    ) {
        if (section.panelManaged) return
        // "For you" is computed from history, never loaded: a posts call
        // here would overwrite the picks with a generic freshest-first
        // list. The guard is the belt to the braces in [loadAll], which
        // never hands this section over in the first place.
        if (section.forYou) return
        // Born stale (a newer load claimed this rail, or a server
        // switch intervened): skip the fetch, touch no state — the
        // newer load owns the rail's loading flag.
        if (!markSectionIfCurrent(token) { it.copy(loading = true, error = null) }) {
            reloadStaleSectionOnce(section, token, staleReloads)
            return
        }
        try {
            val results = when {
                section.relatedWorkId != null -> {
                    // "Because you watch": the dedicated route, seeded from
                    // the first Continue Watching post. An empty page hides
                    // the rail; the v2 list cannot serve a seed, so there
                    // is no v2 path here.
                    catalogRepository.getRelated(
                        workId = section.relatedWorkId, page = 1, limit = 18,
                    ).results
                }
                section.genre != null -> {
                    // 3669 Kids rail: genre ask on v1 (v2 browse has no
                    // genre), wider page — the kids filter vets rows
                    // at paint, so fetch enough to survive it.
                    // 3677: an old server silently ignores genre=family
                    // (no such key in GENRE_FILTER_SQL before this fix)
                    // and answers unfiltered trending, which vetting
                    // emptied — Kids Home blank despite facet counts.
                    // Vet here, and if too few survive, top up from
                    // genre=animation (a key old servers do answer;
                    // family titles are routinely Animation+Family),
                    // vetted the same way. Only kid rows are stored,
                    // so no adult row rides the rail into hero/ForYou.
                    val family = catalogRepository.getPosts(
                        genre = section.genre,
                        sort = "trending",
                        page = 1,
                        limit = 40,
                    ).results.filter { KidsLock.isKidAppropriate(it) }
                    if (family.size >= 8) {
                        family
                    } else {
                        val animation = runCatching {
                            catalogRepository.getPosts(
                                genre = "animation",
                                sort = "trending",
                                page = 1,
                                limit = 40,
                            ).results
                        }.getOrDefault(emptyList())
                            .filter { KidsLock.isKidAppropriate(it) }
                        (family + animation).distinctBy {
                            it.workRef ?: "${it.id}:${it.displayTitle}"
                        }
                    }
                }
                section.sort == "released" -> {
                    // "New releases": v2 has no release_date to sort by
                    // (cat_works carries only a year), so the rail goes
                    // straight to v1's sort=released — no v2 call to fail
                    // first (v2 answers 400 on an unknown sort, and the
                    // null would fall back here anyway). The way "Most
                    // copies" skips v2 for trending below.
                    // APK4761: fetch wider, then drop future-dated
                    // rows — sort=released can head with next
                    // month/year titles, and filtering an 18-row
                    // page could empty a rail that has released
                    // titles right behind them.
                    val now = Calendar.getInstance()
                    newReleasesOnlyReleased(
                        catalogRepository.getPosts(
                            type = section.type,
                            industry = section.industry,
                            sort = section.sort,
                            page = 1,
                            limit = 30,
                        ).results,
                        now.get(Calendar.YEAR),
                        now.get(Calendar.MONTH) + 1,
                        now.get(Calendar.DAY_OF_MONTH),
                    ).take(18)
                }
                else -> {
                    // Phase 7 (M1): the v2 list first — one row per work, keyset-safe —
                    // with the v1 list as the fallback. An empty v2 page falls back too:
                    // a section type the v2 side cannot serve must not read as "no titles".
                    // A rail that asks for a server sort ("Most copies") keeps
                    // it on both paths; the others ask for freshest-first ("newest").
                    // "New releases" never reaches here — it goes straight to v1
                    // above, because v2 has no release_date to sort by.
                    // FIX 9: the route decision is cached per rail per session —
                    // a rail that fell back to v1 once goes straight to v1,
                    // instead of paying the v2 probe again on every load.
                    val page = if (routeDecisions.useV2(section.key)) {
                        catalogRepository.browseWorksV2(
                            type = section.type,
                            sort = section.sort ?: "newest",
                            limit = 18,
                            industries = industryWireValues(section.industry),
                        )
                    } else {
                        null
                    }
                    if (page != null && page.posts.isNotEmpty()) {
                        // A stale load's answer must not teach the
                        // route cache either: after a server switch
                        // it would record the old server's decision
                        // against the new server's rail.
                        if (isCurrentSectionLoad(token)) {
                            routeDecisions.recordV2Served(section.key)
                        }
                        page.posts
                    } else {
                        // v2 did not serve this rail (empty page or no
                        // answer) — remember it, so the next load skips
                        // the v2 probe for this rail.
                        if (isCurrentSectionLoad(token)) {
                            routeDecisions.recordV2NotServed(section.key)
                        }
                        if (section.sort == "trending") {
                            // "Most copies": the dedicated /api/v1/trending route
                            // first, the list it replaces behind it — an old
                            // server answers the old route, so the rail never
                            // loses rows to a route it does not have yet.
                            try {
                                catalogRepository.getTrending(type = section.type, page = 1, limit = 18).results
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                catalogRepository.getPosts(
                                    type = section.type,
                                    industry = section.industry,
                                    sort = section.sort,
                                    page = 1,
                                    limit = 18,
                                ).results
                            }
                        } else {
                            catalogRepository.getPosts(
                                type = section.type,
                                industry = section.industry,
                                sort = section.sort,
                                page = 1,
                                limit = 18,
                            ).results
                        }
                    }
                }
            }
            // Empty New Releases: one silent retry before the error
            // row, same token/continuation rule as the failure retry
            // below — a transient empty answer must not strand the
            // head rail, and a second empty answer must not vanish.
            if (homeNewReleasesShouldAutoRetryEmpty(section, attempt, results.isNotEmpty())) {
                if (!isCurrentSectionLoad(token)) {
                    reloadStaleSectionOnce(section, token, staleReloads)
                    return
                }
                delay(homeRailRetryDelayMs(attempt))
                loadSection(section, token, attempt + 1, staleReloads)
                return
            }
            // Empty Top 10/trending with no twin to borrow: same
            // silent retry, instead of vanishing / erroring on
            // one slow-SIM empty answer.
            if (results.isEmpty() && attempt < 2 &&
                section.sort == "trending" &&
                homeTrendingTwinItems(section, _uiState.value.sections) == null
            ) {
                if (!isCurrentSectionLoad(token)) {
                    reloadStaleSectionOnce(section, token, staleReloads)
                    return
                }
                delay(homeRailRetryDelayMs(attempt))
                loadSection(section, token, attempt + 1, staleReloads)
                return
            }
            // A live answer replaces the rail whole — including a seeded
            // rail, whose flag clears with its rows: the seed was a
            // first-open bridge, and the server's rows are the fact now.
            // Only while this load is still the rail's current token:
            // a stale completion (older generation, previous server,
            // superseded seed/retry) writes nothing over the newer load.
            val sectionsSnapshot = _uiState.value.sections
            if (!markSectionIfCurrent(token) { current ->
                    val emptyError =
                        homeNewReleasesEmptyError(section, results.isNotEmpty())
                    val twin = if (results.isEmpty() && emptyError == null) {
                        homeTrendingTwinItems(current, sectionsSnapshot)
                    } else {
                        null
                    }
                    when {
                        // Same rows revalidated: keep the exact
                        // instance so the feed/images do not
                        // rebuild on a no-change refresh.
                        results.isNotEmpty() && results == current.items &&
                            !current.loading && current.error == null &&
                            !current.seeded && !current.restored -> current
                        twin != null -> current.copy(
                            items = twin,
                            loading = false,
                            error = null,
                            seeded = false,
                            restored = true,
                        )
                        else -> current.copy(
                            items = results,
                            loading = false,
                            // Empty New Releases keeps an error so the
                            // section error row (header + Retry) paints
                            // instead of the rail silently disappearing.
                            error = emptyError,
                            seeded = false,
                            restored = false,
                        )
                    }
                }
            ) {
                reloadStaleSectionOnce(section, token, staleReloads)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // A stale load neither retries nor paints its error
            // over the newer load's rail.
            if (!isCurrentSectionLoad(token)) {
                reloadStaleSectionOnce(section, token, staleReloads)
                return
            }
            if (homeRailShouldRetry(attempt, homeRailHasLiveItems(section))) {
                delay(homeRailRetryDelayMs(attempt))
                // The retry is a continuation of this load, so it
                // carries the same token: if a newer load claimed
                // the rail during the delay, the retry's start
                // guard drops it instead of superseding the newer.
                loadSection(section, token, attempt + 1, staleReloads)
                return
            }
            val failureSnapshot = _uiState.value.sections
            if (!markSectionIfCurrent(token) { current ->
                    // Not blank: a failed Top 10 borrows the
                    // trending twin's real rows; the inline
                    // failure + Retry still paint under them.
                    val twin = if (current.items.isEmpty()) {
                        homeTrendingTwinItems(current, failureSnapshot)
                    } else {
                        null
                    }
                    if (twin != null) {
                        current.copy(
                            items = twin,
                            loading = false,
                            error = friendlyNetworkError(
                                error, "Could not load this row.",
                            ),
                            restored = true,
                        )
                    } else {
                        current.copy(
                            loading = false,
                            error = friendlyNetworkError(
                                error, "Could not load this row.",
                            ),
                        )
                    }
                }
            ) {
                reloadStaleSectionOnce(section, token, staleReloads)
            }
        }
    }

    /**
     * Generation flip mid-load: this load is still the rail's latest,
     * but the cache generation moved under it (cold-start reconcile
     * sets it async, including to ""), so its answer cannot paint and
     * the old code painted "Could not load this row." even though the
     * fetch succeeded — the slowest rail (New Releases) hit it every
     * cold start, manual Retry then worked. Re-begin a fresh token
     * under the new generation and reload once; otherwise drop stale
     * exactly as before. Server switch clears latest, so it never
     * reloads here — the switch reloads Home itself.
     */
    private suspend fun reloadStaleSectionOnce(
        section: HomeSection,
        token: HomeSectionLoadToken,
        staleReloads: Int,
    ) {
        val current = _uiState.value.sections.firstOrNull { it.key == section.key }
        if (!homeStaleReloadShouldRun(
                isLatest = sectionLoadTokens.isLatest(token),
                staleReloads = staleReloads,
                sectionExists = current != null && !current.forYou,
                panelManaged = current?.panelManaged ?: true,
            )
        ) {
            dropStaleSectionLoad(token)
            return
        }
        val fresh = beginSectionLoad(section.key)
        loadSection(current!!, fresh, attempt = 0, staleReloads = staleReloads + 1)
    }

    private fun markSection(key: String, transform: (HomeSection) -> HomeSection) {
        _uiState.update { state ->
            state.copy(sections = state.sections.map { if (it.key == key) transform(it) else it })
        }
    }

    /**
     * Apply [transform] to [token]'s section only while the token is
     * still current, checked inside the state update so a superseding
     * load cannot slip between the check and the write. True when the
     * write landed.
     */
    private fun markSectionIfCurrent(
        token: HomeSectionLoadToken,
        transform: (HomeSection) -> HomeSection,
    ): Boolean {
        var applied = false
        _uiState.update { state ->
            if (!isCurrentSectionLoad(token)) {
                applied = false
                state
            } else {
                applied = true
                state.copy(
                    sections = state.sections.map {
                        if (it.key == token.sectionKey) transform(it) else it
                    },
                )
            }
        }
        return applied
    }

    /**
     * A stale load writes no rows/error. The one exception: when it
     * is still the rail's latest load but its generation/server went
     * stale underneath it (a host-isolation flip mid-load, with no
     * newer load to own the rail), leaving `loading = true` would
     * strand the rail on a skeleton forever — clear just the loading
     * flag and surface the row error so retry can re-ask. Items are
     * never touched. A superseded load (not latest) does nothing:
     * the newer load owns the flag.
     */
    private fun dropStaleSectionLoad(token: HomeSectionLoadToken) {
        if (!sectionLoadTokens.isLatest(token)) return
        markSection(token.sectionKey) { section ->
            if (!section.loading) {
                section
            } else {
                section.copy(loading = false, error = section.error ?: "Could not load this row.")
            }
        }
    }
}

/** REA #5 (Netflix, Nov 2026): the "Downloads For You" home row. */
internal const val DOWNLOADS_FOR_YOU_KEY = "downloads_for_you"

/** REA #5: the row's title, as painted. */
internal const val DOWNLOADS_FOR_YOU_TITLE = "Downloads For You"

/**
 * REA #5: the "Downloads For You" row, pure so the rule is pinned in a
 * test without a repository: one tile per fetched series, newest fetch
 * first, only while its episode is still on the device. A fetched series
 * no rail still carries has no poster to paint, so it is left out rather
 * than drawn poster-less; a row whose handle is gone (watched and
 * auto-deleted, or deleted by hand) is invisible until the runner's
 * sweep removes its ledger row. Null when nothing is both fetched and
 * still kept — the row never appears empty.
 */
internal fun buildDownloadsForYouSection(
    entries: List<DownloadsForYouEntry>,
    pool: List<Post>,
    liveHandles: Set<String>,
    maxItems: Int = 10,
): HomeSection? {
    val posts = entries
        .filter { it.handle in liveHandles }
        .sortedByDescending { it.fetchedAt }
        .mapNotNull { entry -> pool.firstOrNull { it.id == entry.postId } }
        .distinctBy { it.id }
        .take(maxItems)
    if (posts.isEmpty()) return null
    return HomeSection(
        key = DOWNLOADS_FOR_YOU_KEY,
        title = DOWNLOADS_FOR_YOU_TITLE,
        type = null,
        items = posts,
        subtitle = "Downloaded for you — ready offline",
    )
}

/**
 * REA #5: where the row goes — right after the "For you" row when that
 * rail exists (the two personal rows sit together), else second. A
 * section already at the key is replaced in place, so the row never
 * appears twice.
 */
internal fun insertDownloadsForYouSection(
    sections: List<HomeSection>,
    row: HomeSection?,
): List<HomeSection> {
    val without = sections.filterNot { it.key == DOWNLOADS_FOR_YOU_KEY }
    if (row == null) return without
    val afterForYou = without.indexOfFirst { it.key == FOR_YOU_KEY }
        .takeIf { it >= 0 }?.plus(1) ?: 1
    val index = afterForYou.coerceIn(0, without.size)
    return without.toMutableList().apply { add(index, row) }
}

/** Predictive prewarm dedupe key: work id when known, else post id. */
internal fun prewarmKeyOf(post: Post): String =
    post.workId?.takeIf { it > 0 }?.let { "w$it" } ?: "p${post.id}"
