package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Build 5059 sections 3+4(start jump) pins (28 Dec 2026):
 * clock frozen until this load's frame, no-frame-advancing
 * watchdog with debug row + retry wave, fullscreen always
 * transfers, guard identity reset + pre-frame-only guard seek.
 * Landscape seat sizing is another lane and is not pinned here.
 */
class Build5059ClockGuardTest {
    private fun source(path: String): String =
        listOf(File(path), File("app/$path"), File("../$path"))
            .firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path")

    @Test
    fun iconLoadingUntilFramePauseOnlyRenderedMoving() {
        assertEquals(
            HorizontalCentreIcon.LOADING,
            horizontalCentreIcon(true, true, false, false, false, false),
        )
        assertEquals(
            HorizontalCentreIcon.PAUSE,
            horizontalCentreIcon(true, true, true, false, false, false),
        )
        assertEquals(
            HorizontalCentreIcon.LOADING,
            horizontalCentreIcon(true, true, true, true, false, false),
        )
    }

    @Test
    fun wiringPinsClockWatchdogFullscreenGuard() {
        val vm = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        val detail = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        val service = source(
            "src/main/kotlin/com/raddstream/app/player/PlaybackService.kt",
        )
        val uiState = source(
            "src/main/kotlin/com/raddstream/app/player/PlayerUiState.kt",
        )
        // Display gate: firstFrameRendered only, no timing bypass.
        assertFalse(uiState.contains("firstFrameRendered || lastFirstFrameMs"))
        // Ticker freezes published clock at own start pre-frame.
        assertTrue(vm.contains("val displayClockMs = tickerClockMs("))
        assertTrue(vm.contains("positionMs = chromeClockMs(displayClockMs)"))
        assertTrue(vm.contains("bufferedMs = tickerClockMs("))
        // Watchdog: debug row + retry wave, capped then give-up.
        assertTrue(vm.contains("summary = \"no-frame-advancing\""))
        assertTrue(vm.contains("retryCurrentCandidates(autoWave = true)"))
        assertTrue(vm.contains("noFrameWatchdogFires <= 2"))
        // Every load incl. quality switch starts frameless.
        assertTrue(vm.contains("EVERY load, quality switch included"))
        // Guard identity reset + pre-frame-only enforcement.
        assertTrue(vm.contains("identityChanged = identityChanged"))
        assertTrue(vm.contains("guardAfterFirstFrame("))
        assertTrue(service.contains("firstFrameRendered = firstFrameSeen"))
        // Fullscreen: centre double-tap transfers (loading door open);
        // side double-tap seeks with ripple (30 Dec 2026).
        assertTrue(detail.contains("zone == com.raddstream.app.player.ScreenZone.CENTER || !firstFrameRendered"))
        assertTrue(detail.contains("inlineRipple = com.raddstream.app.player.RippleState("))
        assertTrue(
            detail.contains(
                "fullscreenEnabled = onPlayPrimary != null && heroPlayEnabled,",
            ),
        )
        assertFalse(
            detail.contains(
                "onDoubleTap = { if (firstFrameRendered",
            ),
        )
    }
}
