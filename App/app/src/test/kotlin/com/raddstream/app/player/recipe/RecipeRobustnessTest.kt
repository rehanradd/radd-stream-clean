package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.CcSheetPolicy
import com.raddstream.app.player.QualityLadder
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Play-first robustness: half a recipe / half the info must still
 * play. Only a stream link is needed; unknown quality/size/tracks,
 * unknown ops/fields/formats and missing headers never kill a copy.
 */
class RecipeRobustnessTest {

    private class Fake(
        val handler: suspend (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        val requests = ArrayList<RecipeHttpRequest>()
        val asked: List<String> get() = requests.map { it.url }
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            requests += request
            return handler(request)
        }
    }

    private fun ok(body: String) = RecipeHttpResponse(200, emptyMap(), body)
    private fun status(code: Int, body: String = "") =
        RecipeHttpResponse(code, emptyMap(), body)

    private fun bridgeRecipe(
        id: String = "r1",
        rank: Int = 1,
        host: String? = "hostone",
        band: String? = null,
        protocol: String? = null,
        bridge: String = "https://example.invalid/bridge-$id",
    ) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = host,
        band = band, protocol = protocol,
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(type = "get", url = bridge, out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"< ]+",
                out = "file_url",
            ),
        ),
    )

    private fun plan(
        vararg recipes: WireRecipe,
        band: String? = null,
        protocol: String? = null,
    ) = RecipePlan(
        recipes = recipes.toList(), band = band, protocol = protocol,
        serverTimeSeconds = 1_000_100L,
    )

    @Test
    fun `minimal stream-only recipe with no info at all mints`() = runBlocking {
        // No id/version/ttl/proven/band/protocol/size/tracks.
        val recipe = WireRecipe(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/e/1", out = "page"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.m3u8[^\" ]*)", out = "file_url",
                ),
            ),
        )
        val transport = Fake { ok("x https://cdn.example.invalid/v.m3u8?t=1 y") }
        val minted = (RecipeEngine().mint(recipe, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.m3u8?t=1", minted.fileUrl)
        // Referer default from the bridge origin.
        assertEquals("https://example.invalid/", minted.headers["Referer"])
    }

    @Test
    fun `direct literal media step plays without a fetch`() = runBlocking {
        val recipe = WireRecipe(
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/movie.mkv",
                    out = "file_url",
                ),
            ),
        )
        val transport = Fake { status(500) }
        val minted = (RecipeEngine().mint(recipe, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/movie.mkv", minted.fileUrl)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `no-rendition band seed failure retries other tiers`() = runBlocking {
        // todayfiles/filesunny shape: no band truth, t=${band}.
        val recipe = WireRecipe(
            recipeId = "gd", host = "todayfiles",
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/dl?t=\${band}",
                    out = "page",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.mp4)", out = "file_url",
                ),
            ),
        )
        // Only the 480p tier exists: seed retries ask 540p first
        // (gd-family order), so every other tier must 404 for the
        // 480p ask below to be the one that plays.
        val transport = Fake { req ->
            if (req.url.contains("t=480p")) {
                ok("https://files.example.invalid/v480.mp4")
            } else {
                status(404, "no tier")
            }
        }
        val minted = (RecipeEngine().mint(recipe, transport, band = "720p")
            as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v480.mp4", minted.fileUrl)
        assertTrue(transport.asked.any { it.contains("t=480p") })
    }

    @Test
    fun `quality and height seeds bind without band truth`() = runBlocking {
        val recipe = WireRecipe(
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/e?q=\${quality}&h=\${height}" +
                        "&lang=\${language}&f=\${format}",
                    out = "page",
                ),
                WireRecipeStep(type = "extract", out = "file_url"),
            ),
        )
        val transport = Fake { ok("https://files.example.invalid/v.mp4") }
        val outcome = RecipeEngine().mint(recipe, transport, band = "HD")
        assertTrue(outcome is RecipeOutcome.Minted)
        assertTrue(transport.asked.single().contains("q=720p&h=720"))
        assertTrue(transport.asked.single().contains("lang=en&f=mp4"))
    }

    @Test
    fun `unknown optional step and secret header never kill or leak`() = runBlocking {
        val recipe = bridgeRecipe().copy(
            headers = mapOf(
                "Cookie" to "session=secret",
                "Authorization" to "Bearer secret",
                "Referer" to "https://example.invalid/",
            ),
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/bridge-r1", out = "page"),
                WireRecipeStep(type = "eval", out = "junk"),
                WireRecipeStep(type = "mystery_op", out = "also_junk"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.mp4)", out = "file_url",
                ),
            ),
        )
        val transport = Fake { ok("https://files.example.invalid/v.mp4") }
        val outcome = RecipeEngine().mint(recipe, transport)
        assertTrue(outcome is RecipeOutcome.Minted)
        val sent = transport.requests.single().headers
        assertTrue(sent.keys.none { it.equals("cookie", true) })
        assertTrue(sent.keys.none { it.equals("authorization", true) })
    }

    @Test
    fun `unknown op the stream depends on fails only that copy`() = runBlocking {
        val recipe = WireRecipe(
            steps = listOf(WireRecipeStep(type = "dispatch", out = "file_url")),
        )
        val outcome = RecipeEngine().mint(recipe, Fake { ok("x") })
        assertTrue(outcome is RecipeOutcome.Failed)
    }

    @Test
    fun `step content and encoding aliases mint`() = runBlocking {
        val encoded = java.util.Base64.getEncoder()
            .encodeToString("https://files.example.invalid/v.m3u8".toByteArray())
        val recipe = WireRecipe(
            steps = listOf(
                WireRecipeStep(
                    type = "fetch", url = "https://example.invalid/api",
                    method = "POST", contentType = "application/json",
                    body = """{"id":"1","api_key":"drop-me"}""", out = "page",
                ),
                WireRecipeStep(
                    type = "regex", from = "page",
                    pattern = "\"link\":\"([^\"]+)\"", out = "raw",
                ),
                WireRecipeStep(
                    type = "decode", from = "raw", encoding = "b64",
                    out = "file_url",
                ),
            ),
        )
        val transport = Fake { req ->
            assertTrue(req.jsonBody?.contains("api_key") != true)
            ok("""{"link":"$encoded"}""")
        }
        val minted = (RecipeEngine().mint(recipe, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.m3u8", minted.fileUrl)
    }

    @Test
    fun `template defaults and unbound query params are dropped`() = runBlocking {
        val recipe = WireRecipe(
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/e?t={{quality:-720p}}" +
                        "&x=\${missing:-safe}&token=\${unbound_token}",
                    out = "page",
                ),
                WireRecipeStep(type = "extract", out = "file_url"),
            ),
        )
        val transport = Fake { ok("https://files.example.invalid/v.mp4") }
        assertTrue(RecipeEngine().mint(recipe, transport) is RecipeOutcome.Minted)
        val asked = transport.asked.single()
        assertTrue(asked.contains("t=720p"))
        assertTrue(asked.contains("x=safe"))
        assertFalse(asked.contains("token="))
    }

    @Test
    fun `relative and protocol-relative stream urls resolve`() = runBlocking {
        for (body in listOf(
            "//cdn.example.invalid/v.m3u8",
            "/files/v 1.mp4",
        )) {
            val recipe = WireRecipe(
                steps = listOf(
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/e/1",
                        out = "page",
                    ),
                    WireRecipeStep(type = "extract", out = "file_url"),
                ),
            )
            val minted = (RecipeEngine().mint(recipe, Fake { ok(body) })
                as RecipeOutcome.Minted).minted
            assertTrue(minted.fileUrl, minted.fileUrl.startsWith("https://"))
            assertFalse(minted.fileUrl.contains(" "))
        }
    }

    @Test
    fun `missing or bad extract pattern still finds the media url`() = runBlocking {
        for (pattern in listOf(null, "[bad(", "nothing-matches-this")) {
            val recipe = WireRecipe(
                steps = listOf(
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/e",
                        out = "page",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = pattern, out = "file_url",
                    ),
                ),
            )
            val transport = Fake {
                ok("<html>" + "x".repeat(100) +
                    " https://files.example.invalid/v.mkv </html>")
            }
            assertTrue(
                pattern.toString(),
                RecipeEngine().mint(recipe, transport) is RecipeOutcome.Minted,
            )
        }
    }

    @Test
    fun `error page carrying the link still mints, 429 skips copy`() = runBlocking {
        val recipe = bridgeRecipe()
        val withLink = Fake {
            status(403, "<html>" + "y".repeat(100) +
                " https://files.example.invalid/v.mp4 </html>")
        }
        assertTrue(RecipeEngine().mint(recipe, withLink) is RecipeOutcome.Minted)
        val limited = Fake { status(429, "slow down") }
        val failed = RecipeEngine().mint(recipe, limited) as RecipeOutcome.Failed
        assertEquals(429, failed.failure.httpStatus)
    }

    @Test
    fun `header defaults ride mint steps`() = runBlocking {
        val recipe = WireRecipe(
            steps = listOf(
                WireRecipeStep(
                    type = "post", url = "https://api.example.invalid/v1",
                    fields = mapOf("id" to "1", "password" to "drop"),
                    out = "page",
                ),
                WireRecipeStep(type = "extract", out = "file_url"),
            ),
        )
        val transport = Fake { ok("https://files.example.invalid/v.mp4") }
        assertTrue(RecipeEngine().mint(recipe, transport) is RecipeOutcome.Minted)
        val req = transport.requests.single()
        assertEquals("https://api.example.invalid/", req.headers["Referer"])
        assertEquals("https://api.example.invalid", req.headers["Origin"])
        assertNotNull(req.headers["Accept"])
        assertFalse(req.formFields.orEmpty().containsKey("password"))
    }

    @Test
    fun `best plus two then more copies until one plays`() = runBlocking {
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-r4") ->
                    ok("<a href=\"https://files.example.invalid/four.mp4\">")
                req.url.startsWith("https://files.example.invalid/") ->
                    status(206, "x")
                else -> status(403, "forbidden")
            }
        }
        val attempt = RecipeRunner(transport = transport).mintForPlay(
            plan(
                bridgeRecipe("r1", 1), bridgeRecipe("r2", 2),
                bridgeRecipe("r3", 3), bridgeRecipe("r4", 4),
                bridgeRecipe("r5", 5),
            ),
        )
        assertEquals(
            "r4",
            (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
    }

    @Test
    fun `no-quality copy is forced fallback when quality copy fails`() = runBlocking {
        val quality = bridgeRecipe("q", 1, band = "720p", protocol = "progressive")
        val noQuality = bridgeRecipe("nq", 2, band = "480p", protocol = "progressive")
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-nq") ->
                    ok("https://files.example.invalid/low.mp4")
                req.url.startsWith("https://files.example.invalid/") ->
                    status(206, "x")
                else -> status(404, "gone")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(quality, noQuality, band = "720p"))
        assertEquals(
            "nq",
            (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
    }

    @Test
    fun `unknown protocol copy is forced fallback tier not dropped`() {
        // Band mismatch + unknown protocol: not a tier-1 cover, but
        // the runner tier-2 fallback still plays it (see
        // no-quality forced fallback test). Unknown band covers.
        val recipe = bridgeRecipe("u", 1, band = "1080p", protocol = null)
        assertFalse(plan(recipe, band = "480p").coversBand(recipe, "480p"))
        val noBand = bridgeRecipe("n", 1, band = null, protocol = null)
        assertTrue(plan(noBand, band = "480p").coversBand(noBand, "480p"))
        val progressive = bridgeRecipe("p", 1, band = "1080p", protocol = "progressive")
        assertFalse(plan(progressive, band = "480p").coversBand(progressive, "480p"))
    }

    @Test
    fun `missing ttl is not stale and stale copy is last resort`() = runBlocking {
        val unknownTtl = bridgeRecipe("u", 1).copy(
            provenAt = null, recipeTtlSeconds = null, mintTtlSeconds = null,
        )
        assertFalse(unknownTtl.isStale(1_000_100L))
        val freshDead = bridgeRecipe("f", 1)
        val staleAlive = bridgeRecipe("s", 2)
            .copy(provenAt = 1_000_000L - 2 * 86_400L)
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-s") ->
                    ok("https://files.example.invalid/stale.mp4")
                req.url.startsWith("https://files.example.invalid/") ->
                    status(206, "x")
                else -> status(403, "forbidden")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(freshDead, staleAlive))
        assertEquals(
            "s",
            (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
    }

    @Test
    fun `probe 403 expired refreshes mint once then plays`() = runBlocking {
        var bridgeHits = 0
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-r1") -> {
                    bridgeHits++
                    ok("https://files.example.invalid/v$bridgeHits.mp4")
                }
                req.url.endsWith("v1.mp4") -> status(403, "expired")
                else -> status(206, "x")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(bridgeRecipe("r1", 1)))
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("https://files.example.invalid/v2.mp4", minted.fileUrl)
        assertEquals(2, bridgeHits)
    }

    @Test
    fun `probe 429 skips copy without retry, html mp4 never crowns`() = runBlocking {
        var r1Bridge = 0
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-r1") -> {
                    r1Bridge++
                    ok("https://files.example.invalid/one.mp4")
                }
                req.url.contains("bridge-r2") ->
                    ok("https://files.example.invalid/two.mkv")
                req.url.endsWith("one.mp4") -> status(429, "limited")
                else -> status(206, "x")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(plan(bridgeRecipe("r1", 1), bridgeRecipe("r2", 2)))
        assertEquals(
            "r2",
            (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
        assertEquals(1, r1Bridge)

        val htmlTransport = Fake { req ->
            when {
                req.url.contains("bridge-r1") ->
                    ok("https://files.example.invalid/one.mp4")
                req.url.contains("bridge-r2") ->
                    ok("https://files.example.invalid/two.mkv")
                req.url.endsWith("one.mp4") ->
                    ok("<!doctype html><html>error</html>")
                else -> status(206, "x")
            }
        }
        val htmlAttempt = RecipeRunner(transport = htmlTransport)
            .mintForPlay(plan(bridgeRecipe("r1", 1), bridgeRecipe("r2", 2)))
        assertEquals(
            "r2",
            (htmlAttempt as RecipeRunner.MintAttempt.Minted)
                .minted.recipe.recipeId,
        )
    }

    @Test
    fun `slow mint times out and fallback plays`() = runBlocking {
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-r1") -> {
                    delay(5_000)
                    ok("https://files.example.invalid/slow.mp4")
                }
                req.url.contains("bridge-r2") ->
                    ok("https://files.example.invalid/fast.mp4")
                else -> status(206, "x")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForPlay(
                plan(bridgeRecipe("r1", 1), bridgeRecipe("r2", 2)),
                perRecipeTimeoutMs = 400L,
            )
        assertEquals(
            "r2",
            (attempt as RecipeRunner.MintAttempt.Minted).minted.recipe.recipeId,
        )
    }

    @Test
    fun `remint carries the plan band for no-band gd copy`() = runBlocking {
        val recipe = WireRecipe(
            recipeId = "gd", host = "filesunny",
            steps = listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/dl?t=\${band}",
                    out = "page",
                ),
                WireRecipeStep(type = "extract", out = "file_url"),
            ),
        )
        val transport = Fake { req ->
            if (req.url.contains("t=720p")) {
                ok("https://files.example.invalid/v.mp4")
            } else if (req.url.startsWith("https://files.example.invalid/")) {
                status(206, "x")
            } else status(404, "unbound tier")
        }
        val minted = RecipeRunner(transport = transport)
            .reMint(plan(recipe, band = "720p"), recipe)
        assertNotNull(minted)
        assertTrue(transport.asked.any { it.contains("t=720p") })
    }

    @Test
    fun `debug force-fail excludes best host, release untouched`() = runBlocking {
        val recipes = listOf(
            bridgeRecipe("r1", 1, host = "vidrift"),
            bridgeRecipe("r2", 2, host = "vidout"),
        )
        try {
            DebugForceFail.setExcludedHosts(listOf("vidrift"), debugBuild = true)
            assertEquals(
                listOf("r2"),
                DebugForceFail.filter(recipes, debugBuild = true)
                    .map { it.recipeId },
            )
            // Release path ignores the toggle completely.
            assertEquals(2, DebugForceFail.filter(recipes, debugBuild = false).size)
            val transport = Fake { req ->
                when {
                    req.url.contains("bridge-r2") ->
                        ok("https://files.example.invalid/two.mp4")
                    req.url.startsWith("https://files.example.invalid/") ->
                        status(206, "x")
                    else -> ok("https://files.example.invalid/one.mp4")
                }
            }
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan(*recipes.toTypedArray()))
            // In a debug unit build the excluded host never mints;
            // the fallback copy plays (forced-fallback proof).
            assertEquals(
                "r2",
                (attempt as RecipeRunner.MintAttempt.Minted)
                    .minted.recipe.recipeId,
            )
            assertTrue(transport.asked.none { it.contains("bridge-r1") })
        } finally {
            DebugForceFail.clear()
        }
    }

    @Test
    fun `unknown quality size tracks rung still plays, tracks unknown not none`() {
        val scope = QualityLadder.from(
            OptionGroup(
                tiers = listOf(
                    LadderTier(
                        band = "",
                        link = null,
                        recipes = listOf(bridgeRecipe("r1", 1)),
                    ),
                ),
            ),
        )
        val option = scope.options.single()
        assertEquals("unknown", option.band)
        assertEquals("Quality unknown", option.title)
        assertTrue(option.playsHere)
        assertNotNull(option.recipePlan)
        assertTrue(!option.detailLine.contains("Size unknown"))
        val cc = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0,
            subtitleTruth = "unknown",
        )
        assertTrue(cc.rows.contains(CcSheetPolicy.Row.CHECKING))
        assertFalse(cc.provenNone)
    }

    @Test
    fun `download unknown protocol copy is fallback not dropped`() = runBlocking {
        val recipe = bridgeRecipe("u", 1, protocol = null)
        val transport = Fake { req ->
            if (req.url.contains("bridge-u")) {
                ok("https://files.example.invalid/v.mp4")
            } else status(206, "x")
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(recipe, protocol = "progressive"), "progressive")
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
    }

    // DASH protocol gate: no DASH saver exists, so a download
    // mint never crowns DASH — labelled, body-proven, or mixed.
    // Play is unchanged: DASH still mints/probes ready there.

    @Test
    fun `hls download mint over dash only copies fails without minting`() = runBlocking {
        val dash = bridgeRecipe("d", 1, protocol = "dash")
        val transport = Fake { ok("https://files.example.invalid/manifest.mpd") }
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(dash, protocol = "dash"), "hls")
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
        val failures = (attempt as RecipeRunner.MintAttempt.AllFailed).failures
        assertEquals(listOf("d"), failures.map { it.recipeId })
        assertTrue(failures.single().failure.detail.orEmpty()
            .contains("dash manifest not downloadable"))
        // Filtered before mint/probe: no bridge was ever asked.
        assertTrue(transport.requests.isEmpty())
        // A dash want itself has no saver wave either.
        val dashWant = RecipeRunner(transport = transport)
            .mintForDownload(plan(dash, protocol = "dash"), "dash")
        assertTrue(dashWant is RecipeRunner.MintAttempt.AllFailed)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun `extensionless mpd body fails progressive download probe but plays`() = runBlocking {
        val recipe = bridgeRecipe("p", 1, protocol = "progressive")
        val transport = Fake { req ->
            if (req.url.contains("bridge-p")) {
                // Extensionless endpoint: the label says file,
                // the body proves DASH.
                ok("https://files.example.invalid/stream")
            } else {
                ok("<?xml version=\"1.0\"?><MPD type=\"static\"></MPD>")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(recipe, protocol = "progressive"), "progressive")
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
        val failures = (attempt as RecipeRunner.MintAttempt.AllFailed).failures
        assertTrue(failures.any {
            it.failure.detail.orEmpty()
                .contains("dash manifest not downloadable")
        })
        // Same copy still plays: the gate is download-only.
        val play = RecipeRunner(transport = transport)
            .mintForPlay(plan(recipe, protocol = "progressive"))
        assertTrue(play is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `mixed hls and dash download mint saves the hls copy`() = runBlocking {
        val dash = bridgeRecipe("d", 1, protocol = "dash")
        val hls = bridgeRecipe("h", 2, protocol = "hls")
        val transport = Fake { req ->
            when {
                req.url.contains("bridge-d") ->
                    ok("https://files.example.invalid/manifest.mpd")
                req.url.contains("bridge-h") ->
                    ok("https://files.example.invalid/master.m3u8")
                req.url.endsWith(".m3u8") -> ok("#EXTM3U\n#EXT-X-ENDLIST")
                else -> ok("<MPD></MPD>")
            }
        }
        val attempt = RecipeRunner(transport = transport)
            .mintForDownload(plan(dash, hls, protocol = "dash"), "hls")
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("h", minted.recipe.recipeId)
        assertTrue(minted.fileUrl.endsWith(".m3u8"))
        // The dash copy was never minted/probed for the download.
        assertFalse(transport.asked.any { it.contains("bridge-d") })
    }
}
