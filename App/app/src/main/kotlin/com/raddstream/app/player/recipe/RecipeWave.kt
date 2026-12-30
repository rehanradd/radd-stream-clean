package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Wave recipes: /play serves one ranked batch (3) plus
 * `has_more_recipes` / `total_recipes`. When every copy in a batch
 * fails mint (Detail / Player mint race) or first frame (Player
 * failover exhausted -> give-up), the app silently asks for the next
 * ranked batch with `exclude_recipe_ids` = every id already tried,
 * races it the same way, and repeats — wave 2, wave 3, … — until a
 * copy plays or the server truly has no more (`has_more_recipes`
 * false, tried reaching `total_recipes`, or a batch with no fresh
 * id). No card, no host text: the existing honest error/fallback is
 * reached only after the last wave. Pure decision + accumulation
 * here so Detail, Player and tests share one rule.
 */
object RecipeWavePolicy {
    /** Recipes per wave fetch — same batch size as wave 1. */
    const val BATCH_LIMIT: Int = 3

    /** Lane10 dead knob: panel race_hosts now sizes the wave batch
     *  (clamped to the panel's own 1..6); default stays best+2=3. */
    fun batchLimit(panelRaceHosts: Int?): Int =
        (panelRaceHosts ?: BATCH_LIMIT).coerceIn(1, 6)

    /** Safety ceiling on wave fetches in one play (30 copies): a
     *  server that always claims more / always invents fresh ids
     *  must not loop a Play tap forever. Normal stop is has_more
     *  false / total reached / no fresh ids, well before this. */
    const val MAX_WAVE_FETCHES: Int = 10

    /** Tried ids after one more failed batch: order kept, blanks
     *  dropped, never a duplicate (the exclude list only grows). */
    /** Deterministically dead failure: re-racing cannot heal it
     *  this play. Timeout/network are NOT dead — a slow copy may
     *  answer next wave, so it stays eligible (not excluded). */
    fun isDeterministicDead(failure: RecipeFailure): Boolean = when (failure.errorClass) {
        RecipeErrorClass.EXTRACT_FAILED,
        RecipeErrorClass.INVALID_RECIPE,
        RecipeErrorClass.EXPIRED -> true
        RecipeErrorClass.HTTP_STATUS ->
            failure.httpStatus in setOf(400, 401, 403, 404, 410, 451)
        else -> false
    }

    /** Exclude list from one all-failed batch: only dead copies.
     *  Ready runner-ups and timeout copies stay eligible. */
    fun deadIds(failures: List<RecipeRunner.AttemptFailure>): List<String> =
        failures.filter { isDeterministicDead(it.failure) }
            .mapNotNull { it.recipeId?.trim()?.takeIf { id -> id.isNotEmpty() } }
            .distinct()

    fun accumulateTried(existing: List<String>?, batchIds: List<String?>): List<String> =
        (existing.orEmpty() + batchIds.mapNotNull { it?.trim()?.takeIf { id -> id.isNotEmpty() } })
            .distinct()

    /** Batch recipes that are not already tried, de-duplicated by id.
     *  A blank-id recipe in a WAVE batch is never fresh: it cannot be
     *  excluded by id, so it cannot be proven different from a copy
     *  that already failed — keeping it re-raced the same dead copy
     *  wave after wave until the fetch ceiling. Wave 1 blank ids
     *  still race (the initial plan is never filtered here); an
     *  all-tried / blank-only batch answers empty = no more. */
    fun freshRecipes(
        recipes: List<WireRecipe>,
        triedIds: List<String>,
        triedIdentityKeys: Set<String> = emptySet(),
    ): List<WireRecipe> {
        val tried = triedIds.toSet()
        val seen = HashSet<String>()
        return recipes.orEmpty().filterNotNull().filter { recipe ->
            val id = recipe.recipeId?.trim()
            if (!id.isNullOrEmpty()) {
                id !in tried && seen.add("id:$id")
            } else {
                // Team C 24 Dec: blank-id copies could never be
                // wave-2 fresh, so a blank-id batch ended fallback
                // after best+2. Identity (host/rank/link/copy/step
                // shape) proves a blank copy is a different copy;
                // a re-served same blank copy still stops waves.
                val key = RecipePlan.recipeIdentityKey(recipe)
                triedIdentityKeys.isNotEmpty() && key !in triedIdentityKeys && seen.add(key)
            }
        }
    }

    /** Player give-up auto-wave gate: the per-play round cap binds
     *  even when a plan is staged. Before, rounds were counted but
     *  only consulted with no plan, and waveFetchesSoFar was always
     *  0 — a server inventing fresh ids looped give-up -> wave ->
     *  give-up forever, 10 fetches per cycle. */
    fun shouldAutoWave(
        hasMoreRecipes: Boolean?,
        totalRecipes: Int?,
        triedIds: List<String>,
        autoRoundsSoFar: Int,
    ): Boolean = autoRoundsSoFar < MAX_WAVE_FETCHES &&
        shouldFetchNextWave(hasMoreRecipes, totalRecipes, triedIds, 0)

