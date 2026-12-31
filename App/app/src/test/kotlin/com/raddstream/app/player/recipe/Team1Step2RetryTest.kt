package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team1 409/step2 (31 Dec 2026): todayfiles + gd_mirror both
 * died download extract_failed step=2 http=0 and play then
 * loaded the legacy door plan-less (409, fixed separately in
 * 934b6db). Served shapes: todayfiles mint GET follow=false ->
 * extract Location (200 countdown/error body = no Location);
 * gd api GET -> extract slug (200 error body = no fileslug).
 * Generic engine rules only — no host name or domain logic.
 */
class Team1Step2RetryTest {

    private class Fake(
        val handler: suspend (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        val requests = ArrayList<RecipeHttpRequest>()
        val asked: List<String> get() = requests.map { it.url }
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            requests += request
            return handler(request)
        }
    }

    private fun seedMintRecipe() = WireRecipe(
        recipeId = "team1-seed", recipeVersion = 1, rank = 1,
        host = "example", band = "720p",
        bandTruth = "seed_unproven", protocol = "progressive",
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        qualityOptions = listOf(
            WireQualityOption(
                band = "720p", seedOnly = true,
                qualityTruth = "seed_unproven", tracksUnknown = true,
            ),
        ),
        steps = listOf(
            WireRecipeStep(
                type = "get",
                url = "https://example.invalid/dl?t=\${band}",
                out = "mint", followRedirects = false,
                expectStatus = listOf(301, 302, 303, 307, 308),
            ),
            WireRecipeStep(
                type = "extract", from = "mint.headers.Location",
                pattern = "(https?://\\S+)", out = "file_url",
            ),
        ),
    )

    @Test
    fun `exact 480 seed retry asks 540 category tier`() = runBlocking {
        val transport = Fake { req ->
            if (req.url.contains("t=540p")) {
                RecipeHttpResponse(
                    302,
                    mapOf("Location" to listOf(
                        "https://files.example.invalid/v540.mp4",
                    )),
                    "",
                )
            } else {
                RecipeHttpResponse(404, emptyMap(), "no tier")
            }
        }
        val minted = (RecipeEngine().mint(
            seedMintRecipe(), transport,
            band = "480p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals("540p", minted.band)
        assertTrue(transport.asked.none { it.contains("t=720p") })
        assertTrue(transport.asked.none { it.contains("t=1080p") })
    }

    @Test
    fun `countdown body without location rewalks once and mints`() = runBlocking {
        var mintCalls = 0
        val transport = Fake { req ->
            mintCalls++
            if (mintCalls == 1) {
                RecipeHttpResponse(
                    200, emptyMap(), "{\"countdown\":0}",
                )
            } else {
                RecipeHttpResponse(
                    302,
                    mapOf("Location" to listOf(
                        "https://files.example.invalid/v720.mp4",
                    )),
                    "",
                )
            }
        }
        val minted = (RecipeEngine().mint(
            seedMintRecipe(), transport,
            band = "720p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals(
            "https://files.example.invalid/v720.mp4", minted.fileUrl,
        )
        assertEquals(2, mintCalls)
    }

    @Test
    fun `early slug extract miss rewalks once and mints`() = runBlocking {
        var apiCalls = 0
        val recipe = seedMintRecipe().copy(
            bandTruth = "manifest_proven",
            qualityOptions = listOf(
                WireQualityOption(band = "480p", exactHeight = 540),
            ),
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/api?id=abc",
                    out = "api", expectStatus = listOf(200),
                ),
                WireRecipeStep(
                    type = "extract", from = "api.body",
                    pattern = "\"fileslug\"\\s*:\\s*\"([^\"]+)\"",
                    out = "slug",
                ),
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/dl?s=\${slug}&t=\${band}",
                    out = "page",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.mp4)",
                    out = "file_url",
                ),
            ),
        )
        val transport = Fake { req ->
            when {
                req.url.contains("/api") -> {
                    apiCalls++
                    if (apiCalls == 1) {
                        RecipeHttpResponse(
                            200, emptyMap(), "{\"error\":\"busy\"}",
                        )
                    } else {
                        RecipeHttpResponse(
                            200, emptyMap(),
                            "{\"fileslug\":\"abc123\"}",
                        )
                    }
                }
                else -> RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v540.mp4",
                )
            }
        }
        val minted = (RecipeEngine().mint(
            recipe, transport, band = "480p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals(
            "https://files.example.invalid/v540.mp4", minted.fileUrl,
        )
        assertEquals(2, apiCalls)
    }

    @Test
    fun `slug extract never scavenges a media url`() = runBlocking {
        val recipe = seedMintRecipe().copy(
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/api?id=abc",
                    out = "api", expectStatus = listOf(200),
                ),
                WireRecipeStep(
                    type = "extract", from = "api.body",
                    pattern = "\"fileslug\"\\s*:\\s*\"([^\"]+)\"",
                    out = "slug",
                ),
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/dl?s=\${slug}",
                    out = "page",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.mp4)",
                    out = "file_url",
                ),
            ),
        )
        val transport = Fake {
            RecipeHttpResponse(
                200, emptyMap(),
                "{\"poster\":\"https://files.example.invalid/p.mp4\"}",
            )
        }
        val outcome = RecipeEngine().mint(
            recipe, transport, band = "720p", exactBand = true,
        )
        assertTrue(outcome is RecipeOutcome.Failed)
        assertTrue(transport.asked.none { it.contains("/dl?") })
    }
}
