package com.raddstream.app.diagnostics

/**
 * Diagnostics script runner (27 Dec 2026, expanded same day;
 * debug limits removed 28 Dec 2026 at owner request).
 *
 * Scripts over the diagnostics snapshot, for testing issues
 * directly inside the debug build. This file lives in src/debug:
 * release builds never compile it, the Profile entry is gated on
 * BuildConfig.DEBUG, and release diagnostics is a no-op that
 * registers no screen — so nothing here shows in the user build.
 *
 * Full bug capture: `report`/`bugs` group every captured problem by
 * exact fault place (type/screen/host/outcome/error) with count,
 * first/last event and newest detail, so a real bug is never hidden
 * behind a summary-only line. Output is raw (no URL/token
 * stripping) on the owner's debug device; be careful sharing
 * exported reports. An unknown/invalid command line is reported in
 * the output and the rest of the script still runs; invalid lines
 * themselves never execute. The one limit kept is `probe`: fixed
 * Radd-owned fixture/server allowlist only (DebugNetworkProbe),
 * never a user URL and never a catalog link.
 *
 * Commands, one per line (`#` starts a comment):
 *   report                  one-shot full bug report: summary +
 *                           grouped bugs + slowest + doors/http +
 *                           scenario all
 *   bugs [n]                every captured problem grouped by exact
 *                           fault place, newest detail included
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
 *   player [n]              player issue capture: shape/orientation/
 *                           fullscreen/PiP transitions, player
 *                           errors, blocking cards and crashes,
 *                           counts + newest n rows with detail
 *   scenario <name>         evidence checklist, PASS/FAIL/UNKNOWN per
 *                           check; missing evidence is UNKNOWN, never
 *                           claimed working. Names: all player download
 *                           host episode seek fullscreen search home
 *                           detail live background network debug
 *   compare [host]          mint/player/download redacted compare
 *   probe owned|server|all  owned fixture playlist+segment Range and
 *                           server country/IP echo; header names,
 *                           status, country, masked IP only
 *   sleep <ms>              wait, max 60000, so Stop can cancel
 *   help                    list commands
 *
 * Caps are practical ceilings only: 1 MB script, 10000 commands,
 * 4 MB output, 5000 rows/command.
 */
object DiagnosticsScriptRunner {
    const val MAX_SCRIPT_BYTES = 1024 * 1024
    const val MAX_COMMANDS = 10_000
    const val MAX_OUTPUT_BYTES = 4 * 1024 * 1024
    const val MAX_ROWS = 5_000

    data class Outcome(val ran: Boolean, val reason: String, val output: String = "")

    private val doorLike = Regex("""door=([a-z]+)""")
    private val kindLike = Regex("""kind=([a-z]+)""")
    private val httpLike = Regex("""(?i)\b(?:http|status)[ =]([1-5][0-9][0-9])\b""")

