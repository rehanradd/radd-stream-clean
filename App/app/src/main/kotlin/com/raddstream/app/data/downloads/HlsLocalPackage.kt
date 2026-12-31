package com.raddstream.app.data.downloads

import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Local HLS package: an HLS download saved as a directory of local
 * files (master + media playlists, segment files, init segments,
 * AES-128 key files, audio/subtitle rendition playlists) instead
 * of one merged .ts/.mp4 concatenation.
 *
 * Why: a merged file loses the playlist truth the player needs —
 * segment durations (seek map, real duration instead of --:--),
 * discontinuities, init-segment changes mid-playlist, separate
 * audio/subtitle renditions, and key rotation. On device that
 * landed as an unparseable / stuck-Loading offline file even
 * though every segment byte was present. A local package keeps
 * the exact segment bytes and hands Media3 a file playlist, so
 * offline play uses the same HLS reader as online play.
 *
 * Layout (flat, one directory per download):
 *   master.m3u8            localUri the ledger points at
 *   video.m3u8             seg-00000.ts ... init-0.mp4 key-0.bin
 *   audio.m3u8             audio-seg-00000.m4s audio-init-0.mp4
 *   sub-en.m3u8            sub-en-seg-00000.vtt
 *
 * Pure builders/validators first (unit-tested with a generic open
 * sample, no network); the file sink at the bottom is the only IO.
 */

internal const val HLS_PACKAGE_DIR_PREFIX = "hls-pkg-"
internal const val HLS_PACKAGE_MASTER = "master.m3u8"
internal const val HLS_PACKAGE_VIDEO = "video.m3u8"
internal const val HLS_PACKAGE_MIME = "application/x-mpegURL"

/** Package directory name for one download id. Pure. */
internal fun hlsPackageDirName(downloadId: String): String =
    HLS_PACKAGE_DIR_PREFIX +
        downloadId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)

/**
 * True when [uri] is a local HLS package master playlist written
 * by this app (file URI inside an hls-pkg directory). Pure.
 */
internal fun isHlsPackageUri(uri: String?): Boolean {
    val clean = uri?.trim()?.substringBefore('?')?.substringBefore('#')
        ?: return false
    val parts = clean.split('/')
    return parts.size >= 2 &&
        parts.last() == HLS_PACKAGE_MASTER &&
        parts[parts.size - 2].startsWith(HLS_PACKAGE_DIR_PREFIX)
}

/** One segment line of a local media playlist. */
internal data class LocalHlsSegmentEntry(
    val fileName: String,
    val durationSeconds: Double,
    val discontinuity: Boolean = false,
    /** Init file in force for this segment; MAP is emitted on change. */
    val initFileName: String? = null,
    /** Byte range of the init inside [initFileName] (legacy wrap). */
    val initByteRange: HlsFileByteRange? = null,
    /** Byte range of this segment inside [fileName] (legacy wrap). */
    val byteRange: HlsFileByteRange? = null,
    /** AES-128 key file in force; KEY is emitted on change. */
    val keyFileName: String? = null,
    /** Explicit IV hex (with 0x) for [keyFileName]. */
    val keyIvHex: String? = null,
)

/** One audio/subtitle rendition of a local master playlist. */
internal data class LocalHlsRenditionEntry(
    /** AUDIO or SUBTITLES. */
    val type: String,
    val groupId: String,
    val name: String,
    val language: String?,
    val playlistFileName: String,
    val isDefault: Boolean = false,
    val forced: Boolean = false,
) {
    val isAudio: Boolean get() = type == "AUDIO"
}

internal fun localHlsSegmentFileName(prefix: String, index: Int, extension: String): String =
    "%sseg-%05d.%s".format(Locale.US, prefix, index, extension.lowercase())

internal fun localHlsInitFileName(prefix: String, ordinal: Int, extension: String = "mp4"): String =
    "%sinit-%d.%s".format(Locale.US, prefix, ordinal, extension.lowercase())

internal fun localHlsKeyFileName(prefix: String, ordinal: Int): String =
    "%skey-%d.bin".format(Locale.US, prefix, ordinal)

private fun quotedAttr(value: String): String =
    "\"" + value.replace("\"", "'").replace("\n", " ").replace("\r", " ") + "\""

/**
 * Build one local media playlist. Segment/init/key references are
 * bare file names beside the playlist — never a network address,
 * so the package plays in airplane mode by construction. Pure.
 */
