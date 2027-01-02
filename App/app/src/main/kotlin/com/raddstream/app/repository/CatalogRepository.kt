package com.raddstream.app.repository

import com.raddstream.app.data.CrashRecorder

import android.util.Log
import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.local.ApiResponseCacheDao
import com.raddstream.app.data.local.CatalogFtsDao
import com.raddstream.app.data.local.CatalogFtsEntity
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.bearerHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.raddstream.app.network.models.ContactRequest
import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.LiveFillRequest
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.LiveTvChannelsResponse
import com.raddstream.app.network.models.Person
import com.raddstream.app.network.models.PlayBundle
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.PostsResponse
import com.raddstream.app.network.models.SeasonArtwork
import com.raddstream.app.network.models.StatsResponse
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.network.models.SuggestItem
import com.raddstream.app.network.models.SuggestPerson
import com.raddstream.app.network.models.cleanSuggestPeople
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.network.models.withResolvedSections
import com.raddstream.app.network.models.DownloadPrepareRequest
import com.raddstream.app.network.models.PrewarmBatchRequest
import com.raddstream.app.network.models.PrewarmBatchResponse
import com.raddstream.app.network.models.DownloadPrepareResponse
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.EpisodeOffsetRequest
import com.raddstream.app.network.models.LinkReportRequest
import com.raddstream.app.network.models.WirePlayRequest
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.Coverage
import com.raddstream.app.player.MediaSegment
import com.raddstream.app.player.recipe.DetailApiCount
import com.raddstream.app.player.recipe.MintWarmStore
import com.raddstream.app.player.recipe.PrewarmBatchShelf
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.toMediaSegment
import com.raddstream.app.player.toPlayerCoverage
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import retrofit2.HttpException

