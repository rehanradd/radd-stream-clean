package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.QualityOption
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detail language rule (25 Dec 2026): audio-only dropdown selected
 * paint, Season before Quality before episode boxes, and the panel
 * poster-header Play disc matching the main poster. Pure + source
 * order pins; playback itself is NOT TESTED here.
 */
class DetailLane4LeftoversTest {

    private fun option(audio: List<String>, subtitles: List<String>) = QualityOption(
        band = "720p",
        title = "720p",
        streamId = "h-720",
        playUrl = "http://example.invalid/play",
        sizeBytes = null,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        audioTracks = audio.map { WireTrack(language = it) },
        subtitleTracks = subtitles.map { WireTrack(language = it) },
        isProviderPage = false,
    )

    private fun selectedLabels(
        chips: List<DetailLanguageChip>,
        audio: String?,
    ): List<String> = chips.filter {
        detailLanguageChipSelected(it, chips, audio)
    }.map { it.label }

    @Test
    fun audioOnlyChipsPaintExactlyOneSelected() {
        // Korean original + Hindi dub + proven English subtitles:
        // dropdown is audio only, original by name, no Eng Sub.
        val chips = detailLanguageChips(
            listOf(option(listOf("Korean", "Hindi"), listOf("English"))),
            originalLanguage = "Korean",
        )
        assertEquals(listOf("Hindi", "Korean"), chips.map { it.label })
        assertEquals(listOf("Korean"), selectedLabels(chips, "korean"))
        assertEquals(listOf("Hindi"), selectedLabels(chips, "hindi"))
        // No pick / unknown pick: first option (dub) paints, so the
        // pill label and the sheet tick always agree, never None.
        assertEquals(listOf("Hindi"), selectedLabels(chips, null))
        assertEquals(listOf("Hindi"), selectedLabels(chips, "tamil"))
        assertEquals("Korean", detailLanguageDropdownLabel(chips, "korean"))
        assertEquals("Hindi", detailLanguageDropdownLabel(chips, null))
    }

    @Test
    fun hindiOriginalIsOneHindiOption() {
        val chips = detailLanguageChips(
            listOf(option(listOf("Hindi"), listOf("English"))),
            originalLanguage = "Hindi",
        )
        assertEquals(listOf("Hindi"), chips.map { it.label })
        assertEquals(listOf("Hindi"), selectedLabels(chips, "hindi"))
    }

    @Test
    fun unknownMetadataIsOriginalNeverNone() {
        val chips = detailLanguageChips(emptyList(), null)
        assertEquals(listOf("Original"), chips.map { it.label })
        assertEquals(listOf("Original"), selectedLabels(chips, null))
        assertEquals("Original", detailLanguageDropdownLabel(chips, null))
        // Any original metadata language names the audio.
        for (lang in listOf("Chinese", "Japanese", "Thai", "English", "Russian", "Italian", "German")) {
            assertEquals(
                listOf(lang),
                detailLanguageChips(emptyList(), lang).map { it.label },
            )
        }
    }

    @Test
    fun dropdownRowBeforeEpisodeBoxes() {
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        val dropdowns = detail.indexOf("key = \"detail-dropdowns\"")
        val episodes = detail.indexOf("key = \"detail-episodes\"")
        val storyline = detail.indexOf("key = detailStorylineItemKey")
        assertTrue(dropdowns in 0 until episodes)
        assertTrue(episodes < storyline)
        // One row: Language, then Quality, then Season in source order.
        val language = detail.indexOf("DetailLanguageDropdown(", dropdowns)
        val quality = detail.indexOf("DetailQualitySelector(", dropdowns)
        val season = detail.indexOf("SeasonDropdown(", dropdowns)
        assertTrue(language in dropdowns until quality)
        assertTrue(quality < season && season < episodes)
        // Panel poster-header Play is the same 72dp disc, tagged.
        assertTrue(detail.contains("detail-poster-header-play"))
        val posterHeader = detail.substring(
            detail.indexOf("private fun PosterHeader("),
            detail.indexOf("private fun DetailTopBarTarget("),
        )
        assertTrue(posterHeader.contains("Modifier.size(72.dp)"))
        assertTrue(!posterHeader.contains("Modifier.size(48.dp)"))
    }
}
