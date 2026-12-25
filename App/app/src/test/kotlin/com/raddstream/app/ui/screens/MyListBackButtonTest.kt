package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.raddstream.app.ui.theme.RaddStreamTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * No-way-back (Nov 2026): My List is a route, not a tab — the same trap
 * Live TV shipped with. Nothing navigates to it at this tip, so it is
 * latent, not live; the top bar carries the way back now anyway, before
 * anything can open it. The bar is split out (MyListTopBar) so this
 * test can render it without the Hilt ViewModel, the LiveTvContent
 * pattern. The arrow renders only when a back action is wired; without
 * one there is no icon, so the goldens do not move.
 */
@RunWith(RobolectricTestRunner::class)
class MyListBackButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private fun topBar(onBackClick: (() -> Unit)?) {
        compose.setContent {
            RaddStreamTheme {
                MyListTopBar(
                    onBackClick = onBackClick,
                    onOpenWatchHistory = {},
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun backArrowRendersAndFiresWhenBackIsWired() {
        var backClicks = 0
        topBar(onBackClick = { backClicks++ })
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backClicks)
    }

    @Test
    fun noBackArrowWhenBackIsNotWired() {
        topBar(onBackClick = null)
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test
    fun historyIconSurvivesTheSplit() {
        // 25 Dec design: History is a visible top-bar icon, not
        // buried in a "More options" overflow.
        topBar(onBackClick = { })
        compose.onNodeWithContentDescription("History").assertIsDisplayed()
        compose.onNodeWithContentDescription("More options").assertDoesNotExist()
    }

    // The NavGraph wiring, in the PlayerBackExitTest pattern: the graph
    // is too big to render in a unit test, so the wiring is pinned over
    // the source itself — the My List route must hand the screen the
    // same pop every other non-tab screen gets.
    private val navGraphSource: String by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                return@lazy File(
                    dir,
                    "App/app/src/main/kotlin/com/raddstream/app/ui/navigation/NavGraph.kt",
                ).readText()
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    @Test
    fun navGraphWiresMyListBackArrowToPop() {
        val routeStart = navGraphSource.indexOf("composable(Screen.MyList.route)")
        assertTrue("NavGraph no longer registers the My List route", routeStart >= 0)
        val blockEnd = navGraphSource.indexOf("composable(", routeStart + 1)
        assertTrue("No composable follows the My List route", blockEnd > routeStart)
        val block = navGraphSource.substring(routeStart, blockEnd)
        // Lane 8 (23 Dec 2026): My List is not in the bottom bar and
        // not in tabRoutes, so the bar is hidden on this route. The
        // top-bar arrow is the visible way back and must pop.
        assertTrue(
            "My List must wire its back arrow to popBackStack",
            block.contains("onBackClick = { navController.popBackStack() }"),
        )
    }
}
