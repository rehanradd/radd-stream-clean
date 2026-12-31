package com.raddstream.app.data.downloads

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Approx-total READY hole, LINK_EXPIRED recovery, and refused-HLS
 * partial preservation — pure verdicts behind DownloadService.
 */
class DownloadApproxLinkExpiredHlsRefusedTest {

    // ── 1. Approx total never finishes offline ──────────────────

    @Test
    fun approxPartialAboveSavedBytesNeverFinishesOffline() {
        // The old hole: total=1_400 approx, 900 saved, onDisk=900
        // rewrote total=900 and marked the partial READY.
        assertFalse(
            DownloadService.completeDownloadOnDisk(
                downloaded = 900L, total = 1_400L, onDisk = 900L,
                totalFrozen = false, exactTotalBytes = null,
            ),
        )
        // And it Range-resumes instead of restarting from zero.
        assertFalse(
            DownloadService.resumeNeedsRestart(
                downloaded = 900L, total = 1_400L,
                totalFrozen = false, exactTotalBytes = null, onDisk = 900L,
            ),
        )
    }

    @Test
    fun approxTotalAtOrBelowSavedBytesStillNeedsRangeProof() {
        // Estimate coincidentally equal / below the saved bytes is
        // still not proof: no offline finish, no zero restart —
        // the Range fetch's clean EOF / 416 decides.
        assertFalse(
            DownloadService.completeDownloadOnDisk(
                1_000L, 1_000L, 1_000L,
                totalFrozen = false, exactTotalBytes = null,
            ),
        )
        assertFalse(
            DownloadService.completeDownloadOnDisk(
                1_100L, 1_000L, 1_100L,
                totalFrozen = false, exactTotalBytes = null,
            ),
        )
        assertFalse(
            DownloadService.resumeNeedsRestart(
                1_100L, 1_000L,
                totalFrozen = false, exactTotalBytes = null, onDisk = 1_100L,
            ),
        )
    }

    @Test
    fun exactOrFrozenTotalFinishesOfflineOnlyOnExactMatch() {
        assertTrue(
            DownloadService.completeDownloadOnDisk(
                1_000L, 1_000L, 1_000L,
                totalFrozen = true, exactTotalBytes = null,
            ),
        )
        // Exact-total field proves it even under an approx total.
        assertTrue(
            DownloadService.completeDownloadOnDisk(
                1_000L, 1_400L, 1_000L,
                totalFrozen = false, exactTotalBytes = 1_000L,
            ),
        )
        // Short, long, or mismatched on disk: never READY offline.
        assertFalse(
            DownloadService.completeDownloadOnDisk(
                900L, 1_000L, 900L,
                totalFrozen = true, exactTotalBytes = null,
            ),
        )
        assertFalse(
            DownloadService.completeDownloadOnDisk(
                1_100L, 1_000L, 1_100L,
                totalFrozen = true, exactTotalBytes = null,
            ),
        )
        assertFalse(
            DownloadService.completeDownloadOnDisk(
                1_000L, 1_000L, 900L,
                totalFrozen = true, exactTotalBytes = null,
            ),
        )
        assertEquals(
            1_000L,
            DownloadService.provenExactTotal(1_400L, false, 1_000L),
        )
        assertNull(DownloadService.provenExactTotal(1_400L, false, null))
        assertNull(DownloadService.provenExactTotal(0L, true, null))
    }

    @Test
    fun resumeRestartOnlyForExactTotalOrLengthMismatch() {
        // Exact total already passed: extra bytes, restart.
        assertTrue(
            DownloadService.resumeNeedsRestart(
                1_100L, 1_000L,
                totalFrozen = true, exactTotalBytes = null, onDisk = 1_100L,
            ),
        )
        // Length mismatch always restarts, approx or not.
        assertTrue(
            DownloadService.resumeNeedsRestart(
                900L, 1_400L,
                totalFrozen = false, exactTotalBytes = null, onDisk = 800L,
            ),
        )
        // Unmeasurable length with an approx total: Range-fetch.
        assertFalse(
            DownloadService.resumeNeedsRestart(
                900L, 1_400L,
                totalFrozen = false, exactTotalBytes = null, onDisk = -1L,
            ),
        )
    }

