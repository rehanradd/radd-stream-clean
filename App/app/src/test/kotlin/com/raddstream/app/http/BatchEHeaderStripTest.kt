package com.raddstream.app.http

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.raddstream.app.data.cache.MegaDecryptProxy
import com.raddstream.app.data.downloads.downloadOkHttpClient
import com.raddstream.app.di.CacheModule

// Batch E: Cookie/Authorization ride only the same host
// without a downgrade, or an exact-registered leg. Identity
// (Referer/User-Agent/Origin) still rides cross-host legs so
// playback does not regress; the secret is what strips.
class BatchEHeaderStripTest {

    private val identity = mapOf(
        "Referer" to "https://bridge.example/",
        "User-Agent" to "Mozilla/5.0 Chrome/126",
        "Origin" to "https://bridge.example",
        "Cookie" to "sess=example",
        "Authorization" to "Bearer example",
    )
    private val identityOnly = identity - "Cookie" - "Authorization"

    @Test
    fun sensitiveAllowedSameHostUpgradeAndRegisteredOnly() {
        assertTrue(
            HttpHeaders.sensitiveAllowed(
                "https://cdn.example/a.m3u8", "https://CDN.example./seg.ts",
            ),
        )
        assertTrue(
            HttpHeaders.sensitiveAllowed(
                "http://cdn.example/a", "https://cdn.example/b",
            ),
        )
        assertFalse(
            HttpHeaders.sensitiveAllowed(
                "https://cdn.example/a", "http://cdn.example/b",
            ),
        )
        assertFalse(
            HttpHeaders.sensitiveAllowed(
                "https://cdn.example/a", "https://other.example/b",
            ),
        )
        assertFalse(HttpHeaders.sensitiveAllowed(null, "https://cdn.example/b"))
        assertTrue(
            HttpHeaders.sensitiveAllowed(
                "https://cdn.example/a", "http://other.example/b",
                registeredExact = true,
            ),
        )
    }

    @Test
    fun resolverHlsCrossHostStripsSecretsKeepsIdentity() {
        val resolved = MediaHeaderResolver.resolve(
            uri = "https://segments.other.example/seg.ts",
            activePlayUrl = "https://cdn.example/master.m3u8",
            activeProtocol = "hls",
            activeHeaders = identity,
            registry = UrlHeaderRegistry(),
        )
        // Correction adds Sec-Fetch shape; identity entries and
        // secret stripping are the security contract.
        assertTrue(resolved.entries.containsAll(identityOnly.entries))
        assertNull(resolved["Cookie"]); assertNull(resolved["Authorization"])
        // Same-host segment keeps everything.
        assertTrue(
            MediaHeaderResolver.resolve(
                uri = "https://cdn.example/seg.ts",
                activePlayUrl = "https://cdn.example/master.m3u8",
                activeProtocol = "hls",
                activeHeaders = identity,
                registry = UrlHeaderRegistry(),
            ).entries.containsAll(identity.entries),
        )
        // Same-host downgrade strips the secret only.
        val downgraded =
            MediaHeaderResolver.resolve(
                uri = "http://cdn.example/seg.ts",
                activePlayUrl = "https://cdn.example/master.m3u8",
                activeProtocol = "hls",
                activeHeaders = identity,
                registry = UrlHeaderRegistry(),
            )
        assertTrue(downgraded.entries.containsAll(identityOnly.entries))
        assertNull(downgraded["Cookie"]); assertNull(downgraded["Authorization"])
    }

    @Test
    fun registryScoredDowngradeStripsExactRegistrationKeeps() {
        val registry = UrlHeaderRegistry()
        registry.register("https://cdn.example/hls/title/master.m3u8", identity)
        // Scored same-host leg over https keeps the secret.
        assertEquals(
            identity,
            registry.resolve("https://cdn.example/hls/title/seg.ts"),
        )
        // The same scored leg downgraded to http strips it.
        assertEquals(
            identityOnly,
            registry.resolve("http://cdn.example/hls/title/seg.ts"),
        )
        // An exact http registration is the proven leg: keeps.
        val exact = UrlHeaderRegistry()
        exact.register("http://cdn.example/watch/abc", identity)
        assertEquals(identity, exact.resolve("http://cdn.example/watch/abc"))
        assertTrue(exact.isExactRegistered("http://cdn.example/watch/abc"))
        assertFalse(exact.isExactRegistered("http://cdn.example/watch/other"))
    }

