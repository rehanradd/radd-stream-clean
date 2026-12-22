package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane 8 (23 Dec 2026): Browse drops refusal-ledger ids like History
 * and My List already do — a title the server stopped serving
 * (proven-only: unproven answers 404) must not paint from cached
 * Pager pages and dead-end on Detail.
 */
class BrowseRefusedFilterTest {

    @Test
    fun `a refused v1 title does not paint in Browse`() {
        val post = Post(id = 42, title = "Gone")
        assertFalse(browseTileVisible(post, kids = false, refused = setOf(42)))
    }

    @Test
    fun `an unrefused title paints and an empty ledger hides nothing`() {
        val post = Post(id = 42, title = "Here")
        assertTrue(browseTileVisible(post, kids = false, refused = setOf(7)))
        assertTrue(browseTileVisible(post, kids = false, refused = emptySet()))
    }

    @Test
    fun `a v2 sentinel row never matches the v1 ledger`() {
        val post = Post(id = -42, title = "Work")
        assertTrue(browseTileVisible(post, kids = false, refused = setOf(42)))
    }
}
