package com.raddstream.app

import androidx.paging.PagingSource
import androidx.paging.testing.TestPager
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.network.models.PanelSection
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.repository.CATALOG_PAGING_CONFIG
import com.raddstream.app.repository.CatalogPageKey
import com.raddstream.app.repository.CatalogPagingSource
import com.raddstream.app.repository.V2BrowsePage
import com.raddstream.app.ui.screens.downloadsSummaryLabel
import com.raddstream.app.viewmodel.DownloadRow
import com.raddstream.app.viewmodel.DownloadRowSection
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.KeptItem
import com.raddstream.app.viewmodel.downloadRowIsDownloaded
import com.raddstream.app.viewmodel.downloadRowSection
import com.raddstream.app.viewmodel.downloadedRowCount
import com.raddstream.app.viewmodel.mergeDownloadRows
import com.raddstream.app.viewmodel.mergePanelFeed
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallLane20261229Test {

    private fun post(id: Int) = Post(
        id = id, title = "Title $id", cleanTitle = "Title $id",
        year = 2024, contentType = "movie",
    )

    @Test
    fun panelOwnedThenEmptyBackfillsBuiltIn() {
        val first = mergePanelFeed(
            listOf(
                HomeSection(
                    key = "movie", title = "Movies", type = "movie",
                    items = listOf(post(1)),
                ),
                HomeSection(
                    key = "recent", title = "Recently added", type = null,
                    items = listOf(post(2)),
                ),
            ),
            VipRemoteConfig(
                sections = listOf(
                    PanelSection(
                        key = "movie", title = "Movies",
                        items = listOf(post(7)),
                    ),
                ),
            ),
            dismissedBroadcastIds = emptySet(),
        ).first
        assertEquals(
            listOf("panel:movie", "recent"), first.map { it.key },
        )
        val second = mergePanelFeed(
            first,
            VipRemoteConfig(
                sections = listOf(
                    PanelSection(
                        key = "movie", title = "Movies",
                        items = emptyList(),
                    ),
                ),
            ),
            dismissedBroadcastIds = emptySet(),
        ).first
        assertTrue(second.any { it.key == "movie" && !it.panelManaged })
        assertTrue(second.first { it.key == "movie" }.items.isEmpty())
    }

    private fun device(
        id: String = "d1", handle: String = "h1",
        state: DeviceDownloadState = DeviceDownloadState.READY,
        bytes: Long = 100L,
    ) = DeviceDownload(
        id = id, title = "Show", printLabel = "720p", state = state,
        bytesDownloaded = bytes, bytesTotal = bytes,
        localUri = "content://downloads/$id",
        mimeType = "video/mp4", fileName = "$id.mp4",
        handle = handle, band = "720p",
        scope = DownloadScope(season = 1, episode = 1, postId = 42),
    )

    private fun keep(
        id: String = "k1", handle: String? = "h1",
        state: KeepState = KeepState.READY, bytes: Long = 200L,
    ) = KeptItem(
        id = id, title = "Show", printLabel = "720p",
        bytesDownloaded = bytes, bytesTotal = bytes, state = state,
        expiresAtMillis = null, streamHandle = handle,
        scope = DownloadScope(season = 1, episode = 1, postId = 42),
        band = "720p",
    )

    @Test
    fun bothEitherHalfDownloadedSectionCountBytesMax() {
        val row = DownloadRow.Both(
            device(state = DeviceDownloadState.FAILED, bytes = 100L),
            keep(bytes = 200L),
        )
        assertTrue(downloadRowIsDownloaded(row))
        assertEquals(DownloadRowSection.DOWNLOADED, downloadRowSection(row))
        assertEquals(1, downloadedRowCount(listOf(row)))
        // Summary counts larger half once: 200 bytes, not 100/300.
        val label = downloadsSummaryLabel(listOf(row))
        assertTrue(label!!.contains("1 download"))
        val row2 = DownloadRow.Both(
            device(bytes = 2_000_000L),
            keep(state = KeepState.FAILED, bytes = 500_000L),
        )
        assertTrue(downloadRowIsDownloaded(row2))
        assertTrue(
            downloadsSummaryLabel(listOf(row2))!!.contains("2 MB"),
        )
    }

    @Test
    fun exactHandleMergePreferredOverFallback() {
        // d1 exact-matches kExact and fallback-matches kBlank;
        // exact wins, blank stays its own row.
        val rows = mergeDownloadRows(
            listOf(device()),
            listOf(
                keep(id = "kBlank", handle = null),
                keep(id = "kExact", handle = "h1"),
            ),
        )
        val both = rows.filterIsInstance<DownloadRow.Both>()
        assertEquals(1, both.size)
        assertEquals("kExact", both.single().item.id)
        // Fallback device must not steal exact keep of later device.
        val rows2 = mergeDownloadRows(
            listOf(
                device(id = "dFallback", handle = ""),
                device(id = "dExact", handle = "h1"),
            ),
            listOf(keep(id = "kExact", handle = "h1")),
        )
        val both2 = rows2.filterIsInstance<DownloadRow.Both>()
        assertEquals(1, both2.size)
        assertEquals("dExact", both2.single().download.id)
    }

    @Test
    fun pagingCursorCycleStopsReloadRehands() = runTest {
        val pages = mapOf<String?, V2BrowsePage>(
            null to V2BrowsePage(
                posts = listOf(post(1)), nextCursor = "A",
                hasMore = true,
            ),
            "A" to V2BrowsePage(
                posts = listOf(post(2)), nextCursor = "B",
                hasMore = true,
            ),
            "B" to V2BrowsePage(
                posts = listOf(post(3)), nextCursor = "A",
                hasMore = true,
            ),
        )
        val source = CatalogPagingSource(
            loadV2 = { cursor, _ -> pages[cursor] },
            loadV1 = { _, _ -> error("v1 unused") },
        )
        val pager = TestPager(CATALOG_PAGING_CONFIG, source)
        val first = pager.refresh() as PagingSource.LoadResult.Page
        assertEquals(
            "A", (first.nextKey as CatalogPageKey.V2).cursor,
        )
        val second = pager.append() as PagingSource.LoadResult.Page
        assertEquals(
            "B", (second.nextKey as CatalogPageKey.V2).cursor,
        )
        val third = pager.append() as PagingSource.LoadResult.Page
        assertNull("A->B->A cycle stops", third.nextKey)
    }
}
