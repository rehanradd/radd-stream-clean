package com.raddstream.app.player.recipe

import android.util.Log
import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.QualityCategory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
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
internal const val HOME_MINT_WARM_TITLES: Int = 12
internal const val MINT_WARM_FRESH_MS: Long = 90_000L
internal const val MINT_WARM_MAX_RECIPES: Int = 3
/** A warm race is best+2 in parallel under a 9.5 s per-recipe cap;
 *  in-flight past this is hung, never joinable — evict + cancel. */
internal const val MINT_WARM_INFLIGHT_MAX_MS: Long = 60_000L
/** Shelf cap: browsing Detail after Detail must not leak runners. */
internal const val MINT_WARM_MAX_ENTRIES: Int = 16
/** Lane4b: one Home mint-warm pass per cooldown. A winner stays
 *  fresh 90 s; re-racing on every Home refresh inside 2 min only
 *  re-spends host bandwidth, and an all-failed pass hammered the
 *  same best+2 hosts on each reload. */
internal const val HOME_MINT_WARM_COOLDOWN_MS: Long = 45_000L
/** Wi-Fi parallel title races (budget table below). */
internal const val HOME_MINT_WARM_PARALLEL: Int = 3

/** Owner 04:19-04:20 PKT 24 Dec: Wi-Fi races hosts ahead as much as
 * safely possible; mobile net gets the same race with a small seed.
 * One budget table so Home/Search/Detail/Next cannot drift apart. */
enum class RaceNetwork { WIFI, MOBILE, OFF }

data class RaceBudget(
    val titles: Int,
    val parallelTitles: Int,
    val seedBytes: Long,
    val cooldownMs: Long,
    val refreshAfterMs: Long,
)

internal fun raceBudget(network: RaceNetwork, panelPrewarmCount: Int? = null): RaceBudget {
    val base = when (network) {
        RaceNetwork.WIFI -> RaceBudget(12, 3, 2L * 1024 * 1024, 45_000L, 60_000L)
        RaceNetwork.MOBILE -> RaceBudget(6, 2, 256L * 1024, 60_000L, 60_000L)
        RaceNetwork.OFF -> RaceBudget(0, 0, 0L, 60_000L, 60_000L)
    }
    // Panel prewarm_count is a cap, never a raise past the safe budget;
    // 0 from the panel disables speculation outright.
    val cap = panelPrewarmCount?.coerceIn(0, 20) ?: return base
    return base.copy(titles = minOf(base.titles, cap))
}

internal fun raceAllowed(
    network: RaceNetwork,
    mobileAllowed: Boolean,
    playbackOrDownloadBusy: Boolean,
    cooldownElapsed: Boolean = true,
    panelPrewarmCount: Int? = null,
): Boolean = !playbackOrDownloadBusy && cooldownElapsed &&
    raceBudget(network, panelPrewarmCount).titles > 0 &&
    // Owner 24 Dec: mobile races by default (small seed budget);
    // mobileAllowed stays in the signature for callers, panel
    // cap 0 / busy / cooldown are the stops.
    network != RaceNetwork.OFF

/** Winner refresh: re-race before the 90 s freshness window dies, so a
 * viewer still reading Detail never taps into an expired mint. */
internal fun mintWarmRefreshDue(mintedAtMs: Long?, nowMs: Long, network: RaceNetwork): Boolean {
    val at = mintedAtMs ?: return false
    return nowMs >= at && nowMs - at >= raceBudget(network).refreshAfterMs
}

/** Offscreen cancel set: warmed prints no longer visible/likely. */
internal fun offscreenCancelIds(warmedIds: Collection<Int>, visibleIds: Collection<Int>): Set<Int> =
    warmedIds.toSet() - visibleIds.toSet()

/** Cache-hit truth for the race shelf: hits/(hits+misses), 0 when none. */
internal fun mintWarmHitPercent(hits: Long, misses: Long): Int {
    val total = hits + misses
    return if (total <= 0L) 0 else ((hits * 100L) / total).toInt()
}

/** Lane4b busy truth: PiP, real playback (playing/buffering) or a
 *  download in flight each own the bandwidth. PiP alone missed
 *  background playback and auto-resumed/smart downloads. */
internal fun homeWarmBusy(
    inPip: Boolean,
    playbackActive: Boolean,
    downloadActive: Boolean,
): Boolean = inPip || playbackActive || downloadActive

