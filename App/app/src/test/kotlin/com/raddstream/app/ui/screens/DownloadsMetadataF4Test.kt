package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.DownloadMetadataSnapshot
import com.raddstream.app.network.models.Post
import com.raddstream.app.viewmodel.keptDownloadMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F4 (27 Dec 2026): Downloads Kept metadata + languageLine display.
 * Real snapshot truth only — null paints nothing, a language the row
 * already names never reads twice, a year the title already carries
 * never reads twice, and a Kept snapshot built from the cached post
 * never borrows the work's languages as the saved copy's tracks.
 */
class DownloadsMetadataF4Test {

    private val snap = DownloadMetadataSnapshot(
        year = 2026,
        genre = "Action",
        audioLanguages = listOf("Hindi"),
        subtitleLanguages = listOf("English"),
    )

    @Test
    fun nullMetadataLeavesTagLineUnchanged() {
        assertEquals(
            emptyList<String>(),
            downloadMetadataSegments("Dune", "Original", null),
        )
        assertEquals(
            "S1 E3 \u00b7 Hindi \u00b7 480p \u00b7 700 MB",
            downloadRowTagLine(
                "S1 E3", "480p", 700_000_000L,
                languageLabel = "Hindi",
                metaSegments = downloadMetadataSegments("Dune", "Hindi", null),
            ),
        )
    }

    @Test
    fun duplicateYearStripsWhenTitleCarriesIt() {
        assertEquals(
            listOf("Action", "Audio: Hindi \u00b7 Subtitles: English"),
            downloadMetadataSegments("Dune (2026)", "Original", snap),
        )
        assertEquals(
            listOf("2026 \u00b7 Action", "Audio: Hindi \u00b7 Subtitles: English"),
            downloadMetadataSegments("Dune", "Original", snap),
        )
    }

    @Test
    fun namedAudioNeverReadsTwice() {
        // Label already proved Hindi: no language segment at all.
        assertEquals(
            listOf("2026 \u00b7 Action"),
            downloadMetadataSegments("Dune", "Hindi", snap),
        )
        // Eng Sub already named beside Original: same, per F4 spec.
        assertEquals(
            listOf("2026 \u00b7 Action"),
            downloadMetadataSegments("Dune", "Original Eng Sub", snap),
        )
    }

    @Test
    fun languageLinePaintsWhenLabelProvedNothing() {
        assertTrue(
            downloadMetadataSegments("Dune", "Original", snap)
                .contains("Audio: Hindi \u00b7 Subtitles: English"),
        )
        assertTrue(
            downloadMetadataSegments("Dune", null, snap)
                .contains("Audio: Hindi \u00b7 Subtitles: English"),
        )
        // Full tag line: episode \u00b7 language \u00b7 quality \u00b7 size \u00b7 meta \u00b7 tracks.
        assertEquals(
            "Original \u00b7 720p \u00b7 700 MB \u00b7 2026 \u00b7 Action" +
                " \u00b7 Audio: Hindi \u00b7 Subtitles: English",
            downloadRowTagLine(
                null, "720p", 700_000_000L,
                languageLabel = "Original",
                metaSegments = downloadMetadataSegments("Dune", "Original", snap),
            ),
        )
    }

    @Test
    fun keptMetadataFromCachedPostIsWorkTruthOnly() {
        assertNull(keptDownloadMetadata(null))
        assertNull(keptDownloadMetadata(Post(id = 7, title = "Dune")))
        val kept = keptDownloadMetadata(
            Post(
                id = 7,
                title = "Dune",
                year = 2026,
                genres = "Action, Drama",
                imdbRating = "8.1",
                contentType = "movie",
                originalLanguage = "Korean",
                castNames = "A One, B Two",
            ),
        )!!
        assertEquals("2026 \u00b7 Action \u00b7 \u2605 8.1", kept.metaLine())
        assertEquals(listOf("A One", "B Two"), kept.castNames)
        // The work's languages are not the saved copy's tracks.
        assertTrue(kept.audioLanguages.isEmpty())
        assertTrue(kept.subtitleLanguages.isEmpty())
        assertNull(kept.languageLine())
    }
}
