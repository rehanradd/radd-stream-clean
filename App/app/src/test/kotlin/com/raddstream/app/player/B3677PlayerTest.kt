package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3677 player flaws: subtitle truth, duration, seat, Prev. */
class B3677PlayerTest {

    @Test
    fun `english default does not leave hindi subtitle rendering`() {
        val hindiOnly = listOf(
            AudioTrackRow("g0-t0", language = "hin", label = "Hindi", selected = true),
        )
        assertEquals(
            SubtitleTrackDecision.TurnOff,
            SubtitleTrackPolicy.decide(hindiOnly, "English"),
        )
        // English present wins even if Hindi was default-selected.
        val both = hindiOnly + AudioTrackRow("g0-t1", language = "eng", label = "English")
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(both, "English"),
        )
        // Untagged selected track may be English: leave it.
        val untagged = listOf(AudioTrackRow("g0-t0", language = "und", selected = true))
        assertEquals(
            SubtitleTrackDecision.LeaveAlone,
            SubtitleTrackPolicy.decide(untagged, "English"),
        )
        // Nothing selected, nothing matched: nothing rendering to stop.
        assertEquals(
            SubtitleTrackDecision.LeaveAlone,
            SubtitleTrackPolicy.decide(
                listOf(AudioTrackRow("g0-t0", language = "hin")), "English",
            ),
        )
    }

    @Test
    fun `label language wins over shared or contradictory tag`() {
        // Deep audit 29 Dec: muxers stamp every dub "en"; the
        // label is the sound the viewer actually hears.
        assertEquals("Hindi", AudioTrackMatcher.displayAudioName("eng", "Hindi"))
        assertEquals("English", AudioTrackMatcher.displayAudioName("hin", "English"))
    }

    @Test
    fun `vod hls without endlist is not live and duration resolves`() {
        assertFalse(PlayerAuditPolicy.isLivePlayback(stagedLive = false, mediaLive = true, hasBundle = true))
        assertTrue(PlayerAuditPolicy.isLivePlayback(stagedLive = true, mediaLive = false, hasBundle = true))
        assertTrue(PlayerAuditPolicy.isLivePlayback(stagedLive = false, mediaLive = true, hasBundle = false))
        // Window shorter than content: fuller duration wins.
        assertEquals(5_400_000L, PlayerAuditPolicy.resolveDurationMs(false, 600_000L, 5_400_000L, 0L))
        assertEquals(0L, PlayerAuditPolicy.resolveDurationMs(true, 600_000L, 5_400_000L, 9L))
        assertEquals(123L, PlayerAuditPolicy.resolveDurationMs(false, -1L, 0L, 123L))
    }

    @Test
    fun `subtitle seat is lower safe zone above seekbar`() {
        // Landscape 360dp, default fraction: 72dp clearance, not ~142dp.
        // 3745 offset above clearance: default sits just above timeline.
        assertEquals(83.52f, PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.08f, 0f), 0.01f)
        assertEquals(101.12f, PlayerAuditPolicy.subtitleOverlayBottomDp(800f, 0.08f, 0f), 0.01f)
        // Viewer drags higher: fraction honoured, slider never dead.
        assertEquals(129.6f, PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0.4f, 0f), 0.01f)
        assertEquals(72f, PlayerAuditPolicy.subtitleOverlayBottomDp(360f, 0f, 0f), 0.01f)
        assertEquals(0.08f, SubtitleUiSettings().bottomFraction, 0f)
    }

    @Test
    fun `prev resolves from ui or scope when bundle target is zero`() {
        assertEquals(1 to 1, PlayerAuditPolicy.previousEpisodeTarget(0, 0, 1, 2, 0, 0))
        assertEquals(2 to 4, PlayerAuditPolicy.previousEpisodeTarget(0, 0, 0, 0, 2, 5))
        assertEquals(1 to 1, PlayerAuditPolicy.previousEpisodeTarget(1, 2, 1, 2, 1, 2))
        assertNull(PlayerAuditPolicy.previousEpisodeTarget(1, 1, 1, 1, 1, 1))
        assertNull(PlayerAuditPolicy.previousEpisodeTarget(0, 0, 0, 0, 0, 0))
    }
}
