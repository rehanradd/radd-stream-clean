package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3856: refused 1080 -> 720 -> 540 same copy, then next recipe, never loop. */
class B3856BandFallbackTest {
    @Test fun lowerProvenBandWalkTerminates() {
        val proven = listOf("1080p", "720p", "540p")
        assertEquals("720p", BandFallbackPolicy.nextLowerBand("1080P", proven, setOf("1080p")))
        assertEquals("540p", BandFallbackPolicy.nextLowerBand("720p", proven, setOf("1080p", "720p")))
        assertNull(BandFallbackPolicy.nextLowerBand("540p", proven, setOf("1080p", "720p", "540p")))
        assertNull(BandFallbackPolicy.nextLowerBand("720p", listOf("720p"), emptySet()))
    }

    @Test fun nextRecipeAfterSkipsTried() {
        val plan = RecipePlan(
            recipes = listOf(
                WireRecipe(recipeId = "a", host = "vidout", rank = 1),
                WireRecipe(recipeId = "b", host = "other", rank = 2),
                WireRecipe(recipeId = "c", host = "third", rank = 3),
            ),
            recommendedRecipeId = "a", mintedRecipeId = "a",
        )
        assertEquals("b", plan.nextRecipeAfter("a", setOf("a"))?.recipeId)
        assertEquals("c", plan.nextRecipeAfter("b", setOf("a", "b"))?.recipeId)
        assertNull(plan.nextRecipeAfter("c", setOf("a", "b", "c")))
    }
}
