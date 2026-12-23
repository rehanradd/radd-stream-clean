package com.raddstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelRenderPolicyTest {
    @Test fun sectionIdMapping() {
        assertEquals("movies", panelSectionId("movie", "movie"))
        assertEquals("movies", panelSectionId("panel:movie", null))
        assertEquals("series", panelSectionId("season", "complete_season"))
        assertEquals("trending", panelSectionId("most_sources", null))
        assertEquals("hindi", panelSectionId("hindi_dubbed", null))
        assertNull(panelSectionId("recent", null))
    }

    @Test fun hideAndOrderSections() {
        val rows = listOf("recent", "movie", "series", "most_sources")
        val out = applyPanelSections(
            rows, hidden = setOf("movies"),
            order = listOf("trending", "series"),
        ) { panelSectionId(it, null) }
        assertEquals(listOf("most_sources", "series", "recent"), out)
    }

    @Test fun featureGatesDefaultShow() {
        assertTrue(AppDesignTokens().featureShown("search"))
        val off = AppDesignTokens(features = mapOf(
            "search" to false, "download" to false,
            "live_tv" to false, "cast" to false, "my_list" to false,
            "trailer" to false,
        ))
        assertFalse(off.featureShown("search"))
        assertFalse(off.featureShown("download"))
        assertFalse(off.castShown())
        assertFalse(off.trailerShown())
        assertFalse(AppDesignTokens(
            trailerOverride = false).trailerShown())
    }

    @Test fun tokensRoundTripBannerToastOpen() {
        val t = AppDesignTokens(
            bannerText = "Hello", toastText = "Hi",
            openScreen = "live_tv",
            hiddenSections = setOf("anime"),
            sectionOrderOverride = listOf("movies", "series"),
            fontScalePct = 110, spacingScalePct = 90,
        )
        val back = AppDesignTokens.decode(t.encode())
        assertEquals("Hello", back.bannerText)
        assertEquals("Hi", back.toastText)
        assertEquals("live_tv", back.openScreen)
        assertEquals(setOf("anime"), back.hiddenSections)
        assertEquals(listOf("movies", "series"),
            back.sectionOrderOverride)
        assertEquals(110, back.fontScalePct)
        assertEquals(90, back.spacingScalePct)
        assertFalse(back.helperEnabled)
    }
}
