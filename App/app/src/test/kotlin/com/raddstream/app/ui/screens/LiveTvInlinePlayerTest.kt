package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Inline Live TV (owner, 24 Dec 2026): horizontal player + metadata + fullscreen door. */
@RunWith(RobolectricTestRunner::class)
class LiveTvInlinePlayerTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun inlinePlayerShowsNameMetaAndFullscreen() {
        val channel = LiveTvChannel(
            id = 7, name = "Geo News", category = "news", country = "PK",
            language = "urdu", logoUrl = "", streamId = "stream-7",
        )
        var fullscreen = 0
        compose.setContent {
            RaddStreamTheme {
                // url null = still resolving: no ExoPlayer in the test,
                // metadata + fullscreen door must already be there.
                LiveTvInlinePlayer(channel = channel, url = null, onFullscreen = { fullscreen++ })
            }
        }
        compose.onNodeWithTag("liveTv_inlineName").assertIsDisplayed()
        compose.onNodeWithText("News · Pakistan · Urdu").assertIsDisplayed()
        compose.onNodeWithTag("liveTv_inlineFullscreenPill").performClick()
        assertEquals(1, fullscreen)
    }
}
