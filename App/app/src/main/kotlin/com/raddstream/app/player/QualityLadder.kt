package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory
import com.raddstream.app.data.UserRegion
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.LinkClassification
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.ProviderPageLinks
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.conditionalProof
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.recipe.RecipePlan

/**
 * The quality switch and the download card, in one honest shape per rung.
 *
 * The server already collapsed every copy of a print into one winner per band
 * (`Fast_Fetch/tiers.py`), so this file adds no ranking of its own: it turns that
 * verdict into what a row can show — the picture, the approximate size, whether
 * our one player can start it here, and the silent runner-ups to hop to if the
 * first CDN refuses. Site names, hoster names and upstream addresses are not on
 * the wire model, so they cannot reach a composable from here either.
 *
 * WHY IT LIVES IN `player`: this is the app-local VIEW state of a rung — a handle, our own
 * address, and whether this player can present it. The server's own ladder contract
 * (`network/models/QualityLadder.kt`: [OptionGroup], [LadderTier], …) is the single wire owner,
 * and the one function below that crosses the boundary is [LadderTier.toOptionOrNull]. There
 * is deliberately no second copy of either layer and no alias tying them together.
 */
data class QualityOption(
    /** `2160p | 1080p | 720p | 480p | sd | unspecified` — the switch's row key. */
    val band: String,
    /** "4K Ultra HD · HEVC" — the server's own words, quality only. */
    val title: String,
    /** The opaque handle of ours this rung plays by. Blank when the rung has no winner. */
    val streamId: String,
    /** OUR OWN redirector address, null when there is none. */
    val playUrl: String?,
    val sizeBytes: Long?,
    val copySizeBytes: Long? = null,
    val sizeTruth: String? = null,
    /** APK4643: honest estimate range (p25..p90) when sizeBytes
     * is a guide estimate, never for an exact copy size. */
    val sizeEstimateLowBytes: Long? = null,
    val sizeEstimateHighBytes: Long? = null,
    /** Same-band runner-ups, handles only — the silent failover ladder. */
    val backupHandles: List<String>,
    val playsHere: Boolean,
    val resumable: Boolean,
    val copies: Int,
    /** The winning print's stored audio languages. Empty when the print's
     * languages column is empty — the row shows no audio line then. */
    val audioLanguages: List<String> = emptyList(),
    /** The winning print's subtitle languages. Empty = unknown/none claimed. */
    val subtitleLanguages: List<String> = emptyList(),
    /** 18 Dec file truth: FULL proven tracks for this rung's copy +
     * truth flags (manifest_proven / manifest_proven_none / unknown).
     * The CC/audio sheets read these, never title-level guesses. */
    val audioTracks: List<WireTrack> = emptyList(),
    val subtitleTracks: List<WireTrack> = emptyList(),
    val audioTruth: String? = null,
    val subtitleTruth: String? = null,
    /** What the winner copy measurably is: a manifest stream or a direct file.
     * Null when the copy was never probed — the row claims neither. */
    val streamCategory: StreamCategory? = null,
    /**
     * The rung's winner is a page, not a file: it can be opened, never streamed here and never
     * kept. No default on purpose — every construction of a rung has to answer for it, so a page
     * cannot be reclassified as "download only" by a caller that forgot the field.
     */
    val isProviderPage: Boolean,
    /** Client-side decrypt scheme ("aes-ctr") when this rung's bytes are
     * ciphertext the app must decrypt on-device. Null/absent = plain bytes. */
    val decrypt: String? = null,
    /**
     * G1 (9 Dec 2026): the per-URL request headers the server served for
     * this rung's winning copy (`Referer`, `Origin`, `Cookie`, …) — the
     * player sends them verbatim. Empty when the server sent none, which
     * keeps the old behaviour exactly.
     */
    val headers: Map<String, String> = emptyMap(),
    /**
     * Verified-only downloads (Dec 2026): the server's own sanitized
     * filename for this rung, from POST /api/v2/download/prepare — the
     * download uses it verbatim, never rebuilt from the title + label.
     * Null for every ladder-built rung, which never had a verified name;
     * only rungs mapped from a prepare answer carry one.
     */
    val fileName: String? = null,
    /** Recipe-first same copy: phone mints at download start/resume. */
    val recipePlan: RecipePlan? = null,
    /** Server protocol truth for this copy (hls/progressive/dash). */
    val protocol: String? = null,
    /** 3856: host label the ladder wire named for this copy, if any. */
    val hostLabel: String? = null,
    /** Phase C copy identity: server copy/link id for THIS primary copy.
     * Null = server did not name it; never borrowed from a twin. */
    val copyId: Long? = null,
    /** Recipe that mints this primary copy, when named. */
    val recipeId: String? = null,
    /** Winner-handle truth only. Null = legacy, playsHere was claim. */
    val winnerPlayable: Boolean? = null,
    /**
     * Probe-measured MIME for this copy (`application/dash+xml`,
     * `application/vnd.apple.mpegurl`, `video/mp4`, …), preserved
     * beside [protocol] through ladder → rung → bundle. Null only
     * when neither the wire nor the resolved protocol names one;
     * a DASH rung must never arrive downstream as a bare handle
     * whose shape the next door has to guess (it guessed HLS /
     * progressive, and download preflight then said canSave).
     */
    val mimeType: String? = null,
    // Winner copy is proven dead/expired/blocked. A dead winner
    // is never playable, whatever playsHere/winnerPlayable claim;
    // a live recipe/backup is a different copy and must be
    // promoted as primary, not borrowed by the dead rung.
    val winnerDead: Boolean = false,
    // Conditional/unproven download proof for THIS primary copy
    // (tier/link or prepare quality truth). A saver may still
    // exist through recipes; preflight ORs this with the recipe
    // verdict, Auto prefers a non-conditional copy, and the
    // sheet labels it Unverified. False = proven or unknown.
    val downloadConditional: Boolean = false,
) {
    // Only aes-ctr is a decrypt scheme this app can run. Any
    // other non-blank scheme is ciphertext we cannot open:
    // decrypt-failed, never playable or saveable as plain bytes.
    val decryptSupported: Boolean
        get() = decrypt.isNullOrBlank() ||
            decrypt.trim().lowercase() == "aes-ctr"

    /** A rung you can only keep: the card says it out loud instead of failing quietly. */
    val downloadOnly: Boolean get() = !hasPlayableCopy && !isProviderPage

    /**
     * One classification owner (27 Dec 2026): a recipe-only rung may
     * carry no winner/stream handle yet still be a real copy — the
     * phone mints it from [recipePlan]. Every Play/Download gate
     * that asked only `streamId.isNotBlank()` called such a copy
     * "Nothing playable / Nothing to download" while the sheet
     * showed its band. Download-only recipes are the mirror truth:
     * they can be kept, never claimed playable.
     */
    val hasRecipeCopy: Boolean
        get() = recipePlan?.recipes.orEmpty().filterNotNull()
            .any { recipeUsable(it) }
    val hasPlayableRecipeCopy: Boolean
        get() = recipePlan?.recipes.orEmpty().filterNotNull().any {
            it.downloadOnly != true && recipeUsable(it)
        }
    val recipePlayable: Boolean get() = hasPlayableRecipeCopy
    val winnerHandlePlayable: Boolean
        get() = !isProviderPage && !winnerDead && decryptSupported &&
            (winnerPlayable ?: playsHere) &&
            streamId.isNotBlank() && !streamId.startsWith("recipe-")
    val hasPlayableCopy: Boolean
        get() = !isProviderPage && (winnerHandlePlayable || recipePlayable)
    val hasDownloadCopy: Boolean
        get() = !isProviderPage && (hasRecipeCopy ||
            (streamId.isNotBlank() && !winnerDead && decryptSupported))

    /**
     * Local staging/download identity for a recipe-only rung.
     * Never sent as a server handle: Play stages the recipe plan
     * under it and Download mints from the plan; a rung with no
     * copy at all stays blank and honestly dead.
     */
    val effectiveHandle: String
        get() = streamId.ifBlank {
            if (!hasRecipeCopy) "" else "recipe-" + (
                copyId?.toString() ?: recipeId
                    ?: recipePlan?.recommendedRecipe()?.recipeId
                    ?: band.trim().lowercase().ifBlank { "copy" }
                )
        }

    /**
     * Netflix-style size hint, "≈ 1.4 GB"; null when the server never measured a size.
     * Session 121 (P-8): also null when the probe measured something implausibly small
     * for a video file (a redirect or landing page, not the file — a 3.05 GB film once
     * arrived as 513 bytes and rendered as "≈ 513 B"). A real video is never under 1 MB.
     */
    // 24 Dec APK4634: unknown_or_estimate with a size present IS
    // the labelled estimate (band-guide/bitrate) riding sizeBytes;
    // returning null hid every such size ("Size shown while
    // saving" on Dhurandhar/Stranger S3). Approx paint is the
    // caller's job; no size at all still reads unknown.
    /**
     * Lane B honest per-band size: a copy_exact_not_per_band size is
     * the whole copy (often every quality in one file), so pricing
     * a 480p pick with it read as a huge 480p download. Per-band
     * rows/footers omit it; [sizeLine] still names it Copy size.
     * Unknown/implausible sizes omit too. Pure.
     */
    val honestPerBandSizeBytes: Long? get() =
        if (sizeTruth == "copy_exact_not_per_band") {
            null
        } else {
            sizeBytes?.takeIf { it >= 1_000_000 }
        }

    val sizeLine: String? get() = when (sizeTruth) {
        "copy_exact_not_per_band" ->
            plausibleSizeLine(copySizeBytes ?: sizeBytes)?.let { "Copy size $it" }
        else -> plausibleSizeLine(sizeBytes)?.let { point ->
            // Range only when it is real and wide enough to matter;
            // a tight measured range reads as the point alone.
            val low = sizeEstimateLowBytes?.takeIf { it >= 1_000_000 }
            val high = sizeEstimateHighBytes?.takeIf { it >= 1_000_000 }
            val size = sizeBytes ?: 0L
            val approx = sizeTruth?.contains("estimate") == true ||
                sizeTruth == "unknown_or_estimate" ||
                (low != null && high != null && low < high)
            val labelled = if (approx) "≈ $point" else point
            if (low != null && high != null && low < size && size < high &&
                high > low * 13 / 10
            ) {
                "$labelled (${formatBytes(low)}–${formatBytes(high)})"
            } else {
                labelled
            }
        }
    }

    /** The row's sentence: size (or honest unknown), then what the app can do. */
    /** Host of this copy when the server named one (recipe first, then
     *  the ladder wire label); null = unknown, never guessed from a URL. */
    val hostName: String? get() = recipePlan?.hostName()
        ?: com.raddstream.app.player.recipe.RecipePlan.cleanHostName(hostLabel)
    val effectiveHostName: String? get() = hostName

    /** 3864: EVERY host that can serve this band, rank order. */
    val hostNames: List<String>
        get() = (recipePlan?.allHostNames().orEmpty() +
            listOfNotNull(com.raddstream.app.player.recipe.RecipePlan.cleanHostName(hostLabel)))
            .distinct()

    val detailLine: String
        get() = listOfNotNull(
            sizeLine?.let { if (it.startsWith("Copy size") || it.startsWith("≈")) it else "≈ $it" },
            when {
                hasPlayableCopy -> PLAYABLE_HERE
                isProviderPage -> PROVIDER_PAGE_ONLY
                else -> KEEPS_ONLY
            },
        ).joinToString(" · ")

    companion object {
        // "Plays here" has exactly ONE owner — PLAYABLE_HERE, in this package's
        // LinkKindClassifier.kt — so a rung row and a detail-screen link can never say two
        // different things about the same presentation.
        const val KEEPS_ONLY = "Download only"

        /**
         * Human sizes, one place, so the card and the download list
         * never disagree. 3856: decimal everywhere (was binary here,
         * decimal in Downloads — same copy read 756 MB in one place
         * and 793 MB in another).
         */
        fun formatBytes(bytes: Long): String = when {
            // Rounding boundaries, not unit boundaries: 999,600,000
            // bytes read "1000 MB" beside a "1.0 GB" total for the
            // same file. Promote once the rounded value would cross.
            bytes >= 999_950_000_000L -> "%.1f TB".format(java.util.Locale.US, bytes / 1_000_000_000_000.0)
            bytes >= 999_500_000L -> "%.1f GB".format(java.util.Locale.US, bytes / 1_000_000_000.0)
            bytes >= 999_500L -> "%.0f MB".format(java.util.Locale.US, bytes / 1_000_000.0)
            bytes >= 1_000L -> "%.0f KB".format(java.util.Locale.US, bytes / 1_000.0)
            else -> "$bytes B"
        }

        /**
         * Frame-audit D1/D2 (29 Nov 2026): the same ≥1 MB plausibility
         * floor as [QualityOption.sizeLine], for a bare size the resolve
         * named rather than a rung — the download-start snackbar used to
         * print "Downloading 720p HD · 513 B" from a 513-byte resolve
         * answer. An implausible size renders as no size at all, never
         * as a wrong number.
         */
        fun plausibleSizeLine(sizeBytes: Long?): String? =
            sizeBytes?.takeIf { it >= 1_000_000 }?.let { formatBytes(it) }
    }
}

