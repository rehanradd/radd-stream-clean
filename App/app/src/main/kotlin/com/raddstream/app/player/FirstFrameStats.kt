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
