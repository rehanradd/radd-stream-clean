package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.ui.screens.sidecarLine
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mega-batch 18 Dec: pause race, segmented-after-probe, metered
 * workers, HLS in-flight accounting, transfer fallback, notification
 * truth, estimator sanity. */
class DownloadMegaBatch20261218Test {

    @Test
    fun preparingRowCanPause() {
        val row = DeviceDownload(
            id = "1", title = "Nine", printLabel = "720p",
            state = DeviceDownloadState.PAUSED,
            bytesDownloaded = 0L, bytesTotal = 0L, localUri = null,
            mimeType = "video/mp4", fileName = "nine.mp4",
            pauseKind = DeviceDownloadPauseKind.PREPARING,
        )
        assertTrue(row.canPause)
        assertFalse(row.canResume)
        assertFalse(row.copy(pauseKind = DeviceDownloadPauseKind.USER).canPause)
    }

    @Test
    fun segmentedAfterProbeAdoptsApproxTotal() {
        // Recipe progressive: approx total, totalFrozen=false.
        assertEquals(
            SegmentedProbeDecision.SEGMENTED,
            segmentedProbeDecision(true, 900_000_000L, 850_000_000L, false, 0L),
        )
        assertEquals(
            SegmentedProbeDecision.SEGMENTED,
            segmentedProbeDecision(true, 900_000_000L, 0L, false, 0L),
        )
        // 3956: frozen descriptor total contradicted by transport at
        // zero bytes = wrong server label; adopt proven total and
        // segment instead of failing + burning an attempt.
        assertEquals(
            SegmentedProbeDecision.SEGMENTED,
            segmentedProbeDecision(true, 900_000_000L, 850_000_000L, true, 0L),
        )
        assertEquals(
            SegmentedProbeDecision.SINGLE,
            segmentedProbeDecision(false, 900_000_000L, 0L, false, 0L),
        )
        assertEquals(
            SegmentedProbeDecision.SINGLE,
            segmentedProbeDecision(true, 512L, 0L, false, 0L),
        )
        assertEquals(
            SegmentedProbeDecision.SINGLE,
            segmentedProbeDecision(true, 900_000_000L, 0L, false, 10L),
        )
    }

    @Test
    fun meteredWorkersAtLeastFourAndAdaptiveMoves() = runBlocking {
        assertEquals(4, segmentCountFor(NetworkClass.MOBILE, true, 100_000_000L))
        assertEquals(4, segmentCountFor(NetworkClass.WIFI, true, 100_000_000L))
        val gate = AdaptiveWorkerGate(4)
        gate.adjust(adaptiveWorkers(gate.current, 3_000_000L))
        assertEquals(6, gate.current)
        gate.adjust(adaptiveWorkers(gate.current, 0L, rateLimited = true))
        assertEquals(3, gate.current)
        val tracker = AdaptiveRateTracker(0L)
        assertNull(tracker.sample(1_000_000L, nowMs = 1_000L))
        // Tracker seeded at construction time; force a window via
        // a far-future sample is not deterministic, so only the
        // no-rate-yet half is pinned here.
    }

    @Test
    fun dispatcherPerHostCoversHlsWindowAndWorkers() {
        assertTrue(
            DownloadService.DOWNLOAD_MAX_REQUESTS_PER_HOST >= HLS_SEGMENT_WINDOW,
        )
        assertTrue(DownloadService.DOWNLOAD_MAX_REQUESTS_PER_HOST >= MAX_SEGMENTS)
        assertTrue(
            DownloadService.DOWNLOAD_MAX_REQUESTS >=
                DownloadService.DOWNLOAD_MAX_REQUESTS_PER_HOST,
        )
    }

