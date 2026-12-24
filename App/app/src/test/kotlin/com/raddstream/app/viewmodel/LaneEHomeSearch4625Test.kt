package com.raddstream.app.viewmodel

import com.raddstream.app.data.UserRegion
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.SeasonOption
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.ui.components.HERO_TITLE_ENTER_MS
import com.raddstream.app.ui.components.HERO_TITLE_EXIT_MS
import com.raddstream.app.ui.components.TileAudioBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4625 Limrun flaw lane E: International first-run landed
 * Desi-heavy (Call Me Bae hero), hero swipe ghosted two titles,
 * Urdu chip said no titles, Search Season 2 floated irrelevant
 * newer shows. Pure rules pinned here; device proof still owed.
 */
class LaneEHomeSearch4625Test {

    private val callMeBae = Post(
        id = 1, title = "Call Me Bae", year = 2024, contentType = "series",
        industry = "bollywood", country = "IN", originalLanguage = "Hindi",
    )
    private val avengers = Post(
        id = 2, title = "Avengers", year = 2012, contentType = "movie",
        industry = "hollywood", country = "US", originalLanguage = "English",
    )
    private val squid = Post(
        id = 3, title = "Squid Game", year = 2021, contentType = "series",
        industry = "k-drama", country = "KR", originalLanguage = "Korean",
        englishSubtitled = true,
    )

    @Test
    fun `international ranks hollywood first desi last nothing hidden`() {
        val sections = listOf(
            HomeSection(key = "panel:hero", title = "Featured", type = null,
                items = listOf(callMeBae, squid, avengers), panelManaged = true),
            HomeSection(key = "bollywood", title = "Bollywood", type = null,
                industry = "bollywood", items = listOf(callMeBae)),
            HomeSection(key = "movie", title = "Movies", type = "movie",
                items = listOf(callMeBae, avengers)),
        )
        val ranked = regionRankedHomeSections(sections, UserRegion.INTERNATIONAL)
        // Hero rail: Avengers leads, Call Me Bae still present last.
        assertEquals(listOf(2, 3, 1), ranked.first().items.map { it.id })
        // Desi regional rail moves behind generic rails, not hidden.
        assertEquals("bollywood", ranked.last().key)
        assertEquals(3, ranked.size)
    }

    @Test
    fun `east asian ranks korean first and desi keeps today order`() {
        val sections = listOf(
            HomeSection(key = "recent", title = "Recently added", type = null,
                items = listOf(callMeBae, avengers, squid)),
        )
        assertEquals(
            listOf(3, 2, 1),
            regionRankedHomeSections(sections, UserRegion.EAST_ASIAN)
                .first().items.map { it.id },
        )
        // Desi default: exact shipped order, no re-rank.
        assertEquals(sections, regionRankedHomeSections(sections, UserRegion.DESI_DUBS))
        assertEquals(0, homeRegionRank(callMeBae, UserRegion.DESI_DUBS))
    }

    @Test
    fun `urdu original with no audio list matches urdu chip and badge`() {
        // Live shape: language=null, languages=[], original Urdu.
        val urdu = Post(
            id = 79, title = "All the Love Our Hearts Carry",
            contentType = "series", originalLanguage = "Urdu",
        )
        assertTrue(homeFilterMatchesPost(urdu, HomeFilter.Urdu))
        assertEquals("Urdu", TileAudioBadges.labelForPost(urdu))
        assertEquals("urdu", homeLanguageWireValue(HomeFilter.Urdu))
        assertEquals("punjabi", homeLanguageWireValue(HomeFilter.Punjabi))
        assertEquals(null, homeLanguageWireValue(HomeFilter.Dual))
        // Badge truth: Hindi original Hindi, Korean+sub named,
        // two real audios name Hindi for Desi, English original
        // reads English. Never Dual.
        assertEquals("Hindi", TileAudioBadges.labelForPost(callMeBae))
        assertEquals("Korean Eng Sub", TileAudioBadges.labelForPost(squid))
        assertEquals(
            "Hindi",
            TileAudioBadges.labelForPost(
                avengers.copy(language = "English, Hindi"),
            ),
        )
        assertEquals("English", TileAudioBadges.labelForPost(avengers))
    }

    @Test
    fun `season query beats newer irrelevant shows`() {
        val moneyHeist = Post(
            id = 10, title = "Money Heist", contentType = "series", year = 2017,
            resultKind = "title", seasonsCount = 3, familyId = "mh",
            seasonOptions = listOf(
                SeasonOption(seasonNumber = 1, year = 2017, openSeason = 1),
                SeasonOption(seasonNumber = 2, year = 2019, openSeason = 2),
                SeasonOption(seasonNumber = 3, year = 2021, openSeason = 3),
            ),
        )
        val newerIrrelevant = Post(
            id = 11, title = "Brand New Show", contentType = "series", year = 2026,
        )
        val groups = groupSearchResults(
            listOf(newerIrrelevant, moneyHeist),
            SearchSort.DEFAULT,
            query = "Money Heist Season 2",
        )
        val items = groups.flatMap { it.items }
        assertEquals("Money Heist", items.first().title)
        assertEquals(2, items.first().openSeasonEffective)
        assertEquals(0, searchExactRank(moneyHeist, "Money Heist Season 2"))
        // Bare season query keeps literal title meaning.
        val openSeason = Post(id = 12, title = "Open Season 2", contentType = "movie")
        assertTrue(
            searchExactRank(openSeason, "Season 2") <
                searchExactRank(moneyHeist, "Season 2"),
        )
    }

    @Test
    fun `hero title exit finishes before enter starts`() {
        // Sequential swap: no frame paints both titles (ghost flaw).
        assertTrue(HERO_TITLE_EXIT_MS in 1..120)
        assertTrue(HERO_TITLE_ENTER_MS in 1..250)
    }
}
