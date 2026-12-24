package com.raddstream.app.ui.navigation

/**
 * Future sections the owner ordered structure for (24 Dec 2026, MovieBox
 * benchmark): live Score and Short (mini) Drama. The structure lands now,
 * the content later — so every rule here is fail-closed and honest:
 *
 *  - A section is visible only when the panel flag is explicitly ON
 *    (`feature_show_score` / `feature_show_short_drama` == 1; absent = OFF,
 *    unlike the everyday features whose absent means shown) AND real data
 *    exists. An empty section never renders a door to nothing, and no
 *    score, fixture or episode is ever invented to fill it.
 *  - The bottom bar is untouched (locked Home/Search/Live TV/Downloads/
 *    Profile); these sections live as Home top-tab destinations, the same
 *    place the benchmark puts Football/Short, reached by route.
 *  - The landscape player logic is untouched; a short drama opens through
 *    the same Detail/Play path as every other title when content arrives.
 *
 * Pure logic only, so the rules are testable without a server.
 */
object FutureSections {

    enum class Section(val route: String, val label: String, val featureKey: String) {
        Score("score", "Score", "score"),
        ShortDrama("short_drama", "Short Drama", "short_drama"),
    }

    /** Home top-tab order once content exists: after Anime, Score last. */
    val ORDER: List<Section> = listOf(Section.ShortDrama, Section.Score)

    /**
     * Visible = panel explicitly on AND data present. [featureFlags] is the
     * design-token feature map; a missing key means the panel never armed
     * the section, which for a future section means OFF.
     */
    fun visible(section: Section, featureFlags: Map<String, Boolean>, dataCount: Int): Boolean =
        featureFlags[section.featureKey] == true && dataCount > 0

    fun visibleSections(
        featureFlags: Map<String, Boolean>,
        dataCounts: Map<Section, Int>,
    ): List<Section> = ORDER.filter { visible(it, featureFlags, dataCounts[it] ?: 0) }
}

/** One real fixture/result. Scores stay null until the match has them. */
data class ScoreMatch(
    val id: String,
    val league: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    /** Plain-words state from the source: "Live", "Half time", "Full time", or a kickoff time. */
    val status: String = "",
    val minute: Int? = null,
) {
    /** "2 - 1" only when both scores are real; otherwise "vs" — never a fake 0 - 0. */
    val scoreLine: String
        get() = if (homeScore != null && awayScore != null) "$homeScore - $awayScore" else "vs"

    /** "Live · 67'" when both are known, else whichever truth exists. */
    val statusLine: String
        get() = listOf(status.trim(), minute?.let { "$it'" }.orEmpty())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
}

/** One short/mini drama. Opens via the normal title path; no second player. */
data class ShortDramaItem(
    val postId: Int,
    val title: String,
    val posterUrl: String? = null,
    val episodeCount: Int? = null,
    /** Typical episode length in seconds, when the source states it. */
    val episodeSeconds: Int? = null,
    /** Card badge truth, same words as everywhere: one language name / Eng Sub. */
    val languageBadge: String? = null,
) {
    /** "24 episodes · 2 min each" from real numbers only; blank when unknown. */
    val metaLine: String
        get() = listOfNotNull(
            episodeCount?.takeIf { it > 0 }?.let { if (it == 1) "1 episode" else "$it episodes" },
            episodeSeconds?.takeIf { it > 0 }?.let { seconds ->
                if (seconds < 90) "$seconds sec each" else "${(seconds + 30) / 60} min each"
            },
        ).joinToString(" · ")
}
