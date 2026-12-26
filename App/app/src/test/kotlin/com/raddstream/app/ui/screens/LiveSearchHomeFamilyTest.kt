package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 25 Dec 20:03: Live+Search complete first, exact Home header family. */
class LiveSearchHomeFamilyTest {
    private fun src(name: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/$name").readText()
    }

    @Test fun liveAndSearchReuseHomeHeader() {
        assertTrue(src("LiveTvScreen.kt").contains("HomeHeader("))
        assertTrue(src("SearchScreen.kt").contains("HomeHeader("))
        assertFalse(src("LiveTvScreen.kt").contains("TopAppBar("))
    }

    @Test fun liveWideCardsMutedRestoreNoLanguageOptions() {
        val live = src("LiveTvScreen.kt")
        assertTrue(live.contains("LiveWideGridColumns"))
        assertTrue(live.contains("LivePopularSlider"))
        assertFalse(live.contains("selectInline(saved")) // no autostart
        assertFalse(live.contains("Tap a channel to watch live")) // helper repeated slider channel
        assertTrue(live.contains("gridChannels")) // grid excludes slider duplicate
        assertFalse(live.contains("channel.language"))
    }

    @Test fun liveNoReloadButtonPullRefreshKept() {
        // 26 Dec 2026: extra header reload button broke the Live
        // layout; pull-to-refresh on the list replaces it.
        val live = src("LiveTvScreen.kt")
        assertFalse(live.contains("\"Refresh channels\""))
        assertTrue(live.contains("PullToRefreshBox("))
        assertTrue(live.contains("onRefresh = onRefresh"))
    }

    @Test fun searchNoDuplicateTabsChipsSuggestions() {
        // 26 Dec 2026: header tabs once, no type-chip row repeating
        // them, no suggestion rows repeating the results list.
        val search = src("SearchScreen.kt")
        assertFalse(search.contains("searchSuggestionRow"))
        assertFalse(search.contains("railTypeChips"))
        assertFalse(search.contains("searchChipAllPinned"))
        assertTrue(search.contains("HomeFilterRow("))
        assertTrue(search.contains(".imePadding()"))
        assertTrue(search.contains("No matches"))
    }
}
