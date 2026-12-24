package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.panelOpenScreenRoutes
import com.raddstream.app.ui.navigation.tabRestoreState
import com.raddstream.app.viewmodel.filterSimilarTitles
import com.raddstream.app.viewmodel.includedPillFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK4510 Lane C: detail/nav/search/about UI roots. */
class LaneC4510UiTest {

    @Test fun similarAutoScrollOnlyOnNewTapWithRail() {
        assertFalse(shouldAutoScrollSimilar(handledSignal = 1, signal = 1, hasSimilar = true))
        assertFalse(shouldAutoScrollSimilar(handledSignal = 0, signal = 0, hasSimilar = true))
        assertFalse(shouldAutoScrollSimilar(handledSignal = 0, signal = 1, hasSimilar = false))
        assertTrue(shouldAutoScrollSimilar(handledSignal = 1, signal = 2, hasSimilar = true))
    }

    @Test fun pillTruthFreeViewerNeverReadsVip() {
        assertEquals("VIP", includedPillFor(true, true, true, "720p"))
        assertEquals("Free \u00b7 up to 720p", includedPillFor(true, true, false, "720p"))
        assertNull(includedPillFor(true, false, true, "720p"))
        assertNull(includedPillFor(false, true, true, "720p"))
    }

    @Test fun metaQualityPrefersPickedBandOverCatalogMax() {
        val post = PostDetail(id = 1, title = "Jawan", year = 2023, qualityMax = "2160p")
        val parts = detailMetaParts(post, seasonCount = 0, quality = "720p")
        assertTrue(parts.toString(), parts.contains("720p"))
        assertFalse(parts.toString(), parts.any { it.contains("2160") })
    }

    @Test fun navTabRestoreAndPanelRoutes() {
        assertFalse(tabRestoreState(Screen.Home.route))
        assertTrue(tabRestoreState(Screen.Profile.route))
        assertEquals(
            Screen.Search.route to Screen.Search.PLAIN_ROUTE,
            panelOpenScreenRoutes("search"),
        )
        assertNull(panelOpenScreenRoutes("player"))
    }

    @Test fun searchClearThenTypeSurvivesLaggingBlankEpoch() {
        val controller = SearchFieldController("jawan", 3L)
        controller.clearLocal()
        controller.onUserEdit("pathaan")
        assertFalse(controller.applyExternal(4L, ""))
        assertEquals("pathaan", controller.text)
        assertEquals("pathaan", controller.pendingNotification())
        // A later explicit external set still applies.
        assertTrue(controller.applyExternal(5L, "animal"))
        assertEquals("animal", controller.text)
    }

    @Test fun moreLikeDedupesTwinWorkAndExternalIds() {
        val current = PostDetail(id = 1, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val out = filterSimilarTitles(
            listOf(
                Post(id = 2, title = "Pathaan", cleanTitle = "Pathaan", year = 2023, workId = 9L, imdbId = "tt1"),
                Post(id = 3, title = "Pathaan Hindi", cleanTitle = "Pathaan Hindi", year = 2024, workId = 9L),
                Post(id = 4, title = "Animal", cleanTitle = "Animal", year = 2023, imdbId = "TT1"),
                Post(id = 5, title = "Salaar", cleanTitle = "Salaar", year = 2023, tmdbId = 7),
                Post(id = 6, title = "Salaar Part 1", cleanTitle = "Salaar Part 1", year = 2023, tmdbId = 7),
            ),
            current,
        )
        assertEquals(listOf(2, 5), out.map { it.id }.sorted())
    }

    @Test fun aboutDebugNeedsSevenTaps() {
        assertFalse(aboutVersionTapReveals(1))
        assertFalse(aboutVersionTapReveals(6))
        assertTrue(aboutVersionTapReveals(7))
    }
}
