package com.raddstream.app.player

import kotlin.math.roundToInt

/**
 * Pure gesture decision table for the MX Player gesture surface. The Compose layer
 * (`player/ui/GestureLayer.kt`) captures pointers and delegates every *meaning* here, so the
 * exact behavior researched in PLAYER_SPEC.md §2.1 is unit-testable without Android:
 *
 *  - double-tap LEFT third  → rewind [GestureSettings.skipMs] (default 10 000 — MX default),
 *  - double-tap RIGHT third → forward,
 *  - double-tap MIDDLE third → play/pause (MX option, on by default),
 *  - single tap → toggle controls,
 *  - vertical drag LEFT half → volume · RIGHT half → brightness (owner MX mapping),
 *  - horizontal drag → scrub (full width == 10% of the duration, clamped),
 *  - long press → speed boost to [GestureSettings.boostSpeed], release restores,
 *  - pinch out/in → aspect ZOOM / FIT (mode-based: PlayerSurfaceView absent in Media3 1.3.1),
 *  - two-finger tap → the [GestureSettings.cinemaRewindMs] jump back, and only in
 *    [ViewMode.PURE_CINEMA], where there is no rewind button to press (see `PlayerUiState`).
 */

enum class ScreenZone { LEFT, CENTER, RIGHT }

data class GestureSettings(
    val skipMs: Long = 10_000L,
    val boostSpeed: Float = 2.0f,
    val doubleTapCenterPlays: Boolean = true,
    val verticalGesturesEnabled: Boolean = true,
    val horizontalScrubEnabled: Boolean = true,
    val longPressBoostEnabled: Boolean = true,
    val lockGestures: Boolean = false, // the on-screen LOCK button sets this
    /**
     * Ghost mode: the chrome is gone, so the two-finger rewind is the only seek affordance
     * that does not need a screen tap to become visible. Off by default — in the normal
     * chrome a second rewind gesture over the ±10s buttons would be a surprise.
     */
    val pureCinema: Boolean = false,
    /** What a two-finger tap buys. Three seconds: enough to catch a line of dialogue, too
     *  short to be a substitute for the scrubber. */
    val cinemaRewindMs: Long = 3_000L,
)

sealed class TapCommand {
    object None : TapCommand()
    object ToggleControls : TapCommand()
    object TogglePlayPause : TapCommand()
    data class Seek(val deltaMs: Long) : TapCommand()
    /** Ripple direction for the on-screen double-tap feedback. */
    data class SeekWithRipple(val deltaMs: Long, val zone: ScreenZone) : TapCommand()
}

sealed class DragCommand {
    object None : DragCommand()
    data class BrightnessDelta(val fractionPerSwipe: Float) : DragCommand() // >0 brighter
    data class VolumeDelta(val fractionPerSwipe: Float) : DragCommand()
    data class ScrubTarget(val targetMs: Long, val startedNewScrub: Boolean) : DragCommand()
    data class SpeedStep(val delta: Float) : DragCommand()
}

sealed class PinchCommand {
    object None : PinchCommand()
    object ZoomFill : PinchCommand() // pinch out → expand/crop to fill
    object ZoomFit : PinchCommand()  // pinch in → fit inside
}

/** Which third of the width a point falls in (MX uses halves for vertical, thirds for taps). */
fun tapZone(x: Float, widthPx: Float): ScreenZone {
    if (!x.isFinite() || !widthPx.isFinite() || widthPx <= 0f) return ScreenZone.CENTER
    val third = widthPx / 3f
    return when {
        x < third -> ScreenZone.LEFT
        x > 2 * third -> ScreenZone.RIGHT
        else -> ScreenZone.CENTER
    }
}

