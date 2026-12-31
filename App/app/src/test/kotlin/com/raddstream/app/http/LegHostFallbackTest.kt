package com.raddstream.app.http

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Leg-host fallback (31 Dec 2026, insertunit lane): a master
 * naming variant/audio legs on DNS-dead alias subdomains, while
 * the same path+query answers on the master host. Synthetic
 * hosts only — no real URLs.
 */
@OptIn(UnstableApi::class)
class LegHostFallbackTest {

    private val master = "https://h1.cdn.example/p/master.m3u8?tok=a%2Fb"
    private val deadVariant = "https://dead1.cdn.example/p/v720.m3u8?tok=a%2Fb"

    @Test
    fun `fallback swaps only the host, path and query byte-identical`() {
        assertEquals(
            "https://h1.cdn.example/p/v720.m3u8?tok=a%2Fb",
            LegHostFallback.fallbackUrl(master, deadVariant),
        )
        assertEquals(
            "https://h1.cdn.example/p/audio.m3u8",
            LegHostFallback.fallbackUrl(master, "https://x-a.cdn.example/p/audio.m3u8"),
        )
    }

    @Test
    fun `fallback never crosses registrable domain, scheme, or host kind`() {
        // Different registrable domain.
        assertNull(
            LegHostFallback.fallbackUrl(master, "https://dead1.other.example/p/v720.m3u8"),
        )
        // Two owners under one two-label suffix are different domains.
        assertNull(
            LegHostFallback.fallbackUrl(
                "https://h1.owner-a.co.uk/p/master.m3u8",
                "https://dead1.owner-b.co.uk/p/v720.m3u8",
            ),
        )
        assertEquals(
            "https://h1.owner-a.co.uk/p/v720.m3u8",
            LegHostFallback.fallbackUrl(
                "https://h1.owner-a.co.uk/p/master.m3u8",
                "https://dead1.owner-a.co.uk/p/v720.m3u8",
            ),
        )
        // https only, both sides.
        assertNull(
            LegHostFallback.fallbackUrl(master, "http://dead1.cdn.example/p/v720.m3u8"),
        )
        assertNull(
            LegHostFallback.fallbackUrl(
                "http://h1.cdn.example/p/master.m3u8", deadVariant,
            ),
        )
        // Same host already: nothing to swap.
        assertNull(
            LegHostFallback.fallbackUrl(master, "https://h1.cdn.example/p/v720.m3u8"),
        )
        // IPs and loopback never take part.
        assertNull(
            LegHostFallback.fallbackUrl(master, "https://127.0.0.1/p/v720.m3u8"),
        )
        assertNull(
            LegHostFallback.fallbackUrl(
                "https://203.0.113.7/p/master.m3u8", deadVariant,
            ),
        )
    }

    @Test
    fun `registry retries a dead leg onto the known-live playlist host`() {
        val registry = LegHostRegistry()
        // Nothing known live yet: no fallback, original failure stands.
        assertNull(registry.fallbackFor(deadVariant))
        registry.noteLivePlaylist(master, force = true)
        assertEquals(
            "https://h1.cdn.example/p/v720.m3u8?tok=a%2Fb",
            registry.fallbackFor(deadVariant),
        )
        // A variant playlist answering on an alias host must not
        // evict the master seat.
        registry.noteLivePlaylist("https://alias.cdn.example/p/v720.m3u8")
        assertEquals(
            "https://h1.cdn.example/p/audio.m3u8",
            registry.fallbackFor("https://x-a.cdn.example/p/audio.m3u8"),
        )
        // Cross-domain legs never resolve through the registry.
        assertNull(registry.fallbackFor("https://dead1.other.example/p/v720.m3u8"))
    }

    /** A delegate whose dead hosts throw DNS failure like OkHttp does. */
    private class DnsDeadDataSource(
        private val deadHosts: Set<String>,
    ) : HttpDataSource {
        val properties = LinkedHashMap<String, String>()
        val openedUris = ArrayList<String>()
        var lastProperties: Map<String, String> = emptyMap()

        override fun open(dataSpec: DataSpec): Long {
            openedUris += dataSpec.uri.toString()
            lastProperties = LinkedHashMap(properties)
            val host = dataSpec.uri.host.orEmpty()
            if (host in deadHosts) {
                throw HttpDataSource.HttpDataSourceException(
                    UnknownHostException(host),
                    dataSpec,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN,
                )
            }
            return 123L
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            C.RESULT_END_OF_INPUT

        override fun close() = Unit

        override fun getUri(): Uri? = openedUris.lastOrNull()?.let { Uri.parse(it) }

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

    private fun sourceWith(
        delegate: DnsDeadDataSource,
        registry: LegHostRegistry,
    ): HeaderAwareHttpDataSource = HeaderAwareHttpDataSource(
        delegate = delegate,
        resolver = {
            mapOf(
                "Referer" to "https://bridge.example/",
                "Cookie" to "sess=secret",
            )
        },
        cookieSession = CookieSessionStore(nowMillis = { 1_000L }),
        legHosts = registry,
    )

    @Test
    fun `open retries a DNS-dead leg once on the master host, identity only`() {
        val registry = LegHostRegistry()
        registry.noteLivePlaylist(master, force = true)
        val delegate = DnsDeadDataSource(deadHosts = setOf("dead1.cdn.example"))
        val source = sourceWith(delegate, registry)

        val length = source.open(DataSpec(Uri.parse(deadVariant)))

        assertEquals(123L, length)
        assertEquals(
            listOf(deadVariant, "https://h1.cdn.example/p/v720.m3u8?tok=a%2Fb"),
            delegate.openedUris,
        )
        // Identity rides the swap; the secret strips (Batch E).
        assertEquals("https://bridge.example/", delegate.lastProperties["Referer"])
        assertNull(delegate.lastProperties["Cookie"])

        // The proven swap now applies straight away: a segment
        // still resolving against the dead leg host opens on the
        // master host with no failed DNS lookup first.
        delegate.openedUris.clear()
        source.open(DataSpec(Uri.parse("https://dead1.cdn.example/p/seg0.ts")))
        assertEquals(
            listOf("https://h1.cdn.example/p/seg0.ts"),
            delegate.openedUris,
        )
    }

    @Test
    fun `open never retries cross-domain or when both hosts are dead`() {
        val registry = LegHostRegistry()
        registry.noteLivePlaylist(master, force = true)

        val crossDelegate = DnsDeadDataSource(deadHosts = setOf("dead1.other.example"))
        try {
            sourceWith(crossDelegate, registry)
                .open(DataSpec(Uri.parse("https://dead1.other.example/p/v720.m3u8")))
            fail("cross-domain leg must not be rewritten")
        } catch (e: HttpDataSource.HttpDataSourceException) {
            assertTrue(e.cause is UnknownHostException)
        }
        assertEquals(1, crossDelegate.openedUris.size)

        val bothDead = DnsDeadDataSource(
            deadHosts = setOf("dead1.cdn.example", "h1.cdn.example"),
        )
        try {
            sourceWith(bothDead, registry).open(DataSpec(Uri.parse(deadVariant)))
            fail("both hosts dead must surface the original failure")
        } catch (e: HttpDataSource.HttpDataSourceException) {
            assertTrue(e.cause is UnknownHostException)
            assertEquals(1, e.suppressed.size)
        }
        // Exactly one retry, no loop.
        assertEquals(2, bothDead.openedUris.size)
    }
}
