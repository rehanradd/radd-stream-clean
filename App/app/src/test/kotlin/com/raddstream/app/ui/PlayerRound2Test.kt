package com.raddstream.app.ui

import androidx.compose.ui.geometry.Offset
import com.raddstream.app.player.clampVideoPan
import com.raddstream.app.player.isStuckBuffering
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 2 (player fixes) — the pure rules behind the re-rate gaps, each
 * provable on a JVM without a frame: the two-tone chapter markers, the
 * X-Ray context line, the stuck-rebuffer threshold, and the zoom-pan
 * clamp. The renders themselves are Paparazzi goldens
 * (playerBottomChapters, playerCenterStuckBuffer, playerBottomPaused).
 */
class PlayerRound2Test {

    // ── Gap 5: the stuck-rebuffer threshold ───────────────────────────

    @Test
    fun `a stall under five seconds is not stuck`() {
        assertFalse(isStuckBuffering(0L))
        assertFalse(isStuckBuffering(4_999L))
    }

    @Test
    fun `a stall at five seconds is stuck`() {
        assertTrue(isStuckBuffering(5_000L))
        assertTrue(isStuckBuffering(30_000L))
    }

    // ── Gap 7: the zoom-pan clamp ─────────────────────────────────────

    @Test
    fun `a pan inside the limit passes through`() {
        val pan = clampVideoPan(Offset(0.1f, -0.1f))
        assertEquals(0.1f, pan.x, 0.001f)
        assertEquals(-0.1f, pan.y, 0.001f)
    }

    @Test
    fun `a pan past the limit clamps per axis`() {
        val pan = clampVideoPan(Offset(0.5f, -1f))
        assertEquals(0.25f, pan.x, 0.001f)
        assertEquals(-0.25f, pan.y, 0.001f)
    }

    @Test
    fun `no pan stays no pan`() {
        val pan = clampVideoPan(Offset.Zero)
        assertEquals(0f, pan.x, 0.001f)
        assertEquals(0f, pan.y, 0.001f)
    }
}
