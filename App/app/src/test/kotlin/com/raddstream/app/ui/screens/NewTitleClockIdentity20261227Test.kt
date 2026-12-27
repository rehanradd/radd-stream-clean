package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.detailClockIdentityChanged
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owned fixtures only: title A clock must never seed title B. */
class NewTitleClockIdentity20261227Test {
    @Test fun loadStartClearsOnlyOnDifferentTitle() {
        assertTrue(detailClockIdentityChanged(101, 202))
        assertFalse(detailClockIdentityChanged(101, 101))
        assertFalse(detailClockIdentityChanged(null, 202))
        assertFalse(detailClockIdentityChanged(101, 0))
    }
    @Test fun loadingIdentityIsOptimisticNewTitle() {
        assertEquals(202, detailPlayerIdentityKey(101, 202, true))
        assertEquals(101, detailPlayerIdentityKey(101, 202, false))
        assertEquals(202, detailPlayerIdentityKey(null, 202, false))
    }
    @Test fun durationWaitsForFirstFrame() {
        // Previous item total 19:20 must not paint on new title.
        assertEquals(3_240_000L, detailInlineClockDurationMs(1_160_000L, 3_240_000L, false))
        assertEquals(0L, detailInlineClockDurationMs(1_160_000L, 0L, false))
        assertEquals(1_160_000L, detailInlineClockDurationMs(1_160_000L, 3_240_000L, true))
    }
    @Test fun positionWaitsForFirstFrame() {
        assertEquals(0L, detailInlineClockPositionMs(1_160_000L, false, 0L))
        assertEquals(5_000L, detailInlineClockPositionMs(6_000L, true, 0L))
    }
}
