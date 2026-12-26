package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekTimingTest {

    private fun arm(
        seq: Int = 3,
        requestElapsedMs: Long = 10_000L,
        fromMs: Long = 32_000L,
        targetMs: Long = 330_000L,
        rawBufferedPositionMs: Long = 95_000L,
        playWhenReady: Boolean = false,
        path: SeekPath? = null,
    ): SeekArm = newSeekArm(
        seq = seq,
        requestElapsedMs = requestElapsedMs,
        fromMs = fromMs,
        targetMs = targetMs,
        rawBufferedPositionMs = rawBufferedPositionMs,
        playWhenReady = playWhenReady,
    ).copy(path = path)

    @Test
    fun `classify in out boundary and unknown`() {
        assertEquals(true, classifySeek(50_000L, 95_000L))
        assertEquals(false, classifySeek(330_000L, 95_000L))
        // Exactly one second inside the edge still counts as in-buffer.
        assertEquals(true, classifySeek(94_000L, 95_000L))
        assertEquals(false, classifySeek(94_001L, 95_000L))
        // An unreported edge is unknown, never a fake zero buffer.
        assertNull(classifySeek(50_000L, 0L))
        assertNull(classifySeek(50_000L, -1L))
    }

    @Test
    fun `arm captures edge ahead and class from raw readings`() {
        val known = arm()
        assertEquals(95_000L, known.bufferedEdgeMs)
        assertEquals(63_000L, known.bufferAheadMs)
        assertEquals(false, known.inBuffer)

        val unknown = arm(rawBufferedPositionMs = 0L)
        assertEquals(-1L, unknown.bufferedEdgeMs)
        assertEquals(-1L, unknown.bufferAheadMs)
        assertNull(unknown.inBuffer)

        val inBuffer = arm(targetMs = 42_000L)
        assertEquals(true, inBuffer.inBuffer)
        assertEquals(63_000L, inBuffer.bufferAheadMs)
    }

    @Test
    fun `landed window paused playing backward and not ready`() {
        val seek = arm()
        // Paused exact landing.
        assertTrue(seekLanded(seek, 330_000L, ready = true))
        assertTrue(seekLanded(seek, 328_000L, ready = true))
        assertFalse(seekLanded(seek, 327_999L, ready = true))
        // Playing overshoot inside five seconds still landed.
        assertTrue(seekLanded(seek, 334_000L, ready = true))
        assertTrue(seekLanded(seek, 335_000L, ready = true))
        // Backward seek not yet landed: playhead still far past target.
        val back = arm(fromMs = 330_000L, targetMs = 30_000L)
        assertFalse(seekLanded(back, 60_000L, ready = true))
        assertTrue(seekLanded(back, 30_412L, ready = true))
        // Buffering reports the requested target; it is not a landing.
        assertFalse(seekLanded(seek, 330_000L, ready = false))
    }

    @Test
    fun `request line exact format and unknown edge`() {
        assertEquals(
            "seek_request seq=3 from_ms=32000 target_ms=330000" +
                " buffered_edge_ms=95000 buffer_ahead_ms=63000" +
                " in_buffer=0 play_when_ready=0",
            seekRequestLine(arm()),
        )
        assertEquals(
            "seek_request seq=4 from_ms=32000 target_ms=42000" +
                " buffered_edge_ms=95000 buffer_ahead_ms=63000" +
                " in_buffer=1 play_when_ready=1",
            seekRequestLine(arm(seq = 4, targetMs = 42_000L, playWhenReady = true)),
        )
        assertEquals(
            "seek_request seq=5 from_ms=32000 target_ms=330000" +
                " buffered_edge_ms=-1 buffer_ahead_ms=-1" +
                " in_buffer=unknown play_when_ready=0",
            seekRequestLine(arm(seq = 5, rawBufferedPositionMs = 0L)),
        )
    }

    @Test
    fun `landed line exact format path via and clamps`() {
        assertEquals(
            "seek_landed seq=3 latency_ms=1840 target_ms=330000" +
                " position_ms=330412 buffered_edge_ms=402000" +
                " buffer_ahead_ms=71588 path=direct via=ready",
            seekLandedLine(
                arm(path = SeekPath.DIRECT),
                landedElapsedMs = 11_840L,
                positionMs = 330_412L,
                bufferedEdgeMs = 402_000L,
                via = "ready",
            ),
        )
        // Unknown edge and unstamped path stay honest; latency and
        // position never go negative; an unknown via names nothing.
        assertEquals(
            "seek_landed seq=3 latency_ms=0 target_ms=330000" +
                " position_ms=0 buffered_edge_ms=-1" +
                " buffer_ahead_ms=-1 path=unknown via=unknown",
            seekLandedLine(
                arm(),
                landedElapsedMs = 9_000L,
                positionMs = -5L,
                bufferedEdgeMs = 0L,
                via = "somewhere",
            ),
        )
        assertEquals("unseekable_inbuffer", SeekPath.UNSEEKABLE_INBUFFER.logName)
        assertEquals("seek_reload", SeekPath.SEEK_RELOAD.logName)
        assertEquals("print_hop", SeekPath.PRINT_HOP.logName)
        assertEquals("staged", SeekPath.STAGED.logName)
    }

    @Test
    fun `superseded timeout and start-at lines`() {
        assertEquals("seek_superseded seq=3 by_seq=4", seekSupersededLine(3, 4))
        assertEquals(
            "seek_timeout seq=3 target_ms=330000 after_ms=30000",
            seekTimeoutLine(arm(), afterMs = 30_000L),
        )
        assertEquals(
            "seek_timeout seq=3 target_ms=330000 after_ms=0",
            seekTimeoutLine(arm(), afterMs = -1L),
        )
        assertEquals("start_at_request target_ms=120000", startAtRequestLine(120_000L))
        assertEquals("start_at_request target_ms=0", startAtRequestLine(-1L))
    }

    @Test
    fun `timeout boundary`() {
        val seek = arm(requestElapsedMs = 10_000L)
        assertFalse(isSeekTimeout(seek, 39_999L))
        assertTrue(isSeekTimeout(seek, 40_000L))
        assertTrue(isSeekTimeout(seek, 55_000L))
        assertFalse(isSeekTimeout(seek, 5_000L))
    }

    @Test
    fun `buffer ahead helper unknown and clamp`() {
        assertEquals(-1L, seekBufferedEdgeMs(0L))
        assertEquals(-1L, seekBufferedEdgeMs(-9L))
        assertEquals(95_000L, seekBufferedEdgeMs(95_000L))
        assertEquals(63_000L, bufferAheadMs(95_000L, 32_000L))
        assertEquals(0L, bufferAheadMs(95_000L, 120_000L))
        assertEquals(-1L, bufferAheadMs(-1L, 32_000L))
        assertEquals(-1L, bufferAheadMs(0L, 32_000L))
    }
}
