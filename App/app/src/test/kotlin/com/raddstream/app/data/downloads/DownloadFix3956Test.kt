package com.raddstream.app.data.downloads

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Build 3956 device flaws (18 Dec 2026): completed OT-8 download
 * unplayable offline+online, size totals jumping mid-download
 * (Eetha 1.9→8.1 GB, OT-8 251 MB→1.1 GB), false not-enough-space,
 * speed/ETA stalls, Attempt 6/6 network failures, Nine at 31 KB/s.
 * Each test pins one root-cause fix.
 */
class DownloadFix3956Test {

    // ── OT-8: segment integrity ─────────────────────────────────────

    @Test
    fun htmlErrorPageSegmentIsNotMedia() {
        val html = "<html><body>403 Forbidden</body></html>".toByteArray()
        assertFalse(segmentBytesLookLikeMedia(html, HlsSegmentFamily.TS))
        assertFalse(segmentBytesLookLikeMedia(html, HlsSegmentFamily.MP4))
        assertFalse(
            segmentBytesLookLikeMedia(
                "#EXTM3U\n#EXTINF:0.5,\nseg.ts".toByteArray(), HlsSegmentFamily.TS,
            ),
        )
        assertFalse(segmentBytesLookLikeMedia(ByteArray(0), HlsSegmentFamily.TS))
        // Subtitles are text by design — never sniffed.
        assertTrue(segmentBytesLookLikeMedia("WEBVTT".toByteArray(), HlsSegmentFamily.NONE))
    }

    @Test
    fun tsSegmentNeedsSyncBytes() {
        val good = ByteArray(376)
        good[0] = 0x47
        good[188] = 0x47
        assertTrue(segmentBytesLookLikeMedia(good, HlsSegmentFamily.TS))
        val corrupt = ByteArray(376) { 0x11 }
        assertFalse(segmentBytesLookLikeMedia(corrupt, HlsSegmentFamily.TS))
    }

    @Test
    fun mp4SegmentNeedsKnownBox() {
        val moof = ByteArray(16)
        "moof".toByteArray().copyInto(moof, 4)
        assertTrue(segmentBytesLookLikeMedia(moof, HlsSegmentFamily.MP4))
        val junk = ByteArray(16) { 0x22 }
        assertFalse(segmentBytesLookLikeMedia(junk, HlsSegmentFamily.MP4))
    }

    private class FakeFetcher(
        private val playlist: String,
        private val bytes: Map<String, ByteArray>,
        private val rangeCode: Int = 206,
        private val truncateRangeTo: Int = -1,
    ) : HlsFileFetcher {
        override suspend fun fetchText(url: String, headers: Map<String, String>) =
            HlsFileTextFetch(playlist, url, 200)

        override suspend fun fetchBytes(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
        ): HlsFileBytesFetch {
            val body = bytes[url] ?: return HlsFileBytesFetch(ByteArray(0), 404)
            if (range == null) return HlsFileBytesFetch(body, 200)
            val start = range.first.toInt()
            var end = minOf(range.last.toInt(), body.size - 1)
            if (truncateRangeTo >= 0) end = minOf(end, start + truncateRangeTo - 1)
            if (start > end) return HlsFileBytesFetch(ByteArray(0), 416)
            return HlsFileBytesFetch(body.copyOfRange(start, end + 1), rangeCode)
        }
    }

    private class MemorySink : HlsFileSink {
        private val out = ByteArrayOutputStream()
        override fun length(): Long = out.size().toLong()
        override fun append(bytes: ByteArray) = out.write(bytes)
        fun bytes(): ByteArray = out.toByteArray()
    }

    private fun tsSegment(): ByteArray {
        val seg = ByteArray(376)
        seg[0] = 0x47
        seg[188] = 0x47
        return seg
    }

    @Test
    fun htmlSegmentFailsInsteadOfLandingReadyCorrupt() = runBlocking {
        val playlist = "#EXTM3U\n#EXTINF:0.5,\nseg0.ts\n#EXTINF:0.5,\nseg1.ts\n#EXT-X-ENDLIST\n"
        val fetcher = FakeFetcher(
            playlist,
            mapOf(
                "https://example.invalid/seg0.ts" to tsSegment(),
                "https://example.invalid/seg1.ts" to
                    "<html>error</html>".toByteArray(),
            ),
        )
        val sink = MemorySink()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download("https://example.invalid/media.m3u8", sink, null) {}
        assertTrue(outcome is HlsFileOutcome.Failed)
        // Only the proven first segment is on disk; resume re-fetches seg1.
        assertEquals(376, sink.bytes().size)
    }

    @Test
    fun shortByteRangeSegmentFailsInsteadOfAppendingHole() = runBlocking {
        val playlist = "#EXTM3U\n#EXT-X-BYTERANGE:100@0\n#EXTINF:0.5,\nfile.bin\n#EXT-X-ENDLIST\n"
        val fetcher = FakeFetcher(
            playlist,
            mapOf("https://example.invalid/file.bin" to ByteArray(100) { 0x47 }),
            truncateRangeTo = 40,
        )
        val sink = MemorySink()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download("https://example.invalid/media.m3u8", sink, null) {}
        assertTrue(outcome is HlsFileOutcome.Failed)
        assertEquals(0, sink.bytes().size)
    }

    // ── Totals jump ─────────────────────────────────────────────────

    @Test
    fun noEstimateYetNeverFreezesAtDownloadedBytes() {
        // Bandwidth unknown: raw estimate null must stay unknown,
        // not freeze at the stub bytes downloaded so far.
        assertNull(frozenEstimateTotal(null, null, downloaded = 5_000_000L))
        assertEquals(900L, frozenEstimateTotal(900L, null, downloaded = 1_200L))
        // Repo twin: overflow with no reported estimate keeps current.
        assertEquals(900L, frozenDownloadTotal(900L, 0L, 1_200L, frozen = false))
    }

