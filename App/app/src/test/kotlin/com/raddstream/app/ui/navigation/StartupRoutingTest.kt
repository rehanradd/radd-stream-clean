package com.raddstream.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

/** Fresh start (25 Dec 2026): splash, then Home directly — always. */
class StartupRoutingTest {

    @Test
    fun `fresh install with unanswered watch choice goes Home`() {
        assertEquals(StartDestination.Home, resolveStartDestination(regionUnanswered = true))
    }

    @Test
    fun `returning install goes Home`() {
        assertEquals(StartDestination.Home, resolveStartDestination(regionUnanswered = false))
    }

    @Test
    fun `no input still goes Home`() {
        assertEquals(StartDestination.Home, resolveStartDestination())
    }
}