/** Lane4b cooldown: no pass yet, or the last pass is old enough.
 *  A backwards clock waits — speculation never wins a tie. */
internal fun homeMintWarmCooldownElapsed(
    lastPassAtMs: Long?,
    nowMs: Long,
): Boolean = lastPassAtMs == null ||
    (nowMs >= lastPassAtMs &&
        nowMs - lastPassAtMs >= HOME_MINT_WARM_COOLDOWN_MS)

/** Pure gate: Home speculation runs on Wi-Fi and mobile alike
 *  (owner 24 Dec), never busy, once per cooldown. */
internal fun homeMintWarmAllowed(
    onWifi: Boolean,
    metered: Boolean,
    playbackOrDownloadBusy: Boolean,
    cooldownElapsed: Boolean = true,
): Boolean =
    // Owner 04:20 PKT: race ahead on mobile too, seed small.
    // Metered shrinks the budget, it does not block; onWifi and
    // metered stay in the signature for callers/tests.
    !playbackOrDownloadBusy && cooldownElapsed

/** Identity of one warm race: same print, band, host-isolation
 *  generation and best+2 recipe ids. */
internal fun mintWarmKey(
    releaseId: Int,
    band: String?,
    recipeIds: List<String?>,
    generation: String? = null,
): String =
    (listOf(releaseId.toString(), band.orEmpty().lowercase(),
        generation?.trim().orEmpty()) +
        recipeIds.take(MINT_WARM_MAX_RECIPES).map { it.orEmpty() })
        .joinToString("|")

/** Warm raced at a higher Auto cap must not join a lower-cap Play. */
internal fun mintWarmCapCompatible(
    existingAutoMaxHeight: Int?,
    newAutoMaxHeight: Int?,
    existingAutoRace: Boolean,
    newAutoRace: Boolean,
): Boolean {
    if (!existingAutoRace || !newAutoRace) return true
    if (newAutoMaxHeight == null) return true
    return existingAutoMaxHeight != null &&
        existingAutoMaxHeight <= newAutoMaxHeight
}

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
/** Margin before refresh point: a joined mint must outlive Play start. */
internal const val MINT_WARM_REUSE_MARGIN_MS: Long = 15_000L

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
    winnerBand: String? = null,
    autoMaxHeight: Int? = null,
    inlineTransfer: Boolean = false,
    exactRecipeId: String? = null,
    refreshAfterSeconds: Long? = null,
    refreshBeforeExpirySeconds: Long? = null,
): Boolean {
    if (entryReleaseId != printReleaseId) return false
    // Exact-copy transfer: the viewer is already watching this
    // recipe inline, so band/ceiling re-judging must not swap it
    // for another copy; a different winner is a join miss.
    val exactCopy = !exactRecipeId.isNullOrBlank()
    if (exactCopy && winnerRecipeId != exactRecipeId) return false
    // Warm poisoning guard: an auto-race entry joins any plan band
    // below, so the winner's own band must be checked against the
    // joining Play's Auto ceiling. A Home warm raced at a higher
    // cap (or before a cap change) must never hand Play an
    // above-ceiling winner (Stranger AUTO-1080P black); Play then
    // races fresh and the allowed band can crown. Unknown winner
    // band still joins — unknown quality must play.
    if (!exactCopy && autoMaxHeight != null) {
        val winnerHeight = QualityCategory.heightOf(winnerBand)
        if (winnerHeight != null && winnerHeight > autoMaxHeight) return false
    }
    if (!exactCopy && entryBand != null && planBand != null &&
        entryBand != MintWarmStore.AUTO_RACE_BAND &&
        !QualityCategory.sameCategory(entryBand, planBand)
    ) return false
    if (winnerRecipeId.isNullOrBlank() || winnerRecipeId !in planRecipeIds) return false
    // APK4673 fullscreen transfer: the inline player is already
    // playing THIS mint, so the 90s warm-fresh window must not
    // force a re-race onto a different copy (Steps: Urdu vidrift
    // inline, proven-none vidout fullscreen + restart glitch).
    // The mint TTL below still bounds reuse.
    if (!inlineTransfer && !isMintWarmFresh(mintedAtMs, nowMs)) return false
    // Reuse only while safely before the recipe refresh point
    // (same truth as MintedRecipe.requiresRefresh), plus a
    // margin so Play does not start on a mint about to expire.
    // Before, reuse ran to exact TTL and joined dying mints.
    if (mintedAtMs == null) return false
    val mintTtl = mintTtlSeconds?.takeIf { it > 0 }?.coerceAtMost(86_400L)
    val refreshBeforeAt = mintTtl
        ?.minus(refreshBeforeExpirySeconds?.takeIf { it > 0 } ?: 0L)
        ?.takeIf { it > 0L }
    val ttlSeconds = listOfNotNull(
        refreshAfterSeconds?.takeIf { it > 0 }?.coerceAtMost(86_400L),
        refreshBeforeAt,
        mintTtl,
    ).minOrNull() ?: return true
    return nowMs - mintedAtMs!! + MINT_WARM_REUSE_MARGIN_MS < ttlSeconds * 1000L
}

