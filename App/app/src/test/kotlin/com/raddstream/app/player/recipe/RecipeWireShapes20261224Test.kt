package com.raddstream.app.player.recipe

import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 24 Dec 2026 RecipeWire census shapes. Live /play sample (60 titles,
 * 180 recipes) + registry templates (61 hosts) vs the app reader:
 * browser-identity headers the allowlist dropped, proof flags the
 * model never read, ops/dispatch/nonce/aes shapes with no reader,
 * and scalar/list/map spellings that could kill a whole response.
 * One test per shape; a shape the app cannot read must fail only
 * that copy, never silently black-screen the title.
 */
class RecipeWireShapes20261224Test {

    private class Fake(
        val handler: suspend (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        val requests = ArrayList<RecipeHttpRequest>()
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            requests += request
            return handler(request)
        }
    }

    private fun ok(body: String) = RecipeHttpResponse(200, emptyMap(), body)

    private fun recipe(
        id: String = "r1",
        rank: Int = 1,
        headers: Map<String, String> = emptyMap(),
        outputHeaders: Map<String, String> = emptyMap(),
        steps: List<WireRecipeStep>,
        servingStatus: String? = null,
        linkProven: Boolean? = null,
    ) = WireRecipe(
        recipeId = id, recipeVersion = 1, rank = rank, host = "hostone",
        band = "720p", protocol = "hls",
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        headers = headers, outputHeaders = outputHeaders, steps = steps,
        servingStatus = servingStatus, linkProven = linkProven,
    )

    private fun bridgeSteps() = listOf(
        WireRecipeStep(type = "get", url = "https://example.invalid/embed/1", out = "page"),
        WireRecipeStep(
            type = "extract", from = "page.body",
            pattern = "(https://[^\" ]+\\.m3u8[^\" ]*)", out = "file_url",
        ),
    )

    @Test
    fun `live census recipe shape parses proof format and counts`() {
        val json = """
            {
              "recipe_id": "r-live-1", "recipe_version": 1,
              "template_version": 3, "rank": 2, "host": "vidrift",
              "band": "720p", "band_seed": "720p",
              "band_truth": "manifest_proven", "protocol": "hls",
              "format": "hls", "container": "hls", "copy_id": 42,
              "recipe_ttl_seconds": 604800, "mint_ttl_seconds": 600,
              "max_attempts": 1, "serving_status": "conditional",
              "link_proven": false, "host_proven": true,
              "proof_level": "D", "proof_stale": true,
              "needs_recheck": true, "tracks_unknown": true,
              "audio_count": 1, "subtitle_count": 0,
              "size_truth": "estimate_bitrate", "size_is_estimate": true,
              "size_estimate_bytes": 900000000,
              "headers": {"Referer": "https://example.invalid/",
                          "User-Agent": "Mozilla/5.0 Chrome/120",
                          "Sec-Fetch-Dest": "iframe",
                          "sec-ch-ua-mobile": "?1"},
              "steps": [
                {"type": "get", "url": "https://example.invalid/e",
                 "out": "page", "expect_status": [200],
                 "follow_redirects": false},
                {"type": "extract", "from": "page.headers.Location",
                 "pattern": "(https://.+)", "out": "file_url"}
              ],
              "quality_options": [
                {"band": "720p", "protocol": "hls", "format": "hls",
                 "container": "hls", "audio_count": 1,
                 "subtitle_count": 0, "tracks_unknown": true,
                 "size_truth": "copy_exact_not_per_band",
                 "copy_size_bytes": 1234567890, "peak_bw": 2500000}
              ]
            }
        """.trimIndent()
        val r = buildRaddGson().fromJson(json, WireRecipe::class.java)
        assertEquals("conditional", r.servingStatus)
        assertEquals(false, r.linkProven)
        assertEquals(true, r.hostProven)
        assertEquals("D", r.proofLevel)
        assertEquals(3, r.templateVersion)
        assertEquals("720p", r.bandSeed)
        assertEquals("hls", r.format)
        assertEquals(true, r.tracksUnknown)
        assertEquals(1, r.audioCount)
        assertEquals(0, r.subtitleCount)
        assertEquals("estimate_bitrate", r.sizeTruth)
        assertEquals(true, r.sizeIsEstimate)
        assertEquals(2, r.proofTier())
        val opt = r.qualityOptions.single()
        assertEquals("hls", opt.format)
        assertEquals(1_234_567_890L, opt.copySizeBytes)
        assertEquals("copy_exact_not_per_band", opt.sizeTruth)
        assertEquals(2_500_000L, opt.peakBw)
        assertEquals(1, opt.audioCount)
    }

