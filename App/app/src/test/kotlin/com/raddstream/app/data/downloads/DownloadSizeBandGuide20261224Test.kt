package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.WireDetailCoverage
import com.raddstream.app.network.models.WireDetailLink
import com.raddstream.app.network.models.WireDetailPrint
import com.raddstream.app.network.models.buildOptionGroups
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.screens.wholeSeasonChipDetail
import com.raddstream.app.viewmodel.wholeSeasonChipPartialTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * APK4634 download size/total pins: Dhurandhar + Stranger Things
 * S3 sheets showed only "Size shown while saving". Root chain:
 * estimate null server-side (fixed backend band-guide) AND app
 * dropped it (unknown_or_estimate -> null sizeLine, tier truth
 * unread, detail-link estimate unmodelled). Exact total pinned.
 */
class DownloadSizeBandGuide20261224Test {

    private fun option(sizeBytes: Long?, truth: String?) = QualityOption(
        band = "1080p", title = "1080p", streamId = "1", playUrl = null,
        sizeBytes = sizeBytes, sizeTruth = truth,
        backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1, isProviderPage = false,
    )

    @Test
    fun `labelled estimate size shows approx never hidden`() {
        // Dhurandhar 1080p band-guide estimate, exact bytes pinned.
        assertEquals(
            "≈ 3.1 GB",
            option(3_083_750_000L, "estimate_band_guide_x_duration").sizeLine,
        )
        assertEquals(
            "≈ 3.1 GB",
            option(3_083_750_000L, "unknown_or_estimate").sizeLine,
        )
        // Truly unknown stays unknown; implausible stays hidden.
        assertNull(option(null, "unknown").sizeLine)
        assertNull(option(513L, "estimate_band_guide_x_duration").sizeLine)
    }

    @Test
    fun `detail link per-band estimate reaches ladder tier`() {
        val print = WireDetailPrint(
            releaseId = 21413L,
            resolution = "1080p",
            coverage = WireDetailCoverage(type = "whole_work"),
            links = listOf(
                WireDetailLink(
                    linkId = 1487530L, streamId = "1487530",
                    playable = true, rankScore = 100,
                    sizeTruth = "estimate_band_guide_x_duration",
                    sizeEstimateBytes = 3_083_750_000L,
                    sizeEstimatesByBand = mapOf(
                        "1080p" to 3_083_750_000L,
                        "720p" to 1_696_062_500L,
                        "540p" to 1_079_312_500L,
                    ),
                ),
            ),
        )
        val tier = buildOptionGroups(listOf(print), "https://example.invalid")
            .single().tiers.single()
        assertEquals(3_083_750_000L, tier.sizeEstimateBytes)
        val ladder = QualityLadder.forScope(
            buildOptionGroups(listOf(print), "https://example.invalid"), null, null,
        )
        assertEquals(3_083_750_000L, ladder.options.single().sizeBytes)
        assertEquals("≈ 3.1 GB", ladder.options.single().sizeLine)
    }

    @Test
    fun `whole season total is exact sum of episode estimates`() {
        // Stranger Things S3: 8 episodes, 720p estimates from
        // runtimes 51/51/51/54/53/60/56/78 min (backend guide).
        val perEpisode = listOf(
            420_750_000L, 420_750_000L, 420_750_000L, 445_500_000L,
            437_250_000L, 495_000_000L, 462_000_000L, 643_500_000L,
        )
        val total = wholeSeasonChipPartialTotal(
            perEpisode.map { mapOf("720p" to it) }, "720p",
        )
        assertEquals(3_745_500_000L, total.completeBytes)
        assertEquals(8, total.knownCount)
        assertEquals(
            "8 episodes · 720p · ≈ 3.7 GB",
            wholeSeasonChipDetail(
                downloadable = 8, total = 8, bandLabel = "720p",
                totalSizeBytes = total.completeBytes, wifiOnly = false,
            ),
        )
        // One truly-unknown episode: partial named, never whole.
        val partial = wholeSeasonChipPartialTotal(
            perEpisode.dropLast(1).map { mapOf("720p" to it) } +
                listOf(mapOf("720p" to null)),
            "720p",
        )
        assertNull(partial.completeBytes)
        assertEquals(7, partial.knownCount)
        assertEquals(3_102_000_000L, partial.knownBytes)
    }
}
