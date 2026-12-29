package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.viewmodel.DownloadRow
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.KeptItem
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.SeasonGroup
import com.raddstream.app.viewmodel.DownloadRowSection
import com.raddstream.app.viewmodel.downloadRowIsDownloaded
import com.raddstream.app.viewmodel.downloadRowSection
import com.raddstream.app.viewmodel.downloadedRowCount
import com.raddstream.app.viewmodel.sectionedDownloadRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane3 downloads deep (23 Dec 2026): concurrent-title decision,
 * per-title connection budget, honest aggregate percent, Smart
 * Downloads quality choice, Downloads page sections, offline-ready
 * truth. Pure logic only — device proof is still owed.
 */
class Lane3DownloadsDeepTest {

    @Test
    fun parallelDefaultIsTwoAndPanelCapsAtFour() {
        assertEquals(2, DownloadConcurrency.resolve(null))
        assertEquals(1, DownloadConcurrency.resolve(1))
        assertEquals(4, DownloadConcurrency.resolve(4))
        assertEquals(4, DownloadConcurrency.resolve(99))
        assertEquals(1, DownloadConcurrency.resolve(0))
        // A user pick is capped by the panel, never raised past it.
        assertEquals(2, DownloadConcurrency.resolve(2, userPick = 4))
        assertEquals(1, DownloadConcurrency.resolve(4, userPick = 1))
    }

    @Test
    fun freeSlotsNeverNegativeWhenLimitDropsMidFlight() {
        assertEquals(2, DownloadConcurrency.freeSlots(2, 0))
        assertEquals(0, DownloadConcurrency.freeSlots(2, 2))
        assertEquals(0, DownloadConcurrency.freeSlots(1, 3))
    }

    @Test
    fun partsBudgetIsSharedByParallelTitles() {
        assertEquals(8, DownloadConcurrency.partsPerTitle(8, 1))
        assertEquals(4, DownloadConcurrency.partsPerTitle(8, 2))
        assertEquals(2, DownloadConcurrency.partsPerTitle(8, 3))
        assertEquals(2, DownloadConcurrency.partsPerTitle(8, 4))
        assertEquals(1, DownloadConcurrency.partsPerTitle(1, 2))
        assertEquals(8, DownloadConcurrency.partsPerTitle(16, 2))
    }

    @Test
    fun hlsWindowKeepsTotalSocketsBounded() {
        assertEquals(6, DownloadConcurrency.hlsWindowPerTitle(1))
        assertEquals(6, DownloadConcurrency.hlsWindowPerTitle(2))
        assertEquals(4, DownloadConcurrency.hlsWindowPerTitle(3))
        assertEquals(3, DownloadConcurrency.hlsWindowPerTitle(4))
    }

    @Test
    fun adaptiveWorkersRespectPerTitleCap() {
        assertEquals(4, adaptiveWorkers(4, 5_000_000L, maxWorkers = 4))
        assertEquals(6, adaptiveWorkers(4, 5_000_000L, maxWorkers = 8))
        assertEquals(2, adaptiveWorkers(4, 0L, rateLimited = true, maxWorkers = 4))
    }

    @Test
    fun fastFinishBeforeRegistrationStillReleasesSlot() {
        val job = Any(); val newer = Any()
        // Finished before pump() registered it: slot must free.
        assertTrue(DownloadConcurrency.finishingJobReleasesClaim(null, job))
        assertTrue(DownloadConcurrency.finishingJobReleasesClaim(job, job))
        // Restart registered a newer job: old finish keeps the claim.
        assertFalse(DownloadConcurrency.finishingJobReleasesClaim(newer, job))
    }

    @Test
    fun aggregatePercentIsHonest() {
        assertNull(DownloadConcurrency.aggregatePercent(emptyList()))
        // Unknown total on any title: no guessed denominator.
        assertNull(DownloadConcurrency.aggregatePercent(listOf(50L to 100L, 10L to 0L)))
        assertEquals(50, DownloadConcurrency.aggregatePercent(listOf(50L to 100L, 50L to 100L)))
        // Never 100 before READY proof.
        assertEquals(99, DownloadConcurrency.aggregatePercent(listOf(100L to 100L, 100L to 100L)))
    }

    private fun link(handle: String) = RankedLink(
        streamId = handle, linkId = null, health = LinkState.ACTIVE,
        ephemeral = false, resumable = true,
        playUrl = "http://127.0.0.1:8080/api/v1/stream?id=$handle",
        label = "Standard", kind = "direct", playability = Playability.BOTH, score = 100,
    )

    private fun print(releaseId: Int, quality: String) = RankedPrint(
        releaseId = releaseId, rawTitle = "$quality copy",
        descriptor = ReleaseLabelParsing.describe(releaseTitle = "A Show", quality = quality),
        languages = emptyList(), sizeBytes = null,
        coverage = CoverageType.SINGLE_EPISODE, season = null,
        episodeFrom = null, episodeTo = null,
        links = listOf(link("h-$releaseId")),
    )

    private fun seasons(prints: List<RankedPrint>) = listOf(
        SeasonGroup(
            number = 1,
            episodes = listOf(
                EpisodeGroup(
                    season = 1, numberWithinSeason = 1, absoluteNumber = 1,
                    title = "Episode 1", prints = prints,
                ),
            ),
            packedPrints = emptyList(),
        ),
    )

