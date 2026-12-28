package com.raddstream.app.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team C (24 Dec 2026, APK4430 Stranger black): Next/Prev and the
 * three-dots must stay reachable while loading, manual quality
 * steps down at about 8 s with one toast, and the all-fail row is
 * Retry + Change quality (+ Next for a series), never Retry alone.
 */
class TeamCNextStepDownTest {

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"))
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path from ${File(".").absolutePath}")
    }

    @Test
    fun `bottom next prev reachable during loading even if controls toggled off`() {
        // Loading: bottom chrome (Prev/Play/Next) shows on its own.
        assertTrue(playerBottomChromeVisible(false, StartPhase.STARTING, false, false))
        assertTrue(playerBottomChromeVisible(false, StartPhase.CONNECTING_PLAYER, false, false))
        assertTrue(playerBottomChromeVisible(true, StartPhase.STARTING, false, false))
        // Playing with chrome hidden stays hidden; tap brings it back.
        assertFalse(playerBottomChromeVisible(false, StartPhase.NONE, false, false))
        assertTrue(playerBottomChromeVisible(true, StartPhase.NONE, false, false))
        // All-fail row owns the bottom seat; Next rides that row.
        assertFalse(playerBottomChromeVisible(true, StartPhase.NONE, true, false))
        assertFalse(playerBottomChromeVisible(false, StartPhase.STARTING, true, false))
        // Resume offer still owns the screen alone.
        assertFalse(playerBottomChromeVisible(false, StartPhase.STARTING, false, true))
    }

    @Test
    fun `next unknown tappable loading and playing, prev from episode one`() {
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, null, 1, 1))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, true, 1, 1))
        assertFalse(PlayerAuditPolicy.canShowNext(false, true, false, 1, 8))
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(false, 1, 1))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 1, 2))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 2, 1))
    }

    @Test
    fun `more dots never clipped narrow, no secondary top tools`() {
        assertFalse(
            PlayerAuditPolicy.topBarSecondaryToolsVisible(
                PlayerAuditPolicy.TopBarChromeMode.MINIMAL,
            ),
        )
        assertTrue(
            PlayerAuditPolicy.topBarSecondaryToolsVisible(
                PlayerAuditPolicy.TopBarChromeMode.COMPACT,
            ),
        )
        assertTrue(
            PlayerAuditPolicy.topBarSecondaryToolsVisible(
                PlayerAuditPolicy.TopBarChromeMode.FULL,
            ),
        )
        val chrome = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        // Exact Gemini landscape (27 Dec 2026): every seat present —
        // PiP never width-gated away; flexible title/buffering seats
        // absorb narrow widths so music/CC/film/PiP/720P/dots never
        // clip. No gear icon in the player top bar.
        assertFalse(chrome.contains("topBarSecondaryToolsVisible(chromeMode)"))
        assertTrue(chrome.contains("weight(3f, fill = false).widthIn(max = seatBudget.titleMaxDp.dp)"))
        assertTrue(chrome.contains("ic_player_pip"))
        assertTrue(chrome.contains("ic_player_more"))
        assertFalse(chrome.contains("ic_tab_settings"))
        assertTrue(chrome.contains("onShowMoreSheet()"))
    }

    @Test
    fun `explicit sheets survive blocking error, quality and queue included`() {
        val state = PlayerUiState(
            moreSheetVisible = true,
            qualitySheetVisible = true,
            queueSheetVisible = true,
            speedSheetVisible = true,
        )
        val cleared = state.withBlockingCardSheetsHidden()
        assertTrue(cleared.moreSheetVisible)
        assertTrue(cleared.qualitySheetVisible)
        assertTrue(cleared.queueSheetVisible)
        val screen = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        assertFalse(screen.contains("!blockingCardVisible && state.qualitySheetVisible"))
        assertFalse(screen.contains("!blockingCardVisible && state.queueSheetVisible"))
    }

    @Test
    fun `all fail row always retry change quality and series next`() {
        val screen = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        // Change quality never vanishes because rows have not landed:
        // the sheet always carries Auto + honest rows.
        assertFalse(screen.contains("qualitySheetRows.isNotEmpty()"))
        assertTrue(screen.contains("onChangeQuality = { vm.changeQualityFromError() }"))
        assertTrue(screen.contains("onNextEpisode = if ("))
        // Error only after every silent wave: autoWavePending gates it.
        assertFalse(PlayerUiState(deadlineGiveUp = true, autoWavePending = true).showGiveUpActions)
        assertTrue(PlayerUiState(deadlineGiveUp = true).showGiveUpActions)
    }

    @Test
    fun `manual no frame steps down at 8s once toast label actual`() {
        assertEquals(8_000L, ManualQualityFallbackPolicy.STEP_DOWN_AFTER_MS)
        assertTrue(
            ManualQualityFallbackPolicy.shouldStepDown(
                auto = false, bandStillCurrent = true,
                renderedFrameSinceArm = false, isPlaying = false,
                playWhenReady = true, hasLower = true,
            ),
        )
        assertFalse(
            ManualQualityFallbackPolicy.shouldStepDown(
                auto = true, bandStillCurrent = true,
                renderedFrameSinceArm = false, isPlaying = false,
                playWhenReady = true, hasLower = true,
            ),
        )
        assertFalse(
            ManualQualityFallbackPolicy.shouldStepDown(
                auto = false, bandStillCurrent = true,
                renderedFrameSinceArm = true, isPlaying = false,
                playWhenReady = true, hasLower = true,
            ),
        )
        assertEquals(
            "720p",
            ManualQualityFallbackPolicy.nextLower("1080p", listOf("1080p", "720p", "480p")),
        )
        assertEquals(
            "1080p is slow. Playing 720p.",
            ManualQualityFallbackPolicy.slowMessage("1080p", "720p"),
        )
        val gate = ManualQualityFallbackPolicy.StepDownToastGate()
        assertTrue(gate.tryShow("1080p", "720p"))
        assertFalse(gate.tryShow("1080p", "720p"))
        assertTrue(gate.tryShow("720p", "480p"))
    }

    @Test
    fun `missing episode skip notice names skipped episode`() {
        val notice = PlayerAuditPolicy.episodeSkipNotice(1, 3, 1, 4)
        assertTrue(notice != null && notice.contains("E3") && notice.contains("E4"))
        assertEquals(null, PlayerAuditPolicy.episodeSkipNotice(1, 3, 1, 3))
        assertTrue(PlayerAuditPolicy.canShowPlayerNotice(false, false))
    }
}
