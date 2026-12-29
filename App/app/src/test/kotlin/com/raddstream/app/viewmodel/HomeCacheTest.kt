package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gap A5: the Home cache round-trips through JSON, never caches a panel
 * rail, and never lets a corrupt payload blank Home.
 */
class HomeCacheTest {

    private fun post(id: Int) = Post(id = id, title = "Title $id")

    private fun sections() = listOf(
        HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(post(1), post(2))),
        HomeSection(key = "movie", title = "Movies", type = "movie", items = emptyList()),
        HomeSection(
            key = "panel:hero",
            title = "Hero",
            type = null,
            items = listOf(post(9)),
            panelManaged = true,
        ),
    )

    @Test
    fun `encode then decode returns the same rows`() {
        val json = encodeHomeCache(sections(), updatedAtMs = 1_000L)
        val decoded = decodeHomeCache(json)

        assertEquals(1_000L, decoded?.updatedAtMs)
        assertEquals(listOf("recent", "movie"), decoded?.sections?.map { it.key })
        assertEquals(listOf(1, 2), decoded?.sections?.firstOrNull()?.items?.map { it.id })
    }

    @Test
    fun `panel managed sections are never cached`() {
        val decoded = decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))

        assertTrue(decoded?.sections?.none { it.key == "panel:hero" } == true)
    }

    @Test
    fun `corrupt json decodes to null`() {
        assertNull(decodeHomeCache("{not json"))
        assertNull(decodeHomeCache(""))
    }

    @Test
    fun `pre-proven-only payloads decode to null`() {
        // 23 Dec 2026 proven-only Home: a cache (or bundled seed) written
        // before the order carries no version field and must never show
        // its possibly-unproven rows again, even offline.
        val legacy = """{"updatedAtMs":1000,"sections":[{"key":"recent","title":"Recently added","items":[{"id":1,"title":"Old"}]}]}"""
        assertNull(decodeHomeCache(legacy))
        assertNull(decodeHomeCache(legacy.replace("\"updatedAtMs\"", "\"version\":1,\"updatedAtMs\"")))
        // A current payload still round-trips.
        assertEquals(
            HOME_CACHE_VERSION,
            decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))?.version,
        )
    }

    @Test
    fun `null shapes inside the payload decode to null, never crash`() {
        // Gson writes JSON nulls past Kotlin non-null types; every
        // null shape must reject the payload, not NPE on restore.
        val v = HOME_CACHE_VERSION
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":null}"))
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":[null]}"))
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":" +
                "[{\"key\":null,\"title\":\"T\",\"items\":[]}]}"))
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":" +
                "[{\"key\":\"k\",\"title\":null,\"items\":[]}]}"))
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":" +
                "[{\"key\":\"k\",\"title\":\"T\",\"items\":null}]}"))
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":" +
                "[{\"key\":\"k\",\"title\":\"T\",\"items\":[null]}]}"))
        assertNull(decodeHomeCache(
            "{\"updatedAtMs\":1,\"version\":$v,\"sections\":" +
                "[{\"key\":\"k\",\"title\":\"T\",\"items\":" +
                "[{\"id\":1,\"title\":null}]}]}"))
        assertNull(decodeHomeCache("null"))
    }

    @Test
    fun `empty sections decode to null`() {
        assertNull(decodeHomeCache(encodeHomeCache(emptyList(), updatedAtMs = 1_000L)))
    }

    @Test
    fun `restored sections are not loading`() {
        val decoded = decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L)!!)!!
        val restored = restoreHomeSections(decoded)

        assertEquals(listOf("recent", "movie"), restored.map { it.key })
        assertTrue(restored.none { it.loading })
        assertEquals(listOf(1, 2), restored.first().items.map { it.id })
    }

    @Test
    fun `industry filter survives home cache round-trip`() {
        val regional = listOf(
            HomeSection(
                key = "bollywood",
                title = "Bollywood",
                type = null,
                industry = "bollywood",
                items = listOf(post(5)),
            ),
        )
        val decoded = decodeHomeCache(encodeHomeCache(regional, updatedAtMs = 2_000L))!!
        val restored = restoreHomeSections(decoded)

        assertEquals("bollywood", restored.single().industry)
    }

    @Test
    fun `seeded sections are never cached`() {
        val seeded = restoreSeedSections(
            decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))!!,
        )

        assertTrue(seeded.all { it.seeded })
        assertNull(decodeHomeCache(encodeHomeCache(seeded, updatedAtMs = 2_000L)))
    }

    @Test
    fun `restored seed sections keep their rows and are not loading`() {
        val decoded = decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))!!
        val restored = restoreSeedSections(decoded)

        assertEquals(listOf("recent", "movie"), restored.map { it.key })
        assertTrue(restored.all { it.seeded })
        assertTrue(restored.none { it.loading })
        assertEquals(listOf(1, 2), restored.first().items.map { it.id })
    }

    @Test
    fun `a live section next to a seeded one caches only the live one`() {
        val seeded = restoreSeedSections(
            decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))!!,
        )
        val live = HomeSection(
            key = "series",
            title = "Series",
            type = "series",
            items = listOf(post(7)),
        )
        val decoded = decodeHomeCache(encodeHomeCache(seeded + live, updatedAtMs = 2_000L))

        assertEquals(listOf("series"), decoded?.sections?.map { it.key })
    }

    @Test
    fun `restored sections are marked restored and never re-cached`() {
        // Proven-only Home (23 Dec 2026): restored rows are first
        // paint only. If a partial refresh re-cached a rail the
        // server never re-answered, its stale rows would be stamped
        // fresh proven forever, even after a title lost proven
        // status. Mirrors the seeded rule.
        val restored = restoreHomeSections(
            decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))!!,
        )

        assertTrue(restored.all { it.restored })
        assertNull(decodeHomeCache(encodeHomeCache(restored, updatedAtMs = 2_000L)))
    }

    @Test
    fun `a live section next to a restored one caches only the live one`() {
        // The partial-refresh shape: one rail answered, one kept its
        // restored rows. Only the answered rail is written back.
        val restored = restoreHomeSections(
            decodeHomeCache(encodeHomeCache(sections(), updatedAtMs = 1_000L))!!,
        )
        val live = HomeSection(
            key = "series",
            title = "Series",
            type = "series",
            items = listOf(post(7)),
        )
        val decoded = decodeHomeCache(encodeHomeCache(restored + live, updatedAtMs = 2_000L))

        assertEquals(listOf("series"), decoded?.sections?.map { it.key })
    }

    @Test
    fun `a cached Because you watch restores hidden, never as a rail`() {
        // Sweep (7 Dec 2026): the merge folds "Because you watch" into
        // "For you" — a cache written before the merge must not resurrect
        // it as a second personalised rail on a cold start.
        val because = HomeSection(
            key = BECAUSE_YOU_WATCH_KEY,
            title = "Because you watch",
            type = null,
            relatedWorkId = 42,
            items = listOf(post(3)),
        )
        val decoded = decodeHomeCache(encodeHomeCache(sections() + because, updatedAtMs = 3_000L))!!
        val restored = restoreHomeSections(decoded)

        val restoredBecause = restored.single { it.key == BECAUSE_YOU_WATCH_KEY }
        assertTrue(restoredBecause.hidden)
        // …and the visible gate drops it, while the rows stay in the
        // state for the "For you" ranker's pool.
        val state = HomeUiState(sections = restored)
        assertTrue(state.visibleSections.none { it.key == BECAUSE_YOU_WATCH_KEY })
        assertTrue(state.sections.single { it.key == BECAUSE_YOU_WATCH_KEY }.items.map { it.id } == listOf(3))
    }

    @Test
    fun `a hidden section never renders but stays in state`() {
        val state = HomeUiState(
            sections = listOf(
                HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(post(1))),
                HomeSection(
                    key = BECAUSE_YOU_WATCH_KEY,
                    title = "Because you watch",
                    type = null,
                    relatedWorkId = 42,
                    items = listOf(post(2)),
                    hidden = true,
                ),
            ),
        )

        assertEquals(listOf("recent"), state.visibleSections.map { it.key })
        assertEquals(listOf(2), state.sections.single { it.hidden }.items.map { it.id })
    }

    @Test
    fun `v3 payload round-trips generation and server stamps`() {
        val decoded = decodeHomeCache(
            encodeHomeCache(
                sections(), updatedAtMs = 1_000L,
                generation = "gen-a", server = "https://srv.example/",
            ),
        )
        assertEquals(3, decoded?.version)
        assertEquals("gen-a", decoded?.generation)
        assertEquals("https://srv.example/", decoded?.server)
    }

    @Test
    fun `pre-stamp v2 payload decodes to null`() {
        // Generation P1: a v2 cache carries no generation/server
        // stamp, so it can never prove it is post-flip — rejected
        // on version alone, exactly like the pre-proven payloads.
        val v2 = """{"updatedAtMs":1000,"version":2,"sections":[{"key":"recent","title":"Recently added","items":[{"id":1,"title":"Old"}]}]}"""
        assertNull(decodeHomeCache(v2))
    }

    @Test
    fun `paintable only on matching generation server and no purge`() {
        val payload = decodeHomeCache(
            encodeHomeCache(
                sections(), updatedAtMs = 1_000L,
                generation = "gen-a", server = "https://srv.example/",
            ),
        )!!
        // Exact match paints; trailing slash on the live server is
        // the same server.
        assertTrue(
            homeCachePaintable(payload, "gen-a", "https://srv.example", purging = false),
        )
        // Flip, other server, or a running/failed purge: skip.
        assertTrue(
            !homeCachePaintable(payload, "gen-b", "https://srv.example", purging = false),
        )
        assertTrue(
            !homeCachePaintable(payload, "gen-a", "https://other.example", purging = false),
        )
        assertTrue(
            !homeCachePaintable(payload, "gen-a", "https://srv.example", purging = true),
        )
        // Unknown live generation never matches a stamped payload.
        assertTrue(
            !homeCachePaintable(payload, null, "https://srv.example", purging = false),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `off-main codec queues gson on the supplied dispatcher`() = runTest {
        // Scope A: decode/encode must not run on the caller's
        // (Main) thread. An Unconfined caller runs eagerly until
        // the first suspension, so an inline codec would complete
        // at once; the wrapper must instead queue on the supplied
        // dispatcher and only finish when it runs.
        val dispatcher = StandardTestDispatcher(testScheduler)
        val json = encodeHomeCache(sections(), updatedAtMs = 1_000L)
        val decoded = async(Dispatchers.Unconfined) {
            decodeHomeCacheOffMain(json, dispatcher)
        }
        assertFalse(decoded.isCompleted)
        advanceUntilIdle()
        assertEquals(1_000L, decoded.await()?.updatedAtMs)

        val encoded = async(Dispatchers.Unconfined) {
            encodeHomeCacheOffMain(sections(), updatedAtMs = 2_000L, dispatcher = dispatcher)
        }
        assertFalse(encoded.isCompleted)
        advanceUntilIdle()
        assertEquals(2_000L, decodeHomeCache(encoded.await())?.updatedAtMs)
    }

    @Test
    fun `restored sections are snapshots not the decoder's lists`() {
        // Scope A: publishing must not alias Gson's mutable lists —
        // mutating the payload afterwards cannot move Home's rows.
        val items = mutableListOf(post(1), post(2))
        val payload = CachedHomePayload(
            updatedAtMs = 1_000L,
            sections = listOf(
                CachedHomeSection(key = "recent", title = "Recently added", type = null, sort = null, items = items),
            ),
        )
        val restored = restoreHomeSections(payload)
        val seeded = restoreSeedSections(payload)
        items += post(3)
        assertEquals(listOf(1, 2), restored.single().items.map { it.id })
        assertEquals(listOf(1, 2), seeded.single().items.map { it.id })
    }
}
