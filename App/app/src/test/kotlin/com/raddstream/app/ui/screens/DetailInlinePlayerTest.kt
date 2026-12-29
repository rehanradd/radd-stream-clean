package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.player.PlaybackMediaItemFactory
import com.raddstream.app.player.SubtitleTrackInfo
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.DetailInlinePreview
import com.raddstream.app.viewmodel.detailInlinePreviewAllowed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Detail inline player (owner, 24 Dec 2026): Detail opens with a
 * visible top 16:9 inline surface and does NOT auto-navigate
 * fullscreen; only the Fullscreen/Play buttons do. Exact retest
 * title: The Queen of My Dreams, Urdu subtitle track preferred
 * inline over English.
 */
@RunWith(RobolectricTestRunner::class)
class DetailInlinePlayerTest {

    @get:Rule
    val compose = createComposeRule()

    private val post = PostDetail(
        id = 4648,
        title = "The Queen of My Dreams",
        cleanTitle = "The Queen of My Dreams",
        year = 2023,
        runtimeMinutes = 97,
        contentType = "movie",
        posterUrl = null,
        backdropUrls = null,
        imdbRating = "7.0",
        genres = "Comedy, Drama",
        synopsis = "A mother and daughter travel to Karachi.",
        castNames = "Amrit Kaur, Hamza Haq",
        industry = "Hollywood",
        language = "English",
    )

    private val urduPreview = DetailInlinePreview(
        url = "https://cdn.invalid/queen.m3u8",
        protocol = "hls",
        releaseId = 7,
        // Data-saver shape: surface visible, no ExoPlayer until tap,
        // so the test proves open-state without a real decoder.
        autoplayAllowed = false,
        subtitles = listOf(
            SubtitleTrackInfo(language = "English", url = "https://cdn.invalid/en.vtt", format = "vtt", isDefault = true),
            SubtitleTrackInfo(language = "Urdu", url = "https://cdn.invalid/ur.vtt", format = "vtt"),
        ),
        subtitleLanguage = "Urdu",
    )

    @Test
    fun detailOpensPosterBigPlayNoAutoPlay() {
        var fullscreen = 0
        compose.setContent {
            RaddStreamTheme {
                DetailContent(
                    post = post,
                    seasons = emptyList(),
                    workPrints = emptyList(),
                    isSeries = false,
                    resume = null,
                    includedPill = null,
                    playLabel = "Play",
                    playEnabled = true,
                    onPlayPrimary = { fullscreen++ },
                    downloadLabel = "Download",
                    downloadEnabled = true,
                    onOpenSeason = {},
                    reloadError = null,
                    onRetryReload = {},
                    isFavorite = false,
                    onToggleFavorite = {},
                    contentPadding = PaddingValues(0.dp),
                    inlinePreview = urduPreview,
                )
            }
        }
        // Visible top inline surface + title below it on open.
        compose.onNodeWithTag("detail-inline-player").assertIsDisplayed()
        compose.onNodeWithTag("detail-inline-title-player").assertDoesNotExist()
        compose.onNodeWithTag("detail-inline-playpause").assertIsDisplayed()
        compose.onNodeWithText("The Queen of My Dreams").assertIsDisplayed()
        // Opening Detail never auto-navigates fullscreen.
        assertEquals(0, fullscreen)
        // Clean top: no Like/Dislike/Share extra buttons.
        compose.onNodeWithContentDescription("Like").assertDoesNotExist()
        compose.onNodeWithContentDescription("Dislike").assertDoesNotExist()
        compose.onNodeWithContentDescription("Share").assertDoesNotExist()
        // Poster: smaller player-look Play + fullscreen icon, no
        // fake seek line or clock while nothing is playing.
        // Fullscreen enters the landscape player directly; Play
        // starts the horizontal inline copy (pure gate below).
        compose.onNodeWithTag("detail-inline-fullscreen").assertIsDisplayed()
        compose.onNodeWithTag("detail-inline-seek").assertDoesNotExist()
        compose.onNodeWithTag("detail-inline-fullscreen").performClick()
        assertEquals(1, fullscreen)
    }

