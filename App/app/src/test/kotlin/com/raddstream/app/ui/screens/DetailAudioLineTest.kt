package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.channelLayoutLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Detail redesign (Nov 2026): one consolidated "Audio & Subtitles" line
 * under the synopsis, built from the prints' own data. Every branch of
 * [audioSubtitleLine] is pinned here.
 */
class DetailAudioLineTest {

    private fun print(
        releaseId: Int,
        languages: List<String>,
        subtitlesAvailable: Boolean = false,
        subtitleLangs: List<String> = emptyList(),
        subtitlesHardcoded: Boolean = false,
        channelLayout: String? = null,
    ) = RankedPrint(
        releaseId = releaseId,
        rawTitle = "copy",
        descriptor = ReleaseLabelParsing.describe(releaseTitle = "A Movie", quality = "720p")
            .copy(
                subtitlesAvailable = subtitlesAvailable,
                subtitlesHardcoded = subtitlesHardcoded,
                subtitleLangs = subtitleLangs,
                channelLayout = channelLayout ?: "unknown",
            ),
        languages = languages,
        sizeBytes = null,
        coverage = CoverageType.WHOLE_WORK,
        season = null,
        episodeFrom = null,
        episodeTo = null,
        links = emptyList(),
    )

    @Test
    fun audioAndSubtitlesJoinWithAMiddleDot() {
        assertEquals(
            "Dual audio · Hindi · Audio: Hindi, English · Subtitles: English",
            audioSubtitleLine(
                listOf(print(1, listOf("Hindi", "English"), subtitlesAvailable = true, subtitleLangs = listOf("English"))),
            ),
        )
    }

    @Test
    fun episodeSubLineIsOneStablePlainWordsLine() {
        // Frame-audit T6: "Hindi audio · English subtitles" —
        // resolution + audio + subtitles from the prints' structured
        // fields, never the raw release title.
        val episode = EpisodeGroup(
            season = 1,
            numberWithinSeason = 1,
            absoluteNumber = 1,
            title = "Show S01E01 1080p WEB-DL H264 Hindi ESubs",
            prints = listOf(
                print(
                    1, listOf("Hindi"),
                    subtitlesAvailable = true, subtitleLangs = listOf("English"),
                ),
            ),
        )
        assertEquals("Hindi audio · English subtitles", episodeSubLine(episode))
    }

    @Test
    fun episodeSubLineGuideTruth4634() {
        // Stranger S3E1: guide primary copy english+hindi audio,
        // subtitles proven-none — row must not borrow S1E1 subs
        // from a print aggregate.
        val episode = EpisodeGroup(
            season = 3,
            numberWithinSeason = 1,
            absoluteNumber = 18,
            title = "Chapter One: Suzie, Do You Copy?",
            prints = listOf(
                print(
                    1, listOf("Hindi", "English"),
                    subtitlesAvailable = true,
                    subtitleLangs = listOf("English", "Hindi", "Urdu"),
                ),
            ),
            guideUnitId = 34548,
            guideBands = listOf("1080p", "720p", "480p"),
            guideAudioLanguages = listOf("english", "hindi"),
            guideSubtitleLanguages = emptyList(),
            guideAudioTruth = "manifest_proven",
            guideSubtitleTruth = "manifest_proven_none",
        )
        assertEquals("Hindi, English audio \u00b7 no subtitles", episodeSubLine(episode))
    }

    @Test
    fun episodeSubLineDropsTheCodecAndFilenameWords() {
        // The same episode read "1080p WEB-DL · H264 · Hindi + …" on one
        // visit and "Episode 1 [Hindi Sub]" on the next — both are the raw
        // title winning by print order. The sub-line never carries them.
        val episode = EpisodeGroup(
            season = 1,
            numberWithinSeason = 2,
            absoluteNumber = 2,
            title = "Episode 2 [Hindi Sub]",
            prints = listOf(print(1, listOf("Hindi"))),
        )
        assertEquals("Hindi audio", episodeSubLine(episode))
    }

    @Test
    fun episodeSubLineIsNullWhenPrintsSayNothing() {
        val episode = EpisodeGroup(
            season = 1,
            numberWithinSeason = 3,
            absoluteNumber = 3,
            title = "Show S01E03",
            prints = emptyList(),
        )
        assertNull(episodeSubLine(episode))
    }

