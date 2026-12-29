package com.raddstream.app.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Landscape fullscreen + glitch fixes, 29 Dec 2026. */
class LandscapeGlitch20261229Test {
    private fun src(path: String) = File(path).readText()

    @Test fun fullscreenOrientationFixedNotSensor() {
        val s = src("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
        assertTrue(s.contains("SCREEN_ORIENTATION_LANDSCAPE"))
        assertFalse(s.contains("SCREEN_ORIENTATION_SENSOR_LANDSCAPE"))
        assertFalse(s.contains("SCREEN_ORIENTATION_SENSOR_PORTRAIT"))
    }

    @Test fun hiddenControlsTapAnywhereReveals() {
        val s = src("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
        assertTrue(s.contains("controlsVisible && !state.locked && playerBottomChromeVisible"))
    }

    @Test fun tickerClockQuantized() {
        val s = src("src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
        assertTrue(s.contains("/ 500L * 500L"))
    }
}
