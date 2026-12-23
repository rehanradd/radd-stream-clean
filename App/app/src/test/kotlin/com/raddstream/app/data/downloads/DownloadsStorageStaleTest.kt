package com.raddstream.app.data.downloads

import com.raddstream.app.viewmodel.seasonSpaceFinalMessage
import com.raddstream.app.viewmodel.seasonSpaceReason
import com.raddstream.app.viewmodel.seasonSummaryWithSpaceReason
import com.raddstream.app.viewmodel.shouldRefreshStorageForSignature
import com.raddstream.app.viewmodel.storageRefreshSignature
import com.raddstream.app.viewmodel.storageStateSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Storage-stale lane (23 Dec 2026): the Downloads storage summary
 * and the season could-not-start space reason must refresh after
 * pause/delete/finish, not paint the old free-space truth.
 * Pure functions only — no Android, no Robolectric. The download
 * row itself (poster first, percent + speed, spoken title, S1E3
 * tag) is untouched by this lane and stays pinned by
 * DownloadsMockupTest.
 */
class DownloadsStorageStaleTest {

    private fun row(id: String, state: String, bytes: Long) = Triple(id, state, bytes)

    @Test
    fun pauseFinishDeleteChangeSignatureWithSameBytes() {
        val downloading = listOf(row("d:1", "DOWNLOADING", 500L), row("k:2", "DOWNLOADING", 300L))
        // Pause: same bytes, new state — the byte-sum check saw
        // nothing and the summary stayed stale.
        val paused = listOf(row("d:1", "PAUSED", 500L), row("k:2", "DOWNLOADING", 300L))
        // Finish: same bytes, temp copy published/deleted behind it.
        val finished = listOf(row("d:1", "READY", 500L), row("k:2", "DOWNLOADING", 300L))
        // Delete: row gone.
        val deleted = listOf(row("k:2", "DOWNLOADING", 300L))
        val base = storageRefreshSignature(downloading)
        assertNotEquals(base, storageRefreshSignature(paused))
        assertNotEquals(base, storageRefreshSignature(finished))
        assertNotEquals(base, storageRefreshSignature(deleted))
        // Order alone is not a disk change.
        assertEquals(base, storageRefreshSignature(downloading.reversed()))
        // Budget signature ignores progress bytes, tracks states.
        assertEquals(
            storageStateSignature(downloading),
            storageStateSignature(listOf(row("d:1", "DOWNLOADING", 900L), row("k:2", "DOWNLOADING", 300L))),
        )
        assertNotEquals(storageStateSignature(downloading), storageStateSignature(paused))
        assertNotEquals(storageStateSignature(downloading), storageStateSignature(deleted))
    }

    @Test
    fun signatureRefreshThrottlesButNeverDropsStateChange() {
        val before = storageRefreshSignature(listOf(row("d:1", "DOWNLOADING", 500L)))
        val paused = storageRefreshSignature(listOf(row("d:1", "PAUSED", 500L)))
        // First read always.
        assertTrue(shouldRefreshStorageForSignature(0L, 100L, null, before))
        // Same signature: no re-read, however old.
        assertFalse(shouldRefreshStorageForSignature(1_000L, 9_000L, before, before))
        // Pause inside the 1s window: throttled here, trailing read
        // is the caller's job — and after the window it must fire.
        assertFalse(shouldRefreshStorageForSignature(1_000L, 1_500L, before, paused))
        assertTrue(shouldRefreshStorageForSignature(1_000L, 2_000L, before, paused))
    }

    @Test
    fun seasonSpaceReasonUsesFreeSpaceNowNotFirstBlock() {
        val gb = 1_000_000_000L
        // Still blocked: numbers are the latest need and the free
        // space at summary time, not the first blocked episode's.
        val still = seasonSpaceReason(
            blockedNeededBytes = 2 * gb,
            freeBytesNow = gb / 2,
            refusedForSpace = false,
            blockedRequiredBytes = 2 * gb + 500_000_000L,
        )!!
        assertTrue(still.stillBlocked)
        assertTrue(still.message.startsWith("Not enough space."))
        assertTrue(still.message.contains("500"))
        // A delete/finish during the batch freed space: the reason
        // must not keep saying "not enough space".
        val freed = seasonSpaceReason(
            blockedNeededBytes = 2 * gb,
            freeBytesNow = 4 * gb,
            refusedForSpace = false,
            blockedRequiredBytes = 2 * gb + 500_000_000L,
        )!!
        assertFalse(freed.stillBlocked)
        assertEquals("Space is free now — try again.", freed.message)
        assertEquals(
            "These episodes could not start. Space is free now — try again.",
            seasonSpaceFinalMessage(freed),
        )
        // Free above the named need but below size + floor: a retry
        // would block again, so this is not "free now".
        val tight = seasonSpaceReason(
            blockedNeededBytes = 2 * gb,
            freeBytesNow = 2 * gb + 100_000_000L,
            refusedForSpace = false,
            blockedRequiredBytes = 2 * gb + 500_000_000L,
        )!!
        assertTrue(tight.stillBlocked)
        // Refusal named space without numbers reaching this layer.
        val refused = seasonSpaceReason(null, 4 * gb, refusedForSpace = true)!!
        assertTrue(refused.stillBlocked)
        assertEquals("Check free space, then try again.", refused.message)
        // No space block at all: no reason invented.
        assertNull(seasonSpaceReason(null, 4 * gb, refusedForSpace = false))
    }

    @Test
    fun mixedSeasonSummaryNamesSpaceReason() {
        val gb = 1_000_000_000L
        val still = seasonSpaceReason(2 * gb, gb / 2, refusedForSpace = false)!!
        val mixed = seasonSummaryWithSpaceReason(
            "2 started, 3 could not start.",
            notStarted = 3,
            reason = still,
        )
        assertTrue(mixed.startsWith("2 started, 3 could not start. Not enough space."))
        // Nothing left unstarted, or no space reason: untouched.
        assertEquals(
            "5 started.",
            seasonSummaryWithSpaceReason("5 started.", notStarted = 0, reason = still),
        )
        assertEquals(
            "2 started, 3 could not start.",
            seasonSummaryWithSpaceReason("2 started, 3 could not start.", notStarted = 3, reason = null),
        )
    }
}
