package com.raddstream.app.network

import com.raddstream.app.data.CacheGeneration
import java.util.concurrent.TimeUnit
import org.junit.After
import okhttp3.Call
import okhttp3.Connection
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Feel-instant S1 (Nov 2026): the OkHttp disk cache's classification and
 * interceptors. The table is the contract: only the catalog read paths get
 * a forced freshness, search goes stale faster than a rail, and POST play,
 * auth and panel calls never touch the cache. The interceptor tests run
 * through a fake [Interceptor.Chain] — no MockWebServer in the test deps,
 * and the header logic is what needs pinning, not the socket.
 */
class HttpCacheTest {

    @After
    fun resetGeneration() {
        CacheGeneration.current = null
        CacheGeneration.purging.set(false)
    }

    // ── classification ───────────────────────────────────────────────

    @Test
    fun `browse list gets 300 seconds`() {
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://api.example.test/api/v1/posts".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://api.example.test/api/v1/posts?type=movie&sort=newest".toHttpUrl(), "GET"))
    }

    @Test
    fun `browse rails get 300 seconds`() {
        listOf(
            "/api/v1/trending",
            "/api/v1/related?work_id=12",
            "/api/v1/facets",
            "/api/v2/browse?industry=bollywood",
            "/api/v1/live-tv/channels",
        ).forEach { path ->
            assertEquals(
                HttpCacheClass.BROWSE,
                httpCacheClassFor("https://api.example.test$path".toHttpUrl(), "GET"),
            )
        }
    }

    @Test
    fun `detail bodies are browse reads`() {
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://api.example.test/api/v1/posts/70430".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://api.example.test/api/v2/works/8521".toHttpUrl(), "GET"))
    }

