package com.raddstream.app.ui.screens

import com.raddstream.app.data.AdViewerState
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.navigation.HomeBackAction
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.backReturnsHome
import com.raddstream.app.ui.navigation.homeBackAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * APK4761 lane: gambling/ads banner, Profile large font, back-home.
 * Source truth: no gambling creative or ad SDK in the app; the only
 * banner slot was PanelAdCard, paintable from panel master +
 * placement + unit id with NoAdProvider bound. Now fail-closed.
 */
class GamblingProfileBackLaneTest {

    private fun source(path: String): String =
        listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
            .first { it.exists() }.readText()

    @Test
    fun panelAloneNeverPaintsAdBanner() {
        // Every switch a panel can flip, all on, every viewer.
        val panelAllOn = AppDesignTokens(
            adsMasterEnabled = true,
            adsOverride = true,
            adPlacements = AdPlacements.ALL.associateWith { true },
            adNativeInventory = true,
            adRewardedInventory = true,
            adInterstitialInventory = true,
            adShowToPremium = true,
            adShowToTrial = true,
            premiumForAll = true,
        )
        assertFalse(panelAllOn.adsProviderBound)
        val viewers = listOf(
            AdViewerState.Free, AdViewerState.Premium,
            AdViewerState.Trial, AdViewerState.Unknown,
        )
        AdPlacements.ALL.forEach { place ->
            viewers.forEach { viewer ->
                assertFalse(place, panelAllOn.adPlacementVisible(place, viewer))
            }
        }
        // Safe-rule override never arms over master OFF, even bound.
        val boundMasterOff = panelAllOn.copy(
            adsProviderBound = true, adsMasterEnabled = false,
        )
        assertFalse(boundMasterOff.adPlacementVisible("detail", AdViewerState.Free))
        // Codec round-trip cannot carry provider-bound in.
        assertFalse(AppDesignTokens.decode(panelAllOn.encode()).adsProviderBound)
    }

    @Test
    fun backFromNamedRoutesReturnsHome() {
        assertFalse(backReturnsHome(Screen.Detail.route)) // APK4809: pop to Search
        assertTrue(backReturnsHome(Screen.Search.route))
        assertTrue(backReturnsHome(Screen.LiveTv.route))
        assertTrue(backReturnsHome(Screen.Profile.route))
        // Home root: double-back only. Downloads pushed from Detail
        // returns to the title; Player/Season/Settings pop as before.
        assertFalse(backReturnsHome(Screen.Home.route))
        assertFalse(backReturnsHome(Screen.Downloads.route))
        assertFalse(backReturnsHome(Screen.Player.route))
        assertFalse(backReturnsHome(null))
        assertEquals(
            HomeBackAction.Warn,
            homeBackAction(nowMs = 10_000L, lastWarnMs = 0L, hasPrevious = false),
        )
        assertEquals(
            HomeBackAction.Exit,
            homeBackAction(nowMs = 11_000L, lastWarnMs = 10_000L, hasPrevious = false),
        )
        // Handler + arrows share the tab-root Home door; bottom Home
        // tap uses the same door (never inclusive-pops the anchor).
        val nav = source(
            "app/src/main/kotlin/com/raddstream/app/ui/navigation/NavGraph.kt",
        )
        assertTrue(nav.contains("enabled = backReturnsHome(currentRoute)"))
        assertTrue(nav.contains("navController.navigateToTabRoot(Screen.Home.route)"))
        assertTrue(nav.contains("navigateToTabRoot(item.route, item.navigateRoute)"))
    }

    @Test
    fun profileLargeFontFits() {
        // 1.0/1.3 goldens unchanged; above 1.3 the tile label backs
        // off so "Downloads" fits its tile at font 2.0.
        assertEquals(13f, profileTileLabelSp(1f), 0.01f)
        assertEquals(13f, profileTileLabelSp(1.3f), 0.01f)
        val at2 = profileTileLabelSp(2f)
        assertTrue(at2 < 9f)
        assertTrue(at2 * 2f <= 17f)
        assertEquals(2, profileLargeFontMaxLines(1.3f))
        assertEquals(3, profileLargeFontMaxLines(2f))
        assertEquals(4, profileLargeFontMaxLines(2f, base = 3))
        val profile = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt",
        )
        assertTrue(profile.contains("profileTileLabelSp("))
        assertTrue(profile.contains("profileLargeFontMaxLines(profileFontScale)"))
    }
}
