package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaRailAutoAdvanceTest {
    @Test
    fun nextIndexMovesOneCardAndLoops() {
        assertEquals(1, nextRailAutoIndex(0, 10))
        assertEquals(7, nextRailAutoIndex(6, 10))
        assertEquals(0, nextRailAutoIndex(7, 10))
        assertEquals(0, nextRailAutoIndex(0, 3))
    }
}
