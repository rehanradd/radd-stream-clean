package com.raddstream.app

import com.raddstream.app.data.AdImpressionCaps
import com.raddstream.app.data.AdViewerState
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.data.ConfigSafety
import com.raddstream.app.data.PremiumPermissionStore
import com.raddstream.app.network.models.VipRemoteAdAdapter
import com.raddstream.app.network.models.VipRemoteAds
import com.raddstream.app.network.models.VipRemoteHouseAd
import com.raddstream.app.network.models.ForceUpdate
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.viewmodel.AppUpdate
import com.raddstream.app.player.AdCadence
import com.raddstream.app.player.AdCadenceLimits
import com.raddstream.app.player.AdCadenceState
import com.raddstream.app.player.AdFormat
import com.raddstream.app.player.AdProviderConfig
import com.raddstream.app.player.AdSurface
import com.raddstream.app.player.AdsAdapterPolicy
import com.raddstream.app.player.AdsConfigHolder
import com.raddstream.app.player.HouseAdsAdapter
import com.raddstream.app.player.InMobiAdProvider
import com.raddstream.app.player.MonetagAdProvider
import com.raddstream.app.player.RoutingAdProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Monetization show/no-show truth: OFF, test-ON house, premium/
 *  trial, kill, no-fill non-blocking, token binding, sig refusal. */
class MonetizationPolicyTest {
    @Before fun reset() {
        AdImpressionCaps.resetForTest()
        PremiumPermissionStore.clear()
        AdsConfigHolder.clear()
    }

    private fun houseAds(
        enabled: Boolean = true,
        kill: Boolean = false,
        eligible: Boolean = true,
        testMode: Boolean = true,
        rollout: Int = 0,
    ) = VipRemoteAds(
        provider = "house",
        enabled = enabled,
        killSwitch = kill,
        eligibleToShow = eligible,
        testMode = testMode,
        rolloutPct = rollout,
        adapter = VipRemoteAdAdapter(
            provider = "house", sdkIntegrated = true),
        house = VipRemoteHouseAd(
            title = "Go Premium", subtitle = "No ads",
            target = "premium"),
        placements = mapOf("home_rails" to true),
    )

    private fun tokens(kill: Boolean = false) = AppDesignTokens(
        adsMasterEnabled = true,
        adsProviderBound = true,
        adPlacements = mapOf(
            "home_rails" to true, "player_midroll" to true,
            "player_preroll" to true, "next_episode" to true),
        adNativeInventory = true,
        adInterstitialInventory = true,
    ).also {
        it.adsEligible = true
        it.adsKillSwitch = kill
        it.houseAdTitle = "Go Premium"
    }

    @Test fun offNoShow() {
        assertFalse(AdsAdapterPolicy.eligible(
            houseAds(enabled = false), isTestDevice = true))
        assertFalse(AdsAdapterPolicy.eligible(
            VipRemoteAds(), isTestDevice = true))
        assertFalse(tokens().copy(adsMasterEnabled = false)
            .also { it.adsEligible = true }
            .adPlacementVisible("home_rails", AdViewerState.Free))
    }

    @Test fun testOnHouseShowsToTestDeviceOnly() {
        val ads = houseAds(testMode = true, rollout = 100)
        assertTrue(AdsAdapterPolicy.eligible(
            ads, rolloutBucket = 0, isTestDevice = true))
        assertFalse(AdsAdapterPolicy.eligible(
            ads, rolloutBucket = 0, isTestDevice = false))
        // Rollout bucket outside pct = no show.
        val rolled = houseAds(testMode = false, rollout = 10)
        assertTrue(AdsAdapterPolicy.eligible(
            rolled, rolloutBucket = 5))
        assertFalse(AdsAdapterPolicy.eligible(
            rolled, rolloutBucket = 50))
        // House card paints for a free viewer.
        assertTrue(tokens().adPlacementVisible(
            "home_rails", AdViewerState.Free))
    }

