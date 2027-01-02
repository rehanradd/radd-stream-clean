package com.raddstream.app.data

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Server-driven design tokens (owner order 23 Dec 2026): the app is a
 * shell, the admin panel is the puppet master. Defaults are exactly
 * the shipped look; a missing/bad config value keeps the default, so
 * the panel can only restyle, never break, the app.
 */
data class IconSpec(
    val icon: String = "",
    val url: String = "",
    val color: String = "",
    val show: Boolean = true,
)

data class AppDesignTokens(
    val brandColor: String = "#2BC79A",
    val accentColor: String = "#2BC79A",
    val backgroundColor: String = "#0B0F10",
    val surfaceColor: String = "#141A1D",
    val textColor: String = "#F2F5F4",
    val mutedColor: String = "#8A9793",
    val onBrandColor: String = "#00281D",
    val buttonHeightDp: Int = 44,
    val buttonMinWidthDp: Int = 120,
    val buttonPaddingHDp: Int = 20,
    val buttonTextSp: Int = 14,
    val buttonRadiusDp: Int = 10,
    val cardRadiusDp: Int = 12,
    val posterRadiusDp: Int = 8,
    val posterAspectX100: Int = 67,
    val spacingScalePct: Int = 100,
    val fontScalePct: Int = 100,
    val heroHeightDp: Int = 300,
    val railTitleSp: Int = 15,
    val bottomBarHeightDp: Int = 52,
    val iconSizeDp: Int = 22,
    val chipRadiusDp: Int = 8,
    val bottomBarShow: Boolean = true,
    val tabLabelsShow: Boolean = true,
    val tabIconsShow: Boolean = true,
    val tabOrder: List<String> = listOf("home", "live_tv", "downloads", "my_list", "profile"),
    val tabShow: Map<String, Boolean> = emptyMap(),
    val tabLabels: Map<String, String> = emptyMap(),
    val icons: Map<String, IconSpec> = emptyMap(),
    /** feature_show_* gates; missing = show. */
    val features: Map<String, Boolean> = emptyMap(),
    // Safe-rules outcomes (whitelist actions only, unknown ignored).
    val bannerText: String = "",
    val toastText: String = "",
    val openScreen: String = "",
    val hiddenSections: Set<String> = emptySet(),
    val sectionOrderOverride: List<String> = emptyList(),
    val adsOverride: Boolean? = null,
    val trailerOverride: Boolean? = null,
    // User Helper Mode panel limits (user consent still required).
    val helperEnabled: Boolean = false,
    val helperWifiOnlyDefault: Boolean = false,
    val helperChargingOnlyDefault: Boolean = false,
    val helperDailyCap: Int = 50,
    val helperDataMbDay: Int = 5,
    val helperBatteryMinPct: Int = 0,
    val helperRewardEnabled: Boolean = false,
    val helperRewardHoursPerDay: Int = 4,
    val helperRewardRequiredTasks: Int = 10,
    val helperRewardRequiredMinutes: Int = 0,
    val premiumForAll: Boolean = false,
    /** Master premium switch; OFF = all locks hidden/free (22:47). */
    // Fail closed before first config: shipped plan limits apply
    // until a signed panel body positively turns premium off.
    val premiumEnabled: Boolean = true,
    /** Saved lock rules, comma lists; inactive while master OFF. */
    val premiumLockedTitles: String = "",
    val premiumFreeTitles: String = "",
    val premiumLockedSeasons: String = "",
    val premiumFreeSeasons: String = "",
    val premiumLockedEpisodes: String = "",
    val premiumFreeEpisodes: String = "",
    val premiumLockedQualities: String = "",
    val premiumFreeQualities: String = "",
    // Lane 4: Detail trailer hero (panel detail{}; default backdrop).
    val trailerEnabled: Boolean = true,
    val trailerAutoplay: Boolean = true,
    val trailerMuted: Boolean = true,
    /** 0 backdrop, 1 trailer, 2 poster. */
    val detailHeroMode: Int = 1,
    val homeHeroTrailer: Boolean = false,
    // Lane 4: ad placements (panel ads{}; every place OFF by default).
    val adsMasterEnabled: Boolean = false,
    /**
     * APK4761 gambling-banner gate: true only when a real ad provider
     * binding is compiled in AND its category exclusions (gambling
     * first) are proven. This build binds NoAdProvider, so panel
     * values alone — master, placement, unit id, safe-rule override —
     * can never paint an ad card/banner in the app UI. PanelKnobs
     * never sets this; only a future provider lane in code may.
     */
    val adsProviderBound: Boolean = false,
    val adPlacements: Map<String, Boolean> = emptyMap(),
    val adEvery: Map<String, Int> = emptyMap(),
    val adShowToPremium: Boolean = false,
    val adShowToTrial: Boolean = false,
    /** Inventory presence only; network ids never ride the tokens. */
    val adNativeInventory: Boolean = false,
    val adRewardedInventory: Boolean = false,
    val adInterstitialInventory: Boolean = false,
    /** Premium feature -> mode (0 free, 1 premium, 2 trial+premium, 3 off). */
    val premiumAccessModes: Map<String, Int> = emptyMap(),
    // Branding/text (blank = shipped default text everywhere).
    val appName: String = "",
    val headerTitle: String = "",
    val tagline: String = "",
    val aboutText: String = "",
    val supportText: String = "",
    val supportUrl: String = "",
    val privacyText: String = "",
    val termsText: String = "",
    val emptyText: String = "",
    val welcomeText: String = "",
    val updateText: String = "",
    val maintenanceText: String = "",
    val playLabel: String = "",
    val downloadLabel: String = "",
    val headerLogoUrl: String = "",
    val settingsTitle: String = "",
    val aboutTitle: String = "",
    val contactTitle: String = "",
    val contactText: String = "",
    val supportTitle: String = "",
    val supportEmail: String = "",
    val privacyTitle: String = "",
    val privacyUrl: String = "",
    val termsTitle: String = "",
    val termsUrl: String = "",
    val emptyTitle: String = "",
    val emptyButton: String = "",
    val welcomeTitle: String = "",
    val onboardingTitle: String = "",
    val onboardingText: String = "",
    val onboardingButton: String = "",
    val footerText: String = "",
    val trailerLabel: String = "",
    val myListLabel: String = "",
    val retryLabel: String = "",
    val searchHint: String = "",
    val configSignature: String = "",
    val configApplyRule: String = "",
    val codecPackVersionName: String = "",
    val codecAutoBackground: Boolean = true,
    val codecFirstSetupOnly: Boolean = true,
    
    
    val codecSetupTitle: String = "",
    
    
    val codecReadyText: String = "",
    val codecFailedText: String = "",
    val codecPromptTitle: String = "",
    val codecPromptText: String = "",
    val codecPromptButton: String = "",
    val codecPromptLater: String = "",
    // Config safety meta.
    val configSchemaVersion: Int = 1,
    val configVersion: Int = 0,
    val configRolloutPct: Int = 100,
    val configTestDevice: Boolean = false,
    val configKillSwitch: Boolean = false,
    // Codec pack (optional FFmpeg pack; bundled decoder stays today).
    val codecPackEnabled: Boolean = false,
    val codecPackVersion: Int = 0,
    val codecPackUrl: String = "",
    val codecPackSha256: String = "",
    val codecPackSizeMb: Int = 0,
    val codecPackSignature: String = "",
    // Lane3: panel codec{} truth (exact bytes, rollout, wifi, texts).
    val codecPackSizeBytes: Long = 0,
    val codecPackRolloutPct: Int = 100,
    val codecPackWifiOnly: Boolean = true,
    val codecSetupText: String = "",
    val codecWaitingText: String = "",
    /**
     * Per-ABI codec packs (Lane1), one line per ABI:
     * abi|url|sizeBytes|sha256|signature joined by newline.
     * Empty = legacy single pack fields above (old server).
     */
    val codecPacks: String = "",
) {
    // Premium/Free plan: body vars, NOT ctor params. This class
    // already carries ~137 ctor params; +8 pushed copy()/ctor
    // invocation toward the DEX register limit (same VerifyError
    // class as VipRemoteConfig e4182f8). Defaults shipped; admin
    // overrides assigned by PanelKnobs/decode after construction.
    var premiumTrialDays: Int = 7
    var premiumFreeEpisodeLimit: Int = 3
    var premiumFreeQualityCap: String = "720p"
    var premiumFreeDownloadLimit: Int = 3
    var premiumFreeMyListLimit: Int = 20
    var premiumFreeLiveTvLimit: Int = 20
    var premiumPriceText: String = ""
    var premiumTrialEnabled: Boolean = true
    // Ads adapter body vars (DEX, same reason as plan vars above).
    var adsKillSwitch: Boolean = false
    var adsEligible: Boolean = false
    var adsProvider: String = ""
    var houseAdTitle: String = ""
    var houseAdSubtitle: String = ""
    /** House click target word (premium/vpn/sponsor) + https URL
     *  from server config only; blank URL = no external click. */
    var houseAdTarget: String = "premium"
    var houseAdUrl: String = ""
    /** Panel caps for card impressions; 0 = shipped ceiling. */
    var adDailyCap: Int = 0
    var adHourlyCap: Int = 0
    var adSessionCap: Int = 0

    fun featureShown(key: String): Boolean = features[key] != false

    /** Owner-removed pieces (home Live header, Detail Like/Share):
     *  only an explicit panel ON arms them — missing/pre-config
     *  must never flash them back. */
    fun featureArmed(key: String): Boolean = features[key] == true
    fun tabShown(id: String): Boolean = tabShow[id] != false
    fun tabLabel(id: String, fallback: String): String =
        tabLabels[id]?.takeIf { it.isNotBlank() } ?: fallback
    fun icon(target: String): IconSpec = icons[target] ?: IconSpec()

    /** Trailer offered only when panel feature + rule override allow. */
    fun trailerShown(): Boolean =
        featureShown("trailer") && trailerOverride != false

    /** Trailer replaces the Detail hero: panel global on, hero_mode=1,
     *  and this title carries a trailer_url (per-title truth). */
    fun trailerHeroOn(trailerUrl: String?): Boolean =
        trailerShown() && trailerEnabled && detailHeroMode == 1 &&
            !trailerUrl.isNullOrBlank()

    /** Trailer may be offered (button) even when hero stays backdrop. */
    fun trailerOffered(trailerUrl: String?): Boolean =
        trailerShown() && trailerEnabled && detailHeroMode != 2 &&
            !trailerUrl.isNullOrBlank()

    /**
     * One ad placement may render. Fail-closed: a bound provider
     * (none in this build — see [adsProviderBound]), the master
     * switch, the placement itself, and configured inventory must
     * all be on. A safe rule may kill ads, never arm them over a
     * master OFF. Premium and premium-for-all viewers see nothing
     * unless the panel shows ads to premium; trial likewise.
     */
    fun adPlacementVisible(
        placement: String,
        viewer: AdViewerState,
    ): Boolean {
        // Unknown viewer (store not answered yet) hides: treated as
        // premium, and show-to-premium does not override unknown.
        if (!viewer.known) return false
        // Rewarded ad-free pass is its own promise; the panel's
        // show-to-premium/trial switches never break it.
        if (viewer.adFreeRewarded) return false
        if (!adsProviderBound) return false
        if (!adsMasterEnabled || adsKillSwitch || !adsEligible) {
            return false
        }
        if (adsOverride == false) return false
        if (adPlacements[placement] != true) return false
        // No mid-roll ever; no pre-roll delay to first frame.
        if (placement == "player_midroll" ||
            placement == "player_preroll"
        ) return false
        // Card caps apply to house/native paints too.
        if (!AdImpressionCaps.canShow(
                adDailyCap, adHourlyCap, adSessionCap)
        ) return false
        val inventory = when (placement) {
            "rewarded_vip", "rewarded_download" -> adRewardedInventory
            "app_open", "next_episode", "player_preroll", "player_pause",
            "download_click" ->
                adInterstitialInventory
            else -> adNativeInventory
        }
        if (!inventory) return false
        // premium_access_no_ads: mode premium/trial/off hides ads
        // for viewers the mode admits (free mode = ads as before).
        if ((premiumAccessModes["no_ads"] ?: 0) != 0 &&
            premiumAllowed("no_ads", viewer.isPremium, viewer.isTrial)
        ) return false
        // Premium/trial never see ads (owner monetization rule);
        // panel show_to_premium/show_to_trial cannot override.
        val effectivePremium = viewer.isPremium || premiumForAll
        if (effectivePremium) return false
        if (viewer.isTrial) return false
        return true
    }

    /** Premium gate from panel config; premium-for-all = free for all
     *  (backend serves access all-zero in that state). Default free. */
    fun premiumAllowed(
        feature: String,
        isPremium: Boolean = false,
        isTrial: Boolean = false,
    ): Boolean {
        if (premiumForAll) return true
        return when ((premiumAccessModes[feature] ?: 0).coerceIn(0, 3)) {
            0 -> true
            1 -> isPremium
            2 -> isPremium || isTrial
            else -> false
        }
    }

    /** One-string DataStore codec; every value URL-encoded. */
    fun encode(): String {
        val parts = mutableListOf<String>()
        fun put(k: String, v: Any?) {
            parts += k + "=" + URLEncoder.encode(v.toString(), "UTF-8")
        }
        put("brand", brandColor); put("accent", accentColor)
        put("bg", backgroundColor); put("surface", surfaceColor)
        put("text", textColor); put("muted", mutedColor)
        put("onbrand", onBrandColor)
        put("bh", buttonHeightDp); put("bw", buttonMinWidthDp)
        put("bp", buttonPaddingHDp); put("bt", buttonTextSp)
        put("br", buttonRadiusDp); put("cr", cardRadiusDp)
        put("pr", posterRadiusDp); put("pa", posterAspectX100)
        put("sp", spacingScalePct); put("fs", fontScalePct)
        put("hero", heroHeightDp); put("rail", railTitleSp)
        put("barh", bottomBarHeightDp); put("icon", iconSizeDp)
        put("chip", chipRadiusDp)
        put("bar", if (bottomBarShow) 1 else 0)
        put("labels", if (tabLabelsShow) 1 else 0)
        put("icons_show", if (tabIconsShow) 1 else 0)
        put("order", tabOrder.joinToString(","))
        tabShow.forEach { (k, v) -> put("tabshow_$k", if (v) 1 else 0) }
        tabLabels.forEach { (k, v) -> put("tablabel_$k", v) }
        icons.forEach { (k, v) ->
            put("icon_$k", listOf(v.icon, v.url, v.color,
                if (v.show) "1" else "0").joinToString("|"))
        }
        features.forEach { (k, v) -> put("feat_$k", if (v) 1 else 0) }
        put("banner", bannerText); put("toast", toastText)
        put("open", openScreen)
        put("hidden", hiddenSections.joinToString(","))
        put("secorder", sectionOrderOverride.joinToString(","))
        put("adsov", adsOverride?.let { if (it) 1 else 0 } ?: "")
        put("trailov", trailerOverride?.let { if (it) 1 else 0 } ?: "")
        put("henabled", if (helperEnabled) 1 else 0)
        put("hwifi", if (helperWifiOnlyDefault) 1 else 0)
        put("hcharge", if (helperChargingOnlyDefault) 1 else 0)
        put("hcap", helperDailyCap); put("hdata", helperDataMbDay)
        put("hbatt", helperBatteryMinPct)
        put("hrew", if (helperRewardEnabled) 1 else 0)
        put("hrew_h", helperRewardHoursPerDay)
        put("hrew_t", helperRewardRequiredTasks)
        put("hrew_m", helperRewardRequiredMinutes)
        put("pall", if (premiumForAll) 1 else 0)
        put("prem_on", if (premiumEnabled) 1 else 0)
        put("prem_lt", premiumLockedTitles); put("prem_ft", premiumFreeTitles)
        put("prem_ls", premiumLockedSeasons); put("prem_fs", premiumFreeSeasons)
        put("prem_le", premiumLockedEpisodes); put("prem_fe", premiumFreeEpisodes)
        put("prem_lq", premiumLockedQualities); put("prem_fq", premiumFreeQualities)
        put("prem_trial_d", premiumTrialDays); put("prem_free_ep", premiumFreeEpisodeLimit)
        put("prem_free_q", premiumFreeQualityCap); put("prem_free_dl", premiumFreeDownloadLimit)
        put("prem_free_ml", premiumFreeMyListLimit); put("prem_free_live", premiumFreeLiveTvLimit)
        put("prem_price", premiumPriceText); put("prem_trial_on", if (premiumTrialEnabled) 1 else 0)
        put("tren", if (trailerEnabled) 1 else 0)
        put("trauto", if (trailerAutoplay) 1 else 0)
        put("trmute", if (trailerMuted) 1 else 0)
        put("trhero", detailHeroMode.coerceIn(0, 2))
        put("trhome", if (homeHeroTrailer) 1 else 0)
        put("admaster", if (adsMasterEnabled) 1 else 0)
        adPlacements.forEach { (k, v) -> put("adplace_$k", if (v) 1 else 0) }
        adEvery.forEach { (k, v) -> put("adevery_$k", v.coerceIn(0, 1000)) }
        put("adprem", if (adShowToPremium) 1 else 0)
        put("adtrial", if (adShowToTrial) 1 else 0)
        put("adnat", if (adNativeInventory) 1 else 0)
        put("adrew", if (adRewardedInventory) 1 else 0)
        put("adint", if (adInterstitialInventory) 1 else 0)
        put("adbound", if (adsProviderBound) 1 else 0)
        put("adkill", if (adsKillSwitch) 1 else 0)
        put("adelig", if (adsEligible) 1 else 0)
        put("adprov", adsProvider.take(32))
        put("adhouse_t", houseAdTitle.take(80))
        put("adhouse_s", houseAdSubtitle.take(120))
        put("adhouse_target", houseAdTarget.take(32))
        put("adhouse_url", houseAdUrl.take(1000))
        put("adcap_d", adDailyCap.coerceIn(0, 1000))
        put("adcap_h", adHourlyCap.coerceIn(0, 1000))
        put("adcap_s", adSessionCap.coerceIn(0, 1000))
        premiumAccessModes.forEach { (k, v) ->
            put("premmode_$k", v.coerceIn(0, 3))
        }
        put("bname", appName); put("bheader", headerTitle)
        put("btag", tagline); put("babout", aboutText)
        put("bsup", supportText); put("bsupurl", supportUrl)
        put("bpriv", privacyText); put("bterms", termsText)
        put("tempty", emptyText); put("twelcome", welcomeText)
        put("tupdate", updateText); put("tmaint", maintenanceText)
        put("tplay", playLabel); put("tdl", downloadLabel)
        put("cfgschema", configSchemaVersion)
        put("cfgver", configVersion); put("cfgroll", configRolloutPct)
        put("cfgtest", if (configTestDevice) 1 else 0)
        put("cfgkill", if (configKillSwitch) 1 else 0)
        put("codecon", if (codecPackEnabled) 1 else 0)
        put("codecver", codecPackVersion); put("codecurl", codecPackUrl)
        put("codecsha", codecPackSha256); put("codecsize", codecPackSizeMb)
        put("codecsig", codecPackSignature)
        put("codecbytes", codecPackSizeBytes)
        put("codecroll", codecPackRolloutPct)
        put("codecwifi", if (codecPackWifiOnly) 1 else 0)
        put("codecsetup", codecSetupText); put("codecwait", codecWaitingText)
        put("codecpaks", codecPacks)
        put("blogo", headerLogoUrl); put("bsettitle", settingsTitle)
        put("babtitle", aboutTitle); put("bcontitle", contactTitle)
        put("bcontext", contactText); put("bsuptitle", supportTitle)
        put("bsupemail", supportEmail); put("bprivtitle", privacyTitle)
        put("bprivurl", privacyUrl); put("btermstitle", termsTitle)
        put("btermsurl", termsUrl); put("temptytitle", emptyTitle)
        put("temptybtn", emptyButton); put("twelcometitle", welcomeTitle)
        put("tonbtitle", onboardingTitle); put("tonbtext", onboardingText)
        put("tonbbtn", onboardingButton); put("bfooter", footerText)
        put("ttrailer", trailerLabel)
        put("tmylist", myListLabel); put("tretry", retryLabel)
        put("tsearchhint", searchHint); put("cfgsig", configSignature)
        put("cfgapply", configApplyRule)
        put("codecvername", codecPackVersionName)
        put("codecauto", if (codecAutoBackground) 1 else 0)
        put("codecfirst", if (codecFirstSetupOnly) 1 else 0)
        put("codecsettitle", codecSetupTitle)
        put("codecready", codecReadyText)
        put("codecfailed", codecFailedText)
        put("codecprompttitle", codecPromptTitle)
        put("codecprompttext", codecPromptText)
        put("codecpromptbtn", codecPromptButton)
        put("codecpromptlater", codecPromptLater)
        return parts.joinToString(";")
    }

    companion object {
        fun decode(raw: String?): AppDesignTokens {
            if (raw.isNullOrBlank()) return AppDesignTokens()
            val m = mutableMapOf<String, String>()
            raw.split(";").forEach { part ->
                val i = part.indexOf('=')
                if (i > 0) m[part.substring(0, i)] =
                    runCatching {
                        URLDecoder.decode(part.substring(i + 1), "UTF-8")
                    }.getOrDefault("")
            }
            fun s(k: String, d: String) = m[k]?.takeIf { it.isNotBlank() } ?: d
            fun n(k: String, d: Int) = m[k]?.toIntOrNull() ?: d
            fun b(k: String, d: Boolean) = m[k]?.let { it == "1" } ?: d
            val d = AppDesignTokens()
            return d.copy(
                brandColor = s("brand", d.brandColor),
                accentColor = s("accent", d.accentColor),
                backgroundColor = s("bg", d.backgroundColor),
                surfaceColor = s("surface", d.surfaceColor),
                textColor = s("text", d.textColor),
                mutedColor = s("muted", d.mutedColor),
                onBrandColor = s("onbrand", d.onBrandColor),
                buttonHeightDp = n("bh", d.buttonHeightDp),
                buttonMinWidthDp = n("bw", d.buttonMinWidthDp),
                buttonPaddingHDp = n("bp", d.buttonPaddingHDp),
                buttonTextSp = n("bt", d.buttonTextSp),
                buttonRadiusDp = n("br", d.buttonRadiusDp).coerceIn(0, 40),
                cardRadiusDp = n("cr", d.cardRadiusDp).coerceIn(0, 40),
                posterRadiusDp = n("pr", d.posterRadiusDp).coerceIn(0, 40),
                posterAspectX100 = n("pa", d.posterAspectX100).coerceIn(30, 200),
                spacingScalePct = n("sp", d.spacingScalePct),
                fontScalePct = n("fs", d.fontScalePct),
                heroHeightDp = n("hero", d.heroHeightDp),
                railTitleSp = n("rail", d.railTitleSp),
                bottomBarHeightDp = n("barh", d.bottomBarHeightDp),
                iconSizeDp = n("icon", d.iconSizeDp),
                chipRadiusDp = n("chip", d.chipRadiusDp).coerceIn(0, 40),
                bottomBarShow = b("bar", true),
                tabLabelsShow = b("labels", true),
                tabIconsShow = b("icons_show", true),
                tabOrder = m["order"]?.split(",")?.filter { it.isNotBlank() }
                    ?.takeIf { it.isNotEmpty() } ?: d.tabOrder,
                tabShow = m.filterKeys { it.startsWith("tabshow_") }
                    .mapKeys { it.key.removePrefix("tabshow_") }
                    .mapValues { it.value == "1" },
                tabLabels = m.filterKeys { it.startsWith("tablabel_") }
                    .mapKeys { it.key.removePrefix("tablabel_") },
                icons = m.filterKeys { it.startsWith("icon_") && it != "icons_show" }
                    .mapKeys { it.key.removePrefix("icon_") }
                    .mapValues { (_, v) ->
                        val p = v.split("|")
                        IconSpec(p.getOrElse(0) { "" }, p.getOrElse(1) { "" },
                            p.getOrElse(2) { "" }, p.getOrElse(3) { "1" } == "1")
                    },
                features = m.filterKeys { it.startsWith("feat_") }
                    .mapKeys { it.key.removePrefix("feat_") }
                    .mapValues { it.value == "1" },
                bannerText = m["banner"] ?: "",
                toastText = m["toast"] ?: "",
                openScreen = m["open"] ?: "",
                hiddenSections = m["hidden"]?.split(",")
                    ?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                sectionOrderOverride = m["secorder"]?.split(",")
                    ?.filter { it.isNotBlank() } ?: emptyList(),
                adsOverride = m["adsov"]?.takeIf { it.isNotBlank() }
                    ?.let { it == "1" },
                trailerOverride = m["trailov"]?.takeIf { it.isNotBlank() }
                    ?.let { it == "1" },
                helperEnabled = b("henabled", false),
                helperWifiOnlyDefault = b("hwifi", false),
                helperChargingOnlyDefault = b("hcharge", false),
                helperDailyCap = n("hcap", 50),
                helperDataMbDay = n("hdata", 5),
                helperBatteryMinPct = n("hbatt", 0),
                helperRewardEnabled = b("hrew", false),
                helperRewardHoursPerDay = n("hrew_h", 4),
                helperRewardRequiredTasks = n("hrew_t", 10),
                helperRewardRequiredMinutes = n("hrew_m", 0),
                premiumForAll = b("pall", false),
                premiumEnabled = b("prem_on", true),
                premiumLockedTitles = m["prem_lt"] ?: "",
                premiumFreeTitles = m["prem_ft"] ?: "",
                premiumLockedSeasons = m["prem_ls"] ?: "",
                premiumFreeSeasons = m["prem_fs"] ?: "",
                premiumLockedEpisodes = m["prem_le"] ?: "",
                premiumFreeEpisodes = m["prem_fe"] ?: "",
                premiumLockedQualities = m["prem_lq"] ?: "",
                premiumFreeQualities = m["prem_fq"] ?: "",
                trailerEnabled = b("tren", true),
                trailerAutoplay = b("trauto", false),
                trailerMuted = b("trmute", true),
                detailHeroMode = n("trhero", 1).coerceIn(0, 2),
                homeHeroTrailer = b("trhome", false),
                adsMasterEnabled = b("admaster", false),
                adPlacements = m.filterKeys { it.startsWith("adplace_") }
                    .mapKeys { it.key.removePrefix("adplace_") }
                    .mapValues { it.value == "1" },
                adEvery = m.filterKeys { it.startsWith("adevery_") }
                    .mapKeys { it.key.removePrefix("adevery_") }
                    .mapValues { (it.value.toIntOrNull() ?: 0).coerceIn(0, 1000) },
                adShowToPremium = b("adprem", false),
                adShowToTrial = b("adtrial", false),
                adNativeInventory = b("adnat", false),
                adRewardedInventory = b("adrew", false),
                adInterstitialInventory = b("adint", false),
                adsProviderBound = b("adbound", false),
                premiumAccessModes = m.filterKeys { it.startsWith("premmode_") }
                    .mapKeys { it.key.removePrefix("premmode_") }
                    .mapValues { (it.value.toIntOrNull() ?: 0).coerceIn(0, 3) },
                appName = m["bname"] ?: "", headerTitle = m["bheader"] ?: "",
                tagline = m["btag"] ?: "", aboutText = m["babout"] ?: "",
                supportText = m["bsup"] ?: "", supportUrl = m["bsupurl"] ?: "",
                privacyText = m["bpriv"] ?: "", termsText = m["bterms"] ?: "",
                emptyText = m["tempty"] ?: "",
                welcomeText = m["twelcome"] ?: "",
                updateText = m["tupdate"] ?: "",
                maintenanceText = m["tmaint"] ?: "",
                playLabel = m["tplay"] ?: "", downloadLabel = m["tdl"] ?: "",
                configSchemaVersion = n("cfgschema", 1),
                configVersion = n("cfgver", 0),
                configRolloutPct = n("cfgroll", 100),
                configTestDevice = b("cfgtest", false),
                configKillSwitch = b("cfgkill", false),
                codecPackEnabled = b("codecon", false),
                codecPackVersion = n("codecver", 0),
                codecPackUrl = m["codecurl"] ?: "",
                codecPackSha256 = m["codecsha"] ?: "",
                codecPackSizeMb = n("codecsize", 0),
                codecPackSignature = m["codecsig"] ?: "",
                codecPackSizeBytes = m["codecbytes"]?.toLongOrNull() ?: 0L,
                codecPackRolloutPct = n("codecroll", 100),
                codecPackWifiOnly = b("codecwifi", true),
                codecSetupText = m["codecsetup"] ?: "",
                codecWaitingText = m["codecwait"] ?: "",
                codecPacks = (m["codecpaks"] ?: "").take(4096),
                headerLogoUrl = (m["blogo"] ?: "").take(500),
                settingsTitle = (m["bsettitle"] ?: "").take(40),
                aboutTitle = (m["babtitle"] ?: "").take(40),
                contactTitle = (m["bcontitle"] ?: "").take(40),
                contactText = (m["bcontext"] ?: "").take(1000),
                supportTitle = (m["bsuptitle"] ?: "").take(40),
                supportEmail = (m["bsupemail"] ?: "").take(120),
                privacyTitle = (m["bprivtitle"] ?: "").take(60),
                privacyUrl = (m["bprivurl"] ?: "").take(500),
                termsTitle = (m["btermstitle"] ?: "").take(60),
                termsUrl = (m["btermsurl"] ?: "").take(500),
                emptyTitle = (m["temptytitle"] ?: "").take(80),
                emptyButton = (m["temptybtn"] ?: "").take(40),
                welcomeTitle = (m["twelcometitle"] ?: "").take(80),
                onboardingTitle = (m["tonbtitle"] ?: "").take(80),
                onboardingText = (m["tonbtext"] ?: "").take(500),
                onboardingButton = (m["tonbbtn"] ?: "").take(40),
                footerText = (m["bfooter"] ?: "").take(200),
                trailerLabel = (m["ttrailer"] ?: "").take(24),
                myListLabel = (m["tmylist"] ?: "").take(24),
                retryLabel = (m["tretry"] ?: "").take(24),
                searchHint = (m["tsearchhint"] ?: "").take(24),
                configSignature = (m["cfgsig"] ?: "").take(512),
                configApplyRule = (m["cfgapply"] ?: "").take(32),
                codecPackVersionName = (m["codecvername"] ?: "").take(32),
                codecAutoBackground = b("codecauto", true),
                codecFirstSetupOnly = b("codecfirst", true),
                codecSetupTitle = (m["codecsettitle"] ?: "").take(60),
                codecReadyText = (m["codecready"] ?: "").take(200),
                codecFailedText = (m["codecfailed"] ?: "").take(300),
                codecPromptTitle = (m["codecprompttitle"] ?: "").take(60),
                codecPromptText = (m["codecprompttext"] ?: "").take(300),
                codecPromptButton = (m["codecpromptbtn"] ?: "").take(40),
                codecPromptLater = (m["codecpromptlater"] ?: "").take(40),
            ).also {
                it.premiumTrialDays = n("prem_trial_d", 7).coerceIn(0, 90)
                it.premiumFreeEpisodeLimit = n("prem_free_ep", 3).coerceIn(0, 100)
                it.premiumFreeQualityCap =
                    com.raddstream.app.network.PanelKnobs
                        .normalizeFreeQualityCap(s("prem_free_q", "720p"))
                it.premiumFreeDownloadLimit = n("prem_free_dl", 3).coerceIn(0, 1000)
                it.premiumFreeMyListLimit = n("prem_free_ml", 20).coerceIn(0, 10000)
                it.premiumFreeLiveTvLimit = n("prem_free_live", 20).coerceIn(0, 10000)
                it.premiumPriceText = (m["prem_price"] ?: "").take(80)
                it.premiumTrialEnabled = b("prem_trial_on", true)
                it.adsKillSwitch = b("adkill", false)
                it.adsEligible = b("adelig", false)
                it.adsProvider = (m["adprov"] ?: "").take(32)
                it.houseAdTitle = (m["adhouse_t"] ?: "").take(80)
                it.houseAdSubtitle = (m["adhouse_s"] ?: "").take(120)
                it.houseAdTarget = (m["adhouse_target"] ?: "premium").take(32)
                it.houseAdUrl = (m["adhouse_url"] ?: "").take(1000)
                    .takeIf { u -> u.startsWith("https://") } ?: ""
                it.adDailyCap = n("adcap_d", 0).coerceIn(0, 1000)
                it.adHourlyCap = n("adcap_h", 0).coerceIn(0, 1000)
                it.adSessionCap = n("adcap_s", 0).coerceIn(0, 1000)
            }
        }
    }
}

