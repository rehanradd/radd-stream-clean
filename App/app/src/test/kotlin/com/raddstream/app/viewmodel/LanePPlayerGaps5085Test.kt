package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane P top gaps + checker 5085 priority, synthetic fixtures
 * only (no catalog copy): P1 poster clock identity, P2
 * pre-frame seek identity+generation, P3 load token latest-wins
 * + own-start seed, P4 retry bank, P6 fullscreen intent bound
 * to resolve identity and cleared on failure.
 */
class LanePPlayerGaps5085Test {

    // P1: another episode's banked/preview total never outranks
    // the selected episode's guide runtime.
    @Test
    fun `poster clock uses selected episode identity`() {
        // Selected S1E5, preview still S1E2 with a duration,
        // banked resume S1E2: guide 32m for E5 wins.
        assertEquals(
            32 * 60_000L,
            detailPosterDurationMs(
                bankedDurationMs = 2_700_000L,
                previewDurationMs = 2_600_000L,
                guideRuntimeMinutes = 32,
                postRuntimeMinutes = 120,
                selectedSeason = 1, selectedEpisode = 5,
                bankedSeason = 1, bankedEpisode = 2,
                previewSeason = 1, previewEpisode = 2,
            ),
        )
        // Same episode: banked truth wins over guide.
        assertEquals(
            1_900_000L,
            detailPosterDurationMs(
                1_900_000L, 2_000_000L, 32, 120,
                selectedSeason = 1, selectedEpisode = 5,
                bankedSeason = 1, bankedEpisode = 5,
                previewSeason = 1, previewEpisode = 5,
            ),
        )
        // Movie identity 0/0 matches a movie selection.
        assertTrue(detailClockMatchesSelection(0, 0, null, null))
        assertFalse(detailClockMatchesSelection(1, 2, 1, 5))
        assertFalse(detailClockMatchesSelection(null, null, 1, 5))
        assertTrue(detailClockMatchesSelection(1, 5, 1, 5))
    }

    // P2: seek identity is work+episode, generation is latest.
    @Test
    fun `pre-frame seek binds work episode and generation`() {
        val banked = PreFrameSeekIdentity("work-a", "Title A", 1, 5, loadToken = 7L)
        assertTrue(preFrameSeekMatchesBundle(banked, "work-a", "Title A", 1, 5))
        // Same S/E, another work: dies.
        assertFalse(preFrameSeekMatchesBundle(banked, "work-b", "Title A", 1, 5))
        // Same work, another episode: dies.
        assertFalse(preFrameSeekMatchesBundle(banked, "work-a", "Title A", 1, 6))
        // Movie seek never lands on an episode.
        val movie = PreFrameSeekIdentity("work-a", "Title A", 0, 0, loadToken = 7L)
        assertFalse(preFrameSeekMatchesBundle(movie, "work-a", "Title A", 1, 1))
        assertTrue(preFrameSeekMatchesBundle(movie, "work-a", "Title A", 0, 0))
        // Unknown identity proves nothing.
        val unknown = PreFrameSeekIdentity(null, null, 0, 0, loadToken = 7L)
        assertFalse(preFrameSeekMatchesBundle(unknown, null, null, 0, 0))
        // Generation: only the latest load applies it.
        assertTrue(preFrameSeekGenerationCurrent(7L, 7L))
        assertFalse(preFrameSeekGenerationCurrent(7L, 8L))
        assertFalse(preFrameSeekGenerationCurrent(0L, 0L))
    }

    // P3: latest token wins; own-start seeds before any await.
    @Test
    fun `load token latest wins and own start seeds synchronously`() {
        assertTrue(loadTokenIsLatest(3L, 3L))
        assertFalse(loadTokenIsLatest(2L, 3L))
        assertFalse(loadTokenIsLatest(0L, 0L))
        // Explicit override wins, including start-over 0.
        assertEquals(754_000L, streamHandleOwnStartSeedMs(754_000L, 10_000L))
        assertEquals(0L, streamHandleOwnStartSeedMs(0L, 754_000L))
        // Known scope resume seeds; unknown is own zero.
        assertEquals(754_000L, streamHandleOwnStartSeedMs(null, 754_000L))
        assertEquals(0L, streamHandleOwnStartSeedMs(null, null))
    }

    // P4: retry/dismiss bank judged before the frame clears.
    @Test
    fun `retry bank prefers seek intent then switch position`() {
        assertEquals(754_000L, retryBankPositionMs(754_000L, 12_000L))
        assertEquals(754_000L, retryBankPositionMs(null, 754_000L))
        assertEquals(0L, retryBankPositionMs(null, 0L))
        assertEquals(0L, retryBankPositionMs(null, -5L))
    }

    // P6: fullscreen intent bound to resolve identity, cleared
    // when the resolve ends without a start.
    @Test
    fun `fullscreen intent matches only its own resolve`() {
        val intent = FullscreenIntent(postKey = 42, season = 1, episode = 5, generation = 3L)
        assertTrue(fullscreenIntentMatchesResolve(intent, 42, 1, 5, 3L))
        assertFalse(fullscreenIntentMatchesResolve(intent, 42, 1, 6, 3L))
        assertFalse(fullscreenIntentMatchesResolve(intent, 43, 1, 5, 3L))
        assertFalse(fullscreenIntentMatchesResolve(intent, 42, 1, 5, 4L))
        assertFalse(fullscreenIntentMatchesResolve(null, 42, 1, 5, 3L))
        // Failure end clears; success (started) does not need to.
        assertTrue(
            fullscreenIntentClearsOnResolveEnd(
                intent, wasResolving = true, isResolving = false, playerStarted = false,
            ),
        )
        assertFalse(
            fullscreenIntentClearsOnResolveEnd(
                intent, wasResolving = true, isResolving = false, playerStarted = true,
            ),
        )
        assertFalse(
            fullscreenIntentClearsOnResolveEnd(
                intent, wasResolving = true, isResolving = true, playerStarted = false,
            ),
        )
        assertFalse(
            fullscreenIntentClearsOnResolveEnd(
                null, wasResolving = true, isResolving = false, playerStarted = false,
            ),
        )
    }
}
