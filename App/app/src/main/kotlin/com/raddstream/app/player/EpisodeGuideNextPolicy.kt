package com.raddstream.app.player

import com.raddstream.app.network.models.EpisodeGuideEntry

/**
 * Team A APK4480 Next truth: the detail episode_guide names every
 * episode's unit and its server-proved successor. Next/Prev/retry
 * resolve through it when option_groups does not carry the scope
 * (live detail carried S1E1 only; Stranger E2 unit34532 existed in
 * guide + play, app still said "No next episode").
 */
object EpisodeGuideNextPolicy {
    /** Exact unit for (season, episode), or null when guide is silent. */
    fun unitFor(guide: List<EpisodeGuideEntry>, season: Int, episode: Int): Int? =
        guide.firstOrNull { it.season == season && it.episode == episode }
            ?.unitId?.takeIf { it > 0 }

    fun rowFor(
        guide: List<EpisodeGuideEntry>,
        season: Int,
        episode: Int,
    ): EpisodeGuideEntry? =
        guide.firstOrNull { it.season == season && it.episode == episode && (it.unitId ?: 0) > 0 }

    /**
     * First episode of [wantedSeason] per guide. Absolute numbering
     * (Naruto S2 starts E53) makes an E1 guess a dead lookup; the
     * guide's own first row of the season is the successor.
     */
    fun boundaryNext(
        guide: List<EpisodeGuideEntry>,
        wantedSeason: Int,
    ): Pair<Int, Int>? = guide
        .filter { it.season == wantedSeason && it.episode > 0 && (it.unitId ?: 0) > 0 }
        .minByOrNull { it.episode }
        ?.let { it.season to it.episode }
}
