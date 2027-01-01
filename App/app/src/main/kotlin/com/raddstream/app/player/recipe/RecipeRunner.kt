package com.raddstream.app.player.recipe

import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsEvent
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.http.LegHostFallback
import com.raddstream.app.http.LegHostRegistry
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.PlayRaceCrown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

/**
 * Detail API/mint proof counters, no URLs or credentials.
 *
 * [bundleApiCalls] is the WIRE count: incremented only in
 * CatalogRepository.fetchPlayV2Uncached, immediately before the
 * /api/v2/play request. Logical Detail asks, in-flight joins and
 * fresh-cache hits have their own counters, so a joined/cached ask
 * can never be misread as a second API call (APK4918 log flaw:
 * bundleApiCall=1 and =2 for release 351, 43 ms apart, with no way
 * to tell wire from logical). [mintAttempts] counts actual
 * RecipeEngine.mint calls, including retries/re-mints.
 */
object DetailApiCount {
    val mintAttempts = AtomicLong(0)
    val bundleApiCalls = AtomicLong(0)
    val bundleLogicalCalls = AtomicLong(0)
    val bundleJoins = AtomicLong(0)
    val bundleCacheHits = AtomicLong(0)
    val mintRaceStarts = AtomicLong(0)
    val mintRaceJoins = AtomicLong(0)
    val mintRaceReplacements = AtomicLong(0)
    /** Mint-storm guard truth (31 Dec 2026): doors that joined
     *  an in-flight mint, reused a still-valid minted URL, or
     *  failed fast inside a host 429 cooldown instead of
     *  minting again. mintAttempts counts only real walks. */
    val mintSingleFlightJoins = AtomicLong(0)
    val mintCacheHits = AtomicLong(0)
    val mintCooldownSkips = AtomicLong(0)

    data class Snapshot(
        val mintAttempts: Long,
        val bundleApiCalls: Long,
        val bundleLogicalCalls: Long,
        val bundleJoins: Long,
        val bundleCacheHits: Long,
        val mintRaceStarts: Long,
        val mintRaceJoins: Long,
        val mintRaceReplacements: Long,
        val mintSingleFlightJoins: Long,
        val mintCacheHits: Long,
        val mintCooldownSkips: Long,
    )

    fun snapshot(): Snapshot = Snapshot(
        mintAttempts = mintAttempts.get(),
        bundleApiCalls = bundleApiCalls.get(),
        bundleLogicalCalls = bundleLogicalCalls.get(),
        bundleJoins = bundleJoins.get(),
        bundleCacheHits = bundleCacheHits.get(),
        mintRaceStarts = mintRaceStarts.get(),
        mintRaceJoins = mintRaceJoins.get(),
        mintRaceReplacements = mintRaceReplacements.get(),
        mintSingleFlightJoins = mintSingleFlightJoins.get(),
        mintCacheHits = mintCacheHits.get(),
        mintCooldownSkips = mintCooldownSkips.get(),
    )

    /** Test/proof-window reset; production proof diffs snapshots. */
    fun reset() {
        mintAttempts.set(0)
        bundleApiCalls.set(0)
        bundleLogicalCalls.set(0)
        bundleJoins.set(0)
        bundleCacheHits.set(0)
        mintRaceStarts.set(0)
        mintRaceJoins.set(0)
        mintRaceReplacements.set(0)
        mintSingleFlightJoins.set(0)
        mintCacheHits.set(0)
        mintCooldownSkips.set(0)
    }

    fun logSnapshot(reason: String) {
        val s = snapshot()
        runCatching {
            android.util.Log.d(
                "DetailApiCount",
                "snapshot reason=$reason mintAttempts=${s.mintAttempts} " +
                    "bundleWire=${s.bundleApiCalls} bundleLogical=${s.bundleLogicalCalls} " +
                    "bundleJoins=${s.bundleJoins} bundleCacheHits=${s.bundleCacheHits} " +
                    "mintRaceStarts=${s.mintRaceStarts} mintRaceJoins=${s.mintRaceJoins} " +
                    "mintRaceReplacements=${s.mintRaceReplacements} " +
                    "mintJoins=${s.mintSingleFlightJoins} " +
                    "mintCacheHits=${s.mintCacheHits} " +
                    "mintCooldownSkips=${s.mintCooldownSkips}",
            )
        }
    }
}

/**
 * Downloadable saver shapes. There is no DASH saver: an MPD can
 * play (ExoPlayer) but neither the HLS segment-merge nor the
 * progressive file saver can save it, so a download mint must
 * never crown a DASH copy — labelled, or proven by its body.
 */
internal val DOWNLOADABLE_PROTOCOLS = setOf("hls", "progressive")

/**
 * Protocol waves for a download mint, in try order: the wanted
 * saver shape, unknown-protocol copies (their probe body decides),
 * then the other downloadable shape (cross-protocol conversion
 * owns that landing). DASH-labelled copies are in NO wave, and a
 * DASH want has no waves at all — mixed hls+dash saves the hls,
 * dash-only fails instead of saving an MPD as a file. Pure.
 */
internal fun downloadProtocolWaves(
    ordered: List<WireRecipe>,
    wanted: String?,
): List<List<WireRecipe>> {
    if (wanted == "dash") return emptyList()
    // Batch B: can_download=false is play-only, in no download
    // wave whatever its protocol or pin.
    val eligible = ordered.filter {
        it.downloadEligible() &&
            WireRecipe.normalizeProtocol(it.protocol) != "dash"
    }
    if (wanted == null) return listOf(eligible).filter { it.isNotEmpty() }
    return listOf(
        eligible.filter { WireRecipe.normalizeProtocol(it.protocol) == wanted },
        eligible.filter { WireRecipe.normalizeProtocol(it.protocol) == null },
        eligible.filter {
            val p = WireRecipe.normalizeProtocol(it.protocol)
            p != null && p != wanted && p in DOWNLOADABLE_PROTOCOLS
        },
    ).filter { it.isNotEmpty() }
}

/**
 * Hybrid recipe engine — the runner (spec `hybrid-recipe-wire-spec-20261210.md` §2–§4).
 *
 * Tries the ranked recipes in order with NO server round-trip between
 * attempts: stale recipes are skipped (and reported as `stale`), each
 * recipe gets up to `max_attempts` (max 2), and the first mint wins.
 * Every failure is reported fire-and-forget; the runner never blocks
 * playback on a report call.
 *
 * The runner mints; it does not play. The caller sends the `played`
 * report when playback actually starts, and the `expired` report when
 * a minted URL dies mid-play — the runner only exposes those calls.
 */
