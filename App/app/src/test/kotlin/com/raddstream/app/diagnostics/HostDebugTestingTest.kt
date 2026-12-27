package com.raddstream.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostDebugTestingTest {
    private fun event(
        id: Long,
        type: DiagnosticsType,
        severity: DiagnosticsSeverity,
        summary: String,
        host: String? = null,
        title: String? = null,
        detail: String? = null,
        error: String? = null,
        durationMs: Long? = null,
    ) = DiagnosticsEvent(id, id * 1000, type, severity, summary, detail, null, title, null, host, error, durationMs)

    @Test
    fun everyKnownHostHasRowBeforeTesting() {
        val rows = HostDebugTesting.build(emptyList())
        assertEquals(23, rows.size)
        assertTrue(rows.all { it.fault == "not tested yet" && it.mintState == HostDebugTesting.UNKNOWN })
    }

    @Test
    fun downloadBytesPlusPlayFailIsAppPlayerFault() {
        val events = listOf(
            event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                "Auto band race winner: 720p protocol=hls icon=loading seekbar=0:00/54:00",
                host = "cineverse", title = "Owned Fixture", durationMs = 420),
            event(2, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
                "Playback failed http 403", host = "cineverse", title = "Owned Fixture", error = "http 403"),
            event(3, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.INFO,
                "Download progress 850 KB/s buffered=+18s", host = "cineverse",
                title = "Owned Fixture", detail = "590000000 of 900000000 bytes"),
        )
        val row = HostDebugTesting.build(events, "cineverse").single()
        assertEquals("yes", row.mintState)
        assertEquals("420ms", row.mintTime)
        assertEquals("hls", row.streamType)
        assertEquals("850 KB/s", row.speed)
        assertEquals("+18s", row.buffered)
        assertEquals("loading", row.icon)
        assertEquals("0:00/54:00", row.seekbar)
        assertEquals("403", row.errorCode)
        assertTrue(row.downloadBytes.contains("590000000"))
        assertTrue(row.fault.startsWith("app player"))
    }

    @Test
    fun reportHasNoUrlOrToken() {
        val events = listOf(
            event(1, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
                "failed https://example.invalid/x?token=abc123", host = "vidout", error = "token=abc123"),
        )
        val report = HostDebugTesting.report(HostDebugTesting.build(events, "vidout"))
        assertFalse(report.contains("example.invalid"))
        assertFalse(report.contains("abc123"))
        assertTrue(report.contains("vidout"))
    }
}
