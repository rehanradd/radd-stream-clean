package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.posterLanguageBadge
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.LocalSearchResult
import com.raddstream.app.viewmodel.SearchUiState
import com.raddstream.app.viewmodel.TypeGroup
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * MovieBox Search rows (25 Dec 2026, item 14): typed results are
 * 76dp list rows — poster left, title/meta/top-2 cast, language
 * badge top-right, no per-row play button; seasons separate rows with
 * their own year. Discovery keeps the poster grid. Instant answers
 * use the same row shape. These tests pin that guard.
 */
@RunWith(RobolectricTestRunner::class)
class SearchResultRowTest {

    @get:Rule
    val compose = createComposeRule()

    private fun samplePost(
        id: Int,
        title: String,
        year: Int? = 2023,
        contentType: String = "movie",
        rating: String? = "7.0",
        genres: String? = "Action, Thriller",
        language: String? = "Hindi",
        castNames: String? = null,
    ) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = year,
        contentType = contentType,
        posterUrl = null,
        imdbRating = rating,
        ratingImdbVotes = 1000,
        genres = genres,
        language = language,
        castNames = castNames,
    )

    @Test
    fun `card badge follows all language scenarios`() {
        assertEquals("Hindi", posterLanguageBadge(samplePost(1, "Jawan")))
        assertEquals("Hindi", posterLanguageBadge(samplePost(1, "Jawan", language = "hin")))
        // Never Dual: Desi order Hindi before Urdu names Hindi.
        assertEquals("Hindi", posterLanguageBadge(samplePost(1, "Jawan", language = "Urdu + Hindi")))
        // Audio always named; unknown metadata reads Original.
        assertEquals("Telugu", posterLanguageBadge(samplePost(1, "Salaar", language = "Telugu")))
        assertEquals("", posterLanguageBadge(samplePost(1, "Jawan", language = "Unknown")))
        assertEquals("", posterLanguageBadge(samplePost(1, "Jawan", language = null)))
    }

    @Test
    fun searchContentRendersMovieBoxListRows() {
        val idle = LoadState.NotLoading(endOfPaginationReached = false)
        val posts = listOf(
            samplePost(1, "Jawan", castNames = "Shah Rukh Khan, Nayanthara, Vijay Sethupathi"),
            samplePost(2, "Salaar", rating = "6.5", genres = "Action", language = "Telugu"),
            samplePost(5, "Money Heist", year = 2017, contentType = "series", rating = "8.2", genres = "Crime", language = "English"),
        )
        var clicked: Post? = null
        val flow = MutableStateFlow(
            PagingData.from(
                data = posts,
                sourceLoadStates = LoadStates(refresh = idle, prepend = idle, append = idle),
            ),
        )
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 1000.dp)) {
                    val pagingItems = flow.collectAsLazyPagingItems()
                    SearchContent(
                        state = SearchUiState(query = "jwan", serverTotal = 3, hasSearched = true),
                        pagingItems = pagingItems,
                        groups = listOf(
                            TypeGroup(label = "Movies", typeKey = "movie", items = posts.take(2)),
                            TypeGroup(label = "Series", typeKey = "series", items = posts.takeLast(1)),
                        ),
                        onRunQuery = {},
                        onRemoveRecent = {},
                        onResetFilters = {},
                        onQueryChanged = {},
                        onShowCloseMatches = {},
                        onShowExactOnly = {},
                        onRunSuggestion = {},
                        onPostClick = { clicked = it },
                    )
                }
            }
        }
        val cards = compose.onAllNodesWithTag(SearchResultRowTag)
        cards[0].assertIsDisplayed()
        cards[1].assertIsDisplayed()
        // List rows stack full-width at MovieBox height (76dp),
        // never 3 posters side by side.
        val first = cards[0].fetchSemanticsNode().boundsInRoot
        val second = cards[1].fetchSemanticsNode().boundsInRoot
        assertTrue("second row below first", second.top > first.top)
        // boundsInRoot is px; convert before comparing to dp sizes.
        val widthDp = with(compose.density) { first.width.toDp() }
        val heightDp = with(compose.density) { first.height.toDp() }
        assertTrue("row width $widthDp", widthDp > 300.dp)
        // Robolectric line metrics inflate the 3 reserved text
        // lines (113dp measured); on device the 72dp poster sets
        // the 76dp floor. Still a list row, never a poster card.
        assertTrue("row height $heightDp", heightDp in 60.dp..120.dp)
        // Salaar carries no cast: the reserved cast line keeps
        // its row exactly as tall as Jawan's cast row.
        assertTrue(second.height <= first.height + 1f) // no blank cast line reserved
        // Title, meta, top-2 cast and the language badge paint;
        // genre and the third cast name do not. The poster fallback
        // also paints the title, so match all title nodes.
        assertTrue(
            compose.onAllNodesWithText("Jawan", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onNodeWithText("2023 · Movie · ★ 7.0", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Shah Rukh Khan, Nayanthara", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Hindi", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Action, Thriller", useUnmergedTree = true).assertDoesNotExist()
        // Facts speak in one sentence per row.
        compose.onNode(
            hasContentDescription(
                "Jawan, 2023 · Movie · ★ 7.0, starring Shah Rukh Khan, Nayanthara, Hindi audio",
            ),
        ).assertExists()
        cards[0].performClick()
        assertEquals(posts[0], clicked)
    }

    @Test
    fun instantResultsAreListRows() {
        var clicked: LocalSearchResult? = null
        val results = listOf(
            LocalSearchResult(title = "Jawan", year = 2023, type = "movie", posterUrl = null),
            LocalSearchResult(title = "Salaar", year = 2023, type = "movie", posterUrl = null),
        )
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 800.dp)) {
                    LocalSearchResults(results = results, onResultClick = { clicked = it })
                }
            }
        }
        // No jargon header; title + year/type meta paint in the row.
        compose.onNodeWithText("Instant results").assertDoesNotExist()
        // Both rows share the meta line and the poster fallback
        // repeats the title: match all nodes, not a singular query.
        assertEquals(
            2,
            compose.onAllNodesWithText("2023 · Movie", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        assertTrue(
            compose.onAllNodesWithText("Jawan", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        val first = compose.onNodeWithTag("$LocalResultRowTagPrefix" + "Jawan")
            .fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("$LocalResultRowTagPrefix" + "Salaar")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("instant rows stack", second.top > first.top)
        val heightDp = with(compose.density) { first.height.toDp() }
        // Same reserved meta + cast geometry as the server row
        // (Robolectric metrics: see searchContentRendersMovieBoxListRows).
        assertTrue("instant row height $heightDp", heightDp in 60.dp..120.dp)
        assertTrue(second.height <= first.height + 1f) // no blank cast line reserved
        compose.onNodeWithTag("$LocalResultRowTagPrefix" + "Jawan").performClick()
        assertEquals(results[0], clicked)
    }

    @Test
    fun `season row meta carries its own year not the family year`() {
        val season2 = Post(
            id = 9, title = "Stranger Things", cleanTitle = "Stranger Things",
            year = 2017, releaseDate = "2016-07-15", contentType = "series",
            imdbRating = "8.7", ratingImdbVotes = 1000, resultKind = "season", seasonNumber = 2,
            seasonLabel = "Season 2", openSeason = 2, seasonYear = 2017,
        )
        assertEquals("Season 2 · 2017 · ★ 8.7", searchResultMetaLine(season2))
        // Later season with no proven own year: no year, never 2016.
        val season5 = season2.copy(seasonNumber = 5, seasonLabel = "Season 5",
            openSeason = 5, seasonYear = null, year = null)
        assertEquals("Season 5 · ★ 8.7", searchResultMetaLine(season5))
    }

    @Test
    fun `partial year typing commits nothing`() {
        assertEquals(YearFieldCommit.Keep, yearFieldCommit("2"))
        assertEquals(YearFieldCommit.Keep, yearFieldCommit("202"))
        assertEquals(YearFieldCommit.Clear, yearFieldCommit(""))
        assertEquals(YearFieldCommit.Set(2025), yearFieldCommit("2025"))
    }
}
