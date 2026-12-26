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
): String = listOf(
    server,
    releaseId.toString(),
    // Null prefer is sent as "quality" on the wire; key it the same.
    prefer?.trim()?.takeIf { it.isNotEmpty() }?.lowercase() ?: "quality",
    if (legacyReleaseId) "legacy" else "cat",
    copyId?.toString().orEmpty(),
    // 480p_or_lower / 540p / 480p are one quality category and
    // one server answer; raw spelling must not split the cache.
    QualityCategory.labelOf(quality) ?: quality.orEmpty().trim().lowercase(),
    excludeRecipeIds.map { it.trim() }.filter { it.isNotEmpty() }
        .distinct().sorted().joinToString(","),
    batchLimit?.toString().orEmpty(),
    authHash.toString(),
).joinToString("|")

internal fun recipePlanCacheFresh(storedAtMs: Long, nowMs: Long): Boolean =
    nowMs >= storedAtMs && nowMs - storedAtMs <= RECIPE_PLAN_CACHE_TTL_MS
