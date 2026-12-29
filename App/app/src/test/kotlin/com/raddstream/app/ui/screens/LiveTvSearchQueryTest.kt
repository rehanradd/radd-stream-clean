package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.Post
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** b3718: "live" search must surface the Live TV door. */
class LiveTvSearchQueryTest {
    @Test
    fun liveQueriesMatch() {
        assertTrue(isLiveTvSearchQuery("live"))
        assertTrue(isLiveTvSearchQuery("Live TV"))
        assertTrue(isLiveTvSearchQuery("live channels"))
        assertTrue(isLiveTvSearchQuery("tv"))
        assertTrue(isLiveTvSearchQuery("  channels "))
    }

    @Test
    fun titleQueriesDoNotMatch() {
        assertFalse(isLiveTvSearchQuery(""))
        assertFalse(isLiveTvSearchQuery("alive"))
        assertFalse(isLiveTvSearchQuery("one piece"))
        assertFalse(isLiveTvSearchQuery("tv show"))
    }

    @Test
    fun channelNameMatchesGlobalSearch() {
        val channels = listOf(
            LiveTvChannel(id = 1, name = "Dunya News", category = "News", country = "PK", language = "Urdu", logoUrl = "", streamId = "s1"),
            LiveTvChannel(id = 2, name = "Geo News", category = "News", country = "PK", language = "Urdu", logoUrl = "", streamId = "s2"),
        )
        assertEquals(listOf("s1"), liveChannelMatches("dunya", channels).map { it.streamId })
        assertEquals(emptyList<String>(), liveChannelMatches("live", channels).map { it.streamId })
    }

    @Test
    fun duplicateStreamChannelsPaintOnceAndNeverEatCapSlots() {
        fun ch(id: Int, stream: String) = LiveTvChannel(
            id = id, name = "News $id", category = "News", country = "PK",
            language = "Urdu", logoUrl = "", streamId = stream,
        )
        val channels = listOf(
            ch(1, "s1"), ch(2, "s1"), ch(3, "s2"), ch(4, "s3"),
            ch(5, "s4"), ch(6, "s5"), ch(7, "s6"),
        )
        assertEquals(
            listOf("s1", "s2", "s3", "s4", "s5"),
            liveChannelMatches("news", channels).map { it.streamId },
        )
    }

    @Test
    fun searchResultCellKeyNeverCollidesOnSentinelPostId() {
        // v2 rows share post id 0; distinct works must key apart or
        // the results lazy list throws on duplicate keys.
        val a = Post(id = 0, title = "Alpha", workId = 11L)
        val b = Post(id = 0, title = "Beta", workId = 22L)
        assertNotEquals(searchResultCellKey("movie", a), searchResultCellKey("movie", b))
        assertEquals(searchResultCellKey("movie", a), searchResultCellKey("movie", a.copy()))
    }
}
