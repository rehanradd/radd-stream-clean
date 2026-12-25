package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.continueCardHeightDp
import com.raddstream.app.viewmodel.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Profile large-font + Home categories lane (25 Dec 2026, items
 * 10/11/16/17/19): distinct real category art, label/rank fit at
 * font 2.0, Continue only with a real thumb, New Releases slot
 * above Continue, language badge top-right, compact Me/Settings.
 */
class ProfileHomeCategoriesLaneTest {

    private fun source(path: String): String =
        listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
            .first { it.exists() }.readText()

    @Test
    fun categoryArtDistinctByPosterUrlAndMatchesPakistanAction() {
        val shared = "https://x/shared.jpg"
        val pool = listOf(
            Post(id = 1, title = "Punjabi One", language = "Punjabi", posterUrl = shared),
            // Same poster file on a Hindi row: must not wear Hindi too.
            Post(id = 2, title = "Hindi Twin", language = "Hindi", posterUrl = shared),
            Post(id = 3, title = "Hindi Real", language = "Hindi", posterUrl = "https://x/h.jpg"),
            // Pakistan by country wire, no industry field.
            Post(id = 4, title = "PK Drama", country = "PK", posterUrl = "https://x/pk.jpg"),
            Post(id = 5, title = "Boom", genres = "Action, Drama", posterUrl = "https://x/a.jpg"),
            // Substring is not the genre.
            Post(id = 6, title = "Fake", genres = "Faction", posterUrl = "https://x/f.jpg"),
        )
        val art = homeCategoryArtPosts(pool, HomeV4Categories)
        assertEquals(1, art["Punjabi"]?.id)
        assertEquals(3, art["Hindi"]?.id)
        assertEquals(4, art["Pakistan"]?.id)
        assertEquals(5, art["Action"]?.id)
        assertNull(art["All"])
        val urls = art.values.filterNotNull().map { it.posterUrl }
        assertEquals(urls.size, urls.distinct().size)
    }

    @Test
    fun categoryLabelAndCardFitLargeFont() {
        assertEquals(9f, homeCategoryLabelSp("Pakistan", 1f), 0.01f)
        // Effective painted size stays near the 1.0x look at 2.0x.
        val at2 = homeCategoryLabelSp("Pakistan", 2f)
        assertTrue(at2 * 2f <= 11f)
        assertTrue(homeCategoryLabelSp("Urdu", 1.3f) < 10f)
        assertEquals(92, homeCategoryCardHeightDp(1f))
        assertEquals(104, homeCategoryCardHeightDp(2f))
    }

    @Test
    fun top10RankFitsSlotAndLargeFont() {
        assertEquals(64f, homeTop10RankSp(1, 1f), 0.01f)
        // "10" fits the 39dp slot before its poster, never reads as 1.
        assertTrue(homeTop10RankSp(10, 1f) <= 40f)
        assertTrue(homeTop10RankSp(1, 2f) < homeTop10RankSp(1, 1f))
        // Rank paints only on the Top 10 rail.
        val top10 = HomeSection(key = "top10", title = "Top 10 Today", type = null, items = emptyList())
        val trending = HomeSection(key = "trending", title = "Trending Now", type = null, items = emptyList())
        assertTrue(homeV4IsTop10(top10))
        assertFalse(homeV4IsTop10(trending))
    }

    @Test
    fun newReleasesSlotAboveContinueAndTrending() {
        val new = HomeSection(key = "new_releases", title = "New Releases", type = null, items = emptyList())
        val trending = HomeSection(key = "trending", title = "Trending Now", type = null, items = emptyList())
        assertTrue(homeV4SectionSlot(new) < homeV4SectionSlot(trending))
        // Head rails (slot <= 25) paint before Continue Watching in
        // HomeContent; pin the source order so it cannot regress.
        val src = source("app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt")
        val categories = src.indexOf("item(key = \"categories\")")
        val head = src.indexOf("headRows.forEachIndexed")
        val cont = src.indexOf("item(key = \"continueWatching\")")
        assertTrue(categories in 0 until head)
        assertTrue(head in 0 until cont)
    }

    @Test
    fun continueOnlyWithRealThumbAndHeightGrows() {
        assertFalse(homeContinueHasRealThumb(Post(id = 1, title = "Blank")))
        assertFalse(homeContinueHasRealThumb(Post(id = 2, title = "Blank", posterUrl = "  ")))
        assertTrue(
            homeContinueHasRealThumb(
                Post(id = 3, title = "Real", posterUrl = "https://x/p.jpg"),
            ),
        )
        assertEquals(94, continueCardHeightDp(1f))
        assertTrue(continueCardHeightDp(1.3f) > 94)
        assertTrue(continueCardHeightDp(2f) > continueCardHeightDp(1.3f))
    }

    @Test
    fun languageBadgeTopRightAndProfileCompact() {
        val poster = source("app/src/main/kotlin/com/raddstream/app/ui/components/PosterCard.kt")
        // Last occurrence: the first is the spoken-sentence builder,
        // the painted badge block is the later one.
        val badge = poster.substringAfterLast("if (languageBadgeShown) {")
            .substringBefore("if (gridStyle)")
        assertTrue(badge.contains("Alignment.TopEnd"))
        assertFalse(badge.contains("Alignment.TopStart"))

        val profile = source("app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt")
        // Tiles no longer oversized; Browse scrolls clear of pinned bar.
        assertTrue(profile.contains("heightIn(min = 68.dp)"))
        assertFalse(profile.contains("heightIn(min = 84.dp)"))
        assertTrue(profile.contains("RaddTokens.Space.BottomClearance"))
        assertEquals(15f, settingsRowTitleStyle.fontSize.value, 0.01f)
    }
}
