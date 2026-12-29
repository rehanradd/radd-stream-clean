package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One button, one seat: no duplicate back, no mixed track sheets. */
class PlayerDuplicateButtonsTest {
    private fun screen(name: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val root = dir ?: error("brand.properties not found")
        return File(root, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/$name").readText()
    }

    @Test
    fun `embedded horizontal keeps only the Detail back seat`() {
        val chrome = screen("PlayerChrome.kt")
        val player = screen("PlayerScreen.kt")
        assertTrue(chrome.contains("showBack: Boolean = true"))
        assertTrue(chrome.contains("if (showBack) IconButton(onClick = onBack"))
        assertTrue(player.contains("showBack = !embeddedHorizontal"))
    }

    @Test
    fun `subtitle sheet is subtitles only and audio sheet is audio only`() {
        val sheets = screen("PlayerSheets.kt")
        val subtitle = sheets.substringAfter("internal fun SubtitleSettingsSheet")
            .substringBefore("internal fun TracksSheet")
        assertFalse(subtitle.contains("state.audioTracks"))
        assertFalse(subtitle.contains("selectAudioTrack"))
        assertTrue(subtitle.contains("R.string.player_subtitles_title"))
        val audio = sheets.substringAfter("internal fun TracksSheet")
            .substringBefore("internal fun canOpenExternalPlayer")
        assertFalse(audio.contains("state.subtitleTracks"))
        assertFalse(audio.contains("selectSubtitleTrack"))
        assertTrue(audio.contains("R.string.player_audio_title"))
    }

    @Test
    fun `more sheet does not duplicate primary buttons`() {
        val sheets = screen("PlayerSheets.kt")
        val more = sheets.substringAfter("internal fun MoreSheet")
            .substringBefore("internal fun PrintLogSheet")
        listOf(
            "vm.showQueueSheet()", "onEnterPip()",
            "vm.cycleAspect()", "vm.showSubtitleSheet()", "vm.showTracksSheet()",
            "vm.cycleAudioTrack()", "vm.toggleAudioOnly()", "vm.toggleStereoOnly()",
            "vm.showSubtitleOffsetSheet()",
        ).forEach { duplicate ->
            assertFalse("More duplicates $duplicate", more.contains(duplicate))
        }
        // Unique More tools stay. EQ moved to the Sound sheet
        // (lane SHEETS/HOME) — More must not duplicate it.
        assertFalse(more.contains("vm.showEqSheet()"))
        assertTrue(more.contains("vm.showSpeedSheet()"))
        // Lock/Quality are More secondary rows by design: top/edge
        // seats hide, overflow must always reach them.
        assertTrue(more.contains("vm.showQualitySheet()"))
        assertTrue(more.contains("vm.setLocked(true)"))
    }
}
