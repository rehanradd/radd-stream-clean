package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 3769: plan must survive resolved-start / failover handle change. */
class LadderStagingHandlesTest {
    @Test
    fun `plan is reachable from every rung and backup handle`() {
        val store = PlayerSessionStore()
        store.stageAutoLadder(
            streamId = "winner1080",
            rungs = listOf(
                LadderRung(band = "1080p", streamId = "winner1080", backupHandles = listOf("backup1080")),
                LadderRung(band = "720p", streamId = "rung720", backupHandles = listOf("backup720")),
            ),
            startBand = "720p",
            auto = true,
            resolvedStart = true,
            autoBand = "720p",
        )
        for (handle in listOf("winner1080", "backup1080", "rung720", "backup720")) {
            val plan = store.peekAutoLadder(handle)
            assertNotNull("no ladder plan for active handle $handle", plan)
            assertEquals("720p", plan!!.startBand)
            assertEquals(true, plan.auto)
        }
    }

    @Test
    fun `big ladder does not evict its own start handle`() {
        // 3777: 6 rungs x 6 backups = 42 handles > old 24 cap.
        val store = PlayerSessionStore()
        val rungs = listOf("2160p", "1080p", "720p", "480p", "360p", "240p").map { band ->
            LadderRung(band = band, streamId = "rung-$band",
                backupHandles = (1..6).map { "backup-$band-$it" })
        }
        store.stageAutoLadder("rung-720p", rungs, startBand = "720p", auto = true,
            resolvedStart = true, autoBand = "720p")
        for (handle in listOf("rung-720p", "backup-720p-6", "rung-240p", "backup-2160p-1")) {
            val plan = store.peekAutoLadder(handle)
            assertNotNull("AUTO plan evicted for $handle", plan)
            assertEquals(true, plan!!.auto)
        }
    }

    @Test
    fun `landed band follows failover backup handle`() {
        val rungs = listOf(
            LadderRung(band = "1080p", streamId = "a", backupHandles = listOf("a2")),
            LadderRung(band = "720p", streamId = "b", backupHandles = listOf("b2")),
        )
        assertEquals("720p", ladderBandForHandle(rungs, "b2"))
        assertEquals("1080p", ladderBandForHandle(rungs, "a"))
        assertNull(ladderBandForHandle(rungs, "other-title"))
        assertNull(ladderBandForHandle(rungs, null))
    }
}
