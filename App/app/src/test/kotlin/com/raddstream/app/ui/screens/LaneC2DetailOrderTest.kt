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
    fun responsivePillActionsAndVisiblePlayLabel() {
        val d = detail
        // Exact mockup full labels win (44079e61): the old fixed
        // 1.45/1.05 weights truncated Download to a cut label and
        // cut Resume, so pills now share one row only when every
        // full label fits at the live width + font scale.
        // Scope to PrimaryActions: .weight(1.05f) now belongs to
        // the one-row season dropdown (25 Dec), not a Play pill.
        val actions = d.substring(
            d.indexOf("private fun PrimaryActions("),
            d.indexOf("internal fun DetailQualitySelector("),
        )
        assertFalse(actions.contains(".weight(1.45f)"))
        assertFalse(actions.contains(".weight(1.05f)"))
        // One dropdown row on every Detail (25 Dec design lock):
        // Language|Quality|Season|Episode share the row equally.
        assertTrue(d.contains("DetailLanguageDropdown("))
        assertTrue(d.contains("DetailQualitySelector("))
        assertTrue(d.contains("SeasonDropdown("))
        assertTrue(d.contains("DetailEpisodeDropdown("))
        assertTrue(d.contains("modifier = Modifier.weight(1f)"))
        assertTrue(d.contains("detailPrimaryActionsLayout("))
        assertTrue(d.contains("detailActionMinWidthDp("))
        assertTrue(d.contains("BoxWithConstraints"))
        assertTrue(d.contains("detail-save-action"))
        assertTrue(d.contains(".heightIn(min = 44.dp)"))
        assertFalse(d.contains(".height(44.dp)"))
        assertTrue(d.contains(".shinyJadeBackground(RaddTokens.Shape.Pill, enabled = playEnabled)"))
        // One Play: hero centre disc (+ poster fullscreen door);
        // no painted Play label pill under it any more.
        assertFalse(d.contains("detail-hero-play-label"))
        assertTrue(d.contains("detail-inline-playpause"))
        assertTrue(d.contains("detail-inline-fullscreen"))
        assertTrue(d.contains("detail-poster-header-play-label"))
    }

    @Test
    fun detailOrderContract() {
        val d = detail
        val hero = d.indexOf("key = \"detail-hero\"")
        val actions = d.indexOf("key = \"detail-actions\"")
        val dropdowns = d.indexOf("key = \"detail-dropdowns\"")
        val episodes = d.indexOf("key = \"detail-episodes\"")
        val storyline = d.indexOf("key = detailStorylineItemKey")
        val starring = d.indexOf("key = \"detail-starring\"")
        val similar = d.indexOf("key = \"detail-similar\"")
        val footer = d.indexOf("key = \"detail-footer-actions\"")
        assertTrue(hero in 0 until actions)
        assertTrue(actions < dropdowns && dropdowns < episodes)
        assertTrue(episodes < storyline && storyline < starring)
        assertTrue(starring < similar && similar < footer)
        assertFalse(d.contains("key = \"detail-cast\""))
        assertFalse(d.contains("key = \"detail-details\""))
        assertFalse(d.contains("CastRow("))
        assertTrue(d.contains("private fun DetailMoreSheet("))
        assertTrue(d.contains("private fun DetailCastCard("))
        assertTrue(d.contains("detailStarringLine(people)"))
        assertTrue(d.contains("R.drawable.ic_player_audiotrack"))
        assertTrue(d.contains("R.drawable.ic_action_sliders"))
        assertTrue(d.contains("R.drawable.ic_player_quality"))
        assertTrue(d.contains("mockup gutter 12dp"))
        assertTrue(d.contains(".widthIn(min = 52.dp).heightIn(min = 44.dp)")) // episode box 52x44
        assertTrue(d.contains("brandSp(14)"))
        assertTrue(d.contains("val detailSelectedSeason = if (isSeries)"))
    }

    @Test
    fun languageChipsAudioOnlyNeverNone() {
        assertEquals(
            listOf("Korean"),
            detailLanguageChips(emptyList(), "Korean").map { it.label },
        )
        assertEquals(
            listOf("Original"),
            detailLanguageChips(emptyList(), null).map { it.label },
        )
        val dual = detailLanguageChips(
            emptyList(), originalLanguage = "Korean",
            fallbackAudioLanguages = listOf("Dual", "Hindi", "Korean"),
        )
        assertEquals(listOf("Hindi", "Korean"), dual.map { it.label })
    }
}
