package com.raddstream.app.data

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Panel script architecture + safety caps (owner rules 23 Dec 2026:
 * scripts never heavy/slow the phone).
 *
 * Safe Rules DSL runs today (whitelist actions only, interpreted in
 * PanelKnobs.designTokens). Helper Python/JS scripts run through
 * [WhitelistScriptRunner] below: a zero-dependency interpreter for
 * the whitelist subset of both languages (full Python/JS engines
 * are not bundled; exact size tradeoff in
 * docs/script-helper-safety.md). [JsScriptEngine] is the UI-token
 * path only and returns last-good tokens. A broken/slow/oversize
 * script never crashes and never changes the UI: it is killed and
 * rolled back by version.
 *
 * Hard caps, enforced in [ScriptSafety] before any engine runs:
 * 64 KB script, 50 ms UI-script timeout, 8 MB memory cap (declared to
 * a future engine; today bounded by script+output caps), 16 KB output,
 * 32 actions, one task at a time, daily task/time/data budget.
 * Helper itself is simple on/off, default OFF (see HelperConditions).
 * Counters report size/time/result only, never personal data.
 */
object ScriptSafety {
    const val MAX_SCRIPT_BYTES = 64 * 1024
    const val TIMEOUT_MS = 50L
    const val MEMORY_CAP_BYTES = 8L * 1024 * 1024
    const val MAX_OUTPUT_BYTES = 16 * 1024
    const val MAX_ACTIONS = 32
    const val DEFAULT_DAILY_TASK_BUDGET = 50
    const val DEFAULT_DAILY_TIME_BUDGET_MS = 5_000L
    const val DEFAULT_DAILY_DATA_BUDGET_MB = 5
    /** Rough per-probe data estimate used only to cap batch count. */
    const val ESTIMATED_KB_PER_HELPER_TASK = 64

    /** The only 11 APIs a script may ever call. Anything else refused. */
    val WHITELIST_APIS = setOf(
        "showBanner", "showToast", "hideSection", "showSection",
        "setSectionOrder", "setThemeColor", "openScreen",
        "getTime", "getLanguage", "getUserType", "requestHelperTask",
    )

    enum class Reject { TOO_BIG, UNKNOWN_API, TOO_MANY_ACTIONS, KILLED, TEST_MODE, BUSY, BUDGET }

    /** Null = allowed to run. Pure; size is UTF-8 bytes, not chars. */
    fun validate(
        script: String,
        apisUsed: Collection<String> = emptyList(),
        actionCount: Int = 0,
        killedVersion: Int = -1,
        scriptVersion: Int = 0,
        testMode: Boolean = false,
    ): Reject? = when {
        // Char count first: UTF-8 bytes are never fewer than chars,
        // so an oversize script is refused without copying it.
        script.length > MAX_SCRIPT_BYTES -> Reject.TOO_BIG
        script.toByteArray(Charsets.UTF_8).size > MAX_SCRIPT_BYTES -> Reject.TOO_BIG
        apisUsed.size > MAX_ACTIONS -> Reject.TOO_MANY_ACTIONS
        apisUsed.any { it.length > 64 || it !in WHITELIST_APIS } -> Reject.UNKNOWN_API
        actionCount < 0 || actionCount > MAX_ACTIONS -> Reject.TOO_MANY_ACTIONS
        scriptVersion in 1..killedVersion -> Reject.KILLED
        testMode -> Reject.TEST_MODE
        else -> null
    }

    fun outputAllowed(outputBytes: Int): Boolean = outputBytes in 0..MAX_OUTPUT_BYTES

    /** Daily budget: tasks AND total run time AND data must all fit. */
    fun withinDailyBudget(
        tasksToday: Int, runMsToday: Long, dataMbToday: Int,
        taskBudget: Int = DEFAULT_DAILY_TASK_BUDGET,
        timeBudgetMs: Long = DEFAULT_DAILY_TIME_BUDGET_MS,
        dataBudgetMb: Int = DEFAULT_DAILY_DATA_BUDGET_MB,
    ): Boolean =
        taskBudget > 0 && tasksToday < taskBudget &&
            runMsToday < timeBudgetMs && dataMbToday < dataBudgetMb

