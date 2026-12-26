package com.raddstream.app.ui.components

import com.raddstream.app.data.UserRegion
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireBrowseItem
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.network.models.listKey
import com.raddstream.app.network.models.openAudioEffective
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.viewmodel.SearchSort
import com.raddstream.app.viewmodel.dedupeDiscoveryRails
import com.raddstream.app.viewmodel.dedupeSearchGroupItems
import com.raddstream.app.viewmodel.detailWarmAudio
import com.raddstream.app.viewmodel.groupSearchResults
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner rule 25 Dec 2026: the poster names its audio — dub
 * Hindi/Urdu/Punjabi when available, else the original language
 * by name, else "Original"; never None, Eng Sub beside audio
 * only. Separate language posters of one title
 * (Hindi/Tamil/English/Chinese, same id) each name and open
 * their own audio with no extra step.
 */
class CardLanguageBadgeTest {

    private fun post(
        id: Int = 7,
        language: String? = null,
        languages: List<String?>? = null,
        originalLanguage: String? = null,
        industry: String? = null,
        englishSubtitled: Boolean? = null,
        cardLanguage: String? = null,
        openAudio: String? = null,
        hindiDubbed: Boolean? = null,
        year: Int? = 2024,
        releaseDate: String? = null,
    ) = Post(
        id = id,
        title = "Work",
        cleanTitle = "Work",
        year = year,
        releaseDate = releaseDate,
        contentType = "movie",
        language = language,
        languages = languages,
        originalLanguage = originalLanguage,
        industry = industry,
        englishSubtitled = englishSubtitled,
        cardLanguage = cardLanguage,
        openAudio = openAudio,
        hindiDubbed = hindiDubbed,
    )

    private fun pref(region: String, explicit: String? = null) =
        CardAudioPreference(regionId = region, explicitAudioLanguage = explicit)

    @Test
    fun futureTitleBadgeSaysComingSoonNeverLanguage() {
        val future = post(language = "Hindi", year = 2099)
        assertEquals("Coming soon", posterLanguageBadge(future))
        val released = post(language = "Hindi", year = 2024, releaseDate = "2024-01-10")
        assertEquals("Hindi", posterLanguageBadge(released))
    }

    @Test
    fun hindiDubbedAndEnglishOriginalBadgeWithoutLanguageList() {
        // Catalog claim alone never invents Hindi (Tantara shape:
        // hindi_dubbed=1, languages=[], original Korean -> Korean).
        assertEquals("English", TileAudioBadges.labelOrNull(post(hindiDubbed = true, originalLanguage = "English")))
        assertEquals("Korean", TileAudioBadges.labelOrNull(post(hindiDubbed = true, originalLanguage = "Korean")))
        assertEquals("English", TileAudioBadges.labelOrNull(post(originalLanguage = "English")))
        assertTrue(!TileAudioBadges.hasLanguageTruth(post(hindiDubbed = true)))
    }

    @Test
    fun `desi order hindi urdu punjabi then original`() {
        val all = post(language = "Punjabi, Urdu, Hindi, English", originalLanguage = "English")
        assertEquals("Hindi", posterLanguageBadge(all, pref(UserRegion.DESI_DUBS)))
        assertEquals(
            "Urdu",
            posterLanguageBadge(
                post(language = "Punjabi, Urdu, English", originalLanguage = "English"),
                pref(UserRegion.DESI_DUBS),
            ),
        )
        assertEquals(
            "Punjabi",
            posterLanguageBadge(
                post(language = "Punjabi, English", originalLanguage = "English"),
                pref(UserRegion.DESI_DUBS),
            ),
        )
        // No Desi track: the original by direct name.
        assertEquals(
            "English",
            posterLanguageBadge(
                post(language = "English, Korean", originalLanguage = "English"),
                pref(UserRegion.DESI_DUBS),
            ),
        )
        assertEquals(
            "Korean Eng Sub",
            posterLanguageBadge(
                post(language = "Korean", originalLanguage = "Korean", englishSubtitled = true),
                pref(UserRegion.DESI_DUBS),
            ),
        )
    }

