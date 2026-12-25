package com.raddstream.app.tooling

import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.ui.components.cleanQualityBadge
import com.raddstream.app.ui.screens.aboutVersionLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lane1 brand cleanup: normal-user surfaces carry no internal labels. */
class BrandCleanupTest {
    @Test fun `version line has no build number or commit`() {
        assertEquals("Radd Stream \u2022 Version 1.2.3 \u2022 Build 4625", aboutVersionLine("1.2.3", 4625))
    }
    @Test fun `quality badge strips proven`() {
        assertEquals("1080p", cleanQualityBadge("1080p proven"))
        assertEquals("720p", cleanQualityBadge("720p Proven"))
        assertNull(cleanQualityBadge("proven"))
        assertNull(cleanQualityBadge("  "))
    }
    @Test fun `saved file quality is never Downloaded`() {
        val state = PlayerUiState(qualityBand = "DOWNLOADED", qualityAuto = true)
        assertEquals("Auto", state.qualityChoiceLabel)
    }
}