/**
 * What a rung's winner copy measurably is — a manifest stream or a direct file —
 * named by the container the probe actually measured. Null is a real answer: the
 * copy was never probed, so the row claims neither shape rather than a guessed one.
 */
data class StreamCategory(val kind: Kind, val container: String) {
    enum class Kind { INSTANT_STREAM, DIRECT_FILE }

    /** "Instant Stream · M3U8" / "Direct File · MP4" — the row's own words. */
    val label: String
        get() = when (kind) {
            Kind.INSTANT_STREAM -> "Starts fast"
            Kind.DIRECT_FILE -> "File copy"
        }
}

/**
 * The stream category of one winner copy, from the probe-measured MIME the
 * server publishes on the ladder link — never from a host name or a guessed
 * speed. A manifest MIME outranks everything (the same rule
 * [ManifestProtocolTest] pins for playback); a video file MIME names its
 * container; anything else — an HTML page, an audio file, no measurement at
 * all — yields null, and the row shows no category.
 */
fun streamCategoryFor(mimeType: String?, playUrl: String?): StreamCategory? {
    if (LinkClassification.isHls(mimeType, playUrl)) {
        return StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "M3U8")
    }
    if (LinkClassification.isDash(mimeType, playUrl)) {
        return StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "DASH")
    }
    val mime = mimeType?.trim()?.lowercase().orEmpty()
    val container = FILE_MIME_CONTAINERS.entries.firstOrNull { (marker, _) -> marker in mime }?.value
        ?: return null
    return StreamCategory(StreamCategory.Kind.DIRECT_FILE, container)
}

