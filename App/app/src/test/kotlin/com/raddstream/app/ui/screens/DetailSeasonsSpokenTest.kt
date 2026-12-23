package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detail Seasons View-all speech (23 Dec 2026): TalkBack order is
 * the generic "Seasons" heading, then the button, then the season
 * dropdown that names the selected season. The heading does not
 * say which season the button opens (it can be a resume season,
 * not Season 1) and the dropdown says it only after, so the
 * season number is a distinct fact the button must carry. The
 * old name added an extra "episodes" word after that heading and
 * used a verb the painting never shows; the button now says
 * "View all Season N" — the painted words plus the one distinct
 * fact. Plain "View all" is only for where the season number was
 * the stop just before; a missing number invents none. The
 * painted text and chevron stay silent, so the name is heard
 * exactly once. Painting — "View all ›" text, style, colour,
 * padding, 48dp floor and the episode stills below — is
 * unchanged.
 */
class DetailSeasonsSpokenTest {

    @Test
    fun `generic heading before keeps distinct season number`() {
        assertEquals(
            "View all Season 1",
            detailSeasonsViewAllSpokenLabel(1, seasonNumberImmediatelyBefore = false),
        )
        assertEquals(
            "View all Season 3",
            detailSeasonsViewAllSpokenLabel(3, seasonNumberImmediatelyBefore = false),
        )
    }

    @Test
    fun `season number just before means plain View all`() {
        assertEquals(
            "View all",
            detailSeasonsViewAllSpokenLabel(3, seasonNumberImmediatelyBefore = true),
        )
    }

    @Test
    fun `missing season number invents none`() {
        assertEquals(
            "View all",
            detailSeasonsViewAllSpokenLabel(null, seasonNumberImmediatelyBefore = false),
        )
        assertEquals(
            "View all",
            detailSeasonsViewAllSpokenLabel(null, seasonNumberImmediatelyBefore = true),
        )
    }

    @Test
    fun `detail site uses helper, order true, painting unchanged`() {
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        // The one Detail site: generic heading before, season
        // number not yet spoken, so the distinct form is used.
        assertEquals(
            1,
            detail.split("detailSeasonsViewAllSpokenLabel(").size - 1 -
                // The helper definition itself.
                1,
        )
        assertTrue(
            "distinct form at site",
            "seasonNumberImmediatelyBefore = false" in detail,
        )
        assertEquals(
            0,
            detail.split("seasonNumberImmediatelyBefore = true").size - 1,
        )
        // No extra "episodes" word and no unpainted verb in code.
        assertFalse(
            "no episodes clutter",
            "contentDescription = \"See all Season" in detail,
        )
        assertFalse(
            "no episodes clutter",
            "episodes\"," in detail.substringAfter("detail-seasons-header")
                .substringBefore("detail-season-dropdown"),
        )

        // TalkBack order: "Seasons" heading item, then the season
        // dropdown item that names the season — after the button.
        val headerAt = detail.indexOf("detail-seasons-header")
        val dropdownAt = detail.indexOf("detail-season-dropdown")
        assertTrue("heading before dropdown", headerAt in 0 until dropdownAt)
        assertTrue(
            "generic heading",
            "title = \"Seasons\"" in detail.substring(headerAt, dropdownAt),
        )
        assertTrue(
            "dropdown names season after",
            "Choose season, Season" in detail,
        )

        // Painting unchanged: the site passes no label override,
        // so the shared button still paints its default words.
        val site = detail.substring(headerAt, dropdownAt)
        assertFalse("no painted label override", "label =" in site)
        assertTrue("same tap target", "onOpenSeason(selectedSeason.number)" in site)
        // Episode stills below keep their shared width token.
        assertTrue(
            "episode still width stays",
            ".width(CardGeometry.EPISODE_STILL_WIDTH_DP.dp)" in detail,
        )

        val common = File(
            "src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt",
        ).readText()
        val button = common
            .substringAfter("fun SeeAllButton(")
            .substringBefore("fun DownloadsSkeleton(")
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
        // Painting unchanged: words, style, colour, padding and
        // the 48dp touch floor.
        assertTrue(
            "painted words stay",
            "label: String = \"View all \\u203a\"" in button,
        )
        assertTrue(
            "painted style stays",
            "style = MaterialTheme.typography.labelLarge" in button,
        )
        assertTrue(
            "painted colour stays",
            "contentColor = MaterialTheme.colorScheme.primary" in button,
        )
        assertTrue(
            "padding stays",
            "contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)" in button,
        )
        assertTrue("touch floor stays", "heightIn(min = 48.dp)" in button)

        // Heading order inside SectionHeader: heading stop first,
        // then the action — the button is the next stop.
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
