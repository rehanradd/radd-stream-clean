package com.raddstream.app.data

/**
 * Quality labels are categories, not exact resolutions (owner 17 Dec 2026).
 * Backend heights vary per video (540, 692, 1040, ...); users know
 * 480/720/1080. Map actual height into a span once, everywhere, and
 * never exact-filter on height again.
 */
object QualityCategory {
    fun labelForHeight(height: Int): String? = when {
        height <= 0 -> null
        height <= 180 -> "144p"
        height <= 300 -> "240p"
        height <= 420 -> "360p"
        height <= 600 -> "480p"
        height <= 900 -> "720p"
        height <= 1260 -> "1080p"
        height <= 1800 -> "1440p"
        else -> "2160p"
    }

    fun heightOf(band: String?): Int? {
        val key = band?.trim()?.lowercase()?.replace('_', ' ')?.replace('-', ' ').orEmpty()
        if (key.isEmpty()) return null
        when (key) {
            "sd" -> return 480
            "hd" -> return 720
            "full hd", "fhd" -> return 1080
            "4k", "uhd" -> return 2160
        }
        Regex("""\b(4k|uhd)\b""").find(key)?.let { return 2160 }
        return Regex("""\b(\d{3,4})p\b""").find(key)
            ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 100..4320 }
    }

    fun labelOf(band: String?): String? = heightOf(band)?.let(::labelForHeight)

    /** Cache identity for a band spelling: 480p_or_lower, 540p and
     *  480p are one category. Underscore/hyphen spellings must not
     *  split a bundle/mint dedupe key. */
    fun canonicalBandKey(band: String?): String =
        labelOf(band?.replace('_', ' ')?.replace('-', ' '))
            ?: band.orEmpty().trim().lowercase()

    /** Wire quality: local unknown/standard rung must not send
     *  quality="unknown" (server 400 invalid_quality, series guide). */
    fun wireQualityOrNull(band: String?): String? {
        val key = band?.trim()?.lowercase()?.replace('_', ' ')?.replace('-', ' ').orEmpty()
        if (key.isEmpty() || key in setOf("unknown", "unspecified", "standard", "quality unknown", "auto")) return null
        // Display labels are paint words, never wire quality: the
        // server full-matches NNNp and 400s "1080p Full HD"
        // (invalid_quality). Exact tier token wins, word bands
        // keep their word, anything unreadable sends no quality
        // (all bands) instead of a certain refusal.
        if (key in setOf("sd", "hd", "fhd", "full hd", "4k", "uhd", "480p or lower")) {
            return band?.trim()?.takeIf { it.isNotEmpty() }
        }
        Regex("""\b(\d{3,4})p\b""").find(key)?.let { return "${it.groupValues[1]}p" }
        return labelOf(band)
    }

    // Exact tier identity, distinct from the user category:
    // a 540p file tier is the 480p category for labels and
    // picks, but it is NOT the 480p tier -- mint/band truth
    // must never collapse the two. Unknown stays its own key.
    fun exactTierKey(band: String?): String {
        val key = band?.trim()?.lowercase().orEmpty()
        if (key.isEmpty()) return ""
        if (key.replace('-', '_') == "480p_or_lower") return "480p_or_lower"
        return heightOf(band)?.let { "${it}p" } ?: key
    }

    fun sameExactTier(a: String?, b: String?): Boolean {
        val left = exactTierKey(a)
        val right = exactTierKey(b)
        return left.isNotEmpty() && left == right
    }

    fun sameCategory(a: String?, b: String?): Boolean {
        val left = a?.trim()?.lowercase().orEmpty()
        val right = b?.trim()?.lowercase().orEmpty()
        if (left.isEmpty() || right.isEmpty()) return false
        if (left == right) return true
        val la = labelOf(left); val lb = labelOf(right)
        return la != null && la == lb
    }
}
