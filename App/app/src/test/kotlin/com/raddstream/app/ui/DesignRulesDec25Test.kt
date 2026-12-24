package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner design rules 25 Dec 2026 (01:57 PKT): mono only for necessary
 * numbers/time, no pill badges / repetitive labels / random header
 * words, design-system tokens, showcase Play/Download, jade accent,
 * consistent icons, animation only as feedback, specific headline.
 * Exact-mockup screens (Home v4, Detail v8, More, download cards) are
 * not pinned here — their decided structure is untouched by this lane.
 */
class DesignRulesDec25Test {
    private fun src(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
        return candidates.first { it.isFile }.readText()
    }

    private fun ui(path: String) =
        src("app/src/main/kotlin/com/raddstream/app/ui/$path")

    @Test fun setupShowsPlayAndDownloadNotPillBadges() {
        val setup = ui("screens/SetupScreen.kt")
        assertTrue(setup.contains("Tap Play to watch now. Tap Download to watch without internet."))
        assertFalse(setup.contains("ic_action_film to \"Movies\""))
    }

    @Test fun sectionHeaderHasNoEyebrow() {
        val common = ui("components/CommonUi.kt")
        assertFalse(common.contains("eyebrow: String?"))
        assertFalse(common.contains("letterSpacing = 0.18.em"))
    }

    @Test fun adCardHasOneLabel() {
        val ad = ui("components/AdCard.kt")
        assertTrue(ad.contains("text = \"Advertisement\""))
        assertFalse(ad.contains("text = \"Ad\""))
        assertFalse(ad.contains("AdPlacements.label(placement)"))
    }

    @Test fun vipMonoOnlyForNumbersAndCopyIsJade() {
        val vip = ui("screens/VipUpgradeScreen.kt")
        assertFalse(vip.contains("bodyMedium.copy(fontFamily = FontFamily.Monospace)"))
        assertTrue(vip.contains("if (value.isBlank()) MaterialTheme.typography.bodyLarge"))
    }

    @Test fun settingsGroupTitleHasNoWideLetterSpacing() {
        val settings = ui("screens/SettingsScreen.kt")
        assertFalse(settings.contains("settingsGroupTitleStyle.copy(letterSpacing"))
        assertTrue(settings.contains("Modifier.size(RaddTokens.Icon.Lg)"))
    }
}
