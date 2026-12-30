package com.raddstream.app.player

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * App foreground truth for the voice-without-video freeze gate:
 * started-activity count written by RaddStreamApplication's
 * lifecycle callbacks. Started includes picture-in-picture
 * (paused, not stopped, surface on screen) and excludes
 * background/screen-off (stopped), so background listening is
 * never read as a frozen frame.
 */
class AppForegroundStateTest {

    // Drain through the real writer: stops floor at zero, so
    // stopping until background restores process-start truth
    // without a test-only shim in production code.
    private fun drainToBackground() {
        while (AppForegroundState.foreground.value) {
            AppForegroundState.onActivityStopped()
        }
    }

    @Before
    fun setUp() = drainToBackground()

    @After
    fun tearDown() = drainToBackground()

    @Test
    fun `no started activity is background`() {
        assertFalse(AppForegroundState.foreground.value)
    }

    @Test
    fun `started is foreground and stopped is background again`() {
        AppForegroundState.onActivityStarted()
        assertTrue(AppForegroundState.foreground.value)
        AppForegroundState.onActivityStopped()
        assertFalse(AppForegroundState.foreground.value)
    }

    @Test
    fun `picture in picture stays foreground because it never stops`() {
        // Entering PiP pauses the activity; it does not stop it,
        // so no onActivityStopped arrives and the surface on
        // screen keeps counting as foreground.
        AppForegroundState.onActivityStarted()
        assertTrue(AppForegroundState.foreground.value)
    }

    @Test
    fun `one of two started activities stopping stays foreground`() {
        // Rotation / activity hand-over: the new activity starts
        // before the old one stops, so the count never reads
        // background mid-hand-over.
        AppForegroundState.onActivityStarted()
        AppForegroundState.onActivityStarted()
        AppForegroundState.onActivityStopped()
        assertTrue(AppForegroundState.foreground.value)
        AppForegroundState.onActivityStopped()
        assertFalse(AppForegroundState.foreground.value)
    }

    @Test
    fun `an unmatched stop never hides the next start`() {
        // A stop with no matching start floors at zero instead of
        // going negative, so one real start still reads foreground.
        AppForegroundState.onActivityStopped()
        assertFalse(AppForegroundState.foreground.value)
        AppForegroundState.onActivityStarted()
        assertTrue(AppForegroundState.foreground.value)
    }

    @Test
    fun `application lifecycle callbacks are the writer`() {
        // Source pin (same style as other lane tests): the
        // already-registered callbacks in RaddStreamApplication
        // feed the state on the started/stopped edges.
        val root = listOf(
            java.io.File("src/main/kotlin/com/raddstream/app/player"),
            java.io.File("App/app/src/main/kotlin/com/raddstream/app/player"),
        ).first { it.exists() }
        val app = java.io.File(root.parentFile, "RaddStreamApplication.kt")
            .readText()
        assertTrue(app.contains("AppForegroundState.onActivityStarted()"))
        assertTrue(app.contains("AppForegroundState.onActivityStopped()"))
    }
}
