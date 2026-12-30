package com.raddstream.app.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostDebugUploaderTest {
    @Test fun sanitizeStripsUrlsAndSecrets() {
        val out = HostDebugUploader.sanitize(
            "file https://cdn.example/v.mp4?token=abc Cookie: session=xyz ok",
        )
        assertFalse(out.contains("token=abc"))
        assertFalse(out.contains("session=xyz"))
        assertTrue(out.contains("[url]"))
    }

    @Test fun wireTruncatesOversize() {
        val wire = HostDebugUploader.wire(
            "hd-test", 1, "1.0", 1, 34, "dev", "wifi", "cfg",
            "x".repeat(HostDebugUploader.MAX_REPORT_CHARS + 10),
        )
        assertTrue(wire.truncated)
        assertTrue(wire.report.length == HostDebugUploader.MAX_REPORT_CHARS)
    }
}