    @Test
    fun range416NamingSavedLengthIsCompletionProof() {
        assertTrue(
            DownloadService.rangeNotSatisfiableProvesComplete(
                416, "bytes */1000", downloaded = 1_000L, onDisk = 1_000L,
            ),
        )
        assertEquals(
            1_000L,
            DownloadService.rangeNotSatisfiableTotal("bytes */1000"),
        )
        // Any other 416 shape proves nothing.
        assertFalse(
            DownloadService.rangeNotSatisfiableProvesComplete(
                416, "bytes */1400", downloaded = 1_000L, onDisk = 1_000L,
            ),
        )
        assertFalse(
            DownloadService.rangeNotSatisfiableProvesComplete(
                416, null, downloaded = 1_000L, onDisk = 1_000L,
            ),
        )
        assertFalse(
            DownloadService.rangeNotSatisfiableProvesComplete(
                416, "bytes */1000", downloaded = 1_000L, onDisk = 900L,
            ),
        )
        assertFalse(
            DownloadService.rangeNotSatisfiableProvesComplete(
                200, "bytes */1000", downloaded = 1_000L, onDisk = 1_000L,
            ),
        )
        assertNull(DownloadService.rangeNotSatisfiableTotal("bytes 0-999/1000"))
    }

    @Test
    fun approxDescriptorCannotShrinkTransportGateOnCleanEof() {
        // Estimate 800, transport promised 1_400, clean EOF at 900:
        // incomplete — the gate stays at the transport promise.
        assertEquals(
            1_400L,
            DownloadService.singleCompletionTotal(
                900L, 800L, 1_400L, descriptorExact = false,
            ),
        )
        // Exact descriptor still wins over a lying transport.
        assertEquals(
            800L,
            DownloadService.singleCompletionTotal(
                900L, 800L, 1_400L, descriptorExact = true,
            ),
        )
        // Chunked/unknown transport: clean EOF actual bytes win.
        assertEquals(
            900L,
            DownloadService.singleCompletionTotal(
                900L, 1_400L, 0L, descriptorExact = false,
            ),
        )
    }

    // ── 9. LINK_EXPIRED classification / recovery ───────────────

    @Test
    fun deadLinkStatusesClassifyLinkExpiredAndRemintable() {
        assertEquals(
            DeviceDownloadErrorKind.LINK_EXPIRED,
            DownloadService.downloadFailureKind(DownloadHttpException(404)),
        )
        assertEquals(
            DeviceDownloadErrorKind.LINK_EXPIRED,
            DownloadService.downloadFailureKind(DownloadHttpException(410)),
        )
        assertEquals(
            DeviceDownloadErrorKind.HOST_REFUSED,
            DownloadService.downloadFailureKind(DownloadHttpException(403)),
        )
        assertTrue(DownloadService.isReMintableFailure(DownloadHttpException(404)))
        assertTrue(DownloadService.isReMintableFailure(DownloadHttpException(410)))
        assertTrue(DownloadService.isReMintableFailure(DownloadHttpException(403)))
        assertTrue(DownloadService.isReMintableFailure(DownloadHttpException(416)))
        assertTrue(DownloadService.isReMintableFailure(DownloadHttpException(409)))
        assertFalse(DownloadService.isReMintableFailure(DownloadHttpException(429)))
        assertFalse(DownloadService.isReMintableFailure(DownloadHttpException(500)))
    }

