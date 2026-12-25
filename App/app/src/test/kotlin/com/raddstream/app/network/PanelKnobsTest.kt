package com.raddstream.app.network

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelKnobsTest {
    @Test fun defaultsMatchLiveControl() {
        val c = PanelControl()
        assertEquals(20, PanelKnobs.catalogPageSize(c))
        assertEquals(10, PanelKnobs.seekStepSeconds(c))
        assertEquals(4f, PanelKnobs.speedMax(c))
        assertEquals(8, PanelKnobs.downloadPartsMax(c))
        assertEquals(4, PanelKnobs.downloadChunkMb(c))
        assertEquals(2, PanelKnobs.maxParallelDownloads(c))
        assertEquals("480p", PanelKnobs.downloadDefaultQuality(c))
        assertEquals(1, PanelKnobs.searchMinChars(c))
        assertEquals(20, PanelKnobs.searchResultLimit(c))
        assertEquals(5, PanelKnobs.suggestLimit(c))
        assertEquals(0, PanelKnobs.adDailyCap(c))
        assertEquals(12, PanelKnobs.adNativeEveryPosters(c))
        assertEquals(25, PanelKnobs.adPrerollGapMin(c))
        assertEquals(4, PanelKnobs.rewardedVipHours(c))
        assertTrue(PanelKnobs.playEnabled(c)); assertTrue(PanelKnobs.downloadsEnabled(c))
        assertTrue(PanelKnobs.premiumAccessAllowed(null,false)); assertFalse(PanelKnobs.premiumAccessAllowed(1,false)); assertTrue(PanelKnobs.premiumAccessAllowed(2,false,true)); assertFalse(PanelKnobs.premiumAccessAllowed(3,true))
        assertFalse(PanelKnobs.adPlacementAllowed(true, null, false, false, 0, 0))
        assertFalse(PanelKnobs.adPlacementAllowed(false, 1, false, false, 0, 0))
        assertTrue(PanelKnobs.adPlacementAllowed(true, 1, false, false, 0, 0))
        assertFalse(PanelKnobs.adPlacementAllowed(true, 1, true, false, 0, 0))
        assertTrue(PanelKnobs.adPlacementAllowed(true, 1, true, false, 1, 0))
        assertEquals(200, PanelKnobs.audioBoostMaxPct(c)); assertTrue(PanelKnobs.prewarmNextEnabled(c)); assertEquals(1080, PanelKnobs.downloadQualityCapFree(c))
    }
    @Test fun userPickWinsButPanelCapsCap() {
        val c = PanelControl(catalogPageSize = 50, seekStepSeconds = 30, maxParallelDownloads = 2, speedMax = 200, downloadPartsMax = 4)
        assertEquals(20, PanelKnobs.catalogPageSize(c, 20))
        assertEquals(15, PanelKnobs.seekStepSeconds(c, 15))
        assertEquals(1, PanelKnobs.maxParallelDownloads(c, 1))
        assertEquals(2, PanelKnobs.maxParallelDownloads(c, 3))
        assertEquals(2f, PanelKnobs.speedMax(c, 4f))
        assertEquals(4, PanelKnobs.downloadPartsMax(c, 16))
        assertEquals("720p", PanelKnobs.downloadDefaultQuality(c, "720p"))
    }
    @Test fun downloadDefaultQualityKeeps2160AndNormalises() {
        // Lane9: 2160p is a real band; it must not silently drop to 480p.
        assertEquals("2160p", PanelKnobs.downloadDefaultQuality(PanelControl(downloadDefaultQuality = "2160p")))
        assertEquals("720p", PanelKnobs.downloadDefaultQuality(PanelControl(downloadDefaultQuality = " 720P ")))
        assertEquals("480p", PanelKnobs.downloadDefaultQuality(PanelControl(downloadDefaultQuality = "bogus")))
    }
    @Test fun clampsAndKillSwitches() {
        val c = PanelControl(killSwitchDownload = 1, killSwitchPlay = 1, searchMinChars = 99, adDailyCap = -5, speedMax = 999, raceHosts = 99)
        assertFalse(PanelKnobs.downloadsEnabled(c)); assertFalse(PanelKnobs.playEnabled(c))
        assertEquals(5, PanelKnobs.searchMinChars(c)); assertEquals(0, PanelKnobs.adDailyCap(c))
        assertEquals(4f, PanelKnobs.speedMax(c)); assertEquals(6, PanelKnobs.raceHosts(c))
    }
    @Test fun maintenanceAndForceOnlyWhenEnabled() {
        assertNull(PanelKnobs.maintenanceMessage(VipRemoteConfig()))
        assertNull(PanelKnobs.forceUpdateMessage(VipRemoteConfig(), 1))
        val cfg = Gson().fromJson("{\"maintenance_mode\":true,\"force_update\":{\"force_update\":true,\"latest_version_code\":4000,\"force_update_message\":\"Update now\",\"maintenance_message\":\"Back soon\"}}", VipRemoteConfig::class.java)
        assertEquals("Back soon", PanelKnobs.maintenanceMessage(cfg))
        assertEquals("Update now", PanelKnobs.forceUpdateMessage(cfg, 3977))
        assertNull(PanelKnobs.forceUpdateMessage(cfg, 4000))
    }
    @Test fun renamedLiveKeysDecode() {
        val c = Gson().fromJson(
            "{\"catalog_page_size\":21,\"max_parallel_downloads\":3,\"ad_daily_cap\":9," +
            "\"ad_native_every_posters\":7,\"ad_preroll_gap_min\":30,\"download_parts_max\":6," +
            "\"speed_max\":250,\"premium_access_audio_boost\":1,\"audio_boost_max_pct\":180,\"search_persons_enabled\":0,\"search_min_chars\":3}",
            PanelControl::class.java,
        )
        assertEquals(21, PanelKnobs.catalogPageSize(c))
        assertEquals(3, PanelKnobs.maxParallelDownloads(c))
        assertEquals(9, PanelKnobs.adDailyCap(c))
        assertEquals(7, PanelKnobs.adNativeEveryPosters(c))
        assertEquals(30, PanelKnobs.adPrerollGapMin(c))
        assertEquals(6, PanelKnobs.downloadPartsMax(c))
        assertEquals(2.5f, PanelKnobs.speedMax(c))
        assertEquals(1,c.premiumAccessAudioBoost); assertEquals(180,PanelKnobs.audioBoostMaxPct(c))
        assertFalse(PanelKnobs.searchPersonsEnabled(c))
        assertEquals(3, PanelKnobs.searchMinChars(c))
    }
    @Test fun futureTogglesDefaultOffAndSmsOrder() {
        val off = PanelControl()
        assertFalse(PanelKnobs.trackingAllowed(off, true))
        assertFalse(PanelKnobs.loginAllowed(off))
        assertEquals(PanelKnobs.SmsOtpMode.OFF, PanelKnobs.smsOtpMode(off))
        assertFalse(PanelKnobs.permissionPromptAllowed(off, 1))
        // Fail closed: only exact 1 enables.
        assertFalse(PanelKnobs.futureToggle(null)); assertFalse(PanelKnobs.futureToggle(0))
        assertFalse(PanelKnobs.futureToggle(2)); assertTrue(PanelKnobs.futureToggle(1))
        val manual = PanelControl(futureLoginEnabled = 1, futureLoginOtpEnabled = 1)
        assertEquals(PanelKnobs.SmsOtpMode.MANUAL, PanelKnobs.smsOtpMode(manual))
        val consent = manual.copy(futureSmsUserConsentEnabled = 1)
        assertEquals(PanelKnobs.SmsOtpMode.SMS_USER_CONSENT, PanelKnobs.smsOtpMode(consent))
        val retriever = consent.copy(futureSmsRetrieverEnabled = 1)
        assertEquals(PanelKnobs.SmsOtpMode.SMS_RETRIEVER, PanelKnobs.smsOtpMode(retriever))
        assertFalse(PanelKnobs.broadSmsPermissionAllowed())
        assertFalse(PanelKnobs.broadCallPermissionAllowed())
        assertTrue(PanelKnobs.trackingAllowed(PanelControl(futureTrackingEnabled = 1), true))
        assertFalse(PanelKnobs.trackingAllowed(PanelControl(futureTrackingEnabled = 1), false))
        assertTrue(PanelKnobs.permissionPromptAllowed(PanelControl(futurePermissionsEnabled = 1), 1))
        val decoded = Gson().fromJson("{\"future_sms_retriever_enabled\":1,\"future_tracking_enabled\":0}", PanelControl::class.java)
        assertEquals(1, decoded.futureSmsRetrieverEnabled); assertEquals(0, decoded.futureTrackingEnabled)
    }
    @Test fun personAdFlatAbsentIsAbsoluteOff() {
        val nestedOn = com.raddstream.app.network.models.VipRemoteAds(
            placements = mapOf("person" to true))
        // Flat ad_place_person absent + nested true: OFF, never fallback ON.
        assertFalse(PanelKnobs.designTokens(PanelControl(), ads = nestedOn)
            .adPlacements["person"] == true)
        // Flat absent + nested absent: OFF.
        assertFalse(PanelKnobs.designTokens(PanelControl())
            .adPlacements["person"] == true)
        // Flat 0 + nested true: OFF.
        assertFalse(PanelKnobs.designTokens(
            PanelControl(adPlacePerson = 0), ads = nestedOn)
            .adPlacements["person"] == true)
        // Flat 1: ON.
        assertTrue(PanelKnobs.designTokens(
            PanelControl(adPlacePerson = 1), ads = nestedOn)
            .adPlacements["person"] == true)
    }
    @Test fun personAdMasterAndPremiumVisibility() {
        // Person-specific visibility pin: flat ad_place_person is the
        // placement truth (absent/0 = OFF even if nested says true);
        // structured ads.enabled is the master; inventory is required;
        // premium viewers are hidden unless panel show_to_premium.
        fun tokens(flat: Int?, master: Boolean, nested: Boolean,
                   showPremium: Boolean = false,
                   premiumForAll: Boolean = false) =
            PanelKnobs.designTokens(
                PanelControl(adPlacePerson = flat),
                ads = com.raddstream.app.network.models.VipRemoteAds(
                    enabled = master,
                    adsterraNativeBannerId = "zone-1",
                    placements = mapOf("person" to nested),
                    showToPremium = showPremium),
                premiumForAll = premiumForAll)
        // Gson decode: absent = null (OFF), explicit values exact.
        assertNull(Gson().fromJson("{}", PanelControl::class.java).adPlacePerson)
        assertEquals(0, Gson().fromJson(
            "{\"ad_place_person\":0}", PanelControl::class.java).adPlacePerson)
        assertEquals(1, Gson().fromJson(
            "{\"ad_place_person\":1}", PanelControl::class.java).adPlacePerson)
        // Absent/0 + master on + nested true: never visible.
        assertFalse(tokens(null, master = true, nested = true)
            .adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
        assertFalse(tokens(0, master = true, nested = true)
            .adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
        // Flat 1 + master on (nested false: flat wins): placement
        // recorded, but APK4761 no bound provider = never paints
        // from panel values alone; bound copy shows the policy.
        val on = tokens(1, master = true, nested = false)
        assertTrue(on.adPlacements["person"] == true)
        assertFalse(on.adsProviderBound)
        assertFalse(on.adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
        assertTrue(on.copy(adsProviderBound = true)
            .adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
        // Flat 1 + master off: placement recorded, never visible.
        val masterOff = tokens(1, master = false, nested = true)
        assertTrue(masterOff.adPlacements["person"] == true)
        assertFalse(masterOff.adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
        // Premium hidden unless panel show; premium-for-all the same.
        assertFalse(on.adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Premium))
        assertTrue(tokens(1, master = true, nested = false, showPremium = true)
            .copy(adsProviderBound = true)
            .adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Premium))
        assertFalse(tokens(1, master = true, nested = false,
            premiumForAll = true).adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
        assertTrue(tokens(1, master = true, nested = false,
            showPremium = true, premiumForAll = true)
            .copy(adsProviderBound = true)
            .adPlacementVisible("person", com.raddstream.app.data.AdViewerState.Free))
    }
    @Test fun contractEveryLiveKeyDecodedOrServerOnly() {
        val decoded = PanelControl::class.java.declaredFields.mapNotNull {
            it.getAnnotation(SerializedName::class.java)?.value
        }.toSet()
        assertEquals(276, PanelKnobs.liveKeys.size)
        assertEquals(244, PanelKnobs.appKeys.size)
        assertEquals(32, PanelKnobs.serverOnlyKeys.size)
        assertTrue(PanelKnobs.appKeys.intersect(PanelKnobs.serverOnlyKeys).isEmpty())
        assertEquals(PanelKnobs.appKeys, decoded)
        assertEquals(PanelKnobs.liveKeys, decoded + PanelKnobs.serverOnlyKeys)
        // Every decoded key names a consumer; no dead decoded knob.
        assertEquals(PanelKnobs.appKeys, PanelKnobs.consumerByKey.keys)
        assertTrue(PanelKnobs.consumerByKey.values.all { it.isNotBlank() })
    }

    @Test fun designTokensDefaultsAndSafeRules() {
        val d = PanelKnobs.designTokens(PanelControl())
        assertEquals("#2BC79A", d.brandColor)
        assertEquals(52, d.buttonHeightDp)
        assertTrue(d.bottomBarShow); assertTrue(d.featureShown("play"))
        assertEquals(listOf("home","live_tv","downloads","my_list","profile"), d.tabOrder)
        val bad = PanelKnobs.designTokens(PanelControl(
            designBrandColor = "red;evil", designButtonHeightDp = 999,
            uiIconTabHome = "evil", uiIconTabHomeUrl = "javascript:alert(1)"))
        assertEquals("#2BC79A", bad.brandColor)
        assertEquals(76, bad.buttonHeightDp)
        assertEquals("", bad.icon("tab_home").icon)
        assertEquals("", bad.icon("tab_home").url)
        val rules = listOf(
            com.raddstream.app.network.models.VipSafeRule(
                enabled = 1,
                whenBlock = com.raddstream.app.network.models.VipRuleWhen(hourFrom = 18, hourTo = 23),
                then = com.raddstream.app.network.models.VipRuleThen(
                    action = "show_banner", target = "home", value = "Tonight")),
            com.raddstream.app.network.models.VipSafeRule(
                enabled = 1,
                then = com.raddstream.app.network.models.VipRuleThen(
                    action = "run_python", target = "x", value = "evil")),
            com.raddstream.app.network.models.VipSafeRule(
                enabled = 1,
                then = com.raddstream.app.network.models.VipRuleThen(
                    action = "hide_button", target = "download")),
        )
        val r = PanelKnobs.designTokens(PanelControl(), rules, hour = 20)
        assertEquals("Tonight", r.bannerText)
        assertFalse(r.featureShown("download"))
        val codec = com.raddstream.app.data.AppDesignTokens.decode(r.encode())
        assertEquals("Tonight", codec.bannerText)
        assertFalse(codec.featureShown("download"))
    }
}
