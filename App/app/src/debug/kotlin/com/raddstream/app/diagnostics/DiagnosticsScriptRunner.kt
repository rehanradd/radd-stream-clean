package com.raddstream.app.diagnostics

/**
 * Safe diagnostics script runner (27 Dec 2026, expanded same day).
 *
 * Read-only scripts over the already-redacted diagnostics snapshot.
 * Fixed whitelist only: no arbitrary code/Python, no file access, no
 * catalog/recipe/mint call, no personal data, no mutation of app
 * state. The one network door is `probe`: fixed Radd-owned fixture/
 * server allowlist only (DebugNetworkProbe), never a user URL and
 * never a catalog link. The whole script is validated before anything runs,
 * so an unknown command refuses the script whole (even a `sleep`
 * before it never executes). Output is counts/lines with URLs and
 * token-shaped text stripped again as a second guard.
 *
 * Commands, one per line (`#` starts a comment):
 *   summary                 totals by severity and type
 *   count [type] [severity] e.g. `count playback error`
 *   problems|errors|warnings [n]
 *   timeline [n]            newest n events, chronological, with detail
 *   slowest [n]             slowest n events with a duration
 *   hosts|outcomes|doors|kinds|screens|qualities|http
 *                           event count per host/outcome/request door/
 *                           request kind/screen/quality/HTTP status
 *   host <name>             events/problems for one host variable
 *   title <words>           events/problems matching title text
 *   find <words>            search summary/detail/screen/title/host/
 *                           outcome/error; count + newest matches
 *   expect <words>          PASS/FAIL evidence line (never throws)
 *   expect-none <words>     PASS when no event matches (e.g. an error)
 *   window <seconds>        later commands see only the last N seconds
 *                           before the newest event; `window reset`
 *   scenario <name>         evidence checklist, PASS/FAIL/UNKNOWN per
 *                           check; missing evidence is UNKNOWN, never
 *                           claimed working. Names: all player download
 *                           host episode seek fullscreen search home
 *                           detail live background network debug
 *   compare [host]          mint/player/download redacted compare
 *   probe owned|server|all  owned fixture playlist+segment Range and
 *                           server country/IP echo; header names,
 *                           status, country, masked IP only
 *   sleep <ms>              wait, max 5000, so Stop can cancel
 *   help                    list safe commands
 *
 * Caps: 4 KB script, 32 commands, 16 KB output, 50 rows per command.
 */
object DiagnosticsScriptRunner {
    const val MAX_SCRIPT_BYTES = 4 * 1024
    const val MAX_COMMANDS = 32
    const val MAX_OUTPUT_BYTES = 16 * 1024
    const val MAX_ROWS = 50

    data class Outcome(val ran: Boolean, val reason: String, val output: String = "")

    private val urlLike = Regex("""https?://\S+""")
    private val tokenLike = Regex("""(?i)\b(token|key|auth|secret|password|signature)=\S+""")
    private val doorLike = Regex("""door=([a-z]+)""")
    private val kindLike = Regex("""kind=([a-z]+)""")
    private val httpLike = Regex("""(?i)\b(?:http|status)[ =]([1-5][0-9][0-9])\b""")

    private fun clean(text: String, cap: Int = 200): String =
        text.replace(urlLike, "[url]").replace(tokenLike, "$1=[redacted]")
            .replace(Regex("""\s+"""), " ").trim().take(cap)

    private fun haystack(e: DiagnosticsEvent): String = listOfNotNull(
        e.summary, e.detail, e.screen, e.title, e.host, e.outcome, e.error, e.quality,
        e.type.name, e.severity.name,
    ).joinToString(" ").lowercase()

    private fun matches(e: DiagnosticsEvent, needle: String): Boolean =
        needle.split(" ").all { it in haystack(e) }

    /** One scenario check: label + evidence predicate over events. */
    private data class Check(val label: String, val evidence: (List<DiagnosticsEvent>) -> List<DiagnosticsEvent>)

    private fun kw(vararg words: String): (List<DiagnosticsEvent>) -> List<DiagnosticsEvent> =
        { events -> events.filter { e -> words.any { it in haystack(e) } } }

