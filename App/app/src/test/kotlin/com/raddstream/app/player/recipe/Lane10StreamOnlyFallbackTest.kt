package com.raddstream.app.player.recipe

import com.google.gson.Gson
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane10: stream-only (no-rendition) copies must still play.
 * Server sends one seed quality_option (seed_only=true,
 * quality_truth="seed_unproven", exact_height=null) plus
 * band_truth="seed_unproven". That seed is not proven quality:
 * when the seed tier is absent at the host, the engine retries
 * other band seeds (gd-family tiers are 540/720/1080) instead of
 * failing the copy. Proven options still never retry.
 */
class Lane10StreamOnlyFallbackTest {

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

    private fun seedRecipe(host: String) = WireRecipe(
        recipeId = "lane10-$host", recipeVersion = 1, rank = 1,
        host = host, band = "720p", bandTruth = "seed_unproven",
        protocol = "progressive",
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
                out = "page",
            ),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "(https://[^\" ]+\\.mp4)", out = "file_url",
            ),
        ),
    )

    @Test
    fun `seed option copy retries 540 tier and plays`() = runBlocking {
        // filesunny/todayfiles shape: only the 540p tier exists.
        val transport = Fake { req ->
            if (req.url.contains("t=540p")) {
                RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v540.mp4",
                )
            } else {
                RecipeHttpResponse(404, emptyMap(), "no tier")
            }
        }
        val minted = (RecipeEngine().mint(
            seedRecipe("filesunny"), transport, band = "720p",
        ) as RecipeOutcome.Minted).minted
        assertEquals(
            "https://files.example.invalid/v540.mp4", minted.fileUrl,
        )
        assertTrue(transport.asked.any { it.contains("t=540p") })
    }

    @Test
    fun `seed option copy retries on 400 tier absent`() = runBlocking {
        val transport = Fake { req ->
            if (req.url.contains("t=1080p")) {
                RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v1080.mp4",
                )
            } else {
                RecipeHttpResponse(400, emptyMap(), "bad tier")
            }
        }
        val outcome = RecipeEngine().mint(
            seedRecipe("todayfiles"), transport, band = "720p",
        )
        assertTrue(outcome is RecipeOutcome.Minted)
        assertTrue(transport.asked.any { it.contains("t=1080p") })
    }

    @Test
    fun `seed copy retries other tier on 409 conflict`() = runBlocking {
        // todayfiles/gd_mirror 31 Dec 2026: wrong-tier mint step
        // answers 409; excluding it made seed retry terminal.
        val transport = Fake { req ->
            if (req.url.contains("t=540p")) {
                RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v540.mp4",
                )
            } else {
                RecipeHttpResponse(409, emptyMap(), "conflict")
            }
        }
        val minted = (RecipeEngine().mint(
            seedRecipe("todayfiles"), transport,
            band = "720p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals("540p", minted.band)
        assertTrue(transport.asked.any { it.contains("t=540p") })
    }

    @Test
    fun `tiers 409 fails fast without seed retry storm`() = runBlocking {
        val transport = Fake {
            RecipeHttpResponse(409, emptyMap(), "conflict")
        }
        val outcome = RecipeEngine().mint(
            tiersRecipe("gd_mirror"), transport, band = "720p",
        )
        assertTrue(outcome is RecipeOutcome.Failed)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `proven option copy never retries other tiers`() = runBlocking {
        val proven = seedRecipe("vsembed").copy(
            bandTruth = "manifest_proven",
            qualityOptions = listOf(
                WireQualityOption(band = "720p", exactHeight = 720),
            ),
        )
        val transport = Fake {
            RecipeHttpResponse(404, emptyMap(), "gone")
        }
        val outcome = RecipeEngine().mint(proven, transport, band = "720p")
        assertTrue(outcome is RecipeOutcome.Failed)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `seed copy retries below wanted on exact band`() = runBlocking {
        // Auto/manual/re-mint all pass exactBand=true; a seed guess
        // that 404s must still try tiers at/below wanted.
        val transport = Fake { req ->
            if (req.url.contains("t=540p")) {
                RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v540.mp4",
                )
            } else {
                RecipeHttpResponse(404, emptyMap(), "no tier")
            }
        }
        val minted = (RecipeEngine().mint(
            seedRecipe("filesunny"), transport,
            band = "720p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals("540p", minted.band)
        assertTrue(transport.asked.any { it.contains("t=540p") })
    }

    @Test
    fun `proven copy never retries on exact band`() = runBlocking {
        val proven = seedRecipe("todayfiles").copy(
            bandTruth = "manifest_proven",
            qualityOptions = listOf(
                WireQualityOption(band = "720p", exactHeight = 720),
            ),
        )
        val transport = Fake {
            RecipeHttpResponse(404, emptyMap(), "gone")
        }
        val outcome = RecipeEngine().mint(
            proven, transport, band = "720p", exactBand = true,
        )
        assertTrue(outcome is RecipeOutcome.Failed)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `seed exact band never retries above wanted category`() = runBlocking {
        // Only a 720p tier exists; manual 480p must fail honestly,
        // never ask for (or serve) an above-category tier. The
        // 540p tier IS the 480p category (mintBandFor maps a
        // proven 480p want to it), so asking t=540p is exact.
        val transport = Fake { req ->
            if (req.url.contains("t=720p")) {
                RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v720.mp4",
                )
            } else {
                RecipeHttpResponse(404, emptyMap(), "no tier")
            }
        }
        val outcome = RecipeEngine().mint(
            seedRecipe("filesunny"), transport,
            band = "480p", exactBand = true,
        )
        assertTrue(outcome is RecipeOutcome.Failed)
        assertTrue(transport.asked.none { it.contains("t=720p") })
        assertTrue(transport.asked.any { it.contains("t=540p") })
        assertTrue(transport.asked.none { it.contains("t=1080p") })
    }

    @Test
    fun `unbanded seed retry tries below before above`() = runBlocking {
        val transport = Fake { req ->
            when {
                req.url.contains("t=360p") -> RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v360.mp4",
                )
                req.url.contains("t=1080p") -> RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v1080.mp4",
                )
                else -> RecipeHttpResponse(404, emptyMap(), "no tier")
            }
        }
        val minted = (RecipeEngine().mint(
            seedRecipe("todayfiles"), transport, band = "720p",
        ) as RecipeOutcome.Minted).minted
        assertEquals("360p", minted.band)
        assertTrue(transport.asked.none { it.contains("t=1080p") })
    }

    private fun tiersRecipe(host: String) = seedRecipe(host).copy(
        steps = listOf(
            WireRecipeStep(
                type = "get",
                url = "https://example.invalid/tiers?s=abc",
                out = "tiers",
            ),
            WireRecipeStep(
                type = "extract", from = "tiers.body",
                pattern = "\"file\"\\s*:\\s*\"([^\"]+)\"", out = "tier",
            ),
            WireRecipeStep(
                type = "get",
                url = "https://example.invalid/dl?t=\${tier}",
                out = "page",
            ),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "(https://[^\" ]+\\.mp4)", out = "file_url",
            ),
        ),
    )

    @Test
    fun `tiers 404 fails fast without seed retry storm`() = runBlocking {
        val transport = Fake {
            RecipeHttpResponse(404, emptyMap(), "gone")
        }
        val outcome = RecipeEngine().mint(
            tiersRecipe("gd_mirror"), transport, band = "720p",
        )
        assertTrue(outcome is RecipeOutcome.Failed)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun `forced seed tier survives tiers extract on retry`() = runBlocking {
        // gd shape: tiers lists 1080p first, that mint 403s; the
        // 540p retry must ask t=540p, not re-ask the first tier.
        val transport = Fake { req ->
            when {
                req.url.contains("/tiers") -> RecipeHttpResponse(
                    200, emptyMap(),
                    "[{\"file\":\"1080p\"},{\"file\":\"540p\"}]",
                )
                req.url.contains("t=540p") -> RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v540.mp4",
                )
                else -> RecipeHttpResponse(403, emptyMap(), "no")
            }
        }
        val minted = (RecipeEngine().mint(
            tiersRecipe("gd_mirror"), transport,
            band = "720p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals("540p", minted.band)
        assertTrue(transport.asked.any { it.contains("t=540p") })
    }

    @Test
    fun `wire parses seed truth fields`() {
        val json = """
            {"recipe_id":"r1","recipe_version":1,"host":"mxdrop",
             "band":"720p","band_truth":"seed_unproven",
             "protocol":"progressive","proven_at":1000000,
             "recipe_ttl_seconds":86400,"mint_ttl_seconds":300,
             "quality_options":[{"band":"720p","seed_only":true,
               "quality_truth":"seed_unproven",
               "tracks_unknown":true,"exact_height":null}],
             "steps":[{"type":"get",
               "url":"https://example.invalid/e/1","out":"page"}]}
        """.trimIndent()
        val recipe = Gson().fromJson(json, WireRecipe::class.java)
        assertEquals("seed_unproven", recipe.bandTruth)
        val option = recipe.qualityOptions.single()
        assertEquals(true, option.seedOnly)
        assertEquals("seed_unproven", option.qualityTruth)
        assertEquals(true, option.tracksUnknown)
        assertEquals(null, option.exactHeight)
    }
}
