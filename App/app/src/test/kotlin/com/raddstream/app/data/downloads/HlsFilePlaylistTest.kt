package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pure HLS parsing behind the HLS-to-file downloader (9 Dec 2026, AirFlix pattern):
 * master variants, VOD detection, segment/key/byte-range parsing, and the playlist
 * signature the resume trusts. No networking here — the transfer loop is pinned by
 * [HlsFileDownloaderTest].
 */
class HlsFilePlaylistTest {

    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
        low.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720
        mid.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
        high.m3u8
    """.trimIndent()

    private val media = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:6
        #EXT-X-MEDIA-SEQUENCE:0
        #EXTINF:6.0,
        seg0.ts
        #EXTINF:6.0,
        seg1.ts
        #EXT-X-ENDLIST
    """.trimIndent()

    @Test
    fun `master variants parse with their bandwidths`() {
        val variants = HlsFilePlaylist.parseMasterVariants(master)
        assertEquals(3, variants.size)
        assertEquals(800_000L, variants[0].bandwidth)
        assertEquals("low.m3u8", variants[0].uri)
        assertEquals(5_000_000L, variants[2].bandwidth)
        assertEquals("high.m3u8", variants[2].uri)
    }

    @Test
    fun `540 variant is 480 category and null band never highest`() {
        val m = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1800000,RESOLUTION=960x540
            mid540.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            high.m3u8
        """.trimIndent()
        assertEquals("mid540.m3u8", HlsFilePlaylist.pickVariantForBand(m, "480p"))
        assertEquals("mid540.m3u8", HlsFilePlaylist.pickVariantForBand(m, "SD"))
        assertNull(HlsFilePlaylist.pickVariantForBand(m, null))
        assertNull(HlsFilePlaylist.pickVariantForBand(m, ""))
        assertNull(HlsFilePlaylist.pickVariantForBand(m, "unspecified"))
    }

    @Test
    fun `a media playlist has no variants`() {
        assertTrue(HlsFilePlaylist.parseMasterVariants(media).isEmpty())
        assertNull(HlsFilePlaylist.pickVariantForBand(media, "480p"))
    }

    @Test
    fun `a master playlist is a master and a media playlist is not`() {
        assertTrue(HlsFilePlaylist.isMaster(master))
        assertFalse(HlsFilePlaylist.isMaster(media))
    }

    @Test
    fun `endlist marks a playlist vod`() {
        assertTrue(HlsFilePlaylist.isVod(media))
    }

    @Test
    fun `playlist type vod marks a playlist vod without endlist`() {
        val text = "#EXTM3U\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:6.0,\nseg0.ts\n"
        assertTrue(HlsFilePlaylist.isVod(text))
    }

    @Test
    fun `a live playlist is not vod`() {
        // No ENDLIST, no PLAYLIST-TYPE:VOD — the endless playlist a file download
        // must refuse, never chase.
        val live = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:42\n#EXTINF:6.0,\nseg42.ts\n"
        assertFalse(HlsFilePlaylist.isVod(live))
    }

    @Test
    fun `media segments parse with durations in order`() {
        val parsed = HlsFilePlaylist.parseMediaPlaylist(media)
        assertEquals(2, parsed.segments.size)
        assertEquals("seg0.ts", parsed.segments[0].uri)
        assertEquals(6.0, parsed.segments[0].durationSeconds, 0.001)
        assertEquals(1, parsed.segments[1].index)
        assertEquals(0, parsed.mediaSequence)
        assertTrue(parsed.isVod)
        assertNull(parsed.initSegmentUri)
    }

    @Test
    fun `media sequence is read`() {
        val text = "#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:41\n#EXTINF:6.0,\nseg41.ts\n#EXT-X-ENDLIST\n"
        assertEquals(41, HlsFilePlaylist.parseMediaPlaylist(text).mediaSequence)
    }

    @Test
    fun `map init segment is read with its byte range`() {
        val text = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4",BYTERANGE="720@0"
            #EXTINF:6.0,
            seg0.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsFilePlaylist.parseMediaPlaylist(text)
        assertEquals("init.mp4", parsed.initSegmentUri)
        assertEquals(720L, parsed.initByteRange?.length)
        assertEquals(0L, parsed.initByteRange?.offset)
    }

    @Test
    fun `explicit byte ranges parse with offsets`() {
        val text = """
            #EXTM3U
            #EXT-X-BYTERANGE:100@0
            #EXTINF:6.0,
            file.ts
            #EXT-X-BYTERANGE:100@200
            #EXTINF:6.0,
            file.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsFilePlaylist.parseMediaPlaylist(text)
        assertEquals(100L, parsed.segments[0].byteRange?.length)
        assertEquals(0L, parsed.segments[0].byteRange?.offset)
        assertEquals(100L, parsed.segments[1].byteRange?.length)
        assertEquals(200L, parsed.segments[1].byteRange?.offset)
    }

