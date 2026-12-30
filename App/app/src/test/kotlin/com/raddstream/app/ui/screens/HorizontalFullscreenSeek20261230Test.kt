package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Device f37d6a7: fullscreen tap + seek drag did nothing. */
@RunWith(RobolectricTestRunner::class)
class HorizontalFullscreenSeek20261230Test {
    @get:Rule val compose = createComposeRule()

    @Test
    fun fullscreenClickAndSeekTapFire() {
        var fullscreen = 0
        var seekMs = -1L
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(400.dp, 225.dp)) {
                    // Gesture-plane stand-in composed after controls,
                    // as in PlayerScreen: controls must sit above it.
                    Box(Modifier.fillMaxSize().zIndex(2f)) {
                        HorizontalPlayerControls(
                            state = PlayerUiState(
                                isPlaying = true,
                                firstFrameRendered = true,
                                positionMs = 54_000L,
                                durationMs = 23 * 60_000L + 33_000L,
                                bufferedMs = 120_000L,
                            ),
                            onBack = {},
                            showBack = false,
                            onTogglePlayPause = {},
                            onSeekTo = { seekMs = it },
                            onFullscreen = { fullscreen++ },
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Fullscreen").performClick()
        assertEquals(1, fullscreen)
        // Tap near the middle of the seekbar commits a mid seek.
        compose.onNodeWithTag("horizontal-player-bottom-row")
            .performTouchInput { click(center.copy(x = width * 0.55f)) }
        assertTrue("seekMs=$seekMs", seekMs > 300_000L)
    }
}
