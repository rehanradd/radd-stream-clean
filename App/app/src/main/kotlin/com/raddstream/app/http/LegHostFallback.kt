package com.raddstream.app.http

import java.net.ConnectException
import java.net.UnknownHostException
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Generic HLS leg-host fallback (31 Dec 2026, insertunit lane).
 *
 * Some masters list variant/audio/subtitle legs on alias subdomains
 * that do not resolve in DNS, while the exact same path+query is
 * served by the master playlist's own host (proven 3/3 enabled
 * insertunit recipes: leg hosts DNS-dead, same leg on the master
 * host 200, first segment Range 206). The recipe steps can only
 * extract the master URL — they cannot rewrite manifest-body legs —
 * so the rewrite belongs here, shared by the deep probe, the player
 * and the HLS keep downloader (the last two already share
 * [HeaderAwareHttpDataSourceFactory]).
 *
 * Rules, deliberately narrow:
 * - https only, on both the anchor (master) and the leg;
 * - same registrable domain only — a leg is never rewritten onto a
 *   different registrable domain, an IP, or loopback;
 * - one retry per open/probe leg, path+query byte-identical
 *   (raw path/query are carried verbatim, never re-encoded);
 * - identity headers (User-Agent/Referer/Origin) ride the swap,
 *   secrets (Cookie/Authorization) follow the existing Batch E
 *   cross-host rule and strip — the cookie jar still adds whatever
 *   cookies are scoped to the swapped-to host itself.
 */
object LegHostFallback {

    /**
     * Two-label public suffixes where the registrable domain is
     * three labels (example.co.uk, not co.uk). Without this, legs
     * of two different owners under one such suffix would look
     * same-domain and a swap could cross owners. The list is the
     * common ccTLD second levels plus shared-hosting suffixes;
     * anything unlisted falls back to last-two-labels, and the
     * swap still needs a DNS/connect failure first, so a miss
     * here can only ever retry a dead leg, never rewrite a live
     * one proactively (see [LegHostRegistry.knownSwapFor]).
     */
    private val TWO_LABEL_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk",
        "com.au", "net.au", "org.au", "edu.au",
        "co.nz", "org.nz", "net.nz",
        "com.br", "com.cn", "net.cn", "org.cn", "com.tw", "com.hk",
        "co.jp", "co.kr", "or.kr",
        "co.in", "com.in", "net.in", "org.in", "firm.in", "ind.in",
        "com.pk", "org.pk", "net.pk", "gov.pk",
        "com.sg", "com.my", "com.ph", "com.vn", "com.mm", "com.kh",
        "com.bd", "com.np", "com.lk", "com.af",
        "com.mx", "com.ar", "com.co", "com.pe", "com.ve", "com.cl",
        "co.za", "com.ng", "com.eg", "com.sa", "com.ae", "com.qa",
        "com.kw", "com.tr", "com.ua", "com.pl", "com.ru",
        "github.io", "gitlab.io", "herokuapp.com", "appspot.com",
        "s3.amazonaws.com", "cloudfront.net",
    )

    /**
     * The registrable domain of [host] (interkh.com for
     * x-a.interkh.com, example.co.uk for cdn.example.co.uk), or
     * null when the host is an IP, loopback, a bare label, or
     * malformed — those never take part in a swap.
     */
    fun registrableDomain(host: String?): String? {
        val clean = host?.trim()?.lowercase()?.removeSuffix(".") ?: return null
        if (clean.isEmpty() || clean.contains(':')) return null
        if (clean == "localhost" || clean.endsWith(".localhost")) return null
        val labels = clean.split('.')
        if (labels.size < 2) return null
        if (labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    !label.all { it.isLetterOrDigit() || it == '-' } ||
                    label.startsWith("-") || label.endsWith("-")
            }
        ) return null
        // An IPv4 literal (or a numeric TLD) is not a domain.
        if (labels.all { it.all { c -> c.isDigit() } }) return null
        if (labels.last().all { it.isDigit() }) return null
        val lastTwo = labels.takeLast(2).joinToString(".")
        return if (lastTwo in TWO_LABEL_SUFFIXES) {
            if (labels.size < 3) null else labels.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }

    /**
     * [legUrl] rewritten onto [anchorUrl]'s host (the master
     * playlist that named the leg), or null when the swap is not
     * allowed: either side not https, same host already, different
     * registrable domains, user-info present, or unparseable.
     * Path and query are the leg's, byte-identical; the port is
     * the anchor's (a named anchor port is part of where the
     * master actually lives).
     */
    fun fallbackUrl(anchorUrl: String, legUrl: String): String? {
        val anchor = runCatching { java.net.URI(anchorUrl) }.getOrNull() ?: return null
        val anchorHost = anchor.host ?: return null
        if (anchor.scheme?.lowercase() != "https" || anchor.userInfo != null) return null
        return swapHost(legUrl, anchorHost, anchor.port)
    }

    /** [legUrl] with its host replaced by [host] (and [port] when named). */
    internal fun swapHost(legUrl: String, host: String, port: Int): String? {
        val leg = runCatching { java.net.URI(legUrl) }.getOrNull() ?: return null
        if (leg.scheme?.lowercase() != "https" || leg.userInfo != null) return null
        val legHost = leg.host ?: return null
        val cleanHost = host.lowercase().removeSuffix(".")
        if (legHost.lowercase().removeSuffix(".") == cleanHost) return null
        val legDomain = registrableDomain(legHost) ?: return null
        if (registrableDomain(cleanHost) != legDomain) return null
        val rawPath = leg.rawPath ?: return null
        val path = if (rawPath.isEmpty()) "/" else rawPath
        if (!path.startsWith("/")) return null
        val portPart = if (port > 0 && port != 443) ":$port" else ""
        val queryPart = leg.rawQuery?.let { "?$it" } ?: ""
        return "https://$cleanHost$portPart$path$queryPart"
    }

    /**
     * True when [error] (or a cause under it — Media3 wraps the
     * transport failure in HttpDataSourceException) is a DNS or
     * connect failure: the leg host itself is unreachable, which
     * is the one failure a same-domain host swap can heal. HTTP
     * status failures, TLS failures and read timeouts are not
     * retried — the host answered, or a retry would only double
     * the wait.
     */
    fun isDnsOrConnectFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is UnknownHostException || current is ConnectException) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }
}