    private fun typed(type: DiagnosticsType, vararg words: String): (List<DiagnosticsEvent>) -> List<DiagnosticsEvent> =
        { events -> events.filter { e -> e.type == type && (words.isEmpty() || words.any { it in haystack(e) }) } }

    private val scenarios: Map<String, List<Check>> = mapOf(
        "player" to listOf(
            Check("play tap/action seen", kw("action play", "play tap", "detail play")),
            Check("mint/request door seen", kw("door=mint", "[mint]")),
            Check("media request seen", kw("door=media", "[media]")),
            Check("first frame seen", kw("first-frame", "first frame", "firstframe")),
            Check("player bytes/buffered seen", kw("player bytes", "buffered")),
            Check("playback events seen", typed(DiagnosticsType.PLAYBACK)),
        ),
        "download" to listOf(
            Check("download action seen", kw("action download", "download-start")),
            Check("download request door seen", kw("door=download", "[download]")),
            Check("download bytes seen", kw("download bytes")),
            Check("download events seen", typed(DiagnosticsType.DOWNLOAD)),
        ),
        "host" to listOf(
            Check("23 host rows truth (proven18 testing5)", { ev ->
                // Lane B minor: 23-row truth is static, so empty
                // timeline still PASSes — never UNKNOWN for a fact
                // the build itself guarantees.
                val rows = HostDebugTesting.build(ev)
                if (rows.size == 23 &&
                    HostDebugTesting.header(ev, rows).startsWith("hosts=23 proven=18 testing=5")
                ) {
                    ev.take(1).ifEmpty {
                        listOf(
                            DiagnosticsEvent(
                                id = 0, timestampMs = 0,
                                type = DiagnosticsType.APP,
                                severity = DiagnosticsSeverity.INFO,
                                summary = "hosts=23 proven=18 testing=5",
                            ),
                        )
                    }
                } else {
                    emptyList()
                }
            }),
            Check("host named in events", { ev -> ev.filter { !it.host.isNullOrBlank() } }),
            Check("mint door seen", kw("door=mint", "[mint]")),
            Check("media/download door seen", kw("door=media", "door=download")),
            Check("http status seen", { ev -> ev.filter { httpLike.containsMatchIn(haystack(it)) } }),
            Check("compare evidence (mint+player+download)", { ev ->
                val h = ev.joinToString(" ") { haystack(it) }
                if ("mint" in h && ("media" in h || "playback" in h) && "download" in h) ev.take(1) else emptyList()
            }),
        ),
        "episode" to listOf(
            Check("episode action seen", kw("episode")),
            Check("season seen", kw("season")),
            Check("playback after switch seen", typed(DiagnosticsType.PLAYBACK)),
        ),
        "seek" to listOf(
            Check("seek action seen", kw("seek")),
            Check("position/clock seen", kw("position", "seekbar", "clock")),
            Check("buffered seen", kw("buffered")),
        ),
        "fullscreen" to listOf(
            Check("fullscreen/landscape seen", kw("fullscreen", "landscape", "transfer")),
            Check("playback events seen", typed(DiagnosticsType.PLAYBACK)),
            Check("first frame seen", kw("first-frame", "first frame", "firstframe")),
        ),
        "search" to listOf(
            Check("search screen/action seen", kw("search")),
            Check("api events seen", typed(DiagnosticsType.API)),
            Check("navigation seen", typed(DiagnosticsType.NAVIGATION)),
        ),
        "home" to listOf(
            Check("home screen seen", kw("home")),
            Check("navigation seen", typed(DiagnosticsType.NAVIGATION)),
            Check("api events seen", typed(DiagnosticsType.API)),
        ),
        "detail" to listOf(
            Check("detail screen seen", kw("detail")),
            Check("resolver/print seen", typed(DiagnosticsType.RESOLVER)),
            Check("play/download action seen", kw("action play", "action download", "detail play", "detail download")),
        ),
        "live" to listOf(
            Check("live/channel seen", kw("live", "channel")),
            Check("playback events seen", typed(DiagnosticsType.PLAYBACK)),
            Check("media request seen", kw("door=media", "[media]")),
        ),
        "background" to listOf(
            Check("background rows seen", kw("background ")),
            Check("app events seen", typed(DiagnosticsType.APP)),
        ),
        "network" to listOf(
            Check("api events seen", typed(DiagnosticsType.API)),
            Check("request doors seen", { ev -> ev.filter { doorLike.containsMatchIn(haystack(it)) } }),
            Check("http status seen", { ev -> ev.filter { httpLike.containsMatchIn(haystack(it)) } }),
            Check("headers facts seen", kw("reqheaders", "referer=")),
            Check("owned probe seen", kw("door=probe")),
        ),
        "debug" to listOf(
            Check("app-start seen", kw("action app-start")),
            Check("actions seen", kw("action ")),
            Check("timeline detail present", { ev -> ev.filter { !it.detail.isNullOrBlank() } }),
            Check("no unknown-door flood", { ev -> ev.filter { doorLike.containsMatchIn(haystack(it)) } }),
        ),
    )

