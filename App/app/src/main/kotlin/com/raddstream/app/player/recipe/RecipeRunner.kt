package com.raddstream.app.player.recipe

import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsEvent
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.network.models.WireRecipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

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
) {

    /** What a full rank walk produced. */
    sealed class MintAttempt {
        /** A recipe minted; the caller may start playback with it. */
        data class Minted(val minted: MintedRecipe) : MintAttempt()

        /** Every recipe failed (or was stale); the failures are the detail. */
        data class AllFailed(val failures: List<AttemptFailure>) : MintAttempt()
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
    ): MintAttempt = mintInOrder(
        plan,
        plan.ordered().filter { it.recipeId !in skipRecipeIds },
        perRecipeTimeoutMs,
        raceLimit = PLAY_RACE_MAX_RECIPES,
    )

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
        val wanted = protocol?.lowercase()?.takeIf { it.isNotBlank() }
            ?: plan.protocol?.lowercase()
        val all = plan.ordered().filter {
            wanted == null || it.protocol.equals(wanted, true)
        }
        if (all.isEmpty()) return MintAttempt.AllFailed(emptyList())
        // Phase C resume: same recipe/copy first. Race only after it.
        val pinned = all.filter {
            (!pinnedRecipeId.isNullOrBlank() && it.recipeId == pinnedRecipeId) ||
                (pinnedCopyId != null && it.copyId == pinnedCopyId)
        }
        val recipes = if (pinned.isEmpty()) all else pinned + all.filterNot { it in pinned }
        return mintInOrder(
            plan, recipes, perRecipeTimeoutMs,
            headStartMs = if (pinned.isEmpty()) 0L else MANUAL_HEAD_START_MS,
        )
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
    ): MintAttempt = mintInOrder(
        plan,
        plan.orderedFrom(startRecipeId, triedIds),
        perRecipeTimeoutMs,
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
    ): MintAttempt {
        DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
            summary = "Recipe race start: " + recipes.size + " copies, band=" + (plan.band ?: "auto"),
            detail = "hosts=" + recipes.joinToString(",") { it.host ?: "?" }))
        val serverTime = plan.serverTimeSeconds ?: (clockMs() / 1000L)
        val failures = ArrayList<AttemptFailure>()
        val usable = ArrayList<WireRecipe>()
        for (recipe in recipes) {
            // Same quality/language copy only: a race never changes
            // band — but recipe band is the TOP band; quality_options /
            // HLS variants cover lower rungs (3884 Grey root cause).
            if (!plan.coversBand(recipe, plan.band)) continue
            // 3941 flaw 3: same band, wrong proven audio language is
            // a different copy — it never races for Play or Download,
            // and a download-only mirror obeys the same rule. Unknown
            // language still races (see matchesAudioLanguage).
            if (!plan.matchesAudioLanguage(recipe)) continue
            if (recipe.isStale(serverTime)) {
                failures += AttemptFailure(recipe.recipeId, RecipeFailure(RecipeErrorClass.INVALID_RECIPE, 0, detail = "stale recipe"))
                reporter?.reportStale(plan, recipe)
            } else usable += recipe
        }
        val sameCopy = usable.filter { it.downloadOnly != true }
        val waves = if (sameCopy.isNotEmpty() && sameCopy.size < usable.size)
            listOf(sameCopy, usable.filter { it.downloadOnly == true })
        else listOf(usable)
        var raced = 0
        for ((waveIndex, fullWave) in waves.withIndex()) {
            // Play races best + 2 only, across both waves: a plan may
            // carry up to 12 recipes, and mint+probe on all of them
            // burns bandwidth the winner needs. Download passes no
            // limit (its mirror walk is a different lane).
            val wave = if (raceLimit == null) fullWave
                else fullWave.take((raceLimit - raced).coerceAtLeast(0))
            if (wave.isEmpty()) continue
            raced += wave.size
            val winner = raceWave(plan, wave, perRecipeTimeoutMs,
                if (waveIndex == 0) headStartMs else 0L, failures)
            if (winner != null) return MintAttempt.Minted(winner)
        }
        val order = recipes.mapIndexed { i, r -> r.recipeId to i }.toMap()
        return MintAttempt.AllFailed(
            failures.sortedBy { order[it.recipeId] ?: Int.MAX_VALUE })
    }

    private suspend fun raceWave(
        plan: RecipePlan,
        wave: List<WireRecipe>,
        perRecipeTimeoutMs: Long,
        headStartMs: Long,
        failures: MutableList<AttemptFailure>,
    ): MintedRecipe? = coroutineScope {
        val jobs = wave.mapIndexed { index, recipe ->
            async {
                // Rank stagger 150ms: fast rank-1 wins, slow/refused rank-1
                // is overtaken by the already-racing next host.
                delay(if (index == 0) 0L else maxOf(headStartMs, index * RANK_STAGGER_MS))
                try {
                    mintAndProbe(plan, recipe, perRecipeTimeoutMs)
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
        val pending = jobs.toMutableList()
        while (pending.isNotEmpty() && winner == null) {
            val done = select {
                pending.forEach { job -> job.onAwait { job to it } }
            }
            pending.remove(done.first)
            val (minted, failure) = done.second
            if (minted != null) winner = minted
            else if (failure != null) failures += failure
        }
        // First ready plays instantly; cancel every other mint/probe.
        jobs.forEach { it.cancel() }
        winner
    }

    private suspend fun mintAndProbe(
        plan: RecipePlan,
        recipe: WireRecipe,
        perRecipeTimeoutMs: Long,
    ): Pair<MintedRecipe?, AttemptFailure?> {
        val attempts = (recipe.maxAttempts ?: 1).coerceIn(1, WireRecipe.MAX_RECIPE_ATTEMPTS)
        var lastFailure: RecipeFailure? = null
        val minted = try {
            withTimeoutOrNull(perRecipeTimeoutMs.coerceAtLeast(1L)) {
                var result: MintedRecipe? = null
                for (attempt in 1..attempts) {
                    val startedAt = clockMs()
                    when (val outcome = engine.mint(recipe, transport, band = plan.band)) {
                        is RecipeOutcome.Minted -> {
                            // Probe first small piece/manifest only.
                            val probeFailure = probeMinted(outcome.minted)
                            if (probeFailure == null) { result = outcome.minted; break }
                            lastFailure = probeFailure
                            reporter?.reportFailed(plan, recipe, probeFailure,
                                clockMs() - startedAt)
                        }
                        is RecipeOutcome.Failed -> {
                            lastFailure = outcome.failure
                            reporter?.reportFailed(plan, recipe, outcome.failure,
                                clockMs() - startedAt)
                        }
                    }
                }
                result
            }
        } catch (e: CancellationException) { throw e }
        if (minted != null) {
            DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                summary = "Recipe winner: " + (recipe.host ?: "?") + " " + (recipe.protocol ?: ""),
                detail = "steps=" + recipe.steps.size + " band=" + (plan.band ?: "auto"), host = recipe.host))
            return minted to null
        }
        val failure = lastFailure ?: RecipeFailure(RecipeErrorClass.TIMEOUT, 0, detail =
            "recipe timed out after ${perRecipeTimeoutMs}ms").also {
            reporter?.reportFailed(plan, recipe, it, perRecipeTimeoutMs)
        }
        DiagnosticsBus.record(DiagnosticsEvent(0, clockMs(), DiagnosticsType.RESOLVER, DiagnosticsSeverity.WARNING,
            summary = "Recipe failed: " + (recipe.host ?: "?"),
            detail = "class=" + failure.errorClass + " step=" + failure.failedStep, host = recipe.host,
            error = failure.errorClass.name))
        return null to AttemptFailure(recipe.recipeId, failure)
    }

    /** Null = ready. Range-probe 64KiB; HLS must look like a manifest. */
    private suspend fun probeMinted(minted: MintedRecipe): RecipeFailure? {
        var url = minted.fileUrl
        repeat(4) {
            val response = try {
                transport.fetch(RecipeHttpRequest(
                    url = url,
                    headers = minted.headers + ("Range" to "bytes=0-65535"),
                ))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                return RecipeFailure(RecipeErrorClass.NETWORK, 0, detail =
                    "probe failed: ${e.javaClass.simpleName}")
            }
            when {
                response.status in 300..399 -> {
                    val location = response.header("Location")
                        ?: return RecipeFailure(RecipeErrorClass.HTTP_STATUS, 0, detail =
                            "probe redirect without location")
                    // Malformed redirect fails only this copy; the
                    // other best+2 copies keep racing silently.
                    url = resolveProbeUrl(url, location)
                        ?: return RecipeFailure(RecipeErrorClass.INVALID_RECIPE, 0, detail =
                            "probe redirect malformed")
                }
                response.status == 200 || response.status == 206 -> {
                    val isHls = url.substringBefore('?').endsWith(".m3u8", true) ||
                        url.substringBefore('?').endsWith(".txt", true) ||
                        minted.recipe.protocol.equals("hls", true)
                    if (!isHls) return null
                    if (!response.body.contains("#EXTM3U")) {
                        return RecipeFailure(RecipeErrorClass.INVALID_RECIPE, 0, detail =
                            "probe manifest invalid")
                    }
                    // 3884: probe like the player loads — master alone
                    // can pass while variant/segment refuses (Referer
                    // gate). Walk first variant -> first segment, same
                    // headers, small range only.
                    return probeHlsDeep(minted, url, response.body)
                }
                else -> return RecipeFailure(RecipeErrorClass.HTTP_STATUS, 0, detail =
                    "probe HTTP ${response.status}")
            }
        }
        return RecipeFailure(RecipeErrorClass.HTTP_STATUS, 0, detail = "probe too many redirects")
    }

    /** First variant + first segment, same headers as playback. */
    private suspend fun probeHlsDeep(
        minted: MintedRecipe, masterUrl: String, masterBody: String,
    ): RecipeFailure? {
        // 3892 Eetha: probe LOWEST variant (fastest segment proves
        // host/headers); first variant was 1080p on a slow host and
        // the deep probe timed out the sole copy.
        val variant = lowestVariantUri(masterBody)
            ?: return null // media playlist itself; segment check below via master
        // Malformed variant is a failed copy, never "ready": null
        // here would crown a broken winner and stop the fallback.
        val variantUrl = resolveProbeUrl(masterUrl, variant)
            ?: return RecipeFailure(RecipeErrorClass.INVALID_RECIPE, 0, detail =
                "probe variant malformed")
        val vResp = try {
            transport.fetch(RecipeHttpRequest(
                url = variantUrl, headers = minted.headers))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            return RecipeFailure(RecipeErrorClass.NETWORK, 0, detail =
                "probe variant failed: ${e.javaClass.simpleName}")
        }
        if (vResp.status !in 200..299) {
            return RecipeFailure(RecipeErrorClass.HTTP_STATUS, 0, detail =
                "probe variant HTTP ${vResp.status}")
        }
        if (!vResp.body.contains("#EXTM3U")) return null // direct media
        val segment = vResp.body.lineSequence()
            .map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?: return null
        val segUrl = resolveProbeUrl(variantUrl, segment)
            ?: return RecipeFailure(RecipeErrorClass.INVALID_RECIPE, 0, detail =
                "probe segment malformed")
        val sResp = try {
            transport.fetch(RecipeHttpRequest(
                url = segUrl,
                // First small piece only: 8KiB proves segment gate.
                headers = minted.headers + ("Range" to "bytes=0-8191")))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            return RecipeFailure(RecipeErrorClass.NETWORK, 0, detail =
                "probe segment failed: ${e.javaClass.simpleName}")
        }
        return if (sResp.status == 200 || sResp.status == 206) null
        else RecipeFailure(RecipeErrorClass.HTTP_STATUS, 0, detail =
            "probe segment HTTP ${sResp.status}")
    }

    /**
     * Report a play that started on a minted recipe (spec §3 `played`).
     * Called by the play launcher, not by the mint walk — a mint that
     * never reaches the player is not a play. Fire-and-forget.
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
        return when (val attempt = mintFrom(plan, startId)) {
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
        val startedAt = clockMs()
        return when (val outcome = engine.mint(recipe, transport)) {
            is RecipeOutcome.Minted -> outcome.minted
            is RecipeOutcome.Failed -> {
                reporter?.reportFailed(
                    plan = plan,
                    recipe = recipe,
                    failure = outcome.failure,
                    elapsedMs = clockMs() - startedAt,
                )
                null
            }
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
 * Resolve a probe URL (redirect Location, HLS variant/segment).
 * Null = truly malformed, so that copy fails and the next races.
 * A bare space is encoded once first: some hosts serve segment
 * names with spaces and the player encodes them, so a sole copy
 * must not be dropped for that alone.
 */
internal fun resolveProbeUrl(base: String, ref: String): String? {
    val trimmed = ref.trim()
    if (trimmed.isEmpty()) return null
    return runCatching { java.net.URI(base).resolve(trimmed).toString() }.getOrNull()
        ?: runCatching {
            java.net.URI(base.replace(" ", "%20"))
                .resolve(trimmed.replace(" ", "%20")).toString()
        }.getOrNull()
}

/** Play race size: best copy + 2 silent fallbacks, never more. */
const val PLAY_RACE_MAX_RECIPES: Int = 3

/** Manual host head start before the other hosts join the race. */
const val MANUAL_HEAD_START_MS: Long = 2_000L

/** Per-rank race stagger; refusal/slow host is overtaken, fast rank wins. */
const val RANK_STAGGER_MS: Long = 150L
