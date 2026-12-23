package com.raddstream.app.player.recipe

import com.raddstream.app.network.RaddStreamApi
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Hybrid recipe engine — failure/play reports (spec §3).
 *
 * Fire-and-forget: a report never blocks playback, never throws, and
 * never carries a raw URL or secret in the body — ids and error
 * classes only. Identity rides the X-Device-Token header (the same
 * per-install UUID the prober uses; server stores only its hash and
 * ignores body device ids). Any failure of the report
 * call itself is swallowed: the server's demotion is best-effort, and
 * a dead report must never become a viewer-facing error.
 *
 * `played` is reported by the caller only after a real first frame;
 * `expired` when a minted URL dies mid-play/download. `failed` and
 * `stale` are reported by the runner as attempts happen.
 */
class RecipeReporter(
    private val api: RaddStreamApi,
    private val scope: CoroutineScope,
    /** Opaque per-install id (hashed on device); null skips reporting. */
    private val deviceId: String?,
    /** Build number, e.g. "3381" — for correlating engine-version bugs. */
    private val appVersion: String,
    /**
     * Per-install device token for the X-Device-Token header, fetched
     * inside the fire-and-forget launch so minting/reading it never
     * blocks playback. Null/failure = legacy report: the server
     * stages it capped per IP and never auto-applies it.
     */
    private val deviceToken: suspend () -> String? = { null },
) {

    fun reportFailed(plan: RecipePlan, recipe: WireRecipe, failure: RecipeFailure, elapsedMs: Long) {
        send(
            plan = plan,
            recipe = recipe,
            outcome = "failed",
            errorClass = failure.errorClass.wire,
            failedStep = failure.failedStep,
            httpStatus = failure.httpStatus,
            elapsedMs = elapsedMs,
            mintedOk = failure.mintedOk,
        )
    }

    fun reportStale(plan: RecipePlan, recipe: WireRecipe) {
        send(
            plan = plan,
            recipe = recipe,
            outcome = "stale",
            errorClass = null,
            failedStep = 0,
            httpStatus = 0,
            elapsedMs = 0L,
            mintedOk = false,
        )
    }

    fun reportPlayed(plan: RecipePlan, recipe: WireRecipe) {
        // Call sites fire at mint, before any frame: that is
        // "minted", never "played". True played (first frame) is
        // the playback beacon's job; the server ignores minted
        // for ranking instead of inflating success.
        send(
            plan = plan,
            recipe = recipe,
            outcome = "minted",
            errorClass = null,
            failedStep = 0,
            httpStatus = 0,
            elapsedMs = 0L,
            mintedOk = true,
        )
    }

    fun reportExpired(plan: RecipePlan, recipe: WireRecipe) {
        send(
            plan = plan,
            recipe = recipe,
            outcome = "failed",
            errorClass = RecipeErrorClass.EXPIRED.wire,
            failedStep = 0,
            httpStatus = 0,
            elapsedMs = 0L,
            mintedOk = true,
        )
    }

    private fun send(
        plan: RecipePlan,
        recipe: WireRecipe,
        outcome: String,
        errorClass: String?,
        failedStep: Int,
        httpStatus: Int,
        elapsedMs: Long,
        mintedOk: Boolean,
    ) {
        // No body device id any more: it was a hardware-derived
        // hash the server ignores; identity is the token header
        // (hash stored server-side) or the legacy anon bucket.
        val recipeId = recipe.recipeId ?: return
        val endpoint = plan.reportEndpoint?.takeIf { it.isNotBlank() }
            ?: RecipePlan.DEFAULT_REPORT_ENDPOINT
        scope.launch {
            runCatching {
                api.reportRecipe(
                    url = endpoint,
                    deviceToken = runCatching { deviceToken() }
                        .getOrNull()?.takeIf { it.isNotBlank() },
                    body = WireRecipeReport(
                        deviceId = null,
                        appVersion = appVersion,
                        recipeId = recipeId,
                        releaseId = plan.releaseId,
                        band = plan.band,
                        outcome = outcome,
                        errorClass = errorClass,
                        failedStep = failedStep,
                        httpStatus = httpStatus,
                        elapsedMs = elapsedMs,
                        attemptedAt = System.currentTimeMillis() / 1000L,
                        mintedOk = mintedOk,
                        attemptId = java.util.UUID.randomUUID()
                            .toString(),
                        qualityCategory = plan.band ?: recipe.band,
                    ),
                )
            }
        }
    }
}
