package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Poster-first Home rails (23 Dec 2026): the card paints the poster
 * and one small title, so the spoken line is plain and short too —
 * title, year, one short audio word, and the painted saved /
 * downloaded / progress facts, each once. No type, rating, match
 * percent or long badge sentence on a Home rail tile.
 */
class HomePosterSpokenTest {

    @Test
    fun `home tile speaks title and year only by default`() {
        assertEquals(
            "Jawan, 2023",
            homePosterSpokenLabel(
                title = "Jawan",
                yearLabel = "2023",
                audioLabel = null,
                isDownloaded = false,
                isSaved = false,
                progressLabel = null,
            ),
        )
    }

    @Test
    fun `audio fact is one short word group, never the long badge sentence`() {
        val spoken = homePosterSpokenLabel(
            title = "Jawan",
            yearLabel = "2023",
            audioLabel = TileAudioBadge.HINDI_DUBBED.label,
            isDownloaded = false,
            isSaved = false,
            progressLabel = null,
        )
        assertEquals("Jawan, 2023, Hindi Dubbed", spoken)
        assertFalse(spoken.contains("originally"))
        assertFalse(spoken.contains("rating"))
        assertFalse(spoken.contains("percent match"))
        assertFalse(spoken.contains("Movie"))
    }

    @Test
    fun `painted facts speak once in plain words`() {
        assertEquals(
            "Jawan, 2023, Saved, Downloaded, 23 minutes left",
            homePosterSpokenLabel(
                title = "Jawan",
                yearLabel = "2023",
                audioLabel = null,
                isDownloaded = true,
                isSaved = true,
                progressLabel = "23 min left",
            ),
        )
    }

    @Test
    fun `missing parts drop out with no dangling separators`() {
        assertEquals(
            "Jawan",
            homePosterSpokenLabel(
                title = "  Jawan  ",
                yearLabel = " ",
                audioLabel = "",
                isDownloaded = false,
                isSaved = false,
                progressLabel = null,
            ),
        )
        assertEquals(
            "Untitled, Saved",
            homePosterSpokenLabel(
                title = "",
                yearLabel = null,
                audioLabel = null,
                isDownloaded = false,
                isSaved = true,
                progressLabel = null,
            ),
        )
    }
}