    @Test
    fun `browser identity headers survive sanitize secrets never do`() {
        val kept = sanitizeRecipeHeaders(
            mapOf(
                "Referer" to "https://example.invalid/",
                "Sec-Fetch-Dest" to "iframe",
                "Sec-Fetch-Mode" to "navigate",
                "Sec-Fetch-Site" to "cross-site",
                "Sec-Fetch-User" to "?1",
                "sec-ch-ua" to "\"Chromium\";v=\"120\"",
                "sec-ch-ua-mobile" to "?1",
                "sec-ch-ua-platform" to "\"Android\"",
                "Upgrade-Insecure-Requests" to "1",
                "Cookie" to "s=1",
                "Authorization" to "Bearer x",
                "X-Api-Key" to "k",
                "X-VB-Token" to "step-only",
            ),
        )
        assertEquals("iframe", kept["Sec-Fetch-Dest"])
        assertEquals("navigate", kept["Sec-Fetch-Mode"])
        assertEquals("?1", kept["sec-ch-ua-mobile"])
        assertEquals("1", kept["Upgrade-Insecure-Requests"])
        assertFalse(kept.containsKey("Cookie"))
        assertFalse(kept.containsKey("Authorization"))
        assertFalse(kept.containsKey("X-Api-Key"))
        // A token header is step-scoped only: never recipe/output.
        assertFalse(kept.containsKey("X-VB-Token"))
        val stepKept = sanitizeRecipeHeaders(
            mapOf("X-VB-Token" to "step-only", "Cookie" to "s=1"),
            stepScoped = true,
        )
        assertEquals("step-only", stepKept["X-VB-Token"])
        assertFalse(stepKept.containsKey("Cookie"))
    }

