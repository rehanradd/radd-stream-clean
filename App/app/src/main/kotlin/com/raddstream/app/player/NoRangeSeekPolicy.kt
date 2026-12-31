package com.raddstream.app.player

/**
 * No-Range reopen-at-offset policy (31 Dec 2026, filesunny/todayfiles/
 * vstream minted copies).
 *
 * A host measured `rangeSupported=false` answers a Range request with
 * 200 from byte 0; Media3's HTTP source then skip-reads (discards) the
 * whole prefix before the target byte. That skip is real download
 * work, O(byte offset): resume at 50% of a 700 MB file on a 5 MB/s
 * link buffers ~70 s. The fixed start/rung/mid-play deadlines
 * (9 s/6 s windows, ~60 s of extensions, 12 s stall) read that
 * progressing skip as a hang and hop prints, restarting the same
 * prefix download on the next copy.
 *
 * This policy scales the deadline by the bytes that must be skipped
 * and the measured throughput, bounded both ways. It never shortens
 * an existing budget: the floor is the ~60 s the extension caps
 * already allow, the ceiling is 180 s. Callers grant the extra time
 * only while transfer bytes are actually advancing — a skip that is
 * downloading is progress, not a hang; a byte-stalled skip fails over
 * on the old schedule. Pure: no clock, no player, JVM-testable.
 */
object NoRangeSeekPolicy {

    /** Never below the wait the existing extension caps already allow. */
    const val MIN_DEADLINE_MS: Long = 60_000L

    /** Hard ceiling: past this the copy is given up on, skip or not. */
    const val MAX_DEADLINE_MS: Long = 180_000L

    /** Throughput floor: an unmeasured/slow link is assumed this slow. */
    const val FLOOR_BYTES_PER_SEC: Long = 256L * 1024L

    /**
     * Throughput cap for the estimate: a fast meter reading from a
     * previous span must not shrink the deadline below what a slower
     * skip phase needs.
     */
    const val CAP_BYTES_PER_SEC: Long = 4L * 1024L * 1024L

    /** Meaningful byte advance that proves a skip is still flowing. */
    const val MIN_ADVANCE_BYTES: Long = 64L * 1024L

    /** No meaningful advance for this long = byte-stall, hop as before. */
    const val BYTE_STALL_MS: Long = 6_000L

    /**
     * Estimated prefix bytes a reopen at [targetMs] must skip:
     * `sizeBytes * targetMs / durationMs`. Null when size or duration
     * is unknown — unknown stays unknown, never guessed.
     */
    fun skipBytes(sizeBytes: Long, targetMs: Long, durationMs: Long): Long? {
        if (sizeBytes <= 0L || targetMs <= 0L || durationMs <= 0L) return null
        val fraction = targetMs.coerceAtMost(durationMs).toDouble() / durationMs.toDouble()
        return (sizeBytes.toDouble() * fraction).toLong().coerceAtLeast(0L)
    }

    /**
     * Deadline for a reopen-at-offset skip, scaled by skip bytes over
     * measured throughput (bytes/sec; 0 = unmeasured), with 1.5x
     * headroom plus a fixed 5 s for connect/header/extractor work.
     * Unknown size/duration returns [MAX_DEADLINE_MS]: the extra time
     * is only ever spent while bytes advance (callers gate on that),
     * so the ceiling alone cannot hold a dead load open.
     */
    fun skipDeadlineMs(
        sizeBytes: Long,
        targetMs: Long,
        durationMs: Long,
        measuredBytesPerSec: Long,
    ): Long {
        val bytes = skipBytes(sizeBytes, targetMs, durationMs)
            ?: return MAX_DEADLINE_MS
        val effectiveBps = measuredBytesPerSec
            .coerceIn(FLOOR_BYTES_PER_SEC, CAP_BYTES_PER_SEC)
        val estMs = bytes.toDouble() / effectiveBps.toDouble() * 1_000.0
        val scaledMs = (estMs * 1.5).toLong() + 5_000L
        return scaledMs.coerceIn(MIN_DEADLINE_MS, MAX_DEADLINE_MS)
    }

    /**
     * True while a skip may keep its extra time: inside the scaled
     * deadline AND bytes advanced meaningfully within [BYTE_STALL_MS].
     * [elapsedMs] is time since the reopen load started;
     * [msSinceByteAdvance] is time since the last [MIN_ADVANCE_BYTES]
     * of transfer. Either clock expiring ends the protection.
     */
    fun skipStillProgressing(
        deadlineMs: Long,
        elapsedMs: Long,
        msSinceByteAdvance: Long,
    ): Boolean =
        deadlineMs > 0L && elapsedMs in 0 until deadlineMs &&
            msSinceByteAdvance in 0 until BYTE_STALL_MS

    /**
     * Honest no-seek route for a proven-unseekable sole copy: the
     * extractor itself reports unseekable after a rendered frame
     * (tail-cued MKV under FLAG_DISABLE_SEEK_FOR_CUES — a reload at
     * the target lands at 0 by construction, Gate A), the copy is a
     * direct progressive print measured Range=false (so no seek
     * proxy can save it either), and there is no next print to hop
     * to. Reloading/hopping then only loops restart-from-0; the
     * honest route is to not reload, keep the banked target, paint
     * the real position and say the copy cannot seek.
     *
     * Deliberately narrow: a seekable-SeekMap copy (MP4, cues-head
     * MKV) measured Range=false still reopens at offset under the
     * scaled deadline above — that skip can land, and this route
     * must never take it away. Unknown seekability, a manifest, a
     * proxy copy, or a next print all keep today's behaviour.
     */
    fun honestNoSeekRoute(
        rangeSupported: Boolean?,
        extractorSeekable: Boolean,
        firstFrameRendered: Boolean,
        directProgressive: Boolean,
        hasNextPrint: Boolean,
    ): Boolean =
        rangeSupported == false && !extractorSeekable &&
            firstFrameRendered && directProgressive && !hasNextPrint
}
