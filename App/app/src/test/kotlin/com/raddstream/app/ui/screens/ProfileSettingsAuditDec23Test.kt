package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.accountOverviewInitialState
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Profile/Settings audit (23 Dec 2026). Three flaws pinned:
 * 1. Settings search returned No results for the exact painted words of
 *    several cards ("Wi-Fi sharing", "Contact us", "Advanced settings",
 *    "Privacy", "Auto PiP", "Auto-play next episode", ...).
 * 2. Profile painted the Guest card for a signed-in viewer until the
 *    signed-in flow emitted (initial state was not loading).
 * 3. Decorative row icons spoke "Settings"/"Profile"/"Chevron right"/
 *    "User" on every row, over the row's own label.
 */
class ProfileSettingsAuditDec23Test {

    private fun matches(query: String, keywords: List<String>): Boolean =
        settingsQueryMatches(query, keywords)

    @Test
    fun settingsSearchFindsEveryPaintedCardTitle() {
        val cases = listOf(
            "What you watch" to settingsSearchContentPreferenceKeywords,
            "Languages" to settingsSearchLanguagesKeywords,
            "Screen" to settingsSearchDisplayKeywords,
            "Sound" to settingsSearchAudioKeywords,
            "Player" to settingsSearchPlayerKeywords,
            "Kids Lock" to settingsSearchKidsLockKeywords,
            "Watch history" to settingsSearchWatchHistoryKeywords,
            "Saved videos" to settingsSearchOfflineKeywords,
            "Wi-Fi sharing" to settingsSearchShareKeywords,
            "Premium" to settingsSearchVipKeywords,
            "Account" to settingsSearchAccountKeywords,
            "Help" to settingsSearchHelpKeywords,
            "Contact us" to settingsSearchContactKeywords,
            "Disclaimer" to settingsSearchDisclaimerKeywords,
            "Privacy" to settingsSearchPrivacyKeywords,
            "Help fix broken videos" to settingsSearchProbeKeywords,
            "About" to settingsSearchAboutKeywords,
            "More settings" to settingsSearchAdvancedKeywords,
        )
        for ((query, keywords) in cases) {
            assertTrue("search \"$query\" must find its card", matches(query, keywords))
        }
    }

    @Test
    fun settingsSearchFindsPaintedRowLabels() {
        val cases = listOf(
            "Posters on mobile data" to settingsSearchDisplayKeywords,
            "Keep short previews" to settingsSearchDisplayKeywords,
            "Data used" to settingsSearchDisplayKeywords,
            "Sound level" to settingsSearchAudioKeywords,
            "boost" to settingsSearchAudioKeywords,
            "Auto-play next episode" to settingsSearchPlayerKeywords,
            "Auto-play Home previews" to settingsSearchPlayerKeywords,
            "Small window" to settingsSearchPlayerKeywords,
            "pip" to settingsSearchPlayerKeywords,
            "small window" to settingsSearchPlayerKeywords,
            "Quality" to settingsSearchPlayerKeywords,
            "Subtitle size" to settingsSearchPlayerKeywords,
            "Download only on Wi-Fi" to settingsSearchOfflineKeywords,
            "Delete watched downloads" to settingsSearchOfflineKeywords,
            "Auto next episode" to settingsSearchOfflineKeywords,
            "Most auto downloads" to settingsSearchOfflineKeywords,
            "storage" to settingsSearchOfflineKeywords,
            "Share downloads on Wi-Fi" to settingsSearchShareKeywords,
            "sharing" to settingsSearchShareKeywords,
            "Share counts" to settingsSearchPrivacyKeywords,
            "Help keep playback smooth" to settingsSearchProbeKeywords,
            "Sign out" to settingsSearchAccountKeywords,
            "Diagnostics" to settingsSearchDiagnosticsKeywords,
            "Internal test" to settingsSearchDiagnosticsKeywords,
            // Lane 7: painted labels/defaults that returned No results.
            "Page auto scroll" to settingsSearchPlayerKeywords,
            "auto scroll" to settingsSearchPlayerKeywords,
            "Subtitle black background" to settingsSearchPlayerKeywords,
            "Hindi" to settingsSearchLanguagesKeywords,
            "English CC" to settingsSearchLanguagesKeywords,
            "View downloads" to settingsSearchOfflineKeywords,
            "Auto episodes at night only" to settingsSearchOfflineKeywords,
            "Count plays" to settingsSearchPrivacyKeywords,
            "Delete small file" to settingsSearchProbeKeywords,
            "More video types" to settingsSearchAboutKeywords,
            "Sign up" to settingsSearchAccountKeywords,
            "Recovery code" to settingsSearchAccountKeywords,
        )
        for ((query, keywords) in cases) {
            assertTrue("search \"$query\" must find its row", matches(query, keywords))
        }
    }

    @Test
    fun diagnosticsSearchFindsAboutOnlyWhileRowShown() {
        assertTrue(settingsShowAbout("Diagnostics", showDiagnostics = true))
        assertTrue(settingsShowAbout("Internal test", showDiagnostics = true))
        assertFalse(settingsShowAbout("Diagnostics", showDiagnostics = false))
        assertFalse(settingsShowAbout("Internal test", showDiagnostics = false))
        assertTrue(settingsShowAbout("About", showDiagnostics = false))
        assertTrue(settingsShowAbout("", showDiagnostics = false))
    }

    @Test
    fun settingsSearchNoMatchStillMatchesNothing() {
        val all = listOf(
            settingsSearchContentPreferenceKeywords, settingsSearchLanguagesKeywords,
            settingsSearchDisplayKeywords, settingsSearchAudioKeywords,
            settingsSearchPlayerKeywords, settingsSearchKidsLockKeywords,
            settingsSearchWatchHistoryKeywords, settingsSearchOfflineKeywords,
            settingsSearchShareKeywords, settingsSearchVipKeywords,
            settingsSearchAccountKeywords, settingsSearchHelpKeywords,
            settingsSearchContactKeywords, settingsSearchDisclaimerKeywords,
            settingsSearchPrivacyKeywords, settingsSearchProbeKeywords,
            settingsSearchAboutKeywords, settingsSearchAdvancedKeywords,
        )
        assertTrue(all.none { matches("zzznope", it) })
    }

    @Test
    fun profileStartsLoadingNeverAsGuest() {
        assertTrue(accountOverviewInitialState.isLoading)
        assertFalse(accountOverviewInitialState.signedIn)
        assertTrue(accountOverviewInitialState.loadError == null)
    }

    @Test
    fun decorativeRowIconsStaySilent() {
        for (name in listOf("ProfileScreen.kt", "SettingsScreen.kt")) {
            val source = screenSource(name)
            for (spoken in listOf("Chevron right", "User")) {
                assertFalse(
                    "$name still speaks decorative \"$spoken\"",
                    source.contains("contentDescription = \"$spoken\""),
                )
            }
        }
        assertFalse(
            screenSource("ProfileScreen.kt").contains("contentDescription = \"Profile\""),
        )
        assertFalse(
            screenSource("SettingsScreen.kt").contains("contentDescription = \"Settings\""),
        )
    }

    private fun screenSource(name: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                return File(
                    dir,
                    "App/app/src/main/kotlin/com/raddstream/app/ui/screens/$name",
                ).readText()
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }
}
