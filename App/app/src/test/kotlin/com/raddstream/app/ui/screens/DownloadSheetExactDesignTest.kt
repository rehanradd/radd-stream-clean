package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.EpisodeGroup
import org.junit.Assert.assertEquals
import org.junit.Test

/** Exact download-sheet design words (owner screenshots 2 Jan 2027). */
class DownloadSheetExactDesignTest {

    private fun episode(number: Int, audio: List<String>) = EpisodeGroup(
        season = 1,
        numberWithinSeason = number,
        absoluteNumber = number,
        title = null,
        prints = emptyList(),
        guideAudioLanguages = audio,
    )

    @Test
    fun seasonAudioChipsHindiThenOriginal() {
        val chips = seasonDownloadAudioChips(
            listOf(episode(1, listOf("hindi")), episode(2, listOf("hindi"))),
            originalLanguage = "ko",
        )
        assertEquals(listOf("Hindi", "Original"), chips.map { it.label })
        assertEquals(listOf("hindi", ""), chips.map { it.audio })
    }

    @Test
    fun seasonAudioChipsUnknownIsOriginalOnly() {
        val chips = seasonDownloadAudioChips(
            listOf(episode(1, emptyList())),
            originalLanguage = null,
        )
        assertEquals(listOf("Original"), chips.map { it.label })
    }

    @Test
    fun seasonCtaEstimatesPartialSizes() {
        // Screenshot: one known 410 MB episode, 8 selected.
        val sizes = listOf(410_000_000L) + List(7) { null }
        assertEquals(
            "Download 8 episodes · ≈ 3.3 GB",
            seasonSelectButtonText(8, sizes),
        )
    }

    @Test
    fun episodeSizeUnknownIsDash() {
        assertEquals("—", seasonEpisodeSizeText(null))
        assertEquals("≈ 410 MB", seasonEpisodeSizeText(410_000_000L))
    }

    @Test
    fun movieFooterIsDownloadPlusSize() {
        assertEquals(
            "Download · 1.4 GB",
            movieDownloadFooterText("Original", "720p", 1_400_000_000L),
        )
    }
}
