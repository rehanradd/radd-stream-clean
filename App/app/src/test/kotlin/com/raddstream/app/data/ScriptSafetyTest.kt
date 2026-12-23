package com.raddstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptSafetyTest {
    @Test fun capsEnforced() {
        assertEquals(64 * 1024, ScriptSafety.MAX_SCRIPT_BYTES)
        assertEquals(50L, ScriptSafety.TIMEOUT_MS)
        assertEquals(11, ScriptSafety.WHITELIST_APIS.size)
        assertNull(ScriptSafety.validate("showBanner('x')",
            listOf("showBanner"), actionCount = 1))
        assertEquals(ScriptSafety.Reject.TOO_BIG,
            ScriptSafety.validate("x".repeat(64 * 1024 + 1)))
        assertEquals(ScriptSafety.Reject.UNKNOWN_API,
            ScriptSafety.validate("x", listOf("readContacts")))
        assertEquals(ScriptSafety.Reject.TOO_MANY_ACTIONS,
            ScriptSafety.validate("x", actionCount = 33))
        assertEquals(ScriptSafety.Reject.KILLED,
            ScriptSafety.validate("x", killedVersion = 3, scriptVersion = 2))
        assertEquals(ScriptSafety.Reject.TEST_MODE,
            ScriptSafety.validate("x", testMode = true))
        assertFalse(ScriptSafety.outputAllowed(16 * 1024 + 1))
    }

    @Test fun helperSimpleOnOffDefaultOff() {
        // Default OFF: no master, no consent.
        assertEquals(HelperPause.DISABLED,
            helperPauseReason(HelperConditions()))
        assertEquals(HelperPause.NO_CONSENT, helperPauseReason(
            HelperConditions(panelEnabled = true)))
        // On: master + consent runs on wifi or data (no such gate).
        assertNull(helperPauseReason(HelperConditions(
            panelEnabled = true, userConsented = true)))
        assertEquals(HelperPause.NOT_SCHEDULED, helperPauseReason(
            HelperConditions(panelEnabled = true, userConsented = true,
                scheduleDue = false)))
        assertEquals(HelperPause.BUDGET, helperPauseReason(
            HelperConditions(panelEnabled = true, userConsented = true,
                tasksToday = 50, dailyCap = 50)))
        assertFalse(AppDesignTokens().helperEnabled)
    }

    @Test fun dailyBudgetAndCap() {
        assertTrue(ScriptSafety.withinDailyBudget(0, 0, 0))
        assertFalse(ScriptSafety.withinDailyBudget(50, 0, 0))
        assertFalse(ScriptSafety.withinDailyBudget(0, 5_000, 0))
        assertEquals(50, ScriptSafety.helperDailyCap(50, 100, 5))
        assertEquals(0, ScriptSafety.helperDailyCap(50, 100, 0))
        assertEquals(16, ScriptSafety.helperDailyCap(500, 100, 1))
    }

    @Test fun crashAndTimeoutRollbackCounters() {
        val crashed = ScriptCounters().record(2, 100, 10, crashed = true)
        assertEquals(2, crashed.killedVersion)
        assertEquals(ScriptResult.ROLLED_BACK, crashed.lastResult)
        val slow = ScriptCounters().record(3, 100, 51)
        assertEquals(3, slow.killedVersion)
        val ok = ScriptCounters().record(4, 100, 10)
        assertEquals(-1, ok.killedVersion)
        assertEquals("100", ok.report()["max_bytes"])
        assertEquals("ok", ok.report()["result"])
    }

    @Test fun brokenScriptNeverChangesTokens() {
        val tokens = AppDesignTokens(bannerText = "keep")
        val out = JsScriptEngine.apply(tokens, ScriptRequest(
            script = "x".repeat(70_000), version = 9))
        assertEquals("keep", out.bannerText)
        val killed = JsScriptEngine.apply(tokens, ScriptRequest(
            script = "ok", version = 9, killSwitch = true))
        assertEquals("keep", killed.bannerText)
    }

    @Test fun oneTaskAtATime() {
        assertTrue(ScriptTaskGate.tryAcquire())
        try {
            assertFalse(ScriptTaskGate.tryAcquire())
        } finally {
            ScriptTaskGate.release()
        }
    }
}
