package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Episode download sheet speech (23 Dec 2026): TalkBack order
 * in the sheet is the title, the hint, then each row and its
 * checkbox, then the batch Download button where a selection
 * exists. The row, its painted episode/size texts, the
 * checkbox and the Saved tick were separate stops — the
 * checkbox unnamed (which episode?), the row tap unnamed, and
 * "Saved" heard apart from the episode it belongs to, while a
 * saved row still read as a fresh download. Now the row is
 * one plain stop (episode, size or size-not-known, saved),
 * with download tap words only where not saved; the checkbox
 * is its own named stop whose checked state speaks from the
 * toggle itself; the painted texts and tick are silent; the
 * batch button speaks as painted unless the selection holds
 * saved episodes, which it then names; an empty sheet says
 * no episodes are available instead of the tap hint. No
 * quality, audio or subtitle words are invented — the sheet
 * paints none. There is no painted Close button; dismiss
 * stays the sheet gesture and Back. Painting — row shape,
 * surface, texts, tick, button — is unchanged.
 */
class EpisodeDownloadSheetSpokenTest {

    @Test
    fun `row one plain stop size and saved truth`() {
        assertEquals(
            "Episode 3, size 700 MB",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = 700_000_000L, downloaded = false),
        )
        assertEquals(
            "Episode 3, size 1.4 GB",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = 1_400_000_000L, downloaded = false),
        )
        // Unknown size is said plainly, never silent and never
        // invented; zero and negative are unknown, not a size.
        assertEquals(
            "Episode 3, size not known",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = null, downloaded = false),
        )
        assertEquals(
            "Episode 3, size not known",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = 0L, downloaded = false),
        )
        assertEquals(
            "Episode 3, size not known",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = -5L, downloaded = false),
        )
        // Saved rides in the same stop, hiding nothing.
        assertEquals(
            "Episode 3, size 700 MB, saved",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = 700_000_000L, downloaded = true),
        )
        assertEquals(
            "Episode 3, size not known, saved",
            episodeDownloadSheetRowSpokenLabel(3, sizeBytes = null, downloaded = true),
        )
        // The painted size carries no estimate mark and the row
        // model no size-truth flag, so speech upgrades it to
        // neither exact nor about, and invents no other fact.
        for (downloaded in listOf(true, false)) {
            val label = episodeDownloadSheetRowSpokenLabel(3, 700_000_000L, downloaded)
            assertFalse("no estimate upgrade", "about" in label || "≈" in label || "~" in label)
            assertFalse("no exact upgrade", "exact" in label)
            assertFalse(
                "no invented facts",
                "quality" in label || "audio" in label || "subtitle" in label ||
                    "checked" in label || "selected" in label,
            )
        }
    }

    @Test
    fun `row tap and checkbox distinct saved never promises download`() {
        assertEquals(
            "Download Episode 3",
            episodeDownloadSheetRowActionLabel(3, downloaded = false),
        )
        // Saved: the tap stays, the download promise goes.
        assertNull(episodeDownloadSheetRowActionLabel(3, downloaded = true))

        assertEquals(
            "Select Episode 3 for batch download",
            episodeDownloadSheetSelectSpokenLabel(3, downloaded = false),
        )
        assertEquals(
            "Select Episode 3 for batch download, already saved",
            episodeDownloadSheetSelectSpokenLabel(3, downloaded = true),
        )
        // Checked state is the toggle's own speech, exact —
        // never baked into the label where it would double or
        // go stale.
        for (downloaded in listOf(true, false)) {
            val label = episodeDownloadSheetSelectSpokenLabel(3, downloaded)
            assertFalse("checked state not in words", "checked" in label)
            assertFalse("selected state not in words", "selected" in label)
        }
    }

    @Test
    fun `batch button painted truth plus saved count`() {
        // No saved in the selection: painted words are the
        // whole truth, spoken as painted.
        assertNull(episodeDownloadSheetBatchSpokenLabel(1, savedSelectedCount = 0))
        assertNull(episodeDownloadSheetBatchSpokenLabel(3, savedSelectedCount = 0))
        assertNull(episodeDownloadSheetBatchSpokenLabel(0, savedSelectedCount = 0))
        assertEquals(
            "Download 1 episode, 1 already saved",
            episodeDownloadSheetBatchSpokenLabel(1, savedSelectedCount = 1),
        )
        assertEquals(
            "Download 3 episodes, 1 already saved",
            episodeDownloadSheetBatchSpokenLabel(3, savedSelectedCount = 1),
        )
        assertEquals(
            "Download 3 episodes, 3 already saved",
            episodeDownloadSheetBatchSpokenLabel(3, savedSelectedCount = 3),
        )
    }

    @Test
    fun `sheet order stops painted silent painting unchanged`() {
        val season = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SeasonScreen.kt",
        ).readText()

        // Helpers defined once each.
        for (helper in listOf(
            "episodeDownloadSheetRowSpokenLabel",
            "episodeDownloadSheetRowActionLabel",
            "episodeDownloadSheetSelectSpokenLabel",
            "episodeDownloadSheetBatchSpokenLabel",
        )) {
            assertEquals(
                "$helper defined once",
                1,
                season.split("internal fun $helper(").size - 1,
            )
        }

        val sheet = season
            .substringAfter("@Composable\ninternal fun EpisodeDownloadSheet(")
            .substringBefore("/**\n * Episode download sheet row speech")
        assertTrue("sheet slice found", sheet.isNotEmpty())

        // Order: title, hint, rows, batch button.
        val titleAt = sheet.indexOf("R.string.detail_download_episode)")
        val hintAt = sheet.indexOf("R.string.detail_download_episode_hint")
        val rowAt = sheet.indexOf("for (row in rows)")
        val batchAt = sheet.indexOf("if (selected.isNotEmpty())")
        assertTrue("title before hint", titleAt in 0 until hintAt)
        assertTrue("hint before rows", hintAt in 0 until rowAt)
        assertTrue("rows before batch button", rowAt in 0 until batchAt)

        // Empty sheet: honest not-available once, tap hint not
        // spoken over zero rows.
        assertTrue(
            "empty sheet honest",
            "contentDescription = \"No episodes are available to download\"" in sheet,
        )
        assertTrue("empty gate stays", "if (rows.isEmpty())" in sheet)

        // Row: one plain stop, download tap words from the
        // saved-aware helper, role stays, never disabled.
        assertTrue(
            "row name from helper",
            "contentDescription = episodeDownloadSheetRowSpokenLabel(" in sheet,
        )
        assertTrue(
            "row tap words from helper",
            "onClickLabel = episodeDownloadSheetRowActionLabel(" in sheet,
        )
        assertTrue("row role stays", "role = Role.Button" in sheet)
        assertFalse("row never disabled", "enabled =" in sheet)
        assertTrue("row tap stays", "onClick = { onDownloadOne(row) }" in sheet)

        // Checkbox: its own stop, checked state exact from the
        // selection, toggle tap unchanged.
        assertTrue(
            "checkbox name from helper",
            "contentDescription = episodeDownloadSheetSelectSpokenLabel(" in sheet,
        )
        assertTrue(
            "checked state exact",
            "checked = selected.contains(key)" in sheet,
        )
        assertTrue("checkbox tap stays", "onCheckedChange = { onToggle(row) }" in sheet)

        // Painted episode, size, tick and (where overridden)
        // batch text are silent inside their stops; the tick
        // carries no "Saved" stop of its own.
        assertTrue(
            "painted silent inside stops",
            sheet.split("clearAndSetSemantics { }").size - 1 >= 3,
        )
        assertFalse("no tick stop", "contentDescription = \"Saved\"" in sheet)

        // Batch button: saved count from the rows actually
        // selected, spoken name only where it adds truth.
        assertTrue(
            "batch name from helper",
            "val batchSpoken = episodeDownloadSheetBatchSpokenLabel(" in sheet,
        )
        assertTrue(
            "saved count is selected rows only",
            "it.downloaded && selected.contains(it.season to it.episode)" in sheet,
        )
        assertTrue(
            "batch name attached",
            "contentDescription = batchSpoken" in sheet,
        )

        // No invented facts anywhere in the sheet's speech.
        assertFalse(
            "no invented sheet facts",
            "quality" in sheet.substringAfter("for (row in rows)") &&
                "Choose quality" in sheet,
        )

        // Painting unchanged: sheet padding, title/hint styles,
        // row shape/surface/height, episode/size styles, tick,
        // batch button shape/height/words.
        assertTrue("sheet padding stays", ".padding(horizontal = 16.dp)" in sheet)
        assertTrue("sheet bottom padding stays", ".padding(bottom = 24.dp)" in sheet)
        assertTrue(
            "title style stays",
            "style = MaterialTheme.typography.titleLarge" in sheet,
        )
        assertTrue("row height stays", ".heightIn(min = 48.dp)" in sheet)
        assertTrue("row shape stays", ".clip(RoundedCornerShape(12.dp))" in sheet)
        assertTrue(
            "row surface stays",
            ".background(MaterialTheme.colorScheme.surfaceVariant)" in sheet,
        )
        assertTrue(
            "painted episode stays",
            "text = \"Episode \${row.episode}\"" in sheet,
        )
        assertTrue(
            "episode style stays",
            "style = MaterialTheme.typography.titleMedium" in sheet,
        )
        assertTrue(
            "painted size stays",
            "text = QualityOption.formatBytes(size)" in sheet,
        )
        assertTrue(
            "size style stays",
            "style = MaterialTheme.typography.bodySmall" in sheet,
        )
        assertTrue("tick condition stays", "if (row.downloaded)" in sheet)
        assertTrue("tick padding stays", ".padding(end = 16.dp)" in sheet)
        assertTrue("tick size stays", ".size(18.dp)" in sheet)
        assertTrue(
            "tick jade stays",
            "tint = MaterialTheme.colorScheme.primary" in sheet,
        )
        assertTrue("batch shape stays", "shape = RaddTokens.Shape.Pill" in sheet)
        assertTrue(
            "painted batch words stay",
            "\"Download \${selected.size} episode" in sheet,
        )
    }
}
