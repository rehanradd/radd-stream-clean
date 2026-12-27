package com.raddstream.app.player

/**
 * History/resume identity separation (27 Dec 2026, Rehan order: every
 * video own history — title, episode and copy separate, never mixed;
 * a new play's seekbar starts at zero unless it is that same video's
 * own continuation).
 *
 * Pure rules, unit-tested without a player:
 * - The episode the caller actually opened wins over a staged scope
 *   left over from a previous episode. A degraded 0/0 target (movie,
 *   deep link, quality-switch reload) falls back to the scope, which
 *   is the only episode truth that path carries.
 * - A scoped resume key is the identity alone, never the stream
 *   handle: a re-mint / failover hop / quality switch of the same
 *   title+episode keeps its own resume, and a different episode can
 *   never read it. An unscoped key (local file, pasted link) keeps
 *   its handle so two different files never share a clock.
 */
object ResumeIdentity {

    /** Season/episode that owns this play: opened episode first, scope second. */
    fun resolveSeasonEpisode(
        scopeSeason: Int,
        scopeEpisode: Int,
        season: Int,
        episode: Int,
    ): Pair<Int, Int> =
        if (episode > 0) season to episode else scopeSeason to scopeEpisode

    fun identity(
        workRef: String?,
        postId: Int,
        workId: Long,
        scopeSeason: Int,
        scopeEpisode: Int,
        season: Int,
        episode: Int,
    ): String {
        if (workRef.isNullOrBlank()) {
            val (s, e) = resolveSeasonEpisode(0, 0, season, episode)
            return "unscoped|$s:$e"
        }
        val (s, e) = resolveSeasonEpisode(scopeSeason, scopeEpisode, season, episode)
        return "$workRef|$postId|$workId|$s:$e"
    }

    /** Scoped: identity only (re-mint proof). Unscoped: handle keeps files apart. */
    fun mapKey(handle: String, identity: String): String =
        if (identity.startsWith("unscoped|")) "$handle|$identity" else identity
}
