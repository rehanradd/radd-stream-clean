package com.raddstream.app.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHorizontalEndedTest {
    @Test
    fun `ended overlay landscape only`() {
        assertFalse(endedOverlayVisible(true, true, false, false))
        assertTrue(endedOverlayVisible(false, true, false, false))
        assertFalse(endedOverlayVisible(false, false, false, false))
        assertFalse(endedOverlayVisible(false, true, true, false))
        assertFalse(endedOverlayVisible(false, true, false, true))
    }
}