class RecipeRunner(
    private val engine: RecipeEngine = RecipeEngine(),
    private val transport: RecipeTransport = OkHttpRecipeTransport(),
    private val reporter: RecipeReporter? = null,
    private val clockMs: () -> Long = System::currentTimeMillis,
    /** Probe seed cap for speculative mobile races (32/64 KiB);
     *  Play's own runner keeps the full probe. */
    private val probeSeedBytesCap: Int = PROBE_MAX_BODY_BYTES,
    /** Host Debug only: per-leg probe lines (host/ext/status, no URLs). */
    private val probeObserver: ((String) -> Unit)? = null,
    /** Host Debug header A/B variant; play/download keep "corrected". */
    private val headerVariant: String = "corrected",
    /** Mint-storm guard shared by every door (warm/play/
     *  download/retry each build their own runner, so the
     *  single-flight + reuse + 429-cooldown state must live
     *  process-wide, not per runner). Tests inject their own. */
    private val mintGate: MintSingleFlight = MintSingleFlight.shared,
) {
    private fun observe(line: String) {
        runCatching { probeObserver?.invoke(line) }
    }

    private fun variantHeaders(
        raw: Map<String, String>, fileUrl: String,
    ): Map<String, String> = com.raddstream.app.diagnostics.applyHeaderVariant(
        headerVariant, raw,
        HttpHeaders.correctedMediaHeaders(raw, fileUrl),
    )

    private fun registerMintedHeaders(minted: MintedRecipe) {
        UrlHeaderRegistry.shared.register(minted.fileUrl, minted.headers)
        minted.audioUrl?.let { UrlHeaderRegistry.shared.register(it, minted.headers) }
        minted.subtitleUrl?.let { UrlHeaderRegistry.shared.register(it, minted.headers) }
    }
    private val probeCap: Int =
        probeSeedBytesCap.coerceIn(8 * 1024, PROBE_MAX_BODY_BYTES)

    // Lazy secondary escalation: speculative races delay secondary
    // bands 2.5s so a fast primary crown cancels them pre-mint.
    // A fast-failing primary or Detail/Play adoption must release
    // them at once instead of idling out the lazy timer.
    @Volatile
    private var lazySecondaryRelease = CompletableDeferred<Unit>()

    fun releaseLazySecondaries() {
        lazySecondaryRelease.complete(Unit)
    }

    /** What a full rank walk produced. */
    sealed class MintAttempt {
        /** A recipe minted; the caller may start playback with it. */
        data class Minted(val minted: MintedRecipe) : MintAttempt()

        /**
         * Every recipe this attempt raced failed (or was stale);
         * the failures are the detail. [racedRecipeIds] names the
         * copies actually raced — an Auto race only races its
         * candidate subset, so wave bookkeeping must not mark the
         * whole plan tried and drop untried copies it re-serves.
         * Null = attempt did not name its raced set (custom first
         * attempt); empty = raced, but no copy carried an id.
         * [softDeadlineHit] = Auto race stopped slow-but-alive
         * candidates for a wave fetch, not a true all-failed.
         */
        data class AllFailed(
            val failures: List<AttemptFailure>,
            val racedRecipeIds: List<String>? = null,
            val softDeadlineHit: Boolean = false,
        ) : MintAttempt()
    }

    /** One recipe's outcome inside a rank walk, for the UI/log. */
    data class AttemptFailure(
        val recipeId: String?,
        val failure: RecipeFailure,
    )

    /**
     * Walk [plan] in rank order and mint the first working file URL.
     *
     * 3864: the timeout is PER RECIPE, never for the whole walk. The old
     * callers wrapped the whole walk in one 15-20 s timeout, so a hanging
     * rank-1 host (vidout) cancelled the walk before cineverse/vidrift
     * were ever tried. A recipe that refuses (403/404), errors or times
     * out is recorded and the NEXT recipe is tried, until every recipe
     * has had its turn exactly once (x its max_attempts).
     */
    suspend fun mintForPlay(
        plan: RecipePlan,
        perRecipeTimeoutMs: Long = DEFAULT_PER_RECIPE_TIMEOUT_MS,
        skipRecipeIds: Set<String> = emptySet(),
        autoRace: Boolean = false,
        autoMaxHeight: Int? = null,
        speculative: Boolean = false,
    ): MintAttempt {
        val ordered = plan.ordered().filter { it.recipeId !in skipRecipeIds }
        var plainRecipes = ordered
        var priorFailure: MintAttempt.AllFailed? = null
        if (autoRace) {
            when (val auto = raceAutoBands(
                plan, ordered, perRecipeTimeoutMs, autoMaxHeight, speculative,
            )) {
                is MintAttempt.Minted -> return auto
                is MintAttempt.AllFailed -> {
                    // Soft deadline defers to the wave fetch (more
                    // copies exist server-side; untried plan copies
                    // stay wave-eligible via racedRecipeIds). A true
                    // all-failed candidate subset must not give up
                    // while untried copies remain in this same plan
                    // (lower truth tier, past the host cap / hedge
                    // seat, language fallback): plain-race only
                    // those, never re-race the failed candidates.
                    if (auto.softDeadlineHit) return auto
                    val racedIds = auto.racedRecipeIds.orEmpty().toSet()
                    val untried = ordered.filter {
                        it.recipeId.isNullOrBlank() || it.recipeId !in racedIds
                    }
                    if (untried.isEmpty()) return auto
                    plainRecipes = untried
                    priorFailure = auto
                }
                null -> Unit
            }
            // No multi-band candidate set (single band / no band
            // truth): the plain host race below is already the
            // fastest honest start. APK4414: cap its band at the
            // Auto ceiling — a plan staged at 1080 (Auto tap /
            // next-ep) otherwise plain-minted 1080 exact after a
            // single-height race failed, AUTO1080 black again.
            val ceiling = minOf(
                autoMaxHeight ?: AutoRacePolicy.INSTANT_CROWN_HEIGHT,
                AutoRacePolicy.INSTANT_CROWN_HEIGHT,
            )
            val planHeight = com.raddstream.app.data.QualityCategory
                .heightOf(plan.band) ?: 0
            if (planHeight > ceiling) {
                return mergePriorFailure(
                    priorFailure,
                    mintInOrder(
                        plan.copy(band = "${ceiling}p"), plainRecipes,
                        perRecipeTimeoutMs,
                        raceLimit = PLAY_RACE_MAX_RECIPES,
                        allowLanguageFallback = true,
                    ),
                )
            }
        }
        return mergePriorFailure(
            priorFailure,
            mintInOrder(
                plan, plainRecipes, perRecipeTimeoutMs,
                raceLimit = PLAY_RACE_MAX_RECIPES,
                allowLanguageFallback = true,
            ),
        )
    }

    /** Plain-race verdict after an Auto subset all-failed: a mint
     *  stands alone; a second all-failed merges both failure sets
     *  and raced ids so wave exclusion sees every dead copy. */
    private fun mergePriorFailure(
        prior: MintAttempt.AllFailed?,
        attempt: MintAttempt,
    ): MintAttempt {
        if (prior == null || attempt is MintAttempt.Minted) return attempt
        val failed = attempt as MintAttempt.AllFailed
        return MintAttempt.AllFailed(
            failures = prior.failures + failed.failures,
            racedRecipeIds = (
                prior.racedRecipeIds.orEmpty() + failed.racedRecipeIds.orEmpty()
                ).distinct(),
        )
    }

    /**
     * Auto all-band race: best copies x every allowed band mint+
     * probe in parallel, first ready starts the higher-band grace
     * window ([AutoRacePolicy.HIGHER_BAND_GRACE_MS]), highest band
     * ready inside it wins and locks, losers cancel at once.
     * Null = not a multi-band race, caller falls to the plain
     * host race. AllFailed = every candidate truly failed (or the
     * soft deadline stopped them); it names the raced candidate
     * ids so the caller plain-races untried plan copies first,
     * then wave-fetches more copies exactly as before.
     */
    private suspend fun raceAutoBands(
        plan: RecipePlan,
        ordered: List<WireRecipe>,
        perRecipeTimeoutMs: Long,
        autoMaxHeight: Int?,
        speculative: Boolean = false,
    ): MintAttempt? {
        val languageOk = ordered.filter { plan.matchesAudioLanguage(it) }
        // Proof truth groups first, like mintInOrder: a wrong/
        // stale/mirror copy never races a correct fresh one.
        val bestTier = languageOk.minWithOrNull(
            compareBy<WireRecipe> { it.downloadOnly == true }
                .thenBy { it.proofTier() }
                .thenBy { it.durationTier() }
                .thenBy { plan.subtitleTier(it) }
                .thenBy { it.proofStale == true },
        ) ?: return null
        var tier = languageOk.filter {
            (it.downloadOnly == true) == (bestTier.downloadOnly == true) &&
                it.proofTier() == bestTier.proofTier() &&
                it.durationTier() == bestTier.durationTier() &&
                plan.subtitleTier(it) == plan.subtitleTier(bestTier) &&
                (it.proofStale == true) == (bestTier.proofStale == true)
        }
        var candidates = AutoRacePolicy.candidates(tier, plan.band, autoMaxHeight, plan.subtitleLanguage, lazySecondaryBands = speculative)
        // Best truth tier above the Auto ceiling only (1080p-only
        // fresh copy) while a lower tier holds an allowed band:
        // widen the race so the allowed copy can crown instead of
        // the above-ceiling copy winning by tier exclusion and
        // black-screening first click. Crown score still keeps
        // above-ceiling fallback-only behind any allowed ready copy.
        val ceiling0 = minOf(
            autoMaxHeight ?: AutoRacePolicy.INSTANT_CROWN_HEIGHT,
            AutoRacePolicy.INSTANT_CROWN_HEIGHT,
        )
        if (candidates.none { it.height <= ceiling0 }) {
            val widened = AutoRacePolicy.candidates(
                languageOk, plan.band, autoMaxHeight, plan.subtitleLanguage,
                lazySecondaryBands = speculative,
            )
            if (widened.any { it.height <= ceiling0 }) {
                tier = languageOk
                candidates = widened
            }
        }
        if (candidates.isEmpty()) return null
        // Crown/wait ceiling: an explicit Auto cap, else the 720p
        // first-frame band. Candidates above it are truthful
        // fallback only (1080p-only host), never fake-labelled.
        // APK4423: Auto ceiling is 720 on every device — a caller
        // passing a higher cap must not crown 1080 over a ready 720.
        val ceiling = minOf(
            autoMaxHeight ?: AutoRacePolicy.INSTANT_CROWN_HEIGHT,
            AutoRacePolicy.INSTANT_CROWN_HEIGHT,
        )
        // Wait/grace threshold: a cap above 720 (tablet/premium
        // 1080) must still wait for a pending 720 first-frame
        // candidate; a cap below 720 (Data Saver 600) waits for
        // an at-or-below-cap candidate. Crown score keeps its
        // own ceiling rule.
        val waitCeiling = minOf(ceiling, AutoRacePolicy.INSTANT_CROWN_HEIGHT)
        // Single-height set (Auto ceiling 720p on a 720+1080 title):
        // race that exact band anyway — returning null minted the
        // plan's 480p band exact against a copy with no 480p tier.
        // All-failed single-height returns null below so the plain
        // host race still gets its tier-2 fallback, as before.
        val singleHeight = AutoRacePolicy.heights(candidates).size < 2
        // APK4634 hedge seat: best+2 means three hosts. The Auto
        // race capped at MAX_HOSTS=2 inside the best truth tier,
        // so Dhurandhar's third copy (vstream, unknown duration)
        // never raced while vidrift+cineverse burned step-scaled
        // budgets. The first not-yet-racing copy hedges in after
        // HEDGE_MS (plain wave race pays the same hedge); crown
        // truth (proof, then duration) keeps it behind a ready
        // correct copy, and a fast best copy cancels it pre-mint.
        if (candidates.mapNotNull { it.recipe.recipeId }.distinct().size < 3) {
            val racingIds = candidates.mapNotNull { it.recipe.recipeId }.toSet()
            val hedgeRecipe = languageOk.firstOrNull {
                it.recipeId != null && it.recipeId !in racingIds &&
                    it.downloadOnly != true
            }
            if (hedgeRecipe != null) {
                val seats = (AutoRacePolicy.MAX_CANDIDATES - candidates.size)
                    .coerceAtLeast(0)
                candidates = candidates + AutoRacePolicy.candidates(
                    listOf(hedgeRecipe), plan.band, autoMaxHeight, plan.subtitleLanguage,
                    lazySecondaryBands = speculative,
                ).take(seats).map {
                    it.copy(
                        hostIndex = 2,
                        hedgeDelayMs = maxOf(it.hedgeDelayMs, AutoRacePolicy.HEDGE_MS),
                    )
                }
            }
        }
        // Soft deadline (see AutoRacePolicy.SOFT_DEADLINE_MS):
        // only when a fresh wave exists server-side.
        val softDeadlineMs: Long? = if (AutoRacePolicy.softDeadlineApplies(
                plan.hasMoreRecipes, plan.totalRecipes,
                ordered.size, plan.triedRecipeIds.orEmpty().size,
            )
        ) {
            // Injected timeout (tests) stays exact, same seam as
            // mintAndProbe's effective timeout.
            val budgetMs = if (perRecipeTimeoutMs == DEFAULT_PER_RECIPE_TIMEOUT_MS) {
                AutoRacePolicy.SOFT_DEADLINE_MS
            } else {
                perRecipeTimeoutMs
            }
            clockMs() + budgetMs
        } else {
            null
        }
        DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
            summary = "Auto band race start: " + candidates.size + " candidates",
            detail = "bands=" + AutoRacePolicy.heights(candidates).joinToString(",") +
                " hosts=" + candidates.mapNotNull { it.recipe.host }.distinct().joinToString(",")))
        if (speculative) lazySecondaryRelease = CompletableDeferred()
        val failures = ArrayList<AttemptFailure>()
        val ready = ArrayList<Pair<AutoRacePolicy.Candidate, MintedRecipe>>()
        val topHeight = candidates.maxOf { it.height }
        return coroutineScope {
            val jobs = candidates.mapIndexed { index, candidate ->
                async {
                    // Host-rank stagger plus identity hedge: a
                    // progressive copy (moov wait) starts behind
                    // correct HLS candidates of the same race.
                    val startDelayMs = candidate.hedgeDelayMs +
                        candidate.hostIndex * RANK_STAGGER_MS +
                        raceStaggerMs(
                            candidate.recipe,
                            candidates.map { it.recipe },
                            candidate.hostIndex, 0L,
                            plan.subtitleLanguage,
                        )
                    if (candidate.secondary) {
                        // Escalation: primary failure / adoption
                        // releases the lazy wait early; otherwise
                        // the full lazy timer applies as before.
                        withTimeoutOrNull(startDelayMs) {
                            lazySecondaryRelease.await()
                        }
                    } else {
                        delay(startDelayMs)
                    }
                    val result = try {
                        mintAndProbe(
                            plan.copy(band = candidate.band), candidate.recipe,
                            perRecipeTimeoutMs, band = candidate.band, exactBand = true, deepProbe = true,
                        )
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        null to AttemptFailure(candidate.recipe.recipeId, RecipeFailure(
                            RecipeErrorClass.NETWORK, 0,
                            detail = "recipe threw: ${e.javaClass.simpleName}"))
                    }
                    candidate to result
                }
            }
            val pending = jobs.toMutableList()
            var graceDeadlineMs: Long? = null
            var firstReadyAtMs: Long? = null
            var deadlineHit = false
            while (pending.isNotEmpty()) {
                val deadline = graceDeadlineMs
                val graceWaitMs = deadline?.let { it - clockMs() }
                val softWaitMs = if (ready.isEmpty()) {
                    softDeadlineMs?.let { it - clockMs() }
                } else null
                val waitMs = listOfNotNull(graceWaitMs, softWaitMs)
                    .minOrNull()
                if (waitMs != null && waitMs <= 0) {
                    // Soft deadline with nothing ready: stop this
                    // batch, wave fetch brings fresh hosts instead
                    // of waiting out step-scaled mint budgets.
                    if (ready.isEmpty() && softDeadlineMs != null &&
                        clockMs() >= softDeadlineMs
                    ) {
                        deadlineHit = true
                        break
                    }
                    // Grace expiry must not crown a >720p-only ready
                    // set while a 720p mint is still in flight
                    // (APK4406 Stranger AUTO-1080P black): extend in
                    // grace steps up to the policy bound. A ready
                    // <=720p copy, a failed 720p, or the bound all
                    // crown here exactly as before.
                    val instantPending = pending.any { job ->
                        AutoRacePolicy.isInstantCandidate(
                            candidates[jobs.indexOf(job)], waitCeiling,
                        )
                    }
                    val waitedMs = clockMs() - (firstReadyAtMs ?: clockMs())
                    // APK4673: proven-subtitle (Urdu chain) copy
                    // still minting holds a proven-none/unknown
                    // ready copy, bounded — 250ms grace crowned
                    // vidout and cancelled vidrift (Steps).
                    val bestReadyTrack = ready.minOfOrNull { it.first.trackTier }
                    val betterTrackPending = bestReadyTrack != null &&
                        pending.any { job ->
                            val other = candidates[jobs.indexOf(job)]
                            other.trackTier < bestReadyTrack &&
                                other.proofTier <= ready.minOf { it.first.proofTier } &&
                                AutoRacePolicy.isInstantCandidate(other, waitCeiling)
                        }
                    val waitInstant = AutoRacePolicy.shouldWaitForInstant(
                        ready.map { it.first.height }, instantPending, waitedMs,
                        maxHeight = waitCeiling,
                    )
                    val waitTrack = AutoRacePolicy.shouldWaitForTrackTruth(
                        ready.map { it.first.trackTier }, betterTrackPending, waitedMs,
                    )
                    if (!waitInstant && !waitTrack) break
                    graceDeadlineMs = minOf(
                        (firstReadyAtMs ?: clockMs()) + maxOf(
                            if (waitInstant) {
                                AutoRacePolicy.INSTANT_CANDIDATE_MAX_WAIT_MS
                            } else 0L,
                            if (waitTrack) {
                                AutoRacePolicy.TRACK_TRUTH_MAX_WAIT_MS
                            } else 0L,
                        ),
                        clockMs() + AutoRacePolicy.TRACK_TRUTH_GRACE_STEP_MS,
                    )
                    continue
                }
                val done = withTimeoutOrNull(waitMs ?: Long.MAX_VALUE) {
                    select<Pair<Deferred<Pair<AutoRacePolicy.Candidate, Pair<MintedRecipe?, AttemptFailure?>>>, Pair<AutoRacePolicy.Candidate, Pair<MintedRecipe?, AttemptFailure?>>>> {
                        pending.forEach { job -> job.onAwait { job to it } }
                    }
                } ?: continue // grace expired: loop top extends or crowns
                pending.remove(done.first)
                val (candidate, result) = done.second
                val (minted, failure) = result
                if (minted != null) {
                    ready += candidate to minted
                    val betterProofPending = pending.any { job ->
                        val other = candidates[jobs.indexOf(job)]
                        (other.proofTier < candidate.proofTier ||
                            (other.proofTier == candidate.proofTier &&
                                other.durationTier < candidate.durationTier) ||
                            (other.proofTier == candidate.proofTier &&
                                other.durationTier == candidate.durationTier &&
                                other.trackTier < candidate.trackTier)) &&
                            AutoRacePolicy.isInstantCandidate(other, waitCeiling)
                    }
                    if (!betterProofPending &&
                        AutoRacePolicy.shouldCrownImmediately(
                            candidate.height, topHeight,
                            // Fallback lane: only a PENDING instant
                            // candidate delays the crown. A failed
                            // 720 in the candidate list kept a ready
                            // fallback waiting a pointless grace.
                            hasInstantCandidate = pending.any { job ->
                                AutoRacePolicy.isInstantCandidate(
                                    candidates[jobs.indexOf(job)], waitCeiling,
                                )
                            },
                            maxHeight = ceiling,
                        )
                    ) break
                    // Lane B: grace only when a pending candidate
                    // can still beat the ready set. A ready 540p
                    // with only 480p pending (or ready 720p with
                    // only 1080p pending) sat out the full grace
                    // for a copy that could never crown.
                    val pendingCandidates = pending.map { job ->
                        candidates[jobs.indexOf(job)]
                    }
                    if (!AutoRacePolicy.pendingCanBeat(
                            ready.map { it.first }, pendingCandidates,
                            maxHeight = ceiling,
                        )
                    ) break
                    if (firstReadyAtMs == null) firstReadyAtMs = clockMs()
                    if (graceDeadlineMs == null) {
                        // Pending = an allowed-band job still in
                        // flight (not ready, not failed): give its
                        // mint real time before an above-ceiling
                        // probe winner crowns.
                        val instantPending = pending.any { job ->
                            AutoRacePolicy.isInstantCandidate(
                                candidates[jobs.indexOf(job)], waitCeiling,
                            )
                        }
                        graceDeadlineMs = clockMs() + AutoRacePolicy.graceMs(
                            candidate.height, instantPending, maxHeight = waitCeiling,
                        )
                    }
                } else if (failure != null) {
                    failures += failure
                    // Primary died fast with nothing ready: secondaries
                    // escalate now, not after the lazy timer.
                    if (!candidate.secondary && ready.isEmpty()) {
                        releaseLazySecondaries()
                    }
                }
            }
            // Crown once, cancel every loser at once: no loser
            // keeps spending data behind the playing copy.
            jobs.forEach { it.cancel() }
            val winner = AutoRacePolicy.crown(ready, maxHeight = ceiling) {
                it.rangeSupported
            }
            if (winner != null) {
                DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                    summary = "Auto band race winner: " + winner.first.band,
                    detail = "ready=" + ready.map { it.first.band } +
                        " graceMs=" + AutoRacePolicy.HIGHER_BAND_GRACE_MS,
                    host = winner.first.recipe.host))
                logWinner(winner.second, "auto")
                MintAttempt.Minted(winner.second)
            } else if (deadlineHit) {
                // Slow-but-alive batch + more waves server-side:
                // AllFailed wave-fetches fresh hosts. Returning
                // null here re-raced this same slow batch in the
                // plain race — the Dhurandhar double wait.
                MintAttempt.AllFailed(
                    failures + AttemptFailure(
                        candidates.firstOrNull()?.recipe?.recipeId,
                        RecipeFailure(
                            RecipeErrorClass.TIMEOUT, 0,
                            detail = "auto race soft deadline " +
                                AutoRacePolicy.SOFT_DEADLINE_MS + "ms",
                        ),
                    ),
                    racedRecipeIds = candidates
                        .mapNotNull { it.recipe.recipeId?.takeIf { id -> id.isNotBlank() } }
                        .distinct(),
                    softDeadlineHit = true,
                )
            } else if (singleHeight) {
                null
            } else {
                MintAttempt.AllFailed(
                    failures,
                    racedRecipeIds = candidates
                        .mapNotNull { it.recipe.recipeId?.takeIf { id -> id.isNotBlank() } }
                        .distinct(),
                )
            }
        }
    }

    /**
     * One winner line for every crown path (Auto race, plain
     * play race, manual, download): host/band/protocol/range/
     * duration only, never the minted URL or headers. Before
     * this only the Auto race logged, so most winners were
     * invisible in logcat and checker proof could not name
     * the copy that actually played/downloaded.
     */
    private fun logWinner(minted: MintedRecipe, mode: String) {
        runCatching {
            android.util.Log.i(
                "RaddWinner",
                "winner mode=" + mode +
                    " host=" + (minted.recipe.host ?: "?") +
                    " band=" + (minted.band ?: minted.recipe.band ?: "?") +
                    " protocol=" + (minted.recipe.protocol ?: "?") +
                    " range=" + (minted.rangeSupported?.toString() ?: "?") +
                    " durationS=" + (minted.recipe.durationS ?: -1),
            )
        }
    }

    /** Download mint: protocol must match downloader. Play race may
     *  win HLS vidout, progressive downloader then fails on playlist
     *  (Poison/Colombiana root cause). Filter same protocol only. */
    suspend fun mintForDownload(
        plan: RecipePlan,
        protocol: String?,
        perRecipeTimeoutMs: Long = DEFAULT_PER_RECIPE_TIMEOUT_MS,
        pinnedRecipeId: String? = null,
        pinnedCopyId: Long? = null,
    ): MintAttempt {
        val wanted = WireRecipe.normalizeProtocol(protocol)
            ?: WireRecipe.normalizeProtocol(plan.protocol)
        val ordered = plan.ordered()
        // Protocol waves are sequential, never one mixed race:
        // a fast other-protocol copy must not crown a download
        // whose downloader cannot save that shape (Stranger
        // Things S1E1 first attempt). Wanted first, unknown
        // second, other downloadable protocol only after both
        // truly fail. DASH is in no wave (no DASH saver): an
        // hls mint over dash-only copies fails here, and a
        // mixed hls+dash plan saves the hls copy.
        // Batch B proof gate: unproven copies (download tier 2)
        // ride only after every proven or unknown-truth eligible
        // copy, across protocols too. A wanted-protocol unproven
        // copy must not crown ahead of a proven other-protocol
        // copy; it still saves when nothing better exists.
        val waves = downloadProtocolWaves(
            ordered.filter { it.downloadProofTier() < 2 }, wanted,
        ) + downloadProtocolWaves(
            ordered.filter { it.downloadProofTier() >= 2 }, wanted,
        )
        if (waves.isEmpty()) {
            // Name the refusal per copy so the caller's failure
            // line is classifiable, not an empty mystery.
            val dashOnly = wanted == "dash" || ordered.any {
                WireRecipe.normalizeProtocol(it.protocol) == "dash"
            }
            val playOnly = ordered.any { !it.downloadEligible() }
            return MintAttempt.AllFailed(
                if (!dashOnly && !playOnly) emptyList() else ordered.map { recipe ->
                    AttemptFailure(
                        recipe.recipeId,
                        RecipeFailure(
                            RecipeErrorClass.INVALID_RECIPE, 0,
                            detail = if (!recipe.downloadEligible()) {
                                "can_download false play only"
                            } else {
                                "dash manifest not downloadable"
                            },
                        ),
                    )
                },
            )
        }
        val failures = ArrayList<AttemptFailure>()
        val racedIds = ArrayList<String>()
        for (wave in waves) {
            val pinned = wave.filter {
                (!pinnedRecipeId.isNullOrBlank() && it.recipeId == pinnedRecipeId) ||
                    (pinnedCopyId != null && it.copyId == pinnedCopyId)
            }
            val recipes = if (pinned.isEmpty()) wave else pinned + wave.filterNot { it in pinned }
            when (val attempt = mintInOrder(
                plan, recipes, perRecipeTimeoutMs,
                headStartMs = if (pinned.isEmpty()) 0L else MANUAL_HEAD_START_MS,
                raceLimit = PLAY_RACE_MAX_RECIPES,
                // Download same-copy truth stays sequential: a
                // hanging proven copy is never hedged past.
                hedge = false,
                // Probe gate: an unknown/progressive-labelled
                // copy whose body is an MPD (extensionless or
                // not) fails the probe, never crowns a saver
                // that cannot save DASH.
                downloadGate = true,
            )) {
                is MintAttempt.Minted -> return attempt
                is MintAttempt.AllFailed -> {
                    failures += attempt.failures
                    racedIds += attempt.racedRecipeIds.orEmpty()
                }
            }
        }
        return MintAttempt.AllFailed(failures, racedRecipeIds = racedIds.distinct())
    }

    /**
     * 3864: walk starting at [startRecipeId] (manual host pick, or the
     * copy that just refused/expired), then following ranks, then earlier
     * ranks — all recipes, minus [triedIds] already proven refused.
     */
    suspend fun mintFrom(
        plan: RecipePlan,
        startRecipeId: String?,
        triedIds: Set<String> = emptySet(),
        perRecipeTimeoutMs: Long = DEFAULT_PER_RECIPE_TIMEOUT_MS,
        /** Expiry re-mint: never reuse the cached minted URL
         *  (it is the dead one); mint fresh, still single-
         *  flighted and still honouring a host 429 cooldown. */
        forceFreshMint: Boolean = false,
    ): MintAttempt = mintInOrder(
        plan,
        plan.orderedFrom(startRecipeId, triedIds),
        perRecipeTimeoutMs,
        allowLanguageFallback = true,
        forceFresh = forceFreshMint,
        // Manual/current host first: 2 s head start, then the rest race.
        headStartMs = if (startRecipeId.isNullOrBlank()) 0L else MANUAL_HEAD_START_MS,
        raceLimit = PLAY_RACE_MAX_RECIPES,
    )

    /**
     * 3872 parallel race (owner logic 16:43): do NOT load full video
     * from every host. Mint + probe only the first small piece /
     * manifest (Range 0-64KiB, redirects followed) on ALL same-band
     * hosts in parallel; first ready wins and the others are
     * cancelled at once. Instant 403/refused therefore never waits
     * for a serial walk, and a hanging host costs only its own
     * budget while a ready host already plays. Download mirrors
     * race only if every same-copy host failed. Manual host gets a
     * head start (see mintFrom) so an explicit pick is honoured
     * first, then the rest race if it is slow/refuses.
     */
    private suspend fun mintInOrder(
        plan: RecipePlan,
        recipes: List<WireRecipe>,
        perRecipeTimeoutMs: Long,
        headStartMs: Long = 0L,
        raceLimit: Int? = null,
        allowLanguageFallback: Boolean = false,
        hedge: Boolean = true,
        downloadGate: Boolean = false,
        forceFresh: Boolean = false,
    ): MintAttempt {
        // Debug-only forced-fallback proof (release: untouched).
        val activeRecipes = DebugForceFail.filter(recipes)
        DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
            summary = "Recipe race start: " + activeRecipes.size + " copies, band=" + (plan.band ?: "auto"),
            detail = "hosts=" + activeRecipes.joinToString(",") { it.host ?: "?" }))
        val serverTime = plan.serverTimeSeconds ?: (clockMs() / 1000L)
        val failures = ArrayList<AttemptFailure>()
        // Tier 1: same band + same proven language. Tier 2 (forced
        // fallback): no-quality / wrong-band copies — they play
        // when every quality copy fails instead of being skipped
        // forever; only a stream link is needed. Proven wrong
        // language stays out (that is complete info, not missing).
        // Stale copies ride last in their tier: an expired recipe
        // may still mint, and re-minting refreshes it.
        val languageOk = activeRecipes.filter { plan.matchesAudioLanguage(it) }
        // Census 24 Dec: proof before band-cover. A proven
        // seed-band copy (seed 1080, coversBand(720)=false) sat in
        // tier 2 behind conditional seed-720 copies that cover
        // 100% — conditional raced first on gd/streamhg/vidout/
        // vidrift shapes. Groups: proven-cover, proven-other,
        // unknown-cover, unknown-other, conditional-cover,
        // conditional-other. Conditional is fallback only.
        val proofCoverGroups = languageOk
            .groupBy { it.proofTier() to plan.coversBand(it, plan.band) }
            .entries.sortedWith(
                compareBy({ it.key.first }, { if (it.key.second) 0 else 1 }),
            ).map { it.value }
        // Flow-never-stop (play only): wish language missing or
        // every wish copy failed -> other-language / proven-none
        // copy plays last instead of error card. Download stays
        // strict same-copy (allowLanguageFallback=false there).
        val tier3 = if (allowLanguageFallback) {
            activeRecipes.filterNot { plan.matchesAudioLanguage(it) }
        } else emptyList()
        val tiers = (proofCoverGroups + listOf(tier3))
            .filter { it.isNotEmpty() }
        val waveSize = (raceLimit ?: PLAY_RACE_MAX_RECIPES).coerceAtLeast(1)
        // Team B hedged crown: build every truth wave first, then
        // race them hedged (see raceHedgedWaves) — a hanging best
        // wave no longer blocks fallbacks for a full timeout.
        val waves = ArrayList<Pair<List<WireRecipe>, Long>>()
        var firstWave = true
        for (tier in tiers) {
            // Same-copy waves before download mirrors, best+2 in
            // parallel per wave, then MORE copies wave by wave
            // until one plays or every copy has truly failed.
            // Lane10b wave groups: duration verdict first
            // (correct > unknown > wrong), then fresh before
            // stale (proof_stale >24h or TTL-stale), then
            // same-copy before mirrors. A wrong/stale copy never
            // races in the same wave as a correct/fresh one, so
            // speed alone cannot crown it; it still plays when
            // every better group has failed. An explicit manual /
            // pinned head-start pick keeps its first place.
            val honourFirst = headStartMs > 0L && firstWave && tier.isNotEmpty()
            val head = if (honourFirst) listOf(tier.first()) else emptyList()
            val rest = if (honourFirst) tier.drop(1) else tier
            // Proof tier leads the group key: a conditional copy
            // never races in the same wave as a proven one, so
            // speed alone cannot crown unproven over proven. It
            // still plays when every proven group has failed.
            val groups = (listOf(head) + rest.groupBy {
                listOf(
                    it.proofTier(),
                    it.durationTier(),
                    // APK4643: proven-track copies wave before
                    // unknown-track copies (hedged, truth grace),
                    // so speed alone cannot crown a copy Detail
                    // never claimed over the claimed proven copy.
                    plan.subtitleTier(it),
                    if (it.proofStale == true || it.isStale(serverTime)) 1 else 0,
                    if (it.downloadOnly == true) 1 else 0,
                )
            }.entries.sortedWith(
                compareBy({ it.key[0] }, { it.key[1] }, { it.key[2] }, { it.key[3] }, { it.key[4] }),
            ).map { it.value }).filter { it.isNotEmpty() }
            for (group in groups) {
                for (wave in group.chunked(waveSize)) {
                    waves += wave to if (firstWave) headStartMs else 0L
                    firstWave = false
                }
            }
        }
        raceHedgedWaves(plan, waves, perRecipeTimeoutMs, failures, hedge, downloadGate, forceFresh)
            ?.let {
                logWinner(it, "race")
                return MintAttempt.Minted(it)
            }
        // Report stale skips only when nothing could play at all.
        for (recipe in activeRecipes) {
            if (recipe.isStale(serverTime) &&
                failures.none { it.recipeId == recipe.recipeId }) {
                reporter?.reportStale(plan, recipe)
            }
        }
        val order = activeRecipes.mapIndexed { i, r -> r.recipeId to i }.toMap()
        val sorted = failures.sortedBy { order[it.recipeId] ?: Int.MAX_VALUE }
        runCatching {
            android.util.Log.w(
                "RaddMintFailure",
                mintFailureDiagnosticLine(sorted.map { it.failure }),
            )
        }
        return MintAttempt.AllFailed(
            sorted,
            racedRecipeIds = activeRecipes
                .mapNotNull { it.recipeId?.takeIf { id -> id.isNotBlank() } }
                .distinct(),
        )
    }

    /**
     * Team B hedged parallel crown (APK4430 first frame 20-30s):
     * truth waves still order best-first and best+2 race in
     * parallel inside a wave, but a wave that has not crowned in
     * [PlayRaceCrown.HEDGE_MS] hedges the next wave in parallel
     * instead of blocking fallbacks for a full per-recipe timeout
     * (9.5s+, step-scaled longer). A lower-truth winner is held
     * only [PlayRaceCrown.TRUTH_GRACE_MS] for an earlier pending
     * wave: truth wins ties, speed wins hangs. A fast best wave
     * crowns before any hedge launches, so lower-truth copies
     * never race it (Lane10b). All-failed waves launch the next
     * wave at once. Failures merge from every finished wave.
     */
    private suspend fun raceHedgedWaves(
        plan: RecipePlan,
        waves: List<Pair<List<WireRecipe>, Long>>,
        perRecipeTimeoutMs: Long,
        failures: MutableList<AttemptFailure>,
        hedge: Boolean = true,
        downloadGate: Boolean = false,
        forceFresh: Boolean = false,
    ): MintedRecipe? {
        if (waves.isEmpty()) return null
        return coroutineScope {
            val waveFailures = waves.map { ArrayList<AttemptFailure>() }
            val pending = LinkedHashMap<Int, Deferred<MintedRecipe?>>()
            var nextToLaunch = 0
            var lastLaunchMs = System.currentTimeMillis()
            var held: Pair<Int, MintedRecipe>? = null
            var heldSinceMs = 0L

            fun launchNext() {
                // Perf lane B: cap waves in flight (see
                // PlayRaceCrown.MAX_CONCURRENT_WAVES) — the 1.2 s
                // hedge alone launched every wave in parallel.
                if (nextToLaunch >= waves.size) return
                if (pending.size >= PlayRaceCrown.MAX_CONCURRENT_WAVES) return
                val index = nextToLaunch++
                val (wave, headStart) = waves[index]
                lastLaunchMs = System.currentTimeMillis()
                pending[index] = async {
                    raceWave(
                        plan, wave, perRecipeTimeoutMs, headStart,
                        waveFailures[index], downloadGate, forceFresh,
                    )
                }
            }

            fun crown(winner: MintedRecipe): MintedRecipe {
                pending.values.forEach { it.cancel() }
                pending.clear()
                waveFailures.forEach { failures += it }
                return winner
            }

            launchNext()
            var result: MintedRecipe? = null
            while (result == null) {
                if (pending.isEmpty()) {
                    val heldNow = held
                    if (heldNow != null) {
                        result = crown(heldNow.second)
                    } else if (nextToLaunch < waves.size) {
                        launchNext()
                        continue
                    } else {
                        break
                    }
                    break
                }
                val now = System.currentTimeMillis()
                // No hedge timer while both wave slots are busy
                // or a winner is held for an earlier wave: a
                // zero wait there would busy-loop, and a new
                // lower wave cannot beat the held winner.
                val hedgeWait = if (hedge && held == null &&
                    nextToLaunch < waves.size &&
                    pending.size < PlayRaceCrown.MAX_CONCURRENT_WAVES
                ) {
                    (lastLaunchMs + PlayRaceCrown.HEDGE_MS - now)
                        .coerceAtLeast(0L)
                } else {
                    Long.MAX_VALUE
                }
                val graceWait = if (held != null) {
                    (heldSinceMs + heldGraceMs(held, waves, pending.keys, plan) - now)
                        .coerceAtLeast(0L)
                } else {
                    Long.MAX_VALUE
                }
                val waitMs = minOf(hedgeWait, graceWait)
                val done = withTimeoutOrNull(waitMs) {
                    select<Pair<Int, MintedRecipe?>> {
                        pending.forEach { (index, job) ->
                            job.onAwait { index to it }
                        }
                    }
                }
                if (done == null) {
                    // Real wait elapsed: grace expiry crowns the held
                    // winner; hedge expiry launches the next wave.
                    val heldNow = held
                    if (heldNow != null && PlayRaceCrown.heldCrowns(
                            heldNow.first, pending.keys.toSet(),
                            System.currentTimeMillis() - heldSinceMs,
                            heldGraceMs(heldNow, waves, pending.keys, plan),
                        )
                    ) {
                        result = crown(heldNow.second)
                    } else if (hedge && heldNow == null &&
                        nextToLaunch < waves.size &&
                        pending.size < PlayRaceCrown.MAX_CONCURRENT_WAVES &&
                        PlayRaceCrown.hedgeDue(
                            System.currentTimeMillis() - lastLaunchMs,
                        )
                    ) {
                        launchNext()
                    } else if (heldNow != null) {
                        // Grace was the shorter wait and it elapsed.
                        result = crown(heldNow.second)
                    } else if (hedge && nextToLaunch < waves.size &&
                        pending.size < PlayRaceCrown.MAX_CONCURRENT_WAVES
                    ) {
                        launchNext()
                    }
                    continue
                }
                val (index, winner) = done
                pending.remove(index)
                if (winner == null) {
                    val heldNow = held
                    if (heldNow != null && PlayRaceCrown.heldCrowns(
                            heldNow.first, pending.keys.toSet(),
                            System.currentTimeMillis() - heldSinceMs,
                            heldGraceMs(heldNow, waves, pending.keys, plan),
                        )
                    ) {
                        result = crown(heldNow.second)
                    } else if (nextToLaunch < waves.size && heldNow == null &&
                        pending.size < PlayRaceCrown.MAX_CONCURRENT_WAVES
                    ) {
                        // A wave failed and freed its slot: next
                        // wave now, no hedge wait (also covers
                        // every launched wave failing fast).
                        launchNext()
                    }
                    continue
                }
                val heldNow = held
                val best = when {
                    heldNow == null -> index to winner
                    index < heldNow.first -> index to winner
                    else -> heldNow
                }
                if (PlayRaceCrown.heldCrowns(
                        best.first, pending.keys.toSet(), 0L,
                        heldGraceMs(best, waves, pending.keys, plan),
                    )
                ) {
                    result = crown(best.second)
                } else {
                    if (held == null || best.first != heldNow?.first) {
                        heldSinceMs = System.currentTimeMillis()
                    }
                    held = best
                }
            }
            if (result == null) {
                waveFailures.forEach { failures += it }
            }
            result
        }
    }

    private suspend fun raceWave(
        plan: RecipePlan,
        wave: List<WireRecipe>,
        perRecipeTimeoutMs: Long,
        headStartMs: Long,
        failures: MutableList<AttemptFailure>,
        downloadGate: Boolean = false,
        forceFresh: Boolean = false,
    ): MintedRecipe? = coroutineScope {
        val jobs = wave.mapIndexed { index, recipe ->
            async {
                // Identity hedge stagger: a correct HLS copy gets
                // a head start over progressive (moov wait after
                // crown) and unknown-duration copies (wrong-clip
                // risk); no correct copy in wave = no added wait.
                delay(raceStaggerMs(recipe, wave, index, headStartMs, plan.subtitleLanguage))
                try {
                    mintAndProbe(plan, recipe, perRecipeTimeoutMs, downloadGate = downloadGate, forceFresh = forceFresh)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    // One bad recipe (malformed URL, reporter/engine
                    // throw) must never kill the whole race: it is
                    // just a failed copy, the others keep racing.
                    null to AttemptFailure(recipe.recipeId, RecipeFailure(
                        RecipeErrorClass.NETWORK, 0,
                        detail = "recipe threw: ${e.javaClass.simpleName}"))
                }
            }
        }
        var winner: MintedRecipe? = null
        var heldNoRange: MintedRecipe? = null
        val pending = jobs.toMutableList()
        while (pending.isNotEmpty() && winner == null) {
            // No-range progressive held briefly: a range-supported
            // copy in the same wave wins seek/resume; sole no-range
            // copy still crowns after the grace (plays from start).
            val done = if (heldNoRange != null) {
                withTimeoutOrNull(NO_RANGE_GRACE_MS) {
                    select {
                        pending.forEach { job -> job.onAwait { job to it } }
                    }
                }
            } else {
                select {
                    pending.forEach { job -> job.onAwait { job to it } }
                }
            }
            if (done == null) {
                winner = heldNoRange
                break
            }
            pending.remove(done.first)
            val (minted, failure) = done.second
            if (minted != null) {
                if (minted.rangeSupported == false && pending.isNotEmpty() &&
                    heldNoRange == null
                ) {
                    heldNoRange = minted
                } else {
                    winner = minted
                }
            } else if (failure != null) failures += failure
        }
        if (winner == null) winner = heldNoRange
        // First ready plays instantly; cancel every other mint/probe.
        jobs.forEach { it.cancel() }
        winner
    }

    /**
     * One mint+probe, under the mint-storm guard: same
     * host+unit+band+recipe doors join one in-flight walk,
     * reuse a still-valid minted URL, and fail fast inside a
     * host 429 cooldown (see [MintSingleFlight]). No unit
     * identity on the plan/recipe = ungated, exactly as before.
     */
    private suspend fun mintAndProbe(
        plan: RecipePlan,
        recipe: WireRecipe,
        perRecipeTimeoutMs: Long,
        band: String? = plan.band,
        exactBand: Boolean = plan.band != null,
        deepProbe: Boolean = false,
        downloadGate: Boolean = false,
        forceFresh: Boolean = false,
    ): Pair<MintedRecipe?, AttemptFailure?> {
        val key = mintGate.keyFor(plan, recipe, band)
            ?: return mintAndProbeWalk(
                plan, recipe, perRecipeTimeoutMs, band, exactBand,
                deepProbe, downloadGate,
            )
        return mintGate.run(key, downloadGate, forceFresh) {
            mintAndProbeWalk(
                plan, recipe, perRecipeTimeoutMs, band, exactBand,
                deepProbe, downloadGate,
            )
        }
    }

    private suspend fun mintAndProbeWalk(
        plan: RecipePlan,
        recipe: WireRecipe,
        perRecipeTimeoutMs: Long,
        band: String? = plan.band,
        exactBand: Boolean = plan.band != null,
        deepProbe: Boolean = false,
        downloadGate: Boolean = false,
    ): Pair<MintedRecipe?, AttemptFailure?> {
        val maxAttempts = (recipe.maxAttempts ?: 1)
            .coerceIn(1, WireRecipe.MAX_RECIPE_ATTEMPTS)
        var lastFailure: RecipeFailure? = null
        // Multi-step recipes (page -> tiers -> mint -> probe) pay
        // one network round-trip per step; on a slow network each
        // step is 2-3 s, so a flat 9.5 s budget killed every copy
        // of Stranger Things S1E1 before its probe finished, while
        // download (same mint, retried) eventually won. The race is
        // parallel and the winner cancels losers, so a step-scaled
        // budget never delays a ready host. An explicitly injected
        // timeout (tests) stays exact.
        val effectiveTimeoutMs = if (perRecipeTimeoutMs == DEFAULT_PER_RECIPE_TIMEOUT_MS) {
            timeoutForRecipe(recipe)
        } else perRecipeTimeoutMs
        // withTimeoutOrNull returns null both for "walk finished
        // with no winner" and for deadline expiry; this flag
        // separates them so a deadline timeout is never masked
        // by an earlier attempt's failure (debug truth).
        var finishedBeforeDeadline = false
        val minted = try {
            withTimeoutOrNull(effectiveTimeoutMs.coerceAtLeast(1L)) {
                var result: MintedRecipe? = null
                var attempt = 0
                var refreshedExpired = false
                // Optional-provider groups whose bound URL already
                // failed the probe (403/410) in THIS walk. Each
                // re-mint excludes them all, so fallback advances
                // provider by provider and terminates when every
                // group is exhausted — never re-binding a dead one.
                val exhaustedGroups = mutableSetOf<Int>()
                while (result == null) {
                    attempt++
                    val mintNo = DetailApiCount.mintAttempts.incrementAndGet()
                    runCatching {
                        android.util.Log.d(
                            "DetailApiCount",
                            "mintAttempt=$mintNo host=${recipe.host ?: "?"} " +
                                "recipe=${recipe.recipeId ?: "?"} band=${band ?: "auto"} try=$attempt",
                        )
                    }
                    val startedAt = clockMs()
                    var retry = false
                    when (val outcome = engine.mint(recipe, transport, band = band,
                        exactBand = exactBand,
                        skipOptionalGroups = exhaustedGroups.toSet())) {
                        is RecipeOutcome.Minted -> {
                            // Corrected Referer/Origin BEFORE the
                            // first probe/media fetch (28 Dec 2026):
                            // the gate judges the first request, so
                            // correction no longer waits for a 403
                            // retry probe. Cookie never invented.
                            // The corrected copy is also the result,
                            // so player/download send the same
                            // identity the probe proved.
                            val corrected = outcome.minted.copy(
                                headers = variantHeaders(
                                    outcome.minted.headers,
                                    outcome.minted.fileUrl,
                                ),
                            )
                            registerMintedHeaders(corrected)
                            // Probe first small piece/manifest only,
                            // with ordered identity-shape retries
                            // on 403 / Referer-poison 429.
                            val (probe, probeFailure, crowned) =
                                probeWithHeaderShapes(
                                    corrected,
                                    deep = deepProbe,
                                    downloadGate = downloadGate,
                                )
                            if (probeFailure == null) {
                                result = crowned.copy(
                                    rangeSupported = probe.rangeSupported,
                                    probeHeadBytes = probe.headBytes,
                                    probeHeadCacheSafe = probe.headCacheSafe,
                                    probeTotalBytes = probe.totalBytes,
                                )
                            } else {
                                lastFailure = probeFailure
                                reporter?.reportFailed(plan, recipe, probeFailure,
                                    clockMs() - startedAt)
                                // Dead minted URL at probe.
                                // Optional-provider/candidate chain:
                                // the URL is that group's, not the
                                // copy's -- exclude the bound group
                                // and re-mint so the next candidate
                                // is probe-validated, until every
                                // group is exhausted. Candidate
                                // death shapes include an expired
                                // signed URL answering 400, a dead
                                // 404/410, a refused 403 and a
                                // quota 429 after identity shapes.
                                // No chain: one fresh re-mint for
                                // 400/403/409/410 expiry/conflict,
                                // then skip this copy; 404/429 skip
                                // at once.
                                val bound = corrected.boundOptionalGroup
                                if (bound != null &&
                                    corrected.optionalGroupCount >= 2 &&
                                    probeFailure.httpStatus in
                                        setOf(400, 403, 404, 410, 429)
                                ) {
                                    // add()==false would mean the
                                    // engine re-bound an excluded
                                    // group; never loop on it.
                                    retry = exhaustedGroups.add(bound) &&
                                        exhaustedGroups.size <
                                            corrected.optionalGroupCount
                                } else if (!refreshedExpired &&
                                    probeFailure.httpStatus in
                                        setOf(400, 403, 409, 410)
                                ) {
                                    refreshedExpired = true
                                    retry = true
                                }
                            }
                        }
                        is RecipeOutcome.Failed -> {
                            lastFailure = outcome.failure
                            reporter?.reportFailed(plan, recipe, outcome.failure,
                                clockMs() - startedAt)
                            // Retry only transient failures. 403/404/429,
                            // extract and invalid are deterministic for
                            // this copy: skip it, fallback is faster.
                            // 409 is the exception: a stale nonce/
                            // session/tier conflict can heal on ONE
                            // fresh mint (step 1 re-extracts identity,
                            // jar cookies refresh); a second 409 is
                            // terminal for this copy. Shares the
                            // refreshedExpired one-refresh budget, so
                            // attemptCap below already bounds it.
                            retry = attempt < maxAttempts &&
                                isTransient(outcome.failure)
                            if (!retry &&
                                outcome.failure.errorClass ==
                                    RecipeErrorClass.HTTP_STATUS &&
                                outcome.failure.httpStatus == 409 &&
                                !refreshedExpired
                            ) {
                                refreshedExpired = true
                                retry = true
                            }
                        }
                    }
                    if (result == null && !retry) break
                    // Attempt budget: maxAttempts for transient
                    // retries, plus one extra mint per probe-
                    // exhausted provider group, plus the one legacy
                    // expiry refresh. Each exclusion is new (set
                    // add), so the walk always terminates.
                    val attemptCap = maxAttempts + exhaustedGroups.size +
                        if (refreshedExpired) 1 else 0
                    if (attempt >= attemptCap) break
                }
                finishedBeforeDeadline = true
                result
            }
        } catch (e: CancellationException) { throw e }
        if (minted != null) {
            DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                summary = "Recipe winner: " + (recipe.host ?: "?") + " " + (recipe.protocol ?: ""),
                detail = "steps=" + recipe.steps.orEmpty().size + " band=" + (plan.band ?: "auto"), host = recipe.host))
            return minted to null
        }
        // Deadline expiry is its own truth: it overrides an
        // earlier attempt's failure (that failure already
        // reported itself), keeps that attempt's step/mintedOk,
        // and carries the header NAMES this recipe sends so
        // debug proves Referer/Origin presence on the timeout.
        // Cookie name only when the recipe/failure really had
        // one — never invented here.
        val timedOut = !finishedBeforeDeadline
        val failure = if (timedOut) {
            RecipeFailure(
                RecipeErrorClass.TIMEOUT,
                failedStep = lastFailure?.failedStep ?: 0,
                httpStatus = lastFailure?.httpStatus ?: 0,
                mintedOk = lastFailure?.mintedOk ?: false,
                detail = "recipe timed out after ${effectiveTimeoutMs}ms",
                headerNames = lastFailure?.headerNames
                    ?.takeIf { it.isNotEmpty() }
                    ?: (sanitizeRecipeHeaders(recipe.headers).keys +
                        sanitizeRecipeHeaders(recipe.outputHeaders).keys +
                        "User-Agent").toList(),
            ).also {
                reporter?.reportFailed(plan, recipe, it, effectiveTimeoutMs)
            }
        } else {
            lastFailure ?: RecipeFailure(
                RecipeErrorClass.TIMEOUT, 0,
                detail = "recipe timed out after ${effectiveTimeoutMs}ms",
            ).also {
                reporter?.reportFailed(plan, recipe, it, effectiveTimeoutMs)
            }
        }
        val isTimeout = failure.errorClass == RecipeErrorClass.TIMEOUT
        val probeCode = safeProbeCode(failure.detail)
        DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER,
            // A mint timeout is an error row, not a warning the
            // host-debug reason parser skips.
            if (isTimeout) DiagnosticsSeverity.ERROR
            else DiagnosticsSeverity.WARNING,
            summary = "Recipe failed: " + (recipe.host ?: "?"),
            detail = failure.diagnosticSummary() +
                (if (probeCode != null) " probeCode=$probeCode" else "") +
                (if (isTimeout) {
                    " reason=mint_timeout timeoutMs=$effectiveTimeoutMs" +
                        " nextFallback=next-copy/host"
                } else "") +
                " protocol=" + (recipe.protocol ?: "?") +
                " band=" + (plan.band ?: recipe.band ?: "auto") +
                " qualityOptions=" + recipe.qualityOptions.orEmpty().filterNotNull()
                    .joinToString(",") { it.band ?: it.qualityCategory ?: "?" } +
                " durationS=" + (recipe.durationS ?: -1), host = recipe.host,
            error = failure.errorClass.name))
        return null to AttemptFailure(recipe.recipeId, failure)
    }

    /** Closed-set safe diagnostic tag from free-text failure detail;
     *  never echoes URLs, tokens, or arbitrary host text. */
    private fun safeProbeCode(detail: String?): String? {
        val d = detail?.lowercase() ?: return null
        return when {
            "wrong_duration playlist_s=" in d -> "wrong_duration_playlist"
            "wrong_duration size=" in d -> "wrong_duration_size"
            "html page" in d -> "html_page"
            "manifest invalid" in d -> "manifest_invalid"
            "dash manifest not downloadable" in d -> "dash_not_downloadable"
            "media body empty" in d -> "empty_body"
            "redirect malformed" in d -> "redirect_malformed"
            "variant malformed" in d -> "variant_malformed"
            "audio malformed" in d -> "audio_malformed"
            "subtitle malformed" in d -> "subtitle_malformed"
            "init malformed" in d -> "init_malformed"
            "segment malformed" in d -> "segment_malformed"
            "too many redirects" in d -> "too_many_redirects"
            else -> null
        }
    }

    /** Transient = worth one more attempt on the same copy. */
    private fun isTransient(failure: RecipeFailure): Boolean =
        failure.errorClass == RecipeErrorClass.TIMEOUT ||
            failure.errorClass == RecipeErrorClass.NETWORK ||
            (failure.errorClass == RecipeErrorClass.HTTP_STATUS &&
                failure.httpStatus in 500..599)

    /**
     * Null = ready. Range-probe 64KiB for progressive copies.
     * HLS/DASH manifests probe WITHOUT Range first: lane A census
     * 24 Dec 2026 proved a Range master fetch (206) poisons the
     * variant playlist (403) on earnvids/streamhg/gd_mirror, while
     * a plain master GET (200) then variant+segment succeed; the
     * old Range-first probe failed those playable copies and 403
     * is not transient, so they never retried. Format is read
     * from the body/extension, never the protocol label alone:
     * an .mp4 labelled hls still plays (and keeps its Range
     * probe, below), an HTML error page labelled mp4 does not
     * crown a broken winner. 403/404/410/429 skip the copy;
     * 416/405 (Range unsupported) retry without Range.
     */
    /** Probe verdict plus the exact head bytes it fetched. */
    private data class ProbeOutcome(
        val failure: RecipeFailure?,
        val rangeSupported: Boolean? = null,
        val headBytes: ByteArray = ByteArray(0),
        val headCacheSafe: Boolean = false,
        val totalBytes: Long? = null,
    )

    /**
     * One transient retry for a probe fetch (31 Dec 2026, videst
     * Walking Tall download): a cold variant playlist can take
     * ~15.5 s to generate on first touch — just past the 15 s
     * read timeout — then answer in ~0.1 s once warmed, while
     * the 480p variant already played. The old probe gave up on
     * that first timeout, so download prepare failed on a copy
     * that was alive. Timeout/network only, same URL + headers,
     * exactly one retry; HTTP verdicts and cancellation are
     * never retried. Generic: no host name anywhere.
     */
    private suspend fun fetchProbeWithTransientRetry(
        request: RecipeHttpRequest,
    ): RecipeHttpResponse {
        return try {
            transport.fetch(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RecipeTimeoutException) {
            transport.fetch(request)
        } catch (e: RecipeNetworkException) {
            transport.fetch(request)
        }
    }

    /**
     * Probe once with the corrected identity, then -- only on a
     * 403, or a 429 that carried Referer/Sec-Fetch -- the ordered
     * identity shapes from [probeHeaderShapes]: exact
     * Referer+Origin without Sec-Fetch, Origin-only/no-Referer,
     * UA-only. A shape crowns only on a real pass and is
     * registered with its removal markers, so player/download
     * send exactly the identity the probe proved and correction
     * cannot refill a poisonous header.
     */
    private suspend fun probeWithHeaderShapes(
        corrected: MintedRecipe,
        deep: Boolean = false,
        downloadGate: Boolean = false,
    ): Triple<ProbeOutcome, RecipeFailure?, MintedRecipe> {
        var probe = probeMinted(
            corrected, deep = deep, downloadGate = downloadGate,
        )
        var probeFailure = probe.failure?.asMintedProbeFailure()
        var crowned = corrected
        val status = probeFailure?.httpStatus ?: return Triple(
            probe, probeFailure, crowned,
        )
        for (shape in probeHeaderShapes(corrected.headers, status)) {
            val shaped = corrected.copy(headers = shape)
            val shapedProbe = probeMinted(
                shaped, deep = deep, downloadGate = downloadGate,
            )
            if (shapedProbe.failure == null) {
                probe = shapedProbe
                probeFailure = null
                crowned = shaped
                registerMintedHeaders(shaped)
                break
            }
            probe = shapedProbe
            probeFailure = shapedProbe.failure?.asMintedProbeFailure()
            if (probeFailure?.httpStatus !in setOf(403, 429)) break
        }
        return Triple(probe, probeFailure, crowned)
    }

    private suspend fun probeMinted(
        minted: MintedRecipe, deep: Boolean = false,
        downloadGate: Boolean = false,
    ): ProbeOutcome {
        var rangeSupported: Boolean? = null
        var url = minted.fileUrl
        // Manifest-first: protocol label or manifest extension,
        // unless the path is plainly a media file (an .mp4
        // labelled hls keeps the Range/resume probe).
        val probePath = url.substringBefore("?").substringBefore("#").lowercase()
        val mediaPath = listOf(
            ".mp4", ".mkv", ".webm", ".mov", ".ts", ".avi", ".m4v",
        ).any { probePath.endsWith(it) }
        val manifestFirst = !mediaPath && (
            WireRecipe.normalizeProtocol(minted.recipe.protocol)
                in setOf("hls", "dash") ||
                probePath.endsWith(".m3u8") || probePath.endsWith(".mpd"))
        var sentRange = !manifestFirst
        var crossHostRedirect = false
        repeat(5) {
            val hopHeaders = HttpHeaders.forTarget(
                minted.headers,
                minted.fileUrl,
                url,
                registeredExact = UrlHeaderRegistry.shared.isExactRegistered(url),
            )
            val headers = if (sentRange) {
                hopHeaders + ("Range" to
                    "bytes=0-" + minOf(65_535, probeCap - 1))
            } else hopHeaders
            val response = try {
                fetchProbeWithTransientRetry(RecipeHttpRequest(
                    url = url, headers = headers,
                    maxBodyBytes = minOf(probeCap, if (deep) DEEP_PROBE_MAX_BODY_BYTES else PROBE_MAX_BODY_BYTES),
                    // Lane B: progressive verdict at head bytes;
                    // manifests still read full (legs in body).
                    earlyExitBytes = PROBE_EARLY_EXIT_BYTES,
                    diagnosticsHost = minted.recipe.host,
                ))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                return ProbeOutcome(
                    RecipeFailure(
                        if (e is RecipeTimeoutException) RecipeErrorClass.TIMEOUT
                        else RecipeErrorClass.NETWORK, 0,
                        detail = "probe failed: ${e.javaClass.simpleName}",
                        // Header names on the timed-out probe
                        // request (actual wire names when the
                        // transport named them, else this probe's
                        // header map + transport UA). Names only.
                        headerNames = when (e) {
                            is RecipeTimeoutException ->
                                e.headerNames.ifEmpty {
                                    headers.keys.toList() + "User-Agent"
                                }
                            is RecipeNetworkException ->
                                e.headerNames.ifEmpty {
                                    headers.keys.toList() + "User-Agent"
                                }
                            else -> headers.keys.toList() + "User-Agent"
                        },
                    ), rangeSupported,
                )
            }
            observe(
                "LEG probe host=" + hostOf(url) +
                    " ext=" + url.substringBefore('?').substringAfterLast('.', "").take(8) +
                    " status=" + response.status +
                    " rangeSent=" + sentRange +
                    " bytes=" + response.bodyBytes.size +
                    " contentType=" + (response.header("Content-Type") ?: "?") +
                    " contentRange=" + (response.header("Content-Range")?.substringBefore('/') ?: "-") +
                    " headerNames=" + headers.keys.sorted(),
            )
            when {
                response.status in 300..399 -> {
                    val location = response.header("Location")
                        ?: return ProbeOutcome(
                            RecipeFailure(
                                RecipeErrorClass.HTTP_STATUS, 0,
                                httpStatus = response.status,
                                detail = "probe redirect without location",
                            ), rangeSupported,
                        )
                    val next = resolveProbeUrl(url, location)
                        ?: return ProbeOutcome(
                            RecipeFailure(
                                RecipeErrorClass.INVALID_RECIPE, 0,
                                detail = "probe redirect malformed",
                            ), rangeSupported,
                        )
                    if (hostOf(next) != hostOf(url)) crossHostRedirect = true
                    url = next
                }
                response.status == 200 || response.status == 206 -> {
                    val isManifest = response.body.trimStart()
                        .startsWith("#EXTM3U") ||
                        response.body.contains("<MPD", ignoreCase = true)
                    if (sentRange && !isManifest) {
                        rangeSupported = response.status == 206 ||
                            response.header("Content-Range") != null
                    }
                    val failure = probeBodyVerdict(minted, url, response, deep, downloadGate)
                        ?: wrongSizeFailure(minted, response)
                    // Head-byte cache truth: progressive only,
                    // from byte 0 (206 Content-Range starts 0,
                    // or a plain 200), exact raw bytes present,
                    // no cross-host redirect. Manifest/HTML
                    // bodies never enter the player cache.
                    val contentRange = response.header("Content-Range")
                    val rangeFromZero = contentRange == null ||
                        contentRange.trim().startsWith("bytes 0-")
                    val total = contentRange
                        ?.substringAfter('/', "")
                        ?.trim()?.toLongOrNull()?.takeIf { it > 0 }
                    val headSafe = failure == null && !isManifest &&
                        !crossHostRedirect && rangeFromZero &&
                        response.bodyBytes.isNotEmpty()
                    return ProbeOutcome(
                        failure, rangeSupported,
                        headBytes = if (headSafe) response.bodyBytes
                            else ByteArray(0),
                        headCacheSafe = headSafe,
                        totalBytes = total,
                    )
                }
                response.status in setOf(400, 405, 416, 501) && sentRange -> {
                    // Range/method unsupported: the file may still
                    // play with a plain GET. One retry, no Range.
                    sentRange = false
                }
                else -> return ProbeOutcome(
                    RecipeFailure(
                        RecipeErrorClass.HTTP_STATUS, 0,
                        httpStatus = response.status,
                        detail = "probe file HTTP ${response.status}",
                        // 429 wait truth for the mint-storm
                        // guard: honour the host's own
                        // Retry-After instead of guessing.
                        retryAfterMs = if (response.status == 429) {
                            parseRetryAfterMs(
                                response.header("Retry-After"), clockMs(),
                            )
                        } else null,
                    ), rangeSupported,
                )
            }
        }
        return ProbeOutcome(
            RecipeFailure(
                RecipeErrorClass.HTTP_STATUS, 0,
                detail = "probe too many redirects",
            ), rangeSupported,
        )
    }

    private fun hostOf(url: String): String =
        url.substringAfter("://", url).substringBefore('/')
            .substringBefore('?').lowercase()

    /** Ready verdict from a 200/206 probe body. [downloadGate]
     *  is the download mint only: DASH plays, but no saver can
     *  save an MPD, so a proven-DASH body/endpoint fails there
     *  whatever its label or extension said. Play is unchanged. */
    private suspend fun probeBodyVerdict(
        minted: MintedRecipe,
        url: String,
        response: RecipeHttpResponse,
        deep: Boolean = false,
        downloadGate: Boolean = false,
): RecipeFailure? {
        val body = response.body
        val trimmed = body.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val looksHtml = trimmed.startsWith("<!doctype", true) ||
            trimmed.startsWith("<html", true)
        if (trimmed.startsWith("#EXTM3U")) {
            return probeHlsDeep(minted, url, body, deep)
        }
        if (trimmed.contains("<MPD", ignoreCase = true)) {
            // DASH: ready to play, never ready to save — an
            // extensionless MPD under a progressive/unknown
            // label fails the download probe here.
            return if (downloadGate) RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "probe dash manifest not downloadable",
            ) else null
        }
        if (downloadGate && (path.endsWith(".mpd") ||
                WireRecipe.normalizeProtocol(
                    response.header("Content-Type"),
                ) == "dash")
        ) {
            return RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "probe dash manifest not downloadable",
            )
        }
        if (looksHtml) {
            return RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "probe returned an html page, not media",
            )
        }
        val mediaExtension = listOf(
            ".mp4", ".mkv", ".webm", ".mov", ".ts", ".avi", ".m4v",
        ).any { path.endsWith(it) }
        if (mediaExtension) {
            // 206 with no bytes is a dead copy, not a first frame:
            // the player meets EOF before moov/sample one.
            return if (body.isEmpty()) RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "probe media body empty",
            ) else null
        }
        val manifestExtension = path.endsWith(".m3u8") ||
            path.endsWith(".mpd") || path.endsWith(".txt")
        val protocol = WireRecipe.normalizeProtocol(minted.recipe.protocol)
        if (manifestExtension || protocol == "hls" || protocol == "dash") {
            // Claimed manifest but body is not one: broken copy,
            // unless the body is plainly binary media (unknown
            // container) — then the player gets its chance.
            val binary = body.any { it.code in 1..8 || it.code in 14..31 }
            return if (binary) null else RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "probe manifest invalid",
            )
        }
        // Unknown format/extension with a 200: play-first, the
        // player (HLS/MP4/MKV extractors) decides.
        return null
    }

    /**
     * Wrong-content size gate: a progressive file whose total
     * size cannot hold the expected runtime at any watchable
     * bitrate (120 kbps floor; real 360p+ copies run far above)
     * is a clip/trailer/dance, not this title (Dangal dance,
     * Jawan mismatch). Unknown expected/total = no gate.
     */
    private fun wrongSizeFailure(
        minted: MintedRecipe,
        response: RecipeHttpResponse,
    ): RecipeFailure? {
        val expected = minted.recipe.expectedRuntimeS
            ?.takeIf { it > 0 } ?: return null
        val total = response.header("Content-Range")
            ?.substringAfter('/', "")?.trim()?.toLongOrNull()
            ?: response.header("Content-Length")?.trim()?.toLongOrNull()
            ?: return null
        if (total <= 0) return null
        val isManifest = response.body.trimStart().startsWith("#EXTM3U") ||
            response.body.contains("<MPD", ignoreCase = true)
        if (isManifest) return null
        return if (total < expected * MIN_VIDEO_BYTES_PER_SECOND) {
            RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "wrong_duration size=" + total +
                    " expected_s=" + expected,
            )
        } else {
            null
        }
    }

    /** VOD playlist EXTINF total vs expected runtime gate. */
    private fun wrongPlaylistDurationFailure(
        minted: MintedRecipe,
        body: String,
    ): RecipeFailure? {
        val expected = minted.recipe.expectedRuntimeS
            ?.takeIf { it > 0 } ?: return null
        val totalS = playlistDurationS(body) ?: return null
        val diff = kotlin.math.abs(totalS - expected)
        return if (diff > 180 && diff * 4 > expected) {
            RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "wrong_duration playlist_s=" + totalS +
                    " expected_s=" + expected,
            )
        } else {
            null
        }
    }

    /**
     * Fetch one probe leg following redirects (variant / audio /
     * subtitle playlist, segment, init) exactly as the player
     * does. Team C 24 Dec: these legs answered 302 to another CDN
     * host and the probe failed the copy with http_status 302,
     * while the player would have followed it — playable copies
     * never crowned. Headers ride every hop (same identity).
     * Returns (finalUrl, response) or a failure.
     */
    private suspend fun probeLeg(
        minted: MintedRecipe,
        url: String,
        range: Boolean,
        what: String,
    ): Pair<Pair<String, RecipeHttpResponse>?, RecipeFailure?> {
        var current = url
        repeat(6) {
            val hopHeaders = HttpHeaders.forTarget(
                minted.headers,
                minted.fileUrl,
                current,
                registeredExact = UrlHeaderRegistry.shared.isExactRegistered(current),
            )
            val headers = if (range) {
                hopHeaders + ("Range" to
                    "bytes=0-" + minOf(8_191, probeCap - 1))
            } else hopHeaders
            val resp = try {
                fetchProbeWithTransientRetry(RecipeHttpRequest(
                    url = current, headers = headers,
                    maxBodyBytes = minOf(probeCap, PROBE_MAX_BODY_BYTES),
                    // APK4761 slow playback: segment/init legs ask
                    // Range 0-8191, but a CDN that ignores Range
                    // answers 200 and this leg read the whole
                    // 128 KiB cap before the crown — per leg, on
                    // the play path, then the player re-fetched
                    // the same bytes. Early exit stops a media
                    // leg at head bytes; a playlist leg still
                    // reads full (its legs live in the body),
                    // exactly like the first probe fetch.
                    earlyExitBytes = PROBE_EARLY_EXIT_BYTES,
                    diagnosticsHost = minted.recipe.host))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                observe("LEG " + what + " host=" + hostOf(current) +
                    " FAIL " + e.javaClass.simpleName)
                return null to RecipeFailure(
                    if (e is RecipeTimeoutException) RecipeErrorClass.TIMEOUT
                    else RecipeErrorClass.NETWORK, 0,
                    detail = "probe $what failed: ${e.javaClass.simpleName}",
                )
            }
            observe(
                "LEG " + what + " host=" + hostOf(current) +
                    " ext=" + current.substringBefore('?').substringAfterLast('.', "").take(8) +
                    " status=" + resp.status + " rangeSent=" + range +
                    " bytes=" + resp.bodyBytes.size +
                    " contentType=" + (resp.header("Content-Type") ?: "?") +
                    " headerNames=" + headers.keys.sorted(),
            )
            if (resp.status in 300..399) {
                val location = resp.header("Location")
                    ?: return null to RecipeFailure(
                        RecipeErrorClass.HTTP_STATUS, 0,
                        httpStatus = resp.status,
                        detail = "probe $what redirect without location",
                    )
                current = resolveProbeUrl(current, location)
                    ?: return null to RecipeFailure(
                        RecipeErrorClass.INVALID_RECIPE, 0,
                        detail = "probe $what redirect malformed",
                    )
            } else {
                return (current to resp) to null
            }
        }
        return null to RecipeFailure(
            RecipeErrorClass.HTTP_STATUS, 0,
            detail = "probe $what too many redirects",
        )
    }

    /**
     * One probe leg with the generic leg-host fallback (31 Dec
     * 2026): a variant/audio/subtitle leg (or an absolute segment
     * leg) can sit on an alias subdomain that does not resolve,
     * while the same path+query answers on the master host.
     * NETWORK failure only, https only, same registrable domain
     * only, one retry (LegHostFallback). A swap that answers is
     * recorded in the shared registry, so the player/keep opens
     * that follow swap straight away instead of paying the dead
     * DNS lookup again per leg.
     */
    private suspend fun probeLegWithFallback(
        minted: MintedRecipe,
        url: String,
        range: Boolean,
        what: String,
        anchorUrl: String,
    ): Pair<Pair<String, RecipeHttpResponse>?, RecipeFailure?> {
        val (got, failure) = probeLeg(minted, url, range = range, what = what)
        if (failure == null || failure.errorClass != RecipeErrorClass.NETWORK) {
            return got to failure
        }
        val fallback = LegHostFallback.fallbackUrl(anchorUrl, url)
            ?: return got to failure
        val (retryGot, retryFailure) =
            probeLeg(minted, fallback, range = range, what = what)
        if (retryFailure != null) return got to failure
        val status = retryGot!!.second.status
        if (status in 200..299 || status == 416) {
            LegHostRegistry.shared.noteLivePlaylist(anchorUrl, force = true)
            LegHostRegistry.shared.noteSwap(url, fallback)
        }
        return retryGot to null
    }

    /** Playlist leg + its first segment (+ EXT-X-MAP init). */
    private suspend fun probePlaylistLeg(
        minted: MintedRecipe,
        playlistUrl: String,
        what: String,
        anchorUrl: String,
    ): RecipeFailure? {
        val (got, failure) = probeLegWithFallback(
            minted, playlistUrl, range = false, what = what, anchorUrl = anchorUrl,
        )
        if (failure != null) return failure
        val (finalUrl, resp) = got!!
        if (resp.status !in 200..299) {
            return RecipeFailure(
                RecipeErrorClass.HTTP_STATUS, 0, httpStatus = resp.status,
                detail = "probe $what HTTP ${resp.status}",
                retryAfterMs = if (resp.status == 429) {
                    parseRetryAfterMs(resp.header("Retry-After"), clockMs())
                } else null,
            )
        }
        if (!resp.body.contains("#EXTM3U")) return null // direct media
        return probeMediaPlaylist(minted, finalUrl, resp.body, what, anchorUrl)
    }

    /** First segment + init segment of a media playlist.
     *  Lane B: init and segment legs race in parallel — serial
     *  legs paid 2 RTTs before the crown for bytes the player
     *  fetches concurrently anyway. Failure order stays
     *  init-first, deterministic. */
    private suspend fun probeMediaPlaylist(
        minted: MintedRecipe,
        playlistUrl: String,
        body: String,
        what: String,
        anchorUrl: String,
    ): RecipeFailure? = coroutineScope {
        // Content identity (APK4503 Stranger music 3:25): a VOD
        // playlist carries its own total duration in EXTINF sum.
        // Grossly off the expected runtime = wrong clip, never
        // crown it; the next copy races instead. Live playlists
        // (no ENDLIST) and capped/truncated bodies skip the gate.
        // Subtitle playlists can be sparse: never gate on them.
        if (what != "subtitle") {
            wrongPlaylistDurationFailure(minted, body)?.let {
                return@coroutineScope it
            }
        }
        // fMP4 init segment: dead init = black first frame even
        // when the first media segment answers.
        val initUri = Regex("""#EXT-X-MAP:[^\n]*URI="([^"]+)"""")
            .find(body)?.groupValues?.get(1)?.trim()
        val segment = body.lineSequence()
            .map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        val initJob = if (!initUri.isNullOrEmpty()) async {
            val initUrl = resolveProbeUrl(playlistUrl, initUri)
                ?: return@async RecipeFailure(
                    RecipeErrorClass.INVALID_RECIPE, 0,
                    detail = "probe $what init malformed",
                )
            val (got, failure) = probeLegWithFallback(
                minted, initUrl, range = true, what = "$what init", anchorUrl = anchorUrl,
            )
            if (failure != null) return@async failure
            val status = got!!.second.status
            if (status != 200 && status != 206 && status != 416) {
                RecipeFailure(
                    RecipeErrorClass.HTTP_STATUS, 0, httpStatus = status,
                    detail = "probe $what init HTTP $status",
                )
            } else null
        } else null
        val segmentJob = if (segment != null) async {
            val segUrl = resolveProbeUrl(playlistUrl, segment)
                ?: return@async RecipeFailure(
                    RecipeErrorClass.INVALID_RECIPE, 0,
                    detail = "probe $what segment malformed",
                )
            val (got, failure) = probeLegWithFallback(
                minted, segUrl, range = true, what = "$what segment", anchorUrl = anchorUrl,
            )
            if (failure != null) return@async failure
            val status = got!!.second.status
            // 416 = segment exists, Range past its end: ready.
            if (status == 200 || status == 206 || status == 416) null
            else RecipeFailure(
                RecipeErrorClass.HTTP_STATUS, 0, httpStatus = status,
                detail = "probe $what segment HTTP $status",
            )
        } else null
        // Both legs must answer: a live init must not skip a dead
        // first segment (audio/black freeze), nor vice versa.
        val initFailure = initJob?.await()
        val segmentFailure = segmentJob?.await()
        initFailure ?: segmentFailure
    }

    /**
     * Master/media playlist deep probe, same headers as playback:
     * the variant the minted band selects (else lowest), its first
     * segment + init, the DEFAULT separate-audio rendition (else
     * first), and a DEFAULT subtitle rendition — every leg the
     * player must fetch before the first frame. A media playlist
     * probes its own first segment (the old code fetched the
     * segment as a "variant" and crowned without checking it).
     */
    private suspend fun probeHlsDeep(
        minted: MintedRecipe, masterUrl: String, masterBody: String,
        deep: Boolean = false,
    ): RecipeFailure? {
        val isMaster = masterBody.contains("#EXT-X-STREAM-INF")
        if (!isMaster) {
            return probeMediaPlaylist(minted, masterUrl, masterBody, "media", masterUrl)
        }
        val variant = variantUriForBand(masterBody, minted.band)
            ?: lowestVariantUri(masterBody)
            ?: return null
        val variantUrl = resolveProbeUrl(masterUrl, variant)
            ?: return RecipeFailure(
                RecipeErrorClass.INVALID_RECIPE, 0,
                detail = "probe variant malformed",
            )
        // Separate audio rendition: the DEFAULT one is what the
        // player selects first; probing a dead non-default first
        // rendition rejected playable copies, and probing only a
        // live non-default crowned dead-default black copies.
        val audioUrl = audioRenditionUri(masterBody)?.let { audioUri ->
            resolveProbeUrl(masterUrl, audioUri)
                ?: return RecipeFailure(
                    RecipeErrorClass.INVALID_RECIPE, 0,
                    detail = "probe audio malformed",
                )
        }
        // Default subtitle rendition rides the same load; a dead
        // leg can stall/error the merged source before frame one.
        val subtitleUrl = subtitleRenditionUri(masterBody)?.let { subUri ->
            resolveProbeUrl(masterUrl, subUri)
                ?: return RecipeFailure(
                    RecipeErrorClass.INVALID_RECIPE, 0,
                    detail = "probe subtitle malformed",
                )
        }
        // Lane B: the three legs race in parallel. Serial legs
        // paid variant+audio+subtitle RTTs (each playlist +
        // segment) before prepare, duplicating fetches the
        // player itself makes concurrently. Same verdicts, same
        // deterministic failure order: variant, audio, subtitle.
        return coroutineScope {
            val variantJob = async {
                probePlaylistLeg(minted, variantUrl, "variant", masterUrl)
            }
            val audioJob = audioUrl?.let { url ->
                async { probePlaylistLeg(minted, url, "audio", masterUrl) }
            }
            val subtitleJob = subtitleUrl?.let { url ->
                async { probePlaylistLeg(minted, url, "subtitle", masterUrl) }
            }
            variantJob.await() ?: audioJob?.await() ?: subtitleJob?.await()
        }
    }

    /**
     * Report a play that started on a minted recipe (spec §3 `played`).
     * Called ONLY after a rendered first frame (or the audio-only
     * proven start) consumed the pending report the mint staged
     * — a mint that sat black is not a play and must never bank a
     * played vote into ranking. Fire-and-forget.
     */
    fun reportPlayed(plan: RecipePlan, recipe: WireRecipe) {
        reporter?.reportPlayed(plan, recipe)
    }

    /**
     * Re-run the recipe that minted the URL now playing (spec §4 step 4).
     * The plan remembers which recipe minted ([RecipePlan.mintedRecipeId]);
     * when it does not, the recommended recipe leads. 3864: if that recipe
     * refuses/times out, the remaining recipes are tried in rank order
     * (same title/band, different host) before giving up. Null only when
     * every recipe failed; the caller then hands off honestly.
     */
    suspend fun remintPlan(plan: RecipePlan): MintedRecipe? {
        // 3864: re-mint the current recipe first, but a refusal/timeout
        // there must fall through to EVERY other recipe in rank order —
        // the old single-recipe re-mint gave up with hosts untried.
        val startId = plan.remintRecipe()?.recipeId
        return when (val attempt = mintFrom(plan, startId, forceFreshMint = true)) {
            is MintAttempt.Minted -> attempt.minted
            is MintAttempt.AllFailed -> null
        }
    }

    /**
     * Report a minted URL that died mid-play (spec §3 `expired`, sent as
     * `failed` + `error_class=expired` with `minted_ok=true`). Called by
     * the caller that owns the re-mint outcome — when the re-mint fails,
     * so the server learns the recipe's mint went stale, not just that
     * the first mint failed. Fire-and-forget.
     */
    fun reportExpired(plan: RecipePlan, recipe: WireRecipe) {
        reporter?.reportExpired(plan, recipe)
    }

    /**
     * Re-run ONE recipe — the mid-play expiry path (spec §4 step 4). The
     * caller pairs this with the `expired` report it already sent when
     * the old URL died, and resumes from the saved byte offset when a
     * fresh URL comes back. Null when the re-mint fails; the caller then
     * falls to the next recipe in the plan (or hands off).
     */
    suspend fun reMint(plan: RecipePlan, recipe: WireRecipe): MintedRecipe? {
        // Mint-storm guard, force-fresh: the cached URL is the
        // dead one, so never reuse it — but join an in-flight
        // mint for this host+unit+band and honour a host 429
        // cooldown instead of pressing a rate-limited host.
        val key = mintGate.keyFor(plan, recipe, plan.band)
            ?: return reMintWalk(plan, recipe).first
        return mintGate.run(key, forceFresh = true) {
            reMintWalk(plan, recipe)
        }.first
    }

    private suspend fun reMintWalk(
        plan: RecipePlan, recipe: WireRecipe,
    ): Pair<MintedRecipe?, AttemptFailure?> {
        val startedAt = clockMs()
        var walkFailure: RecipeFailure? = null
        // Lane D: band MUST ride the re-mint — a no-band gd copy
        // (todayfiles/filesunny) otherwise re-mints unbound/wrong
        // tier on expiry. Timeout + probe like a first mint, so a
        // slow/refusing refresh falls to the next copy instead of
        // hanging or crowning a dead URL.
        var finishedBeforeDeadline = false
        val reMintTimeoutMs = timeoutForRecipe(recipe)
        val minted = withTimeoutOrNull(reMintTimeoutMs) {
            val result = when (val outcome = engine.mint(recipe, transport, band = plan.band, exactBand = plan.band != null)) {
                is RecipeOutcome.Minted -> {
                    // Corrected Referer/Origin before first
                    // probe/media, same as a first mint.
                    val corrected = outcome.minted.copy(
                        headers = variantHeaders(
                            outcome.minted.headers,
                            outcome.minted.fileUrl,
                        ),
                    )
                    registerMintedHeaders(corrected)
                    // Same ordered identity shapes as a first
                    // mint: re-mint must not re-die on a
                    // poisonous Referer/Sec-Fetch identity.
                    val (probe, probeFailure, crowned) =
                        probeWithHeaderShapes(corrected)
                    if (probeFailure == null) crowned.copy(
                        rangeSupported = probe.rangeSupported,
                        probeHeadBytes = probe.headBytes,
                        probeHeadCacheSafe = probe.headCacheSafe,
                        probeTotalBytes = probe.totalBytes,
                    ) else {
                        walkFailure = probeFailure
                        reporter?.reportFailed(
                            plan = plan, recipe = recipe,
                            failure = probeFailure,
                            elapsedMs = clockMs() - startedAt,
                        )
                        null
                    }
                }
                is RecipeOutcome.Failed -> {
                    walkFailure = outcome.failure
                    reporter?.reportFailed(
                        plan = plan,
                        recipe = recipe,
                        failure = outcome.failure,
                        elapsedMs = clockMs() - startedAt,
                    )
                    null
                }
            }
            finishedBeforeDeadline = true
            result
        }
        if (minted == null && !finishedBeforeDeadline) {
            walkFailure = RecipeFailure(
                RecipeErrorClass.TIMEOUT, 0,
                detail = "re-mint timed out after ${reMintTimeoutMs}ms",
            )
            // Re-mint deadline timeout: same debug truth as a
            // first mint — reason, next fallback, header names.
            val failure = RecipeFailure(
                RecipeErrorClass.TIMEOUT, 0,
                detail = "re-mint timed out after " +
                    "${reMintTimeoutMs}ms",
                headerNames = (sanitizeRecipeHeaders(recipe.headers).keys +
                    sanitizeRecipeHeaders(recipe.outputHeaders).keys +
                    "User-Agent").toList(),
            )
            reporter?.reportFailed(
                plan, recipe, failure, reMintTimeoutMs,
            )
            DiagnosticsBus.record(DiagnosticsEvent(
                0, clockMs(), DiagnosticsType.RESOLVER,
                DiagnosticsSeverity.ERROR,
                summary = "Recipe failed: " + (recipe.host ?: "?"),
                detail = failure.diagnosticSummary() +
                    " reason=mint_timeout" +
                    " timeoutMs=$reMintTimeoutMs" +
                    " nextFallback=next-copy/host",
                host = recipe.host,
                error = failure.errorClass.name,
            ))
        }
        return minted to walkFailure?.let {
            AttemptFailure(recipe.recipeId, it)
        }
    }
}

