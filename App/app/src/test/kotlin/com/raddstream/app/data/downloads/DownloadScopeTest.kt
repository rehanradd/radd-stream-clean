package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadScopeTest {
    @Test fun `episode label shown once`() {
        val scope = DownloadScope(season = 1, episode = 2, postId = 7, workRef = "w")
        assertEquals("S1 E2", scope.episodeLabel("Show", "720p"))
        assertNull(scope.episodeLabel("Show S1 E2", "720p"))
        assertNull(scope.episodeLabel("Show", "Season 1 Episode 2"))
        assertNull(DownloadScope(postId = 7).episodeLabel("Movie", "720p"))
    }

    @Test fun `backfill fills unknown but never crosses known identity`() {
        val existing = DownloadScope(season = 1, episode = 2, postId = 7)
        val merged = existing.backfilledWith(
            DownloadScope(season = 9, episode = 9, postId = 99, workRef = "work", workType = "series"),
        )
        assertEquals(1, merged.season)
        assertEquals(2, merged.episode)
        assertEquals(7, merged.postId)
        assertEquals("work", merged.workRef)
        assertEquals("series", merged.workType)
    }

    @Test fun `normalization clears blanks and negatives`() {
        val scope = DownloadScope(season = -1, episode = -2, workRef = " ", workType = "").normalized()
        assertEquals(0, scope.season)
        assertEquals(0, scope.episode)
        assertNull(scope.workRef)
        assertNull(scope.workType)
    }
}
