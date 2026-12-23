package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** APK4411 Limrun regression: Auto 1080P black 0:00; Cast tap exited app. */
class AutoCeilingCast4411Test {
    private fun opt(band: String, plays: Boolean = true) = QualityOption(
        band = band, title = band, streamId = "h-$band", playUrl = null,
        sizeBytes = null, backupHandles = emptyList(), playsHere = plays,
        resumable = false, copies = 1, audioLanguages = emptyList(),
        isProviderPage = false,
    )
    private fun scope(auto: String?, vararg bands: String) = LadderForScope(
        options = bands.map { opt(it) }, autoBand = auto, downloadOnlyBands = emptyList(),
    )

    @Test fun `auto caps at 720 when server points 1080 and 720 plays`() {
        val s = scope("1080p", "1080p", "720p", "480p")
        assertEquals("720p", s.autoOption?.band)
        assertEquals("720p", s.effectiveAutoBand)
        // Manual 1080 still honoured.
        assertEquals("1080p", s.resolvedFor("1080p")?.band)
    }
    @Test fun `auto keeps 1080 only when nothing at or below 720 plays`() {
        assertEquals("1080p", scope("1080p", "1080p").autoOption?.band)
        val s = LadderForScope(listOf(opt("1080p"), opt("720p", plays = false)), "1080p", emptyList())
        assertEquals("1080p", s.autoOption?.band)
    }
    @Test fun `staged auto start retargets 1080 to 720, explicit manual does not`() {
        val rungs = listOf(LadderRung("1080p", "a"), LadderRung("720p", "b"), LadderRung("480p", "c"))
        PlayerSessionStore.Instance.stageAutoLadder("a", rungs, "1080p", auto = true)
        assertEquals("720p", PlayerSessionStore.Instance.peekAutoLadder("a")?.startBand)
        PlayerSessionStore.Instance.stageAutoLadder("a", rungs, "1080p", auto = false, explicitStart = true)
        assertEquals("1080p", PlayerSessionStore.Instance.peekAutoLadder("a")?.startBand)
    }
    @Test fun `cast button owns click with themed picker and toast fallback`() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val src = File(dir, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt").readText()
        assertTrue(!src.contains("MediaRouteButton(context)"))
        assertTrue(src.contains("ic_player_cast"))
        assertTrue(src.contains("setOnLongClickListener { showPicker(); true }"))
        assertTrue(src.contains("player_cast_no_tv"))
    }
}
