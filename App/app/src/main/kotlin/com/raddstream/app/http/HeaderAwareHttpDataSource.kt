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

    // Identity binding: headers bound to one download or keep id.
    // A URL alone is not identity: two copies, two downloads, or a
    // play session and a download can register the same address
    // with different Referer or Cookie values, and the last writer
    // must never silently become the other download's identity.
    private data class BoundHeaders(val url: String, val headers: Map<String, String>)

    private val byDownloadId: MutableMap<String, BoundHeaders> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, BoundHeaders>(16, 0.75f, false) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, BoundHeaders>?,
                ): Boolean = size > maxEntries
            },
        )

    // Bind headers to one download id and its current URL. A
    // re-mint rebinds the same id to the fresh URL; the stale URL
    // entry for this id is replaced, never accumulated.
    fun registerForDownload(downloadId: String, url: String, headers: Map<String, String>) {
        // Removal markers are identity too: dropping them here
        // let correction re-invent a backend-removed header.
        val clean = HttpHeaders.withRemovals(headers)
        if (downloadId.isBlank() || url.isBlank() || clean.isEmpty() ||
            HttpHeaders.isLoopbackUrl(url)
        ) return
        byDownloadId[downloadId] = BoundHeaders(url, clean)
        register(url, clean)
    }

    // Headers for one download id only. Exact bound URL wins; a
    // same-host leg of that bound URL (variant playlist, segment
    // directory) resolves through the scored path restricted to
    // this id's own binding, so another download's headers can
    // never be guessed onto this one. Blank id or no binding
    // answers empty, never the shared URL entry.
    fun resolveForDownload(downloadId: String, url: String): Map<String, String> {
        if (downloadId.isBlank() || HttpHeaders.isLoopbackUrl(url)) return emptyMap()
        val bound = byDownloadId[downloadId] ?: return emptyMap()
        if (bound.url == url) return bound.headers
        val single = UrlHeaderRegistry(maxEntries = 1)
        single.entries[bound.url] = bound.headers
        return single.resolve(url)
    }

    fun removeDownload(downloadId: String) {
        if (downloadId.isNotBlank()) byDownloadId.remove(downloadId)
    }

    private val entries: MutableMap<String, Map<String, String>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, Map<String, String>>(16, 0.75f, false) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, Map<String, String>>?,
                ): Boolean = size > maxEntries
            },
        )

    fun register(url: String, headers: Map<String, String>) {
        val clean = HttpHeaders.withRemovals(headers)
        // G1: a per-link header never rides a loopback address — the
        // decrypting proxy's URL is this device, not a hoster, and the
        // headers were served for the upstream copy, not for it.
        if (url.isBlank() || clean.isEmpty() || HttpHeaders.isLoopbackUrl(url)) return
        entries[url] = clean
    }

    // Batch E: an exact registration is the proof that lets a
    // secret ride a cross-host or downgraded leg. A scored
    // same-host guess is not that proof.
    fun isExactRegistered(url: String): Boolean {
        if (entries.containsKey(url)) return true
        return synchronized(byDownloadId) {
            byDownloadId.values.any { it.url == url }
        }
    }

    fun resolve(url: String): Map<String, String> {
        // Two download ids bound to this exact URL with different
        // headers: the URL entry is whichever registered last and
        // guessing would lend one copy's identity to another.
        // Refuse; the id-bound resolver is the honest source.
        val boundForUrl = synchronized(byDownloadId) {
            byDownloadId.values.filter { it.url == url }.map { it.headers }.distinct()
        }
        if (boundForUrl.size > 1) return emptyMap()
        entries[url]?.let { return it }
        // Header lane + Team C (24 Dec 2026): a manifest's legs rarely
        // share its exact directory — variant/audio/subtitle playlists
        // sit in sub-directories, segments beside them, scheme upgrades
        // http->https. Score same-host, same-port entries by shared
        // directory prefix (exact directory wins biggest, then a
        // prefix relation, then longest shared prefix of at least two
        // segments for sibling legs). A tie is two copies claiming one
        // leg: refuse to guess — the player's active rendition / the
        // keep's sticky headers are the honest source then, never a
        // random copy's Referer. Cross-host is never guessed here.
        // Port is part of identity (Team C cache poisoning), except
        // the scheme-default pair on an http->https upgrade.
        val target = runCatching { java.net.URI(url) }.getOrNull() ?: return emptyMap()
        val targetHost = target.host?.lowercase()?.removeSuffix(".") ?: return emptyMap()
        val targetDir = dirSegments(target.path)
        var best: Map<String, String>? = null
        var bestScore = -1
        var bestDowngrade = false
        var tied = false
        synchronized(entries) {
            for ((key, headers) in entries) {
                val k = runCatching { java.net.URI(key) }.getOrNull() ?: continue
                if (k.host?.lowercase()?.removeSuffix(".") != targetHost) continue
                if (!samePort(k, target)) continue
                val keyDir = dirSegments(k.path)
                val common = commonPrefix(keyDir, targetDir)
                val prefixRelation = common == minOf(keyDir.size, targetDir.size)
                val score = when {
                    keyDir == targetDir -> 1_000 + keyDir.size
                    prefixRelation && common >= 1 -> 500 + common
                    common >= 2 -> common
                    else -> continue
                }
                when {
                    score > bestScore -> {
                        best = headers
                        bestScore = score
                        tied = false
                        // Batch E: the scored leg is same-host, so
                        // only a downgrade can leak a secret here.
                        bestDowngrade =
                            k.scheme?.lowercase() == "https" &&
                                target.scheme?.lowercase() == "http"
                    }
                    score == bestScore && best != headers -> tied = true
                }
            }
        }
        if (tied) return emptyMap()
        val winner = best.orEmpty()
        // An exact registration returned above keeps its secrets
        // even on http; a scored https registration answering an
        // http leg keeps identity only.
        return if (bestDowngrade) HttpHeaders.stripSensitive(winner) else winner
    }

    private fun samePort(a: java.net.URI, b: java.net.URI): Boolean {
        fun effective(uri: java.net.URI): Int = when {
            uri.port > 0 -> uri.port
            uri.scheme?.lowercase() == "https" -> 443
            else -> 80
        }
        val pa = effective(a)
        val pb = effective(b)
        if (pa == pb) return true
        // Scheme upgrade/downgrade on default ports is the same origin
        // family a redirector produces; a named port never matches.
        return a.port <= 0 && b.port <= 0 && setOf(pa, pb) == setOf(80, 443)
    }

    private fun dirSegments(path: String?): List<String> =
        path.orEmpty().substringBeforeLast('/', "")
            .split('/').filter { it.isNotEmpty() }

    private fun commonPrefix(a: List<String>, b: List<String>): Int {
        var n = 0
        while (n < a.size && n < b.size && a[n] == b[n]) n++
        return n
    }

    fun remove(url: String) {
        entries.remove(url)
    }

    fun clear() {
        entries.clear()
        byDownloadId.clear()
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
 * 3. Session cookies ride OkHttp's CookieJar (per redirect hop, right
 *    domain), never a baked header here — see [SessionCookieJar].
 * 4. After the open, harvest any `Set-Cookie` the response carried into
 *    the session — a playlist that sets a session cookie is exactly how
 *    its later segments stay authorised. Harvesting never fails the open.
 */
