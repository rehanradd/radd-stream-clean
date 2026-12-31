package com.raddstream.app.player

/**
 * Single source of truth for player orientation (28 Dec 2026).
 *
 * Bug this fixes: clicking Play flipped landscape, then back to the
 * horizontal (portrait mini) shape. Four writers raced on entry —
 * the PiP effect and the `state.orientation` effect both re-asserted
 * the ViewModel's stale/default orientation (LANDSCAPE) on first
 * composition, while the entry/shape effects asserted the shape's
 * orientation (horizontal = portrait). Whichever ran last won, and
 * the viewer saw both.
 *
 * Rule now: the SHAPE decides, unless the viewer explicitly flipped
 * with the rotate control ([manual] = true, set only by
 * `toggleOrientation`). A stale/default orientation value with
 * [manual] = false is ignored, so first composition already asks
 * for the shape's orientation and there is nothing to flip back
 * from. Any shape change re-aligns through [forShape] and clears
 * the manual flag (the ViewModel's `setOrientation` does that), so
 * collapse-to-horizontal is portrait and expand is landscape again.
 */
object PlayerOrientationPolicy {

    /** Orientation a shape asks for on its own: horizontal mini
     *  shape is portrait; the full (non-horizontal) player opens
     *  landscape. */
    fun forShape(horizontal: Boolean): PlayerOrientation =
        if (horizontal) PlayerOrientation.PORTRAIT else PlayerOrientation.LANDSCAPE

    /** Immersive fullscreen follows the shape the same way:
     *  horizontal keeps the bars, landscape hides them. The manual
     *  fullscreen toggle still flips bars independently afterwards;
     *  this is only the shape-change assertion. */
    fun fullscreenForShape(horizontal: Boolean): Boolean = !horizontal

    /**
     * The one decision every orientation write must go through.
     * [stateOrientation] only counts when [manual] is true (the
     * rotate control set it); otherwise the shape wins and a
     * stale/default value can never flip the player on entry.
     */
    fun resolve(
        horizontal: Boolean,
        stateOrientation: PlayerOrientation,
        manual: Boolean,
    ): PlayerOrientation =
        if (manual) stateOrientation else forShape(horizontal)

    /**
     * Lane 2144/2215: free rotation (UNSPECIFIED instead of a
     * portrait lock) only when the CURRENT window's SMALLEST
     * dimension is at least 600dp — the same 600dp gate
     * ResponsiveLayout.MEDIUM_DP applies to layout, judged on
     * the window, not the device. The old gate read
     * smallestScreenWidthDp (device), so a tablet/foldable in
     * split screen kept free rotation in a narrow pane.
     * Width alone is also wrong (2215): a phone in landscape
     * fullscreen has screenWidthDp ~800, so a width-only gate
     * unlocked portrait on phones and the exit writer stopped
     * snapping back to portrait. Callers pass configuration
     * screenWidthDp + screenHeightDp (current window), never
     * smallestScreenWidthDp.
     */
    fun freeRotationAllowed(
        windowWidthDp: Int,
        windowHeightDp: Int,
    ): Boolean =
        minOf(windowWidthDp, windowHeightDp) >= 600
}
