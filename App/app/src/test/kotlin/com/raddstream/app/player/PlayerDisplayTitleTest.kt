package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerDisplayTitleTest {
    @Test fun episodeNamesSeasonAndEpisode() {
        assertEquals("The Ramparts of Ice · S1 E1", playerDisplayTitle("The Ramparts of Ice", 1, 1))
        assertEquals("Show · S2 E12", playerDisplayTitle("Show", 2, 12))
    }
    @Test fun movieTitleOnly() {
        assertEquals("Avengers Endgame", playerDisplayTitle("Avengers Endgame", 0, 0))
    }
    @Test fun alreadyTaggedNotDoubled() {
        assertEquals("Show S01E03 Added", playerDisplayTitle("Show S01E03 Added", 1, 3))
    }
    @Test fun blankNull() { assertNull(playerDisplayTitle(" ", 1, 1)) }
}
