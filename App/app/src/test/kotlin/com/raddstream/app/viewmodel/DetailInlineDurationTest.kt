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

    @Test
    fun `absurd guide and title runtime are unknown not painted`() {
        assertEquals(0L, detailInlineDurationMs(null, null, 1, 1, 9999))
        assertEquals(0L, detailInlineDurationMs(null, 60, 1, null, null))
        assertEquals(51 * 60_000L, detailInlineDurationMs(null, null, 1, 51, 9999))
    }

    @Test
    fun `poster total uses selected episode guide before title runtime`() {
        // Series preview not resolved yet: guide runtime must paint,
        // never --:-- while the episode runtime is known.
        assertEquals(32 * 60_000L, detailPosterDurationMs(0L, null, 32, null))
        assertEquals(32 * 60_000L, detailPosterDurationMs(0L, 0L, 32, 120))
        // Banked/preview truth wins over catalog metadata.
        assertEquals(1_900_000L, detailPosterDurationMs(1_900_000L, 2_000_000L, 32, 120))
        assertEquals(2_000_000L, detailPosterDurationMs(0L, 2_000_000L, 32, 120))
        assertEquals(0L, detailPosterDurationMs(0L, null, null, null))
    }
}
