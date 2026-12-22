package com.raddstream.app.network

import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteConfig

/**
 * Exact admin control contract, verified against live Frankfurt
 * control_settings (121 rows) + 2 keys injected by remote-config = 123.
 *
 * App keys (94) decode in [PanelControl], resolve here with live
 * defaults/clamps, persist in PanelControlState, and name a consumer in
 * [consumerByKey]. Server-only keys (29) are not decoded here: the server,
 * scraper or ranking side owns them, so an app field would be a lie.
 * Explicit user picks win over panel defaults; panel caps still cap.
 */
object PanelKnobs {
    val appKeys = setOf(
        "default_region", "default_audio_language", "default_subtitle_language",
        "subtitle_default_on", "autoplay_next", "config_poll_s",
        "race_hosts", "stall_switch_s", "first_frame_timeout_s", "seek_step_s", "speed_max",
        "download_parts_max", "download_chunk_mb", "max_parallel_downloads", "download_default_quality",
        "search_min_chars", "search_result_limit", "search_persons_enabled", "suggest_limit",
        "catalog_page_size",
        "ad_preroll_gap_min", "ad_native_every_posters", "ad_daily_cap", "rewarded_vip_hours",
        "kill_switch_play", "kill_switch_download",
        "premium_access_quality", "premium_access_download", "premium_access_offline", "premium_access_no_ads", "premium_access_early", "premium_access_uhd_hdr", "premium_access_live_sports", "premium_access_ai_dub_sub", "premium_access_request_title", "premium_access_priority_support", "premium_access_download_720", "premium_access_download_1080", "premium_access_audio_boost", "premium_access_video_enhance", "premium_access_subtitle_style", "premium_access_prewarm_next", "premium_access_fast_start", "audio_boost_max_pct", "video_enhance_default", "subtitle_style_default", "prewarm_next_enabled", "download_quality_cap_free",
        "future_tracking_enabled", "future_login_enabled", "future_login_otp_enabled", "future_sms_retriever_enabled", "future_sms_user_consent_enabled", "future_permissions_enabled", "future_permission_notifications_enabled", "future_permission_media_enabled", "future_permission_location_enabled", "future_permission_contacts_enabled", "future_permission_camera_mic_enabled",
        "ad_place_home_slider_below", "ad_place_home_rails", "ad_place_continue_watching", "ad_place_poster_grid", "ad_place_search_results", "ad_place_browse_grid", "ad_place_detail", "ad_place_detail_related", "ad_place_player_preroll", "ad_place_player_pause", "ad_place_player_midroll", "ad_place_next_episode", "ad_place_downloads", "ad_place_live_tv", "ad_place_my_list", "ad_place_profile", "ad_place_app_open", "ad_place_rewarded_vip", "ad_home_rails_every", "ad_search_every_posters", "ad_browse_every_posters", "ad_detail_related_every", "ad_midroll_every_minutes", "ad_downloads_every_items", "ad_live_tv_every_channels", "ad_max_per_hour", "ad_max_per_session", "ad_min_session_min", "ad_app_open_gap_min", "ad_skip_after_seconds", "ad_show_to_premium", "ad_show_to_trial", "premium_access_live_tv", "premium_access_cast", "premium_access_pure_cinema",
    )
    val serverOnlyKeys = setOf(
        "guest_download_limit", "hero_source", "hide_unproven", "min_recipes_visible",
        "exploration_rate_pct", "success_weight", "fail_weight_403", "fail_weight_timeout",
        "premium_trial_days", "ban_enforcement", "device_limit", "device_limit_enforced",
        "device_limit_note", "scraper_enabled", "scraper_interval_h", "scraper_max_titles_run",
        "scraper_proof_required", "kill_switch_scraper",
        "apk_update_url", "latest_version_code", "latest_version_name",
        "probe_enabled", "probe_frequency", "probe_batch_size", "probe_daily_cap",
        "probe_assign_policy", "probe_assign_target", "probe_min_recheck_interval", "probe_stop",
    )
    val liveKeys: Set<String> = appKeys + serverOnlyKeys

