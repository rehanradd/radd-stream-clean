package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.brand.Brand
import com.raddstream.app.http.CookieSessionStore
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.http.applyPerItemHeaders
import com.raddstream.app.http.harvestFrom
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Segmented parallel file downloads (R3 — the aria2 / ADM model).
 *
 * One connection per segment, each a `Range` fetch into its own slice of a
 * single pre-allocated temp file; a segment journal (the aria2 control-file
 * lesson) persists which segments are done, so a resume — after a pause, a
 * killed process, or a dropped connection — re-fetches only the missing
 * segments instead of restarting a gigabyte file from zero.
 *
 * The module is split so the testable half is pure:
 *  - [planSegments] / [SegmentJournal] / [segmentCountFor] — pure, unit-tested.
 *  - [SegmentedDownloader] — orchestration over an injected [SegmentFetcher],
 *    so tests drive it with a fake fetcher and no socket.
 *  - [OkHttpSegmentFetcher] — the only real-network piece.
 *
 * Rules that never bend (R3/R7):
 *  - A partial file is NEVER marked READY: an unfinished download ends
 *    [SegmentedOutcome.Partial], never Complete, and the service turns that
 *    into the visible PARTIAL state with "retry missing segments".
 *  - Parallelism is capped ([DEFAULT_SEGMENTS] = 4, hard cap [MAX_SEGMENTS] = 8)
 *    and gated behind unmetered Wi-Fi ([segmentCountFor]); a 403 on any segment
 *    falls back to the single connection ([SegmentedOutcome.FallbackToSingle]),
 *    never hammers the host.
 *  - One download, one host: the service still runs one file at a time, so the
 *    per-host connection count is exactly the segment count.
 */

/** Never split a file smaller than this — the probe + journal cost more than it saves. */
const val MIN_SEGMENTED_BYTES = 1L * 1024 * 1024

/** Start at 4 parallel segments; never exceed 8, whatever the caller asks. */
const val DEFAULT_SEGMENTS = 4
const val MAX_SEGMENTS = 8

/** Never create a segment smaller than this, even when the caller asks for more. */
const val MIN_SEGMENT_BYTES = 256L * 1024

/** Retries per segment before it is declared missing (hlsfetch retries 5; 3 is enough here). */
const val MAX_SEGMENT_RETRIES = 3

/** One contiguous slice of `[0, totalBytes)`. `endExclusive` is one past the last byte. */
data class SegmentRange(val index: Int, val start: Long, val endExclusive: Long) {
    val length: Long get() = endExclusive - start
}

/**
 * Pure split of `[0, totalBytes)` into at most [wantedSegments] contiguous
 * ranges. The remainder bytes spread one each over the first segments, so no
 * segment is ever more than one byte longer than another; a file too small to
 * split at [MIN_SEGMENT_BYTES] per segment comes back as one range.
 */
fun planSegments(totalBytes: Long, wantedSegments: Int): List<SegmentRange> {
    require(totalBytes > 0) { "totalBytes must be positive" }
    val maxBySize = (totalBytes / MIN_SEGMENT_BYTES).toInt().coerceAtLeast(1)
    val count = wantedSegments.coerceIn(1, MAX_SEGMENTS).coerceAtMost(maxBySize)
    if (count == 1) return listOf(SegmentRange(0, 0, totalBytes))
    val base = totalBytes / count
    val remainder = (totalBytes % count).toInt()
    var start = 0L
    return (0 until count).map { i ->
        val length = base + if (i < remainder) 1 else 0
        SegmentRange(i, start, start + length).also { start += length }
    }
}

/**
 * How many segments this download may use on this network — the Wi-Fi-only
 * gate for aggressive parallelism (ADM does the same). Metered Wi-Fi counts
 * as mobile: a hotspot is not free bandwidth. Anything but unmetered Wi-Fi,
 * or a file under [MIN_SEGMENTED_BYTES], is a single connection.
 */
const val CHUNK_BYTES = 4L * 1024 * 1024
/** 3906 1DM-style: many small chunks, workers pull next chunk
 * (work-steal) — a slow connection never holds a huge tail hostage.
 * Journal = chunk bitmap resume. */
fun planChunks(totalBytes: Long, chunkBytes: Long = CHUNK_BYTES): List<SegmentRange> {
    require(totalBytes > 0)
    val out = ArrayList<SegmentRange>(); var start = 0L; var i = 0
    while (start < totalBytes) {
        val end = minOf(totalBytes, start + chunkBytes.coerceAtLeast(MIN_SEGMENT_BYTES))
        out += SegmentRange(i++, start, end); start = end
    }
    return out
}
/** Adaptive workers: start 4, ramp to 8 when fast. A SLOW aggregate
 * rate is usually a per-connection throttle (Nine at 31 KB/s): more
 * parallel connections is the cure, and shrinking to 2 workers made
 * it slower still. Only a real 429 halves — that is the host saying
 * stop, and it is honoured at once. Pure. */
fun adaptiveWorkers(
    current: Int,
    bytesPerSecond: Long,
    rateLimited: Boolean = false,
    maxWorkers: Int = MAX_SEGMENTS,
): Int {
    val cap = maxWorkers.coerceIn(1, MAX_SEGMENTS)
    return when {
        rateLimited -> (current / 2).coerceAtLeast(1)
        bytesPerSecond >= 2_000_000 -> (current + 2).coerceAtMost(cap)
        bytesPerSecond in 1 until 200_000 -> (current + 1).coerceAtMost(cap)
        else -> current.coerceIn(1, cap)
    }
}
fun segmentCountFor(networkClass: NetworkClass, isMetered: Boolean, totalBytes: Long): Int {
    if (totalBytes < MIN_SEGMENTED_BYTES) return 1
    // Metered/mobile is no longer a 1-connection sentence: the viewer
    // asked for these bytes either way, and one connection on a
    // throttled host was the 2 KB/s flaw. Start at 4 workers on any
    // network; adaptiveWorkers ramps/back-off from live rate, and a
    // 429 halves at once. networkClass/isMetered stay in the
    // signature for callers/logging, they no longer gate parallelism.
    @Suppress("UNUSED_EXPRESSION") networkClass
    @Suppress("UNUSED_EXPRESSION") isMetered
    return DEFAULT_SEGMENTS
}

/** Pure segmented-after-probe verdict for a fresh (zero-byte) drive. */
enum class SegmentedProbeDecision { SEGMENTED, SINGLE, TOTAL_MISMATCH }
fun segmentedProbeDecision(
    rangeSupported: Boolean,
    probeTotal: Long,
    entryTotal: Long,
    entryTotalFrozen: Boolean,
    bytesDownloaded: Long,
): SegmentedProbeDecision = when {
    bytesDownloaded > 0L -> SegmentedProbeDecision.SINGLE
    !rangeSupported || probeTotal < MIN_SEGMENTED_BYTES -> SegmentedProbeDecision.SINGLE
    // 3956: at zero bytes a descriptor total that disagrees with the
    // transport total is a wrong server label, not a different file
    // on disk — there are no bytes to protect. The old TOTAL_MISMATCH
    // failure burned an attempt, and the retry re-resolved and
    // adopted the same transport total anyway (painted total jump
    // 1.9 GB → 8.1 GB). Adopt the proven total before bytes move.
    // Identity still rides handle + band substitution checks.
    else -> SegmentedProbeDecision.SEGMENTED
}

// HTTP validator identity for the bytes a journal or ledger row
// already holds. ETag wins when strong; Last-Modified is the
// fallback. A weak ETag is never sent as If-Range (the protocol
// requires a strong validator or a date there), but a weak ETag
// change still proves the representation changed.
data class HttpValidator(
    val etag: String? = null,
    val lastModified: String? = null,
) {
    fun ifRangeValue(): String? =
        etag?.takeIf { !it.startsWith("W/") && !it.startsWith("w/") } ?: lastModified

    fun isEmpty(): Boolean = etag == null && lastModified == null
}

private fun cleanValidatorPart(raw: String?): String? {
    val clean = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 } ?: return null
    if (clean.any { it.code < 0x20 || it.code == 0x7f }) return null
    return clean
}

