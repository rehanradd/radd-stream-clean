package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.ui.components.DownloadsSkeleton
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.KeptItem
import com.raddstream.app.viewmodel.StorageInfo
import com.raddstream.app.viewmodel.freeUpSpaceMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Downloads, simple-row rule (screens sprint, 23 Dec 2026): a
 * storage card, then rows of a 56dp poster, a one-line title, and
 * percent · speed · time-left on one small row (or one short state
 * word: Paused / Failed / Partial / Preparing… / Stalled /
 * No space / Waiting · number 2 / Downloaded / Premium) and simple
 * icons only. Quality, rank, bytes and attempt are painted zero
 * times; the title also lives in semantics (poster + icon content
 * descriptions), and an episode tag (S1 E3) stays painted because
 * episodes of one season share a poster. "…" means starting /
 * speed not known yet; an unknown total paints the bytes so far,
 * never a fake percent.
 * No bottom nav — the screen is a sub-screen, and its Scaffold
 * carries no bottomBar.
 *
 * Runs on the JVM under Robolectric because this project has no emulator
 * image. Requires an x86_64 runner (robolectric/robolectric#9166).
 */
@RunWith(RobolectricTestRunner::class)
class DownloadsMockupTest {

    @get:Rule
    val compose = createComposeRule()

    private fun deviceFile(
        id: String,
        title: String,
        printLabel: String,
        state: DeviceDownloadState,
        bytesDownloaded: Long = 0L,
        bytesTotal: Long = 0L,
        localUri: String? = null,
        bytesPerSec: Long = 0L,
        etaSeconds: Long? = null,
        failureReason: String? = null,
        attempts: Int = 0,
        stalled: Boolean = false,
        pauseKind: String? = null,
        scope: DownloadScope = DownloadScope(),
    ) = DeviceDownload(
        id = id,
        title = title,
        printLabel = printLabel,
        state = state,
        bytesDownloaded = bytesDownloaded,
        bytesTotal = bytesTotal,
        localUri = localUri,
        mimeType = "video/mp4",
        fileName = "file-$id.mp4",
        bytesPerSec = bytesPerSec,
        etaSeconds = etaSeconds,
        failureReason = failureReason,
        attempts = attempts,
        stalled = stalled,
        pauseKind = pauseKind,
        scope = scope,
    )

    private fun keep(
        id: String,
        title: String,
        printLabel: String,
        state: KeepState,
        bytesDownloaded: Long = 0L,
        bytesTotal: Long = 0L,
        streamHandle: String? = null,
        bytesPerSec: Long = 0L,
        expiresAtMillis: Long? = null,
        failureReason: String? = null,
        attempt: Int = 0,
        stalled: Boolean = false,
    ) = KeptItem(
        id = id,
        title = title,
        printLabel = printLabel,
        bytesDownloaded = bytesDownloaded,
        bytesTotal = bytesTotal,
        state = state,
        expiresAtMillis = expiresAtMillis,
        streamHandle = streamHandle,
        bytesPerSec = bytesPerSec,
        failureReason = failureReason,
        attempt = attempt,
        stalled = stalled,
    )

    @Test
    fun downloadingDeviceRowShowsPercentSpeedAndPause() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                        bytesPerSec = 12_000_000L,
                        etaSeconds = 60L,
                        scope = DownloadScope(season = 1, episode = 3),
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        // Simple row: one-line title, episode tag + saved quality
        // (Team D3), then percent · speed · time left on one small
        // row. Bytes paint zero times; the title is also spoken
        // (poster + icon descriptions).
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("12.0 MB/s").assertIsDisplayed()
        compose.onNodeWithText("1 min left").assertIsDisplayed()
        compose.onNodeWithText("S1 E3 · Original · 1080p · 1.0 GB").assertIsDisplayed()
        compose.onAllNodes(hasText("Echoes of Silence")).assertCountEquals(1)
        compose.onNode(hasContentDescription("Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Play Echoes of Silence")).assertDoesNotExist()
        compose.onAllNodes(hasText("1080p", substring = true)).assertCountEquals(1)
        compose.onAllNodes(hasText("High bitrate")).assertCountEquals(0)
        compose.onAllNodes(hasText("450 MB", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("1.0 GB", substring = true)).assertCountEquals(1)
    }

    @Test
    fun downloadingDeviceRowShowsPercentWhileSpeedUnknown() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1c",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        // No live rate yet: percent is real, speed is "…" — never a
        // guessed number and never the old "calculating…" words.
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(hasText("calculating", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("450 MB", substring = true)).assertCountEquals(0)
    }

    @Test
    fun startingDeviceRowShowsJustStarting() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1s",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.DOWNLOADING,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        // Starting: percent and speed are both "…". The device row
        // merges descendants, so one semantics node carries the
        // title and both texts — pin them, and no "Starting…"
        // sentence paints.
        val startingTexts = compose.onNode(hasText("Starting"))
            .fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertEquals(listOf("Echoes of Silence", "Original · 1080p", "Starting", "·", "Waiting"), startingTexts)
        compose.onAllNodes(hasText("Starting…", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun downloadingDeviceRowWithUnknownTotalShowsBytesSoFar() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1u",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 0L,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        // Unknown total: no fake percent — the big number is the
        // bytes so far, speed is "…", "size unknown" paints zero.
        compose.onNodeWithText("450 MB").assertIsDisplayed()
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(hasText("%", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("size unknown", substring = true)).assertCountEquals(0)
    }

    @Test
    fun pausedDeviceRowShowsPercentAndPaused() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d3b",
                        title = "Solaris Drift",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.PAUSED,
                        bytesDownloaded = 300_000_000L,
                        bytesTotal = 1_300_000_000L,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        // Paused: big percent + the one word "Paused". Saved-bytes
        // line paints zero; Resume is an icon description now.
        compose.onNodeWithText("23%").assertIsDisplayed()
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onAllNodes(hasText("300 MB", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Continue Solaris Drift")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Solaris Drift")).assertIsDisplayed()
    }

    @Test
    fun failedDeviceRowShowsPercentAndFailed() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d6b",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.FAILED,
                        bytesDownloaded = 100_000_000L,
                        bytesTotal = 1_000_000_000L,
                        failureReason = "The download stopped before it finished.",
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("10%").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Failed — resume or retry")).assertCountEquals(0)
        compose.onAllNodes(hasText("100 MB", substring = true)).assertCountEquals(0)
        compose.onNodeWithText("The download stopped before it finished.").assertIsDisplayed()
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Fall")).assertIsDisplayed()
    }

    @Test
    fun queuedDeviceRowSaysItIsWaitingNotDownloading() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1q",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.QUEUED,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        // Waiting, not downloading at 0%: one word, no percent.
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(hasText("0%")).assertCountEquals(0)
        compose.onAllNodes(hasText("Downloading")).assertCountEquals(0)
        // Team D3: saved quality paints once beside the title.
        compose.onNodeWithText("Original · 1080p").assertIsDisplayed()
        compose.onNode(hasContentDescription("Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun queuedDeviceRowNamesItsPlaceInLine() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1q2",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.QUEUED,
                    ),
                    queuePosition = 2,
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("Waiting · number 2").assertIsDisplayed()
        compose.onNodeWithText("Waiting").assertDoesNotExist()
    }

    @Test
    fun finishedDeviceRowShowsPlayAndRemove() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d2",
                        title = "Severance",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.READY,
                        bytesDownloaded = 1_300_000_000L,
                        bytesTotal = 1_300_000_000L,
                        localUri = "content://media/severance.mp4",
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNode(hasContentDescription("Play Severance")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Delete Severance")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Pause Severance")).assertDoesNotExist()
        // Finished: one-line title + saved quality (Team D3) +
        // check + "Ready to watch without internet" + honest size (24 Dec spec).
        compose.onNodeWithText("Ready to watch without internet").assertIsDisplayed()
        compose.onAllNodes(hasText("Severance")).assertCountEquals(1)
        compose.onNode(hasContentDescription("Severance")).assertIsDisplayed()
        compose.onAllNodes(hasText("High bitrate")).assertCountEquals(0)
        compose.onNodeWithText("Original · 1080p · 1.3 GB").assertIsDisplayed()
        compose.onAllNodes(hasText("1.3 GB", substring = true)).assertCountEquals(1)
    }

    @Test
    fun pausedDeviceRowShowsResumeAndCancel() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d3",
                        title = "Solaris Drift",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.PAUSED,
                        bytesDownloaded = 300_000_000L,
                        bytesTotal = 1_300_000_000L,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNode(hasContentDescription("Continue Solaris Drift")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Solaris Drift")).assertIsDisplayed()
        compose.onNodeWithText("23%").assertIsDisplayed()
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onAllNodes(hasText("Continue")).assertCountEquals(0)
    }

    @Test
    fun downloadingKeepRowShowsProgressAndCancel() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "7",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        // Same simple row as device: big percent, speed "…" until a
        // real rate exists — bytes/ETA/calculating paint zero.
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(hasText("450 MB", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("calculating", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Play Echoes of Silence")).assertDoesNotExist()
    }

    @Test
    fun downloadingKeepRowShowsSpeedWhenTheEngineReportsARate() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "7",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                        bytesPerSec = 12_000_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("12.0 MB/s").assertIsDisplayed()
        compose.onNodeWithText("45 sec left").assertIsDisplayed()
    }

    @Test
    fun gatedKeepRowOffersUpgradeAndDismissNotRetry() {
        // Phase 4 (Downloads #4): Retry cannot succeed — the gate will
        // refuse again. The row offers the upgrade, or dismiss.
        var upgraded = false
        var dismissed = false
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "10",
                        title = "Salaar",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.GATED,
                    ),
                    onPlay = {},
                    onCancel = { dismissed = true },
                    onRetry = {},
                    onUpgrade = { upgraded = true },
                )
            }
        }
        // Status says "Needs Premium" once, button says "Premium" once
        // (label fix 69cd97b1 ended the duplicated Premium/Premium).
        // "Premium only" and any Retry paint zero; the tap target is
        // named by its content description.
        compose.onAllNodes(hasText("Needs Premium")).assertCountEquals(1)
        compose.onAllNodes(hasText("Premium")).assertCountEquals(1)
        compose.onAllNodes(hasText("Premium only")).assertCountEquals(0)
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Salaar")).assertDoesNotExist()
        compose.onNode(hasContentDescription("Dismiss Salaar")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Salaar")).assertIsDisplayed()
        compose.onNode(hasContentDescription("View Premium Salaar")).performClick()
        assertTrue(upgraded)
        compose.onNode(hasContentDescription("Dismiss Salaar")).performClick()
        assertTrue(dismissed)
        compose.onNode(hasContentDescription("Play Salaar")).assertDoesNotExist()
    }

    @Test
    fun failedKeepRowShowsRemove() {
        // Phase 4 (Downloads #3): a dead keep can be removed, not only
        // retried forever.
        var cancelled = false
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "15r",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.FAILED,
                        failureReason = "This copy stopped. Try another copy.",
                    ),
                    onPlay = {},
                    onCancel = { cancelled = true },
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onNodeWithText("This copy stopped. Try another copy.").assertIsDisplayed()
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Fall")).performClick()
        assertTrue(cancelled)
    }

    @Test
    fun noSpaceKeepRowShowsRemove() {
        var cancelled = false
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "12r",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.NO_SPACE,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onCancel = { cancelled = true },
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("No space").assertIsDisplayed()
        compose.onNodeWithText("Not enough space — free room").assertIsDisplayed()
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).performClick()
        assertTrue(cancelled)
    }

    @Test
    fun pausedKeepRowShowsPercentAndPaused() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "11b",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.PAUSED,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onAllNodes(hasText("450 MB", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Continue Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun pausedKeepRowShowsResumeAndCancel() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "11",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.PAUSED,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onAllNodes(hasText("Continue")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Continue Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Play Echoes of Silence")).assertDoesNotExist()
    }

    @Test
    fun noSpaceKeepRowShowsItsReasonBesideTheStalledBar() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "12",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.NO_SPACE,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("No space").assertIsDisplayed()
        compose.onNodeWithText("Not enough space — free room").assertIsDisplayed()
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Echoes of Silence")).assertIsDisplayed()
        // A NO_SPACE row cannot move: no speed, no "calculating…".
        compose.onAllNodes(hasText("450 MB", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("calculating", substring = true)).assertCountEquals(0)
    }

    @Test
    fun queuedKeepRowSaysItIsWaiting() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "13",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.QUEUED,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(hasText("0%")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun queuedKeepRowWithSavedBytesStatesPercentOnce() {
        // Queued with saved bytes: "Waiting" + percent once, beside
        // it — the saved-bytes line paints zero.
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "13b",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.QUEUED,
                        bytesDownloaded = 300_000_000L,
                        bytesTotal = 1_300_000_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onNodeWithText("23%").assertIsDisplayed()
        compose.onAllNodes(hasText("300 MB", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("23%", substring = true)).assertCountEquals(1)
    }

    @Test
    fun partialDeviceRowStatesPercentOnce() {
        // Partial: big percent once + the one word "Half saved".
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d3p",
                        title = "Solaris Drift",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.PARTIAL,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Half saved").assertIsDisplayed()
        compose.onAllNodes(hasText("Half saved — retry to finish")).assertCountEquals(0)
        compose.onAllNodes(hasText("450 MB", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("45%", substring = true)).assertCountEquals(1)
        compose.onNode(hasContentDescription("Continue Solaris Drift")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Solaris Drift")).assertIsDisplayed()
    }

    @Test
    fun expiringKeepRowShowsTheCountdown() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "14",
                        title = "Severance",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.EXPIRING,
                        bytesDownloaded = 1_300_000_000L,
                        bytesTotal = 1_300_000_000L,
                        streamHandle = "handle-14",
                        // 42 minutes plus a half-minute buffer, so the
                        // composition-time read cannot slip to 41.
                        expiresAtMillis = System.currentTimeMillis() + 42 * 60_000L + 30_000L,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Ready to watch without internet").assertIsDisplayed()
        compose.onNodeWithText("Ends in 42 min").assertIsDisplayed()
        compose.onNode(hasContentDescription("Play Severance")).assertIsDisplayed()
    }

    @Test
    fun failedKeepRowShowsItsStoredReason() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "15",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.FAILED,
                        failureReason = "This copy stopped. Try another copy.",
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Failed — retry")).assertCountEquals(0)
        compose.onAllNodes(hasText("Stopped — tap Retry")).assertCountEquals(0)
        compose.onNodeWithText("This copy stopped. Try another copy.").assertIsDisplayed()
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
    }

    @Test
    fun failedDeviceRowShowsItsStoredReason() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d6",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.FAILED,
                        bytesDownloaded = 100_000_000L,
                        bytesTotal = 1_000_000_000L,
                        // Phase 4 (Downloads #5): the fixture is the mapped
                        // sentence now — the raw stored reason is never
                        // painted (see DeviceDownloadRefreshTest).
                        failureReason = "The download stopped before it finished.",
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("10%").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Failed — resume or retry")).assertCountEquals(0)
        compose.onNodeWithText("The download stopped before it finished.").assertIsDisplayed()
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
    }

    @Test
    fun retryActionMeetsThe48dpFloor() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "16",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.FAILED,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        // Retry is a simple icon now: measure its description node,
        // not the modifier. The icon action is 52dp, above the floor.
        val height = with(compose.density) {
            compose.onNode(hasContentDescription("Retry Fall"))
                .fetchSemanticsNode().boundsInRoot.height.toDp()
        }
        assertTrue("Retry measures $height, expected at least the 48dp floor", height >= 48.dp)
    }

    @Test
    fun deviceProgressLineReadsPercentBytesSpeedEta() {
        // Phase 4 (Downloads #1): the device line mirrors the keep line.
        // Screenshot pass 2 (30 Nov 2026): two lines, not one string —
        // the one-string form wrapped mid-unit ("174 KB/ s") in the narrow
        // column. The bytes line carries percent + bytes; the speed line
        // carries the unbreakable speed token + ETA, and is null while
        // starting.
        val moving = deviceFile(
            id = "d7",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
            bytesPerSec = 12_000_000L,
            etaSeconds = 60L,
        )
        assertEquals("45% · 450 MB / 1.0 GB", deviceProgressBytesLine(moving))
        assertEquals("12.0 MB/s · 1 min left", deviceProgressSpeedLine(moving))
        val calculating = deviceFile(
            id = "d8",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
        )
        assertEquals("45% · 450 MB / 1.0 GB", deviceProgressBytesLine(calculating))
        assertEquals("checking…", deviceProgressSpeedLine(calculating))
        // D11: no movement past the stall window says so — "calculating…"
        // is only the first seconds, never minutes of no movement.
        val stalled = deviceFile(
            id = "d11",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
            stalled = true,
        )
        assertEquals("45% · 450 MB / 1.0 GB", deviceProgressBytesLine(stalled))
        assertEquals("Stopped — check internet", deviceProgressSpeedLine(stalled))
        val starting = deviceFile(
            id = "d9",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.DOWNLOADING,
        )
        assertEquals("Starting…", deviceProgressBytesLine(starting))
        assertEquals("checking speed…", deviceProgressSpeedLine(starting))
        val unknownTotal = deviceFile(
            id = "d10",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 0L,
        )
        assertEquals("450 MB · size unknown", deviceProgressBytesLine(unknownTotal))
        assertEquals("checking…", deviceProgressSpeedLine(unknownTotal))
    }

    @Test
    fun pausedRowNamesItsCause() {
        // Screenshot pass 2 (30 Nov 2026): a row paused at 1% with no
        // reason reads as broken. A tap reads as a tap; a job that died
        // on its own says so; an old row (cause never recorded) keeps the
        // generic line rather than inventing one.
        val byTap = deviceFile(
            id = "p1",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.PAUSED,
            bytesDownloaded = 42_000_000L,
            bytesTotal = 2_300_000_000L,
            pauseKind = DeviceDownloadPauseKind.USER,
        )
        assertEquals("Paused", deviceStatusLine(byTap))
        val stopped = deviceFile(
            id = "p2",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.PAUSED,
            bytesDownloaded = 42_000_000L,
            bytesTotal = 2_300_000_000L,
            pauseKind = DeviceDownloadPauseKind.STOPPED,
        )
        assertEquals("Paused", deviceStatusLine(stopped))
        val oldRow = deviceFile(
            id = "p3",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = DeviceDownloadState.PAUSED,
            bytesDownloaded = 42_000_000L,
            bytesTotal = 2_300_000_000L,
        )
        assertEquals("Paused", deviceStatusLine(oldRow))
    }

    @Test
    fun bytesSavedLineReadsSavedShare() {
        assertEquals("300 MB of 1.3 GB · 23%", bytesSavedLine(300_000_000L, 1_300_000_000L, 23))
        assertEquals("450 MB", bytesSavedLine(450_000_000L, 0L, null))
        assertEquals(null, bytesSavedLine(0L, 1_000_000_000L, 0))
    }

    @Test
    fun attemptAndSavedLineFoldsAttemptIntoSavedBytes() {
        // Spacious pass (7 Dec 2026): one line on a paused/failed row —
        // the attempt joins the saved bytes with " · ", and either half
        // stands alone when the other is absent.
        assertEquals(
            "Attempt 2 · 300 MB of 1.3 GB · 23%",
            attemptAndSavedLine("Attempt 2", "300 MB of 1.3 GB · 23%"),
        )
        assertEquals("Attempt 3 of 6", attemptAndSavedLine("Attempt 3 of 6", null))
        assertEquals("300 MB of 1.3 GB · 23%", attemptAndSavedLine(null, "300 MB of 1.3 GB · 23%"))
        assertEquals(null, attemptAndSavedLine(null, null))
    }

    @Test
    fun keepProgressLineReadsPercentBytesSpeedEta() {
        val moving = keep(
            id = "7",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = KeepState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
            bytesPerSec = 12_000_000L,
        )
        assertEquals("45% · 450 MB / 1.0 GB", keepProgressBytesLine(moving))
        assertEquals("12.0 MB/s · 45 sec left", keepProgressSpeedLine(moving))
        val calculating = keep(
            id = "8",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = KeepState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
        )
        assertEquals("45% · 450 MB / 1.0 GB", keepProgressBytesLine(calculating))
        assertEquals("checking…", keepProgressSpeedLine(calculating))
        // D11: the keep side follows the same stall rule as the device side.
        val stalled = keep(
            id = "8s",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = KeepState.DOWNLOADING,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
            stalled = true,
        )
        assertEquals("45% · 450 MB / 1.0 GB", keepProgressBytesLine(stalled))
        assertEquals("Stopped — check internet", keepProgressSpeedLine(stalled))
        // P1-13: a NO_SPACE row is stalled, not moving — percent + bytes
        // only, no speed/ETA segment (and never "calculating…").
        val noSpace = keep(
            id = "8n",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = KeepState.NO_SPACE,
            bytesDownloaded = 450_000_000L,
            bytesTotal = 1_000_000_000L,
        )
        assertEquals("45% · 450 MB / 1.0 GB", keepProgressBytesLine(noSpace))
        assertEquals(null, keepProgressSpeedLine(noSpace, includeSpeed = false))
    }

    @Test
    fun remainingFormatsInHoursMinutesAndUnderAMinute() {
        assertEquals("2 h 14 m", formatRemaining(2 * 3_600_000L + 14 * 60_000L))
        assertEquals("42 min", formatRemaining(42 * 60_000L))
        assertEquals("less than a minute", formatRemaining(30_000L))
        // Dev-cleanup (Nov 2026): an unknown countdown is "less than a
        // minute" too — the old "soon" read as "Kept — expires in soon".
        assertEquals("less than a minute", formatRemaining(null))
    }

    @Test
    fun keepProgressLineBeforeTheFirstByteIsJustStarting() {
        // Dev-cleanup (Nov 2026): while nothing has arrived and the total
        // is unknown there are no byte counts to show — the old
        // "0 KB / unknown size · calculating…" read as a broken counter.
        val starting = keep(
            id = "9",
            title = "Echoes of Silence",
            printLabel = "1080p · High bitrate",
            state = KeepState.DOWNLOADING,
            bytesDownloaded = 0L,
            bytesTotal = 0L,
        )
        assertEquals("Starting…", keepProgressBytesLine(starting))
        assertEquals(null, keepProgressSpeedLine(starting))
    }

    @Test
    fun downloadsSkeletonRendersRowsWhileLoading() {
        compose.setContent {
            RaddStreamTheme { DownloadsSkeleton() }
        }
        compose.onNodeWithTag("downloadsSkeleton").assertIsDisplayed()
    }

    @Test
    fun failedKeepRowShowsFailedAndRetryIcon() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "8",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.FAILED,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Failed — retry")).assertCountEquals(0)
        compose.onAllNodes(hasText("Stopped — tap Retry")).assertCountEquals(0)
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Fall")).assertIsDisplayed()
    }

    @Test
    fun readyKeepRowShowsPlayAndDelete() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "9",
                        title = "Severance",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.READY,
                        bytesDownloaded = 1_300_000_000L,
                        bytesTotal = 1_300_000_000L,
                        streamHandle = "handle-9",
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Ready to watch without internet").assertIsDisplayed()
        compose.onAllNodes(hasText("Severance")).assertCountEquals(1)
        compose.onNode(hasContentDescription("Severance")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Play Severance")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Delete Severance")).assertIsDisplayed()
    }

    @Test
    fun rowTitleSpokenStripsTrailingYearButKeepsRealWords() {
        compose.setContent {
            RaddStreamTheme {
                Column {
                    DeviceDownloadRow(
                        item = deviceFile(
                            id = "d4",
                            title = "Salaar (2023)",
                            printLabel = "1080p · High bitrate",
                            state = DeviceDownloadState.READY,
                            bytesDownloaded = 1_300_000_000L,
                            bytesTotal = 1_300_000_000L,
                            localUri = "content://media/salaar.mp4",
                        ),
                        onPlay = {},
                        onPause = {},
                        onResume = {},
                        onRemove = {},
                    )
                    DeviceDownloadRow(
                        item = deviceFile(
                            id = "d5",
                            title = "Scary Movie",
                            printLabel = "720p",
                            state = DeviceDownloadState.READY,
                            bytesDownloaded = 800_000_000L,
                            bytesTotal = 800_000_000L,
                            localUri = "content://media/scary.mp4",
                        ),
                        onPlay = {},
                        onPause = {},
                        onResume = {},
                        onRemove = {},
                    )
                }
            }
        }
        // Title paints once per row, year stripped; the spoken
        // title strips it too. A trailing "Movie" the row cannot
        // prove is a suffix stays put in both.
        compose.onAllNodes(hasText("Salaar")).assertCountEquals(1)
        compose.onAllNodes(hasText("Scary Movie")).assertCountEquals(1)
        compose.onNode(hasContentDescription("Salaar")).assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Salaar (2023)")).assertCountEquals(0)
        compose.onNode(hasContentDescription("Scary Movie")).assertIsDisplayed()
        compose.onAllNodes(hasText("Ready to watch without internet")).assertCountEquals(2)
    }

    @Test
    fun storageCardShowsUsedShareAndFreeUpSpace() {
        var clicked = false
        compose.setContent {
            RaddStreamTheme {
                StorageCard(
                    storage = StorageInfo(
                        freeBytes = 29_600_000_000L,
                        totalBytes = 32_000_000_000L,
                    ),
                    onFreeUpSpace = { clicked = true },
                )
            }
        }
        compose.onNodeWithText("29.6 GB free").assertIsDisplayed()
        compose.onNode(hasContentDescription("How to free space")).performClick()
        assertTrue(clicked)
    }

    @Test
    fun storageCardWithoutStorageHidesFreeUpSpace() {
        compose.setContent {
            RaddStreamTheme {
                StorageCard(storage = null)
            }
        }
        compose.onNodeWithText("Phone space not available.").assertIsDisplayed()
        compose.onNodeWithText("HOW TO FREE SPACE").assertDoesNotExist()
    }

    @Test
    fun freeUpSpaceMessageNamesRealBytes() {
        assertEquals(
            "Downloads here use 1.3 GB. Remove a finished title with its × to free space.",
            freeUpSpaceMessage(1_300_000_000L),
        )
        assertEquals(
            "Nothing downloaded here yet — there is nothing to free up.",
            freeUpSpaceMessage(0L),
        )
    }

    @Test
    fun qualityPaintedOnceOnDownloadingRow() {
        // Team D3 reverses Lane9d quality-zero: the saved quality
        // paints exactly once (small, beside the episode tag) so a
        // 480p save and a 1080p save are tellable apart. Rank/size
        // still paint zero times.
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1b",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Waiting").assertIsDisplayed()
        compose.onAllNodes(hasText("1080p", substring = true)).assertCountEquals(1)
        compose.onAllNodes(hasText("High bitrate")).assertCountEquals(0)
        compose.onAllNodes(hasText("1.0 GB", substring = true)).assertCountEquals(1)
        compose.onNode(hasContentDescription("Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun stalledDeviceRowSaysStalledNotCalculating() {
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1st",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                        stalled = true,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Stopped").assertIsDisplayed()
        compose.onAllNodes(hasText("Stalled — check connection")).assertCountEquals(0)
        compose.onAllNodes(hasText("calculating", substring = true)).assertCountEquals(0)
        // A stalled device row offers Retry, not Pause.
        compose.onNode(hasContentDescription("Retry Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertDoesNotExist()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun stalledKeepRowSaysStalledNotCalculating() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "7st",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.DOWNLOADING,
                        bytesDownloaded = 450_000_000L,
                        bytesTotal = 1_000_000_000L,
                        stalled = true,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithText("Stopped").assertIsDisplayed()
        compose.onAllNodes(hasText("Stalled — check connection")).assertCountEquals(0)
        compose.onAllNodes(hasText("calculating", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun failedDeviceRowPaintsNoAttempt() {
        // Lane9d: attempt paints zero times — percent + Failed +
        // reason + Retry icon only.
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d6a",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.FAILED,
                        bytesDownloaded = 100_000_000L,
                        bytesTotal = 1_000_000_000L,
                        failureReason = "The download stopped before it finished.",
                        attempts = 2,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNodeWithText("10%").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Attempt", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("Try 2", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("100 MB", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
    }

    @Test
    fun failedKeepRowPaintsNoAttempt() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "15a",
                        title = "Fall",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.FAILED,
                        failureReason = "This copy stopped. Try another copy.",
                        attempt = 3,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Starting").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onAllNodes(hasText("Attempt", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("Try 3", substring = true)).assertCountEquals(0)
        compose.onNode(hasContentDescription("Retry Fall")).assertIsDisplayed()
    }

    @Test
    fun queuedDeviceRowOffersPause() {
        // 3926: QUEUED includes Starting/minting — Pause must work there
        // (Bandaa sat in Starting with no pause tap). Cancel stays too.
        compose.setContent {
            RaddStreamTheme {
                DeviceDownloadRow(
                    item = deviceFile(
                        id = "d1qp",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = DeviceDownloadState.QUEUED,
                    ),
                    onPlay = {},
                    onPause = {},
                    onResume = {},
                    onRemove = {},
                )
            }
        }
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun queuedKeepRowOffersPause() {
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "13p",
                        title = "Echoes of Silence",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.QUEUED,
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNode(hasContentDescription("Pause Echoes of Silence")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Cancel Echoes of Silence")).assertIsDisplayed()
    }

    @Test
    fun finishedKeepRowSaysDownloaded() {
        // Finished keep: title + check + "Ready to watch without internet", same as device.
        // Frame-audit D5 (29 Nov 2026): the check lives in the DoneCheck
        // icon — "Downloaded ✓" in words was a second checkmark.
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "9d",
                        title = "Severance",
                        printLabel = "1080p · High bitrate",
                        state = KeepState.READY,
                        bytesDownloaded = 1_300_000_000L,
                        bytesTotal = 1_300_000_000L,
                        streamHandle = "handle-9",
                    ),
                    onPlay = {},
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNodeWithText("Ready to watch without internet").assertIsDisplayed()
        compose.onAllNodes(hasText("Downloaded · in app")).assertCountEquals(0)
        compose.onAllNodes(hasText("Severance")).assertCountEquals(1)
        compose.onNode(hasContentDescription("Severance")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Play Severance")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Delete Severance")).assertIsDisplayed()
    }

    @Test
    fun readyKeepWithoutStreamHandleStillShowsPlay() {
        var plays = 0
        compose.setContent {
            RaddStreamTheme {
                KeptItemRow(
                    item = keep(
                        id = "local-only",
                        title = "Local Only Film",
                        printLabel = "720p",
                        state = KeepState.READY,
                        bytesDownloaded = 500_000_000L,
                        bytesTotal = 500_000_000L,
                        streamHandle = null,
                    ),
                    onPlay = { plays++ },
                    onCancel = {},
                    onRetry = {},
                )
            }
        }
        compose.onNode(hasContentDescription("Play Local Only Film"))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, plays)
    }
}