    /** Effective helper daily cap: panel cap, probe cap and data cap. */
    fun helperDailyCap(panelCap: Int, probeCap: Int, dataMbDay: Int): Int {
        val byData = if (dataMbDay <= 0) 0L
            else (dataMbDay.toLong() * 1024L) / ESTIMATED_KB_PER_HELPER_TASK
        return minOf(panelCap.toLong(), probeCap.toLong(), byData)
            .coerceIn(0L, DEFAULT_DAILY_TASK_BUDGET.toLong() * 20L).toInt()
    }
}

/** One script/helper task at a time, process-wide. */
object ScriptTaskGate {
    private val running = AtomicBoolean(false)
    fun tryAcquire(): Boolean = running.compareAndSet(false, true)
    fun release() { running.set(false) }
    fun isRunning(): Boolean = running.get()
}

enum class HelperPause {
    DISABLED, NO_CONSENT, NOT_SCHEDULED, BUDGET, BUSY,
}

/**
 * Helper is SIMPLE on/off (owner correction 05:11 PKT): default OFF,
 * admin master switch + schedule (weekly/monthly via probe frequency),
 * user consent visible and off anytime, works on Wi-Fi and mobile
 * data, no Wi-Fi/battery/charging/pause gates, no personal data.
 * Harmful scripts are refused by [ScriptSafety.validate] whitelist.
 */
data class HelperConditions(
    val panelEnabled: Boolean = false,
    val userConsented: Boolean = false,
    val scheduleDue: Boolean = true,
    val tasksToday: Int = 0,
    val dailyCap: Int = ScriptSafety.DEFAULT_DAILY_TASK_BUDGET,
    val anotherTaskRunning: Boolean = false,
)

/** Null = helper may run. */
fun helperPauseReason(c: HelperConditions): HelperPause? = when {
    !c.panelEnabled -> HelperPause.DISABLED
    !c.userConsented -> HelperPause.NO_CONSENT
    c.anotherTaskRunning -> HelperPause.BUSY
    !c.scheduleDue -> HelperPause.NOT_SCHEDULED
    c.dailyCap <= 0 || c.tasksToday >= c.dailyCap -> HelperPause.BUDGET
    else -> null
}

enum class ScriptResult { OK, SLOW, TIMEOUT, CRASH, REJECTED, ROLLED_BACK }

/**
 * Counters reported to the panel: size/time/result only, never script
 * text or user data. Any crash/timeout kills that script version
 * (auto rollback to last-good tokens); slow runs count toward kill.
 */
data class ScriptCounters(
    val runs: Int = 0,
    val ok: Int = 0,
    val slow: Int = 0,
    val crashes: Int = 0,
    val totalRunMs: Long = 0,
    val maxScriptBytes: Int = 0,
    val killedVersion: Int = -1,
    val lastResult: ScriptResult? = null,
) {
    fun record(
        scriptVersion: Int, scriptBytes: Int, runMs: Long,
        crashed: Boolean = false,
    ): ScriptCounters {
        val result = when {
            crashed -> ScriptResult.CRASH
            runMs > ScriptSafety.TIMEOUT_MS -> ScriptResult.TIMEOUT
            runMs > ScriptSafety.TIMEOUT_MS / 2 -> ScriptResult.SLOW
            else -> ScriptResult.OK
        }
        val kill = result == ScriptResult.CRASH ||
            result == ScriptResult.TIMEOUT ||
            (result == ScriptResult.SLOW && slow + 1 >= 3)
        return copy(
            runs = runs + 1,
            ok = ok + if (result == ScriptResult.OK) 1 else 0,
            slow = slow + if (result == ScriptResult.SLOW) 1 else 0,
            crashes = crashes + if (crashed) 1 else 0,
            totalRunMs = totalRunMs + runMs.coerceIn(0L, 60_000L),
            maxScriptBytes = maxOf(maxScriptBytes, scriptBytes),
            killedVersion = if (kill) maxOf(killedVersion, scriptVersion)
                else killedVersion,
            lastResult = if (kill) ScriptResult.ROLLED_BACK else result,
        )
    }

    /** Panel report payload: numbers + result word only. */
    fun report(): Map<String, String> = mapOf(
        "runs" to runs.toString(),
        "ok" to ok.toString(),
        "slow" to slow.toString(),
        "crashes" to crashes.toString(),
        "total_ms" to totalRunMs.toString(),
        "max_bytes" to maxScriptBytes.toString(),
        "killed_version" to killedVersion.toString(),
        "result" to (lastResult?.name?.lowercase() ?: "none"),
    )
}

