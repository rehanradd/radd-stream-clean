package com.raddstream.app.data.cache

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Batch E: strict range proof, 416 parsing, byte caps, and
// token/bounded loopback proxies. No total is ever inferred
// from a chunk length, and wrong-range bytes are rejected
// before they can enter the ledger file.
class BatchERangeProxyTest {

    private fun client(
        code: Int,
        body: ByteArray,
        headers: Map<String, String> = emptyMap(),
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val builder = Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .body(body.toResponseBody("application/octet-stream".toMediaType()))
            headers.forEach { (name, value) -> builder.header(name, value) }
            builder.build()
        }
        .build()

    private fun fetch(
        client: OkHttpClient,
        start: Long,
        endExclusive: Long?,
        totalSize: Long?,
    ): Pair<RangeFetchResult, ByteArray> {
        val file = File.createTempFile("radd-range-", ".bin")
        try {
            val result = RandomAccessFile(file, "rw").use { raf ->
                runBlocking {
                    RangeByteFetcher(client).fetch(
                        "https://cdn.example/file", raf, start, endExclusive, totalSize,
                    )
                }
            }
            return result to file.readBytes()
        } finally {
            file.delete()
        }
    }

    @Test
    fun exact206WritesAndProvesTotal() {
        val payload = ByteArray(100) { it.toByte() }
        val (result, onDisk) = fetch(
            client(206, payload.copyOfRange(10, 20), mapOf("Content-Range" to "bytes 10-19/100")),
            start = 10, endExclusive = 20, totalSize = null,
        )
        val success = result as RangeFetchResult.Success
        assertEquals(10L, success.bytesWritten)
        assertTrue(success.rangeHonored)
        assertEquals(100L, success.totalSize)
        assertEquals(100, onDisk.size)
        assertEquals(10.toByte(), onDisk[10])
        assertEquals(19.toByte(), onDisk[19])
    }

    @Test
    fun wrongStartEndTotalOrMissingRangeRejectedBeforeWrite() {
        val chunk = ByteArray(10) { 7 }
        val cases = listOf(
            // Wrong start.
            mapOf("Content-Range" to "bytes 0-9/100"),
            // Wrong end (short window, not EOF).
            mapOf("Content-Range" to "bytes 10-15/100"),
            // Total disagrees with the known total.
            mapOf("Content-Range" to "bytes 10-19/999"),
            // Content-Length disagrees with the range length.
            mapOf("Content-Range" to "bytes 10-19/100", "Content-Length" to "9"),
            // No Content-Range at all on a 206.
            emptyMap(),
        )
        for (headers in cases) {
            val (result, onDisk) = fetch(
                client(206, chunk, headers),
                start = 10, endExclusive = 20, totalSize = 100,
            )
            assertTrue("$headers -> $result", result is RangeFetchResult.HttpError)
            assertTrue("no wrong-range byte written", onDisk.all { it == 0.toByte() })
        }
    }

    @Test
    fun eofTruncatedEndAcceptedChunkLengthNeverInfersTotal() {
        // Request ran past EOF: end at total-1 is exact proof.
        val (eof, _) = fetch(
            client(
                206, ByteArray(10),
                mapOf("Content-Range" to "bytes 90-99/100"),
            ),
            start = 90, endExclusive = 200, totalSize = null,
        )
        assertEquals(100L, (eof as RangeFetchResult.Success).totalSize)
        // Star total plus a chunk Content-Length: total stays
        // unknown, never the chunk size.
        val (star, _) = fetch(
            client(
                206, ByteArray(10),
                mapOf(
                    "Content-Range" to "bytes 10-19/*",
                    "Content-Length" to "10",
                ),
            ),
            start = 10, endExclusive = 20, totalSize = null,
        )
        assertNull((star as RangeFetchResult.Success).totalSize)
        assertNull(RangeByteFetcher.parseTotalFromContentLength("10", 0))
    }

    @Test
    fun bodyLongerThanProvenRangeIsCapped() {
        val (result, onDisk) = fetch(
            client(
                206, ByteArray(50) { 3 },
                mapOf("Content-Range" to "bytes 0-9/100"),
            ),
            start = 0, endExclusive = 10, totalSize = 100,
        )
        assertEquals(10L, (result as RangeFetchResult.Success).bytesWritten)
        assertEquals(100, onDisk.size)
        assertTrue(onDisk.copyOfRange(10, 100).all { it == 0.toByte() })
    }

    @Test
    fun range416ParsedAndOnlyPastEofSucceeds() {
        val (past, _) = fetch(
            client(416, ByteArray(0), mapOf("Content-Range" to "bytes */100")),
            start = 100, endExclusive = 200, totalSize = null,
        )
        val success = past as RangeFetchResult.Success
        assertEquals(0L, success.bytesWritten)
        assertEquals(100L, success.totalSize)
        // A 416 inside the file is a wrong answer.
        val (inside, _) = fetch(
            client(416, ByteArray(0), mapOf("Content-Range" to "bytes */100")),
            start = 10, endExclusive = 20, totalSize = null,
        )
        assertTrue(inside is RangeFetchResult.HttpError)
        // Unparseable 416 proves nothing.
        val (garbage, _) = fetch(
            client(416, ByteArray(0)),
            start = 100, endExclusive = 200, totalSize = null,
        )
        assertTrue(garbage is RangeFetchResult.HttpError)
        assertEquals(100L, RangeByteFetcher.parseUnsatisfiableTotal("bytes */100"))
        assertNull(RangeByteFetcher.parseUnsatisfiableTotal("bytes */*"))
    }

