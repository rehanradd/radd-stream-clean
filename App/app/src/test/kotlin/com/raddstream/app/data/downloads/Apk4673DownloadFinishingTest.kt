package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.data.cache.HlsKeepDownloadState
import com.raddstream.app.data.cache.HlsKeepDownloader
import com.raddstream.app.ui.screens.simpleDownloadPercentText
import com.raddstream.app.viewmodel.DetailDownloadProgress
import com.raddstream.app.viewmodel.detailDownloadStateLabel
import com.raddstream.app.viewmodel.downloadMorphTextFor
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4673 Limrun lane E: download stuck at 99% after the APK4643
 * estimate fix. Remaining roots pinned here:
 * 1. Frozen estimate swallowed the Finishing stamp (actual/actual).
 * 2. Finishing label lived only in an unused status line.
 * 3. Copy/top-band size stamped exact for a lower picked band.
 * 4. Single-path clean EOF gated on a descriptor estimate.
 * 5. Subtitle sidecar transformed bytes gated on raw exact ranges.
 * 6. Fragmented-MP4 duration 0 failed the extractor proof.
 * 7. Finishing row read Stalled/Stopped after 30s of probe/sync.
 * 8. Free-space margin refused a remainder that itself fits.
 */
class Apk4673DownloadFinishingTest {

    @Test
    fun `finishing stamp shrinks over-quoted frozen estimate to actual`() {
        // Estimate 1.4GB frozen, actual complete file 1.0GB:
        // markProgress(actual, actual, totalExact=true) must land.
        assertEquals(
            1_000_000_000L,
            frozenDownloadTotal(
                current = 1_400_000_000L,
                reported = 1_000_000_000L,
                downloaded = 1_000_000_000L,
                frozen = true,
                reportedExact = true,
            ),
        )
        // Mid-download exact tick below the estimate still never
        // shrinks the denominator (no percent jump backwards).
        assertEquals(
            1_400_000_000L,
            frozenDownloadTotal(
                current = 1_400_000_000L,
                reported = 900_000_000L,
                downloaded = 500_000_000L,
                frozen = true,
                reportedExact = true,
            ),
        )
        // Approx tick at downloaded==reported is not proof.
        assertEquals(
            1_400_000_000L,
            frozenDownloadTotal(
                current = 1_400_000_000L,
                reported = 1_000_000_000L,
                downloaded = 1_000_000_000L,
                frozen = true,
                reportedExact = false,
            ),
        )
    }

    @Test
    fun `visible row and detail read Finishing never 99`() {
        assertEquals(
            "Finishing…",
            simpleDownloadPercentText(
                DeviceDownloadState.DOWNLOADING, 1_000L, 1_000L, 99,
            ),
        )
        assertEquals(
            "99%",
            simpleDownloadPercentText(
                DeviceDownloadState.DOWNLOADING, 990L, 1_000L, 99,
            ),
        )
        val progress = DetailDownloadProgress(
            id = "x", handle = "h", label = "720p",
            state = DeviceDownloadState.DOWNLOADING,
            progress = 0.99f, percent = 99,
            bytesDownloaded = 1_000L, bytesTotal = 1_000L,
            failureReason = null, stalled = false,
        )
        assertTrue(progress.finishing)
        assertEquals("Finishing…", detailDownloadStateLabel(progress))
        assertEquals("Finishing…", downloadMorphTextFor(progress))
        assertTrue(
            DownloadService.downloadNotificationText(1_000L, 1_000L, 0L, null)
                .startsWith("Finishing…"),
        )
    }

    @Test
    fun `finishing row is never stalled`() {
        val movedAt = 1_000_000L
        assertFalse(
            isStalledDownload(
                DeviceDownloadState.DOWNLOADING, 1_000L,
                1_000L to movedAt, movedAt + 120_000L, bytesTotal = 1_000L,
            ),
        )
        assertTrue(
            isStalledDownload(
                DeviceDownloadState.DOWNLOADING, 990L,
                990L to movedAt, movedAt + 120_000L, bytesTotal = 1_000L,
            ),
        )
    }

