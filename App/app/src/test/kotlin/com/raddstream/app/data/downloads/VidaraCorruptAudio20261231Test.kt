package com.raddstream.app.data.downloads

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Vidara Gravity Falls 31 Dec 2026: video finished 100%, English audio
 * seg0 answered a plain GET with 206 `Content-Range: 7901-163559/163560`
 * (head missing), Hindi segs answered 206 1-byte. Old app accepted any
 * 2xx, sniffed outside the segment retry, passed <188B TS, and had no
 * audio-rendition fallback — deterministic whole-download FAIL at 93%.
 */
class VidaraCorruptAudio20261231Test {

    private data class Resp(
        val bytes: ByteArray,
        val code: Int = 200,
        val contentRange: String? = null,
    )

    private class FakeFetcher(
        private val texts: Map<String, String>,
        private val responses: Map<String, ArrayDeque<Resp>>,
    ) : HlsFileFetcher {
        val byteRequests = mutableListOf<String>()
        override suspend fun fetchText(url: String, headers: Map<String, String>) =
            texts[url]?.let { HlsFileTextFetch(it, url, 200) }
                ?: HlsFileTextFetch("", url, 404)

        override suspend fun fetchBytes(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
        ): HlsFileBytesFetch {
            byteRequests += url
            val queue = responses[url] ?: return HlsFileBytesFetch(ByteArray(0), 404)
            val resp = if (queue.size > 1) queue.removeFirst() else queue.first()
            return HlsFileBytesFetch(resp.bytes, resp.code, resp.contentRange)
        }
    }

    private class MemorySink : HlsFileSink {
        private val out = ByteArrayOutputStream()
        override fun length(): Long = out.size().toLong()
        override fun append(bytes: ByteArray) = out.write(bytes)
        fun bytes(): ByteArray = out.toByteArray()
    }

    private class MemoryPackageSink : HlsPackageSink {
        val files = LinkedHashMap<String, ByteArray>()
        override fun writeFile(name: String, bytes: ByteArray) {
            files[name] = bytes.copyOf()
        }
        override fun fileLength(name: String): Long = files[name]?.size?.toLong() ?: -1L
        override fun readText(name: String): String? = files[name]?.toString(Charsets.UTF_8)
        override fun deleteFile(name: String) {
            files.remove(name)
        }
    }

    private fun tsSegment(marker: Byte = 0x11): ByteArray {
        val out = ByteArray(188 * 2) { marker }
        out[0] = 0x47
        out[188] = 0x47
        return out
    }

    private fun media(vararg segs: String, duration: Double = 10.0) =
        "#EXTM3U\n" + segs.joinToString("") { "#EXTINF:$duration,\n$it\n" } +
            "#EXT-X-ENDLIST\n"

    @Test
    fun `content range must prove whole object when no range requested`() {
        // The exact vidara wire shape: partial slice, no Range asked.
        assertFalse(
            contentRangeProvesRequestedBytes(
                206, "bytes 7901-163559/163560", null, 155659,
            ),
        )
        // 1-byte slice of a larger object.
        assertFalse(
            contentRangeProvesRequestedBytes(
                206, "bytes 134260-134260/167320", null, 1,
            ),
        )
        // Whole-object 206 is fine.
        assertTrue(
            contentRangeProvesRequestedBytes(
                206, "bytes 0-163559/163560", null, 163560,
            ),
        )
        // 206 with no header proves nothing without a requested range.
        assertFalse(contentRangeProvesRequestedBytes(206, null, null, 100))
        // Requested range honoured exactly / shifted range refused.
        assertTrue(
            contentRangeProvesRequestedBytes(206, "bytes 100-199/1000", 100L..199L, 100),
        )
        assertFalse(
            contentRangeProvesRequestedBytes(206, "bytes 101-200/1000", 100L..199L, 100),
        )
        // Plain 200 untouched.
        assertTrue(contentRangeProvesRequestedBytes(200, null, null, 100))
    }

