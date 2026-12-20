package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.viewmodel.KeepState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsStateLabelTest {
    @Test fun deviceRemoveLabels() {
        assertEquals("Delete", deviceRemoveLabel(DeviceDownloadState.READY))
        DeviceDownloadState.values().filter { it != DeviceDownloadState.READY }
            .forEach { assertEquals("Cancel", deviceRemoveLabel(it)) }
    }
    @Test fun keepRemoveLabels() {
        listOf(KeepState.READY, KeepState.EXPIRING, KeepState.EXPIRED)
            .forEach { assertEquals("Delete", keepRemoveLabel(it)) }
        KeepState.values().filter { it !in listOf(KeepState.READY, KeepState.EXPIRING, KeepState.EXPIRED) }
            .forEach { assertEquals("Cancel", keepRemoveLabel(it)) }
    }
    @Test fun keepActionLabelsCoverEveryState() {
        assertEquals("Delete", keepActionLabel(KeepState.READY))
        assertEquals("Cancel", keepActionLabel(KeepState.DOWNLOADING))
        assertEquals("Cancel", keepActionLabel(KeepState.QUEUED))
        assertEquals("Cancel", keepActionLabel(KeepState.PAUSED))
        assertEquals("Retry", keepActionLabel(KeepState.FAILED))
        assertEquals("Retry", keepActionLabel(KeepState.NO_SPACE))
        assertEquals("Dismiss", keepActionLabel(KeepState.GATED))
        assertTrue(KeepState.values().all { !keepActionLabel(it).isNullOrBlank() })
    }
    @Test fun confirmDialogCopy() {
        assertEquals("Delete download?", downloadRemoveConfirmTitle("Delete"))
        assertEquals("Cancel download?", downloadRemoveConfirmTitle("Cancel"))
        assertEquals("Ep 1 will be removed from this device.", downloadRemoveConfirmBody("Delete", " Ep 1 "))
        assertEquals("Ep 1 will stop and be removed from Downloads.", downloadRemoveConfirmBody("Cancel", "Ep 1"))
        assertEquals("This download will be removed from this device.", downloadRemoveConfirmBody("delete", " "))
    }
}
