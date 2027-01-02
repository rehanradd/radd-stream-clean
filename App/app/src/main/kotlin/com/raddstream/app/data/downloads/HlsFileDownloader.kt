package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.HlsAheadBuffer
import com.raddstream.app.player.GATE_REFUSED_HTTP_STATUS
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * HLS-to-file downloader (AirFlix pattern, §6 item 2): follow the master playlist (max
 * [HLS_FILE_MAX_PLAYLIST_LEVELS] levels), pick the highest-bandwidth variant, require VOD,
 * fetch segments with a 6-wide ordered window, decrypt AES-128 in transit, concatenate into a `.mp4` (when
 * an `#EXT-X-MAP` init segment exists) or `.ts` file, honour `#EXT-X-BYTERANGE`, and resume
 * by playlist signature + segment index + file length.
 *
 * The transfer is explicit and separate from the keep engine: the mime gate that refuses
 * playlists as device files is deliberate, and this path is only ever started from the
 * viewer's own "Save as file" choice — never silently, never by routing.
 *
 * Headers: every playlist, segment, init and key fetch sends the per-stream headers from
 * [HlsFileHeadersProvider] — the seam for fix #1 (per-URL headers). The provider is fed
 * from `PlaybackInfo.httpHeaders`, the same source #1 wires; until #1 lands it answers
 * empty, and the fetches still go through our own redirector, which is the path that
 * works header-less today.
 */

/**
 * The header seam (fix #1): the per-stream headers for one fetch. Fed from
 * `PlaybackInfo.httpHeaders` — never invented here, never a hardcoded host, cookie, or
 * clearance value. A provider that answers empty is a download that sends User-Agent
 * only, exactly like the single-connection path today.
 */
fun interface HlsFileHeadersProvider {
    fun headersFor(url: String): Map<String, String>
}

/** One text fetch: the playlist text and the URL it actually came from (after redirects). */
data class HlsFileTextFetch(val text: String, val finalUrl: String, val code: Int)

/** One byte fetch: bytes, HTTP code, and the raw Content-Range header when sent. */
data class HlsFileBytesFetch(
    val bytes: ByteArray,
    val code: Int,
    val contentRange: String? = null,
)

/** One streaming byte fetch result: HTTP code + raw Content-Range header. */
data class HlsFileStreamResult(val code: Int, val contentRange: String? = null)

/**
 * The network half of the transfer, so the engine is unit-tested with a fake fetcher and
 * the service supplies the real OkHttp one. Both calls must throw [IOException] (or a
 * subclass) on a transport failure, honour [kotlinx.coroutines.CancellationException],
 * and enforce the size caps ([HLS_FILE_PLAYLIST_MAX_BYTES] /
 * [HLS_FILE_SEGMENT_MAX_BYTES]) — a fetch over the cap throws [HlsFileLimitException].
 */
interface HlsFileFetcher {
    suspend fun fetchText(url: String, headers: Map<String, String>): HlsFileTextFetch
    suspend fun fetchBytes(url: String, headers: Map<String, String>, range: LongRange?): HlsFileBytesFetch

    /**
     * Streaming byte fetch: [onChunk] fires as bytes arrive (not only
     * when the whole segment landed), so progress/speed move during
     * a long segment and out-of-order window fetches count at once.
     * Returns the HTTP code; chunks are only delivered on 2xx.
     * Default bridges the whole-body fetch for fakes/old callers.
     */
    suspend fun fetchBytesStreaming(
        url: String,
        headers: Map<String, String>,
        range: LongRange?,
        onChunk: (ByteArray, Int) -> Unit,
    ): HlsFileStreamResult {
        val fetched = fetchBytes(url, headers, range)
        if (fetched.code in 200..299 && fetched.bytes.isNotEmpty()) {
            onChunk(fetched.bytes, fetched.bytes.size)
        }
        return HlsFileStreamResult(fetched.code, fetched.contentRange)
    }
}

/** A fetch whose body ran past the playlist / segment cap. */
class HlsFileLimitException(message: String) : IOException(message)

/**
 * The file the transfer appends to. [length] is the bytes already on disk (the resume
 * proof); [append] writes at the end. The downloader never truncates or seeks — a
 * stale resume is reported as [HlsFileOutcome.StaleResume] and the caller restarts.
 */
interface HlsFileSink {
    fun length(): Long
    fun append(bytes: ByteArray)
}

/**
 * The durable resume proof for one HLS-file download: signature +
 * next segment + bytes + copy identity. Lane 6: the playlist
 * signature is structural only (signed segment URLs rotate on
 * re-mint), so two copies with the same segment shape share it —
 * the identity hash is what proves the checkpoint's bytes belong
 * to the copy now resuming. Null identity = a pre-lane-6
 * checkpoint; it may only resume under the handle lineage that
 * wrote it (see [hlsCheckpointMayResume]).
 */
data class HlsFileCheckpoint(
    val signature: String,
    val nextSegmentIndex: Int,
    val downloadedBytes: Long,
    val identity: String? = null,
) {
    fun encode(): String =
        "$signature|$nextSegmentIndex|$downloadedBytes|${identity.orEmpty()}"

    companion object {
        fun decode(raw: String?): HlsFileCheckpoint? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val parts = raw.split('|')
                if (parts.size !in 3..4) return null
                val signature = parts[0].takeIf { it.isNotBlank() } ?: return null
                val index = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
                val bytes = parts[2].toLongOrNull()?.takeIf { it >= 0 } ?: return null
                val identity = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
                HlsFileCheckpoint(signature, index, bytes, identity)
            }.getOrNull()
        }
    }
}

/**
 * Lane 6 copy identity for an HLS checkpoint: the strongest name
 * the drive has — copyId, else recipeId, else the row handle —
 * hashed so no raw id rides in prefs. The kind prefix is kept:
 * a checkpoint written under a handle must not silently match a
 * later drive that suddenly names a copy (that drive cannot prove
 * the old bytes are that copy's). Null when nothing names it.
 */
internal fun hlsCheckpointIdentity(
    copyId: Long?,
    recipeId: String?,
    handle: String?,
): String? {
    val named = when {
        copyId != null && copyId > 0L -> "copy:$copyId"
        !recipeId.isNullOrBlank() -> "recipe:$recipeId"
        !handle.isNullOrBlank() -> "handle:$handle"
        else -> return null
    }
    val kind = named.substringBefore(':')
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(named.toByteArray(Charsets.UTF_8))
    return kind + ":" + digest.joinToString("") { "%02x".format(it) }
}

/**
 * Lane 6: may [checkpoint]'s bytes resume under [identity]?
 * Zero bytes always may (nothing to splice). Stamped identity
 * must match exactly. A legacy unstamped checkpoint may resume
 * only under handle lineage — every copy/recipe switch clears
 * the checkpoint, so unstamped bytes still on this row came from
 * this handle; a drive now naming a copy/recipe cannot prove
 * them and restarts once, stamping the new checkpoint.
 */
internal fun hlsCheckpointMayResume(
    checkpoint: HlsFileCheckpoint?,
    identity: String?,
): Boolean {
    if (checkpoint == null || checkpoint.downloadedBytes <= 0L) return true
    // No name at all on this drive: nothing to prove against, and
    // restarting would loop (the fresh checkpoint stamps the same
    // nothing). Signature + exact length remain the gate.
    if (identity == null) return true
    val stamped = checkpoint.identity ?: return identity.startsWith("handle:")
    return stamped == identity
}

/** One progress tick: segments done, bytes on disk, and the frozen total. */
data class HlsFileProgress(
    val signature: String,
    val segmentsDone: Int,
    val totalSegments: Int,
    val nextSegmentIndex: Int,
    /** Video bytes plus any separate audio/subtitle sidecar bytes. */
    val bytesDownloaded: Long,
    /**
     * 3902: the ONE denominator for this download — frozen at the first
     * proven/approximate total, never shrinking, growing only when
     * downloaded bytes prove it wrong or an exact total at/above it is
     * proven. Null until a total is known at all.
     */
    val estimatedTotalBytes: Long?,
    /** True only when [estimatedTotalBytes] is proven exact (byte ranges). */
    val totalExact: Boolean = false,
    /** Video-file bytes only — the resume checkpoint's byte count. */
    val videoBytesDownloaded: Long = bytesDownloaded,
    /**
     * Fetched-but-not-yet-appended bytes (out-of-order window). They
     * are inside [bytesDownloaded] for display/speed, never inside
     * [videoBytesDownloaded]/the checkpoint: a pause re-fetches them.
     */
    val inFlightBytes: Long = 0L,
)

/** 3902: one separate audio/subtitle file saved beside the video. */
data class HlsSidecarFile(
    /** AUDIO or SUBTITLES. */
    val kind: String,
    val language: String?,
    val fileName: String,
    val mimeType: String,
    val bytes: Long,
)

/**
 * 3902: where separate audio/subtitle renditions land. The service
 * opens (truncating) one public file per sidecar; the downloader only
 * streams bytes into it. Null provider + separate renditions = the
 * save refuses honestly instead of producing a silent/subtitle-less
 * file under a complete label.
 */
fun interface HlsSidecarSinkProvider {
    fun open(fileName: String, mimeType: String): HlsFileSink
}

/** The container the transfer produced: `.mp4` when an init segment exists, else `.ts`. */
enum class HlsFileContainer { MP4, TS }

/** What one transfer did. */
sealed interface HlsFileOutcome {
    /** Every segment fetched and appended; the file is complete. */
    data class Complete(
        val bytesDownloaded: Long,
        val container: HlsFileContainer,
        val totalSegments: Int,
        /** 3902: proven container extension from segment type (ts/mp4/…). */
        val containerExtension: String = if (container == HlsFileContainer.MP4) "mp4" else "ts",
        /** 3902: separate audio/subtitle files saved with the video. */
        val sidecars: List<HlsSidecarFile> = emptyList(),
    ) : HlsFileOutcome

    /**
     * The stored checkpoint does not match this playlist (signature, segment range, or
     * file length) — the caller must restart from zero, never append onto the old file.
     */
    data object StaleResume : HlsFileOutcome

    /** Refused before any segment moved: live playlist, unsupported encryption, no segments. */
    data class Refused(val reason: String, val errorKind: String) : HlsFileOutcome

    /** Stopped mid-transfer: the checkpoint is the resume proof, the bytes stay on disk. */
    data class Failed(
        val reason: String,
        val errorKind: String,
        /** Proven-corrupt bytes (bad Content-Range / non-media / tiny TS), not transport. */
        val corrupt: Boolean = false,
    ) : HlsFileOutcome
}

/**
 * 3831 audit honest estimate: no hard switch. Prior rate is
 * AVERAGE-BANDWIDTH when declared, else peak BANDWIDTH discounted
 * (peak is a VBR ceiling, not a mean). Observed rate is clamped
 * near the prior and blended in by evidence weight, so the total
 * cannot cliff at 30s or swing with one VBR section. Remaining-based:
 * estimate >= downloaded always, converges to actual at completion.
 */
internal fun hlsEstimatedTotalBytes(
    downloaded: Long, segmentsDone: Int, totalSegments: Int,
    doneDurationSeconds: Double, totalDurationSeconds: Double, variantBandwidth: Long,
    averageBandwidth: Long = 0L,
): Long? {
    if (totalSegments <= 0 || downloaded <= 0) return null
    if (segmentsDone >= totalSegments) return downloaded
    if (totalDurationSeconds <= 0) return null
    val remaining = (totalDurationSeconds - doneDurationSeconds).coerceAtLeast(0.0)
    val priorBps = when {
        averageBandwidth > 0 -> averageBandwidth.toDouble()
        variantBandwidth > 0 -> variantBandwidth * 0.85
        else -> 0.0
    }
    if (priorBps <= 0.0) {
        // No declared rate: observed only, after enough media.
        if (doneDurationSeconds <= 10.0 || remaining <= 0.0) return null
        val observed = downloaded * 8.0 / doneDurationSeconds
        return downloaded + (observed * remaining / 8.0).toLong()
    }
    val rateBps = if (doneDurationSeconds > 0) {
        val observedRaw = downloaded * 8.0 / doneDurationSeconds
        val observed = observedRaw.coerceIn(priorBps * 0.35, priorBps * 1.15)
        val w = doneDurationSeconds / (doneDurationSeconds + 60.0)
        (1.0 - w) * priorBps + w * observed
    } else {
        priorBps
    }
    var estimate = downloaded + (rateBps * remaining / 8.0).toLong()
    if (variantBandwidth > 0) {
        val ceiling = downloaded + (variantBandwidth * remaining / 8.0 * 1.05).toLong()
        estimate = estimate.coerceAtMost(ceiling)
    }
    return estimate.coerceAtLeast(downloaded)
}

