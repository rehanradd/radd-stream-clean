package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3 posters per row inside the shared 12dp gutter with 8dp gaps (MovieBox lane, 24 Dec 2026). */
class SearchCardWidthTest {
    @Test fun `three cards fit a 360dp phone`() {
        assertEquals(106, searchPosterCardWidthDp(360))
    }
    @Test fun `three cards fit a Pixel 5`() {
        assertEquals(117, searchPosterCardWidthDp(393))
    }
    @Test fun `three cards fit a narrow 320dp phone`() {
        assertEquals(93, searchPosterCardWidthDp(320))
    }
}
