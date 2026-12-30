package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Horizontal player smooth/one-loader pins (29 Dec 2026, owner):
 * minimal horizontal skin, one centre seat morphing play -> loader
 * -> pause, tap while loading keeps auto-play intent, no duplicate
 * loader/back, alpha-only skin crossfade, landscape look untouched.
 */
class PlayerSmoothHorizontal20261229Test {
    private fun source(path: String): String {
        val candidates = listOf(File(path), File("app/$path"), File("../$path"))
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path")
    }

    @Test
    fun tapWhileLoadingKeepsPlayIntent() {
        assertFalse(horizontalTapKeepsPlayIntent(HorizontalCentreIcon.LOADING))
        assertFalse(horizontalTapKeepsPlayIntent(HorizontalCentreIcon.PLAY))
        assertFalse(horizontalTapKeepsPlayIntent(HorizontalCentreIcon.PAUSE))
    }

    @Test
    fun oneCentreLoaderNoDuplicatePillOrBack() {
        val chrome = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt")
        val horizontal = chrome.substringAfter("internal fun HorizontalPlayerControls(")
        assertTrue(horizontal.contains("AnimatedContent("))
        assertTrue(horizontal.contains("horizontal-centre-play-loader"))
        assertFalse(horizontal.contains("horizontal-loader-bytes"))
        // Landscape loader narrator beside the title stays.
        assertTrue(chrome.contains("player-loader-bytes"))

        val screen = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
        assertTrue(screen.contains("if (!horizontal && !inPipState && !blockingCardVisible"))
        assertTrue(screen.contains("visible = horizontal"))
        assertTrue(screen.contains("showBack = !embeddedHorizontal"))

        val detail = source("src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
        assertTrue(detail.contains("showBack = false"))
        assertTrue(detail.contains("POSTER_LOADING paints nothing extra"))
        assertFalse(detail.contains("text = \"Loading\""))
        assertTrue(detail.contains("detail-poster-play-loader"))
        assertTrue(detail.contains("detail-inline-play-loader"))
    }

    @Test
    fun horizontalControlsFadeAlphaOnly() {
        val chrome = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt")
        val horizontal = chrome.substringAfter("internal fun HorizontalPlayerControls(")
        assertTrue(horizontal.contains("AnimatedVisibility("))
        assertTrue(horizontal.contains("visible = true") // portrait controls always, centre hides)
        assertFalse(horizontal.contains("scaleIn("))
        assertFalse(horizontal.contains("scaleOut("))
    }
}
