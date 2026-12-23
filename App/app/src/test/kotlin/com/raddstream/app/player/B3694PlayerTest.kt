package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3694 player flaws: buffering stripes, scrub freeze, subtitle overlap, PiP clip. */
class B3694PlayerTest {

    @Test
    fun `scrub recovery due while buffering and without next print`() {
        // Endgame: seek issued at t=1000, Range hangs, still BUFFERING.
        // Position reports the requested target while buffering, so the
        // old READY+distance+hasNextPrint gate never fired.
        assertFalse(
            ResumeGuard.seekRecoveryDue(
                3_600_000L, 3_600_000L, 1_000L, 12_999L,
                seekable = true, buffering = true,
            ),
        )
        assertTrue(
            ResumeGuard.seekRecoveryDue(
                3_600_000L, 3_600_000L, 1_000L, 13_000L,
                seekable = true, buffering = true,
            ),
        )
        // READY far from target: same windows as the old hop policy,
        // but no next print is required (proxy reload is first remedy).
        assertTrue(
            ResumeGuard.seekRecoveryDue(
                166_000L, 14_000L, 1_000L, 4_000L,
                seekable = false, buffering = false,
            ),
        )
        assertFalse(
            ResumeGuard.seekRecoveryDue(
                166_000L, 163_000L, 1_000L, 99_000L,
                seekable = false, buffering = false,
            ),
        )
        // Lane10: target 0 is seek-to-start, a real seek; a long
        // buffering hang there is recovery-due like any other target.
        assertTrue(
            ResumeGuard.seekRecoveryDue(
                0L, 0L, 1_000L, 99_000L, seekable = false, buffering = true,
            ),
        )
    }

    @Test
    fun `native subtitle seat clears seekbar like overlay`() {
        // 360dp landscape, default 0.08: raw seat 28.8dp (on seekbar),
        // policy seat 72dp = 0.2 fraction.
        // 3745 offset above clearance: 83.52/360.
        assertEquals(
            0.232f,
            PlayerAuditPolicy.nativeSubtitleBottomFraction(0.08f, 360f),
            0.001f,
        )
        assertEquals(
            0.32f,
            PlayerAuditPolicy.nativeSubtitleBottomFraction(0.3f, 360f),
            0.001f,
        )
        assertEquals(
            0.08f,
            PlayerAuditPolicy.nativeSubtitleBottomFraction(0.08f, 0f),
            0.001f,
        )
    }

    @Test
    fun `bundle subtitle row dropped when native same language exists`() {
        val hindi = BundleSubtitleOption("bundle-sub-0", "hin", "Hindi", "https://x/hi.srt", "srt")
        val english = BundleSubtitleOption("bundle-sub-1", "en", "English", "https://x/en.srt", "srt")
        val urdu = BundleSubtitleOption("bundle-sub-2", null, "Subtitles", "https://x/ur.srt", "srt")
        // Native Hindi (any spelling) hides bundle Hindi only.
        assertEquals(
            listOf(english, urdu),
            bundleOptionsNotInNative(listOf(hindi, english, urdu), listOf("hi")),
        )
        assertEquals(
            listOf(hindi, english),
            bundleOptionsNotInNative(listOf(hindi, english), emptyList()),
        )
    }

    @Test
    fun `pip aspect uses pixel ratio and rotation`() {
        assertEquals(16f / 9f, PlayerAuditPolicy.pipAspectRatio(1920, 1080, 1f, 0)!!, 0.001f)
        // Anamorphic: coded 720x576 PAR 1.42 displays ~16:9.
        assertEquals(1.775f, PlayerAuditPolicy.pipAspectRatio(720, 576, 1.42f, 0)!!, 0.01f)
        // Rotated portrait phone video.
        assertEquals(9f / 16f, PlayerAuditPolicy.pipAspectRatio(1920, 1080, 1f, 90)!!, 0.001f)
        assertEquals(null, PlayerAuditPolicy.pipAspectRatio(0, 1080, 1f, 0))
    }
}
