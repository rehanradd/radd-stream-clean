package com.raddstream.app.player

/**
 * Resume guard (13 Dec 2026, build 3487 field report): the prompt offered
 * 1:00, the viewer tapped Resume, and playback restarted at 0:00–0:14.
 *
 * `setMediaItem(item, startMs)` alone does not hold the point. On a
 * progressive file whose seek has not landed yet the player happily
 * reports — and plays from — a small position, and every reload path
 * that read that raw position then baked the loss in:
 *
 *  - an Auto / data-saver rung switch (`switchRungTo`) and a decoder
 *    rebuild (`rebuildPlayer`) reloaded at `currentPosition`, discarding
 *    the preserved resume point sitting beside it;
 *  - a seek adjustment to the nearest sync frame (or to 0 on an
 *    unseekable print) overwrote the preserved position, so the next
 *    failover hop preserved 0;
 *  - the ViewModel's switch position, ticker and resume banking all
 *    trusted the small measured position, overwriting the stored
 *    resume point with 0:05 before any reload even happened.
 *
 * The guard is the one rule every path now shares: a start position is
 * PRESERVED until the playhead is actually seen at or past
 * `start - [TOLERANCE_MS]` (the tolerance absorbs sync-frame snapping).
 * Until then, reloads start at the guard, banking keeps the guard, and
 * a READY player sitting below it is seeked back to it. An explicit
 * viewer seek below the guard, a Start-over, or a new title clears it —
 * those are decisions, not losses.
 */
object ResumeGuard {

    /** How far below the start a landed seek may sit and still count. */
    const val TOLERANCE_MS: Long = 2_000L

    /** True once [positionMs] proves the start seek landed. */
    fun isSatisfied(positionMs: Long, guardMs: Long): Boolean =
        guardMs <= 0L || positionMs >= guardMs - TOLERANCE_MS

    /** True while a guard exists and the playhead has not reached it. */
    fun isPending(positionMs: Long, guardMs: Long): Boolean =
        guardMs > 0L && !isSatisfied(positionMs, guardMs)

    /** Near-end is finished for resume: never seed/guard/report it as a place to return to. */
    fun isFinishedForResume(positionMs: Long, durationMs: Long): Boolean =
        PlayerAuditPolicy.isFinishedForResume(positionMs, durationMs)

    fun resumablePositionMs(positionMs: Long?, durationMs: Long): Long? =
        PlayerAuditPolicy.resumablePositionMs(positionMs, durationMs)

    /**
     * The position a reload (quality fallback, retry, decoder rebuild,
     * cast hop, data-saver downgrade) must start from. While the guard
     * is pending the raw playhead is exactly the value that lost the
     * resume, so the guard wins; once satisfied, the furthest honest
     * position wins and a deliberate seek back is respected by the
     * caller clearing the guard first.
     */
    fun reloadStartMs(guardMs: Long, lastKnownMs: Long, currentMs: Long): Long {
        val current = currentMs.coerceAtLeast(0L)
        if (isPending(current, guardMs)) return guardMs
        return maxOf(current, lastKnownMs.coerceAtLeast(0L))
    }

    /**
     * The ViewModel's switch/retry position: same guard rule, then the
     * existing fallbacks (ticker's last played, remembered resume, UI
     * state) for a load that never reported a position at all.
     */
    fun switchPositionMs(
        guardMs: Long,
        currentMs: Long?,
        lastPlayingMs: Long,
        rememberedMs: Long?,
        uiPositionMs: Long,
    ): Long {
        val current = currentMs?.takeIf { it > 0L }
        if (current != null) {
            if (isPending(current, guardMs)) return guardMs
            // Batch8 (3621 Endgame): a failed quality reload playing
            // from 0:14 must not outrank the banked 7:50. An explicit
            // seek back re-banks lastPlaying at its target (seekTo),
            // so a bank far ahead of the playhead is a loss, not a
            // viewer decision.
            if (lastPlayingMs > current + 30_000L) return lastPlayingMs
            return current
        }
        if (guardMs > 0L) return guardMs
        lastPlayingMs.takeIf { it > 0L }?.let { return it }
        rememberedMs?.takeIf { it > 0L }?.let { return it }
        return uiPositionMs.coerceAtLeast(0L)
    }

