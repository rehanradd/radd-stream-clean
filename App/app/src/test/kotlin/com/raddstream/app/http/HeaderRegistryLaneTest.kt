package com.raddstream.app.http

import com.raddstream.app.brand.Brand
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipeEngine
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeHttpResponse
import com.raddstream.app.player.recipe.RecipeOutcome
import com.raddstream.app.player.recipe.RecipeTransport
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Header registry lane (24 Dec 2026): owner — many videos, only one
 * played. Identity must ride every request shape: HLS master/variant/
 * audio/subtitle legs, segments in sub-directories, scheme upgrade,
 * redirect to a new host (cookies), progressive range reopen, preload,
 * keep manager and download. Wrong-copy headers must never ride.
 */
class HeaderRegistryLaneTest {

    private val ref = mapOf("Referer" to "https://bridge.example/")

    @Test
    fun `registry resolves variant and audio legs under the manifest directory`() {
        val registry = UrlHeaderRegistry()
        registry.register("https://cdn.example/hls/title/master.m3u8?tok=1", ref)
        assertEquals(ref, registry.resolve("https://cdn.example/hls/title/720/index.m3u8"))
        assertEquals(ref, registry.resolve("https://cdn.example/hls/title/720/seg_001.ts"))
        assertEquals(ref, registry.resolve("https://cdn.example/hls/title/audio/en/index.m3u8"))
        assertEquals(ref, registry.resolve("https://cdn.example/hls/title/subs/en.vtt"))
    }

    @Test
    fun `registry resolves scheme upgrade and host case`() {
        val registry = UrlHeaderRegistry()
        registry.register("http://CDN.example/hls/title/master.m3u8", ref)
        assertEquals(ref, registry.resolve("https://cdn.example/hls/title/seg_001.ts"))
    }

    @Test
    fun `registry ambiguous same directory never guesses a copy`() {
        val registry = UrlHeaderRegistry()
        registry.register(
            "https://api.example/api/v1/stream?id=keep1",
            mapOf("Referer" to "https://one.example/"),
        )
        registry.register(
            "https://api.example/api/v1/stream?id=keep2",
            mapOf("Referer" to "https://two.example/"),
        )
        // Exact manifest still resolves its own copy.
        assertEquals(
            "https://two.example/",
            registry.resolve("https://api.example/api/v1/stream?id=keep2")["Referer"],
        )
        // A bare same-directory guess would pick a random copy: refuse.
        assertTrue(registry.resolve("https://api.example/api/v1/segment.ts").isEmpty())
    }

    @Test
    fun `registry longest directory prefix wins over a shorter one`() {
        val registry = UrlHeaderRegistry()
        registry.register("https://cdn.example/hls/master.m3u8", mapOf("Referer" to "https://short/"))
        registry.register(
            "https://cdn.example/hls/title/master.m3u8",
            mapOf("Referer" to "https://long/"),
        )
        assertEquals(
            "https://long/",
            registry.resolve("https://cdn.example/hls/title/720/seg.ts")["Referer"],
        )
    }

    @Test
    fun `registry never guesses across hosts`() {
        val registry = UrlHeaderRegistry()
        registry.register("https://cdn.example/hls/title/master.m3u8", ref)
        assertTrue(registry.resolve("https://other.example/hls/title/seg.ts").isEmpty())
    }

    @Test
    fun `cookie jar saves per host and loads for the redirect target host`() {
        val store = CookieSessionStore(nowMillis = { 1_000L })
        val jar = SessionCookieJar(store)
        jar.saveFromResponse(
            "https://cdn.example/hls/master.m3u8".toHttpUrl(),
            listOf(
                okhttp3.Cookie.Builder().name("sess").value("abc")
                    .domain("cdn.example").path("/").build(),
            ),
        )
        val loaded = jar.loadForRequest("https://cdn.example/hls/seg.ts".toHttpUrl())
        assertEquals(listOf("sess=abc"), loaded.map { "${it.name}=${it.value}" })
        assertTrue(jar.loadForRequest("https://other.example/seg.ts".toHttpUrl()).isEmpty())
    }