@OptIn(UnstableApi::class)
class HeaderAwareHttpDataSourceFactory(
    private val delegate: HttpDataSource.Factory,
    private val resolver: (Uri) -> Map<String, String>,
    private val cookieSession: CookieSessionStore = CookieSessionStore.shared,
    private val legHosts: LegHostRegistry = LegHostRegistry.shared,
) : HttpDataSource.Factory {

    override fun createDataSource(): HttpDataSource =
        HeaderAwareHttpDataSource(delegate.createDataSource(), resolver, cookieSession, legHosts)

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
    private val legHosts: LegHostRegistry = LegHostRegistry.shared,
) : HttpDataSource by delegate {

    /** Headers the last registered open on this instance resolved to (sticky for segments). */
    private var stickyHeaders: Map<String, String>? = null

    // Batch E: the URI those sticky headers were resolved for.
    // Sticky reuse on another host, or after an https-to-http
    // downgrade, keeps identity and strips Cookie/Authorization;
    // the resolver already gated the first open, and this stops
    // the sticky path from un-gating the next one.
    private var stickyOriginUrl: String? = null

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
        // Removal markers are identity: sanitize() here dropped
        // them, sticky reuse then let the jar/Brand default
        // refill a backend-removed Cookie/User-Agent on every
        // segment leg. Keep markers in resolved/sticky; only
        // the wire application below sanitises.
        val resolved = if (isLoopback) emptyMap()
            else HttpHeaders.withRemovals(resolver(dataSpec.uri))
        // Team C 24 Dec: a manifest/progressive-file open is a new
        // item boundary. If it resolves to no headers, the previous
        // item's sticky headers must not ride it (copy A's Referer
        // on copy B). Segments (.ts/.m4s/...) keep sticky — that is
        // what carries identity onto HLS legs.
        if (resolved.isEmpty() && isItemBoundaryUri(dataSpec.uri.toString())) {
            stickyHeaders = null
            stickyOriginUrl = null
        }
        val effective = when {
            isLoopback -> emptyMap()
            resolved.isNotEmpty() -> resolved.also {
                stickyHeaders = it
                stickyOriginUrl = dataSpec.uri.toString()
            }
            stickyHeaders != null -> HttpHeaders.forTarget(
                stickyHeaders!!,
                stickyOriginUrl,
                dataSpec.uri.toString(),
            )
            else -> emptyMap()
        }
        // Header lane (24 Dec 2026): NO manual session-Cookie header.
        // A baked Cookie header suppresses OkHttp's CookieJar for the
        // whole redirect chain and rides cross-host to the wrong
        // domain; the jar (MediaHttpDataSource) adds the right cookies
        // per hop, including the redirect target host, and harvests
        // Set-Cookie from intermediate 302s. An explicit per-link
        // Cookie in [effective] still rides as served.
        fun applyHeaders(headers: Map<String, String>) {
            for (name in lastSetNames) {
                runCatching { delegate.clearRequestProperty(name) }
            }
            val applied = mutableSetOf<String>()
            // Wire shape: sanitised headers, an empty User-Agent
            // when removed (stops Bridge/OkHttpDataSource default
            // refill; the guard strips it), plus the internal
            // markers the guard consumes to restore an explicit
            // Cookie over the jar / suppress a removed Cookie.
            val wire = LinkedHashMap(HttpHeaders.sanitize(headers))
            if ("user-agent" in HttpHeaders.removedNames(headers)) {
                wire["User-Agent"] = ""
            }
            wire.putAll(wireMarkerHeaders(headers))
            for ((name, value) in wire) {
                runCatching { delegate.setRequestProperty(name, value) }
                applied += name
            }
            lastSetNames = applied
        }
        // Leg-host fallback (31 Dec 2026): a master can name
        // variant/audio/subtitle legs on alias subdomains that do
        // not resolve, while the same path+query answers on the
        // master host. One retry with the host swapped, same
        // registrable domain and https only (LegHostFallback);
        // identity headers ride, secrets strip per the Batch E
        // cross-host rule and the jar adds the swapped-to host's
        // own cookies. Player and keep downloads share this
        // factory, so both doors heal identically. A host already
        // proven dead swaps straight away (segments of a rewritten
        // variant still resolve against the dead leg host); if
        // that swap fails DNS/connect, the original host gets its
        // one retry and the swap is forgotten when it answers.
        val originalUrl = dataSpec.uri.toString()
        fun specFor(url: String): DataSpec =
            dataSpec.buildUpon().setUri(Uri.parse(url)).build()
        fun swappedHeaders(swapUrl: String): Map<String, String> =
            HttpHeaders.forTarget(effective, originalUrl, swapUrl)
        var openedUrl = originalUrl
        val knownSwap = if (isLoopback) null else legHosts.knownSwapFor(originalUrl)
        val length: Long
        if (knownSwap != null) {
            applyHeaders(swappedHeaders(knownSwap))
            length = try {
                delegate.open(specFor(knownSwap)).also { openedUrl = knownSwap }
            } catch (e: Exception) {
                if (!LegHostFallback.isDnsOrConnectFailure(e)) throw e
                runCatching { delegate.close() }
                applyHeaders(effective)
                delegate.open(dataSpec).also {
                    legHosts.forgetSwap(originalUrl)
                }
            }
        } else {
            applyHeaders(effective)
            length = try {
                delegate.open(dataSpec)
            } catch (e: Exception) {
                val fallback = if (!isLoopback &&
                    LegHostFallback.isDnsOrConnectFailure(e)
                ) {
                    legHosts.fallbackFor(originalUrl)
                } else {
                    null
                }
                if (fallback == null) throw e
                runCatching { delegate.close() }
                applyHeaders(swappedHeaders(fallback))
                try {
                    delegate.open(specFor(fallback))
                } catch (retryError: Exception) {
                    // Both hosts unreachable: the original leg
                    // failure is the honest verdict.
                    e.addSuppressed(retryError)
                    throw e
                }.also {
                    legHosts.noteSwap(originalUrl, fallback)
                    openedUrl = fallback
                }
            }
        }
        // A playlist that answered names a live host for its
        // registrable domain: the seat dead legs retry onto.
        // FINAL url after redirects, not the manifest address
        // that started the chain.
        val finalUrl = runCatching { delegate.uri?.toString() }.getOrNull()
            ?: openedUrl
        if (!isLoopback) runCatching { legHosts.noteLivePlaylist(finalUrl) }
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
                cookieSession.storeFromSetCookie(finalUrl, setCookie)
            }
        }
        return length
    }
}
