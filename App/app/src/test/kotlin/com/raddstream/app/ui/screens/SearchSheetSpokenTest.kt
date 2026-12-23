package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search sheet chip speech (23 Dec 2026): every chip used to speak
 * group-first — "Genre: Action", "Language: Hindi · हिन्दी" — so
 * the group name repeated on every chip, the painted words spoke
 * again beside it, and each group icon said "Search". Chips now
 * speak plain once, chip name first ("Action", "Hindi"), the
 * group heading speaks once as a heading with its icon silent,
 * each "All" chip speaks its plain full form ("All types"), the
 * tap says only "Choose", and the painted words are silent.
 * Selected state stays on the chip itself. Painting — chip size,
 * colours, painted text, heading icon and words — is unchanged.
 */
class SearchSheetSpokenTest {

    @Test
    fun `chip name speaks first and alone`() {
        assertEquals("Action", searchSheetChipSpokenLabel("Action", "All genres"))
        assertEquals("Movies", searchSheetChipSpokenLabel("Movies", "All types"))
        assertEquals("Bollywood", searchSheetChipSpokenLabel("Bollywood", "All industries"))
        assertEquals("Sci-Fi", searchSheetChipSpokenLabel("Sci-Fi", "All genres"))
        assertEquals("4K", searchSheetChipSpokenLabel("4K", "All qualities"))
        val spoken = searchSheetChipSpokenLabel("Action", "All genres")
        assertEquals(1, spoken.split("Action").size - 1)
        assertFalse(spoken.contains("Genre"))
        assertFalse(spoken.contains(":"))
        assertFalse(spoken.contains("filter"))
        assertFalse(spoken.contains("facet"))
    }

    @Test
    fun `all speaks its plain full form per group`() {
        assertEquals("All types", searchSheetChipSpokenLabel("All", "All types"))
        assertEquals("All industries", searchSheetChipSpokenLabel("All", "All industries"))
        assertEquals("All genres", searchSheetChipSpokenLabel("All", "All genres"))
        assertEquals("All languages", searchSheetChipSpokenLabel("All", "All languages"))
        assertEquals("All qualities", searchSheetChipSpokenLabel("All", "All qualities"))
        assertEquals("All types", searchSheetChipSpokenLabel(" All ", "All types"))
    }

    @Test
    fun `two scripts speak the name once and nothing is invented`() {
        // Painted "Hindi · हिन्दी" is one name in two scripts.
        assertEquals("Hindi", searchSheetChipSpokenLabel("Hindi · हिन्दी", "All languages"))
        assertEquals("Urdu", searchSheetChipSpokenLabel("Urdu · اردو", "All languages"))
        val spoken = searchSheetChipSpokenLabel("Hindi · हिन्दी", "All languages")
        assertFalse(spoken.contains("·"))
        assertFalse(spoken.contains("Language"))
        // No painted name: no spoken name invented.
        assertEquals("", searchSheetChipSpokenLabel("  ", "All genres"))
    }

    @Test
    fun `sheet chips speak once heading once painting unchanged`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        val body = source
            .substringAfter("internal fun FilterSheetBody(")
            .substringBefore("internal fun SortOptionRow(")
        val facet = source
            .substringAfter("private fun <T> FacetChips(")
            .substringBefore("private fun FacetHeader(")
        val header = source
            .substringAfter("private fun FacetHeader(")
            .substringBefore("Launch fix (13 Dec 2026)")

        // Every group still paints its heading and its plain "All".
        for (title in listOf("Type", "Industry", "Genre", "Language", "Quality")) {
            assertTrue("heading $title", "title = \"$title\"" in body)
        }
        for (all in listOf(
            "All types", "All industries", "All genres",
            "All languages", "All qualities",
        )) {
            assertTrue("plain $all", "allDescription = \"$all\"" in body)
        }

        // One spoken line per chip from the helper, name first;
        // no group-first repeat; tap says only "Choose".
        assertTrue(
            "spoken line from helper",
            "searchSheetChipSpokenLabel(paintedLabel, allDescription)" in facet,
        )
        assertFalse("no group-first speech", "\"\$title:" in facet)
        assertEquals(1, facet.split("onClick(label = \"Choose\")").size - 1)
        // Painted words silent; selected state kept on the chip.
        assertTrue("painted chip silent", "clearAndSetSemantics" in facet)
        assertTrue("selected kept", "selected = selected" in facet)
        assertTrue("selected check paints", "SelectedCheckIcon()" in facet)
        // Painting unchanged: colours, 36dp floor, painted label
        // style and text, group gaps and hairline.
        assertTrue("chip colours unchanged", "raddFilterChipColors()" in facet)
        assertTrue("chip size unchanged", "heightIn(min = 36.dp)" in facet)
        assertTrue("painted label still paints", "paintedLabel," in facet)
        assertTrue(
            "painted style unchanged",
            "style = MaterialTheme.typography.labelMedium" in facet,
        )
        assertTrue("group gaps unchanged", "Arrangement.spacedBy(RaddTokens.Space.Xxs)" in facet)
        assertTrue("hairline unchanged", "HorizontalDivider" in facet)

        // Plan chip: same plain once, same plain tap, selected kept.
        assertTrue("plan chip speaks once", "contentDescription = \"Included in my plan\"" in body)
        assertEquals(1, body.split("onClick(label = \"Choose\")").size - 1)
        assertTrue(
            "plan selected kept",
            "selected = state.filters.includedOnly" in body,
        )
        assertTrue(
            "plan painted words silent",
            body.split("clearAndSetSemantics").size - 1 >= 2,
        )

        // Heading spoken once as a heading; icon paints silent,
        // never "Search" at every group. Painting unchanged.
        assertTrue("heading spoken once", "heading()" in header)
        assertTrue("heading icon silent", "contentDescription = null" in header)
        assertFalse("icon must not say Search", "contentDescription = \"Search\"" in header)
        assertTrue("heading icon size unchanged", "Modifier.size(20.dp)" in header)
        assertTrue(
            "heading icon tint unchanged",
            "tint = MaterialTheme.colorScheme.onSurfaceVariant" in header,
        )
        assertTrue(
            "heading style unchanged",
            "style = MaterialTheme.typography.titleMedium" in header,
        )
        assertTrue("heading weight unchanged", "fontWeight = FontWeight.SemiBold" in header)
    }
}
