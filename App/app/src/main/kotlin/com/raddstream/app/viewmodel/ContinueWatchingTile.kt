package com.raddstream.app.viewmodel

import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.stripScrapeTitleJunk

/**
 * One row of the Continue watching rail, as the tile needs it.
 *
 * The rail used to hand `HomeScreen` a bare [Post] and drop the position on the floor, so a
 * viewer saw a poster that looked exactly like any other poster and had to tap into the work,
 * find the episode and press play before learning whether this was the one they stopped
 * halfway through. Where viewing stopped is the whole point of the row, so it travels with it.
 *
 * Every label here is derived, never stored: [WatchHistoryEntity] already holds the timestamps
 * and the merge that produced this row already decided it is worth showing.
 */
data class ResumeTile(
    val post: Post,
    val season: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
    /**
     * Phase 7 (D1): the server handle for this scope. The tile's [Post] is built
     * from a local row and carries no `workRef` of its own, but "Remove from
     * Continue Watching" must name the scope to the server — and the local rows
     * are keyed by this handle, not by the post id.
     */
    val workRef: String,
) {
    val progressFraction: Float? get() = ContinueWatchingTile.progressFraction(positionMs, durationMs)
    val progressLabel: String? get() = ContinueWatchingTile.progressLabel(positionMs, durationMs)
    val scopeLabel: String? get() = ContinueWatchingTile.scopeLabel(season, episode)

    /** What the tile says out loud, in the one node TalkBack reads for the whole card. */
    val resumeLabel: String?
        get() = listOfNotNull(scopeLabel, progressLabel).joinToString(" · ")
            .takeIf { it.isNotBlank() }

    companion object {
        /**
         * A row the app cannot route to a work is a row that cannot be tapped.
         * postId 0 is unroutable; a NEGATIVE postId is the v2 work sentinel
         * (-workId, stored when the detail had no v1 post id) and routes by
         * work id exactly like a v2 list row.
         */
        fun of(row: WatchHistoryEntity): ResumeTile? {
            val routePostId = resumeRoutePostId(row.postId, row.workRef)
            if (routePostId == 0) return null
            return ResumeTile(
                post = Post(
                    id = routePostId,
                    workId = if (routePostId < 0) -routePostId.toLong() else null,
                    // 3677: stored rows carry the dirty scraped title
                    // ("Ramparts [S02 E03 Added]"); clean at the source
                    // so every surface paints the work's name.
                    title = stripScrapeTitleJunk(row.title).ifBlank { row.title },
                    cleanTitle = stripScrapeTitleJunk(row.title).ifBlank { row.title },
                    posterUrl = row.posterUrl,
                    imdbRating = row.imdbRating,
                    // 3669: without the ref, Home dedupe keys never match
                    // the rail/hero twin (year is null here) — Ramparts twice.
                    workRef = row.workRef.takeIf { it.isNotBlank() },
                ),
                season = row.seasonNumber,
                episode = row.episodeNumber,
                positionMs = row.positionMs,
                durationMs = row.durationMs,
                workRef = row.workRef,
            )
        }
    }
}

/**
 * 3694 Kids hard wall: Continue tiles a kid may see. History rows carry
 * no genres, so a bare tile borrows them from the SAME work in a loaded
 * pool — identity is workRef, workId, or id+title together. Title alone
 * never borrows: a same-name adult work (or an id collision across the
 * v1/v2 namespaces) must not inherit a kid title's genres and leak into
 * Kids Continue. Unknown stays hidden (fail closed); nothing is deleted.
 */
internal fun kidsVisibleContinueTiles(
    tiles: List<ResumeTile>,
    pool: List<Post>,
): List<ResumeTile> = tiles.mapNotNull { tile ->
    if (KidsLock.isKidAppropriate(tile.post)) return@mapNotNull tile
    val match = pool.firstOrNull { post ->
        val ref = tile.workRef.trim()
        (ref.isNotEmpty() && post.workRef?.trim() == ref) ||
            (post.workId != null && tile.post.workId != null && post.workId == tile.post.workId) ||
            (post.id != 0 && post.id == tile.post.id &&
                post.displayTitle.equals(tile.post.displayTitle, ignoreCase = true))
    } ?: return@mapNotNull null
    if (!KidsLock.isKidAppropriate(match)) null
    else tile.copy(post = tile.post.copy(genres = match.genres, posterUrl = tile.post.posterUrl ?: match.posterUrl))
}

/**
 * The arithmetic of a resume tile, kept free of Android types so a JVM test can pin it: what
 * fraction of a title is gone, what to call that in words, and what a season/episode scope is
 * worth saying at all.
 */
object ContinueWatchingTile {

    private const val MINUTE_MS = 60_000L

    /**
     * 0f..1f watched, or null when the file never reported a duration. A missing duration is
     * not 100 % and not 0 %: the tile paints no bar rather than inventing one.
     */
    fun progressFraction(positionMs: Long, durationMs: Long): Float? {
        if (durationMs <= 0L || positionMs < 0L || positionMs >= durationMs) return null
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * "S2 E5" for an episode, null for a whole work. A movie row carries 0/0 and a bare
     * "S0 E0" would be a lie about a thing that has no seasons.
     */
    fun scopeLabel(season: Int, episode: Int): String? =
        if (season > 0 && episode > 0) "S$season E$episode" else null

    /**
     * "23 min left", "1 h 40 m left", "2 h left", "Less than a minute left" — or null when the
     * duration is unknown or the row has run past its own end, because then there is nothing
     * honest to promise about what remains.
     */
    fun progressLabel(positionMs: Long, durationMs: Long): String? {
        if (durationMs <= 0L || positionMs < 10_000L) return null
        val remaining = durationMs - positionMs
        if (remaining <= 0L) return null
        if (remaining < MINUTE_MS) return "Less than a minute left"
        val minutes = remaining / MINUTE_MS
        if (minutes < 60L) return "$minutes min left"
        val hours = minutes / 60
        val rest = minutes % 60
        return if (rest == 0L) "$hours h left" else "$hours h $rest m left"
    }
}

/**
 * Lane C: a tile worth offering as "continue" — real progress made
 * and real room left. Mirrors [WatchHistoryEntity.resumable] for a
 * tile that may have come from the synced merge, so a finished or
 * barely-started row never paints as resumable. Unknown duration
 * only needs the start: nothing is invented.
 */
internal fun isResumableTile(tile: ResumeTile): Boolean =
    tile.positionMs >= WatchHistoryEntity.MIN_RESUME_MS &&
        (tile.durationMs <= 0L ||
            tile.positionMs < tile.durationMs - WatchHistoryEntity.END_GUARD_MS)

/**
 * Lane C offline-smart Continue Watching: with no network, episodes
 * already saved on this device lead the rail — they are the ones
 * that can actually play — and everything else keeps its order
 * behind them. Online, or with nothing saved, the rail is exactly
 * as it was. Stable in both halves; nothing is dropped or hidden.
 * [offlineKeys] are (postId, season, episode) of saved episodes.
 */
internal fun continueWatchingOfflineFirst(
    tiles: List<ResumeTile>,
    offlineKeys: Set<Triple<Int, Int, Int>>,
    isOffline: Boolean,
): List<ResumeTile> {
    if (!isOffline || offlineKeys.isEmpty()) return tiles
    val (saved, rest) = tiles.partition {
        Triple(it.post.id, it.season, it.episode) in offlineKeys
    }
    return saved + rest
}
