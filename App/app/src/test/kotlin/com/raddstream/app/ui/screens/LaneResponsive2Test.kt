package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.QualityOption
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane responsive2 (25 Dec): More-sheet Subtitles row, mockup
 * gutter 12, fixed-44 large-font clip, dropdown row at 320dp,
 * bottom-nav large font. Pure helpers + source pins; device
 * proof is Limrun, owed separately.
 */
class LaneResponsive2Test {

    private fun option(
        band: String = "720p",
        subtitles: List<String> = emptyList(),
        subtitleLanguages: List<String> = emptyList(),
        playsHere: Boolean = true,
        isProviderPage: Boolean = false,
        streamId: String = "h-$band",
    ) = QualityOption(
        band = band,
        title = band,
        streamId = streamId,
        playUrl = "http://example.invalid/play",
        sizeBytes = null,
        backupHandles = emptyList(),
        playsHere = playsHere,
        resumable = true,
        copies = 1,
        subtitleLanguages = subtitleLanguages,
        subtitleTracks = subtitles.map { WireTrack(language = it) },
        isProviderPage = isProviderPage,
    )

    private fun mainSource(path: String): String {
        val candidates = listOf(
            File("app/src/main/kotlin/$path"),
            File("App/app/src/main/kotlin/$path"),
            File("src/main/kotlin/$path"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun moreSheetSubtitlesRowValue() {
        // Proven tracks, English first, duplicates and unknown
        // track languages dropped.
        assertEquals(
            "English, Hindi",
            detailMoreSheetSubtitles(
                listOf(
                    option(subtitles = listOf("Hindi", "English", "und")),
                    option(band = "480p", subtitles = listOf("English")),
                ),
            ),
        )
        // Stored subtitle languages are the same copy's fallback.
        assertEquals(
            "Urdu",
            detailMoreSheetSubtitles(
                listOf(option(subtitleLanguages = listOf("Urdu"))),
            ),
        )
        // No proven subtitles: None (the subtitle case; audio is
        // never None). Dead/provider copies prove nothing.
        assertEquals("None", detailMoreSheetSubtitles(emptyList()))
        assertEquals(
            "None",
            detailMoreSheetSubtitles(
                listOf(
                    option(subtitles = listOf("English"), playsHere = false),
                    option(
                        band = "480p",
                        subtitles = listOf("Hindi"),
                        isProviderPage = true,
                    ),
                ),
            ),
        )
    }

    @Test
    fun moreSheetAlwaysShowsSubtitlesRow() {
        val detail = mainSource(
            "com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(detail.contains("\"Subtitles\" to detailMoreSheetSubtitles(qualityOptions)"))
    }

    @Test
    fun dropdownRowWrapsAt320dpAndLargeFont() {
        // 320dp screen, 12dp gutter each side: 296dp content.
        assertEquals(
            DetailDropdownLayout.TWO_THEN_ONE,
            detailDropdownLayout(296f, pillCount = 3, fontScale = 1f),
        )
        // Large font wraps even on a wide phone.
        assertEquals(
            DetailDropdownLayout.TWO_THEN_ONE,
            detailDropdownLayout(393f - 24f, pillCount = 3, fontScale = 1.3f),
        )
        // APK4740: normal phone three pills ellipsized in one
        // row, so they wrap two-then-one; wide screens keep one row.
        assertEquals(
            DetailDropdownLayout.TWO_THEN_ONE,
            detailDropdownLayout(360f - 24f, pillCount = 3, fontScale = 1f),
        )
        assertEquals(
            DetailDropdownLayout.ONE_ROW,
            detailDropdownLayout(430f, pillCount = 3, fontScale = 1f),
        )
        // Movie (two pills) shares one row even at 320dp.
        assertEquals(
            DetailDropdownLayout.ONE_ROW,
            detailDropdownLayout(296f, pillCount = 2, fontScale = 1.3f),
        )
    }

    @Test
    fun gutterIsMockup12AndFixed44Grows() {
        val detail = mainSource(
            "com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(detail.contains("mockup gutter 12dp"))
        assertFalse(detail.contains("side margin 16dp"))
        // No fixed-height 44dp text container left to clip at
        // large font; the mockup 44 is a minimum now.
        assertFalse(detail.contains(".height(44.dp)"))
        assertTrue(detail.contains(".heightIn(min = 44.dp)"))
    }

    @Test
    fun bottomNavTabGrowsAtLargeFont() {
        val nav = mainSource(
            "com/raddstream/app/ui/navigation/NavGraph.kt",
        )
        assertTrue(nav.contains(".heightIn(min = RaddTokens.Touch.NavTabHeight)"))
        assertFalse(nav.contains(".height(RaddTokens.Touch.NavTabHeight)"))
        assertTrue(nav.contains("brandSp(12) / fontScale.coerceIn(1f, 1.6f)"))
        // Mockup selected state: flat bar, jade top indicator
        // 28x2.5dp, no pill disc behind icon+label.
        assertTrue(nav.contains("BottomNavTopIndicatorTag"))
        assertTrue(nav.contains(".width(28.dp)"))
        assertTrue(nav.contains(".height(2.5.dp)"))
        assertFalse(nav.contains("primary.copy(alpha = 0.16f)"))
    }
}
