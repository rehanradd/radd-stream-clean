package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.LadderRung
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.QualityOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK4414 Stranger S1E1: AUTO1080 black, every quality tap failed. */
class Stranger4414Test {

    private fun recipe(id: String, bands: List<String>) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = 1, host = "host-$id",
        band = bands.maxOrNull(), protocol = "progressive",
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        qualityOptions = bands.map { WireQualityOption(band = it) },
        steps = listOf(
            com.raddstream.app.network.models.WireRecipeStep(
                type = "get",
                url = "https://example.invalid/bridge-$id-\${band}",
                out = "page",
            ),
            com.raddstream.app.network.models.WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"]+",
                out = "file_url",
            ),
        ),
    )

    private class BandTransport(
        private val delayMs: Map<String, Long>,
        private val failBands: Set<String> = emptySet(),
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            val band = request.url.substringAfterLast("-")
            delay(delayMs[band] ?: 10L)
            if (band in failBands) return RecipeHttpResponse(404, emptyMap(), "no")
            return RecipeHttpResponse(
                200, emptyMap(),
                "https://files.example.invalid/movie-$band.mp4",
            )
        }
    }

    @Test fun `staged autoBand capped with startBand, manual untouched`() {
        val rungs = listOf(
            LadderRung("1080p", "a4414"), LadderRung("720p", "b4414"),
            LadderRung("480p", "c4414"),
        )
        PlayerSessionStore.Instance.stageAutoLadder(
            "a4414", rungs, "1080p", auto = true, autoBand = "1080p",
        )
        val plan = PlayerSessionStore.Instance.peekAutoLadder("a4414")
        assertEquals("720p", plan?.startBand)
        assertEquals("720p", plan?.autoBand)
        PlayerSessionStore.Instance.stageAutoLadder(
            "a4414", rungs, "1080p", auto = false,
            explicitStart = true, autoBand = "1080p",
        )
        assertEquals(
            "1080p",
            PlayerSessionStore.Instance.peekAutoLadder("a4414")?.autoBand,
        )
    }

    @Test fun `seed only recipe races every seed band`() {
        val seed = recipe("s1", listOf("1080p", "720p", "480p")).copy(
            bandTruth = "seed_unproven",
            qualityOptions = listOf("1080p", "720p", "480p").map {
                WireQualityOption(
                    band = it, seedOnly = true,
                    qualityTruth = "seed_unproven",
                )
            },
        )
        val candidates = AutoRacePolicy.candidates(
            listOf(seed), "480p", maxHeight = 720,
        )
        assertEquals(
            setOf("1080p", "720p", "480p"),
            candidates.map { it.band }.toSet(),
        )
        assertTrue(candidates.all { it.seedOnly && it.height > 720 })
        assertTrue(candidates.any {
            AutoRacePolicy.isInstantCandidate(it, 720)
        })
    }

    @Test fun `seed 480 crowns over proven 1080 fallback`() = runBlocking {
        val seed = recipe("s1", listOf("720p", "480p")).copy(
            bandTruth = "seed_unproven",
            qualityOptions = listOf("720p", "480p").map {
                WireQualityOption(
                    band = it, seedOnly = true,
                    qualityTruth = "seed_unproven",
                )
            },
        )
        val transport = BandTransport(
            mapOf("1080p" to 10L, "720p" to 100L, "480p" to 300L),
            failBands = setOf("720p"),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(recipe("r1", listOf("1080p")), seed),
                band = "480p", serverTimeSeconds = 1_000_100L,
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("480p", minted.band)
    }

    @Test fun `mislabeled 720 truth 1080 does not cover 720, covers 1080`() {
        val mislabeled = recipe("r1", listOf("720p", "540p")).copy(
            qualityOptions = listOf(
                WireQualityOption(band = "720p", exactHeight = 1040),
                WireQualityOption(band = "540p", exactHeight = 540),
            ),
        )
        val plan = RecipePlan(listOf(mislabeled), band = "720p")
        assertTrue(plan.coversBand(mislabeled, "540p"))
        // 720 covered only via the 540? No: truth categories are
        // 1080 + 480, neither is 720.
        assertFalse(plan.coversBand(mislabeled, "720p"))
        assertTrue(plan.coversBand(mislabeled, "1080p"))
        assertEquals(null, plan.forBand("720p"))
        assertTrue(plan.carriedAcrossQualitySwitch("720p") != null)
    }

    @Test fun `manual mint seeds lower proven tier never above truth`() {
        val mislabeled = recipe("r1", listOf("720p", "540p")).copy(
            band = "1080p", mintBand = "1080p",
            bandMap = mapOf("720p" to "1080p"),
            qualityOptions = listOf(
                WireQualityOption(band = "720p", exactHeight = 1040),
                WireQualityOption(band = "540p", exactHeight = 540),
            ),
        )
        assertEquals("540p", mintBandFor(mislabeled, "720p"))
        assertEquals("540p", mintBandFor(mislabeled, "480p"))
        assertEquals("1040p", mintBandFor(mislabeled, "1080p"))
        // band_map exact tiers, no options: manual 480 -> 540 seed.
        val mapOnly = WireRecipe(
            recipeId = "m", band = "1080p", mintBand = "1080p",
            bandMap = mapOf("540p" to "540p", "720p" to "720p"),
        )
        assertEquals("540p", mintBandFor(mapOnly, "480p"))
        assertEquals("720p", mintBandFor(mapOnly, "720p"))
    }

    @Test fun `auto plain fallback caps staged 1080 plan band`() = runBlocking {
        // Single-height race fails (720 tier 404), plain fallback
        // must mint at the 720 ceiling, never 1080 exact.
        val transport = BandTransport(
            mapOf("720p" to 10L, "1080p" to 10L),
            failBands = setOf("720p"),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(recipe("r1", listOf("720p", "1080p"))),
                band = "1080p", serverTimeSeconds = 1_000_100L,
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        // 720 fails everywhere; tier-2 plain mint at capped 720
        // seeds nearest lower/equal tier and fails honestly, or
        // mints truth-labelled — never asks 1080 under Auto.
        assertTrue(transport.asked.none { it.contains("1080p") })
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
    }

    @Test fun `warm cap compatibility`() {
        assertFalse(mintWarmCapCompatible(1080, 720, true, true))
        assertTrue(mintWarmCapCompatible(720, 720, true, true))
        assertTrue(mintWarmCapCompatible(600, 720, true, true))
        assertFalse(mintWarmCapCompatible(null, 720, true, true))
        assertTrue(mintWarmCapCompatible(1080, 720, false, true))
    }

    @Test fun `auto option unknown playable beats 1080`() {
        fun opt(band: String) = QualityOption(
            band = band, title = band, streamId = "h-$band",
            playUrl = null, sizeBytes = null, backupHandles = emptyList(),
            playsHere = true, resumable = false, copies = 1,
            isProviderPage = false,
        )
        val scope = LadderForScope(
            listOf(opt("1080p"), opt("unspecified")), "1080p", emptyList(),
        )
        assertEquals("unspecified", scope.autoOption?.band)
    }
}
