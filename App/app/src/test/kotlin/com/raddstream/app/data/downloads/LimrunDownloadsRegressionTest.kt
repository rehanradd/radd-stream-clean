package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.QualityLadder
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.screens.deviceRemoveLabel
import com.raddstream.app.viewmodel.bandDisplayName
import com.raddstream.app.viewmodel.verifiedDownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Limrun downloads pass (13 Dec 2026): resume, duplicates, truthful quality/size, delete label. */
class LimrunDownloadsRegressionTest {

    private fun entity(
        handle: String,
        title: String = "Echoes",
        fileName: String = "Echoes [720p HD].mp4",
        state: DeviceDownloadState = DeviceDownloadState.FAILED,
        backups: List<String> = emptyList(),
    ) = DeviceDownloadEntity(
        id = "id-$handle",
        handle = handle,
        title = title,
        fileName = fileName,
        state = state,
        backupHandles = backups,
    )

    @Test
    fun `a failed row is the duplicate a re-tap resumes, not a second row`() {
        val failed = entity("h1")
        assertSame(failed, findDuplicateDownload(listOf(failed), "h1", "Echoes", null, emptyList()))
    }

    @Test
    fun `a fresh handle for the same prepare file is a duplicate`() {
        val ready = entity("old", fileName = "Echoes 720p.mkv", state = DeviceDownloadState.READY)
        assertSame(
            ready,
            findDuplicateDownload(listOf(ready), "fresh", "Echoes", "Echoes 720p.mkv", emptyList()),
        )
    }

    @Test
    fun `runner-up overlap is a duplicate either way`() {
        val row = entity("h1", backups = listOf("h2"))
        assertSame(row, findDuplicateDownload(listOf(row), "h2", "Echoes", null, emptyList()))
        val other = entity("h9")
        assertSame(other, findDuplicateDownload(listOf(other), "h1", "Echoes", null, listOf("h9")))
    }

    @Test
    fun `batch episodes sharing title and quality are never duplicates`() {
        val episodeOne = entity("ep1", fileName = "Show [720p HD].mp4", state = DeviceDownloadState.QUEUED)
        assertNull(
            findDuplicateDownload(listOf(episodeOne), "ep2", "Echoes", null, listOf("ep2-backup")),
        )
    }

    @Test
    fun `notification resume decisions cover every state`() {
        assertEquals(
            DownloadStartDecision.QUEUE,
            DownloadService.startDecisionFor(DeviceDownloadState.QUEUED),
        )
        for (state in listOf(
            DeviceDownloadState.PAUSED,
            DeviceDownloadState.FAILED,
            DeviceDownloadState.PARTIAL,
        )) {
            assertEquals(DownloadStartDecision.RESUME, DownloadService.startDecisionFor(state))
        }
        assertEquals(
            DownloadStartDecision.IGNORE,
            DownloadService.startDecisionFor(DeviceDownloadState.READY),
        )
        assertEquals(
            DownloadStartDecision.IGNORE,
            DownloadService.startDecisionFor(DeviceDownloadState.DOWNLOADING),
        )
        assertEquals(DownloadStartDecision.IGNORE, DownloadService.startDecisionFor(null))
    }

    @Test
    fun `content-range start parses only a real range`() {
        assertEquals(500L, DownloadService.resumeContentRangeStart("bytes 500-999/1000"))
        assertEquals(0L, DownloadService.resumeContentRangeStart("bytes 0-0/1000"))
        assertNull(DownloadService.resumeContentRangeStart(null))
        assertNull(DownloadService.resumeContentRangeStart("bytes */1000"))
        assertNull(DownloadService.resumeContentRangeStart("garbage"))
    }

    @Test
    fun `verified qualities dedupe by band and count real copies`() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok1", 294_036_824L),
                VerifiedDownloadQuality("720P", "Show 720p alt.mkv", "tok2", 300_000_000L),
                VerifiedDownloadQuality("480p", "Show 480p.mkv", "tok3", 513L),
            ),
            backupsByBand = mapOf("720p" to listOf("run1")),
        )
        assertEquals(listOf("720p", "480p"), options.map { it.band })
        assertEquals("tok1", options[0].streamId)
        assertEquals(listOf("run1", "tok2"), options[0].backupHandles)
        assertEquals(3, options[0].copies)
        // A manifest-sized "size" is no size claim at all.
        assertNull(options[1].sizeBytes)
    }

    @Test
    fun `an unnamed band never paints its wire word as a quality`() {
        assertEquals("Standard quality", bandDisplayName("unspecified"))
        assertEquals("Standard quality", bandDisplayName("unknown"))
        assertEquals("720p HD", bandDisplayName("720p"))
    }

    @Test
    fun `ladder tiers dedupe by band keeping runners-up`() {
        fun option(band: String, id: String) = QualityOption(
            band = band,
            title = band,
            streamId = id,
            playUrl = null,
            sizeBytes = 100_000_000L,
            backupHandles = emptyList(),
            playsHere = true,
            resumable = false,
            copies = 1,
            isProviderPage = false,
        )
        val deduped = QualityLadder.dedupeBands(
            listOf(option("720p", "a"), option("720p", "b"), option("480p", "c")),
        )
        assertEquals(listOf("a", "c"), deduped.map { it.streamId })
        assertEquals(listOf("b"), deduped[0].backupHandles)
        assertEquals(2, deduped[0].copies)
    }

    @Test
    fun dedupePromotesPlayingTwinOverDownloadOnlyFirst() {
        fun option(id: String, plays: Boolean) = QualityOption(
            band = "720p",
            title = "720p",
            streamId = id,
            playUrl = null,
            sizeBytes = 100_000_000L,
            backupHandles = emptyList(),
            playsHere = plays,
            resumable = false,
            copies = 1,
            isProviderPage = false,
        )
        val deduped = QualityLadder.dedupeBands(
            listOf(option("", false), option("playing", true)),
        )
        assertEquals("playing", deduped[0].streamId)
        assertEquals(true, deduped[0].hasPlayableCopy)
    }

    @Test
    fun `delete label matches the state`() {
        assertEquals("Delete", deviceRemoveLabel(DeviceDownloadState.READY))
        assertEquals("Cancel", deviceRemoveLabel(DeviceDownloadState.DOWNLOADING))
        assertEquals("Cancel", deviceRemoveLabel(DeviceDownloadState.QUEUED))
    }
}
