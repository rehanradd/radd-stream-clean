package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Season dropdown speech (23 Dec 2026): TalkBack order on Detail
 * is the "Seasons" heading, then "View all Season N", then this
 * row, then the episodes. The row was two stops on a
 * multi-season title — the button ("Choose season, Season N")
 * plus the painted "Season N · M episodes" inside it — so the
 * season was spoken twice and the count rode as its own clutter
 * stop; on a single-season title the painted text was a bare
 * stop repeating the season just named. Now one stop: multi
 * keeps action, state and the distinct count ("Choose season,
 * Season N, M episodes"); single is a plain non-action count
 * where the season was just spoken, the whole row plain where it
 * was not, and silent where nothing distinct is left. No count
 * is invented. Painting — text, style, colour, padding, 48dp
 * floor, chevron and the episode stills below — is unchanged.
 *
 * Menu state (23 Dec 2026): the row then carried no open/closed
 * state, and a menu row's tick was paint only, so every season
 * in the menu sounded alike. TalkBack order inside the menu is
 * the seasons in number order, one stop each. State now rides
 * as state, never as words in a name: the row's
 * `stateDescription` is the same flag the menu reads
 * ("Expanded"/"Collapsed"), and each menu row is one stop —
 * plain name ("Season N, M episodes") plus `selected`, true
 * only on the current season — with its painted text and tick
 * silent inside. A single-season row has no menu and carries
 * no expanded/collapsed state. Painting is unchanged.
 */
class DetailSeasonDropdownSpokenTest {

    @Test
    fun `multi season one stop action state distinct count`() {
        assertEquals(
            "Choose season, Season 1, 1 episode",
            seasonDropdownSpokenLabel(1, "1 episode", hasChoice = true, seasonAlreadySpoken = true),
        )
        assertEquals(
            "Choose season, Season 3, 8 episodes",
            seasonDropdownSpokenLabel(3, "8 episodes", hasChoice = true, seasonAlreadySpoken = false),
        )
        // Pack and slice labels keep their distinct truth, spoken
        // with commas instead of the painted dot.
        assertEquals(
            "Choose season, Season 2, Full season",
            seasonDropdownSpokenLabel(2, "Full season", hasChoice = true, seasonAlreadySpoken = true),
        )
        assertEquals(
            "Choose season, Season 21, 12 episodes, E1089–E1100",
            seasonDropdownSpokenLabel(
                21,
                "12 episodes · E1089–E1100",
                hasChoice = true,
                seasonAlreadySpoken = true,
            ),
        )
    }

    @Test
    fun `single season plain count only when season just spoken`() {
        assertEquals(
            "8 episodes",
            seasonDropdownSpokenLabel(1, "8 episodes", hasChoice = false, seasonAlreadySpoken = true),
        )
        assertEquals(
            "Full season",
            seasonDropdownSpokenLabel(1, "Full season", hasChoice = false, seasonAlreadySpoken = true),
        )
        // No heading/button before it: the whole row, plain.
        assertEquals(
            "Season 1, 8 episodes",
            seasonDropdownSpokenLabel(1, "8 episodes", hasChoice = false, seasonAlreadySpoken = false),
        )
        assertEquals(
            "Season 1, 0 episodes",
            seasonDropdownSpokenLabel(1, "0 episodes", hasChoice = false, seasonAlreadySpoken = false),
        )
    }

    @Test
    fun `blank count invents none and empty single row is silent`() {
        assertEquals(
            "Choose season, Season 2",
            seasonDropdownSpokenLabel(2, "", hasChoice = true, seasonAlreadySpoken = true),
        )
        assertEquals(
            "Season 1",
            seasonDropdownSpokenLabel(1, "  ", hasChoice = false, seasonAlreadySpoken = false),
        )
        assertNull(
            seasonDropdownSpokenLabel(1, "", hasChoice = false, seasonAlreadySpoken = true),
        )
    }

    @Test
    fun `menu state truth and menu row plain name`() {
        assertEquals("Expanded", seasonDropdownStateDescription(expanded = true))
        assertEquals("Collapsed", seasonDropdownStateDescription(expanded = false))
        // Inside the menu no heading has just spoken the season,
        // so the whole row stands plain — dot spoken as a comma,
        // pack and slice truth kept, no count invented.
        assertEquals(
            "Season 1, 1 episode",
            seasonMenuItemSpokenLabel(1, "1 episode"),
        )
        assertEquals(
            "Season 2, Full season",
            seasonMenuItemSpokenLabel(2, "Full season"),
        )
        assertEquals(
            "Season 21, 12 episodes, E1089–E1100",
            seasonMenuItemSpokenLabel(21, "12 episodes · E1089–E1100"),
        )
        assertEquals("Season 3", seasonMenuItemSpokenLabel(3, ""))
        assertEquals("Season 3", seasonMenuItemSpokenLabel(3, "  "))
    }

    @Test
    fun `detail site order true, painted silent, painting unchanged`() {
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()

        // TalkBack order: heading item, then the dropdown item.
        val headerAt = detail.indexOf("detail-seasons-header")
        val dropdownAt = detail.indexOf("detail-season-dropdown")
        assertTrue("heading before dropdown", headerAt in 0 until dropdownAt)
        // The site claims the season was just spoken exactly when
        // the header item above is composed (episodes or a pack).
        val site = detail.substring(dropdownAt, dropdownAt + 1600)
        assertTrue("site passes spoken context", "seasonAlreadySpoken =" in site)
        assertTrue(
            "context matches header condition",
            "selectedSeason.episodes.isNotEmpty()" in site &&
                "selectedSeason.packedPrints.isNotEmpty()" in site,
        )

        val dropdown = detail
            .substringAfter("internal fun SeasonDropdown(")
            .substringBefore("internal fun episodeSubLine(")
        // One spoken name from the helper; the old button-only
        // name and the bare painted stop are gone.
        assertTrue("helper at row", "seasonDropdownSpokenLabel(" in dropdown)
        assertTrue(
            "row carries name",
            "contentDescription = spokenLabel.orEmpty()" in dropdown,
        )
        // Open/closed rides as state from the same flag the menu
        // reads — never as words added to the plain name.
        assertTrue(
            "row carries expanded state truth",
            "stateDescription =\n                                        seasonDropdownStateDescription(expanded)" in dropdown,
        )
        assertTrue(
            "menu reads same flag",
            "expanded = expanded," in dropdown &&
                "onDismissRequest = { expanded = false }" in dropdown,
        )
        assertFalse(
            "no state words in row name",
            "spokenLabel.orEmpty() + " in dropdown ||
                "\"Choose season, Season \${selected.number}, expanded\"" in dropdown,
        )
        assertTrue(
            "single row plain name",
            "Modifier.semantics { contentDescription = spokenLabel }" in dropdown,
        )
        // Only the multi-season row carries the state: a
        // single-season row has no menu to expand.
        assertTrue(
            "state only where menu exists",
            dropdown.split("stateDescription =").size - 1 == 1,
        )
        assertFalse(
            "no old two-stop name",
            "contentDescription = \"Choose season, Season \${selected.number}\"" in dropdown,
        )
        // Painted text and chevron silent inside the one stop.
        assertTrue(
            "painted text silent",
            "modifier = Modifier.weight(1f).clearAndSetSemantics { }" in dropdown,
        )
        assertTrue("chevron silent", "contentDescription = null" in dropdown)
        // Menu order is season number order, one stop each: plain
        // name plus selected state on the item's own node.
        assertTrue(
            "menu order number order",
            "seasons.sortedBy { it.number }.forEach { season ->" in dropdown,
        )
        assertTrue(
            "menu row one stop",
            "modifier = Modifier.semantics(mergeDescendants = true) {" in dropdown,
        )
        assertTrue(
            "menu row plain name helper",
            "contentDescription = seasonMenuItemSpokenLabel(" in dropdown,
        )
        assertTrue(
            "selected true only current",
            "this.selected = season.number == selectedSeason" in dropdown,
        )
        assertFalse(
            "no selected word in menu name",
            "\"Season \${season.number}, selected\"" in dropdown,
        )
        // Painted menu text and tick keep their painting and stay
        // silent inside the one stop.
        assertTrue(
            "menu painted words stay",
            "\"Season \${season.number} · \${season.episodeCountLabel}\"," in dropdown,
        )
        assertTrue(
            "menu painted text silent",
            dropdown.split("modifier = Modifier.clearAndSetSemantics { }").size - 1 >= 2,
        )
        assertTrue(
            "tick painting stays",
            "painterResource(R.drawable.ic_action_check)" in dropdown &&
                "tint = MaterialTheme.colorScheme.primary" in dropdown,
        )
        assertTrue(
            "tick only current",
            "trailingIcon = if (season.number == selectedSeason)" in dropdown,
        )

        // Painting unchanged: words, style, colour, shape,
        // padding and the 48dp floor.
        assertTrue(
            "painted words stay",
            "text = \"Season \${selected.number} · \${selected.episodeCountLabel}\"" in dropdown,
        )
        assertTrue(
            "painted style stays",
            "style = MaterialTheme.typography.titleMedium" in dropdown,
        )
        assertTrue("painted weight stays", "fontWeight = FontWeight.SemiBold" in dropdown)
        assertTrue(
            "painted colour stays",
            "color = MaterialTheme.colorScheme.onSurface" in dropdown,
        )
        assertTrue("shape stays", ".clip(RoundedCornerShape(12.dp))" in dropdown)
        assertTrue(
            "surface stays",
            ".background(MaterialTheme.colorScheme.surface)" in dropdown,
        )
        assertTrue(
            "padding stays",
            ".padding(horizontal = 12.dp, vertical = 10.dp)" in dropdown,
        )
        assertTrue("touch floor stays", ".heightIn(min = 48.dp)" in dropdown)
        assertTrue("chevron size stays", "modifier = Modifier.size(20.dp)" in dropdown)
        // Episode stills below keep their shared width token.
        assertTrue(
            "episode still width stays",
            ".width(CardGeometry.EPISODE_STILL_WIDTH_DP.dp)" in detail,
        )
    }
}
