package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.viewmodel.seasonBatchSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane9b (23 Dec 2026): notification Pause-all targets, combined
 * speed/ETA, smart Wi-Fi gate, and the season-batch summary.
 * Pure functions only — no Android, no Robolectric.
 */
class Lane9bDownloadsTest {

    @Test
    fun pauseAllTargetsQueuedAndDownloadingOnly() {
        val rows = listOf(
            "a" to DeviceDownloadState.DOWNLOADING,
            "b" to DeviceDownloadState.QUEUED,
            "c" to DeviceDownloadState.PAUSED,
            "d" to DeviceDownloadState.READY,
            "e" to DeviceDownloadState.FAILED,
            "f" to DeviceDownloadState.PARTIAL,
        )
        assertEquals(listOf("a", "b"), DownloadConcurrency.pauseAllIds(rows))
        assertEquals(emptyList<String>(), DownloadConcurrency.pauseAllIds(emptyList()))
    }

    // Pause-all batch: one sweep stamps every named pausable row with
    // the same rule the per-row requestPause applied — queued/moving
    // rows also need their service job stopped, a still-preparing row
    // is stamped USER with no service job, and every other row (named
    // or not) passes through untouched. The repository persists this
    // with a single durable commit instead of one commit per row.
    @Test
    fun pauseAllBatchStampsEveryPausableRowInOneSweep() {
        fun row(
            id: String,
            state: DeviceDownloadState,
            pauseKind: String? = null,
        ) = DeviceDownloadEntity(id = id, state = state, pauseKind = pauseKind)
        val rows = listOf(
            row("moving", DeviceDownloadState.DOWNLOADING),
            row("queued", DeviceDownloadState.QUEUED),
            row("preparing", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.PREPARING),
            row("ready", DeviceDownloadState.READY),
            row("already-paused", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
            row("unnamed", DeviceDownloadState.DOWNLOADING),
        )

        val batch = pauseAllBatch(
            rows,
            listOf("moving", "queued", "preparing", "ready", "already-paused", "gone"),
        )

        assertTrue(batch.changed)
        assertEquals(listOf("moving", "queued"), batch.servicePauseIds)
        assertEquals(listOf("preparing"), batch.preparingIds)
        val byId = batch.updated.associateBy { it.id }
        for (id in listOf("moving", "queued", "preparing")) {
            assertEquals(DeviceDownloadState.PAUSED, byId.getValue(id).state)
            assertEquals(DeviceDownloadPauseKind.USER, byId.getValue(id).pauseKind)
        }
        // Untouched rows are the very same rows, order preserved.
        assertEquals(rows.map { it.id }, batch.updated.map { it.id })
        assertTrue(byId.getValue("ready") === rows[3])
        assertTrue(byId.getValue("already-paused") === rows[4])
        assertTrue(byId.getValue("unnamed") === rows[5])

        // A second tap over already-paused rows changes nothing, so
        // the repository writes no commit at all.
        val again = pauseAllBatch(batch.updated, listOf("moving", "queued", "preparing"))
        assertFalse(again.changed)
        assertEquals(emptyList<String>(), again.servicePauseIds)
        assertEquals(emptyList<String>(), again.preparingIds)
    }

    @Test
    fun aggregateSpeedEtaSumsRatesAndRemaining() {
        val (speed, eta) = DownloadConcurrency.aggregateSpeedEta(
            progress = listOf(500_000_000L to 1_000_000_000L, 0L to 500_000_000L),
            rates = listOf(6_000_000L, 4_000_000L),
        )
        assertEquals(10_000_000L, speed)
        // 1 GB remaining at 10 MB/s.
        assertEquals(100L, eta)
    }

    @Test
    fun aggregateEtaIsNullWhenAnyTotalUnknownOrNoSpeed() {
        assertEquals(
            5_000_000L to null,
            DownloadConcurrency.aggregateSpeedEta(
                listOf(10L to 0L), listOf(5_000_000L),
            ),
        )
        assertEquals(
            0L to null,
            DownloadConcurrency.aggregateSpeedEta(
                listOf(10L to 100L), listOf(0L),
            ),
        )
        assertEquals(
            0L to null,
            DownloadConcurrency.aggregateSpeedEta(emptyList(), emptyList()),
        )
    }

    @Test
    fun failedTitleUsesSeparateNotificationOnlyWhileOthersRun() {
        assertTrue(DownloadConcurrency.terminalUsesSeparateNotification(othersActive = true))
        assertFalse(DownloadConcurrency.terminalUsesSeparateNotification(othersActive = false))
    }

    @Test
    fun smartDownloadsOnlyOnWifi() {
        assertTrue(smartWifiAllows(NetworkClass.WIFI))
        assertFalse(smartWifiAllows(NetworkClass.MOBILE))
        assertFalse(smartWifiAllows(NetworkClass.METERED_ROAMING))
        assertFalse(smartWifiAllows(NetworkClass.NONE))
    }

    @Test
    fun seasonSummaryCountsWholeSeasonHonestly() {
        // 8 of 10 started: the 2 with no copy are not hidden.
        assertEquals(
            "8 of 10 episodes saving — progress in Downloads.",
            seasonBatchSummary(started = 8, alreadyDownloaded = 0, total = 10, deferring = false),
        )
        assertEquals(
            "Saving 10 episodes — progress in Downloads.",
            seasonBatchSummary(started = 10, alreadyDownloaded = 0, total = 10, deferring = false),
        )
        assertEquals(
            "6 started, 4 already downloaded.",
            seasonBatchSummary(started = 6, alreadyDownloaded = 4, total = 10, deferring = false),
        )
        assertEquals(
            "10 episodes waiting — will save on Wi-Fi.",
            seasonBatchSummary(started = 10, alreadyDownloaded = 0, total = 10, deferring = true),
        )
        assertEquals(
            "Already downloaded — find them in Downloads.",
            seasonBatchSummary(started = 0, alreadyDownloaded = 10, total = 10, deferring = false),
        )
        assertNull(seasonBatchSummary(started = 0, alreadyDownloaded = 0, total = 10, deferring = false))
        assertNull(seasonBatchSummary(started = 0, alreadyDownloaded = 0, total = 0, deferring = false))
    }
}
