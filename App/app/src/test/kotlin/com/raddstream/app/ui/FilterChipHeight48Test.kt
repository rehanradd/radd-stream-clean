package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FilterChip 48dp height slice (23 Dec 2026): easy tap first,
 * poster-first. Before: the shared RaddChip Filter floor was
 * 36dp (Browse sort, Live TV, My List, Search rail/active/
 * suggestions/genre), Search quick chips 40dp, Search Filters/
 * Plan/facet chips 36dp, Season season/page chips carried no
 * floor at all (~32dp painted), and the debug diagnostics chips
 * none either. Settings chips already carried 48dp and are
 * untouched. After: every FilterChip tap target is at least
 * 48dp tall, the shared row fade matches at 48dp, and Home's
 * Navigation pills (not FilterChips, ~32dp) keep their 36dp
 * fade — that pill's own height slice is still owed.
 *
 * Painting apart from height is unchanged: jade selected fill,
 * shapes, labelMedium words, selected check, spoken labels and
 * native selected state all stay where they were. Rows scroll
 * sideways or wrap (FlowRow), so a taller chip pushes content
 * down 12dp per row and never shrinks a poster.
 *
 * Paparazzi goldens that must move and need re-recording in CI
 * (owed, not proven here): filterChipStates, chipRowEndState,
 * myListPopulated, myListFilteredEmpty, homeLoaded,
 * searchDiscovery, searchResults, searchFilterRail,
 * searchFilterSheet, settingsChipRow (unchanged, already 48dp).
 */
class FilterChipHeight48Test {

    private fun main(rel: String) =
        File("src/main/kotlin/com/raddstream/app/$rel").readText()

    @Test
    fun `shared chip and fade carry 48dp floor spoken selected kept`() {
        val chip = main("ui/components/ScrollingChipRow.kt")
        assertTrue(
            "shared filter floor 48dp",
            "modifier.then(spokenModifier).heightIn(min = 48.dp)" in chip,
        )
        assertFalse("old 36dp floor gone", "heightIn(min = 36.dp)" in chip)
        assertTrue("row fade default 48dp", "fadeHeight: Dp = 48.dp" in chip)
        assertTrue("fade strip default 48dp", "height: Dp = 48.dp" in chip)
        // Spoken label and native selected state ride as before.
        assertTrue("spoken label opt-in kept", "spokenLabel: String? = null" in chip)
        assertTrue("selected delegated kept", "selected = selected," in chip)
        assertTrue("label size kept", "LocalTextStyle provides MaterialTheme.typography.labelMedium" in chip)
        // Navigation pill painting untouched by this slice.
        assertTrue(
            "navigation padding kept",
            "Box(Modifier.padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm))" in chip,
        )
    }

    @Test
    fun `season and page chips 48dp spoken selected kept`() {
        val season = main("ui/screens/SeasonScreen.kt")
        assertTrue(
            "season chip floor plus spoken stop",
            "Modifier.heightIn(min = 48.dp).semantics {\n" +
                "                                            contentDescription =\n" +
                "                                                seasonChipSpokenLabel(other.number)" in season,
        )
        assertTrue(
            "page chip floor plus spoken stop",
            "Modifier.heightIn(min = 48.dp).semantics {\n" +
                "                                                contentDescription =\n" +
                "                                                    seasonPageChipSpokenLabel(" in season,
        )
        assertTrue("season selected native", "selected = other.number == season.number" in season)
        assertTrue("page selected native", "selected = p == page" in season)
        assertTrue("painted season words kept", "\"Season \${other.number}\"" in season)
        assertTrue("painted page words kept", "\"\$first–\$last\"" in season)
    }

    @Test
    fun `search raw chips 48dp spoken selected kept`() {
        val search = main("ui/screens/SearchScreen.kt")
        assertFalse("quick chip 40dp gone", "heightIn(min = 40.dp)" in search)
        assertTrue(
            "quick chip floor 48dp",
            ".heightIn(min = 48.dp)\n            .graphicsLayer" in search,
        )
        assertTrue(
            "filters chip floor 48dp",
            ".heightIn(min = 48.dp)\n                .semantics { contentDescription = filtersA11y }" in search,
        )
        // Plan chip and facet chips share the one-line form.
        assertEquals(
            "plan and facet floors 48dp",
            2,
            search.split("Modifier.heightIn(min = 48.dp).semantics {").size - 1,
        )
        assertTrue("sheet spoken helper kept", "searchSheetChipSpokenLabel(paintedLabel, allDescription)" in search)
        assertTrue("plan spoken kept", "contentDescription = \"Included in my plan\"" in search)
        assertTrue("selected check kept", "SelectedCheckIcon()" in search)
        assertTrue("jade chip colours kept", "raddFilterChipColors()" in search)
        // The saved-filter row is not a FilterChip: its label box
        // already meets 48dp and its row floor stays as it was.
        assertTrue("saved row label 48dp kept", "heightIn(min = RaddTokens.Touch.MinTarget)" in search)
    }

    @Test
    fun `settings already 48 debug chips gain floor home fade pinned`() {
        val settings = main("ui/screens/SettingsScreen.kt")
        assertTrue(
            "settings chip floor untouched",
            "modifier = Modifier.heightIn(min = 48.dp).scale(chipScale)" in settings,
        )
        val debug = File(
            "src/debug/kotlin/com/raddstream/app/diagnostics/debug/DiagnosticsScreen.kt",
        ).readText()
        assertEquals(
            "five debug chips carry the floor",
            5,
            debug.split("modifier = Modifier.heightIn(min = 48.dp),").size - 1,
        )
        val home = main("ui/screens/HomeScreen.kt")
        assertTrue(
            "navigation row fade stays 36dp",
            "ScrollingChipRow(fadeHeight = 36.dp)" in home,
        )
        assertTrue(
            "exact-copy home filter fade stays 28dp",
            "fadeHeight = 28.dp" in home,
        )
    }

    @Test
    fun `jade painting and paparazzi golden names present`() {
        val common = main("ui/components/CommonUi.kt")
        assertTrue(
            "jade selected fill kept",
            "selectedContainerColor = MaterialTheme.colorScheme.primaryContainer" in common,
        )
        assertTrue(
            "chip skeleton already 48dp",
            "Modifier.width(widthDp.dp).height(48.dp)" in common,
        )
        val paparazzi = File(
            "src/test/kotlin/com/raddstream/app/ui/PaparazziPreviewTest.kt",
        ).readText()
        for (golden in listOf(
            "fun filterChipStates()",
            "fun chipRowEndState()",
            "fun myListPopulated()",
            "fun homeLoaded()",
            "fun searchFilterRail()",
            "fun searchFilterSheet()",
            "fun settingsChipRow()",
        )) {
            assertTrue("golden $golden present for re-record", golden in paparazzi)
        }
    }
}
