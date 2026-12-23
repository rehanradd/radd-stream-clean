package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane C2 (24 Dec 2026): Next/Prev + three-dots.
 * Unknown successor is not "no successor": during loading the Next
 * button stays tappable and the tap resolves/skips; only a known
 * false hides it. Prev reads the bundle target when the UI season/
 * episode has not landed yet. More (three-dots) is an explicit tap
 * like audio/CC, so a blocking card must not swallow it. A small
 * notice (e.g. a skipped missing episode) shows during start too.
 */
class LaneC2NextPrevMoreTest {

    @Test
    fun `unknown next is visible in series context, known false is hidden`() {
        // Loading: successor lookup has not landed (null).
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, null))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, true))
        // Known last episode: spacer, no Next.
        assertFalse(PlayerAuditPolicy.canShowNext(false, true, false))
        // Episode context alone (bundle target) is enough while
        // isSeriesScope has not landed yet.
        assertTrue(
            PlayerAuditPolicy.canShowNext(
                isLive = false, isSeriesScope = false,
                hasNextEpisode = null, season = 1, episode = 2,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.canShowNext(
                isLive = false, isSeriesScope = false,
                hasNextEpisode = false, season = 1, episode = 2,
            ),
        )
        // Movie / live: never, even with a stale hasNext=true.
        assertFalse(PlayerAuditPolicy.canShowNext(false, false, true))
        assertFalse(PlayerAuditPolicy.canShowNext(false, false, null))
        assertFalse(PlayerAuditPolicy.canShowNext(true, true, null))
        assertFalse(PlayerAuditPolicy.canShowNext(true, true, true))
        // More-sheet offer follows the same unknown-is-tappable rule.
        assertTrue(PlayerAuditPolicy.canOfferNext(true, null))
        assertFalse(PlayerAuditPolicy.canOfferNext(true, false))
        assertFalse(PlayerAuditPolicy.canOfferNext(false, null))
    }

    @Test
    fun `prev uses bundle target context before ui season episode lands`() {
        // Loading S2E1: UI still 0/0, bundle target knows S2E1, so
        // Prev (season boundary) shows instead of a spacer.
        assertEquals(
            2 to 1,
            PlayerAuditPolicy.effectiveEpisodeContext(
                bundleSeason = 2, bundleEpisode = 1, uiSeason = 0, uiEpisode = 0,
            ),
        )
        assertTrue(
            PlayerAuditPolicy.canShowPreviousButton(
                isLive = false, bundleSeason = 2, bundleEpisode = 1,
                uiSeason = 0, uiEpisode = 0,
            ),
        )
        // Loading S1E2 from the bundle target.
        assertTrue(
            PlayerAuditPolicy.canShowPreviousButton(
                isLive = false, bundleSeason = 1, bundleEpisode = 2,
                uiSeason = 0, uiEpisode = 0,
            ),
        )
        // Route launch: bundle 0/0, UI knows S1E2.
        assertEquals(
            1 to 2,
            PlayerAuditPolicy.effectiveEpisodeContext(
                bundleSeason = 0, bundleEpisode = 0, uiSeason = 1, uiEpisode = 2,
            ),
        )
        assertTrue(
            PlayerAuditPolicy.canShowPreviousButton(
                isLive = false, bundleSeason = 0, bundleEpisode = 0,
                uiSeason = 1, uiEpisode = 2,
            ),
        )
        // S1E1 and movie and live: no Prev.
        assertFalse(
            PlayerAuditPolicy.canShowPreviousButton(
                isLive = false, bundleSeason = 1, bundleEpisode = 1,
                uiSeason = 0, uiEpisode = 0,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.canShowPreviousButton(
                isLive = false, bundleSeason = 0, bundleEpisode = 0,
                uiSeason = 0, uiEpisode = 0,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.canShowPreviousButton(
                isLive = true, bundleSeason = 1, bundleEpisode = 2,
                uiSeason = 1, uiEpisode = 2,
            ),
        )
        // A bundle season with no episode must not fabricate a pair
        // with a stale UI episode from another season.
        assertEquals(
            1 to 5,
            PlayerAuditPolicy.effectiveEpisodeContext(
                bundleSeason = 2, bundleEpisode = 0, uiSeason = 1, uiEpisode = 5,
            ),
        )
        // Reserved slots follow the same bundle context, so the row
        // does not jump when the UI season/episode lands.
        assertTrue(
            PlayerAuditPolicy.reservePrevNextSlots(
                isLive = false, isSeriesScope = false, episode = 1, season = 2,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.reservePrevNextSlots(
                isLive = false, isSeriesScope = false, episode = 0, season = 0,
            ),
        )
    }

    @Test
    fun `more sheet is allowed over a blocking card, never in pip`() {
        // Explicit three-dots tap, like audio/CC: blocking card or
        // not, the sheet the viewer asked for opens above it.
        assertTrue(
            PlayerAuditPolicy.canShowMoreSheet(
                inPip = false, blockingCardVisible = true, moreSheetVisible = true,
            ),
        )
        assertTrue(
            PlayerAuditPolicy.canShowMoreSheet(
                inPip = false, blockingCardVisible = false, moreSheetVisible = true,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.canShowMoreSheet(
                inPip = false, blockingCardVisible = true, moreSheetVisible = false,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.canShowMoreSheet(
                inPip = true, blockingCardVisible = false, moreSheetVisible = true,
            ),
        )
    }

    @Test
    fun `blocking card clears other sheets but keeps explicit tap sheets`() {
        val state = PlayerUiState(
            moreSheetVisible = true,
            tracksSheetVisible = true,
            subtitleSheetVisible = true,
            subtitleOffsetSheetVisible = true,
            qualitySheetVisible = true,
            speedSheetVisible = true,
            sleepSheetVisible = true,
            printSheetVisible = true,
            eqSheetVisible = true,
            decoderSheetVisible = true,
            queueSheetVisible = true,
        )
        val cleared = state.withBlockingCardSheetsHidden()
        // Explicit-tap sheets survive the card landing.
        assertTrue(cleared.moreSheetVisible)
        assertTrue(cleared.tracksSheetVisible)
        assertTrue(cleared.subtitleSheetVisible)
        assertTrue(cleared.subtitleOffsetSheetVisible)
        // Team C: quality/queue are explicit taps too (Change
        // quality / Next from More on the all-fail row); the modal
        // sheet renders above the failure row, so they survive.
        assertTrue(cleared.qualitySheetVisible)
        assertTrue(cleared.queueSheetVisible)
        assertFalse(cleared.speedSheetVisible)
        assertFalse(cleared.sleepSheetVisible)
        assertFalse(cleared.printSheetVisible)
        assertFalse(cleared.eqSheetVisible)
        assertFalse(cleared.decoderSheetVisible)
        // PiP / full clear still clears every sheet, More included.
        assertFalse(state.withAllSheetsHidden().anySheetVisible)
    }

    @Test
    fun `small notice shows during start, never in pip`() {
        // Missing-episode skip notice while the next episode starts.
        assertTrue(
            PlayerAuditPolicy.canShowPlayerNotice(inPip = false, startPhaseIsNone = false),
        )
        assertTrue(
            PlayerAuditPolicy.canShowPlayerNotice(inPip = false, startPhaseIsNone = true),
        )
        assertFalse(
            PlayerAuditPolicy.canShowPlayerNotice(inPip = true, startPhaseIsNone = false),
        )
        assertFalse(
            PlayerAuditPolicy.canShowPlayerNotice(inPip = true, startPhaseIsNone = true),
        )
    }
}