/**
 * 3864/3872: per-recipe mint budget for play paths. One host attempt
 * (mint, then the 6 s rung-stall / 9 s start watchdog on its load)
 * stays under the owner's 10 s-per-attempt rule; a hanging host costs
 * this budget, then the next host is tried automatically.
 */
// 3892 Eetha: sole host, mint+master+variant+segment on a slow
// host exceeded 6s and the only copy was dropped. Winner cancels
// losers, so a bigger budget never delays a ready host; stays
// under owner's 10s-per-attempt rule.
const val DEFAULT_PER_RECIPE_TIMEOUT_MS: Long = 9_500L

/**
 * Lowest-bandwidth variant URI in an HLS master (probe target).
 * Media playlist (no STREAM-INF) returns its first segment line
 * only when it is not a master; audio renditions are not variants.
 */
internal fun lowestVariantUri(masterBody: String): String? {
    val lines = masterBody.lineSequence().map { it.trim() }.toList()
    var best: Pair<Long, String>? = null
    var pendingBandwidth: Long? = null
    for (line in lines) {
        when {
            line.startsWith("#EXT-X-STREAM-INF") -> {
                pendingBandwidth = Regex("""BANDWIDTH=(\d+)""").find(line)
                    ?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE
            }
            line.isNotEmpty() && !line.startsWith("#") -> {
                val bw = pendingBandwidth
                if (bw != null && (best == null || bw < best.first)) best = bw to line
                pendingBandwidth = null
            }
        }
    }
    return best?.second
        ?: lines.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
}

