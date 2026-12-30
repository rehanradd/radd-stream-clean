package com.raddstream.app.player

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.net.URLEncoder
import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkAssessment
import com.raddstream.app.network.models.LinkClassification
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.SourceDetail
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan

/**
 * Client-side model of the backend **PlayBundle** contract
 * (`Fast_Fetch/API_V2.md` §5 — "an ordered, self-describing failover plan").
 *
 * The same shapes are produced by the v2 `POST /api/v2/play` endpoint and, for the current
 * v1 server, synthesized from the links the catalog already holds with
 * [PlaybackBundle.Companion.forStreamHandle] / [PlaybackBundle.Companion.forCandidates].
 * URL fields are plain strings so this file stays JVM-unit-testable; conversion to `MediaItem`
 * happens in `PlaybackMediaItemFactory.kt`.
 *
 * WHAT A URL FIELD ON THESE TYPES MEANS NOW: it is OUR OWN
 * `<server>/api/v1/stream?id=<handle>` redirector, and nothing else. The upstream address is
 * not on any type in this file, so no player, download, share or external hand-off can be
 * pointed at it — `ApiProvider.kt`'s same-origin guard is the second lock.
 *
 * Gson note (mirrors the Models.kt caveats in App/AGENTS.md §6): fields are nullable/defaulted
 * so a *partial* server payload never crashes the player. Unknown enum wire values decode to
 * `UNKNOWN` (API_V2 §10.5 requires clients to tolerate new enum values).
 */

/** Descriptor of the *print* (release) this rendition comes from — `cat_releases` slice. */
data class PrintInfo(
    @SerializedName("label") val label: String? = null,
    @SerializedName("resolution") val resolution: String? = null,
    @SerializedName("source_tag") val sourceTag: String? = null,
    @SerializedName("codec") val codec: String? = null,
    @SerializedName("hdr") val hdr: List<String> = emptyList(),
    @SerializedName("edition") val edition: String? = null,
    @SerializedName("quality_score") val qualityScore: Int = 0,
    @SerializedName("size_bytes") val sizeBytes: Long = 0L,
    @SerializedName("watermarked") val watermarked: Boolean = false,
    @SerializedName("official_print") val officialPrint: Boolean = false,
    /** Audio codecs named by the print (e.g. ["dts","eac3"]) — used for device-capability hints. */
    @SerializedName("audio_codecs") val audioCodecs: List<String> = emptyList(),
) {
    /**
     * Short human label for the top-bar "playing" chip: the quality rung and how it was captured.
     * Session 121 (P-7): when nothing about the quality is known this returns "" — it used to
     * fall back to the print's `label`, which is the TITLE, so the player printed
     * "Quality: Ali Baba aur 40 Bhoot". A title is not a quality; saying nothing is.
     */
    fun summary(): String {
        val parts = listOfNotNull(
            resolution?.takeIf { it.isNotBlank() && it != "unknown" },
            sourceTag?.takeIf { it.isNotBlank() && it != "unknown" }?.replace('_', ' '),
            codec?.takeIf { it.isNotBlank() && it != "unknown" }?.uppercase(),
        )
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else ""
    }

    /**
     * Bitrate language in the viewer's words — the Netflix-style half of the label. Derived
     * from the descriptor fields the backend already ranks on (resolution, capture source,
     * whether the print is an official distribution copy), never from who hosts anything.
     * Null when the print names no resolution, because guessing a quality is worse than
     * saying nothing.
     */
    fun bitrateClass(): String? {
        val rung = resolution?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "unknown" }
            ?: return null
        val tag = sourceTag?.trim()?.lowercase().orEmpty()
        val camCopy = !officialPrint || watermarked || tag in CAM_TAGS
        return when (rung) {
            "2160p", "4k", "uhd" -> if (camCopy) "Normal quality" else "High quality"
            "1080p", "full hd" -> if (camCopy) "Normal quality" else "High quality"
            "720p", "hd" -> "Normal quality"
            "480p", "sd", "unknown_resolution" -> "Save data"
            else -> "Normal quality"
        }
    }

    /** Quality rung + bitrate class, e.g. "1080p · High bitrate". */
    fun qualityLine(): String =
        listOfNotNull(
            resolution?.takeIf { it.isNotBlank() && it != "unknown" },
            bitrateClass(),
        ).joinToString(" · ")

    private companion object {
        val CAM_TAGS = setOf("cam", "telesync", "telecine", "hdtc", "ppv")
    }
}

