package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auto all-band race: fastest ready wins, higher band inside the
 * grace window preferred, manual band exact, caps honoured.
 */
class AutoRaceTest {

    private fun recipe(id: String, rank: Int, bands: List<String>, protocol: String? = "progressive") =
        WireRecipe(
            recipeId = id,
            recipeVersion = 1,
            rank = rank,
            host = "host-$id",
            band = bands.maxOrNull(),
            protocol = protocol,
            provenAt = 1_000_000L,
            recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            qualityOptions = bands.map { WireQualityOption(band = it) },
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/bridge-$id-\${band}",
                    out = "page",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                ),
            ),
        )

    private fun plan(vararg recipes: WireRecipe, band: String? = "480p") = RecipePlan(
        recipes = recipes.toList(),
        band = band,
        serverTimeSeconds = 1_000_100L,
    )

    /** Bridge delay per band; file name carries the band. */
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
            delay(delayMs[band] ?: 0L)
            if (band in failBands) return RecipeHttpResponse(403, emptyMap(), "no")
            return RecipeHttpResponse(
                200, emptyMap(),
                "<a href=\"https://files.example.invalid/movie-$band.mp4\">",
            )
        }
    }

    @Test
    fun `720 crowns at once 1080 inside grace does not steal`() = runBlocking {
        val transport = BandTransport(mapOf("480p" to 10L, "720p" to 50L, "1080p" to 250L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("480p", "720p", "1080p"))),
            autoRace = true, autoMaxHeight = 1080,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
        assertTrue(minted.fileUrl.endsWith("movie-720p.mp4"))
    }

    @Test
    fun `fastest wins when higher band misses grace and loser cancels`() = runBlocking {
        val transport = BandTransport(mapOf("480p" to 10L, "720p" to 50L, "1080p" to 5_000L))
        val started = System.currentTimeMillis()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("480p", "720p", "1080p"))),
            autoRace = true, autoMaxHeight = 1080,
        )
        val elapsed = System.currentTimeMillis() - started
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        // 720 ready inside grace after 480, 1080 far outside it.
        assertEquals("720p", minted.band)
        assertTrue("race waited $elapsed ms for a loser", elapsed < 3_000L)
    }

    @Test
    fun `manual band exact never seed retries another tier`() = runBlocking {
        val transport = BandTransport(emptyMap(), failBands = setOf("720p"))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("720p", "1080p")), band = "720p"),
            autoRace = false,
        )
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
        assertTrue(transport.asked.none { it.contains("1080p") })
    }

    @Test
    fun `policy caps height drops sub480 and caps candidates`() {
        val recipes = listOf(
            recipe("r1", 1, listOf("360p", "480p", "720p", "1080p", "2160p")),
            recipe("r2", 2, listOf("360p", "480p", "720p", "1080p", "2160p")),
            recipe("r3", 3, listOf("1080p")),
        )
        val capped = AutoRacePolicy.candidates(recipes, "480p", maxHeight = 600)
        assertEquals(listOf(480), AutoRacePolicy.heights(capped))
        assertEquals(2, capped.size)
        val phone = AutoRacePolicy.candidates(recipes, "480p", maxHeight = 1080)
        assertEquals(listOf(1080, 720, 480), AutoRacePolicy.heights(phone))
        assertTrue(phone.size <= AutoRacePolicy.MAX_CANDIDATES)
        assertTrue(phone.none { it.recipe.recipeId == "r3" })
    }

    @Test
    fun `hls master races once at highest allowed band`() {
        val candidates = AutoRacePolicy.candidates(
            listOf(recipe("r1", 1, listOf("480p", "720p", "1080p"), protocol = "hls")),
            "480p", maxHeight = 720,
        )
        assertEquals(1, candidates.size)
        assertEquals("720p", candidates.first().band)
    }

    @Test
    fun `720 crowns immediately 540 waits grace`() {
        assertTrue(AutoRacePolicy.shouldCrownImmediately(720, 1080))
        // 1080 probe-first must not steal from a 720 candidate:
        // first frame, not probe, is the race (APK4397 black).
        assertTrue(!AutoRacePolicy.shouldCrownImmediately(1080, 1080, hasInstantCandidate = true))
        assertTrue(AutoRacePolicy.shouldCrownImmediately(1080, 1080, hasInstantCandidate = false))
        assertTrue(!AutoRacePolicy.shouldCrownImmediately(540, 1080))
        assertTrue(!AutoRacePolicy.shouldCrownImmediately(480, 720))
        assertTrue(AutoRacePolicy.shouldCrownImmediately(540, 540))
        assertTrue(AutoRacePolicy.crownScore(720) > AutoRacePolicy.crownScore(1080))
        assertTrue(AutoRacePolicy.crownScore(1080) > AutoRacePolicy.crownScore(540))
    }

    @Test
    fun graceWaitsForPending720() {
        // 700ms grace crowned 1080 before the 720 mint finished.
        assertEquals(
            AutoRacePolicy.INSTANT_CANDIDATE_GRACE_MS,
            AutoRacePolicy.graceMs(1080, instantCandidatePending = true),
        )
        assertTrue(AutoRacePolicy.INSTANT_CANDIDATE_GRACE_MS > AutoRacePolicy.HIGHER_BAND_GRACE_MS)
        assertEquals(
            AutoRacePolicy.HIGHER_BAND_GRACE_MS,
            AutoRacePolicy.graceMs(1080, instantCandidatePending = false),
        )
        assertEquals(
            AutoRacePolicy.HIGHER_BAND_GRACE_MS,
            AutoRacePolicy.graceMs(540, instantCandidatePending = true),
        )
    }
}
