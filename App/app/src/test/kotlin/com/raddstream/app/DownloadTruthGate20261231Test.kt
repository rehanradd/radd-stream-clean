package com.raddstream.app

import com.google.gson.Gson
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Download truth: wire can_download=true with explicit
// can_download_proven=false is a proven play-only copy (the
// backend ignored the link flag) -- never promised as a
// download. Absent proof stays legacy-eligible; the
// sole-conditional copy stays a flagged tier-2 last resort.
class DownloadTruthGate20261231Test {

    @Test
    fun provenPlayOnlyCopyIsNotDownloadEligible() {
        val copy = WireRecipe(
            recipeId = "play-only",
            canDownloadWire = true,
            downloadableWire = true,
            canDownloadProven = false,
            servingStatus = "proven",
        )
        assertFalse(copy.downloadEligible())
        assertEquals(2, copy.downloadProofTier())
    }

    @Test
    fun provenDownloadableCopyStaysEligible() {
        val copy = WireRecipe(
            recipeId = "saver",
            canDownloadWire = true,
            canDownloadProven = true,
            servingStatus = "proven",
        )
        assertTrue(copy.downloadEligible())
        assertEquals(0, copy.downloadProofTier())
    }

    @Test
    fun absentProofStaysLegacyEligible() {
        assertTrue(WireRecipe(recipeId = "legacy").downloadEligible())
        // Conditional serving with no download verdict named is
        // still tier-2 eligible, never hard-blocked (Batch B).
        val conditional = WireRecipe(
            recipeId = "cond", servingStatus = "conditional",
        )
        assertTrue(conditional.downloadEligible())
        assertEquals(2, conditional.downloadProofTier())
    }

    @Test
    fun soleConditionalStaysFlaggedLastResort() {
        val copy = WireRecipe(
            recipeId = "sole",
            canDownloadWire = false,
            downloadableWire = false,
            canDownloadProven = false,
            soleConditional = true,
            servingStatus = "conditional",
        )
        assertTrue(copy.downloadEligible())
        assertTrue(copy.conditionalDownload)
        assertEquals(2, copy.downloadProofTier())
    }

    @Test
    fun soleConditionalParsesAndGatesQualityDoor() {
        val parsed = Gson().fromJson(
            "{\"recipe_id\":\"r1\",\"can_download\":false," +
                "\"can_download_proven\":false," +
                "\"sole_conditional\":true}",
            WireRecipe::class.java,
        )
        assertEquals(true, parsed.soleConditional)
        assertTrue(parsed.downloadEligible())

        val playOnly = VerifiedDownloadQuality(
            quality = "720p",
            canDownloadWire = true,
            canDownloadProven = false,
        )
        assertFalse(playOnly.canDownload)
        assertTrue(playOnly.copy(soleConditional = true).canDownload)
        assertTrue(
            playOnly.copy(canDownloadProven = true).canDownload,
        )
    }
}