data class ScriptRequest(
    val script: String = "",
    val version: Int = 0,
    val testMode: Boolean = false,
    val killSwitch: Boolean = false,
    val apisUsed: List<String> = emptyList(),
    val actionCount: Int = 0,
)

interface ScriptEngine {
    fun apply(tokens: AppDesignTokens, scriptVersion: Int): AppDesignTokens =
        apply(tokens, ScriptRequest(version = scriptVersion))

    /** Default: validate caps, then last-good tokens win. */
    fun apply(tokens: AppDesignTokens, request: ScriptRequest): AppDesignTokens {
        if (request.killSwitch) return tokens
        if (ScriptSafety.validate(
                request.script, request.apisUsed, request.actionCount,
                scriptVersion = request.version, testMode = request.testMode,
            ) != null
        ) return tokens
        if (!ScriptTaskGate.tryAcquire()) return tokens
        return try {
            runCatching { run(tokens, request) }.getOrDefault(tokens)
        } finally {
            ScriptTaskGate.release()
        }
    }

    fun run(tokens: AppDesignTokens, request: ScriptRequest): AppDesignTokens =
        tokens
}

object SafeRulesScriptEngine : ScriptEngine {
    override fun run(tokens: AppDesignTokens, request: ScriptRequest) = tokens
}

object JsScriptEngine : ScriptEngine {
    /** No engine bundled: validated, then ignored; last good wins. */
    override fun run(tokens: AppDesignTokens, request: ScriptRequest) = tokens
}

// ── Whitelist script runner: Python + JavaScript subsets (Lane 4) ────
//
// Owner-written catalog/title scripts only. Full Python (Chaquopy,
// ~15-30 MB/ABI) and full JS (QuickJS AAR 1,505,720 B, unmaintained
// since 2021, no interrupt/memory API) are NOT bundled: see
// docs/script-helper-safety.md for the exact tradeoff. Instead this
// zero-dependency interpreter runs the safe subset both languages
// share: sequential statements, assignment, literals, variables,
// map access, if/else, return, and helper.* whitelist calls only.
// Anything else (imports, loops, eval, network, files, unknown API)
// is refused before any host call. Step cap + deadline + size cap
// mean a script can never slow the phone; one task at a time.

/** The only APIs a helper script may call. No personal data exists here. */
val HELPER_SCRIPT_APIS = setOf(
    "check_assigned_link", "fetch_metadata", "fetch_subtitle",
    "refresh_cache", "report_result",
)

enum class ScriptLang { PYTHON, JS }

/** Panel-published script package, as delivered in remote config. */
data class ScriptPackage(
    val name: String = "",
    val lang: ScriptLang = ScriptLang.PYTHON,
    val version: Int = 0,
    val source: String = "",
    val sha256: String = "",
    val mode: String = "test", // test | published
    val masterEnabled: Boolean = false, // admin master, default OFF
    val killSwitch: Boolean = false,
    val schedule: String = "manual", // manual|weekly|monthly|rare
    val sizeCapBytes: Int = ScriptSafety.MAX_SCRIPT_BYTES,
    val timeoutMs: Long = 5_000L,
    val killedVersion: Int = -1,
)

data class ScriptRunOutcome(
    val ran: Boolean,
    val reason: String, // ok|master_off|kill_switch|user_off|test_owner_only|not_scheduled|too_big|harmful|hash_mismatch|timeout|crash|busy|killed_version
    val result: Any? = null,
    val reported: Any? = null,
    val steps: Int = 0,
    val runMs: Long = 0,
    val apisUsed: List<String> = emptyList(),
)

/** Host side: app supplies catalog-only work. No personal data. */
interface HelperHostApi {
    fun call(api: String, args: List<Any?>): Any?
}

/** Schedule gate: rare/monthly = 30d, weekly = 7d, manual = once. */
fun scriptScheduleDue(schedule: String, lastRunMs: Long, nowMs: Long): Boolean {
    if (lastRunMs <= 0L) return true
    val window = when (schedule.lowercase()) {
        "weekly" -> 7L * 24 * 3600 * 1000
        "monthly", "rare" -> 30L * 24 * 3600 * 1000
        else -> return false // manual: new version resets lastRun
    }
    return nowMs - lastRunMs >= window
}

