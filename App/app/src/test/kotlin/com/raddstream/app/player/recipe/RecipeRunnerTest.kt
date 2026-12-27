package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hybrid recipe engine — the runner (spec §2–§4): rank walk with no server round-trip between
 * attempts, stale skip, max 2 attempts per recipe, and the mid-play re-mint re-running the
 * recipe that minted. No reporter here (null) — reporting is fire-and-forget and must never
 * change the walk; the reporter itself is covered by [RecipeReporterTest].
 */
class RecipeRunnerTest {

    private fun recipe(id: String, rank: Int, provenAt: Long = 1_000_000L): WireRecipe {
        // The bridge body names the file for this recipe, so the fake can tell them apart.
        val bridge = "https://example.invalid/bridge-$id"
        return WireRecipe(
            recipeId = id,
            recipeVersion = 1,
            rank = rank,
            provenAt = provenAt,
            recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(type = "get", url = bridge, out = "page"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                ),
            ),
        )
    }

    private fun plan(vararg recipes: WireRecipe, recommendedId: String? = null, serverTime: Long = 1_000_100L) =
        RecipePlan(
            recipes = recipes.toList(),
            serverTimeSeconds = serverTime,
            recommendedRecipeId = recommendedId,
        )

    /** Answers per bridge URL; a missing bridge is a 403, like a dead host. */
    private class FakeTransport(private val bodies: Map<String, String>) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(),
                    if (request.url.endsWith(".m3u8")) "#EXTM3U\n#EXT-X-ENDLIST" else "x")
            }
            val body = bodies[request.url]
                ?: return RecipeHttpResponse(403, emptyMap(), "forbidden")
            return RecipeHttpResponse(200, emptyMap(), body)
        }
    }

    @Test
    fun `parallel race fast rank 1 wins`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-r1" to """<a href="https://files.example.invalid/one.mp4">""",
                "https://example.invalid/bridge-r2" to """<a href="https://files.example.invalid/two.mp4">""",
            ),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(plan(recipe("r1", 1), recipe("r2", 2)))
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("https://files.example.invalid/one.mp4", minted.fileUrl)
        assertEquals("r1", minted.recipe.recipeId)
    }

    @Test
    fun `a dead rank falls to the next recipe at once`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-r2" to """<a href="https://files.example.invalid/two.mp4">""",
            ),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(plan(recipe("r1", 1), recipe("r2", 2)))
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r2", minted.recipe.recipeId)
        assertEquals("https://files.example.invalid/two.mp4", minted.fileUrl)
    }

    @Test
    fun `all ranks dead reports every failure`() = runBlocking {
        val attempt = RecipeRunner(transport = FakeTransport(emptyMap()))
            .mintForPlay(plan(recipe("r1", 1), recipe("r2", 2)))
        val failed = attempt as RecipeRunner.MintAttempt.AllFailed
        assertEquals(listOf("r1", "r2"), failed.failures.map { it.recipeId })
        assertTrue(failed.failures.all { it.failure.errorClass == RecipeErrorClass.HTTP_STATUS })
    }

    @Test
    fun `a stale recipe is skipped and never fetched`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-r2" to """<a href="https://files.example.invalid/two.mp4">""",
            ),
        )
        // r1 was proven 2 days ago with a 1-day TTL; r2 is fresh.
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, provenAt = 1_000_000L - 2 * 86_400L), recipe("r2", 2)),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r2", minted.recipe.recipeId)
        assertTrue(transport.asked.none { it.contains("bridge-r1") })
    }

    @Test
    fun `the recommended recipe goes first even when it is not rank 1`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-r1" to """<a href="https://files.example.invalid/one.mp4">""",
                "https://example.invalid/bridge-r2" to """<a href="https://files.example.invalid/two.mp4">""",
            ),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1), recipe("r2", 2), recommendedId = "r2"),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r2", minted.recipe.recipeId)
    }

    @Test
    fun `remintPlan re-runs the recipe that minted, not the recommended one`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-r1" to """<a href="https://files.example.invalid/one.mp4">""",
                "https://example.invalid/bridge-r2" to """<a href="https://files.example.invalid/two.mp4">""",
            ),
        )
        val runner = RecipeRunner(transport = transport)
        val minted = runner.remintPlan(
            plan(recipe("r1", 1), recipe("r2", 2), recommendedId = "r2")
                .copy(mintedRecipeId = "r1"),
        )
        assertEquals("r1", minted?.recipe?.recipeId)
        assertEquals("https://files.example.invalid/one.mp4", minted?.fileUrl)
        assertTrue(transport.asked.none { it.contains("bridge-r2") })
    }

    @Test
    fun `remintPlan returns null when the recipe is gone`() = runBlocking {
        val minted = RecipeRunner(transport = FakeTransport(emptyMap()))
            .remintPlan(plan(recipe("r1", 1)).copy(mintedRecipeId = "r1"))
        assertNull(minted)
    }

    @Test
    fun `play race is best plus two per wave then more copies`() = runBlocking {
        // Best+2 race first; when they all fail the NEXT copies
        // race in a further wave instead of being dropped forever.
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-r4" to "<a href=\"https://files.example.invalid/four.mp4\">",
            ),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1), recipe("r2", 2), recipe("r3", 3),
                recipe("r4", 4), recipe("r5", 5)),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r4", minted.recipe.recipeId)
    }

    @Test
    fun `one throwing recipe never kills the race`() = runBlocking {
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
                if (request.url.contains("bridge-r1")) throw IllegalStateException("bad recipe")
                if (request.url.startsWith("https://files.example.invalid/")) {
                    return RecipeHttpResponse(206, emptyMap(), "x")
                }
                return RecipeHttpResponse(200, emptyMap(),
                    "<a href=\"https://files.example.invalid/two.mp4\">")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("r1", 1), recipe("r2", 2)))
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r2", minted.recipe.recipeId)
    }

    @Test
    fun `malformed redirect fails only that copy`() = runBlocking {
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                when {
                    request.url.contains("bridge-r1") -> RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/one.mp4\">")
                    request.url.contains("bridge-r2") -> RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/two.mp4\">")
                    request.url.endsWith("one.mp4") -> RecipeHttpResponse(302,
                        mapOf("Location" to listOf("https://files.example.invalid/[bad.mp4")), "")
                    else -> RecipeHttpResponse(206, emptyMap(), "x")
                }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("r1", 1), recipe("r2", 2)))
        assertEquals("r2", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
    }

    @Test
    fun `malformed HLS variant never crowns a broken winner`() = runBlocking {
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                when {
                    request.url.contains("bridge-r1") -> RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/master.m3u8\">")
                    request.url.contains("bridge-r2") -> RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/two.mp4\">")
                    request.url.endsWith("master.m3u8") -> RecipeHttpResponse(200, emptyMap(),
                        "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\n[bad.m3u8\n")
                    else -> RecipeHttpResponse(206, emptyMap(), "x")
                }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("r1", 1), recipe("r2", 2)))
        assertEquals("r2", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
    }

    @Test
    fun `segment name with a space still probes ready`() = runBlocking {
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                when {
                    request.url.contains("bridge-r1") -> RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/master.m3u8\">")
                    request.url.endsWith("master.m3u8") -> RecipeHttpResponse(200, emptyMap(),
                        "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n")
                    request.url.endsWith("variant.m3u8") -> RecipeHttpResponse(200, emptyMap(),
                        "#EXTM3U\nseg 1.ts\n")
                    request.url.endsWith("seg%201.ts") ->
                        RecipeHttpResponse(206, emptyMap(), "x")
                    else -> RecipeHttpResponse(404, emptyMap(), "no")
                }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("r1", 1)))
        assertEquals("r1", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
    }

    @Test
    fun `lowest variant probe target Eetha master`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio0",NAME="Hindi",LANGUAGE="hi",URI="index-s1080p-a1.txt"
            #EXT-X-STREAM-INF:BANDWIDTH=3611155,RESOLUTION=1920x1080,AUDIO="audio0"
            index-s1080p-v1.txt
            #EXT-X-STREAM-INF:BANDWIDTH=1193048,RESOLUTION=960x540,AUDIO="audio0"
            index-s540p-v1.txt
            #EXT-X-STREAM-INF:BANDWIDTH=1893914,RESOLUTION=1280x720,AUDIO="audio0"
            index-s720p-v1.txt
        """.trimIndent()
        assertEquals("index-s540p-v1.txt", lowestVariantUri(master))
        assertTrue(DEFAULT_PER_RECIPE_TIMEOUT_MS in 6_001L..9_999L)
    }

    @Test
    fun `probe failure after mint carries mintedOk truth`() = runBlocking {
        // Owned fixture only (example.invalid): the bridge mints a
        // file URL, then the probe of that minted file is refused.
        // The failure must say mintedOk=true — bridge worked, file
        // broke — or ranking/log misclassify it as a mint failure.
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                if (request.url.startsWith("https://files.example.invalid/")) {
                    RecipeHttpResponse(403, emptyMap(), "forbidden")
                } else {
                    RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/one.mp4\">")
                }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("r1", 1)))
        val failed = attempt as RecipeRunner.MintAttempt.AllFailed
        assertEquals(1, failed.failures.size)
        assertEquals(403, failed.failures[0].failure.httpStatus)
        assertTrue(failed.failures[0].failure.mintedOk)
        assertTrue(
            failed.failures[0].failure.diagnosticSummary()
                .contains("mintedOk=true"),
        )
    }

    @Test
    fun `probe head raw bytes ride winner for player cache`() = runBlocking {
        val head = byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112, -1, -2, 3, 4)
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                if (request.url.startsWith("https://files.example.invalid/")) {
                    RecipeHttpResponse(
                        206,
                        mapOf("Content-Range" to listOf("bytes 0-11/1000")),
                        head.toString(Charsets.UTF_8),
                        bodyBytes = head,
                    )
                } else {
                    RecipeHttpResponse(200, emptyMap(),
                        "<a href=\"https://files.example.invalid/one.mp4\">")
                }
        }
        val minted = (RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("r1", 1)))
            as RecipeRunner.MintAttempt.Minted).minted
        assertTrue(head.contentEquals(minted.probeHeadBytes))
        assertTrue(minted.probeHeadCacheSafe)
        assertEquals(1000L, minted.probeTotalBytes)
    }
}
