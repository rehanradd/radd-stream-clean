package com.raddstream.app.ui.screens

import androidx.compose.ui.unit.dp
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.seekResetForNewEpisode
import com.raddstream.app.viewmodel.loadPlayWhenReady
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Build5056Fixes20261228Test {
    @Test fun knobCentreOnFractionPoint() {
        // 200dp track, 11dp knob: centre = offset + 5.5dp
        assertEquals(47.25f, scrubberThumbOffset(200.dp, 0.25f, 11.dp).value, 0.01f)
        assertEquals(94.5f, scrubberThumbOffset(200.dp, 0.5f, 11.dp).value, 0.01f)
        assertEquals(0f, scrubberThumbOffset(200.dp, 0f, 11.dp).value, 0.01f)
        val src = File("src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt").readText()
        assertTrue(src.contains("scrubberThumbOffset(maxWidth, fraction, 11.dp)"))
        assertTrue(src.contains("scrubberThumbOffset(maxWidth, posterFraction, 11.dp)"))
    }
    @Test fun e1At130SwitchE4OwnZeroBackE1Own() {
        val e1 = PlayerUiState(positionMs = 130_000, ownStartPositionMs = 0, bufferedMs = 200_000, durationMs = 1_440_000, firstFrameRendered = true, isPlaying = true)
        val e4 = seekResetForNewEpisode(e1, 0L)
        assertEquals(0L, e4.displayPositionMs); assertEquals(0L, e4.displayBufferedMs)
        assertFalse(e4.firstFrameRendered); assertTrue(e4.playWhenReady)
        val e4Own = seekResetForNewEpisode(e1, 45_000L)
        assertEquals(45_000L, e4Own.displayPositionMs)
        val backE1 = seekResetForNewEpisode(e4, 130_000L)
        assertEquals(130_000L, backE1.displayPositionMs)
    }
    @Test fun episodeSwitchAlwaysPlaysQualityKeepsPause() {
        assertTrue(loadPlayWhenReady(isQualitySwitch = false, controllerPlayWhenReady = false))
        assertFalse(loadPlayWhenReady(isQualitySwitch = true, controllerPlayWhenReady = false))
        assertTrue(loadPlayWhenReady(isQualitySwitch = true, controllerPlayWhenReady = null))
    }
    @Test fun iconTruthLoadingPausePlay() {
        assertEquals(HorizontalCentreIcon.LOADING, horizontalCentreIcon(false, true, false, true, true, false))
        assertEquals(HorizontalCentreIcon.PAUSE, horizontalCentreIcon(true, true, true, false, false, false))
        assertEquals(HorizontalCentreIcon.PLAY, horizontalCentreIcon(false, false, true, false, false, false))
    }
    @Test fun waitingLabelNeverBare() {
        assertEquals("Waiting for Wi-Fi · next", downloadWaitingLabel(1, true))
        assertEquals("Waiting · next", downloadWaitingLabel(1, false))
        assertEquals("Waiting · number 3", downloadWaitingLabel(3, false))
        assertEquals("Waiting · slot busy", downloadWaitingLabel(null, false))
    }
    @Test fun inlinePlayNoAutoRotateExpand() {
        val src = File("src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt").readText()
        assertTrue(src.contains("rotateToFullscreen = false"))
        assertFalse(src.contains("Rotate = shape only"))
    }
}
