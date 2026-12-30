package com.raddstream.app.player

import com.raddstream.app.network.models.Playability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mid-play stall watchdog (9 Dec 2026, AirFlix §3 parity): after the
 * first frame, thirty seconds with no playhead advance fails the source
 * over to the next one, at the preserved position — and three consecutive
 * watchdog failovers with no progress between them hand off instead of
 * hopping forever. The service owns the gates this class cannot see
 * (first frame seen, not paused, no hop pending); these
 * tests pin the pure policy: the clock, the seek grace, and the cap.
 */
class MidPlayStallWatchdogTest {

    @Test
    fun `twelve seconds with no progress is a stall`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        assertFalse(subject.isStalled(11_999L))
        assertTrue(subject.isStalled(12_000L))
        assertTrue(subject.isStalled(60_000L))
    }

    @Test
    fun `no sighting yet is never a stall`() {
        val subject = MidPlayStallWatchdog()
        assertFalse(subject.isStalled(1_000_000L))
    }

    @Test
    fun `any playhead advance restarts the clock`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        assertFalse(subject.isStalled(11_000L))
        subject.noteProgress(13_000L, 20_000L)
        assertFalse(subject.isStalled(31_999L))
        assertTrue(subject.isStalled(32_000L))
    }

    @Test
    fun `a seek in flight suppresses the watchdog for the grace`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        // Thirty seconds frozen, but a seek started a second ago: the
        // playhead is about to jump, which is not a stall.
        subject.noteSeek(29_000L)
        assertFalse(subject.isStalled(30_000L))
        assertFalse(subject.isStalled(33_999L))
        // Fallback lane: stall budget runs from the seek (29 s),
        // grace expiry alone is not a stall.
        assertFalse(subject.isStalled(34_000L))
        assertTrue(subject.isStalled(41_000L))
    }

    @Test
    fun `a seek landing restarts the clock through progress`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        subject.noteSeek(29_000L)
        subject.noteProgress(300_000L, 29_500L)
        assertFalse(subject.isStalled(41_499L))
        assertTrue(subject.isStalled(41_500L))
    }

    @Test
    fun `three consecutive watchdog failovers are allowed, the fourth is not`() {
        val subject = MidPlayStallWatchdog()
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        assertFalse(subject.noteWatchdogFailover())
        assertEquals(4, subject.consecutiveFailoverCount())
    }

    @Test
    fun `any progress after a failover breaks the chain`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        // Playback recovered and the playhead moved: a fresh chain.
        subject.noteProgress(13_000L, 31_000L)
        assertEquals(0, subject.consecutiveFailoverCount())
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        assertFalse(subject.noteWatchdogFailover())
    }

    @Test
    fun `a new load restarts the clock but keeps the chain`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        // A hop onto a copy that stalls at once is the same chain, not a
        // fresh session — the clock restarts, the count survives.
        subject.resetProgress()
        assertFalse(subject.isStalled(1_000_000L))
        subject.noteProgress(12_000L, 40_000L)
        assertTrue(subject.isStalled(70_000L))
        assertTrue(subject.noteWatchdogFailover())
        assertFalse(subject.noteWatchdogFailover())
    }

    @Test
    fun `a new title resets the clock and the chain`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        assertTrue(subject.noteWatchdogFailover())
        assertFalse(subject.noteWatchdogFailover())
        subject.resetSession()
        assertFalse(subject.isStalled(1_000_000L))
        assertEquals(0, subject.consecutiveFailoverCount())
        assertTrue(subject.noteWatchdogFailover())
    }

    @Test
    fun `a long pause does not stall on resume`() {
        val subject = MidPlayStallWatchdog()
        subject.noteProgress(12_000L, 0L)
        subject.notePaused(10_000L)
        assertFalse(subject.isStalled(1_000_000L))
        subject.noteResumed(1_000_000L)
        assertFalse(subject.isStalled(1_001_999L))
        assertTrue(subject.isStalled(1_002_000L))
    }

    @Test
    fun `voice without video freezes only when video is expected`() {
        // Video expected, frame clock stale 4 s while playing: freeze.
        assertTrue(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = 5_000L,
            ),
        )
        // Audio-only (video disabled by the viewer, or no video
        // group): no frame will ever render, so the same stale
        // clock is the chosen mode working — never a freeze, at
        // any age. This is the flaw that killed audio-only ~4 s in.
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = 5_000L,
                videoExpected = false,
            ),
        )
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = 3_600_000L,
                videoExpected = false,
            ),
        )
        // The gates around it are unchanged.
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = false, playing = true,
                lastFrameAtMs = 1_000L, nowMs = 9_000L,
            ),
        )
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = false,
                lastFrameAtMs = 1_000L, nowMs = 9_000L,
            ),
        )
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 0L, nowMs = 9_000L,
            ),
        )
    }

    @Test
    fun `voice freeze never fires in background screen off or without a surface`() {
        // Background / screen-off listening: audio plays on with no
        // surface presenting frames, so the frame clock goes stale
        // by design. Each gate alone must close the freeze at any
        // age — healthy background audio is never failed over.
        val hourStale = 3_600_000L
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = hourStale,
                appForeground = false,
            ),
        )
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = hourStale,
                screenOn = false,
            ),
        )
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = hourStale,
                videoSurfaceExpected = false,
            ),
        )
        // All closed together (screen off in a pocket): same.
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = hourStale,
                appForeground = false, screenOn = false,
                videoSurfaceExpected = false,
            ),
        )
    }

    @Test
    fun `voice freeze still fires foreground screen on with a surface`() {
        // The real freeze is unchanged: foreground (picture-in-
        // picture counts — its surface is on screen), screen on,
        // surface attached, video expected, frame clock stale 4 s
        // while playing.
        assertTrue(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = 5_000L,
                videoExpected = true, appForeground = true,
                screenOn = true, videoSurfaceExpected = true,
            ),
        )
        // And not before the threshold, gates open or not.
        assertFalse(
            voiceWithoutVideoFreeze(
                firstFrameSeen = true, playing = true,
                lastFrameAtMs = 1_000L, nowMs = 4_999L,
                videoExpected = true, appForeground = true,
                screenOn = true, videoSurfaceExpected = true,
            ),
        )
    }

    @Test
    fun `service gates voice freeze on known audio only`() {
        // Source pin (same style as other lane tests): the service
        // must feed the freeze check the knownAudioOnly truth and
        // refresh the frame clock while audio-only, so re-enabling
        // video gets the full freeze window.
        val root = listOf(
            java.io.File("src/main/kotlin/com/raddstream/app/player"),
            java.io.File("App/app/src/main/kotlin/com/raddstream/app/player"),
        ).first { it.exists() }
        val src = java.io.File(root, "PlaybackService.kt").readText()
        assertTrue(src.contains("videoExpected = videoExpected"))
        assertTrue(src.contains("if (!videoExpected) lastVideoFrameAtMs = nowMs"))
        assertTrue(
            src.contains(
                "disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)",
            ),
        )
    }

    @Test
    fun `service wires real foreground screen and surface truth into voice freeze`() {
        // Source pin: the gate in voiceWithoutVideoFreeze is only
        // as real as what the service feeds it — screen on from
        // PowerManager, surface visible while PiP is active or an
        // activity is started, and the frame clock refreshed while
        // gated off so returning to the foreground gets the full
        // freeze window instead of an instant failover.
        val root = listOf(
            java.io.File("src/main/kotlin/com/raddstream/app/player"),
            java.io.File("App/app/src/main/kotlin/com/raddstream/app/player"),
        ).first { it.exists() }
        val src = java.io.File(root, "PlaybackService.kt").readText()
        assertTrue(
            src.contains(
                "getSystemService(PowerManager::class.java)\n" +
                    "            ?.isInteractive ?: true",
            ),
        )
        assertTrue(
            src.contains(
                "val surfaceVisible = PipModeState.inPip.value ||\n" +
                    "            AppForegroundState.foreground.value",
            ),
        )
        assertTrue(
            src.contains(
                "if (!screenOn || !surfaceVisible) lastVideoFrameAtMs = nowMs",
            ),
        )
        assertTrue(src.contains("appForeground = surfaceVisible"))
        assertTrue(src.contains("screenOn = screenOn"))
        assertTrue(src.contains("videoSurfaceExpected = surfaceVisible"))
        // The playhead stall watchdog stays ungated: a playhead
        // that truly stops in the background still fails over.
        assertTrue(
            src.contains(
                "if (!voiceFreeze && !midPlayWatchdog.isStalled(nowMs)) return",
            ),
        )
    }

    // ── the machine side: a stall hops, never retries the same address ──

    private fun rung(
        rank: Int,
        handle: String,
        backups: List<String> = emptyList(),
    ) = PlaybackRendition(
        rank = rank,
        releaseId = 7,
        print = PrintInfo(label = "Title"),
        playback = PlaybackInfo(
            playUrl = "http://127.0.0.1:8080/api/v1/stream?id=$handle",
            streamId = handle,
            label = "Fast direct",
            kind = "direct",
            playabilityWire = Playability.STREAM.wire,
            resumable = true,
            backupStreamIds = backups,
        ),
    )

    private fun machine(vararg renditions: PlaybackRendition) = FailoverStateMachine(
        renditions.toList(), PlaybackFailurePolicy(retrySame = 1, maxRanks = 3, backoffMs = 500),
    )

    @Test
    fun `a stall hops straight to the runner-up, skipping the same-address retry`() {
        // A stalled address will not heal by re-pressing it: the machine
        // must hop at once, exactly as it does for a dead handle — unlike
        // an ordinary mid-play error, which spends retry_same first.
        val subject = machine(
            rung(1, "h-a", backups = listOf("b-a1")),
            rung(2, "h-b"),
        )
        assertEquals(0, subject.selectInitial())
        val hop = subject.onFailure("No playback progress for 30 seconds", isStall = true)
        hop as FailoverDecision.AdvanceBackup
        assertEquals("b-a1", hop.streamId)
    }

    @Test
    fun `a stall with no runner-up steps down a rank`() {
        val subject = machine(rung(1, "h-a"), rung(2, "h-b"))
        assertEquals(0, subject.selectInitial())
        val step = subject.onFailure("No playback progress for 30 seconds", isStall = true)
        step as FailoverDecision.Advance
        assertEquals(1, step.index)
    }

    @Test
    fun `a stall on the last copy hands off, never retries`() {
        val subject = machine(rung(1, "h-a"))
        assertEquals(0, subject.selectInitial())
        val decision = subject.onFailure("No playback progress for 30 seconds", isStall = true)
        decision as FailoverDecision.Handoff
        assertEquals(HandoffWhy.NO_CANDIDATE_LEFT, decision.why)
    }

    @Test
    fun `an ordinary mid-play error still retries the same address first`() {
        // The stall flag must not change the ordinary path: a mid-play
        // blip is worth one same-file retry, a stall is not.
        val subject = machine(
            rung(1, "h-a", backups = listOf("b-a1")),
            rung(2, "h-b"),
        )
        assertEquals(0, subject.selectInitial())
        assertTrue(subject.onFailure("HTTP 504") is FailoverDecision.RetrySame)
    }

    @Test
    fun `a stalled kept copy still falls back to the live link`() {
        // The S5 exception survives the stall flag: a kept copy that
        // stalls retries "the same rendition", which loads the live
        // redirector URL the copy stood in for — not another hop.
        val subject = machine(rung(1, "h-a", backups = listOf("b-a1")))
        assertEquals(0, subject.selectInitial())
        val retry = subject.onFailure(
            "No playback progress for 30 seconds",
            isStall = true,
            isLocalCopyAttempt = true,
        )
        assertTrue(retry is FailoverDecision.RetrySame)
    }
}
