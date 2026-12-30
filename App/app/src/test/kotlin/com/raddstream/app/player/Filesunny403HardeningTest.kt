package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.ladderPlayUsesPrintPath
import com.raddstream.app.player.recipe.mintedBand
import com.raddstream.app.player.recipe.shouldMintBeforeStream
import com.raddstream.app.player.recipe.shouldLoadStreamDoorAfterMintFail
import com.raddstream.app.player.recipe.shouldRemintSameRecipeOn403or409
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Filesunny play-403 hardening (30 Dec 2026): first play used the
 * legacy server-minted /api/v1/stream URL (IP-bound, 403) while
 * the device-minted winner played; beacon/failover read the print
 * band (1080p) instead of the minted band (720p); the 720p seed
 * exceeded the cache head ceiling and was discarded; the probe
 * head sat under the raw file URL while the player read a
 * customCacheKey. Pure rules pinned here.
 */
class Filesunny403HardeningTest {

    private fun plan(
        band: String? = "720p",
        mintedRecipeId: String? = "fs1",
        tried: List<String> = emptyList(),
    ) = RecipePlan(
        recipes = listOf(
            WireRecipe(recipeId = "fs1", rank = 1, host = "filesunny", band = "1080p"),
            WireRecipe(recipeId = "alt1", rank = 2, host = "alt", band = "720p"),
        ),
        releaseId = 42L,
        band = band,
        recommendedRecipeId = "fs1",
        mintedRecipeId = mintedRecipeId,
        triedRecipeIds = tried,
    )

