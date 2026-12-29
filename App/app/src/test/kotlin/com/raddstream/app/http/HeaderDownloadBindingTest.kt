package com.raddstream.app.http

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Header identity bound to a download id: a shared URL registered
// by two copies must never lend one copy's headers to the other.
class HeaderDownloadBindingTest {

    private val url = "https://cdn.example/title/file.mp4"
    private val one = mapOf("Referer" to "https://one.example/")
    private val two = mapOf("Referer" to "https://two.example/")

    @Test
    fun `bound headers resolve only for their own download id`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", url, one)
        registry.registerForDownload("dl-2", url, two)
        assertEquals(one, registry.resolveForDownload("dl-1", url))
        assertEquals(two, registry.resolveForDownload("dl-2", url))
        assertTrue(registry.resolveForDownload("dl-3", url).isEmpty())
        assertTrue(registry.resolveForDownload("", url).isEmpty())
    }

    @Test
    fun `shared url with conflicting bound headers refuses to guess`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", url, one)
        assertEquals(one, registry.resolve(url))
        registry.registerForDownload("dl-2", url, two)
        assertTrue(registry.resolve(url).isEmpty())
    }

    @Test
    fun `rebind replaces the stale url for the same download`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", url, one)
        val fresh = "https://cdn.example/title/file2.mp4"
        registry.registerForDownload("dl-1", fresh, two)
        assertEquals(two, registry.resolveForDownload("dl-1", fresh))
        // The old address now resolves only through this same
        // download's own binding, with its current headers.
        assertEquals(two, registry.resolveForDownload("dl-1", url))
    }

    @Test
    fun `remove download drops only its binding`() {
        val registry = UrlHeaderRegistry()
        registry.registerForDownload("dl-1", url, one)
        registry.registerForDownload("dl-2", url, two)
        registry.removeDownload("dl-1")
        assertTrue(registry.resolveForDownload("dl-1", url).isEmpty())
        assertEquals(two, registry.resolveForDownload("dl-2", url))
        assertEquals(two, registry.resolve(url))
    }

    @Test
    fun `bound leg under the manifest directory resolves for its keep only`() {
        val registry = UrlHeaderRegistry()
        val manifest = "https://cdn.example/hls/title/master.m3u8"
        registry.registerForDownload("keep-1", manifest, one)
        assertEquals(
            one,
            registry.resolveForDownload(
                "keep-1", "https://cdn.example/hls/title/720/seg_001.ts",
            ),
        )
        assertTrue(
            registry.resolveForDownload(
                "keep-2", "https://cdn.example/hls/title/720/seg_001.ts",
            ).isEmpty(),
        )
    }
}
