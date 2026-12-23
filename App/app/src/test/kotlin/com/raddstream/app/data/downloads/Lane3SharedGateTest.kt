package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.SeasonGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Lane3 shared gate + smart quality (23 Dec 2026): device downloads
 * and in-app keeps share ONE concurrent-2 budget (not 2 each), a
 * release wakes both queues, Smart Downloads band words mean what
 * they say, and a keep never reads 100% before COMPLETED proof.
 */
class Lane3SharedGateTest {

    // No test-only shim in production (DeadCodeGuard): clear through
    // the real release/setWake/setLimit the engines themselves use.
    private fun clearGate() {
        for (owner in listOf("device", "keep")) {
            for (key in listOf("a", "b", "1", "2", "missing")) {
                SharedDownloadGate.release(owner, key)
            }
            SharedDownloadGate.setWake(owner) {}
        }
        SharedDownloadGate.setLimit(DownloadConcurrency.DEFAULT_PARALLEL)
    }

    @Before fun setUp() = clearGate()
    @After fun tearDown() = clearGate()

    @Test
    fun deviceAndKeepShareOneBudgetOfTwo() {
        assertTrue(SharedDownloadGate.tryClaim("device", "a", 2))
        assertTrue(SharedDownloadGate.tryClaim("keep", "1", 2))
        // Third title, either engine, waits — the old code ran 2+2.
        assertFalse(SharedDownloadGate.tryClaim("device", "b", 2))
        assertFalse(SharedDownloadGate.tryClaim("keep", "2", 2))
        assertEquals(2, SharedDownloadGate.activeCount())
        // Same claim again is the same title, not a second slot.
        assertTrue(SharedDownloadGate.tryClaim("device", "a", 2))
        assertEquals(2, SharedDownloadGate.activeCount())
    }

    @Test
    fun releaseWakesBothQueuesAndFreesOneSlot() {
        var deviceWakes = 0
        var keepWakes = 0
        SharedDownloadGate.setWake("device") { deviceWakes++ }
        SharedDownloadGate.setWake("keep") { keepWakes++ }
        SharedDownloadGate.tryClaim("device", "a", 2)
        SharedDownloadGate.tryClaim("keep", "1", 2)
        SharedDownloadGate.release("keep", "1")
        assertEquals(1, deviceWakes)
        assertEquals(1, keepWakes)
        assertTrue(SharedDownloadGate.tryClaim("device", "b", 2))
        // Releasing a claim nobody holds wakes nobody.
        SharedDownloadGate.release("keep", "missing")
        assertEquals(1, deviceWakes)
    }

    @Test
    fun panelRaiseAdmitsQueuedTitlePanelLowerNeverKillsRunning() {
        SharedDownloadGate.tryClaim("device", "a", 2)
        SharedDownloadGate.tryClaim("keep", "1", 2)
        assertFalse(SharedDownloadGate.tryClaim("device", "b", 2))
        assertTrue(SharedDownloadGate.tryClaim("device", "b", 3))
        // Limit drops to 1 mid-flight: running titles keep claims,
        // no new title starts until the count falls below the limit.
        assertFalse(SharedDownloadGate.tryClaim("keep", "2", 1))
        SharedDownloadGate.release("device", "a")
        SharedDownloadGate.release("keep", "1")
        assertFalse(SharedDownloadGate.tryClaim("keep", "2", 1))
        SharedDownloadGate.release("device", "b")
        assertTrue(SharedDownloadGate.tryClaim("keep", "2", 1))
    }

    private fun link(handle: String) = RankedLink(
        streamId = handle, linkId = null, health = LinkState.ACTIVE,
        ephemeral = false, resumable = true,
        playUrl = "http://127.0.0.1:8080/api/v1/stream?id=$handle",
        label = "Standard", kind = "direct", playability = Playability.BOTH, score = 100,
    )

    private fun print(releaseId: Int, quality: String) = RankedPrint(
        releaseId = releaseId, rawTitle = "$quality copy",
        descriptor = ReleaseLabelParsing.describe(releaseTitle = "A Show", quality = quality),
        languages = emptyList(), sizeBytes = null,
        coverage = CoverageType.SINGLE_EPISODE, season = null,
        episodeFrom = null, episodeTo = null,
        links = listOf(link("h-$releaseId")),
    )

    private fun nextHandle(preferredBand: String?): String? =
        SmartDownloadsPlanner.nextEpisode(
            seasons = listOf(
                SeasonGroup(
                    number = 1,
                    episodes = listOf(
                        EpisodeGroup(
                            season = 1, numberWithinSeason = 1, absoluteNumber = 1,
                            title = "Episode 1",
                            prints = listOf(
                                print(11, "2160p"), print(12, "1080p"),
                                print(13, "720p"), print(14, "480p"),
                            ),
                        ),
                    ),
                    packedPrints = emptyList(),
                ),
            ),
            watched = emptySet(), keptHandles = emptySet(),
            premiumAccess = true, freeQualityCap = "2160p",
            preferredBand = preferredBand,
        )?.handle

    @Test
    fun smartQualityBandWordsMeanWhatTheySay() {
        // Auto is smart-small (480 class), never the biggest print.
        assertEquals("h-14", nextHandle("auto"))
        // "4k" is 2160, not height 4 taking the lowest print.
        assertEquals("h-11", nextHandle("4k"))
        assertEquals("h-11", nextHandle("uhd"))
        assertEquals("h-14", nextHandle("sd"))
        assertEquals("h-13", nextHandle("720p"))
        // No preference keeps the old best-print rule.
        assertEquals("h-11", nextHandle(null))
    }

    @Test
    fun keepPercentNever100BeforeCompletedProof() {
        fun row(state: String) = CacheTaskEntity(
            sourceKey = "k", releaseId = 1L, linkKind = "direct",
            currentUrl = "http://127.0.0.1/x", state = state,
            totalSizeBytes = 100L, downloadedBytes = 100L,
        )
        assertEquals(99, row("LOADING").percent())
        assertEquals(99, row("QUEUED").percent())
        assertEquals(100, row("COMPLETED").percent())
    }
}
