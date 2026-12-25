package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.viewmodel.HomeFilter
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.homeFilterMatchesPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4740 lane3: Home duplicate sections / category routing, Live
 * filter heading + category labels. Pure decisions only; Profile
 * large-font layout is Paparazzi/golden territory (note in commit).
 */
class Apk4740HomeLiveProfileTest {

    @Test
    fun duplicateSectionsCollapseToApprovedOrder() {
        val rows = listOf(
            HomeSection(key = "season", title = "Complete series", type = "complete_season"),
            HomeSection(key = "top10", title = "Top 10 Today", type = null, sort = "trending"),
            HomeSection(key = "recent", title = "Recently added", type = null),
            HomeSection(key = "most_sources", title = "Most copies", type = null, sort = "trending"),
            HomeSection(key = "panel:series", title = "Series", type = null),
            HomeSection(key = "new_releases", title = "New releases", type = null, sort = "released"),
            HomeSection(key = "movie", title = "Movies", type = "movie"),
            HomeSection(key = "panel:movie", title = "Movies", type = null),
            HomeSection(key = "asian", title = "Asian Dramas", type = null, industry = "asian"),
            HomeSection(key = "korean", title = "Korean", type = null),
            HomeSection(key = "anime", title = "Anime", type = "anime"),
            HomeSection(key = "because", title = "Because you watch", type = null, relatedWorkId = 7),
            HomeSection(key = "networks", title = "Networks", type = null),
        )
        val ordered = homeV4OrderedSections(rows)
        assertEquals(
            listOf(
                "New Releases", "Trending Now", "Movies", "Popular Series",
                "Asian Dramas", "Anime", "Top 10 Today", "Because You Watched",
                "Networks",
            ),
            ordered.map { it.title },
        )
        // Canonical Series wins over the complete-season twin.
        assertEquals("panel:series", ordered.first { it.title == "Popular Series" }.key)
        assertTrue(homeV4IsTop10(rows[1]))
    }

    @Test
    fun seriesSeeAllRoutesToSeriesNotAll() {
        assertEquals(
            Triple("series", null, null),
            homeRailBrowseRoute(HomeSection(key = "panel:series", title = "Series", type = null)),
        )
        assertEquals(
            Triple("series", null, null),
            homeRailBrowseRoute(
                HomeSection(key = "season", title = "Complete series", type = "complete_season"),
            ),
        )
        assertEquals(
            Triple("movie", null, null),
            homeRailBrowseRoute(HomeSection(key = "panel:movie", title = "Movies", type = null)),
        )
        assertEquals(
            Triple(null, null, "asian"),
            homeRailBrowseRoute(HomeSection(key = "asian", title = "Asian Dramas", type = null)),
        )
    }

    @Test
    fun seriesFilterKeepsTvTypedRows() {
        fun post(type: String) = Post(id = 1, title = "T", cleanTitle = "T", contentType = type)
        assertTrue(homeFilterMatchesPost(post("tv"), HomeFilter.Series))
        assertTrue(homeFilterMatchesPost(post("complete_season"), HomeFilter.Series))
        assertFalse(homeFilterMatchesPost(post("movie"), HomeFilter.Series))
        assertTrue(homeFilterMatchesPost(post("film"), HomeFilter.Movies))
    }

    @Test
    fun liveHeadingNamesActiveFilter() {
        assertEquals(
            "All Channels · 759 channels",
            liveTvHeadingText(null, false, "", 759, 759),
        )
        assertEquals(
            "Live Sports · 12 of 759 channels",
            liveTvHeadingText("live_sports", false, "", 12, 759),
        )
        assertEquals(
            "My List · 3 of 759 channels",
            liveTvHeadingText(null, true, "", 3, 759),
        )
    }

    @Test
    fun liveCategoryOrderDedupesCaseAndTrims() {
        assertEquals(
            listOf("News", "sports", "kids"),
            liveTvCategoryOrder(listOf("sports", "News", "news ", " kids", "")),
        )
        assertEquals("Live Sports", categoryLabel("live_sports"))
    }
}
