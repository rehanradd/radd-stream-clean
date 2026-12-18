package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3685 UI flaws: similar rail, search exact/filters/count. */
class Build3685UiTest {

    @Test
    fun similarDropsBlankSameImdbAndReranksSharedGenre() {
        val current = PostDetail(
            id = 1, title = "Inception", cleanTitle = "Inception", year = 2010,
            contentType = "movie", genres = "Action, Sci-Fi", imdbId = "tt1375666",
        )
        val out = filterSimilarTitles(
            listOf(
                Post(id = 2, title = "", cleanTitle = "", year = 2020),
                Post(id = 3, title = "Inception copy", cleanTitle = "Inception copy",
                    year = 2010, imdbId = "tt1375666"),
                Post(id = 4, title = "Romance One", cleanTitle = "Romance One",
                    year = 2020, contentType = "movie", genres = "Romance",
                    posterUrl = "https://x.test/a.jpg"),
                Post(id = 5, title = "Sci Fi One", cleanTitle = "Sci Fi One",
                    year = 2020, contentType = "movie", genres = "Action, Sci-Fi",
                    posterUrl = "https://x.test/b.jpg"),
            ),
            current,
        )
        assertEquals(listOf(5, 4), out.map { it.id })
    }

    @Test
    fun exactRankCleansDirtyTitleAndRelevanceWire() {
        val dirty = Post(
            id = 1, title = "Jawan (2023) Hindi Movie",
            cleanTitle = "Jawan (2023) Hindi Movie", year = 2023,
            contentType = "movie", language = "Hindi",
        )
        val near = Post(id = 2, title = "Jawani Jaaneman", cleanTitle = "Jawani Jaaneman")
        assertEquals(0, searchExactRank(dirty, "jawan"))
        assertTrue(searchExactRank(near, "jawan") > 0)
        assertEquals("relevance", effectiveSearchWireSort("jawan", SearchSort.DEFAULT))
        assertEquals("newest", effectiveSearchWireSort("", SearchSort.DEFAULT))
        assertEquals("rating", effectiveSearchWireSort("jawan", SearchSort.HIGHEST_IMDB))
    }

    @Test
    fun clientFiltersEnforceTypeGenreIndustry() {
        val rows = listOf(
            Post(id = 1, title = "A", contentType = "movie",
                genres = "Thriller", industry = "Bollywood"),
            Post(id = 2, title = "B", contentType = "series",
                genres = "Thriller", industry = "Bollywood"),
            Post(id = 3, title = "C", contentType = "movie",
                genres = "Comedy", industry = "Bollywood"),
            Post(id = 4, title = "D", contentType = "movie",
                genres = "Thriller", industry = "Hollywood"),
        )
        val f = SearchFilters(
            type = "movie", genre = GenreFilter.THRILLER,
            industry = IndustryFilter.BOLLYWOOD,
        )
        assertEquals(listOf(1), filterSearchFilters(rows, f).map { it.id })
        // Sci-fi spelling variants.
        val sci = listOf(Post(id = 9, title = "S", contentType = "movie", genres = "Science Fiction"))
        assertEquals(1, filterSearchFilters(sci, SearchFilters(genre = GenreFilter.SCI_FI)).size)
    }

    @Test
    fun countHidesForKidsAndYearClientFilter() {
        val base = SearchUiState(firstPageTotal = 45)
        assertEquals(45, base.visibleFirstPageTotal)
        assertEquals(0, base.copy(kidsMode = true).visibleFirstPageTotal)
        assertEquals(
            0,
            base.copy(filters = SearchFilters(yearFrom = 2024)).visibleFirstPageTotal,
        )
    }
}
