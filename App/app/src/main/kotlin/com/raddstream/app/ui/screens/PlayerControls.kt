package com.raddstream.app.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddInk950
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.PlayerChromeTheme
import com.raddstream.app.ui.theme.PressHaptics
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.viewmodel.formatTime


/** Android's minimum touch target. Every press in this file is at least this wide and tall. */
internal val MinControlTarget = 48.dp

/**
 * The one press a player control uses: a [MinControlTarget] circle, [label] as the words a
 * screen reader says, and [Role.Button] so TalkBack offers the press itself as an action.
 *
 * Both halves were missing before. The control lane forced a 42 dp slot and the cinema chips
 * 38 dp — both under the minimum a fingertip is entitled to — and each drew an Icon whose own
 * description is deliberately null, so the sixteen named lane controls announced nothing at
 * all. A preference a viewer cannot hear is a preference only sighted users can set.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ControlTarget(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    // D-43: a selected control shows a filled state — a jade disc behind the
    // icon — so the viewer can see at a glance which control is active. A
    // disabled control dims and does not fire.
    // Frame-audit P4 (29 Nov 2026): the disc is opt-out per control
    // ([selectedDisc]) — the subtitles button's jade disc + rectangle-with-
    // lines glyph read as a ⏸ button in a still frame, and a viewer
    // misread it as a corner pause button showing the wrong state. The
    // subtitles button keeps the jade icon tint as its active signal and
    // drops the disc; every other selected control keeps it.
    selected: Boolean = false,
    selectedDisc: Boolean = true,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val spoken = label
    // Round 3: the whole bottom row presses with the M3 Expressive
    // default-effects spring + a light haptic tick (PressFeedback) —
    // ControlTarget is the one press node every bottom-row button rides,
    // so wiring it here covers play, volume, the flexible slots,
    // fullscreen and More at once. Reduced-motion users get the haptic
    // only, never the scale.
    val interactionSource = remember { MutableInteractionSource() }
    // Long-press is opt-in per control (the Volume button's level slider). A control
    // without one keeps the plain clickable below — the press the semantics test pins.
    val base = modifier
        .size(MinControlTarget)
        .clip(CircleShape)
        .background(
            if (selected && selectedDisc) RaddCurrent500.copy(alpha = 0.25f) else Color.Transparent,
            CircleShape,
        )
        .alpha(if (enabled) 1f else 0.4f)
        .pressScale(interactionSource)
    val pressModifier = if (onLongClick != null) {
        base
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button, enabled = enabled, interactionSource = interactionSource)
            .semantics { contentDescription = spoken }
    } else {
        base
            .clickable(onClick = onClick, role = Role.Button, enabled = enabled, interactionSource = interactionSource)
            .semantics { contentDescription = spoken }
    }
    Box(
        pressModifier,
        contentAlignment = Alignment.Center,
    ) {
        PressHaptics(interactionSource)
        content()
    }
}

@Composable
internal fun PlayerControlButton(
    onClick: () -> Unit,
    label: String,
    onLongClick: (() -> Unit)? = null,
    // The redesign removed the visible label under the icon (D-43): the bar is
    // one thin icon row now, and the spoken label on the button still says
    // what each glyph does. The icon box grows for the play/pause primary
    // (36dp) while the 48dp press target stays.
    selected: Boolean = false,
    // Frame-audit P4: false drops the jade selected disc (the subtitles
    // button) while keeping the jade icon tint as the active signal.
    selectedDisc: Boolean = true,
    enabled: Boolean = true,
    // Cinema (Nov 2026): the glyph is 22dp; the 48dp press target in
    // ControlTarget stays.
    iconSize: Dp = 22.dp,
    content: @Composable () -> Unit,
) {
    ControlTarget(label = label, onClick = onClick, onLongClick = onLongClick, selected = selected, selectedDisc = selectedDisc, enabled = enabled) {
        Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) { content() }
    }
}

// P1-15 (audit B-17): the bottom row is fixed now — Play/Pause, Back 10,
// Forward 10, Volume, Captions/Audio, Fullscreen, More, always in that
// order — so the flexible slots are gone with their pills and their
// priority resolver (SpeedPill, QualityPill, resolveFlexiblePlayerControls).
// Speed, Quality and Next Episode live in More, their single owners.

/**
 * Launch fix (13 Dec 2026): the seek knob's x offset, clamped so the
 * whole knob stays inside the track — at either end it can never paint
 * over the position/duration times flanking the scrubber. Pure, so a
 * test pins both ends.
 */
