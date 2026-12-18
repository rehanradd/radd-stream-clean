package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Launch polish (13 Dec 2026): cast photos read as "not loading" when
 * the wire shape was anything but a clean https URL — blank, a bare
 * TMDb profile path, protocol-relative, or http all reached Coil as a
 * non-null URL, failed the art policy, and painted the branded poster
 * fallback inside the cast circle. [castPhotoUrl] normalises those
 * shapes before Coil sees them; anything it cannot make fetchable is
 * null, which the row renders as honest initials.
 */
class CastPhotoUrlTest {

    @Test
    fun `absolute https passes through trimmed`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w185/abc.jpg",
            castPhotoUrl("  https://image.tmdb.org/t/p/w185/abc.jpg  "),
        )
    }

    @Test
    fun `wikimedia https passes through`() {
        // The Wikipedia person fallback's photo shape (3496).
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/2/20/Junko_Takeuchi.jpg",
            castPhotoUrl(
                "https://upload.wikimedia.org/wikipedia/commons/2/20/Junko_Takeuchi.jpg",
            ),
        )
    }

    @Test
    fun `blank and null are no photo`() {
        assertNull(castPhotoUrl(null))
        assertNull(castPhotoUrl(""))
        assertNull(castPhotoUrl("   "))
    }

    @Test
    fun `bare tmdb profile path gains the image root`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w185/abc.jpg",
            castPhotoUrl("/abc.jpg"),
        )
    }

    @Test
    fun `protocol relative and http tmdb become https`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w185/abc.jpg",
            castPhotoUrl("//image.tmdb.org/t/p/w185/abc.jpg"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w185/abc.jpg",
            castPhotoUrl("http://image.tmdb.org/t/p/w185/abc.jpg"),
        )
    }

    @Test
    fun `unusable shapes are no photo, never a guess`() {
        assertNull(castPhotoUrl("/nested/path/abc.jpg"))
        assertNull(castPhotoUrl("abc.jpg"))
        assertNull(castPhotoUrl("http://example.com/abc.jpg"))
    }
}
