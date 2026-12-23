package com.raddstream.app.http

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Per-URL header registry for the Media3 download path (HLS keeps): the
 * manifest URL a keep was enqueued from maps to the headers its link was
 * served with. Bounded (oldest entry goes first past [MAX_ENTRIES]) and
 * in-memory only — a restart forgets it, and a keep then fetches exactly
 * as it did before this change (no headers), never worse.
 *
 * The player does NOT use this registry: it plays one rendition at a time,
 * so its factory resolves the *current* rendition's headers for every
 * request instead (see `PlaybackService`). The registry exists because the
 * keep manager downloads up to two keeps in parallel, each with its own
 * headers, and a factory-wide "current headers" would race between them.
 */
class UrlHeaderRegistry(private val maxEntries: Int = MAX_ENTRIES) {

    private val entries: MutableMap<String, Map<String, String>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, Map<String, String>>(16, 0.75f, false) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, Map<String, String>>?,
                ): Boolean = size > maxEntries
            },
        )

    fun register(url: String, headers: Map<String, String>) {
        val clean = HttpHeaders.sanitize(headers)
        // G1: a per-link header never rides a loopback address — the
        // decrypting proxy's URL is this device, not a hoster, and the
        // headers were served for the upstream copy, not for it.
        if (url.isBlank() || clean.isEmpty() || HttpHeaders.isLoopbackUrl(url)) return
        entries[url] = clean
    }

    fun resolve(url: String): Map<String, String> {
        entries[url]?.let { return it }
        // Segment/variant URLs share the manifest's directory
        // (.urlset): match same scheme+host+port and the manifest
        // directory (or a sub-directory of it) so a fresh
        // DataSource after process restart still sends Referer.
        // Team C 24 Dec cache poisoning: the old first-entry
        // same-directory match handed copy A's Referer to copy B
        // in a shared CDN directory (/videos/), and ignored the
        // port. Now the LONGEST matching directory wins, and an
        // ambiguous tie (two copies, different headers, same
        // directory) resolves to nothing — no headers beats the
        // wrong copy's identity.
        val target = runCatching { java.net.URI(url) }.getOrNull() ?: return emptyMap()
        val dir = target.path?.substringBeforeLast('/', "") ?: return emptyMap()
        if (dir.isEmpty()) return emptyMap()
        synchronized(entries) {
            var bestDirLen = -1
            var best: Map<String, String>? = null
            var ambiguous = false
            for ((key, headers) in entries) {
                val k = runCatching { java.net.URI(key) }.getOrNull() ?: continue
                if (k.scheme != target.scheme || k.host != target.host ||
                    k.port != target.port
                ) continue
                val kDir = k.path?.substringBeforeLast('/', "") ?: continue
                if (kDir.isEmpty()) continue
                if (dir != kDir && !dir.startsWith("$kDir/")) continue
                when {
                    kDir.length > bestDirLen -> {
                        bestDirLen = kDir.length; best = headers; ambiguous = false
                    }
                    kDir.length == bestDirLen && headers != best -> ambiguous = true
                }
            }
            return if (ambiguous) emptyMap() else best ?: emptyMap()
        }
    }

    fun remove(url: String) {
        entries.remove(url)
    }

    fun clear() {
        entries.clear()
    }

    companion object {
        const val MAX_ENTRIES = 128

        /** The process-wide registry, shared by the keep manager's HTTP factory. */
        val shared: UrlHeaderRegistry = UrlHeaderRegistry()
    }
}

/**
 * The Media3 half of G1: an [HttpDataSource.Factory] that wraps the app's
 * normal factory and applies per-item headers on every request.
 *
 * [resolver] answers the headers for a request URI. Two shapes exist:
 * - the player passes "the current rendition's headers, for any URI"
 *   (one rendition plays at a time, so factory-wide *is* per-item there,
 *   and it is what carries the headers onto HLS segments — a segment's
 *   URI is an upstream address the registry could never have named);
 * - the keep manager passes the [UrlHeaderRegistry] lookup (one manifest
 *   URL → its headers), because keeps run in parallel.
 *
 * Behaviour, on every [open]:
 * 1. Resolve headers for the request URI; sanitise them.
 * 2. When the URI resolves to nothing but this DataSource instance
 *    already served a registered URI, re-apply those headers — this is
 *    what carries them onto HLS segments, which a `SegmentDownloader`
 *    (keeps) fetches through the same instance that fetched the manifest.
 *    An instance never carries headers across items: Media3 creates a
 *    fresh DataSource per media source / download, and the first open of
 *    a new instance is always its own manifest.
 * 3. When no explicit `Cookie` is present, inject the cookie session's
 *    cookies for the request host (a stream's own `Cookie` always wins).
 * 4. After the open, harvest any `Set-Cookie` the response carried into
 *    the session — a playlist that sets a session cookie is exactly how
 *    its later segments stay authorised. Harvesting never fails the open.
 */
