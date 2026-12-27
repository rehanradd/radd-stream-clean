package com.raddstream.app.data.downloads

import com.google.gson.Gson
import com.raddstream.app.network.models.DownloadPrepareResponse
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipePlanCodec
import com.raddstream.app.viewmodel.filterPreparedQualitiesForBand
import com.raddstream.app.viewmodel.verifiedDownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same-copy download mega-batch: can_download, size, wave-2 exclusion. */
class DownloadSameCopyMegaBatchTest {

    private fun recipe(id: String, copy: Long, rank: Int) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = id,
        band = "720p", protocol = "hls", copyId = copy,
        steps = listOf(WireRecipeStep(step = 1, type = "get", url = "https://example.invalid/")),
    )

    private fun plan() = RecipePlan(
        recipes = listOf(recipe("r-a", 11L, 1), recipe("r-b", 22L, 2)),
        band = "720p", recommendedRecipeId = "r-a", protocol = "hls",
    )

    private fun entity(
        attempts: Int = 1,
        downloaded: Long = 0L,
        atLast: Long = 0L,
        state: DeviceDownloadState = DeviceDownloadState.FAILED,
        errorKind: String? = DeviceDownloadErrorKind.TRANSFER_FAILED,
    ) = DeviceDownloadEntity(
        id = "d1", handle = "11", title = "T", printLabel = "720p",
        bytesDownloaded = downloaded, bytesAtLastAttempt = atLast,
        state = state, attempts = attempts, errorKind = errorKind,
        copyId = 11L, recipeId = "r-a",
        recipePlanJson = RecipePlanCodec.encode(plan()),
    )

    @Test
    fun canDownloadFalseIsPlayOnlyAndNeverReady() {
        val playOnly = VerifiedDownloadQuality(
            quality = "720p", streamId = "11", copyId = 11L,
            recipeId = "r-a", protocol = "hls", canDownloadWire = false,
        )
        val downloadable = playOnly.copy(
            streamId = "22", copyId = 22L, recipeId = "r-b",
            canDownloadWire = true,
        )
        assertFalse(playOnly.canDownload)
        assertEquals(
            listOf("22"),
            filterPreparedQualitiesForBand(listOf(playOnly, downloadable), "720p")
                .map { it.streamId },
        )
        assertTrue(verifiedDownloadOptions(listOf(playOnly)).isEmpty())
        // Legacy payload naming no verdict still serves.
        assertTrue(playOnly.copy(canDownloadWire = null).canDownload)
        // can_download_proven=false alone never blocks conditional.
        assertTrue(
            playOnly.copy(canDownloadWire = null, canDownloadProven = false)
                .canDownload,
        )
    }

    @Test
    fun prepareWireDecodesTopLevelIdentitySizeAndVerdict() {
        val response = Gson().fromJson(
            """{"ok":true,"release_id":7,"copy_id":11,"can_download":false,
                "size_bytes":123456789,"copy_size_bytes":123456789,
                "qualities":[{"quality":"720p","stream_id":"11","copy_id":11,
                "can_download":false}]}""",
            DownloadPrepareResponse::class.java,
        )
        assertEquals(11L, response.copyId)
        assertEquals(false, response.canDownload)
        assertEquals(123456789L, response.sizeBytes)
        assertFalse(response.qualities.single().canDownload)
    }

    @Test
    fun hlsOptionSizeUsesCopySizeNotUnknown() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "11", copyId = 11L,
                    recipeId = "r-a", protocol = "hls",
                    copySizeBytes = 900_000_000L, canDownloadWire = true,
                ),
            ),
        )
        assertEquals(900_000_000L, options.single().sizeBytes)
        assertEquals(11L, options.single().copyId)
        assertEquals("r-a", options.single().recipeId)
    }

    @Test
    fun failedCopyExcludedWave2MintsNextCopy() {
        val (recipes, copies) = failedWaveIds(
            entity(), DeviceDownloadErrorKind.TRANSFER_FAILED, 0L,
        )
        assertEquals(listOf("r-a"), recipes)
        assertEquals(listOf(11L), copies)
        val next = downloadPlanExcludingFailed(plan(), recipes, copies)!!
        assertEquals(listOf("r-b"), next.recipes.map { it.recipeId })
        assertNull(next.recommendedRecipeId)
    }

    @Test
    fun largePartialKeepsSameCopyUntilAttemptSix() {
        val big = entity(downloaded = 900_000_000L, atLast = 900_000_000L)
        val (recipes, copies) = failedWaveIds(
            big, DeviceDownloadErrorKind.TRANSFER_FAILED, 900_000_000L,
        )
        assertTrue(recipes.isEmpty() && copies.isEmpty())
        assertNull(waveExclusionForResume(big))
        // Bricked at attempt 6: wave-2 wins over a dead partial.
        val bricked = big.copy(attempts = 6)
        assertTrue(hasUntriedDownloadWave(bricked))
        assertEquals(listOf("r-a"), waveExclusionForResume(bricked)!!.first)
    }

    @Test
    fun manualRetryRearmsExhaustedSameCopyAutomaticDoesNot() {
        // Owned-fixture copy: every wave tried, cap reached, bytes kept.
        val exhausted = entity(attempts = 6, downloaded = 123_456L).copy(
            failedRecipeIds = listOf("r-a", "r-b"),
            failedCopyIds = listOf(11L, 22L),
        )
        assertTrue(manualRetryRearmsExhausted(exhausted, manualRetry = true))
        assertFalse(manualRetryRearmsExhausted(exhausted, manualRetry = false))
        // Untried wave remains: wave-2 owns retry, no same-copy re-arm.
        val waveLeft = entity(attempts = 6)
        assertFalse(manualRetryRearmsExhausted(waveLeft, manualRetry = true))
        // Not exhausted / not failed: ordinary resume rules stand.
        assertFalse(manualRetryRearmsExhausted(entity(attempts = 2), true))
        assertFalse(
            manualRetryRearmsExhausted(
                exhausted.copy(state = DeviceDownloadState.PAUSED), true,
            ),
        )
    }

    @Test
    fun ledgerBytesNeverRegressOnStaleOrInflightRecount() {
        // Owned-fixture row at 71 MB; pause/in-flight recount says
        // 61 MB — ledger keeps the proven bytes. Real progress wins.
        assertEquals(71_000_000L, durableDownloadedBytes(71_000_000L, 61_000_000L))
        assertEquals(72_000_000L, durableDownloadedBytes(71_000_000L, 72_000_000L))
        assertEquals(0L, durableDownloadedBytes(0L, 0L))
        assertEquals(5L, durableDownloadedBytes(-1L, 5L))
    }

    @Test
    fun prepareAndRateLimitFailureWaveToUntriedCopyOnRetry() {
        // Owned-fixture copies: prepare/rate-limit failure at 0 bytes
        // must exclude the pinned copy so Retry mints the next one,
        // not the same failing copy forever.
        for (kind in listOf(
            DeviceDownloadErrorKind.PREPARE_FAILED,
            DeviceDownloadErrorKind.RATE_LIMITED,
            DeviceDownloadErrorKind.INCOMPLETE_FILE,
            DeviceDownloadErrorKind.NOT_VOD,
        )) {
            val row = entity(errorKind = kind)
            val (recipes, copies) = failedWaveIds(row, kind, 0L)
            assertEquals(kind, listOf("r-a"), recipes)
            assertEquals(kind, listOf(11L), copies)
            assertTrue(kind, hasUntriedDownloadWave(row))
            assertEquals(kind, listOf("r-a"), waveExclusionForResume(row)!!.first)
        }
        // Only copy: never excluded, Retry still tries it.
        val only = entity(errorKind = DeviceDownloadErrorKind.PREPARE_FAILED).copy(
            recipePlanJson = RecipePlanCodec.encode(
                plan().copy(recipes = listOf(recipe("r-a", 11L, 1))),
            ),
        )
        assertTrue(
            failedWaveIds(only, DeviceDownloadErrorKind.PREPARE_FAILED, 0L)
                .first.isEmpty(),
        )
    }

    @Test
    fun saveFailureAndOnlyCopyNeverExclude() {
        val (recipes, _) = failedWaveIds(
            entity(), DeviceDownloadErrorKind.SAVE_FAILED, 0L,
        )
        assertTrue(recipes.isEmpty())
        val only = entity().copy(
            recipePlanJson = RecipePlanCodec.encode(
                plan().copy(recipes = listOf(recipe("r-a", 11L, 1))),
            ),
        )
        assertFalse(hasUntriedDownloadWave(only))
        assertTrue(
            failedWaveIds(only, DeviceDownloadErrorKind.HOST_REFUSED, 0L)
                .first.isEmpty(),
        )
    }
}
