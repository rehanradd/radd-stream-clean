package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/**
 * Owner rule (23 Dec 2026): quality is the wish, watching is the need.
 * A manual 1080p pick that is not offered, has no working recipe/host,
 * or shows no first frame inside [STEP_DOWN_AFTER_MS] shifts to the
 * highest lower available quality with a small message. It never sits
 * on Loading waiting for a quality that may not exist. Each step goes
 * strictly lower, so the chain always ends; the lowest band keeps the
 * existing silent host/wave fallback and honest error card.
 */
object ManualQualityFallbackPolicy {
    const val STEP_DOWN_AFTER_MS: Long = 8_000L

    fun lowerBandsDescending(requested: String?, available: List<String>): List<String> {
        val wanted = QualityCategory.heightOf(requested) ?: return emptyList()
        return available
            .mapNotNull { band -> QualityCategory.heightOf(band)?.let { band to it } }
            .filter { it.second < wanted }
            .distinctBy { it.second }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    fun nextLower(requested: String?, available: List<String>): String? =
        lowerBandsDescending(requested, available).firstOrNull()

    fun message(requested: String, actual: String): String =
        "$requested not available, playing $actual"
}
