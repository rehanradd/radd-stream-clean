package com.raddstream.app.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.raddstream.app.player.AspectMode
import com.raddstream.app.player.clampVideoPan
import com.raddstream.app.player.EDGE_DEAD_ZONE_DP
import com.raddstream.app.player.DominantAxis
import com.raddstream.app.player.DragCommand
import com.raddstream.app.player.GestureMapper
import com.raddstream.app.player.GestureSettings
import com.raddstream.app.player.PinchCommand
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.TapCommand
import com.raddstream.app.player.isInBottomChromeZone
import com.raddstream.app.player.isInSubtitleZone
import com.raddstream.app.player.isSubtitleFling
import com.raddstream.app.player.subtitles.SubtitleOffset
import com.raddstream.app.player.dragHalfZone
import com.raddstream.app.player.dominantAxis
import com.raddstream.app.player.isInEdgeDeadZone
import com.raddstream.app.player.subtitleMoveFraction
import com.raddstream.app.player.subtitleRetimeSteps
import com.raddstream.app.player.boostSpeedFor
import com.raddstream.app.player.honestSeekDeltaMs
import com.raddstream.app.player.pinchCause
import com.raddstream.app.player.subtitleSizeForCumulative
import com.raddstream.app.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay


/**
 * How long after a two-finger rewind the single-tap chrome toggle stays suppressed. The
 * two lanes see the same up event in different passes, so this is a safety margin for the
 * one that wins by a hair — not a debounce a user can feel.
 */
private const val TWO_FINGER_TAP_GUARD_NS = 250_000_000L

/**
 * Height of the bottom-chrome band the gesture plane must not touch
 * while the chrome is visible (3487): the 96dp bottom bar
 * ([CinemaChrome.BOTTOM_BAR_MIN_DP] — scrubber row + control row)
 * plus headroom for the transient navigation-bar inset that pushes
 * it up. A drag starting in this band belongs to the seekbar and
 * the control row; the subtitle-sync and scrub lanes stand down.
 */
private const val BOTTOM_CHROME_EXCLUSION_DP = 72
private const val HORIZONTAL_BOTTOM_EXCLUSION_DP = 64

/** Bottom exclusion = actual bar height + small headroom. Pure. */
internal fun bottomChromeExclusionDp(horizontal: Boolean): Int =
    if (horizontal) HORIZONTAL_BOTTOM_EXCLUSION_DP else BOTTOM_CHROME_EXCLUSION_DP

// ── 3. Gesture plane ───────────────────────────────────────────────────────────