/**
 * 3834: smooth the painted total across ticks. Raw VBR estimates swung
 * the total (and percent backwards) segment to segment. Cap a rise so
 * percent never goes backwards, cap a fall to 2% per tick, never below
 * bytes on disk; the final tick is exact. Pure.
 */
internal fun smoothHlsEstimate(
    previous: Long?, previousDownloaded: Long,
    raw: Long?, downloaded: Long, segmentsDone: Int, totalSegments: Int,
): Long? {
    if (raw == null) return previous?.takeIf { it >= downloaded }
    if (segmentsDone >= totalSegments) return downloaded
    val prev = previous?.takeIf { it > 0 } ?: return raw.coerceAtLeast(downloaded)
    // 3843: symmetric cap — early byte doubling must not double the
    // painted total in one tick (721 MB -> 888 MB on device), and a
    // correction down must not crawl. Percent stays monotonic because
    // downloaded only grows while total moves at most 2% per segment.
    val estimate = raw.coerceIn((prev * 0.98).toLong(), (prev * 1.02).toLong())
    return estimate.coerceAtLeast(downloaded)
}

/**
 * 3902 frozen denominator: the first total (exact or approximate) is
 * THE total. Later ticks never move it — no ±5% walk, never a shrink.
 * It grows only when downloaded bytes pass it, which proves it wrong;
 * then the new estimate (at least the bytes on disk) re-freezes. Pure.
 */
internal fun clampFrozenEstimate(
    frozen: Long?, smoothed: Long?, downloaded: Long,
): Long? = frozenEstimateTotal(frozen, smoothed, downloaded)

/**
 * 3902: [clampFrozenEstimate] plus exact-total proof. An exact total
 * (every segment a named byte range) at/above the frozen approximate
 * total replaces it and freezes exact; an exact total below the shown
 * approximate total does NOT shrink the painted total mid-download —
 * the approximate label stands until completion stamps actual bytes.
 * Pure.
 */
internal fun frozenEstimateTotal(
    frozen: Long?,
    raw: Long?,
    downloaded: Long,
    rawExact: Boolean = false,
    locked: Boolean = false,
): Long? {
    val f = frozen?.takeIf { it > 0 }
    // 3926: once locked (exact, or overflow-adopted once) the estimate
    // never grows again — re-adopting the live estimate each segment
    // made the shown size grow for the whole download.
    if (locked && f != null) return f
    // 3956: no raw estimate yet (bandwidth unknown, too little media
    // observed) must NOT freeze the total at the bytes downloaded so
    // far. The old fallback froze a tiny early total, the next append
    // overflowed it and locked that lock in — the row then painted
    // downloaded/downloaded (100%) with no ETA for the whole download,
    // or jumped when a real estimate finally replaced the stub.
    // Unknown stays unknown until a real estimate exists.
    if (raw == null || raw <= 0L) return f
    if (f == null) return raw.coerceAtLeast(downloaded)
    if (downloaded > f) return maxOf(raw, downloaded)
    if (rawExact && raw >= f) return raw
    return f
}

/** Enough evidence to freeze: 10 segments or 32 MB on disk. Pure. */
internal fun shouldFreezeEstimate(segmentsDone: Int, downloaded: Long): Boolean =
    segmentsDone >= 10 || downloaded >= 32_000_000L

/**
 * 3956 totals-jump fix: the enqueue-time size (prepare/ladder estimate)
 * can name a different print than the playlist actually served — the
 * row painted 251 MB, then jumped to 1.1 GB when downloaded bytes
 * overflowed the frozen stub (OT-8), and 1.9 GB → 8.1 GB on Eetha.
 * Before any byte moves, judge the initial estimate against the
 * manifest's own estimate (exact byte-range total, else duration ×
 * declared rate). Wild disagreement (>2.5× either way) means the
 * initial number describes another copy: the manifest estimate wins
 * from the first tick, so the painted total never jumps mid-download.
 * No manifest estimate = nothing to judge against, keep the initial.
 * Pure.
 */
internal fun sanitizedInitialEstimate(initial: Long?, manifestEstimate: Long?): Long? {
    val init = initial?.takeIf { it > 0 } ?: return manifestEstimate?.takeIf { it > 0 }
    val manifest = manifestEstimate?.takeIf { it > 0 } ?: return init
    val ratio = init.toDouble() / manifest.toDouble()
    // APK4643: the manifest estimate is THIS copy (declared rate x
    // its own duration / exact ranges); the initial is a generic
    // band-guide sheet quote (Dhurandhar 3.1 vs 4.0GB actual,
    // Stranger 744MB vs 1.4GB). Keeping the sheet number inside a
    // 0.4..2.5 band froze a wrong denominator until overflow, so
    // percent/ETA lied most of the download and pinned at 99.
    // Manifest wins unless the sheet already agrees closely.
    return if (ratio in 0.85..1.18) init else manifest
}

/** Manifest-only total estimate before bytes move: exact, else duration × rate. Pure. */
internal fun manifestEstimateBytes(
    playlist: HlsFileMediaPlaylist,
    bandwidth: Long,
    averageBandwidth: Long,
): Long? {
    HlsFilePlaylist.exactTotalBytes(playlist)?.let { return it }
    val duration = playlist.segments.sumOf { it.durationSeconds }
    if (duration <= 0) return null
    val rateBps = when {
        averageBandwidth > 0 -> averageBandwidth.toDouble()
        bandwidth > 0 -> bandwidth * 0.85
        else -> return null
    }
    return (rateBps * duration / 8.0).toLong().takeIf { it > 0 }
}

/** Container family a segment's bytes must look like. */
internal enum class HlsSegmentFamily { TS, MP4, OTHER, NONE }

internal fun hlsSegmentFamily(containerExtension: String): HlsSegmentFamily =
    when (containerExtension.lowercase()) {
        "ts", "m2ts", "mts" -> HlsSegmentFamily.TS
        "mp4", "m4s", "m4v", "m4a", "cmfv", "cmfa" -> HlsSegmentFamily.MP4
        "vtt", "srt" -> HlsSegmentFamily.NONE
        else -> HlsSegmentFamily.OTHER
    }

/**
 * Vidara corrupt-object guard (31 Dec 2026): a host answered a plain
 * segment GET (no Range requested) with HTTP 206 and
 * `Content-Range: 7901-163559/163560` — the first 7,901 bytes missing,
 * head not TS — and the old 2xx-only check accepted it, so the whole
 * download failed deterministically after the video finished. A 206
 * must prove it carries exactly what was asked for: with no Range
 * requested that is the whole object `0-(total-1)/total` (body size
 * must equal total); with a Range requested it is that exact range
 * when the header is present. A 206 with no/unparseable Content-Range
 * and no Range requested proves nothing and is refused. Pure.
 */
internal fun contentRangeProvesRequestedBytes(
    code: Int,
    contentRange: String?,
    range: LongRange?,
    bodySize: Long,
): Boolean {
    if (code != 206) return true
    val match = contentRange?.trim()?.let {
        Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)
            .matchEntire(it)
    }
    if (match == null) return range != null
    val start = match.groupValues[1].toLongOrNull() ?: return false
    val end = match.groupValues[2].toLongOrNull() ?: return false
    val total = match.groupValues[3].toLongOrNull()
    if (end < start || bodySize != end - start + 1) return false
    return if (range == null) {
        start == 0L && (total == null || (total > 0L && end == total - 1))
    } else {
        start == range.first && end == range.last
    }
}

/**
 * 3956 OT-8 integrity: a segment answered 200 with an HTML/JSON error
 * page, or bytes of the wrong container, used to be appended blindly —
 * the head sniff passed (first segment fine), the length matched the
 * written count trivially, and the row landed READY but unplayable
 * offline and online, with no seek/audio/CC. Judge every segment
 * before it is appended: text error pages never pass; a real TS
 * segment is 188-byte packets starting with the 0x47 sync byte; a
 * real fMP4 segment opens with a known box type. Short/unknown
 * shapes pass (only proven-wrong bytes are refused). Pure.
 */
internal fun segmentBytesLookLikeMedia(
    bytes: ByteArray,
    family: HlsSegmentFamily,
    durationSeconds: Double = 0.0,
): Boolean {
    if (bytes.isEmpty()) return false
    if (family == HlsSegmentFamily.NONE) return true
    val head = bytes.copyOf(minOf(bytes.size, 64))
        .toString(Charsets.UTF_8)
        .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    if (head.startsWith("<") || head.startsWith("#EXTM3U") || head.startsWith("{")) {
        return false
    }
    return when (family) {
        HlsSegmentFamily.TS ->
            // Vidara 31 Dec 2026: 1-byte answers for 10s audio
            // segments passed the old `< 188` pass and would land
            // READY with holes. A >1s TS segment holds at least one
            // whole 188-byte packet; smaller is proven corrupt.
            // Short/unknown-duration shapes keep the old pass.
            if (durationSeconds > 1.0 && bytes.size < 188) {
                false
            } else {
                bytes.size < 188 ||
                    (bytes[0] == 0x47.toByte() &&
                        (bytes.size < 376 || bytes[188] == 0x47.toByte()))
            }
        HlsSegmentFamily.MP4 -> {
            if (bytes.size < 8) {
                true
            } else {
                val box = bytes.copyOfRange(4, 8).toString(Charsets.ISO_8859_1)
                box in MP4_SEGMENT_BOXES
            }
        }
        else -> true
    }
}

private val MP4_SEGMENT_BOXES = setOf(
    "styp", "moof", "free", "skip", "sidx", "moov", "mdat", "emsg", "prft", "ftyp",
)


/** 3902: sidecar extension from its segment type; audio fMP4 is .m4a. */
internal fun sidecarExtension(
    playlist: HlsFileMediaPlaylist,
    rendition: HlsMediaRendition,
): String {
    val ext = HlsFilePlaylist.containerExtension(playlist)
    return when {
        rendition.isSubtitles -> if (ext == "srt") "srt" else "vtt"
        ext == "mp4" -> "m4a"
        else -> ext
    }
}

/** 3902: sidecar name beside the video stem: `Title.audio.m4a`, `Title.en.vtt`. */
internal fun sidecarFileName(
    stem: String?,
    rendition: HlsMediaRendition,
    extension: String,
): String {
    val cleanStem = stem?.trim()?.takeIf { it.isNotEmpty() } ?: "video"
    val tag = when {
        rendition.isAudio -> listOfNotNull("audio", rendition.language).joinToString(".")
        else -> rendition.language ?: "subtitles"
    }.replace(Regex("[^A-Za-z0-9._-]"), "_")
    return "$cleanStem.$tag.$extension"
}

// Pairing invariant: a subtitle sidecar is only PUBLISHED (its
// provider sink opened, which is what records a name and URI pair
// in the ledger) once every segment landed and the file is
// non-empty. A failed subtitle therefore never opens a sink, so
// published URIs can never shift against the kept names. To do
// that its bytes buffer in memory first; this cap bounds the
// buffer. Real subtitle files are far below it, and one that
// somehow exceeds it is skipped like any failed subtitle instead
// of streaming into a sink that might later be dropped.
internal const val SUBTITLE_SIDECAR_BUFFER_MAX_BYTES: Long = 16L * 1024L * 1024L

