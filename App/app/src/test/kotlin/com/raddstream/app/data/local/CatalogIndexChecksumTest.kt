package com.raddstream.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CatalogIndexChecksumTest {
    @Test
    fun rowHashMatchesBackendVector() {
        val card = CatalogCardEntity(
            1, "Bandaa Singh Chaudhary", 2024, "movie",
            "https://image.tmdb.org/t/p/w500/fGWhqVjB8XDVwFG5XvPVrVHgAlx.jpg", 1,
        )
        assertEquals(
            "bf908dc1e4a3a9ef06afdc235b0acefe79c0ff3a9ba853e3b97e5471c9680434",
            CatalogIndexChecksum.rowHash(card),
        )
    }

    @Test
    fun nonAsciiEscapesLikePythonEnsureAscii() {
        val card = CatalogCardEntity(7, "JonBenét \u200bTest", null, null, null, 0)
        assertEquals(
            "91a3df6edb7a8d5f46572d8e43a9b59045726de2c64696e13d199fcd7a189026",
            CatalogIndexChecksum.rowHash(card),
        )
    }

    @Test
    fun generationOrderIndependentAndPopularityExcluded() {
        val a = CatalogCardEntity(2, "B", 2020, "movie", null, 5)
        val b = CatalogCardEntity(1, "A", 2019, "series", null, 9)
        assertEquals(
            CatalogIndexChecksum.generationOf(listOf(a, b)),
            CatalogIndexChecksum.generationOf(listOf(b, a.copy(popularity = 99))),
        )
        assertNotEquals(
            CatalogIndexChecksum.generationOf(listOf(a, b)),
            CatalogIndexChecksum.generationOf(listOf(a, b.copy(title = "A2"))),
        )
    }
}
