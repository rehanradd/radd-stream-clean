package com.raddstream.app.images

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 7 (M4): the art-URL gate — which hosts Coil may fetch directly.
 * The server already vets catalog art through `/api/v1/art`, so this is the
 * client-side second lock: a scraped-site host must never learn a viewer
 * opened a title, while our own server, the public CDNs and neutral upload
 * hosts keep loading.
 */
class ArtUrlPolicyTest {

    private val serverHost = "raddstream.duckdns.org"

    @Test
    fun `our own server art-ref is allowed`() {
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://raddstream.duckdns.org/api/v1/art?id=abc&k=poster&n=0",
                serverHost,
            ),
        )
    }

    @Test
    fun `a public CDN poster is allowed`() {
        assertTrue(ArtUrlPolicy.isAllowed("https://image.tmdb.org/t/p/w500/abc.jpg", serverHost))
        assertTrue(ArtUrlPolicy.isAllowed("https://m.media-amazon.com/images/abc.jpg", serverHost))
    }

    @Test
    fun `a wikimedia cast photo is allowed`() {
        // 3496: /api/v1/person's Wikipedia fallback serves faces from
        // upload.wikimedia.org (Junko Takeuchi, measured live). The
        // host was missing here, so Coil refused the photo and the
        // cast row fell back to initials. A lookalike stays blocked.
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://upload.wikimedia.org/wikipedia/commons/2/20/Junko_Takeuchi.jpg",
                serverHost,
            ),
        )
        assertFalse(
            ArtUrlPolicy.isAllowed(
                "https://upload.wikimedia.org.evil.com/x.jpg",
                serverHost,
            ),
        )
    }

    @Test
    fun `a scraped-site host is blocked`() {
        assertFalse(ArtUrlPolicy.isAllowed("https://hindilinks4u.example/poster.jpg", serverHost))
        assertFalse(ArtUrlPolicy.isAllowed("https://some-random-host.net/img.png", serverHost))
    }

    @Test
    fun `a wsrv proxy url is allowed`() {
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://wsrv.nl/?url=https%3A%2F%2Fimage.tmdb.org%2Ft%2Fp%2Fw500%2Fabc.jpg&w=500&output=webp&q=72",
                serverHost,
            ),
        )
    }

    @Test
    fun `a wsrv lookalike host is blocked`() {
        assertFalse(
            ArtUrlPolicy.isAllowed(
                "https://wsrv.nl.evil.com/?url=https%3A%2F%2Fimage.tmdb.org%2Ft%2Fp%2Fw500%2Fabc.jpg",
                serverHost,
            ),
        )
        assertFalse(ArtUrlPolicy.isAllowed("https://notwsrv.nl/abc.jpg", serverHost))
    }

    @Test
    fun `a neutral upload host is allowed`() {
        assertTrue(ArtUrlPolicy.isAllowed("https://i.imgur.com/abc.jpg", serverHost))
        assertTrue(ArtUrlPolicy.isAllowed("https://iili.io/abc.jpg", serverHost))
        assertTrue(ArtUrlPolicy.isAllowed("https://lh3.googleusercontent.com/abc.jpg", serverHost))
    }

    @Test
    fun `relative and garbage urls are never allowed`() {
        assertFalse(ArtUrlPolicy.isAllowed("/api/v1/art?id=abc", serverHost))
        assertFalse(ArtUrlPolicy.isAllowed("poster.jpg", serverHost))
        assertFalse(ArtUrlPolicy.isAllowed(null, serverHost))
        assertFalse(ArtUrlPolicy.isAllowed("", serverHost))
        assertFalse(ArtUrlPolicy.isAllowed("not a url at all", serverHost))
    }

    @Test
    fun `non-http schemes are never allowed`() {
        assertFalse(ArtUrlPolicy.isAllowed("javascript:alert(1)", serverHost))
        assertFalse(ArtUrlPolicy.isAllowed("ftp://image.tmdb.org/abc.jpg", serverHost))
        assertFalse(ArtUrlPolicy.isAllowed("file:///etc/passwd", serverHost))
    }

    @Test
    fun `a bundled seed asset is allowed even with the server host set`() {
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "file:///android_asset/bundled_posters/p3831.webp",
                serverHost,
            ),
        )
        assertTrue(ArtUrlPolicy.isBundledAsset("file:///android_asset/bundled_posters/b3831.webp"))
    }

    @Test
    fun `a file url outside the seed directory is still refused`() {
        assertFalse(ArtUrlPolicy.isAllowed("file:///android_asset/other/p1.webp", serverHost))
        assertFalse(
            ArtUrlPolicy.isAllowed(
                "file:///android_asset/bundled_posters/../../secret.txt",
                serverHost,
            ),
        )
        assertFalse(ArtUrlPolicy.isBundledAsset("file:///android_asset/other/p1.webp"))
        assertFalse(ArtUrlPolicy.isBundledAsset("file:///etc/passwd"))
        assertFalse(ArtUrlPolicy.isBundledAsset(null))
    }

    @Test
    fun `an unknown host fails closed while the server host is still loading`() {
        assertFalse(ArtUrlPolicy.isAllowed("https://hindilinks4u.example/poster.jpg", null))
        assertTrue(ArtUrlPolicy.isAllowed("https://image.tmdb.org/x.jpg", null))
        assertFalse(ArtUrlPolicy.isAllowed("https://wsrv.nl/?url=https%3A%2F%2Fevil.example%2Fx.jpg", serverHost))
        assertTrue(ArtUrlPolicy.isAllowed("https://s4.anilist.co/x.jpg", serverHost))
        assertFalse(ArtUrlPolicy.isAllowedLogo("http://example.com/logo.png"))
        assertFalse(ArtUrlPolicy.isAllowedLogo("https://192.168.1.2/logo.png"))
        assertTrue(ArtUrlPolicy.isAllowedLogo("https://example.com/logo.png"))
        assertFalse(ArtUrlPolicy.isAllowed("https://hindilinks4u.example/poster.jpg", serverHost))
    }

    @Test
    fun `art minted on our other host is allowed`() {
        // Configured ccwu, art handle minted on duckdns (and vice versa):
        // both are ours, refusing one blanked v2-rail posters (3472).
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://raddstream.duckdns.org/api/v1/art?id=abc&k=poster&n=0",
                "radd-stream.ccwu.cc",
                listOf("raddstream.duckdns.org", "radd-stream.ccwu.cc"),
            ),
        )
        assertFalse(
            ArtUrlPolicy.isAllowed(
                "https://evil.example/api/v1/art?id=abc",
                "radd-stream.ccwu.cc",
                listOf("raddstream.duckdns.org", "radd-stream.ccwu.cc"),
            ),
        )
    }

    @Test
    fun `a root-relative art handle resolves against the configured server`() {
        assertEquals(
            "https://radd-stream.ccwu.cc/api/v1/art?id=abc&k=poster&n=0",
            ArtUrlPolicy.resolveArtUrl(
                "/api/v1/art?id=abc&k=poster&n=0",
                "https://radd-stream.ccwu.cc/",
            ),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w500/abc.jpg",
            ArtUrlPolicy.resolveArtUrl("https://image.tmdb.org/t/p/w500/abc.jpg", "https://x"),
        )
        assertEquals("/other/path", ArtUrlPolicy.resolveArtUrl("/other/path", "https://x"))
        assertNull(ArtUrlPolicy.resolveArtUrl(null, "https://x"))
    }

    @Test
    fun `bundled asset path is the in-apk path`() {
        assertEquals(
            "bundled_posters/p3831.webp",
            ArtUrlPolicy.bundledAssetPath("file:///android_asset/bundled_posters/p3831.webp"),
        )
        assertNull(ArtUrlPolicy.bundledAssetPath("https://image.tmdb.org/x.jpg"))
    }

    @Test
    fun `hostOf reads the configured server host`() {
        assertEquals("raddstream.duckdns.org", ArtUrlPolicy.hostOf("https://raddstream.duckdns.org"))
        assertEquals("92.4.95.252", ArtUrlPolicy.hostOf("http://92.4.95.252:8080"))
        assertNull(ArtUrlPolicy.hostOf(null))
        assertNull(ArtUrlPolicy.hostOf(""))
    }
}
