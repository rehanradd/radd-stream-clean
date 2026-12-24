package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.AudioTrackLabelPolicy
import com.raddstream.app.player.AudioTrackPolicy
import com.raddstream.app.player.AudioTrackRow
import com.raddstream.app.player.CcSheetPolicy
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.viewmodel.QualitySheetRow
import com.raddstream.app.viewmodel.copyAudioSubtitleLine
import com.raddstream.app.viewmodel.effectiveAudioPick
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner language rule 25 Dec 02:00-02:02 PKT, track-switch proof:
 * audio is never None; Detail dropdown is audio only (dub
 * Hindi/Urdu/Punjabi when available, else the original language
 * by name from metadata — Chinese/Japanese/Thai/English/
 * Russian/Italian/German/… — else Original); subtitles live
 * only in player CC (None when unavailable); Eng Sub is proven
 * subtitle truth beside the audio, never instead of it; the
 * shown language is the actual inside-video audio, and changing
 * the dropdown really changes the player track in the same copy,
 * with Download on the same track. Pure helpers + source pins;
 * device playback itself is Limrun proof, owed separately.
 */
class LanguageRuleTrackSwitchTest {

    private fun option(
        band: String = "720p",
        audio: List<String> = emptyList(),
        subtitles: List<String> = emptyList(),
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
        subtitleTracks = subtitles.map { WireTrack(language = it) },
        isProviderPage = false,
    )

    @Test
    fun detailDropdownAudioOnlyDubThenOriginalByName() {
        val chips = detailLanguageChips(
            listOf(option(audio = listOf("Korean", "Hindi"), subtitles = listOf("English"))),
            originalLanguage = "Korean",
        )
        assertEquals(listOf("Hindi", "Korean"), chips.map { it.label })
        assertEquals(listOf("hindi", "korean"), chips.map { it.audio })
        // Urdu/Punjabi dub leads; original metadata names the rest.
        assertEquals(
            listOf("Urdu", "Thai"),
            detailLanguageChips(
                listOf(option(audio = listOf("Thai", "Urdu"))),
                originalLanguage = "Thai",
            ).map { it.label },
        )
        for (lang in listOf(
            "Chinese", "Japanese", "Thai", "English",
            "Russian", "Italian", "German", "Hindi", "Urdu", "Punjabi",
        )) {
            assertEquals(
                listOf(lang),
                detailLanguageChips(emptyList(), lang).map { it.label },
            )
        }
        // Unknown metadata: Original, never None, never empty.
        val unknown = detailLanguageChips(emptyList(), null)
        assertEquals(listOf("Original"), unknown.map { it.label })
        assertEquals("Original", detailLanguageDropdownLabel(unknown, null))
    }

    @Test
    fun shownAudioIsActualInsideVideoNoFakeDub() {
        // Catalog claims Hindi, proven copy carries Korean only:
        // the dropdown must not paint the fake Hindi.
        val chips = detailLanguageChips(
            listOf(option(audio = listOf("Korean"))),
            originalLanguage = "Korean",
            fallbackAudioLanguages = listOf("Hindi", "Korean"),
        )
        assertEquals(listOf("Korean"), chips.map { it.label })
        // Effective pick likewise never names an uncarried language
        // when proof exists.
        assertEquals(
            "korean",
            effectiveAudioPick(
                candidates = listOf("hindi", "Hindi"),
                provenLanguages = listOf("Korean"),
                originalLanguage = "Korean",
            ),
        )
        assertEquals(
            "hindi",
            effectiveAudioPick(
                candidates = listOf(null, "Hindi"),
                provenLanguages = listOf("Korean", "Hindi"),
                originalLanguage = "Korean",
            ),
        )
        assertNull(
            effectiveAudioPick(
                candidates = listOf(null),
                provenLanguages = emptyList(),
                originalLanguage = null,
            ),
        )
    }