    @Test
    fun `tiny ts segment over one second is proven corrupt`() {
        assertFalse(
            segmentBytesLookLikeMedia(byteArrayOf(0x47), HlsSegmentFamily.TS, 10.0),
        )
        assertFalse(
            segmentBytesLookLikeMedia(ByteArray(100) { 0x47 }, HlsSegmentFamily.TS, 6.0),
        )
        assertTrue(
            segmentBytesLookLikeMedia(tsSegment(), HlsSegmentFamily.TS, 10.0),
        )
        // Short/unknown-duration shapes keep the old pass.
        assertTrue(
            segmentBytesLookLikeMedia(byteArrayOf(0x47), HlsSegmentFamily.TS, 0.5),
        )
    }

    @Test
    fun `206 partial segment retries inside segment loop then lands`() = runBlocking {
        val playlistUrl = "https://x.invalid/media.m3u8"
        val good = tsSegment()
        val fetcher = FakeFetcher(
            texts = mapOf(playlistUrl to media("seg0.ts")),
            responses = mapOf(
                "https://x.invalid/seg0.ts" to ArrayDeque(
                    listOf(
                        // Corrupt slice first, whole object on retry.
                        Resp(good.copyOfRange(100, good.size), 206, "bytes 100-375/376"),
                        Resp(good, 200),
                    ),
                ),
            ),
        )
        val sink = MemorySink()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(playlistUrl, sink, null) {}
        assertTrue(outcome is HlsFileOutcome.Complete)
        assertEquals(good.size, sink.bytes().size)
        assertEquals(2, fetcher.byteRequests.count { it.endsWith("seg0.ts") })
    }

    @Test
    fun `non media segment retries instead of failing whole download`() = runBlocking {
        val playlistUrl = "https://x.invalid/media.m3u8"
        val good = tsSegment()
        val fetcher = FakeFetcher(
            texts = mapOf(playlistUrl to media("seg0.ts")),
            responses = mapOf(
                "https://x.invalid/seg0.ts" to ArrayDeque(
                    listOf(
                        Resp("<html>error</html>".toByteArray(), 200),
                        Resp(good, 200),
                    ),
                ),
            ),
        )
        val sink = MemorySink()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(playlistUrl, sink, null) {}
        assertTrue(outcome is HlsFileOutcome.Complete)
        assertEquals(2, fetcher.byteRequests.count { it.endsWith("seg0.ts") })
    }

