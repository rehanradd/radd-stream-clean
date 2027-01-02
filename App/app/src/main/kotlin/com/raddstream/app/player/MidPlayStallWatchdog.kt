package com.raddstream.app.player

/**
 * The mid-play stall watchdog (9 Dec 2026, AirFlix §3 parity): after the
 * first frame has landed, thirty seconds with no playback progress — the
 * playhead does not advance — and the source is abandoned for the next
 * one, exactly as a player error would abandon it. AirFlix runs the same
 * rule (`SOURCE_STALL_TIMEOUT_MS = 30_000`, a 250 ms ticker that fails the
 * source with "No playback progress for 30 seconds"); ours watched only
 * the start until now — [StartDeadline.START_WATCHDOG_MS] (50 s, no first
 * frame) and [StartDeadline.PER_RUNG_STALL_MS] (10 s, no first frame, nothing
 * buffered) — and both are disarmed by the first frame, so a copy that
 * renders one frame and then never moves sat on the buffering spinner
 * forever, with no error and no failover. A stall that never ends never
 * closed, so the [StallStepDown] counter never counted it either.
 *
 * Pure, like [StallStepDown]: the clock is the caller's
 * ([SystemClock.elapsedRealtime] in the service), passed in as [nowMs], so
 * a JVM test can run the whole thirty seconds without waiting for it.
 * The service owns the gates the policy cannot see — first frame seen,
 * playing/buffering (not paused), no hop pending — and feeds
 * this class only the playhead and the seek events.
 *
 * WHY POSITION ONLY: the playhead not advancing is the symptom the viewer
 * sees, and it is the whole rule AirFlix runs. Buffered bytes growing
 * while the playhead sits still is a copy the player cannot render, not
 * progress — it still fails over.
 *
 * WHY THE CAP: a ladder of stalled copies must not hop forever. Three
 * consecutive watchdog failovers with no progress between them — no
 * position advance at all — and the session hands off as
 * [HandoffWhy.STALLED] with a plain message, instead of a fourth hop.
 * Any real progress breaks the chain: [noteProgress] clears the count the
 * moment the playhead moves again, so a copy that plays for ten minutes
 * and then stalls starts a fresh count, not a spent one.
 */
