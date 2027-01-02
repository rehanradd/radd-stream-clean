package com.raddstream.app.data

import com.raddstream.app.network.models.AppTuning
import com.raddstream.app.network.PanelKnobs
import com.raddstream.app.network.models.PanelControl

/**
 * Panel control-plane values, resolved for app consumers (18 Dec 2026).
 *
 * The panel is the operator's routine-change surface: a value saved there
 * rides remote-config (`app_tuning{}` + `control{}`) and must change the
 * app on next refresh with no APK change. User pick beats panel default:
 * every consumer here is a DEFAULT (seek step, subtitle size when the
 * viewer never set one, region when never chosen), never an override of
 * a viewer's own stored choice. Out-of-range panel values clamp to the
 * shipped safe range instead of breaking a screen.
 */
data class PanelControlState(
    val seekSeconds: Int = 10,
    val subtitleSizeSp: Int = 16,
    val railCards: Int = 20,
    val searchSuggestions: Int = 5,
    val adultGate: Boolean = true,
    val externalSubsEnabled: Boolean = true,
    val downloadWifiOnlyDefault: Boolean = false,
    val defaultRegion: String = UserRegion.DEFAULT,
    val defaultAudioLanguage: String = "hi",
    val defaultSubtitleLanguage: String = "en",
    val subtitleDefaultOn: Boolean = true,
    val autoplayNext: Boolean = true,
    val configPollSeconds: Int = 300,
    val stallSwitchSeconds: Int = 6,
    val firstFrameTimeoutSeconds: Int = 9,
    val regionOrder: List<String> = emptyList(),
    val catalogPageSize: Int = 20,
    val raceHosts: Int = 3,
    val speedMax: Float = 4f,
    val downloadPartsMax: Int = 8,
    val downloadChunkMb: Int = 4,
    val maxParallelDownloads: Int = 2,
    val downloadDefaultQuality: String = "480p",
    val searchMinChars: Int = 1,
    val searchResultLimit: Int = 20,
    val searchPersonsEnabled: Boolean = true,
    val adPrerollGapMin: Int = 25,
    val adNativeEveryPosters: Int = 12,
    val adDailyCap: Int = 0,
    val rewardedVipHours: Int = 4,
    /** Admin payment controls; plans{} wins when served, else these. */
    val paymentMonthlyDays: Int = 30,
    val paymentYearlyDays: Int = 365,
    val paymentClaimExpiryDays: Int = 7,
    val supportWhatsappUrl: String = "",
    val supportTelegramUrl: String = "",
    val supportSlaText: String = "",
    val pushEnabled: Boolean = false,
    val pushProvider: String = "none",
    val pushPromptEnabled: Boolean = false,
    val playEnabled: Boolean = true,
    val downloadsEnabled: Boolean = true,
    /** Shell order from panel home_section_order; empty = shipped order. */
    val homeSectionOrder: List<String> = emptyList(),
    /** Premium feature -> mode (0 free, 1 premium, 2 trial+premium, 3 off). Missing = free. */
    val premiumAccessModes: Map<String, Int> = emptyMap(),
    val audioBoostMaxPct: Int = 200,
    val videoEnhanceDefault: Int = 0,
    val subtitleStyleDefault: Int = 0,
    val prewarmNextEnabled: Boolean = true,
    val frameFreezeDecoderFallbackEnabled: Boolean = true,
    /** Panel ranking.prewarm_count cap for host-race titles; 0 = off. */
    val prewarmCount: Int = 12,
    val downloadQualityCapFree: Int = 1080,
    val futureGates: Map<String, Boolean> = emptyMap(),
    /** App Design puppet tokens + safe-rule outcomes. */
    val design: AppDesignTokens = AppDesignTokens(),
) {
    fun futureGateEnabled(key: String): Boolean = futureGates[key] == true

    fun premiumAllowed(feature: String, isPremium: Boolean, isTrial: Boolean = false): Boolean =
        design.premiumForAll ||
            PanelKnobs.premiumAccessAllowed(premiumAccessModes[feature], isPremium, isTrial)

    val seekMs: Long get() = seekSeconds.coerceIn(5, 60) * 1_000L

    /** 16sp is the shipped 100%; panel sp maps linearly, clamped 50-200%. */
    val subtitleSizePercentDefault: Int
        get() = (subtitleSizeSp.coerceIn(10, 32) * 100 / 16).coerceIn(50, 200)
}

