package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mockup Detail: episode boxes read 1, 2, ... 12 under Season. */
class EpisodeQuickChipsTest {
    @Test fun chipLabelsPlainNumber() {
        assertEquals("1", episodeChipLabel(1))
        assertEquals("9", episodeChipLabel(9))
        assertEquals("12", episodeChipLabel(12))
        assertEquals("100", episodeChipLabel(100))
    }

    @Test fun chipNumbersUniqueSortedPositive() {
        // A duplicated / out-of-order guide row paints one box per
        // episode, in order, never a duplicate LazyRow key.
        assertEquals(
            listOf(1, 2, 3, 8, 9),
            episodeChipNumbers(listOf(3, 1, 2, 2, 9, 8, 0, -1)),
        )
        assertEquals(emptyList<Int>(), episodeChipNumbers(emptyList()))
    }

    @Test fun chipSelectedOnlyNextEpisodeOfShownSeason() {
        assertTrue(episodeChipSelected(8, 8))
        assertFalse(episodeChipSelected(1, 8))
        // No next episode in this season: episode 1 is not guessed
        // as selected in every season.
        assertFalse(episodeChipSelected(1, null))
    }

    @Test fun storylineSlotIsPerTitle() {
        assertEquals(
            "detail-synopsis-42-work-7",
            detailStorylineItemKey(42, "work-7"),
        )
        assertTrue(
            detailStorylineItemKey(42, "work-7") !=
                detailStorylineItemKey(43, "work-8"),
        )
    }
}
