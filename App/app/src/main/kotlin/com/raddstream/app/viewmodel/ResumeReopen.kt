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

/**
 * Load identity (28 Dec 2026 start jump): title/episode/copy in
 * one key. The resume key names the copy/handle; the bundle
 * target names the work and episode, so the same handle reused
 * for another episode is still a new identity.
 */
internal fun loadIdentityKey(
    resumeKey: String,
    kind: String?,
    id: Int,
    workKey: String?,
    season: Int,
    episode: Int,
): String = listOf(
    resumeKey, kind.orEmpty(), id.toString(), workKey.orEmpty(),
    season.toString(), episode.toString(),
).joinToString("|")

/**
 * Identity changed since the previous load. A quality switch is
 * the same scene on a new address even when its target identity
 * degraded, so it never counts as a change; the first load of a
 * ViewModel has no previous identity to leak from.
 */
internal fun loadIdentityChanged(
    previousIdentityKey: String?,
    identityKey: String,
    isQualitySwitch: Boolean,
): Boolean =
    !isQualitySwitch && previousIdentityKey != null &&
        previousIdentityKey != identityKey

/**
 * Resume guard for one load (28 Dec 2026): an identity change
 * (title/episode/copy) always resets the guard to that
 * identity's own named resume/override or 0 — the previous
 * title's guard never rides in and jumps the new title. An
 * unnamed load keeps the guard only for a same-identity
 * retry/quality switch, where the guard is this scene's place.
 */
internal fun resumeGuardForLoad(
    overrideMs: Long?,
    resumePositionMs: Long,
    currentGuardMs: Long,
    isQualitySwitch: Boolean,
    identityChanged: Boolean = false,
    sameIdentity: Boolean = false,
): Long = when {
    overrideMs != null -> overrideMs.coerceAtLeast(0L)
    identityChanged -> resumePositionMs.coerceAtLeast(0L)
    resumePositionMs > 0L -> resumePositionMs
    isQualitySwitch || sameIdentity -> currentGuardMs.coerceAtLeast(0L)
    else -> 0L
}

/**
 * Ticker clock truth (28 Dec 2026): before this load's first
 * rendered frame the published position/buffered stay frozen at
 * this load's own start, however far the raw controller clock
 * has run over poster/black. The raw value is debug-row truth
 * only. After the frame the live measured value owns the clock.
 */
internal fun tickerClockMs(
    firstFrameRendered: Boolean,
    ownStartPositionMs: Long,
    liveMs: Long,
): Long =
    if (firstFrameRendered) liveMs.coerceAtLeast(0L)
    else ownStartPositionMs.coerceAtLeast(0L)

/**
 * Start-clock publish quantum (30 Dec 2026): the start elapsed
 * clocks are read only at whole-second thresholds (hint /
 * actions / give-up stages, the notice's elapsed line), so
 * publishing the raw 200 ms ticker value recomposed the whole
 * player chrome 5x/s while starting for a number nobody paints
 * finer than a second. Floor to 1 s, like the request clock
 * already did; deadline decisions keep using the raw elapsed.
 */
internal fun quantizedStartElapsedMs(elapsedMs: Long): Long =
    elapsedMs.coerceAtLeast(0L) / 1_000L * 1_000L

/**
 * Chrome clock quantum (30 Dec 2026): the published position floors
 * to 500 ms steps so the seekbar/chrome recompose at most 2x/s (the
 * seekbar interpolates between steps). The subtitle overlay must
 * NOT read this clock: a cue starting just after a step waited the
 * floor remainder plus a ticker visit — ~700 ms late. The overlay
 * reads [subtitleClockMs] (the same display position, unfloored,
 * on its own flow so only the overlay subtree recomposes).
 */
internal fun chromeClockMs(displayMs: Long): Long =
    displayMs.coerceAtLeast(0L) / 500L * 500L

/** The overlay subtitle clock: the display position, never floored. */
internal fun subtitleClockMs(displayMs: Long): Long = displayMs.coerceAtLeast(0L)

/**
 * Which clock the overlay paints from: its own unfloored clock once
 * the ticker has published one, else the chrome position (the first
 * frames after an overlay loads, before the next 200 ms tick, must
 * not paint cues from 0 over a resumed scene).
 */
internal fun overlayClockMs(subtitleClockMs: Long, chromePositionMs: Long): Long =
    if (subtitleClockMs > 0L) subtitleClockMs else chromePositionMs.coerceAtLeast(0L)

/** No-frame-advancing watchdog window: picture absent this long while the clock runs is a failure, not a start. */
internal const val NO_FRAME_ADVANCING_AFTER_MS: Long = 4_000L

/** Minimum real clock advance inside the window that proves the copy is running without a picture. */
internal const val NO_FRAME_ADVANCING_MIN_ADVANCE_MS: Long = 1_000L

/**
 * Stall watchdog (28 Dec 2026, Dalimb clock-no-frame): play
 * intent, no rendered frame, and the controller position really
 * advancing for over [NO_FRAME_ADVANCING_AFTER_MS] means audio/
 * clock over poster/black. That is an error/retry wave plus a
 * debug row, never a silent moving clock. A merely slow start
 * (position not advancing) keeps the normal start deadline.
 */
internal fun noFrameAdvancingDue(
    playWhenReady: Boolean,
    firstFrameRendered: Boolean,
    sinceMs: Long,
    startPositionMs: Long,
    nowMs: Long,
    positionMs: Long,
): Boolean =
    playWhenReady && !firstFrameRendered && sinceMs > 0L &&
        nowMs - sinceMs > NO_FRAME_ADVANCING_AFTER_MS &&
        positionMs - startPositionMs >= NO_FRAME_ADVANCING_MIN_ADVANCE_MS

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