    @Test
    fun `international english first east asian original then chinese korean japanese`() {
        val hollywoodHindi = post(language = "Hindi, English", originalLanguage = "English")
        assertEquals("English", posterLanguageBadge(hollywoodHindi, pref(UserRegion.INTERNATIONAL)))
        // East Asian: original leads even over a Hindi dub.
        val kdrama = post(
            language = "Hindi, Korean", originalLanguage = "Korean", englishSubtitled = true,
        )
        assertEquals("Korean Eng Sub", posterLanguageBadge(kdrama, pref(UserRegion.EAST_ASIAN)))
        // Original absent from tracks: Chinese, then Korean, then Japanese.
        assertEquals(
            "Chinese",
            posterLanguageBadge(
                post(language = "Japanese, Korean, Chinese", originalLanguage = "Thai"),
                pref(UserRegion.EAST_ASIAN),
            ),
        )
        assertEquals(
            "Korean",
            posterLanguageBadge(
                post(language = "Japanese, Korean", originalLanguage = "Thai"),
                pref(UserRegion.EAST_ASIAN),
            ),
        )
        assertEquals(
            "Japanese",
            posterLanguageBadge(
                post(language = "Japanese, Hindi", originalLanguage = "Thai"),
                pref(UserRegion.EAST_ASIAN),
            ),
        )
    }

    @Test
    fun `explicit settings pick leads region player default leaves original`() {
        val tamilHindi = post(language = "Hindi, Tamil", originalLanguage = "Tamil")
        assertEquals(
            "Tamil",
            posterLanguageBadge(tamilHindi, pref(UserRegion.DESI_DUBS, explicit = "Tamil")),
        )
        // Explicit pick not carried: region order still answers.
        assertEquals(
            "Hindi",
            posterLanguageBadge(tamilHindi, pref(UserRegion.DESI_DUBS, explicit = "Urdu")),
        )
        // Explicit Player default: no region stance, original leads.
        assertEquals(
            "Tamil",
            posterLanguageBadge(
                tamilHindi, pref(UserRegion.DESI_DUBS, explicit = "Player default"),
            ),
        )
    }

    @Test
    fun `eng sub only proven beside audio never instead of it`() {
        assertEquals(
            "", // proven-audio only: Eng Sub alone paints no badge
            posterLanguageBadge(post(englishSubtitled = true), pref(UserRegion.DESI_DUBS)),
        )
        assertEquals(
            "Chinese Eng Sub",
            posterLanguageBadge(
                post(language = "Chinese", englishSubtitled = true),
                pref(UserRegion.DESI_DUBS),
            ),
        )
        assertEquals(
            "Telugu",
            posterLanguageBadge(post(language = "Telugu"), pref(UserRegion.DESI_DUBS)),
        )
        assertEquals(
            "Korean",
            posterLanguageBadge(
                post(language = "Korean", englishSubtitled = false),
                pref(UserRegion.DESI_DUBS),
            ),
        )
    }

    @Test
    fun `separate language posters name and open their own audio`() {
        val tracks = listOf("Hindi", "Tamil", "English", "Chinese")
        val cards = tracks.map { lang ->
            post(
                languages = tracks,
                originalLanguage = "Tamil",
                cardLanguage = lang,
                openAudio = lang,
            )
        }
        // Even a Desi viewer sees each poster's own language.
        assertEquals(
            tracks,
            cards.map { posterLanguageBadge(it, pref(UserRegion.DESI_DUBS)) },
        )
        assertEquals(
            tracks.map { it.lowercase() },
            cards.map { it.openAudioEffective },
        )
        // Same id, different card language: different list cells.
        assertEquals(4, cards.map { it.listKey }.distinct().size)
        // A card word the tracks contradict is never painted.
        val lying = post(
            languages = listOf("Hindi"), originalLanguage = "Hindi",
            cardLanguage = "Tamil", openAudio = "Tamil",
        )
        assertEquals("Hindi", posterLanguageBadge(lying, pref(UserRegion.DESI_DUBS)))
    }

    @Test
    fun `search collapses language posters to one truthful card`() {
        // APK4740 Saiyaara duplicates: same work, Hindi+Tamil
        // posters = ONE Search card, preferred truthful audio kept.
        val tracks = listOf("Hindi", "Tamil")
        val hindi = post(languages = tracks, cardLanguage = "Hindi", openAudio = "Hindi")
            .copy(workRef = "work-7")
        val tamil = post(languages = tracks, cardLanguage = "Tamil", openAudio = "Tamil")
            .copy(workRef = "work-7")
        val hindiTwin = hindi.copy()
        assertEquals(
            listOf("hindi"),
            dedupeSearchGroupItems(listOf(hindi, tamil, hindiTwin))
                .map { it.cardLanguageEffective },
        )
        val grouped = groupSearchResults(
            listOf(tamil, hindi), SearchSort.TITLE, query = "Work",
            preferredCardLanguages = listOf("hindi", "urdu", "punjabi"),
        ).flatMap { it.items }
        assertEquals(listOf("hindi"), grouped.map { it.cardLanguageEffective })
        val (trending, recommended) = dedupeDiscoveryRails(listOf(hindi), listOf(tamil, hindi))
        assertEquals(1, trending.size)
        assertEquals(listOf("tamil"), recommended.map { it.cardLanguageEffective })
    }