    @Test
    fun dropdownChangeReallySwitchesPlayerTrackSameCopy() {
        // One copy, two inside tracks: Hindi dub + Korean original.
        val rows = listOf(
            AudioTrackRow(id = "ko", language = "ko", label = "Korean", selected = true),
            AudioTrackRow(id = "hi", language = "hi", label = "Hindi"),
        )
        // Dropdown pick Hindi -> player selects the Hindi track.
        assertEquals("hi", AudioTrackPolicy.pickPreferredForced(rows, "hindi"))
        // Dropdown change to Korean -> same copy, Korean track.
        assertEquals("ko", AudioTrackPolicy.pickPreferredForced(rows, "korean"))
        // The pick rides Detail -> player route, outranking settings
        // through the manual-pick guard (source pins).
        assertTrue(
            Screen.Player.createRoute("handle", "Title", "korean")
                .contains("audio=korean"),
        )
        assertEquals(
            "player/handle/Title",
            Screen.Player.createRoute("handle", "Title"),
        )
        val playerVm = src(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(playerVm.contains("fun applyDetailAudioPick"))
        assertTrue(playerVm.contains("manualAudioLanguage = pick"))
        assertTrue(
            playerVm.contains("manualAudioLanguage ?: state.preferredAudioLanguage"),
        )
        val detailVm = src(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(detailVm.contains("effectiveDetailAudioPick()"))
        assertFalse(detailVm.contains("fun selectEngSub"))
    }

    @Test
    fun downloadSameTrackAsDropdownPick() {
        fun row(band: String, audio: List<String>) = QualitySheetRow(
            band = band, title = band, sizeLine = null, dataPerHour = null,
            bestFor = null, copiesNote = null, isAuto = false,
            isRecommended = false, isLocked = false, isDead = false,
            isHls = false, isProviderPage = false, downloadNote = null,
            option = option(band, audio),
        )
        val korean720 = row("720p", listOf("korean"))
        val hindi720 = row("720p", listOf("hindi", "korean"))
        val rows = listOf(korean720, hindi720)
        // Hindi pick downloads the copy carrying Hindi, same band.
        assertEquals(
            hindi720,
            movieDownloadSelectedRow(rows, "720p", DetailLanguageChip("Hindi", "hindi")),
        )
        // Korean pick may take the Korean copy.
        assertEquals(
            korean720,
            movieDownloadSelectedRow(rows, "720p", DetailLanguageChip("Korean", "korean")),
        )
        // Download card line names inside audio only.
        assertEquals(
            "Audio: Hindi (dubbed), Korean",
            copyAudioSubtitleLine(
                option(audio = listOf("Korean", "Hindi")),
                originalLanguages = listOf("Korean"),
            ),
        )
        assertEquals("Audio: Original", copyAudioSubtitleLine(option()))
        // Saved download row: audio named, Eng Sub beside it only.
        assertEquals("Hindi", downloadLanguageLabel("Dune", "720p · Hindi"))
        assertEquals(
            "Korean Eng Sub",
            downloadLanguageLabel("Dune", "720p · Korean · Eng Sub"),
        )
        assertEquals(
            "Original Eng Sub",
            downloadLanguageLabel("Dune", "720p", listOf("subtitles.en")),
        )
        assertEquals("Original", downloadLanguageLabel("Dune", "720p"))
    }

    @Test
    fun cardsAudioAlwaysNamedEngSubBesideAudioOnly() {
        assertEquals(
            "Hindi",
            WireText.cardBadgeLabel(listOf("korean", "hindi"), true, listOf("korean")),
        )
        assertEquals(
            "Korean Eng Sub",
            WireText.cardBadgeLabel(listOf("korean"), true, listOf("korean")),
        )
        assertEquals(
            "Chinese",
            WireText.cardBadgeLabel(emptyList(), false, listOf("Chinese")),
        )
        assertEquals(
            "Original Eng Sub",
            WireText.cardBadgeLabel(emptyList(), true, emptyList()),
        )
        assertEquals(
            "Original",
            WireText.cardBadgeLabel(emptyList(), false, emptyList()),
        )
        assertEquals(
            "English",
            WireText.cardBadgeLabel(listOf("english"), true, listOf("english")),
        )
    }

    @Test
    fun playerCcSubtitleNoneAudioNeverNone() {
        // No subtitle track: CC sheet carries the None row.
        val plan = CcSheetPolicy.plan(tracksKnown = true, subtitleTrackCount = 0)
        assertTrue(CcSheetPolicy.Row.NO_SUBTITLES in plan.rows)
        val strings = src("app/src/main/res/values/strings.xml")
        assertTrue(strings.contains("<string name=\"player_subtitle_none\">None</string>"))
        // One None name only: duplicate player_* values drift
        // (PlayerChromeCopyTest uniqueness rule).
        assertFalse(strings.contains("player_subtitle_none_copy"))
        assertFalse(strings.contains("player_subtitles_unavailable"))
        // Sole unlabeled audio track: Original, never None/Sound 1.
        assertEquals(
            "Original",
            AudioTrackLabelPolicy.label(
                ordinal = 1, trackLanguage = "und", trackLabel = "Sound 1",
                audioTrackCount = 1,
            ),
        )
        // Proven track language reads its name.
        assertEquals(
            "Hindi",
            AudioTrackLabelPolicy.label(
                ordinal = 1, trackLanguage = "hi", trackLabel = null,
                audioTrackCount = 2,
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
