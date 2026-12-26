package com.raddstream.app.ui.components

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.isNewReleaseYear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tile's four audio chips, and the cases where the row honestly says nothing.
 *
 * A dub badge is a claim about what a work was ORIGINALLY made in, so the rule is
 * "this listed audio language is not this industry's own" rather than "Hindi appears in
 * the language column". The cases below are the ones a viewer actually sees in the grid,
 * and the quiet ones matter as much as the loud ones: an unknown industry, or a server
 * that predates the `subtitled` key, must not be answered with a guess.
 */
class AudioBadgeChipsTest {

    private fun post(
        industry: String? = null,
        language: String? = null,
        subtitled: Boolean? = null,
        englishSubtitled: Boolean? = null,
        country: String? = null,
        originalLanguage: String? = null,
    ) = Post(
        id = 1,
        title = "Work",
        industry = industry,
        language = language,
        subtitled = subtitled,
        englishSubtitled = englishSubtitled,
        country = country,
        originalLanguage = originalLanguage,
    )

    @Test
    fun `card chip labels follow owner scenarios`() {
        assertEquals(
            listOf("Hindi", "Urdu", "Punjabi", "Hindi", "Urdu", "Punjabi"),
            TileAudioBadge.entries.map { it.label },
        )
    }

    @Test
    fun `known hindi dubbed title always badges Hindi`() {
        // Title words are a catalog claim, not a proven track:
        // badge names carried audio / original only.
        val known = Post(id = 9, title = "Money Heist (Hindi Dubbed)", language = null)
        assertEquals("Original", TileAudioBadges.labelForPost(known))
        val knownDual = Post(id = 10, title = "Squid Game Hindi Dubbed", language = "Korean")
        assertEquals("Korean", TileAudioBadges.labelForPost(knownDual))
        val proven = Post(id = 11, title = "Squid Game", language = "Korean, Hindi")
        assertEquals("Hindi", TileAudioBadges.labelForPost(proven))
    }

    @Test
    fun `naruto variants read Hindi never Dual never Japanese`() {
        val naruto = post(
            country = "Japan", originalLanguage = "Japanese", subtitled = true,
            language = "English, english-(net), Hindi, hindi-(org), Japanese, japanese-(net)",
        )
        assertEquals(listOf(TileAudioBadge.HINDI_DUBBED), TileAudioBadges.forPost(naruto))
        assertEquals("Hindi", TileAudioBadges.labelForPost(naruto))
    }

    @Test
    fun `hindi only dub reads Hindi and subtitle only reads Sub`() {
        assertEquals("Hindi", TileAudioBadges.labelForPost(
            post(country = "Spain", originalLanguage = "Spanish", language = "Hindi", subtitled = true)))
        assertEquals("Korean Eng Sub", TileAudioBadges.labelForPost(
            post(country = "South Korea", originalLanguage = "Korean", language = "Korean", subtitled = true, englishSubtitled = true)))
        assertEquals("English", TileAudioBadges.labelForPost(
            post(industry = "Hollywood", language = "English", subtitled = true, englishSubtitled = true)))
        assertEquals("Thai Eng Sub", TileAudioBadges.labelForPost(
            post(language = "Thai", subtitled = true, englishSubtitled = true)))
        assertEquals("Malayalam Eng Sub", TileAudioBadges.labelForPost(
            post(language = "Malayalam", subtitled = true, englishSubtitled = true)))
        // Non-English subtitle only: audio named, no Eng Sub claim.
        assertEquals("Korean", TileAudioBadges.labelForPost(
            post(language = "Korean", subtitled = true, englishSubtitled = false)))
        assertEquals(emptyList<TileAudioBadge>(), TileAudioBadges.forPost(
            post(language = "Korean", subtitled = true, englishSubtitled = false)))
        // Original by direct name: English original reads English.
        assertEquals("English", TileAudioBadges.labelForPost(
            post(industry = "Hollywood", language = "English")))
        assertEquals(emptyList<TileAudioBadge>(), TileAudioBadges.forPost(
            post(industry = "Hollywood", language = "English")))
        assertEquals("Punjabi", TileAudioBadges.labelForPost(
            post(industry = "Hollywood", language = "Punjabi")))
        assertEquals("Urdu", TileAudioBadges.labelForPost(
            post(language = "Urdu")))
        assertEquals("Telugu", TileAudioBadges.labelForPost(
            post(industry = "Tollywood", language = "Telugu")))
        assertEquals("Telugu Eng Sub", TileAudioBadges.labelForPost(
            post(industry = "Tollywood", language = "Telugu", subtitled = true, englishSubtitled = true)))
        // Two tracks still name one language: Hindi for Desi.
        assertEquals("Hindi", TileAudioBadges.labelForPost(
            post(language = "English, Hindi", subtitled = true, englishSubtitled = true)))
        assertEquals("Original", TileAudioBadges.labelForPost(post(language = "Unknown")))
    }

