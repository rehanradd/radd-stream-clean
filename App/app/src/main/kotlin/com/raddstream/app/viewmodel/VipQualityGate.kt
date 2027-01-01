package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Resolution
import com.raddstream.app.player.LadderForScope
import java.util.Locale

/**
 * The paid tier's only quality promise: 4K and Full HD are part of VIP.
 *
 * Applied in two places, from the same rule: the detail screen never offers a premium source to
 * a viewer the ledger has not confirmed, and the player never stages one as a quality choice or
 * a binge look-ahead. The rewarded-ad pass is deliberately NOT consulted here — it buys
 * ad-free viewing, not a higher rung, and the VIP card says exactly that.
 *
 * Nothing is invented for a viewer who is entitled: [gate] returns the original object when the
 * answer is yes, so the happy path stays byte-for-byte what it was before this gate existed.
 */
object VipQualityGate {

    /** The sentence the detail screen shows when a tap hits a locked rung. */
    const val LOCKED_MESSAGE = "4K and 1080p sources are part of VIP. Upgrade to unlock them."

    private val PREMIUM_BANDS = setOf("2160p", "4k", "uhd", "1080p", "fullhd", "fhd")
    private val PREMIUM_LABEL_HINTS = listOf("2160", "1080", "4k", "uhd", "full hd", "fullhd", "fhd")

    /** The 720p rungs, premium only when the operator capped free at 480p. */
    private val CAP_480P_BANDS = setOf("720p", "hd")
    private val CAP_480P_LABEL_HINTS = listOf("720")

    /**
     * The sentence for a locked rung under this free cap. The shipped cap is
     * 480p, so the 720p wording is the only other one — a cap the server
     * never sends reads as 480p, the standing launch default.
     */
    fun lockedMessage(freeQualityCap: String): String = when (freeQualityCap) {
        "480p" -> "720p, 1080p and 4K sources are part of VIP. Upgrade to unlock them."
        "1080p" -> "4K sources are part of VIP. Upgrade to unlock them."
        else -> LOCKED_MESSAGE
    }

    fun isPremiumResolution(resolution: Resolution): Boolean =
        resolution == Resolution.R2160 || resolution == Resolution.R1080

    /** The same, under the operator's free cap: at 480p, 720p is premium too. */
    fun isPremiumResolution(resolution: Resolution, freeQualityCap: String): Boolean =
        if (freeQualityCap == "1080p") resolution == Resolution.R2160
        else isPremiumResolution(resolution) ||
            (freeQualityCap == "480p" && resolution == Resolution.R720)

    /** A canonical rung band (`2160p`, `1080p`) or the shorthand the switch may carry. */
    fun isPremiumBand(band: String?): Boolean = isPremiumBand(band, "720p")

    /** The same, under the operator's free cap: at 480p, 720p is premium too. */
    fun isPremiumBand(band: String?, freeQualityCap: String): Boolean {
        val key = band?.trim()?.lowercase(Locale.ROOT)?.replace(" ", "").orEmpty()
        if (key.isEmpty()) return false
        if (freeQualityCap == "1080p") return key in setOf("2160p", "4k", "uhd")
        if (key in PREMIUM_BANDS) return true
        return freeQualityCap == "480p" && key in CAP_480P_BANDS
    }

    /** The fallback when a rung has no canonical band: the server's own words for the picture. */
    fun isPremiumLabel(label: String?): Boolean = isPremiumLabel(label, "720p")

    /** The same, under the operator's free cap: at 480p, a "720" label is premium too. */
    fun isPremiumLabel(label: String?, freeQualityCap: String): Boolean {
        val key = label?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (key.isEmpty()) return false
        if (freeQualityCap == "1080p") return listOf("2160", "4k", "uhd").any { it in key }
        if (PREMIUM_LABEL_HINTS.any { it in key }) return true
        return freeQualityCap == "480p" && CAP_480P_LABEL_HINTS.any { it in key }
    }

