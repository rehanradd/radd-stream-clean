package com.raddstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCodecSafetyTest {
    @Test fun configSafetyDecisions() {
        assertEquals(ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            ConfigSafety.decide(AppDesignTokens()))
        assertEquals(ConfigSafety.Decision.IGNORE_NEWER_SCHEMA,
            ConfigSafety.decide(AppDesignTokens(configSchemaVersion = 99)))
        assertEquals(ConfigSafety.Decision.KILL_SWITCH_REVERT,
            ConfigSafety.decide(AppDesignTokens(configKillSwitch = true)))
        assertEquals(ConfigSafety.Decision.ROLLBACK_CRASH_LOOP,
            ConfigSafety.decide(AppDesignTokens(), crashesOnVersion = 3))
        assertEquals(ConfigSafety.Decision.IGNORE_ROLLOUT,
            ConfigSafety.decide(AppDesignTokens(configRolloutPct = 0),
                installKey = "install-1"))
        assertEquals(ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            ConfigSafety.decide(AppDesignTokens(
                configRolloutPct = 0, configTestDevice = true),
                installKey = "install-1"))
        assertFalse(ConfigSafety.canApplyNow(
            coldStart = false, playbackActive = false,
            downloadActive = false, sessionActive = true))
        assertFalse(ConfigSafety.canApplyNow(
            coldStart = true, playbackActive = true,
            downloadActive = false, sessionActive = false))
        assertTrue(ConfigSafety.canApplyNow(
            coldStart = true, playbackActive = false,
            downloadActive = false, sessionActive = false))
    }

    private fun packTokens() = AppDesignTokens(
        codecPackEnabled = true, codecPackVersion = 2,
        codecPackUrl = "https://example.invalid/pack.bin",
        codecPackSizeMb = 20,
    )

    @Test fun codecChecker() {
        val t = packTokens()
        // missing -> request
        assertEquals(CodecPack.Action.REQUEST_DOWNLOAD,
            CodecPack.check(t, CodecPack.LocalState(), nowMs = 10_000))
        // present + verified -> none
        assertEquals(CodecPack.Action.NONE, CodecPack.check(t,
            CodecPack.LocalState(2, 20L * 1024 * 1024, true, true),
            nowMs = 10_000))
        // bundled -> none even when missing
        assertEquals(CodecPack.Action.NONE, CodecPack.check(t,
            CodecPack.LocalState(), nowMs = 10_000,
            bundledAvailable = true))
        // old -> update
        assertEquals(CodecPack.Action.UPDATE, CodecPack.check(t,
            CodecPack.LocalState(1, 10L * 1024 * 1024, true, true),
            nowMs = 10_000))
        // corrupt -> repair
        assertEquals(CodecPack.Action.REPAIR, CodecPack.check(t,
            CodecPack.LocalState(2, 123, sha256Ok = false,
                signatureOk = true), nowMs = 10_000))
        // retry gap
        assertEquals(CodecPack.Action.WAIT_RETRY, CodecPack.check(t,
            CodecPack.LocalState(lastAttemptMs = 9_000), nowMs = 10_000))
        // disabled -> none
        assertEquals(CodecPack.Action.NONE, CodecPack.check(
            AppDesignTokens(), CodecPack.LocalState(), nowMs = 10_000))
    }

    @Test fun codecVerifyAndResume() {
        assertTrue(CodecPack.verify("abc", "ABC", 100, 100, true, true))
        assertFalse(CodecPack.verify("abc", "xyz", 100, 100, true, true))
        assertFalse(CodecPack.verify("abc", "abc", 100, 99, true, true))
        assertFalse(CodecPack.verify("abc", "abc", 100, 100, true, false))
        assertEquals(50L, CodecPack.resumeOffset(50, 100))
        assertEquals(0L, CodecPack.resumeOffset(100, 100))
    }

    @Test fun brandingRoundTrip() {
        val t = AppDesignTokens(appName = "MyApp", tagline = "Watch",
            welcomeText = "Welcome", codecPackEnabled = true,
            codecPackVersion = 3, configVersion = 7)
        val back = AppDesignTokens.decode(t.encode())
        assertEquals("MyApp", back.appName)
        assertEquals("Welcome", back.welcomeText)
        assertEquals(3, back.codecPackVersion)
        assertEquals(7, back.configVersion)
    }
}
