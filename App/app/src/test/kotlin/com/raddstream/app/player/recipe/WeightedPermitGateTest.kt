package com.raddstream.app.player.recipe

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightedPermitGateTest {
    @Test
    fun threeMobileWeightsTwoEnterThirdWaitsHoldingNothing() = runTest {
        val gate = WeightedPermitGate(6)
        gate.acquire(3)
        gate.acquire(3)
        val third = async { gate.acquire(3) }
        delay(50)
        assertTrue(third.isActive)
        assertEquals(0, gate.availableSnapshot())
        assertEquals(1, gate.queueDepth())
        gate.release(3)
        withTimeout(1000) { third.await() }
        assertEquals(0, gate.availableSnapshot())
    }

    @Test
    fun cancelWhileWaitingRemovesWaiterPermitsUnchanged() = runTest {
        val gate = WeightedPermitGate(6)
        gate.acquire(6)
        val waiter = async { gate.acquire(2) }
        delay(50)
        waiter.cancel()
        delay(50)
        assertEquals(0, gate.availableSnapshot())
        assertEquals(0, gate.queueDepth())
        gate.release(6)
        assertEquals(6, gate.availableSnapshot())
        withTimeout(1000) { gate.acquire(2) }
        assertEquals(4, gate.availableSnapshot())
    }

    @Test
    fun fifoNoOvertaking() = runTest {
        val gate = WeightedPermitGate(6)
        gate.acquire(4)
        val order = mutableListOf<String>()
        val big = async { gate.acquire(3); order.add("big") }
        delay(30)
        val small = async { gate.acquire(2); order.add("small") }
        delay(50)
        // small (2) fits in available 2 but must not overtake big (3).
        assertTrue(order.isEmpty())
        gate.release(4)
        withTimeout(1000) { big.await(); small.await() }
        assertEquals(listOf("big", "small"), order)
    }
}
