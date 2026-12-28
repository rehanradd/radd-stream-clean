package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Play orientation flip (28 Dec 2026): clicking Play went
 * landscape, then back to horizontal. The stale/default
 * LANDSCAPE orientation value must never win over the shape
 * unless the rotate control set it manually.
 */
class PlayerOrientationPolicyTest {

    @Test fun `horizontal shape is portrait even with stale landscape value`() {
        // The bug: default/stale LANDSCAPE + horizontal shape.
        assertEquals(
            PlayerOrientation.PORTRAIT,
            PlayerOrientationPolicy.resolve(
                horizontal = true,
                stateOrientation = PlayerOrientation.LANDSCAPE,
                manual = false,
            ),
        )
    }

    @Test fun `full player opens landscape even with stale portrait value`() {
        assertEquals(
            PlayerOrientation.LANDSCAPE,
            PlayerOrientationPolicy.resolve(
                horizontal = false,
                stateOrientation = PlayerOrientation.PORTRAIT,
                manual = false,
            ),
        )
    }

    @Test fun `rotate flip wins over shape until shape changes`() {
        // Manual portrait in the landscape player stays portrait.
        assertEquals(
            PlayerOrientation.PORTRAIT,
            PlayerOrientationPolicy.resolve(
                horizontal = false,
                stateOrientation = PlayerOrientation.PORTRAIT,
                manual = true,
            ),
        )
        // Manual landscape in the horizontal shape stays landscape.
        assertEquals(
            PlayerOrientation.LANDSCAPE,
            PlayerOrientationPolicy.resolve(
                horizontal = true,
                stateOrientation = PlayerOrientation.LANDSCAPE,
                manual = true,
            ),
        )
        // Shape change clears manual (setOrientation), so collapse
        // to horizontal is portrait and expand is landscape again.
        assertEquals(
            PlayerOrientation.PORTRAIT,
            PlayerOrientationPolicy.resolve(
                horizontal = true,
                stateOrientation = PlayerOrientation.PORTRAIT,
                manual = false,
            ),
        )
        assertEquals(
            PlayerOrientation.LANDSCAPE,
            PlayerOrientationPolicy.resolve(
                horizontal = false,
                stateOrientation = PlayerOrientation.LANDSCAPE,
                manual = false,
            ),
        )
    }

    @Test fun `fullscreen follows shape`() {
        assertFalse(PlayerOrientationPolicy.fullscreenForShape(horizontal = true))
        assertTrue(PlayerOrientationPolicy.fullscreenForShape(horizontal = false))
        assertEquals(
            PlayerOrientation.PORTRAIT,
            PlayerOrientationPolicy.forShape(horizontal = true),
        )
        assertEquals(
            PlayerOrientation.LANDSCAPE,
            PlayerOrientationPolicy.forShape(horizontal = false),
        )
    }
}
