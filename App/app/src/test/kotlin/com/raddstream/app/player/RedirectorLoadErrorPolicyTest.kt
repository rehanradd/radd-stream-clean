package com.raddstream.app.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Session 158 (S5): Media3 must never retry a final answer from our own
 * redirector. The player hands Media3 the redirector URL as its media
 * item, so the default load-error policy's retries re-press /api/v1/stream
 * — the S5 log shows the player pressing dead handles ~1/sec until the
 * server's per-minute bucket 429'd the session (239x404 + 136x429). A
 * 404/410 means the handle has no playable source, a 402 is the quality
 * gate's refusal (the failover machine's step-down), and a 429 is a
 * "wait", not a "retry now". These tests pin the terminal-status table
 * itself; the policy class that wraps it delegates everything else to
 * Media3's default, unchanged.
 */
class RedirectorLoadErrorPolicyTest {

    @Test
    fun `a 404 from the redirector never retries`() {
        assertEquals(C.TIME_UNSET, redirectorRetryDelayMs(404))
    }

    @Test
    fun `a 410 from the redirector never retries`() {
        assertEquals(C.TIME_UNSET, redirectorRetryDelayMs(410))
    }

    @Test
    fun `a 403 from the redirector never retries`() {
        assertEquals(C.TIME_UNSET, redirectorRetryDelayMs(403))
    }

    @Test
    fun `a 402 gate refusal never retries`() {
        assertEquals(C.TIME_UNSET, redirectorRetryDelayMs(402))
    }

    @Test
    fun `a 409 recipe mint required never retries the stream door`() {
        // Retrying /api/v1/stream can never mint; fail fast so the
        // remint/failover machine owns the next move.
        assertEquals(C.TIME_UNSET, redirectorRetryDelayMs(409))
        assertEquals(
            C.TIME_UNSET,
            terminalRedirectorDelayMs(409, "https://srv.example/api/v1/stream?id=9"),
        )
        // Upstream 409 keeps Media3 default handling.
        assertNull(terminalRedirectorDelayMs(409, "https://host.example/file.mp4"))
    }

    @Test
    fun `a 429 rate limit never retries`() {
        assertEquals(C.TIME_UNSET, redirectorRetryDelayMs(429))
    }

    @Test
    fun `a 500 defers to the default policy`() {
        assertNull(redirectorRetryDelayMs(500))
    }

    @Test
    fun `a 503 defers to the default policy`() {
        assertNull(redirectorRetryDelayMs(503))
    }

    @Test
    fun `upstream segment 404 retries and keeps fallback`() {
        assertNull(terminalRedirectorDelayMs(404, "https://host.example/seg-9.woff2"))
        assertNull(terminalRedirectorDelayMs(403, "https://host.example/index-f2-v1-a1.txt"))
    }

    @Test
    fun `own redirector 404 stays terminal`() {
        assertEquals(C.TIME_UNSET, terminalRedirectorDelayMs(404, "https://srv.example/api/v1/stream?id=9"))
    }

    @Test
    fun `no status defers to the default policy`() {
        assertNull(redirectorRetryDelayMs(null))
    }

    @Test fun `502 caps after 3 attempts`() {
        assertNull(serverErrorRetryDelayMs(502, 1))
        assertNull(serverErrorRetryDelayMs(502, 2))
        assertEquals(C.TIME_UNSET, serverErrorRetryDelayMs(502, 3))
        assertEquals(C.TIME_UNSET, serverErrorRetryDelayMs(503, 4))
        assertNull(serverErrorRetryDelayMs(404, 9))
    }
}
