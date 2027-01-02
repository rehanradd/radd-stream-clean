package com.raddstream.app.viewmodel

import com.raddstream.app.data.QualityCategory
import com.raddstream.app.data.cache.CacheCoordinator
import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.coverageIsEpisodePack
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.downloadProtocolVerdict
import com.raddstream.app.data.downloads.normalizeSavedQualityLabel
import com.raddstream.app.data.downloads.provenRecipeCeilingBand
import com.raddstream.app.data.downloads.provenTierHeights
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.AutoLabelTruth
import com.raddstream.app.player.DataSaver
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.LadderRung
import com.raddstream.app.player.QualityDefaultResolver
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.StreamCategory
import com.raddstream.app.player.autoStartOrder
import com.raddstream.app.player.ladderMimeFor
import com.raddstream.app.player.ladderProtocolFor
import com.raddstream.app.player.backupCompatibleWith
import com.raddstream.app.player.backupShapeCompatible
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.bandHeight

/**
 * 2-button detail page (Nov 2026): the pure decision layer behind the
 * Play / Download redesign. The detail page shows exactly two buttons —
 * ▶ Play and ⬇ Download — and every quality choice lives in the
 * selector chips and one [QualitySheetState] (one component, three modes:
 * PLAY, DOWNLOAD, and BROWSE, which only picks a band and starts
 * nothing). Nothing here touches the network or a repository: the
 * ViewModel computes the ladder, these functions turn it into rows,
 * labels and decisions, and the screen paints them. Pure so
 * TwoButtonDetailTest pins every branch without a ViewModel.
 *
 * Rules the rows must never break (report §6.5, §8):
 * - 3856 supersedes the old no-host rule: show the host label when the
 *   server named one (per-host play/download verdicts), "Host unknown"
 *   when it did not; never a URL, codec, source tag, rank score, handle,
 *   or HLS/m3u8/bitrate/cache/resolve jargon;
 * - never invent a size or a download time — unknown means the line is
 *   omitted, never guessed;
 * - VIP rows are shown greyed and locked, never hidden;
 * - a dead band is greyed and not tappable, never a row that fails;
 * - exactly one Recommended row per sheet.
 */

/** Best-first band order for the sheet. Unknown bands keep server order, last. */
internal val SHEET_BAND_ORDER = listOf("2160p", "1080p", "720p", "480p", "sd", "unspecified")

/**
 * 3872: best-first by REAL height — the fixed list sorted 1440p/540p/
 * 360p bands last (index -1), so proven bands hid below Auto/720.
 * Unknown-height bands keep server order after known ones (stable sort).
 */
internal fun <T> List<T>.sortedByBandHeight(band: (T) -> String): List<T> =
    sortedWith(
        compareByDescending<T> { bandHeight(band(it)) }
            .thenBy {
                SHEET_BAND_ORDER.indexOf(band(it).trim().lowercase())
                    .let { i -> if (i < 0) Int.MAX_VALUE else i }
            },
    )

/** Number + plain word, never a number alone and never a word alone. */
fun bandDisplayName(band: String): String = when (QualityCategory.labelOf(band) ?: band.trim().lowercase()) {
    "2160p" -> "4K Ultra HD"
    "1440p" -> "1440p"
    "1080p" -> "1080p Full HD"
    "720p" -> "720p HD"
    "480p" -> "480p"
    // Every QualityCategory must paint here: a missing category
    // fell to else and leaked the exact mint tier (hubcloud
    // Dhurandhar sheet 302p vs saved 360p, 31 Dec 2026).
    "360p" -> "360p"
    "240p" -> "240p"
    "144p" -> "144p"
    "sd" -> "SD"
    // A band that names no quality must not paint its wire word
    // ("unspecified") as a quality claim.
    "unspecified", "unknown", "" -> "Standard quality"
    else -> band
}

/** Sheet label: quality only, no extra words (user order 13 Dec 2026). */
fun shortBandLabel(band: String): String = when (QualityCategory.labelOf(band) ?: band.trim().lowercase()) {
    "2160p" -> "4K"
    "1440p" -> "1440p"
    "1080p" -> "1080p"
    "720p" -> "720p"
    "480p" -> "480p"
    "360p" -> "360p"
    "240p" -> "240p"
    "144p" -> "144p"
    "sd" -> "SD"
    "unspecified", "unknown", "" -> "Standard"
    else -> band.trim()
}

/** What this band is good for, in plain words. Null when the band is unknown. */
fun bestForLine(band: String): String? = when (QualityCategory.labelOf(band) ?: band.trim().lowercase()) {
    "2160p" -> "Best for TV"
    "1080p" -> "Sharp on big screens"
    "720p" -> "Best for phones"
    "480p" -> "Good on slow data"
    "sd" -> "Saves the most space"
    else -> null
}

/**
 * The resolved protocol of one rung copy, from every word it
 * carries (protocol, MIME, stream category, address path) —
 * the one verdict Play staging, the bundle and download
 * preflight all read. Null = shape never proven.
 */
fun optionProtocol(option: QualityOption): String? =
    ladderProtocolFor(
        option.protocol,
        option.mimeType,
        kind = when (option.streamCategory?.container) {
            "DASH" -> "dash"
            "M3U8" -> "hls"
            else -> null
        },
        playUrl = option.playUrl,
    )

/**
 * Download plan recovery (31 Dec 2026, vidrock_dl device FAIL):
 * the download-sheet option can arrive plan-less with an
 * unreadable band ("unknown"/"Standard") even though Play just
 * minted this same copy from a staged recipe plan. Enqueuing
 * that option as-is made a plan-less keep row (band=null) whose
 * playlist fetch hit our own stream door, which refuses recipe
 * copies with 409 recipe_mint_required — the keep then looped
 * "Internet stopped the download" forever while Play worked.
 * Fill ONLY the missing plan/band/protocol from the staged
 * plan for this handle; a caller-named plan/band/protocol
 * always wins, and no staged plan leaves the option untouched.
 */
internal fun QualityOption.withRecoveredDownloadPlan(
    staged: RecipePlan?,
): QualityOption {
    if (staged == null || staged.recipes.isEmpty()) return this
    val recoveredBand = staged.band?.takeIf {
        QualityCategory.labelOf(it) != null
    }
    return copy(
        recipePlan = recipePlan ?: staged,
        band = if (QualityCategory.labelOf(band) != null) band
            else recoveredBand ?: band,
        protocol = protocol ?: staged.protocol
            ?: staged.recommendedRecipe()?.protocol,
    )
}

/** MIME riding beside [optionProtocol] for this rung. */
fun optionMimeType(option: QualityOption): String? =
    ladderMimeFor(optionProtocol(option), option.mimeType)

/** True only for an HLS playlist stream. DASH is also an
 * INSTANT_STREAM category — reading the category kind alone
 * called every DASH rung HLS, and it staged/played/saved as
 * one. Strict word/MIME/container verdict instead. */
fun isHlsOption(option: QualityOption): Boolean =
    optionProtocol(option) == "hls"

/** True only for a DASH manifest stream (plays here, no saver). */
fun isDashOption(option: QualityOption): Boolean =
    optionProtocol(option) == "dash"

/**
 * True for either adaptive manifest (HLS or DASH). Play-side
 * routing that only cares "manifest, quality switches inside
 * it" reads this; anything HLS-specific (the saver, the HLS
 * reader) must read [isHlsOption] / [isDashOption] instead.
 */
fun isManifestOption(option: QualityOption): Boolean =
    optionProtocol(option) == "hls" || optionProtocol(option) == "dash"

/**
 * Vidraft root prevention (28 Dec 2026): same-copy preflight BEFORE
 * Start. A copy the saver cannot save (page, no handle/recipe, DASH
 * shape — the downloader saves HLS/progressive only) must say so on
 * the sheet / at the tap, never "Download started" then a stopped
 * card. Pure: sheet rows, direct pick and keep all read this one
 * verdict, so no door can start what another door refused.
 */
data class DownloadPreflight(
    val canSave: Boolean,
    val reason: String? = null,
    /** P2: saver exists only as conditional/unproven last resort. */
    val conditional: Boolean = false,
)

fun downloadPreflight(option: QualityOption): DownloadPreflight {
    if (option.isProviderPage) {
        return DownloadPreflight(false, "This copy is a page, not a file — it cannot be saved. Try another quality.")
    }
    if (!option.hasDownloadCopy) {
        return DownloadPreflight(false, "No copy to save at this quality yet — try another quality.")
    }
    // Resolved shape, not the raw protocol word alone: a DASH
    // copy proven only by MIME/category/address must refuse
    // here exactly like a protocol=dash copy.
    // Batch B: a recipe-only copy whose recipes are all
    // can_download=false is play-only; the sheet must not
    // promise a save the mint will refuse. A handle copy keeps
    // its legacy door (prepare re-verifies before enqueue).
    val planRecipes = option.recipePlan?.recipes.orEmpty()
    if (option.streamId.isBlank() && planRecipes.isNotEmpty() &&
        planRecipes.none { it.downloadEligible() }
    ) {
        return DownloadPreflight(false, "This copy cannot be saved as a download. Watch it in the app, or try another quality.")
    }
    // P2: the shared enqueue verdict is the only saver verdict;
    // no dashShape mirror to drift from it.
    val verdict = downloadProtocolVerdict(
        optionProtocol(option), option.recipePlan,
    )
    if (verdict.refused) {
        return DownloadPreflight(false, "This copy cannot be saved as a download. Watch it in the app, or try another quality.")
    }
    return DownloadPreflight(
        true,
        conditional = verdict.conditional || option.downloadConditional,
    )
}

/**
 * Prepare-answer twin of [downloadPreflight], one verdict (P2):
 * fatal serving truth (conflict/disabled/dead/blocked) and an
 * explicit play-only word refuse; conditional/unproven proof is
 * not fatal and not proven either -- it saves only flagged
 * [DownloadPreflight.conditional] as last resort, matching the
 * recipe runner tier. Shape reads the shared enqueue verdict.
 */
fun verifiedQualityDownloadVerdict(
    quality: VerifiedDownloadQuality,
): DownloadPreflight {
    val refuse = DownloadPreflight(
        false,
        "This copy cannot be saved as a download. Watch it in the app, or try another quality.",
    )
    if (quality.canDownloadWire == false ||
        quality.downloadableWire == false
    ) return refuse
    val deadWords = setOf("blocked", "dead", "disabled", "unavailable")
    if (quality.servingConflict == true ||
        quality.hostsEnabled == false ||
        quality.registryEnabled == false ||
        quality.servingStatus?.trim()?.lowercase() in deadWords ||
        quality.linkStatus?.trim()?.lowercase() in deadWords ||
        quality.hostStatus?.trim()?.lowercase() in deadWords
    ) return refuse
    val hasCopy = !quality.streamId.isNullOrBlank() ||
        quality.recipes.isNotEmpty()
    if (!hasCopy) return refuse
    val verdict = downloadProtocolVerdict(
        ladderProtocolFor(
            quality.protocol, quality.mimeType,
            playUrl = quality.downloadUrl,
        ),
        RecipePlan(recipes = quality.recipes),
    )
    if (verdict.refused) return refuse
    val conditional = verdict.conditional ||
        quality.servingStatus?.trim()?.lowercase() in
            setOf("conditional", "unproven") ||
        quality.linkProven == false || quality.hostProven == false ||
        quality.proofLevel?.trim()?.uppercase() == "D" ||
        quality.canDownloadProven == false ||
        quality.soleConditional == true
    return DownloadPreflight(true, conditional = conditional)
}

/** Ready never stands on an unsaveable copy. */
fun verifiedQualityCanSave(quality: VerifiedDownloadQuality): Boolean =
    verifiedQualityDownloadVerdict(quality).canSave

/**
 * True quality / language / size for the download sheet, before
 * Start: proven words only — unknown band reads Auto and unknown
 * language reads Original (owner 31 Dec), real values replace them.
 */
fun downloadIdentityLine(option: QualityOption): String {
    val quality = if (isUnspecifiedBand(option.band)) {
        "Auto"
    } else {
        shortBandLabel(option.band)
    }
    val languages = knownTrackLanguages(
        option.audioTracks.map { it.language ?: it.label ?: it.name }
            .ifEmpty { option.audioLanguages },
    ).distinct()
    val language = if (languages.isEmpty()) {
        "Original"
    } else {
        languages.joinToString(" + ") { it.replaceFirstChar { c -> c.uppercase() } }
    }
    val size = option.sizeLine ?: "Size unknown"
    return "$quality · $language · $size"
}

/**
 * Exact-band rule (14 Dec 2026): two band words name the same quality
 * when their heights match ("720p" = "HD", "2160p" = "4K"), or the
 * words match exactly for a band with no height. A different height
 * is a different quality — never a silent substitute for a pick.
 */
fun sameBand(a: String?, b: String?): Boolean =
    QualityCategory.sameCategory(a, b)

/**
 * 3834 Lane A: bands proven inside the playing manifest (HLS
 * master or DASH MPD; 480/720/1080 for a print the detail tier
 * only called HD/720p) merge back into the detail ladder, so
 * Detail and Player offer the same qualities. Only proven
 * bands arrive here; nothing is invented pre-play. Added rows
 * share the manifest winner handle and copy its protocol/MIME
 * verbatim — a DASH winner's added rows stay DASH (playable,
 * download preflight refuses), never relabelled HLS.
 */
fun mergeExpandedQualityBands(ladder: LadderForScope, provenBands: List<String>): LadderForScope {
    val winner = ladder.options.firstOrNull { isManifestOption(it) && it.hasPlayableCopy }
        ?: return ladder
    val existing = ladder.options.map { it.band }
    val added = provenBands.map { it.trim().lowercase() }
        .filter { band -> band.isNotBlank() && existing.none { sameBand(it, band) } }
        .distinct()
        .map { band ->
            winner.copy(
                band = band,
                title = bandDisplayName(band),
                // This band's size is unknown: inheriting the
                // winner's copy size/truth/range painted the same
                // "Copy size …" on every expanded band.
                sizeBytes = null,
                copySizeBytes = null,
                sizeTruth = null,
                sizeEstimateLowBytes = null,
                sizeEstimateHighBytes = null,
                backupHandles = emptyList(),
                copies = 1,
                // Plan band must move with the rung band, or the
                // download drive mints the parent tier exact and
                // fails at 0% after a prepare 200.
                recipePlan = winner.recipePlan?.copy(band = band),
            )
        }
    if (added.isEmpty()) return ladder
    val options = (ladder.options + added).sortedByBandHeight { it.band }
    return ladder.copy(options = options)
}

/**
 * 3834 Lane A: a recipe-minted copy plays under a direct key, not the
 * catalog handle (the redirector refuses recipe-only handles). Rungs
 * for that copy must name the direct key, or a quality tap / Auto hop
 * reloads the refused handle. Distinct-print rungs keep their handles.
 */
fun remapRungsToDirectKey(rungs: List<LadderRung>, fromHandle: String, directKey: String): List<LadderRung> =
    rungs.map { rung ->
        if (rung.streamId == fromHandle) {
            rung.copy(streamId = directKey, backupHandles = emptyList())
        } else {
            rung.copy(backupHandles = rung.backupHandles.filter { it != fromHandle })
        }
    }

/** The option at exactly [band], or null — never the Auto/best fallback. */
fun exactBandOption(options: List<QualityOption>, band: String?): QualityOption? =
    band?.takeIf { it.isNotBlank() && it != LadderForScope.AUTO }
        ?.let { wanted -> options.firstOrNull { sameBand(it.band, wanted) } }

/**
 * Whether a lone verified download may start on the Download tap
 * itself (no sheet). Only when the viewer made no explicit pick, or
 * the lone option IS the pick: a 720p pick with only a verified 4K
 * copy must open the labelled sheet for a knowing tap, never start
 * the 24.9 GB file silently (14 Dec 2026 device proof).
 */
fun downloadMayAutoStart(selectedBand: String?, loneOption: QualityOption): Boolean =
    selectedBand.isNullOrBlank() || selectedBand == LadderForScope.AUTO ||
        sameBand(loneOption.band, selectedBand)

enum class QualitySheetMode {
    PLAY,
    DOWNLOAD,

    /**
     * Audit Detail #1 (Nov 2026): pick-only — the Video row opens the
     * sheet to CHOOSE a quality, not to start anything. Rows tap to
     * select the band (Auto included) and close; nothing plays, nothing
     * saves. The rows are the PLAY rows (Auto leads, same locked/dead
     * rules); the Recommended marker is the current selection.
     */
    BROWSE,
}

enum class SeriesDownloadKind { NEXT_EPISODE, WHOLE_SEASON }

/** One of the two top rows of a series Download sheet. */
data class SeriesDownloadRow(
    val kind: SeriesDownloadKind,
    val label: String,
    val detail: String,
    /** Complete total only; null = not every copy named a size (detail says so honestly). */
    val totalSizeBytes: Long? = null,
    /** True when [detail] already names the size, so no checking marker is added. */
    val sizeNamedInDetail: Boolean = false,
)

/** One episode of a batch download: the band is chosen once, for all of them. */
data class BatchEpisodeTarget(
    val season: Int,
    val episode: Int,
)

/** One row of the season screen's "Download an episode" sheet. */
data class EpisodeDownloadRow(
    val season: Int,
    val episode: Int,
    /** The size the server named for this episode's best copy — null when it named none. */
    val sizeBytes: Long?,
    /** True when this episode's best copy is already on this device. */
    val downloaded: Boolean,
)

/**
 * Everything the Quality Sheet needs, as one state. [ladder] is the
 * scope the sheet is about — the whole work for a movie, one episode
 * for a series. [nextEpisodeRow] / [wholeSeasonRow] are the series
 * Download top rows; [batchEpisodes] is set only for a batch download,
 * where the band is picked once for every episode in the list.
 */
