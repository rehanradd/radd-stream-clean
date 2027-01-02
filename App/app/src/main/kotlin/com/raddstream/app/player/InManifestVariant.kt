package com.raddstream.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.raddstream.app.data.QualityCategory
import kotlin.math.abs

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

    /**
     * Auto-quality-lock: pin the variant in the same quality CATEGORY as
     * [targetHeight] (labels are categories, not exact heights: a 480p
     * band's manifest variant may be 540, a 720p band's 692). Exact-height
     * pinning missed those, fell back to a max cap, and Media3 adapted
     * below the chosen band mid-video. Closest height to the target wins,
     * ties by highest bitrate; null when no variant sits in the category.
     */
    fun categoryOverrideForHeight(tracks: Tracks, targetHeight: Int): TrackSelectionOverride? {
        val category = QualityCategory.labelForHeight(targetHeight) ?: return null
        var best: TrackSelectionOverride? = null
        var bestDistance = Int.MAX_VALUE
        var bestBitrate = Int.MIN_VALUE
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                val height = listOf(format.width, format.height).filter { it > 0 }.minOrNull() ?: continue
                if (QualityCategory.labelForHeight(height) != category) continue
                // Perf team5 (2 Jan 2027): a 720p band's variant may be
                // 768/800 (same category, above the label height). The
                // old height>target skip left those unpinned under a
                // 720 cap that excluded them, so ABR silently stepped
                // 720 -> 480/360 under a 720 label. Category is the
                // pick's identity: pin the closest variant inside it,
                // never one from the next category up.
                if (height > categoryCeilingHeight(category)) continue
                val distance = abs(height - targetHeight)
                if (distance < bestDistance || (distance == bestDistance && format.bitrate > bestBitrate)) {
                    bestDistance = distance
                    bestBitrate = format.bitrate
                    best = TrackSelectionOverride(group.mediaTrackGroup, listOf(i))
                }
            }
        }
        return best
    }

    /** Top short-side height inside [category] (720p -> 900). */
    private fun categoryCeilingHeight(category: String): Int = when (category) {
        "144p" -> 180
        "240p" -> 300
        "360p" -> 420
        "480p" -> 600
        "720p" -> 900
        "1080p" -> 1260
        "1440p" -> 1800
        else -> Int.MAX_VALUE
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
