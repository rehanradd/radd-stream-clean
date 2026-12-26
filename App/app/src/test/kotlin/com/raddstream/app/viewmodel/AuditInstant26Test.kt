package com.raddstream.app.viewmodel

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit 2026-12-13 (instant Play/Download items 2-6): source pins for
 * the join/cancel/prefetch/warm shapes, in the house source-scan style.
 */
class AuditInstant26Test {

    private fun source(path: String): String {
        val candidates = listOf(
            File("app/src/main/kotlin/$path"),
            File("src/main/kotlin/$path"),
            File("../app/src/main/kotlin/$path"),
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("source not found: $path")
    }

    @Test
    fun `play tap joins the in-flight pre-resolve`() {
        val detail = source("com/raddstream/app/viewmodel/DetailViewModel.kt")
        assertTrue(detail.contains("playV2InFlight"))
        assertTrue(detail.contains("val v2 = fetchPlayV2Bundle(print, initialPlayBand(print))"))
    }

    @Test
    fun `bundle dedupe counts wire once and mobile auto joins warm`() {
        val detail = source("com/raddstream/app/viewmodel/DetailViewModel.kt")
        assertTrue(detail.contains("detailBundleKey("))
        assertTrue(detail.contains("playV2Cache"))
        assertTrue(detail.contains("bundleCacheHit="))
        assertTrue(detail.contains("topLinkJoin"))
        // Mobile Auto must join the warm race, not re-mint it.
        assertTrue(!detail.contains("(!autoPlay || onWifi || inlineTransfer)"))
        val repo = source("com/raddstream/app/repository/CatalogRepository.kt")
        assertTrue(repo.contains("bundleWireCall="))
        val runner = source("com/raddstream/app/player/recipe/RecipeRunner.kt")
        assertTrue(runner.contains("fun logSnapshot"))
        assertTrue(runner.contains("band=\${band ?: \"auto\"} try=\$attempt"))
    }

    @Test
    fun `play cancels detail background work`() {
        val detail = source("com/raddstream/app/viewmodel/DetailViewModel.kt")
        assertTrue(detail.contains("cancelDetailBackgroundWork()"))
        assertTrue(detail.contains("preresolveRungsJob?.cancel()"))
    }

    @Test
    fun `poster press prefetches detail and repository coalesces`() {
        val nav = source("com/raddstream/app/ui/navigation/NavGraph.kt")
        assertTrue(nav.contains("posterPrefetch?.prefetch(post)"))
        // Instant gaps: finger-down, provided once for every poster
        // surface, observed on the tile's own interaction source.
        assertTrue(nav.contains("LocalPosterPressPrefetch provides"))
        val poster = source("com/raddstream/app/ui/components/PosterCard.kt")
        assertTrue(poster.contains("changedToDown()"))
        assertTrue(poster.contains("PointerEventPass.Initial"))
        // The press asks exactly what Detail asks — region audio and
        // the warm variant — or coalescing cannot join them.
        val prefetch = source("com/raddstream/app/viewmodel/PosterPrefetchViewModel.kt")
        assertTrue(prefetch.contains("detailWarmAudio(userRegion)"))
        assertTrue(prefetch.contains("warm = true"))
        val repo = source("com/raddstream/app/repository/CatalogRepository.kt")
        assertTrue(repo.contains("detailInFlight"))
        assertTrue(repo.contains("joinDetail(roomKey)"))
        assertTrue(repo.contains("joinDetail(\"\$roomKey|warm="))
        assertTrue(repo.contains("CoroutineStart.LAZY"))
    }

    @Test
    fun `quality sheet warms rung handles`() {
        val player = source("com/raddstream/app/viewmodel/PlayerViewModel.kt")
        assertTrue(player.contains("warmedQualityHandles"))
        assertTrue(player.contains("catalogRepository.resolveStream(handle)"))
    }

    @Test
    fun `playLadder cancels background and joins handle warm`() {
        val detail = source("com/raddstream/app/viewmodel/DetailViewModel.kt")
        assertTrue(detail.contains("joinWarmRungHandle(effective.streamId)"))
        assertTrue(detail.contains("warmHandleInFlight"))
    }
}
