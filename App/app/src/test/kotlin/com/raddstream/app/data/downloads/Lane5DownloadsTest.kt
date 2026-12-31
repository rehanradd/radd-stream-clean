package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane 5 (Downloads): resume copy-lock vs substitution, READY-file
 * truth, stalled speed/ETA honesty, delete-Undo same-copy re-queue.
 * Pure verdicts only — fsync/commit wiring is in the service/repo.
 */
class Lane5DownloadsTest {

    @Test
    fun resumeOffsetKeptOnlyForSameFile() {
        // Same handle, same size, no substitution: keep offset.
        assertTrue(
            resumeKeepsOffsetForResolve("h1", null, null, 1_000L, 1_000L),
        )
        assertTrue(
            resumeKeepsOffsetForResolve("h1", "h1", false, 1_000L, 1_000L),
        )
        // Substitution at same size/band is a DIFFERENT file: appending
        // its tail to the old head splices two copies.
        assertFalse(
            resumeKeepsOffsetForResolve("h1", "h2", true, 1_000L, 1_000L),
        )
        assertFalse(
            resumeKeepsOffsetForResolve("h1", "h2", null, 1_000L, 1_000L),
        )
        assertFalse(
            resumeKeepsOffsetForResolve("h1", null, true, 1_000L, 1_000L),
        )
        // Different or unknown size never keeps the offset.
        assertFalse(
            resumeKeepsOffsetForResolve("h1", null, null, 999L, 1_000L),
        )
        assertFalse(
            resumeKeepsOffsetForResolve("h1", null, null, null, 1_000L),
        )
        assertFalse(
            resumeKeepsOffsetForResolve("h1", null, null, 1_000L, 0L),
        )
    }

    @Test
    fun readyFileMissingOnlyWhenProvablyGone() {
        assertTrue(readyFileMissing(DeviceDownloadState.READY, null, null))
        assertTrue(readyFileMissing(DeviceDownloadState.READY, "  ", true))
        assertTrue(
            readyFileMissing(DeviceDownloadState.READY, "file:///x.mp4", false),
        )
        assertFalse(
            readyFileMissing(DeviceDownloadState.READY, "file:///x.mp4", true),
        )
        // Unprovable URI is trusted, never condemned.
        assertFalse(
            readyFileMissing(DeviceDownloadState.READY, "content://x/1", null),
        )
        // Non-READY rows are not judged by the reconcile.
        assertFalse(readyFileMissing(DeviceDownloadState.PAUSED, null, false))
        assertFalse(
            readyFileMissing(DeviceDownloadState.DOWNLOADING, null, false),
        )
    }

    @Test
    fun readyFileLengthZeroIsProvablyGoneUnknownIsTrusted() {
        // Team5 offline: a zero-length READY file is a truncated
        // shell, not "Ready offline"; unmeasurable stays trusted.
        assertEquals(true, readyFileLengthPresent(823_000_000L))
        assertEquals(false, readyFileLengthPresent(0L))
        assertNull(readyFileLengthPresent(-1L))
    }

    @Test
    fun orphanedDownloadingRequeuesOnlyDownloading() {
        // Team5 offline: service restart in a live process — the
        // dead instance's DOWNLOADING row re-queues with its bytes;
        // PREPARING (repository pipeline) and READY are untouched.
        val rows = listOf(
            DeviceDownloadEntity(
                id = "1", state = DeviceDownloadState.DOWNLOADING,
                bytesDownloaded = 500L,
            ),
            DeviceDownloadEntity(
                id = "2", state = DeviceDownloadState.PAUSED,
                pauseKind = DeviceDownloadPauseKind.PREPARING,
            ),
            DeviceDownloadEntity(
                id = "3", state = DeviceDownloadState.READY,
                localUri = "file:///x.mp4",
            ),
        )
        val (recovered, changed) = recoverOrphanedDownloadingEntries(rows)
        assertTrue(changed)
        assertEquals(DeviceDownloadState.QUEUED, recovered[0].state)
        assertEquals(500L, recovered[0].bytesDownloaded)
        assertEquals(DeviceDownloadState.PAUSED, recovered[1].state)
        assertEquals(DeviceDownloadState.READY, recovered[2].state)
        val (_, unchanged) = recoverOrphanedDownloadingEntries(
            listOf(rows[2]),
        )
        assertFalse(unchanged)
    }

    @Test
    fun stalledRowHasNoSpeedOrEta() {
        val movedAt = 100_000L
        val stalled = isStalledDownload(
            DeviceDownloadState.DOWNLOADING, 500L,
            500L to movedAt, movedAt + DOWNLOAD_STALL_AFTER_MS + 1,
        )
        assertTrue(stalled)
        assertEquals(0L to null, honestLiveRate(stalled, 2_000_000L to 300L))
        // Moving / paused rows keep their real rate.
        assertFalse(
            isStalledDownload(
                DeviceDownloadState.DOWNLOADING, 600L,
                500L to movedAt, movedAt + DOWNLOAD_STALL_AFTER_MS + 1,
            ),
        )
        assertFalse(
            isStalledDownload(
                DeviceDownloadState.PAUSED, 500L,
                500L to movedAt, movedAt + DOWNLOAD_STALL_AFTER_MS + 1,
            ),
        )
        assertEquals(
            2_000_000L to 300L,
            honestLiveRate(false, 2_000_000L to 300L),
        )
        assertEquals(0L to null, honestLiveRate(false, null))
    }

    @Test
    fun undoRequeuesSameCopyFreshRow() {
        val removed = DeviceDownloadEntity(
            id = "old-id",
            handle = "handle-1",
            url = "https://minted.example/file.mp4",
            title = "Title",
            printLabel = "720p",
            fileName = "Title.mp4",
            bytesDownloaded = 900L,
            bytesTotal = 1_000L,
            state = DeviceDownloadState.READY,
            localUri = "file:///movies/Title.mp4",
            attempts = 6,
            band = "720p",
            recipePlanJson = "{\"plan\":1}",
            copyId = 42L,
            recipeId = "r1",
            exactTotalBytes = 1_000L,
            sidecarUris = listOf("file:///movies/Title.srt"),
        )
        val restored = undoneDownloadEntity(removed, "new-id", 123L)!!
        assertEquals("new-id", restored.id)
        assertEquals(DeviceDownloadState.QUEUED, restored.state)
        assertEquals(0L, restored.bytesDownloaded)
        assertNull(restored.localUri)
        assertEquals(0, restored.attempts)
        assertEquals(123L, restored.enqueuedAt)
        // Same copy identity survives; minted URL does not.
        assertEquals("handle-1", restored.handle)
        assertEquals("recipe://handle-1", restored.url)
        assertEquals(42L, restored.copyId)
        assertEquals("r1", restored.recipeId)
        assertEquals("720p", restored.band)
        assertEquals(1_000L, restored.exactTotalBytes)
        assertTrue(restored.sidecarUris.isEmpty())
        // Nothing to re-fetch from: no Undo row.
        assertNull(
            undoneDownloadEntity(
                removed.copy(handle = "", recipePlanJson = null),
                "x", 0L,
            ),
        )
    }
}