internal fun httpValidatorFromHeaders(etag: String?, lastModified: String?): HttpValidator? {
    val validator = HttpValidator(cleanValidatorPart(etag), cleanValidatorPart(lastModified))
    return validator.takeUnless { it.isEmpty() }
}

// True only on a proven change: both sides name the same kind of
// validator and the values differ. A validator appearing or
// vanishing proves nothing on its own.
internal fun httpValidatorsConflict(stored: HttpValidator?, fresh: HttpValidator?): Boolean {
    if (stored == null || fresh == null) return false
    if (stored.etag != null && fresh.etag != null && stored.etag != fresh.etag) return true
    if (stored.etag == null && fresh.etag == null &&
        stored.lastModified != null && fresh.lastModified != null &&
        stored.lastModified != fresh.lastModified
    ) return true
    return false
}

// Merge a fresh validator into the stored one without laundering
// bytes: adoption over existing bytes is refused when the stored
// side was empty, because the fresh value may name a newer file
// than the bytes on disk. Complementing a known validator (same
// ETag, new date, or the reverse) is safe at any byte count.
internal fun mergedHttpValidator(
    stored: HttpValidator?,
    fresh: HttpValidator?,
    bytesOnDisk: Long,
): HttpValidator? {
    if (fresh == null || fresh.isEmpty()) return stored
    if (stored == null || stored.isEmpty()) {
        return if (bytesOnDisk <= 0L) fresh else null
    }
    if (httpValidatorsConflict(stored, fresh)) return stored
    return HttpValidator(stored.etag ?: fresh.etag, stored.lastModified ?: fresh.lastModified)
}

private fun encodeValidatorPart(raw: String?): String {
    if (raw == null) return ""
    val out = StringBuilder()
    for (byte in raw.toByteArray(Charsets.UTF_8)) {
        val value = byte.toInt() and 0xff
        val ch = value.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '_' || ch == '~') {
            out.append(ch)
        } else {
            out.append('%')
            out.append("0123456789ABCDEF"[value shr 4])
            out.append("0123456789ABCDEF"[value and 0x0f])
        }
    }
    return out.toString()
}

private fun decodeValidatorPart(raw: String): String? {
    if (raw.isEmpty()) return null
    val bytes = ArrayList<Byte>()
    var i = 0
    while (i < raw.length) {
        if (raw[i] == '%') {
            if (i + 2 >= raw.length) return null
            val value = raw.substring(i + 1, i + 3).toIntOrNull(16) ?: return null
            bytes.add(value.toByte())
            i += 3
        } else {
            bytes.add(raw[i].code.toByte())
            i += 1
        }
    }
    val decoded = String(bytes.toByteArray(), Charsets.UTF_8)
    return cleanValidatorPart(decoded)
}

/** One segment's durable state: its range and how many of its bytes are already on disk. */
data class SegmentState(val range: SegmentRange, val downloadedBytes: Long, val done: Boolean)

/**
 * The segment journal — the aria2 control file. Encoded as one flat string
 * (`total|index:start-end:done,...`) so it stores in the same SharedPreferences
 * row as the download entry with no new database and no JSON dependency.
 * A corrupt journal decodes to null and the download re-plans from scratch;
 * it never trusts bytes it cannot prove.
 */
data class SegmentJournal(
    val totalBytes: Long,
    val segments: List<SegmentState>,
    /** Phase C journal identity: exact copy that owns these ranges. */
    val copyId: Long? = null,
    // Validator identity of the representation these ranges came
    // from. Null on legacy journals and on hosts that send none.
    val validator: HttpValidator? = null,
) {
    /**
     * Same-copy lock: bytes on disk may only resume under the copy
     * that wrote them. Both ids known must be equal; exactly one
     * unknown with bytes present can never prove sameness, so it
     * never matches (the old null-either-side rule spliced an
     * unknown partial onto a known copy of the same size). Zero
     * bytes may adopt an identity — nothing exists to splice.
     * Both unknown is the legacy no-identity lineage of this one
     * entry, still gated by the exact total.
     */
    fun matchesCopy(copyId: Long?, total: Long): Boolean =
        totalBytes == total &&
            (this.copyId == copyId ||
                (bytesDownloaded() == 0L && (this.copyId == null || copyId == null)))

    /**
     * Stamp identity only onto a fresh, zero-byte journal. Never
     * overwrite a known copy and never adopt one over existing
     * bytes — that would launder unknown bytes as proven same-copy.
     */
    fun withCopy(copyId: Long?): SegmentJournal =
        if (this.copyId == null && copyId != null && bytesDownloaded() == 0L) {
            copy(copyId = copyId)
        } else {
            this
        }


    // Stamp or complement the validator under the same no-launder
    // rule as mergedHttpValidator; a conflict keeps the stored
    // value so the engine can prove the change and restart.
    fun withValidator(fresh: HttpValidator?): SegmentJournal {
        val merged = mergedHttpValidator(validator, fresh, bytesDownloaded())
        return if (merged == validator) this else copy(validator = merged)
    }

    fun bytesDownloaded(): Long = segments.sumOf { it.downloadedBytes }

    fun isComplete(): Boolean = segments.isNotEmpty() && segments.all { it.done }

    fun missingIndices(): List<Int> = segments.filter { !it.done }.map { it.range.index }

    /**
     * The bytes provably on disk from the start of the file: the leading run
     * of complete segments plus the partial head of the first incomplete one.
     * The segment fetcher writes each segment sequentially from its start,
     * so the journal's per-segment counts are a lower bound on the temp
     * file's real prefix (the journal lags the file by up to one persist
     * interval) — never an over-claim, so seeding a single connection from
     * it can only re-fetch a few hundred ms of bytes, never duplicate or
     * gap. A range that does not start where the prefix ends is a corrupt
     * journal, and the prefix stops there instead of trusting it.
     */
    fun contiguousPrefixBytes(): Long {
        var prefix = 0L
        for (segment in segments.sortedBy { it.range.index }) {
            if (segment.range.start != prefix) break
            if (segment.done) {
                prefix = segment.range.endExclusive
                continue
            }
            prefix += segment.downloadedBytes.coerceIn(0L, segment.range.length)
            break
        }
        return prefix
    }

    fun encode(): String = buildString {
        // v3 adds the validator; v2 stays the spelling when there
        // is none, so older builds still read those journals. A
        // v3 journal an older build cannot decode restarts safely
        // instead of splicing unproven bytes.
        if (validator != null && !validator.isEmpty()) {
            append("v3:")
            append(copyId ?: 0L)
            append(':')
            append(totalBytes)
            append(':')
            append(encodeValidatorPart(validator.etag))
            append(':')
            append(encodeValidatorPart(validator.lastModified))
        } else {
            append("v2:")
            append(copyId ?: 0L)
            append(':')
            append(totalBytes)
        }
        append('|')
        segments.joinTo(this, ",") { s ->
            "${s.range.index}:${s.range.start}-${s.range.endExclusive}:${s.downloadedBytes}"
        }
    }

    companion object {
        fun fresh(
            totalBytes: Long,
            ranges: List<SegmentRange>,
            copyId: Long? = null,
            validator: HttpValidator? = null,
        ): SegmentJournal =
            SegmentJournal(
                totalBytes, ranges.map { SegmentState(it, 0L, false) }, copyId, validator,
            )

        fun decode(raw: String?): SegmentJournal? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val bar = raw.indexOf('|')
                if (bar < 0) return null
                val head = raw.substring(0, bar)
                val copyId: Long?
                val total: Long
                var validator: HttpValidator? = null
                if (head.startsWith("v3:")) {
                    val parts = head.removePrefix("v3:").split(":")
                    if (parts.size != 4) return null
                    copyId = parts[0].toLongOrNull()?.takeIf { it > 0 }
                    total = parts[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
                    val etag = if (parts[2].isEmpty()) null else decodeValidatorPart(parts[2])
                    val modified = if (parts[3].isEmpty()) null else decodeValidatorPart(parts[3])
                    if ((parts[2].isNotEmpty() && etag == null) ||
                        (parts[3].isNotEmpty() && modified == null)
                    ) return null
                    validator = HttpValidator(etag, modified).takeUnless { it.isEmpty() }
                        ?: return null
                } else if (head.startsWith("v2:")) {
                    val parts = head.removePrefix("v2:").split(":")
                    if (parts.size != 2) return null
                    copyId = parts[0].toLongOrNull()?.takeIf { it > 0 }
                    total = parts[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
                } else {
                    copyId = null
                    total = head.toLongOrNull()?.takeIf { it > 0 } ?: return null
                }
                val segments = raw.substring(bar + 1).split(",").map { part ->
                    val colon = part.split(":")
                    if (colon.size != 3) return null
                    val index = colon[0].toIntOrNull() ?: return null
                    val bounds = colon[1].split("-")
                    if (bounds.size != 2) return null
                    val start = bounds[0].toLongOrNull() ?: return null
                    val end = bounds[1].toLongOrNull() ?: return null
                    val done = colon[2].toLongOrNull() ?: return null
                    if (start < 0 || end <= start || end > total || done < 0 || done > end - start) return null
                    SegmentState(SegmentRange(index, start, end), done, done == end - start)
                }
                if (segments.isEmpty()) return null
                // Ranges must tile [0, total) exactly, in order, with no gaps or overlaps.
                var expect = 0L
                segments.sortedBy { it.range.index }.forEach { s ->
                    if (s.range.start != expect) return null
                    expect = s.range.endExclusive
                }
                if (expect != total) return null
                SegmentJournal(total, segments.sortedBy { it.range.index }, copyId, validator)
            }.getOrNull()
        }
    }
}