/** The concrete playable endpoint and its measured properties (`playback` block of §8.1). */
data class PlaybackInfo(
    /**
     * OUR OWN redirector — `/api/v1/stream?id=<handle>` on the server the app is connected to.
     * Nullable exactly as in the API_V2.md §8.1 annotated example: a rank can carry
     * `"play_url": null` when the link has no address of ours at all. Gson injects explicit
     * JSON nulls regardless of Kotlin nullability, so declaring this non-null would be a lie
     * that NPEs the first blank-check in failover.
     *
     * There is deliberately no field on this type that could hold an upstream URL: the server
     * stopped serving one, the model stopped declaring one, and an unknown JSON key is ignored.
     */
    @SerializedName("play_url") val playUrl: String? = null,
    /** The opaque handle [playUrl] resolves. The only identity a link has on the public edge. */
    @SerializedName("stream_id") val streamId: String? = null,
    /** Ours, in the viewer's words: "Fast direct" | "Standard". Never a hoster name. */
    @SerializedName("label") val label: String? = null,
    /** §8.3: true = this link breaks over cleartext. Never downgrade; skip if https impossible. */
    @SerializedName("requires_https") val requiresHttps: Boolean = false,
    @SerializedName("protocol") val protocol: String? = null, // hls | progressive | dash | html
    @SerializedName("container") val container: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
    @SerializedName("http_headers") val httpHeaders: Map<String, String> = emptyMap(),
    // Evidence-based flags, "null until probed" per §8.1 — null means unknown, not yes/no.
    @SerializedName("seekable") val seekable: Boolean? = null,
    @SerializedName("accepts_ranges") val acceptsRanges: Boolean? = null,
    @SerializedName("resumable") val resumable: Boolean = false,
    @SerializedName("cors_open") val corsOpen: Boolean = false,
    @SerializedName("expires_at") val expiresAt: Long? = null, // epoch seconds; null = durable
    @SerializedName("ephemeral") val ephemeral: Boolean = false,
    @SerializedName("score") val score: Int = 0,
    @SerializedName("kind") val kind: String? = null,
    @SerializedName("playability") val playabilityWire: String? = null,
    @SerializedName("drm") val drm: Map<String, String>? = null,
    /**
     * The runner-ups of OUR OWN rung, as handles only (`backup_handles` on the ladder).
     * They are never displayed: they exist so a 403 from one CDN becomes an instant,
     * silent hop at the same quality and the same position instead of an error dialog.
     */
    @SerializedName("backup_handles")
    val backupStreamIds: List<String> = emptyList(),
    /** 3849: host label for display (per-host verdicts), when the server sends one. */
    @SerializedName("host") val host: String? = null,
    /** Split A/V minted on device: separate audio stream to merge
     *  beside playUrl. Local mint state only, never wire/persisted. */
    @Transient val separateAudioUrl: String? = null,
) {
    fun playabilityOrUnknown(): Playability = Playability.fromWire(playabilityWire)
    /**
     * HLS truth from every word the wire carries (24 Dec 2026 tracks
     * lane): protocol aliases the recipe wire already normalises
     * ("manifest", "m3u8", "apple_hls"), the container word, the mime
     * word, and the minted master.txt/playlist.txt shape. Before this,
     * a rank with protocol="manifest" or container="m3u8" and an
     * extensionless redirector address was opened by the progressive
     * reader and blacked on `#EXTM3U`. The address check is PATH-only:
     * ".m3u8" inside a query token of an .mp4 is not a manifest.
     * An explicit progressive word/container outvotes address noise.
     */
    fun isHls(): Boolean = shape() == "hls"

    /** The same question for DASH — mirrors [isHls] word for word. */
    fun isDash(): Boolean = shape() == "dash"

    /**
     * The resolved protocol word (`hls` | `dash` | `progressive`)
     * every downstream door must believe — download included.
     * Reading the raw [protocol] field alone lost a DASH copy
     * proven only by its MIME/kind/container/address, and the
     * download gate then treated it as saveable. Null = unproven.
     */
    fun resolvedProtocol(): String? = shape()

    /** MIME riding beside [resolvedProtocol]: served verbatim
     * when it agrees, canonical manifest MIME for hls/dash. */
    fun resolvedMimeType(): String? = ladderMimeFor(shape(), mimeType)

    /**
     * One shape answer, so a copy can never be HLS and DASH at
     * once (27 Dec 2026: protocol=dash + container=m3u8 read both,
     * and the manifest MIME picker silently chose HLS). Order:
     * an explicit adaptive protocol wins every conflict; a
     * measured manifest mime outranks a progressive word (the
     * LinkClassification rule); progressive protocol outranks
     * container/address noise; container outranks address; the
     * address PATH is last and query tokens never count.
     */
    private fun shape(): String? {
        val proto = ladderShapeWord(protocol)
        if (proto == "hls" || proto == "dash") return proto
        val mime = ladderShapeWord(mimeType)
        if (mime == "hls" || mime == "dash") return mime
        // Kind word (`dash`/`dash_manifest`/`manifest`): a copy
        // proven DASH only by kind met the progressive reader
        // and the download saver as if it were a file.
        val kindWord = ladderShapeWord(kind)
        if (kindWord == "hls" || kindWord == "dash") return kindWord
        if (proto == "progressive") return proto
        ladderShapeWord(container)?.let { return it }
        if (mime == "progressive") return mime
        val path = playUrl?.trim()?.lowercase()
            ?.substringBefore('#')?.substringBefore('?').orEmpty()
        return when {
            path.endsWith(".m3u8") || path.endsWith("/master.txt") ||
                path.endsWith("/playlist.txt") -> "hls"
            path.endsWith(".mpd") -> "dash"
            else -> null
        }
    }

    /** URL rot guard: expires_at is epoch **seconds** in the wire contract. */
    fun isExpired(nowEpochMillis: Long): Boolean =
        expiresAt != null && nowEpochMillis / 1000L >= expiresAt!!
}

/**
 * G5 (9 Dec 2026): the ladder a bundle carries on its own — one rung per
 * distinct print resolution, best rank first — for a play with no staged
 * ladder (a deep link, or a bundle the detail screen never staged). The
 * director arms on this so Auto still owns the start instead of the
 * bundle's first rendition (the server's best, often 1080p) playing
 * unmodified. A rendition with no resolution band or no handle of ours
 * names no rung. Pure: no player, no network, JVM-testable.
 */
