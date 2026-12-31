package com.raddstream.app.player.recipe

import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mid-play expiry reMint stripped retry (31 Dec 2026): the first
 * mint already retries a probe 403 with a UA-only identity, but
 * reMint probed with the full identity only, so a copy that only
 * plays stripped died again when its URL expired mid-play.
 * reMint must crown the stripped identity on a real pass (and
 * register it for player/download), and fail honestly when both
 * identities get 403. Owned fixture only; no host proof claimed.
 */
class ReMintStrippedRetry20261231Test {

    private fun recipe() = WireRecipe(
        recipeId = "single", recipeVersion = 1, rank = 1,
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        headers = mapOf(
            "User-Agent" to "TestUA/1.0",
            "Referer" to "https://bridge.example.invalid/watch",
        ),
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

    private fun plan(recipe: WireRecipe) = RecipePlan(
        recipes = listOf(recipe), serverTimeSeconds = 1_000_100L,
    )

    /** Bridge mints the CDN file; media refuses any identity
     *  carrying a Referer, or every identity when [refuseAll]. */
    private class FakeTransport(
        private val refuseAll: Boolean,
    ) : RecipeTransport {
        var bridgeFetches = 0
        var mediaFetches = 0
        override suspend fun fetch(
            request: RecipeHttpRequest,
        ): RecipeHttpResponse =
            if (request.url.startsWith(
                    "https://cdn.example.invalid/",
                )
            ) {
                mediaFetches++
                // Empty value = removal marker, never sent
                // on the wire (sanitize drops it).
                val hasReferer = request.headers.entries.any {
                    it.key.equals("Referer", ignoreCase = true) &&
                        it.value.isNotBlank()
                }
                if (refuseAll || hasReferer) {
                    RecipeHttpResponse(403, emptyMap(), "gone")
                } else {
                    RecipeHttpResponse(206, emptyMap(), "x")
                }
            } else {
                bridgeFetches++
                RecipeHttpResponse(
                    200, emptyMap(),
                    """{"url":"https://cdn.example.invalid/movie.mp4"}""",
                )
            }
    }

    @Test
    fun `reMint shape pass crowns origin only identity`() =
        runBlocking {
            UrlHeaderRegistry.shared.clear()
            try {
                val transport = FakeTransport(refuseAll = false)
                val recipe = recipe()
                val minted = RecipeRunner(transport = transport)
                    .reMint(plan(recipe), recipe)
                assertNotNull(minted)
                // One mint, three probes: corrected identity
                // 403, exact no-Sec-Fetch shape still carries
                // the poisonous Referer 403, Origin-only pass.
                assertEquals(1, transport.bridgeFetches)
                assertEquals(3, transport.mediaFetches)
                // Crowned headers ride the returned mint (player
                // and download send exactly these), with removal
                // markers so correction cannot refill Referer.
                assertEquals(
                    setOf(
                        "User-Agent", "Origin",
                        "Referer", "Sec-Fetch-Dest",
                    ),
                    minted!!.headers.keys,
                )
                assertEquals("", minted.headers["Referer"])
                assertEquals(
                    "TestUA/1.0", minted.headers["User-Agent"],
                )
                // ... and the shared registry the data source
                // resolves from.
                assertEquals(
                    minted.headers,
                    UrlHeaderRegistry.shared.resolve(minted.fileUrl),
                )
            } finally {
                UrlHeaderRegistry.shared.clear()
            }
        }

    @Test
    fun `reMint both identities 403 fails honestly`() =
        runBlocking {
            val transport = FakeTransport(refuseAll = true)
            val recipe = recipe()
            val minted = RecipeRunner(transport = transport)
                .reMint(plan(recipe), recipe)
            assertNull(minted)
            // Corrected + three bounded shapes, no loop.
            assertEquals(1, transport.bridgeFetches)
            assertEquals(4, transport.mediaFetches)
            assertTrue(transport.mediaFetches == 4)
        }
}
