package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Lane9c (23 Dec 2026): paused-summary notification + Resume all.
 * Pure functions only — no Android, no Robolectric. The service
 * wiring (separate notification id 7104, ACTION_RESUME_ALL) posts
 * exactly what these functions decide.
 */
class Lane9cDownloadsTest {

    private fun row(
        id: String,
        state: DeviceDownloadState,
        pauseKind: String? = null,
        bytes: Long = 0L,
    ) = DeviceDownloadEntity(
        id = id,
        title = "Title $id",
        state = state,
        pauseKind = pauseKind,
        bytesDownloaded = bytes,
    )

    @Test
    fun pausedSummaryDecidedFromLedgerAsItStands() {
        val rows = listOf(
            row("a", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER, 300_000_000L),
            row("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.STOPPED, 150_000_000L),
            // Preparing is not paused; finished/moving rows never count.
            row("c", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING, 9L),
            row("d", DeviceDownloadState.READY, null, 9L),
            row("e", DeviceDownloadState.DOWNLOADING, null, 9L),
        )
        val summary = DownloadConcurrency.pausedSummary(rows)!!
        assertEquals(2, summary.count)
        assertEquals("2 downloads paused", summary.title)
        assertEquals(listOf("Title a", "Title b"), summary.titles)
        assertEquals(450_000_000L, summary.savedBytes)
    }

    @Test
    fun removingOrResumingOnePausedTitleDropsItFromSummary() {
        val a = row("a", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER, 100L)
        val b = row("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER, 200L)
        // Remove the PAUSED row: only the other title is counted now.
        val afterRemove = DownloadConcurrency.pausedSummary(listOf(b))!!
        assertEquals(1, afterRemove.count)
        assertEquals("1 download paused", afterRemove.title)
        assertEquals(listOf("Title b"), afterRemove.titles)
        assertEquals(200L, afterRemove.savedBytes)
        // Single Resume: the resumed title is QUEUED, so it leaves
        // the summary the same way.
        val afterResume = DownloadConcurrency.pausedSummary(
            listOf(a.copy(state = DeviceDownloadState.QUEUED, pauseKind = null), b),
        )!!
        assertEquals(1, afterResume.count)
        assertEquals(listOf("Title b"), afterResume.titles)
        // The last paused title leaving means no summary at all —
        // the caller cancels the notice instead of leaving it stale.
        assertNull(DownloadConcurrency.pausedSummary(emptyList()))
        assertNull(
            DownloadConcurrency.pausedSummary(
                listOf(a.copy(state = DeviceDownloadState.QUEUED, pauseKind = null)),
            ),
        )
    }

    @Test
    fun resumeAllTargetsPausedOnlyNeverPreparingFailedOrReady() {
        val rows = listOf(
            Triple("a", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
            Triple("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.STOPPED),
            Triple("c", DeviceDownloadState.PAUSED, null),
            // Preparing is not paused: its tap pipeline owns the row.
            Triple("d", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING),
            Triple("e", DeviceDownloadState.FAILED, null),
            Triple("f", DeviceDownloadState.PARTIAL, null),
            Triple("g", DeviceDownloadState.READY, null),
            Triple("h", DeviceDownloadState.DOWNLOADING, null),
            Triple("i", DeviceDownloadState.QUEUED, null),
        )
        assertEquals(listOf("a", "b", "c"), DownloadConcurrency.resumeAllIds(rows))
        assertEquals(
            emptyList<String>(),
            DownloadConcurrency.resumeAllIds(emptyList()),
        )
    }

    @Test
    fun pauseAllThenResumeAllRoundTripsSameTitles() {
        val moving = listOf(
            Triple("a", DeviceDownloadState.DOWNLOADING, null),
            Triple("b", DeviceDownloadState.QUEUED, null),
            Triple("c", DeviceDownloadState.READY, null),
        )
        val pausedIds = DownloadConcurrency.pauseAllIds(moving)
        val afterPause = pausedIds.map {
            Triple(it, DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL)
        }
        assertEquals(pausedIds, DownloadConcurrency.resumeAllIds(afterPause))
    }

    @Test
    fun pausedSummaryTitleCountsHonestly() {
        assertNull(DownloadConcurrency.pausedSummaryTitle(0))
        assertNull(DownloadConcurrency.pausedSummaryTitle(-1))
        assertEquals("1 download paused", DownloadConcurrency.pausedSummaryTitle(1))
        assertEquals("3 downloads paused", DownloadConcurrency.pausedSummaryTitle(3))
    }

    @Test
    fun pausedSummaryTextNamesTwoCountsRestAndSavedTotal() {
        assertEquals(
            "Dune · 450 MB saved",
            DownloadConcurrency.pausedSummaryText(listOf("Dune"), "450 MB"),
        )
        assertEquals(
            "Dune, Heat · 1.0 GB saved",
            DownloadConcurrency.pausedSummaryText(listOf("Dune", "Heat"), "1.0 GB"),
        )
        assertEquals(
            "Dune, Heat +3 more · 2.0 GB saved",
            DownloadConcurrency.pausedSummaryText(
                listOf("Dune", "Heat", "Jawan", "Pathaan", "Animal"),
                "2.0 GB",
            ),
        )
        // Blank titles are dropped, never invented.
        assertEquals(
            "450 MB saved",
            DownloadConcurrency.pausedSummaryText(listOf("", "  "), "450 MB"),
        )
        assertEquals(
            "Dune · 450 MB saved",
            DownloadConcurrency.pausedSummaryText(listOf(" Dune ", ""), "450 MB"),
        )
    }

    @Test
    fun resumeActionLabelSingularVsAll() {
        assertEquals("Resume", DownloadConcurrency.resumeAllActionLabel(1))
        assertEquals("Resume all", DownloadConcurrency.resumeAllActionLabel(2))
        assertEquals("Resume all", DownloadConcurrency.resumeAllActionLabel(10))
    }
}