    @Test
    fun `free-text search gets 60 seconds`() {
        assertEquals(HttpCacheClass.SEARCH, httpCacheClassFor("https://api.example.test/api/v1/posts?q=love".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.SEARCH, httpCacheClassFor("https://api.example.test/api/v2/search?q=love".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.SEARCH, httpCacheClassFor("https://api.example.test/api/v2/suggest?q=lo".toHttpUrl(), "GET"))
    }

    @Test
    fun `post play auth panel stream and stats never cache`() {
        listOf(
            "POST" to "/api/v2/play",
            "POST" to "/api/v1/contact",
            "POST" to "/api/v2/account",
            "POST" to "/api/v2/account/favorites",
            "GET" to "/api/v1/app/remote-config",
            "GET" to "/api/v2/account",
            "GET" to "/api/v2/account/entitlement",
            "GET" to "/api/v1/stream?id=abc",
            "GET" to "/api/v2/resolve/abc",
            "GET" to "/api/v1/stats",
            "POST" to "/api/v1/posts",
        ).forEach { (method, path) ->
            assertNull(
                "$method $path must not be cached",
                httpCacheClassFor("https://api.example.test$path".toHttpUrl(), method),
            )
        }
    }

    @Test
    fun `sample prefixed production paths classify the same`() {
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://code-radd.ccwu.cc/sample/api/v1/posts".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://code-radd.ccwu.cc/sample/api/v2/browse".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.BROWSE, httpCacheClassFor("https://code-radd.ccwu.cc/sample/api/v1/posts/70430".toHttpUrl(), "GET"))
        assertEquals(HttpCacheClass.SEARCH, httpCacheClassFor("https://code-radd.ccwu.cc/sample/api/v2/search?q=love".toHttpUrl(), "GET"))
        assertNull(httpCacheClassFor("https://code-radd.ccwu.cc/sample/api/v1/app/remote-config".toHttpUrl(), "GET"))
        assertNull(httpCacheClassFor("https://code-radd.ccwu.cc/sample/api/v2/play".toHttpUrl(), "POST"))
    }

    @Test
    fun `freshness numbers`() {
        assertEquals(300, httpCacheMaxAgeSeconds(HttpCacheClass.BROWSE))
        assertEquals(60, httpCacheMaxAgeSeconds(HttpCacheClass.SEARCH))
        assertEquals(86_400, httpOfflineMaxStaleSeconds(HttpCacheClass.BROWSE))
        assertEquals(3_600, httpOfflineMaxStaleSeconds(HttpCacheClass.SEARCH))
        assertEquals(1_800, httpStaleWindowSeconds(HttpCacheClass.BROWSE))
        assertEquals(300, httpStaleWindowSeconds(HttpCacheClass.SEARCH))
    }

    // ── network interceptor: force max-age when the server sent none ──

    @Test
    fun `network interceptor forces max-age on an unannotated browse response`() {
        val chain = FakeChain("https://api.example.test/api/v1/posts")
        val response = CacheControlNetworkInterceptor().intercept(chain)
        assertEquals("public, max-age=300", response.header("Cache-Control"))
    }

    @Test
    fun `network interceptor forces 60 seconds on a search response`() {
        val chain = FakeChain("https://api.example.test/api/v2/search?q=love")
        val response = CacheControlNetworkInterceptor().intercept(chain)
        assertEquals("public, max-age=60", response.header("Cache-Control"))
    }

    @Test
    fun `network interceptor leaves the server cache headers alone`() {
        val chain = FakeChain(
            "https://api.example.test/api/v1/posts",
            responseHeaders = mapOf("Cache-Control" to "no-store"),
        )
        val response = CacheControlNetworkInterceptor().intercept(chain)
        assertEquals("no-store", response.header("Cache-Control"))
    }

    @Test
    fun `network interceptor caches only 2xx responses`() {
        // Errors/redirects are forced no-store, even when the
        // server annotated them cacheable: a stored 404/500 would
        // serve from disk for the whole stale window.
        for (code in listOf(301, 404, 429, 500)) {
            val chain = FakeChain(
                "https://api.example.test/api/v1/posts",
                responseHeaders = mapOf(
                    "Cache-Control" to "public, max-age=300",
                    "Expires" to "Wed, 09 Jun 2027 10:18:14 GMT",
                ),
                responseCode = code,
            )
            val response = CacheControlNetworkInterceptor().intercept(chain)
            assertEquals("code $code", "no-store", response.header("Cache-Control"))
            assertNull("code $code", response.header("Expires"))
        }
        val created = FakeChain(
            "https://api.example.test/api/v1/posts",
            responseCode = 201,
        )
        assertEquals(
            "public, max-age=300",
            CacheControlNetworkInterceptor().intercept(created)
                .header("Cache-Control"),
        )
    }

    @Test
    fun `network interceptor leaves posts and panel calls alone`() {
        val play = FakeChain("https://api.example.test/api/v2/play", method = "POST")
        assertNull(CacheControlNetworkInterceptor().intercept(play).header("Cache-Control"))
        val config = FakeChain("https://api.example.test/api/v1/app/remote-config")
        assertNull(CacheControlNetworkInterceptor().intercept(config).header("Cache-Control"))
    }

    // ── freshness interceptor: serve stale instead of failing ────────

    @Test
    fun `offline interceptor rewrites a browse get to only-if-cached`() {
        val chain = FakeChain("https://api.example.test/api/v1/posts")
        CacheFreshnessInterceptor(isOffline = { true }).intercept(chain)
        assertEquals(
            "only-if-cached, max-stale=86400",
            chain.capturedRequest?.header("Cache-Control"),
        )
    }

    @Test
    fun `offline interceptor rewrites a search get with the shorter stale window`() {
        val chain = FakeChain("https://api.example.test/api/v2/search?q=love")
        CacheFreshnessInterceptor(isOffline = { true }).intercept(chain)
        assertEquals(
            "only-if-cached, max-stale=3600",
            chain.capturedRequest?.header("Cache-Control"),
        )
    }

    @Test
    fun `online browse get carries the thirty minute stale window`() {
        // Preload + caches (Nov 2026): the client half of
        // stale-while-revalidate — a repeat visit inside the window serves
        // from disk with no round trip. OkHttp 4.12 reads max-stale only
        // from the request, so this header is the mechanism.
        val chain = FakeChain("https://api.example.test/api/v1/posts")
        CacheFreshnessInterceptor(isOffline = { false }).intercept(chain)
        assertEquals("max-stale=1800", chain.capturedRequest?.header("Cache-Control"))
    }

    @Test
    fun `online search get carries the five minute stale window`() {
        val chain = FakeChain("https://api.example.test/api/v2/search?q=love")
        CacheFreshnessInterceptor(isOffline = { false }).intercept(chain)
        assertEquals("max-stale=300", chain.capturedRequest?.header("Cache-Control"))
    }

    @Test
    fun `online request with its own cache control is left alone`() {
        val chain = FakeChain(
            "https://api.example.test/api/v1/posts",
            requestHeaders = mapOf("Cache-Control" to "no-cache"),
        )
        CacheFreshnessInterceptor(isOffline = { false }).intercept(chain)
        assertEquals("no-cache", chain.capturedRequest?.header("Cache-Control"))
    }

    @Test
    fun `offline posts and panel calls pass through untouched`() {
        val play = FakeChain("https://api.example.test/api/v2/play", method = "POST")
        CacheFreshnessInterceptor(isOffline = { true }).intercept(play)
        assertNull(play.capturedRequest?.header("Cache-Control"))
        val config = FakeChain("https://api.example.test/api/v1/app/remote-config")
        CacheFreshnessInterceptor(isOffline = { true }).intercept(config)
        assertNull(config.capturedRequest?.header("Cache-Control"))
    }

    @Test
    fun `online posts and panel calls pass through untouched`() {
        val play = FakeChain("https://api.example.test/api/v2/play", method = "POST")
        CacheFreshnessInterceptor(isOffline = { false }).intercept(play)
        assertNull(play.capturedRequest?.header("Cache-Control"))
        val config = FakeChain("https://api.example.test/api/v1/app/remote-config")
        CacheFreshnessInterceptor(isOffline = { false }).intercept(config)
        assertNull(config.capturedRequest?.header("Cache-Control"))
    }

    /**
     * A minimal [Interceptor.Chain]: captures the request [proceed] receives
     * and answers a canned 200 with the given headers. The timeout and
     * connection methods are never exercised by these interceptors.
     */
    private class FakeChain(
        url: String,
        private val method: String = "GET",
        private val responseHeaders: Map<String, String> = emptyMap(),
        private val requestHeaders: Map<String, String> = emptyMap(),
        private val responseCode: Int = 200,
    ) : Interceptor.Chain {

        private val request = Request.Builder().url(url).apply {
            if (method == "POST") post("".toRequestBody()) else get()
            requestHeaders.forEach { (name, value) -> header(name, value) }
        }.build()
        var capturedRequest: Request? = null
            private set

        override fun request(): Request = request

        override fun proceed(request: Request): Response {
            capturedRequest = request
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(responseCode)
                .message("Status $responseCode")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .apply { responseHeaders.forEach { (name, value) -> header(name, value) } }
                .build()
        }

        override fun connection(): Connection? = null

        override fun call(): Call = throw UnsupportedOperationException()

        override fun connectTimeoutMillis(): Int = 0

        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun readTimeoutMillis(): Int = 0

        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun writeTimeoutMillis(): Int = 0

        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    @Test
    fun `pre flip answer landing after flip is forced no store`() {
        CacheGeneration.current = "gen-a"
        val chain = FakeChain("https://api.example.test/api/v1/posts/70430")
        // Freshness interceptor tags the fetch-start generation.
        var captured: Request? = null
        val tagging = object : Interceptor.Chain by chain {
            override fun proceed(request: Request): Response {
                captured = request
                // Flip while the GET is on the wire.
                CacheGeneration.current = "gen-b"
                return chain.proceed(request)
            }
        }
        CacheFreshnessInterceptor(isOffline = { false }).intercept(tagging)
        val taggedChain = FakeChain("https://api.example.test/api/v1/posts/70430")
        // Drive the network interceptor with the tagged request.
        val response = CacheControlNetworkInterceptor().intercept(
            object : Interceptor.Chain by taggedChain {
                override fun request(): Request = captured!!
            })
        assertEquals("no-store", response.header("Cache-Control"))
        CacheGeneration.current = null
    }

    @Test
    fun `purging forces no cache and play config stay uncacheable`() {
        CacheGeneration.current = "gen-b"
        CacheGeneration.purging.set(true)
        val chain = FakeChain("https://api.example.test/api/v1/posts")
        CacheFreshnessInterceptor(isOffline = { true }).intercept(chain)
        assertEquals("no-cache", chain.capturedRequest?.header("Cache-Control"))
        val play = FakeChain("https://api.example.test/api/v2/play", method = "POST")
        CacheFreshnessInterceptor(isOffline = { false }).intercept(play)
        assertNull(play.capturedRequest?.header("Cache-Control"))
        val config = FakeChain("https://api.example.test/api/v1/app/remote-config")
        CacheFreshnessInterceptor(isOffline = { false }).intercept(config)
        assertNull(config.capturedRequest?.header("Cache-Control"))
        CacheGeneration.purging.set(false)
        CacheGeneration.current = null
    }
}
