package com.raddstream.app.ui.screens

import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.PrintInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Independent bug hunt 13c01e7 P1 3/5/6/8/9 pure policies. */
class PlayerP1Hunt20261230Test {

    @Test
    fun `kids lock gates auto pip and pip toggle`() {
        assertTrue(PlayerAuditPolicy.pipAutoEnterEnabled(true, true, false, false, locked = false))
        assertFalse(PlayerAuditPolicy.pipAutoEnterEnabled(true, true, false, false, locked = true))
        assertTrue(PlayerAuditPolicy.pipToggleAllowed(locked = false))
        assertFalse(PlayerAuditPolicy.pipToggleAllowed(locked = true))
    }

    @Test
    fun `orientation writer gated in pip and expand window suppressed`() {
        assertTrue(PlayerAuditPolicy.pipOrientationWriteAllowed(false, false))
        assertFalse(PlayerAuditPolicy.pipOrientationWriteAllowed(true, false))
        assertFalse(PlayerAuditPolicy.pipOrientationWriteAllowed(false, true))
        assertFalse(PlayerAuditPolicy.pipExpandConfigWriteSuppressed(10_000L, 0L))
        assertTrue(PlayerAuditPolicy.pipExpandConfigWriteSuppressed(10_500L, 10_000L))
        assertFalse(PlayerAuditPolicy.pipExpandConfigWriteSuppressed(12_000L, 10_000L))
    }

    @Test
    fun `sheet close rebinds only when no frame to tear`() {
        // Healthy: rendered frame, valid surface -> layout only.
        assertEquals(
            SheetCloseSurfaceAction.LAYOUT_ONLY,
            sheetCloseSurfaceAction(true, false, true, true, surfaceValid = true, firstFrameRendered = true),
        )
        // Black hole: invalid surface or no first frame -> rebind.
        assertEquals(
            SheetCloseSurfaceAction.REBIND,
            sheetCloseSurfaceAction(true, false, true, true, surfaceValid = false, firstFrameRendered = true),
        )
        assertEquals(
            SheetCloseSurfaceAction.REBIND,
            sheetCloseSurfaceAction(true, false, true, true, surfaceValid = true, firstFrameRendered = false),
        )
        // Paused / still covered / not a close edge -> untouched.
        assertEquals(
            SheetCloseSurfaceAction.NONE,
            sheetCloseSurfaceAction(true, false, false, true, surfaceValid = false, firstFrameRendered = false),
        )
        assertEquals(
            SheetCloseSurfaceAction.NONE,
            sheetCloseSurfaceAction(true, true, true, true, surfaceValid = false, firstFrameRendered = false),
        )
        assertEquals(
            SheetCloseSurfaceAction.NONE,
            sheetCloseSurfaceAction(false, false, true, true, surfaceValid = false, firstFrameRendered = false),
        )
    }

    @Test
    fun `keep content only same title until first frame`() {
        // New title: drop previous frame, await first frame.
        assertEquals(false to true, keepContentForTitle(true, false, false))
        // Still loading new title: keep dropping.
        assertEquals(false to true, keepContentForTitle(false, false, true))
        // First frame lands: same-title resets keep again.
        assertEquals(true to false, keepContentForTitle(false, true, true))
        // Quality switch same title, frame not yet re-rendered: keep.
        assertEquals(true to false, keepContentForTitle(false, false, false))
    }

    private fun stateWith(playback: PlaybackInfo) = PlayerUiState(
        activeRendition = PlaybackRendition(
            print = PrintInfo(resolution = "1080p"),
            playback = playback,
        ),
    )

    @Test
    fun `external gate unifies stream handle play url and headers`() {
        assertTrue(
            canOpenExternalPlayer(
                stateWith(PlaybackInfo(streamId = "h1", playUrl = "https://example.test/s?id=h1")),
            ),
        )
        // streamId without playUrl was the silent no-op.
        assertFalse(canOpenExternalPlayer(stateWith(PlaybackInfo(streamId = "h1"))))
        assertFalse(canOpenExternalPlayer(stateWith(PlaybackInfo(streamId = "h1", playUrl = "  "))))
        // Header/cookie host cannot play in another app.
        assertFalse(
            canOpenExternalPlayer(
                stateWith(
                    PlaybackInfo(
                        streamId = "h1",
                        playUrl = "https://example.test/s?id=h1",
                        httpHeaders = mapOf("Cookie" to "x=y"),
                    ),
                ),
            ),
        )
        // Local file and non-http stay refused.
        assertFalse(
            canOpenExternalPlayer(
                stateWith(PlaybackInfo(streamId = "local", playUrl = "file:///tmp/a.mp4")),
            ),
        )
        assertFalse(canOpenExternalPlayer(PlayerUiState()))
    }
}
