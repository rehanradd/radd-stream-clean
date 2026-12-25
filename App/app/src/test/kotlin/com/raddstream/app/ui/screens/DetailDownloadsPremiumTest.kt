package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.PostDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** MovieBox benchmark Detail/Downloads lane: chips, placeholder, grid, exact total. */
class DetailDownloadsPremiumTest {

    private fun post(
        language: String? = null,
        original: String? = null,
        englishSubtitled: Boolean? = null,
        poster: String? = null,
    ) = PostDetail(
        id = 1, title = "A Show", year = 2025, contentType = "series",
        posterUrl = poster, imdbRating = "8.0", language = language,
        originalLanguage = original, englishSubtitled = englishSubtitled,
    )

    @Test fun metaChipsLanguageFirstSeasonClean() {
        val chips = detailMetaChips(
            post(language = "Hindi", original = "English"),
            seasonCount = 2, seasonLabel = "2 seasons",
        )
        assertEquals("Hindi", chips.first())
        assertEquals(true, "2 seasons" in chips)
        assertEquals(true, chips.none { it.contains("\u00b7") && it.contains("Hindi") })
    }

    @Test fun metaChipsKoreanEngSub() {
        val chips = detailMetaChips(
            post(language = "Korean", original = "Korean", englishSubtitled = true),
            seasonCount = 1, seasonLabel = "1 season",
        )
        assertEquals("Korean Eng Sub", chips.first())
    }

    @Test fun heroPlaceholderPosterOrNull() {
        assertEquals("https://x/p.jpg", detailHeroPlaceholderUrl(post(poster = " https://x/p.jpg ")))
        assertNull(detailHeroPlaceholderUrl(post(poster = "  ")))
        assertNull(detailHeroPlaceholderUrl(post()))
        // APK4809 blank hero: no poster, real backdrop -> backdrop paints.
        assertEquals(
            "https://x/b.jpg",
            detailHeroPlaceholderUrl(
                post().copy(backdropUrls = "https://x/b.jpg"),
            ),
        )
    }

    @Test fun moreLikeGridThreeColumnsCapped() {
        val rows = moreLikeGridRows((1..20).toList())
        assertEquals(listOf(3, 3, 3, 3), rows.map { it.size })
        assertEquals((1..12).toList(), rows.flatten())
        assertEquals(listOf(listOf(1, 2), listOf(3)), moreLikeGridRows(listOf(1, 2, 3), columns = 2))
    }

    @Test fun downloadTotalExactSumOneTwoAll() {
        // MovieBox flaw: total stayed at last-tapped size. Ours sums.
        assertEquals(
            "Download 1 episode \u00b7 \u2248 183 MB",
            seasonSelectButtonText(1, listOf(183_000_000L)),
        )
        assertEquals(
            "Download 2 episodes \u00b7 \u2248 366 MB",
            seasonSelectButtonText(2, listOf(183_000_000L, 183_000_000L)),
        )
        assertEquals(
            "Download 3 episodes \u00b7 \u2248 400 MB",
            seasonSelectButtonText(3, listOf(100_000_000L, 120_000_000L, 180_000_000L)),
        )
    }
}