    @Test
    fun refusedOrDeadUrlIsNeverRetriedUnchanged() {
        assertFalse(DownloadService.sameUrlRetryAllowed(DownloadHttpException(403)))
        assertFalse(DownloadService.sameUrlRetryAllowed(DownloadHttpException(404)))
        assertFalse(DownloadService.sameUrlRetryAllowed(DownloadHttpException(410)))
        assertFalse(DownloadService.sameUrlRetryAllowed(DownloadHttpException(416)))
        assertFalse(DownloadService.sameUrlRetryAllowed(DownloadHttpException(409)))
        // Transient shapes may re-press the same URL.
        assertTrue(DownloadService.sameUrlRetryAllowed(DownloadHttpException(429)))
        assertTrue(DownloadService.sameUrlRetryAllowed(DownloadHttpException(503)))
        assertTrue(DownloadService.sameUrlRetryAllowed(IOException("socket closed")))
        assertFalse(
            DownloadService.sameUrlRetryAllowed(
                IOException("No space left on device"),
            ),
        )
        assertFalse(isTransientHttpCode(403))
        assertFalse(isTransientHttpCode(404))
        assertFalse(isTransientHttpCode(410))
    }

    @Test
    fun linkExpiredRemintsInDriveBoundedAndOnlyWhenMintable() {
        assertTrue(
            DownloadService.shouldRemintDriveInPlace(
                DeviceDownloadErrorKind.LINK_EXPIRED,
                driveRetriesUsed = 0, canRemint = true,
            ),
        )
        assertTrue(
            DownloadService.shouldRemintDriveInPlace(
                DeviceDownloadErrorKind.LINK_EXPIRED,
                driveRetriesUsed = 1, canRemint = true,
            ),
        )
        // Budget spent: cross-protocol / honest failure next.
        assertFalse(
            DownloadService.shouldRemintDriveInPlace(
                DeviceDownloadErrorKind.LINK_EXPIRED,
                driveRetriesUsed = 2, canRemint = true,
            ),
        )
        // No mint possible (direct URL): never same-URL retry.
        assertFalse(
            DownloadService.shouldRemintDriveInPlace(
                DeviceDownloadErrorKind.LINK_EXPIRED,
                driveRetriesUsed = 0, canRemint = false,
            ),
        )
        assertFalse(
            DownloadService.shouldRemintDriveInPlace(
                DeviceDownloadErrorKind.HOST_REFUSED,
                driveRetriesUsed = 0, canRemint = true,
            ),
        )
        assertFalse(
            DownloadService.shouldRemintDriveInPlace(
                DeviceDownloadErrorKind.SAVE_FAILED,
                driveRetriesUsed = 0, canRemint = true,
            ),
        )
    }

    @Test
    fun linkExpiredCrossesProtocolOnlyAtLowBytes() {
        assertTrue(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.LINK_EXPIRED, 0L, true,
            ),
        )
        assertTrue(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.LINK_EXPIRED, 1_000_000L, true,
            ),
        )
        assertTrue(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.LINK_EXPIRED,
                TRANSFER_FALLBACK_MAX_BYTES, true,
            ),
        )
        // Checkpoint bytes worth keeping: no switch discards them.
        assertFalse(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.LINK_EXPIRED,
                TRANSFER_FALLBACK_MAX_BYTES + 1L, true,
            ),
        )
        assertFalse(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.LINK_EXPIRED, 0L, false,
            ),
        )
        // Existing stall/refusal rule unchanged; save/rate never switch.
        assertTrue(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.HOST_REFUSED, 0L, true,
            ),
        )
        assertFalse(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.SAVE_FAILED, 0L, true,
            ),
        )
        assertFalse(
            DownloadService.shouldCrossProtocolFallback(
                DeviceDownloadErrorKind.RATE_LIMITED, 0L, true,
            ),
        )
        assertFalse(DownloadService.shouldCrossProtocolFallback(null, 0L, true))
    }

    // ── 10. Refused HLS preserves partial ───────────────────────

    @Test
    fun refusedHlsKeepsPartialOnlyWhenBytesLanded() {
        assertTrue(DownloadService.hlsRefusedKeepsPartial(1L))
        assertTrue(DownloadService.hlsRefusedKeepsPartial(500_000_000L))
        assertFalse(DownloadService.hlsRefusedKeepsPartial(0L))
    }
}
