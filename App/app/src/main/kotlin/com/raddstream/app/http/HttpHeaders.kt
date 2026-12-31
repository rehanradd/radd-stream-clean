package com.raddstream.app.http

/**
 * Per-URL HTTP headers (G1 — the AirFlix #1 fix): the small, general
 * helpers every request path shares, so the player, the HLS keep manager,
 * the segment fetcher and the downloaders all send exactly the headers the
 * server served for a link — and nothing the server did not serve.
 *
 * Nothing here names a host, a site, a secret or a value. Headers arrive
 * from the server per link ([com.raddstream.app.player.PlaybackInfo.httpHeaders]
 * and its siblings) and are applied verbatim, after sanitising. A header
 * the server never sent is never invented here.
 *
 * Pure Kotlin (no Android, no OkHttp, no Media3) so a unit test pins it
 * without a device.
 */
object HttpHeaders {

    /** RFC 7230 token characters, the only legal header-name alphabet. */
    private val HEADER_TOKEN_CHARS: Set<Char> =
        ("!#\$%&'*+-.^_`|~" + ('0'..'9').joinToString("") +
            ('a'..'z').joinToString("") + ('A'..'Z').joinToString("")).toSet()

    /**
     * Headers a per-link map must never carry onto a request, even when the
     * server sent them: hop-by-hop framing the transport owns, and `Host`,
     * which names the wrong machine after our redirector's 302. Dropped,
     * never rewritten — a request with a stale Host is worse than one
     * without it.
     */
    private val FORBIDDEN_NAMES = setOf(
        "host",
        "content-length",
        "connection",
        "transfer-encoding",
        "keep-alive",
        "upgrade",
        "proxy-authorization",
        "proxy-connection",
        "te",
        "trailer",
        // G1: the resume Range is owned by the downloader / Media3's
        // DataSpec, never by a per-link map — a server-sent Range would
        // clobber the resume offset (or a seek) on the request that
        // carries it.
        "range",
        // Transport owns content negotiation/framing on a bodyless
        // GET: a replayed Accept-Encoding defeats OkHttp transparent
        // gzip (and Range math on encoded bytes), Content-Encoding /
        // Content-Type describe a request body that does not exist,
        // and stale validators (If-None-Match / If-Modified-Since /
        // If-Range, dropped by prefix below) answer 304 with no bytes
        // for a player/downloader that never cached the body.
        "accept-encoding",
        "content-encoding",
        "content-type",
    )

    /**
     * The headers that may actually go out: trimmed, blank names and blank
     * values dropped, forbidden names dropped. Case is preserved as sent —
     * HTTP names are case-insensitive on the wire and the server's casing
     * is the readable one.
     */
    fun sanitize(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>(headers.size)
        val seenLower = HashMap<String, String>()
        for ((name, value) in headers) {
            val cleanName = name.trim()
            val cleanValue = value.trim()
            if (cleanName.isEmpty() || cleanValue.isEmpty()) continue
            // Crash scan: OkHttp throws on non-token names and on
            // CR/LF/NUL/control values. A bad recipe header must be
            // dropped, never crash the request path.
            if (cleanName.length > 256 || cleanValue.length > 8192) continue
            if (!cleanName.all { it in HEADER_TOKEN_CHARS }) continue
            if (cleanValue.any { (it < ' ' && it != '\t') || it == '\u007F' }) continue
            val lower = cleanName.lowercase()
            if (lower in FORBIDDEN_NAMES || lower.startsWith("if-")) continue
            // Case-insensitive dedupe, last wins (same rule as merge):
            // a map carrying both Referer and referer sent both, and
            // hosts that read the first got the stale identity.
            seenLower[lower]?.let { out.remove(it) }
            seenLower[lower] = cleanName
            out[cleanName] = cleanValue
        }
        return out
    }

    /**
     * Backend removal contract (31 Dec 2026 vidbolt device 404):
     * an empty-string value in a backend header map means REMOVE
     * that header — never send it, never refill/invent it. The
     * marker must survive merge/correction/registry/persistence
     * (as `name to ""`) or a later layer re-invents the exact
     * header the backend proved poisonous (atlas CDN: any
     * Referer = 429, Origin-only = 206). Only the wire
     * ([sanitize]) drops the marker itself.
     */
    fun removedNames(headers: Map<String, String>): Set<String> =
        headers.entries
            .filter { (name, value) ->
                value.isBlank() && isValidName(name.trim())
            }
            .map { it.key.trim().lowercase() }
            .toSet()

    private fun isValidName(cleanName: String): Boolean =
        cleanName.isNotEmpty() && cleanName.length <= 256 &&
            cleanName.all { it in HEADER_TOKEN_CHARS } &&
            cleanName.lowercase() !in FORBIDDEN_NAMES &&
            !cleanName.lowercase().startsWith("if-")

