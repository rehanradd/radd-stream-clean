package com.raddstream.app.player.recipe

import com.raddstream.app.data.QualityCategory
import com.raddstream.app.network.models.WireRecipe

/**
 * Auto quality race (owner 23 Dec 2026, debated before coding):
 *
 * Auto must NOT hunt 1080p first and make the viewer wait, and it
 * must NOT pure-race to the smallest file either — 360p would win
 * almost every time and then lock for the whole video. The smart
 * middle: every allowed band of the best copies races mint+probe
 * at once, the first ready copy starts a short grace window, and
 * a higher band that becomes ready inside that window wins.
 * After the window the fastest ready copy plays and locks once.
 *
 * Data guard: at most [MAX_HOSTS] hosts x their bands, capped at
 * [MAX_CANDIDATES] mint+probe attempts, probe bodies already cap
 * at 128 KiB in the runner, losers are cancelled the moment a
 * winner is crowned, and the caller passes a height ceiling
 * (Data Saver / slow link / free-quality gate / phone vs tablet)
 * so Auto never races a band it may not play. Manual quality
 * never enters here — a tapped band stays exact.
 */
object AutoRacePolicy {
    /** Best copy + one fallback host race all bands; more hosts
     *  stay for the existing wave fallback if every band fails. */
    const val MAX_HOSTS: Int = 2

    /** Hard ceiling on parallel mint+probe attempts. */
    const val MAX_CANDIDATES: Int = 8

    /** How long a ready copy waits for a higher band to also
     *  become ready before it wins. Near = inside this window. */
    const val HIGHER_BAND_GRACE_MS: Long = 700L

    /** First playable wins: 720p crowns at once. A higher band
     *  (1080p+) only crowns at once when no 720p candidate exists:
     *  its probe can finish first while its ~5MB moov makes the
     *  first frame slowest (Stranger APK4397 AUTO-1080 black).
     *  Grace only escapes 480/540. */
    const val INSTANT_CROWN_HEIGHT: Int = 720

    /** Grace when a >720p probe finishes first while a 720p
     *  candidate is still minting: 700ms is shorter than a host
     *  mint+probe, so 1080p crowned anyway and its moov blacked
     *  the start (Stranger APK4397). Wait this long for the
     *  first-frame band; a hung 720p mint still ends here and
     *  the ready higher band plays. */
    const val INSTANT_CANDIDATE_GRACE_MS: Long = 2_500L

    fun graceMs(firstReadyHeight: Int, instantCandidatePending: Boolean): Long =
        if (firstReadyHeight > INSTANT_CROWN_HEIGHT && instantCandidatePending) {
            INSTANT_CANDIDATE_GRACE_MS
        } else {
            HIGHER_BAND_GRACE_MS
        }

    fun shouldCrownImmediately(
        height: Int,
        topHeight: Int,
        hasInstantCandidate: Boolean = true,
    ): Boolean =
        height == INSTANT_CROWN_HEIGHT ||
            height >= topHeight && (topHeight <= INSTANT_CROWN_HEIGHT || !hasInstantCandidate)

    /** Crown score: 720p beats higher bands (first frame), higher
     *  beats lower, lower keeps height order. */
    fun crownScore(height: Int): Int = when {
        height == INSTANT_CROWN_HEIGHT -> 3_000
        height > INSTANT_CROWN_HEIGHT -> 2_000 + minOf(height / 10, 999)
        else -> height
    }

    data class Candidate(
        val recipe: WireRecipe,
        val band: String,
        val height: Int,
        val hostIndex: Int,
    )

    /**
     * Expand [recipes] (rank order, language already filtered by
     * the caller) into band candidates at or below [maxHeight]
     * (null = no ceiling). Bands come from proven quality options
     * plus the recipe top band; a recipe with no band truth races
     * once at [fallbackBand]. HLS/DASH masters adapt inside one
     * manifest, so they race once at their highest allowed band
     * instead of minting the same master per band. When a 480p+
     * band exists, sub-480 bands are dropped: they would win on
     * speed and lock a pixelated picture for the whole video.
     */
    fun candidates(
        recipes: List<WireRecipe>,
        fallbackBand: String?,
        maxHeight: Int?,
    ): List<Candidate> {
        val hosts = recipes.filter { it.downloadOnly != true }.take(MAX_HOSTS)
        val perHost = hosts.mapIndexed { index, recipe ->
            bandsFor(recipe, fallbackBand, maxHeight).map { (band, height) ->
                Candidate(recipe, band, height, index)
            }
        }
        val all = perHost.flatten()
        val floored = if (all.any { it.height >= 480 }) {
            all.filter { it.height >= 480 }
        } else all
        var kept = floored
        while (kept.size > MAX_CANDIDATES) {
            val lastHost = kept.maxOf { it.hostIndex }
            val drop = kept.filter { it.hostIndex == lastHost }
                .minByOrNull { it.height } ?: break
            kept = kept - drop
        }
        return kept
    }

    private fun bandsFor(
        recipe: WireRecipe,
        fallbackBand: String?,
        maxHeight: Int?,
    ): List<Pair<String, Int>> {
        val raw = (recipe.qualityOptions.orEmpty().mapNotNull { it.band } +
            listOfNotNull(recipe.band))
            .mapNotNull { band ->
                val height = QualityCategory.heightOf(band) ?: return@mapNotNull null
                band.trim() to height
            }
            .filter { maxHeight == null || it.second <= maxHeight }
            .distinctBy { QualityCategory.labelForHeight(it.second) ?: it.first }
            .sortedByDescending { it.second }
        val protocol = WireRecipe.normalizeProtocol(recipe.protocol)
        if (protocol == "hls" || protocol == "dash") {
            return raw.take(1).ifEmpty { fallbackBandList(fallbackBand, maxHeight) }
        }
        return raw.ifEmpty { fallbackBandList(fallbackBand, maxHeight) }
    }

    private fun fallbackBandList(
        fallbackBand: String?,
        maxHeight: Int?,
    ): List<Pair<String, Int>> {
        val band = fallbackBand?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val height = QualityCategory.heightOf(band) ?: return listOf(band to 0)
        if (maxHeight != null && height > maxHeight) return emptyList()
        return listOf(band to height)
    }

    /** Distinct band heights in a candidate set, high to low. */
    fun heights(candidates: List<Candidate>): List<Int> =
        candidates.map { it.height }.distinct().sortedDescending()

    /**
     * Crown rule inside the grace window: highest ready band
     * wins; ties keep the best host rank (earliest ready is
     * preserved by the runner collecting in ready order and
     * maxWith keeping the first maximum on full ties).
     */
    fun <T> crown(ready: List<Pair<Candidate, T>>): Pair<Candidate, T>? =
        ready.maxWithOrNull(
            compareBy<Pair<Candidate, T>> { crownScore(it.first.height) }
                .thenBy { -it.first.hostIndex },
        )
}