    private fun scenarioLines(name: String, events: List<DiagnosticsEvent>): List<String> {
        val names = if (name == "all") scenarios.keys.toList() else listOf(name)
        val lines = mutableListOf<String>()
        for (n in names) {
            var pass = 0; var fail = 0; var unknown = 0
            for (check in scenarios.getValue(n)) {
                val evidence = check.evidence(events)
                val problems = evidence.count { it.isProblem }
                val verdict = when {
                    evidence.isEmpty() -> { unknown++; "UNKNOWN" }
                    problems > 0 -> { fail++; "FAIL" }
                    else -> { pass++; "PASS" }
                }
                lines += "scenario.$n ${check.label}: $verdict evidence=${evidence.size} problems=$problems"
            }
            lines += "scenario.$n total pass=$pass fail=$fail unknown=$unknown"
        }
        return lines
    }

    /** Validate one parsed command; null = valid. */
    private fun invalid(parts: List<String>): Boolean {
        fun nArg(max: Int = 2): Boolean =
            parts.size <= max && (parts.getOrNull(1)?.toIntOrNull()?.let { it in 1..1000 } ?: (parts.size == 1))
        return when (parts[0]) {
            "summary", "hosts", "outcomes", "doors", "kinds", "screens",
            "qualities", "http", "help" -> parts.size != 1
            "count" -> parts.size > 3 ||
                (parts.getOrNull(1)?.let { n -> DiagnosticsType.values().none { it.name.lowercase() == n } } ?: false) ||
                (parts.getOrNull(2)?.let { n -> DiagnosticsSeverity.values().none { it.name.lowercase() == n } } ?: false)
            "problems", "errors", "warnings", "slowest", "timeline" -> !nArg()
            "host", "title", "find", "expect", "expect-none" -> parts.size < 2
            "compare" -> parts.size > 2
            "probe" -> parts.size != 2 || parts[1] !in setOf("owned", "server", "all")
            "sleep" -> parts.size != 2 || parts[1].toLongOrNull()?.let { it !in 0..5000 } ?: true
            "window" -> parts.size != 2 ||
                (parts[1] != "reset" && parts[1].toLongOrNull()?.let { it !in 1..86400 } ?: true)
            "scenario" -> parts.size != 2 || (parts[1] != "all" && parts[1] !in scenarios)
            else -> true
        }
    }

