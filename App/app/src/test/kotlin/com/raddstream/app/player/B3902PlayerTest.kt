package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.shouldRaceRecipePlan
import com.raddstream.app.ui.screens.QueueNextUi
import com.raddstream.app.ui.screens.TrackInventoryUi
import com.raddstream.app.ui.screens.parseTimeToMsOrNull
import com.raddstream.app.ui.screens.playFromTargetMs
import com.raddstream.app.ui.screens.queueEpisodeLabel
import com.raddstream.app.ui.screens.queueNextUi
import com.raddstream.app.ui.screens.trackInventoryUi
import com.raddstream.app.viewmodel.MovieReleaseCandidate
import com.raddstream.app.viewmodel.bingeEpisodeKey
import com.raddstream.app.viewmodel.isPreparedSuccessor
import com.raddstream.app.viewmodel.pickMovieRefreshReleaseId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3902 Limrun player fixes — pure-logic pins for all five fixes. */
class B3902PlayerTest {

    private fun recipe(id: String, rank: Int, band: String? = "1080p") =
        WireRecipe(recipeId = id, recipeVersion = 1, rank = rank, host = id, band = band)

    // (1) Auto races a non-empty plan; candidates only no-plan/all-fail.
    @Test
    fun `race decision is non-empty plan only`() {
        assertFalse(shouldRaceRecipePlan(null))
        assertFalse(shouldRaceRecipePlan(RecipePlan(recipes = emptyList())))
        assertTrue(shouldRaceRecipePlan(RecipePlan(recipes = listOf(recipe("vidout", 1)))))
    }

    // (1) Plan carry across quality switch is never dropped.
    @Test
    fun `plan carries to a band no recipe covers and back`() {
        val plan = RecipePlan(
            recipes = listOf(recipe("vidout", 1), recipe("cineverse", 2)),
            band = "1080p",
            recommendedRecipeId = "vidout",
            mintedRecipeId = "vidout",
        )
        val carried = plan.carriedAcrossQualitySwitch("480p")!!
        assertEquals(2, carried.recipes.size)
        assertEquals("480p", carried.band)
        // No minted/recommended claim at a band nothing covers.
        assertNull(carried.mintedRecipeId)
        assertNull(carried.recommendedRecipeId)
        // Switching back recovers the hosts.
        val back = carried.carriedAcrossQualitySwitch("1080p")!!
        assertEquals(listOf("vidout", "cineverse"), back.ordered().map { it.recipeId })
        assertNull(RecipePlan(recipes = emptyList()).carriedAcrossQualitySwitch("480p"))
    }

    // (2) Movie more-recipes refresh picks a release from postId alone.
    @Test
    fun `movie refresh release pick needs no season or episode`() {
        val prints = listOf(
            MovieReleaseCandidate(11, null, null, "720p", listOf("h720")),
            MovieReleaseCandidate(12, null, null, "1080p", listOf("h1080")),
            MovieReleaseCandidate(13, 1, 2, "1080p", listOf("ep")),
        )
        // Playing plan's release wins.
        assertEquals(12, pickMovieRefreshReleaseId(12L, "h720", "720p", prints))
        // Active handle next.
        assertEquals(11, pickMovieRefreshReleaseId(null, "h720", "1080p", prints))
        // Same band next; episode prints never qualify.
        assertEquals(12, pickMovieRefreshReleaseId(null, "gone", "1080p", prints))
        assertEquals(11, pickMovieRefreshReleaseId(null, null, null, prints))
        // Detail fetch failed but current release known: still refresh.
        assertEquals(99, pickMovieRefreshReleaseId(99L, null, null, emptyList()))
        assertNull(pickMovieRefreshReleaseId(null, null, null, emptyList()))
        assertNull(
            pickMovieRefreshReleaseId(
                null, null, null,
                listOf(MovieReleaseCandidate(13, 1, 2, "1080p", listOf("ep"))),
            ),
        )
    }

