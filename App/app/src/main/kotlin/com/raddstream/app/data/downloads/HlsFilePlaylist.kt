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
    /** EXT-X-DISCONTINUITY preceded this segment. */
    val discontinuity: Boolean = false,
    /** EXT-X-MAP init in force for this segment (changes mid-playlist). */
    val initSegmentUri: String? = null,
    val initByteRange: HlsFileByteRange? = null,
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

/** Segment-count cap: a 4 MB playlist can name ~100k segments and
 *  turn package-playlist rewrites/checkpoints into disk churn. */
internal const val HLS_FILE_MAX_SEGMENTS: Int = 20_000

/** Distinct EXT-X-MAP inits prefetched/held: MAP rotation is rare. */
internal const val HLS_FILE_MAX_DISTINCT_INITS: Int = 64

/** Distinct AES keys cached for one transfer. */
internal const val HLS_FILE_MAX_DISTINCT_KEYS: Int = 256

/** Init segment cap: an fMP4 init is small, never a whole film. */
internal const val HLS_FILE_INIT_MAX_BYTES: Long = 16L * 1024L * 1024L

/** Whole-transfer cap, aligned with the storage per-file cap. */
internal const val HLS_FILE_TOTAL_MAX_BYTES: Long = 10L * 1024L * 1024L * 1024L

/** Free-space reserve kept after every append, so a download can
 *  never be the thing that fills the phone to zero. */
internal const val HLS_FILE_DISK_RESERVE_BYTES: Long = 128L * 1024L * 1024L

/**
 * Ordered-window width from the largest segment size known/observed.
 * Unknown-size segments start narrow (2): six unknown segments could
 * each be the 64 MB cap in RAM at once. Once real sizes are observed
 * small, the window widens back up. Pure.
 */
internal fun hlsSegmentWindowFor(largestKnownBytes: Long, requestedWindow: Int): Int {
    val bySize = when {
        largestKnownBytes <= 0L -> 2
        largestKnownBytes > 16L * 1024 * 1024 -> 1
        largestKnownBytes > 8L * 1024 * 1024 -> 2
        largestKnownBytes > 4L * 1024 * 1024 -> 3
        else -> HLS_SEGMENT_WINDOW
    }
    return minOf(bySize, requestedWindow).coerceIn(1, HLS_SEGMENT_WINDOW)
}

