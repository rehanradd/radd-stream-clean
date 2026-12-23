package com.raddstream.app.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No-card rule: while a silent auto-wave fetch is already scheduled
 * after give-up, the failure row must stay down. It appears only
 * when every wave is truly done (flag cleared, still given up).
 */
class PlayerUiStateAutoWaveTest {

    private val givenUp = PlayerUiState(giveUp = "no copy left" to HandoffWhy.NO_CANDIDATE_LEFT)

    @Test
    fun `failure row hidden while auto wave pending`() {
        assertFalse(givenUp.copy(autoWavePending = true).showGiveUpActions)
        assertFalse(
            PlayerUiState(deadlineGiveUp = true, autoWavePending = true).showGiveUpActions,
        )
    }

    @Test
    fun `failure row shows after waves truly done`() {
        assertTrue(givenUp.showGiveUpActions)
        assertTrue(PlayerUiState(deadlineGiveUp = true).showGiveUpActions)
    }

    @Test
    fun `failure row never overlays playing or buffering`() {
        assertFalse(givenUp.copy(isPlaying = true).showGiveUpActions)
        assertFalse(givenUp.copy(isBuffering = true).showGiveUpActions)
        assertFalse(PlayerUiState().showGiveUpActions)
    }
}
