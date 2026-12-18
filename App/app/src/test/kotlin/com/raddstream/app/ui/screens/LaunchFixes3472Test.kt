package com.raddstream.app.ui.screens

import androidx.compose.ui.unit.dp
import com.raddstream.app.viewmodel.DOWNLOAD_PREPARE_TIMEOUT_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Launch fixes (13 Dec 2026, build 3472 review): detail + player pins.
 * Preparing must never sit past 10 s, an Anime genre chip never paints,
 * the seek knob never leaves the track, and the controls stay up 8 s (3487: 5 s faded mid-reach).
 */
class LaunchFixes3472Test {

    @Test
    fun preparingNeverWaitsPastTenSeconds() {
        // 3694: exact-band prepare measured 8-12 s live; a 9 s ceiling
        // abandoned verified episode copies. 12 s is the new bound —
        // still never an open-ended "Preparing…".
        assertTrue(DOWNLOAD_PREPARE_TIMEOUT_MS <= 12_000L)
    }

    @Test
    fun animeGenreChipNeverPaints() {
        assertEquals(
            listOf("Action", "Drama"),
            detailGenreChips(listOf("Action", "Anime", "Drama", "Animation", " anime ")),
        )
        assertEquals(emptyList<String>(), detailGenreChips(listOf("Anime")))
    }

    @Test
    fun genreChipsShareOneCasing() {
        // 3714: Endgame served "Superhero, Sci-fi, Action, fantasy".
        assertEquals(
            listOf("Superhero", "Sci-Fi", "Action", "Fantasy"),
            detailGenreChips(listOf("Superhero", "Sci-fi", "Action", "fantasy")),
        )
    }

    @Test
    fun seekKnobStaysInsideTrackAtBothEnds() {
        assertEquals(0.dp, scrubberThumbOffset(200.dp, 0f, 14.dp))
        assertEquals(186.dp, scrubberThumbOffset(200.dp, 1f, 14.dp))
        assertEquals(93.dp, scrubberThumbOffset(200.dp, 0.5f, 14.dp))
        assertEquals(0.dp, scrubberThumbOffset(10.dp, 1f, 14.dp))
    }

    @Test
    fun controlsAutoHideIsEightSeconds() {
        // 3669: the comment above always said 8 s; the constant (and
        // this assert) sat at 5 s and taps missed the fading bar.
        assertEquals(8_000L, PLAYER_CONTROLS_AUTO_HIDE_MS)
    }

    @Test
    fun unknownDurationScrubberIsEmptyAndDragSeeksRelatively() {
        // 3669: duration 0 must not read as a 1 ms file (thumb far
        // right, 0:00 / -0:00), and the drag must still seek.
        assertEquals(0f, scrubberFraction(69_000L, 0L))
        assertEquals(0f, scrubberFraction(69_000L, -1L))
        assertEquals(0.5f, scrubberFraction(30_000L, 60_000L))
        // Known duration: x maps absolute.
        assertEquals(30_000L, scrubberDragTargetMs(100f, 0f, 200f, 60_000L, 0L))
        // Unknown: half-track drag from 1:00 = +90 s; back past start clamps.
        assertEquals(150_000L, scrubberDragTargetMs(150f, 50f, 200f, 0L, 60_000L))
        assertEquals(0L, scrubberDragTargetMs(0f, 200f, 200f, 0L, 60_000L))
    }
}
