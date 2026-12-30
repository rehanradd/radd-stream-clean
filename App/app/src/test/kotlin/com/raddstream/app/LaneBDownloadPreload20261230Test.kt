package com.raddstream.app

import com.raddstream.app.player.nextEpisodeSeedBytesCap
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B (30 Dec 2026 loop): rolling download journal/checkpoint
 * saves must not commit() the whole prefs file per tick/segment,
 * and the next-episode preload seed cap must apply on metered /
 * Data Saver in BOTH preload lanes. Pure verdict + wiring pins —
 * the durability of pause/complete/fail is pinned by the
 * durable=true call sites and the drive-end flush below.
 */
class LaneBDownloadPreload20261230Test {

    private fun source(path: String): String =
        listOf(File(path), File("app/$path"), File("../$path"))
            .firstOrNull { it.exists() }?.readText()
            ?: error("missing source $path")

    @Test
    fun nextEpisodeSeedCapMeteredAndDataSaverOnly() {
        assertEquals(256L * 1024, nextEpisodeSeedBytesCap(metered = true, dataSaver = false))
        assertEquals(256L * 1024, nextEpisodeSeedBytesCap(metered = false, dataSaver = true))
        assertEquals(256L * 1024, nextEpisodeSeedBytesCap(metered = true, dataSaver = true))
        // Unmetered Wi-Fi, Data Saver off: full intro window.
        assertNull(nextEpisodeSeedBytesCap(metered = false, dataSaver = false))
    }

    @Test
    fun viewModelPreloadLanePassesSeedCap() {
        val vm = source(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        )
        assertTrue(
            "VM next-episode seed must pass the metered/DataSaver cap",
            vm.contains("nextEpisodeSeedBytesCap(") &&
                vm.contains("seedBytesCap ="),
        )
    }

    @Test
    fun rollingJournalAndCheckpointSavesAreAsyncTerminalStaysDurable() {
        val repo = source(
            "src/main/kotlin/com/raddstream/app/data/downloads/" +
                "DeviceDownloadsRepository.kt",
        )
        // Rolling saves honour the durable flag instead of an
        // unconditional commit() of the whole prefs file.
        assertTrue(repo.contains("if (durable) edit.commit() else edit.apply()"))
        // Drive-end flush exists and re-commits the stored value.
        assertTrue(repo.contains("fun flushHlsFileCheckpoint"))
        val service = source(
            "src/main/kotlin/com/raddstream/app/data/downloads/DownloadService.kt",
        )
        // Pause/complete/fail all pass through the drive finally.
        assertTrue(service.contains("repo.flushHlsFileCheckpoint(id)"))
        // Segmented terminal saves still commit immediately:
        // pause (cancel), complete, partial and fail paths pass
        // durable = true; only the 250 ms rolling tick omits it.
        assertTrue(
            service.split("durable = true").size - 1 >= 6,
        )
    }
}
