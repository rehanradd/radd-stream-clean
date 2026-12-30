package com.raddstream.app

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.PreloadDownloadCover
import com.raddstream.app.data.downloads.preloadDownloadCover
import com.raddstream.app.viewmodel.quantizedStartElapsedMs
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Flaws 4-6 (30 Dec 2026 loop): deleted download reconciles on
 * Detail, next-episode preload skips an already-downloaded /
 * downloading handle, start clock publishes at 1 s quantum.
 * Pure verdicts plus wiring pins — the file-existence proof
 * itself stays in the repository (Lane 5).
 */
class Flaws456Fix20261230Test {

    private fun source(path: String): String =
        listOf(File(path), File("app/$path"), File("../$path"))
            .firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path")

    private fun row(
        state: DeviceDownloadState,
        handle: String = "next-handle",
        localUri: String? = "file:///downloads/next.mp4",
        pauseKind: String? = null,
    ): DeviceDownload = DeviceDownload(
        id = "row-$state-$handle",
        title = "Show S1 E2",
        printLabel = "720p",
        state = state,
        bytesDownloaded = 0L,
        bytesTotal = 0L,
        localUri = localUri,
        handle = handle,
        mimeType = "video/mp4",
        fileName = "next.mp4",
        pauseKind = pauseKind,
    )

    @Test
    fun preloadCoverReadyAndInFlightOnly() {
        // READY with a file to play covers the seed for good.
        assertEquals(
            PreloadDownloadCover.READY,
            preloadDownloadCover(
                listOf(row(DeviceDownloadState.READY)), "next-handle",
            ),
        )
        // READY with no local file proves nothing to play.
        assertEquals(
            PreloadDownloadCover.NONE,
            preloadDownloadCover(
                listOf(row(DeviceDownloadState.READY, localUri = null)),
                "next-handle",
            ),
        )
        assertEquals(
            PreloadDownloadCover.NONE,
            preloadDownloadCover(
                listOf(row(DeviceDownloadState.READY, localUri = "  ")),
                "next-handle",
            ),
        )
        // Moving (or still-preparing) downloads cover until they
        // land or fail — defer, never latch.
        for (state in listOf(
            DeviceDownloadState.QUEUED,
            DeviceDownloadState.DOWNLOADING,
        )) {
            assertEquals(
                PreloadDownloadCover.IN_FLIGHT,
                preloadDownloadCover(listOf(row(state)), "next-handle"),
            )
        }
        assertEquals(
            PreloadDownloadCover.IN_FLIGHT,
            preloadDownloadCover(
                listOf(
                    row(
                        DeviceDownloadState.PAUSED,
                        pauseKind = DeviceDownloadPauseKind.PREPARING,
                    ),
                ),
                "next-handle",
            ),
        )
        // Paused by the viewer, failed, partial: no cover — the
        // seed is the only head this episode will get.
        assertEquals(
            PreloadDownloadCover.NONE,
            preloadDownloadCover(
                listOf(
                    row(
                        DeviceDownloadState.PAUSED,
                        pauseKind = DeviceDownloadPauseKind.USER,
                    ),
                ),
                "next-handle",
            ),
        )
        for (state in listOf(
            DeviceDownloadState.FAILED,
            DeviceDownloadState.PARTIAL,
        )) {
            assertEquals(
                PreloadDownloadCover.NONE,
                preloadDownloadCover(listOf(row(state)), "next-handle"),
            )
        }
        // Another handle's download never covers this seed.
        assertEquals(
            PreloadDownloadCover.NONE,
            preloadDownloadCover(
                listOf(row(DeviceDownloadState.READY, handle = "other")),
                "next-handle",
            ),
        )
        assertEquals(
            PreloadDownloadCover.NONE,
            preloadDownloadCover(emptyList(), "next-handle"),
        )
        assertEquals(
            PreloadDownloadCover.NONE,
            preloadDownloadCover(listOf(row(DeviceDownloadState.READY)), "  "),
        )
        // READY wins over an in-flight row for the same handle,
        // whichever order the ledger lists them in.
        assertEquals(
            PreloadDownloadCover.READY,
            preloadDownloadCover(
                listOf(
                    row(DeviceDownloadState.DOWNLOADING),
                    row(DeviceDownloadState.READY),
                ),
                "next-handle",
            ),
        )
        // Handle whitespace is not identity.
        assertEquals(
            PreloadDownloadCover.READY,
            preloadDownloadCover(
                listOf(row(DeviceDownloadState.READY, handle = " next-handle ")),
                "next-handle",
            ),
        )
    }

    @Test
    fun startClockPublishesWholeSecondsOnly() {
        assertEquals(0L, quantizedStartElapsedMs(-5L))
        assertEquals(0L, quantizedStartElapsedMs(0L))
        assertEquals(0L, quantizedStartElapsedMs(999L))
        assertEquals(1_000L, quantizedStartElapsedMs(1_000L))
        assertEquals(1_000L, quantizedStartElapsedMs(1_999L))
        // Whole-second thresholds flip on the first tick at/after
        // them, exactly as the request clock already did.
        assertEquals(2_000L, quantizedStartElapsedMs(2_000L))
        assertEquals(2_000L, quantizedStartElapsedMs(2_199L))
        assertEquals(90_000L, quantizedStartElapsedMs(90_400L))
    }

    @Test
    fun wiringPinsDetailReconcilePreloadSkipAndQuantizedClock() {
        val detail = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        val repo = source(
            "src/main/kotlin/com/raddstream/app/data/downloads/" +
                "DeviceDownloadsRepository.kt",
        )
        val playerVm = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        val service = source(
            "src/main/kotlin/com/raddstream/app/player/PlaybackService.kt",
        )
        // Flaw 4: Detail reconciles on open; every local-play
        // door (primary, download button, rung, print) is guarded
        // by the tap-time missing-file check.
        assertTrue(detail.contains("deviceDownloads.reconcileReadyFiles()"))
        assertTrue(
            detail.split("downloadedFileMissing").size - 1 >= 5,
        )
        assertTrue(repo.contains("fun reconcileReadyLocalUri("))
        assertTrue(repo.contains("readyReconcileRunning"))
        // Flaw 5: staging, VM prefetch (start + byte time) and
        // the service seeder all consult the download cover.
        assertTrue(
            playerVm.split("preloadDownloadCover(").size - 1 >= 3,
        )
        assertTrue(service.contains("nextPreloadDownloadCover(handle)"))
        // Flaw 6: published start clock is quantized; the raw
        // elapsed no longer reaches the UI state.
        assertTrue(playerVm.contains("quantizedStartElapsedMs(elapsed)"))
        assertFalse(playerVm.contains("startElapsedMs = elapsed,"))
    }
}
