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
 * Owner network rule (24 Dec correction): race ahead on Wi-Fi AND
 * on mobile — the mint probe seed is tiny (8 KiB Range in
 * RecipeEngine), so a ready link costs almost no data. What still
 * stops speculation: panel prewarm off, Data Saver, metered data
 * the viewer never allowed, Battery Saver, Kids Mode (mint), and
 * any live playback/download (never steal its bandwidth). An
 * explicit press/focus intent may still warm the cheap detail
 * JSON under Data Saver/busy, but never mints there.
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
 * The gate. Mint (best+2 race, 8 KiB probe seed) runs on Wi-Fi or
 * allowed mobile; detail-only is the cheap fallback; busy
 * playback/download, Data Saver, Battery Saver, panel-off and
 * unallowed metered data stop minting, and stop speculation
 * entirely unless the viewer just pressed/focused the tile.
 */
internal fun predictivePrewarmGate(g: PrewarmGateInput): PrewarmLevel {
    if (g.offline || !g.panelEnabled) return PrewarmLevel.NONE
    val busy = g.playbackBusy || g.downloadBusy
    val meteredBlocked = g.metered && !g.mobileAllowed && !g.onWifi
    if (meteredBlocked) {
        return if (g.intent) PrewarmLevel.DETAIL_ONLY else PrewarmLevel.NONE
    }
    if (busy || g.dataSaver || g.batterySaver || g.kidsMode) {
        return if (g.intent && !g.kidsMode) {
            PrewarmLevel.DETAIL_ONLY
        } else if (g.kidsMode && !busy && !g.dataSaver && !g.batterySaver) {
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
): Int {
    if (level != PrewarmLevel.DETAIL_AND_MINT) return 0
    // Owner 04:19 PKT: Wi-Fi races ahead as much as safely
    // possible (12 titles), mobile same race narrower (6).
    val base = raceBudget(
        if (onWifi) RaceNetwork.WIFI else RaceNetwork.MOBILE,
        panelPrewarmCount,
    ).titles
    return base
}

/** Detail-plan warm cap per pass (cheap JSON, no video bytes). */
internal fun prewarmDetailBudget(onWifi: Boolean, level: PrewarmLevel): Int =
    when (level) {
        PrewarmLevel.NONE -> 0
        PrewarmLevel.DETAIL_ONLY -> 4
        PrewarmLevel.DETAIL_AND_MINT -> if (onWifi) 20 else 8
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
