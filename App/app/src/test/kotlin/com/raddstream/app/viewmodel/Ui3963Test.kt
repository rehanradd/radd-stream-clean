package com.raddstream.app.viewmodel

import com.raddstream.app.ui.navigation.bottomBarVisibleForRoute
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3963 UI flaws: category quality, bottom-bar routes. */
class Ui3963Test {
    @Test fun `quality category matches 540 as 480`() {
        assertTrue(sameBand("480p", "540p"))
        assertFalse(sameBand("480p", "720p"))
    }
    @Test fun `browse and my list are not bottom bar tabs`() {
        assertFalse(bottomBarVisibleForRoute("browse/{type}?sort={sort}"))
        assertFalse(bottomBarVisibleForRoute("my_list"))
        assertTrue(bottomBarVisibleForRoute("home"))
    }
}
