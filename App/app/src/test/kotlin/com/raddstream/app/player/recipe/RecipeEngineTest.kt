package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hybrid recipe engine (spec `hybrid-recipe-wire-spec-20261210.md` §1): the generic engine
 * against a fake transport — no network, no Android. A bridge page, an extract, and a minted
 * file URL; a failure at any step reports the class and the 1-based step.
 */
class RecipeEngineTest {

    private fun recipe(steps: List<WireRecipeStep>) = WireRecipe(
        recipeId = "r-1",
        recipeVersion = 1,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = steps,
    )

    /** A transport that answers canned bodies per URL, recording what it was asked. */
    private class FakeTransport(
        private val answers: Map<String, RecipeHttpResponse>,
    ) : RecipeTransport {
        val asked = ArrayList<String>()
        val requests = ArrayList<RecipeHttpRequest>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            asked += request.url
            requests += request
            return answers[request.url]
                ?: RecipeHttpResponse(404, emptyMap(), "not found")
        }
    }

    private fun ok(body: String, headers: Map<String, List<String>> = emptyMap()) =
        RecipeHttpResponse(200, headers, body)

    @Test
    fun `get then extract mints the file url`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("""<a href="https://files.example.invalid/v.mp4">go</a>""")),
        )
        val outcome = RecipeEngine(clock = { 1_000_000L }).mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.mp4", minted.fileUrl)
        assertEquals(1_000_000L, minted.mintedAtMs)
        assertEquals(listOf("https://example.invalid/bridge"), transport.asked)
    }

    @Test
    fun `an extracted value binds into a later step url`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge" to ok("""{"token":"tok-7"}"""),
                "https://example.invalid/encode?token=tok-7" to ok("""{"hls":"https://files.example.invalid/v.m3u8"}"""),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "\"token\":\"([^\"]+)\"", out = "token",
                    ),
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/encode?token=\${token}", out = "enc",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "enc.body",
                        pattern = "\"hls\":\"([^\"]+)\"", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.m3u8", minted.fileUrl)
        assertTrue(transport.asked.contains("https://example.invalid/encode?token=tok-7"))
    }

    @Test
    fun `a pattern that finds nothing fails as extract_failed at that step`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("<html>no link here</html>")),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                    WireRecipeStep(
                        type = "extract", from = "page.body",
                        pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                    ),
                ),
            ),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.EXTRACT_FAILED, failure.errorClass)
        assertEquals(2, failure.failedStep)
    }

    @Test
    fun `an http error fails as http_status with the status`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to RecipeHttpResponse(403, emptyMap(), "forbidden")),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"))),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.HTTP_STATUS, failure.errorClass)
        assertEquals(1, failure.failedStep)
        assertEquals(403, failure.httpStatus)
    }

    @Test
    fun `an invalid recipe fails before any fetch`() = runBlocking {
        val transport = FakeTransport(emptyMap())
        val outcome = RecipeEngine().mint(recipe(emptyList()), transport)
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.INVALID_RECIPE, failure.errorClass)
        assertEquals(0, failure.failedStep)
        assertTrue(transport.asked.isEmpty())
    }

    @Test
    fun `minted headers are output_headers plus derived Origin, recipe and step headers stay mint-scoped`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("https://files.example.invalid/v.mp4")),
        )
        val base = recipe(
            listOf(
                WireRecipeStep(
                    type = "get", url = "https://example.invalid/bridge", out = "page",
                    headers = mapOf("X-Custom" to "step-only"),
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\\s]+", out = "file_url",
                ),
            ),
        ).copy(
            headers = mapOf("Referer" to "https://mint.example.invalid/"),
            outputHeaders = mapOf("Referer" to "https://files.example.invalid/"),
        )
        val minted = (RecipeEngine().mint(base, transport) as RecipeOutcome.Minted).minted
        // Output Referer wins over the mint-scoped recipe Referer and
        // the step X-Custom never leaks; Origin is derived from the
        // output Referer (browser media identity beside Referer).
        assertEquals(
            mapOf(
                "Referer" to "https://files.example.invalid/",
                "Origin" to "https://files.example.invalid",
            ),
            minted.headers,
        )
    }

    @Test
    fun `a transport throwing a non-io error fails this copy, never crashes`() = runBlocking {
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
                throw IllegalArgumentException("bad url")
        }
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "page"))),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.INVALID_RECIPE, failure.errorClass)
        assertEquals(1, failure.failedStep)
    }

    @Test
    fun `unknown ops fail this copy before any fetch, never crash the title`() = runBlocking {
        // "template" is a set alias, not unknown: an empty set
        // step is skipped since 31 Dec 2026 (todayfiles), so a
        // sole empty template fails extract/no-file_url, pinned
        // in TodayfilesSetValue20261231Test.
        for (type in listOf("dispatch", "json_pick", "header_pick", "cookie_pick")) {
            val transport = FakeTransport(emptyMap())
            val outcome = RecipeEngine().mint(
                recipe(listOf(WireRecipeStep(type = type, out = "file_url"))),
                transport,
            )
            val failure = (outcome as RecipeOutcome.Failed).failure
            assertEquals(type, RecipeErrorClass.INVALID_RECIPE, failure.errorClass)
            assertTrue(type, transport.asked.isEmpty())
        }
    }

    @Test
    fun `a malformed minted file_url fails this copy, never reaches player or download`() = runBlocking {
        for (bad in listOf(
            "https://exa mple.invalid/v.mp4",
            "https://",
            "https:///v.mp4",
            "javascript://example.invalid/v.mp4",
        )) {
            val transport = FakeTransport(
                mapOf("https://example.invalid/bridge" to ok(bad)),
            )
            val outcome = RecipeEngine().mint(
                recipe(
                    listOf(
                        WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                        WireRecipeStep(
                            type = "extract", from = "page.body",
                            pattern = "(.+)", out = "file_url",
                        ),
                    ),
                ),
                transport,
            )
            assertTrue(bad, outcome is RecipeOutcome.Failed)
        }
    }

    @Test
    fun `no file_url bound fails as extract_failed`() = runBlocking {
        val transport = FakeTransport(
            mapOf("https://example.invalid/bridge" to ok("plain page, no file")),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"))),
            transport,
        )
        val failure = (outcome as RecipeOutcome.Failed).failure
        assertEquals(RecipeErrorClass.EXTRACT_FAILED, failure.errorClass)
    }

    @Test
    fun `step retries hint retries transient 503 then mints`() = runBlocking {
        var calls = 0
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
                calls++
                return if (calls < 3) RecipeHttpResponse(503, emptyMap(), "busy")
                else ok("<a href=\"https://files.example.invalid/v.mp4\">go</a>")
            }
        }
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page", retries = 2),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url"),
            )), transport)
        assertTrue(outcome is RecipeOutcome.Minted)
        assertEquals(3, calls)
    }

    @Test
    fun `trailing probe of bound file_url is skipped, mint still succeeds`() = runBlocking {
        // Lane B Stranger Things S1E1: recipe ends get ${file_url}
        // out=probe with no Range. That duplicate fetch must never
        // run (RecipeRunner does the real Range probe); a transport
        // that would fail it still mints.
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge" to ok(
                    "<a href=\"https://files.example.invalid/v.mp4\">go</a>",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/bridge", out = "page"),
                WireRecipeStep(type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url"),
                WireRecipeStep(type = "get", url = "\${file_url}", out = "probe"),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://files.example.invalid/v.mp4", minted.fileUrl)
        assertEquals(listOf("https://example.invalid/bridge"), transport.asked)
    }

    @Test
    fun `probe playlist without file_url alias mints probe url with token`() = runBlocking {
        // 24 Dec team G vixsrc shape (app 0/30): extract
        // playlist_url+token, final probe GET returns the HLS master;
        // no file_url alias is bound and the playlist path carries
        // no .m3u8 suffix, so mint failed "no file_url bound" while
        // the checker played the probe URL directly.
        val master = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,LANGUAGE=\"ita\",DEFAULT=YES\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n"
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/embed" to ok(
                    "masterPlaylist url: 'https://cdn.example.invalid/playlist/abc' " +
                        "'token': 'tok-1' 'expires': '999'",
                ),
                "https://cdn.example.invalid/playlist/abc?token=tok-1&expires=999" to ok(master),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(
                listOf(
                    WireRecipeStep(type = "get", url = "https://example.invalid/embed", out = "embed"),
                    WireRecipeStep(
                        type = "extract", from = "embed.body",
                        pattern = "masterPlaylist[\\s\\S]*?url:\\s*'([^']+)'",
                        out = "playlist_url",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "embed.body",
                        pattern = "'token':\\s*'([^']+)'", out = "token",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "embed.body",
                        pattern = "'expires':\\s*'(\\d+)'", out = "expires",
                    ),
                    WireRecipeStep(
                        type = "get",
                        url = "${'$'}{playlist_url}?token=${'$'}{token}&expires=${'$'}{expires}",
                        out = "probe",
                    ),
                ),
            ),
            transport,
        )
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals(
            "https://cdn.example.invalid/playlist/abc?token=tok-1&expires=999",
            minted.fileUrl,
        )
        // Probe is a small Range read, never a 2 MiB download.
        val probeReq = transport.requests.last()
        assertEquals("bytes=0-8191", probeReq.headers["Range"])
        assertEquals(8192, probeReq.maxBodyBytes)
        // Bridge page fetch stays a full read for the extracts.
        assertEquals(null, transport.requests.first().maxBodyBytes)
        assertEquals(null, transport.requests.first().headers["Range"])
    }

    @Test
    fun `fetched master wins over later variant probe`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://cdn.example.invalid/playlist/abc?token=tok-1" to
                    ok("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n"),
                "https://cdn.example.invalid/variant.m3u8?token=tok-1" to
                    ok("#EXTM3U\n#EXTINF:4,\nseg.ts\n"),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/playlist/abc?token=tok-1",
                    out = "probe",
                ),
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/variant.m3u8?token=tok-1",
                    out = "probe_variant",
                ),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals(
            "https://cdn.example.invalid/playlist/abc?token=tok-1",
            minted.fileUrl,
        )
    }

    @Test
    fun `probe media file without file_url alias mints probe url small range`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://cdn.example.invalid/movie.mp4?token=tok-1" to
                    RecipeHttpResponse(206, emptyMap(), "ftyp"),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/movie.mp4?token=tok-1",
                    out = "probe",
                ),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/movie.mp4?token=tok-1", minted.fileUrl)
        assertEquals("bytes=0-8191", transport.requests.single().headers["Range"])
        assertEquals(8192, transport.requests.single().maxBodyBytes)
    }

    @Test
    fun `probe range refused 416 retries capped without range`() = runBlocking {
        var probeCalls = 0
        val transport = object : RecipeTransport {
            val requests = ArrayList<RecipeHttpRequest>()
            override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
                requests += request
                probeCalls++
                return if (request.headers["Range"] != null) {
                    RecipeHttpResponse(416, emptyMap(), "range not satisfiable")
                } else {
                    ok("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n")
                }
            }
        }
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/playlist/abc?token=tok-1",
                    out = "probe",
                ),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/playlist/abc?token=tok-1", minted.fileUrl)
        assertEquals(2, probeCalls)
        assertEquals(null, transport.requests.last().headers["Range"])
        assertEquals(8192, transport.requests.last().maxBodyBytes)
    }

    @Test
    fun `probe output read by later extract is not range truncated`() = runBlocking {
        // A fetch whose body feeds an extract is a real fetch, not
        // a pure probe: the variant line may sit past 8 KiB.
        val transport = FakeTransport(
            mapOf(
                "https://cdn.example.invalid/playlist/abc" to
                    ok("#EXTM3U\nhttps://cdn.example.invalid/variant.m3u8\n"),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/playlist/abc",
                    out = "probe",
                ),
                WireRecipeStep(
                    type = "extract", from = "probe.body",
                    pattern = "(https://cdn\\.example\\.invalid/[^\\s]+\\.m3u8)",
                    out = "file_url",
                ),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/variant.m3u8", minted.fileUrl)
        assertEquals(null, transport.requests.single().headers["Range"])
        assertEquals(null, transport.requests.single().maxBodyBytes)
    }

    @Test
    fun `fetched html page without playlist or media still fails`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://example.invalid/embed" to
                    ok("<html>player config, no stream here</html>"),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get", url = "https://example.invalid/embed",
                    out = "probe",
                ),
            )), transport)
        assertTrue(outcome is RecipeOutcome.Failed)
    }

    @Test
    fun `playlist body on a 403 refusal does not mint`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://cdn.example.invalid/playlist/abc" to
                    RecipeHttpResponse(
                        403, emptyMap(),
                        "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvariant.m3u8\n" +
                            "x".repeat(80),
                    ),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/playlist/abc",
                    out = "probe",
                ),
            )), transport)
        assertTrue(outcome is RecipeOutcome.Failed)
    }

    @Test
    fun `terminal media fetch not named probe is still a small range probe`() = runBlocking {
        val transport = FakeTransport(
            mapOf(
                "https://cdn.example.invalid/movie.mkv?token=tok-1" to
                    RecipeHttpResponse(206, emptyMap(), "matroska"),
            ),
        )
        val outcome = RecipeEngine().mint(
            recipe(listOf(
                WireRecipeStep(
                    type = "get",
                    url = "https://cdn.example.invalid/movie.mkv?token=tok-1",
                    out = "verify",
                ),
            )), transport)
        val minted = (outcome as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/movie.mkv?token=tok-1", minted.fileUrl)
        assertEquals("bytes=0-8191", transport.requests.single().headers["Range"])
        assertEquals(8192, transport.requests.single().maxBodyBytes)
    }
}
