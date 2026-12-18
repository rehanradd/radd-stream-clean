package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.player.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MX #7 — Kids Lock: the mode's read-through views. The raw lists stay
 * whole underneath the flag, so turning the mode off restores the full
 * screen with no re-fetch — these tests pin that the filtered view is
 * what the screens render, in both directions.
 *
 * The Pager filter (Search, Browse) and the Detail refuse path need the
 * full ViewModel harness, so they are proven by the CI run and the device
 * check instead; the pure state below is what a unit test can own.
 */
class KidsModeStateTest {

    private fun post(id: Int, genres: String) = Post(id = id, title = "Title $id", genres = genres)

    private fun section(key: String, vararg posts: Post) = HomeSection(
        key = key,
        title = key,
        type = null,
        items = posts.toList(),
    )

    private fun tile(post: Post) = ResumeTile(
        post = post,
        season = 0,
        episode = 0,
        positionMs = 0L,
        durationMs = 0L,
        workRef = "work-${post.id}",
    )

    // Home

    @Test
    fun `home sections filter to kid-appropriate rows in kids mode`() {
        val state = HomeUiState(
            kidsMode = true,
            sections = listOf(
                section("mixed", post(1, "Animation, Family"), post(2, "Horror"), post(3, "Comedy, Horror")),
                section("adult-only", post(4, "Horror, Thriller")),
            ),
        )

        val visible = state.visibleSections
        assertEquals(listOf("mixed"), visible.map { it.key })
        assertEquals(listOf(1), visible.single().items.map { it.id })
    }

    @Test
    fun `home sections pass through unchanged when kids mode is off`() {
        val sections = listOf(
            section("mixed", post(1, "Animation, Family"), post(2, "Horror")),
        )
        val state = HomeUiState(kidsMode = false, sections = sections)

        assertEquals(sections, state.visibleSections)
    }

    @Test
    fun `home keeps a loading rail in kids mode even with no rows yet`() {
        val state = HomeUiState(
            kidsMode = true,
            sections = listOf(section("loading").copy(loading = true)),
        )

        assertEquals(listOf("loading"), state.visibleSections.map { it.key })
    }

    @Test
    fun `home keeps an errored rail in kids mode`() {
        val state = HomeUiState(
            kidsMode = true,
            sections = listOf(section("failed").copy(error = "No connection")),
        )

        assertEquals(listOf("failed"), state.visibleSections.map { it.key })
    }

    @Test
    fun `continue watching filters to kid-appropriate tiles in kids mode`() {
        val state = HomeUiState(
            kidsMode = true,
            continueWatching = listOf(
                tile(post(1, "Animation, Family")),
                tile(post(2, "Action, Thriller")),
            ),
        )

        assertEquals(listOf(1), state.visibleContinueWatching.map { it.post.id })
    }

    @Test
    fun `kids continue borrows genres from loaded rail`() {
        val state = HomeUiState(
            kidsMode = true,
            sections = listOf(section("kids", post(1, "Animation, Family"))),
            continueWatching = listOf(tile(Post(id = 1, title = "Title 1"))),
        )
        assertEquals(listOf(1), state.visibleContinueWatching.map { it.post.id })
    }

    @Test
    fun `kids continue never borrows genres by title alone or id collision`() {
        // 3694: same display title, different work — the adult tile
        // must not inherit the kid rail row's Family genres.
        val sameTitle = HomeUiState(
            kidsMode = true,
            sections = listOf(section("kids", Post(id = 9, title = "Gundam", genres = "Animation, Family"))),
            continueWatching = listOf(tile(Post(id = 2, title = "Gundam"))),
        )
        assertTrue(sameTitle.visibleContinueWatching.isEmpty())
        // Id collision across namespaces, different title: also hidden.
        val idCollision = HomeUiState(
            kidsMode = true,
            sections = listOf(section("kids", Post(id = 2, title = "Toy Story 5", genres = "Animation, Family"))),
            continueWatching = listOf(tile(Post(id = 2, title = "Avengers Endgame"))),
        )
        assertTrue(idCollision.visibleContinueWatching.isEmpty())
        // Exact workRef identity still borrows (Toy Story allowed).
        val exact = HomeUiState(
            kidsMode = true,
            sections = listOf(section("kids", Post(id = 9, title = "Toy Story 5", genres = "Animation, Family", workRef = "work-2"))),
            continueWatching = listOf(tile(Post(id = 2, title = "Toy Story 5"))),
        )
        assertEquals(listOf(2), exact.visibleContinueWatching.map { it.post.id })
    }

