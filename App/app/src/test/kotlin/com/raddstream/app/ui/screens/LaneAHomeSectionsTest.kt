package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.FacetEntry
import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.NetworkFacetEntry
import com.raddstream.app.viewmodel.mockupHomeSections
import com.raddstream.app.viewmodel.withMockupSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane A: Asian/Anime/Top10 mockup rails + real Networks facets. */
class LaneAHomeSectionsTest {
    @Test
    fun mockupRailsCarryRealServerAsks() {
        val rails = mockupHomeSections()
        assertEquals(listOf("asian", "anime", "top10"), rails.map { it.key })
        assertEquals("asian", rails[0].industry)
        assertEquals("anime", rails[1].type)
        assertEquals("trending", rails[2].sort)
    }

    @Test
    fun mockupRailsAppendedOncePanelKeyWins() {
        val once = withMockupSections(emptyList())
        assertEquals(3, once.size)
        assertEquals(3, withMockupSections(once).size)
        val panel = listOf(
            com.raddstream.app.viewmodel.HomeSection(
                key = "panel:anime", title = "Anime", type = null, panelManaged = true,
            ),
        )
        assertEquals(listOf("panel:anime", "asian", "top10"), withMockupSections(panel).map { it.key })
    }

    @Test
    fun networksFacetWinsOverGenreChips() {
        val chips = browseFacetChips(
            FacetsResponse(
                genres = listOf(FacetEntry(key = "action", label = "Action", count = 900)),
                networks = listOf(
                    NetworkFacetEntry(name = "Netflix", count = 1200),
                    NetworkFacetEntry(name = "Amazon Prime", count = 800),
                    NetworkFacetEntry(name = "Unknown Net", count = 50),
                    NetworkFacetEntry(name = "Sony Liv", count = 0),
                ),
            ),
        )
        assertEquals(listOf("Netflix · 1.2k", "Amazon Prime · 800"), chips.map { it.label })
        assertEquals(listOf("netflix", "amazon"), chips.map { it.network })
        assertTrue(chips.all { it.genre == null && it.industry == null })
    }
}
