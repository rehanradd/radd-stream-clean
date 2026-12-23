package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.SeasonGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Detail redesign (Nov 2026): the season sub-page is plain numbered
 * tiles. The screen itself needs the shared DetailViewModel, which
 * tests never construct — so this file renders the tile and pack-row
 * pieces the page is made of: the grid renders, a dimmed tile's tap
 * reaches the handler (the screen answers "no working copy"), a
 * playable tile plays, and the pack row says what it is and offers
 * its own Play.
 */
@RunWith(RobolectricTestRunner::class)
class SeasonScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun tileRow(onClick: (Int) -> Unit = {}) {
        compose.setContent {
            RaddStreamTheme {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpisodeTile(
                        tile = SeasonTile(number = 1, playable = true, watched = true, isNext = false),
                        onClick = { onClick(1) },
                        modifier = Modifier.weight(1f),
                    )
                    EpisodeTile(
                        tile = SeasonTile(number = 2, playable = true, watched = false, isNext = true),
                        onClick = { onClick(2) },
                        modifier = Modifier.weight(1f),
                    )
                    EpisodeTile(
                        tile = SeasonTile(number = 3, playable = false, watched = false, isNext = false),
                        onClick = { onClick(3) },
                        modifier = Modifier.weight(1f),
                    )
                    EpisodeTile(
                        tile = SeasonTile(number = 4, playable = true, watched = false, isNext = false),
                        onClick = { onClick(4) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    private fun packPrint() = RankedPrint(
        releaseId = 1,
        rawTitle = "Complete season",
        descriptor = ReleaseLabelParsing.describe(releaseTitle = "A Show S01 Complete", quality = "1080p"),
        languages = emptyList(),
        sizeBytes = null,
        coverage = CoverageType.SEASON_PACK,
        season = null,
        episodeFrom = null,
        episodeTo = null,
        links = listOf(
            RankedLink(
                streamId = "h-1",
                linkId = null,
                health = LinkState.ACTIVE,
                ephemeral = false,
                resumable = true,
                playUrl = "http://127.0.0.1:8080/api/v1/stream?id=h-1",
                label = "Standard",
                kind = "direct",
                playability = Playability.BOTH,
                score = 100,
            ),
        ),
    )

    @Test
    fun tilesRenderWithTheirNumbers() {
        // Speech (23 Dec 2026): each tile is one plain stop —
        // episode plus its true state — and the painted number
        // inside it is silent, so nothing is heard twice. The
        // numbers still paint (the Paparazzi golden pins that);
        // they are just not separate TalkBack stops.
        tileRow()
        compose.onNodeWithContentDescription("Episode 1, watched").assertIsDisplayed()
        compose.onNodeWithContentDescription("Episode 2, next to watch").assertIsDisplayed()
        compose.onNodeWithContentDescription("Episode 3, not available").assertIsDisplayed()
        compose.onNodeWithContentDescription("Episode 4").assertIsDisplayed()
        for (number in listOf("1", "2", "3", "4")) {
            assertTrue(
                "painted $number silent",
                compose.onAllNodesWithText(number).fetchSemanticsNodes().isEmpty(),
            )
        }
        // "Play" is the tap truth only where the tile can play;
        // the dimmed tile stays enabled (its tap explains) and
        // promises no Play.
        assertEquals(
            "Play",
            compose.onNodeWithContentDescription("Episode 2, next to watch")
                .fetchSemanticsNode().config[SemanticsActions.OnClick].label,
        )
        val dimmed = compose.onNodeWithContentDescription("Episode 3, not available")
        dimmed.assertIsEnabled()
        assertNull(
            dimmed.fetchSemanticsNode().config[SemanticsActions.OnClick].label,
        )
    }

    @Test
    fun dimmedTileTapReachesTheHandler() {
        // 2-button detail (Nov 2026): a dimmed tile is tappable now —
        // the tap reaches the handler, and the season screen answers
        // "Episode 3 has no working copy" instead of doing nothing.
        // The tile itself only owns the tap; the message lives in the
        // ViewModel's onUnplayableEpisodeTapped.
        var tapped: Int? = null
        tileRow(onClick = { tapped = it })
        compose.onNodeWithContentDescription("Episode 3, not available").performClick()
        assertEquals(3, tapped)
    }

    @Test
    fun playableTileTapPlaysThatEpisode() {
        var played: Int? = null
        tileRow(onClick = { played = it })
        compose.onNodeWithContentDescription("Episode 2, next to watch").performClick()
        assertEquals(2, played)
    }

    @Test
    fun packRowSaysItIsOneFileAndOffersPlay() {
        var played = false
        var kept = false
        val season = SeasonGroup(
            number = 1,
            episodes = emptyList(),
            packedPrints = listOf(packPrint()),
            packOnly = true,
        )
        compose.setContent {
            RaddStreamTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    SeasonPackRow(
                        season = season,
                        onPlay = { played = true },
                        onKeep = { kept = true },
                    )
                }
            }
        }
        // Speech (23 Dec 2026): the card is one plain stop —
        // season, count and one-file truth once — and Play and
        // Download are separate distinct stops naming the
        // season and the one file. The painted texts still
        // paint (the Paparazzi golden pins that); they are
        // just not separate TalkBack stops.
        compose.onNodeWithContentDescription(
            "Season 1, Full season, offered as one file, " +
                "playing it starts the whole season",
        ).assertIsDisplayed()
        for (painted in listOf(
            "Season 1 — Full season",
            "This season is offered as one file — playing it starts the whole season.",
            "Play season",
            "Download",
        )) {
            assertTrue(
                "painted $painted silent",
                compose.onAllNodesWithText(painted).fetchSemanticsNodes().isEmpty(),
            )
        }
        compose.onNodeWithContentDescription("Play Season 1, one file")
            .assertIsEnabled()
            .performClick()
        assertEquals(true, played)
        compose.onNodeWithContentDescription("Download Season 1, one file")
            .assertIsEnabled()
            .performClick()
        assertEquals(true, kept)
    }

    @Test
    fun unplayableTilesNoteExplainsDimmedTiles() {
        // Audit Detail #10 (Nov 2026): a dimmed tile looks like a bug
        // until the screen says why — the note renders under the grid
        // whenever some tile has no playable copy.
        compose.setContent {
            RaddStreamTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    UnplayableTilesNote()
                }
            }
        }
        compose.onNodeWithText("Dimmed episodes aren't available yet.").assertIsDisplayed()
    }

    @Test
    fun seasonHeaderArtPrefersSeasonArtworkThenBackdropThenPoster() {
        // Lane 9: season_artwork was built but never painted.
        assertEquals("s.jpg", seasonHeaderArt("s.jpg", "b.jpg", "p.jpg"))
        assertEquals("b.jpg", seasonHeaderArt(null, "b.jpg", "p.jpg"))
        assertEquals("p.jpg", seasonHeaderArt(" ", null, "p.jpg"))
        assertNull(seasonHeaderArt(null, null, null))
    }
}
