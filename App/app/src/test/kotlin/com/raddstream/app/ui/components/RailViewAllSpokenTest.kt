package com.raddstream.app.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rail View-all speech (23 Dec 2026): the rail heading speaks
 * once and is the stop just before the button, so the button
 * says only plain "View all" and the title is never heard
 * twice. Rails stay apart by TalkBack order — each heading
 * names its own View all. Only where another stop sits between
 * heading and button (the "For you" shuffle) does the minimal
 * distinct form stay. Painting — "View all ›" text, sizes,
 * colours — is unchanged, and the painted words stay silent.
 */
class RailViewAllSpokenTest {

    @Test
    fun `heading just before means plain View all, title once`() {
        assertEquals(
            "View all",
            railViewAllSpokenLabel("Movies", headingImmediatelyBefore = true),
        )
        assertEquals(
            "View all",
            railViewAllSpokenLabel("Continue watching", headingImmediatelyBefore = true),
        )
        assertEquals(
            "View all",
            railViewAllSpokenLabel("Live TV", headingImmediatelyBefore = true),
        )
        assertEquals(
            "View all",
            railViewAllSpokenLabel("My List", headingImmediatelyBefore = true),
        )
    }

    @Test
    fun `another stop between keeps minimal distinct form`() {
        assertEquals(
            "View all For you",
            railViewAllSpokenLabel("For you", headingImmediatelyBefore = false),
        )
        assertEquals(
            "View all Popular",
            railViewAllSpokenLabel(" Popular ", headingImmediatelyBefore = false),
        )
    }

    @Test
    fun `blank heading invents no name`() {
        assertEquals(
            "View all",
            railViewAllSpokenLabel("", headingImmediatelyBefore = false),
        )
        assertEquals(
            "View all",
            railViewAllSpokenLabel("  ", headingImmediatelyBefore = true),
        )
    }

    @Test
    fun `every rail site uses helper, painting unchanged`() {
        val home = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt",
        ).readText()
        // Continue watching, Live TV (empty and loaded), My List,
        // and the plain rail branch: heading just before.
        assertEquals(
            5,
            home.split("headingImmediatelyBefore = true").size - 1,
        )
        // The "For you" shuffle branch: shuffle stop between.
        assertEquals(
            1,
            home.split("headingImmediatelyBefore = false").size - 1,
        )
        // No rail button repeats its heading title in speech.
        assertFalse("no title repeat", "View all \${section.title}" in home)
        assertFalse("no title repeat", "\"View all Continue watching\"" in home)
        assertFalse("no title repeat", "\"View all Live TV\"" in home)
        assertFalse("no title repeat", "\"View all My List\"" in home)
        // Painting unchanged: painted words, style and colour stay.
        assertTrue("painted words stay", "text = \"View all \\u203a\"" in home)
        assertTrue(
            "painted style stays",
            "style = MaterialTheme.typography.labelMedium" in home,
        )
        assertTrue(
            "painted colour stays",
            "color = MaterialTheme.colorScheme.onSurfaceVariant" in home,
        )

        val dashboard = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DashboardScreen.kt",
        ).readText()
        assertTrue(
            "dashboard rail plain after heading",
            "railViewAllSpokenLabel(\"My List\", headingImmediatelyBefore = true)" in dashboard,
        )
        assertFalse("no title repeat", "\"View all My List\"" in dashboard)

        val common = File(
            "src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt",
        ).readText()
        // Painted label and button painting unchanged; painted
        // words silent, button carries the one spoken name.
        assertTrue("painted label stays", "label: String = \"View all \\u203a\"" in common)
        assertTrue(
            "button colour stays",
            "contentColor = MaterialTheme.colorScheme.primary" in common,
        )
        assertTrue(
            "button padding stays",
            "contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)" in common,
        )
        assertTrue(
            "touch floor stays",
            "Modifier.heightIn(min = 48.dp)" in common,
        )
        assertTrue(
            "painted words silent",
            "Text(label, style = MaterialTheme.typography.labelLarge, " +
                "modifier = Modifier.clearAndSetSemantics { })" in common,
        )
        // Heading is one stop before the action: title speaks as
        // a heading, painted subtitle stays silent.
        assertTrue("heading stop", "heading()" in common)
    }
}
