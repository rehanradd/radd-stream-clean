package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3714 flaws: PiP portrait crop / expand, subtitle seat, audio highlight. */
class B3714PlayerTest {

    @Test
    fun `pip aspect defaults to 16x9 until video size known`() {
        assertEquals(16f / 9f, PlayerAuditPolicy.pipAspectOrDefault(null), 0.001f)
        assertEquals(16f / 9f, PlayerAuditPolicy.pipAspectOrDefault(0f), 0.001f)
        assertEquals(16f / 9f, PlayerAuditPolicy.pipAspectOrDefault(Float.NaN), 0.001f)
        // A known ratio is never second-guessed, portrait included.
        assertEquals(9f / 16f, PlayerAuditPolicy.pipAspectOrDefault(9f / 16f), 0.001f)
        assertEquals(2.39f, PlayerAuditPolicy.pipAspectOrDefault(2.39f), 0.001f)
    }

    @Test
    fun `pip exit layout bounds are fullscreen, pip window bounds are not`() {
        // Exit over portrait Chrome: landscape destination bounds against
        // portrait display metrics still count as fullscreen.
        assertTrue(PlayerAuditPolicy.pipBoundsAreFullscreen(2400f, 1080f, 1080, 2400))
        // Portrait fullscreen player.
        assertTrue(PlayerAuditPolicy.pipBoundsAreFullscreen(1080f, 2400f, 1080, 2400))
        // The PiP window itself must never become the source hint.
        assertFalse(PlayerAuditPolicy.pipBoundsAreFullscreen(500f, 281f, 1080, 2400))
        assertFalse(PlayerAuditPolicy.pipBoundsAreFullscreen(0f, 0f, 1080, 2400))
        assertFalse(PlayerAuditPolicy.pipBoundsAreFullscreen(2400f, 1080f, 0, 0))
    }

    @Test
    fun `subtitle seat clears bottom chrome while it is up`() {
        // Chrome up: 112dp clearance in a 360dp landscape pane.
        // 3745 offset above 112 clearance (slider max was dead before).
        assertEquals(121.92f, PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.08f, 0f, 112f), 0.01f)
        assertEquals(
            121.92f / 360f,
            PlayerAuditPolicy.nativeSubtitleBottomFraction(0.08f, 360f, 112f),
            0.001f,
        )
        assertEquals(83.52f, PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.08f, 0f, 72f), 0.01f)
        assertEquals(161.6f, PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.4f, 0f, 112f), 0.01f)
    }

    @Test
    fun `entering pip clears every sheet flag`() {
        val state = PlayerUiState(
            moreSheetVisible = true, qualitySheetVisible = true,
            subtitleSheetVisible = true, queueSheetVisible = true,
        )
        assertTrue(state.anySheetVisible)
        val cleared = state.withAllSheetsHidden()
        assertFalse(cleared.anySheetVisible)
        assertFalse(cleared.moreSheetVisible)
        assertFalse(cleared.qualitySheetVisible)
    }
}
