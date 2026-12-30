package com.raddstream.app.ui.screens

import com.raddstream.app.player.AspectMode
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.voiceWithoutVideoFreeze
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
            listOf("Hindi", "English"),
            chips.map { it.label },
        )
    }

    @Test
    fun savedStretchNeverRestoresAndFreezeDetected() {
        assertEquals(AspectMode.FIT, PlayerAuditPolicy.restoredAspect(AspectMode.FILL))
        assertEquals(AspectMode.FIT, PlayerAuditPolicy.restoredAspect(AspectMode.ZOOM))
        assertEquals(AspectMode.FIXED_WIDTH, PlayerAuditPolicy.restoredAspect(AspectMode.FIXED_WIDTH))
        assertTrue(voiceWithoutVideoFreeze(true, true, 1_000L, 5_500L))
        assertTrue(!voiceWithoutVideoFreeze(true, false, 1_000L, 9_000L))
    }

    @Test
    fun portraitSeatForcedDimensionNeverOverflows() {
        val seat = PlayerAuditPolicy::portraitSurfaceAspectMode
        // Fill width: widescreen honoured, narrow/portrait/unknown fit.
        assertEquals(AspectMode.FIXED_WIDTH, seat(AspectMode.FIXED_WIDTH, 16f / 9f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIXED_WIDTH, 9f / 16f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIXED_WIDTH, 4f / 3f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIXED_WIDTH, null))
        // Fill height: no wider than the seat honoured, widescreen fits.
        assertEquals(AspectMode.FIXED_HEIGHT, seat(AspectMode.FIXED_HEIGHT, 4f / 3f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIXED_HEIGHT, 16f / 9f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIXED_HEIGHT, 2.39f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIXED_HEIGHT, null))
        // Crop/Stretch carried back from landscape never tile the seat.
        assertEquals(AspectMode.FIT, seat(AspectMode.ZOOM, 16f / 9f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FILL, 16f / 9f))
        assertEquals(AspectMode.FIT, seat(AspectMode.FIT, 16f / 9f))
    }

    @Test
    fun oneTimeSeatEveryBottomRow() {
        val root = listOf(
            File("src/main/kotlin/com/raddstream/app/ui/screens"),
            File("App/app/src/main/kotlin/com/raddstream/app/ui/screens"),
        ).first { it.exists() }
        val detail = File(root, "DetailScreen.kt").readText()
        val chrome = File(root, "PlayerChrome.kt").readText()
        assertTrue(chrome.contains("PLAYER_TIME_SEAT_WIDTH = 108.dp"))
        assertEquals(2, detail.split("width(playerTimeSeatWidth(").size - 1)
        assertTrue(chrome.contains("width(playerTimeSeatWidth("))
        // Owner decision 31 Dec 2026: always-wide seat, seekbar
        // never shrinks at 1h.
        assertEquals(108f, playerTimeSeatWidth(23 * 60_000L).value, 0.01f)
        assertEquals(108f, playerTimeSeatWidth(3_600_000L).value, 0.01f)
        assertEquals(108f, playerTimeSeatWidth(0L).value, 0.01f)
    }
}
