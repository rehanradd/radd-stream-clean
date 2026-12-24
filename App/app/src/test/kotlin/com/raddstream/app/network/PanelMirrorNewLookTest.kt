package com.raddstream.app.network

import com.raddstream.app.network.models.PanelControl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Panel mirror for the new look (24 Dec 2026): shiny buttons, Live
 * same-screen play, big country cards and swipe tabs are panel
 * switches, default ON. Missing = show (shipped look); explicit
 * panel OFF = plain behaviour. Landscape player untouched.
 */
class PanelMirrorNewLookTest {

    private val keys = listOf(
        "shiny_buttons", "live_inline", "onboarding_cards", "swipe_tabs",
    )

    @Test
    fun `missing panel values keep the new look on`() {
        val tokens = PanelKnobs.designTokens(PanelControl())
        keys.forEach { assertTrue(it, tokens.featureShown(it)) }
    }

    @Test
    fun `explicit panel off turns each piece off`() {
        val tokens = PanelKnobs.designTokens(
            PanelControl(
                featureShowShinyButtons = 0,
                featureShowLiveInline = 0,
                featureShowOnboardingCards = 0,
                featureShowSwipeTabs = 0,
            ),
        )
        keys.forEach { assertFalse(it, tokens.featureShown(it)) }
    }

    @Test
    fun `panel on keeps each piece on`() {
        val tokens = PanelKnobs.designTokens(
            PanelControl(
                featureShowShinyButtons = 1,
                featureShowLiveInline = 1,
                featureShowOnboardingCards = 1,
                featureShowSwipeTabs = 1,
            ),
        )
        keys.forEach { assertTrue(it, tokens.featureShown(it)) }
    }
}
