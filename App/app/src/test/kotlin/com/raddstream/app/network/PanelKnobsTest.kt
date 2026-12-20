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
        assertEquals(1, PanelKnobs.maxParallelDownloads(c))
        assertEquals("480p", PanelKnobs.downloadDefaultQuality(c))
        assertEquals(1, PanelKnobs.searchMinChars(c))
        assertEquals(20, PanelKnobs.searchResultLimit(c))
        assertEquals(5, PanelKnobs.suggestLimit(c))
        assertEquals(0, PanelKnobs.adDailyCap(c))
        assertEquals(12, PanelKnobs.adNativeEveryPosters(c))
        assertEquals(25, PanelKnobs.adPrerollGapMin(c))
        assertEquals(4, PanelKnobs.rewardedVipHours(c))
        assertTrue(PanelKnobs.playEnabled(c)); assertTrue(PanelKnobs.downloadsEnabled(c))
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
            "\"speed_max\":250,\"search_persons_enabled\":0,\"search_min_chars\":3}",
            PanelControl::class.java,
        )
        assertEquals(21, PanelKnobs.catalogPageSize(c))
        assertEquals(3, PanelKnobs.maxParallelDownloads(c))
        assertEquals(9, PanelKnobs.adDailyCap(c))
        assertEquals(7, PanelKnobs.adNativeEveryPosters(c))
        assertEquals(30, PanelKnobs.adPrerollGapMin(c))
        assertEquals(6, PanelKnobs.downloadPartsMax(c))
        assertEquals(2.5f, PanelKnobs.speedMax(c))
        assertFalse(PanelKnobs.searchPersonsEnabled(c))
        assertEquals(3, PanelKnobs.searchMinChars(c))
    }
    @Test fun contractEveryLiveKeyDecodedOrServerOnly() {
        val decoded = PanelControl::class.java.declaredFields.mapNotNull {
            it.getAnnotation(SerializedName::class.java)?.value
        }.toSet()
        assertEquals(44, PanelKnobs.liveKeys.size)
        assertEquals(26, PanelKnobs.appKeys.size)
        assertEquals(18, PanelKnobs.serverOnlyKeys.size)
        assertTrue(PanelKnobs.appKeys.intersect(PanelKnobs.serverOnlyKeys).isEmpty())
        assertEquals(PanelKnobs.appKeys, decoded)
        assertEquals(PanelKnobs.liveKeys, decoded + PanelKnobs.serverOnlyKeys)
        // Every decoded key names a consumer; no dead decoded knob.
        assertEquals(PanelKnobs.appKeys, PanelKnobs.consumerByKey.keys)
        assertTrue(PanelKnobs.consumerByKey.values.all { it.isNotBlank() })
    }
}
