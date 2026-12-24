package com.raddstream.app.network

import com.google.gson.Gson
import com.raddstream.app.network.models.VipDetailConfig
import com.raddstream.app.network.models.VipRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerHeroConfigTest {
    @Test fun absentDetailBlockUsesShippedInlineDefaults() {
        // Defaults trap (24 Dec): absent/partial detail{} must not
        // Gson-fill hero_mode=0/autoplay=false over shipped defaults.
        val d = VipDetailConfig()
        assertTrue(d.trailerHeroOn("https://youtube.com/watch?v=x"))
        assertTrue(d.trailerOffered("https://youtube.com/watch?v=x"))
        val partial = Gson().fromJson(
            "{\"detail\":{}}", VipRemoteConfig::class.java)
        assertTrue(partial.detail.trailerHeroOn("https://youtube.com/watch?v=x"))
        val tokens = PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(),
            detail = partial.detail,
        )
        assertEquals(1, tokens.detailHeroMode)
        assertTrue(tokens.trailerEnabled)
        assertTrue(tokens.trailerAutoplay)
        assertTrue(tokens.trailerMuted)
    }
    @Test fun liveDetailBlockDecodes() {
        val cfg = Gson().fromJson(
            "{\"detail\":{\"trailer_enabled\":true,\"trailer_autoplay\":false,\"trailer_muted\":true,\"hero_mode\":0,\"home_hero_trailer\":false}}",
            VipRemoteConfig::class.java)
        assertEquals(true, cfg.detail.trailerEnabled); assertEquals(0, cfg.detail.heroMode)
        assertFalse(cfg.detail.trailerHeroOn("https://youtube.com/watch?v=x"))
        assertTrue(cfg.detail.trailerOffered("https://youtube.com/watch?v=x"))
        assertFalse(cfg.detail.trailerOffered(null))
    }
    @Test fun explicitPanelOffStillWins() {
        val tokens = PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(),
            detail = VipDetailConfig(
                trailerEnabled = true, trailerAutoplay = false,
                trailerMuted = true, heroMode = 0),
        )
        assertEquals(0, tokens.detailHeroMode)
        assertFalse(tokens.trailerAutoplay)
    }
    @Test fun heroModeOneNeedsTrailerLink() {
        val d = VipDetailConfig(trailerEnabled = true, heroMode = 1)
        assertTrue(d.trailerHeroOn("https://youtube.com/watch?v=x"))
        assertFalse(d.trailerHeroOn("  ")); assertFalse(d.trailerHeroOn(null))
    }
}
