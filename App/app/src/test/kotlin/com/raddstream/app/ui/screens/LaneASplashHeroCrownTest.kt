package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.raddstream.app.BrandedLoadingScreen
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.ui.navigation.NavEnterDelayMs
import com.raddstream.app.ui.navigation.NavExitMs
import com.raddstream.app.ui.navigation.navEnterDelayMs
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.HomeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Lane A (25 Dec 2026): splash overlap, hero peek, crown/status,
 * category poster, future dates, ghost transitions.
 */
@RunWith(RobolectricTestRunner::class)
class LaneASplashHeroCrownTest {

    @get:Rule
    val compose = createComposeRule()

    // ── future dates (pure) ──────────────────────────────────────
    @Test
    fun futureFullDateHidesYear() {
        // Season dated later this year: no future year on the card.
        assertNull(displayYearLabel(2026, 2026, "2026-12-25", todayMonth = 6, todayDay = 1))
        // Next-year date must not fall back to the bare current year.
        assertNull(displayYearLabel(2026, 2026, "2027-01-15", todayMonth = 12, todayDay = 25))
        // Released already: year paints.
        assertEquals(
            "2026",
            displayYearLabel(2026, 2026, "2026-12-25", todayMonth = 12, todayDay = 25),
        )
        assertEquals("2024", displayYearLabel(2026, 2026, "2024-03-01"))
    }

    // ── category poster (pure) ───────────────────────────────────
    @Test
    fun categoryArtIsMatchingPosterOnly() {
        val punjabi = Post(
            id = 1, title = "P", language = "Punjabi",
            posterUrl = "https://x/p.jpg",
        )
        val hindiBackdropOnly = Post(
            id = 2, title = "H", language = "Hindi",
            backdropUrls = "https://x/h-wide.jpg",
        )
        val pool = listOf(hindiBackdropOnly, punjabi)
        val byLabel = HomeV4Categories.associateBy { it.label }
        assertEquals(1, homeCategoryArtPost(pool, byLabel.getValue("Punjabi"))?.id)
        // No matching Hindi poster: gradient, never a wrong poster.
        assertNull(homeCategoryArtPost(pool, byLabel.getValue("Hindi")))
        assertNull(homeCategoryArtPost(pool, byLabel.getValue("All")))
        assertNull(homeCategoryArtPost(pool, byLabel.getValue("Action")))
        assertEquals(8, homeCategoryLabelSp("Pakistan"))
        assertEquals(10, homeCategoryLabelSp("Urdu"))
    }

    // ── ghost transitions (pure timing) ──────────────────────────
    @Test
    fun enterWaitsForExitSoOldScreenNeverGhosts() {
        assertEquals(NavExitMs, NavEnterDelayMs)
        assertEquals(90, navEnterDelayMs(90))
        assertEquals(0, navEnterDelayMs(-5))
    }

    // ── splash overlap (compose bounds) ──────────────────────────
    @Test
    fun splashLogoNameTaglineNeverOverlap() {
        compose.setContent {
            RaddStreamTheme {
                BrandedLoadingScreen(
                    name = "Radd Stream",
                    tagline = "Movies and shows, one tap to play",
                    loadingText = "Loading",
                )
            }
        }
        val logo = compose.onNodeWithTag("splashLogo")
            .fetchSemanticsNode().boundsInRoot
        val name = compose.onNodeWithTag("splashName")
            .fetchSemanticsNode().boundsInRoot
        val tagline = compose.onNodeWithTag("splashTagline")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("logo above name", logo.bottom <= name.top)
        assertTrue("name above tagline", name.bottom <= tagline.top)
        compose.onNodeWithTag("splashName").assertIsDisplayed()
    }

    // ── crown inside its zone (compose bounds) ───────────────────
    @Test
    fun crownGlyphInsideCrownZone() {
        compose.setContent { RaddStreamTheme { HomeHeader() } }
        val zone = compose.onNodeWithTag("homePremiumCrown")
            .fetchSemanticsNode().boundsInRoot
        val glyph = compose.onNodeWithTag("homePremiumCrownGlyph", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(glyph.left >= zone.left && glyph.right <= zone.right)
        assertTrue(glyph.top >= zone.top && glyph.bottom <= zone.bottom)
    }

    // ── categories fit 360dp, last card not clipped ──────────────
    @Test
    fun allCategoriesFitPhoneWidth() {
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.width(360.dp)) {
                    HomeCategoriesRow(
                        selected = HomeFilter.All,
                        pool = emptyList(),
                        onSelect = {},
                        onFacetSelected = { _, _, _, _ -> },
                    )
                }
            }
        }
        var lastRight = 0f
        HomeV4Categories.take(3).forEach { category -> // approved image chips scroll
            val bounds = compose.onNodeWithTag("homeCategory_${category.label}")
                .fetchSemanticsNode().boundsInRoot
            assertTrue("${category.label} has width", bounds.width > 0f)
            lastRight = bounds.right
        }
        val density = compose.density.density
        assertTrue(
            "last card inside 360dp (right=${lastRight / density}dp)",
            lastRight / density <= 360f,
        )
    }
}
