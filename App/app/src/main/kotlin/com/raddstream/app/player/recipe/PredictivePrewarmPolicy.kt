package com.raddstream.app.player.recipe

/**
 * Predictive instant prewarm policy (24 Dec 2026, owner order).
 *
 * Pure decisions only — callers fetch/mint. The viewer most likely
 * taps what is big, high, first, already started, trending, or in
 * their language, so those titles get their detail + best+2 mint
 * race started before the tap; Play/Download then join a race that
 * is already running or already won instead of starting cold.
 *
 * Owner network rule (24 Dec 04:20 PKT): SAME race on mobile net
 * as Wi-Fi — links loaded before the tap. Metered data and the
 * viewer's Data Saver switch no longer stop the mint (both are
 * defaults, so blocking on them made mobile race dead for the
 * default viewer); they shrink the budget and seed caps instead
 * ([prewarmMintBudget]). What still stops speculation: panel
 * prewarm off, Battery Saver, Kids Mode (mint), offline, and any
 * live playback/download (never steal its bandwidth).
 */

enum class PrewarmSurface { HOME, SEARCH, DETAIL_SIMILAR, PRESS, NEXT_EPISODE }

enum class PrewarmLevel { NONE, DETAIL_ONLY, DETAIL_AND_MINT }

/** One title that could be warmed, with the signals that rank it. */
data class PrewarmCandidate(
    /** Stable dedupe key: work id when known, else post id. */
    val key: String,
    val surface: PrewarmSurface,
    /** 0-based row on screen (hero/continue = 0); lower = likelier. */
    val rowIndex: Int = 0,
    /** 0-based position inside its row/grid; lower = likelier. */
    val colIndex: Int = 0,
    /** Poster area class: 3 hero/continue-wide, 2 large, 1 rail, 0 small. */
    val posterSizeClass: Int = 1,
    val isContinueWatching: Boolean = false,
    val isTrending: Boolean = false,
    val languageMatch: Boolean = false,
    /** Explicit intent: press-down / focus / hover / long-press. */
    val intent: Boolean = false,
    /** Search exact-title match: the typed query IS this title. */
    val exactMatch: Boolean = false,
    /** Source/release popularity; a near-tie break, never a rank override. */
    val popularity: Int = 0,
)

/** Probability score; higher warms first. Pure and total. */
internal fun prewarmScore(c: PrewarmCandidate): Int {
    var score = 0
    if (c.intent) score += 10_000
    if (c.isContinueWatching) score += 4_000
    score += when (c.surface) {
        PrewarmSurface.PRESS -> 3_000
        PrewarmSurface.NEXT_EPISODE -> 2_500
        PrewarmSurface.SEARCH -> 2_000
        PrewarmSurface.HOME -> 1_500
        PrewarmSurface.DETAIL_SIMILAR -> 1_000
    }
    if (c.exactMatch) score += 2_500
    score += c.popularity.coerceIn(0, 1_000) / 20
    if (c.isTrending) score += 600
    if (c.languageMatch) score += 500
    score += c.posterSizeClass.coerceIn(0, 3) * 300
    score -= c.rowIndex.coerceAtLeast(0) * 120
    score -= c.colIndex.coerceAtLeast(0) * 40
    return score
}

/**
 * Rank + dedupe (same title on two rails keeps its best seat) +
 * cap. Stable for equal scores: earlier input wins, so server
 * order breaks ties exactly as painted.
 */
internal fun rankPrewarmCandidates(
    candidates: List<PrewarmCandidate>,
    cap: Int,
): List<PrewarmCandidate> {
    if (cap <= 0) return emptyList()
    val bestByKey = LinkedHashMap<String, PrewarmCandidate>()
    for (c in candidates) {
        if (c.key.isBlank()) continue
        val existing = bestByKey[c.key]
        if (existing == null || prewarmScore(c) > prewarmScore(existing)) {
            bestByKey[c.key] = c
        }
    }
    return bestByKey.values
        .withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<PrewarmCandidate>> { prewarmScore(it.value) }
                .thenBy { it.index },
        )
        .take(cap)
        .map { it.value }
}

/** Everything the bandwidth/battery gate reads, in one snapshot. */
data class PrewarmGateInput(
    val panelEnabled: Boolean = true,
    val dataSaver: Boolean = false,
    val onWifi: Boolean = false,
    val metered: Boolean = false,
    val mobileAllowed: Boolean = false,
    val batterySaver: Boolean = false,
    val playbackBusy: Boolean = false,
    val downloadBusy: Boolean = false,
    val kidsMode: Boolean = false,
    /** Explicit press/focus intent for this one title. */
    val intent: Boolean = false,
    val offline: Boolean = false,
)

/**
 * The gate. Mint (best+2 race, capped probe seed) runs on Wi-Fi
 * AND mobile/metered alike (owner 24 Dec); Data Saver and metered
 * shrink [prewarmMintBudget], they do not block. Busy playback/
 * download, Battery Saver, panel-off and offline stop minting;
 * explicit press/focus may still warm cheap detail JSON there.
 */
