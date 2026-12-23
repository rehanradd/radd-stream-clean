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
            Triple("a", DeviceDownloadState.DOWNLOADING, null),
            Triple("b", DeviceDownloadState.QUEUED, null),
            Triple("c", DeviceDownloadState.PAUSED, DeviceDownloadPauseKind.USER),
            Triple("d", DeviceDownloadState.READY, null),
            Triple("e", DeviceDownloadState.FAILED, null),
            Triple("f", DeviceDownloadState.PARTIAL, null),
        )
        assertEquals(listOf("a", "b"), DownloadConcurrency.pauseAllIds(rows))
        assertEquals(emptyList<String>(), DownloadConcurrency.pauseAllIds(emptyList()))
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
            "8 of 10 episodes started downloading.",
            seasonBatchSummary(started = 8, alreadyDownloaded = 0, total = 10, deferring = false),
        )
        assertEquals(
            "Download started for 10 episodes.",
            seasonBatchSummary(started = 10, alreadyDownloaded = 0, total = 10, deferring = false),
        )
        assertEquals(
            "6 started, 4 already downloaded.",
            seasonBatchSummary(started = 6, alreadyDownloaded = 4, total = 10, deferring = false),
        )
        assertEquals(
            "10 episodes queued — will download on Wi-Fi.",
            seasonBatchSummary(started = 10, alreadyDownloaded = 0, total = 10, deferring = true),
        )
        assertEquals(
            "Already downloaded — find them in Downloads.",
            seasonBatchSummary(started = 0, alreadyDownloaded = 10, total = 10, deferring = false),
        )
        // Mixed buckets are all named: the 2 already-downloaded must
        // not look missing behind "6 of 10 started".
        assertEquals(
            "6 started, 2 already downloaded, 2 could not start.",
            seasonBatchSummary(started = 6, alreadyDownloaded = 2, total = 10, deferring = false),
        )
        // Wi-Fi deferral must not hide the already-downloaded either.
        assertEquals(
            "6 queued for Wi-Fi, 4 already downloaded.",
            seasonBatchSummary(started = 6, alreadyDownloaded = 4, total = 10, deferring = true),
        )
        assertEquals(
            "6 queued for Wi-Fi, 2 already downloaded, 2 could not start.",
            seasonBatchSummary(started = 6, alreadyDownloaded = 2, total = 10, deferring = true),
        )
        // Nothing new started: the rest are named, not left as a gap.
        assertEquals(
            "4 already downloaded, 6 could not start.",
            seasonBatchSummary(started = 0, alreadyDownloaded = 4, total = 10, deferring = false),
        )
        assertNull(seasonBatchSummary(started = 0, alreadyDownloaded = 0, total = 10, deferring = false))
        assertNull(seasonBatchSummary(started = 0, alreadyDownloaded = 0, total = 0, deferring = false))
    }
}
