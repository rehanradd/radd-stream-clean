package com.raddstream.app.player

/**
 * Staged quality switch + double-buffer seek (13 Dec 2026): the pure
 * decision half of "keep the old picture playing until the new bytes
 * are proven".
 *
 * WHY STAGED, NOT A TRUE SECOND-PLAYER SWAP: the session player lives
 * in [PlaybackService] behind a MediaSession + CastPlayer, and the
 * ViewModel only holds a MediaController. A second full player would
 * need a second hardware video decoder alive beside the first (many
 * phones allow one 1080p/HEVC instance, and codec reclaim can kill
 * the picture that is playing), a surface/session hand-off, and a
 * second copy of the failover/auto/beacon/watchdog state that the
 * service owns. That is not safe to bolt on from the ViewModel.
 *
 * The safe shape: a muted, audio-only LOADER player (no video track,
 * so no second video decoder; no audio focus, so it never ducks or
 * steals the real sound) prepares the target at the switch/seek
 * position through the SAME data-source stack the service player
 * uses — same redirector address, same per-rung headers, same
 * [PlaybackCache] — while the old rendition keeps playing untouched.
 * When the loader has buffered far enough ahead, it is released and
 * the real switch/seek commits onto bytes already in the shared
 * cache, so the first frame after the commit is a cache hit instead
 * of a cold resolve. On error or timeout the commit still happens:
 * the viewer asked for that quality/seek, and the existing failover
 * machine — not this staging — owns what happens if the target is
 * dead. Staging must never become a reason a tap does nothing.
 *
 * Everything here is primitive-in/primitive-out so a JVM test pins
 * the gates without a player, a network, or a phone.
 */
object StagedSwitchPolicy {

    /** How long a quality tap may stage before committing anyway. */
    const val QUALITY_TIMEOUT_MS = 8_000L

    /** A seek is a transport tap: it stages for less time than a quality pick. */
    const val SEEK_TIMEOUT_MS = 5_000L

    /** Poll cadence for the loader's buffered position. */
    const val POLL_MS = 100L

    /**
     * Buffered-ahead the loader must prove before the commit: enough
     * for the real player to show a first frame and keep going while
     * it re-opens the same address, small enough that staging stays
     * a blink on a healthy link.
     */
    const val READY_AHEAD_MS = 3_000L

    /**
     * The old picture must have this much cushion before staging may
     * spend bandwidth beside it. A thin cushion means the old stream
     * is already struggling — an immediate switch/seek is the rescue,
     * and a loader competing for the same link would starve it.
     */
    const val MIN_OLD_CUSHION_MS = 5_000L

    /** A seek stages only when it jumps at least this far ahead… */
    const val SEEK_MIN_JUMP_MS = 15_000L

    /** …and lands at least this far past what is already buffered. */
    const val SEEK_MIN_PAST_BUFFER_MS = 5_000L

    /** The loader starts this far behind the switch point, so the
     *  commit position (which kept advancing while staging) still
     *  lands inside the buffered window. */
    const val QUALITY_LEAD_IN_MS = 1_000L

    enum class Outcome { READY, ERROR, TIMEOUT, UNSUPPORTED }

    /**
     * Every outcome commits. Ready commits onto cached bytes; error,
     * timeout and unsupported (no audio track to load through) commit
     * exactly as the unstaged path always did, so failover/auto keep
     * owning a dead target and a tap is never swallowed by staging.
     */
    fun shouldCommit(outcome: Outcome): Boolean = true

    /**
     * May a quality switch stage instead of committing at once?
     * Only while a real picture is up (READY — playing or paused on a
     * frame), never while casting (the receiver owns playback and the
     * phone must not download beside it), never live, never offline,
     * and only with a healthy old cushion to spend bandwidth beside.
     */
    fun shouldStageQuality(
        playbackReady: Boolean,
        isCasting: Boolean,
        isLive: Boolean,
        hasNetwork: Boolean,
        oldBufferedAheadMs: Long,
        targetIsActive: Boolean,
    ): Boolean =
        playbackReady && !isCasting && !isLive && hasNetwork &&
            !targetIsActive && oldBufferedAheadMs >= MIN_OLD_CUSHION_MS

    /**
     * May a seek stage (double-buffer) instead of jumping at once?
     * Only a far jump ahead, past the buffered edge, while actually
     * playing — a paused seek must show its frame now, a backward or
     * small seek is already a cache/buffer hit, and A-B loop, frame
     * step and skip-back must never wait on a loader.
     */
    fun shouldStageSeek(
        isPlaying: Boolean,
        isCasting: Boolean,
        isLive: Boolean,
        hasNetwork: Boolean,
        positionMs: Long,
        bufferedMs: Long,
        targetMs: Long,
        durationMs: Long,
    ): Boolean {
        if (!isPlaying || isCasting || isLive || !hasNetwork) return false
        if (durationMs <= 0L || targetMs < 0L || targetMs >= durationMs) return false
        if (targetMs - positionMs < SEEK_MIN_JUMP_MS) return false
        if (targetMs - bufferedMs < SEEK_MIN_PAST_BUFFER_MS) return false
        return bufferedMs - positionMs >= MIN_OLD_CUSHION_MS
    }

    /** Where the loader opens for a quality switch at [positionMs]. */
    fun qualityPreloadStartMs(positionMs: Long): Long =
        (positionMs - QUALITY_LEAD_IN_MS).coerceAtLeast(0L)

    /**
     * Has the loader proven enough bytes? [livePositionMs] is where
     * the commit will land (the old playhead, still advancing, for a
     * quality switch; the seek target for a seek) — the loader's
     * buffered edge must be [READY_AHEAD_MS] past it. A loader that
     * reached the end of the file has proven everything there is.
     */
    fun isPreloadReady(
        loaderBufferedMs: Long,
        livePositionMs: Long,
        loaderEnded: Boolean,
    ): Boolean =
        loaderEnded || loaderBufferedMs >= livePositionMs + READY_AHEAD_MS

    /** Staging budget by link: metered/mobile links commit sooner
     *  rather than paying double-download beside the old picture. */
    fun timeoutMs(isQuality: Boolean, onWifi: Boolean): Long {
        val base = if (isQuality) QUALITY_TIMEOUT_MS else SEEK_TIMEOUT_MS
        return if (onWifi) base else base * 3 / 4
    }
}
