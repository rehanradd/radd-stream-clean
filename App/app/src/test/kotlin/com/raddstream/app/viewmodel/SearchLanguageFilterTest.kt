package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI-fix P1-H5/P1-S2: the language filter the server already answers
 * (`language=hindi`) but the app never exposed. Pins the wire values and
 * that a language counts as an active server filter (so a blank query with
 * a language still searches, and the "Filtered" pill lights).
 */
class SearchLanguageFilterTest {

    @Test
    fun `language wire values are the server lowercase names`() {
        assertEquals("hindi", LanguageFilter.HINDI.wireValue)
        assertEquals("urdu", LanguageFilter.URDU.wireValue)
        assertEquals("tamil", LanguageFilter.TAMIL.wireValue)
        assertEquals("english", LanguageFilter.ENGLISH.wireValue)
        assertNull(LanguageFilter.ALL.wireValue)
    }

    @Test
    fun `no language selected is the default`() {
        assertEquals(LanguageFilter.ALL, SearchFilters().language)
        assertFalse(SearchFilters().anyServerFilterActive)
    }

    @Test
    fun `dual eng sub original have no wire value and filter by badge truth`() {
        // MovieBox lane (24 Dec 2026): no unproven wire value is sent;
        // the same client truth as Home/badge decides.
        assertNull(LanguageFilter.DUAL.wireValue)
        assertNull(LanguageFilter.ENG_SUB.wireValue)
        assertNull(LanguageFilter.ORIGINAL.wireValue)
        val dual = Post(id = 1, title = "Dual", language = "Hindi, English")
        val engSub = Post(id = 2, title = "Korean", language = "Korean", originalLanguage = "Japanese", englishSubtitled = true)
        val original = Post(id = 3, title = "Original", language = "Korean", originalLanguage = "Korean")
        val rows = listOf(dual, engSub, original)
        assertEquals(listOf(1), filterSearchFilters(rows, SearchFilters(language = LanguageFilter.DUAL)).map { it.id })
        assertEquals(listOf(2), filterSearchFilters(rows, SearchFilters(language = LanguageFilter.ENG_SUB)).map { it.id })
        assertEquals(listOf(3), filterSearchFilters(rows, SearchFilters(language = LanguageFilter.ORIGINAL)).map { it.id })
        // Remembered like every facet: saved filters persist by name.
        val saved = SavedSearchFilter(SearchFilters(language = LanguageFilter.DUAL))
        assertEquals(LanguageFilter.DUAL, decodeSavedSearchFilter(saved.encoded)?.filters?.language)
    }

    @Test
    fun `a language counts as an active server filter`() {
        val filters = SearchFilters(language = LanguageFilter.HINDI)
        assertTrue(filters.anyServerFilterActive)
        assertTrue(SearchUiState(filters = filters).hasSearchIntent)
        assertTrue(SearchUiState(filters = filters).hasFacetFilters)
    }
}

class Revyl3424SearchTypeFilterTest {
    @Test
    fun `type alone filters blank query 3849 anime chip`() {
        assertFalse(SearchFilters(type = "movie").anyServerFilterActive)
        // 3956: Series/Movies alone must search too — discovery leaked
        // Movies/Anime rails under the Series chip on a blank query.
        assertTrue(SearchUiState(filters = SearchFilters(type = "movie")).hasSearchIntent)
        assertTrue(SearchUiState(filters = SearchFilters(type = "series")).hasSearchIntent)
        assertTrue(SearchUiState(filters = SearchFilters(type = "anime")).hasSearchIntent)
        assertFalse(SearchUiState(filters = SearchFilters(type = "kpop")).hasSearchIntent)
        assertTrue(SearchUiState(query = "wednesday", filters = SearchFilters()).hasSearchIntent)
    }

    @Test
    fun `blank series chip runs a search not stale count void`() {
        // Limrun 20 Dec: "1 result" over black void, reproduced twice.
        assertTrue(searchShouldRun("", SearchFilters(type = "series")))
        assertTrue(searchShouldRun("", SearchFilters(type = "movie")))
        assertTrue(searchShouldRun("", SearchFilters(type = "anime")))
        assertFalse(searchShouldRun("", SearchFilters()))
        assertFalse(searchShouldRun("", SearchFilters(type = "kpop")))
        assertTrue(searchShouldRun("wednesday", SearchFilters()))
    }
}
