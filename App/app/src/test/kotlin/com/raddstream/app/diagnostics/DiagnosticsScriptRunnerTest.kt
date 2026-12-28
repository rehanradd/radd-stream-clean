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
        assertTrue(out.output.contains("hosts=23 proven=18 testing=5"))
        assertTrue(out.output.contains("otherDomainEvents=2"))
        assertTrue(out.output.contains("vixsrc status=proven session=not tested this session"))
        assertTrue(out.output.contains("TIMEOUT=1"))
    }

    @Test fun hostTitleHelpAndStop() {
        val out = DiagnosticsScriptRunner.run("host example.invalid\ntitle play failed\nhelp", events)
        assertTrue(out.ran)
        assertTrue(out.output.contains("host=example.invalid status=unknown host"))
        assertTrue(out.output.contains("events=2 problems=1"))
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
            DiagnosticsScriptRunner.run("summary\n" + "#".repeat(17000), events).reason)
        assertEquals("too_many_commands",
            DiagnosticsScriptRunner.run(List(129) { "summary" }.joinToString("\n"), events).reason)
        assertEquals("empty", DiagnosticsScriptRunner.run("# only a comment", events).reason)
    }

    private val rich = listOf(
        DiagnosticsEvent(1, 1000, DiagnosticsType.APP, DiagnosticsSeverity.INFO,
            "action app-start", detail = "door=api kind=json referer=yes"),
        DiagnosticsEvent(2, 2000, DiagnosticsType.API, DiagnosticsSeverity.INFO,
            "[mint] GET http 200", detail = "door=mint kind=json reqHeaders=referer,user-agent referer=yes",
            host = "example.invalid", outcome = "OK", durationMs = 300),
        DiagnosticsEvent(3, 3000, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.INFO,
            "action play first-frame player bytes buffered seek fullscreen episode season",
            detail = "door=media kind=manifest position=0", screen = "detail/1", quality = "720p"),
        DiagnosticsEvent(4, 4000, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.ERROR,
            "action download-start download bytes http 403",
            detail = "door=download kind=segment", host = "example.invalid"),
        DiagnosticsEvent(5, 5000, DiagnosticsType.APP, DiagnosticsSeverity.INFO,
            "background sync ok search home live channel detail"),
    )

    @Test fun timelineDoorsKindsHttpScreens() {
        val out = DiagnosticsScriptRunner.run(
            "timeline 2\ndoors\nkinds\nhttp\nscreens\nqualities\nerrors 5\nwarnings 5", rich)
        assertTrue(out.ran)
        assertTrue(out.output.contains("#4 download error"))
        assertTrue(out.output.contains("door.mint=1"))
        assertTrue(out.output.contains("kind.manifest=1"))
        assertTrue(out.output.contains("http.403=1"))
        assertTrue(out.output.contains("screen.detail/1=1"))
        assertTrue(out.output.contains("quality.720p=1"))
    }

    @Test fun findExpectWindow() {
        val out = DiagnosticsScriptRunner.run(
            "find door=media first-frame\nexpect first-frame\nexpect-none http 500\n" +
                "window 1\ncount\nwindow reset\ncount", rich)
        assertTrue(out.ran)
        assertTrue(out.output.contains("events=1 problems=0"))
        assertTrue(out.output.contains("expect first-frame: PASS"))
        assertTrue(out.output.contains("expect-none http 500: PASS"))
        assertTrue(out.output.contains("window=1 events=2"))
        assertTrue(out.output.contains("count=5"))
    }

    @Test fun scenariosPassFailUnknownNeverFake() {
        val player = DiagnosticsScriptRunner.run("scenario player", rich)
        assertTrue(player.ran)
        assertTrue(player.output.contains("scenario.player total"))
        val download = DiagnosticsScriptRunner.run("scenario download", rich)
        assertTrue(download.output.contains("FAIL"))
        val empty = DiagnosticsScriptRunner.run("scenario all", emptyList())
        assertTrue(empty.ran)
        assertTrue(empty.output.contains("UNKNOWN"))
        // Only the static 23-host-row truth PASSes on an empty
        // timeline (pinned by hostScenarioTruthPassesOnEmptyTimeline);
        // every evidence check stays UNKNOWN, never fake PASS.
        assertTrue(empty.output.contains(
            "23 host rows truth (proven18 testing5): PASS"))
        assertEquals(1, empty.output.split(": PASS").size - 1)
        assertEquals("unknown_command",
            DiagnosticsScriptRunner.run("scenario bogus", rich).reason)
    }

    @Test fun bugsAndReportCaptureEveryProblemWithDetail() {
        val bugs = DiagnosticsScriptRunner.run("bugs", rich)
        assertTrue(bugs.ran)
        assertTrue(bugs.output.contains("bugs=1 groups=1"))
        assertTrue(bugs.output.contains("type=download"))
        assertTrue(bugs.output.contains("host=example.invalid"))
        assertTrue(bugs.output.contains("detail=door=download kind=segment"))
        val report = DiagnosticsScriptRunner.run("report", rich)
        assertTrue(report.ran)
        assertTrue(report.output.contains("report events=5 problems=1"))
        assertTrue(report.output.contains("bug count=1"))
        assertTrue(report.output.contains("door.mint=1"))
        assertTrue(report.output.contains("http.403=1"))
        assertTrue(report.output.contains("scenario.player total"))
        val problems = DiagnosticsScriptRunner.run("problems 5", rich)
        assertTrue(problems.output.contains("door=download kind=segment"))
        val empty = DiagnosticsScriptRunner.run("bugs\nreport", emptyList())
        assertTrue(empty.output.contains("bugs=0 no captured problems"))
        assertTrue(empty.output.contains(
            "reason=no-evidence-captured(action-not-run-or-not-recorded)"))
    }

    @Test fun wholeScriptValidatedBeforeSleep() {
        val started = System.currentTimeMillis()
        val out = DiagnosticsScriptRunner.run("sleep 5000\nfetch x", rich)
        assertEquals("unknown_command", out.reason)
        assertTrue(System.currentTimeMillis() - started < 2000)
        assertEquals("unknown_command",
            DiagnosticsScriptRunner.run("window 0", rich).reason)
        assertEquals("unknown_command",
            DiagnosticsScriptRunner.run("timeline 0", rich).reason)
    }
}
