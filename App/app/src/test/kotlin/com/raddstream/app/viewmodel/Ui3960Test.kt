package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.navigation.shouldPopPlayerBack
import com.raddstream.app.ui.screens.wifiOnlyDownloadsSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3960 UI flaws: settings wording, anime filter, back guard, storage. */
class Ui3960Test {

    @Test
    fun `wifi only subtitle matches switch`() {
        assertTrue(wifiOnlyDownloadsSubtitle(on = true).startsWith("On:"))
        assertTrue(wifiOnlyDownloadsSubtitle(on = false).startsWith("Off:"))
    }

    @Test
    fun `animated us film is not anime, japanese animated is`() {
        val ralph = Post(
            id = 1, title = "Wreck-It Ralph", contentType = "movie",
            isAnimated = true, country = "United States", language = "English",
        )
        val cells = Post(
            id = 2, title = "Cells at Work", contentType = "series",
            isAnimated = true, country = "Japan", language = "Japanese",
        )
        val unknown = Post(
            id = 3, title = "Unknown Anime", contentType = "series", isAnimated = true,
        )
        assertFalse(isAnimePost(ralph))
        assertTrue(isAnimePost(cells))
        assertTrue(isAnimePost(unknown))
        // Non-anime animated film belongs under Movies, not Anime.
        val rows = listOf(ralph, cells)
        assertEquals(
            listOf(1),
            filterSearchFilters(rows, SearchFilters(type = "movie")).map { it.id },
        )
        assertEquals(
            listOf(2),
            filterSearchFilters(rows, SearchFilters(type = "anime")).map { it.id },
        )
        assertEquals(emptyList<Int>(), filterSearchFilters(rows, SearchFilters(type = "series")).map { it.id })
    }

    @Test
    fun `player back pops only while player is current`() {
        assertTrue(shouldPopPlayerBack("player/{streamId}/{title}?audio={audio}"))
        assertFalse(shouldPopPlayerBack("detail/{postId}"))
        assertFalse(shouldPopPlayerBack(null))
    }

    @Test
    fun `storage delete reread ladder covers unlink lag`() {
        assertTrue(STORAGE_DELETE_REREAD_DELAYS_MS.size >= 3)
        assertTrue(STORAGE_DELETE_REREAD_DELAYS_MS.sum() >= 5_000L)
    }
}
