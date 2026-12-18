package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeHlsSampleTest {
    @Test fun `master txt minted playlist is hls`() {
        assertTrue(directVideoIsHls("https://host.example/hls/master.txt?token=x"))
        assertEquals("hls", directVideoProtocol("https://host.example/master.txt", null))
        assertEquals("application/vnd.apple.mpegurl", directVideoMime("https://host.example/master.txt"))
    }
    @Test fun `server protocol wins over suffix`() {
        assertEquals("hls", directVideoProtocol("https://host.example/file.bin", "hls"))
        assertEquals("progressive", directVideoProtocol("https://host.example/master.txt", "progressive"))
        assertFalse(directVideoIsHls("https://host.example/movie.mp4"))
    }
    @Test fun `unknown tracks inventory stays unknown`() {
        assertEquals(
            PlayerAuditPolicy.TrackInventory.UNKNOWN,
            PlayerAuditPolicy.trackInventory(known = false, count = 0),
        )
    }
}
