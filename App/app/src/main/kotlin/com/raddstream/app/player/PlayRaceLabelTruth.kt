package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/**
 * Team B 24 Dec 2026 (APK4430): one pure Auto-label truth.
 *
 * Flaw: Auto painted 1080P on many titles and 2160P on some, then
 * landed 720 — the label lied before the first frame. Lesson 2:
 * cap in one place is not cap everywhere. Every Auto paint site
 * (player pill, quality sheet, Detail play rows) now goes through
 * here: Auto never paints above 720, and the painted band is the
 * actual locked band capped — never the server's best band.
 * Manual picks are the viewer's own choice and paint honestly
 * (manual 1080 paints 1080).
 */
object AutoLabelTruth {

    /** Auto first-frame paint ceiling, every device, every site. */
    const val AUTO_PAINT_CEILING = 720

    /**
     * [band] fitted for Auto paint: any band above the ceiling
     * paints as the ceiling band, at/below paints as itself
     * (normalised "720p" shape), unknown/title-shaped paints null
     * (caller shows plain "Auto", never a fabricated band).
     */
    fun capBandLabel(band: String?): String? {
        val height = QualityCategory.heightOf(band) ?: return null
        if (height <= 0) return null
        return QualityCategory.labelForHeight(minOf(height, AUTO_PAINT_CEILING))
    }

    /** Actual playing height fitted for Auto paint. */
    fun capHeightLabel(height: Int?): String? {
        if (height == null || height <= 0) return null
        return QualityCategory.labelForHeight(minOf(height, AUTO_PAINT_CEILING))
    }

    /**
     * The one quality-choice label: Auto names itself + its capped
     * actual/locked band; manual names its actual/band honestly;
     * no band truth is null (row disabled), except Auto which
     * always honestly exists as a choice.
     */
    fun choiceLabel(
        qualityAuto: Boolean,
        bandLabel: String?,
        actualHeight: Int?,
    ): String? {
        val band = bandLabel?.takeIf { it.isNotBlank() && it != "DOWNLOADED" }
        // Rung label vs effective variant (v90 drift): the pill
        // paints this label's last word, so an effective variant
        // above the selected/locked rung flipped a free 720p
        // pick to 1080P mid-load. The selected rung is the
        // ceiling for paint; a lower effective variant still
        // shows honestly, and no rung (local file) paints the
        // actual height as before. Playback itself is clamped
        // at mint/ABR -- this guard only stops the label
        // drifting ahead of the pick while that settles.
        val bandCategory = QualityCategory.labelOf(band)
        val actualCategory = actualHeight?.takeIf { it > 0 }
            ?.let { QualityCategory.labelForHeight(it) }
        val actual = when {
            actualCategory == null -> null
            bandCategory != null &&
                (QualityCategory.heightOf(actualCategory) ?: 0) >
                (QualityCategory.heightOf(bandCategory) ?: 0) ->
                bandCategory.uppercase()
            else -> actualCategory.uppercase()
        }
        return if (qualityAuto) {
            // Selected = Auto; playing = real height once known,
            // capped at the locked rung category above.
            if (actual != null) "Auto · playing $actual"
            else {
                val capped = capBandLabel(band)?.uppercase()
                    ?: band?.takeIf { QualityCategory.heightOf(it) == null }
                if (capped != null) "Auto · up to $capped" else "Auto"
            }
        } else {
            // Manual pick paints as picked (v97 label fix): a lower
            // ABR variant / stale height under a 720 pick painted
            // the pill 360P, reading as a silent quality change.
            // The sheet footer still names the actual height; the
            // choice label names the selection. No band (local
            // file) paints the actual height as before.
            bandCategory?.uppercase() ?: band ?: actual
        }
    }

    /** One manual quality option row: always offered, honest state. */
    data class ManualOption(
        val band: String,
        val label: String,
        val available: Boolean,
    )

    /** Manual bands that must always be visible in the sheet. */
    val MANUAL_BANDS = listOf("480p", "720p", "1080p")

    /**
     * Manual options for [rungBands]: 480/720/1080 always present
     * (Stranger S1E1 showed no manual options at all), each marked
     * available only when a real rung fills it; extra offered
     * bands above 1080 (2160) append available. Unavailable rows
     * render disabled with plain words — never hidden, never a
     * tap that promises a copy that does not exist.
     */
    fun manualOptions(rungBands: List<String>): List<ManualOption> {
        val offered = rungBands.mapNotNull { QualityCategory.labelOf(it) }
        val base = MANUAL_BANDS.map { band ->
            ManualOption(
                band = band,
                label = band.uppercase(),
                available = offered.any { it.equals(band, ignoreCase = true) },
            )
        }
        val extra = offered
            .filter { (QualityCategory.heightOf(it) ?: 0) > 1080 }
            .distinct()
            .sortedBy { QualityCategory.heightOf(it) ?: 0 }
            .map { ManualOption(it, it.uppercase(), available = true) }
        return base + extra
    }
}

