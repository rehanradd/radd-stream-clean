package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.RecipeTransport
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeHttpResponse
import com.raddstream.app.player.recipe.raceRecipeWaves
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team B 24 Dec 2026 (APK4430): first frame 20-30s, Stranger S1E1
 * black Retry, Auto painted 1080P/2160P then landed 720.
 * Pins: Auto paint cap 720 everywhere, manual 480/720/1080 always
 * honest, hedged parallel crown (hanging best copy never blocks
 * fallbacks for a full timeout), Stranger wave-2, poster seed.
 */
class TeamBPlayRaceLabelTruthTest {

    // ---- Auto label truth: never paint 1080/2160 in Auto ----

    @Test fun autoActual2160Paints720() {
        val s = PlayerUiState(
            qualityAuto = true, qualityBand = "1080p",
            autoQualityBand = "2160p", playingVideoHeight = 2160,
        )
        assertEquals("Auto · 720P", s.qualityChoiceLabel)
        assertEquals("720P", s.qualityLabel)
    }

    @Test fun autoBand1080BeforeFramePaints720() {
        val s = PlayerUiState(qualityAuto = true, qualityBand = "1080p")
        assertEquals("Auto · 720P", s.qualityChoiceLabel)
        assertEquals("720P", s.qualityLabel)
    }

    @Test fun autoLocked720Paints720And480Paints480() {
        assertEquals(
            "Auto · 720P",
            PlayerUiState(
                qualityAuto = true, qualityBand = "720p",
                playingVideoHeight = 720,
            ).qualityChoiceLabel,
        )
        assertEquals(
            "Auto · 480P",
            PlayerUiState(
                qualityAuto = true, qualityBand = "480p",
                playingVideoHeight = 480,
            ).qualityChoiceLabel,
        )
    }

    @Test fun manual1080PaintsHonest1080() {
        val s = PlayerUiState(
            qualityAuto = false, qualityBand = "1080p",
            playingVideoHeight = 1080,
        )
        assertEquals("1080P", s.qualityChoiceLabel)
        assertEquals("1080P", s.qualityLabel)
    }

    @Test fun capBandLabelPure() {
        assertEquals("720p", AutoLabelTruth.capBandLabel("2160p"))
        assertEquals("720p", AutoLabelTruth.capBandLabel("1080p"))
        assertEquals("720p", AutoLabelTruth.capBandLabel("4K"))
        assertEquals("720p", AutoLabelTruth.capBandLabel("720p"))
        assertEquals("480p", AutoLabelTruth.capBandLabel("480p"))
        assertEquals(null, AutoLabelTruth.capBandLabel(null))
        assertEquals(null, AutoLabelTruth.capBandLabel("unspecified"))
    }

    // ---- Manual options always 480/720/1080, honest availability ----

    @Test fun manualOptionsAlwaysPresentHonest() {
        val only720 = AutoLabelTruth.manualOptions(listOf("720p"))
        assertEquals(listOf("480p", "720p", "1080p"), only720.map { it.band })
        assertEquals(listOf(false, true, false), only720.map { it.available })

        val none = AutoLabelTruth.manualOptions(emptyList())
        assertEquals(listOf("480p", "720p", "1080p"), none.map { it.band })
        assertTrue(none.none { it.available })

        val full = AutoLabelTruth.manualOptions(listOf("480p", "1080p", "2160p"))
        assertEquals(
            listOf("480p", "720p", "1080p", "2160p"), full.map { it.band },
        )
        assertEquals(listOf(true, false, true, true), full.map { it.available })
    }

    // ---- Poster seed: instant, centre clear, buffering beside title ----

    @Test fun posterSeedVisibleWhileStartingBufferingWave() {
        assertTrue(posterSeedVisible("http://x/p.jpg", StartPhase.STARTING, false, false, false))
        assertTrue(posterSeedVisible("http://x/p.jpg", StartPhase.NONE, false, true, false))
        assertTrue(posterSeedVisible("http://x/p.jpg", StartPhase.NONE, false, false, true))
        assertFalse(posterSeedVisible("http://x/p.jpg", StartPhase.NONE, true, false, false))
        assertFalse(posterSeedVisible(null, StartPhase.STARTING, false, true, false))
        assertFalse(posterSeedVisible("", StartPhase.STARTING, false, true, false))
    }

