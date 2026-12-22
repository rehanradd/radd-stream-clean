package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane 6 (23 Dec 2026): resume copy-lock proof. Bytes on disk may
 * only resume under the copy that wrote them — across recipe
 * identity, segment Content-Range totals, and the HLS checkpoint.
 */
class Lane6DownloadsTest {

    @Test
    fun `different recipe at same size restarts, same recipe resumes`() {
        // copyId unminted on both drives: recipe name is the identity.
        assertTrue(
            resumeMustRestartForCopy(
                null, null, 100L, 1_000L, 1_000L,
                storedRecipeId = "recipe-a", winnerRecipeId = "recipe-b",
            ),
        )
        assertFalse(
            resumeMustRestartForCopy(
                null, null, 100L, 1_000L, 1_000L,
                storedRecipeId = "recipe-a", winnerRecipeId = "recipe-a",
            ),
        )
        // Zero bytes: nothing to splice, winner stands.
        assertFalse(
            resumeMustRestartForCopy(
                null, null, 0L, 1_000L, 1_000L,
                storedRecipeId = "recipe-a", winnerRecipeId = "recipe-b",
            ),
        )
        // A recipe name vanishing alone does not restart when the
        // copyId proof already matches.
        assertFalse(
            resumeMustRestartForCopy(
                42L, 42L, 100L, 1_000L, 1_000L,
                storedRecipeId = "recipe-a", winnerRecipeId = null,
            ),
        )
    }

    @Test
    fun `segment content-range total must equal journal total`() {
        assertTrue(contentRangeMatchesRange("bytes 250-499/1000", 250, 499, 1000))
        // Same bounds, different-sized file: never stitch.
        assertFalse(contentRangeMatchesRange("bytes 250-499/2000", 250, 499, 1000))
        assertFalse(contentRangeMatchesRange("bytes 250-499/999", 250, 499, 1000))
        // Server will not say: bounds alone, probe already proved total.
        assertTrue(contentRangeMatchesRange("bytes 250-499/*", 250, 499, 1000))
        // Malformed total never matches a proven total.
        assertFalse(contentRangeMatchesRange("bytes 250-499/abc", 250, 499, 1000))
        // No proven total: old bounds-only rule stands.
        assertTrue(contentRangeMatchesRange("bytes 250-499/2000", 250, 499))
    }

    @Test
    fun `hls checkpoint identity stamps and round-trips`() {
        val identity = hlsCheckpointIdentity(42L, "recipe-a", "handle-1")
        val checkpoint = HlsFileCheckpoint("sig", 3, 1234L, identity)
        assertEquals(checkpoint, HlsFileCheckpoint.decode(checkpoint.encode()))
        // Legacy 3-field checkpoint still decodes, identity unknown.
        val legacy = HlsFileCheckpoint.decode("sig|3|1234")
        assertEquals(1234L, legacy!!.downloadedBytes)
        assertNull(legacy.identity)
        // Strongest name wins; kind is part of the identity.
        assertTrue(identity!!.startsWith("copy:"))
        assertTrue(hlsCheckpointIdentity(null, "recipe-a", "h")!!.startsWith("recipe:"))
        assertTrue(hlsCheckpointIdentity(null, null, "h")!!.startsWith("handle:"))
        assertNull(hlsCheckpointIdentity(null, null, null))
        assertNotEquals(
            hlsCheckpointIdentity(42L, null, null),
            hlsCheckpointIdentity(43L, null, null),
        )
    }

    @Test
    fun `hls checkpoint resumes only under its own identity`() {
        val copyA = hlsCheckpointIdentity(42L, null, "handle-1")
        val copyB = hlsCheckpointIdentity(43L, null, "handle-1")
        val handle = hlsCheckpointIdentity(null, null, "handle-1")
        val stamped = HlsFileCheckpoint("sig", 3, 1234L, copyA)
        assertTrue(hlsCheckpointMayResume(stamped, copyA))
        assertFalse(hlsCheckpointMayResume(stamped, copyB))
        // Handle-stamped bytes cannot prove a copy drive.
        assertFalse(
            hlsCheckpointMayResume(HlsFileCheckpoint("sig", 3, 1234L, handle), copyA),
        )
        // Legacy unstamped: handle lineage resumes, copy drive restarts once.
        val legacy = HlsFileCheckpoint("sig", 3, 1234L)
        assertTrue(hlsCheckpointMayResume(legacy, handle))
        assertFalse(hlsCheckpointMayResume(legacy, copyA))
        // Zero bytes and no checkpoint always resume.
        assertTrue(hlsCheckpointMayResume(HlsFileCheckpoint("sig", 0, 0L, copyA), copyB))
        assertTrue(hlsCheckpointMayResume(null, copyB))
    }
}
