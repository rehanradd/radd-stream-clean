package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane9: player centre clear, no host card/text on viewer surfaces.
 * Buffering is the top-bar dot + word beside the title; fallback is
 * silent; the error card shows only after every copy fails
 * (PlayerScreen gating, pinned in PlayerLaunchFixesTest).
 */
class Lane9CentreClearTest {

    private fun rendition() = PlaybackRendition(
        print = PrintInfo(resolution = "1080p"),
        playback = PlaybackInfo(label = "Fast direct", host = "FileMoon"),
    )

    @Test
    fun `viewer label names quality never host`() {
        val label = rendition().viewerLabel()
        assertFalse(label.contains("FileMoon"))
        assertTrue(label.contains("1080p"))
    }

    @Test
    fun `internal label keeps host for debug verdict only`() {
        assertTrue(rendition().displayLabel().contains("FileMoon"))
    }

    @Test
    fun `host-only copy viewer label is standard quality`() {
        val r = PlaybackRendition(playback = PlaybackInfo(host = "vidrift"))
        assertEquals("Standard quality", r.viewerLabel())
        assertEquals("vidrift", r.displayLabel())
    }

    @Test
    fun `viewer surfaces never call displayLabel`() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val root = dir ?: error("brand.properties not found above ${File("").absolutePath}")
        listOf(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt",
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        ).forEach { rel ->
            val f = File(root, rel)
            assertTrue("missing $rel", f.isFile)
            assertFalse(rel, f.readText().contains(".displayLabel()"))
        }
        // Centre clear: no centre spinner/card composed on the screen.
        val screen = File(root, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt").readText()
        assertFalse(screen.contains("CenterSpinner(state)"))
        assertFalse(screen.contains("StartNoticeCard("))
        assertFalse(screen.contains("StuckBufferCard("))
    }
}