    @Test fun premiumTrialNeverShow() {
        val t = tokens()
        assertFalse(t.adPlacementVisible(
            "home_rails", AdViewerState.Premium))
        assertFalse(t.adPlacementVisible(
            "home_rails", AdViewerState.Trial))
        assertFalse(t.adPlacementVisible(
            "home_rails", AdViewerState.Unknown))
        assertFalse(t.adPlacementVisible(
            "home_rails",
            AdViewerState.Free.copy(adFreeRewarded = true)))
    }

    @Test fun killStopsEverything() {
        assertFalse(AdsAdapterPolicy.eligible(
            houseAds(kill = true), isTestDevice = true))
        assertFalse(tokens(kill = true).adPlacementVisible(
            "home_rails", AdViewerState.Free))
        AdsConfigHolder.publish(houseAds(kill = true))
        assertFalse(RoutingAdProvider().canFill(
            "next_episode", AdFormat.INTERSTITIAL))
    }

    @Test fun noMidrollNoPreroll() {
        val t = tokens()
        assertFalse(t.adPlacementVisible(
            "player_midroll", AdViewerState.Free))
        assertFalse(t.adPlacementVisible(
            "player_preroll", AdViewerState.Free))
    }

    @Test fun stubsNoFillNonBlocking() {
        val cfg = AdProviderConfig(
            provider = "monetag", interstitialUnitId = "123")
        assertFalse(MonetagAdProvider(cfg).canFill(
            "next_episode", AdFormat.INTERSTITIAL))
        assertFalse(InMobiAdProvider(cfg.copy(provider = "inmobi"))
            .canFill("home_rails", AdFormat.NATIVE))
        // Empty IDs / no config = no fill, never a wait.
        AdsConfigHolder.clear()
        assertFalse(RoutingAdProvider().canFill(
            "player_pause", AdFormat.INTERSTITIAL))
        // House adapter fills native creative only.
        val house = HouseAdsAdapter(
            AdProviderConfig(provider = "house"), "Go Premium")
        assertTrue(house.canFill("home_rails", AdFormat.NATIVE))
        assertFalse(house.canFill(
            "next_episode", AdFormat.INTERSTITIAL))
    }

    @Test fun thirdPartyNeedsGatesAndConsent() {
        val base = houseAds(testMode = false, rollout = 100).copy(
            provider = "monetag",
            adapter = VipRemoteAdAdapter(
                provider = "monetag", sdkIntegrated = true,
                thirdParty = true),
        )
        assertFalse(AdsAdapterPolicy.eligible(base, rolloutBucket = 0))
        val gated = base.copy(
            gatesPass = true,
            gates = mapOf("rights_verified" to true),
            consentMode = "non_personalized",
        )
        // Registry says Monetag SDK not integrated in this build.
        assertFalse(AdsAdapterPolicy.eligible(gated, rolloutBucket = 0))
    }

    @Test fun naturalBreakCadenceCaps() {
        val limits = AdCadenceLimits.SHIPPED
        val on = AdCadenceState(enabled = true)
        assertTrue(AdCadence.due(
            on, AdSurface.NEXT_EPISODE, limits, 1_000_000L))
        val shown = AdCadence.shown(
            on, AdSurface.NEXT_EPISODE, 1_000_000L)
        assertFalse(AdCadence.due(
            shown, AdSurface.NEXT_EPISODE, limits, 1_060_000L))
        assertFalse(AdCadence.due(
            on.copy(enabled = false),
            AdSurface.PLAYER_PAUSE, limits, 1_000_000L))
    }

    @Test fun impressionCapsApply() {
        assertTrue(AdImpressionCaps.canShow(0, 0, 0, 1_000L))
        repeat(3) { AdImpressionCaps.record(1_000L + it) }
        assertFalse(AdImpressionCaps.canShow(0, 0, 0, 2_000L))
    }

