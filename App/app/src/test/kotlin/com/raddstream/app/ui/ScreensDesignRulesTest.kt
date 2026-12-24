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
    fun thirdBatchScreensStayFixed() {
        // Search chip: 48dp touch row around the small visual chip.
        assertTrue(source("screens/SearchScreen.kt").contains("48dp touch floor"))
        // Continue remove stays inside the card, no offset clip.
        assertTrue(!source("components/ContinueWatchingRow.kt").contains("offset(x = 8.dp"))
        // Bottom bar order locked, panel cannot hide the bar.
        assertTrue(source("navigation/NavGraph.kt").contains("val orderedTabs = PanelTabs.DEFAULT"))
        assertTrue(!source("navigation/NavGraph.kt").contains("design.bottomBarShow &&"))
        // Home fatal plain words.
        assertTrue(source("screens/HomeScreen.kt").contains("Home did not load. Check your internet"))
        // Reduced-motion instant scrolls.
        assertTrue(source("screens/HomeScreen.kt").contains("listState.scrollToItem(0)"))
        assertTrue(source("screens/LiveTvScreen.kt").contains("listState.scrollToItem(0)")) // mockup Live rows list
        // Cast fixed height, Detail hero one title size.
        assertTrue(source("components/CastRow.kt").contains(".heightIn(min = 112.dp)")) // mockup cast circles
        assertTrue(!source("screens/DetailScreen.kt").contains("else MaterialTheme.typography.displaySmall"))
        // Retry states present.
        assertTrue(source("screens/DownloadsScreen.kt").contains("Downloads did not load"))
        assertTrue(source("screens/ProfileScreen.kt").contains("onClick = onRetryLoad"))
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
