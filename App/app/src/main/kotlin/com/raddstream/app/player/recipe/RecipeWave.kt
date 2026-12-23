package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe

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

    /** Safety ceiling on wave fetches in one play (30 copies): a
     *  server that always claims more / always invents fresh ids
     *  must not loop a Play tap forever. Normal stop is has_more
     *  false / total reached / no fresh ids, well before this. */
    const val MAX_WAVE_FETCHES: Int = 10

    /** Tried ids after one more failed batch: order kept, blanks
     *  dropped, never a duplicate (the exclude list only grows). */
    fun accumulateTried(existing: List<String>?, batchIds: List<String?>): List<String> =
        (existing.orEmpty() + batchIds.mapNotNull { it?.trim()?.takeIf { id -> id.isNotEmpty() } })
            .distinct()

    /** Batch recipes that are not already tried. A blank-id recipe
     *  cannot be excluded by id, so it stays fresh exactly once per
     *  batch answer; an all-tried batch answers empty = no more. */
    fun freshRecipes(recipes: List<WireRecipe>, triedIds: List<String>): List<WireRecipe> {
        val tried = triedIds.toSet()
        return recipes.filter { recipe ->
            val id = recipe.recipeId?.trim()
            id.isNullOrEmpty() || id !in tried
        }
    }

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
    fetchNextWave: suspend (excludeRecipeIds: List<String>) -> RecipePlan?,
): RecipeWaveOutcome {
    var plan = initialPlan
    var waveFetches = 0
    var attempt = firstAttempt?.invoke() ?: runner.mintForPlay(plan)
    while (attempt is RecipeRunner.MintAttempt.AllFailed) {
        val tried = RecipeWavePolicy.accumulateTried(
            plan.triedRecipeIds,
            plan.ordered().map { it.recipeId },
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
        waveFetches++
        val fresh = RecipeWavePolicy.freshRecipes(next.recipes, tried)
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
            band = next.band ?: plan.band,
            releaseId = next.releaseId ?: plan.releaseId,
            audioLanguages = next.audioLanguages.orEmpty()
                .ifEmpty { plan.audioLanguages.orEmpty() },
            triedRecipeIds = tried,
        )
        attempt = runner.mintForPlay(plan)
    }
    return RecipeWaveOutcome(attempt, plan, waveFetches)
}
