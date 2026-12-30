package com.raddstream.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P1-15 (audit B-17/B-18, player fixes) — the bottom row is fixed now:
 * Play/Pause, Back 10, Forward 10, Volume, Captions/Audio, Fullscreen,
 * More, always in that order, in every context. The flexible slots and
 * their priority resolver are gone; Speed, Quality and Next Episode live
 * in More, their single owners. The chapter numbering and the gesture
 * button-equivalents below are unchanged.
 */
class PlayerFlexibleControlsTest {

    private val screensDir: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                return@lazy File(
                    dir,
                    "App/app/src/main/kotlin/com/raddstream/app/ui/screens",
                )
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun read(name: String): String = File(screensDir, name).readText()

    /** The bottom row, from its signature to the next top-level function. */
    private fun bottomRow(): String {
        val source = read("PlayerChrome.kt")
        val start = source.indexOf("internal fun BottomControls(")
        assertTrue("BottomControls is gone", start >= 0)
        val end = source.indexOf("\nprivate fun subtitleActive(", start)
        assertTrue("cannot find the end of BottomControls", end >= 0)
        return source.substring(start, end)
    }

    // ── P1-15: the fixed row ─────────────────────────────────────────────

    @Test
    fun `the bottom is one clean seek row, no duplicate transport`() {
        // Decided layout (26 Dec 2026): time, jade seek, -remaining,
        // fullscreen, one line. Play/pause and -10/+10 centre-only;
        // CC + gear top; audio/PiP/quality inside gear.
        val row = bottomRow()
        assertTrue("seek bar missing", row.contains("Scrubber("))
        // No fullscreen-exit seat in the landscape row (locked
        // seats, duplicate arrow hidden in landscape): exit is
        // top-left arrow / system Back / More > Exit fullscreen.
        // The old assertion only matched a never-invoked callback
        // param name, so a dead exit passed as wired (30 Dec 2026).
        assertFalse("dead fullscreen callback is back", row.contains("onToggleFullscreen"))
        assertTrue("aspect seat missing", row.contains("AspectButton("))
        listOf(
            "showVolumeSlider",
            "onShowSubtitleSheet", "onShowMoreSheet",
            "PlayerControlButton",
        ).forEach { gone ->
            assertFalse("duplicate bottom control is back: $gone", row.contains(gone))
        }
        assertFalse("the bottom row must not scroll", row.contains("horizontalScroll"))
    }

    @Test
    fun `the row never resolves by priority anymore`() {
        val row = bottomRow()
        listOf(
            "resolveFlexiblePlayerControls",
            "FlexiblePlayerControl",
            "SpeedPill(",
            "QualityPill(",
            "onShowSpeedSheet",
            "onShowQualitySheet",
            "onShowAudioSheet",
            "onRequestNextEpisode",
        ).forEach { gone ->
            assertFalse("the bottom row still carries $gone", row.contains(gone))
        }
    }

    @Test
    fun `speed, quality and next episode live in More, not the row`() {
        val more = read("PlayerSheets.kt")
        assertTrue("More lost Speed", more.contains("vm.showSpeedSheet()"))
        assertTrue("More lost Quality", more.contains("vm.showQualitySheet()"))
        assertTrue("More lost Next Episode", more.contains("vm.requestNextEpisode()"))
    }

    // ── P8: every gesture keeps a visible button equivalent ─────────────

    @Test
    fun `the plus-minus-10s skips are buttons not just gestures`() {
        // Centre buttons in both states (P2-3, audit B-20: the centre
        // transport shows whenever the chrome is visible, playing as well
        // as paused)…
        // …and More-sheet rows (the sheet's ±10s rows are the
        // thumb-reachable equivalent when the chrome is hidden).
        val more = read("PlayerSheets.kt")
        assertTrue(more.contains("vm.seekBy(-state.seekStepMs)"))
        assertTrue(more.contains("vm.seekBy(state.seekStepMs)"))
        // B3634: no centre transport, bottom carries one play/pause only.
        assertFalse(read("PlayerChrome.kt").contains("CenterPlayPause"))
        assertTrue(bottomRow().contains("onTogglePlayPause"))
    }
}
