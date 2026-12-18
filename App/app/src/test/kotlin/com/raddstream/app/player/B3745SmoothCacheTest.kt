package com.raddstream.app.player

import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.ui.components.catalogImageCacheKey
import com.raddstream.app.ui.components.catalogImageCleanUrl
import com.raddstream.app.ui.components.detailPrefetchUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** b3745 mega-batch: smooth/cache + Limrun flaws, pure-policy pins. */
class B3745SmoothCacheTest {

    @Test
    fun `subtitle position slider moves in landscape with chrome up`() {
        val low = PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0f, 0f, 112f)
        val mid = PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.15f, 0f, 112f)
        val high = PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.3f, 0f, 112f)
        assertTrue(low < mid && mid < high)
        assertEquals(112f, low, 0.01f)
    }

    @Test
    fun `single resolver - auto starts 480, viewer default wins, explicit uncapped`() {
        val rungs = listOf("1080p", "720p", "480p", "360p")
        val auto = resolveStagedStart(
            stagedStartBand = "1080p", stagedAuto = true, stagedExplicit = false,
            defaultBand = "auto", defaultBandSet = false,
            autoDefaultBand = AutoDefaultQuality.clampToLadder("480p", rungs),
            rungBands = rungs, dataSaver = false, onWifi = true,
        )
        assertEquals("480p", auto.band)
        assertTrue(auto.auto)
        val viewer = resolveStagedStart(
            stagedStartBand = "1080p", stagedAuto = true, stagedExplicit = false,
            defaultBand = "720p", defaultBandSet = true,
            autoDefaultBand = "480p", rungBands = rungs,
            dataSaver = true, onWifi = false,
        )
        assertEquals("720p", viewer.band) // 3902: manual Settings default honoured, Data Saver caps Auto only
        val explicit = resolveStagedStart(
            stagedStartBand = "1080p", stagedAuto = false, stagedExplicit = true,
            defaultBand = "auto", defaultBandSet = false,
            autoDefaultBand = "480p", rungBands = rungs,
            dataSaver = true, onWifi = false,
        )
        assertEquals("1080p", explicit.band)
        assertTrue(!explicit.auto)
    }

    @Test
    fun `clamp never starts below 480 when better rung exists`() {
        assertEquals("720p", AutoDefaultQuality.clampToLadder("480p", listOf("720p", "360p")))
        assertEquals("360p", AutoDefaultQuality.clampToLadder("480p", listOf("360p")))
        assertEquals("480p", AutoDefaultQuality.clampToLadder("480p", listOf("720p", "480p", "360p")))
    }

    @Test
    fun `binge planner retries failed 50 at 85 and on reconnect`() {
        val planner = BingePrefetchPlanner()
        val first = planner.tick(500_000L, 1_000_000L, true, "next")
        assertTrue(first is BingePreloadDecision.PrefetchNextHead)
        planner.markFailure("next", 500_000L, 1_000_000L)
        // Not yet 85: no retry.
        assertTrue(planner.tick(600_000L, 1_000_000L, true, "next") is BingePreloadDecision.Idle)
        // At 85: retry.
        assertTrue(planner.tick(860_000L, 1_000_000L, true, "next") is BingePreloadDecision.PrefetchNextHead)
        planner.markSuccess("next")
        assertTrue(planner.tick(900_000L, 1_000_000L, true, "next") is BingePreloadDecision.Idle)

        val reconnect = BingePrefetchPlanner()
        reconnect.tick(500_000L, 1_000_000L, true, "n2")
        reconnect.markFailure("n2", 500_000L, 1_000_000L)
        reconnect.onReconnect()
        assertTrue(reconnect.tick(510_000L, 1_000_000L, true, "n2") is BingePreloadDecision.PrefetchNextHead)
    }

    @Test
    fun `locked copy - same copy retry once then handoff, hls exempt`() {
        val record = FailoverRecord(1, 1, "print", "failed", "hop")
        val hop = FailoverDecision.AdvanceBackup(0, "backup", "https://x.test", record)
        val retry = lockedCopyDecision(hop, locked = true, isHls = false, sameCopyRetryUsed = false)
        assertTrue(retry is FailoverDecision.RetrySame)
        val handoff = lockedCopyDecision(hop, locked = true, isHls = false, sameCopyRetryUsed = true)
        assertTrue(handoff is FailoverDecision.Handoff)
        // Advance to index 2 under lock retries CURRENT index 0.
        val adv = FailoverDecision.Advance(2, "720p", record)
        val advRetry = lockedCopyDecision(adv, true, false, false, currentIndex = 0)
        assertTrue(advRetry is FailoverDecision.RetrySame && advRetry.index == 0)
        assertEquals(hop, lockedCopyDecision(hop, locked = true, isHls = true, sameCopyRetryUsed = true))
        assertEquals(hop, lockedCopyDecision(hop, locked = false, isHls = false, sameCopyRetryUsed = true))
    }

    @Test
    fun `detail prefetch warms candidate-correct art`() {
        val detail = PostDetail(
            id = 1, title = "T",
            posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg",
            backdropUrls = "https://image.tmdb.org/t/p/w500/poster.jpg, " +
                "https://image.tmdb.org/t/p/original/backdrop.jpg",
        )
        val urls = detailPrefetchUrls(detail, emptyList())
        assertEquals(listOf("https://image.tmdb.org/t/p/original/backdrop.jpg"), urls)
    }

    @Test
    fun `shared builder resolves relative art and still bypasses proxy`() {
        val relative = catalogImageCleanUrl(
            "/api/v1/art?u=abc", ImageSurface.Hero, 1080, false,
            "https://server.example.test",
        )
        assertTrue(relative!!.startsWith("https://server.example.test/api/v1/art"))
        val still = catalogImageCleanUrl(
            "https://image.tmdb.org/t/p/original/still.jpg",
            ImageSurface.Still, 360, false, null,
        )
        assertTrue(!still!!.contains("wsrv"))
        // Detail backdrop key parity: FIT key is the prefetch key.
        assertTrue(catalogImageCacheKey("u", 1080, 608, true).endsWith(":fit"))
    }

    @Test
    fun `scenario matrix prev next visibility`() {
        // Live: never. Movie: never. Season known next: yes. Last: no.
        assertTrue(!PlayerAuditPolicy.canShowNext(true, true, true))
        assertTrue(!PlayerAuditPolicy.canShowNext(false, false, true))
        assertTrue(PlayerAuditPolicy.canShowNext(false, true, true))
        assertTrue(!PlayerAuditPolicy.canShowNext(false, true, false))
        assertTrue(!PlayerAuditPolicy.canShowPreviousButton(true, 1, 2))
        assertTrue(!PlayerAuditPolicy.canShowPreviousButton(false, 0, 0))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 1, 2))
        assertTrue(PlayerAuditPolicy.canShowPreviousButton(false, 2, 1))
    }

    @Test
    fun `downloaded label only for local`() {
        val streaming = PlayerUiState(qualityBand = "downloaded", qualityAuto = true)
        assertTrue(streaming.qualityChoiceLabel != "Downloaded")
    }
}
