package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detail Play loader pins (26 Dec 2026): instant jade spinner +
 * Loading, double tap off, first-frame stop, Retry on fail,
 * episode Next same, future Coming soon never plays.
 */
class DetailPlayLoaderTest {
    private fun source(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path"),
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path")
    }

    @Test
    fun `play and next show jade loading and block double tap`() {
        val detail = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(detail.contains("testTag(\"detail-play-loading\")"))
        assertTrue(detail.contains("\"detail-next-loading\""))
        assertTrue(detail.contains("text = \"Loading\""))
        assertTrue(detail.contains("color = MaterialTheme.colorScheme.primary"))
        assertTrue(detail.contains("enabled = heroPlayEnabled && !heroLoading"))
        assertTrue(detail.contains("nextTapLoading = true"))
        assertTrue(detail.contains("enabled = !centreLoading && !inlineError"))
    }

    @Test
    fun `loader stops on first frame and retry shows on fail`() {
        val detail = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(detail.contains("override fun onRenderedFirstFrame()"))
        assertTrue(detail.contains("firstFrameRendered = true"))
        assertTrue(detail.contains("onFirstFrame()"))
        assertTrue(detail.contains("testTag(\"detail-inline-retry\")"))
        assertTrue(detail.contains("inlineError = true"))
        assertTrue(detail.contains("retryTick++"))
    }

    @Test
    fun `inline fullscreen forwards live progress and stalled inline playback hands off`() {
        val detail = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        val viewModel = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(detail.contains("onFullscreenInline = { positionMs, durationMs ->"))
        assertTrue(detail.contains("viewModel.playPrimaryFromInline(positionMs, durationMs)"))
        assertTrue(detail.contains("StartDeadline.START_WATCHDOG_MS"))
        assertTrue(detail.contains("MidPlayStallWatchdog()"))
        assertTrue(detail.contains("rememberUpdatedState(onFullscreen)"))
        assertTrue(detail.contains("firstFrameRendered = firstFrameRendered"))
        assertTrue(viewModel.contains("fun playPrimaryFromInline(positionMs: Long, durationMs: Long)"))
        assertTrue(viewModel.contains("inlineResumeProgressValid(positionMs, durationMs)"))
    }

    @Test
    fun `guide unit ids use legacy namespace on background recipe and download requests`() {
        val viewModel = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(viewModel.contains("releaseIdUsesLegacyNamespace(workId, preparePrint.guideUnitId)"))
        assertTrue(viewModel.contains("releaseIdUsesLegacyNamespace(workId, probePrint.guideUnitId)"))
        assertTrue(viewModel.contains("releaseIdUsesLegacyNamespace(workId, print.guideUnitId)"))
        assertTrue(viewModel.contains("releaseIdUsesLegacyNamespace(workId, print?.guideUnitId)"))
        assertFalse(viewModel.contains("legacyReleaseId = workId < 0"))
    }

    @Test
    fun `download prepare retries have independent request budgets`() {
        val viewModel = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(viewModel.contains("withTimeoutOrNull(52_000L)"))
        assertTrue(viewModel.contains("withTimeoutOrNull(16_000L)"))
        assertTrue(viewModel.contains("prepare(print.releaseId, print.guideUnitId)"))
    }

    @Test
    fun `future title never plays from any door`() {
        val detail = source(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        val viewModel = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(detail.contains("val futureLocked = post.isFutureDated"))
        assertTrue(detail.contains("val heroPlayEnabled = playEnabled && !futureLocked"))
        assertTrue(viewModel.contains("private fun futurePlayBlocked()"))
        assertTrue(viewModel.contains("playStarting || futurePlayBlocked()"))
        assertTrue(viewModel.contains("actionMessage = \"Coming soon\""))
    }
}