internal fun buildLocalMediaPlaylist(
    entries: List<LocalHlsSegmentEntry>,
    endList: Boolean,
): String {
    val target = entries.maxOfOrNull { it.durationSeconds }
        ?.let { kotlin.math.ceil(it).toInt() }?.coerceAtLeast(1) ?: 1
    val needsV7 = entries.any {
        it.initFileName != null || it.byteRange != null || it.initByteRange != null
    }
    return buildString {
        append("#EXTM3U\n")
        append("#EXT-X-VERSION:").append(if (needsV7) 7 else 3).append('\n')
        append("#EXT-X-TARGETDURATION:").append(target).append('\n')
        append("#EXT-X-MEDIA-SEQUENCE:0\n")
        if (endList) append("#EXT-X-PLAYLIST-TYPE:VOD\n")
        var currentInit: String? = null
        var currentInitRange: HlsFileByteRange? = null
        var currentKey: String? = null
        var currentIv: String? = null
        entries.forEachIndexed { index, entry ->
            if (entry.keyFileName != currentKey || entry.keyIvHex != currentIv) {
                if (entry.keyFileName == null) {
                    append("#EXT-X-KEY:METHOD=NONE\n")
                } else {
                    append("#EXT-X-KEY:METHOD=AES-128,URI=")
                        .append(quotedAttr(entry.keyFileName))
                    entry.keyIvHex?.let { append(",IV=").append(it) }
                    append('\n')
                }
                currentKey = entry.keyFileName
                currentIv = entry.keyIvHex
            }
            if (entry.discontinuity && index > 0) {
                append("#EXT-X-DISCONTINUITY\n")
            }
            if (entry.initFileName != currentInit ||
                entry.initByteRange != currentInitRange
            ) {
                if (entry.initFileName != null) {
                    append("#EXT-X-MAP:URI=").append(quotedAttr(entry.initFileName))
                    entry.initByteRange?.let { range ->
                        append(",BYTERANGE=").append(quotedAttr(byteRangeValue(range)))
                    }
                    append('\n')
                }
                currentInit = entry.initFileName
                currentInitRange = entry.initByteRange
            }
            append("#EXTINF:")
                .append("%.3f".format(Locale.US, entry.durationSeconds.coerceAtLeast(0.0)))
                .append(",\n")
            entry.byteRange?.let { range ->
                append("#EXT-X-BYTERANGE:").append(byteRangeValue(range)).append('\n')
            }
            append(entry.fileName).append('\n')
        }
        if (endList) append("#EXT-X-ENDLIST\n")
    }
}

private fun byteRangeValue(range: HlsFileByteRange): String =
    if (range.offset != null) "${range.length}@${range.offset}" else "${range.length}"

/**
 * Build the local master playlist: the video variant plus its
 * separate audio/subtitle renditions as EXT-X-MEDIA, exactly the
 * shape the online master had. Pure.
 */
internal fun buildLocalMasterPlaylist(
    videoPlaylistFileName: String = HLS_PACKAGE_VIDEO,
    renditions: List<LocalHlsRenditionEntry> = emptyList(),
    bandwidth: Long = 0L,
    width: Int = 0,
    height: Int = 0,
): String = buildString {
    append("#EXTM3U\n")
    append("#EXT-X-VERSION:7\n")
    for (rendition in renditions) {
        append("#EXT-X-MEDIA:TYPE=").append(rendition.type)
            .append(",GROUP-ID=").append(quotedAttr(rendition.groupId))
            .append(",NAME=").append(quotedAttr(rendition.name.ifBlank { rendition.type }))
        rendition.language?.takeIf { it.isNotBlank() }?.let {
            append(",LANGUAGE=").append(quotedAttr(it))
        }
        append(",DEFAULT=").append(if (rendition.isDefault) "YES" else "NO")
        if (rendition.forced) append(",FORCED=YES")
        append(",URI=").append(quotedAttr(rendition.playlistFileName))
        append('\n')
    }
    append("#EXT-X-STREAM-INF:BANDWIDTH=").append(maxOf(bandwidth, 1L))
    if (width > 0 && height > 0) {
        append(",RESOLUTION=").append(width).append('x').append(height)
    }
    renditions.firstOrNull { it.isAudio }?.let {
        append(",AUDIO=").append(quotedAttr(it.groupId))
    }
    renditions.firstOrNull { !it.isAudio }?.let {
        append(",SUBTITLES=").append(quotedAttr(it.groupId))
    }
    append('\n')
    append(videoPlaylistFileName).append('\n')
}

