package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.GenreFilter
import com.raddstream.app.viewmodel.LanguageFilter
import com.raddstream.app.viewmodel.NetworkFilter
import com.raddstream.app.viewmodel.SearchFilters
import com.raddstream.app.viewmodel.SearchUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Robo #7: the last Search filter chip ("Complete series") was cut off at the right edge
 * ("Comp…") — and when it was the SELECTED chip it stayed cut off, because nothing ever
 * scrolled the rail to it. The rail already scrolls (LazyRow) with end padding (Session 121
 * P-29); what it never did was reveal its own selection. These tests pin both halves: the
 * last chip is reachable by scrolling, and selecting a chip scrolls it fully into view.
 * Mockup (Nov 2026): the rail is All / Movies / Series / Anime / K-Pop — "Complete series"
 * lives in the sheet's Type group, not the rail, so the last chip is K-Pop now.
 * 26 Dec 2026 (Rehan): the Filters icon was hidden as the last item in the
 * scrolling row — off-screen on a 360dp phone, so the sheet was
 * undiscoverable without a swipe. It is pinned at the row's right edge
 * now, outside the scroll, so it can never hide; these tests pin that it
 * is displayed at rest, without scrolling, flush right, while the facet
 * chips still scroll in the space left of it.
 *
 * NOTE: `assertIsDisplayed` alone cannot catch a partial clip — a half-visible node still
 * counts as displayed — so the reveal tests assert the chip's bounds sit fully inside the
 * root, the way SearchFilterSheetTest pins its footer.
 */