    // Search

    @Test
    fun `search hides recents suggestions locals and discovery in kids mode`() {
        val state = SearchUiState(
            kidsMode = true,
            recents = listOf("frozen"),
            suggestions = listOf(com.raddstream.app.network.models.SuggestItem(id = -1, title = "frozen", year = null)),
            localResults = listOf(LocalSearchResult(title = "frozen", year = null, type = null, posterUrl = null)),
            localResultsQuery = "frozen",
            trending = listOf(post(1, "Animation, Family")),
            recommended = listOf(post(2, "Family")),
        )

        assertTrue(state.visibleRecents.isEmpty())
        assertTrue(state.visibleSuggestions.isEmpty())
        assertTrue(state.visibleLocalResults.isEmpty())
        assertTrue(state.visibleTrending.isEmpty())
        assertTrue(state.visibleRecommended.isEmpty())
        assertFalse(state.hasLocalResults)
    }

    @Test
    fun `search passes everything through when kids mode is off`() {
        val state = SearchUiState(
            kidsMode = false,
            recents = listOf("frozen"),
            trending = listOf(post(1, "Animation, Family")),
            recommended = listOf(post(2, "Family")),
            localResults = listOf(LocalSearchResult(title = "frozen", year = null, type = null, posterUrl = null)),
            localResultsQuery = "frozen",
            query = "frozen",
        )

        assertEquals(listOf("frozen"), state.visibleRecents)
        assertEquals(listOf(1), state.visibleTrending.map { it.id })
        assertEquals(listOf(2), state.visibleRecommended.map { it.id })
        assertTrue(state.hasLocalResults)
    }

    @Test
    fun `search continue watching filters in kids mode like home`() {
        val state = SearchUiState(
            kidsMode = true,
            continueWatching = listOf(
                tile(post(1, "Animation, Family")),
                tile(post(2, "Action, Thriller")),
                tile(Post(id = 3, title = "Title 3")),
            ),
            trending = listOf(post(3, "Cartoon")),
        )
        // Known kid + borrowed-genre kid show; adult hides.
        assertEquals(listOf(1, 3), state.visibleContinueWatching.map { it.post.id })
        assertEquals(3, state.copy(kidsMode = false).visibleContinueWatching.size)
    }

    // Detail + Player defaults

    @Test
    fun `detail and player default to adult mode unblocked`() {
        assertFalse(DetailUiState().kidsMode)
        assertFalse(DetailUiState().kidsBlocked)
        assertFalse(PlayerUiState().kidsMode)
        assertFalse(PlayerUiState().locked)
    }

    @Test
    fun kidsFamilyRail_onlyVisibleInKidsMode() {
        val rail = HomeSection(
            key = KIDS_FAMILY_SECTION_KEY,
            title = "Family picks",
            type = null,
            genre = "family",
            items = listOf(post(1, "Animation, Kids & Family")),
        )
        val kids = HomeUiState(sections = listOf(rail), kidsMode = true)
        assertEquals(1, kids.visibleSections.size)
        assertEquals(1, kids.visibleSections[0].items.size)
        val adult = HomeUiState(sections = listOf(rail), kidsMode = false)
        assertTrue(adult.visibleSections.isEmpty())
    }
}
