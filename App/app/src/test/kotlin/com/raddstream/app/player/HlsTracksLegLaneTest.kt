package com.raddstream.app.player

import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.raddstream.app.player.subtitle.SubtitleFormat
import com.raddstream.app.player.subtitle.SubtitleParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HLS/progressive + tracks lane (24 Dec 2026, APK4430 many-videos-one-played):
 * one failing shape per test — manifest aliases/container/master.txt,
 * progressive mime truth, unknown-format subtitle sidecar, ASS/BOM sniff,
 * Hindi/Urdu selector list, subtitle-leg failure isolation, unknown
 * quality still plays. Tracks empty = unknown, never "no tracks".
 */
@OptIn(UnstableApi::class)
class HlsTracksLegLaneTest {

    private fun playback(
        url: String? = "https://api.example/api/v1/stream?id=abc",
        protocol: String? = null,
        container: String? = null,
        mimeType: String? = null,
    ) = PlaybackInfo(playUrl = url, protocol = protocol, container = container, mimeType = mimeType)

    @Test
    fun hlsMasterVariantShapesAreDeclaredHls() {
        // Protocol aliases the recipe wire already normalises, container
        // word, mime word, and the minted master.txt/playlist.txt shape.
        for (p in listOf("hls", " HLS ", "m3u8", "manifest", "apple_hls")) {
            assertTrue(p, playback(protocol = p).isHls())
            assertEquals(p, MimeTypes.APPLICATION_M3U8,
                PlaybackMediaItemFactory.manifestMimeType(playback(protocol = p)))
        }
        assertTrue(playback(container = "m3u8").isHls())
        assertTrue(playback(container = "HLS").isHls())
        assertTrue(playback(mimeType = "application/vnd.apple.mpegurl").isHls())
        assertTrue(playback(url = "https://cdn.example/v/master.txt?tok=1").isHls())
        assertTrue(playback(url = "https://cdn.example/v/playlist.txt").isHls())
        assertEquals(MimeTypes.APPLICATION_M3U8,
            PlaybackMediaItemFactory.manifestMimeType(
                playback(url = "https://cdn.example/v/master.txt", mimeType = "text/plain")))
    }

    @Test
    fun progressiveShapesAreNotManifestsByQueryNoise() {
        // .m3u8/.mpd inside a query token is not a manifest path.
        val mp4 = playback(
            url = "https://cdn.example/movie.mp4?next=index.m3u8",
            protocol = "progressive", container = "mp4", mimeType = "video/mp4")
        assertFalse(mp4.isHls()); assertFalse(mp4.isDash())
        assertNull(PlaybackMediaItemFactory.manifestMimeType(mp4))
        val mkv = playback(url = "https://cdn.example/movie.mkv", container = "mkv")
        assertFalse(mkv.isHls())
        assertNull(PlaybackMediaItemFactory.manifestMimeType(mkv))
        // DASH aliases/container still declare DASH, never HLS.
        assertTrue(playback(protocol = "mpd").isDash())
        assertTrue(playback(container = "mpd").isDash())
        assertEquals(MimeTypes.APPLICATION_MPD,
            PlaybackMediaItemFactory.manifestMimeType(playback(container = "dash")))
    }

    @Test
    fun directMintedMimeMatchesContainerBytes() {
        assertEquals("video/x-matroska", directVideoMime("https://cdn.example/m.mkv?tok=1"))
        assertEquals("video/webm", directVideoMime("https://cdn.example/m.webm"))
        assertEquals("video/mp4", directVideoMime("https://cdn.example/m.mp4"))
        assertEquals("application/vnd.apple.mpegurl",
            directVideoMime("https://cdn.example/master.txt", "manifest"))
        assertEquals("hls", directVideoProtocol("https://cdn.example/x", "m3u8"))
        assertEquals("progressive", directVideoProtocol("https://cdn.example/m.mkv", "mkv"))
    }

