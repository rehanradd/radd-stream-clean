package com.raddstream.app.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane3 Artist (23 Dec 2026) — one visual family, pinned:
 * jade/charcoal tokens only, house Feather stroke-2 icons (no Material
 * filled glyphs), token radii/shadows, size-relative aurora gradients,
 * one EmptyState shape, onboarding on the same tokens, and the player
 * centre clear with no trying/fallback card (also Lane9CentreClearTest).
 * Source-scan style, same as Lane9CentreClearTest.
 */
class VisualFamilyTest {

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return dir ?: error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun read(rel: String): String {
        val f = File(repoRoot(), rel)
        assertTrue("missing $rel", f.isFile)
        return f.readText()
    }

    private val mainKt = "App/app/src/main/kotlin/com/raddstream/app"

    @Test
    fun `no material filled icons anywhere in main`() {
        val offenders = File(repoRoot(), mainKt).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("androidx.compose.material.icons") }
            .map { it.name }
            .toList()
        assertTrue("Material icon imports left: $offenders", offenders.isEmpty())
    }

    @Test
    fun `empty state wears the group token shape and padding`() {
        val common = read("$mainKt/ui/components/CommonUi.kt")
        val empty = common.substringAfter("fun EmptyState(").substringBefore("fun OfflineBanner(")
        assertTrue(empty.contains("RaddTokens.Shape.Group"))
        assertTrue(empty.contains("RaddTokens.Space.Xl"))
        assertFalse(empty.contains("RoundedCornerShape(24.dp)"))
    }

    @Test
    fun `onboarding and setup wear choice-card and pill tokens`() {
        val region = read("$mainKt/ui/screens/RegionSelectionScreen.kt")
        assertTrue(region.contains("RaddTokens.Shape.Pill"))
        assertTrue(region.contains("RaddTokens.Shape.ChoiceCard"))
        assertFalse(region.contains("RoundedCornerShape(26.dp)"))
        assertFalse(region.contains("RoundedCornerShape(18.dp)"))
        val setup = read("$mainKt/ui/screens/SetupScreen.kt")
        assertTrue(setup.contains("ShinyArt(ShinyArtKind.Onboarding"))
        assertTrue(setup.contains("RaddTokens.Shape.Pill"))
    }

    @Test
    fun `aurora gradients are size relative never fixed pixels`() {
        val aurora = read("$mainKt/ui/components/AuroraBackground.kt")
        assertTrue(aurora.contains("size.maxDimension"))
        assertFalse(aurora.contains("Offset(950f"))
        assertFalse(aurora.contains("radius = 620f"))
    }

    @Test
    fun `flat bar shadow is an elevation token not spacing`() {
        // Mockup flow (557a73a8): flat 52dp bar pinned to the bottom
        // edge, square corners, no float/shadow pill.
        val nav = read("$mainKt/ui/navigation/NavGraph.kt")
        assertTrue(
            "flat bar shadowElevation must read RaddTokens.Elevation.None",
            nav.contains("shadowElevation = RaddTokens.Elevation.None"),
        )
        assertTrue(
            "flat bar shape must stay RectangleShape",
            nav.contains("shape = RectangleShape"),
        )
        assertFalse(
            "flat bar shadowElevation must not borrow a Space token",
            nav.contains("shadowElevation = RaddTokens.Space"),
        )
        assertFalse(
            "flat bar must not use the FloatingBar shape",
            nav.contains("RaddTokens.Shape.FloatingBar"),
        )
    }

    @Test
    fun `player centre clear and no trying card`() {
        val screen = read("$mainKt/ui/screens/PlayerScreen.kt")
        assertFalse(screen.contains("CenterSpinner(state)"))
        assertFalse(screen.contains("StartNoticeCard("))
        assertFalse(screen.contains("StuckBufferCard("))
        // Buffering narrator is beside the title in the top bar.
        val chrome = read("$mainKt/ui/screens/PlayerChrome.kt")
        assertTrue(chrome.contains("bufferingLabelVisible"))
        assertTrue(chrome.contains("R.string.player_buffering"))
    }
}