internal fun bundleLadderRungs(bundle: PlaybackBundle): List<LadderRung> =
    bundle.renditions.mapNotNull { rendition ->
        val band = rendition.print.resolution?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val streamId = rendition.playback.streamId?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        LadderRung(
            band = band,
            streamId = streamId,
            backupHandles = rendition.playback.backupStreamIds,
            label = rendition.playback.label,
            hostName = com.raddstream.app.player.recipe.RecipePlan.cleanHostName(rendition.playback.host),
            sizeBytes = rendition.print.sizeBytes.takeIf { it > 0L },
            // isHls round-trip truth: true only for proven HLS,
            // false only for proven non-HLS shape, null when
            // shape was never proven. False must not become a
            // progressive claim on the way back.
            isHls = when (rendition.playback.resolvedProtocol()) {
                "hls" -> true
                "dash", "progressive" -> false
                else -> null
            },
            // Protocol + MIME ride the rung: isHls alone folded
            // a DASH rendition into HLS (true) or progressive
            // (false) on every later quality switch/download.
            protocol = rendition.playback.resolvedProtocol(),
            mimeType = rendition.playback.resolvedMimeType(),
            expiresAtEpochSeconds = rendition.playback.expiresAt,
            // APK4643: bundle subtitle rows are this copy's proof;
            // absence stays unknown, never proven-none.
            subtitleTruth = if (rendition.tracks.subtitles.isNotEmpty()) {
                "manifest_proven"
            } else {
                null
            },
        )
    }.distinctBy { it.band }

// Retarget install-complete-or-clear (Batch A): when playback
// moves to a different copy, every copy fact is installed from
// the new copy or cleared to unknown. Nothing copy-specific
// (expiry, headers, container, tracks, DRM, backups, host,
// seekable/range, score, kind, playability, print codec/size)
// is inherited from the copy being left. Rank/release slot and
// the title label are the only survivors. Pure.
internal fun PlaybackRendition.retargetedToRung(
    rung: LadderRung,
    playUrl: String,
    headers: Map<String, String> = rung.headers,
): PlaybackRendition = copy(
    print = PrintInfo(
        label = print.label,
        resolution = rung.band,
        sizeBytes = rung.sizeBytes ?: 0L,
    ),
    playback = PlaybackInfo(
        playUrl = playUrl,
        streamId = rung.streamId,
        label = rung.label,
        protocol = rung.resolvedProtocol,
        mimeType = rung.resolvedMimeType,
        httpHeaders = headers,
        expiresAt = rung.expiresAtEpochSeconds,
        backupStreamIds = rung.backupHandles
            .map { it.trim() }
            .filter { it.isNotBlank() && it != rung.streamId }
            .distinct(),
        host = rung.hostName,
    ),
    tracks = TracksInfo(),
    coverage = Coverage(),
)

// Backup hop: same rung, different copy. Band and the rung
// shape (protocol/MIME, the backup-compatibility precondition)
// survive; every other copy fact clears, and the failed
// handles do not ride along as future backups. Pure.
internal fun PlaybackRendition.retargetedToBackup(
    playUrl: String,
    streamId: String,
    headers: Map<String, String> = emptyMap(),
): PlaybackRendition {
    val remaining = playback.backupStreamIds
        .dropWhile { it != streamId }.drop(1)
        .filter { it.isNotBlank() && it != streamId }
        .distinct()
    return copy(
        print = PrintInfo(
            label = print.label,
            resolution = print.resolution,
        ),
        playback = PlaybackInfo(
            playUrl = playUrl,
            streamId = streamId,
            label = playback.label,
            protocol = playback.resolvedProtocol(),
            mimeType = playback.resolvedMimeType(),
            backupStreamIds = remaining,
            // Backup copy keeps its own staged identity; empty
            // headers here sent it naked to hotlink-gated hosts.
            httpHeaders = headers,
        ),
        tracks = TracksInfo(),
        coverage = Coverage(),
    )
}

/**
 * The same redirector addressed by a different handle.
 *
 * A silent failover must not widen what the app is allowed to play, so this only
 * rewrites OUR OWN stream route (`/api/v1/stream?id=<handle>`) and refuses anything
 * else, returning null when the address is not ours to rewrite. The handle is
 * url-encoded on the way in: it is base64-ish noise from the server, and a `+` or
 * `=` in it must not become a query separator.
 */
internal fun streamUrlForHandle(
    playUrl: String?,
    handle: String,
    qualityBand: String? = null,
    replaceQuality: Boolean = false,
): String? {
    val url = playUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val candidate = handle.trim()
    if (candidate.isEmpty()) return null
    if (!url.contains(STREAM_ROUTE)) return null
    val encoded = URLEncoder.encode(candidate, "UTF-8")
    var rewritten = url.replaceFirst(Regex("([?&])id=[^&#]*"), "$1id=" + encoded)
    if (rewritten == url) return null
    if (replaceQuality) {
        // Auto-lock truth: a handle swap onto another rung must not keep
        // the old rung's &quality= (initial Auto 480p swap kept 1080p).
        // Strip any stale quality, then name the rung actually playing;
        // a null band strips only (caller does not know the band).
        rewritten = rewritten.replace(Regex("([?&])quality=[^&#]*&?")) { it.groupValues[1] }
            .replace("?&", "?").trimEnd('?', '&')
        val band = qualityBand?.trim()?.takeIf { it.isNotEmpty() }
        if (band != null) {
            val sep = if ("?" in rewritten) "&" else "?"
            rewritten += sep + "quality=" + URLEncoder.encode(band, "UTF-8")
        }
    }
    return rewritten.takeIf { it.contains(STREAM_ROUTE) && it.contains("id=$encoded") }
}


/**
 * 3926 offline P0: a downloaded/kept copy handed to the local player is
 * NOT always a progressive file. An HLS keep serves its manifest URL
 * (cache-backed, often extensionless/signed), and an HLS-to-file save
 * lands as .ts. Labelling every local copy "progressive" sent playlists
 * to the progressive extractor -> "Can't play this copy" in airplane
 * mode. Classify from the address itself; unknown stays unknown
 * with no mime so Media3 sniffs the container bytes. Pure.
 */
