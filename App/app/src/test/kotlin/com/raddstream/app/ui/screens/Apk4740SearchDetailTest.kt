package com.raddstream.app.ui.screens

import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.DetailPerson
import com.raddstream.app.network.models.EpisodeGuideEntry
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.SeasonOption
import com.raddstream.app.network.models.WireWorkDetailResponse
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.SearchSort
import com.raddstream.app.viewmodel.collapseLanguagePosters
import com.raddstream.app.viewmodel.groupSearchResults
import com.raddstream.app.viewmodel.optimisticDetailFromPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK4740 Search/Detail flaw regressions. */
class Apk4740SearchDetailTest {

    private fun saiyaara(lang: String, carried: List<String>) = Post(
        id = 11, title = "Saiyaara", cleanTitle = "Saiyaara", year = 2025,
        contentType = "movie", workRef = "sample-11",
        languages = carried, language = carried.joinToString(", "),
        originalLanguage = "Hindi", cardLanguage = lang, openAudio = lang,
    )

    @Test fun saiyaaraLanguagePostersCollapseToOnePreferredCard() {
        val cards = listOf("Tamil", "English", "Hindi").map {
            saiyaara(it, listOf("Hindi", "Tamil", "English"))
        }
        val grouped = groupSearchResults(
            cards, SearchSort.TITLE, query = "Saiyaara",
            languageCards = true,
            preferredCardLanguages = listOf("hindi", "urdu", "punjabi"),
        ).flatMap { it.items }
        assertEquals(1, grouped.size)
        assertEquals("hindi", grouped.single().cardLanguageEffective)
    }

    @Test fun saiyaaraSameIdDifferentHandlesCollapseToHindi() {
        // Live flaw 25 Dec 2026: Saiyaara id 2623 showed x3
        // (Hindi/Arabic/French) because each language card
        // carried its own family/work handle and type word, so
        // the family-key collapse never saw its twins. Same
        // title id is the same title; Hindi (region) is kept.
        fun card(lang: String, type: String) = Post(
            id = 2623, title = "Saiyaara", cleanTitle = "Saiyaara",
            year = 2025, contentType = type,
            familyId = "saiyaara-" + lang.lowercase(),
            workRef = "saiyaara-" + lang.lowercase(),
            languages = listOf("Hindi", "Arabic", "French"),
            language = "Hindi, Arabic, French",
            originalLanguage = "Hindi",
            cardLanguage = lang, openAudio = lang,
        )
        val grouped = groupSearchResults(
            listOf(
                card("Arabic", "movie"), card("French", "series"),
                card("Hindi", "movie"),
            ),
            SearchSort.TITLE, query = "Saiyaara",
            preferredCardLanguages = listOf("hindi", "urdu", "punjabi"),
        ).flatMap { it.items }
        assertEquals(1, grouped.size)
        assertEquals("hindi", grouped.single().cardLanguageEffective)
    }

    @Test fun originalCardBeatsOtherLanguageCards() {
        // No region card: Original leads Arabic/French.
        fun card(lang: String) = Post(
            id = 2623, title = "Saiyaara", cleanTitle = "Saiyaara",
            year = 2025, contentType = "movie",
            familyId = "fam-" + lang.lowercase(),
            languages = listOf("English", "Arabic", "French"),
            originalLanguage = "English",
            cardLanguage = lang, openAudio = lang,
        )
        val kept = collapseLanguagePosters(
            listOf(card("Arabic"), card("French"), card("English")),
            listOf("hindi", "urdu", "punjabi"),
        )
        assertEquals(listOf("english"), kept.map { it.cardLanguageEffective })
    }

    @Test fun sameIdSeasonsStaySeparateAndSentinelIdsNeverMerge() {
        fun season(n: Int, lang: String) = Post(
            id = 99, title = "Show", cleanTitle = "Show", year = 2016,
            contentType = "series",
            familyId = "show-" + lang.lowercase(),
            resultKind = "season", seasonNumber = n, openSeason = n,
            languages = listOf("Hindi", "Arabic"),
            cardLanguage = lang, openAudio = lang,
        )
        val kept = collapseLanguagePosters(
            listOf(
                season(1, "Arabic"), season(1, "Hindi"),
                season(2, "Arabic"), season(2, "Hindi"),
            ),
            listOf("hindi", "urdu", "punjabi"),
        )
        assertEquals(listOf(1, 2), kept.mapNotNull { it.openSeason }.sorted())
        assertTrue(kept.all { it.cardLanguageEffective == "hindi" })
        // Sentinel id 0 is shared by unrelated v2 rows: no merge.
        val unrelated = collapseLanguagePosters(
            listOf(
                Post(id = 0, title = "Alpha", familyId = "a", cardLanguage = "Hindi"),
                Post(id = 0, title = "Beta", familyId = "b", cardLanguage = "Arabic"),
            ),
            listOf("hindi"),
        )
        assertEquals(2, unrelated.size)
    }

    @Test fun lyingCardLanguageLosesToTruthfulAudio() {
        val lying = saiyaara("Tamil", listOf("Hindi"))
        val truthful = saiyaara("Hindi", listOf("Hindi"))
        val kept = collapseLanguagePosters(
            listOf(lying, truthful), listOf("tamil", "hindi"),
        )
        assertEquals(listOf("hindi"), kept.map { it.cardLanguageEffective })
    }

