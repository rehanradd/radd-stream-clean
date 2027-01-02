package com.raddstream.app.data.downloads

import com.raddstream.app.data.QualityCategory
import com.raddstream.app.network.models.WireRecipe

/**
 * Lane B (24 Dec 2026): download quality label truth.
 *
 * A prepare answer's quality word and a recipe's `band` are server
 * pointers: the quality word can name the print's top rung while the
 * copy that actually mints/saves carries only a lower proven tier
 * (Detail 1080p, saved file 480p). The label the viewer reads — Ready
 * button, sheet row, Downloads row — must name the band that will
 * really land, so every surface derives it from the same proven
 * tiers here instead of trusting the pointer word.
 *
 * Seed/registry-claimed bands are mint guesses, never proof, and
 * never cap a label. Unknown truth claims nothing: callers keep the
 * word they already had rather than inventing a band.
 */

/** True when [recipe]'s band word is proven, not a mint seed/claim. */
internal fun WireRecipe.bandIsProven(): Boolean =
    bandTruth?.trim()?.lowercase() !in setOf("seed_unproven", "registry_claimed_unproven")

/** Proven tier heights this copy really carries (seed options excluded). */
internal fun WireRecipe.provenTierHeights(): List<Int> =
    qualityOptions.orEmpty()
        .filter { it.seedOnly != true && it.qualityTruth != "seed_unproven" }
        .mapNotNull { option ->
            (option.exactHeight ?: option.height)?.takeIf { it > 0 }
                ?: QualityCategory.heightOf(option.exactBand)
                ?: QualityCategory.heightOf(option.mintBand)
                ?: QualityCategory.heightOf(option.band)
        }

/**
 * Highest band any of [recipes] can really save, as an exact tier
 * word ("540p"), or null when no recipe proves a tier. A recipe with
 * proven options caps at its highest proven tier; a recipe with only
 * a proven top band caps at that band.
 */
internal fun provenRecipeCeilingBand(recipes: List<WireRecipe>): String? {
    var best: Pair<Int, String>? = null
    for (recipe in recipes) {
        val tiers = recipe.provenTierHeights()
        val candidate = if (tiers.isNotEmpty()) {
            val top = tiers.max()
            // Display ceiling is the user category (540 -> 480p),
            // never the exact tier word (APK4757 480 became 540).
            top to (QualityCategory.labelForHeight(top) ?: "${top}p")
        } else if (recipe.bandIsProven()) {
            val word = recipe.band?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val height = QualityCategory.heightOf(word) ?: continue
            height to word
        } else {
            continue
        }
        if (best == null || candidate.first > best.first) best = candidate
    }
    return best?.second
}

/**
 * The band a mint of [recipe] for [wantedBand] will actually save,
 * category-first at/below the pick: the highest exact tier whose
 * CATEGORY sits at/below the picked category (540p tier for a 480p
 * pick, 800p tier for a 720p pick, 480p step-down for a 720p pick
 * whose copy proves only [1080, 480]). A tier in a category ABOVE
 * the pick is never the "actual" band — that upsold the row label
 * to 1080p while the saver correctly saved the 720-class variant
 * (streamhg band_map 720p->1080p). When every proven tier sits
 * above the pick, the pick itself stands and the saver refuses /
 * steps down from the manifest; it never silently saves bigger.
 * Else the proven top band when its category sits at/below the
 * pick. No proven truth = the pick itself — unknown is not
 * proven-lower, so nothing is relabelled on a guess.
 */
