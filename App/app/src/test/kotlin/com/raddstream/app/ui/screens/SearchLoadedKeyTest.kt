package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.GenreFilter
import com.raddstream.app.viewmodel.SearchFilters
import com.raddstream.app.viewmodel.SearchLoadedKey
import com.raddstream.app.viewmodel.SearchSort
import com.raddstream.app.viewmodel.SearchUiState
import com.raddstream.app.viewmodel.searchHoldKey
import com.raddstream.app.viewmodel.searchLastLoadedKey
import com.raddstream.app.viewmodel.searchResultsAreCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search display gate: results/posters/prewarm only while
 * lastLoadedKey == holdKey. The settled key is named by the
 * ViewModel's generation-gated page callbacks, never assigned by
 * the screen to whatever snapshot the pager still holds — in the
 * debounce window after a keystroke that snapshot is the previous
 * query's rows.
 */
class SearchLoadedKeyTest {

    private fun key(
        query: String = "wednesday",
        filters: SearchFilters = SearchFilters(),
        sort: SearchSort = SearchSort.DEFAULT,
        kidsMode: Boolean = false,
    ) = SearchLoadedKey(query, filters, sort, kidsMode).normalized()

    @Test
    fun `stale snapshot never displays under a new query`() {
        val loaded = key(query = "dhurandhar")
        val hold = key(query = "wednesday")
        // Debounce window: not refreshing yet, snapshot still the
        // previous query's rows. Nothing paints.
        assertEquals(
            emptyList<String>(),
            searchDisplayItems(
                lastLoadedKey = loaded,
                holdKey = hold,
                snapshotItems = listOf("dhurandhar"),
                heldItems = listOf("dhurandhar"),
                heldKey = loaded,
                isRefreshing = false,
            ),
        )
        // Refresh running for the new query: still nothing — the
        // held rows belong to the old key.
        assertEquals(
            emptyList<String>(),
            searchDisplayItems(
                lastLoadedKey = loaded,
                holdKey = hold,
                snapshotItems = emptyList(),
                heldItems = listOf("dhurandhar"),
                heldKey = loaded,
                isRefreshing = true,
            ),
        )
        // Nothing settled yet at all: nothing paints.
        assertEquals(
            emptyList<String>(),
            searchDisplayItems(
                lastLoadedKey = null,
                holdKey = hold,
                snapshotItems = listOf("dhurandhar"),
                heldItems = emptyList(),
                heldKey = null,
                isRefreshing = false,
            ),
        )
    }

    @Test
    fun `matching key displays snapshot and holds through same-key refresh`() {
        val hold = key()
        assertEquals(
            listOf("wednesday"),
            searchDisplayItems(
                lastLoadedKey = hold,
                holdKey = hold,
                snapshotItems = listOf("wednesday"),
                heldItems = emptyList(),
                heldKey = null,
                isRefreshing = false,
            ),
        )
        // Same-key refresh (retry / page-size rebuild): held rows
        // for this key stay up while the snapshot is empty.
        assertEquals(
            listOf("wednesday"),
            searchDisplayItems(
                lastLoadedKey = hold,
                holdKey = hold,
                snapshotItems = emptyList(),
                heldItems = listOf("wednesday"),
                heldKey = hold,
                isRefreshing = true,
            ),
        )
        // Settled key named by the page callback a beat before
        // Paging presents the rows: mid-refresh the snapshot is
        // still the old rows and the hold is the old key's, so
        // nothing paints until the refresh settles.
        assertEquals(
            emptyList<String>(),
            searchDisplayItems(
                lastLoadedKey = hold,
                holdKey = hold,
                snapshotItems = listOf("dhurandhar"),
                heldItems = listOf("dhurandhar"),
                heldKey = key(query = "dhurandhar"),
                isRefreshing = true,
            ),
        )
        // Settled empty answer displays empty (honest No matches
        // is the content branch's call, not a stale list).
        assertEquals(
            emptyList<String>(),
            searchDisplayItems(
                lastLoadedKey = hold,
                holdKey = hold,
                snapshotItems = emptyList(),
                heldItems = listOf("wednesday"),
                heldKey = hold,
                isRefreshing = false,
            ),
        )
    }

    @Test
    fun `hold key is trimmed query filters sort and kids - year is client regroup`() {
        val settled = SearchUiState(
            query = "wednesday",
            settledSearchKey = key(),
        )
        assertTrue(searchResultsAreCurrent(settled))
        assertEquals(key(), searchLastLoadedKey(settled))
        // Trailing space is the same search (identical-search skip
        // compares trimmed), so the loaded rows stay current.
        assertTrue(searchResultsAreCurrent(settled.copy(query = "wednesday ")))
        // Year range regroups loaded rows client-side; it is not
        // a new server search and must not strand them.
        assertTrue(
            searchResultsAreCurrent(
                settled.copy(filters = SearchFilters(yearFrom = 2020, yearTo = 2026)),
            ),
        )
        // A real filter, sort, query or Kids change is pending
        // until its own page settles.
        assertFalse(
            searchResultsAreCurrent(
                settled.copy(filters = SearchFilters(genre = GenreFilter.HORROR)),
            ),
        )
        assertFalse(
            searchResultsAreCurrent(settled.copy(sort = SearchSort.TITLE)),
        )
        assertFalse(searchResultsAreCurrent(settled.copy(query = "thursday")))
        assertFalse(searchResultsAreCurrent(settled.copy(kidsMode = true)))
        assertEquals(
            key(query = "thursday"),
            searchHoldKey(settled.copy(query = " thursday ")),
        )
    }
}
