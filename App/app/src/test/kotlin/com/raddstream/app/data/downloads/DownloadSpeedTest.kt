package com.raddstream.app.data.downloads
import org.junit.Assert.assertEquals
import org.junit.Test
class DownloadSpeedTest {
 @Test fun negativeSpeedClampsToZero() { assertEquals("0 B/s", DownloadSpeed.formatSpeed(-5L)) }
 @Test fun zeroSpeed() { assertEquals("0 B/s", DownloadSpeed.formatSpeed(0L)) }
}
