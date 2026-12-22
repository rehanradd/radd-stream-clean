package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Onboarding/first-run audit guards (23 Dec 2026). Source-level because the
 * ViewModels need Android/DataStore; each refusal has a positive control so
 * a moved file cannot pass by reading nothing.
 */
class OnboardingFirstRunGuardTest {

    private fun source(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("not found: $rel")
    }

    private val base = "App/app/src/main/kotlin/com/raddstream/app"

    @Test
    fun setupProbeNeverOverwritesSavedCatalogWithShippedDefault() {
        val vm = source("$base/viewmodel/SetupViewModel.kt")
        assertTrue(vm.contains("settingsRepository.serverUrl.first()"))
        assertTrue(vm.contains("loadJob.join()"))
        assertFalse(vm.contains("test(Brand.defaultServerUrl)"))
    }

    @Test
    fun regionBackAndDoneWaitForStoredChoice() {
        val vm = source("$base/viewmodel/RegionViewModel.kt")
        assertTrue(vm.contains("regionChoiceRecorded"))
        assertTrue(vm.countOccurrences("initJob.join()") >= 2)
        assertTrue(vm.contains("forceChoice = true"))
    }

    @Test
    fun disclaimerDoesNotStackOverMaintenance() {
        val main = source("$base/MainActivity.kt")
        assertTrue(main.contains("DisclaimerDialog("))
        assertTrue(
            main.contains(
                "!underMaintenance && disclaimerSeenVersion != null",
            ),
        )
    }

    private fun String.countOccurrences(needle: String): Int =
        split(needle).size - 1
}
