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
        compose.onNodeWithText("Live • News • Pakistan").assertIsDisplayed()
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
        assertTrue(
            liveInlineShowsLoading(
                hasUrl = false, Player.STATE_IDLE,
                hasError = false, firstFrameRendered = false,
            ),
        )
        assertTrue(
            liveInlineShowsLoading(
                hasUrl = true, Player.STATE_BUFFERING,
                hasError = false, firstFrameRendered = false,
            ),
        )
        // STATE_READY alone never clears the loader: READY on a
        // black picture keeps spinning until a frame renders.
        assertTrue(
            liveInlineShowsLoading(
                hasUrl = true, Player.STATE_READY,
                hasError = false, firstFrameRendered = false,
            ),
        )
        // Rendered first frame clears it; a later rebuffer spins
        // over the picture again.
        assertFalse(
            liveInlineShowsLoading(
                hasUrl = true, Player.STATE_READY,
                hasError = false, firstFrameRendered = true,
            ),
        )
        assertTrue(
            liveInlineShowsLoading(
                hasUrl = true, Player.STATE_BUFFERING,
                hasError = false, firstFrameRendered = true,
            ),
        )
        assertFalse(
            liveInlineShowsLoading(
                hasUrl = true, Player.STATE_BUFFERING,
                hasError = true, firstFrameRendered = false,
            ),
        )
    }

    @Test
    fun knownAudioOnlyIsTheOnlyReadyException() {
        // Tracks known, no video group: no frame will render.
        assertTrue(liveInlineKnownAudioOnly(trackGroupCount = 1, hasVideoGroup = false))
        // A video group present (even unselected) is failed
        // video, never audio-only; empty tracks prove nothing.
        assertFalse(liveInlineKnownAudioOnly(trackGroupCount = 2, hasVideoGroup = true))
        assertFalse(liveInlineKnownAudioOnly(trackGroupCount = 0, hasVideoGroup = false))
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
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS - 1,
                firstFrameRendered = false, hasError = false,
            ),
        )
        // No rendered frame in time — READY-but-black included,
        // since READY never sets the flag — times out to Retry.
        assertTrue(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS,
                firstFrameRendered = false, hasError = false,
            ),
        )
        // A rendered first frame or an existing error never
        // times out.
        assertFalse(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS * 4,
                firstFrameRendered = true, hasError = false,
            ),
        )
        assertFalse(
            liveInlineLoadTimedOut(
                LIVE_INLINE_FIRST_FRAME_TIMEOUT_MS * 4,
                firstFrameRendered = false, hasError = true,
            ),
        )
    }

    @Test
    fun firstFrameFlagWiringIsRenderedFrameNotReady() {
        // Source pin (same style as other lane tests): the flag
        // is set by onRenderedFirstFrame, reset per channel and
        // per load, and no reachedReady READY shortcut remains.
        val src = java.io.File(
            "src/main/kotlin/com/raddstream/app/ui/screens/LiveTvScreen.kt",
        ).readText()
        assertTrue(src.contains("override fun onRenderedFirstFrame()"))
        assertTrue(src.contains("var firstFrameRendered by remember"))
        assertFalse(src.contains("reachedReady"))
        // Reset on channel switch and on every load/retry.
        assertTrue(
            src.split("firstFrameRendered = false").size - 1 >= 2,
        )
    }

    // Mid-play stall policy tick with healthy defaults; each test
    // overrides only the truth it is about.
    private fun stallTick(
        policy: LiveInlineStallPolicy,
        nowMs: Long,
        positionMs: Long,
        playWhenReady: Boolean = true,
        isPlaying: Boolean = true,
        firstFrameRendered: Boolean = true,
        hasError: Boolean = false,
        videoExpected: Boolean = true,
        lastFrameAtMs: Long = nowMs,
    ): LiveInlineStallAction = policy.onTick(
        nowMs = nowMs,
        positionMs = positionMs,
        playWhenReady = playWhenReady,
        isPlaying = isPlaying,
        firstFrameRendered = firstFrameRendered,
        hasError = hasError,
        videoExpected = videoExpected,
        lastFrameAtMs = lastFrameAtMs,
    )

    @Test
    fun midPlayFrozenPlayheadReloadsOnceThenErrors() {
        val policy = LiveInlineStallPolicy()
        // Buffering after the first frame, playhead frozen: the
        // main player's 12 s stall window, then one reload.
        var action = LiveInlineStallAction.NONE
        for (t in 0L..12_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 60_000L,
                isPlaying = false,
            )
            if (t < 12_000L) assertEquals(LiveInlineStallAction.NONE, action)
        }
        assertEquals(LiveInlineStallAction.RELOAD, action)
        // Reload renders a frame but freezes again with no healthy
        // stretch between: error + Retry, not a second reload.
        assertEquals(
            LiveInlineStallAction.NONE,
            stallTick(
                policy, nowMs = 13_000L, positionMs = 60_000L,
                isPlaying = false, firstFrameRendered = false,
            ),
        )
        // First sighting after the reload (14 s) starts the new
        // clock, so the second stall lands at 26 s.
        for (t in 14_000L..26_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 60_000L,
                isPlaying = false,
            )
            if (t < 26_000L) assertEquals(LiveInlineStallAction.NONE, action)
        }
        assertEquals(LiveInlineStallAction.ERROR, action)
    }

    @Test
    fun midPlayVoiceWithoutVideoReloadsOnceThenErrors() {
        val policy = LiveInlineStallPolicy()
        // Audio clock advances, frame clock stuck at 1 s: freeze
        // at the main player's 4 s threshold.
        var action = LiveInlineStallAction.NONE
        for (t in 1_000L..5_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 60_000L + t,
                lastFrameAtMs = 1_000L,
            )
            if (t < 5_000L) assertEquals(LiveInlineStallAction.NONE, action)
        }
        assertEquals(LiveInlineStallAction.RELOAD, action)
        // Reload renders once (frame at 6 s) then freezes again:
        // a brief recovery is the same episode, so error.
        for (t in 6_000L..10_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 60_000L + t,
                lastFrameAtMs = 6_000L,
            )
            if (t < 10_000L) assertEquals(LiveInlineStallAction.NONE, action)
        }
        assertEquals(LiveInlineStallAction.ERROR, action)
    }

    @Test
    fun stallPolicyIgnoresAudioOnlyPauseStartAndError() {
        val policy = LiveInlineStallPolicy()
        // Audio-only channel: no frame will render, advancing
        // audio is healthy at any frame-clock age.
        for (t in 1_000L..60_000L step 1_000L) {
            assertEquals(
                LiveInlineStallAction.NONE,
                stallTick(
                    policy, nowMs = t, positionMs = 60_000L + t,
                    videoExpected = false, lastFrameAtMs = 1_000L,
                ),
            )
        }
        // Before the first frame the start timeout owns the wait;
        // over an error nothing fires.
        assertEquals(
            LiveInlineStallAction.NONE,
            stallTick(
                policy, nowMs = 120_000L, positionMs = 0L,
                firstFrameRendered = false,
            ),
        )
        assertEquals(
            LiveInlineStallAction.NONE,
            stallTick(
                policy, nowMs = 180_000L, positionMs = 0L,
                hasError = true,
            ),
        )
        // A long viewer pause spends no stall budget on resume.
        val paused = LiveInlineStallPolicy()
        assertEquals(
            LiveInlineStallAction.NONE,
            stallTick(paused, nowMs = 0L, positionMs = 10_000L),
        )
        for (t in 1_000L..60_000L step 1_000L) {
            assertEquals(
                LiveInlineStallAction.NONE,
                stallTick(
                    paused, nowMs = t, positionMs = 10_000L,
                    playWhenReady = false, isPlaying = false,
                ),
            )
        }
        assertEquals(
            LiveInlineStallAction.NONE,
            stallTick(
                paused, nowMs = 61_000L, positionMs = 10_000L,
                isPlaying = false,
            ),
        )
    }

    @Test
    fun sustainedHealthyAfterReloadEarnsNextReloadAndResetClears() {
        val policy = LiveInlineStallPolicy()
        // First stall -> reload.
        var action = LiveInlineStallAction.NONE
        for (t in 0L..12_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 60_000L,
                isPlaying = false,
            )
        }
        assertEquals(LiveInlineStallAction.RELOAD, action)
        // Reload recovers and plays healthily for a full stall
        // window: a later separate stall reloads again.
        for (t in 13_000L..26_000L step 1_000L) {
            assertEquals(
                LiveInlineStallAction.NONE,
                stallTick(
                    policy, nowMs = t,
                    positionMs = 60_000L + (t - 12_000L),
                ),
            )
        }
        // Playhead last advanced at 26 s, so this stall lands
        // at 38 s and reloads again instead of erroring.
        for (t in 27_000L..38_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 74_000L,
                isPlaying = false,
            )
            if (t < 38_000L) assertEquals(LiveInlineStallAction.NONE, action)
        }
        assertEquals(LiveInlineStallAction.RELOAD, action)
        // Reset (channel switch / viewer Retry) is a fresh episode.
        policy.reset()
        for (t in 40_000L..52_000L step 1_000L) {
            action = stallTick(
                policy, nowMs = t, positionMs = 74_000L,
                isPlaying = false,
            )
        }
        assertEquals(LiveInlineStallAction.RELOAD, action)
    }

    @Test
    fun midPlayStallWiringReloadsOnceThenErrorRetry() {
        // Source pin: the tick feeds the policy, RELOAD reuses the
        // load effect (retryTick), ERROR reuses error + Retry, and
        // the frame clock comes from rendered frames.
        val src = java.io.File(
            "src/main/kotlin/com/raddstream/app/ui/screens/LiveTvScreen.kt",
        ).readText()
        assertTrue(src.contains("stallPolicy.onTick("))
        assertTrue(src.contains("LiveInlineStallAction.RELOAD"))
        assertTrue(src.contains("LiveInlineStallAction.ERROR"))
        assertTrue(src.contains("setVideoFrameMetadataListener"))
        assertTrue(src.contains("stallPolicy.reset()"))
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
        assertEquals(1f to 1f, liveInlineFitFraction(Float.NaN))
        assertEquals(1f to 1f, liveInlineFitFraction(Float.POSITIVE_INFINITY))
    }

    @Test
    fun homeSearchChannelTapRouteLandsInline() {
        assertEquals("live_tv", Screen.LiveTv.createRoute())
        assertEquals("live_tv", Screen.LiveTv.createRoute("  "))
        val route = Screen.LiveTv.createRoute("stream/8?x")
        assertTrue(route.startsWith("live_tv?channel="))
        // Navigation percent-decodes the query value once before the
        // destination reads it; decodeChannel passes that through
        // (a second decode mangled '+' and "%20" in channel ids).
        assertEquals(
            "stream/8?x",
            Screen.LiveTv.decodeChannel(
                java.net.URLDecoder.decode(
                    route.substringAfter("channel="),
                    java.nio.charset.StandardCharsets.UTF_8.name(),
                ),
            ),
        )
    }
}