    @Test
    fun redirectStripsOriginPairsKeepsTargetJarPairs() {
        val headers = mapOf(
            "Referer" to "https://bridge.example/",
            "Cookie" to "sess=origin; target=jar",
            "Authorization" to "Bearer example",
        )
        val gated = HttpHeaders.forRedirect(
            headers,
            fromUrl = "https://cdn.example/master.m3u8",
            toUrl = "https://other.example/seg.ts",
            originCookiePairs = setOf("sess=origin"),
        )
        assertEquals(
            mapOf(
                "Referer" to "https://bridge.example/",
                "Cookie" to "target=jar",
            ),
            gated,
        )
        // Downgrade strips too; exact registration keeps all.
        assertEquals(
            mapOf("Referer" to "https://bridge.example/"),
            HttpHeaders.forRedirect(
                headers - "Cookie" + ("Cookie" to "sess=origin"),
                fromUrl = "https://cdn.example/a",
                toUrl = "http://cdn.example/b",
                originCookiePairs = setOf("sess=origin"),
            ),
        )
        assertEquals(
            headers,
            HttpHeaders.forRedirect(
                headers,
                fromUrl = "https://cdn.example/a",
                toUrl = "https://other.example/b",
                originCookiePairs = setOf("sess=origin"),
                registeredExact = true,
            ),
        )
    }

    @Test
    fun downloadAndCacheClientsCarryRedirectGuard() {
        // Every bulk-byte door, not only the player: a redirect
        // hop inside download/cache fetches strips the same
        // origin secrets. Keep/ahead/range ride the cache
        // client; single/segmented/HLS-file ride download.
        assertTrue(
            downloadOkHttpClient().networkInterceptors
                .any { it is SensitiveRedirectGuard },
        )
        assertTrue(
            CacheModule.provideCacheOkHttpClient().networkInterceptors
                .any { it is SensitiveRedirectGuard },
        )
        assertTrue(
            MegaDecryptProxy.defaultOkHttpClient().networkInterceptors
                .any { it is SensitiveRedirectGuard },
        )
    }

    @OptIn(UnstableApi::class)
    private class RecordingDataSource : HttpDataSource {
        val properties = LinkedHashMap<String, String>()
        var lastUri: String? = null
        override fun open(dataSpec: DataSpec): Long {
            lastUri = dataSpec.uri.toString()
            return 0L
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            C.RESULT_END_OF_INPUT
        override fun close() = Unit
        override fun getUri(): Uri? = lastUri?.let { Uri.parse(it) }
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun setRequestProperty(name: String, value: String) {
            properties[name] = value
        }
        override fun clearRequestProperty(name: String) {
            properties.remove(name)
        }
        override fun clearAllRequestProperties() {
            properties.clear()
        }
        override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()
        override fun getResponseCode(): Int = 200
    }

    @OptIn(UnstableApi::class)
    @Test
    fun stickyHeadersStripSecretsCrossHostAndDowngrade() {
        val delegate = RecordingDataSource()
        var first = true
        val source = HeaderAwareHttpDataSource(
            delegate = delegate,
            resolver = {
                if (first) {
                    first = false
                    identity
                } else {
                    emptyMap()
                }
            },
            cookieSession = CookieSessionStore(nowMillis = { 1_000L }),
        )
        source.open(DataSpec(Uri.parse("https://cdn.example/master.m3u8")))
        assertEquals("sess=example", delegate.properties["Cookie"])
        // Sticky onto a cross-host segment: identity only.
        source.open(DataSpec(Uri.parse("https://other.example/seg.ts")))
        assertEquals("https://bridge.example/", delegate.properties["Referer"])
        assertNull(delegate.properties["Cookie"])
        assertNull(delegate.properties["Authorization"])
        // Sticky onto a downgraded same-host leg: identity only.
        source.open(DataSpec(Uri.parse("http://cdn.example/seg.ts")))
        assertNull(delegate.properties["Cookie"])
        // Back on the origin host over https the secret rides.
        source.open(DataSpec(Uri.parse("https://cdn.example/seg.ts")))
        assertEquals("sess=example", delegate.properties["Cookie"])
    }
}
