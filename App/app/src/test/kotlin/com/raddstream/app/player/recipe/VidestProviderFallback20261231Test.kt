package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Videst provider fallback (31 Dec 2026): the first optional
 * provider binds file_url pre-probe, so a probe 403 used to
 * re-mint the identical recipe, re-bind the same dead provider,
 * and fail the copy with providers 2/3 never tried. The runner
 * must exclude the bound group and probe-validate the next
 * provider, exhausting each group at most once. Owned fixture
 * only (example.invalid); no device/host proof claimed.
 */
class VidestProviderFallback20261231Test {

    /** Three optional get/extract provider groups + probe step,
     *  the expanded videst shape (decode step omitted: grouping
     *  keys on the file_url terminator, not the triple length). */
    private fun chainRecipe(): WireRecipe {
        val steps = ArrayList<WireRecipeStep>()
        for (i in 0..2) {
            steps += WireRecipeStep(
                type = "get",
                url = "https://promox.example.invalid/p$i/movie/1",
                out = "api$i", optional = true,
            )
            steps += WireRecipeStep(
                type = "extract", from = "api$i.body",
                pattern = "https://cdn\\.example\\.invalid/[^\"<]+",
                out = "file_url", optional = true,
            )
        }
        steps += WireRecipeStep(
            type = "get", url = "\${file_url}", out = "probe",
            expectStatus = listOf(200, 206),
        )
        return WireRecipe(
            recipeId = "videst-chain", recipeVersion = 1, rank = 1,
            host = "videst", provenAt = 1_000_000L,
            recipeTtlSeconds = 86_400L, mintTtlSeconds = 300L,
            steps = steps,
        )
    }

    private fun plan(recipe: WireRecipe) = RecipePlan(
        recipes = listOf(recipe), serverTimeSeconds = 1_000_100L,
    )

    /** Provider p<i> mints cdn/p<i>/movie.mp4; dead providers'
     *  media probe answers 403, live ones 206. */
    private class FakeTransport(
        private val deadProviders: Set<Int>,
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        fun providerFetches(i: Int): Int =
            asked.count { it.contains("promox.example.invalid/p$i/") }

        override suspend fun fetch(
            request: RecipeHttpRequest,
        ): RecipeHttpResponse {
            asked += request.url
            val provider = Regex("/p(\\d)/").find(request.url)
                ?.groupValues?.get(1)?.toIntOrNull()
            return when {
                request.url.startsWith("https://promox.example.invalid/") ->
                    RecipeHttpResponse(
                        200, emptyMap(),
                        """{"url":"https://cdn.example.invalid/p$provider/movie.mp4"}""",
                    )
                provider != null && provider in deadProviders ->
                    RecipeHttpResponse(403, emptyMap(), "forbidden")
                else -> RecipeHttpResponse(206, emptyMap(), "x")
            }
        }
    }