/**
 * PL-9: the brightness drag's starting point. The old code assumed 0.5f on first use,
 * so a viewer whose screen was already at 20% (or 90%) felt the brightness JUMP the
 * moment they touched the right half. The drag must start where the screen already is:
 * the window's own `screenBrightness` first (what the player last set, -1f when the
 * window never set one), then the system brightness in 0..1 (Settings.System
 * SCREEN_BRIGHTNESS / 255), and only when neither answers does the drag fall back to
 * the middle. Both inputs are clamped — a driver that reports out of range must not
 * hand the drag a base it cannot hold.
 */
fun initialBrightnessBase(windowBrightness: Float, systemBrightness01: Float?): Float =
    when {
        windowBrightness >= 0f -> windowBrightness.coerceIn(0f, 1f)
        systemBrightness01 != null && systemBrightness01.isFinite() ->
            systemBrightness01.coerceIn(0f, 1f)
        else -> 0.5f
    }

/**
 * Brightness after one drag delta. The 5% floor stops a full swipe down
 * shading the picture black, but a screen already below the floor (system
 * brightness 2%) keeps its own level as the floor: a flat coerceIn(0.05f, 1f)
 * jumped it UP to 5% on the first downward touch and the HUD then claimed
 * 5% for a drag that asked for dimmer. Pure.
 */
fun nextBrightnessValue(current: Float, delta: Float): Float {
    val base = if (current.isFinite()) current.coerceIn(0f, 1f) else 0.5f
    val step = if (delta.isFinite()) delta else 0f
    return (base + step).coerceIn(minOf(0.05f, base), 1f)
}

/**
 * One brightness-drag step against the level the player already holds.
 * [current] < 0 means the viewer never dragged (follow system), so the
 * step starts from [seed] — where the screen already is, see
 * [initialBrightnessBase] — never from an assumed middle. A held level
 * always wins over the seed, so rapid drag events accumulating on the
 * live value (the volume lane's B3634 rule) can never re-seed mid-swipe
 * and lose travel. Pure.
 */
fun brightnessAfterDelta(current: Float, seed: Float, delta: Float): Float {
    val base = when {
        current.isFinite() && current >= 0f -> current.coerceIn(0f, 1f)
        seed.isFinite() && seed >= 0f -> seed.coerceIn(0f, 1f)
        else -> 0.5f
    }
    return nextBrightnessValue(base, delta)
}

/** The window brightness to put back when the last player holder leaves. */
data class BrightnessRestore(val value: Float?)

/**
 * Who owns the activity window's brightness override, refcounted.
 *
 * The player moves between the Detail hero slot and the landscape
 * overlay via movableContentOf, which disposes one PlayerScreen
 * instance as the other appears — in either order. The old code
 * restored the pre-player brightness on EVERY dispose, so when the
 * old instance disposed after the new one had re-applied the
 * viewer's level, expanding to fullscreen silently dropped the
 * screen back to system brightness while the HUD still claimed the
 * dragged level. Holders now share one session: the pre-player
 * value is captured by the first holder and restored only when the
 * last one leaves (a true exit). A move that releases before it
 * re-acquires still ends correct — the restore lands, the new
 * holder re-captures it as the original, and its apply effect puts
 * the viewer's level back. Pure bookkeeping; the caller reads and
 * writes the real window.
 */
class BrightnessWindowSession {
    private var holders = 0
    private var originalBrightness: Float? = null

    fun acquire(currentWindowBrightness: Float?) {
        if (holders == 0) originalBrightness = currentWindowBrightness
        holders++
    }

    /** Non-null only for the last holder: restore [BrightnessRestore.value]. */
    fun release(): BrightnessRestore? {
        if (holders > 0) holders--
        if (holders != 0) return null
        val restore = BrightnessRestore(originalBrightness)
        originalBrightness = null
        return restore
    }
}

/**
 * The screen edges belong to Android's back gesture: a vertical
 * brightness/volume drag that starts within [EDGE_DEAD_ZONE_DP] of the left
 * or right edge is the system gesture, not ours — the viewer gets back
 * navigation, not a brightness jump. The gesture layer checks the drag's
 * start point against this before it applies any vertical command.
 */
const val EDGE_DEAD_ZONE_DP = 24f

