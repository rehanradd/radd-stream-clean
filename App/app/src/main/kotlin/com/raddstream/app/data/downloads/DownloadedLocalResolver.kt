package com.raddstream.app.data.downloads

import com.raddstream.app.player.CoverageCodec

/**
 * Exact-scope READY download resolution.
 *
 * A downloaded file is local truth only for the work/episode it was
 * saved for. Title text alone is the weakest identity: it may answer
 * only when the caller knows no work identity and exactly one READY
 * candidate survives episode/band/audio filtering. Ambiguity is a
 * miss, never firstOrNull — playing the wrong file is worse than
 * resolving online.
 */
data class DownloadedLocalQuery(
    val postId: Int = 0,
    val workId: Long = 0L,
    val workRef: String? = null,
    val title: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val band: String? = null,
    val audio: String? = null,
    val handles: List<String> = emptyList(),
) {
    val hasWorkIdentity: Boolean
        get() = postId > 0 || workId > 0L || !workRef.isNullOrBlank()
}

object DownloadedLocalResolver {

    fun resolve(rows: List<DeviceDownload>, query: DownloadedLocalQuery): DeviceDownload? {
        val ready = rows.filter {
            it.state == DeviceDownloadState.READY && !it.localUri.isNullOrBlank()
        }
        if (ready.isEmpty()) return null
        val handles = query.handles.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        // Exact handle narrows first, but a known scope/identity
        // mismatch still rejects: a reused handle must not cross
        // episode/work/band/audio truth.
        val handleMatches = ready.filter { it.handle.trim() in handles }
            .filter { episodeCompatible(it, query) }
            .filter { identityCompatible(it, query, allowUnknownRow = true) }
            .filter { bandAudioCompatible(it, query) }
        if (handleMatches.isNotEmpty()) return singleDistinctUri(handleMatches)

        val candidates = ready
            .filter { episodeCompatible(it, query) }
            .filter { bandAudioCompatible(it, query) }
            .filter { row ->
                if (query.hasWorkIdentity) {
                    identityMatches(row, query)
                } else {
                    // Title-only: caller knows no work identity.
                    val clean = query.title?.trim().orEmpty()
                    clean.isNotEmpty() && row.title.trim().equals(clean, ignoreCase = true)
                }
            }
        // Title-only needs exactly one candidate; known-identity
        // ambiguity (two bands/audio unknown) is also a miss.
        return singleDistinctUri(candidates)
    }

    private fun singleDistinctUri(rows: List<DeviceDownload>): DeviceDownload? {
        val distinct = rows.distinctBy { it.localUri }
        return distinct.singleOrNull()
    }

    private fun identityMatches(row: DeviceDownload, query: DownloadedLocalQuery): Boolean {
        val scope = row.scope.normalized()
        var matched = false
        if (query.postId > 0 && scope.postId > 0) {
            if (query.postId != scope.postId) return false
            matched = true
        }
        if (query.workId > 0L && scope.workId > 0L) {
            if (query.workId != scope.workId) return false
            matched = true
        }
        val queryRef = query.workRef?.trim()?.takeIf { it.isNotEmpty() }
        val rowRef = scope.workRef?.trim()?.takeIf { it.isNotEmpty() }
        if (queryRef != null && rowRef != null) {
            if (!queryRef.equals(rowRef, ignoreCase = true)) return false
            matched = true
        }
        return matched
    }

    private fun identityCompatible(
        row: DeviceDownload,
        query: DownloadedLocalQuery,
        allowUnknownRow: Boolean,
    ): Boolean {
        if (!query.hasWorkIdentity) return true
        if (identityMatches(row, query)) return true
        val scope = row.scope.normalized()
        val rowKnown = scope.postId > 0 || scope.workId > 0L || !scope.workRef.isNullOrBlank()
        return allowUnknownRow && !rowKnown
    }

    private fun episodeCompatible(row: DeviceDownload, query: DownloadedLocalQuery): Boolean {
        val scope = row.scope.normalized()
        val season = query.season?.takeIf { it > 0 }
        val episode = query.episode?.takeIf { it > 0 }
        if (season == null || episode == null) {
            // Movie/title scope: a known episode file never answers,
            // and a packed episode file never answers a movie query.
            if (CoverageCodec.decode(row.coverageJson) != null) return false
            return scope.episode <= 0
        }
        // Packed file: coverage range is the episode truth. A pack
        // saved for E1 answers E3 inside its range; outside the
        // range, or a season conflict, is a miss. Ambiguity with
        // another matching row stays a miss in singleDistinctUri.
        val coverage = CoverageCodec.decode(row.coverageJson)
        if (coverage != null) {
            if (scope.season > 0 && scope.season != season &&
                coverage.season <= 0
            ) return false
            return coverage.coversEpisode(season, episode)
        }
        if (scope.season > 0 || scope.episode > 0) {
            return scope.season == season && scope.episode == episode
        }
        // Unknown persisted scope: exact label only, word-bounded
        // so E1 never matches E10.
        val haystack = "${row.title} ${row.printLabel}"
        val compact = Regex(
            "\\bS\\s*0*$season\\s*[:\\- ]?\\s*E\\s*0*$episode\\b",
            RegexOption.IGNORE_CASE,
        )
        val spelled = Regex(
            "\\bSeason\\s+0*$season\\b.*\\bEpisode\\s+0*$episode\\b",
            RegexOption.IGNORE_CASE,
        )
        return compact.containsMatchIn(haystack) || spelled.containsMatchIn(haystack)
    }

    private fun bandAudioCompatible(row: DeviceDownload, query: DownloadedLocalQuery): Boolean {
        val queryBand = query.band?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("auto", ignoreCase = true)
        }
        if (queryBand != null) {
            val rowBand = row.band?.trim()?.takeIf { it.isNotEmpty() }
                ?: row.metadata?.qualityBand?.trim()?.takeIf { it.isNotEmpty() }
            if (rowBand != null && !sameBand(rowBand, queryBand)) return false
        }
        val queryAudio = query.audio?.trim()?.takeIf { it.isNotEmpty() }
        if (queryAudio != null) {
            val rowAudio = row.metadata?.audioLanguages.orEmpty()
                .map { it.trim() }.filter { it.isNotEmpty() }
            if (rowAudio.isNotEmpty() &&
                rowAudio.none { it.equals(queryAudio, ignoreCase = true) }
            ) return false
        }
        return true
    }

    private fun sameBand(a: String, b: String): Boolean {
        fun height(band: String): Int? =
            Regex("(\\d{3,4})").find(band)?.groupValues?.get(1)?.toIntOrNull()
        val ha = height(a)
        val hb = height(b)
        return if (ha != null && hb != null) ha == hb
        else a.trim().equals(b.trim(), ignoreCase = true)
    }
}

/** Downloaded-local playback policy: local file, never online machinery. */
object DownloadedLocalPolicy {
    /** No auto-wave/recipe fetch for a local file error. */
    fun autoWaveAllowed(isDownloadedLocal: Boolean): Boolean = !isDownloadedLocal

    /** No-frame watchdog never fires on a local file (no fallback copy). */
    fun watchdogEligible(isDownloadedLocal: Boolean): Boolean = !isDownloadedLocal

    /** A device-local URI cannot be cast to a receiver. */
    fun castAllowed(isDownloadedLocal: Boolean): Boolean = !isDownloadedLocal
}
