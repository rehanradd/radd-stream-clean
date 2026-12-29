package com.raddstream.app.player

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The start budget (research rule 4.1): under two seconds the picture is the narration, past
 * two the viewer deserves a hint, past eight something to press, past sixty the attempt
 * itself is the problem. These are the policy's own boundaries, proved here with a fake
 * clock — no player, no surface, no device.
 */
class StartDeadlineTest {

    @Test
    fun `a fresh start is silent`() {
        assertEquals(StartDeadlineStage.SILENT, StartDeadline.stage(0, firstFrame = false))
        assertEquals(StartDeadlineStage.SILENT, StartDeadline.stage(1_999, firstFrame = false))
    }

    @Test
    fun `two seconds earns the soft hint`() {
        assertEquals(StartDeadlineStage.HINT, StartDeadline.stage(2_000, firstFrame = false))
        assertEquals(StartDeadlineStage.HINT, StartDeadline.stage(4_999, firstFrame = false))
    }

    @Test
    fun `five seconds earns the actions`() {
        assertEquals(StartDeadlineStage.ACTIONS, StartDeadline.stage(5_000, firstFrame = false))
        assertEquals(StartDeadlineStage.ACTIONS, StartDeadline.stage(89_999, firstFrame = false))
    }

    @Test
    fun `silent fallback runs to ninety seconds before give up`() {
        assertEquals(StartDeadlineStage.ACTIONS, StartDeadline.stage(10_000, firstFrame = false))
        assertEquals(StartDeadlineStage.GIVE_UP, StartDeadline.stage(90_000, firstFrame = false))
        assertEquals(StartDeadlineStage.GIVE_UP, StartDeadline.stage(120_000, firstFrame = false))
    }

    @Test
    fun `a first frame disarms the deadline at any age`() {
        assertEquals(StartDeadlineStage.SILENT, StartDeadline.stage(60_000, firstFrame = true))
        assertEquals(StartDeadlineStage.SILENT, StartDeadline.stage(0, firstFrame = true))
    }

    @Test
    fun `ready without a rendered frame is still before first frame`() {
        // P0-2: READY proves the pipeline can render, not that a frame
        // landed — a black READY copy must keep its deadlines armed.
        assertTrue(StartDeadline.beforeFirstFrame(renderedFirstFrame = false, Player.STATE_READY))
        assertTrue(StartDeadline.beforeFirstFrame(renderedFirstFrame = false, Player.STATE_BUFFERING))
        assertFalse(StartDeadline.beforeFirstFrame(renderedFirstFrame = true, Player.STATE_READY))
    }

    @Test
    fun `ready alone never proves a start, rendered frame does`() {
        // Lane4b: READY (even READY+playing, which the old ticker
        // arm accepted) is not a proven start for a video copy.
        assertFalse(StartDeadline.provenStart(
            renderedFirstFrame = false, Player.STATE_READY))
        assertFalse(StartDeadline.provenStart(
            renderedFirstFrame = false, Player.STATE_BUFFERING))
        assertTrue(StartDeadline.provenStart(
            renderedFirstFrame = true, Player.STATE_READY))
        assertTrue(StartDeadline.provenStart(
            renderedFirstFrame = true, Player.STATE_BUFFERING))
    }

    @Test
    fun `audio only and cast keep the ready exception only`() {
        assertTrue(StartDeadline.provenStart(
            renderedFirstFrame = false, Player.STATE_READY,
            knownAudioOnly = true))
        assertTrue(StartDeadline.provenStart(
            renderedFirstFrame = false, Player.STATE_READY,
            casting = true))
        assertFalse(StartDeadline.provenStart(
            renderedFirstFrame = false, Player.STATE_BUFFERING,
            knownAudioOnly = true))
        assertFalse(StartDeadline.provenStart(
            renderedFirstFrame = false, Player.STATE_IDLE,
            casting = true))
    }

    @Test
    fun `idle after an error does not rewind the phase`() {
        // P0-2: ExoPlayer drops to IDLE on error; a copy that rendered
        // and died mid-play is after-first-frame, whatever state says.
        assertFalse(StartDeadline.beforeFirstFrame(renderedFirstFrame = true, Player.STATE_IDLE))
        assertTrue(StartDeadline.beforeFirstFrame(renderedFirstFrame = false, Player.STATE_IDLE))
    }

