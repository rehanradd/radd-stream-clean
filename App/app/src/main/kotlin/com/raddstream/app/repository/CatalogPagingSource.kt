package com.raddstream.app.repository

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.listKey
import com.raddstream.app.network.models.PostsResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * Feel-instant S6: the one PagingConfig for the catalog's paged lists —
 * browse and search both page the network in 20s (the spec's 20–30), look
 * ten rows ahead, and keep placeholders on so the S5 skeletons stand in
 * for rows not yet loaded. Perf team5 (2 Jan 2027): the first load used
 * to fetch 50 and the page key carried that 50 into EVERY append, so a
 * 20-row page size still paid 50-row server builds, parses and poster
 * loads per page (browse limit=50 gzip 19,856B vs limit=20 8,991B live).
 * First load is one page now; prefetch still starts the next page ten
 * rows early, so the first screen fills from two 20s, not one 50.
 *
 * The lookahead was five rows (Nov 2026): a normal scroller outran it and
 * hit placeholders on a slow page fetch, so it is ten now — half a page of
 * head start, inside the research's ~1/3-of-initial-load guidance. The
 * `maxSize` of 200 bounds the in-memory pages at ten pages: a long session
 * used to keep every loaded page forever, and a page dropped far behind
 * reloads from the S1 disk cache on scroll-back instead of living in RAM.
 *
 * RemoteMediator + Room as source of truth comes after S3c, NOT in this
 * slice: this is a network-only source.
 */
internal val CATALOG_PAGING_CONFIG = catalogPagingConfig(20)

/** Panel catalog_page_size / search_result_limit drive the page size. */
internal fun catalogPagingConfig(pageSize: Int): PagingConfig {
    val size = pageSize.coerceIn(5, 100)
    return PagingConfig(
        pageSize = size,
        prefetchDistance = (size / 2).coerceAtLeast(1),
        enablePlaceholders = true,
        initialLoadSize = size,
        maxSize = maxOf(200, size * 10),
    )
}

/**
 * The key for one page of a catalog list. The server has two pagination
 * shapes, and the key names which one this page came from — a list must
 * never mix them (one row per work vs one row per site-post would show
 * the same title twice).
 *
 * [itemsBefore] is how many rows precede this page: the source reports it
 * (and `itemsAfter`) on every page, so `LazyPagingItems.itemCount` is the
 * server's total and the unloaded tail renders as placeholders instead of
 * a short list.
 */
sealed interface CatalogPageKey {
    /** The first load — try v2, fall back to v1. Also the initial key Paging passes (null). */
    data object First : CatalogPageKey

    /** A v2 keyset page: the cursor the server handed back, and the rows before it. */
    data class V2(val cursor: String, val itemsBefore: Int, val pageSize: Int = 50) : CatalogPageKey

    /**
     * A v1 offset page: the 1-based page number, the rows before it, and
     * the server page size every v1 page of this list must keep asking
     * for. Lane 9 (23 Dec 2026): the first load asks 50, appends asked
     * Paging's 20, and the server offsets page 2 by (2-1)*20=20 — rows
     * 21-40 again, deduped to an empty page, then rows skipped. The
     * limit is part of the key so page N always offsets by the same size.
     */
    data class V1(val page: Int, val itemsBefore: Int, val pageSize: Int = 50) : CatalogPageKey
}

/**
 * What one loaded page reports back to the ViewModel that owns the list.
 * The totals ride on EVERY page, not just the first: v2's `totalEstimate`
 * can be null, and then the total is however many rows have loaded so far
 * — without the per-page report the count line would freeze at the first
 * page's size while the list kept growing past it. The fuzzy flag and the
 * suggestion only ever describe the first page, so the ViewModel applies
 * those on [isFirstPage] and ignores them on appends.
 */
data class CatalogPageMeta(
    val isFirstPage: Boolean,
    /** The server's total for this list, or null when v2 did not say. */
    val totalEstimate: Int?,
    /** True when the total is the server's cap (1000), not the real total. */
    val totalCapped: Boolean,
    /** True when this page is the server's one-edit-away fallback. */
    val isFuzzy: Boolean,
    /** The server's "did you mean" spelling, or null when none was offered. */
    val suggestion: String?,
    /** Rows loaded so far in this list (itemsBefore + this page), after dedupe. */
    val loadedCount: Int,
)

/**
 * Feel-instant S6: the network-only PagingSource behind browse and search.
 * One source serves both lists because the fetch rule is the same for both:
 * the first load tries v2 (one row per work) and falls back to v1 when v2
 * is empty or fails, and every later page continues on whichever route the
 * first page chose. The two routes are injected as lambdas so each list
 * binds its own query, filters and sort once, at construction.
 *
 * [loadV2] is null when v2 does not apply at all — a free-only or language
 * search, which v2 cannot serve — and the source goes straight to v1
 * without ever asking v2. [loadV1] throws like [CatalogRepository.getPosts];
 * [loadV2] answers null on any failure like `browseWorksV2`/`searchWorksV2`.
 *
 * Dedupe: the server orders `id DESC`, so a scrape landing between page
 * fetches shifts the v1 window and hands the same row back twice. An id
 * already served never shows twice in one list, first occurrence winning.
 */
class CatalogPagingSource(
    /** APK4625: alternate dedupe identity (trending franchise stem). */
    private val dedupeKey: ((Post) -> String)? = null,
    /**
     * Lane A one-door parity (26 Dec 2026): v2 search now matches cast
     * and industry exactly like v1 (live-proved same ids/total), so an
     * answered-but-empty v2 page is the answer — DYM included — and v1
     * is asked only when v2 fails (null/timeout). Browse keeps the old
     * empty-fallback (default false).
     */
    private val v2AuthoritativeEmpty: Boolean = false,
    /** First-page v2 cap; null = caller timeout only (browse unchanged). */
    private val firstPageV2TimeoutMs: Long? = null,
    /** Shared first-page budget across v2+v1; null = no shared cap. */
    private val firstPageTotalTimeoutMs: Long? = null,
    private val loadV2: (suspend (cursor: String?, limit: Int) -> V2BrowsePage?)?,
    private val loadV1: suspend (page: Int, limit: Int) -> PostsResponse,
    private val onPageMeta: ((CatalogPageMeta) -> Unit)? = null,
    private val onFirstPageError: ((Throwable) -> Unit)? = null,
) : PagingSource<CatalogPageKey, Post>() {

    /** List keys already served: season cards share id, season is identity. */
    private val seenKeys = mutableSetOf<String>()

    /**
     * Lane 9: ids each load key served, so reloading that key (a dropped
     * page scrolled back to under maxSize, or a refresh restart) forgets
     * its own ids first instead of deduping the reload to an empty page
     * of placeholders that never fills.
     */
    private val keysByLoadKey = mutableMapOf<CatalogPageKey, Set<String>>()

    /**
     * Rows dedupe dropped, per load key (30 Dec 2026): the server
     * total counts every row it served, duplicates included, but a
     * dropped duplicate will never load — reporting the raw total
     * made itemsAfter (and the count line) claim rows that do not
     * exist in this list: placeholders that never fill, a loaded
     * count that never reaches the total. Per load key so a reload
     * replaces its own count instead of double-counting.
     */
    private val droppedByLoadKey = mutableMapOf<CatalogPageKey, Int>()

    /** The server total minus every duplicate dedupe has dropped. */
    private fun adjustedTotal(total: Int?): Int? =
        total?.minus(droppedByLoadKey.values.sum())?.coerceAtLeast(0)

    /**
     * The key that loads the page before each nextKey this source has
     * handed out. A page's `prevKey` is the key for the page before it, and
     * a cursor is opaque — the only place that key exists is the load that
     * produced the nextKey — so the source records it as it goes. Without
     * the chain, a refresh could never page back up past the page it
     * restarted from.
     */
    private val prevKeyByNextKey = mutableMapOf<CatalogPageKey, CatalogPageKey>()

    /**
     * Cursors already handed out as a nextKey, by load key: an
     * A -> B -> A cursor cycle must stop, not loop forever.
     * Reloading the same load key re-hands its own cursor.
     */
    private val seenNextCursors = mutableSetOf<String>()
    private val nextCursorByLoadKey = mutableMapOf<CatalogPageKey, String>()

    private fun v2NextKey(
        loadKey: CatalogPageKey,
        hasMore: Boolean,
        nextCursor: String?,
        currentCursor: String?,
        itemsBefore: Int,
        pageSize: Int,
    ): CatalogPageKey.V2? {
        // Reload of this load key: its previously handed cursor
        // is not a cycle.
        nextCursorByLoadKey.remove(loadKey)?.let {
            seenNextCursors.remove(it)
        }
        if (!hasMore || nextCursor.isNullOrBlank()) return null
        if (nextCursor == currentCursor) return null
        if (nextCursor in seenNextCursors) return null
        seenNextCursors += nextCursor
        nextCursorByLoadKey[loadKey] = nextCursor
        return CatalogPageKey.V2(nextCursor, itemsBefore, pageSize)
    }

    override suspend fun load(params: LoadParams<CatalogPageKey>): LoadResult<CatalogPageKey, Post> {
        val key = params.key
        return try {
            when (key) {
                null, CatalogPageKey.First -> loadFirstPage(params.loadSize)
                is CatalogPageKey.V2 -> loadV2Page(key, params.loadSize)
                is CatalogPageKey.V1 -> loadV1Page(key, params.loadSize)
            }
        } catch (cancelled: CancellationException) {
            // A cancelled load is not a failed load: rethrow so the
            // coroutine ends cancelled instead of painting an error over a
            // list the viewer already left (Session 155/156, same rule as
            // the repository's own catches).
            throw cancelled
        } catch (error: Exception) {
            if (key == null || key == CatalogPageKey.First) onFirstPageError?.invoke(error)
            LoadResult.Error(error)
        }
    }

    override fun getRefreshKey(state: PagingState<CatalogPageKey, Post>): CatalogPageKey? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor) ?: return null
        // The refresh key is the page that holds the anchor: Paging loads
        // it, then pages around it until the anchor is back in view. The
        // page's own load key is what the map recorded against its nextKey
        // (the load that returned the nextKey is the load of this page). A
        // last page has no nextKey, so fall back to its prevKey — one page
        // above the anchor, and the append after it restores the anchor.
        // A first page has neither, so the refresh starts from the top.
        return page.nextKey?.let { prevKeyByNextKey[it] } ?: page.prevKey
    }

    private suspend fun loadFirstPage(loadSize: Int): LoadResult<CatalogPageKey, Post> {
        // Phase 7 (M1): v2 first — one row per work — with v1 as the
        // fallback. Search (v2AuthoritativeEmpty) trusts an answered
        // empty v2 page: cast/industry parity is live-proved, so the
        // second door only added a sequential wait. Browse still falls
        // back on empty. The shared budget caps v2, then v1 gets only
        // what is left of the total — never 5s + 5s again.
        val started = TimeSource.Monotonic.markNow()
        val v2 = loadV2?.let { loader ->
            val cap = firstPageV2TimeoutMs
            if (cap == null) loader(null, loadSize)
            else withTimeoutOrNull(cap) { loader(null, loadSize) }
        }
        if (v2 != null && (v2.posts.isNotEmpty() || v2AuthoritativeEmpty)) {
            val posts = dedupeReload(CatalogPageKey.First, v2.posts)
            onPageMeta?.invoke(
                CatalogPageMeta(
                    isFirstPage = true,
                    totalEstimate = adjustedTotal(v2.totalEstimate),
                    totalCapped = v2.totalCapped,
                    // Answered-empty + DYM is a suggestion, not fuzzy rows.
                    isFuzzy = posts.isNotEmpty() && v2.didYouMean != null,
                    suggestion = v2.didYouMean,
                    loadedCount = posts.size,
                ),
            )
            val itemsAfter = adjustedTotal(v2.totalEstimate)
                ?.let { (it - posts.size).coerceAtLeast(0) }
                ?: LoadResult.Page.COUNT_UNDEFINED
            val nextKey = v2NextKey(
                CatalogPageKey.First, v2.hasMore, v2.nextCursor,
                null, posts.size, loadSize,
            )
            return page(
                loadKey = CatalogPageKey.First,
                posts = posts,
                prevKey = null,
                nextKey = nextKey,
                itemsBefore = 0,
                itemsAfter = itemsAfter,
            )
        }
        val resp = firstPageTotalTimeoutMs?.let { total ->
            val remaining = total - started.elapsedNow().inWholeMilliseconds
            if (remaining <= 0) throw IllegalStateException("search timeout")
            withTimeoutOrNull(remaining) { loadV1(1, loadSize) }
                ?: throw IllegalStateException("search timeout")
        } ?: loadV1(1, loadSize)
        val posts = dedupeReload(CatalogPageKey.First, resp.results)
        onPageMeta?.invoke(
            CatalogPageMeta(
                isFirstPage = true,
                totalEstimate = adjustedTotal(resp.total),
                totalCapped = false,
                isFuzzy = resp.fuzzy,
                // DYM truth (26 Dec 2026): v2 empty carries did_you_mean
                // (dunee -> Dune) but the v1 cast fallback answers empty
                // with suggestion=null, which used to erase it and the
                // no-results screen showed no suggestion. Keep v2s when
                // both doors are empty; cast results own the screen when
                // v1 does answer, so no banner over real rows.
                suggestion = resp.suggestion
                    ?: v2?.didYouMean?.takeIf { resp.results.isEmpty() },
                loadedCount = posts.size,
            ),
        )
        val itemsAfter = ((adjustedTotal(resp.total) ?: resp.total) - posts.size).coerceAtLeast(0)
        val more = resp.results.isNotEmpty() && 1 < resp.totalPages
        val nextKey = if (more) CatalogPageKey.V1(2, posts.size, loadSize) else null
        return page(
            loadKey = CatalogPageKey.First,
            posts = posts,
            prevKey = null,
            nextKey = nextKey,
            itemsBefore = 0,
            itemsAfter = itemsAfter,
        )
    }

    private suspend fun loadV2Page(
        key: CatalogPageKey.V2,
        loadSize: Int,
    ): LoadResult<CatalogPageKey, Post> {
        // A null here is the route failing on a later page: the first page
        // already committed this list to v2, so a later v2 page that fails
        // keeps the load error instead of silently switching sources
        // mid-scroll (the BrowseViewModel rule, kept).
        val page = loadV2?.invoke(key.cursor, key.pageSize)
            ?: throw IllegalStateException("The catalog could not serve the next page.")
        val posts = dedupeReload(key, page.posts)
        val loadedCount = key.itemsBefore + posts.size
        onPageMeta?.invoke(
            CatalogPageMeta(
                isFirstPage = false,
                totalEstimate = adjustedTotal(page.totalEstimate),
                totalCapped = page.totalCapped,
                isFuzzy = page.didYouMean != null,
                suggestion = page.didYouMean,
                loadedCount = loadedCount,
            ),
        )
        val itemsAfter = adjustedTotal(page.totalEstimate)
            ?.let { (it - loadedCount).coerceAtLeast(0) }
            ?: LoadResult.Page.COUNT_UNDEFINED
        // A null cursor with hasMore true means the server withheld the
        // cursor and the caller must stop (V2BrowsePage's contract) — the
        // list ends here rather than looping on the same page.
        val nextKey = v2NextKey(
            key, page.hasMore, page.nextCursor, key.cursor,
            loadedCount, key.pageSize,
        )
        return page(
            loadKey = key,
            posts = posts,
            prevKey = prevKeyByNextKey[key],
            nextKey = nextKey,
            itemsBefore = key.itemsBefore,
            itemsAfter = itemsAfter,
        )
    }

    private suspend fun loadV1Page(
        key: CatalogPageKey.V1,
        loadSize: Int,
    ): LoadResult<CatalogPageKey, Post> {
        // Lane 9: ask the server for the page size this list started
        // with, never Paging's smaller append loadSize (see V1 key).
        val resp = loadV1(key.page, key.pageSize)
        val posts = dedupeReload(key, resp.results)
        val loadedCount = key.itemsBefore + posts.size
        onPageMeta?.invoke(
            CatalogPageMeta(
                isFirstPage = false,
                totalEstimate = adjustedTotal(resp.total),
                totalCapped = false,
                isFuzzy = resp.fuzzy,
                suggestion = resp.suggestion,
                loadedCount = loadedCount,
            ),
        )
        val itemsAfter = ((adjustedTotal(resp.total) ?: resp.total) - loadedCount).coerceAtLeast(0)
        val more = resp.results.isNotEmpty() && key.page < resp.totalPages
        val nextKey = if (more) CatalogPageKey.V1(key.page + 1, loadedCount, key.pageSize) else null
        return page(
            loadKey = key,
            posts = posts,
            prevKey = prevKeyByNextKey[key],
            nextKey = nextKey,
            itemsBefore = key.itemsBefore,
            itemsAfter = itemsAfter,
        )
    }

    /**
     * One loaded page, with the prevKey chain recorded: the nextKey this
     * page hands out maps back to the key that loaded this page, so the
     * next page's `prevKey` — and [getRefreshKey] — can find it.
     */
    private fun page(
        loadKey: CatalogPageKey,
        posts: List<Post>,
        prevKey: CatalogPageKey?,
        nextKey: CatalogPageKey?,
        itemsBefore: Int,
        itemsAfter: Int,
    ): LoadResult.Page<CatalogPageKey, Post> {
        if (nextKey != null) prevKeyByNextKey[nextKey] = loadKey
        return LoadResult.Page(
            data = posts,
            prevKey = prevKey,
            nextKey = nextKey,
            itemsBefore = itemsBefore,
            itemsAfter = itemsAfter,
        )
    }

    /** First occurrence of a list key wins; different seasons are different rows. */
    private fun keyOf(post: Post): String = dedupeKey?.invoke(post) ?: post.listKey

    private fun dedupe(posts: List<Post>): List<Post> = posts.filter { seenKeys.add(keyOf(it)) }

    /** Lane 9: forget what [loadKey] served before, then dedupe its reload. */
    private fun dedupeReload(loadKey: CatalogPageKey, posts: List<Post>): List<Post> {
        keysByLoadKey.remove(loadKey)?.let { seenKeys.removeAll(it) }
        val kept = dedupe(posts)
        keysByLoadKey[loadKey] = kept.map { keyOf(it) }.toSet()
        droppedByLoadKey[loadKey] = posts.size - kept.size
        return kept
    }
}
