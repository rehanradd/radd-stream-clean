package com.raddstream.app.player

import com.raddstream.app.R
import com.raddstream.app.ui.screens.aspectIconRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerAspectIconTest {
    @Test fun cycleIsOwnerOrderWithPlainLabels() {
        assertEquals(
            listOf("Whole picture", "Crop", "Stretch", "Fill width", "Fill height"),
            AspectMode.entries.map { it.label },
        )
        assertEquals(AspectMode.ZOOM, AspectMode.nextOf(AspectMode.FIT))
        assertEquals(AspectMode.FIT, AspectMode.nextOf(AspectMode.FIXED_HEIGHT))
    }
    @Test fun everyModeHasItsOwnIcon() {
        val icons = AspectMode.entries.map { aspectIconRes(it) }
        assertEquals(icons.size, icons.toSet().size)
        assertTrue(R.drawable.ic_player_aspect_fit in icons)
        assertTrue(R.drawable.ic_player_aspect_crop in icons)
    }
}
