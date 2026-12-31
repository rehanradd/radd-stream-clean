package com.raddstream.app.data.downloads

import com.raddstream.app.player.DataSaver
import com.raddstream.app.player.resolveStagedStart
import com.raddstream.app.ui.screens.autoplayNextSubtitle
import com.raddstream.app.ui.screens.batchConfirmLine
import com.raddstream.app.ui.screens.batchQualityOptions
import com.raddstream.app.ui.screens.dataSaverSubtitle
import com.raddstream.app.ui.screens.seasonDownloadSummary
import com.raddstream.app.ui.screens.sidecarLine
import com.raddstream.app.ui.screens.totalSizeLabel
import com.raddstream.app.viewmodel.episodeBandSizeBytes
import com.raddstream.app.viewmodel.wholeSeasonChipPartialTotal
import com.raddstream.app.viewmodel.wholeSeasonChipTotalBytes
import com.raddstream.app.viewmodel.shouldRefreshStorage
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3902 lane pins: frozen totals, DataSaver truth, season flow, HLS sidecars. */
class Lane3902DownloadsTest {

    @Test
    fun `total freezes approx then exact and never shrinks`() {
        // Unknown -> approximate first total freezes.
        assertEquals(900L, frozenDownloadTotal(0L, 900L, 0L, frozen = false))
        // Ticks claiming other totals never move it, either way.
        assertEquals(900L, frozenDownloadTotal(900L, 1_200L, 100L, frozen = false))
        assertEquals(900L, frozenDownloadTotal(900L, 500L, 100L, frozen = false))
        // Exact proof at/above replaces and freezes exact.
        assertEquals(
            950L,
            frozenDownloadTotal(900L, 950L, 100L, frozen = false, reportedExact = true),
        )
        // Exact proof below the shown approx does not shrink it.
        assertEquals(
            900L,
            frozenDownloadTotal(900L, 800L, 100L, frozen = false, reportedExact = true),
        )
        // Downloaded past it proves it wrong: grows, never shrinks.
        assertEquals(1_000L, frozenDownloadTotal(900L, 950L, 1_000L, frozen = false))
        // Estimate helper mirrors the same rule.
        assertEquals(900L, frozenEstimateTotal(900L, 500L, 100L))
        assertEquals(950L, frozenEstimateTotal(900L, 950L, 100L, rawExact = true))
        assertNull(frozenEstimateTotal(null, null, 0L))
    }

    @Test
    fun `approx total paints with approx mark exact does not`() {
        assertTrue(totalSizeLabel(900_000_000L, totalApprox = true).startsWith("≈ "))
        assertFalse(totalSizeLabel(900_000_000L, totalApprox = false).startsWith("≈"))
        assertTrue(
            DownloadService.downloadNotificationText(100L, 900L, 0L, null, totalApprox = true)
                .contains("≈"),
        )
    }

    @Test
    fun `exact descriptor wins approx yields to transport`() {
        assertEquals(900L, DownloadService.effectiveDownloadTotal(900L, 950L, descriptorExact = true))
        assertEquals(950L, DownloadService.effectiveDownloadTotal(900L, 950L, descriptorExact = false))
        assertEquals(900L, DownloadService.effectiveDownloadTotal(900L, 0L, descriptorExact = false))
    }

    @Test
    fun `storage header refreshes with progress throttled`() {
        assertTrue(shouldRefreshStorage(0L, 100L, -1L, 0L))
        assertFalse(shouldRefreshStorage(1_000L, 1_500L, 10L, 20L))
        assertTrue(shouldRefreshStorage(1_000L, 2_000L, 10L, 20L))
        assertFalse(shouldRefreshStorage(1_000L, 5_000L, 20L, 20L))
    }

    @Test
    fun `data saver caps auto at 480 on mobile manual honoured`() {
        val rungs = listOf("1080p", "720p", "480p")
        assertEquals("480p", DataSaver.capBand("Auto", rungs, dataSaver = true, onWifi = false))
        // On Wi-Fi nothing is capped and Auto stays Auto — capBand must
        // not pin it to the best rung, or adaptive playback is lost.
        assertEquals("Auto", DataSaver.capBand("Auto", rungs, dataSaver = true, onWifi = true))
        assertEquals("1080p", DataSaver.capBand("1080p", rungs, dataSaver = true, onWifi = true))
        assertEquals(
            "1080p",
            DataSaver.capAutoBand("1080p", rungs, dataSaver = true, onWifi = false, manual = true),
        )
        // Standing Settings default is manual: honoured on mobile data.
        val viewerDefault = resolveStagedStart(
            stagedStartBand = "1080p", stagedAuto = true, stagedExplicit = false,
            defaultBand = "720p", defaultBandSet = true, autoDefaultBand = "720p",
            rungBands = rungs, dataSaver = true, onWifi = false,
        )
        assertEquals("720p", viewerDefault.band)
        assertFalse(viewerDefault.capped)
        // Auto-owned start caps to 480.
        val auto = resolveStagedStart(
            stagedStartBand = "1080p", stagedAuto = true, stagedExplicit = false,
            defaultBand = "auto", defaultBandSet = true, autoDefaultBand = "720p",
            rungBands = rungs, dataSaver = true, onWifi = false,
        )
        assertEquals("480p", auto.band)
        assertTrue(auto.capped)
    }

