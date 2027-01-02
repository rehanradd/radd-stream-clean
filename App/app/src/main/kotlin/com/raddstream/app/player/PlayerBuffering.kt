package com.raddstream.app.player

/**
 * How much media the player keeps ahead of the playhead, and how little it needs before it
 * shows a picture.
 *
 * These four numbers are one owner because [androidx.media3.exoplayer.DefaultLoadControl]
 * checks their relationship against each other when the load control is built, and a wrong
 * pair is a crash at playback start rather than a compile error: the startup buffer must not
 * exceed either the minimum buffer or the rebuffer threshold. Stating the numbers here lets a
 * unit test on a JVM hold that relationship, instead of a phone finding it on the first tap of
 * a poster.
 *
 * The shape of the choice: 500 ms of buffered media is enough to fill the first frame, so
 * starting is immediate — a viewer sees the picture, not a spinner. Thirty seconds is what
 * the player then tries to hold, and two minutes is the ceiling a fast link may run to before it
 * stops fetching to save battery and cache. The rebuffer threshold is deliberately six
 * times the startup threshold: getting going is cheap, and recovering from a stall should
 * not start again into the same stall one frame later. A live HLS segment is 2–6 s, so
 * resuming on the old 1 s meant playing ~2 s, stalling, and resuming into the same stall —
 * the exact 2-second rebuffer cycle in the 27 Nov video audit (issue 3, Madani Channel).
 * Three seconds is a whole segment's worth of cushion before the picture restarts.
 *
 * [PRIORITIZE_TIME_OVER_SIZE] is the HIGH-tier answer when the two budgets disagree: a
 * progressive MKV at a high bitrate reaches the byte cap well before it holds the time
 * cushion, and a HIGH phone can afford to let time win. MID/LOW phones cannot — there
 * the byte cap is the RAM budget and wins instead (see [prioritizeTime]).
 */
object PlayerBuffering {
    const val MIN_BUFFER_MS = 60_000
    const val MAX_BUFFER_MS = 120_000
    const val BUFFER_FOR_PLAYBACK_MS = 1_000
    const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 6_000
    const val PRIORITIZE_TIME_OVER_SIZE = true
    /**
     * P12 (round 2): a mid-playback rebuffer counts as stuck once it has
     * lasted 5 s. The bare "Buffering… 42%" plate is honest for a hiccup;
     * past 5 s the viewer needs to know the connection looks slow, and
     * needs two ways out (retry the rung, or drop to 480p). The start
     * path is excluded — it has its own deadline card (StartDeadline).
     *
     * Video-audit #6 (27 Nov 2026): the 5 s clock is wrong for a live
     * start. A live channel legitimately buffers 6–12 s while the
     * redirector mints the 302 (measured), so the "Still loading — your
     * connection looks slow" card fired on a start that was succeeding —
     * the audit's Madani card at 0:49, with the picture arriving a second
     * later. A live stall counts as stuck only past 12 s: beyond the
     * measured resolve ceiling, still well before the 20 s start watchdog
     * fails the attempt over.
     */
    /**
     * Adaptive prebuffer (13 Dec 2026, PK/IN drop-prone links): the
     * time cushion above is the same for everyone, but the byte
     * budget is not. Wi-Fi prioritises time (fill the 120 s cushion,
     * drops ride out). Mobile/metered caps bytes so an abandoned
     * title does not waste a data pack prebuffering two minutes of
     * 1080p: ~60 MB mobile, ~30 MB metered — at 480p/720p start
     * quality that is still minutes of cushion.
     */
    // 26 Dec owner: Pakistan Wi-Fi slow, mobile fast big packages —
    // strong buffer on BOTH. Only the user's own Data Saver setting
    // shrinks it; network type / metered flag alone never does.
    const val TARGET_BUFFER_BYTES_STRONG = 64 * 1024 * 1024
    const val TARGET_BUFFER_BYTES_DATA_SAVER = 30 * 1024 * 1024