internal fun predictivePrewarmGate(g: PrewarmGateInput): PrewarmLevel {
    if (g.offline || !g.panelEnabled) return PrewarmLevel.NONE
    val busy = g.playbackBusy || g.downloadBusy
    if (busy || g.batterySaver || g.kidsMode) {
        return if (g.intent && !g.kidsMode) {
            PrewarmLevel.DETAIL_ONLY
        } else if (g.kidsMode && !busy && !g.batterySaver) {
            // Kids detail warm is the existing filtered-rail behaviour;
            // only the mint is withheld there.
            PrewarmLevel.DETAIL_ONLY
        } else {
            PrewarmLevel.NONE
        }
    }
    return PrewarmLevel.DETAIL_AND_MINT
}

/**
 * How many titles may mint in one pass. Wi-Fi races wider; mobile
 * still races (owner correction) but narrower, one title at a
 * time, best+2 inside the title — safe load, small seed.
 */
internal fun prewarmMintBudget(
    onWifi: Boolean,
    level: PrewarmLevel,
    panelPrewarmCount: Int? = null,
    dataSaver: Boolean = false,
    metered: Boolean = false,
): Int {
    if (level != PrewarmLevel.DETAIL_AND_MINT) return 0
    // Owner 04:19-04:20 PKT: Wi-Fi races ahead as much as safely
    // possible (12 titles); mobile same race, small seed — Data
    // Saver on races 2 titles, off races the mobile budget (6).
    // A metered hotspot spends like mobile, not Wi-Fi.
    val wifiShape = onWifi && !metered
    val base = raceBudget(
        if (wifiShape) RaceNetwork.WIFI else RaceNetwork.MOBILE,
        panelPrewarmCount,
    ).titles
    return if (!wifiShape && dataSaver) minOf(base, 2) else base
}

/** Detail-plan warm cap per pass (cheap JSON, no video bytes). */
internal fun prewarmDetailBudget(
    onWifi: Boolean,
    level: PrewarmLevel,
    dataSaver: Boolean = false,
    metered: Boolean = false,
): Int = when (level) {
    PrewarmLevel.NONE -> 0
    PrewarmLevel.DETAIL_ONLY -> 4
    PrewarmLevel.DETAIL_AND_MINT -> when {
        onWifi && !metered -> 20
        dataSaver -> 6
        else -> 8
    }
}

/** Probe seed cap for a speculative race: mobile small, Wi-Fi full. */
internal fun prewarmProbeSeedBytes(
    onWifi: Boolean,
    metered: Boolean,
    dataSaver: Boolean,
): Int = when {
    onWifi && !metered -> 128 * 1024
    dataSaver -> 32 * 1024
    else -> 64 * 1024
}

/** Preview/next seed cap: null keeps the Wi-Fi first-seed window. */
internal fun prewarmPreviewSeedBytes(
    onWifi: Boolean,
    metered: Boolean,
    dataSaver: Boolean,
): Long? =
    // 26 Dec owner: detail seed 10-20s at Auto 720p (~8MiB first-seed
    // window) on Wi-Fi AND mobile; only user Data Saver shrinks it.
    if (dataSaver) 256L * 1024 else null

/** Detail seed bytes for ~15s at the band's nominal bitrate,
 *  both networks strong; only user Data Saver shrinks. */
internal fun seedBytesForBand(band: String?, dataSaver: Boolean): Int {
    if (dataSaver) return 256 * 1024
    val bps = com.raddstream.app.player.AdaptiveQualitySwitcher
        .nominalBitrateFor(band ?: "720p")
    return (bps * 15L / 8L).coerceIn(2L * 1024 * 1024, 8L * 1024 * 1024).toInt()
}

enum class WarmFreshness { FRESH, REFRESH_SOON, EXPIRED, UNKNOWN }

/**
 * TTL truth for a warmed mint: fresh inside the 90 s cap and the
 * recipe mint TTL, refresh-soon in the last quarter so a still-
 * visible title re-races before Play finds it dead, expired after.
 * A backwards clock is UNKNOWN, never fresh.
 */
internal fun warmFreshness(
    mintedAtMs: Long?,
    nowMs: Long,
    mintTtlSeconds: Long? = null,
): WarmFreshness {
    val atMs = mintedAtMs ?: return WarmFreshness.UNKNOWN
    if (nowMs < atMs) return WarmFreshness.UNKNOWN
    val ttlMs = mintTtlSeconds?.takeIf { it > 0 }
        ?.coerceAtMost(86_400L)?.times(1000L)
    val windowMs = minOf(MINT_WARM_FRESH_MS, ttlMs ?: MINT_WARM_FRESH_MS)
    val ageMs = nowMs - atMs
    return when {
        ageMs > windowMs -> WarmFreshness.EXPIRED
        ageMs >= windowMs * 3 / 4 -> WarmFreshness.REFRESH_SOON
        else -> WarmFreshness.FRESH
    }
}

