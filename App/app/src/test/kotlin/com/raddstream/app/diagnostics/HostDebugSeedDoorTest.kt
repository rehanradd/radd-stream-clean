package com.raddstream.app.diagnostics

import com.raddstream.app.network.models.hostDebugSeedErrorReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane D (31 Dec 2026): Diagnostics must consume backend
 * host_seed_status — not_applicable hosts report with reason
 * (never MISSED), conditional/demoted seeds fetch via the
 * debug door with the signed seed token (never an operator
 * secret in the APK, never a normal-plan no_recipe burn).
 */
class HostDebugSeedDoorTest {

    private fun cfg(
        door: Boolean = true,
        token: String? = "abcDEF123_-xyz.abcDEF123_-xyz",
        path: String? = "/api/v2/host-debug/recipe",
    ) = HostDebugConfig(
        expectedHosts = listOf(
            "gd_metadata", "hubcloud_ist", "streamhg",
            "vidbolt", "vixsrc",
        ),
        seedStatus = listOf(
            HostDebugSeedStatus(
                "gd_metadata", "not_applicable",
                "alias_no_own_links_or_recipes", 0, true,
            ),
            HostDebugSeedStatus(
                "hubcloud_ist", "not_applicable",
                "no_template_variants", 0, true,
            ),
            HostDebugSeedStatus(
                "streamhg", "seeded", "proven_host", 3, false,
            ),
            HostDebugSeedStatus(
                "vidbolt", "seeded",
                "conditional_host_debug_only", 3, true,
            ),
            HostDebugSeedStatus(
                "vixsrc", "seeded",
                "demoted_host_debug_only", 3, true,
            ),
        ),
        seedRecipePath = path,
        seedDoorEnabled = door,
        seedToken = token,
    ).sanitized()

    @Test fun notApplicableHostsCarryReasonAndLeaveCoverage() {
        val c = cfg()
        assertEquals(
            mapOf(
                "gd_metadata" to "alias_no_own_links_or_recipes",
                "hubcloud_ist" to "no_template_variants",
            ),
            c.notApplicableReasons(),
        )
        assertEquals(
            HostDebugSeedRoute.NOT_APPLICABLE,
            hostDebugSeedRoute("gd_metadata", c),
        )
        assertEquals(
            HostDebugSeedRoute.NOT_APPLICABLE,
            hostDebugSeedRoute("hubcloud_ist", c),
        )
    }

    @Test fun debugOnlySeedsUseDoorProvenUseNormalPlan() {
        val c = cfg()
        assertEquals(setOf("vidbolt", "vixsrc"), c.debugOnlyHosts())
        assertEquals(
            HostDebugSeedRoute.DEBUG_DOOR,
            hostDebugSeedRoute("vidbolt", c),
        )
        assertEquals(
            HostDebugSeedRoute.DEBUG_DOOR,
            hostDebugSeedRoute("vixsrc", c),
        )
        assertEquals(
            HostDebugSeedRoute.NORMAL_PLAN,
            hostDebugSeedRoute("streamhg", c),
        )
        // Unknown host (old backend, no status): normal plan.
        assertEquals(
            HostDebugSeedRoute.NORMAL_PLAN,
            hostDebugSeedRoute("newhost", c),
        )
        assertEquals(
            HostDebugSeedRoute.NORMAL_PLAN,
            hostDebugSeedRoute("vidbolt", HostDebugConfig().sanitized()),
        )
    }

    @Test fun doorClosedIsTokenUnavailableNeverNoRecipe() {
        assertEquals(
            HostDebugSeedRoute.TOKEN_UNAVAILABLE,
            hostDebugSeedRoute("vidbolt", cfg(door = false)),
        )
        assertEquals(
            HostDebugSeedRoute.TOKEN_UNAVAILABLE,
            hostDebugSeedRoute("vixsrc", cfg(token = null)),
        )
        assertEquals(
            HostDebugSeedRoute.TOKEN_UNAVAILABLE,
            hostDebugSeedRoute("vidbolt", cfg(path = null)),
        )
    }