    // P0 RAM (30 Dec 2026): MID (<=5.5 GB, most phones) used to fall
    // through to the HIGH policy above — 120 s, prioritizeTime=true so
    // the 64 MB byte cap was ignored, 30 s back-buffer. At 1080p that
    // is ~150 MB ahead + ~37 MB behind before posters. Three tiers:
    // HIGH keeps the strong cushion; MID holds 45-60 s with the byte
    // cap HONOURED (prioritizeTime=false, ~32 MB) and 10 s behind;
    // LOW keeps its smaller hard-capped cushion. Data Saver only ever
    // shrinks the byte cap further, on every tier.
    const val MID_MIN_BUFFER_MS = 45_000
    const val MID_MAX_BUFFER_MS = 60_000
    const val MID_BACK_BUFFER_MS = 10_000
    const val TARGET_BUFFER_BYTES_MID = 32 * 1024 * 1024

    // Low tier (2GB/old): smaller cushion, byte cap is hard.
    const val LOW_MIN_BUFFER_MS = 30_000
    const val LOW_MAX_BUFFER_MS = 60_000
    const val LOW_BACK_BUFFER_MS = 10_000
    const val TARGET_BUFFER_BYTES_LOW = 24 * 1024 * 1024

    const val HIGH_BACK_BUFFER_MS = 30_000

    fun targetBufferBytes(dataSaver: Boolean, tier: RamTier): Int {
        val tierBytes = when (tier) {
            RamTier.LOW -> TARGET_BUFFER_BYTES_LOW
            RamTier.MID -> TARGET_BUFFER_BYTES_MID
            RamTier.HIGH -> TARGET_BUFFER_BYTES_STRONG
        }
        return if (dataSaver) minOf(tierBytes, TARGET_BUFFER_BYTES_DATA_SAVER) else tierBytes
    }

    /**
     * Time wins only on HIGH without Data Saver. On MID/LOW the byte
     * cap is the RAM budget, so it must be honoured, not overridden
     * by the time cushion.
     */
    fun prioritizeTime(dataSaver: Boolean, tier: RamTier): Boolean =
        !dataSaver && tier == RamTier.HIGH

    fun minBufferMs(tier: RamTier): Int = when (tier) {
        RamTier.LOW -> LOW_MIN_BUFFER_MS
        RamTier.MID -> MID_MIN_BUFFER_MS
        RamTier.HIGH -> MIN_BUFFER_MS
    }

    fun maxBufferMs(tier: RamTier): Int = when (tier) {
        RamTier.LOW -> LOW_MAX_BUFFER_MS
        RamTier.MID -> MID_MAX_BUFFER_MS
        RamTier.HIGH -> MAX_BUFFER_MS
    }

    fun backBufferMs(tier: RamTier): Int = when (tier) {
        RamTier.LOW -> LOW_BACK_BUFFER_MS
        RamTier.MID -> MID_BACK_BUFFER_MS
        RamTier.HIGH -> HIGH_BACK_BUFFER_MS
    }

    // Preload/preview player: capped on EVERY tier (prioritizeTime
    // false, byte cap honoured) — it proves/previews a rung beside
    // the real player, so it must never hold a second full cushion.
    // No second decoder is created here; this is load-control only.
    fun preloadMinBufferMs(tier: RamTier): Int = when (tier) {
        RamTier.LOW -> 8_000
        RamTier.MID -> 10_000
        RamTier.HIGH -> 15_000
    }

    fun preloadMaxBufferMs(tier: RamTier): Int = when (tier) {
        RamTier.LOW -> 15_000
        RamTier.MID -> 20_000
        RamTier.HIGH -> 30_000
    }

    fun preloadTargetBufferBytes(tier: RamTier): Int = when (tier) {
        RamTier.LOW -> 12 * 1024 * 1024
        RamTier.MID -> 16 * 1024 * 1024
        RamTier.HIGH -> 24 * 1024 * 1024
    }

    @Suppress("UNUSED_PARAMETER")
    fun preloadPrioritizeTime(tier: RamTier): Boolean = false

    // Legacy Boolean shape (low vs not-low): kept for existing callers;
    // not-low means HIGH here, so new code must pass the real tier.
    fun targetBufferBytes(dataSaver: Boolean, lowTier: Boolean = false): Int =
        targetBufferBytes(dataSaver, if (lowTier) RamTier.LOW else RamTier.HIGH)

    fun prioritizeTime(dataSaver: Boolean, lowTier: Boolean = false): Boolean =
        prioritizeTime(dataSaver, if (lowTier) RamTier.LOW else RamTier.HIGH)

    fun minBufferMs(lowTier: Boolean): Int =
        minBufferMs(if (lowTier) RamTier.LOW else RamTier.HIGH)