/** fsync one file's bytes+size to storage; throws on failure. */
internal fun syncFileDurable(file: File) {
    if (file.exists()) RandomAccessFile(file, "rw").use { it.fd.sync() }
}

/** Phase C resume decision: never append a different copy. */
internal fun resumeMustRestartForCopy(
    storedCopyId: Long?,
    winnerCopyId: Long?,
    bytesOnDisk: Long,
    storedExactTotal: Long? = null,
    winnerExactTotal: Long? = null,
    storedRecipeId: String? = null,
    winnerRecipeId: String? = null,
): Boolean {
    if (bytesOnDisk <= 0L) return false
    // Identity appearing or vanishing over existing bytes cannot
    // prove the winner is the copy that wrote them — restart once
    // rather than splice. Both unknown keeps the exact-total guard
    // below (legacy rows must not restart-loop every resume).
    if ((storedCopyId == null) != (winnerCopyId == null)) return true
    if (storedCopyId != null && winnerCopyId != null && storedCopyId != winnerCopyId) return true
    // Lane 6: copyId is not always minted. When both drives name a
    // recipe and the names differ, the winner is a different copy
    // even at the same exact size — appending its tail splices two
    // files the length/head gates can still pass. A recipe name
    // appearing/vanishing alone does not restart: the copyId rule
    // above is the strong identity, and some mints name no recipe.
    val storedRecipe = storedRecipeId?.takeIf { it.isNotBlank() }
    val winnerRecipe = winnerRecipeId?.takeIf { it.isNotBlank() }
    if (storedRecipe != null && winnerRecipe != null && storedRecipe != winnerRecipe) return true
    if (storedExactTotal != null && winnerExactTotal != null &&
        storedExactTotal > 0L && winnerExactTotal > 0L &&
        storedExactTotal != winnerExactTotal
    ) return true
    return false
}

/** Why one segment fetch failed — the engine's retry/fallback decision rides on this, not on text. */
enum class SegmentFailureKind {
    /** Transient I/O or 5xx — retry with backoff. */
    IO,
    /** The host refuses parallel Range (or Range at all) — fall back to one connection. */
    HTTP_403,
    /** The URL rotted — nothing to resume against. */
    HTTP_404,
    /** Gone for good. */
    HTTP_410,
    /** Slow down, honouring Retry-After. */
    HTTP_429,
    /** Any other non-2xx — retry with backoff. */
    HTTP_OTHER,
    /**
     * 3 Dec 2026 (inventory 1-18): the server answered 206 but its
     * Content-Range is not the range that was requested — the bytes it
     * sent are not the bytes this segment holds, so they must never be
     * stitched in. Retried, then the segment is Missing (→ Partial).
     */
    RANGE_MISMATCH,
    /** The server answered 200 to a Range request — it ignored the range. */
    NO_RANGE,
    // The validator changed under saved bytes: an If-Range request
    // came back as a full 200, or a 206 named a different ETag or
    // date. Saved ranges belong to the old representation and can
    // never be spliced with the new one.
    VALIDATOR_CHANGED,
}

/** A segment fetch failure, carrying the retry signal (Retry-After seconds, when the host gave one). */
class SegmentFetchException(
    val kind: SegmentFailureKind,
    val retryAfterMs: Long? = null,
    message: String? = null,
) : IOException(message ?: kind.name)

/**
 * What the 1-byte probe learned: whether Range works, the total,
 * and the content type. [totalBytes] 0 with [rangeSupported] true
 * is the legal `bytes 0-0/STAR` answer — Range works, total unknown.
 */
data class RangeProbe(
    val rangeSupported: Boolean,
    val totalBytes: Long,
    val contentType: String,
    val validator: HttpValidator? = null,
    // True when the probe sent If-Range and the answer was a full
    // 200: the stored validator no longer matches the file.
    val ifRangeRejected: Boolean = false,
)

/** The network half of a segmented download — the seam tests fake. */
interface SegmentFetcher {
    /** One-byte `Range: bytes=0-0` probe: total size, content type, and whether Range is honoured. */
    suspend fun probe(url: String): RangeProbe

    /**
     * Fetch [range] starting [alreadyDone] bytes into it, calling [write] for
     * every chunk. Returns the bytes written. Throws [SegmentFetchException]
     * for anything that is not a complete 206 segment body.
     */
    suspend fun fetch(
        url: String,
        range: SegmentRange,
        alreadyDone: Long,
        write: (ByteArray, Int, Int) -> Unit,
    ): Long

    /**
     * Lane 6: fetch with the journal's proven total, so the real
     * fetcher can refuse a 206 whose Content-Range names a
     * different-sized file (swapped between probe and segment, or a
     * redirect to another copy). Default keeps test fakes on the
     * plain fetch; [OkHttpSegmentFetcher] overrides and enforces.
     */
    suspend fun fetch(
        url: String,
        range: SegmentRange,
        alreadyDone: Long,
        expectedTotalBytes: Long,
        write: (ByteArray, Int, Int) -> Unit,
    ): Long = fetch(url, range, alreadyDone, write)

    // Validator-aware probe: the real fetcher sends If-Range when
    // a stored validator exists. Default keeps test fakes plain.
    suspend fun probe(url: String, validator: HttpValidator?): RangeProbe = probe(url)

    // Validator-aware fetch: If-Range on the request, and a 206
    // naming a different validator is refused before any write.
    suspend fun fetch(
        url: String,
        range: SegmentRange,
        alreadyDone: Long,
        expectedTotalBytes: Long,
        validator: HttpValidator?,
        write: (ByteArray, Int, Int) -> Unit,
    ): Long = fetch(url, range, alreadyDone, expectedTotalBytes, write)
}

/**
 * What a [SegmentedOutcome.Failed] may do with the bytes already on
 * disk. Deleting downloaded bytes is irreversible, so the default is
 * to keep them: the service keeps the temp file, persists the
 * journal durably, and paints the row PARTIAL (with the failure's
 * reason/kind) so a retry resumes the missing segments once the
 * cause — a dead link re-resolved, space freed after ENOSPC, a
 * rate limit lifted — is gone. The resume gates still re-prove the
 * copy before any kept byte is trusted, so keeping is never a
 * splice. The one exception is a proven different copy: the
 * journal's bytes provably belong to another file, can never
 * resume, and only then may the service clear temp + journal and
 * paint FAILED. Pure classification, pinned by unit tests.
 */
enum class SegmentedFailureDisposition {
    /** Keep temp + journal; the row ends PARTIAL, never deleted. */
    KEEP_AS_PARTIAL,

    /** Proven different copy — the saved parts can never resume. */
    DISCARD_DIFFERENT_COPY,
}

