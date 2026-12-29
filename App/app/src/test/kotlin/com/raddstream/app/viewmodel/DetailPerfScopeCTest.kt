package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DeviceDownloadState
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Perf scope C (29 Dec 2026), Detail only: cast-photo lookups capped
 * at [CAST_PHOTO_CONCURRENCY], download progress isolated on its own
 * flow so a percent tick recomposes only the small readers, and the
 * dead allPrints flatMap gone from DetailContent. No layout change.
 */
class DetailPerfScopeCTest {

    private val viewModel: String
        get() = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        ).readText()

    private val screen: String
        get() = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()

    @Test
    fun castPhotoCapIsFourAndBoundsConcurrency() = runBlocking {
        assertEquals(4, CAST_PHOTO_CONCURRENCY)
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val results = (1..12).toList().mapWithConcurrencyCap(CAST_PHOTO_CONCURRENCY) { item ->
            val now = inFlight.incrementAndGet()
            maxInFlight.updateAndGet { maxOf(it, now) }
            delay(40)
            inFlight.decrementAndGet()
            item * 2
        }
        // Order preserved, cap honoured, and still parallel (not serial).
        assertEquals((1..12).map { it * 2 }, results)
        assertTrue("max in flight ${maxInFlight.get()}", maxInFlight.get() in 2..4)
        assertEquals(0, inFlight.get())
    }

    @Test
    fun concurrencyCapOfOneIsSerial() = runBlocking {
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        listOf("a", "b", "c").mapWithConcurrencyCap(1) {
            val now = inFlight.incrementAndGet()
            maxInFlight.updateAndGet { maxOf(it, now) }
            delay(10)
            inFlight.decrementAndGet()
            it
        }
        assertEquals(1, maxInFlight.get())
    }

    @Test
    fun loadCastPhotosUsesTheCap() {
        val vm = viewModel
        assertTrue(vm.contains("missing.mapWithConcurrencyCap(CAST_PHOTO_CONCURRENCY)"))
        assertTrue(vm.contains("Semaphore(concurrency)"))
        assertTrue(vm.contains("semaphore.withPermit { transform(item) }"))
    }

    @Test
    fun downloadProgressLivesOutsideUiState() {
        val vm = viewModel
        // The ticking fields left DetailUiState for their own flow, so
        // a percent/bytes tick no longer copies the whole page state.
        assertFalse(vm.contains("val downloadProgress:"))
        assertFalse(vm.contains("val downloadProgressByHandle:"))
        assertFalse(vm.contains("val downloadBanner:"))
        assertTrue(vm.contains("data class DetailDownloadProgressState("))
        assertTrue(vm.contains("val downloadProgressState = _downloadProgressState.asStateFlow()"))
        assertTrue(vm.contains("it.copy(progress = candidate, byHandle = byHandle)"))
        // Tap/pause/resume read the same flow the UI paints.
        assertTrue(vm.contains("_downloadProgressState.value.progress"))
    }

    @Test
    fun progressStateDefaultsAndCopyIsolation() {
        val empty = DetailDownloadProgressState()
        assertNull(empty.progress)
        assertTrue(empty.byHandle.isEmpty())
        assertNull(empty.banner)

        val progress = DetailDownloadProgress(
            id = "1", handle = "h", label = "720p",
            state = DeviceDownloadState.DOWNLOADING,
            progress = 0.5f, percent = 50, bytesDownloaded = 50L,
            bytesTotal = 100L, failureReason = null, stalled = false,
            pauseKind = null,
        )
        val banner = DownloadBannerState(
            text = "Downloading 720p", progress = 0.5f,
            isComplete = false, handle = "h",
        )
        // A banner tick must not clear progress, and vice versa.
        val withBoth = empty.copy(progress = progress).copy(banner = banner)
        assertEquals(progress, withBoth.progress)
        assertEquals(banner, withBoth.banner)
        assertEquals(progress, withBoth.copy(banner = null).progress)
    }

    @Test
    fun screenReadsProgressOnlyInSmallScopes() {
        val s = screen
        // Never read off the whole-page state any more.
        assertFalse(s.contains("state.downloadProgress"))
        assertFalse(s.contains("state.downloadBanner"))
        // Collected unread in DetailScreen; providers read it inside
        // the actions item (the one download pill) and the sheet.
        // The duplicate progress-row card is gone (29 Dec 2026), so
        // no second reader exists to tick-recompose.
        assertTrue(s.contains("val downloadProgressState = viewModel.downloadProgressState.collectAsState()"))
        assertTrue(s.contains("downloadProgressProvider = { downloadProgressState.value.progress }"))
        assertTrue(s.contains("downloadProgressByHandleProvider = { downloadProgressState.value.byHandle }"))
        assertTrue(s.contains("downloadProgress = downloadProgressProvider()"))
        assertFalse(s.contains("DetailDownloadProgressRow"))
        assertFalse(s.contains("detail-download-progress"))
        // Hero rides a derived presence boolean, so percent ticks
        // invalidate neither it nor the page body.
        assertTrue(s.contains("derivedStateOf { currentDownloadProgressProvider() != null }"))
        assertTrue(s.contains("inlinePaused = playStarting || hasDownloadProgress"))
    }

    @Test
    fun deadAllPrintsFlatMapIsGone() {
        val s = screen
        assertFalse(s.contains("val allPrints"))
        // The ViewModel's provider-only question short-circuits instead
        // of building the full print list on every publish.
        val vm = viewModel
        assertFalse(vm.contains("val allPrints"))
        assertTrue(vm.contains("layout.workPrints.any { it.opensProviderPage }"))
    }
}
