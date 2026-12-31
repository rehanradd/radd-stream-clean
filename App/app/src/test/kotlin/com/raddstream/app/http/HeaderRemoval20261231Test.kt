package com.raddstream.app.http

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipeEngine
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeHttpResponse
import com.raddstream.app.player.recipe.RecipeOutcome
import com.raddstream.app.player.recipe.RecipeTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026 vidbolt device 404: backend template v11 sends
 * output_headers={Referer:"", Sec-Fetch-Dest:"", Origin:...}
 * (empty = REMOVE; atlas CDN 429s any Referer, Origin-only
 * 206). The app dropped the empty markers in sanitize(), then
 * identity refill + correction re-invented Referer and the
 * Sec-Fetch trio. Empty must mean removal end to end: mint,
 * correction, merge, registry, persistence — and never reach
 * the wire as an empty header.
 */
class HeaderRemoval20261231Test {

    private val originOnly = linkedMapOf(
        "Referer" to "",
        "Sec-Fetch-Dest" to "",
        "Origin" to "https://bridge.example.invalid",
        "User-Agent" to "UA",
    )

    @Test
    fun `corrected media headers honour removal and keep markers`() {
        val out = HttpHeaders.correctedMediaHeaders(
            originOnly, "https://cdn.example.invalid/v.mp4",
        )
        // Wire shape: Origin + UA only, no Referer/Sec-Fetch invented.
        assertEquals(
            mapOf(
                "Origin" to "https://bridge.example.invalid",
                "User-Agent" to "UA",
            ),
            HttpHeaders.sanitize(out),
        )
        // Markers survive so the next layer cannot refill them.
        assertEquals("", out["Referer"])
        assertEquals("", out["Sec-Fetch-Dest"])
        assertFalse(out.keys.any { it.equals("Sec-Fetch-Mode", true) })
        assertFalse(out.keys.any { it.equals("Sec-Fetch-Site", true) })
    }

    @Test
    fun `merge removal wins over page identity, later value wins over marker`() {
        val merged = HttpHeaders.merge(
            mapOf(
                "Referer" to "https://page.example.invalid/",
                "Sec-Fetch-Dest" to "iframe",
                "User-Agent" to "UA",
            ),
            mapOf("Origin" to "https://bridge.example.invalid"),
            mapOf("Referer" to "", "Sec-Fetch-Dest" to ""),
        )
        assertEquals(
            mapOf(
                "User-Agent" to "UA",
                "Origin" to "https://bridge.example.invalid",
            ),
            HttpHeaders.sanitize(merged),
        )
        assertEquals("", merged["Referer"])
        val restored = HttpHeaders.merge(
            merged, mapOf("Referer" to "https://fresh.example.invalid/"),
        )
        assertEquals(
            "https://fresh.example.invalid/", restored["Referer"],
        )
    }

    @Test
    fun `removal markers persist through json and registry`() {
        val roundTrip = HttpHeaders.fromJson(HttpHeaders.toJson(originOnly))
        assertEquals("", roundTrip["Referer"])
        assertEquals("", roundTrip["Sec-Fetch-Dest"])
        assertEquals(
            "https://bridge.example.invalid", roundTrip["Origin"],
        )
        val registry = UrlHeaderRegistry()
        registry.register("https://cdn.example.invalid/v.mp4", originOnly)
        val resolved = registry.resolve("https://cdn.example.invalid/v.mp4")
        assertEquals("", resolved["Referer"])
        val corrected = MediaHeaderResolver.resolve(
            uri = "https://cdn.example.invalid/v.mp4",
            activePlayUrl = "https://cdn.example.invalid/v.mp4",
            activeProtocol = "progressive",
            activeHeaders = emptyMap(),
            registry = registry,
        )
        assertFalse(
            HttpHeaders.sanitize(corrected).keys
                .any { it.equals("Referer", true) },
        )
    }

    @Test
    fun `mint honours output removal over recipe page identity`() = runBlocking {
        val recipe = WireRecipe(
            recipeId = "removal-shape", recipeVersion = 1, rank = 1,
            provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            headers = linkedMapOf(
                "Referer" to "https://page.example.invalid/",
                "Sec-Fetch-Dest" to "iframe",
                "User-Agent" to "UA",
            ),
            outputHeaders = originOnly,
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://bridge.example.invalid/v",
                    out = "page",
                    // Probe-step shape: empty step headers remove
                    // the base page identity for this fetch.
                    headers = mapOf(
                        "Referer" to "", "Sec-Fetch-Dest" to "",
                    ),
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://[^ ]+", out = "file_url",
                ),
            ),
        )
        assertEquals(null, recipe.validate())
        var sent: Map<String, String> = emptyMap()
        val transport = object : RecipeTransport {
            override suspend fun fetch(
                request: RecipeHttpRequest,
            ): RecipeHttpResponse {
                sent = request.headers
                return RecipeHttpResponse(
                    200, emptyMap(),
                    "https://cdn.example.invalid/v.mp4",
                )
            }
        }
        val minted = (RecipeEngine().mint(recipe, transport)
            as RecipeOutcome.Minted).minted
        // Step fetch: no Referer/Sec-Fetch value on the wire
        // shape; blank removal markers ride to the transport
        // so Brand UA / session Cookie cannot refill them.
        assertTrue(sent.entries.none {
            it.key.equals("Referer", true) && it.value.isNotBlank()
        })
        assertTrue(sent.entries.none {
            it.key.equals("Sec-Fetch-Dest", true) &&
                it.value.isNotBlank()
        })
        // Final media identity: Origin-only wire shape + markers.
        assertEquals(
            mapOf(
                "Origin" to "https://bridge.example.invalid",
                "User-Agent" to "UA",
            ),
            HttpHeaders.sanitize(minted.headers),
        )
        assertEquals("", minted.headers["Referer"])
        assertTrue(
            HttpHeaders.correctedMediaHeaders(
                minted.headers, minted.fileUrl,
            ).let { HttpHeaders.sanitize(it) }
                .keys.none { it.equals("Referer", true) },
        )
    }
}
