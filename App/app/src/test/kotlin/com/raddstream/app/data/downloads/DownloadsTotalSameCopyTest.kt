package com.raddstream.app.data.downloads

import com.raddstream.app.ui.screens.totalSizeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Downloads total vs Detail size, same copy (23 Dec 2026): Detail
 * paints copy-exact as "Copy size 294 MB" (no approx mark) and an
 * estimate as "≈ 700 MB". The Downloads denominator must paint the
 * same copy the same way — it used to force ≈ on every tap-time
 * size, copy-exact included.
 */
class DownloadsTotalSameCopyTest {

    @Test
    fun copyExactDenominatorPaintsExactLikeDetail() {
        val truth = downloadTotalTruth(
            sizeBytes = 294_036_824L,
            copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertEquals(294_036_824L, truth.bytesTotal)
        assertFalse(truth.totalApprox)
        assertEquals(294_036_824L, truth.exactTotalBytes)
        assertEquals("294 MB", totalSizeLabel(truth.bytesTotal, truth.totalApprox))
    }

    @Test
    fun estimateDenominatorKeepsApproxLikeDetail() {
        val truth = downloadTotalTruth(
            sizeBytes = 700_000_000L,
            copySizeBytes = null,
            sizeTruth = "unknown_or_estimate",
        )
        assertEquals(700_000_000L, truth.bytesTotal)
        assertTrue(truth.totalApprox)
        assertNull(truth.exactTotalBytes)
        assertEquals("≈ 700 MB", totalSizeLabel(truth.bytesTotal, truth.totalApprox))
    }

    @Test
    fun bandSizeDifferentFromCopySizeStaysEstimate() {
        // Copy-exact is not per band: a 700 MB band denominator is
        // not the 294 MB copy size Detail named, so it must not
        // borrow the copy's exact paint.
        val truth = downloadTotalTruth(
            sizeBytes = 700_000_000L,
            copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertTrue(truth.totalApprox)
        assertNull(truth.exactTotalBytes)
    }

    @Test
    fun unknownAndImplausibleSizesClaimNoExactTotal() {
        val unknown = downloadTotalTruth(null, null, null)
        assertEquals(0L, unknown.bytesTotal)
        assertFalse(unknown.totalApprox)
        assertNull(unknown.exactTotalBytes)

        val implausible = downloadTotalTruth(
            sizeBytes = 513L,
            copySizeBytes = 513L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertTrue(implausible.totalApprox)
        assertNull(implausible.exactTotalBytes)
    }
}
