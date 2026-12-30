package com.raddstream.app

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DownloadedLocalQuery
import com.raddstream.app.data.downloads.DownloadedLocalResolver
import com.raddstream.app.player.Coverage
import com.raddstream.app.player.CoverageCodec
import com.raddstream.app.player.EpisodeCoverage
import com.raddstream.app.player.EpisodeProgression
import com.raddstream.app.player.LearnedOffsetStore
import com.raddstream.app.player.NextEpisodeAction
import com.raddstream.app.player.OffsetReport
import com.raddstream.app.player.PlayTarget
import com.raddstream.app.player.PlaybackBundle
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.PrintInfo
import com.raddstream.app.viewmodel.localScopeForDownloadRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackLocal20261229Test {

    private fun packCoverage() = Coverage(
        typeWire = "season_pack", season = 1, ordinal = 1,
        offsetSeconds = null, needsOffsetCalibration = true,
        firstEpisode = 1, lastEpisode = 8, episodes = emptyList(),
    )

    private fun row(
        id: String = "1", uri: String = "content://downloads/$id",
        coverageJson: String? = CoverageCodec.encode(packCoverage()),
        episode: Int = 1,
    ) = DeviceDownload(
        id = id, title = "Show", printLabel = "720p pack",
        state = DeviceDownloadState.READY,
        bytesDownloaded = 100, bytesTotal = 100, localUri = uri,
        handle = "h$id", mimeType = "video/mp4", fileName = "$id.mp4",
        band = "720p",
        scope = DownloadScope(season = 1, episode = episode, postId = 42),
        coverageJson = coverageJson,
    )

    private fun query(episode: Int? = 3, season: Int? = 1) =
        DownloadedLocalQuery(
            postId = 42, title = "Show", season = season,
            episode = episode,
        )

    @Test
    fun codecRoundTripAndRejectsSingleAndCorrupt() {
        val json = CoverageCodec.encode(packCoverage())
        val back = CoverageCodec.decode(json)
        assertEquals(8, back?.lastEpisode)
        assertTrue(back?.needsOffsetCalibration == true)
        assertNull(CoverageCodec.encode(Coverage(typeWire = "single_episode")))
        assertNull(CoverageCodec.decode("{not json"))
        assertNull(CoverageCodec.decode(""))
        assertNull(CoverageCodec.decode(null))
    }

    @Test
    fun coversEpisodeRangeAndSeason() {
        val c = packCoverage()
        assertTrue(c.coversEpisode(1, 3))
        assertFalse(c.coversEpisode(1, 9))
        assertFalse(c.coversEpisode(2, 3))
        assertFalse(c.coversEpisode(1, 0))
    }

    @Test
    fun resolverPackRangeHitOutsideMissSingleWinsOverPack() {
        assertEquals(
            "1",
            DownloadedLocalResolver.resolve(listOf(row()), query())?.id,
        )
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(row()), query(episode = 9),
            ),
        )
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(row()), query(season = 2),
            ),
        )
        // Pack + single-episode row for E3: same proven work/
        // episode, so the exact single file wins deterministically
        // (no pack offset calibration) instead of going online.
        val single = row(id = "2", coverageJson = null, episode = 3)
        assertEquals(
            "2",
            DownloadedLocalResolver.resolve(
                listOf(row(), single), query(),
            )?.id,
        )
        assertEquals(
            "2",
            DownloadedLocalResolver.resolve(
                listOf(single, row()), query(),
            )?.id,
        )
        // Movie query never answered by a pack row.
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(row()), query(episode = null, season = null),
            ),
        )
    }

    @Test
    fun stagedTargetWinsLocalScopeRowIdentityKept() {
        val scope = localScopeForDownloadRow(
            DownloadScope(season = 1, episode = 1, postId = 42),
            PlayerSessionStore.SyncScope(
                workRef = "work-ref", season = 1, episode = 3, postId = 7,
            ),
        )
        assertEquals(3, scope?.episode)
        assertEquals(42, scope?.postId)
        assertEquals("work-ref", scope?.workRef)
    }

    @Test
    fun prevOffsetWithDegradedTargetAndNextCompose() {
        val coverage = Coverage(
            typeWire = "season_pack", season = 1, ordinal = 1,
            firstEpisode = 1, lastEpisode = 8,
            episodes = listOf(
                EpisodeCoverage(2, 1800, null, null),
                EpisodeCoverage(3, 3600, null, null),
            ),
        )
        val rendition = PlaybackRendition(
            rank = 1, print = PrintInfo(label = "pack"),
            playback = PlaybackInfo(streamId = "h1"),
            coverage = coverage,
        )
        val bundle = PlaybackBundle(
            target = PlayTarget(
                kind = "work", id = 42, workKey = "w1",
                season = 0, episode = 0,
            ),
            renditions = listOf(rendition),
        )
        val prev = EpisodeProgression.computePreviousInFile(
            bundle, rendition, LearnedOffsetStore(),
            seasonOverride = 1, currentEpisodeOverride = 3,
        )
        assertEquals(1800_000L, prev?.positionMs)
        assertEquals(2, prev?.nextEpisode)
        // Next compose: relative resume adds, absolute kept.
        assertEquals(
            3660_000L,
            EpisodeProgression.packNextStartMs(3600_000L, 60_000L),
        )
        assertEquals(
            3700_000L,
            EpisodeProgression.packNextStartMs(3600_000L, 3700_000L),
        )
        assertEquals(
            3600_000L,
            EpisodeProgression.packNextStartMs(3600_000L, 0L),
        )
    }

    @Test
    fun learnedOffsetsRestoreSaverAndValidation() {
        val store = LearnedOffsetStore()
        var saved: List<OffsetReport> = emptyList()
        store.saver = { saved = it }
        val report = OffsetReport("w1", 1, 3, "pack", 3600, null)
        store.learn(report, object :
            com.raddstream.app.player.OffsetReporter {
            override fun report(
                report: com.raddstream.app.player.OffsetReport,
            ) = Unit
        })
        assertEquals(listOf(report), saved)
        val restored = LearnedOffsetStore()
        restored.restore(saved + OffsetReport("", 1, 2, "x", 10, null))
        assertEquals(3600, restored.lookup("w1", 1, 3, "pack"))
        assertNull(restored.lookup("", 1, 2, "x"))
    }

    @Test
    fun stageCoverageKeepsPackedCalibration() {
        val store = PlayerSessionStore()
        store.stageCoverage("h1", packCoverage())
        assertEquals(8, store.peekCoverage("h1")?.lastEpisode)
        store.stageCoverage("h1", Coverage(typeWire = "single_episode"))
        assertNull(store.peekCoverage("h1"))
    }
}