/**
 * The one ladder protocol verdict, from every word the wire
 * carries — the same precedence [PlaybackInfo] applies to a
 * bundle rendition, so a copy cannot be DASH in the bundle and
 * HLS/progressive on the ladder (or the reverse): an explicit
 * adaptive protocol wins every conflict; a measured manifest
 * MIME outranks a progressive word; a manifest kind/container
 * word (`dash`, `mpd`, `manifest`, …) outranks progressive;
 * the address PATH is last and query tokens never count.
 * Returns the normalised word (`hls` | `dash` | `progressive`)
 * or null when nothing proved a shape — unknown stays unknown,
 * never a guessed progressive. Pure.
 */
// Kind vocabulary is not shape proof: direct/resolve/download
// name how a handle is served, and a direct handle can land on
// HLS, DASH or a file. Only shape words (manifest aliases,
// container/file words, measured MIME) may name a protocol;
// anything else stays unknown, never synthetic progressive.
internal fun ladderShapeWord(raw: String?): String? {
    val word = raw?.trim()?.lowercase()?.substringBefore(';')?.trim()
        ?.removePrefix(".")?.replace('-', '_')?.replace(' ', '_')
    if (word.isNullOrEmpty()) return null
    if (word in setOf(
            "direct", "resolve", "download", "external", "embed",
            "html", "page", "unknown", "none", "auto",
        )
    ) return null
    return WireRecipe.normalizeProtocol(raw)
}

// Backup compatibility where data exists: a silent hop must
// stay on the same shape and a shared proven audio language.
// Unknown on either side is not proven-wrong and stays
// compatible; proven mismatch is a different copy, not a backup.
internal fun backupShapeCompatible(
    primaryProtocol: String?,
    candidateProtocol: String?,
    primaryAudio: List<String>,
    candidateAudio: List<String>,
): Boolean {
    val a = ladderShapeWord(primaryProtocol)
    val b = ladderShapeWord(candidateProtocol)
    if (a != null && b != null && a != b) return false
    fun codes(raw: List<String>): Set<String> = raw
        .mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }
        .filter { it.isNotBlank() && it != "und" && it != "unknown" }
        .toSet()
    val wanted = codes(primaryAudio)
    val carried = codes(candidateAudio)
    return wanted.isEmpty() || carried.isEmpty() ||
        carried.any { it in wanted }
}

internal fun QualityOption.backupCompatibleWith(other: QualityOption): Boolean =
    backupShapeCompatible(
        ladderProtocolFor(protocol, mimeType),
        ladderProtocolFor(other.protocol, other.mimeType),
        audioLanguages.ifEmpty { audioTracks.mapNotNull { it.language } },
        other.audioLanguages.ifEmpty {
            other.audioTracks.mapNotNull { it.language }
        },
    )

// A recipe that is disabled or proven dead cannot mint, so it
// is not a playable/downloadable copy by itself.
internal fun recipeUsable(recipe: WireRecipe): Boolean =
    recipe.enabled != false &&
        recipe.servingStatus?.trim()?.lowercase() !in
            setOf("dead", "expired", "unavailable", "blocked")

