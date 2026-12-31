package com.raddstream.app.http

import com.raddstream.app.brand.Brand
import okhttp3.Request
import okhttp3.Response

/**
 * Internal wire markers, consumed and stripped by
 * [SensitiveRedirectGuard] (a network interceptor, so it runs
 * AFTER OkHttp's BridgeInterceptor) on every media client.
 * They never reach a host: the guard removes them on the
 * first hop and on every redirect hop.
 *
 * Why they exist (31 Dec 2026 header audit, all hosts):
 * BridgeInterceptor overwrites a manual `Cookie` header with
 * the CookieJar's value whenever the jar holds cookies for
 * the host, and refills an absent `User-Agent` with OkHttp's
 * own. So an explicit per-link Cookie was silently replaced
 * by whatever session cookie the mint bridge had set, a
 * backend-removed Cookie (`"Cookie": ""`) was refilled from
 * the jar, and a backend-removed User-Agent was refilled
 * with Brand/okhttp identity. The markers carry the intended
 * truth past Bridge; the guard restores it before the wire.
 */
internal const val EXPLICIT_COOKIE_HEADER = "X-Radd-Explicit-Cookie"
internal const val REMOVED_HEADERS_HEADER = "X-Radd-Removed-Headers"

/** Marker entries for [headers] (explicit Cookie + removals of
 *  the two headers transport refills: Cookie, User-Agent). */
internal fun wireMarkerHeaders(
    headers: Map<String, String>,
): Map<String, String> {
    val clean = HttpHeaders.sanitize(headers)
    val removed = HttpHeaders.removedNames(headers)
    val out = LinkedHashMap<String, String>()
    clean.entries.firstOrNull { it.key.equals("Cookie", true) }
        ?.let { out[EXPLICIT_COOKIE_HEADER] = it.value }
    val refillable = removed.filter {
        it == "cookie" || it == "user-agent"
    }
    if (refillable.isNotEmpty()) {
        out[REMOVED_HEADERS_HEADER] = refillable.joinToString(",")
    }
    return out
}

/**
 * The OkHttp half of G1: the same per-item header rule as the Media3
 * wrapper ([HeaderAwareHttpDataSource]), for the paths that fetch with
 * OkHttp directly — the single-connection downloader, the segmented
 * downloader's probe + segment requests, the HLS ahead-buffer's playlist
 * + segment fetches, and the subtitle fetches.
 *
 * Header lane (24 Dec 2026), two identity gaps closed:
 * - Brand User-Agent is the default when neither the builder nor the
 *   per-item map named one. Before, subtitle/ahead/range fetches sent
 *   OkHttp's own UA while the player sent Brand/recipe UA — a
 *   UA-bound host answered one path and refused the other.
 * - No manual session-Cookie header: every client using this
 *   helper carries [SessionCookieJar], which adds the right
 *   cookies per hop (redirect target included) and harvests
 *   Set-Cookie from intermediate 302s. An explicit per-item
 *   Cookie wins over the jar (marker above); a removed Cookie
 *   or User-Agent stays removed, never refilled by Brand,
 *   the jar, or OkHttp's own UA.
 */
fun Request.Builder.applyPerItemHeaders(
    headers: Map<String, String>,
    url: String,
    @Suppress("UNUSED_PARAMETER") cookieSession: CookieSessionStore = CookieSessionStore.shared,
): Request.Builder {
    // G1: a loopback address is this device (the decrypting proxy), never
    // a hoster — no per-link header ever rides it.
    if (HttpHeaders.isLoopbackUrl(url)) return this
    val clean = HttpHeaders.sanitize(headers)
    val removed = HttpHeaders.removedNames(headers)
    if ("user-agent" in removed) {
        // Empty value stops Bridge refilling OkHttp's UA; the
        // guard then removes the header entirely. A Brand UA
        // a caller pre-set on the builder is replaced, not kept.
        header("User-Agent", "")
    } else if (clean.keys.none { it.equals("User-Agent", true) }) {
        val existing = runCatching { build().header("User-Agent") }.getOrNull()
        if (existing.isNullOrBlank()) header("User-Agent", Brand.userAgent)
    }
    for ((name, value) in clean) {
        header(name, value)
    }
    for ((name, value) in wireMarkerHeaders(headers)) {
        header(name, value)
    }
    return this
}

/** Harvest `Set-Cookie` from an OkHttp response into the session. Never throws. */
fun CookieSessionStore.harvestFrom(url: String, response: Response) {
    runCatching {
        val setCookie = response.headers("Set-Cookie")
        if (setCookie.isNotEmpty()) {
            // Final URL after redirects owns the cookie, not the
            // address that started the chain.
            storeFromSetCookie(response.request.url.toString(), setCookie)
        }
    }
}

