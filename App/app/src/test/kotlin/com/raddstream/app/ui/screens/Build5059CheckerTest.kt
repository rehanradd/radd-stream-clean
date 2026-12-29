package com.raddstream.app.ui.screens

import com.raddstream.app.data.downloads.SharedDownloadGate
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.ResumeGuard
import com.raddstream.app.player.seekResetForNewEpisode
import com.raddstream.app.viewmodel.EpisodeResolveGate
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Build 5059 checker, sections 4 (landscape seats) + 5
 * (episode/seek/download): FULL Gemini seats >= 600dp with
 * buffering never pushing PiP/dots off, latest episode tap only
 * crowns, download gate releases on every terminal path, Waiting
 * shows reason + queue position, seek before frame banks as
 * pendingSeekMs, paints on the seekbar and applies at READY.
 */
class Build5059CheckerTest {

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"))
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path from ${File(".").absolutePath}")
    }

    private fun clearGate() {
        for (owner in listOf("device", "keep")) {
            SharedDownloadGate.releaseAll(owner, reason = "test-clear")
        }
        SharedDownloadGate.setLimit(2)
    }

    @Before fun setUp() = clearGate()
    @After fun tearDown() = clearGate()

    // ── Section 4: landscape seats ──────────────────────────────

    @Test fun fullGeminiSeatsAt600AndAboveCompactOnlyBelow() {
        for (width in listOf(600, 640, 800, 1024)) {
            val budget = PlayerAuditPolicy.topBarSeatBudget(width, buffering = true)
            assertEquals("width $width", PlayerAuditPolicy.TopBarChromeMode.FULL, budget.mode)
            assertEquals("width $width target", 48, budget.targetDp)
        }
        assertEquals(40, PlayerAuditPolicy.topBarSeatBudget(599, true).targetDp)
        assertEquals(40, PlayerAuditPolicy.topBarSeatBudget(480, true).targetDp)
        assertEquals(36, PlayerAuditPolicy.topBarSeatBudget(479, true).targetDp)
        assertEquals(
            listOf("back", "title", "buffering", "music", "cc", "queue", "pip", "quality", "dots"),
            PlayerAuditPolicy.topBarSeatOrder,
        )
        assertEquals(
            listOf("prev", "play", "next", "time", "seek", "remaining", "fit"),
            PlayerAuditPolicy.bottomSeatOrder,
        )
    }

    @Test fun bufferingNeverPushesPipOrDotsOff() {
        // Fixed tools + capped title + capped buffering always fit
        // the pane: buffering truncates, PiP/dots never move off.
        for (width in listOf(360, 479, 480, 568, 599, 600, 640, 720, 800, 900, 1200)) {
            for (buffering in listOf(true, false)) {
                val b = PlayerAuditPolicy.topBarSeatBudget(width, buffering)
                assertTrue(
                    "width $width buffering=$buffering overflow: " +
                        "${b.fixedDp}+${b.titleMaxDp}+${b.bufferingMaxDp}",
                    b.fixedDp + b.titleMaxDp + b.bufferingMaxDp <= width,
                )
                if (!buffering) assertEquals(0, b.bufferingMaxDp)
            }
        }
        // At the checker landscape widths the title keeps real
        // width beside a real buffering seat. 800dp cannot seat
        // fixed 382 + buffering 280 + title 200 (862), so the
        // budget priority gives title its 200 first and buffering
        // the compact-label 218; the full 280 loader seat lands
        // once the pane can pay for both (862dp+, checked at 900).
        val at800 = PlayerAuditPolicy.topBarSeatBudget(800, buffering = true)
        assertEquals(218, at800.bufferingMaxDp)
        assertTrue(at800.titleMaxDp >= 200)
        val at900 = PlayerAuditPolicy.topBarSeatBudget(900, buffering = true)
        assertEquals(280, at900.bufferingMaxDp)
        assertTrue(at900.titleMaxDp >= 200)
        val at600 = PlayerAuditPolicy.topBarSeatBudget(600, buffering = true)
        assertTrue(at600.titleMaxDp >= 96)
        assertTrue(at600.bufferingMaxDp > 0)
    }

    @Test fun chromeReadsPaneWidthAndBudgetCaps() {
        val chrome = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        // Actual pane width, never raw screen width.
        assertFalse(chrome.contains("screenWidthDp"))
        assertTrue(chrome.contains(".topBarSeatBudget(maxWidth.value.toInt(), buffering = true)"))
        assertTrue(chrome.contains("Modifier.width(seatBudget.titleMaxDp.dp).height(48.dp)"))
        assertTrue(chrome.contains("Modifier.width(seatBudget.bufferingMaxDp.dp).height(48.dp)"))
        // Quality pill is a full target in FULL, not a 40dp seat.
        assertTrue(chrome.contains(".height(targetSize)"))
        // Exact seat order in the top row source.
        val top = chrome.substring(
            chrome.indexOf("internal fun TopBar("),
            chrome.indexOf("internal fun playPauseIconRes("),
        )
        // Seat call sites, not parameter names: the bare
        // onShowSubtitleSheet also names the TopBar parameter,
        // which sits before every seat and faked a moved back seat.
        val order = listOf(
            "ic_player_back", "playerDisplayTitle", "player-loader-bytes",
            "ic_player_music_note", "onShowSubtitleSheet()", "ic_action_film",
            "ic_player_pip", "onShowQualitySheet()", "ic_player_more",
        )
        val positions = order.map { top.indexOf(it) }
        assertTrue("seat missing: $positions", positions.all { it >= 0 })
        assertEquals(positions.sorted(), positions)
        // Bottom order prev/play/next/time/seek/-remaining/FIT.
        // Same call-site rule as the top row: bare
        // onTogglePlayPause names the BottomControls parameter
        // before every seat; the play seat is its onClick wiring.
        val bottom = chrome.substring(chrome.indexOf("internal fun BottomControls("))
        val bottomOrder = listOf(
            "ic_player_skip_previous", "onClick = onTogglePlayPause", "ic_player_skip_next",
            "seekbarDisplayPositionMs", "Scrubber(", "remainingMs", "AspectButton(",
        )
        val bottomPositions = bottomOrder.map { bottom.indexOf(it) }
        assertTrue(bottomPositions.all { it >= 0 })
        assertEquals(bottomPositions.sorted(), bottomPositions)
        // Centre clear: no centre transport in landscape chrome.
        assertFalse(chrome.contains("internal fun CenterTransport("))
    }

    @Test fun lockedSeatsNeverMoveWithBufferingQualityOrAspect() {
        // Fixed tool geometry is identical buffering on/off at
        // every width: only the flexible title/buffering caps
        // trade width, so right-anchored tools cannot move.
        for (width in listOf(360, 479, 480, 568, 599, 600, 640, 720, 800, 900, 1200)) {
            val on = PlayerAuditPolicy.topBarSeatBudget(width, buffering = true)
            val off = PlayerAuditPolicy.topBarSeatBudget(width, buffering = false)
            assertEquals("width $width target", on.targetDp, off.targetDp)
            assertEquals("width $width sidePad", on.sidePadDp, off.sidePadDp)
            assertEquals("width $width quality", on.qualityMinDp, off.qualityMinDp)
            assertEquals("width $width fixed", on.fixedDp, off.fixedDp)
        }
        val chrome = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        // Weighted spacer at every width absorbs title/buffering
        // growth; no compact fixed spacer that let tools drift.
        assertTrue(chrome.contains("Spacer(Modifier.weight(1f))"))
        assertFalse(chrome.contains("if (wideChrome) Spacer"))
        // Exact seats: quality pill, aspect button, both times.
        assertTrue(chrome.contains(".width(seatBudget.qualityMinDp.dp)"))
        assertFalse(chrome.contains(".widthIn(min = seatBudget.qualityMinDp.dp)"))
        assertTrue(chrome.contains("Modifier.height(48.dp).width(48.dp)"))
        assertTrue(chrome.contains("modifier = Modifier.width(56.dp)"))
        assertTrue(chrome.contains("modifier = Modifier.width(64.dp)"))
        // Buffering stays beside the title, centre clear.
        assertTrue(chrome.contains("player-loader-bytes"))
        assertFalse(chrome.contains("internal fun CenterTransport("))
        // Chrome fade never scales: icons hold position in every
        // frame of appear/hide.
        val screen = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        assertFalse(screen.contains("scaleIn("))
        assertFalse(screen.contains("scaleOut("))
        // Error row: fixed thirds, Next presence moves nothing.
        val notices = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerNotices.kt",
        )
        assertEquals(3, notices.split("Modifier.weight(1f).heightIn(min = 48.dp)").size - 1)
        assertEquals(2, notices.split("Spacer(Modifier.weight(1f))").size - 1)
    }

    // ── Section 5: episode identity token ───────────────────────

    @Test fun rapidE1E3E4OnlyLatestTapCrowns() {
        val gate = EpisodeResolveGate()
        val e1 = gate.tap(1, 1)
        val e3 = gate.tap(1, 3)
        val e4 = gate.tap(1, 4)
        assertTrue(gate.isStale(e1, 1, 1))
        assertTrue(gate.isStale(e3, 1, 3))
        assertFalse(gate.isStale(e4, 1, 4))
        // Same identity re-tap is never stale.
        val e4Again = gate.tap(1, 4)
        assertFalse(gate.isStale(e4, 1, 4))
        assertFalse(gate.isStale(e4Again, 1, 4))
        // Season-pack print of the latest season is same identity.
        assertFalse(gate.isStale(e4Again, 1, null))
        assertTrue(gate.isStale(e4Again, 2, null))
        // Unnamed resolve started before the latest tap is stale.
        assertTrue(gate.isStale(e1, null, null))
        gate.clear()
        // Old-token resolve stays stale even after the latest tap
        // crowned and cleared; a fresh door captures the new token.
        assertTrue(gate.isStale(e1, 1, 1))
        assertFalse(gate.isStale(gate.capture(), 1, 1))
        assertNull(gate.latestTarget)
    }

    @Test fun staleResolveDroppedAtCrownDoorsWithDebugRow() {
        val detail = source(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        )
        assertTrue(detail.contains("episodeResolveGate.tap(season, episode)"))
        assertTrue(detail.contains("\"action episode-resolve-stale-dropped\""))
        for (door in listOf(
            "playLadder", "playPrint-fetch", "playV2Bundle-mint",
            "playRecipeMint", "playLink",
        )) {
            assertTrue("crown door $door unguarded", detail.contains("\"$door\""))
        }
        val player = source(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(player.contains("++episodeResolveToken"))
        assertTrue(player.contains("\"action episode-resolve-stale-dropped\""))
        assertTrue(player.contains("\"openPrepared-mint\""))
    }

    // ── Section 5: download gate ────────────────────────────────

    @Test fun gateReleaseAfterFailLetsNextDownloadStart() {
        val first = SharedDownloadGate.tryClaimToken("device", "a", 1)
        assertTrue(first != null)
        // Gate full: next title waits.
        assertNull(SharedDownloadGate.tryClaimToken("device", "b", 1))
        // Terminal fail releases the slot; next starts at once.
        assertTrue(
            SharedDownloadGate.releaseToken("device", "a", first!!, reason = "fail"),
        )
        assertEquals(0, SharedDownloadGate.activeCount())
        assertTrue(SharedDownloadGate.tryClaimToken("keep", "b", 1) != null)
    }

    @Test fun oldDriveEndingNeverStealsReclaimedSlot() {
        val old = SharedDownloadGate.tryClaimToken("device", "a", 1)!!
        // Pause frees the slot now; resume re-claims under a fresh token.
        assertTrue(SharedDownloadGate.release("device", "a", reason = "pause"))
        val resumed = SharedDownloadGate.tryClaimToken("device", "a", 1)!!
        assertTrue(resumed != old)
        // The old drive finally ends: it must free nothing.
        assertFalse(
            SharedDownloadGate.releaseToken("device", "a", old, reason = "drive-end"),
        )
        assertEquals(1, SharedDownloadGate.activeCount())
        assertEquals(resumed, SharedDownloadGate.claimToken("device", "a"))
        // Complete/cancel/pause/destroy all release for real.
        assertTrue(SharedDownloadGate.release("device", "a", reason = "complete"))
        SharedDownloadGate.tryClaimToken("device", "x", 2)
        SharedDownloadGate.tryClaimToken("keep", "y", 2)
        assertEquals(1, SharedDownloadGate.releaseAll("device", reason = "destroy"))
        assertEquals(1, SharedDownloadGate.activeCount())
    }

    @Test fun terminalPathsReleaseGateInBothEngines() {
        val service = source(
            "app/src/main/kotlin/com/raddstream/app/data/downloads/DownloadService.kt",
        )
        for (reason in listOf("pause", "pause-all", "cancel", "destroy", "drive-end")) {
            assertTrue("device terminal $reason", service.contains("\"$reason\""))
        }
        val keep = source(
            "app/src/main/kotlin/com/raddstream/app/data/cache/CacheCoordinator.kt",
        )
        for (reason in listOf("pause", "cancel", "preempt", "drive-end")) {
            assertTrue("keep terminal $reason", keep.contains("\"$reason\""))
        }
        val gate = source(
            "app/src/main/kotlin/com/raddstream/app/data/downloads/DownloadConcurrency.kt",
        )
        assertTrue(gate.contains("\"action download-gate-release\""))
        assertTrue(gate.contains("slotsUsed="))
    }

    @Test fun waitingLabelReasonPlusQueuePosition() {
        assertEquals("Waiting for Wi-Fi · next", downloadWaitingLabel(1, true))
        assertEquals("Waiting for Wi-Fi · number 3", downloadWaitingLabel(3, true))
        assertEquals("Waiting for Wi-Fi", downloadWaitingLabel(null, true))
        assertEquals("Waiting · next", downloadWaitingLabel(1, false))
        assertEquals("Waiting · number 3", downloadWaitingLabel(3, false))
        assertEquals("Waiting · slot busy", downloadWaitingLabel(null, false))
    }

    // ── Section 5: seek before frame ────────────────────────────

    @Test fun seekWhileLoadingBanksPaintsAndAppliesAtReady() {
        // Seekbar paints the banked target before any frame.
        val loading = PlayerUiState(
            positionMs = 0L,
            ownStartPositionMs = 0L,
            pendingSeekMs = 754_000L,
            firstFrameRendered = false,
        )
        assertEquals(754_000L, loading.displayPositionMs)
        // Identity change clears the banked seek with the clock.
        val nextEpisode = seekResetForNewEpisode(loading, 0L)
        assertNull(nextEpisode.pendingSeekMs)
        assertEquals(0L, nextEpisode.displayPositionMs)
        // READY decision: wait while loading, apply far, clear landed.
        assertEquals(
            ResumeGuard.PendingSeekAction.WAIT,
            ResumeGuard.pendingSeekAction(754_000L, ready = false, positionMs = 0L),
        )
        assertEquals(
            ResumeGuard.PendingSeekAction.APPLY,
            ResumeGuard.pendingSeekAction(754_000L, ready = true, positionMs = 5_000L),
        )
        assertEquals(
            ResumeGuard.PendingSeekAction.CLEAR,
            ResumeGuard.pendingSeekAction(754_000L, ready = true, positionMs = 753_000L),
        )
        assertEquals(
            ResumeGuard.PendingSeekAction.CLEAR,
            ResumeGuard.pendingSeekAction(null, ready = true, positionMs = 0L),
        )
    }

    @Test fun seekDoorsBankInsteadOfDropping() {
        val player = source(
            "app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(player.contains("bankPreFrameSeek(targetMs)"))
        assertTrue(player.contains("applyPendingSeekOnReady"))
        assertTrue(player.contains("\"action seek-pending-banked\""))
        assertTrue(player.contains("\"action seek-pending-applied-ready\""))
        // Controller-null seek banks and reports success, never drops.
        val seekTo = player.substring(player.indexOf("fun seekTo("))
        assertTrue(seekTo.contains("val c = controller ?: run {"))
    }
}
