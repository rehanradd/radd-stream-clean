package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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

    @Test
    fun retryRowClearsSeekbarTimeSeat() {
        // 31 Dec 2026 device flaw: Retry painted over the
        // "0:00 / 1:20:00" time seat. Portrait player pane
        // 412x232dp; the seekbar/time row owns the bottom
        // 54dp + 6dp padding, so the failure row's bottom must
        // end at or above 232-64dp.
        var density = 1f
        compose.setContent {
            density = LocalDensity.current.density
            RaddStreamTheme {
                Box(Modifier.width(412.dp).height(232.dp)) {
                    PlayerFailureActions(
                        onRetry = {},
                        onChangeQuality = {},
                    )
                }
            }
        }
        val retry = compose.onNodeWithText("Retry")
            .fetchSemanticsNode().boundsInRoot
        val change = compose.onNodeWithText("Change quality")
            .fetchSemanticsNode().boundsInRoot
        val seatTopPx = (232f - 64f) * density
        assertTrue(
            "Retry bottom ${retry.bottom} overlaps seekbar seat top $seatTopPx",
            retry.bottom <= seatTopPx + 1f,
        )
        assertTrue(
            "Change bottom ${change.bottom} overlaps seekbar seat top $seatTopPx",
            change.bottom <= seatTopPx + 1f,
        )
    }
}
