package com.raddstream.app.player

import com.raddstream.app.network.models.EpisodeGuideEntry
import com.raddstream.app.network.models.EpisodeGuideNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * APK4480 Team A: Naruto 9875 S1E1 step-down 1080->720->480 sat
 * Loading 30s (quality-switch mint raced wave1 only, never wave2
 * filesunny/todayfiles, no toast on handle fallback); Stranger
 * 4136 Next said "No next episode" (detail groups S1E1 only,
 * guide next_available S1E2 unit34532 unread by app).
 */
class TeamAShippudenNextWaveTest {

    private fun guide() = listOf(
        EpisodeGuideEntry(
            season = 1, episode = 1, unitId = 34531,
            nextAvailable = EpisodeGuideNext(1, 2, 34532),
        ),
        EpisodeGuideEntry(
            season = 1, episode = 2, unitId = 34532,
            nextAvailable = EpisodeGuideNext(1, 3, 34533),
        ),
        // Naruto absolute numbering: S2 starts at E53.
        EpisodeGuideEntry(season = 2, episode = 53, unitId = 62023),
    )

    @Test
    fun `guide row names exact next unit`() {
        assertEquals(34532, EpisodeGuideNextPolicy.unitFor(guide(), 1, 2))
        assertNull(EpisodeGuideNextPolicy.unitFor(guide(), 1, 9))
    }

    @Test
    fun `season boundary next comes from guide not E1 guess`() {
        val next = EpisodeGuideNextPolicy.boundaryNext(guide(), wantedSeason = 2)
        assertEquals(2 to 53, next)
        assertNull(EpisodeGuideNextPolicy.boundaryNext(guide(), wantedSeason = 9))
    }

    @Test
    fun `quality switch mint races waves and toast speaks once`() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val src = File(
            dir,
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).readText()
        val commit = src.substringAfter("private fun commitQualitySwitch(")
            .substringBefore("private fun stageQualitySwitch(")
        assertTrue("wave race in quality switch", commit.contains("raceRecipeWaves("))
        assertTrue("wave fetch excludes tried", commit.contains("excludeRecipeIds = excludeIds"))
        assertTrue("toast on handle fallback", commit.contains("emitQualityToast(auto, rung.band"))
        val lookup = src.substringAfter("private suspend fun lookupEpisodeExact(")
            .substringBefore("private fun nextEpisodeIsInThisFile(")
        assertTrue("guide unit fallback", lookup.contains("EpisodeGuideNextPolicy.unitFor"))
        assertTrue("play by unit", lookup.contains("catalogRepository.playV2("))
    }
}
