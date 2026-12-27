package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 27 Dec 2026: recipe-only print classification. Owned fixtures only. */
class PrintDownloadClassification20261227Test {
    private fun option(
        playsHere: Boolean,
        downloadOnly: Boolean? = null,
        streamId: String = "",
        withRecipe: Boolean = true,
    ) = QualityOption(
        band = "720p",
        title = "720p HD",
        streamId = streamId,
        playUrl = null,
        sizeBytes = null,
        backupHandles = emptyList(),
        playsHere = playsHere,
        resumable = true,
        copies = 1,
        isProviderPage = false,
        recipePlan = if (withRecipe) {
            RecipePlan(
                recipes = listOf(
                    WireRecipe(
                        recipeId = "owned-fixture",
                        host = "example.invalid",
                        band = "720p",
                        downloadOnly = downloadOnly,
                    ),
                ),
                band = "720p",
            )
        } else {
            null
        },
        copyId = 42L,
        recipeId = "owned-fixture",
    )

    @Test fun recipeOnlyCopyIsPlayableAndDownloadable() {
        val copy = option(playsHere = true)
        assertTrue(copy.hasPlayableCopy)
        assertTrue(copy.hasDownloadCopy)
        assertEquals("recipe-42", copy.effectiveHandle)
        val ladder = LadderForScope(listOf(copy), autoBand = "720p", downloadOnlyBands = emptyList())
        assertEquals(copy, firstTapOption(ladder))
        assertEquals(
            copy,
            directDownloadOption(ladder, null, false, "720p"),
        )
        assertEquals(listOf("720p"), keepableDownloadCategories(ladder))
    }

    @Test fun downloadOnlyRecipeNeverClaimsPlay() {
        val copy = option(playsHere = false, downloadOnly = true)
        assertFalse(copy.hasPlayableCopy)
        assertTrue(copy.hasDownloadCopy)
        val ladder = LadderForScope(listOf(copy), autoBand = "720p", downloadOnlyBands = emptyList())
        assertEquals(null, firstTapOption(ladder))
        assertEquals(
            copy,
            directDownloadOption(ladder, null, false, "720p"),
        )
    }

    @Test fun blankWithoutRecipeStaysDead() {
        val copy = option(playsHere = true, withRecipe = false)
        assertFalse(copy.hasPlayableCopy)
        assertFalse(copy.hasDownloadCopy)
        assertEquals("", copy.effectiveHandle)
    }
}
