package com.raddstream.app.network.models

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hybrid recipe engine wire shapes (spec `hybrid-recipe-wire-spec-20261210.md`, App/AGENTS.md
 * §13.7): one JSON deserialization test per new data class. The fixture is the shape /play
 * sends — `recipes`, `server_time`, `report_endpoint`, `recommended_recipe_id` — plus the
 * validation rules the engine pins without a device.
 */
class RecipeWireTest {

    private val gson = Gson()

    private val recipeJson = """
        {
          "recipe_id": "r-xcloud-1",
          "recipe_version": 1,
          "rank": 1,
          "host": "xcloud",
          "band": "1080p",
          "proven_at": 1765400000,
          "recipe_ttl_seconds": 86400,
          "mint_ttl_seconds": 300,
          "max_attempts": 2,
          "resume_supported": true,
          "headers": {"Referer": "https://example.invalid/"},
          "steps": [
            {"step": 1, "type": "get", "url": "https://example.invalid/bridge", "out": "page"},
            {"step": 2, "type": "extract", "from": "page.body",
             "pattern": "https://[a-z0-9.-]+/file\\.mp4", "out": "file_url"}
          ]
        }
    """.trimIndent()

    private fun validRecipe() = WireRecipe(
        recipeId = "r-1",
        recipeVersion = 1,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"),
            WireRecipeStep(type = "extract", from = "page.body", pattern = "https://.+", out = "file_url"),
        ),
    )

    @Test
    fun `a recipe decodes with its steps and headers`() {
        val recipe = gson.fromJson(recipeJson, WireRecipe::class.java)
        assertEquals("r-xcloud-1", recipe.recipeId)
        assertEquals(1, recipe.recipeVersion)
        assertEquals(1, recipe.rank)
        assertEquals("1080p", recipe.band)
        assertEquals(1_765_400_000L, recipe.provenAt)
        assertEquals(86_400L, recipe.recipeTtlSeconds)
        assertEquals(300L, recipe.mintTtlSeconds)
        assertEquals(2, recipe.maxAttempts)
        assertEquals(true, recipe.resumeSupported)
        assertEquals("https://example.invalid/", recipe.headers["Referer"])
        assertEquals(2, recipe.steps.size)
        assertEquals("get", recipe.steps[0].type)
        assertEquals("page", recipe.steps[0].out)
        assertEquals("extract", recipe.steps[1].type)
        assertEquals("page.body", recipe.steps[1].from)
        assertNull(recipe.validate())
    }

    @Test
    fun `a play response decodes its recipes and clock`() {
        val json = """
            {
              "playable": true, "release_id": 555,
              "recipes": [$recipeJson],
              "server_time": 1765400100,
              "report_endpoint": "/api/v2/recipe/report",
              "recommended_recipe_id": "r-xcloud-1",
              "stream_candidates": []
            }
        """.trimIndent()
        val response = gson.fromJson(json, WirePlayResponse::class.java)
        assertEquals(1, response.recipes.size)
        assertEquals("r-xcloud-1", response.recipes[0].recipeId)
        assertEquals(1_765_400_100L, response.serverTime)
        assertEquals("/api/v2/recipe/report", response.reportEndpoint)
        assertEquals("r-xcloud-1", response.recommendedRecipeId)
    }

    @Test
    fun `a report carries ids only, never a url`() {
        val report = WireRecipeReport(
            deviceId = "d_0123456789abcdef",
            appVersion = "3381",
            recipeId = "r-xcloud-1",
            releaseId = 555L,
            band = "1080p",
            outcome = "failed",
            errorClass = "http_status",
            failedStep = 1,
            httpStatus = 403,
            elapsedMs = 812L,
            attemptedAt = 1_765_400_100L,
            mintedOk = false,
        )
        val json = gson.toJson(report)
        assertTrue(json.contains("\"recipe_id\":\"r-xcloud-1\""))
        assertTrue(json.contains("\"error_class\":\"http_status\""))
        assertTrue(json.contains("\"failed_step\":1"))
        assertFalse(json.contains("http://"))
        assertFalse(json.contains("https://"))
        val decoded = gson.fromJson(json, WireRecipeReport::class.java)
        assertEquals(report, decoded)
    }

    @Test
    fun `validate rejects a missing recipe id and too many steps`() {
        assertEquals("missing recipe_id", validRecipe().copy(recipeId = null).validate())
        assertEquals("missing recipe_id", validRecipe().copy(recipeId = "  ").validate())
        // 3864: cap is 12 now (V-Cloud chain); 13 still refuses.
        val many = validRecipe().copy(
            steps = (1..13).map { WireRecipeStep(type = "delay", ms = 100L) },
        )
        assertEquals("too many steps (13)", many.validate())
    }

    @Test
    fun `validate rejects a cookie header and an embedded file url`() {
        val cookie = validRecipe().copy(headers = mapOf("Cookie" to "session=abc"))
        assertTrue(cookie.validate()?.contains("forbidden header") == true)
        val embedded = validRecipe().copy(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/movie.mp4", out = "page"),
            ),
        )
        assertTrue(embedded.validate()?.contains("file") == true)
    }

    @Test
    fun `validate rejects an unknown step type and a bad regex`() {
        val unknown = validRecipe().copy(
            steps = listOf(WireRecipeStep(type = "teleport", url = "https://example.invalid/")),
        )
        assertTrue(unknown.validate()?.contains("unknown type") == true)
        val badRegex = validRecipe().copy(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"),
                WireRecipeStep(type = "extract", from = "page.body", pattern = "([", out = "file_url"),
            ),
        )
        assertTrue(badRegex.validate()?.contains("bad regex") == true)
    }

    @Test
    fun `validate rejects token bearer and key x-headers but keeps plain x-headers`() {
        for (name in listOf("X-Refresh-Token", "X-Bearer", "X-Service-Key", "X-Csrf-Token")) {
            val r = validRecipe().copy(outputHeaders = mapOf(name to "v"))
            assertTrue(name, r.validate() != null)
        }
        val ok = validRecipe().copy(
            outputHeaders = mapOf("X-Requested-With" to "XMLHttpRequest", "X-Custom" to "1"),
        )
        assertNull(ok.validate())
    }

    @Test
    fun `validate rejects secret header pick and template header value`() {
        for (from in listOf("page.headers.Set-Cookie", "page.headers.Authorization", "page.headers.X-Access-Token")) {
            val r = validRecipe().copy(
                steps = listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"),
                    WireRecipeStep(type = "extract", from = from, pattern = "(.+)", out = "file_url"),
                ),
            )
            assertTrue(from, r.validate() != null)
        }
        val location = validRecipe().copy(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"),
                WireRecipeStep(type = "extract", from = "page.headers.Location", pattern = "(.+)", out = "file_url"),
            ),
        )
        assertNull(location.validate())
        val templated = validRecipe().copy(outputHeaders = mapOf("Referer" to "\${token}"))
        assertTrue(templated.validate()?.contains("template") == true)
    }

    @Test
    fun `validate rejects glued and reseparated secret x-header spellings`() {
        for (name in listOf(
            "X-Token2", "X-Mytoken", "X-Key2", "X-Bearer2", "X-Csrf",
            "X-Jwt", "X-Signature", "X_Token", "X.Token",
        )) {
            val r = validRecipe().copy(outputHeaders = mapOf(name to "v"))
            assertTrue(name, r.validate() != null)
            assertTrue(name, WireRecipe.isSecretHeaderName(name))
        }
        for (from in listOf("page.headers.X-Token2", "page.headers.X_Token")) {
            val r = validRecipe().copy(
                steps = listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"),
                    WireRecipeStep(type = "extract", from = from, pattern = "(.+)", out = "file_url"),
                ),
            )
            assertTrue(from, r.validate() != null)
        }
    }

    @Test
    fun `unknown ops safe-skip as invalid, never execute`() {
        for (type in listOf("template", "json_pick", "header_pick", "cookie_pick")) {
            val r = validRecipe().copy(steps = listOf(WireRecipeStep(type = type, out = "file_url")))
            assertTrue(type, r.validate()?.contains("unknown type") == true)
        }
        // Dispatch is a census op now: bare (no child/url) is
        // invalid by name, platform+code is a valid shape.
        val bare = validRecipe().copy(
            steps = listOf(WireRecipeStep(type = "dispatch", out = "file_url")),
        )
        assertTrue(bare.validate()?.contains("dispatch") == true)
        val child = validRecipe().copy(
            steps = listOf(
                WireRecipeStep(
                    type = "dispatch", platform = "childhost",
                    code = "abc", out = "page",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://.+", out = "file_url",
                ),
            ),
        )
        assertNull(child.validate())
    }

    @Test
    fun `staleness uses the server clock, never the device clock`() {
        val recipe = validRecipe()
        assertFalse(recipe.isStale(serverTimeSeconds = 1_000_000L + 86_400L))
        assertTrue(recipe.isStale(serverTimeSeconds = 1_000_000L + 86_401L))
        // Unknown ttl/proven is not stale (play-first); only a
        // proven expiry is stale, and even then it is last resort.
        assertFalse(recipe.copy(recipeTtlSeconds = null).isStale(1_000_000L))
        assertFalse(recipe.copy(provenAt = null).isStale(1_000_000L))
    }
}
