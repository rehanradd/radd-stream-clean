package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.EpisodeGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane A (25 Dec 2026): Detail + More sheet + cast remaining
 * APK4740 flaws — bare episode boxes, duplicate Save in More,
 * More door missing on thin titles, Play scrolling away in
 * the sheet, Report cut at the list end.
 */
class DetailMoreCastLaneTest {

    private fun ep(number: Int, title: String?) = EpisodeGroup(
        season = 1,
        numberWithinSeason = number,
        absoluteNumber = number,
        title = title,
        prints = emptyList(),
    )

    @Test fun selectedEpisodeTitleLineOnlyWhenCleanTitleProven() {
        assertEquals(
            "Episode 3 \u00b7 The Long Night",
            detailSelectedEpisodeTitleLine(ep(3, "The Long Night")),
        )
        assertEquals(
            "Episode 3 \u00b7 The Long Night",
            detailSelectedEpisodeTitleLine(ep(3, "Episode 3 - The Long Night")),
        )
        // No title / release junk: no invented line under the boxes.
        assertNull(detailSelectedEpisodeTitleLine(ep(3, null)))
        assertNull(detailSelectedEpisodeTitleLine(ep(3, "  ")))
        assertNull(detailSelectedEpisodeTitleLine(ep(3, "S01E03 1080p WEB-DL x264")))
        assertNull(detailSelectedEpisodeTitleLine(null))
    }

    @Test fun moreSheetHasNoDuplicateSaveAndPlayStaysPinned() {
        val source = java.io.File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        val sheet = source.substring(
            source.indexOf("private fun DetailMoreSheet"),
            source.indexOf("private fun DetailCastCard"),
        )
        // Save rides the actions row only; Trailer keeps its
        // only door in the sheet.
        assertFalse("duplicate Save in More sheet", "\"Save\"" in sheet)
        assertTrue("Trailer door kept", "\"Trailer\"" in sheet)
        // Bottom Play pinned: scroll body takes the weight,
        // Play sits outside it above the system nav.
        assertTrue("sheet body scrolls with weight", ".weight(1f, fill = false)" in sheet)
        assertTrue("sheet clears system nav", ".navigationBarsPadding()" in sheet)
        // Details names the audio truth, not a vague Language.
        assertTrue("Audio detail row", "\"Audio\" to" in sheet)
    }

    @Test fun moreDoorAndFooterClearanceWired() {
        val source = java.io.File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        assertTrue(
            "More door when no synopsis and no cast",
            "synopsis == null && people.isEmpty()" in source &&
                "detail-more-door" in source,
        )
        assertTrue(
            "footer clears bottom nav",
            "pageSides.padding(bottom = RaddTokens.Space.Lg)" in source,
        )
        assertTrue(
            "selected episode title under boxes",
            "detailSelectedEpisodeTitleLine(" in source &&
                "episodeTitles = selectedSeason.episodes" in source,
        )
    }
}
