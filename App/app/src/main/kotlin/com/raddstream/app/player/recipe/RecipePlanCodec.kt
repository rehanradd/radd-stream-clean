package com.raddstream.app.player.recipe

import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep

/**
 * Durable recipe-plan storage for downloads.
 *
 * Persist the RECIPE, never a minted URL: minted addresses are IP-bound and
 * short-lived, so pause/resume/process-death must re-mint on the phone.
 * Decode is fail-closed — a corrupt/empty/invalid plan is null, never a
 * half-plan the download paths would execute.
 */
object RecipePlanCodec {
    private val gson = buildRaddGson()

    fun encode(plan: RecipePlan?): String? {
        if (plan == null || plan.recipes.isEmpty()) return null
        // Persist the recipe, never a live secret: strip literal
        // secret-named header values at every level, but keep a
        // step's whole-value ${'$'}{var} token placeholder — it is not a
        // secret and pause/resume re-mint must re-extract a fresh
        // token from it. Recipe/output placeholders are not kept:
        // they are never substituted there.
        return runCatching { gson.toJson(plan.stripped()) }.getOrNull()
    }

    private fun Map<String, String>?.stripLiteralSecrets(
        keepStepPlaceholder: Boolean,
    ): Map<String, String> =
        orEmpty().filter { (name, value) ->
            name != null && value != null &&
                (!WireRecipe.isSecretHeaderName(name) ||
                    (keepStepPlaceholder &&
                        WireRecipe.stepTokenVar(name, value) != null))
        }

    private fun WireRecipeStep.stripped(): WireRecipeStep = copy(
        headers = headers.stripLiteralSecrets(keepStepPlaceholder = true),
        childSteps = childSteps?.filterNotNull()?.map { it.stripped() },
    )

    private fun RecipePlan.stripped(): RecipePlan = copy(
        recipes = recipes.orEmpty().filterNotNull().map { recipe ->
            recipe.copy(
                headers = recipe.headers
                    .stripLiteralSecrets(keepStepPlaceholder = false),
                outputHeaders = recipe.outputHeaders
                    .stripLiteralSecrets(keepStepPlaceholder = false),
                steps = recipe.steps.orEmpty().filterNotNull()
                    .map { it.stripped() },
            )
        },
    )

    fun decode(json: String?): RecipePlan? {
        val clean = json?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val plan = runCatching { gson.fromJson(clean, RecipePlan::class.java) }.getOrNull()
            ?: return null
        // 3864: drop only the invalid recipes — one bad recipe used to
        // null the whole plan, so valid fallback hosts never minted.
        // Play-first: incomplete-info recipes survive persistence;
        // only kill-switch / no-steps / over-cap recipes drop.
        // Legacy rows persisted before encode-side stripping may
        // carry a literal step token: strip on decode too (the
        // ${'$'}{var} placeholder survives for re-mint).
        val stripped = plan.stripped()
        val valid = stripped.recipes.orEmpty().filterNotNull()
            .filter { it.fatalReason() == null }
        if (valid.isEmpty()) return null
        // 3941 flaw 3: plans persisted before audioLanguages existed
        // decode that field as null (Gson skips the constructor) —
        // normalise so no reader meets a null list.
        return stripped.copy(
            recipes = valid,
            audioLanguages = stripped.audioLanguages.orEmpty(),
            triedRecipeIds = stripped.triedRecipeIds.orEmpty()
                .filter { it.isNotBlank() }.distinct(),
        )
    }
}
