package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3864 recipe gaps: Filepress JSON POST, V-Cloud base64 decode,
 * >6 steps — allowlisted, capped, no cookie/auth/key, kill switch.
 */
class RecipeExtended3864Test {

    private fun recipe(
        steps: List<WireRecipeStep>,
        headers: Map<String, String> = emptyMap(),
        enabled: Boolean? = null,
    ) = WireRecipe(
        recipeId = "r-3864",
        recipeVersion = 1,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        headers = headers,
        steps = steps,
        enabled = enabled,
    )

    private class FakeTransport(
        private val handler: (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        val requests = ArrayList<RecipeHttpRequest>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            requests += request
            return handler(request)
        }
    }

    private fun ok(body: String) = RecipeHttpResponse(200, emptyMap(), body)

    @Test
    fun `filepress two json posts mint the file url`() = runBlocking {
        val transport = FakeTransport { req ->
            when {
                req.jsonBody?.contains("abc123") == true ->
                    ok("""{"status":true,"data":"tok-9"}""")
                req.jsonBody?.contains("tok-9") == true ->
                    ok("""{"status":true,"data":["https://cdn.example.invalid/v.mp4"]}""")
                else -> RecipeHttpResponse(404, emptyMap(), "no")
            }
        }
        val outcome = RecipeEngine(clock = { 1L }).mint(
            recipe(
                listOf(
                    WireRecipeStep(
                        type = "post", url = "https://new3.example.invalid/api/download",
                        contentType = "json",
                        body = """{"id":"abc123","method":"direct","captchaValue":null}""",
                        out = "first",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "first.body",
                        pattern = """"data"\s*:\s*"([^"]+)"""", out = "token",
                    ),
                    WireRecipeStep(
                        type = "post", url = "https://new3.example.invalid/api/download2",
                        contentType = "json",
                        body = """{"id":"${'$'}{token}","method":"direct","captchaValue":null}""",
                        out = "second",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "second.body",
                        pattern = """https://[^"]+\.mp4""", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.mp4", minted.fileUrl)
        // JSON actually sent as JSON body, never form fields.
        assertTrue(transport.requests.all { it.jsonBody != null && it.formFields == null })
        assertTrue(transport.requests[1].jsonBody!!.contains("tok-9"))
    }

    @Test
    fun `vcloud base64 link decodes past six steps`() = runBlocking {
        val fileUrl = "https://cdn.example.invalid/movie.mkv?sig=1"
        val encoded = Base64.getEncoder().encodeToString(fileUrl.toByteArray())
        val transport = FakeTransport { req ->
            when {
                req.url.contains("/d/xyz") -> ok("""<a href="/go?link=$encoded">go</a>""")
                else -> RecipeHttpResponse(404, emptyMap(), "no")
            }
        }
        // 8 steps: get, extract, decode, extract, delay-free filler
        // extracts — the >6 shape the old cap refused.
        val outcome = RecipeEngine(clock = { 1L }).mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://vcloud.example.invalid/d/xyz", out = "page"),
                    WireRecipeStep(type = "extract", from = "page.body", pattern = """link=([A-Za-z0-9+/=]+)""", out = "enc"),
                    WireRecipeStep(type = "decode", from = "enc.body", encoding = "base64", out = "decoded"),
                    WireRecipeStep(type = "extract", from = "decoded.body", pattern = """(https://\S+)""", out = "step4"),
                    WireRecipeStep(type = "extract", from = "step4.body", pattern = """(https://\S+)""", out = "step5"),
                    WireRecipeStep(type = "extract", from = "step5.body", pattern = """(https://\S+)""", out = "step6"),
                    WireRecipeStep(type = "extract", from = "step6.body", pattern = """(https://\S+)""", out = "step7"),
                    WireRecipeStep(type = "extract", from = "step7.body", pattern = """(https://\S+)""", out = "file_url"),
                ),
            ),
            transport,
        )
        assertEquals(fileUrl, (outcome as RecipeOutcome.Minted).minted.fileUrl)
    }

    @Test
    fun `kill switch refuses extended and disabled recipes`() = runBlocking {
        val extended = recipe(
            listOf(
                WireRecipeStep(
                    type = "post", url = "https://example.invalid/api",
                    contentType = "json", body = """{"id":"1"}""", out = "page",
                ),
                WireRecipeStep(type = "extract", from = "page.body", pattern = "(https://\\S+)", out = "file_url"),
            ),
        )
        val transport = FakeTransport { ok("https://cdn.example.invalid/v.mp4") }
        val killed = RecipeEngine(flags = RecipeFeatureFlags.LEGACY_ONLY)
            .mint(extended, transport)
        assertTrue(killed is RecipeOutcome.Failed)
        assertEquals(
            RecipeErrorClass.INVALID_RECIPE,
            (killed as RecipeOutcome.Failed).failure.errorClass,
        )
        assertTrue(transport.requests.isEmpty())
        // Server kill switch: enabled=false never executes.
        val disabled = RecipeEngine().mint(
            extended.copy(enabled = false), transport,
        )
        assertTrue(disabled is RecipeOutcome.Failed)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `extended wire fields decode`() {
        val json = """
            {"recipe_id":"r-3864","recipe_version":1,"proven_at":1000000,
             "recipe_ttl_seconds":86400,"mint_ttl_seconds":300,"enabled":true,
             "headers":{"Referer":"https://example.invalid/"},
             "steps":[
               {"step":1,"type":"post","url":"https://example.invalid/api",
                "content_type":"json","body":"{\"id\":\"1\"}","out":"page"},
               {"step":2,"type":"decode","from":"page.body",
                "encoding":"base64","out":"file_url"}]}
        """.trimIndent()
        val decoded = com.google.gson.Gson().fromJson(json, WireRecipe::class.java)
        assertEquals(true, decoded.enabled)
        assertEquals("json", decoded.steps[0].contentType)
        assertEquals("""{"id":"1"}""", decoded.steps[0].body)
        assertEquals("base64", decoded.steps[1].encoding)
        assertNull(decoded.validate())
        assertTrue(WireRecipe.usesExtendedSteps(decoded))
    }

    @Test
    fun `secret headers keys and non allowlisted steps are invalid`() {
        val base = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/p", out = "page"),
            WireRecipeStep(type = "extract", from = "page.body", pattern = "(https://\\S+)", out = "file_url"),
        )
        assertTrue(recipe(base, headers = mapOf("Cookie" to "s=1")).validate() != null)
        assertTrue(recipe(base, headers = mapOf("Authorization" to "Bearer x")).validate() != null)
        assertTrue(recipe(base, headers = mapOf("X-Api-Key" to "k")).validate() != null)
        assertTrue(recipe(base, headers = mapOf("X-Custom-Thing" to "v")).validate() == null)
        assertNull(recipe(base, headers = mapOf("Referer" to "https://example.invalid/")).validate())
        // Secret JSON key, bad content type, bad encoding, unknown type.
        assertTrue(
            recipe(
                listOf(
                    WireRecipeStep(
                        type = "post", url = "https://example.invalid/a",
                        contentType = "json", body = """{"api_key":"k"}""", out = "page",
                    ),
                ),
            ).validate() != null,
        )
        assertTrue(
            recipe(
                listOf(
                    WireRecipeStep(
                        type = "post", url = "https://example.invalid/a",
                        contentType = "xml", body = "<x/>", out = "page",
                    ),
                ),
            ).validate() != null,
        )
        assertTrue(
            recipe(
                listOf(
                    WireRecipeStep(type = "decode", from = "page.body", encoding = "rot13", out = "x"),
                ),
            ).validate() != null,
        )
        assertTrue(
            recipe(listOf(WireRecipeStep(type = "eval", out = "x"))).validate() != null,
        )
        // Caps: oversized JSON body / pattern.
        assertTrue(
            recipe(
                listOf(
                    WireRecipeStep(
                        type = "post", url = "https://example.invalid/a",
                        contentType = "json",
                        body = "{\"id\":\"" + "x".repeat(5000) + "\"}", out = "page",
                    ),
                ),
            ).validate() != null,
        )
    }

    @Test
    fun `json substitution cannot inject keys and decode is strict`() {
        // A value carrying a quote breaks the template parse -> null.
        assertNull(RecipeEngine.canonicalRecipeJsonBody("""{"id":"a"b"}"""))
        assertNull(RecipeEngine.canonicalRecipeJsonBody("""{"a":{"password":"x"}}"""))
        assertEquals(
            """{"id":"abc","captchaValue":null}""",
            RecipeEngine.canonicalRecipeJsonBody("""{"id":"abc","captchaValue":null}"""),
        )
        // Decode: urlsafe, percent-wrapped, garbage, over-cap.
        val url = "https://cdn.example.invalid/v.mp4"
        val urlSafe = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(url.toByteArray())
        assertEquals(url, RecipeEngine.decodeRecipeValue("base64url", urlSafe))
        assertEquals(url, RecipeEngine.decodeRecipeValue("url", "https%3A%2F%2Fcdn.example.invalid%2Fv.mp4"))
        assertNull(RecipeEngine.decodeRecipeValue("base64", "not!!base64"))
        assertNull(RecipeEngine.decodeRecipeValue("base64", "A".repeat(9000)))
        assertNull(RecipeEngine.decodeRecipeValue("eval", url))
        // Secret headers stripped even if validation is bypassed.
        assertEquals(
            mapOf("Referer" to "https://example.invalid/"),
            sanitizeRecipeHeaders(
                mapOf(
                    "Referer" to "https://example.invalid/",
                    "Cookie" to "s=1", "X-Api-Key" to "k",
                ),
            ),
        )
    }
}
