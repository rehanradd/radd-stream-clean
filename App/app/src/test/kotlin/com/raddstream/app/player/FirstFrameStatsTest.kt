package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstFrameStatsTest {

    @Test
    fun `tap instant counts resolve time route elapsed does not`() {
        // Play pressed at 1000, frame at 4500, route-open only 900.
        assertEquals(3500L, tapToFirstFrameMs(1000L, 4500L, 900L))
        assertEquals(900L, tapToFirstFrameMs(null, 4500L, 900L))
        assertEquals(900L, tapToFirstFrameMs(5000L, 4500L, 900L))
    }

    @Test
    fun `rolling window median p90 worst`() {
        var window = emptyList<Long>()
        for (ms in listOf(9000L, 2000L, 3000L, 2500L, 12000L)) {
            window = recordFirstFrame(window, ms)
        }
        val stats = firstFrameStats(window)!!
        assertEquals(5, stats.count)
        assertEquals(3000L, stats.medianMs)
        assertEquals(12000L, stats.p90Ms)
        assertEquals(12000L, stats.worstMs)
    }

    @Test
    fun `window caps and ignores negatives`() {
        var window = emptyList<Long>()
        repeat(30) { window = recordFirstFrame(window, it * 100L) }
        window = recordFirstFrame(window, -5L)
        assertEquals(FIRST_FRAME_WINDOW, window.size)
        assertEquals(1000L, window.first())
        assertNull(firstFrameStats(emptyList()))
    }
}
