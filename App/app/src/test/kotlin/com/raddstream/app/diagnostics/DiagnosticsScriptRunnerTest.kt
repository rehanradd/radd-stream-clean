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

    @Test fun problemsRawOutputNoStripping() {
        // Debug limits removed (28 Dec 2026): output is raw on the
        // owner's debug device, no URL/token stripping.
        val out = DiagnosticsScriptRunner.run("problems 5", events)
        assertTrue(out.ran)
        assertTrue(out.output.contains("example.invalid/x.m3u8?token=abc"))
        assertFalse(out.output.contains("[url]"))
        assertFalse(out.output.contains("[redacted]"))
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

    @Test fun unknownReportedRestStillRunsCapsAreCeilings() {
        // Debug limits removed: an unknown/invalid line is reported
        // in the output and the rest of the script still runs; the
        // invalid line itself never executes.
        val out = DiagnosticsScriptRunner.run(
            "summary\nfetch https://example.invalid\ncount", events)
        assertTrue(out.ran)
        assertTrue(out.output.contains("events=3 problems=2"))
        assertTrue(out.output.contains("unknown command: fetch https://example.invalid"))
        assertTrue(out.output.contains("count=3"))
        val bogus = DiagnosticsScriptRunner.run("count playback bogus", events)
        assertTrue(bogus.ran)
        // Unknown filter name runs and matches nothing.
        assertTrue(bogus.output.contains("count=0"))
        // Caps remain only as practical ceilings.
        assertEquals("too_big",
            DiagnosticsScriptRunner.run(
                "summary\n" + "#".repeat(1_100_000), events).reason)
        assertEquals("too_many_commands",
            DiagnosticsScriptRunner.run(
                List(10_001) { "summary" }.joinToString("\n"), events).reason)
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
        val bogusScenario = DiagnosticsScriptRunner.run("scenario bogus", rich)
        assertTrue(bogusScenario.ran)
        assertTrue(bogusScenario.output.contains("unknown scenario: bogus"))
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

    @Test fun unknownLineReportedRestStillRuns() {
        // Debug limits removed: a bad line no longer refuses the
        // whole script; valid lines before and after it still run.
        val out = DiagnosticsScriptRunner.run("sleep 100\nfetch x\ncount", rich)
        assertTrue(out.ran)
        assertTrue(out.output.contains("slept=100ms"))
        assertTrue(out.output.contains("unknown command: fetch x"))
        assertTrue(out.output.contains("count=5"))
        val window = DiagnosticsScriptRunner.run("window 0", rich)
        assertTrue(window.ran)
        assertTrue(window.output.contains("window=0"))
        val timeline = DiagnosticsScriptRunner.run("timeline 0", rich)
        assertTrue(timeline.ran)
        assertFalse(timeline.output.contains("unknown command"))
    }

    @Test fun everyCommandRuns() {
        // Owner request 28 Dec 2026: every known command runs in
        // the debug build. Probe forms are covered separately in
        // DebugNetworkProbeTest (allowlist only, real network door).
        val script = listOf(
            "report", "bugs", "summary", "count", "count playback",
            "count playback error", "problems", "errors", "warnings",
            "timeline", "slowest", "hosts", "outcomes", "doors", "kinds",
            "screens", "qualities", "http", "host example.invalid",
            "title play", "find play", "expect play", "expect-none zzz",
            "window 60", "window reset", "scenario all", "scenario player",
            "compare", "sleep 1", "player", "player 5", "help",
        ).joinToString("\n")
        val out = DiagnosticsScriptRunner.run(script, rich)
        assertTrue(out.ran)
        assertFalse(out.output.contains("unknown command"))
        assertFalse(out.output.contains("unknown scenario"))
    }

    @Test fun playerCommandCapturesTransitionsErrorsAndCrashes() {
        // Player issue capture (28 Dec 2026): shape/orientation
        // transitions, player errors, blocking cards and the
        // previous-session crash in one command.
        val playerEvents = listOf(
            DiagnosticsEvent(1, 1000, DiagnosticsType.PLAYBACK,
                DiagnosticsSeverity.INFO,
                "player transition shape=horizontal orientation=portrait",
                detail = "shape=horizontal orientation=portrait " +
                    "fullscreen=false pip=false manual=false startPhase=none"),
            DiagnosticsEvent(2, 2000, DiagnosticsType.PLAYBACK,
                DiagnosticsSeverity.INFO,
                "player transition shape=landscape orientation=landscape",
                detail = "shape=landscape orientation=landscape " +
                    "fullscreen=true pip=false manual=false startPhase=none"),
            DiagnosticsEvent(3, 3000, DiagnosticsType.PLAYBACK,
                DiagnosticsSeverity.ERROR,
                "Playback failed: decode code=ERROR_CODE_DECODING_FAILED",
                detail = "player-error code=4003 class=decode " +
                    "httpStatus=0 positionMs=12000",
                error = "decode code=ERROR_CODE_DECODING_FAILED"),
            DiagnosticsEvent(4, 4000, DiagnosticsType.PLAYBACK,
                DiagnosticsSeverity.INFO,
                "player transition shape=landscape orientation=landscape",
                detail = "shape=landscape orientation=landscape " +
                    "fullscreen=true pip=false manual=false " +
                    "startPhase=none blocking-card giveUp=true " +
                    "deadline=false connectionError=false offline=false"),
            DiagnosticsEvent(5, 5000, DiagnosticsType.APP,
                DiagnosticsSeverity.ERROR,
                "Crash in previous session: java.lang.IllegalStateException",
                detail = "time=5000"),
            DiagnosticsEvent(6, 6000, DiagnosticsType.API,
                DiagnosticsSeverity.INFO, "GET ok"),
        )
        val out = DiagnosticsScriptRunner.run("player", playerEvents)
        assertTrue(out.ran)
        assertTrue(out.output.contains(
            "player events=5 problems=2 transitions=3 errors=1 crashes=1"))
        assertTrue(out.output.contains("shape.horizontal=1"))
        assertTrue(out.output.contains("shape.landscape=2"))
        assertTrue(out.output.contains("orientation.portrait=1"))
        assertTrue(out.output.contains("orientation.landscape=2"))
        assertTrue(out.output.contains("player last-transition #4"))
        assertTrue(out.output.contains("player-error code=4003"))
        assertTrue(out.output.contains("Crash in previous session"))
        assertFalse(out.output.contains("GET ok"))
        // Limit keeps the newest rows.
        val limited = DiagnosticsScriptRunner.run("player 2", playerEvents)
        assertTrue(limited.output.contains("Crash in previous session"))
        assertFalse(limited.output.contains("#1 playback"))
        // Empty capture is honest, never fake-clean.
        val empty = DiagnosticsScriptRunner.run("player", emptyList())
        assertTrue(empty.output.contains("player events=0"))
        assertTrue(empty.output.contains("none captured"))
        // Report carries the player capture too.
        val report = DiagnosticsScriptRunner.run("report", playerEvents)
        assertTrue(report.output.contains("player events=5"))
    }
}
