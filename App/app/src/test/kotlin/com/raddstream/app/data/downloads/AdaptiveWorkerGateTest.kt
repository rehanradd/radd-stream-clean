package com.raddstream.app.data.downloads

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B speed (2 Jan 2027): the worker gate parks waiters and
 * wakes them on release/adjust instead of polling every 50 ms per
 * chunk handoff. Cap, wake-on-adjust, and cancelled-waiter
 * behaviour are pinned here; the rate window is 1 s.
 */
class AdaptiveWorkerGateTest {

    @Test
    fun capRespectedAndAllComplete() = runBlocking {
        val gate = AdaptiveWorkerGate(initial = 2, maxWorkers = 8)
        val running = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val jobs = (1..6).map {
            async {
                gate.withSlot {
                    val now = running.incrementAndGet()
                    peak.updateAndGet { maxOf(it, now) }
                    delay(30)
                    running.decrementAndGet()
                }
            }
        }
        withTimeout(5_000) { jobs.forEach { it.await() } }
        assertTrue("peak ${peak.get()} over cap 2", peak.get() <= 2)
    }

    @Test
    fun adjustUpWakesWaiterWhileHolderStillRuns() = runBlocking {
        val gate = AdaptiveWorkerGate(initial = 1, maxWorkers = 8)
        val holderRelease = CompletableDeferred<Unit>()
        val holder = async { gate.withSlot { holderRelease.await() } }
        delay(50)
        val waiterRan = CompletableDeferred<Unit>()
        val waiter = async { gate.withSlot { waiterRan.complete(Unit) } }
        delay(50)
        assertTrue(!waiterRan.isCompleted)
        gate.adjust(2)
        withTimeout(2_000) { waiterRan.await() }
        holderRelease.complete(Unit)
        withTimeout(2_000) { holder.await(); waiter.await() }
    }

    @Test
    fun cancelledWaiterDoesNotConsumeSlot() = runBlocking {
        val gate = AdaptiveWorkerGate(initial = 1, maxWorkers = 8)
        val holderRelease = CompletableDeferred<Unit>()
        val holder = async { gate.withSlot { holderRelease.await() } }
        delay(50)
        val waiter = async { gate.withSlot { } }
        delay(50)
        waiter.cancel()
        holderRelease.complete(Unit)
        withTimeout(2_000) { holder.await() }
        // Slot is free again: a fresh task runs at once.
        withTimeout(2_000) { gate.withSlot { } }
        assertEquals(1, gate.current)
    }

    @Test
    fun rateTrackerWindowsAtOneSecond() {
        val tracker = AdaptiveRateTracker(startBytes = 0L)
        val t0 = System.currentTimeMillis()
        assertNull(tracker.sample(500_000L, nowMs = t0 + 500L))
        val rate = tracker.sample(2_000_000L, nowMs = t0 + 1_000L)
        assertTrue("rate $rate", rate != null && rate in 1_900_000L..2_000_000L)
    }
}
