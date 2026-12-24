package com.raddstream.app.viewmodel

import com.google.gson.Gson
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.SeasonOption
import com.raddstream.app.network.models.detailSeasonIdentityTitle
import com.raddstream.app.network.models.expandSearchSeasonCards
import com.raddstream.app.network.models.isSeasonResult
import com.raddstream.app.network.models.legacySeasonNumbers
import com.raddstream.app.network.models.nextSeasonNotice
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.network.models.querySeasonNumber
import com.raddstream.app.network.models.seasonCardLabel
import com.raddstream.app.network.models.seasonCardMeta
import com.raddstream.app.network.models.seasonsCountLabel
import com.raddstream.app.ui.components.homePosterMetaLine
import com.raddstream.app.ui.components.posterMetaLine
import com.raddstream.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Season-search (24 Dec 2026, owner order): seasons stay separate,
 * never merged into one title. Search shows one card per season,
 * Season 2 opens Detail as Season 2, Home keeps one family card
 * labelled with its season count. These tests pin the pure rules:
 * wire parsing, expansion (new contract and old-server legacy),
 * dedupe keeping every season, family ordering, and the labels.
 */
class SeasonSearchCardsTest {

    private fun breakingBad() = Post(
        id = 10,
        title = "Breaking Bad",
        contentType = "series",
        year = 2008,
        resultKind = "title",
        seasonsCount = 5,
        familyId = "bb",
        seasonOptions = listOf(
            SeasonOption(seasonNumber = 1, label = "Season 1", episodeCount = 7, year = 2008, posterUrl = "https://img.example/bb-s1.jpg", openSeason = 1),
            SeasonOption(seasonNumber = 2, label = "Season 2", episodeCount = 13, year = 2009, posterUrl = "https://img.example/bb-s2.jpg", openSeason = 2),
            SeasonOption(seasonNumber = 3, label = "Season 3", episodeCount = 13, year = 2010, openSeason = 3),
            SeasonOption(seasonNumber = 4, label = "Season 4", episodeCount = 13, year = 2011, openSeason = 4),
            SeasonOption(seasonNumber = 5, label = "Season 5", episodeCount = 16, year = 2012, openSeason = 5),
        ),
    )

    @Test
    fun `family row expands to one card per season, no merged card left`() {
        val cards = expandSearchSeasonCards(listOf(breakingBad()))
        assertEquals(5, cards.size)
        assertTrue(cards.all { it.isSeasonResult })
        assertEquals(listOf(1, 2, 3, 4, 5), cards.map { it.openSeasonEffective })
        assertEquals("Season 2", cards[1].seasonCardLabel)
        assertEquals("13 Episodes · 2009", cards[1].seasonCardMeta)
        // Same title/id identity, own season identity and art:
        // identical posters made season cards read as duplicates.
        assertTrue(cards.all { it.id == 10 && it.title == "Breaking Bad" })
        assertEquals("https://img.example/bb-s1.jpg", cards[0].posterUrl)
        assertEquals("https://img.example/bb-s2.jpg", cards[1].posterUrl)
    }

    @Test
    fun `search grouping keeps every season card in order`() {
        val groups = groupSearchResults(
            listOf(breakingBad()),
            SearchSort.DEFAULT,
            query = "Breaking Bad",
        )
        val items = groups.flatMap { it.items }
        assertEquals(listOf(1, 2, 3, 4, 5), items.map { it.openSeasonEffective })
    }

    @Test
    fun `season query puts that season first, rest follow in order`() {
        val groups = groupSearchResults(
            listOf(breakingBad()),
            SearchSort.DEFAULT,
            query = "Breaking Bad Season 2",
        )
        val items = groups.flatMap { it.items }
        assertEquals(listOf(2, 1, 3, 4, 5), items.map { it.openSeasonEffective })
        assertEquals(2, querySeasonNumber("money heist s2"))
        assertEquals(3, querySeasonNumber("One Piece season 3"))
        assertNull(querySeasonNumber("Breaking Bad"))
    }

    @Test
    fun `server season rows plus family row do not duplicate seasons`() {
        val seasonTwoRow = breakingBad().copy(
            resultKind = "season",
            seasonNumber = 2,
            seasonLabel = "Season 2",
            openSeason = 2,
            episodeCount = 13,
            year = 2009,
            seasonOptions = null,
        )
        val groups = groupSearchResults(
            listOf(seasonTwoRow, breakingBad()),
            SearchSort.DEFAULT,
            query = "Breaking Bad Season 2",
        )
        val items = groups.flatMap { it.items }
        assertEquals(listOf(2, 1, 3, 4, 5), items.map { it.openSeasonEffective })
    }

    @Test
    fun `partial options keep the family card after its season cards`() {
        val partial = breakingBad().copy(
            seasonOptions = breakingBad().seasonOptions!!.take(2),
        )
        val cards = expandSearchSeasonCards(listOf(partial))
        assertEquals(3, cards.size)
        assertEquals(listOf(1, 2), cards.take(2).map { it.openSeasonEffective })
        assertFalse(cards.last().isSeasonResult)
    }