    @Test fun seasonsStaySeparateWhenLanguageCardsCollapse() {
        fun season(n: Int, lang: String) = Post(
            id = 12, title = "Show", cleanTitle = "Show", year = 2016,
            contentType = "series", familyId = "12", workRef = "sample-12",
            resultKind = "season", seasonNumber = n, openSeason = n,
            languages = listOf("Hindi", "English"),
            cardLanguage = lang, openAudio = lang,
        )
        val grouped = groupSearchResults(
            listOf(season(1, "English"), season(1, "Hindi"),
                season(2, "English"), season(2, "Hindi")),
            SearchSort.TITLE, query = "Show",
            preferredCardLanguages = listOf("hindi"),
        ).flatMap { it.items }
        assertEquals(listOf(1, 2), grouped.mapNotNull { it.openSeason }.sorted())
        assertTrue(grouped.all { it.cardLanguageEffective == "hindi" })
    }

    @Test fun seasonTwoDateIsSeasonTrueNeverSeasonOne() {
        val post = PostDetail(
            id = 12, title = "Show", year = 2016, releaseDate = "2016-07-15",
            contentType = "series",
            seasonOptions = listOf(
                SeasonOption(seasonNumber = 1, year = 2016, airDate = "2016-07-15"),
                SeasonOption(seasonNumber = 2, year = 2017, airDate = "2017-10-27"),
            ),
        )
        assertTrue(detailSeasonYearOrDateLabel(post, 2, 2026)!!.contains("2017"))
        assertTrue(detailSeasonYearOrDateLabel(post, 1, 2026)!!.contains("2016"))
        // No proven own date for S3: honest none, not S1's date.
        assertNull(detailSeasonYearOrDateLabel(post, 3, 2026))
        // Guide air dates alone also prove the season year.
        val guideOnly = post.copy(
            seasonOptions = null,
            episodeGuideRows = listOf(
                EpisodeGuideEntry(season = 2, episode = 1, airDate = "2017-10-27"),
            ),
        )
        assertTrue(detailSeasonYearOrDateLabel(guideOnly, 2, 2026)!!.contains("2017"))
    }

    @Test fun episodeRowNamesCleanTitleElseHonestEpisodeN() {
        fun ep(title: String?) = EpisodeGroup(
            season = 2, numberWithinSeason = 3, absoluteNumber = 11,
            title = title, prints = emptyList(),
        )
        assertEquals("Episode 3 \u00b7 The Pollywog", episodeRowTitle(ep("The Pollywog")))
        assertEquals("Episode 3 \u00b7 The Pollywog", episodeRowTitle(ep("Episode 3 - The Pollywog")))
        assertEquals("Episode 3", episodeRowTitle(ep(null)))
        assertEquals("Episode 3", episodeRowTitle(ep("1080p WEB-DL H264 [Hindi Sub]")))
        assertEquals("Episode 3", episodeRowTitle(ep("Show.S02E03.720p.mkv")))
    }

    @Test fun v2DetailKeepsCastPeopleSeasonOptionsAndGuideTitle() {
        val json = """
            {"ok":true,"v1_post_id":11,
             "cast_names":"Ahaan Panday, Aneet Padda",
             "cast_people":[{"name":"Ahaan Panday","photo_url":"https://img/a.jpg","character":"Krish"},
                            {"name":"Aneet Padda","photo_url":null,"character":"Vaani"}],
             "director_people":[{"name":"Mohit Suri"}],
             "season_options":[{"season_number":2,"year":2017,"air_date":"2017-10-27"}],
             "episode_guide":[{"season":2,"episode":3,"unit_id":99,
               "title":"The Pollywog","air_date":"2017-10-27",
               "audio_languages":["English"],"audio_truth":"proven"}],
             "work":{"id":11,"title":"Saiyaara","year":2025,"work_type":"movie"}}
        """.trimIndent()
        val detail = buildRaddGson().fromJson(json, WireWorkDetailResponse::class.java)
            .toPostDetail("https://example.invalid")!!
        assertEquals(listOf("Ahaan Panday", "Aneet Padda"),
            detail.castPeople!!.map { it.name })
        assertEquals("Mohit Suri", detail.directorPeople!!.single().name)
        assertEquals(2017, detail.seasonOptions!!.single().year)
        val guide = detail.episodeGuide.single()
        assertEquals("The Pollywog", guide.title)
        assertEquals(99, guide.unitId)
        assertEquals("2017-10-27", guide.airDate)
        // Top-2 Starring line from the merged cast.
        assertEquals("Starring Ahaan Panday, Aneet Padda",
            detailStarringLine(detail.castPeople!!.map { it.name }))
    }

    @Test fun optimisticDetailCarriesCastAndSeasonTruth() {
        val post = saiyaara("Hindi", listOf("Hindi")).copy(
            castNames = "Ahaan Panday, Aneet Padda",
            releaseDate = "2025-07-18",
            seasonOptions = listOf(SeasonOption(seasonNumber = 2, year = 2017)),
            seasonYear = 2017, openSeason = 2, resultKind = "season",
            seasonNumber = 2,
        )
        val optimistic = optimisticDetailFromPost(post)
        assertEquals("Ahaan Panday, Aneet Padda", optimistic.castNames)
        assertEquals(2017, optimistic.seasonOptions!!.single().year)
        assertEquals(2, optimistic.openSeason)
    }

    @Test fun castPeopleAloneDerivesCastNames() {
        val response = WireWorkDetailResponse(
            ok = true,
            castPeople = listOf(DetailPerson(name = "A"), DetailPerson(name = "B")),
            work = com.raddstream.app.network.models.WireDetailWork(
                id = 1, title = "Film", workType = "movie",
            ),
        )
        assertEquals("A, B", response.toPostDetail("https://x.invalid")!!.castNames)
    }
}
