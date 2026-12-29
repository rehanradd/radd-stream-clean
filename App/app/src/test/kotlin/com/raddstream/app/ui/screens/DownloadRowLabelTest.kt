package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.KeptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Robo run 9 history: a failed-download card spoke "Rank #1" twice.
 * Lane9d simple row (23 Dec 2026) ends that class of flaw by painting
 * rank/quality/title zero times: the poster identifies the row, the
 * big percent/state word is the only painted text, and the title
 * lives in semantics (poster + icon content descriptions). A title
 * that is only its print label speaks as "Untitled download"; two
 * rows sharing a rank label speak by their own titles and icon
 * descriptions, never by the rank.
 *
 * Runs on the JVM under Robolectric because this project has no emulator
 * image. Requires an x86_64 runner (robolectric/robolectric#9166).
 */
@RunWith(RobolectricTestRunner::class)
class DownloadRowLabelTest {

    @get:Rule
    val compose = createComposeRule()

    private fun failedKeep(id: String, title: String, printLabel: String) = KeptItem(
        id = id,
        title = title,
        printLabel = printLabel,
        bytesDownloaded = 0L,
        bytesTotal = 0L,
        state = KeepState.FAILED,
        expiresAtMillis = null,
    )

    private fun failedFile(id: String, title: String, printLabel: String) = DeviceDownload(
        id = id,
        title = title,
        printLabel = printLabel,
        state = DeviceDownloadState.FAILED,
        bytesDownloaded = 0L,
        bytesTotal = 0L,
        localUri = null,
        mimeType = "video/mp4",
        fileName = "file-$id.mp4",
    )

    @Test
    fun rankLabelIdenticalToTitleIsPaintedZero() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = failedKeep("7", "Rank #1", "Rank #1"),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        // Rank paints zero and speaks zero: a title that is only its
        // print label is "Untitled download" in semantics.
        compose.onAllNodes(hasText("Rank #1")).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("Rank #1")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Untitled download")).assertIsDisplayed()
        // The row still says what happened and offers the retry icon.
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Stopped — tap Retry")).assertCountEquals(0)
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Untitled download")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Untitled download")).assertIsDisplayed()
    }

    @Test
    fun deviceRowRankLabelIdenticalToTitleIsPaintedZero() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = failedFile("d7", "Rank #1", "Rank #1"),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onAllNodes(hasText("Rank #1")).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("Rank #1")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Untitled download")).assertIsDisplayed()
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onNode(hasContentDescription("Retry Untitled download")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Untitled download")).assertIsDisplayed()
    }

    @Test
    fun twoKeepsSharingARankLabelSpeakDifferently() {
        compose.setContent {
            RaddStreamTheme {
                Column {
                    KeptItemRow(
                        item = failedKeep("7", "Fall", "Rank #1"),
                        onPlay = {},
                        onCancel = {},
                        onRetry = {},
                    )
                    KeptItemRow(
                        item = failedKeep("8", "Dune", "Rank #1"),
                        onPlay = {},
                        onCancel = {},
                        onRetry = {},
                    )
                }
            }
        }
        // Rank paints zero on both cards; each speaks by its own
        // title (poster + icon descriptions), never by the rank.
        compose.onAllNodes(hasText("Rank #1")).assertCountEquals(0)
        compose.onAllNodes(hasText("Failed")).assertCountEquals(2)
        compose.onNode(hasContentDescription("Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Dune")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Retry Dune")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Dune")).assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Fall — Rank #1")).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("Dune — Rank #1")).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("Rank #1")).assertCountEquals(0)
    }

    @Test
    fun qualityOnlyTitleBecomesUntitledDownload() {
        // Frame-audit D3: legacy rows stored the print label
        // ("Standard quality") as the title, so the card had no title.
        assertEquals(
            "Untitled download",
            com.raddstream.app.viewmodel.displayDownloadTitle("Standard quality", "Standard quality"),
        )
        assertEquals(
            "Untitled download",
            com.raddstream.app.viewmodel.displayDownloadTitle("720p HD", "720p HD"),
        )
        assertEquals(
            "Untitled download",
            com.raddstream.app.viewmodel.displayDownloadTitle("Video", "720p HD"),
        )
    }

    @Test
    fun realTitleSurvivesDisplayDownloadTitle() {
        assertEquals(
            "The Penguin",
            com.raddstream.app.viewmodel.displayDownloadTitle("The Penguin", "720p HD"),
        )
    }

    @Test
    fun downloadLanguageNamesOnlyProvenWords() {
        // Lane3 simplify: language · quality · size on the row,
        // from words the row itself proves — never a guess.
        assertEquals("Hindi", downloadLanguageLabel("Dune", "720p · Hindi"))
        assertEquals("Hindi", downloadLanguageLabel("Dune (Hindi Dubbed)", "720p"))
        assertEquals("Tamil", downloadLanguageLabel("Dune", "1080p", listOf("audio.ta")))
        assertEquals("Original Eng Sub", downloadLanguageLabel("Dune", "720p · Eng Sub"))
        assertEquals(
            "Original Eng Sub",
            downloadLanguageLabel("Dune", "720p", listOf("subtitles.en")),
        )
        // A language word inside a film title proves nothing.
        assertEquals("Original", downloadLanguageLabel("Hindi Medium", "720p · High bitrate"))
        assertEquals("Original", downloadLanguageLabel("The English Patient", "1080p"))
        assertEquals("Original", downloadLanguageLabel("Dune", "720p"))
        // Never Dual, even when a label says it.
        assertEquals("Original", downloadLanguageLabel("Dune", "720p · Dual"))
        // Tag line order: episode · language · quality · size.
        assertEquals(
            "S1 E3 · Hindi · 480p · 700 MB",
            downloadRowTagLine("S1 E3", "480p", 700_000_000L, languageLabel = "Hindi"),
        )
    }

    @Test
    fun expiredKeepOffersDelete() {
        // Frame-audit D4: an EXPIRED keep still has its file (pending
        // deletion), so the row stays visible with a Delete action —
        // it no longer vanishes from the list.
        assertEquals(
            "Delete",
            keepActionLabel(KeepState.EXPIRED),
        )
    }

    @Test
    fun realQualityLabelPaintedOnceTitleSpoken() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = failedKeep("7", "Fall", "1080p · High bitrate"),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        // Team D3: a real quality paints exactly once (the band
        // only, never the bitrate words) and is not spoken as a
        // title suffix — the one-line title names the row.
        compose.onAllNodes(hasText("1080p", substring = true)).assertCountEquals(1)
        compose.onAllNodes(hasText("High bitrate")).assertCountEquals(0)
        compose.onAllNodes(hasText("Fall")).assertCountEquals(1)
        compose.onNode(hasContentDescription("Fall")).assertIsDisplayed()
        compose.onAllNodes(
            hasContentDescription("Fall — 1080p · High bitrate"),
        ).assertCountEquals(0)
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
    }

    @Test
    fun mergedDownloadsHaveNoDestinationBadges() {
        compose.setContent {
            RaddStreamTheme {
                Column {
                    DeviceDownloadRow(
                        item = failedFile("d1", "Poison", "720p"),
                        mergedBadge = null,
                        onPlay = {}, onPause = {}, onResume = {}, onRemove = {},
                    )
                    KeptItemRow(
                        item = failedKeep("7", "Poison", "720p"),
                        mergedBadge = null,
                        mergedCompact = true,
                        onPlay = {}, onCancel = {}, onRetry = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Save as file").assertDoesNotExist()
        compose.onNodeWithText("Keep in app").assertDoesNotExist()
        // Title paints once on the merged card (device half; the
        // compact keep half does not repeat it). The device poster
        // speaks it once too.
        compose.onAllNodes(hasText("Poison")).assertCountEquals(1)
        compose.onAllNodes(hasContentDescription("Poison")).assertCountEquals(1)
        compose.onAllNodes(hasText("Failed")).assertCountEquals(2)
    }

    @Test
    fun preparingRowOffersCancel3834() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = failedFile("d2", "Poison", "720p").copy(
                        state = DeviceDownloadState.PAUSED,
                        pauseKind = DeviceDownloadPauseKind.PREPARING,
                        enqueuedAt = 1_000L,
                    ),
                    nowMs = 40_000L,
                    onPlay = {}, onPause = {}, onResume = {}, onRemove = {},
                )
            }
        }
        // Preparing: big "…" + the one word "Preparing…". The long
        // sentence paints zero; Cancel/Pause are icon descriptions.
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Preparing…").assertIsDisplayed()
        compose.onAllNodes(
            hasText("Preparing download… taking longer than usual"),
        ).assertCountEquals(0)
        compose.onAllNodes(hasText("Cancel")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Poison")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Poison")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Pause Poison")).assertIsDisplayed()
    }

    @Test
    fun readyDeviceRowHasExactlyOnePlayControl() {
        // One control per action: the Play pill is the play door,
        // as on the Keep row. The whole card was a second Play tap
        // target ("Play X without internet") for the same onPlay.
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = failedFile("d9", "Dune", "1080p").copy(
                        state = DeviceDownloadState.READY,
                        bytesDownloaded = 1_000L,
                        bytesTotal = 1_000L,
                        localUri = "file:///tmp/dune.mp4",
                    ),
                    onPlay = {}, onPause = {}, onResume = {}, onRemove = {},
                )
            }
        }
        compose.onAllNodes(hasContentDescription("Play Dune"))
            .assertCountEquals(1)
        compose.onAllNodes(
            hasContentDescription("Play Dune without internet"),
        ).assertCountEquals(0)
    }
}