@Singleton
open class CatalogRepository @Inject constructor(
    private val apiProvider: ApiProvider,
    private val settingsRepository: ServerSettingsRepository,
    /**
     * Feel-instant S3c: the on-device search index. Null in the tests that
     * build this repository by hand — then the list routes keep their
     * in-memory cache and simply do not seed the index.
     */
    private val catalogFtsDao: CatalogFtsDao? = null,
    /**
     * Fix 4 (API response caching, Dec 2026): the Room half of the
     * short-TTL response cache. Null in the tests that build this
     * repository by hand — then the routes keep their in-memory cache
     * and simply do not survive a process death.
     */
    private val apiResponseCacheDao: ApiResponseCacheDao? = null,
    /**
     * Host-isolation generation purge: the provided OkHttp disk
     * cache singleton, evicted on a flip. Null in hand-built
     * tests, same pattern as [apiResponseCacheDao].
     */
    private val httpCache: okhttp3.Cache? = null,
    /** Home packet: fresh packet => slim=1 config (no sections). */
    private val homePacketRepository:
        com.raddstream.app.data.HomePacketRepository? = null,
) {
    /**
     * F9 (Batch B): the last few hundred list rows, by post id, in memory.
     * A detail load that fails (offline, 429, 5xx) still knows the title,
     * poster and year — because the viewer just tapped it in a list this
     * process already fetched — so the error screen can name the title
     * instead of a bare "Couldn't load this title". Populated by the list
     * routes only (never by detail: a failed detail must not cache its own
     * absence); capped, so a long browse cannot grow it without bound; and
     * a miss is simply "no fallback", never an error. The rows are the
     * server's own, minutes old at most — good enough to name a title, and
     * never used as a substitute for the detail itself.
     */
    private val postCache = ConcurrentHashMap<Int, Post>()
    private val workCache = ConcurrentHashMap<Long, Post>()

    /**
     * App-speed (Nov 2026): the parsed-detail memory cache
     * ([DetailMemoryCache]) — the fast layer under the S1 OkHttp disk
     * cache. A repeat open of a title this process already parsed answers
     * from memory: zero network calls, zero parse. Created here, not
     * injected: the repository's `@Inject` constructor cannot take a
     * clock, and the cache needs none — its own tests drive it directly.
     */
    private val detailMemoryCache = DetailMemoryCache()

    /**
     * Fix 4 (API response caching, Dec 2026): the short-TTL cache for
     * detail, search and browse answers — memory first, Room second, so
     * a repeat visit answers without a round-trip and a repeat visit
     * after a process death answers from disk while the row is fresh.
     * Detail also keeps its parsed-object memory cache above; this one
     * is the layer that survives the process.
     */
    private val apiResponseCache = ApiResponseCache(apiResponseCacheDao)

    /**
     * Fix 4: the keys with a stale-while-revalidate refresh already in
     * flight — a second stale serve for the same key returns the stale
     * copy without launching a second refresh. A set, not a map: the
     * job itself holds the work, the key only dedupes it.
     */
    private val refreshingKeys = ConcurrentHashMap.newKeySet<String>()

    /**
     * Audit 2026-12-13: detail calls in flight, by cache key. A poster
     * tap prefetches the detail in the same instant it navigates; the
     * detail screen's load then JOINS that call instead of firing a
     * second identical request. The Deferred lives on [refreshScope],
     * so a caller leaving never cancels the call another caller joined.
     */
    private val detailInFlight = ConcurrentHashMap<String, Deferred<*>>()

    /**
     * Batch 0.1 (25 Dec 2026): list/search/browse/facets calls in
     * flight, by cache key. The cache-miss path used to fire one
     * network call per caller, so a category tap-spam, a tab switch
     * racing a rail load, or Home + Search asking the same page at
     * once duplicated the request and queued behind itself. Same
     * join rule as detail: identical key, one call, every caller
     * awaits the same answer; a caller leaving never cancels it.
     */
    private val listInFlight = ConcurrentHashMap<String, Deferred<*>>()

    /** Batch 0.1: suggest calls in flight, by trimmed lowercase query. */
    private val suggestInFlight = ConcurrentHashMap<String, Deferred<*>>()

    /** Recipe plan cache: key -> (answer, storedAtMs). See
     *  [RecipePlanCache] policy — 45 s, 32 entries, nulls never
     *  cached, identical in-flight questions coalesce. */
    private val recipePlanCache =
        ConcurrentHashMap<String, Pair<V2PlayResult, Long>>()

    /**
     * Instant gaps: v1 detail keys whose `warm=1` server pre-resolve
     * already ran (room key → when), inside the detail TTL. A warm
     * read that can serve the cached detail only owes the server a
     * background warm when this map has no fresh entry — otherwise
     * the pre-resolve the warm flag exists for already happened (the
     * finger-down prefetch, or an earlier open) and re-asking would
     * be a duplicate request for a detail already in hand.
     */
    private val warmedDetailKeys = ConcurrentHashMap<String, Long>()

    /**
     * Instant gaps: one audio word, one key. The same preference
     * spelled with stray whitespace must coalesce and cache with
     * itself, and a blank word is no word — never a distinct entry
     * Detail's canonical `detailWarmAudio` value would miss.
     */
    private fun normalizedAudioKey(audio: String?): String? =
        audio?.trim()?.takeIf { it.isNotEmpty() }

    /** Unkeyed layers (Room/memory) must not serve while a
     *  host-isolation generation purge is in flight or failed. */
    private fun cacheReadable(): Boolean = !CacheGeneration.purging.get()

    /**
     * Host-isolation generation purge (27 Dec 2026), called only
     * from RemoteConfigWatcher observe/cold-reconcile and server
     * switch. Idempotent: a kill-mid-purge retry on mostly-empty
     * caches is safe. Logical invalidation already happened via
     * [CacheGeneration.current] flip + generation-keyed layers;
     * this catches the unkeyed layers. NOT purged: downloads +
     * metadata, currently-playing copy/seeds, catalog FTS /
     * catalog_cards (title metadata, no host recipes), beacon
     * queue, consent/settings/premium. Home JSON IS purged
     * (rails embed detail-adjacent rows; one cheap delete).
     * Returns counts for the RaddGenPurge log line.
     */
    open suspend fun purgeForGenerationChange(): String {
        // P0 (27 Dec 2026): fallible steps (Room clear, Home JSON
        // delete, OkHttp evict) run ALL, then the first failure
        // throws. A swallowed sub-purge failure let the watcher
        // commit applied + purging=false with no retry ever; a
        // thrown one keeps pending + purging and the next poll /
        // 304 / cold start re-runs this idempotent whole. One
        // failure must not skip later layers in the same attempt.
        var failure: Exception? = null
        val plan = recipePlanCache.size
        recipePlanCache.clear()
        val shelf = PrewarmBatchShelf.entryCount()
        PrewarmBatchShelf.clear()
        val mint = MintWarmStore.purgeForGeneration("generation")
        val api = apiResponseCache.memorySize()
        try {
            apiResponseCache.clearAll()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            if (failure == null) failure = ex
        }
        val detail = detailMemoryCache.size()
        detailMemoryCache.clear()
        val posts = postCache.size + workCache.size
        postCache.clear(); workCache.clear()
        val suggest = suggestCache.size
        suggestCache.clear()
        warmedDetailKeys.clear()
        refreshingKeys.clear()
        // Admin content flip (hide/premium) rides the same
        // generation: the local search index must not keep
        // painting a hidden title. It reseeds from traffic/sync.
        try {
            catalogFtsDao?.clear()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            if (failure == null) failure = ex
        }
        // Orphan in-flight joins; landing writes are dropped by
        // the generation-stamp put guards. Direct awaiters of a
        // pre-flip detail/list answer may paint once (metadata
        // only); the play path refetches (playV2), which is the
        // isolation claim.
        detailInFlight.clear()
        listInFlight.clear()
        suggestInFlight.clear()
        try {
            settingsRepository.clearHomeCacheJson()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            if (failure == null) failure = ex
        }
        // Disk IO + throws IOException: never on main. A failure
        // throws after every step was attempted (pending marker
        // retries); a null cache in hand-built tests is a
        // successful http=false, not a failure.
        var httpEvicted = false
        try {
            httpEvicted = withContext(Dispatchers.IO) {
                httpCache?.evictAll(); httpCache != null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            if (failure == null) failure = ex
        }
        failure?.let { throw it }
        return "plan=$plan shelf=$shelf mint=$mint api=$api " +
            "detail=$detail posts=$posts suggest=$suggest http=$httpEvicted"
    }

    private suspend fun <T> joinDetail(key: String, block: suspend () -> T): T =
        joinInFlight(detailInFlight, key, block)

    /**
     * Waiters per shared in-flight fetch. The fetch runs in
     * [refreshScope], so a caller timing out only stops its own
     * await — the request itself kept running (catalog read timeout
     * 30s) and a Retry joining the same key waited on that zombie
     * instead of re-asking (Build 5092/5103 Limrun: Retry sat on
     * Searching 20s+). When the last waiter leaves, cancel the fetch
     * and drop the key, so the next caller asks the server fresh.
     * A waiter leaving while others still wait changes nothing.
     */
    private val inFlightWaiters = ConcurrentHashMap<Deferred<*>, AtomicInteger>()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> joinInFlight(
        inFlight: ConcurrentHashMap<String, Deferred<*>>,
        key: String,
        block: suspend () -> T,
    ): T {
        // putIfAbsent, not computeIfAbsent: a fast-failing call can
        // complete (and its cleanup remove) inside the mapping
        // function — ConcurrentHashMap calls that a recursive update.
        // LAZY, not eager: an eager loser can already be on the wire
        // before its cancel lands, which is exactly the duplicate
        // request coalescing exists to prevent when press, click and
        // Detail race. Only the registered winner ever starts.
        val created = refreshScope.async(start = CoroutineStart.LAZY) { block() }
        val deferred = (inFlight.putIfAbsent(key, created) ?: created) as Deferred<T>
        if (deferred === created) {
            created.invokeOnCompletion { inFlight.remove(key, created) }
            created.start()
        } else {
            created.cancel()
        }
        val waiters = inFlightWaiters.computeIfAbsent(deferred) { AtomicInteger(0) }
        waiters.incrementAndGet()
        try {
            return deferred.await()
        } finally {
            if (waiters.decrementAndGet() <= 0) {
                inFlightWaiters.remove(deferred, waiters)
                if (!deferred.isCompleted) {
                    // Last waiter left (timeout/cancel): kill the
                    // shared fetch so Retry re-asks instead of
                    // joining a zombie. invokeOnCompletion above
                    // removes the key; remove here too so a caller
                    // in the same beat cannot join the cancelled one.
                    inFlight.remove(key, deferred)
                    deferred.cancel()
                }
            }
        }
    }

    /**
     * Fix 4: the scope stale serves revalidate on. Process-lifetime, like
     * the repository itself — a refresh that outlives the screen that
     * triggered it is the point, not a leak: it lands the fresh answer
     * in the cache for the next open. Never cancelled, so a refresh is
     * only ever cut short by its own failure, which is swallowed.
     */
    private val refreshScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("catalog"))
    }

    /**
     * Fix 4: one cache key for one list request — the kind, the server
     * and every parameter that changes the answer, in order. Nulls read
     * as empty, lists as comma-joined, so two calls that would ask the
     * server the same question share one entry, and two calls that would
     * ask different questions never share one. The server is part of the
     * key for the same reason it is part of [DetailCacheKey]: a viewer
     * who switches catalog servers must never be served the old server's
     * page for the same query.
     */
    private fun listCacheKey(kind: String, server: String, vararg parts: Any?): String =
        // Length-prefixed parts (v2): the old '|'/',' join let a
        // query containing those separators collide with a
        // different part split — ["a,b"] vs ["a","b"], or a search
        // "x|movie" vs query "x" + type "movie" — and serve the
        // wrong page as a cache hit. Null and "" stay distinct.
        buildString {
            append(kind); append(":v2")
            fun part(value: String?) {
                append('|')
                if (value == null) append("-1:")
                else { append(value.length); append(':'); append(value) }
            }
            part(server)
            for (item in parts) {
                when (item) {
                    is List<*> -> {
                        append("|L"); append(item.size)
                        item.forEach { part(it?.toString()) }
                    }
                    else -> part(item?.toString())
                }
            }
        }

    /**
     * Fix 4: one Room key for one parsed detail — the same identity as
     * [DetailCacheKey], flattened. The audio rides along because the
     * server orders the tiers by the preferred audio, so the same title
     * in two languages can answer differently.
     */
    private fun detailRoomKey(key: DetailCacheKey): String = when (key) {
        // v3 namespace (2026-12-13): pre-v3 rows can carry placeholder
        // backdrop/poster art the server now gates out — never serve them.
        // The v1/v2 segment stays: post ids and work ids share numbers.
        // v5: rows before quality_options parsed gate adaptive
        // 1080p prints out for free viewers (Revyl v79 No versions).
        // Length-prefixed server/audio (v4): a server URL or
        // audio word containing '|' must not collide splits.
        is DetailCacheKey.V1 ->
            "detail:v5:v1:${key.postId}|${key.server.length}:${key.server}" +
                "|${key.audio.orEmpty().length}:${key.audio.orEmpty()}"
        is DetailCacheKey.V2 ->
            "detail:v5:v2:${key.workId}|${key.server.length}:${key.server}" +
                "|${key.audio.orEmpty().length}:${key.audio.orEmpty()}"
    }

    /**
     * Fix 4: the fetch with its cache around it — fresh inside [ttlMs]
     * answers with no network call; stale answers at once AND re-asks in
     * the background, so the next open is fresh; a miss fetches, stores
     * the success and answers it. A fetch that answers null stores
     * nothing: a failure must never poison a later open. A fetch that
     * throws on the miss path throws exactly as it did before the cache
     * existed — the callers that fall back on null and the callers that
     * catch a throw both keep their contract; only the stale path
     * swallows the refresh's failure, because the stale copy already
     * answered.
     */
    private suspend fun <T : Any> cachedFetch(
        key: String,
        ttlMs: Long,
        clazz: Class<T>,
        // b3745: invoked with EVERY answer (fresh cache, stale, miss,
        // background refresh) — list callers seed the optimistic post
        // cache from it; cache hits previously skipped the fetch lambda
        // that seeded, so restored rows missed the optimistic header.
        // It is the ONLY seeding door: fetch lambdas must not also
        // cachePosts (that re-indexed every miss a second time, awaited
        // before paint). List onResult is cachePostsInBackground —
        // memory seed now, FTS upsert async, once per identical batch.
        onResult: suspend (T) -> Unit = {},
        fetch: suspend () -> T?,
    ): T? {
        val generationAtStart = CacheGeneration.current
        if (cacheReadable()) {
            apiResponseCache.getFresh(key, ttlMs, clazz)?.let { onResult(it); return it }
            apiResponseCache.getStale(key, clazz)?.let { stale ->
                onResult(stale)
                launchBackgroundRefresh(key) {
                    val fresh = try {
                        fetch()
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        null
                    }
                    if (fresh != null) {
                        apiResponseCache.put(key, fresh, generationAtStart)
                        onResult(fresh)
                    }
                }
                return stale
            }
        }
        // Batch 0.1: identical cache-miss callers join ONE fetch.
        // The winner stores the answer; every joiner still runs its
        // own onResult (post-cache seeding) on the shared answer.
        // A throw reaches every joiner exactly as the single caller
        // saw it before, and stores nothing.
        val fresh = joinInFlight(listInFlight, key) {
            val answer = fetch() ?: return@joinInFlight null
            apiResponseCache.put(key, answer, generationAtStart)
            answer
        } ?: return null
        onResult(fresh)
        return fresh
    }

    /**
     * Fix 4: [cachedFetch] for a fetch that never answers null (the v1
     * list routes) — the answer is the page, never a null the caller
     * would have to explain. The `error` is unreachable by construction
     * (a null here would mean the fetch answered null), and says so.
     */
    private suspend fun <T : Any> cachedFetchValue(
        key: String,
        ttlMs: Long,
        clazz: Class<T>,
        onResult: suspend (T) -> Unit = {},
        fetch: suspend () -> T,
    ): T = cachedFetch(key, ttlMs, clazz, onResult, fetch)
        ?: error("cachedFetch answered null for a fetch that never answers null: $key")

    /**
     * Fix 4: re-ask [key] in the background, once at a time. A cancelled
     * refresh is rethrown (a cancelled scope must end cancelled, never
     * swallow into silence); any other failure is dropped — the stale
     * copy already answered, and a failed refresh is a miss on the next
     * open, never an error on this one.
     */
    private fun launchBackgroundRefresh(key: String, refresh: suspend () -> Unit) {
        if (!refreshingKeys.add(key)) return
        refreshScope.launch {
            try {
                try {
                    refresh()
                } catch (ex: CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    // Dropped: see the KDoc above.
                }
            } finally {
                refreshingKeys.remove(key)
            }
        }
    }

    /**
     * The server this process is talking to, for the memory-cache key — a
     * viewer who switches catalog servers must never be served the old
     * server's detail for the same id. The provider answers from its own
     * in-memory cache once a client exists, so this is a cheap read, not a
     * store read; "" when no server is configured, in which case the fetch
     * fails before any answer could be cached.
     */
    private suspend fun cacheServer(): String =
        runCatching { apiProvider.currentBaseUrl() }.getOrNull() ?: ""

    /** Our own redirector address for a stream handle (inline Live TV). */
    suspend fun streamRedirectUrlFor(streamId: String): String? {
        val server = cacheServer()
        if (server.isBlank() || streamId.isBlank()) return null
        return com.raddstream.app.network.streamRedirectUrl(server, streamId)
    }

    /**
     * Feel-instant S3c: every list page feeds the on-device search index as
     * well as the in-memory fallback cache, so the index grows from the
     * traffic the viewer already caused — no new endpoint, no new call. A
     * row with no readable title indexes nothing. Best-effort by design:
     * the write is a Room suspend call on Room's own executor, and a
     * failure there must never fail the list that already answered.
     */
    suspend fun cachePosts(posts: List<Post>) {
        seedPostCache(posts)
        indexPosts(posts)
    }

    /** The in-memory half of [cachePosts]: map puts only, safe before paint. */
    private fun seedPostCache(posts: List<Post>) {
        if (postCache.size > POST_CACHE_MAX) postCache.clear()
        if (workCache.size > POST_CACHE_MAX) workCache.clear()
        for (post in posts) {
            if (post.id > 0) postCache[post.id] = post
            val wId = post.workId
            if (wId != null && wId > 0) workCache[wId] = post
        }
    }

    /**
     * Paint-first [cachePosts] for list answers: the memory seed lands
     * synchronously (a tap on the just-painted row still finds its
     * optimistic header), but the FTS upsert runs on [refreshScope] —
     * the list no longer waits on a Room write before it can paint.
     * An identical batch already indexing is not queued twice, so the
     * coalesced callers sharing one answer index it once. Search
     * correctness is unchanged: the same entries upsert, just after
     * the answer instead of before it; [pruneSearchIndex] joins any
     * pending batches before bounding the index.
     */
    fun cachePostsInBackground(posts: List<Post>) {
        seedPostCache(posts)
        val dao = catalogFtsDao ?: return
        val entries = posts.mapNotNull { it.toCatalogFtsEntry() }
            .distinctBy { it.title to it.year to it.type }
        if (entries.isEmpty()) return
        if (!indexingBatches.add(entries)) return
        val job = refreshScope.launch {
            try {
                runCatching { dao.upsert(entries) }
            } finally {
                indexingBatches.remove(entries)
            }
        }
        pendingIndexJobs.add(job)
        job.invokeOnCompletion { pendingIndexJobs.remove(job) }
    }

    /** FTS batches currently indexing off the paint path, by content. */
    private val indexingBatches =
        ConcurrentHashMap.newKeySet<List<CatalogFtsEntity>>()

    /** Live background index jobs, joined by [pruneSearchIndex]. */
    private val pendingIndexJobs = ConcurrentHashMap.newKeySet<Job>()

    private suspend fun indexPosts(posts: List<Post>) {
        val dao = catalogFtsDao ?: return
        val entries = posts.mapNotNull { it.toCatalogFtsEntry() }
            .distinctBy { it.title to it.year to it.type }
        if (entries.isEmpty()) return
        runCatching { dao.upsert(entries) }
    }

    /**
     * Feel-instant S3c: a detail load seeds its one title too — a title
     * opened from a deep link never passed through a list, so without this
     * the index would never learn it. Same best-effort rule as [indexPosts].
     */
    private suspend fun indexDetail(detail: PostDetail) {
        val dao = catalogFtsDao ?: return
        val entry = detail.toCatalogFtsEntry() ?: return
        runCatching { dao.upsert(listOf(entry)) }
    }

    fun cachedPost(postId: Int, workId: Long = -1L): Post? =
        if (!cacheReadable()) null
        else postCache[postId] ?: workId.takeIf { it > 0 }?.let { workCache[it] }

    /**
     * Admin hid/removed this title (detail answered 404): drop
     * every cached copy that could paint it again — header row,
     * parsed detail, search/browse/detail response cache and the
     * local search index. Rare flip event, so whole-cache clears
     * for the shared layers are the honest cheap answer; they
     * refill from the server on next use.
     */
    suspend fun evictTitleCaches(postId: Int, workId: Long = -1L) {
        if (postId > 0) postCache.remove(postId)
        if (workId > 0) workCache.remove(workId)
        detailMemoryCache.clear()
        warmedDetailKeys.clear()
        suggestCache.clear()
        runCatching { apiResponseCache.clearAll() }
        runCatching { catalogFtsDao?.clear() }
        runCatching { settingsRepository.clearHomeCacheJson() }
    }

    /**
     * b3745: seed the optimistic-header cache synchronously from the row
     * being navigated to. Rows from HomeCache/Room restore, Continue
     * Watching and My List never passed a list fetch this process, so
     * [cachedPost] missed and Detail first frame was skeleton-only.
     */
    fun rememberPost(post: Post) {
        // Generation P1: the write side mirrors the cachedPost
        // read gate — while a purge runs (or failed), restored
        // pre-flip rows must not re-seed the header cache the
        // purge is clearing.
        if (CacheGeneration.purging.get()) return
        if (postCache.size > POST_CACHE_MAX) postCache.clear()
        if (workCache.size > POST_CACHE_MAX) workCache.clear()
        if (post.id > 0) postCache[post.id] = post
        post.workId?.takeIf { it > 0 }?.let { workCache[it] = post }
    }

    suspend fun testAndSaveServer(serverUrl: String): StatsResponse {
        val normalizedUrl = com.raddstream.app.network.normalizeServerUrl(serverUrl)
        val stats = apiProvider.forServer(normalizedUrl).getStats()
        val previous = runCatching {
            com.raddstream.app.network.normalizeServerUrl(settingsRepository.serverUrl.first().orEmpty())
        }.getOrNull()
        settingsRepository.saveServerUrl(normalizedUrl)
        if (previous != null && previous != normalizedUrl) {
            // Cache purge: old server rows must never paint on new
            // server (sample switch showed duckdns Home + catalog
            // trouble). Full generation purge set (plan/shelf/
            // mint/OkHttp included); FTS clear + connection reset
            // stay server-switch-only — a generation purge must
            // not clear FTS.
            // P0: a purge / FTS / state-clear failure must not
            // reset the generation as if the switch completed.
            // Keep the old applied stamp + purging=true and still
            // return stats (the server is already saved): the
            // next config observe sees the server mismatch and
            // retries the purge before committing.
            try {
                purgeForGenerationChange()
                catalogFtsDao?.clear()
                // New server = first sight on its next config.
                settingsRepository.clearHostIsolationGenerationState()
                CacheGeneration.current = null
                CacheGeneration.purging.set(false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                CacheGeneration.purging.set(true)
            }
            connectionWarmed.set(false)
        }
        return stats
    }

    /**
     * Bound the on-device search index after a background sync run.
     * Joins pending background index batches first, so a sync run's
     * last pages are banked before the cap is enforced (and before
     * the worker reports success) instead of landing after the prune.
     */
    suspend fun pruneSearchIndex() {
        while (pendingIndexJobs.isNotEmpty()) {
            pendingIndexJobs.toList().forEach { it.join() }
        }
        runCatching { catalogFtsDao?.pruneToCap() }
    }

    suspend fun getStats(): StatsResponse = apiProvider.current().getStats()

    private val connectionWarmed = AtomicBoolean(false)

    /**
     * Session 153 — warm the connection once per process before the first
     * detail load: one cheap stats call through the same provider, so DNS +
     * TCP + the OkHttp pool are warm when the big v2 detail call goes out.
     * A first tap that fails before any byte leaves the device is a cold
     * connection, not a slow server; warming it here costs one small call
     * and never holds the detail back (failures are swallowed, and the
     * caller bounds the wait). Only the first call pays it.
     */
    private val warmMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun warmConnectionIfNeeded() {
        if (connectionWarmed.get()) return
        // b3745: latch only on success and join concurrent callers — the
        // old CAS-before-try spent the latch on an offline Home warm, and
        // a concurrent Detail warm returned instantly into a cold pool.
        warmMutex.lock()
        try {
            if (connectionWarmed.get()) return
            try {
                getStats()
                connectionWarmed.set(true)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // Not warmed: a later caller retries.
            }
        } finally {
            warmMutex.unlock()
        }
    }

    /**
     * Live TV channels from the server-side registry (see `live_tv.py`).
     * Pages 200 at a time until the server says no more: one unpaged
     * call was 672 channels / ~131KB on every Live open, and a bare
     * limit without the loop would silently truncate the list.
     */
    suspend fun getLiveTvChannels(
        category: String? = null,
    ): LiveTvChannelsResponse = fetchAllLiveTvPages { offset ->
        apiProvider.current().getLiveTvChannels(category, LIVE_TV_PAGE_SIZE, offset)
    }

    /**
     * GET /api/v1/person — one cast member's TMDb photo + bio. Cached
     * per process (hits and misses alike, keyed on the lowercased name)
     * so a detail page with 12 cast members never re-asks for a photo
     * it already holds this session; the server already caches 24 h,
     * this only saves the phone→server round trip. A 404 is null — no
     * such person, never a wrong photo — and a null is remembered too,
     * for the same reason the server caches its misses. Any other failure
     * propagates: the caller decides between "unavailable" and a retry.
     * (Misses live in their own set: ConcurrentHashMap forbids null
     * values, so a cached miss cannot sit in the same map.)
     */
    private val personCache = ConcurrentHashMap<String, Person>()
    private val personMisses = ConcurrentHashMap.newKeySet<String>()

    suspend fun getPerson(name: String): Person? {
        val key = name.lowercase()
        personCache[key]?.let { return it }
        if (personMisses.contains(key)) return null
        val person = try {
            val response = apiProvider.current().getPerson(name)
            // A 200 with success:false is treated as no person — the
            // same answer the 404 gives, without inventing a photo.
            if (response.success) response.data else null
        } catch (ex: CancellationException) {
            // A cancelled load is not a failed load: rethrow, and cache
            // nothing — the next open re-asks.
            throw ex
        } catch (ex: HttpException) {
            if (ex.code() == 404) null else throw ex
        }
        if (person != null) personCache[key] = person else personMisses.add(key)
        return person
    }

    /** Panel page-size defaults; an explicit caller limit always wins. */
    private suspend fun panelLimit(explicit: Int?, search: Boolean): Int {
        if (explicit != null) return explicit
        val panel = runCatching { settingsRepository.panelControl.first() }.getOrNull()
        return if (search) panel?.searchResultLimit ?: 20 else panel?.catalogPageSize ?: 20
    }

    suspend fun getPosts(
        query: String? = null,
        type: String? = null,
        industry: String? = null,
        network: String? = null,
        genre: String? = null,
        language: String? = null,
        quality: String? = null,
        sort: String? = null,
        freeOnly: Boolean? = null,
        workRef: String? = null,
        page: Int = 1,
        limit: Int? = null,
    ): PostsResponse {
        val limit = panelLimit(limit, search = !query.isNullOrBlank())
        // Fix 4: a query-bearing page is a search answer (5 min), any
        // other list is a browse answer (10 min) — the same page the
        // v2 routes cache, under the same TTLs, so a repeat search or a
        // revisited rail answers from the cache instead of re-fetching.
        val ttlMs = if (!query.isNullOrBlank()) SEARCH_TTL_MS else BROWSE_TTL_MS
        val key = listCacheKey(
            "list:v1", cacheServer(), query?.trim(), type, industry, network, genre,
            language, quality, sort, freeOnly, workRef, page, limit,
        )
        return cachedFetchValue(key, ttlMs, PostsResponse::class.java, onResult = { cachePostsInBackground(it.results) }) {
            val response = apiProvider.current().getPosts(
                query = query?.takeIf(String::isNotBlank),
                type = type,
                industry = industry,
                network = network,
                genre = genre,
                language = language,
                quality = quality,
                sort = sort,
                freeOnly = freeOnly,
                workRef = workRef,
                page = page,
                limit = limit,
            )
            response
        }
    }

    /**
     * GET /api/v1/trending — the "Most copies" rail's own route. Throws
     * like [getPosts]; the caller ([HomeViewModel.loadSection]) falls back
     * to the `sort=trending` list when the route is unavailable, so an old
     * server never loses the rail.
     */
    suspend fun getTrending(
        type: String? = null,
        page: Int = 1,
        limit: Int = 20,
    ): PostsResponse {
        // Fix 4: the "Most copies" rail is a browse answer (10 min) — a
        // revisit inside the window answers from the cache.
        val key = listCacheKey("trending:v1", cacheServer(), type, page, limit)
        return cachedFetchValue(key, BROWSE_TTL_MS, PostsResponse::class.java, onResult = { cachePostsInBackground(it.results) }) {
            val response = apiProvider.current().getTrending(
                type = type,
                page = page,
                limit = limit,
            )
            response
        }
    }

    /**
     * GET /api/v1/related — "Because you watch" for one seed post id.
     * Throws like [getPosts]; an empty page is a rail with nothing to
     * show, not an error.
     */
    suspend fun getRelated(
        workId: Int,
        page: Int = 1,
        limit: Int = 20,
    ): PostsResponse {
        // Fix 4: the "Because you watch" rail is a browse answer (10 min).
        val key = listCacheKey("related:v1", cacheServer(), workId, page, limit)
        return cachedFetchValue(key, BROWSE_TTL_MS, PostsResponse::class.java, onResult = { cachePostsInBackground(it.results) }) {
            val response = apiProvider.current().getRelated(
                workId = workId,
                page = page,
                limit = limit,
            )
            response
        }
    }

    /**
     * GET /api/v1/facets — the browse jump-off chips. Null on any failure,
     * like [browseWorksV2]: a chips call that fails must never fail the
     * Home load it was helping, and the screen must not pretend the
     * silence means "no genres exist". An empty response is NOT null:
     * the server answered and has no facets.
     */
    suspend fun getFacets(): FacetsResponse? {
        // Batch 0.1: facets cold generation measured 1.426s vs
        // 0.066s warm (Lane D) and this call had no app cache at
        // all — every Home load paid it. Same SWR cache as browse:
        // fresh answers at once, stale answers at once + background
        // refresh, identical misses coalesce, a failure answers
        // null and caches nothing (the old contract).
        val key = listCacheKey("facets:v1", cacheServer())
        return cachedFetch(key, BROWSE_TTL_MS, FacetsResponse::class.java) {
            try {
                apiProvider.current().getFacets()
            } catch (_: HttpException) {
                null
            } catch (_: IOException) {
                null
            }
        }
    }

    /**
     * GET /api/v2/suggest while typing. Never throws: a blocked route (the
     * live nginx allow-list covers it since the rev-7 deploy, so a 403 now
     * means something else), an old server or a dead socket all answer
     * the same way — null, which the caller
     * reads as "suggestions unavailable", distinct from an empty list (the
     * server answered and has no matches). A type-ahead that fails must
     * never fail the search it was helping, but the screen must not pretend
     * the silence means "no titles match".
     */
    suspend fun suggest(query: String): List<SuggestItem>? =
        suggestWithPeople(query)?.items

    /**
     * Suggest titles + cast/person cards in one call (APK4684:
     * `people[]` was dropped, so cast search showed no person).
     * Bounded: a type-ahead that has not answered in
     * [SuggestBounds.TIMEOUT_MS] answers null instead of riding the
     * 15 s read timeout behind the results skeleton. Repeat
     * queries answer from the small memory cache first, so a
     * person searched twice paints cards at once. Null keeps
     * the old meaning: the call itself failed/timed out.
     */
    suspend fun suggestWithPeople(query: String): SuggestResult? {
        val key = query.trim().lowercase()
        if (key.length < 2) return SuggestResult(emptyList(), emptyList())
        val generationAtStart = CacheGeneration.current
        if (cacheReadable()) suggestCache[key]?.takeIf {
            System.currentTimeMillis() - it.first < SuggestBounds.CACHE_TTL_MS
        }?.let { return it.second }
        // Batch 0.1: identical in-flight suggest joins one call —
        // typing + submit + person-card refresh asked the same
        // query in parallel and queued behind each other.
        val result = joinInFlight(suggestInFlight, key) {
            runCatching {
                val panel = runCatching { settingsRepository.panelControl.first() }.getOrNull()
                if (query.trim().length < (panel?.searchMinChars ?: 1)) {
                    return@runCatching SuggestResult(emptyList(), emptyList())
                }
                val response = withTimeoutOrNull(SuggestBounds.TIMEOUT_MS) {
                    apiProvider.current().suggest(
                        query.trim(), limit = panel?.searchSuggestions ?: 5,
                    )
                } ?: return@runCatching null
                SuggestResult(
                    items = response.items,
                    people = cleanSuggestPeople(response.people),
                )
            }.getOrNull()
        }
        if (result != null && generationAtStart == CacheGeneration.current &&
            cacheReadable()) {
            if (suggestCache.size >= SuggestBounds.CACHE_MAX) suggestCache.clear()
            suggestCache[key] = System.currentTimeMillis() to result
        }
        return result
    }

    /** Type-ahead answer: title chips + cast/person cards, one query. */
    data class SuggestResult(
        val items: List<SuggestItem>,
        val people: List<SuggestPerson>,
    )

    private val suggestCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, SuggestResult>>()

    private object SuggestBounds {
        /** A suggest slower than this is no longer type-ahead. */
        const val TIMEOUT_MS = 4_000L
        const val CACHE_TTL_MS = 5 * 60_000L
        const val CACHE_MAX = 64
    }

    /**
     * GET /api/v1/posts/{id} — one title's detail. Null when the call
     * could not be asked (provider not ready, a checked non-IO throw)
     * or the server answered with no detail (`success` false / no
     * data). An HTTP refusal (404/429/503) THROWS HttpException
     * instead of collapsing to null — DT-8 (Dec 2026): the old
     * collapse made a rate-limited or 503'd detail read as "This
     * title is not available on the connected server", a lie about
     * a title that is on the server (Swapped (2026), Revyl
     * ebaf8a8d — the title was present; the load was refused under
     * sweep load). The caller that can tell the difference is
     * DetailViewModel's fetchDetailWithRetry: it retries a 429/5xx
     * through isTransientDetailError and fails a 404 fast into
     * friendlyNetworkError's plain words. Every other caller
     * already treats a throw as a null (runCatching / try-catch),
     * so a refusal still answers null there — only Detail learns
     * what the refusal was.
     * `warm` asks the server to pre-resolve the auto tier's link while the
     * viewer is still on the detail screen (audit #1: the Play press then
     * answers from the resolved cache instead of paying a 5–11 s live
     * resolve). `audio` names the preferred audio language; the server
     * orders preferred-audio tiers first. Both default off, so the
     * compliance probe and the player-side re-read send the old request.
     *
     * App-speed (Nov 2026): a read serves the parsed detail from the
     * [DetailMemoryCache] — zero network calls, zero parse — and every
     * successful answer populates it.
     *
     * Instant gaps: a warm read serves the cache too, and owes the
     * server its `warm=1` pre-resolve in the background only when
     * [warmedDetailKeys] has no fresh entry for the key. The old shape
     * (warm bypasses both cache layers AND the coalescing) made the
     * v1 poster prefetch useless: the press fetched non-warm, then
     * Detail's warm load ignored the cache and fired a second,
     * identical request instead of joining the first. Now the press
     * prefetches warm, Detail joins that exact call while it is in
     * flight, and serves its cached answer once it has landed — the
     * pre-resolve already ran, so nothing is skipped. A cached detail
     * that arrived non-warm (similar-rail speculation) still gets its
     * background warm on the warm read, without holding the screen.
     */
    suspend fun getPostDetail(postId: Int, warm: Boolean = false, audio: String? = null): PostDetail? {
        val audioKey = normalizedAudioKey(audio)
        val generationAtStart = CacheGeneration.current
        val cacheKey = DetailCacheKey.V1(postId, cacheServer(), audioKey)
        val roomKey = detailRoomKey(cacheKey)
        if (cacheReadable()) detailMemoryCache.get(cacheKey)?.let { cached ->
            if (warm) launchWarmIfNeeded(roomKey, cacheKey, postId, audioKey)
            return cached
        }
        // Fix 4: the Room layer under the memory cache — a repeat open
        // after a process death answers from disk while the row is fresh
        // (10 min), and a stale row answers at once while a background
        // refresh re-asks. A warm read serves the fresh row the same
        // way (owing only the background warm above); a stale row is
        // not served warm — the coalesced fetch below re-asks fresh.
        if (cacheReadable()) {
            // Promotion into the memory layer carries the entry's
            // original cachedAtMs: a fresh hit keeps only its
            // remaining TTL, and a stale serve must not reset the
            // age (it would read as fresh in memory for another TTL
            // and no revalidation would be owed). Only the fresh
            // fetch below mints a new stamp.
            apiResponseCache.getFreshEntry(roomKey, DETAIL_MEMORY_CACHE_TTL_MS, PostDetail::class.java)?.let { cached ->
                detailMemoryCache.put(
                    cacheKey, cached.value, generationAtStart,
                    cachedAtMs = cached.cachedAtMs,
                )
                if (warm) launchWarmIfNeeded(roomKey, cacheKey, postId, audioKey)
                return cached.value
            }
            if (!warm) {
                apiResponseCache.getStaleEntry(roomKey, PostDetail::class.java)?.let { stale ->
                    detailMemoryCache.put(
                        cacheKey, stale.value, generationAtStart,
                        cachedAtMs = stale.cachedAtMs,
                    )
                    launchBackgroundRefresh(roomKey) {
                        val fresh = try {
                            fetchPostDetailNetwork(postId, warm = false, audioKey)
                        } catch (ex: CancellationException) {
                            throw ex
                        } catch (_: Exception) {
                            null
                        }
                        if (fresh != null) {
                            detailMemoryCache.put(cacheKey, fresh, generationAtStart)
                            apiResponseCache.put(roomKey, fresh, generationAtStart)
                        }
                    }
                    return stale.value
                }
            }
        }
        // Coalesce by the full ask: id + server + audio (the room key)
        // AND the warm variant. A warm caller must never join a
        // non-warm call (it would lose the server pre-resolve), and a
        // non-warm caller joining a warm call is harmless but kept
        // separate so each variant's contract stays exact. The
        // finger-down prefetch and Detail both ask warm with the same
        // audio, so they share one request.
        val detail = joinDetail("$roomKey|warm=${if (warm) 1 else 0}") {
            fetchPostDetailNetwork(postId, warm, audioKey)
        } ?: return null
        if (warm && generationAtStart == CacheGeneration.current) {
            warmedDetailKeys[roomKey] = System.currentTimeMillis()
        }
        detailMemoryCache.put(cacheKey, detail, generationAtStart)
        apiResponseCache.put(roomKey, detail, generationAtStart)
        return detail
    }

    /**
     * Instant gaps: the background half of a warm cache serve — fire
     * the `warm=1` pre-resolve once per key per detail TTL, joining
     * any warm call already in flight (the finger-down prefetch)
     * instead of duplicating it. Marked before the launch so
     * concurrent warm serves dedupe; unmarked on failure so the next
     * open retries the warm instead of believing it ran.
     */
    private fun launchWarmIfNeeded(
        roomKey: String,
        cacheKey: DetailCacheKey.V1,
        postId: Int,
        audioKey: String?,
    ) {
        val now = System.currentTimeMillis()
        val warmedAt = warmedDetailKeys[roomKey]
        if (warmedAt != null && now - warmedAt < DETAIL_MEMORY_CACHE_TTL_MS) return
        if (warmedDetailKeys.size > POST_CACHE_MAX) {
            warmedDetailKeys.entries.removeIf { now - it.value >= DETAIL_MEMORY_CACHE_TTL_MS }
        }
        warmedDetailKeys[roomKey] = now
        val generationAtStart = CacheGeneration.current
        refreshScope.launch {
            val detail = try {
                joinDetail("$roomKey|warm=1") { fetchPostDetailNetwork(postId, true, audioKey) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                null
            }
            if (detail != null) {
                detailMemoryCache.put(cacheKey, detail, generationAtStart)
                apiResponseCache.put(roomKey, detail, generationAtStart)
            } else {
                warmedDetailKeys.remove(roomKey, now)
            }
        }
    }

    /**
     * The network half of [getPostDetail]: one `GET /api/v1/posts/{id}`
     * round-trip, with the ask/failure contract the KDoc above spells
     * out. No cache reads or writes here — the caller owns those, so a
     * background refresh re-asks the network instead of re-serving the
     * stale row it is supposed to replace.
     */
    private suspend fun fetchPostDetailNetwork(
        postId: Int,
        warm: Boolean,
        audioKey: String?,
    ): PostDetail? {
        val response = try {
            apiProvider.current().getPostDetail(
                postId,
                warm = if (warm) "1" else null,
                audio = audioKey,
            )
        } catch (ex: CancellationException) {
            // A cancelled load is not a failed load: rethrow so the
            // coroutine ends cancelled instead of painting an error over a
            // screen the viewer already left (Session 155/156).
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
            // The java.util sibling is not the coroutines one — it extends
            // IllegalStateException too, so without this line a cancelled
            // load would answer null and retry instead of aborting
            // (Session 156 parent fixup).
            throw ex
        } catch (ex: HttpException) {
            // DT-8 (Dec 2026): a refusal the server actually issued
            // (404/429/503) is not a missing title — rethrow it so the
            // caller can tell a refusal from a failure to ask. The
            // Detail load retries a 429/5xx and fails a 404 fast into
            // plain words; every other caller treats a throw as null.
            throw ex
        } catch (_: IllegalStateException) {
            // Session 155 (S2): the provider throwing "Connect to a catalog
            // server first" is a first-call readiness failure, not a server
            // refusal — the server IS configured (the brand default), and a
            // re-call succeeds. Null so the caller's retry re-asks instead
            // of hard-failing the first tap. Only the provider-not-ready
            // error is caught here: a dead socket still throws, so the
            // caller can tell a refusal from a failure to ask.
            return null
        } catch (_: RuntimeException) {
            // Session 157 (S4): the same failure-to-ask rule as the v2
            // path — a provider or client-build failure that is not the
            // not-ready error answers null so the caller's retry re-asks
            // instead of hard-failing the first tap. A dead socket still
            // throws (IOException is not a RuntimeException).
            return null
        } catch (ex: Exception) {
            // Session 158 (S5): the same failure-to-ask rule, for a
            // checked exception the catches above do not name. A dead
            // socket is NOT swallowed here: IOException is rethrown so
            // the caller can still tell a refusal from a failure to ask
            // (Session 155) — only a checked non-IO throw answers null,
            // and its class is logged for the next device run.
            if (ex is IOException) throw ex
            Log.w("CatalogRepository", "detail ask failed without a request: ${ex::class.java.simpleName}: ${ex.message}")
            return null
        }
        if (response.success && response.data != null) {
            indexDetail(response.data)
            return response.data
        }
        return null
    }

    /**
     * App-speed (Nov 2026): warm one title's detail into the memory
     * cache, so tapping it later opens instantly. Used by the Detail
     * screen for the first similar titles, once they have loaded. Never
     * throws and never returns anything: a prefetch is an optimisation,
     * and a failure here must leave the screen exactly as it was. The
     * callers' metered-data gate decides whether this runs at all — this
     * method only decides which route a row takes: a v2 row (a work id)
     * through the v2 detail, a v1 row through the v1 detail. A row
     * with neither id prefetches nothing.
     *
     * Instant gaps: [warm] separates committed intent from
     * speculation. The similar-rail prefetch (the default) must not
     * spend the server-side pre-resolve on titles nobody tapped, so
     * it stays non-warm. A poster press is the tap itself arriving
     * early: it passes warm = true so its v1 call is the exact call
     * Detail will make — same audio, same warm variant — and Detail
     * joins it instead of duplicating it. (The v2 route needs no
     * flag: its network half already fires the background `warm=1`
     * bridge call with the same audio.)
     */
    suspend fun prefetchDetailFor(post: Post, audio: String? = null, warm: Boolean = false): PostDetail? {
        return try {
            val workId = post.workId
            if (workId != null && workId > 0) {
                getWorkDetailV2(workId, audio)
            } else if (post.id > 0) {
                getPostDetail(post.id, warm = warm, audio = audio)
            } else {
                null
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (_: Exception) {
            // Never throws (see KDoc): a failed prefetch is silence.
            // The detail is returned for the Home mint warm, which
            // needs the print layout; other callers ignore it.
            null
        }
    }

    /**
     * GET /api/v2/browse (Phase 7, M1): one page of works. Null on ANY failure —
     * a 403 until the gate adds the route to nginx (the location ships in
     * this branch's ORACLE_DEPLOYMENT.md addendum), a 404, a dead socket — because
     * the caller falls back to the v1 list it already has, and a list that used
     * to load must never turn into an error for a call that is only an upgrade.
     * An empty page is NOT null here: the caller decides whether empty means
     * "fall back" (a type the v2 side cannot serve) or "no titles".
     */
    suspend fun browseWorksV2(
        type: String? = null,
        sort: String? = null,
        limit: Int? = null,
        cursor: String? = null,
        industries: List<String>? = null,
    ): V2BrowsePage? {
        val limit = panelLimit(limit, search = false)
        // Fix 4: a browse page is a browse answer (10 min) — revisiting a
        // rail, or paging back to a page already walked, answers from the
        // cache. A null (any failure) still stores nothing.
        val key = listCacheKey(
            "browse:v4-slim1", cacheServer(), type, sort, limit, cursor, industries,
        )
        return cachedFetch(key, BROWSE_TTL_MS, V2BrowsePage::class.java, onResult = { cachePostsInBackground(it.posts) }) {
            val response = try {
                apiProvider.current().browseWorks(
                    type = type,
                    sort = sort,
                    limit = limit,
                    cursor = cursor,
                    industries = industries,
                )
            } catch (_: HttpException) {
                return@cachedFetch null
            } catch (_: IOException) {
                return@cachedFetch null
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // Search-crash fix (2026-11-28): a Gson parse failure
                // (JsonSyntaxException, a RuntimeException) used to escape here
                // and crash callers that are not inside a catch. Null means
                // "fall back", exactly like an HTTP or IO failure.
                return@cachedFetch null
            }
            if (!response.ok) return@cachedFetch null
            val artBaseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull()
            val posts = response.items.map { it.toPost(artBaseUrl) }
            V2BrowsePage(
                posts = posts,
                nextCursor = response.nextCursor,
                hasMore = response.hasMore,
                totalEstimate = response.totalEstimate,
                totalCapped = response.totalCapped == true,
                didYouMean = response.didYouMean,
            )
        }
    }

    /**
     * GET /api/v2/search (Phase 7, M1): title search over the works ledger.
     * Null on any failure, like [browseWorksV2]. An empty page is NOT null
     * and IS final (cast/industry parity live-proved 26 Dec 2026): the
     * caller falls back to v1 only on null, never on answered-empty.
     */
    suspend fun searchWorksV2(
        query: String,
        sort: String? = null,
        limit: Int? = null,
        cursor: String? = null,
        type: String? = null,
        genres: List<String>? = null,
        industries: List<String>? = null,
        network: String? = null,
        qualities: List<String>? = null,
        languages: List<String>? = null,
    ): V2BrowsePage? {
        val limit = panelLimit(limit, search = true)
        // Fix 4: a search page is a search answer (5 min) — re-running the
        // same query, or paging back to a page already walked, answers
        // from the cache. A null (any failure) still stores nothing.
        val key = listCacheKey(
            // v4: drop cached empty pages from before the backend
            // open-sample v2 search gate fix (29 Dec 2026).
            "search:v4-slim1", cacheServer(), query.trim(), sort, limit, cursor,
            type, genres, industries, network, qualities, languages,
        )
        return cachedFetch(key, SEARCH_TTL_MS, V2BrowsePage::class.java, onResult = { cachePostsInBackground(it.posts) }) {
            val response = try {
                apiProvider.current().searchWorks(
                    query = query, sort = sort, limit = limit, cursor = cursor, type = type,
                    genres = genres, industries = industries, network = network, qualities = qualities, languages = languages,
                )
            } catch (_: HttpException) {
                return@cachedFetch null
            } catch (_: IOException) {
                return@cachedFetch null
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // Search-crash fix (2026-11-28): same as browseWorksV2 — a Gson
                // parse failure must fall back to null, never escape to a caller
                // outside a catch. Cancellation still propagates.
                return@cachedFetch null
            }
            if (!response.ok) return@cachedFetch null
            val artBaseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull()
            val posts = response.items.map { it.toPost(artBaseUrl) }
            V2BrowsePage(
                posts = posts,
                nextCursor = response.nextCursor,
                hasMore = response.hasMore,
                totalEstimate = response.totalEstimate,
                totalCapped = response.totalCapped == true,
                didYouMean = response.didYouMean,
            )
        }
    }

    /**
     * GET /api/v2/works/{id} (Phase 7, M1): one work, whole, mapped to the
     * [PostDetail] the detail screen already reads. Null on any failure, so the
     * caller falls back to the v1 detail it already has.
     *
     * Fix 7 (Dec 2026): the v2 detail now embeds the cast, the season
     * artwork and the real v1 post id (`v1_post_id`, `cast_names`,
     * `season_artwork`), so a detail open is one call instead of three.
     * The `work_ref` bridge below — one `GET /api/v1/posts?work_ref=…` to
     * name the work's v1 post, then one `GET /api/v1/posts/{id}` to read
     * the cast off it — stays as the fallback for old servers and works
     * with no folded post. Either way the mapped detail's `id` is the real
     * v1 post id, or 0 when neither resolved, never the work id: Room
     * favorites/history and the adult ledger key on it. A bridge failure
     * never fails the detail: the cast section simply hides, exactly as it
     * does on a v1 row with no cast data.
     */
    suspend fun getWorkDetailV2(workId: Long, audio: String? = null): PostDetail? =
        (fetchWorkDetailV2(workId, audio) as? V2DetailResult.Found)?.detail

    /**
     * POST /api/v2/enrich — fill one title's missing metadata, live.
     *
     * The detail screen fires this in the background when a detail shows
     * blank fields, and patches the screen from the returned `filled`
     * map (the server's field names: `rating`, `genres`, `synopsis`,
     * `cast`, `poster`, `backdrop`, …). Exactly one id: a v2 row sends
     * its work id, a v1 row its post id; neither is a request at all.
     *
     * Fail-open, like every other background call on this screen: any
     * failure — a 404/503 problem body, a dead socket, a client-build
     * failure — answers null, and the detail simply keeps the blanks it
     * already shows. A cancelled load is rethrown, never swallowed into
     * null (Session 155/156).
     */
    suspend fun enrichWorkDetail(workId: Long? = null, postId: Int? = null): Map<String, String>? {
        if (workId == null && postId == null) return null
        // The server takes exactly one id — a v2 row's work id wins over
        // its bridge post id, because the work is the canonical identity
        // and the server resolves the posts from it.
        val request = if (workId != null) {
            LiveFillRequest(workId = workId)
        } else {
            LiveFillRequest(postId = postId)
        }
        val response = try {
            apiProvider.current().enrichWorkDetail(request)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
            throw ex
        } catch (_: HttpException) {
            return null
        } catch (_: IOException) {
            return null
        } catch (_: RuntimeException) {
            return null
        } catch (ex: Exception) {
            Log.w("CatalogRepository", "enrich ask failed without a request: ${ex::class.java.simpleName}: ${ex.message}")
            return null
        }
        if (!response.ok) return null
        return response.filled
    }

    /**
     * Fetches v2 work detail while distinguishing transient network/server errors
     * ([V2DetailResult.TransientFailure]) from "not found" / readiness failures
     * ([V2DetailResult.Unavailable]), so [DetailViewModel] can show offline vs server
     * messages on v2 taps without breaking [getWorkDetailV2]'s null-on-error contract.
     *
     * App-speed (Nov 2026): a repeat fetch serves the parsed detail from
     * the [DetailMemoryCache] — zero network calls, zero parse — and every
     * successful fetch populates it. Only successes are stored; a
     * transient failure or an unavailable title leaves the cache alone, so
     * the caller's retry re-asks the network instead of re-answering a
     * failure.
     */
    suspend fun fetchWorkDetailV2(workId: Long, audio: String? = null): V2DetailResult {
        val audioKey = normalizedAudioKey(audio)
        val generationAtStart = CacheGeneration.current
        val cacheKey = DetailCacheKey.V2(workId, cacheServer(), audioKey)
        if (cacheReadable()) {
            detailMemoryCache.get(cacheKey)?.let { return V2DetailResult.Found(it) }
        }
        // Fix 4: the Room layer under the memory cache — a repeat open
        // after a process death answers from disk while the row is fresh
        // (10 min), and a stale row answers at once while a background
        // refresh re-asks. Only a Found detail is ever stored, so a
        // transient failure or an unavailable title leaves the cache
        // alone, exactly like the memory layer.
        val roomKey = detailRoomKey(cacheKey)
        if (cacheReadable()) {
            // As in getPostDetail: promotion carries the original
            // cachedAtMs, so neither a fresh hit nor a stale serve
            // resets the age in the memory layer.
            apiResponseCache.getFreshEntry(roomKey, DETAIL_MEMORY_CACHE_TTL_MS, PostDetail::class.java)?.let { cached ->
                detailMemoryCache.put(
                    cacheKey, cached.value, generationAtStart,
                    cachedAtMs = cached.cachedAtMs,
                )
                return V2DetailResult.Found(cached.value)
            }
            apiResponseCache.getStaleEntry(roomKey, PostDetail::class.java)?.let { stale ->
                detailMemoryCache.put(
                    cacheKey, stale.value, generationAtStart,
                    cachedAtMs = stale.cachedAtMs,
                )
                launchBackgroundRefresh(roomKey) {
                    val result = try {
                        fetchWorkDetailV2Network(workId, audioKey)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        null
                    }
                    (result as? V2DetailResult.Found)?.detail?.let {
                        detailMemoryCache.put(cacheKey, it, generationAtStart)
                        apiResponseCache.put(roomKey, it, generationAtStart)
                    }
                }
                return V2DetailResult.Found(stale.value)
            }
        }
        val result = joinDetail(roomKey) { fetchWorkDetailV2Network(workId, audioKey) }
        (result as? V2DetailResult.Found)?.detail?.let { detail ->
            detailMemoryCache.put(cacheKey, detail, generationAtStart)
            apiResponseCache.put(roomKey, detail, generationAtStart)
            // 3669 detail truth changes between entries: the same work
            // entered via its v1 post must read the same detail, not a
            // second fetch with different blanks. Cross-cache by id.
            if (detail.id > 0) {
                val v1Key = DetailCacheKey.V1(detail.id, cacheKey.server, audioKey)
                detailMemoryCache.put(v1Key, detail, generationAtStart)
                apiResponseCache.put(detailRoomKey(v1Key), detail, generationAtStart)
            }
        }
        return result
    }

    /**
     * 3669: write a live-filled detail back through both cache layers
     * (both id doors), so the next entry shows the filled truth at
     * once instead of blanks that refill seconds later.
     */
    suspend fun updateCachedDetail(detail: PostDetail, workId: Long?, audio: String? = null) {
        val generationAtStart = CacheGeneration.current
        val audioKey = normalizedAudioKey(audio)
        val server = cacheServer()
        val keys = buildList {
            if (detail.id > 0) add(DetailCacheKey.V1(detail.id, server, audioKey))
            if (workId != null && workId > 0) add(DetailCacheKey.V2(workId, server, audioKey))
        }
        for (key in keys) {
            detailMemoryCache.put(key, detail, generationAtStart)
            runCatching {
                apiResponseCache.put(detailRoomKey(key), detail, generationAtStart)
            }
        }
    }

    /**
     * The network half of [fetchWorkDetailV2]: the v2 detail round-trip
     * plus the `work_ref` bridge, with the transient-vs-unavailable
     * contract the KDoc above spells out. No cache reads or writes here
     * — the caller owns those, so a background refresh re-asks the
     * network instead of re-serving the stale row it is supposed to
     * replace.
     */
    private suspend fun fetchWorkDetailV2Network(
        workId: Long,
        audioKey: String?,
    ): V2DetailResult {
        val response = try {
            apiProvider.current().getWorkDetail(workId)
        } catch (ex: CancellationException) {
            // A cancelled load is not a failed load: rethrow so the
            // coroutine ends cancelled instead of painting an error over a
            // screen the viewer already left (Session 155/156).
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
            // The java.util sibling is not the coroutines one — it extends
            // IllegalStateException too, so without this line it would fall
            // through to the not-ready branch below and a cancelled load
            // would answer null and retry instead of aborting (Session 156
            // parent fixup).
            throw ex
        } catch (ex: HttpException) {
            return if (ex.code() == 404) {
                V2DetailResult.Unavailable
            } else {
                V2DetailResult.TransientFailure(ex)
            }
        } catch (ex: IOException) {
            return V2DetailResult.TransientFailure(ex)
        } catch (_: IllegalStateException) {
            // Session 155 (S2): the provider throwing "Connect to a catalog
            // server first" is a first-call readiness failure, not a server
            // refusal — the server IS configured (the brand default), and a
            // re-call succeeds. Null so the caller's null-retry re-asks
            // instead of hard-failing the first tap.
            return V2DetailResult.Unavailable
        } catch (_: RuntimeException) {
            // Session 157 (S4): a provider or client-build failure that is
            // not the not-ready error — a bad address, a client build that
            // throws — is still a failure to ask, not a server refusal. The
            // S4 first tap died with no request on the wire and the hard
            // "Failed to load details" error because this failure escaped
            // the catches above; null so the caller's null-retry re-asks
            // instead of hard-failing the first tap. A dead socket still
            // throws (IOException is not a RuntimeException), so the caller
            // can still tell a refusal from a failure to ask.
            return V2DetailResult.Unavailable
        } catch (ex: Exception) {
            // Session 158 (S5): the last failure-to-ask class — a CHECKED
            // exception the catches above do not name (a TimeoutException,
            // a CertificateException from the TLS stack, any other checked
            // throw from a library on this path). It is still a failure to
            // ask, not a server refusal: null so the caller's null-retry
            // re-asks. The class is logged because the S5 Tarzan thrower
            // was never identified from code alone — the next device run
            // names it here instead of failing silently. HttpException,
            // IOException and RuntimeException are already caught above,
            // so only a checked non-IO throw lands here.
            Log.w("CatalogRepository", "detail ask failed without a request: ${ex::class.java.simpleName}: ${ex.message}")
            return V2DetailResult.Unavailable
        }
        if (!response.ok) return V2DetailResult.Unavailable
        val baseUrl = try {
            apiProvider.currentBaseUrl()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
            throw ex
        } catch (_: Exception) {
            // Batch B detail regression (2026-11-14): this used to catch only
            // IllegalStateException, so a DataStore read failure (IOException)
            // or a malformed stored URL (IllegalArgumentException from
            // normalizeServerUrl) escaped AFTER a successful detail response
            // and painted the hard "Failed to load details" error over a load
            // that had worked — the API answered 200 and the work_ref bridge
            // never even ran, because it sits after this read. A base URL the
            // detail cannot name is a failure to ask, like the catches above:
            // null so the caller's null-retry re-asks instead of hard-failing
            // the tap. (Cancellation is rethrown, never swallowed into null.)
            return V2DetailResult.Unavailable
        }
        var v1PostId = 0
        var castNames: String? = null
        var castPeople: List<com.raddstream.app.network.models.DetailPerson>? = null
        var directorPeople: List<com.raddstream.app.network.models.DetailPerson>? = null
        var seasonOptions: List<com.raddstream.app.network.models.SeasonOption>? = null
        var seasonArtwork: List<SeasonArtwork> = emptyList()
        // Fix 7 (detail v2, 3 calls -> 1, Dec 2026): the v2 detail now
        // embeds the v1 bridge (`v1_post_id`, `cast_names`,
        // `season_artwork`) — one call instead of three. Use it when the
        // server sent it; the `work_ref` bridge below stays as the
        // fallback for old servers and works with no folded post.
        // NOTE: skipping the bridge also skips the `warm=1` multi-band
        // warm the v1 detail call used to trigger. The top-link playV2
        // pre-resolve in DetailViewModel still warms the link that
        // matters for autoplay on every detail open; a first press on a
        // non-auto band may pay a cold resolve, exactly as it does today
        // when the bridge fails.
        val embeddedPostId = response.v1PostId?.takeIf { it > 0 } ?: 0
        if (embeddedPostId > 0) {
            v1PostId = embeddedPostId
            castNames = response.castNames
            castPeople = response.castPeople
            directorPeople = response.directorPeople
            seasonOptions = response.seasonOptions
            seasonArtwork = response.seasonArtwork.map { it.toSeasonArtwork() }
            // Revyl 3424: restore the detail-open warm the embedded
            // bridge skipped. playV2 pre-resolve is DB-only ranking and
            // never banks a file URL; warm=1 resolves tiers server-side
            // in parallel so Play presses a banked copy. Background,
            // silent on failure, never holds the detail.
            refreshScope.launch {
                runCatching {
                    apiProvider.current().getPostDetail(embeddedPostId, warm = "1", audio = audioKey)
                }
            }
        } else {
            val workRef = response.work?.workRef
            if (!workRef.isNullOrBlank()) {
                runCatching {
                    val post = apiProvider.current().getPosts(workRef = workRef, page = 1, limit = 1)
                        .results.firstOrNull()
                    if (post != null && post.id > 0) {
                        v1PostId = post.id
                        // Warm the auto tier too: a v2 title's Play press pays
                        // the same live resolve, and this is the only v1 detail
                        // call on this path. Audio rides along now (Gap A2
                        // follow-up): without it the warmed auto tier could be a
                        // different audio than the ladder Play presses. The tiers
                        // from this call are never shown, only cast + season art.
                        val detail = apiProvider.current().getPostDetail(
                            post.id,
                            warm = "1",
                            audio = audioKey,
                        )
                        if (detail.success && detail.data != null) {
                            castNames = detail.data.castNames
                            castPeople = detail.data.castPeople
                            directorPeople = detail.data.directorPeople
                            seasonOptions = detail.data.seasonOptions
                            seasonArtwork = detail.data.seasonArtwork
                        }
                    }
                }
            }
        }
        // toPostDetail answers null when the v2 response carries no work —
        // a 200 that cannot become a detail is unavailable, not a crash.
        val detail = response.toPostDetail(
            baseUrl, v1PostId, castNames, seasonArtwork,
            castPeople = castPeople,
            directorPeople = directorPeople,
            seasonOptions = seasonOptions,
        )
            ?: return V2DetailResult.Unavailable
        indexDetail(detail)
        return V2DetailResult.Found(detail)
    }

    /**
     * GET /api/v2/resolve/{handle} with `redirect=0` (Phase 7, M3): the
     * re-resolved link's measured facts. Null on any failure; the caller keeps
     * the v1 redirector metadata it already has. The echoed `stream_id` is the
     * v1-stream handle for the same link.
     */
    suspend fun resolveV2(handle: String): StreamResponse? {
        if (handle.isBlank()) return null
        val response = try {
            apiProvider.current().resolveV2(handle, redirect = "0")
        } catch (_: HttpException) {
            return null
        } catch (_: IOException) {
            return null
        }
        if (!response.ok) return null
        return StreamResponse(
            success = true,
            streamHandle = response.streamId,
            kind = response.kind,
            mimeType = response.mimeType,
            fileSizeBytes = response.fileSizeBytes,
            resumable = response.resumable,
            expiresIn = response.expiresIn,
            refreshed = response.refreshed,
            decrypt = response.decrypt,
            decryptNodeId = response.decryptNodeId,
            decryptKey = response.decryptKey,
        )
    }

    /**
     * Ask OUR OWN redirector about one opaque handle (`redirect=0`): metadata only, never a
     * location. Not needed to play — Media3 follows the 302 — only to learn resumability.
     *
     * Session 153: the call carries the viewer's sync key when signed in, so a
     * gated handle warms as the account that will press it instead of 402ing
     * anonymously and banking nothing. Same pattern as [playV2] below; the
     * key rides a metadata-only call, so no redirect ever carries it onward.
     */
    suspend fun resolveStream(streamId: String): StreamResponse {
        val authorization = runCatching {
            bearerHeader(settingsRepository.syncKey.first())
        }.getOrNull()
        return apiProvider.current().resolveStream(streamId, redirect = "0", authorization = authorization)
    }

    /**
     * POST /api/v2/play for one print (plan §5 step 13): the server's own ranked
     * bundle, with the coverage the v1 detail never serves. Returns null on ANY
     * failure — a 403, a 404 for a target the
     * server cannot see, a dead socket, a print with nothing playable — because the
     * caller falls back to the client-side ladder it already has, and a Play tap
     * that used to work must never turn into an error for a call that is only an
     * upgrade. A ceiling on the wait is the caller's job, not this one's.
     */
    /** Legacy door: Ready result or null, exactly as before. */
    suspend fun playV2(
        releaseId: Int,
        prefer: String? = null,
        legacyReleaseId: Boolean = true,
        copyId: Long? = null,
        quality: String? = null,
        excludeRecipeIds: List<String> = emptyList(),
        batchLimit: Int? = null,
        excludeHosts: List<String> = emptyList(),
    ): V2PlayResult? = (playV2Outcome(
        releaseId, prefer, legacyReleaseId, copyId, quality,
        excludeRecipeIds, batchLimit, excludeHosts,
    ) as? PlayV2Outcome.Ready)?.result

    /**
     * P2 sealed play outcome: an HTTP refusal keeps its envelope
     * (reason/code/premium/retry/request) instead of collapsing
     * to the same null as a dead socket, so logic can tell a
     * premium/quality refusal from transient failure. Only Ready
     * is cached; refusals are never replayed from memory.
     */
    suspend fun playV2Outcome(
        releaseId: Int,
        prefer: String? = null,
        legacyReleaseId: Boolean = true,
        copyId: Long? = null,
        quality: String? = null,
        excludeRecipeIds: List<String> = emptyList(),
        batchLimit: Int? = null,
        excludeHosts: List<String> = emptyList(),
    ): PlayV2Outcome {
        val first = playV2OutcomeOnce(
            releaseId, prefer, legacyReleaseId, copyId, quality,
            excludeRecipeIds, batchLimit, excludeHosts,
        )
        // Premium-band step-down (2 Jan Chor Nikal title 48,
        // Revyl v83): an expired-trial/Free identity asking a
        // remembered 1080p got 403 premium_locked_quality and
        // every caller collapsed it to null, so Play buffered
        // retrying the same locked band. Retry ONCE with no
        // quality: the server retargets Auto to the free cap
        // (720p live) and serves the same title playable.
        // Other refusals (episode/title locks, bans) never retry.
        if (quality.isNullOrBlank() ||
            !isPremiumQualityRefusal(first)
        ) {
            return first
        }
        return playV2OutcomeOnce(
            releaseId, prefer, legacyReleaseId, copyId, null,
            excludeRecipeIds, batchLimit, excludeHosts,
        )
    }

    private suspend fun playV2OutcomeOnce(
        releaseId: Int,
        prefer: String? = null,
        legacyReleaseId: Boolean = true,
        copyId: Long? = null,
        quality: String? = null,
        excludeRecipeIds: List<String> = emptyList(),
        batchLimit: Int? = null,
        excludeHosts: List<String> = emptyList(),
    ): PlayV2Outcome {
        val wireQuality = com.raddstream.app.data.QualityCategory.wireQualityOrNull(quality)
        // Recipe cache + coalesce (24 Dec follow-up): warm,
        // Detail pre-resolve and Play asked the identical
        // question seconds apart, each paying the round trip.
        // Same key inside 45 s answers from memory; identical
        // in-flight questions join one call (joinDetail's lazy
        // winner). Auth hash in the key: VIP/guest never share.
        val authorization = runCatching {
            bearerHeader(settingsRepository.syncKey.first())
        }.getOrNull()
        // Host-isolation flip mid-flight: keying alone does not
        // stop a caller awaiting the pre-flip answer, so a plan
        // landing after a flip is discarded and refetched once
        // under the new generation (bounded; second as-is). A
        // Play tap therefore never crowns a pre-flip plan.
        var attempt = 0
        while (true) {
        val generationAtStart = CacheGeneration.current
        val key = recipePlanCacheKey(
            server = cacheServer(),
            releaseId = releaseId,
            prefer = prefer ?: "quality",
            legacyReleaseId = legacyReleaseId,
            copyId = copyId,
            quality = wireQuality,
            excludeRecipeIds = excludeRecipeIds,
            batchLimit = batchLimit,
            authHash = authorization?.hashCode() ?: 0,
            generation = generationAtStart,
            excludeHosts = excludeHosts,
        )
        val nowMs = System.currentTimeMillis()
        recipePlanCache[key]?.let { (cached, storedAtMs) ->
            if (recipePlanCacheFresh(storedAtMs, nowMs)) {
                return PlayV2Outcome.Ready(cached)
            }
            recipePlanCache.remove(key)
        }
        val result = joinDetail("play:$key") {
            fetchPlayV2Uncached(
                releaseId, prefer, legacyReleaseId, copyId,
                wireQuality, excludeRecipeIds, batchLimit, authorization,
                excludeHosts,
            )
        }
        if (recipePlanRefetchNeeded(
                generationAtStart, CacheGeneration.current, attempt)) {
            attempt++
            continue
        }
        if (result is PlayV2Outcome.Ready &&
            generationAtStart == CacheGeneration.current) {
            if (recipePlanCache.size >= RECIPE_PLAN_CACHE_MAX_ENTRIES) {
                val cutoff = System.currentTimeMillis()
                recipePlanCache.entries.removeIf {
                    !recipePlanCacheFresh(it.value.second, cutoff)
                }
                while (recipePlanCache.size >= RECIPE_PLAN_CACHE_MAX_ENTRIES) {
                    val oldest = recipePlanCache.entries
                        .minByOrNull { it.value.second } ?: break
                    recipePlanCache.remove(oldest.key)
                }
            }
            recipePlanCache[key] = result.result to System.currentTimeMillis()
        }
        return result
        }
    }

    private suspend fun fetchPlayV2Uncached(
        releaseId: Int,
        prefer: String?,
        legacyReleaseId: Boolean,
        copyId: Long?,
        quality: String?,
        excludeRecipeIds: List<String>,
        batchLimit: Int?,
        authorization: String?,
        excludeHosts: List<String> = emptyList(),
    ): PlayV2Outcome {
        // Session 123: the call carries the viewer's sync key when signed in,
        // so the server's quality-gate mint refusal can exempt a VIP caller.
        // A guest sends no header at all. The key is read here, not passed
        // in, because every caller would otherwise have to thread it through.
        val wireNo = DetailApiCount.bundleApiCalls.incrementAndGet()
        runCatching {
            Log.d(
                "DetailApiCount",
                "bundleWireCall=$wireNo releaseId=$releaseId " +
                    "quality=${quality ?: "auto"} legacy=$legacyReleaseId " +
                    "exclude=${excludeRecipeIds.size} batch=${batchLimit ?: 0}",
            )
        }
        val response = try {
            apiProvider.current().play(
                WirePlayRequest(
                    releaseId = releaseId,
                    prefer = prefer ?: "quality",
                    // Salaar (2026-11-12): a v2 detail's print id is a cat id,
                    // and the server must not translate it through the legacy
                    // map. The caller names the universe; the default stays
                    // legacy, for the v1 detail that hands those out.
                    legacyReleaseId = legacyReleaseId,
                    copyId = copyId,
                    quality = quality,
                    excludeRecipeIds = excludeRecipeIds
                        .map { it.trim() }.filter { it.isNotEmpty() }
                        .distinct().takeIf { it.isNotEmpty() },
                    batchLimit = batchLimit,
                    // Wire field existed but was never sent: Host Debug
                    // coverage excludes already-tested hosts so /play
                    // must rank the next host first instead of serving
                    // the same winner (streamhg) on every title.
                    excludeHosts = excludeHosts
                        .map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() }
                        .distinct().takeIf { it.isNotEmpty() },
                    // This client decrypts aes-ctr copies on-device, so the
                    // server may rank such a copy as the winner for it.
                    megaDecrypt = true,
                ),
                authorization = authorization,
            )
        } catch (e: HttpException) {
            return parsePlayErrorEnvelope(
                e.code(),
                runCatching { e.response()?.errorBody()?.string() }
                    .getOrNull(),
            )
        } catch (e: IOException) {
            return PlayV2Outcome.Transient(e.javaClass.simpleName)
        }
        com.raddstream.app.data.PremiumPermissionStore.store(
            response.premiumPermission?.let {
                with(com.raddstream.app.network.models) {
                    it.premiumPermissionToken()
                }
            },
        )
        if (response.copyUnavailable == true ||
            response.qualityUnavailable == true || !response.playable
        ) {
            return PlayV2Outcome.Refused(
                httpStatus = null,
                reason = response.reason,
                code = response.code,
                premiumPermission = response.premiumPermission,
                retryAfter = response.retryAfter,
                requestId = response.requestId,
                copyUnavailable = response.copyUnavailable == true,
                qualityUnavailable = response.qualityUnavailable == true,
            )
        }
        // Hybrid recipe engine (10 Dec 2026): a recipe-only answer has no
        // stream candidates — the file URL is minted at play time — so an
        // empty candidate list is only a dead print when there are no
        // recipes either. The caller falls back to the client-side ladder
        // in both cases, exactly as before.
        if (response.streamCandidates.isEmpty() && response.recipes.isEmpty()) {
            return PlayV2Outcome.Refused(
                httpStatus = null,
                reason = response.reason,
                code = response.code,
                premiumPermission = response.premiumPermission,
                retryAfter = response.retryAfter,
                requestId = response.requestId,
            )
        }
        val baseUrl = try {
            apiProvider.currentBaseUrl()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
            throw ex
        } catch (_: Exception) {
            // Same Batch B detail-regression hole as getWorkDetailV2 above: a
            // DataStore read failure or malformed stored URL here must degrade
            // to Transient, never escape past a response that
            // already succeeded.
            return PlayV2Outcome.Transient("base-url")
        }
        val coverage = response.coverage?.toPlayerCoverage() ?: Coverage()
        val segments = response.segments.mapNotNull { it.toMediaSegment() }
        return PlayV2Outcome.Ready(V2PlayResult(bundle = response.toDomain(baseUrl), coverage = coverage,
                            segments = segments,
                            recipes = response.recipes,
                            serverTimeSeconds = response.serverTime,
                            reportEndpoint = response.reportEndpoint,
                            recommendedRecipeId = response.recommendedRecipeId,
                            releaseId = response.releaseId,
                            // Explicit-band stamp: the requested quality
                            // is the plan band. The top tier is catalog
                            // truth, not the pick — stamping it made an
                            // explicit 720p bundle race/crown 1080p
                            // under a 720p label. No quality asked
                            // (Auto/no-band) keeps the old fallback.
                            band = quality?.takeIf { it.isNotBlank() }
                                ?: response.tiers.firstOrNull()?.band
                                ?: response.auto?.band,
                            protocol = response.protocol,
                            hasMoreRecipes = response.hasMoreRecipes,
                            totalRecipes = response.totalRecipes,
                            // Envelope + tier/download truth survive
                            // the collapse to a domain bundle, for
                            // logic only; no viewer text changes.
                            reason = response.reason,
                            code = response.code,
                            ok = response.ok,
                            success = response.success,
                            premiumPermission = response.premiumPermission,
                            retryAfter = response.retryAfter,
                            requestId = response.requestId,
                            tiers = response.tiers,
                            downloadOptions = response.downloadOptions))
    }

    /**
     * POST /api/v2/prewarm/batch (24 Dec 2026): best+2 recipes
     * for a ranked set of visible/surrounding titles in one
     * call. Returns the outcome as primitives — fresh body,
     * 304 not-modified (zero bytes, shelf extends), 404
     * endpoint-missing (old server; caller parks batch and
     * falls back to per-title [playV2] warm), or plain failure
     * (all null/false) — because speculation must never surface
     * an error. Authorization mirrors [playV2].
     */
    suspend fun prewarmBatch(
        request: PrewarmBatchRequest,
        etag: String?,
    ): PrewarmBatchOutcome {
        val authorization = runCatching {
            bearerHeader(settingsRepository.syncKey.first())
        }.getOrNull()
        val resp = try {
            apiProvider.current().prewarmBatch(request, authorization, etag)
        } catch (_: HttpException) {
            return PrewarmBatchOutcome(null, null, false, false)
        } catch (_: IOException) {
            return PrewarmBatchOutcome(null, null, false, false)
        } catch (_: IllegalStateException) {
            return PrewarmBatchOutcome(null, null, false, false)
        }
        return when {
            resp.code() == 304 ->
                PrewarmBatchOutcome(null, etag, true, false)
            resp.code() == 404 ->
                PrewarmBatchOutcome(null, null, false, true)
            resp.isSuccessful -> PrewarmBatchOutcome(
                resp.body()?.takeIf { it.ok },
                resp.headers()["ETag"]?.trim()?.takeIf { it.isNotEmpty() },
                false, false,
            )
            else -> PrewarmBatchOutcome(null, null, false, false)
        }
    }

    data class PrewarmBatchOutcome(
        val response: PrewarmBatchResponse?,
        val etag: String?,
        val notModified: Boolean,
        val endpointMissing: Boolean,
    )

    /**
     * POST /api/v2/download/prepare for one print (Dec 2026, verified-only
     * downloads): the server's own verified-quality list for the release.
     * Returns null on ANY failure — a 403, a 404, a dead socket — because the
     * caller treats a failed prepare as "no verified copy", never as a reason
     * to show the viewer an error. An `ok` answer with an empty list is NOT
     * null: it is the honest "nothing verified", and the caller disables the
     * button on it. A ceiling on the wait is the caller's job, not this one's.
     */
    suspend fun prepareDownload(
        releaseId: Int,
        legacyReleaseId: Boolean,
        quality: String? = null,
        copyId: Long? = null,
        episodeId: Int? = null,
    ): DownloadPrepareResponse? {
        val wireQuality = com.raddstream.app.data.QualityCategory.wireQualityOrNull(quality)
        // Session 123: the call carries the viewer's sync key when signed in,
        // so the server's quality-gate mint refusal can exempt a VIP caller.
        // A guest sends no header at all. The key is read here, not passed
        // in, because every caller would otherwise have to thread it through.
        val authorization = runCatching {
            bearerHeader(settingsRepository.syncKey.first())
        }.getOrNull()
        return try {
            val response = apiProvider.current().prepareDownload(
                DownloadPrepareRequest(
                    releaseId = releaseId,
                    legacyReleaseId = legacyReleaseId,
                    quality = wireQuality,
                    copyId = copyId,
                    episodeId = episodeId,
                ),
                authorization = authorization,
            )
            com.raddstream.app.data.PremiumPermissionStore.store(
                response.premiumPermission?.let {
                    with(com.raddstream.app.network.models) {
                        it.premiumPermissionToken()
                    }
                },
            )
            // Recipe-first: top-level prepare metadata must survive Detail's
            // Ready(qualities)-only state. Copy it onto each quality; a
            // quality's own recipes/protocol/headers always win.
            response.copy(
                qualities = response.qualities.map { q ->
                    copyPrepareTopLevelTruth(q, response).copy(
                        // Top-level recipes ride only their own copy/category:
                        // another copy recipe must never ride this quality.
                        recipes = (q.recipes + response.recipes.filter { r ->
                            val copyOk = r.copyId == null || r.copyId == q.copyId || r.copyId == q.linkId
                            val bandOk = r.band == null ||
                                com.raddstream.app.data.QualityCategory.sameCategory(r.band, q.quality ?: q.band)
                            copyOk && bandOk
                        })
                            .distinctBy { it.recipeId ?: "${it.host}-${it.rank}-${it.band}" }
                            .sortedBy { it.rank ?: Int.MAX_VALUE },
                        // Audit P0-3: top-level protocol/mint/verdict
                        // name ONE copy; they ride only that copy (or
                        // a sole quality), never every sibling. A
                        // play-only verdict copied onto all qualities
                        // emptied the download list (greyed forever).
                        protocol = q.protocol
                            ?: response.protocol?.takeIf { prepareTopLevelIsSameCopy(q, response) }
                            ?: q.recipes.firstOrNull()?.protocol,
                        mintMode = q.mintMode
                            ?: response.mintMode?.takeIf { prepareTopLevelIsSameCopy(q, response) },
                        releaseId = q.releaseId ?: response.releaseId ?: releaseId,
                        serverTime = q.serverTime ?: response.serverTime,
                        recommendedRecipeId = q.recommendedRecipeId
                            ?: response.recommendedRecipeId
                                ?.takeIf { prepareTopLevelIsSameCopy(q, response) }
                            ?: q.recipeId,
                        reportEndpoint = q.reportEndpoint ?: response.reportEndpoint,
                        // Same-copy top-level truth: identity, size and
                        // the can_download verdict the server named once
                        // must survive Ready(qualities). Size/copy only
                        // ride a quality of that same copy (or one that
                        // named no copy); another copy never borrows it.
                        copyId = q.copyId ?: response.copyId
                            ?.takeIf { prepareTopLevelIsSameCopy(q, response) },
                        sizeBytes = q.sizeBytes ?: response.sizeBytes
                            ?.takeIf { q.copyId == null || q.copyId == response.copyId },
                        copySizeBytes = q.copySizeBytes ?: response.copySizeBytes
                            ?.takeIf { q.copyId == null || q.copyId == response.copyId },
                        canDownloadWire = q.canDownloadWire ?: response.canDownload
                            ?.takeIf { prepareTopLevelIsSameCopy(q, response) },
                        canDownloadProven = q.canDownloadProven
                            ?: response.canDownloadProven
                                ?.takeIf { prepareTopLevelIsSameCopy(q, response) },
                    )
                },
            )
        } catch (e: HttpException) {
            // Preserve the error envelope (reason/code/premium/
            // retry/request) for logic instead of collapsing a
            // named refusal to plain null. Callers already gate
            // on ok, so an ok=false envelope offers nothing.
            parsePrepareErrorEnvelope(
                runCatching { e.response()?.errorBody()?.string() }.getOrNull(),
            )
        } catch (_: IOException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Audit P1-5: a parse/other failure must verdict None,
            // never strand the Download button grey in Loading.
            null
        }
    }

    /**
     * POST /api/v2/links/{handle}/report — one playback fact about one link
     * (Session 123). Best-effort by design: true only when the server recorded
     * it; ANY failure (a 403, a dead socket,
     * a 400 for a stale handle) answers false and is dropped silently, because
     * a report must never interrupt playback or show the viewer an error.
     * `handle` is our own opaque handle — never a raw row id.
     */
    suspend fun reportLink(handle: String, event: String, latencyMs: Int? = null, error: String? = null, failureClass: String? = null): Boolean {
        // Dead route removed 26 Dec: server has no /links/{handle}/report
        // handler (always 404). Played/failed truth rides the anonymous
        // playback beacon quorum lane; manual broken-stream keeps the
        // contact submit. Never send a report nobody reads.
        return false
    }

    /**
     * POST /api/v2/episodes/{episodeId}/offset — a learned pack offset
     * (Session 123). Best-effort like [reportLink]: false on any failure, and
     * the local learned offset stays in place either way.
     */
    suspend fun reportEpisodeOffset(
        episodeId: Int,
        offsetSeconds: Int,
        chapterTitle: String? = null,
        releaseLabel: String? = null,
    ): Boolean {
        return try {
            val response = apiProvider.current().reportEpisodeOffset(
                episodeId = episodeId,
                body = EpisodeOffsetRequest(
                    offsetSeconds = offsetSeconds,
                    chapterTitle = chapterTitle,
                    releaseLabel = releaseLabel,
                ),
            )
            response.recorded
        } catch (_: HttpException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    /**
     * POST /api/v1/contact: one message for the operator's inbox. True only
     * when the server stored it — a 400 (bad category, empty body), a 403,
     * a 503 when the inbox is not wired,
     * or a dead socket all answer false, because the form keeps the text and
     * says "try again" instead of pretending the message went through.
     */
    suspend fun submitContact(
        category: String,
        subject: String,
        body: String,
        accountHint: String?,
    ): Boolean {
        return try {
            apiProvider.current().submitContact(
                ContactRequest(category, subject, body, accountHint),
            ).success
        } catch (_: HttpException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    /**
     * Ask the detail route about one id purely to learn whether it still answers, and report the
     * answer as PRIMITIVES rather than as a verdict. The verdict is `viewmodel/AdultPolicy`'s to
     * make, in one place, so a revalidation pass and a render filter can never disagree about what
     * a 404 meant; this method's job is only to not lose the distinction between "refused",
     * "served" and "I could not ask".
     *
     * That third case is the reason this exists as its own call instead of reusing
     * [getPostDetail]: that one throws an HTTP refusal and rethrows a dead
     * socket (DT-8, Dec 2026), which is correct for a screen and fatal for
     * a compliance ledger — an outage that wrote refusals would empty My
     * List on a plane flight. This method reports the answer as
     * primitives and lets AdultPolicy make the verdict.
     */
    suspend fun probePost(postId: Int): DetailProbe = try {
        val response = apiProvider.current().getPostDetail(postId)
        DetailProbe(httpStatus = HTTP_OK, bodyClaimsSuccess = response.success, noAnswer = false)
    } catch (e: HttpException) {
        // A refusal carries no parsed body here: `getPostDetail` is typed to the success shape, so
        // Retrofit throws before `{"success": false}` is ever read. The status is the fact.
        DetailProbe(httpStatus = e.code(), bodyClaimsSuccess = null, noAnswer = false)
    } catch (_: IOException) {
        DetailProbe(httpStatus = null, bodyClaimsSuccess = null, noAnswer = true)
    } catch (_: IllegalStateException) {
        // No server configured yet — ApiProvider refuses before it builds a request.
        DetailProbe(httpStatus = null, bodyClaimsSuccess = null, noAnswer = true)
    }

    /**
     * Batch 0.1: the last good remote-config body + its ETag,
     * persisted so a cold process paints Home panel feed / update
     * notice / broadcasts from last-good at once and revalidates
     * async — first skeleton/posters never wait on cold config
     * generation (Lane A: slim=2 cold 1.718s, 304-after-wait
     * 1.678s). Server-scoped key: another server's config never
     * paints here. Degraded bodies are never stored or served.
     */
    data class LastGoodRemoteConfig(
        val config: VipRemoteConfig,
        val etag: String? = null,
        // Raw wire body so cold republish can recompute the
        // v2/v3/v4 body binding; rows stored before this field
        // have null and are refused (fail-closed), next poll
        // re-delivers a verifiable body.
        val rawJson: String? = null,
    )

    private suspend fun remoteConfigCacheKey(): String =
        listCacheKey("remote-config:v1", cacheServer())

    // Deliberately NOT gated by CacheGeneration.purging: cold
    // reconcile reads this row to learn the generation, and the
    // pending marker protects the purge that follows.
    suspend fun lastGoodRemoteConfig(): LastGoodRemoteConfig? =
        apiResponseCache.getStale(
            remoteConfigCacheKey(), LastGoodRemoteConfig::class.java,
        )?.takeIf { it.config.success && !it.config.settingsUnavailable }

    suspend fun storeLastGoodRemoteConfig(
        config: VipRemoteConfig,
        etag: String?,
        rawJson: String? = null,
    ) {
        if (!config.success || config.settingsUnavailable) return
        // Sections are already resolved (posts embedded); the
        // slim=2 items map would duplicate every post on disk.
        // force: this row IS the generation signal — a purge
        // must never delete it without the watcher re-storing
        // it after (invariant pinned in RemoteConfigWatcher).
        apiResponseCache.put(
            remoteConfigCacheKey(),
            LastGoodRemoteConfig(
                config.copy(items = emptyMap()), etag, rawJson),
            generation = config.hostIsolationGeneration?.trim(),
            force = true,
        )
    }

    /**
     * Live VIP prices and payment handles; slim=2 id-ref wire, resolved here.
     * Same trust gate as RemoteConfigWatcher: direct callers (Vip/Settings/
     * Help/HostDebug) must never paint prices/handles from a body the
     * watcher would refuse (unsigned, body-tampered, or cleartext server).
     */
    suspend fun getRemoteConfig(): VipRemoteConfig {
        try {
            var result = getRemoteConfigConditional(null)
            // A 304 to a caller that sent no condition can only
            // come from a cache layer answering for us; it carries
            // no body to paint. Ask once more (the request now
            // bypasses the disk cache) instead of failing Premium
            // with an empty-body error.
            if (result.notModified) {
                Log.w("RaddConfig",
                    "direct config 304 without etag; retrying full")
                result = getRemoteConfigConditional(null)
            }
            val config = result.config
                ?: throw java.io.IOException("remote-config empty body")
            val server = runCatching { apiProvider.currentBaseUrl() }
                .getOrDefault("")
            if (!server.startsWith("https://")) {
                throw java.io.IOException("remote-config https refused")
            }
            if (!result.bodyValid ||
                !com.raddstream.app.data.ConfigSafety.configSignatureValid(
                    config.configSafety?.blockVersion,
                    config.configSafety?.signatureSha256,
                    config.configSafety?.configSignature,
                )
            ) throw java.io.IOException("remote-config signature refused")
            return config
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            // The Premium error card discards the cause; log the
            // class/code only (never a body, handle or header
            // value) so a device failure is diagnosable.
            Log.w("RaddConfig", "direct config failed: " +
                ex.javaClass.simpleName + " " +
                (ex.message?.take(80) ?: ""))
            // A signature/https refusal is a trust verdict and is
            // never masked. A transport/empty/HTTP failure may
            // serve the watcher's last-good body instead: it was
            // stored only after the same full verification, and
            // the v1 signature is re-checked here before paint.
            val trustRefusal = ex.message?.contains("refused") == true
            if (!trustRefusal) {
                val server = runCatching { apiProvider.currentBaseUrl() }
                    .getOrDefault("")
                // sanitized() inside runCatching too: a stored
                // body from an older build (R8 field-name drift
                // in LastGoodRemoteConfig) can decode with null
                // blocks, and its throw here escaped the catch
                // that was supposed to paint the error card.
                val stored = runCatching {
                    lastGoodRemoteConfig()
                }.getOrNull()
                val lastGood = runCatching {
                    stored?.config?.sanitized()
                }.getOrNull()
                // Full re-verify, not v1 alone: stored payments/ads
                // must still match the signed v2/v3/v4 body binding.
                if (lastGood != null && server.startsWith("https://") &&
                    lastGood.success && !lastGood.settingsUnavailable &&
                    com.raddstream.app.data.ConfigSafety
                        .configSignatureValid(
                            lastGood.configSafety?.blockVersion,
                            lastGood.configSafety?.signatureSha256,
                            lastGood.configSafety?.configSignature,
                        ) &&
                    com.raddstream.app.data.ConfigSafety.configBodyValid(
                        stored?.rawJson,
                        lastGood.configSafety?.blockVersion,
                        lastGood.configSafety?.bodySha256,
                        lastGood.configSafety?.bodySignature,
                        lastGood.configSafety?.bodySha256V3,
                        lastGood.configSafety?.bodySignatureV3,
                        lastGood.configSafety?.bodySha256V4,
                        lastGood.configSafety?.bodySignatureV4,
                    )
                ) {
                    Log.w("RaddConfig",
                        "direct config failed; serving last-good")
                    return lastGood
                }
            }
            throw ex
        }
    }

    /** INTERNAL Host Debug upload; returns HTTP code, ack only. */
    suspend fun uploadHostDebugReport(
        body: com.raddstream.app.network.models.HostDebugReportWire,
    ): Int = apiProvider.current().reportHostDebug(body).code()

    /**
     * INTERNAL debug-door seed recipe for one exact seed pair.
     * Returns HTTP truth + recipe or honest reason code; the seed
     * token is a header only and never appears in the result.
     */
    suspend fun hostDebugSeedRecipe(
        path: String,
        host: String,
        releaseId: Long,
        seedToken: String,
    ): com.raddstream.app.network.models.HostDebugSeedRecipeResult {
        return try {
            val resp = apiProvider.current().hostDebugSeedRecipe(
                path, host, releaseId, seedToken,
            )
            val body = resp.body()
            val recipe = (body?.recipe ?: body?.recipes?.firstOrNull())
                ?.takeIf { resp.isSuccessful && body?.ok == true }
            val reason = body?.reason ?: body?.error
                ?: com.raddstream.app.network.models
                    .hostDebugSeedErrorReason(
                        runCatching { resp.errorBody()?.string() }
                            .getOrNull(),
                    )
                ?: if (resp.isSuccessful && recipe == null) {
                    "empty_recipe"
                } else if (!resp.isSuccessful) {
                    "http_${resp.code()}"
                } else {
                    null
                }
            com.raddstream.app.network.models.HostDebugSeedRecipeResult(
                httpCode = resp.code(), recipe = recipe, reason = reason,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            com.raddstream.app.network.models.HostDebugSeedRecipeResult(
                httpCode = 0, recipe = null,
                reason = e.javaClass.simpleName,
            )
        }
    }

    /** slim=1 when a fresh home packet carries sections, else slim=3. */
    suspend fun preferredRemoteConfigSlim(): Int =
        if (runCatching {
                homePacketRepository?.preferSlimConfig() == true
            }.getOrDefault(false)
        ) 1 else 3

    /** One conditional poll: 304 = keep last good, zero body bytes. */
    suspend fun getRemoteConfigConditional(etag: String?): ConditionalConfig =
        // Body stream read + Gson parse + canonical hash are
        // blocking work. The watcher already calls from
        // Dispatchers.Default, but Premium/Settings/Help call
        // from viewModelScope (Main): reading the socket and
        // parsing slim=3 there is a main-thread stall /
        // NetworkOnMainThread risk on the Premium door.
        withContext(Dispatchers.IO) { getRemoteConfigConditionalIo(etag) }

    private suspend fun getRemoteConfigConditionalIo(etag: String?): ConditionalConfig {
        val slim = preferredRemoteConfigSlim()
        val resp = apiProvider.current().getRemoteConfig(slim, etag)
        if (resp.code() == 304) {
            return ConditionalConfig(null, etag, true, slim)
        }
        if (!resp.isSuccessful) throw retrofit2.HttpException(resp)
        // Cap before parse/canonicalise: live slim bodies are ~10-50 KB;
        // an unbounded body (hostile/MITM server) must not OOM the phone
        // or feed exponent/nesting bombs into the canonical recompute.
        val raw = resp.body()?.let { rb ->
            if (rb.contentLength() > MAX_CONFIG_BYTES) {
                rb.close()
                throw java.io.IOException("remote-config body too large")
            }
            rb.byteStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > MAX_CONFIG_BYTES) {
                        throw java.io.IOException("remote-config body too large")
                    }
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }
        val parsed = raw?.let {
            try {
                // MUST be buildRaddGson(), never plain Gson(): the
                // slim=3 items{} Post rows send INTEGER 0/1 for
                // Boolean? flags (is_animated/subtitled/
                // english_subtitled/hindi_dubbed), which stock Gson
                // throws on -- parsed=null, payment page load fails
                // and the watcher never applies config. The lenient
                // adapters in RaddGson.kt exist for exactly this.
                com.raddstream.app.network.buildRaddGson().fromJson(
                    it, VipRemoteConfig::class.java)
            } catch (ex: Exception) {
                // Class only: a parse failure must be visible in
                // device logs instead of reading as an empty body.
                Log.w("RaddConfig", "config parse failed slim=" +
                    slim + " bytes=" + it.length + " " +
                    ex.javaClass.simpleName)
                null
            }
        }
        // Direct callers (Premium payment page) get the same
        // null-normalization the watcher applies; without it an
        // explicit JSON null in payments{} NPEs in withConfig and
        // reads as "Could not load payment details".
        val body = parsed?.sanitized()?.withResolvedSections()
        // v2/v3/v4 body binding recomputed from raw wire object;
        // present-but-invalid refuses in the watcher and in
        // getRemoteConfig. Parsed-null keeps bodyValid=true by
        // the old contract (callers refuse on the null body).
        val bodyValid = parsed == null ||
            com.raddstream.app.data.ConfigSafety.configBodyValid(
                raw, parsed.configSafety?.blockVersion,
                parsed.configSafety?.bodySha256,
                parsed.configSafety?.bodySignature,
                parsed.configSafety?.bodySha256V3,
                parsed.configSafety?.bodySignatureV3,
                parsed.configSafety?.bodySha256V4,
                parsed.configSafety?.bodySignatureV4,
            )
        if (parsed != null && !bodyValid) {
            Log.w("RaddConfig",
                "config body binding invalid slim=" + slim)
        }
        // Blank etag = no fingerprint: storing it would send an
        // empty If-None-Match next poll. Weak (W/) etags ride
        // as-is — If-None-Match uses weak comparison.
        val etag = resp.headers()["ETag"]?.trim()
            ?.takeIf { it.isNotEmpty() }
        return ConditionalConfig(body, etag, false, slim, bodyValid, raw)
    }

    data class ConditionalConfig(
        val config: VipRemoteConfig?,
        val etag: String?,
        val notModified: Boolean,
        val slim: Int = 3,
        val bodyValid: Boolean = true,
        val rawJson: String? = null,
    )

    companion object {
        private const val HTTP_OK = 200
        private const val MAX_CONFIG_BYTES = 2 * 1024 * 1024

        /** F9 (Batch B): the in-memory post cache's cap — see [CatalogRepository.cachePosts]. */
        private const val POST_CACHE_MAX = 500
    }
}

/**
 * What one `GET /api/v1/posts/{id}` round-trip established, before anyone decided what to do
 * about it. `httpStatus` and `noAnswer` are mutually exclusive by construction: an answer always
 * has a status, and the absence of one is spelled [noAnswer] rather than a made-up code — a reader
 * that inferred "no status means gone" would hide a viewer's library on a timeout.
 */
data class DetailProbe(
    val httpStatus: Int?,
    val bodyClaimsSuccess: Boolean?,
    val noAnswer: Boolean,
)

/**
 * P2 sealed POST /api/v2/play outcome. Ready is the only
 * playable answer; Refused is a named server verdict (HTTP
 * error envelope or a 200 copy/quality refusal) with its
 * envelope preserved; Transient is no verdict at all (socket,
 * base-url) and may be retried. Logic must never read Refused
 * as transient or Transient as a refusal.
 */
sealed interface PlayV2Outcome {
    data class Ready(val result: V2PlayResult) : PlayV2Outcome
    data class Refused(
        val httpStatus: Int?,
        val reason: String? = null,
        val code: String? = null,
        val premiumPermission: com.google.gson.JsonElement? = null,
        val retryAfter: Long? = null,
        val requestId: String? = null,
        val copyUnavailable: Boolean = false,
        val qualityUnavailable: Boolean = false,
    ) : PlayV2Outcome
    data class Transient(val errorKind: String) : PlayV2Outcome
}

/** True only for the free-cap quality lock, the one refusal a
 *  no-quality (server-capped Auto) retry can cure. Episode,
 *  title and ban refusals stay refused. Pure. */
internal fun isPremiumQualityRefusal(outcome: PlayV2Outcome): Boolean =
    outcome is PlayV2Outcome.Refused &&
        (outcome.code == "premium_locked_quality" ||
            outcome.reason == "premium_locked_quality")

/** Parse an HTTP play error body into its envelope, pure. An
 *  unparseable body is still a refusal named by status alone. */
internal fun parsePlayErrorEnvelope(
    httpStatus: Int,
    body: String?,
): PlayV2Outcome.Refused {
    val text = body?.trim()?.takeIf { it.isNotEmpty() && it.length <= 65_536 }
    val parsed = text?.let {
        runCatching {
            // buildRaddGson, never plain Gson(): int-for-Boolean
            // wire fields throw under stock Gson (Team2 flaw).
            com.raddstream.app.network.buildRaddGson().fromJson(
                it,
                com.raddstream.app.network.models.WirePlayResponse::class.java,
            )
        }.getOrNull()
    }
    return PlayV2Outcome.Refused(
        httpStatus = httpStatus,
        reason = parsed?.reason,
        code = parsed?.code,
        premiumPermission = parsed?.premiumPermission,
        retryAfter = parsed?.retryAfter,
        requestId = parsed?.requestId,
        copyUnavailable = parsed?.copyUnavailable == true,
        qualityUnavailable = parsed?.qualityUnavailable == true,
    )
}

/**
 * What POST /api/v2/play hands back, as the app uses it: the server-ranked bundle plus
 * the print's coverage (the chapter data) plus the Skip Intro / Skip Recap windows
 * (MX #4) for the episode being played. The three ride together because they all
 * belong to the bundle's print, not to any one rung — the detail screen stages all
 * three under the winner's handle, and the player reads them back from the same place.
 */
data class V2PlayResult(
    val bundle: PlayBundle,
    val coverage: Coverage,
    /** Skip windows for this play, in file coordinates; empty when nothing is stored. */
    val segments: List<MediaSegment> = emptyList(),
    /**
     * Hybrid recipe engine (10 Dec 2026): ranked mint recipes for the
     * requested band, when the server served them. Empty on the
     * candidate path — the bundle above is then the whole answer. The
     * recipes are data, never executed here: the caller mints at Play
     * time (the mint TTL is short) and the pre-resolve path only carries
     * them along.
     */
    val recipes: List<WireRecipe> = emptyList(),
    /** Server unix seconds from /play — the recipe staleness clock. */
    val serverTimeSeconds: Long? = null,
    /** Report endpoint from /play, or the default when absent. */
    val reportEndpoint: String? = null,
    val recommendedRecipeId: String? = null,
    val releaseId: Long? = null,
    val band: String? = null,
    val protocol: String? = null,
    /** Server: more ranked recipes past this batch (wave fetch). */
    val hasMoreRecipes: Boolean? = null,
    val totalRecipes: Int? = null,
    // Contract envelope + tier/download truth, preserved past
    // the domain collapse for logic; absent stays unknown.
    val reason: String? = null,
    val code: String? = null,
    val ok: Boolean? = null,
    val success: Boolean? = null,
    val premiumPermission: com.google.gson.JsonElement? = null,
    val retryAfter: Long? = null,
    val requestId: String? = null,
    val tiers: List<com.raddstream.app.network.models.WirePlayTier> = emptyList(),
    val downloadOptions: List<com.raddstream.app.network.models.WirePlayCandidate> =
        emptyList(),
) {
    /** The ranked recipe plan for this play, or null when there are no recipes. */
    fun recipePlan(): RecipePlan? {
        if (recipes.isEmpty()) return null
        return RecipePlan(
            recipes = recipes,
            releaseId = releaseId,
            band = band,
            serverTimeSeconds = serverTimeSeconds,
            reportEndpoint = reportEndpoint,
            recommendedRecipeId = recommendedRecipeId,
            protocol = protocol,
            hasMoreRecipes = hasMoreRecipes,
            totalRecipes = totalRecipes,
        )
    }
}

/**
 * One page of a v2 list (Phase 7, M1): the mapped rows plus the keyset cursor
 * for the next page. `hasMore` is the server's own answer; a null cursor with
 * `hasMore` true means the server withheld the cursor and the caller must stop.
 */
data class V2BrowsePage(
    val posts: List<Post>,
    val nextCursor: String?,
    val hasMore: Boolean,
    /** The server's rough total for this query, or null when it did not say. */
    val totalEstimate: Int? = null,
    /** True when the server capped the total: the real total is larger than totalEstimate. */
    val totalCapped: Boolean = false,
    val didYouMean: String? = null,
)

/** Outcome of [CatalogRepository.fetchWorkDetailV2], distinguishing transient failure from 404/unavailable. */
sealed interface V2DetailResult {
    data class Found(val detail: PostDetail) : V2DetailResult
    data object Unavailable : V2DetailResult
    data class TransientFailure(val error: Exception) : V2DetailResult
}

/**
 * Feel-instant S3c: one list row as one index row. The title is the
 * display title — the words the viewer actually reads — and the popularity
 * is the coverage ranking the sort already uses (releases + sources), so
 * the index orders the way "Most versions" does. Null when the row has no
 * readable title: a titleless row is unsearchable, and indexing it would
 * only ever answer a blank query.
 */
internal fun Post.toCatalogFtsEntry(): CatalogFtsEntity? {
    val title = displayTitle.takeIf { it.isNotBlank() } ?: return null
    return CatalogFtsEntity(
        title = title,
        year = year,
        type = contentType,
        posterUrl = posterUrl,
        popularity = (releaseCount ?: 0) + (sourceCount ?: 0),
    )
}

/**
 * Feel-instant S3c: one detail as one index row — the deep-link path that
 * never passed through a list. A detail carries no release/source counts,
 * so its popularity is its release total (the capped list's size when the
 * server truncated it); a title with no releases still indexes, at zero.
 */
internal fun PostDetail.toCatalogFtsEntry(): CatalogFtsEntity? {
    val title = displayTitle.takeIf { it.isNotBlank() } ?: return null
    return CatalogFtsEntity(
        title = title,
        year = year,
        type = contentType,
        posterUrl = posterUrl,
        popularity = totalReleases,
    )
}

/** Live page size: 672 channels = 4 pages, each ~1/4 the old single body. */
internal const val LIVE_TV_PAGE_SIZE = 200

/** Hard stop so a lying has_more can never loop the phone forever. */
internal const val LIVE_TV_MAX_PAGES = 20

/**
 * Walk Live pages until the server says no more. Stops on has_more
 * false, a missing/non-advancing next_offset, an empty page, or the
 * page cap — a truncated-but-honest list beats an endless loop.
 * Channels dedupe by id (a registry edit mid-walk shifts offsets);
 * categories/total come from the first page.
 */
internal suspend fun fetchAllLiveTvPages(
    fetch: suspend (offset: Int) -> LiveTvChannelsResponse,
): LiveTvChannelsResponse {
    val channels = LinkedHashMap<Int, LiveTvChannel>()
    var first: LiveTvChannelsResponse? = null
    var offset = 0
    repeat(LIVE_TV_MAX_PAGES) {
        val page = fetch(offset)
        if (first == null) first = page
        page.channels.forEach { channels.putIfAbsent(it.id, it) }
        val next = page.nextOffset
        if (!page.hasMore || page.channels.isEmpty() || next == null || next <= offset) {
            return page.copy(
                channels = channels.values.toList(),
                categories = first?.categories ?: page.categories,
                total = first?.total ?: page.total,
                hasMore = false,
                nextOffset = null,
            )
        }
        offset = next
    }
    val head = first ?: LiveTvChannelsResponse()
    return head.copy(
        channels = channels.values.toList(),
        hasMore = false,
        nextOffset = null,
    )
}

/**
 * Audit P0-3 (27 Dec 2026): top-level prepare fields name one copy.
 * They may ride a quality only when it is that copy (copyId/linkId
 * match) or the sole quality in the answer. A quality naming no
 * copy among siblings is NOT proof it is the named copy.
 */
internal fun prepareTopLevelIsSameCopy(
    quality: VerifiedDownloadQuality,
    response: DownloadPrepareResponse,
): Boolean {
    val topCopy = response.copyId ?: response.linkId
        ?: return response.qualities.size <= 1
    // Null never matches null: an anonymous quality beside
    // siblings is not the named copy, and a sibling naming
    // only linkId is not absolved by an absent top linkId.
    fun sameId(a: Long?, b: Long?): Boolean = a != null && a == b
    return sameId(quality.copyId, topCopy) ||
        sameId(quality.linkId, topCopy) ||
        sameId(quality.copyId, response.linkId) ||
        sameId(quality.linkId, response.copyId) ||
        response.qualities.size <= 1
}

// Contract proof copy: backend pops link/host/proof off each
// quality and names it once at top level. It rides back only
// onto the same copy (or a sole quality); a sibling never
// borrows another copy's proof, and a quality's own proof
// always wins. Envelope reason/code/retry/request name the
// whole answer, so they ride every quality for logic.
internal fun copyPrepareTopLevelTruth(
    quality: VerifiedDownloadQuality,
    response: DownloadPrepareResponse,
): VerifiedDownloadQuality {
    val sameCopy = prepareTopLevelIsSameCopy(quality, response)
    fun <T> top(value: T?): T? = value?.takeIf { sameCopy }
    return quality.copy(
        host = quality.host ?: top(response.host),
        servingStatus = quality.servingStatus ?: top(response.servingStatus),
        linkProven = quality.linkProven ?: top(response.linkProven),
        hostProven = quality.hostProven ?: top(response.hostProven),
        proofLevel = quality.proofLevel ?: top(response.proofLevel),
        linkStatus = quality.linkStatus ?: top(response.linkStatus),
        hostStatus = quality.hostStatus ?: top(response.hostStatus),
        registryEnabled = quality.registryEnabled ?: top(response.registryEnabled),
        hostsEnabled = quality.hostsEnabled ?: top(response.hostsEnabled),
        servingConflict = quality.servingConflict ?: top(response.servingConflict),
        downloadableWire = quality.downloadableWire ?: top(response.downloadable),
        soleConditional = quality.soleConditional ?: top(response.soleConditional),
        linkId = quality.linkId ?: top(response.linkId),
        band = quality.band ?: top(response.band),
        reason = quality.reason ?: response.reason,
        code = quality.code ?: response.code,
        // Claim block names the whole answer (counting state), so
        // it rides every quality like reason/code; the quality's
        // own block, when served, wins.
        claim = quality.claim ?: response.claim,
        downloadClaim = quality.downloadClaim ?: response.downloadClaim,
        retryAfter = quality.retryAfter ?: response.retryAfter,
        requestId = quality.requestId ?: response.requestId,
    )
}

// A named prepare refusal keeps its envelope: ok=false and no
// qualities, so existing ok-gated callers offer nothing while
// logic can still read reason/code/premium/retry/request.
internal fun parsePrepareErrorEnvelope(body: String?): DownloadPrepareResponse? {
    val text = body?.trim()?.takeIf { it.isNotEmpty() && it.length <= 65_536 }
        ?: return null
    val parsed = runCatching {
        com.raddstream.app.network.buildRaddGson().fromJson(text, DownloadPrepareResponse::class.java)
    }.getOrNull() ?: return null
    val named = parsed.reason != null || parsed.code != null ||
        parsed.premiumPermission != null || parsed.retryAfter != null ||
        parsed.requestId != null || parsed.claimBlock != null
    if (!named) return null
    return parsed.copy(ok = false, qualities = emptyList(), recipes = emptyList())
}