fun isInEdgeDeadZone(xPx: Float, widthPx: Float, deadZonePx: Float): Boolean =
    !xPx.isFinite() || !widthPx.isFinite() || widthPx <= 0f || xPx < deadZonePx || xPx > widthPx - deadZonePx

/** Which half of the width a vertical-drag point falls in (LEFT=volume, RIGHT=brightness). */
fun dragHalfZone(x: Float, widthPx: Float): ScreenZone =
    if (!x.isFinite() || !widthPx.isFinite() || widthPx <= 0f) ScreenZone.CENTER
    else if (x < widthPx / 2f) ScreenZone.LEFT else ScreenZone.RIGHT

/** Sensible dead-zone: gestures that are mostly horizontal must not trigger vertical HUD. */
enum class DominantAxis { NONE, HORIZONTAL, VERTICAL }

fun dominantAxis(dxPx: Float, dyPx: Float, slopPx: Float = 16f): DominantAxis = when {
    !dxPx.isFinite() || !dyPx.isFinite() -> DominantAxis.NONE
    kotlin.math.abs(dxPx) < slopPx && kotlin.math.abs(dyPx) < slopPx -> DominantAxis.NONE
    kotlin.math.abs(dxPx) >= kotlin.math.abs(dyPx) -> DominantAxis.HORIZONTAL
    else -> DominantAxis.VERTICAL
}

object GestureMapper {

    fun onSingleTap(settings: GestureSettings): TapCommand =
        if (settings.lockGestures) TapCommand.None else TapCommand.ToggleControls

    fun onDoubleTap(x: Float, widthPx: Float, settings: GestureSettings): TapCommand {
        if (settings.lockGestures) return TapCommand.None
        return when (tapZone(x, widthPx)) {
            ScreenZone.LEFT -> TapCommand.SeekWithRipple(-settings.skipMs, ScreenZone.LEFT)
            ScreenZone.RIGHT -> TapCommand.SeekWithRipple(+settings.skipMs, ScreenZone.RIGHT)
            ScreenZone.CENTER ->
                if (settings.doubleTapCenterPlays) TapCommand.TogglePlayPause
                else TapCommand.ToggleControls
        }
    }

    fun onLongPress(settings: GestureSettings): Boolean =
        settings.longPressBoostEnabled && !settings.lockGestures

    /** 3843: centre is controls/play-pause territory — a held centre
     * press must never read as boost. Sides boost (MX). Pure. */
    fun onLongPress(x: Float, widthPx: Float, settings: GestureSettings): Boolean =
        onLongPress(settings) && tapZone(x, widthPx) != ScreenZone.CENTER

    /**
     * Two-finger tap → the ghost-mode rewind. Silent outside [ViewMode.PURE_CINEMA] and
     * silent under the lock, which is the same rule every other seek path obeys: a locked
     * player must not be seekable by a gesture no one can see. The feedback is reported on
     * the LEFT edge — a rewind is a backward motion, and Ghost mode keeps its acknowledgements
     * out of the middle of the picture.
     */
    fun onTwoFingerTap(settings: GestureSettings): TapCommand {
        if (!settings.pureCinema || settings.lockGestures || settings.cinemaRewindMs <= 0L) {
            return TapCommand.None
        }
        return TapCommand.SeekWithRipple(-settings.cinemaRewindMs, ScreenZone.LEFT)
    }

    /**
     * Vertical drag → HUD delta. Convention: dragging UP (negative dy in screen coords)
     * increases, matching MX. Returns fraction of a full top-to-bottom swipe.
     */
    fun onVerticalDrag(
        xZone: ScreenZone,
        dyPx: Float,
        heightPx: Float,
        settings: GestureSettings,
    ): DragCommand {
        if (!settings.verticalGesturesEnabled || settings.lockGestures || !dyPx.isFinite() || !heightPx.isFinite() || heightPx <= 0f) {
            return DragCommand.None
        }
        val fraction = (-dyPx / heightPx).coerceIn(-2f, 2f)
        return when (xZone) {
            // Volume range is 0..2 (200%): a full swipe spans it.
            ScreenZone.LEFT -> DragCommand.VolumeDelta(fraction * 2f)
            ScreenZone.RIGHT -> DragCommand.BrightnessDelta(fraction)
            // MX: middle vertical drag does nothing special (center keeps play/pause semantics)
            ScreenZone.CENTER -> DragCommand.None
        }
    }

