package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/**
 * Exact / Smooth quality mode (owner choice "Both", 2 Jan 2027).
 *
 * A hand-picked band used to be only a pin: floor+ceiling of its
 * category plus an exact in-manifest variant override. On a title
 * with no native copy at the pick (Chor: no native 720, the 1080
 * master carries a claimed 720 variant, copies slow) the pin and
 * stall recovery fought — stall, drop, re-pin, stall.
 *
 * SMOOTH (default): the pick is a CAP. No floor, no exact variant
 * override; Media3 ABR starts low/fast inside the manifest and
 * climbs toward the cap as throughput proves out, never above the
 * cap category. A stall may play below the cap; the label names
 * selected and actually-playing so the drop is never silent.
 *
 * EXACT: the old pin, unchanged — selected category only,
 * same-quality copy hop on stall, never a silent drop; copies
 * exhausted speaks a clear fail message and keeps the pick.
 *
 * Auto is neither: it keeps its own locked-band behaviour.
 */
enum class QualityMode {
    SMOOTH, EXACT;

    val persisted: String get() = name.lowercase()

    companion object {
        /** Stored word -> mode; anything unknown is the Smooth default. */
        fun parse(raw: String?): QualityMode =
            if (raw?.trim().equals("exact", ignoreCase = true)) EXACT else SMOOTH
    }
}

/**
 * Smooth label truth: "720P" while the playing variant is in the
 * selected category (or not reported yet), "720P · playing 480P"
 * while ABR is honestly below the cap. The pill paints the last
 * word, so it shows the actual band; the choice row shows both.
 * Null when there is no selected band to name.
 */
fun smoothQualityChoiceLabel(selectedBand: String?, actualHeight: Int?): String? {
    val selected = QualityCategory.labelOf(selectedBand)?.uppercase() ?: return null
    val actual = actualHeight?.takeIf { it > 0 }
        ?.let { QualityCategory.labelForHeight(it) }?.uppercase()
    return if (actual == null || actual == selected) selected
    else "$selected \u00b7 playing $actual"
}

/** Exact copies exhausted: clear words, pick kept, way out named. */
fun exactQualityFailMessage(band: String): String =
    "$band could not start on any copy - keeping Exact $band. " +
        "Switch to Smooth or change quality."

/**
 * Smooth mint truth: a minted copy at or below the selected cap
 * category may play (label names actual); a copy ABOVE the cap
 * must not load under the cap label — a progressive file cannot
 * adapt down. Unknown band truth passes (never guessed).
 */
fun smoothMintWithinCap(mintedBand: String?, selectedBand: String?): Boolean {
    val minted = QualityCategory.labelOf(mintedBand) ?: return true
    val selected = QualityCategory.labelOf(selectedBand) ?: return true
    val order = listOf("144p", "240p", "360p", "480p", "720p", "1080p", "1440p", "2160p")
    return order.indexOf(minted) <= order.indexOf(selected)
}
