package com.raddstream.app.http

import com.raddstream.app.network.models.WireRecipe

/**
 * Header lane (24 Dec 2026): which identity rides one player request.
 *
 * Order, and why:
 * 1. The per-URL registry. A leg that belongs to a registered copy
 *    (minted file URL, keep manifest, next episode, Live channel)
 *    wears THAT copy's headers — never the stale active rendition's.
 *    Before, active won for any URI, so a queue/Live leg loading
 *    before the active index flipped carried the previous title's
 *    Referer and 403'd.
 * 2. The active rendition, gated by shape:
 *    - HLS/DASH (protocol named, or play URL ends .m3u8/.mpd): every
 *      leg — master, variant, audio, subtitle, segment, key — on ANY
 *      host. Segment hosts are unknowable in advance; this is the
 *      whole point of the active fallback.
 *    - Unknown protocol: same, for the same reason (a redirector
 *      handle hides the shape until the 302 lands).
 *    - Progressive: range reopens address the original play URL, so
 *      same-host requests carry every active header. Media,
 *      subtitle and extensionless legs of this copy on another
 *      host carry the identity headers (Referer/User-Agent/Origin
 *      and friends) so the leg still plays, but Batch E strips
 *      Cookie/Authorization there: a secret minted for the play
 *      host never leaks to an unregistered cross-host leg, and an
 *      https-to-http downgrade strips it even on the same host.
 *      A leg the registry holds an exact registration for keeps
 *      its secrets through rule 1. A non-media, non-subtitle
 *      cross-host request is not a leg of this copy, so only
 *      Referer/User-Agent/Origin ride it.
 *
 * Pure Kotlin so every shape is pinned by a unit test.
 */
object MediaHeaderResolver {

    private val MEDIA_SUFFIXES = listOf(
        ".m3u8", ".mpd", ".mp4", ".mkv", ".webm", ".mov", ".ts",
        ".m2ts", ".m4s", ".m4v", ".avi", ".flv", ".wmv", ".mpg",
        ".mpeg", ".3gp", ".ogv", ".mp3", ".m4a", ".aac", ".opus",
    )

    private val CROSS_HOST_IDENTITY = setOf(
        "referer", "referrer", "user-agent", "origin",
    )

    private val SUBTITLE_SUFFIXES = listOf(
        ".vtt", ".srt", ".ass", ".ssa", ".ttml", ".dfxp",
    )

    fun resolve(
        uri: String,
        activePlayUrl: String?,
        activeProtocol: String?,
        activeHeaders: Map<String, String>,
        registry: UrlHeaderRegistry,
    ): Map<String, String> {
        val registered = registry.resolve(uri)
        // Every path gets media-header correction (Referer/Origin/
        // Sec-Fetch fill, Referrer spelling) — non-minted copies
        // previously went raw and hotlink-gated hosts 403'd.
        if (registered.isNotEmpty()) {
            return HttpHeaders.correctedMediaHeaders(registered, uri)
        }
        if (activeHeaders.isEmpty()) return emptyMap()
        // Batch E: secrets are gated once, for every shape below.
        // Same host without a downgrade keeps them; a cross-host
        // or downgraded leg keeps identity only. The registry
        // branch above is the registered-leg exception.
        val gated = HttpHeaders.forTarget(
            HttpHeaders.correctedMediaHeaders(activeHeaders, activePlayUrl ?: uri),
            activePlayUrl, uri,
        )
        val playPath = activePlayUrl.orEmpty()
            .substringBefore('#').substringBefore('?').lowercase()
        // Alias spellings (m3u8/manifest/apple_hls/mpd) are the
        // same adaptive truth; raw-word compare treated them as
        // progressive and cross-host segment/key legs lost the
        // copy identity headers (27 Dec 2026).
        val shape = WireRecipe.normalizeProtocol(activeProtocol)
        val adaptive = shape == "hls" || shape == "dash" ||
            playPath.endsWith(".m3u8") || playPath.endsWith(".mpd") ||
            playPath.endsWith("/master.txt") || playPath.endsWith("/playlist.txt")
        // Unknown protocol is not proven-progressive (27 Dec
        // 2026): a named-but-unread word fell into the
        // progressive branch and cross-host segment/key legs
        // lost identity. Only an explicit progressive word
        // gates cross-host media legs.
        if (adaptive || shape == null) return gated
        // Progressive (or html/other named non-adaptive shape).
        val uriHost = hostOf(uri)
        val playHost = activePlayUrl?.let { hostOf(it) }
        if (uriHost != null && uriHost == playHost) return gated
        val uriPath = uri.substringBefore('#').substringBefore('?').lowercase()
        // Extensionless cross-host leg (redirector/CDN handle
        // with no file suffix) is still a leg of this copy, so
        // its identity headers ride; its Cookie/Authorization
        // ride only when that exact leg is registered, which
        // the registry branch above already answered. Unproven,
        // the secret strips and the identity stays.
        val lastSegment = uriPath.substringAfterLast('/')
        val extensionless = lastSegment.isNotEmpty() && '.' !in lastSegment
        val copyLeg = extensionless ||
            MEDIA_SUFFIXES.any { uriPath.endsWith(it) } ||
            SUBTITLE_SUFFIXES.any { uriPath.endsWith(it) }
        if (copyLeg) return gated
        // Removal markers ride too: dropping a removed-Cookie
        // marker here let the jar refill it on this leg.
        return gated.filter { (name, value) ->
            name.trim().lowercase() in CROSS_HOST_IDENTITY ||
                value.isBlank()
        }
    }

    /**
     * HLS download legs: this download's own identity only.
     *
     * [registered] must come from
     * [UrlHeaderRegistry.resolveForDownload] for this download id
     * — never the shared registry, whose scored same-host guess
     * can lend a parallel download's/player's Referer/Cookie to
     * this copy's variant/segment/key legs. A non-empty bound map
     * is corrected, then gated against the playlist exactly like
     * the active identity: Cookie/Authorization ride only a
     * same-host, non-downgraded leg (or the exact playlist URL
     * itself), so even a bound map can never un-gate Batch E on
     * a cross-host leg. With no bound map (cross-host leg, empty
     * row headers) the playlist's own headers answer, gated the
     * same way; empty playlist headers stay empty.
     */
    fun resolveForDownload(
        uri: String,
        playlistUrl: String,
        playlistHeaders: Map<String, String>,
        registered: Map<String, String>,
    ): Map<String, String> {
        if (registered.isNotEmpty()) {
            return HttpHeaders.forTarget(
                HttpHeaders.correctedMediaHeaders(registered, uri),
                playlistUrl, uri,
                registeredExact = uri == playlistUrl,
            )
        }
        if (playlistHeaders.isEmpty()) return emptyMap()
        return HttpHeaders.forTarget(
            HttpHeaders.correctedMediaHeaders(playlistHeaders, playlistUrl),
            playlistUrl, uri,
        )
    }

    private fun hostOf(url: String): String? =
        runCatching { java.net.URI(url).host }.getOrNull()
            ?.lowercase()?.removeSuffix(".")
}