    @Test
    fun downloadSheetLanguageSummaryIsHonest() {
        fun episode(number: Int, languages: List<String>) = EpisodeGroup(
            season = 1,
            numberWithinSeason = number,
            absoluteNumber = number,
            title = null,
            prints = listOf(print(number, languages)),
        )
        assertEquals(
            "Hindi audio",
            downloadSheetLanguageSummary(
                listOf(episode(1, listOf("Hindi")), episode(2, listOf("Hindi"))),
            ),
        )
        assertEquals(
            "Mixed audio",
            downloadSheetLanguageSummary(
                listOf(episode(1, listOf("Hindi")), episode(2, listOf("Korean"))),
            ),
        )
        assertEquals(
            "Original audio",
            downloadSheetLanguageSummary(emptyList()),
        )
        // Season download header is audio only: subtitle languages
        // on the same episodes never enter the header line.
        val subtitled = listOf(
            EpisodeGroup(
                season = 1, numberWithinSeason = 1, absoluteNumber = 1,
                title = null,
                prints = listOf(
                    print(
                        11, listOf("Hindi"),
                        subtitlesAvailable = true,
                        subtitleLangs = listOf("English", "Urdu"),
                    ),
                ),
            ),
            EpisodeGroup(
                season = 1, numberWithinSeason = 2, absoluteNumber = 2,
                title = null,
                prints = listOf(
                    print(
                        12, listOf("Hindi"),
                        subtitlesAvailable = true,
                        subtitleLangs = listOf("English"),
                    ),
                ),
            ),
        )
        assertEquals("Hindi audio", downloadSheetLanguageSummary(subtitled))
        // Subtitles with no known audio still read Original audio,
        // never a subtitle language in the audio slot.
        val subsOnly = listOf(
            EpisodeGroup(
                season = 1, numberWithinSeason = 1, absoluteNumber = 1,
                title = null,
                prints = listOf(
                    print(
                        13, emptyList(),
                        subtitlesAvailable = true,
                        subtitleLangs = listOf("English"),
                    ),
                ),
            ),
        )
        assertEquals("Original audio", downloadSheetLanguageSummary(subsOnly))
    }

    @Test
    fun audioOnlyShowsAudio() {
        assertEquals("Audio: Hindi", audioSubtitleLine(listOf(print(1, listOf("Hindi")))))
    }

    @Test
    fun subtitlesOnlyShowsSubtitles() {
        assertEquals(
            "Subtitles: English",
            audioSubtitleLine(
                listOf(print(1, emptyList(), subtitlesAvailable = true, subtitleLangs = listOf("English"))),
            ),
        )
    }

    @Test
    fun neitherMeansNoLine() {
        assertNull(audioSubtitleLine(listOf(print(1, emptyList()))))
        assertNull(audioSubtitleLine(emptyList()))
    }

    @Test
    fun languagesDedupeAcrossPrintsInFirstSeenOrder() {
        assertEquals(
            "Dual audio · Hindi · Audio: Hindi, English, Urdu",
            audioSubtitleLine(
                listOf(
                    print(1, listOf("Hindi", "English")),
                    print(2, listOf("English", "Urdu")),
                ),
            ),
        )
    }

    @Test
    fun subtitleFlagWithoutLanguagesShowsNoSubtitles() {
        // A print that claims subtitles but names none contributes
        // nothing — the line never reads "Subtitles: " with an empty list.
        assertEquals(
            "Audio: Hindi",
            audioSubtitleLine(
                listOf(print(1, listOf("Hindi"), subtitlesAvailable = true, subtitleLangs = emptyList())),
            ),
        )
    }

    // Detail review (Nov 2026, P1): the first real surround layout
    // across the prints appends after the audio languages — "5.1" or
    // "7.1" only, never "unknown".

    @Test
    fun surroundLayoutAppendsAfterAudioLanguages() {
        assertEquals(
            "Dual audio · Hindi · Audio: Hindi, English · 5.1",
            audioSubtitleLine(
                listOf(print(1, listOf("Hindi", "English"), channelLayout = "5.1")),
            ),
        )
    }

    @Test
    fun sevenOneLayoutIsKept() {
        assertEquals(
            "Audio: Hindi · 7.1",
            audioSubtitleLine(listOf(print(1, listOf("Hindi"), channelLayout = "7.1"))),
        )
    }

    @Test
    fun stereoAndUnknownLayoutsAreHidden() {
        assertEquals(
            "Audio: Hindi",
            audioSubtitleLine(listOf(print(1, listOf("Hindi"), channelLayout = "2.0"))),
        )
        assertEquals(
            "Audio: Hindi",
            audioSubtitleLine(listOf(print(1, listOf("Hindi"), channelLayout = "unknown"))),
        )
    }

    @Test
    fun firstSurroundLayoutAcrossPrintsWins() {
        assertEquals(
            "Audio: Hindi · 5.1",
            audioSubtitleLine(
                listOf(
                    print(1, listOf("Hindi")),
                    print(2, listOf("Hindi"), channelLayout = "5.1"),
                ),
            ),
        )
        assertEquals(
            "Audio: Hindi · 7.1",
            audioSubtitleLine(
                listOf(
                    print(1, listOf("Hindi"), channelLayout = "7.1"),
                    print(2, listOf("Hindi"), channelLayout = "5.1"),
                ),
            ),
        )
    }

    @Test
    fun layoutIsNotShownOnSubtitlesOnlyLine() {
        // A surround layout is an audio fact — it never rides on a
        // subtitles-only line.
        assertEquals(
            "Subtitles: English",
            audioSubtitleLine(
                listOf(
                    print(
                        1,
                        emptyList(),
                        subtitlesAvailable = true,
                        subtitleLangs = listOf("English"),
                        channelLayout = "5.1",
                    ),
                ),
            ),
        )
    }

