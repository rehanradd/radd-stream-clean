package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pause-all single-active flaw (23 Dec 2026): with 2 titles moving
 * and more queued, Pause all must stamp the whole moving set, and
 * Resume all must undo exactly that set — never a title the viewer
 * paused one by one. Pure functions only; the repository stamps the
 * set in one ledger write and the service cancels every target.
 */
class DownloadsPauseAllTest {

    private fun row(
        id: String,
        state: DeviceDownloadState,
        pauseKind: String? = null,
        bytes: Long = 0L,
        enqueuedAt: Long = 0L,
    ) = DeviceDownloadEntity(
        id = id,
        title = "Title $id",
        state = state,
        pauseKind = pauseKind,
        bytesDownloaded = bytes,
        enqueuedAt = enqueuedAt,
    )

    @Test
    fun pauseAllStampsBothParallelQueuedAndPreparing() {
        val rows = listOf(
            Triple("a", DeviceDownloadState.DOWNLOADING, null),
            Triple("b", DeviceDownloadState.DOWNLOADING, null),
            Triple("c", DeviceDownloadState.QUEUED, null),
            Triple("d", DeviceDownloadState.QUEUED, null),
            // Preparing would enqueue and start right after Pause all.
            Triple("e", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING),
            // Already paused one by one / died / finished: untouched,
            // so their kind survives for Resume all to tell apart.
            Triple("f", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
            Triple("g", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.STOPPED),
            Triple("h", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL),
            Triple("i", DeviceDownloadState.READY, null),
            Triple("j", DeviceDownloadState.FAILED, null),
            Triple("k", DeviceDownloadState.PARTIAL, null),
        )
        assertEquals(
            listOf("a", "b", "c", "d", "e"),
            DownloadConcurrency.pauseAllIds(rows),
        )
    }

    @Test
    fun resumeAllUndoesOnlyThePauseAllSet() {
        val rows = listOf(
            Triple("a", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL),
            Triple("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL),
            Triple("c", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL),
            // Paused one by one, died on its own, or unknown cause:
            // a Resume-all tap that undoes Pause all revives none.
            Triple("d", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
            Triple("e", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.STOPPED),
            Triple("f", DeviceDownloadState.PAUSED, null),
            Triple("g", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING),
            Triple("h", DeviceDownloadState.QUEUED, null),
            Triple("i", DeviceDownloadState.DOWNLOADING, null),
        )
        assertEquals(listOf("a", "b", "c"), DownloadConcurrency.resumeAllIds(rows))
    }

    @Test
    fun resumeAllWithNoPauseAllSetResumesEveryPausedTitle() {
        // Every row paused one by one (or stamped USER by an older
        // build's Pause all, before the kinds could be told apart):
        // the summary label promises Resume all, so all resume.
        val rows = listOf(
            Triple("a", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
            Triple("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.STOPPED),
            Triple("c", DeviceDownloadState.PAUSED, null),
            Triple("d", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING),
            Triple("e", DeviceDownloadState.FAILED, null),
        )
        assertEquals(listOf("a", "b", "c"), DownloadConcurrency.resumeAllIds(rows))
        assertEquals(
            emptyList<String>(),
            DownloadConcurrency.resumeAllIds(emptyList()),
        )
    }

    @Test
    fun pausedSummaryCountsExactlyWhatResumeAllResumes() {
        val rows = listOf(
            row("a", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL, 300L, 3L),
            row("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL, 200L, 2L),
            // Not counted, not named, bytes not summed: the tap will
            // not resume this one-by-one paused title.
            row("c", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER, 900L, 4L),
            row("d", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.STOPPED, 900L, 5L),
        )
        val summary = DownloadConcurrency.pausedSummary(rows)!!
        assertEquals(2, summary.count)
        assertEquals("2 downloads paused", summary.title)
        assertEquals(listOf("Title a", "Title b"), summary.titles)
        assertEquals(500L, summary.savedBytes)
        assertEquals("Resume all", DownloadConcurrency.resumeAllActionLabel(summary.count))
    }

    @Test
    fun pausedSummaryAfterLastPauseAllTitleResumesFallsBackToRest() {
        // The Pause-all set is gone (resumed one by one); the summary
        // now speaks for the titles still paused, and its tap resumes
        // exactly those.
        val rows = listOf(
            row("a", DeviceDownloadState.QUEUED, null, 300L, 3L),
            row("b", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER, 200L, 2L),
        )
        val summary = DownloadConcurrency.pausedSummary(rows)!!
        assertEquals(1, summary.count)
        assertEquals(listOf("Title b"), summary.titles)
        assertEquals("Resume", DownloadConcurrency.resumeAllActionLabel(summary.count))
        assertNull(
            DownloadConcurrency.pausedSummary(
                listOf(row("a", DeviceDownloadState.DOWNLOADING, null)),
            ),
        )
    }

    @Test
    fun pauseActionLabelNamesTheWholeSet() {
        // One title alone: plain Pause. A second moving, queued or
        // preparing title makes the single-title tap a lie, because
        // the pump promotes the next queued title at once.
        assertEquals("Pause", DownloadConcurrency.pauseActionLabel(0))
        assertEquals("Pause", DownloadConcurrency.pauseActionLabel(1))
        assertEquals("Pause all", DownloadConcurrency.pauseActionLabel(2))
        assertEquals("Pause all", DownloadConcurrency.pauseActionLabel(10))
    }

    @Test
    fun pauseAllThenResumeAllRoundTripsWithSinglePauseBesideIt() {
        val before = listOf(
            Triple("a", DeviceDownloadState.DOWNLOADING, null),
            Triple("b", DeviceDownloadState.DOWNLOADING, null),
            Triple("c", DeviceDownloadState.QUEUED, null),
            Triple("d", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING),
            Triple("e", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
        )
        val stamped = DownloadConcurrency.pauseAllIds(before).toSet()
        val afterPause = before.map {
            if (it.first in stamped) {
                Triple(it.first, DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PAUSE_ALL)
            } else {
                it
            }
        }
        assertEquals(
            listOf("a", "b", "c", "d"),
            DownloadConcurrency.resumeAllIds(afterPause),
        )
    }
}
