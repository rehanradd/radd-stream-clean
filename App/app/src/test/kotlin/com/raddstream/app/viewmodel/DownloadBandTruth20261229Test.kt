package com.raddstream.app.viewmodel

import com.raddstream.app.data.QualityCategory
import com.raddstream.app.data.downloads.downloadPlanForRowBand
import com.raddstream.app.data.downloads.downloadQualityParam
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 29 Dec 2026, prepare 200 -> Failed 0%: a lower tier picked inside
 * a higher-band copy (240p size, card painted 1080p) minted the
 * parent plan's exact band and died at zero bytes. Pins: rung title
 * from its own band, expanded row plan band = row band, drive-time
 * plan band = row band (queued rows heal), download URL quality =
 * band never display label, substitution judged by category.
 * Open-sample shape only (Sintel/Big Buck Bunny style tiers).
 */
class DownloadBandTruth20261229Test {

    @Test
    fun `readable lower band titles itself never the label pointer`() {
        assertEquals("240p", QualityLadder.sanitizeRungTitle("240p", "1080p Full HD"))
        assertEquals("360p", QualityLadder.sanitizeRungTitle("360p", "1080p"))
        assertEquals("480p", QualityLadder.sanitizeRungTitle("540p", "1080p Full HD"))
        assertEquals("144p", QualityLadder.sanitizeRungTitle("144p", "720p HD"))
        assertEquals("720p HD", QualityLadder.sanitizeRungTitle("692p", "1080p"))
        assertEquals("1080p Full HD", QualityLadder.sanitizeRungTitle("1080p", "720p"))
    }

    @Test
    fun `expanded tier row plan band moves with row band`() {
        val recipe = WireRecipe(
            recipeId = "r1",
            host = "host-a",
            band = "1080p",
            protocol = "progressive",
            copyId = 7L,
            qualityOptions = listOf(
                WireQualityOption(band = "1080p", exactHeight = 1080, sizeBytes = 900_000_000L),
                WireQualityOption(band = "240p", exactHeight = 240, sizeBytes = 364_000_000L),
            ),
        )
        val parent = QualityOption(
            band = "1080p",
            title = "1080p Full HD",
            streamId = "h-copy",
            playUrl = null,
            sizeBytes = 900_000_000L,
            backupHandles = emptyList(),
            playsHere = true,
            resumable = true,
            copies = 1,
            isProviderPage = false,
            recipePlan = RecipePlan(recipes = listOf(recipe), band = "1080p"),
        )
        val expanded = expandProvenTierBands(
            LadderForScope(
                options = listOf(parent),
                autoBand = "1080p",
                downloadOnlyBands = emptyList(),
            ),
        )
        val row240 = expanded.options.first { it.band == "240p" }
        assertEquals("240p", row240.title)
        assertEquals(364_000_000L, row240.sizeBytes)
        assertEquals("240p", row240.recipePlan?.band)
    }

    @Test
    fun `drive plan band is row band so queued rows heal`() {
        val plan = RecipePlan(recipes = emptyList(), band = "1080p")
        assertEquals("240p", downloadPlanForRowBand(plan, "240p").band)
        assertEquals("540p", downloadPlanForRowBand(plan, "540p").band)
        assertEquals("1080p", downloadPlanForRowBand(plan, null).band)
        assertEquals("1080p", downloadPlanForRowBand(plan, "unknown").band)
        assertEquals("1080p", downloadPlanForRowBand(plan, "1080p").band)
    }

    @Test
    fun `download quality param is band never display label`() {
        assertEquals("240p", downloadQualityParam("240p", "1080p Full HD"))
        assertEquals("720p", downloadQualityParam("720p", "720p HD"))
        assertEquals("2160p", downloadQualityParam("2160p", "4K Ultra HD"))
        assertEquals("540p", downloadQualityParam("540p", "480p"))
        assertEquals("720p", downloadQualityParam("HD", "720p HD"))
        assertEquals("1080p", downloadQualityParam(null, "1080p Full HD"))
        assertNull(downloadQualityParam(null, "Standard quality"))
        assertNull(downloadQualityParam("unknown", null))
    }

    @Test
    fun `substitution judged by category never step up`() {
        fun sub(quality: String?) = StreamResponse(
            success = true, streamHandle = "a",
            failover = true, resolvedStreamId = "b", resolvedQuality = quality,
        )
        assertTrue(sub("540p").substitutionAcceptableFor("a", "480p"))
        assertTrue(sub("480p").substitutionAcceptableFor("a", "540p"))
        assertTrue(sub("692p").substitutionAcceptableFor("a", "HD"))
        assertTrue(sub("240p").substitutionAcceptableFor("a", "240p"))
        assertFalse(sub("2160p").substitutionAcceptableFor("a", "720p"))
        assertFalse(sub("720p").substitutionAcceptableFor("a", "480p"))
        assertFalse(sub(null).substitutionAcceptableFor("a", "480p"))
    }

    @Test
    fun `prepare exact mint tier wins inside its category label`() {
        // Backend: 540p file labelled 480p, mint_band kept because
        // it differs. Minting label-exact 480p failed at 0%.
        assertEquals(
            "540p",
            verifiedActualBand(
                VerifiedDownloadQuality(
                    quality = "480p", streamId = "h",
                    mintBand = "540p", exactHeight = 540,
                ),
            ),
        )
        assertEquals(
            "692p",
            verifiedActualBand(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h", exactBand = "692p",
                ),
            ),
        )
        // Different-category mint word never steps the pick up.
        assertEquals(
            "480p",
            verifiedActualBand(
                VerifiedDownloadQuality(
                    quality = "480p", streamId = "h", mintBand = "720p",
                ),
            ),
        )
    }

    @Test
    fun `wire quality never sends display label`() {
        assertEquals("1080p", QualityCategory.wireQualityOrNull("1080p Full HD"))
        assertEquals("720p", QualityCategory.wireQualityOrNull("720p HD"))
        assertEquals("540p", QualityCategory.wireQualityOrNull("540p"))
        assertEquals("HD", QualityCategory.wireQualityOrNull("HD"))
        assertNull(QualityCategory.wireQualityOrNull("Weird Label"))
    }

    @Test
    fun `claimed seed label never exact locks mint`() {
        val seed = VerifiedDownloadQuality(
            quality = "720p", streamId = "h",
            qualityTruth = "claimed_band_unproven",
        )
        assertNull(preparePlanBand(seed, "720p"))
        assertEquals(
            "720p",
            preparePlanBand(seed.copy(exactHeight = 720), "720p"),
        )
        assertEquals(
            "540p",
            preparePlanBand(
                VerifiedDownloadQuality(quality = "540p", streamId = "h"),
                "540p",
            ),
        )
        // Null plan band stays null at drive: row label is a guess.
        val plan = RecipePlan(recipes = emptyList(), band = null)
        assertNull(downloadPlanForRowBand(plan, "720p").band)
    }
}