data class QualitySheetState(
    val mode: QualitySheetMode,
    val ladder: LadderForScope,
    /** The row the sheet opens pre-selected: AUTO in PLAY, the recommended band in DOWNLOAD. */
    val recommendedBand: String?,
    /**
     * The viewer's own quality pick (AUTO or a concrete band) the
     * sheet must open on; null = no pick carried (batch/season
     * sheets, which open on [recommendedBand] as before).
     */
    val selectedBand: String? = null,
    /** Series context: the episode this sheet is about. Null for a movie / whole work. */
    val season: Int? = null,
    val episode: Int? = null,
    val nextEpisodeRow: SeriesDownloadRow? = null,
    /** False: row opens single-episode check, ladder is fallback ep's. */
    val nextEpisodeVerified: Boolean = true,
    val wholeSeasonRow: SeriesDownloadRow? = null,
    val wholeSeasonNumber: Int? = null,
    val batchEpisodes: List<BatchEpisodeTarget>? = null,
    /** Batch download (Phase 1): the bands every ticked episode has a copy in, best first. */
    val batchBands: List<String>? = null,
    /** 3834: no band is common to every episode — rows are a cap ("up
     *  to"), each episode takes its best copy at/below the pick. */
    val batchBandIsCap: Boolean = false,
    /** 3849: per-band season total, null entry = some episode size unknown. */
    val batchBandSizes: Map<String, Long?> = emptyMap(),
    /** Team B: season episode count a batch sheet tap must carry into start. */
    val batchSeasonTotal: Int? = null,
    /** MovieBox chips (24 Dec): bands the season sheet offers as quality chips. */
    val seasonQualityBands: List<String> = emptyList(),
    /** Chip the sheet opens on (remembered/panel/Data-Saver truth); null = no chips. */
    val seasonRecommendedBand: String? = null,
    /** Episode -> band -> proven copy size (null = size unknown, never invented). */
    val seasonEpisodeBandSizes: Map<Int, Map<String, Long?>> = emptyMap(),
    /**
     * The quality rows, computed when the sheet opens from the ladder,
     * the mode and the viewer's entitlement — empty for series and
     * batch sheets, which render their own rows instead.
     */
    val rows: List<QualitySheetRow> = emptyList(),
    /** The title the sheet is about, for its subtitle. */
    val title: String? = null,
)

/** One row of the Quality Sheet, already decided — the screen only paints it. */
data class QualitySheetRow(
    val band: String,
    val title: String,
    /** DOWNLOAD only: the measured size, or null when the server never named one. */
    val sizeLine: String?,
    /** PLAY only: the app's own guide cost per hour, or null when the table has none. */
    val dataPerHour: String?,
    val bestFor: String?,
    /** "· 2 more versions if this one fails" — the safety net, never a count to pick from. */
    val copiesNote: String?,
    val isAuto: Boolean,
    val isRecommended: Boolean,
    val isLocked: Boolean,
    /** No winner at all: greyed, "No working link", not tappable. */
    val isDead: Boolean,
    val isHls: Boolean,
    val isProviderPage: Boolean,
    /** DOWNLOAD only, HLS bands: "Save for offline" instead of a size. */
    val downloadNote: String?,
    val option: QualityOption?,
    /** 3856: host of THIS row's copy; null = unknown (shown as such). */
    val hostName: String? = null,
) {
    /** One honest detail line: host · size, unknowns named, never faked.
     *  Same copy in Detail, Download and Play — same line everywhere. */
    // 3889 simple UX: size only — hosts are background work, never
    // shown. Any future server recipe host joins invisibly.
    val detailLine: String
        get() {
            // DOWNLOAD: the vidraft identity line IS the detail —
            // true quality · language · size, each named once.
            // Stacking size + Audio + identity repeated the size,
            // repeated the title's quality, and contradicted
            // itself ("Audio: Original" beside "Language not
            // named yet"). The Auto row's title already names its
            // band, so its line drops the quality segment. A
            // preflight reason stands alone as the whole line.
            downloadNote?.let { note ->
                if (!isAuto) return note
                return note.replaceFirst(
                    Regex("^(\\d+p|Auto) \\u00b7 "), "",
                )
            }
            return listOfNotNull(
                // Honest size only when known; unknown is omitted,
                // never a "Size unknown" row on every rung (Limrun).
                // sizeLine already carries its truth ("≈ 665 MB"
                // estimate, "Copy size 3.0 GB", plain exact): only a
                // bare point size gains the ≈ here, never a second
                // one ("≈ ≈ 665 MB" / "≈ Copy size …").
                sizeLine?.let {
                    if (it.startsWith("\u2248") || it.startsWith("Copy size") ||
                        it.startsWith("Full size")
                    ) it else "\u2248 $it"
                },
                // Detail lane: this row IS a language copy choice —
                // name THIS copy's audio (never another copy's), so
                // Hindi/Urdu/English copies are choosable before Play.
                option?.let { copyAudioSubtitleLine(it) },
            ).joinToString(" \u00b7 ")
        }
}

/**
 * The rows of one Quality Sheet, best first. Auto leads in PLAY,
 * BROWSE and DOWNLOAD (3892: Auto · Recommended downloads the
 * recommended category). A
 * locked row is shown greyed (never hidden); a dead row is shown greyed
 * and not tappable; a provider-page row opens the provider's page.
 * In BROWSE the Recommended marker is the current selection
 * ([selectedBand], AUTO when nothing is picked); in PLAY it is Auto,
 * in DOWNLOAD the recommended band.
 */
fun sheetRowsFor(
    ladder: LadderForScope,
    mode: QualitySheetMode,
    premiumAccess: Boolean,
    freeQualityCap: String,
    selectedBand: String? = null,
    selectedAudio: String? = null,
    // Resolver's Auto start band (see videoQualityTextFor): the
    // Auto row names the band Play locks, not the server pointer.
    autoStartBand: String? = null,
): List<QualitySheetRow> {
    // The star marks the CURRENT pick: BROWSE the selected band,
    // DOWNLOAD the viewer's pick when saveable (downloadRecommendedBand,
    // the same answer the sheet state carries), PLAY Auto.
    val recommended = if (mode == QualitySheetMode.DOWNLOAD) {
        downloadRecommendedBand(ladder, selectedBand, premiumAccess, freeQualityCap)
    } else {
        recommendedBandFor(ladder, mode, premiumAccess, freeQualityCap, selectedBand)
    }
    val rows = mutableListOf<QualitySheetRow>()
    // Selected audio wins over Auto band: Hindi only at 1080 must not
    // paint/play Auto 720 Original. Auto row uses best playable copy
    // carrying selected audio when server auto copy does not.
    val wantedAutoAudio = WireText.normalizeLanguage(selectedAudio)
    fun carriesAutoWanted(option: QualityOption): Boolean {
        if (wantedAutoAudio == null) return false
        val carried = knownTrackLanguages(
            option.audioTracks.map { it.language ?: it.label ?: it.name }
                .ifEmpty { option.audioLanguages },
        ).map { it.lowercase() }.toSet()
        return wantedAutoAudio in carried ||
            WireText.audioFallbackLanguage(wantedAutoAudio) in carried
    }
    val effectiveAutoOption = ladder.autoOption?.let { auto ->
        if (carriesAutoWanted(auto) || wantedAutoAudio == null) auto
        else ladder.options
            .filter { it.hasPlayableCopy && carriesAutoWanted(it) }
            .sortedBy { kotlin.math.abs(bandHeight(it.band) - 720) }
            .firstOrNull() ?: auto
    }
    // Honest Auto: when no rung is free for this viewer (only
    // copy is premium-locked, e.g. lone 1080p over the free cap),
    // Auto is locked too. It must not wear RECOMMENDED or read
    // as playable; its tap answers with the premium sheet.
    val autoHasFreeRung = ladder.options.any { option ->
        option.hasPlayableCopy &&
            VipQualityGate.allowsBand(option.band, premiumAccess, freeQualityCap) &&
            (premiumAccess || !VipQualityGate.isPremiumLabel(option.title, freeQualityCap))
    }
    val autoLocked = effectiveAutoOption != null && !autoHasFreeRung
    if ((mode == QualitySheetMode.PLAY || mode == QualitySheetMode.BROWSE) && effectiveAutoOption != null) {
        rows += QualitySheetRow(
            band = LadderForScope.AUTO,
            // 3872: Auto names the proven band it starts at — a bare
            // "Auto" beside a lone 720p row read as a second mystery copy.
            // Team B: Auto paint caps at 720 — "Auto · up to 2160p"
            // promised a band Auto never starts at (APK4430).
            title = when {
                autoLocked -> effectiveAutoOption.band
                    .takeIf { bandHeight(it) > 0 }
                    ?.let { "Auto \u00b7 ${shortBandLabel(it)} \u00b7 Premium only" }
                    ?: "Auto \u00b7 Premium only"
                // Resolver truth first: this is the band the Auto
                // tap starts and locks (slow link / Data Saver /
                // settings default already inside it).
                autoStartBand != null && bandHeight(autoStartBand) > 0 ->
                    "Auto · ${shortBandLabel(autoStartBand)}"
                else -> effectiveAutoOption.band
                    .takeIf { bandHeight(it) > 0 }
                    ?.let {
                        if (effectiveAutoOption !== ladder.autoOption) {
                            // Selected-audio copy above Auto ceiling: name
                            // its real band, never capped paint.
                            "Auto · ${shortBandLabel(it)}"
                        } else {
                            "Auto · up to ${shortBandLabel(AutoLabelTruth.capBandLabel(it) ?: it)}"
                        }
                    } ?: "Auto"
            },
            sizeLine = effectiveAutoOption.sizeLine,
            dataPerHour = null,
            bestFor = null,
            copiesNote = null,
            isAuto = true,
            isRecommended = !autoLocked && recommended == LadderForScope.AUTO,
            isLocked = autoLocked,
            isDead = false,
            isHls = false,
            isProviderPage = false,
            downloadNote = null,
            // APK4643: Auto plays the auto copy — its row carries
            // that copy's audio/subtitle line, same claim as the
            // band row and Detail, never a silent different copy.
            option = effectiveAutoOption,
            hostName = null,
        )
    }
    // 3889 simple UX (owner): ONE row per quality CATEGORY
    // (Auto/480/720/1080...), size only. Hosts are invisible
    // background work: the option keeps its full generic recipe
    // plan, so ANY server host (today's or a future one) joins
    // the same category race/fallback/download with no UI change
    // and no hardcoded host names anywhere in this layer.
    val ordered = ladder.options.sortedByBandHeight { it.band }
    fun audioLanguagesOf(option: QualityOption): Set<String> = knownTrackLanguages(
        option.audioTracks.map { it.language ?: it.label ?: it.name }
            .ifEmpty { option.audioLanguages },
    ).map { it.lowercase() }.toSet()
    fun audioSignature(option: QualityOption): String =
        audioLanguagesOf(option).sorted().joinToString(",")
    // Duplicate-quality fix (26 Dec): language is picked in the
    // Detail dropdown, so PLAY/BROWSE show ONE row per category.
    // DOWNLOAD keeps category+audio rows: exact language file tappable.
    val byCategory = LinkedHashMap<String, MutableList<QualityOption>>()
    for (option in ordered) {
        val category = QualityCategory.labelOf(option.band)
            ?: option.band.trim().lowercase()
        val key = if (mode == QualitySheetMode.DOWNLOAD) {
            "$category|${audioSignature(option)}"
        } else category
        byCategory.getOrPut(key) { mutableListOf() } += option
    }
    val wantedAudio = WireText.normalizeLanguage(selectedAudio)
    fun carriesWanted(option: QualityOption): Boolean {
        if (wantedAudio == null) return false
        val carried = audioLanguagesOf(option)
        return wantedAudio in carried ||
            WireText.audioFallbackLanguage(wantedAudio) in carried
    }
    // Exactly one Recommended row per sheet: with language twins both
    // rows share the recommended band, so only the first claims it.
    var recommendedClaimed = false
    for ((_, group) in byCategory) {
        // Best copy in category: playable, alive, sized, recipe plan.
        val option = group.sortedWith(
            compareByDescending<QualityOption> {
                mode != QualitySheetMode.DOWNLOAD && it.hasPlayableCopy &&
                    carriesWanted(it)
            }
                .thenByDescending { it.hasPlayableCopy }
                .thenByDescending { mode != QualitySheetMode.DOWNLOAD && carriesWanted(it) }
                .thenByDescending { it.playsHere }
                .thenByDescending { it.hasDownloadCopy }
                .thenByDescending {
                    mode != QualitySheetMode.DOWNLOAD ||
                        !downloadPreflight(it).conditional
                }
                .thenByDescending { it.recipePlan != null }
                .thenByDescending { bandHeight(it.band) },
        ).first().let { rep ->
            // Merge same-audio twins only: another language plan could
            // silently play wrong audio.
            val mergeable = group.filter {
                audioSignature(it) == audioSignature(rep) &&
                    rep.backupCompatibleWith(it)
            }
            var plan = rep.recipePlan
            for (other in mergeable) {
                if (other === rep) continue
                plan = plan?.mergedWith(other.recipePlan) ?: other.recipePlan
            }
            rep.copy(
                recipePlan = plan,
                backupHandles = (rep.backupHandles + mergeable.flatMap { it.backupHandles }).distinct(),
            )
        }
        val locked = !VipQualityGate.allowsBand(option.band, premiumAccess, freeQualityCap) ||
            (!premiumAccess && VipQualityGate.isPremiumLabel(option.title, freeQualityCap))
        val hls = isHlsOption(option)
        rows += QualitySheetRow(
            band = option.band,
            title = shortBandLabel(option.band),
            sizeLine = option.sizeLine,
            dataPerHour = null,
            bestFor = null,
            copiesNote = null,
            isAuto = false,
            isRecommended = (mode == QualitySheetMode.DOWNLOAD || mode == QualitySheetMode.BROWSE) &&
                sameBand(option.band, recommended) && !recommendedClaimed.also {
                    if (sameBand(option.band, recommended)) recommendedClaimed = true
                },
            isLocked = locked,
            isDead = if (mode == QualitySheetMode.DOWNLOAD) {
                // Preflight before Start: unsaveable shape is a dead
                // row with its reason, never a started-then-stopped tap.
                !downloadPreflight(option).canSave
            } else {
                !option.hasPlayableCopy && !option.hasDownloadCopy
            },
            isHls = hls,
            isProviderPage = option.isProviderPage,
            downloadNote = if (mode == QualitySheetMode.DOWNLOAD) {
                // True quality/language/size before Start; the
                // preflight reason replaces it when unsaveable.
                downloadPreflight(option).reason ?: downloadIdentityLine(option) +
                    (if (downloadPreflight(option).conditional) {
                        " · Unverified copy"
                    } else "") +
                    if (hls) " · Saves in app for offline" else ""
            } else {
                null
            },
            option = option,
            hostName = null,
        )
    }
    // 3892 simple UX: DOWNLOAD also leads with Auto · Recommended
    // (same 3-4 choices everywhere). It downloads the recommended
    // category copy; hosts stay background. Category rows remain
    // for a manual pick, star moves to Auto only.
    if (mode == QualitySheetMode.DOWNLOAD) {
        val rec = rows.firstOrNull {
            it.isRecommended && !it.isDead && !it.isLocked &&
                it.option?.let { o -> !downloadPreflight(o).conditional } == true
        } ?: rows.firstOrNull {
            !it.isDead && !it.isLocked &&
                it.option?.let { o -> !downloadPreflight(o).conditional } == true
        } ?: rows.firstOrNull { it.isRecommended && !it.isDead && !it.isLocked }
            ?: rows.firstOrNull { !it.isDead && !it.isLocked }
        if (rec != null) {
            val demoted = rows.map { if (it.isRecommended) it.copy(isRecommended = false) else it }
            rows.clear(); rows += demoted
            rows.add(0, rec.copy(
                band = LadderForScope.AUTO,
                // Team B (APK4480): Auto names the band it will
                // really save — a bare "Auto · Recommended" hid a
                // 1080p / 952 MB start behind a friendly word.
                title = "Auto · Recommended · ${shortBandLabel(rec.band)}" +
                    if (rec.option?.let { downloadPreflight(it).conditional } == true) {
                        " · Unverified"
                    } else {
                        ""
                    },
                isAuto = true,
                isRecommended = true,
            ))
        }
    }
    // Team B (APK4480): 480/720/1080 availability is always
    // honest on the download/browse sheet. A band with no proven
    // copy stays visible as a dead "No working link" row (the
    // player sheet already does this) instead of vanishing, so
    // "no 480p choice" is answered on the sheet itself; a proven
    // band is the selectable row above, never this dead twin.
    if (mode == QualitySheetMode.DOWNLOAD || mode == QualitySheetMode.BROWSE) {
        for (manual in listOf("1080p", "720p", "480p")) {
            if (rows.any { !it.isAuto && sameBand(it.band, manual) }) continue
            val dead = QualitySheetRow(
                band = manual,
                title = shortBandLabel(manual),
                sizeLine = null,
                dataPerHour = null,
                bestFor = null,
                copiesNote = null,
                isAuto = false,
                isRecommended = false,
                isLocked = false,
                isDead = true,
                isHls = false,
                isProviderPage = false,
                downloadNote = null,
                option = null,
                hostName = null,
            )
            val at = rows.indexOfFirst {
                !it.isAuto && bandHeight(it.band) < bandHeight(manual)
            }
            if (at < 0) rows += dead else rows.add(at, dead)
        }
    }
    return rows
}

/**
 * Team B (APK4480): the keepable quality categories a download
 * tap could save, best first. One category is no choice; more
 * than one must open the quality sheet before anything starts,
 * so a remembered/default band never silently starts a 1080p
 * file when 480p was on offer. Locked categories count: the
 * sheet shows them greyed, honest availability, instead of the
 * tap pretending the locked band does not exist.
 */