fun ladderProtocolFor(
    protocol: String?,
    mimeType: String?,
    kind: String? = null,
    playUrl: String? = null,
): String? {
    val proto = ladderShapeWord(protocol)
    if (proto == "hls" || proto == "dash") return proto
    val mime = ladderShapeWord(mimeType)
    if (mime == "hls" || mime == "dash") return mime
    val kindWord = ladderShapeWord(kind)
    if (kindWord == "hls" || kindWord == "dash") return kindWord
    if (proto == "progressive") return proto
    if (mime == "progressive") return mime
    if (kindWord == "progressive") return kindWord
    val path = playUrl?.trim()?.lowercase()
        ?.substringBefore('#')?.substringBefore('?').orEmpty()
    return when {
        path.endsWith(".m3u8") || path.endsWith("/master.txt") ||
            path.endsWith("/playlist.txt") -> "hls"
        path.endsWith(".mpd") -> "dash"
        else -> null
    }
}

/**
 * The MIME that rides beside a resolved [ladderProtocolFor]
 * verdict. A served MIME that agrees with the verdict is
 * preserved verbatim; an adaptive verdict with no (or a
 * contradicting) served MIME names its canonical manifest
 * MIME, so `protocol=dash` always travels with
 * `application/dash+xml` and `protocol=hls` with the mpegurl
 * MIME instead of a file MIME the next door would believe.
 * Progressive/unknown keeps the served MIME exactly. Pure.
 */
fun ladderMimeFor(protocol: String?, mimeType: String?): String? {
    val served = mimeType?.trim()?.takeIf { it.isNotEmpty() }
    return when (WireRecipe.normalizeProtocol(protocol)) {
        "dash" -> if (WireRecipe.normalizeProtocol(served) == "dash") {
            served
        } else {
            "application/dash+xml"
        }
        "hls" -> if (WireRecipe.normalizeProtocol(served) == "hls") {
            served
        } else {
            "application/vnd.apple.mpegurl"
        }
        else -> served
    }
}

/** Probe-measured video file MIME → the container the row may name. */
private val FILE_MIME_CONTAINERS = mapOf(
    "video/mp4" to "MP4",
    "video/x-matroska" to "MKV",
    "video/matroska" to "MKV",
    "video/webm" to "WebM",
    "video/quicktime" to "MOV",
    "video/x-msvideo" to "AVI",
    "video/mpeg" to "MPG",
    "video/mp2t" to "TS",
    "video/x-m4v" to "M4V",
    "video/3gpp" to "3GP",
    "video/ogg" to "OGV",
)

/**
 * Data cost per hour of watching, from the plan §1.7 guide (approximate,
 * codec-dependent — a HEVC 1080p costs less than an AVC one, so these are the
 * guide's own numbers, never a measurement of this print). A separate pure
 * band → cost mapping on purpose: it is NOT derived from `sizeBytes`, because a
 * file's size says how big its download is, not how fast an hour of it plays.
 *
 * The plan's own example ("High ≈ 1.5 GB/hour") is the 720p rung — the free cap —
 * not 1080p, which the same §1.7 guide prices at ~3 GB/hour. Unknown or unbanded
 * rungs show no cost rather than a guessed one.
 */
fun qualityCostPerHour(band: String): String? = when (band.trim().lowercase()) {
    "2160p" -> "≈ 7–11 GB/hour"
    "1080p" -> "≈ 3 GB/hour"
    "720p" -> "≈ 1.5 GB/hour"
    "480p" -> "≈ 700 MB/hour"
    "sd" -> "≈ 300 MB/hour"
    else -> null
}

/**
 * The audio languages a region leads with. Only DESI_DUBS orders anything
 * today — Hindi and Urdu, the same pair the release selector already uses
 * to lead its prints — so every other region gets an empty set and the
 * ladder keeps its server order.
 *
 * Audit #32: the quality rows lead with the viewer's own audio, and the
 * lead row is labelled "your pick" on the card.
 */
fun preferredAudioLanguages(region: String?): Set<String> =
    if (UserRegion.normalize(region) == UserRegion.DESI_DUBS) setOf("Hindi", "Urdu") else emptySet()

/** True when this rung's winner carries one of the preferred languages. */
fun carriesPreferredAudio(option: QualityOption, preferred: Set<String>): Boolean {
    if (preferred.isEmpty()) return false
    // Lane4: server proof spells Hindi as Hindi/hi/hin; exact-name-only
    // matching hid proven Hindi/Urdu copies from the preferred lead.
    val wanted = preferred.mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }.toSet()
    val carried = (option.audioLanguages + option.audioTracks.mapNotNull { it.language })
        .mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }
    return carried.any { it in wanted }
}

/**
 * Display order only: preferred-audio rows lead, the rest keep their old
 * order (stable sort). The ladder itself is NOT reordered — Auto still
 * starts at the best picture — only the card the viewer reads is.
 */
fun preferredAudioFirst(options: List<QualityOption>, preferred: Set<String>): List<QualityOption> =
    if (preferred.isEmpty()) options
    else options.sortedWith(compareByDescending { carriesPreferredAudio(it, preferred) })

/**
 * The rung's named height in pixels: 2160/1080/720/480, sd ≈ 480,
 * anything else 0. The label is a claim, not a measurement — see
 * [isMislabeled].
 */
fun bandHeight(band: String): Int = when (band.trim().lowercase()) {
    "full hd", "fhd" -> 1080
    "hd" -> 720
    "sd" -> 480
    // Compound bands ("720p Hindi", "1080p HDR") carry their height as
    // a token; the policy parser owns that extraction.
    else -> PlayerAuditPolicy.bandHeight(band) ?: 0
}

/**
 * APK4423 first-tap arm truth: the band Auto arms/paints on load.
 * The landed bundle handle is the server winner (often 1080p) — it
 * must never outrank the capped staged plan on an Auto first tap,
 * or the director arms 1080, autoStartBundle sees director==landed,
 * never swaps down, and the pill paints AUTO 1080P over a black
 * first frame. A failover landing at/below the ceiling stands
 * (3777), a manual/explicit band is exact, and a sole above-ceiling
 * copy still plays honestly labelled.
 */
