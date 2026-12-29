package com.raddstream.app.player.recipe

import com.google.gson.Gson
import com.raddstream.app.data.PlaybackBeacon
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.PlaybackBeaconRecorder
import com.raddstream.app.player.PlaybackErrorClass
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackMediaItemFactory
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PrintInfo
import com.raddstream.app.player.recipeSubtitleTracks
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team C reader audit 24 Dec 2026 (APK4430: many videos, one played).
 * Every recipe shape variant found in code/fixtures: absent/null
 * collections, unknown optional op, redirect host change on HLS legs,
 * separate/default audio, subtitle leg, init segment, progressive
 * empty/moov head, band empty/unknown, header-registry poisoning,
 * cache-key poisoning, beacon class+status, wave-2 blank ids.
 * Host labels are shapes only — a pass here is NOT host play proof.
 */
class RecipeReaderAudit20261224Test {

    private class Fake(
        val handler: (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            return handler(request)
        }
    }

    private fun ok(body: String) = RecipeHttpResponse(200, emptyMap(), body)
    private fun status(code: Int, body: String = "", location: String? = null) =
        RecipeHttpResponse(
            code,
            if (location == null) emptyMap() else mapOf("Location" to listOf(location)),
            body,
        )

    private fun bridge(id: String, file: String, host: String = "shapehost") = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = 1, host = host,
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L, mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(type = "get", url = "https://bridge.example.invalid/$id", out = "page"),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://[^\" ]+", out = "file_url",
            ),
        ),
    ).let { it to file }

    private fun planOf(vararg pairs: Pair<WireRecipe, String>, band: String? = null) =
        RecipePlan(
            recipes = pairs.map { it.first }, band = band,
            serverTimeSeconds = 1_000_100L,
        ) to pairs.associate { "https://bridge.example.invalid/${it.first.recipeId}" to it.second }

    // ── Absent / null collections (Gson bypasses Kotlin defaults) ──

    @Test
    fun `absent headers output_headers options tracks never crash mint or readers`() = runBlocking {
        val json = """
            {"recipe_id":"r1","recipe_version":1,"rank":1,"host":"shapehost",
             "proven_at":1000000,"recipe_ttl_seconds":86400,"mint_ttl_seconds":300,
             "steps":[{"type":"get","url":"https://bridge.example.invalid/r1","out":"page"},
                      {"type":"extract","from":"page.body","pattern":"https://[^ ]+","out":"file_url"}]}
        """.trimIndent()
        val recipe = Gson().fromJson(json, WireRecipe::class.java)
        // Readers that used to NPE on the null collections:
        assertTrue(recipeSubtitleTracks(recipe).isEmpty())
        assertTrue(RecipePlan(listOf(recipe)).coversBand(recipe, "720p"))
        assertTrue(RecipePlan(listOf(recipe)).matchesAudioLanguage(recipe))
        val transport = Fake { ok("https://cdn.example.invalid/v.mp4") }
        val minted = (RecipeEngine().mint(recipe, transport) as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.mp4", minted.fileUrl)
        assertEquals("https://bridge.example.invalid/", minted.headers["Referer"])
    }

    @Test
    fun `explicit null collections and null elements are dropped not fatal`() = runBlocking {
        val json = """
            {"recipe_id":"r2","headers":null,"output_headers":null,
             "quality_options":[null,{"band":"720p","audio_tracks":null,
               "subtitle_tracks":[null],"audio_languages":null}],
             "audio_tracks":null,"subtitle_tracks":[null],"band_map":null,
             "steps":[{"type":"get","url":"https://bridge.example.invalid/r2","out":"page","headers":null},
                      null,
                      {"type":"extract","from":"page.body","pattern":"https://[^ ]+","out":"file_url"}]}
        """.trimIndent()
        val recipe = Gson().fromJson(json, WireRecipe::class.java)
        val transport = Fake { ok("https://cdn.example.invalid/v.m3u8") }
        val outcome = RecipeEngine().mint(recipe, transport, band = "720p")
        assertTrue(outcome is RecipeOutcome.Minted)
        assertTrue(recipeSubtitleTracks(recipe).isEmpty())
    }

    @Test
    fun `null header values never crash sanitize or validate`() {
        val json = """{"recipe_id":"r3","headers":{"Referer":null,"User-Agent":"UA"},
            "steps":[{"type":"get","url":"https://b.example.invalid/","out":"file_url"}]}"""
        val recipe = Gson().fromJson(json, WireRecipe::class.java)
        val clean = recipe.normalized()
        assertEquals(mapOf("User-Agent" to "UA"), clean.headers)
        recipe.validate() // must not throw
    }

    // ── Unknown op: skip when unneeded, fail only that copy ──

    @Test
    fun `unknown optional op does not fail whole recipe`() = runBlocking {
        val recipe = WireRecipe(
            recipeId = "u1",
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://bridge.example.invalid/u1", out = "page"),
                WireRecipeStep(type = "telemetry_ping", out = "beacon"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://[^ ]+", out = "file_url",
                ),
            ),
        )
        val transport = Fake { ok("https://cdn.example.invalid/v.mp4") }
        assertTrue(RecipeEngine().mint(recipe, transport) is RecipeOutcome.Minted)
    }

    @Test
    fun `unknown optional op with no file_url alias still mints from scan`() = runBlocking {
        val recipe = WireRecipe(
            recipeId = "u2",
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://bridge.example.invalid/u2", out = "page"),
                WireRecipeStep(type = "future_op_v9", out = "future"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://[^ ]+", out = "stream",
                ),
            ),
        )
        val transport = Fake { ok("https://cdn.example.invalid/v.mp4") }
        val minted = (RecipeEngine().mint(recipe, transport) as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.mp4", minted.fileUrl)
    }

    // ── HLS probe legs: redirects, default audio, init, subtitle ──

    private fun hlsRace(master: String, legs: (String) -> RecipeHttpResponse): RecipeRunner.MintAttempt {
        val (recipe, file) = bridge("h1", "https://cdn.example.invalid/master.m3u8")
        val (plan, bridges) = planOf(recipe to file)
        val transport = Fake { req ->
            when {
                bridges.containsKey(req.url) -> ok(bridges.getValue(req.url))
                req.url == file -> ok(master)
                else -> legs(req.url)
            }
        }
        return runBlocking { RecipeRunner(transport = transport).mintForPlay(plan) }
    }

    @Test
    fun `hls variant and segment redirects to another host still crown`() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=1280x720\nv720.m3u8\n"
        val attempt = hlsRace(master) { url ->
            when {
                url.endsWith("v720.m3u8") ->
                    status(302, location = "https://other.example.invalid/pl.m3u8")
                url.endsWith("pl.m3u8") -> ok("#EXTM3U\nseg1.ts\n")
                url.endsWith("seg1.ts") ->
                    status(302, location = "https://seg.example.invalid/s1.ts")
                url.endsWith("s1.ts") -> status(206, "x")
                else -> status(404)
            }
        }
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `hls default audio leg is probed not the first dead rendition`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="dead",URI="dead.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="main",DEFAULT=YES,URI="main.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=800000,AUDIO="a"
            v.m3u8
        """.trimIndent()
        val attempt = hlsRace(master) { url ->
            when {
                url.endsWith("v.m3u8") -> ok("#EXTM3U\nseg.ts\n")
                url.endsWith("main.m3u8") -> ok("#EXTM3U\naseg.ts\n")
                url.endsWith(".ts") -> status(206, "x")
                else -> status(403)
            }
        }
        assertTrue(attempt is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `hls dead default audio leg does not crown`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="main",DEFAULT=YES,URI="main.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=800000,AUDIO="a"
            v.m3u8
        """.trimIndent()
        val attempt = hlsRace(master) { url ->
            when {
                url.endsWith("v.m3u8") -> ok("#EXTM3U\nseg.ts\n")
                url.endsWith(".ts") -> status(206, "x")
                else -> status(403)
            }
        }
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
    }

    @Test
    fun `hls init segment and default subtitle leg are probed`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="en",DEFAULT=YES,URI="subs.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=800000,SUBTITLES="s"
            v.m3u8
        """.trimIndent()
        val deadInit = hlsRace(master) { url ->
            when {
                url.endsWith("v.m3u8") ->
                    ok("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\nseg.m4s\n")
                url.endsWith("subs.m3u8") -> ok("#EXTM3U\nsub.vtt\n")
                url.endsWith("init.mp4") -> status(403)
                else -> status(206, "x")
            }
        }
        assertTrue(deadInit is RecipeRunner.MintAttempt.AllFailed)
        val deadSubs = hlsRace(master) { url ->
            when {
                url.endsWith("v.m3u8") -> ok("#EXTM3U\nseg.ts\n")
                url.endsWith("subs.m3u8") -> status(403)
                else -> status(206, "x")
            }
        }
        assertTrue(deadSubs is RecipeRunner.MintAttempt.AllFailed)
    }

    @Test
    fun `hls live init dead first segment does not crown, both live crowns`() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nv.m3u8\n"
        val deadSeg = hlsRace(master) { url ->
            when {
                url.endsWith("v.m3u8") ->
                    ok("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\nseg.m4s\n")
                url.endsWith("init.mp4") -> status(206, "x")
                else -> status(403)
            }
        }
        assertTrue(deadSeg is RecipeRunner.MintAttempt.AllFailed)
        val bothLive = hlsRace(master) { url ->
            when {
                url.endsWith("v.m3u8") ->
                    ok("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\nseg.m4s\n")
                else -> status(206, "x")
            }
        }
        assertTrue(bothLive is RecipeRunner.MintAttempt.Minted)
    }

    @Test
    fun `hls media playlist direct segment is probed`() {
        val attempt = hlsRace("#EXTM3U\n#EXT-X-TARGETDURATION:6\nseg1.ts\n") { url ->
            if (url.endsWith("seg1.ts")) status(403) else status(404)
        }
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
    }

    // ── Progressive: empty body / html never crowns ──

    @Test
    fun `progressive empty body does not crown`() {
        val (recipe, file) = bridge("p1", "https://cdn.example.invalid/movie.mp4")
        val (plan, bridges) = planOf(recipe to file)
        val transport = Fake { req ->
            if (bridges.containsKey(req.url)) ok(bridges.getValue(req.url))
            else status(206, "")
        }
        val attempt = runBlocking { RecipeRunner(transport = transport).mintForPlay(plan) }
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
    }

    // ── Band empty / unknown ──

    @Test
    fun `band empty and unknown word still race a copy`() = runBlocking {
        for (band in listOf<String?>(null, "", "HD", "unknown")) {
            val (recipe, file) = bridge("b1", "https://cdn.example.invalid/v.mp4")
            val (plan, bridges) = planOf(recipe to file, band = band)
            val transport = Fake { req ->
                if (bridges.containsKey(req.url)) ok(bridges.getValue(req.url))
                else status(206, "xxxxftypisom")
            }
            val attempt = RecipeRunner(transport = transport)
                .mintForPlay(plan, autoRace = true, autoMaxHeight = 720)
            assertTrue("band=$band", attempt is RecipeRunner.MintAttempt.Minted)
        }
    }

    // ── Header registry poisoning ──

    @Test
    fun `registry same directory two copies is ambiguous not first wins`() {
        val registry = UrlHeaderRegistry()
        registry.register(
            "https://cdn.example.invalid/videos/a/master.m3u8",
            mapOf("Referer" to "https://one.example.invalid/"),
        )
        registry.register(
            "https://cdn.example.invalid/videos/b/master.m3u8",
            mapOf("Referer" to "https://two.example.invalid/"),
        )
        // Segment under a/ resolves to a's headers only.
        assertEquals(
            "https://one.example.invalid/",
            registry.resolve("https://cdn.example.invalid/videos/a/seg1.ts")["Referer"],
        )
        // A third copy in the shared parent dir must not inherit either.
        registry.register(
            "https://cdn.example.invalid/videos/master.m3u8",
            mapOf("Referer" to "https://three.example.invalid/"),
        )
        registry.register(
            "https://cdn.example.invalid/videos/other.m3u8",
            mapOf("Referer" to "https://four.example.invalid/"),
        )
        assertTrue(
            registry.resolve("https://cdn.example.invalid/videos/seg9.ts").isEmpty(),
        )
        // Port is part of identity.
        assertTrue(
            registry.resolve("https://cdn.example.invalid:8443/videos/a/seg1.ts").isEmpty(),
        )
    }

    // ── Cache key poisoning ──

    @Test
    fun `stable cache key needs known band and size`() {
        fun rendition(band: String?, size: Long) = PlaybackRendition(
            releaseId = 7,
            print = PrintInfo(resolution = band, sizeBytes = size),
            playback = PlaybackInfo(
                playUrl = "https://cdn.example.invalid/v.mp4", streamId = "h1",
                protocol = "progressive",
            ),
        )
        assertNull(PlaybackMediaItemFactory.stableCacheKey(rendition("unknown", 0)))
        assertNull(PlaybackMediaItemFactory.stableCacheKey(rendition("720p", 0)))
        assertNull(PlaybackMediaItemFactory.stableCacheKey(rendition(null, 123)))
        assertNotNull(PlaybackMediaItemFactory.stableCacheKey(rendition("720p", 123)))
    }

    // ── Protocol alias reader choice ──

    @Test
    fun `protocol aliases choose hls reader and query token does not`() {
        assertTrue(
            PlaybackInfo(protocol = "m3u8", playUrl = "https://x.example.invalid/play").isHls(),
        )
        assertTrue(
            PlaybackInfo(
                mimeType = "application/vnd.apple.mpegurl",
                playUrl = "https://x.example.invalid/play",
            ).isHls(),
        )
        assertTrue(
            !PlaybackInfo(
                protocol = "progressive",
                playUrl = "https://x.example.invalid/v.mp4?next=.m3u8",
            ).isHls(),
        )
    }

    // ── Beacon class + status ──

    @Test
    fun `beacon carries http status beside class`() {
        val recorder = PlaybackBeaconRecorder(nowMs = { 1_000L }, newSid = { "sid1" })
        recorder.start("h1", "720p", 1_000L, "wifi")
        recorder.noteError(PlaybackErrorClass.HTTP_STATUS, 403)
        val beacon = recorder.finishCurrent()!!
        assertEquals("http_status", beacon.error)
        assertEquals(403, beacon.httpStatus)
        assertTrue(beacon.toJsonString().contains("\"http_status\":403"))
        assertEquals(
            PlaybackErrorClass.NETWORK,
            PlaybackErrorClass.of(
                androidx.media3.common.PlaybackException
                    .ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
            ),
        )
        // Old stored beacon without the field still decodes.
        val old = PlaybackBeacon.fromJsonString(
            """{"sid":"s","stream_id":"h","band":"720p","br":1,"bytes":0,
               "load_ms":0,"ttfb_ms":0,"stalls":0,"rebuffer_ms":0,
               "outcome":"failed","error":"network","net":"wifi"}""",
        )
        assertNotNull(old)
        assertEquals(0, old!!.httpStatus)
    }

    // ── Wave-2 blank ids ──

    @Test
    fun `wave fresh keeps blank id copy with unseen identity only`() {
        val tried = listOf(
            WireRecipe(recipeId = null, host = "h", rank = 1, linkId = 1L),
        )
        val same = WireRecipe(recipeId = null, host = "h", rank = 1, linkId = 1L)
        val freshBlank = WireRecipe(recipeId = null, host = "h", rank = 2, linkId = 2L)
        val fresh = RecipeWavePolicy.freshRecipes(
            listOf(same, freshBlank), emptyList(),
            tried.map { RecipePlan.recipeIdentityKey(it) }.toSet(),
        )
        assertEquals(listOf(2L), fresh.map { it.linkId })
    }

    // ── Census 24 Dec: header identity + proof truth ──

    @Test
    fun `browser identity headers survive mint and validate`() = runBlocking {
        val headers = linkedMapOf(
            "Accept" to "text/html", "Accept-Language" to "en-US",
            "Referer" to "https://bridge.example.invalid/",
            "Sec-Fetch-Dest" to "iframe", "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "cross-site", "Sec-Fetch-User" to "?1",
            "Upgrade-Insecure-Requests" to "1", "User-Agent" to "UA",
            "sec-ch-ua" to "\"Chromium\";v=1", "sec-ch-ua-mobile" to "?1",
            "sec-ch-ua-platform" to "\"Android\"",
        )
        assertEquals(12, headers.size)
        val recipe = WireRecipe(
            recipeId = "vidrift-shape", recipeVersion = 1, rank = 1,
            provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L, headers = headers,
            servingStatus = "proven", linkProven = true,
            hostProven = true, proofLevel = "B", bandSeed = "720p",
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://bridge.example.invalid/v", out = "page"),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "https://[^ ]+", out = "file_url"),
            ),
        )
        assertNull(recipe.validate())
        var sent: Map<String, String> = emptyMap()
        val transport = Fake { req -> sent = req.headers; ok("https://cdn.example.invalid/v.m3u8") }
        val minted = (RecipeEngine().mint(recipe, transport) as RecipeOutcome.Minted).minted
        for (name in headers.keys) {
            assertTrue("mint dropped $name", sent.keys.any { it.equals(name, true) })
        }
        // Client hints ride media; Sec-Fetch carries as media shape.
        assertTrue(minted.headers.keys.any { it.equals("sec-ch-ua", true) })
        assertEquals("video", minted.headers["Sec-Fetch-Dest"])
        assertEquals("no-cors", minted.headers["Sec-Fetch-Mode"])
    }

    @Test
    fun `proof fields parse and proven orders before conditional`() {
        val json = """{"recipe_id":"c1","serving_status":"conditional",
            "link_proven":false,"host_proven":false,"proof_level":"D",
            "band_seed":"720p","template_version":3,"format":"mp4",
            "container":"mp4","tracks_known":false,"subtitle_count":0,
            "size_truth":"unknown","steps":[]}"""
        val conditional = Gson().fromJson(json, WireRecipe::class.java)
        assertEquals(2, conditional.proofTier())
        assertEquals("720p", conditional.bandSeed)
        val proven = conditional.copy(
            recipeId = "p1", servingStatus = "proven",
            linkProven = true, hostProven = true,
            proofLevel = "B", rank = 9,
        )
        val unknown = conditional.copy(
            recipeId = "u1", servingStatus = null,
            linkProven = null, hostProven = null,
            proofLevel = null, rank = 1,
        )
        val ordered = RecipePlan(listOf(conditional, unknown, proven)).ordered()
        assertEquals(listOf("p1", "u1", "c1"), ordered.map { it.recipeId })
    }

    @Test
    fun `proven seed band copy races before conditional cover copy`() = runBlocking {
        // Census shape: proven seed-1080 (coversBand 720 false)
        // vs conditional seed-720 (covers). Proven must win race.
        fun shape(id: String, proven: Boolean, band: String) = WireRecipe(
            recipeId = id, recipeVersion = 1, rank = if (proven) 2 else 1,
            band = band, bandTruth = "seed_unproven", bandSeed = band,
            servingStatus = if (proven) "proven" else "conditional",
            linkProven = proven, proofLevel = if (proven) "B" else "D",
            provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(type = "get",
                    url = "https://bridge.example.invalid/$id", out = "page"),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "https://[^ ]+", out = "file_url"),
            ),
        )
        val plan = RecipePlan(
            recipes = listOf(shape("cond", false, "720p"), shape("prov", true, "1080p")),
            band = "720p", serverTimeSeconds = 1_000_100L,
        )
        val transport = Fake { req ->
            when {
                req.url.endsWith("/cond") -> ok("https://cdn.example.invalid/cond.mp4")
                req.url.endsWith("/prov") -> ok("https://cdn.example.invalid/prov.mp4")
                else -> status(206, "xxxxftypisom")
            }
        }
        val attempt = RecipeRunner(transport = transport).mintForPlay(plan)
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("prov", minted.recipe.recipeId)
    }

    @Test
    fun `vixsrc shape 403 is http_status never extract_failed`() = runBlocking {
        val recipe = WireRecipe(
            recipeId = "vix", host = "vixsrc-shape",
            steps = listOf(
                WireRecipeStep(type = "get",
                    url = "https://bridge.example.invalid/vix", out = "page"),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "(https://[^ ]+\\.m3u8)", out = "file_url"),
            ),
        )
        val body = "<html>blocked https://example.invalid/help " + "x".repeat(120)
        val transport = Fake { status(403, body) }
        val failed = RecipeEngine().mint(recipe, transport) as RecipeOutcome.Failed
        assertEquals(RecipeErrorClass.HTTP_STATUS, failed.failure.errorClass)
        assertEquals(403, failed.failure.httpStatus)
    }

    @Test
    fun `no-range progressive crowns sole copy with range truth false`() = runBlocking {
        val (recipe, file) = bridge("nr1", "https://cdn.example.invalid/movie.mp4")
        val (plan, bridges) = planOf(recipe to file)
        val transport = Fake { req ->
            if (bridges.containsKey(req.url)) ok(bridges.getValue(req.url))
            else status(200, "xxxxftypisom" + "y".repeat(200))
        }
        val attempt = RecipeRunner(transport = transport).mintForPlay(plan)
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals(false, minted.rangeSupported)
    }

    @Test
    fun `range copy beats no-range copy in same wave`() = runBlocking {
        val (r1, f1) = bridge("nr", "https://cdn.example.invalid/nr.mp4")
        val (r2, f2) = bridge("rg", "https://cdn.example.invalid/rg.mp4")
        val plan = RecipePlan(
            recipes = listOf(r1.copy(rank = 1), r2.copy(rank = 2)),
            serverTimeSeconds = 1_000_100L,
        )
        val transport = Fake { req ->
            when {
                req.url.endsWith("/nr") -> ok(f1)
                req.url.endsWith("/rg") -> ok(f2)
                req.url.endsWith("nr.mp4") -> status(200, "xxxxftypisom")
                else -> status(206, "xxxxftypisom")
            }
        }
        val attempt = RecipeRunner(transport = transport).mintForPlay(plan)
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("rg", minted.recipe.recipeId)
        assertEquals(true, minted.rangeSupported)
    }
}