/** The failure-keep verdict: only a proven different copy discards bytes. */
internal fun segmentedFailureDisposition(
    provenDifferentCopy: Boolean,
): SegmentedFailureDisposition =
    if (provenDifferentCopy) {
        SegmentedFailureDisposition.DISCARD_DIFFERENT_COPY
    } else {
        SegmentedFailureDisposition.KEEP_AS_PARTIAL
    }

/** Terminal outcome of a segmented download. Every outcome carries the journal that proves it. */
sealed interface SegmentedOutcome {
    /** Every segment done; [contentType] is the probe's, for the completion gate. */
    data class Complete(val journal: SegmentJournal, val contentType: String) : SegmentedOutcome

    /** Some segments exhausted their retries — bytes kept, journal kept, retry only the missing. */
    data class Partial(val journal: SegmentJournal, val missingSegments: List<Int>) : SegmentedOutcome

    /**
     * A hard failure (dead source, ENOSPC, probe I/O). [disposition]
     * — not the failure itself — decides whether the saved bytes
     * survive it; see [SegmentedFailureDisposition]. It defaults to
     * keeping them, so a new failure site can never silently start
     * deleting downloads.
     */
    data class Failed(
        val journal: SegmentJournal,
        val reason: String,
        /**
         * Phase 4 (Downloads #5): the stable failure kind behind [reason]
         * — the same vocabulary as [DeviceDownloadErrorKind]. The reason
         * stays the stored diagnostic; the row paints the mapped sentence.
         */
        val kind: String = DeviceDownloadErrorKind.TRANSFER_FAILED,
        val disposition: SegmentedFailureDisposition =
            SegmentedFailureDisposition.KEEP_AS_PARTIAL,
    ) : SegmentedOutcome {
        /** True when temp + journal must be kept and the row painted PARTIAL. */
        val keepsBytes: Boolean
            get() = disposition == SegmentedFailureDisposition.KEEP_AS_PARTIAL
    }

    /** The host will not do Range (200 to a Range request, or 403) — run the single connection. */
    data object FallbackToSingle : SegmentedOutcome
}

internal sealed interface SegmentResult {
    data class Done(val index: Int, val downloadedBytes: Long) : SegmentResult
    data class Missing(val index: Int, val downloadedBytes: Long) : SegmentResult
    data object HostRefusedParallel : SegmentResult
    data object SourceDead : SegmentResult
    data object NoRange : SegmentResult
    data object ValidatorChanged : SegmentResult
    /** DL-1 (7 Dec 2026): a segment write hit a full disk — a failed save, never a miss. */
    data object NoSpace : SegmentResult
}

/**
 * Downloads [journal]'s segments into [tempFile] in parallel, resuming each
 * segment from its journaled offset. The temp file is pre-allocated to the
 * total size first, so out-of-order writes land at the right offset; every
 * segment opens its OWN [RandomAccessFile] handle (independent file pointers),
 * so concurrent writes to disjoint ranges never interleave.
 *
 * [onProgress] fires with (total bytes done, current journal) after every
 * chunk — the caller throttles persistence; the journal it receives is always
 * the latest proven state, so a kill loses at most the caller's throttle window.
 */
