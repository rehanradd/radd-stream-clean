package com.raddstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptRunnerTest {
    private class FakeHost : HelperHostApi {
        val calls = mutableListOf<String>()
        override fun call(api: String, args: List<Any?>): Any? {
            calls += api
            return when (api) {
                "check_assigned_link" -> mapOf("ok" to true, "title_id" to 42L)
                "fetch_metadata" -> mapOf("ok" to true, "title_id" to args.firstOrNull())
                "report_result" -> mapOf("accepted" to false)
                else -> mapOf("ok" to true)
            }
        }
    }

    private fun pkg(
        source: String, lang: ScriptLang = ScriptLang.PYTHON,
        master: Boolean = true, mode: String = "published",
        schedule: String = "manual", version: Int = 2, killed: Int = -1,
        kill: Boolean = false,
    ) = ScriptPackage(
        name = "sample", lang = lang, version = version, source = source,
        sha256 = WhitelistScriptRunner.sha256Hex(source), mode = mode,
        masterEnabled = master, killSwitch = kill, schedule = schedule,
        killedVersion = killed,
    )

    private val pySample = "result = helper.check_assigned_link()\n" +
        "helper.report_result(result)\n"
    private val jsSample = "const r = await helper.check_assigned_link();\n" +
        "await helper.report_result(r);\n"

    @Test fun harmlessPythonAndJsRun() {
        val h1 = FakeHost()
        val out = WhitelistScriptRunner.run(pkg(pySample), userOn = true,
            isOwnerTestDevice = false, lastRunMs = 0, nowMs = 1000, host = h1)
        assertTrue(out.reason, out.ran)
        assertEquals(listOf("check_assigned_link", "report_result"), h1.calls)
        val h2 = FakeHost()
        val out2 = WhitelistScriptRunner.run(
            pkg(jsSample, ScriptLang.JS), true, false, 0, 1000, h2)
        assertTrue(out2.reason, out2.ran)
        assertEquals(h1.calls, h2.calls)
    }

    @Test fun defaultOffZeroDeviceAccess() {
        val h = FakeHost()
        // Admin master OFF (default): nothing runs, no host call.
        assertEquals("master_off", WhitelistScriptRunner.run(
            pkg(pySample, master = false), true, false, 0, 1000, h).reason)
        // User OFF: nothing runs.
        assertEquals("user_off", WhitelistScriptRunner.run(
            pkg(pySample), false, false, 0, 1000, h).reason)
        // Kill switch wins over everything.
        assertEquals("kill_switch", WhitelistScriptRunner.run(
            pkg(pySample, kill = true), true, false, 0, 1000, h).reason)
        assertTrue(h.calls.isEmpty())
        assertFalse(AppDesignTokens().helperEnabled)
        assertFalse(AppDesignTokens().premiumForAll)
        assertFalse(AppDesignTokens().helperRewardEnabled)
    }

    @Test fun testModeOwnerDeviceFirst() {
        val h = FakeHost()
        assertEquals("test_owner_only", WhitelistScriptRunner.run(
            pkg(pySample, mode = "test"), true, false, 0, 1000, h).reason)
        assertTrue(h.calls.isEmpty())
        // Owner test device still needs user Helper ON.
        assertEquals("user_off", WhitelistScriptRunner.run(
            pkg(pySample, mode = "test"), false, true, 0, 1000, h).reason)
        val out = WhitelistScriptRunner.run(
            pkg(pySample, mode = "test"), true, true, 0, 1000, h)
        assertTrue(out.reason, out.ran)
    }

    @Test fun harmfulRefusedBeforeAnyCall() {
        for (src in listOf(
            "import os\nhelper.report_result(1)",
            "helper.evil_api()",
            "fetch('https://x')\nhelper.report_result(1)",
            "x = open('/etc/passwd')\nhelper.report_result(x)",
            "while True:\n    helper.check_assigned_link()",
        )) {
            val h = FakeHost()
            val out = WhitelistScriptRunner.run(pkg(src), true, false, 0, 1000, h)
            assertFalse(src, out.ran)
            assertTrue(src, h.calls.isEmpty())
        }
        val big = "# " + "x".repeat(70_000) + "\nhelper.report_result(1)"
        assertEquals("too_big", WhitelistScriptRunner.run(
            pkg(big), true, false, 0, 1000, FakeHost()).reason)
    }

    @Test fun scheduleWeeklyMonthlyRare() {
        val day = 24L * 3600 * 1000
        assertTrue(scriptScheduleDue("weekly", 0, 1000))
        assertFalse(scriptScheduleDue("weekly", 1000, 1000 + 6 * day))
        assertTrue(scriptScheduleDue("weekly", 1000, 1000 + 7 * day))
        assertFalse(scriptScheduleDue("monthly", 1000, 1000 + 29 * day))
        assertTrue(scriptScheduleDue("rare", 1000, 1000 + 30 * day))
        val h = FakeHost()
        assertEquals("not_scheduled", WhitelistScriptRunner.run(
            pkg(pySample, schedule = "weekly"), true, false,
            lastRunMs = 1000, nowMs = 1000 + day, host = h).reason)
        assertTrue(h.calls.isEmpty())
    }

    @Test fun rollbackKilledVersionRefusedPreviousRuns() {
        val h = FakeHost()
        assertEquals("killed_version", WhitelistScriptRunner.run(
            pkg(pySample, version = 3, killed = 3), true, false, 0, 1000, h).reason)
        assertTrue(h.calls.isEmpty())
        // Rolled-back previous version (higher version number, not killed) runs.
        assertTrue(WhitelistScriptRunner.run(
            pkg(pySample, version = 4, killed = 3), true, false, 0, 1000, h).ran)
    }

    @Test fun rewardAcceptedOnlyPremiumForAllSeparate() {
        assertEquals(0, helperPremiumHours(9, 10, 4, true, false))
        assertEquals(4, helperPremiumHours(10, 10, 4, true, false))
        assertEquals(0, helperPremiumHours(10, 10, 4, false, false))
        // Separate switch: premium for all, helper or not.
        assertEquals(24, helperPremiumHours(0, 10, 4, false, true))
    }

    @Test fun hashMismatchRefused() {
        val h = FakeHost()
        val bad = pkg(pySample).copy(sha256 = "0".repeat(64))
        assertEquals("hash_mismatch", WhitelistScriptRunner.run(
            bad, true, false, 0, 1000, h).reason)
        assertTrue(h.calls.isEmpty())
    }
}

