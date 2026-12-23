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
}
