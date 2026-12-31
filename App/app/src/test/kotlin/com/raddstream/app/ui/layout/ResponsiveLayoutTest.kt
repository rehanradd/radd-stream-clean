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
    fun widePhonePaddingScreensCentreWithoutMovingPhone() {
        // Setup 28 / Maintenance+DeadLink 32 (buttons 16): phone
        // padding exact, foldable/tablet centres the readable column.
        for (width in listOf(320, 360, 430, 599)) {
            assertEquals(28, ResponsiveLayout.readableSidePaddingDp(width, 28))
            assertEquals(32, ResponsiveLayout.readableSidePaddingDp(width, 32))
            assertEquals(16, ResponsiveLayout.readableSidePaddingDp(width, 16))
        }
        assertEquals(260, ResponsiveLayout.readableSidePaddingDp(1280, 32))
        assertEquals(260, ResponsiveLayout.readableSidePaddingDp(1280, 16))
        // 673 foldable-open: readable cap 680 > window, so the
        // shipped phone padding still wins (no squeeze).
        assertEquals(32, ResponsiveLayout.readableSidePaddingDp(673, 32))
        // Search row fits the window at every width: cards + gaps +
        // both gutters never overflow the edge (old flat-40 insets
        // overflowed once the gutter grew to 24/32).
        for (width in listOf(320, 360, 600, 673, 800, 840, 1024, 1280, 1600)) {
            val cols = ResponsiveLayout.posterColumns(width)
            val row = cols * searchPosterCardWidthDp(width) + (cols - 1) * 8 +
                2 * ResponsiveLayout.gutterDp(width)
            assertTrue("row $row at $width", row <= width)
        }
        assertEquals(118, searchPosterCardWidthDp(673))
    }

    @Test
    fun foldUnfoldDoesNotRecreateTheActivity() {
        // Manifest continuity: density/fontScale/uiMode/layoutDirection
        // are handled in place, so folding cover<->main (density
        // change) cannot tear down the player or fire dispose
        // orientation writes mid-fold.
        val candidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("App/app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.first { it.exists() }.readText()
        for (flag in listOf(
            "density", "fontScale", "uiMode", "layoutDirection",
            "smallestScreenSize", "screenLayout",
        )) {
            assertTrue(flag, manifest.contains(flag))
        }
        assertTrue(manifest.contains("android:resizeableActivity=\"true\""))
        assertTrue(manifest.contains("<supports-screens"))
        assertTrue(manifest.contains("android:xlargeScreens=\"true\""))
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
            // Foldable polish lane: screens that never got the
            // responsive pass (form/notice stretch, Browse/MyList
            // gutter drift) now read the same breakpoints.
            "BrowseScreen.kt",
            "MyListScreen.kt",
            "SetupScreen.kt",
            "RegionSelectionScreen.kt",
            "MaintenanceScreen.kt",
            "DeadLinkScreen.kt",
            "MissingScreens.kt",
            "FutureSectionScreens.kt",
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

    @Test
    fun homeRailLimitFillsTabletWindowNotPhone() {
        // Panel limit 6 (phone-sized): phone/foldable keep it, a
        // tablet window fills the rail plus one peek card instead
        // of ending mid-screen (1280dp landscape painted 6 posters
        // then ~40% empty rail on the Limrun tablet).
        assertEquals(6, ResponsiveLayout.homeRailLimit(6, 360, 98))
        assertEquals(6, ResponsiveLayout.homeRailLimit(6, 430, 112))
        assertEquals(6, ResponsiveLayout.homeRailLimit(6, 673, 124))
        assertEquals(7, ResponsiveLayout.homeRailLimit(6, 800, 124))
        assertEquals(10, ResponsiveLayout.homeRailLimit(6, 1280, 140))
        // A larger panel limit is never lowered; the 3..50 clamp
        // the rail already applied still holds.
        assertEquals(20, ResponsiveLayout.homeRailLimit(20, 360, 98))
        assertEquals(50, ResponsiveLayout.homeRailLimit(99, 1280, 140))
        assertEquals(5, ResponsiveLayout.homeRailLimit(1, 320, 88))
        val home = mainSource("com/raddstream/app/ui/screens/HomeScreen.kt")
        assertTrue(home.contains("ResponsiveLayout.homeRailLimit("))
        // Filter tabs cap/centre at the shared wide-row width on
        // tablet instead of spreading edge to edge.
        assertTrue(
            home.contains(
                ".widthIn(max = ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP.dp)",
            ),
        )
    }
}