internal fun scrubberThumbOffset(trackWidth: Dp, fraction: Float, thumbSize: Dp): Dp {
    // Track is inset by half a thumb each side (28 Dec 2026 knob
    // mismatch): knob centre == fill end at every fraction, 0:00
    // included, and the knob never clips off either end.
    val usable = (trackWidth - thumbSize).coerceAtLeast(0.dp)
    return usable * fraction.coerceIn(0f, 1f)
}

/** Fill/buffered width inside the thumb-inset track. */
internal fun scrubberFillWidth(trackWidth: Dp, fraction: Float, thumbSize: Dp): Dp =
    (trackWidth - thumbSize).coerceAtLeast(0.dp) * fraction.coerceIn(0f, 1f)

/**
 * 3669: unknown duration (durationMs <= 0, e.g. a print whose header
 * carries none) is NOT a 1 ms file. The old coerceAtLeast(1) made any
 * position/buffered value a fraction of 1.0 — played fill full and the
 * thumb pinned far right while the times read 0:00 / -0:00. Unknown
 * renders empty with the thumb at the start.
 */
internal fun scrubberFraction(valueMs: Long, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (valueMs.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)

/**
 * Seekbar own-clock truth (27 Dec 2026): the line, thumb and time
 * label paint THIS title only. A stale/shared position past this
 * title's own duration clamps to its end, never stretches the
 * duration or paints the previous title's place; a fresh title at
 * 0:00 paints an empty line. Unknown duration keeps the raw
 * position for the label and an empty fraction (above).
 */
internal fun seekbarDisplayPositionMs(positionMs: Long, durationMs: Long): Long =
    if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)

/**
 * Buffered line truth: never behind the played line (a seek can
 * leave bufferedPosition behind the playhead), never past this
 * title's own duration, never a previous title's buffered edge.
 */
internal fun seekbarDisplayBufferedMs(bufferedMs: Long, positionMs: Long, durationMs: Long): Long {
    val own = maxOf(bufferedMs, seekbarDisplayPositionMs(positionMs, durationMs))
    return if (durationMs > 0L) own.coerceIn(0L, durationMs) else own.coerceAtLeast(0L)
}

/**
 * 3669: a scrub drag must still seek when duration is unknown — the old
 * pointer lane was only installed for durationMs > 0, so the drag was
 * dead on exactly the prints that showed 0:00. Known duration maps x to
 * an absolute target; unknown maps drag distance to a relative jump
 * (full track width = 3 min, the gesture-scrub cap) from where the
 * drag started, which the VM seek path (proxy reload / print hop on
 * unseekable prints) can land.
 */
internal fun scrubberDragTargetMs(
    xPx: Float,
    downXPx: Float,
    trackWidthPx: Float,
    durationMs: Long,
    startPositionMs: Long,
    thumbInsetPx: Float = 0f,
): Long {
    val width = trackWidthPx.coerceAtLeast(1f)
    val usable = (width - thumbInsetPx * 2f).coerceAtLeast(1f)
    // Double math: Float * durationMs loses whole milliseconds on
    // long titles (Float has ~7 digits; a 3h title is 10,800,000ms),
    // so the committed seek landed seconds off the preview label.
    return if (durationMs > 0L) {
        (((xPx - thumbInsetPx).toDouble() / usable.toDouble()).coerceIn(0.0, 1.0) * durationMs.toDouble())
            .toLong().coerceIn(0L, durationMs)
    } else {
        (startPositionMs + ((xPx - downXPx).toDouble() / usable.toDouble() * 180_000.0).toLong())
            .coerceAtLeast(0L)
    }
}

