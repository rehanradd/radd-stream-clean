package com.raddstream.app.ui.screens

import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Seekbar own-clock truth (27 Dec 2026): new title starts 0:00 with
 * an empty line, position/buffered clamp to this title's own
 * duration, catalog duration never stretches to a shared clock,
 * and drag maps x to the exact target time.
 */
class SeekbarOwnClock20261227Test {

    @Test
    fun freshTitlePaintsEmptyLineAtStart() {
        assertEquals(0L, seekbarDisplayPositionMs(0L, 3_240_000L))
        assertEquals(0f, scrubberFraction(seekbarDisplayPositionMs(0L, 3_240_000L), 3_240_000L))
        assertEquals(0L, seekbarDisplayBufferedMs(0L, 0L, 3_240_000L))
    }

    @Test
    fun sharedPositionClampsToOwnDurationNeverStretchesIt() {
        // Previous title clock 20:37 on a 24:00 episode, and past it.
        assertEquals(1_237_000L, seekbarDisplayPositionMs(1_237_000L, 1_440_000L))
        assertEquals(1_440_000L, seekbarDisplayPositionMs(9_999_000L, 1_440_000L))
        assertEquals(1_440_000L, PlayerAuditPolicy.displayDurationMs(0L, 1_440_000L, 9_999_000L))
        assertEquals(0L, PlayerAuditPolicy.remainingMs(1_440_000L, 9_999_000L))
    }

    @Test
    fun bufferedLineNeverBehindPlayedNeverPastOwnEnd() {
        // Buffered behind playhead after a seek: line meets played.
        assertEquals(600_000L, seekbarDisplayBufferedMs(300_000L, 600_000L, 3_240_000L))
        // Previous title buffered edge past this end: clamps.
        assertEquals(1_440_000L, seekbarDisplayBufferedMs(9_999_000L, 0L, 1_440_000L))
        // Honest buffered ahead paints as measured.
        assertEquals(660_000L, seekbarDisplayBufferedMs(660_000L, 600_000L, 3_240_000L))
    }

    @Test
    fun dragMapsExactTimeBothSurfaces() {
        // Half track of 54:00 = 27:00 exactly; ends clamp exact.
        assertEquals(1_620_000L, scrubberDragTargetMs(540f, 0f, 1080f, 3_240_000L, 0L))
        assertEquals(0L, scrubberDragTargetMs(-50f, 0f, 1080f, 3_240_000L, 600_000L))
        assertEquals(3_240_000L, scrubberDragTargetMs(2_000f, 0f, 1080f, 3_240_000L, 0L))
        // Quarter track of 24:00 episode = 6:00 exactly.
        assertEquals(360_000L, scrubberDragTargetMs(270f, 0f, 1080f, 1_440_000L, 0L))
        // Long title exactness: 1/3 of 10,800,001ms in Double math,
        // Float multiplication landed whole seconds off.
        assertEquals(3_600_000L, scrubberDragTargetMs(360f, 0f, 1080f, 10_800_001L, 0L))
    }