object PanelControlPolicy {
    fun resolve(
        tuning: AppTuning,
        control: PanelControl,
        regionOrder: List<String> = emptyList(),
        homeSectionOrder: List<String> = emptyList(),
        rules: List<com.raddstream.app.network.models.VipSafeRule> = emptyList(),
        codec: com.raddstream.app.network.models.VipCodecConfig? = null,
        branding: com.raddstream.app.network.models.VipBrandingConfig? = null,
        safety: com.raddstream.app.network.models.VipConfigSafety? = null,
        installKey: String = "",
        detail: com.raddstream.app.network.models.VipDetailConfig? = null,
        ads: com.raddstream.app.network.models.VipRemoteAds? = null,
        premiumForAll: Boolean = false,
        premiumEnabled: Boolean = false,
        premiumLocks: com.raddstream.app.network.models.VipPremiumLocks? = null,
        premiumTrialDays: Int? = null,
        premiumFreeEpisodes: Int? = null,
        premiumFreeQualityCap: String? = null,
        premiumFreeDownloadLimit: Int? = null,
        premiumFreeMyListLimit: Int? = null,
        premiumFreeLiveTvLimit: Int? = null,
        premiumPriceText: String? = null,
        premiumTrialEnabled: Boolean? = null,
        ranking: com.raddstream.app.network.models.RankingTuning? = null,
    ): PanelControlState = PanelControlState(
        // control seek_step_s is the newer knob; app_tuning seek_seconds
        // is the older spelling. Either panel save must work.
        seekSeconds = if (control.seekStepSeconds != null) PanelKnobs.seekStepSeconds(control) else (tuning.seekSeconds ?: 10).coerceIn(5, 60),
        subtitleSizeSp = (tuning.subtitleSizeSp ?: 16).coerceIn(10, 32),
        railCards = (tuning.railCards ?: 20).coerceIn(3, 50),
        searchSuggestions = if (control.suggestLimit != null) PanelKnobs.suggestLimit(control) else (tuning.searchSuggestions ?: 5).coerceIn(1, 20),
        adultGate = (tuning.adultGate ?: 1) != 0,
        externalSubsEnabled = (tuning.externalSubsEnabled ?: 1) != 0,
        downloadWifiOnlyDefault = (tuning.downloadWifiOnlyDefault ?: 0) != 0,
        defaultRegion = UserRegion.normalize(PanelKnobs.defaultRegion(control)),
        defaultAudioLanguage = PanelKnobs.defaultAudioLanguage(control),
        defaultSubtitleLanguage = PanelKnobs.defaultSubtitleLanguage(control),
        subtitleDefaultOn = PanelKnobs.subtitleDefaultOn(control),
        autoplayNext = PanelKnobs.autoplayNext(control),
        configPollSeconds = PanelKnobs.configPollSeconds(control),
        stallSwitchSeconds = PanelKnobs.stallSwitchSeconds(control),
        firstFrameTimeoutSeconds = PanelKnobs.firstFrameTimeoutSeconds(control),
        regionOrder = regionOrder,
        catalogPageSize = PanelKnobs.catalogPageSize(control),
        raceHosts = PanelKnobs.raceHosts(control),
        speedMax = PanelKnobs.speedMax(control),
        downloadPartsMax = PanelKnobs.downloadPartsMax(control),
        downloadChunkMb = PanelKnobs.downloadChunkMb(control),
        maxParallelDownloads = PanelKnobs.maxParallelDownloads(control),
        downloadDefaultQuality = PanelKnobs.downloadDefaultQuality(control),
        searchMinChars = PanelKnobs.searchMinChars(control),
        searchResultLimit = PanelKnobs.searchResultLimit(control),
        searchPersonsEnabled = PanelKnobs.searchPersonsEnabled(control),
        adPrerollGapMin = PanelKnobs.adPrerollGapMin(control),
        adNativeEveryPosters = PanelKnobs.adNativeEveryPosters(control),
        adDailyCap = PanelKnobs.adDailyCap(control),
        rewardedVipHours = PanelKnobs.rewardedVipHours(control),
        paymentMonthlyDays = (control.paymentMonthlyDays ?: 30).coerceIn(1, 3650),
        paymentYearlyDays = (control.paymentYearlyDays ?: 365).coerceIn(1, 3650),
        paymentClaimExpiryDays = (control.paymentClaimExpiryDays ?: 7).coerceIn(1, 90),
        supportWhatsappUrl = control.supportWhatsappUrl?.trim()
            ?.takeIf { it.startsWith("https://") } ?: "",
        supportTelegramUrl = control.supportTelegramUrl?.trim()
            ?.takeIf { it.startsWith("https://") } ?: "",
        supportSlaText = control.supportSlaText?.trim()?.take(200) ?: "",
        pushEnabled = (control.pushEnabled ?: 0) != 0,
        pushProvider = control.pushProvider?.trim()?.lowercase()
            ?.takeIf { it == "fcm" } ?: "none",
        pushPromptEnabled = (control.pushPromptEnabled ?: 0) != 0,
        playEnabled = PanelKnobs.playEnabled(control),
        downloadsEnabled = PanelKnobs.downloadsEnabled(control),
        homeSectionOrder = homeSectionOrder.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(24),
        premiumAccessModes = mapOf(
            "quality" to control.premiumAccessQuality, "download" to control.premiumAccessDownload,
            "offline" to control.premiumAccessOffline, "no_ads" to control.premiumAccessNoAds,
            "early" to control.premiumAccessEarly, "uhd_hdr" to control.premiumAccessUhdHdr,
            "live_sports" to control.premiumAccessLiveSports, "ai_dub_sub" to control.premiumAccessAiDubSub,
            "request_title" to control.premiumAccessRequestTitle,
            "priority_support" to control.premiumAccessPrioritySupport,
            "download_720" to control.premiumAccessDownload720,
            "download_1080" to control.premiumAccessDownload1080,
            "audio_boost" to control.premiumAccessAudioBoost,
            "video_enhance" to control.premiumAccessVideoEnhance,
            "subtitle_style" to control.premiumAccessSubtitleStyle,
            "prewarm_next" to control.premiumAccessPrewarmNext,
            "fast_start" to control.premiumAccessFastStart,
            "live_tv" to control.premiumAccessLiveTv,
            "pure_cinema" to control.premiumAccessPureCinema,
        ).mapValues { PanelKnobs.premiumAccessMode(it.value) },
        audioBoostMaxPct = PanelKnobs.audioBoostMaxPct(control),
        videoEnhanceDefault = PanelKnobs.videoEnhanceDefault(control),
        subtitleStyleDefault = PanelKnobs.subtitleStyleDefault(control),
        prewarmNextEnabled = PanelKnobs.prewarmNextEnabled(control),
        frameFreezeDecoderFallbackEnabled =
            PanelKnobs.frameFreezeDecoderFallbackEnabled(control),
        prewarmCount = (ranking?.prewarmCount ?: 12).coerceIn(0, 20),
        downloadQualityCapFree = PanelKnobs.downloadQualityCapFree(control),
        futureGates = mapOf(
            "future_login_enabled" to ((control.futureLoginEnabled ?: 0) != 0),
            "future_login_otp_enabled" to ((control.futureLoginOtpEnabled ?: 0) != 0),
            "future_permission_camera_mic_enabled" to ((control.futurePermissionCameraMicEnabled ?: 0) != 0),
            "future_permission_contacts_enabled" to ((control.futurePermissionContactsEnabled ?: 0) != 0),
            "future_permission_location_enabled" to ((control.futurePermissionLocationEnabled ?: 0) != 0),
            "future_permission_media_enabled" to ((control.futurePermissionMediaEnabled ?: 0) != 0),
            "future_permission_notifications_enabled" to ((control.futurePermissionNotificationsEnabled ?: 0) != 0),
            "future_permissions_enabled" to ((control.futurePermissionsEnabled ?: 0) != 0),
            "future_sms_retriever_enabled" to ((control.futureSmsRetrieverEnabled ?: 0) != 0),
            "future_sms_user_consent_enabled" to ((control.futureSmsUserConsentEnabled ?: 0) != 0),
            "future_tracking_enabled" to (control.futureTrackingEnabled == 1),
            // Persisted so a cold start before the first poll keeps
            // the last panel beacon verdict; ranking{} mirror only
            // fills in when control{} omits the key (explicit 0 kills).
            "ranking_beacon_enabled" to
                ((control.rankingBeaconEnabled ?: ranking?.beaconEnabled) == 1),
        ),
        design = run {
            val cal = java.util.Calendar.getInstance()
            PanelKnobs.designTokens(
                control, rules,
                hour = cal.get(java.util.Calendar.HOUR_OF_DAY),
                weekday = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1,
                date = "%04d-%02d-%02d".format(
                    cal.get(java.util.Calendar.YEAR),
                    cal.get(java.util.Calendar.MONTH) + 1,
                    cal.get(java.util.Calendar.DAY_OF_MONTH)),
                language = PanelKnobs.defaultAudioLanguage(control),
                codec = codec, branding = branding, safety = safety,
                installKey = installKey,
                detail = detail, ads = ads, premiumForAll = premiumForAll,
                premiumEnabled = premiumEnabled, premiumLocks = premiumLocks,
                premiumTrialDays = premiumTrialDays,
                premiumFreeEpisodes = premiumFreeEpisodes,
                premiumFreeQualityCap = premiumFreeQualityCap,
                premiumFreeDownloadLimit = premiumFreeDownloadLimit,
                premiumFreeMyListLimit = premiumFreeMyListLimit,
                premiumFreeLiveTvLimit = premiumFreeLiveTvLimit,
                premiumPriceText = premiumPriceText,
                premiumTrialEnabled = premiumTrialEnabled,
            )
        },
    )

