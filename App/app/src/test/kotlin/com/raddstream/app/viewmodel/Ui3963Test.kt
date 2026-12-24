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
    @Test fun `browse is not a bottom bar tab, my list is`() {
        assertFalse(bottomBarVisibleForRoute("browse/{type}?sort={sort}"))
        // Exact mockup bottom bar: My List is a tab, bar stays.
        assertTrue(bottomBarVisibleForRoute("my_list"))
        assertTrue(bottomBarVisibleForRoute("home"))
    }
}
