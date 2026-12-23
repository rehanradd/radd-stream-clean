package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** Poster-first (23 Dec 2026): 2 big posters per row on Search. */
class SearchCardWidthTest {
    @Test fun `two big cards fit a 360dp phone`() {
        assertEquals(158, searchPosterCardWidthDp(360))
        assertEquals(360 - 32, 2 * 158 + 12)
    }
    @Test fun `two big cards fit a Pixel 5`() {
        assertEquals(174, searchPosterCardWidthDp(393))
    }
    @Test fun `two big cards fit a narrow 320dp phone`() {
        assertEquals(138, searchPosterCardWidthDp(320))
        assertEquals(320 - 32, 2 * 138 + 12)
    }
}
