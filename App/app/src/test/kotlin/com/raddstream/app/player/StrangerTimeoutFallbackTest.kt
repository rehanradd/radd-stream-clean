package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.DEFAULT_PER_RECIPE_TIMEOUT_MS
import com.raddstream.app.player.recipe.PROBE_MAX_BODY_BYTES
import com.raddstream.app.player.recipe.timeoutForRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stranger Things S1E1 (APK4365): streaming Auto + manual 720p
 * black/Retry, same copy download+offline PASS. Every copy is a
 * multi-step recipe; on a slow network mint+probe outran the flat
 * 9.5 s per-recipe budget and the 9 s start watchdog killed
 * progressing loads. Budgets now scale / extend, dead loads keep
 * the old fast failover.
 */
class StrangerTimeoutFallbackTest {

    private fun recipe(fetchSteps: Int): WireRecipe = WireRecipe(
        recipeId = "r1",
        recipeVersion = 1,
        rank = 1,
        steps = (1..fetchSteps).map {
            WireRecipeStep(type = "get", url = "https://example.invalid/$it", out = "s$it")
        } + WireRecipeStep(
            type = "extract", from = "s1.body", pattern = "(https://[^ ]+)", out = "file_url",
        ),
    )

    @Test
    fun `two step recipe keeps base budget`() {
        assertEquals(DEFAULT_PER_RECIPE_TIMEOUT_MS, timeoutForRecipe(recipe(2)))
        assertEquals(DEFAULT_PER_RECIPE_TIMEOUT_MS, timeoutForRecipe(recipe(1)))
    }

    @Test
    fun `multi step recipe budget scales with fetch steps`() {
        // vstream shape: page + tiers + mint + probe = 4 fetches.
        assertEquals(DEFAULT_PER_RECIPE_TIMEOUT_MS + 10_000L, timeoutForRecipe(recipe(4)))
        assertTrue(timeoutForRecipe(recipe(6)) > timeoutForRecipe(recipe(4)))
        assertTrue(timeoutForRecipe(recipe(20)) <= 40_000L)
    }

    @Test
    fun `probe body cap is small`() {
        assertEquals(128 * 1024, PROBE_MAX_BODY_BYTES)
    }

    @Test
    fun `watchdog extends only a progressing load`() {
        assertEquals(0L, StartDeadline.watchdogExtensionMs(0L, 0))
        assertEquals(
            StartDeadline.START_WATCHDOG_MS,
            StartDeadline.watchdogExtensionMs(1_000L, 0),
        )
        assertEquals(
            0L,
            StartDeadline.watchdogExtensionMs(
                1_000L, StartDeadline.MAX_WATCHDOG_EXTENSIONS,
            ),
        )
    }
}
