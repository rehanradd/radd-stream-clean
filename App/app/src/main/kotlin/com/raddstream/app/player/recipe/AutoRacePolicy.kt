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
    const val HIGHER_BAND_GRACE_MS: Long = 250L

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
    const val INSTANT_CANDIDATE_GRACE_MS: Long = 1_200L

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
    const val INSTANT_CANDIDATE_MAX_WAIT_MS: Long = 5_000L

    /** APK4634 Dhurandhar 35-50 s: the Auto race held only the
     *  best truth tier's first two hosts (vidrift + cineverse,
     *  both HLS 720, step-scaled mint budgets 14.5/24.5 s) while
     *  the best+2 third copy (vstream) never raced at all. The
     *  third host now hedges in after this delay — same hedge
     *  the plain wave race already pays — so a fast best copy
     *  still crowns alone (hedge cancelled before it mints) and
     *  a hanging best pair no longer owns the whole wait. */
    const val HEDGE_MS: Long = 1_200L

    /** Speculative (Home/Search/Similar/Press) races: only the
     *  primary band per recipe mints at t=0; secondary bands wait
     *  this long, so a fast primary crown cancels them pre-mint
     *  (APK4922: 57 mint attempts before Detail from all-band
     *  speculation). Detail-current/Play keep the full race. */
    const val LAZY_SECONDARY_MS: Long = 2_500L

    /** Worst-case bound for one Auto batch when the server holds
     *  more ranked copies: no ready candidate by here means the
     *  batch is slow-but-alive, and waiting out step-scaled
     *  per-recipe budgets (up to ~24.5 s) then re-racing the same
     *  batch in the plain race doubled the wait (Dhurandhar).
     *  The race answers AllFailed instead and the wave fetch
     *  brings fresh hosts. With no more copies server-side the
     *  deadline never applies — a slow sole batch still plays. */
    const val SOFT_DEADLINE_MS: Long = 9_000L

    /**
     * APK4673 Steps: a ready proven-none/unknown copy (vidout,
     * no subtitles) got only the 250ms higher-band grace while
     * the Urdu-proven vidrift mint was still pending, then
     * crowned and cancelled it — Urdu missing in player though
     * Detail claimed it. A strictly better track-truth pending
     * candidate holds the crown up to this bound (Detail warm
     * absorbs it; a hung proven copy still falls back after).
     */
    const val TRACK_TRUTH_MAX_WAIT_MS: Long = 4_000L
    const val TRACK_TRUTH_GRACE_STEP_MS: Long = 700L

    /** Keep waiting for a pending better-track copy? Bounded. */
    fun shouldWaitForTrackTruth(
        readyTrackTiers: List<Int>,
        betterTrackPending: Boolean,
        waitedMs: Long,
    ): Boolean =
        betterTrackPending &&
            readyTrackTiers.isNotEmpty() &&
            waitedMs < TRACK_TRUTH_MAX_WAIT_MS

    /** Soft deadline applies only when another wave truly exists. */
    fun softDeadlineApplies(
        hasMoreRecipes: Boolean?,
        totalRecipes: Int?,
        batchRecipes: Int,
        triedRecipes: Int,
    ): Boolean = hasMoreRecipes == true ||
        (totalRecipes != null && totalRecipes > batchRecipes + triedRecipes)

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

    /**
     * Lane B first-frame: may a pending candidate still beat the
     * ready set? Grace is only paid when the answer is yes — a
     * ready 540p with only 480p pending, or a ready 720p with
     * only 1080p pending, crowns at once instead of sitting out
     * the higher-band grace for a copy that cannot win. Truth
     * still beats speed: a pending better-proof candidate, a
     * pending higher crown score, and a pending first-frame
     * (<=ceiling) candidate behind a >ceiling ready copy all
     * keep the short grace.
     */
    fun pendingCanBeat(
        ready: List<Candidate>,
        pending: List<Candidate>,
        maxHeight: Int = INSTANT_CROWN_HEIGHT,
    ): Boolean {
        if (ready.isEmpty() || pending.isEmpty()) return false
        val bestReadyProof = ready.minOf { it.proofTier }
        if (pending.any { it.proofTier < bestReadyProof }) return true
        // Hedge truth: a pending correct-duration copy keeps the
        // grace over a ready unknown-duration hedge copy, so speed
        // alone never crowns the wrong-clip risk on a tie.
        val bestReadyDuration = ready.minOf { it.durationTier }
        if (pending.any {
                it.proofTier == bestReadyProof &&
                    it.durationTier < bestReadyDuration
            }
        ) return true
        // APK4643: a pending proven-track copy keeps the grace
        // over a ready unknown-track copy Detail never claimed.
        val bestReadyTrack = ready.minOf { it.trackTier }
        if (pending.any {
                it.proofTier == bestReadyProof &&
                    it.durationTier == bestReadyDuration &&
                    it.trackTier < bestReadyTrack
            }
        ) return true
        val waitCeiling = minOf(maxHeight, INSTANT_CROWN_HEIGHT)
        if (ready.all { it.height > waitCeiling } &&
            pending.any { isInstantCandidate(it, waitCeiling) }
        ) return true
        fun score(c: Candidate): Int = if (c.seedOnly) {
            val seedHeight = QualityCategory.heightOf(c.band) ?: 0
            if (seedHeight in 1..INSTANT_CROWN_HEIGHT) 430 + seedHeight / 100 else 415
        } else {
            crownScore(c.height, maxHeight)
        }
        val bestReadyScore = ready.maxOf { score(it) }
        return pending.any { score(it) > bestReadyScore }
    }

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
        /** Seed-only band: a mint guess, fallback-only for crown,
         *  but its band still names a possible <=720 tier, so a
         *  ready >720 copy must wait for it (APK4414). */
        val seedOnly: Boolean = false,
        /** 0 proven, 1 unknown, 2 conditional (census 24 Dec). */
        val proofTier: Int = 1,
        /** 0 correct duration, 1 unknown, 2 wrong (hedge seat). */
        val durationTier: Int = 1,
        /** 0 proven subtitles, 1 proven none, 2 unknown (APK4643). */
        val trackTier: Int = 2,
        /** Hedge-seat start delay; 0 races from the tap. */
        val hedgeDelayMs: Long = 0L,
        /** Lazy speculative band: delayed behind the primary. */
        val secondary: Boolean = false,
    )

    /** Pending candidate worth waiting for before crowning >ceiling. */
    fun isInstantCandidate(candidate: Candidate, waitCeiling: Int): Boolean =
        candidate.height <= waitCeiling ||
            (candidate.seedOnly &&
                (QualityCategory.heightOf(candidate.band) ?: Int.MAX_VALUE) <= waitCeiling)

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
        subtitleLanguage: String? = null,
        lazySecondaryBands: Boolean = false,
    ): List<Candidate> {
        // Fallback lane: a null ceiling defaults to 720 inside
        // the policy (a null caller raced 2160 in parallel,
        // stealing bandwidth from the 720 mint). Product Auto
        // callers pass 720/600 and that ceiling is strict beside
        // an allowed band: above-ceiling is never asked even
        // after the allowed band fails (Stranger4414Test pins
        // this); wave-2 brings more allowed copies instead.
        // An explicit higher ceiling keeps the legacy race
        // semantics: above-720 candidates crown fallback-only,
        // after every allowed band fails (AutoRaceTest pins
        // this). Sole above-ceiling copies keep their honest
        // seed candidate from bandsFor either way.
        val maxHeight = maxHeight ?: INSTANT_CROWN_HEIGHT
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
            bandsFor(recipe, fallbackBand, maxHeight).map { (band, height, seed) ->
                Candidate(recipe, band, height, index, seed, recipe.proofTier(), recipe.durationTier(), subtitleChainTier(recipe, subtitleLanguage))
            }
        }
        val all = perHost.flatten()
        fun bandH(c: Candidate) = QualityCategory.heightOf(c.band) ?: c.height
        val floored = if (all.any { bandH(it) >= 480 }) {
            all.filter { bandH(it) >= 480 }
        } else all
        var kept = floored
        while (kept.size > MAX_CANDIDATES) {
            val lastHost = kept.maxOf { it.hostIndex }
            // Drop seed/above-ceiling guesses before a proven
            // allowed band of the last host.
            val drop = kept.filter { it.hostIndex == lastHost }
                .minWithOrNull(
                    compareBy<Candidate> { if (it.seedOnly) 0 else 1 }
                        .thenBy { if (it.height > instantCeiling) 0 else 1 }
                        .thenBy { it.height },
                ) ?: break
            kept = kept - drop
        }
        // Dedupe exact mint work: the same recipe at the same band
        // (merged plans / hedge seat overlap) is one mint, never
        // two parallel attempts. Same recipe at different bands is
        // the intentional Auto race and stays.
        val deduped = kept.distinctBy {
            RecipePlan.recipeIdentityKey(it.recipe) + "|" +
                (QualityCategory.labelOf(it.band) ?: it.band.lowercase()) +
                "|" + it.seedOnly
        }
        if (!lazySecondaryBands) return deduped
        // One primary band per recipe at t=0 (best crown score);
        // every other band is secondary and delayed, so the
        // common fast-primary crown never mints it at all.
        val primaries = deduped.groupBy {
            RecipePlan.recipeIdentityKey(it.recipe) + "|" + it.hostIndex
        }.values.map { group ->
            group.maxWithOrNull(
                compareBy<Candidate> { crownScore(it.height, instantCeiling) }
                    .thenBy { if (it.seedOnly) 0 else 1 },
            )
        }.toSet()
        return deduped.map { c ->
            if (c in primaries) c else c.copy(
                secondary = true,
                hedgeDelayMs = maxOf(c.hedgeDelayMs, LAZY_SECONDARY_MS),
            )
        }
    }

    private fun bandsFor(
        recipe: WireRecipe,
        fallbackBand: String?,
        maxHeight: Int?,
    ): List<Triple<String, Int, Boolean>> {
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
        // APK4414: EVERY seed band races, not one collapsed guess.
        // distinctBy truth-height kept only the 720 seed (480 seed
        // collapsed into it), so Auto blacked/failed while manual
        // 480p played the tier Auto never asked for.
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
        fun mapSeedFor(band: String): String? =
            recipe.bandMap.orEmpty().entries.firstOrNull {
                it.key.trim().equals(band, ignoreCase = true) ||
                    it.key.trim().removeSuffix("p").equals(
                        band.removeSuffix("p"), ignoreCase = true,
                    ) ||
                    QualityCategory.labelOf(it.key) == QualityCategory.labelOf(band)
            }?.value
        val fromOptions = recipe.qualityOptions.orEmpty().filterNotNull().mapNotNull { option ->
            val band = option.band?.trim()?.takeIf { it.isNotEmpty() }
                ?: option.qualityCategory?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val height = listOfNotNull(
                option.exactHeight?.takeIf { it > 0 },
                option.height?.takeIf { it > 0 },
                QualityCategory.heightOf(option.mintBand),
                QualityCategory.heightOf(option.exactBand),
                QualityCategory.heightOf(mapSeedFor(band)),
                QualityCategory.heightOf(band),
                QualityCategory.heightOf(option.qualityCategory),
            ).maxOrNull() ?: return@mapNotNull null
            val seedOnly = recipeSeedOnly || option.seedOnly == true ||
                option.qualityTruth == "seed_unproven"
            if (seedOnly) Triple(band, seedHeight(height), true)
            else Triple(truthBand(band, height), height, false)
        }
        val fromRecipe = recipe.band?.trim()?.takeIf { it.isNotEmpty() }?.let { band ->
            val height = listOfNotNull(
                QualityCategory.heightOf(recipe.mintBand),
                QualityCategory.heightOf(recipe.exactBand),
                QualityCategory.heightOf(mapSeedFor(band)),
                QualityCategory.heightOf(band),
            ).maxOrNull() ?: return@let null
            if (recipeSeedOnly) Triple(band, seedHeight(height), true)
            else Triple(truthBand(band, height), height, false)
        }
        // Recipe top band is a duplicate of an option tier, never a
        // separate candidate: option 720p/exact1040 + recipe band
        // 720p otherwise races a fake allowed 720 beside the truth.
        // Proven tiers dedupe by truth category; seed guesses dedupe
        // by their own band so 480/720 seeds both race.
        val known = (fromOptions.ifEmpty { listOfNotNull(fromRecipe) })
            .distinctBy {
                if (it.third) "seed:" + (QualityCategory.labelOf(it.first) ?: it.first)
                else QualityCategory.labelForHeight(it.second) ?: it.first
            }
            .sortedByDescending { it.second }
        val allowed = known.filter { !it.third && (maxHeight == null || it.second <= maxHeight) }
        // Seed bands at/below the first-frame ceiling ride along
        // fallback-only even beside proven allowed bands: if the
        // proven 720 mint dies, the 480 seed is already racing
        // instead of crowning the 1080 fallback.
        val seedFallback = known.filter {
            it.third && (QualityCategory.heightOf(it.first) ?: Int.MAX_VALUE) <=
                minOf(maxHeight ?: INSTANT_CROWN_HEIGHT, INSTANT_CROWN_HEIGHT)
        }
        if (allowed.isNotEmpty()) {
            val protocol = WireRecipe.normalizeProtocol(recipe.protocol)
            // HLS/DASH master adapts inside one manifest: race it
            // once at its highest allowed band.
            val proven = if (protocol == "hls" || protocol == "dash") {
                allowed.take(1)
            } else {
                allowed
            }
            return proven + seedFallback.filter { seed ->
                proven.none { QualityCategory.labelOf(it.first) == QualityCategory.labelOf(seed.first) }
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
            // Seed-only copies race every seed band (above).
            val provenAbove = known.filter { !it.third }
            val seeds = known.filter { it.third }
            return seeds + listOfNotNull(provenAbove.minByOrNull { it.second })
        }
        // No band truth at all: unknown quality must still play.
        return fallbackBandList(fallbackBand, maxHeight)
    }

    private fun fallbackBandList(
        fallbackBand: String?,
        maxHeight: Int?,
    ): List<Triple<String, Int, Boolean>> {
        val band = fallbackBand?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        // No band truth: the plan band is only a mint seed, the file
        // may be any height (APK4411 AUTO-1080P). Race it fallback-
        // only behind proven allowed copies; sole copy still plays.
        // APK4414: also race the 480 seed beside a >480 plan band —
        // the unknown copy may carry only the low tier manual plays.
        val height = QualityCategory.heightOf(band) ?: INSTANT_CROWN_HEIGHT
        if (maxHeight != null && height > maxHeight) return emptyList()
        fun seed(b: String, h: Int) = Triple(b, maxOf(
            h, (maxHeight ?: INSTANT_CROWN_HEIGHT) + 1, INSTANT_CROWN_HEIGHT + 1,
        ), true)
        return if (height > 480) listOf(seed(band, height), seed("480p", 480))
        else listOf(seed(band, height))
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
        rangeSupported: (T) -> Boolean? = { null },
    ): Pair<Candidate, T>? =
        ready.maxWithOrNull(
            // Proven before conditional at any band: a conditional
            // 720 seed never crowns over a proven copy.
            compareBy<Pair<Candidate, T>> { -it.first.proofTier }
                // Correct duration beats unknown beats wrong: the
                // hedge copy never crowns over a ready correct one.
                .thenBy { -it.first.durationTier }
                // Proven subtitles beat unknown tracks at a tie.
                .thenBy { -it.first.trackTier }
                // Range-supported beats unknown beats no-range.
                .thenBy {
                    when (rangeSupported(it.second)) {
                        true -> 2; null -> 1; false -> 0
                    }
                }
                .thenBy {
                // Seed <=720 beats a proven >720 fallback (it may
                // first-frame), loses to any proven allowed band.
                if (it.first.seedOnly) {
                    // APK4423: a >720 seed guess must lose to every
                    // <=720 seed (720 seed and 1080 seed tied at 437,
                    // host order crowned the 1080 label). It still
                    // beats a proven >720 fallback: its file may be low.
                    val seedHeight = QualityCategory.heightOf(it.first.band) ?: 0
                    if (seedHeight in 1..INSTANT_CROWN_HEIGHT) {
                        430 + seedHeight / 100
                    } else {
                        415
                    }
                } else {
                    crownScore(it.first.height, maxHeight)
                }
            }.thenBy { -it.first.hostIndex },
        )
}