    @Test
    fun `settings text matches toggle state`() {
        assertTrue(dataSaverSubtitle(on = true).startsWith("On: Auto starts in low quality"))
        assertTrue(dataSaverSubtitle(on = false).startsWith("Off:"))
        assertTrue(autoplayNextSubtitle(on = true).startsWith("On:"))
        assertTrue(autoplayNextSubtitle(on = false).startsWith("Off:"))
    }

    @Test
    fun `batch quality rows auto 1080 720 480 with sizes no hosts`() {
        val options = batchQualityOptions(
            bands = listOf("1080p", "720p", "480p"),
            sizes = mapOf("1080p" to 3_000L, "720p" to 2_000L, "480p" to 1_000L),
            recommendedBand = "720p",
        )
        assertEquals(listOf("Auto · up to 720p", "1080p", "720p", "480p"), options.map { it.label })
        assertEquals(listOf(2_000L, 3_000L, 2_000L, 1_000L), options.map { it.sizeBytes })
        assertTrue(options.first().isRecommended)
        // A pick no offered band can fill without exceeding is not offered.
        val only1080 = batchQualityOptions(listOf("1080p"), mapOf("1080p" to 5L), "1080p")
        assertEquals(listOf("Auto · up to 1080p", "1080p"), only1080.map { it.label })
        // Unknown size stays unknown.
        val unknown = batchQualityOptions(listOf("720p"), mapOf("720p" to null), "720p")
        assertNull(unknown.first().sizeBytes)
    }

    @Test
    fun `download quality chip reprices episode size honestly`() {
        val sizes = mapOf<String, Long?>(
            "1080p" to 2_000_000_000L,
            "720p" to 1_000_000_000L,
            "480p" to 500_000_000L,
        )
        // Chip tap = new price, same carry the batch start applies.
        assertEquals(2_000_000_000L, episodeBandSizeBytes(sizes, "1080p"))
        assertEquals(1_000_000_000L, episodeBandSizeBytes(sizes, "720p"))
        assertEquals(500_000_000L, episodeBandSizeBytes(sizes, "480p"))
        // A chip above every copy carries to the best copy below it,
        // never invents a 2160p size.
        assertEquals(2_000_000_000L, episodeBandSizeBytes(sizes, "2160p"))
        // Unknown size stays unknown; no bands = no price.
        assertNull(episodeBandSizeBytes(mapOf("720p" to null), "720p"))
        assertNull(episodeBandSizeBytes(emptyMap(), "720p"))
    }

    @Test
    fun `whole season chip total reprices every episode honestly`() {
        val episodes = listOf(
            mapOf<String, Long?>("1080p" to 2_000_000_000L, "720p" to 1_000_000_000L, "480p" to 500_000_000L),
            mapOf<String, Long?>("720p" to 800_000_000L, "480p" to 400_000_000L),
        )
        // Chip tap = new season price; E2 has no 1080p copy, so the
        // 1080p chip carries it to its best copy below (720p) — the
        // same carry the batch start applies, never an invented size.
        assertEquals(2_800_000_000L, wholeSeasonChipTotalBytes(episodes, "1080p"))
        assertEquals(1_800_000_000L, wholeSeasonChipTotalBytes(episodes, "720p"))
        assertEquals(900_000_000L, wholeSeasonChipTotalBytes(episodes, "480p"))
        // One unknown episode size = no season total, never a partial sum.
        assertNull(
            wholeSeasonChipTotalBytes(
                episodes + mapOf<String, Long?>("720p" to null),
                "720p",
            ),
        )
        // Nothing to price = no total.
        assertNull(wholeSeasonChipTotalBytes(emptyList(), "720p"))
        assertNull(wholeSeasonChipTotalBytes(listOf(emptyMap()), "720p"))
        // Lane B partial truth: known sum + N of M, complete stays null.
        val partial = wholeSeasonChipPartialTotal(
            episodes + mapOf<String, Long?>("720p" to null), "720p",
        )
        assertEquals(1_800_000_000L, partial.knownBytes)
        assertEquals(2, partial.knownCount)
        assertEquals(3, partial.totalCount)
        assertNull(partial.completeBytes)
        val none = wholeSeasonChipPartialTotal(
            listOf(mapOf<String, Long?>("720p" to null)), "720p",
        )
        assertNull(none.knownBytes)
        assertEquals(0, none.knownCount)
        val all = wholeSeasonChipPartialTotal(episodes, "720p")
        assertEquals(1_800_000_000L, all.completeBytes)
    }

