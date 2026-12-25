package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.AudioCandidate
import com.raddstream.app.player.AudioTrackMatcher
import com.raddstream.app.player.QualityOption
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.ReleaseLayout
import com.raddstream.app.viewmodel.SeasonGroup
import com.raddstream.app.viewmodel.bestScopedPlayablePrintOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audio truth lane C (25 Dec 2026): any-language dropdown truth,
 * Hindi/Urdu pair consistency across warm/inline/download/player,
 * episode-proof union, warm scoped by the effective pick, and the
 * Original option clearing a locked pick.
 */
class AudioTruthLaneCTest {

    @Test
    fun anyLanguageNamesItselfNeverUnknown() {
        // Arabic was the Saiyaara duplicate language the old table
        // normalised to null: no chip, no pick, read as Original.
        assertEquals("arabic", WireText.normalizeLanguage("ar"))
        assertEquals("arabic", WireText.normalizeLanguage("ara"))
        assertEquals("Arabic", WireText.languageDisplayName("ar"))
        assertEquals("ukrainian", WireText.normalizeLanguage("ukr"))
        assertEquals("vietnamese", WireText.normalizeLanguage("vi"))
        assertEquals("dutch", WireText.normalizeLanguage("nld"))
        assertEquals("polish", WireText.normalizeLanguage("Polish"))
        assertEquals("malay", WireText.normalizeLanguage("msa"))
        assertEquals("khmer", WireText.normalizeLanguage("km"))
        assertEquals("cantonese", WireText.normalizeLanguage("yue"))
        assertEquals("hindi", WireText.normalizeLanguage("Hindi audio"))
        assertNull(WireText.normalizeLanguage("unknown"))
        assertNull(WireText.normalizeLanguage("none"))
        // Chips name the carried audio, never None/Eng Sub.
        val chips = detailLanguageChips(
            listOf(option(audio = listOf("ara", "fra"))), "french",
        )
        assertEquals(listOf("French", "Arabic"), chips.map { it.label })
    }

    @Test
    fun playerTagMatchesAnyLanguagePick() {
        val tracks = listOf(
            AudioCandidate("g0-t0", language = "fra", label = "French"),
            AudioCandidate("g0-t1", language = "ara", label = "Arabic"),
            AudioCandidate("g0-t2", language = "nld", label = "Dutch"),
        )
        assertEquals("g0-t1", AudioTrackMatcher.match(tracks, "Arabic"))
        assertEquals("g0-t2", AudioTrackMatcher.match(tracks, "dutch"))
        assertEquals("Arabic", AudioTrackMatcher.displayName("ar"))
        assertEquals("ar", AudioTrackMatcher.preferredAudioLanguageTag("Arabic"))
        // A bare code outside the table still tag-matches itself.
        val odd = listOf(AudioCandidate("g0-t0", language = "xyz"))
        assertEquals("g0-t0", AudioTrackMatcher.match(odd, "xyz"))
    }

    @Test
    fun hindiUrduPairConsistentEverywhere() {
        assertEquals("urdu", WireText.audioFallbackLanguage("hindi"))
        assertEquals("hindi", WireText.audioFallbackLanguage("urdu"))
        assertNull(WireText.audioFallbackLanguage("korean"))
        // Inline hands Media3 the ordered pair, like fullscreen.
        assertEquals(listOf("ur", "hi"), detailInlineAudioTags("urdu"))
        assertEquals(listOf("hi", "ur"), detailInlineAudioTags("hindi"))
        assertEquals(listOf("ko"), detailInlineAudioTags("korean"))
        assertEquals(emptyList<String>(), detailInlineAudioTags(null))
        assertEquals(emptyList<String>(), detailInlineAudioTags("Original"))
        // Download: Urdu pick, Hindi-only copy matches (player rule)
        // and the footer names Hindi, never a silent Urdu claim.
        val urdu = DetailLanguageChip("Urdu", "urdu")
        val hindiOnly = option(audio = listOf("hindi"))
        assertTrue(movieDownloadChipMatches(hindiOnly, urdu))
        assertEquals("Hindi", movieDownloadFooterLanguageLabel(hindiOnly, urdu))
        // No pair, no substitution: Korean copy never matches Urdu.
        assertFalse(movieDownloadChipMatches(option(audio = listOf("korean")), urdu))
    }