    @Test fun premiumPermissionExactMatchOnly() {
        val now = 1_700_000_000_000L
        fun token(quality: String?, action: String): String {
            val q = quality?.let { "\"$it\"" } ?: "null"
            val payload = """{"v":1,"tid":1,"unit":2,"quality":$q,""" +
                """"action":"$action","prem":1,"exp":${now / 1000 + 900}}"""
            val body = java.util.Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(payload.toByteArray())
            return "v1.$body.sig"
        }
        PremiumPermissionStore.store(token("720p", "play"), now)
        assertEquals(
            token("720p", "play"),
            PremiumPermissionStore.tokenFor(
                "https://x/api/v1/stream?id=9&quality=720p", now))
        // Wrong band / wrong action / Auto = present nothing.
        assertNull(PremiumPermissionStore.tokenFor(
            "https://x/api/v1/stream?id=9&quality=1080p", now))
        assertNull(PremiumPermissionStore.tokenFor(
            "https://x/api/v1/download?id=9&quality=720p", now))
        PremiumPermissionStore.clear()
        PremiumPermissionStore.store(token(null, "play"), now)
        assertNull(PremiumPermissionStore.tokenFor(
            "https://x/api/v1/stream?id=9&quality=720p", now))
    }

    private fun updateConfig(
        url: String = "https://example.com/app.apk",
        latest: Int = 200,
        min: Int = 0,
        force: Boolean = false,
    ) = VipRemoteConfig(
        success = true,
        apkUpdateUrl = url,
        apkUpdateVersionCode = latest,
        minVersionCode = min,
        forceUpdate = ForceUpdate(
            latestVersionCode = latest,
            forceUpdate = force,
            forceUpdateMessage = "Must update",
            updateMessage = "New version ready",
            minVersionCode = min,
        ),
    )

    @Test fun softUpdateDismissiblePrompt() {
        val soft = AppUpdate.from(updateConfig(), 100)
        assertTrue(soft != null && !soft.required)
        assertEquals(200, soft!!.latestVersionCode)
        assertEquals("New version ready", soft.message)
        // Already on latest = no prompt.
        assertNull(AppUpdate.from(updateConfig(), 200))
        assertNull(AppUpdate.from(updateConfig(), 300))
    }

    @Test fun forcedUpdateBlocking() {
        val forced = AppUpdate.from(
            updateConfig(min = 150, force = true), 100)
        assertTrue(forced != null && forced.required)
        assertEquals("Must update", forced!!.message)
        // Force flag alone with newer latest also forces.
        assertTrue(AppUpdate.from(
            updateConfig(force = true), 100)!!.required)
    }

    @Test fun badUpdateConfigNeverLocksOut() {
        // Missing/bad URL = no notice at all.
        assertNull(AppUpdate.from(updateConfig(url = ""), 100))
        assertNull(AppUpdate.from(updateConfig(url = "notaurl"), 100))
        assertNull(AppUpdate.from(null, 100))
        // http URL + force = soft only, never blocking.
        val http = AppUpdate.from(
            updateConfig(
                url = "http://example.com/app.apk",
                min = 150, force = true), 100)
        assertTrue(http == null || !http.required)
        // Minimum above published latest = unsatisfiable, no lockout.
        val impossible = AppUpdate.from(
            updateConfig(latest = 120, min = 150, force = true), 100)
        assertTrue(impossible == null || !impossible.required)
        // Unknown current version never forces.
        val unknown = AppUpdate.from(
            updateConfig(min = 150, force = true), 0)
        assertTrue(unknown == null || !unknown.required)
    }

    @Test fun configSignatureFailClosed() {
        // Absent v2/v3/v4 refuses whole, whatever the body says.
        assertFalse(ConfigSafety.configBodyValid(
            """{"ads":{"ads_enabled":true}}""", 1, null, null))
        assertFalse(ConfigSafety.configBodyValid(
            """{"ads":{}}""", 1,
            "0".repeat(64), "AAAA",
            null, null, null, null))
    }
}
