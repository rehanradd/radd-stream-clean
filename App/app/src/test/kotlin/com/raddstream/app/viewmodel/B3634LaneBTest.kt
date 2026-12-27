package com.raddstream.app.viewmodel

import com.raddstream.app.data.cache.seedStartByte
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackMediaItemFactory
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PrintInfo
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.StreamCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B (14 Dec 2026): exact download/stream band, HLS honesty,
 * stable cache key, resume seed point — the pure decisions behind
 * the 3624 flaws (720p pick downloaded 4K, cache keyed by signed
 * URL, seed from byte 0 on a resume).
 */
class B3634LaneBTest {

    private fun option(band: String, handle: String = "h-$band") = QualityOption(
        band = band,
        title = band,
        streamId = handle,
        playUrl = null,
        sizeBytes = 1_000_000_000L,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        isProviderPage = false,
    )

    @Test
    fun `same band compares heights across spellings`() {
        assertTrue(sameBand("720p", "HD"))
        assertTrue(sameBand("2160p", "4K"))
        assertFalse(sameBand("720p", "2160p"))
        assertFalse(sameBand("720p", null))
        assertFalse(sameBand("unspecified", "720p"))
    }

    @Test
    fun `exact band option never falls back to auto best`() {
        val options = listOf(option("2160p"), option("480p"))
        assertNull(exactBandOption(options, "720p"))
        assertEquals("2160p", exactBandOption(options, "4K")?.band)
        assertNull(exactBandOption(options, LadderForScope.AUTO))
    }

    @Test
    fun `lone verified 4K does not auto start for a 720 pick`() {
        assertFalse(downloadMayAutoStart("720p", option("2160p")))
        assertTrue(downloadMayAutoStart("720p", option("720p")))
        assertTrue(downloadMayAutoStart(LadderForScope.AUTO, option("2160p")))
        assertTrue(downloadMayAutoStart(null, option("2160p")))
    }

    @Test
    fun `substitution judged by height in any spelling`() {
        val to4k = StreamResponse(
            success = true, streamHandle = "a",
            failover = true, resolvedStreamId = "b", resolvedQuality = "4K Ultra HD",
        )
        assertFalse(to4k.substitutionAcceptableFor("a", "720p"))
        val to720 = to4k.copy(resolvedQuality = "720p WEB-DL")
        assertTrue(to720.substitutionAcceptableFor("a", "720p"))
        val unnamed = to4k.copy(resolvedQuality = null)
        assertFalse(unnamed.substitutionAcceptableFor("a", "720p"))
        val none = StreamResponse(success = true, streamHandle = "a")
        assertTrue(none.substitutionAcceptableFor("a", "720p"))
    }

    @Test
    fun `primary substituted to 4K is refused for a 720 pick`() {
        val primary = StreamResponse(
            success = true, streamHandle = "p", kind = "url",
            mimeType = "video/mp4", fileSizeBytes = 24_900_000_000L,
            resumable = true, failover = true,
            resolvedStreamId = "other", resolvedQuality = "2160p",
        )
        val choice = chooseKeepDownload("p", primary, emptyList(), band = "720p")
        assertTrue(choice.exactBandRefused)
        assertEquals(emptyList<String>(), choice.remainingBackups)
    }

    @Test
    fun `primary substituted to 4K yields to a 720 runner up`() {
        val primary = StreamResponse(
            success = true, streamHandle = "p", kind = "url",
            mimeType = "video/mp4", fileSizeBytes = 24_900_000_000L,
            resumable = true, failover = true,
            resolvedStreamId = "other", resolvedQuality = "2160p",
        )
        val backup = StreamResponse(
            success = true, streamHandle = "b", kind = "url",
            mimeType = "video/mp4", fileSizeBytes = 1_400_000_000L,
            resumable = true,
        )
        val choice = chooseKeepDownload("p", primary, listOf("b" to backup), band = "720p")
        assertFalse(choice.exactBandRefused)
        assertEquals("b", choice.handle)
        assertEquals(1_400_000_000L, choice.sizeBytes)
        // The substituted primary never rides along as a retry backup.
        assertFalse("p" in choice.remainingBackups)
    }

    @Test
    fun `verified HLS row carries no file size and says where it lands`() {
        val hls = StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "M3U8")
        val options = verifiedDownloadOptions(
            qualities = listOf(
                VerifiedDownloadQuality(
                    quality = "720p", filename = "x.mp4",
                    streamId = "h1", sizeBytes = 5_000_000L,
                ),
            ),
            categoryByBand = mapOf("720p" to hls),
        )
        assertEquals(1, options.size)
        assertTrue(isHlsOption(options.first()))
        assertNull(options.first().sizeBytes)
        val rows = sheetRowsFor(
            LadderForScope(options, "720p", emptyList()),
            QualitySheetMode.DOWNLOAD,
            premiumAccess = true,
            freeQualityCap = "720p",
        )
        assertTrue(rows.first().downloadNote!!.endsWith("Saves in app for offline"))
        assertNull(rows.first().sizeLine)
    }

    @Test
    fun `stable cache key is the handle for progressive only`() {
        val progressive = PlaybackInfo(
            playUrl = "https://example.invalid/api/v1/stream?id=abc&seek=1",
            streamId = "abc", protocol = "progressive",
        )
        assertEquals("stream-handle-v3:abc:0:720p:123", PlaybackMediaItemFactory.stableCacheKey(PlaybackRendition(print = PrintInfo(resolution = "720p", sizeBytes = 123), playback = progressive)))
        // Same handle, different signed/proxy URL: same key (the hit).
        val reminted = progressive.copy(playUrl = "https://cdn.invalid/file.mp4?token=xyz")
        assertEquals(
            PlaybackMediaItemFactory.stableCacheKey(PlaybackRendition(print = PrintInfo(resolution = "720p", sizeBytes = 123), playback = progressive)),
            PlaybackMediaItemFactory.stableCacheKey(PlaybackRendition(print = PrintInfo(resolution = "720p", sizeBytes = 123), playback = reminted)),
        )
        val hls = progressive.copy(protocol = "hls")
        assertNull(PlaybackMediaItemFactory.stableCacheKey(PlaybackRendition(playback = hls)))
        val local = progressive.copy(streamId = "local", playUrl = "content://media/1")
        assertNull(PlaybackMediaItemFactory.stableCacheKey(PlaybackRendition(playback = local)))
    }

    @Test
    fun `seed starts ahead of the resume point not byte zero`() {
        val total = 2_000_000_000L
        // Half-way resume seeds near half the file (minus back-off).
        val byte = seedStartByte(total, startPositionMs = 3_600_000L, durationMs = 7_200_000L)
        assertTrue(byte in (total / 2 - 4_000_000L)..(total / 2))
        assertEquals(0L, seedStartByte(total, 0L, 7_200_000L))
        assertEquals(0L, seedStartByte(null, 3_600_000L, 7_200_000L))
        assertEquals(0L, seedStartByte(total, 3_600_000L, 0L))
    }
}
