package com.raddstream.app.data.downloads

import com.raddstream.app.viewmodel.DownloadRow
import com.raddstream.app.viewmodel.queuedDevicePositions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Lane C 3864: season rows all episodes (one row per copy+band),
 * frozen total, FIFO queue positions. Pump/launch atomicity is
 * structural (lock around claim) — pinned here via the pure
 * queue-order rules the pumps and labels share.
 */
class LaneC3864DownloadsTest {

    private fun row(
        id: String,
        episode: Int,
        band: String? = "720p",
        handle: String = "h-$id",
        fileName: String = "Signal 720p.mkv",
        enqueuedAt: Long = episode * 1000L,
        state: DeviceDownloadState = DeviceDownloadState.QUEUED,
    ) = DeviceDownloadEntity(
        id = id, handle = handle, title = "Signal", printLabel = "720p",
        fileName = fileName, band = band, season = 1, episode = episode,
        enqueuedAt = enqueuedAt, state = state,
    )

    @Test
    fun `season episodes sharing title and filename are not duplicates`() {
        val e1 = row("e1", episode = 1)
        // E2/E3: same title, same prepare filename template, even a
        // shared runner-up handle — different episode = own row.
        val scope2 = DownloadScope(season = 1, episode = 2)
        assertNull(
            findDuplicateDownload(
                listOf(e1), "h-e2", "Signal", "Signal 720p.mkv",
                listOf("h-e1"), scope2, "720p",
            ),
        )
        assertNull(
            findDuplicateDownload(
                listOf(e1), "h-e1", "Signal", "Signal 720p.mkv",
                emptyList(), DownloadScope(season = 1, episode = 3), "720p",
            ),
        )
        // Same episode + same band + same filename = duplicate (one row).
        assertSame(
            e1,
            findDuplicateDownload(
                listOf(e1), "fresh-handle", "Signal", "Signal 720p.mkv",
                emptyList(), DownloadScope(season = 1, episode = 1), "720p",
            ),
        )
    }

    @Test
    fun `same copy at a different band is its own row`() {
        val e1 = row("e1", episode = 1, band = "720p")
        assertNull(
            findDuplicateDownload(
                listOf(e1), "h-e1", "Signal", "Signal 720p.mkv",
                emptyList(), DownloadScope(season = 1, episode = 1), "1080p",
            ),
        )
        // Unknown band keeps the old proof (old rows carry none).
        val old = row("old", episode = 1, band = null)
        assertSame(
            old,
            findDuplicateDownload(
                listOf(old), "h-old", "Signal", null,
                emptyList(), DownloadScope(season = 1, episode = 1), "1080p",
            ),
        )
    }

    @Test
    fun `proven total never moves and estimate freezes never shrinks`() {
        val proven = 800_000_000L
        // Host ticks claiming a different total cannot move it.
        assertEquals(proven, frozenDownloadTotal(proven, 951_000_000L, 100L, frozen = true))
        assertEquals(proven, frozenDownloadTotal(proven, 600_000_000L, 100L, frozen = true))
        assertEquals(proven, frozenDownloadTotal(proven, 0L, 100L, frozen = true))
        // 3926: a frozen total NEVER grows, even past it — re-adopting
        // the live estimate every tick grew the shown size all download.
        assertEquals(
            proven,
            frozenDownloadTotal(proven, 951_000_000L, 810_000_000L, frozen = true),
        )
        // 3902: approximate total freezes too — ticks never move it,
        // never shrink it. Exact proof at/above replaces it.
        assertEquals(
            proven,
            frozenDownloadTotal(proven, 951_000_000L, 100L, frozen = false),
        )
        assertEquals(
            proven,
            frozenDownloadTotal(proven, 100_000_000L, 100L, frozen = false),
        )
        assertEquals(
            951_000_000L,
            frozenDownloadTotal(
                proven, 951_000_000L, 100L, frozen = false, reportedExact = true,
            ),
        )
        assertEquals(
            proven,
            frozenDownloadTotal(
                proven, 700_000_000L, 100L, frozen = false, reportedExact = true,
            ),
        )
        // No stored total yet: reported wins.
        assertEquals(123L, frozenDownloadTotal(0L, 123L, 0L, frozen = false))
    }

    @Test
    fun `queue positions are fifo by enqueue time`() {
        fun download(id: String, episode: Int, at: Long) = DeviceDownload(
            id = id, title = "Signal", printLabel = "720p",
            state = DeviceDownloadState.QUEUED,
            bytesDownloaded = 0L, bytesTotal = 100L, localUri = null,
            mimeType = "video/mp4", fileName = "$id.mkv",
            enqueuedAt = at,
            scope = DownloadScope(season = 1, episode = episode),
        )
        // Display order is newest-first; positions must still read
        // E1 next, then E2, then E3.
        val rows = listOf(
            DownloadRow.Device(download("e3", 3, 3000L)),
            DownloadRow.Device(download("e1", 1, 1000L)),
            DownloadRow.Device(download("e2", 2, 2000L)),
        )
        assertEquals(
            mapOf("e1" to 1, "e2" to 2, "e3" to 3),
            queuedDevicePositions(rows),
        )
        // Ledger pump picks the same head.
        assertEquals(
            "e1",
            nextQueuedEntry(listOf(row("e3", 3), row("e1", 1), row("e2", 2)))?.id,
        )
    }
}