/**
 * Panel section id for a Home rail key/type, or null for rails the
 * panel cannot hide/order (they keep their place). Rule targets:
 * hero, continue_watching, trending, movies, series, anime, hindi.
 */
fun panelSectionId(key: String, type: String? = null): String? {
    val k = key.removePrefix("panel:").lowercase()
    return when {
        k == "hero" -> "hero"
        k == "continue_watching" || k == "continue" -> "continue_watching"
        k == "most_sources" || k == "trending" -> "trending"
        k == "movie" || k == "movies" || type == "movie" -> "movies"
        k == "series" || k == "season" || type == "series" ||
            type == "complete_season" -> "series"
        k == "anime" || type == "anime" -> "anime"
        k.contains("hindi") -> "hindi"
        else -> null
    }
}

/**
 * Apply panel hide/order to Home rails: hidden ids drop, ordered ids
 * come first in panel order, the rest keep server order. Pure.
 */
fun <T> applyPanelSections(
    items: List<T>,
    hidden: Set<String>,
    order: List<String>,
    idOf: (T) -> String?,
): List<T> {
    val kept = items.filter { idOf(it) !in hidden }
    if (order.isEmpty()) return kept
    val rank = order.withIndex().associate { (i, id) -> id to i }
    return kept.sortedBy { rank[idOf(it)] ?: Int.MAX_VALUE }
}