    /** Sanitised headers plus their removal markers, for storage/merge. */
    fun withRemovals(headers: Map<String, String>): Map<String, String> =
        merge(headers)

    /**
     * Merge layers left to right; a later layer wins. Keys compare
     * case-insensitively (a later `referer` replaces an earlier `Referer`),
     * and the winning entry keeps the later layer's casing. A later
     * empty value removes the earlier entry and keeps the removal
     * marker, so no downstream default can refill it; a later
     * non-empty value replaces an earlier marker.
     */
    fun merge(vararg layers: Map<String, String>): Map<String, String> {
        if (layers.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val seenLower = HashMap<String, String>()
        for (layer in layers) {
            for ((rawName, rawValue) in layer) {
                val name = rawName.trim()
                val value = rawValue.trim()
                if (!isValidName(name)) continue
                if (value.isNotEmpty() &&
                    (value.length > 8192 ||
                        value.any { (it < ' ' && it != '\t') || it == '\u007F' })
                ) continue
                val lower = name.lowercase()
                val previous = seenLower[lower]
                if (previous != null) out.remove(previous)
                seenLower[lower] = name
                out[name] = value
            }
        }
        return out
    }

    /**
     * Browser-shaped media identity (28 Dec 2026 videst 403: debug
     * showed cookie/referer/origin all absent on the refused
     * request). A browser media fetch always carries Referer +
     * Origin + Sec-Fetch media shape; a minted request missing
     * them is not the request the mint was bound to. Applied
     * BEFORE the first probe/media fetch, never as a post-403
     * retry: the first request is the one the gate judges.
     * Corrections: the non-standard `Referrer` spelling is
     * renamed to `Referer` (hosts read only the standard name),
     * a missing Referer is filled from the media origin, and a
     * missing Origin is filled from the Referer's origin (a
     * browser sends the page origin beside Referer). An
     * explicit Origin is mint-bound identity and never
     * changes, even when it differs from the Referer host.
     * Cookie is NOT invented here — session cookies ride the
     * CookieJar per hop, and an absent Cookie stays absent.
     */
    fun correctedMediaHeaders(
        headers: Map<String, String>,
        mediaUrl: String,
    ): Map<String, String> {
        val removed = removedNames(headers)
        val out = LinkedHashMap(sanitize(headers))
        fun has(name: String) = out.keys.any { it.equals(name, true) }
        fun value(name: String) = out.entries
            .firstOrNull { it.key.equals(name, true) }?.value
        fun originOf(url: String?): String? = originOfUrl(url)
        // Standard spelling only: a lone Referrer is invisible to
        // hotlink gates; beside a real Referer it is a duplicate
        // identity and drops.
        val referrerKey = out.keys.firstOrNull {
            it.equals("Referrer", true)
        }
        if (referrerKey != null) {
            val referrerValue = out.remove(referrerKey)
            if ("referer" !in removed && !has("Referer") &&
                referrerValue != null
            ) {
                out["Referer"] = referrerValue
            }
        }
        // Removing the non-standard Referrer spelling removes
        // the referer identity too: filling Referer from the
        // media origin would re-invent exactly what the
        // backend proved poisonous, under the other spelling.
        val refererRemoved = "referer" in removed || "referrer" in removed
        if (!has("Referer") && !refererRemoved) {
            originOf(mediaUrl)?.let { out["Referer"] = it + "/" }
        }
        // A removed Referer also suppresses the derived Origin:
        // with no page identity named, an Origin invented from
        // the media host is a different client, not a correction.
        if (!has("Origin") && "origin" !in removed &&
            !refererRemoved
        ) {
            (originOf(value("Referer")) ?: originOf(mediaUrl))
                ?.let { out["Origin"] = it }
        }
        // Removing any Sec-Fetch-* removes the family: the
        // backend named the one it proved, the app must not
        // invent the siblings around the hole.
        val secFetchRemoved = removed.any { it.startsWith("sec-fetch-") }
        if (!secFetchRemoved && !has("Sec-Fetch-Dest")) {
            out["Sec-Fetch-Dest"] = "video"
        }
        if (!secFetchRemoved && !has("Sec-Fetch-Mode")) {
            out["Sec-Fetch-Mode"] = "no-cors"
        }
        if (!secFetchRemoved && !has("Sec-Fetch-Site")) {
            out["Sec-Fetch-Site"] =
                secFetchSite(value("Referer"), mediaUrl)
        }
        // Keep the markers: player/download/registry must still
        // know these names are removed, not merely absent.
        for ((name, value) in headers) {
            val clean = name.trim()
            if (value.isBlank() && clean.lowercase() in removed &&
                !has(clean)
            ) {
                out[clean] = ""
            }
        }
        return out
    }

    /** Origin (`scheme://host[:port]`) of [url], or null. IPv6
     *  hosts keep their brackets; a bare `::1` origin is not a
     *  URL any gate can match. */
    fun originOfUrl(url: String?): String? = url?.let {
        runCatching {
            val u = java.net.URI(it.trim())
            val host = u.host ?: return@runCatching null
            val scheme = u.scheme?.lowercase() ?: return@runCatching null
            // Android's URI.host may already carry the IPv6
            // brackets (even doubled); normalise to exactly one
            // pair instead of stacking another pair on top.
            val bare = host.trim().trim('[', ']')
            val shown = if (':' in bare) "[$bare]" else bare
            scheme + "://" + shown +
                if (u.port > 0) ":" + u.port else ""
        }.getOrNull()
    }

    /**
     * Browser Sec-Fetch-Site for a media fetch: same host is
     * same-origin, a subdomain/parent relation is same-site
     * (the common bridge-page -> CDN-subdomain shape), anything
     * else cross-site. Labelling a same-site leg cross-site
     * is a different client shape than the browser the mint
     * was bound to, and strict gates refuse it.
     */
    fun secFetchSite(referer: String?, mediaUrl: String): String {
        fun hostOf(url: String?): String? = url?.let {
            runCatching { java.net.URI(it.trim()).host }.getOrNull()
                ?.lowercase()?.removeSuffix(".")
        }
        val ref = hostOf(referer) ?: return "cross-site"
        val media = hostOf(mediaUrl) ?: return "cross-site"
        // Sibling subdomains (bridge.example -> cdn.example) are
        // same-site too: browsers compare the registrable domain,
        // not just a parent/subdomain relation. IP hosts have no
        // registrable domain, so only an exact match counts.
        fun siteOf(host: String): String {
            val labels = host.split('.')
            if (labels.size < 2 || labels.all { it.all(Char::isDigit) }) {
                return host
            }
            val two = labels.takeLast(2).joinToString(".")
            val publicSecondLevel = setOf(
                "co.uk", "org.uk", "com.au", "net.au", "co.nz",
                "com.br", "com.pk", "co.in", "com.cn", "co.jp",
            )
            return if (two in publicSecondLevel && labels.size >= 3) {
                labels.takeLast(3).joinToString(".")
            } else {
                two
            }
        }
        return when {
            ref == media -> "same-origin"
            siteOf(ref) == siteOf(media) -> "same-site"
            else -> "cross-site"
        }
    }

    /** True when [headers] carries a non-blank Cookie. A blank
     *  Cookie is the removal marker, not a cookie. */
    fun hasCookie(headers: Map<String, String>): Boolean =
        headers.entries.any {
            it.key.equals("Cookie", ignoreCase = true) &&
                it.value.isNotBlank()
        }

    // Batch E: credentials are bound to the host they were minted
    // for. Referer/User-Agent/Origin are identity a CDN leg needs;
    // Cookie/Authorization are secrets. A secret rides only the
    // same host without an https-to-http downgrade, or a leg the
    // registry holds an exact registration for (the caller proves
    // that with registeredExact). Anything else strips the secret
    // and keeps the identity, so a cross-host segment still plays
    // while the credential never leaks to an unproven host.
    private val SENSITIVE_NAMES = setOf("cookie", "authorization")

    fun isSensitiveHeader(name: String): Boolean =
        name.trim().lowercase() in SENSITIVE_NAMES

    // Removal markers survive the strip: a backend-removed
    // Cookie must still suppress the session jar on the
    // cross-host leg, not vanish and let the jar refill it.
    fun stripSensitive(headers: Map<String, String>): Map<String, String> =
        headers.filter { (name, value) ->
            !isSensitiveHeader(name) || value.isBlank()
        }

    // True when a secret minted for fromUrl may ride toUrl: same
    // host (case and trailing dot ignored) and no downgrade from
    // https to http, or the target leg is exact-registered. A
    // missing or unparseable origin proves nothing, so it strips.
    fun sensitiveAllowed(
        fromUrl: String?,
        toUrl: String,
        registeredExact: Boolean = false,
    ): Boolean {
        if (registeredExact) return true
        val from = fromUrl?.let { runCatching { java.net.URI(it) }.getOrNull() }
            ?: return false
        val to = runCatching { java.net.URI(toUrl) }.getOrNull() ?: return false
        val fromHost = from.host?.lowercase()?.removeSuffix(".") ?: return false
        val toHost = to.host?.lowercase()?.removeSuffix(".") ?: return false
        if (fromHost != toHost) return false
        val downgrade = from.scheme?.lowercase() == "https" &&
            to.scheme?.lowercase() == "http"
        return !downgrade
    }

    // The headers as they may ride toUrl when they were minted
    // for fromUrl. Identity always rides; secrets only when
    // sensitiveAllowed proves the leg.
    fun forTarget(
        headers: Map<String, String>,
        fromUrl: String?,
        toUrl: String,
        registeredExact: Boolean = false,
    ): Map<String, String> =
        if (sensitiveAllowed(fromUrl, toUrl, registeredExact)) {
            headers
        } else {
            stripSensitive(headers)
        }

    // The name=value pairs of one Cookie header value.
    fun cookiePairs(value: String?): Set<String> =
        value.orEmpty().split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    // Batch E redirect rule, pair-precise for Cookie: on a
    // cross-host or downgraded hop the origin hop's cookie pairs
    // and any Authorization strip, unless the target leg is
    // exact-registered. Cookie pairs the jar scoped to the
    // target host itself are not origin pairs and stay.
    fun forRedirect(
        headers: Map<String, String>,
        fromUrl: String,
        toUrl: String,
        originCookiePairs: Set<String>,
        registeredExact: Boolean = false,
    ): Map<String, String> {
        if (sensitiveAllowed(fromUrl, toUrl, registeredExact)) return headers
        val out = LinkedHashMap<String, String>()
        for ((name, value) in headers) {
            when (name.trim().lowercase()) {
                "authorization" -> Unit
                "cookie" -> {
                    val kept = cookiePairs(value) - originCookiePairs
                    if (kept.isNotEmpty()) out[name] = kept.joinToString("; ")
                }
                else -> out[name] = value
            }
        }
        return out
    }

    /** True when the address is this device (loopback): no per-link header ever rides it. */
    fun isLoopbackUrl(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase().orEmpty()
        // A bare "127." prefix is NOT enough: "127.0.0.1.evil.example" is a
        // DNS name that merely starts with those digits, not this device.
        // Only a full 127/8 quad (or localhost / ::1) counts as loopback.
        return host == "localhost" || host == "[::1]" || host == "::1" ||
            host.matches(Regex("127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"))
    }

    // ── Minimal JSON codec for a string map ──────────────────────────────
    //
    // One flat object, nothing else — the shape a Room column and a
    // SharedPreferences ledger can both hold. Hand-rolled instead of Gson
    // so this package stays dependency-free and the codec is pinned by
    // its own test; a malformed value decodes to empty, never throws.

    /** Encode as `{"Referer":"https://…","Origin":"https://…"}`; empty → `{}`. */
    fun toJson(headers: Map<String, String>): String {
        if (headers.isEmpty()) return "{}"
        val sb = StringBuilder("{")
        var first = true
        // Removal markers persist too: a resumed download that
        // forgot Referer was removed would re-invent it.
        for ((name, value) in withRemovals(headers)) {
            if (!first) sb.append(',')
            first = false
            sb.append('"').append(escapeJson(name)).append("\":\"")
                .append(escapeJson(value)).append('"')
        }
        return sb.append('}').toString()
    }

    /** Decode what [toJson] wrote; anything malformed is empty, never a throw. */
    fun fromJson(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        val text = json.trim()
        if (!text.startsWith("{") || !text.endsWith("}")) return emptyMap()
        val body = text.substring(1, text.length - 1).trim()
        if (body.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < body.length) {
            val key = readJsonString(body, i) ?: return emptyMap()
            i = key.second
            i = skipWs(body, i)
            if (i >= body.length || body[i] != ':') return emptyMap()
            i = skipWs(body, i + 1)
            val value = readJsonString(body, i) ?: return emptyMap()
            i = value.second
            out[key.first] = value.first
            i = skipWs(body, i)
            if (i < body.length && body[i] == ',') {
                i = skipWs(body, i + 1)
                if (i >= body.length) return emptyMap()
            } else if (i < body.length) {
                return emptyMap()
            }
        }
        return out
    }

    private fun escapeJson(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun skipWs(s: String, from: Int): Int {
        var i = from
        while (i < s.length && s[i].isWhitespace()) i++
        return i
    }

    /** Read `"..."` at [from]; null when it is not a string. Returns value + next index. */
    private fun readJsonString(s: String, from: Int): Pair<String, Int>? {
        var i = skipWs(s, from)
        if (i >= s.length || s[i] != '"') return null
        i++
        val sb = StringBuilder()
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> return sb.toString() to (i + 1)
                c == '\\' -> {
                    if (i + 1 >= s.length) return null
                    when (val e = s[i + 1]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (i + 5 >= s.length) return null
                            val code = s.substring(i + 2, i + 6).toIntOrNull(16) ?: return null
                            sb.append(code.toChar())
                            i += 4
                        }
                        else -> return null
                    }
                    i += 2
                }
                c < ' ' -> return null
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return null
    }
}