    @Test
    fun `an offset-less byte range continues the previous sub-range of the same file`() {
        val text = """
            #EXTM3U
            #EXT-X-BYTERANGE:100@0
            #EXTINF:6.0,
            file.ts
            #EXT-X-BYTERANGE:100
            #EXTINF:6.0,
            file.ts
            #EXT-X-BYTERANGE:50
            #EXTINF:6.0,
            file.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsFilePlaylist.parseMediaPlaylist(text)
        assertEquals(0L, parsed.segments[0].byteRange?.offset)
        assertEquals(100L, parsed.segments[1].byteRange?.offset)
        assertEquals(200L, parsed.segments[2].byteRange?.offset)
        assertEquals(50L, parsed.segments[2].byteRange?.length)
    }

    @Test
    fun `an offset-less first byte range starts at zero`() {
        val text = "#EXTM3U\n#EXT-X-BYTERANGE:100\n#EXTINF:6.0,\nfile.ts\n#EXT-X-ENDLIST\n"
        val parsed = HlsFilePlaylist.parseMediaPlaylist(text)
        assertEquals(0L, parsed.segments[0].byteRange?.offset)
    }

    @Test
    fun `key applies to the segments after it and none clears it`() {
        val text = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x00000000000000000000000000000001
            #EXTINF:6.0,
            seg0.ts
            #EXTINF:6.0,
            seg1.ts
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:6.0,
            seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsFilePlaylist.parseMediaPlaylist(text)
        assertEquals("AES-128", parsed.segments[0].key?.method)
        assertEquals("key.bin", parsed.segments[0].key?.uri)
        assertEquals("0x00000000000000000000000000000001", parsed.segments[0].key?.ivHex)
        assertEquals("AES-128", parsed.segments[1].key?.method)
        assertNull(parsed.segments[2].key)
    }

    @Test
    fun `signature is stable for the same playlist and changes with it`() {
        val base = "https://example.invalid/play.m3u8"
        val first = HlsFilePlaylist.playlistSignature(base, media)
        assertEquals(first, HlsFilePlaylist.playlistSignature(base, media))
        assertEquals(64, first.length)
        // Re-minted signed URLs/base = same copy, stable signature.
        assertEquals(first, HlsFilePlaylist.playlistSignature(
            "https://example.invalid/other.m3u8", media.replace("seg0.ts", "seg0.ts?x=1")))
        // Structural change = different copy.
        assertFalse(first == HlsFilePlaylist.playlistSignature(base, media.replace("#EXTINF:6.0", "#EXTINF:4.0")))
    }

    @Test
    fun `checkpoint round-trips and corrupt text decodes to null`() {
        val checkpoint = HlsFileCheckpoint("abcdef", 2, 1234L)
        assertEquals(checkpoint, HlsFileCheckpoint.decode(checkpoint.encode()))
        assertNull(HlsFileCheckpoint.decode(null))
        assertNull(HlsFileCheckpoint.decode(""))
        assertNull(HlsFileCheckpoint.decode("no-bars-here"))
        assertNull(HlsFileCheckpoint.decode("sig|-1|0"))
        assertNull(HlsFileCheckpoint.decode("sig|2|-5"))
    }

    @Test
    fun `variant pick stays at or below picked band`() {
        assertEquals("mid.m3u8", HlsFilePlaylist.pickVariantForBand(master, "720p"))
        assertEquals("low.m3u8", HlsFilePlaylist.pickVariantForBand(master, "480p"))
        assertNull(HlsFilePlaylist.pickVariantForBand(master, null))
        assertNull(HlsFilePlaylist.pickVariantForBand(master, "240p"))
    }

    @Test
    fun `saver steps up to lowest variant only with a readable pick`() {
        // streamhg shape: 1080-only master, 480/720 pick. Play
        // passes, saver must not refuse the same master forever.
        val aboveOnly = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            high.m3u8
        """.trimIndent()
        assertNull(HlsFilePlaylist.variantForBand(aboveOnly, "720p"))
        assertEquals(
            "high.m3u8",
            HlsFilePlaylist.saverVariantForBand(aboveOnly, "720p")?.uri,
        )
        assertEquals(
            "high.m3u8",
            HlsFilePlaylist.saverVariantForBand(aboveOnly, "480p")?.uri,
        )
        // No pick = no licence to save any size: honest refuse.
        assertNull(HlsFilePlaylist.saverVariantForBand(aboveOnly, null))
        assertNull(HlsFilePlaylist.saverVariantForBand(aboveOnly, "unknown"))
        // At/below pick still wins; step-up never upsells past it.
        assertEquals(
            "mid.m3u8",
            HlsFilePlaylist.saverVariantForBand(master, "720p")?.uri,
        )
        assertEquals(
            "low.m3u8",
            HlsFilePlaylist.saverVariantForBand(master, "480p")?.uri,
        )
    }