    fun maxBufferMs(lowTier: Boolean): Int =
        maxBufferMs(if (lowTier) RamTier.LOW else RamTier.HIGH)

    const val STUCK_AFTER_MS = 5_000
    const val STUCK_AFTER_MS_LIVE = 8_000
}

/** P12 (round 2): true once a stall has lasted [PlayerBuffering.STUCK_AFTER_MS]. */
fun isStuckBuffering(elapsedMs: Long, isLive: Boolean = false): Boolean =
    elapsedMs >= if (isLive) PlayerBuffering.STUCK_AFTER_MS_LIVE else PlayerBuffering.STUCK_AFTER_MS

/**
 * The ONE thing allowed in the centre of the picture while playback is
 * not simply playing (launch fix, 13 Dec 2026). Before this, the centre
 * spinner, the buffering plate, the start card and the bottom chrome
 * were gated independently, so a tap during a stall stacked the spinner
 * chip exactly on top of the "Buffering… 42%" plate, and a slow start
 * showed the big start card over the full bottom bar (scrubber, X-Ray
 * line, seven controls) — one wait, three narrators, and the card read
 * as an error dialog over a working player.
 *
 * Priority, highest first: a blocking card (give-up / deadline /
 * connection / offline — composed by the screen itself) silences every
 * centre narrator; then the start card once the wait is past SILENT;
 * then the buffering plate for a mid-play stall (it carries its own
 * ring + percent, so the bare spinner must stand down); then the bare
 * spinner for the silent first seconds of a start. [feedbackVisible] is
 * the screen's 300 ms anti-flicker gate — nothing centre-stage flashes
 * for a sub-second stall.
 */
enum class PlayerCenterFeedback { NONE, SPINNER, START_CARD, BUFFERING_PLATE }

/** 3856: the buffering label never shows while progress is playing. */
/**
 * Loading truth beside the title (APK4634): plain "Loading…" for
 * the first seconds, then the honest elapsed seconds so a long
 * wait reads as working, never as a frozen black screen. Centre
 * stays clear; this label rides the top bar / standalone pill.
 */
fun loadingLabel(base: String, elapsedMs: Long): String =
    if (elapsedMs >= 3_000L) base + " " + (elapsedMs / 1_000L) + "s" else base

fun bufferingLabelVisible(
    isPlaying: Boolean,
    isBuffering: Boolean,
    isBufferingPaused: Boolean,
    startPhase: StartPhase,
    firstFrameRendered: Boolean = true,
    playWhenReady: Boolean = false,
): Boolean = (!(isPlaying && firstFrameRendered)) &&
    (isBuffering || isBufferingPaused || startPhase != StartPhase.NONE ||
        (playWhenReady && !firstFrameRendered))

fun playerCenterFeedback(
    startPhase: StartPhase,
    startDeadlineStage: StartDeadlineStage,
    isBuffering: Boolean,
    isPlaying: Boolean,
    blockingCardVisible: Boolean,
    feedbackVisible: Boolean,
    awaitingFirstFrame: Boolean = false,
): PlayerCenterFeedback = when {
    // 3685: no big Preparing/buffering card over the centre, ever.
    // The small top dot (TopBar / standalone overlay) is the only
    // narrator; it dies on first frame because startPhase clears and
    // buffering ends. SPINNER here is semantics-only (CenterSpinner
    // paints nothing). Blocking give-up cards still own the screen.
    blockingCardVisible -> PlayerCenterFeedback.NONE
    startPhase != StartPhase.NONE || isBuffering || awaitingFirstFrame ->
        if (feedbackVisible) PlayerCenterFeedback.SPINNER else PlayerCenterFeedback.NONE
    else -> PlayerCenterFeedback.NONE
}

/**
 * Whether the bottom chrome (centre transport + bottom bar) may show.
 * 3669: it shows during a start / long buffering too — hiding it left
 * a >40 s wait with no seekbar and no pause, only the centre card.
 * The card is height-capped clear of this bar. A resume offer or a
 * blocking card still owns the screen alone. [startPhase] stays in
 * the signature so call sites keep naming the state they pass.
 */
fun playerBottomChromeVisible(
    controlsVisible: Boolean,
    startPhase: StartPhase,
    blockingCardVisible: Boolean,
    resumeOfferVisible: Boolean,
): Boolean = (controlsVisible || startPhase != StartPhase.NONE) &&
    !blockingCardVisible && !resumeOfferVisible
