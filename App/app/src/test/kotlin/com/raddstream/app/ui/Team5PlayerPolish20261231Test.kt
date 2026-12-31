package com.raddstream.app.ui

import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.ui.screens.queueInitialIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Team5 lane11 player polish (31 Dec 2026): playlist seat + sound-only PiP. */
class Team5PlayerPolish20261231Test {

    @Test
    fun `playlist opens at the playing episode`() {
        val season = (1..120).toList()
        assertEquals(0, queueInitialIndex(season, 1))
        assertEquals(86, queueInitialIndex(season, 87))
        assertEquals(119, queueInitialIndex(season, 120))
        // Absolute numbering / unknown current: top, never negative.
        assertEquals(2, queueInitialIndex(listOf(53, 54, 55), 55))
        assertEquals(0, queueInitialIndex(season, 0))
        assertEquals(0, queueInitialIndex(emptyList(), 5))
    }

    @Test
    fun `sound-only never auto-enters PiP`() {
        assertTrue(
            PlayerAuditPolicy.pipAutoEnterEnabled(
                autoPip = true, playIntent = true, isLive = false, inPip = false,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.pipAutoEnterEnabled(
                autoPip = true, playIntent = true, isLive = false, inPip = false,
                audioOnly = true,
            ),
        )
    }
}
