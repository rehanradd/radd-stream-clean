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

    /**
     * The one entitlement truth (leak fix): a VIP flag whose
     * `vip_until` has passed is a stale trial/premium and entitles
     * nothing, however long the cached answer sits unrefreshed.
     * `vip_until <= 0` is the server's no-expiry shape and stays
     * entitled, as every existing reader already treated it.
     * Evaluated at read time, so expiry while the app stays open
     * flips the answer without waiting for the next poll.
     */
    fun entitled(vip: Boolean, vipUntilSec: Double, nowMs: Long): Boolean =
        vip && (vipUntilSec <= 0.0 || vipUntilSec * 1000.0 > nowMs.toDouble())

    /**
     * A live device trial entitles exactly like premium (owner
     * plan: trial is full Premium). The stored countdown decays
     * from its recorded instant — the raw stored seconds alone
     * stayed positive forever after expiry (stale trial). A
     * countdown with no recorded instant proves nothing.
     */
    fun trialEntitled(
        trialStoredSeconds: Double,
        trialRecordedAtMs: Long,
        nowMs: Long,
    ): Boolean {
        if (trialRecordedAtMs <= 0L) return false
        if (!trialStoredSeconds.isFinite() || trialStoredSeconds <= 0.0) return false
        val elapsedSec = (nowMs - trialRecordedAtMs).coerceAtLeast(0L) / 1000.0
        return trialStoredSeconds - elapsedSec > 0.0
    }

    /** Premium or trial, whichever fact is live; neither stale. */
    fun viewerEntitled(
        vip: Boolean,
        vipUntilSec: Double,
        trialStoredSeconds: Double,
        trialRecordedAtMs: Long,
        nowMs: Long,
    ): Boolean = com.raddstream.app.data.TrustedClock.entitlementFresh() &&
        (entitled(vip, vipUntilSec, nowMs) ||
            trialEntitled(trialStoredSeconds, trialRecordedAtMs, nowMs))

    /** Free cap height; an unrecognised cap reads as the shipped 720p. */
    fun freeCapHeight(freeQualityCap: String?): Int = when (
        freeQualityCap?.trim()?.lowercase(Locale.ROOT)
    ) {
        "480p", "480", "sd" -> 480
        "1080p", "1080", "fhd", "fullhd" -> 1080
        else -> 720
    }

    /**
     * Auto race ceiling for a free viewer, one mapping everywhere
     * (Detail/Player/MintWarm disagreed): 480 cap races the 480
     * category (<=600, so a 540p copy still starts), 720 cap races
     * 720, and a 1080 free cap still races Auto at the 720
     * first-frame ceiling — the old `else -> 600` silently capped
     * a 1080-cap viewer's Auto at 480-category. Manual picks
     * never read this and stay exact.
     */
    fun autoRaceCapHeight(freeQualityCap: String?): Int =
        if (freeCapHeight(freeQualityCap) == 480) 600 else 720

    /** Category height of a band, or null when the band names no size. */
    fun bandCategoryHeight(band: String?): Int? {
        val key = band?.trim()?.lowercase(Locale.ROOT)
            ?.replace(" ", "")?.replace("-", "") ?: return null
        val height = when (key) {
            "sd" -> 480
            "hd" -> 720
            "fhd", "fullhd" -> 1080
            "uhd", "4k" -> 2160
            "2k" -> 1440
            else -> key.removeSuffix("p").toIntOrNull()
                ?.takeIf { it in 144..4320 } ?: return null
        }
        // Category truth, same boundaries as QualityCategory:
        // 540p is the 480 class, 800p is the 720 class, 1000p is
        // the 1080 class — the label height alone mis-gated all
        // three against a 480/720 cap.
        return when {
            height <= 600 -> 480
            height <= 900 -> 720
            height <= 1260 -> 1080
            height <= 1800 -> 1440
            else -> 2160
        }
    }

    /**
     * The sentence for a locked rung under this free cap. The
     * shipped cap is 720p (Free plan); 480/1080 are admin options.
     */
    fun lockedMessage(freeQualityCap: String): String = when (freeCapHeight(freeQualityCap)) {
        480 -> "720p, 1080p and 4K sources are part of VIP. Upgrade to unlock them."
        1080 -> "4K sources are part of VIP. Upgrade to unlock them."
        else -> LOCKED_MESSAGE
    }

    fun isPremiumResolution(resolution: Resolution): Boolean =
        isPremiumResolution(resolution, "720p")

    /**
     * The same, under the operator's free cap. UNKNOWN is premium
     * for a free viewer (leak fix): a print whose size nobody
     * recorded was assumed <= cap and played free at whatever
     * height it really was. Unknown quality is never faked as a
     * free band; premium/trial and gate-off viewers are
     * unaffected because every caller passes premiumAccess.
     */
    fun isPremiumResolution(resolution: Resolution, freeQualityCap: String): Boolean =
        when (resolution) {
            Resolution.UNKNOWN -> true
            Resolution.R2160 -> true
            Resolution.R1080 -> freeCapHeight(freeQualityCap) < 1080
            Resolution.R720 -> freeCapHeight(freeQualityCap) < 720
            else -> false
        }

    /** A canonical rung band (`2160p`, `1080p`) or the shorthand the switch may carry. */
    fun isPremiumBand(band: String?): Boolean = isPremiumBand(band, "720p")

    /**
     * The same, under the operator's free cap. An unknown or
     * unparseable band is premium for a free viewer (see
     * [isPremiumResolution]); `auto` is a selection, not a rung,
     * and is never premium by itself — it resolves to the best
     * free rung or to nothing.
     */
    /** Raw named height (800p -> 800), null when unnamed. */
    fun bandHeightRaw(band: String?): Int? {
        val key = band?.trim()?.lowercase(Locale.ROOT)
            ?.replace(" ", "")?.replace("-", "") ?: return null
        return when (key) {
            "sd" -> 480; "hd" -> 720; "fhd", "fullhd" -> 1080
            "uhd", "4k" -> 2160; "2k" -> 1440
            else -> key.removeSuffix("p").toIntOrNull()
                ?.takeIf { it in 144..4320 }
        }
    }

    fun isPremiumBand(band: String?, freeQualityCap: String): Boolean {
        val key = band?.trim()?.lowercase(Locale.ROOT)?.replace(" ", "").orEmpty()
        if (key == "auto") return false
        // Exact height cap: 800p under a 720p cap is premium,
        // category rounding (800 = "720 class") leaked it free.
        val height = bandHeightRaw(band) ?: return true
        return height > freeCapHeight(freeQualityCap)
    }

    /** The fallback when a rung has no canonical band: the server's own words for the picture. */
    fun isPremiumLabel(label: String?): Boolean = isPremiumLabel(label, "720p")

    /** The same, under the operator's free cap: at 480p, a "720" label is premium too. */
    fun isPremiumLabel(label: String?, freeQualityCap: String): Boolean {
        val key = label?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (key.isEmpty()) return false
        val cap = freeCapHeight(freeQualityCap)
        if (listOf("2160", "4k", "uhd").any { it in key }) return true
        if (listOf("full hd", "fullhd", "fhd").any { it in key }) return cap < 1080
        val named = Regex("(\\d{3,4})\\s*p").find(key)
            ?.groupValues?.get(1)?.toIntOrNull()
        if (named != null) return named > cap
        if ("1080" in key) return cap < 1080
        if ("720" in key) return cap < 720
        return false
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

    /**
     * Start band a non-premium viewer may actually send to /play
     * (2 Jan Chor Nikal title 48, Revyl v83): a remembered/
     * selected/print band of 1080p survived trial expiry, the
     * server answered 403 premium_locked_quality, and Play sat
     * buffering retrying the same band. A premium band steps
     * down to the best free rung on this ladder, else the cap
     * itself (the server retargets Auto to the same cap).
     * Premium viewers and free bands pass through exact.
     */
    fun freeCappedStartBand(
        band: String?,
        rungBands: List<String>,
        premiumAccess: Boolean,
        freeQualityCap: String,
    ): String? {
        if (premiumAccess || band.isNullOrBlank() ||
            !isPremiumBand(band, freeQualityCap)
        ) {
            return band
        }
        return rungBands
            .filter { !isPremiumBand(it, freeQualityCap) }
            .maxByOrNull { bandHeightRaw(it) ?: 0 }
            ?: "${freeCapHeight(freeQualityCap)}p"
    }

    fun allowsResolution(resolution: Resolution, isVip: Boolean): Boolean =
        allowsResolution(resolution, isVip, "720p")

    /** The same, under the operator's free cap: at 480p, 720p is premium too. */
    fun allowsResolution(resolution: Resolution, isVip: Boolean, freeQualityCap: String): Boolean =
        isVip || !isPremiumResolution(resolution, freeQualityCap)

    /**
     * Adaptive print truth (Revyl v79): a print labelled 1080p whose
     * quality_options carry 720/480 rungs is playable free at the cap;
     * gating by the print label alone removed every version and Play
     * died with "No versions". Unknown bands never free a print.
     */
    fun allowsPrint(print: RankedPrint, isVip: Boolean, freeQualityCap: String): Boolean =
        isVip || !isPremiumResolution(print.resolution, freeQualityCap) ||
            print.qualityBands.any { !isPremiumBand(it, freeQualityCap) }

    fun isPremiumPrint(print: RankedPrint, freeQualityCap: String): Boolean =
        !allowsPrint(print, false, freeQualityCap)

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
            isPremiumPrint(it, freeQualityCap)
        }
        val seasons = layout.seasons.mapNotNull { season ->
            val episodes = season.episodes.mapNotNull { episode ->
                val prints = episode.prints.filterNot {
                    isPremiumPrint(it, freeQualityCap)
                }
                if (prints.isEmpty()) null else episode.copy(prints = prints)
            }
            val packedPrints = season.packedPrints.filterNot {
                isPremiumPrint(it, freeQualityCap)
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
        /** Free quality cap band; exact height above it locks. */
        val freeQualityCap: String = "720p",
    ) {
        companion object {
            val NONE = Rules()
            fun from(
                locks: com.raddstream.app.network.models.VipPremiumLocks,
                freeEpisodeLimit: Int = -1,
            ): Rules = Rules(
                freeEpisodeLimit = freeEpisodeLimit,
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
        // Unknown quality is not free quality: a rung nobody sized
        // locks for a free viewer instead of playing at any height.
        if (VipQualityGate.bandCategoryHeight(band) == null) return true
        if (key in rules.lockedQualities) return true
        // Panel quality enforcement is not UI-only and not only
        // the locked list: exact height above the free cap locks
        // at every door that asks this policy.
        return VipQualityGate.isPremiumBand(band, rules.freeQualityCap)
    }

    /**
     * Whole-season pack lock: the pack file holds EVERY episode of
     * the season, so it is locked when ANY episode inside it is
     * locked. Judging it by the season alone leaked Season 1: the
     * season reads free (episodes 1..freeEpisodeLimit are free)
     * while the pack also carries the locked episodes after them,
     * for both play and download. A proven episode range is judged
     * episode by episode (a pack of only free episodes stays free);
     * an unknown range is the whole season, so under the
     * free-episodes plan it locks unless the admin freed the season
     * or title outright. Season null is a movie/whole-work print
     * (title rule only — the episode plan never locks a movie);
     * season 0 is a series pack whose season is unknown, which
     * still carries locked episodes under the plan.
     */
    fun packLocked(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        rules: Rules, titleId: Int, season: Int?,
        episodeFrom: Int? = null, episodeTo: Int? = null,
    ): Boolean {
        if (!locksVisible(masterEnabled, isVip, premiumForAll)) return false
        if (season == null) {
            return titleLocked(masterEnabled, isVip, premiumForAll, rules, titleId)
        }
        if (season <= 0) {
            return titleLocked(masterEnabled, isVip, premiumForAll, rules, titleId) ||
                rules.freeEpisodeLimit >= 0
        }
        if ("$titleId:$season" in rules.freeSeasons) return false
        if (episodeFrom != null && episodeTo != null &&
            episodeFrom > 0 && episodeTo >= episodeFrom
        ) {
            return (episodeFrom..episodeTo).any { episode ->
                episodeLocked(
                    masterEnabled, isVip, premiumForAll,
                    rules, titleId, season, episode,
                )
            }
        }
        if (seasonLocked(masterEnabled, isVip, premiumForAll, rules, titleId, season)) {
            return true
        }
        if (rules.lockedEpisodes.any { it.startsWith("$titleId:$season:") }) return true
        // Season 1 under the free-episodes plan: episodes past the
        // free count are locked and the unknown-range pack holds them.
        return rules.freeEpisodeLimit >= 0
    }

    /**
     * Free-download limit for [extra] NEW downloads against the
     * honest counted total (both ledgers): the batch/double-tap
     * form of [limitReached], so N new rows must all fit, not one.
     */
    fun downloadLimitReached(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        counted: Int, extra: Int, limit: Int,
    ): Boolean = extra > 0 && limitReached(
        masterEnabled, isVip, premiumForAll, counted + extra - 1, limit,
    )

    /**
     * Download count-limit lock: limit<=0 = no limit
     * (backend/admin contract: premium_free_download_limit
     * 0 = unlimited; a stored/parsed 0 must never read as
     * "0 allowed = full at 0 downloads"), else count>=limit
     * locks a NEW add. Downloads ONLY — My List has the opposite
     * zero rule ([myListLimitReached]); sharing this function for
     * My List made an admin limit of 0 mean unlimited titles,
     * while the lock sheet already read 0 as zero free titles.
     */
    fun limitReached(
        masterEnabled: Boolean, isVip: Boolean, premiumForAll: Boolean,
        count: Int, limit: Int,
    ): Boolean = locksVisible(masterEnabled, isVip, premiumForAll) &&
        limit > 0 && count >= limit

    /**
     * My List count-limit lock: limit 0 = zero free titles (the
     * same zero rule as Live TV, premium_free_mylist_limit),
     * never unlimited. A negative limit is a corrupt value and
     * locks nothing rather than everything.
     */
    fun myListLimitReached(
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
            // A full free-download limit is not a locked thing:
            // "Free downloads full (3) is part of Premium" was
            // broken grammar, and listing the full limit as a
            // free option contradicted it. Same wording as the
            // NavGraph download-limit sheet; no free line.
            if (what.startsWith("Free downloads full")) {
                return PremiumLockSheetState(
                    title = "Premium",
                    message = "Your free downloads are full. " +
                        "Delete a download or get Premium for " +
                        "unlimited downloads.",
                )
            }
            // The sheet's green line lists the free options once;
            // the message must not repeat the same list.
            return PremiumLockSheetState(
                title = "Premium",
                message = "$what is part of Premium.",
                freeOptions = free,
            )
        }
    }
}


/**
 * Panel lock rules from the design tokens' saved comma lists — the
 * one parser UI paint and the download gate both read, so a rule
 * the admin set can never paint locked but download free (or the
 * reverse).
 */
fun com.raddstream.app.data.AppDesignTokens.premiumLockRules(): PremiumLockPolicy.Rules =
    PremiumLockPolicy.Rules(
        lockedTitleIds = premiumLockedTitles.splitPremiumIds(),
        freeTitleIds = premiumFreeTitles.splitPremiumIds(),
        lockedSeasons = premiumLockedSeasons.splitPremiumKeys(),
        freeSeasons = premiumFreeSeasons.splitPremiumKeys(),
        lockedEpisodes = premiumLockedEpisodes.splitPremiumKeys(),
        freeEpisodes = premiumFreeEpisodes.splitPremiumKeys(),
        lockedQualities = premiumLockedQualities.splitPremiumKeys()
            .map { it.lowercase().replace(" ", "") }.toSet(),
        freeQualities = premiumFreeQualities.splitPremiumKeys()
            .map { it.lowercase().replace(" ", "") }.toSet(),
        freeEpisodeLimit = premiumFreeEpisodeLimit,
        freeQualityCap = premiumFreeQualityCap,
    )

private fun String.splitPremiumIds(): Set<Int> =
    split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()

private fun String.splitPremiumKeys(): Set<String> =
    split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
