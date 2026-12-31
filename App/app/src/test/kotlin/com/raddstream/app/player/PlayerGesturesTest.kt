package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-only tests for the pure gesture decision table. The Compose layer captures pointers and
 * delegates every meaning here, so the whole MX behaviour matrix is assertable without Android:
 * zones, dominance, lock, and the clamps that stop a swipe from seeking past the file.
 */
class PlayerGesturesTest {

    private val width = 1080f
    private val height = 1920f
    private val base = GestureSettings()

    @Test
    fun `tap zones are thirds of the width`() {
        assertEquals(ScreenZone.LEFT, tapZone(1f, width))
        assertEquals(ScreenZone.LEFT, tapZone(width / 3f - 1f, width))
        assertEquals(ScreenZone.CENTER, tapZone(width / 2f, width))
        assertEquals(ScreenZone.RIGHT, tapZone(width * 5f / 6f, width))
        assertEquals(ScreenZone.RIGHT, tapZone(width - 1f, width))
    }

    @Test
    fun `vertical drag zones are halves, not thirds`() {
        assertEquals(ScreenZone.LEFT, dragHalfZone(width / 2f - 1f, width))
        assertEquals(ScreenZone.RIGHT, dragHalfZone(width / 2f, width))
    }

    @Test
    fun `dominant axis needs the slop to be crossed`() {
        assertEquals(DominantAxis.NONE, dominantAxis(4f, 6f, slopPx = 16f))
        assertEquals(DominantAxis.HORIZONTAL, dominantAxis(120f, 20f))
        assertEquals(DominantAxis.VERTICAL, dominantAxis(20f, 120f))
    }

    @Test
    fun `single tap toggles controls and a lock silences it`() {
        assertEquals(TapCommand.ToggleControls, GestureMapper.onSingleTap(base))
        assertEquals(TapCommand.None, GestureMapper.onSingleTap(base.copy(lockGestures = true)))
    }

    @Test
    fun `double tap seeks on the sides and plays in the middle`() {
        val expected = GestureSettings(skipMs = 5_000L)
        assertEquals(
            TapCommand.SeekWithRipple(-5_000L, ScreenZone.LEFT),
            GestureMapper.onDoubleTap(10f, width, expected),
        )
        assertEquals(
            TapCommand.SeekWithRipple(5_000L, ScreenZone.RIGHT),
            GestureMapper.onDoubleTap(width - 10f, width, expected),
        )
        assertEquals(TapCommand.TogglePlayPause, GestureMapper.onDoubleTap(width / 2f, width, expected))
    }

    @Test
    fun `landscape left double tap rewinds ten seconds`() {
        // Device finding 30 Dec 2026: left double-tap in landscape
        // did not rewind. A tap at a quarter of a landscape pane is
        // LEFT and seeks the full -10s step, never centre play/pause.
        val landscapeWidth = 2400f
        assertEquals(
            TapCommand.SeekWithRipple(-10_000L, ScreenZone.LEFT),
            GestureMapper.onDoubleTap(landscapeWidth / 4f, landscapeWidth, base),
        )
        assertEquals(
            TapCommand.SeekWithRipple(10_000L, ScreenZone.RIGHT),
            GestureMapper.onDoubleTap(landscapeWidth * 3f / 4f, landscapeWidth, base),
        )
    }

    @Test
    fun `a centre double tap can fall back to controls, and lock wins over both`() {
        val noCenterPlay = GestureSettings(doubleTapCenterPlays = false)
        assertEquals(TapCommand.ToggleControls, GestureMapper.onDoubleTap(width / 2f, width, noCenterPlay))
        assertEquals(TapCommand.None, GestureMapper.onDoubleTap(10f, width, GestureSettings(lockGestures = true)))
    }

    @Test
    fun `long press boosts only when enabled and unlocked`() {
        assertTrue(GestureMapper.onLongPress(base))
        assertFalse(GestureMapper.onLongPress(base.copy(longPressBoostEnabled = false)))
        assertFalse(GestureMapper.onLongPress(base.copy(lockGestures = true)))
        // 3843: centre hold never boosts; sides do.
        assertFalse(GestureMapper.onLongPress(500f, 1000f, base))
        assertTrue(GestureMapper.onLongPress(100f, 1000f, base))
        assertTrue(GestureMapper.onLongPress(900f, 1000f, base))
    }

