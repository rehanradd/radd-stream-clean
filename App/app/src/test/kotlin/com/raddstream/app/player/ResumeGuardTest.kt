package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Build 3487 field report: prompt offered 1:00, Resume restarted at
 * 0:00–0:14. The guard is the proof every reload path preserves the
 * start until the playhead is seen at >= start - 2 s.
 */
class ResumeGuardTest {

    private val resumeMs = 60_000L

    @Test
    fun guardPendingUntilPlayheadReachesStartMinusTolerance() {
        assertTrue(ResumeGuard.isPending(0L, resumeMs))
        assertTrue(ResumeGuard.isPending(14_000L, resumeMs))
        assertTrue(ResumeGuard.isPending(57_999L, resumeMs))
        assertFalse(ResumeGuard.isPending(58_000L, resumeMs)) // start - 2 s
        assertFalse(ResumeGuard.isPending(60_000L, resumeMs))
        assertFalse(ResumeGuard.isPending(0L, 0L)) // no guard, nothing pending
    }

    @Test
    fun everyReloadPathStartsAtGuardWhilePending() {
        // Quality fallback / data-saver downgrade / decoder rebuild /
        // retry / cast hop all read reloadStartMs: the raw playhead at
        // 0:05 (seek not landed) must not win over the 1:00 resume.
        assertEquals(resumeMs, ResumeGuard.reloadStartMs(resumeMs, resumeMs, 5_000L))
        assertEquals(resumeMs, ResumeGuard.reloadStartMs(resumeMs, 0L, 0L))
        assertEquals(resumeMs, ResumeGuard.reloadStartMs(resumeMs, 14_000L, 14_000L))
    }

    @Test
    fun reloadUsesFurthestHonestPositionOnceGuardSatisfied() {
        // Playhead past the guard: a mid-scene switch is exact.
        assertEquals(75_000L, ResumeGuard.reloadStartMs(resumeMs, resumeMs, 75_000L))
        // Guard cleared (satisfied / explicit seek): last known still floors it.
        assertEquals(75_000L, ResumeGuard.reloadStartMs(0L, 75_000L, 0L))
        assertEquals(30_000L, ResumeGuard.reloadStartMs(0L, 0L, 30_000L))
        assertEquals(0L, ResumeGuard.reloadStartMs(0L, 0L, 0L))
    }

    @Test
    fun switchPositionNeverReturnsTheLostPosition() {
        // Controller already playing at 0:05, ticker banked 0:05, UI 0:05 —
        // the switch still resumes at 1:00.
        assertEquals(
            resumeMs,
            ResumeGuard.switchPositionMs(resumeMs, 5_000L, 5_000L, resumeMs, 5_000L),
        )
        // Controller reports nothing yet: guard still wins.
        assertEquals(
            resumeMs,
            ResumeGuard.switchPositionMs(resumeMs, null, 0L, null, 0L),
        )
        assertEquals(
            resumeMs,
            ResumeGuard.switchPositionMs(resumeMs, 0L, 0L, null, 0L),
        )
        // Past the guard the live position is exact.
        assertEquals(
            75_000L,
            ResumeGuard.switchPositionMs(resumeMs, 75_000L, 74_000L, resumeMs, 74_000L),
        )
        // No guard: the pre-existing fallback order is unchanged.
        assertEquals(30_000L, ResumeGuard.switchPositionMs(0L, 30_000L, 29_000L, 60_000L, 29_000L))
        assertEquals(29_000L, ResumeGuard.switchPositionMs(0L, null, 29_000L, 60_000L, 28_000L))
        assertEquals(60_000L, ResumeGuard.switchPositionMs(0L, null, 0L, 60_000L, 28_000L))
        assertEquals(28_000L, ResumeGuard.switchPositionMs(0L, null, 0L, null, 28_000L))
        // Batch8: failed reload at 0:14, bank 7:50 — bank wins.
        assertEquals(470_000L, ResumeGuard.switchPositionMs(0L, 14_000L, 470_000L, null, 14_000L))
    }

    @Test
    fun bankingNeverOverwritesResumeWithTheLostPosition() {
        assertEquals(resumeMs, ResumeGuard.bankedPositionMs(resumeMs, 5_000L))
        assertEquals(resumeMs, ResumeGuard.bankedPositionMs(resumeMs, 0L))
        assertEquals(75_000L, ResumeGuard.bankedPositionMs(resumeMs, 75_000L))
        assertEquals(30_000L, ResumeGuard.bankedPositionMs(0L, 30_000L))
        assertNull(ResumeGuard.bankedPositionMs(0L, 0L))
    }