    /**
     * Horizontal scrub: a full-width swipe moves 10% of the duration, clamped to
     * [0, durationMs]. A quarter of the film per swipe (~42 min on Salaar) was
     * an accident waiting for a thumb — 10% is a deliberate seek, and the
     * scrubber is there for the big jumps.
     */
    fun onHorizontalScrub(
        basePositionMs: Long,
        dxPx: Float,
        widthPx: Float,
        durationMs: Long,
        settings: GestureSettings,
    ): DragCommand {
        if (!settings.horizontalScrubEnabled || settings.lockGestures || !dxPx.isFinite() || !widthPx.isFinite() || widthPx <= 0f) {
            return DragCommand.None
        }
        // Batch8 (3621 Endgame): 10% of a 3h film is 18 min per swipe —
        // a short drag jumped 1:31 -> 7:49. Cap a full-width swipe at
        // 3 min; the seekbar owns big jumps.
        // 3669: unknown duration used to kill the scrub entirely (the
        // same prints whose seekbar read 0:00). The cap alone is the
        // scale then — a relative jump, clamped only at the start.
        val fullSwipeMs = if (durationMs > 0L) minOf(durationMs / 10L, 180_000L) else 180_000L
        val deltaMs = (dxPx.coerceIn(-widthPx, widthPx) / widthPx * fullSwipeMs).toLong()
        val target = if (durationMs > 0L) {
            (basePositionMs + deltaMs).coerceIn(0, durationMs)
        } else {
            (basePositionMs + deltaMs).coerceAtLeast(0L)
        }
        return DragCommand.ScrubTarget(target, startedNewScrub = true)
    }

    fun onPinch(cause: String, settings: GestureSettings): PinchCommand {
        if (settings.lockGestures) return PinchCommand.None
        return when (cause) {
            "out" -> PinchCommand.ZoomFill
            "in" -> PinchCommand.ZoomFit
            else -> PinchCommand.None
        }
    }

    /** Speed menu values — MX exposes 0.25× … 4× (confirmed in feature reel). */
    val SPEED_PRESETS: List<Float> =
        listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f)

    /**
     * The speeds the sheet offers (Stitch playback-speed sheet): the six a
     * viewer actually picks, 0.5×–2×. The full [SPEED_PRESETS] range stays
     * for the long-press 2× boost and the tests; the sheet reads this
     * subset — filtered from the one list, never a second copy — so the
     * two can never drift apart. 1.75× is deliberately not in it: the
     * mockup's six rows skip it.
     */
    val SHEET_PRESETS: List<Float> =
        listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 4.0f)

    /** Nearest exact MX speed tick for the slider (0.25x…4.0x, spec labels). */
    fun snapSpeed(speed: Float): Float =
        SHEET_PRESETS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f

    fun clampedSpeed(speed: Float): Float = if (speed.isFinite()) speed.coerceIn(0.25f, 4.0f) else 1.0f
}

/**
 * The delta a double-tap can honestly claim: the requested jump clamped to
 * the file. At 3 s from the end a +10 tap moves 3 s, so the semicircle must
 * say +3, never +10; at the very end it says 0. Unknown duration clamps
 * only at the start (a forward jump cannot be bounded by a total nobody
 * measured). Pure.
 */
fun honestSeekDeltaMs(positionMs: Long, durationMs: Long, deltaMs: Long): Long {
    val from = positionMs.coerceAtLeast(0L)
    val target = if (durationMs > 0L) {
        (from + deltaMs).coerceIn(0L, durationMs)
    } else {
        (from + deltaMs).coerceAtLeast(0L)
    }
    return target - from
}

