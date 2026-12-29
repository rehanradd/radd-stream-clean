package com.raddstream.app.data.downloads

import com.google.gson.Gson

/** Display-only metadata captured at download tap time. Never feeds
 * ranking, resume, substitution or copy choice. Unknown stays null. */
data class DownloadMetadataSnapshot(
    val year: Int? = null,
    val runtimeMinutes: Int? = null,
    val genre: String? = null,
    val rating: String? = null,
    val typeLabel: String? = null,
    val originalLanguage: String? = null,
    val audioLanguages: List<String> = emptyList(),
    val subtitleLanguages: List<String> = emptyList(),
    val castNames: List<String> = emptyList(),
    val synopsis: String? = null,
    val qualityBand: String? = null,
) {
    fun sanitized(): DownloadMetadataSnapshot? {
        fun clean(v: String?, cap: Int) = v?.trim()?.takeIf { it.isNotEmpty() }?.take(cap)
        fun cleanList(v: List<String>?, cap: Int) =
            v.orEmpty().mapNotNull { clean(it, 40) }.distinct().take(cap)
        val out = copy(
            year = year?.takeIf { it in 1900..2100 },
            runtimeMinutes = runtimeMinutes?.takeIf { it in 1..1000 },
            genre = clean(genre, 40),
            rating = clean(rating, 12),
            typeLabel = clean(typeLabel, 24),
            originalLanguage = clean(originalLanguage, 40),
            audioLanguages = cleanList(audioLanguages, 4),
            subtitleLanguages = cleanList(subtitleLanguages, 4),
            castNames = cleanList(castNames, 3),
            synopsis = clean(synopsis, 240),
            qualityBand = clean(qualityBand, 24),
        )
        val empty = out.year == null && out.runtimeMinutes == null &&
            out.genre == null && out.rating == null && out.typeLabel == null &&
            out.originalLanguage == null && out.audioLanguages.isEmpty() &&
            out.subtitleLanguages.isEmpty() && out.castNames.isEmpty() &&
            out.synopsis == null && out.qualityBand == null
        return if (empty) null else out
    }

    /**
     * Work truth only: audio/subtitle languages and the quality
     * band belong to the COPY that was tapped, so a substituted
     * runner-up must never inherit them from the primary's
     * snapshot. Year/runtime/genre/rating/type/original
     * language/cast/synopsis describe the work and survive.
     */
    fun workOnly(): DownloadMetadataSnapshot? = copy(
        audioLanguages = emptyList(),
        subtitleLanguages = emptyList(),
        qualityBand = null,
    ).sanitized()

    /** Fill-null only; track lists only when existing empty, so another
     * copy's audio is never borrowed. */
    fun backfilledWith(new: DownloadMetadataSnapshot?): DownloadMetadataSnapshot? {
        val n = new?.sanitized() ?: return sanitized()
        val base = sanitized() ?: return n
        return base.copy(
            year = base.year ?: n.year,
            runtimeMinutes = base.runtimeMinutes ?: n.runtimeMinutes,
            genre = base.genre ?: n.genre,
            rating = base.rating ?: n.rating,
            typeLabel = base.typeLabel ?: n.typeLabel,
            originalLanguage = base.originalLanguage ?: n.originalLanguage,
            audioLanguages = base.audioLanguages.ifEmpty { n.audioLanguages },
            subtitleLanguages = base.subtitleLanguages.ifEmpty { n.subtitleLanguages },
            castNames = base.castNames.ifEmpty { n.castNames },
            synopsis = base.synopsis ?: n.synopsis,
            qualityBand = base.qualityBand ?: n.qualityBand,
        ).sanitized()
    }

    fun metaLine(includeYear: Boolean = true): String? = listOfNotNull(
        year?.takeIf { includeYear }?.toString(),
        genre,
        runtimeMinutes?.let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" },
        rating?.let { "★ $it" },
    ).joinToString(" · ").takeIf { it.isNotBlank() }

    /**
     * F4: actual saved-copy tracks only. [originalLanguage] is work
     * truth, not this copy's audio — a dubbed keep would paint the
     * wrong "Audio:" — so it never stands in here (same rule as
     * [backfilledWith]: another copy's audio is never borrowed).
     */
    fun languageLine(): String? {
        val parts = listOfNotNull(
            audioLanguages.firstOrNull()?.let { "Audio: $it" },
            subtitleLanguages.firstOrNull()?.let { "Subtitles: $it" },
        )
        return parts.joinToString(" · ").takeIf { it.isNotBlank() }
    }
}

object DownloadMetadataSnapshotCodec {
    private val gson = Gson()
    fun encode(snapshot: DownloadMetadataSnapshot?): String? =
        snapshot?.sanitized()?.let { runCatching { gson.toJson(it) }.getOrNull() }

    fun decode(json: String?): DownloadMetadataSnapshot? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            gson.fromJson(json, DownloadMetadataSnapshot::class.java)?.sanitized()
        }.getOrNull()
    }
}
