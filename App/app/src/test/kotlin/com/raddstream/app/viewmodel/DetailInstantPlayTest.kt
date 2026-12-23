package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team A (24 Dec 2026, APK4430 Limrun): Naruto Detail sat on a skeleton
 * >12s with no Play. Cached row must paint poster/title/Play at once,
 * skeleton below the fold only, and a Play tap while the full detail is
 * still loading must queue and fire when the layout lands — never a
 * dead tap, never waiting for cast/similar/body.
 */
class DetailInstantPlayTest {

    @Test
    fun `play tap while detail loads queues instead of dying`() {
        assertEquals(
            DetailPlayIntent.QUEUE_UNTIL_READY,
            detailPlayIntent(
                isLoading = true, hasLayout = false, playEnabled = false,
                kidsBlocked = false, hasError = false,
            ),
        )
    }

    @Test
    fun `play tap with a ready layout fires now`() {
        assertEquals(
            DetailPlayIntent.FIRE_NOW,
            detailPlayIntent(
                isLoading = false, hasLayout = true, playEnabled = true,
                kidsBlocked = false, hasError = false,
            ),
        )
    }

    @Test
    fun `ready layout with nothing playable is a dead end, not a queue`() {
        assertEquals(
            DetailPlayIntent.DEAD_END,
            detailPlayIntent(
                isLoading = false, hasLayout = true, playEnabled = false,
                kidsBlocked = false, hasError = false,
            ),
        )
    }

    @Test
    fun `kids blocked and load error never queue a play`() {
        assertEquals(
            DetailPlayIntent.DEAD_END,
            detailPlayIntent(
                isLoading = true, hasLayout = false, playEnabled = false,
                kidsBlocked = true, hasError = false,
            ),
        )
        assertEquals(
            DetailPlayIntent.DEAD_END,
            detailPlayIntent(
                isLoading = false, hasLayout = false, playEnabled = false,
                kidsBlocked = false, hasError = true,
            ),
        )
    }

    @Test
    fun `pending play fires only when layout, resume and playability all landed`() {
        assertTrue(
            pendingPlayShouldFire(
                playPending = true, hasLayout = true,
                resumeLoaded = true, playEnabled = true,
            ),
        )
        // Resume not answered yet: firing now could start S1E1 over a resume.
        assertFalse(
            pendingPlayShouldFire(
                playPending = true, hasLayout = true,
                resumeLoaded = false, playEnabled = true,
            ),
        )
        assertFalse(
            pendingPlayShouldFire(
                playPending = true, hasLayout = false,
                resumeLoaded = true, playEnabled = false,
            ),
        )
        assertFalse(
            pendingPlayShouldFire(
                playPending = false, hasLayout = true,
                resumeLoaded = true, playEnabled = true,
            ),
        )
    }

    @Test
    fun `pending play gives up honestly on a settled dead end`() {
        assertTrue(
            pendingPlayShouldGiveUp(
                playPending = true, isLoading = false, hasLayout = true,
                resumeLoaded = true, playEnabled = false,
            ),
        )
        assertFalse(
            pendingPlayShouldGiveUp(
                playPending = true, isLoading = true, hasLayout = false,
                resumeLoaded = false, playEnabled = false,
            ),
        )
    }

    @Test
    fun `instant play shows from the cached row, never in kids block`() {
        assertTrue(detailInstantPlayVisible(hasOptimistic = true, hasPost = false, kidsBlocked = false))
        assertTrue(detailInstantPlayVisible(hasOptimistic = false, hasPost = true, kidsBlocked = false))
        assertFalse(detailInstantPlayVisible(hasOptimistic = false, hasPost = false, kidsBlocked = false))
        assertFalse(detailInstantPlayVisible(hasOptimistic = true, hasPost = false, kidsBlocked = true))
    }

    @Test
    fun `focus hover long-press prewarm dedupes inside the window`() {
        assertTrue(shouldPrewarmDetail(lastPrewarmMs = null, nowMs = 1_000L))
        assertFalse(shouldPrewarmDetail(lastPrewarmMs = 1_000L, nowMs = 5_000L))
        assertTrue(shouldPrewarmDetail(lastPrewarmMs = 1_000L, nowMs = 1_000L + PREWARM_DEDUPE_MS))
        // Backwards clock never re-fires speculation.
        assertFalse(shouldPrewarmDetail(lastPrewarmMs = 5_000L, nowMs = 1_000L))
    }
}
