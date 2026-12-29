package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** MovieBox subtitle sheet: pill language rows, English-first order kept. */
class SubtitlePillSheetTest {
    @Test
    fun `subtitle sheet uses jade pill rows for every language pick`() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val root = dir ?: error("brand.properties not found")
        val src = File(root, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt").readText()
        val sheet = src.substringAfter("internal fun SubtitleSettingsSheet")
            .substringBefore("player_sheet_section_appearance")
        // Off, native, bundle, custom, native-external = 5 pill picks.
        assertEquals(5, sheet.split("SubtitlePillRow(").size - 1)
        assertTrue(src.contains("RoundedCornerShape(50)"))
        assertTrue(sheet.contains("orderSubtitleRows"))
    }
}
