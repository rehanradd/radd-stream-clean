package com.raddstream.app.player

import androidx.media3.exoplayer.DefaultRenderersFactory
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 884ee443 native SIGSEGV: platform decoder first by default. */
class NativePlaybackSafetyTest {

    @Test
    fun platformFirstAlwaysRescueNeverReentersPrefer() {
        assertEquals(
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            NativePlaybackSafety.extensionRendererMode(preferFfmpegAudio = false),
        )
        // Rescue rebuilds fresh but stays platform-first: PREFER is
        // the exact native path that SIGSEGV'd on common formats.
        assertEquals(
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            NativePlaybackSafety.extensionRendererMode(preferFfmpegAudio = true),
        )
    }

    @Test
    fun noPlayerBuildHardcodesFfmpegPrefer() {
        val root = File("src/main/kotlin/com/raddstream/app")
        val offenders = root.walkTopDown()
            .filter { it.extension == "kt" && it.name != "NativePlaybackSafety.kt" }
            .filter { it.readText().contains("EXTENSION_RENDERER_MODE_PREFER") }
            .map { it.name }
            .toList()
        assertTrue("hardcoded FFmpeg PREFER in: " + offenders, offenders.isEmpty())
    }

    @Test
    fun bufferCapsStayInsideNativeSafetyBounds() {
        assertTrue(PlayerBuffering.MAX_BUFFER_MS <= 120_000)
        assertTrue(PlayerBuffering.TARGET_BUFFER_BYTES_STRONG <= 64 * 1024 * 1024)
        assertTrue(PlayerBuffering.TARGET_BUFFER_BYTES_STRONG > 0)
    }
}