    @Test
    fun inlineTapNeverFullscreenAndCapPauses() {
        assertEquals(
            DetailInlineTapAction.START_INLINE,
            detailInlineTapAction(started = false, playing = true),
        )
        assertEquals(
            DetailInlineTapAction.PAUSE,
            detailInlineTapAction(started = true, playing = true),
        )
        assertEquals(
            DetailInlineTapAction.RESUME,
            detailInlineTapAction(started = true, playing = false),
        )
        assertFalse(detailInlineCapReached(DETAIL_INLINE_PREVIEW_CAP_MS - 1))
        assertTrue(detailInlineCapReached(DETAIL_INLINE_PREVIEW_CAP_MS))
        // No auto-play on open; viewer's Play tap starts inline.
        assertFalse(detailInlineShowsPlayer(hasPreview = true, inlineFailed = false, playEnabled = true))
        assertTrue(detailInlineShowsPlayer(hasPreview = true, inlineFailed = false, playEnabled = true, userStarted = true))
        assertFalse(detailInlineShowsPlayer(hasPreview = true, inlineFailed = true, playEnabled = true, userStarted = true))
        assertFalse(detailInlineShowsPlayer(hasPreview = false, inlineFailed = false, playEnabled = true, userStarted = true))
        assertFalse(detailInlineShowsPlayer(hasPreview = true, inlineFailed = false, playEnabled = false, userStarted = true))
        // Rotate transfers only a started, playing inline copy.
        assertTrue(detailInlineRotateTransfers(landscape = true, started = true, playing = true))
        assertFalse(detailInlineRotateTransfers(landscape = false, started = true, playing = true))
        assertFalse(detailInlineRotateTransfers(landscape = true, started = false, playing = true))
        assertFalse(detailInlineRotateTransfers(landscape = true, started = true, playing = false))
        // Build 5059: fullscreen tap/double-tap always transfers,
        // even loading with no frame or on an inline error; only
        // a disabled door or a fired transfer blocks it.
        assertTrue(detailFullscreenTransferAllowed(true, false, false, true, false))
        assertTrue(detailFullscreenTransferAllowed(true, false, false, false, true))
        assertTrue(detailFullscreenTransferAllowed(true, false, true, false, false))
        assertFalse(detailFullscreenTransferAllowed(false, false, false, true, false))
        assertFalse(detailFullscreenTransferAllowed(true, true, false, true, false))
    }

    @Test
    fun inlineClockWaitsForAConfirmedFrameAndClampsInvalidPositions() {
        assertEquals(
            0L,
            detailInlineClockPositionMs(
                currentPositionMs = 78_000L,
                firstFrameRendered = false,
                previousPositionMs = 0L,
            ),
        )
        assertEquals(
            42_000L,
            detailInlineClockPositionMs(
                currentPositionMs = 42_000L,
                firstFrameRendered = true,
                previousPositionMs = 0L,
            ),
        )
        assertEquals(
            0L,
            detailInlineClockPositionMs(
                currentPositionMs = -1L,
                firstFrameRendered = true,
                previousPositionMs = 0L,
            ),
        )
    }

