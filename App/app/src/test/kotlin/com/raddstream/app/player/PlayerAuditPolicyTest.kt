package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerAuditPolicyTest {
    @Test fun `end resume guard boundary`() {
        assertEquals(89_999L, PlayerAuditPolicy.resumablePositionMs(89_999L, 100_000L))
        assertNull(PlayerAuditPolicy.resumablePositionMs(90_000L, 100_000L))
        assertNull(PlayerAuditPolicy.resumablePositionMs(100_000L, 100_000L))
        assertTrue(PlayerAuditPolicy.isFinishedForResume(95_000L, 100_000L))
        assertFalse(PlayerAuditPolicy.isFinishedForResume(95_000L, 0L))
    }

    @Test fun `manual category persists nearest lower then higher`() {
        // 3892 owner scenarios: same category any height/host,
        // missing -> nearest lower, none lower -> nearest higher.
        assertEquals("540p", PlayerAuditPolicy.manualBandCarry("480p", listOf("540p", "720p", "1080p")))
        assertEquals("692p", PlayerAuditPolicy.manualBandCarry("720p", listOf("480p", "692p", "1080p")))
        assertEquals("1040p", PlayerAuditPolicy.manualBandCarry("1080p", listOf("720p", "1040p")))
        assertEquals("480p", PlayerAuditPolicy.manualBandCarry("720p", listOf("480p", "1080p")))
        assertEquals("1080p", PlayerAuditPolicy.manualBandCarry("720p", listOf("1080p", "4k")))
        assertEquals("720p", PlayerAuditPolicy.manualBandCarry("480p", listOf("720p", "1080p")))
        assertNull(PlayerAuditPolicy.manualBandCarry(null, listOf("720p")))
        assertEquals("1080p", PlayerAuditPolicy.manualBandCarry("4k", listOf("720p", "1080p")))
        // Original preference re-applied: returns when available.
        assertEquals("480p", PlayerAuditPolicy.manualBandCarry("480p", listOf("480p", "720p")))
    }

    @Test fun `next for series unless successor known absent`() {
        // Lane C2: unknown (still loading) stays tappable; only
        // known-false hides Next.
        assertTrue(PlayerAuditPolicy.canOfferNext(true, true))
        assertFalse(PlayerAuditPolicy.canOfferNext(true, false))
        assertTrue(PlayerAuditPolicy.canOfferNext(true, null))
        assertFalse(PlayerAuditPolicy.canOfferNext(false, true))
        assertFalse(PlayerAuditPolicy.canOfferNext(false, null))
    }

    @Test fun `live and locked cannot seek`() {
        assertTrue(PlayerAuditPolicy.canSeek(false, false, false))
        assertFalse(PlayerAuditPolicy.canSeek(true, false, false))
        assertFalse(PlayerAuditPolicy.canSeek(false, true, false))
        assertFalse(PlayerAuditPolicy.canSeek(false, false, true))
    }

    @Test fun `playing time budget ignores paused slices`() {
        val budget = PlayingTimeBudget(1_000L)
        assertFalse(budget.tick(10_000L, playWhenReady = false))
        assertEquals(1_000L, budget.remainingMs)
        assertFalse(budget.tick(999L, playWhenReady = true))
        assertTrue(budget.tick(1L, playWhenReady = true))
    }

    @Test fun episodeGapSkipsMissingWithLabel() {
        assertEquals(listOf(6,7,8,9,10), PlayerAuditPolicy.nextProbeEpisodes(5))
        assertEquals("E6 unavailable — playing E7", PlayerAuditPolicy.skippedEpisodeLabel(5,7))
        assertEquals(null, PlayerAuditPolicy.skippedEpisodeLabel(5,6))
        assertEquals(listOf(6,5,4,3,2), PlayerAuditPolicy.prevProbeEpisodes(7))
        assertTrue(PlayerAuditPolicy.deadProofStale(0L, 1000L))
        assertFalse(PlayerAuditPolicy.deadProofStale(1000L, 2000L))
        assertTrue(PlayerAuditPolicy.shouldRequestMoreRecipes(0, true))
        assertFalse(PlayerAuditPolicy.shouldRequestMoreRecipes(3, true))
        assertFalse(PlayerAuditPolicy.shouldRequestMoreRecipes(0, false))
        assertEquals((1..20).toList(), PlayerAuditPolicy.prewarmIds((1..30).toList()+listOf(1,2)))
    }
}