/**
 * Every local file a media playlist references: segments, init
 * segments and key files, in playlist order. Pure.
 */
internal fun localPlaylistReferencedFiles(playlistText: String): List<String> {
    val out = ArrayList<String>()
    for (raw in playlistText.lineSequence()) {
        val line = raw.trim()
        when {
            line.startsWith("#EXT-X-MAP:") || line.startsWith("#EXT-X-KEY:") -> {
                val attrs = HlsFilePlaylist.parseAttributes(line.substringAfter(':'))
                attrs["URI"]?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
            }
            line.isEmpty() || line.startsWith("#") -> Unit
            else -> out += line
        }
    }
    return out
}

/**
 * Validate a finished local package from its playlist texts and a
 * file-length lookup. Returns the list of problems; empty means
 * the package is complete and self-contained: master names a
 * video playlist, every rendition playlist exists, every media
 * playlist is VOD with segments, and every referenced segment /
 * init / key file exists non-empty and every declared
 * byte range fits inside its file (truncation is a hole).
 * A network address anywhere is a problem — an offline package must never reach out. Pure.
 */
internal fun validateLocalHlsPackage(
    masterText: String?,
    mediaPlaylistTexts: Map<String, String>,
    fileLength: (String) -> Long,
): List<String> {
    val problems = ArrayList<String>()
    if (masterText.isNullOrBlank()) return listOf("master playlist missing")
    if (!masterText.trimStart().startsWith("#EXTM3U")) {
        problems += "master playlist is not HLS"
    }
    val variants = HlsFilePlaylist.parseMasterVariants(masterText)
    if (variants.isEmpty()) problems += "master playlist has no variant"
    val renditionPlaylists = HlsFilePlaylist.parseMediaRenditions(masterText)
        .mapNotNull { it.uri }
    val mediaPlaylists = (variants.map { it.uri } + renditionPlaylists).distinct()
    for (name in mediaPlaylists) {
        if (isNetworkReference(name)) {
            problems += "playlist reference leaves the device: $name"
            continue
        }
        val text = mediaPlaylistTexts[name]
        if (text == null) {
            problems += "media playlist missing: $name"
            continue
        }
        val parsed = HlsFilePlaylist.parseMediaPlaylist(text)
        if (!parsed.isVod) problems += "media playlist is not finished: $name"
        if (parsed.segments.isEmpty()) problems += "media playlist has no segments: $name"
        for (referenced in localPlaylistReferencedFiles(text)) {
            if (isNetworkReference(referenced)) {
                problems += "segment reference leaves the device: $referenced"
            } else if (fileLength(referenced) <= 0L) {
                problems += "referenced file missing or empty: $referenced"
            }
        }
        // Team5 offline: existence is not completeness for a
        // byte-range package — a truncated media file is still
        // non-empty, so validation passed and offline Play broke
        // at the first range past EOF (mid-film, airplane mode,
        // no fallback). Every declared segment/init range must
        // fit inside its file. A range with no offset continues
        // where the previous range of the same file ended
        // (RFC 8216), tracked per file in playlist order.
        val nextRangeOffset = HashMap<String, Long>()
        fun checkRange(uri: String, range: HlsFileByteRange?) {
            if (range == null || isNetworkReference(uri)) return
            val start = range.offset ?: nextRangeOffset[uri] ?: 0L
            val end = start + range.length
            nextRangeOffset[uri] = end
            val length = fileLength(uri)
            if (length > 0L && (range.length <= 0L || end > length)) {
                problems += "byte range past end of file: $uri"
            }
        }
        for (segment in parsed.segments) {
            segment.initSegmentUri?.let { checkRange(it, segment.initByteRange) }
            checkRange(segment.uri, segment.byteRange)
        }
    }
    return problems
}

private fun isNetworkReference(name: String): Boolean {
    val clean = name.trim().lowercase()
    return clean.startsWith("http://") || clean.startsWith("https://") ||
        clean.startsWith("recipe://") || clean.startsWith("//")
}

// ---------------------------------------------------------------------
// Legacy merged-file migration: detect + wrap repair.
// ---------------------------------------------------------------------