    @Test
    fun controlsClearWhilePlayingAndErrorsAreVisible() {
        assertTrue(horizontalControlsVisible(isPlaying = false, userRequested = false, autoHideElapsed = true))
        assertTrue(horizontalControlsVisible(isPlaying = true, userRequested = true, autoHideElapsed = false))
        assertFalse(horizontalControlsVisible(isPlaying = true, userRequested = true, autoHideElapsed = true))
        assertFalse(horizontalControlsVisible(isPlaying = true, userRequested = false, autoHideElapsed = false))
        val base = com.raddstream.app.player.PlayerUiState()
        assertEquals(null, detailPlayerErrorMessage(base))
        assertTrue(detailPlayerErrorMessage(base.copy(deadlineGiveUp = true))!!.contains("change quality"))
        assertTrue(detailPlayerErrorMessage(base, stalled = true)!!.contains("Try again"))
        assertTrue(detailPlayerErrorMessage(base.copy(isOffline = true))!!.contains("No connection"))
        // Frozen start: buffering/start-phase no longer hide the stall card.
        assertTrue(detailPlayerStallEligible(playWhenReady = true, isPlaying = false, isEnded = false))
        assertFalse(detailPlayerStallEligible(playWhenReady = true, isPlaying = true, isEnded = false))
        assertFalse(detailPlayerStallEligible(playWhenReady = false, isPlaying = false, isEnded = false))
        assertFalse(detailPlayerStallEligible(playWhenReady = true, isPlaying = false, isEnded = true))
        // Black READY/isPlaying with no frame: poster+loader, then error, never silent black.
        assertTrue(detailPlayerStallEligible(playWhenReady = true, isPlaying = true, isEnded = false, firstFrameRendered = false))
        assertFalse(detailPlayerStallEligible(playWhenReady = true, isPlaying = true, isEnded = false, firstFrameRendered = true))
        assertEquals(DetailHorizontalPlayVisual.POSTER_LOADING, detailHorizontalPlayVisual(false, true, true, false, false, false))
        assertEquals(DetailHorizontalPlayVisual.ERROR, detailHorizontalPlayVisual(false, true, true, false, false, true))
        assertEquals(DetailHorizontalPlayVisual.POSTER_PAUSED, detailHorizontalPlayVisual(false, false, false, false, false, false))
        assertEquals(DetailHorizontalPlayVisual.VIDEO, detailHorizontalPlayVisual(true, true, true, false, false, false))
        assertEquals(DetailHorizontalPlayVisual.VIDEO, detailHorizontalPlayVisual(true, true, true, true, false, true))
        // Centre icon truth: black/buffering is Loading, never Pause.
        assertEquals(HorizontalCentreIcon.LOADING, horizontalCentreIcon(true, true, false, false, false, false))
        assertEquals(HorizontalCentreIcon.LOADING, horizontalCentreIcon(true, true, true, true, false, false))
        assertEquals(HorizontalCentreIcon.LOADING, horizontalCentreIcon(false, true, false, false, true, false))
        assertEquals(HorizontalCentreIcon.PAUSE, horizontalCentreIcon(true, true, true, false, false, false))
        assertEquals(HorizontalCentreIcon.PLAY, horizontalCentreIcon(false, false, true, false, false, false))
        assertEquals(HorizontalCentreIcon.PLAY, horizontalCentreIcon(true, true, true, false, false, true))
        assertFalse(horizontalActuallyPlaying(true, true, false, false, false, false))
        assertTrue(horizontalActuallyPlaying(true, true, true, false, false, false))
        assertEquals("0:00 / --:--", detailDurationLabel(0L, 0L))
        assertEquals("1:02 / 43:51", detailDurationLabel(62_000L, 2_631_000L))
    }

    @Test
    fun inlineGateRefusesKidsPageAndDrm() {
        assertTrue(detailInlinePreviewAllowed(false, "https://cdn.invalid/a.m3u8", "hls", false))
        assertFalse(detailInlinePreviewAllowed(true, "https://cdn.invalid/a.m3u8", "hls", false))
        assertFalse(detailInlinePreviewAllowed(false, "https://cdn.invalid/page", "html", false))
        assertFalse(detailInlinePreviewAllowed(false, "https://cdn.invalid/a.mp4", "progressive", true))
        assertFalse(detailInlinePreviewAllowed(false, " ", "hls", false))
    }

    @Test
    fun queenUrduSubtitleIsInlineDefaultOverEnglish() {
        val item = PlaybackMediaItemFactory.detailInlineItem(
            url = urduPreview.url,
            protocol = urduPreview.protocol,
            subtitles = urduPreview.subtitles,
            preferredSubtitleLanguage = urduPreview.subtitleLanguage,
        )
        val configs = item.localConfiguration?.subtitleConfigurations.orEmpty()
        assertEquals(2, configs.size)
        val urdu = configs.first { it.language == "urd" || it.language == "ur" }
        val english = configs.first { it.language == "eng" || it.language == "en" }
        assertTrue(urdu.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0)
        assertEquals(0, english.selectionFlags and C.SELECTION_FLAG_DEFAULT)
        // Explicit Off offers no external subtitle inline.
        val off = PlaybackMediaItemFactory.detailInlineItem(
            url = urduPreview.url,
            protocol = urduPreview.protocol,
            subtitles = urduPreview.subtitles,
            preferredSubtitleLanguage = "Off",
        )
        assertTrue(off.localConfiguration?.subtitleConfigurations.isNullOrEmpty())
    }

    // Small-flaws lane: hero placeholder title/spinner sat at
    // bottom = Md, straight over the before-play time label and
    // fullscreen button (54dp bottom row). Hero slot clears that
    // row (62dp, the inline Retry line); the More sheet's small
    // poster has no such row and keeps the Md inset.
    @Test
    fun heroPlaceholderClearsBeforePlayTimeRow() {
        assertEquals(62, detailHeroPlaceholderBottomPaddingDp(clearBottomRow = true))
        assertTrue(detailHeroPlaceholderBottomPaddingDp(clearBottomRow = true) > 54)
        assertEquals(12, detailHeroPlaceholderBottomPaddingDp(clearBottomRow = false))
    }
}
