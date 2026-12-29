package com.raddstream.app

import com.google.gson.Gson
import com.raddstream.app.data.downloads.downloadProtocolVerdict
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.directVideoMime
import com.raddstream.app.player.directVideoProtocol
import com.raddstream.app.player.localPlaybackProtocolMime
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.allRecipesStale
import com.raddstream.app.player.recipe.downloadProtocolWaves
import com.raddstream.app.repository.recipePlanProvenHls
import com.raddstream.app.viewmodel.KeepTarget
import com.raddstream.app.viewmodel.PlayingRungFacts
import com.raddstream.app.viewmodel.downloadPreflight
import com.raddstream.app.viewmodel.isHlsOption
import com.raddstream.app.viewmodel.playingKeepChoice
import com.raddstream.app.viewmodel.verifiedQualityCanSave
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Batch B safe app side: stale revalidates only, recipe
// can_download and proof gate downloads, unknown is not HLS.
class BatchBSafeApp20261229Test {

    private fun recipe(
        id: String,
        protocol: String? = "hls",
        canDownload: Boolean? = null,
        servingStatus: String? = null,
        canDownloadProven: Boolean? = null,
        provenAt: Long? = null,
        ttl: Long? = null,
    ) = WireRecipe(
        recipeId = id,
        protocol = protocol,
        canDownloadWire = canDownload,
        servingStatus = servingStatus,
        canDownloadProven = canDownloadProven,
        provenAt = provenAt,
        recipeTtlSeconds = ttl,
    )

    private fun option(
        protocol: String? = null,
        streamId: String = "",
        plan: RecipePlan? = null,
    ) = QualityOption(
        band = "720p",
        title = "720p",
        streamId = streamId,
        playUrl = null,
        sizeBytes = null,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        isProviderPage = false,
        protocol = protocol,
        recipePlan = plan,
    )

    @Test
    fun recipeCanDownloadWireParsesAndGates() {
        val parsed = Gson().fromJson(
            """{"recipe_id":"r1","protocol":"hls","can_download":false,""" +
                """"can_download_proven":false}""",
            WireRecipe::class.java,
        )
        assertEquals(false, parsed.canDownloadWire)
        assertFalse(parsed.downloadEligible())
        assertEquals(2, parsed.downloadProofTier())
        // Absent verdict is unknown, not a refusal.
        assertTrue(recipe("r2").downloadEligible())
        assertTrue(recipe("r3", canDownload = true).downloadEligible())
    }

    @Test
    fun downloadWavesExcludePlayOnlyRecipes() {
        val waves = downloadProtocolWaves(
            listOf(
                recipe("play-only", canDownload = false),
                recipe("saver"),
            ),
            wanted = "hls",
        )
        assertEquals(
            listOf(listOf("saver")),
            waves.map { wave -> wave.map { it.recipeId } },
        )
    }

    @Test
    fun enqueueVerdictRefusesAllPlayOnlyPlan() {
        val playOnlyPlan = RecipePlan(
            recipes = listOf(recipe("a", canDownload = false)),
            protocol = "hls",
        )
        assertTrue(downloadProtocolVerdict("hls", playOnlyPlan).refused)
        // A play-only HLS recipe cannot absolve a DASH copy.
        val dashPlusPlayOnlyHls = RecipePlan(
            recipes = listOf(
                recipe("d", protocol = "dash"),
                recipe("h", canDownload = false),
            ),
            protocol = "dash",
        )
        assertTrue(downloadProtocolVerdict("dash", dashPlusPlayOnlyHls).refused)
        // Eligible saver still saves.
        val mixed = RecipePlan(
            recipes = listOf(
                recipe("d", protocol = "dash"),
                recipe("h"),
            ),
            protocol = "dash",
        )
        val verdict = downloadProtocolVerdict("dash", mixed)
        assertFalse(verdict.refused)
        assertEquals("hls", verdict.saverProtocol)
    }

