package com.raddstream.app.player

import com.raddstream.app.data.isLocalResumeUri
import com.raddstream.app.data.localResumeKey
import com.raddstream.app.viewmodel.ResumeSeed
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** b3718 regression lane: keep-waiting, resume seed, PiP, quality, sheets, scenarios. */
class B3718RegPlayerTest {

    private fun vmSource() = File(
        "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
    ).readText()

    @Test
    fun `keep waiting loads before dismiss so dismiss cannot cancel the retry`() {
        val body = vmSource().substringAfter("fun keepWaitingAfterGiveUp()")
            .substringBefore("fun dismissGiveUp()")
        val retryAt = body.indexOf("retryCurrentCandidates()")
        val clearAt = body.indexOf("store.clearGaveUp()")
        assertTrue(retryAt >= 0 && clearAt > retryAt)
        assertFalse(body.contains("KeepWaitingAction.REARM"))
        assertFalse(body.contains("dismissDeadlineGiveUp()"))
        // Every why loads something.
        HandoffWhy.entries.forEach { why ->
            assertEquals(
                PlayerAuditPolicy.KeepWaitingAction.RETRY,
                PlayerAuditPolicy.keepWaitingAction(why, false),
            )
            assertEquals(
                PlayerAuditPolicy.KeepWaitingAction.RETRY,
                PlayerAuditPolicy.keepWaitingAction(why, true),
            )
        }
    }

    @Test
    fun `local resume seed applies before sync and sync only enriches`() {
        // Local seed lands with no sync answer at all (timeout = null).
        assertEquals(90_000L, ResumeSeed.localFirstSeed(null, 90_000L))
        assertNull(ResumeSeed.enrichedSeed(90_000L, null))
        // A later synced row enriches; an older one never regresses.
        assertEquals(120_000L, ResumeSeed.enrichedSeed(90_000L, 120_000L))
        assertNull(ResumeSeed.enrichedSeed(90_000L, 30_000L))
        // Wiring: local write precedes the sync read; timeout wraps sync only.
        val body = vmSource().substringAfter("private suspend fun seedResumeFromStoredPositions")
            .substringBefore("// ── The visible quality switch")
        val localAt = body.indexOf("ResumeSeed.localFirstSeed")
        val syncAt = body.indexOf("syncAccountRepository.resumePositionMs")
        assertTrue(localAt >= 0 && syncAt > localAt)
        assertTrue(body.contains("withTimeoutOrNull(syncTimeoutMs)"))
        assertFalse(vmSource().contains("withTimeoutOrNull(PlayerAuditPolicy.LOCAL_SEED_TIMEOUT_MS)"))
    }

    @Test
    fun `loopback download resume survives proxy port changes`() {
        assertTrue(isLocalResumeUri("http://127.0.0.1:51234/movie.mkv"))
        assertFalse(isLocalResumeUri("https://127.0.0.1.evil.example/movie.mkv"))
        assertEquals(
            localResumeKey("http://127.0.0.1:51234/movie.mkv"),
            localResumeKey("http://127.0.0.1:60001/movie.mkv"),
        )
    }

    @Test
    fun `auto pip reads play intent and manual refusal keeps eligibility`() {
        assertTrue(PlayerAuditPolicy.pipAutoEnterEnabled(true, true, false, false))
        assertFalse(PlayerAuditPolicy.pipAutoEnterEnabled(true, false, false, false))
        val screen = File("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt").readText()
        assertTrue(screen.contains("pipAutoEnterEnabled(state.autoPip, state.playWhenReady"))
        val utils = File("src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreenUtils.kt").readText()
        assertFalse(utils.contains("autoEnter = false"))
        assertTrue(utils.contains("autoEnter = autoEnter"))
        // Intent flips synchronously in the tap handler.
        val toggle = vmSource().substringAfter("fun togglePlayPause()")
            .substringBefore("private var seekableLatch")
        assertTrue(toggle.contains("it.copy(playWhenReady = true)"))
        assertTrue(toggle.contains("it.copy(playWhenReady = false)"))
    }

