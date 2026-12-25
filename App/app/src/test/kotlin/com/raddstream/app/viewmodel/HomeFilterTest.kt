package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Home filter chips (mockup, Nov 2026): ALL / MOVIES / SERIES / ANIME /
 * KPOP filter the content rails in place. The match is the rail's own
 * identity — its [HomeSection.type] first, then its key, so a panel rail
 * (whose type is null — the panel owns the rows, not the type) still matches
 * by key. A mixed rail ("Recently added", "Most copies", the regional rails
 * with no single type) shows only under ALL: the filter never invents a type
 * for a rail that has none. The hero, Continue Watching, Pick 3 and the
 * library are not rails and are never filtered — only these rows.
 */
class HomeFilterTest {

    private fun section(key: String, type: String?) =
        HomeSection(key = key, title = key, type = type)

    private val movie = section("movie", "movie")
    private val series = section("series", "series")
    private val completeSeason = section("season", "complete_season")
    private val panelMovie = section("panel:movie", null)
    private val panelSeries = section("panel:series", null)
    private val recent = section("recent", null)
    private val mostCopies = section("most_sources", null)
    private val anime = section("anime", "anime")
    private val panelAnime = section("panel:anime", null)
    private val hindi = section("hindi", null)

    private val all = listOf(
        movie, series, completeSeason, panelMovie, panelSeries,
        recent, mostCopies, anime, panelAnime, hindi,
    )

    @Test
    fun allShowsEveryRail() {
        assertTrue(all.all { homeFilterMatches(it, HomeFilter.All) })
    }

    @Test
    fun moviesShowsMovieRailsOnly() {
        assertTrue(homeFilterMatches(movie, HomeFilter.Movies))
        assertTrue(homeFilterMatches(panelMovie, HomeFilter.Movies))
        assertFalse(homeFilterMatches(series, HomeFilter.Movies))
        assertFalse(homeFilterMatches(completeSeason, HomeFilter.Movies))
        assertFalse(homeFilterMatches(recent, HomeFilter.Movies))
        assertFalse(homeFilterMatches(mostCopies, HomeFilter.Movies))
        assertFalse(homeFilterMatches(anime, HomeFilter.Movies))
        assertFalse(homeFilterMatches(hindi, HomeFilter.Movies))
    }

    @Test
    fun seriesShowsSeriesAndCompleteSeasons() {
        assertTrue(homeFilterMatches(series, HomeFilter.Series))
        assertTrue(homeFilterMatches(completeSeason, HomeFilter.Series))
        assertTrue(homeFilterMatches(panelSeries, HomeFilter.Series))
        assertFalse(homeFilterMatches(movie, HomeFilter.Series))
        assertFalse(homeFilterMatches(recent, HomeFilter.Series))
        assertFalse(homeFilterMatches(mostCopies, HomeFilter.Series))
        assertFalse(homeFilterMatches(anime, HomeFilter.Series))
    }

    @Test
    fun animeMatchesByTypeOrPanelKey() {
        assertTrue(homeFilterMatches(anime, HomeFilter.Anime))
        assertTrue(homeFilterMatches(panelAnime, HomeFilter.Anime))
        assertFalse(homeFilterMatches(movie, HomeFilter.Anime))
        assertFalse(homeFilterMatches(series, HomeFilter.Anime))
        assertFalse(homeFilterMatches(recent, HomeFilter.Anime))
    }

    @Test
    fun hindiMatchesByKey() {
        assertTrue(homeFilterMatches(hindi, HomeFilter.HindiDubbed))
        assertFalse(homeFilterMatches(movie, HomeFilter.HindiDubbed))
        assertFalse(homeFilterMatches(recent, HomeFilter.HindiDubbed))
        assertFalse(homeFilterMatches(recent, HomeFilter.EngSub))
    }

    @Test
    fun mixedRailsHideUnderASpecificChip() {
        // "Recently added" and "Most copies" carry every kind of title, so
        // no chip may claim them — they show under ALL and nowhere else.
        HomeFilter.entries.filter { it != HomeFilter.All }.forEach { filter ->
            assertFalse(homeFilterMatches(recent, filter))
            assertFalse(homeFilterMatches(mostCopies, filter))
        }
    }

