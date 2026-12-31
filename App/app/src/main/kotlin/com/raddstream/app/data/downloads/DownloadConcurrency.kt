package com.raddstream.app.data.downloads

import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsType

/**
 * Lane3 (23 Dec 2026): how many titles download at once, decided once.
 *
 * 1 starves a season queue behind one slow host; 3-4 split the same
 * link, multiply host connections (429 risk) and make every ETA worse
 * with no total-speed gain. 2 is the default: one slow copy never
 * blocks the next episode, and the per-title connection budget below
 * keeps the total socket count where one title used to put it.
 * The panel (max_parallel_downloads) may set 1..4; a user pick is
 * capped by the panel, never raised past it.
 */
object DownloadConcurrency {
    const val DEFAULT_PARALLEL = 2
    const val MAX_PARALLEL = 4

    fun resolve(panelValue: Int?, userPick: Int? = null): Int {
        val panel = (panelValue ?: DEFAULT_PARALLEL).coerceIn(1, MAX_PARALLEL)
        return minOf(userPick ?: Int.MAX_VALUE, panel).coerceAtLeast(1)
    }

    /** Free title slots right now; never negative when the panel lowers the limit mid-flight. */
    fun freeSlots(limit: Int, activeCount: Int): Int =
        (limit.coerceIn(1, MAX_PARALLEL) - activeCount).coerceAtLeast(0)

    /**
     * Segmented parts per title: the panel parts budget is shared by
     * the parallel titles (8 parts / 2 titles = 4 each, the shipped
     * start), capped at the engine hard cap. A panel budget of 1-2
     * stays 1 per title rather than being rounded up past the panel.
     */
    fun partsPerTitle(panelPartsMax: Int, parallelLimit: Int): Int {
        val budget = panelPartsMax.coerceIn(1, 16)
        val limit = parallelLimit.coerceIn(1, MAX_PARALLEL)
        return (budget / limit).coerceIn(1, 8)
    }

    /**
     * Speed-max (24 Dec 2026): the parts budget is shared by the
     * titles ACTUALLY downloading, not by the parallel limit. Before
     * this, one lone title still got 8/2 = 4 connections and the
     * adaptive ramp to 8 could never happen (maxWorkers was capped
     * at the same 4) — a per-connection-throttled host stayed at
     * half speed for the common one-download case. A second title
     * starting later takes its share (4); the first title's extra
     * sockets are bounded by the OkHttp dispatcher cap and the
     * adaptive gate halves workers at once on a host 429.
     */
    fun partsPerActiveTitle(panelPartsMax: Int, activeTitles: Int, parallelLimit: Int): Int {
        val limit = parallelLimit.coerceIn(1, MAX_PARALLEL)
        return partsPerTitle(panelPartsMax, activeTitles.coerceIn(1, limit))
    }

    /** HLS segment window per title: ~12 sockets total, 6 for one title as shipped. */
    fun hlsWindowPerTitle(parallelLimit: Int): Int =
        (12 / parallelLimit.coerceIn(1, MAX_PARALLEL)).coerceIn(3, 6)

    /**
     * Honest aggregate percent for the shared notification: null when
     * any active total is unknown (a guessed denominator lies), else
     * combined bytes, capped at 99 until every title is READY.
     */
    /**
     * A finishing job releases its claim when it is the registered
     * job, or when registration has not landed yet (a download that
     * finishes before pump() registers it — otherwise its slot leaks
     * and the queue stalls below the parallel limit forever). A
     * different registered job (restart) keeps the claim.
     */
    fun finishingJobReleasesClaim(registered: Any?, finishing: Any?): Boolean =
        registered == null || registered == finishing

    /** Combined speed + ETA for parallel titles; ETA null if any total unknown. */
    fun aggregateSpeedEta(
        progress: List<Pair<Long, Long>>,
        rates: List<Long>,
    ): Pair<Long, Long?> {
        val speed = rates.filter { it > 0L }.sum()
        // Same honesty as the single-title ETA: an unknown or
        // playlist-sized total, or an estimate already exhausted
        // (downloaded >= total before READY proof), hides the ETA
        // instead of reading "almost done" for every title at once.
        if (speed <= 0L || progress.isEmpty() || progress.any {
                it.second <= 0L || it.first >= it.second ||
                    com.raddstream.app.data.cache.KeepIdentity.isPlaylistSized(it.second)
            }
        ) {
            return speed to null
        }
        val remaining = progress.sumOf { (it.second - it.first).coerceAtLeast(0L) }
        return speed to DownloadSpeed.etaSeconds(remaining, speed)
    }

