package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * No-card player rule: after all copies truly fail, only a simple
 * bottom Retry + Change quality row shows — no Dialog/Surface card,
 * no warning icon, no "Can't play" / "Taking too long" title or
 * message. Both callbacks must still fire.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerFailureActionsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun retryAndChangeQualityShowAndFireWithoutCardText() {
        var retryFired = false
        var qualityFired = false
        compose.setContent {
            RaddStreamTheme {
                PlayerFailureActions(
                    onRetry = { retryFired = true },
                    onChangeQuality = { qualityFired = true },
                )
            }
        }
        compose.onNodeWithText("Retry").assertIsDisplayed().performClick()
        compose.onNodeWithText("Change quality").assertIsDisplayed().performClick()
        assertTrue("Retry callback must fire", retryFired)
        assertTrue("Change quality callback must fire", qualityFired)
        compose.onNodeWithText("Can't play this. Try another quality.").assertDoesNotExist()
        compose.onNodeWithText("This is taking too long.").assertDoesNotExist()
    }

    @Test
    fun retryOnlyWhenNoQualityRows() {
        compose.setContent {
            RaddStreamTheme {
                PlayerFailureActions(onRetry = {})
            }
        }
        compose.onNodeWithText("Retry").assertIsDisplayed()
        compose.onNodeWithText("Change quality").assertDoesNotExist()
    }
}
