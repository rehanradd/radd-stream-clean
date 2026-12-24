package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.SetupUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Panel onboarding/welcome words were stored and brand-cleaned but
 * never painted (23 Dec 2026). First-open Setup now paints them:
 * first-setup words win, welcome words are the fallback, and a blank
 * panel keeps the simple built-ins.
 */
@RunWith(RobolectricTestRunner::class)
class OnboardingPanelPaintTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun blankPanelKeepsSimpleBuiltIns() {
        val words = onboardingWords(AppDesignTokens(), "Radd Stream")
        assertEquals("Welcome to Radd Stream", words.title)
        assertEquals("Tap Play to watch now. Tap Download to watch without internet.", words.text)
        assertEquals("Continue", words.button)
    }

    @Test
    fun welcomeWordsPaintWhenFirstSetupBlank() {
        val words = onboardingWords(
            AppDesignTokens(
                welcomeTitle = "Hello friend",
                welcomeText = "Movies for the whole family.",
            ),
            "Radd Stream",
        )
        assertEquals("Hello friend", words.title)
        assertEquals("Movies for the whole family.", words.text)
        assertEquals("Continue", words.button)
    }

    @Test
    fun firstSetupWordsWinOverWelcome() {
        val words = onboardingWords(
            AppDesignTokens(
                welcomeTitle = "Hello friend",
                welcomeText = "Movies for the whole family.",
                onboardingTitle = "Start watching",
                onboardingText = "Pick a movie and press play.",
                onboardingButton = "Get Started",
            ),
            "Radd Stream",
        )
        assertEquals("Start watching", words.title)
        assertEquals("Pick a movie and press play.", words.text)
        assertEquals("Get Started", words.button)
    }

    @Test
    fun setupScreenPaintsPanelWords() {
        compose.setContent {
            RaddStreamTheme(
                design = AppDesignTokens(
                    onboardingTitle = "Start watching",
                    onboardingText = "Pick a movie and press play.",
                    onboardingButton = "Get Started",
                ),
            ) {
                SetupScreenContent(
                    state = SetupUiState(isConnected = true),
                    onServerUrlChanged = {},
                    onTestConnection = {},
                    onRetryDefault = {},
                    onRevealUrlField = {},
                    onConnected = {},
                    onContinue = {},
                )
            }
        }
        compose.onNodeWithText("Start watching").assertIsDisplayed()
        compose.onNodeWithText("Pick a movie and press play.").assertIsDisplayed()
        compose.onNodeWithText("Get Started").assertIsDisplayed()
        compose.onNodeWithText("Continue").assertDoesNotExist()
    }
}
