package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner AI-asset order 24 Dec: shiny game-like assets, lightweight Canvas. */
class ShinyAssetsTest {
    private fun src(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
        return candidates.first { it.isFile }.readText()
    }

    @Test fun shinyArtSharedByOnboardingLiveAndEmptyStates() {
        val art = src("app/src/main/kotlin/com/raddstream/app/ui/components/ShinyArt.kt")
        assertTrue(art.contains("enum class ShinyArtKind { Onboarding, Live, Empty }"))
        assertTrue(art.contains("Canvas(modifier)"))
        // Owner design rule 25 Dec: animation is feedback only — the
        // shine is still, never an infinite decorative pulse.
        assertFalse(art.contains("rememberInfiniteTransition"))
        val setup = src("app/src/main/kotlin/com/raddstream/app/ui/screens/SetupScreen.kt")
        assertTrue(setup.contains("ShinyArt(ShinyArtKind.Onboarding"))
        assertTrue(setup.contains(".shinyJadeBackground("))
        val live = src("app/src/main/kotlin/com/raddstream/app/ui/screens/LiveTvScreen.kt")
        assertTrue(live.contains("ShinyArt(ShinyArtKind.Live"))
        val common = src("app/src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt")
        val empty = common.substringAfter("fun EmptyState(").substringBefore("fun OfflineBanner(")
        assertTrue(empty.contains("ShinyArt(ShinyArtKind.Empty"))
        assertTrue(empty.contains("Brush.verticalGradient"))
    }
}
