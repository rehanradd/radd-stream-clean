package com.raddstream.app.tooling

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Premium/trial ad hiding died once because every PanelAdCard caller
 * silently used the default free viewer. The viewer parameter now has
 * no default (compile catches a missed caller); this guard pins the
 * counts and the explicit threading so a caller cannot be dropped or
 * re-defaulted without a red test naming it.
 */
class AdViewerThreadingGuardTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private val appMain: File =
        File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app")

    private fun read(path: String): String {
        val file = File(appMain, path)
        assertTrue("the guard has nothing to read at $path", file.isFile)
        return file.readText()
    }

    @Test fun everyCardCallerAndGateThreadsViewer() {
        val screens = File(appMain, "ui/screens").listFiles { f ->
            f.extension == "kt"
        }!!.sortedBy { it.name }
        var cards = 0
        var gates = 0
        screens.forEach { file ->
            val lines = file.readLines()
            lines.forEachIndexed { index, line ->
                if ("PanelAdCard(" in line) {
                    cards++
                    val window = lines.subList(
                        index, minOf(index + 3, lines.size)).joinToString("\n")
                    assertTrue(
                        "${file.name}:${index + 1} card must thread adViewer",
                        "adViewer" in window)
                }
                if (".adPlacementVisible(" in line) {
                    gates++
                    assertTrue(
                        "${file.name}:${index + 1} gate must thread adViewer",
                        "adViewer" in line)
                }
            }
        }
        // Detail x2, Actor(person), MyList, LiveTv,
        // Downloads = 6 cards; gates = 6. Profile card removed by
        // the 25 Dec Me/Settings design lane (no ad on Profile).
        // Search/Browse grid ads were removed by the
        // MovieBox one-system lane (24 Dec 2026) — no ad in a poster grid.
        // Home x3 cards/gates removed by the mockup-flow lane
        // (557a73a8): no ad card in the Home mockup flow.
        assertEquals(6, cards)
        assertEquals(6, gates)
    }

    @Test fun noDefaultViewerAndRootResolvesState() {
        val card = read("ui/components/AdCard.kt")
        assertTrue("viewer: AdViewerState" in card)
        assertFalse("isPremium: Boolean = false" in card)
        val tokens = read("data/AppDesignTokens.kt")
        assertTrue("viewer: AdViewerState" in tokens)
        val theme = read("ui/theme/Theme.kt")
        assertTrue("LocalAdViewer" in theme)
        assertTrue("AdViewerState.Unknown" in theme)
        val main = read("MainActivity.kt")
        assertTrue("storedEntitlement" in main)
        assertTrue("trialSecondsRemaining" in main)
        assertTrue("rewardedVipExpiresAt" in main)
        assertTrue("adViewer = adViewer" in main)
    }
}