/**
 * A READY HLS row saved by the old merged-file path: hlsFile row
 * whose local URI is a plain media file, not a package master.
 * Those rows are the repair candidates — the merged shape itself
 * is the flaw (no durations/seek map, MAP changes and
 * discontinuities already lost), so every one is wrapped, not
 * only the ones a probe happens to condemn. Pure.
 */
internal fun isLegacyMergedHlsRow(
    hlsFile: Boolean,
    ready: Boolean,
    localUri: String?,
): Boolean {
    if (!hlsFile || !ready || localUri.isNullOrBlank()) return false
    if (isHlsPackageUri(localUri)) return false
    val path = localUri.trim().substringBefore('?').substringBefore('#').lowercase()
    return path.endsWith(".ts") || path.endsWith(".m2ts") ||
        path.endsWith(".mp4") || path.endsWith(".m4v") ||
        path.endsWith(".mov")
}

internal enum class LegacyMergedKind { TS, FMP4, UNKNOWN }

/** One top-level MP4 box: type, offset and total size. */
internal data class Mp4Box(val type: String, val offset: Long, val size: Long)

/**
 * Top-level MP4 boxes in [bytes] (a head sample; the last box may
 * run past the sample, its declared size still stands). Pure.
 */
internal fun parseMp4Boxes(bytes: ByteArray, baseOffset: Long = 0L): List<Mp4Box> {
    val out = ArrayList<Mp4Box>()
    var pos = 0
    while (pos + 8 <= bytes.size) {
        val size32 = readU32(bytes, pos)
        val type = bytes.copyOfRange(pos + 4, pos + 8).toString(Charsets.ISO_8859_1)
        var header = 8
        val size: Long = when (size32) {
            1L -> {
                if (pos + 16 > bytes.size) break
                header = 16
                readU64(bytes, pos + 8)
            }
            0L -> (bytes.size - pos).toLong()
            else -> size32
        }
        if (size < header) break
        out += Mp4Box(type, baseOffset + pos, size)
        if (size > (bytes.size - pos).toLong()) break
        pos += size.toInt()
    }
    return out
}

private fun readU32(bytes: ByteArray, offset: Int): Long =
    ((bytes[offset].toLong() and 0xFF) shl 24) or
        ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
        ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
        (bytes[offset + 3].toLong() and 0xFF)

private fun readU64(bytes: ByteArray, offset: Int): Long {
    var value = 0L
    for (i in 0 until 8) {
        value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
    }
    return value
}

/**
 * Movie duration from an fMP4 init segment's mvhd box, seconds.
 * Null when the init sample carries no readable mvhd. Pure.
 */
internal fun mp4MovieDurationSeconds(initBytes: ByteArray): Double? {
    var searchFrom = 0
    while (true) {
        val at = indexOfAscii(initBytes, "mvhd", searchFrom)
        if (at < 0 || at + 4 + 4 > initBytes.size) return null
        // mvhd payload follows the type: version/flags, then
        // creation/modification (4 or 8 bytes each by version),
        // timescale, duration.
        val version = initBytes[at + 4].toInt() and 0xFF
        val timescaleAt = at + 4 + 4 + if (version == 1) 16 else 8
        if (timescaleAt + 8 > initBytes.size) return null
        val timescale = readU32(initBytes, timescaleAt)
        val duration = if (version == 1) {
            if (timescaleAt + 12 > initBytes.size) return null
            readU64(initBytes, timescaleAt + 4)
        } else {
            readU32(initBytes, timescaleAt + 4)
        }
        if (timescale > 0 && duration > 0) {
            return duration.toDouble() / timescale.toDouble()
        }
        searchFrom = at + 4
    }
}

private fun indexOfAscii(bytes: ByteArray, needle: String, from: Int): Int {
    val target = needle.toByteArray(Charsets.ISO_8859_1)
    var i = maxOf(from, 0)
    while (i + target.size <= bytes.size) {
        var matches = true
        for (j in target.indices) {
            if (bytes[i + j] != target[j]) {
                matches = false
                break
            }
        }
        if (matches) return i
        i++
    }
    return -1
}

/**
 * Duration of a merged TS file from its PCR clock: first PCR in
 * the head sample to last PCR in the tail sample (33-bit 90 kHz
 * base, wrap-aware). Null when either sample carries no PCR.
 * Pure.
 */
