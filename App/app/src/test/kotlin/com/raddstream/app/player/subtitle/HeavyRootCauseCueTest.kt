package com.raddstream.app.player.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 29 Dec 2026 heavy-play fix: activeCues binary search must match old full-scan truth. */
class HeavyRootCauseCueTest {

    @Test
    fun binarySearchMatchesFullScan() {
        val cues = (0 until 2_000).map { i ->
            SubtitleCue(i * 3_000L, i * 3_000L + 2_500L, "cue $i")
        } + SubtitleCue(10_000L, 70_000L, "long overlap")
        val file = SubtitleFile(cues.sortedBy { it.startMs })
        for (pos in listOf(0L, 1_000L, 2_999L, 30_000L, 65_000L, 69_999L, 70_000L, 5_000_000L)) {
            val expected = cues.filter { it.startMs <= pos && pos < it.endMs }
                .sortedBy { it.startMs }
            assertEquals("pos=$pos", expected, file.activeCues(pos))
        }
        assertTrue(file.activeCues(65_000L).any { it.text == "long overlap" })
    }
}
