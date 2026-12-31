package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SR-1 (Dec 2026): the exact-title match for an "On this device" row.
 * Pure, so it is pinned here without a ViewModel.
 */
class SearchLocalResolveTest {

    private fun post(id: Int, title: String, year: Int? = null) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = year,
        contentType = "movie",
        posterUrl = null,
    )

    @Test
    fun `an exact title match resolves`() {
        val posts = listOf(post(1, "Dune"), post(2, "Dune: Part Two"))
        assertEquals(1, resolveLocalMatch(posts, "Dune", null)?.id)
    }

    @Test
    fun `the match is case-insensitive on the display title`() {
        val posts = listOf(post(1, "Jawan"))
        assertEquals(1, resolveLocalMatch(posts, "jawan", null)?.id)
    }

    @Test
    fun `the row year breaks a same-title tie`() {
        // Two different works share one title ("SpongeBob SquarePants"
        // 1999 and 2024) — the row's year picks which page the tap opens.
        val posts = listOf(
            post(1, "SpongeBob SquarePants", 2024),
            post(2, "SpongeBob SquarePants", 1999),
        )
        assertEquals(2, resolveLocalMatch(posts, "SpongeBob SquarePants", 1999)?.id)
        assertEquals(1, resolveLocalMatch(posts, "SpongeBob SquarePants", 2024)?.id)
    }

    @Test
    fun `a year that matches nothing falls back to the first exact title`() {
        val posts = listOf(post(1, "Dune", 2021), post(2, "Dune", 1984))
        assertEquals(1, resolveLocalMatch(posts, "Dune", 1970)?.id)
    }

    @Test
    fun `a near miss resolves to nothing`() {
        val posts = listOf(post(1, "Avengers"))
        assertNull(resolveLocalMatch(posts, "Avngers", null))
        assertNull(resolveLocalMatch(posts, "Avengers: Endgame", null))
    }

    @Test
    fun `no rows means no match`() {
        assertNull(resolveLocalMatch(emptyList(), "Dune", null))
    }

    // 1531: re-tapping the same local row joins the in-flight
    // resolve instead of cancelling and restarting it (the row
    // looked inert under background load). Same row + same query
    // is one identity; a different row or query is a new tap.
    @Test
    fun `same local row re-tap is one resolve identity`() {
        val row = LocalSearchResult("Morbius", 2022, "movie", null)
        assertEquals(
            localResolveKey(row, "morbius"),
            localResolveKey(row.copy(posterUrl = "x"), "morbius"),
        )
        assertEquals(
            localResolveKey(row, "morbius"),
            localResolveKey(row.copy(title = " Morbius "), "morbius"),
        )
    }

    @Test
    fun `different row or query is a different resolve`() {
        val row = LocalSearchResult("Morbius", 2022, "movie", null)
        assertTrue(
            localResolveKey(row, "morbius") !=
                localResolveKey(row.copy(year = 1971), "morbius"),
        )
        assertTrue(
            localResolveKey(row, "morbius") !=
                localResolveKey(row.copy(title = "Dune"), "morbius"),
        )
        assertTrue(
            localResolveKey(row, "morbius") != localResolveKey(row, "dune"),
        )
    }
}
