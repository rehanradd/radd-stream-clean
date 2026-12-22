package com.raddstream.app.network

import com.google.gson.Gson
import com.raddstream.app.network.models.VipDetailConfig
import com.raddstream.app.network.models.VipRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerHeroConfigTest {
    @Test fun defaultsKeepBackdropHero() {
        val d = VipDetailConfig()
        assertFalse(d.trailerHeroOn("https://youtube.com/watch?v=x"))
        assertFalse(d.trailerOffered("https://youtube.com/watch?v=x"))
    }
    @Test fun liveDetailBlockDecodes() {
        val cfg = Gson().fromJson(
            "{\"detail\":{\"trailer_enabled\":true,\"trailer_autoplay\":false,\"trailer_muted\":true,\"hero_mode\":0,\"home_hero_trailer\":false}}",
            VipRemoteConfig::class.java)
        assertTrue(cfg.detail.trailerEnabled); assertEquals(0, cfg.detail.heroMode)
        assertFalse(cfg.detail.trailerHeroOn("https://youtube.com/watch?v=x"))
        assertTrue(cfg.detail.trailerOffered("https://youtube.com/watch?v=x"))
        assertFalse(cfg.detail.trailerOffered(null))
    }
    @Test fun heroModeOneNeedsTrailerLink() {
        val d = VipDetailConfig(trailerEnabled = true, heroMode = 1)
        assertTrue(d.trailerHeroOn("https://youtube.com/watch?v=x"))
        assertFalse(d.trailerHeroOn("  ")); assertFalse(d.trailerHeroOn(null))
    }
}
