package com.raddstream.app.player

/**
 * Leg-failure isolation (24 Dec 2026 tracks lane): a native subtitle
 * sidecar (TTML family, or a downloaded offline subtitle) rides the
 * MediaItem as a SubtitleConfiguration, which Media3 merges beside
 * the video source. One dead sidecar fetch errors the whole merged
 * source — the proven video black-blocks and the failover machine
 * abandons a copy whose video leg was fine.
 *
 * The rule: when the player error's own request URI is exactly one
 * of the native subtitle URLs staged for this load, drop that leg
 * and reload the SAME copy once at the same position. A video or
 * audio segment failure never matches (its URI is not a staged
 * subtitle), so failover still owns real copy failures. Once only:
 * a second failure on the subtitle-less reload is a copy failure.
 */
object LegFailurePolicy {

    fun shouldDropNativeSubtitles(
        errorUri: String?,
        nativeSubtitleUrls: Set<String>,
        alreadyDropped: Boolean,
    ): Boolean {
        if (alreadyDropped) return false
        val uri = errorUri?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (nativeSubtitleUrls.isEmpty()) return false
        return uri in nativeSubtitleUrls
    }
}
