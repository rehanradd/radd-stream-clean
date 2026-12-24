package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Speed-max (24 Dec 2026): a lone title gets the full parts budget
 * (the old limit-based split capped it at 4 connections and the
 * adaptive ramp to 8 could never happen), and segmented progress
 * snapshots ride a cadence instead of firing per 64 KB write.
 * Pure logic only — device speed proof is still owed.
 */
class DownloadSpeedMaxTest {

    @Test
    fun loneTitleGetsFullPartsBudget() {
        // Default panel: budget 8, parallel limit 2.
        assertEquals(8, DownloadConcurrency.partsPerActiveTitle(8, activeTitles = 1, parallelLimit = 2))
        assertEquals(4, DownloadConcurrency.partsPerActiveTitle(8, activeTitles = 2, parallelLimit = 2))
        // No active row yet (claim race) still counts as one title.
        assertEquals(8, DownloadConcurrency.partsPerActiveTitle(8, activeTitles = 0, parallelLimit = 2))
        // Panel budget is never exceeded, whatever is active.
        assertEquals(2, DownloadConcurrency.partsPerActiveTitle(2, activeTitles = 1, parallelLimit = 4))
        assertEquals(1, DownloadConcurrency.partsPerActiveTitle(1, activeTitles = 1, parallelLimit = 2))
        // Active count past the limit clamps to the limit's share.
        assertEquals(2, DownloadConcurrency.partsPerActiveTitle(8, activeTitles = 9, parallelLimit = 4))
    }

    @Test
    fun progressSnapshotsRideCadenceButFinishAlwaysReports() {
        assertTrue(shouldReportProgress(lastReportMs = 0L, nowMs = 1_000L, finished = false))
        assertFalse(shouldReportProgress(lastReportMs = 1_000L, nowMs = 1_100L, finished = false))
        assertTrue(
            shouldReportProgress(
                lastReportMs = 1_000L,
                nowMs = 1_000L + SEGMENT_PROGRESS_REPORT_MS,
                finished = false,
            ),
        )
        assertTrue(shouldReportProgress(lastReportMs = 1_000L, nowMs = 1_001L, finished = true))
    }
}
