package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane 8: Next seed fires once, defers honestly, Prev keeps identity. */
class Lane8NextPrevPreloadTest {

    @Test
    fun `deferred seed waits out cooldown then retries`() {
        val planner = BingePrefetchPlanner()
        assertTrue(
            planner.tick(600_000L, 1_000_000L, true, "next", nowMs = 1_000L)
                is BingePreloadDecision.PrefetchNextHead,
        )
        planner.release("next", nowMs = 1_000L)
        // Next progress ticks must not re-probe in a loop.
        assertEquals(
            BingePreloadDecision.Idle(BingeSkipReason.CURRENT_NOT_READY),
            planner.tick(601_000L, 1_000_000L, true, "next", nowMs = 2_000L),
        )
        assertTrue(
            planner.tick(
                620_000L, 1_000_000L, true, "next",
                nowMs = 1_000L + BingePrefetchPlanner.DEFER_COOLDOWN_MS,
            ) is BingePreloadDecision.PrefetchNextHead,
        )
    }

    @Test
    fun `release clears a premature success mark`() {
        val planner = BingePrefetchPlanner()
        planner.tick(900_000L, 1_000_000L, true, "next")
        planner.markSuccess("next")
        planner.release("next")
        assertTrue(planner.alreadyRequested().isEmpty())
        assertTrue(
            planner.tick(900_000L, 1_000_000L, true, "next")
                is BingePreloadDecision.PrefetchNextHead,
        )
    }

    @Test
    fun `one shared seed claim for VM and service`() {
        val store = PlayerSessionStore()
        assertTrue(store.claimNextPreload("ep2"))
        assertFalse(store.claimNextPreload("ep2"))
        assertFalse(store.claimNextPreload("  "))
        // Failure/deferral releases so the other owner can retry.
        store.releaseNextPreloadClaim("ep2")
        assertTrue(store.claimNextPreload("ep2"))
        assertTrue(store.claimNextPreload("ep3"))
    }
}
