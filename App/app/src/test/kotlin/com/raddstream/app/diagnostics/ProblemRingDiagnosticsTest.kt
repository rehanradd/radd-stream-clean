package com.raddstream.app.diagnostics

import com.raddstream.app.network.ApiOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Release problem capture (31 Dec 2026): the published APK's
 * Host Debug report read diagnosticsProblems=0 because the bus
 * default was NoOp. These tests lock the ring's contract:
 * problems kept, INFO dropped, bounded, sanitized inside,
 * no URL stored, capture on while isEnabled() stays false.
 */
class ProblemRingDiagnosticsTest {

    private fun event(
        severity: DiagnosticsSeverity,
        summary: String,
        detail: String? = null,
        host: String? = null,
    ) = DiagnosticsEvent(
        id = 0,
        timestampMs = 1L,
        type = DiagnosticsType.APP,
        severity = severity,
        summary = summary,
        detail = detail,
        host = host,
    )

    @Test fun infoDroppedProblemKept() {
        val ring = ProblemRingDiagnostics()
        ring.record(event(DiagnosticsSeverity.INFO, "tap play"))
        ring.record(event(DiagnosticsSeverity.WARNING, "failover hop"))
        ring.record(event(DiagnosticsSeverity.ERROR, "playback failed"))
        assertEquals(2, ring.snapshot().size)
        assertEquals(
            listOf("failover hop", "playback failed"),
            ring.snapshot().map { it.summary },
        )
    }

    @Test fun captureOnWhileEnabledStaysFalse() {
        val ring = ProblemRingDiagnostics()
        assertFalse(ring.isEnabled())
        ring.record(event(DiagnosticsSeverity.ERROR, "boom"))
        assertEquals(1, ring.snapshot().size)
    }

    @Test fun ringBoundedAndDroppedCounted() {
        val ring = ProblemRingDiagnostics(capacity = 3)
        repeat(5) {
            ring.record(event(DiagnosticsSeverity.ERROR, "err $it"))
        }
        assertEquals(3, ring.snapshot().size)
        assertEquals("err 4", ring.snapshot().last().summary)
        assertEquals(2L, ring.droppedCount.value)
        assertEquals(3, ring.events.value.size)
    }

    @Test fun sanitizesSecretsAndUrlPathsInsideRecord() {
        val ring = ProblemRingDiagnostics()
        ring.record(
            event(
                DiagnosticsSeverity.ERROR,
                "fetch https://cdn.example.net/v/movie.mp4" +
                    "?token=s3cr3tvalue failed token=s3cr3tvalue",
                detail = "cookie=sessionvalue user@example.com",
                host = "vidbolt",
            ),
        )
        val stored = ring.snapshot().single()
        assertFalse(stored.summary.contains("movie.mp4"))
        assertFalse(stored.summary.contains("s3cr3tvalue"))
        assertFalse(stored.detail!!.contains("sessionvalue"))
        assertFalse(stored.detail!!.contains("user@example.com"))
        assertEquals("vidbolt", stored.host)
    }

    @Test fun recordApiOkDroppedErrorKeptWithoutUrl() {
        val ring = ProblemRingDiagnostics()
        ring.recordApi(
            method = "GET",
            url = "https://api.example.net/v1/posts/9?key=abc",
            status = 200,
            durationMs = 50,
            failure = null,
            dateHeader = null,
            outcome = ApiOutcome.OK,
            cause = null,
            emptyBody = false,
            detail = null,
            door = "api",
            recipeHost = null,
        )
        assertTrue(ring.snapshot().isEmpty())
        ring.recordApi(
            method = "GET",
            url = "https://api.example.net/v1/posts/9?key=abc",
            status = 503,
            durationMs = 900,
            failure = null,
            dateHeader = null,
            outcome = ApiOutcome.SERVER_ERROR,
            cause = "server error",
            emptyBody = false,
            detail = null,
            door = "api",
            recipeHost = "streamhg",
        )
        val stored = ring.snapshot().single()
        assertEquals(DiagnosticsSeverity.ERROR, stored.severity)
        assertEquals("streamhg", stored.host)
        assertEquals("SERVER_ERROR", stored.outcome)
        assertFalse(stored.summary.contains("example.net"))
        assertFalse(stored.summary.contains("/v1/"))
    }

    @Test fun typedDoorsAndCrashDedupe() {
        val ring = ProblemRingDiagnostics()
        ring.recordPlayback(
            DiagnosticsSeverity.ERROR, "Playback failed: x",
            "Some Title", "1080p", "code=1", "x", 10L, "vidbolt",
        )
        ring.recordDownload(
            DiagnosticsSeverity.INFO, "Download complete: y",
            "Some Title", null, null, null, "vidbolt",
        )
        ring.recordPostHealth(
            "42", "Some Title",
            PostHealthOutcome.DEAD_END, "no working versions",
        )
        ring.recordCrash("java.lang.IllegalStateException: bad")
        ring.recordCrash("java.lang.IllegalStateException: bad")
        ring.recordCrash(null)
        val types = ring.snapshot().map { it.type }
        assertEquals(
            listOf(
                DiagnosticsType.PLAYBACK,
                DiagnosticsType.APP,
                DiagnosticsType.APP,
            ),
            types,
        )
    }

    @Test fun clearEmptiesRing() {
        val ring = ProblemRingDiagnostics()
        ring.record(event(DiagnosticsSeverity.ERROR, "boom"))
        ring.clear()
        assertTrue(ring.snapshot().isEmpty())
        assertEquals(0L, ring.droppedCount.value)
    }

    @Test fun busDefaultCapturesProblems() {
        DiagnosticsBus.clear()
        try {
            DiagnosticsBus.recordAction(
                DiagnosticsType.PLAYBACK,
                "probe problem row",
                severity = DiagnosticsSeverity.ERROR,
                host = "vidbolt",
            )
            val problems = DiagnosticsBus.snapshot()
                .filter { it.isProblem }
            assertTrue(
                problems.any { it.summary == "probe problem row" },
            )
        } finally {
            DiagnosticsBus.clear()
        }
    }
}
