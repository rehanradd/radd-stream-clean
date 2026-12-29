package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Badge and playable truth: READY alone never paints Downloaded.
// The row also needs an address to play through and a proven
// size, or it is a ghost promising a local copy that cannot play.
class DownloadsBadgePredicateTest {

    private fun device(
        state: DeviceDownloadState = DeviceDownloadState.READY,
        localUri: String? = "content://media/movie.mp4",
        bytesDownloaded: Long = 100L,
        bytesTotal: Long = 100L,
    ) = DeviceDownload(
        id = "d1", title = "Movie", printLabel = "720p", state = state,
        bytesDownloaded = bytesDownloaded, bytesTotal = bytesTotal,
        localUri = localUri, mimeType = "video/mp4", fileName = "movie.mp4",
    )

    private fun keep(
        state: KeepState = KeepState.READY,
        streamHandle: String? = "handle-1",
        sourceKey: String = "",
        bytesDownloaded: Long = 100L,
        bytesTotal: Long = 100L,
    ) = KeptItem(
        id = "k1", title = "Movie", printLabel = "720p",
        bytesDownloaded = bytesDownloaded, bytesTotal = bytesTotal,
        state = state, expiresAtMillis = null,
        streamHandle = streamHandle, sourceKey = sourceKey,
    )

    @Test
    fun deviceBadgeNeedsReadyUriAndSize() {
        assertTrue(deviceDownloadIsDownloaded(device()))
        assertFalse(
            deviceDownloadIsDownloaded(
                device(state = DeviceDownloadState.DOWNLOADING),
            ),
        )
        assertFalse(deviceDownloadIsDownloaded(device(localUri = null)))
        assertFalse(deviceDownloadIsDownloaded(device(localUri = "  ")))
        assertFalse(
            deviceDownloadIsDownloaded(
                device(bytesDownloaded = 0L, bytesTotal = 0L),
            ),
        )
        // Either size stamp proves a real file on old rows.
        assertTrue(
            deviceDownloadIsDownloaded(
                device(bytesDownloaded = 0L, bytesTotal = 100L),
            ),
        )
        assertTrue(
            deviceDownloadIsDownloaded(
                device(bytesDownloaded = 100L, bytesTotal = 0L),
            ),
        )
    }

    @Test
    fun keepBadgeAndPlayableNeedReadyAddressAndSize() {
        assertTrue(keptItemIsDownloaded(keep()))
        assertTrue(keep().playable)
        assertTrue(keptItemIsDownloaded(keep(state = KeepState.EXPIRING)))
        assertFalse(keptItemIsDownloaded(keep(state = KeepState.DOWNLOADING)))
        assertFalse(keptItemIsDownloaded(keep(streamHandle = null)))
        assertFalse(keep(streamHandle = null).playable)
        // The engine source key is also an address: local bytes
        // resolve by it even when no stream handle was stored.
        assertTrue(
            keptItemIsDownloaded(
                keep(streamHandle = null, sourceKey = "source-1"),
            ),
        )
        assertFalse(
            keptItemIsDownloaded(
                keep(bytesDownloaded = 0L, bytesTotal = 0L),
            ),
        )
    }

    @Test
    fun ghostReadyRowsNeedAttentionAndNeverCountAsDownloaded() {
        val ghostDevice = DownloadRow.Device(device(localUri = null))
        val ghostKeep = DownloadRow.Keep(keep(streamHandle = null))
        val real = DownloadRow.Device(device())
        assertFalse(downloadRowIsDownloaded(ghostDevice))
        assertFalse(downloadRowIsDownloaded(ghostKeep))
        assertEquals(
            DownloadRowSection.NEEDS_ATTENTION,
            downloadRowSection(ghostDevice),
        )
        assertEquals(
            DownloadRowSection.NEEDS_ATTENTION,
            downloadRowSection(ghostKeep),
        )
        assertEquals(1, downloadedRowCount(listOf(ghostDevice, ghostKeep, real)))
        // A merged row is downloaded when either half proves it:
        // one finished copy plays offline.
        assertTrue(
            downloadRowIsDownloaded(
                DownloadRow.Both(device(), keep(streamHandle = null)),
            ),
        )
        assertTrue(downloadRowIsDownloaded(DownloadRow.Both(device(), keep())))
    }
}
