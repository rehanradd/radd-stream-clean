package com.raddstream.app.data.downloads

/**
 * Lane C (24 Dec 2026): the one pure gate every automatic download,
 * scheduled download and interrupted-download resume answers to.
 *
 * Before this file each rule lived in a different place: Smart
 * Downloads checked Wi-Fi and a bare free-space floor, the panel's
 * default quality silently overrode the quality the viewer had
 * remembered in Settings, and there was no schedule at all — an
 * automatic episode could start at any hour. The rules here are
 * pure (no Android, no disk, no clock of their own) so a JVM test
 * pins them and every caller decides the same way.
 *
 * Free by default: nothing here is a premium gate. The schedule is
 * OFF until the viewer turns it on, Wi-Fi-only for automatic
 * downloads stays the safety default, and the panel toggles that
 * show/hide these features seed free/on (premium_access_* = 0,
 * feature_show_* = 1) — this policy never re-locks them.
 */

/**
 * A daily window automatic downloads may run in, in local hours.
 * [enabled] false (the default) means any hour. The window wraps
 * midnight (23 -> 7 is the night), start is inclusive, end is
 * exclusive, and start == end means the whole day — a viewer who
 * sets both to the same hour asked for no restriction, not for a
 * window that never opens.
 */
data class DownloadSchedule(
    val enabled: Boolean = false,
    val startHour: Int = DEFAULT_START_HOUR,
    val endHour: Int = DEFAULT_END_HOUR,
) {
    fun isOpenAt(hour: Int): Boolean {
        if (!enabled) return true
        val h = ((hour % 24) + 24) % 24
        val start = ((startHour % 24) + 24) % 24
        val end = ((endHour % 24) + 24) % 24
        if (start == end) return true
        return if (start < end) h in start until end else h >= start || h < end
    }

    companion object {
        /** Night window offered in Settings: 11 pm to 7 am. */
        const val DEFAULT_START_HOUR = 23
        const val DEFAULT_END_HOUR = 7
    }
}

/** Why an automatic download or a resume may or may not move bytes now. */
enum class SmartGate {
    ALLOW,
    /** The viewer never turned the feature on. Say nothing. */
    OFF,
    WAIT_OFFLINE,
    WAIT_WIFI,
    WAIT_SCHEDULE,
    WAIT_STORAGE,
}

/**
 * Storage guard: free space must stay at or above [floorBytes]
 * AFTER the candidate lands, not just before it starts. A candidate
 * whose size the server never stated counts as zero — it is admitted
 * on the floor alone, never refused for a size nobody stated (the
 * same honesty rule [downloadsForYouFits] uses). Overflow-safe: a
 * huge stated size can never wrap into "fits".
 */
internal fun storageGuardAllows(
    freeBytes: Long,
    candidateSizeBytes: Long?,
    floorBytes: Long,
): Boolean {
    val floor = floorBytes.coerceAtLeast(0L)
    if (freeBytes < floor) return false
    val size = candidateSizeBytes?.takeIf { it > 0L } ?: return true
    return freeBytes - size >= floor
}

object SmartDownloadPolicy {

    /**
     * The automatic-download gate, in order: switch, network, Wi-Fi,
     * schedule, storage. Offline is named apart from mobile data so
     * the caller can say "waiting for Wi-Fi" only when a network
     * exists to wait on.
     */
    fun decide(
        enabled: Boolean,
        hasNetwork: Boolean,
        onWifi: Boolean,
        schedule: DownloadSchedule,
        hour: Int,
        freeBytes: Long,
        candidateSizeBytes: Long? = null,
        floorBytes: Long,
    ): SmartGate = when {
        !enabled -> SmartGate.OFF
        !hasNetwork -> SmartGate.WAIT_OFFLINE
        !onWifi -> SmartGate.WAIT_WIFI
        !schedule.isOpenAt(hour) -> SmartGate.WAIT_SCHEDULE
        !storageGuardAllows(freeBytes, candidateSizeBytes, floorBytes) ->
            SmartGate.WAIT_STORAGE
        else -> SmartGate.ALLOW
    }

    /**
     * An interrupted download the viewer asked for resuming on its
     * own: the schedule never blocks it (the viewer already chose
     * this download), and Wi-Fi-only blocks only a fresh start —
     * a resume with bytes already on disk is never deferred, the
     * rule DownloadService has always applied. The storage guard
     * still protects the floor with the bytes still missing, not
     * the whole file.
     */
    fun resumeGate(
        wifiOnly: Boolean,
        hasNetwork: Boolean,
        onWifi: Boolean,
        freeBytes: Long,
        remainingBytes: Long?,
        floorBytes: Long,
        alreadyDownloadedBytes: Long = 0L,
    ): SmartGate = when {
        !hasNetwork -> SmartGate.WAIT_OFFLINE
        wifiOnly && !onWifi && alreadyDownloadedBytes <= 0L ->
            SmartGate.WAIT_WIFI
        !storageGuardAllows(freeBytes, remainingBytes, floorBytes) ->
            SmartGate.WAIT_STORAGE
        else -> SmartGate.ALLOW
    }

    /**
     * Quality memory for an automatic download: the band the viewer
     * remembered in Settings wins over the panel default. An
     * explicit "Auto" (or never picking) falls back to the panel
     * band, because an automatic download must still choose one
     * copy; a blank or digit-less band from either side is ignored
     * rather than planned around.
     */
    fun rememberedQualityBand(
        userDefault: String?,
        userDefaultSet: Boolean,
        panelDefault: String?,
    ): String? {
        fun usable(band: String?): String? =
            band?.trim()?.takeIf { it.any(Char::isDigit) }
        if (userDefaultSet) usable(userDefault)?.let { return it }
        return usable(panelDefault)
    }
}
