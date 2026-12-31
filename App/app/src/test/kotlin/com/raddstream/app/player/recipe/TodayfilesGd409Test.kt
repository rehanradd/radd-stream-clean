package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todayfiles/gd 409 (31 Dec 2026): explicit ladder pick emitted
 * PlayStream plan=false (printMiss) -> legacy /api/v1/stream
 * 409 recipe_mint_required; download mint died extract_failed
 * step 2 with no detail/step-type in the diagnostic line, and
 * proven band truth blocked the alt-tier retry that could mint.
 */
class TodayfilesGd409Test {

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

    private fun plan() = RecipePlan(
        recipes = listOf(
            WireRecipe(recipeId = "tf1", rank = 1, host = "todayfiles", band = "720p"),
        ),
        band = "720p",
        recommendedRecipeId = "tf1",
    )

    @Test
    fun `plan-less recipe rung is named, planned and direct rungs are not`() {
        // Explicit pick, recipeId named, no plan: the 409 shape.
        assertTrue(
            isPlanLessRecipeCopy(
                handle = "h1", recipeId = "tf1",
                winnerPlayable = true, playsHere = true, plan = null,
            ),
        )
        // Local recipe handle, no plan.
        assertTrue(
            isPlanLessRecipeCopy(
                handle = "recipe-42", recipeId = null,
                winnerPlayable = null, playsHere = true, plan = null,
            ),
        )
        // Plays only via recipe (winner handle not playable).
        assertTrue(
            isPlanLessRecipeCopy(
                handle = "h1", recipeId = null,
                winnerPlayable = false, playsHere = true,
                plan = RecipePlan(recipes = emptyList()),
            ),
        )
        // A raceable plan mints on device: not plan-less.
        assertFalse(
            isPlanLessRecipeCopy(
                handle = "h1", recipeId = "tf1",
                winnerPlayable = false, playsHere = true, plan = plan(),
            ),
        )
        // True direct rung: no recipe signal at all.
        assertFalse(
            isPlanLessRecipeCopy(
                handle = "h1", recipeId = null,
                winnerPlayable = true, playsHere = true, plan = null,
            ),
        )
        // Download-only rung never routes to Play.
        assertFalse(
            isPlanLessRecipeCopy(
                handle = "h1", recipeId = "tf1",
                winnerPlayable = false, playsHere = false, plan = null,
            ),
        )
    }

    @Test
    fun `candidate fallback blocked only for plan-less recipe winner`() {
        // Race all-failed, winner is a plan host, staging dropped.
        assertFalse(
            candidateFallbackAllowed(
                hasRecipePlan = true, stagedPlanPresent = false,
                winnerHostInPlan = true,
            ),
        )
        // Plan staged: player mints before stream, candidate loads.
        assertTrue(
            candidateFallbackAllowed(
                hasRecipePlan = true, stagedPlanPresent = true,
                winnerHostInPlan = true,
            ),
        )
        // Winner outside the plan: true direct candidate.
        assertTrue(
            candidateFallbackAllowed(
                hasRecipePlan = true, stagedPlanPresent = false,
                winnerHostInPlan = false,
            ),
        )
        // No plan at all: legacy candidate as before.
        assertTrue(
            candidateFallbackAllowed(
                hasRecipePlan = false, stagedPlanPresent = false,
                winnerHostInPlan = false,
            ),
        )
    }

