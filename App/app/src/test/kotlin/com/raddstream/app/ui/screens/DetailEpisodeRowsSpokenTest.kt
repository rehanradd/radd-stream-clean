package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Episode rows speech (23 Dec 2026): TalkBack order on Detail is
 * the season dropdown, then each episode row in list order. A row
 * was a crowd of stops — its own name ("Episode N, watched /
 * next to watch / not available"), then the painted "Next" badge,
 * "Episode N" and the sub-line each again, then a quality chip
 * that was clickable with no action words, then download. The
 * still/poster and the watched tick were already silent, and no
 * episode title was painted or spoken (the title field is a raw
 * release title). Now the still/poster stays first and silent
 * and the row is one plain stop — episode, distinct state,
 * sub-line once, and a non-action quality fact once — with
 * "Play" as the tap words only where it can play. An acting
 * quality chip and download are their own distinct stops, each
 * with its action truth; painted words inside every action are
 * silent. No title and no quality are invented. Painting —
 * still width, shapes, padding, jade tick/badge, chip and the
 * 48dp download — is unchanged.
 */
class DetailEpisodeRowsSpokenTest {

    @Test
    fun `row one plain stop distinct state subline once`() {
        assertEquals(
            "Episode 3",
            episodeRowSpokenLabel(3, playable = true, isWatched = false, isNext = false, subLine = null, qualityLabel = null, qualityIsAction = false),
        )
        assertEquals(
            "Episode 3, next to watch, Hindi audio, English subtitles",
            episodeRowSpokenLabel(3, playable = true, isWatched = false, isNext = true, subLine = "Hindi audio · English subtitles", qualityLabel = null, qualityIsAction = false),
        )
        assertEquals(
            "Episode 3, watched, Hindi audio",
            episodeRowSpokenLabel(3, playable = true, isWatched = true, isNext = false, subLine = "Hindi audio", qualityLabel = null, qualityIsAction = false),
        )
        // Tick and badge are separate painted facts: both speak,
        // neither hides the other.
        assertEquals(
            "Episode 3, watched, next to watch",
            episodeRowSpokenLabel(3, playable = true, isWatched = true, isNext = true, subLine = null, qualityLabel = null, qualityIsAction = false),
        )
        assertEquals(
            "Episode 4, not available",
            episodeRowSpokenLabel(4, playable = false, isWatched = false, isNext = false, subLine = null, qualityLabel = null, qualityIsAction = false),
        )
        assertEquals(
            "Episode 4, not available, watched, Hindi audio",
            episodeRowSpokenLabel(4, playable = false, isWatched = true, isNext = false, subLine = "Hindi audio", qualityLabel = null, qualityIsAction = false),
        )
        // Blank parts invent nothing and leave no dangling commas.
        assertEquals(
            "Episode 5",
            episodeRowSpokenLabel(5, playable = true, isWatched = false, isNext = false, subLine = "  ", qualityLabel = " ", qualityIsAction = false),
        )
    }

    @Test
    fun `quality fact rides row only where chip cannot act`() {
        // Acting chip: its own stop speaks the quality, so the
        // row must not repeat it.
        assertEquals(
            "Episode 3, Hindi audio",
            episodeRowSpokenLabel(3, playable = true, isWatched = false, isNext = false, subLine = "Hindi audio", qualityLabel = "Auto · 720p", qualityIsAction = true),
        )
        // Non-action chip: the painted fact rides the row's stop.
        assertEquals(
            "Episode 3, Hindi audio, quality 720p",
            episodeRowSpokenLabel(3, playable = true, isWatched = false, isNext = false, subLine = "Hindi audio", qualityLabel = "720p", qualityIsAction = false),
        )
        assertEquals(
            "Episode 3, quality Auto, 720p",
            episodeRowSpokenLabel(3, playable = true, isWatched = false, isNext = false, subLine = null, qualityLabel = "Auto · 720p", qualityIsAction = false),
        )
        // Playable row, quality not available: say which thing is
        // not available, never a bare repeat.
        assertEquals(
            "Episode 3, quality not available",
            episodeRowSpokenLabel(3, playable = true, isWatched = false, isNext = false, subLine = null, qualityLabel = "Not available", qualityIsAction = false),
        )
        // Row already says not available: the chip adds nothing.
        assertEquals(
            "Episode 3, not available",
            episodeRowSpokenLabel(3, playable = false, isWatched = false, isNext = false, subLine = null, qualityLabel = "Not available", qualityIsAction = false),
        )
        // A painted band on a not-available row is still its truth.
        assertEquals(
            "Episode 3, not available, quality 720p",
            episodeRowSpokenLabel(3, playable = false, isWatched = false, isNext = false, subLine = null, qualityLabel = "720p", qualityIsAction = false),
        )
    }

    @Test
    fun `quality and download distinct action truth`() {
        assertEquals(
            "Choose quality for Episode 3, now 720p",
            episodeQualitySpokenLabel(3, "720p"),
        )
        assertEquals(
            "Choose quality for Episode 3, now Auto, 720p",
            episodeQualitySpokenLabel(3, "Auto · 720p"),
        )
        // Auto alone invents no band; blank invents no quality.
        assertEquals(
            "Choose quality for Episode 3, now Auto",
            episodeQualitySpokenLabel(3, "Auto"),
        )
        assertEquals(
            "Choose quality for Episode 3",
            episodeQualitySpokenLabel(3, "  "),
        )
        assertEquals(
            "Choose quality for Episode 3",
            episodeQualitySpokenLabel(3, null),
        )
        assertEquals("Download Episode 3", episodeDownloadSpokenLabel(3, enabled = true))
        assertEquals(
            "Download Episode 3, not available",
            episodeDownloadSpokenLabel(3, enabled = false),
        )
    }

    @Test
    fun `row order painted silent painting unchanged`() {
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()

        // TalkBack order: season dropdown item, then episode rows.
        val dropdownAt = detail.indexOf("detail-season-dropdown")
        val rowSiteAt = detail.indexOf("EpisodeListRow(")
        assertTrue("dropdown before episode rows", dropdownAt in 0 until rowSiteAt)

        val row = detail
            .substringAfter("@Composable\ninternal fun EpisodeListRow(")
            .substringBefore(" * P1-8 (Nov 2026): the Details block")
        assertTrue("row slice found", row.isNotEmpty())

        // Layout order inside the row: still/poster first, then
        // the words, then quality, then download.
        val stillAt = row.indexOf(".width(CardGeometry.EPISODE_STILL_WIDTH_DP.dp)")
        val wordsAt = row.indexOf("Column(modifier = Modifier.weight(1f))")
        val qualityAt = row.indexOf("if (qualityLabel != null)")
        val downloadAt = row.indexOf("IconButton(")
        assertTrue("still first", stillAt in 0 until wordsAt)
        assertTrue("words before quality", wordsAt in 0 until qualityAt)
        assertTrue("quality before download", qualityAt in 0 until downloadAt)

        // One plain row stop from the helper; the old name-only
        // form and its state ladder are gone.
        assertTrue("helper at row", "val description = episodeRowSpokenLabel(" in row)
        assertTrue(
            "row carries name",
            ".semantics { contentDescription = description }" in row,
        )
        assertFalse(
            "no old state ladder",
            "isNext -> \"Episode" in row || "isWatched -> \"Episode" in row,
        )
        // Play tap truth only where the row can play.
        assertTrue(
            "play tap only playable",
            "onClickLabel = if (playable) \"Play\" else null" in row,
        )
        assertTrue("row tap gated", "enabled = playable" in row)
        // The sub-line is derived once and shared by paint and
        // speech, so the two cannot disagree.
        assertEquals(
            "subline derived once",
            1,
            row.split("episodeSubLine(episode)").size - 1,
        )
        assertTrue("spoken subline shared", "subLine = subLine" in row)
        assertTrue("painted subline shared", "subLine?.let { line ->" in row)

        // Quality: one condition decides chip action and where
        // the quality fact speaks, so it is heard exactly once.
        assertTrue(
            "quality action condition",
            "val qualityIsAction = onQualityClick != null && playable" in row,
        )
        assertTrue(
            "row quality gate shared",
            "qualityIsAction = qualityIsAction" in row,
        )
        assertTrue("chip action gate shared", "if (qualityIsAction)" in row)
        assertTrue(
            "chip distinct stop",
            "contentDescription = episodeQualitySpokenLabel(" in row,
        )
        assertTrue("chip role stays", "role = Role.Button" in row)

        // Download: distinct stop, unavailable truth from the
        // same condition that enables the button.
        assertEquals(
            "download condition shared",
            2,
            row.split("downloadEnabled && playable").size - 1,
        )
        assertTrue(
            "download helper at icon",
            "contentDescription = episodeDownloadSpokenLabel(" in row,
        )
        assertFalse(
            "no old download name",
            "\"Download episode" in row,
        )

        // Painted words and marks silent inside the actions:
        // fallback tile, tick, Next badge, Episode text, sub-line,
        // non-action chip and chip text.
        assertTrue(
            "painted silent inside actions",
            row.split("clearAndSetSemantics { }").size - 1 >= 7,
        )
        assertTrue(
            "still and poster silent",
            row.split("contentDescription = null").size - 1 >= 3,
        )
        // No invented title: the raw release title never speaks
        // or paints in this row.
        assertFalse("no episode title used", "episode.title" in row)

        // Painting unchanged: words, styles, colours, shapes,
        // padding, still width and the 48dp download.
        assertTrue(
            "painted episode words stay",
            "text = \"Episode \${episode.numberWithinSeason}\"" in row,
        )
        assertTrue("painted next stays", "text = \"Next\"" in row)
        assertTrue("painted quality stays", "text = qualityLabel" in row)
        assertTrue(
            "fallback label stays",
            "label = \"E\${episode.numberWithinSeason}\"" in row,
        )
        assertTrue(
            "episode style stays",
            "style = MaterialTheme.typography.bodyMedium" in row,
        )
        assertTrue(
            "subline style stays",
            "style = MaterialTheme.typography.bodySmall" in row,
        )
        assertTrue(
            "badge style stays",
            "style = MaterialTheme.typography.labelSmall" in row,
        )
        assertTrue(
            "chip style stays",
            "style = MaterialTheme.typography.labelMedium" in row,
        )
        assertTrue("row shape stays", ".clip(RoundedCornerShape(12.dp))" in row)
        assertTrue("badge shape stays", ".clip(RoundedCornerShape(4.dp))" in row)
        assertTrue("chip shape stays", ".clip(RoundedCornerShape(8.dp))" in row)
        assertTrue("tick shape stays", ".clip(CircleShape)" in row)
        assertTrue(
            "row surface stays",
            ".background(MaterialTheme.colorScheme.surface)" in row,
        )
        assertTrue(
            "jade tick and badge stay",
            row.split(".background(MaterialTheme.colorScheme.primary)").size - 1 == 2,
        )
        assertTrue(
            "chip surface stays",
            ".background(MaterialTheme.colorScheme.surfaceVariant)" in row,
        )
        assertTrue("veiled alpha stays", ".alpha(if (playable) 1f else 0.55f)" in row)
        assertTrue(
            "row padding stays",
            ".padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 8.dp)" in row,
        )
        assertTrue(
            "chip padding stays",
            ".padding(horizontal = 8.dp, vertical = 4.dp)" in row,
        )
        assertTrue(
            "badge padding stays",
            ".padding(horizontal = 6.dp, vertical = 2.dp)" in row,
        )
        assertTrue(
            "still width stays",
            ".width(CardGeometry.EPISODE_STILL_WIDTH_DP.dp)" in row,
        )
        assertTrue(
            "still aspect stays",
            ".aspectRatio(CardGeometry.WIDE_ART_ASPECT)" in row,
        )
        assertTrue("download 48dp stays", "modifier = Modifier.size(48.dp)" in row)
        assertTrue("download icon stays", "modifier = Modifier.size(22.dp)" in row)
        assertTrue("tick size stays", "Modifier.size(14.dp)" in row)
    }
}
