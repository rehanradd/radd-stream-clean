package com.raddstream.app.player

import androidx.media3.common.Player
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Play-fallback P0 pins (23 Dec 2026):
 *  P0-1 locked non-HLS copy still hops before the first frame;
 *  P0-2 phase = rendered frame, never READY / IDLE-after-error;
 *  P0-3 working lower band rescues a refused band, tried-walk resets
 *       on a fresh press;
 *  P0-5 start deadlines stay armed on a READY-but-black copy and the
 *       budgets stay ordered rung < watchdog < give-up.
 */
class PlayFallbackP0Test {

    private val record = FailoverRecord(1, 1, "print", "failed", "hop")

    @Test
    fun `locked non-HLS hops to bundle fallback before first frame`() {
        val backup = FailoverDecision.AdvanceBackup(0, "backup", "https://x.test", record)
        assertEquals(
            backup,
            lockedCopyDecision(
                backup, locked = true, isHls = false,
                sameCopyRetryUsed = true, beforeFirstFrame = true,
            ),
        )
        val advance = FailoverDecision.Advance(2, "720p", record)
        assertEquals(
            advance,
            lockedCopyDecision(
                advance, locked = true, isHls = false,
                sameCopyRetryUsed = true, currentIndex = 0,
                beforeFirstFrame = true,
            ),
        )
    }

    @Test
    fun `locked non-HLS after first frame keeps retry-once then handoff`() {
        val backup = FailoverDecision.AdvanceBackup(0, "backup", "https://x.test", record)
        assertTrue(
            lockedCopyDecision(
                backup, locked = true, isHls = false,
                sameCopyRetryUsed = false, beforeFirstFrame = false,
            ) is FailoverDecision.RetrySame,
        )
        assertTrue(
            lockedCopyDecision(
                backup, locked = true, isHls = false,
                sameCopyRetryUsed = true, beforeFirstFrame = false,
            ) is FailoverDecision.Handoff,
        )
    }

    private fun recipe(id: String, host: String, rank: Int, band: String) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = host, band = band,
        protocol = "progressive", provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L, mintTtlSeconds = 300L,
        steps = listOf(WireRecipeStep(type = "get", url = "https://example.invalid/$id", out = "page")),
    )

    @Test
    fun `working 720 rescues refused 1080 when no same-band copy is left`() {
        val plan = RecipePlan(
            recipes = listOf(
                recipe("a", "vidout", 1, "1080p"),
                recipe("b", "cineverse", 2, "720p"),
                recipe("c", "vidrift", 3, "480p"),
            ),
            band = "1080p", recommendedRecipeId = "a", mintedRecipeId = "a",
        )
        val next = plan.nextRecipeAfter("a", setOf("a"), band = "1080p")
        assertEquals("b", next?.recipeId)
        // The rescue mints/labels at its own band, never the refused one.
        assertEquals("720p", plan.effectiveBandFor(next!!, "1080p"))
        // And the walk continues downward, then terminates.
        assertEquals("c", plan.nextRecipeAfter("b", setOf("a", "b"), band = "720p")?.recipeId)
        assertNull(plan.nextRecipeAfter("c", setOf("a", "b", "c"), band = "480p"))
    }

    @Test
    fun `same-band copy still wins over lower rescue, higher never rescues`() {
        val plan = RecipePlan(
            recipes = listOf(
                recipe("a", "vidout", 1, "1080p"),
                recipe("b", "cineverse", 2, "720p"),
                recipe("d", "vidrift", 3, "1080p"),
            ),
            band = "1080p", recommendedRecipeId = "a", mintedRecipeId = "a",
        )
        assertEquals("d", plan.nextRecipeAfter("a", setOf("a"), band = "1080p")?.recipeId)
        assertEquals(
            "1080p",
            plan.effectiveBandFor(plan.recipeById("d")!!, "1080p"),
        )
        // Refused 720p with only a 1080p copy left: no upward rescue
        // (quality lock / Data Saver / premium gate stay honest).
        val upOnly = RecipePlan(
            recipes = listOf(
                recipe("a", "vidout", 1, "720p"),
                recipe("b", "cineverse", 2, "1080p"),
            ),
            band = "720p", recommendedRecipeId = "a", mintedRecipeId = "a",
        )
        assertNull(upOnly.nextRecipeAfter("a", setOf("a"), band = "720p"))
    }

    @Test
    fun `same recipes rescue at next lower proven tier`() {
        val tiered = recipe("a", "vstream", 1, "1080p").copy(
            qualityOptions = listOf(
                WireQualityOption(band = "1080p"),
                WireQualityOption(band = "720p"),
                WireQualityOption(band = "540p"),
            ),
        )
        val plan = RecipePlan(
            recipes = listOf(tiered), band = "1080p",
            recommendedRecipeId = "a", mintedRecipeId = "a",
        )
        val rescue = plan.lowerBandRescue("1080p")
        assertEquals("720p", rescue?.band)
        assertEquals("a", rescue?.remintRecipe()?.recipeId)
        assertEquals("540p", rescue?.lowerBandRescue("720p")?.band)
        assertNull(rescue?.lowerBandRescue("540p"))
    }

    @Test
    fun `idle after error keeps rendered phase`() {
        assertFalse(StartDeadline.beforeFirstFrame(renderedFirstFrame = true, Player.STATE_IDLE))
        assertTrue(StartDeadline.beforeFirstFrame(renderedFirstFrame = false, Player.STATE_IDLE))
    }

    @Test
    fun `ready without rendered frame keeps deadlines armed`() {
        assertTrue(StartDeadline.beforeFirstFrame(renderedFirstFrame = false, Player.STATE_READY))
        // Buffered bytes save the rung timer, never the watchdog: a
        // READY-black copy still fails over at the watchdog budget.
        assertFalse(
            StartDeadline.shouldAbandonRung(
                StartDeadline.PER_RUNG_STALL_MS,
                hasFirstFrame = false, bufferedMs = 5_000,
            ),
        )
        assertTrue(
            StartDeadline.shouldFailStartWatchdog(
                playWhenReady = true, renderedFirstFrame = false,
            ),
        )
        assertFalse(
            StartDeadline.shouldFailStartWatchdog(
                playWhenReady = true, renderedFirstFrame = true,
            ),
        )
        // P0-5 budget order: rung stall, then watchdog, then give-up.
        assertTrue(StartDeadline.PER_RUNG_STALL_MS < StartDeadline.START_WATCHDOG_MS)
        assertTrue(StartDeadline.START_WATCHDOG_MS < StartDeadline.GIVE_UP_AFTER_MS)
    }

    @Test
    fun `fallback walk resets on fresh press but not on continuation`() {
        assertTrue(shouldResetFallbackWalk(retryActive = false, freshAttempt = false))
        assertTrue(shouldResetFallbackWalk(retryActive = true, freshAttempt = true))
        assertFalse(shouldResetFallbackWalk(retryActive = true, freshAttempt = false))
    }
}
