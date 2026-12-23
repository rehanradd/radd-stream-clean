package com.raddstream.app.ui

import com.raddstream.app.ui.theme.RaddMotion
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Screens design lane (24 Dec 2026): house rules pinned by source scan.
 * Animation at most 350ms, touch targets at least 48dp on the named
 * small controls, never red error paint on Downloads/Settings, and
 * entrance staggers capped so a late row never waits past 350ms.
 */
class ScreensDesignRulesTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found")
    }

    private fun source(path: String): String =
        File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/ui/" + path).readText()

    @Test
    fun motionTokensStayAtOrUnder350ms() {
        assertTrue(RaddMotion.DurationQuick <= 350)
        assertTrue(RaddMotion.DurationDefault <= 350)
        assertTrue(RaddMotion.DurationEmphasized <= 350)
        assertTrue(RaddMotion.DurationSlow <= 350)
    }

    @Test
    fun namedSmallControlsKeep48dpTargets() {
        assertTrue(!source("screens/LiveTvScreen.kt").contains("size(36.dp) // token-exempt: small star target"))
        assertTrue(!source("screens/PlayerChrome.kt").contains("Modifier.size(44.dp).clickable"))
        assertTrue(!source("screens/SettingsScreen.kt").contains("heightIn(min = 40.dp)"))
    }

    @Test
    fun downloadsAndSettingsNeverPaintErrorRed() {
        assertTrue(!source("screens/DownloadsScreen.kt").contains("colorScheme.error"))
        assertTrue(!source("screens/SettingsScreen.kt").contains("colorScheme.error"))
    }

    @Test
    fun entranceStaggersAreCapped() {
        assertTrue(!source("screens/DownloadsScreen.kt").contains("delay(index * 60L)"))
        assertTrue(!source("screens/DetailScreen.kt").contains("delay(index * 60L)"))
        assertTrue(!source("screens/SettingsScreen.kt").contains("index * 70L"))
        assertTrue(!source("screens/DetailScreen.kt").contains("delay(450)"))
    }

    @Test
    fun secondBatchTargetsAndColoursStayFixed() {
        assertTrue(!source("components/HeroCarousel.kt").contains("DOT_TOUCH_WIDTH: Dp = 12.dp"))
        assertTrue(!source("screens/PlayerChrome.kt").contains("transportSize = 38.dp"))
        assertTrue(!source("screens/HomeScreen.kt").contains("errorContainer"))
        assertTrue(!source("components/CommonUi.kt").contains("colorScheme.error"))
        assertTrue(source("screens/LiveTvScreen.kt").contains("channelShortMetaLine(channel),"))
    }
}