/** Where a warm race started; a Home runner carries no reporter. */
enum class MintWarmSource { HOME, DETAIL, SEARCH, PRESS, SIMILAR }

object MintWarmStore {

    class Entry(
        val key: String,
        val releaseId: Int,
        val band: String?,
        val recipeIds: List<String?>,
        val source: MintWarmSource,
        val autoMaxHeight: Int? = null,
        val startedAtMs: Long,
        val runner: RecipeRunner,
        val deferred: Deferred<RecipeRunner.MintAttempt>,
        private val mintedAtRef: AtomicReference<Long?> =
            AtomicReference(null),
        /** Host-isolation generation this race started under. */
        val generation: String? = CacheGeneration.current,
    ) {
        /** Set by the race itself through the shared ref, so a mint
         *  finishing before startOrJoin returns still stamps it —
         *  the old lateinit holder lost that winner to peek eviction. */
        var mintedAtMs: Long?
            get() = mintedAtRef.get()
            set(value) { mintedAtRef.set(value) }

        /** Detail/Play adopted this race: a scroll/query queue
         *  supersede must not cancel the race a screen is
         *  joining. Playback/download cancel still applies. */
        @Volatile var adopted: Boolean = false
    }

    // Store-owned scope: a warm survives Home leaving composition and
    // Detail opening over it; only cancelInFlight / replacement / the
    // freshness window end it. Supervisor so one host failure is data.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Entry band marker: winner band was race-decided, join any. */
    const val AUTO_RACE_BAND: String = "auto-race"

    private val entries = ConcurrentHashMap<Int, Entry>()

    // Join-or-start, peek-evict and cancel must be one atomic step:
    // Home (IO) and Detail (main) racing startOrJoin both saw no
    // entry, both minted, and the loser's race was orphaned — never
    // cancelled, still spending bandwidth. Monitor is reentrant, so
    // startOrJoin may call peek under it.
    private val lock = Any()

    /**
     * Shelf look-up. [adopt] marks the entry Detail/Play-adopted:
     * the Detail join peeks then awaits, and that race must survive
     * scroll/query supersede and shelf pruning until it lands.
     * Plain peeks (queue dedupe, tests) never adopt.
     */
    fun peek(releaseId: Int, adopt: Boolean = false): Entry? = synchronized(lock) {
        val entry = entries[releaseId] ?: return null
        // Logical invalidation: a pre-flip race/winner never
        // joins, even before the physical purge cancels it.
        if (entry.generation != CacheGeneration.current) {
            if (!entry.deferred.isCompleted) entry.deferred.cancel()
            entries.remove(releaseId, entry)
            return null
        }
        val nowMs = System.currentTimeMillis()
        if (entry.deferred.isCompleted &&
            !isMintWarmFresh(entry.mintedAtMs, nowMs)
        ) {
            // Finished and stale (or all-failed): never joinable again.
            entries.remove(releaseId, entry)
            return null
        }
        if (!entry.deferred.isCompleted &&
            nowMs - entry.startedAtMs > MINT_WARM_INFLIGHT_MAX_MS
        ) {
            // Hung race: joining it would hang Play behind a mint
            // that is never coming back. Cancel and race fresh.
            entry.deferred.cancel()
            entries.remove(releaseId, entry)
            return null
        }
        if (adopt) entry.adopted = true
        entry
    }

