package com.raddstream.app.ui.screens

import com.raddstream.app.ui.components.continueSpokenLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search Continue speech (23 Dec 2026): Search's Continue row used
 * to speak in pieces — the poster said "Search", then the painted
 * title, the rating and the short resume line each spoke, and the
 * progress bar spoke a percent plus the resume line again. The row
 * now speaks the same one plain line as Home's Continue row
 * (title once, season/episode and time left in full words, true
 * tile data only), the tap says only "Resume", and the poster,
 * painted words and bar paint silent. There is no remove control
 * on Search, so nothing else speaks. Painting is unchanged.
 */
class SearchContinueSpokenTest {

    @Test
    fun `episode speaks title once with plain resume words`() {
        assertEquals(
            "Jawan, Season 1, Episode 9, 36 minutes left",
            continueSpokenLabel(
                title = "Jawan",
                season = 1,
                episode = 9,
                progressLabel = "36 min left",
            ),
        )
    }

    @Test
    fun `movie and missing facts speak only what is true`() {
        assertEquals(
            "Jawan, 1 hour 40 minutes left",
            continueSpokenLabel(
                title = "Jawan",
                season = 0,
                episode = 0,
                progressLabel = "1 h 40 m left",
            ),
        )
        // No true remaining time: no time words invented.
        assertEquals(
            "Jawan, Season 2, Episode 5",
            continueSpokenLabel(
                title = "Jawan",
                season = 2,
                episode = 5,
                progressLabel = null,
            ),
        )
        assertEquals(
            "Untitled",
            continueSpokenLabel(
                title = " ",
                season = 0,
                episode = 0,
                progressLabel = null,
            ),
        )
        val spoken = continueSpokenLabel(
            title = "Jawan",
            season = 1,
            episode = 9,
            progressLabel = "36 min left",
        )
        assertEquals(1, spoken.split("Jawan").size - 1)
        assertFalse(spoken.contains("Search"))
        assertFalse(spoken.contains("percent"))
        assertFalse(spoken.contains("progress"))
        assertFalse(spoken.contains("S1"))
        assertFalse(spoken.contains("min left"))
    }

    @Test
    fun `search continue row speaks once and painting is unchanged`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        val row = source
            .substringAfter("internal fun SearchContinueWatchingRow(")
            .substringBefore("private fun SeeAllButton(")
        // One spoken line, built by the shared Home helper from the
        // painted title and the tile's own season/episode/time.
        assertTrue("shared helper", "continueSpokenLabel(" in row)
        assertTrue("painted title spoken", "title = tile.post.displayTitle" in row)
        assertTrue("true season", "season = tile.season" in row)
        assertTrue("true episode", "episode = tile.episode" in row)
        assertTrue("true time left", "progressLabel = tile.progressLabel" in row)
        assertTrue(
            "one spoken line on the row",
            "semantics { contentDescription = spoken }" in row,
        )
        assertEquals(1, row.split("onClickLabel = \"Resume\"").size - 1)
        assertTrue("button role", "role = Role.Button" in row)
        // No repeat speech: poster, painted title, rating, resume
        // line and progress bar are all silent; no percent, no
        // second resume saying, no remove control on Search.
        assertFalse("poster must not say Search", "contentDescription = \"Search\"" in row)
        assertTrue("poster silent", "contentDescription = null" in row)
        assertFalse("no percent speech", "progressBarRangeInfo" in row)
        assertFalse("no second resume saying", "Continue watching progress" in row)
        assertFalse("no remove on Search", "\"Remove\"" in row)
        assertTrue(
            "painted words and bar silent",
            row.split("clearAndSetSemantics").size - 1 >= 4,
        )
        // Painting unchanged: poster size/shape, painted title,
        // rating and resume text, bar size and colours, card fill.
        assertTrue("poster still paints", "CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP" in row)
        assertTrue("poster shape unchanged", "clip(RaddTokens.Shape.Poster)" in row)
        assertTrue("title still paints", "text = tile.post.displayTitle" in row)
        assertTrue("rating still paints", "\"★ \$rating\"" in row)
        assertTrue("resume line still paints", "text = label" in row)
        assertTrue("bar still paints", ".height(4.dp)" in row)
        assertTrue("bar colour unchanged", "color = MaterialTheme.colorScheme.primary" in row)
        assertTrue("bar track unchanged", "trackColor = MaterialTheme.colorScheme.surface" in row)
        assertTrue(
            "card fill unchanged",
            "background(MaterialTheme.colorScheme.surfaceVariant)" in row,
        )
    }
}
