package com.raddstream.app.ui.screens

import com.raddstream.app.player.QualityOption
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Detail player core (30 Dec 2026): one time seat, audio union. */
class DetailPlayerCore20261230Test {
    @Test
    fun audioDropdownUnionsProvenFallbackOriginal() {
        val chips = detailLanguageChips(
            listOf(QualityOption(band="720p",title="720p",streamId="h",playUrl=null,sizeBytes=null,backupHandles=emptyList(),playsHere=true,resumable=true,copies=1,audioLanguages=listOf("hindi"),isProviderPage=false)),
            "english",
            fallbackAudioLanguages = listOf("tamil", "telugu"),
        )
        assertEquals(
            listOf("Hindi", "English", "Tamil", "Telugu"),
            chips.map { it.label },
        )
    }

    @Test
    fun oneTimeSeatEveryBottomRow() {
        val root = listOf(
            File("src/main/kotlin/com/raddstream/app/ui/screens"),
            File("App/app/src/main/kotlin/com/raddstream/app/ui/screens"),
        ).first { it.exists() }
        val detail = File(root, "DetailScreen.kt").readText()
        val chrome = File(root, "PlayerChrome.kt").readText()
        assertTrue(chrome.contains("PLAYER_TIME_SEAT_WIDTH = 128.dp"))
        assertEquals(2, detail.split("width(PLAYER_TIME_SEAT_WIDTH)").size - 1)
        assertTrue(chrome.contains("width(PLAYER_TIME_SEAT_WIDTH)"))
    }
}