    /**
     * Whether the top rungs are locked for this viewer at all. The operator decides: with the
     * `quality_gate` switch off nobody is restricted, because hiding 1080p and 4K from a free
     * viewer is a pricing decision and not this app's to make. Both ViewModels ask here rather
     * than restating the rule, so the detail page and the player can never disagree.
     */
    fun premiumAccess(gateEnabled: Boolean, isVip: Boolean): Boolean = isVip || !gateEnabled

    fun allowsBand(band: String?, isVip: Boolean): Boolean =
        allowsBand(band, isVip, "720p")

    /** The same, under the operator's free cap: at 480p, 720p is premium too. */
    fun allowsBand(band: String?, isVip: Boolean, freeQualityCap: String): Boolean =
        isVip || !isPremiumBand(band, freeQualityCap)

    fun allowsResolution(resolution: Resolution, isVip: Boolean): Boolean =
        allowsResolution(resolution, isVip, "720p")

    /** The same, under the operator's free cap: at 480p, 720p is premium too. */
    fun allowsResolution(resolution: Resolution, isVip: Boolean, freeQualityCap: String): Boolean =
        isVip || !isPremiumResolution(resolution, freeQualityCap)

    /**
     * The ladder a non-VIP viewer may actually choose from. A premium band disappears together
     * with its `auto` pointer and its download-only listing; when nothing is left the ladder is
     * empty, which is the honest answer — there is no free picture to offer on this scope.
     */
    fun gate(ladder: LadderForScope, isVip: Boolean): LadderForScope =
        gate(ladder, isVip, "720p")

    /** The same, under the operator's free cap: at 480p, 720p leaves the ladder too. */
    fun gate(ladder: LadderForScope, isVip: Boolean, freeQualityCap: String): LadderForScope {
        if (isVip) return ladder
        val kept = ladder.options.filter {
            !isPremiumBand(it.band, freeQualityCap) && !isPremiumLabel(it.title, freeQualityCap)
        }
        if (kept.size == ladder.options.size) return ladder
        val bands = kept.mapTo(HashSet()) { it.band }
        return LadderForScope(
            options = kept,
            autoBand = ladder.autoBand?.takeIf { it in bands },
            downloadOnlyBands = ladder.downloadOnlyBands.filter { it in bands },
        )
    }

    /**
     * The release layout with premium prints removed. Episodes and seasons that lose every
     * print disappear with them, and the counters/capability chips are rebuilt from what is
     * left, so the header never advertises "4K" for a page that will not play it.
     */
    fun gate(layout: ReleaseLayout, isVip: Boolean): ReleaseLayout =
        gate(layout, isVip, "720p")

    /** The same, under the operator's free cap: at 480p, 720p prints leave the layout too. */
    fun gate(layout: ReleaseLayout, isVip: Boolean, freeQualityCap: String): ReleaseLayout {
        if (isVip) return layout
        val workPrints = layout.workPrints.filterNot {
            isPremiumResolution(it.resolution, freeQualityCap)
        }
        val seasons = layout.seasons.mapNotNull { season ->
            val episodes = season.episodes.mapNotNull { episode ->
                val prints = episode.prints.filterNot {
                    isPremiumResolution(it.resolution, freeQualityCap)
                }
                if (prints.isEmpty()) null else episode.copy(prints = prints)
            }
            val packedPrints = season.packedPrints.filterNot {
                isPremiumResolution(it.resolution, freeQualityCap)
            }
            if (episodes.isEmpty() && packedPrints.isEmpty()) null
            else season.copy(episodes = episodes, packedPrints = packedPrints)
        }
        val remaining = workPrints +
            seasons.flatMap { season -> season.episodes.flatMap { it.prints } + season.packedPrints }
        return layout.copy(
            seasons = seasons,
            workPrints = workPrints,
            capabilities = ReleaseLayoutBuilder.capabilitiesOf(remaining),
            officialPrintCount = remaining.count { it.isOfficialPrint },
            camPrintCount = remaining.count { it.isCam },
            totalPrints = remaining.size,
        )
    }

    /** True when the ungated content has at least one 4K/1080p source worth an upsell. */
    fun hasPremiumPrints(layout: ReleaseLayout): Boolean =
        hasPremiumPrints(layout, "720p")

