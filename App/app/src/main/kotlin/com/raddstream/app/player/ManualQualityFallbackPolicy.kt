package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/**
 * Owner rule (23 Dec 2026): quality is the wish, watching is the need.
 * A manual 1080p pick that is not offered, has no working recipe/host,
 * or shows no first frame inside [STEP_DOWN_AFTER_MS] shifts to the
 * highest lower available quality with a small message. It never sits
 * on Loading waiting for a quality that may not exist. Each step goes
 * strictly lower, so the chain always ends; the lowest band keeps the
 * existing silent host/wave fallback and honest error card.
 */
object ManualQualityFallbackPolicy {
    const val STEP_DOWN_AFTER_MS: Long = 8_000L

    fun lowerBandsDescending(requested: String?, available: List<String>): List<String> {
        val wanted = QualityCategory.heightOf(requested) ?: return emptyList()
        return available
            .mapNotNull { band -> QualityCategory.heightOf(band)?.let { band to it } }
            .filter { it.second < wanted }
            .distinctBy { it.second }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    fun nextLower(requested: String?, available: List<String>): String? =
        lowerBandsDescending(requested, available).firstOrNull()

    /**
     * Expanded rungs share one handle: a band pick on the active
     * handle only pins a variant, it never replaces a black
     * progressive file already loading. No first frame + a real
     * band/Auto change must re-mint at the picked band; a rendered
     * frame keeps the pin-only switch (no reload disruption).
     */
    fun shouldRemintSameHandle(
        renderedFirstFrame: Boolean,
        previousBand: String?,
        previousAuto: Boolean,
        targetBand: String?,
        targetAuto: Boolean,
    ): Boolean =
        !renderedFirstFrame &&
            (previousAuto != targetAuto ||
                !previousBand.equals(targetBand, ignoreCase = true))

    fun message(requested: String, actual: String): String =
        "$requested not available, playing $actual"

    /** No first frame in time: the band is slow, not missing. */
    fun slowMessage(requested: String, actual: String): String =
        "$requested is slow. Playing $actual."

    /**
     * The band a toast may name: the band the mint ACTUALLY asked
     * for, never the rung the viewer wished for. A 720p pick whose
     * mint landed a 540p variant (or a step-down whose lower mint
     * landed lower still) used to toast the wish while a different
     * band loaded. Null/blank mint truth falls back to the rung
     * band the plan was built for — never a guess beyond that.
     */
    fun actualBand(mintedBand: String?, fallbackBand: String): String =
        mintedBand?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackBand

    /** Step-down toast naming the actual minted band. */
    fun stepDownMessage(requested: String, mintedBand: String?, fallbackBand: String, slow: Boolean): String {
        val actual = actualBand(mintedBand, fallbackBand)
        return if (slow) slowMessage(requested, actual) else message(requested, actual)
    }

    /**
     * Fire-time decision for the 8 s no-first-frame step-down.
     * Auto never steps here (its ceiling/winner lock owns Auto);
     * a rendered frame or a moving picture means the pick worked
     * (pin-only variant switches never refire onRenderedFirstFrame);
     * a deliberate pause is not slowness; the lowest band has no
     * lower step, so silent host fallback and then the error card
     * (Retry + Change quality) own it.
     */
    fun shouldStepDown(
        auto: Boolean,
        bandStillCurrent: Boolean,
        renderedFrameSinceArm: Boolean,
        isPlaying: Boolean,
        playWhenReady: Boolean,
        hasLower: Boolean,
    ): Boolean =
        !auto && bandStillCurrent && !renderedFrameSinceArm &&
            !isPlaying && playWhenReady && hasLower

    /**
     * Exactly-once toast per step (1080->720 speaks once, then
     * 720->540 speaks once) until a fresh viewer pick resets it.
     * The service refused-band path and this timer can both notice
     * the same step; only the first one speaks.
     */
    class StepDownToastGate {
        private val shown = mutableSetOf<String>()
        fun tryShow(from: String, to: String): Boolean =
            shown.add("${from.lowercase()}->${to.lowercase()}")
        fun reset() = shown.clear()
    }
}
