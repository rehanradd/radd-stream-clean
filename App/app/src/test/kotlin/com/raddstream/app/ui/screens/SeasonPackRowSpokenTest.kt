package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Season pack row speech (23 Dec 2026): TalkBack order in the
 * card is the row's one plain stop, then Play, then Download.
 * The card was four stops — the painted season/count text, the
 * painted one-file note, a "Play season" button naming no
 * season, and a bare "Download" naming neither season nor
 * file, beside the season page's own "Download season" and
 * "Download episode" stops. The row itself has no tap, so now
 * it is one plain stop (season, painted count once, one-file
 * truth) with the painted texts silent inside it, and Play
 * and Download stay separate taps with distinct stops naming
 * the season and the one file. There is no checkbox, poster,
 * select-all, batch or Close in this row, and no saved, size
 * or quality fact is carried into it — both callers pass only
 * the season and the two taps, and compose it only where a
 * pack print exists — so no checked state, saved, size,
 * quality or not-available word is spoken or invented.
 * Painting — card shape/surface/padding, texts, jade Play
 * pill, outlined Download, icons — is unchanged.
 */
class SeasonPackRowSpokenTest {

    @Test
    fun `row one plain stop count and one file truth`() {
        // Pack-only: "Full season" mirrors the paint and
        // invents no episode total.
        assertEquals(
            "Season 1, Full season, offered as one file, " +
                "playing it starts the whole season",
            seasonPackRowSpokenLabel(1, episodeCountLabel = "Full season"),
        )
        // Mixed season: the painted count rides once.
        assertEquals(
            "Season 2, 12 episodes, offered as one file, " +
                "playing it starts the whole season",
            seasonPackRowSpokenLabel(2, episodeCountLabel = "12 episodes"),
        )
        assertEquals(
            "Season 2, 1 episode, offered as one file, " +
                "playing it starts the whole season",
            seasonPackRowSpokenLabel(2, episodeCountLabel = "1 episode"),
        )
        // A slice range mirrors the paint, dot as comma.
        assertEquals(
            "Season 21, 12 episodes, E1089–E1100, offered as " +
                "one file, playing it starts the whole season",
            seasonPackRowSpokenLabel(
                21,
                episodeCountLabel = "12 episodes · E1089–E1100",
            ),
        )
        // A blank count label invents no number.
        assertEquals(
            "Season 3, offered as one file, " +
                "playing it starts the whole season",
            seasonPackRowSpokenLabel(3, episodeCountLabel = "  "),
        )
        // No saved, size, quality, checked or not-available
        // fact is carried here, so none is invented and no
        // exact/about size upgrade is made.
        for (count in listOf("Full season", "12 episodes", "")) {
            val label = seasonPackRowSpokenLabel(1, count)
            assertFalse(
                "no invented facts",
                "saved" in label || "size" in label ||
                    "quality" in label || "checked" in label ||
                    "selected" in label || "not available" in label ||
                    "about" in label || "exact" in label ||
                    "~" in label || "≈" in label,
            )
        }
    }

    @Test
    fun `play and download distinct season and one file`() {
        assertEquals("Play Season 1, one file", seasonPackPlaySpokenLabel(1))
        assertEquals(
            "Play Season 21, one file",
            seasonPackPlaySpokenLabel(21),
        )
        assertEquals(
            "Download Season 1, one file",
            seasonPackDownloadSpokenLabel(1),
        )
        assertEquals(
            "Download Season 21, one file",
            seasonPackDownloadSpokenLabel(21),
        )
        // Neither button invents a saved, size or quality
        // fact the row was never given.
        for (label in listOf(
            seasonPackPlaySpokenLabel(1),
            seasonPackDownloadSpokenLabel(1),
        )) {
            assertFalse(
                "no invented button facts",
                "saved" in label || "size" in label ||
                    "quality" in label || "not available" in label,
            )
        }
    }

