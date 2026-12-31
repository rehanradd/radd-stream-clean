package com.raddstream.app.viewmodel

import com.raddstream.app.data.cache.NetworkClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team5 speed lane (31 Dec 2026): the binge-preload tick runs
 * every 200 ms for the whole playback; its network probe
 * (Settings read + ConnectivityManager binder calls, main
 * thread) must not. First tick probes, then at most once per
 * [PRELOAD_NET_REFRESH_MS] — reconnect detection for an
 * opportunistic preload tolerates that window.
 */
class SpeedPolish20261231Test {

    @Test
    fun `first tick always probes`() {
        assertTrue(preloadNetRefreshDue(null, 0L, 0L))
        assertTrue(preloadNetRefreshDue(null, 10_000L, 10_000L))
    }

    @Test
    fun `inside the window the cached class stands`() {
        assertFalse(preloadNetRefreshDue(NetworkClass.WIFI, 1_000L, 1_200L))
        assertFalse(
            preloadNetRefreshDue(
                NetworkClass.NONE, 1_000L, 1_000L + PRELOAD_NET_REFRESH_MS - 1L,
            ),
        )
    }

    @Test
    fun `at the window edge it re-probes`() {
        assertTrue(
            preloadNetRefreshDue(
                NetworkClass.NONE, 1_000L, 1_000L + PRELOAD_NET_REFRESH_MS,
            ),
        )
        assertTrue(preloadNetRefreshDue(NetworkClass.MOBILE, 1_000L, 60_000L))
    }

    @Test
    fun `a backwards clock re-probes instead of sticking`() {
        assertTrue(preloadNetRefreshDue(NetworkClass.WIFI, 10_000L, 9_000L))
    }
}
