package com.raddstream.app

import com.raddstream.app.player.DominantAxis
import com.raddstream.app.player.DragCommand
import com.raddstream.app.player.GestureMapper
import com.raddstream.app.player.GestureSettings
import com.raddstream.app.player.PastedText
import com.raddstream.app.player.ScreenZone
import com.raddstream.app.player.classifyPastedText
import com.raddstream.app.player.clampVideoPan
import com.raddstream.app.player.dominantAxis
import com.raddstream.app.player.dragHalfZone
import com.raddstream.app.player.subtitleMoveFraction
import com.raddstream.app.player.subtitleRetimeSteps
import com.raddstream.app.player.tapZone
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Remaining UI candidates 29 Dec 2026: bad input never crashes the UI. */
class UiCandidates20261229Test {

    @Test
    fun gestureMathRefusesNonFiniteAndZeroSize() {
        assertEquals(ScreenZone.CENTER, tapZone(Float.NaN, 300f))
        assertEquals(ScreenZone.CENTER, tapZone(10f, 0f))
        assertEquals(ScreenZone.CENTER, dragHalfZone(Float.POSITIVE_INFINITY, 300f))
        assertEquals(DominantAxis.NONE, dominantAxis(Float.NaN, 10f))
        assertEquals(
            DragCommand.None,
            GestureMapper.onVerticalDrag(ScreenZone.LEFT, Float.NaN, 800f, GestureSettings()),
        )
        assertEquals(
            DragCommand.None,
            GestureMapper.onHorizontalScrub(0L, Float.POSITIVE_INFINITY, 800f, 60_000L, GestureSettings()),
        )
        assertEquals(0, subtitleRetimeSteps(Float.NaN, 800f))
        assertEquals(0f, subtitleMoveFraction(Float.NaN, 800f))
        assertEquals(1.0f, GestureMapper.clampedSpeed(Float.NaN))
        assertEquals(Offset.Zero, clampVideoPan(Offset(Float.NaN, Float.POSITIVE_INFINITY)))
    }

    @Test
    fun hugePasteIsNotParsedAsUrl() {
        assertEquals(PastedText.NotAUrl, classifyPastedText("https://example.com/" + "a".repeat(9000) + ".mp4"))
    }

    @Test
    fun lazyKeysAndBackAndPinGuardsStayWired() {
        val root = File("src/main/kotlin/com/raddstream/app")
        fun text(path: String) = File(root, path).readText()
        assertTrue(text("ui/screens/SeasonScreen.kt").contains("rows.distinctBy { it.season to it.episode }"))
        assertTrue(text("ui/screens/SearchScreen.kt").contains("distinctBy { it.streamId }"))
        assertTrue(text("ui/screens/DownloadsScreen.kt").contains("distinctBy { downloadRowKey(it) }"))
        assertTrue(text("ui/navigation/NavGraph.kt").contains("safePopBackStack"))
        assertTrue(text("ui/components/PinPadDialog.kt").contains("submitting = true"))
        assertTrue(text("ui/screens/LiveTvScreen.kt").contains("rememberSaveable { mutableStateOf(false) }"))
        assertTrue(text("ui/screens/SettingsScreen.kt").contains("runCatching { clipboard.setText"))
    }
}