/**
 * First separate-audio rendition URI in an HLS master
 * (`#EXT-X-MEDIA:TYPE=AUDIO,...,URI="..."`), or null when the
 * audio is muxed into the variants. The player fetches this
 * playlist before the first frame, so the probe must too.
 */
internal fun audioRenditionUri(masterBody: String): String? =
    renditionUri(masterBody, "AUDIO", defaultOnly = false)

/** DEFAULT subtitle rendition URI, or null (non-default subs do
 *  not ride the first load, so they never block the crown). */
internal fun subtitleRenditionUri(masterBody: String): String? =
    renditionUri(masterBody, "SUBTITLES", defaultOnly = true)

private fun renditionUri(
    masterBody: String, type: String, defaultOnly: Boolean,
): String? {
    var first: String? = null
    for (line in masterBody.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("#EXT-X-MEDIA:")) continue
        if (!trimmed.contains("TYPE=$type")) continue
        val uri = Regex("""URI="([^"]+)"""").find(trimmed)
            ?.groupValues?.get(1)?.trim()
        if (uri.isNullOrEmpty()) continue
        if (trimmed.contains("DEFAULT=YES")) return uri
        if (first == null) first = uri
    }
    return if (defaultOnly) null else first
}

/**
 * Variant URI whose RESOLUTION height matches [band] category,
 * else null (caller probes the lowest). Probing only the lowest
 * variant crowned copies whose selected 720p variant was dead.
 */