    @Test
    fun `compound quality bands keep real tokens, titles drop`() {
        assertEquals("720P · HINDI", PlayerAuditPolicy.qualityBandLabel("720p Hindi"))
        assertEquals("1080P · HDR", PlayerAuditPolicy.qualityBandLabel("1080p HDR"))
        assertEquals("720P · CAM", PlayerAuditPolicy.qualityBandLabel("720p CAM"))
        assertEquals("HDR", PlayerAuditPolicy.qualityBandLabel("HDR"))
        assertEquals("CAM", PlayerAuditPolicy.qualityBandLabel("cam"))
        assertEquals("4K · HDR", PlayerAuditPolicy.qualityBandLabel("4K HDR"))
        assertNull(PlayerAuditPolicy.qualityBandLabel("One Piece"))
        assertNull(PlayerAuditPolicy.qualityBandLabel("1917"))
        assertEquals(720, PlayerAuditPolicy.bandHeight("720p Hindi"))
        assertEquals(720, bandHeight("720p Hindi"))
        assertEquals(0, bandHeight("One Piece"))
    }

    @Test
    fun `quality sheet rows and canSwitch count the same set`() {
        val titleRungs = PlayerUiState(
            qualityRungs = listOf(
                LadderRung(band = "One Piece", streamId = "a"),
                LadderRung(band = "One Piece", streamId = "b"),
            ),
        )
        // Not a lone Auto: both copies stay switchable, honestly named.
        assertEquals(listOf("Quality unknown", "Quality unknown 2"), titleRungs.qualitySheetRows.map { it.second })
        assertTrue(titleRungs.canSwitchQuality)
        val single = PlayerUiState(
            qualityRungs = listOf(LadderRung(band = "720p Hindi", streamId = "a")),
        )
        assertEquals(listOf("720P · HINDI"), single.qualitySheetRows.map { it.second })
        assertFalse(single.canSwitchQuality)
        assertFalse(PlayerUiState().canSwitchQuality)
    }

    @Test
    fun `quality select early returns close sheet and speak`() {
        val body = vmSource().substringAfter("fun selectQualityBand(band: String?, fromStepDown: Boolean = false)")
            .substringBefore("private fun commitQualitySwitch")
        assertTrue(body.contains("Quality choices are not available"))
        // Message paths hide the sheet first (snackbar under dialog is invisible).
        assertTrue(body.indexOf("hideQualitySheet()") < body.indexOf("That quality is not offered"))
        // Exact band wins over same-height sibling (720p Hindi vs English).
        assertTrue(body.contains("it.band.equals(targetBand, ignoreCase = true)"))
    }

    @Test
    fun `data saver switch applies synchronously and caps compound bands`() {
        val body = vmSource().substringAfter("fun setDataSaver(enabled: Boolean)")
            .substringBefore("fun toggleDataSaver()")
        assertTrue(body.indexOf("dataSaver = enabled") < body.indexOf("saveDataSaver(enabled)"))
        assertTrue(body.contains("it.copy(dataSaver = enabled)"))
        val sheets = File("src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt").readText()
        assertTrue(sheets.contains("vm.setDataSaver(it)"))
        assertEquals(
            "480p Hindi",
            DataSaver.capBand("720p Hindi", listOf("720p Hindi", "480p Hindi"), dataSaver = true, onWifi = false),
        )
        assertEquals(
            "720p Hindi",
            DataSaver.capBand("720p Hindi", listOf("720p Hindi"), dataSaver = true, onWifi = false),
        )
    }

