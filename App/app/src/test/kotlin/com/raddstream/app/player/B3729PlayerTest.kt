package com.raddstream.app.player

import com.raddstream.app.data.CacheGeneration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3729 player remaining: inventory, reserved Prev/Next, pill, PiP, duration, narrow. */
class B3729PlayerTest {

    @After
    fun resetGeneration() {
        CacheGeneration.current = null
        CacheGeneration.purging.set(false)
    }

    @Test
    fun `track inventory unknown is not known zero`() {
        assertEquals(PlayerAuditPolicy.TrackInventory.UNKNOWN, PlayerAuditPolicy.trackInventory(false, 0))
        assertEquals(PlayerAuditPolicy.TrackInventory.UNKNOWN, PlayerAuditPolicy.trackInventory(false, 3))
        assertEquals(PlayerAuditPolicy.TrackInventory.NONE, PlayerAuditPolicy.trackInventory(true, 0))
        assertEquals(PlayerAuditPolicy.TrackInventory.ONE, PlayerAuditPolicy.trackInventory(true, 1))
        assertEquals(PlayerAuditPolicy.TrackInventory.MANY, PlayerAuditPolicy.trackInventory(true, 2))
        // Fresh state: unknown, cannot cycle, no actual selection.
        val fresh = PlayerUiState()
        assertEquals(PlayerAuditPolicy.TrackInventory.UNKNOWN, fresh.audioTrackInventory)
        assertEquals(PlayerAuditPolicy.TrackInventory.UNKNOWN, fresh.subtitleTrackInventory)
        assertFalse(fresh.canCycleAudio)
        assertEquals(null, fresh.actualSelectedAudioId)
        // Known zero is a different answer.
        val knownZero = PlayerUiState(tracksKnown = true)
        assertEquals(PlayerAuditPolicy.TrackInventory.NONE, knownZero.audioTrackInventory)
        assertEquals(PlayerAuditPolicy.TrackInventory.NONE, knownZero.subtitleTrackInventory)
    }

