package com.raddstream.app.viewmodel

import com.raddstream.app.network.ApiOutcome
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Perf (30 Dec 2026): Detail used to rebuild the whole page ~5x
 * per settings write — DataStore re-emits its whole map on ANY
 * edit, the settings flows had no distinctUntilChanged, and five
 * collectors each called the full publishViewerContent rebuild —
 * and again on every download-ledger progress tick. These tests
 * pin the dedupe: same-value settings ticks and progress-only
 * download ticks republish nothing; a real change still does.
 */
class DetailRebuildDedupe20261230Test {

    private fun inputs(
        serverVip: Boolean = false,
        qualityGateEnabled: Boolean = false,
        freeQualityCap: String = "480p",
        premiumAccess: Boolean = true,
        userRegion: String = "IN",
        loadFailure: ApiOutcome? = null,
        expandedBands: List<String> = emptyList(),
    ) = ViewerContentInputs(
        serverVip = serverVip,
        qualityGateEnabled = qualityGateEnabled,
        freeQualityCap = freeQualityCap,
        premiumAccess = premiumAccess,
        userRegion = userRegion,
        loadFailure = loadFailure,
        expandedBands = expandedBands,
    )

    @Test
    fun firstPublishAndNewDetailInstanceRebuild() {
        val detail = Any()
        assertTrue(viewerContentRebuildNeeded(null, null, detail, inputs()))
        // A fresh detail instance (reload / live-fill patch) is a
        // new page even when every setting reads the same.
        assertTrue(
            viewerContentRebuildNeeded(detail, inputs(), Any(), inputs()),
        )
    }

    @Test
    fun sameValueSettingsTicksDoNotRebuild() {
        val detail = Any()
        val published = inputs()
        // One unrelated settings write, five collectors re-emitting
        // the same values: zero rebuilds.
        repeat(5) {
            assertFalse(
                viewerContentRebuildNeeded(detail, published, detail, inputs()),
            )
        }
    }

    @Test
    fun everyRealInputChangeRebuilds() {
        val detail = Any()
        val published = inputs()
        val changes = listOf(
            inputs(serverVip = true),
            inputs(qualityGateEnabled = true),
            inputs(freeQualityCap = "720p"),
            inputs(premiumAccess = false),
            inputs(userRegion = "PK"),
            inputs(loadFailure = ApiOutcome.TIMEOUT),
            inputs(expandedBands = listOf("1080p")),
        )
        changes.forEach { changed ->
            assertTrue(
                viewerContentRebuildNeeded(detail, published, detail, changed),
            )
        }
    }

    private fun snapshot(
        downloaded: Set<String> = setOf("h1"),
        downloading: Set<String> = setOf("h2"),
        localUris: Map<String, String> = mapOf("h1" to "file:///a.mp4"),
        sidecars: Set<List<String>> = setOf(listOf("h1", "file:///a.mp4", "en", "file:///a.srt")),
    ) = DownloadHandleSnapshot(downloaded, downloading, localUris, sidecars)

    @Test
    fun progressOnlyDownloadTicksDoNotRepublish() {
        // Bytes/percent moved; handles, URIs and sidecars identical.
        assertFalse(downloadTickNeedsRepublish(snapshot(), snapshot()))
        // First tick after open still publishes.
        assertTrue(downloadTickNeedsRepublish(null, snapshot()))
    }

    @Test
    fun realDownloadChangesRepublish() {
        val last = snapshot()
        // Download landed: h2 moves downloading -> downloaded.
        assertTrue(
            downloadTickNeedsRepublish(
                last,
                snapshot(
                    downloaded = setOf("h1", "h2"),
                    downloading = emptySet(),
                    localUris = mapOf("h1" to "file:///a.mp4", "h2" to "file:///b.mp4"),
                ),
            ),
        )
        // Sidecars arrived for an already-READY row.
        assertTrue(
            downloadTickNeedsRepublish(
                last,
                snapshot(sidecars = setOf(listOf("h1", "file:///a.mp4", "hi", "file:///a-hi.srt"))),
            ),
        )
        // Local file deleted outside the app: URI corrected away.
        assertTrue(
            downloadTickNeedsRepublish(
                last,
                snapshot(downloaded = emptySet(), localUris = emptyMap(), sidecars = emptySet()),
            ),
        )
    }

    @Test
    fun detailSettingsFlowsAreDistinct() {
        val repo = File(
            "src/main/kotlin/com/raddstream/app/data/ServerSettingsRepository.kt",
        ).readText()
        // Every flow Detail collects must suppress same-value
        // re-emissions; kidsModeActive already did via
        // distinctBoolean.
        val flows = listOf(
            "qualityGateEnabled", "freeQualityCap", "dataSaver",
            "defaultQuality", "defaultQualitySet", "panelControl",
            "deferredDownloads", "aspectMode", "wifiOnlyDownloads",
            "preferredSubtitleLanguage", "userRegion",
            "downloadsFeatureEnabled",
        )
        flows.forEach { name ->
            val start = repo.indexOf("val $name:")
            assertTrue("missing flow $name", start >= 0)
            val distinctAt = repo.indexOf("distinctUntilChanged()", start)
            val nextFlowAt = repo.indexOf("\n    val ", start + 1)
            assertTrue(
                "$name must end in distinctUntilChanged()",
                distinctAt > start && (nextFlowAt < 0 || distinctAt < nextFlowAt),
            )
        }
    }

    @Test
    fun labelOnlyCollectorsSkipTheFullRebuild() {
        val vm = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        ).readText()
        // Data Saver and the panel download default move only the
        // primary-action labels: their collectors must not call
        // the full rebuild.
        listOf("settingsRepository.dataSaver.collect", "settingsRepository.panelControl.collect")
            .forEach { collector ->
                val start = vm.indexOf(collector)
                assertTrue("missing $collector", start >= 0)
                val segment = vm.substring(start, minOf(start + 700, vm.length))
                assertFalse(segment.contains("publishViewerContent()"))
                assertTrue(segment.contains("publishPrimaryActions()"))
            }
        // The full rebuild itself is guarded by the input snapshot,
        // and the ledger collector by the handle snapshot.
        assertTrue(vm.contains("viewerContentRebuildNeeded("))
        assertTrue(vm.contains("downloadTickNeedsRepublish(lastDownloadHandleSnapshot, snapshot)"))
        assertEquals(
            1,
            vm.split("lastPublishedViewerInputs = inputs").size - 1,
        )
    }
}
