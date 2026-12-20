package com.raddstream.app.ui.navigation

import com.raddstream.app.ui.screens.shouldResetDetailScroll
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MegabatchFlawsTest {
    @Test fun onboardingOverlayHidesBottomBar() {
        assertFalse(bottomBarVisible(Screen.Home.route, imeVisible = false, onboardingOverlayVisible = true))
        assertTrue(bottomBarVisible(Screen.Home.route, imeVisible = false, onboardingOverlayVisible = false))
    }
    @Test fun detailFirstLandingResetsToTop() {
        assertTrue(shouldResetDetailScroll(previousId = 0, newId = 42))
        assertFalse(shouldResetDetailScroll(previousId = 42, newId = 42))
        assertTrue(shouldResetDetailScroll(previousId = 42, newId = 43))
    }
}