internal fun tsPcrDurationSeconds(head: ByteArray, tail: ByteArray): Double? {
    val first = firstPcrBase(head) ?: return null
    val last = lastPcrBase(tail) ?: return null
    val modulus = 1L shl 33
    var diff = last - first
    if (diff < 0) diff += modulus
    val seconds = diff.toDouble() / 90_000.0
    return seconds.takeIf { it > 0.0 && it < 7 * 24 * 3600.0 }
}

private fun pcrBaseAtPacket(bytes: ByteArray, packetStart: Int): Long? {
    if (packetStart + 188 > bytes.size) return null
    if (bytes[packetStart] != 0x47.toByte()) return null
    val adaptationControl = (bytes[packetStart + 3].toInt() shr 4) and 0x3
    if (adaptationControl != 2 && adaptationControl != 3) return null
    val adaptationLength = bytes[packetStart + 4].toInt() and 0xFF
    if (adaptationLength < 7) return null
    val flags = bytes[packetStart + 5].toInt() and 0xFF
    if (flags and 0x10 == 0) return null
    var base = 0L
    for (i in 0 until 4) {
        base = (base shl 8) or (bytes[packetStart + 6 + i].toLong() and 0xFF)
    }
    base = (base shl 1) or ((bytes[packetStart + 10].toLong() shr 7) and 0x1)
    return base
}

private fun firstPcrBase(bytes: ByteArray): Long? {
    var pos = 0
    // Resync to the first sync byte, then walk whole packets.
    while (pos < bytes.size && bytes[pos] != 0x47.toByte()) pos++
    while (pos + 188 <= bytes.size) {
        pcrBaseAtPacket(bytes, pos)?.let { return it }
        pos += 188
    }
    return null
}

private fun lastPcrBase(bytes: ByteArray): Long? {
    var pos = 0
    while (pos < bytes.size && bytes[pos] != 0x47.toByte()) pos++
    var last: Long? = null
    while (pos + 188 <= bytes.size) {
        pcrBaseAtPacket(bytes, pos)?.let { last = it }
        pos += 188
    }
    return last
}

/** How one legacy merged file wraps into a package playlist. */
internal data class LegacyMergedWrapPlan(
    val kind: LegacyMergedKind,
    /** Init byte range inside the merged file (fMP4 only). */
    val initByteRange: HlsFileByteRange?,
    /** Segment entries referencing the moved merged file name. */
    val entries: List<LocalHlsSegmentEntry>,
    val durationSeconds: Double,
)

/**
 * Plan the wrap repair for one legacy merged file from its head
 * and tail samples. The merged bytes are never copied or split:
 * the file moves into the package directory and the playlist
 * references it by byte range (init range + media range for
 * fMP4, one whole-file segment for TS), which restores duration
 * and the HLS reader without a re-download. Null when the shape
 * or the duration cannot be proven — the row then stays merged
 * and playable as before, never wrapped under a guessed
 * duration. [boxes] lets the caller supply a full box scan when
 * the init segment runs past the head sample. Pure.
 */
internal fun legacyMergedWrapPlan(
    mediaFileName: String,
    head: ByteArray,
    tail: ByteArray,
    fileLength: Long,
    declaredDurationSeconds: Double? = null,
    boxes: List<Mp4Box> = parseMp4Boxes(head),
): LegacyMergedWrapPlan? {
    if (fileLength <= 0L || head.isEmpty()) return null
    val declared = declaredDurationSeconds?.takeIf { it > 0.0 }
    // TS: sync byte at every 188-byte packet boundary in the head.
    val looksTs = head[0] == 0x47.toByte() &&
        (head.size < 377 || (head[188] == 0x47.toByte() && head[376] == 0x47.toByte()))
    if (looksTs) {
        val duration = tsPcrDurationSeconds(head, tail) ?: declared ?: return null
        return LegacyMergedWrapPlan(
            kind = LegacyMergedKind.TS,
            initByteRange = null,
            entries = listOf(
                LocalHlsSegmentEntry(
                    fileName = mediaFileName,
                    durationSeconds = duration,
                ),
            ),
            durationSeconds = duration,
        )
    }
    // fMP4: ftyp/moov init, then moof media. The init length is
    // the offset of the first media box.
    val moovIndex = boxes.indexOfFirst { it.type == "moov" }
    val firstMedia = boxes.withIndex().firstOrNull { (index, box) ->
        box.type == "moof" || (box.type == "styp" && index > moovIndex && moovIndex >= 0)
    }?.value ?: return null
    val hasInit = boxes.any { it.type == "moov" } &&
        boxes.firstOrNull()?.type in setOf("ftyp", "styp", "free", "skip", "wide")
    if (!hasInit) return null
    val initLength = firstMedia.offset
    if (initLength <= 0L || initLength >= fileLength) return null
    val duration = mp4MovieDurationSeconds(
        head.copyOf(minOf(head.size.toLong(), initLength).toInt()),
    ) ?: declared ?: return null
    val initRange = HlsFileByteRange(initLength, 0L)
    return LegacyMergedWrapPlan(
        kind = LegacyMergedKind.FMP4,
        initByteRange = initRange,
        entries = listOf(
            LocalHlsSegmentEntry(
                fileName = mediaFileName,
                durationSeconds = duration,
                initFileName = mediaFileName,
                initByteRange = initRange,
                byteRange = HlsFileByteRange(fileLength - initLength, initLength),
            ),
        ),
        durationSeconds = duration,
    )
}