internal fun variantUriForBand(masterBody: String, band: String?): String? {
    val want = com.raddstream.app.data.QualityCategory.heightOf(band)
        ?: return null
    val wantLabel = com.raddstream.app.data.QualityCategory.labelForHeight(want)
    val lines = masterBody.lineSequence().map { it.trim() }.toList()
    var pendingHeight: Int? = null
    for (line in lines) {
        when {
            line.startsWith("#EXT-X-STREAM-INF") -> {
                pendingHeight = Regex("""RESOLUTION=\d+x(\d+)""").find(line)
                    ?.groupValues?.get(1)?.toIntOrNull()
            }
            line.isNotEmpty() && !line.startsWith("#") -> {
                val height = pendingHeight
                pendingHeight = null
                if (height != null &&
                    com.raddstream.app.data.QualityCategory
                        .labelForHeight(height) == wantLabel
                ) return line
            }
        }
    }
    return null
}

/**
 * Resolve a probe URL (redirect Location, HLS variant/segment).
 * Null = truly malformed, so that copy fails and the next races.
 * A bare space is encoded once first: some hosts serve segment
 * names with spaces and the player encodes them, so a sole copy
 * must not be dropped for that alone.
 */
internal fun resolveProbeUrl(base: String, ref: String): String? {
    val trimmed = ref.trim()
    if (trimmed.isEmpty()) return null
    val resolved = runCatching {
        java.net.URI(base).resolve(trimmed).toString()
    }.getOrNull()
        ?: runCatching {
            java.net.URI(base.replace(" ", "%20"))
                .resolve(trimmed.replace(" ", "%20")).toString()
        }.getOrNull()
        ?: return null
    // Probe-leg cleartext (31 Dec 2026): a redirect downgrade or an
    // absolute http variant/segment leg must probe the https URL the
    // player/downloader will fetch after the mint upgrade, never die
    // on the release cleartext block (WireText.upgradeCleartextUrl).
    return com.raddstream.app.network.models.WireText
        .upgradeCleartextUrl(resolved)
}

