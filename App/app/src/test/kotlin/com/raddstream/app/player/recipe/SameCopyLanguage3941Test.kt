package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3941 flaws 2+3: same-copy language in the mint filter, and the
 * cross-protocol download fallback decision. A same-band copy in
 * the wrong proven language must never win Play/Download, a
 * download-only mirror in another language is not a fallback, and
 * an other-protocol same band/language copy may take over a
 * zero-byte download row — never a partial one.
 */
class SameCopyLanguage3941Test {

    private fun recipe(
        id: String,
        rank: Int,
        band: String? = "720p",
        protocol: String? = "progressive",
        audio: List<String> = emptyList(),
        downloadOnly: Boolean? = null,
        sizeBytes: Long? = null,
        sizeEstimateBytes: Long? = null,
    ) = WireRecipe(
        recipeId = id,
        recipeVersion = 1,
        rank = rank,
        host = "host-$id",
        band = band,
        protocol = protocol,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        downloadOnly = downloadOnly,
        audioLanguages = audio,
        sizeBytes = sizeBytes,
        sizeEstimateBytes = sizeEstimateBytes,
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/bridge-$id", out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
            ),
        ),
    )

    private fun plan(
        vararg recipes: WireRecipe,
        audio: List<String> = emptyList(),
        recommendedId: String? = null,
    ) = RecipePlan(
        recipes = recipes.toList(),
        band = "720p",
        serverTimeSeconds = 1_000_100L,
        recommendedRecipeId = recommendedId,
        audioLanguages = audio,
    )

    @Test
    fun `proven wrong language never matches, unknown still races`() {
        val hindiPlan = plan(audio = listOf("Hindi"))
        assertTrue(hindiPlan.matchesAudioLanguage(recipe("a", 1, audio = listOf("hi"))))
        assertTrue(hindiPlan.matchesAudioLanguage(recipe("b", 2, audio = listOf("Hindi", "English"))))
        assertFalse(hindiPlan.matchesAudioLanguage(recipe("c", 3, audio = listOf("English"))))
        // Unknown truth is not proven-wrong: old payloads keep racing.
        assertTrue(hindiPlan.matchesAudioLanguage(recipe("d", 4)))
        // No wanted language anywhere: nothing is filtered.
        assertTrue(plan().matchesAudioLanguage(recipe("e", 5, audio = listOf("English"))))
    }

    @Test
    fun `wanted language falls back to recommended recipe`() {
        val p = plan(
            recipe("en", 1, audio = listOf("English")),
            recipe("hi", 2, audio = listOf("Hindi")),
            recommendedId = "hi",
        )
        assertEquals(setOf("hin"), p.wantedAudioLanguages())
        assertFalse(p.matchesAudioLanguage(p.recipes[0]))
        assertTrue(p.matchesAudioLanguage(p.recipes[1]))
    }

    private class FakeTransport(private val bodies: Map<String, String>) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            val body = bodies[request.url]
                ?: return RecipeHttpResponse(403, emptyMap(), "forbidden")
            return RecipeHttpResponse(200, emptyMap(), body)
        }
    }

    @Test
    fun `play race skips fast wrong-language copy`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-en" to
                    """<a href="https://files.example.invalid/en.mp4">""",
                "https://example.invalid/bridge-hi" to
                    """<a href="https://files.example.invalid/hi.mp4">""",
            ),
        )
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                recipe("en", 1, audio = listOf("English")),
                recipe("hi", 2, audio = listOf("Hindi")),
                audio = listOf("Hindi"),
            ),
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("hi", minted.recipe.recipeId)
        assertTrue(transport.asked.none { it.contains("bridge-en") })
    }

    @Test
    fun `download mirror in another language is not a fallback`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-mirror" to
                    """<a href="https://files.example.invalid/en.mp4">""",
            ),
        )
        // Same-copy Hindi host is dead (no body = 403); the only
        // mirror is English. Download must fail honestly, not land
        // the wrong language.
        val attempt = RecipeRunner(transport = transport).mintForDownload(
            plan(
                recipe("hi", 1, audio = listOf("Hindi")),
                recipe("mirror", 2, audio = listOf("English"), downloadOnly = true),
                audio = listOf("Hindi"),
            ),
            "progressive",
        )
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
        assertTrue(transport.asked.none { it.contains("bridge-mirror") })
    }

    @Test
    fun `cross protocol fallback same band and language at zero bytes`() {
        val p = plan(
            recipe("prog", 1, protocol = "progressive", audio = listOf("Hindi")),
            recipe(
                "hls", 2, protocol = "hls", audio = listOf("hi"),
                sizeEstimateBytes = 800_000_000L,
            ),
            audio = listOf("Hindi"),
        )
        val fallback = p.crossProtocolDownloadFallback("progressive", 0L)
        assertEquals("hls", fallback?.protocol)
        assertEquals(800_000_000L, fallback?.sizeBytes)
        assertTrue(fallback?.sizeApprox == true)
        assertFalse(fallback?.sizeExact == true)
        // Low bytes may switch shape; many bytes never swap.
        assertTrue(p.crossProtocolDownloadFallback("progressive", 1L) != null)
        assertNull(p.crossProtocolDownloadFallback("progressive", 17L * 1024 * 1024))
        // Unknown current protocol: no conversion invented.
        assertNull(p.crossProtocolDownloadFallback("dash", 0L))
    }

    @Test
    fun `cross protocol fallback refuses wrong language and wrong band`() {
        val wrongLanguage = plan(
            recipe("prog", 1, protocol = "progressive", audio = listOf("Hindi")),
            recipe("hls", 2, protocol = "hls", audio = listOf("English")),
            audio = listOf("Hindi"),
        )
        assertNull(wrongLanguage.crossProtocolDownloadFallback("progressive", 0L))

        val wrongBand = plan(
            recipe("hls", 1, protocol = "hls", audio = listOf("Hindi")),
            recipe("prog", 2, band = "480p", protocol = "progressive", audio = listOf("Hindi")),
            audio = listOf("Hindi"),
        )
        // 480p progressive cannot serve the 720p row.
        assertNull(wrongBand.crossProtocolDownloadFallback("hls", 0L))
    }

    @Test
    fun `hls master covering band and exact progressive size`() {
        val p = plan(
            recipe("hls", 1, band = "1080p", protocol = "hls", audio = listOf("Hindi")),
            recipe(
                "prog", 2, protocol = "progressive", audio = listOf("Hindi"),
                sizeBytes = 900_000_000L,
            ),
            audio = listOf("Hindi"),
        )
        val fallback = p.crossProtocolDownloadFallback("hls", 0L)
        assertEquals("progressive", fallback?.protocol)
        assertEquals(900_000_000L, fallback?.sizeBytes)
        assertTrue(fallback?.sizeExact == true)
        assertFalse(fallback?.sizeApprox == true)
    }

    @Test
    fun `download progressive mint never races hls copy while progressive lives`() = runBlocking {
        val transport = FakeTransport(mapOf(
            "https://example.invalid/bridge-hls" to "<a href=\"https://files.example.invalid/hls.m3u8\">",
            "https://example.invalid/bridge-prog" to "<a href=\"https://files.example.invalid/prog.mp4\">",
        ))
        val attempt = RecipeRunner(transport = transport).mintForDownload(
            plan(recipe("hls", 1, protocol = "hls"), recipe("prog", 2, protocol = "progressive")),
            "progressive",
        )
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("prog", minted.recipe.recipeId)
        assertTrue(transport.asked.none { it.contains("bridge-hls") })
    }
}
