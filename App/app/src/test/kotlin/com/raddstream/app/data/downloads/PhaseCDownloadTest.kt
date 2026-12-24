package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.LinkState
import com.raddstream.app.player.QualityDefaultResolver
import com.raddstream.app.viewmodel.verifiedDownloadOptions
import com.raddstream.app.network.models.VerifiedDownloadQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseCDownloadTest {
    @Test fun resumeDifferentCopyRestartsSameCopyContinues() {
        assertTrue(resumeMustRestartForCopy(1L, 2L, 100L))
        assertFalse(resumeMustRestartForCopy(1L, 1L, 100L))
        assertFalse(resumeMustRestartForCopy(1L, 2L, 0L))
        assertTrue(resumeMustRestartForCopy(1L, 1L, 100L, 1000L, 2000L))
    }

    @Test fun journalKeyedByCopyAndTotalOldDecodes() {
        val ranges = planChunks(100_000_000L)
        val journal = SegmentJournal.fresh(100_000_000L, ranges, copyId = 42L)
        val decoded = SegmentJournal.decode(journal.encode())!!
        assertEquals(42L, decoded.copyId)
        assertTrue(decoded.matchesCopy(42L, 100_000_000L))
        assertFalse(decoded.matchesCopy(43L, 100_000_000L))
        assertFalse(decoded.matchesCopy(42L, 99L))
        val old = SegmentJournal.decode(
            "100000000|" + ranges.joinToString(",") {
                "${it.index}:${it.start}-${it.endExclusive}:0"
            },
        )!!
        assertNull(old.copyId)
    }

    @Test fun unknownCopyNeverSplicesKnownCopyBytes() {
        val total = 100_000_000L
        fun journal(copyId: Long?, done: Long) = SegmentJournal(
            total,
            listOf(SegmentState(SegmentRange(0, 0L, total), done, done == total)),
            copyId,
        )
        // Exactly one side unknown + bytes = unprovable, never a match.
        assertFalse(journal(null, 100L).matchesCopy(42L, total))
        assertFalse(journal(42L, 100L).matchesCopy(null, total))
        // Same known copy matches; different known copy never does,
        // even at zero bytes.
        assertTrue(journal(42L, 100L).matchesCopy(42L, total))
        assertFalse(journal(42L, 0L).matchesCopy(43L, total))
        // Zero bytes may adopt; legacy both-unknown keeps total gate.
        assertTrue(journal(null, 0L).matchesCopy(42L, total))
        assertTrue(journal(null, 100L).matchesCopy(null, total))
        assertFalse(journal(null, 100L).matchesCopy(null, total - 1))
        // withCopy stamps only a fresh journal, never launders bytes
        // and never overwrites a known owner.
        assertEquals(42L, journal(null, 0L).withCopy(42L).copyId)
        assertNull(journal(null, 100L).withCopy(42L).copyId)
        assertEquals(42L, journal(42L, 100L).withCopy(43L).copyId)
        assertEquals(42L, journal(42L, 0L).withCopy(null).copyId)
        // Resume: identity appearing/vanishing over bytes restarts;
        // both unknown does not loop, exact total still guards.
        assertTrue(resumeMustRestartForCopy(null, 42L, 100L))
        assertTrue(resumeMustRestartForCopy(42L, null, 100L))
        assertFalse(resumeMustRestartForCopy(null, null, 100L, total, total))
        assertTrue(resumeMustRestartForCopy(null, null, 100L, total, total - 1))
        assertFalse(resumeMustRestartForCopy(null, 42L, 0L))
    }

    @Test fun percentCapped99UntilReadyAndEtaUnknownOnOverflow() {
        fun row(state: DeviceDownloadState, done: Long, total: Long) = DeviceDownload(
            id = "x", title = "T", printLabel = "480p", state = state,
            bytesDownloaded = done, bytesTotal = total, localUri = null,
            mimeType = "video/mp4", fileName = "t.mp4",
        )
        assertEquals(99, row(DeviceDownloadState.DOWNLOADING, 150L, 100L).percent)
        assertEquals(99, row(DeviceDownloadState.PARTIAL, 100L, 100L).percent)
        assertEquals(100, row(DeviceDownloadState.READY, 100L, 100L).percent)
        assertNull(DownloadSpeed.etaSeconds(4_000_000L, 5_000_000L, 100_000L))
        // APK4673: bytes complete reads Finishing, never capped 99%.
        assertTrue(
            DownloadService.downloadNotificationText(900L, 900L, 0L, null)
                .startsWith("Finishing"),
        )
    }

    @Test fun extractorVerdictNeedsVideoTrackDurationUnknownOk() {
        assertTrue(
            DownloadService.extractorVerdict(
                listOf("video/avc", "audio/mp4a"), listOf(3_600_000_000L, null),
            ),
        )
        assertFalse(DownloadService.extractorVerdict(listOf("audio/mp4a"), listOf(10L)))
        // APK4673: fragmented MP4 duration 0 is playable proof-wise.
        assertTrue(DownloadService.extractorVerdict(listOf("video/avc"), listOf(0L)))
        assertFalse(DownloadService.extractorVerdict(emptyList(), emptyList()))
    }

    @Test fun oneDefaultResolverRememberedWinsElse480Category() {
        val bands = listOf("1080p", "720p", "540p")
        assertEquals("540p", QualityDefaultResolver.resolveBand(null, bands))
        assertEquals("720p", QualityDefaultResolver.resolveBand("720p", bands))
        assertEquals("540p", QualityDefaultResolver.resolveBand("480p", bands))
    }

    @Test fun twinDoesNotDonateSizeHostProtocol() {
        val primary = VerifiedDownloadQuality(
            quality = "480p", streamId = "h7", copyId = 7L, recipeId = "r7",
            sizeBytes = null, host = null, protocol = null,
        )
        val twin = VerifiedDownloadQuality(
            quality = "480p", streamId = "h8", copyId = 8L, recipeId = "r8",
            sizeBytes = 900_000_000L, host = "TwinHost", protocol = "progressive",
        )
        val option = verifiedDownloadOptions(listOf(primary, twin)).single()
        assertNull(option.sizeBytes)
        assertNull(option.hostLabel)
        assertNull(option.protocol)
        assertEquals(7L, option.copyId)
        assertEquals("r7", option.recipeId)
    }

    @Test fun availableStateAccepted() {
        assertEquals(LinkState.ACTIVE, LinkState.fromWire("available"))
        assertEquals(LinkState.ACTIVE, LinkState.fromWire("proven"))
    }

    @Test fun reuseJournalSameCopyOnlyMissingChunks() {
        val total = 100_000_000L
        val journal = reuseJournal(
            "32", "32", total, total, listOf(CachedRange(0L, 40_000_000L)),
        )!!
        assertEquals(32L, journal.copyId)
        assertTrue(journal.bytesDownloaded() > 0L)
        assertTrue(journal.missingIndices().isNotEmpty())
        assertNull(reuseJournal("31", "32", total, total, listOf(CachedRange(0L, 1L))))
    }

    @Test fun categoryDedupeAndServingTruthFilter() {
        val a = VerifiedDownloadQuality(quality = "540p", streamId = "h540", copyId = 1L)
        val b = VerifiedDownloadQuality(quality = "480p", streamId = "h480", copyId = 2L)
        assertEquals(1, verifiedDownloadOptions(listOf(a, b)).size)
        val conflict = VerifiedDownloadQuality(
            quality = "720p", streamId = "hx", servingConflict = true, hostsEnabled = false,
        )
        assertFalse(conflict.canServe)
        assertTrue(verifiedDownloadOptions(listOf(conflict)).isEmpty())
        // Legacy payload, no explicit fields: still serves.
        assertTrue(a.canDownload)
    }
}
