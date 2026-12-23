package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Owner user-behavior rule (23 Dec 2026): easy, not more things.
 * The Downloads row is poster + big percent + speed + icons; these
 * pin the only two numbers the row paints.
 */
class DownloadsSimpleRowTest {

    @Test
    fun percentIsTheBigNumber() {
        assertEquals("45%", simplePercentText(45))
        assertEquals("0%", simplePercentText(0))
        assertEquals("…", simplePercentText(null))
    }

    @Test
    fun speedIsOneShortToken() {
        assertEquals("12.0 MB/s", simpleSpeedText(12_000_000L, stalled = false))
        assertEquals("850 KB/s", simpleSpeedText(850_000L, stalled = false))
        assertEquals("Stopped", simpleSpeedText(0L, stalled = true))
        assertEquals("…", simpleSpeedText(0L, stalled = false))
    }
}