    @Test
    fun `applyPerItemHeaders defaults brand UA and leaves cookie to the jar`() {
        val store = CookieSessionStore(nowMillis = { 1_000L })
        store.storeFromSetCookie("https://cdn.example/", listOf("sess=abc; Max-Age=3600"))
        val request = Request.Builder().url("https://cdn.example/seg.ts")
            .applyPerItemHeaders(ref, "https://cdn.example/seg.ts", store)
            .build()
        assertEquals(Brand.userAgent, request.header("User-Agent"))
        assertEquals("https://bridge.example/", request.header("Referer"))
        // A manual Cookie header suppresses OkHttp's jar on redirects, so
        // the session cookie must ride the jar, never a baked header.
        assertNull(request.header("Cookie"))

        val own = Request.Builder().url("https://cdn.example/seg.ts")
            .applyPerItemHeaders(
                mapOf("User-Agent" to "Mozilla/5.0 Chrome/126"),
                "https://cdn.example/seg.ts",
                store,
            )
            .build()
        assertEquals("Mozilla/5.0 Chrome/126", own.header("User-Agent"))
    }

    @Test
    fun `media resolver registry copy wins over the active rendition`() {
        val registry = UrlHeaderRegistry()
        registry.register(
            "https://cdn.example/hls/next/master.m3u8",
            mapOf("Referer" to "https://next.example/"),
        )
        val resolved = MediaHeaderResolver.resolve(
            uri = "https://cdn.example/hls/next/720/seg.ts",
            activePlayUrl = "https://cdn.example/hls/current/master.m3u8",
            activeProtocol = "hls",
            activeHeaders = mapOf("Referer" to "https://current.example/"),
            registry = registry,
        )
        assertEquals("https://next.example/", resolved["Referer"])
    }

    @Test
    fun `media resolver hls segments on any host carry active identity`() {
        val resolved = MediaHeaderResolver.resolve(
            uri = "https://segments.other.example/a/b/seg_001.ts",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "hls",
            activeHeaders = ref,
            registry = UrlHeaderRegistry(),
        )
        assertEquals(ref["Referer"], resolved["Referer"])
    }

    @Test
    fun `media resolver progressive range reopen same host carries identity`() {
        val resolved = MediaHeaderResolver.resolve(
            uri = "https://api.example/api/v1/stream?id=h1",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "progressive",
            activeHeaders = ref,
            registry = UrlHeaderRegistry(),
        )
        assertEquals(ref["Referer"], resolved["Referer"])
    }

    @Test
    fun `media resolver progressive cross host media carries identity, secrets strip`() {
        // Batch E: an unregistered cross-host media leg keeps the
        // identity a CDN gate reads, but Cookie/Authorization
        // minted for the play host never leak to it. A registered
        // leg keeps its secrets (pinned in the extensionless test).
        val identity = mapOf(
            "Referer" to "https://bridge.example/",
            "user-agent" to "Mozilla/5.0 Chrome/126",
            "Origin" to "https://bridge.example",
            "Cookie" to "sess=example",
            "Authorization" to "Bearer example",
        )
        val resolved = MediaHeaderResolver.resolve(
            uri = "https://live.other.example/channel/index.m3u8",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "progressive",
            activeHeaders = identity,
            registry = UrlHeaderRegistry(),
        )
        assertTrue(resolved.entries.containsAll(mapOf(
            "Referer" to "https://bridge.example/",
            "user-agent" to "Mozilla/5.0 Chrome/126",
            "Origin" to "https://bridge.example",
        ).entries))
        assertNull(resolved["Cookie"]); assertNull(resolved["Authorization"])
        // A non-media, non-subtitle cross-host request is not a leg
        // of this copy: identity only there.
        val other = MediaHeaderResolver.resolve(
            uri = "https://other.example/page.html",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "progressive",
            activeHeaders = identity,
            registry = UrlHeaderRegistry(),
        )
        // Non-leg cross-host: only Referer/UA/Origin identity
        // (plus correction Sec-Fetch), never secrets.
        assertEquals("https://bridge.example/", other["Referer"])
        assertNull(other["Cookie"]); assertNull(other["Authorization"])
        val subtitle = MediaHeaderResolver.resolve(
            uri = "https://subs.other.example/en.vtt",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "progressive",
            activeHeaders = ref,
            registry = UrlHeaderRegistry(),
        )
        assertEquals(ref["Referer"], subtitle["Referer"])
    }

