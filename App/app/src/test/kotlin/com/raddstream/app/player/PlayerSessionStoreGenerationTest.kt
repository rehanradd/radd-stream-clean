package com.raddstream.app.player

import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Generation P1 (27 Dec 2026): host-bearing session staging is
 * generation-stamped. Staged pre-flip, a plan / failover / ladder /
 * pending vote / next-preload seed must not survive the flip —
 * except the installed bundle's own plan/failover (the
 * currently-playing copy stays untouched). Direct-url and offline
 * sidecar staging are deliberately unstamped.
 */
class PlayerSessionStoreGenerationTest {

    @Before fun setUp() {
        CacheGeneration.current = "gen-a"
        CacheGeneration.purging.set(false)
    }

    @After fun tearDown() {
        CacheGeneration.current = null
        CacheGeneration.purging.set(false)
    }

    private fun recipe(id: String = "r-1") =
        WireRecipe(recipeId = id, recipeVersion = 1, band = "720p")

    private fun plan() = RecipePlan(recipes = listOf(recipe()), releaseId = 555L, band = "720p")

    private fun rung(handle: String, band: String = "720p") =
        LadderRung(band = band, streamId = handle, backupHandles = listOf("$handle-backup"))

    @Test fun flipRejectsStagedPlanFailoverLadderVoteAndPreload() {
        val store = PlayerSessionStore()
        store.stageRecipePlan("h1", plan())
        store.stageFailover("h1", listOf("h2"))
        store.stageAutoLadder("h1", listOf(rung("h1")), startBand = "720p", auto = true)
        store.stagePendingPlayedReport("h1", plan(), recipe(), nowMs = 1_000L)
        store.stageNextPreload("next-h", "Next title")
        // Same generation: everything reads back.
        assertEquals("720p", store.peekRecipePlan("h1")?.band)
        assertEquals(listOf("h2"), store.peekFailover("h1"))
        assertTrue(store.peekAutoLadder("h1") != null)
        assertEquals("next-h", store.nextPreloadHandle)

        CacheGeneration.current = "gen-b"
        assertNull(store.peekRecipePlan("h1"))
        assertTrue(store.peekFailover("h1").isEmpty())
        assertNull(store.peekAutoLadder("h1"))
        // Ladder evicts whole: the backup handle reads null too.
        assertNull(store.peekAutoLadder("h1-backup"))
        assertNull(store.consumePendingPlayedReport("h1", nowMs = 2_000L))
        assertNull(store.nextPreloadHandle)
        assertEquals("", store.nextPreloadTitle)
    }

    @Test fun staleStampedAndPurgingWritesDrop() {
        val store = PlayerSessionStore()
        CacheGeneration.current = "gen-b"
        // Fetch started pre-flip, lands post-purge: dropped, not
        // re-stamped as gen-b.
        store.stageRecipePlan("h1", plan(), generation = "gen-a")
        store.stageFailover("h1", listOf("h2"), generation = "gen-a")
        store.stageAutoLadder(
            "h1", listOf(rung("h1")), startBand = "720p", auto = true,
            generation = "gen-a",
        )
        store.stagePendingPlayedReport(
            "h1", plan(), recipe(), nowMs = 0L, generation = "gen-a",
        )
        store.stageNextPreload("next-h", "Next", generation = "gen-a")
        assertNull(store.peekRecipePlan("h1"))
        assertTrue(store.peekFailover("h1").isEmpty())
        assertNull(store.peekAutoLadder("h1"))
        assertNull(store.consumePendingPlayedReport("h1", nowMs = 1L))
        assertNull(store.nextPreloadHandle)

        // During-purge writes drop even with the current stamp.
        CacheGeneration.purging.set(true)
        store.stageRecipePlan("h1", plan())
        store.stageFailover("h1", listOf("h2"))
        store.stageNextPreload("next-h", "Next")
        CacheGeneration.purging.set(false)
        assertNull(store.peekRecipePlan("h1"))
        assertTrue(store.peekFailover("h1").isEmpty())
        assertNull(store.nextPreloadHandle)
    }

    @Test fun installedBundleHandlesKeepPlanAndFailoverAcrossFlip() {
        val store = PlayerSessionStore()
        store.stageRecipePlan("playing", plan())
        store.stageFailover("playing", listOf("runner-up"))
        store.stageRecipePlan("runner-up", plan())
        store.stageAutoLadder(
            "playing", listOf(rung("playing")), startBand = "720p", auto = true,
        )
        store.installBundle(
            PlaybackBundle(
                renditions = listOf(
                    PlaybackRendition(
                        playback = PlaybackInfo(
                            streamId = "playing",
                            backupStreamIds = listOf("runner-up"),
                        ),
                    ),
                ),
            ),
        )
        CacheGeneration.current = "gen-b"
        // Currently-playing remint/failover untouched...
        assertEquals("720p", store.peekRecipePlan("playing")?.band)
        assertEquals(listOf("runner-up"), store.peekFailover("playing"))
        assertEquals("720p", store.peekRecipePlan("runner-up")?.band)
        // ...but the ladder has no exemption (new copy choice).
        assertNull(store.peekAutoLadder("playing"))
    }

    @Test fun directUrlAndOfflineSidecarsIgnoreFlip() {
        val store = PlayerSessionStore()
        val key = store.stageDirectUrl("https://owned.example/movie.mp4")
        val sidecar = OfflineSidecar(
            uri = "file:///owned/audio.m4a",
            fileName = "audio.m4a",
            kind = OfflineSidecarKind.AUDIO,
        )
        store.stageOfflineSidecars("file:///owned/movie.mp4", listOf(sidecar))
        CacheGeneration.current = "gen-b"
        CacheGeneration.purging.set(true)
        assertEquals("https://owned.example/movie.mp4", store.peekDirectUrl(key))
        assertEquals(
            listOf(sidecar),
            store.peekOfflineSidecars("file:///owned/movie.mp4"),
        )
    }

    @Test fun clearingNextPreloadAlwaysLands() {
        val store = PlayerSessionStore()
        store.stageNextPreload("next-h", "Next")
        CacheGeneration.current = "gen-b"
        CacheGeneration.purging.set(true)
        store.stageNextPreload(null)
        CacheGeneration.purging.set(false)
        // Cleared, not merely gated: flipping back resurrects nothing.
        CacheGeneration.current = "gen-a"
        assertNull(store.nextPreloadHandle)
    }
}