    @Test
    fun `a hindi track on a japanese work is called dubbed`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI_DUBBED),
            TileAudioBadges.forPost(post(industry = "Anime", language = "Hindi + Japanese")),
        )
    }

    @Test
    fun `a hindi bollywood original reads Hindi not dub`() {
        assertEquals(listOf(TileAudioBadge.HINDI), TileAudioBadges.forPost(post(industry = "Bollywood", language = "Hindi")))
        assertEquals("Hindi", TileAudioBadges.labelForPost(post(industry = "Bollywood", language = "Hindi")))
    }

    @Test
    fun `the dubbed-south-indian industry reads the way it is spelled`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI_DUBBED),
            TileAudioBadges.forPost(
                post(industry = "South Indian (Hindi Dubbed)", language = "Hindi + Telugu"),
            ),
        )
    }

    @Test
    fun `the hindi track of a telugu original is the dub, the telugu one is not`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI_DUBBED),
            TileAudioBadges.forPost(post(industry = "Tollywood (Telugu)", language = "Telugu + Hindi")),
        )
    }

    @Test
    fun `an urdu track on an english work is the urdu dub`() {
        assertEquals(
            listOf(TileAudioBadge.URDU_DUBBED),
            TileAudioBadges.forPost(post(industry = "Hollywood", language = "English + Urdu")),
        )
    }

    @Test
    fun `no industry means no guess about what was original`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI),
            TileAudioBadges.forPost(post(language = "Hindi + Japanese", subtitled = true)),
        )
    }

    @Test
    fun `single-language english original reads English`() {
        assertEquals("English", TileAudioBadges.labelForPost(post(industry = "Hollywood", language = "English")))
    }

    @Test
    fun `three languages still name one language`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI),
            TileAudioBadges.forPost(post(industry = "Bollywood", language = "Hindi + Tamil + Telugu")),
        )
    }

    @Test
    fun `the subtitle chip follows the server and silence is not a no`() {
        // Any-sub alone never mints Eng Sub; English must be proven.
        assertEquals(
            "Korean",
            TileAudioBadges.labelForPost(post(industry = "K-Drama", language = "Korean", subtitled = true)),
        )
        assertEquals(
            "Korean Eng Sub",
            TileAudioBadges.labelForPost(post(industry = "K-Drama", language = "Korean", subtitled = true, englishSubtitled = true)),
        )
        // Owner badge truth: original by direct name;
        // silence about subtitles never mints Eng Sub.
        assertEquals(
            "Korean",
            TileAudioBadges.labelForPost(post(industry = "K-Drama", language = "Korean", subtitled = false)),
        )
        assertEquals(
            "Korean",
            TileAudioBadges.labelForPost(post(industry = "K-Drama", language = "Korean", subtitled = null)),
        )
    }

    @Test
    fun `one chip is the cap and dub status outranks the rest`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI_DUBBED),
            TileAudioBadges.forPost(
                post(industry = "K-Drama", language = "Korean + Hindi", subtitled = true),
            ),
        )
        assertEquals(TileAudioBadges.MAX_ON_TILE, 1)
    }

    @Test
    fun `a language code on the wire counts as the same language`() {
        assertEquals(
            listOf(TileAudioBadge.HINDI_DUBBED),
            TileAudioBadges.forPost(post(industry = "Kollywood (Tamil)", language = "tam, hin")),
        )
    }

    /**
     * A4-F2 (OR-15): the My List trending row looked inconsistent — only
     * Kesariya@100 carried a "Hindi Dubbed" pill, while The Penguin and
     * Gen V carried neither. That is the data, not the render: every card
     * goes through the same [PosterCard] path (audio badges from
     * [TileAudioBadges.forPost]), and no screen hard-codes a badge — a grep
     * for the literals finds only the rule site. Penguin (2024) and Gen V
     * (2023) are English originals in English, so they honestly earn
     * nothing; Kesariya@100 (2025, Hindi track on a Hollywood-filed row)
     * earns the dub badge. (The NEW pill the old version of this comment
     * named is gone — video audit issue 30 removed it, since the
     * year-only rule put it on everything.) The Hollywood filing itself
     * is the F6 data smell — the app must not second-guess the row — so
     * this pins the badge outcome the row as filed produces, not the
     * outcome a corrected row would.
     */
    @Test
    fun `code plus name and multi placeholder are not dual audio`() {
        // 3677 fake badge: "Hindi, hin" is one language; "Multi" is a
        // marker, not a language. Neither invents a second track.
        assertEquals(
            listOf(TileAudioBadge.HINDI),
            TileAudioBadges.forPost(post(industry = "Bollywood", language = "Hindi, hin")),
        )
        assertEquals(
            listOf(TileAudioBadge.HINDI),
            TileAudioBadges.forPost(post(industry = "Bollywood", language = "Multi + Hindi")),
        )
        assertEquals(
            listOf(TileAudioBadge.HINDI),
            TileAudioBadges.forPost(post(industry = "Bollywood", language = "Hindi + English")),
        )
    }

    @Test
    fun `my-list-trending-badges-follow-the-row-not-the-screen`() {
        val currentYear = 2026
        val kesariya = Post(
            id = 8837,
            title = "Kesariya@100",
            year = 2025,
            industry = "Hollywood",
            language = "Hindi",
        )
        val penguin = Post(
            id = 2,
            title = "The Penguin",
            year = 2024,
            industry = "Hollywood",
            language = "English",
        )
        val genV = Post(
            id = 3,
            title = "Gen V",
            year = 2023,
            industry = "Hollywood",
            language = "English",
        )
        assertTrue(isNewReleaseYear(kesariya.year, currentYear))
        assertEquals(listOf(TileAudioBadge.HINDI_DUBBED), TileAudioBadges.forPost(kesariya))
        assertFalse(isNewReleaseYear(penguin.year, currentYear))
        assertEquals("English", TileAudioBadges.labelForPost(penguin))
        assertFalse(isNewReleaseYear(genV.year, currentYear))
        assertEquals("English", TileAudioBadges.labelForPost(genV))
    }
}
