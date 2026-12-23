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
    const val GIVE_UP_AFTER_MS = 60_000L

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

    /**
     * True when a rung has produced nothing worth waiting on: no first
     * frame and not a byte buffered after [PER_RUNG_STALL_MS]. Pure, so a
     * unit test pins the timeout with fake elapsed times, not a
     * wall-clock sleep — the service feeds it the player's own
     * `totalBufferedDuration` when its stall timer fires.
     */
    fun shouldAbandonRung(elapsedMs: Long, hasFirstFrame: Boolean, bufferedMs: Long, playWhenReady: Boolean = true): Boolean =
        playWhenReady && !hasFirstFrame && elapsedMs >= PER_RUNG_STALL_MS && bufferedMs <= 0L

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
    const val MAX_WATCHDOG_EXTENSIONS: Int = 3

    fun watchdogExtensionMs(bufferedMs: Long, extensionsUsed: Int): Long =
        if (bufferedMs > 0L && extensionsUsed < MAX_WATCHDOG_EXTENSIONS) {
            START_WATCHDOG_MS
        } else 0L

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
     * render: known audio-only (tracks known, no selected video)
     * and casting (the frame renders on the receiver).
     * [playbackState] is a Media3 Player.STATE_* value; READY = 3.
     */
    fun provenStart(
        renderedFirstFrame: Boolean,
        playbackState: Int,
        knownAudioOnly: Boolean = false,
        casting: Boolean = false,
    ): Boolean = renderedFirstFrame ||
        (playbackState == 3 && (knownAudioOnly || casting))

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
