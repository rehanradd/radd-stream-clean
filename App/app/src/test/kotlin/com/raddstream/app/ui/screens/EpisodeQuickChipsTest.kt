package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** MovieBox benchmark: episode chips read 01, 02, ... 12. */
class EpisodeQuickChipsTest {
    @Test fun chipLabelsZeroPadded() {
        assertEquals("01", episodeChipLabel(1))
        assertEquals("09", episodeChipLabel(9))
        assertEquals("12", episodeChipLabel(12))
        assertEquals("100", episodeChipLabel(100))
    }
}
