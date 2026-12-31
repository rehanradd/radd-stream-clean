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
}
