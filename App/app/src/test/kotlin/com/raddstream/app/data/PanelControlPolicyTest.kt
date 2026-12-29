package com.raddstream.app.data

import com.google.gson.Gson
import com.raddstream.app.network.models.AppTuning
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.viewmodel.AppUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Panel control plane consumers: panel save -> app default, user pick wins. */
class PanelControlPolicyTest {

    @Test
    fun `seek from control wins over tuning and clamps`() {
        val s = PanelControlPolicy.resolve(
            AppTuning(seekSeconds = 10),
            PanelControl(seekStepSeconds = 15),
        )
        assertEquals(15_000L, s.seekMs)
        val clamped = PanelControlPolicy.resolve(
            AppTuning(seekSeconds = 999), PanelControl(),
        )
        assertEquals(60_000L, clamped.seekMs)
    }

    @Test
    fun `subtitle sp maps to percent default`() {
        assertEquals(100, PanelControlState(subtitleSizeSp = 16).subtitleSizePercentDefault)
        assertEquals(125, PanelControlState(subtitleSizeSp = 20).subtitleSizePercentDefault)
    }

    @Test
    fun `rail suggest adult defaults resolve`() {
        val s = PanelControlPolicy.resolve(
            AppTuning(railCards = 6, searchSuggestions = 3, adultGate = 1),
            PanelControl(suggestLimit = 2, defaultRegion = "east_asian"),
        )
        assertEquals(6, s.railCards)
        assertEquals(2, s.searchSuggestions)
        assertTrue(s.adultGate)
        assertEquals(UserRegion.EAST_ASIAN, s.defaultRegion)
    }

    @Test
    fun `region order maps panel words and never drops a card`() {
        val ordered = PanelControlPolicy.orderedRegions(listOf("korean", "desi"))
        assertEquals(
            listOf(UserRegion.EAST_ASIAN, UserRegion.DESI_DUBS, UserRegion.INTERNATIONAL),
            ordered.map { it.id },
        )
        assertEquals(RegionChoices.ALL, PanelControlPolicy.orderedRegions(listOf("nope")))
    }

    @Test
    fun `hero max has no hidden cap of five`() {
        assertEquals(9, PanelControlPolicy.heroLimit(9))
        assertEquals(0, PanelControlPolicy.heroLimit(0))
    }

    @Test
    fun `remote config decodes control and premium included`() {
        val json = """
            {"success":true,"premium_included":true,"premium_model":"premium_included",
             "region_order":["korean","desi"],
             "app_tuning":{"seek_seconds":15,"rail_cards":6,"adult_gate":1},
             "control":{"seek_step_s":20,"default_region":"east_asian","suggest_limit":2,
                        "config_poll_s":120,"ban_enforcement":1,"device_limit":3}}
        """.trimIndent()
        val cfg = Gson().fromJson(json, VipRemoteConfig::class.java)
        assertTrue(cfg.premiumIncluded)
        assertEquals("premium_included", cfg.premiumModel)
        assertEquals(20, cfg.control.seekStepSeconds)
        assertEquals(listOf("korean", "desi"), cfg.regionOrder)
    }

    @Test
    fun `force update block alone makes update required`() {
        val json = """
            {"success":true,"apk_update_url":"https://example.com/app.apk",
             "force_update":{"latest_version_code":5000,"force_update":true,
                             "force_update_message":"Please update",
                             "region_order":["desi"]}}
        """.trimIndent()
        val cfg = Gson().fromJson(json, VipRemoteConfig::class.java)
        val update = AppUpdate.from(cfg, currentVersionCode = 4000)
        assertNotNull(update)
        assertTrue(update!!.required)
        assertFalse(AppUpdate.from(cfg, currentVersionCode = 5000) != null)
    }

    @Test
    fun `app control keys resolve into state`() {
        val s = PanelControlPolicy.resolve(
            AppTuning(),
            PanelControl(
                catalogPageSize = 21, raceHosts = 5, speedMax = 250,
                downloadPartsMax = 6, downloadChunkMb = 8, maxParallelDownloads = 3,
                downloadDefaultQuality = "720p", searchMinChars = 2, searchResultLimit = 40,
                searchPersonsEnabled = 0, adDailyCap = 9, adNativeEveryPosters = 7,
                adPrerollGapMin = 30, rewardedVipHours = 12,
                killSwitchPlay = 1, killSwitchDownload = 1,
            ),
        )
        assertEquals(21, s.catalogPageSize); assertEquals(5, s.raceHosts)
        assertEquals(2.5f, s.speedMax); assertEquals(6, s.downloadPartsMax)
        assertEquals(3, s.maxParallelDownloads); assertEquals("720p", s.downloadDefaultQuality)
        assertEquals(40, s.searchResultLimit); assertFalse(s.searchPersonsEnabled)
        assertEquals(9, s.adDailyCap); assertEquals(12, s.rewardedVipHours)
        assertFalse(s.playEnabled); assertFalse(s.downloadsEnabled)
    }

    @Test
    fun `premium shell and value knobs resolve free by default`() {
        val free = PanelControlPolicy.resolve(AppTuning(), PanelControl(), homeSectionOrder = listOf("panel:hero", "panel:movie"))
        assertEquals(19, free.premiumAccessModes.size) // cast mode deleted with Cast removal
        assertTrue(free.premiumAccessModes.values.all { it == 0 })
        assertTrue(free.premiumAllowed("audio_boost", isPremium = false))
        assertEquals(listOf("panel:hero", "panel:movie"), free.homeSectionOrder)
        assertEquals(200, free.audioBoostMaxPct); assertEquals(1080, free.downloadQualityCapFree)
        val gated = PanelControlPolicy.resolve(
            AppTuning(),
            PanelControl(premiumAccessAudioBoost = 1, premiumAccessDownload1080 = 2, audioBoostMaxPct = 180),
        )
        assertFalse(gated.premiumAllowed("audio_boost", isPremium = false))
        assertTrue(gated.premiumAllowed("download_1080", isPremium = false, isTrial = true))
        assertEquals(180, gated.audioBoostMaxPct)
        assertEquals(11, free.futureGates.size)
        assertTrue(free.futureGates.values.none { it })
        assertFalse(free.futureGateEnabled("future_tracking_enabled"))
    }
}
