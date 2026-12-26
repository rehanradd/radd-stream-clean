package com.raddstream.app.player

import androidx.media3.common.PlaybackException
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.DEFAULT_PER_RECIPE_TIMEOUT_MS
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.viewmodel.unifyProvenLadder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3872 Lane A: Grey played vidout only — no automatic fallback, manual
 * cineverse ignored — while the sample serves vidout > cineverse >
 * vidrift. Pins the pure halves: wrap-around next-host at the same
 * band, manual pick not pre-marked minted (so it is never skipped),
 * any host-refusal error class hopping, <10 s per-host budgets, and
 * ladder unification unioning hosts instead of dropping them.
 */
class B3872PlayerFallbackTest {

    private fun recipe(id: String, host: String, rank: Int, band: String = "720p") = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = host, band = band,
        protocol = "hls", provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(WireRecipeStep(type = "get", url = "https://example.invalid/$id", out = "page")),
    )

    private fun plan() = RecipePlan(
        recipes = listOf(
            recipe("r-vidout", "vidout", 1),
            recipe("r-cineverse", "cineverse", 2),
            recipe("r-vidrift", "vidrift", 3),
        ),
        band = "720p", recommendedRecipeId = "r-vidout",
    )

    @Test fun autoWalkVidoutCineverseVidriftSameBand() {
        val p = plan()
        assertEquals("cineverse", p.nextRecipeAfter("r-vidout", setOf("r-vidout"), "720p")?.host)
        assertEquals(
            "vidrift",
            p.nextRecipeAfter("r-cineverse", setOf("r-vidout", "r-cineverse"), "720p")?.host,
        )
        assertNull(
            p.nextRecipeAfter(
                "r-vidrift", setOf("r-vidout", "r-cineverse", "r-vidrift"), "720p",
            ),
        )
    }

    @Test fun manualLastHostWrapsAndPickIsNotPreMinted() {
        // Manual vidrift refusing still tries vidout then cineverse.
        assertEquals("vidout", plan().nextRecipeAfter("r-vidrift", setOf("r-vidrift"), "720p")?.host)
        // The pick itself must be tried first: startingAt recommends it
        // but does not claim it minted (the skip-cineverse bug).
        val manual = plan().startingAt("r-cineverse")
        assertEquals("r-cineverse", manual.recommendedRecipeId)
        assertNull(manual.mintedRecipeId)
        assertEquals("cineverse", manual.hostName())
        assertEquals("r-cineverse", manual.ordered().first().recipeId)
    }

    @Test fun nextHostPrefersSameBandAndNeverUsesDownloadMirror() {
        val mixed = RecipePlan(
            recipes = listOf(
                recipe("a", "vidout", 1, "720p"),
                recipe("b", "mirror", 2, "720p").copy(downloadOnly = true),
                recipe("c", "otherband", 3, "480p"),
                recipe("d", "cineverse", 4, "HD"),
            ),
            band = "720p", recommendedRecipeId = "a",
        )
        // HD is the same height as 720p and wins first; mirror is
        // never a play hop. (480p rescue only when no same-band copy
        // is left — P0-3, pinned in PlayFallbackP0Test.)
        assertEquals("cineverse", mixed.nextRecipeAfter("a", setOf("a"), "720p")?.host)
        // Quality-switch carry keeps only same-band play recipes.
        assertEquals(
            listOf("vidout", "cineverse"),
            mixed.forBand("720p")?.allHostNames(),
        )
        assertNull(mixed.forBand("1080p"))
    }

    @Test fun everyHostRefusalClassHopsButOur429AndDecodeDoNot() {
        val hop = listOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_TIMEOUT,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        )
        hop.forEach { code ->
            assertTrue("$code", shouldTryNextRecipeHost(code, ourRateLimit = false, isLocalCopy = false))
        }
        assertFalse(
            shouldTryNextRecipeHost(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                ourRateLimit = true, isLocalCopy = false,
            ),
        )
        assertFalse(
            shouldTryNextRecipeHost(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                ourRateLimit = false, isLocalCopy = false,
            ),
        )
        assertFalse(
            shouldTryNextRecipeHost(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                ourRateLimit = false, isLocalCopy = true,
            ),
        )
    }

    @Test fun perHostAttemptBudgetsUnderTenSeconds() {
        assertTrue(DEFAULT_PER_RECIPE_TIMEOUT_MS < 10_000L)
        assertTrue(StartDeadline.PER_RUNG_STALL_MS < 10_000L)
        assertTrue(StartDeadline.START_WATCHDOG_MS < 10_000L)
    }

    @Test fun unifyLadderUnionsHosts() {
        fun option(plan: RecipePlan) = QualityOption(
            band = "720p", title = "720p", streamId = "h1", playUrl = null,
            sizeBytes = null, backupHandles = emptyList(), playsHere = true,
            resumable = true, copies = 1, isProviderPage = false,
            recipePlan = plan, hostLabel = plan.hostName(),
        )
        val selector = LadderForScope(listOf(option(plan())), "720p", emptyList())
        val verifiedOnlyVidout = LadderForScope(
            listOf(option(plan().copy(recipes = plan().recipes.take(1)))),
            "720p", emptyList(),
        )
        val unified = unifyProvenLadder(selector, verifiedOnlyVidout)
        assertEquals(
            listOf("vidout", "cineverse", "vidrift"),
            unified.options.single().hostNames,
        )
    }

    @Test fun unifyNeverLendsHindiCopyToUrduTwin() {
        fun opt(stream: String, size: Long, audio: String) = QualityOption(
            band = "720p", title = "720p", streamId = stream, playUrl = null,
            sizeBytes = size, backupHandles = emptyList(), playsHere = true,
            resumable = true, copies = 1, audioLanguages = listOf(audio),
            isProviderPage = false,
        )
        val selector = LadderForScope(
            listOf(opt("hindi-sel", 100L, "hi"), opt("urdu-sel", 200L, "ur")),
            "720p", emptyList(),
        )
        val verified = LadderForScope(
            listOf(opt("hindi-ver", 111L, "hi")), "720p", emptyList(),
        )
        val unified = unifyProvenLadder(selector, verified)
        val hindi = unified.options.first { it.audioLanguages == listOf("hi") }
        val urdu = unified.options.first { it.audioLanguages == listOf("ur") }
        assertEquals("hindi-ver", hindi.streamId)
        assertEquals(111L, hindi.sizeBytes)
        // Urdu row keeps its own copy truth, never Hindi's.
        assertEquals("urdu-sel", urdu.streamId)
        assertEquals(200L, urdu.sizeBytes)
    }
}
