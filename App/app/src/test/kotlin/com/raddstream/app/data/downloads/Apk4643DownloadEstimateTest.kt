package com.raddstream.app.data.downloads

import com.raddstream.app.player.QualityOption
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4643 Limrun lane B+C: sheet estimate vs actual (Dhurandhar
 * 3.1 vs 4.0GB, Stranger 744MB vs 1.4GB), 99% stuck, subtitle
 * sidecars after video pinning progress and gating READY.
 */
class Apk4643DownloadEstimateTest {

    @Test
    fun `manifest same-copy total wins over sheet guide quote`() {
        // Stranger shape: sheet 744MB, manifest proves ~1.4GB.
        assertEquals(
            1_400_000_000L,
            sanitizedInitialEstimate(744_000_000L, 1_400_000_000L),
        )
        // Dhurandhar shape: sheet 3.1GB, manifest ~4.0GB.
        assertEquals(
            4_000_000_000L,
            sanitizedInitialEstimate(3_100_000_000L, 4_000_000_000L),
        )
        // Close agreement keeps the sheet number (no jump).
        assertEquals(900L, sanitizedInitialEstimate(900L, 1_000L))
        assertEquals(900L, sanitizedInitialEstimate(900L, null))
    }

    @Test
    fun `free space verdict counts remaining not full total at 99 percent`() {
        val gb = 1_000_000_000L
        // Limrun: 4.0GB total, 99% saved, 486MB free. Remaining
        // ~40MB fits with margin: finish is allowed inside floor.
        assertEquals(
            DeviceFileSpaceVerdict.Ok,
            deviceFileFreeSpaceVerdict(
                freeBytes = 486_000_000L,
                sizeBytes = 4 * gb,
                sizeExact = true,
                alreadyDownloadedBytes = 3_960_000_000L,
            ),
        )
        // Fresh download of the same file still needs total+floor.
        assertTrue(
            deviceFileFreeSpaceVerdict(
                freeBytes = 486_000_000L,
                sizeBytes = 4 * gb,
                sizeExact = true,
            ) is DeviceFileSpaceVerdict.NotEnough,
        )
        // Remaining truly does not fit: honest refusal, remaining named.
        val verdict = deviceFileFreeSpaceVerdict(
            freeBytes = 100_000_000L,
            sizeBytes = 4 * gb,
            sizeExact = true,
            alreadyDownloadedBytes = 3_000_000_000L,
        )
        assertTrue(verdict is DeviceFileSpaceVerdict.NotEnough)
        assertEquals(
            1_000_000_000L,
            (verdict as DeviceFileSpaceVerdict.NotEnough).neededBytes,
        )
        // All bytes here: finishing never needs new space.
        assertEquals(
            DeviceFileSpaceVerdict.Ok,
            deviceFileFreeSpaceVerdict(
                freeBytes = 0L,
                sizeBytes = 4 * gb,
                sizeExact = true,
                alreadyDownloadedBytes = 4 * gb,
            ),
        )
    }

    @Test
    fun `finishing state is bytes complete while still downloading`() {
        assertTrue(
            isFinishingDownload(
                DeviceDownloadState.DOWNLOADING, 4_000L, 4_000L,
            ),
        )
        assertFalse(
            isFinishingDownload(
                DeviceDownloadState.DOWNLOADING, 3_960L, 4_000L,
            ),
        )
        assertFalse(
            isFinishingDownload(DeviceDownloadState.READY, 4_000L, 4_000L),
        )
        assertFalse(
            isFinishingDownload(DeviceDownloadState.DOWNLOADING, 0L, 0L),
        )
    }

    @Test
    fun `estimate range shows beside point only when wide and real`() {
        fun option(low: Long?, high: Long?) = QualityOption(
            band = "1080p",
            title = "1080p",
            streamId = "x",
            playUrl = null,
            sizeBytes = 3_800_000_000L,
            sizeTruth = "estimate_band_guide_x_duration",
            sizeEstimateLowBytes = low,
            sizeEstimateHighBytes = high,
            backupHandles = emptyList(),
            playsHere = true,
            resumable = true,
            copies = 1,
            isProviderPage = false,
        )
        assertEquals(
            "≈ 3.8 GB (2.7 GB–7.7 GB)",
            option(2_700_000_000L, 7_700_000_000L).sizeLine,
        )
        // Tight measured range: point alone.
        assertEquals(
            "≈ 3.8 GB",
            option(3_600_000_000L, 4_000_000_000L).sizeLine,
        )
        assertEquals("≈ 3.8 GB", option(null, null).sizeLine)
    }