fun keepableDownloadCategories(ladder: LadderForScope): List<String> =
    ladder.options
        .filter { downloadPreflight(it).canSave }
        .map {
            QualityCategory.labelOf(it.band) ?: it.band.trim().lowercase()
        }
        .filter { it.isNotBlank() }
        .distinct()
        .sortedByDescending { bandHeight(it) }

/** True when a download tap must ask quality first (see above). */
fun downloadNeedsQualityChoice(ladder: LadderForScope): Boolean =
    keepableDownloadCategories(ladder).size > 1

/**
 * 31 Dec 2026 (Dhurandhar): a Download tap ALWAYS opens the
 * existing quality sheet when anything can save — even one
 * keepable band. The one-band shortcut started a 720p / 2.0 GB
 * file with no choice asked; the sheet is the confirmation
 * (Auto + band chips, language, Start Download naming band and
 * size, remembered quality pre-selected). Nothing saveable
 * keeps the honest no-copy message, never an empty sheet.
 */
fun downloadSheetShouldOpen(ladder: LadderForScope): Boolean =
    keepableDownloadCategories(ladder).isNotEmpty()

/**
 * APK4503: guide bands join the episode ladder. Option groups cap at
 * E1-E4, so E5 download/play showed no 480/720/1080 choice and the
 * sheet never opened. Guide unit is the handle; size stays unknown.
 */
fun mergeGuideBands(
    ladder: LadderForScope,
    guideUnitId: Int?,
    guideBands: List<String>,
    guideAudioLanguages: List<String> = emptyList(),
    guideSubtitleLanguages: List<String> = emptyList(),
    guideAudioTruth: String? = null,
    guideSubtitleTruth: String? = null,
): LadderForScope {
    val unitId = guideUnitId?.takeIf { it > 0 } ?: return ladder
    val existing = ladder.options.map {
        QualityCategory.labelOf(it.band) ?: it.band.trim().lowercase()
    }.toSet()
    // Unknown-quality episode copy: guide names a proven unit but
    // no band (quality_options [null] filtered). The unit itself is
    // the copy — offer it as Standard/unknown instead of reading
    // "Nothing playable on S1 E1 / Nothing to save" with an empty
    // ladder. Only when no rung exists, so a known-band ladder
    // never gains a duplicate unknown twin of the same copy.
    val bands = guideBands.map { it.trim() }.filter { it.isNotBlank() }
        .ifEmpty { if (ladder.options.isEmpty()) listOf("unknown") else emptyList() }
    val added = bands
        .distinctBy { QualityCategory.labelOf(it) ?: it.lowercase() }
        .filter { (QualityCategory.labelOf(it) ?: it.lowercase()) !in existing }
        .map { band ->
            val label = when {
                band.lowercase() in setOf("unknown", "unspecified") -> "unknown"
                band.endsWith("p", ignoreCase = true) -> band
                else -> "${band}p"
            }
            QualityOption(
                band = label,
                title = bandDisplayName(label),
                streamId = unitId.toString(),
                playUrl = "/api/v1/stream?id=$unitId",
                sizeBytes = null,
                backupHandles = emptyList(),
                playsHere = true,
                resumable = true,
                copies = 1,
                isProviderPage = false,
                // APK4634: guide bands are the primary copy Play
                // mints, so they carry its proven track truth —
                // Detail/quality sheet/player sheet read one copy.
                audioLanguages = guideAudioLanguages,
                subtitleLanguages = if (guideSubtitleTruth == "manifest_proven_none") {
                    emptyList()
                } else {
                    guideSubtitleLanguages
                },
                audioTruth = guideAudioTruth,
                subtitleTruth = guideSubtitleTruth,
            )
        }
    if (added.isEmpty()) return ladder
    val options = (ladder.options + added)
        .sortedByDescending { bandHeight(it.band) }
    return ladder.copy(
        options = options,
        autoBand = ladder.autoBand ?: options.firstOrNull()?.band,
    )
}

/**
 * Team B (APK4480): proven tiers inside one copy become
 * selectable bands. A 1080p HLS copy whose manifest proves
 * 720p/480p tiers used to surface as a lone 1080p rung until
 * the player had played it, so Download offered no 480p choice
 * for the exact copy Play would mint at 480p. Each added row
 * is the SAME copy (same handle/copy/recipe, size from the
 * tier's own proven size when named, else unknown) at that
 * tier's exact band. Seed/unproven tiers never expand — only
 * [provenTierHeights] truth. Existing category+audio rows win;
 * nothing is invented for a copy with no proven tiers.
 */
fun expandProvenTierBands(ladder: LadderForScope): LadderForScope {
    if (ladder.options.isEmpty()) return ladder
    fun audioKey(option: QualityOption): String = knownTrackLanguages(
        option.audioTracks.map { it.language ?: it.label ?: it.name }
            .ifEmpty { option.audioLanguages },
    ).map { it.lowercase() }.sorted().joinToString(",")
    val present = ladder.options.map {
        (QualityCategory.labelOf(it.band) ?: it.band.trim().lowercase()) +
            "|" + audioKey(it)
    }.toMutableSet()
    val added = mutableListOf<QualityOption>()
    for (option in ladder.options) {
        if (!option.hasDownloadCopy) continue
        val plan = option.recipePlan ?: continue
        // Tier height -> proven size for that tier, when named,
        // with its truth/range: an estimate tier painted as an
        // exact size disagreed with the bytes that landed.
        data class TierSize(val bytes: Long?, val truth: String?,
            val low: Long?, val high: Long?)
        val tierSizes = LinkedHashMap<Int, TierSize?>()
        for (recipe in plan.recipes) {
            val heights = recipe.provenTierHeights()
            for (height in heights) {
                val tier = recipe.qualityOptions.orEmpty().firstOrNull { q ->
                    q.seedOnly != true && q.qualityTruth != "seed_unproven" &&
                        ((q.exactHeight ?: q.height) == height ||
                            QualityCategory.heightOf(q.exactBand) == height ||
                            QualityCategory.heightOf(q.mintBand) == height ||
                            QualityCategory.heightOf(q.band) == height)
                }
                val size = (tier?.sizeBytes ?: tier?.sizeEstimateBytes)
                    ?.takeIf { it >= 1_000_000 }
                val pick = size?.let {
                    TierSize(
                        bytes = it,
                        truth = tier?.sizeTruth ?: when {
                            tier?.sizeBytes == null ||
                                tier.sizeIsEstimate == true -> "estimate"
                            else -> null
                        },
                        low = tier?.sizeEstimateLowBytes,
                        high = tier?.sizeEstimateHighBytes,
                    )
                }
                if (height !in tierSizes || tierSizes[height] == null) {
                    tierSizes[height] = pick
                }
            }
        }
        for ((height, size) in tierSizes) {
            val band = "${height}p"
            val key = (QualityCategory.labelOf(band) ?: band) +
                "|" + audioKey(option)
            if (!present.add(key)) continue
            added += option.copy(
                band = band,
                title = bandDisplayName(band),
                sizeBytes = size?.bytes,
                copySizeBytes = null,
                sizeTruth = size?.truth,
                sizeEstimateLowBytes = size?.low,
                sizeEstimateHighBytes = size?.high,
                backupHandles = emptyList(),
                copies = 1,
                recipePlan = option.recipePlan?.copy(band = band),
            )
        }
    }
    if (added.isEmpty()) return ladder
    val options = (ladder.options + added).sortedByBandHeight { it.band }
    return ladder.copy(
        options = options,
        downloadOnlyBands = (ladder.downloadOnlyBands +
            options.filter { !it.playsHere && !it.isProviderPage }
                .map { it.band }).distinct()
            .filter { band -> options.any { sameBand(it.band, band) } },
    )
}

/**
 * Team B (APK4480): batch/whole-season quality rows. Auto
 * first, naming the remembered/recommended band it saves;
 * then 1080/720/480 caps at least one offered band can fill
 * without exceeding the pick (size = proven season total at
 * the highest offered band at/below the pick, unknown stays
 * unknown); a manual band nothing can fill is a dead honest
 * row, never hidden and never a silent step-up. Row options
 * are synthetic batch carriers — the tap routes by band into
 * the batch start, never into a single-episode keep.
 */
fun batchDownloadSheetRows(
    bands: List<String>,
    sizes: Map<String, Long?>,
    recommendedBand: String?,
): List<QualitySheetRow> {
    if (bands.isEmpty()) return emptyList()
    val recommended = recommendedBand?.takeIf { rec ->
        bands.any { sameBand(it, rec) }
    } ?: bands.first()
    fun synthetic(band: String, size: Long?): QualityOption = QualityOption(
        band = band,
        title = bandDisplayName(band),
        streamId = "batch",
        playUrl = null,
        sizeBytes = size?.takeIf { it >= 1_000_000 },
        backupHandles = emptyList(),
        playsHere = false,
        resumable = true,
        copies = 1,
        isProviderPage = false,
    )
    fun sizeFor(band: String): Long? =
        sizes[band] ?: sizes.entries
            .firstOrNull { sameBand(it.key, band) }?.value
    fun row(
        band: String,
        title: String,
        size: Long?,
        auto: Boolean,
        recommendedRow: Boolean,
        dead: Boolean,
    ): QualitySheetRow {
        val option = if (dead) null else synthetic(
            if (auto) recommended else band, size,
        )
        return QualitySheetRow(
            band = band,
            title = title,
            sizeLine = option?.sizeLine,
            dataPerHour = null,
            bestFor = null,
            copiesNote = null,
            isAuto = auto,
            isRecommended = recommendedRow,
            isLocked = false,
            isDead = dead,
            isHls = false,
            isProviderPage = false,
            downloadNote = null,
            option = option,
            hostName = null,
        )
    }
    val rows = mutableListOf(
        row(
            band = LadderForScope.AUTO,
            title = "Auto · Recommended · ${shortBandLabel(recommended)}",
            size = sizeFor(recommended),
            auto = true,
            recommendedRow = true,
            dead = false,
        ),
    )
    val picks = buildList {
        if (bands.any { bandHeight(it) > 1080 }) add("2160p")
        addAll(listOf("1080p", "720p", "480p"))
    }
    for (pick in picks) {
        val fillable = bands.filter {
            bandHeight(it) in 1..bandHeight(pick)
        }
        if (fillable.isEmpty()) {
            rows += row(pick, shortBandLabel(pick), null,
                auto = false, recommendedRow = false, dead = true)
        } else {
            val sizeBand = fillable.maxByOrNull { bandHeight(it) }!!
            rows += row(pick, shortBandLabel(pick), sizeFor(sizeBand),
                auto = false, recommendedRow = false, dead = false)
        }
    }
    return rows
}

/**
 * The row the sheet opens pre-selected. PLAY: Auto (the ladder's own
 * pointer, or its best playable rung). DOWNLOAD: 720p when a free copy
 * exists at that band, else the best free band that does. BROWSE: the
 * current selection when it still names a rung in this scope, else
 * Auto. Null when the ladder has nothing at all.
 */
fun recommendedBandFor(
    ladder: LadderForScope,
    mode: QualitySheetMode,
    premiumAccess: Boolean,
    freeQualityCap: String,
    selectedBand: String? = null,
): String? {
    if (ladder.isEmpty) return null
    if (mode == QualitySheetMode.PLAY) return LadderForScope.AUTO
    if (mode == QualitySheetMode.BROWSE) {
        return selectedBand?.let { band ->
            ladder.options.firstOrNull { sameBand(it.band, band) }?.band
        } ?: LadderForScope.AUTO
    }
    val free = ladder.options.filter { option ->
        VipQualityGate.allowsBand(option.band, premiumAccess, freeQualityCap) &&
            !( !premiumAccess && VipQualityGate.isPremiumLabel(option.title, freeQualityCap) )
    }
    val pool = free.ifEmpty { ladder.options }
    return QualityDefaultResolver.resolveBand(selectedBand, pool.map { it.band })
        ?: pool.firstOrNull()?.band
}

/**
 * Audit Detail #1 (Nov 2026): the Video row's value for one scope's
 * ladder — the band the viewer picked, or what Auto reaches when
 * nothing is picked. Null when the scope has nothing playable to
 * choose from, so the row hides instead of offering a choice that
 * cannot play. A picked band that no longer plays here falls back to
 * Auto rather than stranding the row on a dead rung.
 *
 * Frame-audit P2 (29 Nov 2026): the row shows what actually plays. A
 * picked band is an explicit tap, and the player now honours it — so
 * the picked band IS what plays. Auto's pick, though, is capped to
 * 480p on mobile data while Data Saver is on ([dataSaverCapped] true),
 * so the row says "Auto · starts at 480p" instead of promising the
 * ceiling ("up to 1080p") while the first frame plays at 480p.
 */
fun videoQualityTextFor(
    ladder: LadderForScope,
    selectedBand: String?,
    dataSaverCapped: Boolean = false,
    // The band Auto will actually start/lock on, from the one
    // resolver staging uses (settings default, slow link, Data
    // Saver, free cap already applied by the caller). Naming the
    // server auto pointer "up to X" promised a start the resolver
    // never makes (slow/Data-Saver starts read 720, played 480).
    autoStartBand: String? = null,
): String? {
    val playable = ladder.options.filter { it.hasPlayableCopy }
    if (playable.isEmpty()) return null
    val picked = selectedBand?.takeIf { it != LadderForScope.AUTO }
        ?.let { band -> playable.firstOrNull { sameBand(it.band, band) } }
    // 27 Dec: never paint wire jargon ("unspecified") as quality.
    if (picked != null) return shortBandLabel(picked.band)
    if (autoStartBand != null) {
        return "Auto · ${shortBandLabel(autoStartBand)}"
    }
    val best = ladder.effectiveAutoBand ?: playable.first().band
    // Team B: Auto paint caps at 720, never "up to 1080p/2160p".
    val capped = AutoLabelTruth.capBandLabel(best) ?: best
    return if (dataSaverCapped) "Auto · starts at 480p"
    else "Auto · up to ${shortBandLabel(capped)}"
}

/**
 * Audit Detail #2 (Nov 2026): the Download button's label — the cost
 * before the tap, never after. The band is the viewer's pick when one
 * is set, else the sheet's recommended band; the size is the server's
 * own size line, omitted when it named none — never invented. A series
 * names its episode, so the tap's target is unambiguous.
 */
fun downloadLabelFor(
    band: String?,
    sizeLine: String?,
    season: Int?,
    episode: Int?,
    downloaded: Boolean,
): String {
    if (downloaded) return "✓ Downloaded"
    return buildString {
        append("Download")
        if (season != null && episode != null) append(" S$season E$episode")
        if (band != null) append(" · ${shortBandLabel(band)}")
        if (sizeLine != null) append(" · $sizeLine")
    }
}

/**
 * Verified-only downloads (Dec 2026): the Download button's exact labels
 * while a prepare is in flight / answered with nothing. Single source of
 * truth — the ViewModel publishes them and the screen keys its pill
 * rendering off them, so the two can never spell the state differently.
 */
const val DOWNLOAD_PREPARING_LABEL = "Preparing download..."
const val DOWNLOAD_NONE_LABEL = "No download available"

/**
 * Verified-only downloads (Dec 2026): where the Download button's verdict
 * stands. The button is the prepare's answer, never the ladder's guess:
 * Loading disables it, Ready enables it, None disables it with a calm
 * "No download available" — no toast, no popup, no post-tap error.
 * NotStarted means no prepare ran at all (no print to verify, or Kids
 * Mode, where downloads are locked) and the legacy button rules apply.
 */
sealed interface DownloadPrepareState {
    data object NotStarted : DownloadPrepareState
    data object Loading : DownloadPrepareState
    data class Ready(
        val qualities: List<VerifiedDownloadQuality>,
        /**
         * Season-scope prepare (Dec 2026): the episode these qualities
         * verify, for a series (season, episode). The next episode when
         * it verified directly; a later episode when the season
         * fallback found the verified copy there. Null for a movie,
         * and for a verdict that predates the season scope.
         */
        val verifiedEpisode: Pair<Int, Int>? = null,
        /**
         * Season-scope prepare (Dec 2026): true when the current season
         * has at least one verified episode — the next episode, or a
         * fallback one. A series Ready always carries this; a movie
         * never does.
         */
        val seasonVerified: Boolean = false,
        /** Release whose prepare answer produced these qualities. */
        val releaseId: Int = 0,
        /** Exact picked band this verdict verified (null = Auto). */
        val requestedBand: String? = null,
        /** Episode the viewer asked to download (fallback may verify another). */
        val targetEpisode: Pair<Int, Int>? = null,
    ) : DownloadPrepareState
    data object None : DownloadPrepareState
}

/**
 * Lane B: the band this verified copy will really save. The quality
 * word is a server pointer (it can name the print's top rung, 1080p,
 * while the copy's proven tiers top out at 480p); the copy's own
 * `band` and its recipes' proven ceiling cap it, so the Ready label,
 * sheet row and enqueue all name the saved band, never the pointer.
 * A missing quality word falls back to the copy's band/ceiling
 * instead of dropping a verified copy. Null = no band truth at all.
 */
