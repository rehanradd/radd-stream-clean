package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/**
 * Data Saver and Wi-Fi-only downloads — the two switches that decide what
 * mobile data may carry.
 *
 * Data Saver is a start, not a lock: on mobile data a title *starts* at 480p
 * and the server is asked for its data-saving copy, but the viewer can still
 * switch up in the quality sheet. Wi-Fi-only is a gate: a download does not
 * start on mobile data at all while it is on. Both are off on Wi-Fi, where
 * nothing needs saving.
 */
object DataSaver {

    /** The `prefer` value /api/v2/play understands for a data-saving order. */
    const val PREFER_DATA_SAVER = "data_saver"

    /** The band mobile-data playback starts at while Data Saver is on. */
    const val CAP_BAND = "480p"

    private const val CAP_HEIGHT = 480

    /**
     * 3941 flaw 6: the cap is a CATEGORY, not an exact height. A 540p
     * rung is category 480p ([QualityCategory] <=600 -> 480p) and must
     * pass the cap; 692p is category 720p and must not. Compare the
     * category's height, never the raw rung height.
     */
    private fun categoryHeightOf(band: String): Int? =
        heightOf(band)?.let { QualityCategory.labelForHeight(it) }
            ?.let { QualityCategory.heightOf(it) }

    private fun heightOf(band: String): Int? = when (band.trim().lowercase()) {
        "sd" -> 480
        "hd" -> 720
        "full hd", "fhd" -> 1080
        // Compound bands ("720p Hindi") carry a real height token.
        else -> PlayerAuditPolicy.bandHeight(band)
    }

    /**
     * The band a title starts on. Data Saver on mobile data pulls anything
     * above 480p down to the highest rung at/below 480p — but only when
     * such a rung is actually on this ladder; a ladder with none keeps
     * its own band rather than naming a rung that does not exist. The
     * rung's own band string is returned (never a rewritten word), so a
     * compound rung stays selectable by its exact band.
     */
    fun capBand(band: String, rungBands: List<String>, dataSaver: Boolean, onWifi: Boolean): String {
        if (!dataSaver || onWifi) return band
        // 3902: a literal Auto start is the cap's main case — it used to
        // slip through (no height to compare) and Auto could start at
        // the ladder's best rung on mobile data. Auto caps to the
        // highest rung at/below 480p; a ladder with none keeps Auto
        // rather than naming a rung that does not exist.
        val height = categoryHeightOf(band)
        if (height != null && height <= CAP_HEIGHT) return band
        if (height == null && !band.trim().equals("auto", ignoreCase = true)) return band
        return rungBands
            .mapNotNull { rung ->
                val raw = heightOf(rung) ?: return@mapNotNull null
                val category = categoryHeightOf(rung) ?: return@mapNotNull null
                Triple(rung, raw, category)
            }
            .filter { it.third <= CAP_HEIGHT }
            .maxByOrNull { it.second }?.first ?: band
    }

    /**
     * 3902: cap only an Auto-owned start. A manual quality — a tapped
     * rung or the viewer's standing Settings default — is honoured
     * exactly, even on mobile data with Data Saver on; the saver caps
     * what Auto would have chosen, never what the viewer chose.
     */
    fun capAutoBand(
        band: String,
        rungBands: List<String>,
        dataSaver: Boolean,
        onWifi: Boolean,
        manual: Boolean,
    ): String = if (manual) band else capBand(band, rungBands, dataSaver, onWifi)

    /**
     * What /api/v2/play is asked to prefer, or null to leave the caller's
     * own default alone. The server already orders by quality unless told
     * otherwise; this only overrides it on mobile data.
     */
    fun playPrefer(dataSaver: Boolean, onWifi: Boolean): String? =
        if (dataSaver && !onWifi) PREFER_DATA_SAVER else null

    /** Whether a download may start on this network while Wi-Fi-only is on. */
    fun wifiOnlyBlocks(wifiOnly: Boolean, onWifi: Boolean): Boolean = wifiOnly && !onWifi

    /**
     * Whether an automatic play may start on this network (Dec 2026): the
     * Home hero and the next episode are videos the viewer never asked for,
     * so on mobile data with Data Saver on they do not start themselves.
     * The viewer can still tap to play; only the automatic start is held
     * back. On Wi-Fi, or with Data Saver off, the switch's own value stands.
     */
    fun autoplayAllowed(autoplayOn: Boolean, dataSaver: Boolean, onWifi: Boolean): Boolean =
        autoplayOn && !(dataSaver && !onWifi)
}