/** Play race wave size: best copy + 2 silent fallbacks per wave,
 *  then more copies in further waves until one plays. */
const val PLAY_RACE_MAX_RECIPES: Int = 3

/** Grace for a range-supported copy to beat a no-range winner. */
const val NO_RANGE_GRACE_MS: Long = 200L

/** Manual host head start before the other hosts join the race. */
const val MANUAL_HEAD_START_MS: Long = 800L

/** Per-rank race stagger; refusal/slow host is overtaken, fast rank wins. */
const val RANK_STAGGER_MS: Long = 0L

/** Probe bodies are verdicts, not media: 128 KiB is plenty for a
 *  manifest head / first bytes, and a Range-ignored 200 must not
 *  stream 2 MiB into the mint budget. */
const val PROBE_MAX_BODY_BYTES: Int = 128 * 1024

/**
 * Mint budget for one recipe, scaled by its HTTP step count.
 * Base [DEFAULT_PER_RECIPE_TIMEOUT_MS] covers a 2-step recipe;
 * each extra fetch step adds 5 s (a slow-network round-trip),
 * capped at 40 s. Parallel race: a ready host still wins at
 * once and cancels the rest, so this only rescues copies that
 * are slow-but-alive (Stranger Things S1E1, 4-6 steps/copy).
 */