internal fun shouldRefreshWarm(
    mintedAtMs: Long?,
    nowMs: Long,
    mintTtlSeconds: Long? = null,
    stillVisible: Boolean,
): Boolean = stillVisible && warmFreshness(mintedAtMs, nowMs, mintTtlSeconds) !=
    WarmFreshness.FRESH

/**
 * Cancel-offscreen selection: active warm keys that are neither
 * still visible nor held by explicit intent. Playback/download
 * start uses the stronger cancelInFlight; this is the scroll /
 * query-change sweep that keeps speculation on what is painted.
 */
internal fun prewarmCancelKeys(
    activeKeys: Collection<String>,
    visibleKeys: Collection<String>,
    intentKeys: Collection<String> = emptyList(),
): Set<String> {
    val keep = visibleKeys.toSet() + intentKeys.toSet()
    return activeKeys.filter { it !in keep }.toSet()
}

/**
 * Visible + neighbours order for one rail/grid: the painted
 * window first (in paint order), then one step below, one step
 * above, alternating out to [neighbourRadius]. This is the
 * predictive queue's admission order on Home scroll / Search /
 * Detail similar — what the viewer sees warms before what they
 * might scroll to, and the cap is hard.
 */
internal fun visibleNeighbourOrder(
    total: Int,
    firstVisible: Int,
    visibleCount: Int,
    neighbourRadius: Int,
    cap: Int,
): List<Int> {
    if (total <= 0 || cap <= 0 || visibleCount <= 0) return emptyList()
    val first = firstVisible.coerceIn(0, total - 1)
    val lastVisible = minOf(total - 1, first + visibleCount - 1)
    val out = ArrayList<Int>(minOf(cap, total))
    for (i in first..lastVisible) {
        if (out.size >= cap) return out
        out += i
    }
    var step = 1
    while (step <= neighbourRadius && out.size < cap) {
        val below = lastVisible + step
        if (below < total) out += below
        if (out.size >= cap) break
        val above = first - step
        if (above >= 0) out += above
        step++
    }
    return out
}

/** One predictive queue pass: titles, parallelism, byte budgets. */
data class PrewarmQueuePlan(
    val mintTitles: Int,
    val concurrency: Int,
    /** Estimated probe bytes this pass may spend (best+2 heads). */
    val probeBudgetBytes: Long,
    /** Detail winner seed cap this network shape may spend. */
    val seedBudgetBytes: Long,
)

/** Estimated progressive probe cost per title: best+2 heads at
 *  the 16 KiB early-exit verdict size. Manifest legs can read
 *  past it inside the probe cap; the budget is admission, and
 *  the per-recipe cap stays the hard byte bound. */
internal const val PREWARM_PROBE_COST_PER_TITLE_BYTES: Long = 48L * 1024

/**
 * Queue shape (owner 04:19-04:20 PKT): Wi-Fi races 12 titles
 * 3-parallel, mobile the same race 6 titles 2-parallel with a
 * small seed, Data Saver mobile 2 titles. Detail-only spends
 * no probe bytes at all.
 */
internal fun prewarmQueuePlan(
    onWifi: Boolean,
    metered: Boolean,
    dataSaver: Boolean,
    level: PrewarmLevel,
    panelPrewarmCount: Int? = null,
): PrewarmQueuePlan {
    if (level != PrewarmLevel.DETAIL_AND_MINT) {
        return PrewarmQueuePlan(0, 2, 0L, 0L)
    }
    val wifiShape = onWifi && !metered
    val titles = prewarmMintBudget(
        onWifi, level, panelPrewarmCount,
        dataSaver = dataSaver, metered = metered,
    )
    return when {
        wifiShape -> PrewarmQueuePlan(
            mintTitles = titles, concurrency = 3,
            probeBudgetBytes = 768L * 1024,
            seedBudgetBytes = 2L * 1024 * 1024,
        )
        dataSaver -> PrewarmQueuePlan(
            mintTitles = titles, concurrency = 2,
            probeBudgetBytes = 128L * 1024,
            seedBudgetBytes = 256L * 1024,
        )
        else -> PrewarmQueuePlan(
            mintTitles = titles, concurrency = 2,
            probeBudgetBytes = 384L * 1024,
            seedBudgetBytes = 512L * 1024,
        )
    }
}

/** Titles admitted: requested, plan cap, and probe budget — the
 *  smallest wins, so a queue can never spend past its budget
 *  by asking for more titles. */
internal fun prewarmQueueAdmitCount(
    plan: PrewarmQueuePlan,
    requestedMintTitles: Int,
): Int {
    if (requestedMintTitles <= 0 || plan.mintTitles <= 0) return 0
    val byBudget = (plan.probeBudgetBytes /
        PREWARM_PROBE_COST_PER_TITLE_BYTES).toInt()
    return minOf(requestedMintTitles, plan.mintTitles, byBudget)
        .coerceAtLeast(0)
}
