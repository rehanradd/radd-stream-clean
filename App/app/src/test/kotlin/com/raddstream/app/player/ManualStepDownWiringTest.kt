package com.raddstream.app.player

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane C1 wiring pins: the pure policy existed but three seams kept it
 * from firing on device (stale Auto flag at arm time, first-frame flag
 * never reset on a quality switch, refused-band label stepping with no
 * toast), and the step-down toast doubled with "Quality: X".
 */
class ManualStepDownWiringTest {
    private fun vm(): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt").readText()
    }
    @Test fun armDoesNotTrustStaleAutoFlag() {
        val src = vm()
        val arm = src.substringAfter("private fun armManualQualityStepDown")
            .substringBefore("private fun commitQualitySwitch")
        assertTrue(!arm.contains("if (band.isNullOrBlank() || _ui.value.qualityAuto) return"))
        assertTrue(arm.contains("shouldStepDown("))
        // Toast waits for the actual minted band at commit: the arm
        // timer only names the requested band it stepped down from.
        assertTrue(!arm.contains("slowMessage(band, lower)"))
        assertTrue(arm.contains("stepDownFromBand = band"))
        assertTrue(src.contains("emitQualityToast(auto, actualBand"))
    }
    @Test fun qualitySwitchResetsFirstFrameFlag() {
        val src = vm()
        val commit = src.substringAfter("private fun commitQualitySwitch")
            .substringBefore("private fun stageQualitySwitch")
        assertTrue(commit.contains("renderedFirstFrameThisAttempt = false"))
    }
    @Test fun stepDownToastNotDoubledAndDefaultNotOverwritten() {
        val src = vm()
        assertTrue(src.contains("fromStepDown: Boolean = false"))
        assertTrue(src.contains("if (!fromStepDown) viewModelScope.launch {\n            settingsRepository.saveDefaultQuality"))
    }
    @Test fun refusedBandStepSpeaksAndRearms() {
        val src = vm()
        val collector = src.substringAfter("store.refusedBandFallback.collect")
            .substringBefore("store.decoderMode.collect")
        assertTrue(collector.contains("slowMessage("))
        assertTrue(collector.contains("armManualQualityStepDown(band)"))
    }
}
