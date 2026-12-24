package com.raddstream.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * P1-1: the tab set is locked in code — Home · Search · Live TV · Downloads ·
 * Profile, in that order — and the operator `tabs` key is gone entirely.
 * [PanelTabs.resolve] takes no remote list any more: there is nothing
 * left for an operator to reorder or resurrect. Only the Search feature
 * flag still removes a tab.
 */
class PanelTabsTest {

    private val lockedFive = listOf("home", "search", "live_tv", "downloads", "profile")

    @Test
    fun `search on keeps the locked five`() {
        assertEquals(
            lockedFive,
            PanelTabs.resolve(searchEnabled = true),
        )
    }

    @Test
    fun `search drops out when its feature flag is off`() {
        assertEquals(
            listOf("home", "live_tv", "downloads", "profile"),
            PanelTabs.resolve(searchEnabled = false),
        )
    }

    @Test
    fun `home stays first in the locked set`() {
        assertEquals("home", PanelTabs.resolve(searchEnabled = true).first())
        assertEquals("home", PanelTabs.resolve(searchEnabled = false).first())
    }

    @Test
    fun `the locked set never changes between calls`() {
        // No input varies any more — the same call always answers the
        // same set, so no operator value can ever move the bar.
        assertEquals(
            PanelTabs.resolve(searchEnabled = true),
            PanelTabs.resolve(searchEnabled = true),
        )
    }

    @Test
    fun `bottom bar shows on every tab route and hides on pushed screens`() {
        // Launch fix (13 Dec 2026): tab roots always show the bar —
        // even Search/Downloads after their tab is filtered out, so the
        // viewer can leave — while Detail/player return hides it until
        // the tab is back.
        // Mockup Detail keeps bottom nav visible; player hides it.
        for (route in listOf(Screen.Home.route, Screen.Search.route, Screen.LiveTv.route, Screen.Downloads.route, Screen.Profile.route, Screen.Detail.route)) {
            assertEquals(route, true, bottomBarVisibleForRoute(route))
        }
        for (route in listOf(Screen.Browse.route, Screen.MyList.route, Screen.Player.route, Screen.PlayerLocal.route, Screen.Settings.route, null)) {
            assertEquals(route, false, bottomBarVisibleForRoute(route))
        }
    }

    @Test
    fun `bottom bar hides while the keyboard is up`() {
        // Limrun 3472: bar + keyboard left a keyboard strip under the
        // nav on Search. The bar hides while the IME is visible and
        // returns when it closes.
        assertEquals(false, bottomBarVisible(Screen.Search.route, imeVisible = true))
        assertEquals(true, bottomBarVisible(Screen.Search.route, imeVisible = false))
        assertEquals(true, bottomBarVisible(Screen.Detail.route, imeVisible = false))
    }

}
