package com.raddstream.app.data.downloads

/**
 * Persisted identity of one download: which work and episode it belongs to.
 * Stored on device-download rows and cache-keep rows so Downloads can show
 * S:E and the player can rebuild its sync/resume scope after process death,
 * instead of relying on an in-memory staged scope that may be gone.
 */
data class DownloadScope(
    val season: Int = 0,
    val episode: Int = 0,
    val postId: Int = 0,
    val workId: Long = 0L,
    val workRef: String? = null,
    val workType: String? = null,
    val localOnly: Boolean = false,
) {
    fun normalized(): DownloadScope = copy(
        season = season.coerceAtLeast(0),
        episode = episode.coerceAtLeast(0),
        postId = postId.coerceAtLeast(0),
        workId = workId.coerceAtLeast(0L),
        workRef = workRef?.trim()?.takeIf { it.isNotEmpty() },
        workType = workType?.trim()?.takeIf { it.isNotEmpty() },
    )

    val isKnown: Boolean
        get() = normalized().let {
            it.season > 0 || it.episode > 0 || it.postId > 0 || it.workId > 0L || it.workRef != null
        }

    /** Fill only unknown fields from [incoming]; known identity never crosses to another scope. */
    fun backfilledWith(incoming: DownloadScope?): DownloadScope {
        val other = incoming?.normalized() ?: return normalized()
        val self = normalized()
        return DownloadScope(
            season = self.season.takeIf { it > 0 } ?: other.season,
            episode = self.episode.takeIf { it > 0 } ?: other.episode,
            postId = self.postId.takeIf { it > 0 } ?: other.postId,
            workId = self.workId.takeIf { it > 0L } ?: other.workId,
            workRef = self.workRef ?: other.workRef,
            workType = self.workType ?: other.workType,
            localOnly = self.localOnly || (self.workRef == null && other.localOnly),
        ).normalized()
    }

    /**
     * `S1 E2`, unless title/label already says that exact episode.
     * [forceShow] is for poster-first rows that do not paint the title:
     * every episode of a season shares one poster, so the season tag is
     * part of identifying the row and must paint even when the (unpainted)
     * title already carries it.
     */
    fun episodeLabel(title: String = "", printLabel: String = "", forceShow: Boolean = false): String? {
        val scope = normalized()
        // A movie is never an episode (28 Dec 2026: Dalimb movie
        // painted S1 E1 from a stamped 1/1 scope).
        val type = scope.workType?.lowercase()
        if (type == "movie" || type == "film") return null
        if (scope.season <= 0 || scope.episode <= 0) return null
        if (forceShow) return "S${scope.season} E${scope.episode}"
        val haystack = "$title $printLabel"
        val compact = Regex(
            "\\bS\\s*${scope.season}\\s*[:\\- ]?\\s*E\\s*${scope.episode}\\b",
            RegexOption.IGNORE_CASE,
        )
        val spelled = Regex(
            "\\bSeason\\s+${scope.season}\\b.*\\bEpisode\\s+${scope.episode}\\b",
            RegexOption.IGNORE_CASE,
        )
        if (compact.containsMatchIn(haystack) || spelled.containsMatchIn(haystack)) return null
        return "S${scope.season} E${scope.episode}"
    }
}
