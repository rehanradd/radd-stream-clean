package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.SeasonGroup
import com.raddstream.app.viewmodel.VipQualityGate

/**
 * The next episode of one series Smart Downloads should fetch, if any.
 *
 * [handle] is the opaque handle of the best keepable copy — the same
 * selection the season-keep plan makes per episode ([seasonKeepPlan]'s
 * twin, for one episode at a time): the best print by [rankKey], its
 * first link with a real handle that is not a page link, and the
 * viewer's quality entitlement. [title] is the episode's own title for
 * the Downloads row; [sizeBytes] is null when the server did not say.
 */
data class SmartDownloadCandidate(
    val handle: String,
    val printLabel: String,
    val title: String,
    val sizeBytes: Long?,
    val season: Int,
    val episode: Int,
    /**
     * Defect C (8 Dec 2026): the best print's other copies — the same
     * rung's runner-ups — so a Smart Downloads episode fails over and
     * switches to a resumable copy exactly like a single download does.
     * Before this field a Smart Downloads episode enqueued with no
     * backups at all, so a transport stall re-tried the same stalled
     * copy and a non-resumable copy restarted from zero forever.
     */
    val backupHandles: List<String> = emptyList(),
    /**
     * Defect C (8 Dec 2026): the quality band the episode was planned
     * for — the best print's resolution — so a resume can tell a
     * same-quality substitution from a quality change. See
     * [DeviceDownloadEntity.band].
     */
    val band: String? = null,
    val releaseId: Int = 0,
)

/** REA #5: the cap options Settings offers — 1, 2 or 5 GB. */
internal val DOWNLOADS_FOR_YOU_CAP_OPTIONS_GB = listOf(1, 2, 5)

/**
 * REA #5: does one more episode fit in the budget? [usedBytes] is the
 * bytes still on the device for episodes Smart Downloads fetched; a
 * candidate whose size the server never stated counts as zero — it is
 * admitted on the bytes the budget can see, never refused for a size
 * nobody stated. Exactly at the cap still fits: the cap is a limit, not
 * a fence with one byte of margin. 1 GB is a billion bytes, the
 * storage-GB the Settings options name, not a gibibyte: the cap is a
 * promise about the phone's storage screen, so it counts the way that
 * screen does.
 */
internal fun downloadsForYouFits(
    usedBytes: Long,
    candidateSizeBytes: Long?,
    capGb: Int,
): Boolean {
    val candidate = candidateSizeBytes ?: 0L
    return usedBytes + candidate <= capGb.toLong() * 1_000_000_000L
}

/**
 * Screenshot pass 3 (30 Nov 2026): the Downloads row title for a Smart
 * Downloads episode. The runner used to file the episode's own title
 * alone — "Episode 3", or a bare episode name with no series — so a row
 * read as an untitled download, and a blank episode title filed as ""
 * became the literal "Video", which the row paints as "Untitled
 * download" (the four untitled rows on build 2484). The series name
 * always leads: "One Piece — Episode 3" when the episode has no own
 * title, "One Piece — The First Voyage" when it does. Blank-safe on
 * both halves; a blank series name falls back to the episode title
 * alone, and a blank episode title falls back to "Episode N". Pure, so
 * [SmartDownloadsPlannerTest] pins the composition without a runner.
 */
internal fun smartDownloadTitle(seriesTitle: String?, candidate: SmartDownloadCandidate): String {
    val series = seriesTitle?.takeIf { it.isNotBlank() }
    val episode = candidate.title.takeIf { it.isNotBlank() }
        ?: "Episode ${candidate.episode}"
    return if (series != null) "$series — $episode" else episode
}

/**
 * Smart Downloads, plan E2 (feature-gap audit #1): the pure choice of
 * which episode comes next for one series — no network, no storage, no
 * settings here, so the rule is testable on its own. The runner owns
 * the gates (switch, Wi-Fi, space) and the enqueue; this object only
 * answers "which episode, if any".
 *
 * The rule: the first episode, in season/episode order, that the
 * viewer has not finished, has no keep or device download for yet, and
 * has a keepable copy. A pack-only episode is skipped exactly like the
 * season-keep plan skips it (a pack is not one episode), and a
 * VIP-locked best print is skipped, never downloaded — a free viewer
 * never gets a premium copy through the back door.
 */
/**
 * Lane3: the print Smart Downloads fetches — nearest band at or
 * below [preferredBand] (panel default quality), else the lowest
 * band above it, best rank inside the chosen band. No preference
 * (or unknown heights) keeps the old best-print rule. Pure.
 */