internal fun localPlaybackProtocolMime(
    uri: String,
    fileName: String? = null,
    rowMimeType: String? = null,
): Pair<String, String?> {
    val clean = uri.trim().lowercase().substringBefore('#')
    // Revyl offline flaw: a MediaStore content URI carries no
    // extension, so classification fell to unknown and the row's
    // stored MIME decided the reader — a manifest MIME left from
    // enqueue sent merged TS bytes to the HLS reader, stuck
    // Loading with --:-- in airplane mode. The row fileName
    // carries the proven container extension; classify by it
    // when the address itself is extensionless, and never let a
    // manifest MIME label a local file whose name/address does
    // not prove a playlist.
    val uriPath = clean.substringBefore('?')
    val namePath = fileName?.trim()?.lowercase()?.substringBefore('#')
        ?.substringBefore('?').orEmpty()
    val path = if ('.' in uriPath.substringAfterLast('/')) uriPath else namePath
    val rowMime = rowMimeType?.trim()?.lowercase()
        ?.substringBefore(';')?.trim()
        ?.takeIf { it.startsWith("video/") && "mpegurl" !in it && "mpd" !in it }
    // Batch B: a remote address alone proves no shape. Unknown
    // stays unknown (no MIME, Media3 sniffs) instead of being
    // crowned HLS; only a playlist path proves HLS here.
    return when {
        path.endsWith(".m3u8") || ".m3u8?" in clean ||
            path.endsWith("/master.txt") ||
            path.endsWith("/playlist.txt") ->
            "hls" to "application/x-mpegURL"
        path.endsWith(".mpd") || ".mpd?" in clean ->
            "dash" to "application/dash+xml"
        path.endsWith(".ts") || path.endsWith(".m2ts") ||
            path.endsWith(".mts") ->
            "progressive" to "video/mp2t"
        path.endsWith(".mkv") -> "progressive" to "video/x-matroska"
        path.endsWith(".webm") -> "progressive" to "video/webm"
        path.endsWith(".mov") -> "progressive" to "video/quicktime"
        path.endsWith(".avi") -> "progressive" to "video/x-msvideo"
        path.endsWith(".mpg") || path.endsWith(".mpeg") ->
            "progressive" to "video/mpeg"
        path.endsWith(".3gp") -> "progressive" to "video/3gpp"
        path.endsWith(".flv") -> "progressive" to "video/x-flv"
        path.endsWith(".wmv") -> "progressive" to "video/x-ms-wmv"
        path.endsWith(".ogv") -> "progressive" to "video/ogg"
        path.endsWith(".mp4") || path.endsWith(".m4v") ->
            "progressive" to "video/mp4"
        else -> if (rowMime != null) "progressive" to rowMime
        else "unknown" to null
    }
}

/**
 * Next local start-recovery stage for a downloaded file stuck at
 * Loading: 0 -> 1 (drop merged sidecar/subtitle legs), 1 -> 2
 * (also restart at 0, escaping a resume seek into an unseekable
 * merged file), 2 -> null (spent; honest give-up). Pure.
 */
internal fun localStartRecoveryNextStage(currentStage: Int): Int? =
    when (currentStage) {
        0 -> 1
        1 -> 2
        else -> null
    }

/**
 * Sole-copy network start recovery eligibility: a progressive
 * network copy with no other recipe/rung to fail over to, stuck
 * before the first frame, gets ONE cache-evicted reload of the
 * same copy instead of the honest give-up — a poisoned/short
 * probe head seed in the playback cache (or a stalled first
 * connection) must not be the reason the only copy never plays
 * (sample hosts stuck 0:00, device flaw 29 Dec 2026). HLS keeps
 * its manifest/ABR failover; local files keep their own stages;
 * a copy with backups fails over first. Pure.
 */
internal fun soleCopyStartRecoveryEligible(
    isLocal: Boolean,
    isHls: Boolean,
    recipeCount: Int,
    renditionCount: Int,
    alreadyUsed: Boolean,
): Boolean = !isLocal && !isHls && !alreadyUsed &&
    recipeCount <= 1 && renditionCount <= 1

/** True when [uri] addresses bytes on this device (no network needed). Pure. */
internal fun isLocalPlaybackUri(uri: String?): Boolean {
    val clean = uri?.trim()?.lowercase().orEmpty()
    return clean.startsWith("content://") || clean.startsWith("file://") ||
        clean.startsWith("http://127.") || clean.startsWith("https://127.") ||
        clean.startsWith("http://localhost") || clean.startsWith("https://localhost")
}

private const val STREAM_ROUTE = "/api/v1/stream"

/**
 * Seek-proxy address (13 Dec 2026, build 3528 resume restart): the same
 * redirector with `seek=1` — server proxies bytes with guaranteed Range
 * instead of 302 to a possibly Range-ignoring host. Only OUR route is
 * rewritten; anything else returns null and plays direct as before.
 */
internal fun seekProxyUrl(playUrl: String?): String? {
    val url = playUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (!url.contains(STREAM_ROUTE)) return null
    if (url.contains("seek=1")) return url
    val sep = if (url.contains("?")) "&" else "?"
    return "$url${sep}seek=1"
}

data class AudioTrackInfo(
    @SerializedName("lang") val language: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("default") val isDefault: Boolean = false,
    @SerializedName("channels") val channels: String? = null,
    @SerializedName("codec") val codec: String? = null,
)

