package com.raddstream.app.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.data.local.ApiResponseCacheDao
import com.raddstream.app.data.local.ApiResponseCacheEntity
import com.raddstream.app.data.local.AppDatabase
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostsResponse
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Fix 4 (API response caching, Dec 2026): the short-TTL cache — memory
 * first, Room second — driven directly, with a controllable clock so a
 * TTL can pass without waiting for it.
 *
 * x86_64-only like every Robolectric suite (see the arm64 exclusion in
 * `app/build.gradle.kts`).
 */
@RunWith(RobolectricTestRunner::class)
class ApiResponseCacheTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: ApiResponseCacheDao

    /** The clock the cache under test reads; tests move it by hand. */
    private var nowMs: Long = 1_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.apiResponseCacheDao()
        nowMs = 1_000_000L
    }

    @After
    fun tearDown() {
        db.close()
        com.raddstream.app.data.CacheGeneration.current = null
        com.raddstream.app.data.CacheGeneration.purging.set(false)
    }

    private fun cache(maxMemoryEntries: Int = API_RESPONSE_CACHE_MAX_MEMORY_ENTRIES) =
        ApiResponseCache(dao, buildRaddGson(), { nowMs }, maxMemoryEntries)

    private fun page(vararg titles: String) = PostsResponse(
        results = titles.mapIndexed { index, title ->
            Post(id = 100 + index, title = title, cleanTitle = title, year = 2023)
        },
    )

    @Test
    fun `a fresh put answers from memory without a disk read`() = runBlocking {
        val cache = cache()
        cache.put("search:v2|server|jawan", page("Jawan"))
        val fresh = cache.getFresh("search:v2|server|jawan", SEARCH_TTL_MS, PostsResponse::class.java)
        assertEquals(listOf("Jawan"), fresh?.results?.map { it.title })
        assertEquals(1, cache.memorySize())
    }

    @Test
    fun `a stale entry is not fresh but still serves stale`() = runBlocking {
        val cache = cache()
        cache.put("search:v2|server|jawan", page("Jawan"))
        nowMs += SEARCH_TTL_MS + 1
        assertNull(cache.getFresh("search:v2|server|jawan", SEARCH_TTL_MS, PostsResponse::class.java))
        // The stale read dropped the memory entry, so this one comes
        // back from the Room row — the disk half outlives the TTL.
        assertEquals(
            listOf("Jawan"),
            cache.getStale("search:v2|server|jawan", PostsResponse::class.java)?.results?.map { it.title },
        )
    }

    @Test
    fun `a Room row survives a new cache instance (process death)`() = runBlocking {
        cache().put("browse:v2|server|movie", page("Jawan", "Dune"))
        // A new instance has an empty memory map — exactly what a
        // process death leaves behind — and still answers from Room.
        val restarted = cache()
        assertEquals(0, restarted.memorySize())
        val fresh = restarted.getFresh("browse:v2|server|movie", BROWSE_TTL_MS, PostsResponse::class.java)
        assertEquals(listOf("Jawan", "Dune"), fresh?.results?.map { it.title })
        // The Room hit promoted the parsed page into memory, so the
        // next read is the fast one.
        assertEquals(1, restarted.memorySize())
    }

    @Test
    fun `a stale Room row is never fresh`() = runBlocking {
        cache().put("search:v2|server|jawan", page("Jawan"))
        nowMs += SEARCH_TTL_MS + 1
        val restarted = cache()
        assertNull(restarted.getFresh("search:v2|server|jawan", SEARCH_TTL_MS, PostsResponse::class.java))
        assertEquals(
            listOf("Jawan"),
            restarted.getStale("search:v2|server|jawan", PostsResponse::class.java)?.results?.map { it.title },
        )
    }

    @Test
    fun `a corrupt row reads as a miss, never a crash`() = runBlocking {
        dao.upsert(ApiResponseCacheEntity("search:v2|server|jawan", "{not json", nowMs))
        val cache = cache()
        assertNull(cache.getFresh("search:v2|server|jawan", SEARCH_TTL_MS, PostsResponse::class.java))
        assertNull(cache.getStale("search:v2|server|jawan", PostsResponse::class.java))
    }

    @Test
    fun `the memory map evicts its least-recently-used entry past the cap`() = runBlocking {
        val cache = cache(maxMemoryEntries = 2)
        cache.put("k1", page("One"))
        cache.put("k2", page("Two"))
        cache.put("k3", page("Three"))
        assertEquals(2, cache.memorySize())
        // k1 was the eldest, so it is the one that left memory — but its
        // Room row is still there, so it still answers (from disk).
        assertEquals(
            listOf("One"),
            cache.getFresh("k1", BROWSE_TTL_MS, PostsResponse::class.java)?.results?.map { it.title },
        )
    }

    @Test
    fun `a put prunes the oldest rows past the cap`() = runBlocking {
        val cache = cache()
        repeat(API_RESPONSE_CACHE_MAX_ROWS + 5) { index ->
            // A distinct stamp per row, so "oldest" is unambiguous —
            // ties on the stamp would prune arbitrarily among themselves.
            nowMs += 1
            cache.put("k$index", page("Title $index"))
        }
        // The five oldest rows are gone; the newest one is still there.
        assertNull(dao.get("k0"))
        assertNull(dao.get("k4"))
        assertTrue(dao.get("k${API_RESPONSE_CACHE_MAX_ROWS + 4}") != null)
    }

    @Test
    fun `a cache without a DAO is memory-only and still works`() = runBlocking {
        val memoryOnly = ApiResponseCache(null, buildRaddGson(), { nowMs })
        memoryOnly.put("search:v2|server|jawan", page("Jawan"))
        assertEquals(
            listOf("Jawan"),
            memoryOnly.getFresh("search:v2|server|jawan", SEARCH_TTL_MS, PostsResponse::class.java)
                ?.results?.map { it.title },
        )
    }

    @Test
    fun `a future-dated entry is not fresh but still serves stale`() = runBlocking {
        val cache = cache()
        cache.put("search:v2|server|jawan", page("Jawan"))
        // Clock moved backwards after the put: negative age must
        // not read as fresh until the clock catches up.
        nowMs -= 60_000L
        assertNull(cache.getFresh("search:v2|server|jawan", SEARCH_TTL_MS, PostsResponse::class.java))
        assertEquals(
            listOf("Jawan"),
            cache.getStale("search:v2|server|jawan", PostsResponse::class.java)?.results?.map { it.title },
        )
    }

    @Test
    fun `put with stale generation stamp is dropped and clearAll kills stale serve`() = runBlocking {
        val cache = cache()
        com.raddstream.app.data.CacheGeneration.current = "gen-b"
        // Fetched under gen-a, landing after the flip: dropped.
        cache.put("k", page("Stale"), generation = "gen-a")
        assertNull(cache.getStale("k", PostsResponse::class.java))
        cache.put("k", page("Fresh"), generation = "gen-b")
        assertEquals(
            listOf("Fresh"),
            cache.getStale("k", PostsResponse::class.java)?.results?.map { it.title },
        )
        // While purging, unkeyed writes drop; force (last-good) lands.
        com.raddstream.app.data.CacheGeneration.purging.set(true)
        cache.put("k2", page("During"), generation = "gen-b")
        assertNull(cache.getStale("k2", PostsResponse::class.java))
        cache.put("k2", page("LastGood"), generation = "gen-b", force = true)
        assertEquals(
            listOf("LastGood"),
            cache.getStale("k2", PostsResponse::class.java)?.results?.map { it.title },
        )
        com.raddstream.app.data.CacheGeneration.purging.set(false)
        cache.clearAll()
        assertNull(cache.getStale("k", PostsResponse::class.java))
        assertNull(cache.getStale("k2", PostsResponse::class.java))
        com.raddstream.app.data.CacheGeneration.current = null
    }

    @Test
    fun `stale serve carries the original cachedAtMs and never resets age`() = runBlocking {
        val fetchedAtMs = nowMs
        cache().put("detail:v4:v1:42|s|", page("Jawan"))

        // Fresh entry read (new instance = Room promotion) carries
        // the fetch stamp, not the promotion time.
        nowMs += 60_000L
        val restarted = cache()
        assertEquals(
            fetchedAtMs,
            restarted.getFreshEntry("detail:v4:v1:42|s|", BROWSE_TTL_MS, PostsResponse::class.java)
                ?.cachedAtMs,
        )

        // Past the TTL the stale serve still carries the original
        // stamp, however often it is served — so a caller promoting
        // it into another layer cannot make it fresh again.
        nowMs = fetchedAtMs + BROWSE_TTL_MS + 1L
        assertNull(
            restarted.getFreshEntry("detail:v4:v1:42|s|", BROWSE_TTL_MS, PostsResponse::class.java),
        )
        assertEquals(
            fetchedAtMs,
            restarted.getStaleEntry("detail:v4:v1:42|s|", PostsResponse::class.java)?.cachedAtMs,
        )
        nowMs += BROWSE_TTL_MS
        assertEquals(
            fetchedAtMs,
            restarted.getStaleEntry("detail:v4:v1:42|s|", PostsResponse::class.java)?.cachedAtMs,
        )

        // Only a fresh fetch (put) updates the timestamp.
        val refetchedAtMs = nowMs
        restarted.put("detail:v4:v1:42|s|", page("Jawan 2"))
        val fresh = restarted.getFreshEntry(
            "detail:v4:v1:42|s|", BROWSE_TTL_MS, PostsResponse::class.java,
        )
        assertEquals(refetchedAtMs, fresh?.cachedAtMs)
        assertEquals(listOf("Jawan 2"), fresh?.value?.results?.map { it.title })
    }

    @Test
    fun `clearAll propagates Room failure and still clears memory`() = runBlocking {
        val throwingDao = Proxy.newProxyInstance(
            ApiResponseCacheDao::class.java.classLoader,
            arrayOf(ApiResponseCacheDao::class.java),
        ) { _, method, _ ->
            if (method.name == "clear") {
                throw IllegalStateException("room clear boom")
            } else throw UnsupportedOperationException(method.name)
        } as ApiResponseCacheDao
        val cache = ApiResponseCache(throwingDao, buildRaddGson(), { nowMs })
        // Room upsert failure is the write-path swallow; memory lands.
        cache.put("k", page("Jawan"))
        assertEquals(1, cache.memorySize())
        // P0: clear failure escapes so the purge pending marker
        // retries instead of committing over a failed clear.
        val failure = runCatching { cache.clearAll() }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(0, cache.memorySize())
    }
}