    @Test fun seedPathAllowlistOnly() {
        assertEquals(
            "api/v2/host-debug/recipe",
            hostDebugSanitizeSeedPath("/api/v2/host-debug/recipe"),
        )
        assertEquals(
            "api/v2/host-debug/recipe",
            hostDebugSanitizeSeedPath("api/v2/host-debug/recipe"),
        )
        assertNull(hostDebugSanitizeSeedPath("https://evil.example/x"))
        assertNull(hostDebugSanitizeSeedPath("/api/v2/play"))
        assertNull(
            hostDebugSanitizeSeedPath(
                "/api/v2/host-debug/recipe?host=vidbolt",
            ),
        )
        assertNull(hostDebugSanitizeSeedPath("/api/v2/host-debug/../play"))
        assertNull(hostDebugSanitizeSeedPath(null))
        assertNull(hostDebugSanitizeSeedPath(""))
    }

    @Test fun tokenSanitizedAndNeverInSummary() {
        val c = cfg()
        assertTrue(c.seedToken != null)
        val summary = c.summary()
        assertTrue("seedTokenPresent=true" in summary)
        assertTrue("seedDoorEnabled=true" in summary)
        assertFalse(c.seedToken!! in summary)
        // Garbage token shapes drop to null, door closes honestly.
        assertNull(cfg(token = "short").seedToken)
        assertNull(cfg(token = "has space in it padding padding").seedToken)
        assertNull(cfg(token = "x".repeat(5000)).seedToken)
    }

    @Test fun seedStatusSanitized() {
        val c = HostDebugConfig(
            seedStatus = listOf(
                HostDebugSeedStatus(
                    " VidBolt ", "SEEDED",
                    "conditional_host_debug_only", 99, true,
                ),
                HostDebugSeedStatus("bad host!", "seeded", "x", 1, true),
                HostDebugSeedStatus("vidbolt", "seeded", "dupe", 1, true),
                HostDebugSeedStatus(
                    "aliashost", "not_applicable",
                    "Bad Reason!", 0, true,
                ),
                HostDebugSeedStatus("weird", "mystery", "x", 1, false),
            ),
        ).sanitized()
        assertEquals(listOf("vidbolt", "aliashost"),
            c.seedStatus.map { it.host })
        assertEquals(32, c.seedStatus[0].seedCount)
        assertEquals("unknown", c.seedStatus[1].reason)
    }

    @Test fun missedReasonNamesDoorFailure() {
        assertEquals(
            "seed_debug_door_failed",
            hostDebugMissedReason(
                seedSkip = null, seedNoRecipeCount = 0,
                hasSeeds = true,
                coverageStopReason = "coverage_complete",
                seedDoorFailCount = 3,
            ),
        )
        assertEquals(
            "seed_token_unavailable",
            hostDebugMissedReason(
                seedSkip = "seed_token_unavailable",
                seedNoRecipeCount = 0, hasSeeds = true,
                coverageStopReason = "coverage_complete",
                seedDoorFailCount = 0,
            ),
        )
    }

    @Test fun doorErrorReasonParsesCodesOnly() {
        assertEquals(
            "no_template_variants",
            hostDebugSeedErrorReason(
                """{"ok":false,"error":"no_debug_recipe",""" +
                    """"reason":"no_template_variants"}""",
            ),
        )
        assertEquals(
            "operator_token_required",
            hostDebugSeedErrorReason(
                """{"ok":false,"error":"operator_token_required"}""",
            ),
        )
        assertNull(hostDebugSeedErrorReason(null))
        assertNull(hostDebugSeedErrorReason("not json"))
        assertNull(
            hostDebugSeedErrorReason("""{"reason":"Has Spaces"}"""),
        )
    }
}