    /**
     * What resume banking may write for a measured [positionMs]: the
     * guard while it is pending (the small measured value must never
     * overwrite the stored resume point), else the measured value.
     * Null means "write nothing" (no position measured, no guard).
     */
    fun bankedPositionMs(guardMs: Long, positionMs: Long): Long? = when {
        isPending(positionMs, guardMs) -> guardMs
        positionMs > 0L -> positionMs
        guardMs > 0L -> guardMs
        else -> null
    }

    /**
     * Whether a READY player must be seeked back to the guard: it is
     * playing below the start the load asked for, and the media can
     * seek. Unseekable media keeps the guard for the next reload
     * instead of spending it on a no-op seek.
     */
    fun shouldSeekOnReady(
        positionMs: Long,
        guardMs: Long,
        seekable: Boolean,
        firstFrameRendered: Boolean = false,
    ): Boolean =
        // 28 Dec 2026 start-jump rule: the guard seek lands before
        // the first frame or not at all. A READY that arrives after
        // a picture already showed must never visibly jump it.
        !firstFrameRendered && seekable && isPending(positionMs, guardMs)

    /**
     * Guard once a frame has actually rendered (28 Dec 2026): the
     * picture on screen is the scene now. A still-pending guard is
     * spent, never enforced by a post-frame seek/hop that jumps
     * the viewer from the shown place to the banked one. A guard
     * the frame already satisfied clears the same way.
     */
    @Suppress("UNUSED_PARAMETER")
    fun guardAfterFirstFrame(guardMs: Long, positionMs: Long): Long = 0L

    /**
     * The guard after a position discontinuity. An explicit seek
     * ([explicitSeek] — Media3's SEEK reason, the viewer's own hand)
     * below the guard is a decision and clears it; a seek ADJUSTMENT
     * (the player snapping our start seek to a sync frame, or to 0 on
     * an unseekable print) never clears a pending guard. Reaching the
     * guard clears it either way.
     */
    /** Max automatic hops to another print for one title scope. */
    const val MAX_SEEK_HOPS: Int = 3

    /**
     * 3505 field bug (resume FAIL 5th): the guard ticker only seeked
     * when the item reported seekable, so on an unseekable print
     * (tail-cued MKV / Range-ignoring host) it did nothing forever —
     * playback ran 0:14 under a 2:46 guard and scrub was a dead
     * control. A seek that has not landed after a fair window is
     * proof this print cannot seek: hop to the next print, guard
     * preserved, instead of re-seeking the same dead print.
     * Seekable prints get longer (a far seek may buffer); unseekable
     * prints hop sooner. [positionMs] far from [targetMs] either
     * side counts — scrub backward failing is the same proof.
     */
    fun shouldHopForSeek(
        targetMs: Long,
        positionMs: Long,
        pendingSinceMs: Long,
        nowMs: Long,
        seekable: Boolean,
        hasNextPrint: Boolean,
        hopsUsed: Int,
    ): Boolean {
        if (targetMs < 0L || !hasNextPrint || hopsUsed >= MAX_SEEK_HOPS) return false
        if (pendingSinceMs <= 0L || nowMs < pendingSinceMs) return false
        if (kotlin.math.abs(positionMs - targetMs) <= 5_000L) return false
        val windowMs = if (seekable) 5_000L else 3_000L
        return nowMs - pendingSinceMs >= windowMs
    }

