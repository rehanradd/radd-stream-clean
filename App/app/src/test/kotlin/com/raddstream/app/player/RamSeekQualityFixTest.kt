package com.raddstream.app.player

import com.raddstream.app.viewmodel.directSeekRecoveryDue
import com.raddstream.app.viewmodel.lowestPlayableBandAtOrAbove
import com.raddstream.app.viewmodel.seekTargetInBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P0 RAM/seek + P1-7 quality fallback (30 Dec 2026 hunt). Pure logic. */
class RamSeekQualityFixTest {

    @Test fun inBufferSeekIsDirectPastEdgeIsNot() {
        assertTrue(seekTargetInBuffer(70_000L, bufferedMs = 120_000L))
        assertTrue(seekTargetInBuffer(120_500L, bufferedMs = 120_000L)) // 1 s tolerance
        assertFalse(seekTargetInBuffer(130_000L, bufferedMs = 120_000L))
        // Backward double-tap: target behind playhead is inside edge.
        assertTrue(seekTargetInBuffer(50_000L, bufferedMs = 120_000L))
    }

    @Test fun directSeekRecoveryDeadlineIsShort() {
        val since = 10_000L
        // Buffering (Range hang): not due before 1.5 s, due at it.
        assertFalse(directSeekRecoveryDue(70_000L, 70_000L, since, since, since + 1_499L, buffering = true))
        assertTrue(directSeekRecoveryDue(70_000L, 70_000L, since, since, since + 1_500L, buffering = true))
        // READY far from target past deadline: dropped seek, recover.
        assertTrue(directSeekRecoveryDue(70_000L, 10_000L, since, since, since + 1_500L, buffering = false))
        // READY landed: never recover.
        assertFalse(directSeekRecoveryDue(70_000L, 69_000L, since, since, since + 9_000L, buffering = false))
        // No hang clock (manifest/proxy/local/banked): longer windows own it.
        assertFalse(directSeekRecoveryDue(70_000L, 70_000L, since, 0L, since + 9_000L, buffering = true))
        // Stale hang clock from an earlier seek never shortens a later one.
        assertFalse(directSeekRecoveryDue(70_000L, 70_000L, since + 5_000L, since, since + 9_000L, buffering = true))
    }

    @Test fun lowestPlayableAtOrAbovePickElseAuto() {
        // Ramayana shape: lowest pick unplayable -> lowest above, not max.
        assertEquals("720p", lowestPlayableBandAtOrAbove("360p", listOf("1080p", "720p")))
        assertEquals("1080p", lowestPlayableBandAtOrAbove("720p", listOf("360p", "1080p")))
        assertEquals("720p", lowestPlayableBandAtOrAbove("HD", listOf("720p", "1080p")))
        // Nothing at/above the pick: null -> caller plays Auto.
        assertNull(lowestPlayableBandAtOrAbove("1080p", listOf("360p", "720p")))
        assertNull(lowestPlayableBandAtOrAbove(null, listOf("720p")))
        assertNull(lowestPlayableBandAtOrAbove("auto", listOf("720p")))
        assertNull(lowestPlayableBandAtOrAbove("720p", emptyList()))
    }
}
