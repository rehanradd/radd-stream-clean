package com.raddstream.app.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Poster-first (23 Dec 2026): poster identifies, title is secondary. */
class PosterFirstGeometryTest {
    @Test fun `home search detail posters are big`() {
        assertEquals(104, CardGeometry.homeRailCardWidthDp(360))
        // Search: 2 big posters/row = 158dp card on 360dp (SearchCardWidthTest).
        assertEquals(112, CardGeometry.DETAIL_POSTER_WIDTH_DP)
        assertEquals(72, CardGeometry.CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP)
        assertTrue(CardGeometry.POSTER_ASPECT == 2f / 3f)
    }
}
