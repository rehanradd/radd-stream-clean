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
        assertTrue("settings groups use the Group family", "RaddTokens.Shape.Group" in settings)
    }

    @Test
    fun vipCardsShareOneFamily() {
        val vip = uiSource("screens/VipUpgradeScreen.kt")
        // Largest remaining screen after Detail/Search/Downloads:
        // 12 numeric shape literals, no guard. One family means no
        // numeric shape literal at all in VIP, same guard Detail
        // carries: cards, hero/active-pass tier, method row, badges
        // all read RaddTokens.Shape (Card/ChoiceCard/Input/Chip/Pill).
        // VIP paints no poster, so poster geometry is untouched.
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("vip numeric shape literal is back", numericShape.containsMatchIn(vip))
        assertTrue("vip cards are Card corners", "RaddTokens.Shape.Card" in vip)
        assertTrue("vip hero is the ChoiceCard tier", "RaddTokens.Shape.ChoiceCard" in vip)
        assertTrue("vip method row is Input corners", "RaddTokens.Shape.Input" in vip)
        assertTrue("vip badges are the Chip family", "RaddTokens.Shape.Chip" in vip)
        assertTrue("vip plan badge is the Pill family", "RaddTokens.Shape.Pill" in vip)
    }
}