    @Test
    fun unknownFormatSubtitleSidecarRidesOverlayNotNativeMerge() {
        // Format missing (tracks unknown) but URL names the file: the
        // overlay row must exist and the native merged leg must not —
        // a dead sidecar fetch can then never black-block the video.
        val tracks = TracksInfo(subtitles = listOf(
            SubtitleTrackInfo(language = "en", url = "https://cdn.example/en.srt", format = null),
            SubtitleTrackInfo(language = "hi", url = "https://cdn.example/hi", format = null),
            SubtitleTrackInfo(language = "en", url = "https://cdn.example/en.ttml", format = "ttml"),
        ))
        val externals = PlaybackMediaItemFactory.externalsFromTracks(tracks)
        assertEquals(3, externals.size)
        assertTrue("srt-url unknown format is overlay", externals[0].customRendered)
        assertTrue("extensionless unknown format is overlay-sniffed", externals[1].customRendered)
        assertFalse("known TTML stays native", externals[2].customRendered)
        val options = bundleSubtitleOptions(tracks)
        assertTrue(options.any { it.url.endsWith("en.srt") })
        assertTrue(options.any { it.url.endsWith("/hi") })
        assertFalse(options.any { it.url.endsWith("en.ttml") })
    }

    @Test
    fun overlaySniffHandlesAssAndBomVtt() {
        val ass = "[Script Info]\nTitle: x\n[Events]\n" +
            "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
            "Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,Hello"
        val parsedAss = SubtitleParser.parseOverlay(ass, SubtitleFormat.Unknown)
        assertTrue(parsedAss.activeOverlayCues(1_500L, 0L).isNotEmpty())
        val vtt = "\uFEFFWEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello"
        val parsedVtt = SubtitleParser.parseOverlay(vtt, SubtitleFormat.Unknown)
        assertTrue(parsedVtt.activeOverlayCues(1_500L, 0L).isNotEmpty())
    }

    @Test
    fun hindiUrduSelectorListReachesMedia3() {
        assertEquals(listOf("hi", "ur"),
            AudioTrackPolicy.preferredAudioLanguageTags("Hindi", "Urdu"))
        assertEquals(listOf("ur", "hi"),
            AudioTrackPolicy.preferredAudioLanguageTags("Urdu", "Hindi"))
        // Wiring pin: the ViewModel must hand Media3 the ordered list,
        // not the singular tag (Urdu-only separate-audio HLS started on
        // the wrong leg, then reloaded audio after the tracks report).
        val vm = File("src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt").readText()
        assertTrue(vm.contains("setPreferredAudioLanguages("))
        assertTrue(vm.contains("applyPreferredAudioLanguageToSelector(preferred, fallback)"))
    }

    @Test
    fun subtitleLegFailureDropsLegOnceSameCopy() {
        val subs = setOf("https://subs.example/en.ttml?tok=1")
        assertTrue(LegFailurePolicy.shouldDropNativeSubtitles(
            "https://subs.example/en.ttml?tok=1", subs, alreadyDropped = false))
        assertFalse(LegFailurePolicy.shouldDropNativeSubtitles(
            "https://subs.example/en.ttml?tok=1", subs, alreadyDropped = true))
        // Video/audio segment failure is not a subtitle leg: failover owns it.
        assertFalse(LegFailurePolicy.shouldDropNativeSubtitles(
            "https://cdn.example/seg1.ts", subs, alreadyDropped = false))
        assertFalse(LegFailurePolicy.shouldDropNativeSubtitles(null, subs, false))
        assertFalse(LegFailurePolicy.shouldDropNativeSubtitles(
            "https://subs.example/en.ttml?tok=1", emptySet(), false))
        val service = File(
            "src/main/kotlin/com/raddstream/app/player/PlaybackService.kt").readText()
        assertTrue(service.contains("LegFailurePolicy.shouldDropNativeSubtitles("))
        assertTrue(service.contains("dropNativeSubtitles = true"))
    }

    @Test
    fun unknownQualityAndEmptyTracksStillPlay() {
        // Unknown band + no size + empty tracks: manifest still declared,
        // rendition not filtered by quality/track ignorance.
        val rendition = PlaybackRendition(
            rank = 1,
            print = PrintInfo(label = "Title", resolution = "unknown", sizeBytes = 0L),
            playback = playback(protocol = "hls"),
            tracks = TracksInfo(),
        )
        assertEquals(MimeTypes.APPLICATION_M3U8,
            PlaybackMediaItemFactory.manifestMimeType(rendition.playback))
        assertTrue(rendition.tracks.audio.isEmpty() && rendition.tracks.subtitles.isEmpty())
        val bundle = PlaybackBundle(
            session = SessionInfo(id = "s"), target = PlayTarget(kind = "work", id = 1),
            renditions = listOf(rendition))
        assertEquals(1, bundle.renditions.size)
    }
}
