package com.raddstream.app.player.recipe

import android.util.Log
import com.raddstream.app.data.QualityCategory
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Home top-titles mint warm + Detail winner join (23 Dec 2026).
 *
 * Owner rule: the top Home titles start their best+2 mint race at app
 * open, so the winner is already minted when the viewer reaches Detail
 * and taps Play; Detail joins that race instead of starting a second
 * one. This store is the shared shelf between the two screens: keyed by
 * print (release id), carrying the band and best+2 recipe ids the race
 * ran, the in-flight/finished attempt, and when it minted.
 *
 * Safety shape, all enforced by the callers + the pure policy below:
 *  - Wi-Fi / unmetered only for the Home speculation (never mobile
 *    data, even when the viewer allowed mobile for posters/plans).
 *  - Top [HOME_MINT_WARM_TITLES] titles only, one title at a time;
 *    inside a title the existing runner races best+2 and probes only
 *    the first small piece / manifest — no video bytes beyond probe.
 *  - A winner is reused only inside [MINT_WARM_FRESH_MS] (90 s) and
 *    inside the recipe's own mint TTL, same print, compatible band,
 *    and the winning recipe must exist in Play's own plan.
 *  - Playback, a download start, or the network turning metered
 *    cancels every in-flight warm except the print about to play.
 *  - Diagnostics log host + timing only. A minted URL is never logged.
 */
internal const val HOME_MINT_WARM_TITLES: Int = 4
internal const val MINT_WARM_FRESH_MS: Long = 90_000L
internal const val MINT_WARM_MAX_RECIPES: Int = 3

/** Pure gate: Home speculation runs on Wi-Fi/unmetered only, never busy. */
internal fun homeMintWarmAllowed(
    onWifi: Boolean,
    metered: Boolean,
    playbackOrDownloadBusy: Boolean,
): Boolean = onWifi && !metered && !playbackOrDownloadBusy

/** Identity of one warm race: same print, band and best+2 recipe ids. */
internal fun mintWarmKey(releaseId: Int, band: String?, recipeIds: List<String?>): String =
    (listOf(releaseId.toString(), band.orEmpty().lowercase()) +
        recipeIds.take(MINT_WARM_MAX_RECIPES).map { it.orEmpty() })
        .joinToString("|")

internal fun isMintWarmFresh(mintedAtMs: Long?, nowMs: Long): Boolean {
    val atMs = mintedAtMs ?: return false
    return nowMs >= atMs && nowMs - atMs <= MINT_WARM_FRESH_MS
}

/**
 * Pure join decision for a FINISHED warm: reuse only a real mint, same
 * print, compatible band (either side unnamed, or same quality
 * category), winner present in Play's plan, inside the 90 s cap and
 * the recipe mint TTL. An all-failed warm never blocks Play — the
 * caller races fresh over the full plan, recipes past best+2 included.
 */
internal fun mintWarmJoinReusable(
    entryReleaseId: Int,
    entryBand: String?,
    printReleaseId: Int,
    planBand: String?,
    winnerRecipeId: String?,
    planRecipeIds: Collection<String?>,
    mintedAtMs: Long?,
    mintTtlSeconds: Long?,
    nowMs: Long,
): Boolean {
    if (entryReleaseId != printReleaseId) return false
    if (entryBand != null && planBand != null &&
        !QualityCategory.sameCategory(entryBand, planBand)
    ) return false
    if (winnerRecipeId.isNullOrBlank() || winnerRecipeId !in planRecipeIds) return false
    if (!isMintWarmFresh(mintedAtMs, nowMs)) return false
    val ttlSeconds = mintTtlSeconds?.takeIf { it > 0 } ?: return true
    return nowMs - mintedAtMs!! <= ttlSeconds * 1000L
}

/** Where a warm race started; a Home runner carries no reporter. */
enum class MintWarmSource { HOME, DETAIL }

object MintWarmStore {

    class Entry(
        val key: String,
        val releaseId: Int,
        val band: String?,
        val recipeIds: List<String?>,
        val source: MintWarmSource,
        val startedAtMs: Long,
        val runner: RecipeRunner,
        val deferred: Deferred<RecipeRunner.MintAttempt>,
        @Volatile var mintedAtMs: Long? = null,
    )

