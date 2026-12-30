package com.raddstream.app.data.downloads

/**
 * Progress-tick cost guards (30 Dec 2026).
 *
 * A moving download ticks about every 250 ms, and every tick used
 * to pay for the WHOLE ledger twice over: [DeviceDownloadsRepository]
 * re-decoded every row's recipe-plan and metadata JSON to paint
 * the list, and each download separately re-serialized and
 * re-wrote the whole persisted ledger about once a second — so
 * N downloads meant N whole-ledger writes a second, each one
 * carrying every other row unchanged. On a phone with a long
 * download history that is steady CPU, allocation and flash wear
 * for bytes nobody changed, competing with the transfer itself.
 *
 * Two small guards fix the shape without changing what paints or
 * what survives: the flush throttle is shared (one write covers
 * every row, because the write is a whole-ledger snapshot), and
 * the JSON decodes are cached per row until their inputs change.
 * Progress still paints on every tick; pause / complete / fail
 * still persist durably before the UI hears about them, through
 * the repository's state-change path, never through this throttle.
 */

/**
 * One ledger flush per [intervalMs] across ALL downloads, not one
 * per download. A flush writes the whole-ledger snapshot, which
 * already carries every row's latest in-memory progress, so a
 * second download's tick inside the interval has nothing new to
 * make durable that the next flush will not carry — each row's
 * persisted progress stays at most about one interval behind,
 * exactly the bound the per-download throttle gave.
 *
 * [tryAcquire] takes the caller's monotonic clock
 * (SystemClock.elapsedRealtime in the repository): a wall-clock
 * jump must neither flush in a burst nor starve the flush.
 */
internal class ProgressFlushThrottle(private val intervalMs: Long) {

    private var lastFlushAtMs: Long? = null

    /** True (and the interval restarts) when a flush is due at [nowMs]. */
    @Synchronized
    fun tryAcquire(nowMs: Long): Boolean {
        val last = lastFlushAtMs
        if (last != null && nowMs - last < intervalMs) return false
        lastFlushAtMs = nowMs
        return true
    }
}

/**
 * Per-row cache for the two JSON decodes painting a download row
 * needs: the minted band proven by the row's recipe plan, and its
 * display-metadata snapshot. Both are pure functions of stored
 * strings that a progress tick never changes, so decoding them
 * again on every tick — for every row, including finished ones —
 * was pure waste. An entry answers until any input it was decoded
 * from changes (plan, winning recipe, band, print label, metadata);
 * enqueue/mint-time changes therefore repaint correctly on the
 * next emit, while ticks reuse the decoded values.
 *
 * Null results are cached too: a row with no plan or no metadata
 * must not re-run the decode to learn that again every tick.
 * [retain] drops rows that left the ledger so the cache cannot
 * outgrow it. The cached strings are the entity's own references,
 * so the cache holds no second copy of a plan.
 */
internal class DownloadRowDecodeCache {

    private class Entry(
        val recipePlanJson: String?,
        val recipeId: String?,
        val band: String?,
        val printLabel: String,
        val metadataJson: String?,
        val actualBand: String?,
        val metadata: DownloadMetadataSnapshot?,
    ) {
        fun matches(
            recipePlanJson: String?,
            recipeId: String?,
            band: String?,
            printLabel: String,
            metadataJson: String?,
        ): Boolean =
            same(this.recipePlanJson, recipePlanJson) &&
                same(this.recipeId, recipeId) &&
                same(this.band, band) &&
                same(this.printLabel, printLabel) &&
                same(this.metadataJson, metadataJson)

        // Identity first: an unchanged row's copy() shares the very
        // same String objects, so the common tick path never pays
        // for a character-by-character compare of a whole plan.
        private fun same(a: String?, b: String?): Boolean = a === b || a == b
    }

    private val entries = HashMap<String, Entry>()

    /**
     * The row's (actualBand, metadata), decoding through [compute]
     * only when this row's inputs changed since the last decode.
     */
    @Synchronized
    fun decode(
        id: String,
        recipePlanJson: String?,
        recipeId: String?,
        band: String?,
        printLabel: String,
        metadataJson: String?,
        compute: () -> Pair<String?, DownloadMetadataSnapshot?>,
    ): Pair<String?, DownloadMetadataSnapshot?> {
        entries[id]?.let { cached ->
            if (cached.matches(recipePlanJson, recipeId, band, printLabel, metadataJson)) {
                return cached.actualBand to cached.metadata
            }
        }
        val (actualBand, metadata) = compute()
        entries[id] = Entry(
            recipePlanJson, recipeId, band, printLabel, metadataJson,
            actualBand, metadata,
        )
        return actualBand to metadata
    }

    /** Forget rows no longer in the ledger. */
    @Synchronized
    fun retain(ids: Set<String>) {
        entries.keys.retainAll(ids)
    }
}
