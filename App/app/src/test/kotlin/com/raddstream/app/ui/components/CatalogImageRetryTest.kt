package com.raddstream.app.ui.components

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Samsung RTL (v1.1.2, Issue 5): Salaar's poster URL is alive, yet the
 * phone showed the dark "SA" fallback — one transient fetch failure, and
 * Coil's single attempt left the tile failed for the whole visit. A failed
 * load now re-requests, bounded, and the fallback is tappable to try again.
 * The bound is what this pins: the first load plus two re-requests, then
 * no more automatic attempts — a permanently dead URL must not
 * re-request forever, and a tap (which is deliberate) is never bounded.
 */
class CatalogImageRetryTest {

    @Test
    fun retriesTheFirstFourFailures() {
        assertTrue(shouldAutoRetryImage(attempt = 0))
        assertTrue(shouldAutoRetryImage(attempt = 1))
        assertTrue(shouldAutoRetryImage(attempt = 2))
        assertTrue(shouldAutoRetryImage(attempt = 3))
    }

    @Test
    fun stopsAutomaticRetriesAfterTheBound() {
        assertFalse(shouldAutoRetryImage(attempt = 4))
        assertFalse(shouldAutoRetryImage(attempt = 5))
        assertFalse(shouldAutoRetryImage(attempt = 99))
    }

    @Test
    fun respectsAnExplicitBound() {
        assertTrue(shouldAutoRetryImage(attempt = 0, maxAutoRetries = 1))
        assertFalse(shouldAutoRetryImage(attempt = 1, maxAutoRetries = 1))
        assertFalse(shouldAutoRetryImage(attempt = 0, maxAutoRetries = 0))
    }

    // ── Video audit issue 22 (Nov 2026): the delayed retry ────────────

    @Test
    fun delayedRetryFiresFourTimes() {
        // Revyl 3407 (11 Dec 2026): one delayed retry stranded a poster
        // that stalled past the deadline twice — three gives a visible
        // tile ~60 s of second chances before it rests on the fallback.
        assertTrue(shouldDelayedRetryImage(delayedAttempts = 0))
        assertTrue(shouldDelayedRetryImage(delayedAttempts = 1))
        assertTrue(shouldDelayedRetryImage(delayedAttempts = 2))
        assertTrue(shouldDelayedRetryImage(delayedAttempts = 3))
    }

    @Test
    fun delayedRetryStopsAfterFour() {
        assertFalse(shouldDelayedRetryImage(delayedAttempts = 4))
        assertFalse(shouldDelayedRetryImage(delayedAttempts = 99))
    }

    // Small-flaws lane (poster blank): a blank/placeholder/logo
    // poster never wins the tile — the backdrop candidate paints,
    // and a row with no usable art at all yields no candidate, so
    // PosterCard paints the branded fallback instead of a blank.
    @Test
    fun posterCandidatesSkipBlankAndPlaceholderArt() {
        val backdropOnly = Post(
            id = 1, title = "T", posterUrl = "  ",
            backdropUrls = "[\"https://img.example/backdrop.jpg\"]",
        )
        assertEquals(
            listOf("https://img.example/backdrop.jpg"),
            posterCandidateUrls(backdropOnly),
        )
        val placeholderPoster = Post(
            id = 2, title = "T",
            posterUrl = "https://img.example/no-poster.jpg",
            backdropUrls = "[\"https://img.example/backdrop.jpg\"]",
        )
        assertEquals(
            listOf("https://img.example/backdrop.jpg"),
            posterCandidateUrls(placeholderPoster),
        )
        val noArt = Post(id = 3, title = "T", posterUrl = null, backdropUrls = null)
        assertTrue(posterCandidateUrls(noArt).isEmpty())
    }

    // Small-flaws lane (badge overlap): top-start pills stack in
    // one Column in language/premium/downloaded order; non-Home
    // language stays top-end outside the stack. Rating lifts
    // clear of a bottom-end control.
    @Test
    fun posterBadgeStackOrderAndRatingLift() {
        assertEquals(
            listOf(PosterBadge.Language, PosterBadge.Premium, PosterBadge.Downloaded),
            posterBadgeStack(
                homeRailStyle = true, languageShown = true,
                premiumLocked = true, isDownloaded = true,
            ),
        )
        assertEquals(
            listOf(PosterBadge.Premium, PosterBadge.Downloaded),
            posterBadgeStack(
                homeRailStyle = false, languageShown = true,
                premiumLocked = true, isDownloaded = true,
            ),
        )
        assertEquals(
            listOf(PosterBadge.Downloaded),
            posterBadgeStack(
                homeRailStyle = false, languageShown = true,
                premiumLocked = false, isDownloaded = true,
            ),
        )
        assertTrue(
            posterBadgeStack(
                homeRailStyle = true, languageShown = false,
                premiumLocked = false, isDownloaded = false,
            ).isEmpty(),
        )
        assertEquals(8, posterRatingBottomPaddingDp(hasBottomEndControl = false))
        assertEquals(52, posterRatingBottomPaddingDp(hasBottomEndControl = true))
    }
}
