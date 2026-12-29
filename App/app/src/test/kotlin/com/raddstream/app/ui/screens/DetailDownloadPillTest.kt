package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.viewmodel.DetailDownloadProgress
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Minimal download pill (29 Dec 2026): Detail carries ONE pill in a
 * locked seat — download icon + % (never a circle/ring),
 * pause/resume at the right seat, soft fill.
 * The duplicate progress card under the actions is gone; bytes /
 * speed / ETA detail lives on the Downloads page only.
 */
class DetailDownloadPillTest {

    private fun progress(
        state: DeviceDownloadState = DeviceDownloadState.DOWNLOADING,
        percent: Int? = 90,
        pauseKind: String? = null,
    ) = DetailDownloadProgress(
        id = "d1",
        handle = "tok720",
        label = "720p HD",
        state = state,
        progress = percent?.let { it / 100f },
        percent = percent,
        bytesDownloaded = 900_000_000L,
        bytesTotal = 1_000_000_000L,
        failureReason = null,
        stalled = false,
        pauseKind = pauseKind,
    )

    @Test
    fun `pill text spells each state minimally`() {
        assertEquals("Preparing…", detailDownloadPillText(progress(DeviceDownloadState.QUEUED, null)))
        assertEquals(
            "Preparing…",
            detailDownloadPillText(
                progress(DeviceDownloadState.PAUSED, null, DeviceDownloadPauseKind.PREPARING),
            ),
        )
        assertEquals("90%", detailDownloadPillText(progress()))
        assertEquals("Downloading", detailDownloadPillText(progress(percent = null)))
        assertEquals("Paused · 90%", detailDownloadPillText(progress(DeviceDownloadState.PAUSED)))
        assertEquals("Paused", detailDownloadPillText(progress(DeviceDownloadState.PAUSED, null)))
        assertEquals("Retry", detailDownloadPillText(progress(DeviceDownloadState.FAILED)))
        assertEquals("Retry", detailDownloadPillText(progress(DeviceDownloadState.PARTIAL)))
        assertEquals("Downloaded", detailDownloadPillText(progress(DeviceDownloadState.READY, 100)))
    }

    @Test
    fun `trailing seat is pause resume retry or play offline`() {
        assertEquals(
            DetailDownloadPillTrailing.PAUSE,
            detailDownloadPillTrailing(progress(), morphVisible = true),
        )
        assertEquals(
            DetailDownloadPillTrailing.PAUSE,
            detailDownloadPillTrailing(progress(DeviceDownloadState.QUEUED, null), true),
        )
        assertEquals(
            DetailDownloadPillTrailing.RESUME,
            detailDownloadPillTrailing(progress(DeviceDownloadState.PAUSED), true),
        )
        assertEquals(
            DetailDownloadPillTrailing.NONE,
            detailDownloadPillTrailing(
                progress(DeviceDownloadState.PAUSED, null, DeviceDownloadPauseKind.PREPARING),
                true,
            ),
        )
        assertEquals(
            DetailDownloadPillTrailing.RETRY,
            detailDownloadPillTrailing(progress(DeviceDownloadState.FAILED), true),
        )
        // Downloaded: play seat — tap plays the saved file offline.
        assertEquals(
            DetailDownloadPillTrailing.PLAY,
            detailDownloadPillTrailing(progress(DeviceDownloadState.READY, 100), true),
        )
        assertEquals(DetailDownloadPillTrailing.NONE, detailDownloadPillTrailing(null, true))
        assertEquals(
            DetailDownloadPillTrailing.NONE,
            detailDownloadPillTrailing(progress(), morphVisible = false),
        )
    }

    @Test
    fun `soft fill follows real share and never guesses`() {
        assertEquals(0.9f, detailDownloadPillFill(progress(), true), 0.001f)
        assertEquals(0.9f, detailDownloadPillFill(progress(DeviceDownloadState.PAUSED), true), 0.001f)
        assertEquals(1f, detailDownloadPillFill(progress(DeviceDownloadState.READY, 100), true), 0.001f)
        assertEquals(0f, detailDownloadPillFill(progress(percent = null), true), 0.001f)
        assertEquals(0f, detailDownloadPillFill(null, true), 0.001f)
        assertEquals(0f, detailDownloadPillFill(progress(), morphVisible = false), 0.001f)
    }

    @Test
    fun `duplicate progress card is gone and pill seat is locked`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).takeIf { it.exists() }?.readText()
            ?: File(
                "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
            ).readText()
        assertFalse(source.contains("DetailDownloadProgressRow"))
        assertFalse(source.contains("detail-download-progress"))
        assertFalse(source.contains("LinearWavyProgressIndicator"))
        // Locked 44dp seat (minimum: large font grows, never
        // clips), soft fill, reserved trailing seat.
        assertTrue(source.contains(".heightIn(min = 44.dp) // token-exempt: locked pill seat"))
        assertFalse(source.contains(".height(44.dp)"))
        assertTrue(source.contains("pillFillColor.copy(alpha = 0.20f)"))
        assertTrue(source.contains("locked trailing seat"))
        assertTrue(source.contains("locked leading seat"))
    }

    @Test
    fun `pill leading seat is download icon never a circle`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).takeIf { it.exists() }?.readText()
            ?: File(
                "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
            ).readText()
        val pill = source.substringAfter("val downloadButton")
            .substringBefore("val saveButton")
        assertFalse(pill.contains("CircularProgressIndicator"))
        assertTrue(pill.contains("ic_action_download_filled"))
        // Preparing / unknown total: icon pulse, no ring.
        assertTrue(source.contains("pillIconPulse"))
        assertTrue(pill.contains("pillIconPulse"))
    }
}
