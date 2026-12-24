package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.QualityOption
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane4 Detail leftovers (24 Dec 2026): Eng Sub / Original selected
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
        subtitle: String?,
        tapped: String? = null,
    ): List<String> = chips.filter {
        detailLanguageChipSelected(it, chips, audio, subtitle, tapped)
    }.map { it.label }

    @Test
    fun engSubAndOriginalPaintExactlyOne() {
        // Korean original + Hindi dub + proven English subtitles.
        val chips = detailLanguageChips(
            listOf(option(listOf("Korean", "Hindi"), listOf("English"))),
            originalLanguage = "Korean",
        )
        assertEquals(listOf("Hindi", "Eng Sub", "Original"), chips.map { it.label })
        // On open the subtitle pick decides: English -> Eng Sub only.
        assertEquals(listOf("Eng Sub"), selectedLabels(chips, "korean", "English"))
        // Any other subtitle pick -> Original only, never both/neither.
        assertEquals(listOf("Original"), selectedLabels(chips, "korean", "Off"))
        assertEquals(listOf("Original"), selectedLabels(chips, "korean", null))
        // A tap wins over the open-state inference, both ways.
        assertEquals(listOf("Original"), selectedLabels(chips, "korean", "English", tapped = "Original"))
        assertEquals(listOf("Eng Sub"), selectedLabels(chips, "korean", "Off", tapped = "Eng Sub"))
        // Plain dub paints alone; unknown audio paints nothing.
        assertEquals(listOf("Hindi"), selectedLabels(chips, "hindi", "English"))
        assertEquals(emptyList<String>(), selectedLabels(chips, "tamil", "English"))
        assertEquals(emptyList<String>(), selectedLabels(chips, null, "English"))
    }

    @Test
    fun hindiOriginalHasNoPlainDuplicateChip() {
        // Head-language original: plain Hindi + Eng Sub + Original was
        // three chips for one audio. Original is that same audio.
        val chips = detailLanguageChips(
            listOf(option(listOf("Hindi"), listOf("English"))),
            originalLanguage = "Hindi",
        )
        assertEquals(listOf("Eng Sub", "Original"), chips.map { it.label })
        assertEquals(listOf("Eng Sub"), selectedLabels(chips, "hindi", "English"))
        assertEquals(listOf("Original"), selectedLabels(chips, "hindi", "Off"))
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
