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

    /**
     * Identity for matching a landed row back to its title
     * (31 Dec 2026, Detail button reset at completion): a
     * synthetic local stand-in ref (`local-post:N` /
     * `local-work:N`, minted when the catalog gave no server
     * ref) encodes a post/work id — it is not a server identity
     * and must never veto a match against the server ref the
     * same title carries later. Decode it to the id it names;
     * only a real server ref compares as a ref.
     */
    val identityPostId: Int
        get() = normalized().let {
            if (it.postId > 0) it.postId else localStandInPostId(it.workRef)
        }

    val identityWorkId: Long
        get() = normalized().let {
            if (it.workId > 0L) it.workId else localStandInWorkId(it.workRef)
        }

    val identityWorkRef: String?
        get() = normalized().workRef?.takeUnless { isLocalStandInRef(it) }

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

/** True for a synthetic local stand-in ref — never a server handle. */
fun isLocalStandInRef(workRef: String?): Boolean {
    val ref = workRef?.trim().orEmpty()
    return ref.startsWith("local-post:") || ref.startsWith("local-work:")
}

/** Post id a `local-post:N` stand-in encodes; 0 for any other ref. */
fun localStandInPostId(workRef: String?): Int =
    workRef?.trim()?.removePrefix("local-post:")
        ?.takeIf { it != workRef.trim() }?.toIntOrNull()?.takeIf { it > 0 } ?: 0

/** Work id a `local-work:N` stand-in encodes; 0 for any other ref. */
fun localStandInWorkId(workRef: String?): Long =
    workRef?.trim()?.removePrefix("local-work:")
        ?.takeIf { it != workRef.trim() }?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
