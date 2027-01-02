package com.raddstream.app.player

/**
 * The four moments of a start attempt, in the order a viewer meets them.
 *
 * A start that lands in under two seconds needs no narration at all — the picture is the
 * narration. Past two seconds the viewer deserves to know the wait is normal; past eight
 * they deserve something to press; past sixty the attempt itself is the problem, and the
 * player stops pretending otherwise.
 */
enum class StartDeadlineStage {
    /** Under two seconds, or a frame already on screen: say nothing. */
    SILENT,

    /** Two to five seconds: one extra line, no panic. */
    HINT,

    /** Five to sixty seconds: Retry and Try another print. */
    ACTIONS,

    /** Sixty seconds with no frame: stop trying, hand the viewer the choice. */
    GIVE_UP,
}

/**
 * The start budget (research rule 4.1), as a pure policy: elapsed milliseconds since the
 * load was requested, and whether a first frame has rendered. No clock, no thread, no
 * player — the ViewModel feeds it the elapsed time its ticker already measures, and the
 * screen reads the stage off [PlayerUiState.startDeadlineStage].
 *
 * The numbers are the measured resolve ceiling, not the plan's
 * defaults (D5: 30 s). Screenshot pass 3 (30 Nov 2026): a cold
 * /api/v1/stream resolve took 47.16 s live (One Piece S1E1, release
 * 3545588 — Google usercontent URL; the file itself is fine, Range 200
 * in 2.63 s), and the same call minutes later took 0.01 s — a
 * resolved_cache hit, so Session 153's "a repeat press costs the same
 * again" is stale. The 20 s watchdog failed the attempt over and the
 * 30 s card gave up, both below the measured ceiling, so a playable link
 * read as "Nothing playable". Give-up is 60 s now, the watchdog 50 s.
 * A first frame disarms the deadline at any age — a start that lands
 * late is a start, not a failure.
 */
object StartDeadline {

    /** The soft hint appears here: two seconds, the research abandonment knee. */
    const val HINT_AFTER_MS = 2_000L

    /** The actions appear here: five seconds, long enough that Retry is honest. */
    const val ACTIONS_AFTER_MS = 5_000L

    /** The hard give-up: sixty seconds with no frame. */
    const val GIVE_UP_AFTER_MS = 90_000L

    /**
     * The service-side stall watchdog (2026-11-12 rework, raised 2026-11-13, raised again
     * to 50 s in screenshot pass 3, 30 Nov 2026 — see below): fifty seconds with no first
     * frame and the player fails the attempt over to the next candidate on its own — the
     * same moment the screen starts offering Retry / Try another print. A load that errors
     * fails over at once through the player-error path; a load that never errors and never
     * renders — a hung resolve, a stalled CDN, a playlist that never arrives — used to sit
     * on the "Warming the link" notice until the sixty-second card, and nothing ever
     * advanced it.
     *
     * Screenshot pass 3 (30 Nov 2026): fifty, not twenty. A cold
     * /api/v1/stream resolve took 47.16 s live (One Piece S1E1), so the
     * twenty-second watchdog fired on a load that would have played —
     * the frame lands a couple of seconds after the 302, inside the
     * fifty-second budget. A truly hung resolve (the 180 s stall) still
     * fails over well before the sixty-second card. Must stay below
     * [GIVE_UP_AFTER_MS]: the watchdog is the automatic failover, the
     * sixty-second card is the last resort.
     */
    const val START_WATCHDOG_MS = 9_000L

    /**
     * The per-rung stall budget (3 Dec 2026, Doraemon 2626 re-test): ten
     * seconds with no first frame and not a byte buffered, and Auto
     * abandons the rung for the next one instead of burning the whole
     * fifty-second watchdog on a single stalled address. Ten seconds is
     * past the eight-second ACTIONS stage — the screen is already offering
     * Retry by then — and past a fresh-cache resolve (2–3 s) and an aging
     * re-probe (5 s cap), so a healthy-but-slow load is not killed. A
     * load that HAS buffered anything is progressing, not stalled, and
     * keeps the full fifty seconds (see [shouldAbandonRung]).
     *
     * The budget is per rung, not per attempt: three stalled rungs cost
     * at most thirty seconds, still inside the sixty-second give-up.
     * Must stay below [START_WATCHDOG_MS].
     */
    const val PER_RUNG_STALL_MS = 6_000L

    /** Admin stall_switch_s / first_frame_timeout_s (Team4).
     *  Defaults are the shipped 6s/9s; panel values clamp to the
     *  seed bounds and first-frame stays above stall. */
    @Volatile var panelStallMs: Long = PER_RUNG_STALL_MS
        private set
    @Volatile var panelFirstFrameMs: Long = START_WATCHDOG_MS
        private set
    fun applyPanelBudgets(stallSeconds: Int, firstFrameSeconds: Int) {
        panelStallMs = stallSeconds.coerceIn(3, 60) * 1_000L
        panelFirstFrameMs = maxOf(
            firstFrameSeconds.coerceIn(3, 30) * 1_000L,
            panelStallMs + 1_000L,
        )
    }