    @Test
    fun warmScopeAcceptsPairOnlyPrint() {
        val layout = ReleaseLayout(
            isSeriesLike = true,
            seasons = listOf(
                SeasonGroup(
                    1,
                    listOf(
                        EpisodeGroup(
                            1, 1, 1, "Pilot",
                            listOf(print(1, "720p", "Hindi"), print(2, "1080p", "Korean")),
                        ),
                    ),
                    emptyList(),
                ),
            ),
            workPrints = emptyList(), capabilities = emptyList(),
            officialPrintCount = 2, camPrintCount = 0, totalPrints = 2,
        )
        // Urdu pick warms the Hindi print (pair), not the Korean one.
        assertEquals(
            1,
            bestScopedPlayablePrintOf(layout, 1 to 1, "urdu", true, "720p")?.releaseId,
        )
        // A non-pair absent language still warms nothing known-other.
        assertNull(bestScopedPlayablePrintOf(layout, 1 to 1, "arabic", true, "720p"))
    }

    @Test
    fun episodeChipsUnionEpisodeProofOnly() {
        val episode = EpisodeGroup(
            season = 1, numberWithinSeason = 1, absoluteNumber = 1,
            title = "Pilot",
            prints = listOf(
                print(1, "1080p", "Korean"),
                print(2, "720p", "Arabic"),
            ),
            guideAudioLanguages = listOf("Korean"),
        )
        // Arabic copy of THIS episode is pickable even though the
        // guide primary copy is Korean only.
        assertEquals(
            listOf("korean", "arabic"),
            episodeProvenAudioLanguages(episode),
        )
    }

    @Test
    fun warmScopedByEffectivePickAndOriginalClears() {
        val vm = src(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(vm.contains("val warmAudio = requestedOpenAudio ?: effectiveDetailAudioPick()"))
        assertTrue(vm.contains("scopedDetailPrints(_uiState.value.layout, scope, warmAudio)"))
        assertTrue(vm.contains("if (language.isBlank())"))
        assertTrue(vm.contains("openAudioLanguage = null, inlinePreview = null"))
        val screen = src(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(screen.contains("setPreferredAudioLanguages(*audioTags.toTypedArray())"))
    }

    private fun option(audio: List<String>) = QualityOption(
        band = "720p", title = "720p", streamId = "h-720p",
        playUrl = "http://example.invalid/play", sizeBytes = null,
        backupHandles = emptyList(), playsHere = true, resumable = true,
        copies = 1, audioTracks = audio.map { WireTrack(language = it) },
        isProviderPage = false,
    )

    private fun print(id: Int, quality: String, language: String) = RankedPrint(
        releaseId = id,
        rawTitle = "copy $id",
        descriptor = ReleaseLabelParsing.describe("Title $quality WEB-DL", quality),
        languages = listOf(language),
        sizeBytes = null,
        coverage = CoverageType.WHOLE_WORK,
        season = null, episodeFrom = null, episodeTo = null,
        links = listOf(
            RankedLink(
                streamId = "h-$id", linkId = id,
                health = LinkState.ACTIVE, ephemeral = false, resumable = true,
                playUrl = "http://example.invalid/play/$id", label = "Fast direct",
                kind = "direct", playability = Playability.STREAM, score = 100,
            ),
        ),
    )

    private fun src(path: String): String {
        val candidates = listOf(
            File(path), File("App/$path"), File("../$path"), File("../../$path"),
        )
        return candidates.first { it.isFile }.readText()
    }
}
