package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lane 5: one-tap download = same copy Detail/Play show. */
class DownloadSameCopyLane5Test {

    @Test
    fun recipeHlsPrepareNoSizeCarriesLadderSizeAndCopyId() {
        // Title 1 live prepare: copy_id 1, HLS, no size fields.
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "1080p", streamId = "1", copyId = 1L,
                    recipeId = "r_08959a69", protocol = "hls",
                    filename = "Bandaa.Singh.Chaudhary.2024.mp4",
                ),
            ),
            sizeByBand = mapOf("1080p" to 1_500_000_000L),
        )
        assertEquals(1, options.size)
        assertEquals(1L, options[0].copyId)
        assertEquals("r_08959a69", options[0].recipeId)
        assertEquals("hls", options[0].protocol)
        assertEquals(1_500_000_000L, options[0].sizeBytes)
    }

    @Test
    fun rememberedQualityPicksSameCopyNotBestCopy() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(quality = "1080p", streamId = "1", copyId = 1L, protocol = "hls"),
                VerifiedDownloadQuality(quality = "720p", streamId = "1", copyId = 1L, protocol = "hls"),
            ),
            sizeByBand = mapOf("1080p" to 1_500_000_000L, "720p" to 800_000_000L),
        )
        val ladder = LadderForScope(options, "1080p", emptyList())
        val picked = directDownloadOption(
            ladder, "720p", premiumAccess = true, freeQualityCap = "1080p",
            dataSaver = false, onWifi = true,
        )
        assertEquals("720p", picked?.band)
        assertEquals(1L, picked?.copyId)
        assertEquals(800_000_000L, picked?.sizeBytes)
    }
}
