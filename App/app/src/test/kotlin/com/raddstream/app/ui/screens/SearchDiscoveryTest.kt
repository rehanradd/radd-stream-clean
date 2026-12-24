package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.GenreFilter
import com.raddstream.app.viewmodel.ResumeTile
import com.raddstream.app.viewmodel.SearchUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * MovieBox discovery, simplified (24 Dec 2026): "Recent" lead,
 * then "Continue watching", flame "Everyone is searching" over
 * ONE ranked hot list (no duplicate title chips above the rows),
 * "For you" 3-column grid. A Continue title never repeats below.
 * The old "Trending searches" and "Browse by genre" sections are gone.
 *
 * Runs on the JVM under Robolectric because this project has no emulator
 * image. Requires an x86_64 runner (robolectric/robolectric#9166).
 */
@RunWith(RobolectricTestRunner::class)
class SearchDiscoveryTest {

    @get:Rule
    val compose = createComposeRule()

    private fun samplePost(id: Int, title: String) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = 2024,
        contentType = "movie",
        posterUrl = null,
    )

    private fun sampleTile(id: Int, title: String) = ResumeTile(
        post = samplePost(id, title),
        season = 1,
        episode = 2,
        positionMs = 60_000L,
        durationMs = 3_600_000L,
        workRef = "work-$id",
    )

    private fun setDiscovery(
        recents: List<String> = listOf("Classic Cinema"),
        trending: List<Post> = listOf(samplePost(1, "Dune"), samplePost(2, "Inception")),
        recommended: List<Post> = listOf(samplePost(3, "Oppenheimer")),
        continueWatching: List<ResumeTile> = emptyList(),
        // Search review (Nov 2026), fix 4: the settled state is the
        // default here, so the existing tests keep pinning the settled
        // page; the loading tests pass true.
        discoveryLoading: Boolean = false,
        onRunQuery: (String) -> Unit = {},
        onRemoveRecent: (String) -> Unit = {},
        onPostClick: (Post) -> Unit = {},
        onSeeAllTrending: () -> Unit = {},
        onSeeAllRecommended: () -> Unit = {},
        onSelectGenre: (GenreFilter) -> Unit = {},
    ) {
        compose.setContent {
            RaddStreamTheme {
                SearchDiscoveryContent(
                    state = SearchUiState(
                        recents = recents,
                        trending = trending,
                        recommended = recommended,
                        continueWatching = continueWatching,
                        discoveryLoading = discoveryLoading,
                    ),
                    onRunQuery = onRunQuery,
                    onRemoveRecent = onRemoveRecent,
                    onPostClick = onPostClick,
                    onSeeAllTrending = onSeeAllTrending,
                    onSeeAllRecommended = onSeeAllRecommended,
                    onSelectGenre = onSelectGenre,
                )
            }
        }
    }

    @Test
    fun discoverySectionsInMockupOrder() {
        setDiscovery(continueWatching = listOf(sampleTile(9, "Dune Two")))

        compose.onNodeWithText("Continue watching").assertIsDisplayed()
        compose.onNodeWithText("Everyone is searching", substring = true).assertExists()
        // The duplicate Everyone title chips are gone: Dune lives
        // only in its ranked hot row.
        compose.onNodeWithTag("everyone-searching:1").assertDoesNotExist()
        // Movie/Series hot tabs are a later lazy item: below the fold
        // they are not composed at rest (CI 51505198838), so they are
        // scrolled to below instead of asserted at rest.
        // "For you" and "Recent searches" sit below the fold in the short
        // Robolectric window — the P1-12 Continue Watching section added
        // ~3 rows above them — so their displayed-assertions come after
        // the position checks, scrolled into view (the way the test
        // already did for "For you" at the end).
        // The old discovery had neither of these — a regression to the
        // chip/genre layout would show them again.
        compose.onNodeWithText("Trending searches").assertDoesNotExist()
        compose.onNodeWithText("Browse by genre").assertDoesNotExist()

        // Order first, at rest: scrolling moves every bound, so the tops
        // are only comparable before anything scrolls. positionInRoot, not
        // boundsInRoot: boundsInRoot CLIPS to the visible window, so a
        // below-fold header reports the window's bottom edge instead of
        // its layout position (CI 43740958870: recentsTop < recommendedTop
        // failed on the clip, not on the layout). positionInRoot is the
        // unclipped layout position, so the order holds at any scroll.
        val continueWatchingTop = compose.onNodeWithText("Continue watching").fetchSemanticsNode().positionInRoot.y
        val everyoneTop = compose.onNodeWithText("Everyone is searching", substring = true).fetchSemanticsNode().positionInRoot.y
        val recentsTop = compose.onNodeWithText("Recent").fetchSemanticsNode().positionInRoot.y
        assertTrue("Continue watching must sit above Everyone is searching", continueWatchingTop < everyoneTop)
        assertTrue("Recent searches must lead discovery", recentsTop < continueWatchingTop)
        // Scrolling forward to the hot tabs proves they sit after
        // the Everyone header in the lazy order.
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("hot-tab-Movie"))
        compose.onNodeWithText("Movie").assertIsDisplayed()
        compose.onNodeWithText("Series").assertIsDisplayed()
        // The lazy grid does not compose "For you" below the fold at
        // rest; scrolling to it proves it sits after Trending.

        // "For you" sits below the fold and the lazy grid has not
        // composed it, so performScrollTo cannot find it; swipe the
        // grid the way HomeHeaderTest scrolls its feed.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("For you"))
        compose.onNodeWithText("For you").assertIsDisplayed()
    }

    @Test
    fun continueWatchingRowOpensItsTitle() {
        var clicked: Post? = null
        setDiscovery(
            continueWatching = listOf(sampleTile(9, "Dune Two")),
            onPostClick = { clicked = it },
        )

        compose.onNodeWithText("Dune Two").performClick()
        assertEquals(9, clicked?.id)
    }

    @Test
    fun continueWatchingShowsAtMostThreeRows() {
        // Home caps the rail at three rows; discovery shows the same
        // three, in the same order — the fourth tile never composes.
        setDiscovery(
            continueWatching = listOf(
                sampleTile(9, "First Title"),
                sampleTile(10, "Second Title"),
                sampleTile(11, "Third Title"),
                sampleTile(12, "Fourth Title"),
            ),
        )

        compose.onNodeWithText("First Title").assertIsDisplayed()
        compose.onNodeWithText("Third Title").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Fourth Title").assertDoesNotExist()
    }

    @Test
    fun emptyDiscoveryGenreChipRunsItsGenre() {
        // P1-12: the empty state carries an action — the genre chips run
        // a search for that genre instead of dead-ending on a bare hint.
        var selected: GenreFilter? = null
        setDiscovery(
            recents = emptyList(),
            trending = emptyList(),
            recommended = emptyList(),
            onSelectGenre = { selected = it },
        )

        compose.onNodeWithText("Search titles, people or genres").assertIsDisplayed()
        compose.onNodeWithText("Action").performClick()
        assertEquals(GenreFilter.ACTION, selected)
    }

    @Test
    fun tappingTrendingPosterCallsOnPostClick() {
        var clicked: Post? = null
        setDiscovery(onPostClick = { clicked = it })

        // "Dune" appears once: its ranked hot row opens the title.
        // Tap the row's own tag, scrolled into composition first.
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("${HotSearchRowTagPrefix}1"))
        compose.onNodeWithTag("${HotSearchRowTagPrefix}1").performClick()
        assertEquals(1, clicked?.id)
    }

    @Test
    fun tappingRecentRowRunsIt() {
        var clickedQuery: String? = null
        var removed: String? = null
        setDiscovery(
            onRunQuery = { clickedQuery = it },
            onRemoveRecent = { removed = it },
        )

        // Recent chips lead discovery at the top, already composed and
        // visible. No scroll first: performScrollTo on the lazy grid
        // shifts the already-visible first item and the tap lands on
        // nothing (CI 51502955725: query stayed null). The label is
        // its own clickable now, sibling of the remove-x (nested
        // clickables merged and the centre tap resolved to neither:
        // CI 51505198838, 51507758848). Touch the label quarter like
        // a user, well clear of the x, and prove remove did not fire.
        compose.onNodeWithTag("${RecentRowTagPrefix}Classic Cinema").assertIsDisplayed()
        compose.onNodeWithTag("${RecentRowTagPrefix}Classic Cinema")
            .performTouchInput { click(Offset(center.x * 0.5f, center.y)) }
        assertEquals("Classic Cinema", clickedQuery)
        assertEquals(null, removed)
    }

    @Test
    fun tappingRecentRowXRemovesIt() {
        var removed: String? = null
        setDiscovery(onRemoveRecent = { removed = it })

        // Same fold rule as the row tap: scroll first, then tap the ×
        // button's own tag.
        compose.onNodeWithTag("${RemoveRecentTagPrefix}Classic Cinema")
            .performScrollTo().performClick()
        assertEquals("Classic Cinema", removed)
    }

    @Test
    fun continueTitleDoesNotRepeatInHotListOrForYou() {
        // Lane3 simplify: Continue Watching wins; the same title
        // drops out of the hot list and For you. A different
        // season of the same show stays — seasons stay separate.
        val tile = sampleTile(9, "Dune Two")
        assertTrue(discoveryDuplicatesContinue(samplePost(9, "Dune Two"), listOf(tile)))
        assertTrue(
            !discoveryDuplicatesContinue(
                samplePost(9, "Dune Two").copy(
                    contentType = "series", resultKind = "season",
                    seasonNumber = 2, openSeason = 2,
                ),
                listOf(tile),
            ),
        )
        setDiscovery(
            continueWatching = listOf(tile),
            trending = listOf(samplePost(9, "Dune Two"), samplePost(2, "Inception")),
            recommended = listOf(samplePost(9, "Dune Two"), samplePost(3, "Oppenheimer")),
        )
        compose.onNodeWithText("Continue watching").assertIsDisplayed()
        // Hot list: Inception ranks, the Continue title does not.
        compose.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("${HotSearchRowTagPrefix}2"))
        compose.onNodeWithTag("${HotSearchRowTagPrefix}9").assertDoesNotExist()
        compose.onNodeWithText("Inception").assertIsDisplayed()
        // For you: Oppenheimer only, no Dune Two poster again.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("For you"))
        compose.onNodeWithText("For you").assertIsDisplayed()
        compose.onAllNodes(hasText("Dune Two")).fetchSemanticsNodes().let { nodes ->
            assertEquals(0, nodes.size)
        }
    }

    @Test
    fun recommendedGridIsThreePosterColumns() {
        // Mobile scale (23 Dec 2026): four recommendations, three
        // posters per row — Alpha/Beta/Gamma share the first row top,
        // Delta starts the second row below them.
        setDiscovery(
            trending = emptyList(),
            recents = emptyList(),
            recommended = listOf(
                samplePost(10, "Alpha"),
                samplePost(11, "Beta"),
                samplePost(12, "Gamma"),
                samplePost(13, "Delta"),
            ),
        )
        val tops = listOf("Alpha", "Beta", "Gamma", "Delta").map {
            // positionInRoot, not boundsInRoot: the latter clips to the
            // visible window, so a below-fold row reports the window's edge
            // instead of its layout position (see the order test above).
            // The tile root, not the caption: the caption sits below the
            // poster, so its top inherits the grid's 1px column rounding
            // (poster height follows tile width), while the tile roots are
            // the row tops exactly. The tile speaks one a11y sentence —
            // title, year and type — so the root is found by that prefix.
            compose.onNode(hasContentDescription("$it, 2024 · Movie", substring = true))
                .fetchSemanticsNode().positionInRoot.y
        }
        assertEquals("First grid row must share a top", tops[0], tops[1])
        assertEquals("Third recommendation stays on the first row", tops[0], tops[2])
        assertTrue("Fourth recommendation must start a second row", tops[3] > tops[0])
    }

    @Test
    fun emptyDiscoveryShowsHintOnly() {
        // The settled empty state: both discovery loads answered and the
        // catalog has nothing to show, so the hint — and only the hint —
        // is the page, plus the genre chips that act on it. The decorative
        // jade ring is gone (P1-12).
        setDiscovery(recents = emptyList(), trending = emptyList(), recommended = emptyList())

        compose.onNodeWithText("Search titles, people or genres").assertIsDisplayed()
        compose.onNodeWithText("Search your catalog").assertDoesNotExist()
        compose.onNodeWithText("Action").assertIsDisplayed()
        compose.onNodeWithText("Movie").assertDoesNotExist()
        compose.onNodeWithText("Recent").assertDoesNotExist()
        compose.onNodeWithText("For you").assertDoesNotExist()
        compose.onNodeWithTag(SearchDiscoverySkeletonTag).assertDoesNotExist()
    }

    @Test
    fun loadingDiscoveryShowsSkeletonNotHint() {
        // Search review (Nov 2026), fix 4: while the first trending +
        // recommended loads are still in flight and no section has data,
        // the page shows section skeletons — the hint waits for the
        // settle, so it never reads as "the catalog is empty" on a slow
        // first load.
        setDiscovery(
            recents = emptyList(),
            trending = emptyList(),
            recommended = emptyList(),
            discoveryLoading = true,
        )

        compose.onNodeWithTag(SearchDiscoverySkeletonTag).assertIsDisplayed()
        compose.onNodeWithText("Search titles, people or genres").assertDoesNotExist()
        compose.onNodeWithText("Movie").assertDoesNotExist()
        compose.onNodeWithText("Recent").assertDoesNotExist()
        compose.onNodeWithText("For you").assertDoesNotExist()
    }

    @Test
    fun loadingDiscoveryWithDataShowsSectionsNotSkeleton() {
        // A section that already has data (recents are local and land
        // first) shows its data while the rest still loads — the skeleton
        // is only the all-empty loading state, never a cover over data.
        setDiscovery(discoveryLoading = true)

        compose.onNodeWithText("Movie").assertIsDisplayed()
        compose.onNodeWithTag(SearchDiscoverySkeletonTag).assertDoesNotExist()
    }

    @Test
    fun seeAllButtonsPresentOnBothSections() {
        setDiscovery()

        // The two "See all" buttons share their text, so the test taps
        // the tags, not the text — the text alone is ambiguous.
        compose.onNodeWithTag(SeeAllTrendingTag).assertIsDisplayed()
        // "For you" sits below the fold and the lazy grid has not
        // composed it, so performScrollTo cannot find its See all;
        // scroll the grid to the tag, the way the order test does.
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SeeAllRecommendedTag))
        compose.onNodeWithTag(SeeAllRecommendedTag).assertIsDisplayed()
    }

    @Test
    fun tappingTrendingSeeAllCallsCallback() {
        var called = false
        setDiscovery(onSeeAllTrending = { called = true })

        compose.onNodeWithTag(SeeAllTrendingTag).performClick()
        assertTrue(called)
    }

    @Test
    fun tappingRecommendedSeeAllCallsCallback() {
        var called = false
        setDiscovery(onSeeAllRecommended = { called = true })

        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SeeAllRecommendedTag))
        compose.onNodeWithTag(SeeAllRecommendedTag).performClick()
        assertTrue(called)
    }

    @Test
    fun seeAllHiddenWhenSectionsEmpty() {
        setDiscovery(recents = emptyList(), trending = emptyList(), recommended = emptyList())

        compose.onNodeWithTag(SeeAllTrendingTag).assertDoesNotExist()
        compose.onNodeWithTag(SeeAllRecommendedTag).assertDoesNotExist()
    }

    @Test
    fun browseTypeForSeeAllMapsRailTypes() {
        // The rail's types are the Browse route's — except "kpop", which
        // the server has no content_type for, so it expands to the whole
        // catalog instead of an empty one.
        assertEquals("movie", browseTypeForSeeAll("movie"))
        assertEquals("series", browseTypeForSeeAll("series"))
        assertEquals("anime", browseTypeForSeeAll("anime"))
        assertEquals(null, browseTypeForSeeAll("kpop"))
        assertEquals(null, browseTypeForSeeAll(null))
        assertEquals(null, browseTypeForSeeAll("complete_season"))
    }
}
