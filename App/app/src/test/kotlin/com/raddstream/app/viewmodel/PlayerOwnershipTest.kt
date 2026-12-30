package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stacked Details each keep a live PlayerViewModel; only the claimed
 * owner may drive the one shared player. The newest claim wins,
 * returning to a stacked screen re-claims, and clearing a bystander
 * never silences the owner.
 */
class PlayerOwnershipTest {

    @Test
    fun `newest claim wins and reclaim restores`() {
        val detailA = PlayerOwnership.newOwnerId()
        val detailB = PlayerOwnership.newOwnerId()
        PlayerOwnership.claim(detailA)
        assertTrue(PlayerOwnership.isActive(detailA))
        // B plays over A: A becomes a bystander.
        PlayerOwnership.claim(detailB)
        assertFalse(PlayerOwnership.isActive(detailA))
        assertTrue(PlayerOwnership.isActive(detailB))
        // Back to A: it owns the player again.
        PlayerOwnership.claim(detailA)
        assertTrue(PlayerOwnership.isActive(detailA))
        assertFalse(PlayerOwnership.isActive(detailB))
        PlayerOwnership.release(detailA)
    }

    @Test
    fun `releasing a bystander does not silence the owner`() {
        val stacked = PlayerOwnership.newOwnerId()
        val top = PlayerOwnership.newOwnerId()
        PlayerOwnership.claim(stacked)
        PlayerOwnership.claim(top)
        // The stacked entry is cleared while the top title plays.
        PlayerOwnership.release(stacked)
        assertTrue(PlayerOwnership.isActive(top))
        PlayerOwnership.release(top)
        assertFalse(PlayerOwnership.isActive(top))
    }

    @Test
    fun `media owner is the last load, not the last screen shown`() {
        val detailA = PlayerOwnership.newOwnerId()
        val detailB = PlayerOwnership.newOwnerId()
        // A plays, then B (stacked above) plays: B holds the media.
        PlayerOwnership.claim(detailA)
        PlayerOwnership.claimMedia(detailA)
        assertTrue(PlayerOwnership.isMediaOwner(detailA))
        PlayerOwnership.claim(detailB)
        PlayerOwnership.claimMedia(detailB)
        assertFalse(PlayerOwnership.isMediaOwner(detailA))
        assertTrue(PlayerOwnership.isMediaOwner(detailB))
        // Back to A: control re-claims, but the shared surface still
        // holds B's title — A must not bind it until A plays again.
        PlayerOwnership.claim(detailA)
        assertTrue(PlayerOwnership.isActive(detailA))
        assertFalse(PlayerOwnership.isMediaOwner(detailA))
        assertEquals(detailB, PlayerOwnership.mediaOwnerId.value)
        // A plays again: the media is A's from that load.
        PlayerOwnership.claimMedia(detailA)
        assertTrue(PlayerOwnership.isMediaOwner(detailA))
        // Clearing a bystander never drops the media owner; clearing
        // the media owner does.
        PlayerOwnership.release(detailB)
        assertTrue(PlayerOwnership.isMediaOwner(detailA))
        PlayerOwnership.release(detailA)
        assertFalse(PlayerOwnership.isMediaOwner(detailA))
        assertEquals(0, PlayerOwnership.mediaOwnerId.value)
    }

    @Test
    fun `owner ids are distinct and never the no-owner sentinel`() {
        val a = PlayerOwnership.newOwnerId()
        val b = PlayerOwnership.newOwnerId()
        assertTrue(a != 0 && b != 0 && a != b)
        assertFalse(PlayerOwnership.isActive(0))
    }
}