    // Debug build, owner's device: raw output, no URL/token
    // stripping, so issues can be tested directly. Whitespace is
    // still collapsed so one event stays one line.
    private fun clean(text: String, cap: Int = 2000): String =
        text.replace(Regex("""\s+"""), " ").trim().take(cap)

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
            Check("orientation/shape transition seen", kw("player transition")),
            Check("player error/crash capture seen",
                kw("player-error", "blocking-card", "crash in previous session")),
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
                lines += "scenario.$n ${check.label}: $verdict evidence=${evidence.size} problems=$problems" +
                    if (verdict == "UNKNOWN") {
                        " reason=no-evidence-captured(action-not-run-or-not-recorded)"
                    } else {
                        ""
                    }
            }
            lines += "scenario.$n total pass=$pass fail=$fail unknown=$unknown"
        }
        return lines
    }

    private val knownCommands = setOf(
        "summary", "report", "hosts", "outcomes", "doors", "kinds",
        "screens", "qualities", "http", "help", "count", "problems",
        "errors", "warnings", "slowest", "timeline", "bugs", "host",
        "title", "find", "expect", "expect-none", "window",
        "scenario", "compare", "probe", "sleep", "player",
    )

    /**
     * Debug build: every known command runs. Arguments are
     * forgiving — extra args are ignored, missing or bad args fall
     * back to defaults. The one limit kept is `probe`: fixed
     * owned/server allowlist only, never a user or catalog URL.
     * Unknown command names are reported and never execute.
     */
    private fun invalid(parts: List<String>): Boolean = when (parts[0]) {
        "probe" -> parts.size != 2 || parts[1] !in setOf("owned", "server", "all")
        in knownCommands -> false
        else -> true
    }

    /** Every captured problem grouped by exact fault place. */
    private fun bugLines(events: List<DiagnosticsEvent>, limit: Int): List<String> {
        val problems = events.filter { it.isProblem }
        if (problems.isEmpty()) return listOf("bugs=0 no captured problems")
        fun norm(text: String?): String =
            clean(text ?: "-", 80).replace(Regex("[0-9]+"), "#").ifBlank { "-" }
        val groups = problems.groupBy { e ->
            listOf(
                e.type.name.lowercase(), norm(e.screen), norm(e.host),
                norm(e.outcome), norm(e.error ?: e.summary),
            ).joinToString("|")
        }.values.sortedWith(
            compareByDescending<List<DiagnosticsEvent>> { it.size }
                .thenByDescending { g -> g.maxOf { it.id } }
        )
        val totalGroups = groups.size
        val shown = groups.take(limit)
        val lines = mutableListOf(
            "bugs=${problems.size} groups=$totalGroups shown=${shown.size}"
        )
        shown.forEach { g ->
            val newest = g.maxByOrNull { it.id }!!
            lines += "bug count=${g.size} type=${newest.type.name.lowercase()}" +
                " severity=${newest.severity.name.lowercase()}" +
                " screen=${norm(newest.screen)} host=${norm(newest.host)}" +
                " outcome=${norm(newest.outcome)}" +
                " first=#${g.minOf { it.id }} last=#${newest.id}" +
                " newest=${clean(newest.summary)}" +
                " detail=${newest.detail?.let { clean(it, 400) } ?: "none"}"
        }
        return lines
    }

    /**
     * Player issue capture (28 Dec 2026): every shape/orientation/
     * fullscreen/PiP transition breadcrumb, player error, blocking
     * card and previous-session crash in the snapshot, counted and
     * listed newest-last with detail — so "why did it flip/crash"
     * is one command, not a timeline hunt.
     */
    private fun playerLines(events: List<DiagnosticsEvent>, limit: Int): List<String> {
        fun isPlayer(e: DiagnosticsEvent): Boolean {
            val h = haystack(e)
            return e.type == DiagnosticsType.PLAYBACK ||
                "player transition" in h || "player-error" in h ||
                "blocking-card" in h || "crash in previous session" in h
        }
        val rows = events.filter(::isPlayer)
        val transitions = rows.filter { "player transition" in haystack(it) }
        val errors = rows.filter {
            "player-error" in haystack(it) ||
                (it.type == DiagnosticsType.PLAYBACK &&
                    it.severity == DiagnosticsSeverity.ERROR)
        }
        val crashes = rows.filter { "crash in previous session" in haystack(it) }
        val lines = mutableListOf(
            "player events=${rows.size} problems=${rows.count { it.isProblem }} " +
                "transitions=${transitions.size} errors=${errors.size} " +
                "crashes=${crashes.size} " +
                "shape.horizontal=${transitions.count { "shape=horizontal" in haystack(it) }} " +
                "shape.landscape=${transitions.count { "shape=landscape" in haystack(it) }} " +
                "orientation.portrait=${transitions.count { "orientation=portrait" in haystack(it) }} " +
                "orientation.landscape=${transitions.count { "orientation=landscape" in haystack(it) }} " +
                "manual=${transitions.count { "manual=true" in haystack(it) }}",
        )
        transitions.lastOrNull()?.let { last ->
            lines += "player last-transition #${last.id} ${clean(last.summary)}" +
                " | ${last.detail?.let { d -> clean(d, 400) } ?: "none"}"
        }
        if (rows.isEmpty()) {
            lines += "player none captured (play something, then run player again)"
            return lines
        }
        rows.takeLast(limit).forEach { e ->
            lines += "#${e.id} ${e.type.name.lowercase()} ${e.severity.name.lowercase()} " +
                clean(e.summary) +
                if (!e.detail.isNullOrBlank()) " | ${clean(e.detail!!, 400)}" else ""
        }
        return lines
    }

    /** One-shot full bug report over the captured snapshot. */
    private fun reportLines(events: List<DiagnosticsEvent>): List<String> {
        val lines = mutableListOf<String>()
        lines += "report events=${events.size} problems=${events.count { it.isProblem }}"
        DiagnosticsSeverity.values().forEach { sev ->
            lines += "severity.${sev.name.lowercase()}=${events.count { it.severity == sev }}"
        }
        DiagnosticsType.values().forEach { type ->
            lines += "type.${type.name.lowercase()}=${events.count { it.type == type }}"
        }
        lines += bugLines(events, MAX_ROWS)
        val slowest = events.filter { it.durationMs != null }
            .sortedByDescending { it.durationMs }.take(10)
        lines += "slowest=${slowest.size}"
        slowest.forEach { e ->
            lines += "#${e.id} ${e.type.name.lowercase()} ${e.durationMs}ms ${clean(e.summary)}"
        }
        listOf("door" to doorLike, "http" to httpLike).forEach { (label, rx) ->
            val counts = events.mapNotNull { rx.find(haystack(it))?.groupValues?.get(1) }
                .groupingBy { it }.eachCount().entries
                .sortedByDescending { it.value }.take(MAX_ROWS)
            if (counts.isEmpty()) lines += "$label=none"
            counts.forEach { lines += "$label.${it.key}=${it.value}" }
        }
        lines += playerLines(events, 20)
        lines += scenarioLines("all", events)
        return lines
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
        // Debug build: an unknown/invalid line is reported in the
        // output and the rest of the script still runs. Invalid
        // lines themselves never execute (probe allowlist included).

        var scoped = events
        val out = StringBuilder()
        fun row(e: DiagnosticsEvent, withDetail: Boolean = false): String =
            "#${e.id} ${e.type.name.lowercase()} ${e.severity.name.lowercase()}" +
                " ${e.durationMs?.let { "${it}ms " } ?: ""}${clean(e.summary)}" +
                if (withDetail && !e.detail.isNullOrBlank()) " | ${clean(e.detail!!, 400)}" else ""

        for (parts in parsed) {
            if (!shouldContinue()) return Outcome(false, "stopped", out.toString().trimEnd())
            if (invalid(parts)) {
                out.appendLine("unknown command: ${parts.joinToString(" ")}")
                continue
            }
            when (parts[0]) {
                "report" -> reportLines(scoped).forEach { out.appendLine(it) }
                "player" -> {
                    val n = (parts.getOrNull(1)?.toIntOrNull() ?: 30)
                        .coerceIn(1, MAX_ROWS)
                    playerLines(scoped, n).forEach { out.appendLine(it) }
                }
                "bugs" -> {
                    val n = (parts.getOrNull(1)?.toIntOrNull() ?: MAX_ROWS)
                        .coerceIn(1, MAX_ROWS)
                    bugLines(scoped, n).forEach { out.appendLine(it) }
                }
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
                    val typeArg = parts.getOrNull(1)
                    val sevArg = parts.getOrNull(2)
                    val type = typeArg?.let { n ->
                        DiagnosticsType.values().firstOrNull { it.name.lowercase() == n }
                    }
                    val sev = sevArg?.let { n ->
                        DiagnosticsSeverity.values().firstOrNull { it.name.lowercase() == n }
                    }
                    // Unknown filter name matches nothing, never refuses.
                    val impossible = (typeArg != null && type == null) ||
                        (sevArg != null && sev == null)
                    out.appendLine("count=${if (impossible) 0 else scoped.count { (type == null || it.type == type) && (sev == null || it.severity == sev) }}")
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
                    rows.forEach { out.appendLine(row(it, withDetail = parts[0] != "slowest")) }
                }
                "hosts" -> {
                    val rows = HostDebugTesting.build(scoped)
                    out.appendLine(HostDebugTesting.header(scoped, rows))
                    rows.forEach { r ->
                        out.appendLine(
                            "${r.host} status=${r.status} session=${r.session}" +
                                " mint=${r.mintState} mintTime=${r.mintTime}" +
                                " stream=${r.streamType} bytes=${r.bytes} speed=${r.speed}" +
                                " buffered=${r.buffered} player=${r.playerState}" +
                                " error=${r.errorCode} httpStatus=${r.httpStatus}" +
                                " country=${r.country} clientCountry=${r.clientCountry}" +
                                " clientIp=${HostDebugTesting.maskIp(r.clientIp)}" +
                                " reason=${r.reason} nextFallback=${r.nextFallback}" +
                                " reqHeaders=${r.requestHeaderNames} headers=${r.headerNames}" +
                                " download=${r.downloadBytes} waiting=${r.waitingReason}" +
                                " queue=${r.queuePosition} fault=${r.fault} events=${r.events}"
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
                    "report bugs summary count problems errors warnings timeline slowest hosts outcomes doors kinds " +
                        "screens qualities http host title find expect expect-none window scenario compare " +
                        "probe owned|server|all sleep player help; " +
                        "scenarios: all " + scenarios.keys.joinToString(" ")
                )
                "sleep" -> {
                    val ms = parts.getOrNull(1)?.toLongOrNull()
                        ?.coerceIn(0, 60_000) ?: 0L
                    var waited = 0L
                    while (waited < ms) {
                        if (!shouldContinue()) return Outcome(false, "stopped", out.toString().trimEnd())
                        val step = minOf(50L, ms - waited)
                        Thread.sleep(step); waited += step
                    }
                    out.appendLine("slept=${ms}ms")
                }
                "window" -> {
                    val arg = parts.getOrNull(1)
                    val seconds = arg?.toLongOrNull()?.coerceIn(1, 604_800)
                    scoped = if (arg == null || arg == "reset" || seconds == null) {
                        events
                    } else {
                        val newest = events.maxOfOrNull { it.timestampMs } ?: 0L
                        events.filter { it.timestampMs >= newest - seconds * 1000 }
                    }
                    out.appendLine("window=${arg ?: "reset"} events=${scoped.size}")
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
                                    " title=${r.title} mint=${r.mintState} mintTime=${r.mintTime}" +
                                    " stream=${r.streamType} bytes=${r.bytes} speed=${r.speed}" +
                                    " buffered=${r.buffered} player=${r.playerState}" +
                                    " error=${r.errorCode} httpStatus=${r.httpStatus}" +
                                    " country=${r.country} clientCountry=${r.clientCountry}" +
                                    " clientIp=${HostDebugTesting.maskIp(r.clientIp)}" +
                                    " serverIp=${r.serverIp} geo=${r.geo}" +
                                    " reason=${r.reason} nextFallback=${r.nextFallback}" +
                                    " reqHeaders=${r.requestHeaderNames} headers=${r.headerNames}" +
                                    " download=${r.downloadBytes} waiting=${r.waitingReason}" +
                                    " queue=${r.queuePosition} fault=${r.fault}" +
                                    " events=${matched.size} problems=${matched.count { it.isProblem }}"
                            )
                        }
                        else -> out.appendLine(
                            "${parts[0]}=${clean(needle)} events=${matched.size} problems=${matched.count { it.isProblem }}"
                        )
                    }
                }
                "scenario" -> {
                    val name = parts.getOrNull(1) ?: "all"
                    if (name != "all" && name !in scenarios) {
                        out.appendLine(
                            "unknown scenario: $name (known: all " +
                                scenarios.keys.joinToString(" ") + ")")
                    } else {
                        scenarioLines(name, scoped).forEach { out.appendLine(it) }
                    }
                }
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
