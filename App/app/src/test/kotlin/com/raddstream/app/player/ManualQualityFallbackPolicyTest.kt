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
    @Test fun blackSameHandleBandChangeRemints() {
        // Stranger: Auto 1080 black -> manual 720 same handle.
        assertTrue(ManualQualityFallbackPolicy.shouldRemintSameHandle(
            false, "1080p", true, "720p", false))
        // Step-down chain 720 -> 540 same handle, still black.
        assertTrue(ManualQualityFallbackPolicy.shouldRemintSameHandle(
            false, "720p", false, "540p", false))
        // Playing picture: pin only, never reload.
        assertTrue(!ManualQualityFallbackPolicy.shouldRemintSameHandle(
            true, "1080p", true, "720p", false))
        // Same band re-tap while black: existing arm, no re-mint loop.
        assertTrue(!ManualQualityFallbackPolicy.shouldRemintSameHandle(
            false, "720p", false, "720p", false))
    }
    @Test fun shortLimitAndPlainMessage() {
        assertTrue(ManualQualityFallbackPolicy.STEP_DOWN_AFTER_MS in 4_000L..10_000L)
        assertEquals("1080p not available, playing 720p",
            ManualQualityFallbackPolicy.message("1080p", "720p"))
    }

    // Lane C1 (24 Dec 2026): manual pick, no first frame ~8s.
    @Test fun slowMessageIsSimpleWords() {
        assertEquals("720p is slow. Playing 540p.",
            ManualQualityFallbackPolicy.slowMessage("720p", "540p"))
    }
    @Test fun stepDownOnlyWhenManualBlackAndLowerExists() {
        fun decide(auto: Boolean = false, current: Boolean = true, frame: Boolean = false,
                   playing: Boolean = false, playWhenReady: Boolean = true, lower: Boolean = true) =
            ManualQualityFallbackPolicy.shouldStepDown(auto, current, frame, playing, playWhenReady, lower)
        assertTrue(decide())
        assertTrue(!decide(auto = true))          // Auto ceiling/winner lock untouched
        assertTrue(!decide(current = false))      // viewer changed band meanwhile
        assertTrue(!decide(frame = true))         // first frame landed
        assertTrue(!decide(playing = true))       // pin-only switch, picture moving
        assertTrue(!decide(playWhenReady = false))// viewer paused on purpose
        assertTrue(!decide(lower = false))        // lowest: silent host fallback, then error card
    }
    @Test fun toastExactlyOncePerStepUntilReset() {
        val gate = ManualQualityFallbackPolicy.StepDownToastGate()
        assertTrue(gate.tryShow("1080p", "720p"))
        assertTrue(!gate.tryShow("1080p", "720p"))
        assertTrue(!gate.tryShow("1080P", "720P"))
        assertTrue(gate.tryShow("720p", "540p"))  // next step speaks once too
        gate.reset()                              // fresh viewer pick may speak again
        assertTrue(gate.tryShow("1080p", "720p"))
    }
    @Test fun fullChain1080DownTo480ThenStops() {
        val bands = listOf("1080p", "720p", "540p", "480p")
        var band: String? = "1080p"; val seen = mutableListOf<String>()
        while (true) {
            band = ManualQualityFallbackPolicy.nextLower(band, bands) ?: break
            seen += band
        }
        assertEquals(listOf("720p", "540p", "480p"), seen)
    }
}
