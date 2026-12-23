package com.raddstream.app.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Lane7b deterministic fuzz: malformed method/path/range/size/type never
 *  crashes, never emits negative length, never injects a header. */
class LanShareFuzzTest {
    @Test
    fun `seeded fuzz invariants hold`() {
        val rng = Random(42)
        val methods = listOf("GET", "HEAD", "POST", "", "get", "G ET", "\r\nGET", "DELETE")
        val paths = listOf("/tok1", "/tok1?token=s", "/../tok1", "/tok1/x", "/%2e%2e", "/", "", "/tok1#x", "/off", "/tok1?token=")
        val ranges = listOf<String?>(null, "bytes=0-", "bytes=-5", "bytes=99999999999999999999-", "bytes=5-3", "bytes=,", "bytes=0-999999999999999999", "bytes=-0", "bytes= 1 - 2 ", "items=0-1", "bytes=--1", "bytes=1-2-3")
        val sizes = listOf(5_000L, 0L, -5L, 1L, Long.MAX_VALUE)
        val types = listOf("video/mp4", "video/mp4\r\nX-Evil: 1", "", "video/mp4\nSet-Cookie: x")
        repeat(5_000) {
            val size = sizes[rng.nextInt(sizes.size)]
            val catalog = mapOf(
                "tok1" to ShareEntry("v.mkv", size, types[rng.nextInt(types.size)], enabled = true),
                "off" to ShareEntry("h.mkv", size, "video/mp4", enabled = false),
            )
            val range = ranges[rng.nextInt(ranges.size)]
            val r = LanShareProtocol.respond(
                method = methods[rng.nextInt(methods.size)],
                path = paths[rng.nextInt(paths.size)],
                headers = if (range == null) emptyMap() else mapOf("Range" to range),
                catalog = catalog,
                sessionToken = if (rng.nextBoolean()) "s" else "",
            )
            assertTrue("status ${r.status}", r.status in setOf(200, 206, 400, 403, 404, 405, 431))
            assertTrue("bodyLength ${r.bodyLength}", r.bodyLength >= 0)
            assertTrue("bodyStart ${r.bodyStart}", r.bodyStart >= 0)
            val cl = r.headers["Content-Length"]?.toLongOrNull()
            assertTrue("content-length $cl", cl != null && cl >= 0)
            for ((k, v) in r.headers) {
                assertTrue("crlf in $k", k.none { it == '\r' || it == '\n' })
                assertTrue("crlf in value of $k", v.none { it == '\r' || it == '\n' })
            }
            if (r.status == 206 && size > 0) {
                assertTrue(r.bodyStart < size)
                assertTrue(r.bodyStart + r.bodyLength <= size)
            }
        }
    }

    @Test
    fun `negative size and crlf type are made safe`() {
        val catalog = mapOf("tok1" to ShareEntry("v.mkv", -5L, "video/mp4\r\nX-Evil: 1"))
        val r = LanShareProtocol.respond("GET", "/tok1", emptyMap(), catalog)
        assertEquals(200, r.status)
        assertEquals("0", r.headers["Content-Length"])
        assertEquals(0L, r.bodyLength)
        assertEquals("application/octet-stream", r.headers["Content-Type"])
    }

    @Test
    fun `traversal and malformed request lines never serve`() {
        val catalog = mapOf("tok1" to ShareEntry("v.mkv", 100L, "video/mp4"))
        for (path in listOf("/../tok1", "/tok1/..", "//tok1", "/%2ftok1", "/tok1%00", "")) {
            val r = LanShareProtocol.respond("GET", path, emptyMap(), catalog)
            assertTrue("$path -> ${r.status}", r.status != 200 && r.status != 206)
        }
        assertNull(LanShareServer.tokenFromPath("/../tok1"))
        assertNull(LanShareServer.tokenFromPath("/"))
        assertEquals("tok1", LanShareServer.tokenFromPath("/tok1?token=s"))
    }
}
