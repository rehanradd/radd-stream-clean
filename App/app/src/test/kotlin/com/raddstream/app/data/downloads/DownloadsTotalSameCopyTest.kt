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
 * size, copy-exact included. Keep rows store the same truth
 * (DB v19): re-keep never downgrades exact, transport proof stamps
 * exact, legacy rows approximate until ready.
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

    @Test
    fun reKeepEstimateOrUnknownNeverDowngradesExactKeepTotal() {
        val estimate = downloadTotalTruth(
            sizeBytes = 700_000_000L,
            copySizeBytes = null,
            sizeTruth = "unknown_or_estimate",
        )
        val mergedEstimate = mergedKeepTotalTruth(
            existingBytesTotal = 294_036_824L,
            existingTotalApprox = false,
            existingExactTotalBytes = 294_036_824L,
            incoming = estimate,
        )
        assertEquals(294_036_824L, mergedEstimate.bytesTotal)
        assertFalse(mergedEstimate.totalApprox)
        assertEquals(294_036_824L, mergedEstimate.exactTotalBytes)
        assertEquals("294 MB", totalSizeLabel(mergedEstimate.bytesTotal, mergedEstimate.totalApprox))

        val mergedUnknown = mergedKeepTotalTruth(
            existingBytesTotal = 294_036_824L,
            existingTotalApprox = false,
            existingExactTotalBytes = 294_036_824L,
            incoming = downloadTotalTruth(null, null, null),
        )
        assertEquals(294_036_824L, mergedUnknown.bytesTotal)
        assertFalse(mergedUnknown.totalApprox)
        assertEquals(294_036_824L, mergedUnknown.exactTotalBytes)
    }

    @Test
    fun reKeepNewExactWinsAndEstimateUpdatesApproxDenominator() {
        val newExact = mergedKeepTotalTruth(
            existingBytesTotal = 700_000_000L,
            existingTotalApprox = true,
            existingExactTotalBytes = null,
            incoming = downloadTotalTruth(
                sizeBytes = 294_036_824L,
                copySizeBytes = 294_036_824L,
                sizeTruth = "copy_exact_not_per_band",
            ),
        )
        assertEquals(294_036_824L, newExact.bytesTotal)
        assertFalse(newExact.totalApprox)
        assertEquals(294_036_824L, newExact.exactTotalBytes)

        val estimate = mergedKeepTotalTruth(
            existingBytesTotal = 0L,
            existingTotalApprox = false,
            existingExactTotalBytes = null,
            incoming = downloadTotalTruth(700_000_000L, null, "unknown_or_estimate"),
        )
        assertEquals(700_000_000L, estimate.bytesTotal)
        assertTrue(estimate.totalApprox)
        assertNull(estimate.exactTotalBytes)
    }

    @Test
    fun keptRowStoredTruthLegacyApproxAndReadyExact() {
        val storedExact = keptRowTotalTruth(
            bytesTotal = 294_036_824L,
            storedTotalApprox = false,
            storedExactTotalBytes = 294_036_824L,
            ready = false,
        )
        assertFalse(storedExact.totalApprox)
        assertEquals(294_036_824L, storedExact.exactTotalBytes)
        assertEquals("294 MB", totalSizeLabel(storedExact.bytesTotal, storedExact.totalApprox))

        val storedEstimate = keptRowTotalTruth(
            bytesTotal = 700_000_000L,
            storedTotalApprox = true,
            storedExactTotalBytes = null,
            ready = false,
        )
        assertTrue(storedEstimate.totalApprox)
        assertNull(storedEstimate.exactTotalBytes)

        // Legacy progressive row: no stored truth, still downloading.
        val legacy = keptRowTotalTruth(
            bytesTotal = 700_000_000L,
            storedTotalApprox = false,
            storedExactTotalBytes = null,
            ready = false,
        )
        assertTrue(legacy.totalApprox)
        assertNull(legacy.exactTotalBytes)
        assertEquals("≈ 700 MB", totalSizeLabel(legacy.bytesTotal, legacy.totalApprox))

        // Ready: total is the bytes that landed, exact.
        val ready = keptRowTotalTruth(
            bytesTotal = 294_036_824L,
            storedTotalApprox = true,
            storedExactTotalBytes = null,
            ready = true,
        )
        assertFalse(ready.totalApprox)
        assertEquals(294_036_824L, ready.exactTotalBytes)

        // Exact fact stored but denominator is a different estimate:
        // the estimate must not borrow the exact paint.
        val mismatched = keptRowTotalTruth(
            bytesTotal = 700_000_000L,
            storedTotalApprox = true,
            storedExactTotalBytes = 294_036_824L,
            ready = false,
        )
        assertTrue(mismatched.totalApprox)
        assertNull(mismatched.exactTotalBytes)
    }

    @Test
    fun transportProofStampsExactAndEstimateStaysApprox() {
        val stamped = stampedKeepTotalTruth(
            bytesTotal = 700_000_000L,
            storedExactTotalBytes = null,
            transportExactTotalBytes = 294_036_824L,
        )
        assertEquals(294_036_824L, stamped.bytesTotal)
        assertFalse(stamped.totalApprox)
        assertEquals(294_036_824L, stamped.exactTotalBytes)

        val estimate = stampedKeepTotalTruth(
            bytesTotal = 700_000_000L,
            storedExactTotalBytes = 294_036_824L,
            transportExactTotalBytes = null,
        )
        assertEquals(700_000_000L, estimate.bytesTotal)
        assertTrue(estimate.totalApprox)
        // Exact fact retained for the re-keep merge, paint not borrowed.
        assertEquals(294_036_824L, estimate.exactTotalBytes)

        val storedExact = stampedKeepTotalTruth(
            bytesTotal = 294_036_824L,
            storedExactTotalBytes = 294_036_824L,
            transportExactTotalBytes = null,
        )
        assertFalse(storedExact.totalApprox)
        assertEquals(294_036_824L, storedExact.exactTotalBytes)
    }
}
