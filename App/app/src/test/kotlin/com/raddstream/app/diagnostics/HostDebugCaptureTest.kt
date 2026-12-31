package com.raddstream.app.diagnostics

import com.google.gson.Gson
import com.raddstream.app.network.models.HostDebugRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Capture completeness (31 Dec 2026): blocked/debug hosts get
 * the same root-cause capture as proven hosts, and an oversize
 * report upload must keep its END (coverage/summary/missed),
 * never head-only.
 */
class HostDebugCaptureTest {

    @Test fun wireTruncationKeepsHeadAndTailVerdict() {
        val report = "RADD HOST DEBUG REPORT\n" +
            "x".repeat(HostDebugUploader.MAX_REPORT_CHARS) +
            "\nHOSTS_MISSED=1 hosts=[vidbolt]\nSUMMARY done"
        val wire = HostDebugUploader.wire(
            "hd-test", 1, "1.0", 1, 34, "dev", "wifi", "cfg", report,
        )
        assertTrue(wire.truncated)
        assertEquals(
            HostDebugUploader.MAX_REPORT_CHARS, wire.report.length,
        )
        assertTrue(wire.report.startsWith("RADD HOST DEBUG REPORT"))
        assertTrue(wire.report.contains("HOSTS_MISSED=1"))
        assertTrue(wire.report.endsWith("SUMMARY done"))
        assertTrue(wire.report.contains("[TRUNCATED middle dropped"))
    }

    @Test fun debugHostsSanitizedAndInSummary() {
        val cfg = HostDebugConfig(
            expectedHosts = listOf("streamhg"),
            debugHosts = listOf(
                " VidBolt ", "vidbolt", "bad host!", "fillu",
            ),
        ).sanitized()
        assertEquals(listOf("fillu", "vidbolt"), cfg.debugHosts)
        assertTrue(cfg.summary().contains("debugHosts=[fillu, vidbolt]"))
    }

    @Test fun wireParsesDebugAndBlockedHosts() {
        val json = """{"enabled":true,"hosts":["streamhg"],
            "debug_hosts":["vidbolt"],
            "blocked_hosts":["fillu","byse","vidlast"]}"""
        val remote = Gson().fromJson(json, HostDebugRemoteConfig::class.java)
        assertEquals(listOf("vidbolt"), remote.debugHosts)
        assertEquals(
            listOf("fillu", "byse", "vidlast"), remote.blockedHosts,
        )
        assertFalse(remote.seedDoorEnabled ?: false)
    }
}
