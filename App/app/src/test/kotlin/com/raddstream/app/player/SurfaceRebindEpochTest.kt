package com.raddstream.app.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Frozen frame after decoder-rescue rebuild (31 Dec 2026): the
 * service swaps in a new ExoPlayer under the SAME MediaController,
 * so PlayerViews that only rebind on controller-identity change
 * keep painting the released player's last frame while the clock
 * advances. The rebuild epoch is the rebind signal.
 */
class SurfaceRebindEpochTest {

    @Test fun samePlayerSameEpochNoRebind() {
        assertFalse(surfaceRebindNeeded(samePlayer = true, boundEpoch = 3L, currentEpoch = 3L))
    }

    @Test fun samePlayerNewEpochRebinds() {
        // The frozen-frame case: controller identity unchanged,
        // player underneath rebuilt.
        assertTrue(surfaceRebindNeeded(samePlayer = true, boundEpoch = 3L, currentEpoch = 4L))
    }

    @Test fun differentPlayerAlwaysRebinds() {
        assertTrue(surfaceRebindNeeded(samePlayer = false, boundEpoch = 3L, currentEpoch = 3L))
        assertTrue(surfaceRebindNeeded(samePlayer = false, boundEpoch = 3L, currentEpoch = 4L))
    }

    @Test fun neverBoundRebinds() {
        assertTrue(surfaceRebindNeeded(samePlayer = true, boundEpoch = -1L, currentEpoch = 0L))
    }

    @Test fun epochStartsAtZeroAndIncrementsPerRebuild() {
        val store = PlayerSessionStore()
        assertEquals(0L, store.playerRebuildEpoch.value)
        store.notePlayerRebuilt()
        assertEquals(1L, store.playerRebuildEpoch.value)
        store.notePlayerRebuilt()
        assertEquals(2L, store.playerRebuildEpoch.value)
    }

    private fun src(path: String) = File(path).readText()

    private fun count(haystack: String, needle: String) =
        haystack.split(needle).size - 1

    @Test fun serviceBumpsEpochAfterRepointingSession() {
        val s = src("src/main/kotlin/com/raddstream/app/player/PlaybackService.kt")
        val setPlayer = s.indexOf("mediaSession?.setPlayer(exo)")
        val bump = s.indexOf("store.notePlayerRebuilt()")
        assertTrue("setPlayer missing", setPlayer >= 0)
        assertTrue("epoch bump must follow setPlayer", bump > setPlayer)
        // Rebuild reload keeps a local copy local.
        assertTrue(s.contains("isLocalCopy = isLocalPlaybackUri(rendition.playback.playUrl)"))
    }

    @Test fun allThreePlayerViewsConsumeEpoch() {
        val player = src("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
        val detail = src("src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
        // PlayerScreen.PlayerSurface: one surface.
        assertEquals(1, count(player, "PlayerSessionStore.Instance.playerRebuildEpoch.collectAsState()"))
        assertEquals(1, count(player, "surfaceRebindNeeded(view.player === player"))
        // DetailScreen: DetailOnePlayerSurface + Detail inline.
        assertEquals(2, count(detail, "PlayerSessionStore.Instance.playerRebuildEpoch.collectAsState()"))
        assertEquals(1, count(detail, "surfaceRebindNeeded(it.player === controller"))
        assertEquals(1, count(detail, "surfaceRebindNeeded(it.player === player"))
        // Every rebind clears then re-sets the same player, and the
        // factory records the creation epoch (no double-bind).
        assertTrue(count(player, "view.player = null") >= 1)
        assertTrue(count(detail, "it.player = null") >= 2)
        assertEquals(2, count(player, "boundRebuildEpoch[0] = playerRebuildEpoch"))
        // Detail: factory record + update record per surface.
        assertEquals(4, count(detail, "boundRebuildEpoch[0] = playerRebuildEpoch"))
    }
}
