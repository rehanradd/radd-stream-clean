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
    fun freshStartGoesSplashToHomeDirectDisclaimerInSettings() {
        // 25 Dec 14:34 order: no disclaimer / watch-choice stop on
        // fresh start — Splash, then Home directly. Disclaimer and
        // watch choice live inside Settings.
        val main = source("$base/MainActivity.kt")
        assertTrue(main.contains("Screen.Home.route"))
        assertFalse(main.contains("DisclaimerDialog("))
        assertFalse(main.contains("AnalyticsConsentDialog("))
        val settings = source("$base/ui/screens/SettingsScreen.kt")
        assertTrue(settings.contains("DisclaimerDialog("))
        assertTrue(settings.contains("confirmLabel = \"Close\""))
        assertTrue(settings.contains("onOpenDisclaimer"))
    }

    @Test
    fun onboardingExitFiresOnceOnDoubleTap() {
        // R0014: double Continue navigated twice with Setup already
        // popped; double Back popped two screens past Settings.
        val setup = source("$base/viewmodel/SetupViewModel.kt")
        assertTrue(setup.contains("private var exitFired = false"))
        assertTrue(setup.countOccurrences("if (exitFired) return") >= 2)
        assertTrue(setup.contains("fun continueOffline"))
        val screen = source("$base/ui/screens/SetupScreen.kt")
        assertTrue(screen.contains("viewModel.continueOffline(onConnected)"))
        assertFalse(screen.contains("onClick = { onConnected(false) }"))
        val region = source("$base/viewmodel/RegionViewModel.kt")
        assertTrue(region.countOccurrences("exitFired = true") >= 2)
        // R0014 cross-exit: Done-then-Back and Back-then-Done must
        // still leave once — Back waits out a save in flight, a save
        // landing after Back left fires no second exit, and a late
        // card tap cannot change the answer Done is saving.
        assertTrue(
            region.contains(
                "if (exitFired || backInFlight || _ui.value.isSaving || saved) return",
            ),
        )
        assertTrue(region.contains("if (_ui.value.isSaving || saved || exitFired) return"))
        assertTrue(region.contains("val tappedChoice"))
        // R0014 easy finish: one question (top bar), one short line,
        // no second heading and no repeated hint line on the cards.
        val regionScreen = source("$base/ui/screens/RegionSelectionScreen.kt")
        assertTrue(regionScreen.contains("Pick one. We will show more like this on Home."))
        assertTrue(regionScreen.contains("Text(\"Done\""))
        assertFalse(regionScreen.contains("What do you love watching?"))
        assertFalse(regionScreen.contains("choice.audioLanguage?.let"))
    }

    @Test
    fun disclaimerLeavesOnceOnDoubleTapTapBackAndBackTap() {
        // Same one-exit latch as Region Done: double "I understand",
        // Confirm-then-Decline and Decline-then-Confirm fire one exit
        // only. Back on first run never leaves, so Back-then-tap still
        // reaches the one tap and tap-then-Back cannot leave again;
        // from Settings, Close and Back share the latch. A first-run
        // dismiss must never latch the exit shut before the tap.
        val dialog = source("$base/ui/screens/DisclaimerDialog.kt")
        assertTrue(dialog.contains("var exitFired by remember"))
        assertTrue(dialog.contains("fun leaveOnce(action: () -> Unit)"))
        assertTrue(dialog.countOccurrences("leaveOnce(onConfirm)") >= 2)
        assertTrue(dialog.contains("onDecline?.let { leaveOnce(it) }"))
        assertTrue(dialog.contains("if (!firstRun) leaveOnce(onDismissRequest)"))
        assertTrue(dialog.contains("dismissOnBackPress = !firstRun"))
        assertTrue(dialog.contains("dismissOnClickOutside = !firstRun"))
        assertFalse(dialog.contains("onClick = onConfirm"))
        assertFalse(dialog.contains("onClick = onDecline"))
        // Easy words: the title already says Disclaimer, so the link
        // does not repeat it.
        assertTrue(dialog.contains("Text(\"Read full text\")"))
        assertFalse(dialog.contains("Read full disclaimer"))
        // Fresh start no longer gates on the disclaimer (25 Dec):
        // Settings opens it as a re-read with Close, same latch.
        val settings = source("$base/ui/screens/SettingsScreen.kt")
        assertTrue(settings.contains("confirmLabel = \"Close\""))
        assertTrue(settings.contains("onDismissRequest = actions.onCloseDisclaimer"))
        val main = source("$base/MainActivity.kt")
        assertFalse(main.contains("confirmLabel = \"I understand\""))
    }

    @Test
    fun analyticsConsentLeavesOnceOnDoubleTapTapBackAndBackTap() {
        // Same one-exit latch as Disclaimer and Region Done: double
        // Allow, Allow-then-Don't allow and Don't allow-then-Allow
        // fire one exit only, so two opposite saves never race. Back
        // and tapping outside are the Skip exit, so tap-then-Back
        // cannot save a skip on top of an answer and Back-then-tap
        // cannot answer after skipping.
        val dialog = source("$base/ui/screens/AnalyticsConsentDialog.kt")
        assertTrue(dialog.contains("var exitFired by remember"))
        assertTrue(dialog.contains("fun leaveOnce(action: () -> Unit)"))
        assertTrue(dialog.contains("onPrimary = { leaveOnce(onAccept) }"))
        assertTrue(dialog.contains("onSecondary = { leaveOnce(onDecline) }"))
        assertTrue(dialog.countOccurrences("leaveOnce(onSkip)") >= 2)
        assertTrue(dialog.contains("onDismissRequest = { leaveOnce(onSkip) }"))
        assertFalse(dialog.contains("onDismissRequest = onSkip"))
        assertFalse(dialog.contains("onPrimary = onAccept"))
        assertFalse(dialog.contains("onSecondary = onDecline"))
        assertFalse(dialog.contains("onClick = onSkip"))
        // Easy words, consent meaning unchanged: one short promise
        // line, Allow / Don't allow, and one-word Skip like Region.
        assertTrue(
            dialog.contains(
                "We count plays and problems and send crash reports to fix broken videos and crashes. No name, no account. We count which video and quality played, so bad videos get fixed.",
            ),
        )
        assertTrue(dialog.contains("primaryLabel = \"Allow\""))
        assertTrue(dialog.contains("secondaryLabel = \"Don't allow\""))
        assertTrue(dialog.contains("Text(\"Skip\")"))
        assertFalse(dialog.contains("Skip for now"))
        // Fresh start no longer gates on analytics consent either
        // (25 Dec splash->Home): the answer is the Settings Privacy
        // switch, saved through the Settings ViewModel.
        val main = source("$base/MainActivity.kt")
        assertFalse(main.contains("saveAnalyticsConsent("))
        val settings = source("$base/ui/screens/SettingsScreen.kt")
        assertTrue(settings.contains("onSetAnalyticsConsent"))
        // Consent also gates crash-report upload, so the copy
        // must say so; default stays OFF (checked only on an
        // explicit yes, never on unanswered).
        assertTrue(settings.contains("send crash reports"))
        assertTrue(
            settings.contains("checked = state.analyticsConsent == true"),
        )
        val vm = source("$base/viewmodel/SettingsViewModel.kt")
        assertTrue(vm.contains("settingsRepository.saveAnalyticsConsent(accepted)"))
    }

    private fun String.countOccurrences(needle: String): Int =
        split(needle).size - 1
}
