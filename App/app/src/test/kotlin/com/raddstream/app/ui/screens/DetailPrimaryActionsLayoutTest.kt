package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Detail v8 golden flaws: the hero fallback title sat centred under
 * the big Play disc + pill (and duplicated the title below), and the
 * fixed 1.45/1.05/0.78 action weights truncated Download to
 * "Downlo…" and cut Resume. The placeholder is mark-only now (title
 * once, below the hero) and the 44dp Play Now / Download / Save
 * pills share one row only when every full label fits at the live
 * width + font scale, else Play goes full-width above the pair.
 */
@RunWith(RobolectricTestRunner::class)
class DetailPrimaryActionsLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private fun layout(
        screenWidthDp: Float,
        play: String,
        download: String = "Download",
        save: String? = "Save",
        fontScale: Float = 1f,
    ) = detailPrimaryActionsLayout(
        // Detail page gutter is the mockup 12dp each side.
        availableWidthDp = screenWidthDp - 24f,
        playMinWidthDp = detailActionMinWidthDp(play, 15f, fontScale, 0.64f),
        downloadMinWidthDp = detailActionMinWidthDp(download, 13f, fontScale, 0.66f),
        saveMinWidthDp = save?.let { detailActionMinWidthDp(it, 13f, fontScale, 0.66f) },
    )

    @Test
    fun oneRowWhenEveryFullLabelFits() {
        // Normal + large phones, plain and Resume, Downloaded/Saved.
        assertEquals(DetailPrimaryActionsLayout.ONE_ROW, layout(360f, "Play Now"))
        assertEquals(DetailPrimaryActionsLayout.ONE_ROW, layout(393f, "Play Now"))
        assertEquals(DetailPrimaryActionsLayout.ONE_ROW, layout(393f, "Resume S1:E2"))
        assertEquals(
            DetailPrimaryActionsLayout.ONE_ROW,
            layout(393f, "Play Now", download = "Downloaded", save = "Saved"),
        )
        assertEquals(
            DetailPrimaryActionsLayout.ONE_ROW,
            layout(600f, "Resume S1:E2", fontScale = 1.3f),
        )
    }

    @Test
    fun playFullWidthWhenOneRowWouldTruncate() {
        // Small phone, Resume on a 360dp phone, large font anywhere
        // narrow: Play takes its own row, Download/Save share next.
        assertEquals(DetailPrimaryActionsLayout.PLAY_THEN_ROW, layout(320f, "Play Now"))
        assertEquals(DetailPrimaryActionsLayout.PLAY_THEN_ROW, layout(360f, "Resume S1:E2"))
        assertEquals(
            DetailPrimaryActionsLayout.PLAY_THEN_ROW,
            layout(393f, "Play Now", fontScale = 1.3f),
        )
        assertEquals(
            DetailPrimaryActionsLayout.PLAY_THEN_ROW,
            layout(360f, "Resume S1:E2", fontScale = 1.3f),
        )
    }

    @Test
    fun allStackOnlyWhenPairCannotFit() {
        assertEquals(
            DetailPrimaryActionsLayout.STACKED,
            layout(200f, "Resume S1:E2", fontScale = 1.3f),
        )
    }

    @Test
    fun minWidthsCoverFullLabels() {
        // The old weights gave Download ~110dp on a 393dp phone with
        // 50dp of padding/icon inside it; the minimum must clear the
        // whole "Download" / "Resume S1:E2" label, not "Downlo".
        assertTrue(detailActionMinWidthDp("Download", 13f, 1f, 0.66f) > 110f)
        assertTrue(detailActionMinWidthDp("Resume S1:E2", 15f, 1f, 0.64f) > 150f)
        assertTrue(
            detailActionMinWidthDp("Download", 13f, 1.3f, 0.66f) >
                detailActionMinWidthDp("Download", 13f, 1f, 0.66f),
        )
    }

    @Test
    fun smallLargeFontDetailStacksFullLabelsAndTitleOnce() {
        val post = PostDetail(
            id = 1,
            title = "Jawan",
            cleanTitle = "Jawan",
            year = 2023,
            runtimeMinutes = 169,
            contentType = "movie",
            posterUrl = null,
            backdropUrls = null,
            imdbRating = "7.0",
            genres = "Action, Thriller",
            synopsis = "A man is driven by a personal vendetta.",
            castNames = "Shah Rukh Khan, Nayanthara",
            industry = "Bollywood",
            language = "Hindi",
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 1.3f),
            ) {
                RaddStreamTheme {
                    Box(Modifier.width(320.dp).height(900.dp)) {
                        DetailContent(
                            post = post,
                            seasons = emptyList(),
                            workPrints = emptyList(),
                            isSeries = false,
                            resume = null,
                            includedPill = null,
                            playLabel = "Play",
                            playEnabled = true,
                            onPlayPrimary = {},
                            downloadLabel = "Download",
                            downloadEnabled = true,
                            onOpenSeason = {},
                            onActorClick = {},
                            reloadError = null,
                            onRetryReload = {},
                            isFavorite = false,
                            onToggleFavorite = {},
                            contentPadding = PaddingValues(0.dp),
                        )
                    }
                }
            }
        }
        // Title once: below the hero, never inside it under Play.
        assertEquals(1, compose.onAllNodesWithText("Jawan").fetchSemanticsNodes().size)
        val play = compose.onNodeWithTag(PrimaryPlayPillTag)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val download = compose.onNodeWithTag(PrimaryDownloadPillTag)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val save = compose.onNodeWithTag("detail-save-action")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        // All 44dp, Play full-width on its own row above the pair,
        // Download wide enough for its full label at 1.3x font.
        assertEquals(44f, play.height, 1f)
        assertEquals(44f, download.height, 1f)
        assertEquals(44f, save.height, 1f)
        assertTrue("play full width", play.width >= 280f)
        assertTrue("play above download", play.bottom <= download.top + 1f)
        assertTrue(
            "download fits full label",
            download.width >= detailActionMinWidthDp("Download", 13f, 1.3f, 0.66f) - 1f,
        )
        assertTrue(
            "save fits full label",
            save.width >= detailActionMinWidthDp("Save", 13f, 1.3f, 0.66f) - 1f,
        )
    }
}
