package com.raddstream.app.viewmodel

import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026: Detail was silent on cache-keep downloads — only
 * device-file rows reached the pill, so a failed keep (streamhg
 * transient) showed plain "Download" while Downloads said Failed.
 * Pins keep -> pill projection, cross-ledger merge, and the
 * session percent floor. Pure; no ViewModel/device.
 */
class DetailKeepDownloadState20261231Test {

    private fun task(
        id: Long = 7L,
        state: CacheTaskState = CacheTaskState.FAILED,
        lastError: String? = "transient",
        downloaded: Long = 0L,
        total: Long = 0L,
        priority: CachePriority = CachePriority.USER_REQUESTED,
        season: Int = 0,
        episode: Int = 0,
        postId: Int = 42,
        resourceId: String? = "tok720",
    ) = CacheTaskEntity(
        id = id, sourceKey = "src$id", releaseId = postId.toLong(),
        linkKind = "hls_manifest", currentUrl = "", resourceId = resourceId,
        title = "Movie", printLabel = "720p", priority = priority.name,
        state = state.name, totalSizeBytes = total,
        downloadedBytes = downloaded, lastError = lastError,
        season = season, episode = episode, postId = postId,
    )

    @Test fun failedKeepPaintsRetryWithReason() {
        val active = activeKeepForTitle(
            listOf(task()), handles = setOf("tok720"),
            scope = DownloadScope(postId = 42), title = "Movie",
        )
        assertEquals(DeviceDownloadState.FAILED, active?.state)
        assertEquals("Internet stopped the download.", active?.failureReason)
        assertEquals("Retry", active?.let(::downloadMorphTextFor))
        assertTrue(active!!.isKeep)
        assertTrue(downloadMorphDescriptionFor(active).contains("Internet stopped"))
    }

    @Test fun transientParkedPausedKeepIsNotViewerPause() {
        // recordRetry parks non-exhausted transient as PAUSED.
        val active = activeKeepForTitle(
            listOf(task(state = CacheTaskState.PAUSED)),
            handles = emptySet(), scope = DownloadScope(postId = 42),
        )
        assertEquals(DeviceDownloadState.FAILED, active?.state)
        assertEquals("Internet stopped the download.", active?.failureReason)
    }

    @Test fun downloadingKeepPaintsPercent() {
        val active = activeKeepForTitle(
            listOf(task(state = CacheTaskState.LOADING, lastError = null,
                downloaded = 75L, total = 100L)),
            handles = setOf("tok720"), scope = DownloadScope(postId = 42),
        )
        assertEquals(DeviceDownloadState.DOWNLOADING, active?.state)
        assertEquals(75, active?.percent)
        assertEquals("75%", active?.let(::downloadMorphTextFor))
    }

    @Test fun completedKeepPaintsDownloadedGhostDoesNot() {
        val done = activeKeepForTitle(
            listOf(task(state = CacheTaskState.COMPLETED, lastError = null,
                downloaded = 100L, total = 100L)),
            handles = setOf("tok720"), scope = DownloadScope(postId = 42),
        )
        assertEquals(DeviceDownloadState.READY, done?.state)
        assertEquals("Downloaded", done?.let(::downloadMorphTextFor))
        assertNull(activeKeepForTitle(
            listOf(task(state = CacheTaskState.COMPLETED, lastError = null)),
            handles = setOf("tok720"), scope = DownloadScope(postId = 42),
        ))
    }

    @Test fun previewAndOtherEpisodeKeepsNeverPaint() {
        assertNull(activeKeepForTitle(
            listOf(task(priority = CachePriority.AUTO_PREVIEW)),
            handles = setOf("tok720"), scope = DownloadScope(postId = 42),
        ))
        assertNull(activeKeepForTitle(
            listOf(task(season = 1, episode = 2)),
            handles = setOf("tok720"),
            scope = DownloadScope(season = 1, episode = 3, postId = 42),
        ))
    }

    @Test fun downloadedBeatsFailedDuplicateMovingBeatsDownloaded() {
        fun progress(state: DeviceDownloadState, keep: Boolean) =
            DetailDownloadProgress(
                id = if (keep) "keep:1" else "1", handle = "h", label = "720p",
                state = state, progress = null, percent = null,
                bytesDownloaded = 0L, bytesTotal = 0L,
                failureReason = null, stalled = false, isKeep = keep,
            )
        assertEquals(DeviceDownloadState.READY, mergeDetailDownloadCandidates(
            progress(DeviceDownloadState.READY, keep = false),
            progress(DeviceDownloadState.FAILED, keep = true),
        )?.state)
        assertEquals(DeviceDownloadState.DOWNLOADING, mergeDetailDownloadCandidates(
            progress(DeviceDownloadState.READY, keep = false),
            progress(DeviceDownloadState.DOWNLOADING, keep = true),
        )?.state)
        // Tie keeps device row (tap can play its local file).
        assertEquals(false, mergeDetailDownloadCandidates(
            progress(DeviceDownloadState.FAILED, keep = false),
            progress(DeviceDownloadState.FAILED, keep = true),
        )?.isKeep)
    }

    @Test fun percentNeverDropsUnlessBytesRestart() {
        fun progress(percent: Int, bytes: Long) = DetailDownloadProgress(
            id = "keep:7", handle = "h", label = "720p",
            state = DeviceDownloadState.DOWNLOADING,
            progress = percent / 100f, percent = percent,
            bytesDownloaded = bytes, bytesTotal = 1000L,
            failureReason = null, stalled = false, isKeep = true,
        )
        // earnvids shape: 98% then total grows, raw 75%, bytes grew.
        assertEquals(98, monotonicDetailPercent(
            progress(98, 980L), progress(75, 990L))?.percent)
        // Byte restart resets honestly.
        assertEquals(10, monotonicDetailPercent(
            progress(98, 980L), progress(10, 100L))?.percent)
    }
}
