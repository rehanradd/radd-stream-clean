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
import androidx.compose.ui.test.assertDoesNotExist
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
    fun resolveFailureShowsErrorAndRetryNotEndlessLoading() {
        val channel = LiveTvChannel(
            id = 9, name = "PTV Sports", category = "sports", country = "PK",
            language = "urdu", logoUrl = "", streamId = "stream-9",
        )
        var retries = 0
        compose.setContent {
            RaddStreamTheme {
                LiveTvInlinePlayer(
                    channel = channel,
                    url = null,
                    resolveFailed = true,
                    onRetry = { retries++ },
                )
            }
        }
        compose.onNodeWithTag("liveTv_inlineLoading").assertDoesNotExist()
        compose.onNodeWithTag("liveTv_inlineError").assertIsDisplayed()
        compose.onNodeWithTag("liveTv_inlineRetry").performClick()
        assertEquals(1, retries)
        // Fullscreen door stays icon-only and present on error too.
        compose.onNodeWithTag("liveTv_inlineFullscreen").assertIsDisplayed()
    }

    @Test
    fun firstFrameTimeoutTruthTable() {
        assertFalse(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS - 1, reachedReady = false,
                hasError = false,
            ),
        )
        assertTrue(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS, reachedReady = false,
                hasError = false,
            ),
        )
        // A real first frame or an existing error never times out.
        assertFalse(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS * 4, reachedReady = true,
                hasError = false,
            ),
        )
        assertFalse(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS * 4, reachedReady = false,
                hasError = true,
            ),
        )
    }

    @Test
    fun fitFractionPillarboxesAndLetterboxesNeverCrops() {
        // 16:9 in the 16:9 mockup frame fills it exactly.
        assertEquals(1f to 1f, liveInlineFitFraction(16f / 9f))
        // 4:3 SD (Grace) pillarboxes: full height, narrower width.
        val (sdWidth, sdHeight) = liveInlineFitFraction(4f / 3f)
        assertEquals(0.75f, sdWidth, 0.001f)
        assertEquals(1f, sdHeight, 0.001f)
        // Wider than 16:9 letterboxes: full width, shorter height.
        val (wideWidth, wideHeight) = liveInlineFitFraction(21f / 9f)
        assertEquals(1f, wideWidth, 0.001f)
        assertEquals(0.762f, wideHeight, 0.001f)
        // Unknown/invalid aspect fills until the video size lands.
        assertEquals(1f to 1f, liveInlineFitFraction(null))
        assertEquals(1f to 1f, liveInlineFitFraction(0f))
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
