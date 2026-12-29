package com.raddstream.app

import com.raddstream.app.network.models.LadderAuto
import com.raddstream.app.network.models.LadderLink
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.QualityOption
import com.raddstream.app.viewmodel.DownloadPrepareState
import com.raddstream.app.viewmodel.QualitySheetMode
import com.raddstream.app.viewmodel.directDownloadOption
import com.raddstream.app.viewmodel.downloadButtonState
import com.raddstream.app.viewmodel.downloadPreflight
import com.raddstream.app.viewmodel.sheetRowsFor
import com.raddstream.app.viewmodel.verifiedDownloadLadder
import com.raddstream.app.viewmodel.verifiedDownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Conditional lane: unverified copies save only flagged, Auto
// prefers proven, labels say Unverified. Generic fixtures only.
class ConditionalLane20261229Test {

    private fun option(
        band: String,
        conditional: Boolean = false,
    ) = QualityOption(
        band = band, title = band, streamId = "h-$band",
        playUrl = null, sizeBytes = 800_000_000L,
        backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1, isProviderPage = false,
        protocol = "progressive",
        downloadConditional = conditional,
    )

    @Test fun preflightOrsOptionConditional() {
        assertTrue(downloadPreflight(option("720p")).canSave)
        assertFalse(downloadPreflight(option("720p")).conditional)
        val cond = downloadPreflight(option("720p", conditional = true))
        assertTrue(cond.canSave)
        assertTrue(cond.conditional)
    }

    @Test fun tierAndLinkProofSetDownloadConditional() {
        val group = OptionGroup(
            season = null, episode = null,
            tiers = listOf(
                LadderTier(
                    band = "720p", playable = true, copies = 1,
                    servingStatus = "conditional",
                    link = LadderLink(
                        streamId = "h1", playable = true,
                        kind = "direct", mimeType = "video/mp4",
                        fileSizeBytes = 800_000_000L,
                    ),
                ),
                LadderTier(
                    band = "480p", playable = true, copies = 1,
                    link = LadderLink(
                        streamId = "h2", playable = true,
                        kind = "direct", mimeType = "video/mp4",
                        fileSizeBytes = 400_000_000L,
                        hostProven = false,
                    ),
                ),
            ),
            auto = LadderAuto(band = "720p"),
        )
        val ladder = QualityLadder.from(group)
        assertTrue(ladder.options.all { it.downloadConditional })
    }

    @Test fun verifiedOptionsCarryConditionalAndAutoPrefersProven() {
        val qualities = listOf(
            VerifiedDownloadQuality(
                quality = "720p", streamId = "h720",
                protocol = "progressive", servingStatus = "unproven",
            ),
            VerifiedDownloadQuality(
                quality = "480p", streamId = "h480",
                protocol = "progressive", servingStatus = "proven",
                linkProven = true, hostProven = true,
                proofLevel = "B", canDownloadProven = true,
            ),
        )
        val options = verifiedDownloadOptions(qualities)
        assertTrue(options.first { it.band == "720p" }.downloadConditional)
        assertFalse(options.first { it.band == "480p" }.downloadConditional)
        // Auto points at the proven rung, not the first rung.
        assertEquals("480p", verifiedDownloadLadder(qualities).autoBand)
    }

    @Test fun sheetLabelsUnverifiedAndAutoPrefersProven() {
        val ladder = LadderForScope(
            options = listOf(
                option("720p", conditional = true),
                option("480p"),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val rows = sheetRowsFor(
            ladder, QualitySheetMode.DOWNLOAD,
            premiumAccess = true, freeQualityCap = "2160p",
        )
        val condRow = rows.first { !it.isAuto && it.band == "720p" }
        assertTrue(condRow.downloadNote.orEmpty().contains("Unverified copy"))
        val auto = rows.first { it.isAuto }
        assertTrue(auto.title.contains("480p"))
        assertFalse(auto.title.contains("Unverified"))
        // Sole conditional copy: Auto itself is labelled.
        val sole = sheetRowsFor(
            LadderForScope(
                listOf(option("720p", conditional = true)),
                "720p", emptyList(),
            ),
            QualitySheetMode.DOWNLOAD,
            premiumAccess = true, freeQualityCap = "2160p",
        )
        assertTrue(sole.first { it.isAuto }.title.contains("Unverified"))
    }

    @Test fun directAutoPrefersProvenManualStaysExact() {
        val ladder = LadderForScope(
            options = listOf(
                option("720p", conditional = true),
                option("480p"),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val auto = directDownloadOption(
            ladder, selectedBand = null,
            premiumAccess = true, freeQualityCap = "2160p",
        )
        assertEquals("480p", auto?.band)
        val manual = directDownloadOption(
            ladder, selectedBand = "720p",
            premiumAccess = true, freeQualityCap = "2160p",
        )
        assertEquals("720p", manual?.band)
    }

    @Test fun pillHintNamesUnverifiedOnlyWhenAllConditional() {
        val cond = DownloadPrepareState.Ready(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h",
                    protocol = "progressive",
                    soleConditional = true,
                ),
            ),
        )
        val hint = downloadButtonState(
            downloadedUri = null, kidsMode = false, prepare = cond,
            legacyLabel = "Download", legacyEnabled = true,
            legacyHint = null, isSeriesLike = false,
        ).third
        assertEquals("Unverified copy — download may fail.", hint)
        val proven = DownloadPrepareState.Ready(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h",
                    protocol = "progressive",
                    servingStatus = "proven", linkProven = true,
                    hostProven = true, proofLevel = "B",
                    canDownloadProven = true,
                ),
            ),
        )
        val provenHint = downloadButtonState(
            downloadedUri = null, kidsMode = false, prepare = proven,
            legacyLabel = "Download", legacyEnabled = true,
            legacyHint = null, isSeriesLike = false,
        ).third
        assertEquals(null, provenHint)
    }
}
