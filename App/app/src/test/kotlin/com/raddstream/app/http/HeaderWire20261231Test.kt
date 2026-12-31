package com.raddstream.app.http

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipeEngine
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeHttpResponse
import com.raddstream.app.player.recipe.RecipeOutcome
import com.raddstream.app.player.recipe.RecipeTransport
import com.raddstream.app.player.recipe.sanitizeRecipeHeaders
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026 header audit (all hosts): the removal contract
 * held in merge/correction, but the wire refilled it.
 * OkHttp Bridge overwrites a manual Cookie with the jar value
 * and refills an absent User-Agent; Brand defaults refilled a
 * removed UA; recipe-level removal was lost in final output;
 * Referrer removal refilled Referer; same-site legs were
 * labelled cross-site. Each case pins one flaw; CI rerun probe.
 */
class HeaderWire20261231Test {

    @Test
    fun `referrer removal suppresses referer and origin fill`() {
        val out = HttpHeaders.correctedMediaHeaders(
            mapOf("Referrer" to "", "User-Agent" to "UA"),
            "https://cdn.example.invalid/v.mp4",
        )
        val wire = HttpHeaders.sanitize(out)
        assertFalse(wire.keys.any { it.equals("Referer", true) })
        assertFalse(wire.keys.any { it.equals("Origin", true) })
    }

    @Test
    fun `sec fetch site same-site for subdomain leg`() {
        val out = HttpHeaders.correctedMediaHeaders(
            mapOf("Referer" to "https://bridge.example.invalid/"),
            "https://cdn.example.invalid/v.mp4",
        )
        assertEquals("same-site", out["Sec-Fetch-Site"])
        assertEquals(
            "same-origin",
            HttpHeaders.secFetchSite(
                "https://cdn.example.invalid/",
                "https://cdn.example.invalid/v.mp4",
            ),
        )
        // Sibling subdomains share a registrable domain, so a
        // browser sends same-site; only a different registrable
        // domain is cross-site.
        assertEquals(
            "same-site",
            HttpHeaders.secFetchSite(
                "https://other.example.invalid/",
                "https://cdn.example.invalid/v.mp4",
            ),
        )
        assertEquals(
            "cross-site",
            HttpHeaders.secFetchSite(
                "https://other.example.org/",
                "https://cdn.example.invalid/v.mp4",
            ),
        )
    }

    @Test
    fun `origin keeps ipv6 brackets`() {
        assertEquals(
            "https://[::1]:8443",
            HttpHeaders.originOfUrl("https://[::1]:8443/v.mp4"),
        )
    }

    @Test
    fun `strip sensitive keeps cookie removal marker`() {
        val out = HttpHeaders.stripSensitive(
            mapOf(
                "Cookie" to "", "Authorization" to "Bearer x",
                "Referer" to "https://bridge.example.invalid/",
            ),
        )
        assertEquals("", out["Cookie"])
        assertNull(out["Authorization"])
    }

    @Test
    fun `apply per item removed ua and cookie carry markers`() {
        val request = Request.Builder()
            .url("https://cdn.example.invalid/v.mp4")
            .header("User-Agent", "BrandUA")
            .applyPerItemHeaders(
                mapOf("User-Agent" to "", "Cookie" to ""),
                "https://cdn.example.invalid/v.mp4",
            )
            .build()
        // Empty, not Brand: Bridge must not refill, guard strips.
        assertEquals("", request.header("User-Agent"))
        assertNull(request.header("Cookie"))
        assertEquals(
            "cookie,user-agent",
            request.header(REMOVED_HEADERS_HEADER)
                ?.split(',')?.sorted()?.joinToString(","),
        )
    }

    @Test
    fun `apply per item explicit cookie carries marker`() {
        val request = Request.Builder()
            .url("https://cdn.example.invalid/v.mp4")
            .applyPerItemHeaders(
                mapOf("Cookie" to "mine=1"),
                "https://cdn.example.invalid/v.mp4",
            )
            .build()
        assertEquals("mine=1", request.header("Cookie"))
        assertEquals("mine=1", request.header(EXPLICIT_COOKIE_HEADER))
    }

    private class FakeChain(
        private val request: Request,
        private val call: Call,
    ) : Interceptor.Chain {
        var captured: Request? = null
        override fun request(): Request = request
        override fun proceed(request: Request): Response {
            captured = request
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }
        override fun connection(): Connection? = null
        override fun call(): Call = call
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(
            timeout: Int, unit: TimeUnit,
        ): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(
            timeout: Int, unit: TimeUnit,
        ): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(
            timeout: Int, unit: TimeUnit,
        ): Interceptor.Chain = this
    }

    private fun guardRun(
        guard: SensitiveRedirectGuard,
        call: Call,
        request: Request,
    ): Request {
        val chain = FakeChain(request, call)
        guard.intercept(chain)
        return chain.captured!!
    }

