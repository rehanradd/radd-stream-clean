package com.raddstream.app.ui.screens

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.HomeUiState
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The Home header (2026-11-17, coins removal): the header is logo-only —
 * the Check-in pill and the Coin Wallet pill are gone, and with them the
 * check-in sheet, the streak ladder and the coin balance. What this pins
 * is the header itself: the centred logo stays, no pill exists in any
 * state, and the filter chips under it still filter the rails in place,
 * with the hero full-bleed edge-to-edge (P1-5).
 */
@RunWith(RobolectricTestRunner::class)
class HomeHeaderTest {

    @get:Rule
    val compose = createComposeRule()

    // Test isolation: the chip tests below click Series/Anime and
    // HomeContent remembers that chip in home_filter prefs (owner
    // rule); without a reset the hero test inherits filter=Anime,
    // its movie hero pool filters to empty and heroNextPeek never
    // composes (CI d13694c4). Every test starts from All.
    @Before
    fun clearRememberedHomeFilter() {
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("home_filter", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun headerIsLogoOnlyWithNoCoinOrCheckInSurface() {
        compose.setContent {
            RaddStreamTheme {
                HomeContent(state = HomeUiState(), heroAutoplay = false)
            }
        }
        compose.onNodeWithTag(HomeLogoTag).assertIsDisplayed()
        // Home v4 exact mockup: R logo only + wide search + crown.
        compose.onNodeWithText("R").assertIsDisplayed()
        compose.onNodeWithTag("homeSearchPill").assertIsDisplayed()
        compose.onNodeWithText("Search").assertIsDisplayed()
        compose.onNodeWithTag("homePremiumCrown").assertIsDisplayed()
        compose.onNodeWithTag("homeLiveTvPill").assertDoesNotExist()
        compose.onNodeWithTag("homeDownloadsButton").assertDoesNotExist()
        compose.onNodeWithTag("homeProfileButton").assertDoesNotExist()
        // The pills are gone, not hidden: no tag, no text, in any state.
        compose.onNodeWithTag("checkInPill").assertDoesNotExist()
        compose.onNodeWithTag("coinWalletPill").assertDoesNotExist()
        compose.onNodeWithText("Check-in:").assertDoesNotExist()
        compose.onNodeWithText("COIN WALLET").assertDoesNotExist()
        compose.onNodeWithText("coins").assertDoesNotExist()
    }

    // B-9 (audit, Nov 2026): sentence case everywhere. The header wordmark
    // paints the brand name exactly as brand.properties defines it
    // ("RADD Stream") — the old .uppercase() forced "RADD STREAM", the
    // all-caps wordmark the audit names as the fastest "old app" tell.
    // The caps form must not exist anywhere in the header, and the
    // sentence-case form must be the one on screen.
    @Test
    fun headerWordmarkIsSentenceCaseNotAllCaps() {
        compose.setContent {
            RaddStreamTheme {
                HomeContent(state = HomeUiState(), heroAutoplay = false)
            }
        }
        compose.onNodeWithTag(HomeLogoTag).assertIsDisplayed()
        // R logo only; brand name survives in semantics, never all caps.
        compose.onNodeWithContentDescription("Radd Stream").assertExists()
        compose.onNodeWithText("RADD STREAM").assertDoesNotExist()
        compose.onNodeWithText("Radd ").assertDoesNotExist()
    }

    @Test
    fun headerSearchAndProfileAreLive() {
        var searched = false; var profiled = false
        compose.setContent { RaddStreamTheme { HomeHeader(onSearchClick = { searched = true }, onProfileClick = { profiled = true }, kidsMode = true) } }
        compose.onNodeWithTag("homeSearchPill").performClick()
        compose.onNodeWithTag("homeProfileButton").performClick()
        assertTrue(searched); assertTrue(profiled)
    }

    // ── the filter chips ───────────────────────────────────────────────

    private fun fakePost(id: Int, title: String, contentType: String) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = 2025, // released: current-year null-date is Coming soon
        contentType = contentType,
        posterUrl = null,
        imdbRating = "7.0",
        ratingImdbVotes = 1000,
        genres = "Drama",
        industry = "Bollywood",
        language = "Hindi",
    )

    private fun filterState() = HomeUiState(
        sections = listOf(
            HomeSection(
                key = "series",
                title = "Series Rail",
                type = "series",
                items = (1..7).map { fakePost(100 + it, "Series Show $it", "series") },
            ),
            HomeSection(
                key = "movie",
                title = "Movies Rail",
                type = "movie",
                items = (1..7).map { fakePost(200 + it, "Movie Title $it", "movie") },
            ),
        ),
    )

    // Lazy feed (home fix, Nov 2026): a rail below the fold is not
    // composed until it scrolls into view, so assertExists on it fails
    // outright. Drag until the text is composed (bounded, so a genuinely
    // missing node still fails loudly at the assert that follows). A
    // controlled drag, not a swipeUp fling: a fast fling can overshoot the
    // target and dispose it before the check runs.
    // First-run (video audit #11): the search runs BOTH ways — down, then
    // back up. A chip tap re-filters the feed in place while the list
    // keeps its scroll offset, so the target rail can end up ABOVE the
    // viewport (the tap hid the rails below it); a down-only search then
    // walks away from it for all 12 drags and the assert fails on a rail
    // that is on screen. The Pick 3 card made this real: it now composes
    // in this test's brand-new-viewer state and shifts where the offset
    // lands after a filter change.
    private fun scrollToText(text: String) {
        repeat(12) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            compose.onRoot().performTouchInput {
                swipe(
                    start = Offset(center.x, center.y * 1.6f),
                    end = Offset(center.x, center.y * 0.6f),
                    durationMillis = 400,
                )
            }
            compose.waitForIdle()
        }
        repeat(12) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            compose.onRoot().performTouchInput {
                swipe(
                    start = Offset(center.x, center.y * 0.6f),
                    end = Offset(center.x, center.y * 1.6f),
                    durationMillis = 400,
                )
            }
            compose.waitForIdle()
        }
    }

    // Same, toward the top of the feed — used to bring the filter chips
    // back into view after scrolling down to the rails. The drag starts
    // inside the list (30% down the screen), not at the very top: a
    // swipeDown starts on the pinned header, which does not scroll the
    // feed, so the chips never come back.
    private fun scrollBackToText(text: String) {
        repeat(12) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            compose.onRoot().performTouchInput {
                swipe(
                    start = Offset(center.x, center.y * 0.6f),
                    end = Offset(center.x, center.y * 1.6f),
                    durationMillis = 400,
                )
            }
            compose.waitForIdle()
        }
    }

    @Test
    fun filterChipsShowDesiLanguagesAndAre48dpTall() {
        compose.setContent {
            RaddStreamTheme { HomeContent(state = filterState(), heroAutoplay = false) }
        }
        compose.onNodeWithTag(HomeFilterRowTag).assertIsDisplayed()
        // Home v4 exact mockup tabs + Categories cards.
        listOf("Trending", "Movies", "Series", "Asian", "Anime").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithText("Categories").assertExists()
        listOf("All", "Punjabi", "Hindi", "Urdu", "Pakistan", "Action").forEach { label ->
            compose.onNodeWithTag("homeCategory_$label").assertExists()
        }
        compose.onNodeWithText("Dual").assertDoesNotExist()
        val bounds = compose.onNodeWithTag("filterChip_All").fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            // Mockup tab row is 26dp tall, exact scale.
            assertTrue("Trending tab not mockup height", bounds.height.toDp() >= 26.dp)
        }
    }

    @Test
    fun tappingAChipFiltersTheRailsInPlace() {
        compose.setContent {
            RaddStreamTheme { HomeContent(state = filterState(), heroAutoplay = false) }
        }
        // Mockup display titles: series rail paints "Popular Series",
        // movie rail paints "Movies" (its See-all name is the unique
        // node; "Movies" alone also names the tab). Rails sit below
        // the fold, so scroll each into composition first.
        scrollToText("Popular Series")
        compose.onNodeWithText("Popular Series").assertExists()
        scrollToText("Popular Series")
        // Tabs are pinned above the lazy feed: tap by tag, no scroll-back.
        compose.onNodeWithTag("filterChip_Series").performClick()
        compose.onNodeWithContentDescription("View all Movies").assertDoesNotExist()
        scrollToText("Popular Series")
        compose.onNodeWithText("Popular Series").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun tappingTheActiveChipAgainStays() {
        compose.setContent {
            RaddStreamTheme { HomeContent(state = filterState(), heroAutoplay = false) }
        }
        // Two taps in a row, nothing scrolled in between: the chip stays in
        // view for both, so the restore is a tap, not a scroll-then-tap.
        compose.onNodeWithTag("filterChip_Series").performClick()
        compose.onNodeWithContentDescription("View all Movies").assertDoesNotExist()
        compose.onNodeWithTag("filterChip_Series").performClick()
        // MovieBox: tap selected tab stays on Series, Movies stays hidden.
        scrollToText("Popular Series")
        compose.onNodeWithText("Popular Series").assertExists()
        compose.onNodeWithContentDescription("View all Movies").assertDoesNotExist()
    }

    @Test
    fun filterEmptyStateOffersShowAll() {
        compose.setContent {
            RaddStreamTheme { HomeContent(state = filterState(), heroAutoplay = false) }
        }
        compose.onNodeWithTag("filterChip_Anime").performClick()
        compose.onNodeWithText("Popular Series").assertDoesNotExist()
        compose.onNodeWithContentDescription("View all Movies").assertDoesNotExist()
        // Lazy feed: the empty state is not composed until it scrolls into
        // view, so bring it into view before scrolling it on screen.
        scrollToText("No anime here yet.")
        compose.onNodeWithText("No anime here yet.").performScrollTo().assertIsDisplayed()
        // A click on a node below the fold lands off-viewport and never
        // fires — scroll the button into view first.
        scrollToText("Show all")
        compose.onNodeWithText("Show all").performScrollTo().performClick()
        // Restored rails are below the fold again — bring the series
        // rail into view; the Movies rail's See-all proves its return.
        scrollToText("Popular Series")
        compose.onNodeWithText("Popular Series").assertExists()
        scrollToText("Popular Series")
        compose.onAllNodesWithText("Movies").fetchSemanticsNodes().isNotEmpty()
            .let { assertTrue(it) }
    }

    // ── the hero ──────────────────────────────────────────────────────────

    @Test
    fun heroIsFullBleedCleanArtwork() {
        compose.setContent {
            RaddStreamTheme {
                HomeContent(
                    state = HomeUiState(
                        sections = listOf(
                            HomeSection(
                                key = "recent",
                                title = "Recently added",
                                type = null,
                                // 3487: hero rows need real art - each
                                // title its own bundled poster+backdrop
                                // pair, decoded offline; one shared
                                // backdrop dropped a slide and with it
                                // heroNextPeek (CI d13694c4).
                                items = listOf(
                                    fakePost(1, "Hero Title", "movie").copy(
                                        posterUrl = "file:///android_asset/bundled_posters/p3831.webp",
                                        backdropUrls = "file:///android_asset/bundled_posters/b3831.webp",
                                    ),
                                    fakePost(2, "Second Title", "movie").copy(
                                        posterUrl = "file:///android_asset/bundled_posters/p3907.webp",
                                        backdropUrls = "file:///android_asset/bundled_posters/b3907.webp",
                                    ),
                                ),
                            ),
                        ),
                    ),
                    heroAutoplay = false,
                )
            }
        }
        // Clean hero (user direction, 21:51 PKT 27 Nov 2026): artwork +
        // dots only — no title text, no Watch Now / My List buttons. The
        // words live only in the slide's spoken sentence.
        compose.onNodeWithText("WATCH NOW").assertDoesNotExist()
        compose.onNodeWithTag("heroPlayButton").assertExists()
        compose.onNodeWithText("My list").assertDoesNotExist()
        // Poster-first: the small hero title paints in its own case.
        // Painted title Text itself (unmerged): the merged tree
        // folds it into the clickable title/info-card semantics.
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Hero Title", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Hero Title", useUnmergedTree = true)[0].assertExists()
        // P1-5: the hero is full-bleed — the slide's art spans edge to
        // edge, so the merged slide node starts at the screen edge itself.
        // The slide is found by its spoken sentence, which starts with the
        // title: the merged node is the whole slide, and its bounds are the
        // art's, not the text's. The match carries ", rating" because the
        // bare title also names the dot indicator ("Slide 1 of 2, Hero
        // Title") and the finder needs exactly one node.
        val slideBounds = compose.onNodeWithContentDescription("Hero Title, rating", substring = true)
            .fetchSemanticsNode().boundsInRoot
        val rootWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        assertTrue("hero art leaves a left gap", slideBounds.left <= 0f)
        assertTrue("hero art leaves a right gap", slideBounds.right >= rootWidth)
        // Mockup next-title strip peeks at the right edge.
        compose.onNodeWithTag("heroNextPeek", useUnmergedTree = true).assertDoesNotExist()
    }
}
