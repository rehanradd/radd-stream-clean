package com.raddstream.app.player

/**
 * 3941 flaw 1: offline sidecars must reach the player.
 *
 * An HLS-to-file download saves separate audio/subtitle renditions as
 * sidecar files beside the video (`Title.audio.hi.m4a`,
 * `Title.en.vtt` — see HlsFileDownloader.sidecarFileName) and the
 * ledger stores their names + URIs. Before this fix nothing consumed
 * them: offline play of a video-only variant was silent and had no
 * CC, even though the Hindi audio and subtitles were on the device.
 *
 * This file is the pure half: classify stored sidecars into audio /
 * subtitle with their language, from the file name the downloader
 * wrote. The Android half (MergingMediaSource for audio,
 * SubtitleConfiguration for subtitles) lives in
 * [OfflineSidecarMediaSourceFactory] and PlaybackService.
 */
enum class OfflineSidecarKind { AUDIO, SUBTITLE }

data class OfflineSidecar(
    val uri: String,
    val fileName: String,
    val kind: OfflineSidecarKind,
    /** Canonical 3-letter code when the name proves one, else null. */
    val language: String? = null,
    /** Lowercase extension without the dot ("m4a", "vtt", ...). */
    val format: String = "",
) {
    /** Human label for the track sheet: "Hindi", else a plain kind word. */
    val label: String
        get() = AudioTrackMatcher.displayName(language)
            ?: when (kind) {
                OfflineSidecarKind.AUDIO -> "Sound"
                OfflineSidecarKind.SUBTITLE -> "Subtitles"
            }
}

private val SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa", "ttml", "dfxp", "stpp")
private val AUDIO_EXTENSIONS = setOf("m4a", "aac", "mp3", "ogg", "oga", "opus", "flac", "wav", "mka")

/**
 * Pair stored [fileNames] with [uris] by index and classify each.
 * A missing/blank name falls back to the URI's last path segment.
 * Unclassifiable files (unknown extension, no audio marker) are
 * dropped — handing the player a file it cannot use is worse than
 * the honest video-only play. Duplicates by URI collapse.
 */
fun classifyOfflineSidecars(
    fileNames: List<String>,
    uris: List<String>,
): List<OfflineSidecar> {
    val out = ArrayList<OfflineSidecar>()
    val seen = HashSet<String>()
    for ((index, rawUri) in uris.withIndex()) {
        val uri = rawUri.trim()
        if (uri.isEmpty() || !seen.add(uri)) continue
        val name = fileNames.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
            ?: uri.substringBefore('?').substringBefore('#')
                .substringAfterLast('/').substringAfterLast("%2F")
                .replace("%20", " ")
        classifyOfflineSidecar(name, uri)?.let { out += it }
    }
    return out
}

/** Classify one sidecar by its stored file name. Pure. */
fun classifyOfflineSidecar(fileName: String, uri: String): OfflineSidecar? {
    val clean = fileName.trim().substringAfterLast('/').substringAfterLast('\\')
    if (clean.isEmpty()) return null
    val extension = clean.substringAfterLast('.', "").lowercase()
    if (extension.isEmpty() || extension == clean.lowercase()) return null
    // Name shape from the downloader: stem.audio[.lang].ext for audio,
    // stem.<lang|subtitles>.ext for subtitles. The title stem itself
    // may contain dots, so only the LAST segments are markers.
    val stemParts = clean.dropLast(extension.length + 1).split('.')
    val audioMarker = stemParts.lastIndexOf("audio")
    val kind = when {
        // ".audio" marker wins over extension: audio segments can be
        // .ts/.mp4 containers that look like video by extension.
        audioMarker >= 0 && audioMarker >= stemParts.size - 2 ->
            OfflineSidecarKind.AUDIO
        extension in SUBTITLE_EXTENSIONS -> OfflineSidecarKind.SUBTITLE
        extension in AUDIO_EXTENSIONS -> OfflineSidecarKind.AUDIO
        else -> return null
    }
    val languageTag = when (kind) {
        OfflineSidecarKind.AUDIO ->
            stemParts.getOrNull(audioMarker + 1)?.takeIf { audioMarker >= 0 }
        OfflineSidecarKind.SUBTITLE ->
            stemParts.lastOrNull()?.takeIf { it != "subtitles" && it != "subtitle" }
    }
    // Only a plausible language token counts: 2-3 letters, or a known
    // language name. A title word ("Title.2024.en.vtt" is fine, but
    // "Movie.Part2.vtt" must not claim language "part2").
    val language = languageTag
        ?.takeIf { tag ->
            tag.all { it.isLetter() } &&
                (tag.length in 2..3 || AudioTrackMatcher.displayName(tag) != null)
        }
        ?.let { AudioTrackMatcher.canonicalLanguageCode(it) }
        ?.takeIf { it != "und" && it != "unknown" }
    return OfflineSidecar(
        uri = uri,
        fileName = clean,
        kind = kind,
        language = language,
        format = extension,
    )
}

/** Subtitle sidecars as player externals (native SubtitleConfiguration path). */
fun offlineSubtitleExternals(sidecars: List<OfflineSidecar>): List<ExternalSubtitle> =
    sidecars.filter { it.kind == OfflineSidecarKind.SUBTITLE }.map { sidecar ->
        ExternalSubtitle(
            url = sidecar.uri,
            label = sidecar.label,
            formatHint = sidecar.format,
            // Native, not overlay: the file is local, Media3's text
            // renderer + the offset decoder wrapper handle timing,
            // and the CC sheet lists it as a real selectable track.
            customRendered = false,
            language = sidecar.language,
        )
    }
