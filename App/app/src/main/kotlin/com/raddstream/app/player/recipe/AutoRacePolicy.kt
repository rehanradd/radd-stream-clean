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

    /** Hard bound on waiting for a pending 720p candidate when the
     *  only ready copies are >720p. APK4406 Stranger: a 1080p
     *  probe finished first, the progressive 720p mint (embed ->
     *  tiers -> mint -> probe, three bands of one host in parallel)
     *  was still in flight when the 2.5 s grace expired, and the
     *  race crowned the only ready copy: AUTO-1080P black. A fixed
     *  grace cannot cover a multi-step mint, so >720p is fallback
     *  only: it crowns when no 720p candidate exists, when every
     *  720p candidate has failed, or when this bound expires with
     *  720p still pending (a hung mint must not black the start
     *  either). Detail/Home warm races start at screen open, so
     *  this wait is normally absorbed before the Play tap. */
    const val INSTANT_CANDIDATE_MAX_WAIT_MS: Long = 10_000L

    /** True while an above-ceiling-only ready set must keep
     *  waiting for a pending at-or-below-ceiling candidate instead
     *  of crowning at grace expiry. The ceiling is the caller's
     *  Auto cap (720p first-frame, 600p Data Saver/free gate), so
     *  a truthful 720p fallback candidate under a 600p cap waits
     *  for a pending 480p exactly as 1080p waits for 720p. */
    fun shouldWaitForInstant(
        readyHeights: List<Int>,
        instantCandidatePending: Boolean,
        waitedMs: Long,
        maxHeight: Int = INSTANT_CROWN_HEIGHT,
    ): Boolean =
        instantCandidatePending &&
            readyHeights.isNotEmpty() &&
            readyHeights.all { it > maxHeight } &&
            waitedMs < INSTANT_CANDIDATE_MAX_WAIT_MS

    fun graceMs(
        firstReadyHeight: Int,
        instantCandidatePending: Boolean,
        maxHeight: Int = INSTANT_CROWN_HEIGHT,
    ): Long =
        if (firstReadyHeight > maxHeight && instantCandidatePending) {
            INSTANT_CANDIDATE_GRACE_MS
        } else {
            HIGHER_BAND_GRACE_MS
        }

    fun shouldCrownImmediately(
        height: Int,
        topHeight: Int,
        hasInstantCandidate: Boolean = true,
        maxHeight: Int = INSTANT_CROWN_HEIGHT,
    ): Boolean = when {
        // Above-ceiling copy is fallback only: it crowns at once
        // only when no at-or-below-ceiling candidate exists at
        // all (sole-copy title must still play, honestly labelled).
        height > maxHeight -> !hasInstantCandidate
        height == INSTANT_CROWN_HEIGHT -> true
        else -> height >= topHeight && topHeight <= INSTANT_CROWN_HEIGHT
    }

    /** Crown score: 720p first, then lower bands in height order,
     *  then above-ceiling / >720p as fallback only (below 480p,
     *  above sub-480p): any ready allowed copy first-frames sooner
     *  than a >720p progressive whose moov must land first, so a
     *  ready 540p must never lose the crown to a ready 1080p, and
     *  a ready 480p must never lose to a 720p fallback candidate
     *  under a 600p Data Saver/free cap. */
    fun crownScore(height: Int, maxHeight: Int = INSTANT_CROWN_HEIGHT): Int = when {
        height > maxHeight || height > INSTANT_CROWN_HEIGHT ->
            400 + minOf(height / 100, 79)
        height == INSTANT_CROWN_HEIGHT -> 3_000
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
     * (null = no ceiling), plus at most one truthful fallback
     * candidate per host when every proven band is above the
     * ceiling (see [bandsFor]). Bands come from proven quality options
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
        val playable = recipes.filter { it.downloadOnly != true }
        var hosts = playable.take(MAX_HOSTS)
        // APK4411 hole: the batch is best+2 (3 recipes) but only the
        // first MAX_HOSTS raced. When both were 1080p-only / seed-only,
        // the 1080p fallback crowned at once and the third copy's
        // allowed band was never tried (manual 480p then played).
        // Widen by the first later copy that proves an allowed band;
        // normal races keep the MAX_HOSTS data guard unchanged.
        val instantCeiling = minOf(maxHeight ?: INSTANT_CROWN_HEIGHT, INSTANT_CROWN_HEIGHT)
        val initialHeights = hosts.flatMap { bandsFor(it, fallbackBand, maxHeight) }
            .map { it.second }
        if (initialHeights.none { it in 1..instantCeiling }) {
            playable.drop(MAX_HOSTS).firstOrNull { recipe ->
                bandsFor(recipe, fallbackBand, maxHeight)
                    .any { it.second in 1..instantCeiling }
            }?.let { hosts = hosts + it }
        }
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
        // Truth height, not the label alone (APK4411): an option
        // labelled 720p with exact_height 1040 / mint_band 1080p /
        // band_map[720p]=1080p mints a 1080-category file. Racing it
        // as a 720 candidate crowned it instantly, then the player
        // showed AUTO-1080P black. Height is the max of every truth
        // field mintBandFor can seed from; the candidate band moves
        // to the truth category when they disagree, so the minted
        // band, warm guard and locked label all stay honest.
        // A seed-only / seed-unproven option is a mint guess, never
        // proven quality: it races fallback-only (height above the
        // ceiling) behind any proven allowed copy, and still plays
        // when it is the only copy (unknown quality must play).
        val recipeSeedOnly = recipe.bandTruth == "seed_unproven" ||
            recipe.bandTruth == "registry_claimed_unproven"
        fun truthBand(band: String, height: Int): String {
            val truthLabel = QualityCategory.labelForHeight(height)
            return if (truthLabel != null &&
                truthLabel != QualityCategory.labelOf(band)
            ) truthLabel else band.trim()
        }
        fun seedHeight(height: Int): Int =
            maxOf(height, (maxHeight ?: INSTANT_CROWN_HEIGHT) + 1, INSTANT_CROWN_HEIGHT + 1)
        val fromOptions = recipe.qualityOptions.orEmpty().mapNotNull { option ->
            val band = option.band?.trim()?.takeIf { it.isNotEmpty() }
                ?: option.qualityCategory?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val mapSeed = recipe.bandMap.orEmpty().entries.firstOrNull {
                it.key.trim().equals(band, ignoreCase = true) ||
                    it.key.trim().removeSuffix("p").equals(
                        band.removeSuffix("p"), ignoreCase = true,
                    ) ||
                    QualityCategory.labelOf(it.key) == QualityCategory.labelOf(band)
            }?.value
            val height = listOfNotNull(
                option.exactHeight?.takeIf { it > 0 },
                option.height?.takeIf { it > 0 },
                QualityCategory.heightOf(option.mintBand),
                QualityCategory.heightOf(option.exactBand),
                QualityCategory.heightOf(mapSeed),
                QualityCategory.heightOf(band),
                QualityCategory.heightOf(option.qualityCategory),
            ).maxOrNull() ?: return@mapNotNull null
            val seedOnly = recipeSeedOnly || option.seedOnly == true ||
                option.qualityTruth == "seed_unproven"
            if (seedOnly) band to seedHeight(height)
            else truthBand(band, height) to height
        }
        val fromRecipe = recipe.band?.trim()?.takeIf { it.isNotEmpty() }?.let { band ->
            val mapSeed = recipe.bandMap.orEmpty().entries.firstOrNull {
                it.key.trim().equals(band, ignoreCase = true) ||
                    it.key.trim().removeSuffix("p").equals(
                        band.removeSuffix("p"), ignoreCase = true,
                    ) ||
                    QualityCategory.labelOf(it.key) == QualityCategory.labelOf(band)
            }?.value
            val height = listOfNotNull(
                QualityCategory.heightOf(recipe.mintBand),
                QualityCategory.heightOf(recipe.exactBand),
                QualityCategory.heightOf(mapSeed),
                QualityCategory.heightOf(band),
            ).maxOrNull() ?: return@let null
            if (recipeSeedOnly) band to seedHeight(height)
            else truthBand(band, height) to height
        }
        // Recipe top band is a duplicate of an option tier, never a
        // separate candidate: option 720p/exact1040 + recipe band
        // 720p otherwise races a fake allowed 720 beside the truth.
        val known = (fromOptions.ifEmpty { listOfNotNull(fromRecipe) })
            .distinctBy { QualityCategory.labelForHeight(it.second) ?: it.first }
            .sortedByDescending { it.second }
        val allowed = known.filter { maxHeight == null || it.second <= maxHeight }
        if (allowed.isNotEmpty()) {
            val protocol = WireRecipe.normalizeProtocol(recipe.protocol)
            // HLS/DASH master adapts inside one manifest: race it
            // once at its highest allowed band.
            return if (protocol == "hls" || protocol == "dash") {
                allowed.take(1)
            } else {
                allowed
            }
        }
        if (known.isNotEmpty()) {
            // Every proven band is above the Auto ceiling (e.g. a
            // 1080p-only host under the 720p ceiling, Stranger
            // APK4406 shape). Never invent the plan's 480p band for
            // it: mintBandFor seeds the recipe's own 1080p tier, so
            // the fake 480p candidate crowned after the 700 ms
            // grace while the real 720p mint was still in flight,
            // and the player loaded the 1080p file under an
            // AUTO-480P label (black, ~5 MB moov). Race the lowest
            // proven band truthfully instead — crown/wait rules
            // keep it fallback-only behind any allowed candidate,
            // and a sole-copy title still plays honestly labelled.
            return listOf(known.minByOrNull { it.second }!!)
        }
        // No band truth at all: unknown quality must still play.
        return fallbackBandList(fallbackBand, maxHeight)
    }

    private fun fallbackBandList(
        fallbackBand: String?,
        maxHeight: Int?,
    ): List<Pair<String, Int>> {
        val band = fallbackBand?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        // No band truth: the plan band is only a mint seed, the file
        // may be any height (APK4411 AUTO-1080P). Race it fallback-
        // only behind proven allowed copies; sole copy still plays.
        val height = QualityCategory.heightOf(band) ?: INSTANT_CROWN_HEIGHT
        if (maxHeight != null && height > maxHeight) return emptyList()
        return listOf(band to maxOf(
            height, (maxHeight ?: INSTANT_CROWN_HEIGHT) + 1, INSTANT_CROWN_HEIGHT + 1,
        ))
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
    fun <T> crown(
        ready: List<Pair<Candidate, T>>,
        maxHeight: Int = INSTANT_CROWN_HEIGHT,
    ): Pair<Candidate, T>? =
        ready.maxWithOrNull(
            compareBy<Pair<Candidate, T>> { crownScore(it.first.height, maxHeight) }
                .thenBy { -it.first.hostIndex },
        )
}
