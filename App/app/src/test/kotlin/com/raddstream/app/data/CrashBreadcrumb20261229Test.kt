package com.raddstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Breadcrumb privacy + crash wire parsing (29 Dec 2026). */
class CrashBreadcrumb20261229Test {

    @Test
    fun sanitizeStripsUrlPathEmailAndSecrets() {
        val clean = CrashRecorder.sanitizeBreadcrumb(
            "play https://cdn.example.com/a/b?token=abc123 user@mail.com " +
                "Bearer xyzsecret handle=deadbeefcafe screen=player band=1080p",
        )
        assertFalse(clean.contains("a/b"))
        assertFalse(clean.contains("abc123"))
        assertFalse(clean.contains("user@mail.com"))
        assertFalse(clean.contains("xyzsecret"))
        assertFalse(clean.contains("deadbeefcafe"))
        assertTrue(clean.contains("cdn.example.com"))
        assertTrue(clean.contains("screen=player"))
        assertTrue(clean.contains("band=1080p"))
    }

    @Test
    fun sanitizeCapsAndCollapses() {
        val clean = CrashRecorder.sanitizeBreadcrumb("a   b\n" + "x".repeat(500))
        assertTrue(clean.length <= 240)
        assertFalse(clean.contains("\n"))
    }

    @Test
    fun wireFromCrashFileKeepsTrailAndStack() {
        val wire = CrashReportUploader.wireFromCrashFile(
            "time=123\nthread=main\nbreadcrumbs:\n" +
                "  10:00:00 screen player\n  10:00:01 playback seek\n---\n" +
                "java.lang.IllegalStateException: boom\n\tat com.example.Foo.bar(Foo.kt:1)",
        )
        assertEquals(123L, wire.crashTimeMs)
        assertEquals("main", wire.thread)
        assertEquals(2, wire.breadcrumbs.size)
        assertTrue(wire.stack.contains("IllegalStateException"))
        assertEquals("jvm", wire.kind)
    }
}