    /**
     * True when a rung has produced no first frame after
     * [PER_RUNG_STALL_MS] and must prove it is still arriving
     * (see [rungExtensionMs]) or be abandoned. Perf lane B
     * (2 Jan 2027): any buffered duration used to exempt the
     * rung forever, so a copy that buffered a fraction of a
     * second and then hung (CDN stall, black decoder) never
     * took the 6 s hop and sat out every watchdog extension
     * (~63 s) on a static buffered number. Buffered media
     * alone is not arrival: the loader keeps fetching toward
     * the 45-120 s cushion until the buffer is full, so a
     * healthy start still moves bytes in every window, and
     * a full-buffer/READY black copy is exactly what the
     * readyPlayingWithoutFrame rule already refuses to extend.
     * [bufferedMs] stays in the signature for callers/logging;
     * the extension check below is the progress test. Pure.
     */
    fun shouldAbandonRung(elapsedMs: Long, hasFirstFrame: Boolean, bufferedMs: Long, playWhenReady: Boolean = true): Boolean =
        playWhenReady && !hasFirstFrame && elapsedMs >= panelStallMs

    /**
     * Paused seek/load is viewer intent, never a start failure. The frame
     * test is the RENDERED first frame ([renderedFirstFrame]), never
     * STATE_READY: READY only proves the pipeline can render — a copy can
     * sit READY on a black picture (audio advancing, video stuck) and the
     * old READY test disarmed every deadline on it, so it hung forever
     * with no failover (P0-2/P0-5).
     */
    fun shouldFailStartWatchdog(playWhenReady: Boolean, renderedFirstFrame: Boolean): Boolean =
        playWhenReady && !renderedFirstFrame

    /**
     * A load that HAS buffered media is progressing, not hung:
     * the 9 s watchdog must not kill it before the first frame
     * (slow CDN, extractor still working - Stranger Things S1E1
     * black/Retry while the same copy downloaded fine). Each
     * extension is one more watchdog budget, at most
     * [MAX_WATCHDOG_EXTENSIONS]; a load with nothing buffered
     * still fails over at 9 s exactly as before.
     */
    const val MAX_WATCHDOG_EXTENSIONS: Int = 6

    /**
     * Byte progress is the other progressing signal, and for a
     * progressive MP4 it is the ONLY one before the first frame:
     * `totalBufferedDuration` stays 0 while the extractor is still
     * fetching the moov box (Stranger Things S1E1: moov alone is
     * ~5 MB at 1080p, ~4.3 MB at 720p/540p, before one sample can
     * buffer). The 6 s rung stall and 9 s watchdog read that as
     * "nothing buffered", killed every copy mid-moov, and each
     * hop re-paid mint + load until the 60 s give-up card — while
     * the same copy downloaded fine, because download has no
     * start watchdog. Bytes actually transferred in the window
     * prove the load is arriving; a truly hung load transfers
     * nothing and still fails over on the old schedule.
     */
    const val MIN_PROGRESS_BYTES: Long = 64L * 1024L

    /** Rung-stall extensions for a byte-progressing load: 6 s x
     *  (1 + 9) = 60 s ceiling for a slow moov to land, then hop;
     *  inside the 90 s give-up. Lane B (24 Dec 2026): the old
     *  512 KiB/window floor + 30 s ceiling read a slow-but-arriving
     *  moov (4.3-4.95 MB) as hung on the Limrun link and hopped
     *  copies until the give-up card, while the same copy downloaded
     *  fine (download has no start watchdog). 64 KiB in a window is
     *  real flow, not silence; a silent load still hops at 6 s. */
    const val MAX_RUNG_EXTENSIONS: Int = 9

    /** Buffered cushion that proves a start can sustain playback:
     *  the rebuffer threshold the player itself resumes on. */
    const val SUSTAINING_BUFFER_MS: Long = 6_000L

    /** Cushion growth inside one extension window that proves the
     *  copy feeds faster than the variant consumes. */
    const val MIN_BUFFER_GROWTH_MS: Long = 2_000L

