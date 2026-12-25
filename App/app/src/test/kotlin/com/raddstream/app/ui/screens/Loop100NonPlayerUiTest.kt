package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Loop100 non-player audit pins: glow, labels, shared placeholder/progress, disabled episode. */
class Loop100NonPlayerUiTest {
    private fun source(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, path)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("missing $path")
    }

    private val main = "App/app/src/main/kotlin/com/raddstream/app/"

    @Test
    fun `live glow is owner twenty percent and name tickers`() {
        assertEquals(0.20f, LIVE_TV_GLOW_ALPHA, 0.001f)
        val live = source(main + "ui/screens/LiveTvScreen.kt")
        assertTrue(live.contains("basicMarquee"))
        assertTrue(live.contains(".imePadding()")) // nav inset rides contentPadding + 80dp clearance
        assertTrue(live.contains("onLongClick = if (homeRail) onFavoriteClick else null"))
    }

    @Test
    fun `resume label shortens and unavailable episode is disabled`() {
        // One visible pattern movie+series: Play Now (spoken
        // name keeps the resume episode/time).
        assertEquals("Play Now", detailPlayDisplayLabel("Resume S1:E3 · 23 min left"))
        assertEquals("Play Now", detailPlayDisplayLabel("Play")) // Detail v8 exact mockup label
        val detail = source(main + "ui/screens/DetailScreen.kt")
        assertTrue(detail.contains("clickable(enabled = playable"))
        // Design lock 25 Dec: no per-episode download icon — the
        // one Download action + sheet own episode download.
        assertTrue(detail.contains("no per-episode download icon"))
        assertFalse(detail.contains("enabled = downloadEnabled && playable"))
        assertTrue(detail.contains("DetailInlineTitlePlayer(")) // 16:9 inline top, fullscreen button only
        assertTrue(detail.contains("DetailInlineTapAction.START_INLINE"))
    }

    @Test
    fun `shared placeholder and downloads progress have no dot or gap`() {
        val catalog = source(main + "ui/components/CatalogImage.kt")
        assertTrue(catalog.contains("Shared placeholder art"))
        val downloads = source(main + "ui/screens/DownloadsScreen.kt")
        assertTrue(downloads.contains("fun DownloadProgressBar"))
        assertTrue(downloads.contains("gapSize = 0.dp"))
        assertTrue(downloads.contains("drawStopIndicator = {}"))
        assertTrue(downloads.contains("used of"))
        // Only the shared bar itself may call LinearProgressIndicator.
        assertEquals(2, downloads.split("LinearProgressIndicator(").size - 1)
    }

    @Test
    fun `hero binds dominant page and poster cards fit blur with rating`() {
        val hero = source(main + "ui/components/HeroCarousel.kt")
        assertTrue(hero.contains("currentPage = pagerState.currentPage")) // b3718 dominant art/title match
        assertTrue(hero.contains("heroPageForSlideKey"))
        val card = source(main + "ui/components/PosterCard.kt")
        assertTrue(card.contains("fitWideArt = false"))
        assertTrue(card.contains("Poster-first: no rating pill on the art"))
        assertTrue(card.contains("isPlaceholderHeroArt(it)"))
    }

    @Test
    fun `jade selection and sharp chips`() {
        val common = source(main + "ui/components/CommonUi.kt")
        assertTrue(common.contains("LocalTextSelectionColors"))
        val chips = source(main + "ui/components/ScrollingChipRow.kt")
        assertTrue(chips.contains("RoundedCornerShape(RaddTokens.Radius.Chip)"))
    }
}