    /** Every decoded key -> its app consumer. Contract test pins this. */
    val consumerByKey = mapOf(
        "default_region" to "PanelControlState.defaultRegion/RegionViewModel",
        "default_audio_language" to "PanelControlState.defaultAudioLanguage",
        "default_subtitle_language" to "PanelControlState.defaultSubtitleLanguage",
        "subtitle_default_on" to "PanelControlState.subtitleDefaultOn",
        "autoplay_next" to "PanelControlState.autoplayNext",
        "config_poll_s" to "RemoteConfigWatcher poll delay",
        "race_hosts" to "PanelControlState.raceHosts",
        "stall_switch_s" to "PanelControlState.stallSwitchSeconds",
        "first_frame_timeout_s" to "PanelControlState.firstFrameTimeoutSeconds",
        "seek_step_s" to "PlayerViewModel seekStepMs",
        "speed_max" to "PanelControlState.speedMax",
        "download_parts_max" to "PanelControlState.downloadPartsMax",
        "download_chunk_mb" to "PanelControlState.downloadChunkMb",
        "max_parallel_downloads" to "PanelControlState.maxParallelDownloads",
        "download_default_quality" to "PanelControlState.downloadDefaultQuality",
        "search_min_chars" to "CatalogRepository.suggest",
        "search_result_limit" to "SearchViewModel paging + CatalogRepository.searchWorksV2",
        "search_persons_enabled" to "PanelControlState.searchPersonsEnabled",
        "suggest_limit" to "CatalogRepository.suggest",
        "catalog_page_size" to "BrowseViewModel paging + CatalogRepository browse/getPosts",
        "ad_preroll_gap_min" to "PanelControlState.adPrerollGapMin",
        "ad_native_every_posters" to "PanelControlState.adNativeEveryPosters",
        "ad_daily_cap" to "PanelControlState.adDailyCap",
        "rewarded_vip_hours" to "PanelControlState.rewardedVipHours",
        "kill_switch_play" to "PanelControlState.playEnabled",
        "kill_switch_download" to "RemoteConfigWatcher downloadsEnabled",
        "premium_access_quality" to "PanelKnobs.premiumAccessAllowed/quality",
        "premium_access_download" to "PanelKnobs.premiumAccessAllowed/download",
        "premium_access_offline" to "PanelKnobs.premiumAccessAllowed/offline",
        "premium_access_no_ads" to "PanelKnobs.premiumAccessAllowed/no_ads",
        "premium_access_early" to "PanelKnobs.premiumAccessAllowed/early",
        "premium_access_uhd_hdr" to "PanelKnobs.premiumAccessAllowed/uhd_hdr",
        "premium_access_live_sports" to "PanelKnobs.premiumAccessAllowed/live_sports",
        "premium_access_ai_dub_sub" to "PanelKnobs.premiumAccessAllowed/ai_dub_sub",
        "premium_access_request_title" to "PanelKnobs.premiumAccessAllowed/request_title",
        "premium_access_priority_support" to "PanelKnobs.premiumAccessAllowed/priority_support",
        "premium_access_download_720" to "PanelKnobs.premiumAccessAllowed/download_720",
        "premium_access_download_1080" to "PanelKnobs.premiumAccessAllowed/download_1080",
        "premium_access_audio_boost" to "PanelKnobs.premiumAccessAllowed/audio_boost",
        "premium_access_video_enhance" to "PanelKnobs.premiumAccessAllowed/video_enhance",
        "premium_access_subtitle_style" to "PanelKnobs.premiumAccessAllowed/subtitle_style",
        "premium_access_prewarm_next" to "PanelKnobs.premiumAccessAllowed/prewarm_next",
        "premium_access_fast_start" to "PanelKnobs.premiumAccessAllowed/fast_start",
        "audio_boost_max_pct" to "PanelKnobs.audioBoostMaxPct",
        "video_enhance_default" to "PanelKnobs.videoEnhanceDefault",
        "subtitle_style_default" to "PanelKnobs.subtitleStyleDefault",
        "prewarm_next_enabled" to "PanelKnobs.prewarmNextEnabled",
        "download_quality_cap_free" to "PanelKnobs.downloadQualityCapFree",
        "future_tracking_enabled" to "PanelKnobs.trackingAllowed (panel+user consent)",
        "future_login_enabled" to "PanelKnobs.loginAllowed",
        "future_login_otp_enabled" to "PanelKnobs.smsOtpMode manual fallback",
        "future_sms_retriever_enabled" to "PanelKnobs.smsOtpMode SMS_RETRIEVER first",
        "future_sms_user_consent_enabled" to "PanelKnobs.smsOtpMode SMS_USER_CONSENT second",
        "future_permissions_enabled" to "PanelKnobs.permissionPromptAllowed master",
        "future_permission_notifications_enabled" to "PanelKnobs.permissionPromptAllowed/notifications",
        "future_permission_media_enabled" to "PanelKnobs.permissionPromptAllowed/media",
        "future_permission_location_enabled" to "PanelKnobs.permissionPromptAllowed/location",
        "future_permission_contacts_enabled" to "PanelKnobs.permissionPromptAllowed/contacts",
        "future_permission_camera_mic_enabled" to "PanelKnobs.permissionPromptAllowed/camera_mic",
        "ad_place_home_slider_below" to "PanelKnobs.adPlacementAllowed/ad_place_home_slider_below",
        "ad_place_home_rails" to "PanelKnobs.adPlacementAllowed/ad_place_home_rails",
        "ad_place_continue_watching" to "PanelKnobs.adPlacementAllowed/ad_place_continue_watching",
        "ad_place_poster_grid" to "PanelKnobs.adPlacementAllowed/ad_place_poster_grid",
        "ad_place_search_results" to "PanelKnobs.adPlacementAllowed/ad_place_search_results",
        "ad_place_browse_grid" to "PanelKnobs.adPlacementAllowed/ad_place_browse_grid",
        "ad_place_detail" to "PanelKnobs.adPlacementAllowed/ad_place_detail",
        "ad_place_detail_related" to "PanelKnobs.adPlacementAllowed/ad_place_detail_related",
        "ad_place_player_preroll" to "PanelKnobs.adPlacementAllowed/ad_place_player_preroll",
        "ad_place_player_pause" to "PanelKnobs.adPlacementAllowed/ad_place_player_pause",
        "ad_place_player_midroll" to "PanelKnobs.adPlacementAllowed/ad_place_player_midroll",
        "ad_place_next_episode" to "PanelKnobs.adPlacementAllowed/ad_place_next_episode",
        "ad_place_downloads" to "PanelKnobs.adPlacementAllowed/ad_place_downloads",
        "ad_place_live_tv" to "PanelKnobs.adPlacementAllowed/ad_place_live_tv",
        "ad_place_my_list" to "PanelKnobs.adPlacementAllowed/ad_place_my_list",
        "ad_place_profile" to "PanelKnobs.adPlacementAllowed/ad_place_profile",
        "ad_place_app_open" to "PanelKnobs.adPlacementAllowed/ad_place_app_open",
        "ad_place_rewarded_vip" to "PanelKnobs.adPlacementAllowed/ad_place_rewarded_vip",
        "ad_home_rails_every" to "PanelKnobs.adCap/ad_home_rails_every",
        "ad_search_every_posters" to "PanelKnobs.adCap/ad_search_every_posters",
        "ad_browse_every_posters" to "PanelKnobs.adCap/ad_browse_every_posters",
        "ad_detail_related_every" to "PanelKnobs.adCap/ad_detail_related_every",
        "ad_midroll_every_minutes" to "PanelKnobs.adCap/ad_midroll_every_minutes",
        "ad_downloads_every_items" to "PanelKnobs.adCap/ad_downloads_every_items",
        "ad_live_tv_every_channels" to "PanelKnobs.adCap/ad_live_tv_every_channels",
        "ad_max_per_hour" to "PanelKnobs.adCap/ad_max_per_hour",
        "ad_max_per_session" to "PanelKnobs.adCap/ad_max_per_session",
        "ad_min_session_min" to "PanelKnobs.adCap/ad_min_session_min",
        "ad_app_open_gap_min" to "PanelKnobs.adCap/ad_app_open_gap_min",
        "ad_skip_after_seconds" to "PanelKnobs.adCap/ad_skip_after_seconds",
        "ad_show_to_premium" to "PanelKnobs.adCap/ad_show_to_premium",
        "ad_show_to_trial" to "PanelKnobs.adCap/ad_show_to_trial",
        "premium_access_live_tv" to "PanelKnobs.premiumAccessAllowed/premium_access_live_tv",
        "premium_access_cast" to "PanelKnobs.premiumAccessAllowed/premium_access_cast",
        "premium_access_pure_cinema" to "PanelKnobs.premiumAccessAllowed/premium_access_pure_cinema",
    )

