package com.raddstream.app.data.downloads

import com.raddstream.app.player.CoverageCodec

/**
 * Exact-scope READY download resolution.
 *
 * A downloaded file is local truth only for the work/episode it was
 * saved for. Title text alone is the weakest identity: it may answer
 * only when the caller knows no work identity and exactly one READY
 * candidate survives episode/band/audio filtering — title-only
 * ambiguity is a miss, never firstOrNull, because playing the wrong
 * work is worse than resolving online.
 *
 * Known-identity ambiguity is different: every surviving candidate
 * is already proven the same work and episode, so two downloaded
 * copies that differ only in band/audio (the Auto-quality case)
 * must not send Play back online to fail offline. Those resolve to
 * one deterministic pick ([pickAmong]), independent of row order.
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


/**
 * True only when [coverageJson] describes a file holding EPISODES
 * (season pack / episode range / a multi-episode list or range).
 * A `whole_work` stamp on a movie print is one file = the whole
 * movie (Coverage.isPacked() already says so); Detail stamps it
 * because CoverageType.isPacked includes WHOLE_WORK. Treating any
 * coverageJson as an episode pack vetoed every such READY movie
 * row: pill stayed plain "Download" at completion while
 * Downloads said Ready offline (Morbius code5366, 31 Dec 2026,
 * despite 7fbe726 session-handle fix — the row matched, then the
 * coverage guard dropped it). Existing landed rows keep their
 * stamp, so the guard, not only the stamp, must know this.
 */
fun coverageIsEpisodePack(coverageJson: String?): Boolean {
    val coverage = CoverageCodec.decode(coverageJson) ?: return false
    if (coverage.isPacked()) return true
    if (coverage.episodes.size > 1) return true
    return coverage.firstEpisode > 0 &&
        coverage.lastEpisode > coverage.firstEpisode
}

object DownloadedLocalResolver {

