package com.raddstream.app.player.recipe

import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PrewarmBatchTest {

    @Before
    fun clearShelf() {
        PrewarmBatchShelf.clear()
        CacheGeneration.current = null
        CacheGeneration.purging.set(false)
    }

    private fun entry(unitId: Long, expiresAtMs: Long) =
        PrewarmBatchShelf.Entry(
            unitId = unitId,
            recipes = listOf(WireRecipe(recipeId = "r_$unitId", rank = 1)),
            recommendedRecipeId = "r_$unitId",
            hasMoreRecipes = true,
            totalRecipes = 9,
            serverTimeSeconds = 1_798_000_000L,
            expiresAtMs = expiresAtMs,
        )

    @Test
    fun caps_wifiWideMobileSmallDataSaverSmaller() {
        assertEquals(24, prewarmBatchCaps(true, false, false).maxItems)
        assertEquals(384 * 1024, prewarmBatchCaps(true, false, false).maxBytes)
        assertEquals("wifi", prewarmBatchCaps(true, false, false).networkType)
        // Metered hotspot spends like mobile, never Wi-Fi-wide.
        assertEquals(12, prewarmBatchCaps(true, true, false).maxItems)
        assertEquals(160 * 1024, prewarmBatchCaps(false, true, false).maxBytes)
        assertEquals(6, prewarmBatchCaps(false, true, true).maxItems)
        assertEquals(80 * 1024, prewarmBatchCaps(false, false, true).maxBytes)
    }

    @Test
    fun asks_dedupeCapPriorityProbabilityDecay() {
        val caps = prewarmBatchCaps(false, true, true) // 6 titles
        val asks = prewarmBatchAsks(
            listOf(10L, 11L, 10L, 0L, -3L, 12L, 13L, 14L, 15L, 16L),
            caps,
        )
        assertEquals(listOf(10L, 11L, 12L, 13L, 14L, 15L), asks.map { it.titleId })
        assertTrue(asks.zipWithNext().all { (a, b) -> a.priority > b.priority })
        assertTrue(asks.zipWithNext().all { (a, b) -> a.probability > b.probability })
        assertTrue(asks.all { it.probability in 0.05..0.95 })
        assertEquals(0.95, asks.first().probability, 0.001)
    }

    @Test
    fun requestKey_sameRankedSetSameKey() {
        val caps = prewarmBatchCaps(true, false, false)
        val a = prewarmBatchRequestKey(
            prewarmBatchAsks(listOf(1L, 2L, 3L), caps), caps, "720p",
        )
        val b = prewarmBatchRequestKey(
            prewarmBatchAsks(listOf(1L, 2L, 3L), caps), caps, "720p",
        )
        val reordered = prewarmBatchRequestKey(
            prewarmBatchAsks(listOf(3L, 2L, 1L), caps), caps, "720p",
        )
        val otherBand = prewarmBatchRequestKey(
            prewarmBatchAsks(listOf(1L, 2L, 3L), caps), caps, "480p",
        )
        assertEquals(a, b)
        assertTrue(a != reordered)
        assertTrue(a != otherBand)
    }

    @Test
    fun shelf_freshServedExpiredEvicted() {
        PrewarmBatchShelf.put(4136L, entry(34531L, expiresAtMs = 10_000L), nowMs = 0L)
        assertNotNull(PrewarmBatchShelf.get(4136L, nowMs = 9_999L))
        assertNull(PrewarmBatchShelf.get(4136L, nowMs = 10_000L))
        assertEquals(0, PrewarmBatchShelf.entryCount())
    }

    @Test
    fun shelf_planCarriesUnitBandAndWaveTruth() {
        val plan = entry(34531L, expiresAtMs = 10_000L).toPlan("720p")
        assertEquals(34531L, plan.releaseId)
        assertEquals("720p", plan.band)
        assertEquals("r_34531", plan.recommendedRecipeId)
        assertEquals(true, plan.hasMoreRecipes)
        assertEquals(9, plan.totalRecipes)
        assertEquals(1, plan.recipes.size)
    }

    @Test
    fun shelf_304RefreshExtendsExpiry() {
        PrewarmBatchShelf.put(1L, entry(1L, expiresAtMs = 5_000L), nowMs = 0L)
        val refreshed = PrewarmBatchShelf.refresh(
            listOf(1L, 999L), nowMs = 4_000L, ttlMs = 120_000L,
        )
        assertEquals(1, refreshed)
        assertNotNull(PrewarmBatchShelf.get(1L, nowMs = 100_000L))
        assertNull(PrewarmBatchShelf.get(1L, nowMs = 124_000L))
    }

    @Test
    fun shelf_etagExpiresAnd404Backoff() {
        PrewarmBatchShelf.putEtag("k", "\"abc\"", nowMs = 0L, ttlMs = 120_000L)
        assertEquals("\"abc\"", PrewarmBatchShelf.etagFor("k", nowMs = 1_000L))
        assertNull(PrewarmBatchShelf.etagFor("k", nowMs = 120_000L))
        assertFalse(PrewarmBatchShelf.unavailable(nowMs = 0L))
        PrewarmBatchShelf.markUnavailable(nowMs = 0L)
        assertTrue(PrewarmBatchShelf.unavailable(nowMs = 60_000L))
        assertFalse(
            PrewarmBatchShelf.unavailable(
                nowMs = PREWARM_BATCH_404_BACKOFF_MS,
            ),
        )
    }

    @Test
    fun ttl_clampedToServerWindow() {
        assertEquals(120_000L, prewarmBatchTtlMs(120L))
        assertEquals(120_000L, prewarmBatchTtlMs(null))
        assertEquals(120_000L, prewarmBatchTtlMs(86_400L))
        assertEquals(10_000L, prewarmBatchTtlMs(1L))
    }

    @Test
    fun shelf_oldGenerationEntryEvictedAndEtagDropped() {
        CacheGeneration.current = "gen-a"
        PrewarmBatchShelf.put(1L, entry(11L, expiresAtMs = 100_000L), nowMs = 0L)
        PrewarmBatchShelf.putEtag("k", "\"e1\"", nowMs = 0L, ttlMs = 100_000L)
        assertNotNull(PrewarmBatchShelf.get(1L, nowMs = 1_000L))
        // Flip: logical invalidation before any physical purge.
        CacheGeneration.current = "gen-b"
        assertNull(PrewarmBatchShelf.get(1L, nowMs = 1_000L))
        assertEquals(0, PrewarmBatchShelf.entryCount())
        assertNull(PrewarmBatchShelf.etagFor("k", nowMs = 1_000L))
        // 304 refresh after clear extends nothing.
        assertEquals(0, PrewarmBatchShelf.refresh(listOf(1L), 1_000L, 120_000L))
        // A pre-flip batch landing now stores nothing, ETag included.
        PrewarmBatchShelf.put(2L,
            entry(22L, expiresAtMs = 100_000L).copy(generation = "gen-a"),
            nowMs = 1_000L)
        assertEquals(0, PrewarmBatchShelf.entryCount())
        PrewarmBatchShelf.putEtag("k2", "\"e2\"", 1_000L, 100_000L, "gen-a")
        assertNull(PrewarmBatchShelf.etagFor("k2", nowMs = 1_000L))
        CacheGeneration.current = null
    }

    @Test
    fun shelf_clearEmptiesEntriesAndEtags() {
        PrewarmBatchShelf.put(1L, entry(11L, expiresAtMs = 100_000L), nowMs = 0L)
        PrewarmBatchShelf.putEtag("k", "\"e1\"", nowMs = 0L, ttlMs = 100_000L)
        PrewarmBatchShelf.clear()
        assertEquals(0, PrewarmBatchShelf.entryCount())
        assertNull(PrewarmBatchShelf.etagFor("k", nowMs = 0L))
    }
}