    /**
     * Fetch another wave after a batch all-failed?
     * - `has_more_recipes == false` -> stop (truly no more).
     * - tried already reaching `total_recipes` -> stop, even if
     *   has_more disagrees (total is the harder truth).
     * - has_more true, or total past tried -> fetch.
     * - both unknown (older server / merged manual plan) -> fetch:
     *   the exclude list makes the answer either fresh copies or
     *   an all-tried batch, which [freshRecipes] turns into a stop.
     *   Never re-race the same batch blindly.
     */
    fun shouldFetchNextWave(
        hasMoreRecipes: Boolean?,
        totalRecipes: Int?,
        triedIds: List<String>,
        waveFetchesSoFar: Int,
    ): Boolean {
        if (waveFetchesSoFar >= MAX_WAVE_FETCHES) return false
        if (hasMoreRecipes == false) return false
        if (totalRecipes != null && totalRecipes > 0 && triedIds.size >= totalRecipes) return false
        return true
    }
}

/** Outcome of racing wave after wave: the mint verdict plus the
 *  final plan (its tried ids / has_more are what the next fail
 *  path — Player first-frame give-up — continues from). */
data class RecipeWaveOutcome(
    val attempt: RecipeRunner.MintAttempt,
    val plan: RecipePlan,
    val waveFetches: Int,
)

/**
 * Race [initialPlan]; on AllFailed silently fetch + race the next
 * ranked batch (excluding every tried id) until a mint wins or
 * [RecipeWavePolicy] says truly no more. [firstAttempt] lets a
 * caller keep its special first race (manual host head start,
 * cached-copy head start); later waves are plain parallel races.
 * [fetchNextWave] answers the next batch's plan, or null when the
 * server call failed / answered nothing — that stops the waves and
 * the caller falls back exactly as before waves existed.
 */
suspend fun raceRecipeWaves(
    initialPlan: RecipePlan,
    runner: RecipeRunner,
    firstAttempt: (suspend () -> RecipeRunner.MintAttempt)? = null,
    autoRace: Boolean = false,
    autoMaxHeight: Int? = null,
    fetchNextWave: suspend (excludeRecipeIds: List<String>) -> RecipePlan?,
): RecipeWaveOutcome {
    var plan = initialPlan
    var waveFetches = 0
    var attempt = firstAttempt?.invoke()
        ?: runner.mintForPlay(plan, autoRace = autoRace, autoMaxHeight = autoMaxHeight)
    // A caller fetch/mint wrapped in runCatching can swallow the
    // parent cancellation and hand back a plan anyway; never keep
    // fetching waves for a play the viewer already left.
    currentCoroutineContext().ensureActive()
    // Ids raced in THIS loop: filtered locally so a re-served
    // timeout copy is not re-raced wave after wave, while the
    // server exclude list below names only deterministically
    // dead copies (timeout/ready copies stay eligible later).
    val racedIds = ArrayList<String>()
    while (attempt is RecipeRunner.MintAttempt.AllFailed) {
        // Only copies the attempt actually raced: an Auto race
        // tries a candidate subset, and marking the whole plan
        // raced dropped untried copies the server re-served in
        // the next wave. Null (custom first attempt that did not
        // name its set) keeps the old whole-plan marking.
        racedIds += attempt.racedRecipeIds
            ?: plan.ordered().mapNotNull { it.recipeId }
        val tried = RecipeWavePolicy.accumulateTried(
            plan.triedRecipeIds,
            RecipeWavePolicy.deadIds(attempt.failures),
        )
        val exhausted = plan.copy(triedRecipeIds = tried)
        if (!RecipeWavePolicy.shouldFetchNextWave(
                plan.hasMoreRecipes, plan.totalRecipes, tried, waveFetches,
            )
        ) {
            return RecipeWaveOutcome(attempt, exhausted, waveFetches)
        }
        val next = fetchNextWave(tried)
            ?: return RecipeWaveOutcome(attempt, exhausted, waveFetches)
        currentCoroutineContext().ensureActive()
        waveFetches++
        val fresh = RecipeWavePolicy.freshRecipes(
            next.recipes,
            RecipeWavePolicy.accumulateTried(tried, racedIds),
            plan.ordered().map { RecipePlan.recipeIdentityKey(it) }.toSet(),
        )
        if (fresh.isEmpty()) {
            // Server re-served only tried copies: truly no more,
            // whatever has_more claimed. Mark it so Player's
            // first-frame path does not ask the same question again.
            return RecipeWaveOutcome(
                attempt,
                exhausted.copy(hasMoreRecipes = false),
                waveFetches,
            )
        }
        plan = next.copy(
            recipes = fresh,
            // The wave answers for the same copy/band/language: keep
            // the running play's band + language truth when the new
            // batch omits them, and carry every tried id forward.
            // Fallback lane: wave 2 keeps the running band. A server
            // wave band (1080) overriding a manual 480 / Auto seed
            // broke manual-exact and the Auto ceiling in one move.
            band = plan.band ?: next.band,
            releaseId = next.releaseId ?: plan.releaseId,
            // A wave answer omitting has_more/total must not erase
            // the running truth — losing total re-opened fetches
            // past the server's own copy count.
            hasMoreRecipes = next.hasMoreRecipes ?: plan.hasMoreRecipes,
            totalRecipes = next.totalRecipes ?: plan.totalRecipes,
            audioLanguages = next.audioLanguages.orEmpty()
                .ifEmpty { plan.audioLanguages.orEmpty() },
            subtitleLanguage = next.subtitleLanguage ?: plan.subtitleLanguage,
            triedRecipeIds = tried,
        )
        attempt = runner.mintForPlay(plan, autoRace = autoRace, autoMaxHeight = autoMaxHeight)
        currentCoroutineContext().ensureActive()
    }
    return RecipeWaveOutcome(attempt, plan, waveFetches)
}