    @Test
    fun `sheet close preserves prior play state`() {
        // Resume only a sheet-caused pause, only when no sheet remains.
        assertTrue(PlayerAuditPolicy.sheetCloseShouldResume(true, false))
        assertFalse(PlayerAuditPolicy.sheetCloseShouldResume(true, true))
        assertFalse(PlayerAuditPolicy.sheetCloseShouldResume(false, false))
        // hideAllSheets clears every flag (no resurrection/tap-eating)
        // and runs the resume contract.
        val state = PlayerUiState(
            subtitleSheetVisible = true, tracksSheetVisible = true,
            qualitySheetVisible = true, moreSheetVisible = true,
            queueSheetVisible = true, eqSheetVisible = true,
        )
        assertFalse(state.withAllSheetsHidden().anySheetVisible)
        val body = vmSource().substringAfter("fun hideAllSheets()")
            .substringBefore("fun showSleepSheet()")
        assertTrue(body.contains("withAllSheetsHidden()"))
        assertTrue(body.contains("resumeAfterSheet()"))
        // Sheets never pause in the first place (MX panels).
        assertFalse(vmSource().contains("pauseForSheet()"))
        // Lock and episode change clear sheets through the same door.
        val lock = vmSource().substringAfter("fun setLocked(locked: Boolean)")
            .substringBefore("fun unlockWithKidsPin()")
        assertTrue(lock.contains("withAllSheetsHidden()"))
        assertTrue(vmSource().contains("if (b != null) hideAllSheets()"))
        // Rotation: configChanges keeps the activity (and VM sheet
        // flags) instead of recreating into a resurrected sheet.
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("orientation|screenSize"))
        // Rapid CC/audio switching: the manual language guard is set
        // synchronously in selectTrack, so a tracks re-report cannot
        // re-apply the stale stored preference over the latest pick.
        val select = vmSource().substringAfter("private fun selectTrack(")
            .substringBefore("// ── Subtitles: settings")
        assertTrue(select.contains("manualAudioLanguage = language"))
        assertTrue(select.contains("manualSubtitleLanguage = language"))
    }

    @Test
    fun `scenario pins movie season pack live`() {
        // Movie: no Prev, no Next even with a stale hasNext.
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(false, 0, 0))
        assertFalse(PlayerAuditPolicy.canShowNext(false, false, true))
        // Season: Prev inside season / at S2E1; Next only with successor.
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 1, 2))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 2, 1))
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(false, 1, 1))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, true))
        // Pack last episode (known-false): no Next. Unknown
        // successor while loading: Next shows tappable (Lane C2).
        assertFalse(PlayerAuditPolicy.canShowNext(false, true, false))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, null))
        // Live: no Prev/Next/seek.
        assertFalse(PlayerAuditPolicy.canShowPreviousButton(true, 1, 2))
        assertFalse(PlayerAuditPolicy.canShowNext(true, true, true))
        assertFalse(PlayerAuditPolicy.canSeek(isLive = true, stagedLive = false, locked = false))
        // Next pill: near end only, successor title required.
        assertTrue(showInPlaybackNext(980_000, 1_000_000, true, false, false))
        assertFalse(showInPlaybackNext(500_000, 1_000_000, true, false, false))
        assertFalse(showInPlaybackNext(980_000, 1_000_000, false, false, false))
        assertFalse(showInPlaybackNext(980_000, 1_000_000, true, true, false))
    }

    @Test
    fun `failover hops preserve hindi audio english subs and position`() {
        // Defaults: Hindi audio first, English subtitles.
        assertEquals("Hindi", LanguageDefaults.effectiveAudioLanguage(null, "desi_dubs"))
        assertEquals("English", LanguageDefaults.effectiveSubtitleLanguage(null, "desi_dubs"))
        // A hop re-reports tracks; the same policies re-pick Hindi/English
        // from the new candidate's rows (English selected by default).
        val audio = listOf(
            AudioTrackRow("g0-t0", "eng", "English", selected = true),
            AudioTrackRow("g0-t1", "hin", "Hindi"),
        )
        assertEquals("g0-t1", AudioTrackPolicy.pickPreferred(audio, "Hindi", "Urdu"))
        val subs = listOf(
            AudioTrackRow("g1-t0", "hin", "Hindi", selected = true),
            AudioTrackRow("g1-t1", "eng", "English"),
        )
        assertEquals(
            SubtitleTrackDecision.Select("g1-t1"),
            SubtitleTrackPolicy.decide(subs, "English"),
        )
        // Position: every failover branch carries preservePositionMs.
        val service = File(
            "src/main/kotlin/com/raddstream/app/player/PlaybackService.kt",
        ).readText()
        val apply = service.substringAfter("private fun applyDecision(")
            .substringBefore("private fun bandOfRendition")
        assertTrue(apply.contains("resumeGuardMs = maxOf(resumeGuardMs, preservePositionMs)"))
        assertEquals(7, apply.split("pendingResumeMs = preservePositionMs.takeIf").size - 1)
        // Bounded: max_ranks handoff exists in the machine.
        val machine = File(
            "src/main/kotlin/com/raddstream/app/player/RenditionFailover.kt",
        ).readText()
        assertTrue(machine.contains("ranksBurned >= policy.maxRanks"))
    }
}