    @Test
    fun `season confirm lines name count total and skipped`() {
        assertTrue(batchConfirmLine(12, "720p", 2_000_000_000L).startsWith("12 episodes · 720p · ≈"))
        assertEquals("1 episode · Auto · 480p", batchConfirmLine(1, "Auto · 480p", null))
        val summary = seasonDownloadSummary(downloadable = 10, skipped = 2, detail = "≈ 8 GB")
        assertTrue(summary.contains("10 episodes available"))
        assertTrue(summary.contains("2 not available will be skipped"))
    }

    @Test
    fun `renditions parse and select default audio plus subtitles`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",DEFAULT=YES,URI="audio-hi.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",URI="audio-en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",URI="sub-en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="aud",SUBTITLES="sub"
            video-720.m3u8
        """.trimIndent()
        val variant = HlsFilePlaylist.variantForBand(master, "720p")!!
        assertEquals("aud", variant.audioGroup)
        assertEquals("sub", variant.subtitlesGroup)
        val renditions = HlsFilePlaylist.renditionsForVariant(
            HlsFilePlaylist.parseMediaRenditions(master), variant,
        )
        assertEquals(listOf("hi", "en"), renditions.map { it.language })
        assertEquals(listOf("AUDIO", "SUBTITLES"), renditions.map { it.type })
    }

    @Test
    fun `container extension from segment type`() {
        fun playlist(text: String) = HlsFilePlaylist.parseMediaPlaylist(text)
        assertEquals(
            "ts",
            HlsFilePlaylist.containerExtension(
                playlist("#EXTM3U\n#EXTINF:0.5,\nseg0.ts\n#EXT-X-ENDLIST\n"),
            ),
        )
        assertEquals(
            "mp4",
            HlsFilePlaylist.containerExtension(
                playlist("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:0.5,\nseg0.m4s\n#EXT-X-ENDLIST\n"),
            ),
        )
        assertEquals(
            "mp4",
            HlsFilePlaylist.containerExtension(
                playlist("#EXTM3U\n#EXTINF:0.5,\nseg0.m4s?token=x\n#EXT-X-ENDLIST\n"),
            ),
        )
    }

    @Test
    fun `proven container from head bytes`() {
        val ts = ByteArray(376).also { it[0] = 0x47; it[188] = 0x47 }
        assertEquals("ts" to "video/mp2t", DownloadService.provenContainer(ts))
        val mkv = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) +
            "matroska".toByteArray()
        assertEquals("mkv", DownloadService.provenContainer(mkv)?.first)
        val webm = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) +
            "webm".toByteArray()
        assertEquals("webm", DownloadService.provenContainer(webm)?.first)
        val mp4 = byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray()
        assertEquals("mp4", DownloadService.provenContainer(mp4)?.first)
        assertNull(DownloadService.provenContainer("hello".toByteArray()))
        assertEquals(
            "Title [720p].mkv",
            DownloadService.fileNameWithExtension("Title [720p].mp4", "mkv"),
        )
    }

    @Test
    fun `vtt sidecar header stripped after first segment`() {
        val first = stripVttSegmentHeader(
            "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:0\n\n00:00.000 --> 00:01.000\nHi\n".toByteArray(),
            first = true,
        ).toString(Charsets.UTF_8)
        assertTrue(first.startsWith("WEBVTT\n\n"))
        assertFalse(first.contains("X-TIMESTAMP-MAP"))
        val second = stripVttSegmentHeader(
            "WEBVTT\n\n00:01.000 --> 00:02.000\nYo\n".toByteArray(),
            first = false,
        ).toString(Charsets.UTF_8)
        assertFalse(second.contains("WEBVTT"))
        assertTrue(second.contains("Yo"))
    }

    @Test
    fun `sidecar label honest`() {
        assertNull(sidecarLine(emptyList()))
        assertTrue(sidecarLine(listOf("T.audio.hi.m4a"))!!.contains("Sound saved"))
        assertTrue(sidecarLine(listOf("T.en.vtt"))!!.contains("Subtitles saved"))
        assertTrue(
            sidecarLine(listOf("T.audio.m4a", "T.en.vtt"))!!
                .contains("Sound and subtitles"),
        )
    }

    private class FakeFetcher(
        private val texts: Map<String, String>,
        private val bytes: Map<String, ByteArray>,
    ) : HlsFileFetcher {
        override suspend fun fetchText(url: String, headers: Map<String, String>) =
            texts[url]?.let { HlsFileTextFetch(it, url, 200) }
                ?: HlsFileTextFetch("", url, 404)

        override suspend fun fetchBytes(url: String, headers: Map<String, String>, range: LongRange?) =
            bytes[url]?.let { HlsFileBytesFetch(it, 200) }
                ?: HlsFileBytesFetch(ByteArray(0), 404)
    }

    private class MemorySink : HlsFileSink {
        private val out = ByteArrayOutputStream()
        override fun length(): Long = out.size().toLong()
        override fun append(bytes: ByteArray) = out.write(bytes)
        fun text(): String = out.toString(Charsets.UTF_8.name())
    }

    @Test
    fun `hls save includes separate audio and subtitle sidecars`() = runBlocking {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",DEFAULT=YES,URI="audio.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",URI="sub.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="aud",SUBTITLES="sub"
            video.m3u8
        """.trimIndent()
        fun media(vararg segs: String) =
            "#EXTM3U\n" + segs.joinToString("") { "#EXTINF:0.5,\n$it\n" } + "#EXT-X-ENDLIST\n"
        val fetcher = FakeFetcher(
            texts = mapOf(
                "https://x.invalid/master.m3u8" to master,
                "https://x.invalid/video.m3u8" to media("v0.ts", "v1.ts"),
                "https://x.invalid/audio.m3u8" to media("a0.aac"),
                "https://x.invalid/sub.m3u8" to media("s0.vtt", "s1.vtt"),
            ),
            bytes = mapOf(
                "https://x.invalid/v0.ts" to "VVVV".toByteArray(),
                "https://x.invalid/v1.ts" to "WWWW".toByteArray(),
                "https://x.invalid/a0.aac" to "AAAA".toByteArray(),
                "https://x.invalid/s0.vtt" to "WEBVTT\n\n00:00.000 --> 00:01.000\nHi\n".toByteArray(),
                "https://x.invalid/s1.vtt" to "WEBVTT\n\n00:01.000 --> 00:02.000\nYo\n".toByteArray(),
            ),
        )
        val sink = MemorySink()
        val sidecars = mutableMapOf<String, MemorySink>()
        val progress = mutableListOf<HlsFileProgress>()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(
                playlistUrl = "https://x.invalid/master.m3u8",
                sink = sink,
                resume = null,
                band = "720p",
                sidecarStem = "Title",
                sidecarProvider = HlsSidecarSinkProvider { name, _ ->
                    MemorySink().also { sidecars[name] = it }
                },
            ) { progress += it }
        val complete = outcome as HlsFileOutcome.Complete
        assertEquals("ts", complete.containerExtension)
        assertEquals(
            listOf("Title.audio.hi.aac", "Title.en.vtt"),
            complete.sidecars.map { it.fileName },
        )
        assertEquals("VVVVWWWW", sink.text())
        assertEquals("AAAA", sidecars["Title.audio.hi.aac"]!!.text())
        val vtt = sidecars["Title.en.vtt"]!!.text()
        assertEquals(1, vtt.split("WEBVTT").size - 1)
        assertTrue(vtt.contains("Hi") && vtt.contains("Yo"))
        // Total bytes include sidecars; checkpoint bytes are video only.
        assertEquals(complete.bytesDownloaded, progress.last().bytesDownloaded)
        assertEquals(8L, progress.last().videoBytesDownloaded)
        // Painted total never shrinks across ticks.
        val totals = progress.mapNotNull { it.estimatedTotalBytes }
        assertEquals(totals.sorted(), totals)
    }

    @Test
    fun `hls save without sidecar provider refuses separate audio`() = runBlocking {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",DEFAULT=YES,URI="audio.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="aud"
            video.m3u8
        """.trimIndent()
        val fetcher = FakeFetcher(
            texts = mapOf("https://x.invalid/master.m3u8" to master),
            bytes = emptyMap(),
        )
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download("https://x.invalid/master.m3u8", MemorySink(), null, band = "720p") {}
        assertTrue(outcome is HlsFileOutcome.Refused)
        assertTrue((outcome as HlsFileOutcome.Refused).reason.contains("separate sound"))
    }
}
