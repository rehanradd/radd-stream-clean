package com.raddstream.app.ui.screens

import com.google.gson.Gson
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.SeasonOption
import com.raddstream.app.network.models.SuggestPerson
import com.raddstream.app.network.models.SuggestResponse
import com.raddstream.app.network.models.cleanSuggestPeople
import com.raddstream.app.network.models.expandSearchSeasonCards
import com.raddstream.app.network.models.seasonCardLabel
import com.raddstream.app.network.models.seasonCardMeta
import com.raddstream.app.viewmodel.SEARCH_LOAD_TIMEOUT_MS
import com.raddstream.app.viewmodel.SearchUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane5 (Limrun APK4684 Search flaws): seasons all painted the
 * family year, cast/person cards never appeared, and a person
 * search sat on the skeleton ~25 s.
 */
class SearchLane5Test {

    private fun strangerSeason(n: Int, year: Int) = Post(
        id = 4136,
        title = "Stranger Things",
        contentType = "series",
        year = year,
        releaseDate = "2016-07-15",
        resultKind = "season",
        seasonNumber = n,
        seasonLabel = "Season $n",
        openSeason = n,
        episodeCount = 8,
        seasonOptions = listOf(
            SeasonOption(seasonNumber = 1, year = 2016, airDate = "2016-07-15"),
            SeasonOption(seasonNumber = 2, year = 2017, airDate = "2017-10-27"),
            SeasonOption(seasonNumber = 3, year = 2019, airDate = "2019-07-04"),
            SeasonOption(seasonNumber = 4, year = 2022, airDate = "2022-05-27"),
            SeasonOption(seasonNumber = 5, year = 2025, airDate = "2025-11-26"),
        ),
    )

    @Test
    fun eachSeasonPaintsOwnYearAndLabel() {
        val cards = expandSearchSeasonCards(
            listOf(
                strangerSeason(1, 2016), strangerSeason(2, 2017),
                strangerSeason(3, 2019), strangerSeason(4, 2022),
                strangerSeason(5, 2025),
            ),
        )
        assertEquals(
            listOf("2016", "2017", "2019", "2022", "2025"),
            cards.map { it.yearLabel },
        )
        assertEquals(
            listOf("Season 1", "Season 2", "Season 3", "Season 4", "Season 5"),
            cards.map { it.seasonCardLabel },
        )
        assertTrue(cards[1].seasonCardMeta.startsWith("2017"))
        assertEquals("2017-10-27", cards[1].releaseDate)
        assertEquals("2025-11-26", cards[4].releaseDate)
    }

    @Test
    fun seasonYearLabelRefusesDisagreeingFamilyDate() {
        assertEquals("2019", strangerSeason(3, 2019).yearLabel)
        val oldServer = strangerSeason(2, 2016).copy(seasonYear = 2017)
        assertEquals("2017", oldServer.yearLabel)
        val movie = Post(id = 1, title = "X", year = 2026, releaseDate = "2024-05-01")
        assertEquals("2024", movie.yearLabel)
    }

    @Test
    fun familyExpansionGivesLaterSeasonNoFamilyDate() {
        val family = Post(
            id = 4136, title = "Stranger Things", contentType = "series",
            year = 2016, releaseDate = "2016-07-15", resultKind = "title",
            seasonsCount = 2,
            seasonOptions = listOf(
                SeasonOption(seasonNumber = 1, year = 2016),
                SeasonOption(seasonNumber = 2, year = null),
            ),
        )
        val cards = expandSearchSeasonCards(listOf(family))
        assertEquals("2016", cards[0].yearLabel)
        assertNull(cards[1].yearLabel)
        assertNull(cards[1].releaseDate)
    }

    @Test
    fun suggestPeopleDecodeCleanAndCap() {
        val json = """
            {"ok":true,"suggestions":[{"id":5944,"title":"Get Millie Black"}],
             "people":[
               {"id":6543,"person_id":6543,"name":"Millie Bobby Brown",
                "photo_url":"https://img.example/mbb.jpg","type":"person"},
               {"id":6543,"person_id":6543,"name":"Millie Bobby Brown"},
               {"id":1,"name":"  "},
               {"id":1369,"person_id":1369,"name":"Millie Wood","photo_url":null}]}
        """.trimIndent()
        val resp = Gson().fromJson(json, SuggestResponse::class.java)
        val people = cleanSuggestPeople(resp.people)
        assertEquals(listOf("Millie Bobby Brown", "Millie Wood"), people.map { it.name })
        assertEquals("https://img.example/mbb.jpg", people[0].photoUrl)
        assertTrue(cleanSuggestPeople(null).isEmpty())
    }

    @Test
    fun visiblePeopleOnlyForQueryOnScreenNeverKids() {
        val person = SuggestPerson(id = 6543, personId = 6543, name = "Millie Bobby Brown")
        val state = SearchUiState(
            query = "Millie", peopleResults = listOf(person), peopleQuery = "Millie",
        )
        assertEquals(1, state.visiblePeople.size)
        assertTrue(state.copy(query = "Stranger").visiblePeople.isEmpty())
        assertTrue(state.copy(kidsMode = true).visiblePeople.isEmpty())
        assertTrue(state.kidsCleared().peopleResults.isEmpty())
    }

    @Test
    fun skeletonBoundIs2p5sFarUnder25sHang() {
        assertEquals(2_500L, SEARCH_SKELETON_TIMEOUT_MS)
        assertEquals(5_000L, SEARCH_LOAD_TIMEOUT_MS)
        assertFalse(searchSkeletonTimedOut(2_499L))
        assertTrue(searchSkeletonTimedOut(2_500L))
        assertTrue(searchSkeletonTimedOut(25_000L))
    }

    @Test
    fun sourcePinsPeopleRowSlowStateAndSuggestBound() {
        val screen = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        assertTrue(screen.contains("SearchPeopleRowTag"))
        assertTrue(screen.contains("state.visiblePeople"))
        assertTrue(!screen.contains("Still searching"))
        assertTrue(screen.contains("onPersonClick"))
        val repo = File(
            "src/main/kotlin/com/raddstream/app/repository/CatalogRepository.kt",
        ).readText()
        assertTrue(repo.contains("suggestWithPeople"))
        assertTrue(repo.contains("withTimeoutOrNull(SuggestBounds.TIMEOUT_MS)"))
        val vm = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/SearchViewModel.kt",
        ).readText()
        assertTrue(vm.contains("peopleResults = result?.people"))
    }
}