    @Test
    fun `two-finger tap rewinds three seconds in ghost mode only`() {
        assertEquals(TapCommand.None, GestureMapper.onTwoFingerTap(base))

        val cinema = base.copy(pureCinema = true)
        assertEquals(
            TapCommand.SeekWithRipple(-3_000L, ScreenZone.LEFT),
            GestureMapper.onTwoFingerTap(cinema),
        )
        assertEquals(
            TapCommand.SeekWithRipple(-750L, ScreenZone.LEFT),
            GestureMapper.onTwoFingerTap(cinema.copy(cinemaRewindMs = 750L)),
        )
    }

    @Test
    fun `a locked ghost frame answers nothing, because no seek may hide behind the lock`() {
        assertEquals(
            TapCommand.None,
            GestureMapper.onTwoFingerTap(GestureSettings(pureCinema = true, lockGestures = true)),
        )
        assertEquals(
            TapCommand.None,
            GestureMapper.onTwoFingerTap(GestureSettings(pureCinema = true, cinemaRewindMs = 0L)),
        )
    }

    @Test
    fun `view mode cycles and an unknown stored name is the mode nobody opted into`() {
        assertEquals(ViewMode.PURE_CINEMA, ViewMode.nextOf(ViewMode.STANDARD))
        assertEquals(ViewMode.STANDARD, ViewMode.nextOf(ViewMode.PURE_CINEMA))
        assertEquals(ViewMode.STANDARD, ViewMode.fromName("STANDARD"))
        assertEquals(ViewMode.PURE_CINEMA, ViewMode.fromName("PURE_CINEMA"))
        assertEquals(ViewMode.STANDARD, ViewMode.fromName("CINEMA_MAX"))
        assertEquals(ViewMode.STANDARD, ViewMode.fromName(null))
        assertFalse(PlayerUiState().pureCinema)
        assertTrue(PlayerUiState(viewMode = ViewMode.PURE_CINEMA).pureCinema)
    }

    @Test
    fun `dragging up increases and the centre stays quiet`() {
        val left = GestureMapper.onVerticalDrag(ScreenZone.LEFT, -480f, height, base)
        assertTrue(left is DragCommand.VolumeDelta && left.fractionPerSwipe > 0f)

        val right = GestureMapper.onVerticalDrag(ScreenZone.RIGHT, 480f, height, base)
        assertTrue(right is DragCommand.BrightnessDelta && right.fractionPerSwipe < 0f)

        assertEquals(DragCommand.None, GestureMapper.onVerticalDrag(ScreenZone.CENTER, -480f, height, base))
        assertEquals(
            DragCommand.None,
            GestureMapper.onVerticalDrag(ScreenZone.LEFT, -480f, height, GestureSettings(lockGestures = true)),
        )
    }

    @Test
    fun `a full-width swipe moves a tenth of the duration and clamps to the file`() {
        val duration = 60_000L
        val forward = GestureMapper.onHorizontalScrub(10_000L, width, width, duration, base)
        assertEquals(DragCommand.ScrubTarget(16_000L, startedNewScrub = true), forward)

        // The width→jump mapping is linear, so a quarter-screen drag is a quarter of that jump.
        val small = GestureMapper.onHorizontalScrub(10_000L, width / 4f, width, duration, base)
        assertEquals(DragCommand.ScrubTarget(11_500L, startedNewScrub = true), small)

        val past = GestureMapper.onHorizontalScrub(55_000L, width, width, duration, base)
        assertTrue(past is DragCommand.ScrubTarget && past.targetMs == duration)

        val before = GestureMapper.onHorizontalScrub(2_000L, -width, width, duration, base)
        assertTrue(before is DragCommand.ScrubTarget && before.targetMs == 0L)

        // Batch8: a 3h film caps a full swipe at 3 min, not 18.
        val film = GestureMapper.onHorizontalScrub(91_000L, width, width, 10_860_000L, base)
        assertEquals(DragCommand.ScrubTarget(271_000L, startedNewScrub = true), film)
    }

