package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Season header + chips speech (23 Dec 2026): TalkBack order
 * at the top of the season page is the silent header art,
 * Play, Download season, the season chips, the page chips,
 * then Latest episode — each its own distinct stop. The
 * painted Play spoke jargon ("Play S1 E3 · 1080p") or named
 * no season ("Play Season"), Download season named no season
 * beside the pack row's one-file Download, the page chips
 * were bare numbers ("1–50") naming no unit or season, and
 * Latest episode named neither season nor episode. Now each
 * stop says its season once in plain words, quality rides
 * only where the Play paint carries it, selected state stays
 * on each FilterChip itself (never repeated in the name),
 * and no count, saved or size fact is invented where the
 * header carries none. Painting — header art, jade pill,
 * outlined Download, chip words, icons, 48dp floors — is
 * unchanged.
 */
class SeasonHeaderChipsSpokenTest {

    @Test
    fun `header play plain season episode quality only painted`() {
        assertEquals(
            "Play Season 1, Episode 3, 1080p",
            seasonHeaderPlaySpokenLabel("Play S1 E3 · 1080p", 1),
        )
        assertEquals(
            "Play Season 2, Episode 1",
            seasonHeaderPlaySpokenLabel("Play S2 E1", 2),
        )
        assertEquals(
            "Play Season 21, Episode 1089, 720p",
            seasonHeaderPlaySpokenLabel("Play S21 E1089 · 720p", 21),
        )
        // Bare painted form still names this page's season,
        // and invents no episode or quality.
        assertEquals(
            "Play Season 3",
            seasonHeaderPlaySpokenLabel("Play Season", 3),
        )
        assertEquals(
            "Play Season 3",
            seasonHeaderPlaySpokenLabel("  ", 3),
        )
        // Starting stages speak once with the season, no
        // ellipsis, no promised episode.
        assertEquals(
            "Preparing, Season 1",
            seasonHeaderPlaySpokenLabel("Preparing…", 1),
        )
        assertEquals(
            "Getting it ready, Season 1",
            seasonHeaderPlaySpokenLabel("Getting it ready…", 1),
        )
        assertEquals(
            "Starting playback, Season 2",
            seasonHeaderPlaySpokenLabel("Starting playback…", 2),
        )
        assertEquals(
            "Starting, Season 2",
            seasonHeaderPlaySpokenLabel("Starting…", 2),
        )
        // No jargon, dot, saved, size or count word rides here.
        for (painted in listOf(
            "Play S1 E3 · 1080p", "Play S2 E1", "Play Season",
            "Preparing…",
        )) {
            val label = seasonHeaderPlaySpokenLabel(painted, 1)
            assertFalse(
                "plain once: $label",
                "·" in label || "…" in label || "S1" in label ||
                    "saved" in label || "size" in label ||
                    "episodes" in label,
            )
        }
    }

    @Test
    fun `header download and chips distinct season named`() {
        assertEquals(
            "Download Season 1",
            seasonHeaderDownloadSpokenLabel(1),
        )
        assertEquals(
            "Download Season 21",
            seasonHeaderDownloadSpokenLabel(21),
        )
        // Distinct from the pack row's one-file stops.
        assertFalse(
            "header download apart from pack",
            seasonHeaderDownloadSpokenLabel(1) ==
                seasonPackDownloadSpokenLabel(1),
        )
        assertEquals("Season 1", seasonChipSpokenLabel(1))
        assertEquals("Season 21", seasonChipSpokenLabel(21))
        assertEquals(
            "Season 1, Episodes 1 to 50",
            seasonPageChipSpokenLabel(1, 1, 50),
        )
        assertEquals(
            "Season 1, Episodes 51 to 100",
            seasonPageChipSpokenLabel(1, 51, 100),
        )
        assertEquals(
            "Season 21, Episode 1100",
            seasonPageChipSpokenLabel(21, 1100, 1100),
        )
        assertEquals(
            "Play latest episode, Season 1, Episode 50",
            seasonLatestEpisodeSpokenLabel(1, 50),
        )
        // Selected is the chip's own state, never a repeated
        // word; no count, saved, size or quality is invented
        // where the header carries none.
        for (label in listOf(
            seasonHeaderDownloadSpokenLabel(1),
            seasonChipSpokenLabel(2),
            seasonPageChipSpokenLabel(1, 1, 50),
            seasonLatestEpisodeSpokenLabel(1, 50),
        )) {
            assertFalse(
                "no repeated or invented fact: $label",
                "selected" in label || "saved" in label ||
                    "size" in label || "1080p" in label ||
                    "·" in label || "–" in label,
            )
        }
        // Every header stop reads apart from the others.
        val stops = listOf(
            seasonHeaderPlaySpokenLabel("Play S1 E3 · 1080p", 1),
            seasonHeaderDownloadSpokenLabel(1),
            seasonChipSpokenLabel(1),
            seasonChipSpokenLabel(2),
            seasonPageChipSpokenLabel(1, 1, 50),
            seasonPageChipSpokenLabel(1, 51, 100),
            seasonLatestEpisodeSpokenLabel(1, 50),
            seasonPackPlaySpokenLabel(1),
            seasonPackDownloadSpokenLabel(1),
        )
        assertEquals("all stops distinct", stops.size, stops.toSet().size)
    }

