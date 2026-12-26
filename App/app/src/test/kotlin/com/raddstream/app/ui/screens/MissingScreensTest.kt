package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Missing pages built (26 Dec 2026): Ranking, Collections and Network
 * are proper pages with real doors only. These pins keep every door
 * pointing at a real Browse type/sort the server already answers, and
 * keep duplicate doors out.
 */
class MissingScreensTest {

    @Test
    fun rankingDoorsAreRealAndUnique() {
        assertEquals(
            listOf("Most copies", "Most copies \u00b7 Movies", "Most copies \u00b7 Series", "Most copies \u00b7 Anime", "Highest rating"),
            rankingDoors.map { it.first },
        )
        assertEquals(rankingDoors.size, rankingDoors.distinct().size)
        assertTrue(rankingDoors.all { it.third in setOf("trending", "rating") })
        assertTrue(rankingDoors.all { it.second in setOf(null, "movie", "series", "anime") })
    }

    @Test
    fun rankingEveryDoorHasHonestDetailAndOwnIcon() {
        // Retired-label maps painted blank details + one fallback icon.
        rankingDoors.forEach { (label, _, _) ->
            assertTrue("$label detail blank", rankingDetails[label].orEmpty().isNotBlank())
            assertTrue("$label icon missing", rankingIcons.containsKey(label))
        }
        assertEquals(rankingDoors.size, rankingIcons.values.distinct().size)
    }

    @Test
    fun collectionDoorsAreRealAndUnique() {
        assertEquals(
            listOf("Complete Seasons", "Ongoing Seasons", "Movies", "Series", "Anime"),
            collectionDoors.map { it.first },
        )
        assertEquals(collectionDoors.size, collectionDoors.distinct().size)
        collectionDoors.forEach { (label, _) ->
            assertTrue("$label detail blank", collectionDetails[label].orEmpty().isNotBlank())
            assertTrue("$label icon missing", collectionIcons.containsKey(label))
        }
        assertTrue(
            collectionDoors.all {
                it.second in setOf("complete_season", "ongoing_season", "movie", "series", "anime")
            },
        )
    }
}
