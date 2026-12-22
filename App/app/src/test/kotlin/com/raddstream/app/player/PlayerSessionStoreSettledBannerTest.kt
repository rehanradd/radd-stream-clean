package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Silent fallback (mockup): hopping to the next copy/host, a decoder
 * mode, or a lower refused band shows no trying/fallback banner and
 * no host/step text. The old Advance hop announced
 * "Playing: <quality · host>" before that copy had even loaded —
 * leaking the host and claiming playback that might then fail.
 * Buffering beside the title is the only wait signal; the error
 * card appears only after every copy fails (PlayerScreen gating).
 */
class PlayerSessionStoreSettledBannerTest {

    private fun twoRungStore(): PlayerSessionStore {
        val store = PlayerSessionStore()
        store.installBundle(
            PlaybackBundle(
                renditions = listOf(
                    PlaybackRendition(
                        rank = 1,
                        print = PrintInfo(resolution = "1080p"),
                        playback = PlaybackInfo(host = "vidout"),
                    ),
                    PlaybackRendition(
                        rank = 2,
                        print = PrintInfo(resolution = "720p"),
                        playback = PlaybackInfo(host = "vidrift"),
                    ),
                ),
            ),
        )
        return store
    }

    @Test
    fun `fallback hop to next copy is silent and names no host`() {
        val store = twoRungStore()
        store.appendFailover(
            listOf(
                FailoverRecord(
                    rank = 1,
                    releaseId = 1,
                    label = "1080p",
                    reason = "This is no longer available.",
                    action = "skipped to next rank",
                ),
            ),
        )
        store.setActiveIndex(1)

        assertEquals(1, store.activeRenditionIndex.value)
        assertNull(store.settledBanner.value)
    }

    @Test
    fun `hop clears a stale banner instead of leaving a false playing claim`() {
        val store = twoRungStore()
        store.announceQualityChange("1080p")
        assertEquals("Quality changed to 1080p", store.settledBanner.value)

        store.setActiveIndex(1)

        assertNull(store.settledBanner.value)
    }

    @Test
    fun `first copy selection is silent too`() {
        val store = twoRungStore()
        store.setActiveIndex(0)
        assertNull(store.settledBanner.value)
    }
}
