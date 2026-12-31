package com.raddstream.app.data.downloads

import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1531 (31 Dec 2026): videst Walking Tall download died twice with
 * "Too many requests" at 19% then 42%. Root: HLS segment 429 retry
 * waited 400/800ms, the 6-wide window kept asking in parallel, and
 * playlist/key 429s never retried — the whole download failed in
 * seconds against a minute-scale limit. A 429 must slow the drive
 * down (shared cooldown, window to 1, escalating backoff), not
 * kill it. Fake clock/sleeper: no real sleeping in tests.
 */
class VidestRateLimit20261231Test {

    private val playlistUrl = "https://example.invalid/media.m3u8"

    private fun mediaPlaylist(vararg segments: String): String {
        val sb = StringBuilder("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:0\n")
        for (seg in segments) sb.append("#EXTINF:6.0,\n").append(seg).append('\n')
        sb.append("#EXT-X-ENDLIST\n")
        return sb.toString()
    }

    /** Scripted fetcher: per-URL queue of HTTP codes before success. */
    private class ScriptedFetcher(
        private val playlist: String,
        private val playlistCodes: ArrayDeque<Int> = ArrayDeque(),
        private val segmentCodes: MutableMap<String, ArrayDeque<Int>> = mutableMapOf(),
        private val bodies: Map<String, ByteArray>,
    ) : HlsFileFetcher {
        var playlistAsks = 0
        val segmentAsks = mutableListOf<String>()

        override suspend fun fetchText(
            url: String,
            headers: Map<String, String>,
        ): HlsFileTextFetch {
            playlistAsks++
            val code = playlistCodes.pollFirst() ?: 200
            return HlsFileTextFetch(if (code == 200) playlist else "", url, code)
        }

        override suspend fun fetchBytes(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
        ): HlsFileBytesFetch {
            segmentAsks += url
            val code = segmentCodes[url]?.pollFirst() ?: 200
            if (code != 200) return HlsFileBytesFetch(ByteArray(0), code)
            return HlsFileBytesFetch(bodies[url] ?: ByteArray(0), 200)
        }
    }

    private class MemorySink : HlsFileSink {
        private val out = ByteArrayOutputStream()
        override fun length(): Long = out.size().toLong()
        override fun append(bytes: ByteArray) = out.write(bytes)
        fun text(): String = out.toString(Charsets.UTF_8)
    }

    /** Downloader on a fake clock: sleeper advances time, records waits. */
    private fun downloader(
        fetcher: HlsFileFetcher,
        waits: MutableList<Long>,
    ): HlsFileDownloader {
        var nowMs = 0L
        return HlsFileDownloader(
            fetcher,
            HlsFileHeadersProvider { emptyMap() },
            sleeper = { ms -> waits += ms; nowMs += ms },
            clockMs = { nowMs },
        )
    }

    @Test
    fun `segment 429s slow down and the download still completes`() = runBlocking {
        val playlist = mediaPlaylist("seg0.ts", "seg1.ts")
        val fetcher = ScriptedFetcher(
            playlist = playlist,
            segmentCodes = mutableMapOf(
                "https://example.invalid/seg0.ts" to ArrayDeque(listOf(429, 429, 429)),
            ),
            bodies = mapOf(
                "https://example.invalid/seg0.ts" to "AAAA".toByteArray(),
                "https://example.invalid/seg1.ts" to "BBBB".toByteArray(),
            ),
        )
        val waits = mutableListOf<Long>()
        val sink = MemorySink()
        val outcome = downloader(fetcher, waits).download(playlistUrl, sink, null) {}
        assertTrue(outcome is HlsFileOutcome.Complete)
        assertEquals("AAAABBBB", sink.text())
        // Three cooldowns were waited out, escalating, never 400ms.
        assertEquals(listOf(4_000L, 8_000L, 16_000L), waits.filter { it >= 1_000L })
        // seg0 asked 4 times (3x429 + success), seg1 once.
        assertEquals(4, fetcher.segmentAsks.count { it.endsWith("seg0.ts") })
        assertEquals(1, fetcher.segmentAsks.count { it.endsWith("seg1.ts") })
    }

    @Test
    fun `playlist 429 waits and asks again instead of failing`() = runBlocking {
        val playlist = mediaPlaylist("seg0.ts")
        val fetcher = ScriptedFetcher(
            playlist = playlist,
            playlistCodes = ArrayDeque(listOf(429, 429)),
            bodies = mapOf("https://example.invalid/seg0.ts" to "AAAA".toByteArray()),
        )
        val waits = mutableListOf<Long>()
        val outcome = downloader(fetcher, waits)
            .download(playlistUrl, MemorySink(), null) {}
        assertTrue(outcome is HlsFileOutcome.Complete)
        assertEquals(3, fetcher.playlistAsks)
        assertEquals(listOf(4_000L, 8_000L), waits.filter { it >= 1_000L })
    }

    @Test
    fun `host still refusing after every cooldown fails honest rate_limited`() =
        runBlocking {
            val playlist = mediaPlaylist("seg0.ts")
            val fetcher = ScriptedFetcher(
                playlist = playlist,
                segmentCodes = mutableMapOf(
                    "https://example.invalid/seg0.ts" to
                        ArrayDeque(List(20) { 429 }),
                ),
                bodies = mapOf(
                    "https://example.invalid/seg0.ts" to "AAAA".toByteArray(),
                ),
            )
            val waits = mutableListOf<Long>()
            val outcome = downloader(fetcher, waits)
                .download(playlistUrl, MemorySink(), null) {}
            val failed = outcome as HlsFileOutcome.Failed
            assertEquals(DeviceDownloadErrorKind.RATE_LIMITED, failed.errorKind)
            // Bounded: first ask + HLS_RATE_LIMIT_MAX_RETRIES retries.
            assertEquals(
                1 + HLS_RATE_LIMIT_MAX_RETRIES,
                fetcher.segmentAsks.count { it.endsWith("seg0.ts") },
            )
        }

    @Test
    fun `backoff shape is minute-scale and capped`() {
        assertEquals(4_000L, hlsRateLimitBackoffMs(1))
        assertEquals(8_000L, hlsRateLimitBackoffMs(2))
        assertEquals(16_000L, hlsRateLimitBackoffMs(3))
        assertEquals(30_000L, hlsRateLimitBackoffMs(4))
        assertEquals(30_000L, hlsRateLimitBackoffMs(8))
    }

    @Test
    fun `in-drive retry waits longer and tries more for rate_limited only`() {
        assertEquals(8_000L, DownloadService.driveRetryBackoffMs(
            DeviceDownloadErrorKind.RATE_LIMITED, driveRetriesUsed = 0,
        ))
        assertEquals(16_000L, DownloadService.driveRetryBackoffMs(
            DeviceDownloadErrorKind.RATE_LIMITED, driveRetriesUsed = 1,
        ))
        assertEquals(1_000L, DownloadService.driveRetryBackoffMs(
            DeviceDownloadErrorKind.TRANSFER_FAILED, driveRetriesUsed = 0,
        ))
        assertTrue(DownloadService.shouldRetryDriveInPlace(
            DeviceDownloadErrorKind.RATE_LIMITED, driveRetriesUsed = 3,
        ))
        assertTrue(!DownloadService.shouldRetryDriveInPlace(
            DeviceDownloadErrorKind.RATE_LIMITED, driveRetriesUsed = 4,
        ))
        assertTrue(!DownloadService.shouldRetryDriveInPlace(
            DeviceDownloadErrorKind.TRANSFER_FAILED, driveRetriesUsed = 2,
        ))
    }
}
