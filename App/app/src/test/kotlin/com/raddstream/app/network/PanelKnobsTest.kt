package com.raddstream.app.network

import com.google.gson.Gson
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelKnobsTest {
    @Test fun defaultsPreserveBehavior() {
        val c = PanelControl()
        assertEquals(30, PanelKnobs.catalogPageSize(c)); assertEquals(10, PanelKnobs.seekStepSeconds(c))
        assertTrue(PanelKnobs.downloadsEnabled(c)); assertTrue(PanelKnobs.searchEnabled(c))
        assertEquals(7, PanelKnobs.trialDays(c)); assertEquals(2, PanelKnobs.downloadParallel(c))
    }
    @Test fun userPickWins() {
        val c = PanelControl(catalogPageSize = 50, seekStepSeconds = 30, downloadParallel = 4)
        assertEquals(20, PanelKnobs.catalogPageSize(c, 20)); assertEquals(15, PanelKnobs.seekStepSeconds(c, 15))
        assertEquals(1, PanelKnobs.downloadParallel(c, 1)); assertEquals(50, PanelKnobs.catalogPageSize(c))
    }
    @Test fun clampsAndKillSwitches() {
        val c = PanelControl(killSwitchDownload = 1, killSwitchSearch = 1, searchMinChars = 99, adsDailyCap = -5, speedMaxX100 = 999)
        assertFalse(PanelKnobs.downloadsEnabled(c)); assertFalse(PanelKnobs.searchEnabled(c))
        assertEquals(10, PanelKnobs.searchMinChars(c)); assertEquals(0, PanelKnobs.adsDailyCap(c)); assertEquals(4f, PanelKnobs.speedMax(c))
    }
    @Test fun maintenanceAndForceOnlyWhenEnabled() {
        assertNull(PanelKnobs.maintenanceMessage(VipRemoteConfig()))
        assertNull(PanelKnobs.forceUpdateMessage(VipRemoteConfig(), 1))
        val cfg = Gson().fromJson("{\"maintenance_mode\":true,\"force_update\":{\"force_update\":true,\"latest_version_code\":4000,\"force_update_message\":\"Update now\",\"maintenance_message\":\"Back soon\"}}", VipRemoteConfig::class.java)
        assertEquals("Back soon", PanelKnobs.maintenanceMessage(cfg))
        assertEquals("Update now", PanelKnobs.forceUpdateMessage(cfg, 3977))
        assertNull(PanelKnobs.forceUpdateMessage(cfg, 4000))
    }
    @Test fun liveControlKeysDecode() {
        val c = Gson().fromJson("{\"catalog_page_size\":40,\"download_parallel\":3,\"ads_daily_cap\":9,\"trial_days\":3,\"search_min_chars\":3}", PanelControl::class.java)
        assertEquals(40, PanelKnobs.catalogPageSize(c)); assertEquals(3, PanelKnobs.downloadParallel(c))
        assertEquals(9, PanelKnobs.adsDailyCap(c)); assertEquals(3, PanelKnobs.trialDays(c)); assertEquals(3, PanelKnobs.searchMinChars(c))
        assertTrue(PanelKnobs.serverOnlyKeys.contains("kill_switch_scraper"))
    }
}
