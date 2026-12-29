package com.raddstream.app.data.downloads

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Downloads/seed yield while buffering (30 Dec 2026): bounded per
 * episode, new claims refused, held claims never refused, wake on
 * clear and once at cap expiry.
 */
class PlaybackYieldTest {

    @After
    fun tearDown() {
        PlaybackBufferingGate.reset()
        SharedDownloadGate.releaseAll("yield-test", reason = "test-clear")
        SharedDownloadGate.setWake("yield-test") {}
    }

    @Test
    fun `yield only while buffering inside the episode cap`() {
        assertFalse(PlaybackYieldPolicy.shouldYield(false, 1_000L, 2_000L))
        assertFalse(PlaybackYieldPolicy.shouldYield(true, null, 2_000L))
        assertTrue(PlaybackYieldPolicy.shouldYield(true, 1_000L, 2_000L))
        assertTrue(
            PlaybackYieldPolicy.shouldYield(
                true, 1_000L, 1_000L + PlaybackYieldPolicy.MAX_YIELD_MS - 1L,
            ),
        )
        // Cap spent: a dead host must not starve downloads forever.
        assertFalse(
            PlaybackYieldPolicy.shouldYield(
                true, 1_000L, 1_000L + PlaybackYieldPolicy.MAX_YIELD_MS,
            ),
        )
        assertEquals(
            PlaybackYieldPolicy.MAX_YIELD_MS - 5_000L,
            PlaybackYieldPolicy.yieldRemainingMs(true, 1_000L, 6_000L),
        )
        assertEquals(0L, PlaybackYieldPolicy.yieldRemainingMs(false, 1_000L, 6_000L))
    }

    @Test
    fun `repeated buffering reports never restart the cap clock`() {
        PlaybackBufferingGate.setBuffering(true, nowMs = 10_000L)
        PlaybackBufferingGate.setBuffering(true, nowMs = 20_000L)
        assertTrue(PlaybackBufferingGate.isYielding(nowMs = 24_999L))
        assertFalse(
            PlaybackBufferingGate.isYielding(
                nowMs = 10_000L + PlaybackYieldPolicy.MAX_YIELD_MS,
            ),
        )
        // Still buffering past the cap: one wake, exactly once.
        assertTrue(
            PlaybackBufferingGate.consumeCapExpiryWake(
                nowMs = 10_000L + PlaybackYieldPolicy.MAX_YIELD_MS,
            ),
        )
        assertFalse(
            PlaybackBufferingGate.consumeCapExpiryWake(
                nowMs = 10_000L + PlaybackYieldPolicy.MAX_YIELD_MS + 1_000L,
            ),
        )
    }

    @Test
    fun `new claims refuse while yielding, held claims keep theirs, clear wakes`() {
        var wakes = 0
        SharedDownloadGate.setWake("yield-test") { wakes++ }
        val held = SharedDownloadGate.tryClaimToken("yield-test", "held", 2)
        assertNotNull(held)

        PlaybackBufferingGate.setBuffering(true)
        assertTrue(PlaybackBufferingGate.isYielding())
        // Held claim re-asks: same token, never refused.
        assertEquals(
            held,
            SharedDownloadGate.tryClaimToken("yield-test", "held", 2),
        )
        // New title cannot start into the stall.
        assertNull(SharedDownloadGate.tryClaimToken("yield-test", "new", 2))

        PlaybackBufferingGate.setBuffering(false)
        assertFalse(PlaybackBufferingGate.isYielding())
        assertTrue(wakes >= 1)
        assertNotNull(SharedDownloadGate.tryClaimToken("yield-test", "new", 2))
    }

    @Test
    fun `a fresh episode after clear yields afresh`() {
        PlaybackBufferingGate.setBuffering(true, nowMs = 0L)
        assertFalse(
            PlaybackBufferingGate.isYielding(
                nowMs = PlaybackYieldPolicy.MAX_YIELD_MS,
            ),
        )
        PlaybackBufferingGate.setBuffering(false, nowMs = 20_000L)
        PlaybackBufferingGate.setBuffering(true, nowMs = 30_000L)
        assertTrue(PlaybackBufferingGate.isYielding(nowMs = 31_000L))
    }
}