    /**
     * Region cards in the operator's order. Panel spellings (desi/global/
     * korean/anime) map onto the app's three region ids; unknown words are
     * ignored and unnamed cards keep their shipped order behind named ones,
     * so a half-written order can never drop a card.
     */
    fun orderedRegions(order: List<String>): List<RegionChoice> {
        val alias = mapOf(
            "desi" to UserRegion.DESI_DUBS, "desi_dubs" to UserRegion.DESI_DUBS,
            "hindi" to UserRegion.DESI_DUBS, "urdu" to UserRegion.DESI_DUBS,
            "korean" to UserRegion.EAST_ASIAN, "anime" to UserRegion.EAST_ASIAN,
            "east_asian" to UserRegion.EAST_ASIAN, "east-asian" to UserRegion.EAST_ASIAN,
            "global" to UserRegion.INTERNATIONAL, "international" to UserRegion.INTERNATIONAL,
            "hollywood" to UserRegion.INTERNATIONAL,
        )
        val named = order.mapNotNull { alias[it.trim().lowercase()] }.distinct()
        if (named.isEmpty()) return RegionChoices.ALL
        val byId = RegionChoices.ALL.associateBy { it.id }
        return named.mapNotNull { byId[it] } + RegionChoices.ALL.filter { it.id !in named }
    }

    /** Hero slides: panel hero_max wins; 0 hides; no hidden app cap of 5. */
    fun heroLimit(heroMax: Int): Int = heroMax.coerceIn(0, 20)
}
