package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeekProxyUrlTest {
    @Test fun appendsSeekFlagToOurRoute() {
        assertEquals(
            "https://x.example/api/v1/stream?id=abc&seek=1",
            seekProxyUrl("https://x.example/api/v1/stream?id=abc"),
        )
    }

    @Test fun idempotent() {
        val url = "https://x.example/api/v1/stream?id=abc&seek=1"
        assertEquals(url, seekProxyUrl(url))
    }

    @Test fun refusesForeignAndBlank() {
        assertNull(seekProxyUrl("https://cdn.example/file.mkv"))
        assertNull(seekProxyUrl(""))
        assertNull(seekProxyUrl(null))
    }
}