/** Thin MX scrubber: grey track, brighter buffered segment, theme played segment + thumb. */
@Composable
internal fun Scrubber(
    modifier: Modifier = Modifier,
    chrome: PlayerChromeTheme,
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
    onScrubPreview: (Long) -> Unit = {},
    onScrubCommit: (Long) -> Unit = onSeek,
    onScrubCancel: () -> Unit = {},
    onActivity: () -> Unit,
    playing: Boolean = false,
    speed: Float = 1f,
    // Title/episode identity: a drag target from the previous title
    // must never paint on the next title's line (27 Dec 2026).
    identityKey: String = "",
) {
    var draggingTargetMs by remember(identityKey) { mutableStateOf<Long?>(null) }
    // Smooth thumb between 200ms ticker publishes: interpolate
    // locally per frame (only this subtree recomposes), never by
    // publishing VM state at frame rate. BOUNDED to one ticker
    // interval plus slack: the next publish relaunches this effect
    // with a fresh base, so a static position (paused flag stale,
    // compose test with isPlaying=true) settles and the app goes
    // idle instead of animating forever (CI AppNotIdle 60s).
    var framePositionMs by remember(identityKey) { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, playing, speed, durationMs, draggingTargetMs) {
        framePositionMs = positionMs
        if (!playing || draggingTargetMs != null || durationMs <= 0L) return@LaunchedEffect
        val baseMs = positionMs
        // 100ms steps (10fps), not every vsync: per-frame writes kept
        // the main thread awake at 60fps for a thumb nobody can see
        // move that finely (glitch root cause, 29 Dec 2026).
        var elapsedMs = 0L
        while (elapsedMs < SEEK_INTERPOLATION_MAX_MS) {
            kotlinx.coroutines.delay(100L)
            elapsedMs += 100L
            framePositionMs = interpolatedSeekbarMs(
                baseMs, elapsedMs, speed, durationMs,
            )
        }
    }
    val displayPositionMs = seekbarDisplayPositionMs(draggingTargetMs ?: framePositionMs, durationMs)
    val displayBufferedMs = seekbarDisplayBufferedMs(bufferedMs, displayPositionMs, durationMs)
    val seekDescription = stringResource(
        R.string.player_seek,
        displayPositionMs.formatTime(),
        if (durationMs > 0L) durationMs.formatTime() else "--:--",
    )
    val latestPositionMs by rememberUpdatedState(positionMs)
    // 3902: stable pointerInput — duration/width/callbacks are read
    // through rememberUpdatedState, never as pointerInput keys. The
    // old pointerInput(durationMs) restarted the gesture detector
    // when duration was learned mid-drag, cancelling the scrub.
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnActivity by rememberUpdatedState(onActivity)
    val latestOnScrubPreview by rememberUpdatedState(onScrubPreview)
    val latestOnScrubCommit by rememberUpdatedState(onScrubCommit)
    val latestOnScrubCancel by rememberUpdatedState(onScrubCancel)
    // P5 (player fixes) — WIRED by the 2026-11-25 BOM bump: material3 1.5.0
    // makes MotionScheme public and RaddStreamTheme sets
    // motionScheme = MotionScheme.expressive(). The expansion still rides the
    // same M3 Expressive spatial token values (0.8/380 default, 0.6/800 fast)
    // via RaddMotion, which carries them directly — same springs, same pixels.
    val isDragging = draggingTargetMs != null
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 4.dp else 3.dp,
        animationSpec = RaddMotion.defaultSpatial(),
        label = "scrubber-track",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isDragging) 14.dp else 12.dp,
        animationSpec = RaddMotion.fastSpatial(),
        label = "scrubber-thumb",
    )
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // Hate-audit H6: 24dp of track + 12dp of padding each side = a
            // 48dp touch height, the floor the 44dp row missed. The thumb
            // stays 10dp at rest (14dp dragging) — visual overhaul: the old
            // 14/18dp knob read huge against the 3dp track in screenshots.; only the grab area grows.
            // Review fix (16 Nov): no horizontal padding of its own — the
            // column's shared rail is the left/right edge now.
            .padding(vertical = 12.dp)
            .height(24.dp)
            .semantics(mergeDescendants = true) {
                // P8 (player fixes): no explicit Role exists for a progress bar
                // in this Compose version (Role is a value class — Button, Tab,
                // … — with no ProgressBar entry), so no role is set here; the
                // progressBarRangeInfo below lets the framework resolve the
                // role itself, and the description carries position.
                contentDescription = seekDescription
                if (enabled && durationMs > 0) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = scrubberFraction(displayPositionMs, durationMs),
                        range = 0f..1f,
                    )
                    setProgress { value ->
                        onScrubCommit(
                            (value.coerceIn(0f, 1f).toDouble() * durationMs.toDouble()).toLong()
                                .coerceIn(0L, durationMs),
                        )
                        true
                    }
                }
            },
    ) {
        val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val latestTrackWidthPx by rememberUpdatedState(trackWidthPx)
        val posFraction = scrubberFraction(displayPositionMs, durationMs)
        val bufFraction = scrubberFraction(displayBufferedMs, durationMs)

        // Seekbar visibility fix: dark backing + brighter track so the bar
        // reads on bright/white video frames, not only on dark scenes.
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbSize / 2)
                .width(scrubberFillWidth(maxWidth, 1f, thumbSize))
                .height(trackHeight + 2.dp)
                .background(Color.Black.copy(alpha = 0.55f), shape = RoundedCornerShape(percent = 50)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbSize / 2)
                .width(scrubberFillWidth(maxWidth, 1f, thumbSize))
                .height(trackHeight)
                .background(Color.White.copy(alpha = 0.45f), shape = RoundedCornerShape(percent = 50)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbSize / 2)
                .width(scrubberFillWidth(maxWidth, bufFraction, thumbSize))
                .height(trackHeight)
                .background(Color.White.copy(alpha = 0.65f), shape = RoundedCornerShape(percent = 50)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbSize / 2)
                .width(scrubberFillWidth(maxWidth, posFraction, thumbSize))
                .height(trackHeight)
                .background(Color.White, shape = RoundedCornerShape(percent = 50)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = scrubberThumbOffset(maxWidth, posFraction, thumbSize))
                .size(thumbSize)
                .background(Color.White, shape = CircleShape),
        )
        if (enabled) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            // 3487: the seekbar wins its touches — consume
                            // the down (and every move below) so no lane
                            // underneath can read this drag as a subtitle
                            // re-time or a gesture scrub.
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val startPositionMs = latestPositionMs
                            fun targetFor(x: Float): Long = scrubberDragTargetMs(
                                xPx = x,
                                downXPx = down.position.x,
                                trackWidthPx = latestTrackWidthPx,
                                durationMs = latestDurationMs,
                                startPositionMs = startPositionMs,
                                thumbInsetPx = 6.dp.toPx(),
                            )
                            var latestTarget = targetFor(down.position.x)
                            var maxDragPx = 0f
                            var released = false
                            var secondFinger = false
                            draggingTargetMs = latestTarget
                            latestOnActivity()
                            latestOnScrubPreview(latestTarget)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    if (event.changes.count { it.pressed } > 1) {
                                        secondFinger = true
                                        break
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    latestTarget = targetFor(change.position.x)
                                    maxDragPx = maxOf(maxDragPx, kotlin.math.abs(change.position.x - down.position.x))
                                    change.consume()
                                    if (!change.pressed) {
                                        released = true
                                        break
                                    }
                                    draggingTargetMs = latestTarget
                                    latestOnActivity()
                                    latestOnScrubPreview(latestTarget)
                                }
                            } finally {
                                // Commit BEFORE clearing the drag
                                // target: clearing first snapped the
                                // thumb back to the old position for
                                // a frame (feedback lag, 29 Dec 2026).
                                if (released && !secondFinger && (latestDurationMs > 0L || maxDragPx > viewConfiguration.touchSlop)) {
                                    latestOnScrubCommit(latestTarget)
                                } else {
                                    latestOnScrubCancel()
                                }
                                draggingTargetMs = null
                            }
                        }
                    },
            )
        }
    }
}

