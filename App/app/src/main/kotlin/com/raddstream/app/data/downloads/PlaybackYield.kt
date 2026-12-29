package com.raddstream.app.data.downloads

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Downloads/seed yield while the player is buffering (30 Dec 2026).
 *
 * Seed STARTS were already gated (BingePreloader, the service's
 * pending-seed gate, the next-episode preload), but work already
 * running — a device download, a keep, an ahead-of-playhead seed —
 * kept pulling at full speed through a stall, competing with the
 * very fetch the viewer was waiting on. On the slow links this app
 * targets that is the difference between a 3 s rebuffer and a 30 s
 * one: the download and the player split a link that can barely
 * feed the player alone.
 *
 * The yield is bounded per buffering EPISODE: at most
 * [MAX_YIELD_MS] of waiting, then downloads resume even if the
 * player is still buffering. A dead host must not starve a download
 * forever, and a buffering episode that outlives the cap is a
 * failover problem, not a bandwidth-sharing one. The next episode
 * (buffering clears, then starts again) yields afresh.
 *
 * Pure policy + one process gate, the [ProbePlaybackGate] shape:
 * PlaybackService is the only writer (it owns the player state),
 * every transfer engine reads between chunks/segments, and
 * [SharedDownloadGate] refuses NEW claims while yielding so a queued
 * title cannot start into a stall. A claim already held is never
 * refused — the running transfer yields between chunks instead of
 * being cancelled, so no journal/state churn.
 */
object PlaybackYieldPolicy {
    /** Longest one buffering episode may hold downloads back. */
    const val MAX_YIELD_MS: Long = 15_000L

    /** Poll cadence while waiting out a stall. */
    const val POLL_MS: Long = 250L

    /**
     * True while downloads should wait: buffering, with a known
     * episode start, inside the cap. A backwards clock yields (the
     * episode just started by the only reading we have); an unknown
     * start never yields (nothing proved a stall).
     */
    fun shouldYield(buffering: Boolean, sinceMs: Long?, nowMs: Long): Boolean {
        if (!buffering || sinceMs == null) return false
        val elapsed = nowMs - sinceMs
        return elapsed < 0L || elapsed < MAX_YIELD_MS
    }

    /** Milliseconds of yield left in this episode; 0 when not yielding. */
    fun yieldRemainingMs(buffering: Boolean, sinceMs: Long?, nowMs: Long): Long {
        if (!shouldYield(buffering, sinceMs, nowMs)) return 0L
        val elapsed = (nowMs - sinceMs!!).coerceAtLeast(0L)
        return (MAX_YIELD_MS - elapsed).coerceAtLeast(0L)
    }
}

/**
 * Process gate for the yield above. Monotonic nanoTime clock, so no
 * Android dependency and no wall-clock jumps. [setBuffering] is
 * idempotent per episode: repeated BUFFERING reports never restart
 * the cap clock (that would let a flapping stall hold downloads
 * forever), and clearing wakes both download queues at once.
 */
object PlaybackBufferingGate {
    @Volatile
    private var bufferingSinceMs: Long? = null

    @Volatile
    private var capWakePending: Boolean = false

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    /** True while a buffering episode is inside its yield cap. */
    fun isYielding(nowMs: Long = nowMs()): Boolean =
        PlaybackYieldPolicy.shouldYield(bufferingSinceMs != null, bufferingSinceMs, nowMs)

    /** True while the player reports buffering, cap or no cap. */
    fun isBuffering(): Boolean = bufferingSinceMs != null

    /**
     * Publish the player's buffering truth. Starting an episode arms
     * the cap clock once; ending one clears it and wakes the queued
     * downloads the gate held back.
     */
    fun setBuffering(buffering: Boolean, nowMs: Long = nowMs()) {
        if (buffering) {
            if (bufferingSinceMs == null) {
                bufferingSinceMs = nowMs
                capWakePending = true
            }
        } else if (bufferingSinceMs != null) {
            bufferingSinceMs = null
            capWakePending = false
            SharedDownloadGate.wakeAll()
        }
    }

    /**
     * One-shot: true exactly once when a still-buffering episode
     * crosses the cap, so the service ticker can wake queued claims
     * the gate refused. Running transfers need no wake — their
     * [awaitYield] returns at the cap by itself.
     */
    fun consumeCapExpiryWake(nowMs: Long = nowMs()): Boolean {
        val since = bufferingSinceMs ?: return false
        if (!capWakePending) return false
        if (PlaybackYieldPolicy.shouldYield(true, since, nowMs)) return false
        capWakePending = false
        return true
    }

    /**
     * Wait out the current yield, if any. Returns at once when not
     * yielding; otherwise polls until buffering ends or the episode
     * cap is spent. Cancellation (user pause) exits immediately —
     * a paused download must never sit in this wait holding its job.
     */
    suspend fun awaitYield() {
        while (isYielding()) {
            currentCoroutineContext().ensureActive()
            delay(PlaybackYieldPolicy.POLL_MS)
        }
    }

    /** Test/process teardown: no episode, no pending wake. */
    fun reset() {
        bufferingSinceMs = null
        capWakePending = false
    }
}
