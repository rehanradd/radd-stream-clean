package com.raddstream.app.viewmodel

/**
 * Reopen rule (13 Dec 2026, build 3472 field report): exiting the player
 * stops the service player but the session store keeps the bundle, so a
 * fresh PlayerViewModel reopening the SAME handle used to early-return on
 * "bundle already installed" — pendingTitle stayed null (generic
 * generic-title top bar), no load was requested (black surface at the old
 * 0:45), and the centre Play tap prepared the stopped item from 0.
 *
 * The bundle being installed is therefore not proof this ViewModel began
 * it. Only a bundle THIS ViewModel began may skip the begin; every other
 * open re-begins, which re-seeds resume and either offers it or loads at it.
 */
internal fun shouldSkipBeginBundle(begunResumeKey: String?, resumeKey: String, bundleMatches: Boolean): Boolean =
    bundleMatches && begunResumeKey != null && begunResumeKey == resumeKey

/**
 * Where a Play tap on a stopped (STATE_IDLE) item must seek after prepare:
 * the remembered resume point, never 0 when one exists. Null = start at 0
 * (nothing remembered, or the remembered point is the start itself).
 */
internal fun idleResumeSeekMs(rememberedMs: Long?): Long? =
    rememberedMs?.takeIf { it > 0L }

/** Device-local history key for a row the catalog could not name to sync. */
internal fun localOnlyWorkRef(postId: Int, workId: Long): String? = when {
    postId > 0 -> "local-post:$postId"
    workId > 0L -> "local-work:$workId"
    // APK4503: v2 rows carry id = -workId. Dropping the sentinel made
    // history save/lookup miss and Continue Watching vanish.
    postId < 0 -> "local-work:${-postId}"
    else -> null
}

/** Route id for a history row, recovering identity from a local ref. */
internal fun resumeRoutePostId(postId: Int, workRef: String): Int {
    if (postId != 0) return postId
    val ref = workRef.trim()
    return when {
        ref.startsWith("local-work:") ->
            ref.removePrefix("local-work:").toIntOrNull()?.let { -it } ?: 0
        ref.startsWith("local-post:") ->
            ref.removePrefix("local-post:").toIntOrNull() ?: 0
        else -> 0
    }
}

/** True for a [localOnlyWorkRef] stand-in — never a server handle. */
internal fun isLocalOnlyWorkRef(workRef: String?): Boolean =
    workRef != null && (workRef.startsWith("local-post:") || workRef.startsWith("local-work:"))

/** Composite begun identity: same handle, different episode is a new begin. */
internal fun begunIdentity(resumeKey: String, season: Int, episode: Int): String = "$resumeKey|$season:$episode"

/** Ticker may publish controller facts only for the current bundle item. */
internal fun tickerMayPublish(awaitingNewItem: Boolean, currentMediaId: String?, bundleMediaIds: Set<String>): Boolean {
    if (awaitingNewItem) return false
    if (bundleMediaIds.isEmpty() || currentMediaId in bundleMediaIds) return true
    // 3710 pack retarget: same file, bundle S:E moved, item S:E old.
    fun norm(id: String?): String? = id?.split(":")?.let {
        if (it.size >= 4) it.toMutableList().apply { this[2] = "*"; this[3] = "*" }.joinToString(":") else id
    }
    return norm(currentMediaId) != null && bundleMediaIds.any { norm(it) == norm(currentMediaId) }
}

/**
 * 3710: id mismatch (mint/hash/target drift) blocked ticker forever —
 * time stuck 0:00 while playing, awaiting never cleared. After 3s the
 * playing item IS current; publish rather than freeze.
 */
internal fun tickerGateExpired(blockedSinceMs: Long, nowMs: Long): Boolean =
    blockedSinceMs > 0L && nowMs - blockedSinceMs >= 3_000L
