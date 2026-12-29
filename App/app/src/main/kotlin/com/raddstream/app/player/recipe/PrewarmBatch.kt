package com.raddstream.app.player.recipe

import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.network.models.WireRecipe
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/**
 * Batch predictive prewarm policy + recipe shelf (24 Dec 2026).
 *
 * Home/Search/Detail already rank visible + surrounding titles
 * ([rankPrewarmCandidates]); this turns that ranked list into
 * ONE POST /api/v2/prewarm/batch ask (priority + tap
 * probability per title) and shelves the best+2 recipes it
 * returns, keyed by title, so the mint starter races from the
 * shelf instead of paying one /api/v2/play round trip per
 * title. Titles past the mint budget stay recipe-ready on the
 * shelf: a press/focus/Detail warm inside the TTL joins them
 * with zero recipe fetch.
 *
 * Pure decisions + an in-memory shelf only — fetching and
 * minting stay in the starter/repository. The shelf never
 * serves a different unit than Detail's chosen print (the
 * starter checks unit == print releaseId), never serves past
 * the server TTL, and a 404 (old server, no batch route) parks
 * the batch path for [PREWARM_BATCH_404_BACKOFF_MS] while the
 * old per-title /play warm keeps working.
 */

data class PrewarmBatchAsk(
    val titleId: Long,
    val priority: Double,
    val probability: Double,
)

data class PrewarmBatchCaps(
    val maxItems: Int,
    val maxBytes: Int,
    val networkType: String,
)

/** Server caps are Wi-Fi 24/384 KiB, mobile 12/160 KiB; the
 *  client only ever shrinks them (Data Saver mobile asks
 *  6 titles / 80 KiB — small seed rule, owner 04:20 PKT). A
 *  metered hotspot spends like mobile, not Wi-Fi. */
internal fun prewarmBatchCaps(
    onWifi: Boolean,
    metered: Boolean,
    dataSaver: Boolean,
): PrewarmBatchCaps = when {
    onWifi && !metered -> PrewarmBatchCaps(24, 384 * 1024, "wifi")
    dataSaver -> PrewarmBatchCaps(6, 80 * 1024, "mobile")
    else -> PrewarmBatchCaps(12, 160 * 1024, "mobile")
}

/**
 * Ranked title ids -> batch asks: deduped keeping the best
 * seat, capped, priority descending with rank, probability
 * decaying from 0.95 so the server's byte budget truncates
 * the least-likely titles first. Deterministic for the same
 * ranked set — the ETag revalidation depends on it.
 */
internal fun prewarmBatchAsks(
    rankedTitleIds: List<Long>,
    caps: PrewarmBatchCaps,
): List<PrewarmBatchAsk> {
    val ids = rankedTitleIds.filter { it > 0 }.distinct()
        .take(caps.maxItems.coerceAtLeast(0))
    return ids.mapIndexed { index, titleId ->
        PrewarmBatchAsk(
            titleId = titleId,
            priority = (ids.size - index).toDouble(),
            probability = (0.95 * 0.85.pow(index)).coerceAtLeast(0.05),
        )
    }
}

/** Canonical identity of one batch ask, for the ETag cache:
 *  same ranked set + network + band = same key, so a repeat
 *  pass revalidates (304, zero bytes) instead of re-downloading
 *  the same recipes. */
internal fun prewarmBatchRequestKey(
    asks: List<PrewarmBatchAsk>,
    caps: PrewarmBatchCaps,
    quality: String?,
): String = buildString {
    append(caps.networkType).append('|')
    append(quality ?: "").append('|')
    append(caps.maxItems).append('|').append(caps.maxBytes)
    for (ask in asks) append('|').append(ask.titleId)
}

/** Shelf cap: browsing rail after rail must not leak plans. */
internal const val PREWARM_BATCH_SHELF_MAX: Int = 48

/** Old server without the batch route: park batch asks this
 *  long, old per-title warm path carries on. */
internal const val PREWARM_BATCH_404_BACKOFF_MS: Long = 10 * 60_000L

/** Server TTL is 120 s; clamp whatever arrives so a bad value
 *  can neither pin recipes forever nor kill them instantly. */
internal fun prewarmBatchTtlMs(ttlSeconds: Long?): Long =
    (ttlSeconds ?: 120L).coerceIn(10L, 120L) * 1000L

object PrewarmBatchShelf {

    data class Entry(
        val unitId: Long,
        val recipes: List<WireRecipe>,
        val recommendedRecipeId: String?,
        val hasMoreRecipes: Boolean?,
        val totalRecipes: Int?,
        val serverTimeSeconds: Long?,
        val expiresAtMs: Long,
        /** Host-isolation generation at shelf time. */
        val generation: String? = CacheGeneration.current,
        /** TTL the server granted for this set. A 304 refresh
         *  extends by THIS, never by a hardcoded default past
         *  the granted lifetime. 0 = unknown (old entries). */
        val grantedTtlMs: Long = 0L,
        /** Wall stamp when shelved; a read before it is a clock
         *  rollback and must not read as fresh. 0 = unknown. */
        val storedAtMs: Long = 0L,
    ) {
        fun toPlan(band: String?): RecipePlan = RecipePlan(
            recipes = recipes,
            releaseId = unitId,
            band = band,
            serverTimeSeconds = serverTimeSeconds,
            recommendedRecipeId = recommendedRecipeId,
            protocol = recipes.firstOrNull()?.protocol,
            hasMoreRecipes = hasMoreRecipes,
            totalRecipes = totalRecipes,
        )
    }