internal fun actualMintedDownloadBand(recipe: WireRecipe, wantedBand: String?): String? {
    val wanted = wantedBand?.trim()?.takeIf { it.isNotEmpty() }
    val wantedRank = QualityCategory.heightOf(QualityCategory.labelOf(wanted))
    val tiers = recipe.provenTierHeights()
    if (tiers.isNotEmpty()) {
        if (wantedRank == null) return "${tiers.max()}p"
        fun rank(height: Int): Int =
            QualityCategory.heightOf(QualityCategory.labelForHeight(height)) ?: Int.MAX_VALUE
        val pick = tiers.filter { rank(it) <= wantedRank }
            .maxWithOrNull(compareBy<Int> { rank(it) }.thenBy { it })
            ?: return wanted
        // Chor manual720 twin: claimed wanted variant inside an
        // HLS/DASH master whose proven tiers straddle the pick
        // ([1080,480] for 720) — pre-stepping the saver band to
        // 480 here meant variantForBand never judged the real
        // master for its 720 variant. Keep the wanted band; the
        // saver still steps to the best at/below variant the
        // manifest actually carries. Progressive / no claim
        // keeps the honest proven tier.
        val manifest = WireRecipe.normalizeProtocol(recipe.protocol)
            ?: WireRecipe.normalizeProtocol(recipe.container)
        val claimedWanted = recipe.qualityOptions.orEmpty().any { opt ->
            QualityCategory.labelOf(opt.band ?: opt.qualityCategory) ==
                QualityCategory.labelOf(wanted)
        } || recipe.bandMap.orEmpty().keys.any {
            QualityCategory.labelOf(it) == QualityCategory.labelOf(wanted)
        }
        if ((manifest == "hls" || manifest == "dash") && claimedWanted &&
            rank(pick) < wantedRank && tiers.any { rank(it) > wantedRank }
        ) return wanted
        return "${pick}p"
    }
    if (recipe.bandIsProven()) {
        val topWord = recipe.band?.trim()?.takeIf { it.isNotEmpty() }
        val topRank = QualityCategory.heightOf(QualityCategory.labelOf(topWord))
        if (topWord != null && topRank != null &&
            (wantedRank == null || topRank <= wantedRank)
        ) {
            return topWord
        }
    }
    return wanted
}

/**
 * Saver band derived from a minted recipe's `band_map` KEY, never
 * its value: keys are the picked/user categories, values are the
 * exact mint tiers and can sit a category above the pick
 * (streamhg {720p: 1080p} — deriving 1080p would save 1080 bytes
 * under a 720p pick). With no picked band anywhere, the lowest
 * key category is the only choice not proven to exceed a pick.
 * Seed/registry-claimed maps derive nothing: a seed-only
 * {1080p: 1080p} must not silently become a 1080p save, so the
 * saver keeps its honest refuse instead.
 */
internal fun saverBandFromBandMap(recipe: WireRecipe?): String? {
    if (recipe == null || !recipe.bandIsProven()) return null
    return recipe.bandMap.orEmpty().keys
        .mapNotNull { QualityCategory.labelOf(it) }
        .minByOrNull { QualityCategory.heightOf(it) ?: Int.MAX_VALUE }
}

/**
 * The band a saver hands `variantForBand`: the picked band, else
 * the plan band, else the minted recipe's band_map key
 * ([saverBandFromBandMap]). A null/unknown band at every level
 * made `variantForBand(text, null)` refuse forever (RETRY_LATER
 * loop) even though the minted recipe named the picked category
 * in its band_map. An unreadable word ("unknown") counts as
 * absent, never as a band. Still null only when nothing names a
 * category — then the refuse is honest.
 */
internal fun resolveSaverBand(
    pickedBand: String?,
    planBand: String?,
    bandMapSaverBand: String?,
): String? = listOf(pickedBand, planBand, bandMapSaverBand)
    .firstOrNull { QualityCategory.labelOf(it) != null }
    ?.trim()

/**
 * Paint [actualBand] over a stored print label: a leading quality
 * token is replaced ("1080p · High quality" -> "480p · High
 * quality"), a blank/unknown label becomes the band alone, and a
 * label naming no quality (a title, "Rank #1") is left untouched —
 * the band then rides in the row's own band field.
 */