fun timeoutForRecipe(recipe: WireRecipe): Long {
    val fetchSteps = recipe.steps.orEmpty().filterNotNull().count { step ->
        val type = step.type?.trim()?.lowercase()
        type == "get" || type == "post" || type == "head" ||
            type == "dispatch" ||
            (type.isNullOrEmpty() && !step.url.isNullOrBlank())
    }
    val extra = (fetchSteps - 2).coerceAtLeast(0)
    return (DEFAULT_PER_RECIPE_TIMEOUT_MS + extra * 5_000L)
        .coerceAtMost(40_000L)
}

/** Deep Auto probe: 512 KiB progressive head, playable-bytes race. */
const val DEEP_PROBE_MAX_BODY_BYTES: Int = 128 * 1024

/** Lane B: progressive probe head bytes before the crown. */
const val PROBE_EARLY_EXIT_BYTES: Int = 16 * 1024


/** 120 kbps: below any watchable video copy, above audio-only. */
const val MIN_VIDEO_BYTES_PER_SECOND: Long = 15_000L

/** Progressive moov hedge behind a correct HLS copy in the wave. */
const val PROGRESSIVE_HEDGE_MS: Long = 450L

/** Unknown-duration hedge behind a correct copy in the wave. */
const val UNKNOWN_DURATION_HEDGE_MS: Long = 900L

