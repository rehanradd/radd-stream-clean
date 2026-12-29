package com.raddstream.app.player

import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import com.raddstream.app.ui.screens.bottomChromeExclusionDp
import com.raddstream.app.ui.screens.interpolatedSeekbarMs
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Player deep audit 29 Dec 2026: audio truth, narrator, gestures. */
class PlayerDeepAudit20261229Test {

    private fun option(
        id: String, label: String, raw: String, channels: Int = 0, role: Int = 0,
        language: String = "en",
    ) = TrackUiOption(
        id = id, group = TrackGroup(Format.Builder().build()), trackIndex = 0,
        label = label, language = language, supported = true, selected = false,
        rawLabel = raw, roleFlags = role, channelCount = channels,
    )

    @Test fun sharedTagLabelLanguageWins() {
        assertEquals("English", AudioTrackMatcher.displayAudioName("en", "Hindi"))
        assertEquals("English", AudioTrackMatcher.displayAudioName("en", "English"))
        assertEquals("hin", AudioTrackMatcher.effectiveLanguageCode("en", "Hindi 5.1"))
        val rows = listOf(
            AudioCandidate("h", "en", "Hindi", selected = false),
            AudioCandidate("e", "en", "English", selected = true),
        )
        assertEquals("h", AudioTrackMatcher.matchForced(rows, "Hindi"))
        assertEquals("e", AudioTrackMatcher.matchForced(rows, "English"))
    }

    @Test fun dedupeKeepsDubChannelAndCommentaryApart() {
        val rows = listOf(
            option("1", "Hindi (5.1)", "Hindi", channels = 6),
            option("2", "Hindi (Stereo)", "Hindi", channels = 2),
            option("3", "English (5.1)", "English", channels = 6),
            option("4", "English (Commentary)", "English Commentary", channels = 2, role = 8),
            option("5", "Hindi (5.1)", "Hindi", channels = 6),
        )
        val kept = dedupeTrackRows(rows, { trackDedupeKey(it) }, { it.selected }, { it.supported })
        assertEquals(4, kept.size)
        // Every dimension separates: raw label, exact channels,
        // exact role, declared tag. Only true duplicates collapse.
        val separate = listOf(
            option("a", "Hindi", "Hindi Dubbed", channels = 6),
            option("b", "Hindi", "Hindi Original", channels = 6),
            option("c", "Hindi", "Hindi Dubbed", channels = 8),
            option("d", "Hindi", "Hindi Dubbed", channels = 6, role = 2),
            option("e", "Hindi", "Hindi Dubbed", channels = 6, language = "hi"),
            option("f", "Hindi", "Hindi Dubbed", channels = 6),
        )
        assertEquals(
            5,
            dedupeTrackRows(separate, { trackDedupeKey(it) }, { it.selected }, { it.supported }).size,
        )
        assertEquals(" (5.1)", trackLabelSuffix(rows[0]))
        assertEquals(" (Stereo, Commentary)", trackLabelSuffix(rows[3]))
    }

    @Test fun narratorStaysUntilFirstFrame() {
        val black = PlayerUiState(
            connected = true, isPlaying = true, playWhenReady = true,
            firstFrameRendered = false, durationMs = 60_000L,
        )
        assertTrue(black.awaitingFirstFrame)
        assertEquals(StartPhase.STARTING, black.startPhase)
        val framed = black.copy(firstFrameRendered = true)
        assertFalse(framed.awaitingFirstFrame)
        assertEquals(StartPhase.NONE, framed.startPhase)
        assertTrue(posterSeedVisible("http://x/p.jpg", StartPhase.NONE, true, false, false,
            firstFrameRendered = false, playWhenReady = true))
        assertFalse(posterSeedVisible("http://x/p.jpg", StartPhase.NONE, true, false, false,
            firstFrameRendered = true, playWhenReady = true))
        assertTrue(bufferingLabelVisible(true, false, false, StartPhase.NONE,
            firstFrameRendered = false, playWhenReady = true))
        assertFalse(PlayerAuditPolicy.controlsAutoHideAllowed(
            true, true, false, true, false, firstFrameRendered = false))
        assertTrue(PlayerAuditPolicy.controlsAutoHideAllowed(
            true, true, false, true, false, firstFrameRendered = true))
    }

    @Test fun aspectChipAndSavedPreferenceGates() {
        assertFalse(PlayerAuditPolicy.aspectResetChipVisible(
            AspectMode.ZOOM, false, false, false, horizontal = true))
        assertFalse(PlayerAuditPolicy.aspectResetChipVisible(
            AspectMode.ZOOM, false, false, false, bottomChromeVisible = true))
        assertTrue(PlayerAuditPolicy.aspectResetChipVisible(
            AspectMode.ZOOM, false, false, false))
        assertTrue(PlayerAuditPolicy.shouldApplySavedAspect(hasBundle = true, alreadyApplied = false))
        assertFalse(PlayerAuditPolicy.shouldApplySavedAspect(hasBundle = true, alreadyApplied = true))
    }

