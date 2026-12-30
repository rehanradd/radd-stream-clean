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
        // Explicit 1080 ceiling: 1080 races fallback-only
        // (crown prefers <=720); 2160 never races.
        assertEquals(listOf(1080, 720, 480), AutoRacePolicy.heights(phone))
        assertTrue(phone.size <= AutoRacePolicy.MAX_CANDIDATES)
        assertTrue(phone.none { it.recipe.recipeId == "r3" })
    }

    @Test
    fun `duplicate recipe band candidates mint once`() {
        val copy = recipe("r1", 1, listOf("480p", "720p"))
        val candidates = AutoRacePolicy.candidates(
            listOf(copy, copy.copy(rank = 2)),
            "480p", maxHeight = 720,
        )
        assertEquals(listOf("720p", "480p"), candidates.map { it.band })
    }

    @Test
    fun `lazy speculative bands delay secondary behind primary`() {
        val recipes = listOf(
            recipe("r1", 1, listOf("480p", "720p")),
            recipe("r2", 2, listOf("540p", "720p")),
        )
        val lazy = AutoRacePolicy.candidates(
            recipes, "480p", maxHeight = 720, lazySecondaryBands = true,
        )
        assertEquals(4, lazy.size)
        assertEquals(
            listOf("720p", "720p"),
            lazy.filter { !it.secondary }.map { it.band },
        )
        assertTrue(lazy.filter { it.secondary }.all {
            it.hedgeDelayMs >= AutoRacePolicy.LAZY_SECONDARY_MS
        })
        val full = AutoRacePolicy.candidates(recipes, "480p", maxHeight = 720)
        assertTrue(full.none { it.secondary })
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
        // >720p is fallback only: any ready <=720p copy beats it.
        assertTrue(AutoRacePolicy.crownScore(540) > AutoRacePolicy.crownScore(1080))
        assertTrue(AutoRacePolicy.crownScore(480) > AutoRacePolicy.crownScore(2160))
        assertTrue(AutoRacePolicy.crownScore(1080) > AutoRacePolicy.crownScore(360))
    }

    @Test
    fun `1080 ready first 720 mint slower than grace still crowns 720`() = runBlocking {
        // APK4406 Stranger shape: HLS/progressive 1080p probe ready
        // at once, the 720p multi-step mint lands after the 2.5 s
        // grace. Grace expiry alone crowned AUTO-1080P black.
        val transport = BandTransport(mapOf("1080p" to 10L, "720p" to 3_200L, "540p" to 5_000L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("540p", "720p", "1080p"))),
            autoRace = true, autoMaxHeight = 1080,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
    }

    @Test
    fun `1080 crowns as fallback when 720 and 540 fail`() = runBlocking {
        val transport = BandTransport(
            mapOf("1080p" to 10L, "720p" to 100L, "540p" to 100L),
            failBands = setOf("720p", "540p"),
        )
        val started = System.currentTimeMillis()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("540p", "720p", "1080p"))),
            autoRace = true, autoMaxHeight = 1080,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("1080p", minted.band)
        assertTrue("fallback waited for the bound", System.currentTimeMillis() - started < 3_000L)
    }

    @Test
    fun `single 720 candidate under auto ceiling races exact band`() = runBlocking {
        // 720+1080 title, Auto ceiling 720, plan band 480: the lone
        // 720 candidate must race, not mint 480 exact and fail.
        val transport = BandTransport(mapOf("720p" to 10L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("720p", "1080p"))),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
        assertTrue(transport.asked.none { it.contains("1080p") })
    }

    @Test
    fun `1080 only host is truthful fallback never fake 480 candidate`() {
        // Stranger APK4406 shape after the 720 ceiling: host 1
        // proves only 1080p, host 2 proves 540p/720p. The old
        // bandsFor invented a 480p candidate for host 1 (plan
        // band), mintBandFor seeded its real 1080p tier, and that
        // fake 480p crowned after the 700 ms grace while the
        // 720p mint was still in flight: AUTO label, 1080p file,
        // black. Candidates must name the proven bands only.
        val candidates = AutoRacePolicy.candidates(
            listOf(
                recipe("r1", 1, listOf("1080p")),
                recipe("r2", 2, listOf("540p", "720p")),
            ),
            "480p", maxHeight = 720,
        )
        assertEquals(listOf(1080, 720, 540), AutoRacePolicy.heights(candidates))
        assertTrue(candidates.none { it.height == 480 })
    }

    @Test
    fun `1080 only host ready first still crowns slower 720`() = runBlocking {
        val transport = BandTransport(
            mapOf("1080p" to 10L, "720p" to 3_200L, "540p" to 5_000L),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("1080p")),
                recipe("r2", 2, listOf("540p", "720p")),
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
        assertTrue(minted.fileUrl.endsWith("movie-720p.mp4"))
    }

    @Test
    fun `above ceiling best tier widens to allowed lower tier`() = runBlocking {
        // Fresh 1080p-only copy is the best truth tier; the 720p
        // copy is proof-stale (lower tier). Tier exclusion alone
        // crowned 1080p under the Auto 720 ceiling: black first
        // click. The race must widen and crown the allowed copy.
        val transport = BandTransport(
            mapOf("1080p" to 10L, "720p" to 300L),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("1080p")),
                recipe("r2", 2, listOf("720p")).copy(proofStale = true),
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
    }

    @Test
    fun `sole 1080 copy crowns honestly labelled`() = runBlocking {
        val transport = BandTransport(mapOf("1080p" to 10L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(recipe("r1", 1, listOf("1080p"))),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("1080p", minted.band)
    }

    @Test
    fun `720 fallback under 600 cap waits for slower 480`() = runBlocking {
        // Data Saver / free gate ceiling 600: a 720p-only host is
        // fallback only, exactly as 1080p is under 720.
        val transport = BandTransport(mapOf("720p" to 10L, "480p" to 3_200L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("720p")),
                recipe("r2", 2, listOf("480p")),
            ),
            autoRace = true, autoMaxHeight = 600,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("480p", minted.band)
        assertTrue(
            AutoRacePolicy.crownScore(480, maxHeight = 600) >
                AutoRacePolicy.crownScore(720, maxHeight = 600),
        )
        assertTrue(
            !AutoRacePolicy.shouldCrownImmediately(
                720, 720, hasInstantCandidate = true, maxHeight = 600,
            ),
        )
    }

    @Test
    fun `third copy allowed band widens past two 1080 only hosts`() = runBlocking {
        // APK4411: batch is best+2, race took only 2 hosts. Both
        // 1080p-only crowned black; third copy's 720p never raced,
        // manual 480p later played. Widen to the allowed copy.
        val transport = BandTransport(mapOf("1080p" to 10L, "720p" to 300L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("1080p")),
                recipe("r2", 2, listOf("1080p")),
                recipe("r3", 3, listOf("720p")),
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
        assertEquals("r3", minted.recipe.recipeId)
    }

    @Test
    fun `exact height truth beats 720 label`() = runBlocking {
        // Option labelled 720p, exact_height 1040: mint seeds the
        // 1040 tier, file is 1080-category. It must race as truthful
        // 1080 fallback, never instant-crown as fake 720.
        val mislabeled = recipe("r1", 1, listOf("720p")).copy(
            qualityOptions = listOf(
                WireQualityOption(band = "720p", exactHeight = 1040),
            ),
        )
        val candidates = AutoRacePolicy.candidates(
            listOf(mislabeled), "480p", maxHeight = 720,
        )
        assertEquals(listOf(1040), AutoRacePolicy.heights(candidates))
        assertEquals("1080p", candidates.first().band)
        val transport = BandTransport(mapOf("1040p" to 10L, "720p" to 300L))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(mislabeled, recipe("r2", 2, listOf("720p"))),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("720p", minted.band)
    }

    @Test
    fun `seed only and unknown bands are fallback only`() {
        val seed = recipe("r1", 1, listOf("720p")).copy(
            bandTruth = "seed_unproven",
            qualityOptions = listOf(
                WireQualityOption(
                    band = "720p", seedOnly = true,
                    qualityTruth = "seed_unproven",
                ),
            ),
        )
        val seedCandidates = AutoRacePolicy.candidates(
            listOf(seed), "480p", maxHeight = 720,
        )
        assertTrue(seedCandidates.all { it.height > 720 })
        val unknown = recipe("r2", 2, emptyList()).copy(band = null)
        val unknownCandidates = AutoRacePolicy.candidates(
            listOf(unknown), "480p", maxHeight = 720,
        )
        assertTrue(unknownCandidates.all { it.height > 720 })
    }

    @Test
    fun shouldWaitForInstantOnlyForHigherOnlyReadySet() {
        assertTrue(AutoRacePolicy.shouldWaitForInstant(listOf(1080), true, 2_500L))
        assertTrue(!AutoRacePolicy.shouldWaitForInstant(listOf(1080, 540), true, 2_500L))
        assertTrue(!AutoRacePolicy.shouldWaitForInstant(listOf(1080), false, 2_500L))
        assertTrue(!AutoRacePolicy.shouldWaitForInstant(
            listOf(1080), true, AutoRacePolicy.INSTANT_CANDIDATE_MAX_WAIT_MS))
        assertTrue(!AutoRacePolicy.shouldWaitForInstant(emptyList(), true, 0L))
    }

    /** Bridge delay per recipe id; file name carries the band. */
    private class HostTransport(
        private val delayMs: Map<String, Long>,
        private val failIds: Set<String> = emptySet(),
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            val id = request.url.substringAfter("bridge-").substringBefore("-")
            val band = request.url.substringAfterLast("-")
            delay(delayMs[id] ?: 0L)
            if (id in failIds) return RecipeHttpResponse(403, emptyMap(), "no")
            return RecipeHttpResponse(
                200, emptyMap(),
                "<a href=\"https://files.example.invalid/movie-$band.mp4\">",
            )
        }
    }

    @Test
    fun `hedge seat third host crowns when best pair hangs Dhurandhar shape`() = runBlocking {
        // APK4634: vidrift+cineverse (correct duration, HLS 720)
        // hung on step-scaled budgets; vstream (unknown duration)
        // was best+2 but never raced. Hedge seat must crown it.
        fun proven(id: String, rank: Int, verdict: String, protocol: String) =
            recipe(id, rank, listOf("540p", "720p", "1080p"), protocol = protocol).copy(
                servingStatus = "proven", linkProven = true,
                proofStale = true, durationVerdict = verdict,
            )
        val transport = HostTransport(mapOf("r1" to 5_000L, "r2" to 5_000L, "r3" to 10L))
        val started = System.currentTimeMillis()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                proven("r1", 1, "correct", "hls"),
                proven("r2", 2, "correct", "hls"),
                proven("r3", 3, "unknown", "progressive"),
                band = "720p",
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val elapsed = System.currentTimeMillis() - started
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r3", minted.recipe.recipeId)
        assertTrue("hedge crown took $elapsed ms", elapsed < 4_500L)
    }

    @Test
    fun `auto all failed still tries untried host in same plan`() = runBlocking {
        // Candidate cap + hedge seat race r1+r2+r3 only; r4 sits
        // untried in the same plan. Their failure must not give
        // up before r4 has had its turn.
        val transport = HostTransport(emptyMap(), failIds = setOf("r1", "r2", "r3"))
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("480p", "720p")),
                recipe("r2", 2, listOf("480p", "720p")),
                recipe("r3", 3, listOf("480p", "720p")),
                recipe("r4", 4, listOf("480p", "720p")),
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("r4", minted.recipe.recipeId)
        assertTrue(transport.asked.any { it.contains("bridge-r4-") })
    }

    @Test
    fun `auto exhausted plan fails cleanly after untried host also fails`() = runBlocking {
        val transport = HostTransport(
            emptyMap(), failIds = setOf("r1", "r2", "r3", "r4"),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("480p", "720p")),
                recipe("r2", 2, listOf("480p", "720p")),
                recipe("r3", 3, listOf("480p", "720p")),
                recipe("r4", 4, listOf("480p", "720p")),
            ),
            autoRace = true, autoMaxHeight = 720,
        )
        val failed = attempt as RecipeRunner.MintAttempt.AllFailed
        assertTrue(transport.asked.any { it.contains("bridge-r4-") })
        assertEquals(
            setOf("r1", "r2", "r3", "r4"),
            failed.racedRecipeIds.orEmpty().toSet(),
        )
        assertTrue(failed.failures.any { it.recipeId == "r4" })
    }

    @Test
    fun `soft deadline answers AllFailed for wave fetch when more copies exist`() = runBlocking {
        val transport = HostTransport(mapOf("r1" to 5_000L, "r2" to 5_000L))
        val started = System.currentTimeMillis()
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("r1", 1, listOf("720p"), protocol = "hls"),
                recipe("r2", 2, listOf("720p"), protocol = "hls"),
                band = "720p",
            ).copy(hasMoreRecipes = true, totalRecipes = 8),
            perRecipeTimeoutMs = 600L,
            autoRace = true, autoMaxHeight = 720,
        )
        val elapsed = System.currentTimeMillis() - started
        val failed = attempt as RecipeRunner.MintAttempt.AllFailed
        assertTrue(failed.softDeadlineHit)
        assertEquals(setOf("r1", "r2"), failed.racedRecipeIds.orEmpty().toSet())
        assertTrue("deadline took $elapsed ms", elapsed < 3_000L)
    }

    @Test
    fun softDeadlineOnlyWhenMoreWavesExist() {
        assertTrue(AutoRacePolicy.softDeadlineApplies(true, 8, 3, 0))
        assertTrue(AutoRacePolicy.softDeadlineApplies(null, 8, 3, 0))
        assertTrue(!AutoRacePolicy.softDeadlineApplies(false, 3, 3, 0))
        assertTrue(!AutoRacePolicy.softDeadlineApplies(null, null, 3, 0))
        assertTrue(!AutoRacePolicy.softDeadlineApplies(null, 6, 3, 3))
    }

    @Test
    fun `crown correct duration beats unknown duration hedge`() {
        val correct = recipe("r1", 1, listOf("720p")).copy(durationVerdict = "correct")
        val unknown = recipe("r3", 3, listOf("720p")).copy(durationVerdict = "unknown")
        val ready = AutoRacePolicy.candidates(
            listOf(unknown), "720p", maxHeight = 720,
        ).map { it to "unknown" } + AutoRacePolicy.candidates(
            listOf(correct), "720p", maxHeight = 720,
        ).map { it to "correct" }
        assertEquals("correct", AutoRacePolicy.crown(ready, maxHeight = 720)?.second)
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
