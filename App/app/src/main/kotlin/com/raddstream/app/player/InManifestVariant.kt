package com.raddstream.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi

/**
 * A2 (9 Dec 2026, player universality): the in-manifest half of an Auto rung move.
 *
 * Every Auto move used to be a reload — new item, prepare, seek — even when the master
 * already playing contains a variant at the target band, which Media3 would have
 * switched to for free. This object answers the one question that decides which path
 * a move takes: is a variant at or below the target height inside the current manifest?
 *
 * Pure and JVM-testable: it reads only [Tracks], never the player. The service owns
 * the wiring — applying the override, the director bookkeeping, and clearing the pin
 * when a new item loads — see [PlaybackService.switchRungTo].
 */
@OptIn(UnstableApi::class)
internal object InManifestVariant {

    /**
     * Pixel height a band name asks for — "720p" → 720. Null when the band names no
     * pixel height: "sd", "auto", "unspecified", or a name this client does not know.
     * Null is the caller's cue to take the handle-swap path instead.
     */
    fun heightForBand(band: String): Int? {
        val digits = band.trim().lowercase().removeSuffix("p")
        return digits.toIntOrNull()?.takeIf { it > 0 }
    }

    /**
     * The override that pins the best variant at or below [targetHeight] inside
     * [tracks], or null when every supported variant is above it. Exact height
     * wins naturally; several variants at the chosen height pick highest bitrate. An unsupported
     * variant is never pinned: the device cannot decode it, so it is not a move
     * target at all. Null is the caller's cue to take the handle-swap path instead:
     * the band is not in this master.
     */
    fun overrideForHeight(tracks: Tracks, targetHeight: Int): TrackSelectionOverride? {
        var best: TrackSelectionOverride? = null
        var bestHeight = -1
        var bestBitrate = Int.MIN_VALUE
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                // Band height is the short side: portrait 720x1280 is 720p.
                val height = listOf(format.width, format.height).filter { it > 0 }.minOrNull() ?: continue
                if (height > targetHeight) continue
                if (height > bestHeight || (height == bestHeight && format.bitrate > bestBitrate)) {
                    bestHeight = height
                    bestBitrate = format.bitrate
                    best = TrackSelectionOverride(group.mediaTrackGroup, listOf(i))
                }
            }
        }
        return best
    }

    /**
     * 3831 audit: exact variant for a manual pick. A max-height cap lets
     * Media3 adapt below the picked band (720 label, 480 picture); a
     * manual pick must pin the variant at exactly that short-side
     * height. Null when absent — caller keeps the cap fallback, never
     * silently pins a lower variant.
     */
    fun exactOverrideForHeight(tracks: Tracks, targetHeight: Int): TrackSelectionOverride? {
        var best: TrackSelectionOverride? = null
        var bestBitrate = Int.MIN_VALUE
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                val height = listOf(format.width, format.height).filter { it > 0 }.minOrNull() ?: continue
                if (height != targetHeight) continue
                if (format.bitrate > bestBitrate) {
                    bestBitrate = format.bitrate
                    best = TrackSelectionOverride(group.mediaTrackGroup, listOf(i))
                }
            }
        }
        return best
    }

    /** Supported in-manifest variant heights (short side), descending. */
    fun supportedHeights(tracks: Tracks): List<Int> =
        tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { group ->
                (0 until group.length)
                    .filter { group.isTrackSupported(it) }
                    .mapNotNull { i ->
                        val f = group.getTrackFormat(i)
                        listOf(f.width, f.height).filter { it > 0 }.minOrNull()
                    }
            }.distinct().sortedDescending()
}
