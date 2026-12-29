package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHorizontalEndedTest {
    @Test
    fun `ended overlay landscape only`() {
        assertFalse(endedOverlayVisible(true, true, false, false))
        assertTrue(endedOverlayVisible(false, true, false, false))
        assertFalse(endedOverlayVisible(false, false, false, false))
        assertFalse(endedOverlayVisible(false, true, true, false))
        assertFalse(endedOverlayVisible(false, true, false, true))
    }

    @Test
    fun `horizontal time seat is exact so buffering never shifts scrubber`() {
        val src = listOf(
            File("app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt"),
            File("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt"),
            File("../app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt"),
        ).first { it.isFile }.readText()
        val horizontal = src.substringAfter("horizontal-player-bottom-row")
        assertTrue(horizontal.contains("Modifier.width(128.dp)"))
        assertFalse(horizontal.contains("widthIn(min = 96.dp)"))
    }
}
