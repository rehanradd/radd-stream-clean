package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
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
fun bundleSubtitleOptions(tracks: TracksInfo): List<BundleSubtitleOption> {
    val rows = tracks.subtitles.mapIndexedNotNull { index, track ->
        val url = track.url?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
        // Unknown format (tracks unknown) still gets an overlay row:
        // the parser sniffs the bytes, and no row meant the English
        // default could never pick a sidecar the server did send.
        if (!PlaybackMediaItemFactory.isOverlaySubtitle(track.format, url)) {
            return@mapIndexedNotNull null
        }
        index to BundleSubtitleOption(
            id = "bundle-sub-$index",
            language = track.language,
            label = AudioTrackMatcher.displayableLanguageTag(track.language) ?: "Subtitles",
            url = url,
            formatHint = PlaybackMediaItemFactory.effectiveSubtitleFormat(track.format, url)
                ?: track.format.orEmpty(),
        )
    }
    // 3507: English x4 dedupe — one row per language. The survivor is
    // the FULL track, never a forced-only track that happened to be
    // listed first (forced = foreign-dialogue lines only; picking
    // "English" and getting forced lines reads as broken subtitles),
    // then the server-default track, then the earliest row. Picker
    // order stays the server's order of the survivors.
    val byIndex = tracks.subtitles.withIndex().associate { it.index to it.value }
    return rows
        .groupBy { (_, option) ->
            AudioTrackMatcher.canonicalLanguageCode(option.language)
                ?: option.language?.lowercase()?.substringBefore('-')
                ?: option.label.lowercase()
        }
        .values
        .map { group ->
            group.minWith(
                compareBy(
                    { (index, _) -> byIndex[index]?.forced == true },
                    { (index, _) -> byIndex[index]?.isDefault != true },
                    { (index, _) -> index },
                ),
            )
        }
        .sortedBy { it.first }
        .map { it.second }
}

/**
 * Lane3 subtitle proof: the external subtitle tracks a minted recipe
 * copy carries, in the player's own track shape.
 *
 * The server proves these per copy (`subtitle_tracks[].external_url`)
 * and the wire model parsed them — but no caller ever read them, so
 * the recipe-mint play path (the proven-copy path) staged no tracks
 * at all and an external English SRT/VTT never reached the picker or
 * the English-default policy. Embedded tracks (no external URL) are
 * not staged here: Media3 reports those from the file itself, and a
 * URL-less row can never be fetched. Top-band tracks and every
 * quality option's tracks are merged and deduped by URL+language —
 * bands are the same copy, so the same external file listed per band
 * is one subtitle, not four.
 */
fun recipeSubtitleTracks(recipe: WireRecipe): List<SubtitleTrackInfo> {
    // Gson absent/null collections arrive as real nulls.
    val wire = recipe.subtitleTracks.orEmpty().filterNotNull() +
        recipe.qualityOptions.orEmpty().filterNotNull()
            .flatMap { it.subtitleTracks.orEmpty().filterNotNull() }
    return wire.mapNotNull { track ->
        val url = track.externalUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        // Language proof only: the declared tag, else a label/name
        // that itself resolves to a known language — never a guess.
        val language = track.language?.trim()?.takeIf { it.isNotEmpty() }
            ?: listOf(track.label, track.name).firstNotNullOfOrNull { candidate ->
                candidate?.trim()?.takeIf {
                    // displayName is null for junk ("Subtitles",
                    // "Track 1") — canonicalLanguageCode alone would
                    // echo junk back as if it were a language.
                    AudioTrackMatcher.displayName(it) != null
                }
            }
        SubtitleTrackInfo(
            language = language,
            url = url,
            format = track.externalFormat?.trim()?.takeIf { it.isNotEmpty() }
                ?: track.codec?.trim()?.takeIf { it.isNotEmpty() },
            isDefault = track.default == true,
            forced = track.forced == true,
        )
    }.distinctBy {
        (AudioTrackMatcher.canonicalLanguageCode(it.language) ?: it.language?.lowercase()) to it.url
    }
}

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
