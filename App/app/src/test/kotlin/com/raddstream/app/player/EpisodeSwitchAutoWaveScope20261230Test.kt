package com.raddstream.app.player

import com.raddstream.app.viewmodel.autoWavePostId
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Episode-switch load failure (30 Dec 2026 device: E2 after
// in-player Next failed ~50 s, Retry/Next/Change row): the
// silent give-up wave gate read only the ACTIVE handle's
// staged scope, while Retry itself resolves the post from
// carry scope / bundle target. A failover hop onto a
// scope-less handle therefore disarmed the wave and the
// first exhausted batch went terminal while more copies
// existed server-side. The successor scope staging in
// openPrepared had the same active-only narrowness.
class EpisodeSwitchAutoWaveScope20261230Test {

    @Test
    fun `carry scope post wins`() {
        assertEquals(42, autoWavePostId(42, 7))
    }

    @Test
    fun `bundle target rescues scope-less active handle`() {
        assertEquals(7, autoWavePostId(null, 7))
        assertEquals(7, autoWavePostId(0, 7))
    }

    @Test
    fun `no post anywhere never waves`() {
        assertNull(autoWavePostId(null, null))
        assertNull(autoWavePostId(0, 0))
        assertNull(autoWavePostId(-1, -2))
    }

    private fun playerSource(): String = File(
        "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
    ).readText()

    private fun slice(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing marker: $start", from >= 0)
        val to = source.indexOf(end, from + start.length)
        assertTrue("missing end marker: $end", to > from)
        return source.substring(from, to)
    }

    @Test
    fun `give-up wave gate uses carry and bundle truth`() {
        val source = playerSource()
        val gate = slice(source, "val willAutoWave", "autoWavePending = willAutoWave")
        assertTrue(gate.contains("autoWavePostId("))
        assertTrue(gate.contains("currentScopeForCarry()?.postId"))
        assertFalse(
            gate.contains("store.currentSyncScope()?.postId?.let { it > 0 } == true"),
        )
    }

    @Test
    fun `successor scope staging uses carry truth`() {
        val source = playerSource()
        val open = slice(
            source,
            "private suspend fun openPrepared",
            "store.stageFailover(",
        )
        assertTrue(open.contains("currentScopeForCarry()?.let { current ->"))
        assertFalse(open.contains("store.currentSyncScope()?.let { current ->"))
    }
}
