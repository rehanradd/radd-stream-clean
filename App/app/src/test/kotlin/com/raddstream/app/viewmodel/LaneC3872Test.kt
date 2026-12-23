package com.raddstream.app.viewmodel

import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.TrackUiOption
import com.raddstream.app.ui.screens.audioStatusLabel
import com.raddstream.app.ui.screens.checkedAudioId
import com.raddstream.app.ui.screens.detailYearOrDateLabel
import com.raddstream.app.ui.screens.titleYearLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3872 Lane C: search/detail/audio root-cause regressions. */
class LaneC3872Test {

    private fun option(band: String, host: String? = null, size: Long? = null) = QualityOption(
        band = band, title = band, streamId = "h-$band", playUrl = null,
        sizeBytes = size, backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1, isProviderPage = false, hostLabel = host,
    )

    @Test
    fun sheetRowsOrderByRealHeightAndAutoNamesItsBand() {
        // 1440p/540p/360p used to sort last through the fixed band list.
        val ladder = LadderForScope(
            options = listOf(
                option("360p"), option("720p", "vidout", 700_000_000L),
                option("1440p"), option("540p"), option("1080p"),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val rows = sheetRowsFor(ladder, QualitySheetMode.BROWSE, true, "2160p")
        assertEquals("Auto · up to 720p", rows.first().title)
        assertEquals(
            listOf("1440p", "1080p", "720p", "540p", "360p"),
            rows.filter { !it.isAuto }.map { it.band },
        )
        assertTrue(rows.first { it.band == "720p" }.detailLine.contains("700 MB"))
    }

    @Test
    fun verifiedTwinHostAndSizeNotBorrowed() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(quality = "720p", streamId = "v1"),
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "v2", host = "vidout",
                    sizeEstimateBytes = 700_000_000L, protocol = "progressive",
                ),
            ),
        )
        assertEquals(1, options.size)
        // Twin truth: primary host unknown stays unknown.
        assertNull(options.single().hostName)
        assertNull(options.single().sizeBytes)
    }

    @Test
    fun titleYearBeatsScrapeCurrentYearOnly() {
        assertEquals("2016", titleYearLabel("Signal (2016) Korean Series", 2026))
        assertEquals(
            "2016",
            detailYearOrDateLabel("Signal (2016) Korean Series", 2026, "2026-01-01", "2026", 2026),
        )
        // A real current-year release keeps its date.
        assertEquals(
            "20 Nov 2026",
            detailYearOrDateLabel("New Film (2026)", 2026, "2026-11-20", "2026", 2026),
        )
        // No title year: existing guarded label stands.
        assertEquals(
            "2026",
            detailYearOrDateLabel("New Film", 2026, null, "2026", 2026),
        )
        assertNull(titleYearLabel("Film (2099)", 2026))
    }

    @Test
    fun audioLabelAndCheckmarkReadActualMedia3Track() {
        val group = TrackGroup(Format.Builder().build())
        val tracks = listOf(
            TrackUiOption("g0-t0", group, 0, "audio_0", "ko", true, selected = true),
            TrackUiOption("g0-t1", group, 1, "audio_1", "hi", true, selected = false),
        )
        // Intent says Hindi; Media3 actually plays Korean.
        val state = PlayerUiState(
            tracksKnown = true,
            audioTracks = tracks,
            selectedAudioId = "g0-t1",
        )
        assertEquals("Korean", audioStatusLabel(state))
        assertEquals("g0-t0", checkedAudioId(state))
        // Unknown inventory: intent is all there is.
        val unknown = state.copy(tracksKnown = false)
        assertEquals("Hindi", audioStatusLabel(unknown))
        assertEquals("g0-t1", checkedAudioId(unknown))
    }
}