/**
 * Premium hours: helper reward only for ACCEPTED work (quorum/server
 * accepted tasks reach the panel threshold). Premium-for-all is a
 * separate switch: when ON everyone is premium regardless of helper.
 */
fun helperPremiumHours(
    acceptedTasks: Int, requiredTasks: Int, hoursPerDay: Int,
    rewardEnabled: Boolean, premiumForAll: Boolean,
): Int = when {
    premiumForAll -> 24
    !rewardEnabled -> 0
    requiredTasks <= 0 || acceptedTasks < requiredTasks -> 0
    else -> hoursPerDay.coerceIn(0, 24)
}

object WhitelistScriptRunner {
    const val MAX_STEPS = 200
    /** Expression nesting cap: recursion can never stack-overflow. */
    const val MAX_EXPR_DEPTH = 32
    /** One script value (string) cap: concat doubling cannot OOM. */
    const val MAX_VALUE_CHARS = ScriptSafety.MAX_OUTPUT_BYTES
    const val MAX_VARS = 64
    const val MAX_ARGS = 16
    const val MAX_HOST_CALLS = 32
    private val banned = Regex(
        """\b(import|from|while|for|eval|exec|open|fetch|XMLHttpRequest|require|process|document|window|localStorage|sessionStorage|WebSocket|navigator|location|indexedDB|constructor|prototype|__\w+__|os|sys|subprocess|socket|globals|locals|getattr|setattr|Function|importScripts)\b"""
    )
    private val helperCall = Regex("""helper\.([A-Za-z_][A-Za-z0-9_]*)\s*\(""")