    @Test
    fun `portrait variant band uses short side`() {
        val portrait = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=720x1280
            portrait.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            high.m3u8
        """.trimIndent()
        assertEquals("portrait.m3u8", HlsFilePlaylist.pickVariantForBand(portrait, "720p"))
    }

    @Test
    fun `selected audio and subtitle languages outrank manifest defaults`() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio-en.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Tamil",LANGUAGE="ta",URI="audio-ta.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="Hindi",LANGUAGE="hi",URI="sub-hi.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="Urdu",LANGUAGE="ur",URI="sub-ur.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="sub-en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="Spanish",LANGUAGE="es",URI="sub-es.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720,AUDIO="aud",SUBTITLES="sub"
            mid.m3u8
        """.trimIndent()
        val variant = HlsFilePlaylist.variantForBand(text, "720p")
        val renditions = HlsFilePlaylist.parseMediaRenditions(text)
        // No selection: DEFAULT audio, hi/ur/en subtitles (cap 3).
        assertEquals(
            listOf("audio-en.m3u8", "sub-hi.m3u8", "sub-ur.m3u8", "sub-en.m3u8"),
            HlsFilePlaylist.renditionsForVariant(renditions, variant).map { it.uri },
        )
        // Selected Tamil audio and Spanish subtitles: the local
        // copy carries the tracks the viewer was using, and the
        // selected subtitle keeps a slot inside the cap.
        assertEquals(
            listOf("audio-ta.m3u8", "sub-es.m3u8", "sub-hi.m3u8", "sub-ur.m3u8"),
            HlsFilePlaylist.renditionsForVariant(
                renditions, variant,
                selectedAudioLanguage = "tam",
                selectedSubtitleLanguage = "es-ES",
            ).map { it.uri },
        )
        // A selection the manifest does not carry falls back to
        // the defaults, never to nothing.
        assertEquals(
            "audio-en.m3u8",
            HlsFilePlaylist.renditionsForVariant(
                renditions, variant, selectedAudioLanguage = "fr",
            ).first().uri,
        )
    }

    @Test
    fun `no resolutions picks lowest bandwidth for a picked band`() {
        val unknown = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=5000000
            high.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=800000
            low.m3u8
        """.trimIndent()
        assertEquals("low.m3u8", HlsFilePlaylist.pickVariantForBand(unknown, "720p"))
    }
}
