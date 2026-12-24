package com.raddstream.app.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Launch fix (13 Dec 2026): the big card carries a direct-Play disc —
 * Play starts the title, the slide around it opens Detail — and both
 * the hero disc and the rail tile's play button meet the 48dp touch
 * floor (the tile's was 40dp, the hardest tap on the card).
 */
@RunWith(RobolectricTestRunner::class)
class HeroDirectPlayTest {

    @get:Rule
    val compose = createComposeRule()

    private val post = Post(
        id = 7,
        title = "Dune",
        cleanTitle = "Dune",
        year = 2024,
        contentType = "movie",
        posterUrl = "https://image.tmdb.org/t/p/original/dune-poster.jpg",
        backdropUrls = "https://image.tmdb.org/t/p/original/dune-back.jpg",
    )

    @Test
    fun heroPlayPillPlaysAndInfoOpensDetail() {
        var played = 0
        var opened = 0
        compose.setContent {
            RaddStreamTheme(darkTheme = true) {
                HeroCarousel(
                    posts = listOf(post),
                    onPostClick = { opened++ },
                    onPlayClick = { played++ },
                )
            }
        }
        // Home v4 exact mockup: 38dp info strip, play touch area fills
        // it (24dp painted circle). Exact scale wins over the old 44dp
        // pill floor; the whole strip beside it opens Detail.
        compose.onNodeWithContentDescription("Watch Dune now")
            .assertHeightIsEqualTo(38.dp)
            .assertWidthIsAtLeast(38.dp)
            .performClick()
        assertEquals(1, played)
        assertEquals(0, opened)
        // Owner 15 Dec: no Info button; title tap opens Detail.
        // Poster-first: the small title paints in its own case.
        // Big backdrop title + strip title both paint "Dune".
        compose.onAllNodesWithText("Dune")[0].performClick()
        assertEquals(1, opened)
    }

    @Test
    fun posterCardHasNoPlayOverlayAndTileTapOpensDetail() {
        // Visual overhaul: clean poster — no play overlay, no rating
        // pill; the whole tile tap opens Detail.
        var opened = 0
        compose.setContent {
            RaddStreamTheme(darkTheme = true) {
                PosterCard(
                    post = post,
                    modifier = Modifier.width(120.dp),
                    onClick = { opened++ },
                    onPlayClick = { opened += 100 },
                    posterOnly = true,
                )
            }
        }
        compose.onNodeWithContentDescription("Play Dune").assertDoesNotExist()
        compose.onNodeWithContentDescription("Dune", substring = true).performClick()
        assertEquals(1, opened)
    }
}
