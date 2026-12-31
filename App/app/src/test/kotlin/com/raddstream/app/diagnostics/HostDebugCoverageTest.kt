package com.raddstream.app.diagnostics

import com.raddstream.app.network.models.ReleaseDetail
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 90c46dd regression: expected=23, seen=1 (streamhg), 38/38 tests
 * streamhg. Selection must exclude tested/in-hand hosts, spread
 * prints, and merge one recipe per host.
 */
class HostDebugCoverageTest {

    @Test fun excludeHostsNamesTestedAndInHandExpectedOnly() {
        assertEquals(
            listOf("earnvids", "streamhg"),
            hostDebugExcludeHosts(
                testedHosts = setOf("streamhg"),
                hostsInHand = setOf("earnvids", "not_expected"),
                expected = listOf("earnvids", "filesunny", "streamhg"),
            ),
        )
        // Old backend (no expected list): exclude in-hand only.
        assertEquals(
            listOf("streamhg"),
            hostDebugExcludeHosts(emptySet(), setOf("StreamHG"), emptyList()),
        )
    }

    @Test fun seedTargetExcludesEveryOtherExpectedHost() {
        // Seed fetch for vidbolt: every other expected host is
        // excluded so vidbolt ranks first; vidbolt itself never
        // excluded, even if already in hand.
        assertEquals(
            listOf("earnvids", "filesunny", "streamhg"),
            hostDebugExcludeHosts(
                testedHosts = setOf("streamhg"),
                hostsInHand = setOf("earnvids", "vidbolt"),
                expected = listOf(
                    "earnvids", "filesunny", "streamhg", "vidbolt",
                ),
                targetHost = "VidBolt",
            ),
        )
        // No expected list (old backend): in-hand minus target.
        assertEquals(
            listOf("streamhg"),
            hostDebugExcludeHosts(
                emptySet(), setOf("StreamHG", "vidbolt"), emptyList(),
                targetHost = "vidbolt",
            ),
        )
    }

    @Test fun missedReasonNamesSeedTruthBeforeCoverageCap() {
        // 1537 flaw: seeds 3/3 no_recipe, report blamed budget.
        assertEquals(
            "seed_no_recipe_for_host",
            hostDebugMissedReason(
                seedSkip = null, seedNoRecipeCount = 3,
                hasSeeds = true,
                coverageStopReason = "coverage_budget_exhausted",
            ),
        )
        assertEquals(
            "seed_per_host_cap",
            hostDebugMissedReason(
                seedSkip = "seed_per_host_cap", seedNoRecipeCount = 2,
                hasSeeds = true, coverageStopReason = "coverage_complete",
            ),
        )
        assertEquals(
            "no_seeds_configured",
            hostDebugMissedReason(
                seedSkip = null, seedNoRecipeCount = 0,
                hasSeeds = false, coverageStopReason = "browse_exhausted",
            ),
        )
        assertEquals(
            "coverage_scan_cap",
            hostDebugMissedReason(
                seedSkip = null, seedNoRecipeCount = 0,
                hasSeeds = true, coverageStopReason = "coverage_scan_cap",
            ),
        )
    }

    @Test fun configCapsReportTruncationNeverSilentSubset() {
        val hosts = (1..200).map { "host$it" }
        val seeds = (1..800).map {
            HostDebugTitleSeed(host = "host1", workId = it.toLong(),
                releaseId = 0)
        }
        val cfg = HostDebugConfig(
            expectedHosts = hosts, hostTitles = seeds,
        ).sanitized()
        assertEquals(128, cfg.expectedHosts.size)
        assertEquals(768, cfg.hostTitles.size)
        assertTrue(cfg.expectedHostsTruncated)
        assertTrue(cfg.hostTitlesTruncated)
        val small = HostDebugConfig(
            expectedHosts = listOf("a_host"),
            hostTitles = seeds.take(3),
        ).sanitized()
        assertEquals(false, small.expectedHostsTruncated)
        assertEquals(false, small.hostTitlesTruncated)
    }

    @Test fun seedCapRoundRobinNeverStarvesTailHost() {
        // F1: flat take(256) with grouped-by-host backend order
        // dropped tail hosts entirely once hosts x seeds passed
        // the cap (87 x 3 = 261 > 256). Round-robin + 768 cap:
        // a tail host listed after 800 seeds of one host still
        // keeps its seed, and today's ~89 hosts x 3 seeds all fit.
        val grouped = (1..800).map {
            HostDebugTitleSeed(host = "host_a", workId = it.toLong(),
                releaseId = 0)
        } + HostDebugTitleSeed(host = "host_z", workId = 9001,
            releaseId = 0)
        val capped = HostDebugConfig(hostTitles = grouped).sanitized()
        assertEquals(768, capped.hostTitles.size)
        assertTrue(capped.hostTitlesTruncated)
        assertTrue(capped.hostTitles.any { it.host == "host_z" })
        val today = (1..89).flatMap { h ->
            (1..3).map { s ->
                HostDebugTitleSeed(host = "host$h",
                    workId = (h * 10 + s).toLong(), releaseId = 0)
            }
        }
        val kept = HostDebugConfig(hostTitles = today).sanitized()
        assertEquals(267, kept.hostTitles.size)
        assertFalse(kept.hostTitlesTruncated)
        assertEquals(89, kept.hostTitles.map { it.host }.distinct().size)
    }

