package com.raddstream.app.player

import com.raddstream.app.network.PanelKnobs
import com.raddstream.app.network.models.PanelControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chor frozen frame (2 Jan 2027): audio/clock advancing, frame frozen,
 * first frame never rendered. The ladder must run without a first
 * frame, decoded metadata must not mask it, and every gate that means
 * "no frame should render now" must stay silent.
 */
class FrameFreezeWatchdogTest {

    private fun FrameFreezeWatchdog.tick(
        nowMs: Long,
        positionMs: Long,
        firstFrameSeen: Boolean = false,
        lastFrameMetadataAtMs: Long = 0L,
        ready: Boolean = true,
        playing: Boolean = true,
        videoExpected: Boolean = true,
        foreground: Boolean = true,
        screenOn: Boolean = true,
        surface: Boolean = true,
        decoderEnabled: Boolean = true,
    ): FrameFreezeAction = evaluate(
        playbackReady = ready,
        playing = playing,
        positionMs = positionMs,
        firstFrameSeen = firstFrameSeen,
        lastFrameMetadataAtMs = lastFrameMetadataAtMs,
        nowMs = nowMs,
        videoExpected = videoExpected,
        appForeground = foreground,
        screenOn = screenOn,
        videoSurfaceExpected = surface,
        decoderFallbackEnabled = decoderEnabled,
    )

    @Test
    fun `never-rendered copy rebinds at 4s then decoder then hop`() {
        val w = FrameFreezeWatchdog()
        // Metadata fresh every tick (stale surface): must not mask.
        assertEquals(FrameFreezeAction.NONE, w.tick(0, 10_000, lastFrameMetadataAtMs = 0))
        assertEquals(FrameFreezeAction.NONE, w.tick(3_999, 13_999, lastFrameMetadataAtMs = 3_999))
        assertEquals(
            FrameFreezeAction.REBIND_SURFACE,
            w.tick(4_000, 14_000, lastFrameMetadataAtMs = 4_000),
        )
        assertEquals(FrameFreezeAction.NONE, w.tick(7_999, 17_999, lastFrameMetadataAtMs = 7_999))
        assertEquals(
            FrameFreezeAction.REBUILD_DECODER,
            w.tick(8_000, 18_000, lastFrameMetadataAtMs = 8_000),
        )
        assertEquals(
            FrameFreezeAction.HOP_COPY,
            w.tick(12_000, 22_000, lastFrameMetadataAtMs = 12_000),
        )
    }

    @Test
    fun `decoder flag off skips rebuild straight to hop`() {
        val w = FrameFreezeWatchdog()
        w.tick(0, 0, decoderEnabled = false)
        assertEquals(
            FrameFreezeAction.REBIND_SURFACE,
            w.tick(4_000, 4_000, decoderEnabled = false),
        )
        assertEquals(
            FrameFreezeAction.HOP_COPY,
            w.tick(8_000, 8_000, decoderEnabled = false),
        )
    }

    @Test
    fun `panel flag absent defaults on and zero kills only decoder step`() {
        assertTrue(PanelKnobs.frameFreezeDecoderFallbackEnabled(PanelControl()))
        assertTrue(
            PanelKnobs.frameFreezeDecoderFallbackEnabled(
                PanelControl().apply { frameFreezeDecoderFallbackEnabled = 1 },
            ),
        )
        assertFalse(
            PanelKnobs.frameFreezeDecoderFallbackEnabled(
                PanelControl().apply { frameFreezeDecoderFallbackEnabled = 0 },
            ),
        )
    }

    @Test
    fun `gates never fire - paused buffering background screen-off audio-only`() {
        for (gate in listOf("paused", "buffering", "background", "screenOff", "audioOnly", "noSurface")) {
            val w = FrameFreezeWatchdog()
            fun t(now: Long, pos: Long) = w.tick(
                now, pos,
                playing = gate != "paused",
                ready = gate != "buffering",
                foreground = gate != "background",
                screenOn = gate != "screenOff",
                videoExpected = gate != "audioOnly",
                surface = gate != "noSurface",
            )
            assertEquals(gate, FrameFreezeAction.NONE, t(0, 0))
            assertEquals(gate, FrameFreezeAction.NONE, t(60_000, 60_000))
        }
    }

    @Test
    fun `clock not advancing is a stall not voice-without-video`() {
        val w = FrameFreezeWatchdog()
        w.tick(0, 10_000)
        assertEquals(FrameFreezeAction.NONE, w.tick(4_000, 10_500))
        assertEquals(FrameFreezeAction.NONE, w.tick(8_000, 11_000))
    }

    @Test
    fun `rendered frame recovers and resets ladder`() {
        val w = FrameFreezeWatchdog()
        w.tick(0, 0)
        assertEquals(FrameFreezeAction.REBIND_SURFACE, w.tick(4_000, 4_000))
        w.noteFrameProgress()
        // Healthy post-first-frame metadata: silent, ladder reset.
        assertEquals(
            FrameFreezeAction.NONE,
            w.tick(5_000, 5_000, firstFrameSeen = true, lastFrameMetadataAtMs = 5_000),
        )
        assertEquals(0, w.stageForTest())
    }

    @Test
    fun `post-first-frame stale metadata still ladders`() {
        val w = FrameFreezeWatchdog()
        assertEquals(
            FrameFreezeAction.NONE,
            w.tick(10_000, 10_000, firstFrameSeen = true, lastFrameMetadataAtMs = 5_000),
        )
        assertEquals(
            FrameFreezeAction.REBIND_SURFACE,
            w.tick(14_000, 14_000, firstFrameSeen = true, lastFrameMetadataAtMs = 5_000),
        )
    }

    @Test
    fun `seek restarts window but keeps spent stages`() {
        val w = FrameFreezeWatchdog()
        w.tick(0, 0)
        assertEquals(FrameFreezeAction.REBIND_SURFACE, w.tick(4_000, 4_000))
        w.noteSeek()
        assertEquals(FrameFreezeAction.NONE, w.tick(5_000, 60_000))
        assertEquals(
            FrameFreezeAction.REBUILD_DECODER,
            w.tick(9_000, 64_000),
        )
    }

    @Test
    fun `poster seed stands down after 4s proven playing advance`() {
        fun visible(advance: Long) = posterSeedVisible(
            posterUrl = "http://x/p.jpg",
            startPhase = StartPhase.NONE,
            isPlaying = true,
            isBuffering = false,
            autoWavePending = false,
            firstFrameRendered = false,
            playWhenReady = true,
            playingAdvanceMs = advance,
        )
        assertTrue(visible(0))
        assertTrue(visible(3_999))
        assertFalse(visible(4_000))
        assertEquals(0L, posterPlayingAdvanceMs(-1L, 50_000))
        assertEquals(4_000L, posterPlayingAdvanceMs(10_000, 14_000))
        assertEquals(0L, posterPlayingAdvanceMs(14_000, 10_000))
    }
}
