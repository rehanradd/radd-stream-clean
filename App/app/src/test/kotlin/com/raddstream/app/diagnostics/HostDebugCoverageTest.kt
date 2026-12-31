package com.raddstream.app.diagnostics

import com.raddstream.app.network.models.ReleaseDetail
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 90c46dd regression: expected=23, seen=1 (streamhg), 38/38 tests
 * streamhg. Selection must exclude tested/in-hand hosts, spread
 * prints, and merge one recipe per host.
 */
class HostDebugCoverageTest {

    @Test fun excludeHostsNamesTestedAndInHandExpectedOnly() {
        assertEquals(
            listOf("earnvids", "streamhg"),
            hostDebugExcludeHosts(
                testedHosts = setOf("streamhg"),
                hostsInHand = setOf("earnvids", "not_expected"),
                expected = listOf("earnvids", "filesunny", "streamhg"),
            ),
        )
        // Old backend (no expected list): exclude in-hand only.
        assertEquals(
            listOf("streamhg"),
            hostDebugExcludeHosts(emptySet(), setOf("StreamHG"), emptyList()),
        )
    }

    @Test fun freshPerHostDropsWinnerCopiesAndSeenIds() {
        val winner = WireRecipe(recipeId = "s1", host = "streamhg", rank = 1)
        val fresh = hostDebugFreshPerHost(
            recipes = listOf(
                winner,
                WireRecipe(recipeId = "s2", host = "streamhg", rank = 2),
                WireRecipe(recipeId = "e1", host = "earnvids", rank = 3),
                WireRecipe(recipeId = "f1", host = "filesunny", rank = 4),
            ),
            seenKeys = setOf(RecipePlan.recipeIdentityKey(winner)),
            hostsInHand = setOf("streamhg"),
        )
        assertEquals(listOf("earnvids", "filesunny"), fresh.map { it.host })
    }

    @Test fun spreadPrintsDistinctEpisodeResolutionFirst() {
        fun rel(id: Int, ep: String, q: String) =
            ReleaseDetail(id = id, season = "S01", episode = ep, quality = q)
        val ids = hostDebugSpreadReleaseIds(
            listOf(
                rel(1, "E01", "1080p"), rel(2, "E01", "1080p"),
                rel(3, "E01", "1080p"), rel(4, "E02", "1080p"),
                rel(5, "E01", "720p"),
            ),
            cap = 4,
        )
        // E02 and the 720p print surface before same-episode dupes.
        assertEquals(listOf(1, 4, 5, 2), ids)
    }
}