data class SubtitleTrackInfo(
    @SerializedName("lang") val language: String? = null,
    @SerializedName("kind") val kind: String? = "subtitles",
    @SerializedName("url") val url: String? = null,
    @SerializedName("format") val format: String? = null, // srt | vtt | ass | ssa | ttml
    @SerializedName("default") val isDefault: Boolean = false,
    @SerializedName("forced") val forced: Boolean = false,
)

data class TracksInfo(
    @SerializedName("audio") val audio: List<AudioTrackInfo> = emptyList(),
    @SerializedName("subtitles") val subtitles: List<SubtitleTrackInfo> = emptyList(),
)

/** One covered episode with its learned in-file start (`cat_release_episodes` row). */
data class EpisodeCoverage(
    // Defaulted so Gson can construct every PlayBundle class via its synthesized no-arg
    // constructor (all-defaulted params) and never fall back to Unsafe allocation, which
    // would leave non-nullable collection fields null on partial payloads.
    @SerializedName("number") val number: Int = 0,
    @SerializedName("offset_seconds") val offsetSeconds: Int? = null,
    @SerializedName("chapter_title") val chapterTitle: String? = null,
    // The catalog's own episode id (cat_episodes row), carried so a learned
    // pack offset can be POSTed back (Session 123) — null on older payloads.
    @SerializedName("episode_id") val episodeId: Int? = null,
)

/** Coverage block of a rendition: which episodes the file holds and where they start. */
data class Coverage(
    @SerializedName("type") val typeWire: String? = null,
    @SerializedName("season") val season: Int = 0,
    @SerializedName("ordinal") val ordinal: Int = 0,
    @SerializedName("offset_seconds") val offsetSeconds: Int? = null,
    @SerializedName("needs_offset_calibration") val needsOffsetCalibration: Boolean = false,
    @SerializedName("pack_warning") val packWarning: String? = null,
    @SerializedName("first_episode") val firstEpisode: Int = 0,
    @SerializedName("last_episode") val lastEpisode: Int = 0,
    @SerializedName("episodes") val episodes: List<EpisodeCoverage> = emptyList(),
) {
    fun type(): CoverageType = CoverageType.fromWire(typeWire)

    /** The file holds more than one episode → position = offset of the requested one. */
    fun isPacked(): Boolean =
        type() == CoverageType.SEASON_PACK || type() == CoverageType.EPISODE_RANGE

    /** Offset for a specific episode, from the server-provided chapter data only. */
    fun serverOffsetFor(episodeNumber: Int): Int? = when {
        type() == CoverageType.SINGLE_EPISODE || type() == CoverageType.WHOLE_WORK -> 0
        type() == CoverageType.EPISODE_RANGE || type() == CoverageType.SEASON_PACK ->
            episodes.firstOrNull { it.number == episodeNumber }?.offsetSeconds
                ?: offsetSeconds.takeIf { episodeNumber == ordinal }
        else -> offsetSeconds
    }

    /** Packed range truth: does this file hold [episode] of [season]? */
    fun coversEpisode(season: Int, episode: Int): Boolean {
        if (episode <= 0) return false
        val packed = isPacked() || type() == CoverageType.WHOLE_WORK
        if (!packed && !needsOffsetCalibration) return false
        if (this.season > 0 && season > 0 && this.season != season) {
            return false
        }
        if (episodes.any { it.number == episode }) return true
        val first = firstEpisode.takeIf { it > 0 } ?: 1
        return episode >= first &&
            (lastEpisode <= 0 || episode <= lastEpisode)
    }
}

/**
 * Coverage persistence for a downloaded pack file: the full
 * coverage the Player door knew, or the partial packed identity
 * Detail knew (type/season/range, no invented offsets). Only
 * packed or calibration coverage is stored; a single-episode
 * file needs none. Corrupt or blank JSON decodes null, never a
 * guessed pack.
 */
object CoverageCodec {
    private val gson = Gson()

    fun encode(coverage: Coverage?): String? {
        if (coverage == null) return null
        if (!coverage.isPacked() &&
            coverage.type() != CoverageType.WHOLE_WORK &&
            !coverage.needsOffsetCalibration
        ) return null
        return runCatching { gson.toJson(coverage) }.getOrNull()
    }

    fun decode(json: String?): Coverage? {
        val clean = json?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val coverage = runCatching {
            gson.fromJson(clean, Coverage::class.java)
        }.getOrNull() ?: return null
        return coverage.takeIf {
            it.isPacked() || it.type() == CoverageType.WHOLE_WORK ||
                it.needsOffsetCalibration
        }
    }
}

/** One ranked candidate inside the bundle (§5 `renditions[]`). */
data class PlaybackRendition(
    @SerializedName("rank") val rank: Int = 0,
    @SerializedName("release_id") val releaseId: Int = 0,
    @SerializedName("print") val print: PrintInfo = PrintInfo(),
    @SerializedName("playback") val playback: PlaybackInfo = PlaybackInfo(),
    @SerializedName("tracks") val tracks: TracksInfo = TracksInfo(),
    @SerializedName("coverage") val coverage: Coverage = Coverage(),
) {
    /**
     * Display label used everywhere the player must say *what settled* — quality and bitrate
     * language only ("1080p · High bitrate · Fast direct"), because that is all the viewer can
     * act on and all the server is willing to say. When the print names no quality at all the
     * label is "Standard quality": a rank number is never printed (dev-cleanup, Nov 2026).
     */
    /**
     * Lane9 (mockup, centre clear / no host card): the only label a
     * viewer may ever see — quality language, never the host/step.
     * Switch-source rows, media title fallbacks and download rows
     * use this; silent fallback stays silent.
     */
    fun viewerLabel(): String {
        val quality = print.qualityLine().ifBlank { print.summary() }
        return listOfNotNull(
            quality.takeIf { it.isNotBlank() },
            playback.label?.takeIf { it.isNotBlank() },
        ).distinct().joinToString(" · ").ifBlank { "Standard quality" }
    }

    fun displayLabel(): String {
        // Internal only (failover log / beacon / debug verdict):
        // 3849 host naming lives here, never on a viewer surface.
        val viewer = viewerLabel()
        val host = com.raddstream.app.player.recipe.RecipePlan.cleanHostName(playback.host)
            ?: return viewer
        if (viewer.split(" · ").contains(host)) return viewer
        return if (viewer == "Standard quality") host else "$viewer · $host"
    }
}

