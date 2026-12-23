package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualQualityFallbackPolicyTest {
    @Test fun missing1080ShiftsTo720() {
        assertEquals("720p", ManualQualityFallbackPolicy.nextLower("1080p", listOf("720p", "480p")))
    }
    @Test fun chainIsStrictlyLowerAndEnds() {
        assertEquals(listOf("720p", "540p", "480p"),
            ManualQualityFallbackPolicy.lowerBandsDescending("1080p", listOf("480p", "1080p", "540p", "720p", "720p")))
        assertNull(ManualQualityFallbackPolicy.nextLower("480p", listOf("480p", "720p")))
    }
    @Test fun unknownBandNeverGuesses() {
        assertNull(ManualQualityFallbackPolicy.nextLower("unknown", listOf("720p")))
    }
    @Test fun shortLimitAndPlainMessage() {
        assertTrue(ManualQualityFallbackPolicy.STEP_DOWN_AFTER_MS in 4_000L..10_000L)
        assertEquals("1080p not available, playing 720p",
            ManualQualityFallbackPolicy.message("1080p", "720p"))
    }
}