    private class MemorySink : HlsFileSink {
        private val out = ByteArrayOutputStream()
        override fun length(): Long = out.size().toLong()
        override fun append(bytes: ByteArray) = out.write(bytes)
        fun text(): String = out.toString(Charsets.UTF_8.name())
    }

    private class FakeFetcher(
        private val texts: Map<String, String>,
        private val bytes: Map<String, ByteArray>,
    ) : HlsFileFetcher {
        override suspend fun fetchText(
            url: String,
            headers: Map<String, String>,
        ): HlsFileTextFetch =
            texts[url]?.let { HlsFileTextFetch(it, url, 200) }
                ?: HlsFileTextFetch("", url, 404)

        override suspend fun fetchBytes(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
        ): HlsFileBytesFetch =
            bytes[url]?.let { HlsFileBytesFetch(it, 200) }
                ?: HlsFileBytesFetch(ByteArray(0), 404)
    }

    @Test
    fun `dead subtitle sidecar never blocks completed video`() = runBlocking {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",URI="sub.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1920x1080,SUBTITLES="sub"
            video.m3u8
        """.trimIndent()
        fun media(vararg segs: String) =
            "#EXTM3U\n" + segs.joinToString("") { "#EXTINF:0.5,\n$it\n" } +
                "#EXT-X-ENDLIST\n"
        // Subtitle playlist 404s; video is fine. Best-effort skip.
        val fetcher = FakeFetcher(
            texts = mapOf(
                "https://x.invalid/master.m3u8" to master,
                "https://x.invalid/video.m3u8" to media("v0.ts", "v1.ts"),
            ),
            bytes = mapOf(
                "https://x.invalid/v0.ts" to "VVVV".toByteArray(),
                "https://x.invalid/v1.ts" to "WWWW".toByteArray(),
            ),
        )
        val sink = MemorySink()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(
                playlistUrl = "https://x.invalid/master.m3u8",
                sink = sink,
                resume = null,
                band = "1080p",
                sidecarStem = "Title",
                sidecarProvider = HlsSidecarSinkProvider { _, _ -> MemorySink() },
            ) {}
        val complete = outcome as HlsFileOutcome.Complete
        assertEquals("VVVVWWWW", sink.text())
        assertEquals(8L, complete.bytesDownloaded)
        assertTrue(complete.sidecars.isEmpty())
    }

    @Test
    fun `subtitle segment failure after video still completes`() = runBlocking {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",URI="sub.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1920x1080,SUBTITLES="sub"
            video.m3u8
        """.trimIndent()
        fun media(vararg segs: String) =
            "#EXTM3U\n" + segs.joinToString("") { "#EXTINF:0.5,\n$it\n" } +
                "#EXT-X-ENDLIST\n"
        val fetcher = FakeFetcher(
            texts = mapOf(
                "https://x.invalid/master.m3u8" to master,
                "https://x.invalid/video.m3u8" to media("v0.ts"),
                "https://x.invalid/sub.m3u8" to media("s0.vtt"),
            ),
            bytes = mapOf(
                "https://x.invalid/v0.ts" to "VVVV".toByteArray(),
                // s0.vtt missing -> 404 segment failure in sidecar phase.
            ),
        )
        val sink = MemorySink()
        val progress = mutableListOf<HlsFileProgress>()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(
                playlistUrl = "https://x.invalid/master.m3u8",
                sink = sink,
                resume = null,
                band = "1080p",
                sidecarStem = "Title",
                sidecarProvider = HlsSidecarSinkProvider { _, _ -> MemorySink() },
            ) { progress += it }
        val complete = outcome as HlsFileOutcome.Complete
        assertEquals(4L, complete.bytesDownloaded)
        assertTrue(complete.sidecars.isEmpty())
        // Sidecar estimate rode the total up front; dropping the
        // dead sidecar shrinks the denominator back to the video.
        assertTrue(progress.isNotEmpty())
    }
}