    /** Pause-all targets: every queued or moving title, nothing finished. */
    fun pauseAllIds(rows: List<Pair<String, DeviceDownloadState>>): List<String> =
        rows.filter {
            it.second == DeviceDownloadState.QUEUED ||
                it.second == DeviceDownloadState.DOWNLOADING
        }.map { it.first }

    /**
     * Lane9c: Resume-all targets — every truly paused title, nothing
     * else. A PREPARING row is not paused (its tap pipeline owns it and
     * its URL is unverified), and FAILED/PARTIAL rows keep their own
     * per-title Retry: Resume-all must not silently burn attempts on
     * titles the viewer never paused.
     */
    fun resumeAllIds(
        rows: List<Triple<String, DeviceDownloadState, String?>>,
    ): List<String> = rows.filter {
        it.second == DeviceDownloadState.PAUSED &&
            it.third != DeviceDownloadPauseKind.PREPARING
    }.map { it.first }

    /** Lane9c paused-summary title; null when nothing is paused. */
    fun pausedSummaryTitle(pausedCount: Int): String? = when {
        pausedCount <= 0 -> null
        pausedCount == 1 -> "1 download paused"
        else -> "$pausedCount downloads paused"
    }

    /**
     * Lane9c paused-summary line: up to two titles named, the rest
     * counted, then the honest saved total. Blank titles are dropped,
     * never invented; with no title at all the saved total stands alone.
     */
    fun pausedSummaryText(titles: List<String>, savedText: String): String {
        val named = titles.map { it.trim() }.filter { it.isNotEmpty() }
        val shown = named.take(2).joinToString(", ")
        val more = if (named.size > 2) " +${named.size - 2} more" else ""
        val head = (shown + more).trim()
        return if (head.isEmpty()) "$savedText saved" else "$head · $savedText saved"
    }

    /** Lane9c: one paused title resumes by name, many resume as all. */
    fun resumeAllActionLabel(pausedCount: Int): String =
        if (pausedCount == 1) "Resume" else "Resume all"

    /** A failed title must not overwrite the shared progress notification. */
    fun terminalUsesSeparateNotification(othersActive: Boolean): Boolean = othersActive

    fun aggregatePercent(progress: List<Pair<Long, Long>>): Int? {
        if (progress.isEmpty() || progress.any { it.second <= 0L }) return null
        val done = progress.sumOf { it.first.coerceAtLeast(0L) }
        val total = progress.sumOf { it.second }
        if (total <= 0L) return null
        return ((done * 100L) / total).toInt().coerceIn(0, 99)
    }
}

/**
 * Lane3 shared gate (23 Dec 2026): ONE title budget for both download
 * engines. Before this, the device-file service allowed 2 titles and
 * the in-app keep engine allowed its own 2, so 4 titles could pull at
 * once on one link — every speed/ETA lied and hosts saw double the
 * connections. Now both engines claim here first (default 2 total,
 * panel max_parallel_downloads), release on finish/pause/cancel, and
 * a release wakes BOTH queues so the next title starts at once,
 * whichever engine it belongs to. Preview/playback buffering is not a
 * download claim; a preview promoted to a keep claims then.
 */
object SharedDownloadGate {
    private val lock = Any()
    // 5059: claims carry a token. A terminal release for an OLD
    // drive (pause/cancel job winding down after a resume already
    // re-claimed the same title) must never free the NEW claim —
    // that leak/steal left later downloads Waiting with no bytes.
    private val claims = mutableMapOf<String, Long>()
    private var nextClaimToken: Long = 0L
    private val wakeActions = mutableMapOf<String, () -> Unit>()

    @Volatile
    var limit: Int = DownloadConcurrency.DEFAULT_PARALLEL
        private set