    // Store-owned scope: a warm survives Home leaving composition and
    // Detail opening over it; only cancelInFlight / replacement / the
    // freshness window end it. Supervisor so one host failure is data.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val entries = ConcurrentHashMap<Int, Entry>()

    fun peek(releaseId: Int): Entry? {
        val entry = entries[releaseId] ?: return null
        if (entry.deferred.isCompleted &&
            !isMintWarmFresh(entry.mintedAtMs, System.currentTimeMillis())
        ) {
            // Finished and stale (or all-failed): never joinable again.
            entries.remove(releaseId, entry)
            return null
        }
        return entry
    }

    /**
     * Join-or-start the best+2 race for [plan] on [releaseId]. An
     * existing entry for the same print with a compatible band is
     * returned as-is (the join); a different band replaces it and the
     * stale race is cancelled so two bands never race one print.
     */
    fun startOrJoin(
        releaseId: Int,
        plan: RecipePlan,
        source: MintWarmSource,
        runner: RecipeRunner,
    ): Entry? {
        val racePlan = plan.copy(recipes = plan.ordered().take(MINT_WARM_MAX_RECIPES))
        if (racePlan.recipes.isEmpty()) return null
        peek(releaseId)?.let { existing ->
            val bandOk = existing.band == null || racePlan.band == null ||
                QualityCategory.sameCategory(existing.band, racePlan.band)
            if (bandOk) return existing
            existing.deferred.cancel()
            entries.remove(releaseId, existing)
        }
        val recipeIds = racePlan.recipes.map { it.recipeId }
        val key = mintWarmKey(releaseId, racePlan.band, recipeIds)
        val startedAtMs = System.currentTimeMillis()
        lateinit var holder: Entry
        val deferred = scope.async {
            val attempt = runCatching { runner.mintForPlay(racePlan) }
                .getOrElse { RecipeRunner.MintAttempt.AllFailed(emptyList()) }
            if (attempt is RecipeRunner.MintAttempt.Minted) {
                // holder is assigned right after async{} returns; a
                // mint cannot finish before that in practice (network),
                // but never let the log path crash the race if it did.
                runCatching { holder.mintedAtMs = attempt.minted.mintedAtMs }
                logWarm(
                    "winner source=" + source + " release=" + releaseId +
                        " host=" + (attempt.minted.recipe.host ?: "?") +
                        " band=" + (racePlan.band ?: "auto") +
                        " recipes=" + racePlan.recipes.size +
                        " mintMs=" + (attempt.minted.mintedAtMs - startedAtMs),
                )
            } else {
                logWarm(
                    "allFailed source=" + source + " release=" + releaseId +
                        " recipes=" + racePlan.recipes.size +
                        " mintMs=" + (System.currentTimeMillis() - startedAtMs),
                )
            }
            attempt
        }
        holder = Entry(key, releaseId, racePlan.band, recipeIds, source, startedAtMs, runner, deferred)
        entries[releaseId] = holder
        logWarm(
            "start source=" + source + " release=" + releaseId +
                " band=" + (racePlan.band ?: "auto") + " recipes=" + racePlan.recipes.size,
        )
        return holder
    }

    /**
     * Playback / download / metered stop: cancel every in-flight warm
     * except [exceptReleaseId] (the print Play is joining). Finished
     * winners stay — they cost no bandwidth and die by freshness.
     */
    fun cancelInFlight(exceptReleaseId: Int? = null, reason: String) {
        var cancelled = 0
        for ((releaseId, entry) in entries) {
            if (releaseId == exceptReleaseId) continue
            if (!entry.deferred.isCompleted) {
                entry.deferred.cancel()
                entries.remove(releaseId, entry)
                cancelled++
            }
        }
        if (cancelled > 0) {
            logWarm("cancelInFlight reason=" + reason + " count=" + cancelled)
        }
    }

    /**
     * Diagnostics must never break a mint: on a plain JVM (unit tests)
     * android.util.Log has no native side and throws
     * UnsatisfiedLinkError, which runCatching absorbs. Host + timing
     * only — a minted URL is never logged.
     */
    private fun logWarm(message: String) {
        runCatching { Log.i("MintWarm", message) }
    }
}
