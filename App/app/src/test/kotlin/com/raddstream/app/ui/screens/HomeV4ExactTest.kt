package com.raddstream.app.ui.screens

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.heroHeightDp
import com.raddstream.app.ui.components.heroStripMetaLine
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.HomeFilter
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Home v4 exact mockup (720px = 360dp): header, tabs, categories,
 * section order/titles, poster width, hero strip meta. Real data
 * replaces mockup placeholders; structure/scale stay mockup-exact.
 */
@RunWith(RobolectricTestRunner::class)
class HomeV4ExactTest {

    @get:Rule
    val compose = createComposeRule()

    private fun post(id: Int, title: String, type: String = "movie"): Post {
        // 3487: hero rows need real art - fake network art fails
        // offline and drops slides (poster fill + backdrop), leaving
        // one slide and no heroNextPeek. Each fixture title carries
        // its own bundled poster + backdrop pair, decoded offline.
        // Tree proof (CI 51689631404): the 3831 pair dropped as
        // failed/placeholder art, leaving one slide and no peek;
        // the 3907 pair survived. Hero titles share that pair.
        val art = listOf("3907", "3907", "3507", "6340")[(id - 1).coerceIn(0, 3)]
        return Post(
        id = id, title = title, cleanTitle = title, year = 2025,
        contentType = type,
        posterUrl = "file:///android_asset/bundled_posters/p$art.webp",
        backdropUrls = "file:///android_asset/bundled_posters/b$art.webp",
        imdbRating = "8.4", genres = "Action", industry = "Bollywood",
        language = "Hindi",
        )
    }

    @Test
    fun mockupTabsOrderAndSwipe() {
        assertEquals(
            listOf("Trending", "Movies", "Series", "Asian", "Anime"),
            HomeV4Tabs.map { homeV4TabLabel(it) },
        )
        // Swipe left = next, right = previous, Asian before Anime.
        assertEquals(HomeFilter.Movies, homeTabSwipeTarget(HomeFilter.All, -140f, 10f, 0f, 0f))
        assertEquals(HomeFilter.Asian, homeTabSwipeTarget(HomeFilter.Series, -140f, 10f, 0f, 0f))
        assertEquals(HomeFilter.Anime, homeTabSwipeTarget(HomeFilter.Asian, -140f, 10f, 0f, 0f))
        assertEquals(HomeFilter.Series, homeTabSwipeTarget(HomeFilter.Asian, 140f, 10f, 0f, 0f))
        assertEquals(HomeFilter.Anime, homeTabSwipeTarget(HomeFilter.Anime, -140f, 10f, 0f, 0f))
        // Rail consuming the drag wins; vertical never changes tab.
        assertEquals(HomeFilter.All, homeTabSwipeTarget(HomeFilter.All, -300f, 10f, -280f, 0f))
        assertEquals(HomeFilter.All, homeTabSwipeTarget(HomeFilter.All, -140f, 300f, 0f, -100f))
    }

    @Test
    fun mockupCategoriesOrder() {
        assertEquals(
            listOf("All", "Punjabi", "Hindi", "Urdu", "Pakistan", "Action"),
            HomeV4Categories.map { it.label },
        )
    }

    @Test
    fun mockupSectionOrderAndTitles() {
        val rows = listOf(
            HomeSection(key = "series", title = "Series", type = "series"),
            HomeSection(key = "because", title = "Because you watch", type = null, relatedWorkId = 7),
            HomeSection(key = "movie", title = "Movies", type = "movie"),
            HomeSection(key = "most_sources", title = "Most copies", type = null, sort = "trending"),
            HomeSection(key = "anime", title = "Anime", type = "anime"),
            HomeSection(key = "new_releases", title = "New releases", type = null, sort = "released"),
            HomeSection(key = "top10", title = "Top 10", type = null),
            HomeSection(key = "korean", title = "Korean", type = null),
            HomeSection(key = "recent", title = "Recently added", type = null),
        )
        assertEquals(
            listOf(
                "New Releases", "Trending Now", "Recently added", "Movies",
                "Popular Series", "Asian Dramas", "Anime", "Top 10 Today",
                "Because You Watched",
            ),
            homeV4OrderedSections(rows).map { it.title },
        )
        assertTrue(homeV4IsTop10(rows[6]))
        assertFalse(homeV4IsTop10(rows[2]))
    }

    @Test
    fun mockupScale() {
        assertEquals(98, homeV4PosterWidthDp(360))
        assertEquals(203f, heroHeightDp(360, 800), 0.01f)
    }

    @Test
    fun heroStripMetaHasNoRating() {
        val meta = heroStripMetaLine(post(1, "Pushpa 2"))
        assertTrue(meta.contains("2025"))
        assertFalse(meta.contains("8.4"))
        assertFalse(meta.contains("★"))
    }

    @Test
    fun headerTabsCategoriesPaint() {
        // Test isolation: HomeContent remembers the language chip in
        // home_filter prefs (owner rule); an earlier test class
        // clicking Anime left filter=Anime persisted, so this
        // fixture's movie hero pool filtered to empty and
        // heroNextPeek never composed. Start from All.
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("home_filter", Context.MODE_PRIVATE)
            .edit().clear().commit()
        // Frozen clock: waitForIdle auto-advance jumps past the hero
        // art 4s loading deadline while Coil decode is still in
        // flight, dropping slides and the peek (flaky CI). The
        // deadline has its own test; here paint is judged.
        compose.mainClock.autoAdvance = false
        var premium = false
        var live = false
        compose.setContent {
            RaddStreamTheme {
                HomeContent(
                    state = HomeUiState(
                        sections = listOf(
                            HomeSection(
                                key = "hero", title = "Hero",
                                type = null, sort = "trending",
                                // Three hero titles like a real dealt
                                // hero: one slide dropping on art
                                // failure must not leave a single
                                // slide with no peek to pin.
                            items = listOf(
                                post(1, "Dhurandhar"), post(2, "Sikandar"),
                                post(5, "War 2"),
                            ),
                            ),
                            HomeSection(
                                key = "new_releases", title = "New releases",
                                type = null, sort = "released",
                                items = listOf(post(3, "Jawan"), post(4, "Pathaan")),
                            ),
                        ),
                    ),
                    heroAutoplay = false,
                    onPremiumClick = { premium = true },
                    onLiveTvClick = { live = true },
                )
            }
        }
        // Peek first: clicking header/chips scrolls the lazy feed
        // and the hero item leaves the composed viewport.
        compose.onNodeWithTag("heroNextPeek", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(HomeLogoTag).assertIsDisplayed()
        compose.onNodeWithText("R").assertIsDisplayed()
        compose.onNodeWithText("Search").assertIsDisplayed()
        compose.onNodeWithTag("homePremiumCrown").assertIsDisplayed().performClick()
        assertTrue(premium)
        listOf("Trending", "Movies", "Series", "Asian", "Anime", "Live TV").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithTag("filterChip_LiveTv").performClick()
        assertTrue(live)
        compose.onNodeWithText("Categories").assertExists()
        listOf("All", "Punjabi", "Hindi", "Urdu", "Pakistan", "Action").forEach {
            compose.onNodeWithTag("homeCategory_$it").assertExists()
        }
        compose.onNode(hasTestTag("homeFeed")).performScrollToNode(hasText("New Releases"))
        compose.onNodeWithText("New Releases").assertExists()
        compose.onNodeWithText("WATCH NOW").assertDoesNotExist()
    }
}
