package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.QualityOption
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.QualitySheetRow
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Language flaws lane 2 (25 Dec 2026): inline preview picks the
 * preferred audio track; a selected language with no copy at
 * the picked band shows a plain no-match band instead of a
 * silent fallback band/language move; an unknown-audio
 * download never claims the picked track in its footer; a
 * series dropdown reads the selected episode's own proof,
 * never the title-level catalog fallback.
 */
class LanguageFlaws2Test {

    private fun option(
        band: String = "720p",
        audio: List<String> = emptyList(),
    ) = QualityOption(
        band = band,
        title = band,
        streamId = "h-$band",
        playUrl = "http://example.invalid/play",
        sizeBytes = null,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        audioTracks = audio.map { WireTrack(language = it) },
        isProviderPage = false,
    )

    private fun row(band: String, audio: List<String>) = QualitySheetRow(
        band = band, title = band, sizeLine = null, dataPerHour = null,
        bestFor = null, copiesNote = null, isAuto = false,
        isRecommended = false, isLocked = false, isDead = false,
        isHls = false, isProviderPage = false, downloadNote = null,
        option = option(band, audio),
    )

    @Test
    fun inlinePreviewPicksPreferredAudio() {
        assertEquals("hi", detailInlineAudioTag("Hindi"))
        assertEquals("ko", detailInlineAudioTag("korean"))
        assertNull(detailInlineAudioTag("Original"))
        assertNull(detailInlineAudioTag(null))
        // All three publish sites (race winner, bundle copy,
        // stall-skip next copy) carry the Detail pick; the inline
        // player hands it to the track selector.
        val vm = src(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertEquals(
            3,
            vm.split("audioLanguage = effectiveDetailAudioPick()").size - 1,
        )
        val screen = src(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(screen.contains("setPreferredAudioLanguages(*audioTags.toTypedArray())"))
        assertTrue(screen.contains("detailInlineAudioTags(preview.audioLanguage)"))
    }

    @Test
    fun selectedLanguageNoMatchBandNotSilentFallback() {
        val rows = listOf(
            row("720p", listOf("korean")),
            row("1080p", listOf("hindi", "korean")),
        )
        val hindi = DetailLanguageChip("Hindi", "hindi")
        // Hindi at 720p: no exact copy, plain words, no move.
        assertNull(movieDownloadSelectedRow(rows, "720p", hindi))
        assertEquals(
            "Hindi is not available in 720p. " +
                "Pick another quality or language.",
            movieDownloadNoMatchNote(rows, "720p", hindi),
        )
        // Exact copy exists: no band.
        assertNull(movieDownloadNoMatchNote(rows, "1080p", hindi))
        // Auto with the language nowhere: named too.
        assertEquals(
            "Hindi is not available for this download. " +
                "Pick another language.",
            movieDownloadNoMatchNote(
                listOf(row("720p", listOf("korean"))), null, hindi,
            ),
        )
        // The silent moves are gone from the sheet.
        val screen = src(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertFalse(screen.contains("move language to a"))
        assertFalse(screen.contains("move quality"))
        assertTrue(screen.contains("movie-dl-language-no-match"))
    }

    @Test
    fun unknownAudioDownloadHonestNotSameTrackClaim() {
        val hindi = DetailLanguageChip("Hindi", "hindi")
        // Unknown inside audio: downloadable, footer says
        // Original — never the picked Hindi track claim.
        val unknown = option(audio = emptyList())
        assertTrue(movieDownloadChipMatches(unknown, hindi))
        assertEquals(
            "Original",
            movieDownloadFooterLanguageLabel(unknown, hindi),
        )
        val footer = movieDownloadFooterText(
            movieDownloadFooterLanguageLabel(unknown, hindi),
            "720p", 1_800_000_000L,
        )
        assertFalse(footer.contains("Hindi"))
        // Proven Hindi inside: the claim is true, name it.
        assertEquals(
            "Hindi",
            movieDownloadFooterLanguageLabel(
                option(audio = listOf("korean", "hindi")), hindi,
            ),
        )
        // Proven other audio reads its own name.
        assertEquals(
            "Korean",
            movieDownloadFooterLanguageLabel(
                option(audio = listOf("korean")), hindi,
            ),
        )
    }

    @Test
    fun titleFallbackNeedsEpisodeProof() {
        fun episode(guide: List<String>) = EpisodeGroup(
            season = 1, numberWithinSeason = 1, absoluteNumber = 1,
            title = "Pilot", prints = emptyList(),
            guideAudioLanguages = guide,
        )
        // Episode guide proof is the dropdown truth.
        assertEquals(
            listOf("hindi", "korean"),
            episodeProvenAudioLanguages(episode(listOf("Hindi", "Korean"))),
        )
        // No episode proof: empty, and the chips name only the
        // original — a title-level Hindi claim never paints.
        assertEquals(
            emptyList<String>(),
            episodeProvenAudioLanguages(episode(emptyList())),
        )
        assertEquals(emptyList<String>(), episodeProvenAudioLanguages(null))
        assertEquals(
            listOf("Korean"),
            detailLanguageChips(
                emptyList(), "Korean",
                fallbackAudioLanguages =
                    episodeProvenAudioLanguages(episode(emptyList())),
            ).map { it.label },
        )
        // Series wiring reads episode proof, not post.language.
        val screen = src(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(
            screen.contains(
                "fallbackAudioLanguages = episodeProvenAudioLanguages(detailEpisodeGroup)",
            ),
        )
    }

    private fun src(path: String): String {
        val candidates = listOf(
            File(path), File("App/$path"), File("../$path"), File("../../$path"),
        )
        return candidates.first { it.isFile }.readText()
    }
}