    @Test
    fun `probe 403 excludes bound provider and tries the next`() =
        runBlocking {
            val transport = FakeTransport(deadProviders = setOf(0))
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(chainRecipe()))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/p1/movie.mp4",
                minted.fileUrl,
            )
            assertEquals(1, minted.boundOptionalGroup)
            assertEquals(3, minted.optionalGroupCount)
            // Dead provider fetched once, never re-bound; the
            // third provider was not needed.
            assertEquals(1, transport.providerFetches(0))
            assertEquals(1, transport.providerFetches(1))
            assertEquals(0, transport.providerFetches(2))
        }

    @Test
    fun `two dead providers fall through to the third`() =
        runBlocking {
            val transport = FakeTransport(deadProviders = setOf(0, 1))
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(chainRecipe()))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/p2/movie.mp4",
                minted.fileUrl,
            )
            assertEquals(2, minted.boundOptionalGroup)
            for (i in 0..2) {
                assertEquals(1, transport.providerFetches(i))
            }
        }

    @Test
    fun `all providers dead exhausts each exactly once`() =
        runBlocking {
            val transport =
                FakeTransport(deadProviders = setOf(0, 1, 2))
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(chainRecipe()))
            val failed =
                attempt as RecipeRunner.MintAttempt.AllFailed
            assertEquals(403, failed.failures[0].failure.httpStatus)
            assertTrue(failed.failures[0].failure.mintedOk)
            // Three mints, one per provider, then stop: no
            // same-provider re-mint, no all-excluded empty mint.
            for (i in 0..2) {
                assertEquals(1, transport.providerFetches(i))
            }
        }

    @Test
    fun `engine skip set never fetches the excluded group`() =
        runBlocking {
            val transport = FakeTransport(deadProviders = emptySet())
            val outcome = RecipeEngine().mint(
                chainRecipe(), transport,
                skipOptionalGroups = setOf(0, 1),
            )
            val minted = (outcome as RecipeOutcome.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/p2/movie.mp4",
                minted.fileUrl,
            )
            assertEquals(0, transport.providerFetches(0))
            assertEquals(0, transport.providerFetches(1))
            assertEquals(1, transport.providerFetches(2))
        }

    @Test
    fun `no chain keeps one expiry re-mint of the same recipe`() =
        runBlocking {
            // Non-optional single-provider recipe: corrected probe
            // 403 once, stripped UA-only probe crowns the same
            // mint (31 Dec 2026 vidrift), so no re-mint is needed.
            var mediaFetches = 0
            var bridgeFetches = 0
            val transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse =
                    if (request.url.startsWith(
                            "https://cdn.example.invalid/",
                        )
                    ) {
                        mediaFetches++
                        if (mediaFetches == 1) {
                            RecipeHttpResponse(403, emptyMap(), "gone")
                        } else {
                            RecipeHttpResponse(206, emptyMap(), "x")
                        }
                    } else {
                        bridgeFetches++
                        RecipeHttpResponse(
                            200, emptyMap(),
                            """{"url":"https://cdn.example.invalid/p0/movie.mp4"}""",
                        )
                    }
            }
            val recipe = WireRecipe(
                recipeId = "single", recipeVersion = 1, rank = 1,
                provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
                mintTtlSeconds = 300L,
                steps = listOf(
                    WireRecipeStep(
                        type = "get",
                        url = "https://bridge.example.invalid/one",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern =
                            "https://cdn\\.example\\.invalid/[^\"<]+",
                        out = "file_url",
                    ),
                ),
            )
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(recipe))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/p0/movie.mp4",
                minted.fileUrl,
            )
            assertEquals(1, bridgeFetches)
            assertEquals(2, mediaFetches)
        }

    @Test
    fun `no chain expiry re-mint when stripped probe also 403`() =
        runBlocking {
            // Corrected and stripped probes both 403 (expired
            // URL): the legacy refreshedExpired re-mint must
            // still fire and probe clean on the fresh mint.
            var mediaFetches = 0
            var bridgeFetches = 0
            val transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse =
                    if (request.url.startsWith(
                            "https://cdn.example.invalid/",
                        )
                    ) {
                        mediaFetches++
                        if (mediaFetches <= 2) {
                            RecipeHttpResponse(403, emptyMap(), "gone")
                        } else {
                            RecipeHttpResponse(206, emptyMap(), "x")
                        }
                    } else {
                        bridgeFetches++
                        RecipeHttpResponse(
                            200, emptyMap(),
                            "{\"url\":\"https://cdn.example.invalid/p0/movie.mp4\"}",
                        )
                    }
            }
            val recipe = WireRecipe(
                recipeId = "single", recipeVersion = 1, rank = 1,
                provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
                mintTtlSeconds = 300L,
                steps = listOf(
                    WireRecipeStep(
                        type = "get",
                        url = "https://bridge.example.invalid/one",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern =
                            "https://cdn\\.example\\.invalid/[^\"<]+",
                        out = "file_url",
                    ),
                ),
            )
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(recipe))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/p0/movie.mp4",
                minted.fileUrl,
            )
            assertEquals(2, bridgeFetches)
            assertEquals(3, mediaFetches)
        }
}
