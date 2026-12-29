@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.raddstream.app.player

import androidx.media3.exoplayer.DefaultRenderersFactory

/**
 * Native-crash safety (29 Dec 2026, build 884ee443): three SIGSEGVs on
 * the ExoPlayer playback thread seconds after a vidraft winner crowned.
 * The FFmpeg extension claims common audio (AAC included), so
 * EXTENSION_RENDERER_MODE_PREFER routed almost every title through
 * native FFmpeg even when the platform MediaCodec decoder handles it.
 *
 * Default is now platform-first (EXTENSION_RENDERER_MODE_ON): MediaCodec
 * decodes what it can, FFmpeg still claims the exotic formats the
 * platform cannot (AC-3/E-AC-3/DTS/TrueHD/MLP). FFmpeg-first is used
 * only for the one bounded software-decoder rescue after a real decode
 * failure, and resets on the next title load.
 */
internal object NativePlaybackSafety {
    fun extensionRendererMode(preferFfmpegAudio: Boolean): Int =
        if (preferFfmpegAudio) {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
        } else {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
        }
}