    @Test fun freshPerHostDropsWinnerCopiesAndSeenIds() {
        val winner = WireRecipe(recipeId = "s1", host = "streamhg", rank = 1)
        val fresh = hostDebugFreshPerHost(
            recipes = listOf(
                winner,
                WireRecipe(recipeId = "s2", host = "streamhg", rank = 2),
                WireRecipe(recipeId = "e1", host = "earnvids", rank = 3),
                WireRecipe(recipeId = "f1", host = "filesunny", rank = 4),
            ),
            seenKeys = setOf(RecipePlan.recipeIdentityKey(winner)),
            hostsInHand = setOf("streamhg"),
        )
        assertEquals(listOf("earnvids", "filesunny"), fresh.map { it.host })
    }

    @Test fun spreadPrintsDistinctEpisodeResolutionFirst() {
        fun rel(id: Int, ep: String, q: String) =
            ReleaseDetail(id = id, season = "S01", episode = ep, quality = q)
        val ids = hostDebugSpreadReleaseIds(
            listOf(
                rel(1, "E01", "1080p"), rel(2, "E01", "1080p"),
                rel(3, "E01", "1080p"), rel(4, "E02", "1080p"),
                rel(5, "E01", "720p"),
            ),
            cap = 4,
        )
        // E02 and the 720p print surface before same-episode dupes.
        assertEquals(listOf(1, 4, 5, 2), ids)
    }

    // Limrun 1f26676: every HLS host PLAYPROBE FAIL IOException
    // because MediaExtractor was fed the .m3u8 playlist itself.
    @Test fun hlsMasterPicksVideoVariantNotAudioOnly() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",URI="audio.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS="mp4a.40.2"
            audio.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401f,mp4a.40.2"
            v360/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="avc1.640028,mp4a.40.2"
            v720/index.m3u8
        """.trimIndent()
        val target = hostDebugHlsProbeTarget(
            master, "https://cdn.example.com/a/master.m3u8?tok=1",
        )
        assertEquals(
            "https://cdn.example.com/a/v720/index.m3u8", target?.url,
        )
        assertTrue(target!!.isVariant)
        assertEquals("hls-variant", target.kind)
    }

    @Test fun hlsMediaPicksFirstSegmentAndFlagsEncryption() {
        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg-0001.ts
            #EXTINF:6.0,
            seg-0002.ts
        """.trimIndent()
        val target = hostDebugHlsProbeTarget(
            media, "https://cdn.example.com/v720/index.m3u8",
        )
        assertEquals(
            "https://cdn.example.com/v720/seg-0001.ts", target?.url,
        )
        assertEquals("hls-segment", target?.kind)
        assertEquals(false, target?.encrypted)
        val encrypted = hostDebugHlsProbeTarget(
            "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k.bin\"\n" +
                "#EXTINF:6.0,\nseg.ts\n",
            "https://cdn.example.com/v/index.m3u8",
        )
        assertEquals(true, encrypted?.encrypted)
    }

    @Test fun hlsFmp4ProbesInitSegment() {
        val media = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:6.0,
            seg-0001.m4s
        """.trimIndent()
        val target = hostDebugHlsProbeTarget(
            media, "https://cdn.example.com/v/index.m3u8",
        )
        assertEquals("https://cdn.example.com/v/init.mp4", target?.url)
        assertEquals("hls-init", target?.kind)
        assertNull(
            hostDebugHlsProbeTarget(
                "#EXTM3U\n#EXT-X-ENDLIST\n",
                "https://cdn.example.com/v/index.m3u8",
            ),
        )
    }

    @Test fun prepareFirstOnlyForTargetedSeedHunt() {
        // F3: download-only seed host must get its prepare call
        // before play waves spend the budget; coverage/depth
        // ordering unchanged.
        assertTrue(hostDebugPrepareFirst("hubcloud_dl", true, true))
        assertEquals(false, hostDebugPrepareFirst(null, true, true))
        assertEquals(false, hostDebugPrepareFirst("hubcloud_dl", false, true))
        assertEquals(false, hostDebugPrepareFirst("hubcloud_dl", true, false))
    }
}
