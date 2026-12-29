package com.raddstream.app.ui.screens

import com.raddstream.app.player.CcSheetPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane SHEETS/HOME: one Off, no dead rows, preferred audio first,
 *  quality Checking timeout, Home touch pause, shade recovery. */
class LaneSheetsHomeTest {
    private fun source(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val root = dir ?: error("brand.properties not found")
        return File(root, path).readText()
    }

    @Test
    fun `subtitle sheet paints one Off and no None or dead search`() {
        val plan = CcSheetPolicy.plan(tracksKnown = true, subtitleTrackCount = 0)
        val visible = visibleCcRows(plan.rows)
        assertEquals(1, visible.count { it == CcSheetPolicy.Row.OFF })
        assertFalse(CcSheetPolicy.Row.NO_SUBTITLES in visible)
        assertFalse(CcSheetPolicy.Row.SEARCH_ONLINE in visible)
        val sheets = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt",
        )
        assertFalse(sheets.contains("player_subtitle_none"))
        assertFalse(sheets.contains("player_subtitle_online"))
    }

    @Test
    fun `appearance only while subtitles are on`() {
        assertFalse(subtitleAppearanceVisible(null, null, false, 0))
        assertTrue(subtitleAppearanceVisible("t1", null, false, 0))
        assertTrue(subtitleAppearanceVisible(null, "b1", false, 0))
        assertTrue(subtitleAppearanceVisible(null, null, true, 0))
        assertTrue(subtitleAppearanceVisible(null, null, false, 1))
    }

    @Test
    fun `audio list puts preferred then fallback first, stable`() {
        val rows = listOf("eng" to "English", "hin" to "Hindi", "urd" to "Urdu", "eng" to "English 5.1")
        val ordered = orderAudioRowsPreferredFirst(
            rows, preferredLanguage = "Hindi", fallbackLanguage = "Urdu",
            languageOf = { it.first }, labelOf = { it.second },
        )
        assertEquals(listOf("Hindi", "Urdu", "English", "English 5.1"), ordered.map { it.second })
        // No preference: muxer order untouched.
        assertEquals(
            rows,
            orderAudioRowsPreferredFirst(rows, null, null, { it.first }, { it.second }),
        )
        // Null-language rows never rank as preferred.
        val withNull = listOf(null to "Sound 1", "hin" to "Hindi")
        assertEquals(
            listOf("Hindi", "Sound 1"),
            orderAudioRowsPreferredFirst(withNull, null, "Hindi", { it.first }, { it.second })
                .map { it.second },
        )
    }

    @Test
    fun `quality size checking expires`() {
        assertFalse(qualitySizeCheckingExpired(0L, 0L, terminal = false))
        assertTrue(qualitySizeCheckingExpired(QUALITY_SIZE_CHECKING_TIMEOUT_MS, 0L, false))
        assertTrue(qualitySizeCheckingExpired(0L, 30_000L, false))
        assertTrue(qualitySizeCheckingExpired(0L, 0L, terminal = true))
    }

    @Test
    fun `eq and sound timing live in audio sheet not More`() {
        val sheets = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt",
        )
        val audio = sheets.substringAfter("internal fun TracksSheet")
            .substringBefore("internal fun canOpenExternalPlayer")
        assertTrue(audio.contains("vm.showEqSheet()"))
        assertTrue(audio.contains("R.string.player_sound_timing"))
        val more = sheets.substringAfter("internal fun MoreSheet")
            .substringBefore("internal fun PrintLogSheet")
        assertFalse(more.contains("vm.showEqSheet()"))
        // Lock/Quality restored as More secondary rows (always
        // reachable); EQ stays in Sound only.
        assertTrue(more.contains("R.string.player_lock"))
        assertTrue(more.contains("vm.setLocked(true)"))
        assertTrue(more.contains("vm.showQualitySheet()"))
        val print = sheets.substringAfter("internal fun PrintLogSheet")
            .substringBefore("private fun SheetTitle")
        assertFalse(print.contains("vm.showQualitySheet()"))
        assertFalse(print.contains("vm.openWithExternalPlayer()"))
    }

    @Test
    fun `home touch pauses hero and shade recovery is gated`() {
        val home = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt",
        )
        assertTrue(home.contains("autoplayPaused = homeTouched || listState.isScrollInProgress"))
        assertTrue(home.contains("nearbyKeys"))
        assertTrue(immersiveShadeRecoveryNeeded(fullscreen = true, blockingCardVisible = false))
        assertFalse(immersiveShadeRecoveryNeeded(fullscreen = true, blockingCardVisible = true))
        assertFalse(immersiveShadeRecoveryNeeded(fullscreen = false, blockingCardVisible = false))
    }
}