class MidPlayStallWatchdog(
    private val stallTimeoutMs: Long = STALL_TIMEOUT_MS,
    private val maxWatchdogFailovers: Int = MAX_WATCHDOG_FAILOVERS,
    private val seekGraceMs: Long = SEEK_GRACE_MS,
) {

    init {
        require(stallTimeoutMs > 0L) { "stallTimeoutMs must be > 0" }
        require(maxWatchdogFailovers >= 1) { "maxWatchdogFailovers must be >= 1" }
        require(seekGraceMs >= 0L) { "seekGraceMs must be >= 0" }
    }

    private var lastPositionMs: Long = -1L
    private var lastProgressAtMs: Long = -1L
    private var lastSeekAtMs: Long = -1L
    private var consecutiveFailovers: Int = 0
    private var pausedSinceMs: Long = -1L
    private var seekLandingPending: Boolean = false

    /**
     * The playhead, as the service's tick sees it. A move — either
     * direction; a seek landing and a loop both move it — restarts the
     * stall clock. Only forward playback clears the consecutive-
     * failover count: a seek landing proves nothing about the copy.
     * The first
     * sighting only starts the clock; it is not a move.
     */
    fun noteProgress(positionMs: Long, nowMs: Long) {
        if (lastPositionMs < 0L) {
            lastPositionMs = positionMs
            lastProgressAtMs = nowMs
            return
        }
        // Fallback lane: 1 ms jitter is not progress. A meaningful
        // move (>= MIN_PROGRESS_MS cumulative, either direction)
        // restarts the clock; small moves accumulate against the
        // unmoved anchor until they are real.
        // Batch D: only forward playback breaks the failover
        // chain. A seek landing or a rewind moves the playhead
        // without proving the copy can play, so it restarts the
        // clock but keeps the chain; the next forward move past
        // the landing is the recovery that clears it.
        if (kotlin.math.abs(positionMs - lastPositionMs) >= MIN_PROGRESS_MS) {
            val forward = positionMs > lastPositionMs
            lastPositionMs = positionMs
            lastProgressAtMs = nowMs
            if (seekLandingPending) {
                seekLandingPending = false
            } else if (forward) {
                consecutiveFailovers = 0
            }
        }
    }

    /** Pause starts: wall-clock time from here must not spend the stall budget. */
    fun notePaused(nowMs: Long) {
        if (pausedSinceMs < 0L) pausedSinceMs = nowMs
    }

    /** Resume: shift progress/seek stamps by the paused span. */
    fun noteResumed(nowMs: Long) {
        if (pausedSinceMs < 0L) return
        val pausedFor = (nowMs - pausedSinceMs).coerceAtLeast(0L)
        if (lastProgressAtMs >= 0L) lastProgressAtMs += pausedFor
        if (lastSeekAtMs >= 0L) lastSeekAtMs += pausedFor
        pausedSinceMs = -1L
    }

    /** A seek was requested: the playhead is about to jump, which is not a stall. */
    fun noteSeek(nowMs: Long) {
        lastSeekAtMs = nowMs
        seekLandingPending = true
        // Fallback lane: the stall budget runs from the seek, not
        // the pre-seek frame — grace expiry alone must not trip
        // the watchdog the moment a slow seek passes 5 s.
        if (lastProgressAtMs >= 0L && nowMs > lastProgressAtMs) {
            lastProgressAtMs = nowMs
        }
    }

    /**
     * True when the playhead has not moved for the whole timeout, and no
     * seek is in flight. False before the first sighting — nothing has
     * been watched yet — and inside the seek grace, so a seek that has
     * not landed yet never trips the watchdog.
     */
    fun isStalled(nowMs: Long): Boolean {
        if (pausedSinceMs >= 0L) return false
        if (lastProgressAtMs < 0L) return false
        if (lastSeekAtMs >= 0L && nowMs - lastSeekAtMs < seekGraceMs) return false
        return nowMs - lastProgressAtMs >= stallTimeoutMs
    }

    /**
     * A watchdog failover just fired. Returns true when the cap still
     * allows it — the first [MAX_WATCHDOG_FAILOVERS] consecutive
     * failovers — and false when the cap is reached and the session must
     * hand off instead of hopping again.
     */
    fun noteWatchdogFailover(): Boolean {
        consecutiveFailovers += 1
        return consecutiveFailovers <= maxWatchdogFailovers
    }

    /** How many consecutive watchdog failovers have fired without progress. */
    fun consecutiveFailoverCount(): Int = consecutiveFailovers

    /**
     * A new load: the stall clock restarts from the load's first sighting,
     * but the consecutive count survives — a hop onto a copy that stalls
     * at once is the same chain, not a fresh session.
     */
    fun resetProgress() {
        lastPositionMs = -1L
        lastProgressAtMs = -1L
        lastSeekAtMs = -1L
        pausedSinceMs = -1L
        seekLandingPending = false
    }

    /** A new title: the clock and the consecutive count both start over. */
    fun resetSession() {
        resetProgress()
        consecutiveFailovers = 0
    }

    companion object {
        /** No playhead advance for this long, while playing/buffering, is a stall. */
        const val STALL_TIMEOUT_MS = 10_000L // 3791: faster next-print failover (was 30s)

        /** Consecutive watchdog failovers per play session before the handoff. */
        const val MAX_WATCHDOG_FAILOVERS = 3

        /** A seek in flight suppresses the watchdog for this long after it starts. */
        const val SEEK_GRACE_MS = 5_000L

        /** Smallest cumulative playhead move that counts as progress. */
        const val MIN_PROGRESS_MS = 500L
    }
}

/**
 * Slow-copy stall tracker (Chor, 2 Jan 2027): the copy renders a
 * blurred first frame, plays a few seconds, stalls, plays a few
 * seconds — every brief advance restarts the 10 s no-progress
 * watchdog and clears its failover chain, and the Auto stall
 * step-down never counts under a manual Smooth/Exact pick
 * (director disabled), so a 256 KB/s copy feeding a hungrier
 * variant sat stall-cycling with no hop and no Exact fail words.
 * Bytes moving is not sustaining: this tracker counts BUFFERING
 * time itself. One stall of [SINGLE_STALL_MS], or
 * [CUMULATIVE_STALL_MS] of buffering inside [WINDOW_MS], with the
 * cushion still under the sustaining threshold, is a copy that
 * cannot feed the variant — hop to the next copy (Exact: same
 * band only, via the service's manual hold; Smooth: next copy,
 * then lower under the cap). A healthy cushion, a seek landing,
 * or a pause never counts. Pure; the service feeds its 2 s tick.
 */
class SlowCopyStallTracker {
    private var bufferingSinceMs: Long = -1L
    private var lastTickMs: Long = -1L
    private var suppressUntilMs: Long = -1L
    private val stallSpans = ArrayDeque<Pair<Long, Long>>()

