package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.SuggestItem
import com.raddstream.app.network.models.SuggestPerson
import com.raddstream.app.network.models.expandSearchSeasonCards
import com.raddstream.app.network.models.seasonCardMeta
import com.raddstream.app.viewmodel.SearchUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LaneB 25 Dec 2026, APK4684 Search flaws left after f913/fcc6:
 * every season painted the family year, season suggestion chips
 * collapsed as duplicates, FilterRail swipe raced chip scroll.
 * Home visual edits held for approved mockup — none here.
 */
class SearchLaneB20261225Test {

    private fun season(number: Int, year: Int? = null, seasonYear: Int? = null) = Post(
        id = 7,
        title = "Stranger Things",
        contentType = "series",
        year = year,
        releaseDate = "2016-07-15",
        resultKind = "season",
        seasonNumber = number,
        openSeason = number,
        seasonYear = seasonYear,
        episodeCount = 8,
    )

    @Test fun laterSeasonNeverPaintsFamilyYear() {
        assertNull(season(2).yearLabel)
        assertNull(season(5).yearLabel)
        assertEquals("8 Episodes", season(2).seasonCardMeta)
    }

    @Test fun firstSeasonAndOwnYearStillPaint() {
        assertEquals("2016", season(1).yearLabel)
        assertEquals("2019", season(3, seasonYear = 2019).yearLabel)
        assertEquals("2019 · 8 Episodes", season(3, seasonYear = 2019).seasonCardMeta)
    }

    @Test fun expandedLaterSeasonWithoutOptionYearHasNoYear() {
        val family = Post(
            id = 7, title = "Stranger Things", contentType = "series",
            year = 2016, releaseDate = "2016-07-15", seasons = "5",
        )
        val cards = expandSearchSeasonCards(listOf(family))
        assertEquals(5, cards.size)
        assertEquals("2016", cards[0].yearLabel)
        assertTrue(cards.drop(1).all { it.yearLabel == null })
    }

    @Test fun seasonSuggestionChipsAreNotDuplicates() {
        val state = SearchUiState(
            query = "one piece",
            suggestions = listOf(
                SuggestItem(id = 9, title = "One Piece", resultKind = "season", seasonNumber = 1, openSeason = 1),
                SuggestItem(id = 9, title = "One Piece", resultKind = "season", seasonNumber = 2, openSeason = 2),
                SuggestItem(id = 9, title = "One Piece", resultKind = "season", seasonNumber = 2, openSeason = 2),
            ),
        )
        assertEquals(
            listOf("One Piece Season 1", "One Piece Season 2"),
            state.visibleSuggestions.map { it.searchQuery },
        )
    }

    @Test fun personCardsSurviveQueryCaseChange() {
        val state = SearchUiState(
            query = "shah rukh",
            peopleQuery = "Shah Rukh",
            peopleResults = listOf(SuggestPerson(id = 1, name = "Shah Rukh Khan")),
        )
        assertEquals(1, state.visiblePeople.size)
    }

    @Test fun filterRailHasNoSwipeDetectorRacingChipScroll() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val src = File(
            dir,
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        assertFalse(src.contains("detectHorizontalDragGestures"))
        assertTrue(src.contains("compact = true"))
        assertTrue(src.contains("brandSp(14)"))
    }
}
