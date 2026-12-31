package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fillu/Vidly v1 decode parity with checker fillu_v1 (89904c3). */
class FilluV1Parity20261225Test {

    private class Fake(
        val handler: suspend (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
            handler(request)
    }

    @Test
    fun `fillu v1 payload decodes to stream url`() = runBlocking {
        val payload =
            "v1.AAECAwQFBgcICQoLSDEMpYMIR9xW_zfR5A_PcPBea6W1soAjxbpgxstm1wtgQg7lTSHr81WVLjOhIxA8nQYhazR9bQrr3vJ3OGslVaVyvlhmYWJ41TG5m2e_bRPYTC1UNvIhyHVyOQ"
        val recipe = WireRecipe(
            recipeId = "fillu-test", recipeVersion = 1, rank = 1,
            host = "fillu", band = "1080p", protocol = "progressive",
            provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(
                    type = "get", url = "https://example.invalid/api",
                    out = "api",
                ),
                WireRecipeStep(
                    type = "decode", from = "api.body",
                    encoding = "fillu_v1", out = "decoded",
                ),
                WireRecipeStep(
                    type = "extract", from = "decoded.body",
                    pattern = "(https://[^\"]+\\.mp4)",
                    out = "file_url",
                ),
            ),
        )
        assertTrue(recipe.validate() == null)
        val minted = (RecipeEngine().mint(
            recipe,
            Fake { RecipeHttpResponse(200, emptyMap(), payload) },
        ) as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.mp4", minted.fileUrl)
    }

    @Test
    fun `fillu v1 payload wrapped in json and page text decodes`() =
        runBlocking {
            // Real shape (31 Dec 2026 host-results JSON): the
            // sources API wraps the payload in JSON and the
            // embed page carries it inside HTML. Requiring the
            // whole body to start with v1. failed both.
            val payload =
                "v1.AAECAwQFBgcICQoLSDEMpYMIR9xW_zfR5A_PcPBea6W1soAjxbpgxstm1wtgQg7lTSHr81WVLjOhIxA8nQYhazR9bQrr3vJ3OGslVaVyvlhmYWJ41TG5m2e_bRPYTC1UNvIhyHVyOQ"
            val recipe = WireRecipe(
                recipeId = "fillu-wrapped", recipeVersion = 1,
                rank = 1, host = "fillu", band = "1080p",
                protocol = "progressive",
                provenAt = 1_000_000L,
                recipeTtlSeconds = 86_400L,
                mintTtlSeconds = 300L,
                steps = listOf(
                    WireRecipeStep(
                        type = "get",
                        url = "https://example.invalid/api",
                        out = "api",
                    ),
                    WireRecipeStep(
                        type = "decode", from = "api.body",
                        encoding = "fillu_v1", out = "decoded",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "decoded.body",
                        pattern = "(https://[^\"]+\\.mp4)",
                        out = "file_url",
                    ),
                ),
            )
            assertTrue(recipe.validate() == null)
            val wrapped = "<html><script>var x=" +
                "{\"data\":\"" + payload + "\"};" +
                "</script></html>"
            val minted = (RecipeEngine().mint(
                recipe,
                Fake {
                    RecipeHttpResponse(200, emptyMap(), wrapped)
                },
            ) as RecipeOutcome.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/v.mp4",
                minted.fileUrl,
            )
        }
}
