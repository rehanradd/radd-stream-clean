package com.raddstream.app.viewmodel

import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.screens.downloadRowTagLine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team B (APK4480, Stranger Things): Download -> "This episode"
 * started 1080p at once with no 480p choice; the later quality
 * sheet showed Auto up to 720p + 1080p RECOMMENDED only, no 480p;
 * the downloaded 952 MB file then played labelled AUTO 720P.
 *
 * Pins: a download tap with more than one band opens the quality
 * choice before anything starts (movie, next episode, batch),
 * 480/720/1080 availability is honest on the sheet (selectable
 * when proven, dead row when not), prepare verifies every band
 * (remembered quality only pre-selects), proven in-copy tiers
 * expand into selectable rows, and a downloaded file paints its
 * actual band, never Auto-capped 720.
 */
class TeamBDownloadQualityChoiceTest {

    private fun option(band: String, sizeBytes: Long? = null) = QualityOption(
        band = band,
        title = band,
        streamId = "h-$band",
        playUrl = null,
        sizeBytes = sizeBytes,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        isProviderPage = false,
    )

    private fun only1080() = LadderForScope(
        options = listOf(option("1080p", 952_000_000L)),
        autoBand = "1080p",
        downloadOnlyBands = emptyList(),
    )

    @Test
    fun `download sheet names 480 and 720 honestly when only 1080 is proven`() {
        val rows = sheetRowsFor(
            only1080(), QualitySheetMode.DOWNLOAD,
            premiumAccess = true, freeQualityCap = "2160p",
            selectedBand = "1080p",
        )
        val bands = rows.map { it.band.lowercase() }
        assertTrue("480p must be visible, rows=$bands", "480p" in bands)
        assertTrue("720p must be visible, rows=$bands", "720p" in bands)
        // Unproven bands are dead rows, never a tap that fails.
        assertTrue(rows.first { it.band == "480p" }.isDead)
        assertTrue(rows.first { it.band == "720p" }.isDead)
        assertFalse(rows.first { it.band == "1080p" }.isDead)
        // Auto names the band it will really save.
        val auto = rows.first { it.isAuto }
        assertTrue("Auto title must name 1080p: ${auto.title}", "1080p" in auto.title)
    }

    @Test
    fun `browse sheet names 480 honestly when only 1080 is proven`() {
        val rows = sheetRowsFor(
            only1080(), QualitySheetMode.BROWSE,
            premiumAccess = true, freeQualityCap = "2160p",
        )
        val row480 = rows.firstOrNull { it.band == "480p" }
        assertTrue("480p row must exist in browse sheet", row480 != null)
        assertTrue(row480!!.isDead)
    }

    @Test
    fun `downloaded file paints actual band never auto capped 720`() {
        val state = PlayerUiState(
            qualityAuto = false,
            qualityBand = "1080p",
            playingVideoHeight = 1080,
        )
        assertEquals("1080P", state.qualityLabel)
        assertEquals("1080P", state.qualityChoiceLabel)
        // The local armer must not mark a fixed file as Auto:
        // Auto paint caps at 720, which mislabelled the 1080 file.
        val vm = File(VM_PATH).readText()
        val local = vm.substringAfter("private fun armLocalQualityChoices()")
            .substringBefore("private fun switchPositionMs()")
        assertTrue(
            "local file must arm qualityAuto = false",
            "qualityAuto = false" in local,
        )
        assertFalse(
            "local file must never arm qualityAuto = true",
            "qualityAuto = true" in local,
        )
    }

    @Test
    fun `downloads row tag uses actual band when label names no quality`() {
        assertEquals(
            "S1 E1 · 1080p",
            downloadRowTagLine("S1 E1", "Standard quality", band = "1080p"),
        )
        assertEquals(
            "1080p",
            downloadRowTagLine(null, null, band = "1080p"),
        )
    }

    @Test
    fun `every download tap opens quality choice before start when bands exist`() {
        val vm = File(DETAIL_VM_PATH).readText()
        // One shared decision, used by movie + next-episode + batch.
        assertTrue(
            "shared downloadNeedsQualityChoice decision must exist",
            "downloadNeedsQualityChoice" in vm,
        )
        val seriesRow = vm.substringAfter("fun downloadSeriesRow(")
            .substringBefore("fun openBatchDownloadSheet(")
        assertTrue(
            "Next episode must open the quality sheet, not keepRung at once",
            "openSheet(QualitySheetMode.DOWNLOAD" in seriesRow,
        )
        val batch = vm.substringAfter("fun openBatchDownloadSheet(")
            .substringBefore("fun startBatchDownload(")
        assertTrue(
            "batch/whole-season must offer band rows before starting",
            "batchEpisodes" in batch && "qualitySheet" in batch,
        )
    }

    @Test
    fun `prepare verifies every band remembered quality only preselects`() {
        val vm = File(DETAIL_VM_PATH).readText()
        val prepare = vm.substringAfter("private fun prepareDownloadForDetail()")
            .substringBefore("private fun maybeReprepareDownload()")
        assertFalse(
            "prepare must not hunt only the remembered band",
            "quality = pickedBand" in prepare,
        )
        assertFalse(
            "prepare answer must not be filtered to the remembered band",
            "filterPreparedQualitiesForBand(first, pickedBand)" in prepare,
        )
    }