internal fun relabelPrintLabel(printLabel: String, actualBand: String?): String {
    // Paint the category, mint the exact tier: a 540p tier saving
    // under a 480p pick reads 480p on every surface (APK4757).
    val band = actualBand?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { QualityCategory.labelOf(it) ?: it } ?: return printLabel
    val label = printLabel.trim()
    if (label.isEmpty() || isUnknownQualityLabel(label)) return band
    val firstToken = label.split('·', ' ').firstOrNull()?.trim().orEmpty()
    if (!firstToken.matches(Regex("""(?i)^\d{3,4}p$|^4k$|^8k$|^sd$|^hd$|^fhd$"""))) {
        return printLabel
    }
    if (QualityCategory.sameCategory(firstToken, band)) {
        // Same category: keep the picked word (480p stays 480p
        // even when the exact tier is 540p).
        return printLabel
    }
    val rest = label.removePrefix(firstToken).trim().trimStart('·').trim()
    return if (rest.isEmpty()) band else "$band · $rest"
}

/** Mint size with truth: exact only for this band's proven size. */
internal data class MintDownloadSize(val bytes: Long, val exact: Boolean)

/**
 * APK4673: which size a mint winner may stamp on the download row.
 * Recipe-level `size_bytes` is copy_exact_not_per_band (the copy's
 * top file) and recipe-level estimate is the TOP band's guide —
 * stamping either as exact for a lower picked band pinned the row
 * at 99% and gated READY on a number this band never reaches.
 * The picked band's own quality option wins: its exact size is
 * exact, its estimate is approx. Recipe-level size counts only
 * when no options exist and the pick is the recipe's own band.
 */
internal fun mintDownloadSize(
    recipe: WireRecipe,
    wantedBand: String?,
): MintDownloadSize? {
    val wantedHeight = QualityCategory.heightOf(wantedBand)
    fun truthIsExact(truth: String?): Boolean =
        truth?.trim()?.lowercase() in setOf("exact", "copy_exact_not_per_band")
    fun truthIsEstimate(truth: String?): Boolean =
        truth?.trim()?.lowercase()?.startsWith("estimate") == true ||
            truth?.trim()?.lowercase() == "unknown_or_estimate"
    val options = recipe.qualityOptions.orEmpty().filterNotNull()
    val option = options.firstOrNull { opt ->
        val h = (opt.exactHeight ?: opt.height)?.takeIf { it > 0 }
            ?: QualityCategory.heightOf(opt.exactBand)
            ?: QualityCategory.heightOf(opt.mintBand)
            ?: QualityCategory.heightOf(opt.band)
        wantedHeight != null && h == wantedHeight
    }
    if (option != null) {
        val exact = option.sizeBytes?.takeIf { it > 0L }
        if (exact != null && option.sizeIsEstimate != true &&
            !truthIsEstimate(option.sizeTruth)
        ) {
            return MintDownloadSize(exact, exact = true)
        }
        option.sizeEstimateBytes?.takeIf { it > 0L }?.let {
            return MintDownloadSize(it, exact = false)
        }
        if (exact != null) return MintDownloadSize(exact, exact = false)
        return null
    }
    if (options.isNotEmpty()) return null
    val ownHeight = QualityCategory.heightOf(recipe.band)
    if (wantedHeight != null && ownHeight != null && wantedHeight != ownHeight) {
        return null
    }
    val exact = recipe.sizeBytes?.takeIf { it > 0L }
    if (exact != null && recipe.sizeIsEstimate != true &&
        !truthIsEstimate(recipe.sizeTruth) &&
        (truthIsExact(recipe.sizeTruth) || recipe.sizeTruth == null)
    ) {
        return MintDownloadSize(exact, exact = true)
    }
    recipe.sizeEstimateBytes?.takeIf { it > 0L }?.let {
        return MintDownloadSize(it, exact = false)
    }
    return exact?.let { MintDownloadSize(it, exact = false) }
}