// Batch E: the redirect half of the secret rule. The resolver
// gates the first request, but a 302 inside OkHttp is a new leg
// the resolver never sees, and OkHttp strips Authorization
// cross-host yet carries a manual Cookie header anywhere. This
// network interceptor runs per hop: the first hop of a call
// records its origin URL and cookie pairs, and a later hop to
// another host, or down from https to http, strips the origin
// cookie pairs and Authorization unless the target leg is
// exact-registered. Jar cookies scoped to the target host are
// not origin pairs and stay. Weak keys: a finished call and its
// origin record die together.
//
// It is also the wire-marker consumer (see top of file): an
// explicit per-link Cookie is restored over the jar value
// Bridge substituted, and a removed Cookie/User-Agent is
// stripped after Bridge/the jar refilled it. On a cross-host
// or downgraded hop the explicit Cookie strips like any
// origin secret (target jar pairs stay); a removed Cookie
// stays removed on every hop.
class SensitiveRedirectGuard(
    private val registry: UrlHeaderRegistry = UrlHeaderRegistry.shared,
) : okhttp3.Interceptor {

    private data class Origin(val url: String, val cookiePairs: Set<String>)

    private val origins: MutableMap<okhttp3.Call, Origin> =
        java.util.Collections.synchronizedMap(
            java.util.WeakHashMap<okhttp3.Call, Origin>(),
        )

    override fun intercept(chain: okhttp3.Interceptor.Chain): Response {
        val request = chain.request()
        val targetUrl = request.url.toString()
        val explicitCookie = request.header(EXPLICIT_COOKIE_HEADER)
        val removed = request.header(REMOVED_HEADERS_HEADER)
            .orEmpty().split(',').map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }.toSet()
        val origin = synchronized(origins) {
            origins[chain.call()] ?: Origin(
                targetUrl,
                // Origin pairs are the explicit cookie's when
                // one was named: Bridge may already have
                // replaced the wire Cookie with the jar value.
                HttpHeaders.cookiePairs(
                    explicitCookie ?: request.header("Cookie"),
                ),
            ).also { origins[chain.call()] = it }
        }
        val sameLeg = HttpHeaders.sensitiveAllowed(
            origin.url, targetUrl,
            registeredExact = registry.isExactRegistered(targetUrl),
        )
        val builder = request.newBuilder()
        var changed = false
        if (explicitCookie != null || removed.isNotEmpty()) {
            builder.removeHeader(EXPLICIT_COOKIE_HEADER)
            builder.removeHeader(REMOVED_HEADERS_HEADER)
            changed = true
        }
        if ("user-agent" in removed) {
            builder.removeHeader("User-Agent")
            changed = true
        }
        when {
            "cookie" in removed -> {
                builder.removeHeader("Cookie")
                changed = true
            }
            explicitCookie != null && sameLeg -> {
                if (request.header("Cookie") != explicitCookie) {
                    builder.header("Cookie", explicitCookie)
                    changed = true
                }
            }
            explicitCookie != null -> {
                // Cross-host/downgrade: explicit pairs strip,
                // jar pairs scoped to the target host stay.
                val kept = HttpHeaders.cookiePairs(
                    request.header("Cookie"),
                ) - HttpHeaders.cookiePairs(explicitCookie)
                if (kept.isEmpty()) builder.removeHeader("Cookie")
                else builder.header("Cookie", kept.joinToString("; "))
                changed = true
            }
        }
        if (origin.url == targetUrl) {
            return chain.proceed(if (changed) builder.build() else request)
        }
        // Redirect hop secret strip, on the marker-corrected
        // request shape.
        val corrected = if (changed) builder.build() else request
        val headers = LinkedHashMap<String, String>()
        for (name in corrected.headers.names()) {
            corrected.header(name)?.let { headers[name] = it }
        }
        val gated = HttpHeaders.forRedirect(
            headers,
            origin.url,
            targetUrl,
            origin.cookiePairs,
            registeredExact = registry.isExactRegistered(targetUrl),
        )
        if (gated == headers) return chain.proceed(corrected)
        val gatedBuilder = corrected.newBuilder()
        for (name in headers.keys) {
            if (name !in gated) gatedBuilder.removeHeader(name)
        }
        val cookieName = gated.keys.firstOrNull {
            it.equals("Cookie", ignoreCase = true)
        }
        if (cookieName != null) {
            gatedBuilder.header(cookieName, gated.getValue(cookieName))
        }
        return chain.proceed(gatedBuilder.build())
    }
}
