package com.raddstream.app.viewmodel

import com.raddstream.app.ui.screens.detailInlinePrepareAllowed
import com.raddstream.app.ui.screens.detailInlineShowsPlayer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Instant-play P0 (31 Dec 2026): similar speculation gated on this
 * title's readiness, paused inline pre-prepare only on the inline
 * hero surface, and explicit Play intent owning a minted load
 * (Avengers first tap sat paused at 0:00 for 60 s on device).
 */
class DetailInstantPlayP0Test {

    @Test
    fun `similar queue waits for own readiness or the cap`() {
        assertFalse(
            detailSimilarQueueAllowed(
                ownReady = false, capElapsed = false,
                playStarting = false, playbackActive = false,
            ),
        )
        assertTrue(
            detailSimilarQueueAllowed(
                ownReady = true, capElapsed = false,
                playStarting = false, playbackActive = false,
            ),
        )
        assertTrue(
            detailSimilarQueueAllowed(
                ownReady = false, capElapsed = true,
                playStarting = false, playbackActive = false,
            ),
        )
    }

    @Test
    fun `similar queue never starts beside playback`() {
        assertFalse(
            detailSimilarQueueAllowed(
                ownReady = true, capElapsed = true,
                playStarting = true, playbackActive = false,
            ),
        )
        assertFalse(
            detailSimilarQueueAllowed(
                ownReady = true, capElapsed = true,
                playStarting = false, playbackActive = true,
            ),
        )
    }

    @Test
    fun `inline pre-prepare only when inline is the hero surface`() {
        assertTrue(
            detailInlinePrepareAllowed(
                hasPreview = true, inlineFailed = false, playEnabled = true,
                matchesSelection = true, playerAvailable = false,
                playerStarted = false,
            ),
        )
        // One-player hero: preparing inline too = second decoder.
        assertFalse(
            detailInlinePrepareAllowed(
                hasPreview = true, inlineFailed = false, playEnabled = true,
                matchesSelection = true, playerAvailable = true,
                playerStarted = false,
            ),
        )
        assertFalse(
            detailInlinePrepareAllowed(
                hasPreview = true, inlineFailed = true, playEnabled = true,
                matchesSelection = true, playerAvailable = false,
                playerStarted = false,
            ),
        )
        assertFalse(
            detailInlinePrepareAllowed(
                hasPreview = true, inlineFailed = false, playEnabled = true,
                matchesSelection = false, playerAvailable = false,
                playerStarted = false,
            ),
        )
        // Visibility still needs the tap: poster unchanged pre-tap.
        assertFalse(
            detailInlineShowsPlayer(
                hasPreview = true, inlineFailed = false, playEnabled = true,
                userStarted = false,
            ),
        )
    }

    @Test
    fun `minted load follows explicit intent not paused controller`() {
        // Explicit Play, controller paused by arm/handleLoad: play.
        assertTrue(mintedLoadPlayWhenReady(explicitPlayIntent = true, controllerPlayWhenReady = false))
        assertTrue(mintedLoadPlayWhenReady(explicitPlayIntent = true, controllerPlayWhenReady = null))
        // Viewer paused: minted copy stays paused.
        assertFalse(mintedLoadPlayWhenReady(explicitPlayIntent = false, controllerPlayWhenReady = true))
        assertFalse(mintedLoadPlayWhenReady(explicitPlayIntent = false, controllerPlayWhenReady = false))
    }
}
