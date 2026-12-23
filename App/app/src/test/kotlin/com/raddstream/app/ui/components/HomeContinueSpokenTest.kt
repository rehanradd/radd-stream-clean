package com.raddstream.app.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Continue Watching speech (23 Dec 2026): the poster and the
 * painted title name the work, so the card speaks plain and once —
 * title, season/episode, time left in full words. The painted
 * rating, short resume line and progress bar are silent, the tap
 * is "Resume", the × is "Remove", and no percent or inside word
 * is heard. Painting is unchanged.
 */
class HomeContinueSpokenTest {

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
    fun `movie speaks title and time left only`() {
        assertEquals(
            "Jawan, 2 hours left",
            continueSpokenLabel(
                title = "Jawan",
                season = 0,
                episode = 0,
                progressLabel = "2 h left",
            ),
        )
        assertEquals(
            "Jawan, 1 hour 40 minutes left",
            continueSpokenLabel(
                title = "Jawan",
                season = 0,
                episode = 0,
                progressLabel = "1 h 40 m left",
            ),
        )
        assertEquals(
            "Jawan, 1 minute left",
            continueSpokenLabel(
                title = "Jawan",
                season = 0,
                episode = 0,
                progressLabel = "1 min left",
            ),
        )
        assertEquals(
            "Jawan, Less than a minute left",
            continueSpokenLabel(
                title = "Jawan",
                season = 0,
                episode = 0,
                progressLabel = "Less than a minute left",
            ),
        )
    }

    @Test
    fun `missing facts are never invented`() {
        // No true remaining time: no time words at all.
        assertEquals(
            "Jawan",
            continueSpokenLabel(
                title = "  Jawan  ",
                season = 0,
                episode = 0,
                progressLabel = null,
            ),
        )
        assertEquals(
            "Jawan, Season 2, Episode 5",
            continueSpokenLabel(
                title = "Jawan",
                season = 2,
                episode = 5,
                progressLabel = " ",
            ),
        )
        // Half a scope is no scope, same rule as the painted label.
        assertEquals(
            "Jawan, 23 minutes left",
            continueSpokenLabel(
                title = "Jawan",
                season = 2,
                episode = 0,
                progressLabel = "23 min left",
            ),
        )
        assertEquals(
            "Untitled, 23 minutes left",
            continueSpokenLabel(
                title = "",
                season = 0,
                episode = 0,
                progressLabel = "23 min left",
            ),
        )
    }

    @Test
    fun `speech has no rating percent or inside words`() {
        val spoken = continueSpokenLabel(
            title = "Jawan",
            season = 1,
            episode = 9,
            progressLabel = "36 min left",
        )
        assertEquals(1, spoken.split("Jawan").size - 1)
        assertFalse(spoken.contains("rating"))
        assertFalse(spoken.contains("percent"))
        assertFalse(spoken.contains("S1"))
        assertFalse(spoken.contains("min left"))
        assertFalse(spoken.contains("progress"))
        assertFalse(spoken.contains("details"))
        assertFalse(spoken.contains("languages"))
    }

    @Test
    fun `no continue control repeats the title or the resume line`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/components/ContinueWatchingRow.kt",
        ).readText()
        // Row and card: one spoken line, plain tap, plain remove.
        assertEquals(
            2,
            source.split("onClickLabel = \"Resume\"").size - 1,
        )
        assertEquals(
            2,
            source.split("contentDescription = \"Remove\"").size - 1,
        )
        assertFalse("no title in remove speech", "from Continue Watching" in source)
        assertFalse("no second resume saying", "Continue watching progress" in source)
        assertFalse("no percent speech", "progressBarRangeInfo" in source)
        // Painted words silent in both shapes: title, meta/resume
        // line and progress bar, row and card.
        assertTrue(
            "painted words silent",
            source.split("clearAndSetSemantics").size - 1 >= 6,
        )
        // Painting unchanged: poster sizes, progress lines, painted
        // title/meta/resume text and colours still paint as before.
        assertTrue("row poster still paints", "CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP" in source)
        assertTrue("card poster still paints", "Modifier.width(36.dp)" in source)
        assertTrue("rating still paints on row", "\"★ \$rating\"" in source)
        assertTrue("resume line still paints", "text = label" in source)
        assertTrue("row bar still paints", ".height(6.dp)" in source)
        assertTrue("card bar still paints", ".height(4.dp)" in source)
        assertTrue("card colour unchanged", "color = RaddContinueCard" in source)
    }
}