    /** Harmful/unknown check. Null = clean. Pure, no host access. */
    fun refuseReason(source: String): String? {
        if (source.length > ScriptSafety.MAX_SCRIPT_BYTES) return "harmful"
        // Strip string literals first so words inside text are fine.
        val noStrings = source.replace(Regex("""'[^']*'|"[^"]*""""), "''")
        if (banned.containsMatchIn(noStrings)) return "harmful"
        val apis = helperCall.findAll(noStrings).map { it.groupValues[1] }.toList()
        if (apis.any { it !in HELPER_SCRIPT_APIS }) return "harmful"
        if (apis.isEmpty()) return "harmful"
        // Any other call shape (name(...) not helper.*) is refused.
        val otherCalls = Regex("""(?<![\w.])([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
            .findAll(noStrings).map { it.groupValues[1] }
            .filter { it !in setOf("if", "helper") }
        if (otherCalls.any()) return "harmful"
        return null
    }

    fun sha256Hex(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * Run one package. Default OFF = zero device access: master off,
     * kill switch, user off (published), non-owner test device, or
     * schedule not due all return before any host call. Works on
     * Wi-Fi and mobile data; no battery/Wi-Fi checks anywhere.
     */
    fun run(
        pkg: ScriptPackage,
        userOn: Boolean,
        isOwnerTestDevice: Boolean,
        lastRunMs: Long,
        nowMs: Long,
        host: HelperHostApi,
    ): ScriptRunOutcome {
        fun no(reason: String) = ScriptRunOutcome(false, reason)
        if (!pkg.masterEnabled) return no("master_off")
        if (pkg.killSwitch) return no("kill_switch")
        if (pkg.version in 1..pkg.killedVersion) return no("killed_version")
        if (pkg.mode == "test" && !isOwnerTestDevice) {
            return no("test_owner_only")
        }
        if (!userOn) return no("user_off") // user ON always, test too
        if (!scriptScheduleDue(pkg.schedule, lastRunMs, nowMs)) {
            return no("not_scheduled")
        }
        val size = pkg.source.toByteArray(Charsets.UTF_8).size
        if (size == 0 || size > minOf(pkg.sizeCapBytes, ScriptSafety.MAX_SCRIPT_BYTES)) {
            return no("too_big")
        }
        if (pkg.sha256.isNotEmpty() && pkg.sha256.lowercase() != sha256Hex(pkg.source)) {
            return no("hash_mismatch")
        }
        refuseReason(pkg.source)?.let { return no(it) }
        if (!ScriptTaskGate.tryAcquire()) return no("busy")
        val start = System.nanoTime()
        val deadlineMs = pkg.timeoutMs.coerceIn(100L, 10_000L)
        var steps = 0
        val apisUsed = mutableListOf<String>()
        var reported: Any? = null
        try {
            val vars = mutableMapOf<String, Any?>()
            var result: Any? = null
            // Block stack: each entry = parent active && branch taken.
            val blocks = ArrayDeque<Pair<Boolean, Boolean>>()
            fun active() = blocks.all { it.first }
            for (raw in statements(pkg.source)) {
                if (++steps > MAX_STEPS) return no("harmful")
                if ((System.nanoTime() - start) / 1_000_000 > deadlineMs) {
                    return ScriptRunOutcome(false, "timeout", steps = steps)
                }
                val line = raw.trim()
                if (line.isEmpty() || line == "{" ) continue
                if (line == "}") { if (blocks.isNotEmpty()) blocks.removeLast(); continue }
                if (line.startsWith("else")) {
                    val top = blocks.removeLastOrNull() ?: return no("harmful")
                    blocks.addLast((!top.second) to true); continue
                }
                val ifMatch = Regex("""^if\s*\(?(.+?)\)?\s*[:{]?$""")
                    .matchEntire(line)
                if (line.startsWith("if ") || line.startsWith("if(")) {
                    val cond = ifMatch?.groupValues?.get(1)?.trim()
                        ?: return no("harmful")
                    val parent = active()
                    val taken = parent && truthy(evalExpr(cond, vars, host, apisUsed) { reported = it })
                    blocks.addLast(taken to taken); continue
                }
                if (!active()) continue
                when {
                    line.startsWith("return ") || line == "return" -> {
                        result = if (line == "return") null else
                            evalExpr(line.removePrefix("return ").trim(), vars, host, apisUsed) { reported = it }
                        break
                    }
                    "=" in line && !line.contains("==") -> {
                        val name = line.substringBefore("=").trim()
                            .removePrefix("const ").removePrefix("let ")
                            .removePrefix("var ").trim()
                        if (!Regex("""[A-Za-z_][A-Za-z0-9_]*""").matches(name)) {
                            return no("harmful")
                        }
                        if (name !in vars && vars.size >= MAX_VARS) return no("harmful")
                        val value = evalExpr(
                            line.substringAfter("=").trim(), vars, host, apisUsed,
                        ) { reported = it }
                        if (value is String && value.length > MAX_VALUE_CHARS) {
                            return no("harmful")
                        }
                        vars[name] = value
                    }
                    else -> result = evalExpr(line, vars, host, apisUsed) { reported = it }
                }
            }
            val runMs = (System.nanoTime() - start) / 1_000_000
            if (runMs > deadlineMs) return ScriptRunOutcome(false, "timeout", steps = steps, runMs = runMs)
            return ScriptRunOutcome(true, "ok", result, reported, steps, runMs, apisUsed)
        } catch (e: IllegalArgumentException) {
            return ScriptRunOutcome(false, "harmful", steps = steps, apisUsed = apisUsed)
        } catch (_: StackOverflowError) {
            return ScriptRunOutcome(false, "harmful", steps = steps, apisUsed = apisUsed)
        } catch (e: Exception) {
            return ScriptRunOutcome(false, "crash", steps = steps, apisUsed = apisUsed)
        } finally {
            ScriptTaskGate.release()
        }
    }

    private fun statements(source: String): List<String> {
        val out = mutableListOf<String>()
        if (source.length > ScriptSafety.MAX_SCRIPT_BYTES) return out
        val indents = ArrayDeque<Int>()
        for (rawLine in source.lines()) {
            // Python blocks: dedent closes the if/else block.
            val indent = rawLine.takeWhile { it == ' ' || it == '\t' }.length
            if (rawLine.isNotBlank()) {
                while (indents.isNotEmpty() && indent < indents.last() &&
                    !rawLine.trim().startsWith("else")) {
                    indents.removeLast(); out += "}"
                }
                if (rawLine.trim().startsWith("if ") ||
                    rawLine.trim().startsWith("if(")) indents.addLast(indent + 1)
            }
            var line = rawLine
            // Drop comments outside strings (simple scan).
            var inS = false; var inD = false; var cut = line.length
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (c == '\'' && !inD) inS = !inS
                if (c == '"' && !inS) inD = !inD
                if (!inS && !inD && (c == '#' ||
                        (c == '/' && i + 1 < line.length && line[i + 1] == '/'))) {
                    cut = i; break
                }
                i++
            }
            line = line.substring(0, cut)
            // Python indent blocks: dedent marker handled by if/else
            // stack only for explicit blocks; sequential subset keeps
            // indented lines as normal statements when active.
            for (part in line.split(";")) {
                val s = part.trim().removeSuffix("{").trim()
                    .let { if (part.trim().endsWith("{") && it.isNotEmpty()) "$it {" else it }
                if (s.isNotEmpty()) out += s
            }
            if (rawLine.trim() == "}") out += "}"
            if (out.size > MAX_STEPS * 4) break
        }
        return out
    }

    private fun truthy(v: Any?): Boolean = when (v) {
        null -> false; is Boolean -> v; is Number -> v.toDouble() != 0.0
        is String -> v.isNotEmpty() && v != "false"
        is Map<*, *> -> v["ok"]?.let { truthy(it) } ?: v.isNotEmpty()
        else -> true
    }

    private fun evalExpr(
        exprIn: String, vars: Map<String, Any?>, host: HelperHostApi,
        apisUsed: MutableList<String>, onReport: (Any?) -> Unit,
        depth: Int = 0,
    ): Any? {
        if (depth > MAX_EXPR_DEPTH || exprIn.length > ScriptSafety.MAX_SCRIPT_BYTES) {
            throw IllegalArgumentException("expr over cap")
        }
        var expr = exprIn.trim()
        if (expr.startsWith("await ")) expr = expr.removePrefix("await ").trim()
        if (expr.startsWith("not ") || expr.startsWith("!")) {
            return !truthy(evalExpr(expr.removePrefix("not ").removePrefix("!").trim(), vars, host, apisUsed, onReport, depth + 1))
        }
        // Comparisons (if conditions).
        for (op in listOf("==", "!=", ">=", "<=", ">", "<")) {
            val idx = topLevelIndex(expr, op)
            if (idx > 0) {
                val l = evalExpr(expr.substring(0, idx), vars, host, apisUsed, onReport, depth + 1)
                val r = evalExpr(expr.substring(idx + op.length), vars, host, apisUsed, onReport, depth + 1)
                return when (op) {
                    "==" -> looseEq(l, r); "!=" -> !looseEq(l, r)
                    ">=" -> num(l) >= num(r); "<=" -> num(l) <= num(r)
                    ">" -> num(l) > num(r); else -> num(l) < num(r)
                }
            }
        }
        // String/number concat with top-level +.
        val plus = topLevelIndex(expr, "+")
        if (plus > 0) {
            val l = evalExpr(expr.substring(0, plus), vars, host, apisUsed, onReport, depth + 1)
            val r = evalExpr(expr.substring(plus + 1), vars, host, apisUsed, onReport, depth + 1)
            if (l is Number && r is Number) return l.toDouble() + r.toDouble()
            val joined = "${l ?: ""}${r ?: ""}"
            if (joined.length > MAX_VALUE_CHARS) throw IllegalArgumentException("value over cap")
            return joined
        }
        // helper.api(args)
        val call = Regex("""^helper\.([A-Za-z_][A-Za-z0-9_]*)\((.*)\)$""", RegexOption.DOT_MATCHES_ALL)
            .matchEntire(expr)
        if (call != null) {
            val api = call.groupValues[1]
            if (api !in HELPER_SCRIPT_APIS) throw IllegalArgumentException(api)
            val argText = call.groupValues[2].trim()
            val args = if (argText.isEmpty()) emptyList() else
                splitArgs(argText).also { if (it.size > MAX_ARGS) throw IllegalArgumentException("args") }.map { evalExpr(it, vars, host, apisUsed, onReport, depth + 1) }
            if (apisUsed.size >= MAX_HOST_CALLS) throw IllegalArgumentException("host calls")
            apisUsed += api
            val out = host.call(api, args)
            if (out is String && out.length > MAX_VALUE_CHARS) {
                throw IllegalArgumentException("host value over cap")
            }
            if (out is Collection<*> && out.size > 256) {
                throw IllegalArgumentException("host value over cap")
            }
            if (out is Map<*, *> && out.size > 256) {
                throw IllegalArgumentException("host value over cap")
            }
            if (api == "report_result") onReport(args.firstOrNull() ?: out)
            return out
        }
        // Literals.
        if ((expr.startsWith("'") && expr.endsWith("'")) ||
            (expr.startsWith("\"") && expr.endsWith("\""))) {
            return expr.substring(1, expr.length - 1)
        }
        when (expr) {
            "true", "True" -> return true
            "false", "False" -> return false
            "null", "None", "undefined" -> return null
        }
        expr.toLongOrNull()?.let { return it }
        expr.toDoubleOrNull()?.let { return it }
        // var.key / var["key"]
        val mapAccess = Regex("""^([A-Za-z_][A-Za-z0-9_]*)(?:\.([A-Za-z_][A-Za-z0-9_]*)|\[\s*['"]([^'"]+)['"]\s*\])$""")
            .matchEntire(expr)
        if (mapAccess != null) {
            val base = vars[mapAccess.groupValues[1]]
                ?: throw IllegalArgumentException(expr)
            val key = mapAccess.groupValues[2].ifEmpty { mapAccess.groupValues[3] }
            return (base as? Map<*, *>)?.get(key)
        }
        if (Regex("""[A-Za-z_][A-Za-z0-9_]*""").matches(expr)) {
            if (expr !in vars) throw IllegalArgumentException(expr)
            return vars[expr]
        }
        throw IllegalArgumentException(expr)
    }

    private fun looseEq(l: Any?, r: Any?): Boolean =
        if (l is Number && r is Number) l.toDouble() == r.toDouble()
        else l?.toString() == r?.toString()

    private fun num(v: Any?): Double = (v as? Number)?.toDouble()
        ?: v?.toString()?.toDoubleOrNull() ?: 0.0

    private fun topLevelIndex(expr: String, op: String): Int {
        var depth = 0; var inS = false; var inD = false
        var i = 0
        while (i <= expr.length - op.length) {
            val c = expr[i]
            if (c == '\'' && !inD) inS = !inS
            if (c == '"' && !inS) inD = !inD
            if (!inS && !inD) {
                if (c == '(' || c == '[') depth++
                if (c == ')' || c == ']') depth--
                if (depth == 0 && expr.startsWith(op, i)) return i
            }
            i++
        }
        return -1
    }

    private fun splitArgs(text: String): List<String> {
        val out = mutableListOf<String>(); var depth = 0
        var inS = false; var inD = false; var start = 0
        for (i in text.indices) {
            val c = text[i]
            if (c == '\'' && !inD) inS = !inS
            if (c == '"' && !inS) inD = !inD
            if (!inS && !inD) {
                if (c == '(' || c == '[') depth++
                if (c == ')' || c == ']') depth--
                if (c == ',' && depth == 0) { out += text.substring(start, i); start = i + 1 }
            }
        }
        out += text.substring(start)
        return out.map { it.trim() }.filter { it.isNotEmpty() }
    }
}

/** Build a package from the remote-config helper block (decoded map).
 *  Master OFF / no script in config = null = zero device access. */
fun scriptPackageFromConfig(helper: Map<String, Any?>?): ScriptPackage? {
    if (helper == null) return null
    val master = helper["master_enabled"] == true || helper["enabled"] == true
    val kill = helper["kill_switch"] == true
    if (!master || kill) return null
    val script = helper["script"] as? Map<*, *> ?: return null
    fun str(k: String) = script[k]?.toString() ?: ""
    fun num(k: String, d: Long) = (script[k] as? Number)?.toLong() ?: d
    val source = str("source")
    if (source.isEmpty() || source.length > ScriptSafety.MAX_SCRIPT_BYTES) return null
    return ScriptPackage(
        name = str("name").take(128),
        lang = if (str("lang") == "js") ScriptLang.JS else ScriptLang.PYTHON,
        version = num("version", 0).toInt(),
        source = source, sha256 = str("sha256").take(128),
        mode = str("mode").ifEmpty { "published" },
        masterEnabled = true, killSwitch = false,
        schedule = (helper["schedule"]?.toString() ?: "manual").take(32),
        sizeCapBytes = num("size_cap_bytes", ScriptSafety.MAX_SCRIPT_BYTES.toLong())
            .coerceIn(1L, ScriptSafety.MAX_SCRIPT_BYTES.toLong()).toInt(),
        timeoutMs = num("timeout_ms", 5_000L).coerceIn(100L, 10_000L),
    )
}
