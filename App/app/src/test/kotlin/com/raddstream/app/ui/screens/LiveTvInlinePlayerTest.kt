package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.ui.theme.RaddStreamTheme
import androidx.media3.common.Player
import com.raddstream.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        // APK4634: loading overlay while resolving, never bare black.
        compose.onNodeWithTag("liveTv_inlineLoading").assertIsDisplayed()
        compose.onNodeWithTag("liveTv_inlineName").assertIsDisplayed()
        compose.onNodeWithText("Live • News • Pakistan • Urdu").assertIsDisplayed()
        compose.onNodeWithTag("liveTv_inlineFullscreen").performClick()
        assertEquals(1, fullscreen)
    }

    @Test
    fun videoTapNeverOpensFullscreenOnlyButtonDoes() {
        val channel = LiveTvChannel(
            id = 8, name = "Grace TV", category = "religious", country = "IN",
            language = "english", logoUrl = "", streamId = "stream-8",
        )
        var fullscreen = 0
        compose.setContent {
            RaddStreamTheme {
                LiveTvInlinePlayer(channel = channel, url = null, onFullscreen = { fullscreen++ })
            }
        }
        compose.onNodeWithTag("liveTv_inlinePlayer").performClick()
        assertEquals(0, fullscreen)
        compose.onNodeWithTag("liveTv_inlineFullscreen").performClick()
        assertEquals(1, fullscreen)
    }

    @Test
    fun loadingOverlayTruthTable() {
        assertTrue(liveInlineShowsLoading(hasUrl = false, Player.STATE_IDLE, hasError = false))
        assertTrue(liveInlineShowsLoading(hasUrl = true, Player.STATE_BUFFERING, hasError = false))
        assertFalse(liveInlineShowsLoading(hasUrl = true, Player.STATE_READY, hasError = false))
        assertFalse(liveInlineShowsLoading(hasUrl = true, Player.STATE_BUFFERING, hasError = true))
    }

    @Test
    fun homeSearchChannelTapRouteLandsInline() {
        assertEquals("live_tv", Screen.LiveTv.createRoute())
        assertEquals("live_tv", Screen.LiveTv.createRoute("  "))
        val route = Screen.LiveTv.createRoute("stream/8?x")
        assertTrue(route.startsWith("live_tv?channel="))
        assertEquals("stream/8?x", Screen.LiveTv.decodeChannel(route.substringAfter("channel=")))
    }
}