class SegmentedDownloader(
    private val fetcher: SegmentFetcher,
    private val maxRetriesPerSegment: Int = MAX_SEGMENT_RETRIES,
    /** Lane3: per-title parts budget when titles download in parallel. */
    private val maxWorkers: Int = MAX_SEGMENTS,
    private val backoffMs: (attempt: Int, retryAfterMs: Long?) -> Long = ::defaultBackoffMs,
) {

    suspend fun download(
        url: String,
        tempFile: File,
        journal: SegmentJournal,
        workers: Int = DEFAULT_SEGMENTS,
        // Lane B speed: a probe of this same URL the caller took
        // moments ago (fresh start). Skipping the identical second
        // 1-byte probe removes one serial redirect-chain round trip
        // before the first byte; every verdict below (validator,
        // total, range support) still runs on it, and segment
        // fetches still verify Content-Range + validator per chunk.
        // Null (resume, re-mint) probes here as before.
        preProbed: RangeProbe? = null,
        onProgress: (Long, SegmentJournal) -> Unit,
    ): SegmentedOutcome {
        // 7 Dec 2026 (flaky failed-load retry): the probe is the
        // download's first request, and it used to get no retry — one
        // dropped connection failed the whole download at 0 bytes (the
        // build-2829 device proof: second tap, row Queued at 0% then
        // FAILED). A transient probe failure retries with the same budget
        // and backoff as a segment fetch; a dead source (404/410) and a
        // refused host (403) still end at once, exactly as before.
        // Sentinel only: overwritten by the probe loop below before
        // any read when no pre-probe was handed in.
        var probe: RangeProbe = preProbed ?: RangeProbe(false, 0L, "")
        var probeAttempt = 0
        if (preProbed == null) while (true) {
            try {
                probe = fetcher.probe(url, journal.validator)
                break
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: SegmentFetchException) {
                when (e.kind) {
                    SegmentFailureKind.VALIDATOR_CHANGED -> return SegmentedOutcome.Failed(
                        journal,
                        "This copy changed; the saved parts no longer match it. Tap Retry.",
                        "link_expired",
                        disposition = segmentedFailureDisposition(provenDifferentCopy = true),
                    )
                    SegmentFailureKind.HTTP_403 -> return SegmentedOutcome.FallbackToSingle
                    // Phase 4 (Downloads #5): the raw code never survives into
                    // the reason — the clean form is the precedent (the
                    // SourceDead branch below already says it this way).
                    SegmentFailureKind.HTTP_404, SegmentFailureKind.HTTP_410 ->
                        return SegmentedOutcome.Failed(
                            journal, "This copy is no longer available.", "link_expired",
                            disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                        )
                    SegmentFailureKind.HTTP_429 -> {
                        if (++probeAttempt > maxRetriesPerSegment) {
                            return SegmentedOutcome.Failed(
                                journal, e.message ?: "The download could not start.", "rate_limited",
                                disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                            )
                        }
                        kotlinx.coroutines.delay(backoffMs(probeAttempt, e.retryAfterMs))
                    }
                    else -> {
                        if (++probeAttempt > maxRetriesPerSegment) {
                            return SegmentedOutcome.Failed(
                                journal, e.message ?: "The download could not start.",
                                disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                            )
                        }
                        kotlinx.coroutines.delay(backoffMs(probeAttempt, null))
                    }
                }
            } catch (io: IOException) {
                if (++probeAttempt > maxRetriesPerSegment) {
                    return SegmentedOutcome.Failed(
                        journal, io.message ?: "The download could not start.",
                        disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                    )
                }
                kotlinx.coroutines.delay(backoffMs(probeAttempt, null))
            }
        }
        // Validator identity verdict, before any fallback: saved
        // ranges may only continue under the representation that
        // wrote them. An If-Range rejection or a conflicting fresh
        // validator over existing bytes is a proven different
        // copy, so the saved parts are discarded and Retry
        // restarts clean instead of splicing two versions.
        if (journal.bytesDownloaded() > 0L &&
            (probe.ifRangeRejected ||
                httpValidatorsConflict(journal.validator, probe.validator))
        ) {
            return SegmentedOutcome.Failed(
                journal,
                "This copy changed; the saved parts no longer match it. Tap Retry.",
                "link_expired",
                disposition = segmentedFailureDisposition(provenDifferentCopy = true),
            )
        }
        // Adopt or complement the validator under the no-launder
        // rule; every snapshot and outcome below carries it.
        val effectiveJournal = journal.withValidator(probe.validator)
        if (!probe.rangeSupported) return SegmentedOutcome.FallbackToSingle
        if (probe.totalBytes <= 0) {
            // No size to split against — the single connection owns
            // unknown-size downloads (and refuses them at its own gate).
            return SegmentedOutcome.FallbackToSingle
        }
        if (probe.totalBytes != journal.totalBytes) {
            // The server's file is not the one the journal describes — never
            // stitch bytes from two different files together. A retry must
            // re-resolve and restart from zero, like a dead link. This is
            // the one proven different-copy verdict, so it is also the
            // one Failed allowed to discard the saved parts.
            return SegmentedOutcome.Failed(
                effectiveJournal,
                "This copy changed; the saved parts no longer match it. Tap Retry.",
                "link_expired",
                disposition = segmentedFailureDisposition(provenDifferentCopy = true),
            )
        }

        // DL-1 (7 Dec 2026): pre-allocation can itself hit a full disk —
        // a setLength ENOSPC is a failed save, never a missing segment and
        // never a row left DOWNLOADING. Any other I/O error here keeps the
        // old behaviour (it propagates to the service).
        // Kill/power-loss guard: journal-claimed bytes are only
        // proven while the pre-allocated temp still exists at the
        // exact total. A missing/short temp would be zero-filled by
        // setLength below and the claimed ranges spliced as zeros —
        // discard the claim and fetch every range again instead.
        val resumeJournal = if (effectiveJournal.bytesDownloaded() > 0L &&
            (!tempFile.exists() || tempFile.length() != effectiveJournal.totalBytes)
        ) {
            // Bytes are being re-fetched from zero, so the probe
            // validator may be adopted even though the discarded
            // claim named bytes: nothing old survives to splice.
            SegmentJournal.fresh(
                effectiveJournal.totalBytes,
                effectiveJournal.segments.map { it.range },
                effectiveJournal.copyId,
                probe.validator ?: effectiveJournal.validator,
            )
        } else {
            effectiveJournal
        }
        try {
            RandomAccessFile(tempFile, "rw").use { it.setLength(journal.totalBytes) }
        } catch (io: IOException) {
            if (DownloadService.isNoSpaceLeftOnDevice(io)) {
                // ENOSPC keeps: freeing space and retrying resumes
                // from the kept journal instead of re-downloading.
                // resumeJournal, not journal: a claim whose temp was
                // missing/short was already discarded above and must
                // not be re-claimed over bytes that are not there.
                return SegmentedOutcome.Failed(
                    resumeJournal,
                    "No space left on this phone.",
                    DeviceDownloadErrorKind.SAVE_FAILED,
                    disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                )
            }
            throw io
        }
        val totalDone = AtomicLong(resumeJournal.bytesDownloaded())
        val states = resumeJournal.segments.associateBy { it.range.index }.toMutableMap()
        val lock = Any()
        fun updateState(index: Int, done: Long, finished: Boolean) {
            synchronized(lock) {
                val current = states[index] ?: return
                states[index] = current.copy(downloadedBytes = done, done = finished)
            }
        }
        var lastReportMs = 0L
        fun report(finished: Boolean = false) {
            // Single-writer progress: workers report concurrently,
            // the caller's journal/usage/notify state must not race.
            // Speed-max (24 Dec 2026): this used to fire on every
            // 64 KB write from every worker — 16,384 snapshots for
            // 1 GB, each sorting every chunk state under the lock
            // while the other workers waited, plus a StateFlow
            // update in the caller. The caller already persists at
            // most every 250 ms, so snapshots now ride a 200 ms
            // cadence; a finished segment always reports at once,
            // and the outcome journal is built from the live states,
            // never from a throttled snapshot. A pause loses at
            // most one cadence of claimed bytes — resume re-fetches
            // that tail, same copy, never a splice.
            synchronized(lock) {
                val nowMs = System.currentTimeMillis()
                if (!shouldReportProgress(lastReportMs, nowMs, finished)) return
                lastReportMs = nowMs
                // Preserve copy identity: dropping it here saved an
                // unknown-owner journal over proven same-copy bytes.
                val snapshot = SegmentJournal(
                    resumeJournal.totalBytes, states.values.sortedBy { it.range.index },
                    resumeJournal.copyId, resumeJournal.validator,
                )
                onProgress(totalDone.get(), snapshot)
            }
        }

        // Adaptive workers, actually used: start at the caller's
        // count (>=4 on metered too), ramp toward 8 on a fast host,
        // back off on a slow one, halve on 429. Slots are a live
        // counter, not a fixed semaphore, so the count can move
        // mid-download as the measured rate proves itself.
        val workerState = AdaptiveWorkerGate(workers.coerceIn(1, maxWorkers.coerceIn(1, MAX_SEGMENTS)), maxWorkers)
        val rateTracker = AdaptiveRateTracker(totalDone.get())
        val results = supervisorScope {
            resumeJournal.segments.filter { !it.done }.map { segment ->
                async {
                  workerState.withSlot {
                    runCatching {
                        downloadSegment(url, tempFile, segment, totalDone, resumeJournal.totalBytes, resumeJournal.validator, onRateLimited = {
                            workerState.adjust(adaptiveWorkers(workerState.current, 0L, rateLimited = true, maxWorkers = maxWorkers))
                        }) { index, done, finished ->
                            updateState(index, done, finished)
                            rateTracker.sample(totalDone.get())?.let { rate ->
                                workerState.adjust(adaptiveWorkers(workerState.current, rate, maxWorkers = maxWorkers))
                            }
                            report(finished)
                        }
                    }.getOrElse { failure ->
                        if (failure is CancellationException) throw failure
                        SegmentResult.Missing(segment.range.index, segment.downloadedBytes)
                    }
                  }
                }
            }.awaitAll()
        }
        // Every segment handle is closed here; make the bytes the
        // outcome journal claims durable before the caller persists
        // that journal. Best-effort: the merge re-syncs strictly
        // before the atomic rename that marks the file ready.
        runCatching { syncFileDurable(tempFile) }
        val finalJournal = SegmentJournal(
            resumeJournal.totalBytes,
            states.values.sortedBy { it.range.index },
            resumeJournal.copyId, resumeJournal.validator,
        )
        return when {
            results.any { it is SegmentResult.ValidatorChanged } ->
                SegmentedOutcome.Failed(
                    finalJournal,
                    "This copy changed; the saved parts no longer match it. Tap Retry.",
                    "link_expired",
                    disposition = segmentedFailureDisposition(provenDifferentCopy = true),
                )
            results.any { it is SegmentResult.HostRefusedParallel } -> SegmentedOutcome.FallbackToSingle
            results.any { it is SegmentResult.NoRange } -> SegmentedOutcome.FallbackToSingle
            // DL-1 (7 Dec 2026): a full disk mid-write is a failed save,
            // never a Partial outcome — retrying the missing segments
            // would only re-download into the same full disk. It wins
            // over Partial and keeps its SAVE_FAILED kind, so the row
            // reads "Could not save the file", not "N of M parts did
            // not finish"; its disposition still keeps temp + journal
            // as a PARTIAL row, so freeing space resumes the missing
            // segments instead of re-downloading the finished ones.
            results.any { it is SegmentResult.NoSpace } ->
                SegmentedOutcome.Failed(
                    finalJournal, "No space left on this phone.",
                    DeviceDownloadErrorKind.SAVE_FAILED,
                    disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                )
            results.any { it is SegmentResult.SourceDead } ->
                SegmentedOutcome.Failed(
                    finalJournal, "This copy is no longer available.", "link_expired",
                    disposition = segmentedFailureDisposition(provenDifferentCopy = false),
                )
            results.any { it is SegmentResult.Missing } ->
                SegmentedOutcome.Partial(finalJournal, results.filterIsInstance<SegmentResult.Missing>().map { it.index })
            else -> SegmentedOutcome.Complete(finalJournal, probe.contentType)
        }
    }

    private suspend fun downloadSegment(
        url: String,
        tempFile: File,
        segment: SegmentState,
        totalDone: AtomicLong,
        expectedTotalBytes: Long,
        validator: HttpValidator? = null,
        onRateLimited: () -> Unit = {},
        onSegmentProgress: (index: Int, done: Long, finished: Boolean) -> Unit,
    ): SegmentResult {
        var done = segment.downloadedBytes
        // Journal-claimable bytes: only what fd.sync() has made
        // durable. Progress snapshots persist as the resume journal,
        // so claiming page-cache bytes would splice zero holes after
        // power loss; resume re-fetches only the unsynced tail.
        var synced = segment.downloadedBytes
        var attempt = 0
        while (true) {
            coroutineContext.ensureActive()
            try {
                // A retry after every byte landed (e.g. the sync
                // below failed) must not fetch Range bytes=end-(end-1);
                // re-sync and finish instead.
                if (done >= segment.range.length) {
                    syncFileDurable(tempFile)
                    onSegmentProgress(segment.range.index, done, true)
                    return SegmentResult.Done(segment.range.index, done)
                }
                RandomAccessFile(tempFile, "rw").use { raf ->
                    raf.seek(segment.range.start + done)
                    fetcher.fetch(url, segment.range, done, expectedTotalBytes, validator) { buffer, offset, length ->
                        raf.write(buffer, offset, length)
                        done += length
                        totalDone.addAndGet(length.toLong())
                        if (done - synced >= JOURNAL_SYNC_BYTES) {
                            raf.fd.sync()
                            synced = done
                        }
                        onSegmentProgress(segment.range.index, synced, false)
                    }
                    // Journal may claim these bytes only once they
                    // are durable, not merely in the page cache.
                    raf.fd.sync()
                    synced = done
                    if (done != segment.range.length) {
                        return SegmentResult.Missing(segment.range.index, synced)
                    }
                }
                onSegmentProgress(segment.range.index, done, true)
                return SegmentResult.Done(segment.range.index, done)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: SegmentFetchException) {
                when (e.kind) {
                    SegmentFailureKind.HTTP_403 -> return SegmentResult.HostRefusedParallel
                    SegmentFailureKind.HTTP_404, SegmentFailureKind.HTTP_410 -> return SegmentResult.SourceDead
                    SegmentFailureKind.NO_RANGE -> return SegmentResult.NoRange
                    SegmentFailureKind.VALIDATOR_CHANGED -> return SegmentResult.ValidatorChanged
                    SegmentFailureKind.HTTP_429, SegmentFailureKind.IO, SegmentFailureKind.HTTP_OTHER,
                    SegmentFailureKind.RANGE_MISMATCH -> {
                        if (e.kind == SegmentFailureKind.HTTP_429) onRateLimited()
                        if (++attempt > maxRetriesPerSegment) {
                            return SegmentResult.Missing(segment.range.index, synced)
                        }
                        kotlinx.coroutines.delay(backoffMs(attempt, e.retryAfterMs))
                    }
                }
            } catch (io: IOException) {
                // DL-1 (7 Dec 2026): the write itself threw — a full disk
                // surfaces here as an IOException from raf.write, propagated
                // through the fetcher's write callback. It is a failed save,
                // never a missing segment: no retry, no Partial. Any other
                // I/O error from the fetch is a miss, exactly as before (the
                // old runCatching turned it into Missing without retrying).
                if (DownloadService.isNoSpaceLeftOnDevice(io)) return SegmentResult.NoSpace
                return SegmentResult.Missing(segment.range.index, synced)
            }
        }
    }

    companion object {
        /** Fsync cadence per segment: journal claims lag writes by at most this. */
        const val JOURNAL_SYNC_BYTES = 4L * 1024 * 1024

        /** Exponential backoff (1s, 2s, 4s… capped at 30s), honouring Retry-After when given. */
        fun defaultBackoffMs(attempt: Int, retryAfterMs: Long?): Long {
            retryAfterMs?.let { return it.coerceIn(0L, 60_000L) }
            var delay = 1_000L
            repeat(attempt.coerceAtLeast(1) - 1) { delay = (delay * 2).coerceAtMost(30_000L) }
            return delay
        }
    }
}

