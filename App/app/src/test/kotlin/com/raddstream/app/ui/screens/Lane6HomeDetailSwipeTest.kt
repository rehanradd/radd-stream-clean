package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.QualityOption
import com.raddstream.app.viewmodel.DownloadPrepareState
import com.raddstream.app.viewmodel.HomeFilter
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.downloadButtonState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane6 APK4684: Home black first paint / disclaimer, Series blank
 * featured, inverted swipe, Detail poster black, Download Preparing
 * without tap, missing language chips, quality music icon, episode
 * audio line, cast clipped right. Playback NOT TESTED here.
 */
class Lane6HomeDetailSwipeTest {

    private fun option(
        audioTracks: List<String> = emptyList(),
        audioLanguages: List<String> = emptyList(),
        subtitleLanguages: List<String> = emptyList(),
    ) = QualityOption(
        band = "720p", title = "720p", streamId = "h-720",
        playUrl = "http://example.invalid/play", sizeBytes = null,
        backupHandles = emptyList(), playsHere = true, resumable = true,
        copies = 1, audioLanguages = audioLanguages,
        subtitleLanguages = subtitleLanguages,
        audioTracks = audioTracks.map { WireTrack(language = it) },
        isProviderPage = false,
    )

    @Test
    fun homeSkeletonNeverBlackFirstPaint() {
        assertTrue(homeHeroSkeletonVisible(true, false, false, false, false, false))
        assertTrue(homeHeroSkeletonVisible(true, false, false, false, false, true))
        assertFalse(homeHeroSkeletonVisible(false, false, true, false, false, false))
        assertFalse(homeHeroSkeletonVisible(true, true, true, false, false, false))
        // Settled empty catalog: empty state, not skeleton forever.
        // (sections empty + hasLoadedHome — the case the old
        // sectionsEmpty term got wrong, hiding Browse titles.)
        assertFalse(homeHeroSkeletonVisible(true, false, false, false, true, false))
    }

    @Test
    fun seriesFeaturedFillsFromAllRailsWhenNoHeroRail() {
        val series = (1..5).map {
            // Distinct titles: hero pool dedupes title+year twins,
            // so identical "Show " rows would collapse to one.
            Post(id = it, title = "Show $it", contentType = "series", year = 2024)
        }
        val movie = Post(id = 9, title = "Film", contentType = "movie", year = 2024)
        val rows = listOf(
            HomeSection("a", "A", null, listOf(movie, series[0])),
            HomeSection("b", "B", null, series.drop(1) + series[0]),
        )
        val pool = heroSectionForFilter(HomeFilter.Series, null, rows, null)
        assertEquals(listOf(1, 2, 3, 4, 5), pool?.items?.map { it.id })
    }

    @Test
    fun swipeLeftNextTabRightPreviousRowScrollWins() {
        // Clear swipe on non-row area: left = next, right = previous.
        assertEquals(
            HomeFilter.All,
            homeTabSwipeTarget(HomeFilter.All, -140f, 10f, 0f, 0f),
        )
        assertEquals(
            HomeFilter.Movies,
            homeTabSwipeTarget(HomeFilter.Movies, 140f, 10f, 0f, 0f),
        )
        // Rail/hero consumed the drag: no tab change.
        assertEquals(
            HomeFilter.All,
            homeTabSwipeTarget(HomeFilter.All, -300f, 10f, -280f, 0f),
        )
        // Swiping movies to row edge never swipes tabs.
        assertEquals(
            HomeFilter.Movies,
            homeTabSwipeTarget(HomeFilter.Movies, -300f, 10f, -120f, -120f),
        )
        // Vertical drag never changes tab.
        assertEquals(
            HomeFilter.All,
            homeTabSwipeTarget(HomeFilter.All, -140f, 300f, 0f, -100f),
        )
    }

