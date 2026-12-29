package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.keepRetryAllowed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Retry/Continue one truth (29 Dec 2026): a row the viewer paused says
 * Continue; a row that stopped on its own (FAILED/PARTIAL device,
 * FAILED/NO_SPACE keep) says Retry everywhere — button, status line,
 * swipe — and Retry resumes the same copy. Before this, a PARTIAL
 * button said Continue while its status line said "tap Retry", and a
 * FAILED status line named two actions ("Continue or Retry") for one
 * button.
 */
class DownloadsRetryConsistencyTest {

    @Test fun deviceResumeLabels() {
        assertEquals("Continue", deviceResumeActionLabel(DeviceDownloadState.PAUSED))
        assertEquals("Retry", deviceResumeActionLabel(DeviceDownloadState.FAILED))
        assertEquals("Retry", deviceResumeActionLabel(DeviceDownloadState.PARTIAL))
        assertNull(deviceResumeActionLabel(DeviceDownloadState.QUEUED))
        assertNull(deviceResumeActionLabel(DeviceDownloadState.DOWNLOADING))
        assertNull(deviceResumeActionLabel(DeviceDownloadState.READY))
    }

    @Test fun keepResumeLabels() {
        assertEquals("Continue", keepResumeActionLabel(KeepState.PAUSED))
        assertEquals("Retry", keepResumeActionLabel(KeepState.FAILED))
        assertEquals("Retry", keepResumeActionLabel(KeepState.NO_SPACE))
        KeepState.values()
            .filter { it !in setOf(KeepState.PAUSED, KeepState.FAILED, KeepState.NO_SPACE) }
            .forEach { assertNull(keepResumeActionLabel(it)) }
    }

    @Test fun statusLineNamesTheSameActionAsTheButton() {
        fun row(state: DeviceDownloadState) = DeviceDownload(
            id = "d1", title = "Echoes", printLabel = "1080p",
            state = state, bytesDownloaded = 10L, bytesTotal = 100L,
            localUri = null, mimeType = "video/mp4", fileName = "echoes.mp4",
        )
        assertEquals("Stopped — tap Retry", deviceStatusLine(row(DeviceDownloadState.FAILED)))
        assertEquals(
            "Half saved — tap Retry to finish",
            deviceStatusLine(row(DeviceDownloadState.PARTIAL)),
        )
    }

    @Test fun keepRetryOnlyWhereTheRowOffersIt() {
        assertTrue(keepRetryAllowed(KeepState.PAUSED))
        assertTrue(keepRetryAllowed(KeepState.FAILED))
        assertTrue(keepRetryAllowed(KeepState.NO_SPACE))
        KeepState.values()
            .filter { it !in setOf(KeepState.PAUSED, KeepState.FAILED, KeepState.NO_SPACE) }
            .forEach { assertFalse(keepRetryAllowed(it)) }
        // Label and permission never disagree.
        KeepState.values().forEach {
            assertEquals(keepRetryAllowed(it), keepResumeActionLabel(it) != null)
        }
    }
}
