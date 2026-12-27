package com.raddstream.app.player

import com.raddstream.app.http.MediaHeaderResolver
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.models.Codec
import com.raddstream.app.network.models.Container
import com.raddstream.app.network.models.LinkClassification
import com.raddstream.app.network.models.PlayProtocol
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Header/protocol/container/codec classification truth
 * (27 Dec 2026). Doors disagreed on alias spellings, a TS file
 * read as HLS, an unknown protocol lost cross-host headers, and
 * Cast declared every progressive copy MP4. Owned
 * example.invalid fixtures only; no catalog link touched.
 */
class HeaderProtocolContainerCodec20261227Test {

    @Test
    fun normalizeProtocolReadsAliasSpellingsAndParameters() {
        for (word in listOf(
            "application/vnd.apple.mpegurl; charset=utf-8",
            "audio/x-mpegurl", ".m3u8", "apple-hls", "hls_manifest",
        )) assertEquals(word, "hls", WireRecipe.normalizeProtocol(word))
        for (word in listOf("application/mpd", "mpeg-dash", ".mpd")) {
            assertEquals(word, "dash", WireRecipe.normalizeProtocol(word))
        }
        for (word in listOf(
            "video/x-matroska; codecs=\"hvc1\"", "matroska", "video/mp2t", ".mkv",
        )) assertEquals(word, "progressive", WireRecipe.normalizeProtocol(word))
        // A codec word alone is not a protocol.
        assertNull(WireRecipe.normalizeProtocol("h264"))
        assertNull(WireRecipe.normalizeProtocol("hevc"))
    }

    @Test
    fun playbackShapeIsOneAnswerNeverBothManifests() {
        val dash = PlaybackInfo(
            playUrl = "https://cdn.example.invalid/play/abc",
            protocol = "dash", container = "m3u8",
            mimeType = "application/vnd.apple.mpegurl",
        )
        assertTrue(dash.isDash())
        assertFalse(dash.isHls())
        val measured = PlaybackInfo(
            playUrl = "https://cdn.example.invalid/play/abc",
            protocol = "progressive",
            mimeType = "application/vnd.mpegurl; charset=utf-8",
        )
        assertTrue(measured.isHls())
        val file = PlaybackInfo(
            playUrl = "https://cdn.example.invalid/play/movie.mp4?next=master.txt",
            protocol = null, container = "video/x-matroska",
        )
        assertFalse(file.isHls())
        assertFalse(file.isDash())
    }

    @Test
    fun linkClassificationTsAndQueryNoiseAreNotManifests() {
        assertFalse(LinkClassification.isHls("video/MP2T", "https://cdn.example.invalid/a.ts"))
        assertFalse(
            LinkClassification.isHls(null, "https://cdn.example.invalid/movie.mp4?f=x.m3u8"),
        )
        assertTrue(LinkClassification.isHls("audio/mpegurl", "https://cdn.example.invalid/a"))
        assertTrue(LinkClassification.isDash("application/mpd", "https://cdn.example.invalid/a"))
        assertFalse(LinkClassification.isDash("video/mp4", "https://cdn.example.invalid/a.mpd"))
    }

    @Test
    fun headerResolverUnknownProtocolKeepsCrossHostIdentity() {
        val headers = mapOf("Referer" to "https://bridge.example.invalid/")
        for (protocol in listOf(null, "unknown-word", "application/vnd.mpegurl")) {
            assertEquals(
                protocol.toString(), headers,
                MediaHeaderResolver.resolve(
                    uri = "https://segments.example.invalid/seg_001.m2ts",
                    activePlayUrl = "https://cdn.example.invalid/play/master.txt?tok=1",
                    activeProtocol = protocol,
                    activeHeaders = headers,
                    registry = UrlHeaderRegistry(),
                ),
            )
        }
        // Explicit progressive cross-host media leg carries identity
        // only (Referer here); Cookie/Auth stay gated in lane test.
        assertEquals(
            headers,
            MediaHeaderResolver.resolve(
                uri = "https://segments.example.invalid/movie.m2ts",
                activePlayUrl = "https://cdn.example.invalid/play/abc",
                activeProtocol = "video/mp4",
                activeHeaders = headers,
                registry = UrlHeaderRegistry(),
            ),
        )
    }

    @Test
    fun codecContainerAndProtocolWireAliases() {
        assertEquals(Codec.H264, Codec.fromWire("avc1.640028"))
        assertEquals(Codec.H265, Codec.fromWire("hvc1.1.6.L93"))
        assertEquals(Codec.AV1, Codec.fromWire("av01.0.08M"))
        assertEquals(Container.MKV, Container.fromWire("video/x-matroska; codecs=hvc1"))
        assertEquals(Container.TS, Container.fromWire("video/mp2t"))
        assertEquals(Container.MOV, Container.fromWire(".quicktime"))
        assertEquals(PlayProtocol.HLS, PlayProtocol.fromWire("application/vnd.mpegurl"))
        assertEquals(PlayProtocol.DASH, PlayProtocol.fromWire("mpeg-dash"))
        assertEquals(PlayProtocol.PROGRESSIVE, PlayProtocol.fromWire("matroska"))
    }

    @Test
    fun castContentTypeKeepsProgressiveContainerTruth() {
        assertEquals(
            "video/x-matroska",
            castContentType(PlaybackInfo(protocol = "progressive", container = "matroska")),
        )
        assertEquals(
            "video/webm",
            castContentType(PlaybackInfo(protocol = "progressive", mimeType = "video/webm; codecs=vp9")),
        )
        assertEquals(
            "application/x-mpegurl",
            castContentType(PlaybackInfo(protocol = "application/vnd.mpegurl")),
        )
    }
}