/**
 * Poster seed gate (Play tap instant): the staged poster sits
 * dimmed behind the player from the tap until the first frame —
 * starting, buffering, or a silent wave fetch — never a black
 * void. Centre stays clear (buffering words live beside the
 * title in the top bar); playing or no poster hides the seed.
 */
fun posterSeedVisible(
    posterUrl: String?,
    startPhase: StartPhase,
    isPlaying: Boolean,
    isBuffering: Boolean,
    autoWavePending: Boolean,
    firstFrameRendered: Boolean = true,
    playWhenReady: Boolean = false,
    // Chor frozen frame: audio/clock proven advancing this far with
    // no rendered frame — the poster must stand down (truth surface
    // + watchdog recovery), never paint a frozen poster forever.
    playingAdvanceMs: Long = 0L,
): Boolean = !posterUrl.isNullOrBlank() &&
    playingAdvanceMs < POSTER_SEED_STAND_DOWN_ADVANCE_MS &&
    // Black-silent: playing clock, no frame -> poster stays.
    (!(isPlaying && firstFrameRendered)) &&
    (startPhase != StartPhase.NONE || isBuffering || autoWavePending ||
        (playWhenReady && !firstFrameRendered))

/** Playing-clock advance that stands the poster seed down. */
const val POSTER_SEED_STAND_DOWN_ADVANCE_MS: Long = 4_000L

/** Advance of the playing clock since [anchorPositionMs]; 0 until anchored. */
fun posterPlayingAdvanceMs(anchorPositionMs: Long, positionMs: Long): Long =
    if (anchorPositionMs < 0L) 0L else (positionMs - anchorPositionMs).coerceAtLeast(0L)

/**
 * Parallel crown policy (first frame seconds): truth waves race
 * best+2 in parallel; a hanging wave hedges the next wave in
 * after [HEDGE_MS] instead of blocking fallbacks for a full
 * per-recipe timeout (APK4430: 20-30s Preparing). A lower-truth
 * ready copy is held only [TRUTH_GRACE_MS] for an earlier wave
 * still pending — truth wins ties, speed wins hangs. A fast
 * best copy crowns before any hedge starts, so lower-truth
 * copies never even race it (Lane10b pins keep holding).
 */
object PlayRaceCrown {

    /** Start the next truth wave when this wave has not crowned. */
    const val HEDGE_MS: Long = 1_200L

    /**
     * Perf lane B (2 Jan 2027): waves in flight at once. The
     * hedge timer alone launched a new wave every 1.2 s with
     * no concurrency cap — a normal mint+probe takes longer
     * than that, so on a many-wave title every wave (up to
     * 12 recipes, more truth groups) ended up minting in
     * parallel, competing for the same link/CPU and pressing
     * hosts into 429s, slowing the very winner it hedged for.
     * Two waves = best+2 plus one hedge wave (<=6 recipes);
     * a finished/failed wave frees its slot for the next
     * wave at once, so fallbacks still start early.
     */
    const val MAX_CONCURRENT_WAVES: Int = 2

    /** Hold a lower-truth winner for an earlier pending wave. */
    const val TRUTH_GRACE_MS: Long = 300L

    /**
     * APK4673 Steps: subtitle-truth hold. 300ms crowned the
     * proven-none vidout copy while the Urdu-proven vidrift
     * mint was still pending. When the earlier pending wave
     * carries a strictly better subtitle-chain tier, the held
     * winner waits this bound; a hung proven copy still falls
     * back after it, never forever.
     */
    const val TRACK_TRUTH_GRACE_MS: Long = 4_000L

    fun hedgeDue(elapsedMs: Long): Boolean = elapsedMs >= HEDGE_MS

    /**
     * May the held winner from [heldWave] crown now? Yes when no
     * earlier wave is pending, or the truth grace has run out.
     */
    fun heldCrowns(
        heldWave: Int,
        pendingWaves: Set<Int>,
        heldMs: Long,
        graceMs: Long = TRUTH_GRACE_MS,
    ): Boolean = pendingWaves.none { it < heldWave } ||
        heldMs >= graceMs
}
