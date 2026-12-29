package com.raddstream.app.player

import com.raddstream.app.ui.screens.checkedAudioId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LightCacheTierTest {
    @Test fun lowTier() {
        assertTrue(DeviceTier.isLow(2L*1024*1024*1024, false, 34))
        assertTrue(DeviceTier.isLow(8L*1024*1024*1024, true, 34))
        assertFalse(DeviceTier.isLow(8L*1024*1024*1024, false, 34))
        assertEquals(24*1024*1024, PlayerBuffering.targetBufferBytes(false, lowTier = true))
        assertFalse(PlayerBuffering.prioritizeTime(false, lowTier = true))
    }
    @Test fun pendingCheckedFirst() {
        val s = PlayerUiState(pendingAudioId = "a1", selectedAudioId = "a0")
        assertEquals("a1", checkedAudioId(s))
    }
}