    /** A seek landing buffers by design; give it its grace. */
    fun noteSeek(nowMs: Long) {
        suppressUntilMs = nowMs + SEEK_SUPPRESS_MS
        bufferingSinceMs = -1L
        lastTickMs = nowMs
    }

    /** New load / new title: this copy starts with a clean count. */
    fun reset() {
        bufferingSinceMs = -1L
        lastTickMs = -1L
        suppressUntilMs = -1L
        stallSpans.clear()
    }

    /**
     * One service tick. Returns true once when the hop is due;
     * firing clears the count and suppresses re-fire for
     * [REFIRE_SUPPRESS_MS] so a hop that finds no next copy hands
     * off once instead of looping every tick.
     */
    fun noteTick(nowMs: Long, buffering: Boolean, bufferedAheadMs: Long): Boolean {
        val tickMs = if (lastTickMs < 0L) 0L
            else (nowMs - lastTickMs).coerceIn(0L, MAX_TICK_MS)
        lastTickMs = nowMs
        if (nowMs < suppressUntilMs) {
            bufferingSinceMs = -1L
            return false
        }
        if (!buffering) {
            bufferingSinceMs = -1L
            return false
        }
        if (bufferingSinceMs < 0L) bufferingSinceMs = nowMs
        if (tickMs > 0L) stallSpans.addLast(nowMs - tickMs to nowMs)
        while (stallSpans.isNotEmpty() &&
            nowMs - stallSpans.first().second > WINDOW_MS
        ) stallSpans.removeFirst()
        val singleMs = nowMs - bufferingSinceMs
        val cumulativeMs = stallSpans.sumOf { it.second - it.first }
        // Cushion gate only for cumulative: continuous BUFFERING
        // >=6s hops even if bufferedPosition claims >=6s ahead
        // (one track buffered, video starved/black).
        if (singleMs < SINGLE_STALL_MS &&
            (bufferedAheadMs >= StartDeadline.SUSTAINING_BUFFER_MS ||
                cumulativeMs < CUMULATIVE_STALL_MS)) {
            return false
        }
        reset()
        suppressUntilMs = nowMs + REFIRE_SUPPRESS_MS
        lastTickMs = nowMs
        return true
    }

    companion object {
        /** One continuous rebuffer this long = copy cannot feed it. */
        const val SINGLE_STALL_MS = 6_000L

        /** Stall-cycle total inside the window that hops the copy. */
        const val CUMULATIVE_STALL_MS = 10_000L
        const val WINDOW_MS = 45_000L
        const val SEEK_SUPPRESS_MS = 8_000L
        const val REFIRE_SUPPRESS_MS = 30_000L

        /** Ticker is 2 s; a longer gap (pause/background) is not
         *  all buffering time this copy caused. */
        const val MAX_TICK_MS = 3_000L
    }
}

/**
 * Voice-without-video: audio clock advances, no video frame renders.
 * Pure. [videoExpected] is false only for known audio-only playback
 * ([StartDeadline.knownAudioOnly]: no video group at all, or the
 * viewer disabled video for audio-only mode) — no frame will ever
 * render there, so a stale frame clock is the chosen mode working,
 * not a freeze, and must never fail the copy over. A video group
 * with no selected track (unsupported/failed video) still expects
 * video, so it still freezes here. The playhead stall watchdog
 * above is separate and still guards audio-only playback.
 *
 * BACKGROUND GATE: a stale frame clock is only a freeze when a frame
 * should be rendering right now. Background / screen-off listening
 * is a chosen mode too: the service keeps playing audio with no
 * video surface attached (or the display off), so no frame renders
 * by design and the frame clock goes stale while healthy audio
 * plays. Firing there fails over / hands off healthy background
 * playback seconds after the viewer leaves. So the caller must
 * also prove [appForeground] (activity visible — picture-in-picture
 * counts, its surface is on screen), [screenOn], and
 * [videoSurfaceExpected] (a video surface is attached and should
 * be presenting frames). Any one false closes the gate at any
 * frame-clock age. The caller should refresh its frame clock while
 * the gate is closed (as it already does for audio-only), so
 * returning to the foreground gets the full threshold to land a
 * frame instead of an instant failover on a clock that went stale
 * while nobody was watching.
 *
 * This gate is only for the frame clock. The playhead stall
 * watchdog above stays ungated: a playhead that truly stops
 * advancing in the background is a real stall and must still
 * fail over, or background audio would sit silent forever.
 */