fun autoArmStartBand(
    landedBand: String?,
    planStartBand: String?,
    auto: Boolean,
    explicitStart: Boolean,
    rungBands: List<String>,
): String? {
    val ceiling = LadderForScope.AUTO_FIRST_FRAME_CEILING
    val bestAllowed = rungBands
        .filter { bandHeight(it) in 1..ceiling }
        .maxByOrNull { bandHeight(it) }
    if (auto && !explicitStart && bestAllowed != null) {
        val landedHeight = bandHeight(landedBand.orEmpty())
        if (landedHeight > ceiling) {
            val planned = planStartBand?.takeIf {
                bandHeight(it) in 1..ceiling
            }
            return planned ?: bestAllowed
        }
        if (landedBand == null) {
            val plannedHeight = bandHeight(planStartBand.orEmpty())
            if (plannedHeight > ceiling) return bestAllowed
        }
    }
    return landedBand ?: planStartBand
}

/**
 * True when this rung's measured file contradicts its label against
 * another rung of the SAME ladder. The ladder carries no measured
 * height on the wire — only the probe-measured `sizeBytes` — but for
 * one title the sizes must grow with the label: a 2160p file cannot be
 * smaller than the same title's 720p file. Doraemon (3 Dec 2026): the
 * 2160p rung's file is actually 480p, and Auto burned the whole
 * fifty-second watchdog on it before trying the known-good 720p.
 * A rung with no measured size cannot be judged and is never flagged.
 */
fun isMislabeled(option: QualityOption, options: List<QualityOption>): Boolean {
    val size = option.sizeBytes ?: return false
    val height = bandHeight(option.band)
    if (height <= 0) return false
    return options.any { other ->
        other !== option && other.sizeBytes != null &&
            bandHeight(other.band) in 1..<height && other.sizeBytes!! > size
    }
}

/**
 * Auto's start order: the server order, except a mislabeled rung sorts
 * below the rung its size contradicts (a 2160p file smaller than the
 * same title's 720p file is a 480p file wearing the wrong label, and
 * Auto must not start on it). Stable — consistent rungs keep their
 * server order, and a rung with no measured size is never moved.
 * The ladder itself is NOT reordered: only Auto's pick reads this order.
 */
fun autoStartOrder(options: List<QualityOption>): List<QualityOption> {
    if (options.size < 2) return options
    val effectiveHeight = options.map { bandHeight(it.band) }.toMutableList()
    for (i in options.indices) {
        val size = options[i].sizeBytes ?: continue
        for (j in options.indices) {
            if (i == j) continue
            val otherSize = options[j].sizeBytes ?: continue
            // i claims a higher rung than j but its file is smaller: i is
            // the lie — it sorts just below the rung it contradicts.
            if (effectiveHeight[i] > effectiveHeight[j] && size < otherSize) {
                effectiveHeight[i] = (effectiveHeight[j] - 1).coerceAtLeast(0)
            }
        }
    }
    return options.mapIndexed { index, option -> option to effectiveHeight[index] }
        .sortedWith(compareByDescending { it.second })
        .map { it.first }
}

/** Everything the detail screen needs from one scope's ladder. */
data class LadderForScope(
    val options: List<QualityOption>,
    /** The rung `Auto` starts at, or null when nothing in this scope plays. */
    val autoBand: String?,
    /** Rungs that exist but cannot be presented here — the card keeps them visible. */
    val downloadOnlyBands: List<String>,
) {
    val isEmpty: Boolean get() = options.isEmpty()

    /**
     * Auto's row, or the best rung available when the server named no playable one.
     *
     * The server pointer stands — unless the rung it names is mislabeled
     * (see [isMislabeled]): a 2160p pointer to a file smaller than the
     * same title's 720p file is a lie, not the best, and Auto starts at
     * the first trusted playable rung instead. When the server named no
     * pointer (the gate nulled it), Auto starts at the first trusted
     * playable rung — which is the first playable rung on a consistent
     * ladder, so the old fallback is unchanged there.
     */
    val autoOption: QualityOption?
        get() {
            val pointed = options.firstOrNull { it.band == autoBand }
            val candidate = when {
                pointed != null && isMislabeled(pointed, options) ->
                    autoStartOrder(options).firstOrNull { it.hasPlayableCopy } ?: pointed
                pointed != null -> pointed
                else -> autoStartOrder(options).firstOrNull { it.hasPlayableCopy }
                    ?: options.firstOrNull()
            } ?: return null
            // APK4411 device proof: Auto first click went 1080P black 0:00
            // (Stranger Things S1E1) while manual 480p played. Auto must
            // first-frame at <=720 whenever a playable <=720 rung exists,
            // for premium too; >720 stays manual / honest fallback only
            // when nothing <=720 plays. Unknown band (height 0) still plays.
            if (bandHeight(candidate.band) > AUTO_FIRST_FRAME_CEILING) {
                // Unknown-band playable copy also beats a >720 first
                // frame (unknown quality must play, never black 1080
                // while an unlabelled copy could start).
                autoStartOrder(options).firstOrNull {
                    it.hasPlayableCopy && bandHeight(it.band) in 1..AUTO_FIRST_FRAME_CEILING
                }?.let { return it }
                autoStartOrder(options).firstOrNull {
                    it.hasPlayableCopy && bandHeight(it.band) == 0
                }?.let { return it }
            }
            if (!candidate.hasPlayableCopy) {
                // Fallback lane: the playable fallback obeys the
                // same 720 ceiling — a download-only 720 pointer
                // beside playable 2160+480 must not seed Auto 2160.
                autoStartOrder(options).firstOrNull {
                    it.hasPlayableCopy && bandHeight(it.band) in 1..AUTO_FIRST_FRAME_CEILING
                }?.let { return it }
                autoStartOrder(options).firstOrNull {
                    it.hasPlayableCopy && bandHeight(it.band) == 0
                }?.let { return it }
                autoStartOrder(options).firstOrNull { it.hasPlayableCopy }
                    ?.let { return it }
            }
            return candidate
        }

    /**
     * The band the "Auto" pill and the Auto selection mark — even when the server's auto
     * pointer is gone. [VipQualityGate.gate] nulls [autoBand] when it gates the server's
     * auto rung out (Salaar, free user: the server points at 2160p, the gate keeps 720p),
     * but [autoOption] already falls back to the first playable rung, so the effective
     * auto band is its band. The gate's nulling is NOT changed here: other code depends
     * on [autoBand] being null when gated.
     */
    val effectiveAutoBand: String? get() = autoOption?.band

    fun optionFor(band: String?): QualityOption? =
        if (band == null || band == AUTO) autoOption
        // Category match, never exact spelling: a 720p pick on a
        // ladder serving "HD"/"692p" is that rung, not a miss that
        // silently falls back to Auto/first-tap.
        else options.firstOrNull { QualityCategory.sameCategory(it.band, band) }

    /**
     * The handle the player is told: Auto resolves to the server's best playable rung, and a
     * remembered band that this scope no longer offers resolves to Auto rather than to nothing
     * — a stale preference must never strand the viewer without a link.
     */
    fun resolvedFor(band: String?): QualityOption? = optionFor(band) ?: autoOption

    companion object {
        const val AUTO = "auto"
        const val AUTO_FIRST_FRAME_CEILING = 720
        val EMPTY = LadderForScope(emptyList(), null, emptyList())
    }
}

