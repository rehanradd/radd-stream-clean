package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
 * Poster-first Search (23 Dec 2026, owner rule: easy, not more things —
 * the poster identifies the movie, not the title). Results are 3
 * posters per row with one small title under each and the language
 * pill as the only badge; no year/rating/genre lines paint. Instant
 * answers use the same plain shape. These tests pin that guard.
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
    ) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = year,
        contentType = contentType,
        posterUrl = null,
        imdbRating = rating,
        genres = genres,
        language = language,
    )

    @Test
    fun `card badge follows all language scenarios`() {
        assertEquals("Hindi", posterLanguageBadge(samplePost(1, "Jawan")))
        assertEquals("Hindi", posterLanguageBadge(samplePost(1, "Jawan", language = "hin")))
        // Never Dual: Desi order Hindi before Urdu names Hindi.
        assertEquals("Hindi", posterLanguageBadge(samplePost(1, "Jawan", language = "Urdu + Hindi")))
        // Audio always named; unknown metadata reads Original.
        assertEquals("Telugu", posterLanguageBadge(samplePost(1, "Salaar", language = "Telugu")))
        assertEquals("Original", posterLanguageBadge(samplePost(1, "Jawan", language = "Unknown")))
        assertEquals("Original", posterLanguageBadge(samplePost(1, "Jawan", language = null)))
    }

    @Test
    fun searchContentRendersThreePostersPerRow() {
        val idle = LoadState.NotLoading(endOfPaginationReached = false)
        val posts = listOf(
            samplePost(1, "Jawan"),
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
        // 3 per row: first two cards share a top edge, each the grid
        // cell on a 360dp box ((360-16)/3 = 114dp; ~102px at the test
        // density; in the app the 12dp gutter makes it 106dp).
        val first = cards[0].fetchSemanticsNode().boundsInRoot
        val second = cards[1].fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, second.top, 1f)
        assertTrue("card width ${first.width}", first.width in 98f..108f)
        assertTrue("tap height ${first.height}", first.height >= 48f)
        // Small title + language pill paint; year/rating/genre do not.
        compose.onNodeWithText("Jawan", useUnmergedTree = true).assertIsDisplayed()
        // Language pill is paint-only (golden proves it paints); the
        // spoken sentence below is its one TalkBack node.
        compose.onNodeWithText("2023 · ★ 7.0 · Movie", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Action, Thriller · Hindi", useUnmergedTree = true).assertDoesNotExist()
        // Facts still speak in one sentence per card.
        compose.onNode(
            hasContentDescription("Jawan, 2023 · Movie, rating 7.0 out of 10, Hindi audio"),
        ).assertExists()
        cards[0].performClick()
        assertEquals(posts[0], clicked)
    }

    @Test
    fun instantResultsArePlainPosters() {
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
        // No jargon header, no year/type line — poster + small title.
        compose.onNodeWithText("Instant results").assertDoesNotExist()
        compose.onNodeWithText("2023 · Movie", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Jawan", useUnmergedTree = true).assertExists()
        val first = compose.onNodeWithTag("$LocalResultRowTagPrefix" + "Jawan")
            .fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("$LocalResultRowTagPrefix" + "Salaar")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, second.top, 1f)
        assertTrue(first.height >= 48f)
        compose.onNodeWithTag("$LocalResultRowTagPrefix" + "Jawan").performClick()
        assertEquals(results[0], clicked)
    }

    @Test
    fun `partial year typing commits nothing`() {
        assertEquals(YearFieldCommit.Keep, yearFieldCommit("2"))
        assertEquals(YearFieldCommit.Keep, yearFieldCommit("202"))
        assertEquals(YearFieldCommit.Clear, yearFieldCommit(""))
        assertEquals(YearFieldCommit.Set(2025), yearFieldCommit("2025"))
    }
}