class ScriptConfigTest {
    @Test fun panelConfigToAppLogic() {
        // Master OFF: config carries no script, app gets null.
        assertEquals(null, scriptPackageFromConfig(mapOf(
            "master_enabled" to false, "script" to null)))
        val src = "result = helper.check_assigned_link()\n" +
            "helper.report_result(result)\n"
        val pkg = scriptPackageFromConfig(mapOf(
            "master_enabled" to true, "kill_switch" to false,
            "schedule" to "weekly",
            "script" to mapOf(
                "name" to "sample", "lang" to "python", "version" to 2,
                "source" to src, "mode" to "published",
                "sha256" to WhitelistScriptRunner.sha256Hex(src),
                "size_cap_bytes" to 65536, "timeout_ms" to 5000,
            )))!!
        assertEquals("weekly", pkg.schedule)
        val calls = mutableListOf<String>()
        val out = WhitelistScriptRunner.run(pkg, userOn = true,
            isOwnerTestDevice = false, lastRunMs = 0, nowMs = 1000,
            host = object : HelperHostApi {
                override fun call(api: String, args: List<Any?>): Any? {
                    calls += api; return mapOf("ok" to true)
                }
            })
        assertTrue(out.reason, out.ran)
        assertEquals(listOf("check_assigned_link", "report_result"), calls)
    }
}