    /** Drop finished-stale entries; cap the shelf by cancelling the
     *  oldest in-flight races. Caller holds [lock]. */
    private fun pruneLocked(nowMs: Long) {
        for ((releaseId, entry) in entries) {
            if (entry.deferred.isCompleted &&
                !isMintWarmFresh(entry.mintedAtMs, nowMs)
            ) entries.remove(releaseId, entry)
        }
        while (entries.size >= MINT_WARM_MAX_ENTRIES) {
            // Adopted (Detail/Play) races are never pruned: killing
            // the race a screen is awaiting forced a duplicate mint
            // at the Play tap. Shelf may exceed the cap briefly
            // rather than cancel an adopted race.
            val oldest = entries.values
                .filter { !it.adopted && !it.deferred.isCompleted }
                .minByOrNull { it.startedAtMs }
                ?: entries.values
                    .filter { !it.adopted }
                    .minByOrNull { it.startedAtMs }
                ?: break
            oldest.deferred.cancel()
            entries.remove(oldest.releaseId, oldest)
        }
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
        autoRace: Boolean = false,
        autoMaxHeight: Int? = null,
    ): Entry? = synchronized(lock) {
        val racePlan = plan.copy(recipes = plan.ordered().take(MINT_WARM_MAX_RECIPES))
        if (racePlan.recipes.isEmpty()) return null
        peek(releaseId)?.let { existing ->
            val bandOk = (existing.band == null || racePlan.band == null ||
                existing.band == AUTO_RACE_BAND ||
                QualityCategory.sameCategory(existing.band, racePlan.band)) &&
                mintWarmCapCompatible(
                    existing.autoMaxHeight, autoMaxHeight,
                    existing.band == AUTO_RACE_BAND, autoRace,
                )
            if (bandOk) {
                // Only a user-intent surface adopts. A Home/Search
                // queue re-joining its own race must stay cancellable
                // by the next scroll/query supersede.
                if (source == MintWarmSource.DETAIL ||
                    source == MintWarmSource.PRESS
                ) {
                    existing.adopted = true
                }
                // Detail/Play adoption ends speculation: lazy
                // secondary bands release at once (full race).
                if (source == MintWarmSource.DETAIL) {
                    existing.runner.releaseLazySecondaries()
                }
                val joinNo = DetailApiCount.mintRaceJoins.incrementAndGet()
                logWarm(
                    "joinExisting no=" + joinNo + " source=" + source +
                        " release=" + releaseId + " existingSource=" + existing.source,
                )
                return existing
            }
            // An adopted race is only replaced by Detail itself
            // (manual band change on the same screen). A queue
            // surface asking another band joins the adopted race
            // as-is instead of cancelling the screen's mint.
            if (existing.adopted && source != MintWarmSource.DETAIL) {
                return existing
            }
            DetailApiCount.mintRaceReplacements.incrementAndGet()
            existing.deferred.cancel()
            entries.remove(releaseId, existing)
        }
        pruneLocked(System.currentTimeMillis())
        val recipeIds = racePlan.recipes.map { it.recipeId }
        val key = mintWarmKey(
            releaseId, racePlan.band, recipeIds, CacheGeneration.current)
        val startedAtMs = System.currentTimeMillis()
        val mintedAtRef = AtomicReference<Long?>(null)
        val deferred = scope.async {
            // Cancellation is not AllFailed: converting it made a
            // cancelled warm look like a finished dead race and let
            // joiners fall through into wave fetches after a stop.
            val attempt = try {
                runner.mintForPlay(racePlan, autoRace = autoRace, autoMaxHeight = autoMaxHeight, speculative = source != MintWarmSource.DETAIL)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RecipeRunner.MintAttempt.AllFailed(emptyList())
            }
            if (attempt is RecipeRunner.MintAttempt.Minted) {
                mintedAtRef.set(attempt.minted.mintedAtMs)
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
        val holder = Entry(
            key, releaseId, if (autoRace) AUTO_RACE_BAND else racePlan.band, recipeIds, source,
            autoMaxHeight, startedAtMs, runner, deferred, mintedAtRef,
        )
        // A race Detail/Press starts is adopted from birth, not
        // only when a later join finds it.
        if (source == MintWarmSource.DETAIL ||
            source == MintWarmSource.PRESS
        ) {
            holder.adopted = true
        }
        entries[releaseId] = holder
        val startNo = DetailApiCount.mintRaceStarts.incrementAndGet()
        logWarm(
            "start no=" + startNo + " source=" + source + " release=" + releaseId +
                " band=" + (racePlan.band ?: "auto") + " recipes=" + racePlan.recipes.size,
        )
        holder
    }

    private val joinHits = java.util.concurrent.atomic.AtomicLong(0)
    private val joinMisses = java.util.concurrent.atomic.AtomicLong(0)

    /** Play joined a ready/in-flight warm (hit) or raced fresh (miss). */
    fun recordJoin(hit: Boolean) {
        if (hit) joinHits.incrementAndGet() else joinMisses.incrementAndGet()
        val h = joinHits.get(); val m = joinMisses.get()
        logWarm("join hit=" + hit + " hits=" + h + " misses=" + m +
            " hitPct=" + mintWarmHitPercent(h, m))
    }

    fun joinStats(): Pair<Long, Long> = joinHits.get() to joinMisses.get()

    /** Offscreen stop: cancel in-flight warms whose print left the
     * visible/likely set; finished winners cost nothing and stay. */
    fun cancelExcept(keepReleaseIds: Collection<Int>, reason: String) {
        val keep = keepReleaseIds.toSet()
        var cancelled = 0
        synchronized(lock) {
            for ((releaseId, entry) in entries) {
                if (releaseId in keep || entry.adopted) continue
                if (!entry.deferred.isCompleted) {
                    entry.deferred.cancel()
                    entries.remove(releaseId, entry)
                    cancelled++
                }
            }
        }
        if (cancelled > 0) logWarm("cancelExcept reason=" + reason + " count=" + cancelled)
    }

    /**
     * Playback / download / metered stop: cancel every in-flight warm
     * except [exceptReleaseId] (the print Play is joining). Finished
     * winners stay — they cost no bandwidth and die by freshness.
     */
    fun cancelInFlight(exceptReleaseId: Int? = null, reason: String) {
        var cancelled = 0
        synchronized(lock) {
        for ((releaseId, entry) in entries) {
            if (releaseId == exceptReleaseId) continue
            if (!entry.deferred.isCompleted) {
                entry.deferred.cancel()
                entries.remove(releaseId, entry)
                cancelled++
            }
        }
        }
        if (cancelled > 0) {
            logWarm("cancelInFlight reason=" + reason + " count=" + cancelled)
        }
    }

    /**
     * Query-change / offscreen sweep: cancel in-flight warms from
     * one [source] only (e.g. stale Search results), keeping
     * [exceptReleaseIds] and every other surface's race. Finished
     * winners stay — they cost no bandwidth and die by freshness.
     */
    fun cancelSource(source: MintWarmSource, exceptReleaseIds: Set<Int> = emptySet(), reason: String) {
        var cancelled = 0
        synchronized(lock) {
            for ((releaseId, entry) in entries) {
                if (entry.source != source || releaseId in exceptReleaseIds ||
                    entry.adopted
                ) continue
                if (!entry.deferred.isCompleted) {
                    entry.deferred.cancel()
                    entries.remove(releaseId, entry)
                    cancelled++
                }
            }
        }
        if (cancelled > 0) {
            logWarm("cancelSource source=" + source + " reason=" + reason + " count=" + cancelled)
        }
    }

    /**
     * Host-isolation generation purge: drop EVERY entry —
     * finished winners too (the other cancels keep them, which
     * is exactly wrong here) — and cancel in-flight races
     * including adopted ones. A Play tap mid-mint on a pre-flip
     * plan must not crown another host; its join fails into the
     * existing all-fail/wave refetch path, which asks under the
     * new generation. Correctness over that one tap's latency.
     */
    fun purgeForGeneration(reason: String): Int = synchronized(lock) {
        var n = 0
        for ((releaseId, entry) in entries.toMap()) {
            if (!entry.deferred.isCompleted) entry.deferred.cancel()
            entries.remove(releaseId, entry)
            n++
        }
        if (n > 0) logWarm("purgeForGeneration reason=$reason count=$n")
        n
    }

    /** Release ids with a warm on the shelf (diagnostics/tests). */
    fun activeReleaseIds(): Set<Int> = synchronized(lock) { entries.keys.toSet() }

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
