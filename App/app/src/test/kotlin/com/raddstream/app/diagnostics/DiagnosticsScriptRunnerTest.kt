package com.raddstream.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owned-fixture tests only: synthetic events, example.invalid host. */
class DiagnosticsScriptRunnerTest {
    private fun event(
        id: Long, type: DiagnosticsType, sev: DiagnosticsSeverity,
        summary: String, durationMs: Long? = null,
        host: String? = null, outcome: String? = null,
    ) = DiagnosticsEvent(id, id * 1000, type, sev, summary,
        host = host, durationMs = durationMs, outcome = outcome)

    private val events = listOf(
        event(1, DiagnosticsType.API, DiagnosticsSeverity.INFO, "GET ok", 120, "example.invalid", "OK"),
        event(2, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
            "play failed https://example.invalid/x.m3u8?token=abc", 9000, "example.invalid", "TIMEOUT"),
        event(3, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.WARNING, "retry", 4000),
    )

    @Test fun summaryAndCount() {
        val out = DiagnosticsScriptRunner.run("summary\ncount playback error", events)
        assertTrue(out.ran)
        assertTrue(out.output.contains("events=3 problems=2"))
        assertTrue(out.output.contains("count=1"))
    }

    @Test fun problemsRedactsUrlAndToken() {
        val out = DiagnosticsScriptRunner.run("problems 5", events)
        assertTrue(out.ran)
        assertFalse(out.output.contains("example.invalid/x"))
        assertFalse(out.output.contains("token=abc"))
        assertTrue(out.output.contains("[url]"))
    }

    @Test fun slowestHostsOutcomes() {
        val out = DiagnosticsScriptRunner.run("slowest 1\nhosts\noutcomes", events)
        assertTrue(out.ran)
        assertTrue(out.output.contains("9000ms"))
        assertTrue(out.output.contains("example.invalid=2"))
        assertTrue(out.output.contains("TIMEOUT=1"))
    }

    @Test fun hostTitleHelpAndStop() {
        val out = DiagnosticsScriptRunner.run("host example.invalid\ntitle play failed\nhelp", events)
        assertTrue(out.ran)
        assertTrue(out.output.contains("host=example.invalid events=2 problems=1"))
        assertTrue(out.output.contains("events=1 problems=1"))
        val stopped = DiagnosticsScriptRunner.run("summary\nsleep 5000", events) { false }
        assertEquals("stopped", stopped.reason)
    }

    @Test fun savedStoreRoundTripAndCaps() {
        val one = DiagnosticsScriptStore.upsert(emptyList(), "my check", "summary")!!
        assertEquals(one, DiagnosticsScriptStore.decode(DiagnosticsScriptStore.encode(one)))
        assertEquals(null, DiagnosticsScriptStore.upsert(one, "bad/name!", "summary"))
        assertEquals(null, DiagnosticsScriptStore.upsert(one, "ok", ""))
    }

    @Test fun unknownAndCapsRefusedWhole() {
        assertEquals("unknown_command",
            DiagnosticsScriptRunner.run("fetch https://example.invalid", events).reason)
        assertEquals("unknown_command",
            DiagnosticsScriptRunner.run("count playback bogus", events).reason)
        assertEquals("too_big",
            DiagnosticsScriptRunner.run("summary\n" + "#".repeat(5000), events).reason)
        assertEquals("too_many_commands",
            DiagnosticsScriptRunner.run(List(33) { "summary" }.joinToString("\n"), events).reason)
        assertEquals("empty", DiagnosticsScriptRunner.run("# only a comment", events).reason)
    }
}