    @Test
    fun `row order stops painted silent painting unchanged`() {
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()

        // Helpers defined once each.
        for (helper in listOf(
            "seasonPackRowSpokenLabel",
            "seasonPackPlaySpokenLabel",
            "seasonPackDownloadSpokenLabel",
        )) {
            assertEquals(
                "$helper defined once",
                1,
                season.split("internal fun $helper(").size - 1,
            )
        }

        val row = season
            .substringAfter("@Composable\ninternal fun SeasonPackRow(")
            .substringBefore("/**\n * Season pack row speech")
        assertTrue("row slice found", row.isNotEmpty())

        // Order: row stop, painted title, painted note, Play
        // stop, Download stop.
        val rowStopAt = row.indexOf("contentDescription = seasonPackRowSpokenLabel(")
        val titleAt = row.indexOf("text = \"Season \${season.number}")
        val noteAt = row.indexOf("text = \"This season is offered as one file")
        val playAt = row.indexOf("seasonPackPlaySpokenLabel(season.number)")
        val downloadAt = row.indexOf("seasonPackDownloadSpokenLabel(season.number)")
        assertTrue("row stop before title", rowStopAt in 0 until titleAt)
        assertTrue("title before note", titleAt in 0 until noteAt)
        assertTrue("note before Play", noteAt in 0 until playAt)
        assertTrue("Play before Download", playAt in 0 until downloadAt)

        // The row stop reads the real season and its painted
        // count label, nothing else.
        assertTrue(
            "row season and count real",
            "season.number, season.episodeCountLabel" in row,
        )

        // No merge swallowing the buttons, no row tap of its
        // own, no checkbox or checked state, no disabled
        // not-available promise, no invented Close.
        assertFalse("buttons not merged away", "mergeDescendants" in row)
        assertFalse("row has no tap", "clickable" in row)
        assertFalse("no checkbox invented", "Checkbox" in row)
        assertFalse("no toggle state invented", "toggleableState" in row)
        assertFalse("no selected state invented", "selected" in row)
        assertFalse("no state words invented", "stateDescription" in row)
        assertFalse("buttons never disabled here", "enabled =" in row)
        assertFalse("no close invented", "Text(\"Close\")" in row)
        assertFalse("no select all invented", "Select all" in row)

        // Painted title, note and button words are silent
        // inside their stops; both icons stay silent.
        assertEquals(
            "painted silent inside stops",
            4,
            row.split("clearAndSetSemantics { }").size - 1,
        )
        assertEquals(
            "icons silent",
            2,
            row.split("contentDescription = null").size - 1,
        )

        // Taps unchanged: Play is onPlay, Download is onKeep.
        assertTrue("play tap stays", "onClick = onPlay" in row)
        assertTrue("download tap stays", "onClick = onKeep" in row)

        // Painting unchanged: card shape/surface/padding,
        // spacing, painted words and styles, pill buttons,
        // 48dp floors, icons and spacers.
        assertTrue("card shape stays", ".clip(RoundedCornerShape(12.dp))" in row)
        assertTrue(
            "card surface stays",
            ".background(MaterialTheme.colorScheme.surface)" in row,
        )
        assertTrue(
            "card padding stays",
            ".padding(horizontal = 12.dp, vertical = 10.dp)" in row,
        )
        assertTrue(
            "spacing stays",
            "verticalArrangement = Arrangement.spacedBy(8.dp)" in row &&
                "horizontalArrangement = Arrangement.spacedBy(8.dp)" in row,
        )
        assertTrue(
            "painted title stays",
            "text = \"Season \${season.number} — \${season.episodeCountLabel}\"" in row,
        )
        assertTrue(
            "title style stays",
            "style = MaterialTheme.typography.titleMedium" in row &&
                "fontWeight = FontWeight.SemiBold" in row &&
                "color = MaterialTheme.colorScheme.onSurface," in row,
        )
        assertTrue(
            "painted note stays",
            "text = \"This season is offered as one file — " +
                "playing it starts the whole season.\"" in row,
        )
        assertTrue(
            "note style stays",
            "style = MaterialTheme.typography.bodyMedium" in row &&
                "color = MaterialTheme.colorScheme.onSurfaceVariant" in row,
        )
        // Jade Play keeps its pill; outlined Download keeps
        // its default shape, exactly as painted before.
        assertEquals(
            "jade play pill stays",
            1,
            row.split("shape = RaddTokens.Shape.Pill").size - 1,
        )
        assertTrue("outlined download stays", "OutlinedButton(" in row)
        assertEquals(
            "48dp floor stays on both buttons",
            2,
            row.split("heightIn(min = 48.dp)").size - 1,
        )
        assertEquals(
            "icon size stays",
            2,
            row.split("Modifier.size(18.dp)").size - 1,
        )
        assertEquals(
            "spacer stays",
            2,
            row.split("Spacer(Modifier.size(4.dp))").size - 1,
        )
        assertTrue("painted play stays", "\"Play season\"" in row)
        assertTrue("painted download stays", "\"Download\"" in row)
        assertTrue(
            "play icon stays",
            "R.drawable.ic_player_play_filled" in row,
        )
        assertTrue(
            "download icon stays",
            "R.drawable.ic_action_download" in row,
        )

        // The touch-target pin's own window still sees both
        // 48dp floors.
        val rowStart = season.indexOf("internal fun SeasonPackRow(")
        val pinWindow = season.substring(
            rowStart,
            minOf(season.length, rowStart + 2_500),
        )
        assertEquals(
            "touch-target window sees both floors",
            2,
            pinWindow.split("heightIn(min = 48.dp)").size - 1,
        )
    }

    @Test
    fun `callers carry season and taps only pack print gates row`() {
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()

        // Season page: the row exists only where a pack print
        // exists, and is given the season and the two taps —
        // no saved, size or quality fact rides in.
        assertTrue(
            "season caller gated on pack print",
            "if (packPrint != null)" in season,
        )
        assertTrue(
            "season caller args",
            "SeasonPackRow(\n                                season = season," in season &&
                "onPlay = { viewModel.playPrint(packPrint) }" in season &&
                "viewModel.keepPrint(packPrint)" in season,
        )

        // Detail page: the row exists only for a pack-only
        // season, with the same season-and-taps-only args.
        assertTrue(
            "detail caller gated on pack only",
            "if (selectedSeason.episodes.isEmpty()) " +
                "selectedSeason.packedPrints.maxByOrNull" in detail,
        )
        assertTrue(
            "detail caller args",
            "season = selectedSeason," in detail &&
                "onPlay = { onPlayPack(packPrint) }" in detail &&
                "onKeep = { onDownloadPack(packPrint) }" in detail,
        )

        // Prior slices intact: episode download sheet helpers
        // in SeasonScreen and select-episodes helpers in
        // DetailScreen, each still defined once.
        for (helper in listOf(
            "episodeDownloadSheetRowSpokenLabel",
            "episodeDownloadSheetSelectSpokenLabel",
            "episodeDownloadSheetBatchSpokenLabel",
        )) {
            assertEquals(
                "prior $helper defined once",
                1,
                season.split("internal fun $helper(").size - 1,
            )
        }
        for (helper in listOf(
            "detailSelectEpisodeRowSpokenLabel",
            "detailSelectAllSpokenLabel",
            "detailSelectEpisodesContinueSpokenLabel",
        )) {
            assertEquals(
                "prior $helper defined once",
                1,
                detail.split("internal fun $helper(").size - 1,
            )
        }
    }
}