    /** The same, under the operator's free cap: at 480p, a 720p source is one too. */
    fun hasPremiumPrints(layout: ReleaseLayout, freeQualityCap: String): Boolean =
        (layout.workPrints +
            layout.seasons.flatMap { season -> season.episodes.flatMap { it.prints } + season.packedPrints })
            .any { isPremiumResolution(it.resolution, freeQualityCap) }

    /**
     * Session 121 (P-10): the same premium check, but only for a print the viewer can
     * actually play. A 1080p download-only copy is not a VIP unlock, it is a keep —
     * the old check counted resolution alone, so a title whose every premium print
     * was download-only still got the "4K and 1080p are part of VIP" card while
     * nothing on it could play at all.
     */
    fun hasPlayablePremiumPrints(layout: ReleaseLayout, freeQualityCap: String): Boolean =
        (layout.workPrints +
            layout.seasons.flatMap { season -> season.episodes.flatMap { it.prints } + season.packedPrints })
            .any { isPremiumResolution(it.resolution, freeQualityCap) && (it.playableHere || it.opensProviderPage) }
}


/**
 * Premium lock rules (owner 22:46-22:47 PKT), pure and fail-free:
 * master OFF or VIP or premium-for-all = never locked, badges/sheets
 * hidden. ON: episode rule wins over season, season over title;
 * a free override at the same level wins over a lock. Quality locks
 * are separate so Auto can pick the best free rung and never fail on
 * a locked one. Play and Download read this same policy.
 */
object PremiumLockPolicy {
    data class Rules(
        val lockedTitleIds: Set<Int> = emptySet(),
        val freeTitleIds: Set<Int> = emptySet(),
        val lockedSeasons: Set<String> = emptySet(),
        val freeSeasons: Set<String> = emptySet(),
        val lockedEpisodes: Set<String> = emptySet(),
        val freeEpisodes: Set<String> = emptySet(),
        val lockedQualities: Set<String> = emptySet(),
        val freeQualities: Set<String> = emptySet(),
        /** First N episodes of a series free (S1E1..N); -1 = rule off (legacy callers). */
        val freeEpisodeLimit: Int = -1,
    ) {
        companion object {
            val NONE = Rules()
            fun from(locks: com.raddstream.app.network.models.VipPremiumLocks): Rules = Rules(
                lockedTitleIds = locks.lockedTitleIds.toSet(),
                freeTitleIds = locks.freeTitleIds.toSet(),
                lockedSeasons = locks.lockedSeasons.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                freeSeasons = locks.freeSeasons.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                lockedEpisodes = locks.lockedEpisodes.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                freeEpisodes = locks.freeEpisodes.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                lockedQualities = locks.lockedQualities.map { normBand(it) }.filter { it.isNotEmpty() }.toSet(),
                freeQualities = locks.freeQualities.map { normBand(it) }.filter { it.isNotEmpty() }.toSet(),
            )
        }
    }

    private fun normBand(band: String?): String =
        band?.trim()?.lowercase(java.util.Locale.ROOT)?.replace(" ", "").orEmpty()

    /** Any lock UI at all? Master OFF hides every badge and sheet. */
    fun locksVisible(masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean): Boolean =
        masterEnabled && !isVip && !premiumForAll