    @Test
    fun `the edge dead zone covers both edges and nothing in the middle`() {
        val deadZone = 24f * 3f // 24dp at ~3x density
        assertTrue(isInEdgeDeadZone(0f, width, deadZone))
        assertTrue(isInEdgeDeadZone(deadZone - 1f, width, deadZone))
        assertTrue(isInEdgeDeadZone(width, width, deadZone))
        assertTrue(isInEdgeDeadZone(width - deadZone + 1f, width, deadZone))
        assertFalse(isInEdgeDeadZone(deadZone, width, deadZone))
        assertFalse(isInEdgeDeadZone(width / 2f, width, deadZone))
        assertFalse(isInEdgeDeadZone(width - deadZone, width, deadZone))
    }

    @Test
    fun `scrub and vertical gestures honour their own switches`() {
        assertEquals(
            DragCommand.None,
            GestureMapper.onHorizontalScrub(0L, 100f, width, 60_000L, GestureSettings(horizontalScrubEnabled = false)),
        )
        assertEquals(
            DragCommand.None,
            GestureMapper.onVerticalDrag(ScreenZone.RIGHT, -100f, height, GestureSettings(verticalGesturesEnabled = false)),
        )
        assertEquals(DragCommand.None, GestureMapper.onHorizontalScrub(0L, 100f, 0f, 60_000L, base))
        // 3669: unknown duration scrubs relatively (full width = 3 min cap).
        assertEquals(
            DragCommand.ScrubTarget(180_000L, startedNewScrub = true),
            GestureMapper.onHorizontalScrub(0L, width, width, 0L, base),
        )
    }

    @Test
    fun `pinch out fills and pinch in fits`() {
        assertEquals(PinchCommand.ZoomFill, GestureMapper.onPinch("out", base))
        assertEquals(PinchCommand.ZoomFit, GestureMapper.onPinch("in", base))
        assertEquals(PinchCommand.None, GestureMapper.onPinch("sideways", base))
        assertEquals(PinchCommand.None, GestureMapper.onPinch("out", GestureSettings(lockGestures = true)))
    }

    @Test
    fun `speed stays inside the menu range`() {
        assertEquals(0.25f, GestureMapper.clampedSpeed(0.01f), 0f)
        assertEquals(4.0f, GestureMapper.clampedSpeed(9f), 0f)
        assertEquals(1.75f, GestureMapper.clampedSpeed(1.75f), 0f)
        assertTrue(GestureMapper.SPEED_PRESETS.first() == 0.25f && GestureMapper.SPEED_PRESETS.last() == 4.0f)
    }

    @Test
    fun `the brightness drag starts where the screen already is`() {
        // PL-9: a viewer at 20% must not feel the brightness jump to 50% on first touch.
        assertEquals(0.2f, initialBrightnessBase(0.2f, 0.9f), 0f)
        assertEquals(0.9f, initialBrightnessBase(-1f, 0.9f), 0f)
        assertEquals(0.5f, initialBrightnessBase(-1f, null), 0f)
        assertEquals(0.5f, initialBrightnessBase(-1f, Float.NaN), 0f)
    }

    @Test
    fun `an out-of-range brightness reading is clamped, not trusted`() {
        assertEquals(1f, initialBrightnessBase(1.4f, null), 0f)
        assertEquals(0f, initialBrightnessBase(-1f, -0.3f), 0f)
    }

    @Test
    fun `brightness steps seed once then accumulate on the held level`() {
        // First drag (held -1 = follow system): start from the seed.
        assertEquals(0.3f, brightnessAfterDelta(-1f, 0.2f, 0.1f), 0.001f)
        // Later drags ignore the seed — re-seeding mid-swipe would
        // lose travel exactly like the stale-snapshot volume bug.
        assertEquals(0.8f, brightnessAfterDelta(0.7f, 0.2f, 0.1f), 0.001f)
        // Cap and floor hold; a below-floor screen never jumps up.
        assertEquals(1f, brightnessAfterDelta(0.95f, 0.2f, 0.5f), 0.001f)
        assertEquals(0.05f, brightnessAfterDelta(0.5f, 0.2f, -1f), 0.001f)
        assertEquals(0.02f, brightnessAfterDelta(-1f, 0.02f, -0.01f), 0.001f)
        // Garbage in, middle out — never NaN into the window attrs.
        assertEquals(0.5f, brightnessAfterDelta(Float.NaN, Float.NaN, 0f), 0.001f)
        assertEquals(0.7f, brightnessAfterDelta(0.7f, 0.2f, Float.NaN), 0.001f)
    }