    @Test
    fun initialEstimateContradictedByManifestIsDropped() {
        // OT-8: 251 MB label, ~1.1 GB manifest — manifest wins early.
        assertEquals(
            1_100_000_000L,
            sanitizedInitialEstimate(251_000_000L, 1_100_000_000L),
        )
        // Eetha: 8.1 GB estimate, 1.9 GB manifest.
        assertEquals(
            1_900_000_000L,
            sanitizedInitialEstimate(8_100_000_000L, 1_900_000_000L),
        )
        // Plausible estimate stands; no manifest proof keeps initial.
        assertEquals(900L, sanitizedInitialEstimate(900L, 1_000L))
        assertEquals(900L, sanitizedInitialEstimate(900L, null))
        assertEquals(1_000L, sanitizedInitialEstimate(null, 1_000L))
    }

    @Test
    fun manifestEstimateUsesDurationAndRate() {
        val playlist = HlsFilePlaylist.parseMediaPlaylist(
            "#EXTM3U\n#EXTINF:10.0,\na.ts\n#EXTINF:10.0,\nb.ts\n#EXT-X-ENDLIST\n",
        )
        // 20 s at 8 Mbit/s average = 20 MB.
        assertEquals(20_000_000L, manifestEstimateBytes(playlist, 0L, 8_000_000L))
        assertNull(manifestEstimateBytes(playlist, 0L, 0L))
    }

    @Test
    fun transportMismatchOnlyFailsWithBytesOnDisk() {
        assertFalse(
            DownloadService.transportMismatchFailsDrive(1_900_000_000L, 8_100_000_000L, 0L),
        )
        assertTrue(
            DownloadService.transportMismatchFailsDrive(1_900_000_000L, 8_100_000_000L, 10L),
        )
        assertFalse(DownloadService.transportMismatchFailsDrive(100L, 100L, 10L))
    }

    // ── False not-enough-space ──────────────────────────────────────

    @Test
    fun approximateSizeNeverHardRefusesBeyondFloor() {
        // Eetha: 8.1 GB estimate, 4 GB free, real file 1.9 GB.
        assertEquals(
            DeviceFileSpaceVerdict.Ok,
            deviceFileFreeSpaceVerdict(4_000_000_000L, 8_100_000_000L, sizeExact = false),
        )
        // Below the floor still refuses, naming the floor.
        val verdict = deviceFileFreeSpaceVerdict(100_000_000L, 8_100_000_000L, sizeExact = false)
        assertTrue(verdict is DeviceFileSpaceVerdict.NotEnough)
        assertEquals(
            DEVICE_DOWNLOAD_SPACE_FLOOR_BYTES,
            (verdict as DeviceFileSpaceVerdict.NotEnough).neededBytes,
        )
        // Proven exact size still refuses up front.
        assertTrue(
            deviceFileFreeSpaceVerdict(4_000_000_000L, 8_100_000_000L, sizeExact = true)
                is DeviceFileSpaceVerdict.NotEnough,
        )
    }

    // ── Attempt 6/6 ─────────────────────────────────────────────────

    @Test
    fun pauseResumeBurnsNoAttempt() {
        assertEquals(3, attemptsForResume(DeviceDownloadState.PAUSED, 3))
        assertEquals(4, attemptsForResume(DeviceDownloadState.FAILED, 3))
        assertEquals(4, attemptsForResume(DeviceDownloadState.PARTIAL, 3))
    }

    @Test
    fun realProgressResetsConsecutiveFailureCap() {
        // Drive moved 100 MB then network failed at attempt 6: the
        // copy works, this is the first consecutive failure.
        assertEquals(
            1,
            attemptsAfterFailure(
                attempts = 6,
                bytesAtLastAttempt = 500_000_000L,
                downloaded = 600_000_000L,
            ),
        )
        // No progress: cap keeps counting.
        assertEquals(
            6,
            attemptsAfterFailure(
                attempts = 6,
                bytesAtLastAttempt = 500_000_000L,
                downloaded = 501_000_000L,
            ),
        )
    }

    @Test
    fun transientDriveRetryIsBounded() {
        assertTrue(
            DownloadService.shouldRetryDriveInPlace(
                DeviceDownloadErrorKind.TRANSFER_FAILED, driveRetriesUsed = 0,
            ),
        )
        assertTrue(
            DownloadService.shouldRetryDriveInPlace(
                DeviceDownloadErrorKind.RATE_LIMITED, driveRetriesUsed = 1,
            ),
        )
        assertFalse(
            DownloadService.shouldRetryDriveInPlace(
                DeviceDownloadErrorKind.TRANSFER_FAILED, driveRetriesUsed = 2,
            ),
        )
        assertFalse(
            DownloadService.shouldRetryDriveInPlace(
                DeviceDownloadErrorKind.LINK_EXPIRED, driveRetriesUsed = 0,
            ),
        )
        assertFalse(
            DownloadService.shouldRetryDriveInPlace(
                DeviceDownloadErrorKind.SAVE_FAILED, driveRetriesUsed = 0,
            ),
        )
    }

    // ── Speed / ETA ─────────────────────────────────────────────────

    @Test
    fun backwardsBytesRestartSpeedWindow() {
        // In-flight count reset on segment retry: bytes drop, then
        // climb again. Speed must rate the new climb, not read 0
        // until the stale high anchor is passed.
        val samples = listOf(
            0L to 0L,
            5_000_000L to 1_000L,
            1_000_000L to 2_000L,
            2_000_000L to 3_000L,
            3_000_000L to 4_000L,
        )
        assertEquals(1_000_000L, DownloadSpeed.estimateBytesPerSec(samples))
    }
}