/**
 * The speed a long-press boost actually runs at: boost never slows the
 * viewer, so a 3x viewer boosts to 3x (not a dishonest "2x"), and the
 * label the top slider shows is this value. Mirrors the ViewModel's
 * target rule. Pure.
 */
fun boostSpeedFor(userSpeed: Float, boostSpeed: Float = 2.0f): Float {
    val own = if (userSpeed.isFinite()) userSpeed else 1.0f
    val boost = if (boostSpeed.isFinite()) boostSpeed else 2.0f
    return maxOf(own, boost).coerceIn(0.25f, 4.0f)
}

/** "2x" / "1.5x" / "0.25x" — whole speeds carry no decimal tail. Pure. */
fun formatSpeedLabel(speed: Float): String {
    val safe = if (speed.isFinite()) speed.coerceIn(0.25f, 4.0f) else 1.0f
    val text = if (safe == safe.toInt().toFloat()) {
        safe.toInt().toString()
    } else {
        safe.toString().trimEnd('0').trimEnd('.')
    }
    return text + "×"
}

/**
 * Pinch verdict from the CUMULATIVE zoom since the gesture started, once.
 * A slow pinch reports ~1.01 per callback; a per-callback threshold never
 * fires for it, while the product crosses 1.15 after ~15 frames. After
 * one verdict the same pinch stays silent ([alreadyEmitted]) so one
 * gesture cannot flip FIT/Crop repeatedly or flood feedback. Pure.
 */
fun pinchCause(cumulativeZoom: Float, alreadyEmitted: Boolean): String = when {
    alreadyEmitted || !cumulativeZoom.isFinite() -> ""
    cumulativeZoom >= 1.15f -> "out"
    cumulativeZoom <= 0.87f -> "in"
    else -> ""
}

/**
 * Subtitle size from the cumulative pinch, not per-callback deltas: a
 * gentle pinch reporting 1.004 per frame rounded every callback to zero
 * and the size never moved. The product since gesture start is the truth;
 * the result clamps to the same 50..200 the settings hold. Pure.
 */
fun subtitleSizeForCumulative(basePercent: Int, cumulativeZoom: Float): Int {
    val base = basePercent.coerceIn(50, 200)
    if (!cumulativeZoom.isFinite() || cumulativeZoom <= 0f) return base
    return (base + ((cumulativeZoom - 1f) * 100f).roundToInt()).coerceIn(50, 200)
}

/**
 * Subtitle gestures (MX idea #5). All four live inside the subtitle strip — the bottom 30% of
 * the pane, centre third — where the text sits and where a viewer's thumb already is when they
 * are looking at the subtitles. A vertical drag anywhere else keeps its old meaning
 * (volume left / brightness right), a pinch anywhere else keeps zoom/fit, and a horizontal drag anywhere
 * else keeps scrubbing. Gated on `lockGestures` only — they work in Ghost mode too, where
 * there is no sheet to reach for.
 *
 *  - two-finger horizontal swipe on the strip → subtitle delay, one coarse step (500 ms)
 *    per 10% of pane width travelled (the sync sheet's coarse step, same readout);
 *  - pinch with its centroid on the strip → subtitle size, live, ±10 points per callback;
 *  - vertical drag starting on the strip → the seat moves with the finger (up = higher);
 *  - a quick vertical FLICK on the strip → previous/next subtitle line instead (the live
 *    move is undone first, so the seat never drifts from a flick).
 */
const val SUBTITLE_ZONE_BOTTOM_FRACTION = 0.30f

/**
 * Bottom-chrome exclusion (3487 field report): dragging the scrubber
 * fired the subtitle-sync re-time (+0.5 s) instead of seeking. The
 * seekbar sits inside the subtitle strip's bottom 30%, and the
 * gesture plane underneath the chrome still received the drag — the
 * transform lane read it as a two-finger-style horizontal swipe on
 * the strip. While the bottom chrome is visible its band belongs to
 * the chrome alone: no subtitle gesture (re-time, size, seat, fling)
 * and no gesture-plane scrub may start there. The seekbar wins.
 */
