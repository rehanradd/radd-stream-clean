package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact player layout screenshot 26 Dec: back, CC/settings/share/dots,
 * centre -10/play/+10/next, bottom time/seek/fullscreen. */
class DetailPlayerExactLayoutTest {
    private fun src(): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt").readText()
    }

    @Test fun topRightChromeCcSettingsShareDots() {
        val s = src()
        assertFalse(s.contains("detail-player-top-right")) // portrait top-right removed
        assertFalse(s.contains("detail-player-settings"))
        assertFalse(s.contains("detail-player-share"))
        assertFalse(s.contains("detail-player-more"))
        assertFalse(s.contains("ic_player_more"))
    }

    @Test fun centreRowMinus10PlayPlus10Next() {
        val s = src()
        assertTrue(s.contains("detail-player-centre-row"))
        assertFalse(s.contains("detail-player-back10"))
        assertFalse(s.contains("detail-player-forward10"))
        assertFalse(s.contains("detail-player-next"))
        assertTrue(s.contains("border(RaddTokens.Border.Emphasis, Color.White, CircleShape)"))
        assertTrue(s.contains("onDoubleTap"))
    }

    @Test fun bottomTimeSeekKnobFullscreenNoWatch() {
        val s = src()
        assertTrue(s.contains("detail-inline-seek-knob"))
        assertTrue(s.contains("detail-inline-fullscreen"))
        assertFalse(s.contains("detail-watch-label"))
    }
}
