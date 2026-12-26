package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailInlineDurationTest {
    @Test
    fun `recipe duration wins then expected guide post`() {
        assertEquals(3_600_000L, detailInlineDurationMs(3600, 3500, 0, 51, 120))
        assertEquals(3_500_000L, detailInlineDurationMs(null, 3500, 1, 51, 120))
        assertEquals(51 * 60_000L, detailInlineDurationMs(null, null, 1, 51, 120))
        assertEquals(120 * 60_000L, detailInlineDurationMs(null, null, 1, null, 120))
        assertEquals(0L, detailInlineDurationMs(null, null, 1, null, null))
    }

    @Test
    fun `wrong tier recipe duration never paints`() {
        assertEquals(3_500_000L, detailInlineDurationMs(9000, 3500, 2, 51, 120))
    }
}
