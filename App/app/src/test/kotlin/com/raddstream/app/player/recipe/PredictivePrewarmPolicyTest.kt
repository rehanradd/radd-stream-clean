package com.raddstream.app.player.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictivePrewarmPolicyTest {

    private fun candidate(
        key: String,
        surface: PrewarmSurface = PrewarmSurface.HOME,
        row: Int = 0,
        col: Int = 0,
        size: Int = 1,
        cont: Boolean = false,
        trending: Boolean = false,
        lang: Boolean = false,
        intent: Boolean = false,
    ) = PrewarmCandidate(key, surface, row, col, size, cont, trending, lang, intent)

    @Test
    fun ranking_continueHeroAndIntentBeatDeepRail() {
        val ranked = rankPrewarmCandidates(
            listOf(
                candidate("deep", row = 6, col = 9),
                candidate("rail-first", row = 1, col = 0),
                candidate("hero", row = 0, col = 2, size = 3),
                candidate("continue", row = 0, col = 1, size = 3, cont = true),
                candidate("pressed", surface = PrewarmSurface.PRESS, row = 5, col = 5, intent = true),
            ),
            cap = 5,
        )
        assertEquals(
            listOf("pressed", "continue", "hero", "rail-first", "deep"),
            ranked.map { it.key },
        )
    }

    @Test
    fun ranking_trendingLanguageAndPositionOrder() {
        val ranked = rankPrewarmCandidates(
            listOf(
                candidate("plain", col = 0),
                candidate("lang", col = 3, lang = true),
                candidate("trend", col = 4, trending = true),
                candidate("search-top", surface = PrewarmSurface.SEARCH, col = 0),
            ),
            cap = 4,
        )
        assertEquals("search-top", ranked[0].key)
        assertTrue(ranked.indexOfFirst { it.key == "trend" } <
            ranked.indexOfFirst { it.key == "plain" })
        assertTrue(ranked.indexOfFirst { it.key == "lang" } <
            ranked.indexOfFirst { it.key == "plain" })
    }

    @Test
    fun ranking_dedupesKeepingBestSeatAndCaps() {
        val ranked = rankPrewarmCandidates(
            listOf(
                candidate("same", row = 4, col = 4),
                candidate("other", row = 2, col = 0),
                candidate("same", row = 0, col = 0, size = 3),
                candidate("", row = 0, col = 0),
            ),
            cap = 1,
        )
        assertEquals(listOf("same"), ranked.map { it.key })
        assertEquals(0, ranked[0].rowIndex)
        assertTrue(rankPrewarmCandidates(listOf(candidate("x")), cap = 0).isEmpty())
    }

    @Test
    fun gate_wifiAndAllowedMobileBothMint() {
        assertEquals(
            PrewarmLevel.DETAIL_AND_MINT,
            predictivePrewarmGate(PrewarmGateInput(onWifi = true)),
        )
        // Owner correction 24 Dec: mobile races too, small seed.
        assertEquals(
            PrewarmLevel.DETAIL_AND_MINT,
            predictivePrewarmGate(
                PrewarmGateInput(onWifi = false, metered = true, mobileAllowed = true),
            ),
        )
        assertEquals(12, prewarmMintBudget(onWifi = true, PrewarmLevel.DETAIL_AND_MINT))
        assertEquals(6, prewarmMintBudget(onWifi = false, PrewarmLevel.DETAIL_AND_MINT))
        // Default mobile viewer (metered + Data Saver on) still
        // races, narrower: 2 titles, 32 KiB probe, 256 KiB seed.
        assertEquals(
            PrewarmLevel.DETAIL_AND_MINT,
            predictivePrewarmGate(
                PrewarmGateInput(
                    onWifi = false, metered = true,
                    mobileAllowed = false, dataSaver = true,
                ),
            ),
        )
        assertEquals(2, prewarmMintBudget(
            onWifi = false, PrewarmLevel.DETAIL_AND_MINT,
            dataSaver = true, metered = true))
        assertEquals(6, prewarmDetailBudget(
            onWifi = false, PrewarmLevel.DETAIL_AND_MINT,
            dataSaver = true, metered = true))
        assertEquals(32 * 1024, prewarmProbeSeedBytes(
            onWifi = false, metered = true, dataSaver = true))
        assertEquals(256L * 1024, prewarmPreviewSeedBytes(
            onWifi = false, metered = true, dataSaver = true))
        assertEquals(256L * 1024, prewarmPreviewSeedBytes(
            onWifi = true, metered = false, dataSaver = true))
        // Mobile without user Data Saver: full 10-20s seed, same as Wi-Fi.
        assertEquals(null, prewarmPreviewSeedBytes(
            onWifi = false, metered = true, dataSaver = false))
        // ~15s seed at band bitrate, both networks; saver shrinks.
        assertTrue(seedBytesForBand("720p", dataSaver = false) >= 5 * 1024 * 1024)
        assertTrue(seedBytesForBand("480p", dataSaver = false) >= 2 * 1024 * 1024)
        assertEquals(256 * 1024, seedBytesForBand("720p", dataSaver = true))
    }

    @Test
    fun gate_neverStealsPlaybackOrDownload() {
        for (busy in listOf(
            PrewarmGateInput(onWifi = true, playbackBusy = true),
            PrewarmGateInput(onWifi = true, downloadBusy = true),
        )) {
            assertEquals(PrewarmLevel.NONE, predictivePrewarmGate(busy))
            assertEquals(
                PrewarmLevel.DETAIL_ONLY,
                predictivePrewarmGate(busy.copy(intent = true)),
            )
            assertEquals(0, prewarmMintBudget(true, predictivePrewarmGate(busy)))
        }
    }

    @Test
    fun gate_dataSaverBatteryPanelMeteredKids() {
        // Data Saver shrinks budget/seed, never blocks the race.
        assertEquals(
            PrewarmLevel.DETAIL_AND_MINT,
            predictivePrewarmGate(PrewarmGateInput(onWifi = true, dataSaver = true)),
        )
        assertEquals(
            PrewarmLevel.NONE,
            predictivePrewarmGate(PrewarmGateInput(onWifi = true, batterySaver = true)),
        )
        assertEquals(
            PrewarmLevel.NONE,
            predictivePrewarmGate(PrewarmGateInput(onWifi = true, panelEnabled = false)),
        )
        // Metered without the old mobile opt-in still races.
        assertEquals(
            PrewarmLevel.DETAIL_AND_MINT,
            predictivePrewarmGate(
                PrewarmGateInput(metered = true, mobileAllowed = false),
            ),
        )
        // Kids: detail warm stays, mint withheld.
        assertEquals(
            PrewarmLevel.DETAIL_ONLY,
            predictivePrewarmGate(PrewarmGateInput(onWifi = true, kidsMode = true)),
        )
        assertEquals(
            PrewarmLevel.NONE,
            predictivePrewarmGate(PrewarmGateInput(onWifi = true, offline = true)),
        )
    }

    @Test
    fun ttl_freshRefreshSoonExpiredUnknown() {
        val minted = 1_000_000L
        assertEquals(WarmFreshness.FRESH, warmFreshness(minted, minted + 10_000L))
        assertEquals(
            WarmFreshness.REFRESH_SOON,
            warmFreshness(minted, minted + MINT_WARM_FRESH_MS * 3 / 4),
        )
        assertEquals(
            WarmFreshness.EXPIRED,
            warmFreshness(minted, minted + MINT_WARM_FRESH_MS + 1),
        )
        assertEquals(WarmFreshness.UNKNOWN, warmFreshness(null, minted))
        assertEquals(WarmFreshness.UNKNOWN, warmFreshness(minted, minted - 1))
        // Recipe TTL shorter than the 90 s cap wins.
        assertEquals(
            WarmFreshness.EXPIRED,
            warmFreshness(minted, minted + 31_000L, mintTtlSeconds = 30L),
        )
        assertFalse(shouldRefreshWarm(minted, minted + 1_000L, stillVisible = true))
        assertTrue(
            shouldRefreshWarm(
                minted, minted + MINT_WARM_FRESH_MS, stillVisible = true,
            ),
        )
        assertFalse(
            shouldRefreshWarm(
                minted, minted + MINT_WARM_FRESH_MS, stillVisible = false,
            ),
        )
    }

    @Test
    fun cancelOffscreen_keepsVisibleAndIntent() {
        assertEquals(
            setOf("gone1", "gone2"),
            prewarmCancelKeys(
                activeKeys = listOf("visible", "pressed", "gone1", "gone2"),
                visibleKeys = listOf("visible"),
                intentKeys = listOf("pressed"),
            ),
        )
        assertTrue(prewarmCancelKeys(emptyList(), listOf("a")).isEmpty())
    }
}
