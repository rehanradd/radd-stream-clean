package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.NetworkFacetEntry
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.ui.components.TileAudioBadges
import com.raddstream.app.ui.components.heroHeightDp
import com.raddstream.app.ui.components.heroStripMetaLine
import com.raddstream.app.ui.components.homePosterMetaLine
import com.raddstream.app.ui.components.posterMetaLine
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.dedupeFirstScreenRails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK4776 app batch pins: rating truth, badge truth, season label, dedupe, geometry. */
class Apk4776AppPatchTest {

    @Test
    fun ratingNeedsVotesAndLegacy59Guard() {
        // Placeholder: 5.9 with votes sent as none hides.
        assertNull(displayRatingOrNull("5.9", 0L, null))
        assertNull(displayRatingOrNull("5.9", null, 0L))
        assertNull(displayRatingOrNull("8.4", 0L, 0L))
        // Measured: votes > 0 paints, even a real 5.9.
        assertEquals("8.4", displayRatingOrNull("8.4", 756L, null))
        assertNull(displayRatingOrNull("5.9", null, 12L)) // under 100 votes hides
        assertEquals("5.9", displayRatingOrNull("5.9", null, 100L))
        // Legacy wire (no votes keys): 5.9 placeholder hides, others paint.
        assertNull(displayRatingOrNull("5.9", null, null))
        assertNull(displayRatingOrNull("59", null, null))
        assertNull(displayRatingOrNull("7.4", null, null)) // no votes hides
        assertNull(displayRatingOrNull("9.4", null, null)) // APK4809 unmeasured
        assertEquals("9.4", displayRatingOrNull("9.4", 9000L, null))
        assertNull(displayRatingOrNull("9.0", null, 1L)) // low-vote hide
        assertNull(displayRatingOrNull("9.0", null, 99L))
        assertEquals("9.0", displayRatingOrNull("9.0", null, 100L))
        assertNull(displayRatingOrNull(null, 10L, null))
        assertNull(displayRatingOrNull("abc", 10L, null))
        val post = Post(id = 1, title = "T", imdbRating = "5.9", ratingImdbVotes = 0L)
        assertNull(post.displayRatingOrNull)
    }

    @Test
    fun emptyLanguageBadgeHidesHindiShows() {
        val empty = Post(id = 1, title = "T", language = "", languages = emptyList())
        assertFalse(TileAudioBadges.hasLanguageTruth(empty))
        assertNull(TileAudioBadges.labelOrNull(empty))
        val unknown = Post(id = 2, title = "T", language = "Unknown")
        assertFalse(TileAudioBadges.hasLanguageTruth(unknown))
        val hindi = Post(id = 3, title = "T", language = "Hindi")
        assertTrue(TileAudioBadges.hasLanguageTruth(hindi))
        assertEquals("Hindi", TileAudioBadges.labelOrNull(hindi))
        val original = Post(id = 4, title = "T", originalLanguage = "Korean")
        // Original language alone is not proven audio: badge hides.
        assertFalse(TileAudioBadges.hasLanguageTruth(original))
        assertNull(TileAudioBadges.labelOrNull(original))
        val cardOnly = Post(id = 6, title = "T", cardLanguage = "Hindi", hindiDubbed = true)
        assertFalse(TileAudioBadges.hasLanguageTruth(cardOnly))
        // Hero strip: year only when language is empty, never Original.
        val hero = Post(id = 5, title = "T", year = 2025)
        assertEquals("2025", heroStripMetaLine(hero))
    }

    @Test
    fun seasonLabelOnCardsFamilyKeepsCount() {
        val season = Post(
            id = 1, title = "Naruto", contentType = "series",
            resultKind = "season", seasonNumber = 2, seasonLabel = "Season 2",
            openSeason = 2, seasonYear = 2003, episodeCount = 20,
        )
        assertTrue(posterMetaLine(season).startsWith("Season 2"))
        assertTrue(homePosterMetaLine(season).startsWith("Season 2"))
        val family = Post(
            id = 1, title = "Naruto", contentType = "series", year = 2002,
            seasonsCount = 5,
        )
        assertTrue(posterMetaLine(family).contains("5 Seasons"))
        val movie = Post(id = 2, title = "Film", contentType = "movie", year = 2024)
        assertFalse(posterMetaLine(movie).contains("Season"))
    }

    @Test
    fun dedupeHeroWinsTop10Exempt() {
        fun post(id: Int, title: String = "Title $id", year: Int = 2025) =
            Post(id = id, title = title, cleanTitle = title, year = year)
        val sections = listOf(
            HomeSection(key = "panel:hero", title = "Featured", type = null,
                items = listOf(post(1), post(2))),
            HomeSection(key = "new_releases", title = "New releases", type = null,
                items = listOf(post(2), post(3), post(99, "Title 1"))),
            HomeSection(key = "top10", title = "Top 10", type = null,
                items = listOf(post(1), post(2))),
            HomeSection(key = "trending", title = "Trending", type = null,
                items = listOf(post(3), post(4))),
            HomeSection(key = "movie", title = "Movies", type = "movie",
                items = listOf(post(1), post(5))),
        )
        val out = dedupeFirstScreenRails(sections)
        assertEquals(listOf(1, 2), out[0].items.map { it.id }) // hero wins
        assertEquals(listOf(3), out[1].items.map { it.id }) // id + title dup drop
        assertEquals(listOf(1, 2), out[2].items.map { it.id }) // top10 exempt
        assertEquals(listOf(4), out[3].items.map { it.id })
        assertEquals(listOf(1, 5), out[4].items.map { it.id }) // deeper rail untouched
    }

    @Test
    fun dedupeKeepsSeasonsAndLanguagesDistinct() {
        val s1 = Post(id = 1, title = "Show", resultKind = "season",
            seasonNumber = 1, openSeason = 1, seasonYear = 2020)
        val s2 = s1.copy(seasonNumber = 2, openSeason = 2, seasonYear = 2021)
        val hindi = Post(id = 2, title = "Film", year = 2024, cardLanguage = "Hindi")
        val tamil = hindi.copy(cardLanguage = "Tamil")
        val out = dedupeFirstScreenRails(listOf(
            HomeSection(key = "a", title = "A", type = null, items = listOf(s1, hindi)),
            HomeSection(key = "b", title = "B", type = null, items = listOf(s2, tamil, s1)),
        ))
        assertEquals(2, out[1].items.size)
    }

    @Test
    fun facetNetworkCaseDupesMergeSummed() {
        val chips = browseFacetChips(
            FacetsResponse(networks = listOf(
                NetworkFacetEntry(name = "Netflix", count = 100),
                NetworkFacetEntry(name = "netflix", count = 50),
                NetworkFacetEntry(name = "NETFLIX", count = 25),
            )),
        )
        assertEquals(1, chips.size)
        assertEquals("Netflix \u00b7 175", chips[0].label)
        assertEquals("netflix", chips[0].network)
        assertEquals(
            facetChipKey(FacetChip("A", "Action", null, null)),
            facetChipKey(FacetChip("B", "action", null, null)),
        )
    }

    @Test
    fun overlayGeometryPins() {
        assertEquals(98, homeV4PosterWidthDp(360)) // 98x147 card
        assertEquals(381f, heroHeightDp(360, 800), 0.01f) // hero anchor down
    }
}
