package com.raddstream.app.player

/**
 * MX idea #3 (2026-11-19): which video decoder the player is built with —
 * MX's top-right HW/SW switch, one tap in the player chrome.
 *
 * [HARDWARE] is the shipped default: the device's own MediaCodec decoders,
 * which is what Media3 picks on its own. [SOFTWARE] rebuilds the player
 * with a MediaCodecSelector that only offers software decoders
 * (`OMX.google.*` / `c2.android.*`) — the fix for a title the hardware
 * decoder shows as green blocks, a black screen, or stutter.
 *
 * [HARDWARE_PLUS] is MX HW+: hardware decoders with Media3 decoder
 * fallback enabled, so a failing hardware codec falls through to the
 * next decoder instead of erroring.
 *
 * The FFmpeg audio extension is platform-first (ON) in both modes: it is audio-only
 * (AC-3 / E-AC-3 / DTS / TrueHD / MLP), and the automatic software retry
 * from MX idea #1 depends on it. This switch moves the VIDEO decoder path;
 * the audio path is the same in both modes. That is also why the switch is
 * always visible: a software MediaCodec video decoder exists on every
 * certified device, so SW is meaningful even on a build without the FFmpeg
 * AAR.
 */
enum class DecoderMode {
    HARDWARE,
    HARDWARE_PLUS,
    SOFTWARE,
    ;

    /** The other mode — the failover target, and what the chip toggles to. */
    fun other(): DecoderMode = if (this == SOFTWARE) HARDWARE else SOFTWARE

    /** MX top-bar label: HW / HW+ / SW. */
    val label: String get() = when (this) {
        HARDWARE -> "HW"; HARDWARE_PLUS -> "HW+"; SOFTWARE -> "SW"
    }

    companion object {
        /** Storage contract: an unknown or absent name is the mode nobody opted into. */
        fun fromName(name: String?): DecoderMode =
            entries.firstOrNull { it.name == name } ?: HARDWARE

        /**
         * Software decoding is a per-title rescue, never a standing
         * preference (30 Dec 2026): a title the hardware decoder
         * choked on says nothing about the next title, and a
         * persisted SW silently taxed every later title's CPU —
         * freeze/voice-without-video on exactly the low-end phones
         * SW was meant to rescue. So SW is never written to storage
         * and a legacy stored SW reads back as hardware; HW/HW+
         * persist as chosen. The live session keeps SW until the
         * title changes (PlaybackService resets it on a new title).
         */
        fun persistedName(mode: DecoderMode): String =
            if (mode == SOFTWARE) HARDWARE.name else mode.name

        /** The mode a stored name may restore: never software. */
        fun fromPersistedName(name: String?): DecoderMode =
            fromName(name).takeIf { it != SOFTWARE } ?: HARDWARE

        /**
         * Software-decode height cap: platform SW decoders stutter
         * or drop frames above 720p on low-end phones, and a stall
         * step-down then chases a decoder problem with network
         * remedies. In SW the ABR pin caps at 720p (a sole taller
         * variant still plays — Media3's constraint is a ceiling
         * with a fallback, never a black screen); hardware is
         * uncapped here, the band pin alone governs it.
         */
        const val SOFTWARE_MAX_HEIGHT: Int = 720

        /** [height] under [mode]'s cap; null height in SW caps at the ceiling. */
        fun cappedHeight(mode: DecoderMode, height: Int?): Int? = when {
            mode != SOFTWARE -> height
            height == null -> SOFTWARE_MAX_HEIGHT
            else -> minOf(height, SOFTWARE_MAX_HEIGHT)
        }

        /** A (maxWidth, maxHeight) ABR constraint under [mode]'s cap. */
        fun cappedConstraint(
            mode: DecoderMode,
            size: Pair<Int, Int>?,
        ): Pair<Int, Int>? {
            if (mode != SOFTWARE) return size
            val height = cappedHeight(mode, size?.second) ?: SOFTWARE_MAX_HEIGHT
            return (size?.first ?: Int.MAX_VALUE) to height
        }
    }
}
