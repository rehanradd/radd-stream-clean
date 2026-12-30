package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.EpisodeGuideEntry
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.PostDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fullscreen episodes list-all (30 Dec 2026): v1 guide is per-episode rows. */
class SeasonPlaylist20261230Test {

    @Test
    fun `v1 per-episode guide rows list every episode`() {
        val detail = PostDetail(
            id = 1, title = "Durarara",
            episodeGuideRows = listOf(
                EpisodeGuideEntry(season = 1, episode = 1),
                EpisodeGuideEntry(season = 1, episode = 2),
                EpisodeGuideEntry(season = 1, episode = 3),
                EpisodeGuideEntry(season = 2, episode = 1),
            ),
        )
        assertEquals(listOf(1, 2, 3), seasonEpisodesFrom(detail, 1))
    }

    @Test
    fun `absolute numbering and option groups union`() {
        val detail = PostDetail(
            id = 1, title = "Naruto",
            episodeGuideRows = listOf(
                EpisodeGuideEntry(season = 2, episode = 53),
                EpisodeGuideEntry(season = 2, episode = 54),
            ),
            optionGroups = listOf(OptionGroup(season = "2", episode = "55")),
        )
        assertEquals(listOf(53, 54, 55), seasonEpisodesFrom(detail, 2))
    }

    @Test
    fun `v2 totals fill when nothing enumerates`() {
        val detail = PostDetail(
            id = 1, title = "Show",
            episodeGuideRows = listOf(EpisodeGuideEntry(season = 1, episodeCount = 4)),
        )
        assertEquals(listOf(1, 2, 3, 4), seasonEpisodesFrom(detail, 1))
        assertEquals(emptyList<Int>(), seasonEpisodesFrom(detail, 0))
    }

    @Test
    fun `episode switch keeps playing language`() {
        assertTrue(episodeAudioMatches("Hindi", listOf("Hindi", "Japanese")))
        assertTrue(episodeAudioMatches("Hindi", listOf("Urdu")))
        assertTrue(episodeAudioMatches("Hindi", emptyList()))
        assertTrue(episodeAudioMatches(null, listOf("Japanese")))
        assertFalse(episodeAudioMatches("Hindi", listOf("Japanese")))
    }
}
