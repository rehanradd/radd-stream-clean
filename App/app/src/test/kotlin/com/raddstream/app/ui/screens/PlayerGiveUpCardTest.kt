package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.raddstream.app.player.HandoffWhy
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Screenshot pass 3, issue 7 (30 Nov 2026): the player timeout dialog's
 * "Back to details" link did not navigate on the device — only the
 * player's back arrow did. The two call the same function
 * (`navController.popBackStack()` via `onBackClick`), so the wiring is
 * pinned here instead of in the dialog: the card shows the action
 * second (right after Retry, above the alternates, so it is reachable
 * on a short landscape screen), and tapping it fires the callback.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerGiveUpCardTest {

    @get:Rule
    val compose = createComposeRule()

    private var backToDetailsFired = false

    private fun card() {
        backToDetailsFired = false
        compose.setContent {
            RaddStreamTheme {
                GiveUpCard(
                    message = "The video is taking a while to start.",
                    why = HandoffWhy.START_TIMEOUT,
                    onRetry = {},
                    onExternal = {},
                    onDismiss = {},
                    onBackToDetails = { backToDetailsFired = true },
                    onTryAnother = {},
                    onChangeQuality = {},
                    onPlaySomething = {},
                )
            }
        }
    }

    @Test
    fun backToDetailsIsDisplayedAndFiresItsCallback() {
        card()
        compose.onNodeWithText("Back to details").assertIsDisplayed()
        compose.onNodeWithText("Back to details").performClick()
        assertTrue("Tapping Back to details must fire onBackToDetails", backToDetailsFired)
    }

    @Test
    fun retryAndChangeQualityAreFullWidthNotTruncated() {
        // 3777: half-width Ellipsis rows clipped "Change quality".
        card()
        val retry = compose.onNodeWithText("Retry same copy").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val change = compose.onNodeWithText("Change quality").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Change quality must stack below Retry", change.top > retry.top)
        assertTrue(
            "Change quality label must not be squeezed into a half row",
            change.width > retry.width * 0.8f,
        )
    }

    @Test
    fun allActionsDisplayedWithoutScroll() {
        // 3797: Retry / Change quality / Back + compact secondaries
        // all on the card at once, nothing below a scroll fold.
        card()
        listOf(
            "Retry same copy", "Change quality", "Back to details",
            "Next print", "Keep waiting",
        ).forEach { compose.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun backToDetailsSitsSecondAfterRetry() {
        card()
        val retryTop = compose.onNodeWithText("Retry same copy").fetchSemanticsNode().boundsInRoot.top
        val backTop = compose.onNodeWithText("Back to details").fetchSemanticsNode().boundsInRoot.top
        val anotherTop = compose.onNodeWithText("Next print").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Back to details must sit below Retry", backTop > retryTop)
        assertTrue("Back to details must sit above Next print", backTop < anotherTop)
    }
}
