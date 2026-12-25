package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.Post
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.components.heroHeightDp
import com.raddstream.app.ui.components.heroSlideKey
import com.raddstream.app.ui.components.posterCandidateUrls
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.kidsPlayerEntryAllowed
import com.raddstream.app.ui.navigation.kidsRouteAllowed
import com.raddstream.app.ui.screens.liveTvRailOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit Kids/UI lane: pure pins for each fix in the batch. */
class AuditKidsUiTest {

    private fun post(id: Int, title: String, type: String = "movie") = Post(
        id = id, title = title, cleanTitle = title, contentType = type,
        year = 2024, releaseCount = id,
    )

    @Test
    fun searchExactTitleFirstAcrossRailsAndSorts() {
        val rows = listOf(
            post(9, "Frozen Planet", "movie"),
            post(8, "Frozen", "series"),
            post(7, "The Frozen Ground", "movie"),
        )
        val groups = groupSearchResults(rows, SearchSort.NEWEST, query = "frozen")
        // Exact series leads the whole page, not buried under Movies.
        assertEquals("Series", groups.first().label)
        assertEquals("Frozen", groups.first().items.first().displayTitle)
        assertEquals(0, searchExactRank(rows[1], "Frozen"))
        assertEquals(1, searchExactRank(rows[0], "frozen"))
        assertEquals(4, searchExactRank(rows[0], ""))
    }

    @Test
    fun kidsRouteGateDeniesAdultSubroutes() {
        assertTrue(kidsRouteAllowed(Screen.Home.route))
        assertTrue(kidsRouteAllowed(Screen.Detail.route))
        assertTrue(kidsRouteAllowed(Screen.Settings.route))
        for (route in listOf(
            Screen.LiveTv.route, Screen.MyList.route, Screen.Downloads.route,
            Screen.LocalFiles.route, Screen.PlayerLocal.route, Screen.Embed.route,
            Screen.WatchHistory.route, Screen.Profile.route, Screen.Setup.route,
            Screen.Dashboard.route, Screen.VipUpgrade.route, "brand_new_route",
            null,
        )) {
            assertFalse("$route", kidsRouteAllowed(route))
        }
        // Stream deep link entry (previous = Home / nothing) never plays.
        assertFalse(kidsPlayerEntryAllowed(Screen.Home.route))
        assertFalse(kidsPlayerEntryAllowed(null))
        assertTrue(kidsPlayerEntryAllowed(Screen.Detail.route))
        assertTrue(kidsPlayerEntryAllowed(Screen.DetailSeason.route))
    }

    @Test
    fun heroGeometryIsSixteenNineAndHeightCapped() {
        // 360dp phone: 16:9 = 202.5, floored to 220 for the overlay.
        assertEquals(372f, heroHeightDp(360, 800), 0.01f) // approved mockup merged glass chrome + tall hero
        // 600dp wide: approved mockup tall-hero cap.
        assertEquals(430f, heroHeightDp(600, 1000), 0.01f)
        // Landscape: never more than 55% of height.
        assertEquals(198f, heroHeightDp(800, 360), 0.01f) // 55% of 360
    }

    @Test
    fun heroSlideKeyUsesWorkIdentityNotSharedRowId() {
        val a = Post(id = 0, title = "Alpha", year = 2024, workRef = "work:a")
        val b = Post(id = 0, title = "Beta", year = 2024, workRef = "work:b")
        assertTrue(heroSlideKey(a) != heroSlideKey(b))
        val c = Post(id = 0, title = "Alpha", year = 2020)
        val d = Post(id = 0, title = "Alpha", year = 2024)
        assertTrue(heroSlideKey(c) != heroSlideKey(d))
    }

    @Test
    fun posterCandidatesCappedAndCleaned() {
        val p = Post(
            id = 1, title = "T",
            posterUrl = "https://img.example/poster.jpg",
            backdropUrls = (1..8).joinToString(",", "[", "]") { "\"https://img.example/b$it.jpg\"" },
        )
        val urls = posterCandidateUrls(p)
        assertEquals(4, urls.size)
        assertEquals("https://img.example/poster.jpg", urls.first())
    }

    private fun option(band: String) = QualityOption(
        band = band, title = band, streamId = "h-$band",
        playUrl = "http://example.invalid/$band", sizeBytes = null,
        backupHandles = emptyList(), playsHere = true, resumable = true,
        copies = 1, isProviderPage = false, streamCategory = null,
    )

    private fun ladder() = LadderForScope(
        options = listOf(option("1080p"), option("720p"), option("480p")),
        autoBand = "1080p", downloadOnlyBands = emptyList(),
    )

    @Test
    fun qualityStarMarksCurrentPickInBrowseAndDownload() {
        val browse = sheetRowsFor(
            ladder(), QualitySheetMode.BROWSE,
            premiumAccess = true, freeQualityCap = "720p", selectedBand = "480p",
        )
        assertEquals(listOf("480p"), browse.filter { it.isRecommended }.map { it.band })
        val download = sheetRowsFor(
            ladder(), QualitySheetMode.DOWNLOAD,
            premiumAccess = true, freeQualityCap = "720p", selectedBand = "480p",
        )
        assertEquals(listOf("auto"), download.filter { it.isRecommended }.map { it.band }) // Auto = picked 480p copy
    }

    @Test
    fun reportHandleIsAttemptedBand() {
        assertEquals("h-480p", reportHandleFor(ladder(), "480p"))
        // Auto reports the instant-start rung Play would use (480p default).
        assertEquals("h-480p", reportHandleFor(ladder(), LadderForScope.AUTO))
        assertEquals(null, reportHandleFor(ladder(), "2160p"))
    }

    private fun channel(id: Int) = LiveTvChannel(
        id = id, name = "Ch$id", category = "news", country = "PK",
        language = "urdu", logoUrl = "https://x/$id.png", streamId = "s$id",
    )

    @Test
    fun liveOrderFavouritesFirstDeadLast() {
        val channels = (1..5).map(::channel)
        val order = liveTvVisibleOrder(channels, setOf(4), setOf(4, 2))
        // Alive rest, then dead favourite, then dead rest.
        assertEquals(listOf(1, 3, 5, 4, 2), order.map { it.id })
        val rail = liveTvRailOrder(channels, setOf(4), seed = 1L, limit = 5, deadChannelIds = setOf(4))
        assertTrue(rail.last().id == 4)
        assertEquals(5, rail.size)
    }
}
