package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.AutoRacePolicy
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.heldGraceMs
import com.raddstream.app.player.recipe.mintWarmJoinReusable
import com.raddstream.app.player.recipe.subtitleChainTier
import com.raddstream.app.player.recipe.MintedRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4673 Steps (2026) title29/unit61: embedded Urdu proven
 * (14 subs incl ur, Hindi audio) on vidrift; vidout proven-none,
 * cineverse unknown. Urdu missing in player + fullscreen
 * restart/glitch. Root: 250/300ms grace crowned proven-none
 * copy while Urdu mint pending; fullscreen re-raced instead of
 * joining inline mint.
 */
class StepsUrdu4673Test {

    private fun recipe(
        id: String,
        host: String,
        truth: String?,
        subs: List<String> = emptyList(),
        rank: Int = 1,
    ) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = host,
        band = "720p", protocol = "hls", provenAt = 1_000_000L,
        subtitleTruth = truth, subtitleLanguages = subs,
        audioLanguages = listOf("hi"), durationVerdict = "correct",
    )

    private val vidrift = recipe(
        "r1", "vidrift", "manifest_proven",
        listOf("ar", "bn", "de", "en", "es", "fr", "hi", "ur"), rank = 1,
    )
    private val vidout = recipe("r2", "vidout", "manifest_proven_none", rank = 2)
    private val cineverse = recipe("r3", "cineverse", "unknown", rank = 3)

    @Test
    fun urduChainTierStepsCopyOrder() {
        assertEquals(0, subtitleChainTier(vidrift, "Urdu"))
        // Unknown may carry Urdu: beats proven-none, loses to proven.
        assertEquals(4, subtitleChainTier(cineverse, "Urdu"))
        assertEquals(5, subtitleChainTier(vidout, "Urdu"))
        // Hindi pair then English chain.
        val hindiOnly = recipe("h", "h", "manifest_proven", listOf("hi"))
        val englishOnly = recipe("e", "e", "manifest_proven", listOf("en"))
        assertEquals(1, subtitleChainTier(hindiOnly, "Urdu"))
        assertEquals(2, subtitleChainTier(englishOnly, "Urdu"))
        assertEquals(0, subtitleChainTier(englishOnly, "English"))
        // No preference / Off: generic truth, unchanged.
        assertEquals(0, subtitleChainTier(vidrift, null))
        assertEquals(1, subtitleChainTier(vidout, "Off"))
        assertEquals(2, subtitleChainTier(cineverse, null))
    }

    @Test
    fun planOrderedPutsUrduCopyFirst() {
        val plan = RecipePlan(
            recipes = listOf(vidout, cineverse, vidrift),
            subtitleLanguage = "Urdu",
        )
        assertEquals(
            listOf("vidrift", "cineverse", "vidout"),
            plan.ordered().map { it.host },
        )
    }

    @Test
    fun autoRaceWaitsBoundedForUrduCopy() {
        // Ready proven-none (tier5), Urdu pending: wait, bounded.
        assertTrue(AutoRacePolicy.shouldWaitForTrackTruth(listOf(5), true, 250L))
        assertTrue(AutoRacePolicy.shouldWaitForTrackTruth(listOf(5), true, 3_999L))
        assertFalse(AutoRacePolicy.shouldWaitForTrackTruth(listOf(5), true, 4_000L))
        assertFalse(AutoRacePolicy.shouldWaitForTrackTruth(listOf(5), false, 250L))
        assertFalse(AutoRacePolicy.shouldWaitForTrackTruth(emptyList(), true, 0L))
    }

    @Test
    fun plainWaveHeldGraceTrackTruth() {
        val plan = RecipePlan(
            recipes = listOf(vidrift, vidout), subtitleLanguage = "Urdu",
        )
        val held = 1 to MintedRecipe(
            recipe = vidout, fileUrl = "https://example.invalid/v",
            headers = emptyMap(), mintedAtMs = 0L, band = "720p",
        )
        val waves = listOf(listOf(vidrift) to 0L, listOf(vidout) to 0L)
        assertEquals(
            PlayRaceCrown.TRACK_TRUTH_GRACE_MS,
            heldGraceMs(held, waves, setOf(0), plan),
        )
        // No earlier pending wave: normal grace, fallback plays.
        assertEquals(
            PlayRaceCrown.TRUTH_GRACE_MS,
            heldGraceMs(held, waves, emptySet(), plan),
        )
        assertFalse(
            PlayRaceCrown.heldCrowns(1, setOf(0), 300L, PlayRaceCrown.TRACK_TRUTH_GRACE_MS),
        )
        assertTrue(
            PlayRaceCrown.heldCrowns(1, setOf(0), 4_000L, PlayRaceCrown.TRACK_TRUTH_GRACE_MS),
        )
    }

    @Test
    fun inlineTransferJoinsMintPastWarmFreshWindow() {
        val mintedAt = 1_000_000L
        val later = mintedAt + 180_000L // inline played 3 min
        fun reusable(inline: Boolean) = mintWarmJoinReusable(
            entryReleaseId = 61, entryBand = "auto-race", printReleaseId = 61,
            planBand = "720p", winnerRecipeId = "r1",
            planRecipeIds = listOf("r1", "r2"), mintedAtMs = mintedAt,
            mintTtlSeconds = 600L, nowMs = later, winnerBand = "720p",
            autoMaxHeight = 720, inlineTransfer = inline,
        )
        assertFalse(reusable(false)) // 90s warm window passed
        assertTrue(reusable(true)) // same copy already playing inline
    }
}