fun verifiedActualBand(quality: VerifiedDownloadQuality): String? {
    val ceiling = provenRecipeCeilingBand(quality.recipes)
    val words = listOfNotNull(
        quality.quality?.trim()?.takeIf { it.isNotEmpty() },
        quality.band?.trim()?.takeIf { it.isNotEmpty() },
        ceiling,
    )
    // Exact mint tier truth (29 Dec 2026): prepare quality/band
    // are CATEGORY labels (540p file labelled 480p, 692p labelled
    // 720p) and mint_band/exact_band/exact_height ride only when
    // they differ from the label. Ignoring them minted the label
    // tier exact (480p) on a host whose tier is 540p -> Failed 0%
    // after prepare 200. Same-category exact tier is the band;
    // a different-category mint word never steps the pick up.
    val labelWords = listOfNotNull(
        quality.quality?.trim()?.takeIf { it.isNotEmpty() },
        quality.band?.trim()?.takeIf { it.isNotEmpty() },
    )
    val labelCategory = labelWords
        .mapNotNull { com.raddstream.app.data.QualityCategory.labelOf(it) }
        .minByOrNull { com.raddstream.app.data.QualityCategory.heightOf(it) ?: Int.MAX_VALUE }
    val exactTier = listOfNotNull(
        quality.mintBand?.trim()?.takeIf { it.isNotEmpty() },
        quality.exactBand?.trim()?.takeIf { it.isNotEmpty() },
        quality.exactHeight?.takeIf { it > 0 }?.let { "${it}p" },
    ).firstOrNull { word ->
        val cat = com.raddstream.app.data.QualityCategory.labelOf(word)
        cat != null && (labelCategory == null || cat == labelCategory)
    }
    if (exactTier != null) {
        val ceilingCat = ceiling?.let {
            com.raddstream.app.data.QualityCategory.labelOf(it)
        }
        val exactCat = com.raddstream.app.data.QualityCategory.labelOf(exactTier)
        val ceilingHeight = ceilingCat?.let {
            com.raddstream.app.data.QualityCategory.heightOf(it)
        }
        val exactHeight = exactCat?.let {
            com.raddstream.app.data.QualityCategory.heightOf(it)
        }
        // Proven ceiling below the exact tier caps it (pointer lie).
        if (ceiling != null && ceilingHeight != null &&
            exactHeight != null && ceilingHeight < exactHeight
        ) return ceiling
        return exactTier
    }
    if (words.isEmpty()) return null
    // The lowest proven word wins; a word with no readable height
    // (unknown/unspecified) never caps a readable one.
    val readable = words.mapNotNull { word ->
        com.raddstream.app.data.QualityCategory.heightOf(word)?.let { it to word }
    }
    return readable.minByOrNull { it.first }?.second ?: words.first()
}

/** Category-band filter for prepare answers: a picked band never offers another category. */
fun filterPreparedQualitiesForBand(
    qualities: List<VerifiedDownloadQuality>,
    pickedBand: String?,
): List<VerifiedDownloadQuality> {
    // A can_download=false copy is play-only: it must not make the
    // Download button Ready, and fallback probes must keep looking
    // for a copy that can actually land offline.
    val downloadable = qualities.filter { verifiedQualityCanSave(it) }
    val wanted = preparedCategoryOf(pickedBand) ?: return downloadable
    // 3956: quality labels are CATEGORIES (540 and SD read 480p;
    // 360p is its own category, QualityCategoryTest). Exact-height
    // equality dropped every verified 540p/SD copy for a 480p pick,
    // so 480 was selectable yet Download said no copy. A bare height
    // ("1080", no p) names its category too — the pre-3956 exact
    // filter accepted it, and dropping it returned every quality.
    val exact = downloadable.filter { preparedCategoryOf(verifiedActualBand(it)) == wanted }
    if (exact.isNotEmpty()) return exact
    // Flow-never-stop download: picked 1080 verified missing,
    // highest lower verified quality is Ready instead of dead
    // Download button. Never step up (size surprise).
    val wantedHeight = com.raddstream.app.data.QualityCategory.heightOf(wanted) ?: return exact
    val lower = downloadable.mapNotNull { q ->
        val cat = preparedCategoryOf(verifiedActualBand(q)) ?: return@mapNotNull null
        val h = com.raddstream.app.data.QualityCategory.heightOf(cat) ?: return@mapNotNull null
        if (h < wantedHeight) h to q else null
    }
    val bestHeight = lower.maxOfOrNull { it.first } ?: return exact
    return lower.filter { it.first == bestHeight }.map { it.second }
}

/** Category of a band word, accepting a bare height ("1080") as "1080p". */
private fun preparedCategoryOf(band: String?): String? {
    val key = band?.trim()?.lowercase().orEmpty()
    val normalised = if (key.matches(Regex("\\d{3,4}"))) key + "p" else key
    return QualityCategory.labelOf(normalised)
}


/**
 * Verified-only downloads (Dec 2026): the Download button's label,
 * enabled state and hint from the prepare verdict. A title already on
 * this device and Kids Mode keep their existing behaviour untouched —
 * the prepare never fires for either — and NotStarted falls back to the
 * legacy ladder rules, so a title with nothing to verify behaves
 * exactly as it did before prepare existed.
 */
fun downloadButtonState(
    downloadedUri: String?,
    kidsMode: Boolean,
    prepare: DownloadPrepareState,
    legacyLabel: String,
    legacyEnabled: Boolean,
    legacyHint: String?,
    isSeriesLike: Boolean,
    /** The next unwatched episode, for the season-scope hint below. Null for a movie. */
    nextEpisode: Pair<Int, Int>? = null,
    /**
     * Team D3: the Ready label computed from the VERIFIED prepare
     * qualities (see [readyDownloadLabel]) — the same band the tap
     * saves. Null keeps the legacy label (callers/tests predating
     * the verified label); a season-fallback verdict passes the
     * bare "Download" so the button never names a band verified
     * only on a later episode.
     */
    readyLabel: String? = null,
): Triple<String, Boolean, String?> {
    if (downloadedUri != null) return Triple(legacyLabel, legacyEnabled, legacyHint)
    if (kidsMode) return Triple(legacyLabel, false, "Downloads are off in Kids Mode.")
    return when (prepare) {
        // Lane B (24 Dec): a series scope exists but its prepare has
        // not answered yet (first open / Season 2 switch) — that is
        // Preparing, never the legacy "Nothing to save" hint. Only a
        // None verdict for this exact scope may say nothing. A series
        // with no next episode has no scope to prepare: legacy stands.
        // Lane6: prepare auto-runs silently on Detail open (warm);
        // "Preparing" before any tap read as a download already
        // started. Button stays plain "Download" (disabled) until
        // Ready; Preparing paints only after a tap, in the
        // progress row / morph. Never the legacy nothing hint
        // while a scope is still preparing.
        // Grey fix (27 Dec 2026): preparing/not-started is never a
        // dead grey button. Tap reprepares/explains (downloadTapAction);
        // legacyEnabled false (no hasDownloadCopy rung) must not
        // silence the only retry/explain door. Kids/downloaded above.
        DownloadPrepareState.NotStarted ->
            if (isSeriesLike && nextEpisode != null) {
                Triple("Download", true, null)
            } else {
                Triple(legacyLabel, true, legacyHint)
            }
        DownloadPrepareState.Loading -> Triple("Download", true, null)
        is DownloadPrepareState.Ready -> Triple(
            // Team D3: the verified band wins over the legacy ladder
            // guess — the legacy label could name 1080p while the
            // verified tap saves 480p. Bare Download hid the band.
            readyLabel ?: legacyLabel.takeIf { it.startsWith("Download") } ?: "Download",
            true,
            run {
                val saveable = prepare.qualities
                    .map { verifiedQualityDownloadVerdict(it) }
                    .filter { it.canSave }
                val unverified = saveable.isNotEmpty() &&
                    saveable.all { it.conditional }
                if (isSeriesLike) {
                // Season-scope prepare: the hint names what the tap can
                // actually save. When the next episode itself verified,
                // both rows are on offer; when only a later episode
                // verified, the sheet offers the whole season alone.
                // A verdict with no episode (predating the season
                // scope) keeps the old hint.
                if (prepare.verifiedEpisode != null && prepare.verifiedEpisode != nextEpisode) {
                    "Save the whole season."
                } else {
                    "Save the next episode or the whole season."
                } + if (unverified) " Unverified copy — download may fail." else ""
                } else if (unverified) {
                    "Unverified copy — download may fail."
                } else null
            },
        )
        // None stays tappable: a cold-title timeout is not proof
        // no copy exists, and a disabled pill gave no retry path
        // (3647 device: Preparing -> No download, silent).
        DownloadPrepareState.None -> Triple(
            DOWNLOAD_NONE_LABEL,
            true,
            "No download yet — tap to check again.",
        )
    }
}

/**
 * Team D3: the Ready-state Download label from the VERIFIED prepare
 * qualities, through the exact [directDownloadOption] the tap uses
 * (manual pick carry, panel default fitted exact-or-next-lower,
 * Data-Saver cap) — so the button names the band that will save,
 * never the unverified ladder's guess. No saveable verified copy
 * keeps the bare label rather than over-promising a band.
 */
fun readyDownloadLabel(
    qualities: List<VerifiedDownloadQuality>,
    selectedBand: String?,
    premiumAccess: Boolean,
    freeQualityCap: String,
    dataSaver: Boolean = false,
    onWifi: Boolean = true,
    panelDefaultBand: String? = null,
): String {
    val option = directDownloadOption(
        verifiedDownloadLadder(qualities), selectedBand,
        premiumAccess, freeQualityCap, dataSaver, onWifi, panelDefaultBand,
    ) ?: return "Download"
    // sizeLine is the one size truth: an estimate reads ≈, a
    // whole-copy size reads "Copy size …" — the bare bytes priced
    // a 480p pick with the whole copy as if it were the 480p file.
    val size = option.sizeLine?.let { " · $it" }.orEmpty()
    return "Download · ${shortBandLabel(option.band)}$size"
}

/**
 * Detail-load follow-up (7 Dec 2026): what a Download tap does when the
 * prepare verdict is not Ready. Pure, so the branches pin in tests and
 * the ViewModel only applies them.
 *
 * The case it exists for: a detail reload that fails resets the verdict
 * to NotStarted (a stale Ready must never enable the button for a title
 * its own prepare never answered) while the page keeps the last good
 * post and layout — so the button stays enabled under the legacy rules
 * and the tap used to die in openDownloadSheet with no feedback at all
 * (three dead taps on the build-2826 device proof, on a page showing
 * "Showing saved details"). A tap never silently dies now: a failed
 * load retries the load, a missing verdict re-fires the prepare, and a
 * no-copy verdict says so. Ready always opens the sheet, even when a
 * stale error is set — the verdict is valid for the kept layout.
 */
enum class DownloadTapAction {
    /** The prepare verdict is Ready — open the sheet. */
    OPEN_SHEET,
    /** The page's load failed — retry the load first. */
    RETRY_LOAD,
    /** The prepare answered with no verified copy — say so. */
    SHOW_NO_COPY,
    /** No verdict yet — re-fire the prepare and say so. */
    REPREPARE,
}

/** Plain-words messages for the non-sheet [DownloadTapAction]s. */
const val DOWNLOAD_TAP_RETRY_LOAD_MESSAGE = "Couldn't load this title — trying again."
const val DOWNLOAD_TAP_NO_COPY_MESSAGE = "No download yet."
const val DOWNLOAD_TAP_REPREPARE_MESSAGE = "Still checking this download — try again in a moment."

fun downloadTapAction(prepare: DownloadPrepareState, hasLoadError: Boolean): DownloadTapAction =
    when {
        prepare is DownloadPrepareState.Ready -> DownloadTapAction.OPEN_SHEET
        hasLoadError -> DownloadTapAction.RETRY_LOAD
        prepare is DownloadPrepareState.None -> DownloadTapAction.SHOW_NO_COPY
        else -> DownloadTapAction.REPREPARE
    }

/**
 * Verified-only downloads (Dec 2026): the prepare answer as picker rows,
 * in the server's best-first order. An entry with no copy at all is
 * dropped; unknown quality reads Standard and a recipe-only copy
 * downloads from its plan under a local recipe identity, so a proven
 * copy never reads "No download yet" for a missing label/handle.
 * The filename rides along verbatim for the
 * download; the size is the server's own, omitted when it named none.
 *
 * Lane 3 (7 Dec 2026): the rung's runner-ups ride along per band
 * ([backupsByBand], from the v2 ladder for this scope) so the tap-time
 * keep can prefer a resumable copy over the prepare-verified primary.
 * Before this the options carried no backups at all, and the resumable
 * preference never had a candidate to pick — the 2820 device proof
 * restarted every resume from near zero for exactly this reason.
 * A band with no ladder entry keeps no backups, as before.
 */
/**
 * Plan band for a prepare quality: a claimed/seed label with no
 * exact tier truth must not exact-lock the mint (seed 720p label,
 * real tier 540p, host refuses, Failed 0% after prepare 200).
 * Null plan band lets mint seed-retry; row/sheet label stays.
 */
fun preparePlanBand(quality: VerifiedDownloadQuality, band: String): String? {
    val truth = quality.qualityTruth?.trim()?.lowercase()
    val claimed = truth in setOf("claimed_band_unproven", "seed_unproven", "unknown")
    val hasExact = quality.exactHeight != null ||
        !quality.mintBand.isNullOrBlank() || !quality.exactBand.isNullOrBlank()
    return if (claimed && !hasExact) null else band
}