/** Progress snapshot cadence for the segmented engine. Pure. */
const val SEGMENT_PROGRESS_REPORT_MS = 200L

internal fun shouldReportProgress(lastReportMs: Long, nowMs: Long, finished: Boolean): Boolean =
    finished || lastReportMs == 0L || nowMs - lastReportMs >= SEGMENT_PROGRESS_REPORT_MS

/**
 * Live worker-slot gate: at most [current] segment fetches run at
 * once, and [adjust] moves that ceiling mid-download (adaptive
 * ramp/back-off).
 *
 * Lane B speed: waiters used to poll every 50 ms, so every chunk
 * handoff (a worker finishing a 4 MiB chunk, the next queued chunk
 * taking its slot) idled up to 50 ms with a socket slot empty —
 * ~6% of throughput at 5 MiB/s per worker, ~25% at 20 MiB/s.
 * Waiters now park on a deferred and are woken the moment a slot
 * frees or the ceiling rises; cancellation removes the waiter so
 * a paused download never leaves a ghost in the queue.
 */
internal class AdaptiveWorkerGate(initial: Int, maxWorkers: Int = MAX_SEGMENTS) {
    private val cap = maxWorkers.coerceIn(1, MAX_SEGMENTS)
    @Volatile var current: Int = initial.coerceIn(1, cap)
        private set
    private val lock = Any()
    private var active = 0
    private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

    fun adjust(next: Int) {
        val wake: List<CompletableDeferred<Unit>>
        synchronized(lock) {
            current = next.coerceIn(1, cap)
            wake = drainWakeableLocked()
        }
        wake.forEach { it.complete(Unit) }
    }

    // Wake at most one waiter per free slot; woken waiters re-check
    // under the lock, so a ceiling that dropped again meanwhile
    // simply parks them afresh — never over-admits.
    private fun drainWakeableLocked(): List<CompletableDeferred<Unit>> {
        val free = (current - active).coerceAtLeast(0)
        if (free == 0 || waiters.isEmpty()) return emptyList()
        val wake = ArrayList<CompletableDeferred<Unit>>(minOf(free, waiters.size))
        repeat(minOf(free, waiters.size)) { wake += waiters.removeFirst() }
        return wake
    }

    suspend fun <T> withSlot(block: suspend () -> T): T {
        while (true) {
            coroutineContext.ensureActive()
            val waiter: CompletableDeferred<Unit>?
            synchronized(lock) {
                if (active < current) {
                    active++
                    waiter = null
                } else {
                    waiter = CompletableDeferred()
                    waiters.addLast(waiter)
                }
            }
            if (waiter == null) break
            try {
                waiter.await()
            } catch (ce: CancellationException) {
                // A waiter cancelled after being woken consumed a
                // wake without taking the slot: hand it to the
                // next waiter or the queue could strand with a
                // free slot and nobody left to release one.
                val wake: List<CompletableDeferred<Unit>>
                synchronized(lock) {
                    waiters.remove(waiter)
                    wake = drainWakeableLocked()
                }
                wake.forEach { it.complete(Unit) }
                throw ce
            }
        }
        try {
            return block()
        } finally {
            val wake: List<CompletableDeferred<Unit>>
            synchronized(lock) {
                active--
                wake = drainWakeableLocked()
            }
            wake.forEach { it.complete(Unit) }
        }
    }
}

/**
 * Bytes/sec over >=1 s windows; null until a window proves a rate.
 * Lane B speed: the window was 2 s, so after a 429 halved the
 * workers the gate waited 2 s per step to climb back, and a fast
 * host's ramp lagged the same way. 1 s at 256 KiB reads is still
 * many samples per window for the coarse adaptive thresholds.
 */
internal class AdaptiveRateTracker(startBytes: Long) {
    private var lastBytes = startBytes
    private var lastMs = System.currentTimeMillis()
    @Synchronized
    fun sample(bytes: Long, nowMs: Long = System.currentTimeMillis()): Long? {
        val elapsed = nowMs - lastMs
        if (elapsed < 1_000L) return null
        val rate = if (bytes > lastBytes) (bytes - lastBytes) * 1000L / elapsed else 0L
        lastBytes = bytes; lastMs = nowMs
        return rate
    }
}

/**
 * The in-flight calls a pause must be able to abort (3 Dec 2026,
 * Doraemon). The service registers each call while it runs and cancels
 * them all on pause; the fetcher reports its calls here instead of
 * keeping them itself, so one pause aborts a single connection and
 * every parallel segment alike. A tracker that never reports a call
 * simply never aborts one — the fetcher still works, only the pause
 * stays slow.
 */
fun interface DownloadCallTracker {
    fun onCall(call: Call, active: Boolean)
}

/**
 * An OkHttp call that dies with its coroutine: cancelling the coroutine
 * cancels the call, so a blocked connect aborts instead of waiting out
 * the timeout. A call cancelled this way surfaces as
 * [CancellationException], never as a bare "Canceled" IOException — the
 * callers' cancellation catches already speak that language (a pause
 * marks PAUSED; a failure marks FAILED).
 *
 * This only covers the `execute()` itself. A body already streaming
 * reads outside this continuation, so the service ALSO tracks the call
 * (see [DownloadCallTracker]) and cancels it directly on pause — the
 * read then throws, and the fetchers convert it (see
 * [OkHttpSegmentFetcher.fetch]).
 */
