package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CatalogImageCacheKeyTest {
    @Test fun `fit and fill bitmaps do not share a cache key`() {
        val fit = catalogImageCacheKey("poster.jpg", 300, 450, fitWideArt = true)
        val fill = catalogImageCacheKey("poster.jpg", 300, 450, fitWideArt = false)
        assertNotEquals(fit, fill)
        assertEquals(fit, catalogImageCacheKey("poster.jpg", 300, 450, fitWideArt = true))
        assertNotEquals(fit, catalogImageCacheKey("poster.jpg", 600, 900, fitWideArt = true))
    }
}