fun verifiedDownloadOptions(
    qualities: List<VerifiedDownloadQuality>,
    backupsByBand: Map<String, List<String>> = emptyMap(),
    // One-tap same copy: prepare may name no size (title 1 live);
    // the selector ladder same-band size Detail/Play show rides in
    // so the enqueue row names honest size/ETA, never invented.
    sizeByBand: Map<String, Long?> = emptyMap(),
    // HLS honesty (14 Dec 2026): the prepare answer carries no
    // mime/kind, so a verified playlist row used to paint as a file
    // with a size. The ladder rung of the same band knows the shape;
    // its category rides in here so the row can say so before the tap.
    categoryByBand: Map<String, StreamCategory?> = emptyMap(),
): List<QualityOption> {
    // One row per band: a prepare answer naming the same band twice
    // used to paint two identical quality rows, and a tap on the second
    // started a duplicate download. The first (best) copy wins; the
    // later same-band handles ride along as runner-ups, where they can
    // still fail over. The copies count is the real one — primary plus
    // runner-ups — so the sheet's "N more versions" note is true, and a
    // size under the plausibility floor (a manifest/landing-page byte
    // count, not a video file) is no size at all, never "513 B".
    val byBand = LinkedHashMap<String, QualityOption>()
    for (quality in qualities) {
        if (!verifiedQualityCanSave(quality)) continue
        val band = verifiedActualBand(quality) ?: "unknown"
        val handle = quality.streamId?.trim()?.takeIf { it.isNotEmpty() }
            ?: quality.recipes.takeIf { it.isNotEmpty() }?.let {
                "recipe-" + (quality.copyId?.toString() ?: quality.recipeId
                    ?: it.firstOrNull()?.recipeId ?: "copy")
            } ?: continue
        // Category key: 540p and 480p are one 480 class row.
        val key = QualityCategory.labelOf(band) ?: band.lowercase()
        val existing = byBand[key]
        if (existing != null) {
            val backups = (existing.backupHandles + handle).distinct()
                .filter { it != existing.streamId }
            // 3864: same-band twin = another host. Merge its recipes so
            // the download walk can fall through to it; keeping only the
            // first row exposed vidout alone. Proven shape/audio
            // mismatch is a different copy: no backup, no recipe donor.
            val twinAudio = quality.recipes.flatMap { recipe ->
                recipe.audioLanguages.orEmpty() +
                    recipe.audioTracks.orEmpty().mapNotNull { it.language }
            }
            val twinCompatible = backupShapeCompatible(
                optionProtocol(existing),
                ladderProtocolFor(
                    quality.protocol, quality.mimeType,
                    playUrl = quality.downloadUrl,
                ) ?: quality.recipes.firstOrNull()?.protocol,
                existing.audioLanguages.ifEmpty {
                    existing.audioTracks.mapNotNull { it.language }
                },
                twinAudio,
            )
            if (!twinCompatible) continue
            val twinPlan = quality.recipes.takeIf { it.isNotEmpty() }?.let { recipes ->
                RecipePlan(
                    recipes = recipes,
                    releaseId = quality.releaseId?.toLong(),
                    band = preparePlanBand(quality, band),
                    serverTimeSeconds = quality.serverTime,
                    reportEndpoint = quality.reportEndpoint,
                    recommendedRecipeId = quality.recommendedRecipeId ?: quality.recipeId,
                    protocol = ladderProtocolFor(
                        quality.protocol, quality.mimeType,
                        playUrl = quality.downloadUrl,
                    ),
                )
            }
            byBand[key] = existing.copy(
                backupHandles = backups,
                copies = 1 + backups.size,
                recipePlan = existing.recipePlan?.mergedWith(twinPlan) ?: twinPlan,
                // Twin truth: primary size/host/protocol/headers only.
            )
            continue
        }
        val backups = backupsByBand.entries
            .firstOrNull { sameBand(it.key, band) }?.value
            ?.filter { it.isNotBlank() && it.trim() != handle }
            ?.distinct()
            .orEmpty()
        val category = categoryByBand.entries
            .firstOrNull { sameBand(it.key, band) }?.value
        // Resolved shape (protocol word, MIME, address), recipe
        // word last: a DASH prepare answer proven only by its
        // MIME must not become a shapeless saveable row.
        val protocol = ladderProtocolFor(
            quality.protocol, quality.mimeType,
            playUrl = quality.downloadUrl,
        ) ?: quality.recipes.firstOrNull()?.protocol?.let {
            com.raddstream.app.network.models.WireRecipe.normalizeProtocol(it)
        }
        val recipePlan = quality.recipes.takeIf { it.isNotEmpty() }?.let { recipes ->
            RecipePlan(
                recipes = recipes,
                releaseId = quality.releaseId?.toLong(),
                band = preparePlanBand(quality, band),
                serverTimeSeconds = quality.serverTime,
                reportEndpoint = quality.reportEndpoint,
                recommendedRecipeId = quality.recommendedRecipeId ?: quality.recipeId,
                protocol = protocol,
            )
        }
        val effectiveCategory = category ?: when (protocol) {
            "hls" -> StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "M3U8")
            // Reachable only as a mixed plan (a proven saver
            // recipe rides along — pure DASH was filtered by
            // verifiedQualityCanSave): still named DASH, never
            // painted as the HLS shape it is not.
            "dash" -> StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "DASH")
            else -> null
        }
        // Size + truth are ONE unit from ONE source. Folding an
        // estimate / whole-copy size into sizeBytes and dropping
        // sizeTruth+copySizeBytes (and never reading the wire's
        // size_is_per_band/size_scope) priced a 480p pick with the
        // whole copy as an exact per-band size, while Detail's
        // selector ladder read the same copy as "Copy size …" /
        // "≈ …" — shown size disagreed with the file that landed.
        val ownRecipe = quality.recipes.firstOrNull {
            it.recipeId == quality.recipeId
        }
        val notPerBand = quality.sizeIsPerBand == false ||
            quality.sizeScope?.trim()?.lowercase() == "copy"
        val qualityTruth = quality.sizeTruth
            ?: if (notPerBand) "copy_exact_not_per_band" else null
        // (bytes, truth) — truth travels with the bytes it describes.
        val sizePick: Pair<Long?, String?> = when {
            effectiveCategory?.kind == StreamCategory.Kind.INSTANT_STREAM -> when {
                // 3864: a playlist's measured bytes are not a file
                // size; copy size / estimate are the honest figures.
                quality.copySizeBytes != null ->
                    quality.copySizeBytes to
                        (qualityTruth ?: "copy_exact_not_per_band")
                quality.sizeEstimateBytes != null ->
                    quality.sizeEstimateBytes to
                        (qualityTruth?.takeIf { "estimate" in it }
                            ?: "estimate")
                ownRecipe?.sizeBytes != null ->
                    ownRecipe.sizeBytes to ownRecipe.sizeTruth
                ownRecipe?.sizeEstimateBytes != null ->
                    ownRecipe.sizeEstimateBytes to
                        (ownRecipe.sizeTruth?.takeIf { "estimate" in it }
                            ?: "estimate")
                else -> null to null
            }
            quality.sizeBytes != null -> quality.sizeBytes to qualityTruth
            quality.copySizeBytes != null ->
                quality.copySizeBytes to
                    (qualityTruth ?: "copy_exact_not_per_band")
            quality.sizeEstimateBytes != null ->
                quality.sizeEstimateBytes to
                    (qualityTruth?.takeIf { "estimate" in it } ?: "estimate")
            else -> null to null
        }
        val pickedBytes = sizePick.first?.takeIf { it >= 1_000_000 }
        byBand[key] = QualityOption(
            band = band,
            title = bandDisplayName(band),
            streamId = handle,
            // The download path asks our own redirector by handle, never
            // by a stored play URL — and the prepare answer carries none.
            playUrl = null,
            sizeBytes = pickedBytes ?: sizeByBand.entries
                .firstOrNull { sameBand(it.key, band) }?.value
                ?.takeIf { it >= 1_000_000 },
            copySizeBytes = quality.copySizeBytes
                ?: ownRecipe?.copySizeBytes,
            // A sizeByBand fallback is the selector's figure: the
            // prepare truth must not label bytes it never described,
            // unless it says the size is whole-copy (then no
            // per-band claim is made from either figure).
            sizeTruth = when {
                pickedBytes != null -> sizePick.second
                qualityTruth == "copy_exact_not_per_band" -> qualityTruth
                else -> null
            },
            sizeEstimateLowBytes = quality.sizeEstimateLowBytes
                .takeIf { pickedBytes != null },
            sizeEstimateHighBytes = quality.sizeEstimateHighBytes
                .takeIf { pickedBytes != null },
            backupHandles = backups,
            // The handle is the same kind /api/v2/play returns in its
            // tiers, so it names a playable copy; these options only ever
            // feed the DOWNLOAD sheet, never Play. Resumability is
            // unknown until the tap-time resolve re-reads it — the keep
            // path learns the real value then, so false here claims
            // nothing.
            // 3872: all-mirror recipe set is download-only, never Play.
            playsHere = recipePlan == null ||
                recipePlan.recipes.any { it.downloadOnly != true },
            resumable = quality.resumable ?: quality.acceptsRanges ?: (recipePlan != null),
            copies = 1 + backups.size,
            streamCategory = effectiveCategory,
            isProviderPage = false,
            headers = quality.httpHeaders.ifEmpty {
                recipePlan?.recommendedRecipe()?.headers.orEmpty()
            },
            fileName = quality.filename?.trim()?.takeIf { it.isNotEmpty() },
            recipePlan = recipePlan,
            protocol = protocol,
            hostLabel = quality.host ?: recipePlan?.hostName(),
            copyId = quality.copyId ?: quality.linkId
                ?: quality.recipes.firstOrNull { it.recipeId == quality.recipeId }?.copyId,
            recipeId = quality.recipeId,
            winnerPlayable = recipePlan == null && !handle.startsWith("recipe-"),
            downloadConditional =
                verifiedQualityDownloadVerdict(quality).conditional,
            mimeType = ladderMimeFor(
                protocol ?: when (effectiveCategory?.container) {
                    "DASH" -> "dash"
                    "M3U8" -> "hls"
                    else -> null
                },
                quality.mimeType,
            ),
        )
    }
    return byBand.values.toList()
}

/**
 * 3864: ONE proven ladder for Detail browse, Download and Play.
 * Root cause of Auto/720 Host/Size unknown vs Download 1080/720/480
 * vidout: browse read the raw selector ladder while Download read
 * the prepare-verified ladder — two copies of the truth. Merge by
 * band: the verified copy wins host/size/recipe/protocol (proven),
 * the selector copy keeps playUrl/audio/subtitle truth, verified-only
 * bands are added, selector-only bands stay. Nothing is invented:
 * a band/host/size only appears when one side proved it.
 */
fun unifyProvenLadder(selector: LadderForScope, verified: LadderForScope): LadderForScope {
    if (verified.options.isEmpty()) return selector
    if (selector.options.isEmpty()) return verified
    // Copy truth: match by copyId first, else band + audio
    // signature — never band alone, or a Hindi verified copy
    // lends its stream/size to the Urdu row at the same band.
    fun audioSig(o: QualityOption): String = knownTrackLanguages(
        o.audioTracks.map { it.language ?: it.label ?: it.name }
            .ifEmpty { o.audioLanguages },
    ).map { it.lowercase() }.sorted().joinToString(",")
    val claimedVerified = mutableSetOf<QualityOption>()
    val merged = selector.options.map { sel ->
        val ver = verified.options.firstOrNull {
            it !in claimedVerified && sel.copyId != null && it.copyId == sel.copyId
        } ?: verified.options.firstOrNull {
            it !in claimedVerified && sameBand(it.band, sel.band) &&
                audioSig(it) == audioSig(sel)
        } ?: return@map sel
        claimedVerified += ver
        // Same-side primary: playable truth and identity from ONE
        // copy. Exactly one side playable -> that side is primary.
        // Both/neither playable -> verified stays primary.
        val primary = if (sel.hasPlayableCopy && !ver.hasPlayableCopy) sel else ver
        val other = if (primary === sel) ver else sel
        // Protocol/MIME: primary's own resolved shape; the other
        // side may only fill a blank when it is provably the
        // SAME copy (copyId match) — a twin's DASH shape must
        // neither condemn nor absolve this copy.
        val sameCopy = sel.copyId != null && sel.copyId == ver.copyId
        val mergedProtocol = optionProtocol(primary)
            ?: if (sameCopy) optionProtocol(other) else null
        // Backup/recipe donor only when proven compatible
        // (same copy, or same shape + shared proven audio).
        val donorCompatible = sameCopy ||
            primary.backupCompatibleWith(other)
        // Size unit from the side that supplied the bytes: mixing
        // verified bytes with the selector's truth/range labelled
        // an estimate exact (or a copy size per-band).
        val sizeSide = if (ver.sizeBytes != null) ver else sel
        primary.copy(
            sizeBytes = sizeSide.sizeBytes,
            copySizeBytes = sizeSide.copySizeBytes,
            sizeTruth = sizeSide.sizeTruth,
            sizeEstimateLowBytes = sizeSide.sizeEstimateLowBytes,
            sizeEstimateHighBytes = sizeSide.sizeEstimateHighBytes,
            backupHandles = if (!donorCompatible) {
                primary.backupHandles
                    .filter { it.isNotBlank() && it != primary.streamId }
                    .distinct()
            } else {
                (sel.backupHandles + ver.backupHandles + other.streamId)
                    .filter { it.isNotBlank() && it != primary.streamId }.distinct()
            },
            copies = maxOf(sel.copies, ver.copies),
            fileName = ver.fileName ?: sel.fileName,
            recipePlan = if (!donorCompatible) {
                primary.recipePlan
            } else {
                primary.recipePlan?.mergedWith(other.recipePlan) ?: other.recipePlan
            },
            protocol = mergedProtocol,
            downloadConditional = primary.downloadConditional ||
                (sameCopy && other.downloadConditional),
            mimeType = ladderMimeFor(
                mergedProtocol,
                primary.mimeType ?: if (sameCopy) other.mimeType else null,
            ),
        )
    }.toMutableList()
    for (ver in verified.options) {
        if (ver !in claimedVerified) merged += ver
    }
    val ordered = merged.sortedByBandHeight { it.band }
    val auto = selector.autoBand?.takeIf { band -> ordered.any { sameBand(it.band, band) } }
        ?: verified.autoBand
    return LadderForScope(
        options = ordered,
        autoBand = auto,
        downloadOnlyBands = (selector.downloadOnlyBands +
            ordered.filter { !it.playsHere && !it.isProviderPage }
                .map { it.band }).distinct()
            .filter { band -> ordered.any { sameBand(it.band, band) } },
    )
}

/**
 * Verified-only downloads (Dec 2026): the prepare answer as the ladder
 * the DOWNLOAD sheet renders. Auto points at the first (best) verified
 * quality, so the sheet's recommendation and the next-episode row agree
 * with the server's order instead of re-ranking it.
 */
fun verifiedDownloadLadder(
    qualities: List<VerifiedDownloadQuality>,
    backupsByBand: Map<String, List<String>> = emptyMap(),
    categoryByBand: Map<String, StreamCategory?> = emptyMap(),
    sizeByBand: Map<String, Long?> = emptyMap(),
): LadderForScope {
    val options = verifiedDownloadOptions(qualities, backupsByBand, sizeByBand = sizeByBand, categoryByBand = categoryByBand)
    return LadderForScope(
        options = options,
        autoBand = options.firstOrNull {
            it.playsHere && !downloadPreflight(it).conditional
        }?.band ?: options.firstOrNull { it.playsHere }?.band
            ?: options.firstOrNull { !downloadPreflight(it).conditional }?.band
            ?: options.firstOrNull()?.band,
        downloadOnlyBands = options
            .filter { !it.playsHere && !it.isProviderPage }.map { it.band },
    )
}

/**
 * APP-02 (Phase 4, review RISK-a): the band the DOWNLOAD sheet
 * recommends — the viewer's own pick when it names an unlocked,
 * playable chip on this ladder, else [recommendedBandFor]'s answer.
 * The pick is validated against the chips, never trusted blind: a
 * locked or stale band falls back to the ladder's own recommendation,
 * so the sheet never recommends a copy the viewer cannot save.
 */
/**
 * Direct download (18 Dec 2026): Download is an action, not a question.
 * The remembered quality wins; a missing category carries to nearest
 * lower, then nearest higher (the standing season rule). Auto uses the
 * recommended 720p-class copy, capped by Data Saver on mobile data.
 * Locked/provider/blank copies never start silently.
 */
fun directDownloadOption(
    ladder: LadderForScope,
    selectedBand: String?,
    premiumAccess: Boolean,
    freeQualityCap: String,
    dataSaver: Boolean = false,
    onWifi: Boolean = true,
    panelDefaultBand: String? = null,
): QualityOption? {
    val keepable = ladder.options.filter { option ->
        downloadPreflight(option).canSave &&
            VipQualityGate.allowsBand(option.band, premiumAccess, freeQualityCap) &&
            (premiumAccess || !VipQualityGate.isPremiumLabel(option.title, freeQualityCap))
    }
    if (keepable.isEmpty()) return null
    val manual = selectedBand?.takeIf { it.isNotBlank() && it != LadderForScope.AUTO }
    if (manual != null) {
        val carried = com.raddstream.app.player.PlayerAuditPolicy.manualBandCarry(
            manual, keepable.map { it.band },
        )
        // Explicit pick with no carried band = unavailable, never first-copy substitute.
        return keepable.firstOrNull { carried != null && sameBand(it.band, carried) }
    }
    // LaneA delta: panel download-default quality was read only by
    // Smart Downloads; Detail Auto always landed 480p. Panel band
    // first, fitted to this ladder, resolver when panel names none.
    val panelBand = panelDefaultBand?.takeIf { it.isNotBlank() }?.let { wanted ->
        keepable.firstOrNull { sameBand(it.band, wanted) }?.band
            ?: com.raddstream.app.player.ManualQualityFallbackPolicy
                .nextLower(wanted, keepable.map { it.band })
    }
    val recommended = panelBand ?: recommendedBandFor(
        ladder.copy(options = keepable),
        QualitySheetMode.DOWNLOAD, premiumAccess, freeQualityCap,
    ) ?: return keepable.first()
    val capped = com.raddstream.app.player.DataSaver.capBand(
        recommended, keepable.map { it.band }, dataSaver, onWifi,
    )
    val chosen = keepable.firstOrNull { sameBand(it.band, capped) }
        ?: keepable.first()
    if (!downloadPreflight(chosen).conditional) return chosen
    // Auto prefers a proven copy: a conditional pick yields to a
    // non-conditional keepable at or below the capped height
    // (never above a Data Saver cap). Manual picks returned
    // above, exact and untouched.
    val capHeight = bandHeight(capped)
    return keepable
        .filter { !downloadPreflight(it).conditional }
        .filter { capHeight <= 0 || bandHeight(it.band) <= capHeight }
        .maxByOrNull { bandHeight(it.band) } ?: chosen
}

/**
 * Batch/season direct band: remembered quality, else the panel
 * download-default quality (Team D3: batch/whole-season silently
 * ignored the panel band movie/episode direct already honoured),
 * else the batch default. Manual pick is unchanged; the panel
 * band fits exact-or-next-lower, then the Data-Saver cap applies,
 * exactly as [directDownloadOption] fits it.
 */
fun directBatchBand(
    bands: List<String>,
    selectedBand: String?,
    dataSaver: Boolean,
    onWifi: Boolean,
    panelDefaultBand: String? = null,
): String? {
    if (bands.isEmpty()) return null
    val manual = selectedBand?.takeIf { it.isNotBlank() && it != LadderForScope.AUTO }
    if (manual != null) {
        return com.raddstream.app.player.PlayerAuditPolicy.manualBandCarry(manual, bands)
    }
    val panelBand = panelDefaultBand?.takeIf { it.isNotBlank() }?.let { wanted ->
        bands.firstOrNull { sameBand(it, wanted) }
            ?: com.raddstream.app.player.ManualQualityFallbackPolicy.nextLower(wanted, bands)
    }
    if (panelBand != null) {
        return com.raddstream.app.player.DataSaver.capBand(panelBand, bands, dataSaver, onWifi)
    }
    return batchRecommendedBand(bands, dataSaver, onWifi) ?: bands.first()
}

fun downloadRecommendedBand(
    ladder: LadderForScope,
    selectedBand: String?,
    premiumAccess: Boolean,
    freeQualityCap: String,
): String? {
    val resolved = resolveSelectedBand(
        qualityChipsFor(ladder, premiumAccess, freeQualityCap),
        selectedBand,
    )
    return if (resolved != LadderForScope.AUTO) resolved
    else recommendedBandFor(ladder, QualitySheetMode.DOWNLOAD, premiumAccess, freeQualityCap)
}

/**
 * The ladder for one episode's scope, gated for this viewer. This is
 * the P1 fix (report §2, P1): the detail screen builds its ladder as
 * the whole work's scope, which is EMPTY for a multi-episode series —
 * so a series episode staged no ladder at all and the player offered
 * no quality switch. Resolving the scope per episode is what arms it.
 */
fun ladderForEpisodeScope(
    optionGroups: List<OptionGroup>,
    season: Int,
    episode: Int,
    premiumAccess: Boolean,
    freeQualityCap: String,
): LadderForScope = VipQualityGate.gate(
    QualityLadder.forNumberedScope(optionGroups, season, episode),
    premiumAccess,
    freeQualityCap,
)

// ── APP-01 + APP-02 (Phase 4): one-click play + visible quality control ──

/**
 * APP-01: the rung the first tap plays — Auto's rung when it plays here,
 * else the first playable rung in ladder order, else null. Never a
 * provider page, never a blank handle. The gate is never re-decided here:
 * the ladder is already gate-adjusted, and Auto's pointer already points
 * at the best rung this viewer may take.
 */
fun firstTapOption(ladder: LadderForScope): QualityOption? {
    // One default resolver: same band Download/batch choose. Within
    // that band, resumable/seekable first, more copies first.
    val playable = ladder.options.filter {
        it.hasPlayableCopy
    }
    if (playable.isEmpty()) return null
    val band = QualityDefaultResolver.resolveBand(null, playable.map { it.band })
    val pool = playable.filter { sameBand(it.band, band) }.ifEmpty { playable }
    return pool.sortedWith(
        compareByDescending<QualityOption> { it.resumable }
            .thenByDescending { it.copies }
            .thenBy { it.sizeBytes ?: Long.MAX_VALUE },
    ).first()
}

