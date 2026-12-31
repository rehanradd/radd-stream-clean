package com.raddstream.app.ui

import com.raddstream.app.ui.screens.CinemaChrome
import com.raddstream.app.ui.screens.EdgeKind
import com.raddstream.app.ui.screens.EdgeSide
import com.raddstream.app.ui.screens.Hud
import com.raddstream.app.ui.screens.SubtitleHudValue
import com.raddstream.app.player.ScreenZone
import com.raddstream.app.ui.screens.EDGE_SEAT_WIDTH_DP
import com.raddstream.app.ui.screens.edgeIndicatorSpec
import com.raddstream.app.ui.screens.edgePercent
import com.raddstream.app.ui.screens.nextEpisodePillBottomDp
import com.raddstream.app.ui.screens.rippleLabel
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cinema player (Nov 2026): the chrome budget and the edge-indicator rules are
 * pure, so they are pinned here — the composables only paint what these
 * functions decide. Video 95% / controls 5% is the direction; the numbers
 * below are what 48dp press targets actually allow on a landscape phone.
 */
class CinemaChromeTest {

    // ── chrome budget ────────────────────────────────────────────────────────

    @Test
    fun chromeBudgetIs112dp() {
        // P1 (player fixes): the bottom bar shrank 104 → 96dp by removing the
        // scrubber-to-controls gap (targets stay 48dp) — the budget follows it.
        assertEquals(56, CinemaChrome.TOP_BAR_MIN_DP)
        assertEquals(56, CinemaChrome.BOTTOM_BAR_MIN_DP)
        assertEquals(112, CinemaChrome.TOP_BAR_MIN_DP + CinemaChrome.BOTTOM_BAR_MIN_DP)
    }

    @Test
    fun pressTargetNeverShrinksBelow48dp() {
        assertEquals(48, CinemaChrome.MIN_TOUCH_TARGET_DP)
    }

    @Test
    fun hudLifetimeIsFastFading() {
        // ~1s: the edge indicator is a glance, not a card.
        assertEquals(1500L, CinemaChrome.HUD_LIFETIME_MS)
    }

    @Test
    fun videoShareOnLandscapePhone() {
        // PIXEL_5 landscape is 411dp tall: 152dp of chrome leaves 63% video
        // while the chrome is up (was 47% at the old 216dp budget).
        assertEquals(0.727f, CinemaChrome.videoSharePercent(411), 0.001f)
    }

    @Test
    fun videoShareNeverGoesNegative() {
        assertEquals(0f, CinemaChrome.videoSharePercent(100), 0.001f)
        assertEquals(0f, CinemaChrome.videoSharePercent(0), 0.001f)
        assertEquals(0f, CinemaChrome.videoSharePercent(-10), 0.001f)
    }

    // ── edge indicator ───────────────────────────────────────────────────────

    @Test
    fun brightnessRidesTheLeftEdgeOppositeGesture() {
        val spec = edgeIndicatorSpec(Hud.Brightness(0.4f))
        assertEquals(EdgeSide.LEFT, spec?.side) // opposite gesture
        assertEquals(EdgeKind.BRIGHTNESS, spec?.kind)
        assertEquals(0.4f, spec?.fraction ?: -1f, 0.001f)
    }

    @Test
    fun volumeRidesTheRightEdgeOppositeGesture() {
        val spec = edgeIndicatorSpec(Hud.Volume(0.6f))
        assertEquals(EdgeSide.RIGHT, spec?.side)
        assertEquals(EdgeKind.VOLUME, spec?.kind)
        assertEquals(0.3f, spec?.fraction ?: -1f, 0.001f) // 200% scale: 60% is 30% of track
    }

    // Boost has no edge readout: its one seat is the top slider/label.
    // (Hud.Boost / EdgeKind.BOOST were deleted with the duplicate.)

    @Test
    fun rippleLabelIsAccumulatedTotalWithHonestBoundary() {
        assertEquals("+10s", rippleLabel(ScreenZone.RIGHT, 10_000L))
        assertEquals("+20s", rippleLabel(ScreenZone.RIGHT, 20_000L))
        assertEquals("+40s", rippleLabel(ScreenZone.RIGHT, 40_000L))
        assertEquals("-10s", rippleLabel(ScreenZone.LEFT, -10_000L))
        // Boundary-clamped jumps say what actually moved.
        assertEquals("+3.5s", rippleLabel(ScreenZone.RIGHT, 3_500L))
        assertEquals("+0s", rippleLabel(ScreenZone.RIGHT, 0L))
        assertEquals("-0s", rippleLabel(ScreenZone.LEFT, 0L))
    }