// ---------------------------------------------------------------------
// File sink: the package directory on disk.
// ---------------------------------------------------------------------

/**
 * Where package files land. Names are bare file names inside one
 * package directory; the downloader never invents a path.
 */
interface HlsPackageSink {
    /** Write one package file atomically (part file + rename). */
    fun writeFile(name: String, bytes: ByteArray)

    /** Length of one package file, -1 when missing. */
    fun fileLength(name: String): Long

    /** Text of one package playlist, null when missing. */
    fun readText(name: String): String?

    /** Delete one package file (a dropped rendition's files). */
    fun deleteFile(name: String)
}

/**
 * [HlsPackageSink] over a real directory. Every write lands in a
 * `.part` sibling first, is fsynced, then renamed over the final
 * name, so a kill mid-segment never leaves a truncated segment
 * under its final name for the resume checkpoint to trust.
 */
internal class FileHlsPackageSink(val dir: File) : HlsPackageSink {

    override fun writeFile(name: String, bytes: ByteArray) {
        require(name.isNotBlank() && '/' !in name && '\\' !in name && name != "..") {
            "package file name must be a bare name"
        }
        dir.mkdirs()
        val part = File(dir, "$name.part")
        FileOutputStream(part).use { out ->
            out.write(bytes)
            out.flush()
            runCatching { out.fd.sync() }
        }
        val target = File(dir, name)
        if (!part.renameTo(target)) {
            // Same-directory rename can still refuse on some
            // filesystems when the target exists; replace by hand.
            target.delete()
            check(part.renameTo(target)) { "could not publish package file $name" }
        }
        syncDirBestEffort()
    }

    override fun fileLength(name: String): Long {
        val file = File(dir, name)
        return if (file.isFile) file.length() else -1L
    }

    override fun readText(name: String): String? {
        val file = File(dir, name)
        return if (file.isFile) {
            runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        } else {
            null
        }
    }

    override fun deleteFile(name: String) {
        if ('/' in name || '\\' in name) return
        runCatching { File(dir, name).delete() }
        runCatching { File(dir, "$name.part").delete() }
    }

    /** Total bytes of finished package files (part files excluded). */
    fun totalBytes(): Long =
        dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }
            ?.sumOf { it.length() } ?: 0L

    /**
     * Validate the finished package on disk: master + every media
     * playlist it names, every referenced file present non-empty.
     * Empty list = complete and self-contained.
     */
    fun validate(): List<String> {
        val master = readText(HLS_PACKAGE_MASTER)
            ?: return listOf("master playlist missing")
        val mediaNames = (
            HlsFilePlaylist.parseMasterVariants(master).map { it.uri } +
                HlsFilePlaylist.parseMediaRenditions(master).mapNotNull { it.uri }
            ).distinct()
        val texts = mediaNames.mapNotNull { name ->
            readText(name)?.let { name to it }
        }.toMap()
        return validateLocalHlsPackage(master, texts) { fileLength(it) }
    }

    private fun syncDirBestEffort() {
        runCatching {
            java.io.RandomAccessFile(dir, "r").use { it.fd.sync() }
        }
    }
}
