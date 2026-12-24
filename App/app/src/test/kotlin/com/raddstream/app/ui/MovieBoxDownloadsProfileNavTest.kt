package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** MovieBox clips 24 Dec: Play pill, Downloaded/Local tabs, Profile tiles. */
class MovieBoxDownloadsProfileNavTest {
    @Test fun chineseAudioEnglishSubtitlesNotSubtitlesOnly() {
        assertEquals(
            "Chinese Eng Sub",
            com.raddstream.app.network.models.WireText.cardBadgeLabel(listOf("zh"), true),
        )
        assertNull(
            com.raddstream.app.network.models.WireText.detailDubSubLabel(listOf("chinese"), true),
        )
        assertEquals(
            "Hindi dubbed",
            com.raddstream.app.network.models.WireText.detailDubSubLabel(
                listOf("hindi"), false, listOf("chinese"),
            ),
        )
    }

    private fun src(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
        return candidates.first { it.isFile }.readText()
    }

    @Test fun downloadsPlayPillAndTabs() {
        val s = src("app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt")
        assertTrue(s.contains("fun DownloadPlayPill"))
        // Lane B: header counts downloaded rows only, never failed rows.
        assertTrue(s.contains("Downloaded " + '$' + "{downloadedRowCount(state.allDownloads)}"))
        assertTrue(s.contains("Text(\"Local files\")"))
        // Progress truth stays: percent speed eta one line.
        assertTrue(s.contains("simplePercentText"))
        assertTrue(s.contains("simpleEtaText"))
        assertTrue(s.contains("available"))
        assertTrue(s.contains("Needs Premium"))
        // Content first: Smart Downloads card sits below rows.
        assertTrue(s.indexOf("SmartDownloadsCard(") > s.indexOf("sectionedDownloadRows"))
    }

    @Test fun profileQuickTilesNoDuplicateRows() {
        val s = src("app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt")
        assertTrue(s.contains("ProfileQuickTile(\"Downloads\""))
        assertTrue(s.contains("ProfileQuickTile(\"History\""))
        assertFalse(s.contains("label = \"Watch history\""))
    }

    @Test fun bottomNavTabsStay() {
        val s = src("app/src/main/kotlin/com/raddstream/app/ui/navigation/NavGraph.kt")
        listOf("Home", "Search", "Live TV", "Downloads", "Profile").forEach {
            assertTrue(it, s.contains(it))
        }
    }
}