/**
 * APP-02: the rung an explicit band pick means on this ladder — the
 * picked rung when it plays here, else null. Auto falls through to
 * [firstTapOption]; a stale pick (the scope changed) or a pick that
 * cannot play here never strands the tap.
 */
fun selectedRungFor(ladder: LadderForScope, band: String?): QualityOption? {
    // Auto/null is not a pick: instant-start rung, never server-best 2160p.
    if (band == null || band == LadderForScope.AUTO) return firstTapOption(ladder)
    val option = exactBandOption(ladder.options, band) ?: return null
    return option.takeIf { it.hasPlayableCopy }
}

/**
 * Detail lane (23 Dec): the ONE copy Detail/Play/Download act on for
 * the current pick — explicit band's copy, else Auto's first-tap copy.
 * Locked/dead/provider copies never count. Null = no copy to claim
 * audio/subtitle truth for (claim nothing, never aggregate copies).
 */
fun selectedCopyOption(
    options: List<QualityOption>,
    selectedBand: String?,
    lockedBands: Set<String> = emptySet(),
): QualityOption? {
    val playable = options.filter {
        it.hasPlayableCopy &&
            lockedBands.none { locked -> sameBand(locked, it.band) }
    }
    if (playable.isEmpty()) return null
    if (selectedBand != null && selectedBand != LadderForScope.AUTO) {
        playable.firstOrNull { sameBand(it.band, selectedBand) }?.let { return it }
        // Exact selected, never step up: highest rung at/below
        // the pick, or nothing — never a higher substitute.
        val pickHeight = VipQualityGate.bandHeightRaw(selectedBand)
            ?: return null
        return playable
            .mapNotNull { option ->
                VipQualityGate.bandHeightRaw(option.band)
                    ?.takeIf { it <= pickHeight }?.let { option to it }
            }
            .maxByOrNull { it.second }?.first
    }
    return firstTapOption(LadderForScope(playable, null, emptyList()))
}

private fun knownTrackLanguages(values: List<String?>): List<String> =
    WireText.normalizedLanguages(values)
        .map { it.replaceFirstChar { c -> c.uppercase() } }

/**
 * Download/quality card line for ONE copy only: its actual
 * inside audio, dub first, then the original by name, then any
 * other carried audio. Unknown inside audio is named as
 * unknown ("Audio: Original", owner unknown label) — the work's original
 * language is metadata, not proof of this copy's track.
 * Subtitles are not here; they live in the player CC sheet.
 * [originalLanguages] marks a dubbed audio track.
 */
fun copyAudioSubtitleLine(
    option: QualityOption,
    originalLanguages: List<String> = emptyList(),
): String {
    fun capped(values: List<String>): String {
        val shown = values.take(4)
        val more = (values.size - shown.size).coerceAtLeast(0)
        return shown.joinToString(", ") + if (more > 0) " +$more more" else ""
    }
    // Proven track languages win; tracks whose language is
    // unknown ("und"/blank) prove nothing, so the same copy
    // stored audio languages still name the sound instead of a
    // fake "Original" over a known Hindi dub.
    val trackAudio = knownTrackLanguages(
        option.audioTracks.map { it.language ?: it.label ?: it.name },
    )
    val audioRaw = if (trackAudio.isNotEmpty()) {
        trackAudio
    } else {
        option.audioLanguages
    }
    val originals = WireText.normalizedLanguages(originalLanguages).toSet()
    val dubRank = listOf("hindi", "urdu", "punjabi")
    val audio = knownTrackLanguages(audioRaw).sortedWith(
        compareBy(
            { dubRank.indexOf(it.lowercase()).takeIf { i -> i >= 0 } ?: dubRank.size },
            { if (it.lowercase() in originals) 0 else 1 },
            { it.lowercase() },
        ),
    )
    if (audio.isEmpty()) return "Audio: Original"
    val audioNames = audio.map { lang ->
        if (originals.isNotEmpty() && lang.lowercase() !in originals) {
            "$lang (dubbed)"
        } else {
            lang
        }
    }
    return "Audio: " + capped(audioNames)
}

// ── Season quality switch (Dec 2026): one band per episode ──

/**
 * Season quality switch (Dec 2026): the band one episode row will
 * play. Precedence: the episode's own pick (set from its row chip or
 * its play sheet) → the whole-work pick (the Video row) → Auto.
 * A pick only counts when it names a playable rung on THIS episode's
 * ladder — a stale pick (the scope changed) or a band this episode
 * has no copy in falls through, never strands the tap. An explicit
 * pick is the viewer's decision and is never capped; only Auto starts
 * low on mobile data with Data Saver on. Null when the ladder has no
 * playable rung at all — the caller then falls back to the print path.
 */
fun resolveEpisodePlayBand(
    ladder: LadderForScope,
    episodeBand: String?,
    selectedBand: String?,
    dataSaver: Boolean,
    onWifi: Boolean,
): String? {
    val playable = ladder.options.filter { it.hasPlayableCopy }
    if (playable.isEmpty()) return null
    val bands = playable.map { it.band }
    val pick = listOf(episodeBand, selectedBand).firstNotNullOfOrNull { band ->
        if (band == null || band == LadderForScope.AUTO) null
        else bands.firstOrNull { sameBand(it, band) }
    }
    if (pick != null) return pick
    // One default resolver, same as Download/batch.
    val autoBand = QualityDefaultResolver.resolveBand(null, bands) ?: bands.first()
    return DataSaver.capBand(autoBand, bands, dataSaver, onWifi)
}

/**
 * Season quality switch (Dec 2026): the short label the episode
 * row's quality chip shows — the band it will play ("720p"), or
 * "Auto · 720p" when Auto chose it. Null when the episode has no
 * playable rung: the row shows "No copy" instead.
 */
fun episodePlayBandChipLabel(
    ladder: LadderForScope,
    episodeBand: String?,
    selectedBand: String?,
    dataSaver: Boolean,
    onWifi: Boolean,
): String? {
    val band = resolveEpisodePlayBand(ladder, episodeBand, selectedBand, dataSaver, onWifi) ?: return null
    val explicit = listOf(episodeBand, selectedBand).any { pick ->
        pick != null && pick != LadderForScope.AUTO && sameBand(pick, band)
    }
    // b3753: never paint server jargon "unspecified".
    val cleanBand = if (band.lowercase() in setOf("unspecified", "unknown", "standard")) null else band
    return when {
        cleanBand == null -> "Auto"
        explicit -> cleanBand
        // Team B: Auto chip caps at 720; explicit pick paints honest.
        else -> "Auto · ${AutoLabelTruth.capBandLabel(cleanBand) ?: cleanBand}"
    }
}

/**
 * Season quality switch (Dec 2026): the band a batch / whole-season
 * download opens pre-selected on — 720p when every episode has it,
 * pulled down to 480p on mobile data with Data Saver on (a season
 * download is the heaviest thing the app does, so the default saves
 * data first), else the best band every episode shares. Null when
 * there is no band to offer.
 */
/**
 * 3834 (Poison season: no quality choice): bands to offer a batch.
 * Common bands when they exist (exact, as before); otherwise the
 * union as a cap — the old common-only rule dead-ended a season whose
 * episodes carry disjoint bands with no choice at all. Pure.
 */
/** A band word that names no quality ("unspecified" paints "Standard"). */
fun isUnspecifiedBand(band: String?): Boolean =
    band?.trim()?.lowercase() in setOf("unspecified", "unknown", "standard", "")

/**
 * Lane B (24 Dec): chips never repeat "Standard" beside real bands.
 * An unspecified copy beside a proven 1080p copy is the same choice
 * wearing a vaguer name — drop it when any real-height band exists;
 * keep it only as the sole band, where it is the only choice. Pure.
 */
fun seasonChipBands(bands: List<String>): List<String> {
    val distinct = bands.distinctBy { it.trim().lowercase() }
    return if (distinct.any { bandHeight(it) > 0 }) {
        distinct.filterNot { isUnspecifiedBand(it) }
    } else {
        distinct
    }
}

fun batchOfferedBands(episodeBands: List<Set<String>>): Pair<List<String>, Boolean> {
    if (episodeBands.isEmpty()) return emptyList<String>() to false
    // 3843: derive from actual bands by height — 360p/240p/1440p/4k
    // used to vanish through the fixed sheet list.
    fun ordered(bands: Collection<String>): List<String> = seasonChipBands(bands
        // 3892: categories only (540->480 etc), never raw heights.
        .mapNotNull { com.raddstream.app.data.QualityCategory.labelOf(it) ?: it.trim().lowercase().takeIf(String::isNotEmpty) }
        .distinct())
        .sortedWith(compareByDescending<String> { bandHeight(it) }
            .thenBy { SHEET_BAND_ORDER.indexOf(it).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE })
    val common = ordered(episodeBands.first().filter { band ->
        episodeBands.all { bands -> bands.any { sameBand(it, band) } }
    })
    val union = ordered(episodeBands.flatten())
    // 3849: common-only hid 1080p when one episode lacked it (season
    // showed only 720p). Offer union as cap; each ep best at/below pick.
    return if (union.size == common.size) common to false else union to true
}

/**
 * 3892 season download same rule per episode: picked CATEGORY,
 * else nearest lower, else nearest higher. Original pick is
 * re-applied every episode, so it returns when available.
 */
fun batchBandAtOrBelow(available: Collection<String>, picked: String): String? =
    com.raddstream.app.player.PlayerAuditPolicy.manualBandCarry(picked, available.toList())
        ?: available.firstOrNull { sameBand(it, picked) }
        // Lane B: an episode whose only copy names no quality still
        // saves at a real chip — unknown quality is not no copy.
        ?: available.firstOrNull { isUnspecifiedBand(it) }

/**
 * MovieBox chips (24 Dec): one episode's size at the picked chip —
 * the same per-episode carry [startBatchDownload] applies (exact
 * band, else nearest lower, else nearest higher), so the row size,
 * the footer total and the copy that actually saves always agree.
 * Unknown size stays null; the sheet says size shows while
 * saving, never a guessed number. Pure.
 */
fun episodeBandSizeBytes(bandSizes: Map<String, Long?>, picked: String): Long? {
    if (bandSizes.isEmpty()) return null
    val band = batchBandAtOrBelow(bandSizes.keys, picked) ?: return null
    // Lane B: never price a pick with a HIGHER band's size — an
    // episode with only a 1080p copy made the 480p chip read
    // ~900 MB. The copy may still save (never a dead chip), but
    // its size is not the picked band's size, so it is omitted.
    val pickedHeight = bandHeight(picked)
    val bandHeightValue = bandHeight(band)
    if (pickedHeight != null && bandHeightValue != null &&
        bandHeightValue > pickedHeight
    ) {
        return null
    }
    return (bandSizes[band]
        ?: bandSizes.entries.firstOrNull { sameBand(it.key, band) }?.value)
        ?.takeIf { it >= 1_000_000 }
}

/**
 * Lane B (24 Dec): honest partial season total at the picked chip.
 * Sizes are static server data — nothing is "checking" — so a
 * partial sum is named as partial (known bytes + how many of the
 * episodes named a size), never as the whole total and never as an
 * eternal "Size checking…". [completeBytes] is non-null only when
 * every episode named a size; only that may price free space. Pure.
 */
data class WholeSeasonChipTotal(
    val knownBytes: Long?,
    val knownCount: Int,
    val totalCount: Int,
) {
    val completeBytes: Long?
        get() = knownBytes?.takeIf { totalCount > 0 && knownCount == totalCount }
}

fun wholeSeasonChipPartialTotal(
    episodeBandSizes: Collection<Map<String, Long?>>,
    picked: String,
): WholeSeasonChipTotal {
    var knownBytes = 0L
    var knownCount = 0
    for (bandSizes in episodeBandSizes) {
        episodeBandSizeBytes(bandSizes, picked)?.let { size ->
            knownBytes += size
            knownCount++
        }
    }
    return WholeSeasonChipTotal(
        knownBytes = knownBytes.takeIf { knownCount > 0 },
        knownCount = knownCount,
        totalCount = episodeBandSizes.size,
    )
}

/**
 * MovieBox chips (24 Dec): complete whole-season total at the picked
 * chip — the sum of every downloadable episode's
 * [episodeBandSizeBytes] at that band. Null when there is nothing to
 * price or any episode size is unknown, so the free-space strip
 * never warns from a partial sum. The card names the partial truth
 * through [wholeSeasonChipPartialTotal]. Pure.
 */
fun wholeSeasonChipTotalBytes(
    episodeBandSizes: Collection<Map<String, Long?>>,
    picked: String,
): Long? = wholeSeasonChipPartialTotal(episodeBandSizes, picked).completeBytes

fun batchRecommendedBand(
    bands: List<String>,
    dataSaver: Boolean,
    onWifi: Boolean,
): String? {
    if (bands.isEmpty()) return null
    val preferred = QualityDefaultResolver.resolveBand(null, bands) ?: bands.first()
    return DataSaver.capBand(preferred, bands, dataSaver, onWifi)
}

/**
 * Season quality switch (Dec 2026): the next episode after the given
 * one (same season first, then later seasons) that has a copy, or null
 * when none does. [hasCopy] is the caller's ladder check, so this
 * stays pure and testable. The no-copy message names this episode, so
 * the viewer is never left at a dead end.
 */
fun nextEpisodeWithCopy(
    layout: ReleaseLayout?,
    season: Int,
    episode: Int,
    hasCopy: (Int, Int) -> Boolean,
): Pair<Int, Int>? {
    val seasons = layout?.seasons ?: return null
    seasons.firstOrNull { it.number == season }
        ?.episodes
        ?.filter { it.numberWithinSeason > episode }
        ?.sortedBy { it.numberWithinSeason }
        ?.firstOrNull { hasCopy(season, it.numberWithinSeason) }
        ?.let { return season to it.numberWithinSeason }
    seasons.filter { it.number > season }
        .sortedBy { it.number }
        .forEach { later ->
            later.episodes.sortedBy { it.numberWithinSeason }
                .firstOrNull { hasCopy(later.number, it.numberWithinSeason) }
                ?.let { return later.number to it.numberWithinSeason }
        }
    return null
}

/** One chip of the detail quality selector: a playable band, and whether this viewer may take it. */
data class QualityChip(
    val band: String,
    val option: QualityOption,
    val isLocked: Boolean,
)

/**
 * APP-02: the selector's chips, best first (ladder order) — one per
 * playable band. Locked bands stay visible, marked locked (never
 * hidden, same rule as the sheet); dead bands (nothing playable) and
 * provider pages are omitted — a chip must never offer a copy that
 * cannot play.
 *
 * Detail-crash NPE (2026-11-28, Revyl trace): the cap is nullable
 * because a caller can still hold it before its async load lands — the
 * first downloads emit during DetailViewModel init once reached here
 * with a null cap and killed the process. A null cap reads as the
 * shipped "480p" default (the same default ServerSettingsRepository
 * applies), never as a crash.
 */
fun qualityChipsFor(
    ladder: LadderForScope,
    premiumAccess: Boolean,
    freeQualityCap: String?,
): List<QualityChip> {
    val cap = freeQualityCap ?: "720p"
    fun locked(option: QualityOption): Boolean =
        !VipQualityGate.allowsBand(option.band, premiumAccess, cap) ||
            (!premiumAccess && VipQualityGate.isPremiumLabel(option.title, cap))
    // One chip per quality CATEGORY, judged per category, never
    // per print: an 800p copy (exact height over a 720p cap, so
    // locked) beside a free 720p copy is ONE free 720p chip —
    // the old first-print verdict crowned the whole 720p chip,
    // and exact-spelling dedupe painted duplicate 720p/480p
    // chips in the download sheet (Revyl v99). The chip carries
    // a free copy when the category has one, so a tap on the
    // chip never stages the locked twin.
    return ladder.options
        .filter { it.hasPlayableCopy }
        .groupBy { QualityCategory.labelOf(it.band) ?: it.band.trim().lowercase() }
        .values
        .map { group ->
            val option = group.firstOrNull { !locked(it) } ?: group.first()
            QualityChip(
                band = option.band,
                option = option,
                isLocked = group.all { locked(it) },
            )
        }
}

/**
 * APP-02: the selection the chips honour — the picked band when it names
 * a chip this viewer may take, else [LadderForScope.AUTO]. A stale band
 * (the scope changed under it) or a band that has become locked resolves
 * to Auto, never to nothing.
 */
fun resolveSelectedBand(chips: List<QualityChip>, band: String?): String {
    if (band == null || band == LadderForScope.AUTO) return LadderForScope.AUTO
    // 3856: player stages the pick lowercased ("720p") while the
    // ladder may serve "720P" — exact match reset Detail to Auto
    // after play. Same-band match, return the chip's own spelling.
    return chips.firstOrNull { sameBand(it.band, band) && !it.isLocked }?.band
        ?: LadderForScope.AUTO
}

/**
 * A manual pick survives republishes. Chips can briefly omit the
 * picked band while prepare/ladder reloads (1080p read as Auto on
 * Build 4977); only an explicit Auto tap clears the pick. The
 * resolved band still drives labels/fallbacks for that publish.
 */
fun detailSelectedBandAfterPublish(current: String?, resolved: String): String =
    current?.takeIf { it.isNotBlank() && !it.equals(LadderForScope.AUTO, ignoreCase = true) }
        ?: resolved

/** Per-title manual band for this process, incl. Standard/unspecified. */
object DetailManualBandMemory {
    private val bands = mutableMapOf<String, String>()
    fun key(postId: Int, workId: Long): String = when {
        workId >= 0 -> "work:$workId"
        postId > 0 -> "post:$postId"
        else -> ""
    }
    @Synchronized fun remember(key: String, band: String?) {
        if (key.isBlank()) return
        if (band.isNullOrBlank() || band.equals(LadderForScope.AUTO, ignoreCase = true)) {
            bands.remove(key)
        } else {
            bands[key] = band
        }
    }
    @Synchronized fun recall(key: String): String? = bands[key]
    @Synchronized fun clearAll() = bands.clear()
}

