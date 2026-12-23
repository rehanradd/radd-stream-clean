package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detail quality sheet Select-episodes speech (23 Dec 2026):
 * TalkBack order in the step is the sheet title, the Select
 * heading, the missing/skipped notes, Select all, Clear, each
 * episode row, the Download/continue button, then Back. Each
 * row was a crowd of stops — the unnamed row tap, the painted
 * episode and not-available texts, and an unnamed checkbox
 * with no tap of its own (onCheckedChange = null), so checked
 * state had no name to belong to. Now the row is one plain
 * checkbox stop (episode, painted title, not-available
 * truth) with checked state from toggleableState, never
 * baked words; the painted texts and checkbox are silent
 * inside it. Select all names its scope where some or no
 * episodes can be selected; the disabled continue button
 * says no episodes are available where none can be selected
 * (empty season or all not available). Saved, size and
 * quality are not carried into this step, so none is spoken
 * or invented and no exact/about size upgrade is made; the
 * painted selected count speaks as painted. There is no
 * painted Close button — Back returns to the choice step,
 * dismiss stays the sheet gesture. Painting — heading,
 * notes, row shape/surface, texts, checkbox, buttons — is
 * unchanged.
 */
class DetailQualitySheetSelectSpokenTest {

    @Test
    fun `row one plain stop title and not available truth`() {
        assertEquals(
            "Episode 3",
            detailSelectEpisodeRowSpokenLabel(3, title = null, downloadable = true),
        )
        assertEquals(
            "Episode 3 · The Long Night",
            detailSelectEpisodeRowSpokenLabel(
                3, title = "The Long Night", downloadable = true,
            ),
        )
        // Blank titles paint nothing and speak nothing.
        assertEquals(
            "Episode 3",
            detailSelectEpisodeRowSpokenLabel(3, title = "  ", downloadable = true),
        )
        assertEquals(
            "Episode 3",
            detailSelectEpisodeRowSpokenLabel(3, title = "", downloadable = true),
        )
        // Not-available truth rides in the same stop.
        assertEquals(
            "Episode 3, not available, skipped",
            detailSelectEpisodeRowSpokenLabel(3, title = null, downloadable = false),
        )
        assertEquals(
            "Episode 3 · The Long Night, not available, skipped",
            detailSelectEpisodeRowSpokenLabel(
                3, title = "The Long Night", downloadable = false,
            ),
        )
        // Checked state is the toggle's own speech, exact —
        // never baked into the label. No saved, size or
        // quality fact is carried here, so none is invented
        // and no exact/about upgrade is made.
        for (downloadable in listOf(true, false)) {
            val label = detailSelectEpisodeRowSpokenLabel(3, "Title", downloadable)
            assertFalse("checked state not in words", "checked" in label)
            assertFalse("selected state not in words", "selected" in label)
            assertFalse(
                "no invented facts",
                "saved" in label || "size" in label || "quality" in label ||
                    "about" in label || "exact" in label || "~" in label,
            )
        }
    }