/**
 * Review fix (16 Nov): the locked state is a pill, not a floating button —
 * an outlined padlock + "Screen locked • Tap to unlock", centred at the
 * bottom, always visible while locked. The old button was a small lock-open
 * icon at the right edge that said nothing about what to do. The 2.5s
 * flash-on-tap from the spec is not implemented: the pill stays up the
 * whole time the screen is locked, so a viewer who locks by accident can
 * always see how to get out.
 */
@Composable
internal fun UnlockFab(onUnlock: () -> Unit) {
    val hint = stringResource(R.string.player_locked_hint)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Surface(
            color = RaddInk950,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier
                .padding(bottom = 48.dp, start = 16.dp, end = 16.dp)
                // Cinema (Nov 2026): no outline — the solid fill is the pill.
                .heightIn(min = 48.dp).clickable(onClick = onUnlock, role = Role.Button)
                .semantics { contentDescription = hint },
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_lock_open),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    hint,
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One 200ms ticker interval plus slack; interpolation never runs past it. */
internal const val SEEK_INTERPOLATION_MAX_MS: Long = 600L

/** Seekbar interpolation between ticker publishes. Pure, bounded. */
internal fun interpolatedSeekbarMs(
    baseMs: Long,
    elapsedMs: Long,
    speed: Float,
    durationMs: Long,
): Long {
    val rate = if (speed.isFinite() && speed > 0f) speed else 1f
    val advanced = baseMs +
        (elapsedMs.coerceIn(0L, SEEK_INTERPOLATION_MAX_MS) * rate).toLong()
    return if (durationMs > 0L) advanced.coerceIn(0L, durationMs) else advanced.coerceAtLeast(0L)
}
