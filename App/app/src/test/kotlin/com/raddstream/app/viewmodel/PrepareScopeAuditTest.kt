package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VerifiedDownloadQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class PrepareScopeAuditTest {
    @Test fun `prepared qualities filter to exact picked band`() {
        val qualities = listOf(
            VerifiedDownloadQuality(quality = "480p", streamId = "a"),
            VerifiedDownloadQuality(quality = "720p", streamId = "b"),
            VerifiedDownloadQuality(quality = "1080p", streamId = "c"),
            VerifiedDownloadQuality(quality = null, streamId = "d"),
        )
        assertEquals(listOf("b"), filterPreparedQualitiesForBand(qualities, "720p").map { it.streamId })
        assertEquals(4, filterPreparedQualitiesForBand(qualities, null).size)
        assertEquals(listOf("c"), filterPreparedQualitiesForBand(qualities, "1080").map { it.streamId })
        // Flow-never-stop: 1080 missing -> highest lower 720 ready, never step up.
        assertEquals(listOf("b"), filterPreparedQualitiesForBand(qualities.filter { it.streamId != "c" }, "1080p").map { it.streamId })
        assertEquals(emptyList<String>(), filterPreparedQualitiesForBand(qualities, "240p").map { it.streamId })
    }

    @Test fun `ready verdict carries release band and target scope`() {
        val ready = DownloadPrepareState.Ready(
            qualities = emptyList(),
            verifiedEpisode = 1 to 3,
            seasonVerified = true,
            releaseId = 42,
            requestedBand = "720p",
            targetEpisode = 1 to 2,
        )
        assertEquals(42, ready.releaseId)
        assertEquals("720p", ready.requestedBand)
        assertEquals(1 to 2, ready.targetEpisode)
    }

    @Test fun `480p or lower survives 480p pick`() {
        val q=listOf(VerifiedDownloadQuality(quality="480p_or_lower",streamId="x"))
        assertEquals(listOf("x"),filterPreparedQualitiesForBand(q,"480p").map{it.streamId})
    }
}