    @Test
    fun `prev next slots reserved for series only`() {
        assertTrue(PlayerAuditPolicy.reservePrevNextSlots(isLive = false, isSeriesScope = true, episode = 1))
        assertTrue(PlayerAuditPolicy.reservePrevNextSlots(isLive = false, isSeriesScope = false, episode = 2))
        assertFalse(PlayerAuditPolicy.reservePrevNextSlots(isLive = false, isSeriesScope = false, episode = 0))
        assertFalse(PlayerAuditPolicy.reservePrevNextSlots(isLive = true, isSeriesScope = true, episode = 2))
        // Reserved does not mean shown: E1 has no Prev. Lane C2:
        // unknown successor shows tappable Next, known-false hides.
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(false, 1, 1))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, null))
        assertFalse(PlayerAuditPolicy.canShowNext(false, true, false))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, true))
    }

    @Test
    fun `duration stable against jitter and shrink, material correction lands`() {
        val learned = 5_400_000L
        // Jitter either way ignored.
        assertEquals(learned, PlayerAuditPolicy.resolveDurationMs(false, learned - 400, 0, learned))
        assertEquals(learned, PlayerAuditPolicy.resolveDurationMs(false, learned + 400, 0, learned))
        // Shrink (window/estimate re-report) refused.
        assertEquals(learned, PlayerAuditPolicy.resolveDurationMs(false, 4_800_000, 0, learned))
        // Material correction (at most half) lands.
        assertEquals(2_400_000L, PlayerAuditPolicy.resolveDurationMs(false, 2_400_000, 0, learned))
        // Real growth lands; unset keeps previous; live is zero.
        assertEquals(5_460_000L, PlayerAuditPolicy.resolveDurationMs(false, 5_460_000, 0, learned))
        assertEquals(learned, PlayerAuditPolicy.resolveDurationMs(false, -1, 0, learned))
        assertEquals(0L, PlayerAuditPolicy.resolveDurationMs(true, learned, learned, learned))
        assertEquals(learned, PlayerAuditPolicy.resolveDurationMs(false, 600_000, learned, 0))
    }

    @Test
    fun `pip close pauses, expand does not`() {
        assertEquals(
            PlayerAuditPolicy.PipExitAction.PAUSE_FOR_CLOSE,
            PlayerAuditPolicy.pipExitAction(wasInPip = true, resumed = false, stopped = true),
        )
        assertEquals(
            PlayerAuditPolicy.PipExitAction.EXPANDED,
            PlayerAuditPolicy.pipExitAction(wasInPip = true, resumed = true, stopped = false),
        )
        // Mode callback moment (neither resumed nor stopped): no decision.
        assertEquals(
            PlayerAuditPolicy.PipExitAction.NONE,
            PlayerAuditPolicy.pipExitAction(wasInPip = true, resumed = false, stopped = false),
        )
        assertEquals(
            PlayerAuditPolicy.PipExitAction.NONE,
            PlayerAuditPolicy.pipExitAction(wasInPip = false, resumed = false, stopped = true),
        )
    }

    @Test
    fun `native cue pill only for plain text in viewer look`() {
        assertTrue(PlayerAuditPolicy.nativeCuePillEligible(true, false, false))
        assertFalse(PlayerAuditPolicy.nativeCuePillEligible(false, false, false))
        assertFalse(PlayerAuditPolicy.nativeCuePillEligible(true, true, false))
        assertFalse(PlayerAuditPolicy.nativeCuePillEligible(true, false, true))
        // 3797: embedded styles no longer box plain dialogue.
        assertTrue(PlayerAuditPolicy.nativeCuePillEligible(true, false, false))
    }

    @Test
    fun `narrow chrome modes`() {
        assertEquals(PlayerAuditPolicy.TopBarChromeMode.FULL, PlayerAuditPolicy.topBarChromeMode(800))
        assertEquals(PlayerAuditPolicy.TopBarChromeMode.FULL, PlayerAuditPolicy.topBarChromeMode(600))
        assertEquals(PlayerAuditPolicy.TopBarChromeMode.COMPACT, PlayerAuditPolicy.topBarChromeMode(568))
        assertEquals(PlayerAuditPolicy.TopBarChromeMode.COMPACT, PlayerAuditPolicy.topBarChromeMode(480))
        assertEquals(PlayerAuditPolicy.TopBarChromeMode.MINIMAL, PlayerAuditPolicy.topBarChromeMode(479))
        assertEquals(PlayerAuditPolicy.TopBarChromeMode.MINIMAL, PlayerAuditPolicy.topBarChromeMode(360))
    }

    @Test
    fun `auto locks after start choice and never moves on network drop`() {
        val director = AutoQualityDirector()
        val rungs = listOf(
            LadderRung("480p", "h480"), LadderRung("720p", "h720"), LadderRung("1080p", "h1080"),
        )
        director.configure(rungs, "720p", auto = true)
        assertEquals("720p", director.currentBand)
        director.lock()
        assertTrue(director.isLocked)
        assertTrue(director.isAuto())
        assertFalse(director.isEnabled())
        // Stall + throughput collapse + thermal cap: no movement.
        director.noteBufferingStarted(0L)
        director.noteBufferingEnded(60_000L)
        assertEquals(null, director.stallStepDownTarget())
        repeat(20) { director.push(100_000L, 1_000L, it * 1_000L) }
        director.pushFallbackEstimate(100_000L, 100_000L, 0L)
        assertEquals("720p", director.targetBand())
        assertEquals("720p", director.currentBand)
        // Manual pick re-configures (new user choice), then locks again.
        director.configure(rungs, "480p", auto = false)
        assertFalse(director.isLocked)
        assertEquals("480p", director.currentBand)
    }

    @Test
    fun `episode link cache prev next instant same link bounded`() {
        val cache = EpisodeLinkCache<String>(capacity = 3, ttlMs = 1_000L)
        var lookups = 0
        fun resolve(ep: Int): String {
            cache.get(EpisodeLinkCache.key(7, 1, ep))?.let { return it }
            lookups++
            val link = "handle-e$ep-720p"
            cache.put(EpisodeLinkCache.key(7, 1, ep), link, nowMs = ep * 10L)
            return link
        }
        val e1 = resolve(1)
        val e2 = resolve(2)
        val e3 = resolve(3)
        // E3 -> Prev E1 / E2: same cached link, zero re-find, fast.
        val t0 = System.nanoTime()
        repeat(1_000) {
            assertEquals(e1, resolve(1))
            assertEquals(e2, resolve(2))
        }
        val hitMs = (System.nanoTime() - t0) / 1_000_000
        assertEquals(3, lookups)
        assertTrue("cache hits must be instant, took ${hitMs}ms", hitMs < 1_000)
        assertEquals("handle-e3-720p", e3)
        // Bounded LRU + background-only expiry flag.
        resolve(4)
        assertEquals(3, cache.size())
        assertTrue(cache.needsBackgroundValidation(EpisodeLinkCache.key(7, 1, 4), nowMs = 5_000L))
        cache.markValidated(EpisodeLinkCache.key(7, 1, 4), nowMs = 5_000L)
        assertFalse(cache.needsBackgroundValidation(EpisodeLinkCache.key(7, 1, 4), nowMs = 5_500L))
    }

    @Test
    fun `prev next pill matrix movie season last live`() {
        // Movie: nothing. Live: nothing. Season middle: both.
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(false, 0, 0))
        assertFalse(PlayerAuditPolicy.canShowNext(false, false, true))
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(true, 1, 5))
        assertFalse(PlayerAuditPolicy.canShowNext(true, true, true))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 1, 5))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, true))
        // Last episode: Prev yes, Next no. S2E1: Prev yes (boundary).
        assertFalse(PlayerAuditPolicy.canShowNext(false, true, false))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 2, 1))
        // Pill: near-end only, successor required, never ended/locked.
        assertTrue(showInPlaybackNext(1_790_000L, 1_800_000L, true, false, false))
        assertFalse(showInPlaybackNext(1_700_000L, 1_800_000L, true, false, false))
        assertFalse(showInPlaybackNext(1_790_000L, 1_800_000L, false, false, false))
        assertFalse(showInPlaybackNext(1_800_000L, 1_800_000L, true, true, false))
        assertFalse(showInPlaybackNext(1_790_000L, 0L, true, false, false))
    }

    @Test
    fun `episode link cache generation flip evicts stale writes drop`() {
        val cache = EpisodeLinkCache<String>(capacity = 3, ttlMs = 1_000L)
        val key = EpisodeLinkCache.key(7, 1, 2)
        CacheGeneration.current = "gen-a"
        CacheGeneration.purging.set(false)
        cache.put(key, "handle-e2-gen-a", nowMs = 0L)
        assertEquals("handle-e2-gen-a", cache.get(key))
        // Flip between put and get: pre-flip identity evicts.
        CacheGeneration.current = "gen-b"
        assertNull(cache.get(key))
        assertEquals(0, cache.size())
        // Landing after the flip with a fetch-start gen-a stamp drops.
        cache.put(key, "handle-e2-stale", nowMs = 10L, generation = "gen-a")
        assertEquals(0, cache.size())
        assertNull(cache.get(key))
        // During purge even a current-stamped write drops.
        CacheGeneration.purging.set(true)
        cache.put(key, "handle-e2-during", nowMs = 20L, generation = "gen-b")
        assertEquals(0, cache.size())
        CacheGeneration.purging.set(false)
        cache.put(key, "handle-e2-gen-b", nowMs = 30L, generation = "gen-b")
        assertEquals("handle-e2-gen-b", cache.get(key))
        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get(key))
    }

    @Test
    fun `episode link cache markValidated never resurrects mismatched`() {
        val cache = EpisodeLinkCache<String>(capacity = 3, ttlMs = 1_000L)
        val key = EpisodeLinkCache.key(7, 1, 2)
        CacheGeneration.current = "gen-a"
        CacheGeneration.purging.set(false)
        cache.put(key, "handle-e2-gen-a", nowMs = 0L)
        CacheGeneration.current = "gen-b"
        // Mismatched: not due for validation, markValidated no-ops.
        assertFalse(cache.needsBackgroundValidation(key, nowMs = 5_000L))
        cache.markValidated(key, nowMs = 5_000L)
        assertNull(cache.get(key))
        assertEquals(0, cache.size())
    }
}