// Two kept renditions can name the same file (same language from
// two groups, or a repeated subtitle). The second must not
// truncate the first through the provider: insert a counter
// after the first name segment, which keeps the language marker
// segments at the end where the offline classifier reads them
// (Title.2.en.vtt still reads English, Title.2.audio.hi.m4a
// still reads Hindi audio). Pure.
internal fun uniqueSidecarFileName(fileName: String, used: Set<String>): String {
    if (fileName !in used) return fileName
    val firstDot = fileName.indexOf('.')
    var counter = 2
    while (true) {
        val candidate = if (firstDot > 0) {
            fileName.substring(0, firstDot) + "." + counter +
                fileName.substring(firstDot)
        } else {
            counter.toString() + "." + fileName
        }
        if (candidate !in used) return candidate
        counter++
    }
}

internal fun sidecarMimeType(rendition: HlsMediaRendition, extension: String): String = when {
    rendition.isSubtitles && extension == "vtt" -> "text/vtt"
    rendition.isSubtitles -> "application/x-subrip"
    extension == "m4a" -> "audio/mp4"
    extension == "aac" -> "audio/aac"
    extension == "mp3" -> "audio/mpeg"
    extension == "ts" -> "video/mp2t"
    else -> "application/octet-stream"
}

/**
 * 3902: concatenated WebVTT segments repeat the `WEBVTT` header (and
 * X-TIMESTAMP-MAP) per segment — players reject the repeats mid-file.
 * Keep the first segment's header, strip later headers/maps. Pure.
 */
internal fun stripVttSegmentHeader(bytes: ByteArray, first: Boolean): ByteArray {
    val text = bytes.toString(Charsets.UTF_8)
    if (!text.startsWith("WEBVTT")) return bytes
    val lines = text.lines()
    val bodyStart = lines.indexOfFirst { it.isBlank() }
    if (bodyStart < 0) return if (first) bytes else ByteArray(0)
    val body = lines.drop(bodyStart + 1)
        .filterNot { it.startsWith("X-TIMESTAMP-MAP") }
        .joinToString("\n")
    val out = if (first) {
        val header = lines.take(bodyStart)
            .filterNot { it.startsWith("X-TIMESTAMP-MAP") }
            .joinToString("\n")
        "$header\n\n$body"
    } else {
        body
    }
    return out.toByteArray(Charsets.UTF_8)
}

/**
 * Local HLS package plan for one media playlist: deterministic
 * segment/init/key file names and the playlist entries that name
 * them. Deterministic names are the resume proof — a resumed
 * drive recomputes the same names and verifies the same files
 * the checkpoint counted. Pure.
 */
internal data class HlsPackagePlan(
    val entries: List<LocalHlsSegmentEntry>,
    val segmentNames: List<String>,
    /** Init identity (uri + range) -> package init file name. */
    val initNames: Map<String, String>,
    /** Key URI -> package key file name. */
    val keyNames: Map<String, String>,
)

internal fun hlsPackageInitIdentity(segment: HlsFileSegment): String? =
    segment.initSegmentUri?.let { uri ->
        uri + "|" + (segment.initByteRange?.length ?: "") +
            "@" + (segment.initByteRange?.offset ?: "")
    }

internal fun hlsPackageSegmentExtension(
    segment: HlsFileSegment,
    fallback: String,
): String {
    val ext = segment.uri.substringBefore('?').substringBefore('#')
        .substringAfterLast('.', "").lowercase()
    return when (ext) {
        "ts", "m2ts", "mts", "m4s", "mp4", "m4v", "cmfv", "cmfa",
        "aac", "mp3", "vtt", "srt" -> ext
        else -> fallback
    }
}

internal fun hlsPackagePlan(
    playlist: HlsFileMediaPlaylist,
    prefix: String,
    fallbackExtension: String,
): HlsPackagePlan {
    val initNames = LinkedHashMap<String, String>()
    val keyNames = LinkedHashMap<String, String>()
    val segmentNames = ArrayList<String>()
    val entries = playlist.segments.map { segment ->
        val name = localHlsSegmentFileName(
            prefix, segment.index,
            hlsPackageSegmentExtension(segment, fallbackExtension),
        )
        segmentNames += name
        val initName = hlsPackageInitIdentity(segment)?.let { identity ->
            initNames.getOrPut(identity) {
                localHlsInitFileName(prefix, initNames.size)
            }
        }
        val key = segment.key?.takeIf {
            it.method.equals("AES-128", ignoreCase = true) && it.uri != null
        }
        val keyName = key?.uri?.let { uri ->
            keyNames.getOrPut(uri) { localHlsKeyFileName(prefix, keyNames.size) }
        }
        val ivHex = key?.let {
            it.ivHex ?: ("0x" + HlsFileDownloader.sequenceIv(
                playlist.mediaSequence.toLong() + segment.index,
            ).joinToString("") { byte -> "%02x".format(byte) })
        }
        LocalHlsSegmentEntry(
            fileName = name,
            durationSeconds = segment.durationSeconds,
            discontinuity = segment.discontinuity,
            initFileName = initName,
            keyFileName = keyName,
            keyIvHex = ivHex,
        )
    }
    return HlsPackagePlan(entries, segmentNames, initNames, keyNames)
}

/**
 * Bytes a package resume checkpoint must prove on disk: segment
 * files before [nextSegmentIndex] plus the init files those
 * segments need (and the first init alone when the checkpoint
 * stopped after it, before segment 0). Null when any named file
 * is missing/empty — the caller restarts instead of splicing.
 * Key files are not counted: the checkpoint counts media bytes.
 * Pure given the length lookup.
 */
internal fun hlsPackageResumeBytes(
    plan: HlsPackagePlan,
    nextSegmentIndex: Int,
    checkpointBytes: Long,
    fileLength: (String) -> Long,
): Long? {
    var total = 0L
    for (index in 0 until nextSegmentIndex) {
        val length = fileLength(plan.segmentNames[index])
        if (length <= 0L) return null
        total += length
    }
    val initNames = plan.entries.take(nextSegmentIndex)
        .mapNotNull { it.initFileName }.distinct().toMutableList()
    if (nextSegmentIndex == 0 && checkpointBytes > 0L) {
        plan.entries.firstOrNull()?.initFileName?.let { initNames += it }
    }
    for (name in initNames.distinct()) {
        val length = fileLength(name)
        if (length <= 0L) return null
        total += length
    }
    return total
}


