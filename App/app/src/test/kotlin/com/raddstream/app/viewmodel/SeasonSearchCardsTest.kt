package com.raddstream.app.viewmodel

import com.google.gson.Gson
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireBrowseResponse
import com.raddstream.app.network.models.listKey
import com.raddstream.app.network.models.seasonOptionsEffective
import com.raddstream.app.network.models.seasonsCountEffective
import com.raddstream.app.network.models.SeasonOption
import com.raddstream.app.network.models.SuggestItem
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
        assertEquals("2009 · 13 Episodes", cards[1].seasonCardMeta)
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
        assertEquals("Season 2 · 2009 · 13 Episodes", posterMetaLine(seasonTwo))
        assertEquals("Season 2 · 2009 · 13 Episodes", homePosterMetaLine(seasonTwo))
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

    // Real live v2 search wire (Frankfurt :18082, 24 Dec 2026):
    // one season row per proven season, same id, season_options on
    // every row. WireBrowseItem used to drop all season fields.
    private fun wirePosts(json: String): List<Post> =
        Gson().fromJson(json, WireBrowseResponse::class.java).items.map { it.toPost() }

    @Test
    fun `live wire Breaking Bad 4386 keeps seasons 1 to 5`() {
        val options = """[{"season_number":1,"label":"Season 1","episode_count":7,"open_season":1},
          {"season_number":2,"label":"Season 2","episode_count":13,"open_season":2},
          {"season_number":3,"label":"Season 3","episode_count":13,"open_season":3},
          {"season_number":4,"label":"Season 4","episode_count":13,"open_season":4},
          {"season_number":5,"label":"Season 5","episode_count":16,"open_season":5}]"""
        val rows = (1..5).joinToString(",") { season ->
            val episodes = listOf(7, 13, 13, 13, 16)[season - 1]
            """{"id":4386,"work_ref":"sample-4386","title":"Breaking Bad (Now in Hindi)",
               "work_type":"series","seasons":5,"episodes":62,"result_kind":"season",
               "family_id":4386,"seasons_count":5,"season_number":$season,
               "season_label":"Season $season","open_season":$season,
               "episode_count":$episodes,"season_options":$options}"""
        }
        val posts = wirePosts("""{"ok":true,"items":[$rows]}""")
        assertEquals(listOf(1, 2, 3, 4, 5), posts.map { it.openSeasonEffective })
        assertTrue(posts.all { it.isSeasonResult && it.familyId == "4386" && it.seasonsCount == 5 })
        assertEquals(5, posts.map { it.listKey }.distinct().size)
        assertEquals("13 Episodes", posts[1].seasonCardMeta)
        val grouped = groupSearchResults(posts, SearchSort.DEFAULT, query = "Breaking Bad")
            .flatMap { it.items }
        assertEquals(listOf(1, 2, 3, 4, 5), grouped.map { it.openSeasonEffective })
    }

    @Test
    fun `live wire Squid 4219 and Naruto 9875 keep every proven season`() {
        fun rows(id: Int, title: String, type: String, counts: List<Int>): String {
            val options = counts.mapIndexed { index, count ->
                """{"season_number":${index + 1},"label":"Season ${index + 1}","episode_count":$count,"open_season":${index + 1}}"""
            }.joinToString(",", "[", "]")
            return counts.mapIndexed { index, count ->
                """{"id":$id,"title":"$title","work_type":"$type","seasons":${counts.size},
                   "result_kind":"season","family_id":$id,"seasons_count":${counts.size},
                   "season_number":${index + 1},"season_label":"Season ${index + 1}",
                   "open_season":${index + 1},"episode_count":$count,
                   "season_options":$options}"""
            }.joinToString(",")
        }
        val squid = wirePosts(
            """{"ok":true,"items":[${rows(4219, "Squid Game", "series", listOf(9, 7, 6))}]}""",
        )
        assertEquals(listOf(1, 2, 3), squid.map { it.openSeasonEffective })
        assertEquals(listOf(9, 7, 6), squid.map { it.episodeCount })
        val naruto = wirePosts(
            """{"ok":true,"items":[${rows(9875, "Naruto", "anime", listOf(24, 24, 24, 24))}]}""",
        )
        assertEquals(listOf(1, 2, 3, 4), naruto.map { it.openSeasonEffective })
        assertTrue(naruto.all { it.contentType == "series" && it.seasonsCount == 4 })
        assertEquals(4, naruto.map { it.listKey }.distinct().size)
    }

    @Test
    fun `live wire One Piece 6609 proven 12 of 23, sparse options only`() {
        // seasons=23 is the claimed run; seasons_count=12 + sparse
        // options are the proven seasons. Never invent S10/S11/etc.
        val proven = listOf(
            1 to 15, 2 to 11, 3 to 10, 4 to 10, 5 to 3, 6 to 5,
            7 to 2, 8 to 16, 9 to 3, 12 to 1, 13 to 5, 23 to 1,
        )
        val options = proven.joinToString(",", "[", "]") { (season, count) ->
            """{"season_number":$season,"label":"Season $season","episode_count":$count,"open_season":$season}"""
        }
        val season23 = wirePosts(
            """{"ok":true,"items":[{"id":6609,"title":"One Piece","work_type":"anime",
               "seasons":23,"episodes":487,"result_kind":"season","family_id":6609,
               "seasons_count":12,"season_number":23,"season_label":"Season 23",
               "open_season":23,"episode_count":1,"season_options":$options}]}""",
        ).single()
        assertEquals(23, season23.openSeasonEffective)
        assertEquals(12, season23.seasonsCountEffective)
        assertEquals(
            proven.map { it.first },
            season23.seasonOptionsEffective.map { it.seasonNumber },
        )
        // Family row expands to the 12 proven seasons, not 1..23.
        val family = season23.copy(
            resultKind = "title", seasonNumber = null, seasonLabel = null,
            openSeason = null, episodeCount = null,
        )
        val cards = expandSearchSeasonCards(listOf(family))
        assertEquals(proven.map { it.first }, cards.map { it.openSeasonEffective })
        assertEquals(12, cards.map { it.listKey }.distinct().size)
    }

    @Test
    fun `picked season scope beats other-season resume, same-season resume wins`() {
        // Picked S2, resume S1E5, next S2E1: primary is S2E1 everywhere.
        assertEquals(2 to 1, pickedPrimaryScope(2, 1 to 5, 2 to 1))
        assertFalse(resumeInPickedScope(2, 1))
        // Resume inside picked season still wins.
        assertEquals(2 to 3, pickedPrimaryScope(2, 2 to 3, 2 to 1))
        assertTrue(resumeInPickedScope(2, 2))
        // No pick: old rule, resume first.
        assertEquals(1 to 5, pickedPrimaryScope(null, 1 to 5, 1 to 6))
        // Picked season with no next: never another season.
        assertNull(pickedPrimaryScope(2, 1 to 5, null))
        // Stale prepare verdict from another season is stale; same
        // season fallback verdict is not.
        val stale = DownloadPrepareState.Ready(
            qualities = emptyList(), verifiedEpisode = 1 to 1, targetEpisode = 1 to 1,
        )
        assertTrue(prepareVerdictStaleForScope(stale, 2 to 1))
        val fallback = DownloadPrepareState.Ready(
            qualities = emptyList(), verifiedEpisode = 2 to 4, targetEpisode = 2 to 1,
        )
        assertFalse(prepareVerdictStaleForScope(fallback, 2 to 1))
    }

    @Test
    fun `APK4625 picked season survives pre-layout publish, never demotes to Season 1`() {
        // Search Season 3 card: Detail publishes before layout lands
        // (publishedNext/default both null), then with a partial
        // layout whose default is Season 1. The pick stands both times.
        assertEquals(3, resolveEpisodeRowSeason(true, 3, null, null))
        assertEquals(3, resolveEpisodeRowSeason(true, 3, 1, 1))
        // Rail chip pick likewise; no pick keeps the old rule.
        assertEquals(2, resolveEpisodeRowSeason(true, 2, 1, 1))
        assertEquals(1, resolveEpisodeRowSeason(false, null, 1, 1))
        assertEquals(4, resolveEpisodeRowSeason(false, null, null, 4))
    }

    @Test
    fun `APK4625 counts name ready of total, never ready as total`() {
        // Live One Piece shape: S3 card 10 ready of 14, family
        // 15 ready seasons of 23 source seasons.
        val seasonThree = Post(
            id = 6609, title = "One Piece", contentType = "series",
            resultKind = "season", seasonNumber = 3, openSeason = 3,
            episodeCount = 10, readyEpisodeCount = 10, totalEpisodeCount = 14,
            seasons = "23", seasonsCount = 15,
        )
        assertEquals("10 of 14 episodes ready", seasonThree.seasonCardMeta)
        val family = seasonThree.copy(
            resultKind = "title", seasonNumber = null, openSeason = null,
        )
        assertEquals("15 of 23 seasons ready", family.seasonsCountLabel)
        // Fully ready keeps the plain words.
        val full = seasonThree.copy(
            episodeCount = 14, readyEpisodeCount = 14, seasons = "15",
        )
        assertEquals("14 Episodes", full.seasonCardMeta)
        assertEquals("15 Seasons", full.copy(
            resultKind = "title", seasonNumber = null, openSeason = null,
        ).seasonsCountLabel)
        // Wire carries ready/total through v2 browse parsing.
        val wire = Gson().fromJson(
            """{"ok":true,"items":[{"id":6609,"title":"One Piece",
               "work_type":"anime","seasons":23,"result_kind":"season",
               "season_number":3,"open_season":3,"episode_count":10,
               "ready_episode_count":10,"total_episode_count":14,
               "seasons_count":15}]}""",
            WireBrowseResponse::class.java,
        ).items.single().toPost()
        assertEquals("10 of 14 episodes ready", wire.seasonCardMeta)
        assertEquals(3, wire.openSeasonEffective)
    }

    @Test
    fun `APK4625 season suggestion keeps identity through chip tap`() {
        val season = SuggestItem(
            id = 6609, title = "One Piece", resultKind = "season",
            seasonNumber = 2, seasonLabel = "Season 2", openSeason = 2,
        )
        assertEquals("One Piece — Season 2", season.displayLabel)
        assertEquals("One Piece Season 2", season.searchQuery)
        // A real title that merely contains the words stays itself.
        val movie = SuggestItem(id = 3856, title = "Open Season 2", resultKind = "title")
        assertEquals("Open Season 2", movie.displayLabel)
        assertEquals("Open Season 2", movie.searchQuery)
    }
}
