package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3718 Limrun flaws: PiP, CC sheet, quality labels, stall card, local start. */
class B3718PlayerTest {

    @Test
    fun `pip aspect is clamped to the system valid range`() {
        assertEquals(2.39f, PlayerAuditPolicy.pipAspectOrDefault(4f), 0.001f)
        assertEquals(0.42f, PlayerAuditPolicy.pipAspectOrDefault(0.25f), 0.001f)
        assertEquals(16f / 9f, PlayerAuditPolicy.pipAspectOrDefault(null), 0.001f)
        assertEquals(4f / 3f, PlayerAuditPolicy.pipAspectOrDefault(4f / 3f), 0.001f)
    }

    @Test
    fun `auto pip arms only for playing vod outside pip`() {
        assertTrue(PlayerAuditPolicy.pipAutoEnterEnabled(true, true, false, false))
        assertFalse(PlayerAuditPolicy.pipAutoEnterEnabled(false, true, false, false))
        assertFalse(PlayerAuditPolicy.pipAutoEnterEnabled(true, false, false, false))
        assertFalse(PlayerAuditPolicy.pipAutoEnterEnabled(true, true, true, false))
        assertFalse(PlayerAuditPolicy.pipAutoEnterEnabled(true, true, false, true))
    }

    @Test
    fun `a title is never a quality label`() {
        // The b3718 sheet read "Auto · ONE PIECE" / "ONE PIECE": the
        // print label (the title) had been used as the band.
        assertNull(PlayerAuditPolicy.qualityBandLabel("One Piece"))
        assertNull(PlayerAuditPolicy.qualityBandLabel("unknown"))
        assertNull(PlayerAuditPolicy.qualityBandLabel(""))
        assertNull(PlayerAuditPolicy.qualityBandLabel(null))
        assertEquals("720P", PlayerAuditPolicy.qualityBandLabel("720p"))
        assertEquals("1080P", PlayerAuditPolicy.qualityBandLabel(" 1080P "))
        assertEquals("4K", PlayerAuditPolicy.qualityBandLabel("4k"))
        assertEquals("DOWNLOADED", PlayerAuditPolicy.qualityBandLabel("downloaded"))
        // State-level: title band reads plain Auto, manual title band reads nothing.
        assertEquals(
            "Auto",
            PlayerUiState(qualityAuto = true, qualityBand = "One Piece").qualityChoiceLabel,
        )
        assertEquals(
            "Auto",
            PlayerUiState(qualityAuto = true, qualityBand = "One Piece").qualityLabel,
        )
        assertNull(
            PlayerUiState(qualityAuto = false, qualityBand = "One Piece").qualityChoiceLabel,
        )
        assertEquals(
            "Auto · 720P",
            PlayerUiState(qualityAuto = true, qualityBand = "720p").qualityChoiceLabel,
        )
    }

    @Test
    fun `local rung names resolution or an honest word, never the title`() {
        assertEquals("720p", PlayerAuditPolicy.localQualityBand("720p", isLocal = true))
        assertEquals("downloaded", PlayerAuditPolicy.localQualityBand(null, isLocal = true))
        assertEquals("downloaded", PlayerAuditPolicy.localQualityBand("unknown", isLocal = true))
        assertEquals(
            "current version",
            PlayerAuditPolicy.localQualityBand(null, isLocal = false),
        )
    }

    @Test
    fun `keep waiting always recovers, never indefinite buffering`() {
        // Owner lock: Keep waiting retries same copy; Next print is explicit only.
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.NO_CANDIDATE_LEFT, true),
        )
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.NO_CANDIDATE_LEFT, false),
        )
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.STALLED, false),
        )
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.EXPIRED_LINK, false),
        )
        // Gate/rate/download-only reload too: REARM_CLOCK loaded
        // nothing and looped buffering -> deadline card forever.
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.RATE_LIMITED, false),
        )
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.GATE_REFUSED, false),
        )
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.DOWNLOAD_ONLY, false),
        )
        assertEquals(
            PlayerAuditPolicy.KeepWaitingAction.RETRY,
            PlayerAuditPolicy.keepWaitingAction(HandoffWhy.GATE_REFUSED, true),
        )
    }

    @Test
    fun `stall watchdog words are plain and short on the card`() {
        assertEquals(
            "This version didn't start. Try another quality.",
            humanizeErrorSummary("rung stalled after 6 s with no first frame"),
        )
        assertEquals(
            "This version didn't start. Try another quality.",
            humanizeErrorSummary("start timed out after 50 s with no first frame"),
        )
        assertEquals(
            "No version would play. Try another quality.",
            humanizeErrorSummary("Reached max_ranks=3 without stable playback"),
        )
    }

    @Test
    fun `local start never waits seconds on a network resume lookup`() {
        assertTrue(PlayerAuditPolicy.LOCAL_SEED_TIMEOUT_MS in 1..1_500L)
    }
}
