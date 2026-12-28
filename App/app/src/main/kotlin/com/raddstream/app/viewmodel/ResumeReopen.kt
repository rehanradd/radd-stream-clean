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

/**
 * Ticker may publish controller facts only for the current bundle item.
 * A matching item publishes even while [awaitingNewItem] is still set:
 * that match is the proof the awaited item arrived. An empty bundle
 * proves nothing about a non-null controller item — that item can be
 * the previous title still held by the process-singleton service.
 */
internal fun tickerMayPublish(
    awaitingNewItem: Boolean,
    currentMediaId: String?,
    bundleMediaIds: Set<String>,
    bundleFreshForGate: Boolean = true,
): Boolean {
    // While a new title loads, the installed bundle is still the
    // PREVIOUS title until beginBundle installs the new one. A
    // match against that stale bundle is the old title matching
    // itself — never proof the new item arrived (shared 2:35
    // repainted on every fresh title, 27 Dec 2026).
    if (awaitingNewItem && !bundleFreshForGate) return currentMediaId == null
    if (currentMediaId in bundleMediaIds) return true
    if (awaitingNewItem || bundleMediaIds.isEmpty()) return currentMediaId == null
    // 3710 pack retarget: same file, bundle S:E moved, item S:E old.
    fun norm(id: String?): String? = id?.split(":")?.let {
        if (it.size >= 4) it.toMutableList().apply { this[2] = "*"; this[3] = "*" }.joinToString(":") else id
    }
    return norm(currentMediaId) != null && bundleMediaIds.any { norm(it) == norm(currentMediaId) }
}

/**
 * 3710 id-drift escape, identity-safe (27 Dec 2026): after 3 s a
 * mismatched item may publish only when it is provably not the item
 * that was current before this load was requested. The old blanket
 * expiry accepted the previous title after 3 s whenever the new load
 * was slow or failed, repainting its frozen position/duration on the
 * new title. Unknown baseline never expires: no proof, no publish.
 */
/**
 * Banking identity (27 Dec 2026): a controller position may be
 * written under the current bundle's scope only when the item is
 * provably that bundle's item (or the drift-accepted item). The
 * ticker was gated, but pause/exit/ended banking was not: opening
 * title B while title A still sat in the singleton service banked
 * A's clock into B's history, and B then resumed at A's position.
 */
internal fun controllerItemMatchesBundle(
    currentMediaId: String?,
    bundleMediaIds: Set<String>,
    acceptedMediaId: String? = null,
): Boolean =
    !currentMediaId.isNullOrBlank() &&
        (currentMediaId == acceptedMediaId ||
            tickerMayPublish(false, currentMediaId, bundleMediaIds))

internal fun tickerGateMayExpire(
    blockedSinceMs: Long,
    nowMs: Long,
    baselineKnown: Boolean,
    baselineMediaId: String?,
    currentMediaId: String?,
    bundleMediaIds: Set<String> = emptySet(),
): Boolean =
    blockedSinceMs > 0L && nowMs - blockedSinceMs >= 3_000L &&
        baselineKnown && !baselineMediaId.isNullOrBlank() &&
        !currentMediaId.isNullOrBlank() &&
        currentMediaId != baselineMediaId &&
        bundleMediaIds.any { driftItemIsSameWork(currentMediaId, it) }

/**
 * Drift proof (27 Dec 2026, Build 4994 shared clock still painting):
 * media ids are kind:id:season:episode:workKey:handle:release:rank.
 * A drifted item may publish only when it is the SAME work as a
 * bundle item — same kind/id/workKey. A different title's item
 * (failover/preload/service leftover) never expires into this
 * title, however long it sits there. Same work, different episode
 * counts only when the handle is the same file (season pack
 * retarget); a different episode's own file is a different clock.
 */
internal fun driftItemIsSameWork(currentMediaId: String?, bundleMediaId: String?): Boolean {
    val cur = currentMediaId?.split(":") ?: return false
    val bun = bundleMediaId?.split(":") ?: return false
    if (cur.size < 8 || bun.size < 8) return false
    if (cur[0] != bun[0] || cur[1] != bun[1] || cur[4] != bun[4]) return false
    // Identity collapse guard: direct/unstaged 0 + blank/null workKey
    // is NO identity — never "same work" for any other title.
    val idKnown = (cur[1].toLongOrNull() ?: 0L) > 0L
    val workKnown = cur[4].isNotBlank() && cur[4] != "null"
    if (!idKnown && !workKnown) return false
    val curEp = cur[3].toIntOrNull() ?: 0
    val bunEp = bun[3].toIntOrNull() ?: 0
    if (curEp > 0 && bunEp > 0 && curEp != bunEp) return cur[5] == bun[5]
    return true
}

/** Resume guard for one load: a fresh load naming no resume starts at 0, never at the previous title's guard. */
internal fun resumeGuardForLoad(
    overrideMs: Long?,
    resumePositionMs: Long,
    currentGuardMs: Long,
    isQualitySwitch: Boolean,
): Long = when {
    overrideMs != null -> overrideMs.coerceAtLeast(0L)
    resumePositionMs > 0L -> resumePositionMs
    isQualitySwitch -> currentGuardMs
    else -> 0L
}

/** Blocked-ticker deadline: a load whose item never arrives still gives up on schedule. */
internal fun tickerGateDeadlineDue(
    loadRequestedAtMs: Long?,
    nowElapsedMs: Long,
    giveUpAfterMs: Long,
): Boolean =
    loadRequestedAtMs != null && nowElapsedMs - loadRequestedAtMs >= giveUpAfterMs

/** Gate diagnostic line: event class only, never an id/title/address. */
internal fun tickerGateDiagnosticLine(event: String): String =
    "gate event=$event"

/** Kept for the pure timing rule; production uses [tickerGateMayExpire]. */
internal fun tickerGateExpired(blockedSinceMs: Long, nowMs: Long): Boolean =
    blockedSinceMs > 0L && nowMs - blockedSinceMs >= 3_000L

/**
 * Pause-on-connect (27 Dec 2026 audit F2): a load armed before the
 * controller connected never paused the outgoing item, so the
 * previous title kept playing behind the new Detail. On connect,
 * pause only when a load is armed and the held item is not provably
 * this load's fresh-bundle item. A fresh ViewModel that armed
 * nothing (same-title reopen) never pauses here.
 */
internal fun shouldPauseOutgoingOnConnect(
    awaitingNewItem: Boolean,
    armedForLoad: Boolean,
    currentMediaId: String?,
    bundleFreshForGate: Boolean,
    bundleMediaIds: Set<String>,
): Boolean =
    awaitingNewItem && armedForLoad && !currentMediaId.isNullOrBlank() &&
        !(bundleFreshForGate && tickerMayPublish(false, currentMediaId, bundleMediaIds))
