package com.raddstream.app.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.raddstream.app.network.models.WireRecipe

/** An external subtitle the user picked (SAF file or bundle-provided URL). */
data class ExternalSubtitle(
    val url: String,
    val label: String,
    val formatHint: String, // "srt" | "vtt" | "ass" | "ttml" ...
    /** true → rendered by our overlay (delay-capable); false → handed to Media3 natively. */
    val customRendered: Boolean,
    /**
     * G7: the language tag handed to Media3 ([MediaItem.SubtitleConfiguration.language]).
     * Canonical 3-letter code ([AudioTrackMatcher.canonicalLanguageCode]) when the server
     * declared one, null when it did not — without it Media3 reports the track with no
     * language, so the Captions sheet cannot name it and the preference policy cannot
     * match it. A SAF-picked file has no declared language, so it stays null.
     */
    val language: String? = null,
    /** Server-proved default/forced flags, carried to Media3 selection flags. */
    val isDefault: Boolean = false,
    val forced: Boolean = false,
)

/**
 * Translation layer from the failover contract (PlayBundle) to Media3 `MediaItem`s.
 * Only file that touches Android types among the player model files; kept dumb on purpose.
 */
@OptIn(UnstableApi::class)
object PlaybackMediaItemFactory {

    fun build(
        rendition: PlaybackRendition,
        target: PlayTarget,
        title: String,
        externalSubtitles: List<ExternalSubtitle> = emptyList(),
    ): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(rendition.playback.playUrl)
            .setMediaId(mediaItemId(target, rendition))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(episodeAwareTitle(target, title))
                    .apply {
                        if (rendition.playback.isHls()) setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
                    }
                    .build(),
            )

        // A manifest must be told what it is before the reader is chosen: see manifestMimeType.
        // A downloaded local file must be told too: its proven
        // container MIME was classified at bundle build and then
        // dropped here, so an extensionless MediaStore URI reached
        // Media3 with no type at all and the reader choice fell to
        // sniff order alone. Network progressive stays undeclared
        // (redirector address, container sniffs) exactly as before.
        (manifestMimeType(rendition.playback) ?: localMimeType(rendition.playback))
            ?.let { builder.setMimeType(it) }

        // Stable cache key (14 Dec 2026): the playback cache keyed
        // bytes by the full signed/redirector URL, so a re-watch, a
        // resume (seek-proxy URL), a VIP-pass change or a re-minted
        // recipe URL all missed bytes already on disk. A progressive
        // copy's identity is its handle — key the cache by that.
        // Manifests keep segment-own keys (one item key would
        // collide every segment), and a local file needs no key.
        stableCacheKey(rendition)?.let { builder.setCustomCacheKey(it) }

        // Native subtitle configurations for non-custom-render externals (API_V2 tracks.subtitles
        // and user-picked exotic formats). SRT/VTT we parse ourselves for the overlay; both
        // paths obey the same subtitle-sync offset (see OffsetSubtitleDecoderFactory).
        val nativeSubs = externalSubtitles.filterNot { it.customRendered }
        if (nativeSubs.isNotEmpty()) {
            builder.setSubtitleConfigurations(
                nativeSubs.map { it.toSubtitleConfiguration() },
            )
        }

        // Split A/V: tag carries the separate audio URL so the
        // media-source factory merges it on every load path.
        rendition.playback.separateAudioUrl?.takeIf { it.isNotBlank() }
            ?.let { builder.setTag(it) }
        rendition.playback.drm?.let { drm ->
            val system = drm["system"]?.lowercase()
            val licenseUrl = drm["license_url"]
            if (system == "widevine" && !licenseUrl.isNullOrBlank()) {
                builder.setDrmConfiguration(
                    // Media3 1.3.1: DrmConfiguration is nested in MediaItem; C.WIDEVINE_UUID is already a UUID.
                    MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                        .setLicenseUri(licenseUrl)
                        .build(),
                )
            }
        }
        return builder.build()
    }


    /**
     * The stable playback-cache key for one rendition, or null to
     * keep Media3's URL key: progressive http(s) copies with a real
     * handle only. HLS/DASH segments keep their own URLs as keys;
     * a local/downloaded file is already on disk.
     */
    fun stableCacheKey(rendition: PlaybackRendition): String? {
        val playback = rendition.playback
        if (playback.isHls() || playback.isDash()) return null
        val handle = playback.streamId?.trim()?.takeIf { it.isNotEmpty() && it != "local" }
            ?: return null
        // Filesunny seed bug: a device-minted copy plays under a
        // fresh direct-<uuid> key, so a stable key built from it
        // never matches the probe head seeded under the raw file
        // URL (and never hits on a re-mint either). The minted URL
        // itself is the identity — keep Media3's URL key so the
        // seeded head span actually serves.
        if (handle.startsWith("direct-")) return null
        val url = playback.playUrl?.trim().orEmpty()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        // Team C 24 Dec cache poisoning: unknown band / zero size
        // made every copy of a handle share one key — a different
        // copy's bytes served for this title. No proven identity,
        // no stable key (URL key is always safe). Release id is
        // part of identity: same handle, another release, other bytes.
        val band = rendition.print.resolution?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() && it != "unknown" } ?: return null
        if (rendition.print.sizeBytes <= 0L) return null
        return "stream-handle-v3:$handle:${rendition.releaseId}:$band:${rendition.print.sizeBytes}"
    }

    /** Identity includes scope+handle: episodes sharing a work/handle must not share an item id. */
    fun mediaItemId(target: PlayTarget, rendition: PlaybackRendition): String {
        val handle = rendition.playback.streamId?.takeIf { it.isNotBlank() && it != "local" }
            ?: "url${rendition.playback.playUrl.orEmpty().hashCode()}"
        return "${target.kind}:${target.id}:${target.season}:${target.episode}:${target.workKey}:$handle:${rendition.releaseId}:${rendition.rank}"
    }

    fun episodeAwareTitle(target: PlayTarget, title: String): String {
        if (target.season <= 0 && target.episode <= 0) return title
        val s = if (target.season > 0) "S%02d".format(target.season) else ""
        val e = if (target.episode > 0) "E%02d".format(target.episode) else ""
        val prefix = listOf(s, e).filter { it.isNotEmpty() }.joinToString(" ")
        return "$prefix · $title"
    }

    /**
     * The manifest container this link's bytes are, as the one MIME string Media3 recognises —
     * or null to leave the choice to Media3's own inference.
     *
     * Inference reads a URI's path extension and a declared type; it never sniffs bytes, and
     * every address this app plays is our own `/api/v1/stream?id=<handle>`, which has no
     * extension and is redirected long after the reader has been picked. So an HLS link left
     * undeclared is opened by the progressive reader, which meets `#EXTM3U` where an MP4 box
     * should be and fails with `UnrecognizedInputFormatException` before the first frame. The
     * server already knows which protocol it recorded for the link; this is where that
     * knowledge crosses into Media3.
     *
     * The wire spelling is normalised, not trusted: a CDN answers `application/vnd.apple.mpegurl`
     * as often as the Media3 constant's own text, and the content type the backend stores is the
     * header verbatim. An alias Media3 does not know is the silent progressive reader again, so
     * every match here is against a known set and the value handed back is always the constant.
     *
     * Progressive MP4, MKV and WebM are deliberately NOT declared: their readers do sniff the
     * container from the bytes, which is the one thing an extensionless address cannot break.
     */
    fun manifestMimeType(playback: PlaybackInfo): String? {
        val declared = playback.mimeType?.lowercase()?.trim()?.substringBefore(';')?.trim().orEmpty()
        return when {
            playback.isHls() || declared in hlsManifestMimes -> MimeTypes.APPLICATION_M3U8
            playback.isDash() || declared in dashManifestMimes -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    /**
     * The proven container MIME of a downloaded local copy, or
     * null: only a local address (content/file/loopback) with a
     * non-manifest video MIME declares. A manifest word on a
     * local file is enqueue residue, never the saved container —
     * [manifestMimeType] already judged proven playlists above.
     * Pure.
     */
    fun localMimeType(playback: PlaybackInfo): String? {
        if (!isLocalPlaybackUri(playback.playUrl)) return null
        val declared = playback.mimeType?.lowercase()?.trim()
            ?.substringBefore(';')?.trim().orEmpty()
        return declared.takeIf {
            it.startsWith("video/") && "mpegurl" !in it && "mpd" !in it
        }
    }

    /** Proven MIME for a downloaded audio sidecar, by its format. Pure. */
    fun sidecarAudioMimeType(format: String): String? =
        when (format.trim().lowercase().removePrefix(".")) {
            "m4a", "mp4", "cmfa" -> "audio/mp4"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "ogg", "oga", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ts", "m2ts", "mts" -> "video/mp2t"
            "mka" -> "audio/x-matroska"
            "ac3" -> "audio/ac3"
            "eac3", "ec3" -> "audio/eac3"
            "dts" -> "audio/vnd.dts"
            "m4s", "cmfa", "cmfv" -> "video/mp4"
            else -> null
        }

    private val hlsManifestMimes: Set<String> = setOf(
        MimeTypes.APPLICATION_M3U8.lowercase(),
        "application/vnd.apple.mpegurl",
        "application/vnd.mpegurl",
        "application/mpegurl",
        "audio/mpegurl",
    )

    private val dashManifestMimes: Set<String> = setOf(
        MimeTypes.APPLICATION_MPD.lowercase(),
        "application/mpd",
    )

    private fun ExternalSubtitle.toSubtitleConfiguration(): MediaItem.SubtitleConfiguration =
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
            // Batch8 research: stable id so track identity survives
            // re-reports/reloads (unflagged embedded/external tracks
            // are not auto-picked; policy forces the override). The
            // URL hash keeps two same-language externals (full +
            // forced, SDH + plain) from sharing one identity.
            .setId("ext-sub-${language ?: "und"}-$label-${url.hashCode().toString(16)}")
            .setMimeType(mimeForFormat(formatHint))
            .setLabel(label)
            // G7: the language tag — without it Media3 reports the track
            // language-less and the sheet/policy cannot name or match it.
            .apply { language?.let { setLanguage(it) } }
            // Server-proved default/forced reach Media3: a forced
            // track is foreign-dialogue only and must never read as
            // the plain default subtitle.
            .setSelectionFlags(
                (if (isDefault) C.SELECTION_FLAG_DEFAULT else 0) or
                    (if (forced) C.SELECTION_FLAG_FORCED else 0),
            )
            .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
            .build()

    /**
     * One spelling for a subtitle format, whatever the server sent:
     * bare extension ("srt", ".ass"), codec name ("subrip", "webvtt",
     * "substation"), MIME ("text/vtt", "application/ttml+xml"), or
     * any of those with parameters ("text/vtt; charset=utf-8").
     * Exact-match routing sent every non-bare spelling to the wrong
     * renderer with a SubRip mime — a VTT declared as a MIME type
     * failed to parse natively instead of rendering in the overlay.
     * Returns the canonical short name, or null when unrecognised.
     */
    fun normalizedSubtitleFormat(format: String?): String? {
        val raw = format?.trim()?.lowercase()
            ?.substringBefore(';')?.trim()
            ?.removePrefix(".")
            ?.takeIf { it.isNotEmpty() } ?: return null
        return when (raw) {
            "srt", "subrip", "application/subrip", "application/x-subrip",
            "text/subrip", "text/x-subrip" -> "srt"
            "vtt", "webvtt", "text/vtt", "text/webvtt" -> "vtt"
            "ass", "ssa", "substation", "text/x-ssa", "text/x-ass",
            "application/x-ssa", "application/x-ass" -> "ass"
            "ttml", "dfxp", "stpp", "application/ttml+xml",
            "text/ttml", "application/ttml" -> "ttml"
            else -> null
        }
    }

    fun mimeForFormat(format: String?): String = when (normalizedSubtitleFormat(format)) {
        "vtt" -> MimeTypes.TEXT_VTT
        "ass" -> MimeTypes.TEXT_SSA
        "ttml" -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.APPLICATION_SUBRIP // sniffed at parse time; SubRip is the safest default
    }

    /** Formats our custom overlay renderer supports (delay/offset/styling path). */
    fun isCustomRenderable(format: String?): Boolean =
        normalizedSubtitleFormat(format) in setOf("srt", "vtt", "ass")

    /**
     * The format a subtitle sidecar effectively is: the declared word
     * first, the URL's own extension second. Tracks are often unknown
     * (format missing) while the file name still says .srt — reading
     * only the declared word sent that sidecar to Media3's native
     * merged leg, where one dead fetch errors the whole
     * MergingMediaSource and black-blocks a proven video.
     */
    fun effectiveSubtitleFormat(format: String?, url: String?): String? {
        normalizedSubtitleFormat(format)?.let { return it }
        val path = url?.trim()?.lowercase()
            ?.substringBefore('#')?.substringBefore('?').orEmpty()
        val ext = path.substringAfterLast('.', "")
        return normalizedSubtitleFormat(ext)
    }

    /**
     * Overlay or native for one sidecar (24 Dec 2026 tracks lane):
     * known overlay formats and UNKNOWN formats ride the overlay —
     * the overlay parser sniffs WEBVTT/ASS/SRT bytes and a failed
     * fetch is isolated there, so the subtitle leg can never
     * black-block the video leg. Only a known exotic format
     * (TTML family) rides Media3 natively, and even that leg is
     * droppable on failure (LegFailurePolicy).
     */
    fun isOverlaySubtitle(format: String?, url: String?): Boolean =
        effectiveSubtitleFormat(format, url) != "ttml"

    /**
     * Bundle subtitle tracks (Gap A3) as the externals [build] takes: the
     * label is the track's language, the format hint is the server's
     * format, and the render path follows the same rule as a user-picked
     * file — SRT/VTT/ASS go to our overlay, everything else to Media3.
     * A track with no URL can never be fetched, so it is dropped here
     * rather than handed to the player to fail on.
     */
    /**
     * 3941 flaw 1: the MediaItem for one downloaded audio sidecar,
     * merged beside the local video by
     * [OfflineSidecarMediaSourceFactory]. Lives here so this file
     * stays the one MediaItem composer (UniversalSourceTest census).
     */
    fun sidecarAudioItem(sidecar: OfflineSidecar): MediaItem =
        MediaItem.Builder()
            .setUri(sidecar.uri)
            // Extensionless MediaStore sidecar: declare the proven
            // container or the merged audio leg reader is a guess —
            // one unprepared leg holds the whole merged source at
            // Loading with no duration.
            .apply { sidecarAudioMimeType(sidecar.format)?.let { setMimeType(it) } }
            .setMediaId("offline-audio-${sidecar.language ?: "und"}-${sidecar.fileName}")
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(sidecar.label).build(),
            )
            .build()

    /**
     * Split A/V (31 Dec 2026): the separate online audio stream
     * minted beside the video, merged by
     * [OfflineSidecarMediaSourceFactory]. Lives here so this file
     * stays the one MediaItem composer (UniversalSourceTest census).
     */
    fun onlineSeparateAudioItem(url: String): MediaItem =
        MediaItem.Builder().setUri(url)
            .setMediaId("online-separate-audio").build()

    /**
     * Live TV inline player (24 Dec 2026): a live channel address is
     * always HLS, declared up front so Media3 picks the manifest
     * reader without guessing from an extensionless redirector URL.
     * Lives here so this file stays the one MediaItem composer
     * (UniversalSourceTest census).
     */
    fun liveHlsItem(url: String): MediaItem =
        MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8)
            // APK4634 fast first frame: start near the live edge
            // instead of Media3's default multi-segment offset.
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(3_000)
                    .setMinOffsetMs(1_500)
                    .setMaxOffsetMs(10_000)
                    .build(),
            )
            .build()

    /**
     * Detail inline preview (24 Dec 2026): the prewarm winner's own
     * address, manifest type declared from the server protocol word
     * (a minted HLS address often carries no .m3u8 suffix, and an
     * undeclared manifest meets the progressive reader). Progressive
     * copies stay undeclared so the container sniffs, exactly as
     * [manifestMimeType] rules for the fullscreen player. Lives here
     * so this file stays the one MediaItem composer.
     */
    fun detailInlineItem(
        url: String,
        protocol: String?,
        subtitles: List<SubtitleTrackInfo> = emptyList(),
        preferredSubtitleLanguage: String? = null,
    ): MediaItem {
        val builder = MediaItem.Builder().setUri(url)
        // Protocol aliases (27 Dec 2026): the wire legitimately
        // carries m3u8/manifest/apple_hls/mpd spellings — the
        // fullscreen player and download paths normalise them,
        // inline compared the raw word only, so an alias copy
        // with an extensionless minted address got no manifest
        // MIME, met the progressive reader and froze on the
        // poster while Download passed. Normalise first; an
        // explicit progressive word outvotes address noise,
        // unknown falls back to the address shape like isHls().
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val shape = WireRecipe.normalizeProtocol(protocol) ?: when {
            path.endsWith(".m3u8") || path.endsWith("/master.txt") ||
                path.endsWith("/playlist.txt") -> "hls"
            path.endsWith(".mpd") -> "dash"
            else -> null
        }
        when (shape) {
            "hls" -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            "dash" -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        // External tracks ride natively inline (no overlay renderer
        // on Detail): every proven external file is offered, and the
        // viewer's language in force — exact Urdu over a native
        // English default — is marked default so Media3 selects it.
        // An explicit Off offers nothing.
        val off = preferredSubtitleLanguage?.trim()
            ?.equals("Off", ignoreCase = true) == true
        if (!off) {
            val preferredCode = AudioTrackMatcher
                .canonicalLanguageCode(preferredSubtitleLanguage)
            val externals = externalsFromTracks(
                TracksInfo(subtitles = subtitles),
            ).map { external ->
                val exact = preferredCode != null &&
                    AudioTrackMatcher.canonicalLanguageCode(external.language) == preferredCode
                external.copy(
                    customRendered = false,
                    isDefault = exact || (preferredCode == null && external.isDefault),
                )
            }
            if (externals.isNotEmpty()) {
                builder.setSubtitleConfigurations(
                    externals.map { it.toSubtitleConfiguration() },
                )
            }
        }
        return builder.build()
    }

    fun externalsFromTracks(tracks: TracksInfo): List<ExternalSubtitle> =
        tracks.subtitles.mapNotNull { track ->
            val url = track.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ExternalSubtitle(
                url = url,
                label = AudioTrackMatcher.displayableLanguageTag(track.language) ?: "Subtitles",
                formatHint = effectiveSubtitleFormat(track.format, url) ?: track.format.orEmpty(),
                customRendered = isOverlaySubtitle(track.format, url),
                // G7: the declared language, canonicalised so "hi", "hin"
                // and "Hindi" all arrive at Media3 as the same tag.
                language = AudioTrackMatcher.canonicalLanguageCode(track.language),
                isDefault = track.isDefault,
                forced = track.forced,
            )
        }
}