    @Test
    fun `guard restores explicit cookie over jar and strips markers`() {
        val client = OkHttpClient()
        val guard = SensitiveRedirectGuard(UrlHeaderRegistry())
        // Shape after Bridge: jar cookie overwrote the explicit
        // one, markers still present.
        val request = Request.Builder()
            .url("https://cdn.example.invalid/v.mp4")
            .header("Cookie", "jar=stale")
            .header(EXPLICIT_COOKIE_HEADER, "mine=1")
            .build()
        val out = guardRun(guard, client.newCall(request), request)
        assertEquals("mine=1", out.header("Cookie"))
        assertNull(out.header(EXPLICIT_COOKIE_HEADER))
        assertNull(out.header(REMOVED_HEADERS_HEADER))
    }

    @Test
    fun `guard strips removed cookie and ua after refill`() {
        val client = OkHttpClient()
        val guard = SensitiveRedirectGuard(UrlHeaderRegistry())
        val request = Request.Builder()
            .url("https://cdn.example.invalid/v.mp4")
            .header("Cookie", "jar=stale")
            .header("User-Agent", "okhttp/4.12.0")
            .header(REMOVED_HEADERS_HEADER, "cookie,user-agent")
            .build()
        val out = guardRun(guard, client.newCall(request), request)
        assertNull(out.header("Cookie"))
        assertNull(out.header("User-Agent"))
        assertNull(out.header(REMOVED_HEADERS_HEADER))
    }

    @Test
    fun `guard cross host strips explicit keeps target jar`() {
        val client = OkHttpClient()
        val guard = SensitiveRedirectGuard(UrlHeaderRegistry())
        val first = Request.Builder()
            .url("https://cdn.example.invalid/v.mp4")
            .header("Cookie", "jar=stale")
            .header(EXPLICIT_COOKIE_HEADER, "mine=1")
            .build()
        val call = client.newCall(first)
        guardRun(guard, call, first)
        // Redirect hop: Bridge set target jar cookie, explicit
        // marker still rides the user request.
        val hop = Request.Builder()
            .url("https://other.example.invalid/v.mp4")
            .header("Cookie", "target=jar")
            .header(EXPLICIT_COOKIE_HEADER, "mine=1")
            .header("Authorization", "Bearer x")
            .build()
        val out = guardRun(guard, call, hop)
        assertEquals("target=jar", out.header("Cookie"))
        assertNull(out.header("Authorization"))
        assertNull(out.header(EXPLICIT_COOKIE_HEADER))
    }

    @Test
    fun `cookie store trailing dot ip domain and max age overflow`() {
        val store = CookieSessionStore(nowMillis = { 1_000L })
        store.storeFromSetCookie(
            "https://host.example.invalid/",
            listOf("sess=abc; Max-Age=3600"),
        )
        assertEquals(
            "sess=abc",
            store.cookiesFor("https://host.example.invalid./x"),
        )
        // Domain=0.1 must not ride an IP host by suffix.
        store.storeFromSetCookie(
            "https://127.0.0.1/",
            listOf("evil=1; Domain=0.1; Max-Age=3600"),
        )
        assertNull(store.cookiesFor("https://127.0.0.1/x"))
        // Huge Max-Age caps, never wraps into deletion.
        store.storeFromSetCookie(
            "https://host.example.invalid/",
            listOf("big=1; Max-Age=999999999999999999"),
        )
        assertTrue(
            store.cookiesFor("https://host.example.invalid/x")
                .orEmpty().contains("big=1"),
        )
    }

    @Test
    fun `referrer spelling validates and normalizes`() {
        assertEquals(
            mapOf("Referer" to "https://bridge.example.invalid/"),
            sanitizeRecipeHeaders(
                mapOf("Referrer" to "https://bridge.example.invalid/"),
            ),
        )
        assertEquals(
            mapOf("Referer" to ""),
            sanitizeRecipeHeaders(mapOf("Referrer" to "")),
        )
    }

    @Test
    fun `recipe level referer removal reaches minted headers`() =
        runBlocking {
            val recipe = WireRecipe(
                recipeId = "recipe-removal", recipeVersion = 1,
                rank = 1, provenAt = 1_000_000L,
                recipeTtlSeconds = 86_400L, mintTtlSeconds = 300L,
                headers = linkedMapOf(
                    "Referer" to "",
                    "Origin" to "https://bridge.example.invalid",
                    "User-Agent" to "UA",
                ),
                outputHeaders = emptyMap(),
                steps = listOf(
                    WireRecipeStep(
                        type = "get",
                        url = "https://bridge.example.invalid/v",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "https://[^ ]+", out = "file_url",
                    ),
                ),
            )
            assertEquals(null, recipe.validate())
            val transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse = RecipeHttpResponse(
                    200, emptyMap(),
                    "https://cdn.example.invalid/v.mp4",
                )
            }
            val minted = (RecipeEngine().mint(recipe, transport)
                as RecipeOutcome.Minted).minted
            assertEquals("", minted.headers["Referer"])
            assertFalse(
                HttpHeaders.sanitize(minted.headers).keys
                    .any { it.equals("Referer", true) },
            )
            assertEquals(
                "https://bridge.example.invalid",
                minted.headers["Origin"],
            )
        }
}
