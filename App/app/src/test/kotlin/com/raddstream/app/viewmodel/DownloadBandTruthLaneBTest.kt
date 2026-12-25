package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.actualMintedDownloadBand
import com.raddstream.app.data.downloads.provenRecipeCeilingBand
import com.raddstream.app.data.downloads.relabelPrintLabel
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Lane B: download label = actual saved/minted band, never the
 * recipe-top/server pointer word (Detail 1080p, file 480p flaw).
 */
class DownloadBandTruthLaneBTest {

    private fun recipe(
        band: String? = null,
        bandTruth: String? = null,
        tiers: List<Int> = emptyList(),
        seedTiers: List<Int> = emptyList(),
    ) = WireRecipe(
        recipeId = "r1",
        band = band,
        bandTruth = bandTruth,
        qualityOptions = tiers.map { WireQualityOption(band = "${it}p", exactHeight = it) } +
            seedTiers.map {
                WireQualityOption(band = "${it}p", exactHeight = it, seedOnly = true)
            },
    )

    @Test
    fun `prepare pointer word capped by copy band and proven ceiling`() {
        // Server pointer says 1080p; copy band proves 480p.
        assertEquals(
            "480p",
            verifiedActualBand(
                VerifiedDownloadQuality(quality = "1080p", band = "480p", streamId = "h"),
            ),
        )
        // Pointer 1080p; recipes prove only 720p/480p tiers.
        assertEquals(
            "720p",
            verifiedActualBand(
                VerifiedDownloadQuality(
                    quality = "1080p", streamId = "h",
                    recipes = listOf(recipe(band = "1080p", tiers = listOf(720, 480))),
                ),
            ),
        )
        // Picked rung below the ceiling stays the pick (HLS master).
        assertEquals(
            "480p",
            verifiedActualBand(
                VerifiedDownloadQuality(
                    quality = "480p", streamId = "h",
                    recipes = listOf(recipe(band = "1080p", tiers = listOf(1080, 720, 480))),
                ),
            ),
        )
        // Missing quality word no longer drops a verified copy.
        assertEquals(
            "720p",
            verifiedActualBand(VerifiedDownloadQuality(quality = null, band = "720p", streamId = "h")),
        )
        assertNull(verifiedActualBand(VerifiedDownloadQuality(streamId = "h")))
    }

    @Test
    fun `seed bands never cap a label`() {
        assertNull(
            provenRecipeCeilingBand(
                listOf(recipe(band = "480p", bandTruth = "seed_unproven", seedTiers = listOf(480))),
            ),
        )
        assertEquals(
            "1080p",
            verifiedActualBand(
                VerifiedDownloadQuality(
                    quality = "1080p", streamId = "h",
                    recipes = listOf(
                        recipe(band = "480p", bandTruth = "registry_claimed_unproven"),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `manual 1080 pick steps down to actual 480 in filter and Ready label`() {
        val qualities = listOf(
            VerifiedDownloadQuality(
                quality = "1080p", streamId = "h480", sizeBytes = 500_000_000L,
                recipes = listOf(recipe(band = "480p", tiers = listOf(480))),
            ),
        )
        val filtered = filterPreparedQualitiesForBand(qualities, "1080p")
        assertEquals(1, filtered.size)
        val option = verifiedDownloadOptions(filtered).single()
        assertEquals("480p", option.band)
        assertEquals("480p", option.recipePlan?.band)
        assertEquals(
            "Download · 480p · 500 MB",
            readyDownloadLabel(filtered, "1080p", true, "480p"),
        )
    }

    @Test
    fun `minted band is nearest proven tier or step-down winner`() {
        // 480p pick, 540p tier file (vstream shape): exact tier word.
        assertEquals("540p", actualMintedDownloadBand(recipe(tiers = listOf(1080, 720, 540)), "480p"))
        // 1080p pick, only 480p copy wins: step-down truth.
        assertEquals("480p", actualMintedDownloadBand(recipe(tiers = listOf(480)), "1080p"))
        // Proven top band below the pick caps; above the pick does not.
        assertEquals("480p", actualMintedDownloadBand(recipe(band = "480p"), "1080p"))
        assertEquals("480p", actualMintedDownloadBand(recipe(band = "1080p"), "480p"))
        // No proof: pick stands, nothing invented.
        assertEquals(
            "1080p",
            actualMintedDownloadBand(recipe(band = "480p", bandTruth = "seed_unproven"), "1080p"),
        )
    }

    @Test
    fun `stored print label relabels to minted band only`() {
        assertEquals("480p", relabelPrintLabel("1080p", "480p"))
        assertEquals("480p · High quality", relabelPrintLabel("1080p · High quality", "480p"))
        assertEquals("480p", relabelPrintLabel("480p", "540p"))
        assertEquals("480p", relabelPrintLabel("1080p", "540p"))
        assertEquals("480p", relabelPrintLabel("", "480p"))
        assertEquals("480p", relabelPrintLabel("Standard quality", "480p"))
        // Non-quality labels and same band stay untouched.
        assertEquals("Rank #1", relabelPrintLabel("Rank #1", "480p"))
        assertEquals("720p", relabelPrintLabel("720p", "720p"))
        assertEquals("1080p", relabelPrintLabel("1080p", null))
    }
}