    @Test
    fun `select all scope and continue empty truth`() {
        // Every episode selectable: painted words are truth.
        assertNull(detailSelectAllSpokenLabel(availableCount = 10, skippedCount = 0))
        assertNull(detailSelectAllSpokenLabel(availableCount = 1, skippedCount = 0))
        // Some skipped: the button names its real scope.
        assertEquals(
            "Select all available episodes, 2 not available will be skipped",
            detailSelectAllSpokenLabel(availableCount = 8, skippedCount = 2),
        )
        assertEquals(
            "Select all available episodes, 1 not available will be skipped",
            detailSelectAllSpokenLabel(availableCount = 9, skippedCount = 1),
        )
        // None selectable (empty or all not available).
        assertEquals(
            "Select all, no episodes are available to select",
            detailSelectAllSpokenLabel(availableCount = 0, skippedCount = 0),
        )
        assertEquals(
            "Select all, no episodes are available to select",
            detailSelectAllSpokenLabel(availableCount = 0, skippedCount = 4),
        )

        // Painted count / painted prompt are the whole
        // carried truth; no saved warning is invented.
        assertNull(
            detailSelectEpisodesContinueSpokenLabel(
                selectedCount = 3, availableCount = 8,
            ),
        )
        assertNull(
            detailSelectEpisodesContinueSpokenLabel(
                selectedCount = 1, availableCount = 1,
            ),
        )
        assertNull(
            detailSelectEpisodesContinueSpokenLabel(
                selectedCount = 0, availableCount = 8,
            ),
        )
        // Nothing can be selected: say so plainly instead
        // of asking for a selection that cannot happen.
        assertEquals(
            "No episodes are available to download",
            detailSelectEpisodesContinueSpokenLabel(
                selectedCount = 0, availableCount = 0,
            ),
        )
    }

