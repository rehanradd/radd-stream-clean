package com.raddstream.app.viewmodel

import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.LadderRung
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.StreamCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3834 Lane A: Bandaa recipe play, detail/player quality sync, Home retry. */
class LaneA3834Test {

    private fun hlsOption(band: String = "720p", handle: String = "1") = QualityOption(
        band = band,
        title = "720p HD",
        streamId = handle,
        playUrl = "https://example.invalid/api/v1/stream?id=$handle",
        sizeBytes = null,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        isProviderPage = false,
        streamCategory = StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "M3U8"),
    )

    @Test
    fun `proven in-manifest bands merge into detail ladder`() {
        val ladder = LadderForScope(listOf(hlsOption()), "720p", emptyList())
        val merged = mergeExpandedQualityBands(ladder, listOf("1080p", "720p", "480p"))
        assertEquals(listOf("1080p", "720p", "480p"), merged.options.map { it.band })
        // Added rows share the HLS winner handle; no invented size.
        assertTrue(merged.options.all { it.streamId == "1" })
        assertTrue(merged.options.filter { it.band != "720p" }.all { it.sizeBytes == null })
    }

    @Test
    fun `no proven bands leaves detail ladder honest single 720`() {
        val ladder = LadderForScope(listOf(hlsOption()), "720p", emptyList())
        assertEquals(ladder, mergeExpandedQualityBands(ladder, emptyList()))
        assertEquals(ladder, mergeExpandedQualityBands(ladder, listOf("720p")))
    }

    @Test
    fun `recipe rungs remap to direct key never refused handle`() {
        val rungs = listOf(
            LadderRung(band = "720p", streamId = "1", backupHandles = listOf("1"), isHls = true),
            LadderRung(band = "480p", streamId = "other", backupHandles = listOf("1", "keep")),
        )
        val remapped = remapRungsToDirectKey(rungs, fromHandle = "1", directKey = "direct-x")
        assertEquals("direct-x", remapped[0].streamId)
        assertTrue(remapped[0].backupHandles.isEmpty())
        assertEquals("other", remapped[1].streamId)
        assertEquals(listOf("keep"), remapped[1].backupHandles)
    }

    @Test
    fun `expanded bands registry round trips by scope`() {
        val store = PlayerSessionStore()
        val key = PlayerSessionStore.expandedBandsKey("sample-1", 0, 0)
        store.stageExpandedBands(key!!, listOf("1080p", "720p", "480p"))
        assertEquals(listOf("1080p", "720p", "480p"), store.peekExpandedBands(key))
        assertTrue(store.peekExpandedBands("sample-1|1|1").isEmpty())
        // Single band is not expansion truth.
        store.stageExpandedBands("x|0|0", listOf("720p"))
        assertTrue(store.peekExpandedBands("x|0|0").isEmpty())
    }

    @Test
    fun `generation flip while latest reloads once never loops`() {
        assertTrue(homeStaleReloadShouldRun(true, 0, true, false))
        assertFalse(homeStaleReloadShouldRun(true, 1, true, false))
        assertFalse(homeStaleReloadShouldRun(false, 0, true, false))
        assertFalse(homeStaleReloadShouldRun(true, 0, false, false))
        assertFalse(homeStaleReloadShouldRun(true, 0, true, true))
    }

    @Test
    fun `home empty rail retries twice with backoff`() {
        assertTrue(homeRailShouldRetry(attempt = 0, hasItems = false))
        assertTrue(homeRailShouldRetry(attempt = 1, hasItems = false))
        assertFalse(homeRailShouldRetry(attempt = 2, hasItems = false))
        assertFalse(homeRailShouldRetry(attempt = 0, hasItems = true))
        assertTrue(homeRailRetryDelayMs(1) > homeRailRetryDelayMs(0))
    }
}
