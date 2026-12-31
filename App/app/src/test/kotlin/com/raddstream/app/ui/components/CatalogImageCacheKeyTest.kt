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

    @Test fun `placeholder fit verdict matches memory key for off-centre tiles`() {
        // Team5: TopCenter cast thumbs store :fit; placeholder must ask :fit.
        org.junit.Assert.assertTrue(effectiveCatalogFit(fitWideArt = false, alignmentCentered = false))
        org.junit.Assert.assertFalse(effectiveCatalogFit(fitWideArt = false, alignmentCentered = true))
        org.junit.Assert.assertTrue(effectiveCatalogFit(fitWideArt = true, alignmentCentered = true))
    }

    @Test fun `bundled decode samples down to slot, never below it`() {
        assertEquals(1, bundledDecodeSampleSize(780, 439, 780, 439)) // hero exact
        assertEquals(1, bundledDecodeSampleSize(342, 513, 342, 513)) // rail exact
        assertEquals(2, bundledDecodeSampleSize(400, 600, 200, 300))
        assertEquals(1, bundledDecodeSampleSize(400, 600, 240, 360)) // 200<240: keep quality
        assertEquals(1, bundledDecodeSampleSize(0, 0, 342, 513))
    }
}
