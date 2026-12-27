package com.raddstream.app.diagnostics

/**
 * Safe diagnostics script runner (27 Dec 2026).
 *
 * The app already has a general script-run feature
 * (`data.WhitelistScriptRunner`, helper packages, whitelist APIs only).
 * What was missing: a way to run a small read-only script over the
 * diagnostics snapshot itself. This runner fills that gap with a
 * fixed command set — no arbitrary code, no network, no file access,
 * no catalog/recipe/mint call, no personal data. Input is the already
 * redacted [DiagnosticsEvent] list; output is plain counts/lines with
 * URLs and token-shaped text stripped again as a second guard.
 *
 * Commands, one per line (`#` starts a comment):
 *   summary                 totals by severity and type
 *   count [type] [severity] e.g. `count playback error`
 *   problems [n]            newest n problem lines (default 10, max 50)
 *   slowest [n]             slowest n events with a duration
 *   hosts                   event count per host name
 *   outcomes                event count per API outcome
 *   host <name>             events/problems for one host variable
 *   compare [host]          mint/player/download redacted compare
 *   title <words>           events/problems matching title text
 *   help                    list safe commands
 *   sleep <ms>              wait, max 5000, so Stop can cancel
 *
 * Caps: 4 KB script, 32 commands, 16 KB output. Anything else is
 * refused whole, never partially run.
 */
object DiagnosticsScriptRunner {
    const val MAX_SCRIPT_BYTES = 4 * 1024
    const val MAX_COMMANDS = 32
    const val MAX_OUTPUT_BYTES = 16 * 1024
    const val MAX_ROWS = 50

    data class Outcome(val ran: Boolean, val reason: String, val output: String = "")

    private val urlLike = Regex("""https?://\S+""")
    private val tokenLike = Regex("""(?i)\b(token|key|auth|secret|password|signature)=\S+""")

    private fun clean(text: String): String =
        text.replace(urlLike, "[url]").replace(tokenLike, "$1=[redacted]")
            .replace(Regex("""\s+"""), " ").trim().take(200)

    fun run(script: String, events: List<DiagnosticsEvent>, shouldContinue: () -> Boolean = { true }): Outcome {
        if (script.toByteArray(Charsets.UTF_8).size > MAX_SCRIPT_BYTES) {
            return Outcome(false, "too_big")
        }
        val commands = script.lines()
            .map { it.substringBefore('#').trim() }
            .filter { it.isNotEmpty() }
        if (commands.isEmpty()) return Outcome(false, "empty")
        if (commands.size > MAX_COMMANDS) return Outcome(false, "too_many_commands")

        val out = StringBuilder()
        for (command in commands) {
            if (!shouldContinue()) return Outcome(false, "stopped", out.toString().trimEnd())
            val parts = command.lowercase().split(Regex("""\s+"""))
            when (parts[0]) {
                "summary" -> {
                    if (parts.size != 1) return Outcome(false, "unknown_command")
                    out.appendLine("events=${events.size} problems=${events.count { it.isProblem }}")
                    DiagnosticsSeverity.values().forEach { sev ->
                        out.appendLine("severity.${sev.name.lowercase()}=${events.count { it.severity == sev }}")
                    }
                    DiagnosticsType.values().forEach { type ->
                        out.appendLine("type.${type.name.lowercase()}=${events.count { it.type == type }}")
                    }
                }
                "count" -> {
                    val type = parts.getOrNull(1)?.let { name ->
                        DiagnosticsType.values().firstOrNull { it.name.lowercase() == name }
                            ?: return Outcome(false, "unknown_command")
                    }
                    val sev = parts.getOrNull(2)?.let { name ->
                        DiagnosticsSeverity.values().firstOrNull { it.name.lowercase() == name }
                            ?: return Outcome(false, "unknown_command")
                    }
                    if (parts.size > 3) return Outcome(false, "unknown_command")
                    val n = events.count {
                        (type == null || it.type == type) &&
                            (sev == null || it.severity == sev)
                    }
                    out.appendLine("count=${n}")
                }
                "problems", "slowest" -> {
                    val n = (parts.getOrNull(1)?.toIntOrNull() ?: 10)
                        .coerceIn(1, MAX_ROWS)
                    if (parts.size > 2) return Outcome(false, "unknown_command")
                    val rows = if (parts[0] == "problems") {
                        events.filter { it.isProblem }.takeLast(n).reversed()
                    } else {
                        events.filter { it.durationMs != null }
                            .sortedByDescending { it.durationMs }.take(n)
                    }
                    rows.forEach { e ->
                        out.appendLine(
                            "${e.type.name.lowercase()} ${e.severity.name.lowercase()}" +
                                " ${e.durationMs?.let { "${it}ms " } ?: ""}${clean(e.summary)}"
                        )
                    }
                    if (rows.isEmpty()) out.appendLine("none")
                }
                "hosts", "outcomes" -> {
                    if (parts.size != 1) return Outcome(false, "unknown_command")
                    val key: (DiagnosticsEvent) -> String? =
                        if (parts[0] == "hosts") ({ it.host }) else ({ it.outcome })
                    val counts = events.mapNotNull(key).map { clean(it) }
                        .filter { it.isNotEmpty() }
                        .groupingBy { it }.eachCount()
                        .entries.sortedByDescending { it.value }.take(MAX_ROWS)
                    if (counts.isEmpty()) out.appendLine("none")
                    counts.forEach { out.appendLine("${it.key}=${it.value}") }
                }
                "help" -> {
                    if (parts.size != 1) return Outcome(false, "unknown_command")
                    out.appendLine("summary count problems slowest hosts outcomes host title compare sleep help")
                }
                "sleep" -> {
                    val ms = parts.getOrNull(1)?.toLongOrNull()
                    if (parts.size != 2 || ms == null || ms !in 0..5000) return Outcome(false, "unknown_command")
                    var waited = 0L
                    while (waited < ms) {
                        if (!shouldContinue()) return Outcome(false, "stopped", out.toString().trimEnd())
                        val step = minOf(50L, ms - waited)
                        Thread.sleep(step); waited += step
                    }
                    out.appendLine("slept=${ms}ms")
                }
                "host", "title" -> {
                    if (parts.size < 2) return Outcome(false, "unknown_command")
                    val needle = parts.drop(1).joinToString(" ")
                    val matched = events.filter { e ->
                        if (parts[0] == "host") e.host?.lowercase() == needle
                        else (e.title ?: e.summary).lowercase().contains(needle)
                    }
                    out.appendLine("${parts[0]}=${clean(needle)} events=${matched.size} problems=${matched.count { it.isProblem }}")
                }
                "compare" -> {
                    if (parts.size > 2) return Outcome(false, "unknown_command")
                    out.appendLine(PowerfulDebugDiagnostics.report(
                        PowerfulDebugDiagnostics.compare(events, parts.getOrNull(1))))
                }
                else -> return Outcome(false, "unknown_command")
            }
            if (out.length > MAX_OUTPUT_BYTES) return Outcome(false, "output_too_big")
        }
        return Outcome(true, "ok", out.toString().trimEnd())
    }
}
