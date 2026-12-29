package com.raddstream.app.ui.screens

import com.raddstream.app.player.PastedText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 27 Dec 2026: Downloads paste-a-link entry. Owned fixture only —
 * the same classification Search uses, so Play/Download doors open
 * only for a direct video file, never a page or a title.
 */
class DownloadsPasteLink20261227Test {

    @Test
    fun ownedHlsFixtureOpensPlayAndDownloadDoor() {
        val pasted = downloadsPasteDoor(
            "https://code-radd.ccwu.cc/download/timing-fixture/index.m3u8",
        )
        assertTrue(pasted is PastedText.DirectVideo)
        pasted as PastedText.DirectVideo
        assertEquals("index.m3u8", pasted.title)
        assertTrue(pasted.isHls)
    }

    @Test
    fun ownedMp4OpensDoorAndPageOrTitleDoesNot() {
        assertTrue(
            downloadsPasteDoor("https://example.invalid/owned/clip.mp4")
                is PastedText.DirectVideo,
        )
        assertTrue(
            downloadsPasteDoor("https://example.invalid/watch")
                is PastedText.PageLink,
        )
        assertEquals(PastedText.NotAUrl, downloadsPasteDoor("Dune"))
        assertEquals(PastedText.NotAUrl, downloadsPasteDoor("  "))
    }

    @Test
    fun pasteFieldClearsWhenADoorIsTapped() {
        // The field holds the address only until Play/Download is
        // tapped: both doors clear it first, so no stale link is
        // re-offered on return and no second tap duplicates.
        val src = listOf(
            File("app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt"),
            File("App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt"),
            File("../app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt"),
        ).first { it.isFile }.readText()
        assertTrue(src.contains("onClick = { text = \"\"; onDownload(pasted.url, pasted.title) }"))
        assertTrue(src.contains("onClick = { text = \"\"; onPlay(pasted.url, pasted.title) }"))
    }
}
