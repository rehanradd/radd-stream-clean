package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.ui.screens.detailErrorMetadataLine
import com.raddstream.app.ui.screens.detailErrorMetadataSpokenLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Verifies pure Detail screen/viewmodel helpers added for F18 (Similar titles
 * filtering) and Item 1 (humanized Detail error metadata line).
 */
class DetailSimilarTitlesTest {

    @Test
    fun `filterSimilarTitles excludes current title by id, workRef, or normalized title+year and deduplicates`() {
        val current = PostDetail(
            id = 42,
            title = "Jawan (2023)",
            cleanTitle = "Jawan",
            year = 2023,
            workRef = "work:jawan:2023",
        )
        val candidates = listOf(
            Post(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023),
            Post(id = 100, title = "Jawan Dubbed", cleanTitle = "Jawan", year = 2023, workRef = "work:jawan:2023"),
            Post(id = 101, title = "Jawan!", cleanTitle = "Jawan!", year = 2023),
            Post(id = 200, title = "Pathaan", cleanTitle = "Pathaan", year = 2023, workRef = "work:pathaan"),
            Post(id = 201, title = "Pathaan Mirror", cleanTitle = "Pathaan", year = 2023, workRef = "work:pathaan"),
            Post(id = 300, title = "Dunki", cleanTitle = "Dunki", year = 2023),
        )

        val filtered = filterSimilarTitles(candidates, current)

        assertEquals(listOf(200, 300), filtered.map { it.id })
    }

    @Test
    fun `filterSimilarTitles drops candidates whose poster was already kept`() {
        // Revyl 3395 (f8): the server files one TMDB poster path on
        // several unrelated works — Inception, The Marvels, Captain
        // Marvel, Monster Island and America Is Sinking all carry
        // .../t/p/original/7ULXMNvmZSi13zN3EZjz8wbER9B.jpg — so a
        // rail of different titles painted the same poster 3x. One
        // card per poster image: the first keeper wins the slot.
        val current = PostDetail(
            id = 42,
            title = "Inception (2010)",
            cleanTitle = "Inception",
            year = 2010,
            workRef = "work:inception:2010",
        )
        val sharedPoster = "https://image.tmdb.org/t/p/original/7ULXMNvmZSi13zN3EZjz8wbER9B.jpg"
        val candidates = listOf(
            Post(id = 100, title = "The Marvels", cleanTitle = "The Marvels", year = 2023, posterUrl = sharedPoster),
            Post(id = 101, title = "Captain Marvel", cleanTitle = "Captain Marvel", year = 2019, posterUrl = sharedPoster),
            // Same image at a different TMDB size — still one poster.
            Post(id = 102, title = "Monster Island", cleanTitle = "Monster Island", year = 2019, posterUrl = "https://image.tmdb.org/t/p/w342/7ULXMNvmZSi13zN3EZjz8wbER9B.jpg"),
            Post(id = 103, title = "Moonfall", cleanTitle = "Moonfall", year = 2022, posterUrl = "https://example.test/moonfall.jpg"),
            // A missing poster is not a duplicate — both stay.
            Post(id = 104, title = "No Poster A", cleanTitle = "No Poster A", year = 2022),
            Post(id = 105, title = "No Poster B", cleanTitle = "No Poster B", year = 2022),
        )

        val filtered = filterSimilarTitles(candidates, current)

        assertEquals(listOf(100, 103, 104, 105), filtered.map { it.id })
    }

    @Test
    fun `detailErrorMetadataLine caps painted facts and drops Unknown or N_A languages`() {
        // Poster-first cap: no type word painted, languages cap at
        // two — the type word still speaks (next test).
        val post = Post(
            id = 10,
            title = "Sample",
            year = 2024,
            contentType = "movie",
            language = "Hindi + Unknown + English + N/A + Tamil",
        )

        assertEquals("2024 · Hindi, English", detailErrorMetadataLine(post))
    }

    @Test
    fun `detailErrorMetadataLine folds rating and one genre in, no badge or chips needed`() {
        // Max example: rating, year, two languages, ONE genre —
        // the second genre and the type word are spoken only.
        val post = Post(
            id = 12,
            title = "Sample",
            year = 2024,
            contentType = "movie",
            language = "Hindi + English + Tamil",
            imdbRating = "8.6",
            genres = "action, Drama, Thriller",
        )

        assertEquals("★8.6 · 2024 · Hindi, English · Action", detailErrorMetadataLine(post))
        assertEquals(
            "rating 8.6 out of 10, 2024, Movie, Hindi, English, Action, Drama",
            detailErrorMetadataSpokenLine(post),
        )
    }

    @Test
    fun `detailErrorMetadataLine drops an unrated rating and junk genres`() {
        val post = Post(
            id = 13,
            title = "Sample",
            year = 2024,
            contentType = "series",
            language = "Urdu",
            imdbRating = "0.0",
            genres = "hollywood-eng, unofficial-dubbed",
        )

        assertEquals("2024 · Urdu", detailErrorMetadataLine(post))
        assertEquals("2024, Series, Urdu", detailErrorMetadataSpokenLine(post))
    }

    @Test
    fun `detailErrorMetadata spoken line never repeats Anime as Animation`() {
        // Painted line has no type word, so it keeps "Animation";
        // the spoken line says "Anime" once and drops the repeat.
        val post = Post(
            id = 14,
            title = "Sample",
            year = 2023,
            contentType = "series",
            isAnimated = true,
            language = "Japanese",
            genres = "Animation",
        )

        assertEquals("2023 · Japanese · Animation", detailErrorMetadataLine(post))
        assertEquals("2023, Anime, Japanese", detailErrorMetadataSpokenLine(post))
    }

    @Test
    fun `detailErrorMetadataLine returns null when no metadata fields exist`() {
        val empty = Post(id = 11, title = "Bare", year = null, contentType = null, language = "Unknown")

        assertNull(detailErrorMetadataLine(empty))
        assertNull(detailErrorMetadataSpokenLine(empty))
    }
}
