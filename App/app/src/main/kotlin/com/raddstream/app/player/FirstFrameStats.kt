package com.raddstream.app.player

/**
 * Ideas-1000 instant proof (24 Dec 2026): tap-to-first-frame is the
 * number giants optimise (TTFF), but the app only kept the last
 * route-open value — resolve time before Media3 held a URL was not
 * counted, and one sample cannot prove "instant". This pure rolling
 * window keeps the last starts so median / p90 / worst can be read
 * in the debug sheet and compared build to build. Local only, no
 * title/host/user data.
 */
internal const val FIRST_FRAME_WINDOW: Int = 20

internal data class FirstFrameStats(
    val count: Int,
    val medianMs: Long,
    val p90Ms: Long,
    val worstMs: Long,
)

/** Append one genuine start, newest last, capped window. */
internal fun recordFirstFrame(
    window: List<Long>,
    tapToFrameMs: Long,
): List<Long> {
    if (tapToFrameMs < 0) return window
    return (window + tapToFrameMs).takeLast(FIRST_FRAME_WINDOW)
}

internal fun firstFrameStats(window: List<Long>): FirstFrameStats? {
    val clean = window.filter { it >= 0 }.sorted()
    if (clean.isEmpty()) return null
    fun percentile(p: Double): Long {
        val index = kotlin.math.ceil(p * clean.size).toInt()
            .coerceIn(1, clean.size) - 1
        return clean[index]
    }
    return FirstFrameStats(
        count = clean.size,
        medianMs = percentile(0.5),
        p90Ms = percentile(0.9),
        worstMs = clean.last(),
    )
}

/** Tap instant wins; route-open elapsed is only the fallback. */
internal fun tapToFirstFrameMs(
    loadRequestedAtMs: Long?,
    nowMs: Long,
    routeElapsedMs: Long,
): Long {
    val fromTap = loadRequestedAtMs?.let { nowMs - it }
    return if (fromTap != null && fromTap >= 0) fromTap else routeElapsedMs
}

/**
 * Render-exact first frame (27 Dec 2026): the frame callback's own
 * instant wins over the 200 ms ticker visit that used to stamp the
 * measurement, which added up to 200 ms of quantization. The
 * audio-only/cast READY exception renders no local frame, so it
 * keeps the ticker instant.
 */
internal fun firstFrameNowMs(
    renderedFirstFrame: Boolean,
    renderedAtMs: Long?,
    tickerNowMs: Long,
): Long =
    if (renderedFirstFrame && renderedAtMs != null) renderedAtMs else tickerNowMs

/**
 * One first-frame line. Kind separates a genuine cold start from a
 * reload (start-at-a-time, retry, print hop) so a log grep median
 * is never polluted by reloads; buffer-ahead is -1 when the player
 * reported no buffered edge, never a fake zero. The prefix stays
 * stable for existing report tooling.
 */
internal fun firstFrameLine(
    tapFrameMs: Long,
    cold: Boolean,
    bufferAheadMs: Long,
): String =
    "first_frame_ms=${tapFrameMs.coerceAtLeast(0L)}" +
        " kind=${if (cold) "cold" else "reload"}" +
        " buffer_ahead_ms=${if (bufferAheadMs < 0L) -1L else bufferAheadMs}"
