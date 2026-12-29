package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Player-remaining fixes (30 Dec 2026): SW decoder cap + never
 * persisted, one ABR constraint owner, pending-pick completeness
 * state. Wiring (service title reset, VM pending exits, sheet
 * selected rows) rides these pure contracts.
 */
class PlayerRemaining20261230Test {

    @Test
    fun `software is never persisted and never restored`() {
        assertEquals("HARDWARE", DecoderMode.persistedName(DecoderMode.SOFTWARE))
        assertEquals("HARDWARE", DecoderMode.persistedName(DecoderMode.HARDWARE))
        assertEquals(
            "HARDWARE_PLUS",
            DecoderMode.persistedName(DecoderMode.HARDWARE_PLUS),
        )
        // Legacy stored SW reads back as hardware.
        assertEquals(
            DecoderMode.HARDWARE,
            DecoderMode.fromPersistedName("SOFTWARE"),
        )
        assertEquals(
            DecoderMode.HARDWARE_PLUS,
            DecoderMode.fromPersistedName("HARDWARE_PLUS"),
        )
        assertEquals(DecoderMode.HARDWARE, DecoderMode.fromPersistedName(null))
        assertEquals(DecoderMode.HARDWARE, DecoderMode.fromPersistedName("junk"))
    }

    @Test
    fun `software cap is 720 and hardware is uncapped`() {
        assertEquals(720, DecoderMode.cappedHeight(DecoderMode.SOFTWARE, 1080))
        assertEquals(720, DecoderMode.cappedHeight(DecoderMode.SOFTWARE, 2160))
        assertEquals(480, DecoderMode.cappedHeight(DecoderMode.SOFTWARE, 480))
        // No band owns the choice: SW still ceilings ABR.
        assertEquals(720, DecoderMode.cappedHeight(DecoderMode.SOFTWARE, null))
        assertEquals(1080, DecoderMode.cappedHeight(DecoderMode.HARDWARE, 1080))
        assertNull(DecoderMode.cappedHeight(DecoderMode.HARDWARE_PLUS, null))
        assertEquals(
            Int.MAX_VALUE to 720,
            DecoderMode.cappedConstraint(DecoderMode.SOFTWARE, null),
        )
        assertEquals(
            Int.MAX_VALUE to 720,
            DecoderMode.cappedConstraint(
                DecoderMode.SOFTWARE, Int.MAX_VALUE to 1260,
            ),
        )
        assertNull(DecoderMode.cappedConstraint(DecoderMode.HARDWARE, null))
    }

    @Test
    fun `one abr constraint resolves manual refused locked-auto and sw cap`() {
        // Manual pick wins, exact height, SW-capped.
        assertEquals(
            AbrConstraint("1080p", 720),
            abrConstraint(
                manualBand = "1080p", refusedBand = "720p",
                qualityAuto = false, directorAuto = false,
                directorLocked = true, directorBand = "720p",
                decoderMode = DecoderMode.SOFTWARE,
            ),
        )
        // Refused step-down beats locked Auto, hardware uncapped.
        assertEquals(
            AbrConstraint("720p", 720),
            abrConstraint(
                manualBand = null, refusedBand = "720p",
                qualityAuto = true, directorAuto = true,
                directorLocked = true, directorBand = "1080p",
                decoderMode = DecoderMode.HARDWARE,
            ),
        )
        // Locked Auto caps at category ceiling in hardware...
        assertEquals(
            AbrConstraint("720p", 900),
            abrConstraint(
                manualBand = null, refusedBand = null,
                qualityAuto = true, directorAuto = true,
                directorLocked = true, directorBand = "720p",
                decoderMode = DecoderMode.HARDWARE,
            ),
        )
        // ...and at the SW ceiling in software.
        assertEquals(
            AbrConstraint("720p", 720),
            abrConstraint(
                manualBand = null, refusedBand = null,
                qualityAuto = true, directorAuto = true,
                directorLocked = true, directorBand = "720p",
                decoderMode = DecoderMode.SOFTWARE,
            ),
        )
        // Unlocked Auto owns nothing in hardware; SW still ceilings.
        assertEquals(
            AbrConstraint(null, null),
            abrConstraint(
                manualBand = null, refusedBand = null,
                qualityAuto = true, directorAuto = true,
                directorLocked = false, directorBand = "720p",
                decoderMode = DecoderMode.HARDWARE,
            ),
        )
        assertEquals(
            AbrConstraint(null, 720),
            abrConstraint(
                manualBand = null, refusedBand = null,
                qualityAuto = true, directorAuto = true,
                directorLocked = false, directorBand = "720p",
                decoderMode = DecoderMode.SOFTWARE,
            ),
        )
        // Manual 480 in SW keeps its exact cap, never raised to 720.
        assertEquals(
            AbrConstraint("480p", 480),
            abrConstraint(
                manualBand = "480p", refusedBand = null,
                qualityAuto = false, directorAuto = false,
                directorLocked = false, directorBand = null,
                decoderMode = DecoderMode.SOFTWARE,
            ),
        )
    }

    @Test
    fun `pending pick state defaults settled and off is its own flag`() {
        val settled = PlayerUiState()
        assertNull(settled.pendingAudioId)
        assertNull(settled.pendingSubtitleId)
        assertFalse(settled.pendingSubtitleOff)
        assertNull(settled.pendingQualityBand)
        assertNull(settled.pendingSpeed)

        // An Off pick is distinguishable from nothing pending.
        val off = settled.copy(pendingSubtitleOff = true)
        assertTrue(off.pendingSubtitleOff)
        assertNull(off.pendingSubtitleId)

        val speed = settled.copy(speed = 1f, pendingSpeed = 1.5f)
        assertEquals(1.5f, speed.pendingSpeed!!, 0.001f)
    }
}
