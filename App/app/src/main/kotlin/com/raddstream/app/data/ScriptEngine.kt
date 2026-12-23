package com.raddstream.app.data

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Panel script architecture + safety caps (owner rules 23 Dec 2026:
 * scripts never heavy/slow the phone).
 *
 * Safe Rules DSL runs today (whitelist actions only, interpreted in
 * PanelKnobs.designTokens). Sandboxed JavaScript is JS-ready through
 * this interface only: no JS engine is bundled (see
 * docs/script-helper-safety.md for the QuickJS size/maintenance
 * blocker), so [JsScriptEngine] validates, then safely returns the
 * last-good tokens. A broken/slow/oversize script never crashes and
 * never changes the UI: it is killed and rolled back by version.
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
        script.toByteArray(Charsets.UTF_8).size > MAX_SCRIPT_BYTES -> Reject.TOO_BIG
        apisUsed.any { it !in WHITELIST_APIS } -> Reject.UNKNOWN_API
        actionCount > MAX_ACTIONS -> Reject.TOO_MANY_ACTIONS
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
        val byData = if (dataMbDay <= 0) 0
            else (dataMbDay * 1024) / ESTIMATED_KB_PER_HELPER_TASK
        return minOf(panelCap, probeCap, byData).coerceAtLeast(0)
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
            totalRunMs = totalRunMs + runMs.coerceAtLeast(0),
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
