package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * First-frame truth (24 Dec 2026): a mint is not a play. The recipe
 * `played` report is staged at mint and sent only when a frame
 * renders; a black copy banks no vote into ranking. The manual
 * quality toast names the actual minted band, and the give-up
 * failure report carries the closed beacon class.
 */
class FirstFramePlayedReportTest {

    private fun recipe(id: String = "r-1") =
        WireRecipe(recipeId = id, recipeVersion = 1, band = "1080p")

    private fun plan(band: String = "720p") = RecipePlan(
        recipes = listOf(recipe()), releaseId = 555L, band = band,
    )

    @Test fun pendingReportConsumesOnceForItsHandleOnly() {
        val store = PlayerSessionStore()
        store.stagePendingPlayedReport("direct-a", plan(), recipe(), mintedBand = "540p", nowMs = 1_000L)
        // A frame on another copy must not spend this copy's vote.
        assertNull(store.consumePendingPlayedReport("direct-b", nowMs = 2_000L))
        val pending = store.consumePendingPlayedReport("direct-a", nowMs = 2_000L)
        assertEquals("r-1", pending?.recipe?.recipeId)
        assertEquals("540p", pending?.mintedBand)
        // Exactly once: ticker + frame callback both calling is safe.
        assertNull(store.consumePendingPlayedReport("direct-a", nowMs = 2_000L))
    }

    @Test fun stalePendingReportExpiresAndNeverVotes() {
        val store = PlayerSessionStore()
        store.stagePendingPlayedReport("direct-a", plan(), recipe(), nowMs = 0L)
        val late = PlayerSessionStore.PENDING_PLAYED_TTL_MS + 1L
        assertNull(store.consumePendingPlayedReport("direct-a", nowMs = late))
    }

    @Test fun newestMintWinsAndFailureClears() {
        val store = PlayerSessionStore()
        store.stagePendingPlayedReport("h", plan(), recipe("old"), nowMs = 0L)
        store.stagePendingPlayedReport("h", plan(), recipe("new"), nowMs = 1L)
        assertEquals("new", store.consumePendingPlayedReport("h", nowMs = 2L)?.recipe?.recipeId)
        store.stagePendingPlayedReport("h", plan(), recipe(), nowMs = 3L)
        store.clearPendingPlayedReport("h")
        assertNull(store.consumePendingPlayedReport("h", nowMs = 4L))
        assertNull(store.consumePendingPlayedReport(null, nowMs = 4L))
        assertNull(store.consumePendingPlayedReport("  ", nowMs = 4L))
    }

    @Test fun toastNamesActualMintedBandNotTheWish() {
        assertEquals("540p", ManualQualityFallbackPolicy.actualBand("540p", "720p"))
        assertEquals("720p", ManualQualityFallbackPolicy.actualBand(null, "720p"))
        assertEquals("720p", ManualQualityFallbackPolicy.actualBand("  ", "720p"))
        assertEquals(
            "1080p is slow. Playing 540p.",
            ManualQualityFallbackPolicy.stepDownMessage("1080p", "540p", "720p", slow = true),
        )
        assertEquals(
            "1080p not available, playing 540p",
            ManualQualityFallbackPolicy.stepDownMessage("1080p", "540p", "720p", slow = false),
        )
    }

    @Test fun startErrorClassRidesBesideSummaryAndClears() {
        val store = PlayerSessionStore()
        store.recordStartError("ERROR_CODE_IO_BAD_HTTP_STATUS ...", "http_status", 403)
        assertEquals("http_status", store.lastStartErrorClass.value)
        assertEquals(403, store.lastStartHttpStatus.value)
        store.clearStartError()
        assertNull(store.lastStartError.value)
        assertNull(store.lastStartErrorClass.value)
        assertEquals(0, store.lastStartHttpStatus.value)
        // A blank summary records no class either: no stale strike.
        store.recordStartError("  ", "parse", 200)
        assertNull(store.lastStartErrorClass.value)
        assertEquals(0, store.lastStartHttpStatus.value)
    }

    private fun source(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, rel).readText()
    }

    @Test fun noMintSiteReportsPlayedBeforeFrame() {
        val player = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        val detail = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        // The only played send left is the first-frame consumer.
        assertEquals(1, player.split("reportPlayed(").size - 1)
        assertFalse(detail.contains("reportPlayed("))
        assertTrue(player.contains("override fun onRenderedFirstFrame()"))
        assertTrue(player.contains("reportRecipePlayedAfterFrame()"))
        assertTrue(player.contains("consumePendingPlayedReport(handle)"))
        assertTrue(detail.contains("stagePendingPlayedReport("))
        // Failure report carries the closed class, timeout when hung.
        assertTrue(player.contains("failureClass = failureClass"))
        assertTrue(player.contains("lastStartErrorClass"))
        // Toast waits for mint truth on the recipe path.
        assertTrue(player.contains("emitQualityToast(auto, actualBand"))
        assertTrue(player.contains("actualBand(lowerMinted.band, lower)"))
    }
}