@Composable
internal fun GestureOverlay(
    state: PlayerUiState,
    vm: PlayerViewModel,
    // Horizontal minimal skin: drag lane only (scrub preview +
    // brightness/volume HUD). Tap/play/fullscreen stay owned by
    // HorizontalPlayerControls; pinch/two-finger stand down.
    horizontal: Boolean = false,
    // 3487: while the bottom chrome (seekbar + control row) is up,
    // its band is excluded from every gesture lane below.
    bottomChromeVisible: Boolean = false,
    controlsVisible: Boolean = true,
    onToggleControls: () -> Unit,
    onBrightness: (Float) -> Unit,
    onVolume: (Float) -> Unit,
    onScrubPreview: (Long) -> Unit,
    onScrubCommit: (Long) -> Unit,
    onScrubCancel: () -> Unit = {},
    onBoostStart: () -> Unit,
    onBoostEnd: () -> Unit,
    onSubtitleHud: (SubtitleHudValue) -> Unit,
    // True while a vertical HUD drag is physically held, so the
    // readout cannot fade under a still finger (see PlayerScreen).
    onVerticalHudHold: (Boolean) -> Unit = {},
) {
    val settings = GestureSettings(
        skipMs = state.seekStepMs,
        lockGestures = state.locked,
        pureCinema = state.pureCinema,
        // Launch fix (13 Dec 2026): a horizontal drag previews a seek
        // target, so it is only honest where a seek can land. On live,
        // locked or unseekable media the preview toast promised a jump
        // seekTo then silently refused.
        horizontalScrubEnabled = state.seekEnabled,
    )
    // Values that must be fresh inside long-lived pointer loops:
    val latestSettings by rememberUpdatedState(settings)
    val latestDuration by rememberUpdatedState(state.displayDurationMs)
    val latestPosition by rememberUpdatedState(state.positionMs)
    val latestDisplayPosition by rememberUpdatedState(state.displayPositionMs)
    val latestSubtitle by rememberUpdatedState(state.subtitle)
    val latestCustomSubtitleLoaded by rememberUpdatedState(state.customSubtitleLoaded)
    val latestSubtitleActive by rememberUpdatedState(
        state.selectedSubtitleId != null || state.customSubtitleLoaded != null,
    )
    // P10 (round 2): the zoom state and the pan, fresh inside the
    // long-lived Lane D loop — the pan bank restarts from live state
    // after a 500 ms gap, like the re-time bank below.
    val latestAspect by rememberUpdatedState(state.aspect)
    val latestVideoPan by rememberUpdatedState(state.videoPan)
    // Volume-gesture fix (Nov 2026): onVolume reads state.userVolume, a
    // snapshot — inside Lane C's never-restarted pointerInput(Unit) loop
    // the first composition's closure kept adding each frame's tiny delta
    // to the ORIGINAL volume, so a full swipe moved it ~1% and the
    // volume flickered instead of following the finger. latestOnVolume
    // keeps the base fresh; latestOnBrightness the same for safety
    // (brightness only worked by accident — it reads a live MutableState).
    val latestOnVolume by rememberUpdatedState(onVolume)
    val latestOnBrightness by rememberUpdatedState(onBrightness)
    val latestOnSubtitleHud by rememberUpdatedState(onSubtitleHud)
    val latestOnVerticalHudHold by rememberUpdatedState(onVerticalHudHold)
    // Batch8 research: pointerInput(Unit) lanes never restart, so
    // every callback must be read fresh — a stale first-composition
    // closure is a wrong-state bug waiting for a recomposition.
    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestControlsVisible by rememberUpdatedState(controlsVisible)
    val suppressNextTapToggle = remember { BooleanArray(1) }
    val latestOnScrubPreview by rememberUpdatedState(onScrubPreview)
    val latestOnScrubCommit by rememberUpdatedState(onScrubCommit)
    val latestOnScrubCancel by rememberUpdatedState(onScrubCancel)
    val latestHorizontal by rememberUpdatedState(horizontal)
    val latestOnBoostStart by rememberUpdatedState(onBoostStart)
    val latestOnBoostEnd by rememberUpdatedState(onBoostEnd)
    val latestBottomChromeVisible by rememberUpdatedState(bottomChromeVisible)
    /**
     * Stamp of the last confirmed two-finger tap. The two-finger lane below watches the
     * Initial pass, which every frame delivers before the Main pass the tap lane reads, so
     * by the time `detectTapGestures` decides an up was a tap this stamp is already set —
     * one two-finger tap rewinds, it does not also toggle the chrome. A stamp rather than
     * consumption: consuming the pointers here would silently kill pinch-to-zoom, which
     * needs the same two fingers.
     */
    val twoFingerStamp = remember { LongArray(1) }
    // Batch8 (3621): detectTransformGestures also fires for ONE finger.
    // A single-finger scrub across the subtitle strip therefore fed
    // Lane D's two-finger re-time ("Subtitle sync: +1.0s") while Lane C
    // scrubbed. Lane E (Initial pass) publishes the live pointer
    // count; Lane D stands down unless two fingers are really down.
    val pointerCount = remember { IntArray(1) }
    var paneSizeState by remember { mutableStateOf(IntSize.Zero) }
    val latestPaneSize by rememberUpdatedState(paneSizeState)
    // Boost release feedback: when a real boost ends, the same top
    // slider briefly shows the restored own speed, so release is as
    // visible as the hold. Only a boost that actually started
    // (state.boosting) earns the release word.
    var wasBoosting by remember { mutableStateOf(false) }
    var releaseSpeed by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(state.boosting) {
        if (state.boosting) {
            wasBoosting = true
            releaseSpeed = null
        } else if (wasBoosting) {
            wasBoosting = false
            releaseSpeed = state.speed
            delay(900)
            releaseSpeed = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { paneSizeState = it }
            // Lane E — two fingers down, still, together → the Ghost rewind. Reads only, never
            // consumes, so lanes A–D keep working exactly as they did.
            .pointerInput(horizontal) {
                if (horizontal) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 3487: bottom chrome owns its band (see exclusion).
                    val bottomChromePxE = if (latestBottomChromeVisible) {
                        with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                    } else {
                        0f
                    }
                    val inBottomChromeE = isInBottomChromeZone(
                        down.position.y, latestPaneSize.height.toFloat(), bottomChromePxE,
                    )
                    val origins = hashMapOf(down.id.value to down.position)
                    val slop = viewConfiguration.touchSlop
                    var sawSecondPointer = false
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // Both fingers in one frame counts, even if only one of them is a
                        // pointer we happened to see go down: index-then-thumb and a true
                        // simultaneous tap must behave the same.
                        if (event.changes.size >= 2) sawSecondPointer = true
                        pointerCount[0] = event.changes.count { it.pressed }
                        event.changes.filter { it.pressed }.forEach { change ->
                            val at = origins[change.id.value]
                            if (at == null) {
                                origins[change.id.value] = change.position
                                if (origins.size >= 2) sawSecondPointer = true
                            } else if (kotlin.math.abs(change.position.x - at.x) > slop ||
                                kotlin.math.abs(change.position.y - at.y) > slop
                            ) {
                                moved = true
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                    pointerCount[0] = 0
                    if (sawSecondPointer && !moved && !inBottomChromeE) {
                        when (val cmd = GestureMapper.onTwoFingerTap(latestSettings)) {
                            is TapCommand.SeekWithRipple -> {
                                twoFingerStamp[0] = System.nanoTime()
                                // PL-13: feedback only for a seek that
                                // landed, and only the honest clamped
                                // delta (near the start, less than asked).
                                val honest = honestSeekDeltaMs(
                                    latestDisplayPosition, latestDuration, cmd.deltaMs,
                                )
                                // Seek first (same frame paint):
                                // showRipple(0) after +10 accumulated
                                // to +10, so a refused seek lied.
                                if (honest == 0L) {
                                    vm.showRipple(cmd.zone, 0L)
                                } else if (vm.seekBy(honest)) {
                                    vm.showRipple(cmd.zone, honest)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
            // Lane A — taps: single → controls, double → ±10s ripple / play-pause, long → boost.
            // Zones read this lane's live layout size, never the
            // remembered pane size: after the movable player expands
            // portrait→landscape the remembered width can lag the
            // rotation, shrinking the left third so a left double-tap
            // read as centre (play/pause) while the right side still
            // seeked. size is the plane the finger actually touched.
            .pointerInput(horizontal) {
                if (horizontal) return@pointerInput
                detectTapGestures(
                    // 3889/3956: tap shows controls on DOWN, not after
                    // the double-tap wait — only the centre third did,
                    // so side taps felt dead, the tester tapped again,
                    // and the pair read as double-tap seek/play-pause.
                    // Anywhere (outside the bottom chrome band) shows
                    // at once while hidden; hiding still waits for the
                    // confirmed single tap so double-tap seek survives.
                    onPress = { offset ->
                        val bottomChromePx = if (latestBottomChromeVisible) {
                            with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                        } else {
                            0f
                        }
                        if (!latestControlsVisible &&
                            !isInBottomChromeZone(
                                offset.y, size.height.toFloat(), bottomChromePx,
                            ) &&
                            GestureMapper.onSingleTap(latestSettings) == TapCommand.ToggleControls
                        ) {
                            suppressNextTapToggle[0] = true
                            latestOnToggleControls()
                        }
                        tryAwaitRelease()
                    },
                    onTap = { offset ->
                        if (suppressNextTapToggle[0]) {
                            suppressNextTapToggle[0] = false
                            return@detectTapGestures
                        }
                        // 3487: a tap on the seekbar/control row is the
                        // chrome's, never a chrome toggle.
                        val bottomChromePx = if (latestBottomChromeVisible) {
                            with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                        } else {
                            0f
                        }
                        val inBottomChrome = isInBottomChromeZone(
                            offset.y, size.height.toFloat(), bottomChromePx,
                        )
                        val justRewound = System.nanoTime() - twoFingerStamp[0] < TWO_FINGER_TAP_GUARD_NS
                        if (!inBottomChrome && !justRewound &&
                            GestureMapper.onSingleTap(latestSettings) == TapCommand.ToggleControls
                        ) {
                            latestOnToggleControls()
                        }
                    },
                    onDoubleTap = { offset ->
                        // 3956: the onPress show set the suppress flag,
                        // but a double tap never fires onTap to clear
                        // it — the next genuine single tap was swallowed.
                        suppressNextTapToggle[0] = false
                        val bottomChromePx = if (latestBottomChromeVisible) {
                            with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                        } else {
                            0f
                        }
                        val inBottomChrome = isInBottomChromeZone(
                            offset.y, size.height.toFloat(), bottomChromePx,
                        )
                        when (val cmd = if (inBottomChrome) {
                            TapCommand.None
                        } else {
                            GestureMapper.onDoubleTap(offset.x, size.width.toFloat().coerceAtLeast(1f), latestSettings)
                        }) {
                            is TapCommand.SeekWithRipple -> {
                                // PL-13 + honest boundary: the
                                // semicircle accumulates what actually
                                // moved (+10/+20/+40 mid-file, less at
                                // the edge, 0 at the very edge — shown,
                                // not silently swallowed, and no seek
                                // is fired for a 0 that could reload).
                                val honest = honestSeekDeltaMs(
                                    latestDisplayPosition, latestDuration, cmd.deltaMs,
                                )
                                // Seek first (same frame paint):
                                // showRipple(0) after +10 accumulated
                                // to +10, so a refused seek lied.
                                if (honest == 0L) {
                                    vm.showRipple(cmd.zone, 0L)
                                } else if (vm.seekBy(honest)) {
                                    vm.showRipple(cmd.zone, honest)
                                }
                            }
                            TapCommand.TogglePlayPause -> vm.togglePlayPause()
                            TapCommand.ToggleControls -> latestOnToggleControls()
                            else -> Unit
                        }
                    },
                    onLongPress = { offset ->
                        suppressNextTapToggle[0] = false
                        val bottomChromePx = if (latestBottomChromeVisible) {
                            with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                        } else {
                            0f
                        }
                        if (!isInBottomChromeZone(offset.y, size.height.toFloat(), bottomChromePx) &&
                            GestureMapper.onLongPress(offset.x, size.width.toFloat().coerceAtLeast(1f), latestSettings)
                        ) {
                            latestOnBoostStart()
                        }
                    },
                )
            }
            // Lane B — any gesture *release* restores boosted speed (MX boost semantics)
            .pointerInput(horizontal) {
                if (horizontal) return@pointerInput
                awaitEachGesture {
                    try {
                        awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes.none { it.pressed }) break
                        }
                    } finally {
                        latestOnBoostEnd()
                    }
                }
            }
            // Lane C — drags: vertical = volume (left half) / brightness (right half);
            //           horizontal = scrub preview+commit. A vertical drag that starts on
            //           the subtitle strip moves the subtitle seat instead (MX idea #5),
            //           and a quick flick there jumps a subtitle line.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // The plane the finger actually touched, read live
                    // at the down — the remembered pane size can lag a
                    // movable expand/collapse by a frame, and a stale
                    // width put the first post-expand drag in the
                    // wrong half (brightness read as volume) while a
                    // stale height mis-scaled the swipe. Lane A
                    // already reads size live for the same reason.
                    val paneSize = size
                    val startX = down.position.x
                    val startY = down.position.y
                    var lastY = startY
                    var axis: DominantAxis = DominantAxis.NONE
                    val zone = dragHalfZone(startX, paneSize.width.toFloat())
                    // 3487: the seekbar/bottom chrome band is excluded
                    // from the subtitle strip and from this lane
                    // entirely while the chrome is visible — a scrubber
                    // drag must seek, never re-time subtitles (+0.5s)
                    // or preview a gesture scrub.
                    val bottomChromePx = if (latestBottomChromeVisible) {
                        with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                    } else {
                        0f
                    }
                    val inBottomChrome = isInBottomChromeZone(
                        startY, paneSize.height.toFloat(), bottomChromePx,
                    )
                    val inSubtitleZone = latestSubtitleActive && !inBottomChrome && isInSubtitleZone(
                        startX,
                        startY,
                        paneSize.width.toFloat(),
                        paneSize.height.toFloat(),
                        excludedBottomPx = bottomChromePx,
                    )
                    // The flick classifier needs the drag's own clock and travel, and the
                    // seat it started from — the live move is undone on a flick, so the
                    // seat never drifts from a gesture that meant "next line".
                    val subtitleDragStartMs = System.currentTimeMillis()
                    val subtitleStartFraction = latestSubtitle.bottomFraction
                    var subtitleTotalDy = 0f
                    // The seat accumulates locally per event: the fresh-state read can lag
                    // recomposition by a frame, and adding each delta to a stale base would
                    // drop most of the drag. The local sum is the truth; the VM is told it.
                    var subtitleSeat = subtitleStartFraction
                    // Hate-audit H5: the screen edges belong to Android's back
                    // gesture — a drag that starts inside the edge dead zone
                    // is the system gesture, not a scrub. PL-19 (player
                    // polish): the old code gated the VERTICAL branch on
                    // this, which killed the left-edge volume swipe (a
                    // swipe starting at the extreme left edge is inside
                    // the zone) while the right-edge brightness swipe
                    // worked — its tester started inboard, in the
                    // pillarbox bar. (Volume LEFT, brightness RIGHT.)
                    // The back gesture is horizontal, so the dead zone
                    // gates the horizontal branch only; a vertical drag
                    // from the edge is a brightness/volume change, never a
                    // back swipe.
                    val edgeDeadZonePx = with(density) { EDGE_DEAD_ZONE_DP.dp.toPx() }
                    val inEdgeDeadZone = isInEdgeDeadZone(
                        startX,
                        paneSize.width.toFloat(),
                        edgeDeadZonePx,
                    )
                    val basePosition = latestPosition
                    var scrubTarget: Long? = null
                    var releasedNormally = false
                    var hudHeld = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes.count { it.pressed } > 1) break
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                // Cancel = cancel: a cancelled pointer
                                // also reports !pressed, but it must
                                // clear the scrub preview, never commit.
                                releasedNormally = event.type == PointerEventType.Release
                                break
                            }
                            // B3634: separate pointerInput lanes — the tap
                            // lane consuming the down must not starve this
                            // drag lane (volume/brightness showed no HUD).
                            // Bottom-chrome exclusion above is the guard.
                            val totalDx = change.position.x - startX
                            val dy = change.position.y - lastY
                            lastY = change.position.y
                            val totalDy = lastY - startY
                            // Travel before the axis commits is real
                            // finger travel: the committing event must
                            // apply ALL of it, not just its own frame
                            // delta, or every volume/brightness swipe
                            // starts with a touch-slop-sized dead zone
                            // and a short swipe barely moves the level.
                            var effectiveDy = dy
                            if (axis == DominantAxis.NONE) {
                                axis = dominantAxis(totalDx, totalDy, viewConfiguration.touchSlop)
                                // A committed drag is not a tap: clear
                                // any stale tap-suppress it would eat.
                                if (axis != DominantAxis.NONE) suppressNextTapToggle[0] = false
                                if (axis == DominantAxis.VERTICAL) {
                                    effectiveDy = totalDy
                                    if (!inBottomChrome && !latestSettings.lockGestures) {
                                        hudHeld = true
                                        latestOnVerticalHudHold(true)
                                    }
                                }
                            }
                            when (axis) {
                                DominantAxis.VERTICAL -> if (!inBottomChrome) {
                                    if (inSubtitleZone && !latestSettings.lockGestures) {
                                        subtitleTotalDy = totalDy
                                        val fraction = subtitleMoveFraction(effectiveDy, paneSize.height.toFloat())
                                        subtitleSeat = (subtitleSeat + fraction).coerceIn(0f, 0.4f)
                                        vm.setSubtitleBottomFraction(subtitleSeat)
                                        latestOnSubtitleHud(SubtitleHudValue.Position((subtitleSeat * 100).toInt()))
                                    } else {
                                        when (val cmd = GestureMapper.onVerticalDrag(zone, effectiveDy, paneSize.height.toFloat(), latestSettings)) {
                                            is DragCommand.BrightnessDelta -> latestOnBrightness(cmd.fractionPerSwipe)
                                            is DragCommand.VolumeDelta -> latestOnVolume(cmd.fractionPerSwipe)
                                            else -> Unit
                                        }
                                    }
                                }
                                DominantAxis.HORIZONTAL ->
                                    // PL-19: the edge dead zone gates the
                                    // horizontal branch — the back gesture is
                                    // horizontal, so a scrub starting at the
                                    // extreme edge is the system gesture. The
                                    // vertical branch is ungated (see H5
                                    // above): a volume swipe from the left
                                    // edge (brightness from the right) must
                                    // reach the gesture.
                                    if (!inEdgeDeadZone && !inBottomChrome) {
                                        when (val cmd = GestureMapper.onHorizontalScrub(basePosition, totalDx, paneSize.width.toFloat(), latestDuration, latestSettings)) {
                                            is DragCommand.ScrubTarget -> {
                                                scrubTarget = cmd.targetMs
                                                latestOnScrubPreview(cmd.targetMs)
                                            }
                                            else -> Unit
                                        }
                                    }
                                DominantAxis.NONE -> Unit
                            }
                            // Consume only once committed to an axis; in
                            // the chrome band never (seekbar owns it).
                            if (!inBottomChrome && axis != DominantAxis.NONE) change.consume()
                        }
                    } finally {
                        if (hudHeld) latestOnVerticalHudHold(false)
                        suppressNextTapToggle[0] = false
                        if (axis == DominantAxis.HORIZONTAL) {
                            // Commit only on release; cancel/second
                            // finger clears the preview, never seeks.
                            if (releasedNormally) {
                                scrubTarget?.let { latestOnScrubCommit(it) }
                            } else if (scrubTarget != null) {
                                latestOnScrubCancel()
                            }
                        }
                        if (releasedNormally && axis == DominantAxis.VERTICAL && inSubtitleZone && !latestSettings.lockGestures) {
                            val durationMs = System.currentTimeMillis() - subtitleDragStartMs
                            if (isSubtitleFling(durationMs, subtitleTotalDy)) {
                                // Undo the live move first, then jump: up = next line, down =
                                // previous. With no overlay file the jump itself says so out
                                // loud (the VM message); the pill only shows when a line was
                                // actually jumped to.
                                vm.setSubtitleBottomFraction(subtitleStartFraction)
                                val next = subtitleTotalDy < 0f
                                vm.jumpSubtitleLine(next)
                                if (latestCustomSubtitleLoaded != null) {
                                    latestOnSubtitleHud(SubtitleHudValue.LineJump(next))
                                }
                            }
                        }
                    }
                }
            }
            // Lane D — pinch: expand → ZOOM, squeeze → FIT (mode mapping per PLAYER_SPEC §2.1).
            //           On the subtitle strip the same two fingers work on the subtitles
            //           instead (MX idea #5): a pinch resizes them live, a mostly-horizontal
            //           two-finger swipe re-times them a coarse step per 10% of width.
            .pointerInput(horizontal) {
                if (horizontal) return@pointerInput
                // The re-time banks sub-step travel across transform callbacks; a gap over
                // half a second means a new gesture, and the bank starts over. The size
                // banks the same way, for the same frame-lag reason as the Lane C seat.
                // P10 (round 2): the video pan banks the same way — the bank restarts
                // from live state after the same gap, so a pan that left ZOOM (and was
                // reset by setAspect) never resumes from a stale sum.
                var retimeAccumPx = 0f
                var lastTransformMs = 0L
                var subtitleBaseSize = 0
                var subtitleSize = 0
                var videoPanAccum = Offset.Zero
                // Pan preserved across a pinch out/in cycle: leaving ZOOM
                // resets the live pan in the VM, so the lane banks it
                // here and restores it on the next pinch back to ZOOM
                // instead of erasing the viewer's framing.
                var savedPan = Offset.Zero
                var transformInSubtitleZone: Boolean? = null
                var cumulativeZoom = 1f
                var pinchEmitted = false
                detectTransformGestures { centroid, pan, zoom, _ ->
                    // Batch8: one finger is Lane C's scrub/volume, never
                    // a transform — see pointerCount above.
                    if (pointerCount[0] < 2) return@detectTransformGestures
                    val paneSize = latestPaneSize
                    if (paneSize.width <= 0 || paneSize.height <= 0) return@detectTransformGestures
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastTransformMs > 500L) {
                        transformInSubtitleZone = null
                        retimeAccumPx = 0f
                        subtitleBaseSize = latestSubtitle.sizePercent
                        subtitleSize = subtitleBaseSize
                        // In ZOOM the live pan is truth; outside it the
                        // banked pan is, ready to restore on pinch-out.
                        videoPanAccum = if (latestAspect == AspectMode.ZOOM) {
                            latestVideoPan
                        } else {
                            savedPan
                        }
                        cumulativeZoom = 1f
                        pinchEmitted = false
                    }
                    cumulativeZoom *= zoom
                    lastTransformMs = nowMs
                    // 3487: a transform starting on the seekbar/bottom
                    // chrome is the chrome's drag, not a subtitle
                    // re-time/size gesture — stand down entirely.
                    val bottomChromePx = if (latestBottomChromeVisible) {
                        with(density) { bottomChromeExclusionDp(latestHorizontal).dp.toPx() }
                    } else {
                        0f
                    }
                    if (isInBottomChromeZone(centroid.y, paneSize.height.toFloat(), bottomChromePx)) {
                        return@detectTransformGestures
                    }
                    val inSubtitle = latestSubtitleActive && (transformInSubtitleZone ?: isInSubtitleZone(
                        centroid.x, centroid.y,
                        paneSize.width.toFloat(), paneSize.height.toFloat(),
                        excludedBottomPx = bottomChromePx,
                    ).also { transformInSubtitleZone = it })
                    if (inSubtitle && !latestSettings.lockGestures) {
                        // Cumulative size: a slow pinch's per-frame zoom
                        // rounds to zero alone; the product since the
                        // gesture started moves the size honestly.
                        val targetSize = subtitleSizeForCumulative(subtitleBaseSize, cumulativeZoom)
                        if (targetSize != subtitleSize) {
                            subtitleSize = targetSize
                            vm.setSubtitleSettings(latestSubtitle.copy(sizePercent = subtitleSize))
                            latestOnSubtitleHud(SubtitleHudValue.Size(subtitleSize))
                        }
                        if (kotlin.math.abs(zoom - 1f) <= 0.02f) {
                            retimeAccumPx += pan.x
                            val steps = subtitleRetimeSteps(retimeAccumPx, paneSize.width.toFloat())
                            if (steps != 0) {
                                val nextDelay = SubtitleOffset.clamp(
                                    latestSubtitle.delayMs + steps * SubtitleOffset.COARSE_STEP_MS,
                                )
                                vm.setSubtitleOffset(nextDelay)
                                latestOnSubtitleHud(SubtitleHudValue.Delay(nextDelay))
                                retimeAccumPx -= steps * 0.10f * paneSize.width
                            }
                        }
                        return@detectTransformGestures
                    }
                    // While zoomed, two fingers drag the picture. The
                    // pan is a fraction of the pane, clamped to ±0.25,
                    // so it can be dragged but never lost. Every pan
                    // write also banks savedPan, so a pinch that leaves
                    // ZOOM (VM resets the live pan) does not erase the
                    // framing — pinch back out and it returns. Locked:
                    // no pan, like no pinch.
                    if (latestAspect == AspectMode.ZOOM && !latestSettings.lockGestures) {
                        if (pan.x != 0f || pan.y != 0f) {
                            videoPanAccum = clampVideoPan(
                                videoPanAccum + Offset(
                                    x = pan.x / paneSize.width.toFloat(),
                                    y = pan.y / paneSize.height.toFloat(),
                                ),
                            )
                            savedPan = videoPanAccum
                            vm.setVideoPan(videoPanAccum)
                        }
                    }
                    // Cumulative from gesture start, once (pinchCause):
                    // per-callback thresholds missed slow pinches and
                    // flooded feedback inside one fast pinch.
                    val cause = pinchCause(cumulativeZoom, pinchEmitted)
                    if (cause.isNotEmpty()) pinchEmitted = true
                    when (GestureMapper.onPinch(cause, latestSettings)) {
                        // One narrator: the big centre word, same as the
                        // aspect button. No snackbar ("tap Fit to
                        // reset" named a chip that no longer exists).
                        PinchCommand.ZoomFill -> {
                            vm.setAspect(AspectMode.ZOOM)
                            if (savedPan != Offset.Zero) vm.setVideoPan(savedPan)
                            videoPanAccum = savedPan
                            AspectFeedback.show(AspectMode.ZOOM)
                        }
                        PinchCommand.ZoomFit -> {
                            savedPan = videoPanAccum
                            vm.setAspect(AspectMode.FIT)
                            AspectFeedback.show(AspectMode.FIT)
                        }
                        else -> Unit
                    }
                }
            },
    ) {
        // One aspect narrator (big centre word) and one boost seat
        // (top slider/label), composed here because the gesture plane
        // is always on screen while the chrome auto-hides. Neither is
        // clickable, so taps pass to the lanes above.
        AspectCentreWord()
        BoostBadge(
            speed = if (state.boosting) boostSpeedFor(state.speed) else releaseSpeed,
            released = !state.boosting,
        )
    }
}
