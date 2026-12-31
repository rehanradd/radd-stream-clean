package com.raddstream.app.ui.screens

import androidx.compose.ui.unit.dp
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.player.LoaderMintState
import com.raddstream.app.player.loaderLabel
import com.raddstream.app.viewmodel.DetailDownloadProgress
import com.raddstream.app.viewmodel.detailWaitingLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 28 Dec 2026 videst root prevention: owned/synthetic only. */
class VidestRootPrevention20261228Test {

    @Test fun correctedHeadersFillBrowserIdentityOnlyWhereMissing() {
        val filled = HttpHeaders.correctedMediaHeaders(
            mapOf("User-Agent" to "UA"),
            "https://cdn.example.com/v/movie.mp4?sig=x",
        )
        assertEquals("https://cdn.example.com/", filled["Referer"])
        assertEquals("https://cdn.example.com", filled["Origin"])
        assertEquals("video", filled["Sec-Fetch-Dest"])
        assertEquals("same-origin", filled["Sec-Fetch-Site"])
        assertEquals("UA", filled["User-Agent"])
        assertFalse(filled.keys.any { it.equals("Cookie", true) })

        val kept = HttpHeaders.correctedMediaHeaders(
            mapOf(
                "Referer" to "https://host.example.com/watch/1",
                "Origin" to "https://host.example.com",
            ),
            "https://cdn.example.com/v/movie.mp4",
        )
        assertEquals("https://host.example.com/watch/1", kept["Referer"])
        // host.example.com -> cdn.example.com share a registrable
        // domain: a browser sends same-site, not cross-site.
        assertEquals("same-site", kept["Sec-Fetch-Site"])
    }

    @Test fun correctedHeadersBeforeFirstProbeNotAfter403() {
        val src = File(
            "src/main/kotlin/com/raddstream/app/player/recipe/RecipeRunner.kt",
        ).readText()
        // Correction precedes the first probe; first mint and
        // re-mint both probe through the ordered identity
        // shapes (exact no-Sec-Fetch, Origin-only, UA-only),
        // never a post-403 corrected-identity retry.
        val firstCorrect = src.indexOf("correctedMediaHeaders")
        val firstProbe = src.indexOf("probeWithHeaderShapes(")
        assertTrue(firstCorrect in 0 until firstProbe)
        assertEquals(3, src.split("probeWithHeaderShapes(").size - 1)
        assertTrue(src.contains("probeHeaderShapes"))
        assertFalse(src.contains("retryProbe"))
    }

    @Test fun movieNeverEpisodeLabel() {
        assertNull(
            DownloadScope(season = 1, episode = 1, workType = "movie")
                .episodeLabel(forceShow = true),
        )
        assertEquals(
            "S1 E1",
            DownloadScope(season = 1, episode = 1, workType = "series")
                .episodeLabel(forceShow = true),
        )
    }

    @Test fun knobCentreEqualsFillEndAtZeroAndEnd() {
        // Inset track: fill starts at thumb/2, knob centre there at 0.
        assertEquals(0f, scrubberThumbOffset(200.dp, 0f, 12.dp).value, 0.01f)
        assertEquals(0f, scrubberFillWidth(200.dp, 0f, 12.dp).value, 0.01f)
        assertEquals(188f, scrubberThumbOffset(200.dp, 1f, 12.dp).value, 0.01f)
        assertEquals(188f, scrubberFillWidth(200.dp, 1f, 12.dp).value, 0.01f)
        // Drag maps through the same inset: left edge = 0, right = end.
        assertEquals(0L, scrubberDragTargetMs(6f, 6f, 200f, 60_000L, 0L, 6f))
        assertEquals(
            60_000L,
            scrubberDragTargetMs(194f, 6f, 200f, 60_000L, 0L, 6f),
        )
    }

    @Test fun loaderCompactKeepsBytesSpeedDropsElapsed() {
        val label = loaderLabel(
            "Buffering…", LoaderMintState.BUFFERING,
            elapsedMs = 12_000, bytes = 3_355_443,
            speedBps = 870_400, bufferedMs = 30_000,
            positionMs = 12_000, compact = true,
        )
        assertTrue(label.contains("MB"))
        assertTrue(label.contains("/s"))
        assertFalse(label.contains("12s"))
        assertFalse(label.contains("+18s"))
    }

    @Test fun waitingLabelNamesSlot() {
        fun progress(pos: Int?, deferred: Boolean = false) =
            DetailDownloadProgress(
                id = "1", handle = "h", label = "720p",
                state = DeviceDownloadState.QUEUED,
                progress = null, percent = null,
                bytesDownloaded = 0, bytesTotal = 0,
                failureReason = null, stalled = false,
                queuePosition = pos, isDeferred = deferred,
            )
        assertEquals("Waiting · next", detailWaitingLabel(progress(1)))
        assertEquals(
            "Waiting · number 3", detailWaitingLabel(progress(3)),
        )
        assertEquals(
            "Waiting for Wi-Fi · number 2",
            detailWaitingLabel(progress(2, deferred = true)),
        )
        assertEquals(
            "Waiting · slot busy", detailWaitingLabel(progress(null)),
        )
    }
}
