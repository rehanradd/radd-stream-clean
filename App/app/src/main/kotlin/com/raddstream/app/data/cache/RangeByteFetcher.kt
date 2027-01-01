package com.raddstream.app.data.cache

import com.raddstream.app.http.CookieSessionStore
import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.http.applyPerItemHeaders
import com.raddstream.app.http.harvestFrom
import com.raddstream.app.player.GATE_REFUSED_HTTP_STATUS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

/**
 * Outcome of one range read attempt. Classified so the engine can distinguish the three
 * hostile cases it must never confuse:
 *  - [SourceDead] — an ephemeral URL rotted (403/410/404 or a redirect we cannot follow); we
 *    keep every byte already on disk and re-resolve later, never silently restart.
 *  - [NoRangeSupport] — the server ignored our `Range` and returned the whole file from byte 0
 *    (HTTP 200, no `Content-Range`); we must NOT seek-write it into the middle of the file, so
 *    the engine falls back to sequential-prefix mode.
 *  - [HttpError] / [IoError] — retryable per [RetryPolicy].
 */
sealed class RangeFetchResult {
    data class Success(
        val bytesWritten: Long,
        val rangeHonored: Boolean,
        val totalSize: Long?,
        /**
         * The URL that actually served these bytes, after any redirect.
         * Our redirector 302s per request, so a caller that re-issues the
         * redirector address per chunk pays one play-bucket press per chunk;
         * adopting this for the rest of a pass fetches the rest direct
         * (Robo re-test 2026-11-14: 36 stream presses in one minute). Null
         * when the fetch never reached a serving response.
         */
        val finalUrl: String? = null,
    ) : RangeFetchResult()
    data class SourceDead(val httpStatus: Int) : RangeFetchResult()
    /**
     * Salaar (2026-11-12): our own redirector refused this rung with the quality
     * gate's 402 — the copy cannot play for this viewer, and no retry or
     * re-resolve will change that. Distinct from [SourceDead] (a rotted ephemeral
     * URL a fresh handle can heal) and from [HttpError] (transient): the engine
     * must drop the preview silently instead of FAILED-marking it.
     */
    data class GateRefused(val httpStatus: Int) : RangeFetchResult()
    object NoRangeSupport : RangeFetchResult()
    data class HttpError(val httpStatus: Int) : RangeFetchResult()
    data class IoError(val message: String) : RangeFetchResult()
    object Cancelled : RangeFetchResult()
}

/**
 * Fetches one absolute byte range `[start, endInclusive)` (HTTP Range is inclusive on both ends)
 * and writes it at the matching offset of a pre-allocated file. This is the primitive behind
 * the interval ledger — every "gap" the ledger reports becomes exactly one call here, so the
 * bytes written map 1:1 to the intervals we later mark covered.
 */
class RangeByteFetcher(private val client: OkHttpClient) {

