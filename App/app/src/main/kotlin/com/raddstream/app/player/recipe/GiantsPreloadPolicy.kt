package com.raddstream.app.player.recipe

/**
 * Giants instant-playback lane (24 Dec 2026, owner order): the
 * measurable preload numbers in one place, layered on the
 * predictive policy instead of duplicating it.
 *
 * Ranking, the bandwidth gate and cancel-offscreen selection stay
 * in [PredictivePrewarmPolicy] / [prewarmCancelKeys]; the race
 * budget table stays in [raceBudget]. This object only pins what
 * those did not: the Media3 playlist-next preload target, the
 * start-band ceiling a warm race may crown, and the Search pass
 * shape (titles x concurrency x seed budget) the caller executes.
 *
 * Network shape is the owner's landed rule, not a new one: Wi-Fi
 * races wider, mobile runs the same race narrower with a small
 * seed, and busy playback/download, Kids, offline, Data Saver,
 * Battery Saver, panel-off and unallowed metered data are gated
 * before any of this is spent (see [predictivePrewarmGate]).
 */
internal object GiantsPreloadPolicy {

    /**
     * Media3 `ExoPlayer.PreloadConfiguration` target: preload five
     * seconds of the NEXT playlist item. Media3 only starts that
     * preload when no media is loading for the current item, so it
     * never steals current playback bandwidth; with the app's
     * usual single item it is a no-op until a playlist exists.
     */
    const val PRELOAD_NEXT_DURATION_US: Long = 5_000_000L

    /**
     * Start-band ceiling for an Auto warm race: start at a safe
     * band at or under 720p, then adapt. A warm must never crown
     * a band Play itself would refuse, so the free cap lowers the
     * ceiling exactly as Detail's own race does.
     */
    const val START_BAND_CAP_HEIGHT: Int = 720

    /** Detail JSON seed estimate per title in a detail-only pass. */
    const val DETAIL_SEED_BYTES_PER_TITLE: Long = 64L * 1024

    fun startBandCapHeight(premium: Boolean, freeCap: String?): Int =
        // Same mapping as VipQualityGate.autoRaceCapHeight: a
        // 1080 free cap races Auto at 720, never 600; only a 480
        // cap lowers the race to the 480 category.
        if (premium || freeCap?.trim()?.lowercase() !in setOf("480p", "480", "sd")) {
            START_BAND_CAP_HEIGHT
        } else {
            600
        }

    /** One Search prewarm pass: how many titles, how parallel, seed cap. */
    data class SearchPassPlan(
        val titles: Int,
        val concurrency: Int,
        val seedBudgetBytes: Long,
    )

    /**
     * Search pass shape from the gate level. DETAIL_AND_MINT is
     * capped by the race budget itself (Wi-Fi 12 titles / 3
     * parallel, mobile 6 / 2, small seed) — the mint budget is a
     * cap on titles warmed, not only on titles awaited.
     * DETAIL_ONLY warms four detail seeds, two at a time.
     */
    fun searchPassPlan(onWifi: Boolean, level: PrewarmLevel): SearchPassPlan =
        when (level) {
            PrewarmLevel.NONE -> SearchPassPlan(titles = 0, concurrency = 0, seedBudgetBytes = 0L)
            PrewarmLevel.DETAIL_ONLY -> {
                val titles = prewarmDetailBudget(onWifi, level)
                SearchPassPlan(
                    titles = titles,
                    concurrency = 2,
                    seedBudgetBytes = titles * DETAIL_SEED_BYTES_PER_TITLE,
                )
            }
            PrewarmLevel.DETAIL_AND_MINT -> {
                val budget = raceBudget(if (onWifi) RaceNetwork.WIFI else RaceNetwork.MOBILE)
                SearchPassPlan(
                    titles = budget.titles,
                    concurrency = budget.parallelTitles,
                    seedBudgetBytes = budget.seedBytes,
                )
            }
        }

    /**
     * Exact-title signal for Search ranking: the typed query IS
     * this title (raw or display title), trimmed and case-folded.
     * A blank query matches nothing — discovery ranking must not
     * invent an exact match.
     */
    fun exactTitleMatch(query: String, title: String, displayTitle: String? = null): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        return title.trim().equals(q, ignoreCase = true) ||
            displayTitle?.trim()?.equals(q, ignoreCase = true) == true
    }
}
