package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RecipePlanCodecTest {
    private fun plan() = RecipePlan(
        recipes = listOf(
            WireRecipe(
                recipeId = "r1", recipeVersion = 1, rank = 1, band = "720p",
                protocol = "hls", provenAt = 1L, recipeTtlSeconds = 604800L,
                mintTtlSeconds = 600L,
                headers = mapOf("Referer" to "https://example.invalid/"),
                steps = listOf(
                    WireRecipeStep(
                        step = 1, type = "get", url = "https://example.invalid/index",
                        out = "file_url",
                    ),
                ),
            ),
        ),
        releaseId = 1L, band = "720p", recommendedRecipeId = "r1", protocol = "hls",
    )

    @Test
    fun `round trips recipe without minted url`() {
        val json = RecipePlanCodec.encode(plan())!!
        assertFalse(json.contains("master.txt"))
        val decoded = RecipePlanCodec.decode(json)!!
        assertEquals("r1", decoded.recommendedRecipeId)
        assertEquals("hls", decoded.protocol)
        assertEquals("hls", decoded.recipes.single().protocol)
    }

    @Test
    fun `corrupt or invalid plan fails closed`() {
        assertNull(RecipePlanCodec.decode("{broken"))
        assertNull(RecipePlanCodec.decode(""))
        assertNull(RecipePlanCodec.encode(null))
    }
}