    /**
     * 3694 Endgame scrub freeze: recovery is due even when there is no
     * next print (the first remedy is a same-print proxy reload, which
     * [shouldHopForSeek]'s hasNextPrint gate wrongly vetoed) and even
     * while BUFFERING (the ticker only ran this on READY, so a seek
     * whose Range request hung stayed Buffering forever — it never
     * became READY for the check to run). While buffering,
     * currentPosition reports the REQUESTED target, so distance proves
     * nothing; only a long stall does. 12 s is past a legit far-seek
     * load on a working host and well before the give-up card.
     */
    fun seekRecoveryDue(
        targetMs: Long,
        positionMs: Long,
        pendingSinceMs: Long,
        nowMs: Long,
        seekable: Boolean,
        buffering: Boolean,
    ): Boolean {
        // Lane10: target 0 = seek-to-start, a real seek that can fail.
        if (targetMs < 0L || pendingSinceMs <= 0L || nowMs < pendingSinceMs) return false
        if (buffering) return nowMs - pendingSinceMs >= 12_000L
        if (kotlin.math.abs(positionMs - targetMs) <= 5_000L) return false
        return nowMs - pendingSinceMs >= if (seekable) 5_000L else 3_000L
    }

    /**
     * 3849 position backward slip: after a seek tap the ticker read the
     * OLD playhead (seek is async) and then the sync-frame adjustment,
     * so the thumb/time jumped target -> old -> landed. While a seek is
     * pending and unlanded, display its target; once landed (within
     * tolerance) or stale, the measured position owns the display.
     */
    fun displayPositionMs(
        positionMs: Long,
        pendingSeekTargetMs: Long,
        pendingSeekSinceMs: Long,
        nowMs: Long,
        guardMs: Long,
        ready: Boolean,
    ): Long {
        // Lane10: guard already reached -> measured owns display even
        // while re-buffering; seek-to-start (target 0) is a real seek,
        // not "no seek", so display must not keep the old playhead.
        if (guardMs > 0L && !ready && isPending(positionMs, guardMs)) return guardMs
        if (pendingSeekTargetMs >= 0L && pendingSeekSinceMs > 0L &&
            nowMs - pendingSeekSinceMs in 0..12_000L &&
            kotlin.math.abs(positionMs - pendingSeekTargetMs) > TOLERANCE_MS
        ) return pendingSeekTargetMs
        return positionMs
    }

    /** What a banked pre-frame seek does when the player reports. */
    enum class PendingSeekAction { WAIT, APPLY, CLEAR }

    /**
     * Seek before first frame (5059 checker): the target banks as
     * pendingSeekMs and applies at READY, before the picture can
     * settle at the wrong place. Not READY yet = wait (never drop);
     * READY far from target = apply once per READY; READY at the
     * target (sync-frame tolerance) = landed, clear. Pure.
     */
    fun pendingSeekAction(
        pendingSeekMs: Long?,
        ready: Boolean,
        positionMs: Long,
    ): PendingSeekAction = when {
        pendingSeekMs == null -> PendingSeekAction.CLEAR
        !ready -> PendingSeekAction.WAIT
        kotlin.math.abs(positionMs - pendingSeekMs) <= TOLERANCE_MS ->
            PendingSeekAction.CLEAR
        else -> PendingSeekAction.APPLY
    }

    fun guardAfterDiscontinuity(guardMs: Long, newPositionMs: Long, explicitSeek: Boolean): Long = when {
        guardMs <= 0L -> 0L
        // 3502: a SEEK discontinuity reports the REQUESTED position,
        // not where the playhead landed. Our own corrective seek to
        // the guard cleared it here, then the SEEK_ADJUSTMENT to 0
        // arrived with no guard left. Only an observed landing
        // (adjustment / ticker / READY) at the guard clears it; an
        // explicit seek at/past it keeps it until observed.
        explicitSeek && isSatisfied(newPositionMs, guardMs) -> guardMs
        isSatisfied(newPositionMs, guardMs) -> 0L
        explicitSeek -> 0L
        else -> guardMs
    }
}
