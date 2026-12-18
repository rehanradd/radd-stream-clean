package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3685 player main flaws: duration, controls, quality, centre card, Prev/Next. */
class B3685PlayerTest {

    @Test
    fun `catalog runtime is display fallback, learned duration wins`() {
        // Ramparts-style episode: header-less print, Media3 unset.
        val catalog = PlayerAuditPolicy.catalogDurationMs(24, packed = false)
        assertEquals(24 * 60_000L, catalog)
        assertEquals(catalog, PlayerAuditPolicy.displayDurationMs(0L, catalog, 60_000L))
        // Learned real duration replaces the catalog estimate.
        assertEquals(1_500_000L, PlayerAuditPolicy.displayDurationMs(1_500_000L, catalog, 60_000L))
        // Endgame movie runtime.
        assertEquals(181 * 60_000L, PlayerAuditPolicy.catalogDurationMs(181, packed = false))
        // Packed season file / absurd / missing runtime: honest unknown.
        assertEquals(0L, PlayerAuditPolicy.catalogDurationMs(24, packed = true))
        assertEquals(0L, PlayerAuditPolicy.catalogDurationMs(null, packed = false))
        assertEquals(0L, PlayerAuditPolicy.catalogDurationMs(0, packed = false))
        assertEquals(0L, PlayerAuditPolicy.catalogDurationMs(10_000, packed = false))
        // Position past catalog runtime: runtime was wrong, --:-- not fake.
        // 3745 far seek past catalog: stable, never --:--
        assertEquals(catalog + 1, PlayerAuditPolicy.displayDurationMs(0L, catalog, catalog + 1))
        assertEquals(0L, PlayerAuditPolicy.displayDurationMs(0L, 0L, 60_000L))
        // UiState wiring.
        val state = PlayerUiState(positionMs = 60_000L, catalogDurationMs = catalog)
        assertEquals(catalog, state.displayDurationMs)
    }

    @Test
    fun `paused controls stay, auto-hide only while playing settled`() {
        assertTrue(PlayerAuditPolicy.controlsAfterTap(visible = true, isPlaying = false))
        assertTrue(PlayerAuditPolicy.controlsAfterTap(visible = false, isPlaying = false))
        assertFalse(PlayerAuditPolicy.controlsAfterTap(visible = true, isPlaying = true))
        assertTrue(PlayerAuditPolicy.controlsAfterTap(visible = false, isPlaying = true))
        assertTrue(PlayerAuditPolicy.controlsAutoHideAllowed(true, true, false, true, false))
        assertFalse(PlayerAuditPolicy.controlsAutoHideAllowed(true, false, false, true, false))
        assertFalse(PlayerAuditPolicy.controlsAutoHideAllowed(true, true, true, true, false))
        assertFalse(PlayerAuditPolicy.controlsAutoHideAllowed(true, true, false, false, false))
        assertFalse(PlayerAuditPolicy.controlsAutoHideAllowed(true, true, false, true, true))
    }

    @Test
    fun `quality label is Auto with band or manual band, never fake`() {
        assertEquals(
            "Auto · 480P",
            PlayerUiState(qualityAuto = true, autoQualityBand = "480p", qualityBand = "720p")
                .qualityChoiceLabel,
        )
        assertEquals("Auto", PlayerUiState(qualityAuto = true).qualityChoiceLabel)
        assertEquals(
            "720P",
            PlayerUiState(qualityAuto = false, qualityBand = "720p").qualityChoiceLabel,
        )
        assertNull(PlayerUiState(qualityAuto = false).qualityChoiceLabel)
    }

    @Test
    fun `centre feedback is never a big card or plate`() {
        for (stage in StartDeadlineStage.entries) {
            val feedback = playerCenterFeedback(
                startPhase = StartPhase.STARTING,
                startDeadlineStage = stage,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = true,
            )
            assertEquals(PlayerCenterFeedback.SPINNER, feedback)
        }
        assertEquals(
            PlayerCenterFeedback.NONE,
            playerCenterFeedback(StartPhase.NONE, StartDeadlineStage.SILENT, false, true, false, true),
        )
    }

    @Test
    fun `prev next respect season boundaries and movies`() {
        // Ramparts S1E1: no Prev. S1E2: Prev. S2E1: Prev into S1 last.
        assertFalse(PlayerAuditPolicy.canShowPrevious(1, 1))
        assertTrue(PlayerAuditPolicy.canShowPrevious(1, 2))
        assertTrue(PlayerAuditPolicy.canShowPrevious(2, 1))
        // Movie: never.
        assertFalse(PlayerAuditPolicy.canShowPrevious(0, 0))
        // Next candidates cross the season boundary, then stop being invented.
        assertEquals(
            listOf(1 to 13, 2 to 1),
            PlayerAuditPolicy.nextEpisodeCandidates(1, 12),
        )
        assertEquals(emptyList<Pair<Int, Int>>(), PlayerAuditPolicy.nextEpisodeCandidates(0, 0))
        // Last episode of previous season from guide, else option scopes.
        assertEquals(
            12,
            PlayerAuditPolicy.lastEpisodeOfSeason(1, listOf(1 to 12, 2 to 10), emptyList()),
        )
        assertEquals(
            8,
            PlayerAuditPolicy.lastEpisodeOfSeason(
                1, emptyList(), listOf(1 to 3, 1 to 8, 2 to 1, null to 9),
            ),
        )
        assertNull(PlayerAuditPolicy.lastEpisodeOfSeason(1, emptyList(), emptyList()))
    }
}
