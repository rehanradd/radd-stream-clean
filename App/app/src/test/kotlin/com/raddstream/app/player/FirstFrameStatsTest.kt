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

    @Test
    fun `rendered timestamp wins over ticker now`() {
        // Frame rendered at 4200, ticker noticed at 4390: the exact
        // render instant is the measurement, not the visit.
        assertEquals(4200L, firstFrameNowMs(true, 4200L, 4390L))
        assertEquals(3200L, tapToFirstFrameMs(1000L, firstFrameNowMs(true, 4200L, 4390L), 900L))
        // Audio-only/cast READY renders no frame: ticker instant.
        assertEquals(4390L, firstFrameNowMs(false, null, 4390L))
        assertEquals(4390L, firstFrameNowMs(false, 4200L, 4390L))
        // Rendered flag without a stamp falls back, never invents.
        assertEquals(4390L, firstFrameNowMs(true, null, 4390L))
    }

    @Test
    fun `first frame line kind and buffer ahead`() {
        assertEquals(
            "first_frame_ms=3171 kind=cold buffer_ahead_ms=42000",
            firstFrameLine(3171L, cold = true, bufferAheadMs = 42_000L),
        )
        assertEquals(
            "first_frame_ms=900 kind=reload buffer_ahead_ms=-1",
            firstFrameLine(900L, cold = false, bufferAheadMs = -1L),
        )
        assertEquals(
            "first_frame_ms=0 kind=cold buffer_ahead_ms=-1",
            firstFrameLine(-5L, cold = true, bufferAheadMs = -9L),
        )
    }
}