internal fun pickPreferredPrint(
    prints: List<com.raddstream.app.viewmodel.RankedPrint>,
    preferredBand: String?,
): com.raddstream.app.viewmodel.RankedPrint? {
    if (prints.isEmpty()) return null
    // Smart band words, not raw digits: "4k" used to parse as height 4
    // (so Smart Downloads took the LOWEST print), "uhd" parsed as no
    // preference (biggest print), and panel "auto" also took the
    // biggest print — the opposite of smart. Auto = the 480 class,
    // the same default Play/Download use; 4k/uhd = 2160, sd = 480.
    fun bandHeight(band: String?): Int? = when (band?.trim()?.lowercase()) {
        null, "" -> null
        "auto" -> 480
        "4k", "uhd", "ultra hd", "ultra-hd" -> 2160
        "sd" -> 480
        "hd" -> 720
        "fhd", "fullhd", "full hd" -> 1080
        else -> band.filter { it.isDigit() }.toIntOrNull()?.takeIf { it >= 144 }
    }
    val preferredHeight = bandHeight(preferredBand)
        ?: return prints.maxByOrNull { it.rankKey }
    fun heightOf(print: com.raddstream.app.viewmodel.RankedPrint): Int? =
        bandHeight(print.resolution.wire)
    val known = prints.filter { heightOf(it) != null }
    if (known.isEmpty()) return prints.maxByOrNull { it.rankKey }
    val atOrBelow = known.filter { (heightOf(it) ?: 0) <= preferredHeight }
    val chosenHeight = if (atOrBelow.isNotEmpty()) {
        atOrBelow.maxOf { heightOf(it) ?: 0 }
    } else {
        known.minOf { heightOf(it) ?: Int.MAX_VALUE }
    }
    return known.filter { heightOf(it) == chosenHeight }.maxByOrNull { it.rankKey }
}

object SmartDownloadsPlanner {

    /**
     * @param seasons the series' seasons as the detail layout built them.
     * @param watched (season, episode) pairs the viewer has finished.
     * @param keptHandles handles already kept or downloading, so an
     *   episode that is already on the device is never fetched twice.
     * @param after when non-null, only episodes after this (season,
     *   episode) — the episode that just ended, so the runner can ask
     *   for "what comes next" without re-reading the whole history.
     */
    fun nextEpisode(
        seasons: List<SeasonGroup>,
        watched: Set<Pair<Int, Int>>,
        keptHandles: Set<String>,
        premiumAccess: Boolean,
        freeQualityCap: String,
        after: Pair<Int, Int>? = null,
        // Lane3: panel download_default_quality. Smart Downloads used
        // to always take the best print (1080p) — big, slow, and a
        // VIP-locked best print skipped the episode entirely even
        // when a free lower print existed.
        preferredBand: String? = null,
    ): SmartDownloadCandidate? {
        val ordered: List<Pair<Int, EpisodeGroup>> = seasons
            .sortedBy { it.number }
            .flatMap { season ->
                season.episodes.sortedBy { it.numberWithinSeason }
                    .map { episode -> season.number to episode }
            }
        for ((seasonNumber, episode) in ordered) {
            val key = seasonNumber to episode.numberWithinSeason
            // A Pair has no ordering of its own: "after" is a lexicographic
            // season/episode cursor, compared by hand.
            if (after != null &&
                (seasonNumber < after.first ||
                    (seasonNumber == after.first && episode.numberWithinSeason <= after.second))
            ) continue
            if (key in watched) continue
            if (episode.onlyPacked) continue
            if (episode.prints.flatMap { it.links }.any { it.streamId in keptHandles }) continue
            val allowed = episode.prints.filter {
                VipQualityGate.allowsResolution(it.resolution, premiumAccess, freeQualityCap)
            }
            if (allowed.isEmpty()) continue
            val best = pickPreferredPrint(allowed, preferredBand) ?: continue
            val link = best.links.firstOrNull { !it.streamId.isBlank() && !it.isPageLink } ?: continue
            return SmartDownloadCandidate(
                handle = link.streamId,
                printLabel = best.qualityLabel.orEmpty(),
                title = episode.title ?: "Episode ${episode.numberWithinSeason}",
                sizeBytes = best.sizeBytes,
                season = seasonNumber,
                episode = episode.numberWithinSeason,
                // Defect C (8 Dec 2026): the rung's other copies ride
                // along, so the episode fails over and switches to a
                // resumable copy like a single download does — same
                // selection, same band. A page link is not a copy: it is
                // filtered out, exactly as the chosen link is.
                backupHandles = best.links
                    .filter { !it.isPageLink }
                    .map { it.streamId }
                    .filter { it.isNotBlank() && it != link.streamId },
                band = best.resolution.wire,
                releaseId = best.releaseId,
            )
        }
        return null
    }
}

/**
 * Lane9b smart Wi-Fi proof: an automatic download may start only on
 * Wi-Fi (ethernet reports as Wi-Fi from the probe). Mobile, none and
 * unknown never pass. The runner re-checks this before every series
 * and again inside enqueue, so Wi-Fi dropping mid-pass stops the
 * next episode instead of spending metered data. Pure.
 */
internal fun smartWifiAllows(network: NetworkClass): Boolean =
    network == NetworkClass.WIFI
