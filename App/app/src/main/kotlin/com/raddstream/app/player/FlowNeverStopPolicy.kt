package com.raddstream.app.player

/**
 * Owner rule (23 Dec 2026): desire first, need always.
 * User wish may be 1080p / Hindi / E2 / one channel. User need is
 * watch now. Missing wish shifts to nearest available with a small
 * notice; flow never stops on Loading or a dead end.
 */
object FlowNeverStopPolicy {
    /** Next available episode after [current], skipping missing numbers. */
    fun nextAvailableEpisode(current: Int, available: Collection<Int>): Int? =
        available.filter { it > current }.minOrNull()

    fun previousAvailableEpisode(current: Int, available: Collection<Int>): Int? =
        available.filter { it in 1 until current }.maxOrNull()

    fun episodeSkipNotice(current: Int, chosen: Int): String? =
        PlayerAuditPolicy.skippedEpisodeLabel(current, chosen)

    /** Language desire -> need: preferred, fallback chain, then any available. */
    fun languageChoice(
        preferred: String?,
        fallbacks: List<String?>,
        available: Collection<String>,
    ): String? {
        val clean = available.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return null
        val wanted = (listOf(preferred) + fallbacks)
            .mapNotNull { it?.trim()?.takeIf { v -> v.isNotEmpty() } }
        for (want in wanted) {
            clean.firstOrNull { it.equals(want, ignoreCase = true) }?.let { return it }
        }
        return clean.first()
    }

    fun languageNotice(preferred: String?, chosen: String?, kind: String): String? {
        val want = preferred?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val got = chosen?.trim()?.takeIf { it.isNotEmpty() } ?: return "$want $kind not available"
        return if (want.equals(got, ignoreCase = true)) null
        else "$want $kind not available, playing $got"
    }

    /** Quality desire -> need: exact, nearest lower, then nearest higher. */
    fun qualityChoice(preferredBand: String?, availableBands: List<String>): String? =
        PlayerAuditPolicy.manualBandCarry(preferredBand, availableBands)
            ?: availableBands.firstOrNull()

    /** Live desire -> need: same category/language first, then any alive. */
    fun <T> liveFallback(
        current: T,
        candidates: List<T>,
        isAlive: (T) -> Boolean,
        sameGroup: (T, T) -> Boolean,
    ): T? {
        val alive = candidates.filter { it != current && isAlive(it) }
        return alive.firstOrNull { sameGroup(current, it) } ?: alive.firstOrNull()
    }

    fun liveNotice(wantedName: String, chosenName: String?): String =
        if (chosenName.isNullOrBlank()) "$wantedName is unavailable right now."
        else "$wantedName unavailable — playing $chosenName"

    /** Search/detail/download dead end always offers a next step. */
    fun nextStep(hasResults: Boolean, hasCache: Boolean, hasSimilar: Boolean): String = when {
        hasResults -> "show_results"
        hasCache -> "show_cached"
        hasSimilar -> "show_similar"
        else -> "show_trending"
    }
}