    @Test
    fun `header order stops painted silent painting unchanged`() {
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()

        for (helper in listOf(
            "seasonHeaderPlaySpokenLabel",
            "seasonHeaderDownloadSpokenLabel",
            "seasonChipSpokenLabel",
            "seasonPageChipSpokenLabel",
            "seasonLatestEpisodeSpokenLabel",
        )) {
            assertEquals(
                "$helper defined once",
                1,
                season.split("internal fun $helper(").size - 1,
            )
        }

        val header = season
            .substringAfter("val headerArt = seasonHeaderArt(")
            .substringBefore("if (packPrint != null)")
        assertTrue("header slice found", header.isNotEmpty())

        // Order: silent art, Play, Download, season chip,
        // page chip, Latest episode.
        val artAt = header.indexOf("contentDescription = null,")
        val playAt = header.indexOf("seasonHeaderPlaySpokenLabel(")
        val downloadAt = header.indexOf("seasonHeaderDownloadSpokenLabel(")
        val seasonChipAt = header.indexOf("seasonChipSpokenLabel(other.number)")
        val pageChipAt = header.indexOf("seasonPageChipSpokenLabel(")
        val latestAt = header.indexOf("seasonLatestEpisodeSpokenLabel(")
        assertTrue("art before Play", artAt in 0 until playAt)
        assertTrue("Play before Download", playAt in 0 until downloadAt)
        assertTrue(
            "Download before season chips",
            downloadAt in 0 until seasonChipAt,
        )
        assertTrue(
            "season chips before page chips",
            seasonChipAt in 0 until pageChipAt,
        )
        assertTrue("page chips before Latest", pageChipAt in 0 until latestAt)

        // Real facts only: painted Play label read once, real
        // season numbers, real page range, real latest tile.
        assertTrue(
            "play painted once",
            header.split("viewModel.seasonPlayLabel(season.number)")
                .size - 1 == 1,
        )
        assertTrue(
            "page range real",
            "season.number,\n" +
                "                                                        first,\n" +
                "                                                        last," in header,
        )
        assertTrue(
            "latest real",
            "season.number,\n" +
                "                                                        latest," in header,
        )

        // Selected state stays on both FilterChips; no merged
        // stop swallows a chip or button, no state word is
        // hand-written, current season promises no Open.
        assertTrue(
            "season chip selected native",
            "selected = other.number == season.number" in header,
        )
        assertTrue(
            "page chip selected native",
            "selected = p == page" in header,
        )
        assertFalse("no merge swallowing stops", "mergeDescendants" in header)
        assertFalse("no hand-written state", "stateDescription" in header)
        assertFalse("no toggle state invented", "toggleableState" in header)
        assertTrue(
            "current season no Open promise",
            "label = if (other.number == season.number)" in header &&
                "\"Open\"" in header && "\"Show\"" in header,
        )

        // Painted words silent inside their stops: Play,
        // Download, season chip, page chip, Latest = 5.
        assertEquals(
            "painted silent inside stops",
            5,
            header.split("clearAndSetSemantics { }").size - 1,
        )
        // Header art and both button icons stay silent.
        assertEquals(
            "art and icons silent",
            3,
            header.split("contentDescription = null").size - 1,
        )

        // Taps unchanged.
        assertTrue(
            "play tap stays",
            "onClick = { viewModel.playSeason(season.number) }" in header,
        )
        assertTrue(
            "download tap stays",
            "onClick = { viewModel.openDownloadSeasonSheet(season) }" in header,
        )
        assertTrue(
            "season chip tap stays",
            "onClick = { if (other.number != season.number) onOpenSeason(other.number) }" in header,
        )
        assertTrue("page chip tap stays", "onClick = { page = p }" in header)
        assertTrue(
            "latest tap stays",
            "viewModel.playEpisodeAtPreferredBand(season.number, latest)" in header,
        )
        assertTrue(
            "kids download gate stays",
            "if (!state.kidsMode)" in header,
        )
        assertTrue(
            "play starting gate stays",
            "enabled = !state.playStarting" in header,
        )

        // Painting unchanged: art aspect/clip, jade pill,
        // outlined Download, painted words, icons, spacers,
        // chip rows and their painted labels, 48dp floors on
        // Play, Download and Latest.
        assertTrue(
            "art painting stays",
            ".aspectRatio(CardGeometry.SEASON_ART_ASPECT)" in header &&
                ".clip(RoundedCornerShape(16.dp))" in header &&
                "fallbackLabel = postTitle" in header,
        )
        assertEquals(
            "jade play pill stays",
            1,
            header.split("shape = RaddTokens.Shape.Pill").size - 1,
        )
        assertTrue("outlined download stays", "OutlinedButton(" in header)
        // Play, Download and Latest buttons plus the season and
        // page chips (23 Dec 2026 height slice) — five floors.
        assertEquals(
            "48dp floor on three buttons and two chips",
            5,
            header.split("heightIn(min = 48.dp)").size - 1,
        )
        assertEquals(
            "icon size stays",
            2,
            header.split("Modifier.size(18.dp)").size - 1,
        )
        assertEquals(
            "spacer stays",
            2,
            header.split("Spacer(Modifier.size(8.dp))").size - 1,
        )
        assertTrue(
            "painted words stay",
            "\"Download season\"" in header &&
                "\"Season \${other.number}\"" in header &&
                "\"\$first–\$last\"" in header &&
                "R.string.detail_latest_episode" in header,
        )
        assertEquals(
            "chip rows stay scrolling",
            2,
            header.split("Modifier.horizontalScroll(rememberScrollState())")
                .size - 1,
        )
        assertTrue(
            "play icon stays",
            "R.drawable.ic_player_play_filled" in header,
        )
        assertTrue(
            "download icon stays",
            "R.drawable.ic_action_download" in header,
        )
    }

    @Test
    fun `prior slices intact`() {
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        for (helper in listOf(
            "seasonPackRowSpokenLabel",
            "seasonPackPlaySpokenLabel",
            "seasonPackDownloadSpokenLabel",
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
