package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.FacetEntry
import com.raddstream.app.network.models.FacetsResponse
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Browse chip count speech (23 Dec 2026): the painted chip rounds
 * its count to a short form ("Hindi · 1.2k"), so TalkBack heard
 * the short form raw, with its dot and no unit. Speech now says
 * the name and the exact count the tap delivers, once, in plain
 * words ("Hindi, 1,200 titles"), and the tap says only "Open".
 * The unit is titles, never movies: a facet count is every public
 * post the filter returns, shows included. Colours and the
 * painted short label are unchanged, and a Navigation chip
 * still carries no selected state; its height floor is 48dp
 * now (23 Dec 2026) with the Home fade pin matching at 48dp.
 */
class BrowseChipCountsSpokenTest {

    @Test
    fun `count speaks exact and plain once`() {
        assertEquals("Hindi, 120 titles", browseChipSpokenLabel("Hindi", 120))
        assertEquals("Hindi, 1,200 titles", browseChipSpokenLabel("Hindi", 1200))
        assertEquals("Action, 37,879 titles", browseChipSpokenLabel("Action", 37879))
        assertEquals("Bollywood, 1 title", browseChipSpokenLabel("Bollywood", 1))
        val spoken = browseChipSpokenLabel("Hindi", 1200)
        assertEquals(1, spoken.split("Hindi").size - 1)
        assertFalse(spoken.contains("·"))
        assertFalse(spoken.contains("1.2k"))
        assertFalse(spoken.contains("movies"))
        assertFalse(spoken.contains("facet"))
        assertFalse(spoken.contains("filter"))
    }

    @Test
    fun `no true count means no number is invented`() {
        assertEquals("Hindi", browseChipSpokenLabel("Hindi", 0))
        assertEquals("Hindi", browseChipSpokenLabel("Hindi", -5))
        assertEquals("1,200 titles", browseChipSpokenLabel("  ", 1200))
        assertEquals("", browseChipSpokenLabel("  ", 0))
        // A painted label passed by mistake loses its short tail
        // instead of repeating the count in two forms.
        assertEquals(
            "Hindi, 1,200 titles",
            browseChipSpokenLabel("Hindi · 1.2k", 1200),
        )
    }

    @Test
    fun `genre industry and language chips carry name and true count`() {
        val chips = browseFacetChips(
            FacetsResponse(
                genres = listOf(FacetEntry(key = "action", label = "Action", count = 37879)),
                industries = listOf(FacetEntry(key = "bollywood", label = "Bollywood", count = 300)),
                languages = listOf(FacetEntry(key = "hindi", label = "Hindi", count = 1200)),
                // Type facets are served on the wire but no Browse
                // chip is drawn for them, and year chips carry no
                // count in their data at all — neither gains a
                // spoken count here.
                types = listOf(FacetEntry(key = "movie", label = "Movies", count = 5000)),
            ),
        )
        // Painted labels are the same short forms as before.
        assertEquals(
            listOf("Action · 37.9k", "Bollywood · 300", "Hindi · 1.2k"),
            chips.map { it.label },
        )
        assertEquals(
            listOf(
                "Action, 37,879 titles",
                "Bollywood, 300 titles",
                "Hindi, 1,200 titles",
            ),
            chips.map { browseChipSpokenLabel(it.name, it.count) },
        )
    }

    @Test
    fun `painted chip silent tap plain Open painting unchanged`() {
        val home = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt",
        ).readText()
        // One spoken line from the unshortened facts; plain tap.
        assertTrue(
            "spoken line from name and count",
            "spokenLabel = browseChipSpokenLabel(chip.name, chip.count)" in home,
        )
        assertTrue("tap plain Open", "onClickLabel = \"Open\"" in home)
        assertFalse("no name repeated in tap speech", "Open Hindi" in home)
        // Painted label still paints, and is silent.
        assertTrue("painted label stays", "text = chip.label" in home)
        assertTrue(
            "painted label silent",
            "modifier = Modifier.clearAndSetSemantics { }" in home,
        )
        // Navigation chip: no selected state is faked for it.
        assertTrue("navigation style kept", "style = RaddChipStyle.Navigation" in home)
        assertTrue("not selected", "selected = false" in home)
        // Painted short form construction is untouched at all
        // four chip sites (genre, anime, industry, language).
        assertEquals(
            2,
            home.split("label = \"\${it.label} · \${compactCount(it.count)}\"").size - 1,
        )
        assertEquals(
            2,
            home.split("label = \"\${entry.label} · \${compactCount(entry.count)}\"").size - 1,
        )

        val chip = File(
            "src/main/kotlin/com/raddstream/app/ui/components/ScrollingChipRow.kt",
        ).readText()
        // Spoken overrides default off: every other chip is as before.
        assertTrue("spoken label opt-in", "spokenLabel: String? = null" in chip)
        assertTrue("tap label opt-in", "onClickLabel: String? = null" in chip)
        // Selected state kept: Filter delegates it, Navigation has none.
        assertTrue("filter selected kept", "selected = selected," in chip)
        // Painting: pill, outline and padding unchanged; the
        // height floor is the 48dp tap target on both styles.
        assertTrue("pill shape unchanged", "shape = RaddTokens.Shape.Pill" in chip)
        assertTrue(
            "outline unchanged",
            "border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)" in chip,
        )
        assertTrue(
            "inner padding unchanged",
            ".padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm)" in chip,
        )
        assertEquals(
            "filter and navigation floors 48dp",
            2,
            chip.split(
                "modifier.then(spokenModifier).heightIn(min = 48.dp).pressScale(pressSource)",
            ).size - 1,
        )
        assertTrue(
            "navigation label centred in floor",
            "contentAlignment = Alignment.Center" in chip,
        )
        assertTrue(
            "home fade matches pill height",
            "ScrollingChipRow(fadeHeight = 48.dp)" in home,
        )
    }
}
