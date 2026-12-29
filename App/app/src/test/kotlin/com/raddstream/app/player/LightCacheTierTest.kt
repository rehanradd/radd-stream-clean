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
    @Test fun tiersAndIntroCap() {
        assertEquals(RamTier.LOW, DeviceTier.tier(2L*1024*1024*1024, false, 34))
        assertEquals(RamTier.MID, DeviceTier.tier(4L*1024*1024*1024, false, 34))
        assertEquals(RamTier.HIGH, DeviceTier.tier(8L*1024*1024*1024, false, 34))
        assertEquals(480, DeviceTier.defaults(RamTier.LOW).autoQualityCeiling)
        assertEquals(4L*1024*1024, DeviceTier.defaults(RamTier.LOW).preloadIntroBytes)
        assertEquals(120_000L, BingePreloader.INTRO_MAX_MS)
    }
    @Test fun posterCapFixedPerTierAndUnknownRamIsMid() {
        // P0 RAM: fixed poster caps, never percent-of-heap/uncapped.
        assertEquals(24L*1024*1024, DeviceTier.defaults(RamTier.LOW).posterMemoryCapBytes)
        assertEquals(32L*1024*1024, DeviceTier.defaults(RamTier.MID).posterMemoryCapBytes)
        assertEquals(48L*1024*1024, DeviceTier.defaults(RamTier.HIGH).posterMemoryCapBytes)
        assertEquals(RamTier.MID, DeviceTier.tier(0L, false, 34))
        assertEquals(RamTier.MID, DeviceTier.tier(5L*1024*1024*1024, false, 34))
    }
    @Test fun pendingCheckedFirst() {
        val s = PlayerUiState(pendingAudioId = "a1", selectedAudioId = "a0")
        assertEquals("a1", checkedAudioId(s))
    }
}
