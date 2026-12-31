package com.raddstream.app.repository

import com.raddstream.app.data.QualityCategory

/**
 * Recipe plan cache policy (24 Dec 2026 follow-up): one
 * /api/v2/play answer may serve the same question again for
 * 45 s — Home/Search/press warm, Detail pre-resolve and the
 * Play tap asked the identical question seconds apart and each
 * paid the round trip. Short on purpose: ranking/proof truth
 * moves, and a dead recipe inside the window still fails its
 * mint probe and falls to the next copy / wave fetch with
 * excluded ids (a different key, never this entry).
 */
internal const val RECIPE_PLAN_CACHE_TTL_MS: Long = 45_000L
internal const val RECIPE_PLAN_CACHE_MAX_ENTRIES: Int = 32

/** Every input that changes the /play answer, in one key.
 *  [authHash] is a hash only — a credential never enters a key
 *  that could be logged; VIP and guest answers never share. */
internal fun recipePlanCacheKey(
    server: String,
    releaseId: Int,
    prefer: String?,
    legacyReleaseId: Boolean,
    copyId: Long?,
    quality: String?,
    excludeRecipeIds: List<String>,
    batchLimit: Int?,
    authHash: Int,
    // Host-isolation generation: a flip orphans every old plan
    // by key, before the physical purge even runs.
    generation: String? = null,
    // Host Debug coverage hunt: exclude_hosts changes the /play
    // answer, so it must change the key — otherwise a hunt call
    // excluding streamhg replays the cached streamhg plan for 45 s
    // and the hunt can never surface the next host.
    excludeHosts: List<String> = emptyList(),
): String = listOf(
    server,
    releaseId.toString(),
    // Null prefer is sent as "quality" on the wire; key it the same.
    prefer?.trim()?.takeIf { it.isNotEmpty() }?.lowercase() ?: "quality",
    if (legacyReleaseId) "legacy" else "cat",
    copyId?.toString().orEmpty(),
    // 480p_or_lower / 540p / 480p are one quality category and
    // one server answer; raw spelling must not split the cache.
    QualityCategory.canonicalBandKey(quality),
    excludeRecipeIds.map { it.trim() }.filter { it.isNotEmpty() }
        .distinct().sorted().joinToString(","),
    batchLimit?.toString().orEmpty(),
    authHash.toString(),
    generation?.trim().orEmpty(),
    excludeHosts.map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }.distinct().sorted()
        .joinToString(","),
).joinToString("|")

/** In-flight plan landing after a generation flip is discarded
 *  and refetched exactly once under the new generation; the
 *  second answer is returned as-is (bounded, never a loop). */
internal fun recipePlanRefetchNeeded(
    generationAtStart: String?,
    generationNow: String?,
    attempt: Int,
): Boolean = attempt == 0 && generationAtStart != generationNow

internal fun recipePlanCacheFresh(storedAtMs: Long, nowMs: Long): Boolean =
    nowMs >= storedAtMs && nowMs - storedAtMs <= RECIPE_PLAN_CACHE_TTL_MS