    @Test
    fun hlsInFlightBytesCountBeforeHeadSegmentAppends() = runBlocking {
        val playlist = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n" +
            "#EXTINF:6.0,\nseg0.ts\n#EXTINF:6.0,\nseg1.ts\n#EXT-X-ENDLIST\n"
        val fetcher = object : HlsFileFetcher {
            override suspend fun fetchText(
                url: String, headers: Map<String, String>,
            ) = HlsFileTextFetch(playlist, url, 200)

            override suspend fun fetchBytes(
                url: String, headers: Map<String, String>, range: LongRange?,
            ) = HlsFileBytesFetch(ByteArray(1000) { 0x47 }, 200)

            override suspend fun fetchBytesStreaming(
                url: String, headers: Map<String, String>, range: LongRange?,
                onChunk: (ByteArray, Int) -> Unit,
            ): HlsFileStreamResult {
                if (url.endsWith("seg0.ts")) delay(400L)
                val chunk = ByteArray(1000) { 0x47 }
                onChunk(chunk, chunk.size)
                return HlsFileStreamResult(200)
            }
        }
        val sink = object : HlsFileSink {
            private val out = ByteArrayOutputStream()
            override fun length(): Long = out.size().toLong()
            override fun append(bytes: ByteArray) { out.write(bytes) }
        }
        val progress = mutableListOf<HlsFileProgress>()
        val job = async {
            HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
                .download("https://x.invalid/media.m3u8", sink, null) {
                    synchronized(progress) { progress += it }
                }
        }
        delay(150L)
        val mid = synchronized(progress) { progress.toList() }
        assertTrue(
            "out-of-order fetched bytes move progress before append: $mid",
            mid.any { it.inFlightBytes > 0L && it.videoBytesDownloaded == 0L },
        )
        val outcome = job.await()
        assertTrue(outcome is HlsFileOutcome.Complete)
        assertEquals(2000L, sink.length())
    }

    @Test
    fun transferFallbackOnlyStallOrRefusalAtLowBytes() {
        assertTrue(shouldTransferFallback("host_refused", 0L, true))
        assertTrue(shouldTransferFallback("transfer_failed", 1_000_000L, true))
        assertFalse(shouldTransferFallback("transfer_failed", 100_000_000L, true))
        assertFalse(shouldTransferFallback("link_expired", 0L, true))
        assertFalse(shouldTransferFallback("host_refused", 0L, false))
        assertFalse(shouldTransferFallback(null, 0L, true))
    }

    @Test
    fun notificationAndSidecarPathTruth() {
        assertEquals(
            "Saved in RaddStream Downloads",
            DownloadService.savedNotificationText("file:///data/downloads/nine.ts"),
        )
        assertEquals(
            "Saved on this phone",
            DownloadService.savedNotificationText("content://media/1"),
        )
        assertFalse(DownloadService.completedNotificationText().contains("Movies"))
        assertFalse(sidecarLine(listOf("T.en.vtt"))!!.contains("Download/"))
        // Provisional .mp4 renames to the proven container.
        val tsHead = ByteArray(376) { if (it % 188 == 0) 0x47 else 0 }
        assertEquals("ts", DownloadService.provenContainer(tsHead)?.first)
        assertEquals(
            "Nine.ts",
            DownloadService.fileNameWithExtension("Nine.mp4", "ts"),
        )
    }

    @Test
    fun estimatorIdleJumpAndEtaSanity() {
        // Idle 9 s then a 1 MB jump: not 1 MB/s.
        val samples = (0L..9L).map { 0L to it * 1000L } +
            listOf(1_000_000L to 10_000L)
        assertEquals(100_000L, DownloadSpeed.estimateBytesPerSec(samples))
        // 3956: a backwards byte count is a restart (segment retry /
        // row reset), not a glitch to drop — the new climb rates from
        // its own baseline: ~1 MB in the 4 s since the restart.
        // (Out-of-order clock samples are still dropped.)
        assertEquals(
            249_997L,
            DownloadSpeed.estimateBytesPerSec(
                listOf(0L to 0L, 500_000L to 5_000L, 10L to 6_000L, 1_000_000L to 10_000L),
            ),
        )
        // Absurd ETA hides instead of painting hundreds of hours.
        assertNull(DownloadSpeed.etaSeconds(10_000_000_000L, 2_000L))
        assertEquals(40L, DownloadSpeed.etaSeconds(4_000_000L, 100_000L))
    }
}