class HlsFileDownloader(
    private val fetcher: HlsFileFetcher,
    private val headersProvider: HlsFileHeadersProvider,
    /** Lane3: segment window shrinks when titles download in parallel. */
    private val segmentWindow: Int = HLS_SEGMENT_WINDOW,
    /** Free bytes on the download volume, null when unknown. Checked
     *  before every append so an unknown-total stream stops with a
     *  storage failure instead of filling the phone. */
    private val availableBytes: () -> Long? = { null },
    /** 1531: 429 wait shape, injectable so tests never really sleep. */
    private val rateLimitBackoffMs: (attempt: Int) -> Long = ::hlsRateLimitBackoffMs,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    // 1531 (videst Walking Tall): a host 429 mid-download used to
    // kill the whole download in seconds — segment retry waited
    // 400/800ms, the 6-wide window kept asking in parallel, and
    // playlist/key fetches never retried a 429 at all. A 429 means
    // "slow down", not "die": every fetch in this drive waits on
    // one shared cooldown gate, and the window shrinks to 1 for
    // the rest of the drive so the host sees one ask at a time.
    @Volatile
    private var rateLimitedUntilMs: Long = 0L

    @Volatile
    private var rateLimitedWindowCap: Int = Int.MAX_VALUE

    private fun noteRateLimited(attempt: Int) {
        val until = clockMs() + rateLimitBackoffMs(attempt)
        if (until > rateLimitedUntilMs) rateLimitedUntilMs = until
        rateLimitedWindowCap = 1
    }

    private suspend fun awaitRateLimitGate() {
        while (true) {
            val waitMs = rateLimitedUntilMs - clockMs()
            if (waitMs <= 0L) return
            sleeper(waitMs)
        }
    }

    /**
     * Run one transfer. [resume] is the stored checkpoint when this download already has
     * bytes on disk, null for a fresh start. Progress fires after the init segment and
     * after every segment, so the caller can persist the checkpoint and paint real
     * progress. Cancellation throws [kotlinx.coroutines.CancellationException] — the
     * checkpoint the last progress tick saved is what the next run resumes from.
     */
    suspend fun download(
        playlistUrl: String,
        sink: HlsFileSink,
        resume: HlsFileCheckpoint?,
        band: String? = null,
        initialEstimatedTotalBytes: Long? = null,
        // 3902: separate audio/subtitle renditions save as sidecar
        // files named from this stem; without a provider such a save
        // refuses instead of silently dropping audio/subtitles.
        sidecarStem: String? = null,
        sidecarProvider: HlsSidecarSinkProvider? = null,
        // Selected-track plumbing: the audio and subtitle languages
        // the viewer had picked for playback, when the caller knows
        // them. They outrank the manifest DEFAULT in rendition
        // choice; null keeps the previous default-first choice.
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
        // Local HLS package mode: segments/init/keys/renditions
        // land as separate local files with local playlists
        // instead of one merged file. Null keeps the legacy
        // merged-file transfer (old partials finish that way and
        // are wrap-repaired at completion).
        packageSink: HlsPackageSink? = null,
        onProgress: (HlsFileProgress) -> Unit,
    ): HlsFileOutcome {
        val media = loadMediaPlaylist(
            playlistUrl, band, sidecarProvider != null || packageSink != null,
            selectedAudioLanguage, selectedSubtitleLanguage,
        )
        when (media) {
            is MediaLoad.Failed -> return HlsFileOutcome.Failed(media.reason, media.errorKind)
            is MediaLoad.Refused -> return HlsFileOutcome.Refused(media.reason, media.errorKind)
            is MediaLoad.Loaded -> {
                val playlist = media.playlist
                if (!playlist.isVod) {
                    return HlsFileOutcome.Refused(
                        "Live TV can't be saved as a download.",
                        DeviceDownloadErrorKind.NOT_VOD,
                    )
                }
                if (playlist.segments.isEmpty()) {
                    return HlsFileOutcome.Refused(
                        "This copy has no video in it. Try another copy.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
                if (playlist.segments.size > HLS_FILE_MAX_SEGMENTS) {
                    return HlsFileOutcome.Refused(
                        "This copy is too large to save. Try another copy.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
                // 3902: separate renditions are part of the save plan
                // from the start — never discovered missing at the end.
                val renditions = media.renditions
                if (renditions.isNotEmpty() && sidecarProvider == null &&
                    packageSink == null
                ) {
                    val what = renditions.joinToString(" and ") {
                        if (it.isAudio) "separate sound" else "separate subtitles"
                    }
                    return HlsFileOutcome.Refused(
                        "This copy has $what that cannot be saved as a download here. Watch it in the app instead.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
                val signature = HlsFilePlaylist.playlistSignature(media.finalUrl, media.text)
                val containerExtensionEarly = HlsFilePlaylist.containerExtension(playlist)
                val videoPackagePlan = if (packageSink != null) {
                    hlsPackagePlan(playlist, "", containerExtensionEarly)
                } else {
                    null
                }
                val startIndex: Int
                var downloaded: Long
                if (resume != null) {
                    val onDiskBytes = if (packageSink != null && videoPackagePlan != null) {
                        hlsPackageResumeBytes(
                            videoPackagePlan, resume.nextSegmentIndex,
                            resume.downloadedBytes,
                        ) { packageSink.fileLength(it) }
                    } else {
                        sink.length()
                    }
                    if (resume.signature != signature ||
                        resume.nextSegmentIndex !in 0..playlist.segments.size ||
                        onDiskBytes == null || onDiskBytes != resume.downloadedBytes
                    ) {
                        return HlsFileOutcome.StaleResume
                    }
                    startIndex = resume.nextSegmentIndex
                    downloaded = resume.downloadedBytes
                } else {
                    if (packageSink == null && sink.length() != 0L) {
                        return HlsFileOutcome.StaleResume
                    }
                    startIndex = 0
                    downloaded = 0L
                }
                // Fetch each rendition playlist up front: its exact
                // byte-range total (when proven) joins the frozen
                // total, and a dead rendition fails before video bytes
                // move under a complete-looking plan.
                val sidecarPlans = ArrayList<SidecarPlan>()
                // Vidara: other AUDIO-group renditions, consumed when
                // the chosen audio proves corrupt (probe below, or
                // package-mode segment phase). The kept sidecar then
                // honestly names the fallback language.
                val audioFallbackQueue = ArrayDeque(media.audioFallbacks)
                val renditionQueue = ArrayDeque(renditions)
                renditionLoop@ while (renditionQueue.isNotEmpty()) {
                    val rendition = renditionQueue.removeFirst()
                    val renditionUrl = HlsAheadBuffer.resolveUrl(media.finalUrl, rendition.uri!!)
                    // 1531: sidecar playlist 429 waits out the
                    // shared cooldown like every other leg.
                    var sidecarRateLimitAttempt = 0
                    var fetched: HlsFileTextFetch
                    while (true) {
                        awaitRateLimitGate()
                        fetched = try {
                            fetcher.fetchText(renditionUrl, headersProvider.headersFor(renditionUrl))
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: IOException) {
                            // APK4643 lane C: subtitle sidecars are
                            // best-effort — a dead subtitle playlist
                            // never blocks the video. Audio is the
                            // sound itself, so it still fails honest.
                            if (!rendition.isAudio) continue@renditionLoop
                            return HlsFileOutcome.Failed(
                                "Internet stopped while downloading this video's sound.",
                                DeviceDownloadErrorKind.TRANSFER_FAILED,
                            )
                        }
                        if (fetched.code != 429 ||
                            ++sidecarRateLimitAttempt > HLS_RATE_LIMIT_MAX_RETRIES
                        ) {
                            break
                        }
                        noteRateLimited(sidecarRateLimitAttempt)
                    }
                    if (!httpOk(fetched.code)) {
                        if (!rendition.isAudio) continue
                        return HlsFileOutcome.Failed(
                            "This video's sound could not be downloaded right now. Try another copy.",
                            hlsHttpErrorKind(fetched.code),
                        )
                    }
                    val renditionPlaylist = HlsFilePlaylist.parseMediaPlaylist(fetched.text)
                    if (!renditionPlaylist.isVod || renditionPlaylist.segments.isEmpty() ||
                        renditionPlaylist.segments.size > HLS_FILE_MAX_SEGMENTS
                    ) {
                        if (!rendition.isAudio) continue
                        return HlsFileOutcome.Refused(
                            "This video's sound cannot be saved as a download.",
                            DeviceDownloadErrorKind.INCOMPLETE_FILE,
                        )
                    }
                    val plan = SidecarPlan(rendition, fetched.finalUrl, renditionPlaylist)
                    if (rendition.isAudio && audioPlanProvenCorrupt(plan)) {
                        if (audioFallbackQueue.isNotEmpty()) {
                            renditionQueue.addFirst(audioFallbackQueue.removeFirst())
                            continue@renditionLoop
                        }
                        return HlsFileOutcome.Failed(
                            "This video's sound is damaged in this copy. Try another copy.",
                            DeviceDownloadErrorKind.TRANSFER_FAILED,
                            corrupt = true,
                        )
                    }
                    sidecarPlans += plan
                }
                val containerExtension = HlsFilePlaylist.containerExtension(playlist)
                val container =
                    if (containerExtension == "mp4") HlsFileContainer.MP4 else HlsFileContainer.TS
                // 3902 frozen total: first proven/approximate total is
                // THE denominator (see frozenEstimateTotal). 3956: an
                // initial estimate the manifest itself contradicts by
                // >2.5× names another print — drop it before bytes
                // move instead of jumping mid-download on overflow.
                // APK4643: sidecar bytes are part of the total from
                // the first tick. They used to join only as they
                // downloaded (after the video), so percent pinned
                // at 99 for the whole sidecar phase.
                val sidecarEstimateTotal = sidecarPlans.sumOf { sidecarEstimateBytes(it) }
                var frozenEstimate = sanitizedInitialEstimate(
                    initialEstimatedTotalBytes,
                    manifestEstimateBytes(playlist, media.bandwidth, media.averageBandwidth),
                )?.plus(sidecarEstimateTotal)
                var estimateLocked = false
                var sidecarDownloaded = 0L
                // Fetched bytes per not-yet-appended segment index.
                // Display progress = appended + in-flight, so a slow
                // head segment never stalls the row while later
                // segments are already on the wire.
                val inFlightBySegment = HashMap<Int, Long>()
                // Window fetches report concurrently; progress emit
                // (frozen estimate + caller checkpoint/usage) is
                // single-writer under this lock.
                val progressLock = Any()
                fun inFlightTotal(): Long = synchronized(inFlightBySegment) {
                    inFlightBySegment.values.sum()
                }
                fun emit(progress: HlsFileProgress) {
                    // Frozen denominator judges DURABLE (appended)
                    // bytes only: in-flight fetched bytes must never
                    // freeze/lock the estimate at a partial sum.
                    val durable = progress.bytesDownloaded - progress.inFlightBytes
                    val overflow = frozenEstimate != null &&
                        durable > (frozenEstimate ?: 0L)
                    val rawEstimate = progress.estimatedTotalBytes
                        ?.takeIf { progress.inFlightBytes == 0L || it > progress.bytesDownloaded }
                    val clamped = frozenEstimateTotal(
                        frozenEstimate,
                        rawEstimate,
                        durable,
                        progress.totalExact,
                        locked = estimateLocked,
                    )
                    if (clamped != null) frozenEstimate = clamped
                    // 3956: overflow with no real estimate must not
                    // lock — there is nothing proven to lock onto.
                    if ((overflow && rawEstimate != null) || progress.totalExact) {
                        estimateLocked = true
                    }
                    // Never shrink the painted total: sidecar phase
                    // still reports video segmentsDone == total, so
                    // no completion shortcut here — markReady stamps
                    // actual bytes at the end.
                    val shownTotal = clamped?.let {
                        maxOf(it, progress.bytesDownloaded)
                    }
                    onProgress(
                        progress.copy(
                            estimatedTotalBytes = shownTotal,
                            totalExact = progress.totalExact &&
                                shownTotal != null && shownTotal == progress.estimatedTotalBytes,
                        ),
                    )
                }
                fun emitProgress(segmentsDone: Int) = synchronized(progressLock) {
                    val base = progress(
                        signature, playlist, segmentsDone, downloaded,
                        media.bandwidth, media.averageBandwidth,
                        sidecarPlans, sidecarDownloaded,
                    )
                    val inFlight = inFlightTotal()
                    emit(
                        base.copy(
                            bytesDownloaded = base.bytesDownloaded + inFlight,
                            estimatedTotalBytes = base.estimatedTotalBytes?.let {
                                maxOf(it, base.bytesDownloaded + inFlight)
                            },
                            inFlightBytes = inFlight,
                        ),
                    )
                }
                // Perf lane D: fetched-chunk reports arrive per
                // 256 KB from up to 6 window fetchers, and every one
                // used to emit progress under progressLock —
                // progress() re-sums playlist durations/exact bytes
                // (O(segments)) and the service callback runs, all
                // serializing the fetchers behind the lock. The
                // in-flight map still updates per chunk; the emit
                // rides a 200 ms cadence (the service paints at
                // 250 ms anyway). Segment appends emit directly
                // through emitProgress, so checkpoints never wait
                // for this throttle, and a fetched==0 reset (retry
                // start) emits at once so in-flight never overstates.
                var lastFetchedEmitMs = 0L
                fun noteFetched(segmentKey: Int, fetched: Long, segmentsDone: Int) {
                    synchronized(progressLock) {
                    synchronized(inFlightBySegment) {
                        if (fetched > 0L) inFlightBySegment[segmentKey] = fetched
                        else inFlightBySegment.remove(segmentKey)
                    }
                    val nowMs = clockMs()
                    if (fetched == 0L ||
                        nowMs - lastFetchedEmitMs >= FETCHED_EMIT_INTERVAL_MS
                    ) {
                        lastFetchedEmitMs = nowMs
                        emitProgress(segmentsDone)
                    }
                    }
                }
                // Init segments: every distinct EXT-X-MAP in force
                // (a MAP can change mid-playlist — the merged file
                // used to keep only one init and land unparseable).
                // Prefetch the ones still owed; each is written /
                // appended at its first segment boundary and counted
                // then, so the checkpoint byte count always names
                // exactly the init+segment files on disk.
                val owedInitIdentities = playlist.segments
                    .filter { it.index >= startIndex }
                    .mapNotNull { hlsPackageInitIdentity(it) }
                    .distinct()
                    .filter { identity ->
                        // Resume already holds inits of appended
                        // segments; an init-only checkpoint (0
                        // segments, bytes > 0) holds the first init.
                        val firstUse = playlist.segments.first {
                            hlsPackageInitIdentity(it) == identity
                        }.index
                        firstUse >= startIndex &&
                            !(startIndex == 0 && downloaded > 0L && firstUse == 0)
                    }
                if (owedInitIdentities.size > HLS_FILE_MAX_DISTINCT_INITS) {
                    return HlsFileOutcome.Refused(
                        "This copy cannot be saved as a download. Try another copy.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
                val prefetchedInits = HashMap<String, ByteArray>()
                for (identity in owedInitIdentities) {
                    val firstSegment = playlist.segments.first {
                        hlsPackageInitIdentity(it) == identity
                    }
                    val initUrl = HlsAheadBuffer.resolveUrl(
                        media.finalUrl, firstSegment.initSegmentUri!!,
                    )
                    val initRange = firstSegment.initByteRange?.let { br ->
                        val start = br.offset ?: 0L
                        start..(start + br.length - 1)
                    }
                    when (val init = fetchSegmentBytes(
                        initUrl, initRange,
                        validate = { bytes ->
                            segmentBytesLookLikeMedia(bytes, HlsSegmentFamily.MP4)
                        },
                    )) {
                        is SegmentBytes.Failed ->
                            return HlsFileOutcome.Failed(
                                init.reason, init.errorKind, init.corrupt,
                            )
                        is SegmentBytes.Bytes -> {
                            if (init.bytes.size.toLong() > HLS_FILE_INIT_MAX_BYTES ||
                                !segmentBytesLookLikeMedia(init.bytes, HlsSegmentFamily.MP4)
                            ) {
                                return HlsFileOutcome.Failed(
                                    "This copy is not a video file. Try another copy.",
                                    DeviceDownloadErrorKind.TRANSFER_FAILED,
                                )
                            }
                            prefetchedInits[identity] = init.bytes
                        }
                    }
                }
                // Init-only checkpoint shape, preserved: a fresh
                // drive writes the first init before segment 0 and
                // checkpoints it, exactly as the merged path did.
                if (downloaded == 0L && playlist.segments.isNotEmpty()) {
                    val firstIdentity = hlsPackageInitIdentity(playlist.segments.first())
                    val firstInit = firstIdentity?.let { prefetchedInits[it] }
                    if (firstIdentity != null && firstInit != null) {
                        if (packageSink != null && videoPackagePlan != null) {
                            packageSink.writeFile(
                                videoPackagePlan.initNames.getValue(firstIdentity),
                                firstInit,
                            )
                        } else {
                            sink.append(firstInit)
                        }
                        downloaded += firstInit.size
                        prefetchedInits.remove(firstIdentity)
                        emitProgress(0)
                    }
                }
                val keyCache = HashMap<String, ByteArray>()
                var appendedSegments = startIndex
                fun writeVideoPlaylist(endList: Boolean) {
                    if (packageSink == null || videoPackagePlan == null) return
                    packageSink.writeFile(
                        HLS_PACKAGE_VIDEO,
                        buildLocalMediaPlaylist(
                            videoPackagePlan.entries.take(appendedSegments),
                            endList = endList,
                        ).toByteArray(Charsets.UTF_8),
                    )
                }
                writeVideoPlaylist(endList = false)
                val diskGuard: (Long) -> HlsFileOutcome.Failed? = { nextBytes ->
                    if (hlsDiskAllowsAppend(
                            downloaded + sidecarDownloaded, nextBytes,
                            runCatching { availableBytes() }.getOrNull(),
                        )
                    ) {
                        null
                    } else {
                        HlsFileOutcome.Failed(
                            "Not enough free space to save this video. Free up space and tap Continue.",
                            DeviceDownloadErrorKind.TRANSFER_FAILED,
                        )
                    }
                }
                val mainFailed = downloadSegmentsOrdered(
                    playlist.segments.filter { it.index >= startIndex },
                    media.finalUrl, playlist.mediaSequence, keyCache,
                    family = hlsSegmentFamily(containerExtension),
                    onFetched = { segment, fetched ->
                        noteFetched(segment.index, fetched, appendedSegments)
                    },
                    beforeAppend = diskGuard,
                ) { segment, decrypted ->
                    synchronized(inFlightBySegment) { inFlightBySegment.remove(segment.index) }
                    // MAP change at this segment: its init lands
                    // first (package file / merged append).
                    val identity = hlsPackageInitIdentity(segment)
                    val initBytes = identity?.let { prefetchedInits.remove(it) }
                    if (identity != null && initBytes != null) {
                        if (packageSink != null && videoPackagePlan != null) {
                            packageSink.writeFile(
                                videoPackagePlan.initNames.getValue(identity),
                                initBytes,
                            )
                        } else {
                            sink.append(initBytes)
                        }
                        downloaded += initBytes.size
                    }
                    if (packageSink != null && videoPackagePlan != null) {
                        // Key file beside the segments it decrypts,
                        // written once per key rotation.
                        val keyUri = segment.key?.uri
                        val keyName = keyUri?.let { videoPackagePlan.keyNames[it] }
                        if (keyName != null && decrypted.keyBytes != null &&
                            packageSink.fileLength(keyName) <= 0L
                        ) {
                            packageSink.writeFile(keyName, decrypted.keyBytes)
                        }
                        packageSink.writeFile(
                            videoPackagePlan.segmentNames[segment.index],
                            decrypted.storedBytes,
                        )
                        downloaded += decrypted.storedBytes.size
                    } else {
                        sink.append(decrypted.bytes)
                        downloaded += decrypted.bytes.size
                    }
                    appendedSegments = segment.index + 1
                    // Package playlist rewrite is O(segments) disk
                    // work; every segment made it O(n^2). The byte
                    // checkpoint is the resume proof, so a rewrite
                    // every 16 segments (and at the end) is enough.
                    if (appendedSegments % 16 == 0) {
                        writeVideoPlaylist(endList = false)
                    }
                    emitProgress(segment.index + 1)
                }
                if (mainFailed != null) return mainFailed
                writeVideoPlaylist(endList = true)
                // 3902: sidecars after the video. A retry redoes them
                // from zero (provider truncates); the video checkpoint
                // already names every segment done, so no video byte
                // is fetched twice.
                val sidecars = ArrayList<HlsSidecarFile>()
                val keptSidecarPlans = ArrayList<SidecarPlan>()
                // Names already published through the provider, in
                // publish order. Outcome sidecars and published
                // sinks are built from this same kept sequence, so
                // a name and its URI always pair by index.
                val publishedSidecarNames = HashSet<String>()
                var sidecarKeptBytes = 0L
                // Package mode: kept renditions become EXT-X-MEDIA
                // entries in the local master playlist.
                val keptRenditionEntries = ArrayList<LocalHlsRenditionEntry>()
                val usedRenditionPrefixes = HashSet<String>()
                val sidecarQueue = ArrayDeque(sidecarPlans)
                sidecarLoop@ while (sidecarQueue.isNotEmpty()) {
                    val plan = sidecarQueue.removeFirst()
                    val rendition = plan.rendition
                    val ext = sidecarExtension(plan.playlist, rendition)
                    val baseFileName = sidecarFileName(sidecarStem, rendition, ext)
                    val mime = sidecarMimeType(rendition, ext)
                    // Publish only kept: subtitles buffer until the
                    // whole rendition landed (see the buffer cap
                    // note), so a dropped subtitle never opens a
                    // sink. Audio streams straight to its sink --
                    // an audio failure aborts the whole save, so
                    // nothing publishes beside a failed audio.
                    val subtitleBuffer = if (rendition.isSubtitles && packageSink == null) {
                        java.io.ByteArrayOutputStream()
                    } else {
                        null
                    }
                    var subtitleTooLarge = false
                    var publishedFileName: String? = null
                    val sidecarSink = if (packageSink == null && subtitleBuffer == null) {
                        val name = uniqueSidecarFileName(
                            baseFileName, publishedSidecarNames,
                        )
                        publishedSidecarNames += name
                        publishedFileName = name
                        sidecarProvider!!.open(name, mime)
                    } else {
                        null
                    }
                    var sidecarBytes = 0L
                    fun appendSidecar(bytes: ByteArray) {
                        if (subtitleBuffer != null) {
                            if (subtitleBuffer.size().toLong() + bytes.size >
                                SUBTITLE_SIDECAR_BUFFER_MAX_BYTES
                            ) {
                                subtitleTooLarge = true
                                subtitleBuffer.reset()
                            } else if (!subtitleTooLarge) {
                                subtitleBuffer.write(bytes)
                            }
                        } else if (sidecarSink != null) {
                            sidecarSink.append(bytes)
                        }
                        sidecarBytes += bytes.size
                        sidecarDownloaded += bytes.size
                        emitProgress(playlist.segments.size)
                    }
                    val renditionPlaylist = plan.playlist
                    // Package rendition identity: deterministic
                    // prefix/playlist names, unique per rendition.
                    val renditionPrefix = if (packageSink != null) {
                        val base = if (rendition.isAudio) {
                            "audio-"
                        } else {
                            "sub-" + (rendition.language ?: "und")
                                .replace(Regex("[^A-Za-z0-9._-]"), "_") + "-"
                        }
                        var candidate = base
                        var counter = 2
                        while (candidate in usedRenditionPrefixes) {
                            candidate = base.removeSuffix("-") + counter + "-"
                            counter++
                        }
                        usedRenditionPrefixes += candidate
                        candidate
                    } else {
                        ""
                    }
                    val renditionPlaylistName =
                        renditionPrefix.removeSuffix("-") + ".m3u8"
                    val renditionPackagePlan = if (packageSink != null) {
                        hlsPackagePlan(
                            renditionPlaylist, renditionPrefix,
                            HlsFilePlaylist.containerExtension(renditionPlaylist),
                        )
                    } else {
                        null
                    }
                    var renditionAppended = 0
                    fun writeRenditionPlaylist(endList: Boolean) {
                        if (packageSink == null || renditionPackagePlan == null) return
                        packageSink.writeFile(
                            renditionPlaylistName,
                            buildLocalMediaPlaylist(
                                renditionPackagePlan.entries.take(renditionAppended),
                                endList = endList,
                            ).toByteArray(Charsets.UTF_8),
                        )
                    }
                    // Every distinct rendition init, prefetched;
                    // written/appended at its segment boundary.
                    val renditionInits = HashMap<String, ByteArray>()
                    var sidecarFailed = false
                    var sidecarInitFailure: HlsFileOutcome.Failed? = null
                    val renditionInitIdentities = renditionPlaylist.segments
                        .mapNotNull { hlsPackageInitIdentity(it) }.distinct()
                    if (renditionInitIdentities.size > HLS_FILE_MAX_DISTINCT_INITS) {
                        if (rendition.isAudio) {
                            return HlsFileOutcome.Refused(
                                "This video's sound cannot be saved as a download.",
                                DeviceDownloadErrorKind.INCOMPLETE_FILE,
                            )
                        }
                        continue
                    }
                    for (identity in renditionInitIdentities) {
                        val firstSegment = renditionPlaylist.segments.first {
                            hlsPackageInitIdentity(it) == identity
                        }
                        val initUrl = HlsAheadBuffer.resolveUrl(
                            plan.finalUrl, firstSegment.initSegmentUri!!,
                        )
                        val initRange = firstSegment.initByteRange?.let { br ->
                            val start = br.offset ?: 0L
                            start..(start + br.length - 1)
                        }
                        when (val init = fetchSegmentBytes(initUrl, initRange)) {
                            is SegmentBytes.Failed -> {
                                if (rendition.isAudio) {
                                    sidecarInitFailure = HlsFileOutcome.Failed(
                                        init.reason, init.errorKind, init.corrupt,
                                    )
                                }
                                sidecarFailed = true
                            }
                            is SegmentBytes.Bytes -> {
                                if (init.bytes.size.toLong() > HLS_FILE_INIT_MAX_BYTES ||
                                    (!rendition.isSubtitles &&
                                        !segmentBytesLookLikeMedia(init.bytes, HlsSegmentFamily.MP4))
                                ) {
                                    if (rendition.isAudio) {
                                        sidecarInitFailure = HlsFileOutcome.Failed(
                                            "This video's sound could not be saved. Try another copy.",
                                            DeviceDownloadErrorKind.TRANSFER_FAILED,
                                            corrupt = true,
                                        )
                                    }
                                    sidecarFailed = true
                                } else {
                                    renditionInits[identity] = init.bytes
                                }
                            }
                        }
                        if (sidecarFailed) break
                    }
                    val sideFailed = if (sidecarFailed) {
                        sidecarInitFailure ?: HlsFileOutcome.Failed(
                            "sidecar skipped", DeviceDownloadErrorKind.TRANSFER_FAILED,
                        )
                    } else downloadSegmentsOrdered(
                        renditionPlaylist.segments,
                        plan.finalUrl, renditionPlaylist.mediaSequence, keyCache,
                        family = if (rendition.isSubtitles) {
                            HlsSegmentFamily.NONE
                        } else {
                            hlsSegmentFamily(ext)
                        },
                        onFetched = { segment, fetched ->
                            noteFetched(
                                1_000_000 + segment.index, fetched,
                                playlist.segments.size,
                            )
                        },
                        beforeAppend = diskGuard,
                    ) { segment, decrypted ->
                        synchronized(inFlightBySegment) {
                            inFlightBySegment.remove(1_000_000 + segment.index)
                        }
                        val identity = hlsPackageInitIdentity(segment)
                        val initBytes = identity?.let { renditionInits.remove(it) }
                        if (packageSink != null && renditionPackagePlan != null) {
                            if (identity != null && initBytes != null) {
                                packageSink.writeFile(
                                    renditionPackagePlan.initNames.getValue(identity),
                                    initBytes,
                                )
                                sidecarBytes += initBytes.size
                                sidecarDownloaded += initBytes.size
                            }
                            val keyName = segment.key?.uri?.let {
                                renditionPackagePlan.keyNames[it]
                            }
                            if (keyName != null && decrypted.keyBytes != null &&
                                packageSink.fileLength(keyName) <= 0L
                            ) {
                                packageSink.writeFile(keyName, decrypted.keyBytes)
                            }
                            packageSink.writeFile(
                                renditionPackagePlan.segmentNames[segment.index],
                                decrypted.storedBytes,
                            )
                            sidecarBytes += decrypted.storedBytes.size
                            sidecarDownloaded += decrypted.storedBytes.size
                            if (rendition.isSubtitles &&
                                sidecarBytes > SUBTITLE_SIDECAR_BUFFER_MAX_BYTES
                            ) {
                                subtitleTooLarge = true
                            }
                            renditionAppended = segment.index + 1
                            if (renditionAppended % 16 == 0) {
                                writeRenditionPlaylist(endList = false)
                            }
                            emitProgress(playlist.segments.size)
                        } else {
                            if (initBytes != null) appendSidecar(initBytes)
                            appendSidecar(
                                if (rendition.isSubtitles && ext == "vtt") {
                                    stripVttSegmentHeader(
                                        decrypted.bytes, first = segment.index == 0,
                                    )
                                } else {
                                    decrypted.bytes
                                },
                            )
                        }
                    }
                    // A kept sidecar must hold real bytes: an empty
                    // rendition (or a subtitle past the buffer cap)
                    // is dropped, never published as a zero-byte
                    // file the player would offer as a track.
                    val dropped = sideFailed != null || subtitleTooLarge ||
                        sidecarBytes <= 0L
                    if (dropped) {
                        // APK4643 lane C: a subtitle sidecar that
                        // fails after the video is complete never
                        // blocks READY — skip it, un-count its
                        // partial bytes, finish the video. Audio
                        // failure still fails the save honest. The
                        // dropped subtitle never opened a sink, so
                        // no published URI exists to mispair.
                        if (rendition.isAudio) {
                            // Vidara second layer: corruption the
                            // seg0/mid/last probe could not see.
                            // Package mode can delete the partial
                            // rendition and save the next AUDIO-group
                            // rendition under its honest language.
                            // Merged mode cannot relabel/repair sink
                            // pairing, so it still fails honest (the
                            // probe covers deterministic corruption).
                            if (sideFailed?.corrupt == true &&
                                packageSink != null &&
                                audioFallbackQueue.isNotEmpty()
                            ) {
                                val fallback = audioFallbackQueue.removeFirst()
                                val fallbackUrl = HlsAheadBuffer.resolveUrl(
                                    media.finalUrl, fallback.uri!!,
                                )
                                var fallbackAttempt = 0
                                var fallbackFetched: HlsFileTextFetch? = null
                                while (fallbackFetched == null) {
                                    awaitRateLimitGate()
                                    val attempt = try {
                                        fetcher.fetchText(
                                            fallbackUrl,
                                            headersProvider.headersFor(fallbackUrl),
                                        )
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (_: IOException) {
                                        null
                                    }
                                    if (attempt == null) break
                                    if (attempt.code == 429 &&
                                        ++fallbackAttempt <= HLS_RATE_LIMIT_MAX_RETRIES
                                    ) {
                                        noteRateLimited(fallbackAttempt)
                                    } else {
                                        fallbackFetched = attempt
                                    }
                                }
                                val fallbackPlaylist = fallbackFetched
                                    ?.takeIf { httpOk(it.code) }
                                    ?.let { HlsFilePlaylist.parseMediaPlaylist(it.text) }
                                    ?.takeIf {
                                        it.isVod && it.segments.isNotEmpty() &&
                                            it.segments.size <= HLS_FILE_MAX_SEGMENTS
                                    }
                                if (fallbackFetched != null && fallbackPlaylist != null &&
                                    !audioPlanProvenCorrupt(
                                        SidecarPlan(
                                            fallback, fallbackFetched.finalUrl,
                                            fallbackPlaylist,
                                        ),
                                    )
                                ) {
                                    val fallbackPlan = SidecarPlan(
                                        fallback, fallbackFetched.finalUrl,
                                        fallbackPlaylist,
                                    )
                                    if (renditionPackagePlan != null) {
                                        renditionPackagePlan.segmentNames
                                            .forEach { packageSink.deleteFile(it) }
                                        renditionPackagePlan.initNames.values
                                            .forEach { packageSink.deleteFile(it) }
                                        renditionPackagePlan.keyNames.values
                                            .forEach { packageSink.deleteFile(it) }
                                        packageSink.deleteFile(renditionPlaylistName)
                                    }
                                    sidecarDownloaded -= sidecarBytes
                                    val planIndex = sidecarPlans.indexOf(plan)
                                    if (planIndex >= 0) {
                                        sidecarPlans[planIndex] = fallbackPlan
                                    }
                                    frozenEstimate = frozenEstimate
                                        ?.minus(sidecarEstimateBytes(plan))
                                        ?.plus(sidecarEstimateBytes(fallbackPlan))
                                        ?.coerceAtLeast(downloaded + sidecarKeptBytes)
                                    sidecarQueue.addFirst(fallbackPlan)
                                    emitProgress(playlist.segments.size)
                                    continue@sidecarLoop
                                }
                            }
                            return sideFailed ?: HlsFileOutcome.Failed(
                                "This video's sound could not be saved. Try another copy.",
                                DeviceDownloadErrorKind.INCOMPLETE_FILE,
                            )
                        }
                        sidecarDownloaded -= sidecarBytes
                        if (packageSink != null && renditionPackagePlan != null) {
                            // A dropped rendition leaves no files
                            // the master could ever reference.
                            renditionPackagePlan.segmentNames
                                .forEach { packageSink.deleteFile(it) }
                            renditionPackagePlan.initNames.values
                                .forEach { packageSink.deleteFile(it) }
                            renditionPackagePlan.keyNames.values
                                .forEach { packageSink.deleteFile(it) }
                            packageSink.deleteFile(renditionPlaylistName)
                        }
                        // Dropped sidecar leaves the denominator too,
                        // so bytes==total and the row reads Finishing.
                        frozenEstimate = frozenEstimate
                            ?.minus(sidecarEstimateBytes(plan))
                            ?.coerceAtLeast(downloaded + sidecarKeptBytes)
                        emitProgress(playlist.segments.size)
                        continue
                    }
                    // Kept: now publish. A subtitle sink opens
                    // here, once, in kept order -- the same order
                    // the outcome lists -- so name and URI pairing
                    // holds by construction.
                    val keptFileName = if (packageSink != null &&
                        renditionPackagePlan != null
                    ) {
                        writeRenditionPlaylist(endList = true)
                        keptRenditionEntries += LocalHlsRenditionEntry(
                            type = rendition.type,
                            groupId = if (rendition.isAudio) "audio" else "subs",
                            name = rendition.name.ifBlank {
                                rendition.language ?: rendition.type
                            },
                            language = rendition.language,
                            playlistFileName = renditionPlaylistName,
                            isDefault = rendition.isDefault,
                            forced = rendition.forced,
                        )
                        renditionPlaylistName
                    } else if (subtitleBuffer != null) {
                        val name = uniqueSidecarFileName(
                            baseFileName, publishedSidecarNames,
                        )
                        publishedSidecarNames += name
                        sidecarProvider!!.open(name, mime)
                            .append(subtitleBuffer.toByteArray())
                        name
                    } else {
                        publishedFileName!!
                    }
                    keptSidecarPlans += plan
                    sidecarKeptBytes += sidecarBytes
                    sidecars += HlsSidecarFile(
                        kind = rendition.type,
                        language = rendition.language,
                        fileName = keptFileName,
                        mimeType = mime,
                        bytes = sidecarBytes,
                    )
                }
                // 3956 OT-8: when the manifest proves an exact total
                // (every segment a named byte range), the saved bytes
                // must equal it exactly. A mismatch means foreign or
                // missing bytes were appended — never READY.
                // Only a PROVEN exact total (every segment a named
                // byte range) gates completion; an estimate never
                // does — actual saved bytes stamp READY below.
                // APK4673: exact byte ranges gate the VIDEO (and
                // audio sidecars) byte-for-byte. Subtitle sidecars
                // are transformed on save (VTT headers stripped),
                // so their written bytes legitimately differ from
                // the raw range sum — gating on it failed every
                // such save at 99% and Continue looped forever.
                val videoExact = HlsFilePlaylist.exactTotalBytes(playlist)
                if (videoExact != null && downloaded != videoExact) {
                    return HlsFileOutcome.Failed(
                        "Saved $downloaded of $videoExact bytes.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
                for ((index, plan) in keptSidecarPlans.withIndex()) {
                    if (!plan.rendition.isAudio) continue
                    val audioExact = HlsFilePlaylist.exactTotalBytes(plan.playlist)
                        ?: continue
                    val audioBytes = sidecars.getOrNull(index)?.bytes ?: continue
                    if (audioBytes != audioExact) {
                        return HlsFileOutcome.Failed(
                            "Saved sound $audioBytes of $audioExact bytes.",
                            DeviceDownloadErrorKind.INCOMPLETE_FILE,
                        )
                    }
                }
                if (packageSink != null) {
                    packageSink.writeFile(
                        HLS_PACKAGE_MASTER,
                        buildLocalMasterPlaylist(
                            renditions = keptRenditionEntries,
                            bandwidth = media.bandwidth,
                            width = media.width,
                            height = media.height,
                        ).toByteArray(Charsets.UTF_8),
                    )
                }
                return HlsFileOutcome.Complete(
                    downloaded + sidecarKeptBytes, container, playlist.segments.size,
                    containerExtension = if (packageSink != null) {
                        "m3u8"
                    } else {
                        containerExtension
                    },
                    sidecars = sidecars,
                )
            }
        }
    }


    /**
     * 6-wide ordered segment window: fetches run parallel (one TCP
     * stream was the speed cap: Eetha 720p 1.9GB at 2.9MB/s sequential),
     * bytes append strictly in playlist order, checkpoint after each.
     * Returns the failure outcome, or null when every segment landed.
     */
    private suspend fun downloadSegmentsOrdered(
        segments: List<HlsFileSegment>,
        baseUrl: String,
        mediaSequence: Int,
        keyCache: MutableMap<String, ByteArray>,
        family: HlsSegmentFamily = HlsSegmentFamily.OTHER,
        onFetched: (HlsFileSegment, Long) -> Unit = { _, _ -> },
        beforeAppend: (Long) -> HlsFileOutcome.Failed? = { null },
        onSegment: (HlsFileSegment, SegmentBytes.Bytes) -> Unit,
    ): HlsFileOutcome.Failed? = coroutineScope {
        val window = ArrayDeque<kotlinx.coroutines.Deferred<SegmentBytes>>()
        var next = 0
        // Crash scan: segments live in RAM. Known-large byte-range
        // segments shrink the window so 6 x 64 MB can never be in
        // flight at once on a low-RAM phone. Unknown-size segments
        // (no byte range) start at window 2 and only widen once
        // observed segment sizes prove small.
        var largestKnown = segments.maxOfOrNull { it.byteRange?.length ?: 0L } ?: 0L
        var observedAny = largestKnown > 0L
        fun effectiveWindow(): Int = minOf(
            hlsSegmentWindowFor(if (observedAny) largestKnown else 0L, segmentWindow),
            rateLimitedWindowCap,
        ).coerceAtLeast(1)
        fun fill() {
            while (window.size < effectiveWindow() && next < segments.size) {
                val segment = segments[next++]
                window.addLast(async {
                    // Buffering yield: no new segment request opens
                    // into a player stall (PlaybackYield).
                    PlaybackBufferingGate.awaitYield()
                    val segmentUrl = HlsAheadBuffer.resolveUrl(baseUrl, segment.uri)
                    val range = segment.byteRange?.let { br ->
                        val start = br.offset ?: 0L
                        start..(start + br.length - 1)
                    }
                    fetchSegmentBytes(
                        segmentUrl, range,
                        onFetched = { fetched -> onFetched(segment, fetched) },
                        // Unencrypted: sniff inside the segment retry.
                        // Encrypted: ciphertext cannot be sniffed; the
                        // post-decrypt sniff below still judges it.
                        validate = if (segment.key == null) {
                            { bytes ->
                                segmentBytesLookLikeMedia(
                                    bytes, family, segment.durationSeconds,
                                )
                            }
                        } else {
                            null
                        },
                    )
                })
            }
        }
        fill()
        for (segment in segments) {
            coroutineContext.ensureActive()
            val raw = when (val fetched = window.removeFirst().await()) {
                is SegmentBytes.Failed -> {
                    window.forEach { it.cancel() }
                    return@coroutineScope HlsFileOutcome.Failed(
                        fetched.reason, fetched.errorKind, fetched.corrupt,
                    )
                }
                is SegmentBytes.Bytes -> fetched.bytes
            }
            if (raw.size.toLong() > largestKnown) largestKnown = raw.size.toLong()
            observedAny = true
            fill()
            val decrypted = when (val result = decryptIfNeeded(segment, raw, baseUrl, mediaSequence, keyCache)) {
                is SegmentBytes.Failed -> {
                    window.forEach { it.cancel() }
                    return@coroutineScope HlsFileOutcome.Failed(result.reason, result.errorKind)
                }
                is SegmentBytes.Bytes -> result
            }
            val plain = decrypted.bytes
            // 3956 OT-8: never append proven-non-media bytes (200
            // error page, wrong container). The checkpoint still
            // names the previous segment, so a resume re-fetches
            // exactly this segment instead of landing READY corrupt.
            if (!segmentBytesLookLikeMedia(plain, family, segment.durationSeconds)) {
                window.forEach { it.cancel() }
                return@coroutineScope HlsFileOutcome.Failed(
                    "Part of this download wasn't video. Try again.",
                    DeviceDownloadErrorKind.TRANSFER_FAILED,
                    corrupt = true,
                )
            }
            beforeAppend(decrypted.storedBytes.size.toLong())?.let { refused ->
                window.forEach { it.cancel() }
                return@coroutineScope refused
            }
            onSegment(segment, decrypted)
        }
        null
    }

    /** One separate rendition ready to download: playlist already fetched. */
    private data class SidecarPlan(
        val rendition: HlsMediaRendition,
        val finalUrl: String,
        val playlist: HlsFileMediaPlaylist,
    )

    /**
     * APK4643: one sidecar's expected bytes before it downloads —
     * exact byte-range total when proven, else its own playlist
     * duration at a typical rate (audio 192 kbps, subtitles
     * 16 kbps). Joins the frozen total up front so the sidecar
     * phase moves percent instead of pinning it at 99. Pure-ish.
     */
    private fun sidecarEstimateBytes(plan: SidecarPlan): Long {
        HlsFilePlaylist.exactTotalBytes(plan.playlist)?.let { return it }
        val duration = plan.playlist.segments.sumOf { it.durationSeconds }
        if (duration <= 0) return 0L
        val rateBps = if (plan.rendition.isAudio) 192_000.0 else 16_000.0
        return (rateBps * duration / 8.0).toLong()
    }

    private fun progress(
        signature: String,
        playlist: HlsFileMediaPlaylist,
        segmentsDone: Int,
        downloaded: Long,
        variantBandwidth: Long = 0L,
        averageBandwidth: Long = 0L,
        sidecarPlans: List<SidecarPlan> = emptyList(),
        sidecarDownloaded: Long = 0L,
    ): HlsFileProgress {
        val total = playlist.segments.size
        val videoExact = HlsFilePlaylist.exactTotalBytes(playlist)
        val sidecarExact = sidecarPlans.map { HlsFilePlaylist.exactTotalBytes(it.playlist) }
        val exact = if (videoExact != null && sidecarExact.all { it != null }) {
            videoExact + sidecarExact.sumOf { it!! }
        } else {
            null
        }
        val estimated = exact ?: hlsEstimatedTotalBytes(
            downloaded, segmentsDone, total,
            playlist.segments.take(segmentsDone).sumOf { it.durationSeconds },
            playlist.segments.sumOf { it.durationSeconds },
            variantBandwidth,
            averageBandwidth,
        )?.let {
            // Whole sidecars, not only the downloaded part: adding
            // sidecarDownloaded grew the total 1:1 with progress
            // and pinned percent at 99 through the sidecar phase.
            it + maxOf(
                sidecarPlans.sumOf { plan -> sidecarEstimateBytes(plan) },
                sidecarDownloaded,
            )
        }
        return HlsFileProgress(
            signature = signature,
            segmentsDone = segmentsDone,
            totalSegments = total,
            nextSegmentIndex = segmentsDone,
            bytesDownloaded = downloaded + sidecarDownloaded,
            estimatedTotalBytes = estimated,
            totalExact = exact != null,
            videoBytesDownloaded = downloaded,
        )
    }

    /** Fetch the media playlist, following master playlists up to the level cap. */
    private sealed interface MediaLoad {
        data class Loaded(
            val playlist: HlsFileMediaPlaylist,
            val finalUrl: String,
            val text: String,
            val bandwidth: Long = 0L,
            val averageBandwidth: Long = 0L,
            /** 3902: separate renditions the chosen variant needs, URIs resolved. */
            val renditions: List<HlsMediaRendition> = emptyList(),
            /** Other AUDIO-group renditions if the chosen audio proves corrupt. */
            val audioFallbacks: List<HlsMediaRendition> = emptyList(),
            val width: Int = 0,
            val height: Int = 0,
        ) : MediaLoad
        data class Failed(val reason: String, val errorKind: String) : MediaLoad
        data class Refused(val reason: String, val errorKind: String) : MediaLoad
    }

    private suspend fun loadMediaPlaylist(
        url: String,
        band: String? = null,
        sidecarProviderPresent: Boolean = true,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
    ): MediaLoad {
        var currentUrl = url
        var level = 0
        var bandwidth = 0L
        var averageBandwidth = 0L
        var variantWidth = 0
        var variantHeight = 0
        var renditions: List<HlsMediaRendition> = emptyList()
        var audioFallbacks: List<HlsMediaRendition> = emptyList()
        while (true) {
            coroutineContext.ensureActive()
            val headers = headersProvider.headersFor(currentUrl)
            // 1531: a playlist 429 waits out the shared cooldown
            // and asks again instead of failing the drive at once.
            var playlistRateLimitAttempt = 0
            var fetched: HlsFileTextFetch
            while (true) {
                awaitRateLimitGate()
                fetched = try {
                    fetcher.fetchText(currentUrl, headers)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (limit: HlsFileLimitException) {
                    return MediaLoad.Failed(
                        limit.message ?: "This copy is too large to save.",
                        DeviceDownloadErrorKind.TRANSFER_FAILED,
                    )
                } catch (_: IOException) {
                    return MediaLoad.Failed(
                        "Internet stopped while downloading this video.",
                        DeviceDownloadErrorKind.TRANSFER_FAILED,
                    )
                }
                if (fetched.code != 429 ||
                    ++playlistRateLimitAttempt > HLS_RATE_LIMIT_MAX_RETRIES
                ) {
                    break
                }
                noteRateLimited(playlistRateLimitAttempt)
            }
            if (!httpOk(fetched.code)) {
                return MediaLoad.Failed(
                    "This video could not be downloaded right now. Try another copy.",
                    hlsHttpErrorKind(fetched.code),
                )
            }
            if (!HlsFilePlaylist.isMaster(fetched.text)) {
                return MediaLoad.Loaded(
                    HlsFilePlaylist.parseMediaPlaylist(fetched.text),
                    fetched.finalUrl,
                    fetched.text,
                    bandwidth,
                    averageBandwidth,
                    renditions,
                    audioFallbacks,
                    variantWidth,
                    variantHeight,
                )
            }
            if (++level >= HLS_FILE_MAX_PLAYLIST_LEVELS) {
                return MediaLoad.Refused(
                    "This copy cannot be saved as a download. Try another copy.",
                    DeviceDownloadErrorKind.TRANSFER_FAILED,
                )
            }
            // Saver step-up, same rule as the keep engine: an
            // above-pick-only master (streamhg) saves its lowest
            // variant instead of refusing a copy play just played.
            // Null/unreadable band still refuses below.
            val variantObj = HlsFilePlaylist.saverVariantForBand(fetched.text, band)
            val variant = variantObj?.uri
            if (variantObj != null) {
                bandwidth = variantObj.bandwidth
                averageBandwidth = variantObj.averageBandwidth
                variantWidth = variantObj.width
                variantHeight = variantObj.height
                // 3902: the variant's separate audio/subtitles, URIs
                // resolved against THIS master (they are relative to
                // it, not to the variant playlist).
                val found = HlsFilePlaylist.renditionsForVariant(
                    HlsFilePlaylist.parseMediaRenditions(fetched.text), variantObj,
                    selectedAudioLanguage, selectedSubtitleLanguage,
                ).map { it.copy(uri = HlsAheadBuffer.resolveUrl(fetched.finalUrl, it.uri!!)) }
                if (found.isNotEmpty()) renditions = found
                audioFallbacks = HlsFilePlaylist.audioFallbacksForVariant(
                    HlsFilePlaylist.parseMediaRenditions(fetched.text), variantObj,
                    found.firstOrNull { it.isAudio },
                ).map { it.copy(uri = HlsAheadBuffer.resolveUrl(fetched.finalUrl, it.uri!!)) }
                // 3902: refuse as soon as the master proves separate
                // renditions and no sidecar provider can save them —
                // before fetching the variant playlist, whose failure
                // would otherwise mask the honest refusal (and no
                // video byte may move under a silent-file plan).
                if (renditions.isNotEmpty() && !sidecarProviderPresent) {
                    val what = renditions.joinToString(" and ") {
                        if (it.isAudio) "separate sound" else "separate subtitles"
                    }
                    return MediaLoad.Refused(
                        "This copy has $what that cannot be saved as a download here. Watch it in the app instead.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
            }
            if (variant == null) {
                // No saver variant: no variant at all, or no readable
                // picked band to step up from. Never guess a size.
                return if (HlsFilePlaylist.parseMasterVariants(fetched.text).isEmpty()) {
                    MediaLoad.Loaded(
                        HlsFilePlaylist.parseMediaPlaylist(fetched.text),
                        fetched.finalUrl,
                        fetched.text,
                    )
                } else {
                    MediaLoad.Refused(
                        "This copy has no ${band ?: "matching"} quality to save as a download.",
                        DeviceDownloadErrorKind.INCOMPLETE_FILE,
                    )
                }
            }
            currentUrl = HlsAheadBuffer.resolveUrl(fetched.finalUrl, variant)
        }
    }

    private sealed interface SegmentBytes {
        /**
         * [bytes] is the plain (decrypted) segment the media sniff
         * judges. [storedBytes] is what a local package writes:
         * the original ciphertext when AES-128 encrypted (the key
         * file rides beside it, [keyBytes]/[keyIvHex]), else the
         * same plain bytes. The merged file always appends plain.
         */
        data class Bytes(
            val bytes: ByteArray,
            val storedBytes: ByteArray = bytes,
            val keyBytes: ByteArray? = null,
            val keyIvHex: String? = null,
        ) : SegmentBytes
        data class Failed(
            val reason: String,
            val errorKind: String,
            val corrupt: Boolean = false,
        ) : SegmentBytes
    }

    /**
     * Vidara corrupt-audio probe: seg0/mid/last of an audio rendition,
     * judged by Content-Range + media sniff + tiny-TS rule. True only
     * on PROVEN corruption (deterministic upstream object damage);
     * transport/HTTP failures return false so the normal download
     * path retries/fails honest instead of silently switching language
     * on a network blip.
     */
    private suspend fun audioPlanProvenCorrupt(plan: SidecarPlan): Boolean {
        val segments = plan.playlist.segments
        if (segments.isEmpty()) return false
        val family = hlsSegmentFamily(
            HlsFilePlaylist.containerExtension(plan.playlist),
        )
        val indices = listOf(0, segments.size / 2, segments.lastIndex).distinct()
        for (index in indices) {
            val segment = segments[index]
            val url = HlsAheadBuffer.resolveUrl(plan.finalUrl, segment.uri)
            val range = segment.byteRange?.let { br ->
                val start = br.offset ?: 0L
                start..(start + br.length - 1)
            }
            val result = fetchSegmentBytesOnce(
                url, range,
                validate = if (segment.key == null) {
                    { bytes ->
                        segmentBytesLookLikeMedia(bytes, family, segment.durationSeconds)
                    }
                } else {
                    null
                },
            )
            if (result is SegmentBytes.Failed && result.corrupt) return true
        }
        return false
    }

    /**
     * Segment fetch with transient retry (3819) and 429 slow-down
     * (1531): a rate limit waits out the shared cooldown gate with
     * escalating backoff and never burns the transient budget;
     * only a host still refusing after every cooldown fails, and
     * it fails honest as rate_limited with bytes checkpointed.
     */
    private suspend fun fetchSegmentBytes(
        url: String,
        range: LongRange?,
        onFetched: (Long) -> Unit = {},
        // Media sniff judged INSIDE the retry loop (vidara 31 Dec
        // 2026: the sniff sat outside it, so one corrupt segment
        // failed the whole download with no retry). Null = no
        // sniff possible here (encrypted bytes judged after decrypt).
        validate: ((ByteArray) -> Boolean)? = null,
    ): SegmentBytes {
        var transientAttempt = 0
        var rateLimitAttempt = 0
        while (true) {
            awaitRateLimitGate()
            onFetched(0L)
            when (val r = fetchSegmentBytesOnce(url, range, onFetched, validate)) {
                is SegmentBytes.Bytes -> return r
                is SegmentBytes.Failed -> {
                    if (r.errorKind == DeviceDownloadErrorKind.RATE_LIMITED) {
                        if (++rateLimitAttempt > HLS_RATE_LIMIT_MAX_RETRIES) return r
                        noteRateLimited(rateLimitAttempt)
                        continue
                    }
                    val retryable = r.errorKind == DeviceDownloadErrorKind.TRANSFER_FAILED ||
                        r.errorKind == DeviceDownloadErrorKind.HOST_REFUSED
                    if (!retryable || transientAttempt >= 2) return r
                    transientAttempt++
                    // 403 host-refused: 400ms retries across the
                    // segment window hammer a refusing host and
                    // deepen the refusal (429 already waits on the
                    // rate-limit gate above).
                    sleeper(
                        if (r.errorKind == DeviceDownloadErrorKind.HOST_REFUSED)
                            2_000L * transientAttempt
                        else 400L * transientAttempt,
                    )
                }
            }
        }
    }

    private suspend fun fetchSegmentBytesOnce(
        url: String,
        range: LongRange?,
        onFetched: (Long) -> Unit = {},
        validate: ((ByteArray) -> Boolean)? = null,
    ): SegmentBytes {
        val headers = headersProvider.headersFor(url)
        // Perf lane D: a byte-range segment's exact length is
        // known up front — presize instead of doubling-copying a
        // default 32-byte stream up to megabytes per segment.
        // Unknown-size segments start at a typical segment size;
        // the cap check below still bounds growth.
        val collected = java.io.ByteArrayOutputStream(
            (range?.let { it.last - it.first + 1 } ?: (512L * 1024L))
                .coerceIn(32L, HLS_FILE_SEGMENT_MAX_BYTES).toInt(),
        )
        var fetchedBytes = 0L
        val streamed = try {
            fetcher.fetchBytesStreaming(url, headers, range) { chunk, length ->
                fetchedBytes += length
                if (fetchedBytes > HLS_FILE_SEGMENT_MAX_BYTES) {
                    throw HlsFileLimitException(
                        "Response over the segment cap.",
                    )
                }
                collected.write(chunk, 0, length)
                onFetched(fetchedBytes)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (limit: HlsFileLimitException) {
            return SegmentBytes.Failed(
                limit.message ?: "This video is too large to save.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        } catch (_: IOException) {
            return SegmentBytes.Failed(
                "Internet stopped while saving this video.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        }
        val code = streamed.code
        if (!httpOk(code)) {
            return SegmentBytes.Failed(
                "This video could not be downloaded right now. Try another copy.",
                hlsHttpErrorKind(code),
            )
        }
        // Vidara corrupt object: 206 partial slice to a plain GET
        // (no Range requested) is proven-corrupt, retryable, and
        // never appended. See contentRangeProvesRequestedBytes.
        if (!contentRangeProvesRequestedBytes(
                code, streamed.contentRange, range, collected.size().toLong(),
            )
        ) {
            return SegmentBytes.Failed(
                "Part of this download is missing. Tap Continue to try again.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
                corrupt = true,
            )
        }
        if (range != null && code != 206) {
            // A byte-range the server ignored returns the whole file, not the range —
            // slicing it would need the full file in memory, so refuse instead.
            return SegmentBytes.Failed(
                "Part of this video could not be downloaded. Tap Continue to try again.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        }
        // 3956 OT-8: a 206 carrying fewer/more bytes than the named
        // range, or an empty segment body, is corrupt media — retry
        // (TRANSFER_FAILED is retryable in fetchSegmentBytes), never
        // append it and land a READY file with a hole in it.
        if (range != null && collected.size().toLong() != range.last - range.first + 1) {
            return SegmentBytes.Failed(
                "Part of this download is missing. Tap Continue to try again.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
                corrupt = true,
            )
        }
        if (collected.size() == 0) {
            return SegmentBytes.Failed(
                "Part of this download came empty. Tap Continue to try again.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
                corrupt = true,
            )
        }
        val bytes = collected.toByteArray()
        if (validate != null && !validate(bytes)) {
            return SegmentBytes.Failed(
                "Part of this download wasn't video. Try again.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
                corrupt = true,
            )
        }
        return SegmentBytes.Bytes(bytes)
    }

    /** Decrypt one segment in transit when its playlist carries an AES-128 key. */
    private suspend fun decryptIfNeeded(
        segment: HlsFileSegment,
        bytes: ByteArray,
        playlistUrl: String,
        mediaSequence: Int,
        keyCache: MutableMap<String, ByteArray>,
    ): SegmentBytes {
        val key = segment.key ?: return SegmentBytes.Bytes(bytes)
        if (!key.method.equals("AES-128", ignoreCase = true)) {
            return SegmentBytes.Failed(
                "This copy cannot be saved as a download. Try another copy.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        }
        val keyUri = key.uri ?: return SegmentBytes.Failed(
            "This copy cannot be saved as a download. Try another copy.",
            DeviceDownloadErrorKind.TRANSFER_FAILED,
        )
        if (keyUri !in keyCache && keyCache.size >= HLS_FILE_MAX_DISTINCT_KEYS) {
            return SegmentBytes.Failed(
                "This copy cannot be saved as a download. Try another copy.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        }
        val keyBytes = keyCache[keyUri] ?: run {
            val fetched = fetchKey(HlsAheadBuffer.resolveUrl(playlistUrl, keyUri))
            when (fetched) {
                is SegmentBytes.Failed -> return fetched
                is SegmentBytes.Bytes -> {
                    if (fetched.bytes.size != 16) {
                        return SegmentBytes.Failed(
                            "This copy cannot be saved as a download. Try another copy.",
                            DeviceDownloadErrorKind.TRANSFER_FAILED,
                        )
                    }
                    keyCache[keyUri] = fetched.bytes
                    fetched.bytes
                }
            }
        }
        // The IV is the playlist's own when it names one (a malformed one fails outright —
        // silently falling back to the sequence IV would decrypt with the wrong IV), else
        // the media-sequence-derived IV (RFC 8216 §4.3.2.2).
        val iv = if (key.ivHex != null) {
            parseIvHex(key.ivHex) ?: return SegmentBytes.Failed(
                "This copy cannot be saved as a download. Try another copy.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        } else {
            sequenceIv(mediaSequence.toLong() + segment.index)
        }
        return try {
            SegmentBytes.Bytes(
                bytes = decryptAes128Cbc(keyBytes, iv, bytes),
                storedBytes = bytes,
                keyBytes = keyBytes,
                keyIvHex = "0x" + iv.joinToString("") { "%02x".format(it) },
            )
        } catch (_: Exception) {
            SegmentBytes.Failed(
                "This copy cannot be saved as a download. Try another copy.",
                DeviceDownloadErrorKind.TRANSFER_FAILED,
            )
        }
    }

    /** Fetch one AES-128 key (16 bytes exactly), with the same per-stream headers. */
    private suspend fun fetchKey(url: String): SegmentBytes {
        val headers = headersProvider.headersFor(url)
        // 1531: a key 429 waits out the shared cooldown like a
        // segment instead of failing the drive after its bytes.
        var rateLimitAttempt = 0
        while (true) {
            awaitRateLimitGate()
            val fetched = try {
                fetcher.fetchBytes(url, headers, null)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                return SegmentBytes.Failed(
                    "Internet stopped while downloading this video.",
                    DeviceDownloadErrorKind.TRANSFER_FAILED,
                )
            }
            if (fetched.code == 429 &&
                ++rateLimitAttempt <= HLS_RATE_LIMIT_MAX_RETRIES
            ) {
                noteRateLimited(rateLimitAttempt)
                continue
            }
            if (!httpOk(fetched.code)) {
                return SegmentBytes.Failed(
                    "This video could not be downloaded right now. Try another copy.",
                    hlsHttpErrorKind(fetched.code),
                )
            }
            if (!contentRangeProvesRequestedBytes(
                    fetched.code, fetched.contentRange, null,
                    fetched.bytes.size.toLong(),
                )
            ) {
                return SegmentBytes.Failed(
                    "This copy cannot be saved as a download. Try another copy.",
                    DeviceDownloadErrorKind.TRANSFER_FAILED,
                    corrupt = true,
                )
            }
            return SegmentBytes.Bytes(fetched.bytes)
        }
    }

    internal companion object {
        /** A 2xx answer is the only success — 3xx never reaches here (the fetcher follows). */
        internal fun httpOk(code: Int): Boolean = code in 200..299

        /** An HTTP code → its stable failure kind, the same mapping the single path uses. */
        internal fun hlsHttpErrorKind(code: Int): String = when (code) {
            404, 410 -> DeviceDownloadErrorKind.LINK_EXPIRED
            403, GATE_REFUSED_HTTP_STATUS -> DeviceDownloadErrorKind.HOST_REFUSED
            429 -> DeviceDownloadErrorKind.RATE_LIMITED
            else -> DeviceDownloadErrorKind.TRANSFER_FAILED
        }

        /** Parse a playlist IV (`0x…` hex) into 16 bytes; null when malformed. */
        internal fun parseIvHex(hex: String): ByteArray? {
            val clean = hex.trim().removePrefix("0x").removePrefix("0X")
            if (clean.length != 32) return null
            return runCatching {
                ByteArray(16) { i ->
                    clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
            }.getOrNull()
        }

        /** A sequence number as a 16-byte big-endian IV (RFC 8216 §4.3.2.2). */
        internal fun sequenceIv(sequence: Long): ByteArray {
            val out = ByteArray(16)
            var value = sequence
            for (i in 15 downTo 8) {
                out[i] = (value and 0xFF).toByte()
                value = value ushr 8
            }
            return out
        }

        /** AES-128/CBC/PKCS5Padding decrypt — the only encryption a saved HLS file supports. */
        internal fun decryptAes128Cbc(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return cipher.doFinal(ciphertext)
        }
    }
}

internal const val HLS_SEGMENT_WINDOW: Int = 6

/** In-flight fetched-chunk progress emit cadence (appends emit at once). */
internal const val FETCHED_EMIT_INTERVAL_MS: Long = 200L

/** 1531: 429 retries per fetch leg before failing honest. */
internal const val HLS_RATE_LIMIT_MAX_RETRIES: Int = 8

/**
 * 1531: how long a 429 cooldown lasts — 4s, 8s, 16s, then 30s.
 * Minute-scale limits (the host's own "wait a minute") are ridden
 * out inside the drive instead of failing the download in
 * seconds; eight cooldowns still bound the total wait. Pure.
 */
internal fun hlsRateLimitBackoffMs(attempt: Int): Long {
    var waitMs = 4_000L
    repeat((attempt.coerceAtLeast(1) - 1).coerceAtMost(3)) {
        waitMs = (waitMs * 2).coerceAtMost(30_000L)
    }
    return waitMs
}
