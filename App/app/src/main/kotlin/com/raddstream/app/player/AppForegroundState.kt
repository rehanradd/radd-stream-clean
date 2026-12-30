package com.raddstream.app.player

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App foreground as plain state, PipModeState-style.
 * RaddStreamApplication's already-registered
 * ActivityLifecycleCallbacks are the ONLY writer: started count
 * up on onActivityStarted, down on onActivityStopped, foreground
 * while the count is above zero.
 *
 * Started (not resumed) is the right edge: an activity in
 * picture-in-picture is paused but still started, and its surface
 * is on screen, so PiP counts as foreground. Background and
 * screen-off both stop the activity, so neither counts. A
 * rotation may dip the count to zero between the old activity
 * stopping and the new one starting; readers treat that as a
 * brief "nobody watching" and simply wait a tick, which is the
 * safe direction.
 *
 * The one reader today is PlaybackService's voice-without-video
 * freeze gate: background/screen-off listening renders no frames
 * by design, so a stale frame clock there is healthy audio, not
 * a freeze.
 */
object AppForegroundState {
    private val startedCount = AtomicInteger(0)
    private val _foreground = MutableStateFlow(false)
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    fun onActivityStarted() {
        _foreground.value = startedCount.incrementAndGet() > 0
    }

    fun onActivityStopped() {
        // Floor at zero: a stop with no matching start (a missed
        // callback, a recreated process) must not push the count
        // negative and hide the next real start.
        _foreground.value =
            startedCount.updateAndGet { (it - 1).coerceAtLeast(0) } > 0
    }

    /** Tests only: back to the process-start truth. */
    internal fun resetForTest() {
        startedCount.set(0)
        _foreground.value = false
    }
}