object QualityLadder {

    /**
     * The ladder for one season/episode scope. A movie's ledger columns are both
     * null, so a null query matches exactly the group whose keys are null — matching
     * on the served TEXT, never re-parsing a title, because a scraper's sentence is
     * not a scope. When a series has no group for the requested episode we show
     * nothing rather than another episode's links.
     */
    fun forScope(groups: List<OptionGroup>, season: String?, episode: String?): LadderForScope {
        if (groups.isEmpty()) return LadderForScope.EMPTY
        val wanted = groups.firstOrNull { group ->
            scopeOf(group.season) == scopeOf(season) && scopeOf(group.episode) == scopeOf(episode)
        } ?: return LadderForScope.EMPTY
        return from(wanted)
    }

    /** A scope key of our own making: trimmed, blank-as-null, case-folded. */
    private fun scopeOf(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()

    /**
     * The same lookup for the detail screen, which counts seasons and episodes rather than
     * holding the ledger's text. The scope columns are stamped by our own importers in a
     * `S01`/`E05` shape, so reading the digits back is a key lookup on a column we own — not
     * a parse of a scraper's sentence. A group whose season column is empty matches any
     * season, because a site that never recorded seasons has exactly one.
     */
    fun forNumberedScope(
        groups: List<OptionGroup>,
        season: Int?,
        episode: Int?,
    ): LadderForScope {
        if (groups.isEmpty()) return LadderForScope.EMPTY
        val wanted = groups.firstOrNull { group ->
            val groupSeason = digitsOf(group.season)
            (groupSeason == null || groupSeason == season) && digitsOf(group.episode) == episode
        } ?: return if (season == null && episode == null && groups.size == 1) {
            from(groups.first())
        } else {
            LadderForScope.EMPTY
        }
        return from(wanted)
    }

    private fun digitsOf(value: String?): Int? =
        value?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() }?.toIntOrNull()

    fun from(group: OptionGroup): LadderForScope = LadderForScope(
        // One row per band: duplicate tiers for one band painted
        // duplicate quality rows. The first tier wins; later same-band
        // winners ride along as runner-ups instead of vanishing.
        options = dedupeBands(group.tiers.mapNotNull { it.toOptionOrNull() }),
        autoBand = group.auto?.band?.takeIf { it.isNotBlank() },
        downloadOnlyBands = group.downloadOnlyBands,
    )

    internal fun dedupeBands(options: List<QualityOption>): List<QualityOption> {
        val byBand = LinkedHashMap<String, QualityOption>()
        for (option in options) {
            // Category key: 540p and 480p are one 480 class row.
            val key = QualityCategory.labelOf(option.band) ?: option.band.trim().lowercase()
            val existing = byBand[key]
            if (existing == null) {
                byBand[key] = option
            } else {
                // Core identity fix: playable truth and primary copy
                // must come from the same copy. A download-only first
                // twin must never bury a later playing twin as backup.
                val primary = if (!existing.hasPlayableCopy && option.hasPlayableCopy) option else existing
                val other = if (primary === option) existing else option
                // Same band is not enough: a proven different
                // shape or disjoint proven audio is a different
                // copy. It is neither a silent backup nor a
                // recipe donor for this rung.
                val compatible = primary.backupCompatibleWith(other)
                val backups = if (!compatible) {
                    primary.backupHandles.distinct()
                        .filter { it.isNotBlank() && it != primary.streamId }
                } else {
                    (primary.backupHandles + other.streamId + other.backupHandles)
                        .distinct().filter { it.isNotBlank() && it != primary.streamId }
                }
                byBand[key] = primary.copy(
                    backupHandles = backups,
                    copies = maxOf(primary.copies, 1 + backups.size),
                    // Phase C twin truth: size/host/protocol/tracks/headers
                    // belong to the primary copy only. Unknown stays
                    // unknown; a twin is fallback, never a donor.
                    // Same-band twins are other HOSTS — merge their
                    // recipes as fallback, never keep only first plan.
                    recipePlan = if (!compatible) {
                        primary.recipePlan
                    } else {
                        primary.recipePlan?.mergedWith(other.recipePlan)
                            ?: other.recipePlan
                    },
                )
            }
        }
        return byBand.values.toList()
    }