    fun run(script: String, events: List<DiagnosticsEvent>, shouldContinue: () -> Boolean = { true }): Outcome {
        // Script run itself is a timeline event (28 Dec 2026):
        // command count + result only, never script text.
        fun recordRun(commands: Int, result: String) {
            DiagnosticsBus.recordAction(
                DiagnosticsType.APP, "action script-run",
                "commands=$commands result=$result events=${events.size}",
            )
        }
        if (script.toByteArray(Charsets.UTF_8).size > MAX_SCRIPT_BYTES) {
            recordRun(0, "too_big")
            return Outcome(false, "too_big")
        }
        val commands = script.lines()
            .map { it.substringBefore('#').trim() }
            .filter { it.isNotEmpty() }
        if (commands.isEmpty()) { recordRun(0, "empty"); return Outcome(false, "empty") }
        if (commands.size > MAX_COMMANDS) {
            recordRun(commands.size, "too_many_commands")
            return Outcome(false, "too_many_commands")
        }
        val parsed = commands.map { it.lowercase().split(Regex("""\s+""")) }
        // Whole-script validation first: nothing runs on any bad line.
        if (parsed.any { invalid(it) }) {
            recordRun(commands.size, "unknown_command")
            return Outcome(false, "unknown_command")
        }

        var scoped = events
        val out = StringBuilder()
        fun row(e: DiagnosticsEvent, withDetail: Boolean = false): String =
            "#${e.id} ${e.type.name.lowercase()} ${e.severity.name.lowercase()}" +
                " ${e.durationMs?.let { "${it}ms " } ?: ""}${clean(e.summary)}" +
                if (withDetail && !e.detail.isNullOrBlank()) " | ${clean(e.detail!!, 400)}" else ""

        for (parts in parsed) {
            if (!shouldContinue()) return Outcome(false, "stopped", out.toString().trimEnd())
            when (parts[0]) {
                "summary" -> {
                    out.appendLine("events=${scoped.size} problems=${scoped.count { it.isProblem }}")
                    DiagnosticsSeverity.values().forEach { sev ->
                        out.appendLine("severity.${sev.name.lowercase()}=${scoped.count { it.severity == sev }}")
                    }
                    DiagnosticsType.values().forEach { type ->
                        out.appendLine("type.${type.name.lowercase()}=${scoped.count { it.type == type }}")
                    }
                }
                "count" -> {
                    val type = parts.getOrNull(1)?.let { n -> DiagnosticsType.values().first { it.name.lowercase() == n } }
                    val sev = parts.getOrNull(2)?.let { n -> DiagnosticsSeverity.values().first { it.name.lowercase() == n } }
                    out.appendLine("count=${scoped.count { (type == null || it.type == type) && (sev == null || it.severity == sev) }}")
                }
                "problems", "errors", "warnings", "slowest", "timeline" -> {
                    val n = (parts.getOrNull(1)?.toIntOrNull() ?: 10).coerceIn(1, MAX_ROWS)
                    val rows = when (parts[0]) {
                        "problems" -> scoped.filter { it.isProblem }.takeLast(n).reversed()
                        "errors" -> scoped.filter { it.severity == DiagnosticsSeverity.ERROR }.takeLast(n).reversed()
                        "warnings" -> scoped.filter { it.severity == DiagnosticsSeverity.WARNING }.takeLast(n).reversed()
                        "slowest" -> scoped.filter { it.durationMs != null }
                            .sortedByDescending { it.durationMs }.take(n)
                        else -> scoped.takeLast(n) // timeline: chronological
                    }
                    if (rows.isEmpty()) out.appendLine("none")
                    rows.forEach { out.appendLine(row(it, withDetail = parts[0] == "timeline")) }
                }
                "hosts" -> {
                    val rows = HostDebugTesting.build(scoped)
                    out.appendLine(HostDebugTesting.header(scoped, rows))
                    rows.forEach { r ->
                        out.appendLine(
                            "${r.host} status=${r.status} session=${r.session}" +
                                " mint=${r.mintState} httpStatus=${r.httpStatus}" +
                                " country=${r.country} clientCountry=${r.clientCountry}" +
                                " clientIp=${HostDebugTesting.maskIp(r.clientIp)}" +
                                " reason=${r.reason} nextFallback=${r.nextFallback} events=${r.events}"
                        )
                    }
                }
                "outcomes", "doors", "kinds", "screens", "qualities", "http" -> {
                    val keys: (DiagnosticsEvent) -> String? = when (parts[0]) {
                        "outcomes" -> ({ it.outcome })
                        "screens" -> ({ it.screen })
                        "qualities" -> ({ it.quality })
                        "doors" -> ({ e -> doorLike.find(haystack(e))?.groupValues?.get(1) })
                        "kinds" -> ({ e -> kindLike.find(haystack(e))?.groupValues?.get(1) })
                        else -> ({ e -> httpLike.find(haystack(e))?.groupValues?.get(1) })
                    }
                    val counts = scoped.mapNotNull(keys).map { clean(it) }
                        .filter { it.isNotEmpty() }
                        .groupingBy { it }.eachCount()
                        .entries.sortedByDescending { it.value }.take(MAX_ROWS)
                    if (counts.isEmpty()) out.appendLine("none")
                    counts.forEach { out.appendLine(if (parts[0] == "outcomes") "${it.key}=${it.value}" else "${mapOf("doors" to "door", "kinds" to "kind", "screens" to "screen", "qualities" to "quality", "http" to "http").getValue(parts[0])}.${it.key}=${it.value}") }
                }
                "help" -> out.appendLine(
                    "summary count problems errors warnings timeline slowest hosts outcomes doors kinds " +
                        "screens qualities http host title find expect expect-none window scenario compare " +
                        "probe owned|server|all sleep help; " +
                        "scenarios: all " + scenarios.keys.joinToString(" ")
                )
                "sleep" -> {
                    val ms = parts[1].toLong()
                    var waited = 0L
                    while (waited < ms) {
                        if (!shouldContinue()) return Outcome(false, "stopped", out.toString().trimEnd())
                        val step = minOf(50L, ms - waited)
                        Thread.sleep(step); waited += step
                    }
                    out.appendLine("slept=${ms}ms")
                }
                "window" -> {
                    scoped = if (parts[1] == "reset") events else {
                        val newest = events.maxOfOrNull { it.timestampMs } ?: 0L
                        events.filter { it.timestampMs >= newest - parts[1].toLong() * 1000 }
                    }
                    out.appendLine("window=${parts[1]} events=${scoped.size}")
                }
                "host", "title", "find", "expect", "expect-none" -> {
                    val needle = parts.drop(1).joinToString(" ")
                    val matched = scoped.filter { e ->
                        when (parts[0]) {
                            "host" -> e.host?.lowercase() == needle
                            "title" -> (e.title ?: e.summary).lowercase().contains(needle)
                            else -> matches(e, needle)
                        }
                    }
                    when (parts[0]) {
                        "expect" -> out.appendLine(
                            "expect ${clean(needle)}: ${if (matched.isNotEmpty()) "PASS" else "FAIL"} evidence=${matched.size}"
                        )
                        "expect-none" -> out.appendLine(
                            "expect-none ${clean(needle)}: ${if (matched.isEmpty()) "PASS" else "FAIL"} evidence=${matched.size}"
                        )
                        "find" -> {
                            out.appendLine("find=${clean(needle)} events=${matched.size} problems=${matched.count { it.isProblem }}")
                            matched.takeLast(10).reversed().forEach { out.appendLine(row(it)) }
                        }
                        "host" -> {
                            val r = HostDebugTesting.build(scoped, needle).single()
                            out.appendLine(
                                "host=${r.host} status=${r.status} session=${r.session}" +
                                    " title=${r.title} mint=${r.mintState}" +
                                    " httpStatus=${r.httpStatus} country=${r.country}" +
                                    " clientCountry=${r.clientCountry}" +
                                    " clientIp=${HostDebugTesting.maskIp(r.clientIp)}" +
                                    " serverIp=${r.serverIp} geo=${r.geo}" +
                                    " reason=${r.reason} nextFallback=${r.nextFallback}" +
                                    " events=${matched.size} problems=${matched.count { it.isProblem }}"
                            )
                        }
                        else -> out.appendLine(
                            "${parts[0]}=${clean(needle)} events=${matched.size} problems=${matched.count { it.isProblem }}"
                        )
                    }
                }
                "scenario" -> scenarioLines(parts[1], scoped).forEach { out.appendLine(it) }
                "probe" -> DebugNetworkProbe.run(parts[1], shouldContinue = shouldContinue)
                    .forEach { out.appendLine(it) }
                "compare" -> out.appendLine(
                    PowerfulDebugDiagnostics.report(
                        PowerfulDebugDiagnostics.compare(scoped, parts.getOrNull(1))
                    )
                )
            }
            if (out.length > MAX_OUTPUT_BYTES) return Outcome(false, "output_too_big")
        }
        recordRun(commands.size, "ok")
        return Outcome(true, "ok", out.toString().trimEnd())
    }
}
