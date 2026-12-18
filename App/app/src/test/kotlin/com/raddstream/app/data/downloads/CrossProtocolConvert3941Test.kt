package com.raddstream.app.data.downloads

import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3941 flaw 2 (row half): converting a download row to the other
 * protocol keeps scope/band/handle/plan, drops the dead copy's
 * frozen total for the fallback copy's own size, and refuses when
 * bytes moved or the viewer paused the row.
 */
class CrossProtocolConvert3941Test {

    private fun entity(
        hlsFile: Boolean = false,
        bytesDownloaded: Long = 0L,
        state: DeviceDownloadState = DeviceDownloadState.QUEUED,
    ) = DeviceDownloadEntity(
        id = "row-1",
        handle = "handle-1",
        url = "https://files.example.invalid/dead.mp4",
        title = "Colombiana",
        band = "720p",
        hlsFile = hlsFile,
        bytesDownloaded = bytesDownloaded,
        bytesTotal = 1_200_000_000L,
        totalFrozen = true,
        state = state,
        localUri = "content://media/pending",
        sidecarFileNames = listOf("Colombiana.en.vtt"),
        sidecarUris = listOf("file:///old.vtt"),
        season = 1,
        episode = 2,
    )

    @Test
    fun `progressive to hls replaces frozen total with approx estimate`() {
        val converted = convertedDownloadEntity(
            entity(),
            RecipePlan.CrossProtocolFallback(
                protocol = "hls",
                sizeBytes = 800_000_000L,
                sizeApprox = true,
                sizeExact = false,
                hostName = "vidrift",
            ),
        )
        assertTrue(converted?.hlsFile == true)
        assertEquals(800_000_000L, converted?.bytesTotal)
        assertTrue(converted?.totalApprox == true)
        assertFalse(converted?.totalFrozen == true)
        assertEquals("recipe://handle-1", converted?.url)
        assertNull(converted?.localUri)
        assertTrue(converted?.sidecarUris?.isEmpty() == true)
        // Same scope/band: only the shape changed.
        assertEquals("720p", converted?.band)
        assertEquals(1, converted?.season)
        assertEquals(2, converted?.episode)
        assertEquals(DeviceDownloadState.QUEUED, converted?.state)
    }

    @Test
    fun `hls to progressive exact size freezes`() {
        val converted = convertedDownloadEntity(
            entity(hlsFile = true),
            RecipePlan.CrossProtocolFallback(
                protocol = "progressive",
                sizeBytes = 900_000_000L,
                sizeApprox = false,
                sizeExact = true,
            ),
        )
        assertFalse(converted?.hlsFile == true)
        assertEquals(900_000_000L, converted?.bytesTotal)
        assertTrue(converted?.totalFrozen == true)
        assertFalse(converted?.totalApprox == true)
    }

    @Test
    fun `unknown fallback size is zero never old frozen total`() {
        val converted = convertedDownloadEntity(
            entity(),
            RecipePlan.CrossProtocolFallback(
                protocol = "hls", sizeBytes = 0L,
                sizeApprox = true, sizeExact = false,
            ),
        )
        assertEquals(0L, converted?.bytesTotal)
        assertFalse(converted?.totalApprox == true)
        assertFalse(converted?.totalFrozen == true)
    }

    @Test
    fun `many bytes paused or same protocol refuse conversion, low bytes convert`() {
        val toHls = RecipePlan.CrossProtocolFallback(
            protocol = "hls", sizeBytes = 1L, sizeApprox = true, sizeExact = false,
        )
        assertTrue(convertedDownloadEntity(entity(bytesDownloaded = 5L), toHls) != null)
        assertNull(convertedDownloadEntity(entity(bytesDownloaded = 17L * 1024 * 1024), toHls))
        assertNull(
            convertedDownloadEntity(
                entity(state = DeviceDownloadState.PAUSED), toHls,
            ),
        )
        assertNull(convertedDownloadEntity(entity(hlsFile = true), toHls))
        assertNull(
            convertedDownloadEntity(
                entity(state = DeviceDownloadState.READY), toHls,
            ),
        )
    }
}
