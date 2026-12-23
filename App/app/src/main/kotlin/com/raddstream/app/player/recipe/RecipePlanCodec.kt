package com.raddstream.app.player.recipe

import com.raddstream.app.network.buildRaddGson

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
        return runCatching { gson.toJson(plan) }.getOrNull()
    }

    fun decode(json: String?): RecipePlan? {
        val clean = json?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val plan = runCatching { gson.fromJson(clean, RecipePlan::class.java) }.getOrNull()
            ?: return null
        // 3864: drop only the invalid recipes — one bad recipe used to
        // null the whole plan, so valid fallback hosts never minted.
        // Play-first: incomplete-info recipes survive persistence;
        // only kill-switch / no-steps / over-cap recipes drop.
        val valid = plan.recipes.orEmpty().filterNotNull()
            .filter { it.fatalReason() == null }
        if (valid.isEmpty()) return null
        // 3941 flaw 3: plans persisted before audioLanguages existed
        // decode that field as null (Gson skips the constructor) —
        // normalise so no reader meets a null list.
        return plan.copy(
            recipes = valid,
            audioLanguages = plan.audioLanguages.orEmpty(),
            triedRecipeIds = plan.triedRecipeIds.orEmpty()
                .filter { it.isNotBlank() }.distinct(),
        )
    }
}