@RunWith(RobolectricTestRunner::class)
class SearchFilterRailTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun noDuplicateTypeChipsFacetRowOnly() {
        // 26 Dec 2026: shared Home header tabs carry type once;
        // the rail must not repeat All/Movies/Series/Anime chips.
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 120.dp)) {
                    FilterRail(state = SearchUiState(), onSelectType = {}, onOpenFilters = {})
                }
            }
        }
        compose.onNodeWithText("All").assertDoesNotExist()
        compose.onNodeWithText("Movies").assertDoesNotExist()
        compose.onNodeWithText("Series").assertDoesNotExist()
        compose.onNodeWithText("K-Pop").assertDoesNotExist()
        compose.onNodeWithText("Language").assertIsDisplayed()
        compose.onNodeWithText("Genre").assertIsDisplayed()
    }

    @Test
    fun filtersDoorPinnedRightVisibleAtRestAndFacetChipsScrollLeft() {
        // 26 Dec 2026 (Rehan): one filter system — facet value chips
        // scroll on the left, the Filters icon door is pinned at the
        // right edge outside the scroll, visible at rest with no
        // swipe, never buried as the last scrolling item.
        var opened = false
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 320.dp, height = 160.dp)) {
                    FilterRail(state = SearchUiState(), onSelectType = {}, onOpenFilters = { opened = true })
                }
            }
        }
        compose.onNodeWithText("Genre").assertIsDisplayed()
        val filters = compose.onNodeWithTag(SearchFiltersDoorTag)
        // Visible at rest — no scrolling: it is not in the
        // scrolling row any more.
        filters.assertIsDisplayed()
        compose.onNodeWithContentDescription("Filters").assertIsDisplayed()
        // Flush right on the 320dp root, and the scrolling chip row
        // ends before it (chips scroll left of the pinned door,
        // never under it).
        val doorBounds = filters.fetchSemanticsNode().boundsInRoot
        val rowBounds = compose.onNodeWithTag(FilterRailRowTag)
            .fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertTrue(
                "Filters door must sit flush at the right edge, right was ${doorBounds.right.toDp()}",
                kotlin.math.abs((doorBounds.right.toDp() - 320.dp).value) < 1f,
            )
            assertTrue(
                "Chip row must end left of the pinned door",
                rowBounds.right < doorBounds.left,
            )
        }
        filters.performClick()
        assertTrue("Filters door must open the sheet", opened)
    }

    @Test
    fun rightEdgeFadeMaskExists() {
        // Search review (Nov 2026): the last chip hard-clipped at the right
        // edge ("KPO") — a fade mask over the row's right edge replaces the
        // hard clip. The mask is the shared ScrollingChipRow fade now (the local
        // 32dp fade painted, but chip fill → background is ~10 RGB steps
        // on this palette, so it advertised nothing); it is still a plain
        // overlay with no click handling, so the test only pins its
        // presence — the chips beneath stay tappable through it.
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 120.dp)) {
                    FilterRail(state = SearchUiState(), onSelectType = {}, onOpenFilters = {})
                }
            }
        }
        compose.onNodeWithTag(FilterRailFadeTag).assertExists()
    }

    @Test
    fun facetChipsWearLiveValuesAndOpenTheSheetAtThatFacet() {
        // Lane3 simplify: two rows max — types, then facet value
        // chips. A live facet reads on its own chip ("Hindi",
        // "Action"); tapping it opens the sheet AT that facet,
        // never back at the sheet top.
        var openedFacet: SearchFilterFacet? = null
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 200.dp)) {
                    FilterRail(
                        state = SearchUiState(
                            filters = SearchFilters(
                                genre = GenreFilter.ACTION,
                                language = LanguageFilter.HINDI,
                            ),
                        ),
                        onSelectType = {},
                        onOpenFilters = {},
                        onOpenFacet = { openedFacet = it },
                    )
                }
            }
        }
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}language").assertIsDisplayed()
        compose.onNodeWithText("Hindi").assertIsDisplayed()
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}genre").assertIsDisplayed()
        compose.onNodeWithText("Action").assertIsDisplayed()
        // The old third direct-language row is gone.
        compose.onNodeWithTag("searchLanguageRow").assertDoesNotExist()
        compose.onNodeWithTag("searchLanguageChip_HINDI").assertDoesNotExist()
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}genre").performClick()
        assertEquals(SearchFilterFacet.GENRE, openedFacet)
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}language").performClick()
        assertEquals(SearchFilterFacet.LANGUAGE, openedFacet)
    }

    @Test
    fun activeNetworkChipRevealsItself() {
        // Active facet past the fade (Network) scrolls into view on
        // its own — applied filter must never hide off-row.
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 200.dp)) {
                    FilterRail(
                        state = SearchUiState(filters = SearchFilters(network = NetworkFilter.NETFLIX)),
                        onSelectType = {}, onOpenFilters = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        val chip = compose.onNodeWithTag("${ActiveFilterChipTagPrefix}network")
        chip.assertIsDisplayed()
        val bounds = chip.fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertTrue("Network chip left in root", bounds.left >= 0f)
            assertTrue("Network chip right inside 360dp, was ${bounds.right.toDp()}", bounds.right.toDp() <= 360.dp)
        }
    }

    @Test
    fun facetChipsNameTheFacetWhenNothingIsActive() {
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 200.dp)) {
                    FilterRail(state = SearchUiState(), onSelectType = {}, onOpenFilters = {})
                }
            }
        }
        // Row leads with Language, then Genre; Network and Year
        // scroll into view on the left, the Filters door is pinned
        // right and visible at rest.
        compose.onNodeWithText("Language").assertIsDisplayed()
        compose.onNodeWithText("Genre").assertIsDisplayed()
        compose.onNodeWithText("Industry").assertIsDisplayed()
        compose.onNodeWithTag(SearchFiltersDoorTag).assertIsDisplayed()
        compose.onNodeWithTag(FilterRailRowTag)
            .performScrollToNode(hasTestTag("${ActiveFilterChipTagPrefix}year"))
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}year").assertIsDisplayed()
        // Pinned door still visible after the chips scrolled.
        compose.onNodeWithTag(SearchFiltersDoorTag).assertIsDisplayed()
        compose.onNodeWithTag("searchLanguageChip_HINDI").assertDoesNotExist()
    }

    @Test
    fun languageFacetChipOpensSheetAtLanguageNeverDual() {
        // Language choices live in the sheet's Language section;
        // the rail chip is the door, wearing the live value.
        var openedFacet: SearchFilterFacet? = null
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 480.dp, height = 220.dp)) {
                    FilterRail(
                        state = SearchUiState(
                            filters = SearchFilters(language = LanguageFilter.ENG_SUB),
                        ),
                        onSelectType = {},
                        onOpenFilters = {},
                        onOpenFacet = { openedFacet = it },
                    )
                }
            }
        }
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}language").assertIsSelected()
        compose.onNodeWithText("Eng Sub").assertIsDisplayed()
        compose.onNodeWithTag("${ActiveFilterChipTagPrefix}language").performClick()
        assertEquals(SearchFilterFacet.LANGUAGE, openedFacet)
        compose.onNodeWithText("Dual").assertDoesNotExist()
    }
}
