package com.raddstream.app.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane9PosterStyleTest — designer/artist pass (23 Dec 2026).
 *
 * One poster style across Home, Search, Detail, Player, Downloads,
 * Profile and Settings: a poster asset always gets a whole 2:3 slot
 * (never a wide middle slice, never a 0.8 crop), one corner-radius tier
 * by width (under 56dp Thumb 8, 56-71dp Input 12, 72dp+ Poster 16),
 * and grouped cards share the Group 24 family with concentric rows.
 *
 * Plain JUnit4 source scan, like [CardGeometryTest]: the drift this
 * guards is invisible to layout tests — each old slot looked fine alone.
 */
class Lane9PosterStyleTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private fun uiSource(relative: String): String =
        File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/ui/$relative")
            .readText()
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun posterSurfacesHaveOneOwnerAndSaneSizes() {
        assertEquals(48, CardGeometry.SEARCH_INSTANT_THUMB_WIDTH_DP)
        assertEquals(64, CardGeometry.DOWNLOADS_ROW_THUMB_WIDTH_DP)
        assertEquals(44, CardGeometry.PLAYER_UP_NEXT_POSTER_WIDTH_DP)
        assertEquals(36, CardGeometry.PLAYER_QUEUE_POSTER_WIDTH_DP)
        assertEquals(80, CardGeometry.EPISODE_STILL_WIDTH_DP)
        assertEquals(88, CardGeometry.CAST_PHOTO_DIAMETER_DP)
        assertTrue(
            "cast face keeps a margin inside its tile",
            CardGeometry.CAST_PHOTO_DIAMETER_DP < CardGeometry.CAST_CARD_WIDTH_DP,
        )
        assertTrue(
            "post-play previews are capped, landscape cannot grow them huge",
            CardGeometry.POST_PLAY_PREVIEW_MAX_WIDTH_DP in 100..140,
        )
    }

    @Test
    fun noPosterIsSlicedIntoAWideOrCroppedSlot() {
        val playerCards = uiSource("screens/PlayerCards.kt")
        val playerSheets = uiSource("screens/PlayerSheets.kt")
        val continueRow = uiSource("components/ContinueWatchingRow.kt")
        // The old slots: 56x32dp wide slice of a 2:3 poster (Player
        // up-next + queue) and 40x50dp 0.8 crop (Home Continue card).
        assertFalse("up-next poster sliced wide again", "size(56.dp, 32.dp)" in playerCards)
        assertFalse("queue poster sliced wide again", "width(56.dp).height(32.dp)" in playerSheets)
        assertFalse("continue poster cropped 0.8 again", "width(40.dp).height(50.dp)" in continueRow)
        assertTrue("up-next reads its geometry owner", "PLAYER_UP_NEXT_POSTER_WIDTH_DP" in playerCards)
        assertTrue("queue reads its geometry owner", "PLAYER_QUEUE_POSTER_WIDTH_DP" in playerSheets)
        assertTrue(
            "downloads thumb reads its geometry owner",
            "DOWNLOADS_ROW_THUMB_WIDTH_DP" in uiSource("screens/DownloadsScreen.kt"),
        )
        assertTrue(
            "search instant thumb reads its geometry owner",
            "SEARCH_INSTANT_THUMB_WIDTH_DP" in uiSource("screens/SearchScreen.kt"),
        )
    }

    @Test
    fun groupedCardsShareOneFamily() {
        val profile = uiSource("screens/ProfileScreen.kt")
        val settings = uiSource("screens/SettingsScreen.kt")
        assertFalse("profile group radius literal is back", "RoundedCornerShape(24.dp)" in profile)
        assertFalse("settings 28dp group literal is back", "RoundedCornerShape(28.dp)" in settings)
        assertFalse("settings 14dp row literal is back", "RoundedCornerShape(14.dp)" in settings)
        assertTrue("profile rows are concentric Card corners", "RaddTokens.Shape.Card" in profile)
        assertTrue("profile groups use the Group family", "RaddTokens.Shape.Group" in profile)
        assertTrue("settings groups use the Group family", "RaddTokens.Shape.Group" in settings)
        assertTrue("settings rows are concentric Card corners", "RaddTokens.Shape.Card" in settings)
        // One family means no numeric shape literal at all in either
        // grouped screen (the 28dp ContactDialog literal is what broke
        // main at 700d292; dialogs take MaterialTheme.shapes.extraLarge).
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("profile numeric shape literal is back", numericShape.containsMatchIn(profile))
        assertFalse("settings numeric shape literal is back", numericShape.containsMatchIn(settings))
    }

    @Test
    fun searchAndDownloadsGroupedRowsShareOneFamily() {
        val search = uiSource("screens/SearchScreen.kt")
        val downloads = uiSource("screens/DownloadsScreen.kt")
        // One family means no numeric shape literal at all in either
        // screen, same guard Profile/Settings carry: grouped rows,
        // chips, skeletons and percent lines all read RaddTokens.Shape.
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("search numeric shape literal is back", numericShape.containsMatchIn(search))
        assertFalse("downloads numeric shape literal is back", numericShape.containsMatchIn(downloads))
        assertTrue("saved-filter grouped row is the Group family", "RaddTokens.Shape.Group" in search)
        assertTrue("search grouped rows are Card corners", "RaddTokens.Shape.Card" in search)
        assertTrue("downloads grouped rows are Card corners", "RaddTokens.Shape.Card" in downloads)
        assertTrue("downloads poster thumb is the Input tier", "RaddTokens.Shape.Input" in downloads)
        // Poster-first sizes preserved: Search stays two big posters
        // per row, the Downloads poster stays 64 wide (96 tall at the
        // poster aspect), and the percent line stays one clear thick
        // line with the speed line beside the row text.
        assertTrue(
            "search keeps two posters per row",
            "(screenWidthDp - 44) / 2" in search,
        )
        assertEquals(64, CardGeometry.DOWNLOADS_ROW_THUMB_WIDTH_DP)
        assertTrue(
            "downloads thumb reads its geometry owner",
            "DOWNLOADS_ROW_THUMB_WIDTH_DP" in downloads,
        )
        assertEquals(
            2,
            Regex("""height\(8\.dp\)""").findAll(downloads).count(),
        )
        assertFalse("downloads percent line thinned back", "height(6.dp)" in downloads)
    }

    @Test
    fun myListDriftReadsTrueOwnersAndKeepsPosterGeometry() {
        val myList = uiSource("screens/MyListScreen.kt")
        val tokens = uiSource("theme/RaddTokens.kt")
        // All 26 raw literals onto true owners at the exact shipped
        // value, no same-number borrowing: rail gaps and page insets
        // are Space (bottom gap Lg, horizontal inset Gutter, rail
        // card gap RailGap), glyphs are Icon, pull travel and the
        // empty-heart disc/glyph are Component geometry (96 is not
        // a poster width, 64 is not a nav tab, 40 is between
        // Icon.Empty and Icon.Hero), heart corner is Shape.Card.
        // Nothing moves on screen.
        for (raw in listOf(
            "96.dp", "size(24.dp)", "padding(bottom = 16.dp)",
            "horizontal = 16.dp", "vertical = 6.dp", "vertical = 2.dp",
            "vertical = 4.dp", "horizontal = 12.dp", "size(18.dp)",
            "width(4.dp)", "size(64.dp)", "RoundedCornerShape(16.dp)",
            "size(40.dp)", "Dp = 16.dp", "vertical = 8.dp",
            "spacedBy(8.dp)", "spacedBy(2.dp)", "spacedBy(12.dp)",
        )) {
            assertFalse("myList raw $raw is back", raw in myList)
        }
        // No numeric shape literal at all, same guard the grouped
        // screens carry.
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("myList numeric shape literal is back", numericShape.containsMatchIn(myList))
        for ((read, want) in listOf(
            "RaddTokens.Component.MyListPullTravelDistance" to 1,
            "size(RaddTokens.Icon.Standard)" to 1,
            "padding(bottom = RaddTokens.Space.Lg)" to 8,
            "horizontal = RaddTokens.Space.Gutter" to 3,
            "vertical = RaddTokens.Space.Xxs" to 1,
            "vertical = RaddTokens.Space.Micro" to 1,
            "vertical = RaddTokens.Space.Xs" to 1,
            "horizontal = RaddTokens.Space.Md" to 1,
            "size(RaddTokens.Icon.Md)" to 1,
            "width(RaddTokens.Space.Xs)" to 1,
            "size(RaddTokens.Component.MyListEmptyHeartDiscSize)" to 1,
            "clip(RaddTokens.Shape.Card)" to 2,
            "size(RaddTokens.Component.MyListEmptyHeartGlyphSize)" to 1,
            "Dp = RaddTokens.Space.Gutter" to 1,
            "vertical = RaddTokens.Space.Sm" to 2,
            "spacedBy(RaddTokens.Space.Sm)" to 2,
            "spacedBy(RaddTokens.Space.Micro)" to 1,
            "spacedBy(RaddTokens.Space.RailGap)" to 2,
        )) {
            assertEquals(
                "myList reads $read x$want",
                want,
                Regex(Regex.escape(read)).findAll(myList).count(),
            )
        }
        for (value in listOf(
            "val MyListPullTravelDistance: Dp = 96.dp",
            "val MyListEmptyHeartDiscSize: Dp = 64.dp",
            "val MyListEmptyHeartGlyphSize: Dp = 40.dp",
            "val Standard: Dp = 24.dp", "val Md: Dp = 18.dp",
        )) {
            assertTrue("token keeps exact shipped value: $value", value in tokens)
        }
        // Poster-first sizes preserved: posters stay PosterCard-owned
        // in the CatalogGridColumns grid and the weight(1f) 3-up rail,
        // grid gaps stay RailGap/Lg, no literal poster size here.
        assertTrue("myList grid keeps catalog columns", "columns = CatalogGridColumns" in myList)
        assertTrue(
            "myList grid gap stays RailGap",
            "horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.RailGap)" in myList,
        )
        assertTrue("myList rail posters stay weight cells", "modifier = Modifier.weight(1f)" in myList)
    }
}
