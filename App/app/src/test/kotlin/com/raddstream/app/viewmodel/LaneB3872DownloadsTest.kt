package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadEntity
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.findDuplicateDownload
import com.raddstream.app.data.downloads.frozenDownloadTotal
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3872 lane B: download servers/sheet/FIFO/total/dedupe. */
class LaneB3872DownloadsTest {

    private fun recipe(id: String, host: String, rank: Int, mirror: Boolean = false) =
        WireRecipe(
            recipeId = id, recipeVersion = 1, rank = rank, host = host,
            band = "720p", protocol = "progressive", provenAt = 1L,
            recipeTtlSeconds = 604800L, mintTtlSeconds = 600L,
            downloadOnly = if (mirror) true else null,
            sameCopyPlayDownload = if (mirror) false else true,
        )

    private fun option(plan: RecipePlan) = QualityOption(
        band = "720p", title = "720p", streamId = "42", playUrl = null,
        sizeBytes = 700_000_000L, backupHandles = emptyList(),
        playsHere = true, resumable = true, copies = 1,
        isProviderPage = false,
        recipePlan = plan,
    )

    @Test
    fun mirrorIsDownloadChoiceOnlyNeverPlay() {
        val plan = RecipePlan(
            recipes = listOf(
                recipe("s1", "cineverse", 1),
                recipe("m1", "hubcloud", 2, mirror = true),
            ),
            recommendedRecipeId = "m1",
        )
        assertEquals(listOf("cineverse"), plan.allHostNames())
        assertEquals(
            listOf("cineverse", "hubcloud"),
            plan.allHostNames(forDownload = true),
        )
        assertEquals("s1", plan.recommendedRecipe()?.recipeId)
        assertEquals("cineverse", plan.hostName())
        val ladder = LadderForScope(
            options = listOf(option(plan)), autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val playRows = sheetRowsFor(
            ladder, QualitySheetMode.PLAY, true, "720p",
        ).filter { !it.isAuto }
        assertEquals(1, playRows.size)
        val downloadRows = sheetRowsFor(
            ladder, QualitySheetMode.DOWNLOAD, true, "720p",
        )
        // 3889: one live category row; mirror hidden in plan
        // background. Team B: unproven 1080/480 are dead honest
        // rows around it, never selectable.
        assertEquals(2, downloadRows.count { !it.isDead }) // Auto + 720p
        val live720 = downloadRows.first { it.band == "720p" }
        assertEquals("720p", live720.title)
        assertEquals("700 MB", live720.sizeLine)
        assertEquals(2, live720.option?.recipePlan?.recipes?.size)
    }

    @Test
    fun allMirrorVerifiedBandIsDownloadOnly() {
        val quality = VerifiedDownloadQuality(
            quality = "720p", streamId = "42", band = "720p",
            recipes = listOf(recipe("m1", "filepress", 1, mirror = true)),
        )
        val ladder = verifiedDownloadLadder(listOf(quality))
        assertFalse(ladder.options.single().playsHere)
        assertEquals(listOf("720p"), ladder.downloadOnlyBands)
    }

    @Test
    fun singleFifoNumberingAcrossKeepAndSave() {
        fun device(id: String, at: Long) = DeviceDownload(
            id = id, title = "T", printLabel = "720p",
            state = DeviceDownloadState.QUEUED, bytesDownloaded = 0L,
            bytesTotal = 10L, localUri = null, mimeType = "video/mp4",
            fileName = "$id.mp4", enqueuedAt = at,
        )
        fun keep(id: String, at: Long) = KeptItem(
            id = id, title = "T", printLabel = "720p",
            bytesDownloaded = 0L, bytesTotal = 10L,
            state = KeepState.QUEUED, expiresAtMillis = null,
            enqueuedAt = at,
        )
        val rows = listOf(
            DownloadRow.Device(device("d2", 200L)),
            DownloadRow.Keep(keep("k1", 100L)),
            DownloadRow.Device(device("d3", 300L)),
        )
        val positions = queuedDownloadPositions(rows)
        assertEquals(1, positions["k1"])
        assertEquals(2, positions["d2"])
        assertEquals(3, positions["d3"])
        assertEquals(positions, queuedDevicePositions(rows))
        assertEquals(positions, queuedKeepPositions(rows))
    }

    @Test
    fun frozenTotalNeverWanders() {
        assertEquals(
            1_000L,
            frozenDownloadTotal(1_000L, 2_000L, 100L, frozen = true),
        )
        // 3926: frozen NEVER grows, even past it — re-adopting the live
        // estimate every tick grew the shown size all download.
        assertEquals(
            1_000L,
            frozenDownloadTotal(1_000L, 2_000L, 1_500L, frozen = true),
        )
    }

    @Test
    fun dedupeNeverMergesDifferentWorkOrEpisodeIntoMovie() {
        val movie = DeviceDownloadEntity(
            id = "1", handle = "h1", url = "u", title = "Same",
            printLabel = "720p", mimeType = "video/mp4",
            fileName = "Same 720p.mp4", bytesTotal = 10L,
            state = DeviceDownloadState.READY, band = "720p",
            postId = 10,
        )
        // Different known work, same title+filename: not a duplicate.
        assertNull(
            findDuplicateDownload(
                listOf(movie), "h2", "Same", "Same 720p.mp4",
                emptyList(),
                scope = DownloadScope(postId = 11), band = "720p",
            ),
        )
        // Episode tap must not collapse into the movie row.
        assertNull(
            findDuplicateDownload(
                listOf(movie), "h2", "Same", "Same 720p.mp4",
                emptyList(),
                scope = DownloadScope(season = 1, episode = 2, postId = 10),
                band = "720p",
            ),
        )
        // Same work+band+filename still dedupes to one row.
        assertEquals(
            "1",
            findDuplicateDownload(
                listOf(movie), "h2", "Same", "Same 720p.mp4",
                emptyList(),
                scope = DownloadScope(postId = 10), band = "720p",
            )?.id,
        )
    }
}
