package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.fixedAppFontScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Rehan 17:56 pins: fixed app font, network picture art. */
class Design1756Test {
    @Test fun deviceFontScaleIgnored() {
        // Design pct only; device 1.0/1.3/2.0 all paint same.
        assertEquals(1.0f, fixedAppFontScale(100), 0.001f)
        assertEquals(0.85f, fixedAppFontScale(10), 0.001f)
        assertEquals(1.30f, fixedAppFontScale(500), 0.001f)
    }
    @Test fun networkArtFromMatchingTitle() {
        val pool = listOf(
            Post(id = 1, title = "A", network = "Netflix", posterUrl = "https://x/a.jpg"),
            Post(id = 2, title = "B", network = "Amazon Prime", posterUrl = "https://x/b.jpg"),
        )
        val chip = FacetChip(label = "Netflix · 1k", genre = null, industry = null, language = null, network = "netflix")
        assertEquals("https://x/a.jpg", networkArtUrl(pool, chip))
        assertNull(networkArtUrl(pool, chip.copy(network = "hulu")))
        assertNull(networkArtUrl(pool, chip.copy(network = null)))
    }
}
