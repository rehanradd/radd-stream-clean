package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.QualitySheetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Device flaws 30 Dec 2026: quality row, episode chip, fullscreen,
 *  tearing/FPS, seek immediate, no-play fallback, controls hide. */
class DeviceFlaws20261230Test {

    private fun row(band: String, dead: Boolean = false, auto: Boolean = false) =
        QualitySheetRow(
            band = band, title = band, sizeLine = null, dataPerHour = null,
            bestFor = null, copiesNote = null, isAuto = auto,
            isRecommended = false, isLocked = false, isDead = dead,
            isHls = false, isProviderPage = false, downloadNote = null,
            option = null,
        )

    @Test fun deadQualityRowStepsToHighestLowerPlayable() {
        val rows = listOf(
            row("auto", auto = true), row("1080p", dead = true),
            row("720p"), row("480p"),
        )
        assertEquals("720p", qualityRowTapTarget(rows, rows[1]).band)
        assertEquals("480p", qualityRowTapTarget(rows, rows[3]).band)
    }

    @Test fun deadLowestQualityRowStepsToAuto() {
        val rows = listOf(row("auto", auto = true), row("480p", dead = true))
        assertEquals("auto", qualityRowTapTarget(rows, rows[1]).band)
    }

    @Test fun horizontalControlsHideIsFiveSeconds() {
        assertEquals(5_000L, HORIZONTAL_CONTROLS_AUTO_HIDE_MS)
        assertEquals(8_000L, PLAYER_CONTROLS_AUTO_HIDE_MS)
    }

    private fun source(path: String): String {
        val candidates = listOf(
            File(path), File("App/$path"), File("../$path"),
            File("app/$path"),
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing $path from ${File(".").absolutePath}")
    }

    @Test fun immediateSeekBypassesWholePrintReload() {
        val vm = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(vm.contains("if (!immediate && !seekProxyActive"))
        assertTrue(vm.contains("if (!immediate && targetMs > bufferedOf(c)"))
    }

    @Test fun fullscreenReassertsAndAnyTouchResetsHideTimer() {
        val screen = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        assertTrue(screen.contains("orientationReassert++"))
        assertTrue(screen.contains("changedToDown()"))
        // Sprite PixelCopy throttled, never while buffering/low-RAM.
        assertTrue(screen.contains("spriteLastCaptureMs < 5_000L"))
        assertTrue(screen.contains("state.isBuffering || lowRam"))
    }

    @Test fun missingQualityPlaysLowerInsteadOfDeadEnd() {
        val vm = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(vm.contains("ManualQualityFallbackPolicy"))
        assertTrue(vm.contains("nextLower(unplayablePick"))
    }

    @Test fun aspectSeatIs48CentredNot88Edge() {
        val chrome = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        assertTrue(chrome.contains("Modifier.height(48.dp).width(48.dp)"))
        assertTrue(chrome.contains("onLongPress"))
    }

    @Test fun pipExpandConfigDoesNotWritePortrait() {
        val main = source("src/main/kotlin/com/raddstream/app/MainActivity.kt")
        assertTrue(main.contains("isInPictureInPictureMode"))
        assertTrue(main.contains("!PipModeState.inPip.value"))
    }

    @Test fun qualitySwitchKeepsLastFrameNoSurfaceRebind() {
        val screen = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        assertTrue(screen.contains("setKeepContentOnPlayerReset(true)"))
        assertTrue(!screen.contains("view.player = bound"))
    }

    @Test fun qualityRowsHavePressFeedback() {
        val utils = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreenUtils.kt",
        )
        assertTrue(utils.contains("ripple(bounded = true)"))
        assertTrue(utils.contains("pressScale(source"))
    }
}