internal suspend fun Call.executeCancellable(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    try {
        cont.resume(execute())
    } catch (e: Throwable) {
        if (cont.isCancelled) cont.resumeWithException(CancellationException("Call cancelled", e))
        else cont.resumeWithException(e)
    }
}

/**
 * 3 Dec 2026 (inventory 1-18): whether a 206's Content-Range is exactly
 * the range that was requested — "bytes <start>-<end>/<total>" with the
 * start and end matching the request. An absent or malformed header never
 * counts as a match: a 206 that will not say which bytes it carries is
 * not trusted. Lane 6: when [expectedTotalBytes] is proven (the
 * journal total the probe already matched), a numeric total after
 * the slash must equal it — a segment answering from a
 * different-sized file (swapped after the probe, redirect to
 * another copy) is never stitched in. "*" (server will not say)
 * still matches on bounds alone; the probe owns that verdict.
 * Pure, so a unit test pins it.
 */
internal fun contentRangeMatchesRange(
    header: String?,
    start: Long,
    end: Long,
    expectedTotalBytes: Long = 0L,
): Boolean {
    if (header.isNullOrBlank()) return false
    // The slash and the total are part of the form — a header without
    // them ("bytes 250-499") is malformed and never counts as a match,
    // even when the bounds happen to look right.
    val slash = header.indexOf('/')
    if (slash < 0) return false
    val range = header.substring(0, slash).trim()
    if (!range.startsWith("bytes ")) return false
    val bounds = range.removePrefix("bytes ").trim().split("-")
    if (bounds.size != 2) return false
    val gotStart = bounds[0].toLongOrNull() ?: return false
    val gotEnd = bounds[1].toLongOrNull() ?: return false
    if (gotStart != start || gotEnd != end) return false
    if (expectedTotalBytes <= 0L) return true
    val totalText = header.substring(slash + 1).trim()
    if (totalText == "*") return true
    val gotTotal = totalText.toLongOrNull() ?: return false
    return gotTotal == expectedTotalBytes
}

/**
 * The 1-byte probe's Content-Range verdict. The probe asks for
 * exactly `Range: bytes=0-0`, so only a 206 naming exactly that
 * range may be trusted:
 *  - `bytes 0-0/<total>` (total > 0) returns the proven total;
 *  - `bytes 0-0/STAR` is legal — the server honours Range but will
 *    not name a total — and returns 0, the unknown total. The
 *    caller then leaves the download to the single connection;
 *    it must never read the 1-byte body's Content-Length as a
 *    1-byte file (that invented total then "proved" a different
 *    copy and discarded the saved parts);
 *  - anything else — wrong start, wrong end, `bytes STAR/<total>`,
 *    a missing/malformed header, a non-numeric or non-positive
 *    total — returns null: rejected, never trusted as Range
 *    support and never as a total.
 * Pure, so a unit test pins it.
 */
internal fun probeTotalBytesFromContentRange(header: String?): Long? {
    if (header.isNullOrBlank()) return null
    val slash = header.indexOf('/')
    if (slash < 0) return null
    val range = header.substring(0, slash).trim()
    if (!range.startsWith("bytes ")) return null
    val bounds = range.removePrefix("bytes ").trim().split("-")
    if (bounds.size != 2) return null
    val gotStart = bounds[0].trim().toLongOrNull() ?: return null
    val gotEnd = bounds[1].trim().toLongOrNull() ?: return null
    if (gotStart != 0L || gotEnd != 0L) return null
    val totalText = header.substring(slash + 1).trim()
    if (totalText == "*") return 0L
    // A numeric total must cover the byte it just served: 0 (or
    // less) contradicts bytes 0-0 and is malformed, not unknown.
    return totalText.toLongOrNull()?.takeIf { it > 0L }
}

