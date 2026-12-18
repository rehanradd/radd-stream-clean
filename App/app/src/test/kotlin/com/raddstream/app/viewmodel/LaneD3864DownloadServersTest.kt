package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 3864 lane D: download fallback order — same-copy recipe first, then
 * download mirrors (HubCloud/FastDL/Filepress/V-Cloud), host shown is
 * the same-copy host. FIFO queue order (lane C) is not touched here.
 */
class LaneD3864DownloadServersTest {

    private fun recipe(id: String, host: String, rank: Int, mirror: Boolean = false) =
        WireRecipe(
            recipeId = id, recipeVersion = 1, rank = rank, host = host,
            band = "1080p", protocol = "progressive", provenAt = 1L,
            recipeTtlSeconds = 604800L, mintTtlSeconds = 600L,
            downloadOnly = if (mirror) true else null,
            sameCopyPlayDownload = if (mirror) false else true,
        )

    @Test
    fun mirrorNeverOutranksSameCopy() {
        val plan = RecipePlan(
            recipes = listOf(
                recipe("m1", "hubcloud", rank = 1, mirror = true),
                recipe("s1", "cineverse", rank = 2),
                recipe("m2", "filepress", rank = 3, mirror = true),
            ),
            recommendedRecipeId = "s1",
        )
        assertEquals(listOf("s1", "m1", "m2"), plan.ordered().map { it.recipeId })
    }

    @Test
    fun downloadPlanKeepsMirrorsPastPlayCap() {
        val plan = RecipePlan(
            recipes = listOf(
                recipe("s1", "vidout", 1), recipe("s2", "cineverse", 2),
                recipe("s3", "vidbolt", 3),
                recipe("m1", "hubcloud", 4, mirror = true),
                recipe("m2", "fastdl", 5, mirror = true),
            ),
        )
        assertEquals(5, plan.ordered().size)
        assertEquals("m2", plan.ordered().last().recipeId)
    }

    @Test
    fun playPlanCapUnchangedWithoutMirrors() {
        val plan = RecipePlan(
            recipes = (1..5).map { recipe("s$it", "vidout", it) },
        )
        assertEquals(5, plan.ordered().size)
    }

    @Test
    fun hostShownIsSameCopyHost() {
        val quality = VerifiedDownloadQuality(
            quality = "1080p", streamId = "42", band = "1080p",
            recipes = listOf(
                recipe("m1", "hubcloud", rank = 1, mirror = true),
                recipe("s1", "cineverse", rank = 2),
            ),
            recommendedRecipeId = "s1", recipeId = "s1",
        )
        val option = verifiedDownloadOptions(listOf(quality)).single()
        assertEquals("cineverse", option.hostLabel)
        assertEquals(
            listOf("s1", "m1"),
            option.recipePlan!!.ordered().map { it.recipeId },
        )
    }
}
