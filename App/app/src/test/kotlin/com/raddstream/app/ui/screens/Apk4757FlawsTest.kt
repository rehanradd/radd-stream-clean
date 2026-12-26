package com.raddstream.app.ui.screens

import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.bottomBarVisible
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK4757 Limrun mega-batch pure pins. */
class Apk4757FlawsTest {
    @Test fun largeFontTabsScroll() {
        assertFalse(homeTabsScroll(1f))
        assertFalse(homeTabsScroll(1.15f))
        assertTrue(homeTabsScroll(1.3f))
    }

    @Test fun homeFirstLoadRailSkeleton() {
        assertTrue(homeRailSkeletonVisible(true, false, false, false, false))
        assertTrue(homeRailSkeletonVisible(true, false, true, true, false))
        assertFalse(homeRailSkeletonVisible(true, false, false, true, false))
        assertFalse(homeRailSkeletonVisible(false, false, true, false, true))
        assertFalse(homeRailSkeletonVisible(true, true, true, false, true))
    }

    @Test fun landscapePlayerSurfacesHideBottomNav() {
        assertFalse(bottomBarVisible(Screen.Player.route, false, landscape = true))
        assertFalse(bottomBarVisible(Screen.Detail.route, false, landscape = true))
        assertFalse(bottomBarVisible(Screen.LiveTv.route, false, landscape = true))
        assertTrue(bottomBarVisible(Screen.Detail.route, false, landscape = false))
        assertTrue(bottomBarVisible(Screen.Home.route, false, landscape = true))
        // APK4886: keyboard hid the bar behind the IME on Search.
        assertFalse(bottomBarVisible(Screen.Search.route, true))
        assertTrue(bottomBarVisible(Screen.Search.route, false))
    }

    @Test fun detailFooterReserveCoversNavAndLargeFont() {
        assertTrue(detailDownloadFooterReserveDp(48f, 1f) >= 124f)
        assertTrue(detailDownloadFooterReserveDp(0f, 1.3f) > 76f)
        assertEquals(76f, detailDownloadFooterReserveDp(0f, 1f), 0.01f)
    }

    @Test fun downloadBadgePaintsCategoryNotExactTier() {
        assertEquals("480p", qualityBadgeParts("540p").first)
        assertEquals("480p", qualityBadgeParts("540p · Hindi").first)
        assertEquals("720p", qualityBadgeParts("692p").first)
    }
}
