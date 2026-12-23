package com.raddstream.app.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home rail subtitle speech (23 Dec 2026): posters name the titles,
 * so the rail head and the card subtitle speak plain and once.
 * The head says its title plus a true reason line only; a subtitle
 * that repeats the title or explains the page in inside words
 * stays painted and silent. The card's painted progress subtitle
 * expands to full words, and the tap is plain "Open". Painting —
 * poster and rail sizes, colours, painted subtitle — is unchanged.
 */
class HomeRailSubtitleSpokenTest {

    @Test
    fun `rail head speaks title and true reason once`() {
        assertEquals(
            "For you, because you watched Jawan",
            sectionHeaderSpokenLabel("For you", "Because you watched Jawan"),
        )
        assertEquals(
            "For you, because you saved Jawan",
            sectionHeaderSpokenLabel("For you", "Because you saved Jawan"),
        )
        assertEquals("Movies", sectionHeaderSpokenLabel("Movies", null))
        assertEquals("Movies", sectionHeaderSpokenLabel("Movies", "  "))
    }

    @Test
    fun `repeat and inside-word subtitles stay silent in speech`() {
        assertEquals(
            "Downloads For You",
            sectionHeaderSpokenLabel(
                "Downloads For You",
                "Downloaded for you — ready offline",
            ),
        )
        assertEquals(
            "Most available",
            sectionHeaderSpokenLabel("Most available", "This page only — see Search"),
        )
        assertEquals(
            "Movies",
            sectionHeaderSpokenLabel("Movies", "Movies"),
        )
        val spoken = sectionHeaderSpokenLabel(
            "Downloads For You",
            "Downloaded for you — ready offline",
        )
        assertFalse(spoken.contains("offline"))
        assertFalse(spoken.contains("Search"))
    }

    @Test
    fun `card subtitle expands short painted forms to plain words`() {
        assertEquals(
            "Season 1, Episode 9, 36 minutes left",
            homeRailProgressSpokenLabel("S1 E9 · 36 min left"),
        )
        assertEquals(
            "1 hour 40 minutes left",
            homeRailProgressSpokenLabel("1 h 40 m left"),
        )
        assertEquals("2 hours left", homeRailProgressSpokenLabel("2 h left"))
        assertEquals("1 minute left", homeRailProgressSpokenLabel("1 min left"))
        assertEquals(
            "Less than a minute left",
            homeRailProgressSpokenLabel("Less than a minute left"),
        )
        assertNull(homeRailProgressSpokenLabel(null))
        assertNull(homeRailProgressSpokenLabel("  "))
    }

    @Test
    fun `home card speaks subtitle plain once with no inside words`() {
        val spoken = homePosterSpokenLabel(
            title = "Jawan",
            yearLabel = "2023",
            audioLabel = null,
            isDownloaded = false,
            isSaved = true,
            progressLabel = "S1 E9 · 36 min left",
        )
        assertEquals(
            "Jawan, 2023, Saved, Season 1, Episode 9, 36 minutes left",
            spoken,
        )
        assertEquals(1, spoken.split("Jawan").size - 1)
        assertFalse(spoken.contains("S1"))
        assertFalse(spoken.contains("min left"))
        assertFalse(spoken.contains("rating"))
        assertFalse(spoken.contains("percent"))
        assertFalse(spoken.contains("details"))
    }

    @Test
    fun `painted subtitle silent and tap plain Open, painting unchanged`() {
        val header = File(
            "src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt",
        ).readText()
        // One spoken head line; painted subtitle cleared, still painted.
        assertTrue("head speaks once", "sectionHeaderSpokenLabel(title, subtitle)" in header)
        assertTrue("subtitle still paints", "text = subtitle" in header)
        assertTrue(
            "painted subtitle silent",
            header.split("clearAndSetSemantics").size - 1 >= 2,
        )
        // Rail head painting unchanged: same title style and colours.
        assertTrue("title colour unchanged", "color = MaterialTheme.colorScheme.onBackground" in header)
        assertTrue(
            "subtitle colour unchanged",
            "color = MaterialTheme.colorScheme.onSurfaceVariant" in header,
        )

        val card = File(
            "src/main/kotlin/com/raddstream/app/ui/components/PosterCard.kt",
        ).readText()
        // Both tap shapes say plain "Open" on Home rails only.
        assertEquals(
            2,
            card.split("onClickLabel = if (homeRailStyle) \"Open\" else null").size - 1,
        )
        assertFalse("no title in tap speech", "Open details for" in card)
        // Painted title/subtitle column silent: card already speaks it.
        assertTrue(
            "painted card words silent",
            "Modifier.weight(1f).clearAndSetSemantics { }" in card,
        )
        // Painting unchanged: home poster size and painted title stay.
        assertTrue("home poster size unchanged", "CardGeometry.HOME_POSTER_ASPECT" in card)
        assertTrue("painted title stays", "text = displayTitle" in card)
        assertTrue("painted progress subtitle stays", "text = displayLabel" in card)
    }
}