    @Test
    fun wholeFile200OnlyAtZeroAndCappedToRequest() {
        val payload = ByteArray(100) { it.toByte() }
        val (offset, _) = fetch(
            client(200, payload, mapOf("Content-Length" to "100")),
            start = 10, endExclusive = 20, totalSize = 100,
        )
        assertEquals(RangeFetchResult.NoRangeSupport, offset)
        val (capped, onDisk) = fetch(
            client(200, payload, mapOf("Content-Length" to "100")),
            start = 0, endExclusive = 10, totalSize = null,
        )
        val success = capped as RangeFetchResult.Success
        assertEquals(10L, success.bytesWritten)
        assertEquals(100L, success.totalSize)
        assertEquals(9.toByte(), onDisk[9])
        assertEquals(0.toByte(), onDisk[10])
    }

    @Test
    fun localProxyRequiresTokenAndBoundsHeaders() {
        val file = File.createTempFile("radd-proxy-", ".mp4")
        file.writeBytes(ByteArray(1000) { 1 })
        val proxy = LocalMediaProxy(
            file = file, prefixProvider = { file.length() },
            contentType = "video/mp4",
        )
        try {
            val noToken = proxy.baseHttpUrl.substringBefore('?')
            assertEquals(403, statusOf(noToken))
            assertEquals(403, statusOf("$noToken?t=wrong"))
            assertEquals(200, statusOf(proxy.baseHttpUrl))
            // An endless header line is refused, not buffered.
            val port = URL(proxy.baseHttpUrl).port
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 5_000
                val target = URL(proxy.baseHttpUrl).file
                socket.getOutputStream().write(
                    "GET $target HTTP/1.1\r\nX-Big: ".toByteArray(),
                )
                socket.getOutputStream().write(ByteArray(16 * 1024) { 'a'.code.toByte() })
                socket.getOutputStream().write("\r\n\r\n".toByteArray())
                socket.getOutputStream().flush()
                val statusLine = socket.getInputStream().bufferedReader().readLine()
                assertTrue(statusLine, statusLine.contains("431"))
            }
        } finally {
            proxy.close()
            file.delete()
        }
    }

    @Test
    fun megaProxyRequiresToken() {
        val plain = ByteArray(4096) { (it % 251).toByte() }
        // Container magic so verify-shaped reads would pass;
        // here only the token gate is under test.
        plain[4] = 'f'.code.toByte()
        plain[5] = 't'.code.toByte()
        plain[6] = 'y'.code.toByte()
        plain[7] = 'p'.code.toByte()
        val key = MegaCrypto.MergedKey(
            aesKey = ByteArray(16),
            iv = ByteArray(8),
            macKey = ByteArray(16),
        )
        val proxy = MegaDecryptProxy(
            gUrl = "https://mega.example/file",
            key = key,
            size = plain.size.toLong(),
            contentType = "video/mp4",
            fetcher = MegaDecryptProxy.MegaCiphertextFetcher { start, end ->
                // Zero key and IV: ciphertext equals the CTR
                // keystream XOR; serve plain XOR keystream by
                // encrypting with the same counter the proxy
                // decrypts with.
                val slice = plain.copyOfRange(start.toInt(), (end + 1).toInt())
                MegaCrypto.decryptCtr(
                    slice, key.aesKey,
                    MegaCrypto.counterFor(key.iv, start / 16),
                )
            },
        )
        try {
            assertEquals(403, statusOf(proxy.baseHttpUrl.substringBefore('?')))
            assertEquals(200, statusOf(proxy.baseHttpUrl))
        } finally {
            proxy.close()
        }
    }

    @Test
    fun cancelJoinsDriveBeforeDeletingFilesOrRow() {
        // Source-order pin: both cancel paths join the drive
        // before any delete, so wind-down cannot recreate the
        // file or re-save the row after removal.
        val coordinator = File(
            "src/main/kotlin/com/raddstream/app/data/cache/CacheCoordinator.kt",
        ).readText()
        val cancelTask = coordinator.substringAfter("suspend fun cancelTask(taskId")
        assertTrue(cancelTask.indexOf("drive.join()") in 0 until
            cancelTask.indexOf("deleteOnDisk"))
        val service = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/DownloadService.kt",
        ).readText()
        val cancel = service.substringAfter("ACTION_CANCEL ->")
        assertTrue(cancel.indexOf("drive.join()") in 0 until
            cancel.indexOf("deleteOutput"))
        assertTrue(cancel.indexOf("bumpDriveGeneration") in 0 until
            cancel.indexOf("drive.join()"))
    }

    private fun statusOf(url: String): Int {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            val status = connection.responseCode
            runCatching {
                (if (status >= 400) connection.errorStream else connection.inputStream)
                    ?.use { it.readBytes() }
            }
            return status
        } finally {
            connection.disconnect()
        }
    }
}
