package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.Resolution
import com.raddstream.app.network.models.VerifiedDownloadQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3956 UI flaws: 480 download, search Series filter. */
class Fix3956UiTest {

    @Test
    fun `480 pick keeps verified 540 and sd copies, 360 is its own category`() {
        val qualities = listOf(
            VerifiedDownloadQuality("540p", "a.mkv", "t1", 100L),
            VerifiedDownloadQuality("360p", "b.mkv", "t2", 100L),
            VerifiedDownloadQuality("sd", "c.mkv", "t3", 100L),
            VerifiedDownloadQuality("720p", "d.mkv", "t4", 100L),
            VerifiedDownloadQuality("692p", "e.mkv", "t5", 100L),
        )
        assertEquals(
            listOf("540p", "sd"),
            filterPreparedQualitiesForBand(qualities, "480p").map { it.quality },
        )
        assertEquals(
            listOf("720p", "692p"),
            filterPreparedQualitiesForBand(qualities, "720p").map { it.quality },
        )
        assertEquals(qualities, filterPreparedQualitiesForBand(qualities, "auto"))
    }

    @Test
    fun `480 or lower print matches 480 pick`() {
        assertTrue(resolutionMatchesBand(Resolution.R480_OR_LOWER, Resolution.R480))
        assertTrue(resolutionMatchesBand(Resolution.R480, Resolution.R480_OR_LOWER))
        assertFalse(resolutionMatchesBand(Resolution.R720, Resolution.R480))
    }

    @Test
    fun `series filter excludes movies and anime`() {
        val rows = listOf(
            Post(id = 1, title = "Show", contentType = "series"),
            Post(id = 2, title = "Film", contentType = "movie"),
            Post(id = 3, title = "Anime Show", contentType = "series", isAnimated = true),
            Post(id = 4, title = "Season", contentType = "complete_season"),
            Post(id = 5, title = "Anime Film", contentType = "movie", isAnimated = true),
        )
        assertEquals(
            listOf(1, 4),
            filterSearchFilters(rows, SearchFilters(type = "series")).map { it.id },
        )
        assertEquals(
            listOf(2),
            filterSearchFilters(rows, SearchFilters(type = "movie")).map { it.id },
        )
    }
}
