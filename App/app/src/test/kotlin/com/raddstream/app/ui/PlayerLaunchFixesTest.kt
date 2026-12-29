package com.raddstream.app.ui

import com.raddstream.app.player.PlayerCenterFeedback
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.StartDeadlineStage
import com.raddstream.app.player.StartPhase
import com.raddstream.app.player.playerBottomChromeVisible
import com.raddstream.app.player.playerCenterFeedback
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Launch fixes (13 Dec 2026): one centre narrator at a time, truthful
 * quality/audio labels, and gesture feedback that only promises what
 * the player can do. The pure decisions are asserted directly; the
 * one-line wirings a refactor could silently drop are source-scanned,
 * in the PlayerPolishFixesTest pattern.
 */
class PlayerLaunchFixesTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun read(relativePath: String): String {
        val file = File(repoRoot, relativePath)
        assertTrue("source file $relativePath is missing at ${file.path}", file.isFile)
        return file.readText()
    }

    private val screen: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
    }
    private val gestures: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerGestures.kt")
    }
    private val sheets: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt")
    }
    private val viewModel: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
    }

    // ── One centre narrator ─────────────────────────────────────────────

    @Test
    fun `a slow start shows no centre card, only the top dot narrator`() {
        assertEquals(
            PlayerCenterFeedback.SPINNER,
            playerCenterFeedback(
                startPhase = StartPhase.STARTING,
                startDeadlineStage = StartDeadlineStage.HINT,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = true,
            ),
        )
        assertEquals(
            PlayerCenterFeedback.NONE,
            playerCenterFeedback(
                startPhase = StartPhase.CONNECTING_PLAYER,
                startDeadlineStage = StartDeadlineStage.ACTIONS,
                isBuffering = false,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = false,
            ),
        )
    }

    @Test
    fun `the silent first seconds show only the spinner, after the anti-flicker gate`() {
        assertEquals(
            PlayerCenterFeedback.SPINNER,
            playerCenterFeedback(
                startPhase = StartPhase.STARTING,
                startDeadlineStage = StartDeadlineStage.SILENT,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = true,
            ),
        )
        assertEquals(
            PlayerCenterFeedback.NONE,
            playerCenterFeedback(
                startPhase = StartPhase.STARTING,
                startDeadlineStage = StartDeadlineStage.SILENT,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = false,
            ),
        )
    }

    @Test
    fun `a mid-play stall shows no centre plate, only the top dot narrator`() {
        assertEquals(
            PlayerCenterFeedback.SPINNER,
            playerCenterFeedback(
                startPhase = StartPhase.NONE,
                startDeadlineStage = StartDeadlineStage.SILENT,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = true,
            ),
        )
        // Buffering even with playing flag (seek stall) shows plate.
        assertEquals(
            PlayerCenterFeedback.SPINNER,
            playerCenterFeedback(
                startPhase = StartPhase.NONE,
                startDeadlineStage = StartDeadlineStage.SILENT,
                isBuffering = true,
                isPlaying = true,
                blockingCardVisible = false,
                feedbackVisible = true,
            ),
        )
        assertEquals(
            PlayerCenterFeedback.NONE,
            playerCenterFeedback(
                startPhase = StartPhase.NONE,
                startDeadlineStage = StartDeadlineStage.SILENT,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = false,
            ),
        )
    }

    @Test
    fun `a blocking card silences every centre narrator`() {
        for (phase in StartPhase.entries) {
            assertEquals(
                PlayerCenterFeedback.NONE,
                playerCenterFeedback(
                    startPhase = phase,
                    startDeadlineStage = StartDeadlineStage.ACTIONS,
                    isBuffering = true,
                    isPlaying = false,
                    blockingCardVisible = true,
                    feedbackVisible = true,
                ),
            )
        }
        assertEquals(
            PlayerCenterFeedback.SPINNER,
            playerCenterFeedback(
                startPhase = StartPhase.STARTING,
                startDeadlineStage = StartDeadlineStage.GIVE_UP,
                isBuffering = true,
                isPlaying = false,
                blockingCardVisible = false,
                feedbackVisible = true,
            ),
        )
    }

    @Test
    fun `the bottom chrome stays up during a start but stands down under a resume offer and a blocking card`() {
        assertTrue(playerBottomChromeVisible(true, StartPhase.NONE, false, false))
        assertFalse(playerBottomChromeVisible(false, StartPhase.NONE, false, false))
        // 3669: a long buffering wait keeps seekbar + pause reachable.
        assertTrue(playerBottomChromeVisible(true, StartPhase.STARTING, false, false))
        assertFalse(playerBottomChromeVisible(true, StartPhase.NONE, true, false))
        assertFalse(playerBottomChromeVisible(true, StartPhase.NONE, false, true))
    }

    @Test
    fun `the screen gates each centre layer on the one decision`() {
        assertFalse(screen.contains("CenterSpinner(state)"))
        // 3685: no big Preparing/buffering card over the centre.
        assertFalse(screen.contains("StartNoticeCard("))
        assertFalse(screen.contains("StuckBufferCard("))
        assertTrue(screen.contains("visible = bottomChromeVisible"))
        // The settled banner is a footnote: never over a start or a card.
        assertTrue(screen.contains("state.resumeOfferMs == null"))
    }

    // ── Truthful quality / audio labels ─────────────────────────────────

    @Test
    fun `the quality choice names Auto, a manual pick, or nothing`() {
        assertEquals(
            "Auto · 480P",
            PlayerUiState(qualityAuto = true, autoQualityBand = "480p", qualityBand = "720p")
                .qualityChoiceLabel,
        )
        assertEquals("Auto", PlayerUiState(qualityAuto = true).qualityChoiceLabel)
        assertEquals(
            "1080P",
            PlayerUiState(qualityAuto = false, qualityBand = "1080p").qualityChoiceLabel,
        )
        // No ladder, no band (live / deep link): no invented choice.
        assertNull(PlayerUiState(qualityAuto = false).qualityChoiceLabel)
        assertNull(PlayerUiState(qualityAuto = false, qualityBand = " ").qualityChoiceLabel)
    }

    @Test
    fun `unsupported tracks are labelled and cannot be picked`() {
        assertTrue(sheets.contains("player_track_unsupported_label"))
        // Audio rows (Tracks sheet only; subtitle sheet is subtitles-only
        // since duplicate removal) disable unsupported tracks. Subtitle
        // rows stay enabled on purpose (3582): a text track Media3
        // flags supported=false still renders on a manual pick, and
        // disabling it blocked the English default.
        assertEquals(
            "audio rows must disable unsupported tracks",
            1,
            Regex("enabled = track\\.supported").findAll(sheets).count(),
        )
        // Quality lives on the top pill / quality sheet, not a duplicate More row.
        assertTrue(sheets.contains("state.qualityChoiceLabel"))
    }

    // ── Gesture honesty ─────────────────────────────────────────────────

    @Test
    fun `the scrub gesture only previews where a seek can land`() {
        assertTrue(
            "horizontal scrub must ride seekEnabled (live/unseekable/locked refuse)",
            gestures.contains("horizontalScrubEnabled = state.seekEnabled"),
        )
    }

    @Test
    fun `gesture lanes read the current pane size, not the first frame's`() {
        assertTrue(gestures.contains(".onSizeChanged { paneSizeState = it }"))
        assertTrue(gestures.contains("latestPaneSize"))
        assertFalse(
            "a size captured once in pointerInput(Unit) goes stale on rotation",
            gestures.contains("val paneSize: androidx.compose.ui.unit.IntSize = this.size"),
        )
    }

    @Test
    fun `an ended title restarts on the shared toggle and boost needs playback`() {
        assertTrue(viewModel.contains("if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)"))
        assertTrue(
            viewModel.contains(
                "if (!s.isPlaying || s.isEnded || s.startPhase != StartPhase.NONE) return",
            ),
        )
    }

    @Test
    fun `auto PiP calls the current launcher, not a stale window shape`() {
        assertTrue(screen.contains("val latestLaunchPip by rememberUpdatedState(launchPip)"))
        assertTrue(screen.contains("latestLaunchPip()"))
    }
}