    fun titleLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, titleId: Int,
    ): Boolean {
        if (!locksVisible(masterEnabled, isVip, premiumForAll)) return false
        if (titleId in rules.freeTitleIds) return false
        return titleId in rules.lockedTitleIds
    }

    fun seasonLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, titleId: Int, season: Int,
    ): Boolean {
        if (!locksVisible(masterEnabled, isVip, premiumForAll)) return false
        val key = "$titleId:$season"
        if (key in rules.freeSeasons) return false
        if (key in rules.lockedSeasons) return true
        if (titleLocked(masterEnabled, isVip, premiumForAll, rules, titleId)) return true
        // Free-episodes plan: only season 1 carries free episodes.
        return rules.freeEpisodeLimit >= 0 && season > 1
    }

    fun episodeLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, titleId: Int, season: Int, episode: Int,
    ): Boolean {
        if (!locksVisible(masterEnabled, isVip, premiumForAll)) return false
        val key = "$titleId:$season:$episode"
        if (key in rules.freeEpisodes) return false
        if (key in rules.lockedEpisodes) return true
        if (seasonLocked(masterEnabled, isVip, premiumForAll, rules, titleId, season)) return true
        return rules.freeEpisodeLimit >= 0 &&
            !(season == 1 && episode in 1..rules.freeEpisodeLimit)
    }

    /**
     * Exact-target lock for a primary/sheet tap (Team5 lane12):
     * the episode/season the tap will actually play or save is
     * judged, never "some free episode exists somewhere" (which
     * unlocked a locked next episode) and never the bare title
     * lock (which blocked a free episode of a locked title, and
     * missed a locked season/episode of a free title). A movie /
     * whole-work tap (no season) keeps the title rule; a season
     * tap without an episode keeps the season rule.
     */
    fun targetLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, titleId: Int, season: Int?, episode: Int?,
    ): Boolean = when {
        season != null && season > 0 && episode != null && episode > 0 ->
            episodeLocked(masterEnabled, isVip, premiumForAll, rules, titleId, season, episode)
        season != null && season > 0 ->
            seasonLocked(masterEnabled, isVip, premiumForAll, rules, titleId, season)
        else -> titleLocked(masterEnabled, isVip, premiumForAll, rules, titleId)
    }

    /** A batch is locked when ANY episode it would save is locked. */
    fun batchLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, titleId: Int, targets: List<Pair<Int, Int>>,
    ): Boolean = targets.any { (season, episode) ->
        episodeLocked(masterEnabled, isVip, premiumForAll, rules, titleId, season, episode)
    }

    fun qualityLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, band: String?,
    ): Boolean {
        if (!locksVisible(masterEnabled, isVip, premiumForAll)) return false
        val key = normBand(band)
        if (key.isEmpty() || key == "auto") return false
        if (key in rules.freeQualities) return false
        return key in rules.lockedQualities
    }

    /** Count-limit lock (downloads/My List): limit<0 off, else count>=limit locks a NEW add. */
    fun limitReached(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        count: Int, limit: Int,
    ): Boolean = locksVisible(masterEnabled, isVip, premiumForAll) &&
        limit >= 0 && count >= limit

    /** Live TV: channels past the free count (server order index) lock. */
    fun liveChannelLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        index: Int, limit: Int,
    ): Boolean = locksVisible(masterEnabled, isVip, premiumForAll) &&
        limit >= 0 && index >= limit

    /** Best free rung for Auto: first unlocked band, never a locked fail. */
    fun bestFreeBand(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, bandsBestFirst: List<String>,
    ): String? = bandsBestFirst.firstOrNull {
        !qualityLocked(masterEnabled, isVip, premiumForAll, rules, it)
    }
}


/**
 * Premium lock sheet state (24 Dec): what the tap on a locked
 * title/episode/quality answers with. Pure so the sheet, Detail
 * and unit tests read one truth. Master OFF / VIP / premium-for-all
 * never builds a sheet; free options ride along so the viewer can
 * keep watching free instead of hitting a dead end.
 */
data class PremiumLockSheetState(
    val title: String,
    val message: String,
    /** Free bands/episodes the viewer can take right now. */
    val freeOptions: List<String> = emptyList(),
    val showBuy: Boolean = true,
    val showRestore: Boolean = true,
) {
    companion object {
        fun forLock(
            masterEnabled: Boolean,
            isVip: Boolean,
            premiumForAll: Boolean,
            locked: Boolean,
            what: String,
            freeOptions: List<String> = emptyList(),
        ): PremiumLockSheetState? {
            if (!locked ||
                !PremiumLockPolicy.locksVisible(
                    masterEnabled, isVip, premiumForAll,
                )
            ) {
                return null
            }
            val free = freeOptions.map { it.trim() }
                .filter { it.isNotEmpty() }.distinct()
            return PremiumLockSheetState(
                title = "Premium",
                message = "$what is part of Premium. " +
                    if (free.isEmpty()) {
                        "Get Premium to watch it."
                    } else {
                        "You can still watch free: " +
                            free.joinToString(", ") + "."
                    },
                freeOptions = free,
            )
        }
    }
}
