package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.raddstream.app.brand.Brand
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Settings review (Nov 2026): the Help answers that depend on the server
 * follow the server. The Watch cap follows the quality gate (D1), the VIP
 * prices are the panel's published ones and disappear when unpublished
 * (D8), and the "Need more help?" answer names the real email path instead
 * of the removed Contact form (D2). The shared version line (D9) is pinned
 * here too, so the two About surfaces can never drift again.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsHelpFixesTest {

    @get:Rule
    val compose = createComposeRule()

    private fun help(
        gateOn: Boolean = true,
        monthlyPkr: Int = 0,
        yearlyPkr: Int = 0,
    ) {
        compose.setContent {
            RaddStreamTheme {
                HelpContent(
                    faqExpanded = true,
                    onFaqToggle = {},
                    onReportClick = {},
                    onContactClick = {},
                    onAboutClick = {},
                    reportMessage = null,
                    reportMessageIsError = false,
                    gateOn = gateOn,
                    monthlyPkr = monthlyPkr,
                    yearlyPkr = yearlyPkr,
                )
            }
        }
    }

    @Test
    fun `watch answer caps free viewers at 720p while the gate is on`() {
        help(gateOn = true)
        compose.onNodeWithText("Free plays up to 720p.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Every title plays up to 4K, free", substring = true).assertDoesNotExist()
    }

    @Test
    fun `watch answer plays everything free while the gate is off`() {
        help(gateOn = false)
        compose.onNodeWithText("Every quality and every download is free right now", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Every title plays up to 4K, free", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Free plays up to 720p.", substring = true).assertDoesNotExist()
    }

    @Test
    fun `vip answer prints the published prices`() {
        help(monthlyPkr = 200, yearlyPkr = 1500)
        compose.onNodeWithText("PKR 200 a month", substring = true).assertIsDisplayed()
        compose.onNodeWithText("PKR 1,500 a year", substring = true).assertIsDisplayed()
    }

    @Test
    fun `vip answer drops the numbers when no price is published`() {
        help(monthlyPkr = 0, yearlyPkr = 0)
        compose.onNodeWithText("paid every month or every year", substring = true).assertIsDisplayed()
        compose.onNodeWithText("PKR", substring = true).assertDoesNotExist()
    }

    @Test
    fun `need more help names the email path not the removed form`() {
        help()
        compose.onNodeWithText("Write to us in Settings", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Contact form", substring = true).assertDoesNotExist()
    }

    @Test
    fun `about version line names version and build`() {
        // APK4625: Profile painted "Version 0.1.0" on build 4625.
        val line = aboutVersionLine()
        assertEquals(aboutVersionLine(Brand.versionName, Brand.versionCode), line)
        assertEquals("Radd Stream \u2022 Version 0.1.0 \u2022 Build 4625", aboutVersionLine("0.1.0", 4625))
        assertEquals("Radd Stream \u2022 Version 0.1.0 \u2022 Build 4625",
            aboutVersionLine("0.1.0.629+be7a593", 4625))
        assertEquals("Radd Stream \u2022 Version 0.1.0", aboutVersionLine("0.1.0", 0))
        assertEquals(
            "Build 4305 \u2022 Version 0.1.0.309+03e9e18 \u2022 Commit 03e9e18 \u2022 Jade",
            aboutBuildDetailsLine("0.1.0.309+03e9e18", 4305, "03e9e18", "Jade"),
        )
        assertTrue(aboutBuildDetailsLine().contains(Brand.versionCode.toString()))
        assertFalse("no scheme name in the painted line, was: $line", line.endsWith(Brand.schemeName))
    }

    @Test
    fun `debug harness needs a debug build and the version tap`() {
        // Limrun 3472: the shipped APK is a debug build, so DEBUG alone
        // left Resolve/Press/Diagnostics visible in production.
        assertFalse(showDebugHarness(debugBuild = true, buildDetailsShown = false))
        assertFalse(showDebugHarness(debugBuild = false, buildDetailsShown = true))
        assertFalse(showDebugHarness(debugBuild = false, buildDetailsShown = false))
        // Developer rows never in user view, even after version taps.
        assertFalse(showDebugHarness(debugBuild = true, buildDetailsShown = true))
    }

    @Test
    fun `build details behind the tap still carry name code and scheme`() {
        val details = aboutBuildDetailsLine()
        assertTrue(
            "the details must start with the build code and version name, was: $details",
            details.startsWith("Build ${Brand.versionCode} \u2022 Version ${Brand.versionName}"),
        )
        assertTrue(
            "the details must end with the scheme name, was: $details",
            details.endsWith(Brand.schemeName),
        )
    }
}