    @Test
    fun `media resolver extensionless cross host leg strips secrets, registered leg keeps them`() {
        val identity = mapOf(
            "Referer" to "https://bridge.example/",
            "Cookie" to "sess=example",
            "Authorization" to "Bearer example",
        )
        val resolved = MediaHeaderResolver.resolve(
            uri = "https://cdn.other.example/watch/abc123token",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "progressive",
            activeHeaders = identity,
            registry = UrlHeaderRegistry(),
        )
        // Unregistered extensionless leg: identity rides, the
        // secret does not (the earlier blanket leak is closed).
        assertEquals("https://bridge.example/", resolved["Referer"])
        assertNull(resolved["Cookie"]); assertNull(resolved["Authorization"])
        // Registered other copy still wins over active headers.
        val registry = UrlHeaderRegistry()
        registry.register(
            "https://cdn.other.example/watch/abc123token",
            mapOf("Referer" to "https://other.example/"),
        )
        val registered = MediaHeaderResolver.resolve(
            uri = "https://cdn.other.example/watch/abc123token",
            activePlayUrl = "https://api.example/api/v1/stream?id=h1",
            activeProtocol = "progressive",
            activeHeaders = identity,
            registry = registry,
        )
        assertEquals("https://other.example/", registered["Referer"])
        // The same leg exact-registered WITH its own secrets
        // keeps them: registration is the copy proof.
        val proven = UrlHeaderRegistry()
        proven.register("https://cdn.other.example/watch/abc123token", identity)
        assertTrue(
            MediaHeaderResolver.resolve(
                uri = "https://cdn.other.example/watch/abc123token",
                activePlayUrl = "https://api.example/api/v1/stream?id=h1",
                activeProtocol = "progressive",
                activeHeaders = mapOf("Referer" to "https://stale.example/"),
                registry = proven,
            ).entries.containsAll(identity.entries),
        )
    }

    @Test
    fun `mint harvests step cookies and sends them on later steps`() = runBlocking {
        CookieSessionStore.shared.clear()
        UrlHeaderRegistry.shared.clear()
        val seen = ArrayList<RecipeHttpRequest>()
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
                seen += request
                return if (request.url.contains("bridge")) {
                    RecipeHttpResponse(
                        200,
                        mapOf("Set-Cookie" to listOf("sess=mint123; Max-Age=3600; Path=/")),
                        "https://files.example.invalid/v.mp4",
                    )
                } else {
                    RecipeHttpResponse(200, emptyMap(), "ok")
                }
            }
        }
        val recipe = WireRecipe(
            recipeId = "r-cookie",
            recipeVersion = 1,
            provenAt = 1_000_000L,
            recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            headers = mapOf("Referer" to "https://bridge.example.invalid/"),
            steps = listOf(
                WireRecipeStep(
                    type = "get", url = "https://bridge.example.invalid/bridge", out = "page",
                ),
                WireRecipeStep(
                    type = "get", url = "https://bridge.example.invalid/second", out = "page2",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\\s]+", out = "file_url",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(recipe, transport)
        assertTrue(outcome is RecipeOutcome.Minted)
        assertEquals(2, seen.size)
        assertEquals("sess=mint123", seen[1].headers["Cookie"])
        // Session cookie lives in the in-memory jar for the media host
        // domain, never baked into minted headers (those persist).
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertNull(minted.headers["Cookie"])
        // Minted URL is registered so player/keep/download resolve the
        // same identity even when the active index races.
        assertTrue(
            UrlHeaderRegistry.shared.resolve("https://files.example.invalid/v.mp4")
                .entries.containsAll(minted.headers.entries),
        )
        CookieSessionStore.shared.clear()
        UrlHeaderRegistry.shared.clear()
    }

    @Test
    fun `mint redirect 302 after POST becomes GET without body`() = runBlocking {
        val seen = ArrayList<RecipeHttpRequest>()
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
                seen += request
                return if (seen.size == 1) {
                    RecipeHttpResponse(
                        302,
                        mapOf("Location" to listOf("https://bridge.example.invalid/landed")),
                        "",
                    )
                } else {
                    RecipeHttpResponse(200, emptyMap(), "https://files.example.invalid/v.mp4")
                }
            }
        }
        val recipe = WireRecipe(
            recipeId = "r-redirect",
            recipeVersion = 1,
            provenAt = 1_000_000L,
            recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(
                    type = "post", url = "https://bridge.example.invalid/submit", out = "page",
                    fields = mapOf("a" to "1"),
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\\s]+", out = "file_url",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(recipe, transport)
        assertTrue(outcome is RecipeOutcome.Minted)
        assertEquals(2, seen.size)
        assertEquals("POST", seen[0].method)
        assertEquals("GET", seen[1].method)
        assertNull(seen[1].formFields)
    }
}