    @Test
    fun `step order stops painted silent painting unchanged`() {
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()

        // Helpers defined once each.
        for (helper in listOf(
            "detailSelectEpisodeRowSpokenLabel",
            "detailSelectAllSpokenLabel",
            "detailSelectEpisodesContinueSpokenLabel",
        )) {
            assertEquals(
                "$helper defined once",
                1,
                detail.split("internal fun $helper(").size - 1,
            )
        }

        val step = detail
            .substringAfter("when (seriesStep) {")
            .substringBefore("if (sheet.nextEpisodeRow == null")
        assertTrue("select step slice found", step.isNotEmpty())

        // Order: heading, notes, Select all, Clear, rows,
        // continue button, Back.
        val headingAt = step.indexOf("\"Select episodes · Season \$seasonNumber\"")
        val missingAt = step.indexOf("seasonMissingNote?.let")
        val skippedAt = step.indexOf("if (skippedCount > 0)")
        val selectAllAt = step.indexOf("\"Select all\"")
        val clearAt = step.indexOf("Text(\"Clear\")")
        val rowAt = step.indexOf("for (episode in seasonEpisodes")
        val continueAt = step.indexOf("val continueSpoken")
        val backAt = step.indexOf("Text(\"Back\")")
        assertTrue("heading first", headingAt in 0 until missingAt)
        assertTrue("missing before skipped", missingAt in 0 until skippedAt)
        assertTrue("skipped before select all", skippedAt in 0 until selectAllAt)
        assertTrue("select all before clear", selectAllAt in 0 until clearAt)
        assertTrue("clear before rows", clearAt in 0 until rowAt)
        assertTrue("rows before continue", rowAt in 0 until continueAt)
        assertTrue("continue before back", continueAt in 0 until backAt)

        // Row: one merged checkbox stop, name from helper,
        // checked state exact from the selection, disabled
        // truth stays on not-available rows, tap toggles
        // only downloadable rows.
        assertTrue(
            "row merged one stop",
            "Modifier.semantics(mergeDescendants = true)" in step,
        )
        assertTrue(
            "row name from helper",
            "contentDescription = detailSelectEpisodeRowSpokenLabel(" in step,
        )
        assertTrue("row checkbox role", "role = Role.Checkbox" in step)
        assertTrue(
            "checked state from toggle",
            "toggleableState = if (checked)" in step &&
                "ToggleableState.On" in step &&
                "ToggleableState.Off" in step,
        )
        assertTrue(
            "checked exact from selection",
            "val checked = episode.numberWithinSeason in selectedEpisodes" in step,
        )
        assertTrue("row disabled truth stays", "enabled = downloadable" in step)
        assertTrue("row tap guard stays", "if (downloadable) {" in step)

        // Checkbox: no separate tap, so no separate stop —
        // paint only inside the row stop.
        assertTrue("checkbox no own tap", "onCheckedChange = null" in step)
        assertFalse(
            "checkbox no own name",
            "Select Episode" in step,
        )

        // Painted heading texts, episode, not-available,
        // Select all and continue texts are silent where a
        // spoken name replaces them.
        assertTrue(
            "painted silent inside stops",
            step.split("clearAndSetSemantics { }").size - 1 >= 5,
        )

        // Select all / continue: spoken names only where
        // they add truth, counts from the real lists.
        assertTrue(
            "select all name from helper",
            "val selectAllSpoken = detailSelectAllSpokenLabel(" in step,
        )
        assertTrue(
            "select all counts real",
            "availableCount = downloadableEpisodes.size" in step &&
                "skippedCount = skippedCount" in step,
        )
        assertTrue(
            "continue name from helper",
            "val continueSpoken = detailSelectEpisodesContinueSpokenLabel(" in step,
        )
        assertTrue(
            "continue counts real",
            "selectedCount = selectedEpisodes.size" in step,
        )
        assertTrue(
            "spoken names attached",
            "contentDescription = selectAllSpoken" in step &&
                "contentDescription = continueSpoken" in step,
        )

        // No invented saved/size/quality speech in the step.
        assertFalse(
            "no invented step facts",
            "already saved" in step || "size not known" in step,
        )

        // Back returns to choice; no painted Close is
        // invented, dismiss stays the sheet's own request.
        assertTrue(
            "back returns to choice",
            "onClick = { seriesStep = \"choice\" }" in step,
        )
        assertFalse("no close invented", "Text(\"Close\")" in step)
        assertTrue(
            "dismiss stays sheet gesture",
            "onDismissRequest = onDismiss" in detail,
        )

        // Painting unchanged: heading/notes styles and
        // words, row shape/surface/height/padding, painted
        // episode/not-available words and styles, checkbox,
        // button heights and painted words.
        assertTrue(
            "heading style stays",
            "style = MaterialTheme.typography.titleMedium" in step,
        )
        assertTrue(
            "skipped words stay",
            "not available will be skipped." in step,
        )
        assertTrue("row shape stays", "shape = RoundedCornerShape(12.dp)" in step)
        assertTrue(
            "row surface stays",
            "color = MaterialTheme.colorScheme.surfaceVariant" in step,
        )
        assertTrue("row height stays", ".heightIn(min = 48.dp)" in step)
        assertTrue(
            "row padding stays",
            ".padding(horizontal = 12.dp)" in step,
        )
        assertTrue(
            "painted episode stays",
            "\"Episode \${episode.numberWithinSeason}\"" in step,
        )
        assertTrue(
            "episode style stays",
            "style = MaterialTheme.typography.bodyMedium" in step,
        )
        assertTrue(
            "painted not-available stays",
            "\"Not available — skipped\"" in step,
        )
        assertTrue(
            "not-available style stays",
            "style = MaterialTheme.typography.bodySmall" in step,
        )
        assertTrue(
            "painted select all stays",
            "\"Select all\"" in step,
        )
        assertTrue(
            "painted continue stays",
            "\"Select episodes to continue\"" in step,
        )
        assertTrue(
            "painted download count stays",
            "\"Download \${selectedEpisodes.size} episode\"" in step,
        )
        assertTrue(
            "continue enabled truth stays",
            "enabled = selectedEpisodes.isNotEmpty()" in step,
        )
        assertTrue(
            "batch targets sorted stay",
            "selectedEpisodes.sorted().map" in step &&
                "BatchEpisodeTarget(seasonNumber, it)" in step,
        )

        // Prior slice intact: episode download sheet helpers
        // still defined once in SeasonScreen.
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()
        for (helper in listOf(
            "episodeDownloadSheetRowSpokenLabel",
            "episodeDownloadSheetSelectSpokenLabel",
            "episodeDownloadSheetBatchSpokenLabel",
        )) {
            assertEquals(
                "prior $helper defined once",
                1,
                season.split("internal fun $helper(").size - 1,
            )
        }
    }
}
