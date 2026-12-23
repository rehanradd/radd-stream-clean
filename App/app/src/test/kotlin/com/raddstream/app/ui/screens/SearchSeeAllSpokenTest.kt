package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search discovery See-all speech (23 Dec 2026): the section
 * heading speaks once and is the stop just before the button
 * (SectionHeader's eyebrow/subtitle are silent, and Search
 * passes neither), so the button says only plain "See all" and
 * the heading is never heard twice. The painted chevron used to
 * speak "Chevron right" on top of that — clutter after the
 * heading, with the posters waiting below. It now paints silent,
 * as do the painted words; the button carries the one name.
 * Sections stay apart by TalkBack order — each heading names
 * its own See all. Only where another stop sits between heading
 * and button does the minimal distinct form stay. Painting —
 * "See all" text, chevron, sizes, colours, padding, 48dp floor
 * and the posters — is unchanged.
 */
class SearchSeeAllSpokenTest {

    @Test
    fun `heading just before means plain See all, heading once`() {
        assertEquals(
            "See all",
            searchSeeAllSpokenLabel("Trending now", headingImmediatelyBefore = true),
        )
        assertEquals(
            "See all",
            searchSeeAllSpokenLabel("For you", headingImmediatelyBefore = true),
        )
    }

    @Test
    fun `another stop between keeps minimal distinct form`() {
        assertEquals(
            "See all Trending now",
            searchSeeAllSpokenLabel("Trending now", headingImmediatelyBefore = false),
        )
        assertEquals(
            "See all For you",
            searchSeeAllSpokenLabel(" For you ", headingImmediatelyBefore = false),
        )
    }

    @Test
    fun `blank heading invents no name`() {
        assertEquals(
            "See all",
            searchSeeAllSpokenLabel("", headingImmediatelyBefore = false),
        )
        assertEquals(
            "See all",
            searchSeeAllSpokenLabel("  ", headingImmediatelyBefore = true),
        )
    }

    @Test
    fun `every search site uses helper, chevron silent, painting unchanged`() {
        val search = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        // Discovery "Trending now", discovery "For you" and the
        // no-results "Trending now" rail share the one button;
        // at every site the heading is the stop just before it.
        assertEquals(
            2,
            search.split(
                "searchSeeAllSpokenLabel(\n                                \"Trending now\"",
            ).size - 1 +
                search.split(
                    "searchSeeAllSpokenLabel(\n                            \"Trending now\"",
                ).size - 1,
        )
        assertTrue(
            "for you plain after heading",
            "\"For you\",\n                                headingImmediatelyBefore = true," in search,
        )
        assertEquals(
            3,
            search.split("headingImmediatelyBefore = true").size - 1,
        )
        assertEquals(
            0,
            search.split("headingImmediatelyBefore = false").size - 1,
        )
        // No button repeats its heading in speech, and the
        // painted chevron speaks nowhere on Search.
        assertFalse("no heading repeat", "\"See all Trending now\"" in search)
        assertFalse("no heading repeat", "\"See all For you\"" in search)
        assertFalse("chevron silent", "\"Chevron right\"" in search)

        val button = search
            .substringAfter("private fun SeeAllButton(")
            .substringBefore("private fun rememberSearchGroups(")
        // The button carries the one spoken name; painted words
        // and chevron are silent.
        assertTrue(
            "button carries name",
            ".semantics { this.contentDescription = contentDescription }" in button,
        )
        assertTrue(
            "painted words silent",
            "modifier = Modifier.clearAndSetSemantics { }" in button,
        )
        assertTrue("chevron silent", "contentDescription = null" in button)
        // Painting unchanged: words, style, colours, chevron
        // glyph and size, padding and the 48dp touch floor.
        assertTrue("painted words stay", "text = \"See all\"" in button)
        assertTrue(
            "painted style stays",
            "style = MaterialTheme.typography.bodyMedium" in button,
        )
        assertEquals(
            2,
            button.split("color = MaterialTheme.colorScheme.onSurfaceVariant").size - 1 +
                button.split("tint = MaterialTheme.colorScheme.onSurfaceVariant").size - 1,
        )
        assertTrue(
            "chevron glyph stays",
            "painterResource(R.drawable.ic_action_chevron_right)" in button,
        )
        assertTrue("chevron size stays", "Modifier.size(18.dp)" in button)
        assertTrue(
            "padding stays",
            "contentPadding = PaddingValues(start = RaddTokens.Space.Sm, " +
                "end = 0.dp, top = 0.dp, bottom = 0.dp)" in button,
        )
        assertTrue("touch floor stays", "heightIn(min = 48.dp)" in button)
        // Posters unchanged: the rail and grid still paint the
        // same cards at the same shared width.
        assertTrue(
            "trending posters stay",
            "PosterCard(post = post, onClick = { onPostClick(post) })" in search,
        )
        assertTrue("poster width stays", "itemWidthDp = cardWidthDp" in search)

        // Heading order: SectionHeader speaks the title as a
        // heading, painted eyebrow/subtitle silent, then the
        // action — so the heading is the stop just before.
        val common = File(
            "src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt",
        ).readText()
        val header = common
            .substringAfter("fun SectionHeader(")
            .substringBefore("fun ShimmerBox(")
        assertTrue("heading stop", "heading()" in header)
        assertTrue(
            "heading before action",
            header.indexOf("heading()") < header.indexOf("action()"),
        )
    }
}
