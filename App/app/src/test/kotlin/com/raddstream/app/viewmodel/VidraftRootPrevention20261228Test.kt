package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 28 Dec 2026 vidraft root prevention: owned/synthetic only. */
class VidraftRootPrevention20261228Test {

    private fun option(
        band: String = "720p",
        streamId: String = "h-1",
        protocol: String? = "progressive",
        isProviderPage: Boolean = false,
        audioLanguages: List<String> = listOf("hindi"),
        sizeBytes: Long? = 700_000_000L,
    ) = QualityOption(
        band = band,
        title = band,
        streamId = streamId,
        playUrl = null,
        sizeBytes = sizeBytes,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        audioLanguages = audioLanguages,
        isProviderPage = isProviderPage,
        protocol = protocol,
    )

    @Test fun preflightRefusesUnsaveableBeforeStart() {
        assertTrue(downloadPreflight(option()).canSave)
        assertTrue(downloadPreflight(option(protocol = "hls")).canSave)
        // Unknown protocol with a handle still saves (legacy door).
        assertTrue(downloadPreflight(option(protocol = null)).canSave)
        val dash = downloadPreflight(option(protocol = "dash"))
        assertFalse(dash.canSave)
        assertTrue(dash.reason!!.contains("cannot be saved"))
        assertFalse(downloadPreflight(option(isProviderPage = true)).canSave)
        assertFalse(downloadPreflight(option(streamId = "")).canSave)
    }

    @Test fun prepareReadyNeverStandsOnUnsaveableCopy() {
        assertTrue(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(quality = "720p", streamId = "h", protocol = "hls"),
            ),
        )
        assertFalse(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(quality = "720p", streamId = "h", protocol = "dash"),
            ),
        )
        assertFalse(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(quality = "720p", protocol = "hls"),
            ),
        )
        // Filtered out of the Ready verdict entirely.
        val filtered = filterPreparedQualitiesForBand(
            listOf(
                VerifiedDownloadQuality(quality = "720p", streamId = "h", protocol = "dash"),
            ),
            null,
        )
        assertTrue(filtered.isEmpty())
    }

    @Test fun identityLineNamesTrueQualityLanguageSize() {
        assertEquals(
            "720p · Hindi · 700 MB",
            downloadIdentityLine(option()),
        )
        // Unnamed truth says so, never "Standard" as a quality claim.
        assertEquals(
            "Quality not named yet · Language not named yet · Size shown while saving",
            downloadIdentityLine(
                option(band = "unspecified", audioLanguages = emptyList(), sizeBytes = null),
            ),
        )
    }

    @Test fun sheetRowDeadWithReasonAndDirectPickSkipsDash() {
        val ladder = LadderForScope(
            options = listOf(
                option(band = "1080p", streamId = "h-dash", protocol = "dash"),
                option(band = "720p", streamId = "h-ok", protocol = "hls"),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val rows = sheetRowsFor(ladder, QualitySheetMode.DOWNLOAD, true, "720p")
        val dashRow = rows.first { it.band == "1080p" && !it.isAuto }
        assertTrue(dashRow.isDead)
        assertTrue(dashRow.downloadNote!!.contains("cannot be saved"))
        val okRow = rows.first { it.band == "720p" && !it.isAuto }
        assertFalse(okRow.isDead)
        assertTrue(okRow.downloadNote!!.contains("720p · Hindi"))
        // Direct pick never starts the unsaveable copy.
        val direct = directDownloadOption(ladder, "1080p", true, "720p")
        assertEquals("720p", direct?.band)
        assertEquals(listOf("720p"), keepableDownloadCategories(ladder))
    }

    @Test fun noStartedToastBeforeBytes() {
        val src = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        ).readText()
        assertFalse(src.contains("Download started — progress"))
        assertFalse(src.contains("\"Downloading \$printLabel"))
        assertTrue(src.contains("Preparing download — progress shows"))
        // Sheet tap preflights before closing the sheet.
        assertTrue(src.contains("Preflight before Start (28 Dec)"))
    }
}