fun isInBottomChromeZone(y: Float, heightPx: Float, bottomChromePx: Float): Boolean {
    if (!y.isFinite() || !heightPx.isFinite() || heightPx <= 0f || bottomChromePx <= 0f) return false
    return y >= heightPx - bottomChromePx
}

/**
 * The strip: bottom 30% of the pane, centre third — minus the bottom
 * chrome band ([excludedBottomPx]) when the chrome is visible, so a
 * scrubber drag can never be read as a subtitle gesture.
 */
fun isInSubtitleZone(
    x: Float,
    y: Float,
    widthPx: Float,
    heightPx: Float,
    excludedBottomPx: Float = 0f,
): Boolean {
    if (!x.isFinite() || !y.isFinite() || !widthPx.isFinite() || !heightPx.isFinite() || widthPx <= 0f || heightPx <= 0f) return false
    if (isInBottomChromeZone(y, heightPx, excludedBottomPx)) return false
    val third = widthPx / 3f
    return x in third..(2 * third) && y >= heightPx * (1f - SUBTITLE_ZONE_BOTTOM_FRACTION)
}

/**
 * Two-finger re-time: whole 500 ms steps from the travelled distance. The caller accumulates
 * raw pixels across transform callbacks and keeps the remainder (`travelled - steps * 10% of
 * width`), so a slow swipe still banks its steps instead of losing the sub-step travel.
 * Partial travel is no step — truncating toward zero, so a 15%-width swipe is one step.
 */
fun subtitleRetimeSteps(dxPx: Float, widthPx: Float): Int {
    if (!dxPx.isFinite() || !widthPx.isFinite() || widthPx <= 0f) return 0
    return (dxPx.coerceIn(-widthPx, widthPx) / widthPx / 0.10f).toInt()
}

/**
 * Pinch on the strip: size change per transform callback, from the zoom factor. A real pinch
 * reports ~0.95–1.05 per frame, so ±10 points per callback is a generous clamp, not a limit —
 * the size itself is clamped to 50..200 by [SubtitleUiSettings.clamped]. Rounded, not
 * truncated: (1.05f − 1) * 100 is 4.9999952 in float, and truncating that to 4 would make
 * every gentle pinch-out a no-op.
 */
fun subtitleSizeDelta(zoom: Float): Int {
    if (!zoom.isFinite() || zoom <= 0f) return 0
    return ((zoom - 1f) * 100f).roundToInt().coerceIn(-10, 10)
}

/** Vertical drag on the strip: fraction of pane height the seat moves (up = higher). */
fun subtitleMoveFraction(dyPx: Float, heightPx: Float): Float {
    if (!dyPx.isFinite() || !heightPx.isFinite() || heightPx <= 0f) return 0f
    return (-dyPx / heightPx).coerceIn(-1f, 1f)
}

/** A flick is short, far, and fast — a slow deliberate drag is none of those. */
const val SUBTITLE_FLING_MAX_DURATION_MS = 300L
const val SUBTITLE_FLING_MIN_DISTANCE_PX = 48f
const val SUBTITLE_FLING_MIN_VELOCITY_PX_PER_S = 500f

fun isSubtitleFling(durationMs: Long, totalDyPx: Float): Boolean {
    if (durationMs <= 0L || durationMs > SUBTITLE_FLING_MAX_DURATION_MS) return false
    if (kotlin.math.abs(totalDyPx) < SUBTITLE_FLING_MIN_DISTANCE_PX) return false
    val averageVelocityPxPerSec = kotlin.math.abs(totalDyPx) / durationMs * 1000f
    return averageVelocityPxPerSec >= SUBTITLE_FLING_MIN_VELOCITY_PX_PER_S
}
