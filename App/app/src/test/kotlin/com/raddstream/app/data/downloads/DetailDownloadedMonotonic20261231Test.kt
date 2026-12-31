package com.raddstream.app.data.downloads

import com.raddstream.app.viewmodel.activeDownloadForTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026 device flaws (filesunny/earnvids/vsembed, 0544 lane):
 * (1) Detail button reverted to plain "Download" after completion;
 * (2) earnvids HLS percent dropped 98 -> 75 then re-climbed.
 */
class DetailDownloadedMonotonic20261231Test {

    private fun row(
        id: String = "1",
        state: DeviceDownloadState = DeviceDownloadState.READY,
        handle: String = "tok720",
        uri: String? = "content://downloads/$id",
        band: String? = "720p",
        downloaded: Long = 100L,
        total: Long = 100L,
        scope: DownloadScope = DownloadScope(postId = 42),
        percentFloor: Int = 0,
    ) = DeviceDownload(
        id = id, title = "Movie", printLabel = band ?: "720p", state = state,
        bytesDownloaded = downloaded, bytesTotal = total, localUri = uri,
        handle = handle, mimeType = "video/mp4", fileName = "$id.mp4",
        band = band, scope = scope, percentFloor = percentFloor,
    )

    // --- Flaw 1: landed file paints Downloaded ---------------------

    @Test
    fun readyRowWithLocalFileAnswersDetailPill() {
        val active = activeDownloadForTitle(
            listOf(row()),
            handles = setOf("tok720"),
            scope = DownloadScope(postId = 42),
            title = "Movie",
        )
        assertEquals("1", active?.id)
        assertEquals(DeviceDownloadState.READY, active?.state)
        assertEquals("content://downloads/1", active?.localUri)
    }

    @Test
    fun readyRowWithoutLocalFileNeverAnswers() {
        assertNull(
            activeDownloadForTitle(
                listOf(row(uri = null)),
                handles = setOf("tok720"),
                scope = DownloadScope(postId = 42),
                title = "Movie",
            ),
        )
    }

    @Test
    fun movingRowOutranksReadyRow() {
        val active = activeDownloadForTitle(
            listOf(
                row(id = "ready"),
                row(
                    id = "moving", state = DeviceDownloadState.DOWNLOADING,
                    uri = null, downloaded = 10L,
                ),
            ),
            handles = setOf("tok720"),
            scope = DownloadScope(postId = 42),
            title = "Movie",
        )
        assertEquals("moving", active?.id)
    }

    @Test
    fun readyRowOfAnotherEpisodeNeverAnswersForNextEpisode() {
        val e2 = row(scope = DownloadScope(season = 1, episode = 2, postId = 42))
        assertNull(
            activeDownloadForTitle(
                listOf(e2),
                handles = setOf("tok720"),
                scope = DownloadScope(season = 1, episode = 3, postId = 42),
                title = "Movie",
            ),
        )
        val e3 = row(scope = DownloadScope(season = 1, episode = 3, postId = 42))
        assertEquals(
            "1",
            activeDownloadForTitle(
                listOf(e3),
                handles = setOf("tok720"),
                scope = DownloadScope(season = 1, episode = 3, postId = 42),
                title = "Movie",
            )?.id,
        )
    }

    @Test
    fun episodeFileNeverAnswersMovieScope() {
        val ep = row(scope = DownloadScope(season = 1, episode = 1, postId = 42))
        assertNull(
            activeDownloadForTitle(
                listOf(ep),
                handles = setOf("tok720"),
                scope = DownloadScope(postId = 42),
                title = "Movie",
            ),
        )
    }

    @Test
    fun detailResolveRelaxesBandAndAudioButNotIdentity() {
        // filesunny: 480p pick stored as 720p — still Downloaded.
        val landed = row(band = "720p")
        val query = DownloadedLocalQuery(
            postId = 42, title = "Movie", band = "480p", audio = "Hindi",
            handles = listOf("tok720"),
        )
        assertNull(DownloadedLocalResolver.resolve(listOf(landed), query))
        assertEquals(
            "1",
            DownloadedLocalResolver.resolveForDetail(listOf(landed), query)?.id,
        )
        // Another work's file never answers, relaxed or not.
        val other = row(scope = DownloadScope(postId = 99))
        assertNull(DownloadedLocalResolver.resolveForDetail(listOf(other), query))
    }

    // --- Flaw 2: percent never goes backwards ----------------------

    @Test
    fun growingHlsTotalHoldsShownPercent() {
        // earnvids: 98% shown, total estimate grows, raw drops to 75%.
        var mark = monotonicPercentFloor(
            null, rawPercent = 98, downloaded = 98L,
            state = DeviceDownloadState.DOWNLOADING,
        )
        assertEquals(98, mark.first)
        mark = monotonicPercentFloor(
            mark, rawPercent = 75, downloaded = 110L,
            state = DeviceDownloadState.DOWNLOADING,
        )
        assertEquals(98, mark.first)
        // Raw catches up and passes: mark follows again.
        mark = monotonicPercentFloor(
            mark, rawPercent = 99, downloaded = 145L,
            state = DeviceDownloadState.DOWNLOADING,
        )
        assertEquals(99, mark.first)
    }

    @Test
    fun byteRestartResetsFloor() {
        val mark = monotonicPercentFloor(
            98 to 98L, rawPercent = 2, downloaded = 2L,
            state = DeviceDownloadState.DOWNLOADING,
        )
        assertEquals(2, mark.first)
    }

    @Test
    fun readyClearsFloorAndCapsStay() {
        assertEquals(
            0,
            monotonicPercentFloor(
                98 to 98L, rawPercent = 100, downloaded = 100L,
                state = DeviceDownloadState.READY,
            ).first,
        )
        assertEquals(
            99,
            rawDownloadPercent(100L, 100L, DeviceDownloadState.DOWNLOADING),
        )
        assertEquals(
            100,
            rawDownloadPercent(100L, 100L, DeviceDownloadState.READY),
        )
        assertNull(rawDownloadPercent(10L, 0L, DeviceDownloadState.DOWNLOADING))
    }

    @Test
    fun uiRowPaintsFloorPercentAndProgress() {
        // Raw 75/100 after total growth, floor 98 already shown.
        val r = row(
            state = DeviceDownloadState.DOWNLOADING, uri = null,
            downloaded = 75L, total = 100L, percentFloor = 98,
        )
        assertEquals(98, r.percent)
        assertTrue(r.progress >= 0.98f)
    }

    @Test
    fun notificationTextUsesFloorPercent() {
        val text = DownloadService.downloadNotificationText(
            downloaded = 75L, total = 100L, bytesPerSec = 0L,
            etaSeconds = null, percentOverride = 98,
        )
        assertTrue(text.contains("98%"))
    }
}