    @Test
    fun rippleAccumulationKeepsTotalAtBoundary() {
        // Left at 0:05: -5s, then clamped -0 keeps -5s (never -0s).
        assertEquals(-5_000L, com.raddstream.app.ui.screens.accumulateRippleDelta(-5_000L, 0L))
        assertEquals(-20_000L, com.raddstream.app.ui.screens.accumulateRippleDelta(-10_000L, -10_000L))
        assertEquals(10_000L, com.raddstream.app.ui.screens.accumulateRippleDelta(-10_000L, 10_000L))
        assertEquals(-10_000L, com.raddstream.app.ui.screens.accumulateRippleDelta(null, -10_000L))
    }

    @Test
    fun nextPillSeatNeverCoversSkipOrChrome() {
        // Alone: same 120dp seat as Skip. Above Skip: 180dp
        // (120 + 52 pill + 8 gap). Legacy caller values map up.
        assertEquals(120.dp, nextEpisodePillBottomDp(84.dp))
        assertEquals(180.dp, nextEpisodePillBottomDp(132.dp))
    }

    @Test
    fun fractionsAreClampedToTheTrack() {
        assertEquals(1f, edgeIndicatorSpec(Hud.Brightness(1.5f))?.fraction ?: -1f, 0.001f)
        assertEquals(0f, edgeIndicatorSpec(Hud.Volume(-0.2f))?.fraction ?: -1f, 0.001f)
    }

    @Test
    fun nonFiniteAndOverRangeValuesClampInsteadOfCrashing() {
        // coerceIn(NaN) is NaN: the old spec handed NaN to
        // fillMaxHeight/roundToInt. A non-finite level paints an
        // empty track; over-range announces the pinned percent.
        assertEquals(0f, edgeIndicatorSpec(Hud.Volume(Float.NaN))?.fraction ?: -1f, 0.001f)
        assertEquals(0f, edgeIndicatorSpec(Hud.Brightness(Float.NaN))?.fraction ?: -1f, 0.001f)
        assertEquals(0f, edgeIndicatorSpec(Hud.Volume(Float.POSITIVE_INFINITY))?.fraction ?: -1f, 0.001f)
        assertEquals(200, edgePercent(edgeIndicatorSpec(Hud.Volume(2.5f))!!))
        assertEquals(100, edgePercent(edgeIndicatorSpec(Hud.Brightness(1.5f))!!))
        assertEquals(0, edgePercent(edgeIndicatorSpec(Hud.Volume(-0.2f))!!))
        assertEquals(60, edgePercent(edgeIndicatorSpec(Hud.Volume(0.6f))!!))
    }

    @Test
    fun edgeSeatWidthIsLockedForWidestReadout() {
        // 5% -> 100% -> 200% must not widen the column and walk the
        // track inward mid-drag.
        assertEquals(40, EDGE_SEAT_WIDTH_DP)
    }

    @Test
    fun hudNonceKeepsTheReadoutAliveAtTheCap() {
        // Same value, fresh nonce: not equal, so the caller's
        // LaunchedEffect(hud) lifetime restarts and the readout
        // cannot vanish mid-drag at 100%/floor.
        assertTrue(Hud.Brightness(1f, 1L) != Hud.Brightness(1f, 2L))
        assertTrue(Hud.Volume(2f, 1L) != Hud.Volume(2f, 2L))
    }

    @Test
    fun subtitleIsAPillNotAnEdgeLine() {
        assertNull(edgeIndicatorSpec(Hud.Subtitle(SubtitleHudValue.Delay(500L))))
        assertNull(edgeIndicatorSpec(Hud.Subtitle(SubtitleHudValue.Size(120))))
        assertNull(edgeIndicatorSpec(Hud.Subtitle(SubtitleHudValue.Position(80))))
        assertNull(edgeIndicatorSpec(Hud.Subtitle(SubtitleHudValue.LineJump(next = true))))
    }
}
