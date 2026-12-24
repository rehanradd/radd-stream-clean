package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner shiny mockup 24 Dec: one glowing jade action surface, all screens. */
class ShinyMockupButtonsTest {
    private fun src(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
        return candidates.first { it.isFile }.readText()
    }

    @Test fun shinyJadeSurfaceSharedByHomeDetailDownloads() {
        val common = src("app/src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt")
        assertTrue(common.contains("fun Modifier.shinyJadeBackground"))
        assertTrue(common.contains("Brush.linearGradient"))
        val hero = src("app/src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt")
        // Home v4 exact mockup: hero play is a flat jade circle in the
        // info strip, not the shiny gradient pill — visual unchanged.
        assertTrue(hero.contains("\"heroPlayButton\""))
        assertTrue(hero.contains(".background(MaterialTheme.colorScheme.primary)"))
        val detail = src("app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
        assertTrue(detail.contains(".shinyJadeBackground(RaddTokens.Shape.Pill, enabled = playEnabled)")) // owner reject 23:47: labelled Play is the jade primary, Download quiet
        val downloads = src("app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt")
        assertTrue(downloads.contains(".shinyJadeBackground(RaddTokens.Shape.Pill)"))
    }
}
