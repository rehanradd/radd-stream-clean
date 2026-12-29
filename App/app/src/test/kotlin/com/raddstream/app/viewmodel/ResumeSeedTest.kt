package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The play button used to start every title at zero after a process death: the position map
 * lives in memory, while the timestamp the Continue watching rail was showing sat in Room
 * unread by the player. These cases pin the ladder that decides which remembered position, if
 * any, a new load starts from.
 */
class ResumeSeedTest {

    @Test
    fun `an explicit start is never second-guessed`() {
        assertNull(
            ResumeSeed.seedFor(
                explicitStartMs = 45_000L,
                inProcessMs = 90_000L,
                syncedMs = 10_000L,
                localHistoryMs = 20_000L,
            ),
        )
    }

    @Test
    fun `a position measured in this process outranks any stored row`() {
        assertNull(
            ResumeSeed.seedFor(
                explicitStartMs = null,
                inProcessMs = 600_000L,
                syncedMs = 10_000L,
                localHistoryMs = 20_000L,
            ),
        )
    }

    @Test
    fun `the account row is asked before this devices own history`() {
        assertEquals(
            300_000L,
            ResumeSeed.seedFor(null, null, 300_000L, 240_000L),
        )
    }

    @Test
    fun `a dead process is what the local row is for`() {
        assertEquals(
            480_000L,
            ResumeSeed.seedFor(explicitStartMs = null, inProcessMs = null, syncedMs = null, localHistoryMs = 480_000L),
        )
    }

    @Test
    fun `nothing remembered means the load starts where it always did`() {
        assertNull(ResumeSeed.seedFor(null, null, null, null))
    }

    @Test
    fun `a newer remembered position re-seeds an already seeded one`() {
        // Session 126 (audit bug d): the viewer watched further elsewhere, so the
        // freshest row beats the seeded position.
        assertEquals(300_000L, ResumeSeed.newerSeed(120_000L, 300_000L, 240_000L))
        assertEquals(480_000L, ResumeSeed.newerSeed(120_000L, null, 480_000L))
    }

    @Test
    fun `an older or equal remembered position never moves the seed back`() {
        assertNull(ResumeSeed.newerSeed(300_000L, 120_000L, 240_000L))
        assertNull(ResumeSeed.newerSeed(300_000L, 300_000L, null))
        assertNull(ResumeSeed.newerSeed(300_000L, null, null))
    }

    @Test
    fun `no seeded position takes the freshest row`() {
        assertEquals(300_000L, ResumeSeed.newerSeed(null, 300_000L, 240_000L))
    }

    @Test
    fun `latest event wins by write time, not by max position`() {
        // The viewer rewound on another device: a smaller position
        // written later overrules the older, further one. The
        // max-position rule returned 600_000 here.
        assertEquals(
            120_000L,
            ResumeSeed.latestEventSeed(
                existing = ResumeSeed.ResumeEvent(600_000L, 1_000L),
                synced = ResumeSeed.ResumeEvent(120_000L, 2_000L),
                local = null,
            ),
        )
        // Between the account row and this device, the later write
        // wins whichever side it is on.
        assertEquals(
            240_000L,
            ResumeSeed.latestEventSeed(
                existing = null,
                synced = ResumeSeed.ResumeEvent(300_000L, 1_000L),
                local = ResumeSeed.ResumeEvent(240_000L, 2_000L),
            ),
        )
        assertEquals(
            300_000L,
            ResumeSeed.latestEventSeed(
                existing = null,
                synced = ResumeSeed.ResumeEvent(300_000L, 2_000L),
                local = ResumeSeed.ResumeEvent(240_000L, 1_000L),
            ),
        )
    }

    @Test
    fun `a deliberate restart is an event and an equal stamp changes nothing`() {
        assertEquals(
            0L,
            ResumeSeed.latestEventSeed(
                existing = ResumeSeed.ResumeEvent(600_000L, 1_000L),
                synced = ResumeSeed.ResumeEvent(0L, 2_000L),
                local = null,
            ),
        )
        assertNull(
            ResumeSeed.latestEventSeed(
                existing = ResumeSeed.ResumeEvent(600_000L, 2_000L),
                synced = ResumeSeed.ResumeEvent(120_000L, 2_000L),
                local = ResumeSeed.ResumeEvent(120_000L, 1_000L),
            ),
        )
        // Unusable rows are not events.
        assertNull(
            ResumeSeed.latestEventSeed(
                existing = null,
                synced = ResumeSeed.ResumeEvent(-1L, 2_000L),
                local = ResumeSeed.ResumeEvent(120_000L, 0L),
            ),
        )
    }
}
