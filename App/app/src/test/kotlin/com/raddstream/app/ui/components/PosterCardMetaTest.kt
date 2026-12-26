package com.raddstream.app.ui.components

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Visual overhaul (13 Dec 2026): the poster meta line under the
 * two-line title is year + first genre, small ("2024 \u00b7 Action").
 * No rating pill, no play overlay, no language line — rating and
 * language live on Detail and in the tile's spoken sentence. Match
 * percent still leads on the For-you rail.
 */
class PosterCardMetaTest {

    private fun post(
        title: String = "The Penguin",
        year: Int? = 2024,
        genres: String? = "Action, Drama",
        language: String? = "Hindi",
    ) = Post(
        id = 1,
        title = title,
        cleanTitle = title,
        year = year,
        contentType = "series",
        imdbRating = "8.6",
        language = language,
        genres = genres,
    )

    @Test
    fun `meta line carries year and first genre`() {
        assertEquals("2024 \u00b7 Series", posterMetaLine(post()))
    }

    @Test
    fun `meta line drops missing parts without dangling separators`() {
        assertEquals("2024 \u00b7 Series", posterMetaLine(post(genres = null)))
        assertEquals("Series", posterMetaLine(post(year = null)))
        assertEquals("Series", posterMetaLine(post(year = null, genres = null)))
    }

    @Test
    fun `match percent leads the meta line`() {
        assertEquals("97% Match \u00b7 2024 \u00b7 Series", posterMetaLine(post(), matchPercent = 97))
        assertEquals("97% Match \u00b7 Series", posterMetaLine(post(year = null, genres = null), matchPercent = 97))
    }

    @Test
    fun `language and rating never paint on the card`() {
        assertEquals("2024 \u00b7 Series", posterMetaLine(post(language = "Unknown")))
        assertEquals("2024 \u00b7 Series", posterMetaLine(post(language = null)))
    }

    @Test
    fun `word-safe trim never leaves a dangling separator`() {
        assertEquals("97% Match\u2026", trimMetaLineToWordBoundary("97% Match \u00b7 Hindi", 14))
        assertEquals("97%\u2026", trimMetaLineToWordBoundary("97% Match \u00b7 Hindi", 6))
        assertEquals("Hindi", trimMetaLineToWordBoundary("Hindi", 3))
    }

    @Test
    fun `saved meta shows quality genre seasons real data`() {
        val saved = post(genres = "[\"Action\", \"Drama\"]").copy(
            qualityMax = "1080p", qualityMaxTruth = "proven",
            ratingImdbVotes = 5000, seasonsCount = 2,
        )
        assertEquals("★ 8.6 · 1080p · Hindi · 2024 · Action · 2 Seasons", savedPosterMetaLine(saved))
    }

    @Test
    fun `progress label keeps left at default font scale`() {
        assertEquals("S2:E5 \u00b7 23 min left", progressLabelForFontScale("S2:E5 \u00b7 23 min left", 1.0f))
    }

    @Test
    fun `progress label drops left at large font scale`() {
        assertEquals("S2:E5 \u00b7 23 min", progressLabelForFontScale("S2:E5 \u00b7 23 min left", 1.3f))
        assertEquals("23 min", progressLabelForFontScale("23 min left", 1.15f))
    }
}