@OptIn(UnstableApi::class)
class HeaderAwareHttpDataSourceFactory(
    private val delegate: HttpDataSource.Factory,
    private val resolver: (Uri) -> Map<String, String>,
    private val cookieSession: CookieSessionStore = CookieSessionStore.shared,
) : HttpDataSource.Factory {

    override fun createDataSource(): HttpDataSource =
        HeaderAwareHttpDataSource(delegate.createDataSource(), resolver, cookieSession)

    override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): HttpDataSource.Factory {
        delegate.setDefaultRequestProperties(defaultRequestProperties)
        return this
    }
}

@OptIn(UnstableApi::class)
class HeaderAwareHttpDataSource(
    private val delegate: HttpDataSource,
    private val resolver: (Uri) -> Map<String, String>,
    private val cookieSession: CookieSessionStore = CookieSessionStore.shared,
) : HttpDataSource by delegate {

    /** Headers the last registered open on this instance resolved to (sticky for segments). */
    private var stickyHeaders: Map<String, String>? = null

    /** Request-property names this wrapper set last time (cleared before the next open). */
    private var lastSetNames: Set<String> = emptySet()

    private fun isItemBoundaryUri(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return listOf(
            ".m3u8", ".mpd", ".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi",
        ).any { path.endsWith(it) } ||
            (path.endsWith(".txt") && (
                path.contains("master") || path.contains("playlist") ||
                    path.substringAfterLast('/').startsWith("index-")
                ))
    }

    override fun open(dataSpec: DataSpec): Long {
        // G1: a loopback address is this device (the decrypting proxy),
        // never a hoster — no per-link header and no session cookie rides
        // it, even when this instance previously served a registered URI.
        val isLoopback = HttpHeaders.isLoopbackUrl(dataSpec.uri.toString())
        val resolved = if (isLoopback) emptyMap() else HttpHeaders.sanitize(resolver(dataSpec.uri))
        // Team C 24 Dec: a manifest/progressive-file open is a new
        // item boundary. If it resolves to no headers, the previous
        // item's sticky headers must not ride it (copy A's Referer
        // on copy B). Segments (.ts/.m4s/...) keep sticky — that is
        // what carries identity onto HLS legs.
        if (resolved.isEmpty() && isItemBoundaryUri(dataSpec.uri.toString())) {
            stickyHeaders = null
        }
        val effective = when {
            isLoopback -> emptyMap()
            resolved.isNotEmpty() -> resolved.also { stickyHeaders = it }
            stickyHeaders != null -> stickyHeaders!!
            else -> emptyMap()
        }
        for (name in lastSetNames) {
            runCatching { delegate.clearRequestProperty(name) }
        }
        val toApply = effective.toMutableMap()
        if (!HttpHeaders.hasCookie(toApply)) {
            cookieSession.cookiesFor(dataSpec.uri.toString())?.let { toApply["Cookie"] = it }
        }
        val applied = mutableSetOf<String>()
        for ((name, value) in toApply) {
            runCatching { delegate.setRequestProperty(name, value) }
            applied += name
        }
        lastSetNames = applied
        val length = delegate.open(dataSpec)
        runCatching {
            // Revyl 3407 (11 Dec 2026): HttpURLConnection stores the
            // status line under a NULL header key, so `it.key.equals`
            // threw NPE here — swallowed by this runCatching, but it
            // silently dropped the session cookie. Compare from the
            // literal (null safe), same as RenditionFailover's
            // hasRetryAfterHeader.
            val setCookie = delegate.responseHeaders.entries
                .firstOrNull { "set-cookie".equals(it.key, ignoreCase = true) }?.value
                .orEmpty()
            if (setCookie.isNotEmpty()) {
                cookieSession.storeFromSetCookie(dataSpec.uri.toString(), setCookie)
            }
        }
        return length
    }
}
