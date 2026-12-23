package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.PostDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.google.gson.Gson
import org.junit.Test

/**
 * Detail review (Nov 2026, P1): the hero's meta line is built once
 * ([detailMetaParts]) and shared by the full-bleed overlay and the
 * no-backdrop poster header.
 *
 * Poster-first cap (23 Dec 2026): at most four facts — Match % if
 * real, ★ rating if real, year/date, and one scope fact (runtime
 * for a movie OR season count for a series), e.g.
 * "97% Match · ★8.6 · 2024 · 2 seasons". No type word and no
 * qualityMax: quality lives in the Video row, seasons in their
 * section, and Play already names S/E. Language is NOT in this
 * line either: it lives in the Details block's Languages row.
 *
 * No-backdrop poster header (23 Dec 2026): the same painted cap in
 * jade beside the poster, while [detailPosterHeaderMetaSpokenLine]
 * speaks it complete — plain-words rating plus the type word and
 * up to two genres the cap leaves out, never painted beside the
 * Details-block genre chips.
 */
class DetailMetaPartsTest {

    private fun post(
        contentType: String? = null,
        year: Int? = null,
        language: String? = null,
        runtimeMinutes: Int? = null,
        imdbRating: String? = null,
    ) = PostDetail(
        id = 1,
        title = "Jawan",
        year = year,
        runtimeMinutes = runtimeMinutes,
        contentType = contentType,
        language = language,
        imdbRating = imdbRating,
    )

