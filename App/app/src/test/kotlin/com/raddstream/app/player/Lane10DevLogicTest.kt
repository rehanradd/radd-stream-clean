package com.raddstream.app.player

import com.raddstream.app.player.recipe.RecipeWavePolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane10 developer logic: race/fallback knobs, quality, audio/subtitle, resume, cast. */
class Lane10DevLogicTest {

    @Test fun `exact height bands cost by height not 720`() {
        assertTrue(AdaptiveQualitySwitcher.nominalBitrateFor("360p") <
            AdaptiveQualitySwitcher.nominalBitrateFor("480p"))
        assertTrue(AdaptiveQualitySwitcher.nominalBitrateFor("540p") >
            AdaptiveQualitySwitcher.nominalBitrateFor("480p"))
        assertTrue(AdaptiveQualitySwitcher.nominalBitrateFor("540p") <
            AdaptiveQualitySwitcher.nominalBitrateFor("720p"))
        assertTrue(AdaptiveQualitySwitcher.nominalBitrateFor("1440p") >
            AdaptiveQualitySwitcher.nominalBitrateFor("1080p"))
        assertEquals(600_000L, AdaptiveQualitySwitcher.nominalBitrateFor("sd"))
        // Auto clamp: 360+540 ladder, 480 target -> 540, never pixelated 360
        assertEquals("540p", AutoDefaultQuality.clampToLadder("480p", listOf("360p", "540p")))
        assertEquals("1080p", AutoDefaultQuality.clampToLadder("480p", listOf("1440p", "1080p")))
    }

    @Test fun `cast hop keeps position in sub-second clip`() {
        assertEquals(500L, castResumePosition(500L, 800L))
        assertEquals(599_000L, castResumePosition(599_500L, 600_000L))
        assertEquals(0L, castResumePosition(600_000L, 600_000L))
    }

    @Test fun `resume display seek to start and satisfied guard`() {
        // pending seek target 0 displays 0, not old playhead
        assertEquals(0L, ResumeGuard.displayPositionMs(50_000L, 0L, 1_000L, 1_200L, 0L, true))
        // guard reached, re-buffering: measured owns display
        assertEquals(70_000L, ResumeGuard.displayPositionMs(70_000L, -1L, 0L, 5_000L, 60_000L, false))
        // guard pending, not ready: guard still wins
        assertEquals(60_000L, ResumeGuard.displayPositionMs(5_000L, -1L, 0L, 5_000L, 60_000L, false))
    }

    @Test fun `audio subtitle label negation and missing codes`() {
        val tracks = listOf(
            AudioCandidate("a", language = null, label = "Englishman commentary"),
            AudioCandidate("b", language = null, label = "No-Hindi (English)"),
            AudioCandidate("c", language = null, label = "Hindi"),
        )
        assertEquals("c", AudioTrackMatcher.match(tracks, "Hindi"))
        assertEquals("b", AudioTrackMatcher.match(tracks, "English"))
        assertEquals("ori", AudioTrackMatcher.canonicalLanguageCode("or"))
        assertEquals("sin", AudioTrackMatcher.canonicalLanguageCode("si"))
        assertEquals("pus", AudioTrackMatcher.canonicalLanguageCode("ps"))
        assertNull(AudioTrackMatcher.languageCodeFromLabel("Englishman"))
    }

    @Test fun `panel race hosts sizes wave batch clamped`() {
        assertEquals(3, RecipeWavePolicy.batchLimit(null))
        assertEquals(1, RecipeWavePolicy.batchLimit(0))
        assertEquals(5, RecipeWavePolicy.batchLimit(5))
        assertEquals(6, RecipeWavePolicy.batchLimit(99))
    }

    @Test fun `dead player knobs are wired in PlayerViewModel`() {
        val src = listOf(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
            "app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).map { File(it) }.firstOrNull { it.exists() }?.readText()
            ?: File(System.getProperty("user.dir")).walkTopDown()
                .first { it.name == "PlayerViewModel.kt" }.readText()
        assertTrue(src.contains("panelRaceHosts = panel.raceHosts"))
        assertTrue(src.contains("RecipeWavePolicy.batchLimit(panelRaceHosts)"))
        assertTrue(src.contains("panelSpeedMax = panel.speedMax"))
        assertTrue(src.contains("if (!panelPrewarmNext) return"))
        assertTrue(src.contains("panelAudioBoostMaxPct"))
    }
}
