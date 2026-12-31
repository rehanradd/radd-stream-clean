package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** App-design audit (2026-11-12, issue #12): % + MB + speed + ETA. */
class DownloadSpeedTest {

    @Test
    fun rollingAverageOverSamples() {
        // 1 MB in 10 s, then another 1 MB in 10 s: 100 KB/s.
        val samples = listOf(0L to 0L, 1_000_000L to 10_000L, 2_000_000L to 20_000L)
        assertEquals(100_000L, DownloadSpeed.estimateBytesPerSec(samples))
    }

    @Test
    fun burstTickDoesNotSwingEstimate3849() {
        val samples = listOf(
            0L to 0L, 100_000L to 1_000L, 200_000L to 2_000L,
            300_000L to 3_000L, 5_300_000L to 4_000L,
        )
        assertEquals(100_000L, DownloadSpeed.estimateBytesPerSec(samples))
    }

    @Test
    fun tooFewSamplesMeansCalculating() {
        assertEquals(0L, DownloadSpeed.estimateBytesPerSec(emptyList()))
        assertEquals(0L, DownloadSpeed.estimateBytesPerSec(listOf(100L to 0L)))
        assertNull(DownloadSpeed.etaSeconds(1_000L, 0L))
    }

    @Test
    fun etaDividesRemainingBySpeed() {
        assertEquals(40L, DownloadSpeed.etaSeconds(4_000_000L, 100_000L))
        assertEquals(0L, DownloadSpeed.etaSeconds(0L, 100_000L))
    }

    @Test
    fun speedAndEtaFormatInViewerWords() {
        assertEquals("1.2 MB/s", DownloadSpeed.formatSpeed(1_200_000L))
        assertEquals("850 KB/s", DownloadSpeed.formatSpeed(850_000L))
        assertEquals("about 4 min left", DownloadSpeed.formatEta(240L))
        assertEquals("about 30 sec left", DownloadSpeed.formatEta(30L))
        // Hours keep their minutes: 2 hr 17 min never reads 3 hr.
        assertEquals("about 1 hr left", DownloadSpeed.formatEta(3600L))
        assertEquals("about 2 hr 17 min left", DownloadSpeed.formatEta(8220L))
        assertEquals("about 2 hr left", DownloadSpeed.formatEta(7200L))
        assertNull(DownloadSpeed.formatEta(null))
    }

    /** 19 Dec 2026: 06054a3's clamp — a stall/restart rate never renders as a negative speed. */
    @Test
    fun negativeSpeedClampsToZero() {
        assertEquals("0 B/s", DownloadSpeed.formatSpeed(-5L))
        assertEquals("0 B/s", DownloadSpeed.formatSpeed(Long.MIN_VALUE))
    }

    @Test
    fun zeroSpeedReadsZero() {
        assertEquals("0 B/s", DownloadSpeed.formatSpeed(0L))
        assertEquals("999 B/s", DownloadSpeed.formatSpeed(999L))
    }

    @Test
    fun etaFromTotalIsHiddenWhenTheTotalCannotBeATitle() {
        // 3 Dec 2026 (inventory 1-21): the Doraemon 720p card read
        // "almost done" from its very first reading (755 KB) because the
        // playlist-sized total (1,157 B) made the remaining bytes zero.
        // A total that cannot be a title hides the ETA instead of lying.
        assertNull(DownloadSpeed.etaSeconds(1_157L, 755_000L, 500_000L))
        assertNull(DownloadSpeed.etaSeconds(null, 755_000L, 500_000L))
        assertNull(DownloadSpeed.etaSeconds(0L, 0L, 500_000L))
        // A real total still divides the remaining bytes by the speed.
        assertEquals(40L, DownloadSpeed.etaSeconds(4_000_000L, 0L, 100_000L))
        assertEquals(20L, DownloadSpeed.etaSeconds(4_000_000L, 2_000_000L, 100_000L))
        // Estimate == downloaded pre-completion hides ETA (3843).
        assertNull(DownloadSpeed.etaSeconds(4_000_000L, 4_000_000L, 100_000L))
    }
}
