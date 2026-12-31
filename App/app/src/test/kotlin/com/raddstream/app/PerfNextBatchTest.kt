package com.raddstream.app

import com.raddstream.app.player.seedPreviewGateOpen
import com.raddstream.app.viewmodel.detailPredictiveWarmAllowed
import com.raddstream.app.viewmodel.detailPrewarmStartAllowed
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Perf next batch (29 Dec 2026), logic only, no UI change:
 * the splash graph composes under the opaque overlay once Kids
 * Mode is known, the preview seed waits for a first frame plus
 * buffer ahead, and a Play tap halts Detail prewarm except the
 * exact print or handle Play joins.
 */
class PerfNextBatchTest {

    private fun source(path: String): String = File(path).readText()

    @Test
    fun seedGateNeedsFirstFramePlayingReadyAndBufferAhead() {
        // Healthy: first frame, playing, 15 s buffered ahead.
        assertTrue(seedPreviewGateOpen(true, true, true, 10_000, 25_000, 3_600_000))
        // Before the first frame the seed never competes.
        assertFalse(seedPreviewGateOpen(false, true, true, 0, 60_000, 3_600_000))
        // Paused or rebuffering: no seed beside a stall.
        assertFalse(seedPreviewGateOpen(true, false, true, 10_000, 40_000, 3_600_000))
        assertFalse(seedPreviewGateOpen(true, true, false, 10_000, 40_000, 3_600_000))
        // Playing but thin buffer: every byte belongs to playback.
        assertFalse(seedPreviewGateOpen(true, true, true, 10_000, 14_999, 3_600_000))
        // Buffered behind the playhead after a seek: closed.
        assertFalse(seedPreviewGateOpen(true, true, true, 50_000, 40_000, 3_600_000))
    }

    @Test
    fun seedGateOpensForShortTitleBufferedToItsEnd() {
        // A 12 s clip can never hold 15 s ahead; buffered to the
        // end is the whole remainder, so the gate opens.
        assertTrue(seedPreviewGateOpen(true, true, true, 0, 12_000, 12_000))
        // Near the end but not buffered to it: still closed.
        assertFalse(seedPreviewGateOpen(true, true, true, 0, 5_000, 12_000))
        // Unknown duration keeps the plain 15 s rule.
        assertTrue(seedPreviewGateOpen(true, true, true, 0, 15_000, 0))
        assertFalse(seedPreviewGateOpen(true, true, true, 0, 14_000, 0))
    }

    @Test
    fun prewarmHaltKeepsOnlyTheExactJoinedPrintAndNeverSeeds() {
        // Not halted: everything may start.
        assertTrue(detailPrewarmStartAllowed(false, null, 7, seed = false))
        assertTrue(detailPrewarmStartAllowed(false, null, 7, seed = true))
        // Halted: the exact print Play joins may still mint.
        assertTrue(detailPrewarmStartAllowed(true, 7, 7, seed = false))
        // Any other print is a different identity: no mint.
        assertFalse(detailPrewarmStartAllowed(true, 7, 8, seed = false))
        assertFalse(detailPrewarmStartAllowed(true, null, 7, seed = false))
        assertFalse(detailPrewarmStartAllowed(true, -1, 7, seed = false))
        // A seed never starts after the tap, joined print or not.
        assertFalse(detailPrewarmStartAllowed(true, 7, 7, seed = true))
    }

    @Test
    fun predictiveWarmWaitsWhilePlayIsStartingOrPlaying() {
        assertTrue(detailPredictiveWarmAllowed(playStarting = false, playbackActive = false))
        assertFalse(detailPredictiveWarmAllowed(playStarting = true, playbackActive = false))
        assertFalse(detailPredictiveWarmAllowed(playStarting = false, playbackActive = true))
        // Video first: this title's own race unsettled = no
        // similar mints beside it, even while browsing.
        assertFalse(detailPredictiveWarmAllowed(
            playStarting = false, playbackActive = false,
            currentVideoSettled = false,
        ))
    }

    @Test
    fun splashGraphComposesUnderOverlayOnlyAfterKidsKnown() {
        val main = source(
            "src/main/kotlin/com/raddstream/app/MainActivity.kt",
        )
        // Kids unknown still gates composition entirely.
        assertTrue(main.contains("destination == null || kidsModeActive == null ->"))
        // The splash minimum no longer gates the graph; it only
        // holds the overlay, touches and semantics included.
        assertFalse(main.contains("kidsModeActive == null || !splashMinimumDone"))
        assertTrue(main.contains("if (!splashMinimumDone) {"))
        assertTrue(main.contains("Modifier.clearAndSetSemantics { }"))
        assertTrue(main.contains("awaitPointerEvent().changes"))
        // Same splash, same minimum.
        assertTrue(main.contains("kotlinx.coroutines.delay(350)"))
    }

    @Test
    fun serviceParksSeedAndDetailCancelsExactPrewarm() {
        val service = source(
            "src/main/kotlin/com/raddstream/app/player/PlaybackService.kt",
        )
        assertTrue(service.contains("pendingSeedRendition = rendition"))
        assertTrue(service.contains("evaluatePendingSeed()"))
        // Every new load drops the parked seed of the old copy.
        assertTrue(service.contains("pendingSeedRendition = null"))

        val detail = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        // In-flight engine seed and other rung warms cancel at
        // the tap; the exact joined handle survives.
        assertTrue(detail.contains("CacheEngineHolder.engine?.cancelPreview(key)"))
        assertTrue(detail.contains("entry.key != keepWarmHandle"))
        assertTrue(detail.contains("keepWarmHandle = effective.streamId"))
        assertTrue(detail.contains("prewarmHaltedForPlay = true"))
    }
}
