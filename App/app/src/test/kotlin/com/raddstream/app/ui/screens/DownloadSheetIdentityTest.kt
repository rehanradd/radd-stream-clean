package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.HlsFilePlaylist
import com.raddstream.app.data.downloads.HlsFileVariant
import com.raddstream.app.data.downloads.HlsMediaRendition
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.viewmodel.QualitySheetRow
import com.raddstream.app.viewmodel.downloadIdentityLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B (1 Jan 2027): download-sheet identity — the quality and
 * language chips shown, the Start footer, and the saved copy are
 * one and the same. Device evidence (Morbius, v66/15866bea):
 * Hindi chip selected over a 480p unknown-audio copy while Start
 * said "Original · 480p", and a 480p Quality-sheet pick reopened
 * the download sheet at 1080p/1.4 GB.
 */
class DownloadSheetIdentityTest {

    private fun option(band: String, audio: List<String>) = QualityOption(
        band = band, title = band, streamId = "h-$band-$audio",
        playUrl = null, sizeBytes = 703_000_000L,
        backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1,
        audioLanguages = audio, subtitleLanguages = emptyList(),
        isProviderPage = false,
    )

    private fun row(band: String, audio: List<String>) = QualitySheetRow(
        band = band, title = band, sizeLine = "703 MB",
        dataPerHour = null, bestFor = null, copiesNote = null,
        isAuto = false, isRecommended = false,
        isLocked = false, isDead = false, isHls = false,
        isProviderPage = false, downloadNote = null,
        option = option(band, audio),
    )

    // Morbius shape: Hindi proven only on the 1080p copy; the
    // 720p/480p copies carry unknown audio (shown Original).
    private val rows = listOf(
        row("1080p", listOf("hindi", "english", "french")),
        row("720p", emptyList()),
        row("480p", emptyList()),
    )
    private val hindi = DetailLanguageChip("Hindi", "hindi")

    @Test fun hindiPickOverUnknown480ShowsOriginalEverywhere() {
        val chips = movieDownloadLanguageChips(rows, "english")
        assertTrue(chips.any { it.label == "Original" })
        val selected = movieDownloadSelectedRow(rows, "480p", hindi)
        assertEquals("480p", selected?.band)
        val effective = movieDownloadEffectiveChip(chips, hindi, selected, "english")
        // Chip paint, footer and saved identity all say Original.
        assertEquals("Original", effective?.label)
        assertEquals(
            "\u21e9 Start Download \u00b7 Original \u00b7 480p \u00b7 703 MB",
            movieDownloadFooterText(effective?.label, "480p", 703_000_000L),
        )
        assertTrue(
            downloadIdentityLine(selected!!.option!!).contains("Original"),
        )
        // And the sheet says why, naming the band that has Hindi.
        assertEquals(
            "Hindi isn't confirmed in 480p — this copy will save " +
                "as Original. Pick 1080p for Hindi.",
            movieDownloadLanguageNote(rows, "480p", hindi, selected, effective),
        )
    }

    @Test fun qualityPickIsHonouredIntoDownloadSheet() {
        // Picked 480p in the Quality sheet: download opens on 480p,
        // never reset to the top 1080p row.
        assertEquals(
            "480p",
            movieDownloadSheetInitialPick(
                rows, selectedBand = "480p", recommendedBand = "1080p",
            ),
        )
        // Auto pick stays Auto; the footer names the real band.
        assertNull(
            movieDownloadSheetInitialPick(
                rows, selectedBand = LadderForScope.AUTO,
                recommendedBand = "720p",
            ),
        )
        // No carried pick keeps the recommended band; batch keeps
        // its recommended cap even when a pick exists.
        assertEquals(
            "720p",
            movieDownloadSheetInitialPick(rows, recommendedBand = "720p"),
        )
        assertEquals(
            "720p",
            movieDownloadSheetInitialPick(
                rows, selectedBand = "480p", recommendedBand = "720p",
                isBatch = true,
            ),
        )
    }

    @Test fun autoWithHindiPickSavesTheHindiCopy() {
        // Auto band is 720p (unknown audio) but Hindi is proven at
        // 1080p: the language pick wins, never silent Original.
        val selected = movieDownloadSelectedRow(
            rows, null, hindi, autoBand = "720p",
        )
        assertEquals("1080p", selected?.band)
        val chips = movieDownloadLanguageChips(rows, "english")
        val effective = movieDownloadEffectiveChip(chips, hindi, selected, "english")
        assertEquals("Hindi", effective?.label)
        assertNull(
            movieDownloadLanguageNote(rows, null, hindi, selected, effective),
        )
    }

    @Test fun autoWithOriginalPickSavesRecommendedBandAsOriginal() {
        val original = DetailLanguageChip("Original", "")
        val selected = movieDownloadSelectedRow(
            rows, null, original, autoBand = "720p",
        )
        assertEquals("720p", selected?.band)
        val chips = movieDownloadLanguageChips(rows, "english")
        assertEquals(
            "Original",
            movieDownloadEffectiveChip(chips, original, selected, "english")?.label,
        )
    }

    @Test fun provenPickAndProvenMismatchStayExact() {
        val english = DetailLanguageChip("English", "english")
        val selected = movieDownloadSelectedRow(rows, "1080p", english)
        val chips = movieDownloadLanguageChips(rows, "english")
        val effective = movieDownloadEffectiveChip(chips, english, selected, "english")
        assertEquals("English", effective?.label)
        assertNull(
            movieDownloadLanguageNote(rows, "1080p", english, selected, effective),
        )
        // Proven different language at the picked band: no copy,
        // no Start, plain no-match words (unchanged rule).
        val englishOnly = listOf(row("1080p", listOf("english")))
        assertNull(movieDownloadSelectedRow(englishOnly, "1080p", hindi))
        assertEquals(
            "Hindi is not available in 1080p. " +
                "Pick another quality or language.",
            movieDownloadLanguageNote(englishOnly, "1080p", hindi, null, hindi),
        )
    }

    @Test fun hindiAndEnglishSubtitlesSavedByDefaultWhereTheyExist() {
        fun sub(lang: String, uri: String) = HlsMediaRendition(
            type = "SUBTITLES", groupId = "sub", name = lang,
            language = lang, uri = uri, isDefault = false,
        )
        val renditions = listOf(
            HlsMediaRendition(
                type = "AUDIO", groupId = "aud", name = "Hindi",
                language = "hi", uri = "audio-hi.m3u8", isDefault = true,
            ),
            sub("fr", "sub-fr.m3u8"),
            sub("en", "sub-en.m3u8"),
            sub("hi", "sub-hi.m3u8"),
        )
        val variant = HlsFileVariant(
            bandwidth = 1_000_000L, uri = "v.m3u8",
            width = 854, height = 480,
            audioGroup = "aud", subtitlesGroup = "sub",
        )
        val saved = HlsFilePlaylist.renditionsForVariant(renditions, variant)
            .map { it.uri }
        assertTrue(saved.contains("sub-hi.m3u8"))
        assertTrue(saved.contains("sub-en.m3u8"))
    }
}
