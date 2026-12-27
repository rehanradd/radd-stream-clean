package com.raddstream.app.ui.screens

import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Seekbar own-clock truth (27 Dec 2026): new title starts 0:00 with
 * an empty line, position/buffered clamp to this title's own
 * duration, catalog duration never stretches to a shared clock,
 * and drag maps x to the exact target time.
 */
class SeekbarOwnClock20261227Test {

    @Test
    fun freshTitlePaintsEmptyLineAtStart() {
        assertEquals(0L, seekbarDisplayPositionMs(0L, 3_240_000L))
        assertEquals(0f, scrubberFraction(seekbarDisplayPositionMs(0L, 3_240_000L), 3_240_000L))
        assertEquals(0L, seekbarDisplayBufferedMs(0L, 0L, 3_240_000L))
    }

    @Test
    fun sharedPositionClampsToOwnDurationNeverStretchesIt() {
        // Previous title clock 20:37 on a 24:00 episode, and past it.
        assertEquals(1_440_000L, seekbarDisplayPositionMs(1_237_000L, 1_440_000L).coerceAtMost(1_440_000L))
        assertEquals(1_440_000L, seekbarDisplayPositionMs(9_999_000L, 1_440_000L))
        assertEquals(1_440_000L, PlayerAuditPolicy.displayDurationMs(0L, 1_440_000L, 9_999_000L))
        assertEquals(0L, PlayerAuditPolicy.remainingMs(1_440_000L, 9_999_000L))
    }

    @Test
    fun bufferedLineNeverBehindPlayedNeverPastOwnEnd() {
        // Buffered behind playhead after a seek: line meets played.
        assertEquals(600_000L, seekbarDisplayBufferedMs(300_000L, 600_000L, 3_240_000L))
        // Previous title buffered edge past this end: clamps.
        assertEquals(1_440_000L, seekbarDisplayBufferedMs(9_999_000L, 0L, 1_440_000L))
        // Honest buffered ahead paints as measured.
        assertEquals(660_000L, seekbarDisplayBufferedMs(660_000L, 600_000L, 3_240_000L))
    }

    @Test
    fun dragMapsExactTimeBothSurfaces() {
        // Half track of 54:00 = 27:00 exactly; ends clamp exact.
        assertEquals(1_620_000L, scrubberDragTargetMs(540f, 0f, 1080f, 3_240_000L, 0L))
        assertEquals(0L, scrubberDragTargetMs(-50f, 0f, 1080f, 3_240_000L, 600_000L))
        assertEquals(3_240_000L, scrubberDragTargetMs(2_000f, 0f, 1080f, 3_240_000L, 0L))
        // Quarter track of 24:00 episode = 6:00 exactly.
        assertEquals(360_000L, scrubberDragTargetMs(270f, 0f, 1080f, 1_440_000L, 0L))
    }

    @Test
    fun seekbarIdentityChangesWithTitleAndEpisode() {
        val a = PlayerUiState(currentSeason = 1, currentEpisode = 1, pendingResumeKey = "work:1")
        val b = PlayerUiState(currentSeason = 1, currentEpisode = 2, pendingResumeKey = "work:1")
        val c = PlayerUiState(currentSeason = 1, currentEpisode = 1, pendingResumeKey = "work:2")
        assertNotEquals(a.seekbarIdentityKey, b.seekbarIdentityKey)
        assertNotEquals(a.seekbarIdentityKey, c.seekbarIdentityKey)
        assertEquals(a.seekbarIdentityKey, a.copy(positionMs = 999_000L).seekbarIdentityKey)
    }
}
