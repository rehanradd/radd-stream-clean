package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.StreamCategory
import com.raddstream.app.player.recipe.RecipePlan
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
        mimeType: String? = null,
        streamCategory: StreamCategory? = null,
        recipePlan: RecipePlan? = null,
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
        streamCategory = streamCategory,
        recipePlan = recipePlan,
        mimeType = mimeType,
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

    @Test fun preflightRefusesDashProvenByMimeOrCategoryAlone() {
        // No protocol word at all — MIME proof only.
        assertFalse(
            downloadPreflight(
                option(protocol = null, mimeType = "application/dash+xml"),
            ).canSave,
        )
        // Progressive label, DASH bytes: manifest MIME wins.
        assertFalse(
            downloadPreflight(
                option(protocol = "progressive", mimeType = "application/dash+xml"),
            ).canSave,
        )
        // Category proof only (the old INSTANT_STREAM shape).
        assertFalse(
            downloadPreflight(
                option(
                    protocol = null,
                    streamCategory = StreamCategory(
                        StreamCategory.Kind.INSTANT_STREAM, "DASH",
                    ),
                ),
            ).canSave,
        )
        // HLS category/mime still saves; DASH is not HLS.
        val dash = option(protocol = "dash", mimeType = "application/dash+xml")
        assertTrue(isDashOption(dash))
        assertFalse(isHlsOption(dash))
        assertTrue(isManifestOption(dash))
        val hls = option(protocol = "hls")
        assertTrue(isHlsOption(hls))
        assertFalse(isDashOption(hls))
        assertTrue(isManifestOption(hls))
        assertFalse(isManifestOption(option()))
    }

    @Test fun preflightMixedDashPlanSavesOnlyThroughProvenSaverRecipe() {
        fun plan(vararg protocols: String?) = RecipePlan(
            recipes = protocols.mapIndexed { index, protocol ->
                WireRecipe(recipeId = "r$index", protocol = protocol)
            },
            protocol = "dash",
        )
        // Mixed dash+hls: the hls recipe is the saver.
        assertTrue(
            downloadPreflight(
                option(protocol = "dash", recipePlan = plan("dash", "hls")),
            ).canSave,
        )
        // Dash + unknown recipe: no proven saver, refuse.
        assertFalse(
            downloadPreflight(
                option(protocol = "dash", recipePlan = plan("dash", null)),
            ).canSave,
        )
        // Every recipe DASH refuses even under an hls label.
        assertFalse(
            downloadPreflight(
                option(protocol = "hls", recipePlan = plan("dash", "dash")),
            ).canSave,
        )
        // Plan-proven DASH with no saver recipe refuses.
        assertFalse(
            downloadPreflight(
                option(protocol = null, recipePlan = plan("dash")),
            ).canSave,
        )
    }

    @Test fun prepareReadyRefusesDashProvenByMimeAlone() {
        assertFalse(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h",
                    mimeType = "application/dash+xml",
                ),
            ),
        )
        assertFalse(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h", protocol = "hls",
                    recipes = listOf(WireRecipe(recipeId = "r1", protocol = "dash")),
                ),
            ),
        )
        // Mixed dash+hls prepare answer still saves via hls.
        assertTrue(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h", protocol = "dash",
                    recipes = listOf(
                        WireRecipe(recipeId = "r1", protocol = "dash"),
                        WireRecipe(recipeId = "r2", protocol = "hls"),
                    ),
                ),
            ),
        )
        // The verified row keeps dash + dash MIME + DASH category.
        val row = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", band = "720p", streamId = "h",
                    protocol = "dash", mimeType = "application/dash+xml",
                    recipes = listOf(
                        WireRecipe(recipeId = "r1", protocol = "dash"),
                        WireRecipe(recipeId = "r2", protocol = "hls"),
                    ),
                ),
            ),
        ).single()
        assertEquals("dash", row.protocol)
        assertEquals("application/dash+xml", row.mimeType)
        assertEquals("DASH", row.streamCategory?.container)
        assertTrue(downloadPreflight(row).canSave)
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
