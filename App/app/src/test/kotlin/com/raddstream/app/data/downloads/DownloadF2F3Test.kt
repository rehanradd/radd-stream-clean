package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipePlan
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F2 minted-recipe copy pin + F3 `.part` atomic isolation
 * (27 Dec 2026). F2: the download row carries the copy actually
 * playing (minted recipe, its size, staged metadata), never the
 * recommended recipe standing in for it. F3: partial bytes live
 * under `<fileName>.part`; the final name appears only at the
 * completion rename after sync/sniff/probe/length gates, before
 * READY — and percent stays capped below 100 until READY.
 */
class DownloadF2F3Test {

    private fun recipe(id: String, copy: Long, rank: Int, size: Long?) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = id,
        band = "720p", protocol = "hls", copyId = copy, sizeBytes = size,
        steps = listOf(WireRecipeStep(step = 1, type = "get", url = "https://example.invalid/")),
    )

    private fun plan(minted: String?) = RecipePlan(
        recipes = listOf(
            recipe("r-rec", 11L, 1, 1_000L),
            recipe("r-minted", 22L, 2, 2_000L),
        ),
        band = "720p", recommendedRecipeId = "r-rec",
        mintedRecipeId = minted, protocol = "hls",
    )

    @Test
    fun mintedRecipeWinsPinOverRecommended() {
        val minted = plan(minted = "r-minted")
        assertEquals("r-minted", minted.pinnedRecipeId())
        assertEquals(22L, minted.remintRecipe()?.copyId)
        assertEquals(2_000L, minted.remintRecipe()?.sizeBytes)
    }

    @Test
    fun unmintedPlanPinsRecommendedAndBlankMintedFallsBack() {
        assertEquals("r-rec", plan(minted = null).pinnedRecipeId())
        assertEquals("r-rec", plan(minted = " ").pinnedRecipeId())
        assertEquals(11L, plan(minted = null).remintRecipe()?.copyId)
    }

    @Test
    fun partNamesRoundTripAndSiblingsCoverBoth() {
        assertEquals("Movie 720p.mp4.part", partFileName("Movie 720p.mp4"))
        assertEquals("Movie 720p.mp4.part", partFileName("Movie 720p.mp4.part"))
        assertEquals("Movie 720p.mp4", finalFileName("Movie 720p.mp4.part"))
        assertEquals("Movie 720p.mp4", finalFileName("Movie 720p.mp4"))
        assertEquals(
            listOf("/d/Movie.mp4.part", "/d/Movie.mp4"),
            partSiblingPaths("/d/Movie.mp4.part"),
        )
        assertEquals(
            listOf("/d/Movie.mp4", "/d/Movie.mp4.part"),
            partSiblingPaths("/d/Movie.mp4"),
        )
    }

    @Test
    fun freshRowCreatesPartAndNeverAdoptsOrphanFinal() {
        // No stored uri, orphan final from a deleted row: fresh
        // .part, orphan untouched — no spliced copy.
        assertEquals(
            PartTargetDecision.CREATE_PART,
            partTargetDecision(false, null, -1L, 5_000L, 0L),
        )
        assertEquals(
            PartTargetDecision.CREATE_PART,
            partTargetDecision(false, null, -1L, -1L, 0L),
        )
    }

    @Test
    fun killMidWriteResumesPartFinalAbsent() {
        assertEquals(
            PartTargetDecision.USE_PART,
            partTargetDecision(false, "Movie.mp4.part", 400L, -1L, 400L),
        )
        // Stored uri lost in the kill window: the .part on disk is
        // still this row's resume bytes, judged by length gates.
        assertEquals(
            PartTargetDecision.USE_PART,
            partTargetDecision(false, null, 400L, -1L, 400L),
        )
    }

    @Test
    fun legacyFinalPartialAdoptsToPart() {
        assertEquals(
            PartTargetDecision.ADOPT_FINAL_TO_PART,
            partTargetDecision(false, "Movie.mp4", -1L, 400L, 400L),
        )
        // Both present: the ledger-matching file wins.
        assertEquals(
            PartTargetDecision.USE_PART,
            partTargetDecision(false, "Movie.mp4", 400L, 900L, 400L),
        )
        assertEquals(
            PartTargetDecision.ADOPT_FINAL_TO_PART,
            partTargetDecision(false, "Movie.mp4", 100L, 400L, 400L),
        )
        // Neither matches: longer bytes win, gates judge after.
        assertEquals(
            PartTargetDecision.USE_PART,
            partTargetDecision(false, "Movie.mp4", 900L, 400L, 0L),
        )
        assertEquals(
            PartTargetDecision.ADOPT_FINAL_TO_PART,
            partTargetDecision(false, "Movie.mp4", 100L, 900L, 0L),
        )
    }

    @Test
    fun killAfterRenameBeforeReadyAdoptsCompletedFinal() {
        // .part renamed to final, READY stamp never landed: the
        // final holds exactly the ledger bytes.
        assertEquals(
            PartTargetDecision.USE_FINAL_COMPLETED,
            partTargetDecision(false, "Movie.mp4.part", -1L, 5_000L, 5_000L),
        )
        // A final that does not match the ledger is not proven:
        // fresh .part, never READY on a guess.
        assertEquals(
            PartTargetDecision.CREATE_PART,
            partTargetDecision(false, "Movie.mp4.part", -1L, 4_000L, 5_000L),
        )
        assertEquals(
            PartTargetDecision.CREATE_PART,
            partTargetDecision(false, "Movie.mp4.part", -1L, 5_000L, 0L),
        )
    }

    @Test
    fun readyRowNeverRenamed() {
        assertEquals(
            PartTargetDecision.USE_EXISTING_FINAL,
            partTargetDecision(true, "Movie.mp4", -1L, 5_000L, 5_000L),
        )
        assertEquals(
            PartTargetDecision.USE_EXISTING_FINAL,
            partTargetDecision(true, "Movie.mp4.part", 5_000L, -1L, 5_000L),
        )
    }

    @Test
    fun sourcePinsF2PlayerAndSmartCarryPinSizeMeta() {
        val player = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).readText()
        val door = player.substringAfter("fun downloadCurrentCopy()")
            .substringBefore("private fun currentRecipePlan()")
        assertTrue(door.contains("copyId = plan?.remintRecipe()?.copyId"))
        assertTrue(door.contains("recipeId = plan?.pinnedRecipeId()"))
        assertTrue(door.contains("rendition.print.sizeBytes.takeIf { it > 0L }"))
        assertTrue(door.contains("store.peekTitleMeta(handle)"))
        assertTrue(door.contains("DownloadMetadataSnapshot("))

        val smart = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/SmartDownloadsRunner.kt",
        ).readText()
        // Snapshot from the already-fetched detail only.
        assertTrue(smart.contains("metadata = DownloadMetadataSnapshot("))
        assertTrue(smart.contains("year = detail.year"))
        assertTrue(smart.contains("metadata = metadata,"))

        val repo = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/DeviceDownloadsRepository.kt",
        ).readText()
        // No enqueue/preparing fallback pins recommended over minted.
        assertFalse(repo.contains("recipeId = recipeId ?: recipePlan?.recommendedRecipeId"))
        assertFalse(repo.contains("recipeId = recipeId ?: recipePlan.recommendedRecipeId"))
        assertFalse(repo.contains("copyId = copyId ?: recipePlan?.recommendedRecipe()?.copyId"))
        // Duplicate identity lands only on zero-byte rows.
        assertTrue(repo.contains("val zeroBytes = row.bytesDownloaded <= 0L"))
        assertTrue(repo.contains("if (it.bytesDownloaded > 0L) it.copyId"))
        // Remove deletes both siblings.
        assertTrue(repo.contains("partSiblingPaths(path)"))
        // Honest percent: 100 only at READY.
        assertTrue(repo.contains("if (state == DeviceDownloadState.READY) 100 else 99"))
    }

    @Test
    fun sourcePinsF3PartBeforeReadyRenameAfterProbe() {
        val service = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/DownloadService.kt",
        ).readText()
        val prepare = service.substringAfter("private fun prepareOutput")
            .substringBefore("private fun outputLength")
        assertTrue(prepare.contains("partTargetDecision("))
        assertTrue(prepare.contains("partFileName(finalFile.name)"))
        // MediaStore rows untouched by .part.
        assertTrue(prepare.contains("existing.scheme == \"content\""))

        val rename = service.substringAfter("private fun renameToProvenContainer")
            .substringBefore("private fun extractorProvesPlayable")
        // A proven .part renames even when extension/MIME match.
        assertTrue(rename.contains("finalFileName(entry.fileName)"))
        assertTrue(rename.contains("lengthAfter == lengthBefore"))

        // Every merged-file markReady is preceded in its drive by
        // the probe and the rename: no READY over an unproven
        // .part. The two extra markReady calls are the local HLS
        // package paths (package download + legacy wrap), whose
        // proof is package validation, not a container rename.
        assertEquals(6, service.split("repo.markReady(").size - 1)
        assertEquals(4, service.split("renameToProvenContainer(id, entry, target)").size - 1)
        assertTrue(service.contains("packageSink.validate()"))
        assertTrue(service.contains("wrapLegacyMergedIntoPackage("))
        assertTrue(service.contains("publishSidecar(sidecar.target)"))
    }
}