    @Test
    fun `staged plan mints on device before stream, stream is last resort`() {
        assertTrue(shouldMintBeforeStream(plan(), hasDirectUrl = false, isLiveManifest = false))
        // No plan / direct already staged / live: stream path as before.
        assertFalse(shouldMintBeforeStream(null, hasDirectUrl = false, isLiveManifest = false))
        assertFalse(shouldMintBeforeStream(plan(), hasDirectUrl = true, isLiveManifest = false))
        assertFalse(shouldMintBeforeStream(plan(), hasDirectUrl = false, isLiveManifest = true))
        // Race all-failed (every recipe tried): STILL mint first.
        // Backend 409s the legacy stream door for recipe copies,
        // so candidate fallback loading it can never play.
        assertTrue(
            shouldMintBeforeStream(
                plan(tried = listOf("fs1", "alt1")),
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        // One untried recipe left: still mint before stream.
        assertTrue(
            shouldMintBeforeStream(
                plan(tried = listOf("fs1")),
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
    }

    @Test
    fun `mint all-fail on non-empty plan never loads legacy stream door`() {
        // Skip-409: backend 409s /api/v1/stream for recipe
        // copies, so all-fail (incl. every recipe tried) is an
        // honest give-up, never that load.
        assertFalse(
            shouldLoadStreamDoorAfterMintFail(
                plan(), hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        assertFalse(
            shouldLoadStreamDoorAfterMintFail(
                plan(tried = listOf("fs1", "alt1")),
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        // Legacy door only where minting was never required:
        // no plan, empty plan, direct URL, live manifest.
        assertTrue(
            shouldLoadStreamDoorAfterMintFail(
                null, hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        assertTrue(
            shouldLoadStreamDoorAfterMintFail(
                RecipePlan(recipes = emptyList()),
                hasDirectUrl = false, isLiveManifest = false,
            ),
        )
        assertTrue(
            shouldLoadStreamDoorAfterMintFail(
                plan(), hasDirectUrl = true, isLiveManifest = false,
            ),
        )
        assertTrue(
            shouldLoadStreamDoorAfterMintFail(
                plan(), hasDirectUrl = false, isLiveManifest = true,
            ),
        )
    }

    @Test
    fun `403 before first frame re-mints same recipe once only`() {
        assertTrue(
            shouldRemintSameRecipeOn403or409(
                403, beforeFirstFrame = true, isLocalCopy = false,
                alreadyRemintedSame = false, plan = plan(),
            ),
        )
        // 409 recipe_mint_required (stale staged stream URL):
        // same same-recipe re-mint as 403.
        assertTrue(
            shouldRemintSameRecipeOn403or409(
                409, beforeFirstFrame = true, isLocalCopy = false,
                alreadyRemintedSame = false, plan = plan(),
            ),
        )
        // Second 403: real refusal, ordinary host walk owns it.
        assertFalse(
            shouldRemintSameRecipeOn403or409(
                403, beforeFirstFrame = true, isLocalCopy = false,
                alreadyRemintedSame = true, plan = plan(),
            ),
        )
        // Mid-play expiry / local / other status / no plan: no.
        assertFalse(
            shouldRemintSameRecipeOn403or409(
                403, beforeFirstFrame = false, isLocalCopy = false,
                alreadyRemintedSame = false, plan = plan(),
            ),
        )
        assertFalse(
            shouldRemintSameRecipeOn403or409(
                403, beforeFirstFrame = true, isLocalCopy = true,
                alreadyRemintedSame = false, plan = plan(),
            ),
        )
        assertFalse(
            shouldRemintSameRecipeOn403or409(
                404, beforeFirstFrame = true, isLocalCopy = false,
                alreadyRemintedSame = false, plan = plan(),
            ),
        )
        assertFalse(
            shouldRemintSameRecipeOn403or409(
                403, beforeFirstFrame = true, isLocalCopy = false,
                alreadyRemintedSame = false, plan = null,
            ),
        )
    }

    @Test
    fun `ladder rung with a print routes to print path even without a plan`() {
        // Release 3133 device proof: v2 ladder rung recipePlan=null
        // (recipes only in the play bundle) went direct to the
        // legacy stream door and 409'd. Print known + plays here
        // must mint via the print path regardless of rung plan.
        assertTrue(ladderPlayUsesPrintPath(hasPrint = true, playsHere = true))
        // No print (recipe-only local handle / deep link): direct
        // staged-plan path as before.
        assertFalse(ladderPlayUsesPrintPath(hasPrint = false, playsHere = true))
        // Download-only / provider rung never routes to Play.
        assertFalse(ladderPlayUsesPrintPath(hasPrint = true, playsHere = false))
        assertFalse(ladderPlayUsesPrintPath(hasPrint = false, playsHere = false))
    }

    @Test
    fun `resume seed lookup has a total cap including purge and room`() {
        // First-tap no-start: sync reads were capped, purge/Room
        // were not, so Play waited 139 s. Total cap floors at 5 s.
        assertEquals(5_000L, com.raddstream.app.viewmodel.ResumeSeed.totalCapMs(1_000L))
        assertEquals(5_000L, com.raddstream.app.viewmodel.ResumeSeed.totalCapMs(5_000L))
        assertEquals(8_000L, com.raddstream.app.viewmodel.ResumeSeed.totalCapMs(8_000L))
    }

    @Test
    fun `minted band is plan band not print or recipe top band`() {
        // Print/recipe top says 1080p, race winner minted 720p.
        assertEquals("720p", plan(band = "720p").mintedBand())
        // No stamped band: minted recipe's own band.
        assertEquals("1080p", plan(band = null).mintedBand())
        assertNull(
            RecipePlan(recipes = emptyList(), band = null).mintedBand(),
        )
    }

    @Test
    fun `oversize seed is capped to cache max not discarded`() {
        val seed720 = ByteArray(5_625_000) { (it % 251).toByte() }
        val capped = PlaybackCache.headSeedSlice(seed720)
        assertEquals(PlaybackCache.MAX_HEAD_SEED_BYTES, capped.size)
        assertEquals(seed720[0], capped[0])
        assertEquals(
            seed720[PlaybackCache.MAX_HEAD_SEED_BYTES - 1],
            capped[PlaybackCache.MAX_HEAD_SEED_BYTES - 1],
        )
        val small = ByteArray(1024)
        assertEquals(1024, PlaybackCache.headSeedSlice(small).size)
    }

    @Test
    fun `direct minted copy keeps url cache key so seeded head serves`() {
        val direct = PlaybackRendition(
            print = PrintInfo(resolution = "720p", sizeBytes = 123_456L),
            playback = PlaybackInfo(
                playUrl = "https://filesunny.example.invalid/file.mp4?token=x",
                streamId = "direct-123e4567-e89b-12d3-a456-426614174000",
                protocol = "progressive",
            ),
        )
        assertNull(PlaybackMediaItemFactory.stableCacheKey(direct))
        // Catalog handle copy still gets its stable handle key.
        val catalog = direct.copy(
            playback = direct.playback.copy(streamId = "handle-1"),
        )
        assertEquals(
            "stream-handle-v3:handle-1:0:720p:123456",
            PlaybackMediaItemFactory.stableCacheKey(catalog),
        )
    }
}
