package com.raddstream.app.viewmodel

import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.cache.SchedulableTask
import com.raddstream.app.data.cache.SchedulerPolicy
import com.raddstream.app.data.cache.SchedulerPolicySelector
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.clampFrozenEstimate
import com.raddstream.app.data.downloads.manifestTotalBytes
import com.raddstream.app.data.downloads.shouldFreezeEstimate
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.screens.formatMiB
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane C 3856: FIFO one-active, frozen estimate, one row, one byte format. */
class LaneC3856DownloadsTest {

    @Test
    fun `season keeps start two at a time in enqueue order`() {
        fun task(id: Long, at: Long) = SchedulableTask(
            taskId = id, priority = CachePriority.USER_REQUESTED,
            estimatedRemainingBytes = 100L, enqueueElapsedRealtime = at,
            isRunning = false,
        )
        // Same enqueue stamp (one season tap): insertion order E1,E2,E3.
        val decision = SchedulerPolicySelector.select(
            listOf(task(3, 100), task(1, 100), task(2, 100)),
            NetworkClass.WIFI, SchedulerPolicy(),
        )
        // Lane3: default 2 parallel titles, FIFO E1 then E2.
        assertEquals(listOf(1L, 2L), decision.startTaskIds)
        assertEquals(2, SchedulerPolicy().maxConcurrent)
    }

    @Test
    fun `frozen estimate cannot walk 756 to 951`() {
        val frozen = 756_000_000L
        // 3902: raw estimate jumps; painted total does not move at all.
        val clamped = clampFrozenEstimate(frozen, 951_000_000L, 400_000_000L)!!
        assertEquals(frozen, clamped)
        assertEquals(
            frozen,
            clampFrozenEstimate(frozen, 100_000_000L, 400_000_000L),
        )
        // Downloaded past frozen proves it wrong: raw wins.
        assertEquals(
            951_000_000L,
            clampFrozenEstimate(frozen, 951_000_000L, 800_000_000L),
        )
        assertTrue(shouldFreezeEstimate(10, 0L))
        assertTrue(shouldFreezeEstimate(0, 32_000_000L))
    }

    @Test
    fun `manifest total is exact from byte ranges else declared rate`() {
        val ranged = """
            #EXTM3U
            #EXT-X-TARGETDURATION:10
            #EXTINF:10.0,
            #EXT-X-BYTERANGE:1000@0
            seg.ts
            #EXTINF:10.0,
            #EXT-X-BYTERANGE:2000@1000
            seg.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        assertEquals(3000L, manifestTotalBytes(ranged))
        val plain = """
            #EXTM3U
            #EXTINF:100.0,
            a.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        // Average bandwidth 800 kbps x 100 s / 8 = 10 MB.
        assertEquals(10_000_000L, manifestTotalBytes(plain, averageBandwidth = 800_000L))
        assertNull(manifestTotalBytes(plain))
    }

    @Test
    fun `paused keep with unknown band merges into its save row`() {
        val scope = DownloadScope(season = 1, episode = 1, postId = 42)
        val device = DeviceDownload(
            id = "d1", title = "Poison", printLabel = "720p",
            state = DeviceDownloadState.DOWNLOADING,
            bytesDownloaded = 10L, bytesTotal = 100L,
            localUri = null, mimeType = "video/mp4", fileName = "p.mp4",
            handle = "h1", band = "720p", scope = scope,
        )
        val pausedKeep = KeptItem(
            id = "7", title = "Poison", printLabel = "720p",
            bytesDownloaded = 10L, bytesTotal = 0L, state = KeepState.PAUSED,
            expiresAtMillis = null, streamHandle = "h1", scope = scope, band = null,
        )
        val rows = mergeDownloadRows(listOf(device), listOf(pausedKeep))
        assertEquals(1, rows.size)
        assertTrue(rows[0] is DownloadRow.Both)
        // Known different band still never merges.
        assertEquals(
            2,
            mergeDownloadRows(listOf(device), listOf(pausedKeep.copy(band = "480p"))).size,
        )
    }

    @Test
    fun `same bytes read the same everywhere`() {
        val bytes = 793_000_000L
        assertEquals(formatMiB(bytes), QualityOption.formatBytes(bytes))
        assertEquals("793 MB", QualityOption.formatBytes(bytes))
        assertEquals("1.4 GB", QualityOption.formatBytes(1_400_000_000L))
    }
}
