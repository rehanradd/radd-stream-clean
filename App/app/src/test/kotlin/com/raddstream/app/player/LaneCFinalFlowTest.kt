package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane C final (24 Dec 2026): missing episode/season auto next
 * available with a small notice; Prev/Retry exact (never probe up
 * into the episode already playing); offline error keeps
 * Retry + Change quality; Downloads ready row plain words.
 */
class LaneCFinalFlowTest {

    @Test fun nextProbesSameSeasonThenNextSeasons() {
        val targets = PlayerAuditPolicy.nextProbeTargets(season = 1, episode = 9)
        assertEquals(
            listOf(1 to 9, 1 to 10, 1 to 11, 1 to 12, 1 to 13),
            targets.take(5),
        )
        // Season 2 E1 missing -> E2.. still probed, then season 3.
        assertEquals(
            listOf(2 to 1, 2 to 2, 2 to 3, 2 to 4, 2 to 5, 3 to 1),
            targets.drop(5).take(6),
        )
        assertEquals(3 to 5, targets.last())
    }

    @Test fun nextProbeTargetsBoundedAndValidOnly() {
        assertTrue(PlayerAuditPolicy.nextProbeTargets(0, 9).isEmpty())
        assertTrue(PlayerAuditPolicy.nextProbeTargets(1, 0).isEmpty())
        assertEquals(15, PlayerAuditPolicy.nextProbeTargets(2, 1).size)
    }

    @Test fun skipNoticeNamesMissingEpisodeAndSeason() {
        assertNull(PlayerAuditPolicy.episodeSkipNotice(1, 9, 1, 9))
        // Normal season end: S1 last -> S2 E1 is not a skip.
        assertNull(PlayerAuditPolicy.episodeSkipNotice(1, 9, 2, 1))
        assertEquals(
            "E6 unavailable — playing E7",
            PlayerAuditPolicy.episodeSkipNotice(1, 6, 1, 7),
        )
        assertEquals(
            "S2 E1, E2 unavailable — playing S2 E3",
            PlayerAuditPolicy.episodeSkipNotice(1, 9, 2, 3),
        )
        assertEquals(
            "Season 2 unavailable — playing S3 E1",
            PlayerAuditPolicy.episodeSkipNotice(2, 1, 3, 1),
        )
        assertEquals(
            "Season 2 unavailable — playing S3 E1",
            PlayerAuditPolicy.episodeSkipNotice(1, 9, 3, 1),
        )
    }

    private fun source(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, path).readText()
    }

    @Test fun prevAndRetryOpenExactEpisodeOnly() {
        val vm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        // Prev gap loop and season-boundary Prev: exact candidate only,
        // never the probe-up lookup that can reopen the current episode.
        assertTrue(vm.contains("openNextEpisode(season, candidate, fallbackPostId, startOverrideMs = 0L, exactOnly = true, resolveToken = resolveToken)"))
        assertTrue(vm.contains("openNextEpisode(curSeason - 1, last, postId, startOverrideMs = 0L, exactOnly = true, resolveToken = resolveToken)"))
        // Retry same episode: exact, never silently the next episode.
        assertTrue(vm.contains("exactOnly = true,\n                        waveExcludeIds = waveExcludeIds,"))
        // Notice fires once, after the successor is known (openNextEpisode),
        // not before the tap resolves in requestNextEpisode.
        val requestNext = vm.substringAfter("fun requestNextEpisode()")
            .substringBefore("private fun hasSuccessorAtEnd")
        assertTrue(!requestNext.contains("skippedEpisodeLabel"))
        val openNext = vm.substringAfter("private suspend fun openNextEpisode")
            .substringBefore("private suspend fun openPrepared")
        assertTrue(openNext.contains("episodeSkipNotice(season, episode, prepared.season, prepared.episode)"))
    }

    @Test fun offlineErrorKeepsRetryAndChangeQuality() {
        val screen = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        val offline = screen.substringAfter("state.isOffline && state.giveUp == null")
            .substringBefore("// PL-4:")
        assertTrue(offline.contains("onRetry"))
        assertTrue(offline.contains("onChangeQuality"))
    }

    @Test fun downloadsReadyRowPlainWords() {
        val downloads = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt",
        )
        assertTrue(downloads.contains("\"Ready offline\""))
        assertTrue(downloads.contains("downloadRowTagLine("))
        // Honest size on the card when the total is known.
        assertTrue(downloads.contains("bytesTotal"))
    }
}