    /**
     * Arrival proof for one extension window. Perf lane B
     * (2 Jan 2027): "buffered > 0 OR any byte" let a trickle
     * (one subtitle-leg fetch, a few KB then silence, a static
     * sub-second buffer) re-earn every extension, so a hung
     * copy held the black start for the full ~60-63 s ceiling
     * before the hop the viewer needed at 6-9 s. Now bytes
     * must actually move: the FIRST window accepts any byte
     * (its average is diluted by mint/302/header wait before
     * arrival starts, the slow-moov case Lane B measured),
     * later windows must clear [MIN_PROGRESS_BYTES] — 64 KiB
     * per 6-9 s is under 90 kbps, far below any playable
     * rung and far too slow to land a multi-MB moov inside
     * the extension ceiling, so a copy under it cannot start
     * in time and hopping sooner is the faster picture.
     * [bufferedMs] alone still does not count (see
     * [shouldAbandonRung]); cushion GROWTH counts (slow-copy rule
     * in the body), a static low cushion does not.
     */
    fun isProgressing(
        bufferedMs: Long,
        bytesTransferredInWindow: Long,
        extensionsUsed: Int = 0,
        bufferedAtWindowStartMs: Long = -1L,
    ): Boolean {
        if (bytesTransferredInWindow <= 0L) return false
        if (extensionsUsed > 0 &&
            bytesTransferredInWindow < MIN_PROGRESS_BYTES
        ) return false
        // Slow-copy start (Chor, 2 Jan 2027): bytes moving is not
        // enough when a cushion exists but never builds — 256 KB/s
        // into a variant consuming more re-earned every extension
        // (1.5 MB per 6 s window, far over the byte floor) and the
        // blurred stall sat ~60 s before the hop. After the first
        // window, a copy holding some cushion under the sustaining
        // threshold must grow it, or the next copy races sooner.
        // bufferedMs == 0 is the moov/manifest phase (no cushion
        // can exist yet): the byte floor alone judges it, as the
        // slow-moov lanes measured. Unknown window start (-1,
        // older callers) keeps the old byte-only verdict.
        if (extensionsUsed >= 1 && bufferedAtWindowStartMs >= 0L &&
            bufferedMs >= 1L &&
            bufferedMs - bufferedAtWindowStartMs < MIN_BUFFER_GROWTH_MS
        ) return false
        return true
    }

    /**
     * Known audio-only, honestly: tracks are known (non-empty) and
     * either there is no video group at all, or the viewer disabled
     * video themselves (audio-only mode). A video group that exists
     * but has no selected track is NOT audio-only — that is an
     * unsupported/failed video track (audio playing, picture frozen
     * or black), and calling it audio-only disarmed every deadline
     * and marked the start proven, so it hung forever with no
     * failover. Empty track list proves nothing.
     */
    fun knownAudioOnly(
        trackGroupCount: Int,
        hasVideoGroup: Boolean,
        videoDisabledByUser: Boolean,
    ): Boolean =
        trackGroupCount > 0 && (videoDisabledByUser || !hasVideoGroup)

    fun watchdogExtensionMs(
        bufferedMs: Long,
        extensionsUsed: Int,
        bytesTransferredInWindow: Long = 0L,
        readyPlayingWithoutFrame: Boolean = false,
        bufferedAtWindowStartMs: Long = -1L,
    ): Long =
        // READY + playing with no rendered frame is not a slow
        // start still arriving — media is already flowing and the
        // picture never landed (unsupported video, audio only in
        // effect). Extending here only delays failover to a copy
        // that can render; byte/buffer progress before READY
        // (slow moov/manifest) keeps its extensions below.
        if (readyPlayingWithoutFrame) {
            0L
        } else if (bufferedMs == 0L && extensionsUsed >= 1) {
            // v106 Chor black stall: 5.7MB moov, bytes flowed,
            // cushion stayed 0, extensions re-earned to ~60s.
            // Zero cushion past one extension = hop next copy.
            0L
        } else if (isProgressing(
                bufferedMs, bytesTransferredInWindow, extensionsUsed,
                bufferedAtWindowStartMs,
            ) &&
            extensionsUsed < MAX_WATCHDOG_EXTENSIONS
        ) {
            START_WATCHDOG_MS
        } else 0L

    /**
     * One more rung budget for a load whose bytes are flowing but
     * whose buffered duration is still 0 (moov/manifest phase).
     * Bounded by [MAX_RUNG_EXTENSIONS]; no byte progress, no
     * extension — the rung is abandoned exactly as before.
     */
    fun rungExtensionMs(
        bufferedMs: Long,
        bytesTransferredInWindow: Long,
        extensionsUsed: Int,
        bufferedAtWindowStartMs: Long = -1L,
    ): Long =
        if (bufferedMs == 0L && extensionsUsed >= 2) {
            0L
        } else if (isProgressing(
                bufferedMs, bytesTransferredInWindow, extensionsUsed,
                bufferedAtWindowStartMs,
            ) &&
            extensionsUsed < MAX_RUNG_EXTENSIONS
        ) {
            PER_RUNG_STALL_MS
        } else 0L

