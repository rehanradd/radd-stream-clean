package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * MovieBox swipe tabs on Live TV (owner, 24 Dec 2026): left swipe moves
 * one chip right (My List -> All -> News -> Sports...), right swipe one
 * chip left, clamped at both ends, short drags move nothing.
 */
class LiveTvSwipeTabsTest {
    private val categories = listOf("sports", "news", "kids")

    @Test fun tabOrderIsChipOrder() {
        assertEquals(
            listOf(LIVE_TV_FAVOURITES_TAB, null, "news", "sports", "kids"),
            liveTvSwipeTabs(categories),
        )
    }

    @Test fun leftSwipeMovesOneChipRight() {
        assertNull(liveTvSwipeTarget(categories, null, showFavoritesOnly = true, dragX = -100f))
        assertEquals("news", liveTvSwipeTarget(categories, null, showFavoritesOnly = false, dragX = -100f))
        assertEquals("sports", liveTvSwipeTarget(categories, "news", showFavoritesOnly = false, dragX = -100f))
    }

    @Test fun rightSwipeMovesOneChipLeft() {
        assertEquals("news", liveTvSwipeTarget(categories, "sports", showFavoritesOnly = false, dragX = 100f))
        assertNull(liveTvSwipeTarget(categories, "news", showFavoritesOnly = false, dragX = 100f))
        assertEquals(
            LIVE_TV_FAVOURITES_TAB,
            liveTvSwipeTarget(categories, null, showFavoritesOnly = false, dragX = 100f),
        )
    }

    @Test fun endsClampAndShortDragStays() {
        assertEquals("kids", liveTvSwipeTarget(categories, "kids", showFavoritesOnly = false, dragX = -100f))
        assertEquals(
            LIVE_TV_FAVOURITES_TAB,
            liveTvSwipeTarget(categories, null, showFavoritesOnly = true, dragX = 100f),
        )
        assertEquals("news", liveTvSwipeTarget(categories, "news", showFavoritesOnly = false, dragX = -10f))
        assertNull(liveTvSwipeTarget(categories, null, showFavoritesOnly = false, dragX = 10f))
    }
}
