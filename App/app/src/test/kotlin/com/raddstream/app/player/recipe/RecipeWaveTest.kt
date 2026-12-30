package com.raddstream.app.player.recipe

import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.WirePlayRequest
import com.raddstream.app.network.models.WirePlayResponse
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave recipes: batch 3 + has_more_recipes/total_recipes; all-fail
 * silently fetches the next ranked batch excluding tried ids until
 * a copy mints or truly no more. Decision, accumulation, stop.
 */
class RecipeWaveTest {

    private fun recipe(id: String, rank: Int) = WireRecipe(
        recipeId = id,
        recipeVersion = 1,
        rank = rank,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/bridge-$id", out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
            ),
        ),
    )

    private fun plan(
        ids: List<String>,
        hasMore: Boolean?,
        total: Int?,
        tried: List<String> = emptyList(),
    ) = RecipePlan(
        recipes = ids.mapIndexed { i, id -> recipe(id, i + 1) },
        serverTimeSeconds = 1_000_100L,
        hasMoreRecipes = hasMore,
        totalRecipes = total,
        triedRecipeIds = tried,
    )

    /** Only [liveId]'s bridge answers; every other copy refuses. */
    private class FakeTransport(private val liveId: String?) : RecipeTransport {
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            return if (liveId != null && request.url.endsWith("bridge-$liveId")) {
                RecipeHttpResponse(200, emptyMap(), "https://files.example.invalid/$liveId.mp4")
            } else {
                RecipeHttpResponse(403, emptyMap(), "forbidden")
            }
        }
    }

    @Test
    fun `has_more true fetches, has_more false stops`() {
        assertTrue(RecipeWavePolicy.shouldFetchNextWave(true, 9, listOf("a", "b", "c"), 0))
        assertFalse(RecipeWavePolicy.shouldFetchNextWave(false, 9, listOf("a", "b", "c"), 0))
        assertFalse(RecipeWavePolicy.shouldFetchNextWave(false, null, listOf("a"), 0))
    }

    @Test
    fun `total reached stops even when has_more disagrees`() {
        assertFalse(
            RecipeWavePolicy.shouldFetchNextWave(
                true, 6, listOf("a", "b", "c", "d", "e", "f"), 1,
            ),
        )
        assertTrue(
            RecipeWavePolicy.shouldFetchNextWave(true, 6, listOf("a", "b", "c"), 1),
        )
    }

    @Test
    fun `unknown has_more probes but wave ceiling stops`() {
        assertTrue(RecipeWavePolicy.shouldFetchNextWave(null, null, listOf("a", "b", "c"), 0))
        assertFalse(
            RecipeWavePolicy.shouldFetchNextWave(
                true, 999, listOf("a"), RecipeWavePolicy.MAX_WAVE_FETCHES,
            ),
        )
    }

    @Test
    fun `exclude accumulation grows distinct in order`() {
        var tried = RecipeWavePolicy.accumulateTried(emptyList(), listOf("a", "b", "c"))
        tried = RecipeWavePolicy.accumulateTried(tried, listOf("c", "d", " ", null, "e"))
        tried = RecipeWavePolicy.accumulateTried(tried, listOf("f", "g", "h"))
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h"), tried)
    }

    @Test
    fun `fresh recipes drop tried ids, all-tried batch is empty`() {
        val batch = listOf(recipe("a", 1), recipe("d", 2), recipe("e", 3))
        assertEquals(
            listOf("d", "e"),
            RecipeWavePolicy.freshRecipes(batch, listOf("a", "b", "c")).map { it.recipeId },
        )
        assertTrue(
            RecipeWavePolicy.freshRecipes(batch, listOf("a", "d", "e")).isEmpty(),
        )
    }

    @Test
    fun `dead ids exclude only deterministic failures, timeout stays eligible`() {
        val failures = listOf(
            RecipeRunner.AttemptFailure("dead403",
                RecipeFailure(RecipeErrorClass.HTTP_STATUS, httpStatus = 403)),
            RecipeRunner.AttemptFailure("slow",
                RecipeFailure(RecipeErrorClass.TIMEOUT)),
            RecipeRunner.AttemptFailure("net",
                RecipeFailure(RecipeErrorClass.NETWORK)),
            RecipeRunner.AttemptFailure("extract",
                RecipeFailure(RecipeErrorClass.EXTRACT_FAILED)),
            RecipeRunner.AttemptFailure("gone",
                RecipeFailure(RecipeErrorClass.HTTP_STATUS, httpStatus = 410)),
            RecipeRunner.AttemptFailure("busy",
                RecipeFailure(RecipeErrorClass.HTTP_STATUS, httpStatus = 503)),
        )
        assertEquals(
            listOf("dead403", "extract", "gone"),
            RecipeWavePolicy.deadIds(failures),
        )
    }

    @Test
    fun `wave2 fetched with wave1 excluded and its winner plays`() = runBlocking {
        val excludes = ArrayList<List<String>>()
        val outcome = raceRecipeWaves(
            initialPlan = plan(listOf("a", "b", "c"), hasMore = true, total = 6),
            runner = RecipeRunner(transport = FakeTransport(liveId = "e")),
            fetchNextWave = { exclude ->
                excludes += exclude
                plan(listOf("d", "e", "f"), hasMore = false, total = 6)
            },
        )
        assertEquals(listOf(listOf("a", "b", "c")), excludes)
        val minted = (outcome.attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("e", minted.recipe.recipeId)
        assertEquals(1, outcome.waveFetches)
        // Tried wave-1 ids ride the winning plan for first-frame fail.
        assertEquals(listOf("a", "b", "c"), outcome.plan.triedRecipeIds)
        assertEquals(false, outcome.plan.hasMoreRecipes)
    }

    @Test
    fun `untried plan copy re-served in next wave stays fresh`() = runBlocking {
        // Auto subset raced a+b only; c was in the plan but never
        // tried. Marking the whole plan raced dropped c when the
        // server re-served it — it must stay fresh and play.
        val excludes = ArrayList<List<String>>()
        val outcome = raceRecipeWaves(
            initialPlan = plan(listOf("a", "b", "c"), hasMore = true, total = 5),
            runner = RecipeRunner(transport = FakeTransport(liveId = "c")),
            firstAttempt = {
                RecipeRunner.MintAttempt.AllFailed(
                    failures = listOf("a", "b").map { id ->
                        RecipeRunner.AttemptFailure(
                            id,
                            RecipeFailure(RecipeErrorClass.HTTP_STATUS, httpStatus = 403),
                        )
                    },
                    racedRecipeIds = listOf("a", "b"),
                )
            },
            fetchNextWave = { exclude ->
                excludes += exclude
                plan(listOf("c", "d"), hasMore = false, total = 5)
            },
        )
        assertEquals(listOf(listOf("a", "b")), excludes)
        val minted = (outcome.attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("c", minted.recipe.recipeId)
        assertEquals(1, outcome.waveFetches)
    }

    @Test
    fun `wave3 accumulates wave1 and wave2 excludes`() = runBlocking {
        val excludes = ArrayList<List<String>>()
        val batches = listOf(
            plan(listOf("d", "e", "f"), hasMore = true, total = 9),
            plan(listOf("g", "h", "i"), hasMore = false, total = 9),
        )
        var next = 0
        val outcome = raceRecipeWaves(
            initialPlan = plan(listOf("a", "b", "c"), hasMore = true, total = 9),
            runner = RecipeRunner(transport = FakeTransport(liveId = "i")),
            fetchNextWave = { exclude -> excludes += exclude; batches[next++] },
        )
        assertEquals(
            listOf(
                listOf("a", "b", "c"),
                listOf("a", "b", "c", "d", "e", "f"),
            ),
            excludes,
        )
        assertEquals(
            "i",
            (outcome.attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
        assertEquals(2, outcome.waveFetches)
    }

    @Test
    fun `has_more false never fetches another wave`() = runBlocking {
        var fetches = 0
        val outcome = raceRecipeWaves(
            initialPlan = plan(listOf("a", "b", "c"), hasMore = false, total = 3),
            runner = RecipeRunner(transport = FakeTransport(liveId = null)),
            fetchNextWave = { fetches++; null },
        )
        assertEquals(0, fetches)
        assertTrue(outcome.attempt is RecipeRunner.MintAttempt.AllFailed)
        assertEquals(listOf("a", "b", "c"), outcome.plan.triedRecipeIds)
    }

    @Test
    fun `re-served tried batch stops as truly no more`() = runBlocking {
        var fetches = 0
        val outcome = raceRecipeWaves(
            initialPlan = plan(listOf("a", "b", "c"), hasMore = null, total = null),
            runner = RecipeRunner(transport = FakeTransport(liveId = null)),
            fetchNextWave = {
                fetches++
                plan(listOf("a", "b", "c"), hasMore = true, total = null)
            },
        )
        assertEquals(1, fetches)
        assertTrue(outcome.attempt is RecipeRunner.MintAttempt.AllFailed)
        assertEquals(false, outcome.plan.hasMoreRecipes)
    }

    @Test
    fun `blank id wave batch is never fresh and duplicates dedupe`() {
        val blank = recipe("a", 1).copy(recipeId = " ")
        val batch = listOf(blank, recipe("d", 2), recipe("d", 3), recipe("e", 4))
        assertEquals(
            listOf("d", "e"),
            RecipeWavePolicy.freshRecipes(batch, listOf("a")).map { it.recipeId },
        )
        // Blank-only wave answer = truly no more, not a re-race loop.
        assertTrue(RecipeWavePolicy.freshRecipes(listOf(blank), listOf("a")).isEmpty())
    }

    @Test
    fun `auto wave round cap binds even with a staged plan`() {
        assertTrue(RecipeWavePolicy.shouldAutoWave(true, 999, listOf("a"), 0))
        assertFalse(
            RecipeWavePolicy.shouldAutoWave(
                true, 999, listOf("a"), RecipeWavePolicy.MAX_WAVE_FETCHES,
            ),
        )
        assertFalse(RecipeWavePolicy.shouldAutoWave(false, 999, listOf("a"), 0))
    }

    @Test
    fun `wave answer omitting total keeps running total truth`() = runBlocking {
        val batches = listOf(
            // Wave 2 omits has_more/total; wave 3 must still stop at 6.
            plan(listOf("d", "e", "f"), hasMore = null, total = null),
        )
        var next = 0
        val outcome = raceRecipeWaves(
            initialPlan = plan(listOf("a", "b", "c"), hasMore = true, total = 6),
            runner = RecipeRunner(transport = FakeTransport(liveId = null)),
            fetchNextWave = { batches[next++] },
        )
        assertEquals(1, next)
        assertEquals(6, outcome.plan.totalRecipes)
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), outcome.plan.triedRecipeIds)
    }

    @Test
    fun `cancelling during wave fetch stops the waves`() = runBlocking {
        var fetches = 0
        val job = async {
            raceRecipeWaves(
                initialPlan = plan(listOf("a", "b", "c"), hasMore = true, total = 9),
                runner = RecipeRunner(transport = FakeTransport(liveId = null)),
                fetchNextWave = {
                    fetches++
                    delay(10_000)
                    plan(listOf("d", "e", "f"), hasMore = false, total = 9)
                },
            )
        }
        // Mint retry tiers take their own time before the wave
        // fetch starts: wait for the fetch, then cancel inside it.
        var waitedMs = 0
        while (fetches == 0 && waitedMs < 15_000) {
            delay(25)
            waitedMs += 25
        }
        assertEquals(1, fetches)
        job.cancel()
        val cancelled = try {
            job.await(); false
        } catch (_: CancellationException) {
            true
        }
        assertTrue(cancelled)
        assertEquals(1, fetches)
    }

    @Test
    fun `wire parses has_more and total, request sends exclude and batch`() {
        val gson = buildRaddGson()
        val response = gson.fromJson(
            """{"playable":true,"recipes":[],"has_more_recipes":true,"total_recipes":9}""",
            WirePlayResponse::class.java,
        )
        assertEquals(true, response.hasMoreRecipes)
        assertEquals(9, response.totalRecipes)
        val json = gson.toJson(
            WirePlayRequest(
                releaseId = 7,
                quality = "720p",
                excludeRecipeIds = listOf("a", "b", "c"),
                batchLimit = RecipeWavePolicy.BATCH_LIMIT,
            ),
        )
        assertTrue(json.contains("\"exclude_recipe_ids\":[\"a\",\"b\",\"c\"]"))
        assertTrue(json.contains("\"batch_limit\":3"))
        // First wave sends no exclude field at all.
        assertFalse(gson.toJson(WirePlayRequest(releaseId = 7)).contains("exclude_recipe_ids"))
    }
}
