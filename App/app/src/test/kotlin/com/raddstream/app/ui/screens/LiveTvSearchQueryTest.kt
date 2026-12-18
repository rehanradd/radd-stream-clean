package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.LiveTvChannel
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
}