internal fun voiceWithoutVideoFreeze(
    firstFrameSeen: Boolean,
    playing: Boolean,
    lastFrameAtMs: Long,
    nowMs: Long,
    thresholdMs: Long = 4_000L,
    videoExpected: Boolean = true,
    appForeground: Boolean = true,
    screenOn: Boolean = true,
    videoSurfaceExpected: Boolean = true,
): Boolean = videoExpected && appForeground && screenOn &&
    videoSurfaceExpected && firstFrameSeen && playing &&
    lastFrameAtMs > 0L && nowMs - lastFrameAtMs >= thresholdMs

/** One step of the frame-freeze recovery ladder. */
internal enum class FrameFreezeAction { NONE, REBIND_SURFACE, REBUILD_DECODER, HOP_COPY }

/**
 * Frame-progress watchdog (Chor frozen frame, 2 Jan 2027): READY +
 * playing + playhead advancing + no rendered frame for [thresholdMs]
 * is voice-without-video, whether or not a first frame ever landed.
 * The old gate required firstFrameSeen, so a copy that never rendered
 * (audio/clock running under the poster seed) escaped forever until
 * the 50 s start watchdog. Pre-first-frame, decoded-frame metadata
 * is NOT proof of a presented frame (it fires into a stale surface),
 * so only [firstFrameSeen] clears the freeze there; after the first
 * frame, a stale metadata clock is the freeze proxy. Ladder, once
 * each per load: surface rebind -> decoder rebuild (software /
 * extension, panel-flagged) -> copy hop. A rendered frame, a new
 * load, pause, background, screen-off, audio-only or a playhead
 * that is not advancing (the stall watchdog's case) never fires.
 * Pure: caller supplies clock and gates.
 */
internal class FrameFreezeWatchdog(
    private val thresholdMs: Long = THRESHOLD_MS,
    private val minAdvanceMs: Long = MIN_ADVANCE_MS,
) {
    private var stage: Int = 0
    private var anchorPositionMs: Long = -1L
    private var anchorAtMs: Long = 0L

    /** New load/copy: the ladder starts over. */
    fun reset() {
        stage = 0
        anchorPositionMs = -1L
    }

    /** A frame rendered (or healthy metadata post-first-frame): recovered. */
    fun noteFrameProgress() = reset()

    /** Seek landing restarts the freeze window; spent stages stay spent. */
    fun noteSeek() {
        anchorPositionMs = -1L
    }

    fun stageForTest(): Int = stage

    fun evaluate(
        playbackReady: Boolean,
        playing: Boolean,
        positionMs: Long,
        firstFrameSeen: Boolean,
        lastFrameMetadataAtMs: Long,
        nowMs: Long,
        videoExpected: Boolean = true,
        appForeground: Boolean = true,
        screenOn: Boolean = true,
        videoSurfaceExpected: Boolean = true,
        decoderFallbackEnabled: Boolean = true,
    ): FrameFreezeAction {
        if (!playbackReady || !playing || !videoExpected ||
            !appForeground || !screenOn || !videoSurfaceExpected
        ) {
            anchorPositionMs = -1L
            return FrameFreezeAction.NONE
        }
        val frozen = if (!firstFrameSeen) {
            true
        } else {
            lastFrameMetadataAtMs > 0L &&
                nowMs - lastFrameMetadataAtMs >= thresholdMs
        }
        if (!frozen) {
            // Healthy picture: any spent ladder is recovered.
            reset()
            return FrameFreezeAction.NONE
        }
        if (anchorPositionMs < 0L) {
            anchorPositionMs = positionMs
            anchorAtMs = nowMs
            return FrameFreezeAction.NONE
        }
        if (nowMs - anchorAtMs < thresholdMs) return FrameFreezeAction.NONE
        if (positionMs - anchorPositionMs < minAdvanceMs) {
            // Clock not advancing: buffering/stall, not voice-without-video.
            anchorPositionMs = positionMs
            anchorAtMs = nowMs
            return FrameFreezeAction.NONE
        }
        val action = when {
            stage == 0 -> FrameFreezeAction.REBIND_SURFACE
            stage == 1 && decoderFallbackEnabled ->
                FrameFreezeAction.REBUILD_DECODER
            else -> FrameFreezeAction.HOP_COPY
        }
        stage = when (action) {
            FrameFreezeAction.REBIND_SURFACE -> 1
            FrameFreezeAction.REBUILD_DECODER -> 2
            else -> 3
        }
        anchorPositionMs = positionMs
        anchorAtMs = nowMs
        return action
    }

    companion object {
        const val THRESHOLD_MS = 4_000L
        const val MIN_ADVANCE_MS = 1_500L
    }
}