    @Test
    fun `proven in-copy tiers expand into selectable bands`() {
        val two = File(TWO_BUTTON_PATH).readText()
        assertTrue(
            "expandProvenTierBands must exist in the pure layer",
            "fun expandProvenTierBands" in two,
        )
        val vm = File(DETAIL_VM_PATH).readText()
        assertTrue(
            "detail ladders must expand proven tiers (480 inside a 1080 copy)",
            "expandProvenTierBands" in vm,
        )
    }


    @Test
    fun `proven tiers inside a 1080 copy make 480 selectable same copy`() {
        val recipe = com.raddstream.app.network.models.WireRecipe(
            recipeId = "r1",
            host = "host-a",
            band = "1080p",
            protocol = "hls",
            copyId = 7L,
            qualityOptions = listOf(
                com.raddstream.app.network.models.WireQualityOption(
                    band = "1080p", exactHeight = 1080,
                    sizeBytes = 952_000_000L,
                ),
                com.raddstream.app.network.models.WireQualityOption(
                    band = "720p", exactHeight = 720,
                    sizeBytes = 520_000_000L,
                ),
                com.raddstream.app.network.models.WireQualityOption(
                    band = "480p", exactHeight = 540,
                    sizeBytes = 260_000_000L,
                ),
                // Seed tier must never expand into a fake choice.
                com.raddstream.app.network.models.WireQualityOption(
                    band = "360p", exactHeight = 360,
                    seedOnly = true, qualityTruth = "seed_unproven",
                ),
            ),
        )
        val ladder = LadderForScope(
            options = listOf(
                option("1080p", 952_000_000L).copy(
                    streamId = "h-copy",
                    copyId = 7L,
                    recipeId = "r1",
                    recipePlan = com.raddstream.app.player.recipe.RecipePlan(
                        recipes = listOf(recipe),
                        band = "1080p",
                        protocol = "hls",
                    ),
                ),
            ),
            autoBand = "1080p",
            downloadOnlyBands = emptyList(),
        )
        val expanded = expandProvenTierBands(ladder)
        assertEquals(
            listOf("1080p", "720p", "480p"),
            keepableDownloadCategories(expanded),
        )
        assertTrue(downloadNeedsQualityChoice(expanded))
        assertFalse(downloadNeedsQualityChoice(only1080()))
        val row480 = sheetRowsFor(
            expanded, QualitySheetMode.DOWNLOAD,
            premiumAccess = true, freeQualityCap = "2160p",
            selectedBand = "1080p",
        ).first { it.band == "540p" }
        assertFalse("480 category must be selectable", row480.isDead)
        assertEquals("480p", row480.title)
        assertEquals("h-copy", row480.option?.streamId)
        assertEquals(7L, row480.option?.copyId)
        assertEquals(260_000_000L, row480.option?.sizeBytes)
    }

    @Test
    fun `one keepable band still opens the download sheet 31 Dec`() {
        // Dhurandhar: one keepable 720p band started a 2.0 GB
        // download with no quality choice asked. The sheet is
        // the confirmation even when it is the only band.
        val single720 = LadderForScope(
            options = listOf(option("720p", 2_000_000_000L)),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        assertFalse(downloadNeedsQualityChoice(single720))
        assertTrue(downloadSheetShouldOpen(single720))
        assertTrue(downloadSheetShouldOpen(only1080()))
        assertFalse(
            downloadSheetShouldOpen(
                LadderForScope(emptyList(), null, emptyList()),
            ),
        )
        // Every Detail download door reads the same decision:
        // movie primary, episode icon, next-episode row.
        val vm = File(DETAIL_VM_PATH).readText()
        assertTrue(
            "movie/episode/next-episode must gate on downloadSheetShouldOpen",
            vm.split("downloadSheetShouldOpen(").size - 1 >= 3,
        )
        val batch = vm.substringAfter("fun openBatchDownloadSheet(")
            .substringBefore("fun startBatchDownload(")
        assertTrue(
            "batch must ask even for one band",
            "bands.isNotEmpty()" in batch,
        )
        assertFalse(
            "batch must not auto-start a single band",
            "bands.size > 1" in batch,
        )
    }

    @Test
    fun `batch rows auto names band and missing 480 is dead honest`() {
        val rows = batchDownloadSheetRows(
            bands = listOf("1080p", "720p"),
            sizes = mapOf("1080p" to 4_000_000_000L, "720p" to 2_000_000_000L),
            recommendedBand = "720p",
        )
        assertEquals(
            listOf("auto", "1080p", "720p", "480p"),
            rows.map { it.band },
        )
        assertTrue(rows.first().title.contains("720p"))
        assertEquals("720p", rows.first().option?.band)
        assertTrue(rows.first { it.band == "480p" }.isDead)
        assertFalse(rows.first { it.band == "720p" }.isDead)
    }

    private companion object {
        const val VM_PATH =
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt"
        const val DETAIL_VM_PATH =
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt"
        const val TWO_BUTTON_PATH =
            "src/main/kotlin/com/raddstream/app/viewmodel/TwoButtonDetail.kt"
    }
}
