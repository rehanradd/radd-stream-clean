package com.raddstream.app.viewmodel

import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.subtitle.SubtitleCue
import com.raddstream.app.player.subtitle.SubtitleFile
import com.raddstream.app.player.trackModesResetForNewEpisode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 30 Dec 2026 loop flaws 5+6: audio-only/stereo-only carried into
 * the next episode (voice without video), and overlay cues read
 * from the 500 ms-floored chrome clock (~700 ms late).
 */
class EpisodeSwitchTrackModeAndSubtitleClockTest {

    @Test
    fun `audio only and stereo only reset for the next episode`() {
        val e1 = PlayerUiState(audioOnly = true, stereoOnly = true)
        val e2 = trackModesResetForNewEpisode(e1)
        assertFalse("next episode must start with video", e2.audioOnly)
        assertFalse(e2.stereoOnly)
    }

    @Test
    fun `either mode alone resets and a clean state is untouched`() {
        assertFalse(trackModesResetForNewEpisode(PlayerUiState(audioOnly = true)).audioOnly)
        assertFalse(trackModesResetForNewEpisode(PlayerUiState(stereoOnly = true)).stereoOnly)
        val clean = PlayerUiState()
        assertSame(clean, trackModesResetForNewEpisode(clean))
    }

    @Test
    fun `reset is wired before install and on bundle change, never on quality switch`() {
        val vm = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).readText()
        // beginBundle scope-change block: reset + intent re-publish
        // happen before the bundle is installed for the service.
        val resetAt = vm.indexOf("trackModesResetForNewEpisode(it).copy(")
        val installAt = vm.indexOf("store.installBundle(bundle)")
        assertTrue(resetAt >= 0 && installAt > resetAt)
        assertTrue(vm.contains("publishTrackIntent()\n            lastAbLoopAtMs = null"))
        // Bundle-collector safeguard re-enables the controller too.
        assertTrue(vm.contains(".setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)"))
        // The scope block is gated on a scope change and not a
        // quality switch, so a same-episode reload keeps the pick.
        assertTrue(vm.contains("if (abRepeatScopeKey != scopeKey && !isQualitySwitch)"))
    }

    @Test
    fun `chrome clock floors to 500ms and subtitle clock never floors`() {
        assertEquals(10_000L, chromeClockMs(10_499L))
        assertEquals(10_500L, chromeClockMs(10_500L))
        assertEquals(0L, chromeClockMs(-5L))
        assertEquals(10_499L, subtitleClockMs(10_499L))
        assertEquals(0L, subtitleClockMs(-5L))
    }

    @Test
    fun `cue shows on the subtitle clock where the floored clock missed it`() {
        // Cue starts 10.1s; at 10.3s real position the floored
        // chrome clock still reads 10.0s and the cue is absent —
        // the ~700 ms lateness. The subtitle clock reads 10.3s.
        val file = SubtitleFile(listOf(SubtitleCue(10_100L, 12_000L, "line")))
        assertTrue(file.activeCues(chromeClockMs(10_300L)).isEmpty())
        assertEquals(1, file.activeCues(subtitleClockMs(10_300L)).size)
    }

    @Test
    fun `overlay clock falls back to chrome position before first tick`() {
        assertEquals(754_000L, overlayClockMs(0L, 754_000L))
        assertEquals(10_300L, overlayClockMs(10_300L, 10_000L))
        assertEquals(0L, overlayClockMs(0L, -5L))
    }

    @Test
    fun `overlay paints from the subtitle flow, not the floored position`() {
        val overlay = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/PlayerSubtitles.kt",
        ).readText()
        assertTrue(overlay.contains("vm.subtitleClockMs.collectAsState()"))
        assertFalse(overlay.contains("vm.overlayCues(state.positionMs)"))
        val vm = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).readText()
        assertTrue(vm.contains("positionMs = chromeClockMs(displayClockMs)"))
        assertTrue(vm.contains("_subtitleClockMs.value = subtitleClockMs(displayClockMs)"))
    }
}
