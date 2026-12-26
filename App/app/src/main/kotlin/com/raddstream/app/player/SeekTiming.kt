package com.raddstream.app.player

/**
 * Seek latency proof (27 Dec 2026): position movement alone never
 * proved how long a seek took, whether the target was already
 * buffered, or which path served it. This pure core arms one user
 * seek at request time (monotonic clock), classifies it against the
 * raw buffered edge, and formats the outcome lines. Observation
 * only: nothing here changes seek behaviour, and no line carries a
 * title, address, host, or copy identity.
 */
internal enum class SeekPath(val logName: String) {
    DIRECT("direct"),
    UNSEEKABLE_INBUFFER("unseekable_inbuffer"),
    SEEK_RELOAD("seek_reload"),
    PRINT_HOP("print_hop"),
    STAGED("staged"),
}

internal data class SeekArm(
    val seq: Int,
    val requestElapsedMs: Long,
    val fromMs: Long,
    val targetMs: Long,
    /** Raw buffered edge; -1 when the player reported none. */
    val bufferedEdgeMs: Long,
    /** Edge minus request playhead; -1 when the edge is unknown. */
    val bufferAheadMs: Long,
    /** True/false against the edge, null when the edge is unknown. */
    val inBuffer: Boolean?,
    val path: SeekPath?,
    val playWhenReady: Boolean,
)

/** A user seek with no landing inside this window is a timeout. */
internal const val SEEK_TIMEOUT_MS: Long = 30_000L

/**
 * In-buffer means the target sits at least one second inside the
 * buffered edge — the same edge margin the proactive seek-reload
 * guard uses, so the class matches the path decision. An edge the
 * player did not report (0 or negative) is unknown, never zero.
 */
internal fun classifySeek(targetMs: Long, bufferedEdgeMs: Long): Boolean? =
    if (bufferedEdgeMs <= 0L) null else targetMs <= bufferedEdgeMs - 1_000L

/**
 * Landing is READY plus the playhead inside the target window.
 * Forward-playing overshoot up to five seconds still counts (the
 * seek landed and playback ran on); a backward seek whose playhead
 * is still more than five seconds past the target has not landed.
 * Buffering never lands: its reported position is the requested
 * target, not a picture.
 */
internal fun seekLanded(arm: SeekArm, positionMs: Long, ready: Boolean): Boolean =
    ready && positionMs >= arm.targetMs - 2_000L && positionMs <= arm.targetMs + 5_000L

internal fun isSeekTimeout(arm: SeekArm, nowElapsedMs: Long): Boolean =
    nowElapsedMs - arm.requestElapsedMs >= SEEK_TIMEOUT_MS

/** Raw buffered position as an edge; unreported stays unknown (-1). */
internal fun seekBufferedEdgeMs(rawBufferedPositionMs: Long): Long =
    if (rawBufferedPositionMs > 0L) rawBufferedPositionMs else -1L

/** Buffer ahead of [fromMs]; -1 when the edge is unknown. */
internal fun bufferAheadMs(bufferedEdgeMs: Long, fromMs: Long): Long =
    if (bufferedEdgeMs <= 0L) -1L else (bufferedEdgeMs - fromMs).coerceAtLeast(0L)

/** Arm one user seek from raw player readings at request time. */
internal fun newSeekArm(
    seq: Int,
    requestElapsedMs: Long,
    fromMs: Long,
    targetMs: Long,
    rawBufferedPositionMs: Long,
    playWhenReady: Boolean,
): SeekArm {
    val edgeMs = seekBufferedEdgeMs(rawBufferedPositionMs)
    val from = fromMs.coerceAtLeast(0L)
    val target = targetMs.coerceAtLeast(0L)
    return SeekArm(
        seq = seq,
        requestElapsedMs = requestElapsedMs,
        fromMs = from,
        targetMs = target,
        bufferedEdgeMs = edgeMs,
        bufferAheadMs = bufferAheadMs(edgeMs, from),
        inBuffer = classifySeek(target, edgeMs),
        path = null,
        playWhenReady = playWhenReady,
    )
}

private fun edgeOrUnknown(bufferedEdgeMs: Long): Long =
    if (bufferedEdgeMs <= 0L) -1L else bufferedEdgeMs

private fun aheadOrUnknown(bufferAheadMs: Long): Long =
    if (bufferAheadMs < 0L) -1L else bufferAheadMs

internal fun seekRequestLine(arm: SeekArm): String {
    val inBuffer = when (arm.inBuffer) {
        true -> "1"
        false -> "0"
        null -> "unknown"
    }
    return "seek_request seq=${arm.seq}" +
        " from_ms=${arm.fromMs.coerceAtLeast(0L)}" +
        " target_ms=${arm.targetMs.coerceAtLeast(0L)}" +
        " buffered_edge_ms=${edgeOrUnknown(arm.bufferedEdgeMs)}" +
        " buffer_ahead_ms=${aheadOrUnknown(arm.bufferAheadMs)}" +
        " in_buffer=$inBuffer" +
        " play_when_ready=${if (arm.playWhenReady) 1 else 0}"
}

internal fun seekLandedLine(
    arm: SeekArm,
    landedElapsedMs: Long,
    positionMs: Long,
    bufferedEdgeMs: Long,
    via: String,
): String {
    val position = positionMs.coerceAtLeast(0L)
    val edgeMs = edgeOrUnknown(bufferedEdgeMs)
    // Only the three known landing signals may name themselves.
    val safeVia = if (via == "ready" || via == "discontinuity" || via == "ticker") {
        via
    } else {
        "unknown"
    }
    return "seek_landed seq=${arm.seq}" +
        " latency_ms=${(landedElapsedMs - arm.requestElapsedMs).coerceAtLeast(0L)}" +
        " target_ms=${arm.targetMs.coerceAtLeast(0L)}" +
        " position_ms=$position" +
        " buffered_edge_ms=$edgeMs" +
        " buffer_ahead_ms=${bufferAheadMs(edgeMs, position)}" +
        " path=${arm.path?.logName ?: "unknown"}" +
        " via=$safeVia"
}

internal fun seekSupersededLine(oldSeq: Int, bySeq: Int): String =
    "seek_superseded seq=$oldSeq by_seq=$bySeq"

internal fun seekTimeoutLine(arm: SeekArm, afterMs: Long): String =
    "seek_timeout seq=${arm.seq}" +
        " target_ms=${arm.targetMs.coerceAtLeast(0L)}" +
        " after_ms=${afterMs.coerceAtLeast(0L)}"

/**
 * Start-at-a-time is a full reload, not a seek: this line lets its
 * following first-frame line be read as a reload, never as a cold
 * start or a seek landing.
 */
internal fun startAtRequestLine(targetMs: Long): String =
    "start_at_request target_ms=${targetMs.coerceAtLeast(0L)}"
