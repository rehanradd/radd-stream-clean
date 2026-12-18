package com.raddstream.app.player

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.frozenDownloadTotal
import com.raddstream.app.data.downloads.frozenEstimateTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3926 P0: offline downloaded play, frozen size, pause in Starting. */
class OfflineDownloadP0Test {

    @Test
    fun `local copy classification - hls manifest ts and files`() {
        assertEquals("hls" to "application/x-mpegURL",
            localPlaybackProtocolMime("https://cdn.example/v/playlist.m3u8?sig=abc"))
        assertEquals("dash", localPlaybackProtocolMime("file:///x/manifest.mpd").first)
        assertEquals("progressive" to "video/mp2t",
            localPlaybackProtocolMime("file:///Movies/RaddStream/Pyaade.ts"))
        assertEquals("progressive" to "video/x-matroska",
            localPlaybackProtocolMime("file:///Movies/RaddStream/Bandaa.mkv"))
        // Extensionless content URI: progressive + no mime (sniff bytes).
        assertEquals("progressive" to null,
            localPlaybackProtocolMime("content://media/external/video/media/42"))
    }

    @Test
    fun `local uri detection`() {
        assertTrue(isLocalPlaybackUri("content://media/external/video/media/42"))
        assertTrue(isLocalPlaybackUri("file:///Movies/x.mp4"))
        assertTrue(isLocalPlaybackUri("http://127.0.0.1:8080/file"))
        assertFalse(isLocalPlaybackUri("https://cdn.example/x.m3u8"))
        assertFalse(isLocalPlaybackUri(null))
    }

    @Test
    fun `frozen size never grows after overflow adoption`() {
        // Tiny seed, downloaded past it: adopt reported once (unfrozen).
        assertEquals(1_000L, frozenDownloadTotal(900L, 950L, 1_000L, frozen = false))
        // Once frozen, later ticks claiming bigger totals never move it.
        assertEquals(1_000L, frozenDownloadTotal(1_000L, 1_400L, 1_200L, frozen = true))
        assertEquals(1_000L, frozenDownloadTotal(1_000L, 2_000L, 1_900L, frozen = true))
        // HLS estimate mirror: locked estimate stays.
        assertEquals(900L, frozenEstimateTotal(900L, 1_400L, 1_200L, locked = true))
        assertEquals(1_400L, frozenEstimateTotal(900L, 1_400L, 1_200L, locked = false))
    }

    @Test
    fun `pause works while queued starting and downloading`() {
        fun row(state: DeviceDownloadState) = DeviceDownload(
            id = "1", title = "Bandaa", printLabel = "720p", state = state,
            bytesDownloaded = 0L, bytesTotal = 0L, localUri = null,
            mimeType = "video/mp4", fileName = "bandaa.mp4",
        )
        assertTrue(row(DeviceDownloadState.QUEUED).canPause)
        assertTrue(row(DeviceDownloadState.DOWNLOADING).canPause)
        assertFalse(row(DeviceDownloadState.PAUSED).canPause)
        assertFalse(row(DeviceDownloadState.READY).canPause)
    }
}
