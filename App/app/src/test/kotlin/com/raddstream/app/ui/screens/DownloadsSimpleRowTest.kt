package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner user-behavior rule (23 Dec 2026): easy, not more things.
 * The Downloads row is poster + big percent + speed + time left +
 * icons; these pin the only numbers the row paints.
 */
class DownloadsSimpleRowTest {

    @Test
    fun percentIsTheBigNumber() {
        assertEquals("45%", simplePercentText(45))
        assertEquals("0%", simplePercentText(0))
        assertEquals("Starting", simplePercentText(null))
    }

    @Test
    fun speedIsOneShortToken() {
        assertEquals("12.0 MB/s", simpleSpeedText(12_000_000L, stalled = false))
        assertEquals("850 KB/s", simpleSpeedText(850_000L, stalled = false))
        assertEquals("Stopped", simpleSpeedText(0L, stalled = true))
        assertEquals("Waiting", simpleSpeedText(0L, stalled = false))
    }

    @Test
    fun timeLeftIsShortAndHonest() {
        assertEquals("4 min left", simpleEtaText(240L, stalled = false))
        assertEquals("30 sec left", simpleEtaText(30L, stalled = false))
        assertEquals("almost done", simpleEtaText(0L, stalled = false))
        // Unknown or stopped: no made-up time.
        assertNull(simpleEtaText(null, stalled = false))
        assertNull(simpleEtaText(240L, stalled = true))
    }
}
