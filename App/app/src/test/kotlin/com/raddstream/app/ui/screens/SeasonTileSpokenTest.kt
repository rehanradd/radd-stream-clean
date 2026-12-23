package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Season tile speech (23 Dec 2026): TalkBack order on the season
 * page is the header art (silent), the Play/Download season
 * buttons, the season chips, the legend, then each numbered
 * tile in number order. The tile built its spoken name but
 * never attached it, so only the painted number spoke — the
 * jade next fill, the watched tick and the dimmed
 * not-available state were silent, and the old name ladder hid
 * watched behind next and behind not-available. Now the tile
 * is one plain stop speaking the shared episode-state sentence
 * ([episodeStateSpokenLabel] — the same helper Detail's episode
 * row starts from, so the two pages cannot drift), with "Play"
 * as the tap words only where it can play. A dimmed tile stays
 * tappable so its tap can explain, so it is never spoken as
 * disabled and never promises Play. The painted number and
 * tick are silent. No audio, subtitle, quality or download
 * words ride on the tile — it paints none and invents none;
 * those stay distinct stops on Detail's row. Painting —
 * aspect, shape, dimming, jade fill, tick — is unchanged.
 */
class SeasonTileSpokenTest {

    @Test
    fun `tile one plain stop every true fact speaks`() {
        assertEquals(
            "Episode 4",
            episodeStateSpokenLabel(4, playable = true, isWatched = false, isNext = false),
        )
        assertEquals(
            "Episode 2, next to watch",
            episodeStateSpokenLabel(2, playable = true, isWatched = false, isNext = true),
        )
        assertEquals(
            "Episode 1, watched",
            episodeStateSpokenLabel(1, playable = true, isWatched = true, isNext = false),
        )
        // Tick and jade fill are separate painted facts: both
        // speak, neither hides the other (the old ladder hid
        // watched behind next).
        assertEquals(
            "Episode 2, watched, next to watch",
            episodeStateSpokenLabel(2, playable = true, isWatched = true, isNext = true),
        )
        assertEquals(
            "Episode 3, not available",
            episodeStateSpokenLabel(3, playable = false, isWatched = false, isNext = false),
        )
        // Not-available hides nothing either (the old ladder
        // hid watched behind it).
        assertEquals(
            "Episode 3, not available, watched",
            episodeStateSpokenLabel(3, playable = false, isWatched = true, isNext = false),
        )
        assertEquals(
            "Episode 3, not available, watched, next to watch",
            episodeStateSpokenLabel(3, playable = false, isWatched = true, isNext = true),
        )
    }

    @Test
    fun `detail row and season tile share one state sentence`() {
        // No drift: with no sub-line and no quality fact, the
        // Detail row speaks exactly the tile's sentence, for
        // every state combination.
        for (playable in listOf(true, false)) {
            for (watched in listOf(true, false)) {
                for (next in listOf(true, false)) {
                    assertEquals(
                        episodeStateSpokenLabel(7, playable, watched, next),
                        episodeRowSpokenLabel(
                            episodeNumber = 7,
                            playable = playable,
                            isWatched = watched,
                            isNext = next,
                            subLine = null,
                            qualityLabel = null,
                            qualityIsAction = false,
                        ),
                    )
                }
            }
        }
        // The row only ever adds to the shared sentence: its
        // audio/subtitle sub-line once, after the state.
        assertEquals(
            "Episode 7, watched, Hindi audio, English subtitles",
            episodeRowSpokenLabel(
                episodeNumber = 7,
                playable = true,
                isWatched = true,
                isNext = false,
                subLine = "Hindi audio · English subtitles",
                qualityLabel = null,
                qualityIsAction = false,
            ),
        )
    }