    @Test
    fun newTitleSeekbarStartsOwnZeroOrOwnResumeNeverSharedClock() {
        // Shared previous clock 20:37 in position/buffered, fresh
        // load own start 0: line paints 0:00 empty before first frame.
        val fresh = PlayerUiState(
            positionMs = 1_237_000L, bufferedMs = 1_300_000L,
            ownStartPositionMs = 0L, catalogDurationMs = 3_240_000L,
            firstFrameRendered = false,
        )
        assertEquals(0L, fresh.displayPositionMs)
        assertEquals(0L, fresh.displayBufferedMs)
        assertEquals(0f, scrubberFraction(fresh.displayPositionMs, fresh.displayDurationMs))
        // Own saved resume 12:34 paints exactly there, not shared.
        val resumed = fresh.copy(ownStartPositionMs = 754_000L)
        assertEquals(754_000L, resumed.displayPositionMs)
        assertEquals(754_000L, resumed.displayBufferedMs)
        // Resume offer is own truth too.
        assertEquals(754_000L, fresh.copy(resumeOfferMs = 754_000L).displayPositionMs)
        // After first frame the live own position owns the line.
        val playing = fresh.copy(firstFrameRendered = true, positionMs = 61_000L, bufferedMs = 90_000L)
        assertEquals(61_000L, playing.displayPositionMs)
        assertEquals(90_000L, playing.displayBufferedMs)
        // Build 5059: lastFirstFrameMs is a timing stamp, not a
        // frame. No frame on this load = clock frozen at own
        // start, however far the raw position ran (Dalimb).
        val switching = fresh.copy(lastFirstFrameMs = 900L, positionMs = 754_000L, bufferedMs = 800_000L)
        assertEquals(0L, switching.displayPositionMs)
        assertEquals(0L, switching.displayBufferedMs)
        // Quality switch keeps the scene via ownStart banked at
        // the scene position, still frozen until its own frame.
        val sceneSwitch = switching.copy(ownStartPositionMs = 754_000L)
        assertEquals(754_000L, sceneSwitch.displayPositionMs)
        assertEquals(754_000L, sceneSwitch.displayBufferedMs)
        // Live is not a frame either: no frame, no moving clock.
        val liveNoFrame = fresh.copy(isLive = true, positionMs = 61_000L, bufferedMs = 90_000L)
        assertEquals(0L, liveNoFrame.displayPositionMs)
        assertEquals(0L, liveNoFrame.displayBufferedMs)
    }

    @Test
    fun horizontalLandscapeSameMovablePlayerShapeOnly() {
        fun source(path: String): String = listOf(
            File(path), File("app/$path"), File("../$path"),
        ).firstOrNull { it.exists() }?.readText() ?: error("missing $path")
        val detail = source("src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
        val player = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
        val chrome = source("src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt")
        // One movable PlayerScreenContent: hero horizontal + landscape.
        assertTrue(detail.contains("movableContentOf<com.raddstream.app.player.PlayerUiState, Boolean>"))
        assertTrue(detail.contains("externalHorizontal = !expanded"))
        assertTrue(detail.contains("embeddedHorizontal = !expanded"))
        assertTrue(detail.contains("playerContent = detailPlayerContent"))
        assertTrue(detail.contains("DetailPlayerSlot(playerStateHolder, detailPlayerContent, expanded = true)"))
        // Shape only: expand never guard-seeks/reloads/pauses.
        assertFalse(player.contains("vm.guardExpandPosition()"))
        assertTrue(player.contains("setHorizontal(false)"))
        assertTrue(player.contains("testTag(\"same-player-box\")"))
        // Both seekbars paint own-start display truth, locked layout.
        // Third positionMs is double-tap honestSeekDeltaMs, also
        // own-clock (never shared), so 3 not 2.
        assertEquals(2, chrome.split("positionMs = state.displayPositionMs,").size - 1) // double-tap reads stateNow
        assertEquals(2, chrome.split("bufferedMs = state.displayBufferedMs,").size - 1)
    }

    @Test
    fun seekbarIdentityChangesWithTitleAndEpisode() {
        val a = PlayerUiState(currentSeason = 1, currentEpisode = 1, pendingResumeKey = "work:1")
        val b = PlayerUiState(currentSeason = 1, currentEpisode = 2, pendingResumeKey = "work:1")
        val c = PlayerUiState(currentSeason = 1, currentEpisode = 1, pendingResumeKey = "work:2")
        assertNotEquals(a.seekbarIdentityKey, b.seekbarIdentityKey)
        assertNotEquals(a.seekbarIdentityKey, c.seekbarIdentityKey)
        assertEquals(a.seekbarIdentityKey, a.copy(positionMs = 999_000L).seekbarIdentityKey)
    }
}
