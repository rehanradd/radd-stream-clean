package com.raddstream.app.player.recipe

import com.google.gson.Gson
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todayfiles 31 Dec 2026: backend template set step carries its
 * template under JSON key "value"; the wire reader had no such
 * field and the backend frame dropped it, so the served step was
 * empty and every mint died invalid_recipe step=5
 * set_step_without_a_value (play then fell to the legacy stream
 * door and 409d), while the checker, which reads "value", marked
 * the host proven. Pin: value parses, value binds file_url, and
 * an empty set step is skipped, never a mint killer.
 */
class TodayfilesSetValue20261231Test {

    private fun recipe(steps: List<WireRecipeStep>) = WireRecipe(
        recipeId = "r-set-value",
        recipeVersion = 1,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = steps,
    )

    private class FakeTransport(
        private val answers: Map<String, RecipeHttpResponse>,
    ) : RecipeTransport {
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
            answers[request.url] ?: RecipeHttpResponse(404, emptyMap(), "not found")
    }

    @Test
    fun `set step value survives wire parsing`() {
        val json = """{"recipe_id":"r1","recipe_version":1,"proven_at":1000000,""" +
            """"recipe_ttl_seconds":86400,"mint_ttl_seconds":300,"steps":[""" +
            """{"step":5,"type":"set","out":"file_url",""" +
            """"value":"${'$'}{base_url}?b=example.invalid&s=abc"}]}"""
        val parsed = Gson().fromJson(json, WireRecipe::class.java)
        assertEquals(
            "\${base_url}?b=example.invalid&s=abc",
            parsed.steps.orEmpty().first().value,
        )
    }

    @Test
    fun `set value template binds file_url from extracted base`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/link" to RecipeHttpResponse(
                    200, emptyMap(),
                    """{"url":"https://cdn.example.invalid/dl/720p?n=x.mp4&b=h&s=abc"}""",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/link",
                        out = "link_resp",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "link_resp.body",
                        pattern = "\"url\"\\s*:\\s*\"(https?://[^\"]+?)\\?n=",
                        out = "base_url",
                    ),
                    WireRecipeStep(
                        type = "set", out = "file_url",
                        value = "\${base_url}?b=example.invalid&s=abc",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals(
            "https://cdn.example.invalid/dl/720p?b=example.invalid&s=abc",
            minted.fileUrl,
        )
    }

    @Test
    fun `empty set step is skipped and later binder still mints`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge" to RecipeHttpResponse(
                    200, emptyMap(),
                    """<a href="https://files.example.invalid/v.mp4">go</a>""",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "set", out = "file_url"),
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/bridge",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "https://files\\.example\\.invalid/[^\"]+",
                        out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.mp4", minted.fileUrl)
    }

    @Test
    fun `sole empty set step fails honestly not invalid_recipe`() = runBlocking {
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "set", out = "file_url"))),
            FakeTransport(emptyMap()),
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertTrue(failure.errorClass != RecipeErrorClass.INVALID_RECIPE)
        assertEquals("no file_url bound", failure.detail)
    }
}
