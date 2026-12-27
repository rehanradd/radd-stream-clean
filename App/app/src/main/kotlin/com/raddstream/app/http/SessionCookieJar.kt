package com.raddstream.app.http

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Header lane (24 Dec 2026): the cookie session as a real OkHttp
 * [CookieJar], installed on every media client (player/preload/keep
 * via [MediaHttpDataSource], download, cache/ahead/range, subtitle,
 * probe).
 *
 * Before this, cookies were a baked `Cookie` header added once for the
 * starting URL. That shape loses exactly the cookies gated hosts use:
 * - a `Set-Cookie` on an intermediate 302 was never harvested
 *   (harvest read only the final response), and
 * - no cookie was ever added for the redirect TARGET host, and
 * - the baked header rode cross-host to the wrong domain while also
 *   suppressing any jar OkHttp might have used.
 *
 * The jar is asked per redirect hop with that hop's URL, so each host
 * gets only its own cookies and every hop's `Set-Cookie` is learned.
 * Storage stays [CookieSessionStore]: in-memory only, capped, expired
 * pruned, domain/secure/host-only honoured. Nothing persists.
 */
class SessionCookieJar(
    private val store: CookieSessionStore = CookieSessionStore.shared,
) : CookieJar {

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (cookie in cookies) {
            store.storeParsed(
                name = cookie.name,
                value = cookie.value,
                domain = cookie.domain,
                expiresAtMillis = cookie.expiresAt,
                secure = cookie.secure,
                hostOnly = cookie.hostOnly,
                path = cookie.path,
            )
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        store.cookiesListFor(url.toString()).mapNotNull { (name, value) ->
            runCatching {
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(url.host)
                    .path("/")
                    .build()
            }.getOrNull()
        }

    companion object {
        /** Process-wide jar over the shared session: one identity everywhere. */
        val shared: SessionCookieJar = SessionCookieJar()
    }
}