    @Test
    fun movieDropsTheTypeWord() {
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, language = "Hindi", runtimeMinutes = 169),
                seasonCount = 0,
            ),
        )
    }

    @Test
    fun seriesDropsTypeWordKeepsSeasonCount() {
        assertEquals(
            listOf("2021", "2 seasons"),
            detailMetaParts(
                post(contentType = "series", year = 2021, language = "Spanish"),
                seasonCount = 2,
            ),
        )
    }

    @Test
    fun knownLanguageNeverAppearsInTheMetaLine() {
        // S2 (round 2): language left the meta line entirely — it lives
        // in the Audio row. Even a known language never paints here.
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, language = "Hindi", runtimeMinutes = 169),
                seasonCount = 0,
            ),
        )
    }

    @Test
    fun multiLanguageIsDropped() {
        // Dev-cleanup (Nov 2026): "Multi" is the server's multi-audio
        // marker, not a language — the One Piece detail page read
        // "Series · Multi · 1 season". S2 dropped language from the
        // line outright, so the marker cannot paint here either.
        assertEquals(
            listOf("1 season"),
            detailMetaParts(
                post(contentType = "series", language = "Multi"),
                seasonCount = 1,
            ),
        )
    }

    @Test
    fun emptyPostHasNoMeta() {
        assertEquals(emptyList<String>(), detailMetaParts(post(), seasonCount = 0))
    }

    @Test
    fun matchPercentLeadsTheMetaLine() {
        assertEquals(
            listOf("97% Match", "2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, language = "Hindi", runtimeMinutes = 169),
                seasonCount = 0,
                matchPercent = 97,
            ),
        )
    }

    @Test
    fun noMatchPercentMeansTheMetaLineIsExactlyAsBefore() {
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, language = "Hindi", runtimeMinutes = 169),
                seasonCount = 0,
                matchPercent = null,
            ),
        )
    }

    // ── Spacious pass (Dec 2026): the ★ rating folds into the meta line ──

    @Test
    fun ratingFoldsIntoTheMetaLineAsAStar() {
        // "★7.4 · 2026 · 1h 42m" — the rating sits right after the
        // Match % (when one exists) and before the year, so the title
        // block keeps one row instead of two and the pill stands alone.
        assertEquals(
            listOf("★7.4", "2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, language = "Hindi", runtimeMinutes = 169, imdbRating = "7.4"),
                seasonCount = 0,
            ),
        )
        assertEquals(
            listOf("97% Match", "★7.4", "2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, language = "Hindi", runtimeMinutes = 169, imdbRating = "7.4"),
                seasonCount = 0,
                matchPercent = 97,
            ),
        )
    }

    @Test
    fun noRatingMeansNoStarInTheMetaLine() {
        // An unrated title paints no star — never "★ 0.0".
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, runtimeMinutes = 169, imdbRating = "0.0"),
                seasonCount = 0,
            ),
        )
    }

    // ── P1-8 (Nov 2026): quality never paints in the meta line ──

    @Test
    fun qualityIsDroppedFromTheMetaLine() {
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, runtimeMinutes = 169),
                seasonCount = 0,
                quality = "1080p",
            ),
        )
    }

    @Test
    fun autoQualityIsDroppedFromTheMetaLine() {
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, runtimeMinutes = 169),
                seasonCount = 0,
                quality = "Auto · up to 4K",
            ),
        )
    }

    @Test
    fun blankQualityIsDropped() {
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, runtimeMinutes = 169),
                seasonCount = 0,
                quality = " ",
            ),
        )
        assertEquals(
            listOf("2023", "2 h 49 m"),
            detailMetaParts(
                post(contentType = "movie", year = 2023, runtimeMinutes = 169),
                seasonCount = 0,
                quality = null,
            ),
        )
    }

    @Test
    fun seriesDropsRuntimeAndQuality() {
        // P1-8: a series has no single runtime, and resolution belongs
        // in the quality row only — so a series with a runtime and a
        // picked band still reads "97% Match · 2021 · 2 seasons".
        assertEquals(
            listOf("97% Match", "2021", "2 seasons"),
            detailMetaParts(
                post(contentType = "series", year = 2021, runtimeMinutes = 45),
                seasonCount = 2,
                matchPercent = 97,
                quality = "720p",
            ),
        )
    }
    @Test fun qualityMaxNotInHeroAndNoProvenWord() {
        // Poster-first cap: qualityMax stays in the Video row, never
        // the hero — and server truth jargon never paints either.
        val post = PostDetail(id = 6006, title = "The Rookie", qualityMax = "1080p", qualityMaxTruth = "proven")
        val meta = detailMetaParts(post, seasonCount = 8)
        assertEquals(listOf("8 seasons"), meta)
        assertTrue(meta.none { it.contains("1080p") })
        assertTrue(meta.none { it.contains("proven") })
    }

    @Test fun heroMetaCapsAtFourFacts() {
        // Max example: every real fact present, type + qualityMax
        // still dropped — "97% Match · ★8.6 · 2024 · 2 seasons".
        val post = PostDetail(
            id = 6007, title = "Example", contentType = "series",
            year = 2024, runtimeMinutes = 45, imdbRating = "8.6",
            qualityMax = "1080p", qualityMaxTruth = "proven",
        )
        assertEquals(
            listOf("97% Match", "★8.6", "2024", "2 seasons"),
            detailMetaParts(post, seasonCount = 2, matchPercent = 97, quality = "1080p"),
        )
    }

    @Test fun posterHeaderSpokenMetaIsCompleteWhilePaintedCapsAtFour() {
        // Same max example plus genres: painted stays four facts
        // (no type/genre beside the Details chips), spoken adds the
        // type word and two genres in plain words.
        val post = PostDetail(
            id = 6008, title = "Example", contentType = "series",
            year = 2024, runtimeMinutes = 45, imdbRating = "8.6",
            genres = "action, Drama, Thriller", language = "Hindi",
        )
        assertEquals(
            listOf("97% Match", "★8.6", "2024", "2 seasons"),
            detailMetaParts(post, seasonCount = 2, matchPercent = 97),
        )
        assertEquals(
            "97 percent match, rating 8.6 out of 10, 2024, Series, 2 seasons, Action, Drama",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 2, matchPercent = 97),
        )
    }

    @Test fun posterHeaderSpokenMetaSpeaksMovieRuntimeInPlainWords() {
        val post = PostDetail(
            id = 6009, title = "Example", contentType = "movie",
            year = 2023, runtimeMinutes = 169, genres = "Action",
        )
        assertEquals(
            "2023, Movie, 2 hours 49 minutes, Action",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 0),
        )
    }

    @Test fun posterHeaderSpokenMetaNeverRepeatsAnimeAsAnimation() {
        val post = PostDetail(
            id = 6010, title = "Example", contentType = "series",
            isAnimated = true, year = 2023, genres = "Animation",
        )
        assertEquals(
            "2023, Anime, 1 season",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 1),
        )
    }

    @Test fun posterHeaderSpokenMetaSurvivesWhenNothingPaints() {
        // Bare type/genre-only title: no painted meta line exists,
        // so the spoken line rides the title semantics instead.
        val post = PostDetail(
            id = 6011, title = "Example", contentType = "movie",
            genres = "Action, Drama",
        )
        assertEquals(emptyList<String>(), detailMetaParts(post, seasonCount = 0))
        assertEquals(
            "Movie, Action, Drama",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 0),
        )
    }

    @Test fun posterHeaderSpokenMetaDropsUnratedAndJunkGenres() {
        val post = PostDetail(
            id = 6012, title = "Example", contentType = "series",
            year = 2024, imdbRating = "0.0",
            genres = "hollywood-eng, unofficial-dubbed",
        )
        assertEquals(
            "2024, Series, 1 season",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 1),
        )
        assertNull(detailPosterHeaderMetaSpokenLine(post(), seasonCount = 0))
    }
}
