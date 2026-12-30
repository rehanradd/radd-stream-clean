package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * seal_v2_sha256_xor parity: SHA-256 nonce search + SHA-256
 * BE32-counter XOR keystream over STANDARD base64, envelope
 * {v:2,s,c,m,b}. NOT AES-GCM. Golden envelopes below were sealed
 * by an independent implementation with a TEST keymat only
 * (s=0123456789abcdef, nonce=4242, m=150000); `b` contains both
 * `+` and `/`, so a base64url-alphabet reuse fails this test.
 * The real keymat rides the server-sent recipe, never a fixture.
 */
class SealV2Sha256XorTest {

    private class Fake(
        val handler: suspend (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        override suspend fun fetch(
            request: RecipeHttpRequest,
        ): RecipeHttpResponse = handler(request)
    }

    private fun envelope(b: String, v: Int = 2, m: Int = 150_000): String =
        """{"v":$v,"s":"0123456789abcdef",""" +
            """"c":"b568342e48edf22437c85eac7c73129ddbf13151640b417e0933497c4cb0724f",""" +
            """"m":$m,"b":"$b"}"""

    private fun recipe(keymat: String? = KEYMAT) = WireRecipe(
        recipeId = "seal-v2-test", recipeVersion = 1, rank = 1,
        host = "hostone", band = "720p", protocol = "hls",
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(
                type = "get", url = "https://example.invalid/watch/1",
                out = "page",
            ),
            WireRecipeStep(
                type = "decode", from = "page.body",
                encoding = "seal_v2_sha256_xor", keymat = keymat,
                out = "plain",
            ),
            // Patch-key-aware, suffix-blind: a disguised .js/.jpg/
            // .html HLS URL binds; protocol=hls decides the reader.
            WireRecipeStep(
                type = "extract", from = "plain.body", optional = true,
                pattern = "m3u8_url\"?\\]?\\s*,\\s*\"(https?://[^\"]+)\"",
                out = "file_url",
            ),
            WireRecipeStep(
                type = "extract", from = "plain.body", optional = true,
                pattern = "video_url\"?\\]?\\s*,\\s*\"(https?://[^\"]+)\"",
                out = "file_url",
            ),
        ),
    )

    private fun mint(body: String, keymat: String? = KEYMAT) = runBlocking {
        RecipeEngine().mint(
            recipe(keymat),
            Fake { RecipeHttpResponse(200, emptyMap(), body) },
        )
    }

    @Test
    fun `flat patch list in page unseals to disguised js hls url`() {
        assertTrue(recipe().validate() == null)
        assertEquals(
            "seal_v2_sha256_xor",
            WireRecipe.normalizeEncoding("seal_v2_sha256_xor"),
        )
        val page = "<html><script>window.__PA_PLAY__=" +
            "{\"k\":${envelope(FLAT_B)}};window.__PA_SITE__={};" +
            "</script></html>"
        val minted = (mint(page) as RecipeOutcome.Minted).minted
        assertEquals(
            "https://cdn.example.invalid/hls/master.js?tok=test",
            minted.fileUrl,
        )
        assertEquals("hls", minted.recipe.protocol)
    }

    @Test
    fun `nested patch list bare envelope falls back to video url`() {
        // Plaintext: [[["p","item","video_url"],"https://.../master.jpg?tok=test"]]
        val minted = (mint(envelope(NESTED_B)) as RecipeOutcome.Minted).minted
        assertEquals(
            "https://cdn.example.invalid/hls/master.jpg?tok=test",
            minted.fileUrl,
        )
    }

    @Test
    fun `bad seal fails the copy never a guessed url`() {
        val page = "{\"k\":${envelope(FLAT_B)}}"
        // Wrong keymat: no auth tag, garbage must fail strict
        // UTF-8 / patch-list validation, never mint.
        assertTrue(mint(page, keymat = "wrong-keymat") is RecipeOutcome.Failed)
        // Wrong version.
        assertTrue(
            mint("{\"k\":${envelope(FLAT_B, v = 3)}}") is RecipeOutcome.Failed,
        )
        // m above the hard cap: rejected before any search.
        assertTrue(
            mint("{\"k\":${envelope(FLAT_B, m = 150_001)}}")
                is RecipeOutcome.Failed,
        )
        // Nonce absent in [0,m).
        assertTrue(
            mint("{\"k\":${envelope(FLAT_B, m = 100)}}")
                is RecipeOutcome.Failed,
        )
        // b re-encoded in the base64url alphabet must not decode.
        val urlSafeB = FLAT_B.replace('+', '-').replace('/', '_')
        assertTrue(
            mint("{\"k\":${envelope(urlSafeB)}}") is RecipeOutcome.Failed,
        )
        // No envelope on the page.
        assertTrue(mint("<html>no seal here</html>") is RecipeOutcome.Failed)
    }

    @Test
    fun `patch list without stream keys does not scavenge a url`() {
        // Plaintext: [["p","poster","https://cdn.example.invalid/poster.mp4"]]
        // Both patch-key extracts miss; the generic media-URL
        // fallback must not bind the poster as the stream.
        val page = "{\"k\":${envelope(POSTER_B)}}"
        assertTrue(mint(page) is RecipeOutcome.Failed)
    }

    @Test
    fun `seal step without keymat is invalid wire`() {
        assertTrue(recipe(keymat = null).validate() != null)
        assertTrue(recipe(keymat = "  ").validate() != null)
    }

    private companion object {
        const val KEYMAT = "test-keymat-not-real"
        // [["p","streams",0,"m3u8_url","https://cdn.example.invalid/hls/master.js?tok=test"],["rv","cdn.example.invalid"]]
        const val FLAT_B =
            "/Od9tgCHShKisAsezOW42UjsooHdpPGSPec77dYpuelJl1FF6fHEWQUKLXtaRA74fmi7b1uVPxF+/4wIet23oojWJoah7irwKgNfGgTXZZzw3ESxgVsOUAVpsWh5Efom1rndkl3sze7lFHyCcQXfzA=="
        // [[["p","item","video_url"],"https://cdn.example.invalid/hls/master.jpg?tok=test"]]
        const val NESTED_B =
            "/OcE5FKJREO/tgsSg7q4gxGk5YOxpLuhash77ZJ/pe1O3Q1QpbrJEw5cKW5LRRu6ciikYEGdN1dyvJdLZJOpt57QbZ7/42a7MQcJUxXBYsqP3A=="
        const val POSTER_B =
            "/Od9tgCHShG5sRoa07S21xC09Jyd6+biK/E54Z9zsPBNi0dRr7DRXAdNLCxLRg3gfjT8bF3AcSVH"
    }
}
