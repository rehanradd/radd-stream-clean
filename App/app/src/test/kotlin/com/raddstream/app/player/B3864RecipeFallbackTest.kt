package com.raddstream.app.player

import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeHttpResponse
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipePlanCodec
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.RecipeTransport
import com.raddstream.app.viewmodel.QualitySheetMode
import com.raddstream.app.viewmodel.sheetRowsFor
import com.raddstream.app.viewmodel.verifiedDownloadOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3864 Lane A: sample serves vidout+cineverse+vidrift recipes but the app
 * exposed vidout only and never fell through. These pin: every host is
 * named/offered, refusal/timeout walks ALL recipes in rank order, a manual
 * host pick starts there and still falls back, headers survive the mint,
 * and Data Saver never silently downgrades a manual 1080p label.
 */
class B3864RecipeFallbackTest {

    private fun recipe(id: String, host: String, rank: Int, band: String = "720p") = WireRecipe(
        recipeId = id,
        recipeVersion = 1,
        rank = rank,
        host = host,
        band = band,
        protocol = "hls",
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        headers = mapOf("Referer" to "https://$host.example/"),
        // Final-media headers ride output_headers only; recipe-level
        // headers are mint-scoped and never leak to player/download.
        outputHeaders = mapOf("Referer" to "https://$host.example/"),
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/bridge-$id", out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
            ),
        ),
    )

    private fun threeHostPlan() = RecipePlan(
        recipes = listOf(
            recipe("r-vidout", "vidout", 1),
            recipe("r-cineverse", "cineverse", 2),
            recipe("r-vidrift", "vidrift", 3),
        ),
        band = "720p",
        serverTimeSeconds = 1_000_100L,
        recommendedRecipeId = "r-vidout",
    )

    /** Missing bridge = 403 refusal, like Grey's vidout. Optional hang set. */
    private class FakeTransport(
        private val bodies: Map<String, String>,
        private val hangIds: Set<String> = emptySet(),
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (hangIds.any { request.url.contains(it) }) delay(60_000L)
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(),
                    if (request.url.endsWith(".m3u8")) "#EXTM3U\n#EXT-X-ENDLIST" else "x")
            }
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(),
                    if (request.url.endsWith(".m3u8")) "#EXTM3U\n#EXT-X-ENDLIST" else "x")
            }
            val body = bodies[request.url]
                ?: return RecipeHttpResponse(403, emptyMap(), "forbidden")
            return RecipeHttpResponse(200, emptyMap(), body)
        }
    }

    private fun body(id: String) = """<a href="https://files.example.invalid/$id.m3u8">"""

    @Test fun allHostsNamedAndOffered() {
        val plan = threeHostPlan()
        assertEquals(listOf("vidout", "cineverse", "vidrift"), plan.allHostNames())
        assertEquals(
            listOf("vidout", "cineverse", "vidrift"),
            plan.hostChoices().map { it.host },
        )
        assertTrue(plan.hostChoices().all { it.band == "720p" })
    }

    @Test fun refusedVidoutFallsToCineverseWithItsHeaders() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge-r-cineverse" to body("cineverse")),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(threeHostPlan())
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("cineverse", minted.recipe.host)
        assertEquals("https://cineverse.example/", minted.headers["Referer"])
    }

    @Test fun allRefusedConsumesEveryRecipeInRankOrder() = runBlocking {
        val transport = FakeTransport(emptyMap())
        val attempt = RecipeRunner(transport = transport).mintForPlay(threeHostPlan())
        val failed = attempt as RecipeRunner.MintAttempt.AllFailed
        assertEquals(
            listOf("r-vidout", "r-cineverse", "r-vidrift"),
            failed.failures.map { it.recipeId },
        )
        assertTrue(failed.failures.all { it.failure.httpStatus == 403 })
    }

    @Test fun hangingVidoutTimesOutPerRecipeAndCineverseStillTried() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge-r-cineverse" to body("cineverse")),
            hangIds = setOf("r-vidout"),
        )
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(threeHostPlan(), perRecipeTimeoutMs = 150L)
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("cineverse", minted.recipe.host)
    }

    @Test fun manualHostPickStartsThereThenFallsBackThroughRest() = runBlocking {
        // Manual cineverse refuses, vidrift refuses, vidout works: wrap.
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge-r-vidout" to body("vidout")),
        )
        val attempt = RecipeRunner(transport = transport)
            .mintFrom(threeHostPlan(), "r-cineverse")
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("vidout", minted.recipe.host)
        // Manual host asked first; the rest join after its head start.
        assertEquals("r-cineverse",
            transport.asked.first { it.contains("bridge-") }.substringAfter("bridge-"))
    }

    @Test fun remintWalksPastRefusedCurrentRecipe() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge-r-vidrift" to body("vidrift")),
        )
        val minted = RecipeRunner(transport = transport)
            .remintPlan(threeHostPlan().copy(mintedRecipeId = "r-vidout"))
        assertEquals("vidrift", minted?.recipe?.host)
    }

    @Test fun orderedFromSkipsTriedAndMergedPlanUnionsHosts() {
        val plan = threeHostPlan()
        assertEquals(
            listOf("r-vidrift"),
            plan.orderedFrom("r-cineverse", setOf("r-cineverse", "r-vidout"))
                .map { it.recipeId },
        )
        val onlyVidout = plan.copy(recipes = plan.recipes.take(1))
        assertEquals(
            listOf("vidout", "cineverse", "vidrift"),
            onlyVidout.mergedWith(plan).allHostNames(),
        )
    }

    @Test fun codecKeepsValidHostsWhenOneRecipeInvalid() {
        val bad = recipe("r-bad", "badhost", 0).copy(steps = emptyList())
        val plan = threeHostPlan().copy(recipes = listOf(bad) + threeHostPlan().recipes)
        val decoded = RecipePlanCodec.decode(RecipePlanCodec.encode(plan))
        assertEquals(listOf("vidout", "cineverse", "vidrift"), decoded?.allHostNames())
    }

    @Test fun detailSheetExpandsHostRowsPerBand() {
        val option = QualityOption(
            band = "720p", title = "720p HD", streamId = "h1", playUrl = null,
            sizeBytes = 700_000_000L, backupHandles = emptyList(), playsHere = true,
            resumable = true, copies = 3, isProviderPage = false,
            recipePlan = threeHostPlan(), hostLabel = "vidout",
        )
        assertEquals(listOf("vidout", "cineverse", "vidrift"), option.hostNames)
        assertTrue(!option.detailLine.contains("vidout"))
        val rows = sheetRowsFor(
            LadderForScope(listOf(option), "720p", emptyList()),
            QualitySheetMode.DOWNLOAD, premiumAccess = true, freeQualityCap = "720p",
        )
        // 3889: one simple category row, all hosts hidden in plan.
        // Team B: Auto names its band; unproven 1080/480 are dead
        // honest rows, never hidden.
        assertEquals(
            listOf("Auto · Recommended · 720p", "1080p", "720p", "480p"),
            rows.map { it.title },
        )
        assertEquals(3, rows[2].option?.recipePlan?.recipes?.size)
        assertEquals(1, rows.count { it.isRecommended })
    }

    @Test fun downloadDedupeMergesSameBandHosts() {
        val qualities = threeHostPlan().recipes.map { recipe ->
            VerifiedDownloadQuality(
                quality = "720p", streamId = "h-${recipe.recipeId}",
                recipes = listOf(recipe), host = recipe.host,
            )
        }
        val options = verifiedDownloadOptions(qualities)
        assertEquals(1, options.size)
        assertEquals(listOf("vidout", "cineverse", "vidrift"), options[0].hostNames)
        assertEquals(3, options[0].recipePlan?.recipes?.size)
    }

    @Test fun dataSaverNeverCapsManual1080AndLabelNamesActual() {
        val resolved = resolveStagedStart(
            stagedStartBand = "1080p", stagedAuto = false, stagedExplicit = true,
            defaultBand = "720p", defaultBandSet = true, autoDefaultBand = "720p",
            rungBands = listOf("1080p", "720p", "480p"),
            dataSaver = true, onWifi = false,
        )
        assertEquals("1080p", resolved.band)
        assertEquals(false, resolved.capped)
        // If the actual variant is lower, the label says so.
        val state = PlayerUiState(
            qualityAuto = false, qualityBand = "1080p", playingVideoHeight = 480,
            dataSaver = true,
        )
        assertEquals("480P", state.qualityChoiceLabel)
    }
}