    @Test
    fun `window brightness restores only when the last holder leaves`() {
        val session = BrightnessWindowSession()
        session.acquire(-1f) // hero slot mounts, window follows system
        session.acquire(0.8f) // landscape instance appears mid-move
        // Old instance disposes after the new one applied 0.8: no
        // restore may clobber the surviving instance's level.
        assertNull(session.release())
        // True exit: the pre-player value comes back.
        assertEquals(-1f, session.release()?.value ?: 99f, 0f)
        // A fresh session re-captures whatever the window then holds.
        session.acquire(0.3f)
        assertEquals(0.3f, session.release()?.value ?: 99f, 0f)
        // Release-before-acquire (the other move order) also ends
        // correct: restore lands, new holder captures it as original.
        session.acquire(-1f)
        assertEquals(-1f, session.release()?.value ?: 99f, 0f)
        session.acquire(-1f)
        assertEquals(-1f, session.release()?.value ?: 99f, 0f)
    }

    @Test
    fun `double tap delta is honest at the file boundary`() {
        assertEquals(10_000L, honestSeekDeltaMs(60_000L, 120_000L, 10_000L))
        assertEquals(3_500L, honestSeekDeltaMs(116_500L, 120_000L, 10_000L))
        assertEquals(0L, honestSeekDeltaMs(120_000L, 120_000L, 10_000L))
        assertEquals(-4_000L, honestSeekDeltaMs(4_000L, 120_000L, -10_000L))
        assertEquals(0L, honestSeekDeltaMs(0L, 120_000L, -10_000L))
        // Unknown duration bounds only the start.
        assertEquals(10_000L, honestSeekDeltaMs(60_000L, 0L, 10_000L))
        assertEquals(-60_000L, honestSeekDeltaMs(60_000L, 0L, -90_000L))
    }

    @Test
    fun `boost speed is honest and never slows the viewer`() {
        assertEquals(2.0f, boostSpeedFor(1.0f), 0.001f)
        assertEquals(2.0f, boostSpeedFor(0.5f), 0.001f)
        assertEquals(3.0f, boostSpeedFor(3.0f), 0.001f)
        assertEquals(4.0f, boostSpeedFor(9.0f), 0.001f)
        assertEquals("2\u00D7", formatSpeedLabel(2.0f))
        assertEquals("1\u00D7", formatSpeedLabel(1.0f))
        assertEquals("1.5\u00D7", formatSpeedLabel(1.5f))
        assertEquals("0.25\u00D7", formatSpeedLabel(0.25f))
    }

    @Test
    fun `slow pinch accumulates to one verdict`() {
        var cumulative = 1f
        repeat(14) { cumulative *= 1.01f }
        assertEquals("", pinchCause(cumulative, alreadyEmitted = false))
        cumulative *= 1.01f
        assertEquals("out", pinchCause(cumulative, alreadyEmitted = false))
        // One verdict per pinch, however far it keeps spreading.
        assertEquals("", pinchCause(2.0f, alreadyEmitted = true))
        assertEquals("in", pinchCause(0.87f, alreadyEmitted = false))
        assertEquals("", pinchCause(0.88f, alreadyEmitted = false))
        assertEquals("", pinchCause(Float.NaN, alreadyEmitted = false))
    }

    @Test
    fun `subtitle size follows cumulative pinch not per-frame rounding`() {
        // 1.004/frame alone rounds to 0; the product moves the size.
        var cumulative = 1f
        repeat(25) { cumulative *= 1.004f }
        assertEquals(110, subtitleSizeForCumulative(100, cumulative))
        assertEquals(50, subtitleSizeForCumulative(60, 0.5f))
        assertEquals(200, subtitleSizeForCumulative(190, 1.5f))
        assertEquals(100, subtitleSizeForCumulative(100, Float.NaN))
    }
}
