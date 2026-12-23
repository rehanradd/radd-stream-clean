package com.raddstream.app.player.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Giants instant lane (24 Dec 2026): the measurable pieces the
 * predictive policy did not yet pin — Media3 next-item preload
 * target, start-band cap, Search pass titles/concurrency/seed
 * budget, and exact-title ranking for search results.
 */
class GiantsPreloadPolicyTest {

    @Test
    fun `next item preload target is five seconds`() {
        assertEquals(5_000_000L, GiantsPreloadPolicy.PRELOAD_NEXT_DURATION_US)
    }

    @Test
    fun `start band cap is 720 premium or 720 free cap else 600`() {
        assertEquals(720, GiantsPreloadPolicy.START_BAND_CAP_HEIGHT)
        assertEquals(720, GiantsPreloadPolicy.startBandCapHeight(premium = true, freeCap = "480p"))
        assertEquals(720, GiantsPreloadPolicy.startBandCapHeight(premium = false, freeCap = "720p"))
        assertEquals(600, GiantsPreloadPolicy.startBandCapHeight(premium = false, freeCap = "480p"))
        assertEquals(600, GiantsPreloadPolicy.startBandCapHeight(premium = false, freeCap = null))
    }

    @Test
    fun `search pass wifi races twelve three parallel mobile six two parallel small seed`() {
        val wifi = GiantsPreloadPolicy.searchPassPlan(onWifi = true, level = PrewarmLevel.DETAIL_AND_MINT)
        assertEquals(12, wifi.titles)
        assertEquals(3, wifi.concurrency)
        assertEquals(2L * 1024 * 1024, wifi.seedBudgetBytes)

        val mobile = GiantsPreloadPolicy.searchPassPlan(onWifi = false, level = PrewarmLevel.DETAIL_AND_MINT)
        assertEquals(6, mobile.titles)
        assertEquals(2, mobile.concurrency)
        assertEquals(256L * 1024, mobile.seedBudgetBytes)
        assertTrue(mobile.seedBudgetBytes < wifi.seedBudgetBytes)
    }

    @Test
    fun `detail only pass is four titles two parallel tiny seed and none is zero`() {
        val detail = GiantsPreloadPolicy.searchPassPlan(onWifi = false, level = PrewarmLevel.DETAIL_ONLY)
        assertEquals(4, detail.titles)
        assertEquals(2, detail.concurrency)
        assertEquals(4L * GiantsPreloadPolicy.DETAIL_SEED_BYTES_PER_TITLE, detail.seedBudgetBytes)
        assertTrue(GiantsPreloadPolicy.DETAIL_SEED_BYTES_PER_TITLE <= 64L * 1024)

        val none = GiantsPreloadPolicy.searchPassPlan(onWifi = true, level = PrewarmLevel.NONE)
        assertEquals(0, none.titles)
        assertEquals(0, none.concurrency)
        assertEquals(0L, none.seedBudgetBytes)
    }

    @Test
    fun `exact title match is trimmed case insensitive and blank never matches`() {
        assertTrue(GiantsPreloadPolicy.exactTitleMatch(" animal ", "Animal"))
        assertTrue(GiantsPreloadPolicy.exactTitleMatch("Animal", "Animal (2023)", "animal"))
        assertFalse(GiantsPreloadPolicy.exactTitleMatch("Animal", "Animal Kingdom"))
        assertFalse(GiantsPreloadPolicy.exactTitleMatch("", "Animal"))
        assertFalse(GiantsPreloadPolicy.exactTitleMatch("  ", ""))
    }

    @Test
    fun `exact search match outranks higher placed non exact and popularity breaks near ties`() {
        val ranked = rankPrewarmCandidates(
            listOf(
                PrewarmCandidate(
                    key = "top", surface = PrewarmSurface.SEARCH,
                    rowIndex = 0, colIndex = 0, posterSizeClass = 2,
                ),
                PrewarmCandidate(
                    key = "exact", surface = PrewarmSurface.SEARCH,
                    rowIndex = 2, colIndex = 0, posterSizeClass = 1,
                    exactMatch = true,
                ),
            ),
            cap = 2,
        )
        assertEquals(listOf("exact", "top"), ranked.map { it.key })

        val popular = rankPrewarmCandidates(
            listOf(
                PrewarmCandidate(
                    key = "quiet", surface = PrewarmSurface.SEARCH,
                    rowIndex = 1, colIndex = 0, popularity = 0,
                ),
                PrewarmCandidate(
                    key = "popular", surface = PrewarmSurface.SEARCH,
                    rowIndex = 1, colIndex = 1, popularity = 1_000,
                ),
            ),
            cap = 2,
        )
        assertEquals("popular", popular.first().key)
    }

    @Test
    fun `cancel keys are previous planned minus still visible`() {
        assertEquals(
            setOf("b", "c"),
            prewarmCancelKeys(
                activeKeys = listOf("a", "b", "c"),
                visibleKeys = listOf("a"),
            ),
        )
    }
}
