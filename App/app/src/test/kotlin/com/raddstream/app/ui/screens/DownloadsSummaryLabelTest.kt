package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.viewmodel.DownloadRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Approved mockup Downloads header: "3 items \u2022 2.1 GB". */
class DownloadsSummaryLabelTest {
    private fun row(id: String, total: Long, downloaded: Long = total) = DownloadRow.Device(
        DeviceDownload(
            id = id, title = id, printLabel = "720p", state = DeviceDownloadState.READY,
            bytesDownloaded = downloaded, bytesTotal = total, localUri = null,
            mimeType = "video/mp4", fileName = "$id.mp4",
        ),
    )

    @Test
    fun summaryCountsItemsAndKnownSize() {
        assertNull(downloadsSummaryLabel(emptyList()))
        assertEquals("1 item \u2022 700 MB", downloadsSummaryLabel(listOf(row("a", 700_000_000L))))
        assertEquals(
            "3 items \u2022 2.1 GB",
            downloadsSummaryLabel(listOf(row("a", 1_000_000_000L), row("b", 800_000_000L), row("c", 300_000_000L))),
        )
        assertEquals("1 item", downloadsSummaryLabel(listOf(row("a", 0L, 0L))))
    }
}