/**
 * Card impression caps (house/native paints). Panel cap 0 or above
 * the shipped ceiling = shipped ceiling (6/day, 2/hour, 3/session,
 * same numbers AdCadenceLimits enforces for governor surfaces), so
 * no config value means unlimited. Recorded once per card paint by
 * PanelAdCard; checked before paint. In-memory: session cap is
 * per-process by definition, day/hour stamps reset on process
 * death — the governor's persisted caps still bound interstitials.
 */
object AdImpressionCaps {
    private val stamps = mutableListOf<Long>()
    private var sessionShown = 0
    @Synchronized fun canShow(
        dailyCap: Int, hourlyCap: Int, sessionCap: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val daily = if (dailyCap in 1..6) dailyCap else 6
        val hourly = if (hourlyCap in 1..2) hourlyCap else 2
        val session = if (sessionCap in 1..3) sessionCap else 3
        if (sessionShown >= session) return false
        if (stamps.count { nowMs - it in 0 until 86_400_000L } >= daily) {
            return false
        }
        if (stamps.count { nowMs - it in 0 until 3_600_000L } >= hourly) {
            return false
        }
        return true
    }
    @Synchronized fun record(nowMs: Long = System.currentTimeMillis()) {
        stamps += nowMs
        stamps.removeAll { nowMs - it !in 0 until 86_400_000L }
        sessionShown++
    }
    @Synchronized fun resetForTest() { stamps.clear(); sessionShown = 0 }
}
