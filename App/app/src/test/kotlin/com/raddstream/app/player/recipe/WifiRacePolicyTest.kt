package com.raddstream.app.player.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 04:19-04:20 PKT: Wi-Fi races hosts ahead hard, mobile net
 * same race with a small seed, panel cap, expiry refresh, offscreen
 * cancel, cache-hit truth. */
class WifiRacePolicyTest {

    @Test
    fun `wifi budget races twelve titles three parallel`() {
        val b = raceBudget(RaceNetwork.WIFI)
        assertEquals(12, b.titles)
        assertEquals(3, b.parallelTitles)
        assertEquals(2L * 1024 * 1024, b.seedBytes)
        assertTrue(b.cooldownMs < MINT_WARM_FRESH_MS)
    }

    @Test
    fun `mobile budget same race small seed`() {
        val b = raceBudget(RaceNetwork.MOBILE)
        assertEquals(6, b.titles)
        assertEquals(2, b.parallelTitles)
        assertEquals(256L * 1024, b.seedBytes)
        assertTrue(b.seedBytes < raceBudget(RaceNetwork.WIFI).seedBytes)
    }

    @Test
    fun `panel prewarm count caps and zero disables`() {
        assertEquals(4, raceBudget(RaceNetwork.WIFI, panelPrewarmCount = 4).titles)
        assertEquals(12, raceBudget(RaceNetwork.WIFI, panelPrewarmCount = 99).titles)
        assertFalse(raceAllowed(RaceNetwork.WIFI, mobileAllowed = true,
            playbackOrDownloadBusy = false, panelPrewarmCount = 0))
    }

    @Test
    fun `race allowed wifi and mobile by default never busy`() {
        assertTrue(raceAllowed(RaceNetwork.WIFI, mobileAllowed = false, playbackOrDownloadBusy = false))
        assertTrue(raceAllowed(RaceNetwork.MOBILE, mobileAllowed = true, playbackOrDownloadBusy = false))
        // Owner 24 Dec: mobile races without the old opt-in too.
        assertTrue(raceAllowed(RaceNetwork.MOBILE, mobileAllowed = false, playbackOrDownloadBusy = false))
        assertFalse(raceAllowed(RaceNetwork.WIFI, mobileAllowed = true, playbackOrDownloadBusy = true))
        assertFalse(raceAllowed(RaceNetwork.OFF, mobileAllowed = true, playbackOrDownloadBusy = false))
        assertFalse(raceAllowed(RaceNetwork.WIFI, mobileAllowed = true,
            playbackOrDownloadBusy = false, cooldownElapsed = false))
    }

    @Test
    fun `refresh due before freshness dies`() {
        val minted = 1_000_000L
        assertFalse(mintWarmRefreshDue(minted, minted + 59_999L, RaceNetwork.WIFI))
        assertTrue(mintWarmRefreshDue(minted, minted + 60_000L, RaceNetwork.WIFI))
        assertTrue(mintWarmRefreshDue(minted, minted + 60_000L, RaceNetwork.MOBILE))
        assertFalse(mintWarmRefreshDue(null, minted, RaceNetwork.WIFI))
    }

    @Test
    fun `offscreen cancel set is warmed minus visible`() {
        assertEquals(setOf(2, 4), offscreenCancelIds(listOf(1, 2, 3, 4), listOf(1, 3, 5)))
        assertEquals(emptySet<Int>(), offscreenCancelIds(listOf(1), listOf(1, 2)))
    }

    @Test
    fun `cache hit percent honest`() {
        assertEquals(0, mintWarmHitPercent(0, 0))
        assertEquals(75, mintWarmHitPercent(3, 1))
        assertEquals(0, mintWarmHitPercent(0, 5))
        assertEquals(100, mintWarmHitPercent(5, 0))
    }

    @Test
    fun `join stats record hits and misses`() {
        val (h0, m0) = MintWarmStore.joinStats()
        MintWarmStore.recordJoin(hit = true)
        MintWarmStore.recordJoin(hit = false)
        val (h1, m1) = MintWarmStore.joinStats()
        assertEquals(h0 + 1, h1)
        assertEquals(m0 + 1, m1)
    }
}