    @Test
    fun `old server legacy seasons text still expands`() {
        val old = Post(
            id = 7,
            title = "Money Heist",
            contentType = "series",
            year = 2017,
            seasons = "3",
        )
        val cards = expandSearchSeasonCards(listOf(old))
        assertEquals(listOf(1, 2, 3), cards.map { it.openSeasonEffective })
        // No invented episode counts; only season 1 keeps the family year.
        assertTrue(cards.all { it.episodeCount == null })
        assertEquals(2017, cards[0].year)
        assertNull(cards[1].year)
        assertEquals(listOf(1, 2, 3), legacySeasonNumbers("S01–S03"))
        assertEquals(listOf(1, 2), legacySeasonNumbers("Season 1-2"))
        assertEquals(emptyList<Int>(), legacySeasonNumbers("S02"))
        assertEquals(emptyList<Int>(), legacySeasonNumbers(null))
    }

    @Test
    fun `movies and one-season rows stay single cards`() {
        val movie = Post(id = 1, title = "Film", contentType = "movie", seasons = "5")
        assertEquals(listOf(movie), expandSearchSeasonCards(listOf(movie)))
        val oneSeason = Post(id = 2, title = "Show", contentType = "series", seasons = "1")
        assertEquals(listOf(oneSeason), expandSearchSeasonCards(listOf(oneSeason)))
    }

    @Test
    fun `dedupe never collapses different seasons`() {
        val cards = expandSearchSeasonCards(listOf(breakingBad()))
        // Near years (2008, 2009, 2010…) and one shared title: the
        // old twin rules would keep one card; all five must stay.
        assertEquals(5, dedupeSearchGroupItems(cards).size)
        assertEquals(5, dedupeSearchGroupItems(cards + cards).size)
    }

    @Test
    fun `wire contract parses, old wire still parses`() {
        val gson = Gson()
        val json = """
            {"id":10,"title":"Breaking Bad","content_type":"series","year":2008,
             "result_kind":"season","season_number":2,"season_label":"Season 2",
             "open_season":2,"episode_count":13,"seasons_count":5,"family_id":42,
             "season_options":[{"season_number":1,"label":"Season 1","episode_count":7,"year":2008,"open_season":1},
                               {"season_number":2,"label":"Season 2","episode_count":13,"year":2009,"poster_url":"https://img.example/bb-s2.jpg","open_season":2}]}
        """.trimIndent()
        val post = gson.fromJson(json, Post::class.java)
        assertTrue(post.isSeasonResult)
        assertEquals(2, post.openSeasonEffective)
        assertEquals("Season 2", post.seasonCardLabel)
        assertEquals("42", post.familyId)
        assertEquals(2, post.seasonOptions!!.size)
        assertEquals("https://img.example/bb-s2.jpg", post.seasonOptions!![1].posterUrl)

        val oldJson = """{"id":7,"title":"Money Heist","content_type":"series","seasons":"3"}"""
        val old = gson.fromJson(oldJson, Post::class.java)
        assertFalse(old.isSeasonResult)
        assertNull(old.openSeasonEffective)
        assertEquals("3 Seasons", old.seasonsCountLabel)
    }

    @Test
    fun `family card labels its season count, season card labels itself`() {
        assertEquals("5 Seasons", breakingBad().seasonsCountLabel)
        assertEquals("2008 · Series · 5 Seasons", homePosterMetaLine(breakingBad()))
        assertEquals("2008 · 5 Seasons", posterMetaLine(breakingBad()))
        val seasonTwo = expandSearchSeasonCards(listOf(breakingBad()))[1]
        assertEquals("13 Episodes · 2009", posterMetaLine(seasonTwo))
        assertEquals("13 Episodes · 2009", homePosterMetaLine(seasonTwo))
    }

    @Test
    fun `detail route carries the open season, default forces none`() {
        assertEquals(
            "detail/10?autoplay=false&workId=-1&openSeason=2",
            Screen.Detail.createRoute(10, openSeason = 2),
        )
        assertEquals(
            "detail/0?autoplay=false&workId=99&openSeason=0",
            Screen.Detail.createRouteForWork(99),
        )
        assertEquals(
            "Breaking Bad — Season 2",
            detailSeasonIdentityTitle("Breaking Bad", 2),
        )
        assertEquals("Breaking Bad", detailSeasonIdentityTitle("Breaking Bad", null))
    }

    @Test
    fun `next season notice only when crossing a season`() {
        assertEquals(
            "Next season · Season 2 Episode 1",
            nextSeasonNotice(currentSeason = 1, nextSeason = 2, nextEpisode = 1),
        )
        assertNull(nextSeasonNotice(currentSeason = 1, nextSeason = 1, nextEpisode = 5))
        assertNull(nextSeasonNotice(currentSeason = 0, nextSeason = 2, nextEpisode = 1))
        assertNull(nextSeasonNotice(currentSeason = 1, nextSeason = null, nextEpisode = null))
    }
}
