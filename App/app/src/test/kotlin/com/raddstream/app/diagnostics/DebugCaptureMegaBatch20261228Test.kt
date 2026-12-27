package com.raddstream.app.diagnostics

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.ui.screens.downloadWaitingLabel
import com.raddstream.app.viewmodel.activeDownloadForTitle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Debug-capture mega-batch pins (28 Dec 2026) + Lane B 3 flaws.
 * Generic/owned fixtures only; source pins name the exact call
 * site so a deleted record row fails CI instead of going silent.
 */
class DebugCaptureMegaBatch20261228Test {

    private val repoRoot: File by lazy {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            if (File(dir, "app/src/main").isDirectory) return@lazy dir.parentFile
            dir = dir.parentFile
        }
        error("repo root not found")
    }

    private fun src(relative: String): String =
        File(repoRoot, relative).readText()

    private fun mainSrc(relative: String): String =
        src("App/app/src/main/kotlin/com/raddstream/app/$relative")

    @Test fun breadcrumbsCoverActionsNavigationPlaybackDownload() {
        val bus = mainSrc("diagnostics/DiagnosticsBus.kt")
        assertTrue(bus.contains("CrashRecorder.breadcrumb"))
        assertTrue(bus.contains("fun recordScreenAction"))
        assertTrue(bus.contains("fun recordRawHttp"))
        // Debug-only: breadcrumb only when enabled (release NoOp).
        assertTrue(bus.contains("if (isEnabled())"))
        assertTrue(bus.contains("\"navigation \""))
        assertTrue(bus.contains("\"playback \""))
        assertTrue(bus.contains("\"download \""))
    }

    @Test fun screenActionsRecorded() {
        assertTrue(mainSrc("ui/screens/HomeScreen.kt").contains("\"home\", \"card-tap\""))
        assertTrue(mainSrc("ui/screens/HomeScreen.kt").contains("\"home\", \"search-tap\""))
        val search = mainSrc("ui/screens/SearchScreen.kt")
        assertTrue(search.contains("\"search\", \"submit\""))
        assertTrue(search.contains("queryLen="))
        assertTrue(search.contains("\"search\", \"result-tap\""))
        assertTrue(search.contains("\"search\", \"filter-facet\""))
        assertTrue(search.contains("\"empty\""))
        // Query text itself never recorded.
        assertFalse(search.contains("query=\${state.query}"))
        val live = mainSrc("ui/screens/LiveTvScreen.kt")
        assertTrue(live.contains("\"live\", \"channel-tap\""))
        assertTrue(live.contains("\"live\", \"inline-play\""))
        assertTrue(live.contains("\"live\", \"fullscreen-toggle\""))
        assertTrue(live.contains("\"live\", \"inline-error\""))
        assertTrue(mainSrc("ui/screens/ProfileScreen.kt").contains("\"profile\", \"settings-tap\""))
        assertTrue(mainSrc("ui/screens/SettingsScreen.kt").contains("\"settings\", \"wifi-only-downloads\""))
        val downloads = mainSrc("ui/screens/DownloadsScreen.kt")
        assertTrue(downloads.contains("\"downloads\", \"play-tap\""))
        assertTrue(downloads.contains("\"downloads\", \"continue-tap\""))
        assertTrue(downloads.contains("\"downloads\", \"delete-confirm\""))
    }

    @Test fun detailPicksAndGreyReasonRecorded() {
        val vm = mainSrc("viewmodel/DetailViewModel.kt")
        assertTrue(vm.contains("\"detail\", \"quality-pick\""))
        assertTrue(vm.contains("\"detail\", \"language-pick\""))
        assertTrue(vm.contains("\"detail\", \"season-pick\""))
        assertTrue(vm.contains("\"detail\", \"my-list-toggle\""))
        assertTrue(vm.contains("episode-switch-applied"))
        assertTrue(vm.contains("door = \"trailer\""))
        val screen = mainSrc("ui/screens/DetailScreen.kt")
        assertTrue(screen.contains("\"detail\", \"grey-play\""))
        assertTrue(screen.contains("\"detail\", \"grey-download\""))
    }

    @Test fun playerFactsSpeedHistoryRecorded() {
        val vm = mainSrc("viewmodel/PlayerViewModel.kt")
        assertTrue(vm.contains("playerChromeFacts"))
        assertTrue(vm.contains("player history-save"))
        assertTrue(vm.contains("player history-restore"))
        assertTrue(mainSrc("player/PlaybackService.kt").contains("speedBps="))
        assertEquals(
            "icon=pause seekbar=50% buffered=75% clock=1:00/2:00",
            playerChromeFacts(true, false, 60_000, 120_000, 90_000),
        )
        assertEquals(
            "icon=play seekbar=unknown clock=0:05/--:--",
            playerChromeFacts(false, false, 5_000, -1, 0),
        )
    }

    @Test fun downloadWaitingResumeRecorded() {
        val service = mainSrc("data/downloads/DownloadService.kt")
        listOf(
            "reason=gate-full", "reason=slot-full", "reason=wifi-only",
            "reason=storage", "wifi-deferred", "no-network",
            "action download-resume", "resumeOffset=", "copySame=",
        ).forEach { assertTrue(it, service.contains(it)) }
    }

    @Test fun rawDoorsAndWorkerRecorded() {
        assertTrue(mainSrc("data/HelperPack.kt").contains("door = \"helper-pack\""))
        val codec = mainSrc("work/CodecPackWorker.kt")
        assertTrue(codec.contains("recordBackground(\"CodecPackWorker\", \"start\")"))
        assertTrue(codec.contains("recordBackground(\"CodecPackWorker\", \"error\""))
        assertTrue(codec.contains("door = \"codec-pack\""))
        assertTrue(
            mainSrc("data/cache/CacheCoordinator.kt")
                .contains("door = \"cache-coordinator\""),
        )
        assertTrue(mainSrc("player/RenditionFailover.kt").contains("failover probe"))
        val interceptor = mainSrc("network/DiagnosticsTimingInterceptor.kt")
        assertTrue(interceptor.contains("reason=\${it.first} nextFallback=\${it.second}"))
        assertEquals("ok" to "none", httpReasonNextFallback(200, null))
        assertEquals(
            "refused-auth-or-geo" to "remint-or-next-host",
            httpReasonNextFallback(403, null),
        )
        assertEquals(
            "rate-limited" to "wait-or-next-host",
            httpReasonNextFallback(429, null),
        )
        assertEquals(
            "timeout" to "retry-or-next-host",
            httpReasonNextFallback(null, "SocketTimeoutException"),
        )
    }

    @Test fun appStartAndScriptRunRecorded() {
        val app = mainSrc("RaddStreamApplication.kt")
        assertTrue(app.contains("build=\${BuildConfig.VERSION_CODE}"))
        assertTrue(app.contains("previousCrash="))
        val runner = src(
            "App/app/src/debug/kotlin/com/raddstream/app/diagnostics/" +
                "DiagnosticsScriptRunner.kt",
        )
        assertTrue(runner.contains("\"action script-run\""))
        // Script text never recorded, only count + result.
        assertFalse(runner.contains("detail = script"))
    }

    @Test fun hostScenarioTruthPassesOnEmptyTimeline() {
        val out = DiagnosticsScriptRunner.run("scenario host", emptyList())
        assertTrue(out.ran)
        assertTrue(
            out.output,
            out.output.contains("23 host rows truth (proven18 testing5): PASS"),
        )
    }

    @Test fun laneBBufferingSeatAndNextGlyph() {
        val chrome = mainSrc("ui/screens/PlayerChrome.kt")
        assertTrue(chrome.contains("seatBudget.bufferingMaxDp.dp"))
        assertTrue(
            mainSrc("player/PlayerAuditPolicy.kt").contains("bufferingMax = if (!buffering)"),
        )
        // Last-episode Next dimmed glyph, exact seat, no blank spacer.
        assertTrue(chrome.contains("ic_player_skip_next"))
        assertFalse(chrome.contains("Spacer(Modifier.size(transportSize))"))
    }

    @Test fun laneBDetailWaitingUsesDownloadsTrueLabel() {
        fun row(id: String, handle: String, at: Long) = DeviceDownload(
            id = id, title = "Generic Title", printLabel = "720p",
            state = DeviceDownloadState.QUEUED,
            bytesDownloaded = 0, bytesTotal = 100, localUri = null,
            handle = handle, mimeType = "video/mp4",
            fileName = "generic.mp4", enqueuedAt = at,
        )
        val first = row("a", "h-a", 100)
        val mine = row("b", "h-b", 200)
        val progress = activeDownloadForTitle(
            rows = listOf(mine), handles = setOf("h-b"),
            allRows = listOf(mine, first), deferredIds = emptySet(),
        )!!
        assertEquals(2, progress.queuePosition)
        assertEquals(
            "Waiting · number 2",
            downloadWaitingLabel(progress.queuePosition, progress.isDeferred),
        )
        val wifi = activeDownloadForTitle(
            rows = listOf(mine), handles = setOf("h-b"),
            allRows = listOf(mine, first), deferredIds = setOf("b"),
        )!!
        assertTrue(wifi.isDeferred)
        // Wi-Fi reason AND queue number together (5059 truth).
        assertEquals(
            "Waiting for Wi-Fi · number 2",
            downloadWaitingLabel(wifi.queuePosition, wifi.isDeferred),
        )
        val detail = mainSrc("ui/screens/DetailScreen.kt")
        assertTrue(detail.contains("detailWaitingLabel(progress)"))
        assertFalse(detail.contains("QUEUED -> \"Waiting · slot busy\""))
    }

    @Test fun noUrlTokenInNewRecordRows() {
        // New rows carry names/counts/reasons only: pin the raw door
        // helper never formats a URL or header value.
        val bus = mainSrc("diagnostics/DiagnosticsBus.kt")
        assertFalse(bus.contains("url="))
        assertFalse(bus.contains("token="))
        assertTrue(bus.contains("reqHeaders="))
        assertTrue(bus.contains("respHeaders="))
    }
}