    /**
     * Detail review (Nov 2026, P0): the rung's painted title — a clean
     * tier name, never the server's raw codec label. The server's rung
     * labels carry codec words ("HD · X264", "Full HD · X264",
     * "4K Ultra HD · HEVC") that read as download-file names, not quality
     * tiers, and the same band can arrive under different spellings. The
     * band is the row key, so it names the tier; a band the app does not
     * know is resolved from the label's resolution words; a label with no
     * resolution in it is passed through verbatim — the fallback, never an
     * invention. The painted titles still carry the resolution words the
     * quality gate reads (`isPremiumLabel`: "4k", "1080", "720"), so no
     * rung changes its VIP verdict. Pure so RungTitleSanitizerTest pins
     * the vectors.
     */
    internal fun sanitizeRungTitle(band: String, title: String): String =
        when (band.trim().lowercase()) {
            "2160p", "4k", "uhd" -> "4K Ultra HD"
            "1080p", "fullhd", "fhd" -> "1080p Full HD"
            "720p", "hd" -> "720p HD"
            "480p" -> "480p"
            "sd" -> "SD"
            // No-quality copy: honest unknown, never a guessed tier
            // and never hidden — it still plays as fallback.
            "", "unknown", "unspecified", "none", "auto" ->
                titleFromLabel(title) ?: title.trim()
                    .ifBlank { "Quality unknown" }
            // Any other readable band (240p/360p/540p/144p/692p...)
            // titles itself by category. The label is a pointer to
            // the copy's top tier, never this rung: a 240p rung in a
            // 1080p copy painted "1080p Full HD" beside the 240p
            // size, and the download card lied about the pick.
            else -> when (QualityCategory.labelOf(band)) {
                "2160p" -> "4K Ultra HD"
                "1080p" -> "1080p Full HD"
                "720p" -> "720p HD"
                "480p" -> "480p"
                "360p" -> "360p"
                "240p" -> "240p"
                "144p" -> "144p"
                "1440p" -> "1440p"
                else -> titleFromLabel(title) ?: title.trim()
                    .ifBlank { "Quality unknown" }
            }
        }

    /** Resolution words in a raw server label, or null when the label names no resolution. */
    private fun titleFromLabel(title: String): String? {
        val lower = title.lowercase()
        return when {
            "2160" in lower || "4k" in lower || "ultra hd" in lower -> "4K Ultra HD"
            "1080" in lower || "full hd" in lower -> "1080p Full HD"
            "720" in lower -> "720p HD"
            "480" in lower -> "480p"
            else -> null
        }
    }

