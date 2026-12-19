package com.raddstream.app.network

import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteConfig

/**
 * App consumers for panel `control{}` knobs (44 live keys).
 * Safe defaults preserve shipped behavior; maintenance/force-update only
 * apply when the panel enables them; an explicit user pick always wins.
 * Server-only knobs (no app consumer, documented): kill_switch_scraper,
 * scraper_max_concurrent, scraper_delay_ms, success_weight,
 * fail_weight_timeout, fail_weight_http, fail_weight_parse.
 */
object PanelKnobs {
    val serverOnlyKeys = setOf("kill_switch_scraper", "scraper_max_concurrent", "scraper_delay_ms", "success_weight", "fail_weight_timeout", "fail_weight_http", "fail_weight_parse")

    fun maintenanceMessage(cfg: VipRemoteConfig): String? =
        if (cfg.maintenanceMode) cfg.forceUpdate.maintenanceMessage.takeIf { it.isNotBlank() } ?: "Maintenance in progress. Please try again later." else null

    fun forceUpdateMessage(cfg: VipRemoteConfig, versionCode: Int): String? =
        if (cfg.forceUpdate.forceUpdate && cfg.forceUpdate.latestVersionCode > 0 && versionCode < cfg.forceUpdate.latestVersionCode)
            cfg.forceUpdate.forceUpdateMessage.takeIf { it.isNotBlank() } ?: "Please update the app to continue." else null

    // Home
    fun catalogPageSize(c: PanelControl, userPick: Int? = null) = userPick ?: (c.catalogPageSize ?: 30).coerceIn(10, 100)
    fun heroSource(c: PanelControl, userPick: String? = null) = userPick ?: c.heroSource?.takeIf { it.isNotBlank() } ?: "trending"
    fun hideUnproven(c: PanelControl) = (c.hideUnproven ?: 0) != 0
    fun minRecipesVisible(c: PanelControl) = (c.minRecipesVisible ?: 1).coerceIn(0, 10)
    fun explorationRatePct(c: PanelControl) = (c.explorationRatePct ?: 0).coerceIn(0, 100)

    // Player (user pick wins)
    fun seekStepSeconds(c: PanelControl, userPick: Int? = null) = userPick ?: (c.seekStepSeconds ?: 10).coerceIn(5, 60)
    fun stallSwitchSeconds(c: PanelControl) = (c.stallSwitchSeconds ?: 8).coerceIn(3, 60)
    fun firstFrameTimeoutSeconds(c: PanelControl) = (c.firstFrameTimeoutSeconds ?: 20).coerceIn(5, 120)
    fun speedMax(c: PanelControl, userPick: Float? = null) = userPick ?: ((c.speedMaxX100 ?: 200) / 100f).coerceIn(1f, 4f)
    fun raceHosts(c: PanelControl) = (c.raceHosts ?: 3).coerceIn(1, 8)
    fun autoplayNext(c: PanelControl, userPick: Boolean? = null) = userPick ?: ((c.autoplayNext ?: 1) != 0)

    // Download
    fun downloadsEnabled(c: PanelControl) = (c.killSwitchDownload ?: 0) == 0
    fun downloadParts(c: PanelControl) = (c.downloadParts ?: 4).coerceIn(1, 16)
    fun downloadChunkMb(c: PanelControl) = (c.downloadChunkMb ?: 8).coerceIn(1, 64)
    fun downloadParallel(c: PanelControl, userPick: Int? = null) = userPick ?: (c.downloadParallel ?: 2).coerceIn(1, 8)
    fun downloadDefaultQuality(c: PanelControl, userPick: String? = null) = userPick ?: c.downloadDefaultQuality?.takeIf { it.isNotBlank() } ?: "720p"
    fun guestDownloadLimit(c: PanelControl) = (c.guestDownloadLimit ?: 3).coerceIn(0, 100)

    // Search
    fun searchEnabled(c: PanelControl) = (c.killSwitchSearch ?: 0) == 0
    fun searchMinChars(c: PanelControl) = (c.searchMinChars ?: 2).coerceIn(1, 10)
    fun searchPersons(c: PanelControl) = (c.searchPersons ?: 1) != 0
    fun searchResultLimit(c: PanelControl) = (c.searchResultLimit ?: 50).coerceIn(10, 200)
    fun suggestLimit(c: PanelControl) = (c.suggestLimit ?: 8).coerceIn(0, 20)

    // Premium / ads / message
    fun trialDays(c: PanelControl) = (c.trialDays ?: 7).coerceIn(0, 90)
    fun rewardedVipHours(c: PanelControl) = (c.rewardedVipHours ?: 24).coerceIn(0, 720)
    fun adsDailyCap(c: PanelControl) = (c.adsDailyCap ?: 20).coerceIn(0, 200)
    fun adsNativeEvery(c: PanelControl) = (c.adsNativeEvery ?: 6).coerceIn(0, 50)
    fun adsPrerollGapSeconds(c: PanelControl) = (c.adsPrerollGapSeconds ?: 180).coerceIn(0, 3600)
    fun deviceLimit(c: PanelControl) = (c.deviceLimit ?: 3).coerceIn(1, 20)
    fun deviceLimitNote(c: PanelControl) = c.deviceLimitNote?.takeIf { it.isNotBlank() }
    fun banEnforcement(c: PanelControl) = (c.banEnforcement ?: 1) != 0
    fun configPollSeconds(c: PanelControl) = (c.configPollSeconds ?: 900).coerceIn(60, 86400)
}
