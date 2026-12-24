package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM tests for the subtitle-language preference — the chip row on Settings that used to be
 * a decoration. The three outcomes are the whole contract, so all three are covered here:
 * the name the viewer typed reaching a track whose atom spells it differently, no match
 * leaving the player's own choice untouched, and `Off` actually meaning off instead of
 * quietly doing nothing. The name-to-tag matching itself is [AudioTrackMatcher]'s, tested in
 * its own suite; these rows prove the subtitle path goes through it rather than around it.
 */
class SubtitleTrackPolicyTest {

    private fun textTrack(
        id: String,
        language: String? = null,
        label: String? = null,
        selected: Boolean = false,
        supported: Boolean = true,
    ) = AudioTrackRow(id = id, language = language, label = label, selected = selected, supported = supported)

    private val dualSubtitles = listOf(
        textTrack("g0-t0", language = "en", label = "English"),
        textTrack("g0-t1", language = "hin", label = "Hindi"),
    )

    // ── a preference that matches ───────────────────────────────────────────────

    @Test
    fun `a name typed on the chip row finds the track whose atom spells it as a code`() {
        // The viewer words "Hindi"; whoever muxed the file wrote "hin", "hi" or both.
        assertEquals(SubtitleTrackDecision.Select("g0-t1"), SubtitleTrackPolicy.decide(dualSubtitles, "Hindi"))
        assertEquals(SubtitleTrackDecision.Select("g0-t1"), SubtitleTrackPolicy.decide(dualSubtitles, "hi"))
        assertEquals(SubtitleTrackDecision.Select("g0-t1"), SubtitleTrackPolicy.decide(dualSubtitles, "hin"))
        assertEquals(SubtitleTrackDecision.Select("g0-t0"), SubtitleTrackPolicy.decide(dualSubtitles, "English"))
        // Case and stray spaces are the viewer's, not the policy's problem.
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(dualSubtitles, "  hindi "),
        )
    }

    @Test
    fun `a subtitle track whose only clue is a human label still counts`() {
        // Fansub packs declare no language at all; the label is the whole record.
        val labelOnly = listOf(
            textTrack("g0-t0", label = "Comments"),
            textTrack("g1-t0", label = "English [CC]"),
        )
        assertEquals(SubtitleTrackDecision.Select("g1-t0"), SubtitleTrackPolicy.decide(labelOnly, "English"))
    }

    @Test
    fun `a preference already selected still selects to enable the renderer`() {
        // Batch8 (3621 Ramparts): selected is not rendering when an
        // earlier Off/overlay pick disabled the text renderer.
        val already = listOf(
            textTrack("g0-t0", language = "eng"),
            textTrack("g0-t1", language = "hin", selected = true),
        )
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(already, "Hindi"),
        )
    }

    // ── a preference that does not match ────────────────────────────────────────

    @Test
    fun `an unmatched preference leaves the default alone`() {
        assertEquals(SubtitleTrackDecision.LeaveAlone, SubtitleTrackPolicy.decide(dualSubtitles, "Tamil"))
        assertEquals(SubtitleTrackDecision.LeaveAlone, SubtitleTrackPolicy.decide(dualSubtitles, "Telugu"))
        assertEquals(SubtitleTrackDecision.LeaveAlone, SubtitleTrackPolicy.decide(emptyList(), "English"))
    }

    @Test
    fun `english wins over ak-twi even when text support flag is false`() {
        val rows = listOf(
            textTrack("g0-t0", language = "en", label = "English", supported = false),
            textTrack("g0-t1", language = "ak-twi", label = "ak-twi", selected = true),
        )
        assertEquals(SubtitleTrackDecision.Select("g0-t0"), SubtitleTrackPolicy.decide(rows, "English"))
    }

    @Test
    fun `supported english wins over unsupported english`() {
        val rows = listOf(
            textTrack("g0-t0", language = "en", label = "English", supported = false),
            textTrack("g0-t1", language = "en", label = "English", supported = true),
        )
        assertEquals(SubtitleTrackDecision.Select("g0-t1"), SubtitleTrackPolicy.decide(rows, "English"))
    }

    @Test
    fun `player default leaves the players own subtitle pick alone`() {
        // Explicit "Player default" is not Off and not a language:
        // a selected known-language track stays rendering.
        val selected = listOf(
            textTrack("g0-t0", language = "en", label = "English", selected = true),
            textTrack("g0-t1", language = "hin", label = "Hindi"),
        )
        assertEquals(
            SubtitleTrackDecision.LeaveAlone,
            SubtitleTrackPolicy.decide(selected, "Player default"),
        )
        assertEquals(
            SubtitleTrackDecision.LeaveAlone,
            SubtitleTrackPolicy.decide(selected, " player default "),
        )
    }

    // ── off is a wish, not an absence ───────────────────────────────────────────

    @Test
    fun `off turns text tracks off instead of doing nothing`() {
        // The Settings row stores nothing for "Off", so null IS the off signal — and the
        // literal is honoured too, because this function does not assume which caller
        // spelled it which way.
        assertEquals(SubtitleTrackDecision.TurnOff, SubtitleTrackPolicy.decide(dualSubtitles, null))
        assertEquals(SubtitleTrackDecision.TurnOff, SubtitleTrackPolicy.decide(dualSubtitles, "Off"))
        assertEquals(SubtitleTrackDecision.TurnOff, SubtitleTrackPolicy.decide(dualSubtitles, "off"))
        assertEquals(SubtitleTrackDecision.TurnOff, SubtitleTrackPolicy.decide(dualSubtitles, "   "))
        // Off with no tracks is still off: the file simply has nothing for it to act on.
        assertEquals(SubtitleTrackDecision.TurnOff, SubtitleTrackPolicy.decide(emptyList(), null))
    }

    @Test
    fun `selector rows put English first then Urdu Hindi Punjabi unknown last`() {
        // MovieBox Chinese-drama sheet: English top, highlighted.
        val rows = listOf(
            textTrack("1", language = "zho", label = "Chinese"),
            textTrack("2", language = null, label = "Subtitle 2"),
            textTrack("3", language = "hin", label = "Hindi"),
            textTrack("4", language = "en", label = "English"),
            textTrack("5", language = "urd", label = "Urdu"),
            textTrack("6", language = "ara", label = "Arabic"),
        )
        assertEquals(
            listOf("English", "Urdu", "Hindi", "Arabic", "Chinese", "Subtitle 2"),
            orderSubtitleRows(rows, { it.language }, { it.label ?: "" }).map { it.label },
        )
    }
}
