package com.raddstream.app.player

import com.raddstream.app.player.subtitle.OverlaySubtitleFile

/**
 * G7 — the bundle's own subtitle tracks, as picker rows.
 *
 * Today the overlay renders exactly ONE bundle subtitle at a time, picked by
 * preferred language at load (PlayerViewModel.applyBundleCustomSubtitle
 * before this change). A bundle that carries English + Hindi + Urdu SRTs
 * therefore shows the viewer one language and hides the rest, with no way
 * to switch without leaving the title. AirFlix's pattern is one MediaItem
 * with N subtitle configurations and a Captions menu over all of them; our
 * native tracks already ride the MediaItem that way, but SRT/VTT/ASS live
 * in our overlay (delay-capable) and cannot ride it — so the overlay gets
 * its own picker rows instead, and switching one is a file swap, never a
 * media-item rebuild.
 *
 * Pure Kotlin, no Android, no I/O: the whole file is safe to call from a
 * JVM test and from any thread. The fetch + parse live in the ViewModel;
 * this file only lists the rows and caches the parsed files.
 */
data class BundleSubtitleOption(
    /** "bundle-sub-<index>" — the same id scheme the old single-pick rows used. */
    val id: String,
    val language: String?,
    val label: String,
    val url: String,
    val formatHint: String,
)

/**
 * Every bundle subtitle track the overlay can render, one row per track —
 * all languages, not just the preferred one. A track with no URL can never
 * be fetched, so it is dropped here; a track in a format the overlay does
 * not render (TTML and friends) is dropped too — those ride the MediaItem
 * natively instead ([PlaybackMediaItemFactory.externalsFromTracks]).
 * Nothing here is hardcoded: no languages, no hosts, no URLs.
 */
fun bundleSubtitleOptions(tracks: TracksInfo): List<BundleSubtitleOption> =
    tracks.subtitles.mapIndexedNotNull { index, track ->
        val url = track.url?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
        if (!PlaybackMediaItemFactory.isCustomRenderable(track.format)) return@mapIndexedNotNull null
        BundleSubtitleOption(
            id = "bundle-sub-$index",
            language = track.language,
            label = AudioTrackMatcher.displayableLanguageTag(track.language) ?: "Subtitles",
            url = url,
            formatHint = track.format.orEmpty(),
        )
    }.distinctBy { it.language?.lowercase()?.substringBefore('-') ?: it.label.lowercase() } // 3507: English x4 dedupe

/**
 * One parsed overlay file per bundle subtitle URL, for the life of one
 * viewing. Switching languages is a cache lookup + overlay swap: the
 * second pick of a language never re-fetches, and no pick ever touches
 * the MediaItem — that is what "switch without a reload" means here.
 * A failed load is not cached, so a re-tap retries the fetch instead of
 * remembering the failure.
 */
class BundleSubtitleFiles(
    private val load: suspend (BundleSubtitleOption) -> OverlaySubtitleFile?,
) {
    private val cache = mutableMapOf<String, OverlaySubtitleFile>()

    suspend fun fileFor(option: BundleSubtitleOption): OverlaySubtitleFile? {
        cache[option.url]?.let { return it }
        val file = load(option) ?: return null
        cache[option.url] = file
        return file
    }

    /** A new bundle is a new set of URLs; the old files must not leak into it. */
    fun clear() {
        cache.clear()
    }
}

/**
 * 3694 false-language rows: the sheet listed native tracks AND bundle
 * overlay tracks, so one language could appear twice (e.g. Hindi
 * embedded + Hindi SRT) — one of the two rows then claimed a subtitle
 * that selecting it did not render as labelled. One row per language:
 * a bundle row whose language already has a native row is dropped
 * from the picker (auto-apply is unchanged; the selected bundle row
 * is kept by the caller so its checkmark never vanishes mid-play).
 */
fun bundleOptionsNotInNative(
    options: List<BundleSubtitleOption>,
    nativeLanguages: List<String?>,
): List<BundleSubtitleOption> {
    val native = nativeLanguages
        .mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }
        .toSet()
    if (native.isEmpty()) return options
    return options.filter { option ->
        val code = AudioTrackMatcher.canonicalLanguageCode(option.language)
        code == null || code !in native
    }
}