    fun setLimit(value: Int) {
        limit = value.coerceIn(1, DownloadConcurrency.MAX_PARALLEL)
    }

    /** One wake action per engine; re-registering replaces, never stacks. */
    fun setWake(owner: String, action: () -> Unit) {
        synchronized(lock) { wakeActions[owner] = action }
    }

    /** Claim one title slot. Same owner+key twice is the same claim. */
    fun tryClaim(owner: String, key: String, limit: Int): Boolean =
        tryClaimToken(owner, key, limit) != null

    /**
     * Claim one title slot and return its token (null = gate full).
     * Same owner+key again returns the SAME token — one title, one
     * slot — until a terminal release frees it, after which the
     * next claim mints a fresh token.
     */
    fun tryClaimToken(owner: String, key: String, limit: Int): Long? {
        setLimit(limit)
        val id = "$owner:$key"
        synchronized(lock) {
            claims[id]?.let { return it }
            // Buffering yield: no NEW title starts into a player
            // stall. A held claim above is never refused — its
            // transfer yields between chunks (PlaybackYield).
            // Queued titles wake when buffering clears or the
            // episode cap is spent (PlaybackBufferingGate).
            if (PlaybackBufferingGate.isYielding()) return null
            if (claims.size >= this.limit) return null
            val token = ++nextClaimToken
            claims[id] = token
            return token
        }
    }

    fun isClaimed(owner: String, key: String): Boolean =
        synchronized(lock) { "$owner:$key" in claims }

    /** Token of the live claim for owner+key, null when unclaimed. */
    fun claimToken(owner: String, key: String): Long? =
        synchronized(lock) { claims["$owner:$key"] }

    fun activeCount(): Int = synchronized(lock) { claims.size }

    /**
     * Release one claim on a terminal path (complete / fail /
     * cancel / pause) and wake both queues; no claim = no wake.
     * Every real release leaves a debug slot row with the count
     * left, so a leaked slot is visible in the Timeline.
     */
    fun release(owner: String, key: String, reason: String = "terminal"): Boolean {
        val actions: List<() -> Unit>
        val left: Int
        synchronized(lock) {
            if (claims.remove("$owner:$key") == null) return false
            left = claims.size
            actions = wakeActions.values.toList()
        }
        DiagnosticsBus.recordAction(
            DiagnosticsType.DOWNLOAD,
            "action download-gate-release",
            "owner=$owner reason=$reason slotsUsed=$left limit=$limit",
        )
        actions.forEach { runCatching { it() } }
        return true
    }

    /**
     * Release only the claim [token] minted. A finishing old drive
     * whose title was already re-claimed (resume after pause) finds
     * a different token and frees nothing. True = slot freed.
     */
    fun releaseToken(owner: String, key: String, token: Long, reason: String = "terminal"): Boolean {
        val actions: List<() -> Unit>
        val left: Int
        synchronized(lock) {
            val current = claims["$owner:$key"] ?: return false
            if (current != token) {
                DiagnosticsBus.recordAction(
                    DiagnosticsType.DOWNLOAD,
                    "action download-gate-stale-release-ignored",
                    "owner=$owner reason=$reason slotsUsed=${claims.size} limit=$limit",
                )
                return false
            }
            claims.remove("$owner:$key")
            left = claims.size
            actions = wakeActions.values.toList()
        }
        DiagnosticsBus.recordAction(
            DiagnosticsType.DOWNLOAD,
            "action download-gate-release",
            "owner=$owner reason=$reason slotsUsed=$left limit=$limit",
        )
        actions.forEach { runCatching { it() } }
        return true
    }

    /** Release every claim of one engine (service destroy): no slot leaks past it. */
    fun releaseAll(owner: String, reason: String = "destroy"): Int {
        val keys = synchronized(lock) {
            claims.keys.filter { it.startsWith("$owner:") }
                .map { it.removePrefix("$owner:") }
        }
        keys.forEach { release(owner, it, reason) }
        return keys.size
    }

    /** Panel raised the limit: queued titles in both engines may start. */
    fun wakeAll() {
        val actions = synchronized(lock) { wakeActions.values.toList() }
        actions.forEach { runCatching { it() } }
    }
}