    @Test
    fun `the stage the screen shows follows the phase and the elapsed time`() {
        val starting = PlayerUiState(connected = true, startElapsedMs = 3_000)
        assertEquals(StartDeadlineStage.HINT, starting.startDeadlineStage)

        val acting = PlayerUiState(connected = true, startElapsedMs = 6_000)
        assertEquals(StartDeadlineStage.ACTIONS, acting.startDeadlineStage)

        val late = PlayerUiState(connected = true, startElapsedMs = 95_000)
        assertEquals(StartDeadlineStage.GIVE_UP, late.startDeadlineStage)

        val playing = PlayerUiState(connected = true, isPlaying = true, startElapsedMs = 95_000)
        assertEquals(StartDeadlineStage.SILENT, playing.startDeadlineStage)

        val givenUp = PlayerUiState(connected = true, deadlineGiveUp = true, startElapsedMs = 95_000)
        assertEquals(StartDeadlineStage.GIVE_UP, givenUp.startDeadlineStage)
    }

    @Test
    fun `try another print walks the ranks after the one being tried`() {
        val bundle = PlaybackBundle(
            renditions = listOf(
                PlaybackRendition(rank = 1, playback = PlaybackInfo(playUrl = "https://example.invalid/h1", streamId = "h1")),
                PlaybackRendition(rank = 2, playback = PlaybackInfo(playUrl = "https://example.invalid/h2", streamId = "h2")),
                PlaybackRendition(rank = 3, playback = PlaybackInfo(playUrl = "https://example.invalid/h3", streamId = "h3")),
            ),
        )
        val first = bundle.renditions[0]
        val state = PlayerUiState(bundle = bundle, activeRendition = first)
        assertEquals("h2", state.nextPrintHandle)
        assertTrue(state.canTryAnotherPrint)

        val last = PlayerUiState(bundle = bundle, activeRendition = bundle.renditions[2])
        assertNull("the last rank has nothing ahead of it", last.nextPrintHandle)
    }

    @Test
    fun `a single print falls back to its own runner-ups`() {
        val bundle = PlaybackBundle(
            renditions = listOf(
                PlaybackRendition(
                    rank = 1,
                    playback = PlaybackInfo(playUrl = "https://example.invalid/h1", streamId = "h1", backupStreamIds = listOf("b1", "b2")),
                ),
            ),
        )
        val state = PlayerUiState(bundle = bundle, activeRendition = bundle.renditions[0])
        assertEquals("b1", state.nextPrintHandle)
    }

    @Test
    fun `no other print anywhere means no try-another button`() {
        val bundle = PlaybackBundle(
            renditions = listOf(
                PlaybackRendition(rank = 1, playback = PlaybackInfo(playUrl = "https://example.invalid/h1", streamId = "h1")),
            ),
        )
        val state = PlayerUiState(bundle = bundle, activeRendition = bundle.renditions[0])
        assertNull(state.nextPrintHandle)
        assertEquals(false, state.canTryAnotherPrint)

        val empty = PlayerUiState()
        assertNull(empty.nextPrintHandle)
    }

    @Test
    fun `the stall watchdog fires before the sixty second give-up`() {
        // Screenshot pass 3 (30 Nov 2026): a cold /api/v1/stream resolve
        // took 47.16 s live, so the twenty-second watchdog fired on a load
        // that would have played. Fifty seconds is the automatic failover
        // now — a slow resolve survives it and a truly hung one still
        // fails over before the sixty-second card, the last resort.
        assertEquals(9_000L, StartDeadline.START_WATCHDOG_MS)
        assertTrue(StartDeadline.START_WATCHDOG_MS < StartDeadline.GIVE_UP_AFTER_MS)
        assertEquals(StartDeadlineStage.ACTIONS, StartDeadline.stage(StartDeadline.START_WATCHDOG_MS, firstFrame = false))
    }

    @Test
    fun `the print sheet timing reads as seconds with one decimal`() {
        assertEquals("1.4 s", StartDeadline.formatSeconds(1_400))
        assertEquals("0.0 s", StartDeadline.formatSeconds(0))
        assertEquals("30.0 s", StartDeadline.formatSeconds(30_000))
    }

    @Test
    fun `the notice elapsed line appears only past ten seconds`() {
        // P-3: a normal 2–3 s start never grows a counter; the line counts
        // from the request, so a 12 s wait reads "12s".
        assertNull(StartDeadline.formatWaitElapsed("HD 720p", 0))
        assertNull(StartDeadline.formatWaitElapsed("HD 720p", 9_999))
        assertNull(StartDeadline.formatWaitElapsed("HD 720p", -500))
        assertEquals("10s", StartDeadline.formatWaitElapsed("HD 720p", 10_000))
        assertEquals("12s", StartDeadline.formatWaitElapsed("HD 720p", 12_499))
        assertEquals("12s", StartDeadline.formatWaitElapsed("HD 720p", 12_999))
        assertEquals("20s", StartDeadline.formatWaitElapsed("HD 720p", 20_000))
        assertEquals("12s", StartDeadline.formatWaitElapsed(null, 12_000))
        assertEquals("12s", StartDeadline.formatWaitElapsed("  ", 12_000))
    }

    // ── per-rung stall (3 Dec 2026, Doraemon) ──────────────────────────

