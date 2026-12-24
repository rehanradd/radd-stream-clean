package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4503 Limrun: median 2.54s pass 19/20 but Dhurandhar >30s
 * stuck, Pushpa 24.9 John 16.5 GoT 14.2 Squid 13.7; wrong
 * content Stranger music total 3:25, Dangal dance, Jawan
 * mismatch, Naruto Shippuden. Mint-ready is not frame-ready and
 * not identity: a progressive copy probes fast (moov wait after
 * crown) and an unknown-duration clip can crown wrong content.
 * The probe itself must read identity: HLS EXTINF sum and
 * progressive total size vs expected runtime.
 */
class FirstFrameIdentity20261224Test {

    private fun recipe(
        id: String,
        protocol: String,
        verdict: String = "unknown",
        expectedS: Long = 3000,
    ) = WireRecipe(
        recipeId = id,
        recipeVersion = 1,
        rank = 1,
        host = id,
        protocol = protocol,
        durationVerdict = verdict,
        expectedRuntimeS = expectedS,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(
                type = "get",
                url = "https://example.invalid/bridge-$id",
                out = "page",
            ),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+",
                out = "file_url",
            ),
        ),
    )

    private class FakeTransport(
        private val bodies: Map<String, String>,
        private val headers: Map<String, Map<String, List<String>>> = emptyMap(),
    ) : RecipeTransport {
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            val body = bodies[request.url]
                ?: return RecipeHttpResponse(403, emptyMap(), "forbidden")
            val status = if (request.headers.containsKey("Range")) 206 else 200
            return RecipeHttpResponse(status, headers[request.url].orEmpty(), body)
        }
    }

    private fun plan(recipe: WireRecipe) = RecipePlan(
        recipes = listOf(recipe),
        serverTimeSeconds = 1_000_100L,
        recommendedRecipeId = recipe.recipeId,
    )

    private fun playlist(totalS: Int): String {
        val seg = 10
        val count = totalS / seg
        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:$seg\n")
        for (i in 0 until count) {
            sb.append("#EXTINF:$seg.0,\nseg$i.ts\n")
        }
        sb.append("#EXT-X-ENDLIST\n")
        return sb.toString()
    }

    @Test
    fun `hls music clip total 3m25 never crowns for a 50m episode`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-music" to
                    "<a href=\"https://files.example.invalid/music.m3u8\">",
                "https://files.example.invalid/music.m3u8" to playlist(200),
                "https://files.example.invalid/seg0.ts" to "x",
            ),
        )
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("music", "hls")))
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
    }

    @Test
    fun `hls correct duration crowns`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-ep" to
                    "<a href=\"https://files.example.invalid/ep.m3u8\">",
                "https://files.example.invalid/ep.m3u8" to playlist(3000),
                "https://files.example.invalid/seg0.ts" to "x",
            ),
        )
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("ep", "hls", verdict = "correct")))
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `progressive dance clip total size never crowns for a feature`() = runBlocking {
        // Dangal 161m expected; a 40MB file cannot be that feature
        // at any watchable bitrate.
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-dance" to
                    "<a href=\"https://files.example.invalid/dance.mp4\">",
                "https://files.example.invalid/dance.mp4" to "x".repeat(1024),
            ),
            headers = mapOf(
                "https://files.example.invalid/dance.mp4" to mapOf(
                    "Content-Range" to listOf("bytes 0-65535/40000000"),
                ),
            ),
        )
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("dance", "progressive", expectedS = 9660)))
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
    }

    @Test
    fun `progressive feature size crowns`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-film" to
                    "<a href=\"https://files.example.invalid/film.mp4\">",
                "https://files.example.invalid/film.mp4" to "x".repeat(1024),
            ),
            headers = mapOf(
                "https://files.example.invalid/film.mp4" to mapOf(
                    "Content-Range" to listOf("bytes 0-65535/1400000000"),
                ),
            ),
        )
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe("film", "progressive", expectedS = 9660)))
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `race stagger hedges progressive and unknown behind correct hls`() {
        val hls = recipe("hls", "hls", verdict = "correct")
        val progCorrect = recipe("prog", "progressive", verdict = "correct")
        val progUnknown = recipe("unk", "progressive", verdict = "unknown")
        val wave = listOf(hls, progCorrect, progUnknown)
        assertEquals(0L, raceStaggerMs(hls, wave, 0, 0L))
        assertTrue(raceStaggerMs(progCorrect, wave, 1, 0L) >= 400L)
        assertTrue(
            raceStaggerMs(progUnknown, wave, 2, 0L) >
                raceStaggerMs(progCorrect, wave, 1, 0L),
        )
        // No correct copy in wave: no added wait, play-first.
        val unknownWave = listOf(progUnknown)
        assertEquals(0L, raceStaggerMs(progUnknown, unknownWave, 0, 0L))
    }
}
