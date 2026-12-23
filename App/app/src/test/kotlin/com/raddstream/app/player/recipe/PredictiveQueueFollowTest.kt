package com.raddstream.app.player.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Follow-up queue: visible first, neighbours next, hard data budget. */
class PredictiveQueueFollowTest {

    @Test
    fun visibleThenNeighboursOrder() {
        // Visible 10,11,12; then +1/-1, +2/-2 neighbours.
        assertEquals(
            listOf(10, 11, 12, 13, 9, 14, 8),
            visibleNeighbourOrder(
                total = 30, firstVisible = 10, visibleCount = 3,
                neighbourRadius = 2, cap = 7,
            ),
        )
        // At the top there is no negative neighbour; cap is hard.
        assertEquals(
            listOf(0, 1, 2, 3),
            visibleNeighbourOrder(30, 0, 2, neighbourRadius = 3, cap = 4),
        )
        assertTrue(visibleNeighbourOrder(0, 0, 3, 2, 7).isEmpty())
        assertTrue(visibleNeighbourOrder(30, 0, 3, 2, cap = 0).isEmpty())
    }

    @Test
    fun queuePlanBudgetsWifiMobileSaver() {
        val wifi = prewarmQueuePlan(
            onWifi = true, metered = false, dataSaver = false,
            level = PrewarmLevel.DETAIL_AND_MINT,
        )
        assertEquals(12, wifi.mintTitles)
        assertEquals(3, wifi.concurrency)
        assertEquals(768L * 1024, wifi.probeBudgetBytes)
        assertEquals(2L * 1024 * 1024, wifi.seedBudgetBytes)

        val mobile = prewarmQueuePlan(
            onWifi = false, metered = true, dataSaver = false,
            level = PrewarmLevel.DETAIL_AND_MINT,
        )
        assertEquals(6, mobile.mintTitles)
        assertEquals(2, mobile.concurrency)
        assertEquals(384L * 1024, mobile.probeBudgetBytes)
        assertEquals(512L * 1024, mobile.seedBudgetBytes)

        val saver = prewarmQueuePlan(
            onWifi = false, metered = true, dataSaver = true,
            level = PrewarmLevel.DETAIL_AND_MINT,
        )
        assertEquals(2, saver.mintTitles)
        assertEquals(2, saver.concurrency)
        assertEquals(128L * 1024, saver.probeBudgetBytes)
        assertEquals(256L * 1024, saver.seedBudgetBytes)

        val detailOnly = prewarmQueuePlan(
            onWifi = true, metered = false, dataSaver = false,
            level = PrewarmLevel.DETAIL_ONLY,
        )
        assertEquals(0, detailOnly.mintTitles)
        assertEquals(0L, detailOnly.probeBudgetBytes)
    }

    @Test
    fun queueAdmitNeverPastProbeBudget() {
        val saver = prewarmQueuePlan(false, true, true, PrewarmLevel.DETAIL_AND_MINT)
        // 48 KiB estimated probe cost per title: 128 KiB admits 2.
        assertEquals(2, prewarmQueueAdmitCount(saver, requestedMintTitles = 6))
        val wifi = prewarmQueuePlan(true, false, false, PrewarmLevel.DETAIL_AND_MINT)
        assertEquals(12, prewarmQueueAdmitCount(wifi, requestedMintTitles = 24))
        assertEquals(0, prewarmQueueAdmitCount(wifi, requestedMintTitles = 0))
    }
}