    fun maintenanceMessage(cfg: VipRemoteConfig): String? =
        if (cfg.maintenanceMode) cfg.forceUpdate.maintenanceMessage.takeIf { it.isNotBlank() } ?: "Maintenance in progress. Please try again later." else null

    fun forceUpdateMessage(cfg: VipRemoteConfig, versionCode: Int): String? =
        if (cfg.forceUpdate.forceUpdate && cfg.forceUpdate.latestVersionCode > 0 && versionCode < cfg.forceUpdate.latestVersionCode)
            cfg.forceUpdate.forceUpdateMessage.takeIf { it.isNotBlank() } ?: "Please update the app to continue." else null

    fun defaultRegion(c: PanelControl, userPick: String? = null) = userPick?.takeIf { it.isNotBlank() } ?: c.defaultRegion?.takeIf { it.isNotBlank() } ?: "desi_dubs"
    fun defaultAudioLanguage(c: PanelControl, userPick: String? = null) = userPick?.takeIf { it.isNotBlank() } ?: c.defaultAudioLanguage?.takeIf { it.isNotBlank() } ?: "hi"
    fun defaultSubtitleLanguage(c: PanelControl, userPick: String? = null) = userPick?.takeIf { it.isNotBlank() } ?: c.defaultSubtitleLanguage?.takeIf { it.isNotBlank() } ?: "en"
    fun subtitleDefaultOn(c: PanelControl, userPick: Boolean? = null) = userPick ?: ((c.subtitleDefaultOn ?: 1) != 0)
    fun autoplayNext(c: PanelControl, userPick: Boolean? = null) = userPick ?: ((c.autoplayNext ?: 1) != 0)
    fun configPollSeconds(c: PanelControl) = (c.configPollSeconds ?: 300).coerceIn(60, 3600)

