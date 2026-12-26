package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.ui.components.TileAudioBadges
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.effectiveAudioPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

/** Mega batch truth pins: future date, proven badge, Punjabi original, See-all route. */
class MegaBatchTruthTest {

    @Test
    fun comingSoonDateShowsFutureDate() {
        val post = PostDetail(id = 1, title = "Future", year = 2027, releaseDate = "2027-03-05")
        assertEquals("5 Mar 2027", comingSoonDateLabel(post))
        val bad = PostDetail(id = 2, title = "Bad", year = 2027, releaseDate = "2027-02-31")
        assertEquals("2027", comingSoonDateLabel(bad))
    }

    @Test
    fun badgeProvenAudioOnly() {
        assertTrue(TileAudioBadges.hasLanguageTruth(Post(id = 1, title = "T", originalLanguage = "Korean")))
        assertTrue(TileAudioBadges.hasLanguageTruth(Post(id = 2, title = "T", cardLanguage = "Hindi", hindiDubbed = true)))
        assertNull(TileAudioBadges.labelOrNull(Post(id = 3, title = "T", language = "Dual Audio")))
        assertEquals("Hindi", TileAudioBadges.labelOrNull(Post(id = 4, title = "T", language = "Hindi, English")))
    }

    @Test
    fun punjabiOriginalBeatsHindiDefaultExplicitWins() {
        assertEquals(
            "punjabi",
            effectiveAudioPick(listOf("Hindi"), listOf("Hindi", "Punjabi"), "Punjabi"),
        )
        assertEquals(
            "hindi",
            effectiveAudioPick(listOf("Hindi"), listOf("Hindi", "Punjabi"), "Punjabi", explicitPick = "Hindi"),
        )
    }

    @Test
    fun seeAllKeepsRailTypeAndSort() {
        val route = homeRailBrowseRoute(
            HomeSection(key = "movie", title = "Movies", type = "movie", sort = "rating"),
        )
        assertEquals(Triple("movie", "rating", null), route)
        val top = homeRailBrowseRoute(
            HomeSection(key = "top10", title = "Top 10", type = "series", sort = "rating"),
        )
        assertEquals(Triple("series", "rating", null), top)
    }
}