/**
 * The next episode to watch: the first playable, unwatched episode in
 * season/episode order. When every episode is watched, the first
 * playable episode (a re-watch from the start). Null when nothing in
 * the work can play. [season] narrows the search to one season (the
 * season screen's Play Season); null searches the whole work.
 */
fun nextUnwatchedEpisode(
    layout: ReleaseLayout?,
    progress: Map<Pair<Int, Int>, EpisodeProgress>,
    season: Int? = null,
): Pair<Int, Int>? {
    if (layout == null) return null
    val seasons = if (season != null) {
        layout.seasons.filter { it.number == season }
    } else {
        layout.seasons.sortedBy { it.number }
    }
    var firstPlayable: Pair<Int, Int>? = null
    for (seasonGroup in seasons) {
        for (episode in seasonGroup.episodes) {
            val playable = episode.guideUnitId != null ||
                episode.prints.any { it.playableHere || it.opensProviderPage }
            if (!playable) continue
            val scope = seasonGroup.number to episode.numberWithinSeason
            if (firstPlayable == null) firstPlayable = scope
            if (progress[scope]?.watched != true) return scope
        }
    }
    return firstPlayable
}

/**
 * Picked-season primary scope (24 Dec 2026): when the viewer picked
 * Season 2 (card tap or rail), Detail Play label/tap, quality
 * selector, Download sheet/prepare and downloaded-file URI all name
 * Season 2. A resume in another season never outranks the pick; a
 * resume inside the picked season still wins. No pick = old rule
 * (resume, else next). Pure so tests pin it without a ViewModel.
 */
internal fun pickedPrimaryScope(
    pickedSeason: Int?,
    resumeScope: Pair<Int, Int>?,
    primaryNext: Pair<Int, Int>?,
): Pair<Int, Int>? =
    if (pickedSeason == null) resumeScope ?: primaryNext
    else resumeScope?.takeIf { it.first == pickedSeason }
        ?: primaryNext?.takeIf { it.first == pickedSeason }

/**
 * Episode-row season after a publish (APK4625 root): a picked
 * season (Search Season 3 card, rail chip) survives publishes that
 * land BEFORE the layout — the old rule required the layout to
 * already carry the season, so the first pre-layout publish nulled
 * the pick and Detail settled on Season 1 for header, Play and
 * Download. The pick also survives a partial layout that does not
 * carry it yet: identity never silently becomes another season.
 * No pick = published next season, else the default.
 */
internal fun resolveEpisodeRowSeason(
    userPicked: Boolean,
    pickedSeason: Int?,
    publishedNextSeason: Int?,
    defaultSeason: Int?,
): Int? = when {
    userPicked && pickedSeason != null && pickedSeason > 0 -> pickedSeason
    userPicked -> defaultSeason
    else -> publishedNextSeason ?: defaultSeason
}

/** True when a resume may drive the primary buttons under [pickedSeason]. */
internal fun resumeInPickedScope(pickedSeason: Int?, resumeSeason: Int): Boolean =
    pickedSeason == null || resumeSeason == pickedSeason

/** A prepare verdict is stale when it verified/targeted another season than the primary scope. */
internal fun prepareVerdictStaleForScope(
    ready: DownloadPrepareState.Ready,
    primaryScope: Pair<Int, Int>?,
): Boolean {
    if (primaryScope == null) return false
    val seasons = listOfNotNull(ready.targetEpisode?.first, ready.verifiedEpisode?.first)
    return seasons.isNotEmpty() && seasons.none { it == primaryScope.first }
}

/**
 * SN-2 (Dec 2026): the season screen's Play Season label — it names
 * the episode the tap will play, in the detail page's own "S1 E3"
 * shape, plus the quality when one is named. "Play S1 E3 · 1080p",
 * "Play S1 E3" with no band, plain "Play Season" when nothing in
 * the season can play (no next episode to name). Pure, so a test
 * pins the wording without constructing the ViewModel.
 */
internal fun seasonPlayLabelFor(next: Pair<Int, Int>?, band: String?): String {
    if (next == null) return "Play Season"
    val episode = "S${next.first} E${next.second}"
    return if (band != null) "Play $episode · $band" else "Play $episode"
}

/**
 * The free-space verdict for a device-file download. The file needs its
 * own size plus a 500 MB floor; when the size is unknown, only the
 * floor is required. The check is the gate — the message names the
 * file's size (or the floor), never the floor-adjusted total.
 */
const val DOWNLOAD_SPACE_FLOOR_BYTES: Long = 500L * 1024L * 1024L

sealed interface FreeSpaceVerdict {
    data object Ok : FreeSpaceVerdict
    data class NotEnough(val neededBytes: Long, val freeBytes: Long) : FreeSpaceVerdict
}

fun freeSpaceVerdictFor(
    freeBytes: Long,
    sizeBytes: Long?,
    sizeExact: Boolean = true,
): FreeSpaceVerdict {
    val size = sizeBytes?.takeIf { it > 0 }
    // 3956: an approximate prepare/ladder estimate can name a
    // different print (Eetha 8.1 GB estimate, 1.9 GB file) — it must
    // not hard-refuse a download that fits. Floor only; a real
    // ENOSPC fails honestly mid-transfer with bytes kept.
    if (!sizeExact) {
        return if (freeBytes >= DOWNLOAD_SPACE_FLOOR_BYTES) {
            FreeSpaceVerdict.Ok
        } else {
            FreeSpaceVerdict.NotEnough(DOWNLOAD_SPACE_FLOOR_BYTES, freeBytes)
        }
    }
    val required = (size ?: 0L) + DOWNLOAD_SPACE_FLOOR_BYTES
    if (freeBytes >= required) return FreeSpaceVerdict.Ok
    return FreeSpaceVerdict.NotEnough(size ?: DOWNLOAD_SPACE_FLOOR_BYTES, freeBytes)
}

/** "Not enough space. This needs 1.2 GB, you have 800 MB free." — plain words, real numbers. */
fun notEnoughSpaceMessage(neededBytes: Long, freeBytes: Long): String =
    "Not enough space. This needs ${QualityOption.formatBytes(neededBytes)}, you have ${QualityOption.formatBytes(freeBytes)} free."

// ── DT-1 (round 2): determinate progress on the Play button ──

/**
 * DT-1 (Nov 2026, round 2): the Play button is the progress surface —
 * a determinate arc inside the jade pill tied to the resolve's real
 * pipeline stages, so the button itself shows how far the tap has got
 * instead of swapping its label to "Starting…". The fractions are
 * STAGE fractions, not a timer: a stage's fraction is only published
 * after that stage actually completed, so the arc can never run ahead
 * of the work or fake progress the resolver cannot report. The one
 * slow stage is the server bundle call; the local staging before it
 * and the player handoff after it are near-instant, so the arc moves
 * 0.20 → 0.55 → 0.85 and clears on navigation. Pure, so the mapping
 * pins here without a ViewModel.
 */
enum class PlayResolveStage {
    /** Tap accepted; local staging (failover / ladder / sync scope) done. */
    PREPARING,
    /** The server bundle call is in flight — the slow stage. */
    FINDING_COPY,
    /** Bundle received and staged; the player handoff is next. */
    STARTING_PLAYBACK,
}

/** The determinate fraction a stage publishes — strictly increasing, never 0 or 1. */
fun playResolveProgress(stage: PlayResolveStage): Float = when (stage) {
    PlayResolveStage.PREPARING -> 0.20f
    PlayResolveStage.FINDING_COPY -> 0.55f
    PlayResolveStage.STARTING_PLAYBACK -> 0.85f
}

/** The stage's plain-words label, painted on the Play button while it resolves. */
fun playResolveStageLabel(stage: PlayResolveStage): String = when (stage) {
    PlayResolveStage.PREPARING -> "Preparing…"
    PlayResolveStage.FINDING_COPY -> "Getting it ready…"
    PlayResolveStage.STARTING_PLAYBACK -> "Starting playback…"
}

// ── DT-3 (round 2): the episode row's current season ──

/**
 * DT-3 (Nov 2026, round 2): which season the Detail page's episode
 * row shows — the season of the next episode to watch, else the resume
 * season, else the first season on the page. A season the layout does
 * not carry is never returned. Pure, so the default pins here.
 */
fun defaultEpisodeRowSeason(
    layout: ReleaseLayout?,
    progress: Map<Pair<Int, Int>, EpisodeProgress>,
    resume: ResumePoint?,
): Int? {
    if (layout == null) return null
    val numbers = layout.seasons.map { it.number }
    if (numbers.isEmpty()) return null
    val next = nextUnwatchedEpisode(layout, progress)?.first
    if (next != null && next in numbers) return next
    val resumed = resume?.season?.takeIf { it in numbers }
    if (resumed != null) return resumed
    return numbers.min()
}

// ── Inline download progress (Dec 2026, spacious progress lane) ──

/**
 * Spacious progress lane (7 Dec 2026): the active download for one
 * title, as the Detail screen paints it — the same ledger row the
 * Downloads screen reads, projected down to what the page needs:
 * the rung's label, the real bytes / percent / state, the viewer
 * failure reason, and whether it stalled. Nothing here is invented:
 * every field comes straight off a [DeviceDownload], so the button
 * morph, the inline row and the sheet rung can never disagree with
 * the Downloads row about the same download.
 */
data class DetailDownloadProgress(
    val id: String,
    val handle: String,
    val label: String,
    val state: DeviceDownloadState,
    /** Null while the total is unknown — the bar reads indeterminate, never a guessed share. */
    val progress: Float?,
    val percent: Int?,
    val bytesDownloaded: Long,
    val bytesTotal: Long,
    /** The viewer-mapped failure reason — null unless the row failed or stalled short. */
    val failureReason: String?,
    val stalled: Boolean,
    /** 3714: why a PAUSED row sits there — PREPARING is the tap-time row. */
    val pauseKind: String? = null,
    /** 3902: [bytesTotal] approximate — Detail paints ≈ before it. */
    val totalApprox: Boolean = false,
    /** Measured live speed of this row; 0 = unknown. Feeds honest time guesses. */
    val bytesPerSec: Long = 0L,
    /** True queue slot among QUEUED rows (1 = next); null = not queued. */
    val queuePosition: Int? = null,
    /** Landed file URI when READY — the Downloaded pill's tap plays it. */
    val localUri: String? = null,
    /** Wi-Fi-deferred waiting, when the caller knows it. */
    val isDeferred: Boolean = false,
    /**
     * 31 Dec 2026: this row came from the cache-keep ledger
     * (Downloads' toKeptItem half), not a device-file row. Its id
     * is "keep:<taskId>", it has no localUri to play from Detail,
     * and pause/resume/retry route to CacheRepository — never to
     * DeviceDownloadsRepository with a keep id.
     */
    val isKeep: Boolean = false,
) {
    /** APK4673: bytes complete, proof/rename running — Finishing, never 99%. */
    val finishing: Boolean
        get() = com.raddstream.app.data.downloads.isFinishingDownload(
            state, bytesDownloaded, bytesTotal,
        )
}

/** The ledger row as the Detail page paints it. */
fun detailDownloadProgressFor(
    row: DeviceDownload,
    queuePosition: Int? = null,
    isDeferred: Boolean = false,
): DetailDownloadProgress =
    DetailDownloadProgress(
        id = row.id,
        handle = row.handle,
        // Paint path: an old saved label reads in today's simple words
        // ("480p · Data saver" -> "480p · Save data") even if the row
        // reached Detail without the read-path pass.
        label = normalizeSavedQualityLabel(row.printLabel).ifBlank { row.title },
        state = row.state,
        progress = row.progress.takeIf { row.bytesTotal > 0 },
        percent = row.percent,
        bytesDownloaded = row.bytesDownloaded,
        bytesTotal = row.bytesTotal,
        // 31 Dec 2026: a FAILED device row whose error kind maps
        // to no viewer words (unknown/null kind) still names why
        // under the pill — same generic line the keep ledger
        // already paints. Retry alone is silent about the reason.
        failureReason = row.failureReason
            ?: if (row.state == DeviceDownloadState.FAILED) {
                "The download could not be completed."
            } else {
                null
            },
        stalled = row.stalled,
        pauseKind = row.pauseKind,
        totalApprox = row.totalApprox,
        bytesPerSec = row.bytesPerSec,
        queuePosition = queuePosition,
        isDeferred = isDeferred,
        localUri = row.localUri?.takeIf { it.isNotBlank() },
    )

/**
 * The one download the Detail page tracks for this title: the
 * highest-priority live row among this title's handles — a moving
 * download first, then a queued one, then a paused one, then a
 * partial or failed one. A tie inside one tier takes the ledger's
 * own order (newest first). A READY row with a local file answers
 * LAST (31 Dec 2026): excluding it made the pill revert to plain
 * "Download" the moment a download completed on device
 * (filesunny/earnvids/vsembed) whenever the label resolver missed
 * the landed row (substituted handle/band) — a re-download risk.
 * The READY row paints "Downloaded" and its tap plays the file;
 * it is episode-guarded so another episode's file never answers
 * for the next episode, and a READY row with no local file still
 * never answers. Null when no handle matches at all, so a title
 * with no download shows no progress UI whatsoever.
 */
fun activeDownloadForTitle(
    rows: List<DeviceDownload>,
    handles: Set<String>,
    scope: DownloadScope? = null,
    title: String? = null,
    allRows: List<DeviceDownload> = rows,
    deferredIds: Set<String> = emptySet(),
): DetailDownloadProgress? {
    // 3669 Detail download state resets on re-entry: a substituted
    // backup handle is in neither layout nor prepare, and the banner
    // handles die with the old ViewModel — but the row's persisted
    // scope (workRef/postId/workId) names this title forever. Match
    // scope first-class, exact title only as the last fallback.
    val wanted = scope?.normalized()
    fun scopeMatches(row: DeviceDownload): Boolean {
        if (wanted == null || !wanted.isKnown) return false
        val have = row.scope.normalized()
        // Local stand-in refs decode to their post/work id
        // (31 Dec 2026): a row saved under `local-post:N` must
        // still answer this title once Detail carries the
        // server workRef, or the pill drops to plain "Download"
        // at completion / on re-entry.
        return (wanted.identityWorkRef != null &&
            have.identityWorkRef == wanted.identityWorkRef) ||
            (wanted.identityPostId > 0 && have.identityPostId == wanted.identityPostId) ||
            (wanted.identityWorkId > 0 && have.identityWorkId == wanted.identityWorkId)
    }
    val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
    fun titleMatches(row: DeviceDownload): Boolean =
        cleanTitle != null && row.title.trim().equals(cleanTitle, ignoreCase = true)
    if (handles.isEmpty() && wanted?.isKnown != true && cleanTitle == null) return null
    val rank = mapOf(
        DeviceDownloadState.DOWNLOADING to 0,
        DeviceDownloadState.QUEUED to 1,
        DeviceDownloadState.PAUSED to 2,
        DeviceDownloadState.PARTIAL to 3,
        DeviceDownloadState.FAILED to 4,
        DeviceDownloadState.READY to 5,
    )
    // Episode guard for EVERY state (Team5 lane12): the pill is
    // the control for the episode the button means (the next
    // one). A known different episode/season row — moving,
    // queued, paused or failed, not only READY — must not own
    // the pill, or its tap pauses/retries that other episode
    // instead of downloading the next one. An unknown-scope row
    // matched by handle/identity still answers (substituted
    // copy); a movie scope never takes an episode file.
    fun episodeAnswers(row: DeviceDownload): Boolean {
        val have = row.scope.normalized()
        val season = wanted?.season?.takeIf { it > 0 }
        val episode = wanted?.episode?.takeIf { it > 0 }
        return when {
            season != null && episode != null ->
                (have.season <= 0 && have.episode <= 0) ||
                    (have.season == season && have.episode == episode)
            season != null -> have.season == season || have.season <= 0
            wanted != null -> have.episode <= 0
            else -> true
        }
    }
    // READY guard: a landed file answers only for its own scope —
    // the exact season/episode the button means, or a movie scope
    // with no episode file. Unknown row episode cannot prove a
    // series scope, so it does not answer there. A packed EPISODE
    // file never answers a movie scope (the local resolver's
    // rule); a whole_work movie stamp is one file, not a pack —
    // vetoing it left the pill plain "Download" over a Ready
    // offline movie (Morbius code5366, 31 Dec 2026).
    fun readyAnswers(row: DeviceDownload): Boolean {
        if (row.state != DeviceDownloadState.READY) return true
        if (row.localUri.isNullOrBlank()) return false
        val have = row.scope.normalized()
        val season = wanted?.season?.takeIf { it > 0 }
        val episode = wanted?.episode?.takeIf { it > 0 }
        return when {
            season != null && episode != null ->
                have.season == season && have.episode == episode
            season != null -> have.season == season || have.season <= 0
            else -> have.episode <= 0 &&
                !coverageIsEpisodePack(row.coverageJson)
        }
    }
    val matched = rows.filter {
        ((it.handle.isNotBlank() && it.handle in handles) || scopeMatches(it)) &&
            episodeAnswers(it)
    }.ifEmpty {
        // Title text is the weakest identity: it may answer only
        // for a row with NO known work identity of its own. A
        // same-titled different work (remake/year twin) with a
        // known scope must never paint Downloaded / own the tap
        // for this title just because the words match.
        rows.filter { row ->
            titleMatches(row) && episodeAnswers(row) && run {
                val have = row.scope.normalized()
                have.postId <= 0 && have.workId <= 0L && have.workRef.isNullOrBlank()
            }
        }
    }
    // Lane B: queue place = FIFO enqueue order among ALL queued
    // rows (Downloads truth), Wi-Fi flag from the deferred set —
    // Detail must never hardcode "slot busy" for a Wi-Fi wait.
    val queued = allRows.filter { it.state == DeviceDownloadState.QUEUED }
        .sortedBy { it.enqueuedAt }
    return matched
        .filter { readyAnswers(it) }
        .minByOrNull { rank[it.state] ?: Int.MAX_VALUE }
        ?.takeIf { it.state in rank }
        ?.let { row ->
            detailDownloadProgressFor(
                row,
                queuePosition = queued.indexOfFirst { it.id == row.id }
                    .takeIf { it >= 0 }?.plus(1),
                isDeferred = row.id in deferredIds,
            )
        }
}