/** Unknown-track hedge behind a proven-track copy in the wave. */
const val UNKNOWN_TRACK_HEDGE_MS: Long = 900L

/**
 * APK4673: grace for a held lower-wave winner. Subtitle-truth
 * hold (4s) only when an earlier pending wave carries a strictly
 * better subtitle-chain tier than the held copy (Steps: pending
 * Urdu vidrift vs held proven-none vidout); else the 300ms
 * truth grace exactly as before.
 */
internal fun heldGraceMs(
    held: Pair<Int, MintedRecipe>,
    waves: List<Pair<List<WireRecipe>, Long>>,
    pendingWaves: Set<Int>,
    plan: RecipePlan,
): Long {
    val heldTier = plan.subtitleTier(held.second.recipe)
    val betterPending = pendingWaves.filter { it < held.first }
        .flatMap { waves.getOrNull(it)?.first.orEmpty() }
        .any { plan.subtitleTier(it) < heldTier }
    return if (betterPending) {
        PlayRaceCrown.TRACK_TRUTH_GRACE_MS
    } else {
        PlayRaceCrown.TRUTH_GRACE_MS
    }
}

/**
 * Race start delay for [recipe] inside [wave]: rank stagger and
 * manual head start as before, plus an identity hedge. Mint-ready
 * is not frame-ready: a progressive copy probes fast then waits
 * on moov (Dhurandhar >30s stuck), and an unknown-duration copy
 * can be a wrong clip (Stranger music 3:25). When the wave holds
 * a duration-correct HLS copy it starts first; progressive
 * correct waits [PROGRESSIVE_HEDGE_MS], unknown-duration waits
 * [UNKNOWN_DURATION_HEDGE_MS]. No correct copy in the wave =
 * no added wait (play-first, unknown is not dead).
 */
internal fun raceStaggerMs(
    recipe: WireRecipe,
    wave: List<WireRecipe>,
    index: Int,
    headStartMs: Long,
    subtitleLanguage: String? = null,
): Long {
    val base = if (index == 0) 0L else maxOf(headStartMs, index * RANK_STAGGER_MS)
    val hasCorrect = wave.any { it.durationTier() == 0 }
    val protocol = WireRecipe.normalizeProtocol(recipe.protocol)
    // APK4643 proven-track head start inside one wave (Auto hedge
    // seat): unknown-track copy waits behind a proven-track copy.
    // APK4673: chain tier — a copy worse than the wave's best
    // subtitle-chain tier waits behind the Urdu/Hindi/English copy.
    val bestTrack = wave.minOfOrNull { subtitleChainTier(it, subtitleLanguage) } ?: 0
    val trackHedge = if (
        subtitleChainTier(recipe, subtitleLanguage) > bestTrack
    ) UNKNOWN_TRACK_HEDGE_MS else 0L
    if (!hasCorrect) return maxOf(base, trackHedge)
    val hedge = when {
        recipe.durationTier() != 0 -> UNKNOWN_DURATION_HEDGE_MS
        protocol == "progressive" -> PROGRESSIVE_HEDGE_MS
        else -> 0L
    }
    return maxOf(base, hedge, trackHedge)
}

/**
 * Total VOD duration from a media playlist EXTINF sum, or null
 * when the playlist is live/truncated (no ENDLIST) or carries
 * no EXTINF: unknown identity never gates a copy out.
 */
internal fun playlistDurationS(body: String): Long? {
    if (!body.contains("#EXT-X-ENDLIST")) return null
    var total = 0.0
    var seen = false
    for (line in body.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.startsWith("#EXTINF:")) {
            val value = trimmed.removePrefix("#EXTINF:")
                .substringBefore(',').trim().toDoubleOrNull()
            if (value != null && value > 0) {
                total += value
                seen = true
            }
        }
    }
    return if (seen) total.toLong() else null
}
