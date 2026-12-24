package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane A host census 24 Dec 2026: a Range fetch of an HLS master
 * playlist (206) poisons the variant playlist (403) on
 * earnvids/streamhg/gd_mirror; a plain master GET (200) then
 * variant+segment succeed. The probe must not send Range on a
 * manifest. Progressive copies keep the Range probe (resume proof).
 */
class HlsProbeNoRange20261224Test {

    private fun recipe(protocol: String, file: String) = WireRecipe(
        recipeId = "r1",
        recipeVersion = 1,
        rank = 1,
        host = "streamhg",
        protocol = protocol,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
            ),
        ),
    )

    private class RecordingTransport(private val file: String) : RecipeTransport {
        val asked = ArrayList<Pair<String, Map<String, String>>>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url to request.headers
            return when {
                request.url.contains("bridge") -> RecipeHttpResponse(
                    200, emptyMap(), "<a href=\"https://files.example.invalid/$file\">",
                )
                request.url.endsWith("master.m3u8") -> {
                    // Census truth: Range master -> variant 403 later.
                    if (request.headers.keys.any { it.equals("Range", true) }) {
                        RecipeHttpResponse(206, emptyMap(),
                            "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n")
                    } else {
                        RecipeHttpResponse(200, emptyMap(),
                            "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n")
                    }
                }
                request.url.endsWith("variant.m3u8") ->
                    RecipeHttpResponse(200, emptyMap(), "#EXTM3U\nseg1.ts\n")
                request.url.endsWith("seg1.ts") ->
                    RecipeHttpResponse(206, emptyMap(), "x")
                request.url.endsWith("/master") ||
                    request.url.endsWith("manifest.mpd") ->
                    RecipeHttpResponse(200, emptyMap(),
                        if (request.url.endsWith(".mpd")) "<MPD></MPD>"
                        else "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n")
                request.url.endsWith(".mp4") ->
                    RecipeHttpResponse(206, emptyMap(), "x")
                else -> RecipeHttpResponse(404, emptyMap(), "no")
            }
        }
    }

    @Test
    fun `hls master probe sends no range`() = runBlocking {
        val transport = RecordingTransport("master.m3u8")
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(recipe("hls", "master.m3u8")),
                serverTimeSeconds = 1_000_100L,
            ),
        )
        assertEquals("r1", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
        val master = transport.asked.first { it.first.endsWith("master.m3u8") }
        assertFalse(master.second.keys.any { it.equals("Range", true) })
        val segment = transport.asked.first { it.first.endsWith("seg1.ts") }
        assertTrue(segment.second.keys.any { it.equals("Range", true) })
    }

    @Test
    fun `progressive probe keeps range`() = runBlocking {
        val transport = RecordingTransport("movie.mp4")
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(recipe("progressive", "movie.mp4")),
                serverTimeSeconds = 1_000_100L,
            ),
        )
        assertEquals("r1", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
        val probe = transport.asked.first { it.first.endsWith("movie.mp4") }
        assertTrue(probe.second.keys.any { it.equals("Range", true) })
    }

    @Test
    fun `extensionless hls and dash probe send no range`() = runBlocking {
        for ((protocol, file) in listOf("hls" to "master", "dash" to "manifest.mpd")) {
            val transport = RecordingTransport(file)
            val attempt = RecipeRunner(transport = transport).mintForPlay(
                RecipePlan(
                    recipes = listOf(recipe(protocol, file)),
                    serverTimeSeconds = 1_000_100L,
                ),
            )
            assertEquals("r1", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
            val probe = transport.asked.first { it.first.endsWith(file) }
            assertFalse("$protocol $file", probe.second.keys.any { it.equals("Range", true) })
        }
    }

    @Test
    fun `mp4 labelled hls keeps range probe`() = runBlocking {
        val transport = RecordingTransport("movie.mp4")
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            RecipePlan(
                recipes = listOf(recipe("hls", "movie.mp4")),
                serverTimeSeconds = 1_000_100L,
            ),
        )
        assertEquals("r1", (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId)
        val probe = transport.asked.first { it.first.endsWith("movie.mp4") }
        assertTrue(probe.second.keys.any { it.equals("Range", true) })
    }

    @Test
    fun `engine manifest probe step sends no range`() = runBlocking {
        // Probe-first recipe: file_url comes from the fetched
        // master itself, so the engine probe step is the first
        // master fetch and must not poison the variant either.
        val transport = RecordingTransport("master.m3u8")
        val probeRecipe = WireRecipe(
            recipeId = "r2", recipeVersion = 1, rank = 1,
            host = "earnvids", protocol = "hls",
            provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://files.example.invalid/master.m3u8",
                    out = "probe",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(probeRecipe, transport)
        assertEquals(
            "https://files.example.invalid/master.m3u8",
            (outcome as RecipeOutcome.Minted).minted.fileUrl,
        )
        val probe = transport.asked.first { it.first.endsWith("master.m3u8") }
        assertFalse(probe.second.keys.any { it.equals("Range", true) })
    }
}
