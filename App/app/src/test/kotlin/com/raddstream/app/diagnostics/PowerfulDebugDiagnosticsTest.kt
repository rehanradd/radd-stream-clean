package com.raddstream.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerfulDebugDiagnosticsTest {
    private fun event(id: Long, type: DiagnosticsType, sev: DiagnosticsSeverity, summary: String) =
        DiagnosticsEvent(id, id * 1000, type, sev, summary, null, null, "Owned Fixture", null, "cineverse", null, 100)

    @Test
    fun sameLinkDownloadPassPlayerHeaderFailIsExactFault() {
        val hash = PowerfulDebugDiagnostics.linkHash("https://example.invalid/owned.m3u8")
        val events = listOf(
            event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                "door=mint method=GET urlType=manifest referer=yes ua=yes token=yes expiry=120s status=200 linkHash=$hash"),
            event(2, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
                "door=player method=GET urlType=segment referer=no ua=yes token=yes status=403 redirects=2 range=yes contentType=video/mp2t codec=h264 container=ts tracks=2 seekbar=0:00/54:00 icon=loading fullscreen=yes linkHash=$hash"),
            event(3, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.INFO,
                "door=download method=GET urlType=segment referer=yes ua=yes token=yes status=206 range=yes bytes=590000000 codec=h264 container=ts linkHash=$hash"),
        )
        val c = PowerfulDebugDiagnostics.compare(events, "cineverse")
        assertEquals("yes", c.sameLink)
        assertEquals("403", c.player.status)
        assertEquals("206", c.download.status)
        assertTrue(c.fault.contains("header fault"))
        val report = PowerfulDebugDiagnostics.report(c)
        assertTrue(report.contains("fault=app player header fault"))
        assertFalse(report.contains("example.invalid"))
    }

    @Test
    fun reportNeverShowsUrlOrSecret() {
        val events = listOf(event(1, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
            "door=player status=403 https://example.invalid/x?token=<redacted> cookie=secretvalue"))
        val report = PowerfulDebugDiagnostics.report(PowerfulDebugDiagnostics.compare(events, "cineverse"))
        assertFalse(report.contains("example.invalid"))
        assertFalse(report.contains("abc123"))
        assertFalse(report.contains("secretvalue"))
    }

    @Test
    fun emptyIsNotTestedAndUnknownNotFake() {
        val c = PowerfulDebugDiagnostics.compare(emptyList(), "vidout")
        assertEquals("not tested yet", c.fault)
        assertEquals(PowerfulDebugDiagnostics.UNKNOWN, c.player.status)
        assertEquals(PowerfulDebugDiagnostics.UNKNOWN, c.sameLink)
    }

    @Test
    fun zeroByteDownloadStatusNeverProvesPlayerFaultAndLatestPlayWins() {
        // D3: download status=206 with bytes=0 is zero proof.
        val zero = listOf(
            event(1, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
                "door=player status=403 referer=no"),
            event(2, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.INFO,
                "door=download status=206 bytes=0 referer=yes"),
        )
        val cZero = PowerfulDebugDiagnostics.compare(zero, "cineverse")
        assertFalse(cZero.fault.startsWith("app player"))
        // Latest play outcome recovered: older error is history.
        val recovered = zero + event(3, DiagnosticsType.PLAYBACK,
            DiagnosticsSeverity.INFO, "door=player first-frame playing status=206")
        val cOk = PowerfulDebugDiagnostics.compare(recovered, "cineverse")
        assertEquals("none seen yet", cOk.fault)
    }
}
