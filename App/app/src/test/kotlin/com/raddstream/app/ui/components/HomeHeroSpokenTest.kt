package com.raddstream.app.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Poster-first Home hero (23 Dec 2026): the banner paints art and
 * one small title, no meta line, so speech is plain too — title
 * once, year, one language word. The glass title tap, the Watch
 * button and the dots must not say the title again, and a dot is
 * "Banner 1 of 5" heard once. Painting is unchanged.
 */
class HomeHeroSpokenTest {

    @Test
    fun `hero speaks title once with plain facts`() {
        assertEquals(
            "Jawan, 2023, Hindi",
            heroSpokenLabel(title = "Jawan", yearLabel = "2023", languageLabel = "Hindi"),
        )
        assertEquals(
            "Jawan, 2023",
            heroSpokenLabel(title = "Jawan", yearLabel = "2023", languageLabel = null),
        )
        assertEquals(
            "Jawan",
            heroSpokenLabel(title = "  Jawan  ", yearLabel = " ", languageLabel = ""),
        )
    }

    @Test
    fun `hero speech has no heavy meta or inside words`() {
        val spoken = heroSpokenLabel(
            title = "Jawan",
            yearLabel = "2023",
            languageLabel = "Hindi",
        )
        assertFalse(spoken.contains("rating"))
        assertFalse(spoken.contains("languages"))
        assertFalse(spoken.contains("Action"))
        assertFalse(spoken.contains("details"))
        assertEquals(1, spoken.split("Jawan").size - 1)
    }

    @Test
    fun `blank and repeated parts drop out`() {
        assertEquals(
            "Untitled, Hindi",
            heroSpokenLabel(title = "", yearLabel = null, languageLabel = "Hindi"),
        )
        assertEquals(
            "Hindi, 2023",
            heroSpokenLabel(title = "Hindi", yearLabel = "2023", languageLabel = "hindi"),
        )
        assertEquals(
            "2023",
            heroSpokenLabel(title = "2023", yearLabel = "2023", languageLabel = null),
        )
    }

    @Test
    fun `dot speaks banner place once with no title`() {
        assertEquals("Banner 1 of 5", heroBannerSpokenLabel(index = 0, count = 5))
        assertEquals("Banner 5 of 5", heroBannerSpokenLabel(index = 4, count = 5))
        assertEquals("Banner 1 of 1", heroBannerSpokenLabel(index = 9, count = 0))
        assertEquals("Banner 1 of 5", heroBannerSpokenLabel(index = -2, count = 5))
    }

    @Test
    fun `no hero control repeats the title in speech`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt",
        ).readText()
        // Slide tap, glass tap, Watch button and dots: plain
        // action or place only, title said by the slide alone.
        assertTrue("slide tap is plain Open", "onClickLabel = \"Open\"" in source)
        assertTrue("glass tap is plain Open", "contentDescription = \"Open\"" in source)
        assertTrue("watch says painted words", "contentDescription = \"Watch now\"" in source)
        assertTrue("dot place helper", "heroBannerSpokenLabel(index, count)" in source)
        assertFalse("no title in watch speech", "Watch \$heroName now" in source)
        assertFalse("no title in tap speech", "Open details for" in source)
        assertFalse("no inside word on dots", "\"Slide " in source)
        assertFalse("no second dot saying", "Show banner" in source)
        assertFalse("no language list speech", ", languages" in source)
        // Painting unchanged: glass title and WATCH NOW still paint,
        // their painted words are silent so each is heard once.
        assertTrue("glass title still paints", "text = heroName" in source)
        assertTrue("watch words still paint", "text = \"WATCH NOW\"" in source)
        assertTrue(
            "painted words silent",
            source.split("clearAndSetSemantics").size - 1 >= 3,
        )
    }
}