    /**
     * Downloaded-file start extension: byte flow from a local
     * file is not a network arrival to wait on — it is the
     * extractor scanning a merged TS/fMP4 (duration/seek-map
     * search, a resume seek discarding toward its target, or
     * a merged sidecar leg holding prepare) while no frame
     * lands. Extending on that flow pushed the bounded local
     * recovery stages (drop merged legs, then restart at 0)
     * to ~60 s each, so the file sat at Loading with --:--
     * and recovery never visibly triggered. While a recovery
     * stage remains, a local load gets no extension: stage 1
     * fires at the rung budget, stage 2 one budget later.
     * Once both stages are spent the ordinary progressing
     * extension returns, so a genuinely slow local prepare
     * (tail-cued MKV, huge moov) is not given up on early.
     * Pure.
     */
    fun localWatchdogExtensionMs(
        isLocal: Boolean,
        recoveryStage: Int,
        bufferedMs: Long,
        extensionsUsed: Int,
        bytesTransferredInWindow: Long = 0L,
        readyPlayingWithoutFrame: Boolean = false,
        bufferedAtWindowStartMs: Long = -1L,
    ): Long =
        if (isLocal && recoveryStage < 2) {
            0L
        } else {
            watchdogExtensionMs(
                bufferedMs, extensionsUsed,
                bytesTransferredInWindow, readyPlayingWithoutFrame,
                bufferedAtWindowStartMs,
            )
        }

    /** Rung-budget twin of [localWatchdogExtensionMs]. Pure. */
    fun localRungExtensionMs(
        isLocal: Boolean,
        recoveryStage: Int,
        bufferedMs: Long,
        bytesTransferredInWindow: Long,
        extensionsUsed: Int,
        bufferedAtWindowStartMs: Long = -1L,
    ): Long =
        if (isLocal && recoveryStage < 2) {
            0L
        } else {
            rungExtensionMs(
                bufferedMs, bytesTransferredInWindow, extensionsUsed,
                bufferedAtWindowStartMs,
            )
        }

    /**
     * Which side of the first frame a failure is on. [playbackState] is
     * deliberately NOT consulted: after a player error ExoPlayer drops to
     * STATE_IDLE, so deriving the phase from state read every mid-play
     * death as a start failure (and every READY-but-black start as
     * mid-play). The rendered-frame flag is the only honest phase.
     */
    fun beforeFirstFrame(renderedFirstFrame: Boolean, playbackState: Int): Boolean =
        !renderedFirstFrame

    fun stage(elapsedMs: Long, firstFrame: Boolean): StartDeadlineStage = when {
        firstFrame -> StartDeadlineStage.SILENT
        elapsedMs < HINT_AFTER_MS -> StartDeadlineStage.SILENT
        elapsedMs < ACTIONS_AFTER_MS -> StartDeadlineStage.HINT
        elapsedMs < GIVE_UP_AFTER_MS -> StartDeadlineStage.ACTIONS
        else -> StartDeadlineStage.GIVE_UP
    }

    /**
     * Lane4b: the one proven-start test every arm/clear path uses.
     * A rendered first frame proves the copy; READY alone never
     * does, READY+isPlaying included — a black copy can sit READY
     * with audio advancing, and arming the rate-limit retry /
     * clearing the give-up on it looped retries and hid failures.
     * The only READY exceptions are copies with no local frame to
     * render: known audio-only (see [knownAudioOnly]: no video
     * group, or viewer disabled video).
     * [playbackState] is a Media3 Player.STATE_* value; READY = 3.
     */
    fun provenStart(
        renderedFirstFrame: Boolean,
        playbackState: Int,
        knownAudioOnly: Boolean = false,
    ): Boolean = renderedFirstFrame ||
        (playbackState == 3 && knownAudioOnly)

    // NOTE: there is deliberately no hasFirstFrame(playbackState) any
    // more. READY is not a rendered frame (see [beforeFirstFrame]); the
    // service feeds the rendered flag from onRenderedFirstFrame, with an
    // audio-only READY as the one no-video-track exception.

    /**
     * The start notice's elapsed line — whole seconds, shown only once the wait has
     * passed ten seconds, so a normal 2–3 s start never grows a counter. "12s" only — no trying, host or quality narration; null below the threshold, and the
     * card hides the line then. Counts from the request (Play press), not from the
     * URL — the resolve wait is the wait, and the stage clock starts only once
     * Media3 holds a URL.
     */
    fun formatWaitElapsed(rungLabel: String?, elapsedMs: Long): String? {
        val seconds = elapsedMs / 1_000L
        if (seconds < 10L) return null
        // Owner rule: silent fallback — never a trying/host/quality card.
        return "${seconds}s"
    }

    /**
     * The print sheet's proof of the budget — "1.4 s", one decimal, never negative. The
     * owner reads the real start off his own phone from this line.
     */
    fun formatSeconds(elapsedMs: Long): String =
        "%.1f s".format((elapsedMs / 1_000.0).coerceAtLeast(0.0))
}
