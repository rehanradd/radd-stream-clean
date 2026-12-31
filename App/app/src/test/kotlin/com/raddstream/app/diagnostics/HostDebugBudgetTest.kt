package com.raddstream.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Partitioned diagnostics budget (31 Dec 2026): the shared
 * 2500-call budget let seed/coverage spend zero phase-2.
 * These pin isolation, rollover, per-unit caps, the time
 * partition, config clamps/defaults and stop reasons.
 */
class HostDebugBudgetTest {

    private fun budget(
        seed: Int = 750,
        coverage: Int = 6000,
        phase2: Int = 750,
        maxRuntimeMs: Long = 3_600_000,
        startedMs: Long = 1_000_000,
    ) = HostDebugBudget(
        seedBudget = seed,
        coverageBudget = coverage,
        phase2Budget = phase2,
        scanTitleCap = 2000,
        maxRuntimeMs = maxRuntimeMs,
        startedMs = startedMs,
    )

    @Test fun seedSpendCannotTouchCoverageOrPhase2Reserves() {
        val b = budget(seed = 3, coverage = 5, phase2 = 2)
        repeat(3) { assertTrue(b.trySpend(HostDebugPhase.SEED)) }
        assertFalse(b.trySpend(HostDebugPhase.SEED))
        // Reserves intact even though seed is exhausted.
        assertEquals(5, b.remaining(HostDebugPhase.COVERAGE))
        assertEquals(2, b.remaining(HostDebugPhase.PHASE2))
        assertEquals(3, b.totalCalls)
    }

    @Test fun coverageSpendCannotZeroPhase2Reserve() {
        val b = budget(seed = 0, coverage = 4, phase2 = 2)
        b.closeSeed()
        repeat(4) { assertTrue(b.trySpend(HostDebugPhase.COVERAGE)) }
        assertFalse(b.trySpend(HostDebugPhase.COVERAGE))
        // The 1537 flaw: phase-2 must still have its full reserve.
        assertEquals(2, b.remaining(HostDebugPhase.PHASE2))
        b.closeCoverage()
        assertTrue(b.trySpend(HostDebugPhase.PHASE2))
        assertTrue(b.trySpend(HostDebugPhase.PHASE2))
        assertFalse(b.trySpend(HostDebugPhase.PHASE2))
    }

    @Test fun unusedSeedRollsIntoCoverageOnlyAfterSeedCloses() {
        val b = budget(seed = 10, coverage = 5, phase2 = 2)
        repeat(4) { assertTrue(b.trySpend(HostDebugPhase.SEED)) }
        // Before close: coverage is exactly its own partition.
        assertEquals(5, b.effectiveBudget(HostDebugPhase.COVERAGE))
        b.closeSeed()
        assertEquals(11, b.effectiveBudget(HostDebugPhase.COVERAGE))
        assertEquals(11, b.remaining(HostDebugPhase.COVERAGE))
        // Phase-2 reserve still untouched by the rollover.
        assertEquals(2, b.remaining(HostDebugPhase.PHASE2))
    }

    @Test fun unusedCoverageRollsIntoPhase2OnlyAfterCoverageEnds() {
        val b = budget(seed = 10, coverage = 20, phase2 = 5)
        repeat(10) { assertTrue(b.trySpend(HostDebugPhase.SEED)) }
        b.closeSeed()
        repeat(7) { assertTrue(b.trySpend(HostDebugPhase.COVERAGE)) }
        // Before coverage ends phase-2 is exactly its reserve.
        assertEquals(5, b.effectiveBudget(HostDebugPhase.PHASE2))
        b.closeCoverage()
        assertEquals(5 + 13, b.effectiveBudget(HostDebugPhase.PHASE2))
        assertEquals(18, b.remaining(HostDebugPhase.PHASE2))
    }

    @Test fun noExpectedHostsRunStillFundsPhase2() {
        val b = budget(seed = 750, coverage = 6000, phase2 = 750)
        b.closeCoverage()
        assertEquals(7500, b.remaining(HostDebugPhase.PHASE2))
    }

    @Test fun perHostSeedCapArithmetic() {
        // 750 over 23 seeded hosts = 32 each.
        assertEquals(32, HostDebugBudget.perHostSeedCap(750, 23))
        // Floor: many hosts still get a bounded fair slice.
        assertEquals(16, HostDebugBudget.perHostSeedCap(750, 100))
        // Ceiling: few hosts cannot deep-walk without bound.
        assertEquals(64, HostDebugBudget.perHostSeedCap(750, 3))
        assertEquals(0, HostDebugBudget.perHostSeedCap(750, 0))
    }

    @Test fun unitCapBoundsSpendInsidePartition() {
        val b = budget(seed = 750, coverage = 6000, phase2 = 750)
        val seedUnit = HostDebugUnitCap(
            HostDebugBudget.perHostSeedCap(750, 23),
        )
        repeat(32) {
            assertTrue(b.trySpend(HostDebugPhase.SEED, seedUnit))
        }
        assertTrue(seedUnit.exhausted)
        assertFalse(b.trySpend(HostDebugPhase.SEED, seedUnit))
        assertEquals(32, b.seedCalls)
        // Other hosts' seeds still have the rest of the partition.
        assertTrue(b.trySpend(HostDebugPhase.SEED, HostDebugUnitCap(32)))

        val titleUnit = HostDebugUnitCap(
            HostDebugBudget.PER_COVERAGE_TITLE_CAP,
        )
        assertEquals(20, titleUnit.cap)
        repeat(20) {
            assertTrue(b.trySpend(HostDebugPhase.COVERAGE, titleUnit))
        }
        assertFalse(b.trySpend(HostDebugPhase.COVERAGE, titleUnit))
        assertEquals(20, b.coverageCalls)
    }