    private fun masterWithAudio(): String = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="en.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Tamil",LANGUAGE="ta",URI="ta.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO="aud"
        video.m3u8
    """.trimIndent()

    @Test
    fun `corrupt chosen audio falls back to next rendition honestly labelled`() =
        runBlocking {
            val good = tsSegment()
            val fetcher = FakeFetcher(
                texts = mapOf(
                    "https://x.invalid/master.m3u8" to masterWithAudio(),
                    "https://x.invalid/video.m3u8" to media("v0.ts", "v1.ts"),
                    "https://x.invalid/en.m3u8" to media("en0.js", "en1.js", "en2.js"),
                    "https://x.invalid/ta.m3u8" to media("ta0.js", "ta1.js", "ta2.js"),
                ),
                responses = mapOf(
                    "https://x.invalid/v0.ts" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/v1.ts" to ArrayDeque(listOf(Resp(good))),
                    // English seg0: vidara wire shape, deterministic.
                    "https://x.invalid/en0.js" to ArrayDeque(
                        listOf(Resp(good.copyOfRange(100, good.size), 206, "bytes 100-375/376")),
                    ),
                    "https://x.invalid/en1.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/en2.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/ta0.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/ta1.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/ta2.js" to ArrayDeque(listOf(Resp(good))),
                ),
            )
            val sink = MemorySink()
            val sidecars = mutableMapOf<String, MemorySink>()
            val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
                .download(
                    playlistUrl = "https://x.invalid/master.m3u8",
                    sink = sink,
                    resume = null,
                    band = "360p",
                    sidecarStem = "Title",
                    sidecarProvider = HlsSidecarSinkProvider { name, _ ->
                        MemorySink().also { sidecars[name] = it }
                    },
                ) {}
            val complete = outcome as HlsFileOutcome.Complete
            // Fallback language is the saved label, never English.
            assertEquals(listOf("ta"), complete.sidecars.map { it.language })
            assertEquals(
                listOf("Title.audio.ta.ts"),
                complete.sidecars.map { it.fileName },
            )
            assertEquals(good.size * 3, sidecars.values.single().bytes().size)
        }

    @Test
    fun `package mode corrupt audio segment falls back and deletes partial`() =
        runBlocking {
            val good = tsSegment()
            // English probe segments (0/mid/last of 5 = 0,2,4) clean;
            // segment 1 is a 1-byte hole the probe cannot see.
            val fetcher = FakeFetcher(
                texts = mapOf(
                    "https://x.invalid/master.m3u8" to masterWithAudio(),
                    "https://x.invalid/video.m3u8" to media("v0.ts"),
                    "https://x.invalid/en.m3u8" to media(
                        "en0.js", "en1.js", "en2.js", "en3.js", "en4.js",
                    ),
                    "https://x.invalid/ta.m3u8" to media("ta0.js", "ta1.js"),
                ),
                responses = mapOf(
                    "https://x.invalid/v0.ts" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/en0.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/en1.js" to ArrayDeque(
                        listOf(Resp(byteArrayOf(0x47), 206, "bytes 5-5/376")),
                    ),
                    "https://x.invalid/en2.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/en3.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/en4.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/ta0.js" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/ta1.js" to ArrayDeque(listOf(Resp(good))),
                ),
            )
            val packageSink = MemoryPackageSink()
            val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
                .download(
                    playlistUrl = "https://x.invalid/master.m3u8",
                    sink = MemorySink(),
                    resume = null,
                    band = "360p",
                    sidecarStem = "Title",
                    packageSink = packageSink,
                ) {}
            val complete = outcome as HlsFileOutcome.Complete
            assertEquals(listOf("ta"), complete.sidecars.map { it.language })
            val master = packageSink.readText(HLS_PACKAGE_MASTER)!!
            assertTrue(master.contains("ta") || master.contains("Tamil"))
            // No partial English rendition files remain referenced.
            assertFalse(master.contains("English"))
        }

    @Test
    fun `corrupt audio with no fallback fails honest before video bytes`() =
        runBlocking {
            val good = tsSegment()
            val master = """
                #EXTM3U
                #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="en.m3u8"
                #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO="aud"
                video.m3u8
            """.trimIndent()
            val fetcher = FakeFetcher(
                texts = mapOf(
                    "https://x.invalid/master.m3u8" to master,
                    "https://x.invalid/video.m3u8" to media("v0.ts"),
                    "https://x.invalid/en.m3u8" to media("en0.js"),
                ),
                responses = mapOf(
                    "https://x.invalid/v0.ts" to ArrayDeque(listOf(Resp(good))),
                    "https://x.invalid/en0.js" to ArrayDeque(
                        listOf(Resp(byteArrayOf(0x47), 206, "bytes 5-5/376")),
                    ),
                ),
            )
            val sink = MemorySink()
            val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
                .download(
                    playlistUrl = "https://x.invalid/master.m3u8",
                    sink = sink,
                    resume = null,
                    band = "360p",
                    sidecarStem = "Title",
                    sidecarProvider = HlsSidecarSinkProvider { _, _ -> MemorySink() },
                ) {}
            val failed = outcome as HlsFileOutcome.Failed
            assertTrue(failed.corrupt)
            assertEquals(0, sink.bytes().size)
        }
}
