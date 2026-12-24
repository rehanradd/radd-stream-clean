package com.raddstream.app.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Launch polish (13 Dec 2026): Home rail cards size by window width —
 * 104dp on a phone, 124dp medium, 140dp tablet — instead of the old
 * 100dp phone tile jumping straight to 180dp at 840dp.
 */
class HomeRailCardWidthTest {

    @Test
    fun `phone widths get the larger home card`() {
        // MovieBox benchmark: three full posters + peek of fourth.
        assertEquals(100, CardGeometry.homeRailCardWidthDp(320))
        assertEquals(104, CardGeometry.homeRailCardWidthDp(360))
        assertEquals(104, CardGeometry.homeRailCardWidthDp(599))
    }

    @Test
    fun `medium and tablet widths step up without a jump`() {
        assertEquals(124, CardGeometry.homeRailCardWidthDp(600))
        assertEquals(124, CardGeometry.homeRailCardWidthDp(839))
        assertEquals(140, CardGeometry.homeRailCardWidthDp(840))
        assertEquals(140, CardGeometry.homeRailCardWidthDp(1280))
    }
}
