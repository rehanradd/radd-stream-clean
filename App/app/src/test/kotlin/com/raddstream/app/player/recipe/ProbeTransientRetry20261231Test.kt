package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026 videst Walking Tall download flaw: play PASS 480p,
 * download mint prepare_failed timeout probe_variant_failed_wz8.
 * Reproduced on Frankfurt: a cold variant playlist takes ~15.5 s
 * on first touch (past the 15 s read timeout), then ~0.1 s once
 * warmed. The probe must retry a transient timeout/network leg
 * exactly once instead of killing an alive copy; a leg that
 * times out twice still fails honestly.
 */
class ProbeTransientRetry20261231Test {

    private fun recipe() = WireRecipe(
        recipeId = "r1",
        recipeVersion = 1,
        rank = 1,
        host = "anyhost",
        protocol = "hls",
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
            ),
        ),
    )

    private class ColdVariantTransport(
        private val variantTimeouts: Int,
        private val masterTimeouts: Int = 0,
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        private var variantHits = 0
        private var masterHits = 0
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            return when {
                request.url.contains("bridge") -> RecipeHttpResponse(
                    200, emptyMap(),
                    "<a href=\"https://files.example.invalid/master.m3u8\">",
                )
                request.url.endsWith("master.m3u8") -> {
                    masterHits++
                    if (masterHits <= masterTimeouts) {
                        throw RecipeTimeoutException(IOException("cold master"))
                    }
                    RecipeHttpResponse(
                        200, emptyMap(),
                        "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720\nvariant.m3u8\n",
                    )
                }
                request.url.endsWith("variant.m3u8") -> {
                    variantHits++
                    if (variantHits <= variantTimeouts) {
                        throw RecipeTimeoutException(IOException("cold variant"))
                    }
                    RecipeHttpResponse(200, emptyMap(), "#EXTM3U\nseg1.ts\n")
                }
                request.url.endsWith("seg1.ts") ->
                    RecipeHttpResponse(206, emptyMap(), "x")
                else -> RecipeHttpResponse(404, emptyMap(), "no")
            }
        }
    }

    private fun plan() = RecipePlan(
        recipes = listOf(recipe()),
        serverTimeSeconds = 1_000_100L,
        band = "720p",
    )

    @Test
    fun `cold variant timeout retries once and download mints`() = runBlocking {
        val transport = ColdVariantTransport(variantTimeouts = 1)
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(), protocol = "hls")
        assertEquals(
            "r1",
            (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
        assertEquals(2, transport.asked.count { it.endsWith("variant.m3u8") })
    }

    @Test
    fun `cold master timeout retries once and download mints`() = runBlocking {
        val transport = ColdVariantTransport(variantTimeouts = 0, masterTimeouts = 1)
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(), protocol = "hls")
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
        assertEquals(2, transport.asked.count { it.endsWith("master.m3u8") })
    }

    @Test
    fun `variant timing out twice still fails honestly`() = runBlocking {
        val transport = ColdVariantTransport(variantTimeouts = 2)
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(), protocol = "hls")
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
        assertEquals(2, transport.asked.count { it.endsWith("variant.m3u8") })
    }
}
