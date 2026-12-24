package com.raddstream.app.player

import com.raddstream.app.data.local.AdCadenceDao
import com.raddstream.app.data.local.AdCadenceEntity
import com.raddstream.app.network.models.VipRemoteAds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Download triggers (owner 22:52 PKT): panel OFF = no offer and no
 * block; panel ON with a simulated provider = governor serves under
 * caps/frequency; VIP skipped; provider absent = download proceeds.
 */
class DownloadAdTriggersTest {

    private class FakeDao : AdCadenceDao {
        val rows = LinkedHashMap<String, AdCadenceEntity>()
        override suspend fun all(): List<AdCadenceEntity> = rows.values.toList()
        override suspend fun put(row: AdCadenceEntity) { rows[row.surface] = row }
        override suspend fun clear() { rows.clear() }
    }

    private class FakeSwitch(var enabled: Boolean = true) : AdSwitch {
        override suspend fun adsEnabled(): Boolean = enabled
    }

    private class FakePolicy(
        var allowed: Boolean = true,
        var adFree: Boolean = false,
    ) : DownloadAdPolicy {
        var asks = 0
        override suspend fun placementAllowed(placement: String): Boolean {
            asks++; return allowed
        }
        override suspend fun adFree(): Boolean = adFree
    }

    private class SimulatedProvider : AdProvider {
        override val config = AdProviderConfig(
            provider = "simulated", nativeUnitId = "n1",
            interstitialUnitId = "i1", rewardedUnitId = "r1",
        )
        var asks = 0
        override fun canFill(placement: String, format: AdFormat): Boolean {
            asks++; return config.configured(format)
        }
    }

    private class SimulatedRewarded : RewardedAdProvider {
        override val isAvailable: Boolean = true
        var shows = 0
        override fun showRewarded(
            zoneId: String,
            onRewarded: () -> Unit,
            onUnavailable: () -> Unit,
        ) { shows++; onRewarded() }
    }

    private fun triggers(
        dao: FakeDao = FakeDao(),
        clock: FixedAdWallClock = FixedAdWallClock(START),
        switch: FakeSwitch = FakeSwitch(),
        policy: FakePolicy = FakePolicy(),
        provider: AdProvider = SimulatedProvider(),
        rewarded: RewardedAdProvider = SimulatedRewarded(),
    ): Pair<DownloadAdTriggers, AdCadenceGovernor> {
        val governor = AdCadenceGovernor(
            dao, clock, ProviderAdInventory(provider), switch,
        )
        return DownloadAdTriggers(governor, provider, rewarded, policy) to governor
    }

    @Test fun `panel off no offer no impression download proceeds`() = runBlocking {
        val dao = FakeDao()
        val provider = SimulatedProvider()
        val rewarded = SimulatedRewarded()
        val (subject, governor) = triggers(
            dao = dao, policy = FakePolicy(allowed = false),
            provider = provider, rewarded = rewarded,
        )
        governor.refresh()
        assertEquals(AdDecision.None, subject.onDownloadClick())
        assertEquals(AdDecision.None, subject.onDownloadStarted())
        assertTrue("rewarded gate fail-open", subject.rewardedDownloadGate())
        assertEquals("provider never asked", 0, provider.asks)
        assertEquals(0, rewarded.shows)
        assertTrue("nothing recorded", dao.rows.isEmpty())
    }

    @Test fun `master switch off no offer even if placement allowed`() = runBlocking {
        val dao = FakeDao()
        val (subject, governor) = triggers(dao = dao, switch = FakeSwitch(enabled = false))
        governor.refresh()
        assertEquals(AdDecision.None, subject.onDownloadClick())
        assertTrue(dao.rows.isEmpty())
    }

    @Test fun `on simulated provider serves once shared frequency caps click started rewarded`() =
        runBlocking {
            val dao = FakeDao()
            val clock = FixedAdWallClock(START)
            val rewarded = SimulatedRewarded()
            val (subject, governor) = triggers(dao = dao, clock = clock, rewarded = rewarded)
            governor.refresh()
            val click = subject.onDownloadClick()
            assertTrue(click is AdDecision.Serve)
            assertEquals(AdSurface.DOWNLOAD_CLICK, (click as AdDecision.Serve).surface)
            // Same download cannot stack started/rewarded inside window.
            assertEquals(AdDecision.None, subject.onDownloadStarted())
            assertTrue(subject.rewardedDownloadGate())
            assertEquals("rewarded not shown while capped", 0, rewarded.shows)
            assertEquals(AdDecision.None, subject.onDownloadClick())
            // After shared 25-minute window, started may serve.
            clock.advance(25 * 60_000L)
            assertTrue(subject.onDownloadStarted() is AdDecision.Serve)
            assertEquals(2, governor.state.value.sessionShown)
            assertEquals(START + 25 * 60_000L, dao.rows.getValue("DOWNLOAD_STARTED").lastShownAtMs)
        }

    @Test fun `rewarded gate shows only when armed and available and always proceeds`() =
        runBlocking {
            val rewarded = SimulatedRewarded()
            val (subject, governor) = triggers(rewarded = rewarded)
            governor.refresh()
            assertTrue(subject.rewardedDownloadGate())
            assertEquals(1, rewarded.shows)
            // Capped second gate: no second show, still proceeds.
            assertTrue(subject.rewardedDownloadGate())
            assertEquals(1, rewarded.shows)
        }

    @Test fun `vip ad free skipped no impression`() = runBlocking {
        val dao = FakeDao()
        val rewarded = SimulatedRewarded()
        val (subject, governor) = triggers(
            dao = dao, policy = FakePolicy(adFree = true), rewarded = rewarded,
        )
        governor.refresh()
        assertEquals(AdDecision.None, subject.onDownloadClick())
        assertEquals(AdDecision.None, subject.onDownloadStarted())
        assertTrue(subject.rewardedDownloadGate())
        assertEquals(0, rewarded.shows)
        assertTrue(dao.rows.isEmpty())
    }

    @Test fun `provider absent download proceeds nothing claimed`() = runBlocking {
        val dao = FakeDao()
        val (subject, governor) = triggers(
            dao = dao, provider = NoAdProvider(), rewarded = NoRewardedAdProvider(),
        )
        governor.refresh()
        assertEquals(AdDecision.None, subject.onDownloadClick())
        assertEquals(AdDecision.None, subject.onDownloadStarted())
        assertTrue("fail-open", subject.rewardedDownloadGate())
        assertTrue("no impression for an ad nobody saw", dao.rows.isEmpty())
        assertFalse(NoAdProvider().canFill("download_click", AdFormat.INTERSTITIAL))
    }

    @Test fun `session cap refuses after window`() = runBlocking {
        val clock = FixedAdWallClock(START)
        val (subject, governor) = triggers(clock = clock)
        governor.publishLimits(VipRemoteAds(maxPerSession = 1))
        governor.refresh()
        assertTrue(subject.onDownloadClick() is AdDecision.Serve)
        clock.advance(26 * 60_000L)
        assertEquals(AdDecision.None, subject.onDownloadStarted())
    }

    private companion object {
        const val START = 1_730_000_000_000L
    }
}