    // ---- Parallel crown policy ----

    @Test fun hedgeAndTruthGracePolicy() {
        assertFalse(PlayRaceCrown.hedgeDue(PlayRaceCrown.HEDGE_MS - 1))
        assertTrue(PlayRaceCrown.hedgeDue(PlayRaceCrown.HEDGE_MS))
        // Lower-truth ready held only while earlier wave pending + grace.
        assertFalse(PlayRaceCrown.heldCrowns(heldWave = 1, pendingWaves = setOf(0), heldMs = 0))
        assertTrue(
            PlayRaceCrown.heldCrowns(
                heldWave = 1, pendingWaves = setOf(0),
                heldMs = PlayRaceCrown.TRUTH_GRACE_MS,
            ),
        )
        assertTrue(PlayRaceCrown.heldCrowns(heldWave = 1, pendingWaves = emptySet(), heldMs = 0))
        assertTrue(PlayRaceCrown.heldCrowns(heldWave = 0, pendingWaves = setOf(1), heldMs = 0))
    }

    private fun recipe(
        id: String, rank: Int, servingStatus: String? = null,
    ) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank,
        band = "720p", protocol = "progressive",
        provenAt = 1_000_000L, recipeTtlSeconds = 604_800L,
        mintTtlSeconds = 300L, servingStatus = servingStatus,
        steps = listOf(
            WireRecipeStep(
                type = "get",
                url = "https://example.invalid/bridge-$id", out = "page",
            ),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+",
                out = "file_url",
            ),
        ),
    )

    private class Fake(
        private val hangIds: Set<String> = emptySet(),
        private val failIds: Set<String> = emptySet(),
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            val id = request.url.substringAfter("bridge-")
            if (id in hangIds) delay(6_000)
            if (id in failIds) return RecipeHttpResponse(404, emptyMap(), "no")
            return RecipeHttpResponse(
                200, emptyMap(),
                "<a href=\"https://files.example.invalid/$id.mp4\">",
            )
        }
    }

    @Test fun hangingBestCopyHedgesToFallbackFast() = runBlocking {
        val transport = Fake(hangIds = setOf("best"))
        val started = System.currentTimeMillis()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(
                    recipe("best", 1, servingStatus = "proven"),
                    recipe("fallback", 2, servingStatus = "conditional"),
                ),
                serverTimeSeconds = 1_000_100L,
            ),
        )
        val elapsed = System.currentTimeMillis() - started
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("fallback", minted.recipe.recipeId)
        // Hedge 2.5s + truth grace 1s, never the 6s hang / 9.5s timeout.
        assertTrue("elapsed=${elapsed}ms", elapsed < 5_000)
    }

    @Test fun fastBestCopyStillCrownsNoHedgeWaste() = runBlocking {
        val transport = Fake()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(
                    recipe("best", 1, servingStatus = "proven"),
                    recipe("fallback", 2, servingStatus = "conditional"),
                ),
                serverTimeSeconds = 1_000_100L,
            ),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("best", minted.recipe.recipeId)
        assertTrue(transport.asked.none { it.contains("bridge-fallback") })
    }

    // ---- Stranger wave-2: best+2 all fail, next batch plays ----

    @Test fun strangerWave2WinnerPlaysWithWave1Excluded() = runBlocking {
        val transport = Fake(failIds = setOf("w1a", "w1b", "w1c"))
        var excluded: List<String> = emptyList()
        val outcome = raceRecipeWaves(
            initialPlan = RecipePlan(
                recipes = listOf(
                    recipe("w1a", 1), recipe("w1b", 2), recipe("w1c", 3),
                ),
                serverTimeSeconds = 1_000_100L,
                hasMoreRecipes = true, totalRecipes = 6,
            ),
            runner = RecipeRunner(transport = transport),
            fetchNextWave = { excludeIds ->
                excluded = excludeIds
                RecipePlan(
                    recipes = listOf(recipe("w2a", 4)),
                    serverTimeSeconds = 1_000_100L,
                    hasMoreRecipes = false, totalRecipes = 6,
                )
            },
        )
        val minted = (outcome.attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("w2a", minted.recipe.recipeId)
        assertEquals(listOf("w1a", "w1b", "w1c"), excluded)
        assertEquals(1, outcome.waveFetches)
    }
}
