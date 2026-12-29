package com.raddstream.app.ui.layout

import com.raddstream.app.ui.screens.searchPosterCardWidthDp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Responsive breakpoints (phone landscape / foldable / tablet):
 * phone portrait values are the shipped mockup and must not move;
 * wider windows gain columns / centred readable columns instead of
 * stretched phone cards. Pure helpers + source pins; device and
 * Paparazzi proof at tablet sizes is owed separately (snapshots
 * need a record run, never hand-made).
 */
class ResponsiveLayoutTest {

    private fun mainSource(path: String): String {
        val candidates = listOf(
            File("app/src/main/kotlin/$path"),
            File("App/app/src/main/kotlin/$path"),
            File("src/main/kotlin/$path"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun phonePortraitValuesUnchanged() {
        // 320/360/393/430dp phones: shipped gutter, 3 poster columns,
        // 2 live columns, no readable cap, CW card at mockup scale.
        for (width in listOf(320, 360, 393, 430, 599)) {
            assertEquals(12, ResponsiveLayout.gutterDp(width))
            assertEquals(12, ResponsiveLayout.readableSidePaddingDp(width))
            assertEquals(3, ResponsiveLayout.posterColumns(width))
            assertEquals(3, ResponsiveLayout.peopleColumns(width))
            assertEquals(3, ResponsiveLayout.actorPosterColumns(width))
            assertEquals(6, ResponsiveLayout.seasonTileColumns(width))
        }
        assertEquals(2, ResponsiveLayout.liveColumns(320))
        assertEquals(2, ResponsiveLayout.liveColumns(360))
        assertEquals(166, ResponsiveLayout.continueWatchingCardWidthDp(360))
        assertEquals(106, searchPosterCardWidthDp(360))
        assertEquals(93, searchPosterCardWidthDp(320))
    }

    @Test
    fun foldableAndTabletGainColumnsNotBiggerPosters() {
        // Foldable open portrait / small tablet, tablet portrait,
        // tablet landscape, large tablet landscape.
        assertEquals(5, ResponsiveLayout.posterColumns(673))
        assertEquals(6, ResponsiveLayout.posterColumns(800))
        assertEquals(6, ResponsiveLayout.posterColumns(840))
        assertEquals(7, ResponsiveLayout.posterColumns(1024))
        assertEquals(8, ResponsiveLayout.posterColumns(1280))
        // Search rail poster stays poster-sized at every width
        // (was ~206dp at 1280 under the old 6-up cap).
        for (width in listOf(600, 673, 800, 840, 1024, 1280, 1600)) {
            val card = searchPosterCardWidthDp(width)
            assertTrue("card $card at $width", card in 90..150)
        }
        // Live TV: more columns, never one giant card per row-half.
        assertEquals(4, ResponsiveLayout.liveColumns(673))
        assertEquals(5, ResponsiveLayout.liveColumns(800))
        assertEquals(6, ResponsiveLayout.liveColumns(1024))
        assertEquals(8, ResponsiveLayout.liveColumns(1280))
        // Actor posters / season tiles gain columns inside the cap.
        assertEquals(5, ResponsiveLayout.actorPosterColumns(673))
        assertEquals(6, ResponsiveLayout.actorPosterColumns(1280))
        assertEquals(8, ResponsiveLayout.seasonTileColumns(673))
        assertEquals(10, ResponsiveLayout.seasonTileColumns(1280))
        // Detail people row widens instead of giant cast cards.
        assertEquals(4, ResponsiveLayout.peopleColumns(673))
        assertEquals(6, ResponsiveLayout.peopleColumns(1280))
    }

    @Test
    fun readableScreensCentreACappedColumn() {
        assertEquals(680, ResponsiveLayout.readableContentMaxWidthDp(673))
        assertEquals(680, ResponsiveLayout.readableContentMaxWidthDp(800))
        assertEquals(760, ResponsiveLayout.readableContentMaxWidthDp(840))
        assertEquals(760, ResponsiveLayout.readableContentMaxWidthDp(1280))
        // Side padding centres the cap (1280 -> 260 each side).
        assertEquals(260, ResponsiveLayout.readableSidePaddingDp(1280))
        assertEquals(760, ResponsiveLayout.readableContentWidthDp(1280))
        assertEquals(60, ResponsiveLayout.readableSidePaddingDp(800))
        assertEquals(680, ResponsiveLayout.readableContentWidthDp(800))
        // Detail More Like columns read the capped content width:
        // 5 poster columns inside the 760dp column at 1280 wide.
        assertEquals(
            5,
            ResponsiveLayout.posterColumns(
                ResponsiveLayout.readableContentWidthDp(1280),
            ),
        )
    }

    @Test
    fun homeCardsCapOnTablet() {
        assertEquals(220, ResponsiveLayout.continueWatchingCardWidthDp(673))
        assertEquals(220, ResponsiveLayout.continueWatchingCardWidthDp(1280))
        assertEquals(420, ResponsiveLayout.heroInfoCardMaxWidthDp())
        val home = mainSource("com/raddstream/app/ui/screens/HomeScreen.kt")
        assertTrue(home.contains("ResponsiveLayout.continueWatchingCardWidthDp(screenWidthDp)"))
        // Top 10 cell scales with the rail poster (114 on phone).
        assertTrue(home.contains("itemWidthDp + 16"))
        val hero = mainSource("com/raddstream/app/ui/components/HeroCarousel.kt")
        assertTrue(hero.contains("ResponsiveLayout.heroInfoCardMaxWidthDp()"))
    }

    @Test
    fun everyScopedScreenUsesTheSharedBreakpoints() {
        val screens = listOf(
            "SearchScreen.kt",
            "DetailScreen.kt",
            "DownloadsScreen.kt",
            "ProfileScreen.kt",
            "LiveTvScreen.kt",
            "SettingsScreen.kt",
            "DashboardScreen.kt",
            "LanguagesScreen.kt",
            "HelpScreen.kt",
            "VipUpgradeScreen.kt",
            "WatchHistoryScreen.kt",
            "LocalFilesScreen.kt",
            "SeasonScreen.kt",
            "ActorScreen.kt",
        )
        for (screen in screens) {
            val source = mainSource("com/raddstream/app/ui/screens/$screen")
            assertTrue(screen, source.contains("ResponsiveLayout."))
        }
        // Live grid is adaptive, not fixed-2, and stays the shared rule
        // CatalogGridRuleTest requires at the call site.
        val common = mainSource("com/raddstream/app/ui/components/CommonUi.kt")
        assertTrue(common.contains("LiveWideGridColumns: GridCells = GridCells.Adaptive(minSize = 140.dp)"))
        val live = mainSource("com/raddstream/app/ui/screens/LiveTvScreen.kt")
        assertTrue(live.contains("columns = com.raddstream.app.ui.components.LiveWideGridColumns"))
        // Bottom nav centres a capped tab row on wide windows; the
        // cap is the shared ResponsiveLayout constant (640), also
        // used by the hero title block — never a raw literal again.
        assertEquals(640, ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP)
        val nav = mainSource("com/raddstream/app/ui/navigation/NavGraph.kt")
        assertTrue(nav.contains(".widthIn(max = ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP.dp)"))
        val heroTitle = mainSource("com/raddstream/app/ui/components/HeroCarousel.kt")
        assertTrue(heroTitle.contains("ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP.dp"))
    }
}
