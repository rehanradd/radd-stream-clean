package com.raddstream.app.http

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// HLS download identity is bound to the download id: legs wear
// their own copy's headers, gated cross-host, and the shared
// registry's same-host guess never answers for a download.
class HlsIdBoundIdentityTest {

    private val playlist = "https://cdn.example/hls/title/master.m3u8"
    private val segment = "https://cdn.example/hls/title/720/seg_001.ts"
    private val mine = mapOf(
        "Referer" to "https://one.example/",
        "Cookie" to "session=one",
        "Authorization" to "Bearer one",
    )
    private val other = mapOf(
        "Referer" to "https://two.example/",
        "Cookie" to "session=two",
        "Authorization" to "Bearer two",
    )

    private fun legHeaders(
        registry: UrlHeaderRegistry,
        id: String,
        url: String,
        playlistHeaders: Map<String, String> = mine,
    ): Map<String, String> = MediaHeaderResolver.resolveForDownload(
        url, playlist, playlistHeaders,
        registered = registry.resolveForDownload(id, url),
    )

    @Test
    fun `parallel downloads on one host keep their own identity per leg`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", playlist, mine)
        registry.registerForDownload(
            "dl-2", "https://cdn.example/hls/title/other.m3u8", other,
        )
        for (leg in listOf(
            playlist,
            "https://cdn.example/hls/title/720/index.m3u8",
            segment,
            "https://cdn.example/hls/title/key.bin",
        )) {
            val headers = legHeaders(registry, "dl-1", leg)
            assertEquals(leg, "https://one.example/", headers["Referer"])
            assertEquals(leg, "session=one", headers["Cookie"])
        }
    }

    @Test
    fun `foreign exact registration for a leg never changes this download`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", playlist, mine)
        // Another copy/player registers this exact segment URL.
        registry.register(segment, other)
        val headers = legHeaders(registry, "dl-1", segment)
        assertEquals("https://one.example/", headers["Referer"])
        assertEquals("session=one", headers["Cookie"])
    }

    @Test
    fun `cross-host leg keeps own identity and drops secrets`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", playlist, mine)
        val headers = legHeaders(
            registry, "dl-1", "https://segments.example.net/title/seg_001.ts",
        )
        assertEquals("https://one.example/", headers["Referer"])
        assertFalse(headers.keys.any { it.equals("Cookie", true) })
        assertFalse(headers.keys.any { it.equals("Authorization", true) })
    }

    @Test
    fun `downgraded same-host leg drops secrets`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", playlist, mine)
        val headers = legHeaders(
            registry, "dl-1", "http://cdn.example/hls/title/720/seg_001.ts",
        )
        assertEquals("https://one.example/", headers["Referer"])
        assertFalse(headers.keys.any { it.equals("Cookie", true) })
        assertFalse(headers.keys.any { it.equals("Authorization", true) })
    }

    @Test
    fun `unbound download falls back to gated playlist identity only`() {
        val registry = UrlHeaderRegistry()
        registry.register(segment, other)
        val headers = legHeaders(registry, "dl-unknown", segment)
        assertEquals("https://one.example/", headers["Referer"])
        assertEquals("session=one", headers["Cookie"])
        assertTrue(
            legHeaders(registry, "dl-unknown", segment, emptyMap()).isEmpty(),
        )
    }

    @Test
    fun `hls drive id-binds mint and row and picks variant by minted band`() {
        val service = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/" +
                "DownloadService.kt",
        ).readText()
        val hls = service.substringAfter("private suspend fun downloadHlsFile")
            .substringBefore("private fun prepareSidecarOutput")
        // Mint branch and direct/recursive row both bind by id.
        assertTrue(
            hls.split("registerForDownload(\n                            id, playlistUrl, playlistHeaders,")
                .size >= 2,
        )
        assertTrue(hls.contains("registerForDownload(\n                id, playlistUrl, playlistHeaders,"))
        // Provider answers from the id-bound map, never the
        // shared registry guess.
        assertTrue(hls.contains(".resolveForDownload(id, url)"))
        assertFalse(hls.contains("MediaHeaderResolver.resolve("))
        // Variant band comes from the mint, not the stale row.
        // Saver fallback (plan / band_map key) only fills a
        // null/unreadable minted band; minted band stays first.
        assertTrue(hls.contains("downloadBand = mintedBand ?: entry.band"))
        assertTrue(
            hls.contains(
                "band = resolveSaverBand(downloadBand, recipePlan?.band, mintedSaverBand),",
            ),
        )
        assertFalse(hls.contains("band = entry.band,"))
    }
}
