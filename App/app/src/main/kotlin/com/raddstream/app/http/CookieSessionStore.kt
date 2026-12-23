package com.raddstream.app.http

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The per-host in-memory cookie session (G1 — AirFlix's `ProviderSession`
 * pattern, without AirFlix's provider half): cookies a host sets while we
 * fetch from it are kept for later requests to that same host, and injected
 * only when the request carries no `Cookie` of its own — a stream's own
 * `Cookie` always wins.
 *
 * - In memory only: nothing is persisted to disk, nothing survives a
 *   process death, and nothing in the APK can be decompiled to reuse.
 * - Max [MAX_COOKIES] cookies process-wide; the oldest goes first when
 *   the cap is hit. Expired cookies are pruned on every read and write.
 * - No host is ever named here: the store learns hosts only from the URLs
 *   it actually fetches, and only ever sends a cookie back to a host it
 *   matches (exact host, or a parent domain the cookie itself named).
 *
 * Pure Kotlin + `java.net.URI`, so a unit test pins the cap, the pruning
 * and the matching without a device. [nowMillis] is injectable for tests.
 */
class CookieSessionStore(
    private val maxCookies: Int = MAX_COOKIES,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {

    private data class StoredCookie(
        val name: String,
        val value: String,
        /** Cookie domain, lowercased, no leading dot. */
        val domain: String,
        /** Epoch millis; [Long.MAX_VALUE] = session cookie (no expiry sent). */
        val expiresAtMillis: Long,
        val secure: Boolean,
        val createdAtMillis: Long,
        /** True when the cookie named no Domain: exact host only. */
        val hostOnly: Boolean = false,
    )

    /** Keyed `domain + "\u0000" + name`: one value per (domain, name). */
    private val cookies = ConcurrentHashMap<String, StoredCookie>()

    /** The `Cookie` header value for [url], or null when nothing matches. Expired pruned first. */
    fun cookiesFor(url: String): String? {
        val matching = cookiesListFor(url)
        if (matching.isEmpty()) return null
        return matching.joinToString("; ") { "${it.first}=${it.second}" }
    }

    /** Matching (name, value) pairs for [url]; the OkHttp jar's read half. */
    fun cookiesListFor(url: String): List<Pair<String, String>> {
        pruneExpired()
        val uri = parseUri(url) ?: return emptyList()
        val host = uri.host?.lowercase().orEmpty().ifEmpty { return emptyList() }
        val isHttps = uri.scheme?.lowercase() == "https"
        return cookies.values
            .filter {
                (if (it.hostOnly) host == it.domain else it.domainMatches(host)) &&
                    (!it.secure || isHttps)
            }
            .sortedBy { it.createdAtMillis }
            .map { it.name to it.value }
    }

    /** Learn one already-parsed cookie (the OkHttp jar's write half). */
    fun storeParsed(
        name: String,
        value: String,
        domain: String,
        expiresAtMillis: Long,
        secure: Boolean,
        hostOnly: Boolean,
    ) {
        val cleanDomain = domain.lowercase().removePrefix(".")
        if (name.isBlank() || cleanDomain.isBlank()) return
        val key = "$cleanDomain\u0000$name"
        if (expiresAtMillis <= nowMillis()) {
            cookies.remove(key)
            return
        }
        cookies[key] = StoredCookie(
            name = name,
            value = value,
            domain = cleanDomain,
            expiresAtMillis = expiresAtMillis,
            secure = secure,
            createdAtMillis = nowMillis(),
            hostOnly = hostOnly,
        )
        enforceCap()
        pruneExpired()
    }

    /**
     * Learn cookies from `Set-Cookie` headers received for [requestUrl].
     * A cookie whose Domain names a host the request did not come from is
     * refused (a response may only set cookies for its own host or a
     * parent domain). An expired cookie deletes the stored one of the
     * same name instead of being kept.
     */
    fun storeFromSetCookie(requestUrl: String, setCookieValues: List<String>) {
        val uri = parseUri(requestUrl) ?: return
        val host = uri.host?.lowercase().orEmpty().ifEmpty { return }
        val now = nowMillis()
        for (raw in setCookieValues) {
            val parsed = parseSetCookie(raw, now) ?: continue
            val domain = (parsed.domain ?: host).lowercase().removePrefix(".")
            if (!domainMatches(host, domain)) continue
            val key = "$domain\u0000${parsed.name}"
            if (parsed.expiresAtMillis <= now) {
                cookies.remove(key)
                continue
            }
            cookies[key] = StoredCookie(
                name = parsed.name,
                value = parsed.value,
                domain = domain,
                expiresAtMillis = parsed.expiresAtMillis,
                secure = parsed.secure,
                createdAtMillis = now,
                hostOnly = parsed.domain == null,
            )
            enforceCap()
        }
        pruneExpired()
    }

    /** How many cookies are held (after pruning expired ones). Tests only. */
    fun size(): Int {
        pruneExpired()
        return cookies.size
    }

    /** Drop every cookie. Tests only — production never clears the session mid-flight. */
    fun clear() {
        cookies.clear()
    }

    private fun pruneExpired() {
        val now = nowMillis()
        cookies.entries.removeIf { it.value.expiresAtMillis <= now }
    }

    private fun enforceCap() {
        while (cookies.size > maxCookies) {
            val oldest = cookies.entries.minByOrNull { it.value.createdAtMillis } ?: break
            cookies.remove(oldest.key)
        }
    }

    private fun StoredCookie.domainMatches(host: String): Boolean = domainMatches(host, domain)

    private fun parseUri(url: String): URI? = runCatching { URI(url) }.getOrNull()

    private data class ParsedCookie(
        val name: String,
        val value: String,
        val domain: String?,
        val expiresAtMillis: Long,
        val secure: Boolean,
    )

    private fun parseSetCookie(raw: String, now: Long): ParsedCookie? {
        val parts = raw.split(';')
        val first = parts.firstOrNull()?.trim().orEmpty()
        val eq = first.indexOf('=')
        if (eq <= 0) return null
        val name = first.substring(0, eq).trim()
        val value = first.substring(eq + 1).trim()
        if (name.isEmpty()) return null
        var domain: String? = null
        var expiresAtMillis = Long.MAX_VALUE
        var maxAgeSeconds: Long? = null
        var secure = false
        for (attr in parts.drop(1)) {
            val trimmed = attr.trim()
            val attrEq = trimmed.indexOf('=')
            val attrName = (if (attrEq >= 0) trimmed.substring(0, attrEq) else trimmed)
                .trim().lowercase()
            val attrValue = if (attrEq >= 0) trimmed.substring(attrEq + 1).trim() else ""
            when (attrName) {
                "domain" -> domain = attrValue.removePrefix(".").takeIf { it.isNotBlank() }
                "max-age" -> maxAgeSeconds = attrValue.toLongOrNull()
                "expires" -> {
                    parseHttpDate(attrValue)?.let { expiresAtMillis = it }
                }
                "secure" -> secure = true
            }
        }
        // Max-Age wins over Expires (RFC 6265 §5.3); a non-positive Max-Age
        // is an instruction to delete, expressed as "already expired".
        val resolvedExpiry = when {
            maxAgeSeconds != null -> if (maxAgeSeconds <= 0) 0L else now + maxAgeSeconds * 1000L
            else -> expiresAtMillis
        }
        return ParsedCookie(name, value, domain, resolvedExpiry, secure)
    }

    private fun parseHttpDate(value: String): Long? {
        // RFC 1123 ("Wed, 09 Jun 2021 10:18:14 GMT") is what servers send;
        // the two older shapes are tried so a valid date is never dropped.
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEEE, dd-MMM-yy HH:mm:ss z",
            "EEE MMM d HH:mm:ss yyyy",
        )
        for (pattern in formats) {
            val parsed: Date? = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(value)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }

    companion object {
        /** AirFlix's cap: 128 cookies, expired pruned, never persisted. */
        const val MAX_COOKIES = 128

        /** The process-wide session: player, keeps and downloads share one jar. */
        val shared: CookieSessionStore = CookieSessionStore()

        private fun domainMatches(host: String, domain: String): Boolean =
            host == domain || host.endsWith(".$domain")
    }
}
