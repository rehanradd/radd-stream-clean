package com.raddstream.app.diagnostics

/**
 * Partitioned plan-call budget for one Host Debug run (31 Dec 2026).
 *
 * Wrong before: one shared MAX_PLAN_CALLS=2500 for seed fetch,
 * coverage deep-scan and phase-2 depth. The 1537 run exhausted it
 * at scannedTitles=345 (tested 17/23) and phase-2 was silently
 * zeroed (PHASE2_STOP plan_call_budget_exhausted phase2Titles=0).
 * Whoever spent first starved the rest.
 *
 * Right: reserved partitions. Seed spend can never touch the
 * coverage/phase-2 reserves and coverage spend can never touch
 * the phase-2 reserve, so phase-2 cannot be zeroed by phase 1.
 * Unused seed budget rolls into coverage (coverage prioritised)
 * once the seed phase closes; unused coverage rolls into phase-2
 * only once coverage ends. A matching time partition reserves
 * phase-2 time the same way. Pure and unit-testable: no Android,
 * no host/domain knowledge (hosts stay backend data).
 */
enum class HostDebugPhase { SEED, COVERAGE, PHASE2 }

/** Per-unit (per seed host / per coverage title) plan-call cap. */
class HostDebugUnitCap(val cap: Int) {
    var spent: Int = 0
        private set

    val exhausted: Boolean get() = spent >= cap

    internal fun record() {
        spent++
    }
}

class HostDebugBudget(
    val seedBudget: Int,
    val coverageBudget: Int,
    val phase2Budget: Int,
    val scanTitleCap: Int,
    val maxRuntimeMs: Long,
    val startedMs: Long,
) {
    var seedCalls: Int = 0
        private set
    var coverageCalls: Int = 0
        private set
    var phase2Calls: Int = 0
        private set

    private var seedClosed = false
    private var coverageClosed = false

    val totalCalls: Int get() = seedCalls + coverageCalls + phase2Calls

    /** Seed reserve + (after seed closes) nothing else: seed spend
     *  is hard-capped at its own partition. */
    fun effectiveBudget(phase: HostDebugPhase): Int = when (phase) {
        HostDebugPhase.SEED -> seedBudget
        HostDebugPhase.COVERAGE -> coverageBudget +
            if (seedClosed) (seedBudget - seedCalls).coerceAtLeast(0) else 0
        HostDebugPhase.PHASE2 -> phase2Budget +
            if (coverageClosed) {
                (effectiveBudget(HostDebugPhase.COVERAGE) - coverageCalls)
                    .coerceAtLeast(0)
            } else {
                0
            }
    }

    fun calls(phase: HostDebugPhase): Int = when (phase) {
        HostDebugPhase.SEED -> seedCalls
        HostDebugPhase.COVERAGE -> coverageCalls
        HostDebugPhase.PHASE2 -> phase2Calls
    }

    fun remaining(phase: HostDebugPhase): Int =
        (effectiveBudget(phase) - calls(phase)).coerceAtLeast(0)

    fun canSpend(phase: HostDebugPhase): Boolean = remaining(phase) > 0

    /**
     * Spend one plan call from [phase]'s partition (and from
     * [unit]'s per-unit cap when given). False = partition or
     * unit cap exhausted; nothing is spent and no other
     * partition is touched.
     */
    fun trySpend(
        phase: HostDebugPhase,
        unit: HostDebugUnitCap? = null,
    ): Boolean {
        if (unit != null && unit.exhausted) return false
        if (!canSpend(phase)) return false
        when (phase) {
            HostDebugPhase.SEED -> seedCalls++
            HostDebugPhase.COVERAGE -> coverageCalls++
            HostDebugPhase.PHASE2 -> phase2Calls++
        }
        unit?.record()
        return true
    }

    /** Seed phase over: unused seed calls roll into coverage. */
    fun closeSeed() {
        seedClosed = true
    }

    /** Coverage over: unused coverage calls roll into phase-2.
     *  Also closes seed (a run with no expected hosts never
     *  opens either phase, so both reserves reach phase-2). */
    fun closeCoverage() {
        seedClosed = true
        coverageClosed = true
    }

    // Time partition: total deadline = start + maxRuntimeMs.
    // Phase-2 reserve = min(10min, total/6); coverage deadline
    // leaves that reserve untouched; seed deadline =
    // start + min(15min, total/4). A mint already started may
    // finish past its deadline (bounded by the mint timeout);
    // deadlines are checked before each seed/title/wave.
    val totalDeadlineMs: Long get() = startedMs + maxRuntimeMs
    val phase2TimeReserveMs: Long
        get() = minOf(PHASE2_TIME_RESERVE_CAP_MS, maxRuntimeMs / 6)
    val seedDeadlineMs: Long
        get() = startedMs + minOf(SEED_TIME_CAP_MS, maxRuntimeMs / 4)
    val coverageDeadlineMs: Long
        get() = totalDeadlineMs - phase2TimeReserveMs

    fun deadlineMs(phase: HostDebugPhase): Long = when (phase) {
        HostDebugPhase.SEED -> seedDeadlineMs
        HostDebugPhase.COVERAGE -> coverageDeadlineMs
        HostDebugPhase.PHASE2 -> totalDeadlineMs
    }

    fun pastDeadline(phase: HostDebugPhase, nowMs: Long): Boolean =
        nowMs >= deadlineMs(phase)

    companion object {
        const val PER_COVERAGE_TITLE_CAP = 20
        const val SEED_TIME_CAP_MS = 15L * 60_000
        const val PHASE2_TIME_RESERVE_CAP_MS = 10L * 60_000

        /** Breadth over depth: every seeded host gets a fair
         *  slice of the seed partition, bounded so a failing
         *  alias seed cannot starve later hosts' seeds and a
         *  tiny host list cannot deep-walk without bound. */
        fun perHostSeedCap(seedBudget: Int, hostsWithSeeds: Int): Int =
            if (hostsWithSeeds <= 0) 0
            else (seedBudget / hostsWithSeeds).coerceIn(16, 64)
    }
}

/** Named coverage stop reason for HOST_COVERAGE_DONE and the
 *  per-missed-host line: which cap actually ended the scan. */
fun hostDebugCoverageStopReason(
    allTested: Boolean,
    timeCap: Boolean,
    budgetExhausted: Boolean,
    scanCap: Boolean,
    browseExhausted: Boolean,
): String = when {
    allTested -> "coverage_complete"
    timeCap -> "coverage_time_cap"
    budgetExhausted -> "coverage_budget_exhausted"
    scanCap -> "coverage_scan_cap"
    browseExhausted -> "browse_exhausted"
    else -> "browse_exhausted"
}

/** Named seed stop reason for HOST_SEED_SKIPPED, or null when
 *  the seed phase may still spend. */
fun hostDebugSeedStopReason(
    timeCap: Boolean,
    budgetExhausted: Boolean,
): String? = when {
    timeCap -> "seed_time_cap"
    budgetExhausted -> "seed_budget_exhausted"
    else -> null
}

/** Named phase-2 stop reason for PHASE2_STOP, or null when
 *  phase-2 may still spend. Only phase-2's own budget/time. */
fun hostDebugPhase2StopReason(
    timeCap: Boolean,
    budgetExhausted: Boolean,
): String? = when {
    timeCap -> "phase2_time_cap"
    budgetExhausted -> "phase2_budget_exhausted"
    else -> null
}
