package com.raddstream.app.player

import androidx.media3.common.MimeTypes
import com.raddstream.app.http.MediaHeaderResolver
import com.raddstream.app.http.UrlHeaderRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Protocol alias truth (27 Dec 2026): the wire carries m3u8 /
 * manifest / apple_hls / mpd spellings. Fullscreen and download
 * normalise them; Detail inline and the header resolver compared
 * the raw word, so an alias copy with an extensionless minted
 * address froze on the poster while Download passed. Owned
 * example.invalid fixtures only.
 */
@RunWith(RobolectricTestRunner::class)
class ProtocolAlias20261227Test {

    @Test
    fun inlineItemDeclaresManifestForEveryHlsAlias() {
        for (alias in listOf("hls", "m3u8", "manifest", "apple_hls", "application/x-mpegurl", "application/vnd.apple.mpegurl")) {
            val item = PlaybackMediaItemFactory.detailInlineItem(
                url = "https://cdn.example.invalid/play/abc123",
                protocol = alias,
            )
            assertEquals(alias, MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
        }
    }

    @Test
    fun inlineItemDeclaresManifestForEveryDashAlias() {
        for (alias in listOf("dash", "mpd", "mpeg_dash", "application/dash+xml")) {
            val item = PlaybackMediaItemFactory.detailInlineItem(
                url = "https://cdn.example.invalid/play/abc123",
                protocol = alias,
            )
            assertEquals(alias, MimeTypes.APPLICATION_MPD, item.localConfiguration?.mimeType)
        }
    }

    @Test
    fun inlineItemUnknownProtocolFallsBackToAddressShape() {
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            PlaybackMediaItemFactory.detailInlineItem(
                url = "https://cdn.example.invalid/play/master.txt?tok=1",
                protocol = null,
            ).localConfiguration?.mimeType,
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            PlaybackMediaItemFactory.detailInlineItem(
                url = "https://cdn.example.invalid/play/manifest.mpd",
                protocol = "unknown-word",
            ).localConfiguration?.mimeType,
        )
    }

    @Test
    fun inlineItemProgressiveWordOutvotesAddressNoise() {
        assertNull(
            PlaybackMediaItemFactory.detailInlineItem(
                url = "https://cdn.example.invalid/play/movie.mp4",
                protocol = "progressive",
            ).localConfiguration?.mimeType,
        )
        assertNull(
            PlaybackMediaItemFactory.detailInlineItem(
                url = "https://cdn.example.invalid/play/abc123",
                protocol = null,
            ).localConfiguration?.mimeType,
        )
    }

    @Test
    fun headerResolverAliasProtocolKeepsSegmentIdentityCrossHost() {
        val headers = mapOf("Referer" to "https://bridge.example.invalid/")
        for (alias in listOf("m3u8", "manifest", "apple_hls", "mpd", "mpeg_dash")) {
            val resolved = MediaHeaderResolver.resolve(
                uri = "https://segments.example.invalid/seg_001.ts",
                activePlayUrl = "https://cdn.example.invalid/play/abc123",
                activeProtocol = alias,
                activeHeaders = headers,
                registry = UrlHeaderRegistry(),
            )
            assertEquals(alias, headers["Referer"], resolved["Referer"])
        }
        // Progressive redirect target on another host wears identity
        // only (Referer here), same as Download's minted headers.
        val progressive = MediaHeaderResolver.resolve(
            uri = "https://segments.example.invalid/movie.mp4",
            activePlayUrl = "https://cdn.example.invalid/play/abc123",
            activeProtocol = "progressive",
            activeHeaders = headers,
            registry = UrlHeaderRegistry(),
        )
        assertEquals(headers["Referer"], progressive["Referer"])
    }
}
