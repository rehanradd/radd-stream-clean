package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cancel/remove notification truth: after a row is removed, every
 * notice is judged from the rows that remain — a cancelled download
 * must not keep a downloading / paused / resume notice, and a
 * survivor's notice must not be cleared with it.
 */
class DownloadCancelNotificationTest {

    private fun row(
        state: DeviceDownloadState,
        pauseKind: String? = null,
    ) = DeviceDownload(
        id = "d-${state.name}-$pauseKind",
        title = "Title",
        printLabel = "720p",
        state = state,
        bytesDownloaded = 10L,
        bytesTotal = 100L,
        localUri = null,
        mimeType = "video/mp4",
        fileName = "title.mp4",
        pauseKind = pauseKind,
    )

    @Test
    fun removingTheLastRowClearsEveryNotice() {
        val plan = DownloadService.removedDownloadNotificationPlan(emptyList())
        assertTrue(plan.cancelForeground)
        assertTrue(plan.cancelPausedSummary)
        assertTrue(plan.cancelResumeWaiting)
        assertTrue(plan.cancelFailed)
        assertEquals(0, plan.pausedSummaryCount)
    }

    @Test
    fun removingAPausedRowKeepsAMovingTitlesForegroundNotice() {
        val plan = DownloadService.removedDownloadNotificationPlan(
            listOf(row(DeviceDownloadState.DOWNLOADING)),
        )
        assertFalse(plan.cancelForeground)
        // Nothing queued: the tap-to-resume notice still goes.
        assertTrue(plan.cancelResumeWaiting)
        assertTrue(plan.cancelPausedSummary)
    }

    @Test
    fun aSurvivingPausedRowKeepsItsSummary() {
        val plan = DownloadService.removedDownloadNotificationPlan(
            listOf(
                row(DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
                row(DeviceDownloadState.QUEUED),
            ),
        )
        assertFalse(plan.cancelPausedSummary)
        assertEquals(1, plan.pausedSummaryCount)
        // Team5 lane12: no MOVING survivor, so the shared foreground
        // notice (which named the removed title) goes; the queued
        // survivor's truth is the tap-to-resume notice below.
        assertTrue(plan.cancelForeground)
        assertFalse(plan.cancelResumeWaiting)
    }

    @Test
    fun aPreparingRowIsNotAPausedSummary() {
        val plan = DownloadService.removedDownloadNotificationPlan(
            listOf(row(DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING)),
        )
        assertTrue(plan.cancelPausedSummary)
        assertEquals(0, plan.pausedSummaryCount)
        // No queued/moving row remains, so the foreground notice
        // that said Preparing/downloading goes too.
        assertTrue(plan.cancelForeground)
    }

    @Test
    fun aSurvivingFailedRowKeepsItsNotice() {
        val plan = DownloadService.removedDownloadNotificationPlan(
            listOf(row(DeviceDownloadState.FAILED)),
        )
        assertFalse(plan.cancelFailed)
        assertTrue(plan.cancelForeground)
    }

    // Lane 2144 flaw A: ensureForeground's async repaint fetched
    // the row, then painted from that snapshot. Cancel/remove
    // landing between fetch and notify repainted a cancelled
    // download's notice. The repaint now re-reads right before
    // notify and judges the fresh state with this gate.
    @Test
    fun foregroundRepaintRaceRemovedRowNeverRepaints() {
        // At fetch time the row was moving: repaint was allowed.
        assertTrue(
            DownloadService.foregroundRepaintAllowed(
                DeviceDownloadState.DOWNLOADING,
            ),
        )
        assertTrue(
            DownloadService.foregroundRepaintAllowed(
                DeviceDownloadState.QUEUED,
            ),
        )
        // Cancel/remove landed before the notify: row gone.
        assertFalse(DownloadService.foregroundRepaintAllowed(null))
        // Pause or a terminal state landing in the same window
        // must not repaint the progress notice either.
        assertFalse(
            DownloadService.foregroundRepaintAllowed(
                DeviceDownloadState.PAUSED,
            ),
        )
        assertFalse(
            DownloadService.foregroundRepaintAllowed(
                DeviceDownloadState.READY,
            ),
        )
        assertFalse(
            DownloadService.foregroundRepaintAllowed(
                DeviceDownloadState.FAILED,
            ),
        )
        assertFalse(
            DownloadService.foregroundRepaintAllowed(
                DeviceDownloadState.PARTIAL,
            ),
        )
    }

    // Lane 2144 flaw B: onDestroy never cancelled the progress
    // notice (7101), so a notice detached by notifyPaused
    // outlived the service. Destroy cancels 7101 only; the
    // paused summary (7104) with its Resume tap must stay.
    @Test
    fun destroyCancelsProgressNoticeOnlyKeepsPausedSummary() {
        val cancelled = DownloadService.destroyCancelledNotificationIds()
        assertEquals(listOf(7101), cancelled)
        assertFalse(cancelled.contains(7104))
    }
}
