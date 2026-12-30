package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pause/slider truth hunt (30 Dec 2026): a surface tap must never
 * pause/resume, and every slider/readout must name the value
 * actually applied — volume boost included, speed snap included,
 * seek preview included.
 */
class PlayerPauseSliderTruth20261230Test {

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("app/$path"), File("../$path"))
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path")
    }

    @Test
    fun horizontalSurfaceTapOnlyShowsOrHidesControls() {
        // Playing with chrome up: tap dismisses chrome, never pauses.
        assertEquals(
            HorizontalSurfaceTapAction.HIDE_CONTROLS,
            horizontalSurfaceTapAction(HorizontalCentreIcon.PAUSE, controlsVisible = true),
        )
        // Playing with chrome hidden: tap brings it back.
        assertEquals(
            HorizontalSurfaceTapAction.SHOW_CONTROLS,
            horizontalSurfaceTapAction(HorizontalCentreIcon.PAUSE, controlsVisible = false),
        )
        // Paused/loading: tap keeps controls up, never starts playback
        // and never cancels a loading start's play intent.
        assertEquals(
            HorizontalSurfaceTapAction.SHOW_CONTROLS,
            horizontalSurfaceTapAction(HorizontalCentreIcon.PLAY, controlsVisible = true),
        )
        assertEquals(
            HorizontalSurfaceTapAction.SHOW_CONTROLS,
            horizontalSurfaceTapAction(HorizontalCentreIcon.LOADING, controlsVisible = true),
        )
        assertEquals(
            HorizontalSurfaceTapAction.SHOW_CONTROLS,
            horizontalSurfaceTapAction(HorizontalCentreIcon.LOADING, controlsVisible = false),
        )
        // Wiring: the surface tap reads the pure action; the only
        // toggle left in the horizontal chrome is the centre seat.
        val chrome = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt")
        val horizontal = chrome.substringAfter("internal fun HorizontalPlayerControls(")
        assertTrue(horizontal.contains("horizontalSurfaceTapAction(centreIconNow, controlsVisibleNow)"))
        assertEquals(1, horizontal.split("onTogglePlayPause()").size - 1)
    }

    @Test
    fun volumeReadoutNamesAppliedTotalWithBoost() {
        // No boost: gesture level is the total, 200% ceiling included.
        assertEquals(1f, volumeHudValue(1f, 1f), 0.001f)
        assertEquals(2f, volumeHudValue(1f, 2f), 0.001f)
        assertEquals(0f, volumeHudValue(1f, 0f), 0.001f)
        // Settings boost multiplies: 150% boost at gesture 100%
        // plays at 150%, and the readout must say so.
        assertEquals(1.5f, volumeHudValue(1.5f, 1f), 0.001f)
        assertEquals(0.9f, volumeHudValue(1.5f, 0.6f), 0.001f)
        // Past the 200% cap the readout stops climbing with the
        // gesture — the sound no longer changes there.
        assertEquals(2f, volumeHudValue(1.5f, 1.5f), 0.001f)
        assertEquals(2f, volumeHudValue(2f, 2f), 0.001f)
        // A boost below baseline is honoured too.
        assertEquals(0.6f, volumeHudValue(0.6f, 1f), 0.001f)
    }

    @Test
    fun brightnessDragNeverJumpsUpToTheFloor() {
        // Screen already at 2%: a downward drag must not jump to 5%.
        assertEquals(0.02f, nextBrightness(0.02f, -0.01f), 0.001f)
        // A small upward drag from 2% moves by the drag, not to 5%.
        assertEquals(0.03f, nextBrightness(0.02f, 0.01f), 0.001f)
        // From above the floor, a full swipe down stops at 5%.
        assertEquals(0.05f, nextBrightness(0.5f, -1f), 0.001f)
        assertEquals(0.05f, nextBrightness(0.06f, -0.05f), 0.001f)
        // Ordinary travel and the top stop are unchanged.
        assertEquals(0.7f, nextBrightness(0.5f, 0.2f), 0.001f)
        assertEquals(1f, nextBrightness(0.9f, 0.5f), 0.001f)
        assertEquals(0.5f, nextBrightness(Float.NaN, 0f), 0.001f)
    }

    @Test
    fun seekbarLabelsFollowTheDragTarget() {
        // At rest the label is the playhead.
        assertEquals(60_000L, seekbarLabelPositionMs(60_000L, null, 600_000L))
        // Held thumb: label names the target, not the playhead.
        assertEquals(300_000L, seekbarLabelPositionMs(60_000L, 300_000L, 600_000L))
        // Target past the end clamps like the thumb.
        assertEquals(600_000L, seekbarLabelPositionMs(60_000L, 900_000L, 600_000L))
        // Unknown duration keeps the raw target (toast does the same).
        assertEquals(300_000L, seekbarLabelPositionMs(60_000L, 300_000L, 0L))
    }

    @Test
    fun seekbarThumbTravelsAtBoostSpeedWhileBoosting() {
        assertEquals(1f, effectiveSeekbarSpeed(1f, boosting = false), 0.001f)
        assertEquals(2f, effectiveSeekbarSpeed(1f, boosting = true), 0.001f)
        // Boost never slows a faster viewer.
        assertEquals(3f, effectiveSeekbarSpeed(3f, boosting = true), 0.001f)
        assertEquals(0.5f, effectiveSeekbarSpeed(0.5f, boosting = false), 0.001f)
        assertEquals(1f, effectiveSeekbarSpeed(Float.NaN, boosting = false), 0.001f)
    }

    @Test
    fun speedPresetCheckIsExactAtRestAndSnappedWhileDragging() {
        assertTrue(speedPresetSelected(1.5f, dragging = false, preset = 1.5f))
        // A restored non-preset speed checks nothing at rest.
        assertFalse(speedPresetSelected(1.25f, dragging = false, preset = 1f))
        assertFalse(speedPresetSelected(1.25f, dragging = false, preset = 1.5f))
        // While held, the grid checks the target release will apply.
        assertTrue(speedPresetSelected(2.9f, dragging = true, preset = 3f))
        assertTrue(speedPresetSelected(1.2f, dragging = true, preset = 1f))
        assertFalse(speedPresetSelected(2.9f, dragging = true, preset = 2.5f))
    }

    @Test
    fun subtitleSlidersRoundInsteadOfTruncating() {
        assertEquals(100, subtitleSizePercent(99.9f))
        assertEquals(99, subtitleSizePercent(99.4f))
        assertEquals(50, subtitleSizePercent(10f))
        assertEquals(200, subtitleSizePercent(250f))
        assertEquals(100, subtitleSizePercent(Float.NaN))
        assertEquals(9, subtitlePositionPercent(0.089f))
        assertEquals(40, subtitlePositionPercent(0.4f))
        assertEquals(8, subtitlePositionPercent(0.08f))
        assertEquals(0, subtitlePositionPercent(0f))
        assertEquals(40, subtitlePositionPercent(0.9f))
    }

    @Test
    fun sheetsStillNeverPausePlayback() {
        // MX panels: opening a sheet must not pause (pinned design);
        // the pause bug was the horizontal surface tap, fixed above.
        val vm = source("src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
        assertFalse(vm.contains("pauseForSheet()"))
        val sheets = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt")
        assertFalse(sheets.contains("togglePlayPause"))
    }
}
