package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Loop100MegaPlayerCoreTest {
    @Test fun aspectCycleCoversFitStretchCrop100() {
        assertEquals(AspectMode.ZOOM, AspectMode.nextOf(AspectMode.FIT))
        assertEquals(AspectMode.FILL, AspectMode.nextOf(AspectMode.ZOOM))
        assertEquals(AspectMode.FIXED_WIDTH, AspectMode.nextOf(AspectMode.FILL))
        assertEquals(AspectMode.FIXED_HEIGHT, AspectMode.nextOf(AspectMode.FIXED_WIDTH))
        assertEquals(AspectMode.FIT, AspectMode.nextOf(AspectMode.FIXED_HEIGHT))
        assertEquals(listOf("Whole picture", "Crop", "Stretch", "Fill width", "Fill height"),
            AspectMode.entries.map { it.label })
    }

    @Test fun hindiThenUrduThenEnglish() {
        val rows = listOf(
            AudioTrackRow(id = "en", language = "eng"),
            AudioTrackRow(id = "ja", language = "jpn"),
        )
        assertEquals("en", AudioTrackPolicy.pickPreferred(rows, "Hindi", "Urdu"))
        val urdu = rows + AudioTrackRow(id = "ur", language = "urd")
        assertEquals("ur", AudioTrackPolicy.pickPreferred(urdu, "Hindi", "Urdu"))
    }

    @Test fun volumeGestureReaches200Capped() {
        val split = AudioBoostUi.splitGain(1f, 2f)
        assertEquals(2f, split.playerGain * split.dspGain, 0.001f)
        val capped = AudioBoostUi.splitGain(2f, 2f)
        assertTrue(capped.playerGain * capped.dspGain <= 2.001f)
    }

    @Test fun speedPersistsInSessionStoreClamped() {
        val store = PlayerSessionStore()
        store.setPlaybackSpeed(2.5f)
        assertEquals(2.5f, store.playbackSpeed.value, 0.001f)
        store.setPlaybackSpeed(99f)
        assertEquals(4f, store.playbackSpeed.value, 0.001f)
        store.setPlaybackSpeed(0f)
        assertEquals(0.25f, store.playbackSpeed.value, 0.001f)
    }

    @Test fun pipModeCallbackPublishes() {
        PipModeState.onModeChanged(true)
        assertTrue(PipModeState.inPip.value)
        PipModeState.onModeChanged(false)
        assertTrue(!PipModeState.inPip.value)
    }
}