    // Video audit #31 (Nov 2026): the ANIME chip showed "No anime here
    // yet" while the hero and rails were full of anime. Anime is a
    // post-level flag, not a rail type — no built-in rail matches it —
    // so the chip narrows a rail to its anime titles instead of hiding
    // every rail. The server's own definition is the fragment
    // `(is_animated = 1 OR industry LIKE '%anime%')` (10,739 rows live).
    private fun post(
        id: Int,
        title: String,
        contentType: String = "movie",
        isAnimated: Boolean? = null,
        industry: String? = null,
        genres: String? = null,
    ) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        contentType = contentType,
        isAnimated = isAnimated,
        industry = industry,
        genres = genres,
    )

    private val animeSeries = post(1, "Ranma 1/2", contentType = "series", isAnimated = true)
    private val animeMovie = post(2, "Blue Box", isAnimated = true)
    private val animeByIndustry = post(3, "Still Wants to Fight", contentType = "series", industry = "Anime")
    private val plainMovie = post(4, "Jawan")
    private val hindiTitle = post(5, "Jawan Hindi Dubbed")

    @Test
    fun animeNarrowsMixedRailsToAnimePosts() {
        val mixed = HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(animeSeries, plainMovie, animeMovie))
        val kept = filteredHomeSections(listOf(mixed), HomeFilter.Anime)
        assertEquals(1, kept.size)
        assertEquals(listOf(animeSeries, animeMovie), kept[0].items)
    }

    @Test
    fun animeCountsIndustryWhenTheFlagIsAbsent() {
        val mixed = HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(animeByIndustry, plainMovie))
        val kept = filteredHomeSections(listOf(mixed), HomeFilter.Anime)
        assertEquals(1, kept.size)
        assertEquals(listOf(animeByIndustry), kept[0].items)
    }

    @Test
    fun animeDropsRailsWithNoAnimePosts() {
        val mixed = HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(plainMovie))
        assertTrue(filteredHomeSections(listOf(mixed), HomeFilter.Anime).isEmpty())
        // And a rail with nothing loaded yet still hides — there is no
        // anime to show, so the empty message stays honest.
        assertTrue(filteredHomeSections(listOf(recent), HomeFilter.Anime).isEmpty())
    }

    @Test
    fun animeNarrowsPanelAnimeRailToo() {
        val panel = HomeSection(key = "panel:anime", title = "Anime", type = null, items = listOf(animeSeries, plainMovie))
        val kept = filteredHomeSections(listOf(panel), HomeFilter.Anime)
        assertEquals(1, kept.size)
        // Chip scope narrows every rail — a panel rail can carry a
        // non-anime row, and the chip must not claim it.
        assertEquals(listOf(animeSeries), kept[0].items)
    }

    @Test
    fun hindiNarrowsToHindiTitles() {
        val mixed = HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(hindiTitle, plainMovie))
        val kept = filteredHomeSections(listOf(mixed), HomeFilter.HindiDubbed)
        assertEquals(1, kept.size)
        assertEquals(listOf(hindiTitle), kept[0].items)
        // No K-pop taxonomy exists on the server (`type=kpop` answers
        // zero rows live) — a rail with no K-pop title still hides, and
        // the empty message is honest for what is loaded.
        val plain = HomeSection(key = "movie", title = "Movies", type = "movie", items = listOf(plainMovie))
        assertTrue(filteredHomeSections(listOf(plain), HomeFilter.HindiDubbed).isEmpty())
    }

    @Test
    fun moviesAndSeriesNarrowMixedRails() {
        // Chip scope narrows by the post's own type: a mixed rail
        // contributes its movies under Movies, its series under Series.
        val mixed = HomeSection(key = "recent", title = "Recently added", type = null, items = listOf(animeSeries, plainMovie))
        val movies = filteredHomeSections(listOf(mixed), HomeFilter.Movies)
        assertEquals(listOf(plainMovie), movies.single().items)
        val seriesKept = filteredHomeSections(listOf(mixed), HomeFilter.Series)
        assertEquals(listOf(animeSeries), seriesKept.single().items)
        assertTrue(homeFilterMatchesPost(plainMovie, HomeFilter.Movies))
        assertFalse(homeFilterMatchesPost(plainMovie, HomeFilter.Series))
    }

    @Test
    fun desiLanguageChipsMatchBadgeTruth() {
        val hindiDub = Post(id = 1, title = "Squid Game", language = "Korean, Hindi")
        val urdu = Post(id = 2, title = "Drama", language = "Urdu")
        val punjabi = Post(id = 3, title = "Film", language = "Punjabi")
        val koreanEngSub = Post(id = 4, title = "Seoul", language = "Korean",
            originalLanguage = "Korean", englishSubtitled = true)
        val chineseOriginal = Post(id = 5, title = "Beijing", language = "Chinese",
            originalLanguage = "Chinese")
        assertTrue(homeFilterMatchesPost(hindiDub, HomeFilter.HindiDubbed))
        assertTrue(homeFilterMatchesPost(hindiDub, HomeFilter.Dual))
        assertTrue(homeFilterMatchesPost(urdu, HomeFilter.Urdu))
        assertTrue(homeFilterMatchesPost(punjabi, HomeFilter.Punjabi))
        assertTrue(homeFilterMatchesPost(koreanEngSub, HomeFilter.EngSub))
        assertTrue(homeFilterMatchesPost(koreanEngSub, HomeFilter.Original))
        assertTrue(homeFilterMatchesPost(chineseOriginal, HomeFilter.Original))
        assertFalse(homeFilterMatchesPost(chineseOriginal, HomeFilter.EngSub))
        // Swipe tabs (92df2e0f) sit between Anime and the desi chips.
        assertEquals(
            listOf("All", "Movies", "Series", "Anime", "Asian", "Chinese", "Japanese", "Netflix", "Amazon"),
            HomeFilter.entries.take(9).map { it.label },
        )
        assertEquals(
            listOf("Hindi", "Urdu", "Punjabi", "Dual", "Eng Sub", "Original"),
            HomeFilter.entries.drop(9).map { it.label },
        )
    }

    @Test
    fun batch01LanguagePoolSeedPaintsCachedMatchingRowsOnly() {
        val urdu = Post(id = 2, title = "Drama", language = "Urdu")
        val urduTwin = Post(id = 2, title = "Drama", language = "Urdu")
        val hindi = Post(id = 1, title = "Film", language = "Hindi")
        val zeroId = Post(id = 0, title = "Zero", language = "Urdu")
        val sections = listOf(
            HomeSection(key = "recent", title = "Recent", type = null,
                items = listOf(urdu, hindi, zeroId)),
            HomeSection(key = "movie", title = "Movies", type = "movie",
                items = listOf(urduTwin)),
        )
        val seed = languagePoolSeed(sections, "urdu")
        assertEquals(listOf("Drama", "Zero"), seed.map { it.title })
        assertEquals(
            listOf(HomeFilter.Urdu, HomeFilter.Punjabi, HomeFilter.HindiDubbed),
            LANGUAGE_POOL_PREFETCH_ORDER,
        )
    }
}
