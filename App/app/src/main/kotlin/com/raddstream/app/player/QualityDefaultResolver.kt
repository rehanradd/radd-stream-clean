package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/**
 * Phase C: ONE quality-default resolver for Detail, Play, Download and
 * batch. Remembered/explicit pick wins when its category exists; else
 * the owner Auto default (480p category) fitted to the ladder by
 * [AutoDefaultQuality.clampToLadder]. No surface invents 720p while
 * another starts 480p for the same title/copy.
 */
object QualityDefaultResolver {
    fun resolveBand(rememberedBand: String?, availableBands: List<String>): String? {
        val bands = availableBands.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (bands.isEmpty()) return null
        val remembered = rememberedBand?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(LadderForScope.AUTO, ignoreCase = true) }
        if (remembered != null) {
            // Remembered quality: exact or lower, never step up
            // within the category (720 remembered, 900 served).
            val pick = com.raddstream.app.viewmodel.VipQualityGate
                .bandHeightRaw(remembered)
            if (pick != null) {
                bands.mapNotNull { band ->
                    com.raddstream.app.viewmodel.VipQualityGate
                        .bandHeightRaw(band)
                        ?.takeIf { it <= pick }?.let { band to it }
                }.maxByOrNull { it.second }?.let { return it.first }
            }
        }
        val target = AutoDefaultQuality.autoDefaultBand(isTablet = false, isSlowNetwork = false)
        // Category first: 540p is the 480 class even though its nominal
        // bitrate is unspecified, so clamp alone would skip it for 720p.
        bands.firstOrNull { QualityCategory.sameCategory(it, target) }?.let { return it }
        return AutoDefaultQuality.clampToLadder(target, bands)
            ?: bands.minByOrNull { QualityCategory.heightOf(it) ?: Int.MAX_VALUE }
    }

    fun resolveOption(
        rememberedBand: String?,
        options: List<QualityOption>,
    ): QualityOption? {
        val band = resolveBand(rememberedBand, options.map { it.band }) ?: return null
        return options.firstOrNull { QualityCategory.sameCategory(it.band, band) }
    }
}