    @Test fun deadlinePartitionReservesPhase2Time() {
        val b = budget(maxRuntimeMs = 3_600_000, startedMs = 1_000_000)
        assertEquals(1_000_000 + 3_600_000, b.totalDeadlineMs)
        // Phase-2 reserve min(10min, total/6) = 10min here.
        assertEquals(600_000, b.phase2TimeReserveMs)
        assertEquals(b.totalDeadlineMs - 600_000, b.coverageDeadlineMs)
        // Seed deadline start + min(15min, total/4) = +15min.
        assertEquals(1_000_000 + 900_000, b.seedDeadlineMs)
        assertTrue(b.seedDeadlineMs <= b.coverageDeadlineMs)
        assertFalse(
            b.pastDeadline(HostDebugPhase.COVERAGE, b.coverageDeadlineMs - 1),
        )
        assertTrue(
            b.pastDeadline(HostDebugPhase.COVERAGE, b.coverageDeadlineMs),
        )
        // At the coverage deadline phase-2 still has its reserve.
        assertFalse(
            b.pastDeadline(HostDebugPhase.PHASE2, b.coverageDeadlineMs),
        )
    }

    @Test fun deadlinePartitionScalesDownForShortRuntime() {
        val b = budget(maxRuntimeMs = 300_000, startedMs = 0)
        assertEquals(50_000, b.phase2TimeReserveMs)
        assertEquals(75_000, b.seedDeadlineMs)
        assertEquals(250_000, b.coverageDeadlineMs)
        assertTrue(b.seedDeadlineMs <= b.coverageDeadlineMs)
        assertTrue(b.coverageDeadlineMs < b.totalDeadlineMs)
    }

    @Test fun configDefaultsAreTheDesignPartitions() {
        val cfg = HostDebugConfig().sanitized()
        assertEquals(750, cfg.seedPlanBudget)
        assertEquals(6000, cfg.coveragePlanBudget)
        assertEquals(750, cfg.phase2PlanBudget)
        assertEquals(2000, cfg.scanTitleCap)
        assertEquals(3_600_000L, cfg.maxRuntimeMs)
    }

    @Test fun configClampsEveryBudgetKnob() {
        val low = HostDebugConfig(
            seedPlanBudget = 1,
            coveragePlanBudget = 1,
            phase2PlanBudget = 1,
            scanTitleCap = 1,
            maxRuntimeMs = 1,
        ).sanitized()
        assertEquals(100, low.seedPlanBudget)
        assertEquals(500, low.coveragePlanBudget)
        assertEquals(100, low.phase2PlanBudget)
        assertEquals(100, low.scanTitleCap)
        assertEquals(300_000L, low.maxRuntimeMs)

        val high = HostDebugConfig(
            seedPlanBudget = 999_999,
            coveragePlanBudget = 999_999,
            phase2PlanBudget = 999_999,
            scanTitleCap = 999_999,
            maxRuntimeMs = 999_999_999,
        ).sanitized()
        assertEquals(3000, high.seedPlanBudget)
        assertEquals(20_000, high.coveragePlanBudget)
        assertEquals(3000, high.phase2PlanBudget)
        assertEquals(5000, high.scanTitleCap)
        assertEquals(7_200_000L, high.maxRuntimeMs)
    }

    @Test fun stopReasonsNameEachCap() {
        assertEquals(
            "coverage_complete",
            hostDebugCoverageStopReason(
                allTested = true, timeCap = true,
                budgetExhausted = true, scanCap = true,
                browseExhausted = true,
            ),
        )
        assertEquals(
            "coverage_time_cap",
            hostDebugCoverageStopReason(false, true, true, true, true),
        )
        assertEquals(
            "coverage_budget_exhausted",
            hostDebugCoverageStopReason(false, false, true, true, true),
        )
        assertEquals(
            "coverage_scan_cap",
            hostDebugCoverageStopReason(false, false, false, true, true),
        )
        assertEquals(
            "browse_exhausted",
            hostDebugCoverageStopReason(false, false, false, false, true),
        )
        assertEquals(
            "seed_time_cap",
            hostDebugSeedStopReason(timeCap = true, budgetExhausted = true),
        )
        assertEquals(
            "seed_budget_exhausted",
            hostDebugSeedStopReason(timeCap = false, budgetExhausted = true),
        )
        assertNull(
            hostDebugSeedStopReason(timeCap = false, budgetExhausted = false),
        )
        assertEquals(
            "phase2_time_cap",
            hostDebugPhase2StopReason(timeCap = true, budgetExhausted = true),
        )
        assertEquals(
            "phase2_budget_exhausted",
            hostDebugPhase2StopReason(
                timeCap = false, budgetExhausted = true,
            ),
        )
        assertNull(
            hostDebugPhase2StopReason(
                timeCap = false, budgetExhausted = false,
            ),
        )
    }
}