    // (3) Tracks tri-state: terminal is unavailable, never Checking.
    @Test
    fun `track inventory tri-state`() {
        assertEquals(TrackInventoryUi.CHECKING, trackInventoryUi(false, 0, terminal = false))
        assertEquals(TrackInventoryUi.UNAVAILABLE, trackInventoryUi(false, 0, terminal = true))
        assertEquals(TrackInventoryUi.UNAVAILABLE, trackInventoryUi(true, 0, terminal = false))
        assertEquals(TrackInventoryUi.AVAILABLE, trackInventoryUi(false, 2, terminal = true))
        assertEquals(TrackInventoryUi.AVAILABLE, trackInventoryUi(true, 1, terminal = false))
    }

    // (4) Same-episode reload keeps Next identity; stale guard.
    @Test
    fun `binge identity is episode only and successor guard holds`() {
        assertEquals(
            bingeEpisodeKey("poison", 42, 1, 2),
            bingeEpisodeKey("poison", 42, 1, 2),
        )
        assertTrue(bingeEpisodeKey("poison", 42, 1, 2) != bingeEpisodeKey("poison", 42, 1, 3))
        assertNull(bingeEpisodeKey("movie", 42, 0, 0))
        assertNull(bingeEpisodeKey(null, 0, 1, 2))

        assertTrue(isPreparedSuccessor(1, 2, 1, 3))
        assertTrue(isPreparedSuccessor(1, 2, 1, 5)) // skipped episodes
        assertTrue(isPreparedSuccessor(1, 10, 2, 1)) // season boundary
        assertFalse(isPreparedSuccessor(1, 2, 1, 2)) // same = stale
        assertFalse(isPreparedSuccessor(1, 2, 1, 1))
        assertFalse(isPreparedSuccessor(2, 1, 1, 10))
    }

    // (4) Queue Now/Next S/E labels + checking/no-next rows.
    @Test
    fun `queue labels and next row states`() {
        // S/E arrives pre-formatted from resources; helper only joins.
        assertEquals("Now · S1 E2 · Poison", queueEpisodeLabel("Now", "S1 E2", "Poison"))
        assertEquals("Next · S1 E3", queueEpisodeLabel("Next", "S1 E3", null))
        assertEquals("Now · Poison", queueEpisodeLabel("Now", null, "Poison"))

        assertEquals(
            QueueNextUi.READY,
            queueNextUi(true, 1, 2, hasNextEpisode = true, nextSeason = 1, nextEpisode = 3),
        )
        assertEquals(
            QueueNextUi.CHECKING,
            queueNextUi(true, 1, 2, hasNextEpisode = null, nextSeason = null, nextEpisode = null),
        )
        assertEquals(
            QueueNextUi.NONE,
            queueNextUi(true, 1, 2, hasNextEpisode = false, nextSeason = null, nextEpisode = null),
        )
        // Stale Next (same episode) reads Checking, never Ready.
        assertEquals(
            QueueNextUi.CHECKING,
            queueNextUi(true, 1, 2, hasNextEpisode = true, nextSeason = 1, nextEpisode = 2),
        )
        assertEquals(
            QueueNextUi.HIDDEN,
            queueNextUi(false, 0, 0, hasNextEpisode = false, nextSeason = null, nextEpisode = null),
        )
    }

    // (5) Play-from: unchanged/invalid is a no-op, never 0.
    @Test
    fun `play from target rules`() {
        val initial = 754_500L // field opens "12:34"
        assertNull(playFromTargetMs("12:34", initial))
        assertNull(playFromTargetMs("", initial))
        assertNull(playFromTargetMs("garbage", initial))
        assertNull(playFromTargetMs("12:99", initial))
        assertNull(playFromTargetMs("1:99:00", initial))
        assertNull(playFromTargetMs("99:00", initial, durationMs = 3_600_000L))
        // A real changed time seeks, including explicit typed 0:00.
        assertEquals(60_000L, playFromTargetMs("1:00", initial))
        assertEquals(0L, playFromTargetMs("0:00", initial))
        assertEquals(300_000L, playFromTargetMs("5", initial))
        // At the start, untouched 0:00 is unchanged, not a restart.
        assertNull(playFromTargetMs("0:00", 0L))
        assertNull(parseTimeToMsOrNull("99999999999999999999"))
    }
}
