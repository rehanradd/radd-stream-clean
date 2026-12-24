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
 * Lane C2 Detail/season/Play contract (25 Dec 2026, owner: old
 * design better, restore it). Source order pins + pure helpers;
 * device proof is Limrun, owed. Playback NOT TESTED here.
 */
class LaneC2DetailOrderTest {
    private val detail: String
        get() = File("src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt").readText()

    private fun progress(state: DeviceDownloadState, pauseKind: String? = null) =
        DetailDownloadProgress(
            id = "1", handle = "h", label = "720p", state = state,
            progress = null, percent = null, bytesDownloaded = 0L,
            bytesTotal = 0L, failureReason = null, stalled = false,
            pauseKind = pauseKind,
        )

    @Test
    fun downloadPreparingOnlyAfterTap() {
        val preparing = progress(
            DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING,
        )
        // Silent verify / stale row on open: idle Download, no morph.
        assertFalse(detailDownloadMorphVisible(preparing, tappedThisSession = false))
        assertFalse(detailDownloadMorphVisible(null, tappedThisSession = false))
        // After tap the preparing morph is honest.
        assertTrue(detailDownloadMorphVisible(preparing, tappedThisSession = true))
        // Real downloads morph regardless.
        assertTrue(detailDownloadMorphVisible(
            progress(DeviceDownloadState.DOWNLOADING), tappedThisSession = false,
        ))
        assertTrue(detailDownloadMorphVisible(
            progress(DeviceDownloadState.PAUSED), tappedThisSession = false,
        ))
        // No Preparing-label pill branch remains in the screen.
        assertFalse(detail.contains("DOWNLOAD_PREPARING_LABEL"))
    }

    @Test
    fun oldDominantPillActionsAndVisiblePlayLabel() {
        val d = detail
        assertTrue(d.contains(".weight(1.75f)"))
        assertTrue(d.contains(".weight(1.25f)"))
        assertTrue(d.contains(".shinyJadeBackground(RaddTokens.Shape.Pill, enabled = playEnabled)"))
        assertTrue(d.contains("detail-hero-play-label"))
        assertTrue(d.contains("detail-poster-header-play-label"))
    }

    @Test
    fun detailOrderContract() {
        val d = detail
        val hero = d.indexOf("key = \"detail-hero\"")
        val actions = d.indexOf("key = \"detail-actions\"")
        val languages = d.indexOf("key = \"detail-languages\"")
        val season = d.indexOf("key = \"detail-seasons-header\"")
        val quality = d.indexOf("key = \"detail-quality\"")
        val rows = d.indexOf("EpisodeListRow(")
        val next = d.indexOf("key = \"detail-next-season\"")
        val storyline = d.indexOf("key = detailStorylineItemKey")
        val cast = d.indexOf("key = \"detail-cast\"")
        val footer = d.indexOf("key = \"detail-footer-actions\"")
        val details = d.indexOf("key = \"detail-details\"")
        assertTrue(hero in 0 until actions)
        assertTrue(actions < languages && languages < season)
        assertTrue(season < quality && quality < rows)
        assertTrue(rows < next && next < storyline)
        assertTrue(storyline < cast && cast < footer && footer < details)
        // Duplicates gone: no episode chips item, Details repeats
        // no Languages line.
        assertFalse(d.contains("detail-episode-chips-"))
        assertTrue(d.contains("audioLine = null,"))
        // Movie: no season/episode boxes (selected season null).
        assertTrue(d.contains("val detailSelectedSeason = if (isSeries)"))
    }

    @Test
    fun languageChipsHonestKnownOnly() {
        assertEquals(
            listOf("Original"),
            detailLanguageChips(emptyList(), "Korean").map { it.label },
        )
        assertTrue(detailLanguageChips(emptyList(), null).isEmpty())
        val dual = detailLanguageChips(
            emptyList(), originalLanguage = "Korean",
            fallbackAudioLanguages = listOf("Dual", "Hindi", "Korean"),
            englishSubtitled = true,
        )
        assertEquals(listOf("Hindi", "Eng Sub", "Original"), dual.map { it.label })
    }
}