    /**
     * One rung → one row. A rung with no winner is skipped: the server folded every
     * copy of the print into that winner, so an empty rung means the band exists in
     * no copy at all and there is nothing honest to offer.
     */
    private fun LadderTier.toOptionOrNull(): QualityOption? {
        // Minimal stream-only rung: recipes alone can play even
        // with no winner link / stream_id / quality / size /
        // tracks. Drop the rung only when there is truly nothing
        // to play or keep.
        val winner = link
        val tierRecipes = recipes.orEmpty().filterNotNull()
        val winnerRecipes = winner?.recipes.orEmpty().filterNotNull()
        if (winner == null && tierRecipes.isEmpty()) return null
        val id = winner?.streamId?.trim().orEmpty()
        if (id.isEmpty() && tierRecipes.isEmpty() && winnerRecipes.isEmpty()) {
            return null
        }
        val effectiveBand = band.trim().ifBlank { "unknown" }
        // Protocol + MIME truth, resolved ONCE here: tier word,
        // winner word, measured MIME, kind/container and address
        // path through the one precedence (ladderProtocolFor).
        // Before this the rung carried only the raw tier protocol
        // and no MIME at all, so a DASH winner (mime/kind proof,
        // tier protocol absent or progressive) collapsed to
        // HLS/progressive downstream and download preflight —
        // which can only refuse what it can see — said canSave.
        val servedMime = mimeType ?: winner?.mimeType
        val protocolWord = listOf(protocol, winner?.protocol)
            .firstOrNull {
                WireRecipe.normalizeProtocol(it) == "hls" ||
                    WireRecipe.normalizeProtocol(it) == "dash"
            } ?: protocol ?: winner?.protocol
        val kindWord = listOf(winner?.kind, container)
            .firstOrNull {
                WireRecipe.normalizeProtocol(it) == "hls" ||
                    WireRecipe.normalizeProtocol(it) == "dash"
            } ?: winner?.kind ?: container
        val resolvedProtocol = ladderProtocolFor(
            protocolWord, servedMime, kindWord, winner?.bestUrl,
        )
        val resolvedMime = ladderMimeFor(resolvedProtocol, servedMime)
        // Dead/decrypt truth for the winner record itself.
        val winnerDead = winner?.isDead == true ||
            listOf(servingStatus, linkStatus).any {
                it?.trim()?.lowercase() in
                    setOf("dead", "expired", "unavailable", "blocked")
            }
        val decryptWord = winner?.decrypt?.trim()?.lowercase()
        val decryptSupported = decryptWord.isNullOrEmpty() ||
            decryptWord == "aes-ctr"
        val rungAudio = audioLanguages.orEmpty().ifEmpty {
            audioTracks.orEmpty().mapNotNull { it.language }.distinct()
        }
        // Recipe plan identity: only usable recipes whose proven
        // audio can serve this rung ride the plan. A proven
        // wrong-language recipe is a different copy, not a backup.
        val keptRecipes = (tierRecipes + winnerRecipes)
            .filter { recipeUsable(it) }
            .filter { recipe ->
                val recipeAudio = recipe.audioLanguages.orEmpty() +
                    recipe.audioTracks.orEmpty().mapNotNull { it.language } +
                    recipe.qualityOptions.orEmpty().filterNotNull()
                        .flatMap { it.audioLanguages.orEmpty() }
                backupShapeCompatible(null, null, rungAudio, recipeAudio)
            }
            .distinctBy {
                com.raddstream.app.player.recipe.RecipePlan
                    .recipeIdentityKey(it)
            }
        val keptRecipeIds = keptRecipes.mapNotNull {
            it.recipeId?.takeIf { id -> id.isNotBlank() }
        }.toSet()
        // Recommended identity must be a recipe in this plan.
        // A named id absent from the plan is not this copy's
        // recipe, however the tier spelled it.
        val planRecommendedId = recommendedRecipeId
            ?.takeIf { it in keptRecipeIds }
        val namedRecipeId = listOf(
            planRecommendedId, winner?.recipeId, recipeId,
            recommendedRecipeId,
        ).firstOrNull {
            !it.isNullOrBlank() &&
                (keptRecipes.isEmpty() || it in keptRecipeIds)
        }
        val primaryCopyId = winner?.copyId ?: copyId
            ?: keptRecipes.firstOrNull {
                it.recipeId == planRecommendedId
            }?.copyId
        val recipePlayable = keptRecipes.any { it.downloadOnly != true }
        // A dead or undecryptable winner is never the primary
        // copy when a usable recipe can be primary instead:
        // its handle, address, headers, host and decrypt word
        // are cleared rather than inherited by the recipe copy.
        val winnerIsPrimary = id.isNotEmpty() &&
            (!(winnerDead || !decryptSupported) || !recipePlayable)
        val primaryId = if (winnerIsPrimary) id else ""
        return QualityOption(
            band = effectiveBand,
            title = sanitizeRungTitle(
                band,
                label?.takeIf { it.isNotBlank() } ?: quality?.takeIf { it.isNotBlank() }
                    ?: band,
            ),
            streamId = primaryId,
            playUrl = if (winnerIsPrimary) winner?.bestUrl else null,
            // Tier size truth first (measured or print-stated, incl.
            // per-episode), winner link measured size as fallback.
            // A sub-1MB "size" is a manifest or landing page, not the
            // video file — no size claim beats a false one.
            (sizeBytes ?: sizeEstimateBytes ?: winner?.fileSizeBytes)
                ?.takeIf { it >= 1_000_000 },
            // Tier truth first: recipe tiers have no winner link,
            // so winner-only truth dropped copy/estimate labels.
            copySizeBytes ?: winner?.copySizeBytes,
            sizeTruth ?: winner?.sizeTruth,
            backupHandles = backupHandles.orEmpty()
                .map { it.trim() }
                .filter { it.isNotBlank() && it != primaryId && it != id }
                .distinct(),
            playsHere = (winnerIsPrimary && !winnerDead &&
                decryptSupported && id.isNotEmpty() &&
                ((playable && winner?.playable == true) ||
                    decryptWord == "aes-ctr")) || recipePlayable,
            winnerPlayable = winnerIsPrimary && !winnerDead &&
                decryptSupported && id.isNotEmpty() &&
                ((playable && winner?.playable == true) ||
                    decryptWord == "aes-ctr"),
            resumable = winner?.isResumableLink == true,
            copies = copies,
            // Languages fall back to the full track objects when the
            // flat list is empty — same server truth, richer shape.
            audioLanguages = audioLanguages.orEmpty().ifEmpty {
                audioTracks.orEmpty().mapNotNull { it.language }.distinct()
            },
            subtitleLanguages = subtitleLanguages.orEmpty().ifEmpty {
                subtitleTracks.orEmpty().mapNotNull { it.language }.distinct()
            },
            audioTracks = audioTracks.orEmpty(),
            subtitleTracks = subtitleTracks.orEmpty(),
            audioTruth = audioTruth,
            subtitleTruth = subtitleTruth,
            decrypt = if (winnerIsPrimary) winner?.decrypt else null,
            // G1: the rung's own per-URL headers, from the ladder wire —
            // empty when the server sent none, exactly as before.
            headers = if (winnerIsPrimary) {
                winner?.httpHeaders.orEmpty()
            } else {
                emptyMap()
            },
            streamCategory = streamCategoryFor(servedMime, winner?.bestUrl)
                ?: when (resolvedProtocol) {
                    // Protocol-proven manifest with no measured
                    // MIME still names its shape — DASH included,
                    // never folded into the HLS row shape.
                    "dash" -> StreamCategory(
                        StreamCategory.Kind.INSTANT_STREAM, "DASH",
                    )
                    "hls" -> StreamCategory(
                        StreamCategory.Kind.INSTANT_STREAM, "M3U8",
                    )
                    else -> null
                },
            // The ladder's copy of a link carries `kind` and no `playability` (that is the
            // `ladder_link` projection, not the full one), so the rung's page verdict comes from
            // the served kind word alone — the same rule the detail rows use. WORDS only, never
            // health: a rung whose page is currently down is still not a file to keep, and its
            // deadness already shows up as `playsHere` being false.
            isProviderPage = ProviderPageLinks.isPageVerdict(
                kind = winner?.kind,
                playability = null,
            ),
            hostLabel = if (winnerIsPrimary) winner?.host ?: host else host,
            copyId = primaryCopyId,
            recipeId = namedRecipeId,
            // 3864: tier/link recipes ride the rung so Detail can name
            // and offer every host, and Play/Download can mint them.
            recipePlan = keptRecipes
                .takeIf { it.isNotEmpty() }
                ?.let { kept ->
                    RecipePlan(
                        recipes = kept.sortedBy { it.rank ?: Int.MAX_VALUE },
                        band = effectiveBand.takeIf { it != "unknown" },
                        serverTimeSeconds = serverTime,
                        reportEndpoint = reportEndpoint,
                        recommendedRecipeId = planRecommendedId,
                        // Resolved verdict, not the raw tier word:
                        // a DASH plan must reach the download gate
                        // still saying dash.
                        protocol = resolvedProtocol,
                        // 3941 flaw 3: the rung's proven audio languages
                        // pin the mint race to this copy's language.
                        audioLanguages = audioLanguages.orEmpty().ifEmpty {
                            audioTracks.orEmpty().mapNotNull { it.language }.distinct()
                        },
                    )
                },
            protocol = resolvedProtocol,
            mimeType = resolvedMime,
            winnerDead = winnerDead && winnerIsPrimary,
            downloadConditional = conditionalProof(
                servingStatus ?: winner?.servingStatus,
                linkProven ?: winner?.linkProven,
                hostProven ?: winner?.hostProven,
                proofLevel ?: winner?.proofLevel,
                canDownloadProven ?: winner?.canDownloadProven,
                soleConditional ?: winner?.soleConditional,
            ) || conditionalProof(
                winner?.servingStatus, winner?.linkProven,
                winner?.hostProven, winner?.proofLevel,
                winner?.canDownloadProven, winner?.soleConditional,
            ),
        )
    }
}
