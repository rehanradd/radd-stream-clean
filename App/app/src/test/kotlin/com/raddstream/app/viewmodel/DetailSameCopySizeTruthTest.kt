package com.raddstream.app.viewmodel

import com.google.gson.Gson
import com.raddstream.app.network.models.LadderLink
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Same-copy size truth (23 Dec 2026): Detail ladder, Play sheet and
 * Download must paint one copy's size one way. Copy-exact says
 * "Copy size" with no approx mark; an estimate shows with the approx
 * mark, never exact and never hidden on one surface only.
 */
class DetailSameCopySizeTruthTest {

    private fun copyExactQuality() = VerifiedDownloadQuality(
        quality = "720p",
        streamId = "tok720",
        sizeBytes = 294_036_824L,
        copySizeBytes = 294_036_824L,
        sizeTruth = "copy_exact_not_per_band",
        protocol = "progressive",
    )

    @Test
    fun verifiedCopyExactSizeReachesDownloadSheetAsCopySize() {
        val ladder = verifiedDownloadLadder(listOf(copyExactQuality()))
        val option = ladder.options.single()
        assertEquals(294_036_824L, option.copySizeBytes)
        assertEquals("copy_exact_not_per_band", option.sizeTruth)
        assertEquals("Copy size 294 MB", option.sizeLine)
        val row = sheetRowsFor(ladder, QualitySheetMode.DOWNLOAD, true, "2160p")
            .single { !it.isAuto }
        assertEquals("Copy size 294 MB", row.detailLine)
        assertFalse(row.detailLine.contains("≈"))
    }

    @Test
    fun estimateSizeShowsApproxOnLadderAndDownloadSheet() {
        val ladder = verifiedDownloadLadder(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p",
                    streamId = "tok720",
                    sizeEstimateBytes = 700_000_000L,
                    sizeTruth = "unknown_or_estimate",
                    protocol = "hls",
                ),
            ),
        )
        val option = ladder.options.single()
        assertEquals("700 MB", option.sizeLine)
        assertTrue(option.detailLine.startsWith("≈ 700 MB"))
        val row = sheetRowsFor(ladder, QualitySheetMode.DOWNLOAD, true, "2160p")
            .single { !it.isAuto }
        assertTrue(row.detailLine.contains("≈ 700 MB"))
    }

    @Test
    fun unifyVerifiedSizeWinsOverStaleSelectorCopySize() {
        val selector = LadderForScope(
            options = listOf(
                QualityOption(
                    band = "720p", title = "720p", streamId = "sel720",
                    playUrl = null, sizeBytes = 900_000_000L,
                    copySizeBytes = 900_000_000L,
                    sizeTruth = "copy_exact_not_per_band",
                    backupHandles = emptyList(), playsHere = true,
                    resumable = true, copies = 1, isProviderPage = false,
                ),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val unified = unifyProvenLadder(
            selector,
            verifiedDownloadLadder(listOf(copyExactQuality())),
        )
        val option = unified.options.single()
        assertEquals("tok720", option.streamId)
        assertEquals("Copy size 294 MB", option.sizeLine)

        // Verified copy with no size keeps the selector size truth
        // that Detail and Play already show for that band.
        val noSize = unifyProvenLadder(
            selector,
            verifiedDownloadLadder(
                listOf(
                    VerifiedDownloadQuality(
                        quality = "720p", streamId = "tok720",
                        protocol = "hls",
                    ),
                ),
            ),
        )
        assertEquals("Copy size 900 MB", noSize.options.single().sizeLine)
    }

    @Test
    fun ladderLinkWireDecodesCopySizeTruth() {
        val link = Gson().fromJson(
            """{"stream_id":"h720","copy_size_bytes":294036824,""" +
                """"size_truth":"copy_exact_not_per_band"}""",
            LadderLink::class.java,
        )
        assertEquals(294_036_824L, link.copySizeBytes)
        assertEquals("copy_exact_not_per_band", link.sizeTruth)
    }

    @Test
    fun downloadLabelKeepsApproxForEstimateOnly() {
        assertEquals(
            "Download · 720p · ≈ 700 MB",
            downloadLabelFor("720p", "700 MB", null, null, downloaded = false),
        )
        assertEquals(
            "Download · 720p · Copy size 294 MB",
            downloadLabelFor("720p", "Copy size 294 MB", null, null, downloaded = false),
        )
    }
}
