package com.raddstream.app

import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.localPlaybackProtocolMime
import com.raddstream.app.ui.navigation.DetailBackAction
import com.raddstream.app.ui.navigation.TabRootFallback
import com.raddstream.app.ui.navigation.detailBackAction
import com.raddstream.app.ui.navigation.tabRootFallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Revyl device flaws, 29 Dec 2026. */
class RevylFlaws20261229Test {

    @Test
    fun `offline content uri classifies by row file name not manifest mime`() {
        // Extensionless MediaStore URI + .ts row + stale HLS mime:
        // progressive TS, never the HLS reader (stuck Loading).
        assertEquals(
            "progressive" to "video/mp2t",
            localPlaybackProtocolMime(
                "content://media/external/video/media/42",
                fileName = "Title.720p.ts",
                rowMimeType = "application/x-mpegURL",
            ),
        )
        assertEquals(
            "progressive" to "video/x-matroska",
            localPlaybackProtocolMime(
                "content://media/external/video/media/43",
                fileName = "Title.mkv",
                rowMimeType = "application/octet-stream",
            ),
        )
        // A real playlist address still proves HLS.
        assertEquals(
            "hls",
            localPlaybackProtocolMime("file:///x/master.m3u8").first,
        )
        // No name, manifest row mime alone proves nothing local.
        assertEquals(
            "unknown" to null,
            localPlaybackProtocolMime(
                "content://media/external/video/media/44",
                rowMimeType = "application/x-mpegURL",
            ),
        )
    }

    @Test
    fun `detail back pops to opener home only when deep linked`() {
        assertEquals(DetailBackAction.Pop, detailBackAction(true))
        assertEquals(DetailBackAction.Home, detailBackAction(false))
    }

    @Test
    fun `home tap never leaves stale profile`() {
        assertEquals(
            TabRootFallback.Done,
            tabRootFallback("home", "home", targetInStack = true),
        )
        assertEquals(
            TabRootFallback.PopToTarget,
            tabRootFallback("profile", "home", targetInStack = true),
        )
        assertEquals(
            TabRootFallback.PushFresh,
            tabRootFallback("profile", "home", targetInStack = false),
        )
    }

    @Test
    fun `estimate size labelled approx exact size not`() {
        val estimate = QualityOption(
            band = "720p", title = "720p", streamId = "h1",
            playUrl = null,
            sizeBytes = 665_000_000L, sizeTruth = "unknown_or_estimate",
            backupHandles = emptyList(), playsHere = true,
            resumable = true, copies = 1, isProviderPage = false,
        )
        assertTrue(estimate.sizeLine!!.startsWith("≈ 665 MB"))
        assertTrue(!estimate.detailLine.contains("≈ ≈"))
        val exact = estimate.copy(sizeTruth = "copy_exact")
        assertEquals("665 MB", exact.sizeLine)
    }

    @Test
    fun `duration converges to measured print not stale catalog`() {
        val catalog = 5_400_000L
        // Measured 5,100,000 (within 10%): real print wins.
        assertEquals(
            5_100_000L,
            PlayerAuditPolicy.resolveDurationMs(false, 5_100_000L, 0L, catalog),
        )
        // Partial-manifest shrink (50-90% of previous): kept.
        // At most half is a material correction to a different
        // print and lands instead (B3729 contract), so a far-
        // below value cannot double as the partial example.
        assertEquals(
            catalog,
            PlayerAuditPolicy.resolveDurationMs(false, 4_800_000L, 0L, catalog),
        )
    }
}