/** The real [SegmentFetcher]: OkHttp Range requests against our own redirector URL. */
class OkHttpSegmentFetcher(
    private val client: OkHttpClient,
    private val callTracker: DownloadCallTracker? = null,
    /**
     * G1 (9 Dec 2026): the per-URL headers the server served for this
     * link — sent with the probe and every segment request (OkHttp
     * carries them across the redirector's 302). Empty means "look the
     * URL up in the in-memory header registry"; a URL with nothing
     * registered fetches exactly as before.
     */
    private val headers: Map<String, String> = emptyMap(),
    // Identity binding: when set, registry fallback headers must
    // be bound to this download id, never merely to a shared URL
    // another copy or download also registered.
    private val downloadId: String? = null,
) : SegmentFetcher {

    // The headers for one request: the constructor's own (already
    // bound to this download by the caller), else the registry
    // entry bound to this download id, else the plain URL entry
    // only for unbound legacy callers.
    private fun headersFor(url: String): Map<String, String> {
        val raw = headers.ifEmpty {
            val id = downloadId
            if (id != null) UrlHeaderRegistry.shared.resolveForDownload(id, url)
            else UrlHeaderRegistry.shared.resolve(url)
        }
        return if (raw.isEmpty()) emptyMap()
        else com.raddstream.app.http.HttpHeaders.correctedMediaHeaders(raw, url)
    }

    override suspend fun probe(url: String): RangeProbe = probe(url, null)

    override suspend fun probe(url: String, validator: HttpValidator?): RangeProbe =
        withContext(Dispatchers.IO) {
        val ifRange = validator?.ifRangeValue()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Brand.userAgent)
            // G1: after the brand UA, so a per-item User-Agent wins for
            // this request only; Range follows, owned by the fetcher.
            .applyPerItemHeaders(headersFor(url), url)
            .header("Range", "bytes=0-0")
            .apply { if (ifRange != null) header("If-Range", ifRange) }
            .build()
        val call = client.newCall(request)
        callTracker?.onCall(call, true)
        try {
            call.executeCancellable().use { response ->
                CookieSessionStore.shared.harvestFrom(url, response)
                val contentType = response.header("Content-Type").orEmpty()
                when (response.code) {
                    206 -> {
                        // The probe asked for bytes=0-0 and only that
                        // exact range is trusted (see
                        // probeTotalBytesFromContentRange): bytes
                        // 0-0/* is a legal unknown total (0), and a
                        // wrong start/end is rejected outright. The
                        // body's Content-Length is the 1 probe byte,
                        // never the file total, so it is not a
                        // fallback. RANGE_MISMATCH retries like a
                        // segment mismatch, then fails keeping bytes.
                        val total = probeTotalBytesFromContentRange(
                            response.header("Content-Range"),
                        ) ?: throw SegmentFetchException(
                            SegmentFailureKind.RANGE_MISMATCH,
                            message = "Content-Range does not match the requested range.",
                        )
                        RangeProbe(
                            rangeSupported = true, totalBytes = total,
                            contentType = contentType,
                            validator = httpValidatorFromHeaders(
                                response.header("ETag"),
                                response.header("Last-Modified"),
                            ),
                        )
                    }
                    200 -> RangeProbe(
                        rangeSupported = false,
                        totalBytes = response.body?.contentLength()?.takeIf { it > 0 } ?: 0L,
                        contentType = contentType,
                        validator = httpValidatorFromHeaders(
                            response.header("ETag"),
                            response.header("Last-Modified"),
                        ),
                        // A full answer to an If-Range probe is the
                        // protocol saying the validator moved.
                        ifRangeRejected = ifRange != null,
                    )
                    403 -> throw SegmentFetchException(
                        SegmentFailureKind.HTTP_403,
                        message = "This copy would not open.",
                    )
                    404 -> throw SegmentFetchException(SegmentFailureKind.HTTP_404, message = "HTTP 404.")
                    410 -> throw SegmentFetchException(SegmentFailureKind.HTTP_410, message = "HTTP 410.")
                    429 -> throw SegmentFetchException(
                        SegmentFailureKind.HTTP_429,
                        retryAfterMs = parseRetryAfterMs(response.header("Retry-After")),
                        message = "HTTP 429.",
                    )
                    else -> throw SegmentFetchException(
                        SegmentFailureKind.HTTP_OTHER,
                        message = "HTTP ${response.code}.",
                    )
                }
            }
        } finally {
            callTracker?.onCall(call, false)
        }
    }

    override suspend fun fetch(
        url: String,
        range: SegmentRange,
        alreadyDone: Long,
        write: (ByteArray, Int, Int) -> Unit,
    ): Long = fetch(url, range, alreadyDone, 0L, write)

    override suspend fun fetch(
        url: String,
        range: SegmentRange,
        alreadyDone: Long,
        expectedTotalBytes: Long,
        write: (ByteArray, Int, Int) -> Unit,
    ): Long = fetch(url, range, alreadyDone, expectedTotalBytes, null, write)

    override suspend fun fetch(
        url: String,
        range: SegmentRange,
        alreadyDone: Long,
        expectedTotalBytes: Long,
        validator: HttpValidator?,
        write: (ByteArray, Int, Int) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val start = range.start + alreadyDone
        val ifRange = validator?.ifRangeValue()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Brand.userAgent)
            // G1: after the brand UA, so a per-item User-Agent wins for
            // this request only; Range and If-Range follow, owned
            // by the fetcher, so a per-item header can never
            // override the identity proof.
            .applyPerItemHeaders(headersFor(url), url)
            .header("Range", "bytes=$start-${range.endExclusive - 1}")
            .apply { if (ifRange != null) header("If-Range", ifRange) }
            .build()
        val call = client.newCall(request)
        callTracker?.onCall(call, true)
        // The execute() phase already dies with its coroutine
        // (executeCancellable). The body reads below run outside that
        // continuation, so wire the job's end to the call here too —
        // otherwise a pause that cancels the job but misses the
        // tracker leaves a blocked socket read hanging. (Job has no
        // invokeOnCancellation — that lives on CancellableContinuation;
        // invokeOnCompletion fires on cancellation too, and the handle
        // is disposed in the finally below, so a normal completion
        // never cancels a finished call.)
        val cancelCallOnJobCancel = coroutineContext.job.invokeOnCompletion { call.cancel() }
        try {
            call.executeCancellable().use { response ->
                CookieSessionStore.shared.harvestFrom(url, response)
                when (response.code) {
                    206 -> {
                        val body = response.body ?: throw SegmentFetchException(
                            SegmentFailureKind.IO,
                            message = "Empty response body.",
                        )
                        // 3 Dec 2026 (inventory 1-18): a 206 carrying the
                        // wrong byte range must never be stitched in — a
                        // stale proxy or a host that serves from byte 0
                        // would otherwise poison the merged file while the
                        // byte counts still add up. The header must name
                        // exactly the range that was requested; an absent
                        // or malformed header never counts as a match.
                        if (!contentRangeMatchesRange(
                                response.header("Content-Range"),
                                start,
                                range.endExclusive - 1,
                                expectedTotalBytes,
                            )
                        ) {
                            throw SegmentFetchException(
                                SegmentFailureKind.RANGE_MISMATCH,
                                message = "Content-Range does not match the requested range.",
                            )
                        }
                        // A host that ignores If-Range can still
                        // answer 206 from the new representation.
                        // Its validator naming a different file
                        // refuses the segment before any byte is
                        // written into the saved ranges.
                        val freshValidator = httpValidatorFromHeaders(
                            response.header("ETag"),
                            response.header("Last-Modified"),
                        )
                        if (httpValidatorsConflict(validator, freshValidator)) {
                            throw SegmentFetchException(
                                SegmentFailureKind.VALIDATOR_CHANGED,
                                message = "Validator changed under saved bytes.",
                            )
                        }
                        var written = 0L
                        val buffer = ByteArray(CHUNK_BYTES)
                        body.byteStream().use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                // Buffering yield: hold this segment's
                                // next chunk while the player stalls
                                // (bounded per episode, PlaybackYield).
                                PlaybackBufferingGate.awaitYield()
                                val want = minOf(
                                    buffer.size.toLong(),
                                    range.endExclusive - start - written,
                                ).toInt()
                                if (want <= 0) break
                                val read = input.read(buffer, 0, want)
                                if (read < 0) break
                                write(buffer, 0, read)
                                written += read
                            }
                        }
                        written
                    }
                    200 -> throw SegmentFetchException(
                        // Full body to an If-Range segment request:
                        // the validator moved, not merely a host
                        // that ignores Range.
                        if (ifRange != null) SegmentFailureKind.VALIDATOR_CHANGED
                        else SegmentFailureKind.NO_RANGE,
                        message = "This copy would not open in parts.",
                    )
                    403 -> throw SegmentFetchException(
                        SegmentFailureKind.HTTP_403,
                        message = "HTTP 403.",
                    )
                    404 -> throw SegmentFetchException(SegmentFailureKind.HTTP_404, message = "HTTP 404.")
                    410 -> throw SegmentFetchException(SegmentFailureKind.HTTP_410, message = "HTTP 410.")
                    429 -> throw SegmentFetchException(
                        SegmentFailureKind.HTTP_429,
                        retryAfterMs = parseRetryAfterMs(response.header("Retry-After")),
                        message = "HTTP 429.",
                    )
                    else -> throw SegmentFetchException(
                        SegmentFailureKind.HTTP_OTHER,
                        message = "HTTP ${response.code}.",
                    )
                }
            }
        } catch (e: SegmentFetchException) {
            // The classified failure the retry logic needs — never
            // reclassified, never swallowed by the catch below
            // (SegmentFetchException IS an IOException).
            throw e
        } catch (e: IOException) {
            // 3 Dec 2026: a call cancelled on pause throws a bare
            // "Canceled" IOException out of the blocked read. The call
            // itself says it was cancelled, so this is a pause, not a
            // failure — no dependence on whether the job's cancellation
            // has landed yet. The segment loop rethrows
            // CancellationException untouched, and the service marks the
            // row PAUSED.
            if (call.isCanceled()) throw CancellationException("Segment fetch cancelled", e)
            throw e
        } finally {
            cancelCallOnJobCancel.dispose()
            callTracker?.onCall(call, false)
        }
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val seconds = header?.trim()?.toLongOrNull() ?: return null
        return (seconds * 1_000L).coerceAtLeast(0L)
    }

    private companion object {
        // Speed-max: 256 KB reads/writes quarter the syscalls and
        // progress callbacks per GB vs 64 KB; 8 workers hold 2 MB.
        const val CHUNK_BYTES = 256 * 1024
    }
}

/** 3906 smart reuse: watched bytes reused ONLY same copy identity
 * (copyId + exact size). Different host/file = no reuse claim,
 * honest restart. Cached ranges -> chunk journal; multipart fetches
 * only missing chunks. Pure. */
data class CachedRange(val start: Long, val endExclusive: Long)
fun reuseJournal(
    playCopyId: String?, downloadCopyId: String?,
    playSize: Long, downloadSize: Long,
    cached: List<CachedRange>,
): SegmentJournal? {
    if (playCopyId.isNullOrBlank() || playCopyId != downloadCopyId) return null
    if (playSize <= 0 || playSize != downloadSize) return null
    val chunks = planChunks(downloadSize)
    val states = chunks.map { chunk ->
        var covered = 0L
        for (r in cached) {
            val s = maxOf(chunk.start, r.start); val e = minOf(chunk.endExclusive, r.endExclusive)
            if (e > s) covered += e - s
        }
        // Only contiguous-from-chunk-start coverage is resumable in
        // journal form; partial middle coverage counts only if full.
        val fromStart = cached.any { it.start <= chunk.start && it.endExclusive > chunk.start }
        val doneBytes = when {
            covered >= chunk.length -> chunk.length
            fromStart -> cached.filter { it.start <= chunk.start }
                .maxOfOrNull { minOf(it.endExclusive, chunk.endExclusive) - chunk.start }
                ?.coerceIn(0L, chunk.length) ?: 0L
            else -> 0L
        }
        SegmentState(chunk, doneBytes, doneBytes == chunk.length)
    }
    return SegmentJournal(downloadSize, states, downloadCopyId.toLongOrNull())
}
