package com.raddstream.app.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Staged quality switch + double-buffer seek (13 Dec 2026): the pure
 * gates, plus source pins for the loader's safety shape in the
 * ViewModel (house source-scan style — instantiating the ViewModel
 * needs a Media3 service, so the wiring is pinned as text).
 */
class StagedSwitchPolicyTest {

    @Test
    fun `quality stages only with a picture up and a healthy cushion`() {
        fun stage(
            ready: Boolean = true,
            casting: Boolean = false,
            live: Boolean = false,
            network: Boolean = true,
            cushion: Long = 30_000,
            active: Boolean = false,
        ) = StagedSwitchPolicy.shouldStageQuality(ready, casting, live, network, cushion, active)

        assertTrue(stage())
        assertFalse("no picture yet — immediate switch", stage(ready = false))
        assertFalse("casting — the receiver owns playback", stage(casting = true))
        assertFalse("live never stages", stage(live = true))
        assertFalse("offline never stages", stage(network = false))
        assertFalse("thin cushion — do not starve the old picture", stage(cushion = 4_999))
        assertTrue("cushion at the floor stages", stage(cushion = 5_000))
        assertFalse("already on the rung", stage(active = true))
    }

    @Test
    fun `seek stages only for a far jump ahead past the buffer while playing`() {
        fun stage(
            playing: Boolean = true,
            casting: Boolean = false,
            live: Boolean = false,
            network: Boolean = true,
            position: Long = 60_000,
            buffered: Long = 90_000,
            target: Long = 180_000,
            duration: Long = 3_600_000,
        ) = StagedSwitchPolicy.shouldStageSeek(
            playing, casting, live, network, position, buffered, target, duration,
        )

        assertTrue(stage())
        assertFalse("paused seek shows its frame now", stage(playing = false))
        assertFalse("casting seek is the receiver's", stage(casting = true))
        assertFalse("live never stages", stage(live = true))
        assertFalse("offline never stages", stage(network = false))
        assertFalse("small jump is immediate", stage(target = 74_999))
        assertFalse("inside the buffer is immediate", stage(target = 94_999))
        assertFalse("backward seek is immediate", stage(target = 10_000))
        assertFalse("thin cushion — seek is the rescue", stage(buffered = 64_999))
        assertFalse("unknown duration never stages", stage(duration = 0))
        assertFalse("seek to the end is immediate", stage(target = 3_600_000))
    }

    @Test
    fun `every staging outcome commits so a tap is never swallowed`() {
        for (outcome in StagedSwitchPolicy.Outcome.entries) {
            assertTrue("$outcome must commit", StagedSwitchPolicy.shouldCommit(outcome))
        }
    }

    @Test
    fun `ready means buffered past where the commit will land`() {
        assertFalse(StagedSwitchPolicy.isPreloadReady(102_999, 100_000, loaderEnded = false))
        assertTrue(StagedSwitchPolicy.isPreloadReady(103_000, 100_000, loaderEnded = false))
        assertTrue("ended loader proved everything", StagedSwitchPolicy.isPreloadReady(0, 100_000, loaderEnded = true))
    }

    @Test
    fun `quality loader leads in and budgets shrink off wifi`() {
        assertEquals(59_000L, StagedSwitchPolicy.qualityPreloadStartMs(60_000))
        assertEquals(0L, StagedSwitchPolicy.qualityPreloadStartMs(500))
        assertEquals(8_000L, StagedSwitchPolicy.timeoutMs(isQuality = true, onWifi = true))
        assertEquals(6_000L, StagedSwitchPolicy.timeoutMs(isQuality = true, onWifi = false))
        assertEquals(5_000L, StagedSwitchPolicy.timeoutMs(isQuality = false, onWifi = true))
        assertEquals(3_750L, StagedSwitchPolicy.timeoutMs(isQuality = false, onWifi = false))
    }

    @Test
    fun `loader is audio-only muted and focus-free in the viewmodel`() {
        val vm = source("com/raddstream/app/viewmodel/PlayerViewModel.kt")
        assertTrue(vm.contains("setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)"))
        assertTrue(vm.contains("setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)"))
        assertTrue(vm.contains("handleAudioFocus= */ false"))
        assertTrue(vm.contains("player.volume = 0f"))
        assertTrue(vm.contains("player.playWhenReady = false"))
        // Same cache stack as the service player, or the proven bytes
        // would not be the bytes the commit reads.
        assertTrue(vm.contains("PlaybackCache.cachingFactory(appContext, headerAwareHttpFactory)"))
        assertTrue(vm.contains("MediaDownloadCache.playbackFactory("))
    }

    @Test
    fun `staging cancels on new bundle and exit and commits at live position`() {
        val vm = source("com/raddstream/app/viewmodel/PlayerViewModel.kt")
        val begin = vm.substringAfter("private fun beginBundle(")
        assertTrue(begin.contains("cancelStagedSwitch()"))
        val cleared = vm.substringAfter("override fun onCleared()")
        assertTrue(cleared.contains("cancelStagedSwitch()"))
        // Commit reads the position at commit time, not tap time.
        val commit = vm.substringAfter("private fun commitQualitySwitch(")
            .substringBefore("private fun stageQualitySwitch(")
        assertTrue(commit.contains("val positionMs = switchPositionMs()"))
        assertTrue(commit.contains("isQualitySwitch = true"))
        // Auto is configured at commit, not at tap, so the service
        // ticker cannot fight the staging.
        assertTrue(commit.contains("stageQualityPick(plan, rung, auto)"))
        val stagePick = vm.substringAfter("private fun stageQualityPick(")
            .substringBefore("private fun bankSwitchPosition(")
        assertTrue(stagePick.contains("store.autoQuality.configure(plan.rungs, rung.band, auto)"))
        assertTrue(stagePick.contains("store.stageAutoLadder("))
    }

    private fun source(path: String): String {
        val candidates = listOf(
            File("app/src/main/kotlin/$path"),
            File("src/main/kotlin/$path"),
            File("../app/src/main/kotlin/$path"),
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("source not found: $path")
    }
}