    fun raceHosts(c: PanelControl) = (c.raceHosts ?: 3).coerceIn(1, 6)
    fun stallSwitchSeconds(c: PanelControl) = (c.stallSwitchSeconds ?: 10).coerceIn(3, 60)
    fun firstFrameTimeoutSeconds(c: PanelControl) = (c.firstFrameTimeoutSeconds ?: 8).coerceIn(3, 30)
    fun seekStepSeconds(c: PanelControl, userPick: Int? = null) = userPick ?: (c.seekStepSeconds ?: 10).coerceIn(5, 60)
    /** Live speed_max is x100 (400 = 4.0x); a user pick is capped, never raised. */
    fun speedMax(c: PanelControl, userPick: Float? = null): Float {
        val cap = ((c.speedMax ?: 400) / 100f).coerceIn(1f, 4f)
        return (userPick ?: cap).coerceIn(0.25f, cap)
    }

    fun downloadPartsMax(c: PanelControl, userPick: Int? = null) = minOf(userPick ?: Int.MAX_VALUE, (c.downloadPartsMax ?: 8).coerceIn(1, 16)).coerceAtLeast(1)
    fun downloadChunkMb(c: PanelControl) = (c.downloadChunkMb ?: 4).coerceIn(1, 16)
    fun maxParallelDownloads(c: PanelControl, userPick: Int? = null) = minOf(userPick ?: Int.MAX_VALUE, (c.maxParallelDownloads ?: 1).coerceIn(1, 3)).coerceAtLeast(1)
    fun downloadDefaultQuality(c: PanelControl, userPick: String? = null): String {
        val pick = userPick?.takeIf { it.isNotBlank() } ?: c.downloadDefaultQuality?.takeIf { it.isNotBlank() } ?: "480p"
        return if (pick in setOf("480p", "720p", "1080p")) pick else "480p"
    }

    fun searchMinChars(c: PanelControl) = (c.searchMinChars ?: 1).coerceIn(1, 5)
    fun searchResultLimit(c: PanelControl, userPick: Int? = null) = userPick ?: (c.searchResultLimit ?: 20).coerceIn(5, 100)
    fun searchPersonsEnabled(c: PanelControl) = (c.searchPersonsEnabled ?: 1) != 0
    fun suggestLimit(c: PanelControl) = (c.suggestLimit ?: 5).coerceIn(1, 20)
    fun catalogPageSize(c: PanelControl, userPick: Int? = null) = userPick ?: (c.catalogPageSize ?: 20).coerceIn(5, 100)

