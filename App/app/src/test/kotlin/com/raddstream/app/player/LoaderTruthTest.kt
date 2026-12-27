package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owned fixtures only: invented byte counts, no catalog/host data. */
class LoaderTruthTest {
    @Test fun `minting named plainly, no fake numbers`() {
        assertEquals(
            "Getting link… 4s",
            loaderLabel("Buffering…", LoaderMintState.MINTING, 4_000, 0, null, 0, 0),
        )
        assertEquals(
            LoaderMintState.MINTING,
            loaderMintState(StartPhase.STARTING, autoWavePending = true, isBuffering = false, isPlaying = false),
        )
    }

    @Test fun `measured bytes speed buffered shown`() {
        val bytes = (3.2 * 1024 * 1024).toLong()
        assertEquals(
            "Buffering… 12s · 3.2 MB · 850 KB/s · +18s",
            loaderLabel("Buffering…", LoaderMintState.BUFFERING, 12_000, bytes, 850L * 1024, 30_000, 12_000),
        )
    }

    @Test fun `unknown omitted never zero`() {
        assertNull(formatLoaderBytes(0))
        assertNull(formatLoaderSpeed(null))
        assertNull(formatLoaderSpeed(0))
        assertEquals("Buffering…", loaderLabel("Buffering…", LoaderMintState.BUFFERING, 1_000, 0, null, 0, 0))
    }

    @Test fun `speed only from real delta`() {
        assertEquals(500_000L, loaderSpeedBps(0, 0, 500_000, 1_000))
        assertNull(loaderSpeedBps(500_000, 1_000, 500_000, 2_000))
        assertNull(loaderSpeedBps(500_000, 1_000, 0, 2_000))
        assertNull(loaderSpeedBps(0, 0, 500_000, 100))
    }

    @Test fun `playing hides loader state`() {
        assertEquals(
            LoaderMintState.NONE,
            loaderMintState(StartPhase.NONE, autoWavePending = true, isBuffering = true, isPlaying = true),
        )
    }
}
