package com.raddstream.app.player

import com.raddstream.app.http.MediaHttpDataSource
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.AutoRacePolicy
import com.raddstream.app.player.recipe.HOME_MINT_WARM_COOLDOWN_MS
import com.raddstream.app.player.recipe.HOME_MINT_WARM_PARALLEL
import com.raddstream.app.player.recipe.MANUAL_HEAD_START_MS
import com.raddstream.app.player.recipe.NO_RANGE_GRACE_MS
import com.raddstream.app.player.recipe.OkHttpRecipeTransport
import com.raddstream.app.player.recipe.RANK_STAGGER_MS
import com.raddstream.app.player.recipe.probeReadCapBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B first-frame speed (24 Dec 2026, APK4480 median <=10s,
 * target median 2-3s worst 5s): every fixed serial wait between
 * tap and first frame is pinned small, a ready 720p (or a ready
 * copy no pending candidate can beat) crowns with zero grace,
 * and mint/probe/player share one OkHttp pool so the probe's
 * DNS+TCP+TLS connection is the player's first connection.
 */
class FirstFrameSpeedLaneBTest {

    private fun candidate(height: Int, proofTier: Int = 0, seedOnly: Boolean = false) =
        AutoRacePolicy.Candidate(
            recipe = WireRecipe(recipeId = "r$height-$proofTier", host = "h"),
            band = "${height}p",
            height = height,
            hostIndex = 0,
            seedOnly = seedOnly,
            proofTier = proofTier,
        )

    @Test
    fun `fixed serial waits are small`() {
        assertEquals(0L, RANK_STAGGER_MS)
        assertTrue("higher-band grace", AutoRacePolicy.HIGHER_BAND_GRACE_MS <= 250L)
        assertTrue("instant grace", AutoRacePolicy.INSTANT_CANDIDATE_GRACE_MS <= 1_200L)
        assertTrue("instant max wait", AutoRacePolicy.INSTANT_CANDIDATE_MAX_WAIT_MS <= 5_000L)
        assertTrue("hedge", PlayRaceCrown.HEDGE_MS <= 1_200L)
        assertTrue("truth grace", PlayRaceCrown.TRUTH_GRACE_MS <= 300L)
        assertTrue("no-range grace", NO_RANGE_GRACE_MS <= 200L)
        assertTrue("manual head start", MANUAL_HEAD_START_MS <= 800L)
        assertTrue("startup buffer", PlayerBuffering.BUFFER_FOR_PLAYBACK_MS <= 250)
        // Re-warm must be allowed before the 90s mint winner expires.
        assertTrue(HOME_MINT_WARM_COOLDOWN_MS < 90_000L)
        // Wi-Fi race budget parallelTitles=3 (owner 04:19 PKT race
        // ahead); the constant and raceBudget must agree.
        assertEquals(3, HOME_MINT_WARM_PARALLEL)
    }

    @Test
    fun `ready copy no pending candidate can beat waits zero grace`() {
        // 540 ready, only 480 pending: grace was pure delay.
        assertFalse(
            AutoRacePolicy.pendingCanBeat(
                ready = listOf(candidate(540)),
                pending = listOf(candidate(480)),
            ),
        )
        // 480 ready, 720 pending: short grace still earns quality.
        assertTrue(
            AutoRacePolicy.pendingCanBeat(
                ready = listOf(candidate(480)),
                pending = listOf(candidate(720)),
            ),
        )
        // 720 ready, 1080 pending: 720 crowns at once.
        assertFalse(
            AutoRacePolicy.pendingCanBeat(
                ready = listOf(candidate(720)),
                pending = listOf(candidate(1080)),
            ),
        )
        // 1080 ready, 720 pending: first-frame band still waited for.
        assertTrue(
            AutoRacePolicy.pendingCanBeat(
                ready = listOf(candidate(1080)),
                pending = listOf(candidate(720)),
            ),
        )
        // Conditional 720 ready, proven 480 pending: truth still wins.
        assertTrue(
            AutoRacePolicy.pendingCanBeat(
                ready = listOf(candidate(720, proofTier = 2)),
                pending = listOf(candidate(480, proofTier = 0)),
            ),
        )
        // Nothing pending: crown now.
        assertFalse(
            AutoRacePolicy.pendingCanBeat(
                ready = listOf(candidate(480)),
                pending = emptyList(),
            ),
        )
    }

    @Test
    fun `mint probe and player share one connection pool and dispatcher`() {
        val media = MediaHttpDataSource.directClient()
        val recipe = OkHttpRecipeTransport.defaultClient()
        assertSame(media.connectionPool, recipe.connectionPool)
        assertSame(media.dispatcher, recipe.dispatcher)
        // Redirect truth stays per-stack: engine follows manually,
        // player follows automatically.
        assertFalse(recipe.followRedirects)
        assertTrue(media.followRedirects)
        // One shared recipe client, not a fresh pool per runner.
        assertSame(recipe, OkHttpRecipeTransport.defaultClient())
    }

    @Test
    fun `progressive probe verdict stops at head bytes manifest reads full`() {
        // MP4 head: verdict needs non-empty media bytes only.
        assertEquals(
            16 * 1024,
            probeReadCapBytes(
                prefix = byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray(),
                maxBodyBytes = 128 * 1024,
                earlyExitBytes = 16 * 1024,
            ),
        )
        // HLS master: variant/audio/subtitle legs live in the body.
        assertEquals(
            128 * 1024,
            probeReadCapBytes(
                prefix = "#EXTM3U\n#EXT-X-STREAM-INF:".toByteArray(),
                maxBodyBytes = 128 * 1024,
                earlyExitBytes = 16 * 1024,
            ),
        )
        // No early exit asked: full cap, mint steps unchanged.
        assertEquals(
            128 * 1024,
            probeReadCapBytes(
                prefix = "ftyp".toByteArray(),
                maxBodyBytes = 128 * 1024,
                earlyExitBytes = null,
            ),
        )
    }
}