/**
 * 31 Dec 2026 (streamhg device flaw): the cache-keep half of the
 * Downloads ledger, projected onto the same Detail pill. Detail
 * observed only device-file rows, so a keep that failed (or parked
 * on a transient retry) left Detail showing plain "Download" while
 * Downloads said Failed — silent, and a re-download risk. Same
 * matching truth as [activeDownloadForTitle]: handle or persisted
 * scope first, exact title only as last fallback, episode-guarded,
 * and a silent AUTO_PREVIEW task never paints (Downloads'
 * shouldShowKeepRow rule). A PAUSED task carrying a failure token
 * is the engine's auto-retry park (recordRetry), not a viewer
 * pause: it paints Failed/Retry with the mapped reason, and the
 * tap re-drives it through CacheRepository.resume.
 */
fun detailDownloadProgressForKeep(task: CacheTaskEntity): DetailDownloadProgress? {
    val failure = failureReasonFor(task.lastError)
    val state = when (task.stateEnum) {
        CacheTaskState.QUEUED -> DeviceDownloadState.QUEUED
        CacheTaskState.LOADING -> DeviceDownloadState.DOWNLOADING
        CacheTaskState.PAUSED -> when (task.lastError) {
            CacheCoordinator.ERR_NO_SPACE, CacheCoordinator.ERR_GATED ->
                DeviceDownloadState.PAUSED
            else -> if (failure != null) DeviceDownloadState.FAILED
                else DeviceDownloadState.PAUSED
        }
        // A completed keep is Downloaded only with proven bytes and
        // an address to play through (Downloads' keptItemIsDownloaded
        // proof); a ghost completion must not paint Downloaded.
        CacheTaskState.COMPLETED ->
            if ((task.totalSizeBytes > 0L || task.downloadedBytes > 0L) &&
                (!task.resourceId.isNullOrBlank() || task.sourceKey.isNotBlank())
            ) DeviceDownloadState.READY else return null
        CacheTaskState.FAILED -> DeviceDownloadState.FAILED
        CacheTaskState.EXPIRED, CacheTaskState.DELETED -> return null
    }
    val reason = when {
        state == DeviceDownloadState.FAILED ->
            failure ?: "The download could not be completed."
        task.lastError == CacheCoordinator.ERR_NO_SPACE ->
            "No space on this phone. Free space, then retry."
        task.lastError == CacheCoordinator.ERR_GATED ->
            "This copy needs a higher plan. Try another quality."
        else -> null
    }
    val percent = if (state == DeviceDownloadState.READY) 100 else task.percent()
    return DetailDownloadProgress(
        id = "keep:${task.id}",
        handle = task.resourceId.orEmpty(),
        label = normalizeSavedQualityLabel(task.printLabel.ifBlank { task.band.orEmpty() })
            .ifBlank { task.title },
        state = state,
        progress = percent?.let { it / 100f },
        percent = percent,
        bytesDownloaded = task.downloadedBytes,
        bytesTotal = task.totalSizeBytes,
        failureReason = reason,
        stalled = false,
        totalApprox = state != DeviceDownloadState.READY &&
            task.totalSizeBytes > 0L &&
            task.linkKind == CacheCoordinator.KIND_HLS,
        localUri = null,
        isKeep = true,
    )
}

/** The one keep the Detail page tracks for this title, or null. */
fun activeKeepForTitle(
    tasks: List<CacheTaskEntity>,
    handles: Set<String>,
    scope: DownloadScope? = null,
    title: String? = null,
): DetailDownloadProgress? {
    val wanted = scope?.normalized()
    fun scopeMatches(task: CacheTaskEntity): Boolean {
        if (wanted == null || !wanted.isKnown) return false
        val have = task.downloadScope()
        // Same stand-in decoding as the device row above.
        return (wanted.identityWorkRef != null &&
            have.identityWorkRef == wanted.identityWorkRef) ||
            (wanted.identityPostId > 0 && have.identityPostId == wanted.identityPostId) ||
            (wanted.identityWorkId > 0 && have.identityWorkId == wanted.identityWorkId)
    }
    val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
    if (handles.isEmpty() && wanted?.isKnown != true && cleanTitle == null) return null
    // Episode guard for every keep state (stricter than the device
    // row, whose FAILED is unguarded): another episode's keep must
    // never paint Retry/Downloaded on this episode's button.
    fun episodeAnswers(task: CacheTaskEntity): Boolean {
        val have = task.downloadScope()
        val season = wanted?.season?.takeIf { it > 0 }
        val episode = wanted?.episode?.takeIf { it > 0 }
        return when {
            season != null && episode != null ->
                have.season == season && have.episode == episode
            season != null -> have.season == season || have.season <= 0
            else -> have.episode <= 0
        }
    }
    val visible = tasks.filter {
        it.priorityEnum != CachePriority.AUTO_PREVIEW && episodeAnswers(it)
    }
    val matched = visible.filter {
        (!it.resourceId.isNullOrBlank() && it.resourceId in handles) || scopeMatches(it)
    }.ifEmpty {
        visible.filter {
            cleanTitle != null && it.title.trim().equals(cleanTitle, ignoreCase = true)
        }
    }
    val rank = mapOf(
        DeviceDownloadState.DOWNLOADING to 0,
        DeviceDownloadState.QUEUED to 1,
        DeviceDownloadState.PAUSED to 2,
        DeviceDownloadState.PARTIAL to 3,
        DeviceDownloadState.FAILED to 4,
        DeviceDownloadState.READY to 5,
    )
    return matched.mapNotNull(::detailDownloadProgressForKeep)
        .minByOrNull { rank[it.state] ?: Int.MAX_VALUE }
}

/**
 * One pill, two ledgers: pick the candidate Detail paints. A
 * moving row wins; a Downloaded row (either ledger) beats a
 * failed/paused duplicate of the same title (Downloads'
 * downloadRowIsDownloaded truth — one finished copy plays even
 * if the other half failed); ties keep the device row, whose
 * local file the tap can play.
 */
fun mergeDetailDownloadCandidates(
    device: DetailDownloadProgress?,
    keep: DetailDownloadProgress?,
): DetailDownloadProgress? {
    if (device == null) return keep
    if (keep == null) return device
    fun rank(state: DeviceDownloadState): Int = when (state) {
        DeviceDownloadState.DOWNLOADING -> 0
        DeviceDownloadState.QUEUED -> 1
        DeviceDownloadState.PAUSED -> 2
        DeviceDownloadState.PARTIAL -> 3
        DeviceDownloadState.FAILED -> 4
        DeviceDownloadState.READY -> 5
    }
    val ready = listOf(device, keep).firstOrNull {
        it.state == DeviceDownloadState.READY
    }
    val other = if (ready === device) keep else device
    if (ready != null && other.state !in setOf(
            DeviceDownloadState.DOWNLOADING, DeviceDownloadState.QUEUED,
        )
    ) return ready
    return if (rank(keep.state) < rank(device.state)) keep else device
}

/**
 * Percent never drops inside one Detail session for the same row
 * (earnvids 98 -> 75 when the HLS total estimate grew). The device
 * repository floors its own rows in-process; the keep ledger has
 * no floor, so the pill floors here too. A byte restart (fewer
 * bytes than last paint) resets honestly; READY is always 100.
 */
fun monotonicDetailPercent(
    last: DetailDownloadProgress?,
    candidate: DetailDownloadProgress?,
): DetailDownloadProgress? {
    if (candidate == null || last == null) return candidate
    if (candidate.id != last.id) return candidate
    if (candidate.state == DeviceDownloadState.READY) return candidate
    if (candidate.bytesDownloaded < last.bytesDownloaded) return candidate
    val floor = last.percent ?: return candidate
    val percent = candidate.percent ?: return candidate
    if (percent >= floor) return candidate
    return candidate.copy(percent = floor, progress = floor / 100f)
}

/**
 * The same ledger rows keyed by handle, for the quality sheet's
 * per-rung rows — one entry per handle this title owns. Unlike
 * [activeDownloadForTitle] a READY row rides along here: a rung
 * already on the device shows its check in the sheet.
 */
fun downloadProgressByHandleFor(
    rows: List<DeviceDownload>,
    handles: Set<String>,
): Map<String, DetailDownloadProgress> {
    if (handles.isEmpty()) return emptyMap()
    val out = LinkedHashMap<String, DetailDownloadProgress>()
    val queued = rows.filter { it.state == DeviceDownloadState.QUEUED }
    for (row in rows) {
        if (row.handle.isBlank() || row.handle !in handles) continue
        out.putIfAbsent(
            row.handle,
            detailDownloadProgressFor(
                row,
                queuePosition = queued.indexOfFirst { it.id == row.id }
                    .takeIf { it >= 0 }?.plus(1),
            ),
        )
    }
    return out
}

/** Waiting truth shared by Detail row/morph/sheet: reason + slot. */
fun detailWaitingLabel(progress: DetailDownloadProgress): String = when {
    progress.isDeferred && progress.queuePosition == 1 ->
        "Waiting for Wi-Fi · next"
    progress.isDeferred && (progress.queuePosition ?: 0) > 1 ->
        "Waiting for Wi-Fi · number ${progress.queuePosition}"
    progress.isDeferred -> "Waiting for Wi-Fi"
    progress.queuePosition == 1 -> "Waiting · next"
    (progress.queuePosition ?: 0) > 1 ->
        "Waiting · number ${progress.queuePosition}"
    else -> "Waiting · slot busy"
}

/** What one tap on the active download does. */
enum class DetailDownloadAction {
    /** A moving download — the tap pauses it. */
    PAUSE,
    /** A paused download — the tap resumes it. */
    RESUME,
    /** A failed or partial download — the tap retries it. */
    RETRY,
    /** A landed file with a local URI — the tap plays it. */
    PLAY_LOCAL,
    /** Nothing to do — the tap falls through to the sheet. */
    NONE,
}

/**
 * The Download button's tap, once a download exists for this title —
 * the same decision the inline row's action button reads, so the two
 * can never disagree. A QUEUED row pauses like a moving one (the
 * repository accepts a pause on QUEUED); a READY row plays only when
 * a local URI exists to play, otherwise the tap falls through to the
 * sheet like any no-download tap.
 */
fun detailDownloadActionFor(
    progress: DetailDownloadProgress?,
    hasLocalUri: Boolean,
): DetailDownloadAction {
    if (progress == null) return DetailDownloadAction.NONE
    return when (progress.state) {
        DeviceDownloadState.DOWNLOADING,
        DeviceDownloadState.QUEUED -> DetailDownloadAction.PAUSE
        // 3714: preparing owns the tap like a moving download —
        // RESUME would re-resolve the unverified row, and NONE
        // would reopen the sheet for a second tap.
        DeviceDownloadState.PAUSED ->
            if (progress.pauseKind == DeviceDownloadPauseKind.PREPARING) {
                DetailDownloadAction.PAUSE
            } else {
                DetailDownloadAction.RESUME
            }
        DeviceDownloadState.FAILED,
        DeviceDownloadState.PARTIAL -> DetailDownloadAction.RETRY
        DeviceDownloadState.READY ->
            if (hasLocalUri) DetailDownloadAction.PLAY_LOCAL else DetailDownloadAction.NONE
    }
}

/** The state word the inline row and the sheet rung paint. */
fun detailDownloadStateLabel(progress: DetailDownloadProgress): String = when (progress.state) {
    DeviceDownloadState.DOWNLOADING ->
        if (progress.finishing) "Finishing…" else "Downloading"
    DeviceDownloadState.QUEUED -> "Waiting"
    DeviceDownloadState.PAUSED ->
        if (progress.pauseKind == DeviceDownloadPauseKind.PREPARING) "Preparing…" else "Paused"
    DeviceDownloadState.FAILED -> "Download stopped"
    DeviceDownloadState.PARTIAL -> "Half saved"
    DeviceDownloadState.READY -> "Downloaded"
}

/**
 * The morphing Download button's short text for one progress state —
 * the percent while it moves (or "Downloading" while the total is
 * still unknown), "Queued" / "Paused" while it waits, "Retry" for a
 * stopped one, "Downloaded" once it lands. Never a label for a state
 * the row cannot be in.
 */
fun downloadMorphTextFor(progress: DetailDownloadProgress): String = when (progress.state) {
    DeviceDownloadState.DOWNLOADING ->
        if (progress.finishing) "Finishing…"
        else progress.percent?.let { "$it%" } ?: "Downloading"
    DeviceDownloadState.QUEUED -> "Waiting"
    DeviceDownloadState.PAUSED ->
        if (progress.pauseKind == DeviceDownloadPauseKind.PREPARING) "Preparing…" else "Paused"
    DeviceDownloadState.FAILED,
    DeviceDownloadState.PARTIAL -> "Retry"
    DeviceDownloadState.READY -> "Downloaded"
}

/**
 * The morphing Download button's spoken name — the rung, the real
 * percent and what the tap does, so TalkBack hears the state the
 * sighted button shows. The idle button keeps its own label; this
 * only ever describes a morph state.
 */
fun downloadMorphDescriptionFor(progress: DetailDownloadProgress): String {
    // 3714: preparing is neither downloading nor pausable.
    if (progress.state == DeviceDownloadState.PAUSED &&
        progress.pauseKind == DeviceDownloadPauseKind.PREPARING
    ) {
        return "Preparing download of ${progress.label}."
    }
        val percent = progress.percent?.let { ", $it percent" }.orEmpty()
    if (progress.finishing) return "Finishing ${progress.label}. Tap to pause."
    // Queued paints "Preparing…" on the pill — TalkBack must say
    // the same, never "Downloading" for a title still waiting.
    if (progress.state == DeviceDownloadState.QUEUED) {
        return "Preparing download of ${progress.label}. Tap to pause."
    }
    return when (detailDownloadActionFor(progress, hasLocalUri = true)) {
        DetailDownloadAction.PAUSE -> "Downloading ${progress.label}$percent. Tap to pause."
        DetailDownloadAction.RESUME -> "Paused ${progress.label}$percent. Tap to resume."
        DetailDownloadAction.RETRY ->
            "Download of ${progress.label} stopped$percent. " +
                (progress.failureReason?.let { "$it " } ?: "") + "Tap to retry."
        DetailDownloadAction.PLAY_LOCAL -> "Downloaded ${progress.label}. Tap to play."
        DetailDownloadAction.NONE -> "Download ${progress.label}."
    }
}

/**
 * The minimum gap between published progress updates — the streaming
 * UX standard (~0.1 s) so the UI never thrashes on chunk ticks. The
 * ledger itself ticks about every 250 ms, so this is a guard against
 * faster bursts, not the usual pace: a percent that changes inside
 * the gap waits for the next tick instead of forcing a frame.
 */
const val DOWNLOAD_PROGRESS_THROTTLE_MS: Long = 100L

/**
 * Whether a fresh per-title progress candidate should reach the UI.
 * Presence changes, row changes and state changes always publish —
 * a download starting, stopping or landing must never wait out a
 * throttle. A percent-only change publishes only once the throttle
 * gap has passed since the last publish; anything else (bytes moving
 * inside one percent, a repeated tick) stays quiet until the next
 * candidate that does qualify — except a total-less download, whose
 * percent is always null: bytes moving is its only progress signal,
 * so it publishes on the same throttle. Pure, so the throttle pins
 * in tests.
 */
fun shouldPublishDownloadProgress(
    last: DetailDownloadProgress?,
    candidate: DetailDownloadProgress?,
    lastPublishMs: Long,
    nowMs: Long,
): Boolean {
    if (last == null && candidate == null) return false
    if ((last == null) != (candidate == null)) return true
    val prev = last!!
    val next = candidate!!
    if (prev.id != next.id) return true
    if (prev.state != next.state) return true
    // PAUSED/PREPARING -> PAUSED/USER is the same state with a
    // different word ("Preparing…" -> "Paused"): without this the
    // Detail pill kept saying Preparing after the pause landed.
    if (prev.pauseKind != next.pauseKind) return true
    if (prev.stalled != next.stalled) return true
    if (prev.failureReason != next.failureReason) return true
    if (prev.percent != next.percent) {
        return nowMs - lastPublishMs >= DOWNLOAD_PROGRESS_THROTTLE_MS
    }
    // 9 Dec 2026 (unknown-size completion, G6): a download with no total
    // has no percent at all — null from the first byte to the last — so
    // the percent branch above can never fire for it, and the Detail row
    // would freeze at the first bytes value for the whole download.
    // Bytes moving IS the progress signal here: publish it on the same
    // throttle as a percent tick. Unchanged bytes still stay quiet.
    if (next.percent == null && prev.bytesDownloaded != next.bytesDownloaded) {
        return nowMs - lastPublishMs >= DOWNLOAD_PROGRESS_THROTTLE_MS
    }
    return false
}

/**
 * The handle a broken-stream report should name: the rung the viewer
 * actually attempted — their picked band when it names a playable
 * rung on this scope's ladder, else the instant-start rung Play
 * would have used. Null when the ladder has no playable rung, so
 * the caller falls back instead of inventing a handle. Pure.
 */
fun reportHandleFor(ladder: LadderForScope, attemptedBand: String?): String? =
    selectedRungFor(ladder, attemptedBand)?.streamId?.takeIf { it.isNotBlank() }
