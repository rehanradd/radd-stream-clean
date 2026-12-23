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

    @Test fun pendingClearsOnRetractRolloutAndRevert() {
        // Only a differing APPLY body keeps staged pending.
        assertTrue(ConfigSafety.keepPending(
            ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            stagedEqualsActive = false))
        assertFalse(ConfigSafety.keepPending(
            ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            stagedEqualsActive = true))
        for (decision in listOf(
            ConfigSafety.Decision.KILL_SWITCH_REVERT,
            ConfigSafety.Decision.IGNORE_INVALID,
            ConfigSafety.Decision.IGNORE_NEWER_SCHEMA,
            ConfigSafety.Decision.IGNORE_ROLLOUT,
            ConfigSafety.Decision.ROLLBACK_CRASH_LOOP,
        )) {
            assertFalse(ConfigSafety.keepPending(
                decision, stagedEqualsActive = false))
        }
    }

    @Test fun designFingerprintIgnoresMapOrderAndGateMeta() {
        val a = AppDesignTokens(
            appName = "Radd", configVersion = 7, configRolloutPct = 50,
            features = linkedMapOf("x" to true, "y" to false),
            hiddenSections = linkedSetOf("hero", "anime"),
        )
        val b = a.copy(
            configVersion = 8, configRolloutPct = 100,
            configKillSwitch = false, configTestDevice = true,
            features = linkedMapOf("y" to false, "x" to true),
            hiddenSections = linkedSetOf("anime", "hero"),
        )
        // Same design, republished: one fingerprint, so no
        // re-stage churn and no stable-mark inheritance games.
        assertEquals(ConfigSafety.designFingerprint(a),
            ConfigSafety.designFingerprint(b))
        // A real design change is a different fingerprint even at
        // the same configVersion.
        assertFalse(ConfigSafety.designFingerprint(a) ==
            ConfigSafety.designFingerprint(a.copy(appName = "Other")))
    }

    @Test fun quarantinedDesignNeverRestagesUntilDesignChanges() {
        val bad = AppDesignTokens(appName = "Crashy", configVersion = 7)
        val fp = ConfigSafety.designFingerprint(bad)
        assertEquals(ConfigSafety.Decision.IGNORE_QUARANTINED,
            ConfigSafety.decide(bad, quarantinedFingerprint = fp))
        // Version/rollout/kill toggles do not lift quarantine.
        assertEquals(ConfigSafety.Decision.IGNORE_QUARANTINED,
            ConfigSafety.decide(
                bad.copy(configVersion = 99, configRolloutPct = 100),
                quarantinedFingerprint = fp))
        assertFalse(ConfigSafety.keepPending(
            ConfigSafety.Decision.IGNORE_QUARANTINED,
            stagedEqualsActive = false))
        // A fixed design applies again.
        assertEquals(ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            ConfigSafety.decide(bad.copy(appName = "Fixed"),
                quarantinedFingerprint = fp))
    }

    private fun packTokens() = AppDesignTokens(
        codecPackEnabled = true, codecPackVersion = 2,
        codecPackUrl = "https://example.invalid/pack.bin",
        codecPackSha256 = "a".repeat(64),
        codecPackSizeMb = 20,
        codecPackSizeBytes = 20L * 1024 * 1024,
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
        // corrupt -> repair (bad hash, and wrong exact size)
        assertEquals(CodecPack.Action.REPAIR, CodecPack.check(t,
            CodecPack.LocalState(2, 123, sha256Ok = false,
                signatureOk = true), nowMs = 10_000))
        assertEquals(CodecPack.Action.REPAIR, CodecPack.check(t,
            CodecPack.LocalState(2, 123, sha256Ok = true,
                signatureOk = true), nowMs = 10_000))
        // no sha -> never download an unverifiable pack
        assertEquals(CodecPack.Action.NONE, CodecPack.check(
            t.copy(codecPackSha256 = ""),
            CodecPack.LocalState(), nowMs = 10_000))
        // rollout gate
        assertFalse(CodecPack.inRollout(
            t.copy(codecPackRolloutPct = 0), "install-1"))
        assertTrue(CodecPack.inRollout(
            t.copy(codecPackRolloutPct = 100), "install-1"))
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

    @Test fun structuredCodecBlockWins() {
        // Panel serves codec{}; flat codec_* is stripped server-side.
        val d = com.raddstream.app.network.PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(),
            codec = com.raddstream.app.network.models.VipCodecConfig(
                enabled = true, rolloutPct = 25, wifiOnly = true,
                packVersion = "1.2", packUrl = "https://x.invalid/p.zip",
                packSizeBytes = 5_911_900L,
                packSha256 = "b".repeat(64),
                setupText = "Setting up", waitingText = "Please wait"))
        assertTrue(d.codecPackEnabled)
        assertEquals(1_002_000, d.codecPackVersion)
        assertEquals(5_911_900L, d.codecPackSizeBytes)
        assertEquals(25, d.codecPackRolloutPct)
        assertTrue(d.codecPackWifiOnly)
        assertEquals("Setting up", d.codecSetupText)
        assertTrue(com.raddstream.app.network.PanelKnobs
            .codecVersionCode("1.10") >
            com.raddstream.app.network.PanelKnobs
                .codecVersionCode("1.2"))
        val back = AppDesignTokens.decode(d.encode())
        assertEquals(5_911_900L, back.codecPackSizeBytes)
        assertEquals(25, back.codecPackRolloutPct)
    }

    @Test fun invalidConfigIgnored() {
        // Bad bounds / bad apply rule / half codec pack = invalid.
        assertEquals(ConfigSafety.Decision.IGNORE_INVALID,
            ConfigSafety.decide(AppDesignTokens(configRolloutPct = 101)))
        assertEquals(ConfigSafety.Decision.IGNORE_INVALID,
            ConfigSafety.decide(AppDesignTokens(
                configApplyRule = "instant")))
        assertEquals(ConfigSafety.Decision.IGNORE_INVALID,
            ConfigSafety.decide(AppDesignTokens(
                headerLogoUrl = "http://x/logo.png")))
        assertEquals(ConfigSafety.Decision.IGNORE_INVALID,
            ConfigSafety.decide(AppDesignTokens(
                codecPackEnabled = true,
                codecPackUrl = "https://x/pack.zip")))
        assertEquals(ConfigSafety.Decision.IGNORE_INVALID,
            ConfigSafety.decide(AppDesignTokens(
                supportEmail = "not-an-email")))
        assertFalse(ConfigSafety.validate(
            AppDesignTokens(configSignature = "zz")))
    }

    @Test fun midSessionNeverApplies() {
        // Background download stages only; apply needs cold start
        // with nothing in flight.
        assertFalse(ConfigSafety.canApplyNow(
            coldStart = false, playbackActive = false,
            downloadActive = false, sessionActive = false))
        assertFalse(ConfigSafety.canApplyNow(
            coldStart = true, playbackActive = false,
            downloadActive = true, sessionActive = false))
        assertEquals(ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            ConfigSafety.decide(AppDesignTokens(configVersion = 9)))
    }

    @Test fun rolloutAndTestDeviceVectors() {
        // Same vectors as backend test_branding_config.
        assertEquals(39, ConfigSafety.rolloutBucket("phone-1"))
        assertEquals(88, ConfigSafety.rolloutBucket("install-1"))
        assertEquals("c476f8731b681410",
            ConfigSafety.testDeviceHash("owner-phone"))
        assertTrue(ConfigSafety.isTestDevice(
            "owner-phone", listOf("c476f8731b681410")))
        assertFalse(ConfigSafety.isTestDevice(
            "other-phone", listOf("c476f8731b681410")))
        // 50% rollout: phone-1 (39) in, install-1 (88) out.
        assertEquals(ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            ConfigSafety.decide(
                AppDesignTokens(configRolloutPct = 50),
                installKey = "phone-1"))
        assertEquals(ConfigSafety.Decision.IGNORE_ROLLOUT,
            ConfigSafety.decide(
                AppDesignTokens(configRolloutPct = 50),
                installKey = "install-1"))
    }

    @Test fun structuredBrandingDecode() {
        val tokens = com.raddstream.app.network.PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(),
            branding = com.raddstream.app.network.models
                .VipBrandingConfig(
                    appName = "MyApp", tagline = "Watch more",
                    headerLogoUrl = "https://x/logo.png",
                    aboutTitle = "About us",
                    supportEmail = "help@example.com",
                    emptyStateTitle = "Nothing here",
                    welcomeTitle = "Welcome",
                    buttons = mapOf("play" to "Watch",
                        "search_hint" to "Find movies"),
                    tabs = mapOf("home" to "Start")),
            codec = com.raddstream.app.network.models.VipCodecConfig(
                enabled = false, rolloutPct = 25),
            safety = com.raddstream.app.network.models.VipConfigSafety(
                schemaVersion = 1, blockVersion = 7, rolloutPct = 50,
                testDeviceHashes = listOf("c476f8731b681410"),
                applyRule = "next_cold_start",
                signatureSha256 = "a".repeat(64)),
            installKey = "owner-phone",
        )
        assertEquals("MyApp", tokens.appName)
        assertEquals("Watch", tokens.playLabel)
        assertEquals("Find movies", tokens.searchHint)
        assertEquals("Start", tokens.tabLabels["home"])
        assertEquals(7, tokens.configVersion)
        assertTrue(tokens.configTestDevice)
        assertEquals(25, tokens.codecPackRolloutPct)
        assertTrue(ConfigSafety.validate(tokens))
        val back = AppDesignTokens.decode(tokens.encode())
        assertEquals("help@example.com", back.supportEmail)
        assertEquals("Nothing here", back.emptyTitle)
        assertEquals("a".repeat(64), back.configSignature)
    }

    @Test fun globalTestDeviceFlagNeverMakesEveryoneDeveloper() {
        // Lane4b: config_test_device rides the same body to every
        // phone; honouring it bypassed rollout for all installs.
        val flat = com.raddstream.app.network.PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(
                configTestDevice = 1, configRolloutPct = 0),
            installKey = "install-1",
        )
        assertFalse(flat.configTestDevice)
        assertEquals(ConfigSafety.Decision.IGNORE_ROLLOUT,
            ConfigSafety.decide(flat, installKey = "install-1"))
        // Hash-verified developer device still gets it first.
        val dev = com.raddstream.app.network.PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(
                configTestDevice = 1),
            safety = com.raddstream.app.network.models.VipConfigSafety(
                rolloutPct = 0,
                testDeviceHashes = listOf("c476f8731b681410")),
            installKey = "owner-phone",
        )
        assertTrue(dev.configTestDevice)
        assertEquals(ConfigSafety.Decision.APPLY_NEXT_COLD_START,
            ConfigSafety.decide(dev, installKey = "owner-phone"))
        // test_devices_first off: even a hashed device waits.
        val held = com.raddstream.app.network.PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(),
            safety = com.raddstream.app.network.models.VipConfigSafety(
                rolloutPct = 0, testDevicesFirst = false,
                testDeviceHashes = listOf("c476f8731b681410")),
            installKey = "owner-phone",
        )
        assertFalse(held.configTestDevice)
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
