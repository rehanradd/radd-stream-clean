package com.raddstream.app.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Avengers winner stall: inline copy must skip to next recipe. */
class DetailInlineStallSkip20261231Test {
    @Test fun playingIntentNoProgressPastBudgetSkips() {
        assertTrue(detailInlineStallShouldSkip(
            userStarted = true, playing = true, paused = false,
            capped = false, inlineError = false,
            msSinceProgress = DETAIL_INLINE_STALL_SKIP_MS))
    }
    @Test fun insideBudgetWaits() {
        assertFalse(detailInlineStallShouldSkip(
            userStarted = true, playing = true, paused = false,
            capped = false, inlineError = false,
            msSinceProgress = DETAIL_INLINE_STALL_SKIP_MS - 1))
    }
    @Test fun viewerPauseNeverSkips() {
        assertFalse(detailInlineStallShouldSkip(
            userStarted = true, playing = false, paused = false,
            capped = false, inlineError = false, msSinceProgress = 60_000))
        assertFalse(detailInlineStallShouldSkip(
            userStarted = true, playing = true, paused = true,
            capped = false, inlineError = false, msSinceProgress = 60_000))
    }
    @Test fun preTapCapAndErrorNeverSkip() {
        assertFalse(detailInlineStallShouldSkip(
            userStarted = false, playing = true, paused = false,
            capped = false, inlineError = false, msSinceProgress = 60_000))
        assertFalse(detailInlineStallShouldSkip(
            userStarted = true, playing = true, paused = false,
            capped = true, inlineError = false, msSinceProgress = 60_000))
        assertFalse(detailInlineStallShouldSkip(
            userStarted = true, playing = true, paused = false,
            capped = false, inlineError = true, msSinceProgress = 60_000))
    }
}
