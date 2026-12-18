package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3849: Bandaa far-seek stall + position backward slip. */
class B3849SeekTest {

    @Test fun pendingSeekTargetOwnsDisplayUntilLanding() {
        val target = 57 * 60_000L + 14_000L
        // Ticker still reading the old playhead right after the tap.
        assertEquals(target, ResumeGuard.displayPositionMs(10_000L, target, 1_000L, 1_200L, 0L, true))
        // Sync-frame adjustment landed near target: measured wins.
        assertEquals(target - 1_500L, ResumeGuard.displayPositionMs(target - 1_500L, target, 1_000L, 3_000L, 0L, true))
        // Stale pending seek never pins the display forever.
        assertEquals(10_000L, ResumeGuard.displayPositionMs(10_000L, target, 1_000L, 20_000L, 0L, true))
    }

    @Test fun directCopySeekReloadNotExcluded() {
        val vm = File("src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
            .takeIf { it.exists() }
            ?: File("App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
        val body = vm.readText()
        assertTrue(body.contains("val direct = !manifest && !proxy"))
        assertTrue(body.contains("directSeekReloadUsed"))
        assertTrue(!body.contains(
            "if (!manifest && active.playback.playUrl?.contains(\"/api/v1/stream\") != true) return false"))
    }
}