    /**
     * Detail Downloaded-state resolve (31 Dec 2026): exact
     * band/audio first; on a miss, retry with band/audio relaxed.
     * The landed copy can wear a different band than the pick
     * (filesunny device proof: 480p pick stored as 720p) or a
     * different audio than the open asked for — the file is still
     * this title/episode on this device, and painting plain
     * "Download" invites a re-download of bytes already saved.
     * Work identity, episode and handle rules stay exact in both
     * passes, so a relaxed hit can never be another title's file.
     */
    fun resolveForDetail(
        rows: List<DeviceDownload>,
        query: DownloadedLocalQuery,
    ): DeviceDownload? = resolve(rows, query)
        ?: if (query.band != null || query.audio != null) {
            resolve(rows, query.copy(band = null, audio = null))
        } else {
            null
        }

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
        if (handleMatches.isNotEmpty()) return pickAmong(handleMatches, query)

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
        // copies differing only in band/audio pick deterministically.
        return pickAmong(candidates, query)
    }

    /**
     * One file from [rows], or null when picking would be a guess.
     * A single distinct URI always answers. Several URIs answer
     * only with known work identity — every row already passed
     * episode + band/audio filtering for that work, so the choice
     * is between copies of the same title/episode, never between
     * works — and the pick is ranked, never row-order dependent:
     * exact identity over an unknown-identity handle row, a
     * single-episode file over a pack covering the episode, an
     * exact band/audio match over an unknown-band/audio row, then
     * (Auto) the highest band, more audio languages, the larger
     * file, the newest download, and finally the URI itself so
     * equal copies still resolve the same way every time.
     */
    private fun pickAmong(
        rows: List<DeviceDownload>,
        query: DownloadedLocalQuery,
    ): DeviceDownload? {
        if (rows.isEmpty()) return null
        val rank = rankComparator(query)
        // Best row per URI first: duplicate rows for one file may
        // carry different metadata/sidecars, and which one answers
        // must not depend on list order either.
        val perUri = rows.groupBy { it.localUri }
            .values.map { sameFile -> sameFile.maxWithOrNull(rank)!! }
        if (perUri.size == 1) return perUri.single()
        if (!query.hasWorkIdentity) return null
        return perUri.maxWithOrNull(rank)
    }

    /** Greater = preferred; see [pickAmong] for the ranking. */
    private fun rankComparator(
        query: DownloadedLocalQuery,
    ): Comparator<DeviceDownload> {
        val queryBand = query.band?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("auto", ignoreCase = true)
        }
        val queryAudio = query.audio?.trim()?.takeIf { it.isNotEmpty() }
        return compareBy<DeviceDownload> {
            if (identityMatches(it, query)) 1 else 0
        }.thenBy {
            // A pack needs offset calibration to land on the
            // episode; an exact single file is the better truth.
            if (CoverageCodec.decode(it.coverageJson) == null) 1 else 0
        }.thenBy { row ->
            val band = rowBand(row)
            if (queryBand != null && band != null &&
                sameBand(band, queryBand)
            ) 1 else 0
        }.thenBy { row ->
            if (queryAudio != null && rowAudio(row).any {
                    it.equals(queryAudio, ignoreCase = true)
                }
            ) 1 else 0
        }.thenBy { row -> rowBand(row)?.let { bandHeight(it) } ?: -1 }
            .thenBy { row -> rowAudio(row).size }
            .thenBy { maxOf(it.bytesTotal, it.bytesDownloaded) }
            .thenBy { it.enqueuedAt }
            // Final tie-break: smallest URI wins, so the comparator
            // ranks it greatest.
            .thenByDescending { it.localUri.orEmpty() }
    }

    private fun rowBand(row: DeviceDownload): String? =
        row.band?.trim()?.takeIf { it.isNotEmpty() }
            ?: row.metadata?.qualityBand?.trim()?.takeIf { it.isNotEmpty() }

    private fun rowAudio(row: DeviceDownload): List<String> =
        row.metadata?.audioLanguages.orEmpty()
            .map { it.trim() }.filter { it.isNotEmpty() }

    private fun bandHeight(band: String): Int? =
        Regex("(\\d{3,4})").find(band)?.groupValues?.get(1)?.toIntOrNull()

    private fun identityMatches(row: DeviceDownload, query: DownloadedLocalQuery): Boolean {
        // 31 Dec 2026: decode local stand-in refs on BOTH sides
        // (see DownloadScope.identityPostId) — a row saved under
        // `local-post:N` and a Detail now carrying the server
        // workRef are the same title; the stand-in must not veto
        // the postId match and paint plain "Download" over a
        // landed file.
        val scope = row.scope.normalized()
        val queryPostId = if (query.postId > 0) query.postId
            else localStandInPostId(query.workRef)
        val queryWorkId = if (query.workId > 0L) query.workId
            else localStandInWorkId(query.workRef)
        var matched = false
        if (queryPostId > 0 && scope.identityPostId > 0) {
            if (queryPostId != scope.identityPostId) return false
            matched = true
        }
        if (queryWorkId > 0L && scope.identityWorkId > 0L) {
            if (queryWorkId != scope.identityWorkId) return false
            matched = true
        }
        val queryRef = query.workRef?.trim()?.takeIf { it.isNotEmpty() }
            ?.takeUnless { isLocalStandInRef(it) }
        val rowRef = scope.identityWorkRef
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
        val rowKnown = scope.identityPostId > 0 || scope.identityWorkId > 0L ||
            scope.identityWorkRef != null
        return allowUnknownRow && !rowKnown
    }

    private fun episodeCompatible(row: DeviceDownload, query: DownloadedLocalQuery): Boolean {
        val scope = row.scope.normalized()
        val season = query.season?.takeIf { it > 0 }
        val episode = query.episode?.takeIf { it > 0 }
        if (season == null || episode == null) {
            // Movie/title scope: a known episode file never answers,
            // and a packed episode file never answers a movie query.
            // A whole_work movie stamp is not an episode pack.
            if (coverageIsEpisodePack(row.coverageJson)) return false
            return scope.episode <= 0
        }
        // Packed file: coverage range is the episode truth. A pack
        // saved for E1 answers E3 inside its range; outside the
        // range, or a season conflict, is a miss. Against another
        // matching row it ranks below an exact single file.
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
            val band = rowBand(row)
            if (band != null && !sameBand(band, queryBand)) return false
        }
        val queryAudio = query.audio?.trim()?.takeIf { it.isNotEmpty() }
        if (queryAudio != null) {
            val audio = rowAudio(row)
            if (audio.isNotEmpty() &&
                audio.none { it.equals(queryAudio, ignoreCase = true) }
            ) return false
        }
        return true
    }

    private fun sameBand(a: String, b: String): Boolean {
        val ha = bandHeight(a)
        val hb = bandHeight(b)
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

}