    @Test
    fun `mint sends browser identity and step token only on its step`() = runBlocking {
        val r = recipe(
            headers = mapOf(
                "Referer" to "https://example.invalid/",
                "User-Agent" to "Mozilla/5.0 Chrome/120",
                "Sec-Fetch-Dest" to "iframe",
                "sec-ch-ua-mobile" to "?1",
            ),
            steps = listOf(
                WireRecipeStep(
                    type = "get", url = "https://example.invalid/embed/1",
                    out = "page",
                    headers = mapOf("X-VB-Token" to "step-only"),
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.m3u8)", out = "file_url",
                ),
            ),
        )
        val transport = Fake { ok("x https://cdn.example.invalid/v.m3u8 y") }
        val minted = (RecipeEngine().mint(r, transport)
            as RecipeOutcome.Minted).minted
        val sent = transport.requests.single().headers
        assertEquals("iframe", sent["Sec-Fetch-Dest"])
        assertEquals("?1", sent["sec-ch-ua-mobile"])
        assertEquals("step-only", sent["X-VB-Token"])
        // Final media identity: UA/Referer/client-hints/Sec-Fetch
        // ride (same browser identity every hop); the step token
        // never leaves its step.
        assertEquals("Mozilla/5.0 Chrome/120", minted.headers["User-Agent"])
        assertEquals("?1", minted.headers["sec-ch-ua-mobile"])
        // Mint step presented iframe; media fetch presents video.
        assertEquals("video", minted.headers["Sec-Fetch-Dest"])
        assertFalse(minted.headers.containsKey("X-VB-Token"))
    }

    @Test
    fun `conditional copy never races ahead of a proven copy`() {
        val conditional = recipe(
            id = "cond", rank = 1, steps = bridgeSteps(),
            servingStatus = "conditional", linkProven = false,
        )
        val unknown = recipe(id = "unk", rank = 2, steps = bridgeSteps())
        val proven = recipe(
            id = "prov", rank = 3, steps = bridgeSteps(),
            servingStatus = "proven", linkProven = true,
        )
        val plan = RecipePlan(
            recipes = listOf(conditional, unknown, proven),
            recommendedRecipeId = "cond",
        )
        assertEquals(
            listOf("prov", "unk", "cond"),
            plan.ordered().map { it.recipeId },
        )
        // Conditional alone is still a playable fallback, not dropped.
        val only = RecipePlan(recipes = listOf(conditional))
        assertEquals(listOf("cond"), only.ordered().map { it.recipeId })
        assertEquals(0, proven.proofTier())
        assertEquals(1, unknown.proofTier())
    }

    @Test
    fun `ops and op aliases parse and mint`() = runBlocking {
        val json = """
            {
              "recipe_id": "r-ops", "recipe_version": 1, "rank": 1,
              "band": "720p", "protocol": "hls",
              "http_headers": {"Referer": "https://example.invalid/"},
              "media_headers": {"Origin": "https://example.invalid"},
              "ops": [
                {"op": "get", "url": "https://example.invalid/e", "out": "page"},
                {"op": "extract", "source": "page.body",
                 "regex": "(https://[^\" ]+\\.m3u8)", "output": "file_url"}
              ]
            }
        """.trimIndent()
        val r = buildRaddGson().fromJson(json, WireRecipe::class.java)
        assertEquals(2, r.steps.size)
        assertEquals("https://example.invalid/", r.headers["Referer"])
        assertEquals("https://example.invalid", r.outputHeaders["Origin"])
        val transport = Fake { ok("https://cdn.example.invalid/v.m3u8") }
        val minted = (RecipeEngine().mint(r, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.m3u8", minted.fileUrl)
    }

    @Test
    fun `dispatch with url template fetches the child embed`() = runBlocking {
        val r = recipe(
            steps = listOf(
                WireRecipeStep(
                    type = "dispatch", platform = "childhost",
                    code = "abc123",
                    url = "https://example.invalid/\${platform}/e/\${code}",
                    out = "page",
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.mp4)", out = "file_url",
                ),
            ),
        )
        val transport = Fake { req ->
            assertEquals("https://example.invalid/childhost/e/abc123", req.url)
            ok("https://cdn.example.invalid/v.mp4")
        }
        val minted = (RecipeEngine().mint(r, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.mp4", minted.fileUrl)
    }

    @Test
    fun `dispatch with nested child steps mints inline`() = runBlocking {
        val r = recipe(
            steps = listOf(
                WireRecipeStep(
                    type = "dispatch", platform = "childhost", code = "xyz",
                    out = "child",
                    childSteps = listOf(
                        WireRecipeStep(
                            type = "get",
                            url = "https://example.invalid/e/\${code}",
                            out = "page",
                        ),
                        WireRecipeStep(
                            type = "extract", from = "page.body",
                            pattern = "(https://[^\" ]+\\.mp4)",
                            out = "file_url",
                        ),
                    ),
                ),
            ),
        )
        val transport = Fake { req ->
            assertEquals("https://example.invalid/e/xyz", req.url)
            ok("https://cdn.example.invalid/child.mp4")
        }
        val minted = (RecipeEngine().mint(r, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/child.mp4", minted.fileUrl)
    }

    @Test
    fun `bare dispatch fails only this copy with a named reason`() = runBlocking {
        val r = recipe(
            steps = listOf(
                WireRecipeStep(
                    type = "dispatch", platform = "childhost",
                    code = "abc", out = "file_url",
                ),
            ),
        )
        val outcome = RecipeEngine().mint(r, Fake { ok("") })
        val failed = outcome as RecipeOutcome.Failed
        assertTrue(failed.failure.detail.orEmpty().contains("dispatch"))
    }

    @Test
    fun `nonce step and b64url nopad decode mint`() = runBlocking {
        val url = "https://cdn.example.invalid/v.mp4"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(url.toByteArray())
        val r = recipe(
            steps = listOf(
                WireRecipeStep(
                    type = "nonce", bytes = 16,
                    encoding = "b64url_nopad", out = "nonce",
                ),
                WireRecipeStep(
                    type = "get",
                    url = "https://example.invalid/api?n=\${nonce}",
                    out = "api",
                ),
                WireRecipeStep(
                    type = "extract", from = "api.body",
                    pattern = "([A-Za-z0-9_-]+)", out = "enc",
                ),
                WireRecipeStep(
                    type = "decode", from = "enc.body",
                    encoding = "b64url_nopad", out = "file_url",
                ),
            ),
        )
        var seenNonce: String? = null
        val transport = Fake { req ->
            seenNonce = req.url.substringAfter("n=")
            ok(encoded)
        }
        val minted = (RecipeEngine().mint(r, transport)
            as RecipeOutcome.Minted).minted
        assertEquals(url, minted.fileUrl)
        // 16 random bytes, urlsafe, no padding, never the seed clock.
        assertTrue(seenNonce.orEmpty().matches(Regex("[A-Za-z0-9_-]{22}")))
    }

    private fun aesGcmB64Url(key: ByteArray, plain: String): String {
        val iv = ByteArray(12) { (it + 1).toByte() }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"),
            GCMParameterSpec(128, iv),
        )
        val ct = cipher.doFinal(plain.toByteArray())
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(iv + ct)
    }

    @Test
    fun `aes gcm decode shapes mint and bad tag fails the copy`() = runBlocking {
        val url = "https://cdn.example.invalid/aes.mp4"
        val keyHex = "00112233445566778899aabbccddeeff" +
            "00112233445566778899aabbccddeeff"
        val key = keyHex.chunked(2).map { it.toInt(16).toByte() }
            .toByteArray()
        val byHex = recipe(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "api"),
                WireRecipeStep(
                    type = "decode", from = "api.body",
                    encoding = "aes_gcm_b64url_iv12", keyHex = keyHex,
                    out = "file_url",
                ),
            ),
        )
        val minted = (RecipeEngine().mint(
            byHex, Fake { ok(aesGcmB64Url(key, url)) },
        ) as RecipeOutcome.Minted).minted
        assertEquals(url, minted.fileUrl)

        val keymat = "test-key-material"
        val shaKey = MessageDigest.getInstance("SHA-256")
            .digest(keymat.toByteArray())
        val byKeymat = recipe(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "api"),
                WireRecipeStep(
                    type = "decode", from = "api.body",
                    encoding = "aes_gcm_v2_sha256_keymat", keymat = keymat,
                    out = "file_url",
                ),
            ),
        )
        val minted2 = (RecipeEngine().mint(
            byKeymat, Fake { ok(aesGcmB64Url(shaKey, url)) },
        ) as RecipeOutcome.Minted).minted
        assertEquals(url, minted2.fileUrl)

        // Videst v2 envelope {d,n,v}: key is SHA-256("$n|$keymat"),
        // d is b64url(iv12 || ciphertext+tag). Checker/mobile parity.
        val nonce = "test-nonce-123"
        val envelopeKey = MessageDigest.getInstance("SHA-256")
            .digest("$nonce|$keymat".toByteArray())
        val envelope = "{\"d\":\"" + aesGcmB64Url(envelopeKey, url) +
            "\",\"n\":\"" + nonce + "\",\"v\":2}"
        val minted3 = (RecipeEngine().mint(
            byKeymat, Fake { ok(envelope) },
        ) as RecipeOutcome.Minted).minted
        assertEquals(url, minted3.fileUrl)

        // Wrong envelope version fails the copy, never raw-decodes JSON.
        val badEnvelope = RecipeEngine().mint(
            byKeymat, Fake { ok(envelope.replace("\"v\":2", "\"v\":3")) },
        )
        assertTrue(badEnvelope is RecipeOutcome.Failed)

        // AES step without its key is invalid wire (API parity).
        val noKey = recipe(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/a", out = "api"),
                WireRecipeStep(
                    type = "decode", from = "api.body",
                    encoding = "aes_gcm_v2_sha256_keymat",
                    out = "file_url",
                ),
            ),
        )
        assertTrue(noKey.validate() != null)

        // Wrong key: GCM tag fails, copy fails, no guessed URL.
        val bad = RecipeEngine().mint(
            byHex, Fake { ok(aesGcmB64Url(shaKey, url)) },
        )
        assertTrue(bad is RecipeOutcome.Failed)
    }

    @Test
    fun `optional extract miss is skipped not fatal`() = runBlocking {
        val r = recipe(
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://example.invalid/e", out = "page"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "server2=(https://[^\" ]+)", out = "alt",
                    optional = true,
                ),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "(https://[^\" ]+\\.m3u8)", out = "file_url",
                ),
            ),
        )
        val transport = Fake { ok("only https://cdn.example.invalid/v.m3u8 here") }
        val minted = (RecipeEngine().mint(r, transport)
            as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.m3u8", minted.fileUrl)
    }

    @Test
    fun `unknown op unneeded is skipped needed fails only the copy`() = runBlocking {
        val skipped = recipe(
            steps = listOf(
                WireRecipeStep(type = "teleport", out = "unused"),
            ) + bridgeSteps(),
        )
        val minted = (RecipeEngine().mint(
            skipped, Fake { ok("https://cdn.example.invalid/v.m3u8") },
        ) as RecipeOutcome.Minted).minted
        assertEquals("https://cdn.example.invalid/v.m3u8", minted.fileUrl)

        val needed = recipe(
            steps = listOf(
                WireRecipeStep(type = "teleport", out = "file_url"),
            ),
        )
        assertTrue(
            RecipeEngine().mint(needed, Fake { ok("") })
                is RecipeOutcome.Failed,
        )
    }

    @Test
    fun `gson shape spellings normalize instead of killing the response`() {
        val json = """
            {
              "recipe_id": 777, "recipe_version": "1", "rank": "1",
              "band": 720, "protocol": "hls",
              "headers": [
                {"name": "Referer", "value": "https://example.invalid/"},
                {"name": "Sec-Fetch-Dest", "value": "iframe"}
              ],
              "audio_languages": "Hindi",
              "steps": [
                {"type": "post", "url": "https://example.invalid/api",
                 "out": "api", "expect_status": 200,
                 "fields": {"id": 123, "season": 1, "flag": true}},
                {"type": "extract", "from": "api.body",
                 "pattern": "(https://.+)", "out": "file_url"}
              ]
            }
        """.trimIndent()
        val r = buildRaddGson().fromJson(json, WireRecipe::class.java)
        assertEquals("777", r.recipeId)
        assertEquals(1, r.recipeVersion)
        assertEquals("720", r.band)
        assertEquals("https://example.invalid/", r.headers["Referer"])
        assertEquals("iframe", r.headers["Sec-Fetch-Dest"])
        assertEquals(listOf("Hindi"), r.audioLanguages)
        assertEquals(listOf(200), r.steps[0].expectStatus)
        assertEquals("123", r.steps[0].fields?.get("id"))
        assertEquals("true", r.steps[0].fields?.get("flag"))
    }
}
