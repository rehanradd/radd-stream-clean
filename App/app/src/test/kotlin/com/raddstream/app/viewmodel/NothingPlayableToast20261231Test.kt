package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Screenshot flaw 17 Dec 2026 (Ramayana playing 0:09, Avengers 0:00):
 * "Nothing playable on this print yet." toasted over a playing copy,
 * and a Continue Watching card for a barely-started title.
 */
class NothingPlayableToast20261231Test {

    @Test
    fun playableProofClearsNothingPlayableToast() {
        assertNull(
            actionMessageAfterPlayableProof(
                "Nothing playable on this print yet.", playableProof = true,
            ),
        )
        assertNull(
            actionMessageAfterPlayableProof(
                "Nothing playable on this title yet. Try again.", playableProof = true,
            ),
        )
        assertNull(
            actionMessageAfterPlayableProof(
                "This title isn't available right now. Try again later.",
                playableProof = true,
            ),
        )
    }

    @Test
    fun noProofKeepsToastAndOtherMessagesSurviveProof() {
        assertEquals(
            "Nothing playable on this print yet.",
            actionMessageAfterPlayableProof(
                "Nothing playable on this print yet.", playableProof = false,
            ),
        )
        assertEquals(
            "Added to My List",
            actionMessageAfterPlayableProof("Added to My List", playableProof = true),
        )
        assertNull(actionMessageAfterPlayableProof(null, playableProof = true))
    }

    @Test
    fun inlineCopyProvesOnlyItsOwnPrint() {
        val inline = DetailInlinePreview(
            url = "https://cdn.example/movie.mp4",
            releaseId = 42,
            season = null,
            episode = null,
        )
        assertTrue(inlinePreviewProvesPrintPlayable(inline, 42, null, null))
        assertFalse(inlinePreviewProvesPrintPlayable(inline, 43, null, null))
        assertFalse(inlinePreviewProvesPrintPlayable(null, 42, null, null))
        assertFalse(
            inlinePreviewProvesPrintPlayable(
                inline.copy(url = " "), 42, null, null,
            ),
        )
    }

    @Test
    fun inlineCopyScopeFallbackNeverCrossesEpisode() {
        val inline = DetailInlinePreview(
            url = "https://cdn.example/e2.m3u8",
            releaseId = 0,
            season = 1,
            episode = 2,
        )
        assertTrue(inlinePreviewProvesPrintPlayable(inline, 0, 1, 2))
        assertFalse(inlinePreviewProvesPrintPlayable(inline, 0, 1, 3))
        assertFalse(inlinePreviewProvesPrintPlayable(inline, 0, null, null))
    }

    @Test
    fun continueWatchingPlaceholderRemovedRealProgressKept() {
        // Screenshot: 0:09 inline / 0:00 start = placeholder, stale.
        assertTrue(shouldRemoveContinueWatchingOnNothingPlayable(0L, 7_200_000L))
        assertTrue(shouldRemoveContinueWatchingOnNothingPlayable(9_000L, 7_200_000L))
        // Finished row is stale too.
        assertTrue(shouldRemoveContinueWatchingOnNothingPlayable(7_195_000L, 7_200_000L))
        // Truly watched: real progress survives a transient failure.
        assertFalse(shouldRemoveContinueWatchingOnNothingPlayable(600_000L, 7_200_000L))
        assertFalse(shouldRemoveContinueWatchingOnNothingPlayable(600_000L, 0L))
    }
}