    /**
     * @param file the (private) destination file; pre-allocated to [totalSize] when known so
     *        out-of-order writes land at the right offset and the partial file stays a valid,
     *        sized, resumable artifact (not garbage).
     * @param start absolute first byte to fetch (0-based).
     * @param endExclusive one-past the last byte; if null the server range is open-ended.
     */
    suspend fun fetch(
        url: String,
        file: RandomAccessFile,
        start: Long,
        endExclusive: Long?,
        totalSize: Long?,
        // The address a 402 must have come from to count as our
        // own gate refusing the rung. Defaults to url; a caller
        // that fetches from an already-redirected address passes
        // the redirector address here, so a 402 from the file
        // host is never mistaken for our gate.
        gateUrl: String? = null,
        // G1 (9 Dec 2026): the per-URL headers the server served
        // for this link, sent with the range request. Empty means
        // look the URL up in the in-memory header registry; a URL
        // with nothing registered fetches exactly as before.
        headers: Map<String, String> = emptyMap(),
    ): RangeFetchResult = withContext(Dispatchers.IO) {
        // Batch E: a range that cannot be honoured exactly is
        // refused before any byte moves.
        if (start < 0 || (endExclusive != null && endExclusive <= start) ||
            (totalSize != null && totalSize <= 0)
        ) {
            return@withContext RangeFetchResult.HttpError(416)
        }
        val rawHeaders = headers.ifEmpty { UrlHeaderRegistry.shared.resolve(url) }
        val effectiveHeaders = if (rawHeaders.isEmpty()) {
            emptyMap()
        } else {
            val anchor = gateUrl ?: url
            HttpHeaders.forTarget(
                HttpHeaders.correctedMediaHeaders(rawHeaders, anchor),
                anchor,
                url,
                registeredExact = UrlHeaderRegistry.shared.isExactRegistered(url),
            )
        }
        val request = Request.Builder()
            .url(url)
            .applyPerItemHeaders(effectiveHeaders, url)
            .header("Range", rangeHeader(start, endExclusive))
            .build()

        var response: okhttp3.Response? = null
        try {
            response = client.newCall(request).execute()
            CookieSessionStore.shared.harvestFrom(url, response)
            val code = response.code
            val finalUrl = response.request.url.toString()

            if (code == 403 || code == 410 || code == 404) {
                return@withContext RangeFetchResult.SourceDead(code)
            }
            if (code == GATE_REFUSED_HTTP_STATUS && finalUrl == (gateUrl ?: url)) {
                // The gate refused this rung before any redirect:
                // the 402 came from OUR redirector, not from an
                // upstream host after a 302. A 402 after a
                // redirect is upstream's, and stays a plain
                // HttpError.
                return@withContext RangeFetchResult.GateRefused(code)
            }
            if (code == 416) {
                // Batch E: parse the unsatisfiable answer instead
                // of trusting it. Success only when the parsed
                // total proves the range starts at or past EOF
                // and agrees with any total we already knew; a
                // 416 inside the file is a wrong answer, never a
                // silent zero-byte success.
                val parsed = parseUnsatisfiableTotal(
                    response.header("Content-Range"),
                )
                val provenTotal = when {
                    parsed != null && totalSize != null && parsed != totalSize -> null
                    parsed != null -> parsed
                    else -> totalSize
                }
                return@withContext if (provenTotal != null && start >= provenTotal) {
                    RangeFetchResult.Success(0, true, provenTotal, finalUrl = finalUrl)
                } else {
                    RangeFetchResult.HttpError(code)
                }
            }
            if (code != 200 && code != 206) {
                return@withContext RangeFetchResult.HttpError(code)
            }

            val contentRange = response.header("Content-Range")
            val contentLength = response.header("Content-Length")
                ?.toLongOrNull()?.takeIf { it >= 0 }
            if (response.header("Content-Length") != null && contentLength == null) {
                return@withContext RangeFetchResult.HttpError(code)
            }

            // Batch E strict range proof. A 206 must carry a
            // parseable Content-Range starting exactly at the
            // requested start, ending exactly at the requested
            // end (or at EOF when the request ran past it), with
            // a total that agrees with any known total, and a
            // Content-Length that matches the range length. A
            // 200 is the whole file from byte 0: usable only at
            // offset 0, never with a Content-Range, and its
            // Content-Length is the file total, not a chunk.
            // Anything else is rejected before a byte is written,
            // so wrong-range bytes never enter the ledger file.
            val honored: Boolean
            val discovered: Long?
            val expectedBytes: Long
            if (code == 206) {
                val range = parseContentRange(contentRange)
                    ?: return@withContext RangeFetchResult.HttpError(code)
                if (range.start != start) {
                    return@withContext RangeFetchResult.HttpError(code)
                }
                if (range.total != null && totalSize != null &&
                    range.total != totalSize
                ) {
                    return@withContext RangeFetchResult.HttpError(code)
                }
                val knownTotal = range.total ?: totalSize
                if (endExclusive != null) {
                    val exactEnd = endExclusive - 1
                    val eofEnd = knownTotal?.let { it - 1 }
                    val endOk = range.end == exactEnd ||
                        (eofEnd != null && range.end == eofEnd && exactEnd > eofEnd)
                    if (!endOk) {
                        return@withContext RangeFetchResult.HttpError(code)
                    }
                }
                if (endExclusive == null && knownTotal != null &&
                    range.end != knownTotal - 1
                ) {
                    // An open-ended answer that stops before EOF
                    // is a window, not the tail it promised.
                    return@withContext RangeFetchResult.HttpError(code)
                }
                expectedBytes = range.end - range.start + 1
                if (contentLength != null && contentLength != expectedBytes) {
                    return@withContext RangeFetchResult.HttpError(code)
                }
                honored = true
                // Total comes from Content-Range or the caller,
                // never inferred from a chunk length.
                discovered = knownTotal
            } else {
                if (start > 0) {
                    // It streamed the whole file despite our
                    // header; we cannot safely place it at an
                    // offset. Hand control back to
                    // sequential-prefix mode.
                    response.body?.close()
                    return@withContext RangeFetchResult.NoRangeSupport
                }
                if (contentRange != null) {
                    return@withContext RangeFetchResult.HttpError(code)
                }
                if (contentLength != null && totalSize != null &&
                    contentLength != totalSize
                ) {
                    return@withContext RangeFetchResult.HttpError(code)
                }
                honored = false
                discovered = totalSize ?: contentLength
                expectedBytes = when {
                    endExclusive != null -> endExclusive - start
                    discovered != null -> discovered - start
                    else -> MAX_OPEN_ENDED_BYTES
                }
            }

            // Cap: never write past the proven range, the known
            // total, or the open-ended ceiling, whatever the
            // body actually sends.
            var cap = expectedBytes
            if (endExclusive != null) cap = minOf(cap, endExclusive - start)
            if (discovered != null) cap = minOf(cap, discovered - start)
            if (cap < 0) return@withContext RangeFetchResult.HttpError(code)

            // Pre-allocate so seek to an offset within the file
            // is legal.
            if (discovered != null && discovered > 0) {
                if (file.length() < discovered) file.setLength(discovered)
            }

            val body = response.body
                ?: return@withContext RangeFetchResult.HttpError(code)
            val input = body.byteStream()
            var written = 0L
            val buffer = ByteArray(CHUNK_BYTES)
            file.seek(start)
            while (written < cap) {
                coroutineContext.ensureActive()
                val want = minOf(buffer.size.toLong(), cap - written).toInt()
                if (want <= 0) break
                val read = input.read(buffer, 0, want)
                if (read == -1) break
                file.write(buffer, 0, read)
                written += read
            }
            if (written >= cap && cap == MAX_OPEN_ENDED_BYTES &&
                endExclusive == null && discovered == null
            ) {
                // The ceiling stopped an unbounded body. Report
                // an error, never a truncated success a caller
                // could commit as a complete file.
                return@withContext RangeFetchResult.IoError("range_body_over_cap")
            }
            if (endExclusive == null && discovered != null &&
                start + written < discovered
            ) {
                // Open-ended means to EOF; a short body is an
                // error, never a truncated complete file.
                return@withContext RangeFetchResult.IoError("range_body_short")
            }
            RangeFetchResult.Success(
                written, honored, discovered, finalUrl = finalUrl,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            RangeFetchResult.IoError(io.message ?: "io_error")
        } finally {
            try {
                response?.body?.close()
            } catch (_: IOException) {
                // Ignore close races.
            }
        }
    }

    private fun rangeHeader(start: Long, endExclusive: Long?): String =
        if (endExclusive != null) "bytes=$start-${endExclusive - 1}" else "bytes=$start-"

    companion object {
        const val CHUNK_BYTES = 64 * 1024

        // Ceiling for an open-ended body with no proven total.
        // Past it the fetch errors instead of filling the disk
        // or committing a truncated file as complete.
        const val MAX_OPEN_ENDED_BYTES = 8L * 1024 * 1024 * 1024

        // One parsed Content-Range: bytes start-end/total, with
        // a star total kept as null (unknown, not inferred).
        data class ParsedRange(val start: Long, val end: Long, val total: Long?)

        private val CONTENT_RANGE = Regex(
            "bytes (\\d+)-(\\d+)/(\\d+|\\*)",
        )
        private val UNSATISFIABLE_RANGE = Regex(
            "bytes \\*/(\\d+|\\*)",
        )

        fun parseContentRange(header: String?): ParsedRange? {
            val match = CONTENT_RANGE.matchEntire(header?.trim().orEmpty())
                ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            val total = match.groupValues[3].toLongOrNull()
            if (end < start) return null
            if (total != null && (total <= 0 || end >= total)) return null
            return ParsedRange(start, end, total)
        }

        // The total a 416 proves, or null when it proves none
        // (star total or an unparseable header).
        fun parseUnsatisfiableTotal(header: String?): Long? {
            val match = UNSATISFIABLE_RANGE.matchEntire(
                header?.trim().orEmpty(),
            ) ?: return null
            return match.groupValues[1].toLongOrNull()?.takeIf { it > 0 }
        }

        fun parseTotalFromContentRange(header: String?): Long? =
            parseContentRange(header)?.total

        // Batch E: a chunk Content-Length is never a file
        // total. Kept for callers that named it; it now proves
        // nothing and always answers null. A 200 whole-file
        // length is handled inside fetch, where the status
        // makes it a total rather than a chunk.
        fun parseTotalFromContentLength(header: String?, start: Long): Long? =
            null
    }
}
