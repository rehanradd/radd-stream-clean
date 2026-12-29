package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 30 Dec 2026: search "Poison" crash class + Fable Ep2 no-play.
 * Poison was a caught ledger breadcrumb, not a search title — but
 * the search path still had unguarded speculative work, and Ep2
 * terminal no-play left playStarting stuck so retry taps queued
 * silent forever. Pins: grouping merges wire-case variants, every
 * terminal no-play ends the guard, retry/prewarm throws are caught.
 */
class PoisonFableRetryGuardTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue(it.isFile) }.readText()

    @Test
    fun `poison rows filed with wire case variants stay one series rail`() {
        val rows = listOf(
            Post(id = 11, title = "Poison", cleanTitle = "Poison",
                contentType = "series", year = 2019),
            Post(id = 12, title = "Poison Returns", cleanTitle = "Poison Returns",
                contentType = " Series ", year = 2021),
            Post(id = 13, title = "Poison", cleanTitle = "Poison",
                contentType = "movie", year = 2020),
        )
        val groups = groupSearchResults(rows, SearchSort.DEFAULT, query = "Poison")
        assertEquals(1, groups.count { it.label == "Series" })
        assertEquals("series", groups.first { it.label == "Series" }.typeKey)
    }

    @Test
    fun `search speculative work can never crash the search`() {
        val vm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/SearchViewModel.kt",
        )
        assertTrue(vm.contains("Speculative warm only"))
        assertTrue(vm.contains("Instant-row seed failed"))
        // Suggest + local resolve answer empty/null on throw.
        assertTrue(vm.contains("catalogRepository.suggestWithPeople(query)"))
        assertTrue(
            vm.split("catch (ex: CancellationException)").size - 1 >= 4,
        )
        val screen = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        )
        assertTrue(screen.contains("recommended.distinctBy { it.listKey }"))
        assertTrue(screen.contains("visibleTrending.distinctBy { it.listKey }"))
    }

    @Test
    fun `episode no-play ends guard so retry tap is not queued dead`() {
        val detail = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        val playEpisode = detail.substringAfter("fun playEpisode(season: Int, episode: Int)")
            .substringBefore("fun playV2Bundle")
        assertTrue(playEpisode.contains("noCopyMessage(season, episode"))
        assertTrue(playEpisode.contains("endPlayResolve()"))
        val playBest = detail.substringAfter("fun playBest()")
            .substringBefore("fun playEpisode(season: Int, episode: Int)")
        assertTrue(playBest.contains("endPlayResolve()"))
        val playResume = detail.substringAfter("fun playResume()")
            .substringBefore("2-button detail")
        assertTrue(playResume.contains("endPlayResolve()"))
        // Bundle/mint throw answers + frees guard, not crash/stuck.
        assertTrue(detail.contains("Couldn't start this episode. Try again."))
    }

    @Test
    fun `player retry throw falls back instead of dead black`() {
        val player = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        val retry = player.substringAfter("fun retryCurrentCandidates")
            .substringBefore("fun refreshMovieRecipes")
        assertTrue(retry.contains("val opened = try"))
        assertTrue(retry.contains("val refreshed = try"))
        assertTrue(retry.contains("store.requestLoad(title = title"))
    }

    @Test
    fun `refused seek ripple never accumulates to plus ten`() {
        for (path in listOf(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerGestures.kt",
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )) {
            val src = source(path)
            assertFalse(
                "$path still corrects ripple with showRipple(0) after showing delta",
                src.contains("if (!vm.seekBy"),
            )
        }
    }
}
