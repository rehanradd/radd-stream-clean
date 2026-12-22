package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Lane 8 (23 Dec 2026): History painted "Nothing watched yet" before
 * the first DB emission (initial empty list). Loading must not claim
 * empty; the empty state is only for a loaded, truly empty history.
 * The back arrow stays available in both states.
 */
@RunWith(RobolectricTestRunner::class)
class WatchHistoryLoadingTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun loadingDoesNotClaimEmpty() {
        compose.setContent {
            RaddStreamTheme {
                WatchHistoryContent(
                    rows = emptyList(),
                    isLoading = true,
                    onBackClick = {},
                    onClearAll = {},
                    onRemove = {},
                    onPostClick = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Nothing watched yet").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test
    fun loadedEmptyShowsEmptyState() {
        compose.setContent {
            RaddStreamTheme {
                WatchHistoryContent(
                    rows = emptyList(),
                    isLoading = false,
                    onBackClick = {},
                    onClearAll = {},
                    onRemove = {},
                    onPostClick = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Nothing watched yet").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }
}
