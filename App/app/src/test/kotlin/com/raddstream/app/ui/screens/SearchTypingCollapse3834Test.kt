package com.raddstream.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 3843: epoch reseeds only on external set; lagging echoes never collapse typing. */
@RunWith(RobolectricTestRunner::class)
class SearchTypingCollapse3834Test {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun laggingEchoIgnoredAndExternalEpochReseeds() {
        var query by mutableStateOf("")
        var epoch by mutableLongStateOf(0L)
        compose.setContent {
            RaddStreamTheme {
                SearchField(query = query, queryEpoch = epoch, onQueryChanged = { query = it }, onSubmit = {})
            }
        }
        compose.onNodeWithContentDescription("Search movies and shows").performTextInput("bandaa")
        compose.onNodeWithText("bandaa").assertIsDisplayed()
        // Lagging/normalized echo, same epoch: field must not collapse.
        compose.runOnIdle { query = "ban" }
        compose.onNodeWithText("bandaa").assertIsDisplayed()
        // Genuine external set bumps epoch and reseeds, even to a shorter prefix.
        compose.runOnIdle { query = "band"; epoch += 1 }
        compose.onNodeWithText("band").assertIsDisplayed()
    }
}