    private val entries = ConcurrentHashMap<Long, Entry>()

    private data class EtagRow(
        val etag: String,
        val expiresAtMs: Long,
        val generation: String?,
        val grantedTtlMs: Long,
        val storedAtMs: Long,
    )

    // requestKey -> etag row with its granted TTL
    private val etags = ConcurrentHashMap<String, EtagRow>()

    @Volatile
    private var unavailableUntilMs: Long = 0L

    fun put(titleId: Long, entry: Entry, nowMs: Long) {
        if (titleId <= 0 || entry.recipes.isEmpty()) return
        // A batch that landed after a generation flip never shelves.
        if (entry.generation != CacheGeneration.current) return
        entries[titleId] = entry
        if (entries.size > PREWARM_BATCH_SHELF_MAX) {
            // Expired first, then soonest-to-expire: the freshest
            // ranked sets are the ones a tap is about to need.
            entries.entries
                .sortedBy { it.value.expiresAtMs }
                .take(entries.size - PREWARM_BATCH_SHELF_MAX)
                .forEach { entries.remove(it.key) }
        }
        // A backwards clock never extends a shelf entry.
        if (nowMs < 0) entries.remove(titleId)
    }

    /** Fresh entry or null; expired entries are evicted, never
     *  served — a stale recipe set is a cold tap, not a warm. */
    fun get(titleId: Long, nowMs: Long): Entry? {
        val entry = entries[titleId] ?: return null
        if (entry.generation != CacheGeneration.current) {
            entries.remove(titleId, entry)
            return null
        }
        if (nowMs >= entry.expiresAtMs) {
            entries.remove(titleId, entry)
            return null
        }
        // Clock rollback: shelved in the future is not fresh.
        if (entry.storedAtMs > 0L && nowMs < entry.storedAtMs) {
            return null
        }
        return entry
    }

    /** 304 revalidation: the same recipe set is still current,
     *  so its shelf life extends by one granted TTL without a
     *  body. The extension is the TTL the server granted for
     *  THIS set, capped by any TTL the caller names: a 304
     *  must never extend past the server-granted lifetime with
     *  a hardcoded default. An already-expired or rollback-
     *  stamped entry is not resurrected. */
    fun refresh(titleIds: List<Long>, nowMs: Long, ttlMs: Long? = null): Int {
        var refreshed = 0
        for (titleId in titleIds) {
            val entry = entries[titleId] ?: continue
            // A 304 for a pre-flip set extends nothing.
            if (entry.generation != CacheGeneration.current) {
                entries.remove(titleId, entry)
                continue
            }
            if (nowMs >= entry.expiresAtMs) {
                entries.remove(titleId, entry)
                continue
            }
            if (entry.storedAtMs > 0L && nowMs < entry.storedAtMs) {
                continue
            }
            val granted = entry.grantedTtlMs.takeIf { it > 0L }
            val extendMs = listOfNotNull(
                granted,
                ttlMs?.takeIf { it > 0L },
            ).minOrNull() ?: prewarmBatchTtlMs(null)
            entries[titleId] = entry.copy(
                expiresAtMs = nowMs + extendMs,
                grantedTtlMs = granted ?: extendMs,
                storedAtMs = nowMs,
            )
            refreshed++
        }
        return refreshed
    }

    /** 304 revalidation also extends the ETag row by its own
     *  granted TTL, so the next pass can revalidate again
     *  instead of paying a full body while the shelf lives. */
    fun refreshEtag(requestKey: String, nowMs: Long): Boolean {
        val row = etags[requestKey] ?: return false
        if (row.generation != CacheGeneration.current ||
            nowMs >= row.expiresAtMs ||
            (row.storedAtMs > 0L && nowMs < row.storedAtMs)
        ) {
            etags.remove(requestKey, row)
            return false
        }
        val extendMs = row.grantedTtlMs.takeIf { it > 0L }
            ?: prewarmBatchTtlMs(null)
        etags[requestKey] = row.copy(
            expiresAtMs = nowMs + extendMs,
            grantedTtlMs = extendMs,
            storedAtMs = nowMs,
        )
        return true
    }

    fun etagFor(requestKey: String, nowMs: Long): String? {
        val row = etags[requestKey] ?: return null
        // A pre-flip ETag must never 304 the new generation away.
        if (nowMs >= row.expiresAtMs ||
            row.generation != CacheGeneration.current ||
            (row.storedAtMs > 0L && nowMs < row.storedAtMs)
        ) {
            etags.remove(requestKey)
            return null
        }
        return row.etag
    }

    fun putEtag(
        requestKey: String,
        etag: String?,
        nowMs: Long,
        ttlMs: Long,
        generation: String? = CacheGeneration.current,
    ) {
        val clean = etag?.trim()?.takeIf { it.isNotEmpty() } ?: return
        // Load-bearing: a pre-flip ETag stored after the purge
        // would 304 against an empty shelf (zero recipes).
        if (generation != CacheGeneration.current) return
        if (etags.size > 16) etags.clear()
        etags[requestKey] = EtagRow(
            clean, nowMs + ttlMs, generation, ttlMs, nowMs)
    }

    fun markUnavailable(nowMs: Long) {
        unavailableUntilMs = nowMs + PREWARM_BATCH_404_BACKOFF_MS
    }

    fun unavailable(nowMs: Long): Boolean = nowMs < unavailableUntilMs

    internal fun clear() {
        entries.clear()
        etags.clear()
        unavailableUntilMs = 0L
    }

    internal fun entryCount(): Int = entries.size
}
