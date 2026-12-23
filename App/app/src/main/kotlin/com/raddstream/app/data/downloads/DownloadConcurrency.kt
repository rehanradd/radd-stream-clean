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

    /** Pause-all targets: every queued or moving title, nothing finished. */
    fun pauseAllIds(rows: List<Pair<String, DeviceDownloadState>>): List<String> =
        rows.filter {
            it.second == DeviceDownloadState.QUEUED ||
                it.second == DeviceDownloadState.DOWNLOADING
        }.map { it.first }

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
