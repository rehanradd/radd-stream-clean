package com.raddstream.app.data.downloads

import com.raddstream.app.data.QualityCategory
import java.security.MessageDigest

/**
 * Pure HLS parsing for the HLS-to-file downloader (AirFlix pattern, §6 item 2):
 * follow the master playlist (max 3 levels), pick the picked quality-category variant, require
 * VOD, fetch segments sequentially, decrypt AES-128 in transit, honour #EXT-X-BYTERANGE.
 *
 * No networking and no Android here: parsing is pure so unit tests pin it; the transfer
 * loop in [HlsFileDownloader] does the fetching around these functions. General, not
 * host-specific: nothing here names a site, a hoster, or an upstream address — the only
 * address ever fetched is our own download redirector, rebuilt from the handle.
 */

/** One variant of a master playlist: its peak bandwidth and the URI of its media playlist. */
data class HlsFileVariant(
    val bandwidth: Long,
    val uri: String,
    /** AVERAGE-BANDWIDTH (RFC 8216), 0 when undeclared. Peak BANDWIDTH overestimates VBR size. */
    val averageBandwidth: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val audioGroup: String? = null,
    /** 3902: SUBTITLES group id — a variant naming one carries no
     *  subtitles in its own segments; they live in a rendition. */
    val subtitlesGroup: String? = null,
) {
    /** Band height is the short side: portrait 720x1280 is 720p, not 1280p. */
    val bandHeight: Int get() = listOf(width, height).filter { it > 0 }.minOrNull() ?: 0
}

/**
 * 3902: one `#EXT-X-MEDIA` rendition of a master playlist — separate
 * audio or subtitles that do NOT ride inside the variant's segments.
 * Saving/keeping only the variant silently drops these (a silent file,
 * or no subtitles), so every plan must name them.
 */
data class HlsMediaRendition(
    /** AUDIO, SUBTITLES, CLOSED-CAPTIONS, VIDEO (upper-case). */
    val type: String,
    val groupId: String,
    val name: String,
    val language: String?,
    val uri: String?,
    val isDefault: Boolean,
    val forced: Boolean = false,
) {
    val isAudio: Boolean get() = type == "AUDIO"
    val isSubtitles: Boolean get() = type == "SUBTITLES"
}

/** One `#EXT-X-BYTERANGE:n[@offset]` — a byte sub-range of the segment's file. */
data class HlsFileByteRange(val length: Long, val offset: Long?)

/**
 * One `#EXT-X-KEY` that applies to the segments after it. Only `AES-128` is supported
 * (anything else, incl. SAMPLE-AES, is refused by the downloader); `NONE` clears the key.
 * [ivHex] is the playlist's literal IV value (`0x…`) when present — null means "derive
 * from the media sequence", per RFC 8216 §4.3.2.2.
 */
data class HlsFileKey(val method: String, val uri: String?, val ivHex: String?)

/** One media segment: its URI, duration, byte-range, and the key in force for it. */
data class HlsFileSegment(
    val index: Int,
    val uri: String,
    val durationSeconds: Double,
    val byteRange: HlsFileByteRange?,
    val key: HlsFileKey?,
)

/**
 * A parsed media playlist. [isVod] is true only when the playlist carries `#EXT-X-ENDLIST`
 * or `#EXT-X-PLAYLIST-TYPE:VOD` — a live/event playlist is never downloadable as a file.
 * [initSegmentUri] is the `#EXT-X-MAP` URI when present: its bytes open the output, so
 * the file is a `.mp4`; without it the output is a `.ts` concatenation.
 */
data class HlsFileMediaPlaylist(
    val segments: List<HlsFileSegment>,
    val mediaSequence: Int,
    val initSegmentUri: String?,
    val initByteRange: HlsFileByteRange?,
    val isVod: Boolean,
)

/** Playlist / segment size caps, the AirFlix values: a manifest is text, a segment is media. */
internal const val HLS_FILE_PLAYLIST_MAX_BYTES: Long = 4L * 1024L * 1024L
internal const val HLS_FILE_SEGMENT_MAX_BYTES: Long = 64L * 1024L * 1024L

/** How many playlist levels the downloader follows (master → variant → variant). */
internal const val HLS_FILE_MAX_PLAYLIST_LEVELS: Int = 3

/**
 * 3856 Keep total before bytes move: exact when every segment is a
 * byte range (manifest segment total), else duration x declared
 * rate (AVERAGE-BANDWIDTH, else peak discounted — peak is a VBR
 * ceiling). Null when the manifest proves neither. Pure.
 */
