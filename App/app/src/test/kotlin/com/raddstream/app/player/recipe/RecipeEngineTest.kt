package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hybrid recipe engine (spec `hybrid-recipe-wire-spec-20261210.md` §1): the generic engine
 * against a fake transport — no network, no Android. A bridge page, an extract, and a minted
 * file URL; a failure at any step reports the class and the 1-based step.
 */
class RecipeEngineTest {

    private fun recipe(steps: List<WireRecipeStep>) = WireRecipe(
        recipeId = "r-1",
        recipeVersion = 1,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = steps,
    )

    /** A transport that answers canned bodies per URL, recording what it was asked. */
    private class FakeTransport(
        private val answers: Map<String, RecipeHttpResponse>,
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            return answers[request.url]
                ?: RecipeHttpResponse(404, emptyMap(), "not found")
        }
    }

    private fun ok(body: String, headers: Map<String, List<String>> = emptyMap()) =
        RecipeHttpResponse(200, headers, body)

    @Test
    fun `get then extract mints the file url`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("""<a href="https://files.example.invalid/v.mp4">go</a>""")),
        )
        val outcome = RecipeEngine(clock = { 1_000_000L }).mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.mp4", minted.fileUrl)
        assertEquals(1_000_000L, minted.mintedAtMs)
        assertEquals(listOf("https://example.invalid/bridge"), transport.asked)
    }

    @Test
    fun `an extracted value binds into a later step url`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge" to ok("""{"token":"tok-7"}"""),
                "https://example.invalid/encode?token=tok-7" to ok("""{"hls":"https://files.example.invalid/v.m3u8"}"""),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "\"token\":\"([^\"]+)\"", out = "token",
                    ),
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/encode?token=\${token}", out = "enc",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "enc.body",
                        pattern = "\"hls\":\"([^\"]+)\"", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.m3u8", minted.fileUrl)
        assertTrue(transport.asked.contains("https://example.invalid/encode?token=tok-7"))
    }

    @Test
    fun `a pattern that finds nothing fails as extract_failed at that step`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("<html>no link here</html>")),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.EXTRACT_FAILED, failure.errorClass)
        assertEquals(2, failure.failedStep)
    }

    @Test
    fun `an http error fails as http_status with the status`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to RecipeHttpResponse(403, emptyMap(), "forbidden")),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"))),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.HTTP_STATUS, failure.errorClass)
        assertEquals(1, failure.failedStep)
        assertEquals(403, failure.httpStatus)
    }

    @Test
    fun `an invalid recipe fails before any fetch`() = runBlocking {
        val transport = FakeTransport(emptyMap())
        val outcome = RecipeEngine().mint(recipe(emptyList()), transport)
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.INVALID_RECIPE, failure.errorClass)
        assertEquals(0, failure.failedStep)
        assertTrue(transport.asked.isEmpty())
    }

    @Test
    fun `minted headers are output_headers only, recipe and step headers stay mint-scoped`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("https://files.example.invalid/v.mp4")),
        )
        val base = recipe(
            listOf(
                WireRecipeStep(
                    type = "get", url = "https://example.invalid/bridge", out = "page",
                    headers = mapOf("X-Custom" to "step-only"),
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\\s]+", out = "file_url",
                ),
            ),
        ).copy(
            headers = mapOf("Referer" to "https://mint.example.invalid/"),
            outputHeaders = mapOf("Referer" to "https://files.example.invalid/"),
        )
        val minted = (RecipeEngine().mint(base, transport) as RecipeOutcome.Minted).minted
        assertEquals(listOf("https://files.example.invalid/"), minted.headers.values.toList())
    }

    @Test
    fun `a transport throwing a non-io error fails this copy, never crashes`() = runBlocking {
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                throw IllegalArgumentException("bad url")
        }
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"))),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.INVALID_RECIPE, failure.errorClass)
        assertEquals(1, failure.failedStep)
    }

    @Test
    fun `unknown ops fail this copy before any fetch, never crash the title`() = runBlocking {
        for (type in listOf("dispatch", "template", "json_pick", "header_pick", "cookie_pick")) {
            val transport = FakeTransport(emptyMap())
            val outcome = RecipeEngine().mint(
                recipe(listOf(WireRecipeStep(type = type, out = "file_url"))),
                transport,
            )
            val failure = (outcome as RecipeOutcome.Failed).failure
            assertEquals(type, RecipeErrorClass.INVALID_RECIPE, failure.errorClass)
            assertTrue(type, transport.asked.isEmpty())
        }
    }

    @Test
    fun `a malformed minted file_url fails this copy, never reaches player or download`() = runBlocking {
        for (bad in listOf(
            "https://exa mple.invalid/v.mp4",
            "https://",
            "https:///v.mp4",
            "javascript://example.invalid/v.mp4",
        )) {
            val transport = FakeTransport(
                mapOf("https://example.invalid/bridge" to ok(bad)),
            )
            val outcome = RecipeEngine().mint(
                recipe(
                    listOf(
                        WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                        WireRecipeStep(
                            type = "extract", from = "page.body",
                            pattern = "(.+)", out = "file_url",
                        ),
                    ),
                ),
                transport,
            )
            assertTrue(bad, outcome is RecipeOutcome.Failed)
        }
    }

    @Test
    fun `no file_url bound fails as extract_failed`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("plain page, no file")),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"))),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.EXTRACT_FAILED, failure.errorClass)
    }

    @Test
    fun `step retries hint retries transient 503 then mints`() = runBlocking {
        var calls = 0
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
                calls++
                return if (calls < 3) RecipeHttpResponse(503, emptyMap(), "busy")
                else ok("<a href=\"https://files.example.invalid/v.mp4\">go</a>")
            }
        }
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page", retries = 2),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url"),
            )), transport)
        assertTrue(outcome is RecipeOutcome.Minted)
        assertEquals(3, calls)
    }

    @Test
    fun `trailing probe of bound file_url is skipped, mint still succeeds`() = runBlocking {
        // Lane B Stranger Things S1E1: recipe ends get ${file_url}
        // out=probe with no Range. That duplicate fetch must never
        // run (RecipeRunner does the real Range probe); a transport
        // that would fail it still mints.
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge" to ok(
                    "<a href=\"https://files.example.invalid/v.mp4\">go</a>",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url"),
                WireRecipeStep(type = "get", url = "\${file_url}", out = "probe"),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.mp4", minted.fileUrl)
        assertEquals(listOf("https://example.invalid/bridge"), transport.asked)
    }
}
