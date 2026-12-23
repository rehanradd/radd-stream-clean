package com.raddstream.app.data.downloads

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
        if (speed <= 0L || progress.isEmpty() || progress.any { it.second <= 0L }) {
            return speed to null
        }
        val remaining = progress.sumOf { (it.second - it.first).coerceAtLeast(0L) }
        return speed to DownloadSpeed.etaSeconds(remaining, speed)
    }

    /**
     * Pause-all targets: every title that is moving or will move on
     * its own — both parallel downloads (default 2), every queued
     * title behind them, and a PREPARING row whose tap pipeline would
     * otherwise enqueue and start it a moment after Pause all.
     * Nothing already paused, finished or failed is touched, so a
     * title the viewer paused one by one keeps its own USER kind and
     * Resume all can tell it apart from this set.
     */
    fun pauseAllIds(
        rows: List<Triple<String, DeviceDownloadState, String?>>,
    ): List<String> = rows.filter {
        it.second == DeviceDownloadState.QUEUED ||
            it.second == DeviceDownloadState.DOWNLOADING ||
            (it.second == DeviceDownloadState.PAUSED &&
                it.third == DeviceDownloadPauseKind.PREPARING)
    }.map { it.first }

    /** One moving title pauses by name; more than one pauses as all. */
    fun pauseActionLabel(movingCount: Int): String =
        if (movingCount > 1) "Pause all" else "Pause"

    /**
     * Resume-all targets. When a Pause-all set exists (rows stamped
     * [DeviceDownloadPauseKind.PAUSE_ALL]) exactly that set resumes —
     * a title the viewer paused one by one (USER), or one that died
     * on its own (STOPPED), is never revived by a tap that only
     * promised to undo Pause all. With no Pause-all set — every row
     * paused one by one, or rows an older build stamped USER for
     * Pause all before the kinds could be told apart — every truly
     * paused title resumes, which is what the summary's Resume /
     * Resume-all label says in that case. A PREPARING row is never
     * resumed here (its tap pipeline owns it, URL unverified), and
     * FAILED/PARTIAL rows keep their own per-title Retry.
     */
    fun resumeAllIds(
        rows: List<Triple<String, DeviceDownloadState, String?>>,
    ): List<String> {
        val paused = rows.filter {
            it.second == DeviceDownloadState.PAUSED &&
                it.third != DeviceDownloadPauseKind.PREPARING
        }
        val pauseAllSet = paused.filter {
            it.third == DeviceDownloadPauseKind.PAUSE_ALL
        }
        return (pauseAllSet.ifEmpty { paused }).map { it.first }
    }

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

    /** What the paused-summary notification must say for [rows] right now. */
    data class PausedSummary(
        val count: Int,
        val title: String,
        val titles: List<String>,
        val savedBytes: Long,
    )

    /**
     * The paused summary decided from the ledger as it stands — null
     * when nothing is truly paused, so the caller cancels the notice
     * instead of leaving a stale count behind. PREPARING rows are not
     * paused (their tap pipeline owns them), exactly as in
     * [resumeAllIds]. Pure, so remove/resume refresh is test-pinned:
     * removing or resuming one paused title drops it from the count,
     * and the last one leaving means no summary at all.
     */
    fun pausedSummary(rows: List<DeviceDownloadEntity>): PausedSummary? {
        // The summary counts exactly what its Resume tap will resume
        // ([resumeAllIds]): the Pause-all set when one exists, else
        // every truly paused title. Counting a one-by-one paused
        // title the tap will not revive would lie about both.
        val targetIds = resumeAllIds(
            rows.map { Triple(it.id, it.state, it.pauseKind) },
        ).toSet()
        // Newest first, the order the Downloads list itself shows.
        val paused = rows.filter { it.id in targetIds }
            .sortedByDescending { it.enqueuedAt }
        val title = pausedSummaryTitle(paused.size) ?: return null
        return PausedSummary(
            count = paused.size,
            title = title,
            titles = paused.map { it.title.ifBlank { "Video" } },
            savedBytes = paused.sumOf { it.bytesDownloaded.coerceAtLeast(0L) },
        )
    }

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
