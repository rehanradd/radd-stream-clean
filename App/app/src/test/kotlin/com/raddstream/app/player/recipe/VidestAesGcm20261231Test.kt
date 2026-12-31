package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026 videst AES-GCM lane. Fixed vectors below were sealed
 * OUTSIDE the app (Node crypto, aes-256-gcm) in the exact backend
 * format, so this is not the app grading its own homework:
 *  - v2 envelope {"d":b64url(iv12||ct+tag16),"n":nonce,"v":2},
 *    key = SHA-256("$n|$keymat") (tools/mobile_home_prover.py).
 *  - iv12 shape: b64url(iv12||ct+tag16), key = key_hex bytes.
 * Plain "aes_gcm" resolves by key material; keyless stays invalid.
 * A v2 envelope past the old 8K decode cap must still mint
 * (checker/mobile parity), bounded by MAX_AES_DECODE_INPUT_CHARS.
 */
class VidestAesGcm20261231Test {

    private class Fake(
        val handler: suspend (RecipeHttpRequest) -> RecipeHttpResponse,
    ) : RecipeTransport {
        override suspend fun fetch(
            request: RecipeHttpRequest,
        ): RecipeHttpResponse = handler(request)
    }

    private fun ok(body: String) = RecipeHttpResponse(200, emptyMap(), body)

    private fun recipe(steps: List<WireRecipeStep>) = WireRecipe(
        recipeId = "r-videst", recipeVersion = 1, rank = 1,
        host = "videst", band = "720p", protocol = "hls",
        provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L, steps = steps,
    )

    private fun decodeRecipe(step: WireRecipeStep) = recipe(
        listOf(
            WireRecipeStep(
                type = "get", url = "https://example.invalid/api",
                out = "api",
            ),
            step,
        ),
    )

    @Test
    fun `fixed backend-format vectors mint under every aes label`() =
        runBlocking {
            val url = "https://cdn.example.invalid/videst/master.m3u8"
            // Node-sealed: keymat videst-test-keymat, n nonce-0640.
            val envelope = "{\"d\":\"AQIDBAUGBwgJCgsMGXi_OodbgL9cWUu" +
                "ZGqXp2_g0KfW-hbkS_Uk3IB4wr-8_SIptA_ozrgUWO3sAKqKYcb" +
                "mkKmw7MeOVBhpv7RY\",\"n\":\"nonce-0640\",\"v\":2}"
            for (enc in listOf("aes_gcm_v2_sha256_keymat", "aes_gcm")) {
                val r = decodeRecipe(
                    WireRecipeStep(
                        type = "decode", from = "api.body",
                        encoding = enc, keymat = "videst-test-keymat",
                        out = "file_url",
                    ),
                )
                assertNull("$enc must validate", r.validate())
                val minted = (RecipeEngine().mint(
                    r, Fake { ok(envelope) },
                ) as RecipeOutcome.Minted).minted
                assertEquals(url, minted.fileUrl)
            }
            // Node-sealed iv12: key_hex 0011..eeff x2, iv 01..0c.
            val packed = "AQIDBAUGBwgJCgsMEgZx0Jstim6JnNXvCZd-" +
                "fwPyxtlen5AiQPuQgDpeQS02qmzRoAzI9nOZXadVJHlLoqss" +
                "Fpu6GfLEvi2weLQ"
            val keyHex = "00112233445566778899aabbccddeeff" +
                "00112233445566778899aabbccddeeff"
            for (enc in listOf("aes_gcm_b64url_iv12", "aes_gcm")) {
                val r = decodeRecipe(
                    WireRecipeStep(
                        type = "decode", from = "api.body",
                        encoding = enc, keyHex = keyHex,
                        out = "file_url",
                    ),
                )
                assertNull("$enc must validate", r.validate())
                val minted = (RecipeEngine().mint(
                    r, Fake { ok(packed) },
                ) as RecipeOutcome.Minted).minted
                assertEquals(url, minted.fileUrl)
            }
            // Keyless plain aes_gcm: invalid wire, copy fails.
            val keyless = decodeRecipe(
                WireRecipeStep(
                    type = "decode", from = "api.body",
                    encoding = "aes_gcm", out = "file_url",
                ),
            )
            assertTrue(keyless.validate() != null)
            assertTrue(
                RecipeEngine().mint(keyless, Fake { ok(envelope) })
                    is RecipeOutcome.Failed,
            )
        }

    @Test
    fun `v2 envelope past old 8k cap mints, past aes cap fails`() =
        runBlocking {
            val keymat = "videst-test-keymat"
            val nonce = "nonce-0640"
            val key = MessageDigest.getInstance("SHA-256")
                .digest("$nonce|$keymat".toByteArray())
            fun envelopeOf(plain: String): String {
                val iv = ByteArray(12) { (it + 1).toByte() }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"),
                    GCMParameterSpec(128, iv),
                )
                val packed = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(iv + cipher.doFinal(plain.toByteArray()))
                return "{\"d\":\"$packed\",\"n\":\"$nonce\",\"v\":2}"
            }
            val url = "https://cdn.example.invalid/videst/master.m3u8"
            // ~12K plaintext JSON: envelope > 8192 old cap.
            val big = "{\"sources\":[\"" + "x".repeat(12_000) +
                "\"],\"file\":\"$url\"}"
            val r = recipe(
                listOf(
                    WireRecipeStep(
                        type = "get", url = "https://example.invalid/api",
                        out = "api",
                    ),
                    WireRecipeStep(
                        type = "decode", from = "api.body",
                        encoding = "aes_gcm_v2_sha256_keymat",
                        keymat = keymat, out = "plain",
                    ),
                    WireRecipeStep(
                        type = "extract", from = "plain.body",
                        pattern = "(https://[^\"]+\\.m3u8)",
                        out = "file_url",
                    ),
                ),
            )
            val envelope = envelopeOf(big)
            assertTrue(envelope.length > WireRecipe.MAX_DECODE_INPUT_CHARS)
            val minted = (RecipeEngine().mint(
                r, Fake { ok(envelope) },
            ) as RecipeOutcome.Minted).minted
            assertEquals(url, minted.fileUrl)
            // Past the finite AES cap: honest failure, no mint.
            val huge = envelopeOf("y".repeat(60_000))
            assertTrue(huge.length > WireRecipe.MAX_AES_DECODE_INPUT_CHARS)
            assertTrue(
                RecipeEngine().mint(r, Fake { ok(huge) })
                    is RecipeOutcome.Failed,
            )
        }
}