    @Test
    fun preflightAndReadyRespectRecipeCanDownload() {
        val playOnlyPlan = RecipePlan(
            recipes = listOf(recipe("a", canDownload = false)),
            protocol = "hls",
        )
        assertFalse(
            downloadPreflight(
                option(protocol = "hls", plan = playOnlyPlan),
            ).canSave,
        )
        assertFalse(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(
                    quality = "720p",
                    streamId = "h",
                    protocol = "hls",
                    recipes = playOnlyPlan.recipes,
                ),
            ),
        )
        assertTrue(
            verifiedQualityCanSave(
                VerifiedDownloadQuality(
                    quality = "720p",
                    streamId = "h",
                    protocol = "hls",
                    recipes = listOf(recipe("b")),
                ),
            ),
        )
    }

    @Test
    fun unprovenRecipeIsDownloadTierTwoOnly() {
        val conditional = recipe("c", servingStatus = "conditional")
        assertEquals(2, conditional.downloadProofTier())
        // Still eligible as a last resort, never hard-blocked.
        assertTrue(conditional.downloadEligible())
        val proven = recipe("p", servingStatus = "proven")
        assertEquals(0, proven.downloadProofTier())
        assertEquals(1, recipe("u").downloadProofTier())
    }

    @Test
    fun unknownProtocolIsNotHlsAnywhere() {
        assertFalse(isHlsOption(option(protocol = null, streamId = "h")))
        assertFalse(isHlsOption(option(protocol = "dash", streamId = "h")))
        assertTrue(isHlsOption(option(protocol = "hls", streamId = "h")))
        assertEquals(
            "unknown" to null,
            localPlaybackProtocolMime("https://cdn.example/v/manifest?sig=abc"),
        )
        assertEquals(
            "hls",
            localPlaybackProtocolMime("https://cdn.example/v/master.m3u8").first,
        )
        assertEquals(
            "unknown",
            directVideoProtocol("https://cdn.example/v/stream", null),
        )
        assertEquals(
            "application/octet-stream",
            directVideoMime("https://cdn.example/v/stream"),
        )
        assertEquals(
            "progressive",
            directVideoProtocol("https://cdn.example/v/movie.mkv", null),
        )
    }

    @Test
    fun keepNeedsProvenHls() {
        assertFalse(
            recipePlanProvenHls(
                RecipePlan(recipes = listOf(recipe("u", protocol = null))),
            ),
        )
        assertFalse(
            recipePlanProvenHls(
                RecipePlan(
                    recipes = listOf(recipe("p", protocol = "progressive")),
                    protocol = "progressive",
                ),
            ),
        )
        assertTrue(
            recipePlanProvenHls(
                RecipePlan(recipes = listOf(recipe("h"))),
            ),
        )
        // Play-only HLS recipe proves nothing for a keep.
        assertFalse(
            recipePlanProvenHls(
                RecipePlan(
                    recipes = listOf(recipe("h", canDownload = false)),
                ),
            ),
        )
        // HLS plan label with unknown recipes is plan-level proof.
        assertTrue(
            recipePlanProvenHls(
                RecipePlan(
                    recipes = listOf(recipe("u", protocol = null)),
                    protocol = "hls",
                ),
            ),
        )
    }

    @Test
    fun playingDashCopyIsNotEngineHlsKeep() {
        val choice = playingKeepChoice(
            handle = "h",
            playback = PlaybackInfo(
                playUrl = "https://cdn.example/manifest.mpd",
                streamId = "h",
                protocol = "dash",
                mimeType = "application/dash+xml",
            ),
            facts = PlayingRungFacts(sizeBytes = 700_000_000L, decrypt = null),
        )
        assertEquals(KeepTarget.DeviceFile, choice?.target)
        val hlsChoice = playingKeepChoice(
            handle = "h",
            playback = PlaybackInfo(
                playUrl = "https://cdn.example/master.m3u8",
                streamId = "h",
                protocol = "manifest",
            ),
            facts = PlayingRungFacts(sizeBytes = 700_000_000L, decrypt = null),
        )
        assertEquals(KeepTarget.EngineHls, hlsChoice?.target)
    }

    @Test
    fun allStalePlanIsRevalidationTriggerNotBlock() {
        val stale = RecipePlan(
            recipes = listOf(
                recipe("a", provenAt = 1_000L, ttl = 60L),
                recipe("b", provenAt = 1_000L, ttl = 60L),
            ),
        )
        assertTrue(stale.allRecipesStale(nowSeconds = 2_000L))
        assertFalse(stale.allRecipesStale(nowSeconds = 1_030L))
        // Missing proof time is unknown, never stale.
        val unknown = RecipePlan(recipes = listOf(recipe("c")))
        assertFalse(unknown.allRecipesStale(nowSeconds = 2_000L))
        assertFalse(RecipePlan(recipes = emptyList()).allRecipesStale(nowSeconds = 2_000L))
    }
}
