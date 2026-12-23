package com.raddstream.app.ui.components

import com.raddstream.app.images.ArtUrlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane4: cast-photo hosts allowed + stable forever-cache disk key. */
class Lane4DetailCastCacheTest {

    @Test
    fun `wikipedia thumb and tvmaze cast photos are allowed art`() {
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/9e/Arshad-Warsi.jpg/330px-Arshad-Warsi.jpg",
                serverHost = "example.com",
            ),
        )
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://static.tvmaze.com/uploads/images/medium_portrait/1/123.jpg",
                serverHost = "example.com",
            ),
        )
    }

    @Test
    fun `disk cache key strips tracking params only`() {
        assertEquals(
            "https://thumb.wikimedia.org/x.jpg",
            catalogDiskCacheKey("https://thumb.wikimedia.org/x.jpg?utm_source=en.wikipedia.org&utm_campaign=api"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w185/a.jpg?sig=1",
            catalogDiskCacheKey("https://image.tmdb.org/t/p/w185/a.jpg?utm_medium=x&sig=1"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w185/a.jpg",
            catalogDiskCacheKey("https://image.tmdb.org/t/p/w185/a.jpg"),
        )
    }

    @Test
    fun `directors join the same row after main cast`() {
        val (people, roles) = mergeCastAndDirectors(
            cast = listOf("Lead Actor", "Second Actor"),
            characters = mapOf("Lead Actor" to "Hero"),
            directors = listOf("lead actor", "Director One"),
            directorLabel = "Director",
        )
        assertEquals(listOf("Lead Actor", "Second Actor", "Director One"), people)
        assertEquals("Hero · Director", roles["Lead Actor"])
        assertEquals("Director", roles["Director One"])
    }

    @Test
    fun `null credited photo never erases a resolved photo`() {
        val merged = mergeCastPhotos(
            resolved = mapOf("Lead" to "https://image.tmdb.org/t/p/w185/lead.jpg"),
            credited = mapOf(
                "Lead" to null,
                "Director" to "https://image.tmdb.org/t/p/w185/dir.jpg",
            ),
        )
        assertEquals("https://image.tmdb.org/t/p/w185/lead.jpg", merged["Lead"])
        assertEquals("https://image.tmdb.org/t/p/w185/dir.jpg", merged["Director"])
    }

    @Test
    fun `cast order keeps main actor first and dedupes`() {
        assertEquals(
            listOf("Lead Actor", "Second", "Third"),
            distinctCastNames(listOf("Lead Actor", "Second", "lead actor", " Third ")),
        )
    }
}
