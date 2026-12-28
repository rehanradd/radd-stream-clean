package com.raddstream.app.player

import java.util.Locale

/**
 * Truthful loader line (27 Dec 2026): the locked small top dot + label
 * beside the title, centre clear, no host/step text. Every number here
 * is measured or omitted — unknown bytes/speed/buffered never print as
 * a fake zero, and minting is named plainly ("Getting link") without
 * naming a host or recipe step.
 */
enum class LoaderMintState { NONE, CONNECTING, MINTING, LOADING, BUFFERING }

fun loaderMintState(
    startPhase: StartPhase,
    autoWavePending: Boolean,
    isBuffering: Boolean,
    isPlaying: Boolean,
): LoaderMintState = when {
    isPlaying -> LoaderMintState.NONE
    autoWavePending -> LoaderMintState.MINTING
    startPhase == StartPhase.CONNECTING_PLAYER -> LoaderMintState.CONNECTING
    startPhase == StartPhase.STARTING -> LoaderMintState.LOADING
    isBuffering -> LoaderMintState.BUFFERING
    else -> LoaderMintState.NONE
}

/** Speed from two measured byte samples; null when unmeasured/stalled-reset. */
fun loaderSpeedBps(prevBytes: Long, prevAtMs: Long, bytes: Long, atMs: Long): Long? {
    val dt = atMs - prevAtMs
    val db = bytes - prevBytes
    if (dt < 200L || db <= 0L) return null
    return db * 1_000L / dt
}

fun formatLoaderBytes(bytes: Long): String? = when {
    bytes <= 0L -> null
    bytes < 1_024L -> "$bytes B"
    bytes < 1_024L * 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

fun formatLoaderSpeed(bps: Long?): String? =
    if (bps == null || bps <= 0L) null else formatLoaderBytes(bps)?.let { "$it/s" }

/**
 * e.g. "Getting link… 4s", "Buffering… 12s · 3.2 MB · 850 KB/s · +18s".
 * Buffered shows only real ahead-of-playhead seconds.
 */
fun loaderLabel(
    base: String,
    mintState: LoaderMintState,
    elapsedMs: Long,
    bytes: Long,
    speedBps: Long?,
    bufferedMs: Long,
    positionMs: Long,
    compact: Boolean = false,
): String {
    val head = when (mintState) {
        LoaderMintState.MINTING -> "Getting link…"
        LoaderMintState.CONNECTING -> "Starting…"
        else -> base
    }
    val parts = mutableListOf<String>()
    // Compact seat: bytes/speed truth first, elapsed/buffered drop
    // before the label ellipsizes (landscape seat clip, 28 Dec).
    if (!compact && elapsedMs >= 3_000L) parts += "${elapsedMs / 1_000L}s"
    formatLoaderBytes(bytes)?.let { parts += it }
    formatLoaderSpeed(speedBps)?.let { parts += it }
    val aheadS = (bufferedMs - positionMs) / 1_000L
    if (!compact && bufferedMs > 0L && aheadS > 0L) parts += "+${aheadS}s"
    return if (parts.isEmpty()) head else head + " " + parts.joinToString(" · ")
}
