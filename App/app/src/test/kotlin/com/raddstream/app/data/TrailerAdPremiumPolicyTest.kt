package com.raddstream.app.data

import com.google.gson.Gson
import com.raddstream.app.network.PanelKnobs
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.VipDetailConfig
import com.raddstream.app.network.models.VipRemoteAds
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.TrailerEmbed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane 4: trailer hero + ad card + premium gate rendering policy. */
class TrailerAdPremiumPolicyTest {

    @Test fun defaultsTrailerBackdropAdsOffPremiumFree() {
        val t = AppDesignTokens()
        assertFalse(t.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertFalse(t.trailerOffered("https://youtu.be/abcdefghijk"))
        AdPlacements.ALL.forEach { assertFalse(it, t.adPlacementVisible(it)) }
        assertTrue(t.premiumAllowed("download_1080"))
        assertTrue(t.premiumAllowed("live_tv"))
        assertFalse(t.premiumForAll)
        val d = PanelKnobs.designTokens(PanelControl())
        assertFalse(d.premiumForAll)
        assertFalse(d.helperRewardEnabled)
        assertFalse(d.adsMasterEnabled)
        assertEquals(19, d.adPlacements.size)
        assertTrue(d.adPlacements.values.none { it })
        assertEquals(20, d.premiumAccessModes.size)
    }

    @Test fun trailerHeroNeedsPanelHeroModeAndPerTitleUrl() {
        val on = AppDesignTokens(trailerEnabled = true, detailHeroMode = 1)
        assertTrue(on.trailerHeroOn("https://youtube.com/watch?v=abcdefghijk"))
        assertFalse(on.trailerHeroOn(null))
        assertFalse(on.trailerHeroOn("  "))
        val backdrop = AppDesignTokens(trailerEnabled = true, detailHeroMode = 0)
        assertFalse(backdrop.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertTrue(backdrop.trailerOffered("https://youtu.be/abcdefghijk"))
        val poster = AppDesignTokens(trailerEnabled = true, detailHeroMode = 2)
        assertFalse(poster.trailerOffered("https://youtu.be/abcdefghijk"))
        val featureOff = on.copy(features = mapOf("trailer" to false))
        assertFalse(featureOff.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertFalse(on.copy(trailerOverride = false)
            .trailerHeroOn("https://youtu.be/abcdefghijk"))
    }

    @Test fun trailerEmbedUrlsHonourAutoplayMutedAndRejectJunk() {
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abcdefghijk" +
                "?autoplay=1&mute=1&playsinline=1&rel=0&modestbranding=1&controls=1",
            TrailerEmbed.embedUrl(
                "https://www.youtube.com/watch?v=abcdefghijk&t=3",
                autoplay = true, muted = true))
        assertTrue(TrailerEmbed.embedUrl(
            "https://youtu.be/abcdefghijk", autoplay = false, muted = false)
            !!.contains("autoplay=0&mute=0"))
        assertTrue(TrailerEmbed.embedUrl(
            "https://www.youtube.com/shorts/abcdefghijk", true, true)
            !!.contains("/embed/abcdefghijk"))
        assertTrue(TrailerEmbed.embedUrl(
            "https://vimeo.com/123456789", true, true)
            !!.startsWith("https://player.vimeo.com/video/123456789"))
        assertNull(TrailerEmbed.embedUrl("http://youtu.be/abcdefghijk", true, true))
        assertNull(TrailerEmbed.embedUrl("https://example.com/watch?v=abcdefghijk", true, true))
        assertNull(TrailerEmbed.embedUrl("javascript:alert(1)", true, true))
        assertNull(TrailerEmbed.embedUrl(null, true, true))
        assertNull(TrailerEmbed.embedUrl("", true, true))
        assertTrue(TrailerEmbed.hostAllowed("https://www.youtube-nocookie.com/embed/x"))
        assertFalse(TrailerEmbed.hostAllowed("https://evil.example/embed/x"))
        assertFalse(TrailerEmbed.hostAllowed("intent://x"))
    }

    @Test fun adCardNeedsMasterPlacementAndInventory() {
        val base = AppDesignTokens(
            adsMasterEnabled = true,
            adPlacements = mapOf("detail" to true, "home_rails" to false),
            adNativeInventory = true,
        )
        assertTrue(base.adPlacementVisible("detail"))
        assertFalse(base.adPlacementVisible("home_rails"))
        assertFalse(base.adPlacementVisible("search_results"))
        assertFalse(base.copy(adsMasterEnabled = false).adPlacementVisible("detail"))
        assertFalse(base.copy(adNativeInventory = false).adPlacementVisible("detail"))
        assertFalse(base.copy(adsOverride = false).adPlacementVisible("detail"))
        // Safe rule may arm the master, never invent a placement.
        assertTrue(base.copy(adsMasterEnabled = false, adsOverride = true)
            .adPlacementVisible("detail"))
        assertFalse(base.copy(adsMasterEnabled = false, adsOverride = true)
            .adPlacementVisible("search_results"))
        // Rewarded needs rewarded inventory, not native.
        val rewarded = base.copy(adPlacements = mapOf("rewarded_vip" to true))
        assertFalse(rewarded.adPlacementVisible("rewarded_vip"))
        assertTrue(rewarded.copy(adRewardedInventory = true)
            .adPlacementVisible("rewarded_vip"))
    }

    @Test fun adCardHiddenFromPremiumAndTrialUnlessPanelSaysShow() {
        val base = AppDesignTokens(
            adsMasterEnabled = true,
            adPlacements = mapOf("detail" to true),
            adNativeInventory = true,
        )
        assertFalse(base.adPlacementVisible("detail", isPremium = true))
        assertTrue(base.copy(adShowToPremium = true)
            .adPlacementVisible("detail", isPremium = true))
        assertFalse(base.copy(premiumForAll = true).adPlacementVisible("detail"))
        assertTrue(base.copy(premiumForAll = true, adShowToPremium = true)
            .adPlacementVisible("detail"))
        assertFalse(base.adPlacementVisible("detail", isTrial = true))
        assertTrue(base.copy(adShowToTrial = true)
            .adPlacementVisible("detail", isTrial = true))
    }

    @Test fun premiumGatesRespectModesAndPremiumForAll() {
        val gated = AppDesignTokens(premiumAccessModes = mapOf(
            "download_1080" to 1, "audio_boost" to 2,
            "cast" to 3, "live_tv" to 0))
        assertFalse(gated.premiumAllowed("download_1080"))
        assertTrue(gated.premiumAllowed("download_1080", isPremium = true))
        assertFalse(gated.premiumAllowed("audio_boost"))
        assertTrue(gated.premiumAllowed("audio_boost", isTrial = true))
        assertFalse(gated.premiumAllowed("cast", isPremium = true, isTrial = true))
        assertTrue(gated.premiumAllowed("live_tv"))
        assertTrue(gated.premiumAllowed("unknown_feature"))
        val free = gated.copy(premiumForAll = true)
        assertTrue(free.premiumAllowed("download_1080"))
        assertTrue(free.premiumAllowed("cast"))
    }

    @Test fun designTokensCarryPanelTrailerAdsPremium() {
        val d = PanelKnobs.designTokens(
            PanelControl(
                adPlaceDetail = 1, adPlaceHomeRails = 0,
                premiumAccessLiveTv = 1, premiumAccessCast = 2,
                premiumForAllEnabled = 0,
            ),
            detail = VipDetailConfig(
                trailerEnabled = true, trailerAutoplay = true,
                trailerMuted = true, heroMode = 1),
            ads = VipRemoteAds(
                enabled = true,
                adsterraNativeBannerId = "zone-1",
                placements = mapOf("search_results" to true),
                showToPremium = false,
            ),
        )
        assertTrue(d.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertTrue(d.trailerAutoplay); assertTrue(d.trailerMuted)
        assertTrue(d.adPlacementVisible("detail"))
        assertFalse(d.adPlacementVisible("home_rails"))
        assertTrue(d.adPlacementVisible("search_results"))
        assertFalse(d.premiumAllowed("live_tv"))
        assertTrue(d.premiumAllowed("cast", isTrial = true))
        // Tokens round-trip through the DataStore codec.
        val back = AppDesignTokens.decode(d.encode())
        assertTrue(back.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertTrue(back.adPlacementVisible("detail"))
        assertFalse(back.premiumAllowed("live_tv"))
        assertEquals(d.adPlacements, back.adPlacements)
    }

    @Test fun wireDecodesPremiumForAllAndDetailTrailer() {
        val cfg = Gson().fromJson(
            """{"premium_for_all":true,"premium_included":true,
                "detail":{"trailer_enabled":true,"trailer_autoplay":true,
                "trailer_muted":true,"hero_mode":1},
                "ads":{"ads_enabled":false,
                "placements":{"detail":true}}}""",
            VipRemoteConfig::class.java)
        assertTrue(cfg.premiumForAll)
        assertTrue(cfg.detail.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertFalse(cfg.ads.placementOn("detail"))
        val detail = Gson().fromJson(
            """{"id":7,"title":"X","trailer_url":"https://youtu.be/abcdefghijk"}""",
            PostDetail::class.java)
        assertEquals("https://youtu.be/abcdefghijk", detail.trailerUrl)
    }

    @Test fun allNineteenPlacementsNamed() {
        assertEquals(19, AdPlacements.ALL.size)
        assertEquals(19, AdPlacements.ALL.distinct().size)
        assertTrue(AdPlacements.CARD_PLACEMENTS.all { it in AdPlacements.ALL })
    }
}