/**
 * What the fallback has learned this process, shared by probe,
 * player and keep downloads:
 *
 * - the last known-live playlist host per registrable domain
 *   (seeded by the deep probe with the true master host, and by
 *   every successful .m3u8 open), so a dead leg can retry onto
 *   the master host even though Media3 opens master, variant and
 *   segments through different DataSource instances;
 * - proven dead-host -> live-host swaps, so the segments of a
 *   rewritten variant playlist (which Media3 still resolves
 *   against the dead leg host) swap straight away instead of
 *   paying one failed DNS lookup per segment. A proven swap is
 *   only ever recorded after the swapped open actually answered,
 *   and is forgotten if the swapped open later fails while the
 *   original host answers again.
 *
 * In-memory only and bounded: a restart forgets everything and
 * fetches exactly as before this change, never worse.
 */
class LegHostRegistry(private val maxEntries: Int = MAX_ENTRIES) {

    // Registrable domain -> "host" or "host:port" of a playlist
    // host that answered.
    private val livePlaylistOrigin: MutableMap<String, String> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, String>(16, 0.75f, false) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, String>?,
                ): Boolean = size > maxEntries
            },
        )

    // Dead leg host -> live "host" or "host:port" that served
    // the same path+query.
    private val provenSwap: MutableMap<String, String> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, String>(16, 0.75f, false) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, String>?,
                ): Boolean = size > maxEntries
            },
        )

    /**
     * Remember that [url]'s host served a playlist. [force] is
     * for the deep probe, which knows the true master; a plain
     * .m3u8 open only fills an empty seat (or a master-named
     * playlist replaces), so a variant playlist that answered on
     * an alias host never evicts the master host the dead legs
     * need to retry onto.
     */
    fun noteLivePlaylist(url: String, force: Boolean = false) {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return
        if (uri.scheme?.lowercase() != "https" || uri.userInfo != null) return
        val host = uri.host?.lowercase()?.removeSuffix(".") ?: return
        val domain = LegHostFallback.registrableDomain(host) ?: return
        val fileName = uri.path.orEmpty().substringAfterLast('/').lowercase()
        if (!fileName.endsWith(".m3u8")) return
        val origin = originOf(host, uri.port)
        synchronized(livePlaylistOrigin) {
            val current = livePlaylistOrigin[domain]
            if (force || current == null || current == origin ||
                fileName.contains("master")
            ) {
                livePlaylistOrigin[domain] = origin
            }
        }
    }

    /** Record a swap that actually answered: [deadUrl]'s host is
     *  dead, [liveUrl]'s host served the same leg. */
    fun noteSwap(deadUrl: String, liveUrl: String) {
        val dead = runCatching { java.net.URI(deadUrl) }.getOrNull() ?: return
        val live = runCatching { java.net.URI(liveUrl) }.getOrNull() ?: return
        if (dead.scheme?.lowercase() != "https" ||
            live.scheme?.lowercase() != "https"
        ) return
        val deadHost = dead.host?.lowercase()?.removeSuffix(".") ?: return
        val liveHost = live.host?.lowercase()?.removeSuffix(".") ?: return
        if (deadHost == liveHost) return
        val domain = LegHostFallback.registrableDomain(deadHost) ?: return
        if (LegHostFallback.registrableDomain(liveHost) != domain) return
        provenSwap[deadHost] = originOf(liveHost, live.port)
        // The live host just proved itself for this domain too.
        synchronized(livePlaylistOrigin) {
            livePlaylistOrigin[domain] = originOf(liveHost, live.port)
        }
    }

    /** Forget a proven swap (the original host answered again). */
    fun forgetSwap(url: String) {
        val host = runCatching { java.net.URI(url) }.getOrNull()
            ?.host?.lowercase()?.removeSuffix(".") ?: return
        provenSwap.remove(host)
    }

    /**
     * The proven swap for [legUrl], when its exact host was
     * already seen dead and the same-domain live host served the
     * leg. This is the only proactive (pre-failure) rewrite.
     */
    fun knownSwapFor(legUrl: String): String? {
        val host = runCatching { java.net.URI(legUrl) }.getOrNull()
            ?.host?.lowercase()?.removeSuffix(".") ?: return null
        val origin = provenSwap[host] ?: return null
        return swapToOrigin(legUrl, origin)
    }

    /**
     * The one-retry fallback for a leg that just failed DNS/
     * connect: its proven swap if one exists, else the known-live
     * playlist host of the same registrable domain. Null when
     * nothing same-domain is known live — the original failure
     * then stands, exactly as before this change.
     */
    fun fallbackFor(legUrl: String): String? {
        knownSwapFor(legUrl)?.let { return it }
        val host = runCatching { java.net.URI(legUrl) }.getOrNull()
            ?.host?.lowercase()?.removeSuffix(".") ?: return null
        val domain = LegHostFallback.registrableDomain(host) ?: return null
        val origin = livePlaylistOrigin[domain] ?: return null
        return swapToOrigin(legUrl, origin)
    }

    fun clear() {
        livePlaylistOrigin.clear()
        provenSwap.clear()
    }

    private fun swapToOrigin(legUrl: String, origin: String): String? {
        val host = origin.substringBefore(':')
        val port = origin.substringAfter(':', "").toIntOrNull() ?: -1
        return LegHostFallback.swapHost(legUrl, host, port)
    }

    private fun originOf(host: String, port: Int): String =
        if (port > 0 && port != 443) "$host:$port" else host

    companion object {
        const val MAX_ENTRIES = 64

        /** The process-wide registry, shared by probe, player and keeps. */
        val shared: LegHostRegistry = LegHostRegistry()
    }
}