    @Test
    fun smartDownloadsPicksPanelDefaultBandNotBestPrint() {
        val next = SmartDownloadsPlanner.nextEpisode(
            seasons = seasons(listOf(print(11, "1080p"), print(12, "720p"), print(13, "480p"))),
            watched = emptySet(), keptHandles = emptySet(),
            premiumAccess = true, freeQualityCap = "1080p",
            preferredBand = "480p",
        )
        assertEquals("h-13", next?.handle)
        assertEquals("480p", next?.band)
    }

    @Test
    fun smartDownloadsFreeViewerGetsLowerPrintWhenBestIsLocked() {
        // Before Lane3 the locked 1080p best print skipped the whole
        // episode; the free 480p print must be fetched instead.
        val next = SmartDownloadsPlanner.nextEpisode(
            seasons = seasons(listOf(print(11, "1080p"), print(13, "480p"))),
            watched = emptySet(), keptHandles = emptySet(),
            premiumAccess = false, freeQualityCap = "480p",
            preferredBand = "480p",
        )
        assertEquals("h-13", next?.handle)
    }

    @Test
    fun smartDownloadsNearestBandAboveWhenNoneAtOrBelow() {
        val next = SmartDownloadsPlanner.nextEpisode(
            seasons = seasons(listOf(print(11, "1080p"), print(12, "720p"))),
            watched = emptySet(), keptHandles = emptySet(),
            premiumAccess = true, freeQualityCap = "1080p",
            preferredBand = "480p",
        )
        assertEquals("h-12", next?.handle)
    }

    private fun device(id: String, state: DeviceDownloadState) = DeviceDownload(
        id = id, title = "Title $id", printLabel = "720p", state = state,
        bytesDownloaded = 0L, bytesTotal = 100L,
        localUri = if (state == DeviceDownloadState.READY) "file:///tmp/$id.mp4" else null,
        mimeType = "video/mp4", fileName = "$id.mp4",
    )

    private fun keep(id: String, state: KeepState) = KeptItem(
        id = id, title = "Keep $id", printLabel = "720p",
        bytesDownloaded = 100L, bytesTotal = 100L, state = state,
        expiresAtMillis = null,
        // Badge proof: a downloaded keep carries an address.
        streamHandle = "handle-$id",
    )

    @Test
    fun sectionsPutDownloadingFirstDownloadedAfter() {
        val rows = listOf(
            DownloadRow.Device(device("a", DeviceDownloadState.READY)),
            DownloadRow.Device(device("b", DeviceDownloadState.DOWNLOADING)),
            DownloadRow.Keep(keep("c", KeepState.READY)),
            DownloadRow.Device(device("d", DeviceDownloadState.QUEUED)),
            DownloadRow.Both(
                device("e", DeviceDownloadState.READY),
                keep("f", KeepState.DOWNLOADING),
            ),
        )
        val sectioned = sectionedDownloadRows(rows)
        // Either-half: e (device READY) is Downloaded with a/c.
        assertEquals(listOf("b", "d", "a", "c", "e"), sectioned.map {
            when (it) {
                is DownloadRow.Device -> it.download.id
                is DownloadRow.Keep -> it.item.id
                is DownloadRow.Both -> it.download.id
            }
        })
        // Merged row is downloaded when EITHER half is ready.
        assertTrue(downloadRowIsDownloaded(rows[4]))
        assertTrue(downloadRowIsDownloaded(rows[0]))
    }

    @Test
    fun failedRowsCountAndSectionTellTruth() {
        // Lane B flaw: one failed row read "Downloaded 1" under
        // "Downloading". Count is downloaded-only; failed/paused get
        // their own section words.
        val failed = DownloadRow.Device(device("x", DeviceDownloadState.FAILED))
        assertEquals(0, downloadedRowCount(listOf(failed)))
        assertEquals(DownloadRowSection.NEEDS_ATTENTION, downloadRowSection(failed))
        assertEquals("Needs attention", downloadRowSection(failed).label)
        val rows = listOf(
            DownloadRow.Device(device("r", DeviceDownloadState.READY)),
            failed,
            DownloadRow.Device(device("p", DeviceDownloadState.PAUSED)),
            DownloadRow.Device(device("d", DeviceDownloadState.DOWNLOADING)),
            DownloadRow.Keep(keep("e", KeepState.EXPIRING)),
            DownloadRow.Keep(keep("n", KeepState.NO_SPACE)),
        )
        assertEquals(2, downloadedRowCount(rows))
        assertEquals(
            listOf("d", "p", "x", "n", "r", "e"),
            sectionedDownloadRows(rows).map {
                when (it) {
                    is DownloadRow.Device -> it.download.id
                    is DownloadRow.Keep -> it.item.id
                    is DownloadRow.Both -> it.download.id
                }
            },
        )
        assertEquals(
            DownloadRowSection.PAUSED,
            downloadRowSection(rows[2]),
        )
        assertTrue(downloadRowIsDownloaded(rows[4]))
    }

    @Test
    fun offlineReadyTruthNeedsFile() {
        assertTrue(device("a", DeviceDownloadState.READY).playing)
        assertFalse(
            device("a", DeviceDownloadState.READY).copy(localUri = null).playing,
        )
        assertTrue(readyFileMissing(DeviceDownloadState.READY, null, null))
        assertTrue(readyFileMissing(DeviceDownloadState.READY, "file:///x", false))
        assertFalse(readyFileMissing(DeviceDownloadState.READY, "file:///x", null))
        assertFalse(readyFileMissing(DeviceDownloadState.DOWNLOADING, null, false))
    }
}
