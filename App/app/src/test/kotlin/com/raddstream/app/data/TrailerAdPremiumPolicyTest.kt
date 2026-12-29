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
        assertTrue(t.trailerHeroOn("https://youtu.be/abcdefghijk"))
        assertTrue(t.trailerOffered("https://youtu.be/abcdefghijk"))
        AdPlacements.ALL.forEach { assertFalse(it, t.adPlacementVisible(it, AdViewerState.Free)) }
        assertTrue(t.premiumAllowed("download_1080"))
        assertTrue(t.premiumAllowed("live_tv"))
        assertFalse(t.premiumForAll)
        val d = PanelKnobs.designTokens(PanelControl())
        assertFalse(d.premiumForAll)
        assertFalse(d.helperRewardEnabled)
        assertFalse(d.adsMasterEnabled)
        assertEquals(22, d.adPlacements.size)
        assertTrue(d.adPlacements.values.none { it })
        assertEquals(19, d.premiumAccessModes.size)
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
            adsProviderBound = true,
            adPlacements = mapOf("detail" to true, "home_rails" to false),
            adNativeInventory = true,
        )
        assertTrue(base.adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(base.adPlacementVisible("home_rails", AdViewerState.Free))
        assertFalse(base.adPlacementVisible("search_results", AdViewerState.Free))
        assertFalse(base.copy(adsMasterEnabled = false).adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(base.copy(adNativeInventory = false).adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(base.copy(adsOverride = false).adPlacementVisible("detail", AdViewerState.Free))
        // APK4761: safe rule may kill, never arm over master OFF.
        assertFalse(base.copy(adsMasterEnabled = false, adsOverride = true)
            .adPlacementVisible("detail", AdViewerState.Free))
        // No bound provider (shipped build): panel alone never paints.
        assertFalse(base.copy(adsProviderBound = false)
            .adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(base.copy(adsMasterEnabled = false, adsOverride = true)
            .adPlacementVisible("search_results", AdViewerState.Free))
        // Rewarded needs rewarded inventory, not native.
        val rewarded = base.copy(adPlacements = mapOf("rewarded_vip" to true))
        assertFalse(rewarded.adPlacementVisible("rewarded_vip", AdViewerState.Free))
        assertTrue(rewarded.copy(adRewardedInventory = true)
            .adPlacementVisible("rewarded_vip", AdViewerState.Free))
    }

    @Test fun adCardHiddenFromPremiumAndTrialUnlessPanelSaysShow() {
        val base = AppDesignTokens(
            adsMasterEnabled = true,
            adsProviderBound = true,
            adPlacements = mapOf("detail" to true),
            adNativeInventory = true,
        )
        assertFalse(base.adPlacementVisible("detail", AdViewerState.Premium))
        assertTrue(base.copy(adShowToPremium = true)
            .adPlacementVisible("detail", AdViewerState.Premium))
        assertFalse(base.copy(premiumForAll = true).adPlacementVisible("detail", AdViewerState.Free))
        assertTrue(base.copy(premiumForAll = true, adShowToPremium = true)
            .adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(base.adPlacementVisible("detail", AdViewerState.Trial))
        assertTrue(base.copy(adShowToTrial = true)
            .adPlacementVisible("detail", AdViewerState.Trial))
    }

    @Test fun premiumGatesRespectModesAndPremiumForAll() {
        val gated = AppDesignTokens(premiumAccessModes = mapOf(
            "download_1080" to 1, "audio_boost" to 2,
            "pure_cinema" to 3, "live_tv" to 0))
        assertFalse(gated.premiumAllowed("download_1080"))
        assertTrue(gated.premiumAllowed("download_1080", isPremium = true))
        assertFalse(gated.premiumAllowed("audio_boost"))
        assertTrue(gated.premiumAllowed("audio_boost", isTrial = true))
        assertFalse(gated.premiumAllowed("pure_cinema", isPremium = true, isTrial = true))
        assertTrue(gated.premiumAllowed("live_tv"))
        assertTrue(gated.premiumAllowed("unknown_feature"))
        val free = gated.copy(premiumForAll = true)
        assertTrue(free.premiumAllowed("download_1080"))
        assertTrue(free.premiumAllowed("pure_cinema"))
    }

    @Test fun designTokensCarryPanelTrailerAdsPremium() {
        val d = PanelKnobs.designTokens(
            PanelControl(
                adPlaceDetail = 1, adPlaceHomeRails = 0,
                premiumAccessLiveTv = 1, premiumAccessPureCinema = 2,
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
        // APK4761: panel master+placement+unit id, no bound provider
        // in this build = no card ever paints from panel values.
        assertFalse(d.adsProviderBound)
        assertFalse(d.adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(d.adPlacementVisible("home_rails", AdViewerState.Free))
        assertFalse(d.adPlacementVisible("search_results", AdViewerState.Free))
        val bound = d.copy(adsProviderBound = true)
        assertTrue(bound.adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(bound.adPlacementVisible("home_rails", AdViewerState.Free))
        assertTrue(bound.adPlacementVisible("search_results", AdViewerState.Free))
        assertFalse(d.premiumAllowed("live_tv"))
        assertTrue(d.premiumAllowed("pure_cinema", isTrial = true))
        // Tokens round-trip through the DataStore codec.
        val back = AppDesignTokens.decode(d.encode())
        assertTrue(back.trailerHeroOn("https://youtu.be/abcdefghijk"))
        // Provider-bound is code-only, never codec/panel carried.
        assertFalse(back.adsProviderBound)
        assertFalse(back.adPlacementVisible("detail", AdViewerState.Free))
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

    @Test fun premiumAndTrialHiddenEveryCardPlacementUnlessPanelShows() {
        val on = AppDesignTokens(
            adsMasterEnabled = true,
            adsProviderBound = true,
            adPlacements = AdPlacements.CARD_PLACEMENTS.associateWith { true },
            adNativeInventory = true,
        )
        AdPlacements.CARD_PLACEMENTS.forEach { place ->
            assertTrue(place, on.adPlacementVisible(place, AdViewerState.Free))
            assertFalse(place, on.adPlacementVisible(place, AdViewerState.Premium))
            assertFalse(place, on.adPlacementVisible(place, AdViewerState.Trial))
            assertTrue(place, on.copy(adShowToPremium = true)
                .adPlacementVisible(place, AdViewerState.Premium))
            assertTrue(place, on.copy(adShowToTrial = true)
                .adPlacementVisible(place, AdViewerState.Trial))
            // Show-to-premium does not leak to trial, or the reverse.
            assertFalse(place, on.copy(adShowToPremium = true)
                .adPlacementVisible(place, AdViewerState.Trial))
            assertFalse(place, on.copy(adShowToTrial = true)
                .adPlacementVisible(place, AdViewerState.Premium))
            // Unknown viewer hides even when the panel shows to both.
            assertFalse(place, on.copy(adShowToPremium = true, adShowToTrial = true)
                .adPlacementVisible(place, AdViewerState.Unknown))
            // Rewarded ad-free pass hides even when panel shows to both.
            val rewarded = AdViewerState.Free.copy(adFreeRewarded = true)
            assertFalse(place, on.copy(adShowToPremium = true, adShowToTrial = true)
                .adPlacementVisible(place, rewarded))
        }
        // Free viewer still needs master + placement + inventory.
        assertFalse(on.copy(adsMasterEnabled = false)
            .adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(on.copy(adNativeInventory = false)
            .adPlacementVisible("detail", AdViewerState.Free))
        assertFalse(on.copy(adPlacements = mapOf("detail" to false))
            .adPlacementVisible("detail", AdViewerState.Free))
    }

    @Test fun structuredAbsentFallsBackToFlatShowToPremiumTrial() {
        fun tokens(flatPremium: Int?, flatTrial: Int?, ads: VipRemoteAds) =
            PanelKnobs.designTokens(
                PanelControl(adShowToPremium = flatPremium, adShowToTrial = flatTrial),
                ads = ads)
        val baseAds = VipRemoteAds(
            enabled = true, adsterraNativeBannerId = "zone-1",
            placements = mapOf("detail" to true))
        // Structured absent (null) + flat 1: honoured.
        val flatOn = tokens(1, 1, baseAds).copy(adsProviderBound = true)
        assertTrue(flatOn.adShowToPremium); assertTrue(flatOn.adShowToTrial)
        assertTrue(flatOn.adPlacementVisible("detail", AdViewerState.Premium))
        assertTrue(flatOn.adPlacementVisible("detail", AdViewerState.Trial))
        // Structured present wins over flat, both ways.
        val structuredOff = tokens(1, 1, baseAds.copy(
            showToPremium = false, showToTrial = false))
        assertFalse(structuredOff.adShowToPremium)
        assertFalse(structuredOff.adPlacementVisible("detail", AdViewerState.Premium))
        val structuredOn = tokens(0, 0, baseAds.copy(
            showToPremium = true, showToTrial = true)).copy(adsProviderBound = true)
        assertTrue(structuredOn.adShowToPremium)
        assertTrue(structuredOn.adPlacementVisible("detail", AdViewerState.Trial))
        // Absent both: hides for premium/trial, free still shows.
        val absentBoth = tokens(null, null, baseAds).copy(adsProviderBound = true)
        assertFalse(absentBoth.adShowToPremium); assertFalse(absentBoth.adShowToTrial)
        assertFalse(absentBoth.adPlacementVisible("detail", AdViewerState.Premium))
        assertTrue(absentBoth.adPlacementVisible("detail", AdViewerState.Free))
        // Wire: absent structured fields decode as null, not false.
        val decoded = Gson().fromJson(
            "{\"ads_enabled\":true}", VipRemoteAds::class.java)
        assertNull(decoded.showToPremium); assertNull(decoded.showToTrial)
    }

    @Test fun trialVipSplitAndRewardedResolve() {
        val now = 1_000_000L
        // Trial account is VIP server-side: split, never premium.
        val trialVip = AdViewerState.resolve(
            serverVip = true, trialSecondsLeft = 3600.0,
            rewardedExpiresAtMs = 0L, nowMs = now)
        assertTrue(trialVip.isTrial); assertFalse(trialVip.isPremium)
        val on = AppDesignTokens(
            adsMasterEnabled = true,
            adsProviderBound = true,
            adPlacements = mapOf("detail" to true),
            adNativeInventory = true,
        )
        // Governed by show_to_trial only, not show_to_premium.
        assertFalse(on.copy(adShowToPremium = true)
            .adPlacementVisible("detail", trialVip))
        assertTrue(on.copy(adShowToTrial = true)
            .adPlacementVisible("detail", trialVip))
        // Paid VIP with no trial running is premium; guest is free.
        val paid = AdViewerState.resolve(true, 0.0, 0L, now)
        assertTrue(paid.isPremium); assertFalse(paid.isTrial)
        val guest = AdViewerState.resolve(false, 0.0, 0L, now)
        assertFalse(guest.isPremium); assertFalse(guest.isTrial)
        assertTrue(on.adPlacementVisible("detail", guest))
        // Rewarded pass active hides; expired does not.
        val rewarded = AdViewerState.resolve(false, 0.0, now + 60_000L, now)
        assertTrue(rewarded.adFreeRewarded)
        assertFalse(on.copy(adShowToPremium = true, adShowToTrial = true)
            .adPlacementVisible("detail", rewarded))
        assertFalse(AdViewerState.resolve(false, 0.0, now - 1L, now).adFreeRewarded)
        // Facts read: trial countdown from the stored pair.
        val facts = AdViewerFacts(
            serverVip = true, trialStoredSeconds = 7200.0,
            trialRecordedAtMs = now, rewardedExpiresAtMs = 0L)
        assertTrue(facts.stateAt(now + 3_600_000L).isTrial)
        assertTrue(facts.stateAt(now + 7_300_000L).isPremium)
    }

    @Test fun allPlacementsNamed() {
        assertEquals(21, AdPlacements.ALL.size)
        assertEquals(21, AdPlacements.ALL.distinct().size)
        assertTrue(AdPlacements.CARD_PLACEMENTS.all { it in AdPlacements.ALL })
    }
}