/** True when appending [nextBytes] keeps the disk reserve + total cap. Pure. */
internal fun hlsDiskAllowsAppend(
    downloadedBytes: Long,
    nextBytes: Long,
    availableBytes: Long?,
): Boolean {
    if (nextBytes < 0L || downloadedBytes < 0L) return false
    if (downloadedBytes > HLS_FILE_TOTAL_MAX_BYTES - nextBytes) return false
    if (availableBytes != null &&
        availableBytes < nextBytes + HLS_FILE_DISK_RESERVE_BYTES
    ) return false
    return true
}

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
        return playlist.segments.sumOf { it.byteRange?.length ?: 0L } +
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

    // English names and ISO 639-2 forms for the languages this
    // catalog carries, collapsed to the primary subtag manifests
    // declare. Only tabled languages map; anything else compares
    // as its own 2-3 letter primary, never an invented mapping.
    private val RENDITION_LANGUAGE_ALIASES: Map<String, String> = mapOf(
        "hindi" to "hi", "hin" to "hi",
        "urdu" to "ur", "urd" to "ur",
        "english" to "en", "eng" to "en",
        "tamil" to "ta", "tam" to "ta",
        "telugu" to "te", "tel" to "te",
        "malayalam" to "ml", "mal" to "ml",
        "kannada" to "kn", "kan" to "kn",
        "bengali" to "bn", "ben" to "bn", "bangla" to "bn",
        "marathi" to "mr", "mar" to "mr",
        "punjabi" to "pa", "pan" to "pa",
        "gujarati" to "gu", "guj" to "gu",
        "arabic" to "ar", "ara" to "ar",
        "spanish" to "es", "spa" to "es",
        "french" to "fr", "fra" to "fr", "fre" to "fr",
        "german" to "de", "deu" to "de", "ger" to "de",
        "japanese" to "ja", "jpn" to "ja",
        "korean" to "ko", "kor" to "ko",
        "chinese" to "zh", "zho" to "zh", "chi" to "zh",
        "russian" to "ru", "rus" to "ru",
        "portuguese" to "pt", "por" to "pt",
        "italian" to "it", "ita" to "it",
        "turkish" to "tr", "tur" to "tr",
        "persian" to "fa", "fas" to "fa", "per" to "fa", "farsi" to "fa",
        "pashto" to "ps", "pus" to "ps",
        "sinhala" to "si", "sin" to "si",
        "nepali" to "ne", "nep" to "ne",
        "assamese" to "as", "asm" to "as",
        "odia" to "or", "ori" to "or", "oriya" to "or",
    )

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

    /**
     * Lowest known variant in a master, or null. Download saver
     * fallback only: when every variant sits ABOVE the picked band
     * (streamhg 1080-only master, 480/720 pick) refusing forever as
     * "transient" saves nothing and lies about the cause; the saver
     * takes this lowest variant and relabels the row to its real
     * band, never silently under the picked label.
     */
    fun lowestVariant(text: String): HlsFileVariant? {
        val known = parseMasterVariants(text).filter { it.bandHeight > 0 }
        if (known.isEmpty()) return parseMasterVariants(text).minByOrNull { it.bandwidth }
        return known.minWithOrNull(
            compareBy<HlsFileVariant> { it.bandHeight }.thenBy { it.bandwidth },
        )
    }

    /**
     * The variant a download saver actually saves: [variantForBand]
     * (category at/below the pick), else — only when a readable band
     * was picked and every known variant sits above it (streamhg
     * 1080-only master, 480/720 pick) — the lowest variant. Refusing
     * that master forever saved nothing; stepping up saves the
     * smallest real file. A null/unreadable band never steps up:
     * no pick means no licence to save any size, so the saver keeps
     * its honest refuse. Both saver engines (CacheCoordinator keep
     * and HlsFileDownloader device download) must use this one
     * rule — 6467009 stepped up only the keep engine, so the device
     * download still refused the same master play had just played.
     */
    fun saverVariantForBand(text: String, band: String?): HlsFileVariant? =
        variantForBand(text, band)
            ?: if (QualityCategory.labelOf(band) != null) lowestVariant(text) else null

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
     * viewer's selected audio language when named (else the DEFAULT
     * audio of its AUDIO group, else the first), the selected
     * subtitle language first, and preferred subtitle renditions
     * only. A master can carry 50+ subtitle
     * playlists; saving every one made Stranger Things download fail
     * before video bytes moved. Hindi/Urdu/English/default first.
     * Renditions without a URI are
     * muxed into the variant already — nothing separate to fetch.
     * Pure.
     */
    fun renditionsForVariant(
        renditions: List<HlsMediaRendition>,
        variant: HlsFileVariant?,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
    ): List<HlsMediaRendition> {
        if (variant == null) return emptyList()
        // Selected-track plumbing: a language the viewer already
        // picked for playback outranks the manifest DEFAULT, so the
        // saved file carries the sound and subtitles they were
        // actually using. No match (or no selection) keeps the old
        // default-first behaviour exactly.
        val audio = variant.audioGroup?.let { group ->
            val inGroup = renditions.filter { it.isAudio && it.groupId == group && it.uri != null }
            val selected = inGroup.filter { renditionMatchesLanguage(it, selectedAudioLanguage) }
            selected.firstOrNull { it.isDefault } ?: selected.firstOrNull()
                ?: inGroup.firstOrNull { it.isDefault } ?: inGroup.firstOrNull()
        }
        val subtitles = variant.subtitlesGroup?.let { group ->
            val all = renditions.filter { it.isSubtitles && it.groupId == group && it.uri != null }
            val selected = all.filter { renditionMatchesLanguage(it, selectedSubtitleLanguage) }
            val preferred = listOf("hi", "ur", "en").mapNotNull { lang ->
                all.firstOrNull { renditionMatchesLanguage(it, lang) }
            }
            // The selected subtitle is guaranteed a slot (first),
            // even when it is outside the hi/ur/en preference list
            // and the three-slot cap would otherwise crowd it out.
            (selected + preferred + all.filter { it.isDefault })
                .distinctBy { it.uri }.take(3)
                .ifEmpty { all.take(1) }
        }.orEmpty()
        return listOfNotNull(audio) + subtitles
    }

    /**
     * Vidara corrupt-audio fallback (31 Dec 2026): the other audio
     * renditions of the variant's AUDIO group, in fallback order —
     * DEFAULT first, then manifest order — excluding the chosen one.
     * Used only when the chosen rendition's segments prove corrupt;
     * the saved sidecar then honestly names the fallback language.
     * Pure.
     */
    fun audioFallbacksForVariant(
        renditions: List<HlsMediaRendition>,
        variant: HlsFileVariant?,
        chosen: HlsMediaRendition?,
    ): List<HlsMediaRendition> {
        val group = variant?.audioGroup ?: return emptyList()
        val inGroup = renditions.filter {
            it.isAudio && it.groupId == group && it.uri != null && it.uri != chosen?.uri
        }
        return inGroup.filter { it.isDefault } + inGroup.filter { !it.isDefault }
    }

    // Language match for a selected track: compare primary subtags
    // (hi-IN matches hi, hin matches Hindi) and fall back to the
    // rendition NAME when the manifest carries no LANGUAGE. Pure.
    internal fun renditionMatchesLanguage(
        rendition: HlsMediaRendition,
        selected: String?,
    ): Boolean {
        val wanted = normalizeRenditionLanguage(selected) ?: return false
        val declared = normalizeRenditionLanguage(rendition.language)
        if (declared != null && declared != "und") return declared == wanted
        return normalizeRenditionLanguage(rendition.name) == wanted
    }

    // Collapse a language spelling to its primary code: region and
    // variant subtags drop, common English names map to their code,
    // and the 639-2 forms of the catalog languages map back to the
    // 639-1 primary the manifests usually declare. Null for blank
    // or non-language text (a rendition name like "Commentary").
    internal fun normalizeRenditionLanguage(raw: String?): String? {
        val primary = raw?.trim()?.lowercase()
            ?.substringBefore('-')?.substringBefore('_')
            ?.takeWhile { it in 'a'..'z' }
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return RENDITION_LANGUAGE_ALIASES[primary]
            ?: primary.takeIf { it.length in 2..3 }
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
            playlist.segments.sumOf { it.byteRange?.length ?: 0L } +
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
        var pendingDiscontinuity = false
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
                line == "#EXT-X-DISCONTINUITY" -> pendingDiscontinuity = true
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
                        lastEndByUri[line] = (range.offset ?: 0L) + range.length
                    }
                    segments.add(
                        HlsFileSegment(
                            index = index,
                            uri = line,
                            durationSeconds = pendingDuration,
                            byteRange = range,
                            key = currentKey,
                            discontinuity = pendingDiscontinuity,
                            initSegmentUri = initSegmentUri,
                            initByteRange = initByteRange,
                        ),
                    )
                    index++
                    pendingDuration = 0.0
                    pendingByteRange = null
                    pendingDiscontinuity = false
                }
            }
        }
        return HlsFileMediaPlaylist(
            segments = segments,
            mediaSequence = mediaSequence,
            // First MAP in force, not the last: a mid-playlist MAP
            // change belongs to its segments (each carries its own
            // init above); the playlist-level init is segment 0's.
            initSegmentUri = segments.firstOrNull()?.initSegmentUri ?: initSegmentUri,
            initByteRange = segments.firstOrNull()?.initByteRange ?: initByteRange,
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
                append(seg.key?.method).append(':')
                append(if (seg.discontinuity) 1 else 0).append(':')
                append(seg.initSegmentUri != null).append(':')
                append(seg.initByteRange?.length).append(':')
                append(seg.initByteRange?.offset).append(';')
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
