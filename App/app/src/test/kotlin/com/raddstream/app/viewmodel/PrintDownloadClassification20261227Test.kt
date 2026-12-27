package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VerifiedDownloadQuality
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

    @Test fun guideUnitUnknownBandStillOffersEpisodeCopy() {
        // Proven episode unit, quality unknown: no band named.
        val ladder = mergeGuideBands(
            LadderForScope(emptyList(), null, emptyList()),
            guideUnitId = 4242,
            guideBands = emptyList(),
        )
        assertEquals(1, ladder.options.size)
        val copy = ladder.options.single()
        assertEquals("unknown", copy.band)
        assertEquals("Standard quality", copy.title)
        assertTrue(copy.hasPlayableCopy)
        assertTrue(copy.hasDownloadCopy)
        assertEquals(copy, firstTapOption(ladder))
        assertEquals(copy, directDownloadOption(ladder, null, false, "720p"))
        // Known-band ladder gains no duplicate unknown twin.
        val known = mergeGuideBands(
            LadderForScope(listOf(option(playsHere = true)), "720p", emptyList()),
            guideUnitId = 4242,
            guideBands = emptyList(),
        )
        assertEquals(1, known.options.size)
        // No unit stays honestly empty.
        assertTrue(
            mergeGuideBands(
                LadderForScope(emptyList(), null, emptyList()),
                guideUnitId = null,
                guideBands = emptyList(),
            ).options.isEmpty(),
        )
    }

    @Test fun verifiedUnknownRecipeOnlyCopyStillDownloads() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = null,
                    band = null,
                    streamId = null,
                    copyId = 77L,
                    recipeId = "owned-fixture",
                    recipes = listOf(
                        WireRecipe(
                            recipeId = "owned-fixture",
                            host = "example.invalid",
                            downloadOnly = true,
                        ),
                    ),
                ),
                // No handle and no recipe: truly nothing, dropped.
                VerifiedDownloadQuality(quality = "720p", streamId = null),
            ),
        )
        assertEquals(1, options.size)
        val copy = options.single()
        assertEquals("unknown", copy.band)
        assertEquals("recipe-77", copy.streamId)
        assertFalse(copy.hasPlayableCopy)
        assertTrue(copy.hasDownloadCopy)
    }
}
