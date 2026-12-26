package com.raddstream.app.player.recipe

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * All-or-none weighted permit gate (26 Dec 2026 press-deadlock fix).
 * Old code acquired Semaphore permits one-by-one: three mobile
 * titles (weight 3, capacity 6) could each hold 2 and wait forever
 * for a third nobody releases; press waiters were never cancelled
 * by queue supersede, so the stall was permanent. Here a waiter
 * holds ZERO permits until its full weight is granted at once,
 * strict FIFO so visible-first order is preserved.
 */
class WeightedPermitGate(private val capacity: Int = 6) {
    private class Waiter(val weight: Int) {
        val deferred = CompletableDeferred<Unit>()
        var granted = false
    }

    private val mutex = Mutex()
    private var available = capacity
    private val queue = ArrayDeque<Waiter>()

    suspend fun acquire(weight: Int) {
        require(weight in 1..capacity) { "weight $weight outside 1..$capacity" }
        val waiter = mutex.withLock {
            if (queue.isEmpty() && available >= weight) {
                available -= weight
                return
            }
            Waiter(weight).also { queue.addLast(it) }
        }
        try {
            waiter.deferred.await()
        } catch (e: CancellationException) {
            mutex.withLock {
                if (waiter.granted) {
                    // Grant raced with cancel: return weight exactly once.
                    available += waiter.weight
                    grantLocked()
                } else {
                    queue.remove(waiter)
                }
            }
            throw e
        }
    }

    suspend fun release(weight: Int) {
        mutex.withLock {
            available += weight
            grantLocked()
        }
    }

    private fun grantLocked() {
        while (true) {
            val head = queue.firstOrNull() ?: return
            if (available < head.weight) return
            queue.removeFirst()
            available -= head.weight
            head.granted = true
            head.deferred.complete(Unit)
        }
    }

    suspend fun availableSnapshot(): Int = mutex.withLock { available }
    suspend fun queueDepth(): Int = mutex.withLock { queue.size }
}