    @Test
    fun readyPlayerBelowGuardIsSeekedBackOnlyWhenSeekable() {
        assertTrue(ResumeGuard.shouldSeekOnReady(5_000L, resumeMs, seekable = true))
        assertFalse(ResumeGuard.shouldSeekOnReady(5_000L, resumeMs, seekable = false))
        assertFalse(ResumeGuard.shouldSeekOnReady(59_000L, resumeMs, seekable = true))
        assertFalse(ResumeGuard.shouldSeekOnReady(5_000L, 0L, seekable = true))
        // Build 5059 start jump: guard seek before the first
        // frame or not at all — never a post-frame jump.
        assertFalse(
            ResumeGuard.shouldSeekOnReady(
                5_000L, resumeMs, seekable = true, firstFrameRendered = true,
            ),
        )
        assertTrue(
            ResumeGuard.shouldSeekOnReady(
                5_000L, resumeMs, seekable = true, firstFrameRendered = false,
            ),
        )
        // A shown picture spends a still-pending guard.
        assertEquals(0L, ResumeGuard.guardAfterFirstFrame(resumeMs, 5_000L))
        assertEquals(0L, ResumeGuard.guardAfterFirstFrame(resumeMs, resumeMs))
        assertEquals(0L, ResumeGuard.guardAfterFirstFrame(0L, 5_000L))
    }

    @Test
    fun seekAdjustmentNeverClearsGuardButExplicitSeekDoes() {
        // Player snapped our 1:00 start seek to 0 (unseekable print):
        // guard survives for the next reload.
        assertEquals(resumeMs, ResumeGuard.guardAfterDiscontinuity(resumeMs, 0L, explicitSeek = false))
        assertEquals(resumeMs, ResumeGuard.guardAfterDiscontinuity(resumeMs, 14_000L, explicitSeek = false))
        // Viewer deliberately seeked back to 0:10: decision, guard clears.
        assertEquals(0L, ResumeGuard.guardAfterDiscontinuity(resumeMs, 10_000L, explicitSeek = true))
        // Landing at the guard (adjustment = observed) clears it.
        assertEquals(0L, ResumeGuard.guardAfterDiscontinuity(resumeMs, 58_500L, explicitSeek = false))
        // 3502: our own corrective SEEK to the guard reports the
        // requested position — it must NOT clear the guard before
        // the adjustment-to-0 arrives.
        assertEquals(resumeMs, ResumeGuard.guardAfterDiscontinuity(resumeMs, resumeMs, explicitSeek = true))
        assertEquals(0L, ResumeGuard.guardAfterDiscontinuity(0L, 10_000L, explicitSeek = false))
    }

    @Test
    fun seekNotLandingHopsPrintGuardPreserved() {
        // 3505: resume 2:46, playhead 0:14 on an unseekable print.
        // After the 3 s unseekable window: hop. Before it: wait.
        assertFalse(
            ResumeGuard.shouldHopForSeek(
                166_000L, 14_000L, 1_000L, 3_999L,
                seekable = false, hasNextPrint = true, hopsUsed = 0,
            ),
        )
        assertTrue(
            ResumeGuard.shouldHopForSeek(
                166_000L, 14_000L, 1_000L, 4_000L,
                seekable = false, hasNextPrint = true, hopsUsed = 0,
            ),
        )
        // Seekable print gets 5 s reload-guard window.
        assertFalse(
            ResumeGuard.shouldHopForSeek(
                166_000L, 14_000L, 1_000L, 5_999L,
                seekable = true, hasNextPrint = true, hopsUsed = 0,
            ),
        )
        assertTrue(
            ResumeGuard.shouldHopForSeek(
                166_000L, 14_000L, 1_000L, 6_000L,
                seekable = true, hasNextPrint = true, hopsUsed = 0,
            ),
        )
        // Landed (within 5 s), no next print, hops spent:
        // never hop.
        assertFalse(
            ResumeGuard.shouldHopForSeek(
                166_000L, 163_000L, 1_000L, 99_000L,
                seekable = false, hasNextPrint = true, hopsUsed = 0,
            ),
        )
        assertFalse(
            ResumeGuard.shouldHopForSeek(
                166_000L, 14_000L, 1_000L, 99_000L,
                seekable = false, hasNextPrint = false, hopsUsed = 0,
            ),
        )
        assertFalse(
            ResumeGuard.shouldHopForSeek(
                166_000L, 14_000L, 1_000L, 99_000L,
                seekable = false, hasNextPrint = true,
                hopsUsed = ResumeGuard.MAX_SEEK_HOPS,
            ),
        )
        // Lane10: target 0 is seek-to-start, a real seek; unlanded
        // on an unseekable print it hops like any other target.
        assertTrue(
            ResumeGuard.shouldHopForSeek(
                0L, 14_000L, 1_000L, 99_000L,
                seekable = false, hasNextPrint = true, hopsUsed = 0,
            ),
        )
        // Scrub backward failing is the same proof.
        assertTrue(
            ResumeGuard.shouldHopForSeek(
                20_000L, 140_000L, 1_000L, 4_000L,
                seekable = false, hasNextPrint = true, hopsUsed = 1,
            ),
        )
    }
}