/**
 * Session 121 (P-7): does this label name a quality rung, or is it something else (a title,
 * a fallback) that must never be printed after "Quality:"? A label counts as quality language
 * when any of its words is a rung or a codec word; "Standard quality" and a film title have none.
 * Used to gate the start notice's "Quality:" line and the top-bar subtitle.
 */
internal fun looksLikeQualityLabel(label: String): Boolean {
    val qualityWords = setOf(
        "720p", "1080p", "2160p", "1440p", "480p", "360p", "144p", "240p",
        "4k", "uhd", "hd", "sd", "auto", "bitrate", "hls", "hevc", "avc", "hdr",
        "dolby", "saver",
    )
    return label.lowercase().split(Regex("[^a-z0-9]+")).any { it in qualityWords }
}

data class PlaybackDownloadOption(
    @SerializedName("release_id") val releaseId: Int = 0,
    /** Ours, again: the same redirector address, kept instead of streamed. */
    @SerializedName("play_url") val playUrl: String = "",
    @SerializedName("stream_id") val streamId: String? = null,
    @SerializedName("kind") val kindWire: String? = null,
    @SerializedName("resumable") val resumable: Boolean = false,
    @SerializedName("size_bytes") val sizeBytes: Long = 0L,
    @SerializedName("score") val score: Int = 0,
    @SerializedName("expires_at") val expiresAt: Long? = null,
    /** Protocol/MIME truth when served: a DASH download option
     * must stay recognisably DASH (no saver) at every door. */
    @SerializedName("protocol") val protocol: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
)

/** §5 `failure_policy` — client-mandated failover parameters. */
data class PlaybackFailurePolicy(
    @SerializedName("retry_same") val retrySame: Int = 1,
    @SerializedName("then_next_rank") val thenNextRank: Boolean = true,
    // 13 Dec 2026 (Road of Naruto): 3 stopped the walk before every
    // quality had been tried (1080p -> 480p -> give-up with 720p
    // untried in some orders). Ten covers every band a ladder carries
    // (2160/1440/1080/720/480/sd) with room; the start watchdog and
    // give-up deadline still bound the total wait, and a fast 404
    // (negative-cached copy) costs almost nothing to walk past.
    @SerializedName("max_ranks") val maxRanks: Int = 10,
    @SerializedName("report_url") val reportUrl: String? = null,
    @SerializedName("backoff_ms") val backoffMs: Long = 800L,
    /**
     * 3 Dec 2026 (inventory 1-5): how many same-rung runner-ups one press may
     * walk before stepping down a rank. The ladder is long — one dead link
     * burned ~22 stream presses in ~8 s — so the walk is capped and the next
     * rank (or the honest give-up) follows. Server-sent someday; absent today,
     * so the default rules. Raised 3 -> 8 on 13 Dec 2026 (Road of Naruto):
     * a proven title must try its copies, not stop at the third; hop
     * backoff (doubling, capped) plus the 429 handoff still bound the
     * press rate, and dead copies answer fast.
     */
    @SerializedName("max_backups_per_rung") val maxBackupsPerRung: Int = 8,
)

data class SessionInfo(
    @SerializedName("id") val id: String? = null,
    @SerializedName("issued_at") val issuedAt: Long? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null, // seconds
    @SerializedName("strategy") val strategy: String? = "failover",
) {
    fun expiresAtEpochMillis(nowEpochMillis: Long): Long? =
        if (issuedAt == null || expiresIn == null) null
        else (issuedAt + expiresIn) * 1000L
}

data class PlayTarget(
    @SerializedName("kind") val kind: String? = "work", // work | release | episode
    @SerializedName("id") val id: Int = 0,
    @SerializedName("work_key") val workKey: String? = null,
    @SerializedName("work_type") val workType: String? = null,
    @SerializedName("season") val season: Int = 0,
    @SerializedName("episode") val episode: Int = 0,
    @SerializedName("episode_id") val episodeId: Int? = null,
    @SerializedName("part") val part: Int = 0,
)

/**
 * The whole failover plan handed to the player. Ordered candidate links = [renditions].
 */