    @Test
    fun languageChipsAudioOnlyDubThenOriginalByName() {
        // Proven inside audio: Hindi dub + Korean original by name.
        // English subtitles never enter the Detail dropdown.
        val chips = detailLanguageChips(
            listOf(option(audioLanguages = listOf("Hindi", "Korean"),
                subtitleLanguages = listOf("English"))),
            originalLanguage = "Korean",
        )
        assertEquals(listOf("Hindi", "Korean"), chips.map { it.label })
        // No proven audio: original metadata by name, never None.
        val fallback = detailLanguageChips(
            listOf(option()), originalLanguage = "Korean",
            fallbackAudioLanguages = listOf("Dual"),
        )
        assertEquals(listOf("Korean"), fallback.map { it.label })
        assertEquals(
            listOf("Korean"),
            detailLanguageChips(emptyList(), "Korean").map { it.label },
        )
        // Unknown metadata: one Original option, never empty/None.
        assertEquals(
            listOf("Original"),
            detailLanguageChips(emptyList(), null).map { it.label },
        )
        // Stored audio metadata while tracks unknown: real names.
        val dual = detailLanguageChips(
            emptyList(), originalLanguage = null,
            fallbackAudioLanguages = listOf("Dual", "Hindi", "English"),
        )
        assertEquals(listOf("Hindi", "English"), dual.map { it.label })
        // Proven inside audio beats a catalog claim: no fake Hindi.
        val provenOnly = detailLanguageChips(
            listOf(option(audioLanguages = listOf("Korean"))),
            originalLanguage = "Korean",
            fallbackAudioLanguages = listOf("Hindi", "Korean"),
        )
        assertEquals(listOf("Korean"), provenOnly.map { it.label })
    }

    @Test
    fun downloadPreparingOnlyAfterTap() {
        val loading = downloadButtonState(
            null, false, DownloadPrepareState.Loading,
            "Download", true, null, isSeriesLike = false,
        )
        assertEquals("Download", loading.first)
        assertTrue(loading.second) // grey fix: tappable while preparing
        val notStarted = downloadButtonState(
            null, false, DownloadPrepareState.NotStarted,
            "Download", false, "Nothing to save for this title.",
            isSeriesLike = true, nextEpisode = 1 to 1,
        )
        assertEquals("Download", notStarted.first)
    }

    @Test
    fun detailSourcePinsPosterQualityCastDisclaimer() {
        val detail = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        // Poster cycles candidates, no black box. Hero fallback is
        // the titled branded card (25 Dec backdrop lane): a poster
        // that fails to load still names the title, never a bare
        // mark / black void.
        assertTrue(detail.contains("detailPosterCandidates(post) +"))
        assertTrue(Regex("fallbackLabel = null,\\s+fallbackTone = FallbackTone\\.Hero").containsMatchIn(detail)) // mark only, Play clear
        assertFalse(detail.contains(".background(RaddTokens.Color.Ink950)"))
        // Quality row carries no music/audiotrack icon.
        val quality = detail.substring(
            detail.indexOf("internal fun DetailQualitySelector("),
            detail.indexOf("internal fun upgradeBandShortName"),
        )
        assertFalse(quality.contains("ic_player_audiotrack"))
        assertFalse(quality.contains("onOpenLanguages"))
        // Detail v8 exact: one-line Starring row on the main page,
        // cast cards in the More sheet (no CastRow on Detail).
        assertTrue(detail.contains("text = detailStarringLine(people)"))
        assertTrue(detail.contains("text = \"Starring\""))
        val cast = File(
            "src/main/kotlin/com/raddstream/app/ui/components/CastRow.kt",
        ).readText()
        assertTrue(
            cast.contains(
                "PaddingValues(horizontal = if (edgeInset) " +
                    "RaddTokens.Space.Gutter else 0.dp)",
            ),
        )
        val disclaimer = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DisclaimerDialog.kt",
        ).readText()
        assertTrue(disclaimer.contains("contentColor = MaterialTheme.colorScheme.onSurface"))
        assertFalse(disclaimer.contains("surfaceContainerHighest.copy(alpha"))
    }
}