    @Test
    fun `the per-rung stall budget is ten seconds inside the fifty-second watchdog`() {
        assertEquals(6_000L, StartDeadline.PER_RUNG_STALL_MS)
        assertTrue(StartDeadline.PER_RUNG_STALL_MS < StartDeadline.START_WATCHDOG_MS)
        assertTrue(StartDeadline.PER_RUNG_STALL_MS < StartDeadline.GIVE_UP_AFTER_MS)
    }

    @Test
    fun `a rung with no frame and nothing buffered is abandoned at ten seconds`() {
        assertTrue(StartDeadline.shouldAbandonRung(10_000, hasFirstFrame = false, bufferedMs = 0))
        assertTrue(StartDeadline.shouldAbandonRung(30_000, hasFirstFrame = false, bufferedMs = 0))
    }

    @Test
    fun `a rung is not abandoned before its ten seconds are up`() {
        assertFalse(StartDeadline.shouldAbandonRung(5_999, hasFirstFrame = false, bufferedMs = 0))
        assertFalse(StartDeadline.shouldAbandonRung(0, hasFirstFrame = false, bufferedMs = 0))
    }

    @Test
    fun `a first frame saves the rung at any age`() {
        assertFalse(StartDeadline.shouldAbandonRung(60_000, hasFirstFrame = true, bufferedMs = 0))
    }

    @Test
    fun `a rung that buffered anything is progressing, not stalled`() {
        // A slow-but-working load keeps the full fifty seconds — only a
        // rung that produced nothing is abandoned at ten.
        assertFalse(StartDeadline.shouldAbandonRung(10_000, hasFirstFrame = false, bufferedMs = 1))
        assertFalse(StartDeadline.shouldAbandonRung(30_000, hasFirstFrame = false, bufferedMs = 5_000))
    }

    @Test
    fun `known audio only needs no video group or viewer disabled video`() {
        // True audio-only copy: tracks known, no video group.
        assertTrue(StartDeadline.knownAudioOnly(
            trackGroupCount = 1, hasVideoGroup = false,
            videoDisabledByUser = false))
        // Viewer turned video off themselves: audio-only by choice,
        // even though a video group exists.
        assertTrue(StartDeadline.knownAudioOnly(
            trackGroupCount = 2, hasVideoGroup = true,
            videoDisabledByUser = true))
    }

    @Test
    fun `video group with none selected is unsupported video not audio only`() {
        // Audio playing, picture frozen/black: the video group is
        // there but no track was selected (unsupported codec). This
        // must stay a failed start so deadlines/failover fire.
        assertFalse(StartDeadline.knownAudioOnly(
            trackGroupCount = 2, hasVideoGroup = true,
            videoDisabledByUser = false))
    }

    @Test
    fun `empty track list proves no audio only`() {
        assertFalse(StartDeadline.knownAudioOnly(
            trackGroupCount = 0, hasVideoGroup = false,
            videoDisabledByUser = false))
        assertFalse(StartDeadline.knownAudioOnly(
            trackGroupCount = 0, hasVideoGroup = false,
            videoDisabledByUser = true))
    }

    @Test
    fun `ready playing without frame gets no watchdog extension`() {
        // Media flowing, picture never landed: extending only
        // delays failover to a copy that can render.
        assertEquals(0L, StartDeadline.watchdogExtensionMs(
            bufferedMs = 5_000L, extensionsUsed = 0,
            bytesTransferredInWindow = 1_000_000L,
            readyPlayingWithoutFrame = true))
    }

    @Test
    fun `progressing load before ready keeps watchdog extension`() {
        // Slow moov/manifest: bytes flowing, not READY yet — the
        // extension that saves slow-but-arriving copies stays.
        assertEquals(StartDeadline.START_WATCHDOG_MS,
            StartDeadline.watchdogExtensionMs(
                bufferedMs = 0L, extensionsUsed = 0,
                bytesTransferredInWindow = 1_000_000L,
                readyPlayingWithoutFrame = false))
        assertEquals(StartDeadline.START_WATCHDOG_MS,
            StartDeadline.watchdogExtensionMs(
                bufferedMs = 5_000L, extensionsUsed = 0))
    }

    @Test
    fun `paused load never abandons rung or fails watchdog`() {
        assertFalse(StartDeadline.shouldAbandonRung(60_000, false, 0, playWhenReady = false))
        assertTrue(StartDeadline.shouldAbandonRung(60_000, false, 0, playWhenReady = true))
        assertFalse(StartDeadline.shouldFailStartWatchdog(playWhenReady = false, renderedFirstFrame = false))
        assertTrue(StartDeadline.shouldFailStartWatchdog(playWhenReady = true, renderedFirstFrame = false))
        assertFalse(StartDeadline.shouldFailStartWatchdog(playWhenReady = true, renderedFirstFrame = true))
    }
}
