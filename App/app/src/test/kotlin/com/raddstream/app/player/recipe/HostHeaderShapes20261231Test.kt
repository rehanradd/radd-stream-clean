package com.raddstream.app.player.recipe

import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Host-results JSON shapes (31 Dec 2026, owned fixtures only):
 * - a CDN 429s any Referer, Origin-only answers 206;
 * - an HLS master/variant/segment chain proved with
 *   Referer+Origin and no Sec-Fetch, while correction invents
 *   a Sec-Fetch trio;
 * - a candidate page carries several candidate links, the
 *   first final signed URL answers 400, the next candidate
 *   answers 206 (match_index + optional-group fallback).
 * No host proof is claimed; these pin the generic engine.
 */
class HostHeaderShapes20261231Test {

    private fun plan(recipe: WireRecipe) = RecipePlan(
        recipes = listOf(recipe), serverTimeSeconds = 1_000_100L,
    )

    private fun baseRecipe(
        headers: Map<String, String>,
        steps: List<WireRecipeStep>,
        protocol: String = "progressive",
    ) = WireRecipe(
        recipeId = "shape", recipeVersion = 1, rank = 1,
        protocol = protocol,
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        headers = headers,
        steps = steps,
    )

    @Test
    fun `referer poison 429 retries origin only and crowns markers`() =
        runBlocking {
            val recipe = baseRecipe(
                headers = mapOf(
                    "User-Agent" to "TestUA/1.0",
                    "Referer" to "https://bridge.example.invalid/",
                    "Origin" to "https://bridge.example.invalid",
                ),
                steps = listOf(
                    WireRecipeStep(
                        type = "get",
                        url = "https://bridge.example.invalid/one",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern =
                            "https://cdn\\.example\\.invalid/[^\"<]+",
                        out = "file_url",
                    ),
                ),
            )
            var mediaFetches = 0
            val transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse =
                    if (request.url.startsWith(
                            "https://cdn.example.invalid/",
                        )
                    ) {
                        mediaFetches++
                        val hasReferer = request.headers.entries.any {
                            it.key.equals("Referer", true) &&
                                it.value.isNotBlank()
                        }
                        val hasOrigin = request.headers.entries.any {
                            it.key.equals("Origin", true) &&
                                it.value.isNotBlank()
                        }
                        if (hasReferer) {
                            RecipeHttpResponse(429, emptyMap(), "slow")
                        } else if (hasOrigin) {
                            RecipeHttpResponse(206, emptyMap(), "x")
                        } else {
                            RecipeHttpResponse(403, emptyMap(), "no")
                        }
                    } else {
                        RecipeHttpResponse(
                            200, emptyMap(),
                            """{"url":"https://cdn.example.invalid/movie.mp4"}""",
                        )
                    }
            }
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(recipe))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            // Corrected identity 429, Origin-only shape 206.
            assertEquals(2, mediaFetches)
            val wire = HttpHeaders.sanitize(minted.headers)
            assertFalse(wire.keys.any { it.equals("Referer", true) })
            assertFalse(
                wire.keys.any {
                    it.lowercase().startsWith("sec-fetch-")
                },
            )
            assertEquals(
                "https://bridge.example.invalid", wire["Origin"],
            )
            // Removal markers ride so correction cannot refill.
            assertEquals("", minted.headers["Referer"])
            assertEquals("", minted.headers["Sec-Fetch-Dest"])
            val corrected = HttpHeaders.correctedMediaHeaders(
                minted.headers, minted.fileUrl,
            )
            assertFalse(
                HttpHeaders.sanitize(corrected).keys
                    .any { it.equals("Referer", true) },
            )
        }

    @Test
    fun `hls exact referer origin shape retries without sec fetch`() =
        runBlocking {
            val recipe = baseRecipe(
                headers = mapOf(
                    "User-Agent" to "TestUA/1.0",
                    "Referer" to "https://bridge.example.invalid/",
                    "Origin" to "https://bridge.example.invalid",
                ),
                protocol = "hls",
                steps = listOf(
                    WireRecipeStep(
                        type = "get",
                        url = "https://bridge.example.invalid/one",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern =
                            "https://bridge\\.example\\.invalid/playlist/[^\"<]+",
                        out = "file_url",
                    ),
                ),
            )
            val transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse {
                    val hasSecFetch = request.headers.entries.any {
                        it.key.lowercase().startsWith("sec-fetch-") &&
                            it.value.isNotBlank()
                    }
                    return when {
                        request.url.endsWith("/one") ->
                            RecipeHttpResponse(
                                200, emptyMap(),
                                """{"url":"https://bridge.example.invalid/playlist/1?token=x"}""",
                            )
                        hasSecFetch ->
                            RecipeHttpResponse(403, emptyMap(), "no")
                        request.url.contains("/playlist/1") ->
                            RecipeHttpResponse(
                                200, emptyMap(),
                                "#EXTM3U\n" +
                                    "#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1280x720\n" +
                                    "variant.m3u8\n",
                            )
                        request.url.endsWith("variant.m3u8") ->
                            RecipeHttpResponse(
                                200, emptyMap(),
                                "#EXTM3U\n#EXTINF:4,\nseg.ts\n" +
                                    "#EXT-X-ENDLIST\n",
                            )
                        request.url.endsWith("seg.ts") ->
                            RecipeHttpResponse(206, emptyMap(), "x")
                        else -> RecipeHttpResponse(
                            404, emptyMap(), "missing",
                        )
                    }
                }
            }
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(recipe))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            val wire = HttpHeaders.sanitize(minted.headers)
            assertEquals(
                "https://bridge.example.invalid/", wire["Referer"],
            )
            assertEquals(
                "https://bridge.example.invalid", wire["Origin"],
            )
            assertFalse(
                wire.keys.any {
                    it.lowercase().startsWith("sec-fetch-")
                },
            )
            assertEquals("", minted.headers["Sec-Fetch-Dest"])
        }

    @Test
    fun `candidate match index falls through expired 400 candidate`() =
        runBlocking {
            val steps = ArrayList<WireRecipeStep>()
            steps += WireRecipeStep(
                type = "get",
                url = "https://drive.example.invalid/one",
                out = "page",
            )
            for (i in 0..1) {
                steps += WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern =
                        "https://cand\\.example\\.invalid/c\\d+",
                    matchIndex = i,
                    out = "cand$i", optional = true,
                )
                steps += WireRecipeStep(
                    type = "get", url = "\${cand$i}",
                    out = "candpage$i", optional = true,
                )
                steps += WireRecipeStep(
                    type = "extract", from = "candpage$i.body",
                    pattern =
                        "https://cdn\\.example\\.invalid/[^\"<]+",
                    out = "file_url", optional = true,
                )
            }
            val recipe = baseRecipe(
                headers = mapOf("User-Agent" to "TestUA/1.0"),
                steps = steps,
            )
            assertEquals(null, recipe.validate())
            val transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse = when (request.url) {
                    "https://drive.example.invalid/one" ->
                        RecipeHttpResponse(
                            200, emptyMap(),
                            "https://cand.example.invalid/c0 " +
                                "https://cand.example.invalid/c1",
                        )
                    "https://cand.example.invalid/c0" ->
                        RecipeHttpResponse(
                            200, emptyMap(),
                            "https://cdn.example.invalid/dead.mkv",
                        )
                    "https://cand.example.invalid/c1" ->
                        RecipeHttpResponse(
                            200, emptyMap(),
                            "https://cdn.example.invalid/live.mkv",
                        )
                    "https://cdn.example.invalid/dead.mkv" ->
                        RecipeHttpResponse(400, emptyMap(), "expired")
                    "https://cdn.example.invalid/live.mkv" ->
                        RecipeHttpResponse(206, emptyMap(), "x")
                    else -> RecipeHttpResponse(
                        404, emptyMap(), "missing",
                    )
                }
            }
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(recipe))
            val minted =
                (attempt as RecipeRunner.MintAttempt.Minted).minted
            assertEquals(
                "https://cdn.example.invalid/live.mkv",
                minted.fileUrl,
            )
            assertEquals(1, minted.boundOptionalGroup)
            assertTrue(minted.optionalGroupCount == 2)
        }
}