    fun adPrerollGapMin(c: PanelControl) = (c.adPrerollGapMin ?: 25).coerceIn(0, 1440)
    fun adNativeEveryPosters(c: PanelControl) = (c.adNativeEveryPosters ?: 12).coerceIn(0, 100)
    fun adDailyCap(c: PanelControl) = (c.adDailyCap ?: 0).coerceIn(0, 100)
    fun rewardedVipHours(c: PanelControl) = (c.rewardedVipHours ?: 4).coerceIn(0, 24)

    /** Ad place switch: exact panel 1 only; master Ads must also be on. */
    fun adPlacementOn(value: Int?) = value == 1
    fun adPlacementAllowed(masterAdsOn: Boolean, placeValue: Int?,
                           isPremium: Boolean, isTrial: Boolean,
                           showToPremium: Int?, showToTrial: Int?): Boolean {
        if (!masterAdsOn || !adPlacementOn(placeValue)) return false
        if (isPremium && showToPremium != 1) return false
        if (isTrial && !isPremium && showToTrial != 1) return false
        return true
    }
    fun adCap(value: Int?, default: Int, max: Int) = (value ?: default).coerceIn(0, max)


    /** Premium access mode: 0 free, 1 premium, 2 trial+premium, 3 off/hidden. Default free. */
    fun premiumAccessMode(mode: Int?) = (mode ?: 0).coerceIn(0, 3)
    fun premiumAccessAllowed(mode: Int?, isPremium: Boolean, isTrial: Boolean = false): Boolean =
        when (premiumAccessMode(mode)) { 0 -> true; 1 -> isPremium; 2 -> isPremium || isTrial; else -> false }
    fun audioBoostMaxPct(c: PanelControl) = (c.audioBoostMaxPct ?: 200).coerceIn(100, 200)
    fun videoEnhanceDefault(c: PanelControl) = (c.videoEnhanceDefault ?: 0).coerceIn(0, 3)
    fun subtitleStyleDefault(c: PanelControl) = (c.subtitleStyleDefault ?: 0).coerceIn(0, 9)
    fun prewarmNextEnabled(c: PanelControl) = (c.prewarmNextEnabled ?: 1) != 0
    fun downloadQualityCapFree(c: PanelControl) = (c.downloadQualityCapFree ?: 1080).coerceIn(480, 2160)
    /** Future toggles fail closed: only exact panel 1 enables; null/0/other = off. */
    fun futureToggle(value: Int?) = value == 1
    fun trackingAllowed(c: PanelControl, userConsented: Boolean) = futureToggle(c.futureTrackingEnabled) && userConsented
    fun loginAllowed(c: PanelControl) = futureToggle(c.futureLoginEnabled)
    enum class SmsOtpMode { OFF, MANUAL, SMS_RETRIEVER, SMS_USER_CONSENT }
    /** Retriever first, User Consent second, manual OTP fallback; all panel-off by default. */
    fun smsOtpMode(c: PanelControl): SmsOtpMode = when {
        !loginAllowed(c) || !futureToggle(c.futureLoginOtpEnabled) -> SmsOtpMode.OFF
        futureToggle(c.futureSmsRetrieverEnabled) -> SmsOtpMode.SMS_RETRIEVER
        futureToggle(c.futureSmsUserConsentEnabled) -> SmsOtpMode.SMS_USER_CONSENT
        else -> SmsOtpMode.MANUAL
    }
    /** Broad SMS/call permissions are never a panel option. */
    fun broadSmsPermissionAllowed() = false
    fun broadCallPermissionAllowed() = false
    fun permissionPromptAllowed(c: PanelControl, specific: Int?) =
        futureToggle(c.futurePermissionsEnabled) && futureToggle(specific)
    fun playEnabled(c: PanelControl) = (c.killSwitchPlay ?: 0) == 0
    fun downloadsEnabled(c: PanelControl) = (c.killSwitchDownload ?: 0) == 0
}
