package com.raddstream.app.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Seek timing wiring pin (27 Dec 2026): exactly one log site per
 * timing line, the arm inside seekTo after its guards, internal
 * seeks excluded, and no identity data on any timing line. The
 * patch is observation-only, so these pins are the contract that
 * keeps a later edit from quietly arming a second clock or logging
 * a title beside a latency.
 */
class SeekTimingSourcePinTest {

    private fun source(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, rel).readText()
    }

    private fun count(text: String, needle: String): Int =
        text.split(needle).size - 1

    @Test
    fun oneLogSitePerTimingLineAndNoIdentityData() {
        val vm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        // first-frame + request + landed + superseded + timeout +
        // start-at: six sites, each formatter called exactly once.
        assertEquals(6, count(vm, "\"RaddTiming\""))
        assertEquals(1, count(vm, "firstFrameLine("))
        assertEquals(1, count(vm, "seekRequestLine("))
        assertEquals(1, count(vm, "seekLandedLine("))
        assertEquals(1, count(vm, "seekSupersededLine("))
        assertEquals(1, count(vm, "seekTimeoutLine("))
        assertEquals(1, count(vm, "startAtRequestLine("))
        // No timing line may carry identity data.
        vm.lines()
            .filter { it.contains("RaddTiming") }
            .forEach { line ->
                val lower = line.lowercase()
                assertFalse(line, lower.contains("title"))
                assertFalse(line, lower.contains("url"))
                assertFalse(line, lower.contains("host"))
                assertFalse(line, lower.contains("copyid"))
                assertFalse(line, lower.contains("streamid"))
            }
        val pure = source(
            "App/app/src/main/kotlin/com/raddstream/app/player/SeekTiming.kt",
        )
        listOf("seek_request", "seek_landed", "seek_superseded", "seek_timeout")
            .forEach { assertEquals(it, 1, count(pure, "\"$it ")) }
    }

    @Test
    fun armInsideSeekToAfterGuardsAndInternalSeeksExcluded() {
        val vm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        val liveGuard = vm.indexOf("if (!internalPackSeek && (s.isLive || stagedLiveChannel)) return false")
        val arm = vm.indexOf("armSeekTiming(c, targetMs)")
        val divergence = vm.indexOf("if (!c.isCurrentMediaItemSeekable && !seekableLatch)")
        assertTrue(liveGuard >= 0)
        assertTrue(arm > liveGuard)
        assertTrue(divergence > arm)
        // Only a user seek arms: pack navigation and the A-B loop
        // seek without timing, skip/scrub/ripple stay user seeks.
        assertTrue(vm.contains("if (timingUser && !internalPackSeek)"))
        assertTrue(vm.contains("seekTo(loopTo, bankDurable = false, timingUser = false)"))
        assertTrue(vm.contains("seekTo(positionMs, immediate = true, internalPackSeek = true)"))
    }

    @Test
    fun landingSignalsAndFirstFrameExactnessWired() {
        val vm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(vm.contains("override fun onPositionDiscontinuity("))
        assertTrue(vm.contains("Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT"))
        assertTrue(vm.contains("checkSeekLanding(it, \"discontinuity\")"))
        assertTrue(vm.contains("checkSeekLanding(it, \"ready\")"))
        assertTrue(vm.contains("checkSeekLanding(c, \"ticker\")"))
        assertTrue(vm.contains("checkSeekTimeout()"))
        // Render-exact first frame: the callback stamps the instant,
        // the ticker prefers it over its own 200 ms visit.
        assertTrue(vm.contains("renderedFirstFrameAtMs = SystemClock.elapsedRealtime()"))
        assertTrue(vm.contains("firstFrameNowMs("))
        // Every path stamps itself; commit stamps without re-arming.
        assertTrue(vm.contains("SeekPath.UNSEEKABLE_INBUFFER"))
        assertTrue(vm.contains("SeekPath.SEEK_RELOAD"))
        assertTrue(vm.contains("SeekPath.PRINT_HOP"))
        assertTrue(vm.contains("SeekPath.DIRECT"))
        assertTrue(vm.contains("SeekPath.STAGED"))
    }
}
