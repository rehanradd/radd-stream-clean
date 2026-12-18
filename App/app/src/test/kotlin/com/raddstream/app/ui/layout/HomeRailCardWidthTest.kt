package com.raddstream.app.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Launch polish (13 Dec 2026): Home rail cards size by window width —
 * 112dp on a phone, 132dp medium, 160dp tablet — instead of the old
 * 100dp phone tile jumping straight to 180dp at 840dp.
 */
class HomeRailCardWidthTest {

    @Test
    fun `phone widths get the larger home card`() {
        // ~44% of screen width: two full posters + peek of third.
        assertEquals(124, CardGeometry.homeRailCardWidthDp(320))
        assertEquals(136, CardGeometry.homeRailCardWidthDp(360))
        assertEquals(136, CardGeometry.homeRailCardWidthDp(599))
    }

    @Test
    fun `medium and tablet widths step up without a jump`() {
        assertEquals(148, CardGeometry.homeRailCardWidthDp(600))
        assertEquals(148, CardGeometry.homeRailCardWidthDp(839))
        assertEquals(160, CardGeometry.homeRailCardWidthDp(840))
        assertEquals(160, CardGeometry.homeRailCardWidthDp(1280))
    }
}
