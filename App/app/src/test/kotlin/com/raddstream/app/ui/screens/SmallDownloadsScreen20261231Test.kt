package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadSpeed
import com.raddstream.app.viewmodel.DownloadRow
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.KeptItem
import com.raddstream.app.viewmodel.StorageInfo
import com.raddstream.app.viewmodel.downloadsSavedBytes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Small-issues lane 6: Downloads screen truth pins. */
class SmallDownloadsScreen20261231Test {

    private fun device(
        downloaded: Long = 106_000L,
        total: Long = 2_000_000_000L,
        state: DeviceDownloadState = DeviceDownloadState.DOWNLOADING,
        localUri: String? = null,
    ) = DeviceDownload(
        id = "d1", title = "Dhurandhar", printLabel = "720p",
        state = state, bytesDownloaded = downloaded, bytesTotal = total,
        localUri = localUri, mimeType = "video/mp4", fileName = "d.mp4",
    )

    private fun keep(
        downloaded: Long = 500L,
        state: KeepState = KeepState.READY,
        streamHandle: String? = null,
        sourceKey: String = "",
    ) = KeptItem(
        id = "k1", title = "Dhurandhar", printLabel = "720p",
        bytesDownloaded = downloaded, bytesTotal = 1_000L,
        state = state, expiresAtMillis = null,
        streamHandle = streamHandle, sourceKey = sourceKey,
    )

    @Test
    fun screenshotEtaReadsTwoHoursSeventeenNotThree() {
        // 106 KB of 2.0 GB at 244 KB/s: 0% and about 2 hr 17 min.
        val eta = DownloadSpeed.etaSeconds(2_000_000_000L, 106_000L, 244_000L)
        assertEquals("2 hr 17 min left", simpleEtaText(eta, stalled = false))
        assertEquals(0, device().percent)
    }

    @Test
    fun approximateTotalKeepsItsApproxMarkOnTheRow() {
        assertEquals(
            "Original · 720p · ≈ 2.0 GB",
            downloadRowTagLine(
                null, "720p", 2_000_000_000L,
                languageLabel = "Original", totalApprox = true,
            ),
        )
        assertEquals(
            "Original · 720p · 2.0 GB",
            downloadRowTagLine(
                null, "720p", 2_000_000_000L,
                languageLabel = "Original", totalApprox = false,
            ),
        )
    }

    @Test
    fun ghostReadyRowsAreNotReadyOffline() {
        assertFalse(deviceReadyOffline(device(state = DeviceDownloadState.READY)))
        assertTrue(
            deviceReadyOffline(
                device(state = DeviceDownloadState.READY, localUri = "file:///d.mp4"),
            ),
        )
        assertFalse(keepReadyOffline(keep()))
        assertTrue(keepReadyOffline(keep(streamHandle = "h")))
        assertTrue(keepReadyOffline(keep(sourceKey = "k")))
        assertFalse(keepReadyOffline(keep(state = KeepState.DOWNLOADING, streamHandle = "h")))
    }

    @Test
    fun savedBytesCountMergedRowOnce() {
        val both = DownloadRow.Both(device(downloaded = 700L), keep(downloaded = 500L))
        assertEquals(700L, downloadsSavedBytes(listOf(both)))
        assertEquals(
            0L,
            downloadsSavedBytes(listOf(DownloadRow.Device(device(downloaded = -5L)))),
        )
    }

    @Test
    fun zeroFreeBytesIsLowSpace() {
        assertTrue(StorageInfo(freeBytes = 0L, totalBytes = 64_000_000_000L).lowSpace)
    }

    @Test
    fun deferredDownloadNowAndQueuedSwipePauseAreReachable() {
        val screen = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt",
        ).readText()
        val row = screen.substringAfter("internal fun DeviceDownloadRow")
            .substringBefore("/** One honest sentence per DownloadManager state.")
        // canPause covers QUEUED, so the Wi-Fi override must be
        // checked first or its icon can never paint.
        assertTrue(
            row.indexOf("isDeferred && item.state") in 0 until row.indexOf("item.canPause ->"),
        )
        val swipe = screen.substringAfter("private fun downloadSwipeActions")
            .substringBefore("/**\n * D19: the swipe box")
        assertTrue(swipe.contains("KeepState.DOWNLOADING, KeepState.QUEUED"))
        assertEquals(
            2,
            Regex("item\\.state == DeviceDownloadState\\.QUEUED -> \\{ \\{ viewModel\\.pauseDownload")
                .findAll(swipe).count(),
        )
    }

    @Test
    fun finishingRowStalledVerdictReceivesTheTotal() {
        val repo = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/DeviceDownloadsRepository.kt",
        ).readText()
        val toUi = repo.substringAfter("private fun DeviceDownloadEntity.toUi()")
            .substringBefore("/** Live (speed, ETA) per download")
        val stalled = toUi.substringAfter("stalled = isStalledDownload(")
            .substringBefore("posterUrl = posterUrl")
        assertTrue(stalled.contains("bytesTotal"))
    }
}
