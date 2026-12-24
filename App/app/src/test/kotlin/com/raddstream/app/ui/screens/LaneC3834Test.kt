package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.FacetEntry
import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.WorkTypeLabel
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.components.castPhotoUrl
import com.raddstream.app.ui.components.distinctCastNames
import com.raddstream.app.viewmodel.filterSimilarTitles
import com.raddstream.app.viewmodel.initialHomeSections
import com.raddstream.app.viewmodel.withRegionalSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3834 Lane C: genre chips, metadata dates/anime/synopsis, cast, MoreLike, Desi. */
class LaneC3834Test {

    @Test
    fun facetChipsOnlyDrawApplicableFilters() {
        val chips = browseFacetChips(
            FacetsResponse(
                genres = listOf(
                    FacetEntry("kpop", "Kpop", 21),
                    FacetEntry("sci-fi", "Sci-Fi", 100),
                    FacetEntry("mystery", "Mystery", 50),
                    FacetEntry("martian-genre", "Martian Genre", 10),
                ),
                industries = listOf(
                    FacetEntry("anime", "Anime", 900),
                    FacetEntry("korean", "Korean", 300),
                    FacetEntry("martian", "Martian", 10),
                ),
                languages = listOf(
                    FacetEntry("korean", "Korean", 400),
                    FacetEntry("klingon", "Klingon", 5),
                ),
            ),
        )
        // Mystery joined GenreFilter with the live-facet chips (92df2e0f),
        // so its chip applies for real; the unknown genre still drops.
        assertEquals(listOf("kpop", "sci-fi", "mystery", "animation"), chips.mapNotNull { it.genre })
        assertEquals(listOf("korean"), chips.mapNotNull { it.industry })
        assertEquals(listOf("korean"), chips.mapNotNull { it.language })
    }

    @Test
    fun releaseDateLabelOnlyForRealIsoDates() {
        assertEquals("12 Nov 2026", releaseDateLabel("2026-11-12"))
        assertEquals("29 Feb 2024", releaseDateLabel("2024-02-29"))
        assertNull(releaseDateLabel("2026-02-29"))
        assertNull(releaseDateLabel("22nd November 2026"))
        assertNull(releaseDateLabel(null))
        assertNull(releaseDateLabel(""))
    }

    @Test
    fun detailMetaShowsDateAndAnimationWhenPresent() {
        val post = PostDetail(
            id = 1, title = "Bandaa", year = 2026, releaseDate = "2026-11-12",
            contentType = "movie", isAnimated = true, runtimeMinutes = 90,
        )
        val meta = detailMetaParts(post, seasonCount = 0)
        assertTrue(meta.contains("12 Nov 2026"))
        assertTrue(meta.contains("Animation"))
        assertTrue(!meta.contains("2026"))
    }

    @Test
    fun animatedMovieIsAnimationNotAnime() {
        assertEquals("Movie", WorkTypeLabel.of("movie", true)) // tile taxonomy; Detail meta adds Animation
        assertEquals("Anime", WorkTypeLabel.of("series", true))
        assertEquals("Movie", WorkTypeLabel.of("movie", false))
        assertEquals("Movie", WorkTypeLabel.of("movie", null))
    }

    @Test
    fun synopsisKeepsRealSentenceWithOneWeakMarker() {
        val text = "A Hindi dubbed thriller about a lawyer who takes one last case in the city."
        assertEquals(text, UserWords.cleanSynopsis(text))
    }

    @Test
    fun synopsisDropsSpamTail() {
        val text = "A lawyer takes one last case against a powerful godman in the city. " +
            "Watch online and download in HD print free."
        assertEquals(
            "A lawyer takes one last case against a powerful godman in the city.",
            UserWords.cleanSynopsis(text),
        )
    }

    @Test
    fun castNamesDistinctAndPhotoUrlsNormalised() {
        assertEquals(
            listOf("Asha Rao", "Biren Shah"),
            distinctCastNames(listOf("Asha Rao", " asha rao ", "", "Biren Shah")),
        )
        assertEquals("https://image.tmdb.org/t/p/w185/a.jpg", castPhotoUrl("http://image.tmdb.org/t/p/w185/a.jpg"))
        assertNull(castPhotoUrl("http://cdn.example/a.jpg")) // unknown http host: no guess
        assertEquals(
            "https://image.tmdb.org/t/p/w185/a.jpg",
            castPhotoUrl("/t/p/w185/a.jpg"),
        )
        assertNull(castPhotoUrl("not a url"))
        assertNull(castPhotoUrl(null))
    }

    @Test
    fun moreLikeRanksSameLanguageAboveSameGenreOnly() {
        val current = PostDetail(
            id = 1, title = "Bandaa", year = 2026, contentType = "movie",
            genres = "Action, Thriller", language = "Hindi", industry = "Bollywood",
        )
        val english = Post(
            id = 2, title = "English Action", year = 2025, contentType = "movie",
            genres = "Action, Thriller", language = "English", industry = "Hollywood",
            posterUrl = "https://x.example/p.jpg", imdbRating = "8.0",
        )
        val hindi = Post(
            id = 3, title = "Hindi Action", year = 2025, contentType = "movie",
            genres = "Action", language = "Hindi", industry = "Bollywood",
            posterUrl = "https://x.example/q.jpg", imdbRating = "7.0",
        )
        val ranked = filterSimilarTitles(listOf(english, hindi), current)
        assertEquals(listOf(3, 2), ranked.map { it.id })
    }

    @Test
    fun desiRailsRideBehindRecent() {
        val keys = withRegionalSections(initialHomeSections()).map { it.key }
        assertEquals(
            listOf(
                "new_releases", "recent", "pakistani", "bollywood",
                "south_indian", "movie", "series", "season", "most_sources",
            ),
            keys,
        )
    }

    @Test
    fun detailScrollKeySurvivesIdResolution() {
        val optimistic = PostDetail(id = 0, title = "Bandaa", year = 2026, workRef = "w1")
        val resolved = PostDetail(id = 42, title = "Bandaa", year = 2026, workRef = "w1")
        assertEquals(detailListStateKey(optimistic), detailListStateKey(resolved))
    }
}