    @Test
    fun `post wire carries languages original hindiDubbed cardLanguage openAudio`() {
        val json = """
            {"id":7,"title":"Work","language":"Hindi, Tamil",
             "languages":["Hindi","Tamil"],"original":"Tamil",
             "hindi_dubbed":true,"card_language":"Tamil","open_audio":"Tamil"}
        """.trimIndent()
        val parsed = buildRaddGson().fromJson(json, Post::class.java)
        assertEquals(listOf("Hindi", "Tamil"), parsed.languages)
        assertEquals("Tamil", parsed.originalLanguage)
        assertEquals(true, parsed.hindiDubbed)
        assertEquals("tamil", parsed.cardLanguageEffective)
        assertEquals("tamil", parsed.openAudioEffective)
        assertEquals("Tamil", posterLanguageBadge(parsed, pref(UserRegion.DESI_DUBS)))
    }

    @Test
    fun `v2 wire carries languages original hindiDubbed cardLanguage openAudio`() {
        val json = """
            {"id":42,"title":"Work","work_type":"movie",
             "languages":["Hindi","Chinese"],"original_language":"Chinese",
             "hindi_dubbed":true,"card_language":"Chinese","open_audio":"Chinese",
             "english_subtitled":true}
        """.trimIndent()
        val item = buildRaddGson().fromJson(json, WireBrowseItem::class.java)
        val mapped = item.toPost()
        assertEquals(listOf("Hindi", "Chinese"), mapped.languages)
        assertEquals("Chinese", mapped.originalLanguage)
        assertEquals(true, mapped.hindiDubbed)
        assertEquals("chinese", mapped.cardLanguageEffective)
        assertEquals("chinese", mapped.openAudioEffective)
        assertEquals("Chinese", posterLanguageBadge(mapped, pref(UserRegion.DESI_DUBS)))
    }

    @Test
    fun `detail route and session carry tapped audio no extra step`() {
        assertTrue(
            Screen.Detail.createRoute(7, openAudio = "tamil").contains("openAudio=tamil"),
        )
        assertTrue(
            Screen.Detail.createRouteForWork(42L, openAudio = "tamil")
                .contains("openAudio=tamil"),
        )
        // Session audio outranks the region word; unreadable falls back.
        assertEquals("Tamil", detailWarmAudio(UserRegion.DESI_DUBS, "tamil"))
        assertEquals("Hindi", detailWarmAudio(UserRegion.DESI_DUBS, "not-a-language"))
        assertEquals("Hindi", detailWarmAudio(UserRegion.DESI_DUBS, null))
    }

    @Test
    fun `no dual on home search hero detail similar poster surfaces`() {
        // Label matrix: two/three tracks never read Dual/Original.
        val rows = listOf(
            post(language = "Hindi, English", originalLanguage = "English"),
            post(language = "Urdu, Hindi", originalLanguage = "Hindi"),
            post(language = "Korean, Hindi, Japanese", originalLanguage = "Korean"),
            post(language = "English, Tamil, Telugu", originalLanguage = "Tamil"),
        )
        for (region in UserRegion.ALL) {
            for (row in rows) {
                val label = posterLanguageBadge(row, pref(region))
                assertFalse("label=$label region=$region", label == "Dual" || label == "Original")
                assertFalse(heroMetaLine(row, preference = pref(region)).contains("Dual"))
            }
        }
        // Source proof: the poster surfaces paint through
        // PosterCard/TileAudioBadges/heroMetaLine, and none of
        // them carries a Dual badge word. Detail-similar is a
        // PosterCard grid, so it inherits the same pill.
        val posterSurfaces = listOf(
            "app/src/main/kotlin/com/raddstream/app/ui/components/PosterCard.kt",
            "app/src/main/kotlin/com/raddstream/app/ui/components/AudioBadgeChips.kt",
            "app/src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt",
            "app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
            "app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt",
            "app/src/main/kotlin/com/raddstream/app/ui/screens/BrowseScreen.kt",
        )
        for (path in posterSurfaces) {
            val text = src(path)
            assertFalse(path, text.contains("\"Dual\""))
            assertFalse(path, text.contains("DUAL_AUDIO"))
        }
        val detail = src(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue(detail.contains("PosterCard("))
        assertFalse(detail.contains("\"Dual\""))
        assertEquals(
            "Hindi",
            WireText.cardBadgeLabel(listOf("hindi", "english"), true, listOf("english")),
        )
    }

    private fun src(path: String): String {
        val candidates = listOf(
            File(path), File("App/$path"), File("../$path"), File("../../$path"),
        )
        return candidates.first { it.isFile }.readText()
    }
}