    @Test
    fun `mint size truth is per picked band`() {
        val recipe = WireRecipe(
            band = "720p",
            bandSeed = "720p",
            sizeBytes = 4_000_000_000L,
            sizeTruth = "copy_exact_not_per_band",
            sizeEstimateBytes = 3_800_000_000L,
            qualityOptions = listOf(
                WireQualityOption(
                    band = "1080p",
                    sizeEstimateBytes = 3_800_000_000L,
                    sizeTruth = "estimate_host_band_guide_x_duration",
                ),
                WireQualityOption(
                    band = "720p",
                    sizeEstimateBytes = 1_050_000_000L,
                    sizeTruth = "estimate_host_band_guide_x_duration",
                ),
                WireQualityOption(
                    band = "480p",
                    sizeBytes = 533_000_000L,
                    sizeTruth = "exact",
                ),
            ),
        )
        // Picked 720p: its own estimate, approx — never the
        // 4.0GB copy-exact top size as an exact gate.
        assertEquals(
            MintDownloadSize(1_050_000_000L, exact = false),
            mintDownloadSize(recipe, "720p"),
        )
        assertEquals(
            MintDownloadSize(533_000_000L, exact = true),
            mintDownloadSize(recipe, "480p"),
        )
        // Band with no option: no borrowed size at all.
        assertNull(mintDownloadSize(recipe, "360p"))
        // No options + pick is the recipe band: copy exact stands.
        val bare = WireRecipe(
            band = "720p",
            sizeBytes = 900_000_000L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertEquals(
            MintDownloadSize(900_000_000L, exact = true),
            mintDownloadSize(bare, "720p"),
        )
        assertNull(mintDownloadSize(bare, "480p"))
    }

    @Test
    fun `single completion total is actual bytes on clean EOF`() {
        // Chunked/unknown transport: descriptor estimate 1.4GB,
        // actual clean-EOF file 1.0GB — actual wins.
        assertEquals(
            1_000L,
            DownloadService.singleCompletionTotal(1_000L, 1_400L, 0L),
        )
        // Transport proven and delivered: actual wins.
        assertEquals(
            1_000L,
            DownloadService.singleCompletionTotal(1_000L, 1_400L, 1_000L),
        )
        // Transport promised more than arrived: gate stays honest.
        assertEquals(
            1_400L,
            DownloadService.singleCompletionTotal(900L, 1_400L, 1_400L),
        )
        assertEquals(
            1_400L,
            DownloadService.singleCompletionTotal(0L, 1_400L, 0L),
        )
    }

    @Test
    fun `extractor proof needs video track not duration`() {
        // Fragmented MP4: mvhd duration 0, video track present.
        assertTrue(
            DownloadService.extractorVerdict(listOf("video/avc"), listOf(0L)),
        )
        assertTrue(
            DownloadService.extractorVerdict(listOf("video/hevc"), listOf(null)),
        )
        assertFalse(
            DownloadService.extractorVerdict(listOf("audio/mp4a"), listOf(10L)),
        )
        assertFalse(DownloadService.extractorVerdict(emptyList(), emptyList()))
    }

    @Test
    fun `free space remainder that fits may finish`() {
        // 10MB remainder, 50MB free: old +64MB margin refused.
        assertEquals(
            DeviceFileSpaceVerdict.Ok,
            deviceFileFreeSpaceVerdict(
                freeBytes = 50_000_000L,
                sizeBytes = 4_000_000_000L,
                sizeExact = true,
                alreadyDownloadedBytes = 3_990_000_000L,
            ),
        )
        // Remainder truly does not fit: honest refusal.
        assertTrue(
            deviceFileFreeSpaceVerdict(
                freeBytes = 5_000_000L,
                sizeBytes = 4_000_000_000L,
                sizeExact = true,
                alreadyDownloadedBytes = 3_990_000_000L,
            ) is DeviceFileSpaceVerdict.NotEnough,
        )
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
            bytes[url]?.let { full ->
                if (range == null) HlsFileBytesFetch(full, 200)
                else HlsFileBytesFetch(
                    full.copyOfRange(range.first.toInt(), (range.last + 1).toInt()), 206,
                )
            } ?: HlsFileBytesFetch(ByteArray(0), 404)
    }

    @Test
    fun `subtitle sidecar transformed bytes never gate exact completion`() = runBlocking {
        // Video + subtitle playlists both carry exact byte ranges.
        // The VTT segment header is stripped on save, so written
        // subtitle bytes < raw range sum by design — the old
        // combined exact gate failed this save at 99% forever.
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",URI="sub.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1920x1080,SUBTITLES="sub"
            video.m3u8
        """.trimIndent()
        val video = "#EXTM3U\n#EXTINF:0.5,\n#EXT-X-BYTERANGE:4@0\nv0.ts\n#EXT-X-ENDLIST\n"
        val vtt = "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\n\n00:00:00.000 --> 00:00:05.000\nHello\n"
        val sub = "#EXTM3U\n#EXTINF:0.5,\n#EXT-X-BYTERANGE:${vtt.length}@0\ns0.vtt\n#EXT-X-ENDLIST\n"
        val fetcher = FakeFetcher(
            texts = mapOf(
                "https://x.invalid/master.m3u8" to master,
                "https://x.invalid/video.m3u8" to video,
                "https://x.invalid/sub.m3u8" to sub,
            ),
            bytes = mapOf(
                "https://x.invalid/v0.ts" to "VVVV".toByteArray(),
                "https://x.invalid/s0.vtt" to vtt.toByteArray(),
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
        assertTrue("outcome=$outcome", outcome is HlsFileOutcome.Complete)
        val complete = outcome as HlsFileOutcome.Complete
        assertEquals("VVVV", sink.text())
        assertEquals(1, complete.sidecars.size)
        assertTrue(complete.sidecars[0].bytes < vtt.length)
    }

    @Test
    fun hlsKeepWatchdogExpiresOnlyDownloadingNoProgress() {
        val t0 = 1_000_000L
        // 99 s still inside one slow segment read: no trip.
        assertFalse(HlsKeepDownloader.hlsKeepWatchdogExpired(
            HlsKeepDownloadState.DOWNLOADING, t0, t0 + 99_000L))
        // 100 s no byte movement while DOWNLOADING: pause + remint.
        assertTrue(HlsKeepDownloader.hlsKeepWatchdogExpired(
            HlsKeepDownloadState.DOWNLOADING, t0, t0 + 100_000L))
        // Queued behind another keep is honest queueing, never a hang.
        assertFalse(HlsKeepDownloader.hlsKeepWatchdogExpired(
            HlsKeepDownloadState.QUEUED, t0, t0 + 600_000L))
        assertFalse(HlsKeepDownloader.hlsKeepWatchdogExpired(
            HlsKeepDownloadState.PAUSED, t0, t0 + 600_000L))
    }
}
