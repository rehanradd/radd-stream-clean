package com.raddstream.app.player

import com.raddstream.app.network.models.VipPremiumLocks
import com.raddstream.app.network.models.VipRemoteAds
import com.raddstream.app.viewmodel.PremiumLockPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.google.gson.Gson

/** Owner 22:44-22:47: ads provider-agnostic OFF, premium master OFF/ON. */
class AdsPremiumStructureTest {

    @Test fun `ads default off and no provider fills`() {
        assertFalse(VipRemoteAds().enabled)
        assertFalse(NoAdProvider().canFill("home_rails", AdFormat.NATIVE))
        assertFalse(AdProviderConfig.NONE.configured(AdFormat.NATIVE))
    }

    @Test fun `generic provider config wins legacy ids are fallback`() {
        val cfg = AdProviderConfig.from(
            VipRemoteAds(
                provider = "any-network", nativeUnitId = "n1",
                interstitialUnitId = "i1", rewardedUnitId = "r1",
                monetagRewardedZoneId = "old-r", adsterraNativeBannerId = "old-n",
            ),
        )
        assertEquals("n1", cfg.nativeUnitId)
        assertTrue(cfg.configured(AdFormat.INTERSTITIAL))
        val legacy = AdProviderConfig.from(
            VipRemoteAds(monetagRewardedZoneId = "old-r", adsterraNativeBannerId = "old-n"),
        )
        assertEquals("old-n", legacy.nativeUnitId)
        assertEquals("old-r", legacy.rewardedUnitId)
        // No provider named = not configured, fail-closed.
        assertFalse(legacy.configured(AdFormat.NATIVE))
    }

    @Test fun `server skip key spelling decodes`() {
        // catalog_api serves ads.skip_after_seconds; app must read it.
        val ads = Gson().fromJson(
            "{\"skip_after_seconds\":3}", VipRemoteAds::class.java)
        assertEquals(3, ads.skippableAfterSeconds)
        assertEquals(3_000L, AdCadenceLimits.from(ads).skippableAfterMs)
    }

    @Test fun `panel caps only tighten shipped ceilings`() {
        val tight = AdCadenceLimits.from(VipRemoteAds(maxPerDay = 3, maxPerHour = 1, maxPerSession = 2))
        assertEquals(3, tight.dailyCap); assertEquals(1, tight.hourlyCap); assertEquals(2, tight.sessionCap)
        val loose = AdCadenceLimits.from(VipRemoteAds(maxPerDay = 99, maxPerHour = 99, maxPerSession = 99))
        assertEquals(6, loose.dailyCap); assertEquals(2, loose.hourlyCap); assertEquals(3, loose.sessionCap)
    }

    @Test fun `daily hourly session caps refuse`() {
        val now = 10_000_000_000L
        val limits = AdCadenceLimits.SHIPPED
        val daily = AdCadenceState(enabled = true, shownAtMs = List(6) { now - it * 3_600_000L })
        assertFalse(AdCadence.due(daily, AdSurface.PRE_ROLL, limits, now))
        val hourly = AdCadenceState(enabled = true, shownAtMs = listOf(now - 1_000, now - 2_000))
        assertFalse(AdCadence.due(hourly, AdSurface.PRE_ROLL, limits, now))
        val session = AdCadenceState(enabled = true, sessionShown = 3)
        assertFalse(AdCadence.due(session, AdSurface.PRE_ROLL, limits, now))
    }

    private val rules = PremiumLockPolicy.Rules.from(
        VipPremiumLocks(
            lockedTitleIds = listOf(10), freeTitleIds = listOf(11),
            lockedSeasons = listOf("12:2"), freeEpisodes = listOf("12:2:1"),
            lockedEpisodes = listOf("13:1:3"),
            lockedQualities = listOf("1080p", "2160p"), freeQualities = listOf("720p"),
        ),
    )

    @Test fun `premium master off hides every lock`() {
        assertFalse(PremiumLockPolicy.titleLocked(false, false, false, rules, 10))
        assertFalse(PremiumLockPolicy.episodeLocked(false, false, false, rules, 13, 1, 3))
        assertFalse(PremiumLockPolicy.qualityLocked(false, false, false, rules, "1080p"))
        assertFalse(PremiumLockPolicy.locksVisible(false, false, false))
    }

    @Test fun `premium master on applies saved rules vip free`() {
        assertTrue(PremiumLockPolicy.titleLocked(true, false, false, rules, 10))
        assertFalse(PremiumLockPolicy.titleLocked(true, false, false, rules, 11))
        assertTrue(PremiumLockPolicy.seasonLocked(true, false, false, rules, 12, 2))
        assertFalse(PremiumLockPolicy.episodeLocked(true, false, false, rules, 12, 2, 1))
        assertTrue(PremiumLockPolicy.episodeLocked(true, false, false, rules, 13, 1, 3))
        assertFalse(PremiumLockPolicy.titleLocked(true, true, false, rules, 10))
        assertFalse(PremiumLockPolicy.titleLocked(true, false, true, rules, 10))
    }

    @Test fun `auto picks best free quality never locked`() {
        assertEquals(
            "720p",
            PremiumLockPolicy.bestFreeBand(
                true, false, false, rules, listOf("2160p", "1080p", "720p", "480p"),
            ),
        )
        assertEquals(
            "2160p",
            PremiumLockPolicy.bestFreeBand(
                false, false, false, rules, listOf("2160p", "1080p"),
            ),
        )
    }
}
