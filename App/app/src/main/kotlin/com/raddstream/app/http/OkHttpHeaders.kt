package com.raddstream.app.http

import com.raddstream.app.brand.Brand
import okhttp3.Request
import okhttp3.Response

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
 * - No manual session-Cookie header: it suppresses OkHttp's CookieJar
 *   across the redirect chain and leaks cross-host. Every client using
 *   this helper carries [SessionCookieJar], which adds the right
 *   cookies per hop (redirect target included) and harvests Set-Cookie
 *   from intermediate 302s. An explicit per-item Cookie still rides.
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
    if (clean.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        val existing = runCatching { build().header("User-Agent") }.getOrNull()
        if (existing.isNullOrBlank()) header("User-Agent", Brand.userAgent)
    }
    for ((name, value) in clean) {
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
        val origin = synchronized(origins) {
            origins[chain.call()] ?: Origin(
                targetUrl,
                HttpHeaders.cookiePairs(request.header("Cookie")),
            ).also { origins[chain.call()] = it }
        }
        if (origin.url == targetUrl) return chain.proceed(request)
        val headers = LinkedHashMap<String, String>()
        for (name in request.headers.names()) {
            request.header(name)?.let { headers[name] = it }
        }
        val gated = HttpHeaders.forRedirect(
            headers,
            origin.url,
            targetUrl,
            origin.cookiePairs,
            registeredExact = registry.isExactRegistered(targetUrl),
        )
        if (gated == headers) return chain.proceed(request)
        val builder = request.newBuilder()
        for (name in headers.keys) {
            if (name !in gated) builder.removeHeader(name)
        }
        val cookieName = gated.keys.firstOrNull {
            it.equals("Cookie", ignoreCase = true)
        }
        if (cookieName != null) {
            builder.header(cookieName, gated.getValue(cookieName))
        }
        return chain.proceed(builder.build())
    }
}