internal fun manifestTotalBytes(
    mediaPlaylistText: String,
    bandwidth: Long = 0L,
    averageBandwidth: Long = 0L,
): Long? {
    val playlist = HlsFilePlaylist.parseMediaPlaylist(mediaPlaylistText)
    if (playlist.segments.isEmpty()) return null
    if (playlist.segments.all { it.byteRange != null } &&
        (playlist.initSegmentUri == null || playlist.initByteRange != null)
    ) {
        return playlist.segments.sumOf { it.byteRange!!.length } +
            (playlist.initByteRange?.length ?: 0L)
    }
    val duration = playlist.segments.sumOf { it.durationSeconds }
    val rateBps = when {
        averageBandwidth > 0 -> averageBandwidth.toDouble()
        bandwidth > 0 -> bandwidth * 0.85
        else -> return null
    }
    if (duration <= 0) return null
    return (rateBps * duration / 8.0).toLong().takeIf { it > 0 }
}

object HlsFilePlaylist {

    /** True for a master playlist (it points at variants, not media segments). */
    fun isMaster(text: String): Boolean =
        text.lineSequence().any { it.trim().startsWith("#EXT-X-STREAM-INF") }

    /**
     * True only for a finished (VOD) playlist: `#EXT-X-ENDLIST` or
     * `#EXT-X-PLAYLIST-TYPE:VOD`. A live/event playlist has neither, and downloading it
     * would chase an endless playlist — refused, never fetched.
     */
    fun isVod(text: String): Boolean {
        var vod = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line == "#EXT-X-ENDLIST" -> return true
                line.startsWith("#EXT-X-PLAYLIST-TYPE:") ->
                    if (line.substringAfter(':').trim().equals("VOD", ignoreCase = true)) vod = true
            }
        }
        return vod
    }

    /** Every variant of a master playlist, in playlist order. */
    fun parseMasterVariants(text: String): List<HlsFileVariant> {
        val lines = text.lines()
        val out = ArrayList<HlsFileVariant>()
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (!line.startsWith("#EXT-X-STREAM-INF:")) continue
            val attrs = parseAttributes(line.substringAfter(':'))
            val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
            val average = (attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0L)
                .let { if (it <= 0L) 0L else if (bandwidth > 0 && it > bandwidth) bandwidth else it }
            val resolution = attrs["RESOLUTION"]?.trim()?.lowercase()
            val width = resolution?.substringBefore('x')?.toIntOrNull() ?: 0
            val height = resolution?.substringAfter('x', "")?.toIntOrNull() ?: 0
            val uri = lines.getOrNull(i + 1)?.trim().orEmpty()
            if (uri.isNotEmpty() && !uri.startsWith("#")) {
                out.add(
                    HlsFileVariant(
                        bandwidth, uri, average, width, height,
                        attrs["AUDIO"]?.trim()?.trim('"')?.takeIf { it.isNotEmpty() },
                        attrs["SUBTITLES"]?.trim()?.trim('"')?.takeIf { it.isNotEmpty() },
                    ),
                )
            }
        }
        return out
    }

    /**
     * Variant for a picked quality CATEGORY: 540 is 480 class, 692 is
     * 720 class, 1040 is 1080 class (QualityCategory spans). Highest
     * category at/below the picked category, then exact height, then
     * bandwidth. Null/unknown band returns null — never highest, never
     * whole-master size by accident. If no variant carries RESOLUTION,
     * lowest bandwidth is the only choice not proven to exceed band.
     * If every known variant category is above picked, null = refuse.
     */
    fun pickVariantForBand(text: String, band: String?): String? = variantForBand(text, band)?.uri

    fun variantForBand(text: String, band: String?): HlsFileVariant? {
        val variants = parseMasterVariants(text)
        if (variants.isEmpty()) return null
        val wantedLabel = QualityCategory.labelOf(band) ?: return null
        val wantedRank = QualityCategory.heightOf(wantedLabel) ?: return null
        val known = variants.filter { it.bandHeight > 0 }
        if (known.isEmpty()) return variants.minByOrNull { it.bandwidth }
        fun rank(v: HlsFileVariant): Int =
            QualityCategory.heightOf(QualityCategory.labelForHeight(v.bandHeight)) ?: Int.MAX_VALUE
        return known.filter { rank(it) <= wantedRank }
            .maxWithOrNull(
                compareBy<HlsFileVariant> { rank(it) }
                    .thenBy { it.bandHeight }
                    .thenBy { it.bandwidth },
            )
    }


    /** Every `#EXT-X-MEDIA` rendition a master playlist declares. */
    fun parseMediaRenditions(text: String): List<HlsMediaRendition> =
        text.lineSequence().mapNotNull { raw ->
            val line = raw.trim()
            if (!line.startsWith("#EXT-X-MEDIA:")) return@mapNotNull null
            val attrs = parseAttributes(line.substringAfter(':'))
            val type = attrs["TYPE"]?.trim()?.uppercase().orEmpty()
            val group = attrs["GROUP-ID"]?.trim()?.trim('"').orEmpty()
            if (type.isEmpty() || group.isEmpty()) return@mapNotNull null
            HlsMediaRendition(
                type = type,
                groupId = group,
                name = attrs["NAME"]?.trim()?.trim('"').orEmpty(),
                language = attrs["LANGUAGE"]?.trim()?.trim('"')?.takeIf { it.isNotEmpty() },
                uri = attrs["URI"]?.trim()?.trim('"')?.takeIf { it.isNotEmpty() },
                isDefault = attrs["DEFAULT"]?.trim().equals("YES", ignoreCase = true),
                forced = attrs["FORCED"]?.trim().equals("YES", ignoreCase = true),
            )
        }.toList()

    /**
     * The renditions a variant needs beside its own segments: the
     * DEFAULT audio of its AUDIO group (else the first), and preferred
     * subtitle renditions only. A master can carry 50+ subtitle
     * playlists; saving every one made Stranger Things download fail
     * before video bytes moved. Hindi/Urdu/English/default first.
     * Renditions without a URI are
     * muxed into the variant already — nothing separate to fetch.
     * Pure.
     */
    fun renditionsForVariant(
        renditions: List<HlsMediaRendition>,
        variant: HlsFileVariant?,
    ): List<HlsMediaRendition> {
        if (variant == null) return emptyList()
        val audio = variant.audioGroup?.let { group ->
            val inGroup = renditions.filter { it.isAudio && it.groupId == group && it.uri != null }
            inGroup.firstOrNull { it.isDefault } ?: inGroup.firstOrNull()
        }
        val subtitles = variant.subtitlesGroup?.let { group ->
            val all = renditions.filter { it.isSubtitles && it.groupId == group && it.uri != null }
            val preferred = listOf("hi", "ur", "en").mapNotNull { lang ->
                all.firstOrNull { it.language?.substringBefore("-") == lang }
            }
            (preferred + all.filter { it.isDefault }).distinctBy { it.uri }.take(3)
                .ifEmpty { all.take(1) }
        }.orEmpty()
        return listOfNotNull(audio) + subtitles
    }

    /**
     * 3902 truthful container from the segment type, not only the init
     * segment: an `#EXT-X-MAP` init means fragmented MP4; otherwise the
     * segment extension decides (.ts/.m2ts, .m4s/.mp4/.cmfv, .aac,
     * .vtt). Unknown extensions keep the HLS default (.ts) — the
     * completion sniff still renames by proven bytes. Pure.
     */
    fun containerExtension(playlist: HlsFileMediaPlaylist): String {
        if (playlist.initSegmentUri != null) return "mp4"
        val ext = playlist.segments.firstOrNull()?.uri
            ?.substringBefore('?')?.substringBefore('#')
            ?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return when (ext) {
            "ts", "m2ts", "mts" -> "ts"
            "m4s", "mp4", "m4v", "cmfv", "cmfa" -> "mp4"
            "aac" -> "aac"
            "mp3" -> "mp3"
            "vtt" -> "vtt"
            "srt" -> "srt"
            else -> "ts"
        }
    }

    /**
     * Exact total proof: every segment (and init) is a named byte
     * range and nothing is encrypted (decrypted bytes differ by
     * padding, so an encrypted range sum is not the saved size).
     */
    fun exactTotalBytes(playlist: HlsFileMediaPlaylist): Long? =
        if (playlist.segments.isNotEmpty() &&
            playlist.segments.all { it.byteRange != null && it.key == null } &&
            (playlist.initSegmentUri == null || playlist.initByteRange != null)
        ) {
            playlist.segments.sumOf { it.byteRange!!.length } +
                (playlist.initByteRange?.length ?: 0L)
        } else {
            null
        }

    /**
     * Parse a media playlist: segments with their durations, byte-ranges and the key in
     * force for each, the `#EXT-X-MAP` init segment, the media sequence, and the VOD flag.
     * An `#EXT-X-BYTERANGE` without an offset continues where the previous sub-range of
     * the same file ended (RFC 8216 §4.3.2.2); a first offset-less range starts at 0.
     */
    fun parseMediaPlaylist(text: String): HlsFileMediaPlaylist {
        val segments = ArrayList<HlsFileSegment>()
        var mediaSequence = 0
        var initSegmentUri: String? = null
        var initByteRange: HlsFileByteRange? = null
        var vod = false
        var pendingDuration = 0.0
        var pendingByteRange: HlsFileByteRange? = null
        var currentKey: HlsFileKey? = null
        // Last sub-range end per file, for offset-less BYTERANGE continuation.
        val lastEndByUri = HashMap<String, Long>()
        var index = 0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> { /* skip blank */ }
                line == "#EXT-X-ENDLIST" -> vod = true
                line.startsWith("#EXT-X-PLAYLIST-TYPE:") ->
                    if (line.substringAfter(':').trim().equals("VOD", ignoreCase = true)) vod = true
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    mediaSequence = line.substringAfter(':').trim().toIntOrNull() ?: 0
                line.startsWith("#EXT-X-MAP:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    initSegmentUri = attrs["URI"]?.takeIf { it.isNotEmpty() }
                    initByteRange = attrs["BYTERANGE"]?.let { parseByteRange(it) }
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.trim().orEmpty()
                    currentKey = if (method.equals("NONE", ignoreCase = true)) {
                        null
                    } else {
                        HlsFileKey(method = method, uri = attrs["URI"], ivHex = attrs["IV"])
                    }
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    pendingByteRange = parseByteRange(line.substringAfter(':'))
                }
                line.startsWith("#EXTINF:") -> {
                    pendingDuration = line.substringAfter(':').substringBefore(',').trim()
                        .toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#") -> { /* other tags: not a segment */ }
                else -> {
                    // A segment URI. Resolve an offset-less byte-range against the
                    // previous sub-range of the same file; a first one starts at 0.
                    val range = pendingByteRange?.let { br ->
                        if (br.offset != null) br
                        else HlsFileByteRange(br.length, lastEndByUri[line] ?: 0L)
                    }
                    if (range != null) {
                        lastEndByUri[line] = range.offset!! + range.length
                    }
                    segments.add(
                        HlsFileSegment(
                            index = index,
                            uri = line,
                            durationSeconds = pendingDuration,
                            byteRange = range,
                            key = currentKey,
                        ),
                    )
                    index++
                    pendingDuration = 0.0
                    pendingByteRange = null
                }
            }
        }
        return HlsFileMediaPlaylist(
            segments = segments,
            mediaSequence = mediaSequence,
            initSegmentUri = initSegmentUri,
            initByteRange = initByteRange,
            isVod = vod,
        )
    }

    /**
     * Structural playlist signature: segment count/durations/byte-ranges,
     * media sequence and init range only. Signed segment URLs and the
     * minted base URL change on every re-mint of the SAME copy; hashing
     * them made every resume stale and restarted downloads from zero
     * (Eetha 18 Dec). A different copy differs in structure; the caller
     * also checks exact on-disk length against the checkpoint.
     */
    fun playlistSignature(baseUrl: String, playlistText: String): String {
        val pl = parseMediaPlaylist(playlistText)
        val digest = MessageDigest.getInstance("SHA-256")
        val shape = buildString {
            append(pl.mediaSequence).append('|').append(pl.isVod).append('|')
            append(pl.initSegmentUri != null).append('|')
            append(pl.initByteRange?.length).append(':').append(pl.initByteRange?.offset).append('|')
            for (seg in pl.segments) {
                append(seg.index).append(':')
                append(String.format(java.util.Locale.US, "%.3f", seg.durationSeconds)).append(':')
                append(seg.byteRange?.length).append(':').append(seg.byteRange?.offset).append(':')
                append(seg.key?.method).append(';')
            }
        }
        digest.update(shape.toByteArray(Charsets.UTF_8))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Parse an `#EXT-X-BYTERANGE:n[@offset]` value. A bare `n` keeps a null offset, and
     * the caller resolves it (the media parser continues the previous sub-range of the
     * same file; the init segment starts at 0).
     */
    internal fun parseByteRange(value: String): HlsFileByteRange? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split('@')
        val length = parts.getOrNull(0)?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val offset = parts.getOrNull(1)?.toLongOrNull()?.takeIf { it >= 0 }
        return HlsFileByteRange(length, offset)
    }

    /**
     * Parse a comma-separated `KEY=VALUE` attribute list where values may be quoted
     * (`URI="https://…"`, `IV=0x…`). Quotes are stripped; a bare value is kept as-is.
     */
    internal fun parseAttributes(value: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < value.length) {
            val eq = value.indexOf('=', i)
            if (eq < 0) break
            val key = value.substring(i, eq).trim()
            var j = eq + 1
            val parsed: String
            if (j < value.length && value[j] == '"') {
                val close = value.indexOf('"', j + 1)
                if (close < 0) break
                parsed = value.substring(j + 1, close)
                j = close + 1
            } else {
                val comma = value.indexOf(',', j)
                if (comma < 0) {
                    parsed = value.substring(j).trim()
                    j = value.length
                } else {
                    parsed = value.substring(j, comma).trim()
                    j = comma + 1
                }
            }
            if (key.isNotEmpty()) out[key] = parsed
            i = j
            while (i < value.length && (value[i] == ',' || value[i].isWhitespace())) i++
        }
        return out
    }
}