    @Test fun trackIntentStoreRoundTrip() {
        val store = PlayerSessionStore()
        val intent = PlayerSessionStore.TrackIntent(
            audioTags = listOf("hi", "ur"), textTag = null, textDisabled = true,
            stereoOnly = true, audioOnly = false,
        )
        store.setTrackIntent(intent)
        assertEquals(intent, store.trackIntent.value)
    }

    @Test fun bottomExclusionIsActualBarHeight() {
        assertEquals(72, bottomChromeExclusionDp(horizontal = false))
        assertEquals(64, bottomChromeExclusionDp(horizontal = true))
    }

    @Test fun subtitlePositionClampUnified() {
        assertEquals(0.4f, SubtitleUiSettings(bottomFraction = 0.9f).clamped().bottomFraction)
        assertEquals(0f, SubtitleUiSettings(bottomFraction = -1f).clamped().bottomFraction)
    }

    @Test fun seekbarInterpolationSmoothAndClamped() {
        assertEquals(1_200L, interpolatedSeekbarMs(1_000L, 200L, 1f, 60_000L))
        assertEquals(1_400L, interpolatedSeekbarMs(1_000L, 200L, 2f, 60_000L))
        assertEquals(60_000L, interpolatedSeekbarMs(59_900L, 500L, 1f, 60_000L))
        assertEquals(1_000L, interpolatedSeekbarMs(1_000L, -50L, 1f, 60_000L))
        // Bounded: a static playing state (compose test) settles
        // after one ticker interval instead of animating forever.
        assertEquals(1_600L, interpolatedSeekbarMs(1_000L, 60_000L, 1f, 600_000L))
    }

    @Test fun checkedIsActualNotStaleCustomIntent() {
        val rows = listOf(
            AudioTrackRow("g0-t0", "eng", "English", selected = true),
            AudioTrackRow("g0-t1", "hin", "Hindi", selected = false),
        )
        // Stale custom flag + native intent id: actual wins.
        assertEquals(
            "g0-t0",
            reconcileSelectedTrackId("g0-t1", rows, customOverlayLoaded = true),
        )
        assertEquals(
            "g0-t0",
            reconcileSelectedTrackId(null, rows, customOverlayLoaded = true),
        )
        // A real overlay id keeps its check.
        assertEquals(
            "custom-external",
            reconcileSelectedTrackId("custom-external", rows, customOverlayLoaded = true),
        )
    }

    @Test fun wiringPins() {
        val base = "src/main/kotlin/com/raddstream/app/"
        val service = File(base + "player/PlaybackService.kt").readText()
        assertTrue(service.indexOf("applyTrackIntent(exo)") <
            service.indexOf("exo.setMediaItem(item"))
        assertTrue(service.contains("clearOverridesOfType(C.TRACK_TYPE_AUDIO)"))
        val vm = File(base + "viewmodel/PlayerViewModel.kt").readText()
        assertTrue(vm.contains("publishTrackIntent()"))
        assertFalse(vm.contains("Picture size:"))
        assertTrue(vm.contains("maxOf(s.speed, boostSpeed)"))
        assertTrue(vm.contains("cueBoundaries().isEmpty()"))
        val screen = File(base + "ui/screens/PlayerScreen.kt").readText()
        assertFalse(screen.contains("val centerFeedback"))
        assertFalse(screen.contains("hud = Hud.Boost"))
        val gestures = File(base + "ui/screens/PlayerGestures.kt").readText()
        // Threshold lives in player pinchCause; UI feeds cumulative.
        assertTrue(gestures.contains("pinchCause(cumulativeZoom, pinchEmitted)"))
        val pinch = File(base + "player/PlayerGestures.kt").readText()
        assertTrue(pinch.contains("cumulativeZoom >= 1.15f"))
        assertTrue(gestures.contains("latestOnScrubCancel()"))
        val sheets = File(base + "ui/screens/PlayerSheets.kt").readText()
        assertEquals(1, sheets.split("player_subtitles_title").size - 1)
        assertTrue(screen.contains("coerceIn(0.05f, 1f)"))
        val chrome = File(base + "ui/screens/PlayerChrome.kt").readText()
        assertTrue(chrome.contains("maxLines = 2"))
        assertTrue(chrome.contains("effectiveAspectMode("))
        // Bounded seekbar: no infinite frame loop (AppNotIdle).
        val controls = File(base + "ui/screens/PlayerControls.kt").readText()
        assertTrue(controls.contains("while (elapsedMs < SEEK_INTERPOLATION_MAX_MS)"))
        // Intent before cast load and before band re-prepare.
        val castSegment = service.substring(
            service.indexOf("store.castIsCasting.value"),
            service.indexOf("manager.transferToCast"),
        )
        assertTrue(castSegment.contains("applyTrackIntent(exo)"))
        // Subtitle leak / Off / custom-silences-native wiring.
        assertTrue(vm.contains("subtitleScopeChanged"))
        assertTrue(vm.contains("textDisabled = subtitleOff || state.customSubtitleLoaded != null"))
    }
}