data class PlaybackBundle(
    @SerializedName("session") val session: SessionInfo = SessionInfo(),
    @SerializedName("target") val target: PlayTarget = PlayTarget(),
    @SerializedName("renditions") val renditions: List<PlaybackRendition> = emptyList(),
    @SerializedName("download_options") val downloadOptions: List<PlaybackDownloadOption> = emptyList(),
    @SerializedName("failure_policy") val failurePolicy: PlaybackFailurePolicy = PlaybackFailurePolicy(),
    /**
     * Skip Intro / Skip Recap windows (MX #4) for the episode (or movie)
     * being played, in file coordinates, staged from the v2 play bundle.
     * Empty on every other path: no segments, no button.
     */
    @SerializedName("segments") val segments: List<MediaSegment> = emptyList(),
    /**
     * Hybrid recipe engine (10 Dec 2026): the ranked recipe plan this
     * bundle was minted from, when the rendition plays a recipe-minted
     * URL instead of one of our redirector handles. `@Transient` — it is
     * in-memory session state, never serialised, never persisted: the
     * minted URL dies with the session, and so does the plan. The
     * service reads it on a mid-play expiry to re-mint the SAME recipe
     * (and resume from the saved position) instead of re-pressing a URL
     * whose window already closed. Null on every non-recipe path.
     */
    @Transient val recipePlan: RecipePlan? = null,
) {
    /** Session-level expiry — never persist or replay a bundle beyond its lifetime (§5). */
    fun isStale(nowEpochMillis: Long): Boolean {
        // A clock before the issue stamp is a rollback,
        // not a fresh session.
        val issuedAt = session.issuedAt
        if (issuedAt != null && nowEpochMillis < issuedAt * 1000L) {
            return true
        }
        return session.expiresAtEpochMillis(nowEpochMillis)
            ?.let { nowEpochMillis >= it } ?: false
    }

    val isEmpty: Boolean get() = renditions.none { !it.playback.playUrl.isNullOrBlank() }

    companion object {

        /**
         * Bundle for the navigation path in `NavGraph.kt` (`player/{streamId}/{title}`): one
         * handle of ours, classified by the single server-shaped rule in [LinkClassification],
         * addressed by our own redirector. [backupHandles] come from the ladder the detail
         * screen already holds (staged through [PlayerSessionStore.stageFailover]), so the route
         * stays a single opaque handle while a silent same-quality hop is still possible.
         */
        fun forStreamHandle(
            streamId: String,
            playUrl: String,
            title: String,
            label: String? = null,
            kind: String? = null,
            mimeType: String? = null,
            resumable: Boolean = false,
            ephemeral: Boolean = false,
            backupHandles: List<String> = emptyList(),
            // G1 (9 Dec 2026): the per-URL headers the server served for
            // this handle — the player sends them verbatim. Empty when the
            // caller has none, which keeps the old behaviour exactly.
            headers: Map<String, String> = emptyMap(),
            // Staged ladder protocol truth for this handle. The
            // single-rung path carried only a manifest MIME, so
            // a staged DASH rung with no MIME arrived shapeless
            // and classified progressive.
            protocol: String? = null,
        ): PlaybackBundle {
            val classified = LinkClassification.classify(
                SourceDetail(
                    streamId = streamId,
                    playUrl = playUrl,
                    label = label,
                    kind = kind,
                    protocol = protocol,
                    mimeType = mimeType,
                    isResumable = resumable,
                    isTemporary = ephemeral,
                ),
            )
            // No synthetic relabel: classification playability
            // is not shape proof. Unknown stays null protocol.
            val resolvedProtocol = ladderProtocolFor(
                protocol, mimeType, kind, playUrl,
            )
            return PlaybackBundle(
                session = SessionInfo(id = "v1-$title".hashCode().toString(16)),
                target = PlayTarget(kind = "work", id = 0),
                renditions = listOf(
                    PlaybackRendition(
                        rank = 1,
                        print = PrintInfo(label = title),
                        playback = PlaybackInfo(
                            playUrl = playUrl,
                            streamId = streamId,
                            label = label,
                            kind = classified.kind.wire,
                            // Explicit play handle: unknown shape
                            // (protocol null above) is not an
                            // unplayable verdict. Our redirector
                            // handle was tapped/staged to play;
                            // only a known download/page/none
                            // verdict keeps its own word.
                            playabilityWire = if (
                                classified.playability ==
                                com.raddstream.app.network.models.Playability.UNKNOWN
                            ) {
                                "stream"
                            } else {
                                classified.playability.wire
                            },
                            mimeType = ladderMimeFor(resolvedProtocol, mimeType),
                            resumable = resumable,
                            ephemeral = ephemeral,
                            protocol = resolvedProtocol,
                            backupStreamIds = backupHandles
                                .map { it.trim() }
                                .filter { it.isNotBlank() && it != streamId }
                                .distinct(),
                            httpHeaders = headers,
                        ),
                    ),
                ),
            )
        }

        /**
         * Bundle for a ladder tap (`player/{streamId}/{title}` route)
         * when the detail screen staged the whole ladder: one rendition
         * per rung, in the order given (the caller puts the tapped rung
         * first), so the failover machine can walk the ladder rung by
         * rung when a rung stalls — instead of a single-rendition bundle
         * whose only hop targets are the tapped rung's own runner-ups.
         * A 2160p rung that stalls for ten seconds hands over to the
         * next rung (see [StartDeadline.PER_RUNG_STALL_MS]).
         *
         * Each rung is classified exactly like [forStreamHandle]
         * classifies one handle, and carries its own runner-ups, so a
         * 403 on one rung still hops silently inside that rung first.
         * The print names the rung's band (its measured size rides
         * along), so the player says which rung settled. An HLS rung
         * keeps its staged protocol — without it a playlist would meet
         * the progressive reader. Since 13 Dec 2026 this bundle is also
         * built for an explicit band tap (tapped rung first): the tap
         * pins the start, error failover still walks every rung.
         */
        fun forAutoLadder(
            title: String,
            rungs: List<LadderRung>,
            playUrlFor: (String) -> String,
        ): PlaybackBundle {
            val renditions = rungs.mapIndexed { index, rung ->
                val playUrl = playUrlFor(rung.streamId)
                val classified = LinkClassification.classify(
                    SourceDetail(
                        streamId = rung.streamId,
                        playUrl = playUrl,
                        label = rung.label,
                        // The rung's preserved shape: without it
                        // classification guessed from the bare
                        // redirector address (progressive).
                        protocol = rung.resolvedProtocol,
                        mimeType = rung.resolvedMimeType,
                        isResumable = false,
                        isTemporary = false,
                    ),
                )
                PlaybackRendition(
                    rank = index + 1,
                    print = PrintInfo(
                        label = title,
                        resolution = rung.band,
                        sizeBytes = rung.sizeBytes ?: 0L,
                    ),
                    playback = PlaybackInfo(
                        playUrl = playUrl,
                        streamId = rung.streamId,
                        label = rung.label,
                        kind = classified.kind.wire,
                        // Staged ladder rung: unknown shape stays
                        // unknown (protocol below), but the rung
                        // is a playable candidate or failover
                        // skips every unknown-shape rung.
                        playabilityWire = if (
                            classified.playability ==
                            com.raddstream.app.network.models.Playability.UNKNOWN
                        ) {
                            "stream"
                        } else {
                            classified.playability.wire
                        },
                        // Preserved protocol + MIME verbatim: a
                        // DASH rung stays dash + dash+xml here,
                        // never hls (isHls=true) or progressive.
                        // Unknown rung shape stays unknown:
                        // classification must not rename it
                        // progressive (or HLS) in the bundle.
                        protocol = rung.resolvedProtocol,
                        mimeType = rung.resolvedMimeType,
                        backupStreamIds = rung.backupHandles
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != rung.streamId }
                            .distinct(),
                        // G1: the rung's own per-URL headers ride the
                        // rendition — empty when the server sent none.
                        httpHeaders = rung.headers,
                        expiresAt = rung.expiresAtEpochSeconds,
                        host = rung.hostName,
                    ),
                )
            }
            return PlaybackBundle(
                session = SessionInfo(id = "v1a-${title.hashCode().toString(16)}"),
                target = PlayTarget(kind = "work", id = 0),
                renditions = renditions,
            )
        }

        /**
         * Bundle from the *ordered* candidates the detail screen already holds, ranked the way
         * §3 of API_V2 demands: presentable here first, durable handles before ephemeral ones,
         * then the server's own link score, otherwise input order preserved.
         */
        fun forCandidates(
            title: String,
            candidates: List<StreamCandidate>,
        ): PlaybackBundle {
            val ranked = candidates
                .map { c ->
                    val classified = LinkClassification.classify(
                        SourceDetail(
                            streamId = c.streamId,
                            playUrl = c.playUrl,
                            label = c.label,
                            kind = c.kind,
                            playability = c.playability,
                            protocol = c.protocol,
                            mimeType = c.mimeType,
                            isResumable = c.resumable,
                            isTemporary = c.ephemeral,
                            status = c.status,
                            tier = c.tier,
                            rankScore = c.score,
                        ),
                    )
                    Triple(
                        c,
                        classified,
                        classified.playability.isDirectlyPlayable && c.playUrl.isNotBlank(),
                    )
                }
                .sortedWith(
                    compareByDescending<Triple<StreamCandidate, LinkAssessment, Boolean>> { it.third }
                        .thenByDescending { LinkClassification.rankScore(it.second) }
                        .thenBy { it.first.ephemeral },
                )
                .mapIndexed { index, (candidate, cls, _) ->
                    PlaybackRendition(
                        rank = index + 1,
                        releaseId = candidate.releaseId,
                        print = candidate.print.takeIf { it != PrintInfo() }
                            ?: PrintInfo(label = candidate.printLabel ?: title),
                        playback = PlaybackInfo(
                            playUrl = candidate.playUrl.takeIf { it.isNotBlank() },
                            streamId = candidate.streamId,
                            label = candidate.label,
                            kind = cls.kind.wire,
                            playabilityWire = cls.playability.wire,
                            mimeType = ladderMimeFor(
                                ladderProtocolFor(
                                    candidate.protocol,
                                    candidate.mimeType,
                                    candidate.kind,
                                    candidate.playUrl,
                                ),
                                candidate.mimeType,
                            ),
                            resumable = candidate.resumable,
                            ephemeral = candidate.ephemeral,
                            protocol = ladderProtocolFor(
                                candidate.protocol,
                                candidate.mimeType,
                                candidate.kind,
                                candidate.playUrl,
                            ),
                            score = candidate.score,
                            // G1: the candidate's own per-URL headers.
                            httpHeaders = candidate.headers,
                        ),
                        tracks = TracksInfo(subtitles = candidate.tracks),
                    )
                }
            return PlaybackBundle(
                session = SessionInfo(id = "v1b-${title.hashCode().toString(16)}"),
                target = PlayTarget(kind = "work"),
                renditions = ranked,
                failurePolicy = PlaybackFailurePolicy(),
            )
        }
    }
}

/**
 * One link as the detail screen holds it, trimmed to what the player needs and addressed by
 * OUR handle. Owned by the caller; it cannot carry an upstream URL because nothing in the app
 * has one to put here.
 */
data class StreamCandidate(
    val streamId: String,
    val playUrl: String,
    val releaseId: Int = 0,
    val printLabel: String? = null,
    val print: PrintInfo = PrintInfo(),
    /** Our server's own words: `direct | resolve | download | external`. */
    val label: String? = null,
    val kind: String? = null,
    val playability: String? = null,
    val protocol: String? = null,
    val mimeType: String? = null,
    val status: String? = null,
    val tier: Int? = null,
    val score: Int = 0,
    val resumable: Boolean = false,
    val ephemeral: Boolean = false,
    /** G1: the per-URL request headers the server served for this link. */
    val headers: Map<String, String> = emptyMap(),
    /** Subtitle tracks the server harvested for this link (Gap A3). */
    val tracks: List<SubtitleTrackInfo> = emptyList(),
)