    @Test
    fun `player stream door refuses no-plan recipe handle only`() {
        assertFalse(
            noPlanRecipeStreamDoorAllowed(
                isRecipeHandle = true, plan = null,
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        assertTrue(
            noPlanRecipeStreamDoorAllowed(
                isRecipeHandle = true, plan = plan(),
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        assertTrue(
            noPlanRecipeStreamDoorAllowed(
                isRecipeHandle = false, plan = null,
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        assertTrue(
            noPlanRecipeStreamDoorAllowed(
                isRecipeHandle = true, plan = null,
                hasDirectUrl = true, isLiveManifest = false,
            ),
        )
        assertTrue(
            noPlanRecipeStreamDoorAllowed(
                isRecipeHandle = true, plan = null,
                hasDirectUrl = false, isLiveManifest = true,
            ),
        )
    }

    @Test
    fun `diagnostic line carries step type out and detail slug only`() {
        val line = mintFailureDiagnosticLine(
            listOf(
                RecipeFailure(
                    RecipeErrorClass.EXTRACT_FAILED, failedStep = 2,
                    detail = "pattern found nothing",
                    stepType = "extract", stepOut = "tier",
                ),
                RecipeFailure(
                    RecipeErrorClass.EXTRACT_FAILED, failedStep = 3,
                    detail = "https://secret.invalid/x?t=abc",
                    stepType = "extract", stepOut = "file_url",
                ),
            ),
        )
        assertTrue(line.contains("type=extract out=tier"))
        assertTrue(line.contains("detail=pattern_found_nothing"))
        assertTrue(line.contains("out=file_url"))
        assertFalse(line.contains("secret"))
        // The http= status field is part of every diagnostic
        // summary (MintFailureKind pins "http=403"/"http=0"), so
        // "http" alone always matches. What must never ride is
        // the URL-shaped detail itself.
        assertTrue(line.contains("http=0"))
        assertFalse(line.contains("http://"))
        assertFalse(line.contains("https://"))
        assertFalse(line.contains("detail=https"))
    }

    private fun provenTiersRecipe(host: String) = WireRecipe(
        recipeId = "gd-$host", recipeVersion = 1, rank = 1,
        host = host, band = "720p", bandTruth = "manifest_proven",
        protocol = "progressive",
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        qualityOptions = listOf(
            WireQualityOption(band = "720p", exactHeight = 720),
        ),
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
    fun `proven tiers extract failure retries alt tier below wanted`() = runBlocking {
        // Tiers body carries no extractable first tier; the
        // 540p alt seed must still mint, relabelled 540p, even
        // though band truth is proven and the pick is exact.
        val transport = Fake { req ->
            when {
                req.url.contains("/tiers") -> RecipeHttpResponse(
                    200, emptyMap(), "{\"tiers\":[]}",
                )
                req.url.contains("t=540p") -> RecipeHttpResponse(
                    200, emptyMap(),
                    "https://files.example.invalid/v540.mp4",
                )
                else -> RecipeHttpResponse(404, emptyMap(), "no tier")
            }
        }
        val minted = (RecipeEngine().mint(
            provenTiersRecipe("gd_mirror"), transport,
            band = "720p", exactBand = true,
        ) as RecipeOutcome.Minted).minted
        assertEquals("540p", minted.band)
        assertTrue(transport.asked.any { it.contains("t=540p") })
        // Exact pick: never above wanted.
        assertTrue(transport.asked.none { it.contains("t=1080p") })
    }

    @Test
    fun `proven http refusal still never retries alt tier`() = runBlocking {
        // Tiers extract works, mint 404s: proven honesty stands.
        val transport = Fake { req ->
            if (req.url.contains("/tiers")) {
                RecipeHttpResponse(
                    200, emptyMap(), "[{\"file\":\"720p\"}]",
                )
            } else {
                RecipeHttpResponse(404, emptyMap(), "gone")
            }
        }
        val outcome = RecipeEngine().mint(
            provenTiersRecipe("todayfiles"), transport,
            band = "720p", exactBand = true,
        )
        assertTrue(outcome is RecipeOutcome.Failed)
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun `tiers extract retry rule is extract only`() {
        val extract = RecipeFailure(
            RecipeErrorClass.EXTRACT_FAILED, failedStep = 2,
            stepType = "extract", stepOut = "tier",
        )
        assertTrue(tiersExtractAltTierRetry(extract, true, "tier"))
        assertTrue(tiersExtractAltTierRetry(extract, false, "file_url"))
        assertFalse(tiersExtractAltTierRetry(extract, false, "slug"))
        val http = RecipeFailure(
            RecipeErrorClass.HTTP_STATUS, failedStep = 2, httpStatus = 404,
        )
        assertFalse(tiersExtractAltTierRetry(http, true, "tier"))
    }

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue(it.isFile) }.readText()

    @Test
    fun `detail player and store wiring pins`() {
        val detail = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        // printMiss is logged and resolved wider than the handle.
        assertTrue(detail.contains("playLadder printMiss"))
        assertTrue(detail.contains("printForLadderRung"))
        assertTrue(detail.contains("scopeBand"))
        // Plan-less recipe rung routes playBest, never PlayStream.
        assertTrue(detail.contains("planLessRecipe route="))
        // Candidate fallback guard at both doors.
        assertTrue(detail.contains("candidateFallback blocked planLessRecipe"))
        assertTrue(detail.contains("playPrint fallback blocked planLessRecipe"))
        assertTrue(detail.contains("stageRecipeHandle"))

        val player = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(player.contains("noPlanRecipe giveUp"))
        assertTrue(player.contains("noPlanRecipeStreamDoorAllowed"))

        val store = source(
            "App/app/src/main/kotlin/com/raddstream/app/player/PlayerSessionStore.kt",
        )
        assertTrue(store.contains("generationDrop what="))
        assertTrue(store.contains("fun stageRecipeHandle"))
        assertTrue(store.contains("fun isRecipeHandle"))
    }
}