    @Test
    fun `tile order painted silent painting unchanged`() {
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()

        // The shared helper is defined once, and Detail's row
        // label is built from it — one sentence, no drift.
        assertEquals(
            "helper defined once",
            1,
            detail.split("internal fun episodeStateSpokenLabel(").size - 1,
        )
        val rowLabel = detail
            .substringAfter("internal fun episodeRowSpokenLabel(")
            .substringBefore("/**\n * Episode quality chip speech")
        assertTrue(
            "detail row built from shared helper",
            "episodeStateSpokenLabel(" in rowLabel,
        )

        // TalkBack order on the page: header art first (silent),
        // then the tiles in number order.
        val artAt = season.indexOf("seasonHeaderArt(")
        val tileSiteAt = season.indexOf("EpisodeTile(\n                                    tile = tile,")
        assertTrue("header art before tiles", artAt in 0 until tileSiteAt)
        assertTrue(
            "header art silent",
            "contentDescription = null,\n                                modifier = Modifier\n                                    .fillMaxWidth()\n                                    .aspectRatio(CardGeometry.SEASON_ART_ASPECT)" in season,
        )

        val tile = season
            .substringAfter("@Composable\ninternal fun EpisodeTile(")
            .substringBefore("/**\n * 2-button detail (Nov 2026): the \"Download an episode\" sheet")
        assertTrue("tile slice found", tile.isNotEmpty())

        // One plain stop from the shared helper; the old
        // unattached name and its state ladder are gone.
        assertTrue(
            "shared helper at tile",
            "val description = episodeStateSpokenLabel(" in tile,
        )
        assertTrue(
            "tile carries name",
            ".semantics { contentDescription = description }" in tile,
        )
        assertFalse(
            "no old state ladder",
            "!tile.playable -> \"Episode" in tile ||
                "tile.isNext -> \"Episode" in tile ||
                "tile.watched -> \"Episode" in tile,
        )
        // Play tap truth only where the tile can play; the
        // dimmed tile is never disabled — its tap explains.
        assertTrue(
            "play tap only playable",
            "onClickLabel = if (tile.playable) \"Play\" else null" in tile,
        )
        assertFalse("tile never disabled", "enabled =" in tile)
        assertTrue("tile role stays", "role = Role.Button" in tile)

        // Painted number and tick silent inside the stop, so
        // nothing is heard twice.
        assertTrue(
            "painted silent inside stop",
            tile.split("clearAndSetSemantics { }").size - 1 >= 2,
        )
        assertTrue(
            "tick silent",
            "contentDescription = null" in tile,
        )
        // No invented facts: the tile speaks no audio, subtitle,
        // quality or download words.
        assertFalse(
            "no invented tile facts",
            "audio" in tile.substringAfter("val description") ||
                "subtitle" in tile.substringAfter("val description") ||
                "quality" in tile.substringAfter("val description") ||
                "ownload" in tile.substringAfter("val description"),
        )

        // Painting unchanged: aspect, dimming, shape, jade next
        // fill, number style and colours, tick mark.
        assertTrue(
            "tile aspect stays",
            ".aspectRatio(CardGeometry.SEASON_TILE_ASPECT)" in tile,
        )
        assertTrue(
            "dimmed alpha stays",
            ".alpha(if (tile.playable) 1f else 0.35f)" in tile,
        )
        assertTrue("tile shape stays", ".clip(RoundedCornerShape(12.dp))" in tile)
        assertTrue(
            "jade next fill stays",
            "if (tile.isNext) jade else MaterialTheme.colorScheme.surface" in tile,
        )
        assertTrue(
            "painted number stays",
            "text = tile.number.toString()" in tile,
        )
        assertTrue(
            "number style stays",
            "style = MaterialTheme.typography.titleMedium" in tile,
        )
        assertTrue(
            "number weight stays",
            "fontWeight = if (tile.isNext) FontWeight.Bold else FontWeight.SemiBold" in tile,
        )
        assertTrue(
            "number colours stay",
            "color = if (tile.isNext) MaterialTheme.colorScheme.onPrimary" in tile &&
                "else MaterialTheme.colorScheme.onSurface" in tile,
        )
        assertTrue(
            "tick condition stays",
            "if (tile.watched && !tile.isNext)" in tile,
        )
        assertTrue("tick padding stays", ".padding(4.dp)" in tile)
        assertTrue("tick size stays", ".size(14.dp)" in tile)
        assertTrue("tick jade stays", "tint = jade" in tile)
    }
}
