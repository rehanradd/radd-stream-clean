package com.raddstream.app.player.recipe

import com.google.gson.Gson
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane10b: server proof truth must reach the fallback race.
 * Backend sends duration_verdict (correct|unknown|wrong),
 * proof_stale / needs_recheck / proof_age_s (slim wire drops the
 * false flags, keeps true). Before this, the app dropped all of
 * it: a fast wrong-duration copy (Animal earnvids ~55m for a
 * 201m title) could win the parallel race over a correct copy,
 * and a >24h stale-proof copy raced in the first wave.
 * Rule: correct > unknown > wrong; fresh > proof-stale inside a
 * verdict; wrong/stale still play when they are all that exists;
 * an explicit manual/pinned pick still goes first.
 */
class Lane10bProofStaleFallbackTest {

    private fun recipe(
        id: String, rank: Int,
        verdict: String? = null, stale: Boolean? = null,
    ) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank,
        band = "720p", protocol = "progressive",
        provenAt = 1_000_000L, recipeTtlSeconds = 604_800L,
        mintTtlSeconds = 300L,
        durationVerdict = verdict, proofStale = stale,
        needsRecheck = if (stale == true || verdict == "wrong") true else null,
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

    private class Fake : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            val id = request.url.substringAfter("bridge-")
            return RecipeHttpResponse(
                200, emptyMap(),
                "<a href=\"https://files.example.invalid/$id.mp4\">",
            )
        }
    }

    private fun plan(vararg r: WireRecipe, recommended: String? = null) =
        RecipePlan(
            recipes = r.toList(), serverTimeSeconds = 1_000_100L,
            recommendedRecipeId = recommended,
        )

    @Test
    fun `wire parses proof stale and duration verdict`() {
        val json = """
            {"recipe_id":"r1","recipe_version":1,"host":"earnvids",
             "band":"720p","protocol":"progressive","proven_at":1000000,
             "recipe_ttl_seconds":604800,"mint_ttl_seconds":300,
             "duration_verdict":"wrong","duration_s":3298,
             "expected_runtime_s":12060,"proof_age_s":142920,
             "proof_stale":true,"needs_recheck":true,
             "steps":[{"type":"get",
               "url":"https://example.invalid/e/1","out":"page"}]}
        """.trimIndent()
        val r = Gson().fromJson(json, WireRecipe::class.java)
        assertEquals("wrong", r.durationVerdict)
        assertEquals(3298L, r.durationS)
        assertEquals(12060L, r.expectedRuntimeS)
        assertEquals(142920L, r.proofAgeS)
        assertEquals(true, r.proofStale)
        assertEquals(true, r.needsRecheck)
        assertEquals(2, r.durationTier())
    }

    @Test
    fun `ordered correct then unknown then wrong, fresh before stale`() {
        val ordered = plan(
            recipe("wrong", 1, verdict = "wrong"),
            recipe("stale-correct", 2, verdict = "correct", stale = true),
            recipe("unknown", 3, verdict = "unknown"),
            recipe("correct", 4, verdict = "correct"),
        ).ordered().map { it.recipeId }
        assertEquals(
            listOf("correct", "stale-correct", "unknown", "wrong"),
            ordered,
        )
    }

    @Test
    fun `recommended wrong copy never jumps a correct copy`() {
        val ordered = plan(
            recipe("wrong", 1, verdict = "wrong"),
            recipe("correct", 2, verdict = "correct"),
            recommended = "wrong",
        ).ordered().map { it.recipeId }
        assertEquals(listOf("correct", "wrong"), ordered)
    }

    @Test
    fun `fast wrong copy does not win race over correct copy`() = runBlocking {
        val transport = Fake()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("wrong", 1, verdict = "wrong"),
                recipe("correct", 2, verdict = "correct"),
            ),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("correct", minted.recipe.recipeId)
        // Wrong copy never even raced in the first wave.
        assertTrue(transport.asked.none { it.contains("bridge-wrong") })
    }

    @Test
    fun `stale correct copy waits behind fresh correct copy`() = runBlocking {
        val transport = Fake()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("stale", 1, verdict = "correct", stale = true),
                recipe("fresh", 2, verdict = "correct"),
            ),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("fresh", minted.recipe.recipeId)
        assertTrue(transport.asked.none { it.contains("bridge-stale") })
    }

    @Test
    fun `only wrong stale copy still plays as last resort`() = runBlocking {
        val attempt = RecipeRunner(transport = Fake()).mintForPlay(
            plan(recipe("only", 1, verdict = "wrong", stale = true)),
        )
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `manual pick of wrong copy is honoured first`() = runBlocking {
        val attempt = RecipeRunner(transport = Fake()).mintFrom(
            plan(
                recipe("correct", 1, verdict = "correct"),
                recipe("wrong", 2, verdict = "wrong"),
            ),
            startRecipeId = "wrong",
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("wrong", minted.recipe.recipeId)
    }

    @Test
    fun `ci main full run is never cancelled by next push`() {
        var dir: File? = File("").absoluteFile
        var yml: File? = null
        repeat(7) {
            val f = File(dir, ".github/workflows/android-ci.yml")
            if (f.isFile) yml = f
            dir = dir?.parentFile
        }
        val text = requireNotNull(yml) { "android-ci.yml not found" }.readText()
        // No plain cancel-everything: main full runs get a per-sha
        // group and cancel only for PR/branch/selective runs.
        assertTrue(!text.contains("cancel-in-progress: true"))
        assertTrue(text.contains("refs/heads/main"))
        assertTrue(text.contains("github.sha"))
        assertTrue(text.contains("test_filter"))
    }
}