    @Test
    fun channelLayoutLabelKeepsSurroundOnly() {
        assertEquals("5.1", channelLayoutLabel("5.1"))
        assertEquals("7.1", channelLayoutLabel("7.1"))
        assertEquals("5.1", channelLayoutLabel(" 5.1 "))
        assertNull(channelLayoutLabel("2.0"))
        assertNull(channelLayoutLabel("unknown"))
        assertNull(channelLayoutLabel(null))
        assertNull(channelLayoutLabel(""))
    }

    @Test
    fun sevenOneIsParsedAsSevenOneNotFiveOne() {
        // The old parser mapped every 7.1 print to "5.1" — a 7.1 print
        // was mislabelled and the audio line could never say 7.1.
        assertEquals(
            "7.1",
            ReleaseLabelParsing.describe(releaseTitle = "A Movie 7.1", quality = "1080p").channelLayout,
        )
        assertEquals(
            "5.1",
            ReleaseLabelParsing.describe(releaseTitle = "A Movie 5.1", quality = "1080p").channelLayout,
        )
        assertEquals(
            "2.0",
            ReleaseLabelParsing.describe(releaseTitle = "A Movie Stereo", quality = "1080p").channelLayout,
        )
    }

    // "Unknown" labels (Nov 2026): the server's language lists carry the
    // literal words "Unknown" and "N/A" where a print's language was never
    // recorded — a missing value, not a language — so the line drops them
    // instead of printing "Audio: Unknown".

    @Test
    fun unknownAudioLanguagesAreDropped() {
        assertEquals(
            "Audio: Hindi",
            audioSubtitleLine(
                listOf(
                    print(1, listOf("Unknown", "Hindi", "N/A")),
                    print(2, listOf("unknown")),
                ),
            ),
        )
    }

    @Test
    fun unknownSubtitleLanguagesAreDropped() {
        assertEquals(
            "Subtitles: English",
            audioSubtitleLine(
                listOf(
                    print(1, emptyList(), subtitlesAvailable = true, subtitleLangs = listOf("Unknown", "English", "N/A")),
                ),
            ),
        )
    }

    @Test
    fun allUnknownLanguagesMeansNoLine() {
        assertNull(
            audioSubtitleLine(
                listOf(
                    print(1, listOf("Unknown"), subtitlesAvailable = true, subtitleLangs = listOf("N/A")),
                ),
            ),
        )
    }

    // Audit Detail #4 (Nov 2026): an audio language outside the work's
    // own languages is a dubbed track, and the row says so — otherwise
    // the row contradicts the header ("English" work, "Audio: Hindi").

    @Test
    fun nonOriginalAudioIsMarkedDubbed() {
        assertEquals(
            "Hindi dubbed · Audio: Hindi (dubbed)",
            audioSubtitleLine(
                listOf(print(1, listOf("Hindi"))),
                originalLanguages = listOf("English"),
            ),
        )
    }

    @Test
    fun originalAudioIsNotMarkedDubbed() {
        assertEquals(
            "Audio: Hindi",
            audioSubtitleLine(
                listOf(print(1, listOf("Hindi"))),
                originalLanguages = listOf("Hindi"),
            ),
        )
    }

    @Test
    fun mixedAudioMarksOnlyTheDubbedLanguage() {
        assertEquals(
            "Dual audio · Hindi · Audio: English, Hindi (dubbed)",
            audioSubtitleLine(
                listOf(print(1, listOf("English", "Hindi"))),
                originalLanguages = listOf("English"),
            ),
        )
    }

    @Test
    fun dubbedMarkingIsCaseInsensitive() {
        // The originals list arrives in the work's own casing; the
        // comparison lowercases both sides, and the printed word keeps
        // the print's casing.
        assertEquals(
            "Hindi dubbed · Audio: Hindi (dubbed)",
            audioSubtitleLine(
                listOf(print(1, listOf("Hindi"))),
                originalLanguages = listOf("english"),
            ),
        )
        assertEquals(
            "Hindi dubbed · Audio: Hindi (dubbed)",
            audioSubtitleLine(
                listOf(print(1, listOf("hindi"))),
                originalLanguages = listOf("English"),
            ),
        )
    }

    @Test
    fun unknownOriginalLanguagesMeanNoMarking() {
        // Empty originals means the work's languages are unknown — the
        // row must not guess that everything is dubbed.
        assertEquals(
            "Audio: Hindi",
            audioSubtitleLine(listOf(print(1, listOf("Hindi")))),
        )
    }

    @Test
    fun burnedInSubtitlesAreNamedBurnedIn() {
        // 3505: detail claimed "Subtitles: English", player said
        // "No subtitles yet" — burned-in is not a selectable track.
        assertEquals(
            "Audio: Hindi · Subtitles: English (burned-in)",
            audioSubtitleLine(
                listOf(
                    print(
                        1, listOf("Hindi"), subtitlesAvailable = true,
                        subtitleLangs = listOf("English"), subtitlesHardcoded = true,
                    ),
                ),
            ),
        )
    }
}
