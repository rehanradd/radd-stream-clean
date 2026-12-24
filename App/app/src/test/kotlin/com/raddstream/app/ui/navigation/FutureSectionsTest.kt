package com.raddstream.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Future sections (Score / Short Drama, owner order 24 Dec 2026) are
 * fail-closed: panel flag absent or off, or no real data, means no door.
 * Scores and episode meta are never invented.
 */
class FutureSectionsTest {

    @Test
    fun `absent panel flag means off even with data`() {
        assertFalse(FutureSections.visible(FutureSections.Section.Score, emptyMap(), 10))
        assertFalse(FutureSections.visible(FutureSections.Section.ShortDrama, emptyMap(), 10))
    }

    @Test
    fun `flag on but no data stays hidden`() {
        val flags = mapOf("score" to true, "short_drama" to true)
        assertEquals(emptyList<FutureSections.Section>(), FutureSections.visibleSections(flags, emptyMap()))
    }

    @Test
    fun `flag on with data shows in order short drama then score`() {
        val flags = mapOf("score" to true, "short_drama" to true)
        val counts = mapOf(FutureSections.Section.Score to 3, FutureSections.Section.ShortDrama to 5)
        assertEquals(
            listOf(FutureSections.Section.ShortDrama, FutureSections.Section.Score),
            FutureSections.visibleSections(flags, counts),
        )
    }

    @Test
    fun `score line never invents a nil-nil`() {
        assertEquals("vs", ScoreMatch("1", "League", "A", "B").scoreLine)
        assertEquals("2 - 1", ScoreMatch("1", "League", "A", "B", 2, 1).scoreLine)
        assertEquals("Live · 67'", ScoreMatch("1", "League", "A", "B", 2, 1, "Live", 67).statusLine)
        assertEquals("", ScoreMatch("1", "League", "A", "B").statusLine)
    }

    @Test
    fun `short drama meta uses real numbers only`() {
        assertEquals("", ShortDramaItem(1, "T").metaLine)
        assertEquals("24 episodes · 2 min each", ShortDramaItem(1, "T", episodeCount = 24, episodeSeconds = 120).metaLine)
        assertEquals("1 episode · 45 sec each", ShortDramaItem(1, "T", episodeCount = 1, episodeSeconds = 45).metaLine)
    }
}
